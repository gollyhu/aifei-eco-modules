/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.Test;

/**
 * 客户端公共行为测试：配置语义、幂等连接与关闭、发送前置校验、{@code onClose} 恰好一次与关闭码、
 * 用户关闭后不自动重连、回调保护与监听器缺省方法。
 *
 * <p>对端是进程内的真实服务端（随机端口回环）或裸 TCP 端点（黑洞 / 非 101 响应）；用例只使用公共 API
 * 与 JDK 类型，不依赖外部网络。</p>
 */
public class WebSocketClientTest {

    /**
     * 事件等待上限（毫秒）。
     */
    private static final long TIMEOUT_MILLIS = 5000L;

    /**
     * 建连前未打开：{@code isOpen()} 为 {@code false}，且从未连接时 {@code close()} 不产生任何关闭回调。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldStartClosedWithoutConnection() throws InterruptedException {
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig("ws://127.0.0.1:1/"), listener);
        try {
            assertFalse(client.isOpen());

            client.close();
            client.close();
            sleepQuietly(200L);

            assertFalse(client.isOpen());
            assertEquals("从未连接时 close() 不应产生 onClose 回调", 0, listener.closeCount.get());
        } finally {
            client.close();
        }
    }

    /**
     * {@code null} 参数一律抛 {@link IllegalArgumentException}，先于状态判定，且不影响已建立的连接。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldRejectNullSendArguments() throws InterruptedException {
        WebSocketServer server = startServer(new RecordingServer());
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            assertThrows(IllegalArgumentException.class, () -> client.send((String) null));
            assertThrows(IllegalArgumentException.class, () -> client.send((byte[]) null));

            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            assertThrows(IllegalArgumentException.class, () -> client.send((String) null));
            assertThrows(IllegalArgumentException.class, () -> client.send((byte[]) null));
            assertTrue("参数错误不得破坏已建立的连接", client.isOpen());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 非 {@code OPEN} 时 {@code send} 抛 {@link IllegalStateException}：消息不排队、直接丢弃。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldRejectSendWhenNotOpen() throws InterruptedException {
        WebSocketServer server = startServer(new RecordingServer());
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            assertThrows(IllegalStateException.class, () -> client.send("before-connect"));
            assertThrows(IllegalStateException.class, () -> client.send(new byte[] {1}));

            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            client.close();
            assertTrue(listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            assertThrows("关闭后发送应抛 IllegalStateException", IllegalStateException.class,
                    () -> client.send("after-close"));
            assertThrows("关闭后发送应抛 IllegalStateException", IllegalStateException.class,
                    () -> client.send(new byte[] {1}));
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 工厂的两个参数都不得为 {@code null}。
     */
    @Test
    public void shouldRejectNullFactoryArguments() {
        ClientListener clientListener = new RecordingClient();
        ServerListener serverListener = new RecordingServer();
        ClientConfig clientConfig = clientConfig("ws://127.0.0.1:9000/");
        ServerConfig serverConfig = ServerConfig.of(0);

        assertThrows(IllegalArgumentException.class, () -> WebSocketUtil.createClient(null, clientListener));
        assertThrows(IllegalArgumentException.class, () -> WebSocketUtil.createClient(clientConfig, null));
        assertThrows(IllegalArgumentException.class, () -> WebSocketUtil.createServer(null, serverListener));
        assertThrows(IllegalArgumentException.class, () -> WebSocketUtil.createServer(serverConfig, null));
    }

    /**
     * 目标地址必须非空白且以 {@code ws://} / {@code wss://} 开头，协议非法在创建实例时即失败。
     */
    @Test
    public void shouldRejectUriWithoutWsScheme() {
        assertThrows(IllegalArgumentException.class, () -> ClientConfig.of(null));
        assertThrows(IllegalArgumentException.class, () -> ClientConfig.of("   "));

        ClientConfig httpConfig = ClientConfig.of("http://127.0.0.1:9000/");
        RecordingClient listener = new RecordingClient();
        assertThrows(IllegalArgumentException.class, () -> WebSocketUtil.createClient(httpConfig, listener));

        WebSocketClient wssClient = WebSocketUtil.createClient(
                ClientConfig.of("wss://127.0.0.1:9000/ws"), listener);
        try {
            assertFalse(wssClient.isOpen());
        } finally {
            wssClient.close();
        }
    }

