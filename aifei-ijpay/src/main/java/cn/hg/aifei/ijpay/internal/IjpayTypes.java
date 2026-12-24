/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.IjpayClient;
import cn.hg.aifei.ijpay.client.Alipay2Client;
import cn.hg.aifei.ijpay.client.Alipay3Client;
import cn.hg.aifei.ijpay.client.FuiyouClient;
import cn.hg.aifei.ijpay.client.JdpayClient;
import cn.hg.aifei.ijpay.client.PaypalClient;
import cn.hg.aifei.ijpay.client.QqClient;
import cn.hg.aifei.ijpay.client.StripeClient;
import cn.hg.aifei.ijpay.client.UnionpayClient;
import cn.hg.aifei.ijpay.client.XpayClient;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 通道类型白名单与 type → 公共客户端接口绑定的唯一定义点。
 *
 * <p>已登记但未落地适配器的类型（当前为 {@code wxpay}）仍属合法类型，装配为占位实现并明确报错；
 * 它没有绑定的客户端接口。</p>
 */
public final class IjpayTypes {

    /**
     * 通道类型：支付宝 V3。
     */
    public static final String ALIPAY3 = "alipay3";

    /**
     * 通道类型：支付宝 V2。
     */
    public static final String ALIPAY2 = "alipay2";

    /**
     * 通道类型：微信支付（已登记占位）。
     */
    public static final String WXPAY = "wxpay";

    /**
     * 通道类型：QQ 钱包。
     */
    public static final String QQ = "qq";

    /**
     * 通道类型：京东支付。
     */
    public static final String JDPAY = "jdpay";

    /**
     * 通道类型：银联。
     */
    public static final String UNIONPAY = "unionpay";

    /**
     * 通道类型：PayPal。
     */
    public static final String PAYPAL = "paypal";

    /**
     * 通道类型：Stripe。
     */
    public static final String STRIPE = "stripe";

    /**
     * 通道类型：富友。
     */
    public static final String FUIOU = "fuiou";

    /**
     * 通道类型：XPay。
     */
    public static final String XPAY = "xpay";

    /**
     * 全部合法类型值，按固定顺序以竖线串联，用于非法类型的错误消息。
     */
    public static final String LEGAL_VALUES =
            "alipay3|alipay2|wxpay|qq|jdpay|unionpay|paypal|stripe|fuiou|xpay";

    private static final Map<String, Class<? extends IjpayClient>> CLIENT_TYPES;

    static {
        Map<String, Class<? extends IjpayClient>> types = new LinkedHashMap<String, Class<? extends IjpayClient>>();
        types.put(ALIPAY3, Alipay3Client.class);
        types.put(ALIPAY2, Alipay2Client.class);
        types.put(WXPAY, null);
        types.put(QQ, QqClient.class);
        types.put(JDPAY, JdpayClient.class);
        types.put(UNIONPAY, UnionpayClient.class);
        types.put(PAYPAL, PaypalClient.class);
        types.put(STRIPE, StripeClient.class);
        types.put(FUIOU, FuiyouClient.class);
        types.put(XPAY, XpayClient.class);
        CLIENT_TYPES = Collections.unmodifiableMap(types);
    }

    private IjpayTypes() {
    }

    /**
     * @return 合法类型集合（10 项，按固定顺序）
     */
    public static Set<String> supported() {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(CLIENT_TYPES.keySet()));
    }

    /**
     * 归一化通道类型（去首尾空白并转小写）。
     *
     * @param type 配置的类型值，可为 {@code null}
     * @return 归一化后的类型；{@code null} 原样返回
     */
    public static String normalize(String type) {
        return type == null ? null : type.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * @param type 通道类型
     * @return 在白名单内时 {@code true}
     */
    public static boolean isSupported(String type) {
        return type != null && CLIENT_TYPES.containsKey(normalize(type));
    }

    /**
     * 校验并归一化通道类型。
     *
     * @param key  键名（用于异常消息）
     * @param type 配置值
     * @return 归一化后的类型
     * @throws cn.hg.aifei.ijpay.IjpayException 类型不在白名单内
     */
    public static String requireSupported(String key, String type) {
        if (!isSupported(type)) {
            throw IjpayErrors.invalidType(key, type);
        }
        return normalize(type);
    }

    /**
     * 取通道类型绑定的公共客户端接口。
     *
     * @param type 通道类型
     * @return 绑定的客户端接口；{@code wxpay} 或未登记类型为 {@code null}
     */
    public static Class<? extends IjpayClient> clientType(String type) {
        return type == null ? null : CLIENT_TYPES.get(normalize(type));
    }
}
