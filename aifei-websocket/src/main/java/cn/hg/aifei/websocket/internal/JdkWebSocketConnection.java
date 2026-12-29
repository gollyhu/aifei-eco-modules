/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

import cn.hg.aifei.websocket.WebSocketException;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单条连接的传输体：读循环、写侧发帧、心跳保活与探活、关闭握手与关闭码映射都在此实现一次。
 *
 * <p>握手由 {@link Rfc6455Handshake} 完成、帧编解码由 {@link Rfc6455FrameCodec} 完成、Socket 创建与关闭由
 * {@link JdkSocketUtil} 完成，本类只负责把它们编排成一条连接的生命周期：</p>
 *
 * <ul>
 * <li>客户端角色：{@link #connectAsync()} 在自有线程上完成建连与握手，成功后回调 {@code onOpen} 并转入读循环；</li>
 * <li>服务端角色：在已完成握手的 {@link Socket} 上构造，{@link #beginReading()} 启动读循环与心跳，
 *     建连成功的 {@code onOpen} 由服务端在登记会话时触发，本类不重复触发；</li>
 * <li>收到 ping 自动回 pong（载荷原样回带）；ping / pong 不上浮为消息、不产生用户回调；</li>
 * <li>分片（含控制帧穿插）由本类聚合后一次性上浮，聚合上限取
 *     {@link Rfc6455FrameCodec#MAX_AGGREGATED_BYTES}；</li>
 * <li>全部终结路径（主动关闭、对端关闭、握手失败、传输错误、心跳超时、协议错误）都收敛到
 *     {@link #finish(int, String)}，保证 {@code onClose} 恰好一次且关闭原因不为 {@code null}。</li>
 * </ul>
 *
 * <p>本类属内部实现，不是公共 API。线程安全：收发、关闭可从任意线程调用，写侧串行化；读循环由本类自有线程
 * 驱动，回调在该读线程上执行。</p>
 */
public final class JdkWebSocketConnection {

    /**
     * 心跳调度与探活判定的共用节拍（毫秒）。
     */
    private static final long HEARTBEAT_TICK_MILLIS = 200L;

    /**
     * 流缓冲区大小（字节）。
     */
    private static final int BUFFER_SIZE = 8192;

    /**
     * 建连超时（毫秒）；固定值，不提供配置项。
     */
    private static final int CONNECT_TIMEOUT_MILLIS = 5000;

    /**
     * {@code ws} 缺省端口。
     */
    private static final int DEFAULT_WS_PORT = 80;

    /**
     * {@code wss} 缺省端口。
     */
    private static final int DEFAULT_WSS_PORT = 443;

    /**
     * 心跳线程工厂：线程为守护线程，随 JVM 退出而终止。
     */
    private static final ThreadFactory HEARTBEAT_THREAD_FACTORY = new ThreadFactory() {

        private final AtomicInteger counter = new AtomicInteger();

        /** 创建心跳调度与心跳写出的守护线程。 */
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "aifei-websocket-heartbeat-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    };

    /**
     * 全部连接共用的心跳调度线程；未开启心跳的连接不占用本线程。
     */
    private static final ScheduledExecutorService HEARTBEAT_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(HEARTBEAT_THREAD_FACTORY);

    /**
     * ping 的阻塞写出独立成线程，避免慢连接拖垮 {@link #HEARTBEAT_EXECUTOR} 而连累全部连接的心跳。
     */
    private static final ExecutorService HEARTBEAT_WRITE_EXECUTOR =
            Executors.newSingleThreadExecutor(HEARTBEAT_THREAD_FACTORY);

    /**
     * 读线程与建连线程的序号，仅用于线程命名。
     */
    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger();

    /**
     * 保护状态迁移与套接字字段的锁；持有期间不做任何 I/O 与回调。
     */
    private final Object lock = new Object();

    /**
     * 写侧串行化锁：数据帧、控制帧与关闭帧都经它串行写出。
     */
    private final Object writeLock = new Object();

    /**
     * 客户端角色的事件接收者；与服务端角色二选一。
     */
    private final JdkWebSocketClient client;

    /**
     * 服务端角色的事件接收者；与客户端角色二选一。
     */
    private final JdkWebSocketServer server;

    /**
     * 服务端角色所属会话；客户端角色为 {@code null}。
     */
    private final JdkWebSocketSession session;

    /**
     * 是否为客户端角色：决定发帧掩码与入站帧的掩码要求。
     */
    private final boolean clientRole;

    /**
     * 心跳周期（秒）；{@code 0} 表示禁用。
     */
    private final int heartbeatSeconds;

    /**
     * 目标地址；仅客户端角色使用。
     */
    private final String uri;

    /**
     * 握手附加请求头；仅客户端角色使用。
     */
    private final Map<String, String> headers;

    /**
     * 套接字；建连前或已释放时为 {@code null}。
     */
    private Socket socket;

    /**
     * 入站流；建连完成后可用。
     */
    private InputStream in;

    /**
     * 出站流；建连完成后可用。
     */
    private OutputStream out;

    /**
     * 连接状态；迁移在 {@link #lock} 内完成。
     */
    private volatile State state;

    /**
     * 是否已上报过关闭；保证 {@code onClose} 恰好一次。
     */
    private volatile boolean closeReported;

    /**
     * 上次发出 ping 的时刻（毫秒）。
     */
    private volatile long lastPingMillis;

    /**
     * 上次收到 pong 的时刻（毫秒）。
     */
    private volatile long lastPongMillis;

    /**
     * 心跳任务句柄；未启用心跳或已取消时为 {@code null}。
     */
    private volatile ScheduledFuture<?> heartbeatTask;

    /**
     * 未完成的分片累加缓冲；受读线程独占。
     */
    private ByteArrayOutputStream fragments;

    /**
     * 当前分片序列的首帧 opcode；受读线程独占。
     */
    private int fragmentOpcode;

    /**
     * 以客户端角色构造一条连接：稍后由 {@link #connectAsync()} 在该类自有线程上完成建连与握手。
     *
     * @param uri 目标地址，形如 {@code ws://host:port/path} 或 {@code wss://host:port/path}
     * @param headers 握手附加请求头；可为 {@code null}，内部做副本
     * @param heartbeatSeconds 心跳周期（秒）；{@code 0} 表示禁用
     * @param client 客户端事件接收者
     * @throws IllegalArgumentException {@code uri} 或 {@code client} 为 {@code null}
     */
    public JdkWebSocketConnection(String uri, Map<String, String> headers, int heartbeatSeconds,
            JdkWebSocketClient client) {
        if (uri == null) {
            throw new IllegalArgumentException("uri can not be null");
        }
        if (client == null) {
            throw new IllegalArgumentException("client can not be null");
        }
        this.uri = uri;
        this.headers = new LinkedHashMap<String, String>();
        if (headers != null) {
            this.headers.putAll(headers);
        }
        this.heartbeatSeconds = heartbeatSeconds;
        this.client = client;
        this.server = null;
        this.session = null;
        this.clientRole = true;
        this.state = State.CONNECTING;
    }

    /**
     * 以服务端角色构造一条连接：握手已由调用方完成，本对象直接从读循环开始工作。
     *
     * <p>流由调用方传入：握手阶段已在同一输入流上读过请求头，此处不得另建缓冲流，否则缓冲区里的后续字节会丢失。</p>
     *
     * @param socket 已完成握手的套接字
     * @param in 该套接字的输入流（与握手阶段同一实例）
     * @param out 该套接字的输出流（与握手阶段同一实例）
     * @param heartbeatSeconds 心跳周期（秒）；{@code 0} 表示禁用
     * @param server 服务端事件接收者
     * @param session 本连接所属会话
     * @throws IllegalArgumentException 任一参数为 {@code null}
     */
    public JdkWebSocketConnection(Socket socket, InputStream in, OutputStream out, int heartbeatSeconds,
            JdkWebSocketServer server, JdkWebSocketSession session) {
        if (socket == null) {
            throw new IllegalArgumentException("socket can not be null");
        }
        if (in == null || out == null) {
            throw new IllegalArgumentException("streams can not be null");
        }
        if (server == null) {
            throw new IllegalArgumentException("server can not be null");
        }
        if (session == null) {
            throw new IllegalArgumentException("session can not be null");
        }
        this.socket = socket;
        this.in = in;
        this.out = out;
        this.heartbeatSeconds = heartbeatSeconds;
        this.client = null;
        this.server = server;
        this.session = session;
        this.clientRole = false;
        this.state = State.OPEN;
        this.uri = null;
        this.headers = new LinkedHashMap<String, String>();
    }

    /**
     * 客户端角色：在自有线程上完成建连与握手，成功后回调 {@code onOpen} 并转入读循环。
     *
     * <p>失败收敛为「{@code onError} → {@code onClose}（关闭码 {@code -1}）」，且只上报一次。</p>
     */
    public void connectAsync() {
        Thread thread = new Thread(new Runnable() {

            /** 在该线程上完成建连、握手与读循环。 */
            @Override
            public void run() {
                connectAndRead();
            }
        }, "aifei-websocket-client-" + THREAD_COUNTER.incrementAndGet());
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * 服务端角色：启动心跳与读循环；不触发 {@code onOpen}（由服务端在登记会话时触发）。
     */
    public void beginReading() {
        startHeartbeat();
        Thread thread = new Thread(new Runnable() {

            /** 在该线程上运行读循环。 */
            @Override
            public void run() {
                readLoop();
            }
        }, "aifei-websocket-reader-" + THREAD_COUNTER.incrementAndGet());
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * 发送一条文本消息。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     * @throws IllegalStateException 连接未就绪；消息被丢弃
     * @throws WebSocketException 写出失败
     */
    public void sendText(String text) {
        if (text == null) {
            throw new IllegalArgumentException("text can not be null");
        }
        writeDataFrame(Rfc6455FrameCodec.OPCODE_TEXT, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 发送一条二进制消息。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     * @throws IllegalStateException 连接未就绪；消息被丢弃
     * @throws WebSocketException 写出失败
     */
    public void sendBinary(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("bytes can not be null");
        }
        writeDataFrame(Rfc6455FrameCodec.OPCODE_BINARY, bytes);
    }

    /**
     * 关闭本条连接：发出关闭帧、上报一次关闭并释放套接字；幂等，已关闭或关闭中时为无操作。
     *
     * <p>尚在建连时只中止本次建连：不写关闭帧，按「无关闭帧」收敛。</p>
     *
     * @param code 关闭码，本端主动关闭时为 {@link Rfc6455FrameCodec#CLOSE_NORMAL} 或
     *        {@link Rfc6455FrameCodec#CLOSE_GOING_AWAY}
     * @param reason 关闭原因；可为 {@code null}
     */
    public void close(int code, String reason) {
        boolean connecting;
        synchronized (lock) {
            if (state == State.CLOSED || state == State.CLOSING) {
                return;
            }
            connecting = state == State.CONNECTING;
            state = State.CLOSING;
        }
        if (connecting) {
            finish(Rfc6455FrameCodec.NO_CLOSE_CODE, "");
            return;
        }
        try {
            writeCloseFrame(code, reason);
        } catch (IOException ignored) {
            // 关闭帧尽力发出，写出失败仍按本端关闭收敛
        }
        finish(code, reason);
    }

    /**
     * 返回本条连接是否已建立且可收发。
     *
     * @return 已建立且可收发时 {@code true}
     */
    public boolean isOpen() {
        return state == State.OPEN;
    }

    /**
     * 返回远端地址；尚未建连或不可用时返回 {@code null}。
     *
     * @return 远端地址；不可用时 {@code null}
     */
    public String remoteAddress() {
        Socket current;
        synchronized (lock) {
            current = socket;
        }
        return current == null ? null : JdkSocketUtil.formatAddress(current.getRemoteSocketAddress());
    }

    /**
     * 客户端角色的建连线程主体：建连 → 握手 → {@code onOpen} → 读循环；任一环节失败按同一路径收敛。
     */
    private void connectAndRead() {
        try {
            URI target = URI.create(uri);
            boolean secure = "wss".equalsIgnoreCase(target.getScheme());
            String host = target.getHost();
            if (host == null) {
                throw new IOException("websocket uri must carry a host: " + uri);
            }
            int defaultPort = secure ? DEFAULT_WSS_PORT : DEFAULT_WS_PORT;
            int port = target.getPort() == -1 ? defaultPort : target.getPort();
            String rawPath = target.getRawPath();
            String path = rawPath == null || rawPath.isEmpty() ? "/" : rawPath;
            String query = target.getRawQuery();
            String requestTarget = query == null ? path : path + "?" + query;
            String hostHeader = port == defaultPort ? host : host + ":" + port;

            Socket connected = JdkSocketUtil.connect(host, port, CONNECT_TIMEOUT_MILLIS, secure);
            synchronized (lock) {
                if (state != State.CONNECTING) {
                    JdkSocketUtil.closeQuietly(connected);
                    return;
                }
                socket = connected;
                in = new BufferedInputStream(connected.getInputStream(), BUFFER_SIZE);
                out = new BufferedOutputStream(connected.getOutputStream(), BUFFER_SIZE);
            }
            String key = Rfc6455Handshake.newKey();
            Rfc6455Handshake.writeRequest(out, hostHeader, requestTarget, key, headers);
            out.flush();
            Rfc6455Handshake.Response response = Rfc6455Handshake.readResponse(in);
            Rfc6455Handshake.verifyResponse(response, Rfc6455Handshake.acceptFor(key));
            synchronized (lock) {
                if (state != State.CONNECTING) {
                    return;
                }
                state = State.OPEN;
            }
            startHeartbeat();
            client.handleOpen();
            readLoop();
        } catch (Throwable error) {
            fail(Rfc6455FrameCodec.NO_CLOSE_CODE, error);
        } finally {
            release();
        }
    }

    /**
     * 读循环：解码入站帧并按帧类型分派；退出即表示本条连接终结。
     */
    private void readLoop() {
        try {
            while (true) {
                Rfc6455FrameCodec.Frame frame = Rfc6455FrameCodec.decode(in, !clientRole);
                if (frame == null) {
                    finish(Rfc6455FrameCodec.NO_CLOSE_CODE, "");
                    return;
                }
                if (!handleFrame(frame)) {
                    return;
                }
            }
        } catch (Rfc6455FrameCodec.ProtocolException e) {
            fail(e.closeCode(), e);
        } catch (IOException e) {
            fail(Rfc6455FrameCodec.NO_CLOSE_CODE, e);
        } catch (RuntimeException e) {
            fail(Rfc6455FrameCodec.NO_CLOSE_CODE, e);
        } finally {
            release();
        }
    }

    /**
     * 处理一个入站帧：ping 回 pong、pong 更新探活时刻、关闭帧回显并收敛，数据帧交分片聚合。
     *
     * @param frame 已解码的帧
     * @return 继续读循环时 {@code true}；已收敛（收到关闭帧）时为 {@code false}
     * @throws IOException 自动回 pong / 回显关闭帧时写出失败，或分片聚合发现协议错误
     */
    private boolean handleFrame(Rfc6455FrameCodec.Frame frame) throws IOException {
        int opcode = frame.opcode();
        if (opcode == Rfc6455FrameCodec.OPCODE_PING) {
            sendControlFrame(Rfc6455FrameCodec.OPCODE_PONG, frame.payload());
            return true;
        }
        if (opcode == Rfc6455FrameCodec.OPCODE_PONG) {
            lastPongMillis = System.currentTimeMillis();
            return true;
        }
        if (opcode == Rfc6455FrameCodec.OPCODE_CLOSE) {
            int code = Rfc6455FrameCodec.closeCode(frame.payload());
            String reason = Rfc6455FrameCodec.closeReason(frame.payload());
            byte[] echo = code == Rfc6455FrameCodec.NO_CLOSE_CODE
                    ? new byte[0]
                    : Rfc6455FrameCodec.closePayload(code, null);
            sendControlFrame(Rfc6455FrameCodec.OPCODE_CLOSE, echo);
            finish(code, reason);
            return false;
        }
        accumulate(frame);
        return true;
    }

    /**
     * 分片聚合：数据帧与延续帧按序拼接，控制帧由 {@link #handleFrame(Rfc6455FrameCodec.Frame)} 先行处理，
     * 因此自然支持控制帧穿插在分片序列中间。
     *
     * @param frame 数据帧或延续帧
     * @throws Rfc6455FrameCodec.ProtocolException 分片序列非法，或聚合后超过上限
     */
    private void accumulate(Rfc6455FrameCodec.Frame frame) throws Rfc6455FrameCodec.ProtocolException {
        int opcode = frame.opcode();
        if (opcode == Rfc6455FrameCodec.OPCODE_CONTINUATION) {
            if (fragments == null) {
                throw new Rfc6455FrameCodec.ProtocolException(Rfc6455FrameCodec.CLOSE_PROTOCOL_ERROR,
                        "unexpected continuation frame");
            }
            appendFragment(frame.payload());
            if (frame.fin()) {
                byte[] data = fragments.toByteArray();
                fragments = null;
                deliver(fragmentOpcode, data);
            }
            return;
        }
        if (fragments != null) {
            throw new Rfc6455FrameCodec.ProtocolException(Rfc6455FrameCodec.CLOSE_PROTOCOL_ERROR,
                    "expected continuation frame");
        }
        if (frame.fin()) {
            deliver(opcode, frame.payload());
            return;
        }
        fragmentOpcode = opcode;
        fragments = new ByteArrayOutputStream();
        appendFragment(frame.payload());
    }

    /**
     * 追加一段分片载荷；超出聚合上限即以关闭码 {@code 1009} 报错。
     *
     * @param payload 本段载荷
     * @throws Rfc6455FrameCodec.ProtocolException 聚合后超过 16 MiB 上限
     */
    private void appendFragment(byte[] payload) throws Rfc6455FrameCodec.ProtocolException {
        if ((long) fragments.size() + (long) payload.length > (long) Rfc6455FrameCodec.MAX_AGGREGATED_BYTES) {
            fragments = null;
            throw new Rfc6455FrameCodec.ProtocolException(Rfc6455FrameCodec.CLOSE_MESSAGE_TOO_BIG,
                    "aggregated message exceeds " + Rfc6455FrameCodec.MAX_AGGREGATED_BYTES + " bytes");
        }
        fragments.write(payload, 0, payload.length);
    }

    /**
     * 上浮一条完整消息：文本按 UTF-8 严格解码（非法即 {@code 1007}），二进制原样上浮。
     *
     * @param opcode 首帧 opcode
     * @param data 聚合后的载荷
     * @throws Rfc6455FrameCodec.ProtocolException 文本载荷不是合法 UTF-8
     */
    private void deliver(int opcode, byte[] data) throws Rfc6455FrameCodec.ProtocolException {
        if (opcode == Rfc6455FrameCodec.OPCODE_TEXT) {
            deliverText(Rfc6455FrameCodec.decodeUtf8(data));
            return;
        }
        deliverBinary(data);
    }

    /**
     * 运行态故障收敛：先转投 {@code onError}，已建立的连接再按映射出的关闭码发关闭帧，最后上报关闭；本端已发起
     * 关闭或已收敛时不再上报。
     *
     * @param closeCode 映射出的关闭码；无可用关闭码时为 {@link Rfc6455FrameCodec#NO_CLOSE_CODE}
     * @param error 原始故障
     */
    private void fail(int closeCode, Throwable error) {
        boolean established;
        synchronized (lock) {
            if (closeReported || state == State.CLOSING || state == State.CLOSED) {
                return;
            }
            established = state == State.OPEN;
            state = State.CLOSING;
        }
        deliverError(toFailure(error));
        if (established && closeCode != Rfc6455FrameCodec.NO_CLOSE_CODE) {
            try {
                writeCloseFrame(closeCode, "");
            } catch (IOException ignored) {
                // 关闭帧尽力发出，写出失败仍按故障收敛
            }
        }
        finish(closeCode, "");
    }

    /**
     * 全部终结路径的唯一收敛点：置为已关闭、释放套接字与心跳，并保证关闭上报恰好一次。
     *
     * @param code 关闭码
     * @param reason 关闭原因；可为 {@code null}
     */
    private void finish(int code, String reason) {
        boolean report;
        synchronized (lock) {
            report = !closeReported;
            closeReported = true;
            state = State.CLOSED;
        }
        release();
        if (report) {
            deliverClose(code, reason);
        }
    }

    /**
     * 释放本条连接的传输资源：关闭套接字并取消心跳任务；可重复调用。套接字引用保留，供关闭回调读取远端地址。
     */
    private void release() {
        Socket current = socket;
        JdkSocketUtil.closeQuietly(current);
        cancelHeartbeat();
    }

    /**
     * 把文本消息交给角色对应的事件接收者：客户端交客户端实现，服务端交服务端实现。
     *
     * @param text 收到的文本
     */
    private void deliverText(String text) {
        if (client != null) {
            client.handleText(text);
            return;
        }
        server.handleSessionText(session, text);
    }

    /**
     * 把二进制消息交给角色对应的事件接收者：客户端交客户端实现，服务端交服务端实现。
     *
     * @param bytes 收到的二进制内容
     */
    private void deliverBinary(byte[] bytes) {
        if (client != null) {
            client.handleBinary(bytes);
            return;
        }
        server.handleSessionBinary(session, bytes);
    }

    /**
     * 把运行态故障交给角色对应的事件接收者。
     *
     * @param error 已包装为 {@link WebSocketException} 的故障
     */
    private void deliverError(WebSocketException error) {
        if (client != null) {
            client.handleError(error);
            return;
        }
        server.handleError(session, error);
    }

    /**
     * 把连接终结交给角色对应的事件接收者；无原因时的 {@code ""} 归一在此完成，调用方无需判空。
     *
     * @param code 关闭码
     * @param reason 关闭原因；可为 {@code null}
     */
    private void deliverClose(int code, String reason) {
        String text = reason == null ? "" : reason;
        if (client != null) {
            client.handleClose(code, text);
            return;
        }
        server.handleSessionClose(session, code, text);
    }

    /**
     * 写出一个数据帧；连接非 OPEN 时抛 {@link IllegalStateException}（消息不排队、直接丢弃）。
     *
     * @param opcode 帧 opcode
     * @param payload 载荷
     * @throws IllegalStateException 连接未就绪
     * @throws WebSocketException 写出失败
     */
    private void writeDataFrame(int opcode, byte[] payload) {
        synchronized (writeLock) {
            if (state != State.OPEN) {
                throw new IllegalStateException("send is only allowed when the connection is open");
            }
            try {
                out.write(Rfc6455FrameCodec.encode(opcode, true, payload, clientRole));
                out.flush();
            } catch (IOException e) {
                throw new WebSocketException("failed to send frame", e);
            }
        }
    }

    /**
     * 写出一个控制帧（pong / 关闭回显 / 心跳 ping）；连接非 OPEN 时静默跳过。
     *
     * @param opcode 控制帧 opcode
     * @param payload 载荷
     */
    private void sendControlFrame(int opcode, byte[] payload) {
        synchronized (writeLock) {
            if (state != State.OPEN) {
                return;
            }
            try {
                out.write(Rfc6455FrameCodec.encode(opcode, true, payload, clientRole));
                out.flush();
            } catch (IOException ignored) {
                // 控制帧尽力发出，写出失败交由读循环或心跳探活收敛
            }
        }
    }

    /**
     * 写出关闭帧；不判定连接状态，供关闭与故障收敛路径在状态迁移后调用。
     *
     * @param code 关闭码
     * @param reason 关闭原因；可为 {@code null}
     * @throws IOException 写出失败
     */
    private void writeCloseFrame(int code, String reason) throws IOException {
        synchronized (writeLock) {
            out.write(Rfc6455FrameCodec.encode(Rfc6455FrameCodec.OPCODE_CLOSE, true,
                    Rfc6455FrameCodec.closePayload(code, reason), clientRole));
            out.flush();
        }
    }

    /**
     * 启动心跳：按 {@code heartbeatSeconds} 周期发 ping，并在 {@code 1.5 × heartbeatSeconds} 内未收到 pong 时
     * 判定连接丢失。{@code heartbeatSeconds <= 0} 时不启用。
     */
    private void startHeartbeat() {
        if (heartbeatSeconds <= 0) {
            return;
        }
        final long periodMillis = heartbeatSeconds * 1000L;
        final long timeoutMillis = (long) (periodMillis * 1.5);
        lastPingMillis = 0L;
        lastPongMillis = System.currentTimeMillis();
        heartbeatTask = HEARTBEAT_EXECUTOR.scheduleWithFixedDelay(new Runnable() {

            /** 按节拍做一次心跳检查。 */
            @Override
            public void run() {
                tickHeartbeat(periodMillis, timeoutMillis);
            }
        }, 0L, HEARTBEAT_TICK_MILLIS, TimeUnit.MILLISECONDS);
    }

    /**
     * 一次心跳检查：到周期即发 ping；超过探活上限未收到 pong 即判连接丢失并走统一收敛。
     *
     * @param periodMillis ping 周期（毫秒）
     * @param timeoutMillis 探活上限（毫秒）
     */
    private void tickHeartbeat(long periodMillis, long timeoutMillis) {
        if (state != State.OPEN) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastPingMillis >= periodMillis) {
            lastPingMillis = now;
            HEARTBEAT_WRITE_EXECUTOR.submit(new Runnable() {

                /** 在心跳写线程上写出 ping，慢连接不影响其它连接的心跳。 */
                @Override
                public void run() {
                    sendControlFrame(Rfc6455FrameCodec.OPCODE_PING, new byte[0]);
                }
            });
        }
        if (now - lastPongMillis <= timeoutMillis) {
            return;
        }
        fail(Rfc6455FrameCodec.NO_CLOSE_CODE, new WebSocketException("heartbeat timeout: no pong received"));
    }

    /**
     * 取消心跳任务；可重复调用。
     */
    private void cancelHeartbeat() {
        ScheduledFuture<?> task = heartbeatTask;
        if (task != null) {
            task.cancel(false);
            heartbeatTask = null;
        }
    }

    /**
     * 把任意故障包装为 {@link WebSocketException}；已是该类型时原样返回，避免重复包装。
     *
     * @param error 原始故障
     * @return 运行态故障
     */
    private WebSocketException toFailure(Throwable error) {
        if (error instanceof WebSocketException) {
            return (WebSocketException) error;
        }
        return new WebSocketException("web socket transport failure", error);
    }

    /**
     * 本条连接的状态；仅在本类内部用于收发与关闭判定，不对外暴露。
     */
    private enum State {

        /**
         * 建连中。
         */
        CONNECTING,

        /**
         * 已建立且可收发。
         */
        OPEN,

        /**
         * 关闭中：已发起关闭或已进入故障收敛。
         */
        CLOSING,

        /**
         * 已关闭。
         */
        CLOSED
    }
}
