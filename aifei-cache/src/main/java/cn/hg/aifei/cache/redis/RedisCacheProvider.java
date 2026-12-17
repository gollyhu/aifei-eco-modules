/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.redis;

import cn.aifei.util.Prop;
import cn.hg.aifei.cache.Cache;
import cn.hg.aifei.cache.internal.AbstractCacheProvider;
import cn.hg.aifei.cache.internal.CacheConfig;

/**
 * jedis 后端的装配 provider：解析 {@code cache.jedis.*}（扩展实例为 {@code cache.<name>.jedis.*}）
 * 连接配置并构造 {@link RedisCache}。
 *
 * <p>配置项读取只做语法解析（{@link CacheConfig#optionalText} 等），取值校验由 {@link RedisConfig}
 * 的 setter 承担；跨字段的连接池上下限关系由 {@link RedisConfig#requirePoolBounds()} 在链尾校验。
 * 未配置的项不覆盖 {@link RedisConfig} 的字段默认值，故主机与端口无需在此补缺省。</p>
 *
 * <p>键名一律经 {@link RedisConfig#jedisKey(String, String)} 拼装，不在本类重复书写 {@code jedis}
 * 分段。</p>
 */
public class RedisCacheProvider extends AbstractCacheProvider<RedisConfig> {

    /**
     * 配置项 {@code cache.type} 的取值。刻意沿用 {@code "jedis"} 以兼容既有配置文件。
     */
    private static final String TYPE = "jedis";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Cache buildCache(String instanceName, String prefix, Prop prop) {
        RedisConfig cfg = this.assembleConfig(new RedisConfig(), instanceName, prefix, prop);

        FuryRedisValueCodec.allowPackages(cfg.allowedPackages());

        return new RedisCache(cfg);
    }

    @Override
    protected RedisConfig buildConfig(RedisConfig cfg, String prefix, Prop prop) {
        return cfg.uri(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".uri")))
                .host(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".host")))
                .port(CacheConfig.optionalInt(prop, RedisConfig.jedisKey(prefix, ".port")))
                .user(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".user")))
                .password(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".password")))
                .database(CacheConfig.optionalInt(prop, RedisConfig.jedisKey(prefix, ".database")))
                .clientName(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".clientName")))
                .ssl(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".ssl")))
                .resp3(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".resp3")))
                .timeoutMillis(CacheConfig.optionalInt(prop, RedisConfig.jedisKey(prefix, ".timeoutMillis")))
                .connectionTimeoutMillis(CacheConfig.optionalInt(prop,
                        RedisConfig.jedisKey(prefix, ".connectionTimeoutMillis")))
                .socketTimeoutMillis(CacheConfig.optionalInt(prop,
                        RedisConfig.jedisKey(prefix, ".socketTimeoutMillis")))
                .blockingSocketTimeoutMillis(CacheConfig.optionalInt(prop,
                        RedisConfig.jedisKey(prefix, ".blockingSocketTimeoutMillis")))
                .maxTotal(CacheConfig.optionalInt(prop, RedisConfig.jedisKey(prefix, ".maxTotal")))
                .maxIdle(CacheConfig.optionalInt(prop, RedisConfig.jedisKey(prefix, ".maxIdle")))
                .minIdle(CacheConfig.optionalInt(prop, RedisConfig.jedisKey(prefix, ".minIdle")))
                .maxWaitMillis(CacheConfig.optionalLong(prop, RedisConfig.jedisKey(prefix, ".maxWaitMillis")))
                .blockWhenExhausted(CacheConfig.optionalBoolean(prop,
                        RedisConfig.jedisKey(prefix, ".blockWhenExhausted")))
                .lifo(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".lifo")))
                .fairness(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".fairness")))
                .testOnCreate(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".testOnCreate")))
                .testOnBorrow(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".testOnBorrow")))
                .testOnReturn(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".testOnReturn")))
                .testWhileIdle(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".testWhileIdle")))
                .timeBetweenEvictionRunsMillis(CacheConfig.optionalLong(prop,
                        RedisConfig.jedisKey(prefix, ".timeBetweenEvictionRunsMillis")))
                .minEvictableIdleTimeMillis(CacheConfig.optionalLong(prop,
                        RedisConfig.jedisKey(prefix, ".minEvictableIdleTimeMillis")))
                .softMinEvictableIdleTimeMillis(CacheConfig.optionalLong(prop,
                        RedisConfig.jedisKey(prefix, ".softMinEvictableIdleTimeMillis")))
                .numTestsPerEvictionRun(CacheConfig.optionalInt(prop,
                        RedisConfig.jedisKey(prefix, ".numTestsPerEvictionRun")))
                .jmxEnabled(CacheConfig.optionalBoolean(prop, RedisConfig.jedisKey(prefix, ".jmxEnabled")))
                .jmxNamePrefix(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".jmxNamePrefix")))
                .jmxNameBase(CacheConfig.optionalText(prop, RedisConfig.jedisKey(prefix, ".jmxNameBase")))
                .allowedPackages(CacheConfig.resolveAllowedPackages(prop))
                .requirePoolBounds();
    }
}
