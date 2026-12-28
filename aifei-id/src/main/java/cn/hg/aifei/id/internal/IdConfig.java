/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.id.internal;

import cn.hg.aifei.id.IdException;
import java.util.Properties;

/**
 * 配置域：配置键名、默认值与 {@code id.*} 解析校验的唯一定义点。
 *
 * <p>{@link #parse(Properties)} 只校验与生效策略相关的键：雪花策略下不读不校验号段键，号段策略下
 * 不读不校验 workerId 来源与租约键（避免切换策略时残留键导致启动失败）；无关键取默认值。解析失败抛
 * {@link IdException}，消息含键名与原值。取值对象不可变，可安全跨线程共享。非承诺 API。</p>
 */
public final class IdConfig {

    /** 模块命名前缀，{@code id.} 字面量的唯一定义点，模块锁名共用。 */
    public static final String KEY_PREFIX = "id.";
    /** 策略键。 */
    public static final String KEY_STRATEGY = "id.strategy";
    /** workerId 来源键，仅雪花策略生效。 */
    public static final String KEY_WORKER_SOURCE = "id.worker.source";
    /** workerId 租约时长键，仅雪花策略且来源为 {@code lock} 生效。 */
    public static final String KEY_WORKER_LEASE_MILLIS = "id.worker.leaseMillis";
    /** 号段长度键，仅号段策略生效。 */
    public static final String KEY_SEGMENT_STEP = "id.segment.step";
    /** 号段键名，仅号段策略生效。 */
    public static final String KEY_SEGMENT_KEY = "id.segment.key";
    /** 状态有效期键：号段取段与 cache 模式 workerId 计数共用。 */
    public static final String KEY_STATE_TTL_MILLIS = "id.state.ttlMillis";

    /** 策略取值：雪花。 */
    public static final String STRATEGY_SNOWFLAKE = "snowflake";
    /** 策略取值：号段。 */
    public static final String STRATEGY_SEGMENT = "segment";
    /** workerId 来源取值：共享计数器取模。 */
    public static final String WORKER_SOURCE_CACHE = "cache";
    /** workerId 来源取值：锁租约抢占。 */
    public static final String WORKER_SOURCE_LOCK = "lock";

    /** 策略默认值。 */
    public static final String DEFAULT_STRATEGY = STRATEGY_SNOWFLAKE;
    /** workerId 来源默认值。 */
    public static final String DEFAULT_WORKER_SOURCE = WORKER_SOURCE_CACHE;
    /** workerId 租约默认值（毫秒）。 */
    public static final long DEFAULT_WORKER_LEASE_MILLIS = 30000L;
    /** workerId 租约下界（毫秒）。 */
    public static final long MIN_WORKER_LEASE_MILLIS = 1000L;
    /** workerId 租约上界（毫秒），等于 {@link Integer#MAX_VALUE}。 */
    public static final long MAX_WORKER_LEASE_MILLIS = 2147483647L;
    /** 号段长度默认值。 */
    public static final int DEFAULT_SEGMENT_STEP = 1000;
    /** 号段长度下界。 */
    public static final int MIN_SEGMENT_STEP = 1;
    /** 号段长度上界。 */
    public static final int MAX_SEGMENT_STEP = 1000000;
    /** 号段键名默认值。 */
    public static final String DEFAULT_SEGMENT_KEY = "default";
    /** 号段键名长度上限。 */
    public static final int MAX_SEGMENT_KEY_LENGTH = 64;
    /** 状态有效期默认值：365 天（毫秒）。 */
    public static final long DEFAULT_STATE_TTL_MILLIS = 31536000000L;
    /** 状态有效期下界（毫秒）。 */
    public static final long MIN_STATE_TTL_MILLIS = 60000L;
    /** 状态有效期上界（毫秒），等于 {@code aifei-cache} 的 {@link Integer#MAX_VALUE} 秒。 */
    public static final long MAX_STATE_TTL_MILLIS = 2147483647000L;

