/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.internal;

import cn.hg.aifei.cache.caffeine.CaffeineCacheProvider;
import cn.hg.aifei.cache.redis.RedisCacheProvider;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 后端 provider 管理器：按 {@code type} 取复用的无状态 provider。
 *
 * <p>内置后端在静态初始化里登记，不提供运行期注册通道：后端集合是编译期事实，扩充后端等于改本类。</p>
 */
public final class CacheProviderManager {

    /**
     * 类型标识到无状态 provider 的映射；保持注册顺序以便异常消息稳定。
     */
    private static final Map<String, CacheProvider> PROVIDERS = new LinkedHashMap<>();

    static {
        PROVIDERS.put("jedis", new RedisCacheProvider());
        PROVIDERS.put("caffeine", new CaffeineCacheProvider());
    }

    /**
     * 禁止创建工具类实例。
     */
    private CacheProviderManager() {
    }

    /**
     * 取指定类型复用的无状态 provider；调用方应紧接着调 {@link CacheProvider#buildCache}。
     */
    public static CacheProvider getProvider(String type) {
        CacheProvider provider = PROVIDERS.get(type);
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
}
