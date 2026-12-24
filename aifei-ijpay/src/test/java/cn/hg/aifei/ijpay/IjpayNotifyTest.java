/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.aifei.aop.AopFactory;
import cn.aifei.log.Log;
import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.ijpay.aifei.IjpayPlugin;
import cn.hg.aifei.ijpay.spi.IjpayNotify;
import cn.hg.aifei.ijpay.support.IjpayTestCrypto;
import cn.hg.aifei.ijpay.support.IjpayTestEnv;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import cn.hg.aifei.ijpay.support.NoOpLogFactory;
import com.ijpay.paypal.PayPalApiConfigKit;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * 回调事件与验签门面：统一事件字段取值、交易 / 退款类型判定、JSON 渠道标准键写入、失败路径告警、
 * 入参不变与重复调用稳定、未装配与占位通道的异常语义。
 */
public class IjpayNotifyTest {

    private static final String NOT_STARTED = "支付模块未装配或已停止";

    private AopFactory previousFactory;

    private LogFactory previousLogFactory;

    private IjpayPlugin plugin;

    /**
     * 每个用例前换入全新容器工厂与静默日志，并清空模块注册表与 PayPal 进程级注册。
     */
    @Before
    public void setUp() {
        previousFactory = IjpayTestEnv.replaceAopFactory();
        previousLogFactory = NoOpLogFactory.install();
        IjpayTestEnv.clear();
        PayPalApiConfigKit.removeAllApiConfig();
        plugin = null;
    }

    /**
     * 每个用例后停止插件、清空注册表并还原环境。
     */
    @After
    public void tearDown() {
        IjpayTestEnv.stopQuietly(plugin);
        IjpayTestEnv.clear();
        PayPalApiConfigKit.removeAllApiConfig();
        IjpayTestEnv.restoreAopFactory(previousFactory);
        NoOpLogFactory.restore(previousLogFactory);
    }

    // ---------------------------------------------------------------- 事件值对象

    /**
     * 统一事件：字段缺失归一为空串，参数表为不可变防御性副本，原始报文原样保留。
     */
    @Test
    public void shouldNormalizeFieldsAndDefensivelyCopyParams() {
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("out_trade_no", "T1");
        source.put("extra", "v");
        IjpayNotify notify = new IjpayNotify("main", IjpayNotify.Type.TRADE, "T1", "R1", "TRADE_SUCCESS",
                "0.01", "raw-body", source);
        source.put("out_trade_no", "mutated");

        assertEquals("main", notify.channelName());
        assertEquals(IjpayNotify.Type.TRADE, notify.type());
        assertEquals("T1", notify.outTradeNo());
        assertEquals("R1", notify.outRequestNo());
        assertEquals("TRADE_SUCCESS", notify.tradeStatus());
        assertEquals("0.01", notify.amount());
        assertEquals("raw-body", notify.body());
        assertEquals("T1", notify.params().get("out_trade_no"));
        assertThrows("参数表应为不可变副本", UnsupportedOperationException.class,
                () -> notify.params().put("x", "y"));

        IjpayNotify empty = new IjpayNotify(null, null, null, null, null, null, null, null);
        assertEquals("", empty.channelName());
        assertEquals("", empty.outTradeNo());
        assertEquals("", empty.outRequestNo());
        assertEquals("", empty.tradeStatus());
        assertEquals("", empty.amount());
        assertEquals("", empty.body());
        assertTrue(empty.params().isEmpty());
        assertEquals(2, IjpayNotify.Type.values().length);
        assertEquals(IjpayNotify.Type.TRADE, IjpayNotify.Type.valueOf("TRADE"));
        assertEquals(IjpayNotify.Type.REFUND, IjpayNotify.Type.valueOf("REFUND"));
    }

    // ---------------------------------------------------------------- 支付宝回调

