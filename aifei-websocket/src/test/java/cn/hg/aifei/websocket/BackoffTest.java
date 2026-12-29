/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.websocket.internal.Backoff;
import org.junit.Test;

/**
 * {@link Backoff} 纯函数的常量、基数序列、抖动上下界与溢出保护。
 *
 * <p>抖动随机数由调用方以 {@code r} 传入，因此全部断言可确定性复现，不依赖时钟与随机源。</p>
 */
public class BackoffTest {

    /**
     * 退避常量即内置策略：首次 500 毫秒、封顶 30 秒、抖动 20%。
     */
    @Test
    public void shouldPublishBuiltInConstants() {
        assertEquals(500L, Backoff.INITIAL_DELAY_MILLIS);
        assertEquals(30000L, Backoff.MAX_DELAY_MILLIS);
        assertEquals(0.2, Backoff.JITTER_RATIO, 0.0);
    }

    /**
     * {@code r = 0.5} 时抖动因子精确为 {@code 1.0}，结果即未加抖动的指数基数与封顶。
     */
    @Test
    public void shouldMatchBaseSequenceAtMidRandom() {
        assertEquals(500L, Backoff.delayMillis(1, 0.5));
        assertEquals(1000L, Backoff.delayMillis(2, 0.5));
        assertEquals(2000L, Backoff.delayMillis(3, 0.5));
        assertEquals(4000L, Backoff.delayMillis(4, 0.5));
        assertEquals(8000L, Backoff.delayMillis(5, 0.5));
        assertEquals(16000L, Backoff.delayMillis(6, 0.5));
        assertEquals(30000L, Backoff.delayMillis(7, 0.5));
        assertEquals(30000L, Backoff.delayMillis(8, 0.5));
    }

    /**
     * 首次重连不退避放大，直接取初始延迟。
     */
    @Test
    public void shouldUseInitialDelayOnFirstAttempt() {
        assertEquals(Backoff.INITIAL_DELAY_MILLIS, Backoff.delayMillis(1, 0.5));
        assertEquals(Math.round(Backoff.INITIAL_DELAY_MILLIS * (1.0 - Backoff.JITTER_RATIO)),
                Backoff.delayMillis(1, 0.0));
    }

    /**
     * 结果始终落在 {@code [capped × (1 - jitter), capped × (1 + jitter)]} 内，且随 {@code r} 单调不减。
     */
    @Test
    public void shouldRespectJitterBounds() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            long capped = Math.min(Backoff.INITIAL_DELAY_MILLIS * (1L << (attempt - 1)),
                    Backoff.MAX_DELAY_MILLIS);
            long lower = Math.round(capped * (1.0 - Backoff.JITTER_RATIO));
            long upper = Math.round(capped * (1.0 + Backoff.JITTER_RATIO));

            long atZero = Backoff.delayMillis(attempt, 0.0);
            long atMid = Backoff.delayMillis(attempt, 0.5);
            long nearOne = Backoff.delayMillis(attempt, 0.999999);

            assertEquals("r = 0 时应取下界", lower, atZero);
            assertTrue("r 趋近 1 时不得越过上界", nearOne <= upper);
            assertTrue("延迟必须为正", nearOne > 0L);
            assertTrue("结果应随机下界单调不减", atZero <= atMid);
            assertTrue("结果应随随机数单调不减", atMid <= nearOne);
        }
    }

    /**
     * 指数基数达到上限后一律返回上限，不受抖动上下界之外的放大。
     */
    @Test
    public void shouldCapAtMaxDelay() {
        assertEquals(Backoff.MAX_DELAY_MILLIS, Backoff.delayMillis(7, 0.5));
        assertEquals(Backoff.MAX_DELAY_MILLIS, Backoff.delayMillis(64, 0.5));
        assertEquals(Math.round(Backoff.MAX_DELAY_MILLIS * (1.0 - Backoff.JITTER_RATIO)),
                Backoff.delayMillis(64, 0.0));
        assertEquals(Math.round(Backoff.MAX_DELAY_MILLIS * (1.0 + Backoff.JITTER_RATIO)),
                Backoff.delayMillis(64, 0.999999));
    }

    /**
     * 溢出保护：{@code attempt} 取极大值时 {@code 2^(attempt - 1)} 会溢出，实现必须逐次封顶并快速返回上限。
     *
     * <p>若实现直接做 {@code long} 位移后比较，此处会得到负数或非上限值；本用例同时保证该路径不会长时间循环。</p>
     */
    @Test
    public void shouldNotOverflowOnHugeAttempt() {
        assertEquals(Backoff.MAX_DELAY_MILLIS, Backoff.delayMillis(Integer.MAX_VALUE, 0.5));
        assertEquals(Backoff.MAX_DELAY_MILLIS, Backoff.delayMillis(1000000, 0.5));
        assertTrue(Backoff.delayMillis(Integer.MAX_VALUE, 0.2) > 0L);
        assertEquals(Math.round(Backoff.MAX_DELAY_MILLIS * (1.0 - Backoff.JITTER_RATIO)),
                Backoff.delayMillis(Integer.MAX_VALUE, 0.0));
    }
}
