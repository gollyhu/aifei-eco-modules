/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import com.ijpay.core.IJPayHttpResponse;

/**
 * PayPal 通道客户端：透传 {@code PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)} 原生入口。
 *
 * <p>入参为渠道原生 JSON 字符串或标识，模块不做字段映射与校验；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；IJPay 原生响应与原生异常原样透传。</p>
 */
public interface PaypalClient extends IjpayClient {

    /**
     * 创建订单。
     *
     * @param data 渠道原生下单 JSON
     * @return IJPay 原生 HTTP 响应
     */
    IJPayHttpResponse createOrder(String data);

    /**
     * 查询订单。
     *
     * @param orderId 渠道订单标识
     * @return IJPay 原生 HTTP 响应
     */
    IJPayHttpResponse queryOrder(String orderId);

    /**
     * 退款。
     *
     * @param captureId 渠道收款标识
     * @param data      渠道原生退款 JSON
     * @return IJPay 原生 HTTP 响应
     */
    IJPayHttpResponse refund(String captureId, String data);
}
