/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.hg.aifei.job.Job;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 触发方式的不可变值对象，同时是 {@link Job} 属性三选一与越界校验的唯一定义点。
 *
 * <p>三种触发方式语义单义：{@link Kind#CRON} 只持有表达式，{@link Kind#FIXED_RATE} 只持有间隔，{@link Kind#FIXED_DELAY}
 * 只持有延迟；{@code initialDelay} 只对固定频率 / 固定延迟有意义且只影响首次。属性越界、未设置、多选与组合冲突在
 * {@link #of(Job, String)} 内经 {@link JobErrors} 抛 {@link IllegalArgumentException}；表达式合法性由
 * {@link CronCalculator} 校验，不在本类。</p>
 */
public final class JobTrigger {

    /** 触发方式。 */
    public enum Kind {

        /** 按 cron 表达式触发。 */
        CRON,

        /** 以上次开始执行为基准的固定频率触发。 */
        FIXED_RATE,

        /** 以上次结束为基准的固定延迟触发。 */
        FIXED_DELAY
    }

    /** 注解属性名常量，只在错误消息里使用。 */
    private static final String PARAM_CRON = "cron";

    private static final String PARAM_FIXED_RATE = "fixedRate";

    private static final String PARAM_FIXED_DELAY = "fixedDelay";

    private static final String PARAM_INITIAL_DELAY = "initialDelay";

    /** 期望规则描述常量，只在错误消息里使用。 */
    private static final String RULE_POSITIVE = ">= 1 (milliseconds)";

    private static final String RULE_NON_NEGATIVE = ">= 0 (milliseconds)";

    private final Kind kind;

    /** cron 表达式，仅 {@link Kind#CRON} 非 {@code null}。 */
    private final String cron;

    /** 固定频率的间隔，单位毫秒；非 {@link Kind#FIXED_RATE} 为 {@code 0}。 */
    private final long period;

    /** 固定延迟的延迟，单位毫秒；非 {@link Kind#FIXED_DELAY} 为 {@code 0}。 */
    private final long delay;

    /** 首次触发延迟，单位毫秒；{@link Kind#CRON} 恒为 {@code 0}。 */
    private final long initialDelay;

    /** 禁止外部构造，只能经 {@link #of(Job, String)} 与三个静态工厂创建。 */
    private JobTrigger(Kind kind, String cron, long period, long delay, long initialDelay) {
        this.kind = kind;
        this.cron = cron;
        this.period = period;
        this.delay = delay;
        this.initialDelay = initialDelay;
    }

    /**
     * 按注解属性建立触发方式：判定顺序固定为越界 → 选中数 → 组合冲突 → 建立触发方式。
     *
     * @param annotation 任务方法上的注解
     * @param taskName 任务名，仅用于错误消息定位
     * @return 触发方式
     * @throws IllegalArgumentException 属性越界、一个触发属性都没设置、设置了多个触发属性、cron 与
     *         {@code initialDelay > 0} 冲突
     */
    public static JobTrigger of(Job annotation, String taskName) {
        if (annotation.fixedRate() < 0L) {
            throw JobErrors.illegalParameter(taskName, PARAM_FIXED_RATE, annotation.fixedRate(), RULE_POSITIVE);
        }
        if (annotation.fixedDelay() < 0L) {
            throw JobErrors.illegalParameter(taskName, PARAM_FIXED_DELAY, annotation.fixedDelay(), RULE_POSITIVE);
        }
        if (annotation.initialDelay() < 0L) {
            throw JobErrors.illegalParameter(taskName, PARAM_INITIAL_DELAY, annotation.initialDelay(),
                    RULE_NON_NEGATIVE);
        }
        boolean cronSelected = !annotation.cron().trim().isEmpty();
        boolean rateSelected = annotation.fixedRate() >= 1L;
        boolean delaySelected = annotation.fixedDelay() >= 1L;
        int selected = (cronSelected ? 1 : 0) + (rateSelected ? 1 : 0) + (delaySelected ? 1 : 0);
        if (selected == 0) {
            throw JobErrors.noTrigger(taskName);
        }
        if (selected > 1) {
            throw JobErrors.multipleTriggers(taskName, selectedAttributes(cronSelected, rateSelected, delaySelected));
        }
        if (cronSelected) {
            if (annotation.initialDelay() > 0L) {
                throw JobErrors.multipleTriggers(taskName, Arrays.asList(PARAM_CRON, PARAM_INITIAL_DELAY));
            }
            return cron(annotation.cron(), taskName);
        }
        if (rateSelected) {
            return fixedRate(annotation.fixedRate(), annotation.initialDelay(), taskName);
        }
        return fixedDelay(annotation.fixedDelay(), annotation.initialDelay(), taskName);
    }

    /** 构造 cron 触发方式：表达式两侧空白被去掉后保存，{@code null} 或空白抛 {@code IllegalArgumentException}。 */
    public static JobTrigger cron(String expression, String taskName) {
        if (expression == null || expression.trim().isEmpty()) {
            throw JobErrors.illegalCron(taskName, expression, null);
        }
        return new JobTrigger(Kind.CRON, expression.trim(), 0L, 0L, 0L);
    }

    /** 构造固定频率触发方式：{@code fixedRate} 毫秒且 {@code >= 1}、{@code initialDelay} 毫秒且 {@code >= 0}，越界抛 {@code IllegalArgumentException}。 */
    public static JobTrigger fixedRate(long fixedRate, long initialDelay, String taskName) {
        requirePositive(PARAM_FIXED_RATE, fixedRate, taskName);
        requireNonNegative(PARAM_INITIAL_DELAY, initialDelay, taskName);
        return new JobTrigger(Kind.FIXED_RATE, null, fixedRate, 0L, initialDelay);
    }

    /** 构造固定延迟触发方式：{@code fixedDelay} 毫秒且 {@code >= 1}、{@code initialDelay} 毫秒且 {@code >= 0}，越界抛 {@code IllegalArgumentException}。 */
    public static JobTrigger fixedDelay(long fixedDelay, long initialDelay, String taskName) {
        requirePositive(PARAM_FIXED_DELAY, fixedDelay, taskName);
        requireNonNegative(PARAM_INITIAL_DELAY, initialDelay, taskName);
        return new JobTrigger(Kind.FIXED_DELAY, null, 0L, fixedDelay, initialDelay);
    }

    /** @return 触发方式 */
    public Kind kind() {
        return kind;
    }

    /** @return cron 表达式；非 {@link Kind#CRON} 返回 {@code null} */
    public String cron() {
        return cron;
    }

    /** @return 固定频率的间隔，单位毫秒；非 {@link Kind#FIXED_RATE} 返回 {@code 0} */
    public long period() {
        return period;
    }

    /** @return 固定延迟的延迟，单位毫秒；非 {@link Kind#FIXED_DELAY} 返回 {@code 0} */
    public long delay() {
        return delay;
    }

    /** @return 首次触发延迟，单位毫秒；{@link Kind#CRON} 返回 {@code 0} */
    public long initialDelay() {
        return initialDelay;
    }

    /** 列出被选中的触发属性名，顺序固定为 cron → fixedRate → fixedDelay。 */
    private static List<String> selectedAttributes(boolean cronSelected, boolean rateSelected,
            boolean delaySelected) {
        List<String> attributes = new ArrayList<>(3);
        if (cronSelected) {
            attributes.add(PARAM_CRON);
        }
        if (rateSelected) {
            attributes.add(PARAM_FIXED_RATE);
        }
        if (delaySelected) {
            attributes.add(PARAM_FIXED_DELAY);
        }
        return attributes;
    }

    /** 校验取值 {@code >= 1}，越界经 {@link JobErrors#illegalParameter} 抛出。 */
    private static void requirePositive(String parameter, long value, String taskName) {
        if (value < 1L) {
            throw JobErrors.illegalParameter(taskName, parameter, value, RULE_POSITIVE);
        }
    }

    /** 校验取值 {@code >= 0}，越界经 {@link JobErrors#illegalParameter} 抛出。 */
    private static void requireNonNegative(String parameter, long value, String taskName) {
        if (value < 0L) {
            throw JobErrors.illegalParameter(taskName, parameter, value, RULE_NON_NEGATIVE);
        }
    }
}
