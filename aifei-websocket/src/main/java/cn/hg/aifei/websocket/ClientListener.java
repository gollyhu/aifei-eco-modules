/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

/**
 * 客户端回调：连接建立、收到的数据、断线与运行态故障。
 *
 * <p>全部方法都是空实现，只覆写关心的事件即可。回调在传输层的建连 / 读线程上执行：回调内可以安全地调用
 * {@link WebSocketClient#send(String)}、{@link WebSocketClient#send(byte[])}、{@link WebSocketClient#close()}
 * 与 {@link WebSocketClient#connect()}，但不得做耗时阻塞操作（业务耗时任务请自行投递到线程池）。回调抛出的异常由
 * 回调保护捕获并转投 {@link #onError(Throwable)}，不中断传输线程。</p>
 */
public interface ClientListener {

    /**
     * 连接建立成功时触发；断线重连成功后同样触发。
     */
    default void onOpen() {
    }

    /**
     * 收到一条文本消息时触发。
     *
     * @param text 文本内容；不为 {@code null}
     */
    default void onText(String text) {
    }

    /**
     * 收到一条二进制消息时触发。
     *
     * @param bytes 二进制内容；不为 {@code null}
     */
    default void onBinary(byte[] bytes) {
    }

    /**
     * 连接关闭时触发；主动关闭、对端关闭、握手失败、传输错误与心跳超时都收敛到这条路径，每条连接恰好一次。
     *
     * @param code 关闭码；对端关闭帧携带的关闭码，本端正常关闭时为 {@code 1000}，无可用关闭帧时（建连尚未完成、
     *        握手失败、连接中断、心跳超时）为 {@code -1}
     * @param reason 关闭原因；无原因时为 {@code ""}，不为 {@code null}
     */
    default void onClose(int code, String reason) {
    }

    /**
     * 建连失败、传输错误、协议错误或心跳超时时触发。
     *
     * @param error 故障；底层故障已包装为 {@link WebSocketException} 并保留为 {@code cause}
     */
    default void onError(Throwable error) {
    }
}
