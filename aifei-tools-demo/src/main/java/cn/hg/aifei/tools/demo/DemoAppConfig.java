/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo;

import cn.aifei.config.AifeiConfig;
import cn.aifei.config.Plugins;
import cn.aifei.config.Routes;
import cn.aifei.config.Settings;
import cn.aifei.server.undertow.UndertowServer;
import cn.aifei.util.Prop;
import cn.aifei.util.PropKit;
import cn.hg.aifei.cache.CachePlugin;
import cn.hg.aifei.tools.demo.arch.In;
import cn.hg.aifei.tools.demo.arch.IoDispatcher;
import cn.hg.aifei.tools.demo.arch.IoHandler;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.console.ConsoleLogFactory;

/**
 * 装配中心：aifei-tools 演示站的偏好、路由与插件入口。
 *
 * <p>装配要点：</p>
 * <ul>
 *   <li>配置源唯一：classpath 根 {@code app-config.txt}；</li>
 *   <li>零日志绑定：{@link ConsoleLogFactory} 直接写 {@code System.out}；</li>
 *   <li>HTTP 形态：{@link UndertowServer} + 自定义 {@link IoDispatcher} + {@link IoHandler}("view")；</li>
 *   <li>插件：只装 {@link CachePlugin}（{@code CaptchaKit.enableClusterStore()} 依赖 {@code CacheKit}）；</li>
 *   <li>九个工具均为静态门面，不需要 Plugin。</li>
 * </ul>
 *
 * <p>生命周期解耦：本类 {@link #onStop()} 只打印日志；IP 数据会话在首次使用时自行注册
 * JVM shutdown hook 释放，避免 T01 反向依赖 T09。</p>
 */
public class DemoAppConfig implements AifeiConfig<In, Out> {

    /**
     * 默认配置文件（位于 classpath 根）。
     */
    public static final String DEFAULT_CONFIG = "app-config.txt";

    /**
     * 配置源；在 {@link #config(Settings)} 内载入，供 {@link #config(Plugins)} 使用。
     */
    Prop p;

    /**
     * 偏好配置：载入配置文件、装配日志工厂、Server / Dispatcher / Handler。
     *
     * @param settings aifei 偏好设置，用于挂载日志工厂、Server、Handler 链
     */
    @Override
    public void config(Settings<In, Out> settings) {
        p = PropKit.use(DEFAULT_CONFIG);

        // aifei 内核默认 NoLogFactory 每次取日志即抛，必须给一个真实实现；此处零日志绑定
        settings.setLogFactory(new ConsoleLogFactory());
        settings.setServer(new UndertowServer(), new IoDispatcher())
                .addHandler(new IoHandler("view"));
    }

    /**
     * 路由配置：只扫描本 demo 的 Service 包。
     *
     * @param routes 路由配置入口
     */
    @Override
    public void config(Routes routes) {
        routes.scan("cn.hg.aifei.tools.demo.service");
    }

    /**
     * 插件配置：装配 aifei-cache（集群验证码存储的运行前提）。
     *
     * @param plugins 插件注册入口
     */
    @Override
    public void config(Plugins plugins) {
        plugins.add(new CachePlugin(p));
    }

    /**
     * 启动完成后打印访问地址与示例工程标识。
     */
    @Override
    public void onStart() {
        String port = System.getProperty("undertow.port", "18200");
        String host = System.getProperty("undertow.host", "127.0.0.1");
        System.out.println("[aifei-tools-demo] 示例工程，不发布；版本 " + version());
        System.out.println("[aifei-tools-demo] 监听 http://" + host + ":" + port + "/（回环地址，零外网）");
        System.out.println("[aifei-tools-demo] 演示页: http://" + host + ":" + port + "/tools/demo/page");
        System.out.println("[aifei-tools-demo] 端点前缀: /tools/demo/*（统一信封 {code,msg,data}，HTTP 恒 200）");
    }

    /**
     * 停止时打印提示；资源收敛由各组件自行负责（IP 会话见 JVM shutdown hook）。
     */
    @Override
    public void onStop() {
        System.out.println("[aifei-tools-demo] 已停止");
    }

    /**
     * 读取本模块版本，供页面与日志展示。
     *
     * @return 版本号；包实现版本缺失时返回 {@code 1.0.0-SNAPSHOT}
     */
    public static String version() {
        Package pkg = DemoAppConfig.class.getPackage();
        String v = pkg == null ? null : pkg.getImplementationVersion();
        return v == null || v.trim().isEmpty() ? "1.0.0-SNAPSHOT" : v.trim();
    }
}
