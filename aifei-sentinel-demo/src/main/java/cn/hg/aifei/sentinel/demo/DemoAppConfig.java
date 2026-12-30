/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.demo;

import cn.aifei.config.AifeiConfig;
import cn.aifei.config.Plugins;
import cn.aifei.config.Routes;
import cn.aifei.config.Settings;
import cn.aifei.eco.arch.In;
import cn.aifei.eco.arch.IoDispatcher;
import cn.aifei.eco.arch.IoHandler;
import cn.aifei.eco.arch.Out;
import cn.aifei.eco.arch.OutCode;
import cn.aifei.log.log4j.Log4jLogFactory;
import cn.aifei.server.undertow.UndertowServer;
import cn.aifei.util.Prop;
import cn.aifei.util.PropKit;
import cn.hg.aifei.sentinel.aifei.SentinelInterceptor;
import cn.hg.aifei.sentinel.aifei.SentinelPlugin;

/** 装配中心：自写 HIO + Sentinel 插件与拦截器（两种运行模式由配置文件决定） */
public class DemoAppConfig implements AifeiConfig<In, Out> {

    /** 切换配置文件的系统属性名 */
    public static final String CONFIG_KEY = "demo.config";
    /** 默认配置文件（classpath 根），本地模式 */
    public static final String DEFAULT_CONFIG = "app-config.txt";
    /** 模式判断配置键：是否配置 Dashboard 地址 */
    public static final String DASHBOARD_SERVER_KEY = "sentinel.dashboard.server";
    /** 规则文件配置键 */
    public static final String RULES_FILE_KEY = "sentinel.rules.file";
    /** 规则文件缺省名 */
    public static final String DEFAULT_RULES_FILE = "sentinel-rules.json";

    Prop p;

    /** 载入配置源并搭建 HIO：配置源同时供 Sentinel 插件与运行态端点读取。 */
    @Override
    public void config(Settings<In, Out> settings) {
        // 用 -Ddemo.config=app-config-dashboard.txt 切换为 Dashboard 模式
        p = PropKit.use(System.getProperty(CONFIG_KEY, DEFAULT_CONFIG));
        DemoRuntimeConfig.init(p);
        settings.setLogFactory(new Log4jLogFactory());
        settings.setServer(new UndertowServer(), new IoDispatcher());
        settings.addHandler(new IoHandler(p.getBoolean("printAction", false), "view"));
    }

    /** 注册 Sentinel 插件完成规则装配；启动期失败（如缺 app.name）直接抛出，不带病启动。 */
    @Override
    public void config(Plugins plugins) {
        plugins.add(new SentinelPlugin(p));
        String mode = DemoRuntimeConfig.isDashboardMode() ? "Dashboard" : "本地(local)";
        System.out.println("[aifei-sentinel-demo] Sentinel 模式: " + mode
                + "，规则文件: " + p.get(RULES_FILE_KEY, DEFAULT_RULES_FILE));
    }

    /** 扫描演示包挂上 Sentinel 拦截器：放最前，被限流的请求不再进入后续拦截器。 */
    @Override
    public void config(Routes routes) {
        routes.scan("cn.hg.aifei.sentinel.demo", new SentinelInterceptor(reason -> Out.fail(OutCode.RATE_LIMIT)));
    }
}
