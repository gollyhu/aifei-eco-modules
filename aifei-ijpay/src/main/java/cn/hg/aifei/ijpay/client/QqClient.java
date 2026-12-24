/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import java.util.Map;

/**
 * QQ 钱包通道客户端：透传 {@code QqPayApi} 的静态显式参数入口。
 *
 * <p>请求参数由调用方按 IJPay 原生要求组装；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；IJPay 原生异常原样外抛。</p>
 */
public interface QqClient extends IjpayClient {

    /**
     * 统一下单。
     *
     * @param params 原生请求参数
     * @return 渠道原生响应文本
     */
    String unifiedOrder(Map<String, String> params);

    /**
     * 订单查询。
     *
     * @param params 原生请求参数
     * @return 渠道原生响应文本
     */
    String orderQuery(Map<String, String> params);

    /**
     * 申请退款。
     *
     * @param params       原生请求参数
     * @param certPath     退款证书路径
     * @param certPassword 退款证书密码
     * @return 渠道原生响应文本
     */
    String orderRefund(Map<String, String> params, String certPath, String certPassword);
}
