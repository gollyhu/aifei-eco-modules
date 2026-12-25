/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.redis;

import cn.hg.aifei.cache.CacheTestUtil;
import org.junit.Test;
import redis.clients.jedis.RedisProtocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * {@code RedisConfig#createClientConfig()} 的协议分支用例：{@code resp3} 未配置时由 Jedis 自动协商，
 * 显式 {@code true} 强制 RESP3，显式 {@code false} 强制 RESP2，显式项优先于 URI 的 {@code protocol} 参数。
 *
 * <p>本类位于 {@code cn.hg.aifei.cache.redis} 包，以便调用包级私有的 {@code createClientConfig()}；
 * 只构建配置对象，不建立任何连接。</p>
 */
public class RedisConfigClientConfigTest {

    /**
     * 显式 {@code resp3 = false} 必须强制 RESP2，即使 URI 里写着 {@code protocol=3}。
     */
    @Test
    public void shouldForceResp2WhenResp3ExplicitlyFalse() {
        assertEquals(RedisProtocol.RESP2,
                new RedisConfig().read(CacheTestUtil.prop(
                        "cache.jedis.uri", "redis://127.0.0.1:6379/0?protocol=3",
                        "cache.jedis.resp3", "false"), "cache")
                        .createClientConfig()
                        .getRedisProtocol());
    }

    /**
     * 显式 {@code resp3 = true} 必须强制 RESP3，即使 URI 里写着 {@code protocol=2}。
     */
    @Test
    public void shouldForceResp3WhenResp3ExplicitlyTrue() {
        assertEquals(RedisProtocol.RESP3,
                new RedisConfig().read(CacheTestUtil.prop(
                        "cache.jedis.uri", "redis://127.0.0.1:6379/0?protocol=2",
                        "cache.jedis.resp3", "true"), "cache")
                        .createClientConfig()
                        .getRedisProtocol());
    }

    /**
     * 未显式配置 {@code resp3} 时，URI 的 {@code protocol} 参数生效。
     */
    @Test
    public void shouldKeepUriProtocolWhenResp3Absent() {
        assertEquals(RedisProtocol.RESP3,
                new RedisConfig().read(CacheTestUtil.prop(
                        "cache.jedis.uri", "redis://127.0.0.1:6379/0?protocol=3"), "cache")
                        .createClientConfig()
                        .getRedisProtocol());
    }

    /**
     * 两者都未配置时不设置协议，由 Jedis 自动协商。
     */
    @Test
    public void shouldLeaveProtocolUnsetWhenNeitherConfigured() {
        assertNull(new RedisConfig().createClientConfig().getRedisProtocol());
    }
}
