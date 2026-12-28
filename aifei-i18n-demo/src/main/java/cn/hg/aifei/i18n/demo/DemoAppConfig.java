/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.demo;

import cn.aifei.config.AifeiConfig;
import cn.aifei.config.Plugins;
import cn.aifei.config.Routes;
import cn.aifei.config.Settings;
import cn.aifei.server.undertow.UndertowServer;
import cn.aifei.util.PropKit;
import cn.hg.aifei.i18n.aifei.I18nPlugin;
import cn.aifei.eco.arch.In;
import cn.aifei.eco.arch.IoDispatcher;
import cn.aifei.eco.arch.IoHandler;
import cn.aifei.eco.arch.Out;
import cn.hg.aifei.i18n.demo.console.ConsoleLogFactory;
import cn.hg.aifei.i18n.demo.db.I18nDbSeed;
import cn.hg.aifei.i18n.web.I18nHandler;

/**
 * 装配中心：aifei-i18n 指令与语言包下发的演示入口。
 *
 * <p>{@code config(Plugins)} 注册 {@link I18nPlugin}（解析 i18n.* 并装门面，否则 I18nKit 未装配）；
 * Handler 链首 {@link I18nHandler} 读 query 的 {@code lang} 或请求头绑定请求语言，
 * 末 {@link IoHandler} 构造引擎并注册 {@code #i18n} 指令。</p>
 */
public class DemoAppConfig implements AifeiConfig<In, Out> {

    @Override
    public void config(Settings<In, Out> settings) {
        // 先载入配置：I18nPlugin 与 IoHandler 均经 PropKit 读取
        PropKit.use("app-config.txt");
        // aifei 内核默认 NoLogFactory 每次取日志即抛，给一个真实实现；零日志绑定
        settings.setLogFactory(new ConsoleLogFactory());
        // Db 来源在 I18nPlugin.start() 即被实例化，DbKit 必须在此之前就绪
        I18nDbSeed.init();
        settings.setServer(new UndertowServer(), new IoDispatcher());
        // query 的 lang 优先、缺省回落请求头；规范化 / 白名单 / 默认值由库统一处理
        settings.addHandler(new I18nHandler<In, Out>(in -> {
            String lang = in.getStr("lang");
            return lang != null ? lang : in.getHeader("Accept-Language");
        }));
        settings.addHandler(new IoHandler("view"));
    }

    @Override
    public void config(Routes routes) {
        routes.scan("cn.hg.aifei.i18n.demo.service");
    }

    @Override
    public void config(Plugins plugins) {
        // 唯一库插件：解析 i18n.defaultLocale / i18n.sources，按 db,properties 顺序装载来源与门面实例
        plugins.add(new I18nPlugin(PropKit.getProp()));
    }

    @Override
    public void onStart() {
        System.out.println("[aifei-i18n-demo] 启动完成（真实 Enjoy 渲染，端口 18170）");
        System.out.println("[aifei-i18n-demo] 验证地址: http://localhost:18170/i18n/demo/page");
        System.out.println("[aifei-i18n-demo] 端点: /page /bundle /rtl /money /header /editable /save");
    }

    @Override
    public void onStop() {
        System.out.println("[aifei-i18n-demo] 已停止");
    }
}
