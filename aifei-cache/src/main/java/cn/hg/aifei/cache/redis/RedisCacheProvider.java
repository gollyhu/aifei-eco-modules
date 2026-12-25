/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.redis;

import cn.aifei.util.Prop;
import cn.hg.aifei.cache.internal.CacheConfig;
import cn.hg.aifei.cache.internal.CacheProviders;

/**
 * jedis 后端的装配 provider：解析 {@code cache.jedis.*}（扩展实例为 {@code cache.<name>.jedis.*}）
 * 连接配置并构造 {@link RedisCache}。
 *
 * <p>配置项读取与取值范围校验都在 {@link RedisConfig} 的配置项表内完成（{@link RedisConfig#read(Prop, String)}）；
 * 本类只按「全部 jedis 键 → {@code cache.jedis.allowedPackages} → 连接池上下限」的顺序驱动。
 * 未配置的项不覆盖 {@link RedisConfig} 的字段默认值，故主机与端口无需在此补缺省。</p>
 *
 * <p>键名一律经 {@link RedisConfig#jedisKey(String, String)} 拼装，不在本类重复书写 {@code jedis}
 * 分段。</p>
 */
public class RedisCacheProvider extends CacheProviders.Assembler<RedisConfig> {

    /**
     * 配置项 {@code cache.type} 的取值。刻意沿用 {@code "jedis"} 以兼容既有配置文件。
     */
    private static final String TYPE = "jedis";

    /**
     * 返回 jedis 后端类型标识。
     */
    @Override
    public String type() {
        return TYPE;
    }

    /**
     * 装配实例并构造 Redis 缓存；唯一名取该缓存按当前配置算出的 {@code host:port/database}。
     */
    @Override
    public CacheProviders.Instance build(String instanceName, String prefix, Prop prop) {
        RedisConfig cfg = this.assembleConfig(new RedisConfig(), instanceName, prefix, prop);

        FuryRedisValueCodec.allowPackages(cfg.allowedPackages());

        RedisCache cache = new RedisCache(cfg);
        return new CacheProviders.Instance(cache, cache.uniqueName());
    }

    /**
     * 依次读取全部 jedis 键、根级白名单并校验连接池上下限。
     */
    @Override
    protected RedisConfig buildConfig(RedisConfig cfg, String prefix, Prop prop) {
        cfg.read(prop, prefix);
        cfg.allowedPackages(CacheConfig.resolveAllowedPackages(prop));
        cfg.requirePoolBounds(prefix);
        return cfg;
    }
}
