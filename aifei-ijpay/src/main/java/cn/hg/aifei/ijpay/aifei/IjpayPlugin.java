/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.aifei;

import cn.aifei.aop.AopKit;
import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import cn.hg.aifei.ijpay.IjpayClient;
import cn.hg.aifei.ijpay.internal.AlipayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfigLoader;
import cn.hg.aifei.ijpay.internal.IjpayChannelManager;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayTypes;
import cn.hg.aifei.ijpay.internal.UnsupportedChannel;
import cn.hg.aifei.ijpay.internal.channels.Alipay2Channel;
import cn.hg.aifei.ijpay.internal.channels.Alipay3Channel;
import cn.hg.aifei.ijpay.internal.channels.FuiyouChannel;
import cn.hg.aifei.ijpay.internal.channels.JdpayChannel;
import cn.hg.aifei.ijpay.internal.channels.PaypalChannel;
import cn.hg.aifei.ijpay.internal.channels.QqChannel;
import cn.hg.aifei.ijpay.internal.channels.StripeChannel;
import cn.hg.aifei.ijpay.internal.channels.UnionpayChannel;
import cn.hg.aifei.ijpay.internal.channels.XpayChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 多通道装配入口：解析全局键与全部通道配置 → 探测依赖 → 逐通道构造实现并注册 →
 * 指定默认通道 → 标记装配完成 → 向容器注册默认通道的 {@link IjpayClient} 单例。
 *
 * <p>{@code start()} / {@code stop()} 幂等；任一通道装配失败即注销已注册的 PayPal 配置并清空注册表后重抛，
 * 不留半装配态。</p>
 */
public class IjpayPlugin implements Plugin {

    private final Prop prop;

    private final List<PaypalChannel> paypalChannels = new ArrayList<PaypalChannel>();

    private volatile boolean started;

    /**
     * @param prop 配置源
     */
    public IjpayPlugin(Prop prop) {
        if (prop == null) {
            throw new IllegalArgumentException("prop 不能为 null");
        }
        this.prop = prop;
    }

