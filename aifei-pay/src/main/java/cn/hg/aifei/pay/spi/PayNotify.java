/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.spi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 验签通过后的统一回调事件。
 *
 * <p>{@link #refundFee()} 与 {@link #appId()} 不是独立字段，分别从 {@link #params()} 的
 * {@code refund_fee} / {@code app_id} 派生（不存在时为空串）；其余访问器返回验签解析时固化的字段。</p>
 */
public final class PayNotify {

    /**
     * 回调事件类型。
     */
    public enum Type {

        /**
         * 交易类通知。
         */
        TRADE,

        /**
         * 退款类通知。
         */
        REFUND
    }

    private final String channelName;
    private final String merchantId;
    private final Type type;
    private final String outTradeNo;
    private final String tradeNo;
    private final String outRequestNo;
    private final String tradeStatus;
    private final String totalAmount;
    private final String rawBody;
    private final Map<String, String> params;

    /**
     * @param channelName  通道名
     * @param merchantId   商户 / 应用标识
     * @param type         事件类型
     * @param outTradeNo   商户订单号（交易幂等键）
     * @param tradeNo      渠道交易号
     * @param outRequestNo 退款请求号（退款幂等键）
     * @param tradeStatus  交易状态
     * @param totalAmount  订单总金额（元字符串）
     * @param rawBody      原始报文体
     * @param params       验签通过的报文参数
     */
    public PayNotify(String channelName, String merchantId, Type type, String outTradeNo, String tradeNo,
                     String outRequestNo, String tradeStatus, String totalAmount, String rawBody,
                     Map<String, String> params) {
        this.channelName = channelName;
        this.merchantId = merchantId;
        this.type = type;
        this.outTradeNo = value(outTradeNo);
        this.tradeNo = value(tradeNo);
        this.outRequestNo = value(outRequestNo);
        this.tradeStatus = value(tradeStatus);
        this.totalAmount = value(totalAmount);
        this.rawBody = value(rawBody);
        Map<String, String> source = params == null ? Collections.<String, String>emptyMap() : params;
        this.params = Collections.unmodifiableMap(new LinkedHashMap<String, String>(source));
    }

    /**
     * @return 通道名
     */
    public String channelName() {
        return channelName;
    }

    /**
     * @return 商户 / 应用标识，可为 {@code null}
     */
    public String merchantId() {
        return merchantId;
    }

    /**
     * @return 事件类型
     */
    public Type type() {
        return type;
    }

    /**
     * @return 商户订单号，缺失为空串
     */
    public String outTradeNo() {
        return outTradeNo;
    }

    /**
     * @return 渠道交易号，缺失为空串
     */
    public String tradeNo() {
        return tradeNo;
    }

    /**
     * @return 退款请求号，缺失为空串
     */
    public String outRequestNo() {
        return outRequestNo;
    }

    /**
     * @return 交易状态，缺失为空串
     */
    public String tradeStatus() {
        return tradeStatus;
    }

    /**
     * @return 订单总金额（元字符串），缺失为空串
     */
    public String totalAmount() {
        return totalAmount;
    }

    /**
     * 从 {@link #params()} 的 {@code refund_fee} 派生。
     *
     * @return 退款金额（元）；报文未携带时为空串
     */
    public String refundFee() {
        return value(params.get("refund_fee"));
    }

    /**
     * 从 {@link #params()} 的 {@code app_id} 派生。
     *
     * @return 应用编号；报文未携带时为空串
     */
    public String appId() {
        return value(params.get("app_id"));
    }

    /**
     * @return 原始报文体，缺失为空串
     */
    public String rawBody() {
        return rawBody;
    }

    /**
     * @return 验签通过的报文参数（不可变）
     */
    public Map<String, String> params() {
        return params;
    }

    /**
     * 空值归一为空串。
     *
     * @param text 文本
     * @return 非空文本原值，{@code null} 转空串
     */
    private static String value(String text) {
        return text == null ? "" : text;
    }
}
