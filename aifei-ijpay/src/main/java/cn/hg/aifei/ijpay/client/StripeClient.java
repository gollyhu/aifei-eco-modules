/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;

/**
 * Stripe 通道客户端：透传显式 {@code StripeClient} 的支付意图与退款服务入口。
 *
 * <p>入参与返回值即 stripe-java 原生对象；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；SDK 原生异常原样外抛。</p>
 */
public interface StripeClient extends IjpayClient {

    /**
     * 创建支付意图。
     *
     * @param params 原生创建参数
     * @return 原生支付意图对象
     * @throws StripeException SDK 原生异常
     */
    PaymentIntent create(PaymentIntentCreateParams params) throws StripeException;

    /**
     * 查询支付意图。
     *
     * @param paymentIntentId 支付意图标识
     * @return 原生支付意图对象
     * @throws StripeException SDK 原生异常
     */
    PaymentIntent query(String paymentIntentId) throws StripeException;

    /**
     * 创建退款。
     *
     * @param params 原生退款参数
     * @return 原生退款对象
     * @throws StripeException SDK 原生异常
     */
    Refund refund(RefundCreateParams params) throws StripeException;
}
