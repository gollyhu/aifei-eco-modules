/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

/**
 * 支付宝官方网关常量（沙箱 / 生产）的唯一定义点。
 *
 * <p>仅作为支付宝通道 {@code pay.<name>.gateway-url} 缺省值与 host 校验的依据，
 * 不代表其它通道的网关。</p>
 */
public final class IjpayGateways {

    /**
     * 支付宝官方网关（沙箱）。
     */
    public static final String SANDBOX = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";

    /**
     * 支付宝官方网关（生产）。
     */
    public static final String PRODUCTION = "https://openapi.alipay.com/gateway.do";

    private IjpayGateways() {
    }

    /**
     * 取环境对应的官方网关。
     *
     * @param env 环境标签 {@code sandbox} / {@code production}
     * @return 官方网关地址
     */
    public static String of(String env) {
        return IjpayConfig.ENV_SANDBOX.equals(env) ? SANDBOX : PRODUCTION;
    }
}
