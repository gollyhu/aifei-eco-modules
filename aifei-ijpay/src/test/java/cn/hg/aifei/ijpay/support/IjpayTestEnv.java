/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.support;

import cn.aifei.aop.AopFactory;
import cn.aifei.aop.AopKit;
import cn.aifei.util.Prop;
import cn.hg.aifei.ijpay.aifei.IjpayPlugin;
import cn.hg.aifei.ijpay.internal.IjpayChannelManager;
import java.util.Properties;

/**
 * 测试装配助手：构造 {@link Prop}、替换容器工厂、清空模块注册表并启停插件。
 */
public final class IjpayTestEnv {

    /**
     * 禁止创建工具类实例。
     */
    private IjpayTestEnv() {
    }

    /**
     * 把配置源包装为 Aifei 配置对象。
     *
     * @param properties 配置源
     * @return 配置对象
     */
    public static Prop prop(Properties properties) {
        Prop prop = new Prop();
        prop.getProperties().putAll(properties);
        return prop;
    }

    /**
     * 换入全新的容器工厂，避免同一进程内重复注册单例冲突。
     *
     * @return 换入前的工厂，供 {@link #restoreAopFactory(AopFactory)} 还原
     */
    public static AopFactory replaceAopFactory() {
        AopFactory previous = AopKit.get().getAopFactory();
        AopKit.get().setAopFactory(new AopFactory());
        return previous;
    }

    /**
     * 还原容器工厂。
     *
     * @param previous 换入前的工厂
     */
    public static void restoreAopFactory(AopFactory previous) {
        AopKit.get().setAopFactory(previous);
    }

    /**
     * 清空模块注册表与装配状态。
     */
    public static void clear() {
        IjpayChannelManager.clear();
    }

    /**
     * 按配置源构造并启动插件。
     *
     * @param properties 配置源
     * @return 已启动的插件
     */
    public static IjpayPlugin start(Properties properties) {
        IjpayPlugin plugin = new IjpayPlugin(prop(properties));
        plugin.start();
        return plugin;
    }

    /**
     * 安静地停止插件（忽略空引用与停止期异常，用于清理阶段）。
     *
     * @param plugin 插件，可为 {@code null}
     */
    public static void stopQuietly(IjpayPlugin plugin) {
        if (plugin == null) {
            return;
        }
        try {
            plugin.stop();
        } catch (RuntimeException e) {
            // 清理阶段不覆盖用例本身的断言结果
        }
    }
}
