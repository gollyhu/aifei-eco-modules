/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

/**
 * 交易文本参数的必填与长度校验唯一定义点：支付宝交易客户端与七渠道交易客户端共用同一长度上限与消息措辞。
 */
public final class PayTexts {

    /**
     * 商户订单号与退款请求号的长度上限。
     */
    public static final int MAX_TRADE_NO_LENGTH = 64;

    /**
     * 订单标题的长度上限。
     */
    public static final int MAX_SUBJECT_LENGTH = 256;

    private PayTexts() {
    }

    /**
     * 校验必填文本与长度上限。
     *
     * @param value 文本
     * @param name 参数名
     * @param max 长度上限
     * @throws IllegalArgumentException 文本为空白，或去空白后长度超过上限
     */
    public static void require(String value, String name, int max) {
        if (PayConfig.isBlank(value)) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new IllegalArgumentException(name + " 长度不能超过 " + max + "，实际为 " + trimmed.length());
        }
    }
}
