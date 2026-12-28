/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.aifei;

import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import cn.hg.aifei.i18n.MessageSource;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.SourceResolver;
import java.util.ArrayList;
import java.util.List;

/**
 * 装配插件：解析 {@code i18n.*} 配置、按稳定名解析来源并安装引擎，管理生命周期。
 *
 * <p>构造期只持 {@link Prop} 引用与来源列表，不解析、不校验；{@link #start()} 统一完成配置解析、
 * 来源解析与引擎安装，失败即清引擎，不留半装配。</p>
 *
 * <p>用法：{@code plugins.add(new I18nPlugin(prop).addSource(new MySource()))}。</p>
 */
public class I18nPlugin implements Plugin {

    private final Prop prop;
    private final List<MessageSource> sources = new ArrayList<MessageSource>();
    private volatile boolean started;

    /**
     * @param prop 配置源
     * @throws IllegalArgumentException {@code prop} 为 {@code null}
     */
    public I18nPlugin(Prop prop) {
        if (prop == null) {
            throw new IllegalArgumentException("prop can not be null");
        }
        this.prop = prop;
    }

    /**
     * 显式注册自定义来源，按调用顺序累积；重名在 {@link #start()} 统一判定（含与保留名冲突）。
     *
     * @param source 来源实例
     * @return 本插件（链式）
     * @throws IllegalArgumentException {@code source} 为 {@code null}
     * @throws IllegalStateException    已启动
     */
    public synchronized I18nPlugin addSource(MessageSource source) {
        if (source == null) {
            throw new IllegalArgumentException("source can not be null");
        }
        if (started) {
            throw new IllegalStateException("i18n 已启动，不能再注册来源");
        }
        this.sources.add(source);
        return this;
    }

    /**
     * 启动：解析配置 → 按稳定名解析来源 → 安装引擎；已启动时重复调用无副作用。
     *
     * @throws IllegalStateException 配置非法 / 来源稳定名重复 / 来源未注册；失败后引擎保持未装配
     */
    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        try {
            I18nConfig config = I18nConfig.parse(prop.getProperties());
            I18nEngine.install(new I18nEngine(config, SourceResolver.resolve(config, sources)));
            this.started = true;
        } catch (RuntimeException | Error e) {
            I18nEngine.clear();
            throw e;
        }
    }

    /** 停止：清空当前引擎；未启动时无副作用，可重复调用。 */
    @Override
    public synchronized void stop() {
        if (!started) {
            return;
        }
        I18nEngine.clear();
        this.started = false;
    }
}
