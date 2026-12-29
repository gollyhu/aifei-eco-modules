/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.aifei;

import cn.aifei.aop.AopKit;
import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import cn.hg.aifei.websocket.ServerConfig;
import cn.hg.aifei.websocket.ServerListener;
import cn.hg.aifei.websocket.WebSocketServer;
import cn.hg.aifei.websocket.WebSocketUtil;

/**
 * 服务端装配入口：应用启动时按 {@code websocket.server.*} 配置构建服务端、绑定监听端口，并把它注册为
 * {@code @Inject WebSocketServer} 单例；应用停止时停止服务端。
 *
 * <p>在 {@code AifeiConfig#config(Plugins)} 内 {@code plugins.add(new WebSocketServerPlugin(prop, listener))}
 * 完成装配。构造器只持有 {@code Prop} 与监听器引用，不解析、不校验、不监听端口；配置解析、构建与启动在
 * {@link #start()} 内完成，配置有误即抛出异常使应用启动失败，不留半装配状态。</p>
 *
 * <p>监听器是对象引用、配置里表达不了，故经构造器传入。与客户端各自独立装配：只做服务端的应用仅装配本插件，
 * 无需配置 {@code websocket.client.*}；{@code websocket.server.port} 为必填键，缺失即启动失败。</p>
 */
public class WebSocketServerPlugin implements Plugin {

    /**
     * 配置源；解析发生在 {@link #start()}。
     */
    private final Prop prop;

    /**
     * 服务端回调；启动时交给实例。
     */
    private final ServerListener listener;

    /**
     * 已装配的服务端；{@code null} 表示尚未装配，{@link #start()} 与 {@link #stop()} 据此保持幂等。
     */
    private WebSocketServer server;

    /**
     * 创建插件：只保存配置与监听器引用，不做任何解析、校验或端口监听。
     *
     * @param prop 配置源
     * @param listener 服务端回调
     * @throws IllegalArgumentException {@code prop} 或 {@code listener} 为 {@code null}
     */
    public WebSocketServerPlugin(Prop prop, ServerListener listener) {
        if (prop == null) {
            throw new IllegalArgumentException("prop can not be null");
        }
        if (listener == null) {
            throw new IllegalArgumentException("listener can not be null");
        }
        this.prop = prop;
        this.listener = listener;
    }

    /**
     * 解析配置、构建服务端、绑定监听端口并注册 {@code @Inject} 单例；重复启动为无操作。
     *
     * @throws IllegalArgumentException 配置缺失、语法非法或取值越界
     * @throws cn.hg.aifei.websocket.WebSocketException 端口绑定失败
     */
    @Override
    public synchronized void start() {
        if (server != null) {
            return;
        }
        ServerConfig config = WebSocketConfigLoader.loadServerConfig(prop);
        WebSocketServer created = WebSocketUtil.createServer(config, listener);
        created.start();
        AopKit.get().addSingletonObject(WebSocketServer.class, created);
        this.server = created;
    }

    /**
     * 停止已装配的服务端；未装配或重复停止时为无操作。
     */
    @Override
    public synchronized void stop() {
        if (server == null) {
            return;
        }
        server.stop();
        server = null;
    }
}
