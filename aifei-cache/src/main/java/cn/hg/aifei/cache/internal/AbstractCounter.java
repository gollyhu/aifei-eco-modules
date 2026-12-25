/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.internal;

import cn.hg.aifei.cache.Counter;
import java.time.Duration;

/**
 * 本地与分布式计数实现的公共基类：承载实例元数据、计数物理 key 拼装，以及四个增减入口的模板方法。
 *
 * <p>基类保存实例级只读自述（命名空间、默认 TTL）并提供访问器；作为计数物理 key 拼装的唯一定义点；
 * 四个增减入口由本类以 {@code final} 模板方法实现，参数校验顺序（计数名 → 键 → 步长 → TTL）只写一次，
 * 子类只实现存储侧的 {@link #updateCounter}。计数名称登记与清理的载体两后端不同（进程内集合 vs
 * Redis 集合），仍由子类各自实现。</p>
 */
public abstract class AbstractCounter implements Counter {

    /**
     * 命名空间；子类拼装计数物理 key 或组合键时按名引用，故为 {@code protected}。
     */
    protected final String namespace;

    /**
     * 默认 TTL，单位毫秒。
     */
    private final long defaultTtlMillis;

    /**
     * 保存实例级配置；<b>只赋值，不校验</b>。
     *
     * <p>各子类的参数校验顺序与异常消息彼此不同（例如 Caffeine 先校验容量再校验命名空间，Redis
     * 先校验客户端再校验命名空间），校验若上移会静默改变可观察行为，因此留在子类构造器内。</p>
     *
     * @param namespace 命名空间
     * @param defaultTtlMillis 默认 TTL，单位毫秒
     */
    protected AbstractCounter(String namespace, long defaultTtlMillis) {
        this.namespace = namespace;
        this.defaultTtlMillis = defaultTtlMillis;
    }

    /**
     * 返回该实例的命名空间。
     */
    @Override
    public final String namespace() {
        return namespace;
    }

    /**
     * 返回该实例的默认 TTL。
     */
    @Override
    public final Duration ttl() {
        return Duration.ofMillis(defaultTtlMillis);
    }

    // ─────────── 计数物理 key：本类的唯一定义点 ───────────

    /**
     * 拼装计数物理 key；【实现专用】计数物理 key 格式的唯一定义处。
     *
     * @param namespace 命名空间
     * @param counterName 计数名称
     * @param key 计数键
     * @return 物理 key
     */
    public static String physicalKey(String namespace, String counterName, String key) {
        return namespace + ":" + CacheConfig.COUNTER_KEY_PREFIX + counterName + ":" + key;
    }

    // ─────────── 四个增减入口：校验顺序的唯一定义点 ───────────

    /**
     * 增加计数值，固定窗口语义。
     */
    @Override
    public final long increase(String counterName, String key, long step, Duration ttl) {
        return update(counterName, key, step, ttl, true, false);
    }

    /**
     * 增加计数值，每次命中刷新 TTL（闲置过期语义）。
     */
    @Override
    public final long increaseAndRefreshTtl(String counterName, String key, long step, Duration ttl) {
        return update(counterName, key, step, ttl, true, true);
    }

    /**
     * 减少计数值，固定窗口语义。
     */
    @Override
    public final long decrease(String counterName, String key, long step, Duration ttl) {
        return update(counterName, key, step, ttl, false, false);
    }

    /**
     * 减少计数值，每次命中刷新 TTL（闲置过期语义）。
     */
    @Override
    public final long decreaseAndRefreshTtl(String counterName, String key, long step, Duration ttl) {
        return update(counterName, key, step, ttl, false, true);
    }

    /**
     * 按「计数名 → 键 → 步长 → TTL」统一校验后委托存储侧更新；校验全部在改写存储之前完成，
     * 超限 TTL 不会改变已有计数的数值与截止点。
     */
    private long update(String counterName, String key, long step, Duration ttl,
                        boolean increase, boolean refreshTtl) {
        String validCounterName = CacheValidator.requireCounterName(counterName);
        String validKey = CacheValidator.requireKey(key);
        long validStep = CacheValidator.requireCounterStep(step);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        return updateCounter(validCounterName, validKey, validStep, ttlMillis, increase, refreshTtl);
    }

    /**
     * 存储侧更新计数值；【实现专用】入参已完成校验，实现类不得重复校验或改写校验顺序。
     *
     * @param counterName 已校验的计数名称
     * @param key 已校验的计数键
     * @param step 已校验的正步长
     * @param ttlMillis 已校验的有效期，单位毫秒
     * @param increase {@code true} 为增加，{@code false} 为减少
     * @param refreshTtl {@code true} 为闲置过期（刷新 TTL），{@code false} 为固定窗口
     * @return 更新后的计数值
     */
    protected abstract long updateCounter(String counterName, String key, long step, long ttlMillis,
                                          boolean increase, boolean refreshTtl);
}
