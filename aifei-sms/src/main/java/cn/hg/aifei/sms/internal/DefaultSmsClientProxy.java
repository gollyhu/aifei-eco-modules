/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal;

import cn.hg.aifei.sms.SmsClient;
import cn.hg.aifei.sms.SmsException;
import cn.hg.aifei.sms.SmsResult;
import java.util.Map;

/**
 * 注入用动态委托代理（非承诺实现层构件）：实现 {@link SmsClient} 但不缓存具体客户端。
 *
 * <p>每次调用都经 {@link SmsChannelManager#defaultClient()} 现取当前注册表的默认通道客户端再委托，
 * 故装配 → 停止 → 重新装配（换厂商或换凭据）后，注入单例自动指向新装配的发送实例；
 * 停止后调用同样触发「插件未启动或已停止」失败，不会出现持有旧实例仍发送成功的假象。</p>
 */
public final class DefaultSmsClientProxy implements SmsClient {

    /**
     * 委托当前默认通道客户端发送。
     *
     * @param phoneNumber 手机号
     * @param templateId  模板 ID
     * @param variables   模板变量（可为 {@code null} 或空 Map）
     * @return 发送结果
     * @throws SmsException 插件未启动或已停止、参数非法、依赖缺失、厂商错误、网络异常
     */
    @Override
    public SmsResult send(String phoneNumber, String templateId, Map<String, String> variables) {
        return SmsChannelManager.defaultClient().send(phoneNumber, templateId, variables);
    }

    /**
     * 委托当前默认通道客户端发送内容。
     *
     * @param phoneNumber 手机号
     * @param message     发送内容
     * @return 发送结果
     * @throws SmsException 插件未启动或已停止、参数非法、依赖缺失、厂商错误、网络异常
     */
    @Override
    public SmsResult send(String phoneNumber, String message) {
        return SmsChannelManager.defaultClient().send(phoneNumber, message);
    }

    /**
     * 委托当前默认通道客户端，返回其通道标识。
     *
     * @return 当前默认通道标识
     * @throws SmsException 插件未启动或已停止
     */
    @Override
    public String channelName() {
        return SmsChannelManager.defaultClient().channelName();
    }
}
