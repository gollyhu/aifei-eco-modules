/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.aifei.log.Log;
import cn.hg.aifei.job.JobEvent;
import java.util.concurrent.RejectedExecutionException;

/**
 * 待触发实例：唤醒层队列中的一个 Runnable，代表「某任务在 {@code plannedTime} 这一刻该触发一次」。
 *
 * <p>同一任务恒至多一个待触发实例：下一个实例只在「上一个执行结束」（{@link JobRunner} 的 {@code finally}）或
 * 「上一个提交被拒」（本类的 {@code catch}）时投递，故不重叠、不排队、不堆叠是<b>结构属性</b>；到点后
 * <b>不比较时间</b>（唤起延迟属延迟执行、不是补跑，节拍由执行层采样的 {@code lastStart} 随之后移）。
 * <b>拒绝记账的唯一入口</b>是本类 {@link #run()} 的 {@code catch (RejectedExecutionException)}：被拒任务进不了
 * 执行层，{@link JobRunner} 的 {@code finally} 永不会执行，不在同一处就地重排该任务将永久停摆；模块不另设自定义
 * {@code RejectedExecutionHandler} 再记一次账。</p>
 */
final class JobWakeTask implements Runnable {

    private final JobTask task;

    /** 计划触发时刻，epoch 毫秒；同时是本实例被拒时 {@code SKIPPED} 事件的<b>事件时间</b>。 */
    private final long plannedTime;

    /** 调度内核：提交执行层、记账 / 分发、求下次延迟、续排投递都经它。 */
    private final JobScheduler scheduler;

    private final Log log = Log.get(JobWakeTask.class);

    /** 创建待触发实例。 */
    JobWakeTask(JobTask task, long plannedTime, JobScheduler scheduler) {
        this.task = task;
        this.plannedTime = plannedTime;
        this.scheduler = scheduler;
    }

    /**
     * 到点：提交执行层；被拒时就地记账并重排。被拒路径口径固定：① 记 {@code SKIPPED}，事件时间取<b>本次原计划
     * 触发时刻</b>；② 采样一次 {@code now}，{@code lastStart} / {@code lastEnd} / {@code scheduleNow} 同置该值；
     * ③ {@code isFirst} 写死 {@code false}（不重复消费 {@code initialDelay}）；④ 经 {@link JobScheduler#reschedule}
     * 就地重排。停机竞态下重排本身也可能被拒：同一处静默终止并记 {@code warn}，不新增记账点、不外抛。
     */
    @Override
    public void run() {
        try {
            scheduler.execute(new JobRunner(task, plannedTime, scheduler));
        } catch (RejectedExecutionException e) {
            recordSkipped();
            long now = System.currentTimeMillis();
            long delay = scheduler.schedule().nextDelay(task, now, now, now, false);
            try {
                scheduler.reschedule(task, delay);
            } catch (RejectedExecutionException rejected) {
                log.warn("job " + task.name() + " rescheduling terminated by shutdown");
            }
        }
    }

    /** 记一条「提交被拒」的 {@code SKIPPED}：事件时间取原计划触发时刻，先记账再回调。 */
    private void recordSkipped() {
        JobEvent event = JobEvent.of(task.name(), plannedTime, JobEvent.Phase.SKIPPED, null);
        scheduler.store().record(event);
        scheduler.events().dispatch(event);
    }
}
