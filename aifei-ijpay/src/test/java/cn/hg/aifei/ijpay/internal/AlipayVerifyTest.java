/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.ijpay.internal.channels.Alipay2Channel;
import cn.hg.aifei.ijpay.internal.channels.Alipay3Channel;
import cn.hg.aifei.ijpay.support.IjpayTestCrypto;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.Test;

/**
 * 支付宝 V3 / V2 验签：公钥与证书两种模式、凭据轮换、证书序列号匹配、入参不变与重复调用稳定、
 * 多通道交替与并发零串扰、非法签名形态判定失败。
 */
public class AlipayVerifyTest {

    private static final String CHANNEL = "main";

    // ---------------------------------------------------------------- V3 公钥模式

    /**
     * V3 公钥模式：合法签名通过；篡改、缺签名、签名类型不受支持、凭据不匹配均为失败；签名类型大小写不敏感。
     */
    @Test
    public void shouldVerifyAlipay3KeyModeSignature() {
        Alipay3Channel channel = alipay3(IjpayTestProps.alipay3Key(CHANNEL));

        assertTrue("合法签名应通过", channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));

        Map<String, String> tampered = baseParams();
        tampered.put("out_trade_no", "T2026010100001");
        tampered.put("total_amount", "0.01");
        IjpayTestCrypto.signNotify(tampered, IjpayTestCrypto.KEY_PAIR_OLD);
        tampered.put("total_amount", "99.99");
        assertFalse("篡改报文应失败", channel.verify(IjpayTestCrypto.formBody(tampered), null));

        Map<String, String> missingSign = baseParams();
        assertFalse("缺签名应失败", channel.verify(IjpayTestCrypto.formBody(missingSign), null));

        Map<String, String> wrongSignType = baseParams();
        IjpayTestCrypto.signNotify(wrongSignType, IjpayTestCrypto.KEY_PAIR_OLD);
        wrongSignType.put("sign_type", "RSA");
        assertFalse("签名类型不受支持应失败", channel.verify(IjpayTestCrypto.formBody(wrongSignType), null));

        Map<String, String> lowerSignType = baseParams();
        IjpayTestCrypto.signNotify(lowerSignType, IjpayTestCrypto.KEY_PAIR_OLD);
        lowerSignType.put("sign_type", "rsa2");
        assertTrue("签名类型大小写不敏感", channel.verify(IjpayTestCrypto.formBody(lowerSignType), null));