    private final String strategy;
    private final String workerSource;
    private final long workerLeaseMillis;
    private final int segmentStep;
    private final String segmentKey;
    private final long stateTtlMillis;

    /**
     * 由 {@link #parse(Properties)} 构造不可变配置。
     *
     * @param strategy 生效策略
     * @param workerSource workerId 来源
     * @param workerLeaseMillis workerId 租约时长（毫秒）
     * @param segmentStep 号段长度
     * @param segmentKey 号段键名
     * @param stateTtlMillis 状态有效期（毫秒）
     */
    private IdConfig(String strategy, String workerSource, long workerLeaseMillis,
                     int segmentStep, String segmentKey, long stateTtlMillis) {
        this.strategy = strategy;
        this.workerSource = workerSource;
        this.workerLeaseMillis = workerLeaseMillis;
        this.segmentStep = segmentStep;
        this.segmentKey = segmentKey;
        this.stateTtlMillis = stateTtlMillis;
    }

    /**
     * 解析并校验 {@code id.*} 配置：只校验与生效策略相关的键，无关键取默认值。
     *
     * @param properties 应用配置；为 {@code null} 时按全部键缺失处理
     * @return 不可变配置对象
     * @throws IdException 枚举取值非法、数值非整数或越界、号段键名非法
     */
    public static IdConfig parse(Properties properties) {
        Properties source = properties == null ? new Properties() : properties;
        String strategy = readEnum(source, KEY_STRATEGY, DEFAULT_STRATEGY,
                STRATEGY_SNOWFLAKE, STRATEGY_SEGMENT);
        return STRATEGY_SEGMENT.equals(strategy) ? parseSegment(source, strategy)
                : parseSnowflake(source, strategy);
    }

    /** @return 生效策略 */
    public String strategy() {
        return strategy;
    }

    /**
     * 返回 workerId 来源，取值 {@code cache} / {@code lock}。
     *
     * <p>仅雪花策略生效；号段策略下恒返回默认值，该键不被读取与校验。</p>
     *
     * @return workerId 来源
     */
    public String workerSource() {
        return workerSource;
    }

    /**
     * 返回 workerId 租约时长（毫秒）。
     *
     * <p>仅雪花策略且来源为 {@code lock} 生效；其它情况恒返回默认值，该键不被读取与校验。</p>
     *
     * @return 租约时长（毫秒），生效时落在 {@code [1000, 2147483647]}
     */
    public long workerLeaseMillis() {
        return workerLeaseMillis;
    }

    /**
     * 返回号段长度。
     *
     * <p>仅号段策略生效；雪花策略下恒返回默认值，该键不被读取与校验。</p>
     *
     * @return 号段长度，生效时保证落在 {@code [1, 1000000]}
     */
    public int segmentStep() {
        return segmentStep;
    }

    /**
     * 返回号段键名。
     *
     * <p>仅号段策略生效；雪花策略下恒返回默认值，该键不被读取与校验。</p>
     *
     * @return 号段键名，生效时保证非空白、无空白字符且长度不超过 {@link #MAX_SEGMENT_KEY_LENGTH}
     */
    public String segmentKey() {
        return segmentKey;
    }

    /**
     * 返回状态有效期（毫秒），用于号段取段续期与 cache 模式 workerId 计数。
     *
     * <p>仅在「号段策略」或「雪花策略且来源为 {@code cache}」时读取与校验；其它情况恒返回默认值。</p>
     *
     * @return 状态有效期（毫秒），生效时保证落在 {@code [60000, 2147483647000]}
     */
    public long stateTtlMillis() {
        return stateTtlMillis;
    }

