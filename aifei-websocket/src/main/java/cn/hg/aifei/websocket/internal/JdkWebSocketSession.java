/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

import cn.hg.aifei.websocket.WebSocketException;
import cn.hg.aifei.websocket.WebSocketSession;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务端侧会话的内建实现：为一条已完成握手的连接创建 {@link JdkWebSocketConnection}，把收发与关闭翻译为本模块契约。
 *
 * <p>会话标识在构造时由进程内静态原子计数生成，连接存续期间稳定。{@code send*} 仅在连接可收发时成功，否则抛
 * {@link IllegalStateException}；{@link #close()} 发起正常关闭（关闭码 {@code 1000}），服务端停止时改由内部入口
 * 以关闭码 {@code 1001} 关闭。本类方法可从任意线程调用，也允许在服务端回调内调用（回声写法安全）。</p>
 *
 * <p>本类属内部实现，不是公共 API。</p>
 */
public final class JdkWebSocketSession implements WebSocketSession {

    /**
     * 进程内会话标识序列：同一 JVM 内多个服务端实例共享，标识不会跨实例冲突。
     */
    private static final AtomicLong ID_SEQUENCE = new AtomicLong();

    /**
     * 承载收发与关闭的传输连接。
     */
    private final JdkWebSocketConnection connection;

    /**
     * 会话标识：进程内唯一、连接存续期间稳定。
     */
    private final String id = Long.toString(ID_SEQUENCE.incrementAndGet());

    /**
     * 包装一条已完成握手的连接为本模块会话；读循环由 {@link #beginReading()} 启动。
     *
     * @param socket 已完成握手的套接字
     * @param in 该套接字的输入流（与握手阶段同一实例）
     * @param out 该套接字的输出流（与握手阶段同一实例）
     * @param heartbeatSeconds 心跳周期（秒）；{@code 0} 表示禁用
     * @param server 所属服务端，用于把会话事件回报给服务端
     * @throws IllegalArgumentException 任一参数为 {@code null}
     */
    public JdkWebSocketSession(Socket socket, InputStream in, OutputStream out, int heartbeatSeconds,
            JdkWebSocketServer server) {
        if (server == null) {
            throw new IllegalArgumentException("server can not be null");
        }
        this.connection = new JdkWebSocketConnection(socket, in, out, heartbeatSeconds, server, this);
    }

    /**
     * 启动心跳与读循环；仅服务端在登记会话后调用。
     */
    void beginReading() {
        connection.beginReading();
    }

    /**
     * 返回会话标识。
     *
     * @return 会话标识
     */
    @Override
    public String id() {
        return id;
    }

    /**
     * 返回远端地址，形如 {@code 192.0.2.10:54321}。
     *
     * @return 远端地址；不可用时为 {@code null}
     */
    @Override
    public String remoteAddress() {
        return connection.remoteAddress();
    }

    /**
     * 返回会话是否可收发。
     *
     * @return 已建立且可收发时 {@code true}
     */
    @Override
    public boolean isOpen() {
        return connection.isOpen();
    }

    /**
     * 发送一条文本消息。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     * @throws IllegalStateException 会话未就绪
     * @throws WebSocketException 写出失败
     */
    @Override
    public void send(String text) {
        connection.sendText(text);
    }

    /**
     * 发送一条二进制消息。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     * @throws IllegalStateException 会话未就绪
     * @throws WebSocketException 写出失败
     */
    @Override
    public void send(byte[] bytes) {
        connection.sendBinary(bytes);
    }

    /**
     * 以正常关闭码关闭该会话；幂等。
     */
    @Override
    public void close() {
        connection.close(Rfc6455FrameCodec.CLOSE_NORMAL, "");
    }

    /**
     * 以指定关闭码关闭该会话；供服务端停止时向全部会话发出 {@code 1001}。
     *
     * @param code 关闭码
     * @param reason 关闭原因
     */
    void close(int code, String reason) {
        connection.close(code, reason);
    }
}
