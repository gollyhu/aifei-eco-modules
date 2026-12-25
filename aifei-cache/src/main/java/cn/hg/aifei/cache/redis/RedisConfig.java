/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.cache.redis;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import cn.aifei.util.Prop;
import cn.hg.aifei.cache.internal.CacheConfig;
import redis.clients.jedis.ConnectionPoolConfig;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.DefaultRedisCredentials;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.Protocol;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.RedisProtocol;
import redis.clients.jedis.util.JedisURIHelper;

/**
 * Redis 连接、连接池与 value 编解码配置。
 *
 * <p>配置项由私有静态表声明：相对键 → 语法解析与范围校验 → 写入字段，表的顺序即配置项的读取顺序。
 * {@link #read(Prop, String)} 按键表逐项读取：未配置（{@code null} 或空白）的项保持字段默认值；
 * 已配置的项先校验后赋值，失败抛统一格式的配置错误。取值范围校验只此一处。</p>
 */
public class RedisConfig extends CacheConfig {

    /**
     * 连接池等待上限的默认值，刻意不同于 commons-pool 的无限等待默认值。
     */
    private static final long DEFAULT_MAX_WAIT_MILLIS = 1_500L;

    /**
     * jedis 专有配置键在实例前缀之后的分段：主缓存得到 {@code cache.jedis.*}，扩展实例得到
     * {@code cache.<name>.jedis.*}，与 caffeine 后端的 {@code cache.caffeine.maxSize} 对称。
     */
    public static final String JEDIS_KEY_SEGMENT = "jedis";

    /**
     * 配置项表：相对键 → 解析、校验并写入字段的规则；保持声明顺序，读取与报错顺序随之固定。
     */
    private static final Map<String, KeyRule> KEY_RULES = new LinkedHashMap<>();

