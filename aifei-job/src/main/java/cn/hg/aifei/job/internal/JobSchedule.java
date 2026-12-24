/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

/**
 * 节拍计算的唯一定义点：三种触发方式的差异全部收敛到 {@link #nextDelay(JobTask, long, long, long, boolean)}
 * 一个分叉点，fixedRate 的超时跳过判定收敛到 {@link #overduePlanTime(JobTask, long, long)}。
 *
 * <p>两个方法都是纯函数、<b>不读时钟</b>：时刻由调用方在明确的采样点取一次后传入；{@code initialDelay} 只在
 * 首次分支读取一次，非首次分支完全不读它，被拒重排也复用同一分叉点。</p>
 */
public final class JobSchedule {

    /** 无下次触发、无跳过事件的哨兵；全模块唯一定义点。 */
    public static final long NONE = -1L;

    private final CronCalculator cron;

    /** 创建节拍计算器（{@code cron} 不为 {@code null}）。 */
    public JobSchedule(CronCalculator cron) {
        if (cron == null) {
            throw new NullPointerException("cron calculator must not be null");
        }
        this.cron = cron;
    }

    /**
     * 计算「从现在起还需等待多久」才到下一个触发点。
     *
     * <p>首次：cron 取 {@code scheduleNow} 之后第一个表达式时刻，固定频率 / 固定延迟返回 {@code initialDelay}；非首次：
     * 固定频率取「上次开始 + 间隔」、固定延迟取「上次结束 + 延迟」、cron 取下个表达式时刻；下次点已过去（任务耗时
     * 超过间隔、时钟跳变）时返回 {@code 0} 立即重排，已过触发点不补跑。</p>
     *
     * @param lastStart 上次任务体实际开始时刻，epoch 毫秒；首次传 {@code 0}，被拒重排传当次的 {@code scheduleNow}
     * @param lastEnd 上次任务体结束时刻，epoch 毫秒；首次传 {@code 0}，被拒重排传当次的 {@code scheduleNow}
     * @param scheduleNow 本次节拍计算基准时刻，epoch 毫秒，由调用方采样一次
     * @param isFirst 是否首次排期（{@code true} 只返回 {@code initialDelay} 或 cron 首个时刻）
     * @return 距离下次触发的毫秒数，恒 {@code >= 0}；无下次触发时返回 {@link #NONE}
     */
    public long nextDelay(JobTask task, long lastStart, long lastEnd, long scheduleNow, boolean isFirst) {
        JobTrigger trigger = task.trigger();
        if (isFirst) {
            return firstDelay(task, scheduleNow);
        }
        long nextPoint;
        if (trigger.kind() == JobTrigger.Kind.FIXED_RATE) {
            nextPoint = lastStart + trigger.period();
        } else if (trigger.kind() == JobTrigger.Kind.FIXED_DELAY) {
            nextPoint = lastEnd + trigger.delay();
        } else {
            nextPoint = cron.nextAfter(trigger.cron(), scheduleNow, task.name());
            if (nextPoint == NONE) {
                return NONE;
            }
        }
        return Math.max(0L, nextPoint - scheduleNow);
    }

    /**
     * 判定 fixedRate 的本次触发是否已超时（结束时下一个计划点已过去），并给出跳过事件的<b>事件时间</b>。
     *
     * <p>返回<b>原计划触发时刻</b>（{@code lastStart + period}）而不是当前时刻：跳过事件描述「本该在那一刻执行却因上一轮
     * 未结束而没执行」，用当前时刻会让事件时间晚于新基准，破坏倒挂防护；固定延迟与 cron 不产生此类跳过，
     * {@code lastStart} / {@code scheduleNow} 口径同 {@link #nextDelay}。</p>
     *
     * @return 跳过事件的触发时间（即原计划触发时刻）；不构成跳过时返回 {@link #NONE}
     */
    public long overduePlanTime(JobTask task, long lastStart, long scheduleNow) {
        JobTrigger trigger = task.trigger();
        if (trigger.kind() != JobTrigger.Kind.FIXED_RATE) {
            return NONE;
        }
        long planTime = lastStart + trigger.period();
        return planTime <= scheduleNow ? planTime : NONE;
    }

    /** 首次排期：cron 取表达式首个时刻，其余返回 {@code initialDelay}（已由 {@link JobTrigger} 保证 {@code >= 0}，故不再夹取）。 */
    private long firstDelay(JobTask task, long scheduleNow) {
        JobTrigger trigger = task.trigger();
        if (trigger.kind() == JobTrigger.Kind.CRON) {
            long nextPoint = cron.nextAfter(trigger.cron(), scheduleNow, task.name());
            return nextPoint == NONE ? NONE : Math.max(0L, nextPoint - scheduleNow);
        }
        return trigger.initialDelay();
    }
}
