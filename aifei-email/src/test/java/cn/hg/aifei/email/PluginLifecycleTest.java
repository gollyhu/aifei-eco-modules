/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.aifei.aop.AopKit;
import cn.aifei.util.Prop;
import cn.hg.aifei.email.aifei.EmailPlugin;
import cn.hg.aifei.email.internal.DefaultEmailClientProxy;
import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import cn.hg.aifei.email.support.FakeEmailTransport;
import cn.hg.aifei.email.support.TestProps;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 装配生命周期：启动即可用、停止后一律拒绝、启停幂等、失败无残留且可恢复、
 * 停止后重新装配对注入代理与已持有客户端的即时生效范围。
 */
public class PluginLifecycleTest {

    private static final String NOTICE_HOST = "smtp.notice.test";
    private static final String MARKET_HOST = "smtp.market.test";
    private static final String NOT_STARTED =
            "email: plugin not started or stopped, call EmailPlugin.start() first";

    private FakeEmailTransport transport;
    private Prop prop;
    private EmailPlugin plugin;

    /**
     * 准备未启动的装配入口与模拟传输，各用例自行控制启停次序。
     */
    @Before
    public void setUp() {
        EmailChannelManager.clear();
        transport = new FakeEmailTransport();
        TestHooks.installTransport(transport);
        prop = TestProps.twoChannels(NOTICE_HOST, MARKET_HOST);
        plugin = new EmailPlugin(prop);
    }

    /**
     * 停止装配并清理共享状态与发送函数注入点。
     */
    @After
    public void tearDown() {
        if (plugin != null) {
            plugin.stop();
        }
        EmailChannelManager.clear();
        TestHooks.resetTransport();
    }

    /** 启动后默认通道、命名通道与通道集合均可用。 */
    @Test
    public void startExposesDefaultAndNamedChannels() {
        plugin.start();

        assertTrue(EmailChannelManager.isStarted());
        assertEquals("notice", EmailChannelManager.defaultChannelName());
        assertEquals("notice", EmailKit.use().channelName());
        assertEquals("marketing", EmailKit.use("marketing").channelName());
        assertEquals(2, EmailKit.channels().size());
        assertTrue(EmailKit.channels().containsAll(Arrays.asList("notice", "marketing")));
    }

    /** 启动幂等：重复启动不重建客户端、不叠加状态。 */
    @Test
    public void startIsIdempotent() {
        plugin.start();
        Map<String, EmailClient> before = EmailChannelManager.snapshot();
        plugin.start();

        assertEquals(before.keySet(), EmailChannelManager.snapshot().keySet());
        assertSame("重复启动不得重建通道客户端", before.get("notice"),
                EmailChannelManager.snapshot().get("notice"));
        assertEquals("notice", EmailKit.use().channelName());
    }

