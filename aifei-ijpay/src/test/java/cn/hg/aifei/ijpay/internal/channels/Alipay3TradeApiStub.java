/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import com.alipay.v3.ApiException;
import com.alipay.v3.model.AlipayTradePrecreateModel;
import com.alipay.v3.model.AlipayTradePrecreateResponseModel;
import com.alipay.v3.model.AlipayTradeQueryModel;
import com.alipay.v3.model.AlipayTradeQueryResponseModel;
import com.alipay.v3.model.AlipayTradeRefundModel;
import com.alipay.v3.model.AlipayTradeRefundResponseModel;
import java.util.Map;

/**
 * 支付宝 V3 交易委托的手工桩：返回预设对象或抛出预设异常，并记录最近一次调用入参。
 *
 * <p>用于验证通道对委托的原样透传，不联网、不做任何参数改写。</p>
 */
public final class Alipay3TradeApiStub implements Alipay3Channel.Api {

    /**
     * 预下单返回对象。
     */
    public AlipayTradePrecreateResponseModel precreateResponse;

    /**
     * 查单返回对象。
     */
    public AlipayTradeQueryResponseModel queryResponse;

    /**
     * 退款返回对象。
     */
    public AlipayTradeRefundResponseModel refundResponse;

    /**
     * 页面下单返回载荷。
     */
    public String pageResponse = "";

    /**
     * 预下单预设异常，非空时抛出。
     */
    public ApiException precreateError;

    /**
     * 查单预设异常，非空时抛出。
     */
    public ApiException queryError;

    /**
     * 退款预设异常，非空时抛出。
     */
    public ApiException refundError;

    /**
     * 页面下单预设异常，非空时抛出。
     */
    public ApiException pageError;

    /**
     * 预下单调用次数。
     */
    public int precreateCalls;

    /**
     * 查单调用次数。
     */
    public int queryCalls;

    /**
     * 退款调用次数。
     */
    public int refundCalls;

    /**
     * 页面下单调用次数。
     */
    public int pageCalls;

    /**
     * 最近一次预下单入参。
     */
    public AlipayTradePrecreateModel lastPrecreateModel;

    /**
     * 最近一次查单入参。
     */
    public AlipayTradeQueryModel lastQueryModel;

    /**
     * 最近一次退款入参。
     */
    public AlipayTradeRefundModel lastRefundModel;

    /**
     * 最近一次页面下单接口方法名。
     */
    public String lastApiMethod;

    /**
     * 最近一次页面下单 HTTP 方法。
     */
    public String lastHttpMethod;

    /**
     * 最近一次页面下单业务参数。
     */
    public Map<String, Object> lastBizParams;

    @Override
    public AlipayTradePrecreateResponseModel precreate(AlipayTradePrecreateModel model) throws ApiException {
        precreateCalls++;
        lastPrecreateModel = model;
        if (precreateError != null) {
            throw precreateError;
        }
        return precreateResponse;
    }

    @Override
    public AlipayTradeQueryResponseModel query(AlipayTradeQueryModel model) throws ApiException {
        queryCalls++;
        lastQueryModel = model;
        if (queryError != null) {
            throw queryError;
        }
        return queryResponse;
    }

    @Override
    public AlipayTradeRefundResponseModel refund(AlipayTradeRefundModel model) throws ApiException {
        refundCalls++;
        lastRefundModel = model;
        if (refundError != null) {
            throw refundError;
        }
        return refundResponse;
    }

    @Override
    public String pageExecute(String apiMethod, String httpMethod, Map<String, Object> bizParams)
            throws ApiException {
        pageCalls++;
        lastApiMethod = apiMethod;
        lastHttpMethod = httpMethod;
        lastBizParams = bizParams;
        if (pageError != null) {
            throw pageError;
        }
        return pageResponse;
    }
}
