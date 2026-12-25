/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.demo.mock;

import cn.hg.aifei.email.internal.smtp.DemoEmailMockBridge;

/**
 * 安装 mock MIME 发送函数：经同包桥接调用适配层注入点，使 demo 全程零外网。
 *
 * <p>必须在 {@code EmailPlugin.start()} 之前调用（发送期按注入函数分发 MIME 消息时生效）。</p>
 */
public final class MockEmailInstaller {

    private static final MockEmailTransport TRANSPORT = new MockEmailTransport();

    private MockEmailInstaller() {
    }

    /**
     * 安装「捕获 MIME 摘要」发送函数，替代真实 SMTP 投递。
     */
    public static void install() {
        DemoEmailMockBridge.installTransport(TRANSPORT);
        System.out.println("[aifei-email-demo] 已安装捕获型 Transport：零外网、零真实邮件");
    }

    /**
     * @return 捕获型发送函数实例（供服务读取最近一次 MIME 摘要与捕获数量）
     */
    public static MockEmailTransport transport() {
        return TRANSPORT;
    }
}
