/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http.demo;

import cn.aifei.config.AifeiConfig;
import cn.aifei.config.Plugins;
import cn.aifei.config.Routes;
import cn.aifei.config.Settings;
import cn.aifei.eco.arch.In;
import cn.aifei.eco.arch.IoDispatcher;
import cn.aifei.eco.arch.IoHandler;
import cn.aifei.eco.arch.Out;
import cn.aifei.log.log4j.Log4jLogFactory;
import cn.aifei.server.undertow.UndertowServer;
import cn.aifei.util.Prop;
import cn.aifei.util.PropKit;
import cn.hg.aifei.http.aifei.HttpPlugin;
import cn.hg.aifei.http.demo.internal.DemoInterceptor;
import cn.hg.aifei.http.demo.echo.EchoHandler;

/**
 * 装配中心：自写 HIO + aifei-http 的装配入口（单个 {@link HttpPlugin}）。
 *
 * <p>出站客户端的接入方式即「在 {@code config(Plugins)} 里
 * {@code plugins.add(new HttpPlugin(prop).addInterceptor(...))}」——构造函数只持 {@code Prop}，
 * 解析校验、建客户端、把 {@code HttpClient} 注册为 {@code @Inject} 单例都发生在内核统一启动插件时的
 * {@link HttpPlugin#start()}，配置有误即应用启动失败，不留半装配状态。</p>
 *
 * <p>拦截器必须<b>在 {@code start()} 之前</b>经 {@code addInterceptor} 按序登记：模块不从容器按类型取拦截器，
 * 顺序就是这里的调用顺序。本 demo 用同一个记录型拦截器登记 3 个实例（{@code demo-a/b/c}），
 * 以便页面直接看到「进入正序、收尾逆序」。</p>
 *
 * <p>回环基址默认按 {@code undertow.port} 推导为 {@code http://127.0.0.1:<port>}（缺失取 80）；
 * 显式配置 {@code demo.self-base-url} 且非空时以配置为准。host 恒为 127.0.0.1，不读 {@code undertow.host}。</p>
 *
 */
public class DemoAppConfig implements AifeiConfig<In, Out> {

    /**
     * 切换配置文件的系统属性名；默认使用 {@link #DEFAULT_CONFIG}。
     */
    public static final String CONFIG_KEY = "demo.config";

    /**
     * 默认配置文件，位于 classpath 根。
     */
    public static final String DEFAULT_CONFIG = "app-config.txt";

    /**
     * 回环目标基址配置键：显式配置（非空）时优先于端口推导；只允许指向本机自身。
     */
    public static final String SELF_BASE_URL_KEY = "demo.self-base-url";

    /**
     * 可控回环目标端点路径，回环基址 + 本路径即演示端点的请求目标。
     */
    public static final String ECHO_PATH = "/demo/echo";

    /**
     * 演示用拦截器名称（进入顺序 = 登记顺序）。
     */
    public static final String[] INTERCEPTOR_NAMES = {"demo-a", "demo-b", "demo-c"};

    /**
     * 配置源；在 {@link #config(Settings)} 内载入，供 {@link #config(Plugins)} 与 {@link #onStart()} 使用。
     */
    Prop p;

    /**
     * 偏好配置：载入 {@code app-config.txt}，装配日志工厂、Server 与两级 Handler。
     *
     * <p>Handler 顺序即责任链顺序：{@link EchoHandler} 命中 {@code /demo/echo} 时自行应答（指定状态码 / 延迟 / gzip / 302）；
     * 其余路径交棒给 {@link IoHandler}（路由到 Service 或静态资源）。</p>
     *
     * @param settings aifei 偏好设置，用于挂载日志工厂、Server 与 Handler 链
     */
    @Override
    public void config(Settings<In, Out> settings) {
        // 用 -Ddemo.config=xxx.txt 可切换配置文件；端口由 -Dundertow.port 决定
        p = PropKit.use(System.getProperty(CONFIG_KEY, DEFAULT_CONFIG));
        // 回环基址镜像：解析与校验仍由本 demo 配置负责，Service / EchoHandler 只读 DemoRuntimeConfig
        DemoRuntimeConfig.init(p);
        settings.setLogFactory(new Log4jLogFactory());
        settings.setServer(new UndertowServer(), new IoDispatcher());
        settings.addHandler(new EchoHandler());
        settings.addHandler(new IoHandler(p.getBoolean("printAction", false), "view"));
    }

    /**
     * 路由配置：只扫描 Service 包下声明了 {@code @Path} 的类（HIO / 记录型类不参与路由）。
     *
     * @param routes 路由配置入口
     */
    @Override
    public void config(Routes routes) {
        routes.scan("cn.hg.aifei.http.demo.service");
    }

    /**
     * 插件配置：装配 aifei-http（由此获得 {@code @Inject HttpClient} 单例），并在启动前登记拦截器。
     *
     * @param plugins 插件注册入口
     */
    @Override
    public void config(Plugins plugins) {
        HttpPlugin httpPlugin = new HttpPlugin(p);
        for (int i = 0; i < INTERCEPTOR_NAMES.length; i++) {
            // 只有第一个实例参与「请求数 / 尝试数 / 重试数」计数，避免 3 个实例把计数放大 3 倍
            httpPlugin.addInterceptor(new DemoInterceptor(INTERCEPTOR_NAMES[i], i == 0));
        }
        plugins.add(httpPlugin);
    }

    /**
     * 启动完成后打印关键信息，便于确认装配结果与验证地址。
     */
    @Override
    public void onStart() {
        System.out.println("[aifei-http-demo] http.gzip: " + p.get("http.gzip", "false")
                + "，http.retry-interval: " + p.get("http.retry-interval", "200")
                + "，回环基址: " + DemoRuntimeConfig.selfBaseUrl()
                + "，拦截器: " + String.join("/", INTERCEPTOR_NAMES)
                + "，验证地址: " + DemoRuntimeConfig.selfBaseUrl() + "/http/demo/state");
    }

    /**
     * 停止时打印提示；客户端实例的清理由 {@link HttpPlugin#stop()} 负责。
     */
    @Override
    public void onStop() {
        System.out.println("[aifei-http-demo] 已停止");
    }
}
