/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.aifei.util.Prop;
import cn.hg.aifei.email.aifei.EmailPlugin;
import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.EmailErrors;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import cn.hg.aifei.email.support.FakeEmailTransport;
import cn.hg.aifei.email.support.TestProps;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import javax.mail.AuthenticationFailedException;
import javax.mail.MessagingException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 异常契约：逐字消息、统一前缀、cause 保留、异常链判据与消息不含第三方类型名。
 *
 * <p>发送期失败由模拟传输抛出真实 JavaMail 异常构造，异常链含 {@link java.io.IOException} 判为网络错误，
 * 否则判为 SMTP 错误；消息正文只取异常链最深层的非空描述。</p>
 */
public class ExceptionContractTest {

    private static final String NOTICE_HOST = "smtp.notice.test";
    private static final String NOT_STARTED =
            "email: plugin not started or stopped, call EmailPlugin.start() first";

    private FakeEmailTransport transport;
    private Prop prop;
    private EmailPlugin plugin;

    /**
     * 装配单通道并安装模拟传输，供各用例按需预置发送期失败。
     */
    @Before
    public void setUp() {
        EmailChannelManager.clear();
        transport = new FakeEmailTransport();
        TestHooks.installTransport(transport);
        prop = TestProps.singleChannel(NOTICE_HOST);
        plugin = new EmailPlugin(prop);
        plugin.start();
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

    /** 装配入口配置源为空时的逐字消息。 */
    @Test
    public void propNullMessage() {
        try {
            new EmailPlugin(null);
            fail("配置源为空时必须立即失败");
        } catch (EmailException e) {
            assertEquals("email: prop can not be null", e.getMessage());
        }
    }

    /** 发送消息为空的逐字消息。 */
    @Test
    public void messageNullMessage() {
        assertMessage("email: message must not be null", new Runnable() {
            @Override
            public void run() {
                EmailKit.use("notice").send(null);
            }
        });
    }

    /** 收件人列表为空的逐字消息（构建期校验）。 */
    @Test
    public void emptyRecipientsMessage() {
        try {
            EmailMessage.builder().subject("hello").body("body").build();
            fail("收件人为空时必须拒绝");
        } catch (EmailException e) {
            assertEquals("email: recipient list must not be empty", e.getMessage());
        }
    }

    /** 主题为空白时的逐字消息（构建期校验）。 */
    @Test
    public void blankSubjectMessage() {
        try {
            EmailMessage.builder().to("x@buyer.test").subject("   ").body("body").build();
            fail("主题为空白时必须拒绝");
        } catch (EmailException e) {
            assertEquals("email: subject must not be blank", e.getMessage());
        }
    }

    /** 未装配状态下调用门面（清空注册表等价于未装配）的逐字消息。 */
    @Test
    public void notStartedMessage() {
        EmailChannelManager.clear();
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });
        assertMessage(NOT_STARTED, new Runnable() {
            @Override
            public void run() {
                EmailKit.use();
            }
        });
    }

    /** 通道不存在的逐字消息，通道名为空时以占位符显示。 */
    @Test
    public void channelNotFoundMessage() {
        assertMessage("email: channel not found: ghost", new Runnable() {
            @Override
            public void run() {
                EmailKit.use("ghost");
            }
        });
        assertMessage("email: channel not found: <empty>", new Runnable() {
            @Override
            public void run() {
                EmailKit.use(null);
            }
        });
    }

    /** 收件人地址非法的逐字消息。 */
    @Test
    public void invalidAddressMessage() {
        final EmailMessage message = EmailMessage.builder().to("bad address").subject("地址").body("正文").build();
        assertMessage("email: invalid address: bad address", new Runnable() {
            @Override
            public void run() {
                EmailKit.send(message);
            }
        });
    }

    /** SMTP 返回错误保留 cause 且消息逐字，消息不含第三方类型名。 */
    @Test
    public void smtpErrorMessageKeepsCause() {
        final AuthenticationFailedException root = new AuthenticationFailedException("535 auth failed");
        transport.failWith(root);

        EmailException exception = catchEmailException(new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });

        assertEquals("email: smtp error on channel notice, cause: 535 auth failed", exception.getMessage());
        assertSame("cause 必须是被捕获的原异常", root, exception.getCause());
        assertNoThirdPartyTypeName(exception.getMessage());
    }

    /** 外层包装异常的消息不被采用，只取异常链最深层的非空描述。 */
    @Test
    public void smtpErrorUsesDeepestCauseMessage() {
        final MessagingException failure =
                new MessagingException("send failed", new AuthenticationFailedException("535 auth failed"));
        transport.failWith(failure);

        EmailException exception = catchEmailException(new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });

        assertEquals("email: smtp error on channel notice, cause: 535 auth failed", exception.getMessage());
        assertSame("cause 必须是被捕获的原异常", failure, exception.getCause());
        assertNoThirdPartyTypeName(exception.getMessage());
    }

    /** 异常链含网络异常时判为网络错误，原因链完整保留。 */
    @Test
    public void networkErrorMessageKeepsCause() {
        final MessagingException failure =
                new MessagingException("send failed", new SocketException("connection reset"));
        transport.failWith(failure);

        EmailException exception = catchEmailException(new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });

        assertEquals("email: network error on channel notice, cause: connection reset", exception.getMessage());
        assertSame("cause 必须是被捕获的原异常", failure, exception.getCause());
        assertTrue("原因链中应可遍历到网络异常", chainContains(exception, SocketException.class));
        assertNoThirdPartyTypeName(exception.getMessage());
    }

    /** next 异常链上的网络异常同样判为网络错误。 */
    @Test
    public void networkErrorThroughNextExceptionChain() {
        final MessagingException failure = new MessagingException("send failed");
        failure.setNextException(new SocketTimeoutException("read timed out"));
        transport.failWith(failure);

        EmailException exception = catchEmailException(new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });

        assertEquals("email: network error on channel notice, cause: read timed out", exception.getMessage());
        assertSame("cause 必须是被捕获的原异常", failure, exception.getCause());
        assertTrue("next 链上的网络异常应可遍历到", chainContains(exception, SocketTimeoutException.class));
        assertNoThirdPartyTypeName(exception.getMessage());
    }

    /** 异常链没有任何可用描述时以占位符显示原因，仍判为 SMTP 错误。 */
    @Test
    public void smtpErrorWithoutCauseMessageShowsPlaceholder() {
        transport.failWith(new MessagingException());

        EmailException exception = catchEmailException(new Runnable() {
            @Override
            public void run() {
                EmailKit.send(plainMessage());
            }
        });

        assertEquals("email: smtp error on channel notice, cause: <empty>", exception.getMessage());
        assertNoThirdPartyTypeName(exception.getMessage());
    }

    /** 十二条消息逐字稳定、统一前缀，且正文不泄漏第三方类型名。 */
    @Test
    public void allTwelveMessagesAreVerbatim() {
        String[] actual = new String[] {
            EmailErrors.propNull().getMessage(),
            EmailErrors.messageNull().getMessage(),
            EmailErrors.emptyRecipients().getMessage(),
            EmailErrors.blankSubject().getMessage(),
            EmailErrors.requiredConfig("email.<name>.host", null).getMessage(),
            EmailErrors.invalidConfig("email.notice.port", "abc",
                    "must be an integer between 1 and 65535").getMessage(),
            EmailErrors.notStarted().getMessage(),
            EmailErrors.channelNotFound("ghost").getMessage(),
            EmailErrors.dependencyMissing().getMessage(),
            EmailErrors.invalidAddress("bad address").getMessage(),
            EmailErrors.smtpError("notice", new MessagingException("535 auth failed")).getMessage(),
            EmailErrors.networkError("notice", new SocketException("connection reset")).getMessage()
        };
        String[] expected = new String[] {
            "email: prop can not be null",
            "email: message must not be null",
            "email: recipient list must not be empty",
            "email: subject must not be blank",
            "email: config email.<name>.host is required but was: <empty>",
            "email: config email.notice.port is invalid but was: abc,"
                    + " reason: must be an integer between 1 and 65535",
            "email: plugin not started or stopped, call EmailPlugin.start() first",
            "email: channel not found: ghost",
            "email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies",
            "email: invalid address: bad address",
            "email: smtp error on channel notice, cause: 535 auth failed",
            "email: network error on channel notice, cause: connection reset"
        };
        assertEquals("消息条数与期望一致", expected.length, actual.length);
        for (int i = 0; i < expected.length; i++) {
            assertNotNull(actual[i]);
            assertEquals("第 " + (i + 1) + " 条消息必须逐字相符", expected[i], actual[i]);
            assertTrue("消息必须以统一前缀开头: " + actual[i], actual[i].startsWith("email: "));
            if (i != 8) {
                assertNoThirdPartyTypeName(actual[i]);
            }
        }
        assertTrue("依赖缺失消息必须给出引入坐标", actual[8].contains("com.sun.mail:javax.mail:1.6.2"));
    }

    // ---------------------------------------------------------------- 工具方法

    /**
     * 断言动作抛出的异常消息逐字相符。
     *
     * @param expected 期望的异常消息
     * @param action   待执行动作
     */
    private static void assertMessage(String expected, Runnable action) {
        assertEquals(expected, catchEmailException(action).getMessage());
    }

    /**
     * 执行动作并返回其抛出的模块异常。
     *
     * @param action 待执行动作
     * @return 模块异常
     */
    private static EmailException catchEmailException(Runnable action) {
        try {
            action.run();
            fail("应抛出 EmailException");
            return null;
        } catch (EmailException e) {
            return e;
        }
    }

    /**
     * 判定某类型是否出现在 {@code getCause()} 或 {@code getNextException()} 两条异常链上。
     *
     * @param error 起始异常
     * @param type  目标类型
     * @return 链上存在该类型时为 {@code true}
     */
    private static boolean chainContains(Throwable error, Class<? extends Throwable> type) {
        return chainContains(error, type, 0);
    }

    /**
     * 在深度上限内递归判定异常链上是否存在目标类型。
     *
     * @param error 起始异常
     * @param type  目标类型
     * @param depth 当前深度
     * @return 链上存在该类型时为 {@code true}
     */
    private static boolean chainContains(Throwable error, Class<? extends Throwable> type, int depth) {
        if (error == null || depth > 16) {
            return false;
        }
        if (type.isInstance(error)) {
            return true;
        }
        if (error instanceof MessagingException
                && chainContains(((MessagingException) error).getNextException(), type, depth + 1)) {
            return true;
        }
        return chainContains(error.getCause(), type, depth + 1);
    }

    /**
     * 断言消息正文不含第三方 / 框架类型名。
     *
     * @param message 异常消息
     */
    private static void assertNoThirdPartyTypeName(String message) {
        assertFalse("消息不得含邮件协议类型名: " + message, message.contains("javax.mail"));
        assertFalse("消息不得含邮件协议实现类名: " + message, message.contains("com.sun.mail"));
        assertFalse("消息不得含框架类型名: " + message, message.contains("cn.aifei"));
        assertFalse("消息不得含网络异常类名: " + message, message.contains("java.net"));
        assertFalse("消息不得含异常类名: " + message, message.contains("Exception"));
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
