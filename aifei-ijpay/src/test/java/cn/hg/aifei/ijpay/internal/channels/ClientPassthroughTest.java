/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.ijpay.IjpayException;
import cn.hg.aifei.ijpay.internal.AlipayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfigLoader;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.domain.AlipayTradePagePayModel;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.domain.AlipayTradeWapPayModel;
import com.alipay.api.response.AlipayTradePrecreateResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.alipay.api.response.AlipayTradeRefundResponse;
import com.alipay.v3.ApiException;
import com.alipay.v3.model.AlipayTradeQueryResponseModel;
import com.alipay.v3.model.AlipayTradeRefundResponseModel;
import com.ijpay.core.IJPayHttpResponse;
import com.ijpay.fuiyou.enums.FuiYouApiEnum;
import com.ijpay.fuiyou.enums.FuiYouApiType;
import com.ijpay.paypal.PayPalApiConfig;
import com.ijpay.paypal.PayPalApiConfigKit;
import com.ijpay.xpay.PayUrl;
import com.ijpay.xpay.enums.WxPayUrlEnum;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import org.junit.After;
import org.junit.Test;

/**
 * 透传契约：通道把原生入参原样交给委托，把委托返回值（同一对象）与原生异常原样外抛；
 * 入参为 null 时在调用委托前抛模块统一异常；PayPal 通道把通道配置与原生参数传给委托。
 */
public class ClientPassthroughTest {

    private static final String CHANNEL = "main";

    /**
     * 每个用例后清理 PayPal 进程级注册表。
     */
    @After
    public void clearPaypalRegistry() {
        PayPalApiConfigKit.removeAllApiConfig();
    }

    // ---------------------------------------------------------------- 支付宝 V3

    /**
     * 支付宝 V3：原生模型与原生响应对象原样透传，页面下单参数原样透传，原生异常原样外抛，null 入参前置校验。
     *
     * @throws Exception 原生异常（用例中不应发生）
     */
    @Test
    public void shouldPassThroughAlipay3Channel() throws Exception {
        Alipay3TradeApiStub stub = new Alipay3TradeApiStub();
        Alipay3Channel channel = new Alipay3Channel(CHANNEL, alipayConfig("alipay3"), stub);
        assertEquals(CHANNEL, channel.channelName());

        com.alipay.v3.model.AlipayTradePrecreateModel precreateModel =
                new com.alipay.v3.model.AlipayTradePrecreateModel();
        stub.precreateResponse = new com.alipay.v3.model.AlipayTradePrecreateResponseModel();
        assertSame("预下单响应应原样直出", stub.precreateResponse, channel.precreate(precreateModel));
        assertSame("预下单入参应原样传给委托", precreateModel, stub.lastPrecreateModel);

        com.alipay.v3.model.AlipayTradeQueryModel queryModel = new com.alipay.v3.model.AlipayTradeQueryModel();
        stub.queryResponse = new AlipayTradeQueryResponseModel();
        assertSame(stub.queryResponse, channel.query(queryModel));
        assertSame(queryModel, stub.lastQueryModel);

        com.alipay.v3.model.AlipayTradeRefundModel refundModel =
                new com.alipay.v3.model.AlipayTradeRefundModel();
        stub.refundResponse = new AlipayTradeRefundResponseModel();
        assertSame(stub.refundResponse, channel.refund(refundModel));
        assertSame(refundModel, stub.lastRefundModel);

        Map<String, Object> bizParams = new LinkedHashMap<String, Object>();
        bizParams.put("out_trade_no", "T1");
        stub.pageResponse = "form-html";
        assertEquals("form-html", channel.pagePay("alipay.trade.page.pay", "POST", bizParams));
        assertEquals("alipay.trade.page.pay", stub.lastApiMethod);
        assertEquals("POST", stub.lastHttpMethod);
        assertSame(bizParams, stub.lastBizParams);

        ApiException boom = new ApiException("native-v3");
        stub.precreateError = boom;
        try {
            channel.precreate(precreateModel);
            throw new AssertionError("应抛出原生异常");
        } catch (ApiException e) {
            assertSame("原生异常应原样外抛", boom, e);
        } finally {
            stub.precreateError = null;
        }
        ApiException pageBoom = new ApiException("native-page");
        stub.pageError = pageBoom;
        try {
            channel.pagePay("m", "GET", bizParams);
            throw new AssertionError("应抛出原生异常");
        } catch (ApiException e) {
            assertSame(pageBoom, e);
        } finally {
            stub.pageError = null;
        }

        int calls = stub.precreateCalls + stub.queryCalls + stub.refundCalls + stub.pageCalls;
        assertEquals("支付入参不能为 null：model",
                assertThrows(IjpayException.class, () -> channel.precreate(null)).getMessage());
        assertEquals("支付入参不能为 null：model",
                assertThrows(IjpayException.class, () -> channel.query(null)).getMessage());
        assertEquals("支付入参不能为 null：model",
                assertThrows(IjpayException.class, () -> channel.refund(null)).getMessage());
        assertEquals("支付入参不能为 null：apiMethod",
                assertThrows(IjpayException.class, () -> channel.pagePay(null, "POST", bizParams)).getMessage());
        assertEquals("支付入参不能为 null：httpMethod",
                assertThrows(IjpayException.class, () -> channel.pagePay("m", null, bizParams)).getMessage());
        assertEquals("支付入参不能为 null：bizParams",
                assertThrows(IjpayException.class, () -> channel.pagePay("m", "POST", null)).getMessage());
        assertEquals("null 入参不得触达委托", calls,
                stub.precreateCalls + stub.queryCalls + stub.refundCalls + stub.pageCalls);
    }

