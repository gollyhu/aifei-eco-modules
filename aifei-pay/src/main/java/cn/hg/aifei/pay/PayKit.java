/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay;

import cn.hg.aifei.pay.internal.PayChannelManager;
import java.util.Set;

/**
 * 支付门面：按通道名取用已装配的客户端。
 *
 * <p>{@link #GATEWAY_SANDBOX} / {@link #GATEWAY_PRODUCTION} 是支付宝官方网关地址（沙箱 / 生产），
 * 仅作为 {@code pay.apps.<appId>.gateway-url} 的合法取值来源，不代表其它通道的网关。</p>
 */
public final class PayKit {

    /**
     * 支付宝网关（沙箱）。
     */
    public static final String GATEWAY_SANDBOX = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";

    /**
     * 支付宝网关（生产）。
     */
    public static final String GATEWAY_PRODUCTION = "https://openapi.alipay.com/gateway.do";

    private PayKit() {
    }

    /**
     * @return 默认通道客户端
     */
    public static PayClient defaultClient() {
        return PayChannelManager.defaultClient();
    }

    /**
     * @param channelName 通道名
     * @return 命名通道客户端
     */
    public static PayClient use(String channelName) {
        return PayChannelManager.use(channelName);
    }

    /**
     * @return 已装配的通道名集合
     */
    public static Set<String> channels() {
        return PayChannelManager.channels();
    }
}
