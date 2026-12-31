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
import cn.aifei.log.LogFactory;
import cn.hg.aifei.ijpay.aifei.IjpayPlugin;
import cn.hg.aifei.ijpay.client.Alipay2Client;
import cn.hg.aifei.ijpay.client.Alipay3Client;
import cn.hg.aifei.ijpay.client.FuiyouClient;
import cn.hg.aifei.ijpay.client.JdpayClient;
import cn.hg.aifei.ijpay.client.PaypalClient;
import cn.hg.aifei.ijpay.client.QqClient;
import cn.hg.aifei.ijpay.client.StripeClient;
import cn.hg.aifei.ijpay.client.UnionpayClient;
import cn.hg.aifei.ijpay.client.XpayClient;
import cn.hg.aifei.ijpay.spi.IjpayNotify;
import cn.hg.aifei.ijpay.spi.IjpayNotifyListener;
import cn.hg.aifei.ijpay.support.IjpayTestEnv;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import cn.hg.aifei.ijpay.support.NoOpLogFactory;
import com.alipay.api.AlipayApiException;
import com.alipay.api.domain.AlipayTradePagePayModel;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.domain.AlipayTradeWapPayModel;
import com.alipay.api.response.AlipayTradePrecreateResponse;
import com.alipay.v3.ApiException;
import com.ijpay.core.IJPayHttpResponse;
import com.ijpay.fuiyou.enums.FuiYouApiEnum;
import com.ijpay.fuiyou.enums.FuiYouApiType;
import com.ijpay.xpay.PayUrl;
import com.ijpay.xpay.enums.WxPayUrlEnum;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;

/**
 * 公共契约：公共类型的方法集合与关键签名、通道类型与客户端接口绑定、跨通道类型不匹配、未落地占位通道与
 * 全部客户端方法的 null 入参提示。
 */
public class ClientContractTest {

    private AopFactory previousFactory;

    private LogFactory previousLogFactory;

    private IjpayPlugin plugin;

    /**
     * 每个用例前换入全新容器工厂与静默日志，并清空模块注册表。
     */
    @Before
    public void setUp() {
        previousFactory = IjpayTestEnv.replaceAopFactory();
        previousLogFactory = NoOpLogFactory.install();
        IjpayTestEnv.clear();
        plugin = null;
    }

    /**
     * 每个用例后停止插件、清空注册表并还原环境。
     */
    @After
    public void tearDown() {
        IjpayTestEnv.stopQuietly(plugin);
        IjpayTestEnv.clear();
        IjpayTestEnv.restoreAopFactory(previousFactory);
        NoOpLogFactory.restore(previousLogFactory);
    }

    // ---------------------------------------------------------------- 公共类型签名

    /**
     * 客户端接口均继承 {@link IjpayClient}，方法名集合精确匹配；关键透传方法的返回值与声明异常即原生类型。
     *
     * @throws Exception 反射失败
     */
    @Test
    public void shouldDeclareExactClientInterfaces() throws Exception {
        assertClientMethods(Alipay3Client.class, "pagePay", "precreate", "query", "refund");
        assertClientMethods(Alipay2Client.class, "pagePay", "precreate", "query", "refund", "wapPay");
        assertClientMethods(StripeClient.class, "create", "query", "refund");
        assertClientMethods(QqClient.class, "orderQuery", "orderRefund", "unifiedOrder");
        assertClientMethods(JdpayClient.class, "queryOrder", "refund", "uniOrder");
        assertClientMethods(UnionpayClient.class, "execution");
        assertClientMethods(FuiyouClient.class, "execution");
        assertClientMethods(XpayClient.class, "exePost");
        assertClientMethods(PaypalClient.class, "createOrder", "queryOrder", "refund");

        assertEquals(1, IjpayClient.class.getDeclaredMethods().length);
        assertEquals(String.class, IjpayClient.class.getDeclaredMethod("channelName").getReturnType());

        Method precreate3 = Alipay3Client.class.getMethod("precreate",
                com.alipay.v3.model.AlipayTradePrecreateModel.class);
        assertEquals(com.alipay.v3.model.AlipayTradePrecreateResponseModel.class, precreate3.getReturnType());
        assertThrowsType(ApiException.class, precreate3);
        Method pagePay3 = Alipay3Client.class.getMethod("pagePay", String.class, String.class, Map.class);
        assertEquals(String.class, pagePay3.getReturnType());
        assertThrowsType(ApiException.class, pagePay3);

        Method precreate2 = Alipay2Client.class.getMethod("precreate",
                com.alipay.api.domain.AlipayTradePrecreateModel.class, String.class);
        assertEquals(AlipayTradePrecreateResponse.class, precreate2.getReturnType());
        assertThrowsType(AlipayApiException.class, precreate2);
        Method wapPay = Alipay2Client.class.getMethod("wapPay",
                com.alipay.api.domain.AlipayTradeWapPayModel.class, String.class, String.class);
        assertEquals(String.class, wapPay.getReturnType());
        assertThrowsType(AlipayApiException.class, wapPay);

        Method create = StripeClient.class.getMethod("create", PaymentIntentCreateParams.class);
        assertEquals(PaymentIntent.class, create.getReturnType());
        assertThrowsType(StripeException.class, create);
        Method refund = StripeClient.class.getMethod("refund", RefundCreateParams.class);
        assertEquals(Refund.class, refund.getReturnType());
        assertThrowsType(StripeException.class, refund);

        assertEquals(IJPayHttpResponse.class,
                XpayClient.class.getMethod("exePost", String.class, PayUrl.class, Map.class).getReturnType());
        assertEquals(IJPayHttpResponse.class, PaypalClient.class.getMethod("createOrder", String.class).getReturnType());
        assertEquals(String.class,
                FuiyouClient.class.getMethod("execution", FuiYouApiEnum.class, Map.class).getReturnType());
    }

