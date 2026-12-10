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
import cn.hg.aifei.audit.support.StubActorProvider;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 手动埋点重载用例：旧重载兜底 {@code OTHER}、显式重载按入参落值、两条路径 20 字段同源。
 */
public class ManualOverloadTest {

    private static final String FIXED_TRACE = "trace-manual-001";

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

        @Audit(action = "order.cancel", desc = "取消订单", type = AuditEvent.ActionType.DELETE)
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }
    }

    /**
     * 4 个旧重载的动作类型恒 {@code OTHER}、扩展恒空。
     */
    @Test
    public void legacyOverloadsFallBackToOtherWithEmptyExtensions() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditKit.record("legacy.a", "旧重载 A");
        AuditKit.record("legacy.b", "旧重载 B", "target-b");
        AuditKit.recordFailure("legacy.c", "旧重载 C", null, new IllegalStateException("boom-c"));
        AuditKit.recordFailure("legacy.d", "旧重载 D", null, "E-500", "业务码失败");

        Assert.assertEquals(4, sink.count());
        List<AuditEvent> events = sink.events();
        for (int i = 0; i < events.size(); i++) {
            Assert.assertEquals("旧重载动作类型应兜底 OTHER: " + events.get(i).getAction(),
                    AuditEvent.ActionType.OTHER, events.get(i).getActionType());
            Assert.assertNotNull("旧重载扩展应为空 map（非 null）", events.get(i).getExtensions());
            Assert.assertTrue("旧重载扩展应为空", events.get(i).getExtensions().isEmpty());
        }

        Assert.assertEquals("target-b", events.get(1).getTarget());
        Assert.assertTrue("异常重载应产出失败事件", events.get(2).getResult().isFailure());
        Assert.assertTrue("错误码取异常类全名: " + events.get(2).getErrorCode(),
                events.get(2).getErrorCode().contains("IllegalStateException"));
        Assert.assertEquals("boom-c", events.get(2).getErrorMessage());
        Assert.assertTrue("错误码重载应产出失败事件", events.get(3).getResult().isFailure());
        Assert.assertEquals("E-500", events.get(3).getErrorCode());
        Assert.assertEquals("业务码失败", events.get(3).getErrorMessage());
    }

    /**
     * 显式重载的动作类型、扩展、错误码按入参落值。
     */
    @Test
    public void explicitTypeOverloadsLandDeclaredValues() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("tenant", "T-01");

        AuditKit.record("order.cancel", AuditEvent.ActionType.DELETE, "取消订单", "order-9");
        AuditKit.record("order.create", AuditEvent.ActionType.CREATE, "创建订单", "order-8",
                extensions);
        AuditKit.recordFailure("order.export", AuditEvent.ActionType.EXPORT, "导出失败", null,
                new IllegalStateException("export-boom"));
        AuditKit.recordFailure("order.grant", AuditEvent.ActionType.GRANT, "授权失败", null,
                "E-403", "无权限");

        Assert.assertEquals(4, sink.count());
        List<AuditEvent> events = sink.events();

        Assert.assertEquals(AuditEvent.ActionType.DELETE, events.get(0).getActionType());
        Assert.assertEquals("order-9", events.get(0).getTarget());
        Assert.assertTrue("显式成功重载应为成功", !events.get(0).getResult().isFailure());
        Assert.assertTrue("未提供扩展应为空", events.get(0).getExtensions().isEmpty());

        Assert.assertEquals(AuditEvent.ActionType.CREATE, events.get(1).getActionType());
        Assert.assertEquals("T-01", events.get(1).getExtensions().get("tenant"));

        Assert.assertEquals(AuditEvent.ActionType.EXPORT, events.get(2).getActionType());
        Assert.assertTrue(events.get(2).getResult().isFailure());
        Assert.assertTrue(events.get(2).getErrorCode().contains("IllegalStateException"));
        Assert.assertEquals("export-boom", events.get(2).getErrorMessage());

        Assert.assertEquals(AuditEvent.ActionType.GRANT, events.get(3).getActionType());
        Assert.assertTrue(events.get(3).getResult().isFailure());
        Assert.assertEquals("E-403", events.get(3).getErrorCode());
        Assert.assertEquals("无权限", events.get(3).getErrorMessage());
    }

    /**
     * 显式重载的动作类型为 null 时应先抛参数异常，且不产事件。
     */
    @Test
    public void nullTypeIsRejectedByExplicitOverloads() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        int rejected = 0;
        try {
            AuditKit.record("order.null-type", (AuditEvent.ActionType) null, "描述", null, null);
        } catch (IllegalArgumentException expected) {
            rejected++;
        }
        try {
            AuditKit.record("order.null-type", (AuditEvent.ActionType) null, "描述", null,
                    new LinkedHashMap<String, String>());
        } catch (IllegalArgumentException expected) {
            rejected++;
        }
        try {
            AuditKit.recordFailure("order.null-type", (AuditEvent.ActionType) null, "描述", null,
                    new IllegalStateException("boom"));
        } catch (IllegalArgumentException expected) {
            rejected++;
        }
        try {
            AuditKit.recordFailure("order.null-type", (AuditEvent.ActionType) null, "描述", null,
                    "E-1", "msg");
        } catch (IllegalArgumentException expected) {
            rejected++;
        }

        Assert.assertEquals("4 个显式重载都应拒绝 null 类型", 4, rejected);
        Assert.assertEquals("参数校验失败不得产事件", 0, sink.count());
    }

    /**
     * 注解路径的扩展字段恒为空 map。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void annotationPathExtensionsAreAlwaysEmpty() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-1"},
                new AuditInterceptor()).invoke();

        Assert.assertEquals(1, sink.count());
        Assert.assertNotNull(sink.first().getExtensions());
        Assert.assertTrue("注解路径无扩展入参，应为空 map", sink.first().getExtensions().isEmpty());
    }

    /**
     * 注解路径与手动埋点 20 字段同源（除已声明的 4 处差异）。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void annotationAndManualEventsShareTwentyFieldOrigins() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink,
                StubActorProvider.of("alice", "Alice"), null, fixedTrace(), terminal(), access(),
                "audit.module", "demo-module", "audit.instance", "demo-instance"));

        AuditTestSupport.invocation(Service.class, "cancel", new Object[]{"o-9"},
                new AuditInterceptor()).invoke();
        AuditKit.record("order.cancel", AuditEvent.ActionType.DELETE, "取消订单", null);

        Assert.assertEquals("两条路径落到同一落点", 2, sink.count());
        List<AuditEvent> events = sink.events();
        AuditEvent annotated = events.get(0);
        AuditEvent manual = events.get(1);

        Assert.assertSame("两条路径产出同一事件类型", annotated.getClass(), manual.getClass());
        Assert.assertEquals(AuditEvent.class, manual.getClass());
        Assert.assertNotSame("事件号必须各自唯一", annotated.getEventId(), manual.getEventId());

        Assert.assertEquals(annotated.getAction(), manual.getAction());
        Assert.assertEquals("actionType 同源", annotated.getActionType(), manual.getActionType());
        Assert.assertEquals(annotated.getModule(), manual.getModule());
        Assert.assertEquals(annotated.getDesc(), manual.getDesc());
        Assert.assertEquals(annotated.getActorId(), manual.getActorId());
        Assert.assertEquals(annotated.getActorName(), manual.getActorName());
        Assert.assertEquals(annotated.getTarget(), manual.getTarget());
        Assert.assertEquals(annotated.getArgsSummary(), manual.getArgsSummary());
        Assert.assertEquals(annotated.getOutSummary(), manual.getOutSummary());
        Assert.assertEquals(annotated.getResult(), manual.getResult());
        Assert.assertEquals(annotated.getErrorCode(), manual.getErrorCode());
        Assert.assertEquals(annotated.getErrorMessage(), manual.getErrorMessage());
        Assert.assertEquals(annotated.getTraceId(), manual.getTraceId());
        Assert.assertEquals("serverInstance 同源", annotated.getServerInstance(),
                manual.getServerInstance());
        Assert.assertEquals("extensions 同源", annotated.getExtensions(),
                manual.getExtensions());

        assertTerminalEquals(annotated.getTerminal(), manual.getTerminal());
        assertAccessEquals(annotated.getAccess(), manual.getAccess());

        Assert.assertTrue("注解路径应有时长（>= 0）", annotated.getElapsedMillis() >= 0L);
        Assert.assertEquals("手动埋点耗时恒 0", 0L, manual.getElapsedMillis());
        Assert.assertTrue("注解路径发生时刻应 > 0", annotated.getOccurredAt() > 0L);
        Assert.assertTrue("手动埋点发生时刻应 > 0", manual.getOccurredAt() > 0L);
        Assert.assertNull("注解路径默认不带入参摘要", annotated.getArgsSummary());
        Assert.assertNull("手动埋点恒不带入参摘要", manual.getArgsSummary());
    }

    /**
     * 空白 {@code desc} 归一为 {@code null}（空串与纯空格同判），事件不保留空串。
     */
    @Test
    public void blankDescIsNormalizedToNull() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditKit.record("blank.empty", "");
        AuditKit.record("blank.spaces", "   ");

        Assert.assertEquals("两条空白 desc 均应产事件", 2, sink.count());
        Assert.assertNull("空串 desc 应归一为 null，不得留空串",
                sink.events().get(0).getDesc());
        Assert.assertNull("纯空格 desc 应归一为 null，不得留空串",
                sink.events().get(1).getDesc());
    }

    private static void assertTerminalEquals(AuditEvent.Terminal left, AuditEvent.Terminal right) {
        Assert.assertNotNull("注解路径终端应非空", left);
        Assert.assertNotNull("手动路径终端应非空", right);
        Assert.assertEquals(left.getIp(), right.getIp());
        Assert.assertEquals(left.getBrowser(), right.getBrowser());
        Assert.assertEquals(left.getBrowserVersion(), right.getBrowserVersion());
        Assert.assertEquals(left.getOs(), right.getOs());
        Assert.assertEquals(left.getDeviceId(), right.getDeviceId());
        Assert.assertEquals(left.getAppVersion(), right.getAppVersion());
        Assert.assertEquals(left.getUserAgent(), right.getUserAgent());
    }

    private static void assertAccessEquals(AuditEvent.Access left, AuditEvent.Access right) {
        Assert.assertNotNull("注解路径入口应非空", left);
        Assert.assertNotNull("手动路径入口应非空", right);
        Assert.assertSame(left.getChannel(), right.getChannel());
        Assert.assertEquals(left.getEntry(), right.getEntry());
    }

    private static Supplier<String> fixedTrace() {
        return new Supplier<String>() {
            @Override
            public String get() {
                return FIXED_TRACE;
            }
        };
    }

    private static Supplier<AuditEvent.Terminal> terminal() {
        return new Supplier<AuditEvent.Terminal>() {
            @Override
            public AuditEvent.Terminal get() {
                return new AuditEvent.Terminal("10.0.0.7", "Chrome", "131.0", "Windows 11",
                        "dev-abc", "2.3.1", "manual-overload-ua");
            }
        };
    }

    private static Supplier<AuditEvent.Access> access() {
        return new Supplier<AuditEvent.Access>() {
            @Override
            public AuditEvent.Access get() {
                return new AuditEvent.Access(AuditEvent.Channel.OPEN_API, "/open/v1/orders");
            }
        };
    }
}