    // ---------------------------------------------------------------- 支付宝 V2

    /**
     * 支付宝 V2：显式客户端与原生模型原样交给委托，字符串载荷与原生响应直出，原生异常原样外抛，null 入参前置校验。
     *
     * @throws Exception 原生异常（用例中不应发生）
     */
    @Test
    public void shouldPassThroughAlipay2Channel() throws Exception {
        Alipay2ApiStub stub = new Alipay2ApiStub();
        Alipay2Channel channel = new Alipay2Channel(CHANNEL, alipayConfig("alipay2"), null, stub);
        assertEquals(CHANNEL, channel.channelName());

        AlipayTradePrecreateModel precreateModel = new AlipayTradePrecreateModel();
        stub.precreateResponse = new AlipayTradePrecreateResponse();
        assertSame(stub.precreateResponse, channel.precreate(precreateModel, "notify-url"));
        assertSame("注入的客户端应原样传给委托", null, stub.lastClient);
        assertSame(precreateModel, stub.lastPrecreateModel);
        assertEquals("notify-url", stub.lastNotifyUrl);

        AlipayTradeQueryModel queryModel = new AlipayTradeQueryModel();
        stub.queryResponse = new AlipayTradeQueryResponse();
        assertSame(stub.queryResponse, channel.query(queryModel));
        assertSame(queryModel, stub.lastQueryModel);

        AlipayTradeRefundModel refundModel = new AlipayTradeRefundModel();
        stub.refundResponse = new AlipayTradeRefundResponse();
        assertSame(stub.refundResponse, channel.refund(refundModel));
        assertSame(refundModel, stub.lastRefundModel);

        AlipayTradeWapPayModel wapModel = new AlipayTradeWapPayModel();
        stub.wapResponse = "wap-payload";
        assertEquals("wap-payload", channel.wapPay(wapModel, "return-url", "notify-url"));
        assertSame(wapModel, stub.lastWapModel);
        assertEquals("return-url", stub.lastReturnUrl);
        assertEquals("notify-url", stub.lastNotifyUrl);

        AlipayTradePagePayModel pageModel = new AlipayTradePagePayModel();
        stub.pageResponse = "page-payload";
        assertEquals("page-payload", channel.pagePay(pageModel, "return-url", "notify-url"));
        assertSame(pageModel, stub.lastPageModel);

        AlipayApiException boom = new AlipayApiException("native-v2");
        stub.queryError = boom;
        try {
            channel.query(queryModel);
            throw new AssertionError("应抛出原生异常");
        } catch (AlipayApiException e) {
            assertSame("原生异常应原样外抛", boom, e);
        } finally {
            stub.queryError = null;
        }

        int callsBeforeNullChecks = stub.precreateCalls + stub.queryCalls + stub.refundCalls
                + stub.wapCalls + stub.pageCalls;
        assertEquals("支付入参不能为 null：model",
                assertThrows(IjpayException.class, () -> channel.precreate(null, "notify")).getMessage());
        assertEquals("支付入参不能为 null：notifyUrl",
                assertThrows(IjpayException.class, () -> channel.precreate(precreateModel, null)).getMessage());
        assertEquals("支付入参不能为 null：model",
                assertThrows(IjpayException.class, () -> channel.query(null)).getMessage());
        assertEquals("支付入参不能为 null：model",
                assertThrows(IjpayException.class, () -> channel.refund(null)).getMessage());
        assertEquals("支付入参不能为 null：returnUrl",
                assertThrows(IjpayException.class, () -> channel.wapPay(wapModel, null, "notify")).getMessage());
        assertEquals("支付入参不能为 null：notifyUrl",
                assertThrows(IjpayException.class, () -> channel.pagePay(pageModel, "return", null)).getMessage());
        assertEquals("null 入参不得触达委托", callsBeforeNullChecks,
                stub.precreateCalls + stub.queryCalls + stub.refundCalls + stub.wapCalls + stub.pageCalls);
    }

