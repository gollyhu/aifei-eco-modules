/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.aifei;

import cn.aifei.aop.AopKit;
import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import cn.hg.aifei.websocket.ClientConfig;
import cn.hg.aifei.websocket.ClientListener;
import cn.hg.aifei.websocket.WebSocketClient;
import cn.hg.aifei.websocket.WebSocketUtil;

/**
 * 客户端装配入口：应用启动时按 {@code websocket.client.*} 配置构建客户端、发起建连，并把它注册为
 * {@code @Inject WebSocketClient} 单例；应用停止时关闭客户端。
 *
 * <p>在 {@code AifeiConfig#config(Plugins)} 内 {@code plugins.add(new WebSocketClientPlugin(prop, listener))}
 * 完成装配。构造器只持有 {@code Prop} 与监听器引用，不解析、不校验、不建连；配置解析、构建与建连在
 * {@link #start()} 内完成，配置有误即抛出异常使应用启动失败，不留半装配状态。</p>
 *
 * <p>监听器是对象引用、配置里表达不了，故经构造器传入。与服务端各自独立装配：只出站连第三方服务的应用仅装配
 * 本插件，无需配置 {@code websocket.server.*}。本插件只校验配置，不校验对端连通性：对端此刻不可达时应用照常启动，
 * 客户端在后台按内置退避重连。</p>
 */
public class WebSocketClientPlugin implements Plugin {

    /**
     * 配置源；解析发生在 {@link #start()}。
     */
    private final Prop prop;

    /**
     * 客户端回调；建连时交给实例。
     */
    private final ClientListener listener;

    /**
     * 已装配的客户端；{@code null} 表示尚未装配，{@link #start()} 与 {@link #stop()} 据此保持幂等。
     */
    private WebSocketClient client;

    /**
     * 创建插件：只保存配置与监听器引用，不做任何解析、校验或建连。
     *
     * @param prop 配置源
     * @param listener 客户端回调
     * @throws IllegalArgumentException {@code prop} 或 {@code listener} 为 {@code null}
     */
    public WebSocketClientPlugin(Prop prop, ClientListener listener) {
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
     * 解析配置、构建客户端、发起建连并注册 {@code @Inject} 单例；重复启动为无操作。
     *
     * @throws IllegalArgumentException 配置缺失、语法非法或取值越界
     * @throws cn.hg.aifei.websocket.WebSocketException 构建失败的运行态故障
     */
    @Override
    public synchronized void start() {
        if (client != null) {
            return;
        }
        ClientConfig config = WebSocketConfigLoader.loadClientConfig(prop);
        WebSocketClient created = WebSocketUtil.createClient(config, listener);
        created.connect();
        AopKit.get().addSingletonObject(WebSocketClient.class, created);
        this.client = created;
    }

    /**
     * 关闭已装配的客户端；未装配或重复停止时为无操作。
     */
    @Override
    public synchronized void stop() {
        if (client == null) {
            return;
        }
        client.close();
        client = null;
    }
}
