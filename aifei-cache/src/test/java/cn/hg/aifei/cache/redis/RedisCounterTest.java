/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.redis;

import cn.hg.aifei.cache.CacheTestUtil;
import cn.hg.aifei.cache.internal.CacheConfig;
import org.junit.Test;
import redis.clients.jedis.RedisClient;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * {@link RedisCounter} 的离线用例：构造器的命名空间校验与计数值文本解析，不依赖 Redis。
 *
 * <p>本类位于 {@code cn.hg.aifei.cache.redis} 包，以便调用包级可见的构造器与
 * {@code parseCounterValue}；客户端指向不可达地址且不发起任何命令。</p>
 */
public class RedisCounterTest {

    /**
     * 计数值文本不合法时的统一消息。
     */
    private static final String INVALID_MESSAGE = "counter value must be Redis integer with ttl";

    /**
     * 命名空间为 {@code null} 或空白时抛 {@code IllegalArgumentException}，而不是空指针异常。
     */
    @Test
    public void shouldRejectBlankNamespace() {
        RedisClient client = unreachableClient();
        try {
            assertEquals("namespace can not be blank",
                    assertThrows(IllegalArgumentException.class,
                            () -> new RedisCounter(client, null, CacheConfig.DEFAULT_TTL)).getMessage());
            assertEquals("namespace can not be blank",
                    assertThrows(IllegalArgumentException.class,
                            () -> new RedisCounter(client, "  ", CacheConfig.DEFAULT_TTL)).getMessage());
        } finally {
            client.close();
        }
    }

    /**
     * 命名空间含 {@code :} 时抛 {@code IllegalArgumentException}：它是物理 key 的分段符。
     */
    @Test
    public void shouldRejectNamespaceWithColon() {
        RedisClient client = unreachableClient();
        try {
            assertEquals("namespace must not contain ':'",
                    assertThrows(IllegalArgumentException.class,
                            () -> new RedisCounter(client, "ns:x", CacheConfig.DEFAULT_TTL)).getMessage());
        } finally {
            client.close();
        }
    }

    /**
     * 合法计数文本按 Redis 的整数语法解析。
     */
    @Test
    public void shouldParseRedisIntegerText() {
        assertEquals(Long.valueOf(0L), RedisCounter.parseCounterValue("0"));
        assertEquals(Long.valueOf(-5L), RedisCounter.parseCounterValue("-5"));
        assertEquals(Long.valueOf(Long.MAX_VALUE), RedisCounter.parseCounterValue("9223372036854775807"));
        assertEquals(Long.valueOf(Long.MIN_VALUE), RedisCounter.parseCounterValue("-9223372036854775808"));
    }

    /**
     * 非 Redis 整数文本一律抛 {@code IllegalStateException}：{@code +} 前缀不被接受。
     */
    @Test
    public void shouldRejectNonIntegerText() {
        for (String text : new String[]{"", "-", "not-a-number", " 5", "5.0", "+5"}) {
            assertEquals(text, INVALID_MESSAGE,
                    assertThrows(IllegalStateException.class,
                            () -> RedisCounter.parseCounterValue(text)).getMessage());
        }
    }

    /**
     * 固定的不可达地址：只构建客户端，不建立连接。
     */
    private static RedisClient unreachableClient() {
        return new RedisConfig().read(CacheTestUtil.prop(
                "cache.jedis.host", "127.0.0.1",
                "cache.jedis.port", "1",
                "cache.jedis.connectionTimeoutMillis", "200",
                "cache.jedis.socketTimeoutMillis", "200",
                "cache.jedis.maxWaitMillis", "500"), "cache")
                .createClient();
    }
}
