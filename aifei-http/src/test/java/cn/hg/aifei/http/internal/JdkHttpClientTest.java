/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import cn.aifei.log.LogFactory;
import cn.hg.aifei.http.HttpException;
import cn.hg.aifei.http.HttpInterceptor;
import cn.hg.aifei.http.HttpRequest;
import cn.hg.aifei.http.HttpResponse;
import cn.hg.aifei.http.support.LoopbackServer;
import cn.hg.aifei.http.support.NoOpLogFactory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 执行编排与非 2xx 语义：全部经本机回环端点与端点计数验证，不联网。
 */
public class JdkHttpClientTest {

    /**
     * 本机未监听端口：连接立即被拒，用于「尝试次数用尽后原样抛出」类断言。
     */
    private static final String CLOSED_LOOPBACK_URL = "http://127.0.0.1:1/x";

    /**
     * 读超时用例的逐请求读超时（毫秒）。
     */
    private static final int SHORT_READ_TIMEOUT_MILLIS = 120;

    /**
     * 读超时用例的端点延迟（毫秒），须明显大于读超时。
     */
    private static final long LONG_DELAY_MILLIS = 400L;

    private static LoopbackServer server;

    private static LogFactory previousLogFactory;

    /**
     * 启动回环端点，并换入空日志实现（重试路径会记录一条 warn）。
     *
     * @throws IOException 绑定端口失败
     */
    @BeforeClass
    public static void startServer() throws IOException {
        previousLogFactory = NoOpLogFactory.install();
        server = new LoopbackServer();
    }

    /**
     * 关闭回环端点并还原日志工厂。
     */
    @AfterClass
    public static void stopServer() {
        server.close();
        NoOpLogFactory.restore(previousLogFactory);
    }

    /**
     * 每个用例前清空端点计数。
     */
    @Before
    public void resetServer() {
        server.reset();
    }

    /**
     * 进入正序、收尾逆序，各恰好一次。
     */
    @Test
    public void shouldEnterInOrderAndExitInReverse() {
        List<String> events = new ArrayList<>();
        JdkHttpClient client = client(new Recorder("A", events), new Recorder("B", events), new Recorder("C", events));

        HttpResponse response = client.exec(HttpRequest.get(server.url("/echo/query")));

        assertEquals(200, response.statusCode());
        assertEquals(Arrays.asList("A:before", "B:before", "C:before", "C:after", "B:after", "A:after"), events);
        assertEquals(1, server.requestCount());
    }

    /**
     * B 的 {@code before} 抛异常 → C 未进入、真实发送未发生、异常原样传播且不重试。
     */
    @Test
    public void shouldAbortWhenBeforeThrows() {
        List<String> events = new ArrayList<>();
        HttpException failure = new HttpException("鉴权失败");
        JdkHttpClient client = client(new Recorder("A", events), new Recorder("B", events, failure),
                new Recorder("C", events));

        HttpException thrown = assertThrows(HttpException.class,
                () -> client.exec(HttpRequest.get(server.url("/echo/query")).retry(2)));

        assertSame("异常必须原样抛出", failure, thrown);
        assertEquals(Arrays.asList("A:before", "B:before", "B:after", "A:after"), events);
        assertEquals("真实发送不得发生", 0, server.requestCount());
    }

    /**
     * 拦截器读到的默认资源名 = 方法大写 + 去 query 的 host:port 与 path；方法 / URL 读 {@code request()}。
     */
    @Test
    public void shouldDeriveDefaultResource() {
        Recorder recorder = new Recorder("A", new ArrayList<String>());
        JdkHttpClient client = client(recorder);

        client.exec(HttpRequest.get(server.url("/echo/query?x=1&y=2")));

        assertEquals(1, recorder.resources.size());
        assertEquals("GET 127.0.0.1:" + port() + "/echo/query", recorder.resources.get(0));
        assertEquals("GET", recorder.methods.get(0));
        assertEquals(server.url("/echo/query?x=1&y=2"), recorder.urls.get(0));
    }

