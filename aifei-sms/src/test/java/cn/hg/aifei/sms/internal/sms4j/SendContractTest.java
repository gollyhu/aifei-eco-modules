/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.aifei.util.Prop;
import cn.hg.aifei.sms.SmsClient;
import cn.hg.aifei.sms.SmsKit;
import cn.hg.aifei.sms.SmsResult;
import cn.hg.aifei.sms.aifei.SmsPlugin;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.support.MockSmsBlend;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.dromara.sms4j.api.entity.SmsResponse;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 发送契约测试：模板化发送、多通道独立实例、默认通道切换、并发无状态污染；
 * 全部经 mock 注入点替换 sms4j 发送内核，零外网、零真实短信。
 */
public class SendContractTest {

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

    /** 模板化发送返回通道标识、厂商流水号与厂商描述，变量用普通 Map 传入。 */
    @Test
    public void templateSendReturnsResultWithRequestId() {
        installResponse("9006190001", "OK");
        plugin = new SmsPlugin(validProp());
        plugin.start();

        Map<String, String> variables = new HashMap<String, String>();
        variables.put("code", "123456");
        SmsResult result = SmsKit.use().send("13800138000", "SMS_001", variables);

        assertEquals("aliyun", result.channelName());
        assertEquals("9006190001", result.requestId());
        assertEquals("OK", result.message());
    }

    /** 两个通道各取独立实例，通道集合含两者，默认通道取 sms.default-channel 指定的通道。 */
    @Test
    public void namedChannelsAreIndependentInstances() {
        installResponse("9006190003", "OK");
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.backup.type", "alibaba");
        prop.getProperties().setProperty("sms.backup.access-key", "ak-b");
        prop.getProperties().setProperty("sms.backup.secret-key", "sk-b");
        prop.getProperties().setProperty("sms.backup.signature", "sig-b");
        prop.getProperties().setProperty("sms.default-channel", "aliyun");
        plugin = new SmsPlugin(prop);
        plugin.start();

        SmsClient first = SmsKit.use("aliyun");
        SmsClient second = SmsKit.use("backup");
        assertNotNull(first);
        assertNotNull(second);
        assertTrue("不同通道必须是不同实例", first != second);
        assertEquals("aliyun", first.channelName());
        assertEquals("backup", second.channelName());
        Set<String> channels = SmsKit.channels();
        assertEquals(2, channels.size());
        assertTrue(channels.contains("aliyun") && channels.contains("backup"));
        assertEquals("aliyun", SmsKit.use().channelName());
        assertEquals("backup", SmsKit.use("backup").send("13800138000", "SMS_001", null).channelName());
    }

    /** 仅改 sms.default-channel 即切换默认通道，业务发送代码不变。 */
    @Test
    public void defaultChannelSwitchChangesOnlyConfiguration() {
        installResponse("9006190004", "OK");
        Prop prop = validProp();
        prop.getProperties().setProperty("sms.backup.type", "alibaba");
        prop.getProperties().setProperty("sms.backup.access-key", "ak-b");
        prop.getProperties().setProperty("sms.backup.secret-key", "sk-b");
        prop.getProperties().setProperty("sms.backup.signature", "sig-b");
        prop.getProperties().setProperty("sms.default-channel", "backup");
        plugin = new SmsPlugin(prop);
        plugin.start();

        assertEquals("backup", SmsKit.use().channelName());
        assertEquals("9006190004", SmsKit.use().send("13800138000", "SMS_001", null).requestId());
        assertEquals("aliyun", SmsKit.use("aliyun").channelName());
    }

    /** 8 线程共享同一客户端并发发送，结果一致且无异常。 */
    @Test
    public void concurrentSendHasNoStatePollution() throws Exception {
        installResponse("9006190005", "OK");
        plugin = new SmsPlugin(validProp());
        plugin.start();

        final SmsClient client = SmsKit.use();
        final int threads = 8;
        final CountDownLatch latch = new CountDownLatch(threads);
        final AtomicInteger success = new AtomicInteger();
        Throwable[] errors = new Throwable[threads];
        Thread[] workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            final int index = i;
            workers[i] = new Thread(new Runnable() {
                /**
                 * 并发发送一次并记录失败原因与成功次数。
                 */
                @Override
                public void run() {
                    try {
                        SmsResult result = client.send("13800138000", "SMS_CONC", null);
                        if ("9006190005".equals(result.requestId())) {
                            success.incrementAndGet();
                        }
                    } catch (Throwable t) {
                        errors[index] = t;
                    } finally {
                        latch.countDown();
                    }
                }
            });
            workers[i].start();
        }
        latch.await();
        for (Throwable error : errors) {
            assertEquals("并发发送不应抛异常", null, error);
        }
        assertEquals(threads, success.get());
    }

    /**
     * 安装返回预设成功响应的 mock 发送内核。
     *
     * @param requestId 预设流水号
     * @param message   预设厂商描述
     */
    private static void installResponse(String requestId, String message) {
        final SmsResponse response = new SmsResponse();
        response.setSuccess(true);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("BizId", requestId);
        data.put("Message", message);
        response.setData(data);
        response.setConfigId("aliyun");
        SmsBlendFactory.setBlendFactory(config -> new MockSmsBlend(config.getConfigId(), config.getSupplier(), response));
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
}
