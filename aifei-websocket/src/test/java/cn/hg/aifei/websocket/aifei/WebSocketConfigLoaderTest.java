/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.aifei;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.aifei.util.Prop;
import cn.hg.aifei.websocket.ClientConfig;
import cn.hg.aifei.websocket.ClientListener;
import cn.hg.aifei.websocket.ServerConfig;
import cn.hg.aifei.websocket.ServerListener;
import java.util.Map;
import org.junit.Test;

/**
 * {@link WebSocketConfigLoader} 的 5 个配置键定义点：必填键、键覆盖、错误消息格式与默认值来源。
 *
 * <p>{@code WebSocketConfigLoader} 是包级私有类型，故本测试与源文件同包。默认值与取值范围校验的唯一
 * 定义点在配置对象与 {@code internal.WebSocketValidator}，本类只断言「未配置沿用默认值、已配置按 setter
 * 规则生效、错误消息带键名」。插件的配置失败同样表现为启动失败。</p>
 */
public class WebSocketConfigLoaderTest {

    /**
     * 只配置必填的地址键时，其余客户端字段沿用 {@link ClientConfig} 的默认值（心跳 30 秒、无附加请求头）。
     */
    @Test
    public void shouldUseClientDefaultsWhenOnlyUriConfigured() {
        ClientConfig config = WebSocketConfigLoader.loadClientConfig(
                prop("websocket.client.uri", "ws://127.0.0.1:9000/"));

        assertEquals("ws://127.0.0.1:9000/", config.uri());
        assertEquals("心跳间隔默认 30 秒", 30, config.heartbeatSeconds());
        assertTrue(config.headers().isEmpty());
    }

    /**
     * 已配置的客户端键必须覆盖默认值，并落到对应字段。
     */
    @Test
    public void shouldOverrideClientKeys() {
        ClientConfig config = WebSocketConfigLoader.loadClientConfig(prop(
                "websocket.client.uri", "wss://example.test:8443/ws",
                "websocket.client.heartbeat-seconds", "15"));

        assertEquals("wss://example.test:8443/ws", config.uri());
        assertEquals(15, config.heartbeatSeconds());
    }

    /**
     * {@code websocket.client.header.<name>} 前缀键被解析为握手附加请求头，前缀本身不进入头名。
     */
    @Test
    public void shouldParseClientHeaderPrefix() {
        ClientConfig config = WebSocketConfigLoader.loadClientConfig(prop(
                "websocket.client.uri", "ws://127.0.0.1:9000/",
                "websocket.client.header.Authorization", "Bearer t0ken",
                "websocket.client.header.X-Tenant", "tenant-1"));

        Map<String, String> headers = config.headers();
        assertEquals(2, headers.size());
        assertEquals("Bearer t0ken", headers.get("Authorization"));
        assertEquals("tenant-1", headers.get("X-Tenant"));
    }

    /**
     * 前缀后没有头名的键（如 {@code websocket.client.header.}）被忽略，不产出空头名。
     */
    @Test
    public void shouldIgnoreHeaderKeyWithoutName() {
        ClientConfig config = WebSocketConfigLoader.loadClientConfig(prop(
                "websocket.client.uri", "ws://127.0.0.1:9000/",
                "websocket.client.header.", "value"));

        assertTrue(config.headers().isEmpty());
    }

