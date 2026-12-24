/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import com.alipay.v3.ApiException;
import com.alipay.v3.model.AlipayTradePrecreateModel;
import com.alipay.v3.model.AlipayTradePrecreateResponseModel;
import com.alipay.v3.model.AlipayTradeQueryModel;
import com.alipay.v3.model.AlipayTradeQueryResponseModel;
import com.alipay.v3.model.AlipayTradeRefundModel;
import com.alipay.v3.model.AlipayTradeRefundResponseModel;
import java.util.Map;

/**
 * 支付宝 V3 通道客户端：透传 {@code AliPayTradeApi} 与 {@code GenericExecuteApi} 的原生交易入口。
 *
 * <p>入参与返回值即开放平台 V3 SDK 原生模型；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；SDK 原生异常原样外抛。</p>
 */
public interface Alipay3Client extends IjpayClient {

    /**
     * 当面付扫码预下单（{@code alipay.trade.precreate}）。
     *
     * @param model 原生下单模型
     * @return 原生响应模型
     * @throws ApiException SDK 原生异常
     */
    AlipayTradePrecreateResponseModel precreate(AlipayTradePrecreateModel model) throws ApiException;

    /**
     * 查单（{@code alipay.trade.query}）。
     *
     * @param model 原生查单模型
     * @return 原生响应模型
     * @throws ApiException SDK 原生异常
     */
    AlipayTradeQueryResponseModel query(AlipayTradeQueryModel model) throws ApiException;

    /**
     * 退款（{@code alipay.trade.refund}）。
     *
     * @param model 原生退款模型
     * @return 原生响应模型
     * @throws ApiException SDK 原生异常
     */
    AlipayTradeRefundResponseModel refund(AlipayTradeRefundModel model) throws ApiException;

    /**
     * 页面类下单（{@code alipay.trade.wap.pay} / {@code alipay.trade.page.pay} 等）。
     *
     * @param apiMethod  开放平台接口方法名
     * @param httpMethod {@code GET} 返回跳转 URL，{@code POST} 返回自提交表单 HTML
     * @param bizParams  业务参数
     * @return 原生载荷字符串
     * @throws ApiException SDK 原生异常
     */
    String pagePay(String apiMethod, String httpMethod, Map<String, Object> bizParams) throws ApiException;
}
