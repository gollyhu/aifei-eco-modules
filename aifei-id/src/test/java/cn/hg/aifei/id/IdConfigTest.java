/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.id;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import cn.hg.aifei.id.internal.IdConfig;
import java.util.Properties;
import org.junit.Test;

/**
 * 配置域单元测试：6 个配置键的默认值、生效范围、边界值与全部非法取值的消息逐字断言。
 *
 * <p>覆盖配置缺失 / 越界 / 非整数（parse 层）以及与生效策略无关的键
 * 不读、不校验。装配层的「启动期拒绝且不留半装配」属装配入口职责。</p>
 *
 * <p>消息断言一律按固定文案逐字比对，避免用常量拼期望值——拼装式期望值会跟着实现的措辞漂移，
 * 失去逐字对齐的意义。</p>
 */
public class IdConfigTest {

    // ─────────── 默认值与生效范围 ───────────

    /**
     * 雪花策略：配置整体缺失时全部取默认值，workerId 来源默认为 cache，号段键不生效。
     */
    @Test
    public void snowflakeDefaults() {
        IdConfig config = IdConfig.parse(null);
        assertEquals("snowflake", config.strategy());
        assertEquals("cache", config.workerSource());
        assertEquals(30000L, config.workerLeaseMillis());
        assertEquals(1000, config.segmentStep());
        assertEquals("default", config.segmentKey());
        assertEquals(31536000000L, config.stateTtlMillis());
    }

    /**
     * 号段策略：号段键取默认值，workerId 来源与租约键不生效。
     */
    @Test
    public void segmentDefaults() {
        IdConfig config = IdConfig.parse(props("id.strategy", "segment"));
        assertEquals("segment", config.strategy());
        assertEquals(1000, config.segmentStep());
        assertEquals("default", config.segmentKey());
        assertEquals(31536000000L, config.stateTtlMillis());
        assertEquals("cache", config.workerSource());
        assertEquals(30000L, config.workerLeaseMillis());
    }

    /**
     * 取值两端空白被剥离；配成空白等同未配置，回退默认值。
     */
    @Test
    public void valuesAreTrimmed() {
        assertEquals(60000L, IdConfig.parse(props("id.worker.source", "lock",
                "id.worker.leaseMillis", " 60000 ")).workerLeaseMillis());
        assertEquals("cache", IdConfig.parse(props("id.worker.source", "   ")).workerSource());
    }

    // ─────────── 枚举键 ───────────

    /**
     * 策略取值不在允许集合内。
     */
    @Test
    public void invalidStrategyRejected() {
        assertEquals("id.strategy must be one of [snowflake, segment], but was: snow",
                messageOf(props("id.strategy", "snow")));
    }

    /**
     * workerId 来源取值不在允许集合内。
     */
    @Test
    public void invalidWorkerSourceRejected() {
        assertEquals("id.worker.source must be one of [cache, lock], but was: redis",
                messageOf(props("id.worker.source", "redis")));
    }

    /**
     * 已移除的 config 来源被明确拒绝，枚举候选仅含 [cache, lock]。
     */
    @Test
    public void configWorkerSourceRejected() {
        assertEquals("id.worker.source must be one of [cache, lock], but was: config",
                messageOf(props("id.worker.source", "config")));
    }

    // ─────────── 租约时长 ───────────

    /**
     * 租约时长超出闭区间 [1000, 2147483647]。
     */
    @Test
    public void leaseOutOfRangeRejected() {
        assertEquals("id.worker.leaseMillis must be in [1000, 2147483647], but was: 999",
                messageOf(props("id.worker.source", "lock", "id.worker.leaseMillis", "999")));
        assertEquals("id.worker.leaseMillis must be in [1000, 2147483647], but was: 2147483648",
                messageOf(props("id.worker.source", "lock", "id.worker.leaseMillis", "2147483648")));
    }

    /**
     * 租约闭区间两端合法，缺省取默认值。
     */
    @Test
    public void leaseBoundaryAccepted() {
        assertEquals(1000L, IdConfig.parse(props("id.worker.source", "lock",
                "id.worker.leaseMillis", "1000")).workerLeaseMillis());
        assertEquals(2147483647L, IdConfig.parse(props("id.worker.source", "lock",
                "id.worker.leaseMillis", "2147483647")).workerLeaseMillis());
        assertEquals(30000L, IdConfig.parse(props("id.worker.source", "lock")).workerLeaseMillis());
    }

    /**
     * 租约时长不是整数。
     */
    @Test
    public void leaseNotIntegerRejected() {
        assertEquals("id.worker.leaseMillis must be an integer, but was: 1.5s",
                messageOf(props("id.worker.source", "lock", "id.worker.leaseMillis", "1.5s")));
    }

    // ─────────── 号段长度 ───────────

    /**
     * 号段长度越界被拒，闭区间两端取值合法。
     */
    @Test
    public void segmentStepOutOfRangeRejected() {
        assertEquals("id.segment.step must be in [1, 1000000], but was: 0",
                messageOf(props("id.strategy", "segment", "id.segment.step", "0")));
        assertEquals("id.segment.step must be in [1, 1000000], but was: 1000001",
                messageOf(props("id.strategy", "segment", "id.segment.step", "1000001")));
        assertEquals(1, IdConfig.parse(props("id.strategy", "segment",
                "id.segment.step", "1")).segmentStep());
        assertEquals(1000000, IdConfig.parse(props("id.strategy", "segment",
                "id.segment.step", "1000000")).segmentStep());
    }

