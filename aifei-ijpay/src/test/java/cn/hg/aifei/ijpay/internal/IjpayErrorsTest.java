/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.ijpay.IjpayException;
import org.junit.Test;

/**
 * 统一异常消息模板与脱敏规则：消息含完整键名，凭据类键与未知键一律隐藏，证书序列号只显示前缀。
 */
public class IjpayErrorsTest {

    /**
     * 固定未装配消息。
     */
    @Test
    public void shouldUseFixedNotStartedMessage() {
        IjpayException error = IjpayErrors.notStarted();
        assertEquals("支付模块未装配或已停止", error.getMessage());
        assertEquals("支付模块未装配或已停止", IjpayErrors.NOT_STARTED);
    }

    /**
     * 配置源为空、缺失、默认通道未登记、通道不存在等消息模板。
     */
    @Test
    public void shouldRenderConfigurationAndChannelMessages() {
        assertEquals("支付配置源不能为 null", IjpayErrors.nullSource().getMessage());
        assertEquals("支付配置缺失：pay.main.env", IjpayErrors.missingConfig("pay.main.env").getMessage());
        assertEquals("支付默认通道未登记：ghost", IjpayErrors.defaultChannelUnknown("ghost").getMessage());
        assertEquals("支付通道不存在：ghost", IjpayErrors.channelNotFound("ghost").getMessage());
        assertEquals("支付通道适配器未落地：wx（type=wxpay）",
                IjpayErrors.channelUnsupported("wx", "wxpay").getMessage());
        assertEquals("支付通道类型不匹配：main（type=alipay3），期望 " + FakeClient.class.getName(),
                IjpayErrors.channelTypeMismatch("main", "alipay3", FakeClient.class).getMessage());
    }

    /**
     * 非法配置消息按脱敏规则拼接配置值：标识类键原样显示，凭据类键隐藏为长度。
     */
    @Test
    public void shouldMaskValuesInInvalidConfigMessages() {
        assertEquals("支付配置非法：pay.main.env=test，合法值为 sandbox / production",
                IjpayErrors.invalidConfig("pay.main.env", "test", "合法值为 sandbox / production").getMessage());
        IjpayException masked = IjpayErrors.invalidConfig("pay.main.private-key",
                "MIIEvQIBADANBgkqhkiG9w0BAQEFAASC", "证书解析失败");
        assertEquals("支付配置非法：pay.main.private-key=***（长度 32），证书解析失败", masked.getMessage());
        assertFalse("消息不得含凭据明文", masked.getMessage().contains("MIIEvQIBADANBgkqhkiG9w0BAQEFAASC"));
        assertEquals("支付配置非法：pay.main.api-key=***（长度 0），不在白名单",
                IjpayErrors.invalidConfig("pay.main.api-key", null, "不在白名单").getMessage());
    }

    /**
     * 非法类型消息列出全部合法类型值。
     */
    @Test
    public void shouldListLegalTypesInInvalidTypeMessage() {
        assertEquals("支付配置非法：pay.main.type=alipay，合法值："
                        + "alipay3|alipay2|wxpay|qq|jdpay|unionpay|paypal|stripe|fuiou|xpay",
                IjpayErrors.invalidType("pay.main.type", "alipay").getMessage());
    }

    /**
     * 证书序列号不一致、入参为空、验签失败、回调路径非法等消息模板。
     */
    @Test
    public void shouldRenderVerifyAndParamMessages() {
        assertEquals("支付配置非法：pay.main.verify.0.cert-sn（与证书实际序列号不一致）",
                IjpayErrors.certSnMismatch("pay.main.verify.0.cert-sn").getMessage());
        assertEquals("支付入参不能为 null：model", IjpayErrors.nullParam("model").getMessage());
        assertEquals("支付回调验签失败：channel=main", IjpayErrors.verifyFailed("main").getMessage());
        assertEquals("回调路径非法：/other", IjpayErrors.invalidNotifyPath("/other").getMessage());
    }

