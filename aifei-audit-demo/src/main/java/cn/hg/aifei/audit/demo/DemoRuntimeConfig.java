/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.demo;

import cn.aifei.util.Prop;

/**
 * demo 侧运行态配置镜像：缓存装配期载入的配置源，供 {@code AuditDemoService} 读取配置展示项。
 *
 * <p>只是展示用的只读镜像：本类只承载 demo 自身配置源（如 sa-token 的 token 头名），
 * 不参与审计装配（审计模块零配置键）。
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
     * @return 装配期持有的配置源；装配未完成时为 {@code null}
     */
    public static Prop prop() {
        return prop;
    }
}
