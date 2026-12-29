/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.Test;

/**
 * 服务端公共行为测试：配置语义、启停幂等、端口与会话快照、广播、关闭码 {@code 1001} 与会话注销顺序、
 * 握手失败的服务器级错误上报，以及「不存在空闲会话回收」。
 *
 * <p>客户端为进程内真实连接（随机端口回环）；用例只使用公共 API 与 JDK 类型，不依赖外部网络。</p>
 */
public class WebSocketServerTest {

    /**
     * 事件等待上限（毫秒）。
     */
    private static final long TIMEOUT_MILLIS = 5000L;

    /**
     * {@code start()} / {@code stop()} 幂等：未启动时停止无操作，已启动时重复启动无操作，停止后端口归零。
     */
    @Test
    public void shouldStartAndStopIdempotently() {
        RecordingServer listener = new RecordingServer();
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), listener);
        try {
            assertFalse(server.isStarted());
            assertEquals("未启动时端口为 0", 0, server.port());

            server.stop();
            assertFalse("未启动时 stop 应为无操作", server.isStarted());

            server.start();
            assertTrue(server.isStarted());
            int port = server.port();
            assertTrue("启动后应有实际端口：" + port, port > 0);

            server.start();
            assertEquals("已启动时重复 start 不应更换端口", port, server.port());

            server.stop();
            assertFalse(server.isStarted());
            assertEquals("停止后端口归零", 0, server.port());

            server.stop();
            assertFalse(server.isStarted());
        } finally {
            server.stop();
        }
    }

    /**
     * {@code stop()} 后可以再次 {@code start()}，重新绑定并接受连接。
     */
    @Test
    public void shouldRestartAfterStop() {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        try {
            server.start();
            int firstPort = server.port();
            assertTrue(firstPort > 0);

            server.stop();

            server.start();
            assertTrue("应可重新启动", server.isStarted());
            assertTrue(server.port() > 0);
        } finally {
            server.stop();
        }
    }

    /**
     * {@link ServerConfig} 的默认值：心跳 30 秒；心跳 setter 支持链式调用。
     */
    @Test
    public void shouldUseDefaultServerConfigValues() {
        ServerConfig config = ServerConfig.of(0);

        assertEquals(0, config.port());
        assertEquals("心跳间隔默认为 30 秒", 30, config.heartbeatSeconds());
        assertEquals(0, config.setHeartbeatSeconds(0).heartbeatSeconds());
    }

    /**
     * {@link ServerConfig} 的取值校验：端口范围 {@code [0, 65535]}、心跳范围 {@code [0, 2147483]}。
     */
    @Test
    public void shouldValidateServerConfigValues() {
        assertEquals(65535, ServerConfig.of(65535).port());
        assertThrows(IllegalArgumentException.class, () -> ServerConfig.of(-1));
        assertThrows(IllegalArgumentException.class, () -> ServerConfig.of(65536));

        ServerConfig config = ServerConfig.of(0);
        assertThrows(IllegalArgumentException.class, () -> config.setHeartbeatSeconds(-1));
        assertThrows(IllegalArgumentException.class, () -> config.setHeartbeatSeconds(2147484));
        assertEquals(15, config.setHeartbeatSeconds(15).heartbeatSeconds());
    }

    /**
     * {@code sessions()} 返回不可变快照：无会话时为空且不可修改。
     */
    @Test
    public void shouldExposeUnmodifiableSessionsSnapshot() {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        try {
            server.start();

            Collection<WebSocketSession> snapshot = server.sessions();
            assertNotNull(snapshot);
            assertTrue(snapshot.isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> snapshot.add(null));
        } finally {
            server.stop();
        }
    }

    /**
     * 会话登记后可读标识 / 状态 / 远端地址；客户端断开后会话注销，已取快照不受后续变化影响。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldRegisterSessionAndClearOnClientClose() throws InterruptedException {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        WebSocketClient client = null;
        try {
            server.start();
            RecordingClient listener = new RecordingClient();
            client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitSessionCount(server, 1);

            Collection<WebSocketSession> snapshot = server.sessions();
            assertEquals(1, snapshot.size());
            WebSocketSession session = snapshot.iterator().next();
            assertNotNull("会话标识不得为 null", session.id());
            assertTrue(session.isOpen());
            assertNotNull("远端地址不得为 null", session.remoteAddress());
            assertTrue("远端地址应为回环地址：" + session.remoteAddress(),
                    session.remoteAddress().startsWith("127.0.0.1:"));

            client.close();
            awaitSessionCount(server, 0);

            assertEquals("快照是当时状态的副本，不受后续注销影响", 1, snapshot.size());
            assertFalse("会话关闭后不可收发", session.isOpen());
            assertThrows("已关闭会话发送应抛 IllegalStateException", IllegalStateException.class,
                    () -> session.send("late"));
        } finally {
            if (client != null) {
                client.close();
            }
            server.stop();
        }
    }

    /**
     * 广播送达全部已打开会话；会话关闭后被跳过（广播不抛异常），无会话时广播为无操作。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldBroadcastToOpenSessionsAndSkipClosed() throws InterruptedException {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        WebSocketClient first = null;
        WebSocketClient second = null;
        try {
            server.start();
            RecordingClient firstListener = new RecordingClient();
            RecordingClient secondListener = new RecordingClient();
            first = WebSocketUtil.createClient(clientConfig(uriOf(server)), firstListener);
            second = WebSocketUtil.createClient(clientConfig(uriOf(server)), secondListener);
            first.connect();
            second.connect();
            assertTrue(firstListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertTrue(secondListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitSessionCount(server, 2);

            server.broadcast("text-notice");
            server.broadcast(new byte[] {1, 2, 3});
            assertEquals("text-notice", firstListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("text-notice", secondListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            byte[] firstBinary = firstListener.binaries.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            byte[] secondBinary = secondListener.binaries.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            assertNotNull(firstBinary);
            assertNotNull(secondBinary);
            assertEquals(3, firstBinary.length);
            assertEquals(3, secondBinary.length);

            first.close();
            awaitSessionCount(server, 1);

            server.broadcast("after-close");
            assertEquals("剩余会话仍应收到广播",
                    "after-close", secondListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertNull("已关闭会话不应再收到广播",
                    firstListener.texts.poll(200L, TimeUnit.MILLISECONDS));

            second.close();
            awaitSessionCount(server, 0);
            server.broadcast("nobody");
            server.broadcast(new byte[] {9});
        } finally {
            if (first != null) {
                first.close();
            }
            if (second != null) {
                second.close();
            }
            server.stop();
        }
    }

    /**
     * {@code broadcast*} 的参数为 {@code null} 抛 {@link IllegalArgumentException}。
     */
    @Test
    public void shouldRejectNullBroadcastArguments() {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        try {
            assertThrows(IllegalArgumentException.class, () -> server.broadcast((String) null));
            assertThrows(IllegalArgumentException.class, () -> server.broadcast((byte[]) null));
        } finally {
            server.stop();
        }
    }

    /**
     * 服务端 {@code stop()}：在册会话收到关闭码 {@code 1001}（GOING_AWAY），会话清空、端口释放。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldCloseSessionsWithGoingAwayOnStop() throws InterruptedException {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        WebSocketClient client = null;
        try {
            server.start();
            RecordingClient listener = new RecordingClient();
            client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitSessionCount(server, 1);

            server.stop();

            assertTrue("停止应关闭在册会话", listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("服务端停止应下 GOING_AWAY 关闭码", 1001, listener.lastCloseCode);
            assertEquals("server going away", listener.lastCloseReason);
            assertFalse(server.isStarted());
            assertEquals(0, server.port());
            assertTrue("停止后会话表应清空", server.sessions().isEmpty());
        } finally {
            if (client != null) {
                client.close();
            }
            server.stop();
        }
    }

    /**
     * {@code onClose} 先于会话注销触发：回调内会话已不可收发，但标识 / 地址仍可读，且仍属登记表成员。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldNotifyOnCloseBeforeUnregisteringSession() throws InterruptedException {
        RecordingServer listener = new RecordingServer();
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), listener);
        listener.server = server;
        WebSocketClient client = null;
        try {
            server.start();
            RecordingClient clientListener = new RecordingClient();
            client = WebSocketUtil.createClient(clientConfig(uriOf(server)), clientListener);
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitSessionCount(server, 1);
            String sessionId = server.sessions().iterator().next().id();

            client.close();

            assertTrue("会话关闭应触发 onClose", listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals(sessionId, listener.closedSessionId);
            assertFalse("onClose 时会话已不可收发", listener.sessionOpenInClose);
            assertTrue("onClose 应先于会话注销触发", listener.sessionPresentInCloseSnapshot);
            assertNotNull("关闭原因不得为 null", listener.lastCloseReason);
            assertEquals("", listener.lastCloseReason);
            assertEquals(1000, listener.lastCloseCode);

            awaitSessionCount(server, 0);
        } finally {
            if (client != null) {
                client.close();
            }
            server.stop();
        }
    }

    /**
     * 握手请求非法：回 {@code 400} 拒绝连接，并以 {@code session = null} 上报服务器级 {@link WebSocketException}。
     *
     * @throws Exception 建连或等待失败
     */
    @Test
    public void shouldReportServerLevelErrorWhenHandshakeRejected() throws Exception {
        RecordingServer listener = new RecordingServer();
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), listener);
        Socket socket = new Socket();
        try {
            server.start();
            socket.connect(new InetSocketAddress("127.0.0.1", server.port()), (int) TIMEOUT_MILLIS);
            socket.setSoTimeout((int) TIMEOUT_MILLIS);

            OutputStream out = socket.getOutputStream();
            out.write("BAD /chat HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();

            String response = readUntil(socket.getInputStream(), "HTTP/1.1 400 Bad Request");
            assertTrue("握手非法应以 400 回绝，实际为：" + response, response.startsWith("HTTP/1.1 400 Bad Request"));

            assertTrue("握手失败应触发 onError", listener.errorLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertNull("服务器级故障的 session 参数应为 null", listener.errorSession);
            assertNotNull(listener.lastError.get());
            assertTrue("运行态故障应包装为 WebSocketException",
                    listener.lastError.get() instanceof WebSocketException);
            assertTrue("握手失败的连接不得登记会话", server.sessions().isEmpty());
        } finally {
            closeQuietly(socket);
            server.stop();
        }
    }

    /**
     * 会话标识进程内唯一、连接存续期稳定，{@code onOpen} 与 {@code onClose} 看到的是同一标识。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldGiveDistinctStableSessionIds() throws InterruptedException {
        RecordingServer listener = new RecordingServer();
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), listener);
        WebSocketClient first = null;
        WebSocketClient second = null;
        try {
            server.start();
            RecordingClient firstListener = new RecordingClient();
            RecordingClient secondListener = new RecordingClient();
            first = WebSocketUtil.createClient(clientConfig(uriOf(server)), firstListener);
            second = WebSocketUtil.createClient(clientConfig(uriOf(server)), secondListener);
            first.connect();
            second.connect();
            assertTrue(firstListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertTrue(secondListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitSessionCount(server, 2);
            awaitCondition(() -> listener.openSessionIds.size() == 2, TIMEOUT_MILLIS,
                    "两个会话都应触发 onOpen");

            Set<String> currentIds = new HashSet<String>();
            for (WebSocketSession session : server.sessions()) {
                assertNotNull(session.id());
                assertEquals("会话标识在存续期应稳定", session.id(), session.id());
                currentIds.add(session.id());
            }
            assertEquals("两个会话应有不同标识", 2, currentIds.size());

            first.close();
            second.close();
            awaitSessionCount(server, 0);
            awaitCondition(() -> listener.closeCount.get() == 2, TIMEOUT_MILLIS,
                    "两个会话都应触发 onClose");

            Set<String> opened = new HashSet<String>(snapshotOf(listener.openSessionIds));
            Set<String> closed = new HashSet<String>(snapshotOf(listener.closeSessionIds));
            assertEquals("会话标识应与登记时一致", opened, closed);
            assertEquals(2, opened.size());
        } finally {
            if (first != null) {
                first.close();
            }
            if (second != null) {
                second.close();
            }
            server.stop();
        }
    }

    /**
     * 不存在空闲会话回收：心跳关闭、两端静默时，会话在显著长于观察窗口的时间内仍保持登记与可收发。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldNotReclaimIdleSession() throws InterruptedException {
        WebSocketServer server = WebSocketUtil.createServer(serverConfig(), new RecordingServer());
        WebSocketClient client = null;
        try {
            server.start();
            RecordingClient listener = new RecordingClient();
            client = WebSocketUtil.createClient(clientConfig(uriOf(server)), listener);
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitSessionCount(server, 1);

            assertStays(() -> server.sessions().size() == 1, 2000L, "静默会话不应被服务端回收");
            assertTrue("客户端连接应保持打开", client.isOpen());
            assertTrue("会话应保持可收发", server.sessions().iterator().next().isOpen());
        } finally {
            if (client != null) {
                client.close();
            }
            server.stop();
        }
    }

    /**
     * 构造关闭心跳、随机端口的服务端配置。
     *
     * @return 服务端配置
     */
    private static ServerConfig serverConfig() {
        return ServerConfig.of(0).setHeartbeatSeconds(0);
    }

    /**
     * 构造关闭心跳的客户端配置。
     *
     * @param uri 目标地址
     * @return 客户端配置
     */
    private static ClientConfig clientConfig(String uri) {
        return ClientConfig.of(uri).setHeartbeatSeconds(0);
    }

    /**
     * 由服务端实际端口构造回环地址。
     *
     * @param server 服务端
     * @return 目标地址
     */
    private static String uriOf(WebSocketServer server) {
        return "ws://127.0.0.1:" + server.port() + "/";
    }

    /**
     * 轮询等待服务端登记的会话数达到期望值。
     *
     * @param server 服务端
     * @param expected 期望会话数
     * @throws InterruptedException 等待被中断
     */
    private static void awaitSessionCount(WebSocketServer server, int expected) throws InterruptedException {
        awaitCondition(() -> server.sessions().size() == expected, TIMEOUT_MILLIS,
                "会话数未在超时内达到期望值：" + expected);
    }

    /**
     * 轮询等待条件成立，超时即失败。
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
     * 在给定时长内持续保持条件成立；一旦中途不成立即失败。
     *
     * @param condition 条件
     * @param durationMillis 观察时长（毫秒）
     * @param message 失败消息
     * @throws InterruptedException 等待被中断
     */
    private static void assertStays(BooleanSupplier condition, long durationMillis, String message)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + durationMillis;
        while (System.currentTimeMillis() < deadline) {
            assertTrue(message, condition.getAsBoolean());
            Thread.sleep(50L);
        }
    }

    /**
     * 从输入流读取字节直到出现指定标记或读满上限，供断言握手失败响应。
     *
     * @param in 输入流
     * @param marker 结束标记
     * @return 已读到的文本
     * @throws IOException 读取失败
     */
    private static String readUntil(InputStream in, String marker) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            int current = in.read();
            if (current == -1) {
                break;
            }
            buffer.write(current);
            String text = new String(buffer.toByteArray(), StandardCharsets.US_ASCII);
            if (text.contains(marker)) {
                return text;
            }
        }
        return new String(buffer.toByteArray(), StandardCharsets.US_ASCII);
    }

    /**
     * 判断会话快照中是否含指定标识的会话。
     *
     * @param snapshot 会话快照
     * @param id 会话标识
     * @return 含该会话时 {@code true}
     */
    private static boolean containsSession(Collection<WebSocketSession> snapshot, String id) {
        for (WebSocketSession session : snapshot) {
            if (session.id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 安全关闭套接字。
     *
     * @param socket 待关闭套接字
     */
    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // 关闭失败不影响用例结论
        }
    }

    /**
     * 复制并发列表的内容，避免直接遍历同步集合带来的竞态。
     *
     * @param source 同步列表
     * @return 内容副本
     */
    private static List<String> snapshotOf(List<String> source) {
        synchronized (source) {
            return new ArrayList<String>(source);
        }
    }

    /**
     * 服务端回调记录器：记录会话登记 / 注销顺序与标识、关闭参数与错误。
     */
    private static final class RecordingServer implements ServerListener {

        final CountDownLatch closeLatch = new CountDownLatch(1);

        final CountDownLatch errorLatch = new CountDownLatch(1);

        final AtomicInteger closeCount = new AtomicInteger();

        final List<String> openSessionIds = Collections.synchronizedList(new ArrayList<String>());

        final List<String> closeSessionIds = Collections.synchronizedList(new ArrayList<String>());

        final AtomicReference<Throwable> lastError = new AtomicReference<Throwable>();

        volatile WebSocketServer server;

        volatile int lastCloseCode = Integer.MIN_VALUE;

        volatile String lastCloseReason;

        volatile String closedSessionId;

        volatile boolean sessionOpenInClose = true;

        volatile boolean sessionPresentInCloseSnapshot;

        volatile WebSocketSession errorSession;

        /** 记录会话登记及其标识。 */
        @Override
        public void onOpen(WebSocketSession session) {
            openSessionIds.add(session.id());
        }

        /** 在回调内观测会话的可收发状态与登记表成员关系，随后记录关闭参数。 */
        @Override
        public void onClose(WebSocketSession session, int code, String reason) {
            lastCloseCode = code;
            lastCloseReason = reason;
            closedSessionId = session.id();
            sessionOpenInClose = session.isOpen();
            WebSocketServer current = server;
            if (current != null) {
                sessionPresentInCloseSnapshot = containsSession(current.sessions(), session.id());
            }
            closeSessionIds.add(session.id());
            closeCount.incrementAndGet();
            closeLatch.countDown();
        }

        /** 记录错误与相关会话（服务器级故障为 {@code null}）。 */
        @Override
        public void onError(WebSocketSession session, Throwable error) {
            errorSession = session;
            lastError.set(error);
            errorLatch.countDown();
        }
    }

    /**
     * 客户端回调记录器：等待建连 / 关闭事件并收集收到的消息。
     */
    private static final class RecordingClient implements ClientListener {

        final CountDownLatch openLatch = new CountDownLatch(1);

        final CountDownLatch closeLatch = new CountDownLatch(1);

        final BlockingQueue<String> texts = new LinkedBlockingQueue<String>();

        final BlockingQueue<byte[]> binaries = new LinkedBlockingQueue<byte[]>();

        volatile int lastCloseCode = Integer.MIN_VALUE;

        volatile String lastCloseReason;

        /** 记录建连成功。 */
        @Override
        public void onOpen() {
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
            closeLatch.countDown();
        }
    }
}
