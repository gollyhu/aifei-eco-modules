/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal.smtp;

/**
 * demo 桥接类：与适配层同包（split package），直接调用包级注入点，**不使用反射**。
 *
 * <p>命名以 {@code Demo} 前缀标明仅随示例工程编译、不进入库 JAR；生产代码不得依赖本类。</p>
 */
public final class DemoMailMockBridge {

    private DemoMailMockBridge() {
    }

    /**
     * 安装 MIME 发送函数（demo 用它把真实 SMTP 发送替换为零外网捕获）；传 {@code null} 恢复默认发送。
     *
     * @param transport 发送函数
     */
    public static void installTransport(SmtpEmailClient.Transport transport) {
        SmtpClientFactory.setTransport(transport);
    }

    /**
     * 以指定类加载器执行依赖探测（demo 用它模拟「未引入 javax.mail」）。
     *
     * @param loader 类加载器
     */
    public static void requireMail(ClassLoader loader) {
        EmailDeps.requireMail(loader);
    }
}
