/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import cn.hg.aifei.ijpay.internal.IjpayChannelManager;
import java.util.Set;

/**
 * 支付门面：按通道名或默认通道取用已装配的通道客户端，并读取全局回调地址。
 *
 * <p>依赖 {@code IjpayPlugin} 完成装配；未装配或已停止时所有方法抛 {@link IjpayException}。
 * 同一通道多次取用返回同一实例，默认通道客户端与容器内注入的 {@link IjpayClient} 为同一对象。</p>
 */
public final class IjpayKit {

    private IjpayKit() {
    }

    /**
     * 按通道名取用客户端。
     *
     * @param channelName 通道名（{@code pay.<name>} 的 {@code <name>}）
     * @param clientType  该通道对应的客户端接口类型
     * @param <C>         客户端接口类型
     * @return 该通道已装配的客户端实例
     * @throws IjpayException 未装配或已停止、通道不存在、通道未落地（{@code wxpay}）、
     *                        {@code clientType} 为空或与通道类型不匹配
     */
    public static <C extends IjpayClient> C use(String channelName, Class<C> clientType) {
        return IjpayChannelManager.use(channelName, clientType);
    }

    /**
     * 取默认通道的客户端。
     *
     * @param clientType 默认通道对应的客户端接口类型
     * @param <C>        客户端接口类型
     * @return 默认通道已装配的客户端实例
     * @throws IjpayException 未装配或已停止、通道未落地（{@code wxpay}）、
     *                        {@code clientType} 为空或与通道类型不匹配
     */
    public static <C extends IjpayClient> C defaultClient(Class<C> clientType) {
        return IjpayChannelManager.defaultClient(clientType);
    }

    /**
     * 列举已装配的通道名（含占位通道）。
     *
     * @return 不可变的通道名集合
     * @throws IjpayException 未装配或已停止
     */
    public static Set<String> channels() {
        return IjpayChannelManager.channels();
    }

    /**
     * 读取全局默认异步回调地址。
     *
     * @return {@code pay.notify-url} 的值；未配置时为空串
     * @throws IjpayException 未装配或已停止
     */
    public static String notifyUrl() {
        return IjpayChannelManager.notifyUrl();
    }

    /**
     * 读取全局默认同步跳转地址。
     *
     * @return {@code pay.return-url} 的值；未配置时为空串
     * @throws IjpayException 未装配或已停止
     */
    public static String returnUrl() {
        return IjpayChannelManager.returnUrl();
    }
}
