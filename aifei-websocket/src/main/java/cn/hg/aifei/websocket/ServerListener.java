/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

/**
 * 服务端回调：随会话传入的会话级事件。
 *
 * <p>全部方法都是空实现，只覆写关心的事件即可。回调在传输层的工作线程上执行：回调内可以安全地调用
 * {@link WebSocketSession#send(String)}（回声是推荐写法）与 {@link WebSocketSession#close()}，但不得做耗时阻塞操作，
 * 也不得调用 {@link WebSocketServer#stop()}。回调抛出的异常由回调保护捕获并转投
 * {@link #onError(WebSocketSession, Throwable)}，不中断传输线程。</p>
 */
public interface ServerListener {

    /**
     * 新会话登记完成、可以收发后触发。
     *
     * @param session 新会话
     */
    default void onOpen(WebSocketSession session) {
    }

    /**
     * 某会话收到一条文本消息时触发。
     *
     * @param session 来源会话
     * @param text 文本内容；不为 {@code null}
     */
    default void onText(WebSocketSession session, String text) {
    }

    /**
     * 某会话收到一条二进制消息时触发。
     *
     * @param session 来源会话
     * @param bytes 二进制内容；不为 {@code null}
     */
    default void onBinary(WebSocketSession session, byte[] bytes) {
    }

    /**
     * 会话关闭时触发，先于会话注销；此时 {@code session} 仍可读取 {@link WebSocketSession#id()} 与
     * {@link WebSocketSession#remoteAddress()}，但发送已失败。
     *
     * @param session 被关闭的会话
     * @param code 关闭码；对端关闭帧携带的关闭码，本端主动关闭时为 {@code 1000}（服务端停止时为 {@code 1001}），
     *        无可用关闭帧时为 {@code -1}
     * @param reason 关闭原因；无原因时为 {@code ""}，不为 {@code null}
     */
    default void onClose(WebSocketSession session, int code, String reason) {
    }

    /**
     * 会话级或服务器级运行态故障时触发。
     *
     * @param session 相关会话；服务器级故障（如握手失败、端口接受异常）时为 {@code null}
     * @param error 故障；底层故障已包装为 {@link WebSocketException} 并保留为 {@code cause}
     */
    default void onError(WebSocketSession session, Throwable error) {
    }
}
