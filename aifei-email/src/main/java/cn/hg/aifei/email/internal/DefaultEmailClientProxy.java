/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal;

import cn.hg.aifei.email.EmailClient;
import cn.hg.aifei.email.EmailException;
import cn.hg.aifei.email.EmailMessage;

/**
 * 注入用动态委托代理（非承诺实现层构件）：实现 {@link EmailClient} 但不缓存具体客户端。
 *
 * <p>每次调用都经 {@link EmailChannelManager#defaultClient()} 现取当前注册表的默认通道客户端再委托，
 * 故装配 → 停止 → 重新装配（配置变更）后，注入单例自动指向新装配的发送实例，无需重启应用；
 * 停止后调用同样触发「插件未启动或已停止」失败，不会出现持有旧实例仍发送成功的假象。</p>
 */
public final class DefaultEmailClientProxy implements EmailClient {

    /**
     * 委托当前默认通道客户端发送。
     *
     * @param message 邮件消息
     * @throws EmailException 插件未启动或已停止、参数非法、地址非法、SMTP 错误、网络异常
     */
    @Override
    public void send(EmailMessage message) {
        EmailChannelManager.defaultClient().send(message);
    }

    /**
     * 委托当前默认通道客户端，返回其通道标识。
     *
     * @return 当前默认通道标识
     * @throws EmailException 插件未启动或已停止
     */
    @Override
    public String channelName() {
        return EmailChannelManager.defaultClient().channelName();
    }
}
