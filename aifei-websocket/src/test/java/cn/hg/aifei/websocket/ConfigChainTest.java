/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 配置对象的链式调用契约：基类 {@link WebSocketConfig} 的 setter 与子类自身 setter 以任意顺序混排都能继续链式调用。
 */
public class ConfigChainTest {

    /**
     * 客户端配置：先设置子类属性再调基类 setter，或反向，均返回可继续链式的 {@link ClientConfig}。
     */
    @Test
    public void shouldChainClientConfigSettersInBothOrders() {
        MessageCodec codec = new StubCodec();

        ClientConfig subclassFirst = new ClientConfig()
                .setUri("ws://127.0.0.1:1/")
                .setCodec(codec)
                .setAutoReconnect(true)
                .setHeartbeatSeconds(15);
        assertSame(codec, subclassFirst.codec());
        assertTrue(subclassFirst.isAutoReconnect());
        assertEquals(15, subclassFirst.heartbeatSeconds());

        ClientConfig baseFirst = new ClientConfig()
                .setCodec(codec)
                .setHeartbeatSeconds(10)
                .setUri("ws://127.0.0.1:2/")
                .setConnectTimeoutMillis(2000);
        assertSame(codec, baseFirst.codec());
        assertEquals(10, baseFirst.heartbeatSeconds());
        assertEquals("ws://127.0.0.1:2/", baseFirst.uri());
        assertEquals(2000, baseFirst.connectTimeoutMillis());
    }

    /**
     * 服务端配置：基类 setter 与子类 setter 以任意顺序混排均返回可继续链式的 {@link ServerConfig}。
     */
    @Test
    public void shouldChainServerConfigSettersInBothOrders() {
        MessageCodec codec = new StubCodec();

        ServerConfig subclassFirst = new ServerConfig()
                .setPort(0)
                .setCodec(codec)
                .setReuseAddress(false)
                .setHeartbeatSeconds(15);
        assertSame(codec, subclassFirst.codec());
        assertEquals(0, subclassFirst.port());
        assertFalse(subclassFirst.isReuseAddress());
        assertEquals(15, subclassFirst.heartbeatSeconds());

        ServerConfig baseFirst = new ServerConfig()
                .setCodec(codec)
                .setHeartbeatSeconds(10)
                .setHost("127.0.0.1")
                .setMaxPendingConnections(16);
        assertSame(codec, baseFirst.codec());
        assertEquals(10, baseFirst.heartbeatSeconds());
        assertEquals("127.0.0.1", baseFirst.host());
        assertEquals(16, baseFirst.maxPendingConnections());
    }

    /**
     * 测试用最小编解码器：不做实际转换。
     */
    private static final class StubCodec implements MessageCodec {

        @Override
        public Message encode(Object payload) {
            return Message.text(String.valueOf(payload));
        }

        @Override
        public <T> T decode(Message message, Class<T> type) {
            return null;
        }
    }
}
