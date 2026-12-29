/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.aifei;

import cn.aifei.util.Prop;
import cn.hg.aifei.websocket.ClientConfig;
import cn.hg.aifei.websocket.ServerConfig;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link Prop} 到 {@link ClientConfig} / {@link ServerConfig} 的唯一转换点：全部配置键名与解析逻辑集中于此，
 * 接入包内其它类型不得再出现配置键字符串。
 *
 * <p>键名采用 kebab-case：客户端前缀为 {@code websocket.client}（{@code uri} 必填、{@code heartbeat-seconds}、
 * 前缀键 {@code header.<name>}），服务端前缀为 {@code websocket.server}（{@code port} 必填、
 * {@code heartbeat-seconds}）。未配置的键沿用配置对象自身的默认值——默认值只在 {@link ClientConfig} /
 * {@link ServerConfig} 内定义，本类不重复声明，只在键存在时覆写。</p>
 *
 * <p>握手附加请求头（{@link ClientConfig#headers()}）无法用扁平键表达，改用前缀方案：键形如
 * {@code websocket.client.header.<name>}，其中 {@code <name>} 为请求头名、键值为请求头值。</p>
 *
 * <p>必填键缺失与取值语法非法在本类按含键名的配置错误上报；取值范围的合法性交由配置对象的 setter 与
 * {@code internal.WebSocketValidator} 负责，本类不复制任何校验规则。两类失败都表现为应用启动失败。</p>
 */
final class WebSocketConfigLoader {

    /**
     * 客户端配置键前缀。
     */
    private static final String CLIENT_PREFIX = "websocket.client";

    /**
     * 服务端配置键前缀。
     */
    private static final String SERVER_PREFIX = "websocket.server";

    /**
     * 客户端握手附加请求头的键前缀：完整键为该前缀后接请求头名。
     */
    private static final String CLIENT_HEADER_PREFIX = CLIENT_PREFIX + ".header.";

    /**
     * 配置错误消息的固定前缀。
     */
    private static final String ERROR_PREFIX = "websocket config invalid: ";

    /**
     * 禁止创建工具类实例。
     */
    private WebSocketConfigLoader() {
    }

    /**
     * 解析客户端配置。
     *
     * @param prop 配置源
     * @return 解析后的客户端配置
     * @throws IllegalArgumentException {@code prop} 为 {@code null}；必填键 {@code websocket.client.uri} 缺失；
     *         取值语法非法；或取值被配置对象的 setter 判为越界
     */
    static ClientConfig loadClientConfig(Prop prop) {
        if (prop == null) {
            throw new IllegalArgumentException("prop can not be null");
        }
        String uriKey = CLIENT_PREFIX + ".uri";
        String uri = prop.get(uriKey);
        if (uri == null) {
            throw configInvalid(uriKey, "", "value is required");
        }
        ClientConfig config = ClientConfig.of(uri);
        Integer heartbeatSeconds = intValue(prop, CLIENT_PREFIX + ".heartbeat-seconds");
        if (heartbeatSeconds != null) {
            config.setHeartbeatSeconds(heartbeatSeconds);
        }
        Map<String, String> headers = readHeaders(prop);
        if (!headers.isEmpty()) {
            config.setHeaders(headers);
        }
        return config;
    }

    /**
     * 解析服务端配置。
     *
     * @param prop 配置源
     * @return 解析后的服务端配置
     * @throws IllegalArgumentException {@code prop} 为 {@code null}；必填键 {@code websocket.server.port} 缺失；
     *         取值语法非法；或取值被配置对象的 setter 判为越界
     */
    static ServerConfig loadServerConfig(Prop prop) {
        if (prop == null) {
            throw new IllegalArgumentException("prop can not be null");
        }
        String portKey = SERVER_PREFIX + ".port";
        Integer port = intValue(prop, portKey);
        if (port == null) {
            throw configInvalid(portKey, "", "value is required");
        }
        ServerConfig config = ServerConfig.of(port);
        Integer heartbeatSeconds = intValue(prop, SERVER_PREFIX + ".heartbeat-seconds");
        if (heartbeatSeconds != null) {
            config.setHeartbeatSeconds(heartbeatSeconds);
        }
        return config;
    }

    /**
     * 读取可选整数；未配置返回 {@code null}，语法非法抛含键名的配置错误。
     *
     * @param prop 配置源
     * @param key 完整配置键
     * @return 整数取值；未配置时为 {@code null}
     * @throws IllegalArgumentException 取值无法解析为整数
     */
    private static Integer intValue(Prop prop, String key) {
        try {
            return prop.getInt(key);
        } catch (RuntimeException e) {
            throw configInvalid(key, prop.get(key), "must be an integer");
        }
    }

    /**
     * 读取 {@code websocket.client.header.<name>} 形式的握手附加请求头；未配置时返回空表。
     *
     * @param prop 配置源
     * @return 请求头名到值的映射；不为 {@code null}
     */
    private static Map<String, String> readHeaders(Prop prop) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        for (String key : prop.getProperties().stringPropertyNames()) {
            if (!key.startsWith(CLIENT_HEADER_PREFIX)) {
                continue;
            }
            String name = key.substring(CLIENT_HEADER_PREFIX.length());
            if (name.isEmpty()) {
                continue;
            }
            String value = prop.get(key);
            if (value != null) {
                headers.put(name, value);
            }
        }
        return headers;
    }

    /**
     * 构造统一格式的配置错误，消息含键名与实参，便于定位到具体配置项。
     *
     * @param key 完整配置键
     * @param value 原始取值
     * @param reason 失败原因
     * @return 配置错误异常
     */
    private static IllegalArgumentException configInvalid(String key, String value, String reason) {
        return new IllegalArgumentException(ERROR_PREFIX + key + "=" + value + ", reason=" + reason);
    }
}