    /** 停止幂等：重复停止无副作用。 */
    @Test
    public void stopIsIdempotent() {
        plugin.start();
        plugin.stop();
        plugin.stop();

        assertFalse(EmailChannelManager.isStarted());
        assertTrue(EmailChannelManager.snapshot().isEmpty());
        assertNull(EmailChannelManager.defaultChannelName());
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.use();
            }
        });
    }

    /** 停止后门面、注入代理与已持有客户端一律拒绝，且不再触发任何发送。 */
    @Test
    public void stopRejectsFacadeProxyAndHeldClient() {
        plugin.start();
        final EmailClient held = EmailKit.use("notice");
        final EmailClient injected = new DefaultEmailClientProxy();
        assertEquals("notice", injected.channelName());
        plugin.stop();

        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.use();
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.use("marketing");
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.channels();
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                injected.send(plainMessage());
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                injected.channelName();
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                held.send(plainMessage());
            }
        });
        assertEquals("停止后不得再触发发送", 0, transport.count());
    }

    /** 启动失败无残留，修正配置后可用同一装配入口重新装配并发送。 */
    @Test
    public void failedStartLeavesNoResidueAndCanRecover() {
        TestProps.remove(prop, "email.marketing.password");
        try {
            plugin.start();
            fail("配置非法时启动必须失败");
        } catch (EmailException e) {
            assertEquals("email: config email.marketing.password is required but was: <empty>", e.getMessage());
        }

        assertFalse("失败后装配状态必须复位", EmailChannelManager.isStarted());
        assertTrue("失败后注册表必须清空", EmailChannelManager.snapshot().isEmpty());
        assertNull("失败后不应留下默认通道", EmailChannelManager.defaultChannelName());
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });

        TestProps.set(prop, "email.marketing.password", "secret");
        plugin.start();

        assertTrue(EmailChannelManager.isStarted());
        EmailKit.send(plainMessage());
        assertEquals(1, transport.count());
        assertEquals("a@notice.test", transport.last().fromAddress());
    }

    /** 停止后重装配生效：改默认通道后门面与命名通道都指向新配置。 */
    @Test
    public void stopThenStartAppliesNewDefaultChannel() {
        plugin.start();
        EmailKit.send(plainMessage());
        assertEquals("a@notice.test", transport.last().fromAddress());

        plugin.stop();
        TestProps.set(prop, "email.default-channel", "marketing");
        plugin.start();

        assertEquals("marketing", EmailChannelManager.defaultChannelName());
        assertEquals("marketing", EmailKit.use().channelName());
        assertEquals("notice", EmailKit.use("notice").channelName());
        EmailKit.send(plainMessage());
        assertEquals("b@market.test", transport.last().fromAddress());
    }

    /** 注入单例为动态委托代理，每次调用现取当前默认通道客户端。 */
    @Test
    public void injectedSingletonDelegatesToDefaultChannel() {
        plugin.start();
        EmailClient injected = AopKit.get().getAopFactory().get(EmailClient.class);

        assertNotNull("装配后应可取得注入的客户端单例", injected);
        assertTrue("注入单例应为动态委托代理", injected instanceof DefaultEmailClientProxy);
        assertEquals("notice", injected.channelName());
        injected.send(plainMessage());
        assertEquals(1, transport.count());
        assertEquals("a@notice.test", transport.last().fromAddress());
    }

    /** 停止后重装配变更默认通道时，注入单例自动指向新配置而无需重新注入。 */
    @Test
    public void injectedSingletonFollowsDefaultChannelAfterRestart() {
        plugin.start();
        EmailClient injected = AopKit.get().getAopFactory().get(EmailClient.class);
        assertEquals("notice", injected.channelName());

        plugin.stop();
        TestProps.set(prop, "email.default-channel", "marketing");
        plugin.start();

        assertEquals("marketing", injected.channelName());
        injected.send(plainMessage());
        assertEquals("b@market.test", transport.last().fromAddress());
    }

    /** 通道集合为不可变快照：调用方不得修改，且与后续停止解耦。 */
    @Test
    public void channelsReturnsImmutableSnapshot() {
        plugin.start();
        Set<String> channels = EmailKit.channels();
        assertEquals(new LinkedHashSet<String>(Arrays.asList("notice", "marketing")), channels);
        try {
            channels.add("ghost");
            fail("通道集合必须不可变");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }

        plugin.stop();
        assertEquals("快照不得随后续状态变化", 2, channels.size());
    }

    // ---------------------------------------------------------------- 工具方法

    /**
     * 断言动作抛出的异常消息逐字相符。
     *
     * @param expected 期望的异常消息
     * @param action   待执行动作
     */
    private static void assertMessage(String expected, Runnable action) {
        try {
            action.run();
            fail("应抛出 EmailException: " + expected);
        } catch (EmailException e) {
            assertEquals(expected, e.getMessage());
        }
    }

    /**
     * 构造一封最小合法消息。
     *
     * @return 邮件消息
     */
    private static EmailMessage plainMessage() {
        return EmailMessage.builder().to("x@buyer.test").subject("hello").body("plain body").build();
    }
}
