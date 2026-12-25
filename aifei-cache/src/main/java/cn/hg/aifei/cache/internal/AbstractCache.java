/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.internal;

import cn.hg.aifei.cache.Cache;
import cn.hg.aifei.cache.CacheKeyMatchType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 本地与分布式缓存实现的公共基类：承载实例元数据、存储值编解码与物理 key 拼装，以及需要两后端共用
 * 校验顺序的模板方法。
 *
 * <p>基类做三件事：保存实例级只读自述（命名空间、默认 TTL、{@code cacheNull}）并提供访问器；作为哨兵
 * 编解码与物理 key 拼装的唯一定义点；以 {@code final} 模板方法集中承载写路径（{@code put} /
 * {@code putIfAbsent} / {@code expire}）、条件操作与 {@code keys} 的入口校验顺序与空值转换，并把
 * 「筛选 → 排序 → 分页」收在同一处。存储读写、清理、计数等能力一律由子类实现。</p>
 */
public abstract class AbstractCache implements Cache {

    /**
     * 命名空间；子类拼装物理 key 与组合键时按名引用，故为 {@code protected}。
     */
    protected final String namespace;

    /**
     * 默认 TTL，单位毫秒。
     */
    private final long defaultTtlMillis;

    /**
     * 是否缓存 {@code null} 值。
     */
    private final boolean cacheNull;

    /**
     * 保存实例级配置；<b>只赋值，不校验</b>。
     *
     * <p>各子类的参数校验顺序与异常消息彼此不同（例如 Caffeine 先校验容量再校验命名空间，Redis
     * 先校验配置非空再校验命名空间），校验若上移会静默改变可观察行为，因此留在子类构造器内。</p>
     *
     * @param namespace 命名空间
     * @param defaultTtlMillis 默认 TTL，单位毫秒
     * @param cacheNull 是否缓存 {@code null} 值
     */
    protected AbstractCache(String namespace, long defaultTtlMillis, boolean cacheNull) {
        this.namespace = namespace;
        this.defaultTtlMillis = defaultTtlMillis;
        this.cacheNull = cacheNull;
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

    /**
     * 返回该实例是否缓存 {@code null} 值。
     */
    @Override
    public final boolean cacheNull() {
        return cacheNull;
    }

    // ─────────── 存储值编解码与物理 key：本类的唯一定义点 ───────────

    /**
     * 业务值转换为实际写入存储的值；【实现专用】唯一决策点，实现类不得自行判断。
     *
     * <p>非 {@code null} 值原样返回；{@code null} 且 {@code cacheNull = true} 时返回哨兵
     * {@link NullValue#INSTANCE}；{@code null} 且 {@code cacheNull = false} 时返回 {@code null}，
     * 表示该值不应写入存储，调用方必须跳过写入且不抛异常。「不写入」= 保持现状，目标 key 上既有
     * 的值不受影响。</p>
     *
     * @param value 业务值
     * @param cacheNull 是否缓存 {@code null} 值
     * @return 实际写入存储的值；返回 {@code null} 表示不应写入
     */
    public static Object toStoredValue(Object value, boolean cacheNull) {
        if (value != null) {
            return value;
        }
        return cacheNull ? NullValue.INSTANCE : null;
    }

    /**
     * 存储值转换为业务值，命中哨兵时对调用方透明地返回 {@code null}；【实现专用】存储值解码的
     * 唯一定义点，实现类不得自行判断。
     *
     * @param stored 存储值
     * @param <T> 期望的值类型
     * @return 业务值
     */
    @SuppressWarnings("unchecked")
    public static <T> T fromStoredValue(Object stored) {
        return stored == NullValue.INSTANCE ? null : (T) stored;
    }

    /**
     * 拼装缓存物理 key；【实现专用】物理 key 格式的唯一定义处。
     *
     * @param namespace 命名空间
     * @param cacheName 缓存名
     * @param key 缓存键
     * @return 物理 key
     */
    public static String physicalKey(String namespace, String cacheName, String key) {
        return namespace + ":" + cacheName + ":" + key;
    }

    // ─────────── 写路径入口：校验顺序与空值转换的唯一定义点 ───────────

    /**
     * 写入带有效期的缓存值：先按「缓存名 → 键 → TTL」校验并转换存储值，再委托存储侧写入；值被判定为
     * 不写入（转换结果为 {@code null}）时直接返回，不发命令、不登记名称。
     */
    @Override
    public final void put(String cacheName, String key, Object value, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        Object stored = toStoredValue(value, cacheNull());
        if (stored != null) {
            doPut(validCacheName, validKey, stored, ttlMillis);
        }
    }

    /**
     * 仅当缓存项不存在或已过期时写入：校验顺序与空值转换同 {@link #put}；值被判定为不写入时返回
     * {@code false}，且不调用存储侧。
     */
    @Override
    public final boolean putIfAbsent(String cacheName, String key, Object value, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        Object stored = toStoredValue(value, cacheNull());
        return stored != null && doPutIfAbsent(validCacheName, validKey, stored, ttlMillis);
    }

    /**
     * 重设已存在且未过期缓存项的剩余有效期：先按「缓存名 → 键 → TTL」校验，再委托存储侧续期。
     */
    @Override
    public final boolean expire(String cacheName, String key, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        return doExpire(validCacheName, validKey, ttlMillis);
    }

    /**
     * 存储侧执行写入；【实现专用】入参已完成校验、存储值已转换，实现类只做存储写入与名称登记。
     *
     * @param cacheName 已校验的缓存名
     * @param key 已校验的缓存键
     * @param stored 已转换的存储值，非 {@code null}
     * @param ttlMillis 已校验的有效期，单位毫秒
     */
    protected abstract void doPut(String cacheName, String key, Object stored, long ttlMillis);

    /**
     * 存储侧执行「不存在才写入」；【实现专用】入参已完成校验、存储值已转换，命中已存在项时不得覆盖
     * 原值、不得重置原 TTL、不得登记名称。
     *
     * @param cacheName 已校验的缓存名
     * @param key 已校验的缓存键
     * @param stored 已转换的存储值，非 {@code null}
     * @param ttlMillis 已校验的有效期，单位毫秒
     * @return 实际写入时 {@code true}；命中已存在项时 {@code false}
     */
    protected abstract boolean doPutIfAbsent(String cacheName, String key, Object stored, long ttlMillis);

    /**
     * 存储侧执行续期；【实现专用】入参已完成校验，不存在或已过期时返回 {@code false} 且不复活该项。
     *
     * @param cacheName 已校验的缓存名
     * @param key 已校验的缓存键
     * @param ttlMillis 已校验的有效期，单位毫秒
     * @return 续期成功时 {@code true}；不存在或已过期时 {@code false}
     */
    protected abstract boolean doExpire(String cacheName, String key, long ttlMillis);

    // ─────────── 条件操作入口：校验顺序的唯一定义点 ───────────

    /**
     * 条件删除：先按「缓存名 → 键 → 期望值」校验，再委托存储侧执行；校验先于能力检查。
     */
    @Override
    public final boolean removeIfEquals(String cacheName, String key, Object expectedValue) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        CacheValidator.requireExpectedValue(expectedValue);
        return doCasRemove(validCacheName, validKey, expectedValue);
    }

