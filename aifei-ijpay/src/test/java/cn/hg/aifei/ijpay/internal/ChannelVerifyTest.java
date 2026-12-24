/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.ijpay.internal.channels.FuiyouChannel;
import cn.hg.aifei.ijpay.internal.channels.JdpayChannel;
import cn.hg.aifei.ijpay.internal.channels.PaypalChannel;
import cn.hg.aifei.ijpay.internal.channels.QqChannel;
import cn.hg.aifei.ijpay.internal.channels.StripeChannel;
import cn.hg.aifei.ijpay.internal.channels.UnionpayChannel;
import cn.hg.aifei.ijpay.internal.channels.XpayChannel;
import cn.hg.aifei.ijpay.support.IjpayTestCrypto;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import com.ijpay.core.enums.SignType;
import com.ijpay.core.kit.WxPayKit;
import com.ijpay.fuiyou.FuiYouPayCore;
import com.ijpay.jdpay.util.VerifySignatureUtl;
import com.ijpay.paypal.PayPalApiConfig;
import com.ijpay.paypal.PayPalApiConfigKit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import org.junit.After;
import org.junit.Test;

/**
 * 非支付宝渠道验签：Stripe、PayPal、京东、富友、QQ、银联、XPay 各自委托原生验签 API；
 * 合法签名通过，篡改、缺签名、凭据不匹配、缺请求头均为失败。
 */
public class ChannelVerifyTest {

    private static final String CHANNEL = "main";

    /**
     * 每个用例后清理 PayPal 进程级注册表，避免用例间相互影响。
     */
    @After
    public void clearPaypalRegistry() {
        PayPalApiConfigKit.removeAllApiConfig();
    }

    // ---------------------------------------------------------------- Stripe

    /**
     * Stripe：委托 {@code StripeClient#constructEvent} 校验 HMAC 签名；报文头名大小写不敏感。
     */
    @Test
    public void shouldVerifyStripeWebhookSignature() {
        StripeChannel channel = new StripeChannel(CHANNEL, loadConfig(IjpayTestProps.stripe(CHANNEL), "stripe"));
        String payload = "{\"id\":\"evt_1\",\"type\":\"payment_intent.succeeded\",\"data\":{\"object\":"
                + "{\"id\":\"pi_1\",\"status\":\"succeeded\",\"amount\":100,"
                + "\"metadata\":{\"out_trade_no\":\"T1\"}}}}";
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("stripe-signature",
                IjpayTestCrypto.stripeSignatureHeader(payload, IjpayTestProps.STRIPE_WEBHOOK_SECRET));

        assertTrue("合法签名应通过", channel.verify(payload, headers));
        assertFalse("篡改报文应失败", channel.verify(payload.replace("T1", "T2"), headers));
        assertFalse("缺少签名头应失败", channel.verify(payload, new LinkedHashMap<String, String>()));
        assertFalse("报文头为 null 应失败", channel.verify(payload, null));
        assertFalse("空白报文应失败", channel.verify("   ", headers));

        Map<String, String> wrongSecret = new LinkedHashMap<String, String>();
        wrongSecret.put("Stripe-Signature", IjpayTestCrypto.stripeSignatureHeader(payload, "whsec_other"));
        assertFalse("密钥不匹配应失败", channel.verify(payload, wrongSecret));
    }

    // ---------------------------------------------------------------- PayPal

