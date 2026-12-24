/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.aifei;

import cn.aifei.aop.AopKit;
import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import cn.hg.aifei.pay.PayClient;
import cn.hg.aifei.pay.internal.AliPayV2Clients;
import cn.hg.aifei.pay.internal.AliPayV2Verifier;
import cn.hg.aifei.pay.internal.AliPayV3Clients;
import cn.hg.aifei.pay.internal.AliPayV3Verifier;
import cn.hg.aifei.pay.internal.DefaultPayClient;
import cn.hg.aifei.pay.internal.PayChannelConfigLoader;
import cn.hg.aifei.pay.internal.PayChannelManager;
import cn.hg.aifei.pay.internal.PayConfig;
import cn.hg.aifei.pay.internal.PayDeps;
import cn.hg.aifei.pay.internal.PayTypes;
import cn.hg.aifei.pay.internal.UnimplementedPayClient;
import cn.hg.aifei.pay.internal.UnimplementedPayVerifier;
import cn.hg.aifei.pay.internal.channels.ChannelAdapters;
import cn.hg.aifei.pay.internal.channels.ChannelConfig;
import cn.hg.aifei.pay.internal.channels.ChannelConfigLoader;
import java.util.List;
import java.util.Properties;

/**
 * 多通道装配入口：解析 {@code pay.<name>.*} → 逐通道建客户端与验签器 → 注册默认 {@code @Inject} 单例。
 */
public class PayPlugin implements Plugin {

    private final Prop prop;

    private volatile boolean started;

    /**
     * @param prop 配置源
     */
    public PayPlugin(Prop prop) {
        if (prop == null) {
            throw new IllegalArgumentException("prop 不能为 null");
        }
        this.prop = prop;
    }

    /**
     * 解析通道配置并逐通道装配；任一通道失败即清空已注册状态，不留半装配态。
     */
    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        Properties properties = prop.getProperties();
        List<PayChannelConfigLoader.ChannelSpec> specs = PayChannelConfigLoader.load(properties);
        String defaultName = PayChannelConfigLoader.defaultChannel(properties, specs);
        try {
            for (PayChannelConfigLoader.ChannelSpec spec : specs) {
                if (PayTypes.ALIPAY3.equals(spec.type())) {
                    registerAlipay3(spec, properties);
                } else if (PayTypes.ALIPAY2.equals(spec.type())) {
                    registerAlipay2(spec, properties);
                } else if (PayTypes.WXPAY.equals(spec.type())) {
                    PayChannelManager.register(spec.name(),
                            new UnimplementedPayClient(spec.name(), spec.type()),
                            new UnimplementedPayVerifier());
                } else {
                    registerChannel(spec, properties);
                }
                if (spec.name().equals(defaultName)) {
                    PayChannelManager.registerDefault(spec.name());
                }
            }
            PayChannelManager.setStarted(true);
            AopKit.get().addSingletonObject(PayClient.class, PayChannelManager.use(defaultName));
            this.started = true;
        } catch (RuntimeException | Error e) {
            PayChannelManager.clear();
            throw e;
        }
    }

    /**
     * 清空通道注册表；仅清门面，容器中已注入的实例不会自动置空。
     */
    @Override
    public synchronized void stop() {
        if (!started) {
            return;
        }
        PayChannelManager.clear();
        this.started = false;
    }

    /**
     * 装配支付宝 V3 通道：解析配置 → 探测依赖 → 预建客户端 → 注册客户端与验签器。
     *
     * @param spec       通道摘要
     * @param properties 配置源
     */
    private static void registerAlipay3(PayChannelConfigLoader.ChannelSpec spec, Properties properties) {
        PayConfig config = PayConfig.parse(properties, spec.name(), spec.merchantId());
        PayDeps.requireV3Kernel();
        if (config.certMode()) {
            PayDeps.requireBouncyCastle();
        }
        AliPayV3Clients clients = new AliPayV3Clients(config);
        clients.preload();
        PayChannelManager.register(spec.name(), DefaultPayClient.create(config, clients, spec.name()),
                new AliPayV3Verifier(config));
    }

    /**
     * 装配支付宝 V2 通道：与 V3 同构，换用 V2 内核与验签器。
     *
     * @param spec       通道摘要
     * @param properties 配置源
     */
    private static void registerAlipay2(PayChannelConfigLoader.ChannelSpec spec, Properties properties) {
        PayConfig config = PayConfig.parse(properties, spec.name(), spec.merchantId());
        PayDeps.requireV2Kernel();
        if (config.certMode()) {
            PayDeps.requireBouncyCastle();
        }
        AliPayV2Clients clients = new AliPayV2Clients(config);
        clients.preload();
        PayChannelManager.register(spec.name(), DefaultPayClient.createV2(config, clients, spec.name()),
                new AliPayV2Verifier(config));
    }

    /**
     * 装配七渠道之一：构建通道配置快照，再建客户端与验签器。
     *
     * @param spec       通道摘要
     * @param properties 配置源
     */
    private static void registerChannel(PayChannelConfigLoader.ChannelSpec spec, Properties properties) {
        ChannelConfig config = ChannelConfigLoader.load(properties, spec.name(), spec.type(), spec.merchantId());
        PayChannelManager.register(spec.name(), ChannelAdapters.createClient(config),
                ChannelAdapters.createVerifier(config));
    }
}
