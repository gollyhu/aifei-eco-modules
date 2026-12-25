/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.internal;

import cn.hg.aifei.cache.Cache;
import cn.hg.aifei.cache.Counter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cache 实例注册表：持有「实例名 → (Cache, Counter)」，是 {@code CacheKit} / {@code CounterKit} 取用实例
 * 的唯一数据源。
 *
 * <p>注册表在启动后只读：写路径（{@link #register} / {@link #clear}）在锁内整体替换一个不可变快照，
 * 取用路径无锁读取该快照，因此每次静态门面调用不取锁、不重复校验实例名。</p>
 */
public final class CacheManager {

    /**
     * 写路径互斥锁，register / clear 共用；取用路径不取锁。
     */
    private static final Object LOCK = new Object();

    /**
     * 实例名到 (Cache, Counter) 的不可变快照，保持注册顺序以便异常消息稳定；{@code null} 表示尚未注册过
     * 实例，{@link #clear()} 复位为 {@code null}。
     */
    private static volatile Map<String, Entry> snapshot;

    /**
     * 禁止创建工具类实例。
     */
    private CacheManager() {
    }

    /**
     * 注册一个实例：登记 {@code Cache} 并派生其同源 {@code Counter}，同时完成唯一名排他校验。
     *
     * <p>校验顺序固定：实例名 → 装配结果与 {@code cache} 非空 → 实现包内
     * {@link CacheProviders.CounterSource} → 同名重复（抛 {@link IllegalStateException}）→ 排他 →
     * 派生出的 {@code counter} 非空。</p>
     *
     * @param instanceName 实例名
     * @param instance 该实例的装配结果（缓存实现与唯一名）
     */
    public static void register(String instanceName, CacheProviders.Instance instance) {
        synchronized (LOCK) {
            CacheConfig.requireRegisteredInstanceName(instanceName);
            if (instance == null || instance.cache() == null) {
                throw new IllegalArgumentException("cache can not be null");
            }
            Cache cache = instance.cache();
            if (!(cache instanceof CacheProviders.CounterSource)) {
                throw new IllegalArgumentException(
                        "Unsupported cache implementation for automatic counter creation: "
                                + cache.getClass().getName()
                );
            }
            Map<String, Entry> current = currentEntries();
            if (current.containsKey(instanceName)) {
                throw new IllegalStateException("instance name already registered: " + instanceName);
            }
            requireExclusiveKeySpace(instanceName, instance.uniqueName(), cache, current);
            Counter counter = ((CacheProviders.CounterSource) cache).createCounter();
            if (counter == null) {
                throw new IllegalArgumentException("counter can not be null");
            }
            Map<String, Entry> next = new LinkedHashMap<>(current);
            next.put(instanceName, new Entry(cache, counter, instance.uniqueName()));
            snapshot = Collections.unmodifiableMap(next);
        }
    }

    /**
     * 校验「唯一名 + {@code namespace}」在注册表内唯一：两者都相同即冲突。唯一名由装配结果
     * {@link CacheProviders.Instance#uniqueName()} 传入；为 {@code null} 或空白的实例不参与排他判定。
     */
    private static void requireExclusiveKeySpace(String instanceName, String uniqueName, Cache cache,
                                                 Map<String, Entry> entries) {
        if (isNotParticipating(uniqueName)) {
            return;
        }
        String namespace = cache.namespace();
        for (Map.Entry<String, Entry> existing : entries.entrySet()) {
            Entry entry = existing.getValue();
            if (isNotParticipating(entry.uniqueName)) {
                continue;
            }
            if (uniqueName.equals(entry.uniqueName) && namespace.equals(entry.cache.namespace())) {
                throw new IllegalArgumentException(
                        "duplicate key space: instance \"" + existing.getKey() + "\" and instance \""
                                + instanceName + "\" both resolve to " + uniqueName
                                + " with namespace \"" + namespace + "\""
                );
            }
        }
    }

    /**
     * 唯一名为 {@code null} 或空白时，该实例不参与排他判定。
     */
    private static boolean isNotParticipating(String uniqueName) {
        return uniqueName == null || uniqueName.trim().isEmpty();
    }

    /**
     * 清空注册表；清空后取用入口立即失效。
     */
    public static void clear() {
        synchronized (LOCK) {
            snapshot = null;
        }
    }

    /**
     * 取指定实例的 {@code Cache}。
     */
    public static Cache getCache(String instanceName) {
        return lookup(instanceName).cache;
    }

    /**
     * 取指定实例同源派生的 {@code Counter}。
     */
    public static Counter getCounter(String instanceName) {
        return lookup(instanceName).counter;
    }

    /**
     * 取用期判定，先生命周期后参数；成功路径只读一次快照、不取锁。
     */
    private static Entry lookup(String instanceName) {
        Map<String, Entry> current = snapshot;
        if (current == null) {
            throw new IllegalStateException(
                    "CacheManager has not been initialized. Add CachePlugin first."
            );
        }
        Entry entry = current.get(instanceName);
        if (entry != null) {
            return entry;
        }
        // 实例名在注册期已校验，命中路径无需再校验；未命中时才回补校验，使非法实例名的消息与注册期一致。
        CacheConfig.requireRegisteredInstanceName(instanceName);
        throw new IllegalArgumentException(
                "unknown cache instance: " + instanceName
                        + ", registered instances: " + new ArrayList<>(current.keySet())
        );
    }

    /**
     * 写路径的当前条目集合；未注册过实例时返回空映射。
     */
    private static Map<String, Entry> currentEntries() {
        Map<String, Entry> current = snapshot;
        return current == null ? Collections.<String, Entry>emptyMap() : current;
    }

    /**
     * 单个实例的 (Cache, Counter) 配对及其装配期唯一名。
     */
    private static final class Entry {

        private final Cache cache;

        private final Counter counter;

        /**
         * 装配期传入的唯一名；{@code null} 或空白表示不参与排他判定。
         */
        private final String uniqueName;

        /**
         * 保存单个实例的缓存、同源计数器与装配期唯一名。
         */
        private Entry(Cache cache, Counter counter, String uniqueName) {
            this.cache = cache;
            this.counter = counter;
            this.uniqueName = uniqueName;
        }
    }
}
