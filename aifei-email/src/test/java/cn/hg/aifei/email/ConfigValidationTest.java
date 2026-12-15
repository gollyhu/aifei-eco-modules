/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.aifei.util.Prop;
import cn.hg.aifei.email.aifei.EmailPlugin;
import cn.hg.aifei.email.internal.MailClients;
import cn.hg.aifei.email.internal.MailProviderRegistry;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import cn.hg.aifei.email.support.IsolatedClassLoaders;
import cn.hg.aifei.email.support.RecordingClientFactory;
import cn.hg.aifei.email.support.TestProps;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 配置校验（异常场景 3 / 4 / 7 / 9 / 13）：实例发现与声明、必填项、整数项、扩展实例名规则、Provider 缺失。
 *
 * <p>配置解析方法为包内可见，故本类经装配入口间接验证。</p>
 */
public class ConfigValidationTest {

    private static final String QQ_SERVER = "smtp.qq.test";
    private static final String CORP_SERVER = "smtp.corp.test";

    private RecordingClientFactory factory;

    /**
     * 安装模拟内核客户端，避免装配期真实联网。
     */
    @Before
    public void setUp() {
        MailClients.clear();
        MailProviderRegistry.reset();
        factory = new RecordingClientFactory();
        TestHooks.installClientFactory(factory);
    }

    /**
     * 清理共享状态与注入点。
     */
    @After
    public void tearDown() {
        MailClients.clear();
        TestHooks.resetClientFactory();
        MailProviderRegistry.reset();
    }

    /** 场景 4：空配置缺少主实例必填项。 */
    @Test
    public void rejectsMissingMainConfig() {
        assertStartMessage(TestProps.empty(),
                "email: config email.smtp-server is required but was: <empty>");
    }

