/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms;

import cn.aifei.util.Prop;
import cn.hg.aifei.sms.aifei.SmsPlugin;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * 配置校验测试：无通道、必填项缺失、类型未知、未知配置项、键形状非法、默认通道非法，消息均含键名与原值。
 */
public class ConfigValidationTest {

    /**
     * 清空注册表，避免用例间共享装配状态。
     */
    @After
    public void tearDown() {
        SmsChannelRegistry.clear();
    }

    /** 未声明任何通道时启动失败，消息以通道类型键占位。 */
    @Test
    public void noChannelDeclaredFails() {
        try {
            new SmsPlugin(new Prop()).start();
            fail("无通道应启动失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.<name>.type is required but was: <empty>", e.getMessage());
        }
    }

    /** 必填项缺失时消息含完整键名与原值占位。 */
    @Test
    public void missingRequiredKeyShowsFullKeyAndEmpty() {
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.aliyun.signature", "");
        try {
            new SmsPlugin(prop).start();
            fail("必填项缺失应启动失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.aliyun.signature is required but was: <empty>", e.getMessage());
        }
    }

    /** 通道类型不在白名单时消息含类型键名与原值。 */
    @Test
    public void unknownTypeShowsKeyAndValue() {
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.aliyun.type", "unknown-vendor");
        try {
            new SmsPlugin(prop).start();
            fail("未知类型应启动失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.aliyun.type is invalid but was: unknown-vendor,"
                    + " reason: unknown channel type", e.getMessage());
        }
    }

    /** 未知的通道配置项（如已删除的 template-id）启动即失败，消息含键名与原值。 */
    @Test
    public void unknownOptionKeyFailsWithKeyAndValue() {
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.aliyun.template-id", "SMS_001");
        try {
            new SmsPlugin(prop).start();
            fail("未知配置项应启动失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.aliyun.template-id is invalid but was: SMS_001,"
                    + " reason: unknown option", e.getMessage());
        }
    }

    /** 键形状非法（通道名含点号）启动即失败，消息含完整键名与原值。 */
    @Test
    public void malformedKeyFailsWithKeyAndValue() {
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.orders.v2.type", "alibaba");
        try {
            new SmsPlugin(prop).start();
            fail("键形状非法应启动失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.orders.v2.type is invalid but was: alibaba,"
                    + " reason: expected sms.<name>.<option>", e.getMessage());
        }
    }

    /** 默认通道指向未声明的通道时启动失败，消息含键名与原值。 */
    @Test
    public void invalidDefaultChannelFails() {
        Prop prop = twoChannelProp();
        prop.getProperties().setProperty("sms.default-channel", "not-exists");
        try {
            new SmsPlugin(prop).start();
            fail("默认通道指向未知通道应失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.default-channel is invalid but was: not-exists,"
                    + " reason: unknown channel", e.getMessage());
        }
    }

    /** 多通道未声明默认通道时启动失败，消息说明该键必填。 */
    @Test
    public void multiChannelWithoutDefaultFails() {
        try {
            new SmsPlugin(twoChannelProp()).start();
            fail("多通道缺默认通道应失败");
        } catch (SmsException e) {
            assertEquals("sms: config sms.default-channel is invalid but was: <empty>,"
                    + " reason: required when multiple channels are declared", e.getMessage());
        }
    }

    /** 装配入口配置源为空即失败。 */
    @Test
    public void nullPropFails() {
        try {
            new SmsPlugin(null);
            fail("prop 为空应失败");
        } catch (SmsException e) {
            assertEquals("sms: prop can not be null", e.getMessage());
        }
    }

    /**
     * 构造单通道合法配置（阿里云必填项齐全）。
     *
     * @return 配置源
     */
    private static Prop validProp() {
        Prop prop = new Prop();
        prop.getProperties().setProperty("sms.aliyun.type", "alibaba");
        prop.getProperties().setProperty("sms.aliyun.access-key", "ak");
        prop.getProperties().setProperty("sms.aliyun.secret-key", "sk");
        prop.getProperties().setProperty("sms.aliyun.signature", "sig");
        return prop;
    }

    /**
     * 构造双通道合法配置（未声明默认通道）。
     *
     * @return 配置源
     */
    private static Prop twoChannelProp() {
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.backup.type", "alibaba");
        prop.getProperties().setProperty("sms.backup.access-key", "ak-b");
        prop.getProperties().setProperty("sms.backup.secret-key", "sk-b");
        prop.getProperties().setProperty("sms.backup.signature", "sig-b");
        return prop;
    }
}