    /**
     * PayPal：以传输标识、传输时间、Webhook 标识与报文 CRC32 为签名原文，用证书公钥校验 SHA256withRSA 签名；
     * 装配期配置已注册到进程级注册表，注销后读取失败。
     */
    @Test
    public void shouldVerifyPaypalWebhookSignatureAndRegisterConfig() {
        PaypalChannel channel = new PaypalChannel(CHANNEL, loadConfig(IjpayTestProps.paypal(CHANNEL), "paypal"));
        try {
            PayPalApiConfig registered = PayPalApiConfigKit.getApiConfig(IjpayTestProps.APP_MAIN);
            assertEquals(IjpayTestProps.APP_MAIN, registered.getClientId());
            assertEquals(IjpayTestProps.PAYPAL_SECRET, registered.getSecret());
            assertTrue("env=sandbox 应设置沙箱标记", registered.isSandBox());

            String body = "{\"id\":\"WH-1\",\"event_type\":\"PAYMENT.CAPTURE.COMPLETED\",\"resource\":"
                    + "{\"id\":\"CAP-1\",\"status\":\"COMPLETED\",\"amount\":{\"value\":\"10.00\","
                    + "\"currency_code\":\"USD\"},\"supplementary_data\":{\"related_ids\":"
                    + "{\"order_id\":\"ORD-1\"}}}}";
            String transmissionId = "tx-0001";
            String transmissionTime = "2026-12-24T10:00:00Z";
            Map<String, String> headers = paypalHeaders(body, transmissionId, transmissionTime);

            assertTrue("合法签名应通过", channel.verify(body, headers));
            assertFalse("篡改报文应失败", channel.verify(body.replace("CAP-1", "CAP-2"), headers));
            assertFalse("报文头为 null 应失败", channel.verify(body, null));
            assertFalse("空白报文应失败", channel.verify("  ", headers));

            Map<String, String> missingSig = new LinkedHashMap<String, String>(headers);
            missingSig.remove("PAYPAL-TRANSMISSION-SIG");
            assertFalse("缺少签名头应失败", channel.verify(body, missingSig));

            Map<String, String> missingId = new LinkedHashMap<String, String>(headers);
            missingId.remove("PayPal-Transmission-Id");
            assertFalse("缺少传输标识应失败", channel.verify(body, missingId));

            Map<String, String> missingTime = new LinkedHashMap<String, String>(headers);
            missingTime.remove("paypal-transmission-time");
            assertFalse("缺少传输时间应失败", channel.verify(body, missingTime));
        } finally {
            channel.unregister();
        }
        assertThrows("注销后进程级注册表不得再命中该配置", IllegalStateException.class,
                () -> PayPalApiConfigKit.getApiConfig(IjpayTestProps.APP_MAIN));
    }

    /**
     * PayPal：Webhook 证书与签名密钥不匹配时验签失败。
     */
    @Test
    public void shouldFailPaypalWhenWebhookCertDoesNotMatchSignature() {
        Properties properties = IjpayTestProps.with(IjpayTestProps.paypal(CHANNEL),
                "pay.main.webhook-cert", IjpayTestCrypto.CERT_NEW);
        PaypalChannel channel = new PaypalChannel(CHANNEL, loadConfig(properties, "paypal"));
        try {
            String body = "{\"id\":\"WH-1\",\"event_type\":\"PAYMENT.CAPTURE.COMPLETED\"}";
            Map<String, String> headers = paypalHeaders(body, "tx-1", "2026-12-24T10:00:00Z");
            assertFalse("证书公钥与签名不匹配应失败", channel.verify(body, headers));
        } finally {
            channel.unregister();
        }
    }

    // ---------------------------------------------------------------- 京东

    /**
     * 京东：参数按键名字典序拼接为 {@code k=v&...}（不含 sign），委托 {@code VerifySignatureUtl.decryptMerchant} 校验。
     */
    @Test
    public void shouldVerifyJdpaySignature() {
        JdpayChannel channel = new JdpayChannel(CHANNEL, loadConfig(IjpayTestProps.jdpay(CHANNEL), "jdpay"));
        Map<String, String> params = baseFormParams();
        String source = "out_trade_no=T1&total_amount=0.01&trade_status=TRADE_SUCCESS";
        String sign = VerifySignatureUtl.encryptMerchant(source, IjpayTestCrypto.privateKeyBase64(
                IjpayTestCrypto.KEY_PAIR_OLD));
        params.put("sign", sign);
        String body = IjpayTestCrypto.formBody(params);

        assertTrue("合法签名应通过", channel.verify(body, null));
        assertFalse("篡改报文应失败", channel.verify(body.replace("0.01", "9.99"), null));
        assertFalse("缺少签名应失败", channel.verify(IjpayTestCrypto.formBody(baseFormParams()), null));
        assertFalse("空白报文应失败", channel.verify("  ", null));

        Map<String, String> wrongKey = baseFormParams();
        wrongKey.put("sign", VerifySignatureUtl.encryptMerchant(source,
                IjpayTestCrypto.privateKeyBase64(IjpayTestCrypto.KEY_PAIR_NEW)));
        assertFalse("凭据不匹配应失败", channel.verify(IjpayTestCrypto.formBody(wrongKey), null));
    }