    /**
     * 门面、异常、回调事件与监听器的方法集合与继承关系精确匹配。
     *
     * @throws Exception 反射失败
     */
    @Test
    public void shouldDeclareExactRootAndSpiSurface() throws Exception {
        assertTrue(Modifier.isFinal(IjpayKit.class.getModifiers()));
        assertEquals(new LinkedHashSet<String>(Arrays.asList("use", "channels", "notifyUrl",
                "returnUrl")), methodNames(IjpayKit.class));
        for (Method method : IjpayKit.class.getDeclaredMethods()) {
            assertTrue("门面方法应为 public static：" + method.getName(),
                    Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()));
        }
        Method use = IjpayKit.class.getMethod("use", String.class, Class.class);
        assertEquals(IjpayClient.class, use.getReturnType());
        assertEquals(IjpayClient.class, IjpayKit.class.getMethod("use", Class.class).getReturnType());
        assertEquals(Set.class, IjpayKit.class.getMethod("channels").getReturnType());
        assertEquals(String.class, IjpayKit.class.getMethod("notifyUrl").getReturnType());
        assertEquals(String.class, IjpayKit.class.getMethod("returnUrl").getReturnType());

        assertTrue(Modifier.isFinal(IjpayNotifyKit.class.getModifiers()));
        assertEquals(new LinkedHashSet<String>(Arrays.asList("verify", "verifyAndParse")),
                methodNames(IjpayNotifyKit.class));
        assertEquals(boolean.class, IjpayNotifyKit.class.getMethod("verify", String.class, String.class,
                Map.class).getReturnType());
        assertEquals(IjpayNotify.class, IjpayNotifyKit.class.getMethod("verifyAndParse", String.class, String.class,
                Map.class).getReturnType());

        assertTrue(RuntimeException.class.isAssignableFrom(IjpayException.class));
        assertThrows("统一异常不设错误码方法", NoSuchMethodException.class, () -> IjpayException.class.getMethod("code"));
        assertNotNull(IjpayException.class.getConstructor(String.class));
        assertNotNull(IjpayException.class.getConstructor(String.class, Throwable.class));

        assertTrue(Modifier.isFinal(IjpayNotify.class.getModifiers()));
        assertEquals(new LinkedHashSet<String>(Arrays.asList("channelName", "type", "outTradeNo", "outRequestNo",
                "tradeStatus", "amount", "body", "params")), methodNames(IjpayNotify.class));
        assertEquals(IjpayNotify.Type.class, IjpayNotify.class.getDeclaredMethod("type").getReturnType());
        assertEquals(String.class, IjpayNotify.class.getDeclaredMethod("amount").getReturnType());
        assertEquals(Map.class, IjpayNotify.class.getDeclaredMethod("params").getReturnType());
        assertTrue(IjpayNotify.Type.class.isEnum());
        assertEquals(2, IjpayNotify.Type.class.getEnumConstants().length);

