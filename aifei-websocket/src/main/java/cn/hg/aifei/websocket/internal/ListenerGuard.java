/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

import cn.hg.aifei.websocket.ClientListener;
import cn.hg.aifei.websocket.ServerListener;
import cn.hg.aifei.websocket.WebSocketSession;

/**
 * 回调保护的唯一定义点：监听器回调内抛出的任何错误都被捕获并转投该监听器的 {@code onError}，
 * 不向传输线程传播，从而保证一次回调失败不影响后续回调与底层 I/O。
 *
 * <p>客户端与服务端两套监听器各有一组入口。转投 {@code onError} 时若 {@code onError} 自身再抛错，
 * 已无处可投，只能就地吞掉（本模块内部无日志依赖，不落日志）。本类属内部实现，不是公共 API。</p>
 */
public final class ListenerGuard {

    /**
     * 禁止创建工具类实例。
     */
    private ListenerGuard() {
    }

    /**
     * 受保护地触发客户端 {@code onOpen}。
     *
     * @param listener 客户端监听器
     */
    public static void onOpen(ClientListener listener) {
        try {
            listener.onOpen();
        } catch (Throwable error) {
            onError(listener, error);
        }
    }

    /**
     * 受保护地触发客户端 {@code onText}。
     *
     * @param listener 客户端监听器
     * @param text 收到的文本
     */
    public static void onText(ClientListener listener, String text) {
        try {
            listener.onText(text);
        } catch (Throwable error) {
            onError(listener, error);
        }
    }

    /**
     * 受保护地触发客户端 {@code onBinary}。
     *
     * @param listener 客户端监听器
     * @param bytes 收到的二进制内容
     */
    public static void onBinary(ClientListener listener, byte[] bytes) {
        try {
            listener.onBinary(bytes);
        } catch (Throwable error) {
            onError(listener, error);
        }
    }

    /**
     * 受保护地触发客户端 {@code onClose}。
     *
     * @param listener 客户端监听器
     * @param code 关闭码
     * @param reason 关闭原因
     */
    public static void onClose(ClientListener listener, int code, String reason) {
        try {
            listener.onClose(code, reason);
        } catch (Throwable error) {
            onError(listener, error);
        }
    }

    /**
     * 受保护地触发客户端 {@code onError}；本方法自身不再转投，捕获后直接吞掉。
     *
     * @param listener 客户端监听器
     * @param error 故障
     */
    public static void onError(ClientListener listener, Throwable error) {
        try {
            listener.onError(error);
        } catch (Throwable ignored) {
            // onError 已是最末端的故障出口，再抛错只能吞掉以保护传输线程
        }
    }

    /**
     * 受保护地触发服务端 {@code onOpen}。
     *
     * @param listener 服务端监听器
     * @param session 新会话
     */
    public static void onOpen(ServerListener listener, WebSocketSession session) {
        try {
            listener.onOpen(session);
        } catch (Throwable error) {
            onError(listener, session, error);
        }
    }

    /**
     * 受保护地触发服务端 {@code onText}。
     *
     * @param listener 服务端监听器
     * @param session 来源会话
     * @param text 收到的文本
     */
    public static void onText(ServerListener listener, WebSocketSession session, String text) {
        try {
            listener.onText(session, text);
        } catch (Throwable error) {
            onError(listener, session, error);
        }
    }

    /**
     * 受保护地触发服务端 {@code onBinary}。
     *
     * @param listener 服务端监听器
     * @param session 来源会话
     * @param bytes 收到的二进制内容
     */
    public static void onBinary(ServerListener listener, WebSocketSession session, byte[] bytes) {
        try {
            listener.onBinary(session, bytes);
        } catch (Throwable error) {
            onError(listener, session, error);
        }
    }

    /**
     * 受保护地触发服务端 {@code onClose}。
     *
     * @param listener 服务端监听器
     * @param session 被关闭的会话
     * @param code 关闭码
     * @param reason 关闭原因
     */
    public static void onClose(ServerListener listener, WebSocketSession session, int code, String reason) {
        try {
            listener.onClose(session, code, reason);
        } catch (Throwable error) {
            onError(listener, session, error);
        }
    }

    /**
     * 受保护地触发服务端 {@code onError}；本方法自身不再转投，捕获后直接吞掉。
     *
     * @param listener 服务端监听器
     * @param session 相关会话；服务器级故障时为 {@code null}
     * @param error 故障
     */
    public static void onError(ServerListener listener, WebSocketSession session, Throwable error) {
        try {
            listener.onError(session, error);
        } catch (Throwable ignored) {
            // onError 已是最末端的故障出口，再抛错只能吞掉以保护传输线程
        }
    }
}
