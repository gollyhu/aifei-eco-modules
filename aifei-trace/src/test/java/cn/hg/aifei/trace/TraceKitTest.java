/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.trace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.After;
import org.junit.Test;

/**
 * TraceKit 单元测试：覆盖 trim 绑定、空白回退生成、返回值语义、生成格式契约、
 * 未绑定返回 null、clear 幂等。
 */
public class TraceKitTest {

    /**
     * 格式契约断言式：非空、仅 [0-9a-f]、固定 32 位小写十六进制。
     */
    private static final String FORMAT_REGEX = "[0-9a-f]{32}";

    /**
     * 唯一性采样次数（UUID 口径下重复概率可忽略，采样量取 1000）。
     */
    private static final int UNIQUENESS_SAMPLES = 1000;

    @After
    public void cleanUp() {
        // 测试间隔离：清理当前线程链路上下文
        TraceKit.clear();
    }

    /**
     * init(" abc ") 先 trim 再绑定，绑定值为 "abc"。
     */
    @Test
    public void initShouldTrimAndBind() {
        assertEquals("abc", TraceKit.init(" abc "));
        assertEquals("abc", TraceKit.getTraceId());
    }

    /**
     * init(null) / init("") / init("   ") 回退生成新 TraceId 并绑定。
     */
    @Test
    public void initBlankShouldFallbackToGenerate() {
        for (String blank : new String[] {null, "", "   "}) {
            String traceId = TraceKit.init(blank);
            assertNotNull("空白入参应回退生成非空 TraceId", traceId);
            assertEquals("回退生成的 TraceId 应已绑定", traceId, TraceKit.getTraceId());
            assertTrue("回退生成的 TraceId 应满足格式契约：" + traceId, traceId.matches(FORMAT_REGEX));
        }
    }

    /**
     * init 返回值恒为最终生效值：非空白入参返回 trim 后原值，空白入参返回生成值。
     */
    @Test
    public void initShouldReturnEffectiveTraceId() {
        assertEquals("abc", TraceKit.init("abc"));
        String generated = TraceKit.init();
        assertNotNull(generated);
        assertEquals(generated, TraceKit.getTraceId());
    }

    /**
     * 无参 init() 生成新 TraceId 并绑定，等价 init(null)。
     */
    @Test
    public void initWithoutArgumentShouldGenerate() {
        String traceId = TraceKit.init();
        assertNotNull("无参 init() 应生成非空 TraceId", traceId);
        assertEquals("生成的 TraceId 应已绑定", traceId, TraceKit.getTraceId());
    }

    /**
     * 生成产出满足格式契约：非空、仅 [0-9a-f]、固定 32 位小写十六进制。
     */
    @Test
    public void generatedTraceIdShouldMeetFormatContract() {
        for (int i = 0; i < 10; i++) {
            String traceId = TraceKit.init();
            assertNotNull("生成的 TraceId 不得为 null", traceId);
            assertEquals("生成的 TraceId 应为 32 位：" + traceId, 32, traceId.length());
            assertTrue("生成的 TraceId 应仅含 [0-9a-f]：" + traceId, traceId.matches(FORMAT_REGEX));
        }
    }

    /**
     * 连续生成的 TraceId 互不重复（1000 次采样无碰撞）。
     */
    @Test
    public void generatedIdsShouldBeUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < UNIQUENESS_SAMPLES; i++) {
            String traceId = TraceKit.init();
            assertTrue("生成的 TraceId 不应重复：" + traceId, seen.add(traceId));
        }
        assertEquals("采样次数应全部互不相同", UNIQUENESS_SAMPLES, seen.size());
    }

    /**
     * 未绑定时 getTraceId() 返回 null，不抛异常。
     */
    @Test
    public void getTraceIdShouldReturnNullWhenUnbound() {
        TraceKit.clear();
        assertNull("未绑定时应返回 null", TraceKit.getTraceId());
    }

    /**
     * 重复 clear() 与对未绑定线程 clear() 均幂等安全，且每次 init 生成的值互不相同。
     */
    @Test
    public void clearShouldBeIdempotent() {
        TraceKit.clear();
        assertNull(TraceKit.getTraceId());
        TraceKit.clear();
        TraceKit.clear();
        assertNull(TraceKit.getTraceId());

        String first = TraceKit.init();
        TraceKit.clear();
        String second = TraceKit.init();
        assertNotEquals("clear 后重新绑定应生成新的 TraceId", first, second);
        TraceKit.clear();
        assertNull(TraceKit.getTraceId());
    }
}
