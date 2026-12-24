/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.aifei;

import cn.hg.aifei.pay.PayException;
import cn.hg.aifei.pay.PayNotifyKit;
import cn.hg.aifei.pay.internal.channels.ChannelAcks;
import cn.hg.aifei.pay.model.PayNotifyRequest;
import cn.hg.aifei.pay.spi.PayNotify;
import cn.hg.aifei.pay.spi.PayNotifyListener;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 回调入站闭环：读请求 → 验签 → 分发监听器 → 写渠道响应。
 *
 * <p>路径 {@code /pay/notify/<通道名>}；验签失败、报文非法或业务监听器抛 {@link PayException}
 * 一律回 400 与渠道失败应答，不向外抛给容器。</p>
 */
public final class PayHandler {

    private static final String PREFIX = "/pay/notify/";

    private final PayIo io;
    private final List<PayNotifyListener> listeners;

    /**
     * @param io        传输桥接（绑定当前请求）
     * @param listeners 回调监听器，可为 {@code null}
     */
    public PayHandler(PayIo io, List<PayNotifyListener> listeners) {
        if (io == null) {
            throw new IllegalArgumentException("io 不能为 null");
        }
        this.io = io;
        this.listeners = listeners == null
                ? Collections.<PayNotifyListener>emptyList()
                : Collections.unmodifiableList(new ArrayList<PayNotifyListener>(listeners));
    }

    /**
     * 处理一次回调：成功回 200 与渠道成功应答。
     */
    public void handle() {
        String channel = "";
        try {
            channel = channel(io.path());
            PayNotify notify = PayNotifyKit.verifyAndParse(channel, io.param("merchantId"), request(io));
            for (PayNotifyListener listener : listeners) {
                listener.onNotify(notify);
            }
            io.reply(200, ChannelAcks.ack(channel, true));
        } catch (PayException | IllegalArgumentException e) {
            io.reply(400, ChannelAcks.ack(channel, false));
        }
    }

    /**
     * 从回调路径中取通道名。
     *
     * @param path 请求路径
     * @return 通道名
     */
    private static String channel(String path) {
        if (path == null || !path.startsWith(PREFIX) || path.length() <= PREFIX.length()) {
            throw new PayException("回调路径非法：" + path);
        }
        return path.substring(PREFIX.length());
    }

    /**
     * 构造回调入参：有报文体时取请求头 + 报文体，否则取查询参数。
     *
     * @param io 传输桥接
     * @return 回调入参
     */
    private static PayNotifyRequest request(PayIo io) {
        String body = io.body();
        if (body != null && !body.trim().isEmpty()) {
            return PayNotifyRequest.of(io.headers(), body);
        }
        return PayNotifyRequest.of(io.params());
    }
}