    static {
        // 连接信息与协议
        KEY_RULES.put(".uri", (cfg, key, raw) -> cfg.redisUri = cfg.parseRedisUri(key, raw));
        KEY_RULES.put(".host", (cfg, key, raw) -> cfg.host = CacheConfig.requireConfigText(key, raw));
        KEY_RULES.put(".port", (cfg, key, raw) ->
                cfg.port = cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 1, 65535));
        KEY_RULES.put(".user", (cfg, key, raw) -> cfg.user = CacheConfig.requireConfigText(key, raw));
        KEY_RULES.put(".password", (cfg, key, raw) -> cfg.password = CacheConfig.requireConfigText(key, raw));
        KEY_RULES.put(".database", (cfg, key, raw) ->
                cfg.database = cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 0, Integer.MAX_VALUE));
        KEY_RULES.put(".clientName", (cfg, key, raw) -> cfg.clientName = CacheConfig.requireConfigText(key, raw));
        KEY_RULES.put(".ssl", (cfg, key, raw) -> cfg.ssl = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".resp3", (cfg, key, raw) -> cfg.resp3 = CacheConfig.parseConfigBoolean(key, raw));
        // 超时
        KEY_RULES.put(".timeoutMillis", (cfg, key, raw) ->
                cfg.timeoutMillis = cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 1, Integer.MAX_VALUE));
        KEY_RULES.put(".connectionTimeoutMillis", (cfg, key, raw) -> cfg.connectionTimeoutMillis =
                cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 1, Integer.MAX_VALUE));
        KEY_RULES.put(".socketTimeoutMillis", (cfg, key, raw) -> cfg.socketTimeoutMillis =
                cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 1, Integer.MAX_VALUE));
        KEY_RULES.put(".blockingSocketTimeoutMillis", (cfg, key, raw) -> cfg.blockingSocketTimeoutMillis =
                cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 0, Integer.MAX_VALUE));
        // 连接池容量
        KEY_RULES.put(".maxTotal", (cfg, key, raw) ->
                cfg.maxTotal = cfg.requireMinusOneOrPositive(key, CacheConfig.parseConfigInt(key, raw)));
        KEY_RULES.put(".maxIdle", (cfg, key, raw) ->
                cfg.maxIdle = cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 0, Integer.MAX_VALUE));
        KEY_RULES.put(".minIdle", (cfg, key, raw) ->
                cfg.minIdle = cfg.requireBetween(key, CacheConfig.parseConfigInt(key, raw), 0, Integer.MAX_VALUE));
        KEY_RULES.put(".maxWaitMillis", (cfg, key, raw) ->
                cfg.maxWaitMillis = cfg.requireMinusOneOrMore(key, CacheConfig.parseConfigLong(key, raw)));
        // 连接池行为
        KEY_RULES.put(".blockWhenExhausted", (cfg, key, raw) ->
                cfg.blockWhenExhausted = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".lifo", (cfg, key, raw) -> cfg.lifo = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".fairness", (cfg, key, raw) -> cfg.fairness = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".testOnCreate", (cfg, key, raw) ->
                cfg.testOnCreate = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".testOnBorrow", (cfg, key, raw) ->
                cfg.testOnBorrow = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".testOnReturn", (cfg, key, raw) ->
                cfg.testOnReturn = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".testWhileIdle", (cfg, key, raw) ->
                cfg.testWhileIdle = CacheConfig.parseConfigBoolean(key, raw));
        // 空闲扫描
        KEY_RULES.put(".timeBetweenEvictionRunsMillis", (cfg, key, raw) -> cfg.timeBetweenEvictionRunsMillis =
                cfg.requireMinusOneOrMore(key, CacheConfig.parseConfigLong(key, raw)));
        KEY_RULES.put(".minEvictableIdleTimeMillis", (cfg, key, raw) -> cfg.minEvictableIdleTimeMillis =
                cfg.requireMinusOneOrMore(key, CacheConfig.parseConfigLong(key, raw)));
        KEY_RULES.put(".softMinEvictableIdleTimeMillis", (cfg, key, raw) -> cfg.softMinEvictableIdleTimeMillis =
                cfg.requireMinusOneOrMore(key, CacheConfig.parseConfigLong(key, raw)));
        KEY_RULES.put(".numTestsPerEvictionRun", (cfg, key, raw) -> cfg.numTestsPerEvictionRun =
                cfg.requireMinusOneOrPositive(key, CacheConfig.parseConfigInt(key, raw)));
        // JMX
        KEY_RULES.put(".jmxEnabled", (cfg, key, raw) -> cfg.jmxEnabled = CacheConfig.parseConfigBoolean(key, raw));
        KEY_RULES.put(".jmxNamePrefix", (cfg, key, raw) ->
                cfg.jmxNamePrefix = CacheConfig.requireConfigText(key, raw));
        KEY_RULES.put(".jmxNameBase", (cfg, key, raw) ->
                cfg.jmxNameBase = CacheConfig.requireConfigText(key, raw));
    }

    // ─────────── 连接与连接池字段：默认值即未配置时的取值 ───────────

    private URI redisUri;
    private String host = Protocol.DEFAULT_HOST;
    private int port = Protocol.DEFAULT_PORT;
    private String user;
    private String password;
    private Integer database;
    private String clientName;
    private Boolean ssl;
    private Boolean resp3;
    private Integer timeoutMillis;
    private Integer connectionTimeoutMillis;
    private Integer socketTimeoutMillis;
    private Integer blockingSocketTimeoutMillis;
    private Integer maxTotal;
    private Integer maxIdle;
    private Integer minIdle;
    private Long maxWaitMillis = DEFAULT_MAX_WAIT_MILLIS;
    private Boolean blockWhenExhausted;
    private Boolean lifo;
    private Boolean fairness;
    private Boolean testOnCreate;
    private Boolean testOnBorrow;
    private Boolean testOnReturn;
    private Boolean testWhileIdle;
    private Long timeBetweenEvictionRunsMillis;
    private Long minEvictableIdleTimeMillis;
    private Long softMinEvictableIdleTimeMillis;
    private Integer numTestsPerEvictionRun;
    private Boolean jmxEnabled;
    private String jmxNamePrefix;
    private String jmxNameBase;

    /**
     * 单个配置项的读取规则：把原始值解析、校验后写入对应字段。
     */
    private interface KeyRule {

        /**
         * 应用规则。
         *
         * @param config 目标配置对象
         * @param key 配置项全键，用于报错
         * @param raw 已判定为已配置的原始值
         */
        void apply(RedisConfig config, String key, String raw);
    }

    // ─────────── 配置读取与键拼装 ───────────

    /**
     * 按键表读取本实例的全部 jedis 配置项；未配置（{@code null} 或空白）的项保持字段默认值。
     *
     * @param prop 配置来源
     * @param prefix 实例配置前缀（主缓存为 {@code cache}，扩展实例为 {@code cache.<name>}）
     * @return {@code this}，便于链式调用
     */
    RedisConfig read(Prop prop, String prefix) {
        for (Map.Entry<String, KeyRule> entry : KEY_RULES.entrySet()) {
            String key = jedisKey(prefix, entry.getKey());
            String raw = prop.get(key);
            if (!CacheConfig.isUnconfigured(raw)) {
                entry.getValue().apply(this, key, raw);
            }
        }
        return this;
    }

    /**
     * 拼装 jedis 配置项的完整键：{@code prefix + ".jedis" + relativeKey}。主缓存下 {@code prefix}
     * 为 {@code cache}，得 {@code cache.jedis.host}；扩展实例下为 {@code cache.mem}，得
     * {@code cache.mem.jedis.host}。
     *
     * <p>读取侧（{@link #read}）与报错侧（各键规则、{@link #requirePoolBounds}）都经此方法，故
     * 「jedis 键叫什么」只有一处定义，两侧不会各自漂移。</p>
     */
    public static String jedisKey(String prefix, String relativeKey) {
        return prefix + "." + JEDIS_KEY_SEGMENT + relativeKey;
    }

    // ─────────── 取值校验 ───────────

    /**
     * 校验连接池上下限关系：{@code maxIdle ≤ maxTotal}、{@code minIdle ≤ maxTotal}、
     * {@code minIdle ≤ maxIdle}（{@code maxTotal = -1} 时不参与比较）。
     *
     * @param prefix 实例配置前缀，用于拼装报错键
     * @return {@code this}，便于链式调用
     */
    RedisConfig requirePoolBounds(String prefix) {
        if (maxTotal != null && maxTotal != -1 && maxIdle != null && maxIdle > maxTotal) {
            throw CacheConfig.configInvalid(jedisKey(prefix, ".maxIdle"), maxIdle,
                    "must be less than or equal to " + jedisKey(prefix, ".maxTotal"));
        }
        if (maxTotal != null && maxTotal != -1 && minIdle != null && minIdle > maxTotal) {
            throw CacheConfig.configInvalid(jedisKey(prefix, ".minIdle"), minIdle,
                    "must be less than or equal to " + jedisKey(prefix, ".maxTotal"));
        }
        if (maxIdle != null && minIdle != null && minIdle > maxIdle) {
            throw CacheConfig.configInvalid(jedisKey(prefix, ".minIdle"), minIdle,
                    "must be less than or equal to " + jedisKey(prefix, ".maxIdle"));
        }
        return this;
    }

    /**
     * 校验取值落在闭区间内，返回该值。
     */
    private int requireBetween(String key, int value, int min, int max) {
        if (value < min || value > max) {
            throw CacheConfig.configInvalid(key, value, "must be between " + min + " and " + max);
        }
        return value;
    }

    /**
     * 校验取值为 {@code -1} 或大于 0，返回该值。
     */
    private int requireMinusOneOrPositive(String key, int value) {
        if (value != -1 && value <= 0) {
            throw CacheConfig.configInvalid(key, value, "must be -1 or greater than 0");
        }
        return value;
    }

    /**
     * 校验取值不小于 {@code -1}，返回该值。
     */
    private long requireMinusOneOrMore(String key, long value) {
        if (value < -1L) {
            throw CacheConfig.configInvalid(key, value, "must be greater than or equal to -1");
        }
        return value;
    }

    /**
     * 解析 Redis URI，失败按配置错误上报（消息中的 userInfo 已脱敏）。
     */
    private URI parseRedisUri(String key, String raw) {
        String trimmed = raw.trim();
        try {
            return URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            throw CacheConfig.configInvalid(key, trimmed, "invalid redis uri");
        }
    }

    // ─────────── 客户端与编解码装配 ───────────

    /**
     * 创建 Redis 客户端：配置了 URI 时 host / port 取自 URI，否则取显式字段。
     */
    RedisClient createClient() {
        RedisClient.Builder builder = RedisClient.builder();
        if (redisUri == null) {
            builder.hostAndPort(host, port);
        } else {
            builder.hostAndPort(JedisURIHelper.getHostAndPort(redisUri));
        }
        builder.clientConfig(createClientConfig());
        builder.poolConfig(createPoolConfig());
        return builder.build();
    }

    /**
     * 构建 Jedis 客户端配置：配置了 URI 时以 URI 为基线，显式项逐项覆盖（含 {@code resp3} 的 true / false 两向）。
     *
     * <p>协议三态：{@code resp3} 未配置时不设置协议，由 Jedis 自动协商（默认尝试 RESP3，服务端不支持时回落
     * RESP2）；{@code true} 强制 RESP3；{@code false} 强制 RESP2。URI 中的 {@code protocol} 查询参数属基线，
     * 显式 {@code resp3} 优先。</p>
     */
    DefaultJedisClientConfig createClientConfig() {
        DefaultJedisClientConfig.Builder builder = redisUri == null
                ? DefaultJedisClientConfig.builder()
                : DefaultJedisClientConfig.builder(redisUri);
        applyClientConfig(builder);
        return builder.build();
    }

    /**
     * 返回该配置所指存储的唯一名，形如 {@code 127.0.0.1:6379/0}；供启动期排他判定使用。
     *
     * <p>按 {@link #createClient()} 的同一套语义计算，不另立规则：{@code redisUri != null} 时
     * host / port 取自 URI（字段被忽略），{@code database} 取「显式 &gt; URI &gt; 0」。</p>
     */
    String uniqueName() {
        String effectiveHost;
        int effectivePort;
        if (redisUri == null) {
            effectiveHost = host;
            effectivePort = port;
        } else {
            HostAndPort hostAndPort = JedisURIHelper.getHostAndPort(redisUri);
            effectiveHost = hostAndPort.getHost();
            effectivePort = hostAndPort.getPort();
        }
        int effectiveDatabase = database != null
                ? database
                : (redisUri != null && JedisURIHelper.hasDbIndex(redisUri)
                        ? JedisURIHelper.getDBIndex(redisUri)
                        : 0);
        return effectiveHost + ":" + effectivePort + "/" + effectiveDatabase;
    }

    /**
     * 返回本配置使用的 value 编解码器：本项目固定使用自带的 Fury 实现，实例由惰性持有者单例提供。
     */
    static RedisValueCodec defaultValueCodec() {
        return DefaultValueCodecHolder.INSTANCE;
    }

    /**
     * 转换为 Jedis 连接池配置；未显式配置的项不覆盖底层默认值。
     */
    private ConnectionPoolConfig createPoolConfig() {
        ConnectionPoolConfig poolConfig = new ConnectionPoolConfig();
        if (maxTotal != null) {
            poolConfig.setMaxTotal(maxTotal);
        }
        if (maxIdle != null) {
            poolConfig.setMaxIdle(maxIdle);
        }
        if (minIdle != null) {
            poolConfig.setMinIdle(minIdle);
        }
        if (maxWaitMillis != null) {
            poolConfig.setMaxWait(Duration.ofMillis(maxWaitMillis));
        }
        if (blockWhenExhausted != null) {
            poolConfig.setBlockWhenExhausted(blockWhenExhausted);
        }
        if (lifo != null) {
            poolConfig.setLifo(lifo);
        }
        if (fairness != null) {
            poolConfig.setFairness(fairness);
        }
        if (testOnCreate != null) {
            poolConfig.setTestOnCreate(testOnCreate);
        }
        if (testOnBorrow != null) {
            poolConfig.setTestOnBorrow(testOnBorrow);
        }
        if (testOnReturn != null) {
            poolConfig.setTestOnReturn(testOnReturn);
        }
        if (testWhileIdle != null) {
            poolConfig.setTestWhileIdle(testWhileIdle);
        }
        if (timeBetweenEvictionRunsMillis != null) {
            poolConfig.setTimeBetweenEvictionRuns(Duration.ofMillis(timeBetweenEvictionRunsMillis));
        }
        if (minEvictableIdleTimeMillis != null) {
            poolConfig.setMinEvictableIdleDuration(Duration.ofMillis(minEvictableIdleTimeMillis));
        }
        if (softMinEvictableIdleTimeMillis != null) {
            poolConfig.setSoftMinEvictableIdleDuration(Duration.ofMillis(softMinEvictableIdleTimeMillis));
        }
        if (numTestsPerEvictionRun != null) {
            poolConfig.setNumTestsPerEvictionRun(numTestsPerEvictionRun);
        }
        if (jmxEnabled != null) {
            poolConfig.setJmxEnabled(jmxEnabled);
        }
        if (jmxNamePrefix != null) {
            poolConfig.setJmxNamePrefix(jmxNamePrefix);
        }
        if (jmxNameBase != null) {
            poolConfig.setJmxNameBase(jmxNameBase);
        }
        return poolConfig;
    }

    /**
     * 应用 Redis 客户端配置；显式项覆盖 URI 中对应项。
     */
    private void applyClientConfig(DefaultJedisClientConfig.Builder builder) {
        if (resp3 != null) {
            builder.protocol(resp3 ? RedisProtocol.RESP3 : RedisProtocol.RESP2);
        }
        if (timeoutMillis != null) {
            builder.timeoutMillis(timeoutMillis);
        }
        if (user != null || password != null) {
            builder.credentials(new DefaultRedisCredentials(effectiveUser(), effectivePassword()));
        }
        if (database != null) {
            builder.database(database);
        }
        if (clientName != null) {
            builder.clientName(clientName);
        }
        if (ssl != null) {
            builder.ssl(ssl);
        }
        if (connectionTimeoutMillis != null) {
            builder.connectionTimeoutMillis(connectionTimeoutMillis);
        }
        if (socketTimeoutMillis != null) {
            builder.socketTimeoutMillis(socketTimeoutMillis);
        }
        if (blockingSocketTimeoutMillis != null) {
            builder.blockingSocketTimeoutMillis(blockingSocketTimeoutMillis);
        }
    }

    /**
     * 返回显式配置覆盖 URI 后的 Redis 用户名。
     */
    private String effectiveUser() {
        if (user != null || redisUri == null) {
            return user;
        }
        return JedisURIHelper.getUser(redisUri);
    }

    /**
     * 返回显式配置覆盖 URI 后的 Redis 密码。
     */
    private String effectivePassword() {
        if (password != null || redisUri == null) {
            return password;
        }
        return JedisURIHelper.getPassword(redisUri);
    }

    /**
     * 惰性创建默认 codec，避免 caffeine-only 场景强制加载 Fury。
     */
    private static final class DefaultValueCodecHolder {

        private static final RedisValueCodec INSTANCE = new FuryRedisValueCodec();
    }
}