    /**
     * 必填键 {@code websocket.client.uri} 缺失即抛错，消息按统一格式带键名与原因。
     */
    @Test
    public void shouldRejectMissingClientUri() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadClientConfig(
                        prop("websocket.client.heartbeat-seconds", "30")));
        assertEquals("websocket config invalid: websocket.client.uri=, reason=value is required",
                exception.getMessage());
    }

    /**
     * 客户端心跳取值语法非法按统一格式上报，原样带出错误取值。
     */
    @Test
    public void shouldRejectNonNumericClientHeartbeat() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadClientConfig(prop(
                        "websocket.client.uri", "ws://127.0.0.1:9000/",
                        "websocket.client.heartbeat-seconds", "abc")));
        assertEquals("websocket config invalid: websocket.client.heartbeat-seconds=abc, reason=must be an integer",
                exception.getMessage());
    }

    /**
     * 客户端心跳取值越界由配置对象 setter 的唯一校验定义点判失败，loader 不复制校验规则。
     */
    @Test
    public void shouldRejectOutOfRangeClientHeartbeat() {
        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadClientConfig(prop(
                        "websocket.client.uri", "ws://127.0.0.1:9000/",
                        "websocket.client.heartbeat-seconds", "-1")));
        assertTrue("越界应由 setter 校验报错：" + negative.getMessage(),
                negative.getMessage().contains("heartbeatSeconds"));

        assertThrows(IllegalArgumentException.class, () -> WebSocketConfigLoader.loadClientConfig(prop(
                "websocket.client.uri", "ws://127.0.0.1:9000/",
                "websocket.client.heartbeat-seconds", "2147484")));
    }

    /**
     * 只配置必填的端口键时，其余服务端字段沿用 {@link ServerConfig} 的默认值（心跳 30 秒）；端口 {@code 0} 合法。
     */
    @Test
    public void shouldUseServerDefaultsWhenOnlyPortConfigured() {
        ServerConfig config = WebSocketConfigLoader.loadServerConfig(prop("websocket.server.port", "0"));

        assertEquals(0, config.port());
        assertEquals("心跳间隔默认 30 秒", 30, config.heartbeatSeconds());
    }

    /**
     * 已配置的服务端键必须覆盖默认值，并落到对应字段。
     */
    @Test
    public void shouldOverrideServerKeys() {
        ServerConfig config = WebSocketConfigLoader.loadServerConfig(prop(
                "websocket.server.port", "8080",
                "websocket.server.heartbeat-seconds", "15"));

        assertEquals(8080, config.port());
        assertEquals(15, config.heartbeatSeconds());
    }

    /**
     * 必填键 {@code websocket.server.port} 缺失即抛错，消息按统一格式带键名与原因。
     */
    @Test
    public void shouldRejectMissingServerPort() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadServerConfig(prop("websocket.server.host", "127.0.0.1")));
        assertEquals("websocket config invalid: websocket.server.port=, reason=value is required",
                exception.getMessage());
    }

    /**
     * 端口取值语法非法按统一格式上报，原样带出错误取值。
     */
    @Test
    public void shouldRejectNonNumericServerPort() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadServerConfig(
                        prop("websocket.server.port", "not-a-port")));
        assertEquals("websocket config invalid: websocket.server.port=not-a-port, reason=must be an integer",
                exception.getMessage());
    }

    /**
     * 端口越界由配置对象 setter 的唯一校验定义点判失败。
     */
    @Test
    public void shouldRejectOutOfRangeServerPort() {
        IllegalArgumentException tooHigh = assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadServerConfig(prop("websocket.server.port", "70000")));
        assertTrue("越界应由 setter 校验报错：" + tooHigh.getMessage(),
                tooHigh.getMessage().contains("port"));

        assertThrows(IllegalArgumentException.class,
                () -> WebSocketConfigLoader.loadServerConfig(prop("websocket.server.port", "-1")));
    }

    /**
     * 配置源为 {@code null} 属用户错误。
     */
    @Test
    public void shouldRejectNullProp() {
        assertThrows(IllegalArgumentException.class, () -> WebSocketConfigLoader.loadClientConfig(null));
        assertThrows(IllegalArgumentException.class, () -> WebSocketConfigLoader.loadServerConfig(null));
    }

    /**
     * 已删除的历史配置键不再产生任何作用：既不被读取，也不影响默认值，且不会因取值语法非法而报错。
     */
    @Test
    public void shouldIgnoreRemovedLegacyKeys() {
        ClientConfig client = WebSocketConfigLoader.loadClientConfig(prop(
                "websocket.client.uri", "ws://127.0.0.1:9000/",
                "websocket.client.codec", "cn.example.NotExists",
                "websocket.client.auto-reconnect", "true",
                "websocket.client.max-retries", "9",
                "websocket.client.initial-retry-delay-millis", "120",
                "websocket.client.max-retry-delay-millis", "60000",
                "websocket.client.retry-jitter-ratio", "0.35",
                "websocket.client.connect-timeout-millis", "1500"));
        assertEquals("未配置心跳键时沿用默认值", 30, client.heartbeatSeconds());
        assertTrue(client.headers().isEmpty());

        ServerConfig server = WebSocketConfigLoader.loadServerConfig(prop(
                "websocket.server.port", "0",
                "websocket.server.host", "127.0.0.1",
                "websocket.server.reuse-address", "false",
                "websocket.server.session-idle-timeout-seconds", "120",
                "websocket.server.max-pending-connections", "64"));
        assertEquals(0, server.port());
        assertEquals("未配置心跳键时沿用默认值", 30, server.heartbeatSeconds());
    }

    /**
     * 配置有误时插件启动即失败（不留半装配）：必填键缺失与取值越界都在建连 / 绑定端口之前抛出。
     */
    @Test
    public void shouldFailPluginStartOnInvalidConfig() {
        IllegalArgumentException missingUri = assertThrows(IllegalArgumentException.class,
                () -> new WebSocketClientPlugin(
                        prop("websocket.client.heartbeat-seconds", "30"), new ClientListener() { }).start());
        assertEquals("websocket config invalid: websocket.client.uri=, reason=value is required",
                missingUri.getMessage());

        IllegalArgumentException missingPort = assertThrows(IllegalArgumentException.class,
                () -> new WebSocketServerPlugin(
                        prop("websocket.server.host", "127.0.0.1"), new ServerListener() { }).start());
        assertEquals("websocket config invalid: websocket.server.port=, reason=value is required",
                missingPort.getMessage());

        IllegalArgumentException badPort = assertThrows(IllegalArgumentException.class,
                () -> new WebSocketServerPlugin(
                        prop("websocket.server.port", "70000"), new ServerListener() { }).start());
        assertTrue("端口越界应在绑定前失败：" + badPort.getMessage(), badPort.getMessage().contains("port"));
    }

    /**
     * 尚未装配的插件重复 {@code stop()} 为无操作，不抛异常、不触发任何外部动作。
     */
    @Test
    public void shouldTreatPluginStopBeforeStartAsNoOp() {
        WebSocketClientPlugin clientPlugin = new WebSocketClientPlugin(
                prop("websocket.client.uri", "ws://127.0.0.1:9000/"), new ClientListener() { });
        clientPlugin.stop();
        clientPlugin.stop();

        WebSocketServerPlugin serverPlugin = new WebSocketServerPlugin(
                prop("websocket.server.port", "0"), new ServerListener() { });
        serverPlugin.stop();
        serverPlugin.stop();
    }

    /**
     * 两个插件的构造器都不接受 {@code null} 配置源或 {@code null} 监听器。
     */
    @Test
    public void shouldRejectNullPluginArguments() {
        assertThrows(IllegalArgumentException.class, () -> new WebSocketClientPlugin(null, new ClientListener() { }));
        assertThrows(IllegalArgumentException.class, () -> new WebSocketClientPlugin(new Prop(), null));
        assertThrows(IllegalArgumentException.class, () -> new WebSocketServerPlugin(null, new ServerListener() { }));
        assertThrows(IllegalArgumentException.class, () -> new WebSocketServerPlugin(new Prop(), null));
    }

    /**
     * 由交替出现的键值对构造 {@link Prop}，与仓库内既有测试的构造约定一致。
     *
     * @param keyValues 交替出现的键与值
     * @return 配置对象
     */
    private static Prop prop(String... keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("keyValues must be key/value pairs");
        }
        Prop prop = new Prop();
        for (int i = 0; i < keyValues.length; i += 2) {
            prop.getProperties().setProperty(keyValues[i], keyValues[i + 1]);
        }
        return prop;
    }
}
