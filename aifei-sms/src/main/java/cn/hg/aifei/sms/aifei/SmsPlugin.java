/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.aifei;

import cn.aifei.aop.AopKit;
import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import cn.hg.aifei.sms.SmsClient;
import cn.hg.aifei.sms.internal.SmsChannelConfig;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.internal.SmsErrors;
import cn.hg.aifei.sms.internal.sms4j.SmsBlendFactory;
import cn.hg.aifei.sms.internal.sms4j.SmsDeps;
import java.util.List;
import java.util.Map;

/**
 * 短信能力装配入口：构造期只持有 {@code Prop} 引用，解析、校验与装配全部在 {@link #start()}；
 * 依赖缺失与配置非法均启动即失败。
 *
 * <p>装配过程先完成依赖探测、配置校验与客户端构建，全部成功后才一次安装进通道注册表，
 * 故任一步失败都不改动注册表，也不影响此前已装配好的运行状态。装配完成后把默认通道的动态委托代理
 * 注册为可 {@code @Inject} 的单例：代理每次调用现取当前默认通道客户端，故停止后重新装配
 * （配置变更）即时生效；框架未提供注销单例的公开 API，故 {@link #stop()} 清空本模块注册表，
 * 已持有单例经状态校验同样调用失败。</p>
 */
public final class SmsPlugin implements Plugin {

    private static volatile boolean singletonRegistered;

    private final Prop prop;
    private volatile boolean started;

    /**
     * @param prop 配置源
     * @throws cn.hg.aifei.sms.SmsException {@code prop} 为 {@code null}
     */
    public SmsPlugin(Prop prop) {
        if (prop == null) {
            throw SmsErrors.propNull();
        }
        this.prop = prop;
    }

    /**
     * 执行装配：依赖探测 → 通道配置全量解析校验 → 解析默认通道 → 逐通道构建客户端
     * → 注册注入单例 → 一次安装注册表快照。
     *
     * @throws cn.hg.aifei.sms.SmsException 内核依赖缺失、配置非法、默认通道非法
     */
    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        SmsDeps.requireSms4j();
        List<SmsChannelConfig> configs = SmsConfigLoader.load(prop);
        String defaultChannel = SmsConfigLoader.defaultChannel(prop, configs);
        Map<String, SmsClient> clients = SmsBlendFactory.buildClients(configs);
        if (!singletonRegistered) {
            // 框架无注销单例的公开 API 且注册不幂等：生命周期内只注册一次（代理内部不缓存客户端）。
            // 标志为类级静态、方法锁为实例锁，故用类级双检避免多插件实例并发装配时重复注册。
            synchronized (SmsPlugin.class) {
                if (!singletonRegistered) {
                    AopKit.get().addSingletonObject(SmsClient.class, SmsChannelRegistry.proxy());
                    singletonRegistered = true;
                }
            }
        }
        SmsChannelRegistry.install(clients, configs, defaultChannel);
        started = true;
    }

    /**
     * 停止装配：清空通道注册表，重复调用无副作用。
     */
    @Override
    public synchronized void stop() {
        if (!started) {
            return;
        }
        SmsChannelRegistry.clear();
        started = false;
    }
}
