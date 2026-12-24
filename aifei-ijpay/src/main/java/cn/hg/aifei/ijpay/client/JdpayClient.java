/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;

/**
 * 京东支付通道客户端：透传 {@code JdPayApi} 的静态 XML 入口。
 *
 * <p>请求 XML 由调用方按 IJPay 原生模型生成；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；IJPay 原生异常原样外抛。</p>
 */
public interface JdpayClient extends IjpayClient {

    /**
     * 统一下单。
     *
     * @param reqXml 原生请求 XML
     * @return 渠道原生响应文本
     */
    String uniOrder(String reqXml);

    /**
     * 订单查询。
     *
     * @param reqXml 原生请求 XML
     * @return 渠道原生响应文本
     */
    String queryOrder(String reqXml);

    /**
     * 退款申请。
     *
     * @param reqXml 原生请求 XML
     * @return 渠道原生响应文本
     */
    String refund(String reqXml);
}
