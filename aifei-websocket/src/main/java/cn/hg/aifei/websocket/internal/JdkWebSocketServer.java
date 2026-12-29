/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

import cn.hg.aifei.websocket.ServerConfig;
import cn.hg.aifei.websocket.ServerListener;
import cn.hg.aifei.websocket.WebSocketException;
import cn.hg.aifei.websocket.WebSocketServer;
import cn.hg.aifei.websocket.WebSocketSession;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务端的内建实现：接受连接、会话登记与注销、广播与启停幂等都在本类实现一次，用 {@link ServerSocket}
 * 接受连接并为每条连接完成握手、登记会话。
 *
 * <p>会话表由内部锁保护，{@link #sessions()} 返回不可变快照；启停用独立生命周期锁串行化，避免停止时等待
 * 关闭回调与登记锁成环。传输事件直接回调本类的会话级入口（文本 / 二进制经 {@code handleSessionText} /
 * {@code handleSessionBinary}，关闭经 {@code handleSessionClose}）。握手失败的连接按 HTTP {@code 400}
 * 回绝并关闭。</p>
 *
 * <p><b>仅支持 {@code ws}</b>（不提供证书 / 私钥配置），需要 TLS 时由前置代理终结；监听地址固定为通配地址。
 * 本类属内部实现，不是公共 API。</p>
 */
public final class JdkWebSocketServer implements WebSocketServer {

    /**
     * 停止时等待接受线程退出的上限（毫秒）。
     */
    private static final long STOP_JOIN_MILLIS = 1000L;

    /**
     * 流缓冲区大小（字节）。
     */
    private static final int BUFFER_SIZE = 8192;

    /**
     * 服务端配置：监听端口与心跳间隔。
     */
    private final ServerConfig config;

    /**
     * 服务端回调。
     */
    private final ServerListener listener;

    /**
     * 保护会话表的锁；持有期间不做 I/O 与回调。
     */
    private final Object lock = new Object();

    /**
     * 启停的生命周期锁；与 {@link #lock} 分离，避免停止时等待关闭回调与之成环。
     */
    private final Object lifecycleLock = new Object();

    /**
     * 已登记会话，按登记顺序保存；受 {@link #lock} 保护。
     */
    private final Map<String, JdkWebSocketSession> sessions = new LinkedHashMap<String, JdkWebSocketSession>();

    /**
     * 监听套接字；未启动时为 {@code null}。
     */
    private ServerSocket serverSocket;

    /**
     * 接受连接的线程；未启动时为 {@code null}。
     */
    private Thread acceptThread;

    /**
     * 是否仍在接受新连接。
     */
    private volatile boolean running;

    /**
     * 是否已启动且未停止。
     */
    private volatile boolean started;

    /**
     * 保存配置与回调。
     *
     * @param config 服务端配置
     * @param listener 服务端回调
     * @throws IllegalArgumentException {@code config} 或 {@code listener} 为 {@code null}
     */
    public JdkWebSocketServer(ServerConfig config, ServerListener listener) {
        if (config == null) {
            throw new IllegalArgumentException("config can not be null");
        }
        if (listener == null) {
            throw new IllegalArgumentException("listener can not be null");
        }
        this.config = config;
        this.listener = listener;
    }

    /**
     * 绑定端口并开始接受连接；已启动时为无操作。
     */
    @Override
    public void start() {
        synchronized (lifecycleLock) {
            if (started) {
                return;
            }
            bindAndAccept();
            started = true;
        }
    }

    /**
     * 停止接受新连接、向全部会话发出关闭帧（关闭码 {@code 1001}）并释放监听端口；未启动时为无操作。
     */
    @Override
    public void stop() {
        synchronized (lifecycleLock) {
            if (!started) {
                return;
            }
            started = false;
            unbindAndCloseSessions();
        }
    }

    /**
     * 返回是否已启动且未停止。
     *
     * @return 已启动且未停止时 {@code true}
     */
    @Override
    public boolean isStarted() {
        return started;
    }

    /**
     * 返回实际绑定的监听端口。
     *
     * @return 实际端口；未启动时为 {@code 0}
     */
    @Override
    public int port() {
        if (!started) {
            return 0;
        }
        ServerSocket current = this.serverSocket;
        return current == null ? 0 : current.getLocalPort();
    }

    /**
     * 返回当前已登记会话的不可变快照。
     *
     * @return 会话快照；不为 {@code null}
     */
    @Override
    public Collection<WebSocketSession> sessions() {
        synchronized (lock) {
            List<WebSocketSession> snapshot = new ArrayList<WebSocketSession>(sessions.size());
            snapshot.addAll(sessions.values());
            return Collections.unmodifiableList(snapshot);
        }
    }

    /**
     * 向全部会话广播一条文本消息；已关闭或正在关闭的会话静默跳过。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     */
    @Override
    public void broadcast(String text) {
        if (text == null) {
            throw new IllegalArgumentException("text can not be null");
        }
        for (WebSocketSession session : sessions()) {
            if (!session.isOpen()) {
                continue;
            }
            try {
                session.send(text);
            } catch (RuntimeException ignored) {
                // 会话可能正在关闭，广播跳过该会话，不中断其余会话
            }
        }
    }

    /**
     * 向全部会话广播一条二进制消息；已关闭或正在关闭的会话静默跳过。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     */
    @Override
    public void broadcast(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("bytes can not be null");
        }
        for (WebSocketSession session : sessions()) {
            if (!session.isOpen()) {
                continue;
            }
            try {
                session.send(bytes);
            } catch (RuntimeException ignored) {
                // 会话可能正在关闭，广播跳过该会话，不中断其余会话
            }
        }
    }

    /**
     * 登记会话并触发 {@code onOpen}；由握手成功的连接调用。
     *
     * @param session 新会话
     */
    private void handleSessionOpen(JdkWebSocketSession session) {
        synchronized (lock) {
            sessions.put(session.id(), session);
        }
        ListenerGuard.onOpen(listener, session);
    }

    /**
     * 触发会话的 {@code onText}；由连接的读线程调用。
     *
     * @param session 来源会话
     * @param text 收到的文本
     */
    void handleSessionText(JdkWebSocketSession session, String text) {
        ListenerGuard.onText(listener, session, text);
    }

    /**
     * 触发会话的 {@code onBinary}；由连接的读线程调用。
     *
     * @param session 来源会话
     * @param bytes 收到的二进制内容
     */
    void handleSessionBinary(JdkWebSocketSession session, byte[] bytes) {
        ListenerGuard.onBinary(listener, session, bytes);
    }

    /**
     * 先触发 {@code onClose}（此时仍可读标识与地址），再注销会话。
     *
     * @param session 被关闭的会话
     * @param code 关闭码
     * @param reason 关闭原因；不为 {@code null}
     */
    void handleSessionClose(JdkWebSocketSession session, int code, String reason) {
        ListenerGuard.onClose(listener, session, code, reason);
        synchronized (lock) {
            sessions.remove(session.id());
        }
    }

    /**
     * 把故障包装为 {@link WebSocketException} 后转投 {@code onError}；{@code session} 为 {@code null}
     * 表示服务器级故障。
     *
     * @param session 相关会话；可为 {@code null}
     * @param error 故障
     */
    void handleError(JdkWebSocketSession session, Throwable error) {
        WebSocketException wrapped = error instanceof WebSocketException
                ? (WebSocketException) error
                : new WebSocketException("web socket transport failure", error);
        ListenerGuard.onError(listener, session, wrapped);
    }

    /**
     * 绑定监听端口并启动接受线程；端口复用固定开启，挂起队列用系统缺省值。
     *
     * @throws WebSocketException 端口绑定失败
     */
    private void bindAndAccept() {
        try {
            ServerSocket created = new ServerSocket();
            created.setReuseAddress(true);
            created.bind(new InetSocketAddress(config.port()));
            this.serverSocket = created;
        } catch (IOException e) {
            throw new WebSocketException("failed to bind server port", e);
        }
        running = true;
        Thread acceptor = new Thread(new Runnable() {

            /** 在接受线程上运行接受循环。 */
            @Override
            public void run() {
                acceptLoop();
            }
        }, "aifei-websocket-accept");
        acceptor.setDaemon(true);
        this.acceptThread = acceptor;
        acceptor.start();
    }

    /**
     * 停止接受连接、释放监听端口，并向全部会话发出关闭帧（{@code 1001} GOING_AWAY）。
     *
     * @throws WebSocketException 等待接受线程退出时被中断
     */
    private void unbindAndCloseSessions() {
        running = false;
        JdkSocketUtil.closeQuietly(serverSocket);
        this.serverSocket = null;
        Thread acceptor = this.acceptThread;
        this.acceptThread = null;
        if (acceptor != null) {
            try {
                acceptor.join(STOP_JOIN_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new WebSocketException("interrupted while stopping server", e);
            }
        }
        List<JdkWebSocketSession> current;
        synchronized (lock) {
            current = new ArrayList<JdkWebSocketSession>(sessions.values());
        }
        for (JdkWebSocketSession session : current) {
            session.close(Rfc6455FrameCodec.CLOSE_GOING_AWAY, "server going away");
        }
    }

    /**
     * 接受循环：每接受一条连接就交给独立线程完成握手与后续读循环，避免慢握手阻塞接受。
     */
    private void acceptLoop() {
        ServerSocket current = this.serverSocket;
        while (running && current != null) {
            Socket accepted;
            try {
                accepted = current.accept();
            } catch (IOException e) {
                if (running) {
                    handleError(null, e);
                }
                return;
            }
            if (!running) {
                JdkSocketUtil.closeQuietly(accepted);
                return;
            }
            Thread initializer = new Thread(new ConnectionInitializer(accepted),
                    "aifei-websocket-connection-" + accepted.getPort());
            initializer.setDaemon(true);
            initializer.start();
        }
    }

    /**
     * 完成一条连接的握手、会话登记与读循环启动；任一环节失败都回绝该连接并关闭套接字。
     */
    private final class ConnectionInitializer implements Runnable {

        /**
         * 尚未握手的套接字。
         */
        private final Socket socket;

        /**
         * 保存待初始化的套接字。
         *
         * @param socket 尚未握手的套接字
         */
        private ConnectionInitializer(Socket socket) {
            this.socket = socket;
        }

        /**
         * 在独立线程上完成初始化。
         */
        @Override
        public void run() {
            initialize();
        }

        /**
         * 握手 → 建会话对象 → 登记 → 启动读循环；握手阶段的输入输出流直接交给连接，避免缓冲区内的后续字节丢失。
         */
        private void initialize() {
            OutputStream out = null;
            try {
                socket.setTcpNoDelay(true);
                InputStream in = new BufferedInputStream(socket.getInputStream(), BUFFER_SIZE);
                out = new BufferedOutputStream(socket.getOutputStream(), BUFFER_SIZE);
                Rfc6455Handshake.Request request = Rfc6455Handshake.readRequest(in);
                String key = Rfc6455Handshake.requireKey(request);
                Rfc6455Handshake.writeResponse(out, Rfc6455Handshake.acceptFor(key));
                out.flush();

                JdkWebSocketSession session = new JdkWebSocketSession(socket, in, out,
                        config.heartbeatSeconds(), JdkWebSocketServer.this);
                handleSessionOpen(session);
                session.beginReading();
            } catch (IOException e) {
                if (out != null) {
                    try {
                        Rfc6455Handshake.writeBadRequest(out);
                        out.flush();
                    } catch (IOException ignored) {
                        // 回绝响应尽力写出，写失败直接关闭连接
                    }
                }
                handleError(null, e);
                JdkSocketUtil.closeQuietly(socket);
            } catch (RuntimeException e) {
                handleError(null, e);
                JdkSocketUtil.closeQuietly(socket);
            }
        }
    }
}
