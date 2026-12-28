/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.aifei.log.Log;
import cn.hg.aifei.job.JobEvent;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 调度内核：装配「唤醒层 + 执行层」两层线程池，并唯一持有续排投递入口 {@link #reschedule(JobTask, long)}。
 *
 * <p>唤醒层 {@link ScheduledThreadPoolExecutor} 固定 1 线程、只做提交（微秒级返回）；执行层
 * {@link ThreadPoolExecutor} 用 {@code job.pool.size} 线程 + {@code job.pool.queue} 有界队列跑任务体，拒绝策略
 * 固定 {@link ThreadPoolExecutor.AbortPolicy}（禁用 {@code CallerRunsPolicy}、静默丢弃 handler 与阻塞提交），
 * 拒绝由 {@link JobWakeTask} 就地分发 {@code SKIPPED} 并重排。本类不保存任何任务的上次开始 / 结束时刻（它们随每次
 * 运行在 {@link JobRunner} 内传递），故无跨运行的可变节拍状态。</p>
 */
public final class JobScheduler {

    /** 停机等待上限，单位毫秒：等执行层在途任务结束的时长上限，超时即 {@code shutdownNow()} 中断。 */
    public static final long DEFAULT_SHUTDOWN_TIMEOUT_MILLIS = 10000L;

    /** 唤醒线程名：固定 1 个线程，故不带序号。 */
    private static final String WAKE_THREAD_NAME = "aifei-job-wake";

    /** 执行层线程名前缀，后缀为从 1 开始的序号。 */
    private static final String WORKER_THREAD_NAME_PREFIX = "aifei-job-worker-";

    private final JobRegistry registry;

    private final JobEvents events;

    private final JobSchedule schedule;

    /** 停机等待上限，单位毫秒；{@code 0} 表示不等待、直接中断。 */
    private final long shutdownTimeoutMillis;

    private final Log log;

    private final ScheduledThreadPoolExecutor wake;

    private final ThreadPoolExecutor pool;

    /** 停机标志：置位后不再排任何新触发，{@link #reschedule(JobTask, long)} 一律放弃。 */
    private volatile boolean stopping;

    /** 是否已排过首批待触发实例，保证 {@link #start()} 幂等（重复排期会破坏「同一任务恒至多一个待触发实例」）。 */
    private boolean started;

    /**
     * 装配两层线程池；构造期不建线程（首次提交才建），也不解析配置、不排期。
     *
     * @param config 已校验的配置
     * @param registry 运行期任务表
     * @param events 事件分发入口
     * @param schedule 节拍计算纯函数
     * @param shutdownTimeoutMillis 停机等待上限，单位毫秒，{@code >= 0}
     * @throws IllegalArgumentException {@code shutdownTimeoutMillis} 为负
     */
    public JobScheduler(JobConfig config, JobRegistry registry, JobEvents events, JobSchedule schedule,
            long shutdownTimeoutMillis) {
        if (config == null || registry == null || events == null || schedule == null) {
            throw new NullPointerException("config, registry, events and schedule must not be null");
        }
        if (shutdownTimeoutMillis < 0L) {
            throw new IllegalArgumentException("shutdownTimeoutMillis must be >= 0");
        }
        this.registry = registry;
        this.events = events;
        this.schedule = schedule;
        this.shutdownTimeoutMillis = shutdownTimeoutMillis;
        this.log = Log.get(JobScheduler.class);
        this.wake = newWakeExecutor();
        this.pool = new ThreadPoolExecutor(config.poolSize(), config.poolSize(), 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(config.poolQueueSize()),
                new JobThreadFactory(WORKER_THREAD_NAME_PREFIX, true),
                new ThreadPoolExecutor.AbortPolicy());
    }

    /**
     * 为每个任务排首个待触发实例；重复调用与已停机后调用都不做任何事，首次排期只读一次时钟（即本方法的
     * {@code now}，{@code plannedTime} 由同一次采样推出，故 {@code initialDelay} 只被消费一次）。
     */
    public synchronized void start() {
        if (started || stopping) {
            return;
        }
        started = true;
        long now = System.currentTimeMillis();
        for (JobTask task : registry.tasks()) {
            long delay = schedule.nextDelay(task, 0L, 0L, now, true);
            if (delay == JobSchedule.NONE) {
                warnNoNextTrigger(task.name());
                continue;
            }
            enqueue(task, now + delay, delay);
        }
    }

    /**
     * 停机收敛；重复调用直接返回。
     *
     * <p>顺序固定：{@code stopping = true} → 唤醒层置「不执行已排队延迟任务」策略后 {@code shutdown()} → 执行层
     * {@code shutdown()}（已提交任务继续执行）→ {@code awaitTermination} → 超时则 {@code shutdownNow()} 并把返回的
     * 未执行任务分发 {@code SKIPPED}（事件时间取其原计划触发时刻）→ 唤醒层 {@code shutdownNow()} 兜底。唤醒层里
     * <b>未到点</b>的待触发实例直接丢弃、不分发事件（其计划点尚未发生，属「停机期间错过」）。</p>
     */
    public synchronized void stop() {
        if (stopping) {
            return;
        }
        stopping = true;
        // 必须先置策略再 shutdown：ScheduledThreadPoolExecutor#shutdown() 默认仍会执行已排队的延迟任务，
        // 那样「停止新触发」就无法达成。
        wake.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        wake.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        wake.shutdown();
        pool.shutdown();
        boolean terminated = awaitPool();
        if (!terminated) {
            List<Runnable> dropped = pool.shutdownNow();
            skipDropped(dropped);
            log.warn("job pool did not terminate within " + shutdownTimeoutMillis + " ms, "
                    + dropped.size() + " pending task(s) skipped");
        }
        wake.shutdownNow();
    }

    /**
     * 续排投递的唯一入口（调用点只有 {@link JobRunner} 的 {@code finally} 与 {@link JobWakeTask} 的 {@code catch}）；
     * 投递时刻在此采样一次，{@code plannedTime = now + delay} 同时是被拒 / 停机两类 {@code SKIPPED} 的事件时间来源。
     * {@code delay} 等于 {@link JobSchedule#NONE} 时放弃并记 {@code warn} 返回 {@code false}，否则投递并返回
     * {@code true}。
     *
     * @throws java.util.concurrent.RejectedExecutionException 已停机（唤醒层 {@code shutdown()}）；由调用方就地静默
     *         终止并记「停机续排终止」
     */
    public boolean reschedule(JobTask task, long delay) {
        // 停机后不在此处直接放弃：唤醒层已 shutdown()，投递必然抛 RejectedExecutionException，
        // 由两个调用点各自的 catch 记「停机续排终止」——「停止新触发」只有一条实现路径，没有第二套判断。
        if (delay == JobSchedule.NONE) {
            warnNoNextTrigger(task.name());
            return false;
        }
        long now = System.currentTimeMillis();
        enqueue(task, now + delay, delay);
        return true;
    }

    /**
     * 提交执行单元（恒为 {@link JobRunner}）；拒绝向上抛，由 {@link JobWakeTask} 分发 {@code SKIPPED} 并重排。
     *
     * @throws java.util.concurrent.RejectedExecutionException 执行层队列已满或已 {@code shutdown()}
     */
    void execute(Runnable command) {
        pool.execute(command);
    }

    /** @return 事件装配与分发入口，供两个 Runnable 同步回调监听器 */
    JobEvents events() {
        return events;
    }

    /** @return 节拍计算纯函数，供两个 Runnable 求下次延迟与超时跳过时刻 */
    JobSchedule schedule() {
        return schedule;
    }

    /** 记录「某任务无下次触发、已放弃排期」告警；{@link #start()} 与 {@link #reschedule} 共用同一文案。 */
    private void warnNoNextTrigger(String taskName) {
        log.warn("job " + taskName + " has no next fire time, scheduling abandoned");
    }

    /** 创建唤醒层（守护线程，固定 1 线程）并固定两条停机策略。 */
    private static ScheduledThreadPoolExecutor newWakeExecutor() {
        ScheduledThreadPoolExecutor executor =
                new ScheduledThreadPoolExecutor(1, new JobThreadFactory(WAKE_THREAD_NAME, false));
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        return executor;
    }

    /** 投递一个待触发实例；本方法是 {@code wake.schedule(...)} 的唯一出现处（唤醒层已关机时抛拒绝异常）。 */
    private void enqueue(JobTask task, long plannedTime, long delay) {
        wake.schedule(new JobWakeTask(task, plannedTime, this), delay, TimeUnit.MILLISECONDS);
    }

    /**
     * 等待在途任务结束；被中断时恢复中断位并视为「未在时限内结束」。
     *
     * @return {@code true} 表示在停机等待上限内全部结束
     */
    private boolean awaitPool() {
        try {
            return pool.awaitTermination(shutdownTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * 把 {@code shutdownNow()} 返回的未执行单元逐个分发 {@code SKIPPED}，事件时间取<b>原计划触发时刻</b>（这些单元
     * 的计划点已经到过，取当前时刻会让事件时间晚于停机基准、破坏倒挂防护）；取不到时回落到当前时刻。
     */
    private void skipDropped(List<Runnable> pending) {
        for (Runnable dropped : pending) {
            if (!(dropped instanceof JobRunner)) {
                log.warn("job pool dropped an unknown runnable during shutdown: " + dropped);
                continue;
            }
            JobRunner runner = (JobRunner) dropped;
            long plannedTime = runner.plannedTime();
            long eventTime = plannedTime > 0L ? plannedTime : System.currentTimeMillis();
            events.dispatch(JobEvent.of(runner.task().name(), eventTime, JobEvent.Phase.SKIPPED, null));
        }
    }

    /** 线程工厂：两层线程一律守护线程（插件未被 {@code stop()} 时不拖住 JVM 退出），并带可辨识的名字。 */
    private static final class JobThreadFactory implements ThreadFactory {

        private final String prefix;

        private final boolean numbered;

        private final AtomicInteger counter = new AtomicInteger();

        /** 创建线程工厂。 */
        JobThreadFactory(String prefix, boolean numbered) {
            this.prefix = prefix;
            this.numbered = numbered;
        }

        /** @return 已命名并置为守护的线程 */
        @Override
        public Thread newThread(Runnable runnable) {
            String name = numbered ? prefix + counter.incrementAndGet() : prefix;
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        }
    }
}
