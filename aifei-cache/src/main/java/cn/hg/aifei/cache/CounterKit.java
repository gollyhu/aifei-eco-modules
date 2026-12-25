/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache;

import cn.hg.aifei.cache.internal.CacheConfig;
import cn.hg.aifei.cache.internal.CacheManager;
import java.time.Duration;
import java.util.Set;

/**
 * {@link Counter} 的静态门面：不注入也能取到计数器实例，或用静态方法直接操作主计数器。
 *
 * <p>取实例主推 {@link #use()} 与 {@link #use(String)}（具名实例），取到的是与 {@code @Inject}
 * 注入的同一个对象；其余静态方法为 {@link Counter} 业务方法的镜像，兼容保留、不推荐新代码使用。</p>
 *
 * @see <a href="../../../../README.md">README</a>
 */
public final class CounterKit {

    /**
     * 禁止创建工具类实例。
     */
    private CounterKit() {
    }

    /**
     * 取主计数器。
     *
     * @return 主计数器实例
     * @throws IllegalStateException 插件尚未启动或已经停止
     */
    public static Counter use() {
        return use(CacheConfig.MAIN_INSTANCE_NAME);
    }

    /**
     * 按实例名取计数器实例；实例名在配置项 {@code cache.names} 里声明。
     *
     * @param instanceName 实例名；主计数器用 {@code use()}，无需传名字
     * @return 该实例的计数器
     * @throws IllegalStateException 插件尚未启动或已经停止
     * @throws IllegalArgumentException 实例名为空、含非法字符或未注册
     */
    public static Counter use(String instanceName) {
        return CacheManager.getCounter(instanceName);
    }

    // ─────────── 以下静态方法与 Counter 的同名方法一一对应，一律作用于主计数器 ───────────

    /** {@link Counter#get(String, String)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static Long get(String counterName, String key) {
        return use().get(counterName, key);
    }

    /** {@link Counter#increase(String, String, long, Duration)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long increase(String counterName, String key, long step, Duration ttl) {
        return use().increase(counterName, key, step, ttl);
    }

    /** {@link Counter#increase(String, String, long, int)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用，请改用 {@link #increase(String, String, long, Duration)}。 */
    public static long increase(String counterName, String key, long step, int ttlSeconds) {
        return use().increase(counterName, key, step, ttlSeconds);
    }

    /** {@link Counter#increaseAndRefreshTtl(String, String, long, Duration)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long increaseAndRefreshTtl(String counterName, String key, long step, Duration ttl) {
        return use().increaseAndRefreshTtl(counterName, key, step, ttl);
    }

    /** {@link Counter#increaseAndRefreshTtl(String, String, long, int)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用，请改用 {@link #increaseAndRefreshTtl(String, String, long, Duration)}。 */
    public static long increaseAndRefreshTtl(String counterName, String key, long step, int ttlSeconds) {
        return use().increaseAndRefreshTtl(counterName, key, step, ttlSeconds);
    }

    /** {@link Counter#decrease(String, String, long, Duration)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long decrease(String counterName, String key, long step, Duration ttl) {
        return use().decrease(counterName, key, step, ttl);
    }

    /** {@link Counter#decrease(String, String, long, int)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用，请改用 {@link #decrease(String, String, long, Duration)}。 */
    public static long decrease(String counterName, String key, long step, int ttlSeconds) {
        return use().decrease(counterName, key, step, ttlSeconds);
    }

    /** {@link Counter#decreaseAndRefreshTtl(String, String, long, Duration)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long decreaseAndRefreshTtl(String counterName, String key, long step, Duration ttl) {
        return use().decreaseAndRefreshTtl(counterName, key, step, ttl);
    }

    /** {@link Counter#decreaseAndRefreshTtl(String, String, long, int)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用，请改用 {@link #decreaseAndRefreshTtl(String, String, long, Duration)}。 */
    public static long decreaseAndRefreshTtl(String counterName, String key, long step, int ttlSeconds) {
        return use().decreaseAndRefreshTtl(counterName, key, step, ttlSeconds);
    }

    /** {@link Counter#remove(String, String)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static void remove(String counterName, String key) {
        use().remove(counterName, key);
    }

    /** {@link Counter#clear(String)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static void clear(String counterName) {
        use().clear(counterName);
    }

    /** {@link Counter#counterNames()} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static Set<String> counterNames() {
        return use().counterNames();
    }

    /** {@link Counter#ttl()} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static Duration ttl() {
        return use().ttl();
    }

    // ─────────── 省略 TTL 重载：缺省取主计数器 ttl() ───────────

    /** {@link Counter#increase(String, String, long)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long increase(String counterName, String key, long step) {
        return use().increase(counterName, key, step);
    }

    /** {@link Counter#increaseAndRefreshTtl(String, String, long)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long increaseAndRefreshTtl(String counterName, String key, long step) {
        return use().increaseAndRefreshTtl(counterName, key, step);
    }

    /** {@link Counter#decrease(String, String, long)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long decrease(String counterName, String key, long step) {
        return use().decrease(counterName, key, step);
    }

    /** {@link Counter#decreaseAndRefreshTtl(String, String, long)} 的静态镜像，作用于主计数器；兼容保留，不推荐新代码使用。 */
    public static long decreaseAndRefreshTtl(String counterName, String key, long step) {
        return use().decreaseAndRefreshTtl(counterName, key, step);
    }

}