    /**
     * {@link ClientConfig} 的默认值：心跳 30 秒、无握手附加请求头，且请求头视图只读。
     */
    @Test
    public void shouldUseDefaultClientConfigValues() {
        ClientConfig config = ClientConfig.of("ws://127.0.0.1:9000/ws");

        assertEquals("ws://127.0.0.1:9000/ws", config.uri());
        assertEquals("心跳间隔默认为 30 秒", 30, config.heartbeatSeconds());
        assertTrue(config.headers().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> config.headers().put("X-Test", "1"));
    }

    /**
     * {@link ClientConfig} 的取值校验：心跳范围、请求头副本与非法请求头。
     */
    @Test
    public void shouldValidateClientConfigValues() {
        ClientConfig config = ClientConfig.of("ws://127.0.0.1:9000/ws");
        assertSame("setter 应支持链式调用", config, config.setHeartbeatSeconds(0));
        assertEquals(0, config.heartbeatSeconds());
        assertEquals(15, config.setHeartbeatSeconds(15).heartbeatSeconds());
        assertThrows(IllegalArgumentException.class, () -> config.setHeartbeatSeconds(-1));
        assertThrows(IllegalArgumentException.class, () -> config.setHeartbeatSeconds(2147484));

        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Authorization", "Bearer t0ken");
        assertSame(config, config.setHeaders(headers));
        headers.put("X-Late", "ignored");
        assertEquals("请求头应为副本", 1, config.headers().size());
        assertEquals("Bearer t0ken", config.headers().get("Authorization"));

        assertThrows(IllegalArgumentException.class, () -> config.setHeaders(null));

        Map<String, String> badName = new LinkedHashMap<String, String>();
        badName.put("X:Bad", "v");
        assertThrows(IllegalArgumentException.class, () -> config.setHeaders(badName));

        Map<String, String> badValue = new LinkedHashMap<String, String>();
        badValue.put("X-Test", "v\r\nX-Injected: 1");
        assertThrows(IllegalArgumentException.class, () -> config.setHeaders(badValue));

        Map<String, String> nullValue = new LinkedHashMap<String, String>();
        nullValue.put("X-Test", null);
        assertThrows(IllegalArgumentException.class, () -> config.setHeaders(nullValue));
    }

    /**
     * {@code connect()} 幂等：建连中重复调用不抛异常、不改变状态；{@code close()} 中止本次建连并按
     * 「无关闭帧」收敛（关闭码 {@code -1}、原因空串）。
     *
     * @throws Exception 绑定或等待失败
     */
    @Test
    public void shouldTreatRepeatedConnectWhileConnectingAsNoOp() throws Exception {
        BlackholeServer blackhole = new BlackholeServer();
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(blackhole.uri()), listener);
        try {
            client.connect();
            client.connect();
            client.connect();

            assertFalse("握手未完成前不得视为已打开", client.isOpen());

            client.close();
            assertTrue(listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("建连尚未完成时关闭应无可用关闭帧", -1, listener.lastCloseCode);
            assertEquals("关闭原因不得为 null", "", listener.lastCloseReason);
            assertFalse(client.isOpen());
        } finally {
            client.close();
            blackhole.close();
        }
    }

