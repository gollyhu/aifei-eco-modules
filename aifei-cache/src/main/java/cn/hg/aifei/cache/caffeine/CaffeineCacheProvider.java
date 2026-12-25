/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.caffeine;

import cn.aifei.util.Prop;
import cn.hg.aifei.cache.internal.CacheConfig;
import cn.hg.aifei.cache.internal.CacheProviders;

/**
 * Caffeine 后端的装配 provider：解析配置并构造 {@link CaffeineCache}。
 *
 * <p>配置项读取只做语法解析（{@link CacheConfig#optionalLong} 等），未配置的项不覆盖
 * {@link CaffeineConfig} 的字段缺省值。</p>
 */
public class CaffeineCacheProvider extends CacheProviders.Assembler<CaffeineConfig> {

    /**
     * 配置项 {@code cache.type} 的取值。
     */
    private static final String TYPE = "caffeine";

    /**
     * 返回 caffeine 后端类型标识。
     */
    @Override
    public String type() {
        return TYPE;
    }

    /**
     * 装配实例并构造进程内缓存；进程内后端不参与启动期排他，唯一名传 {@code null}。
     */
    @Override
    public CacheProviders.Instance build(String instanceName, String prefix, Prop prop) {
        CaffeineConfig cfg = this.assembleConfig(new CaffeineConfig(), instanceName, prefix, prop);

        return new CacheProviders.Instance(new CaffeineCache(cfg), null);
    }

    /**
     * 读取本后端专有配置项 {@code caffeine.maxSize}。
     */
    @Override
    protected CaffeineConfig buildConfig(CaffeineConfig cfg, String prefix, Prop prop) {
        return cfg.maxSize(CacheConfig.optionalLong(prop, prefix + ".caffeine.maxSize"));
    }
}