    /**
     * 解析配置并装配全部通道；重复调用无副作用，失败不留半装配态。
     */
    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        List<PaypalChannel> registeredPaypals = new ArrayList<PaypalChannel>();
        try {
            Properties properties = prop.getProperties();
            IjpayConfig global = IjpayConfig.parse(properties);
            List<IjpayChannelConfigLoader.ChannelSpec> specs = IjpayChannelConfigLoader.load(properties);
            String defaultName = IjpayChannelConfigLoader.defaultChannel(properties, specs);
            for (IjpayChannelConfigLoader.ChannelSpec spec : specs) {
                try {
                    registerChannel(spec, properties, global, registeredPaypals);
                } catch (LinkageError e) {
                    throw IjpayDeps.linkageFailure(spec.type(), e);
                }
                if (spec.name().equals(defaultName)) {
                    IjpayChannelManager.registerDefault(spec.name());
                }
            }
            IjpayChannelManager.configure(global.notifyUrl(), global.returnUrl());
            IjpayChannelManager.setStarted(true);
            AopKit.get().addSingletonObject(IjpayClient.class, IjpayChannelManager.defaultClient());
            paypalChannels.clear();
            paypalChannels.addAll(registeredPaypals);
            this.started = true;
        } catch (RuntimeException | Error e) {
            rollback(registeredPaypals);
            throw e;
        }
    }

    /**
     * 先注销已注册的 PayPal 配置，再清空模块注册表；重复调用无副作用。
     */
    @Override
    public synchronized void stop() {
        if (!started) {
            return;
        }
        for (PaypalChannel channel : paypalChannels) {
            channel.unregister();
        }
        paypalChannels.clear();
        IjpayChannelManager.clear();
        this.started = false;
    }

    /**
     * 装配单个通道并登记到注册表。
     *
     * @param spec             通道摘要
     * @param properties       配置源
     * @param global           全局配置
     * @param registeredPaypals 已构造的 PayPal 通道（用于失败回滚）
     */
    private static void registerChannel(IjpayChannelConfigLoader.ChannelSpec spec, Properties properties,
                                        IjpayConfig global, List<PaypalChannel> registeredPaypals) {
        String type = spec.type();
        if (IjpayTypes.ALIPAY3.equals(type)) {
            registerAlipay3(spec, properties, global);
            return;
        }
        if (IjpayTypes.ALIPAY2.equals(type)) {
            registerAlipay2(spec, properties, global);
            return;
        }
        if (IjpayTypes.WXPAY.equals(type)) {
            UnsupportedChannel channel = new UnsupportedChannel(spec.name(), type);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
            return;
        }
        IjpayChannelConfig config = IjpayChannelConfigLoader.loadChannel(properties, spec.name(), type,
                spec.merchantId());
        if (IjpayTypes.STRIPE.equals(type)) {
            IjpayDeps.requireStripe();
            IjpayDeps.requireJson();
            StripeChannel channel = new StripeChannel(spec.name(), config);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else if (IjpayTypes.PAYPAL.equals(type)) {
            IjpayDeps.requirePaypal();
            IjpayDeps.requireJson();
            PaypalChannel channel = new PaypalChannel(spec.name(), config);
            registeredPaypals.add(channel);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else if (IjpayTypes.QQ.equals(type)) {
            IjpayDeps.requireQq();
            QqChannel channel = new QqChannel(spec.name(), config);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else if (IjpayTypes.JDPAY.equals(type)) {
            IjpayDeps.requireJdpay();
            JdpayChannel channel = new JdpayChannel(spec.name(), config);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else if (IjpayTypes.UNIONPAY.equals(type)) {
            IjpayDeps.requireUnionpay();
            UnionpayChannel channel = new UnionpayChannel(spec.name(), config);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else if (IjpayTypes.FUIOU.equals(type)) {
            IjpayDeps.requireFuiyou();
            FuiyouChannel channel = new FuiyouChannel(spec.name(), config);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else if (IjpayTypes.XPAY.equals(type)) {
            IjpayDeps.requireXpay();
            XpayChannel channel = new XpayChannel(spec.name(), config);
            IjpayChannelManager.register(spec.name(), type, channel, channel);
        } else {
            throw IjpayErrors.channelUnsupported(spec.name(), type);
        }
    }

    /**
     * 装配支付宝 V3 通道：解析配置 → 探测依赖 → 预建客户端 → 注册。
     *
     * @param spec       通道摘要
     * @param properties 配置源
     * @param global     全局配置
     */
    private static void registerAlipay3(IjpayChannelConfigLoader.ChannelSpec spec, Properties properties,
                                        IjpayConfig global) {
        AlipayChannelConfig config = AlipayChannelConfig.parse(properties, global, spec.name(), spec.type(),
                spec.merchantId());
        IjpayDeps.requireAlipay3();
        if (config.certMode() || config.hasCertVerifyKey()) {
            IjpayDeps.requireBouncyCastle();
        }
        Alipay3Channel channel = new Alipay3Channel(spec.name(), config);
        IjpayChannelManager.register(spec.name(), spec.type(), channel, channel);
    }

    /**
     * 装配支付宝 V2 通道：解析配置 → 探测依赖 → 预建客户端 → 注册。
     *
     * @param spec       通道摘要
     * @param properties 配置源
     * @param global     全局配置
     */
    private static void registerAlipay2(IjpayChannelConfigLoader.ChannelSpec spec, Properties properties,
                                        IjpayConfig global) {
        AlipayChannelConfig config = AlipayChannelConfig.parse(properties, global, spec.name(), spec.type(),
                spec.merchantId());
        IjpayDeps.requireAlipay2();
        if (config.certMode() || config.hasCertVerifyKey()) {
            IjpayDeps.requireBouncyCastle();
        }
        Alipay2Channel channel = new Alipay2Channel(spec.name(), config);
        IjpayChannelManager.register(spec.name(), spec.type(), channel, channel);
    }

    /**
     * 回滚已注册的 PayPal 配置并清空注册表。
     *
     * @param registeredPaypals 已构造的 PayPal 通道
     */
    private static void rollback(List<PaypalChannel> registeredPaypals) {
        for (PaypalChannel channel : registeredPaypals) {
            channel.unregister();
        }
        IjpayChannelManager.clear();
    }
}
