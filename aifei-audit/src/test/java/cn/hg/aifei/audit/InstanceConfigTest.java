/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.aifei.util.Prop;
import cn.hg.aifei.audit.aifei.AuditInterceptor;
import cn.hg.aifei.audit.aifei.AuditPlugin;
import cn.hg.aifei.audit.internal.AuditHolder;
import cn.hg.aifei.audit.internal.AuditRuntime;
import cn.hg.aifei.audit.support.AuditTestSupport;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.util.List;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 服务端实例名用例：配置值逐字符落地、未配置 / 空白为 null、启动期快照不串值。
 *
 * <p>覆盖 AC-I-14、AC-I-15。</p>
 */
public class InstanceConfigTest {

    private static final String INSTANCE = "audit-node-01";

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
        AuditHolder.clear();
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
     * AC-I-14：配置值逐字符落到事件，同一实例多次采集取值一致。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void instanceLandsVerbatimAndStaysStable() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null,
                "audit.instance", INSTANCE));

        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-1"},
                new AuditInterceptor()).invoke();
        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-2"},
                new AuditInterceptor()).invoke();

        Assert.assertEquals(2, sink.count());
        List<AuditEvent> events = sink.events();
        for (int i = 0; i < events.size(); i++) {
            String actual = events.get(i).getServerInstance();
            Assert.assertNotNull("配置了实例标识就必须落到事件", actual);
            Assert.assertEquals("实例标识长度应一致", INSTANCE.length(), actual.length());
            Assert.assertEquals("实例标识应逐字符相等", INSTANCE, actual);
        }
    }

    /**
     * AC-I-15：未配置实例标识时事件字段为 null，且不产生告警。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void unconfiguredInstanceIsNullWithoutWarning() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-3"},
                new AuditInterceptor()).invoke();

        Assert.assertEquals(1, sink.count());
        Assert.assertNull("未配置时不得填主机名或占位串", sink.first().getServerInstance());
        Assert.assertNull("配置层同样为 null", AuditTestSupport.config().instance());
        Assert.assertEquals("未配置不应告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * AC-I-15：空白配置归一为 null，且不构成启动失败。
     */
    @Test
    public void blankInstanceIsNullAndStartupSucceeds() {
        Assert.assertNull("空白实例标识在配置层归一为 null",
                AuditTestSupport.config("audit.instance", "   ").instance());

        AuditPlugin plugin = new AuditPlugin(AuditTestSupport.prop("audit.instance", "   "))
                .addScanClasses(Service.class);
        plugin.start();
        try {
            AuditRuntime runtime = AuditHolder.snapshot();
            Assert.assertNotNull("空白实例标识不得导致启动失败", runtime);
            Assert.assertNull("空白实例标识归一为 null", runtime.config().instance());
            Assert.assertFalse("实例标识不得产生告警", RecordingLogFactory.contains("instance"));
        } finally {
            plugin.stop();
        }
    }

    /**
     * AC-I-15：两次启动的快照各自独立，事件不串值。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void separateStartupsDoNotCrossContaminate() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null,
                "audit.instance", "node-A"));
        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-a"},
                new AuditInterceptor()).invoke();

        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null,
                "audit.instance", "node-B"));
        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-b"},
                new AuditInterceptor()).invoke();

        Assert.assertEquals(2, sink.count());
        Assert.assertEquals("第一次启动的事件保持 node-A", "node-A",
                sink.events().get(0).getServerInstance());
        Assert.assertEquals("第二次启动的事件为 node-B", "node-B",
                sink.events().get(1).getServerInstance());
        Assert.assertEquals("早期事件不得被后一次启动改写", "node-A",
                sink.events().get(0).getServerInstance());
    }

    /**
     * AC-I-15：配置在 {@code start()} 期快照，运行期修改配置源不得改变已生效取值。
     */
    @Test
    public void configurationIsSnapshottedAtStart() {
        Prop prop = AuditTestSupport.prop("audit.instance", "node-A");
        AuditPlugin plugin = new AuditPlugin(prop).addScanClasses(Service.class);
        plugin.start();
        try {
            AuditRuntime runtime = AuditHolder.snapshot();
            Assert.assertNotNull(runtime);
            Assert.assertEquals("node-A", runtime.config().instance());

            prop.getProperties().setProperty("audit.instance", "node-B");

            Assert.assertEquals("运行期不得重读配置源", "node-A", runtime.config().instance());
        } finally {
            plugin.stop();
        }
    }
}