        assertFalse("凭据不匹配应失败",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, null), null));
        assertFalse("空白报文按验签失败处理", channel.verify("   ", Collections.<String, String>emptyMap()));
    }

    /**
     * V3 证书模式：报文带相同序列号通过，带未知序列号失败，未带序列号且只有一张证书时可用该证书。
     */
    @Test
    public void shouldVerifyAlipay3CertModeWithCertSn() {
        Alipay3Channel channel = alipay3(IjpayTestProps.alipay3Cert(CHANNEL));
        String certSn = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_OLD);

        assertTrue("证书序列号匹配且签名合法应通过",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, certSn), null));
        assertFalse("证书序列号不匹配应失败",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, IjpayTestCrypto.UNKNOWN_CERT_SN), null));
        assertTrue("只有一张证书时未带序列号可用该证书",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));
        assertFalse("证书模式下签名不合法应失败",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, certSn), null));
    }

    /**
     * 凭据轮换：两组公钥并存时各自签名的报文均通过；移除新凭据后，新凭据签名的报文失败、旧凭据仍通过。
     */
    @Test
    public void shouldRotateVerifyKeysAndFailAfterRemoval() {
        Properties rotated = IjpayTestProps.with(IjpayTestProps.alipay3Key(CHANNEL),
                "pay.main.verify.1.type", "key",
                "pay.main.verify.1.value", IjpayTestCrypto.PUBLIC_KEY_NEW);
        Alipay3Channel rotatedChannel = alipay3(rotated);

        assertTrue("旧凭据签名应通过",
                rotatedChannel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));
        assertTrue("新凭据签名应通过",
                rotatedChannel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, null), null));

        Alipay3Channel oldOnly = alipay3(IjpayTestProps.alipay3Key(CHANNEL));
        assertTrue("旧凭据仍应通过", oldOnly.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));
        assertFalse("移除新凭据后其签名报文应失败",
                oldOnly.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, null), null));
    }

    /**
     * 单组凭据校验异常只淘汰该组，不中断后续轮换凭据。
     */
    @Test
    public void shouldContinueRotationWhenOneCredentialFails() {
        Properties properties = IjpayTestProps.with(IjpayTestProps.alipay3Key(CHANNEL),
                "pay.main.verify.0.value", "not-a-valid-public-key",
                "pay.main.verify.1.type", "key",
                "pay.main.verify.1.value", IjpayTestCrypto.PUBLIC_KEY_OLD);
        Alipay3Channel channel = alipay3(properties);

        assertTrue("首组凭据异常后应继续尝试下一组",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));
    }

    /**
     * 多张证书且未带序列号时不猜测凭据（两张证书签名的报文均失败）；带匹配序列号时各自通过。
     */
    @Test
    public void shouldNotGuessWhenMultipleCertsWithoutCertSn() {
        Properties properties = IjpayTestProps.with(IjpayTestProps.alipay3Cert(CHANNEL),
                "pay.main.verify.1.type", "cert",
                "pay.main.verify.1.value", IjpayTestCrypto.CERT_NEW);
        Alipay3Channel channel = alipay3(properties);
        String oldSn = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_OLD);
        String newSn = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_NEW);

        assertFalse("多证书未带序列号不得任选一张通过",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));
        assertFalse("多证书未带序列号不得任选一张通过",
                channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, null), null));
        assertTrue(channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, oldSn), null));
        assertTrue(channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, newSn), null));
        assertFalse(channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, newSn), null));
        assertFalse(channel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, IjpayTestCrypto.UNKNOWN_CERT_SN), null));
    }

    // ---------------------------------------------------------------- V2

    /**
     * V2 公钥模式与证书模式：验签委托 V2 原生实现，轮换与序列号规则与 V3 一致。
     */
    @Test
    public void shouldVerifyAlipay2KeyAndCertModes() {
        Alipay2Channel keyChannel = alipay2(IjpayTestProps.alipay2Key(CHANNEL));
        assertTrue("V2 公钥模式合法签名应通过",
                keyChannel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null), null));
        assertFalse("V2 公钥模式凭据不匹配应失败",
                keyChannel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_NEW, null), null));

        Properties certProperties = IjpayTestProps.alipay3Cert(CHANNEL);
        certProperties.setProperty("pay.main.type", "alipay2");
        Alipay2Channel certChannel = alipay2(certProperties);
        String certSn = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_OLD);
        assertTrue("V2 证书模式合法签名应通过",
                certChannel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, certSn), null));
        assertFalse("V2 证书模式未知序列号应失败",
                certChannel.verify(signedBody(IjpayTestCrypto.KEY_PAIR_OLD, IjpayTestCrypto.UNKNOWN_CERT_SN), null));
    }

    // ---------------------------------------------------------------- 不变量与隔离

    /**
     * 入参报文头不被修改；同一入参连续多次调用结果恒等（成功与失败均稳定）。
     */
    @Test
    public void shouldNotModifyInputAndKeepResultsStable() {
        Alipay3Channel channel = alipay3(IjpayTestProps.alipay3Key(CHANNEL));
        String validBody = signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null);
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("X-Trace-Id", "trace-1");
        headers.put("Content-Type", "application/x-www-form-urlencoded");
        Map<String, String> headersSnapshot = new LinkedHashMap<String, String>(headers);

        for (int i = 0; i < 5; i++) {
            assertTrue("重复调用结果应恒等", channel.verify(validBody, headers));
        }
        assertEquals("报文头不得被修改", headersSnapshot, headers);

        Map<String, String> tampered = baseParams();
        IjpayTestCrypto.signNotify(tampered, IjpayTestCrypto.KEY_PAIR_OLD);
        tampered.put("total_amount", "1.00");
        String tamperedBody = IjpayTestCrypto.formBody(tampered);
        for (int i = 0; i < 3; i++) {
            assertFalse("失败结果重复调用应恒等", channel.verify(tamperedBody, headers));
        }
    }

    /**
     * 多通道各自持独立凭据：同一线程交替调用与多线程并发调用均只使用自身通道配置，互不串扰。
     *
     * @throws Exception 线程执行失败
     */
    @Test
    public void shouldIsolateMultipleChannelsSequentiallyAndConcurrently() throws Exception {
        final Alipay3Channel oldChannel = alipay3(IjpayTestProps.alipay3Key(CHANNEL));
        final Alipay3Channel newChannel = alipay3(IjpayTestProps.with(IjpayTestProps.alipay3Key(CHANNEL),
                "pay.main.verify.0.value", IjpayTestCrypto.PUBLIC_KEY_NEW));
        final String oldBody = signedBody(IjpayTestCrypto.KEY_PAIR_OLD, null);
        final String newBody = signedBody(IjpayTestCrypto.KEY_PAIR_NEW, null);

        for (int i = 0; i < 5; i++) {
            assertTrue(oldChannel.verify(oldBody, null));
            assertFalse(oldChannel.verify(newBody, null));
            assertTrue(newChannel.verify(newBody, null));
            assertFalse(newChannel.verify(oldBody, null));
        }

        final List<String> failures = Collections.synchronizedList(new ArrayList<String>());
        Thread oldWorker = new Thread(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < 40; i++) {
                    if (!oldChannel.verify(oldBody, null)) {
                        failures.add("old-own-" + i);
                    }
                    if (oldChannel.verify(newBody, null)) {
                        failures.add("old-cross-" + i);
                    }
                }
            }
        });
        Thread newWorker = new Thread(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < 40; i++) {
                    if (!newChannel.verify(newBody, null)) {
                        failures.add("new-own-" + i);
                    }
                    if (newChannel.verify(oldBody, null)) {
                        failures.add("new-cross-" + i);
                    }
                }
            }
        });
        oldWorker.start();
        newWorker.start();
        oldWorker.join();
        newWorker.join();

        assertTrue("并发交替调用不得串扰，失败项：" + failures, failures.isEmpty());
    }

    // ---------------------------------------------------------------- 辅助方法

    /**
     * 构造 V3 通道实例。
     *
     * @param properties 配置源
     * @return 通道实例
     */
    private static Alipay3Channel alipay3(Properties properties) {
        return new Alipay3Channel(CHANNEL, parseAlipay(properties, "alipay3"));
    }

    /**
     * 构造 V2 通道实例。
     *
     * @param properties 配置源
     * @return 通道实例
     */
    private static Alipay2Channel alipay2(Properties properties) {
        return new Alipay2Channel(CHANNEL, parseAlipay(properties, "alipay2"));
    }

    /**
     * 解析支付宝通道配置。
     *
     * @param properties 配置源
     * @param type       通道类型
     * @return 配置快照
     */
    private static AlipayChannelConfig parseAlipay(Properties properties, String type) {
        String merchantId = properties.getProperty(IjpayTestProps.key(CHANNEL, "default-merchant-id"));
        return AlipayChannelConfig.parse(properties, IjpayConfig.parse(properties), CHANNEL, type, merchantId);
    }

    /**
     * 构造基础回调参数。
     *
     * @return 新的参数表
     */
    private static Map<String, String> baseParams() {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("notify_id", "notify-0001");
        params.put("notify_time", "2026-12-24 10:00:00");
        params.put("out_trade_no", "T2026010100001");
        params.put("trade_no", "202601010000000001");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("total_amount", "0.01");
        return params;
    }

    /**
     * 构造签名后的表单报文体。
     *
     * @param keyPair 签名侧密钥对
     * @param certSn  支付宝公钥证书序列号，可为 {@code null}
     * @return 表单报文体
     */
    private static String signedBody(java.security.KeyPair keyPair, String certSn) {
        Map<String, String> params = baseParams();
        if (certSn != null) {
            params.put("alipay_cert_sn", certSn);
        }
        IjpayTestCrypto.signNotify(params, keyPair);
        return IjpayTestCrypto.formBody(params);
    }
}