        assertEquals(new LinkedHashSet<String>(Arrays.asList("onNotify")), methodNames(IjpayNotifyListener.class));
        assertEquals(void.class, IjpayNotifyListener.class.getMethod("onNotify", IjpayNotify.class).getReturnType());
    }

    // ---------------------------------------------------------------- 通道绑定与不匹配

    /**
     * 十种通道按类型绑定客户端接口：九种落地类型取用成功且实例互不相同；传错接口类型报类型不匹配；
     * wxpay 取用报适配器未落地。
     */
    @Test
    public void shouldBindChannelTypesToClientInterfaces() {
        plugin = IjpayTestEnv.start(IjpayTestProps.allChannels());

        Set<IjpayClient> clients = new LinkedHashSet<IjpayClient>();
        clients.add(assertUse("alipay3", Alipay3Client.class, Alipay3Client.class));
        clients.add(assertUse("alipay2", Alipay2Client.class, Alipay2Client.class));
        clients.add(assertUse("qq", QqClient.class, QqClient.class));
        clients.add(assertUse("jdpay", JdpayClient.class, JdpayClient.class));
        clients.add(assertUse("unionpay", UnionpayClient.class, UnionpayClient.class));
        clients.add(assertUse("paypal", PaypalClient.class, PaypalClient.class));
        clients.add(assertUse("stripe", StripeClient.class, StripeClient.class));
        clients.add(assertUse("fuiou", FuiyouClient.class, FuiyouClient.class));
        clients.add(assertUse("xpay", XpayClient.class, XpayClient.class));
        assertEquals(9, clients.size());
        assertEquals("alipay3", IjpayKit.use(Alipay3Client.class).channelName());

        assertMismatch("alipay3", "alipay3", Alipay3Client.class, StripeClient.class);
        assertMismatch("alipay2", "alipay2", Alipay2Client.class, Alipay3Client.class);
        assertMismatch("qq", "qq", QqClient.class, XpayClient.class);
        assertMismatch("jdpay", "jdpay", JdpayClient.class, QqClient.class);
        assertMismatch("unionpay", "unionpay", UnionpayClient.class, FuiyouClient.class);
        assertMismatch("paypal", "paypal", PaypalClient.class, XpayClient.class);
        assertMismatch("stripe", "stripe", StripeClient.class, PaypalClient.class);
        assertMismatch("fuiou", "fuiou", FuiyouClient.class, UnionpayClient.class);
        assertMismatch("xpay", "xpay", XpayClient.class, JdpayClient.class);

        assertEquals("支付通道适配器未落地：wxpay（type=wxpay）",
                assertThrows(IjpayException.class, () -> IjpayKit.use("wxpay", Alipay3Client.class)).getMessage());
        assertEquals("支付通道适配器未落地：wxpay（type=wxpay）",
                assertThrows(IjpayException.class, () -> IjpayKit.use("wxpay", null)).getMessage());
        assertEquals("支付通道适配器未落地：wxpay（type=wxpay）",
                assertThrows(IjpayException.class, () -> IjpayKit.use("wxpay", IjpayClient.class)).getMessage());
    }

    // ---------------------------------------------------------------- null 入参契约

    /**
     * 全部落地通道的客户端方法对 null 入参抛模块统一异常，消息指出首个为空参数名。
     */
    @Test
    public void shouldRejectNullParametersOnAllClients() {
        plugin = IjpayTestEnv.start(IjpayTestProps.allChannels());
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("k", "v");

        Alipay3Client alipay3 = IjpayKit.use("alipay3", Alipay3Client.class);
        assertNullParam("model", () -> alipay3.precreate(null));
        assertNullParam("model", () -> alipay3.query(null));
        assertNullParam("model", () -> alipay3.refund(null));
        assertNullParam("apiMethod", () -> alipay3.pagePay(null, "POST", new LinkedHashMap<String, Object>()));
        assertNullParam("httpMethod", () -> alipay3.pagePay("m", null, new LinkedHashMap<String, Object>()));
        assertNullParam("bizParams", () -> alipay3.pagePay("m", "POST", null));

        Alipay2Client alipay2 = IjpayKit.use("alipay2", Alipay2Client.class);
        assertNullParam("model", () -> alipay2.precreate(null, "notify"));
        assertNullParam("notifyUrl", () -> alipay2.precreate(new AlipayTradePrecreateModel(), null));
        assertNullParam("model", () -> alipay2.query(null));
        assertNullParam("model", () -> alipay2.refund(null));
        assertNullParam("model", () -> alipay2.wapPay(null, "return", "notify"));
        assertNullParam("returnUrl", () -> alipay2.wapPay(new AlipayTradeWapPayModel(), null, "notify"));
        assertNullParam("notifyUrl", () -> alipay2.wapPay(new AlipayTradeWapPayModel(), "return", null));
        assertNullParam("model", () -> alipay2.pagePay(null, "return", "notify"));
        assertNullParam("returnUrl", () -> alipay2.pagePay(new AlipayTradePagePayModel(), null, "notify"));
        assertNullParam("notifyUrl", () -> alipay2.pagePay(new AlipayTradePagePayModel(), "return", null));

        StripeClient stripe = IjpayKit.use("stripe", StripeClient.class);
        assertNullParam("params", () -> stripe.create(null));
        assertNullParam("paymentIntentId", () -> stripe.query(null));
        assertNullParam("params", () -> stripe.refund(null));

        QqClient qq = IjpayKit.use("qq", QqClient.class);
        assertNullParam("params", () -> qq.unifiedOrder(null));
        assertNullParam("params", () -> qq.orderQuery(null));
        assertNullParam("params", () -> qq.orderRefund(null, "path", "pwd"));
        assertNullParam("certPath", () -> qq.orderRefund(params, null, "pwd"));
        assertNullParam("certPassword", () -> qq.orderRefund(params, "path", null));

        JdpayClient jdpay = IjpayKit.use("jdpay", JdpayClient.class);
        assertNullParam("reqXml", () -> jdpay.uniOrder(null));
        assertNullParam("reqXml", () -> jdpay.queryOrder(null));
        assertNullParam("reqXml", () -> jdpay.refund(null));

        UnionpayClient unionpay = IjpayKit.use("unionpay", UnionpayClient.class);
        assertNullParam("gatewayUrl", () -> unionpay.execution(null, params));
        assertNullParam("params", () -> unionpay.execution("gateway", null));

        FuiyouClient fuiyou = IjpayKit.use("fuiou", FuiyouClient.class);
        assertNullParam("api", () -> fuiyou.execution(null, params));
        assertNullParam("params", () -> fuiyou.execution(FuiYouApiType.UNIFIED_ORDER, null));

        XpayClient xpay = IjpayKit.use("xpay", XpayClient.class);
        PayUrl url = WxPayUrlEnum.NATIVE_PAY;
        assertNullParam("serverUrl", () -> xpay.exePost(null, url, params));
        assertNullParam("url", () -> xpay.exePost("server", null, params));
        assertNullParam("params", () -> xpay.exePost("server", url, null));

        PaypalClient paypal = IjpayKit.use("paypal", PaypalClient.class);
        assertNullParam("data", () -> paypal.createOrder(null));
        assertNullParam("orderId", () -> paypal.queryOrder(null));
        assertNullParam("captureId", () -> paypal.refund(null, "data"));
        assertNullParam("data", () -> paypal.refund("capture", null));
    }

    // ---------------------------------------------------------------- 辅助方法

    private static void assertClientMethods(Class<?> type, String... expected) {
        assertTrue("客户端接口应继承 IjpayClient：" + type.getName(), IjpayClient.class.isAssignableFrom(type));
        assertTrue("客户端类型应为接口：" + type.getName(), type.isInterface());
        assertEquals("客户端接口方法集合应精确匹配：" + type.getName(),
                new LinkedHashSet<String>(Arrays.asList(expected)), methodNames(type));
        for (Method method : type.getDeclaredMethods()) {
            assertTrue("接口方法应为 public abstract：" + method.getName(),
                    Modifier.isPublic(method.getModifiers()) && Modifier.isAbstract(method.getModifiers()));
        }
    }

    private static Set<String> methodNames(Class<?> type) {
        Set<String> names = new LinkedHashSet<String>();
        for (Method method : type.getDeclaredMethods()) {
            if (!method.isSynthetic() && !method.isBridge() && Modifier.isPublic(method.getModifiers())) {
                names.add(method.getName());
            }
        }
        return names;
    }

    private static void assertThrowsType(Class<? extends Throwable> expected, Method method) {
        assertEquals("声明异常应精确匹配：" + method.getName(), 1, method.getExceptionTypes().length);
        assertEquals(expected, method.getExceptionTypes()[0]);
    }

    private static <C extends IjpayClient> C assertUse(String name, Class<C> type, Class<?> expectedType) {
        C client = IjpayKit.use(name, type);
        assertNotNull(client);
        assertTrue(expectedType.isInstance(client));
        assertEquals("通道名应为 " + name, name, client.channelName());
        return client;
    }

    private static void assertMismatch(String name, String type, Class<?> actualType, Class<?> wrongType) {
        IjpayException error = assertThrows(IjpayException.class, () -> IjpayKit.use(name, castClass(wrongType)));
        assertEquals("支付通道类型不匹配：" + name + "（type=" + type + "），期望 " + actualType.getName(),
                error.getMessage());
    }

    @SuppressWarnings("unchecked")
    private static <C extends IjpayClient> Class<C> castClass(Class<?> type) {
        return (Class<C>) type;
    }

    private static void assertNullParam(String param, ThrowingRunnable action) {
        assertEquals("支付入参不能为 null：" + param,
                assertThrows(IjpayException.class, action).getMessage());
    }
}
