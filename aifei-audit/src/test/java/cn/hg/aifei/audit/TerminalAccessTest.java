/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.aifei.AuditInterceptor;
import cn.hg.aifei.audit.internal.AuditHolder;
import cn.hg.aifei.audit.support.AuditTestSupport;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 来源终端与访问入口用例：注入取值、未注入为空、取值异常隔离、渠道闭集、入口空值与超长。
 */
public class TerminalAccessTest {

    private static final String IP = "10.0.0.7";

    private static final String BROWSER = "Chrome";

    private static final String BROWSER_VERSION = "131.0";

    private static final String OS = "Windows 11";

    private static final String DEVICE_ID = "dev-abc";

    private static final String APP_VERSION = "2.3.1";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0 Safari/537.36";

    private static final String ENTRY = "/open/v1/orders/{id}";

    private static LogFactory previous;

    @BeforeClass
    public static void setUpClass() {
        previous = RecordingLogFactory.install();
    }

    @AfterClass
    public static void tearDownClass() {
        RecordingLogFactory.restore(previous);
    }

    @Before
    public void setUp() {
        RecordingLogFactory.clear();
    }

    @After
    public void tearDown() {
        AuditHolder.clear();
    }

    /**
     * 被采集的业务对象。
     */
    public static class Service {

        @Audit(action = "order.cancel", desc = "取消订单")
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }
    }

    /**
     * 注入的 7 个终端子项逐字符落到事件。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void sevenTerminalItemsLandCharByChar() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, terminal(), null));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-1"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertNotNull("注入终端后不得为 null", event.getTerminal());
        AuditEvent.Terminal terminal = event.getTerminal();
        assertSameText("ip", IP, terminal.getIp());
        assertSameText("browser", BROWSER, terminal.getBrowser());
        assertSameText("browserVersion", BROWSER_VERSION, terminal.getBrowserVersion());
        assertSameText("os", OS, terminal.getOs());
        assertSameText("deviceId", DEVICE_ID, terminal.getDeviceId());
        assertSameText("appVersion", APP_VERSION, terminal.getAppVersion());
        assertSameText("userAgent", USER_AGENT, terminal.getUserAgent());
        Assert.assertEquals("cancelled-o-1", inv.getReturnValue());
        Assert.assertEquals("正常注入不应产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 未注入终端与入口时字段为 {@code null}，不抛错、不告警、业务语义不变。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void uninjectedTerminalAndAccessStayNull() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-2"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        Assert.assertNull("未注入终端取值器时 terminal 必须为 null（不得造空对象）",
                sink.first().getTerminal());
        Assert.assertNull("未注入入口取值器时 access 必须为 null", sink.first().getAccess());
        Assert.assertEquals("cancelled-o-2", inv.getReturnValue());
        Assert.assertEquals("未注入不应记日志", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 终端取值器抛异常 → 事件照出、字段 null、恰一条 warn、返回值不变。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void throwingTerminalSupplierKeepsEventWithOneWarning() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, throwingTerminal(),
                null));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-3"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("取值失败仍应产 1 条事件", 1, sink.count());
        Assert.assertNull("取值失败时 terminal 为 null", sink.first().getTerminal());
        Assert.assertEquals("cancelled-o-3", inv.getReturnValue());
        Assert.assertEquals("一次失败只记一条告警", 1, RecordingLogFactory.count("warn"));
        Assert.assertTrue("告警文案应标识 terminal 注入点",
                RecordingLogFactory.contains("terminal"));
    }

    /**
     * 入口取值器抛异常 → 事件照出、字段 null、恰一条 warn、返回值不变。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void throwingAccessSupplierKeepsEventWithOneWarning() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null,
                throwingAccess()));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-4"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        Assert.assertNull("取值失败时 access 为 null", sink.first().getAccess());
        Assert.assertEquals("cancelled-o-4", inv.getReturnValue());
        Assert.assertEquals(1, RecordingLogFactory.count("warn"));
        Assert.assertTrue("告警文案应标识 access 注入点",
                RecordingLogFactory.contains("access"));
    }

    /**
     * 渠道 {@code code()} / {@code label()} 正确，入口逐字符相等。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void channelCodeAndLabelWithEntryVerbatim() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, access()));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-5"}, new AuditInterceptor());
        inv.invoke();

        AuditEvent event = sink.first();
        Assert.assertNotNull(event.getAccess());
        AuditEvent.Access injected = event.getAccess();
        Assert.assertSame(AuditEvent.Channel.OPEN_API, injected.getChannel());
        Assert.assertEquals("OPEN_API", injected.getChannel().code());
        Assert.assertEquals("开放 API", injected.getChannel().label());
        assertSameText("entry", ENTRY, injected.getEntry());
        Assert.assertEquals("cancelled-o-5", inv.getReturnValue());
    }

    /**
     * 渠道枚举恰 8 个常量，{@code code()} 唯一非空白、{@code label()} 非空白。
     */
    @Test
    public void channelEnumHasEightUniqueCodeConstants() {
        AuditEvent.Channel[] values = AuditEvent.Channel.values();
        Assert.assertEquals("渠道应为 8 个常量的闭集", 8, values.length);
        String[] required = {"WEB_CONSOLE", "MOBILE", "MINI_PROGRAM", "OPEN_API", "BATCH_JOB",
                "MQ_CONSUMER", "SCHEDULER", "OTHER"};
        for (int i = 0; i < required.length; i++) {
            Assert.assertNotNull("缺少必需渠道: " + required[i],
                    AuditEvent.Channel.valueOf(required[i]));
        }
        Set<String> codes = new HashSet<String>();
        for (int i = 0; i < values.length; i++) {
            String code = values[i].code();
            Assert.assertNotNull(code);
            Assert.assertFalse("渠道 code() 不得为空白: " + values[i].name(), code.trim().isEmpty());
            Assert.assertTrue("渠道 code() 必须唯一: " + code, codes.add(code));
            Assert.assertFalse("渠道 label() 不得为空白: " + values[i].name(),
                    values[i].label().trim().isEmpty());
        }
        Assert.assertEquals("Web 控制台", AuditEvent.Channel.WEB_CONSOLE.label());
        Assert.assertEquals("消息消费", AuditEvent.Channel.MQ_CONSUMER.label());
    }

    /**
     * 空入口归一为 {@code null}；注入渠道但入口为空时 {@code access} 仍非空。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void blankEntryIsNormalizedToNull() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null,
                blankEntryAccess()));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-6"}, new AuditInterceptor());
        inv.invoke();

        AuditEvent.Access injected = sink.first().getAccess();
        Assert.assertNotNull("注入渠道后 access 不得为 null", injected);
        Assert.assertSame(AuditEvent.Channel.BATCH_JOB, injected.getChannel());
        Assert.assertNull("空白入口必须归一为 null（不放宽空值纪律）", injected.getEntry());
        Assert.assertEquals("cancelled-o-6", inv.getReturnValue());

        IllegalArgumentException nullChannel = null;
        try {
            new AuditEvent.Access(null, ENTRY);
        } catch (IllegalArgumentException e) {
            nullChannel = e;
        }
        Assert.assertNotNull("channel 为 null 应被拒", nullChannel);
        Assert.assertNull("空串入口同样归一为 null",
                new AuditEvent.Access(AuditEvent.Channel.OPEN_API, "").getEntry());
    }

    /**
     * 入口 5000 字符时长度必须收敛到摘要上限内，且不抛错、事件仍 1 条。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void longEntryIsTruncatedToSummaryLimit() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null,
                longEntryAccess()));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-7"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("截断不得吞掉事件", 1, sink.count());
        Assert.assertEquals("截断不得影响业务返回", "cancelled-o-7", inv.getReturnValue());
        AuditEvent.Access injected = sink.first().getAccess();
        Assert.assertNotNull(injected);
        Assert.assertNotNull("超长入口不得丢字段", injected.getEntry());
        int length = injected.getEntry().length();
        Assert.assertTrue("入口长度应 <= 512，实际 " + length, length <= 512);
    }

    /**
     * 摘要上限非正时入口归一为 {@code null}（渠道保留），且不得出现入参占位符。
     *
     * <p>两条路径（注解 / 手动埋点）同一规则。</p>
     *
     * @throws Exception 调用失败
     */
    @Test
    public void nonPositiveLimitDropsEntryWithoutPlaceholder() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, access(),
                "audit.args.max-length", "0"));

        Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
                new Object[]{"o-8"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertNotNull("上限非正时 access 对象仍应保留", event.getAccess());
        Assert.assertSame("渠道不得因截断而丢失", AuditEvent.Channel.OPEN_API,
                event.getAccess().getChannel());
        Assert.assertNull("上限非正时入口必须归一为 null", event.getAccess().getEntry());
        Assert.assertFalse("toString 不得出现入参占位符: " + event,
                event.toString().contains("[args omitted]"));
        Assert.assertEquals("cancelled-o-8", inv.getReturnValue());

        AuditKit.record("order.manual", AuditEvent.ActionType.QUERY, "手动埋点", null);
        AuditEvent manual = sink.last();
        Assert.assertEquals(2, sink.count());
        Assert.assertNotNull("手动路径同样保留 access 对象", manual.getAccess());
        Assert.assertSame(AuditEvent.Channel.OPEN_API, manual.getAccess().getChannel());
        Assert.assertNull("手动路径入口同样归一为 null", manual.getAccess().getEntry());
        Assert.assertFalse("手动路径 toString 不得出现入参占位符: " + manual,
                manual.toString().contains("[args omitted]"));
    }

    /**
     * 主源码不读取任何请求上下文（零 HTTP 客户端类型 / Servlet / 容器 API）。
     *
     * <p>{@code java.net} 按类名逐个禁止而非整体禁止：{@code InetAddress} 只用于
     * {@code audit.instance} 的缺省主机名，不构成 HTTP 读取能力。</p>
     *
     * @throws IOException 读源码失败
     */
    @Test
    public void mainSourcesHaveNoHttpReads() throws IOException {
        Path main = Paths.get("").toAbsolutePath().resolve("src/main/java");
        Assert.assertTrue("扫描根应存在: " + main, Files.isDirectory(main));
        String[] forbidden = {"java.net.URL", "java.net.HttpURLConnection", "java.net.Socket",
                "java.net.ServerSocket", "javax.servlet", "jakarta.servlet", "getHeader(",
                "HttpServletRequest", "ServletContext"};
        List<Path> files = javaFiles(main);
        Assert.assertFalse("应扫描到主源码", files.isEmpty());
        for (int i = 0; i < files.size(); i++) {
            String source = new String(Files.readAllBytes(files.get(i)), Charset.forName("UTF-8"));
            for (int j = 0; j < forbidden.length; j++) {
                Assert.assertFalse("主源码不得出现 " + forbidden[j] + ": " + files.get(i),
                        source.contains(forbidden[j]));
            }
        }
    }

    private static void assertSameText(String name, String expected, String actual) {
        Assert.assertNotNull("终端/入口子项不得丢失: " + name, actual);
        Assert.assertEquals("子项长度应一致: " + name, expected.length(), actual.length());
        Assert.assertEquals("子项内容应逐字符相等: " + name, expected, actual);
        for (int i = 0; i < expected.length(); i++) {
            Assert.assertEquals("第 " + i + " 个字符应相等: " + name, expected.charAt(i),
                    actual.charAt(i));
        }
    }

    private static Supplier<AuditEvent.Terminal> terminal() {
        return new Supplier<AuditEvent.Terminal>() {
            @Override
            public AuditEvent.Terminal get() {
                return new AuditEvent.Terminal(IP, BROWSER, BROWSER_VERSION, OS, DEVICE_ID,
                        APP_VERSION, USER_AGENT);
            }
        };
    }

    private static Supplier<AuditEvent.Access> access() {
        return new Supplier<AuditEvent.Access>() {
            @Override
            public AuditEvent.Access get() {
                return new AuditEvent.Access(AuditEvent.Channel.OPEN_API, ENTRY);
            }
        };
    }

    private static Supplier<AuditEvent.Access> blankEntryAccess() {
        return new Supplier<AuditEvent.Access>() {
            @Override
            public AuditEvent.Access get() {
                return new AuditEvent.Access(AuditEvent.Channel.BATCH_JOB, "   ");
            }
        };
    }

    private static Supplier<AuditEvent.Access> longEntryAccess() {
        return new Supplier<AuditEvent.Access>() {
            @Override
            public AuditEvent.Access get() {
                StringBuilder builder = new StringBuilder();
                for (int i = 0; i < 5000; i++) {
                    builder.append('p');
                }
                return new AuditEvent.Access(AuditEvent.Channel.OPEN_API, builder.toString());
            }
        };
    }

    private static Supplier<AuditEvent.Terminal> throwingTerminal() {
        return new Supplier<AuditEvent.Terminal>() {
            @Override
            public AuditEvent.Terminal get() {
                throw new IllegalStateException("terminal-supplier-failure");
            }
        };
    }

    private static Supplier<AuditEvent.Access> throwingAccess() {
        return new Supplier<AuditEvent.Access>() {
            @Override
            public AuditEvent.Access get() {
                throw new IllegalStateException("access-supplier-failure");
            }
        };
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        final List<Path> files = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> files.add(path));
        }
        return files;
    }
}
