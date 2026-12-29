/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.demo.ws;

import cn.hg.aifei.websocket.ServerListener;
import cn.hg.aifei.websocket.WebSocketSession;

/** 服务端监听器演示实现：记录会话级事件，并把每条收到的内容回声回同一会话。 */
public class DemoServerListener implements ServerListener {

    /**
     * 创建监听器；无状态，可安全地被单个服务端实例持有。
     */
    public DemoServerListener() {
    }

    /**
     * 新会话登记完成、可收发后记录一条日志。
     *
     * @param session 新会话
     */
    @Override
    public void onOpen(WebSocketSession session) {
        DemoEventLog.record("SERVER_ON_OPEN",
                "session=" + session.id() + ", remote=" + session.remoteAddress());
    }

    /**
     * 收到一条文本消息时记录一条日志，并把同一内容回声回该会话。
     *
     * @param session 来源会话
     * @param text 收到的文本
     */
    @Override
    public void onText(WebSocketSession session, String text) {
        DemoEventLog.record("SERVER_ON_TEXT", "session=" + session.id() + ", 文本: " + text);
        echo(session, text, null);
    }

    /**
     * 收到一条二进制消息时记录一条日志，并把同一内容回声回该会话。
     *
     * @param session 来源会话
     * @param bytes 收到的二进制内容
     */
    @Override
    public void onBinary(WebSocketSession session, byte[] bytes) {
        DemoEventLog.record("SERVER_ON_BINARY",
                "session=" + session.id() + ", 二进制 " + bytes.length + " 字节");
        echo(session, null, bytes);
    }

    /**
     * 会话终结时记录一条日志。
     *
     * @param session 被关闭的会话
     * @param code 关闭码；无关闭帧时为 {@code -1}
     * @param reason 关闭原因；不为 {@code null}
     */
    @Override
    public void onClose(WebSocketSession session, int code, String reason) {
        DemoEventLog.record("SERVER_ON_CLOSE",
                "session=" + session.id() + ", code=" + code + ", reason=" + reason);
    }

    /**
     * 会话级或服务器级运行态故障时记录一条日志。
     *
     * @param session 相关会话；服务器级故障时为 {@code null}
     * @param error 故障；已包装为 {@code WebSocketException}
     */
    @Override
    public void onError(WebSocketSession session, Throwable error) {
        DemoEventLog.record("SERVER_ON_ERROR",
                "session=" + (session == null ? null : session.id())
                        + ", " + error.getClass().getSimpleName() + ": " + error.getMessage());
    }

    /**
     * 把收到的内容原样回声回该会话；{@code text} 非 {@code null} 时回声文本，否则回声二进制。
     * 会话已关闭等运行态故障只记日志，不向外抛。
     *
     * @param session 来源会话
     * @param text 待回声的文本；与 {@code bytes} 二选一
     * @param bytes 待回声的二进制；与 {@code text} 二选一
     */
    private void echo(WebSocketSession session, String text, byte[] bytes) {
        try {
            if (text != null) {
                session.send(text);
            } else {
                session.send(bytes);
            }
            DemoEventLog.record("SERVER_ECHO", "session=" + session.id() + " 回声完成");
        } catch (RuntimeException e) {
            DemoEventLog.record("SERVER_ECHO_FAIL",
                    "session=" + session.id() + ", " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
