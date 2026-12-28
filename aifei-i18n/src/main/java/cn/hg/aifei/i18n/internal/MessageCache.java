/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 模块缓存的唯一定义点：缓存键拼装、过期判定与全清。
 *
 * <p>空串是合法译文、{@code null} 是「未命中」哨兵，二者分别缓存，绝不把空串当未命中而重复回源。</p>
 */
final class MessageCache {

    /** 一条缓存项：value 可为 {@code null}（表示已缓存的「未命中」）。 */
    private static final class Entry {
        private final String value;
        private final long expireAt;

        private Entry(String value, long expireAt) {
            this.value = value;
            this.expireAt = expireAt;
        }
    }

    private final long ttlMillis;
    private final ConcurrentHashMap<String, Entry> cache = new ConcurrentHashMap<String, Entry>();

    /**
     * @param ttlMillis 缓存存活时间（毫秒）
     */
    MessageCache(long ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    /**
     * 取缓存；未缓存或已过期时经 {@code loader} 回源并写回。
     *
     * @param locale 已规范化的 locale tag
     * @param key    文案 key
     * @param loader 回源取值器，不得为 {@code null}
     * @return 译文（可为空串，空串即命中）；无译文返回 {@code null}
     */
    String get(String locale, String key, Supplier<String> loader) {
        String cacheKey = locale + '\u0001' + key;
        long now = System.currentTimeMillis();
        Entry cached = cache.get(cacheKey);
        if (cached != null && now < cached.expireAt) {
            return cached.value;
        }
        String loaded = loader.get();
        cache.put(cacheKey, new Entry(loaded, now + ttlMillis));
        return loaded;
    }

    /** 全清缓存（含未命中哨兵），供显式刷新使用；幂等。 */
    void clear() {
        cache.clear();
    }
}