    /**
     * 显式资源名完全替代推导，拦截器读到该值。
     */
    @Test
    public void shouldUseExplicitResource() {
        Recorder recorder = new Recorder("A", new ArrayList<String>());
        JdkHttpClient client = client(recorder);

        client.exec(HttpRequest.get(server.url("/echo/query")).resource("order.query"));

        assertEquals(Arrays.asList("order.query"), recorder.resources);
    }

    /**
     * GET + {@code retry(2)}，前两次 503、第三次 200 → 计数 3、尝试 3，资源名三次完全相同。
     */
    @Test
    public void shouldKeepResourceStableAcrossRetries() {
        Recorder recorder = new Recorder("A", new ArrayList<String>());
        JdkHttpClient client = client(recorder);

        HttpResponse response = client.exec(HttpRequest.get(server.url("/flaky?fail=2")).retry(2));

        assertEquals(200, response.statusCode());
        assertEquals(3, response.attempts());
        assertEquals(3, server.requestCount());
        assertEquals(3, recorder.resources.size());
        assertEquals("GET 127.0.0.1:" + port() + "/flaky", recorder.resources.get(0));
        assertEquals(recorder.resources.get(0), recorder.resources.get(1));
        assertEquals(recorder.resources.get(0), recorder.resources.get(2));
    }

    /**
     * 未开启重试时只尝试 1 次，5xx 也照常返回（非 2xx 不抛）。
     */
    @Test
    public void shouldAttemptOnceWithoutRetry() {
        JdkHttpClient client = client();

        HttpResponse response = client.exec(HttpRequest.get(server.url("/status?code=503")));

        assertEquals(503, response.statusCode());
        assertEquals(1, response.attempts());
        assertEquals(1, server.requestCount());
        assertEquals("status=503", response.bodyAsString());
    }

    /**
     * 4xx 属确定性失败，即便开启了重试也只尝试 1 次。
     */
    @Test
    public void shouldNotRetryClientError() {
        JdkHttpClient client = client();

        HttpResponse response = client.exec(HttpRequest.get(server.url("/status?code=404")).retry(2));

        assertEquals(404, response.statusCode());
        assertEquals(1, response.attempts());
        assertEquals(1, server.requestCount());
    }

    /**
     * 网络层失败可重试：读超时两次尝试后仍失败，最终抛出带尝试次数的 {@link HttpException}。
     */
    @Test
    public void shouldRetryOnIoFailure() {
        JdkHttpClient client = client();
        HttpRequest request = HttpRequest.get(server.url("/delay?ms=" + LONG_DELAY_MILLIS))
                .readTimeout(SHORT_READ_TIMEOUT_MILLIS)
                .retry(1);

        HttpException thrown = assertThrows(HttpException.class, () -> client.exec(request));

        assertEquals(2, server.requestCount());
        assertEquals(2, thrown.attempts());
        assertTrue("cause 应为底层 IO 异常", thrown.getCause() instanceof IOException);
    }

    /**
     * 网络层失败且次数用尽 → 原样抛最后一次的异常，尝试次数即已用次数。
     */
    @Test
    public void shouldRethrowLastFailureWhenAttemptsUsedUp() {
        JdkHttpClient client = client();

        HttpException thrown = assertThrows(HttpException.class,
                () -> client.exec(HttpRequest.get(CLOSED_LOOPBACK_URL).retry(2)));

        assertEquals("请求失败: GET " + CLOSED_LOOPBACK_URL, thrown.getMessage());
        assertEquals(3, thrown.attempts());
        assertTrue("cause 应为底层 IO 异常", thrown.getCause() instanceof IOException);
    }

    /**
     * 收尾阶段可读结果与耗时：成功时 {@code response} 非空、{@code error} 为空。
     */
    @Test
    public void shouldExposeOutcomeToAfter() {
        OutcomeRecorder recorder = new OutcomeRecorder();
        JdkHttpClient client = client(recorder);

        HttpResponse response = client.exec(HttpRequest.get(server.url("/status?code=201")));

        assertEquals(201, response.statusCode());
        assertEquals(1, recorder.afters.size());
        AfterState state = recorder.afters.get(0);
        assertEquals(201, state.response.statusCode());
        assertNull(state.error);
        assertTrue("单次尝试耗时应已给出", state.elapsedMillis >= 0L);
        assertEquals(1, state.attempt);
        assertNull("before 阶段没有结果", state.beforeResponse);
        assertEquals(0L, state.beforeElapsed);
    }

