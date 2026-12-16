/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal.jdk;

import cn.hg.aifei.websocket.ConnectionState;
import cn.hg.aifei.websocket.Message;
import cn.hg.aifei.websocket.MessageCodec;
import cn.hg.aifei.websocket.WebSocketConnectionException;
import cn.hg.aifei.websocket.WebSocketSession;
import cn.hg.aifei.websocket.internal.MessageCodecs;
import cn.hg.aifei.websocket.internal.WebSocketValidator;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 服务端侧会话的内建 JDK 实现：为一条已完成握手的连接创建 {@link JdkWebSocketConnection}，把收发与关闭翻译为本模块契约。
 *
 * <p>会话标识在构造时由进程内静态原子计数生成，连接存续期间稳定；状态取自连接对象，与客户端同源。
 * {@code send*} 仅在 {@code OPEN} 时成功，否则抛 {@link IllegalStateException}；关闭码经
 * {@code internal.WebSocketValidator#requireCloseCode(int)} 校验；业务对象的编码统一经
 * {@code internal.MessageCodecs}。本类方法可从任意线程调用，也允许在服务端回调内调用（回声写法安全）。</p>
 *
 * <p>本类属内部实现，不是公共 API。</p>
 */
public final class JdkWebSocketSession implements WebSocketSession {

    /**
     * 进程内会话标识序列：同一 JVM 内多个服务端实例共享，标识不会跨实例冲突。
     */
    private static final AtomicLong ID_SEQUENCE = new AtomicLong();

    private final JdkWebSocketConnection connection;

    /**
     * 服务端配置的编解码器；{@code null} 表示未配置对象编解码。
     */
    private final MessageCodec codec;

    private final String id = Long.toString(ID_SEQUENCE.incrementAndGet());

    /**
     * 包装一条已完成握手的连接为本模块会话；建连读循环由 {@link #beginReading()} 启动。
     *
     * @param socket 已完成握手的套接字；须为非 {@code null}
     * @param heartbeatSeconds 心跳周期（秒）；{@code 0} 表示禁用
     * @param codec 服务端配置的编解码器；可为 {@code null}
     * @param server 所属服务端，用于把会话事件回报给服务端；须为非 {@code null}
     * @throws IllegalArgumentException {@code socket} 或 {@code server} 为 {@code null}
     * @throws WebSocketConnectionException 取套接字流失败
     */
    public JdkWebSocketSession(Socket socket, int heartbeatSeconds, MessageCodec codec, JdkWebSocketServer server) {
        if (server == null) {
            throw new IllegalArgumentException("server can not be null");
        }
        this.connection = new JdkWebSocketConnection(socket, heartbeatSeconds, server, this);
        this.codec = codec;
    }

    /**
     * 启动心跳与读循环；仅服务端在登记会话后调用。
     */
    void beginReading() {
        connection.beginReading();
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public ConnectionState state() {
        return connection.state();
    }

    @Override
    public boolean isOpen() {
        return state() == ConnectionState.OPEN;
    }

    @Override
    public String remoteAddress() {
        return connection.remoteAddress();
    }

    @Override
    public void send(String text) {
        if (text == null) {
            throw new IllegalArgumentException("text can not be null");
        }
        requireOpen("send(String)");
        try {
            connection.sendText(text);
        } catch (RuntimeException e) {
            throw connectionFailure(e);
        }
    }

    @Override
    public void send(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("bytes can not be null");
        }
        requireOpen("send(byte[])");
        try {
            connection.sendBinary(bytes);
        } catch (RuntimeException e) {
            throw connectionFailure(e);
        }
    }

    @Override
    public void send(Object payload) {
        if (payload == null) {
            throw new IllegalArgumentException("payload can not be null");
        }
        requireOpen("send(Object)");
        Message message = MessageCodecs.encode(codec, payload);
        if (message.isText()) {
            send(message.asText());
        } else {
            send(message.asBytes());
        }
    }

    @Override
    public void close() {
        close(JdkWebSocketConnection.NORMAL_CLOSURE, null);
    }

    @Override
    public void close(int code, String reason) {
        connection.close(WebSocketValidator.requireCloseCode(code), reason);
    }

    /**
     * 校验当前状态为 {@code OPEN}。
     *
     * @param operation 操作名，用于异常消息定位
     * @throws IllegalStateException 当前状态非 {@code OPEN}
     */
    private void requireOpen(String operation) {
        ConnectionState current = state();
        if (current != ConnectionState.OPEN) {
            throw new IllegalStateException(operation + " is only allowed when state is OPEN but was " + current);
        }
    }

    /**
     * 把传输层异常包装为 {@link WebSocketConnectionException}；已是该类型时原样返回，避免重复包装，且不
     * 外泄底层异常类型名。
     *
     * @param cause 传输层异常
     * @return 运行态故障
     */
    private WebSocketConnectionException connectionFailure(RuntimeException cause) {
        if (cause instanceof WebSocketConnectionException) {
            return (WebSocketConnectionException) cause;
        }
        return new WebSocketConnectionException("web socket transport failure", cause);
    }
}
