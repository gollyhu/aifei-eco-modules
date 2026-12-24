/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.spi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 验签通过后的统一回调事件。
 *
 * <p>字段缺失一律归一为空串；{@link #amount()} 是渠道原生金额字符串（元或渠道原样值），
 * 模块不做单位换算；{@link #body()} 恒为验签所用原始报文；{@link #params()} 为不可变防御性副本。</p>
 */
public final class IjpayNotify {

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
    private final Type type;
    private final String outTradeNo;
    private final String outRequestNo;
    private final String tradeStatus;
    private final String amount;
    private final String body;
    private final Map<String, String> params;

    /**
     * 构造回调事件。
     *
     * @param channelName  通道名
     * @param type         事件类型
     * @param outTradeNo   商户订单号，可为 {@code null}
     * @param outRequestNo 退款请求号，可为 {@code null}
     * @param tradeStatus  交易状态，可为 {@code null}
     * @param amount       渠道原生金额字符串，可为 {@code null}
     * @param body         原始报文，可为 {@code null}
     * @param params       验签通过的参数表，可为 {@code null}
     */
    public IjpayNotify(String channelName, Type type, String outTradeNo, String outRequestNo,
                       String tradeStatus, String amount, String body, Map<String, String> params) {
        this.channelName = value(channelName);
        this.type = type;
        this.outTradeNo = value(outTradeNo);
        this.outRequestNo = value(outRequestNo);
        this.tradeStatus = value(tradeStatus);
        this.amount = value(amount);
        this.body = value(body);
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
     * @return 渠道原生金额字符串，缺失为空串
     */
    public String amount() {
        return amount;
    }

    /**
     * @return 验签所用原始报文，缺失为空串
     */
    public String body() {
        return body;
    }

    /**
     * @return 验签通过的参数表（不可变副本）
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
