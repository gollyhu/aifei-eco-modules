/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.aifei.log.Log;
import cn.hg.aifei.job.JobEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.RejectedExecutionException;

/**
 * 执行单元：一次触发在执行层线程上跑完「事件 → 任务体 → 记账 → 跳过判定 → 续排」全过程。
 *
 * <p><b>顺序不可交换</b>：采样并同步分发 {@code STARTED} → <b>回调返回后</b>才采样 {@code lastStart} → 调任务体 → 记
 * 终态 → fixedRate 超时跳过 → {@code finally} 采样 {@code lastEnd} 并续排。{@code STARTED} 先于 {@code lastStart} 发出，
 * 使慢监听器不计入 {@code lastEnd - lastStart}、不参与 fixedRate 耗时判定。</p>
 *
 * <p><b>异常隔离</b>：任务体抛出的任何 {@link Throwable}（含 {@link Error}，否则会杀死池线程使任务链断裂）都被就地
 * 捕获，解包 {@link InvocationTargetException#getTargetException()} 作为事件原因记 {@code FAILED} 并留堆栈，不重试、
 * 续排照常、绝不重新抛出。终态一律<b>先记账再回调</b>（故回调内读 {@code JobKit.state()} 已见本次终态；{@code STARTED}
 * 不记账）。{@code finally} 的续排若因停机竞态被拒，静默终止并记 {@code warn}、不得外抛（会覆盖任务自身异常，也会让
 * 池线程带着未处理异常结束）。</p>
 */
final class JobRunner implements Runnable {

    private final JobTask task;

    /** 计划触发时刻，epoch 毫秒；停机 {@code shutdownNow()} 时作为该次 {@code SKIPPED} 的事件时间。 */
    private final long plannedTime;

    /** 调度内核：记账 / 分发、求下次延迟、续排投递都经它。 */
    private final JobScheduler scheduler;

    private final Log log = Log.get(JobRunner.class);

    /** 创建执行单元。 */
    JobRunner(JobTask task, long plannedTime, JobScheduler scheduler) {
        this.task = task;
        this.plannedTime = plannedTime;
        this.scheduler = scheduler;
    }

    /** 执行一次触发；无论任务体成功、失败还是抛出 {@link Error}，都会走到续排。 */
    @Override
    public void run() {
        long lastStart = 0L;
        try {
            long eventTime = System.currentTimeMillis();
            JobEvent started = JobEvent.of(task.name(), eventTime, JobEvent.Phase.STARTED, null);
            scheduler.events().dispatch(started);
            // 回调返回后才采样：lastStart 的语义是「任务体实际开始」，队列等待与监听器耗时都不计入。
            lastStart = System.currentTimeMillis();
            Throwable error = null;
            try {
                task.invoke(started);
            } catch (Throwable thrown) {
                error = unwrap(thrown);
            }
            long endTime = System.currentTimeMillis();
            if (error == null) {
                record(JobEvent.Phase.SUCCESS, endTime, null);
            } else {
                log.error("job " + task.name() + " failed", error);
                record(JobEvent.Phase.FAILED, endTime, error);
            }
            // endTime 用于终态与超时判定，续排基准 lastEnd 在 finish() 内重新采样，语义不同故两处各取一次时钟
            skipOverdue(lastStart, endTime);
        } finally {
            finish(lastStart);
        }
    }

    /** @return 任务定义，供停机 {@code shutdownNow()} 时取任务名记账 */
    JobTask task() {
        return task;
    }

    /** @return 计划触发时刻，epoch 毫秒，供停机 {@code shutdownNow()} 时作 {@code SKIPPED} 的事件时间 */
    long plannedTime() {
        return plannedTime;
    }

    /** 记一条终态：<b>先记账再回调</b>，回调内已能观测到本次终态。 */
    private void record(JobEvent.Phase phase, long triggerTime, Throwable error) {
        JobEvent event = JobEvent.of(task.name(), triggerTime, phase, error);
        scheduler.store().record(event);
        scheduler.events().dispatch(event);
    }

    /**
     * fixedRate 超时跳过：执行结束时下一个计划点已过去，则记一条 {@code SKIPPED}，事件时间取
     * {@link JobSchedule#overduePlanTime} 返回的<b>原计划触发时刻</b>（取当前时刻会晚于新基准、破坏倒挂防护）。
     */
    private void skipOverdue(long lastStart, long scheduleNow) {
        long planTime = scheduler.schedule().overduePlanTime(task, lastStart, scheduleNow);
        if (planTime == JobSchedule.NONE) {
            return;
        }
        record(JobEvent.Phase.SKIPPED, planTime, null);
    }

    /**
     * 续排（正常路径的唯一一处）：采样 {@code lastEnd}，求下次延迟并投递；停机竞态下投递被拒则静默终止。
     *
     * <p>{@code lastStart} 为 {@code 0}（任务体未真正开始，如提前出错）时固定频率分支退化为「立即重排」：下次点取
     * {@code 0 + period}，而 {@code lastEnd} 同为 epoch 毫秒（远大于 {@code period}），相减为负故延迟取 {@code 0}——
     * 该结论依赖 {@code lastStart} 与 {@code lastEnd} 同为 epoch 毫秒口径。</p>
     */
    private void finish(long lastStart) {
        long lastEnd = System.currentTimeMillis();
        try {
            long delay = scheduler.schedule().nextDelay(task, lastStart, lastEnd, lastEnd, false);
            scheduler.reschedule(task, delay);
        } catch (RejectedExecutionException e) {
            log.warn("job " + task.name() + " rescheduling terminated by shutdown");
        }
    }

    /** 解包反射调用包装，取出任务体真正抛出的原因；非反射包装时原样返回。 */
    private static Throwable unwrap(Throwable thrown) {
        if (thrown instanceof InvocationTargetException) {
            Throwable target = ((InvocationTargetException) thrown).getTargetException();
            if (target != null) {
                return target;
            }
        }
        return thrown;
    }
}
