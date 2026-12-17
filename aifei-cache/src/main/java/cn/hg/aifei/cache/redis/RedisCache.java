/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.cache.redis;

import cn.hg.aifei.cache.CacheKeyMatchType;
import cn.hg.aifei.cache.Counter;
import cn.hg.aifei.cache.internal.*;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.params.SetParams;
import redis.clients.jedis.resps.ScanResult;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 基于 Redis 的分布式缓存实现。
 */
public class RedisCache extends AbstractCache implements AutoCloseable, CounterFactory, UniqueNameAware {

    /**
     * 每轮 SCAN 的工作量提示，不保证每页返回数量；与 {@code RedisCounter} 同值（本后端的 SCAN
     * 分页提示，不进入存储，故不强制收敛到单一定义点）。
     */
    private static final int SCAN_COUNT = 1_000;

    /**
     * 值匹配才删除：单次脚本内完成 GET、与 ARGV[1] 的字节比较与 DEL。返回 1 = 命中并已删除，
     * 0 = 未发生（key 不存在或已过期时 GET 返回 false，比较必然不等）。
     */
    private static final String REMOVE_IF_EQUALS_SCRIPT =
            "if redis.call('GET', KEYS[1]) == ARGV[1] then redis.call('DEL', KEYS[1]) return 1"
                    + " else return 0 end";

    /**
     * 值匹配才续期：同一次脚本内完成 GET、字节比较与 PEXPIRE（ARGV[2] 为毫秒数）。
     */
    private static final String EXPIRE_IF_EQUALS_SCRIPT =
            "if redis.call('GET', KEYS[1]) == ARGV[1] then redis.call('PEXPIRE', KEYS[1], ARGV[2]) return 1"
                    + " else return 0 end";

    private final RedisClient client;

    private final RedisValueCodec codec;

    /**
     * 唯一名（{@code host:port/database}），构造期算好并固定；本类不保留 {@link RedisConfig}。
     */
    private final String uniqueName;

    private volatile boolean closed;

    /**
     * 使用配置对象上的实例级配置连接 Redis：命名空间、默认 TTL 与 {@code cacheNull} 取该对象的实例配置。
     *
     * @param config Redis 连接配置，不得为 {@code null}
     */
    public RedisCache(RedisConfig config) {
        this(Objects.requireNonNull(config, "config can not be null"),
                config.namespace(), config.ttl(), config.cacheNull());
    }

    /**
     * 使用指定实例级配置连接 Redis。
     *
     * @param config Redis 连接配置
     * @param namespace 命名空间
     * @param ttlMillis 默认 TTL，单位毫秒
     * @param cacheNull 是否缓存 {@code null} 值
     */
    public RedisCache(RedisConfig config, String namespace, long ttlMillis, boolean cacheNull) {
        super(namespace, ttlMillis, cacheNull);
        RedisConfig redisConfig = Objects.requireNonNull(config, "config can not be null");
        CacheValidator.requireNamespace(namespace);
        this.codec = redisConfig.createValueCodec();
        this.client = redisConfig.createClient();
        this.uniqueName = redisConfig.uniqueName();
    }

    /**
     * 返回该实例所在 Redis 逻辑库的唯一名：{@code host:port/database}，供启动期排他判定使用。
     */
    @Override
    public String uniqueName() {
        return uniqueName;
    }

    /**
     * 创建共享相同 Redis 客户端与连接池、并继承本实例默认 TTL 的计数器。
     */
    @Override
    public Counter createCounter() {
        return new RedisCounter(client, namespace, ttl().toMillis());
    }

    /**
     * 从 Redis 读取缓存值，命中哨兵时返回 {@code null}。
     */
    @Override
    public <T> T get(String cacheName, String key) {
        if (!CacheValidator.isValidCacheNameAndKey(cacheName, key)) {
            return null;
        }
        byte[] stored = client.get(bytes(physicalKey(namespace, cacheName, key)));
        return stored == null ? null : fromStoredValue(codec.deserialize(stored));
    }

    /**
     * 存储级判定缓存项是否存在且未过期。
     */
    @Override
    public boolean exists(String cacheName, String key) {
        if (!CacheValidator.isValidCacheNameAndKey(cacheName, key)) {
            return false;
        }
        return client.exists(bytes(physicalKey(namespace, cacheName, key)));
    }

    /**
     * 写入带有效期的缓存值；值被判定为不写入时跳过。
     */
    @Override
    public void put(String cacheName, String key, Object value, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        Object stored = toStoredValue(value, cacheNull());
        if (stored == null) {
            return;
        }

        client.set(
                bytes(physicalKey(namespace, validCacheName, validKey)),
                codec.serialize(stored),
                SetParams.setParams().px(ttlMillis)
        );
        rememberCacheName(validCacheName);
    }

