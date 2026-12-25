/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal.smtp;

/**
 * 测试用桥接类（仅存在于测试源码，不进主 JAR、不计入公共面）：把适配层的包级注入点暴露给根测试包。
 *
 * <p>生产代码不得依赖本类；其存在只是为了让测试与示例工程无需反射即可替换 MIME 发送函数、
 * 以及以指定类加载器触发依赖探测。</p>
 */
public final class TestHooks {

    /**
     * 私有构造：桥接类不允许实例化。
     */
    private TestHooks() {
    }

    /**
     * 安装 MIME 发送函数（模拟 SMTP 传输）。
     *
     * @param transport 发送函数，{@code null} 等同恢复默认发送
     */
    public static void installTransport(SmtpEmailClient.Transport transport) {
        SmtpClientFactory.setTransport(transport);
    }

    /**
     * 恢复默认 MIME 发送函数（{@code javax.mail.Transport.send}）。
     */
    public static void resetTransport() {
        SmtpClientFactory.setTransport(null);
    }

    /**
     * 以指定类加载器执行依赖探测（用于模拟依赖缺失）。
     *
     * @param loader 类加载器
     */
    public static void requireMail(ClassLoader loader) {
        EmailDeps.requireMail(loader);
    }
}