    /**
     * 收尾阶段可读失败原因：传输层失败时 {@code error} 非空、{@code response} 为空。
     */
    @Test
    public void shouldExposeErrorToAfter() {
        OutcomeRecorder recorder = new OutcomeRecorder();
        JdkHttpClient client = client(recorder);
        HttpRequest request = HttpRequest.get(server.url("/delay?ms=" + LONG_DELAY_MILLIS))
                .readTimeout(SHORT_READ_TIMEOUT_MILLIS);

        assertThrows(HttpException.class, () -> client.exec(request));

        assertTrue("收尾阶段应能读到传输层异常", recorder.afters.get(0).error instanceof HttpException);
        assertNull(recorder.afters.get(0).response);
    }

    /**
     * 请求为 {@code null} 属调用方写错，抛 {@link IllegalArgumentException}。
     */
    @Test
    public void shouldRejectNullRequest() {
        assertThrows(IllegalArgumentException.class, () -> client().exec(null));
    }

    /**
     * 回环端点端口。
     *
     * @return 端口号
     */
    private static int port() {
        String base = server.baseUrl();
        return Integer.parseInt(base.substring(base.lastIndexOf(':') + 1));
    }

    /**
     * 构造客户端。
     *
     * @param interceptors 拦截器
     * @return 客户端
     */
    private static JdkHttpClient client(HttpInterceptor... interceptors) {
        return new JdkHttpClient(config(), Arrays.asList(interceptors));
    }

    /**
     * 构造配置：默认值 + 重试间隔 0，避免用例变慢。
     *
     * @return 配置域
     */
    private static HttpConfig config() {
        Properties properties = new Properties();
        properties.setProperty(HttpConfig.KEY_RETRY_INTERVAL, "0");
        return HttpConfig.parse(properties);
    }

    /**
     * 记录进入与收尾事件，并收集每次尝试读到的资源名、方法与方法 URL。
     */
    private static final class Recorder implements HttpInterceptor {

        private final String name;

        private final List<String> events;

        private final HttpException toThrow;

        private final List<String> resources = new ArrayList<>();

        private final List<String> methods = new ArrayList<>();

        private final List<String> urls = new ArrayList<>();

        private Recorder(String name, List<String> events) {
            this(name, events, null);
        }

        private Recorder(String name, List<String> events, HttpException toThrow) {
            this.name = name;
            this.events = events;
            this.toThrow = toThrow;
        }

        @Override
        public void before(HttpAttempt attempt) {
            events.add(name + ":before");
            resources.add(attempt.resource());
            methods.add(attempt.request().method());
            urls.add(attempt.request().url());
            if (toThrow != null) {
                throw toThrow;
            }
        }

        @Override
        public void after(HttpAttempt attempt) {
            events.add(name + ":after");
        }
    }

    /**
     * 记录收尾阶段可见的结果快照。
     */
    private static final class OutcomeRecorder implements HttpInterceptor {

        private final List<AfterState> afters = new ArrayList<>();

        @Override
        public void before(HttpAttempt attempt) {
            AfterState state = new AfterState();
            state.attempt = attempt.attempt();
            state.beforeResponse = attempt.response();
            state.beforeElapsed = attempt.elapsedMillis();
            afters.add(state);
        }

        @Override
        public void after(HttpAttempt attempt) {
            AfterState state = afters.get(afters.size() - 1);
            state.response = attempt.response();
            state.error = attempt.error();
            state.elapsedMillis = attempt.elapsedMillis();
        }
    }

    /**
     * 一次尝试在进入 / 收尾两个阶段的可观测字段。
     */
    private static final class AfterState {

        private int attempt;

        private HttpResponse beforeResponse;

        private long beforeElapsed;

        private HttpResponse response;

        private Throwable error;

        private long elapsedMillis;
    }
}
