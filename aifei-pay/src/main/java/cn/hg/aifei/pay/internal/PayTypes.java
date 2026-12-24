/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import cn.hg.aifei.pay.PayException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * IJPay 渠道类型白名单：合法值与必填键的唯一定义点。
 *
 * <p>已登记但未落地适配器的类型（当前为 {@code wxpay}）仍属合法类型，装配为占位实现并明确报错。</p>
 */
public final class PayTypes {

    public static final String ALIPAY2 = "alipay2";
    public static final String ALIPAY3 = "alipay3";
    public static final String WXPAY = "wxpay";
    public static final String QQ = "qq";
    public static final String JDPAY = "jdpay";
    public static final String UNIONPAY = "unionpay";
    public static final String PAYPAL = "paypal";
    public static final String STRIPE = "stripe";
    public static final String FUIOU = "fuiou";
    public static final String XPAY = "xpay";

    private static final Map<String, Set<String>> REQUIRED_KEYS;

    static {
        Map<String, Set<String>> required = new LinkedHashMap<String, Set<String>>();
        Set<String> alipayKeys = Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(
                "default-merchant-id", "env", "private-key")));
        required.put(ALIPAY2, alipayKeys);
        required.put(ALIPAY3, alipayKeys);
        required.put(WXPAY, Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(
                "default-merchant-id"))));
        required.put(QQ, keys("default-merchant-id", "app-id", "partner-key"));
        required.put(JDPAY, keys("default-merchant-id", "version", "rsa-private-key", "rsa-public-key", "des-key"));
        required.put(UNIONPAY, keys("default-merchant-id", "gateway-url", "api-key"));
        required.put(PAYPAL, keys("default-merchant-id", "client-id", "secret"));
        required.put(STRIPE, keys("default-merchant-id", "api-key"));
        required.put(FUIOU, keys("default-merchant-id", "mchnt-key"));
        required.put(XPAY, keys("default-merchant-id", "app-id", "api-key", "server-url"));
        REQUIRED_KEYS = Collections.unmodifiableMap(required);
    }

    private PayTypes() {
    }

    private static Set<String> keys(String... values) {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(values)));
    }

    /**
     * @return 合法类型集合（白名单）
     */
    public static Set<String> supported() {
        return REQUIRED_KEYS.keySet();
    }

    /**
     * @param type 通道类型
     * @return 在白名单内时 {@code true}
     */
    public static boolean isSupported(String type) {
        return type != null && REQUIRED_KEYS.containsKey(type.trim().toLowerCase());
    }

    /**
     * @param type 通道类型
     * @return 该类型的必填键集合（不含 {@code type} 与 {@code default-merchant-id}）
     */
    public static Set<String> requiredKeys(String type) {
        Set<String> keys = type == null ? null : REQUIRED_KEYS.get(type.trim().toLowerCase());
        return keys == null ? Collections.<String>emptySet() : keys;
    }

    /**
     * 校验并归一化通道类型。
     *
     * @param key  键名（用于异常消息）
     * @param type 配置值
     * @return 归一化后的类型
     */
    public static String requireSupported(String key, String type) {
        if (!isSupported(type)) {
            throw new PayException("支付配置非法：" + key + "=" + type + "，合法类型为 " + supported());
        }
        return type.trim().toLowerCase();
    }
}