    /**
     * 依赖缺失与通道初始化失败消息带坐标提示，成因只保留在 cause 中而不进入消息正文。
     */
    @Test
    public void shouldKeepCauseOutOfMessageBody() {
        IllegalStateException cause = new IllegalStateException("内部细节不应出现在消息里");
        IjpayException missing = IjpayErrors.missingDependency("com.stripe", "stripe-java", "34.1.0", cause);
        assertEquals("缺少支付通道依赖：com.stripe:stripe-java:34.1.0（optional，需消费方自带）",
                missing.getMessage());
        assertSame(cause, missing.getCause());
        assertFalse(missing.getMessage().contains("内部细节"));

        IjpayException init = IjpayErrors.channelInitFailed("main", cause);
        assertEquals("支付通道初始化失败：channel=main", init.getMessage());
        assertSame(cause, init.getCause());
        assertFalse(init.getMessage().contains("内部细节"));
    }

    /**
     * 凭据类键与未知键的值一律隐藏为长度，证书序列号只显示前 8 位。
     */
    @Test
    public void shouldMaskCredentialAndUnknownKeys() {
        String[] credentials = {
                "pay.c.private-key", "pay.c.app-cert", "pay.c.root-cert", "pay.c.verify.0.value",
                "pay.c.api-key", "pay.c.webhook-secret", "pay.c.webhook-cert", "pay.c.secret",
                "pay.c.partner-key", "pay.c.rsa-public-key", "pay.c.mchnt-key"
        };
        for (String key : credentials) {
            assertTrue("应判定为凭据类键：" + key, IjpayMask.isCredential(key));
            assertEquals(key + " 应隐藏为长度", "***（长度 5）", IjpayMask.mask(key, "value"));
        }
        assertEquals("未知键默认隐藏", "***", IjpayMask.mask("pay.c.unknown-key", "value"));
        assertEquals("键名为空时隐藏", "***", IjpayMask.mask(null, "value"));
        assertEquals("空值长度为 0", "***（长度 0）", IjpayMask.mask("pay.c.private-key", null));
    }

    /**
     * 标识类键的值原样显示；证书序列号只显示前 8 位加省略标记。
     */
    @Test
    public void shouldShowIdentifierKeysAndCertSnPrefix() {
        String[] identifiers = {
                "type", "env", "sign-mode", "sign-type", "charset", "gateway-url", "connect-timeout",
                "read-timeout", "default-channel", "default-merchant-id", "notify-url", "return-url", "webhook-id"
        };
        for (String suffix : identifiers) {
            String key = "pay.c." + suffix;
            assertFalse("不应判定为凭据类键：" + key, IjpayMask.isCredential(key));
            assertEquals("标识类键应原样显示：" + key, "visible", IjpayMask.mask(key, "visible"));
        }
        String certSn = "0123456789abcdef0123456789abcdef";
        assertEquals("01234567***", IjpayMask.mask("pay.c.verify.0.cert-sn", certSn));
        assertEquals("abc***", IjpayMask.mask("pay.c.verify.0.cert-sn", "abc"));
        assertEquals("", IjpayMask.mask("pay.c.verify.0.cert-sn", ""));
        assertEquals("", IjpayMask.mask("pay.c.verify.0.cert-sn", null));
    }

    /**
     * 统一异常的两种构造形态。
     */
    @Test
    public void shouldCarryMessageAndCause() {
        Throwable cause = new RuntimeException("root");
        IjpayException plain = new IjpayException("支付入参不能为 null：data");
        assertEquals("支付入参不能为 null：data", plain.getMessage());
        IjpayException withCause = new IjpayException("支付入参不能为 null：data", cause);
        assertEquals("支付入参不能为 null：data", withCause.getMessage());
        assertSame(cause, withCause.getCause());
        assertTrue("统一异常应为运行时异常", RuntimeException.class.isAssignableFrom(IjpayException.class));
    }

    /**
     * 仅用于拼接期望类型名的占位类型。
     */
    private interface FakeClient {
    }
}