    // ---------------------------------------------------------------- Stripe

    /**
     * Stripe：原生参数与原生对象直出，验签委托原样收到报文、签名头与密钥，原生异常原样外抛，null 入参前置校验。
     *
     * @throws Exception 原生异常（用例中不应发生）
     */
    @Test
    public void shouldPassThroughStripeChannel() throws Exception {
        StripeApiStub stub = new StripeApiStub();
        StripeChannel channel = new StripeChannel(CHANNEL, channelConfig("stripe"), stub);
        assertEquals(CHANNEL, channel.channelName());

        PaymentIntentCreateParams createParams = PaymentIntentCreateParams.builder()
                .setAmount(Long.valueOf(100L)).setCurrency("usd").build();
        PaymentIntent created = new PaymentIntent();
        stub.createResponse = created;
        assertSame("支付意图对象应原样直出", created, channel.create(createParams));
        assertSame(createParams, stub.lastCreateParams);

        PaymentIntent retrieved = new PaymentIntent();
        stub.retrieveResponse = retrieved;
        assertSame(retrieved, channel.query("pi_1"));
        assertEquals("pi_1", stub.lastPaymentIntentId);

        RefundCreateParams refundParams = RefundCreateParams.builder().setPaymentIntent("pi_1").build();
        Refund refund = new Refund();
        stub.refundResponse = refund;
        assertSame(refund, channel.refund(refundParams));
        assertSame(refundParams, stub.lastRefundParams);

        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("stripe-signature", "sig-header-value");
        stub.verifyResult = true;
        assertTrue(channel.verify("{\"id\":\"evt\"}", headers));
        assertEquals("{\"id\":\"evt\"}", stub.lastPayload);
        assertEquals("sig-header-value", stub.lastSigHeader);
        assertEquals(IjpayTestProps.STRIPE_WEBHOOK_SECRET, stub.lastSecret);
        stub.verifyResult = false;
        assertFalse(channel.verify("{\"id\":\"evt\"}", headers));
        stub.verifyThrows = true;
        assertFalse("委托异常应判为验签失败", channel.verify("{\"id\":\"evt\"}", headers));
        stub.verifyThrows = false;
        stub.lastPayload = null;
        assertFalse("缺少签名头应直接失败", channel.verify("{}", Collections.<String, String>emptyMap()));
        assertEquals("缺少签名头不应调用委托", null, stub.lastPayload);

        StripeException boom = new SignatureVerificationException("bad-signature", "sig");
        stub.createError = boom;
        try {
            channel.create(createParams);
            throw new AssertionError("应抛出原生异常");
        } catch (StripeException e) {
            assertSame("原生异常应原样外抛", boom, e);
        } finally {
            stub.createError = null;
        }

        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.create(null)).getMessage());
        assertEquals("支付入参不能为 null：paymentIntentId",
                assertThrows(IjpayException.class, () -> channel.query(null)).getMessage());
        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.refund(null)).getMessage());
    }

    // ---------------------------------------------------------------- QQ / 京东 / 银联 / 富友 / XPay

    /**
     * QQ 钱包：原生参数原样透传，响应文本直出，原生异常原样外抛，null 入参前置校验。
     */
    @Test
    public void shouldPassThroughQqChannel() {
        QqApiStub stub = new QqApiStub();
        QqChannel channel = new QqChannel(CHANNEL, channelConfig("qq"), stub);
        assertEquals(CHANNEL, channel.channelName());
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("out_trade_no", "T1");
        stub.unifiedOrderResponse = "qq-unified";
        stub.orderQueryResponse = "qq-query";
        stub.orderRefundResponse = "qq-refund";

        assertEquals("qq-unified", channel.unifiedOrder(params));
        assertSame(params, stub.lastParams);
        assertEquals("qq-query", channel.orderQuery(params));
        assertEquals("qq-refund", channel.orderRefund(params, "cert-path", "cert-password"));
        assertEquals("cert-path", stub.lastCertPath);
        assertEquals("cert-password", stub.lastCertPassword);

        RuntimeException boom = new RuntimeException("qq-native");
        stub.unifiedOrderError = boom;
        try {
            channel.unifiedOrder(params);
            throw new AssertionError("应抛出原生异常");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        } finally {
            stub.unifiedOrderError = null;
        }

        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.unifiedOrder(null)).getMessage());
        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.orderQuery(null)).getMessage());
        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.orderRefund(null, "a", "b")).getMessage());
        assertEquals("支付入参不能为 null：certPath",
                assertThrows(IjpayException.class, () -> channel.orderRefund(params, null, "b")).getMessage());
        assertEquals("支付入参不能为 null：certPassword",
                assertThrows(IjpayException.class, () -> channel.orderRefund(params, "a", null)).getMessage());
    }

    /**
     * 京东支付：XML 字符串原样透传，响应文本直出，原生异常原样外抛，null 入参前置校验。
     */
    @Test
    public void shouldPassThroughJdpayChannel() {
        JdpayApiStub stub = new JdpayApiStub();
        JdpayChannel channel = new JdpayChannel(CHANNEL, channelConfig("jdpay"), stub);
        assertEquals(CHANNEL, channel.channelName());
        stub.uniOrderResponse = "<uni/>";
        stub.queryOrderResponse = "<query/>";
        stub.refundResponse = "<refund/>";

        assertEquals("<uni/>", channel.uniOrder("<req/>"));
        assertEquals("<req/>", stub.lastReqXml);
        assertEquals("<query/>", channel.queryOrder("<req2/>"));
        assertEquals("<refund/>", channel.refund("<req3/>"));

        RuntimeException boom = new RuntimeException("jd-native");
        stub.refundError = boom;
        try {
            channel.refund("<req/>");
            throw new AssertionError("应抛出原生异常");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        } finally {
            stub.refundError = null;
        }

        assertEquals("支付入参不能为 null：reqXml",
                assertThrows(IjpayException.class, () -> channel.uniOrder(null)).getMessage());
        assertEquals("支付入参不能为 null：reqXml",
                assertThrows(IjpayException.class, () -> channel.queryOrder(null)).getMessage());
        assertEquals("支付入参不能为 null：reqXml",
                assertThrows(IjpayException.class, () -> channel.refund(null)).getMessage());
    }

    /**
     * 银联：网关地址与参数原样透传，响应文本直出，原生异常原样外抛，null 入参前置校验。
     */
    @Test
    public void shouldPassThroughUnionpayChannel() {
        UnionpayApiStub stub = new UnionpayApiStub();
        UnionpayChannel channel = new UnionpayChannel(CHANNEL, channelConfig("unionpay"), stub);
        assertEquals(CHANNEL, channel.channelName());
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("service", "gateway");
        stub.executionResponse = "union-resp";

        assertEquals("union-resp", channel.execution("gateway-url", params));
        assertEquals("gateway-url", stub.lastGatewayUrl);
        assertSame(params, stub.lastParams);

        RuntimeException boom = new RuntimeException("union-native");
        stub.executionError = boom;
        try {
            channel.execution("gateway-url", params);
            throw new AssertionError("应抛出原生异常");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        } finally {
            stub.executionError = null;
        }

        assertEquals("支付入参不能为 null：gatewayUrl",
                assertThrows(IjpayException.class, () -> channel.execution(null, params)).getMessage());
        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.execution("gateway-url", null)).getMessage());
    }

    /**
     * 富友：接口枚举与参数原样透传，响应文本直出，原生异常原样外抛，null 入参前置校验。
     */
    @Test
    public void shouldPassThroughFuiyouChannel() {
        FuiyouApiStub stub = new FuiyouApiStub();
        FuiyouChannel channel = new FuiyouChannel(CHANNEL, channelConfig("fuiou"), stub);
        assertEquals(CHANNEL, channel.channelName());
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("mchnt_cd", "MCH-1");
        stub.executionResponse = "fy-resp";

        assertEquals("fy-resp", channel.execution(FuiYouApiType.UNIFIED_ORDER, params));
        assertSame(FuiYouApiType.UNIFIED_ORDER, stub.lastApi);
        assertSame(params, stub.lastParams);

        RuntimeException boom = new RuntimeException("fy-native");
        stub.executionError = boom;
        try {
            channel.execution(FuiYouApiType.REFUND, params);
            throw new AssertionError("应抛出原生异常");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        } finally {
            stub.executionError = null;
        }

        assertEquals("支付入参不能为 null：api",
                assertThrows(IjpayException.class, () -> channel.execution(null, params)).getMessage());
        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class,
                        () -> channel.execution(FuiYouApiType.UNIFIED_ORDER, null)).getMessage());
    }

    /**
     * XPay：网关地址、接口枚举与参数原样透传，原生 HTTP 响应直出，原生异常原样外抛，null 入参前置校验。
     */
    @Test
    public void shouldPassThroughXpayChannel() {
        XpayApiStub stub = new XpayApiStub();
        XpayChannel channel = new XpayChannel(CHANNEL, channelConfig("xpay"), stub);
        assertEquals(CHANNEL, channel.channelName());
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("out_trade_no", "T1");
        PayUrl url = WxPayUrlEnum.NATIVE_PAY;
        IJPayHttpResponse response = new IJPayHttpResponse();
        response.setStatus(200);
        response.setBody("xpay-body");
        stub.exePostResponse = response;

        assertSame("原生 HTTP 响应应原样直出", response, channel.exePost("server-url", url, params));
        assertEquals("server-url", stub.lastServerUrl);
        assertSame(url, stub.lastUrl);
        assertSame(params, stub.lastParams);

        RuntimeException boom = new RuntimeException("xpay-native");
        stub.exePostError = boom;
        try {
            channel.exePost("server-url", url, params);
            throw new AssertionError("应抛出原生异常");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        } finally {
            stub.exePostError = null;
        }

        assertEquals("支付入参不能为 null：serverUrl",
                assertThrows(IjpayException.class, () -> channel.exePost(null, url, params)).getMessage());
        assertEquals("支付入参不能为 null：url",
                assertThrows(IjpayException.class, () -> channel.exePost("server-url", null, params)).getMessage());
        assertEquals("支付入参不能为 null：params",
                assertThrows(IjpayException.class, () -> channel.exePost("server-url", url, null)).getMessage());
    }

    // ---------------------------------------------------------------- PayPal

    /**
     * PayPal：通道配置与原生参数原样传给委托，原生响应直出；装配期注册配置，注销后读取失败；null 入参前置校验。
     */
    @Test
    public void shouldPassThroughPaypalChannel() {
        PaypalApiStub stub = new PaypalApiStub();
        PaypalChannel channel = new PaypalChannel(CHANNEL, channelConfig("paypal"), stub);
        try {
            assertEquals(CHANNEL, channel.channelName());
            PayPalApiConfig registered = PayPalApiConfigKit.getApiConfig(IjpayTestProps.APP_MAIN);
            assertEquals(IjpayTestProps.APP_MAIN, registered.getClientId());
            assertEquals(IjpayTestProps.PAYPAL_SECRET, registered.getSecret());
            assertTrue(registered.isSandBox());

            IJPayHttpResponse createResponse = new IJPayHttpResponse();
            stub.createOrderResponse = createResponse;
            assertSame("原生 HTTP 响应应原样直出", createResponse, channel.createOrder("{\"intent\":\"CAPTURE\"}"));
            assertSame("应传给委托通道配置", registered, stub.lastConfig);
            assertEquals("{\"intent\":\"CAPTURE\"}", stub.lastData);

            IJPayHttpResponse queryResponse = new IJPayHttpResponse();
            stub.queryOrderResponse = queryResponse;
            assertSame(queryResponse, channel.queryOrder("ORDER-1"));
            assertSame(registered, stub.lastConfig);
            assertEquals("ORDER-1", stub.lastOrderId);

            IJPayHttpResponse refundResponse = new IJPayHttpResponse();
            stub.refundResponse = refundResponse;
            assertSame(refundResponse, channel.refund("CAPTURE-1", "{\"amount\":\"1.00\"}"));
            assertSame(registered, stub.lastConfig);
            assertEquals("CAPTURE-1", stub.lastCaptureId);
            assertEquals("{\"amount\":\"1.00\"}", stub.lastData);

            RuntimeException boom = new RuntimeException("paypal-native");
            stub.createOrderError = boom;
            try {
                channel.createOrder("{}");
                throw new AssertionError("应抛出原生异常");
            } catch (RuntimeException e) {
                assertSame(boom, e);
            } finally {
                stub.createOrderError = null;
            }

            assertEquals("支付入参不能为 null：data",
                    assertThrows(IjpayException.class, () -> channel.createOrder(null)).getMessage());
            assertEquals("支付入参不能为 null：orderId",
                    assertThrows(IjpayException.class, () -> channel.queryOrder(null)).getMessage());
            assertEquals("支付入参不能为 null：captureId",
                    assertThrows(IjpayException.class, () -> channel.refund(null, "{}")).getMessage());
            assertEquals("支付入参不能为 null：data",
                    assertThrows(IjpayException.class, () -> channel.refund("CAPTURE-1", null)).getMessage());
        } finally {
            channel.unregister();
        }
        assertThrows("注销后配置不应再命中", IllegalStateException.class,
                () -> PayPalApiConfigKit.getApiConfig(IjpayTestProps.APP_MAIN));
    }

    // ---------------------------------------------------------------- 配置与桩

    /**
     * 构造支付宝普通公钥模式配置（占位文本，不校验格式）。
     *
     * @param type 通道类型
     * @return 配置快照
     */
    private static AlipayChannelConfig alipayConfig(String type) {
        Properties properties = IjpayTestProps.with(IjpayTestProps.fresh(),
                "pay.main.env", "sandbox",
                "pay.main.sign-mode", "key",
                "pay.main.private-key", "placeholder-private-key",
                "pay.main.verify.0.type", "key",
                "pay.main.verify.0.value", "placeholder-public-key");
        return AlipayChannelConfig.parse(properties, IjpayConfig.parse(properties), CHANNEL, type,
                IjpayTestProps.APP_MAIN);
    }

    /**
     * 按通道类型构造测试配置源并收拢为配置快照。
     *
     * @param type 通道类型
     * @return 配置快照
     */
    private static IjpayChannelConfig channelConfig(String type) {
        Properties properties;
        if ("stripe".equals(type)) {
            properties = IjpayTestProps.stripe(CHANNEL);
        } else if ("paypal".equals(type)) {
            properties = IjpayTestProps.paypal(CHANNEL);
        } else if ("qq".equals(type)) {
            properties = IjpayTestProps.qq(CHANNEL);
        } else if ("jdpay".equals(type)) {
            properties = IjpayTestProps.jdpay(CHANNEL);
        } else if ("unionpay".equals(type)) {
            properties = IjpayTestProps.unionpay(CHANNEL);
        } else if ("fuiou".equals(type)) {
            properties = IjpayTestProps.fuiyou(CHANNEL);
        } else {
            properties = IjpayTestProps.xpay(CHANNEL);
        }
        return IjpayChannelConfigLoader.loadChannel(properties, CHANNEL, type, IjpayTestProps.APP_MAIN);
    }

    /**
     * 支付宝 V2 交易委托桩。
     */
    private static final class Alipay2ApiStub implements Alipay2Channel.Api {

        private AlipayTradePrecreateResponse precreateResponse;
        private AlipayTradeQueryResponse queryResponse;
        private AlipayTradeRefundResponse refundResponse;
        private String wapResponse = "";
        private String pageResponse = "";
        private AlipayApiException queryError;
        private int precreateCalls;
        private int queryCalls;
        private int refundCalls;
        private int wapCalls;
        private int pageCalls;
        private AlipayClient lastClient;
        private AlipayTradePrecreateModel lastPrecreateModel;
        private AlipayTradeQueryModel lastQueryModel;
        private AlipayTradeRefundModel lastRefundModel;
        private AlipayTradeWapPayModel lastWapModel;
        private AlipayTradePagePayModel lastPageModel;
        private String lastNotifyUrl;
        private String lastReturnUrl;

        @Override
        public AlipayTradePrecreateResponse precreate(AlipayClient client, AlipayTradePrecreateModel model,
                                                      String notifyUrl) {
            precreateCalls++;
            lastClient = client;
            lastPrecreateModel = model;
            lastNotifyUrl = notifyUrl;
            return precreateResponse;
        }

        @Override
        public AlipayTradeQueryResponse query(AlipayClient client, AlipayTradeQueryModel model)
                throws AlipayApiException {
            queryCalls++;
            lastClient = client;
            lastQueryModel = model;
            if (queryError != null) {
                throw queryError;
            }
            return queryResponse;
        }

        @Override
        public AlipayTradeRefundResponse refund(AlipayClient client, AlipayTradeRefundModel model) {
            refundCalls++;
            lastClient = client;
            lastRefundModel = model;
            return refundResponse;
        }

        @Override
        public String wapPay(AlipayClient client, AlipayTradeWapPayModel model, String returnUrl, String notifyUrl) {
            wapCalls++;
            lastClient = client;
            lastWapModel = model;
            lastReturnUrl = returnUrl;
            lastNotifyUrl = notifyUrl;
            return wapResponse;
        }

        @Override
        public String pagePay(AlipayClient client, AlipayTradePagePayModel model, String returnUrl,
                              String notifyUrl) {
            pageCalls++;
            lastClient = client;
            lastPageModel = model;
            lastReturnUrl = returnUrl;
            lastNotifyUrl = notifyUrl;
            return pageResponse;
        }
    }

    /**
     * Stripe 交易与验签委托桩。
     */
    private static final class StripeApiStub implements StripeChannel.Api {

        private PaymentIntent createResponse;
        private PaymentIntent retrieveResponse;
        private Refund refundResponse;
        private StripeException createError;
        private boolean verifyResult;
        private boolean verifyThrows;
        private PaymentIntentCreateParams lastCreateParams;
        private String lastPaymentIntentId;
        private RefundCreateParams lastRefundParams;
        private String lastPayload;
        private String lastSigHeader;
        private String lastSecret;

        @Override
        public PaymentIntent create(PaymentIntentCreateParams params) throws StripeException {
            lastCreateParams = params;
            if (createError != null) {
                throw createError;
            }
            return createResponse;
        }

        @Override
        public PaymentIntent retrieve(String paymentIntentId) {
            lastPaymentIntentId = paymentIntentId;
            return retrieveResponse;
        }

        @Override
        public Refund refund(RefundCreateParams params) {
            lastRefundParams = params;
            return refundResponse;
        }

        @Override
        public boolean verifyWebhook(String payload, String sigHeader, String secret) {
            lastPayload = payload;
            lastSigHeader = sigHeader;
            lastSecret = secret;
            if (verifyThrows) {
                throw new IllegalStateException("verify-native");
            }
            return verifyResult;
        }
    }

    /**
     * QQ 钱包交易委托桩。
     */
    private static final class QqApiStub implements QqChannel.Api {

        private String unifiedOrderResponse = "";
        private String orderQueryResponse = "";
        private String orderRefundResponse = "";
        private RuntimeException unifiedOrderError;
        private Map<String, String> lastParams;
        private String lastCertPath;
        private String lastCertPassword;

        @Override
        public String unifiedOrder(Map<String, String> params) {
            lastParams = params;
            if (unifiedOrderError != null) {
                throw unifiedOrderError;
            }
            return unifiedOrderResponse;
        }

        @Override
        public String orderQuery(Map<String, String> params) {
            lastParams = params;
            return orderQueryResponse;
        }

        @Override
        public String orderRefund(Map<String, String> params, String certPath, String certPassword) {
            lastParams = params;
            lastCertPath = certPath;
            lastCertPassword = certPassword;
            return orderRefundResponse;
        }
    }

    /**
     * 京东支付交易委托桩。
     */
    private static final class JdpayApiStub implements JdpayChannel.Api {

        private String uniOrderResponse = "";
        private String queryOrderResponse = "";
        private String refundResponse = "";
        private RuntimeException refundError;
        private String lastReqXml;

        @Override
        public String uniOrder(String reqXml) {
            lastReqXml = reqXml;
            return uniOrderResponse;
        }

        @Override
        public String queryOrder(String reqXml) {
            lastReqXml = reqXml;
            return queryOrderResponse;
        }

        @Override
        public String refund(String reqXml) {
            lastReqXml = reqXml;
            if (refundError != null) {
                throw refundError;
            }
            return refundResponse;
        }
    }

    /**
     * 银联交易委托桩。
     */
    private static final class UnionpayApiStub implements UnionpayChannel.Api {

        private String executionResponse = "";
        private RuntimeException executionError;
        private String lastGatewayUrl;
        private Map<String, String> lastParams;

        @Override
        public String execution(String gatewayUrl, Map<String, String> params) {
            lastGatewayUrl = gatewayUrl;
            lastParams = params;
            if (executionError != null) {
                throw executionError;
            }
            return executionResponse;
        }
    }

    /**
     * 富友交易委托桩。
     */
    private static final class FuiyouApiStub implements FuiyouChannel.Api {

        private String executionResponse = "";
        private RuntimeException executionError;
        private FuiYouApiEnum lastApi;
        private Map<String, String> lastParams;

        @Override
        public String execution(FuiYouApiEnum api, Map<String, String> params) {
            lastApi = api;
            lastParams = params;
            if (executionError != null) {
                throw executionError;
            }
            return executionResponse;
        }
    }

    /**
     * XPay 交易委托桩。
     */
    private static final class XpayApiStub implements XpayChannel.Api {

        private IJPayHttpResponse exePostResponse;
        private RuntimeException exePostError;
        private String lastServerUrl;
        private PayUrl lastUrl;
        private Map<String, String> lastParams;

        @Override
        public IJPayHttpResponse exePost(String serverUrl, PayUrl url, Map<String, String> params) {
            lastServerUrl = serverUrl;
            lastUrl = url;
            lastParams = params;
            if (exePostError != null) {
                throw exePostError;
            }
            return exePostResponse;
        }
    }

    /**
     * PayPal 交易委托桩。
     */
    private static final class PaypalApiStub implements PaypalChannel.Api {

        private IJPayHttpResponse createOrderResponse;
        private IJPayHttpResponse queryOrderResponse;
        private IJPayHttpResponse refundResponse;
        private RuntimeException createOrderError;
        private PayPalApiConfig lastConfig;
        private String lastData;
        private String lastOrderId;
        private String lastCaptureId;

        @Override
        public IJPayHttpResponse createOrder(PayPalApiConfig config, String data) {
            lastConfig = config;
            lastData = data;
            if (createOrderError != null) {
                throw createOrderError;
            }
            return createOrderResponse;
        }

        @Override
        public IJPayHttpResponse queryOrder(PayPalApiConfig config, String orderId) {
            lastConfig = config;
            lastOrderId = orderId;
            return queryOrderResponse;
        }

        @Override
        public IJPayHttpResponse refund(PayPalApiConfig config, String captureId, String data) {
            lastConfig = config;
            lastCaptureId = captureId;
            lastData = data;
            return refundResponse;
        }
    }
}