    /**
     * 当缓存项不存在或已过期时写入缓存值；命中哨兵视为已存在。
     */
    @Override
    public boolean putIfAbsent(String cacheName, String key, Object value, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        Object stored = toStoredValue(value, cacheNull());
        if (stored == null) {
            return false;
        }

        String result = client.set(
                bytes(physicalKey(namespace, validCacheName, validKey)),
                codec.serialize(stored),
                SetParams.setParams().px(ttlMillis).nx()
        );
        boolean written = result != null;
        if (written) {
            rememberCacheName(validCacheName);
        }
        return written;
    }

    /**
     * 重设已存在且未过期缓存项的剩余有效期；不存在或已过期时返回 {@code false}。
     */
    @Override
    public boolean expire(String cacheName, String key, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        return client.pexpire(bytes(physicalKey(namespace, validCacheName, validKey)), ttlMillis) == 1L;
    }

    /**
     * 删除单个缓存项。
     */
    @Override
    public void remove(String cacheName, String key) {
        if (!CacheValidator.isValidCacheNameAndKey(cacheName, key)) {
            return;
        }
        client.del(bytes(physicalKey(namespace, cacheName, key)));
    }

    /**
     * 清空指定缓存名下的缓存项，并把该缓存名从 {@link #cacheNames()} 中移除。
     */
    @Override
    public void clear(String cacheName) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        byte[] pattern = redisPattern(validCacheName);
        byte[] cursor = ScanParams.SCAN_POINTER_START_BINARY;
        ScanParams scanParams = new ScanParams().match(pattern).count(SCAN_COUNT);
        ScanResult<byte[]> page;
        do {
            page = client.scan(cursor, scanParams);
            List<byte[]> keys = page.getResult();
            if (!keys.isEmpty()) {
                client.unlink(keys.toArray(new byte[keys.size()][]));
            }
            cursor = page.getCursorAsBytes();
        } while (!page.isCompleteIteration());
        forgetCacheName(validCacheName);
    }

    /**
     * 返回缓存项的剩余有效期：不存在返回 {@code null}，无过期时间返回
     * {@link Integer#MAX_VALUE} 秒，其余返回剩余毫秒。
     */
    @Override
    public Duration getTtl(String cacheName, String key) {
        if (!CacheValidator.isValidCacheNameAndKey(cacheName, key)) {
            return null;
        }
        long ttl = client.pttl(bytes(physicalKey(namespace, cacheName, key)));
        if (ttl == -2L) {
            return null;
        }
        if (ttl == -1L) {
            return Duration.ofSeconds(Integer.MAX_VALUE);
        }
        return Duration.ofMillis(ttl);
    }

    /**
     * 能力声明：本后端支持条件操作，恒返回 {@code true}，不发起任何命令。
     */
    @Override
    public boolean supportsCas() {
        return true;
    }

    /**
     * 当存储中的原始字节与期望值字节一致时删除该项；比较与删除由单条脚本原子完成。
     */
    @Override
    public boolean removeIfEquals(String cacheName, String key, Object expectedValue) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        CacheValidator.requireExpectedValue(expectedValue);
        return evalCas(REMOVE_IF_EQUALS_SCRIPT, validCacheName, validKey,
                Collections.singletonList(casExpectedBytes(codec, expectedValue)));
    }

    /**
     * 当存储中的原始字节与期望值字节一致时重设剩余有效期；比较与续期由单条脚本原子完成。
     */
    @Override
    public boolean expireIfEquals(String cacheName, String key, Object expectedValue, Duration ttl) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        String validKey = CacheValidator.requireKey(key);
        CacheValidator.requireExpectedValue(expectedValue);
        long ttlMillis = CacheValidator.requireTtl(ttl);
        return evalCas(EXPIRE_IF_EQUALS_SCRIPT, validCacheName, validKey,
                Arrays.asList(casExpectedBytes(codec, expectedValue), bytes(Long.toString(ttlMillis))));
    }

    /**
     * 返回该缓存名下按 {@code pattern} 筛选并分页后的键，按字典序升序。匹配条件先下推为 SCAN
     * 的 glob 以缩小收集范围，收集后再做精确筛选与分页，语义见 {@link KeyPaging#page}。
     */
    @Override
    public List<String> keys(String cacheName, int offset, int limit, String pattern,
                             CacheKeyMatchType matchType) {
        String validCacheName = CacheValidator.requireCacheName(cacheName);
        CacheValidator.requireOffset(offset);
        CacheValidator.requireLimit(limit);
        CacheValidator.requireMatchType(matchType);
        String prefix = physicalKey(namespace, validCacheName, "");
        byte[] scanPattern = bytes(redisKeyPattern(prefix, pattern, matchType));
        List<String> keys = new ArrayList<>();
        byte[] cursor = ScanParams.SCAN_POINTER_START_BINARY;
        ScanParams scanParams = new ScanParams().match(scanPattern).count(SCAN_COUNT);
        ScanResult<byte[]> page;
        do {
            page = client.scan(cursor, scanParams);
            for (byte[] physical : page.getResult()) {
                keys.add(new String(physical, StandardCharsets.UTF_8).substring(prefix.length()));
            }
            cursor = page.getCursorAsBytes();
        } while (!page.isCompleteIteration());
        return KeyPaging.page(keys, offset, limit, pattern, matchType);
    }

    /**
     * 生成 SCAN 的下推匹配模式：key 匹配针对业务 key，下推的 glob 作用于整个物理 key，因此
     * 它是「业务 key 匹配」的超集（{@code CONTAINS} 可能只命中前缀部分），结果仍须经精确筛选。
     */
    private static String redisKeyPattern(String prefix, String pattern, CacheKeyMatchType matchType) {
        String escapedPrefix = escapeRedisGlob(prefix);
        if (pattern == null || pattern.isEmpty()) {
            return escapedPrefix + "*";
        }
        String escaped = escapeRedisGlob(pattern);
        switch (matchType) {
            case EQUALS:
                return escapedPrefix + escaped;
            case STARTS_WITH:
                return escapedPrefix + escaped + "*";
            case ENDS_WITH:
                return escapedPrefix + "*" + escaped;
            case CONTAINS:
            default:
                return escapedPrefix + "*" + escaped + "*";
        }
    }

    /**
     * 返回已被写入过的缓存名集合；与同一 Redis 上的其它实例共享。
     */
    @Override
    public Set<String> cacheNames() {
        return new LinkedHashSet<>(client.smembers(cacheNamesKey()));
    }

    /**
     * 关闭 Redis 客户端；重复调用不会重复关闭。
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        client.close();
        closed = true;
    }

    /**
     * 把缓存名登记进内部集合；已登记时是空操作。
     */
    private void rememberCacheName(String cacheName) {
        client.sadd(cacheNamesKey(), cacheName);
    }

    /**
     * 生成 {@code cacheNames()} 内部集合的固定 key；必须包含命名空间。
     */
    private String cacheNamesKey() {
        return namespace + ":" + CacheConfig.CACHE_NAMES_NAME;
    }

    /**
     * 从内部集合精确移除指定缓存名；没有该名称时是空操作。
     */
    private void forgetCacheName(String cacheName) {
        client.srem(cacheNamesKey(), cacheName);
    }

    /**
     * 生成清理缓存时使用的 Redis glob 匹配模式。
     *
     * <p>对 {@code namespace + ":" + cacheName} 整体转义；冒号不是 glob 特殊字符，无需转义。</p>
     */
    private byte[] redisPattern(String cacheName) {
        return bytes(escapeRedisGlob(namespace + ":" + cacheName) + ":*");
    }

    /**
     * 转义 Redis glob 匹配模式中的特殊字符。
     */
    private static String escapeRedisGlob(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character == '*' || character == '?'
                    || character == '[' || character == ']' || character == '\\') {
                escaped.append('\\');
            }
            escaped.append(character);
        }
        return escaped.toString();
    }

    // ─────────── 条件操作：期望值字节装配与脚本执行的唯一定义点 ───────────

    /**
     * 条件操作的期望值字节装配点：只经本实例 codec 序列化，不经任何字符串中转。
     *
     * <p>返回 {@code byte[]} 使 {@code eval(String, List<String>, List<String>)} 在编译期不可用 ——
     * Fury 字节可能含非 UTF-8 序列与 {@code \u0000}，字符串往返后比较恒不相等。</p>
     *
     * @param codec 本实例的 value 编解码器
     * @param expectedValue 期望值，不得为 {@code null}
     * @return 与写入时一致的原始字节
     */
    static byte[] casExpectedBytes(RedisValueCodec codec, Object expectedValue) {
        return codec.serialize(expectedValue);
    }

    /**
     * 用二进制重载执行条件操作脚本；脚本、key、ARGV 全部按字节传递，key 列表恒为 1 个元素。
     *
     * @return 脚本返回 1（命中并已执行）时 {@code true}
     */
    private boolean evalCas(String script, String cacheName, String key, List<byte[]> args) {
        Object result = client.eval(
                bytes(script),
                Collections.singletonList(bytes(physicalKey(namespace, cacheName, key))),
                args);
        return result instanceof Number && ((Number) result).longValue() == 1L;
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
