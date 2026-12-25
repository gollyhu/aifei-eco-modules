/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import cn.hg.aifei.email.support.IsolatedClassLoaders;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 依赖缺失：邮件内核或其激活框架不可见时可读失败，不裸抛链接错误。
 *
 * <p>以真实类加载行为屏蔽内核包触发探测失败，不改任何全局状态。</p>
 */
public class DependencyMissingTest {

    private static final String MISSING_MESSAGE = "email: com.sun.mail:javax.mail:1.6.2 is required,"
            + " add it to your dependencies";

    /**
     * 清理共享装配状态与发送函数注入点。
     */
    @After
    public void tearDown() {
        EmailChannelManager.clear();
        TestHooks.resetTransport();
    }

    /** 邮件内核不可见时抛统一异常，消息含依赖坐标与引入提示，不泄漏链接错误类名。 */
    @Test
    public void reportsMissingMailCoreAsReadableException() {
        try {
            TestHooks.requireMail(IsolatedClassLoaders.blockingMailCore());
            fail("内核缺失时依赖探测必须失败");
        } catch (Throwable error) {
            assertTrue("必须是模块统一异常而不是链接错误: " + error.getClass().getName(),
                    error instanceof EmailException);
            EmailException exception = (EmailException) error;
            assertEquals(MISSING_MESSAGE, exception.getMessage());
            assertTrue("消息须含依赖坐标", exception.getMessage().contains("com.sun.mail:javax.mail:1.6.2"));
            assertTrue("消息须含引入提示", exception.getMessage().contains("add it to your dependencies"));
            assertEquals("不得泄漏链接错误类名", -1, exception.getMessage().indexOf("NoClassDefFoundError"));
            assertEquals("不得泄漏类未找到异常类名", -1, exception.getMessage().indexOf("ClassNotFoundException"));
            assertNull("依赖缺失不携带底层原因", exception.getCause());
        }
        assertFalse("依赖缺失后不得留下装配状态", EmailChannelManager.isStarted());
    }

    /** 邮件协议包可见但激活框架缺失时同样报告依赖缺失。 */
    @Test
    public void reportsMissingActivationFramework() {
        try {
            TestHooks.requireMail(IsolatedClassLoaders.blockingActivation());
            fail("激活框架缺失时依赖探测必须失败");
        } catch (EmailException e) {
            assertEquals(MISSING_MESSAGE, e.getMessage());
        }
    }

    /** 依赖齐全时探测通过（防「恒失败」假通过）。 */
    @Test
    public void passesWhenMailCoreIsPresent() {
        TestHooks.requireMail(DependencyMissingTest.class.getClassLoader());
        assertNotNull("测试类路径上应能加载邮件协议类",
                load("javax.mail.Session", DependencyMissingTest.class.getClassLoader()));
    }

    /** 隔离类加载器确实屏蔽了内核类与激活框架类（验证隔离手段本身有效）。 */
    @Test
    public void isolatedLoaderReallyHidesMailCore() {
        ClassLoader blockingMail = IsolatedClassLoaders.blockingMailCore();
        assertNull(load("javax.mail.Session", blockingMail));
        assertNull(load("javax.activation.DataHandler", blockingMail));

        ClassLoader blockingActivation = IsolatedClassLoaders.blockingActivation();
        assertNotNull("只屏蔽激活框架时邮件协议类仍应可见", load("javax.mail.Session", blockingActivation));
        assertNull(load("javax.activation.DataHandler", blockingActivation));
    }

    /** 依赖缺失不会表现为「装配静默成功」。 */
    @Test
    public void missingDependencyIsNeverSilent() {
        boolean failed = false;
        try {
            TestHooks.requireMail(IsolatedClassLoaders.blockingMailCore());
        } catch (EmailException e) {
            failed = true;
        }
        assertTrue(failed);
        assertFalse("依赖缺失后不应留下装配状态", EmailChannelManager.isStarted());
        assertTrue("依赖缺失后注册表必须为空", EmailChannelManager.snapshot().isEmpty());
        assertNull(EmailChannelManager.defaultChannelName());
    }

    /**
     * 尝试以指定类加载器加载类。
     *
     * @param className 类全限定名
     * @param loader    类加载器
     * @return 类对象，加载失败时为 {@code null}
     */
    private static Class<?> load(String className, ClassLoader loader) {
        try {
            return Class.forName(className, false, loader);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }
}