    /**
     * 场景 16：号段长度不是整数。
     */
    @Test
    public void segmentStepNotIntegerRejected() {
        assertEquals("id.segment.step must be an integer, but was: 1k",
                messageOf(props("id.strategy", "segment", "id.segment.step", "1k")));
    }

    // ─────────── 号段键名 ───────────

    /**
     * 号段键名超过 64 字符上限或含空白字符均被拒绝。
     */
    @Test
    public void segmentKeyInvalidRejected() {
        String longKey = repeat('k', 65);
        assertEquals("id.segment.key must be non-blank, without whitespace and no longer than "
                + "64 chars, but was: " + longKey,
                messageOf(props("id.strategy", "segment", "id.segment.key", longKey)));
        assertEquals("id.segment.key must be non-blank, without whitespace and no longer than "
                + "64 chars, but was: order id",
                messageOf(props("id.strategy", "segment", "id.segment.key", "order id")));
    }

    /**
     * 号段键名配成空白回退默认值，长度上限本身合法。
     */
    @Test
    public void segmentKeyBlankFallsBackToDefault() {
        assertEquals("default", IdConfig.parse(props("id.strategy", "segment",
                "id.segment.key", "   ")).segmentKey());
        String maxKey = repeat('k', 64);
        assertEquals(maxKey, IdConfig.parse(props("id.strategy", "segment",
                "id.segment.key", maxKey)).segmentKey());
    }

    // ─────────── 状态有效期 ───────────

    /**
     * 状态有效期越界被拒，闭区间两端取值合法。
     */
    @Test
    public void stateTtlOutOfRangeRejected() {
        assertEquals("id.state.ttlMillis must be in [60000, 2147483647000], but was: 59999",
                messageOf(props("id.strategy", "segment", "id.state.ttlMillis", "59999")));
        assertEquals("id.state.ttlMillis must be in [60000, 2147483647000], but was: 2147483647001",
                messageOf(props("id.strategy", "segment", "id.state.ttlMillis", "2147483647001")));
        assertEquals(60000L, IdConfig.parse(props("id.strategy", "segment",
                "id.state.ttlMillis", "60000")).stateTtlMillis());
        assertEquals(2147483647000L, IdConfig.parse(props("id.strategy", "segment",
                "id.state.ttlMillis", "2147483647000")).stateTtlMillis());
    }

    /**
     * 场景 16：状态有效期不是整数。
     */
    @Test
    public void stateTtlNotIntegerRejected() {
        assertEquals("id.state.ttlMillis must be an integer, but was: 1d",
                messageOf(props("id.strategy", "segment", "id.state.ttlMillis", "1d")));
    }

    /**
     * {@code source=cache} 时状态有效期生效并被校验（它同时是 workerId 计数的 TTL）。
     */
    @Test
    public void cacheWorkerSourceReadsStateTtl() {
        IdConfig config = IdConfig.parse(props("id.worker.source", "cache",
                "id.state.ttlMillis", "120000"));
        assertEquals(120000L, config.stateTtlMillis());
        assertEquals("id.state.ttlMillis must be in [60000, 2147483647000], but was: 1",
                messageOf(props("id.worker.source", "cache", "id.state.ttlMillis", "1")));
    }

    /**
     * 状态有效期在「雪花 + lock」下不生效，非法取值也不校验。
     */
    @Test
    public void stateTtlIgnoredWhenNotEffective() {
        IdConfig config = IdConfig.parse(props("id.worker.source", "lock", "id.state.ttlMillis", "1"));
        assertEquals(31536000000L, config.stateTtlMillis());
    }

    // ─────────── 无关键忽略 ───────────

    /**
     * 号段策略下 {@code id.worker.*} 不读、不校验。
     */
    @Test
    public void workerKeysIgnoredUnderSegment() {
        IdConfig config = IdConfig.parse(props("id.strategy", "segment",
                "id.worker.source", "bogus", "id.worker.leaseMillis", "1"));
        assertEquals("segment", config.strategy());
        assertEquals("cache", config.workerSource());
        assertEquals(30000L, config.workerLeaseMillis());
    }

    /**
     * 雪花策略下 {@code id.segment.*} 不读、不校验。
     */
    @Test
    public void segmentKeysIgnoredUnderSnowflake() {
        IdConfig config = IdConfig.parse(props("id.segment.step", "0",
                "id.segment.key", "order id"));
        assertEquals("snowflake", config.strategy());
        assertEquals(1000, config.segmentStep());
        assertEquals("default", config.segmentKey());
    }

    // ─────────── 工具 ───────────

    /**
     * 以键值对构造配置。
     *
     * @param keyValues 交替出现的键与值
     * @return 配置对象
     */
    private static Properties props(String... keyValues) {
        Properties properties = new Properties();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            properties.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return properties;
    }

    /**
     * 解析配置并返回异常消息。
     *
     * @param properties 配置；允许为 {@code null}
     * @return 抛出的异常消息
     */
    private static String messageOf(Properties properties) {
        try {
            IdConfig.parse(properties);
            fail("该配置应被拒绝，实际解析成功：" + properties);
            return null;
        } catch (IdException e) {
            assertTrue("异常消息不能为空", e.getMessage() != null && !e.getMessage().isEmpty());
            return e.getMessage();
        }
    }

    /**
     * 生成重复字符组成的字符串。
     *
     * @param c 字符
     * @param length 重复次数
     * @return 重复串
     */
    private static String repeat(char c, int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(c);
        }
        return builder.toString();
    }
}
