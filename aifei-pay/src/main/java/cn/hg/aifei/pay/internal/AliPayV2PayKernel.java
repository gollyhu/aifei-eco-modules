/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import com.alipay.api.AlipayClient;
import com.alipay.api.domain.AlipayTradePagePayModel;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.domain.AlipayTradeWapPayModel;
import com.ijpay.alipay.AliPayApi;
import java.util.Map;

/**
 * 支付宝 V2 内核边界：IJPay-AliPay + alipay-sdk-java 4.x 的唯一调用点。
 */
final class AliPayV2PayKernel implements PayKernel {

    private final AliPayV2Clients clients;

    /**
     * @param clients V2 客户端缓存
     */
    AliPayV2PayKernel(AliPayV2Clients clients) {
        if (clients == null) {
            throw new IllegalArgumentException("clients 不能为 null");
        }
        this.clients = clients;
    }

    /**
     * 当面付扫码预下单。
     */
    @Override
    public Object precreate(PayAppConfig app, Map<String, Object> bizParams) throws Exception {
        PayDeps.requireV2Kernel();
        AlipayTradePrecreateModel model = new AlipayTradePrecreateModel();
        model.setOutTradeNo(text(bizParams, AliPayV3PayKernel.PARAM_OUT_TRADE_NO));
        model.setTotalAmount(text(bizParams, AliPayV3PayKernel.PARAM_TOTAL_AMOUNT));
        model.setSubject(text(bizParams, AliPayV3PayKernel.PARAM_SUBJECT));
        model.setProductCode(text(bizParams, AliPayV3PayKernel.PARAM_PRODUCT_CODE));
        AlipayClient client = clients.client(app.appId());
        return AliPayApi.tradePrecreatePayToResponse(client, Boolean.TRUE, model,
                text(bizParams, AliPayV3PayKernel.PARAM_NOTIFY_URL));
    }

    /**
     * 页面类下单：H5 走 {@code wapPayStr}，PC 走 {@code tradePage}。
     */
    @Override
    public String pagePay(PayAppConfig app, String method, String httpMethod, Map<String, Object> bizParams)
            throws Exception {
        PayDeps.requireV2Kernel();
        Map<String, Object> content = content(bizParams);
        AlipayClient client = clients.client(app.appId());
        String returnUrl = text(bizParams, AliPayV3PayKernel.PARAM_RETURN_URL);
        String notifyUrl = text(bizParams, AliPayV3PayKernel.PARAM_NOTIFY_URL);
        if ("alipay.trade.wap.pay".equals(method)) {
            AlipayTradeWapPayModel model = new AlipayTradeWapPayModel();
            fillPage(model, content);
            return AliPayApi.wapPayStr(client, model, returnUrl, notifyUrl);
        }
        AlipayTradePagePayModel model = new AlipayTradePagePayModel();
        fillPage(model, content);
        return AliPayApi.tradePage(client, model, returnUrl, notifyUrl);
    }

    /**
     * 查单。
     */
    @Override
    public Object query(PayAppConfig app, Map<String, Object> bizParams) throws Exception {
        PayDeps.requireV2Kernel();
        AlipayTradeQueryModel model = new AlipayTradeQueryModel();
        model.setOutTradeNo(text(bizParams, AliPayV3PayKernel.PARAM_OUT_TRADE_NO));
        return AliPayApi.tradeQueryToResponse(clients.client(app.appId()), Boolean.TRUE, model);
    }

    /**
     * 退款。
     */
    @Override
    public Object refund(PayAppConfig app, Map<String, Object> bizParams) throws Exception {
        PayDeps.requireV2Kernel();
        AlipayTradeRefundModel model = new AlipayTradeRefundModel();
        model.setOutTradeNo(text(bizParams, AliPayV3PayKernel.PARAM_OUT_TRADE_NO));
        model.setOutRequestNo(text(bizParams, AliPayV3PayKernel.PARAM_OUT_REQUEST_NO));
        model.setRefundAmount(text(bizParams, AliPayV3PayKernel.PARAM_REFUND_AMOUNT));
        model.setRefundReason(text(bizParams, AliPayV3PayKernel.PARAM_REFUND_REASON));
        return AliPayApi.tradeRefundToResponse(clients.client(app.appId()), Boolean.TRUE, model);
    }

    /**
     * 填充 H5 下单模型（含退出地址）。
     *
     * @param model   下单模型
     * @param content {@code biz_content} 参数
     */
    private static void fillPage(AlipayTradeWapPayModel model, Map<String, Object> content) {
        model.setOutTradeNo(text(content, AliPayV3PayKernel.PARAM_OUT_TRADE_NO));
        model.setTotalAmount(text(content, AliPayV3PayKernel.PARAM_TOTAL_AMOUNT));
        model.setSubject(text(content, AliPayV3PayKernel.PARAM_SUBJECT));
        model.setProductCode(text(content, AliPayV3PayKernel.PARAM_PRODUCT_CODE));
        model.setQuitUrl(text(content, AliPayV3PayKernel.PARAM_QUIT_URL));
    }

    /**
     * 填充 PC 下单模型。
     *
     * @param model   下单模型
     * @param content {@code biz_content} 参数
     */
    private static void fillPage(AlipayTradePagePayModel model, Map<String, Object> content) {
        model.setOutTradeNo(text(content, AliPayV3PayKernel.PARAM_OUT_TRADE_NO));
        model.setTotalAmount(text(content, AliPayV3PayKernel.PARAM_TOTAL_AMOUNT));
        model.setSubject(text(content, AliPayV3PayKernel.PARAM_SUBJECT));
        model.setProductCode(text(content, AliPayV3PayKernel.PARAM_PRODUCT_CODE));
    }

    /**
     * 取 {@code biz_content} 子报文。
     *
     * @param bizParams 报文参数
     * @return 子报文
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> content(Map<String, Object> bizParams) {
        Object value = bizParams.get(AliPayV3PayKernel.PARAM_BIZ_CONTENT);
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("biz_content 缺失");
        }
        return (Map<String, Object>) value;
    }

    /**
     * 取报文参数为字符串（缺失为空串）。
     *
     * @param params 报文参数
     * @param key    键名
     * @return 参数文本
     */
    private static String text(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? "" : String.valueOf(value);
    }
}
