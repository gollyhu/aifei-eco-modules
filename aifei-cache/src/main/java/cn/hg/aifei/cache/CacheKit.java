/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache;

import cn.hg.aifei.cache.internal.CacheConfig;
import cn.hg.aifei.cache.internal.CacheManager;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * {@link Cache} 的静态门面：不注入也能取到缓存实例，或用静态方法直接操作主缓存。
 *
 * <p>取实例主推 {@link #use()} 与 {@link #use(String)}（具名实例），取到的是与 {@code @Inject}
 * 注入的同一个对象；其余静态方法为 {@link Cache} 业务方法的镜像，兼容保留、不推荐新代码使用。</p>
 *
 * @see <a href="../../../../README.md">README</a>
 */
public final class CacheKit {

    /**
     * 禁止创建工具类实例。
     */
    private CacheKit() {
    }

    /**
     * 取主缓存。
     *
     * @return 主缓存实例
     * @throws IllegalStateException 插件尚未启动或已经停止
     */
    public static Cache use() {
        return use(CacheConfig.MAIN_INSTANCE_NAME);
    }

    /**
     * 按实例名取缓存实例；实例名在配置项 {@code cache.names} 里声明。
     *
     * @param instanceName 实例名；主缓存用 {@code use()}，无需传名字
     * @return 该实例的缓存
     * @throws IllegalStateException 插件尚未启动或已经停止
     * @throws IllegalArgumentException 实例名为空、含非法字符或未注册
     */
    public static Cache use(String instanceName) {
        return CacheManager.getCache(instanceName);
    }

    // ─────────── 以下静态方法与 Cache 的同名方法一一对应，一律作用于主缓存 ───────────

    /** {@link Cache#get(String, String)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static <T> T get(String cacheName, String key) {
        return use().get(cacheName, key);
    }

    /** {@link Cache#get(String, String, Duration, Supplier)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static <T> T get(String cacheName, String key, Duration ttl, Supplier<T> loader) {
        return use().get(cacheName, key, ttl, loader);
    }

    /** {@link Cache#get(String, String, int, Supplier)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用，请改用 {@link #get(String, String, Duration, Supplier)}。 */
    public static <T> T get(String cacheName, String key, int ttlSeconds, Supplier<T> loader) {
        return use().get(cacheName, key, ttlSeconds, loader);
    }

    /** {@link Cache#get(String, String, Supplier)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static <T> T get(String cacheName, String key, Supplier<T> loader) {
        return use().get(cacheName, key, loader);
    }

    /** {@link Cache#exists(String, String)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean exists(String cacheName, String key) {
        return use().exists(cacheName, key);
    }

    /** {@link Cache#put(String, String, Object, Duration)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static void put(String cacheName, String key, Object value, Duration ttl) {
        use().put(cacheName, key, value, ttl);
    }

    /** {@link Cache#put(String, String, Object, int)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用，请改用 {@link #put(String, String, Object, Duration)}。 */
    public static void put(String cacheName, String key, Object value, int ttlSeconds) {
        use().put(cacheName, key, value, ttlSeconds);
    }

    /** {@link Cache#put(String, String, Object)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static void put(String cacheName, String key, Object value) {
        use().put(cacheName, key, value);
    }

    /** {@link Cache#putIfAbsent(String, String, Object, Duration)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean putIfAbsent(String cacheName, String key, Object value, Duration ttl) {
        return use().putIfAbsent(cacheName, key, value, ttl);
    }

    /** {@link Cache#putIfAbsent(String, String, Object, int)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用，请改用 {@link #putIfAbsent(String, String, Object, Duration)}。 */
    public static boolean putIfAbsent(String cacheName, String key, Object value, int ttlSeconds) {
        return use().putIfAbsent(cacheName, key, value, ttlSeconds);
    }

    /** {@link Cache#putIfAbsent(String, String, Object)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean putIfAbsent(String cacheName, String key, Object value) {
        return use().putIfAbsent(cacheName, key, value);
    }

    /** {@link Cache#expire(String, String, Duration)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean expire(String cacheName, String key, Duration ttl) {
        return use().expire(cacheName, key, ttl);
    }

    /** {@link Cache#expire(String, String, int)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用，请改用 {@link #expire(String, String, Duration)}。 */
    public static boolean expire(String cacheName, String key, int ttlSeconds) {
        return use().expire(cacheName, key, ttlSeconds);
    }

    /** {@link Cache#expire(String, String)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean expire(String cacheName, String key) {
        return use().expire(cacheName, key);
    }

    /** {@link Cache#remove(String, String)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static void remove(String cacheName, String key) {
        use().remove(cacheName, key);
    }

    /** {@link Cache#clear(String)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static void clear(String cacheName) {
        use().clear(cacheName);
    }

    /** {@link Cache#getTtl(String, String)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static Duration getTtl(String cacheName, String key) {
        return use().getTtl(cacheName, key);
    }

    /** {@link Cache#removeIfEquals(String, String, Object)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean removeIfEquals(String cacheName, String key, Object expectedValue) {
        return use().removeIfEquals(cacheName, key, expectedValue);
    }

    /** {@link Cache#expireIfEquals(String, String, Object, Duration)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean expireIfEquals(String cacheName, String key, Object expectedValue, Duration ttl) {
        return use().expireIfEquals(cacheName, key, expectedValue, ttl);
    }

    /** {@link Cache#keys(String, int, int, String, CacheKeyMatchType)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static List<String> keys(String cacheName, int offset, int limit,
                                    String pattern, CacheKeyMatchType matchType) {
        return use().keys(cacheName, offset, limit, pattern, matchType);
    }

    /** {@link Cache#keys(String, int, int)} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static List<String> keys(String cacheName, int offset, int limit) {
        return use().keys(cacheName, offset, limit);
    }

    /** {@link Cache#cacheNames()} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static Set<String> cacheNames() {
        return use().cacheNames();
    }

    /** {@link Cache#ttl()} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static Duration ttl() {
        return use().ttl();
    }

    /** {@link Cache#cacheNull()} 的静态镜像，作用于主缓存；兼容保留，不推荐新代码使用。 */
    public static boolean cacheNull() {
        return use().cacheNull();
    }

}
