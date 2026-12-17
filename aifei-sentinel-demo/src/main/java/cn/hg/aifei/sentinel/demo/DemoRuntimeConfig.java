/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.demo;

import cn.aifei.util.Prop;

/**
 * demo 侧运行态配置镜像：缓存装配期载入的配置源，供 {@code SentinelDemoService.state()} 读取模式与规则文件。
 *
 * <p>只是展示用的只读镜像：配置的解析与校验由 {@code SentinelKit.loadRules(Prop)} 负责，本类不参与规则加载。
 * 由 {@link DemoAppConfig#config(cn.aifei.config.Settings)} 在装配早期调用 {@link #init(Prop)} 写入一次，
 * 其余类只读静态 getter。</p>
 */
public final class DemoRuntimeConfig {

    /**
     * 装配期持有的配置源；装配完成前为 {@code null}。
     */
    private static volatile Prop prop;

    private DemoRuntimeConfig() {
    }

    /**
     * 注入装配期配置源，重复调用即覆盖。
     *
     * @param prop 配置源
     */
    public static void init(Prop prop) {
        DemoRuntimeConfig.prop = prop;
    }

    /**
     * 页面端点读取装配期配置源。
     *
     * @return 装配期持有的配置源；装配未完成时为 {@code null}
     */
    public static Prop prop() {
        return prop;
    }

    /**
     * 模式判断唯一定义点：是否配置了 Dashboard 地址（空白视为未配置，按本地模式处理）。
     *
     * @return 配置了非空 Dashboard 地址返回 {@code true}；配置源为 {@code null} 时返回 {@code false}
     */
    public static boolean isDashboardMode() {
        Prop current = prop;
        if (current == null) {
            return false;
        }
        String server = current.get(DemoAppConfig.DASHBOARD_SERVER_KEY);
        return server != null && !server.trim().isEmpty();
    }
}
