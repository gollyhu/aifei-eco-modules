/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.id.demo;

import cn.aifei.util.Prop;

/**
 * demo 侧运行态配置镜像：把 {@code id.*} 的展示值缓存为静态字段，供 {@code IdDemoService.state()} / {@code segment()} 读取。
 *
 * <p><b>只是展示用的只读镜像</b>：配置的解析、校验与生效点都在 {@code IdPlugin.start()}，本类不读取模块内部实现；
 * 页面要展示的 strategy / workerSource / workerId / segmentStore / step 均取自 demo 自身配置。</p>
 *
 * <p>由 {@link DemoAppConfig#config(cn.aifei.config.Settings)} 在装配早期调用 {@link #init(Prop)} 写入一次，
 * 其余类只读静态 getter。</p>
 */
public final class DemoRuntimeConfig {

    /**
     * 生效策略（缺省 {@code snowflake}）。
     */
    private static volatile String strategy = "snowflake";

    /**
     * workerId 来源（缺省 {@code config}）。
     */
    private static volatile String workerSource = "config";

    /**
     * 静态配置的 workerId；仅 {@code id.worker.source=config} 时有值。
     */
    private static volatile Integer workerId = null;

    /**
     * 号段存储类型（缺省 {@code cache}）。
     */
    private static volatile String segmentStore = "cache";

    /**
     * 号段长度（缺省 1000），恒 ≥ 1。
     */
    private static volatile int segmentStep = 1000;

    private DemoRuntimeConfig() {
    }

    /**
     * 把 {@code id.*} 的展示值镜像到静态字段；缺省值与模块默认值一致，空值回落缺省值。
     *
     * @param prop 已载入的配置源，可为 {@code null}（此时全部取缺省值）
     */
    public static void init(Prop prop) {
        if (prop == null) {
            strategy = "snowflake";
            workerSource = "config";
            workerId = null;
            segmentStore = "cache";
            segmentStep = 1000;
            return;
        }
        strategy = trim(prop.get("id.strategy", "snowflake"), "snowflake");
        workerSource = trim(prop.get("id.worker.source", "config"), "config");
        workerId = prop.getInt("id.workerId", null);
        segmentStore = trim(prop.get("id.segment.store", "cache"), "cache");

        Integer step = prop.getInt("id.segment.step", Integer.valueOf(1000));
        segmentStep = step == null || step.intValue() < 1 ? 1000 : step.intValue();
    }

    /**
     * 生效策略（demo 自身配置的镜像）。
     *
     * @return {@code snowflake} 或 {@code segment}
     */
    public static String strategy() {
        return strategy;
    }

    /**
     * workerId 来源（demo 自身配置的镜像）。
     *
     * @return {@code config} / {@code cache} / {@code lock}
     */
    public static String workerSource() {
        return workerSource;
    }

    /**
     * 静态配置的 workerId（仅 {@code id.worker.source=config} 时有值）。
     *
     * @return workerId，未配置时为 null
     */
    public static Integer workerId() {
        return workerId;
    }

    /**
     * 号段存储类型（demo 自身配置的镜像）。
     *
     * @return {@code cache} 或 {@code local}
     */
    public static String segmentStore() {
        return segmentStore;
    }

    /**
     * 号段长度（demo 自身配置的镜像）；页面按它自算段边界 {@code index = (id - 1) / step}。
     *
     * @return 号段长度，恒 ≥ 1
     */
    public static int segmentStep() {
        return segmentStep;
    }

    /**
     * 读取配置字符串并去空白；空值回退默认值。
     *
     * @param value        配置原值
     * @param defaultValue 默认值
     * @return 去空白后的值
     */
    private static String trim(String value, String defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? defaultValue : trimmed;
    }
}
