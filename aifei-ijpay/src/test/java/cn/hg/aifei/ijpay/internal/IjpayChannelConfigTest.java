/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.ijpay.IjpayException;
import cn.hg.aifei.ijpay.support.IjpayTestCrypto;
import cn.hg.aifei.ijpay.support.IjpayTestProps;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 配置模型与凭据：全局键、通道推导与必填校验、支付宝通道键校验、凭据文本读取、候选验签凭据选择、
 * 证书序列号计算与脱敏。
 */
public class IjpayChannelConfigTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    // ---------------------------------------------------------------- 全局配置

    /**
     * 配置源为空时全局解析失败。
     */
    @Test
    public void shouldRejectNullGlobalSource() {
        assertEquals("支付配置源不能为 null",
                assertThrows(IjpayException.class, () -> IjpayConfig.parse(null)).getMessage());
    }

    /**
     * 全局键默认值与自定义值、空白裁剪。
     */
    @Test
    public void shouldParseGlobalDefaultsAndCustomValues() {
        IjpayConfig defaults = IjpayConfig.parse(IjpayTestProps.fresh());
        assertEquals(5000, defaults.connectTimeout());
        assertEquals(15000, defaults.readTimeout());
        assertEquals("", defaults.notifyUrl());
        assertEquals("", defaults.returnUrl());

        Properties properties = IjpayTestProps.with(IjpayTestProps.fresh(),
                "pay.connect-timeout", "3000",
                "pay.read-timeout", "8000",
                "pay.notify-url", " " + IjpayTestProps.NOTIFY_URL + " ",
                "pay.return-url", IjpayTestProps.RETURN_URL);
        IjpayConfig custom = IjpayConfig.parse(properties);
        assertEquals(3000, custom.connectTimeout());
        assertEquals(8000, custom.readTimeout());
        assertEquals(IjpayTestProps.NOTIFY_URL, custom.notifyUrl());
        assertEquals(IjpayTestProps.RETURN_URL, custom.returnUrl());
    }

    /**
     * 超时不是正整数时解析失败并指出键名。
     */
    @Test
    public void shouldRejectNonPositiveTimeout() {
        assertEquals("支付配置非法：pay.connect-timeout=abc，必须为正整数（毫秒）",
                assertThrows(IjpayException.class,
                        () -> IjpayConfig.parse(IjpayTestProps.with(IjpayTestProps.fresh(),
                                "pay.connect-timeout", "abc"))).getMessage());
        assertEquals("支付配置非法：pay.read-timeout=0，必须为正整数（毫秒）",
                assertThrows(IjpayException.class,
                        () -> IjpayConfig.parse(IjpayTestProps.with(IjpayTestProps.fresh(),
                                "pay.read-timeout", "0"))).getMessage());
        assertEquals("支付配置非法：pay.read-timeout=-5，必须为正整数（毫秒）",
                assertThrows(IjpayException.class,
                        () -> IjpayConfig.parse(IjpayTestProps.with(IjpayTestProps.fresh(),
                                "pay.read-timeout", "-5"))).getMessage());
    }

    // ---------------------------------------------------------------- 通道清单与默认通道

    /**
     * 从 pay.<name>.type 推导通道清单：类型校验、商户标识必填、忽略带点号的名称。
     */
    @Test
    public void shouldLoadChannelSpecsAndValidateTypeAndMerchantId() {
        assertEquals("支付配置源不能为 null",
                assertThrows(IjpayException.class, () -> IjpayChannelConfigLoader.load(null)).getMessage());
        assertEquals("支付配置缺失：pay.<name>.type",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.load(IjpayTestProps.fresh())).getMessage());

        IjpayException invalidType = assertThrows(IjpayException.class,
                () -> IjpayChannelConfigLoader.load(IjpayTestProps.with(IjpayTestProps.fresh(),
                        "pay.main.type", "alipay", "pay.main.default-merchant-id", IjpayTestProps.APP_MAIN)));
        assertEquals("支付配置非法：pay.main.type=alipay，合法值："
                + "alipay3|alipay2|wxpay|qq|jdpay|unionpay|paypal|stripe|fuiou|xpay", invalidType.getMessage());

        assertEquals("支付配置缺失：pay.main.default-merchant-id",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.load(IjpayTestProps.with(IjpayTestProps.fresh(),
                                "pay.main.type", "wxpay"))).getMessage());

        Properties properties = IjpayTestProps.with(IjpayTestProps.fresh(),
                "pay.beta.type", "WXPAY",
                "pay.beta.default-merchant-id", IjpayTestProps.APP_SUB,
                "pay.beta.ignored.key", "x",
                "pay.alpha.type", "stripe",
                "pay.alpha.default-merchant-id", IjpayTestProps.APP_MAIN);
        List<IjpayChannelConfigLoader.ChannelSpec> specs = IjpayChannelConfigLoader.load(properties);
        assertEquals(2, specs.size());
        assertEquals("alpha", specs.get(0).name());
        assertEquals("stripe", specs.get(0).type());
        assertEquals(IjpayTestProps.APP_MAIN, specs.get(0).merchantId());
        assertEquals("beta", specs.get(1).name());
        assertEquals("wxpay", specs.get(1).type());
        assertEquals(IjpayTestProps.APP_SUB, specs.get(1).merchantId());
    }

    /**
     * 默认通道：单通道自动取该通道；多通道必须显式配置；显式值必须指向已声明通道。
     */
    @Test
    public void shouldDetermineDefaultChannel() {
        Properties single = IjpayTestProps.alipay3Key("solo");
        List<IjpayChannelConfigLoader.ChannelSpec> singleSpecs = IjpayChannelConfigLoader.load(single);
        assertEquals("solo", IjpayChannelConfigLoader.defaultChannel(single, singleSpecs));

        Properties multiple = IjpayTestProps.fresh();
        IjpayTestProps.merge(multiple, IjpayTestProps.alipay3Key("first"));
        IjpayTestProps.merge(multiple, IjpayTestProps.alipay3Key("second"));
        List<IjpayChannelConfigLoader.ChannelSpec> multiSpecs = IjpayChannelConfigLoader.load(multiple);
        assertEquals("支付配置缺失：pay.default-channel",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.defaultChannel(multiple, multiSpecs)).getMessage());

        multiple.setProperty("pay.default-channel", " second ");
        assertEquals("second", IjpayChannelConfigLoader.defaultChannel(multiple, multiSpecs));

        multiple.setProperty("pay.default-channel", "ghost");
        assertEquals("支付默认通道未登记：ghost",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.defaultChannel(multiple, multiSpecs)).getMessage());
    }

    // ---------------------------------------------------------------- 非支付宝通道快照

    /**
     * 通道快照保留通道名、类型与商户标识；缺失值返回 null 并回落默认值；require 缺失时报完整键名。
     */
    @Test
    public void shouldBuildChannelSnapshot() {
        Properties properties = IjpayTestProps.unionpay("main");
        IjpayChannelConfig config = IjpayChannelConfigLoader.loadChannel(properties, "main", "unionpay",
                IjpayTestProps.APP_MAIN);

        assertEquals("main", config.channelName());
        assertEquals("unionpay", config.type());
        assertEquals(IjpayTestProps.APP_MAIN, config.merchantId());
        assertEquals(IjpayTestProps.UNIONPAY_KEY, config.value("api-key"));
        assertEquals(IjpayTestProps.UNIONPAY_KEY, config.require("api-key"));
        assertNull("缺失键返回 null", config.value("missing"));
        assertEquals("fallback", config.value("missing", "fallback"));
        assertEquals("支付配置缺失：pay.main.missing",
                assertThrows(IjpayException.class, () -> config.require("missing")).getMessage());

        Properties blank = IjpayTestProps.with(IjpayTestProps.unionpay("main"),
                "pay.main.api-key", "   ");
        assertEquals("空白凭据值按缺失键处理", "支付配置缺失：pay.main.api-key",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.loadChannel(blank, "main", "unionpay",
                                IjpayTestProps.APP_MAIN)).getMessage());
    }

    /**
     * wxpay 占位通道不读取、不校验、不生效其它键。
     */
    @Test
    public void shouldIgnoreExtraKeysForWxpay() {
        Properties properties = IjpayTestProps.with(IjpayTestProps.wxpay("wx"),
                "pay.wx.api-key", "should-be-ignored",
                "pay.wx.unknown", "x");
        IjpayChannelConfig config = IjpayChannelConfigLoader.loadChannel(properties, "wx", "wxpay",
                IjpayTestProps.APP_MAIN);

        assertEquals("wxpay", config.type());
        assertNull(config.value("api-key"));
        assertNull(config.value("unknown"));
    }

    /**
     * 各非支付宝类型的必填键缺失时报对应完整键名。
     */
    @Test
    public void shouldRequireTypeSpecificKeys() {
        assertMissingChannelKey(IjpayTestProps.stripe("main"), "stripe", "api-key");
        assertMissingChannelKey(IjpayTestProps.stripe("main"), "stripe", "webhook-secret");
        assertMissingChannelKey(IjpayTestProps.paypal("main"), "paypal", "secret");
        assertMissingChannelKey(IjpayTestProps.paypal("main"), "paypal", "webhook-id");
        assertMissingChannelKey(IjpayTestProps.paypal("main"), "paypal", "webhook-cert");
        assertMissingChannelKey(IjpayTestProps.qq("main"), "qq", "partner-key");
        assertMissingChannelKey(IjpayTestProps.jdpay("main"), "jdpay", "rsa-public-key");
        assertMissingChannelKey(IjpayTestProps.unionpay("main"), "unionpay", "api-key");
        assertMissingChannelKey(IjpayTestProps.fuiyou("main"), "fuiou", "mchnt-key");
        assertMissingChannelKey(IjpayTestProps.xpay("main"), "xpay", "api-key");
    }

    /**
     * 凭据支持 @file: 外置文件读取，内容去首尾空白。
     */
    @Test
    public void shouldExpandCredentialFileReference() throws IOException {
        File file = temporaryFolder.newFile("stripe-key.txt");
        Files.write(file.toPath(), "  file-secret-value  \n".getBytes(StandardCharsets.UTF_8));
        Properties properties = IjpayTestProps.with(IjpayTestProps.stripe("main"),
                "pay.main.api-key", "@file:" + file.getAbsolutePath());

        IjpayChannelConfig config = IjpayChannelConfigLoader.loadChannel(properties, "main", "stripe",
                IjpayTestProps.APP_MAIN);

        assertEquals("file-secret-value", config.value("api-key"));
    }

    /**
     * 凭据文件引用缺少路径、文件不存在、内容为空均报非法配置且值被脱敏。
     */
    @Test
    public void shouldRejectInvalidCredentialFileReferences() throws IOException {
        IjpayException noPath = assertMissingStripeApiKey("@file:   ");
        assertTrue(noPath.getMessage().startsWith("支付配置非法：pay.main.api-key=***（长度 "));
        assertTrue(noPath.getMessage().endsWith("，文件引用缺少路径"));

        File missing = new File(temporaryFolder.getRoot(), "not-exists.txt");
        IjpayException missingFile = assertMissingStripeApiKey("@file:" + missing.getAbsolutePath());
        assertTrue(missingFile.getMessage().contains("凭据文件不存在或不可读：" + missing.getAbsolutePath()));
        assertFalse("消息不得含凭据原文", missingFile.getMessage().contains("@file:"));

        File empty = temporaryFolder.newFile("empty.txt");
        IjpayException emptyFile = assertMissingStripeApiKey("@file:" + empty.getAbsolutePath());
        assertTrue(emptyFile.getMessage().contains("凭据文件内容为空：" + empty.getAbsolutePath()));
    }

    /**
     * 凭据使用 classpath: 引用判非法；值为空白按缺失键处理。
     */
    @Test
    public void shouldRejectClasspathReferenceAndBlankCredential() {
        IjpayException classpath = assertMissingStripeApiKey("classpath:secret.txt");
        assertTrue(classpath.getMessage().startsWith("支付配置非法：pay.main.api-key=***（长度 "));
        assertTrue(classpath.getMessage().endsWith("，不支持 classpath 引用，请使用 @file: 或内联文本"));

        Properties blank = IjpayTestProps.with(IjpayTestProps.stripe("main"), "pay.main.api-key", "  ");
        assertEquals("支付配置缺失：pay.main.api-key",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.loadChannel(blank, "main", "stripe",
                                IjpayTestProps.APP_MAIN)).getMessage());
    }

    /**
     * PayPal 的可选 env：缺省时移除，大小写不敏感归一化，非法值报非法配置。
     */
    @Test
    public void shouldNormalizePaypalEnv() {
        Properties sandbox = IjpayTestProps.with(IjpayTestProps.paypal("main"), "pay.main.env", "  SANDBOX ");
        assertEquals("sandbox", IjpayChannelConfigLoader.loadChannel(sandbox, "main", "paypal",
                IjpayTestProps.APP_MAIN).value("env"));

        Properties production = IjpayTestProps.with(IjpayTestProps.paypal("main"), "pay.main.env", "production");
        assertEquals("production", IjpayChannelConfigLoader.loadChannel(production, "main", "paypal",
                IjpayTestProps.APP_MAIN).value("env"));

        Properties blank = IjpayTestProps.with(IjpayTestProps.paypal("main"), "pay.main.env", "  ");
        assertNull(IjpayChannelConfigLoader.loadChannel(blank, "main", "paypal",
                IjpayTestProps.APP_MAIN).value("env"));

        Properties invalid = IjpayTestProps.with(IjpayTestProps.paypal("main"), "pay.main.env", "test");
        assertEquals("支付配置非法：pay.main.env=test，合法值为 sandbox / production",
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.loadChannel(invalid, "main", "paypal",
                                IjpayTestProps.APP_MAIN)).getMessage());
    }

    // ---------------------------------------------------------------- 支付宝通道配置

    /**
     * 普通公钥模式：网关取环境对应官方网关，凭据与默认值正确，公钥凭据可用于下单。
     */
    @Test
    public void shouldParseAlipayKeyModeConfig() {
        AlipayChannelConfig config = parseAlipay(IjpayTestProps.alipay3Key("main"), "main", "alipay3");

        assertEquals("main", config.channelName());
        assertEquals("alipay3", config.type());
        assertEquals(IjpayTestProps.APP_MAIN, config.appId());
        assertEquals("sandbox", config.env());
        assertEquals(IjpayGateways.SANDBOX, config.gatewayUrl());
        assertEquals("key", config.signMode());
        assertFalse(config.certMode());
        assertEquals(IjpayTestCrypto.PRIVATE_KEY_OLD, config.privateKey());
        assertNull(config.appCert());
        assertNull(config.rootCert());
        assertEquals("UTF-8", config.charset());
        assertEquals("RSA2", config.signType());
        assertEquals(5000, config.connectTimeout());
        assertEquals(15000, config.readTimeout());
        assertFalse(config.hasCertVerifyKey());
        assertEquals(1, config.verifyKeys().size());
        AlipayVerifyKey key = config.verifyKeys().get(0);
        assertEquals(AlipayVerifyKey.Type.KEY, key.type());
        assertEquals(IjpayTestCrypto.PUBLIC_KEY_OLD, key.publicKeyText());
        assertNull(key.certSn());
        assertEquals(IjpayTestCrypto.PUBLIC_KEY_OLD, config.firstKeyPublicKey());
        assertEquals("支付配置非法：pay.main.verify.0.type=cert，证书模式要求至少配置一组 cert 类型的验签凭据",
                assertThrows(IjpayException.class, config::firstCertContent).getMessage());
    }

    /**
     * 公钥证书模式：应用证书与根证书可读，证书凭据提取序列号与公钥。
     */
    @Test
    public void shouldParseAlipayCertModeConfig() {
        AlipayChannelConfig config = parseAlipay(IjpayTestProps.alipay3Cert("main"), "main", "alipay3");

        assertTrue(config.certMode());
        assertEquals("cert", config.signMode());
        assertEquals(IjpayTestCrypto.CERT_OLD, config.appCert());
        assertEquals(IjpayTestCrypto.CERT_OLD, config.rootCert());
        assertTrue(config.hasCertVerifyKey());
        AlipayVerifyKey key = config.verifyKeys().get(0);
        assertEquals(AlipayVerifyKey.Type.CERT, key.type());
        assertEquals(IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_OLD), key.certSn());
        assertEquals(IjpayTestCrypto.PUBLIC_KEY_OLD, key.publicKeyText());
        assertEquals(IjpayTestCrypto.CERT_OLD, config.firstCertContent());
        assertEquals("支付配置非法：pay.main.verify.0.type=key，公钥模式要求至少配置一组 key 类型的验签凭据",
                assertThrows(IjpayException.class, config::firstKeyPublicKey).getMessage());
    }

    /**
     * 环境标签：缺失报缺失键，非法值报非法配置，大小写不敏感，生产环境取对应官方网关。
     */
    @Test
    public void shouldValidateAlipayEnv() {
        Properties missing = IjpayTestProps.without(IjpayTestProps.alipay3Key("main"),
                IjpayTestProps.key("main", "env"));
        assertEquals("支付配置缺失：pay.main.env",
                assertThrows(IjpayException.class, () -> parseAlipay(missing, "main", "alipay3")).getMessage());

        Properties invalid = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.env", "test");
        assertEquals("支付配置非法：pay.main.env=test，合法值为 sandbox / production",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(invalid, "main", "alipay3")).getMessage());

        Properties production = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.env", "PRODUCTION");
        AlipayChannelConfig config = parseAlipay(production, "main", "alipay3");
        assertEquals("production", config.env());
        assertEquals(IjpayGateways.PRODUCTION, config.gatewayUrl());
    }

    /**
     * 网关地址：scheme 必须为 https，host 必须与环境对应官方网关一致，显式合法网关原样保留。
     */
    @Test
    public void shouldValidateAlipayGatewayUrl() {
        String custom = IjpayGateways.SANDBOX.replace("gateway.do", "v2/gateway.do");
        AlipayChannelConfig customConfig = parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.gateway-url", custom), "main", "alipay3");
        assertEquals(custom, customConfig.gatewayUrl());

        String insecure = "http" + "://" + "openapi-sandbox.dl.alipaydev.com/gateway.do";
        IjpayException scheme = assertThrows(IjpayException.class,
                () -> parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                        "pay.main.gateway-url", insecure), "main", "alipay3"));
        assertEquals("支付配置非法：pay.main.gateway-url=" + insecure + "，scheme 必须为 https",
                scheme.getMessage());

        IjpayException host = assertThrows(IjpayException.class,
                () -> parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                        "pay.main.gateway-url", IjpayGateways.PRODUCTION), "main", "alipay3"));
        assertEquals("支付配置非法：pay.main.gateway-url=" + IjpayGateways.PRODUCTION
                + "，host 必须与环境 sandbox 对应的官方网关一致（期望 openapi-sandbox.dl.alipaydev.com）",
                host.getMessage());

        IjpayException syntax = assertThrows(IjpayException.class,
                () -> parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                        "pay.main.gateway-url", "not a url"), "main", "alipay3"));
        assertEquals("支付配置非法：pay.main.gateway-url=not a url，不是合法的 URL", syntax.getMessage());
    }

    /**
     * 签名方式、字符集、签名类型：缺省值、大小写归一化与非法值报错。
     */
    @Test
    public void shouldValidateAlipaySignModeCharsetAndSignType() {
        AlipayChannelConfig upper = parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.sign-mode", "KEY",
                "pay.main.charset", "utf-8",
                "pay.main.sign-type", "rsa2"), "main", "alipay3");
        assertEquals("key", upper.signMode());
        assertEquals("UTF-8", upper.charset());
        assertEquals("RSA2", upper.signType());

        assertEquals("支付配置非法：pay.main.sign-mode=bad，合法值为 cert / key",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                                "pay.main.sign-mode", "bad"), "main", "alipay3")).getMessage());
        assertEquals("支付配置非法：pay.main.charset=GBK，内核仅支持 UTF-8",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                                "pay.main.charset", "GBK"), "main", "alipay3")).getMessage());
        assertEquals("支付配置非法：pay.main.sign-type=RSA，内核仅支持 RSA2",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                                "pay.main.sign-type", "RSA"), "main", "alipay3")).getMessage());
    }

    /**
     * 应用私钥、应用证书、根证书缺失或商户标识缺失时的消息。
     */
    @Test
    public void shouldRequireAlipayCredentials() {
        Properties noPrivateKey = IjpayTestProps.without(IjpayTestProps.alipay3Key("main"),
                IjpayTestProps.key("main", "private-key"));
        assertEquals("支付配置缺失：pay.main.private-key",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(noPrivateKey, "main", "alipay3")).getMessage());

        Properties noAppCert = IjpayTestProps.without(IjpayTestProps.alipay3Cert("main"),
                IjpayTestProps.key("main", "app-cert"));
        assertEquals("支付配置缺失：pay.main.app-cert",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(noAppCert, "main", "alipay3")).getMessage());

        Properties noRootCert = IjpayTestProps.without(IjpayTestProps.alipay3Cert("main"),
                IjpayTestProps.key("main", "root-cert"));
        assertEquals("支付配置缺失：pay.main.root-cert",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(noRootCert, "main", "alipay3")).getMessage());

        Properties defaultCertMode = IjpayTestProps.without(IjpayTestProps.alipay3Cert("main"),
                IjpayTestProps.key("main", "sign-mode"));
        assertTrue(parseAlipay(defaultCertMode, "main", "alipay3").certMode());

        Properties keyMode = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.sign-mode", "key");
        assertEquals("支付配置缺失：pay.main.default-merchant-id",
                assertThrows(IjpayException.class,
                        () -> AlipayChannelConfig.parse(keyMode, IjpayConfig.parse(keyMode), "main", "alipay3",
                                "  ")).getMessage());
    }

    /**
     * 应用私钥支持 @file: 外置文件。
     */
    @Test
    public void shouldReadAlipayPrivateKeyFromFile() throws IOException {
        File file = temporaryFolder.newFile("private-key.pem");
        Files.write(file.toPath(), IjpayTestCrypto.PRIVATE_KEY_OLD.getBytes(StandardCharsets.UTF_8));
        Properties properties = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.private-key", "@file:" + file.getAbsolutePath());

        AlipayChannelConfig config = parseAlipay(properties, "main", "alipay3");

        assertEquals(IjpayTestCrypto.PRIVATE_KEY_OLD, config.privateKey());
    }

    /**
     * verify.<n> 序号必须从 0 起连续、类型与取值成对，类型非法报错。
     */
    @Test
    public void shouldValidateVerifyKeySequenceAndPairing() {
        Properties noVerify = IjpayTestProps.without(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.0.type", "pay.main.verify.0.value");
        assertEquals("支付配置缺失：pay.main.verify.0.type",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(noVerify, "main", "alipay3")).getMessage());

        Properties gap = IjpayTestProps.alipay3Key("main");
        IjpayTestProps.with(gap,
                "pay.main.verify.2.type", "key",
                "pay.main.verify.2.value", IjpayTestCrypto.PUBLIC_KEY_OLD);
        assertEquals("支付配置非法：pay.main.verify.1.type=，凭据序号必须从 0 起连续，缺少序号 1",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(gap, "main", "alipay3")).getMessage());

        Properties badIndex = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.x.type", "key");
        assertEquals("支付配置非法：pay.main.verify.x.type=x，凭据序号必须为非负整数",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(badIndex, "main", "alipay3")).getMessage());

        Properties negativeIndex = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.-1.type", "key");
        assertEquals("支付配置非法：pay.main.verify.-1.type=-1，凭据序号必须为非负整数",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(negativeIndex, "main", "alipay3")).getMessage());

        Properties noType = IjpayTestProps.without(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.0.type");
        assertEquals("支付配置缺失：pay.main.verify.0.type",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(noType, "main", "alipay3")).getMessage());

        Properties noValue = IjpayTestProps.without(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.0.value");
        assertEquals("支付配置缺失：pay.main.verify.0.value",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(noValue, "main", "alipay3")).getMessage());

        Properties badType = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.0.type", "bad");
        assertEquals("支付配置非法：pay.main.verify.0.type=bad，合法值为 cert / key",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(badType, "main", "alipay3")).getMessage());
    }

    /**
     * verify.<n>.cert-sn：与证书实际序列号一致时通过；不一致或格式非法时启动失败并指键。
     */
    @Test
    public void shouldValidateDeclaredCertSn() {
        String actual = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_OLD);
        Properties matched = IjpayTestProps.with(IjpayTestProps.alipay3Cert("main"),
                "pay.main.verify.0.cert-sn", actual);
        AlipayChannelConfig config = parseAlipay(matched, "main", "alipay3");
        assertEquals(actual, config.verifyKeys().get(0).certSn());

        Properties mismatched = IjpayTestProps.with(IjpayTestProps.alipay3Cert("main"),
                "pay.main.verify.0.cert-sn", IjpayTestCrypto.UNKNOWN_CERT_SN);
        assertEquals("支付配置非法：pay.main.verify.0.cert-sn（与证书实际序列号不一致）",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(mismatched, "main", "alipay3")).getMessage());

        Properties malformed = IjpayTestProps.with(IjpayTestProps.alipay3Cert("main"),
                "pay.main.verify.0.cert-sn", "abc");
        assertEquals("支付配置非法：pay.main.verify.0.cert-sn=abc***，证书序列号必须为 32 位 hex",
                assertThrows(IjpayException.class,
                        () -> parseAlipay(malformed, "main", "alipay3")).getMessage());
    }

    /**
     * 证书解析失败时消息只含长度，不含证书原文。
     */
    @Test
    public void shouldMaskInvalidCertificateContent() {
        Properties invalid = IjpayTestProps.with(IjpayTestProps.alipay3Cert("main"),
                "pay.main.verify.0.value", "not-a-certificate-content");

        IjpayException error = assertThrows(IjpayException.class,
                () -> parseAlipay(invalid, "main", "alipay3"));

        assertEquals("支付配置非法：pay.main.verify.0.value=***（长度 25），证书解析失败", error.getMessage());
        assertFalse(error.getMessage().contains("not-a-certificate-content"));
    }

    /**
     * 候选凭据选择：公钥凭据始终可用；单证书未带序列号可直接使用；报文带序列号时只匹配序列号相等的证书，
     * 无匹配即整体失败；多张证书且未带序列号时不猜测。
     */
    @Test
    public void shouldSelectVerifyCandidatesByRotationAndCertSn() {
        Properties twoKey = IjpayTestProps.with(IjpayTestProps.alipay3Key("main"),
                "pay.main.verify.1.type", "key",
                "pay.main.verify.1.value", IjpayTestCrypto.PUBLIC_KEY_NEW);
        AlipayChannelConfig keyConfig = parseAlipay(twoKey, "main", "alipay3");
        assertEquals(2, keyConfig.candidates(null).size());
        assertEquals(2, keyConfig.candidates(IjpayTestCrypto.UNKNOWN_CERT_SN).size());

        Properties keyAndCert = IjpayTestProps.with(IjpayTestProps.alipay3Cert("main"),
                "pay.main.verify.1.type", "key",
                "pay.main.verify.1.value", IjpayTestCrypto.PUBLIC_KEY_OLD);
        AlipayChannelConfig keyCertConfig = parseAlipay(keyAndCert, "main", "alipay3");
        String oldSn = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_OLD);
        assertEquals("未带序列号时公钥凭据与唯一证书均可用", 2, keyCertConfig.candidates(null).size());
        assertEquals(2, keyCertConfig.candidates(oldSn).size());
        assertTrue("报文带未知序列号且无匹配证书时整体失败", keyCertConfig.candidates(
                IjpayTestCrypto.UNKNOWN_CERT_SN).isEmpty());

        Properties twoCerts = IjpayTestProps.with(IjpayTestProps.alipay3Cert("main"),
                "pay.main.verify.1.type", "cert",
                "pay.main.verify.1.value", IjpayTestCrypto.CERT_NEW);
        AlipayChannelConfig twoCertConfig = parseAlipay(twoCerts, "main", "alipay3");
        String newSn = IjpayTestCrypto.certSn(IjpayTestCrypto.CERT_NEW);
        assertTrue("多张证书且未带序列号时不猜测", twoCertConfig.candidates(null).isEmpty());
        List<AlipayVerifyKey> oldCandidates = twoCertConfig.candidates(oldSn);
        assertEquals(1, oldCandidates.size());
        assertEquals(oldSn, oldCandidates.get(0).certSn());
        List<AlipayVerifyKey> newCandidates = twoCertConfig.candidates(newSn);
        assertEquals(1, newCandidates.size());
        assertEquals(newSn, newCandidates.get(0).certSn());
        assertTrue(twoCertConfig.candidates(IjpayTestCrypto.UNKNOWN_CERT_SN).isEmpty());
    }

    // ---------------------------------------------------------------- 辅助方法

    /**
     * 解析支付宝通道配置。
     *
     * @param properties 配置源
     * @param channel    通道名
     * @param type       通道类型
     * @return 配置快照
     */
    private static AlipayChannelConfig parseAlipay(Properties properties, String channel, String type) {
        String merchantId = properties.getProperty(IjpayTestProps.key(channel, "default-merchant-id"));
        return AlipayChannelConfig.parse(properties, IjpayConfig.parse(properties), channel, type, merchantId);
    }

    /**
     * 断言某个非支付宝通道的必填键缺失时报对应完整键名。
     *
     * @param properties 合法配置源
     * @param type       通道类型
     * @param key        缺失的相对键名
     */
    private static void assertMissingChannelKey(Properties properties, String type, String key) {
        Properties broken = IjpayTestProps.without(properties, IjpayTestProps.key("main", key));
        assertEquals("支付配置缺失：pay.main." + key,
                assertThrows(IjpayException.class,
                        () -> IjpayChannelConfigLoader.loadChannel(broken, "main", type,
                                IjpayTestProps.APP_MAIN)).getMessage());
    }

    /**
     * 以非法 api-key 值解析 Stripe 通道配置，断言抛出模块异常。
     *
     * @param apiKeyValue 非法的 api-key 配置值
     * @return 模块统一异常
     */
    private static IjpayException assertMissingStripeApiKey(String apiKeyValue) {
        Properties properties = IjpayTestProps.with(IjpayTestProps.stripe("main"),
                "pay.main.api-key", apiKeyValue);
        return assertThrows(IjpayException.class,
                () -> IjpayChannelConfigLoader.loadChannel(properties, "main", "stripe",
                        IjpayTestProps.APP_MAIN));
    }
}