    // ---------------------------------------------------------------- 富友

    /**
     * 富友：委托 {@code FuiYouPayCore.verifyNotify} 校验 MD5 签名；缺签名或篡改失败。
     */
    @Test
    public void shouldVerifyFuiyouSignature() {
        FuiyouChannel channel = new FuiyouChannel(CHANNEL, loadConfig(IjpayTestProps.fuiyou(CHANNEL), "fuiou"));
        Map<String, String> params = fuiyouParams();
        String sign = FuiYouPayCore.createSign(IjpayTestProps.FUIYOU_MCHNT_KEY, false,
                "MCH-1", "ORDER-1", "100", "100", "20261224100000", "20261224", "RAND-1");
        params.put("sign", sign);
        String body = IjpayTestCrypto.formBody(params);

        assertTrue("合法签名应通过", channel.verify(body, null));
        assertFalse("篡改报文应失败", channel.verify(body.replace("ORDER-1", "ORDER-2"), null));

        Map<String, String> missingSign = fuiyouParams();
        assertFalse("缺少签名应失败", channel.verify(IjpayTestCrypto.formBody(missingSign), null));

        Map<String, String> wrongKey = fuiyouParams();
        wrongKey.put("sign", FuiYouPayCore.createSign("other-mchnt-key", false,
                "MCH-1", "ORDER-1", "100", "100", "20261224100000", "20261224", "RAND-1"));
        assertFalse("凭据不匹配应失败", channel.verify(IjpayTestCrypto.formBody(wrongKey), null));
        assertFalse("空白报文应失败", channel.verify("  ", null));
    }

    // ---------------------------------------------------------------- QQ / 银联 / XPay

    /**
     * QQ 钱包：委托 {@code WxPayKit.verifyNotify} 校验 MD5 签名。
     */
    @Test
    public void shouldVerifyQqSignature() {
        QqChannel channel = new QqChannel(CHANNEL, loadConfig(IjpayTestProps.qq(CHANNEL), "qq"));
        assertMd5ChannelVerify(channel, IjpayTestProps.QQ_PARTNER_KEY);
    }

    /**
     * 银联：委托 {@code WxPayKit.verifyNotify} 校验 MD5 签名。
     */
    @Test
    public void shouldVerifyUnionpaySignature() {
        UnionpayChannel channel = new UnionpayChannel(CHANNEL,
                loadConfig(IjpayTestProps.unionpay(CHANNEL), "unionpay"));
        assertMd5ChannelVerify(channel, IjpayTestProps.UNIONPAY_KEY);
    }

    /**
     * XPay：委托 {@code WxPayKit.verifyNotify} 校验 MD5 签名。
     */
    @Test
    public void shouldVerifyXpaySignature() {
        XpayChannel channel = new XpayChannel(CHANNEL, loadConfig(IjpayTestProps.xpay(CHANNEL), "xpay"));
        assertMd5ChannelVerify(channel, IjpayTestProps.XPAY_KEY);
    }

