/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

/**
 * 指数退避与抖动的唯一定义点，退避常量也集中在此：不依赖时钟、不依赖随机源，随机数由调用方以 {@code r} 传入，
 * 便于独立单测。本类属内部实现，不是公共 API。
 *
 * <p>重连策略固定为「{@value #INITIAL_DELAY_MILLIS} 毫秒起、每次翻倍、封顶 {@value #MAX_DELAY_MILLIS} 毫秒、
 * 抖动 {@value #JITTER_RATIO}、无限重试」，不提供配置项。计算式为 {@code base = initial * 2^(attempt-1)}，
 * {@code capped = min(base, max)}，{@code factor = 1 - jitter + 2 * jitter * r}，返回 {@code round(capped * factor)}；
 * 结果下界为 {@code capped * (1 - jitter)}、上界为 {@code capped * (1 + jitter)}。</p>
 */
public final class Backoff {

    /**
     * 首次重连的退避时长（毫秒）。
     */
    public static final long INITIAL_DELAY_MILLIS = 500L;

    /**
     * 单次重连退避时长的上限（毫秒）。
     */
    public static final long MAX_DELAY_MILLIS = 30000L;

    /**
     * 退避时长的抖动比例，用于错开多个实例的重连时刻。
     */
    public static final double JITTER_RATIO = 0.2;

    /**
     * 禁止创建工具类实例。
     */
    private Backoff() {
    }

    /**
     * 计算第 {@code attempt} 次重连的退避时长。
     *
     * @param attempt 重连次数，从 {@code 1} 起
     * @param r 抖动随机数，取值 {@code [0.0, 1.0)}
     * @return 退避时长（毫秒）
     */
    public static long delayMillis(int attempt, double r) {
        long capped = cappedBase(attempt);
        double factor = 1.0 - JITTER_RATIO + 2.0 * JITTER_RATIO * r;
        return Math.round(capped * factor);
    }

    /**
     * 计算未加抖动的指数基数并封顶到上限。
     *
     * <p>逐次左移一位并检查是否已达上限：一旦 {@code base >= max} 立即返回 {@code max}，避免
     * {@code initial << (attempt - 1)} 在大 {@code attempt} 下溢出；另在移位前判断是否会跨过
     * {@link Long#MAX_VALUE} 的高位，作为绝对的溢出兜底。</p>
     *
     * @param attempt 重连次数，从 {@code 1} 起
     * @return {@code min(INITIAL_DELAY_MILLIS * 2^(attempt - 1), MAX_DELAY_MILLIS)} 的等价结果，且无溢出
     */
    private static long cappedBase(int attempt) {
        long base = INITIAL_DELAY_MILLIS;
        for (int i = 1; i < attempt; i++) {
            if (base >= MAX_DELAY_MILLIS) {
                return MAX_DELAY_MILLIS;
            }
            if (base > (Long.MAX_VALUE >> 1)) {
                return MAX_DELAY_MILLIS;
            }
            base <<= 1;
        }
        return base >= MAX_DELAY_MILLIS ? MAX_DELAY_MILLIS : base;
    }
}
