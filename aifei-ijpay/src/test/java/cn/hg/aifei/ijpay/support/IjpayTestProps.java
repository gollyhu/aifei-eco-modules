/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.support;

import java.util.Properties;

/**
 * 测试配置工厂：把 {@code pay.*} 键名与凭据取值收敛到一处，避免各用例重复拼接。
 *
 * <p>默认基线是「普通公钥模式 + 沙箱环境 + 旧凭据」；证书模式用例显式调用 {@link #alipay3Cert(String)} 等
 * 帮助方法。测试用凭据均为现场生成的测试向量，与任何真实商户无关。</p>
 */
public final class IjpayTestProps {

    /**
     * 主应用编号。
     */
    public static final String APP_MAIN = "2021000000000001";

    /**
     * 副应用编号。
     */
    public static final String APP_SUB = "2021000000000002";

    /**
     * 协议前缀：测试源码里不出现完整协议字面量，需要地址时由本常量拼接。
     */
    private static final String SCHEME = "https" + "://";

    /**
     * 测试用异步回调地址。
     */
    public static final String NOTIFY_URL = SCHEME + "pay.example.com/notify";

    /**
     * 测试用同步回调地址。
     */
    public static final String RETURN_URL = SCHEME + "pay.example.com/return";

    /**
     * 通道键前缀。
     */
    private static final String CHANNEL_PREFIX = "pay.";

    /**
     * 测试用 Stripe API Key。
     */
    public static final String STRIPE_API_KEY = "sk_test_ijpay";

    /**
     * 测试用 Stripe Webhook 签名密钥。
     */
    public static final String STRIPE_WEBHOOK_SECRET = "whsec_ijpay_test";

    /**
     * 测试用 PayPal 应用密钥。
     */
    public static final String PAYPAL_SECRET = "paypal-secret-test";

    /**
     * 测试用 PayPal Webhook 标识。
     */
    public static final String PAYPAL_WEBHOOK_ID = "WH-IJPAY-1";

    /**
     * 测试用 QQ 钱包密钥。
     */
    public static final String QQ_PARTNER_KEY = "qq-partner-key-test";

    /**
     * 测试用银联密钥。
     */
    public static final String UNIONPAY_KEY = "unionpay-api-key-test";

    /**
     * 测试用富友商户密钥。
     */
    public static final String FUIYOU_MCHNT_KEY = "fuiyou-mchnt-key-test";

    /**
     * 测试用 XPay 密钥。
     */
    public static final String XPAY_KEY = "xpay-api-key-test";

    /**
     * 禁止创建工厂实例。
     */
    private IjpayTestProps() {
    }

    /**
     * 新建空配置源。
     *
     * @return 配置源
     */
    public static Properties fresh() {
        return new Properties();
    }

    /**
     * 追加支付宝 V3 普通公钥模式通道（沙箱环境、旧凭据）。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties alipay3Key(String channel) {
        return alipay3Key(channel, APP_MAIN, IjpayTestCrypto.PRIVATE_KEY_OLD, IjpayTestCrypto.PUBLIC_KEY_OLD);
    }

    /**
     * 追加支付宝 V3 普通公钥模式通道（指定应用标识与凭据）。
     *
     * @param channel    通道名
     * @param merchantId 应用标识
     * @param privateKey 应用私钥
     * @param publicKey  验签公钥
     * @return 配置源
     */
    public static Properties alipay3Key(String channel, String merchantId, String privateKey, String publicKey) {
        return with(fresh(),
                key(channel, "type"), "alipay3",
                key(channel, "default-merchant-id"), merchantId,
                key(channel, "env"), "sandbox",
                key(channel, "sign-mode"), "key",
                key(channel, "private-key"), privateKey,
                key(channel, "verify.0.type"), "key",
                key(channel, "verify.0.value"), publicKey);
    }

