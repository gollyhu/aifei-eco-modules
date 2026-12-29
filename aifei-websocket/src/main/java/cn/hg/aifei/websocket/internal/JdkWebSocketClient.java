/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

import cn.hg.aifei.websocket.ClientConfig;
import cn.hg.aifei.websocket.ClientListener;
import cn.hg.aifei.websocket.WebSocketClient;
import cn.hg.aifei.websocket.WebSocketException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 客户端的内建实现：连接生命周期、发送前置校验与内置自动重连都在本类实现一次，传输由
 * {@link JdkWebSocketConnection} 承担。
 *
 * <p>每次建连都新建连接对象（连接对象不可复用），连接事件直接回调本类的 {@code handle*} 入口。连接状态由
 * 「当前连接对象是否存在 + 该对象自身状态」表达：没有连接对象即未连接，因此 {@link #connect()} 与
 * {@link #close()} 天然幂等，用户不需要先查状态再动作。断线且非用户 {@link #close()} 时按 {@link Backoff}
 * 退避重连，重连在进程级定时线程上发起，不在传输线程内进行。本类属内部实现，不是公共 API。</p>
 */
public final class JdkWebSocketClient implements WebSocketClient {

    /**
     * 重连调度线程工厂：线程为守护线程，随 JVM 退出而终止。
     */
    private static final ThreadFactory RECONNECT_THREAD_FACTORY = new ThreadFactory() {

        private final AtomicInteger counter = new AtomicInteger();

        /** 创建重连调度守护线程。 */
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "aifei-websocket-reconnect-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    };

    /**
     * 客户端共用的重连调度线程；类级共享且永不关闭，{@code close()} 之后再次 {@code connect()} 仍可调度。
     */
    private static final ScheduledExecutorService SCHEDULER =
            Executors.newSingleThreadScheduledExecutor(RECONNECT_THREAD_FACTORY);

    /**
     * 客户端配置：目标地址、心跳间隔与握手附加请求头。
     */
    private final ClientConfig config;

    /**
     * 客户端回调。
     */
    private final ClientListener listener;

    /**
     * 保护当前连接引用、用户关闭标记、重连计数与待定重连任务的锁。
     */
    private final Object lock = new Object();

    /**
     * 当前连接；{@code null} 表示未连接，是「未连接」状态的唯一表达。
     */
    private volatile JdkWebSocketConnection connection;

    /**
     * 用户是否已调用 {@link #close()}；为真时不再自动重连，由下次 {@link #connect()} 清除。受 {@link #lock} 保护。
     */
    private boolean userClosed;

    /**
     * 连续重连次数，首次重连前由 0 递增；受 {@link #lock} 保护。
     */
    private int reconnectAttempt;

    /**
     * 待定的重连任务；受 {@link #lock} 保护。
     */
    private ScheduledFuture<?> pendingReconnect;

    /**
     * 保存配置与回调，并在构建期校验目标地址协议。
     *
     * @param config 客户端配置
     * @param listener 客户端回调
     * @throws IllegalArgumentException {@code config} 或 {@code listener} 为 {@code null}，
     *         或 {@code config} 的目标地址协议不是 {@code ws://} / {@code wss://}
     */
    public JdkWebSocketClient(ClientConfig config, ClientListener listener) {
        if (config == null) {
            throw new IllegalArgumentException("config can not be null");
        }
        if (listener == null) {
            throw new IllegalArgumentException("listener can not be null");
        }
        WebSocketValidator.requireUriScheme(config.uri());
        this.config = config;
        this.listener = listener;
    }

    /**
     * 异步发起连接；已有连接时为无操作，不抛异常。
     */
    @Override
    public void connect() {
        synchronized (lock) {
            if (connection != null) {
                return;
            }
            cancelPendingReconnect();
            userClosed = false;
            reconnectAttempt = 0;
            startConnection();
        }
    }

    /**
     * 关闭连接并取消待定重连；此后不再自动重连，直到再次 {@link #connect()}。
     */
    @Override
    public void close() {
        JdkWebSocketConnection current;
        synchronized (lock) {
            userClosed = true;
            cancelPendingReconnect();
            current = connection;
        }
        if (current != null) {
            current.close(Rfc6455FrameCodec.CLOSE_NORMAL, "");
        }
    }

    /**
     * 发送一条文本消息。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     * @throws IllegalStateException 连接未就绪
     * @throws WebSocketException 写出失败
     */
    @Override
    public void send(String text) {
        if (text == null) {
            throw new IllegalArgumentException("text can not be null");
        }
        openedConnection("send(String)").sendText(text);
    }

    /**
     * 发送一条二进制消息。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     * @throws IllegalStateException 连接未就绪
     * @throws WebSocketException 写出失败
     */
    @Override
    public void send(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("bytes can not be null");
        }
        openedConnection("send(byte[])").sendBinary(bytes);
    }

    /**
     * 返回连接是否已建立且可收发。
     *
     * @return 已建立且可收发时 {@code true}
     */
    @Override
    public boolean isOpen() {
        JdkWebSocketConnection current = connection;
        return current != null && current.isOpen();
    }

    /**
     * 连接事件入口：握手成功时复位重连计数并触发 {@code onOpen}；已收敛的连接不再触发。
     */
    void handleOpen() {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            reconnectAttempt = 0;
        }
        ListenerGuard.onOpen(listener);
    }

    /**
     * 连接事件入口：收到一条文本消息，连接未就绪时不上浮。
     *
     * @param text 收到的文本
     */
    void handleText(String text) {
        if (!isOpen()) {
            return;
        }
        ListenerGuard.onText(listener, text);
    }

    /**
     * 连接事件入口：收到一条二进制消息，连接未就绪时不上浮。
     *
     * @param bytes 收到的二进制内容
     */
    void handleBinary(byte[] bytes) {
        if (!isOpen()) {
            return;
        }
        ListenerGuard.onBinary(listener, bytes);
    }

    /**
     * 连接事件入口：连接终结时清空连接引用、触发 {@code onClose}，随后按内置策略安排重连。
     *
     * @param code 关闭码
     * @param reason 关闭原因；不为 {@code null}
     */
    void handleClose(int code, String reason) {
        boolean notify;
        synchronized (lock) {
            notify = connection != null;
            connection = null;
        }
        if (!notify) {
            return;
        }
        ListenerGuard.onClose(listener, code, reason);
        maybeReconnect();
    }

    /**
     * 连接事件入口：运行态故障包装为 {@link WebSocketException} 后转投 {@code onError}。
     *
     * @param error 故障
     */
    void handleError(Throwable error) {
        WebSocketException wrapped = error instanceof WebSocketException
                ? (WebSocketException) error
                : new WebSocketException("web socket transport failure", error);
        ListenerGuard.onError(listener, wrapped);
    }

    /**
     * 新建连接对象并发起异步建连；调用方须持有 {@link #lock}。本方法不做任何阻塞 I/O，可在回调内调用。
     */
    private void startConnection() {
        JdkWebSocketConnection created = new JdkWebSocketConnection(config.uri(), config.headers(),
                config.heartbeatSeconds(), this);
        connection = created;
        created.connectAsync();
    }

    /**
     * 重连调度线程上的入口：用户已关闭或已有连接时放弃。
     */
    private void reconnect() {
        synchronized (lock) {
            if (userClosed || connection != null) {
                return;
            }
            startConnection();
        }
    }

    /**
     * 按内置退避策略安排下一次重连；用户已主动关闭时不安排。
     */
    private void maybeReconnect() {
        synchronized (lock) {
            if (userClosed) {
                return;
            }
            reconnectAttempt++;
            long delayMillis = Backoff.delayMillis(reconnectAttempt, ThreadLocalRandom.current().nextDouble());
            pendingReconnect = SCHEDULER.schedule(new Runnable() {

                /** 在调度线程上发起重连。 */
                @Override
                public void run() {
                    reconnect();
                }
            }, delayMillis, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * 取消待定重连任务；调用方须持有 {@link #lock}。
     */
    private void cancelPendingReconnect() {
        if (pendingReconnect != null) {
            pendingReconnect.cancel(false);
            pendingReconnect = null;
        }
    }

    /**
     * 取当前可收发的连接对象。
     *
     * @param operation 操作名，用于异常消息定位
     * @return 当前连接对象
     * @throws IllegalStateException 连接未就绪
     */
    private JdkWebSocketConnection openedConnection(String operation) {
        JdkWebSocketConnection current = connection;
        if (current == null || !current.isOpen()) {
            throw new IllegalStateException(operation + " is only allowed when the connection is open");
        }
        return current;
    }
}
