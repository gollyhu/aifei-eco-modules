/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.support.AuditTestUtil;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 路径等价用例：无参 AuditInterceptor 与手动埋点共用同一事件组装，字段口径一致，
 * 租户 supplier 对两条路径同时生效。
 */
public class PathEquivalenceTest {

    private static LogFactory previous;

    /**
     * 换入记录型日志工厂，供告警计数断言。
     */
    @BeforeClass
    public static void setUpClass() {
        previous = RecordingLogFactory.install();
    }

    /**
     * 还原日志工厂。
     */
    @AfterClass
    public static void tearDownClass() {
        RecordingLogFactory.restore(previous);
    }

    /**
     * 每个用例前清空日志记录。
     */
    @Before
    public void setUp() {
        RecordingLogFactory.clear();
    }

    /**
     * 每个用例后清理装配状态。
     */
    @After
    public void tearDown() {
        AuditTestUtil.reset();
    }

    /**
     * 被采集的业务对象。
     */
    public static class Service {

        /**
         * 正常返回的标注方法。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "order.cancel", desc = "取消订单")
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }

        /**
         * 抛业务异常的标注方法。
         *
         * @return 不会返回
         */
        @Audit(action = "order.boom", desc = "抛异常")
        public String boom() {
            throw new IllegalStateException("biz");
        }
    }

    /**
     * 无参拦截器产出的 21 个字段取最小默认口径，且不记任何告警。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void defaultInterceptorProducesMinimalDefaults() throws Exception {
        CountingSink sink = new CountingSink();
        AuditPlugin plugin = new AuditPlugin();
        plugin.setActorSupplier(supply("alice"));
        plugin.setTraceIdSupplier(supply("trace-9"));
        AuditTestUtil.start(plugin, sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
                new Object[]{"o-1"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("落点应恰收 1 条", 1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertTrue("事件号应为 32 位十六进制: " + event.getEventId(),
                event.getEventId().matches("[0-9a-f]{32}"));
        Assert.assertTrue("发生时刻应在动作开始处采样", event.getOccurredAt() > 0);
        Assert.assertEquals("order.cancel", event.getActionCode());
        Assert.assertEquals(AuditEvent.ActionType.OTHER, event.getActionType());
        Assert.assertNull("默认不采集模块", event.getModule());
        Assert.assertEquals("取消订单", event.getDesc());
        Assert.assertEquals("alice", event.getActorId());
        Assert.assertNull("默认不采集操作人姓名", event.getActorName());
        Assert.assertNull("注解路径不填目标对象", event.getTarget());
        Assert.assertNull("默认不采集入参摘要", event.getInSummary());
        Assert.assertNull("默认不采集出参摘要", event.getOutSummary());
        Assert.assertEquals(AuditEvent.Result.SUCCESS, event.getResult());
        Assert.assertNull(event.getErrorCode());
        Assert.assertNull(event.getErrorMessage());
        Assert.assertTrue("耗时应为单调差值且非负", event.getElapsedMillis() >= 0);
        Assert.assertEquals("trace-9", event.getTraceId());
        Assert.assertNull("未注入租户 supplier 时为 null", event.getTenantId());
        Assert.assertNull("默认不采集终端", event.getTerminal());
        Assert.assertNull("默认不采集访问入口", event.getAccess());
        Assert.assertNull("默认不采集实例标识", event.getServerInstance());
        Assert.assertTrue("注解路径扩展恒空", event.getExtensions().isEmpty());
        Assert.assertEquals("未采集维度不应产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 业务异常路径：事件记为失败并保留原异常语义。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void businessExceptionStillProducesFailureEvent() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "boom", new Object[0],
                new AuditInterceptor());
        IllegalStateException failure = null;
        try {
            inv.invoke();
            Assert.fail("业务异常应原样上抛");
        } catch (IllegalStateException expected) {
            failure = expected;
        }

        Assert.assertNotNull(failure);
        Assert.assertEquals("业务异常消息应保留", "biz", failure.getMessage());
        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals(AuditEvent.Result.FAILURE, event.getResult());
        Assert.assertEquals(IllegalStateException.class.getName(), event.getErrorCode());
        Assert.assertEquals("biz", event.getErrorMessage());
        Assert.assertNull("异常路径不记录返回值摘要", event.getOutSummary());
        Assert.assertEquals("失败路径不应产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 落点异常隔离口径：不 fail-fast，返回原值并记一条告警。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void sinkFailureIsIsolatedWithOneWarning() throws Exception {
        CountingSink sink = new CountingSink(new IllegalStateException("sink-fail"));
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
                new Object[]{"o-2"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("业务返回值不变", "cancelled-o-2", inv.getReturnValue());
        Assert.assertEquals("落点仍先记录", 1, sink.count());
        Assert.assertEquals("落点失败恰记一条告警", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 注入租户 supplier 时注解与手动两条路径均带租户且不写入扩展；未注入时为 null。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void tenantIdSupplierAppliesToBothPathsWithoutEnteringExtensions() throws Exception {
        CountingSink sink = new CountingSink();
        AuditPlugin plugin = new AuditPlugin();
        plugin.setTenantIdSupplier(supply("T-01"));
        AuditTestUtil.start(plugin, sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
                new Object[]{"o-3"}, new AuditInterceptor());
        inv.invoke();
        AuditKit.record("order.batch", "批量任务项");

        Assert.assertEquals(2, sink.count());
        AuditEvent annotationEvent = sink.events().get(0);
        AuditEvent manualEvent = sink.events().get(1);
        Assert.assertEquals("注解路径应带租户", "T-01", annotationEvent.getTenantId());
        Assert.assertEquals("手动路径应带租户", "T-01", manualEvent.getTenantId());
        Assert.assertFalse("注解事件扩展不得含 tenant 键",
                annotationEvent.getExtensions().containsKey("tenant"));
        Assert.assertFalse("手动事件扩展不得含 tenant 键",
                manualEvent.getExtensions().containsKey("tenant"));
        Assert.assertTrue(annotationEvent.getExtensions().isEmpty());
        Assert.assertTrue(manualEvent.getExtensions().isEmpty());
        Assert.assertEquals("手动事件动作码不变", "order.batch", manualEvent.getActionCode());
        Assert.assertEquals("手动事件描述不变", "批量任务项", manualEvent.getDesc());

        sink.reset();
        AuditTestUtil.start(new AuditPlugin(), sink);
        Invocation plain = AuditTestUtil.invocation(Service.class, "cancel",
                new Object[]{"o-4"}, new AuditInterceptor());
        plain.invoke();
        AuditKit.record("order.batch", "批量任务项");

        Assert.assertEquals(2, sink.count());
        Assert.assertNull("未注入时注解路径租户为 null", sink.events().get(0).getTenantId());
        Assert.assertNull("未注入时手动路径租户为 null", sink.events().get(1).getTenantId());
        Assert.assertTrue(sink.events().get(0).getExtensions().isEmpty());
    }

    /**
     * @param value 固定值
     * @param <T>   值类型
     * @return 恒返回该值的取值器
     */
    private static <T> Supplier<T> supply(final T value) {
        return new Supplier<T>() {
            /**
             * 返回固定值。
             *
             * @return 固定值
             */
            @Override
            public T get() {
                return value;
            }
        };
    }
}
