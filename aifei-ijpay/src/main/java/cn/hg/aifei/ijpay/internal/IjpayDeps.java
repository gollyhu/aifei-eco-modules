/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.IjpayException;

/**
 * 可选依赖探测：全模块唯一的 {@code Class.forName} 调用点。
 *
 * <p>渠道内核依赖全部声明为 {@code optional}，缺失时必须在装配期或调用入口转成可读的
 * {@link IjpayException}，不得让 {@code NoClassDefFoundError} / {@code ClassNotFoundException} 冒到调用方。</p>
 */
public final class IjpayDeps {

    private static final String IJPAY_GROUP = "com.github.javen205";
    private static final String IJPAY_VERSION = "3.0.0";

    private static final String ALIPAY_V3_ARTIFACT = "alipay-sdk-java-v3";
    private static final String ALIPAY_V3_VERSION = "3.1.89.ALL";
    private static final String ALIPAY_V2_ARTIFACT = "alipay-sdk-java";
    private static final String ALIPAY_V2_VERSION = "4.40.1067.ALL";

    private static final String BC_GROUP = "org.bouncycastle";
    private static final String BC_ARTIFACT = "bcprov-jdk18on";
    private static final String BC_VERSION = "1.86";

    private static final String STRIPE_GROUP = "com.stripe";
    private static final String STRIPE_ARTIFACT = "stripe-java";
    private static final String STRIPE_VERSION = "34.1.0";

    private static final String FASTJSON_GROUP = "com.alibaba";
    private static final String FASTJSON_ARTIFACT = "fastjson";
    private static final String FASTJSON_VERSION = "2.0.66";

    private IjpayDeps() {
    }

    /**
     * 探测支付宝 V3 内核依赖。
     */
    public static void requireAlipay3() {
        require("com.ijpay.alipay.v3.AliPayTradeApi", IJPAY_GROUP, "IJPay-AliPay-V3", IJPAY_VERSION);
        require("com.alipay.v3.ApiClient", "com.alipay.sdk", ALIPAY_V3_ARTIFACT, ALIPAY_V3_VERSION);
        require("com.alipay.v3.util.GenericExecuteApi", "com.alipay.sdk", ALIPAY_V3_ARTIFACT, ALIPAY_V3_VERSION);
        require("com.alipay.v3.util.AlipaySignature", "com.alipay.sdk", ALIPAY_V3_ARTIFACT, ALIPAY_V3_VERSION);
    }

    /**
     * 探测支付宝 V2 内核依赖。
     */
    public static void requireAlipay2() {
        require("com.ijpay.alipay.AliPayApi", IJPAY_GROUP, "IJPay-AliPay", IJPAY_VERSION);
        require("com.alipay.api.AlipayClient", "com.alipay.sdk", ALIPAY_V2_ARTIFACT, ALIPAY_V2_VERSION);
        require("com.alipay.api.internal.util.AlipaySignature", "com.alipay.sdk", ALIPAY_V2_ARTIFACT,
                ALIPAY_V2_VERSION);
    }

    /**
     * 探测证书模式所需的 BouncyCastle。
     */
    public static void requireBouncyCastle() {
        require("org.bouncycastle.jce.provider.BouncyCastleProvider", BC_GROUP, BC_ARTIFACT, BC_VERSION);
    }

    /**
     * 探测 Stripe 内核依赖。
     */
    public static void requireStripe() {
        require("com.ijpay.stripe.StripeApi", IJPAY_GROUP, "IJPay-Stripe", IJPAY_VERSION);
        require("com.stripe.StripeClient", STRIPE_GROUP, STRIPE_ARTIFACT, STRIPE_VERSION);
    }

    /**
     * 探测 PayPal 内核依赖。
     */
    public static void requirePaypal() {
        require("com.ijpay.paypal.PayPalApi", IJPAY_GROUP, "IJPay-PayPal", IJPAY_VERSION);
        require("com.ijpay.paypal.PayPalApiConfig", IJPAY_GROUP, "IJPay-PayPal", IJPAY_VERSION);
        require("com.ijpay.paypal.PayPalApiConfigKit", IJPAY_GROUP, "IJPay-PayPal", IJPAY_VERSION);
    }