    /**
     * 条件续期：先按「缓存名 → 键 → 期望值 → TTL」校验，再委托存储侧执行；校验先于能力检查。
     */
    @Override
    public final boolean expireIfEquals(String cacheName, String key, Object expectedValue, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        CacheValidator.requireExpectedValue(expectedValue);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        return doCasExpire(validCacheName, validKey, expectedValue, ttlMillis);
    }

    /**
     * 存储侧执行条件删除；【实现专用】入参已完成校验，不支持的后端在此抛
     * {@link UnsupportedOperationException}。
     *
     * @param cacheName 已校验的缓存名
     * @param key 已校验的缓存键
     * @param expectedValue 已校验的非空期望值
     * @return 值匹配并删除成功时 {@code true}
     */
    protected abstract boolean doCasRemove(String cacheName, String key, Object expectedValue);

    /**
     * 存储侧执行条件续期；【实现专用】入参已完成校验，不支持的后端在此抛
     * {@link UnsupportedOperationException}。
     *
     * @param cacheName 已校验的缓存名
     * @param key 已校验的缓存键
     * @param expectedValue 已校验的非空期望值
     * @param ttlMillis 已校验的有效期，单位毫秒
     * @return 值匹配并续期成功时 {@code true}
     */
    protected abstract boolean doCasExpire(String cacheName, String key, Object expectedValue, long ttlMillis);

    // ─────────── keys 入口与分页：校验、筛选、排序、分页的唯一定义点 ───────────

    /**
     * 键分页入口：先按「缓存名 → offset → limit → 匹配类型」校验，再收集业务 key 并分页。
     */
    @Override
    public final List<String> keys(String cacheName, int offset, int limit, String pattern,
                                   CacheKeyMatchType matchType) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        CacheValidator.requireOffset(offset);
        CacheValidator.requireLimit(limit);
        CacheValidator.requireMatchType(matchType);
        List<String> keys = collectKeys(validCacheName, pattern, matchType);
        return page(keys, offset, limit, pattern, matchType);
    }

    /**
     * 收集该缓存名下的业务 key（未精确筛选、未排序）；【实现专用】{@code pattern} 与
     * {@code matchType} 仅可用于缩小收集范围（如 Redis 的 glob 下推），精确筛选由基类完成。
     *
     * @param cacheName 已校验的缓存名
     * @param pattern 匹配串；{@code null} 或空串表示不筛选
     * @param matchType 匹配类型
     * @return 业务 key 集合，顺序不限
     */
    protected abstract List<String> collectKeys(String cacheName, String pattern, CacheKeyMatchType matchType);

    /**
     * 对键集合做「筛选 + 字典序排序 + 分页」：{@code pattern} 为 {@code null} 或空串时跳过筛选；
     * {@code offset} 是跳过的条数、{@code limit} 是返回条数上限，越界自动截断，不抛异常。
     */
    private static List<String> page(List<String> keys, int offset, int limit,
                                     String pattern, CacheKeyMatchType matchType) {
        boolean filtering = pattern != null && !pattern.isEmpty();
        List<String> matched = new ArrayList<>();
        for (String key : keys) {
            if (!filtering || matches(key, pattern, matchType)) {
                matched.add(key);
            }
        }
        Collections.sort(matched);
        if (offset >= matched.size()) {
            return Collections.emptyList();
        }
        int count = Math.min(limit, matched.size() - offset);
        return new ArrayList<>(matched.subList(offset, offset + count));
    }

    /**
     * 按匹配类型判定键与匹配串是否吻合，匹配基于键的字符串形态。
     */
    private static boolean matches(String key, String pattern, CacheKeyMatchType matchType) {
        switch (matchType) {
            case EQUALS:
                return key.equals(pattern);
            case STARTS_WITH:
                return key.startsWith(pattern);
            case ENDS_WITH:
                return key.endsWith(pattern);
            case CONTAINS:
            default:
                return key.contains(pattern);
        }
    }
}