    private static IdConfig parseSnowflake(Properties properties, String strategy) {
        String workerSource = readEnum(properties, KEY_WORKER_SOURCE, DEFAULT_WORKER_SOURCE,
                WORKER_SOURCE_CACHE, WORKER_SOURCE_LOCK);
        long workerLeaseMillis = DEFAULT_WORKER_LEASE_MILLIS;
        long stateTtlMillis = DEFAULT_STATE_TTL_MILLIS;
        if (WORKER_SOURCE_LOCK.equals(workerSource)) {
            workerLeaseMillis = readLongInRange(properties, KEY_WORKER_LEASE_MILLIS,
                    DEFAULT_WORKER_LEASE_MILLIS, MIN_WORKER_LEASE_MILLIS, MAX_WORKER_LEASE_MILLIS);
        } else {
            stateTtlMillis = readStateTtl(properties);
        }
        return new IdConfig(strategy, workerSource, workerLeaseMillis, DEFAULT_SEGMENT_STEP,
                DEFAULT_SEGMENT_KEY, stateTtlMillis);
    }

    private static IdConfig parseSegment(Properties properties, String strategy) {
        int segmentStep = readIntInRange(properties, KEY_SEGMENT_STEP, DEFAULT_SEGMENT_STEP,
                MIN_SEGMENT_STEP, MAX_SEGMENT_STEP);
        String segmentKey = readSegmentKey(properties);
        long stateTtlMillis = readStateTtl(properties);
        return new IdConfig(strategy, DEFAULT_WORKER_SOURCE, DEFAULT_WORKER_LEASE_MILLIS,
                segmentStep, segmentKey, stateTtlMillis);
    }

    private static long readStateTtl(Properties properties) {
        return readLongInRange(properties, KEY_STATE_TTL_MILLIS, DEFAULT_STATE_TTL_MILLIS,
                MIN_STATE_TTL_MILLIS, MAX_STATE_TTL_MILLIS);
    }

    private static String readSegmentKey(Properties properties) {
        String raw = trimmed(properties, KEY_SEGMENT_KEY);
        if (raw == null) {
            return DEFAULT_SEGMENT_KEY;
        }
        if (raw.length() > MAX_SEGMENT_KEY_LENGTH) {
            throw IdErrors.configInvalidSegmentKey(KEY_SEGMENT_KEY, raw, MAX_SEGMENT_KEY_LENGTH);
        }
        for (int i = 0; i < raw.length(); i++) {
            if (Character.isWhitespace(raw.charAt(i))) {
                throw IdErrors.configInvalidSegmentKey(KEY_SEGMENT_KEY, raw, MAX_SEGMENT_KEY_LENGTH);
            }
        }
        return raw;
    }

    private static String readEnum(Properties properties, String key, String defaultValue,
                                   String... candidates) {
        String raw = trimmed(properties, key);
        if (raw == null) {
            return defaultValue;
        }
        for (String candidate : candidates) {
            if (candidate.equals(raw)) {
                return raw;
            }
        }
        throw IdErrors.configInvalidNotInEnum(key, raw, String.join(", ", candidates));
    }

    private static int readIntInRange(Properties properties, String key, int defaultValue, int min, int max) {
        String raw = trimmed(properties, key);
        if (raw == null) {
            return defaultValue;
        }
        int value = parseInt(key, raw);
        if (value < min || value > max) {
            throw IdErrors.configInvalidOutOfRange(key, raw, min, max);
        }
        return value;
    }

    private static long readLongInRange(Properties properties, String key, long defaultValue,
                                        long min, long max) {
        String raw = trimmed(properties, key);
        if (raw == null) {
            return defaultValue;
        }
        long value = parseLong(key, raw);
        if (value < min || value > max) {
            throw IdErrors.configInvalidOutOfRange(key, raw, min, max);
        }
        return value;
    }

    private static String trimmed(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null) {
            return null;
        }
        String candidate = value.trim();
        return candidate.isEmpty() ? null : candidate;
    }

    private static int parseInt(String key, String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw IdErrors.configInvalidNotInteger(key, raw);
        }
    }

    private static long parseLong(String key, String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            throw IdErrors.configInvalidNotInteger(key, raw);
        }
    }
}
