/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.IjpayClient;
import java.util.Map;

/**
 * 已登记但适配器未落地的通道（当前为 {@code wxpay}）的占位实现：可装配，取用与验签动作均抛可读异常。
 *
 * <p>不存在返回伪造成功的空实现；交易与验签动作统一抛
 * {@code IjpayException("支付通道适配器未落地：<name>（type=<type>）")}。</p>
 */
public final class UnsupportedChannel implements IjpayClient, IjpayVerifier {

    private final String channelName;

    private final String type;

    /**
     * @param channelName 通道名
     * @param type        通道类型
     */
    public UnsupportedChannel(String channelName, String type) {
        this.channelName = channelName;
        this.type = type;
    }

    /**
     * @return 通道名
     */
    @Override
    public String channelName() {
        return channelName;
    }

    /**
     * 未落地通道不接受任何回调。
     *
     * @param body    原始报文
     * @param headers 报文头
     * @return 不返回（恒抛异常）
     * @throws cn.hg.aifei.ijpay.IjpayException 适配器未落地
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        throw IjpayErrors.channelUnsupported(channelName, type);
    }

    /**
     * 未落地通道没有参数表。
     *
     * @param body    原始报文
     * @param headers 报文头
     * @return 不返回（恒抛异常）
     * @throws cn.hg.aifei.ijpay.IjpayException 适配器未落地
     */
    @Override
    public Map<String, String> params(String body, Map<String, String> headers) {
        throw IjpayErrors.channelUnsupported(channelName, type);
    }
}
