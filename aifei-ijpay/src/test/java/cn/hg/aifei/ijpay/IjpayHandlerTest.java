/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.aifei.aop.AopFactory;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.ijpay.aifei.IjpayHandler;
import cn.hg.aifei.ijpay.aifei.IjpayIo;
import cn.hg.aifei.ijpay.aifei.IjpayPlugin;
import cn.hg.aifei.ijpay.spi.IjpayNotify;
import cn.hg.aifei.ijpay.spi.IjpayNotifyListener;
import cn.hg.aifei.ijpay.support.IjpayTestCrypto;
import cn.hg.aifei.ijpay.support.IjpayTestEnv;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import cn.hg.aifei.ijpay.support.NoOpLogFactory;
import com.ijpay.paypal.PayPalApiConfigKit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * 回调入站闭环：路径解析、验签、分发监听器、按渠道写应答；验签失败与路径非法不分发，监听器抛模块异常回 400。
 */
public class IjpayHandlerTest {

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

    /**
     * 支付宝回调验签通过：按注册顺序各监听器调用一次，回 200 与成功应答，事件字段完整。
     */
    @Test
    public void shouldDispatchOnceAndReplySuccessForAlipay() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        final List<IjpayNotify> first = new ArrayList<IjpayNotify>();
        final List<IjpayNotify> second = new ArrayList<IjpayNotify>();
        IjpayNotifyListener firstListener = new IjpayNotifyListener() {
            @Override
            public void onNotify(IjpayNotify notify) {
                first.add(notify);
            }
        };
        IjpayNotifyListener secondListener = new IjpayNotifyListener() {
            @Override
            public void onNotify(IjpayNotify notify) {
                second.add(notify);
            }
        };
        FakeIo io = new FakeIo("/ijpay/notify/main", signedAlipayBody(), Collections.<String, String>emptyMap());

        new IjpayHandler(io, Arrays.asList(firstListener, secondListener)).handle();