    /**
     * 已打开时重复 {@code connect()} 为无操作：不新建连接、不重复触发 {@code onOpen}。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldTreatRepeatedConnectWhileOpenAsNoOp() throws InterruptedException {
        WebSocketServer server = startServer(new RecordingServer());
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.connect();
            client.connect();
            sleepQuietly(200L);

            assertTrue(client.isOpen());
            assertEquals("已打开时重复 connect() 不应新建连接", 1, listener.openCount.get());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 用户主动 {@code close()}：{@code onClose} 恰好一次、关闭码 {@code 1000}、原因非 {@code null}。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldFireOnCloseExactlyOnceOnUserClose() throws InterruptedException {
        WebSocketServer server = startServer(new RecordingServer());
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.close();
            assertTrue(listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals(1000, listener.lastCloseCode);
            assertNotNull("关闭原因不得为 null", listener.lastCloseReason);
            assertEquals("", listener.lastCloseReason);
            assertFalse(client.isOpen());

            sleepQuietly(400L);
            assertEquals("onClose 必须恰好一次", 1, listener.closeCount.get());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 用户主动 {@code close()} 后永不触发自动重连。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldNotReconnectAfterUserClose() throws InterruptedException {
        WebSocketServer server = startServer(new RecordingServer());
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.close();
            assertTrue(listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            // 首个退避区间为 400~600 毫秒，等待两倍以上确认未发生任何重连
            sleepQuietly(1200L);
            assertEquals("用户关闭后不得自动重连", 1, listener.openCount.get());
            assertEquals(1, listener.closeCount.get());
            assertFalse(client.isOpen());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 用户关闭后允许再次显式 {@code connect()}，重新建连并触发 {@code onOpen}。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldConnectAgainAfterClose() throws InterruptedException {
        WebSocketServer server = startServer(new RecordingServer());
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.close();
            assertTrue(listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.connect();
            awaitCondition(() -> listener.openCount.get() >= 2, TIMEOUT_MILLIS,
                    "close() 后再次 connect() 应重新建连");
            assertTrue(client.isOpen());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 握手失败：先转投 {@code onError}（唯一异常类型 {@link WebSocketException}），再以关闭码 {@code -1}、
     * 原因空串收敛 {@code onClose}。
     *
     * @throws Exception 绑定或等待失败
     */
    @Test
    public void shouldReportNoCloseFrameWhenHandshakeFails() throws Exception {
        PlainRejectServer peer = new PlainRejectServer();
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(peer.uri()), listener);
        try {
            client.connect();
            assertTrue("握手失败应触发 onClose", listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            assertEquals("无可用关闭帧时关闭码为 -1", -1, listener.lastCloseCode);
            assertEquals("关闭原因不得为 null", "", listener.lastCloseReason);
            Throwable error = listener.lastError.get();
            assertNotNull("握手失败应转投 onError", error);
            assertSame("运行态故障一律为 WebSocketException", WebSocketException.class, error.getClass());
            assertNotNull("底层故障应以 cause 保留", error.getCause());
            assertFalse(client.isOpen());
        } finally {
            client.close();
            peer.close();
        }
    }

