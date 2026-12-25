/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.hg.aifei.email.internal.EmailChannelManager;
import java.util.Set;

/**
 * 邮件静态门面（有状态 Kit）：<b>须先完成 {@code EmailPlugin.start()} 装配</b>方可调用。
 *
 * <p>未装配或已停止时调用抛 {@link EmailException}（插件未启动或已停止）；本类只做委托，
 * 不持有客户端实例、不缓存状态。</p>
 */
public final class EmailKit {

    private EmailKit() {
    }

    /**
     * 取默认通道客户端（单通道即唯一通道，多通道由 {@code email.default-channel} 指定）。
     *
     * @return 默认通道客户端
     * @throws EmailException 插件未启动或已停止、默认通道未登记
     */
    public static EmailClient use() {
        return EmailChannelManager.defaultClient();
    }

    /**
     * 按通道标识取命名通道客户端。
     *
     * @param channelName 通道标识（{@code email.<name>.*} 的 {@code <name>}）
     * @return 命名通道客户端
     * @throws EmailException 插件未启动或已停止、通道不存在
     */
    public static EmailClient use(String channelName) {
        return EmailChannelManager.use(channelName);
    }

    /**
     * 返回已装配的通道标识集合（不可变）。
     *
     * @return 通道标识集合（无序，顺序不保证）
     * @throws EmailException 插件未启动或已停止
     */
    public static Set<String> channels() {
        return EmailChannelManager.channels();
    }

    /**
     * 便捷发送，等价于 {@code use().send(message)}。
     *
     * @param message 邮件消息
     * @throws EmailException 插件未启动或已停止、参数非法、地址非法、SMTP 错误、网络异常
     */
    public static void send(EmailMessage message) {
        use().send(message);
    }
}
