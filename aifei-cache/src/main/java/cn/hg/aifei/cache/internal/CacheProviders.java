/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.internal;

import cn.aifei.util.Prop;
import cn.hg.aifei.cache.Cache;
import cn.hg.aifei.cache.Counter;
import cn.hg.aifei.cache.caffeine.CaffeineCacheProvider;
import cn.hg.aifei.cache.redis.RedisCacheProvider;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 后端装配域唯一定义点：后端类型表、装配契约、通用配置装配基类、实例装配结果与计数器派生接口。
 *
 * <p>内置后端在静态初始化里登记，不提供运行期注册通道：后端集合是编译期事实，扩充后端等于改本类。
 * 装配一个实例返回 {@link Instance}，它把缓存与启动期排他判定所需的唯一名一起交给注册表。</p>
 */
public final class CacheProviders {

    /**
     * 类型标识到无状态 provider 的映射；保持注册顺序以便异常消息稳定。
     */
    private static final Map<String, Provider> PROVIDERS = new LinkedHashMap<>();

    // ─────────── 后端类型表：内置后端登记与类型查询 ───────────

    static {
        // 登记顺序即 supportedTypes() 的迭代顺序（jedis → caffeine），异常消息随之稳定
        PROVIDERS.put("jedis", new RedisCacheProvider());
        PROVIDERS.put("caffeine", new CaffeineCacheProvider());
    }

    /**
     * 禁止创建工具类实例。
     */
    private CacheProviders() {
    }

    /**
     * 取指定类型复用的无状态 provider；调用方应紧接着调 {@link Provider#build}。
     */
    public static Provider getProvider(String type) {
        Provider provider = PROVIDERS.get(type);
        if (provider == null) {
            throw new IllegalArgumentException(
                    "unsupported cache type: " + type + ", supported types: " + supportedTypes()
            );
        }
        return provider;
    }

    /**
     * 返回已注册的类型集合，供配置校验的类型白名单派生使用。
     */
    public static Set<String> supportedTypes() {
        return Collections.unmodifiableSet(PROVIDERS.keySet());
    }

    /**
     * 一种缓存后端的装配契约：解析本后端配置并构造实例。非承诺 API，仅供装配使用。
     */
    public interface Provider {

        /**
         * 后端类型标识，对应配置项 {@code cache.type} 的取值，如 {@code "jedis"} / {@code "caffeine"}。
         */
        String type();

        /**
         * 解析本实例的配置并构造缓存实例与唯一名；不保存任何解析结果，可被重复调用。
         */
        Instance build(String instanceName, String prefix, Prop prop);
    }

    /**
     * 由缓存实现派生同源计数器的装配接口。非承诺 API，仅供装配使用。
     */
    public interface CounterSource {

        /**
         * 创建与当前缓存实现和配置对应的计数器。
         */
        Counter createCounter();
    }

    /**
     * 后端 provider 的装配基类：装配通用配置项，再委托子类补本后端专有配置。
     *
     * <p>本类不实现 {@link Provider#build} —— 缓存实例由各子类在自己的 {@code build} 内创建。
     * 基类不持有实例字段，可被多线程复用。</p>
     */
    public abstract static class Assembler<C extends CacheConfig> implements Provider {

        /**
         * 装配通用项后委托 {@link #buildConfig}；返回的配置对象已是完整可用的实例配置。
         *
         * <p>{@code prefix} 原样传给子类，供其按实例前缀读取本后端专有配置键。</p>
         */
        protected C assembleConfig(C cfg, String instanceName, String prefix, Prop prop) {
            if (cfg == null) {
                throw new IllegalArgumentException("cfg can not be null");
            }

            cfg.instanceName(instanceName)
                    .type(this.type())
                    .namespace(CacheConfig.resolveNamespace(prop, prefix))
                    .ttl(CacheConfig.resolveTtl(prop, prefix))
                    .cacheNull(CacheConfig.resolveCacheNull(prop, prefix));

            return this.buildConfig(cfg, prefix, prop);
        }

        /**
         * 补齐本后端专有配置项（配置项表或实例 setter 均可），勿手写配置键。
         */
        protected abstract C buildConfig(C cfg, String prefix, Prop prop);
    }

    /**
     * 一次装配的结果：缓存实例与它所在存储的唯一名。
     */
    public static final class Instance {

        /**
         * 本次装配出的缓存实例。
         */
        private final Cache cache;

        /**
         * 启动期排他判定所需的唯一名；{@code null} 或空白表示不参与排他（进程内后端）。
         */
        private final String uniqueName;

        /**
         * 保存装配结果。
         *
         * @param cache 缓存实例
         * @param uniqueName 唯一名；{@code null} 或空白表示不参与排他判定
         */
        public Instance(Cache cache, String uniqueName) {
            this.cache = cache;
            this.uniqueName = uniqueName;
        }

        /**
         * 返回本次装配出的缓存实例。
         *
         * @return 缓存实例
         */
        public Cache cache() {
            return cache;
        }

        /**
         * 返回本次装配出的唯一名；{@code null} 或空白表示不参与排他判定。
         *
         * @return 唯一名
         */
        public String uniqueName() {
            return uniqueName;
        }
    }
}
