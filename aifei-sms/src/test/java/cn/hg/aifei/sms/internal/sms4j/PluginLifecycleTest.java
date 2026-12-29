/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.aifei.aop.AopKit;
import cn.aifei.util.Prop;
import cn.hg.aifei.sms.SmsClient;
import cn.hg.aifei.sms.SmsException;
import cn.hg.aifei.sms.SmsKit;
import cn.hg.aifei.sms.SmsResult;
import cn.hg.aifei.sms.aifei.SmsPlugin;
import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import cn.hg.aifei.sms.support.MockSmsBlend;
import cn.hg.aifei.sms.support.RecordingBlendFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import org.dromara.sms4j.api.entity.SmsResponse;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 装配生命周期测试：start / stop 幂等、失败不改动注册表、stop 后门面调用失败、
 * 停止后重装配对注入单例的即时刷新、并发 start 不重复注册单例。
 */
public class PluginLifecycleTest {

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

    /** 启动后注册表就绪，默认通道可发送并返回厂商流水号。 */
    @Test
    public void sendAvailableAfterStart() {
        installMock();
        plugin = new SmsPlugin(validProp());
        plugin.start();
        assertTrue(SmsChannelRegistry.isStarted());
        assertEquals("9006190001", SmsKit.use().send("13800138000", "SMS_001", null).requestId());
    }

    /** stop 后发送抛「插件未启动或已停止」逐字消息。 */
    @Test
    public void stopThenSendFailsWithReadableMessage() {
        installMock();
        plugin = new SmsPlugin(validProp());
        plugin.start();
        plugin.stop();
        try {
            SmsKit.use().send("13800138000", "SMS_001", null);
            fail("stop 后发送应失败");
        } catch (SmsException e) {
            assertEquals("sms: plugin not started or stopped, call SmsPlugin.start() first", e.getMessage());
        }
    }

    /** stop 后通道集合与命名通道取用同样失败。 */
    @Test
    public void stopThenChannelsAndUseFail() {
        installMock();
        plugin = new SmsPlugin(validProp());
        plugin.start();
        plugin.stop();
        try {
            SmsKit.channels();
            fail("stop 后 channels 应失败");
        } catch (SmsException e) {
            assertTrue(e.getMessage().contains("plugin not started or stopped"));
        }
        try {
            SmsKit.use("aliyun");
            fail("stop 后 use 应失败");
        } catch (SmsException e) {
            assertTrue(e.getMessage().contains("plugin not started or stopped"));
        }
    }

    /** start 与 stop 重复调用幂等，状态不叠加。 */
    @Test
    public void repeatedStartAndStopAreIdempotent() {
        installMock();
        plugin = new SmsPlugin(validProp());
        plugin.start();
        plugin.start();
        assertEquals(1, SmsKit.channels().size());
        plugin.stop();
        plugin.stop();
        assertTrue(!SmsChannelRegistry.isStarted());
    }

    /** 配置非法时启动失败且不改动注册表，随后以合法配置可正常装配。 */
    @Test
    public void failedStartLeavesNoStateAndCanRecover() {
        installMock();
        Prop invalid = validProp();
        invalid.getProperties().setProperty("sms.aliyun.access-key", "");
        SmsPlugin bad = new SmsPlugin(invalid);
        try {
            bad.start();
            fail("非法配置应启动失败");
        } catch (SmsException e) {
            assertTrue(e.getMessage().contains("sms.aliyun.access-key"));
        }
        assertTrue("失败后不得留下装配状态", !SmsChannelRegistry.isStarted());

        plugin = new SmsPlugin(validProp());
        plugin.start();
        assertEquals("9006190001", SmsKit.use().send("13800138000", "SMS_001", null).requestId());
    }

    /** 停止后换凭据重新装配：注入单例每次现取默认通道客户端，无须重启即改用新发送器。 */
    @Test
    public void injectedSingletonFollowsNewSenderAfterRestart() {
        RecordingBlendFactory factory = new RecordingBlendFactory();
        SmsBlendFactory.setBlendFactory(factory);
        Prop prop = validProp();
        plugin = new SmsPlugin(prop);
        plugin.start();

        SmsClient injected = AopKit.get().getAopFactory().get(SmsClient.class);
        assertNotNull("装配后应可取得注入的客户端单例", injected);
        assertEquals("注入单例必须是注册表的稳定代理", SmsChannelRegistry.proxy(), injected);
        assertEquals("aliyun", injected.channelName());
        SmsResult first = injected.send("13800138000", "SMS_001", null);
        assertEquals("首次装配应使用首次凭据的发送器", "OK:ak", first.message());
        assertEquals(1, factory.created());

        plugin.stop();
        try {
            injected.send("13800138000", "SMS_001", null);
            fail("停止后注入单例应失败");
        } catch (SmsException e) {
            assertEquals("sms: plugin not started or stopped, call SmsPlugin.start() first", e.getMessage());
        }

        prop.getProperties().setProperty("sms.aliyun.access-key", "ak-rotated");
        plugin.start();

        assertEquals("重装配后注入单例仍指向默认通道", "aliyun", injected.channelName());
        assertEquals("重装配后应使用新凭据的发送器", "OK:ak-rotated",
                injected.send("13800138000", "SMS_001", null).message());
        assertEquals(2, factory.created());
        assertEquals("旧发送器不应再被使用", 1, factory.blendFor("ak").sendCount());
        assertEquals("新发送器应接手发送", 1, factory.blendFor("ak-rotated").sendCount());
    }

    /** 多插件实例并发初装：类级双检保证注入单例只注册一次，不因重复注册抛异常。 */
    @Test
    public void concurrentStartsDoNotDuplicateSingletonRegistration() throws Exception {
        RecordingBlendFactory factory = new RecordingBlendFactory();
        SmsBlendFactory.setBlendFactory(factory);
        final int threads = 4;
        final List<SmsPlugin> plugins = new ArrayList<SmsPlugin>();
        for (int i = 0; i < threads; i++) {
            plugins.add(new SmsPlugin(validProp()));
        }
        final CountDownLatch gate = new CountDownLatch(1);
        final List<Throwable> failures = Collections.synchronizedList(new ArrayList<Throwable>());
        List<Thread> workers = new ArrayList<Thread>();
        for (int i = 0; i < threads; i++) {
            final SmsPlugin target = plugins.get(i);
            Thread worker = new Thread(new Runnable() {
                /**
                 * 等统一发令后装配一个插件实例，并记录异常。
                 */
                @Override
                public void run() {
                    try {
                        gate.await();
                        target.start();
                    } catch (Throwable e) {
                        failures.add(e);
                    }
                }
            });
            workers.add(worker);
            worker.start();
        }
        gate.countDown();
        for (Thread worker : workers) {
            worker.join(10000L);
        }
        plugin = plugins.get(0);

        assertTrue("并发 start 不应抛异常: " + failures, failures.isEmpty());
        assertTrue("装配状态应已置位", SmsChannelRegistry.isStarted());
        assertEquals("注入单例必须是注册表的稳定代理",
                SmsChannelRegistry.proxy(), AopKit.get().getAopFactory().get(SmsClient.class));
        assertEquals("并发装配后发送应可用", "OK:ak",
                SmsKit.use().send("13800138000", "SMS_001", null).message());
    }

    /**
     * 安装返回预设成功响应的 mock 发送内核（响应数据带固定流水号）。
     */
    private static void installMock() {
        final SmsResponse response = new SmsResponse();
        response.setSuccess(true);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("BizId", "9006190001");
        data.put("Message", "OK");
        response.setData(data);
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
