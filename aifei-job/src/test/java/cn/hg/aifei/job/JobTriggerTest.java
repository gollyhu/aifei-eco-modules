/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import cn.hg.aifei.job.internal.JobTrigger;
import cn.hg.aifei.job.support.TestLogs;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 触发属性校验用例：{@code internal.JobTrigger} 的 {@code of(Job, String)} 与三个静态工厂。
 *
 * <p>规则：{@code @Job} 的 {@code cron} / {@code fixedRate} / {@code fixedDelay} <b>三选一</b>（{@code 0} 与空白视为
 * 未设置），{@code fixedRate} / {@code fixedDelay} 必须 {@code >= 1}、{@code initialDelay} 必须 {@code >= 0}；
 * {@code cron} 不可与 {@code initialDelay > 0} 同时给出；判定顺序固定为越界 → 选中数 → 组合冲突。违规一律 {@link IllegalArgumentException}，消息必须同时含
 * <b>任务名</b>（类全名#方法名）与<b>属性名</b>，越界时还含<b>原值</b>，便于定位写错的那一行注解。</p>
 */
public class JobTriggerTest {

    /**
     * 用例统一使用的任务名，用于消息定位断言。
     */
    private static final String TASK = "com.acme.OrderJob#clean";

    /**
     * 装配空日志工厂。
     */
    @BeforeClass
    public static void beforeClass() {
        TestLogs.install();
    }

    // ------------------------------------------------------------------ 未设置（默认值 0）

    /**
     * 固定频率工厂收到 {@code fixedRate = 0}：视为未设置，启动失败，消息含属性名与原值。
     */
    @Test
    public void fixedRateWithoutPeriodFails() {
        assertFixedRateFails(0L, 0L, "fixedRate", "0");
    }

    /**
     * 固定延迟工厂收到 {@code fixedDelay = 0}：视为未设置，启动失败，消息含属性名与原值。
     */
    @Test
    public void fixedDelayWithoutDelayFails() {
        assertFixedDelayFails(0L, 0L, "fixedDelay", "0");
    }

    // ------------------------------------------------------------------ 负数

    /**
     * {@code fixedRate} 为负：启动失败，消息含属性名与原值。
     */
    @Test
    public void negativePeriodFails() {
        assertFixedRateFails(-5L, 0L, "fixedRate", "-5");
    }

    /**
     * {@code fixedDelay} 为负：启动失败，消息含属性名与原值。
     */
    @Test
    public void negativeDelayFails() {
        assertFixedDelayFails(-7L, 0L, "fixedDelay", "-7");
    }

    /**
     * {@code initialDelay} 为负：固定频率与固定延迟两条路径都失败，消息含属性名与原值。
     */
    @Test
    public void negativeInitialDelayFails() {
        assertFixedRateFails(1000L, -1L, "initialDelay", "-1");
        assertFixedDelayFails(1000L, -3600L, "initialDelay", "-3600");
    }

    // ------------------------------------------------------------------ cron 表达式

    /**
     * cron 工厂收到 {@code null}、空串或纯空白：启动失败，消息含任务名。
     */
    @Test
    public void blankCronExpressionFails() {
        assertCronFails(null);
        assertCronFails("");
        assertCronFails("   ");
    }