    /**
     * 探测 QQ 钱包内核依赖。
     */
    public static void requireQq() {
        require("com.ijpay.qqpay.QqPayApi", IJPAY_GROUP, "IJPay-QQ", IJPAY_VERSION);
        require("com.ijpay.core.kit.WxPayKit", IJPAY_GROUP, "IJPay-QQ", IJPAY_VERSION);
    }

    /**
     * 探测京东支付内核依赖。
     */
    public static void requireJdpay() {
        require("com.ijpay.jdpay.JdPayApi", IJPAY_GROUP, "IJPay-JDPay", IJPAY_VERSION);
        require("com.ijpay.jdpay.util.VerifySignatureUtl", IJPAY_GROUP, "IJPay-JDPay", IJPAY_VERSION);
    }

    /**
     * 探测银联内核依赖。
     */
    public static void requireUnionpay() {
        require("com.ijpay.unionpay.UnionPayApi", IJPAY_GROUP, "IJPay-UnionPay", IJPAY_VERSION);
    }

    /**
     * 探测富友内核依赖。
     */
    public static void requireFuiyou() {
        require("com.ijpay.fuiyou.FuiYouPayApi", IJPAY_GROUP, "IJPay-FuiYou", IJPAY_VERSION);
        require("com.ijpay.fuiyou.FuiYouPayCore", IJPAY_GROUP, "IJPay-FuiYou", IJPAY_VERSION);
    }

    /**
     * 探测 XPay 内核依赖。
     */
    public static void requireXpay() {
        require("com.ijpay.xpay.PayApi", IJPAY_GROUP, "IJPay-XPay", IJPAY_VERSION);
    }

    /**
     * 探测 JSON 解析依赖（仅 Stripe / PayPal 回调解析使用）。
     */
    public static void requireJson() {
        require("com.alibaba.fastjson.JSON", FASTJSON_GROUP, FASTJSON_ARTIFACT, FASTJSON_VERSION);
    }

    /**
     * 把装配期通道类加载的 {@code LinkageError} 转成带坐标提示的缺失依赖异常。
     *
     * @param type  通道类型
     * @param error 类加载错误
     * @return 统一异常
     */
    public static IjpayException linkageFailure(String type, LinkageError error) {
        String normalized = IjpayTypes.normalize(type);
        if (IjpayTypes.ALIPAY3.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-AliPay-V3", IJPAY_VERSION, error);
        }
        if (IjpayTypes.ALIPAY2.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-AliPay", IJPAY_VERSION, error);
        }
        if (IjpayTypes.STRIPE.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-Stripe", IJPAY_VERSION, error);
        }
        if (IjpayTypes.PAYPAL.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-PayPal", IJPAY_VERSION, error);
        }
        if (IjpayTypes.QQ.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-QQ", IJPAY_VERSION, error);
        }
        if (IjpayTypes.JDPAY.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-JDPay", IJPAY_VERSION, error);
        }
        if (IjpayTypes.UNIONPAY.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-UnionPay", IJPAY_VERSION, error);
        }
        if (IjpayTypes.FUIOU.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-FuiYou", IJPAY_VERSION, error);
        }
        if (IjpayTypes.XPAY.equals(normalized)) {
            return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-XPay", IJPAY_VERSION, error);
        }
        return IjpayErrors.missingDependency(IJPAY_GROUP, "IJPay-Core", IJPAY_VERSION, error);
    }

    /**
     * 只加载不初始化目标类，避免触发其静态初始化副作用。
     *
     * @param className  目标类全限定名
     * @param groupId    缺失时的坐标提示
     * @param artifactId 缺失时的坐标提示
     * @param version    缺失时的坐标提示
     */
    private static void require(String className, String groupId, String artifactId, String version) {
        try {
            Class.forName(className, false, classLoader());
        } catch (ClassNotFoundException e) {
            throw IjpayErrors.missingDependency(groupId, artifactId, version, e);
        } catch (NoClassDefFoundError e) {
            throw IjpayErrors.missingDependency(groupId, artifactId, version, e);
        }
    }

    /**
     * 取探测用的类加载器：优先线程上下文（便于使用方隔离依赖），退回本类加载器。
     *
     * @return 类加载器
     */
    private static ClassLoader classLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader == null ? IjpayDeps.class.getClassLoader() : loader;
    }
}
