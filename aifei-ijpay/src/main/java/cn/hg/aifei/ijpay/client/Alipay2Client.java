/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import com.alipay.api.AlipayApiException;
import com.alipay.api.domain.AlipayTradePagePayModel;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.domain.AlipayTradeWapPayModel;
import com.alipay.api.response.AlipayTradePrecreateResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.alipay.api.response.AlipayTradeRefundResponse;

/**
 * 支付宝 V2 通道客户端：透传 {@code AliPayApi} 带显式 {@code AlipayClient} 的原生交易入口。
 *
 * <p>入参与返回值即开放平台 V2 SDK 原生模型；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；SDK 原生异常原样外抛。</p>
 */
public interface Alipay2Client extends IjpayClient {

    /**
     * 当面付扫码预下单。
     *
     * @param model     原生下单模型
     * @param notifyUrl 异步回调地址
     * @return 原生响应模型
     * @throws AlipayApiException SDK 原生异常
     */
    AlipayTradePrecreateResponse precreate(AlipayTradePrecreateModel model, String notifyUrl) throws AlipayApiException;

    /**
     * 查单。
     *
     * @param model 原生查单模型
     * @return 原生响应模型
     * @throws AlipayApiException SDK 原生异常
     */
    AlipayTradeQueryResponse query(AlipayTradeQueryModel model) throws AlipayApiException;

    /**
     * 退款。
     *
     * @param model 原生退款模型
     * @return 原生响应模型
     * @throws AlipayApiException SDK 原生异常
     */
    AlipayTradeRefundResponse refund(AlipayTradeRefundModel model) throws AlipayApiException;

    /**
     * 手机网站下单。
     *
     * @param model     原生下单模型
     * @param returnUrl 同步跳转地址
     * @param notifyUrl 异步回调地址
     * @return 原生载荷字符串
     * @throws AlipayApiException SDK 原生异常
     */
    String wapPay(AlipayTradeWapPayModel model, String returnUrl, String notifyUrl) throws AlipayApiException;

    /**
     * 电脑网站下单。
     *
     * @param model     原生下单模型
     * @param returnUrl 同步跳转地址
     * @param notifyUrl 异步回调地址
     * @return 原生载荷字符串
     * @throws AlipayApiException SDK 原生异常
     */
    String pagePay(AlipayTradePagePayModel model, String returnUrl, String notifyUrl) throws AlipayApiException;
}
