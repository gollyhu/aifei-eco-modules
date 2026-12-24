/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.aifei;

import cn.hg.aifei.ijpay.IjpayException;
import cn.hg.aifei.ijpay.IjpayNotifyKit;
import cn.hg.aifei.ijpay.internal.IjpayAcks;
import cn.hg.aifei.ijpay.internal.IjpayChannelManager;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.spi.IjpayNotify;
import cn.hg.aifei.ijpay.spi.IjpayNotifyListener;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 回调入站闭环：读请求 → 验签 → 解析统一事件 → 分发监听器 → 写渠道应答。
 *
 * <p>路径 {@code /ijpay/notify/<通道名>}；验签失败、路径非法或业务监听器抛 {@link IjpayException}
 * 一律回 {@code 400} 与渠道失败应答，不向容器外抛；验签失败时监听器调用 0 次。</p>
 */
public final class IjpayHandler {

    /**
     * 回调路径前缀。
     */
    private static final String PATH_PREFIX = "/ijpay/notify/";

    /**
     * 成功状态码。
     */
    private static final int STATUS_OK = 200;

    /**
     * 失败状态码。
     */
    private static final int STATUS_BAD_REQUEST = 400;

    private final IjpayIo io;

    private final List<IjpayNotifyListener> listeners;

    /**
     * @param io        传输桥接（绑定当前请求）
     * @param listeners 回调监听器，可为 {@code null}
     */
    public IjpayHandler(IjpayIo io, List<IjpayNotifyListener> listeners) {
        if (io == null) {
            throw new IllegalArgumentException("io 不能为 null");
        }
        this.io = io;
        this.listeners = listeners == null
                ? Collections.<IjpayNotifyListener>emptyList()
                : Collections.unmodifiableList(new ArrayList<IjpayNotifyListener>(listeners));
    }

    /**
     * 处理一次回调：验签通过时分发全部监听器并回 {@code 200} 与渠道成功应答；否则回 {@code 400} 与渠道失败应答。
     */
    public void handle() {
        String channel = "";
        try {
            channel = channel(io.path());
            IjpayNotify notify = IjpayNotifyKit.verifyAndParse(channel, io.body(), io.headers());
            for (IjpayNotifyListener listener : listeners) {
                listener.onNotify(notify);
            }
            io.reply(STATUS_OK, IjpayAcks.ack(IjpayChannelManager.typeOf(channel), true));
        } catch (IjpayException e) {
            io.reply(STATUS_BAD_REQUEST, IjpayAcks.ack(IjpayChannelManager.typeOf(channel), false));
        }
    }

    /**
     * 从回调路径中取通道名。
     *
     * @param path 请求路径
     * @return 通道名
     */
    private static String channel(String path) {
        if (path == null || !path.startsWith(PATH_PREFIX) || path.length() <= PATH_PREFIX.length()) {
            throw IjpayErrors.invalidNotifyPath(path);
        }
        return path.substring(PATH_PREFIX.length());
    }
}
