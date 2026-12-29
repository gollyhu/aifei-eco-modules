/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.Test;

/**
 * 本地回环端到端：只绑定 / 连接 {@code 127.0.0.1}，不联网、不连数据库。
 *
 * <p>覆盖建连、文本与二进制双向收发、服务端广播、用户主动关闭、服务端停止下 {@code 1001}、
 * 断线后自动重连成功，以及心跳 ping / pong 保活。</p>
 */
public class LoopbackTest {

    /**
     * 事件等待上限（毫秒）。
     */
    private static final long TIMEOUT_MILLIS = 5000L;

    /**
     * 建连后客户端处于可收发状态，服务端登记到会话并可读远端地址。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldConnectOverLoopback() throws InterruptedException {
        ServerListener serverListener = new ServerListener() { };
        WebSocketServer server = startServer(serverConfig(), serverListener);
        RecordingClient clientListener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(server.port())), clientListener);
        try {
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertTrue(client.isOpen());

            awaitCondition(() -> server.sessions().size() == 1, TIMEOUT_MILLIS, "服务端应登记一个会话");
            WebSocketSession session = server.sessions().iterator().next();
            assertTrue(session.isOpen());
            assertNotNull("远端地址不得为 null", session.remoteAddress());
            assertTrue("远端地址应为回环地址：" + session.remoteAddress(),
                    session.remoteAddress().startsWith("127.0.0.1:"));
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 文本消息双向收发：客户端发送、服务端回声、客户端收到同一内容。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldExchangeTextMessages() throws InterruptedException {
        EchoServerListener serverListener = new EchoServerListener();
        WebSocketServer server = startServer(serverConfig(), serverListener);
        RecordingClient clientListener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(server.port())), clientListener);
        try {
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.send("echo-text");

            assertEquals("echo-text", clientListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("echo-text", serverListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 二进制消息双向收发：载荷逐字节一致。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldExchangeBinaryMessages() throws InterruptedException {
        EchoServerListener serverListener = new EchoServerListener();
        WebSocketServer server = startServer(serverConfig(), serverListener);
        RecordingClient clientListener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(server.port())), clientListener);
        try {
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            byte[] payload = new byte[] {0, 1, 2, -1, 127, -128};
            client.send(payload);

            byte[] echoed = clientListener.binaries.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            assertNotNull("客户端应收到二进制回声", echoed);
            assertArrayEquals(payload, echoed);

            byte[] received = serverListener.binaries.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            assertNotNull("服务端应收到原始二进制", received);
            assertArrayEquals(payload, received);
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 服务端广播送达全部已登记会话。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldBroadcastToAllSessions() throws InterruptedException {
        WebSocketServer server = startServer(serverConfig(), new ServerListener() { });
        RecordingClient firstListener = new RecordingClient();
        RecordingClient secondListener = new RecordingClient();
        WebSocketClient first = newClient(clientConfig(uri(server.port())), firstListener);
        WebSocketClient second = newClient(clientConfig(uri(server.port())), secondListener);
        try {
            first.connect();
            second.connect();
            assertTrue(firstListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertTrue(secondListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitCondition(() -> server.sessions().size() == 2, TIMEOUT_MILLIS, "应登记两个会话");

            server.broadcast("fan-out");

            assertEquals("fan-out", firstListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("fan-out", secondListener.texts.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
        } finally {
            first.close();
            second.close();
            server.stop();
        }
    }

    /**
     * 用户主动关闭：客户端 {@code onClose} 恰好一次、关闭码 {@code 1000}、原因非 {@code null}。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldFireCloseOnceOnUserClose() throws InterruptedException {
        WebSocketServer server = startServer(serverConfig(), new ServerListener() { });
        RecordingClient clientListener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(server.port())), clientListener);
        try {
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

            client.close();
            assertTrue(clientListener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertFalse(client.isOpen());
            assertEquals(1000, clientListener.lastCloseCode);
            assertNotNull(clientListener.lastCloseReason);

            Thread.sleep(400L);
            assertEquals("onClose 必须恰好一次", 1, clientListener.closeCount.get());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 服务端 {@code stop()} 以 {@code 1001}（GOING_AWAY）关闭在册会话，客户端 {@code onClose} 应收到该关闭码。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldReportGoingAwayWhenServerStops() throws InterruptedException {
        WebSocketServer server = startServer(serverConfig(), new ServerListener() { });
        RecordingClient clientListener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(server.port())), clientListener);
        try {
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitCondition(() -> server.sessions().size() == 1, TIMEOUT_MILLIS, "应登记一个会话");

            server.stop();
            assertTrue(clientListener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals("服务端停止应下 GOING_AWAY 关闭码", 1001, clientListener.lastCloseCode);
            assertFalse(client.isOpen());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 断线后自动重连成功：对端在同端口重启后，客户端重新建连并再次触发 {@code onOpen}。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldReconnectAfterServerRestart() throws InterruptedException {
        WebSocketServer first = startServer(serverConfig(), new ServerListener() { });
        int port = first.port();
        RecordingClient listener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(port)), listener);
        WebSocketServer second = null;
        try {
            client.connect();
            assertTrue(listener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitCondition(() -> first.sessions().size() == 1, TIMEOUT_MILLIS, "应登记一个会话");

            first.stop();
            assertTrue("对端停止应触发 onClose", listener.closeLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertEquals(1001, listener.lastCloseCode);
            assertFalse(client.isOpen());

            second = startServer(serverConfig(port), new ServerListener() { });
            awaitCondition(() -> listener.openCount.get() >= 2, TIMEOUT_MILLIS,
                    "自动重连应在超时内成功建连");
            assertTrue(client.isOpen());
            assertEquals("用户未关闭时 onClose 只应发生一次", 1, listener.closeCount.get());
        } finally {
            client.close();
            first.stop();
            if (second != null) {
                second.stop();
            }
        }
    }

    /**
     * 心跳保活：服务端按心跳周期发 ping、客户端自动回 pong，使会话在超过 {@code 1.5 ×} 心跳周期后仍然存活。
     *
     * @throws InterruptedException 等待被中断
     */
    @Test
    public void shouldKeepConnectionAliveWithHeartbeatPong() throws InterruptedException {
        WebSocketServer server = startServer(serverConfig(0).setHeartbeatSeconds(1), new ServerListener() { });
        RecordingClient clientListener = new RecordingClient();
        WebSocketClient client = newClient(clientConfig(uri(server.port())), clientListener);
        try {
            client.connect();
            assertTrue(clientListener.openLatch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            awaitCondition(() -> server.sessions().size() == 1, TIMEOUT_MILLIS, "应登记一个会话");

            assertStays(() -> server.sessions().size() == 1, 2500L, "自动回 pong 的会话不应被判连接丢失");
            assertTrue("客户端连接应保持可收发", client.isOpen());
            assertTrue("服务端会话应保持可收发", server.sessions().iterator().next().isOpen());
        } finally {
            client.close();
            server.stop();
        }
    }

    /**
     * 构造现场监听用的服务端配置（随机端口、心跳关闭）。
     *
     * @return 服务端配置
     */
    private static ServerConfig serverConfig() {
        return serverConfig(0);
    }

    /**
     * 构造指定端口的服务端配置（心跳关闭）。
     *
     * @param port 监听端口；{@code 0} 表示随机
     * @return 服务端配置
     */
    private static ServerConfig serverConfig(int port) {
        return ServerConfig.of(port).setHeartbeatSeconds(0);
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
     * 启动服务端并返回已启动实例。
     *
     * @param config 服务端配置
     * @param listener 服务端回调
     * @return 已启动的服务端
     */
    private static WebSocketServer startServer(ServerConfig config, ServerListener listener) {
        WebSocketServer server = WebSocketUtil.createServer(config, listener);
        server.start();
        return server;
    }

    /**
     * 构造客户端实例。
     *
     * @param config 客户端配置
     * @param listener 客户端回调
     * @return 客户端实例
     */
    private static WebSocketClient newClient(ClientConfig config, ClientListener listener) {
        return WebSocketUtil.createClient(config, listener);
    }

    /**
     * 由端口构造回环地址。
     *
     * @param port 端口
     * @return 目标地址
     */
    private static String uri(int port) {
        return "ws://127.0.0.1:" + port + "/";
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
     * 客户端回调记录器：等待建连 / 关闭事件，并收集收到的消息与次数。
     */
    private static final class RecordingClient implements ClientListener {

        final CountDownLatch openLatch = new CountDownLatch(1);

        final CountDownLatch closeLatch = new CountDownLatch(1);

        final BlockingQueue<String> texts = new LinkedBlockingQueue<String>();

        final BlockingQueue<byte[]> binaries = new LinkedBlockingQueue<byte[]>();

        final AtomicInteger openCount = new AtomicInteger();

        final AtomicInteger closeCount = new AtomicInteger();

        volatile int lastCloseCode = Integer.MIN_VALUE;

        volatile String lastCloseReason;

        /** 记录建连次数。 */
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

        /** 记录关闭次数与关闭参数。 */
        @Override
        public void onClose(int code, String reason) {
            lastCloseCode = code;
            lastCloseReason = reason;
            closeCount.incrementAndGet();
            closeLatch.countDown();
        }
    }

    /**
     * 回声服务端回调：把收到的消息按原类型回发，验证双向收发。
     */
    private static final class EchoServerListener implements ServerListener {

        final BlockingQueue<String> texts = new LinkedBlockingQueue<String>();

        final BlockingQueue<byte[]> binaries = new LinkedBlockingQueue<byte[]>();

        /** 记录并把文本原样回发。 */
        @Override
        public void onText(WebSocketSession session, String text) {
            texts.add(text);
            session.send(text);
        }

        /** 记录并把二进制原样回发。 */
        @Override
        public void onBinary(WebSocketSession session, byte[] bytes) {
            binaries.add(bytes);
            session.send(bytes);
        }
    }
}
