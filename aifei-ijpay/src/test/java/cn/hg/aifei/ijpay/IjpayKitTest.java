/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.aifei.aop.AopFactory;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.ijpay.aifei.IjpayPlugin;
import cn.hg.aifei.ijpay.client.Alipay3Client;
import cn.hg.aifei.ijpay.client.QqClient;
import cn.hg.aifei.ijpay.client.StripeClient;
import cn.hg.aifei.ijpay.support.IjpayTestEnv;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import cn.hg.aifei.ijpay.support.NoOpLogFactory;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * 门面取用：按名取用、默认通道、通道清单、回调地址与各类取用校验错误消息。
 */
public class IjpayKitTest {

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

    /**
     * 同一通道多次取用返回同一实例，通道名与取用名一致。
     */
    @Test
    public void shouldUseChannelByNameAndReturnSameInstance() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));

        Alipay3Client first = IjpayKit.use("main", Alipay3Client.class);
        Alipay3Client second = IjpayKit.use("main", Alipay3Client.class);

        assertSame("同一通道多次取用应返回同一实例", first, second);
        assertEquals("main", first.channelName());
    }

    /**
     * 默认通道客户端与 pay.default-channel 一致；不同通道实例互不相同；清单精确等于已声明通道名。
     */
    @Test
    public void shouldReturnDefaultClientAndMatchDefaultChannel() {
        Properties properties = IjpayTestProps.fresh();
        IjpayTestProps.merge(properties, IjpayTestProps.alipay3Key("alpha"));
        IjpayTestProps.merge(properties, IjpayTestProps.alipay3Key("beta"));
        properties.setProperty("pay.default-channel", "beta");
        plugin = IjpayTestEnv.start(properties);

        Alipay3Client alpha = IjpayKit.use("alpha", Alipay3Client.class);
        Alipay3Client beta = IjpayKit.use("beta", Alipay3Client.class);
        Alipay3Client defaultClient = IjpayKit.defaultClient(Alipay3Client.class);

        assertNotSame("不同通道应各自持有独立实例", alpha, beta);
        assertEquals("alpha", alpha.channelName());
        assertEquals("beta", beta.channelName());
        assertSame("默认通道客户端应为 pay.default-channel 对应实例", beta, defaultClient);
        assertEquals("通道清单应精确等于已声明通道",
                new LinkedHashSet<String>(Arrays.asList("alpha", "beta")), IjpayKit.channels());
    }

    /**
     * 单通道未显式配置 pay.default-channel 时自动取该通道为默认通道。
     */
    @Test
    public void shouldAutoPickSingleChannelAsDefault() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("solo"));

        assertEquals("solo", IjpayKit.defaultClient(Alipay3Client.class).channelName());
        assertEquals("未配置回调地址时为空串", "", IjpayKit.notifyUrl());
        assertEquals("未配置回调地址时为空串", "", IjpayKit.returnUrl());
    }

    /**
     * 未装配或已停止时所有门面方法一律抛固定消息的模块异常。
     */
    @Test
    public void shouldRejectEverythingWhenNotStarted() {
        IjpayTestEnv.clear();

        assertEquals(NOT_STARTED,
                assertThrows(IjpayException.class, () -> IjpayKit.use("main", Alipay3Client.class)).getMessage());
        assertEquals(NOT_STARTED,
                assertThrows(IjpayException.class, () -> IjpayKit.defaultClient(Alipay3Client.class)).getMessage());
        assertEquals(NOT_STARTED, assertThrows(IjpayException.class, IjpayKit::channels).getMessage());
        assertEquals(NOT_STARTED, assertThrows(IjpayException.class, IjpayKit::notifyUrl).getMessage());
        assertEquals(NOT_STARTED, assertThrows(IjpayException.class, IjpayKit::returnUrl).getMessage());
    }

    /**
     * 停止后取用一律失败，通道清单与回调地址也不可读。
     */
    @Test
    public void shouldFailAfterStop() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        plugin.stop();

        assertEquals(NOT_STARTED,
                assertThrows(IjpayException.class, () -> IjpayKit.use("main", Alipay3Client.class)).getMessage());
        assertEquals(NOT_STARTED, assertThrows(IjpayException.class, IjpayKit::channels).getMessage());
        assertEquals(NOT_STARTED, assertThrows(IjpayException.class, IjpayKit::notifyUrl).getMessage());
    }

    /**
     * 未声明通道名取用失败，消息带通道名。
     */
    @Test
    public void shouldRejectUnknownChannel() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));

        IjpayException error = assertThrows(IjpayException.class,
                () -> IjpayKit.use("missing", Alipay3Client.class));

        assertEquals("支付通道不存在：missing", error.getMessage());
    }

    /**
     * clientType 为 null 时抛入参异常。
     */
    @Test
    public void shouldRejectNullClientType() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));

        assertEquals("支付入参不能为 null：clientType",
                assertThrows(IjpayException.class, () -> IjpayKit.use("main", null)).getMessage());
        assertEquals("支付入参不能为 null：clientType",
                assertThrows(IjpayException.class, () -> IjpayKit.defaultClient(null)).getMessage());
    }

    /**
     * 客户端接口与通道类型不匹配时抛类型不匹配异常，消息含通道名、类型与期望接口全限定名。
     */
    @Test
    public void shouldRejectClientTypeMismatch() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));

        IjpayException byName = assertThrows(IjpayException.class,
                () -> IjpayKit.use("main", StripeClient.class));
        assertEquals("支付通道类型不匹配：main（type=alipay3），期望 cn.hg.aifei.ijpay.client.Alipay3Client",
                byName.getMessage());
        IjpayException byDefault = assertThrows(IjpayException.class,
                () -> IjpayKit.defaultClient(QqClient.class));
        assertEquals("支付通道类型不匹配：main（type=alipay3），期望 cn.hg.aifei.ijpay.client.Alipay3Client",
                byDefault.getMessage());
    }

    /**
     * wxpay 占位通道可出现在 channels()，但取用任意客户端接口均抛适配器未落地异常。
     */
    @Test
    public void shouldRejectWxpayPlaceholderOnUse() {
        plugin = IjpayTestEnv.start(IjpayTestProps.wxpay("wx"));

        assertTrue("占位通道应出现在通道清单中", IjpayKit.channels().contains("wx"));
        IjpayException error = assertThrows(IjpayException.class,
                () -> IjpayKit.use("wx", Alipay3Client.class));
        assertEquals("支付通道适配器未落地：wx（type=wxpay）", error.getMessage());
        IjpayException defaultError = assertThrows(IjpayException.class,
                () -> IjpayKit.defaultClient(Alipay3Client.class));
        assertEquals("支付通道适配器未落地：wx（type=wxpay）", defaultError.getMessage());
    }

    /**
     * 通道清单为不可变集合。
     */
    @Test
    public void shouldReturnUnmodifiableChannels() {
        plugin = IjpayTestEnv.start(IjpayTestProps.alipay3Key("main"));
        Set<String> channels = IjpayKit.channels();

        assertThrows(UnsupportedOperationException.class, () -> channels.add("other"));
    }
}
