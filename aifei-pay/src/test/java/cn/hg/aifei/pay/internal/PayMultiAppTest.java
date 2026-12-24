/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.pay.PayException;
import cn.hg.aifei.pay.PayKit;
import cn.hg.aifei.pay.support.PayTestCrypto;
import cn.hg.aifei.pay.support.PayTestProps;
import com.alipay.v3.ApiClient;
import java.util.Properties;
import org.junit.Before;
import org.junit.Test;

/**
 * 多商户 / 多通道：{@code merchantId} 首参与通道 {@code pay.<name>.default-merchant-id} 的回退与匹配，
 * 不同通道的配置与内核实例互不串扰。
 */
public class PayMultiAppTest {

    /**
     * 主通道名 / 商户标识（沙箱）。
     */
    private static final String APP_A = PayTestProps.APP_MAIN;

    /**
     * 副通道名 / 商户标识（生产）。
     */
    private static final String APP_B = PayTestProps.APP_SUB;

    /**
     * 内核替身。
     */
    private PayKernelStub stub;

    /**
     * 两条通道在同一份配置源中各自解析。
     */
    private Properties properties;

    /**
     * 装配两条通道配置（A 沙箱 / B 生产）。
     */
    @Before
    public void setUp() {
        properties = PayTestProps.keyMode(APP_A);
        PayTestProps.addKeyChannel(properties, APP_B, "production",
                PayTestCrypto.PRIVATE_KEY_NEW, PayTestCrypto.PUBLIC_KEY_NEW);
        stub = new PayKernelStub();
    }

    /**
     * 两条通道各自使用对应配置，结果互不串扰。
     */
    @Test
    public void shouldResolveEachChannelIndependently() {
        new DefaultPayClient(PayTestProps.parse(properties, APP_A), stub)
                .precreate(APP_A, "T-A-0001", 1L, "订单A", PayTestProps.NOTIFY_URL);
        PayKernelStub.Call callA = stub.lastCall();
        new DefaultPayClient(PayTestProps.parse(properties, APP_B), stub)
                .precreate(APP_B, "T-B-0001", 2L, "订单B", PayTestProps.NOTIFY_URL);
        PayKernelStub.Call callB = stub.lastCall();

        assertEquals("A 的商户标识", APP_A, callA.app().appId());
        assertEquals("A 走沙箱网关", PayKit.GATEWAY_SANDBOX, callA.app().gatewayUrl());
        assertEquals("B 的商户标识", APP_B, callB.app().appId());
        assertEquals("B 走生产网关", PayKit.GATEWAY_PRODUCTION, callB.app().gatewayUrl());
        assertNotSame("两条通道应拿到不同的配置快照", callA.app(), callB.app());
    }

    /**
     * {@code merchantId} 为 {@code null} / 空白时回退通道默认商户。
     */
    @Test
    public void shouldFallbackToChannelMerchantWhenBlank() {
        DefaultPayClient client = new DefaultPayClient(PayTestProps.parse(properties, APP_A), stub);

        client.query(null, "T-A-0001");
        assertEquals("null 应回退通道商户", APP_A, stub.lastCall().app().appId());

        client.query("", "T-A-0002");
        assertEquals("空串应回退通道商户", APP_A, stub.lastCall().app().appId());

        client.query("   ", "T-A-0003");
        assertEquals("空白应回退通道商户", APP_A, stub.lastCall().app().appId());
    }

    /**
     * 显式传入的商户标识与通道配置一致时通过。
     */
    @Test
    public void shouldAcceptExplicitMerchantMatchingChannel() {
        DefaultPayClient client = new DefaultPayClient(PayTestProps.parse(properties, APP_B), stub);

        client.query(APP_B, "T-B-0001");

        assertEquals("显式商户标识应直接命中通道配置", APP_B, stub.lastCall().app().appId());
    }