    /** 场景 4：主实例必填项缺失（消息含完整键名与原值占位）。 */
    @Test
    public void rejectsMissingRequiredKey() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.remove(prop, "email.from-address");
        assertStartMessage(prop, "email: config email.from-address is required but was: <empty>");
    }

    /** 场景 4：主实例必填项为空白值（原值显示占位符）。 */
    @Test
    public void rejectsBlankRequiredKey() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.username", "   ");
        assertStartMessage(prop, "email: config email.username is required but was: <empty>");
    }

    /** 场景 4：已声明扩展实例的必填项缺失。 */
    @Test
    public void rejectsMissingExtensionRequiredKey() {
        Prop prop = TestProps.twoChannels(QQ_SERVER, CORP_SERVER);
        TestProps.remove(prop, "email.corp.from-address");
        assertStartMessage(prop, "email: config email.corp.from-address is required but was: <empty>");
    }

    /** 场景 9：整数项格式非法（主实例重试间隔）。 */
    @Test
    public void rejectsNonNumericRetryInterval() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.retry-interval", "five");
        assertStartMessage(prop, "email: config email.retry-interval must be an integer but was: five");
    }

    /** 场景 9：整数项格式非法（扩展实例最大重试次数）。 */
    @Test
    public void rejectsNonNumericMaxRetries() {
        Prop prop = TestProps.twoChannels(QQ_SERVER, CORP_SERVER);
        TestProps.set(prop, "email.corp.max-retries", "3.5");
        assertStartMessage(prop, "email: config email.corp.max-retries must be an integer but was: 3.5");
    }

    /** 场景 7：扩展实例名含点号。 */
    @Test
    public void rejectsChannelNameWithDot() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.channelNames", "bad.name");
        assertStartMessage(prop, "email: config email.channelNames is invalid but was: bad.name,"
                + " reason: channel name must not contain '.', '=', ':' or whitespace: bad.name");
    }

    /** 场景 7：扩展实例名占用保留字。 */
    @Test
    public void rejectsReservedChannelName() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.channelNames", "port");
        assertStartMessage(prop, "email: config email.channelNames is invalid but was: port,"
                + " reason: channel name is reserved: port");
    }

    /** 场景 7：扩展实例名不得占用主实例标识。 */
    @Test
    public void rejectsMainInstanceNameAsExtension() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.channelNames", "__MAIN__");
        assertStartMessage(prop, "email: config email.channelNames is invalid but was: __MAIN__,"
                + " reason: channel name must not be __MAIN__: __MAIN__");
    }

    /** 场景 7：扩展实例名重复。 */
    @Test
    public void rejectsDuplicateChannelName() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.channelNames", "corp,corp");
        assertStartMessage(prop, "email: config email.channelNames is invalid but was: corp,corp,"
                + " reason: duplicate channel name: corp");
    }

    /** 场景 7：扩展实例名单含空项。 */
    @Test
    public void rejectsBlankChannelNameItem() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.channelNames", "corp,,ali");
        assertStartMessage(prop, "email: config email.channelNames is invalid but was: corp,,ali,"
                + " reason: channel name must not be blank");
    }

    /** 单实例（仅主实例）无需 channelNames，默认通道恒为主实例。 */
    @Test
    public void acceptsSingleMainWithoutChannelNames() {
        start(TestProps.singleChannel(QQ_SERVER));

        assertEquals("__MAIN__", MailClients.defaultChannelName());
        assertEquals(1, MailKit.channels().size());
        assertTrue(MailKit.channels().contains("__MAIN__"));
        assertEquals("__MAIN__", MailKit.defaultClient().channelName());
    }

    /** 扩展实例按 channelNames 声明顺序装配，主实例恒在首位。 */
    @Test
    public void declaresExtensionChannelsInOrder() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.channelNames", "corp,ali");
        TestProps.appendValidChannel(prop, "corp", CORP_SERVER, "587", "b@corp.test");
        TestProps.appendValidChannel(prop, "ali", "smtp.ali.test", "465", "c@ali.test");
        start(prop);

        assertEquals(Arrays.asList("__MAIN__", "corp", "ali"),
                new ArrayList<String>(MailKit.channels()));
        assertNotNull(factory.clientFor(QQ_SERVER));
        assertNotNull(factory.clientFor(CORP_SERVER));
        assertNotNull(factory.clientFor("smtp.ali.test"));
        assertEquals("corp", MailKit.use("corp").channelName());
    }

    /** 未在 channelNames 声明的扩展配置不参与装配（显式声明优先）。 */
    @Test
    public void ignoresUndeclaredExtensionConfig() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.appendValidChannel(prop, "orphan", "smtp.orphan.test", "465", "d@orphan.test");
        start(prop);

        assertEquals(1, MailKit.channels().size());
        assertFalse(MailKit.channels().contains("orphan"));
    }

    /** 场景 13：Provider 缺失（服务声明资源不可见时真实触发），并断言正常类路径下可发现。 */
    @Test
    public void rejectsMissingProvider() {
        MailProviderRegistry.setDiscoveryClassLoader(IsolatedClassLoaders.hidingMailProviderServices());
        assertStartMessage(TestProps.singleChannel(QQ_SERVER),
                "email: no MailProvider found for type smtp,"
                        + " check META-INF/services/cn.hg.aifei.email.spi.MailProvider");

        MailProviderRegistry.reset();
        assertNotNull("正常类路径下必须能发现 smtp Provider", MailProviderRegistry.getProvider("smtp"));
        assertEquals("smtp", MailProviderRegistry.getProvider("smtp").type());
        assertFalse("失败后不应留下装配状态", MailClients.isStarted());
    }

    /** 未识别键忽略（透传优先）：拼写错误的附加键不影响合法装配。 */
    @Test
    public void ignoresUnknownOptionKeys() {
        Prop prop = TestProps.singleChannel(QQ_SERVER);
        TestProps.set(prop, "email.smtp-servr", "typo.example.test");
        TestProps.set(prop, "email.some-future-option", "value");
        start(prop);

        assertEquals(QQ_SERVER, factory.configFor(QQ_SERVER).getSmtpServer());
        assertEquals("__MAIN__", MailKit.defaultClient().channelName());
    }

    /** 缺省项按设计默认值填充（SSL / 认证 true、重试 5、最大重试 0）。 */
    @Test
    public void appliesConfigDefaults() {
        start(TestProps.singleChannel(QQ_SERVER));

        org.dromara.email.comm.config.MailSmtpConfig config = factory.configFor(QQ_SERVER);
        assertEquals("true", config.getIsSSL());
        assertEquals("true", config.getIsAuth());
        assertEquals(5, config.getRetryInterval());
        assertEquals(0, config.getMaxRetries());
    }

    private void start(Prop prop) {
        EmailPlugin plugin = new EmailPlugin(prop);
        plugin.start();
    }

    private void assertStartMessage(Prop prop, String expected) {
        try {
            new EmailPlugin(prop).start();
            fail("配置非法 / 依赖缺失时启动必须失败: " + expected);
        } catch (MailException e) {
            assertEquals(expected, e.getMessage());
        }
        assertFalse("启动失败后不得留下装配状态", MailClients.isStarted());
    }
}
