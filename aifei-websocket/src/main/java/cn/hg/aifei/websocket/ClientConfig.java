/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import cn.hg.aifei.websocket.internal.WebSocketValidator;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 客户端配置：目标地址、心跳间隔与握手附加请求头。
 *
 * <p>用 {@link #of(String)} 创建，心跳间隔默认 {@code 30} 秒（{@code 0} 表示禁用）。
 * 默认值只在本类定义，配置读取方不重复声明。</p>
 */
public final class ClientConfig {

    /**
     * 心跳间隔（秒）的默认值。
     */
    private static final int DEFAULT_HEARTBEAT_SECONDS = 30;

    /**
     * 目标地址；必填。
     */
    private final String uri;

    /**
     * 心跳间隔（秒）；{@code 0} 表示禁用。
     */
    private int heartbeatSeconds = DEFAULT_HEARTBEAT_SECONDS;

    /**
     * 握手附加请求头；默认空。
     */
    private Map<String, String> headers = new LinkedHashMap<String, String>();

    /**
     * 用目标地址构造配置；仅经 {@link #of(String)} 创建。
     *
     * @param uri 目标地址，形如 {@code ws://host:port/path} 或 {@code wss://host:port/path}
     * @throws IllegalArgumentException {@code uri} 为 {@code null} 或空白
     */
    private ClientConfig(String uri) {
        this.uri = WebSocketValidator.requireUri(uri);
    }

    /**
     * 用目标地址创建客户端配置，其余字段取默认值。
     *
     * @param uri 目标地址，形如 {@code ws://host:port/path} 或 {@code wss://host:port/path}
     * @return 新建的客户端配置
     * @throws IllegalArgumentException {@code uri} 为 {@code null} 或空白
     */
    public static ClientConfig of(String uri) {
        return new ClientConfig(uri);
    }

    /**
     * 返回目标地址。
     *
     * @return 目标地址；不为 {@code null}
     */
    public String uri() {
        return uri;
    }

    /**
     * 返回心跳间隔（秒）。
     *
     * @return 心跳间隔（秒）；默认 {@code 30}，{@code 0} 表示禁用
     */
    public int heartbeatSeconds() {
        return heartbeatSeconds;
    }

    /**
     * 设置心跳间隔（秒）；{@code 0} 表示禁用。
     *
     * @param seconds 心跳间隔（秒）
     * @return 本配置对象
     * @throws IllegalArgumentException {@code seconds} 超出 {@code [0, 2147483]}
     */
    public ClientConfig setHeartbeatSeconds(int seconds) {
        this.heartbeatSeconds = WebSocketValidator.requireHeartbeatSeconds(seconds);
        return this;
    }

    /**
     * 返回握手附加请求头。
     *
     * @return 只读的请求头映射；不为 {@code null}
     */
    public Map<String, String> headers() {
        return Collections.unmodifiableMap(headers);
    }

    /**
     * 设置握手附加请求头。
     *
     * @param headers 请求头，键为头名、值为头取值
     * @return 本配置对象
     * @throws IllegalArgumentException {@code headers} 为 {@code null}，头名或头值为 {@code null}，
     *         头名含 {@code ':'}，或头名 / 头值含 CR、LF
     */
    public ClientConfig setHeaders(Map<String, String> headers) {
        this.headers = WebSocketValidator.requireHeaders(headers);
        return this;
    }
}