        assertEquals("成功状态码", 200, io.status);
        assertEquals("支付宝成功应答", "success", io.response);
        assertEquals("首个监听器调用一次", 1, first.size());
        assertEquals("次个监听器调用一次", 1, second.size());
        IjpayNotify notify = first.get(0);
        assertEquals("main", notify.channelName());
        assertEquals(IjpayNotify.Type.TRADE, notify.type());
        assertEquals("T2026010100001", notify.outTradeNo());
        assertEquals("TRADE_SUCCESS", notify.tradeStatus());
        assertEquals("0.01", notify.amount());
        assertEquals(io.body, notify.body());
    }

    /**
     * 验签失败：监听器调用 0 次，回 400 与失败应答。
     */
    @Test
    public void shouldReplyFailureAndNotDispatchWhenVerifyFails() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        FakeIo io = new FakeIo("/ijpay/notify/main", tamperedAlipayBody(), Collections.<String, String>emptyMap());

        new IjpayHandler(io, Collections.singletonList(collector(received))).handle();

        assertEquals("失败状态码", 400, io.status);
        assertEquals("支付宝失败应答", "failure", io.response);
        assertTrue("验签失败不得分发", received.isEmpty());

        FakeIo nullBodyIo = new FakeIo("/ijpay/notify/main", null, Collections.<String, String>emptyMap());
        new IjpayHandler(nullBodyIo, Collections.singletonList(collector(received))).handle();
        assertEquals("空报文体状态码", 400, nullBodyIo.status);
        assertEquals("空报文体应答", "failure", nullBodyIo.response);
        assertTrue("空报文体不得分发", received.isEmpty());
    }

    /**
     * 回调闭环与验签门面共用同一验签核心：同一报文经两条入口得到同一事件字段。
     */
    @Test
    public void shouldShareVerifyCoreWithNotifyKit() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        String body = signedAlipayBody();
        IjpayNotify direct = IjpayNotifyKit.verifyAndParse("main", body, null);
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        FakeIo io = new FakeIo("/ijpay/notify/main", body, Collections.<String, String>emptyMap());

        new IjpayHandler(io, Collections.singletonList(collector(received))).handle();

        assertEquals(200, io.status);
        assertEquals(1, received.size());
        assertEquals(direct.channelName(), received.get(0).channelName());
        assertEquals(direct.type(), received.get(0).type());
        assertEquals(direct.outTradeNo(), received.get(0).outTradeNo());
        assertEquals(direct.tradeStatus(), received.get(0).tradeStatus());
        assertEquals(direct.amount(), received.get(0).amount());
        assertEquals(direct.body(), received.get(0).body());
    }

    /**
     * JSON 渠道（Stripe / PayPal）以 HTTP 状态码表达结果，应答体为空串。
     */
    @Test
    public void shouldReplyEmptyAckForJsonChannels() {
        plugin = IjpayTestEnv.start(IjpayTestProps.stripe("main"));
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        String payload = "{\"id\":\"evt_1\",\"type\":\"payment_intent.succeeded\",\"data\":{\"object\":"
                + "{\"id\":\"pi_1\",\"status\":\"succeeded\",\"amount\":100,"
                + "\"metadata\":{\"out_trade_no\":\"T1\"}}}}";
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Stripe-Signature",
                IjpayTestCrypto.stripeSignatureHeader(payload, IjpayTestProps.STRIPE_WEBHOOK_SECRET));
        FakeIo okIo = new FakeIo("/ijpay/notify/main", payload, headers);

        new IjpayHandler(okIo, Collections.singletonList(collector(received))).handle();

        assertEquals("Stripe 成功状态码", 200, okIo.status);
        assertEquals("Stripe 成功应答体为空串", "", okIo.response);
        assertEquals(1, received.size());
        assertEquals("T1", received.get(0).outTradeNo());

        FakeIo badIo = new FakeIo("/ijpay/notify/main", payload.replace("T1", "T2"), headers);
        new IjpayHandler(badIo, Collections.singletonList(collector(received))).handle();
        assertEquals("Stripe 失败状态码", 400, badIo.status);
        assertEquals("Stripe 失败应答体为空串", "", badIo.response);
        assertEquals("验签失败不得增加分发次数", 1, received.size());
    }

    /**
     * PayPal 回调：验签通过回 200 空串应答，失败回 400 空串应答且不分发。
     */
    @Test
    public void shouldReplyEmptyAckForPaypal() {
        plugin = IjpayTestEnv.start(IjpayTestProps.paypal("main"));
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        String body = "{\"id\":\"WH-1\",\"event_type\":\"PAYMENT.CAPTURE.COMPLETED\",\"resource\":"
                + "{\"id\":\"CAP-1\",\"status\":\"COMPLETED\",\"amount\":{\"value\":\"10.00\"}}}";
        Map<String, String> headers = paypalHeaders(body);
        FakeIo okIo = new FakeIo("/ijpay/notify/main", body, headers);

        new IjpayHandler(okIo, Collections.singletonList(collector(received))).handle();

        assertEquals(200, okIo.status);
        assertEquals("", okIo.response);
        assertEquals(1, received.size());
        assertEquals(IjpayNotify.Type.TRADE, received.get(0).type());

        Map<String, String> wrongHeaders = paypalHeaders(body.replace("CAP-1", "CAP-2"));
        FakeIo badIo = new FakeIo("/ijpay/notify/main", body, wrongHeaders);
        new IjpayHandler(badIo, Collections.singletonList(collector(received))).handle();
        assertEquals(400, badIo.status);
        assertEquals("", badIo.response);
        assertEquals(1, received.size());
    }

    /**
     * 路径非法（前缀不符、缺少通道名、路径为 null）一律回 400 失败应答且不分发。
     */
    @Test
    public void shouldReplyFailureForIllegalPath() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        String[] paths = {"/other/path", "/ijpay/notify/", null};

        for (String path : paths) {
            FakeIo io = new FakeIo(path, signedAlipayBody(), Collections.<String, String>emptyMap());
            new IjpayHandler(io, Collections.singletonList(collector(received))).handle();
            assertEquals("非法路径状态码：" + path, 400, io.status);
            assertEquals("非法路径应答：" + path, "failure", io.response);
        }
        assertTrue("非法路径不得分发", received.isEmpty());
    }

    /**
     * 监听器抛出模块统一异常时回 400 失败应答，不向容器外抛，后续监听器不再调用。
     */
    @Test
    public void shouldReplyFailureWhenListenerThrowsIjpayException() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        IjpayNotifyListener rejecting = new IjpayNotifyListener() {
            @Override
            public void onNotify(IjpayNotify notify) {
                throw new IjpayException("业务处理拒绝");
            }
        };
        FakeIo io = new FakeIo("/ijpay/notify/main", signedAlipayBody(), Collections.<String, String>emptyMap());

        new IjpayHandler(io, Arrays.asList(rejecting, collector(received))).handle();

        assertEquals("监听器拒绝状态码", 400, io.status);
        assertEquals("监听器拒绝应答", "failure", io.response);
        assertTrue("首个监听器抛出后不应继续分发", received.isEmpty());
    }

    /**
     * 监听器列表为 null 视为空表：验签通过仍回 200 成功应答；io 为 null 构造即拒绝。
     */
    @Test
    public void shouldAllowNullListenersAndRejectNullIo() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        FakeIo io = new FakeIo("/ijpay/notify/main", signedAlipayBody(), Collections.<String, String>emptyMap());

        new IjpayHandler(io, null).handle();

        assertEquals(200, io.status);
        assertEquals("success", io.response);
        assertThrows(IllegalArgumentException.class, () -> new IjpayHandler(null, null));
    }

    /**
     * 占位通道 wxpay：验签入口抛适配器未落地异常，被 Handler 转为 400 与空串应答（按类型选择应答）。
     */
    @Test
    public void shouldReplyEmptyAckForWxpayPlaceholder() {
        plugin = IjpayTestEnv.start(IjpayTestProps.wxpay("wx"));
        final List<IjpayNotify> received = new ArrayList<IjpayNotify>();
        FakeIo io = new FakeIo("/ijpay/notify/wx", "a=1", Collections.<String, String>emptyMap());

        new IjpayHandler(io, Collections.singletonList(collector(received))).handle();

        assertEquals("占位通道状态码", 400, io.status);
        assertEquals("占位通道应答体为空串", "", io.response);
        assertTrue("占位通道不得分发", received.isEmpty());
    }

    // ---------------------------------------------------------------- 辅助方法

    /**
     * 构造记录事件的监听器。
     *
     * @param received 事件收集列表
     * @return 监听器
     */
    private static IjpayNotifyListener collector(final List<IjpayNotify> received) {
        return new IjpayNotifyListener() {
            @Override
            public void onNotify(IjpayNotify notify) {
                received.add(notify);
            }
        };
    }

    /**
     * 构造并签名支付宝回调报文体。
     *
     * @return 表单报文体
     */
    private static String signedAlipayBody() {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("out_trade_no", "T2026010100001");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("total_amount", "0.01");
        IjpayTestCrypto.signNotify(params, IjpayTestCrypto.KEY_PAIR_OLD);
        return IjpayTestCrypto.formBody(params);
    }

    /**
     * 构造签名后又被篡改的支付宝回调报文体。
     *
     * @return 表单报文体
     */
    private static String tamperedAlipayBody() {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("out_trade_no", "T2026010100001");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("total_amount", "0.01");
        IjpayTestCrypto.signNotify(params, IjpayTestCrypto.KEY_PAIR_OLD);
        params.put("total_amount", "99.99");
        return IjpayTestCrypto.formBody(params);
    }

    /**
     * 构造 PayPal 回调请求头。
     *
     * @param body 原始报文
     * @return 请求头表
     */
    private static Map<String, String> paypalHeaders(String body) {
        String transmissionId = "tx-1";
        String transmissionTime = "2026-12-24T10:00:00Z";
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("PayPal-Transmission-Id", transmissionId);
        headers.put("paypal-transmission-time", transmissionTime);
        headers.put("PAYPAL-TRANSMISSION-SIG", IjpayTestCrypto.paypalSignature(body, transmissionId,
                transmissionTime, IjpayTestProps.PAYPAL_WEBHOOK_ID, IjpayTestCrypto.KEY_PAIR_OLD));
        return headers;
    }

    /**
     * 测试用传输桥接：保存请求路径、报文与请求头，并记录回复的状态码与应答体。
     */
    private static final class FakeIo implements IjpayIo {

        private final String path;

        private final String body;

        private final Map<String, String> headers;

        private final Map<String, String> params = new LinkedHashMap<String, String>();

        private int status;

        private String response;

        private FakeIo(String path, String body, Map<String, String> headers) {
            this.path = path;
            this.body = body;
            this.headers = headers;
        }

        @Override
        public String path() {
            return path;
        }

        @Override
        public String param(String name) {
            return params.get(name);
        }

        @Override
        public Map<String, String> params() {
            return params;
        }

        @Override
        public Map<String, String> headers() {
            return headers;
        }

        @Override
        public String body() {
            return body;
        }

        @Override
        public void reply(int status, String response) {
            this.status = status;
            this.response = response;
        }
    }
}