    /**
     * 传入非该通道配置的商户标识 → 抛 {@link PayException}，消息含该商户标识。
     */
    @Test
    public void shouldThrowWhenMerchantNotConfigured() {
        DefaultPayClient client = new DefaultPayClient(PayTestProps.parse(properties, APP_A), stub);

        PayException e = assertThrows(PayException.class,
                () -> client.query("2021999999999999", "T-0001"));

        assertTrue("消息应含 merchantId：" + e.getMessage(), e.getMessage().contains("2021999999999999"));
        assertEquals("未知商户不应触达内核", 0, stub.callCount());
    }

    /**
     * 通道缺 {@code default-merchant-id} → 配置解析即失败，消息含该键名。
     */
    @Test
    public void shouldRejectConfigWithoutMerchantId() {
        Properties missing = PayTestProps.without(PayTestProps.keyMode(APP_A),
                PayTestProps.key(APP_A, "default-merchant-id"));

        PayException e = assertThrows(PayException.class, () -> PayTestProps.parse(missing));

        assertTrue("消息应含键名：" + e.getMessage(),
                e.getMessage().contains(PayTestProps.key(APP_A, "default-merchant-id")));
    }

    /**
     * 连续交替调用不同通道不会残留上一条通道的配置。
     */
    @Test
    public void shouldNotLeakChannelAcrossSequentialCalls() {
        DefaultPayClient clientA = new DefaultPayClient(PayTestProps.parse(properties, APP_A), stub);
        DefaultPayClient clientB = new DefaultPayClient(PayTestProps.parse(properties, APP_B), stub);

        clientA.query(APP_A, "T-A-0001");
        clientB.query(APP_B, "T-B-0001");
        clientA.query(APP_A, "T-A-0002");
        clientB.query(APP_B, "T-B-0002");

        assertEquals(4, stub.callCount());
        assertEquals(APP_A, stub.calls().get(0).app().appId());
        assertEquals(APP_B, stub.calls().get(1).app().appId());
        assertEquals(APP_A, stub.calls().get(2).app().appId());
        assertEquals(APP_B, stub.calls().get(3).app().appId());
        assertEquals("每次调用的订单号应对应各自通道",
                "T-B-0002", stub.calls().get(3).param("out_trade_no"));
    }

    /**
     * 每条通道拥有独立的 SDK 客户端实例，且网关与超时按各自配置注入并复用。
     */
    @Test
    public void shouldBuildIsolatedSdkClientPerChannel() {
        AliPayV3Clients clientsA = new AliPayV3Clients(PayTestProps.parse(properties, APP_A));
        AliPayV3Clients clientsB = new AliPayV3Clients(PayTestProps.parse(properties, APP_B));

        ApiClient clientA = clientsA.apiClient(APP_A);
        ApiClient clientB = clientsB.apiClient(APP_B);

        assertNotSame("不同通道必须使用不同客户端实例", clientA, clientB);
        assertSame("同一通道应复用缓存实例", clientA, clientsA.apiClient(APP_A));
        assertEquals("A 的网关", PayKit.GATEWAY_SANDBOX, clientA.getBasePath());
        assertEquals("B 的网关", PayKit.GATEWAY_PRODUCTION, clientB.getBasePath());
        assertEquals("A 的连接超时", 5000, clientA.getConnectTimeout());
        assertEquals("A 的读取超时", 15000, clientA.getReadTimeout());
    }

    /**
     * 页面下单接口实例同样按通道隔离（不得共用进程级默认客户端）。
     */
    @Test
    public void shouldBuildIsolatedPageApiPerChannel() {
        AliPayV3Clients clientsA = new AliPayV3Clients(PayTestProps.parse(properties, APP_A));
        AliPayV3Clients clientsB = new AliPayV3Clients(PayTestProps.parse(properties, APP_B));

        assertNotSame("不同通道的页面接口实例必须不同",
                clientsA.pageApi(APP_A), clientsB.pageApi(APP_B));
        assertSame("同一通道应复用页面接口实例", clientsA.pageApi(APP_A), clientsA.pageApi(APP_A));
    }
}
