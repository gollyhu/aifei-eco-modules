/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

/**
 * 回调应答体的唯一定义点：{@code IjpayHandler} 按通道类型写回成功 / 失败应答文本。
 *
 * <p>{@code alipay3} / {@code alipay2} / {@code qq} / {@code jdpay} / {@code unionpay} / {@code fuiou} /
 * {@code xpay} 使用纯文本 {@code success} / {@code failure}；{@code stripe} / {@code paypal} 与占位通道
 * {@code wxpay} 返回空串（由 HTTP 状态码表达结果）。</p>
 */
public final class IjpayAcks {

    /**
     * 成功应答文本。
     */
    private static final String SUCCESS = "success";

    /**
     * 失败应答文本。
     */
    private static final String FAILURE = "failure";

    private IjpayAcks() {
    }

    /**
     * 取回调应答体。
     *
     * @param type    通道类型
     * @param success 是否处理成功
     * @return 写回调用方的应答文本，可为空串
     */
    public static String ack(String type, boolean success) {
        if (IjpayTypes.STRIPE.equals(type) || IjpayTypes.PAYPAL.equals(type) || IjpayTypes.WXPAY.equals(type)) {
            return "";
        }
        return success ? SUCCESS : FAILURE;
    }
}