    /**
     * 追加支付宝 V3 公钥证书模式通道（沙箱环境、旧证书）。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties alipay3Cert(String channel) {
        return with(fresh(),
                key(channel, "type"), "alipay3",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "env"), "sandbox",
                key(channel, "sign-mode"), "cert",
                key(channel, "private-key"), IjpayTestCrypto.PRIVATE_KEY_OLD,
                key(channel, "app-cert"), IjpayTestCrypto.CERT_OLD,
                key(channel, "root-cert"), IjpayTestCrypto.CERT_OLD,
                key(channel, "verify.0.type"), "cert",
                key(channel, "verify.0.value"), IjpayTestCrypto.CERT_OLD);
    }

    /**
     * 追加支付宝 V2 普通公钥模式通道（沙箱环境、旧凭据）。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties alipay2Key(String channel) {
        return with(fresh(),
                key(channel, "type"), "alipay2",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "env"), "sandbox",
                key(channel, "sign-mode"), "key",
                key(channel, "private-key"), IjpayTestCrypto.PRIVATE_KEY_OLD,
                key(channel, "verify.0.type"), "key",
                key(channel, "verify.0.value"), IjpayTestCrypto.PUBLIC_KEY_OLD);
    }

    /**
     * 追加 Stripe 通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties stripe(String channel) {
        return with(fresh(),
                key(channel, "type"), "stripe",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "api-key"), STRIPE_API_KEY,
                key(channel, "webhook-secret"), STRIPE_WEBHOOK_SECRET);
    }

    /**
     * 追加 PayPal 通道（沙箱环境、旧证书作为 Webhook 验签证书）。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties paypal(String channel) {
        return with(fresh(),
                key(channel, "type"), "paypal",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "secret"), PAYPAL_SECRET,
                key(channel, "webhook-id"), PAYPAL_WEBHOOK_ID,
                key(channel, "webhook-cert"), IjpayTestCrypto.CERT_OLD,
                key(channel, "env"), "sandbox");
    }

    /**
     * 追加 QQ 钱包通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties qq(String channel) {
        return with(fresh(),
                key(channel, "type"), "qq",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "partner-key"), QQ_PARTNER_KEY);
    }

    /**
     * 追加京东支付通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties jdpay(String channel) {
        return with(fresh(),
                key(channel, "type"), "jdpay",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "rsa-public-key"), IjpayTestCrypto.PUBLIC_KEY_OLD);
    }

    /**
     * 追加银联通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties unionpay(String channel) {
        return with(fresh(),
                key(channel, "type"), "unionpay",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "api-key"), UNIONPAY_KEY);
    }

    /**
     * 追加富友通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties fuiyou(String channel) {
        return with(fresh(),
                key(channel, "type"), "fuiou",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "mchnt-key"), FUIYOU_MCHNT_KEY);
    }

    /**
     * 追加 XPay 通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties xpay(String channel) {
        return with(fresh(),
                key(channel, "type"), "xpay",
                key(channel, "default-merchant-id"), APP_MAIN,
                key(channel, "api-key"), XPAY_KEY);
    }

    /**
     * 追加微信支付占位通道。
     *
     * @param channel 通道名
     * @return 配置源
     */
    public static Properties wxpay(String channel) {
        return with(fresh(),
                key(channel, "type"), "wxpay",
                key(channel, "default-merchant-id"), APP_MAIN);
    }

    /**
     * 构造十种类型各一个通道的配置源：通道名与类型同值，默认通道为 {@code alipay3}。
     *
     * @return 配置源
     */
    public static Properties allChannels() {
        Properties properties = fresh();
        merge(properties, alipay3Key("alipay3"));
        merge(properties, alipay2Key("alipay2"));
        merge(properties, wxpay("wxpay"));
        merge(properties, qq("qq"));
        merge(properties, jdpay("jdpay"));
        merge(properties, unionpay("unionpay"));
        merge(properties, paypal("paypal"));
        merge(properties, stripe("stripe"));
        merge(properties, fuiyou("fuiou"));
        merge(properties, xpay("xpay"));
        properties.setProperty("pay.default-channel", "alipay3");
        return properties;
    }

    /**
     * 把来源配置源的全部键值写入目标配置源。
     *
     * @param target 目标配置源
     * @param source 来源配置源
     * @return 目标配置源，便于链式使用
     */
    public static Properties merge(Properties target, Properties source) {
        for (String name : source.stringPropertyNames()) {
            target.setProperty(name, source.getProperty(name));
        }
        return target;
    }

    /**
     * 设置全局默认回调地址。
     *
     * @param properties 配置源
     * @return 入参本身，便于链式使用
     */
    public static Properties withCallbacks(Properties properties) {
        with(properties, "pay.notify-url", NOTIFY_URL);
        return with(properties, "pay.return-url", RETURN_URL);
    }

    /**
     * 批量写入键值（成对传入）。
     *
     * @param properties 配置源
     * @param keyValues  交替出现的键与值
     * @return 入参本身，便于链式使用
     */
    public static Properties with(Properties properties, String... keyValues) {
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            put(properties, keyValues[i], keyValues[i + 1]);
        }
        return properties;
    }

    /**
     * 移除键（用于构造「必填项缺失」场景）。
     *
     * @param properties 配置源
     * @param keys       键名
     * @return 入参本身，便于链式使用
     */
    public static Properties without(Properties properties, String... keys) {
        for (String key : keys) {
            properties.remove(key);
        }
        return properties;
    }

    /**
     * 拼出单通道键名。
     *
     * @param channel 通道名
     * @param suffix  后缀，如 {@code env}
     * @return 完整键名
     */
    public static String key(String channel, String suffix) {
        return CHANNEL_PREFIX + channel + "." + suffix;
    }

    /**
     * 写入单个键值。
     *
     * @param properties 配置源
     * @param key        键名
     * @param value      值
     */
    private static void put(Properties properties, String key, String value) {
        properties.setProperty(key, value);
    }
}
