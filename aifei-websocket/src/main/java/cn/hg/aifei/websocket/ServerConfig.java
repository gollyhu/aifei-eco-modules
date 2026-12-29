/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import cn.hg.aifei.websocket.internal.WebSocketValidator;

/**
 * 服务端配置：监听端口与心跳间隔。
 *
 * <p>用 {@link #of(int)} 创建，心跳间隔默认 {@code 30} 秒（{@code 0} 表示禁用）。
 * 默认值只在本类定义，配置读取方不重复声明。监听地址固定为通配地址，不接受配置。</p>
 */
public final class ServerConfig {

    /**
     * 心跳间隔（秒）的默认值。
     */
    private static final int DEFAULT_HEARTBEAT_SECONDS = 30;

    /**
     * 监听端口；{@code 0} 表示由系统分配随机端口。
     */
    private final int port;

    /**
     * 心跳间隔（秒）；{@code 0} 表示禁用。
     */
    private int heartbeatSeconds = DEFAULT_HEARTBEAT_SECONDS;

    /**
     * 用监听端口构造配置；仅经 {@link #of(int)} 创建。
     *
     * @param port 监听端口；{@code 0} 表示由系统分配随机端口
     * @throws IllegalArgumentException {@code port} 超出 {@code [0, 65535]}
     */
    private ServerConfig(int port) {
        this.port = WebSocketValidator.requirePort(port);
    }

    /**
     * 用监听端口创建服务端配置，其余字段取默认值。
     *
     * @param port 监听端口；{@code 0} 表示由系统分配随机端口
     * @return 新建的服务端配置
     * @throws IllegalArgumentException {@code port} 超出 {@code [0, 65535]}
     */
    public static ServerConfig of(int port) {
        return new ServerConfig(port);
    }

    /**
     * 返回监听端口。
     *
     * @return 监听端口；{@code 0} 表示由系统分配随机端口
     */
    public int port() {
        return port;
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
    public ServerConfig setHeartbeatSeconds(int seconds) {
        this.heartbeatSeconds = WebSocketValidator.requireHeartbeatSeconds(seconds);
        return this;
    }
}