    /**
     * 空白表达式是「未设置」而不是「解析失败」：本类不做解析，故只锁定消息定位口径。
     */
    @Test
    public void blankCronMessageLocatesTask() {
        try {
            JobTrigger.cron("   ", TASK);
            fail("空白表达式应抛 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue("消息应含任务名 " + TASK + "，实际：" + e.getMessage(), e.getMessage().contains(TASK));
            assertTrue("消息应含表达式原文，实际：" + e.getMessage(), e.getMessage().contains("   "));
        }
    }

    /**
     * 判定顺序固定为「越界 → 选中数 → 组合冲突」：负值与多选同时出现时先报越界（消息为越界口径）。
     */
    @Test
    public void outOfRangeAttributeWinsOverMultipleSelection() {
        IllegalArgumentException e = expectOfFails(CronAndNegativeRateJob.class);
        assertContains(e, "fixedRate", "-5");
        assertFalse("越界优先于多选，消息不应是多选口径，实际：" + e.getMessage(),
                e.getMessage().contains("multiple trigger"));
    }

    // ------------------------------------------------------------------ 合法取值

    /**
     * 合法固定频率：{@code kind} / {@code period} / {@code initialDelay} 原样保留，
     * 其余触发方式的字段为中性值（{@code cron == null}、{@code delay == 0}）。
     */
    @Test
    public void validFixedRateKeepsValues() {
        JobTrigger trigger = JobTrigger.fixedRate(1500L, 250L, TASK);
        assertEquals("触发方式应为 FIXED_RATE", JobTrigger.Kind.FIXED_RATE, trigger.kind());
        assertEquals("period 应原样保留", 1500L, trigger.period());
        assertEquals("initialDelay 应原样保留", 250L, trigger.initialDelay());
        assertNull("固定频率不应持有表达式", trigger.cron());
        assertEquals("非固定延迟的 delay 应为 0", 0L, trigger.delay());
    }

    /**
     * 合法固定延迟：{@code kind} / {@code delay} / {@code initialDelay} 原样保留，
     * {@code period} 为中性值 {@code 0}。
     */
    @Test
    public void validFixedDelayKeepsValues() {
        JobTrigger trigger = JobTrigger.fixedDelay(800L, 100L, TASK);
        assertEquals("触发方式应为 FIXED_DELAY", JobTrigger.Kind.FIXED_DELAY, trigger.kind());
        assertEquals("delay 应原样保留", 800L, trigger.delay());
        assertEquals("initialDelay 应原样保留", 100L, trigger.initialDelay());
        assertNull("固定延迟不应持有表达式", trigger.cron());
        assertEquals("非固定频率的 period 应为 0", 0L, trigger.period());
    }

    /**
     * 合法 cron：表达式原样保留（两侧空白被去掉），三个毫秒属性一律为 {@code 0}。
     */
    @Test
    public void validCronKeepsExpression() {
        JobTrigger trigger = JobTrigger.cron(" 0 0/5 * * * ? ", TASK);
        assertEquals("触发方式应为 CRON", JobTrigger.Kind.CRON, trigger.kind());
        assertEquals("表达式应去两侧空白后原样保留", "0 0/5 * * * ?", trigger.cron());
        assertEquals("cron 无 initialDelay", 0L, trigger.initialDelay());
        assertEquals("cron 无 period", 0L, trigger.period());
        assertEquals("cron 无 delay", 0L, trigger.delay());
    }

    /**
     * 边界下限可取：{@code period = 1}、{@code delay = 1}、{@code initialDelay = 0}。
     */
    @Test
    public void lowerBoundsAreAccepted() {
        assertEquals("period = 1 应被接受", 1L, JobTrigger.fixedRate(1L, 0L, TASK).period());
        assertEquals("delay = 1 应被接受", 1L, JobTrigger.fixedDelay(1L, 0L, TASK).delay());
        assertEquals("initialDelay = 0 应被接受", 0L, JobTrigger.fixedRate(1000L, 0L, TASK).initialDelay());
        assertEquals("initialDelay = 0 应被接受", 0L, JobTrigger.fixedDelay(1000L, 0L, TASK).initialDelay());
    }

    // ------------------------------------------------------------------ @Job 属性三选一

    /**
     * 一个触发属性都没设置：启动失败，消息含任务名与三个属性名。
     */
    @Test
    public void noTriggerAttributeFails() {
        IllegalArgumentException e = expectOfFails(NoTriggerJob.class);
        assertTrue("消息应列出三个属性名，实际：" + e.getMessage(),
                e.getMessage().contains("cron, fixedRate, fixedDelay"));
    }

    /**
     * 空白 {@code cron} 视为未设置：与其余属性都未设置时按「未设置」失败（不是「表达式非法」）。
     */
    @Test
    public void blankCronIsTreatedAsUnset() {
        IllegalArgumentException e = expectOfFails(BlankCronJob.class);
        assertTrue("消息应说明须三选一，实际：" + e.getMessage(),
                e.getMessage().contains("must declare exactly one of"));
    }

    /**
     * 设置了多个触发属性：启动失败，消息按固定顺序列出选中的属性名。
     */
    @Test
    public void multipleTriggerAttributesFail() {
        IllegalArgumentException cronAndRate = expectOfFails(CronAndRateJob.class);
        assertTrue("消息应列出选中的属性名 [cron, fixedRate]，实际：" + cronAndRate.getMessage(),
                cronAndRate.getMessage().contains("[cron, fixedRate]"));

        IllegalArgumentException rateAndDelay = expectOfFails(RateAndDelayJob.class);
        assertTrue("消息应列出选中的属性名 [fixedRate, fixedDelay]，实际：" + rateAndDelay.getMessage(),
                rateAndDelay.getMessage().contains("[fixedRate, fixedDelay]"));
    }

    /**
     * {@code cron} 与 {@code initialDelay > 0} 组合冲突：启动失败，消息按组合列出两者。
     */
    @Test
    public void cronWithInitialDelayFails() {
        IllegalArgumentException e = expectOfFails(CronWithInitialDelayJob.class);
        assertTrue("消息应列出组合 [cron, initialDelay]，实际：" + e.getMessage(),
                e.getMessage().contains("[cron, initialDelay]"));
    }

    /**
     * 注解属性为负：启动失败，消息含属性名与原值（判定顺序固定为 fixedRate → fixedDelay → initialDelay）。
     */
    @Test
    public void negativeAttributesFail() {
        assertContains(expectOfFails(NegativeFixedRateJob.class), "fixedRate", "-5");
        assertContains(expectOfFails(NegativeFixedDelayJob.class), "fixedDelay", "-7");
        assertContains(expectOfFails(NegativeInitialDelayJob.class), "initialDelay", "-1");
    }

    /**
     * 恰好选中一个属性时按该属性建立触发方式：cron（{@code initialDelay = 0} 允许）、固定频率、固定延迟。
     */
    @Test
    public void singleAttributeSelectsKind() {
        JobTrigger cronTrigger = JobTrigger.of(annotationOf(CronJob.class), TASK);
        assertEquals("cron 属性的触发方式应为 CRON", JobTrigger.Kind.CRON, cronTrigger.kind());
        assertEquals("表达式应去两侧空白后原样保留", "0 0/5 * * * ?", cronTrigger.cron());
        assertEquals("cron 无 initialDelay", 0L, cronTrigger.initialDelay());

        JobTrigger rateTrigger = JobTrigger.of(annotationOf(FixedRateJob.class), TASK);
        assertEquals("fixedRate 属性的触发方式应为 FIXED_RATE", JobTrigger.Kind.FIXED_RATE, rateTrigger.kind());
        assertEquals("间隔应原样保留", 1500L, rateTrigger.period());
        assertEquals("首次延迟应原样保留", 250L, rateTrigger.initialDelay());
        assertNull("固定频率不应持有表达式", rateTrigger.cron());
        assertEquals("非固定延迟的 delay 应为 0", 0L, rateTrigger.delay());

        JobTrigger delayTrigger = JobTrigger.of(annotationOf(FixedDelayJob.class), TASK);
        assertEquals("fixedDelay 属性的触发方式应为 FIXED_DELAY", JobTrigger.Kind.FIXED_DELAY,
                delayTrigger.kind());
        assertEquals("延迟应原样保留", 800L, delayTrigger.delay());
        assertEquals("首次延迟应原样保留", 100L, delayTrigger.initialDelay());
        assertNull("固定延迟不应持有表达式", delayTrigger.cron());
        assertEquals("非固定频率的 period 应为 0", 0L, delayTrigger.period());
    }

    // ------------------------------------------------------------------ 辅助方法

    /**
     * 断言固定频率工厂失败：{@code IllegalArgumentException} + 任务名 + 属性名 + 原值。
     *
     * @param fixedRate 间隔
     * @param initialDelay 首次延迟
     * @param parameter 期望出现在消息中的属性名
     * @param value 期望出现在消息中的原值
     */
    private static void assertFixedRateFails(long fixedRate, long initialDelay, String parameter, String value) {
        try {
            JobTrigger.fixedRate(fixedRate, initialDelay, TASK);
            fail("fixedRate=" + fixedRate + ", initialDelay=" + initialDelay
                    + " 应抛 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertLocates(e, parameter, value);
        }
    }

    /**
     * 断言固定延迟工厂失败：{@code IllegalArgumentException} + 任务名 + 属性名 + 原值。
     *
     * @param fixedDelay 延迟
     * @param initialDelay 首次延迟
     * @param parameter 期望出现在消息中的属性名
     * @param value 期望出现在消息中的原值
     */
    private static void assertFixedDelayFails(long fixedDelay, long initialDelay, String parameter, String value) {
        try {
            JobTrigger.fixedDelay(fixedDelay, initialDelay, TASK);
            fail("fixedDelay=" + fixedDelay + ", initialDelay=" + initialDelay
                    + " 应抛 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertLocates(e, parameter, value);
        }
    }

    /**
     * 断言 cron 工厂对给定表达式失败。
     *
     * @param expression 表达式
     */
    private static void assertCronFails(String expression) {
        try {
            JobTrigger.cron(expression, TASK);
            fail("表达式 " + expression + " 应抛 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue("消息应含任务名 " + TASK + "，实际：" + e.getMessage(), e.getMessage().contains(TASK));
        }
    }

    /**
     * 断言异常携带定位信息，且不是其它异常类型的伪装。
     *
     * @param e 异常
     * @param parameter 期望出现在消息中的属性名
     * @param value 期望出现在消息中的原值
     */
    private static void assertLocates(IllegalArgumentException e, String parameter, String value) {
        assertContains(e, parameter, value);
        assertTrue("消息应含任务名 " + TASK + "，实际：" + e.getMessage(), e.getMessage().contains(TASK));
    }

    /**
     * 断言消息含给定片段。
     *
     * @param e 异常
     * @param parameter 期望出现在消息中的属性名
     * @param value 期望出现在消息中的原值
     */
    private static void assertContains(IllegalArgumentException e, String parameter, String value) {
        assertTrue("消息应含属性名 " + parameter + "，实际：" + e.getMessage(),
                e.getMessage().contains(parameter));
        assertTrue("消息应含原值 " + value + "，实际：" + e.getMessage(), e.getMessage().contains(value));
    }

    /**
     * 断言 {@code JobTrigger.of} 对给定测试类的 {@code run} 方法失败，并校验消息含任务名。
     *
     * @param type 测试类
     * @return 捕获到的异常
     */
    private static IllegalArgumentException expectOfFails(Class<?> type) {
        try {
            JobTrigger.of(annotationOf(type), TASK);
            fail(type.getSimpleName() + " 的注解属性应启动失败");
            return null;
        } catch (IllegalArgumentException e) {
            assertTrue("消息应含任务名 " + TASK + "，实际：" + e.getMessage(), e.getMessage().contains(TASK));
            return e;
        }
    }

    /**
     * 取测试类 {@code run} 方法上的 {@code @Job} 注解。
     *
     * @param type 测试类
     * @return 注解
     */
    private static Job annotationOf(Class<?> type) {
        try {
            Job annotation = type.getDeclaredMethod("run").getAnnotation(Job.class);
            if (annotation == null) {
                throw new IllegalStateException("测试方法缺少 @Job 注解：" + type.getName());
            }
            return annotation;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("测试方法缺失：" + type.getName() + "#run", e);
        }
    }

    // ------------------------------------------------------------------ 测试用任务类

    /**
     * 一个触发属性都没设置。
     */
    private static final class NoTriggerJob {

        /**
         * 违规：三选一全未设置。
         */
        @Job
        public void run() {
        }
    }

    /**
     * 空白 {@code cron} 视为未设置。
     */
    private static final class BlankCronJob {

        /**
         * 违规：空白表达式 + 其余属性未设置。
         */
        @Job(cron = "   ")
        public void run() {
        }
    }

    /**
     * 同时设置 {@code cron} 与 {@code fixedRate}。
     */
    private static final class CronAndRateJob {

        /**
         * 违规：多选。
         */
        @Job(cron = "0 0/5 * * * ?", fixedRate = 1000L)
        public void run() {
        }
    }

    /**
     * 同时设置 {@code fixedRate} 与 {@code fixedDelay}。
     */
    private static final class RateAndDelayJob {

        /**
         * 违规：多选。
         */
        @Job(fixedRate = 1000L, fixedDelay = 1000L)
        public void run() {
        }
    }

    /**
     * {@code cron} 与 {@code initialDelay > 0} 组合冲突。
     */
    private static final class CronWithInitialDelayJob {

        /**
         * 违规：组合冲突。
         */
        @Job(cron = "0 0/5 * * * ?", initialDelay = 1000L)
        public void run() {
        }
    }

    /**
     * {@code fixedRate} 为负。
     */
    private static final class NegativeFixedRateJob {

        /**
         * 违规：越界。
         */
        @Job(fixedRate = -5L)
        public void run() {
        }
    }

    /**
     * {@code fixedDelay} 为负。
     */
    private static final class NegativeFixedDelayJob {

        /**
         * 违规：越界。
         */
        @Job(fixedDelay = -7L)
        public void run() {
        }
    }

    /**
     * {@code initialDelay} 为负。
     */
    private static final class NegativeInitialDelayJob {

        /**
         * 违规：越界。
         */
        @Job(fixedRate = 1000L, initialDelay = -1L)
        public void run() {
        }
    }

    /**
     * 合法 cron（{@code initialDelay = 0} 允许）。
     */
    private static final class CronJob {

        /**
         * 合法任务方法。
         */
        @Job(cron = " 0 0/5 * * * ? ")
        public void run() {
        }
    }

    /**
     * 合法固定频率。
     */
    private static final class FixedRateJob {

        /**
         * 合法任务方法。
         */
        @Job(fixedRate = 1500L, initialDelay = 250L)
        public void run() {
        }
    }

    /**
     * 越界与多选同时出现：先按越界报错（判定顺序第 1 步）。
     */
    private static final class CronAndNegativeRateJob {

        /**
         * 违规：{@code fixedRate} 越界且同时选了 {@code cron}。
         */
        @Job(cron = "0 0/5 * * * ?", fixedRate = -5L)
        public void run() {
        }
    }

    /**
     * 合法固定延迟。
     */
    private static final class FixedDelayJob {

        /**
         * 合法任务方法。
         */
        @Job(fixedDelay = 800L, initialDelay = 100L)
        public void run() {
        }
    }
}