    /**
     * 监听器只需覆写关心的事件：两个监听器的全 {@code default} 实现可直接调用，只覆写 {@code onText}
     * 的客户端监听器也能正常收消息。
     *
     * @throws Exception 建连或等待失败
     */
    @Test
    public void shouldSupportMinimalListenerImplementations() throws Exception {
        ClientListener emptyClientListener = new ClientListener() { };
        emptyClientListener.onOpen();
        emptyClientListener.onText("text");
        emptyClientListener.onBinary(new byte[] {1});
        emptyClientListener.onClose(1000, "");
        emptyClientListener.onError(new WebSocketException("ignored"));

        ServerListener emptyServerListener = new ServerListener() { };
        emptyServerListener.onOpen(null);
        emptyServerListener.onText(null, "text");
        emptyServerListener.onBinary(null, new byte[] {1});
        emptyServerListener.onClose(null, 1000, "");
        emptyServerListener.onError(null, new WebSocketException("ignored"));

        WebSocketServer server = startServer(new EchoServerListener());
        final BlockingQueue<String> received = new LinkedBlockingQueue<String>();
        ClientListener onlyText = new ClientListener() {

            /** 只关心文本消息。 */
            @Override
            public void onText(String text) {
                received.add(text);
            }
        };
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), onlyText);
        try {
            client.connect();
            awaitCondition(client::isOpen, TIMEOUT_MILLIS, "应能在超时内建连");

            client.send("only-text");

            assertEquals("only-text", received.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 回调内抛出的异常被转投 {@code onError}，不中断传输线程：后续消息回调仍能正常触发。
     *
     * @throws Exception 建连或等待失败
     */
    @Test
    public void shouldConvertListenerExceptionToOnError() throws Exception {
        RecordingServer serverListener = new RecordingServer();
        WebSocketServer server = startServer(serverListener);
        ThrowingOnOpenListener listener = new ThrowingOnOpenListener();
        WebSocketClient client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
        try {
            client.connect();
            assertTrue("回调异常应转投 onError", listener.errorLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertTrue(listener.lastError.get() instanceof IllegalStateException);
            assertEquals("listener-onOpen-boom", listener.lastError.get().getMessage());

            assertTrue(serverListener.sessionLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            server.broadcast("after-listener-error");

            assertTrue("后续回调不应受影响", listener.textLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("after-listener-error", listener.lastText.get());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 构造关闭心跳的客户端配置，避免用例受心跳周期干扰。
     *
     * @param uri 目标地址
     * @return 客户端配置
     */
    private static ClientConfig clientConfig(String uri) {
        return ClientConfig.of(uri).setHeartbeatSeconds(0);
    }

    /**
     * 启动一个随机端口的回环服务端。
     *
     * @param listener 服务端回调
     * @return 已启动的服务端
     */
    private static WebSocketServer startServer(ServerListener listener) {
        WebSocketServer server = WebSocketUtil.createServer(ServerConfig.of(0).setHeartbeatSeconds(0), listener);
        server.start();
        return server;
    }

    /**
     * 由服务端实际端口构造回环地址。
     *
     * @param server 已启动的服务端
     * @return 目标地址
     */
    private static String uriOf(WebSocketServer server) {
        return "ws://127.0.0.1:" + server.port() + "/";
    }

    /**
     * 轮询等待条件成立，超时即失败并给出消息。
     *
     * @param condition 条件
     * @param timeoutMillis 超时（毫秒）
     * @param message 失败消息
     * @throws InterruptedException 等待被中断
     */
    private static void awaitCondition(BooleanSupplier condition, long timeoutMillis, String message)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(20L);
        }
        assertTrue(message, condition.getAsBoolean());
    }

    /**
     * 安静休眠指定的毫秒数。
     *
     * @param millis 休眠毫秒数
     * @throws InterruptedException 等待被中断
     */
    private static void sleepQuietly(long millis) throws InterruptedException {
        Thread.sleep(millis);
    }

    /**
     * 客户端回调记录器：等待建连 / 关闭事件，并记录次数、关闭码、关闭原因、收到的消息与最近错误。
     */
    private static final class RecordingClient implements ClientListener {

        final CountDownLatch openLatch = new CountDownLatch(1);

        final CountDownLatch closeLatch = new CountDownLatch(1);

        final AtomicInteger openCount = new AtomicInteger();

        final AtomicInteger closeCount = new AtomicInteger();

        final BlockingQueue<String> texts = new LinkedBlockingQueue<String>();

        final BlockingQueue<byte[]> binaries = new LinkedBlockingQueue<byte[]>();

        final AtomicReference<Throwable> lastError = new AtomicReference<Throwable>();

        volatile int lastCloseCode = Integer.MIN_VALUE;

        volatile String lastCloseReason;

        /** 记录建连成功次数。 */
        @Override
        public void onOpen() {
            openCount.incrementAndGet();
            openLatch.countDown();
        }

        /** 收集文本消息。 */
        @Override
        public void onText(String text) {
            texts.add(text);
        }

        /** 收集二进制消息。 */
        @Override
        public void onBinary(byte[] bytes) {
            binaries.add(bytes);
        }

        /** 记录关闭码与关闭原因。 */
        @Override
        public void onClose(int code, String reason) {
            lastCloseCode = code;
            lastCloseReason = reason;
            closeCount.incrementAndGet();
            closeLatch.countDown();
        }

        /** 记录最近一次运行态故障。 */
        @Override
        public void onError(Throwable error) {
            lastError.set(error);
        }
    }

    /**
     * 服务端回调记录器：等待会话登记并收集收到的消息。
     */
    private static final class RecordingServer implements ServerListener {

        final CountDownLatch sessionLatch = new CountDownLatch(1);

        final BlockingQueue<String> texts = new LinkedBlockingQueue<String>();

        /** 记录会话登记。 */
        @Override
        public void onOpen(WebSocketSession session) {
            sessionLatch.countDown();
        }

        /** 收集文本消息。 */
        @Override
        public void onText(WebSocketSession session, String text) {
            texts.add(text);
        }
    }

    /**
     * 回声服务端回调：把收到的文本与二进制消息按原类型回发。
     */
    private static final class EchoServerListener implements ServerListener {

        /** 把文本原样回发。 */
        @Override
        public void onText(WebSocketSession session, String text) {
            session.send(text);
        }

        /** 把二进制原样回发。 */
        @Override
        public void onBinary(WebSocketSession session, byte[] bytes) {
            session.send(bytes);
        }
    }

    /**
     * 在 {@code onOpen} 内抛异常的客户端监听器：验证回调保护把异常转投 {@code onError}。
     */
    private static final class ThrowingOnOpenListener implements ClientListener {

        final CountDownLatch errorLatch = new CountDownLatch(1);

        final CountDownLatch textLatch = new CountDownLatch(1);

        final AtomicReference<Throwable> lastError = new AtomicReference<Throwable>();

        final AtomicReference<String> lastText = new AtomicReference<String>();

        /** 故意抛出异常，验证回调保护。 */
        @Override
        public void onOpen() {
            throw new IllegalStateException("listener-onOpen-boom");
        }

        /** 记录收到的文本。 */
        @Override
        public void onText(String text) {
            lastText.set(text);
            textLatch.countDown();
        }

        /** 记录被转投的异常。 */
        @Override
        public void onError(Throwable error) {
            lastError.set(error);
            errorLatch.countDown();
        }
    }

    /**
     * TCP 黑洞端点：接受连接但永不回 WebSocket 握手响应，用于把客户端稳定钉在建连中状态。
     */
    private static final class BlackholeServer implements Closeable {

        private final ServerSocket serverSocket;

        private final List<Socket> accepted = Collections.synchronizedList(new ArrayList<Socket>());

        private volatile boolean running = true;

        /**
         * 绑定回环随机端口并在后台循环接受连接。
         *
         * @throws IOException 绑定失败
         */
        BlackholeServer() throws IOException {
            serverSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            Thread acceptor = new Thread(new Runnable() {

                /** 循环接受连接并保持静默。 */
                @Override
                public void run() {
                    acceptLoop();
                }
            }, "blackhole-acceptor");
            acceptor.setDaemon(true);
            acceptor.start();
        }

        /**
         * 返回本对端的地址。
         *
         * @return 目标地址
         */
        String uri() {
            return "ws://127.0.0.1:" + serverSocket.getLocalPort() + "/";
        }

        /** 只接受连接、不回任何字节。 */
        private void acceptLoop() {
            while (running) {
                try {
                    accepted.add(serverSocket.accept());
                } catch (IOException e) {
                    return;
                }
            }
        }

        /** 关闭监听套接字与已接受的连接。 */
        @Override
        public void close() {
            running = false;
            closeQuietly(serverSocket);
            synchronized (accepted) {
                for (Socket socket : accepted) {
                    closeQuietly(socket);
                }
            }
        }
    }

    /**
     * 非 101 响应端点：接受连接后立即回 {@code 200 OK}，用于构造握手失败场景。
     */
    private static final class PlainRejectServer implements Closeable {

        private final ServerSocket serverSocket;

        private final List<Socket> accepted = Collections.synchronizedList(new ArrayList<Socket>());

        private volatile boolean running = true;

        /**
         * 绑定回环随机端口并在后台循环接受连接。
         *
         * @throws IOException 绑定失败
         */
        PlainRejectServer() throws IOException {
            serverSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            Thread acceptor = new Thread(new Runnable() {

                /** 循环接受连接并回非 101 响应。 */
                @Override
                public void run() {
                    acceptLoop();
                }
            }, "plain-reject-server");
            acceptor.setDaemon(true);
            acceptor.start();
        }

        /**
         * 返回本对端的地址。
         *
         * @return 目标地址
         */
        String uri() {
            return "ws://127.0.0.1:" + serverSocket.getLocalPort() + "/";
        }

        /** 对每条连接回一段非 101 的 HTTP 响应。 */
        private void acceptLoop() {
            while (running) {
                try {
                    Socket socket = serverSocket.accept();
                    accepted.add(socket);
                    socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    socket.getOutputStream().flush();
                } catch (IOException e) {
                    return;
                }
            }
        }

        /** 关闭监听套接字与已接受的连接。 */
        @Override
        public void close() {
            running = false;
            closeQuietly(serverSocket);
            synchronized (accepted) {
                for (Socket socket : accepted) {
                    closeQuietly(socket);
                }
            }
        }
    }

    /**
     * 安全关闭套接字。
     *
     * @param socket 待关闭套接字
     */
    private static void closeQuietly(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // 关闭失败不影响用例结论
        }
    }

    /**
     * 安全关闭监听套接字。
     *
     * @param socket 待关闭监听套接字
     */
    private static void closeQuietly(ServerSocket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // 关闭失败不影响用例结论
        }
    }
}
