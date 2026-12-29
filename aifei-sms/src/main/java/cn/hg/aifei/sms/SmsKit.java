/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms;

import cn.hg.aifei.sms.internal.SmsChannelRegistry;
import java.util.Set;

/**
 * 短信静态门面（有状态 Kit）：<b>须先完成 {@code SmsPlugin.start()} 装配</b>方可调用。
 *
 * <p>未装配或已停止时调用抛 {@link SmsException}（插件未启动或已停止）。本类只做委托，
 * 不持有客户端实例、不缓存状态。</p>
 */
public final class SmsKit {

    private SmsKit() {
    }

    /**
     * 取默认通道客户端（多通道由 {@code sms.default-channel} 指定，单通道即唯一通道）。
     *
     * @return 默认通道客户端
     * @throws SmsException 插件未启动或已停止
     */
    public static SmsClient use() {
        return SmsChannelRegistry.defaultClient();
    }

    /**
     * 按通道标识取命名通道客户端。
     *
     * @param channelName 通道标识（{@code sms.<name>.*} 的 {@code <name>}）
     * @return 命名通道客户端
     * @throws SmsException 插件未启动或已停止 / 通道不存在
     */
    public static SmsClient use(String channelName) {
        return SmsChannelRegistry.use(channelName);
    }

    /**
     * 返回已装配的通道标识集合（不可变）。
     *
     * @return 通道标识集合（无序，顺序不保证）
     * @throws SmsException 插件未启动或已停止
     */
    public static Set<String> channels() {
        return SmsChannelRegistry.channels();
    }
}
