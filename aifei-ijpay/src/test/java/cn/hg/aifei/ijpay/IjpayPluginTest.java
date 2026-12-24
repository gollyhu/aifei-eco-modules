/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.aifei.aop.Aop;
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
import cn.hg.aifei.ijpay.support.IjpayTestEnv;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import cn.hg.aifei.ijpay.support.NoOpLogFactory;
import com.ijpay.paypal.PayPalApiConfigKit;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * 装配生命周期：十种类型装配、默认通道注入、非法配置启动失败与回滚、幂等启停。
 */
public class IjpayPluginTest {

    /**
     * 未装配或已停止的固定消息。
     */
    private static final String NOT_STARTED = "支付模块未装配或已停止";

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
     * 配置源为空时构造即拒绝。
     */
    @Test
    public void shouldRejectNullProp() {
        assertThrows(IllegalArgumentException.class, () -> new IjpayPlugin(null));
    }

    /**
     * 单通道装配：容器单例与门面默认客户端为同一实例，通道名、回调地址与通道清单均可读取。
     */
    @Test
    public void shouldAssembleSingleChannelAndRegisterDefaultSingleton() {
        Properties properties = IjpayTestProps.withCallbacks(IjpayTestProps.alipay3Key("main"));
        plugin = new IjpayPlugin(IjpayTestEnv.prop(properties));
        plugin.start();

        IjpayClient injected = Aop.get(IjpayClient.class);
        Alipay3Client client = IjpayKit.defaultClient(Alipay3Client.class);
        assertNotNull("@Inject IjpayClient 不应为空", injected);
        assertSame("门面与容器应返回同一实例", injected, client);
        assertEquals("通道名应为 pay.<name> 的 name", "main", client.channelName());
        assertEquals("通道清单", new LinkedHashSet<String>(Arrays.asList("main")), IjpayKit.channels());
        assertEquals("全局异步回调地址", IjpayTestProps.NOTIFY_URL, IjpayKit.notifyUrl());
        assertEquals("全局同步跳转地址", IjpayTestProps.RETURN_URL, IjpayKit.returnUrl());
    }

    /**
     * 十种类型各声明一个通道时全部装配成功（含占位通道 wxpay），且九种落地类型取用实例互不相同。
     */
    @Test
    public void shouldAssembleAllTenChannelTypes() {
        plugin = IjpayTestEnv.start(IjpayTestProps.allChannels());

        Set<String> expected = new LinkedHashSet<String>(Arrays.asList(
                "alipay3", "alipay2", "wxpay", "qq", "jdpay", "unionpay", "paypal", "stripe", "fuiou", "xpay"));
        assertEquals("十种类型应全部装配", expected, IjpayKit.channels());

        Set<IjpayClient> clients = new LinkedHashSet<IjpayClient>();
        clients.add(IjpayKit.use("alipay3", Alipay3Client.class));
        clients.add(IjpayKit.use("alipay2", Alipay2Client.class));
        clients.add(IjpayKit.use("qq", QqClient.class));
        clients.add(IjpayKit.use("jdpay", JdpayClient.class));
        clients.add(IjpayKit.use("unionpay", UnionpayClient.class));
        clients.add(IjpayKit.use("paypal", PaypalClient.class));
        clients.add(IjpayKit.use("stripe", StripeClient.class));
        clients.add(IjpayKit.use("fuiou", FuiyouClient.class));
        clients.add(IjpayKit.use("xpay", XpayClient.class));
        assertEquals("九个落地通道应各有一个独立客户端实例", 9, clients.size());
        for (IjpayClient client : clients) {
            assertNotNull("客户端通道名不应为空", client.channelName());
        }
        assertEquals("默认通道为 alipay3", "alipay3", IjpayKit.defaultClient(Alipay3Client.class).channelName());
    }

    /**
     * 非法类型启动失败，消息带键名并列出全部合法值，且不留半装配态。
     */
    @Test
    public void shouldRejectInvalidTypeWithLegalValues() {
        Properties properties = IjpayTestProps.fresh();
        properties.setProperty("pay.main.type", "alipay");
        properties.setProperty("pay.main.default-merchant-id", IjpayTestProps.APP_MAIN);
        plugin = new IjpayPlugin(IjpayTestEnv.prop(properties));

        IjpayException error = assertThrows(IjpayException.class, plugin::start);

        assertEquals("支付配置非法：pay.main.type=alipay，合法值："
                        + "alipay3|alipay2|wxpay|qq|jdpay|unionpay|paypal|stripe|fuiou|xpay",
                error.getMessage());
        IjpayException notStarted = assertThrows(IjpayException.class, IjpayKit::channels);
        assertEquals(NOT_STARTED, notStarted.getMessage());
    }

    /**
     * 必填项缺失启动失败：消息含完整键名，此后任意取用均失败（无半装配态）。
     */
    @Test
    public void shouldFailFastOnMissingKeyWithoutHalfState() {
        Properties properties = IjpayTestProps.alipay3Key("main");
        IjpayTestProps.without(properties, IjpayTestProps.key("main", "env"));
        plugin = new IjpayPlugin(IjpayTestEnv.prop(properties));

        IjpayException error = assertThrows(IjpayException.class, plugin::start);

        assertEquals("支付配置缺失：pay.main.env", error.getMessage());
        IjpayException notStarted = assertThrows(IjpayException.class,
                () -> IjpayKit.use("main", Alipay3Client.class));
        assertEquals(NOT_STARTED, notStarted.getMessage());
        IjpayException defaultNotStarted = assertThrows(IjpayException.class,
                () -> IjpayKit.defaultClient(Alipay3Client.class));
        assertEquals(NOT_STARTED, defaultNotStarted.getMessage());
    }

