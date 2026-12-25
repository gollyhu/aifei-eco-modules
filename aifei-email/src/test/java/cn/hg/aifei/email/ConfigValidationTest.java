/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.aifei.util.Prop;
import cn.hg.aifei.email.aifei.EmailPlugin;
import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.smtp.SmtpAccount;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import cn.hg.aifei.email.support.TestProps;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 配置校验：通道发现、键形状、通道名与选项白名单、必填项、端口与 TLS 取值、认证条件项、默认通道。
 *
 * <p>配置键解析方法为包内可见，故全部经装配入口间接验证：启动成功即配置合法，启动异常的消息逐字断言。</p>
 */
public class ConfigValidationTest {

    private static final String NOTICE_HOST = "smtp.notice.test";
    private static final String MARKET_HOST = "smtp.market.test";

    /**
     * 清空进程内通道注册表，保证用例互不影响。
     */
    @Before
    public void setUp() {
        EmailChannelManager.clear();
    }

    /**
     * 清理共享装配状态与发送函数注入点。
     */
    @After
    public void tearDown() {
        EmailChannelManager.clear();
        TestHooks.resetTransport();
    }

    /** 没有任何通道键时以占位键报必填缺失。 */
    @Test
    public void rejectsEmptyConfigWhenNoChannelDeclared() {
        assertStartMessage(TestProps.empty(), "email: config email.<name>.host is required but was: <empty>");
    }

