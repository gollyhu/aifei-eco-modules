/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal.channels;

/**
 * 回调应答体的唯一定义点：{@code PayHandler} 按通道名写回成功 / 失败应答文本。
 *
 * <p>微信支付（{@code wxpay}）要求 JSON 应答；其余通道统一使用纯文本 {@code success} / {@code failure}。</p>
 */
public final class ChannelAcks {

    private static final String WXPAY = "wxpay";
    private static final String WXPAY_SUCCESS = "{\"code\":\"SUCCESS\",\"message\":\"成功\"}";
    private static final String WXPAY_FAILURE = "{\"code\":\"FAIL\",\"message\":\"失败\"}";

    private ChannelAcks() {
    }

    /**
     * 取回调应答体。
     *
     * @param channelName 通道名
     * @param success     是否处理成功
     * @return 写回调用方的应答文本
     */
    public static String ack(String channelName, boolean success) {
        if (WXPAY.equals(channelName)) {
            return success ? WXPAY_SUCCESS : WXPAY_FAILURE;
        }
        return success ? "success" : "failure";
    }
}