    /**
     * 多通道中后一个装配失败时回滚已注册的 PayPal 配置并清空注册表。
     */
    @Test
    public void shouldUnregisterPaypalWhenLaterChannelFails() {
        Properties properties = IjpayTestProps.fresh();
        IjpayTestProps.merge(properties, IjpayTestProps.paypal("apay"));
        IjpayTestProps.merge(properties, IjpayTestProps.qq("bpay"));
        IjpayTestProps.without(properties, IjpayTestProps.key("bpay", "partner-key"));
        properties.setProperty("pay.default-channel", "apay");
        plugin = new IjpayPlugin(IjpayTestEnv.prop(properties));

        IjpayException error = assertThrows(IjpayException.class, plugin::start);

        assertEquals("支付配置缺失：pay.bpay.partner-key", error.getMessage());
        assertThrows("失败回滚应注销已注册的 PayPal 配置", IllegalStateException.class,
                () -> PayPalApiConfigKit.getApiConfig(IjpayTestProps.APP_MAIN));
        IjpayException notStarted = assertThrows(IjpayException.class,
                () -> IjpayKit.use("apay", PaypalClient.class));
        assertEquals(NOT_STARTED, notStarted.getMessage());
    }

    /**
     * 重复 start 与重复 stop 幂等；stop 后取用一律失败，已持有的客户端仍返回原通道名。
     */
    @Test
    public void shouldBeIdempotentOnStartAndStop() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        Alipay3Client before = IjpayKit.defaultClient(Alipay3Client.class);
        plugin.start();

        assertSame("重复 start 不改变默认客户端", before, IjpayKit.defaultClient(Alipay3Client.class));

        plugin.stop();
        plugin.stop();

        assertEquals("已持有实例仍返回原通道名", "main", before.channelName());
        IjpayException notStarted = assertThrows(IjpayException.class,
                () -> IjpayKit.defaultClient(Alipay3Client.class));
        assertEquals(NOT_STARTED, notStarted.getMessage());
        IjpayException channels = assertThrows(IjpayException.class, IjpayKit::channels);
        assertEquals(NOT_STARTED, channels.getMessage());
    }

    /**
     * 公钥证书模式装配：应用证书、根证书与验签证书均可解析，客户端可注入。
     */
    @Test
    public void shouldAssembleCertificateModeChannels() {
        Properties properties = IjpayTestProps.fresh();
        IjpayTestProps.merge(properties, IjpayTestProps.alipay3Cert("main"));
        plugin = IjpayTestEnv.start(properties);

        Alipay3Client client = IjpayKit.defaultClient(Alipay3Client.class);
        assertNotNull("证书模式装配后应可取得客户端", client);
        assertEquals("main", client.channelName());
    }

    /**
     * 支付宝 V2 通道装配：显式客户端可构建且可注入。
     */
    @Test
    public void shouldAssembleAlipay2Channel() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay2Key("main"));

        Alipay2Client client = IjpayKit.defaultClient(Alipay2Client.class);
        assertNotNull("V2 通道装配后应可取得客户端", client);
        assertEquals("main", client.channelName());
    }

    /**
     * 多通道未配置 pay.default-channel 时启动失败。
     */
    @Test
    public void shouldRequireDefaultChannelForMultipleChannels() {
        Properties properties = IjpayTestProps.fresh();
        IjpayTestProps.merge(properties, IjpayTestProps.alipay3Key("first"));
        IjpayTestProps.merge(properties, IjpayTestProps.alipay3Key("second"));
        plugin = new IjpayPlugin(IjpayTestEnv.prop(properties));

        IjpayException error = assertThrows(IjpayException.class, plugin::start);

        assertEquals("支付配置缺失：pay.default-channel", error.getMessage());
    }

    /**
     * pay.default-channel 指向未声明通道时启动失败。
     */
    @Test
    public void shouldRejectUnknownDefaultChannel() {
        Properties properties = IjpayTestProps.alipay3Key("main");
        properties.setProperty("pay.default-channel", "missing");
        plugin = new IjpayPlugin(IjpayTestEnv.prop(properties));

        IjpayException error = assertThrows(IjpayException.class, plugin::start);

        assertEquals("支付默认通道未登记：missing", error.getMessage());
    }

    /**
     * 未声明任何通道时启动失败，消息提示 type 键。
     */
    @Test
    public void shouldRejectZeroChannels() {
        plugin = new IjpayPlugin(IjpayTestEnv.prop(IjpayTestProps.fresh()));

        IjpayException error = assertThrows(IjpayException.class, plugin::start);

        assertEquals("支付配置缺失：pay.<name>.type", error.getMessage());
        IjpayException notStarted = assertThrows(IjpayException.class, IjpayKit::channels);
        assertEquals(NOT_STARTED, notStarted.getMessage());
    }
}
