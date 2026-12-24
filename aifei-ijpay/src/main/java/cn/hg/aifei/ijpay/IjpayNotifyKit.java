/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

import cn.hg.aifei.ijpay.internal.IjpayChannelManager;
import cn.hg.aifei.ijpay.spi.IjpayNotify;
import java.util.Map;

/**
 * 回调验签门面：把渠道原生回调报文交给对应通道的原生验签实现，并产出统一回调事件。
 *
 * <p>不读 HTTP、不写响应、不调用监听器；不修改入参、不写缓存，同一入参多次调用结果恒等。</p>
 */
public final class IjpayNotifyKit {

    private IjpayNotifyKit() {
    }

    /**
     * 校验回调报文签名。
     *
     * @param channelName 通道名
     * @param body        渠道原生原始报文（表单 urlencoded / JSON / XML 原样）
     * @param headers     报文头（大小写不敏感取值，{@code null} 视为空表）
     * @return 验签通过为 {@code true}；签名缺失、签名类型不受支持、凭据不匹配或校验失败为 {@code false}
     * @throws IjpayException 未装配或已停止、未知通道、通道未落地（{@code wxpay}）、{@code body} 为 {@code null}
     */
    public static boolean verify(String channelName, String body, Map<String, String> headers) {
        return IjpayChannelManager.verify(channelName, body, headers);
    }

    /**
     * 验签并解析为统一回调事件。
     *
     * @param channelName 通道名
     * @param body        渠道原生原始报文（表单 urlencoded / JSON / XML 原样）
     * @param headers     报文头（大小写不敏感取值，{@code null} 视为空表）
     * @return 验签通过的回调事件
     * @throws IjpayException 未装配或已停止、未知通道、通道未落地（{@code wxpay}）、
     *                        {@code body} 为 {@code null}、验签失败
     */
    public static IjpayNotify verifyAndParse(String channelName, String body, Map<String, String> headers) {
        return IjpayChannelManager.verifyAndParse(channelName, body, headers);
    }
}
