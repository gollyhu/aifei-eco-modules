/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

/**
 * cron 计算契约：把 Quartz 类型挡在 {@code internal} 之外，实现见 {@code local.QuartzCronCalculator}。表达式语义
 * 为 Quartz 语义（6 段含秒，可选第 7 段年），不做 5 段兼容写法；两个方法都以「任务名」与「表达式原文」作定位
 * 信息，实现方须把它们写进启动期异常消息。
 */
public interface CronCalculator {

    /** 无下次触发时刻的哨兵，与 {@link JobSchedule#NONE} 同值（唯一定义点在 {@code JobSchedule}）。 */
    long NO_NEXT = JobSchedule.NONE;

    /**
     * 校验表达式；非法即抛启动期异常。
     *
     * @throws cn.hg.aifei.job.JobException 表达式为 {@code null}、空白或无法解析
     */
    void validate(String expression, String taskName);

    /**
     * 计算 {@code epochMillis} 之后（严格晚于该时刻）的第一个触发时刻。
     *
     * @return 下次触发时刻，epoch 毫秒；表达式永不再触发时返回 {@link #NO_NEXT}
     * @throws cn.hg.aifei.job.JobException 表达式为 {@code null}、空白或无法解析
     */
    long nextAfter(String expression, long epochMillis, String taskName);
}