    /** 通道缺少主机键。 */
    @Test
    public void rejectsMissingHostKey() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.remove(prop, "email.notice.host");
        assertStartMessage(prop, "email: config email.notice.host is required but was: <empty>");
    }

    /** 通道主机键为空白值，原值显示占位符。 */
    @Test
    public void rejectsBlankHostValue() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "email.notice.host", "   ");
        assertStartMessage(prop, "email: config email.notice.host is required but was: <empty>");
    }

    /** 通道缺少发件地址键。 */
    @Test
    public void rejectsMissingFromKey() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.remove(prop, "email.notice.from");
        assertStartMessage(prop, "email: config email.notice.from is required but was: <empty>");
    }

    /** 键缺少选项段（只有前缀与通道名）。 */
    @Test
    public void rejectsKeyWithoutOptionSegment() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "email.notice", "x");
        assertStartMessage(prop, "email: config email.notice is invalid but was: x,"
                + " reason: expected email.<name>.<option>");
    }

    /** 键的选项段为空或含多余分段。 */
    @Test
    public void rejectsKeyWithMalformedSegments() {
        Prop emptyName = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(emptyName, "email..host", "smtp.extra.test");
        assertStartMessage(emptyName, "email: config email..host is invalid but was: smtp.extra.test,"
                + " reason: expected email.<name>.<option>");

        Prop extraSegment = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(extraSegment, "email.notice.host.extra", "x");
        assertStartMessage(extraSegment, "email: config email.notice.host.extra is invalid but was: x,"
                + " reason: expected email.<name>.<option>");
    }

    /** 通道名含非法字符。 */
    @Test
    public void rejectsInvalidChannelName() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "email.bad$name.host", "smtp.bad.test");
        assertStartMessage(prop, "email: config email.bad$name.host is invalid but was: smtp.bad.test,"
                + " reason: invalid channel name");
    }

    /** 选项不在白名单（含已删除的旧键名）。 */
    @Test
    public void rejectsUnknownOption() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "email.notice.smtp-server", "smtp.legacy.test");
        assertStartMessage(prop, "email: config email.notice.smtp-server is invalid but was: smtp.legacy.test,"
                + " reason: unknown option");
    }

    /** 端口非整数。 */
    @Test
    public void rejectsNonNumericPort() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "email.notice.port", "abc");
        assertStartMessage(prop, "email: config email.notice.port is invalid but was: abc,"
                + " reason: must be an integer between 1 and 65535");
    }

    /** 端口越界（下界 0 与上界 65536 均拒绝）。 */
    @Test
    public void rejectsPortOutOfRange() {
        Prop zero = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(zero, "email.notice.port", "0");
        assertStartMessage(zero, "email: config email.notice.port is invalid but was: 0,"
                + " reason: must be an integer between 1 and 65535");

        Prop tooLarge = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(tooLarge, "email.notice.port", "65536");
        assertStartMessage(tooLarge, "email: config email.notice.port is invalid but was: 65536,"
                + " reason: must be an integer between 1 and 65535");
    }

    /** TLS 取值不在三值之内。 */
    @Test
    public void rejectsInvalidTlsValue() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "email.notice.tls", "true");
        assertStartMessage(prop, "email: config email.notice.tls is invalid but was: true,"
                + " reason: must be one of ssl, starttls, none");
    }

    /** 填了认证用户名却未填密码。 */
    @Test
    public void rejectsUsernameWithoutPassword() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.remove(prop, "email.notice.password");
        assertStartMessage(prop, "email: config email.notice.password is required but was: <empty>");
    }

    /** 多通道未声明默认通道。 */
    @Test
    public void rejectsMultipleChannelsWithoutDefaultChannel() {
        Prop prop = TestProps.twoChannels(NOTICE_HOST, MARKET_HOST);
        TestProps.remove(prop, "email.default-channel");
        assertStartMessage(prop, "email: config email.default-channel is invalid but was: <empty>,"
                + " reason: required when multiple channels are declared");
    }

    /** 默认通道名不在已声明通道集合内。 */
    @Test
    public void rejectsUnknownDefaultChannel() {
        Prop prop = TestProps.twoChannels(NOTICE_HOST, MARKET_HOST);
        TestProps.set(prop, "email.default-channel", "ghost");
        assertStartMessage(prop, "email: config email.default-channel is invalid but was: ghost,"
                + " reason: unknown channel");
    }

    /** 单通道无需声明默认通道，唯一通道即默认通道。 */
    @Test
    public void acceptsSingleChannelWithoutDefaultChannel() {
        start(TestProps.singleChannel(NOTICE_HOST));

        assertEquals("notice", EmailChannelManager.defaultChannelName());
        assertTrue(EmailChannelManager.isStarted());
        assertEquals(1, EmailKit.channels().size());
        assertTrue(EmailKit.channels().contains("notice"));
        assertEquals("notice", EmailKit.use().channelName());
    }

    /** 多通道显式声明默认通道后按声明取默认通道，两个通道都可取用。 */
    @Test
    public void acceptsMultipleChannelsWithExplicitDefaultChannel() {
        Prop prop = TestProps.twoChannels(NOTICE_HOST, MARKET_HOST);
        TestProps.set(prop, "email.default-channel", "marketing");
        start(prop);

        assertEquals("marketing", EmailChannelManager.defaultChannelName());
        assertEquals("marketing", EmailKit.use().channelName());
        assertEquals("notice", EmailKit.use("notice").channelName());
        assertEquals(2, EmailKit.channels().size());
    }

    /** 只写两个必填键时端口与 TLS 取默认值、不启用认证，启动成功。 */
    @Test
    public void acceptsMinimalChannelConfigUsingDefaults() {
        Prop prop = TestProps.empty();
        TestProps.appendMinimalChannel(prop, "notice", NOTICE_HOST, "a@notice.test");
        start(prop);

        assertEquals("notice", EmailChannelManager.defaultChannelName());
        assertEquals("notice", EmailKit.use().channelName());
    }

    /** 不以配置前缀开头的键不参与本模块校验，也不影响合法装配。 */
    @Test
    public void ignoresKeysOutsideConfigPrefix() {
        Prop prop = TestProps.singleChannel(NOTICE_HOST);
        TestProps.set(prop, "sms.default-channel", "ali");
        TestProps.set(prop, "server.port", "8080");
        TestProps.set(prop, "emailx.host", "smtp.other.test");
        start(prop);

        assertEquals("notice", EmailChannelManager.defaultChannelName());
        assertEquals(1, EmailKit.channels().size());
    }

    /** 通道配置值对象：空白归一为未设置，未启用认证时丢弃密码。 */
    @Test
    public void normalizesChannelConfigValues() {
        SmtpAccount account = new SmtpAccount("notice", " smtp.notice.test ", 465, SmtpAccount.Tls.STARTTLS,
                "   ", "secret", " a@notice.test ", "  ");

        assertEquals("smtp.notice.test", account.host());
        assertEquals("a@notice.test", account.from());
        assertNull("空白用户名视为未启用认证", account.username());
        assertNull("未启用认证时不得保留密码", account.password());
        assertNull("空白显示名视为未设置", account.nickName());
        assertEquals(SmtpAccount.Tls.STARTTLS, account.tls());
        assertEquals(3, SmtpAccount.Tls.values().length);
    }

    // ---------------------------------------------------------------- 工具方法

    /**
     * 以装配入口启动一次装配。
     *
     * @param prop 配置源
     */
    private static void start(Prop prop) {
        new EmailPlugin(prop).start();
    }

    /**
     * 断言装配启动失败且异常消息逐字相符、失败后不留装配状态。
     *
     * @param prop     配置源
     * @param expected 期望的异常消息
     */
    private static void assertStartMessage(Prop prop, String expected) {
        try {
            new EmailPlugin(prop).start();
            fail("配置非法时启动必须失败: " + expected);
        } catch (EmailException e) {
            assertEquals(expected, e.getMessage());
        }
        assertFalse("启动失败后不得留下装配状态", EmailChannelManager.isStarted());
        assertTrue("启动失败后注册表必须为空", EmailChannelManager.snapshot().isEmpty());
    }
}