    /**
     * JSON 报文拍平：嵌套对象展开为点分路径，数组按下标展开，空值归一为空串；空白报文为空表；
     * PayPal 报文缺少关联订单号时退款请求号回落 resource.id。
     */
    @Test
    public void shouldFlattenJsonPayloads() {
        Map<String, String> flat = IjpayJson.flatten("{\"a\":{\"b\":\"1\"},\"arr\":[{\"x\":\"y\"},\"z\"],"
                + "\"empty\":null}");
        assertEquals("1", flat.get("a.b"));
        assertEquals("y", flat.get("arr[0].x"));
        assertEquals("z", flat.get("arr[1]"));
        assertEquals("", flat.get("empty"));
        assertTrue(IjpayJson.flatten(null).isEmpty());
        assertTrue(IjpayJson.flatten("   ").isEmpty());

        Map<String, String> paypal = IjpayJson.paypalNotify("{\"event_type\":\"PAYMENT.CAPTURE.REFUNDED\","
                + "\"resource\":{\"id\":\"REF-9\",\"status\":\"COMPLETED\",\"amount\":{\"value\":\"3.00\"}}}");
        assertEquals("REF-9", paypal.get("out_trade_no"));
        assertEquals("REF-9", paypal.get("out_request_no"));
        assertEquals("COMPLETED", paypal.get("trade_status"));
        assertEquals("3.00", paypal.get("total_amount"));
    }

    // ---------------------------------------------------------------- 辅助方法

    /**
     * 断言一个基于 {@code WxPayKit.verifyNotify} 的通道验签：合法签名通过，篡改、缺签名、错误密钥、空白报文均失败。
     *
     * @param channel 待测通道（需实现 {@link IjpayVerifier}）
     * @param key     通道验签密钥
     */
    private static void assertMd5ChannelVerify(IjpayVerifier channel, String key) {
        Map<String, String> params = baseFormParams();
        String sign = WxPayKit.createSign(params, key, SignType.MD5);
        params.put("sign", sign);
        String body = IjpayTestCrypto.formBody(params);

        assertTrue("合法签名应通过", channel.verify(body, null));
        assertFalse("篡改报文应失败", channel.verify(body.replace("0.01", "9.99"), null));
        assertFalse("缺少签名应失败", channel.verify(IjpayTestCrypto.formBody(baseFormParams()), null));
        assertFalse("空白报文应失败", channel.verify("  ", null));

        Map<String, String> wrongKey = baseFormParams();
        wrongKey.put("sign", WxPayKit.createSign(baseFormParams(), "other-key", SignType.MD5));
        assertFalse("凭据不匹配应失败", channel.verify(IjpayTestCrypto.formBody(wrongKey), null));
    }

    /**
     * 构造 PayPal 回调请求头（请求头名大小写故意混合，验证大小写不敏感取值）。
     *
     * @param body             原始报文
     * @param transmissionId   传输标识
     * @param transmissionTime 传输时间
     * @return 请求头表
     */
    private static Map<String, String> paypalHeaders(String body, String transmissionId, String transmissionTime) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("PayPal-Transmission-Id", transmissionId);
        headers.put("paypal-transmission-time", transmissionTime);
        headers.put("PAYPAL-TRANSMISSION-SIG", IjpayTestCrypto.paypalSignature(body, transmissionId,
                transmissionTime, IjpayTestProps.PAYPAL_WEBHOOK_ID, IjpayTestCrypto.KEY_PAIR_OLD));
        return headers;
    }

    /**
     * 构造基础回调参数。
     *
     * @return 新的参数表
     */
    private static Map<String, String> baseFormParams() {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("out_trade_no", "T1");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("total_amount", "0.01");
        return params;
    }

    /**
     * 构造富友回调参数（不含签名）。
     *
     * @return 新的参数表
     */
    private static Map<String, String> fuiyouParams() {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("mchnt_cd", "MCH-1");
        params.put("mchnt_order_no", "ORDER-1");
        params.put("settle_order_amt", "100");
        params.put("order_amt", "100");
        params.put("txn_fin_ts", "20261224100000");
        params.put("reserved_fy_settle_dt", "20261224");
        params.put("random_str", "RAND-1");
        params.put("out_trade_no", "ORDER-1");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("total_amount", "1.00");
        return params;
    }

    /**
     * 解析非支付宝通道配置快照。
     *
     * @param properties 配置源
     * @param type       通道类型
     * @return 配置快照
     */
    private static IjpayChannelConfig loadConfig(Properties properties, String type) {
        return IjpayChannelConfigLoader.loadChannel(properties, CHANNEL, type, IjpayTestProps.APP_MAIN);
    }
}
