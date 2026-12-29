/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.aifei.util.Prop;
import cn.hg.aifei.sms.SmsException;
import cn.hg.aifei.sms.SmsKit;
import cn.hg.aifei.sms.aifei.SmsPlugin;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.support.MockSmsBlend;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import org.dromara.sms4j.api.SmsBlend;
import org.dromara.sms4j.api.entity.SmsResponse;
import org.dromara.sms4j.api.universal.SupplierConfig;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

/**
 * 异常契约测试：参数、厂商、网络、状态与解析失败的消息逐字稳定，cause 保留且消息不含第三方类型名。
 */
public class ExceptionContractTest {

    private SmsPlugin plugin;

    /**
     * 停止装配、清空注册表并恢复默认真实发送工厂。
     */
    @After
    public void tearDown() {
        if (plugin != null) {
            plugin.stop();
        }
        SmsChannelRegistry.clear();
        SmsBlendFactory.setBlendFactory(null);
    }

    /** 手机号为 null 时消息逐字稳定。 */
    @Test
    public void blankPhoneNumberUsesExactMessage() {
        startWith(mockResponse("OK"));
        try {
            SmsKit.use().send(null, "SMS_001", null);
            fail("手机号为 null 应失败");
        } catch (SmsException e) {
            assertEquals("sms: phoneNumber must not be blank", e.getMessage());
        }
    }

    /** 模板 ID 为空白时消息逐字稳定。 */
    @Test
    public void blankTemplateIdUsesExactMessage() {
        startWith(mockResponse("OK"));
        try {
            SmsKit.use().send("13800138000", "  ", null);
            fail("模板 ID 空白应失败");
        } catch (SmsException e) {
            assertEquals("sms: templateId must not be blank", e.getMessage());
        }
    }

    /** 厂商返回错误应答时消息含厂商错误码与描述，且不含第三方类型名。 */
    @Test
    public void supplierErrorUsesVendorCodeAndMessage() {
        SmsResponse response = new SmsResponse();
        response.setSuccess(false);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("Code", "INVALID_PARAM");
        data.put("Message", "template not found");
        response.setData(data);
        startWith(config -> new MockSmsBlend(config.getConfigId(), config.getSupplier(), response));
        try {
            SmsKit.use().send("13800138000", "SMS_001", null);
            fail("厂商失败应答应抛异常");
        } catch (SmsException e) {
            assertEquals("sms: supplier error on channel aliyun, code: INVALID_PARAM,"
                    + " message: template not found", e.getMessage());
            assertFalse("消息不得含第三方类型名", e.getMessage().contains("org.dromara")
                    || e.getMessage().contains("SmsBlendException"));
        }
    }

    /** 底层网络异常包装为模块异常并保留原异常为 cause。 */
    @Test
    public void networkErrorKeepsCause() {
        final RuntimeException network = new RuntimeException("connection reset");
        startWith(config -> new MockSmsBlend(config.getConfigId(), config.getSupplier(), network));
        try {
            SmsKit.use().send("13800138000", "SMS_001", null);
            fail("底层网络异常应抛模块异常");
        } catch (SmsException e) {
            assertEquals("sms: network error on channel aliyun, cause: connection reset", e.getMessage());
            assertNotNull("cause 必须保留", e.getCause());
            assertEquals(network, e.getCause());
        }
    }

    /** 按名取用未登记通道时消息逐字稳定。 */
    @Test
    public void channelNotFoundUsesExactMessage() {
        startWith(mockResponse("OK"));
        try {
            SmsKit.use("missing");
            fail("未知通道应失败");
        } catch (SmsException e) {
            assertEquals("sms: channel not found: missing", e.getMessage());
        }
    }

    /** 回执参数为空时解析失败消息逐字稳定并保留 cause。 */
    @Test
    public void parseFailedMessageIsExact() {
        try {
            SmsSuppliers.toReceipt("aliyun", null);
            fail("空回调参数应解析失败");
        } catch (SmsException e) {
            assertEquals("sms: receipt parse failed on channel aliyun, cause: callback params is null",
                    e.getMessage());
            assertNotNull(e.getCause());
        }
    }

    /**
     * 安装 mock 发送内核并以合法单通道配置装配。
     *
     * @param factory mock 发送内核构建函数
     */
    private void startWith(Function<SupplierConfig, SmsBlend> factory) {
        SmsBlendFactory.setBlendFactory(factory);
        Prop prop = new Prop();
        prop.getProperties().setProperty("sms.aliyun.type", "alibaba");
        prop.getProperties().setProperty("sms.aliyun.access-key", "ak");
        prop.getProperties().setProperty("sms.aliyun.secret-key", "sk");
        prop.getProperties().setProperty("sms.aliyun.signature", "sig");
        plugin = new SmsPlugin(prop);
        plugin.start();
    }

    /**
     * 构造返回成功响应的 mock 发送内核构建函数。
     *
     * @param data 响应数据文本
     * @return 构建函数
     */
    private static Function<SupplierConfig, SmsBlend> mockResponse(String data) {
        final SmsResponse response = new SmsResponse();
        response.setSuccess(true);
        response.setData(data);
        return config -> new MockSmsBlend(config.getConfigId(), config.getSupplier(), response);
    }
}
