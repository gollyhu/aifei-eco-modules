/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

/**
 * 服务端侧单条已建立的连接：标识、地址、收发与关闭。
 *
 * <p>服务端侧不做自动重连：会话断开即断开。本接口所有方法均可从任意线程调用，也允许在
 * {@link ServerListener} 回调内调用（回声是推荐写法）。</p>
 */
public interface WebSocketSession {

    /**
     * 返回会话标识：进程内唯一、连接存续期间稳定；生成格式不承诺。
     *
     * @return 会话标识
     */
    String id();

    /**
     * 返回远端地址的字符串形式，形如 {@code 192.0.2.10:54321}。
     *
     * @return 远端地址；不可用时为 {@code null}
     */
    String remoteAddress();

    /**
     * 返回该会话是否可收发。
     *
     * @return 已建立且可收发时 {@code true}
     */
    boolean isOpen();

    /**
     * 发送一条文本消息。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     * @throws IllegalStateException 会话未就绪；消息不进任何队列、被丢弃
     * @throws WebSocketException 写出失败（发送瞬间连接中断）
     */
    void send(String text);

    /**
     * 发送一条二进制消息。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     * @throws IllegalStateException 会话未就绪；消息不进任何队列、被丢弃
     * @throws WebSocketException 写出失败（发送瞬间连接中断）
     */
    void send(byte[] bytes);

    /**
     * 关闭该会话；幂等，发起正常关闭（关闭码 {@code 1000}）并触发一次
     * {@link ServerListener#onClose(WebSocketSession, int, String)}。
     */
    void close();
}