    /**
     * 支付宝回调：交易类与退款类字段取值、类型判定、原始报文与参数表；同一入参重复调用结果恒等且入参不变。
     */
    @Test
    public void shouldParseAlipayTradeAndRefundEvents() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));

        Map<String, String> tradeParams = new LinkedHashMap<String, String>();
        tradeParams.put("out_trade_no", "T2026010100001");
        tradeParams.put("trade_status", "TRADE_SUCCESS");
        tradeParams.put("total_amount", "12.34");
        String tradeBody = signedAlipayBody(tradeParams, IjpayTestCrypto.KEY_PAIR_OLD);

        assertTrue(IjpayNotifyKit.verify("main", tradeBody, null));
        IjpayNotify trade = IjpayNotifyKit.verifyAndParse("main", tradeBody, Collections.<String, String>emptyMap());
        assertEquals("main", trade.channelName());
        assertEquals(IjpayNotify.Type.TRADE, trade.type());
        assertEquals("T2026010100001", trade.outTradeNo());
        assertEquals("", trade.outRequestNo());
        assertEquals("TRADE_SUCCESS", trade.tradeStatus());
        assertEquals("12.34", trade.amount());
        assertEquals(tradeBody, trade.body());
        assertEquals("T2026010100001", trade.params().get("out_trade_no"));

        IjpayNotify repeated = IjpayNotifyKit.verifyAndParse("main", tradeBody, null);
        assertEquals(trade.outTradeNo(), repeated.outTradeNo());
        assertEquals(trade.amount(), repeated.amount());
        assertEquals(trade.type(), repeated.type());

        Map<String, String> refundParams = new LinkedHashMap<String, String>();
        refundParams.put("out_trade_no", "T2026010100002");
        refundParams.put("out_request_no", "RF-1");
        refundParams.put("refund_fee", "1.00");
        refundParams.put("trade_status", "TRADE_CLOSED");
        refundParams.put("total_amount", "10.00");
        String refundBody = signedAlipayBody(refundParams, IjpayTestCrypto.KEY_PAIR_OLD);
        IjpayNotify refund = IjpayNotifyKit.verifyAndParse("main", refundBody, null);
        assertEquals(IjpayNotify.Type.REFUND, refund.type());
        assertEquals("T2026010100002", refund.outTradeNo());
        assertEquals("RF-1", refund.outRequestNo());
        assertEquals("TRADE_CLOSED", refund.tradeStatus());
        assertEquals("10.00", refund.amount());

        Map<String, String> refundFeeOnly = new LinkedHashMap<String, String>();
        refundFeeOnly.put("out_trade_no", "T2026010100003");
        refundFeeOnly.put("refund_fee", "0.50");
        IjpayNotify feeOnly = IjpayNotifyKit.verifyAndParse("main",
                signedAlipayBody(refundFeeOnly, IjpayTestCrypto.KEY_PAIR_OLD), null);
        assertEquals("refund_fee 键存在即退款类", IjpayNotify.Type.REFUND, feeOnly.type());
    }

    /**
     * 验签失败返回 false；验签并解析强制抛出验签失败异常；空白报文按验签失败处理。
     */
    @Test
    public void shouldDistinguishVerifyFalseAndVerifyAndParseFailure() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("out_trade_no", "T1");
        String tampered = signedAlipayBody(params, IjpayTestCrypto.KEY_PAIR_NEW);

        assertFalse(IjpayNotifyKit.verify("main", tampered, null));
        IjpayException error = assertThrows(IjpayException.class,
                () -> IjpayNotifyKit.verifyAndParse("main", tampered, null));
        assertEquals("支付回调验签失败：channel=main", error.getMessage());

        assertFalse("空白报文按验签失败处理", IjpayNotifyKit.verify("main", "   ", null));
        assertEquals("支付回调验签失败：channel=main",
                assertThrows(IjpayException.class,
                        () -> IjpayNotifyKit.verifyAndParse("main", "   ", null)).getMessage());
        assertEquals("支付入参不能为 null：body",
                assertThrows(IjpayException.class,
                        () -> IjpayNotifyKit.verify("main", null, null)).getMessage());
    }

    /**
     * 未知通道、未装配、已停止与占位通道的异常语义。
     */
    @Test
    public void shouldRejectUnknownUnstartedAndPlaceholderChannels() {
        assertEquals(NOT_STARTED,
                assertThrows(IjpayException.class, () -> IjpayNotifyKit.verify("main", "a=1", null)).getMessage());

        plugin = IjpayTestEnv.start(IjpayTestProps.wxpay("wx"));
        assertEquals("支付通道不存在：ghost",
                assertThrows(IjpayException.class, () -> IjpayNotifyKit.verify("ghost", "a=1", null)).getMessage());
        assertEquals("支付通道适配器未落地：wx（type=wxpay）",
                assertThrows(IjpayException.class, () -> IjpayNotifyKit.verify("wx", "a=1", null)).getMessage());
        assertEquals("支付通道适配器未落地：wx（type=wxpay）",
                assertThrows(IjpayException.class,
                        () -> IjpayNotifyKit.verifyAndParse("wx", "a=1", null)).getMessage());
        plugin.stop();
        assertEquals(NOT_STARTED,
                assertThrows(IjpayException.class, () -> IjpayNotifyKit.verify("wx", "a=1", null)).getMessage());
    }

    /**
     * 验签失败路径经模块日志告警一次，消息只含通道名，不含报文与签名。
     */
    @Test
    public void shouldWarnOnceOnVerifyFailureWithoutLeakingBody() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        final List<String> warnings = new ArrayList<String>();
        LogKit.get().setLogFactory(new RecordingLogFactory(warnings));
        try {
            Map<String, String> params = new LinkedHashMap<String, String>();
            params.put("out_trade_no", "SENSITIVE-ORDER-0001");
            String tampered = signedAlipayBody(params, IjpayTestCrypto.KEY_PAIR_NEW);

            assertFalse(IjpayNotifyKit.verify("main", tampered, null));
            assertEquals("失败路径应告警一次", 1, warnings.size());
            assertEquals("支付回调验签失败：channel=main", warnings.get(0));
            assertFalse("告警不得含报文原文", warnings.get(0).contains("SENSITIVE-ORDER-0001"));
        } finally {
            LogKit.get().setLogFactory(previousLogFactory);
        }
    }

    // ---------------------------------------------------------------- Stripe 回调

    /**
     * Stripe 回调：JSON 拍平后写入标准键，事件类型以 refund. 开头判定退款类。
     */
    @Test
    public void shouldParseStripeEventsFromJson() {
        plugin = IjpayTestEnv.start(IjpayTestProps.stripe("main"));
        String payload = "{\"id\":\"evt_1\",\"type\":\"payment_intent.succeeded\",\"data\":{\"object\":"
                + "{\"id\":\"pi_1\",\"status\":\"succeeded\",\"amount\":100,"
                + "\"metadata\":{\"out_trade_no\":\"T-STRIPE\",\"out_request_no\":\"R-STRIPE\"}}}}";
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Stripe-Signature",
                IjpayTestCrypto.stripeSignatureHeader(payload, IjpayTestProps.STRIPE_WEBHOOK_SECRET));

        IjpayNotify trade = IjpayNotifyKit.verifyAndParse("main", payload, headers);
        assertEquals(IjpayNotify.Type.TRADE, trade.type());
        assertEquals("T-STRIPE", trade.outTradeNo());
        assertEquals("R-STRIPE", trade.outRequestNo());
        assertEquals("succeeded", trade.tradeStatus());
        assertEquals("100", trade.amount());
        assertEquals(payload, trade.body());
        assertEquals("T-STRIPE", trade.params().get("data.object.metadata.out_trade_no"));
        assertEquals("100", trade.params().get("data.object.amount"));

        String refundPayload = "{\"id\":\"evt_2\",\"type\":\"refund.created\",\"data\":{\"object\":"
                + "{\"id\":\"re_1\",\"status\":\"pending\",\"amount\":50,"
                + "\"metadata\":{\"out_trade_no\":\"T-REFUND\"}}}}";
        Map<String, String> refundHeaders = new LinkedHashMap<String, String>();
        refundHeaders.put("Stripe-Signature",
                IjpayTestCrypto.stripeSignatureHeader(refundPayload, IjpayTestProps.STRIPE_WEBHOOK_SECRET));
        IjpayNotify refund = IjpayNotifyKit.verifyAndParse("main", refundPayload, refundHeaders);
        assertEquals(IjpayNotify.Type.REFUND, refund.type());
        assertEquals("T-REFUND", refund.outTradeNo());
        assertEquals("", refund.outRequestNo());
        assertEquals("pending", refund.tradeStatus());
        assertEquals("50", refund.amount());
    }

    // ---------------------------------------------------------------- PayPal 回调

    /**
     * PayPal 回调：JSON 拍平后写入标准键；含 REFUND 的事件为退款类；related order_id 为空时回落 resource.id。
     */
    @Test
    public void shouldParsePaypalEventsFromJson() {
        Properties properties = IjpayTestProps.paypal("main");
        IjpayTestProps.with(properties, "pay.main.env", "production");
        plugin = IjpayTestEnv.start(properties);

        String payload = "{\"id\":\"WH-1\",\"event_type\":\"PAYMENT.CAPTURE.COMPLETED\",\"resource\":"
                + "{\"id\":\"CAP-1\",\"status\":\"COMPLETED\",\"amount\":{\"value\":\"10.00\","
                + "\"currency_code\":\"USD\"},\"supplementary_data\":{\"related_ids\":"
                + "{\"order_id\":\"ORD-1\"}}}}";
        Map<String, String> headers = paypalHeaders(payload, "tx-1", "2026-12-24T10:00:00Z", IjpayTestCrypto.KEY_PAIR_OLD);

        IjpayNotify trade = IjpayNotifyKit.verifyAndParse("main", payload, headers);
        assertEquals(IjpayNotify.Type.TRADE, trade.type());
        assertEquals("CAP-1", trade.outTradeNo());
        assertEquals("ORD-1", trade.outRequestNo());
        assertEquals("COMPLETED", trade.tradeStatus());
        assertEquals("10.00", trade.amount());
        assertEquals(payload, trade.body());
        assertEquals("ORD-1", trade.params().get("resource.supplementary_data.related_ids.order_id"));

        String refundPayload = "{\"id\":\"WH-2\",\"event_type\":\"PAYMENT.CAPTURE.REFUNDED\",\"resource\":"
                + "{\"id\":\"REF-1\",\"status\":\"COMPLETED\",\"amount\":{\"value\":\"5.00\","
                + "\"currency_code\":\"USD\"}}}";
        Map<String, String> refundHeaders = paypalHeaders(refundPayload, "tx-2", "2026-12-24T10:00:01Z",
                IjpayTestCrypto.KEY_PAIR_OLD);
        IjpayNotify refund = IjpayNotifyKit.verifyAndParse("main", refundPayload, refundHeaders);
        assertEquals(IjpayNotify.Type.REFUND, refund.type());
        assertEquals("REF-1", refund.outTradeNo());
        assertEquals("related order_id 为空时回落 resource.id", "REF-1", refund.outRequestNo());
        assertEquals("COMPLETED", refund.tradeStatus());
        assertEquals("5.00", refund.amount());
    }

    // ---------------------------------------------------------------- 辅助方法

    /**
     * 构造并签名支付宝回调报文体。
     *
     * @param params  参数表（就地签名）
     * @param keyPair 签名侧密钥对
     * @return 表单报文体
     */
    private static String signedAlipayBody(Map<String, String> params, KeyPair keyPair) {
        IjpayTestCrypto.signNotify(params, keyPair);
        return IjpayTestCrypto.formBody(params);
    }

    /**
     * 构造 PayPal 回调请求头。
     *
     * @param body             原始报文
     * @param transmissionId   传输标识
     * @param transmissionTime 传输时间
     * @param keyPair          签名侧密钥对
     * @return 请求头表
     */
    private static Map<String, String> paypalHeaders(String body, String transmissionId, String transmissionTime,
                                                     KeyPair keyPair) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("PayPal-Transmission-Id", transmissionId);
        headers.put("paypal-transmission-time", transmissionTime);
        headers.put("PAYPAL-TRANSMISSION-SIG", IjpayTestCrypto.paypalSignature(body, transmissionId,
                transmissionTime, IjpayTestProps.PAYPAL_WEBHOOK_ID, keyPair));
        return headers;
    }

    /**
     * 记录告警消息的日志工厂。
     */
    private static final class RecordingLogFactory implements LogFactory {

        private final List<String> warnings;

        private final Log log;

        private RecordingLogFactory(final List<String> warnings) {
            this.warnings = warnings;
            InvocationHandler handler = new InvocationHandler() {
                @Override
                public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("warn".equals(method.getName()) && args != null && args.length == 1
                            && args[0] instanceof String) {
                        warnings.add((String) args[0]);
                    }
                    Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return Boolean.FALSE;
                    }
                    if (returnType == String.class) {
                        return "recording";
                    }
                    return null;
                }
            };
            this.log = (Log) Proxy.newProxyInstance(Log.class.getClassLoader(), new Class<?>[]{Log.class}, handler);
        }

        @Override
        public Log getLog() {
            return log;
        }

        @Override
        public Log getLog(Class<?> clazz) {
            return log;
        }

        @Override
        public Log getLog(String name) {
            return log;
        }
    }
}
