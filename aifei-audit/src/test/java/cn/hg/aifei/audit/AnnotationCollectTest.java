/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.support.AuditTestUtil;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 声明式采集验收用例：未标注零采集、标注恰一条、失败事件与业务异常原样上抛、嵌套调用顺序。
 */
public class AnnotationCollectTest {

    private static LogFactory previous;

    /**
     * 换入记录型日志工厂。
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
     * 每个用例后停止插件并重置容器。
     */
    @After
    public void tearDown() {
        AuditTestUtil.reset();
    }

    /**
     * 被采集的业务对象：标注方法与未标注方法并存。
     */
    public static class Service {

        static RuntimeException thrown;

        /**
         * 未标注方法。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        public String plain(String orderId) {
            return "plain-" + orderId;
        }

        /**
         * 标注动作码的方法。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "order.cancel")
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }

        /**
         * 带描述的方法。
         *
         * @return 处理结果
         */
        @Audit(action = "order.cancel", desc = "取消订单")
        public String describe() {
            return "ok";
        }

        /**
         * 抛出业务异常的方法。
         *
         * @param orderId 订单号
         * @return 不会返回
         */
        @Audit(action = "order.boom")
        public String boom(String orderId) {
            thrown = new IllegalStateException("boom:" + orderId);
            throw thrown;
        }
    }

    /**
     * 嵌套调用对象：外层标注方法调用另一个标注方法。
     */
    public static class NestedService {

        /**
         * 外层方法，内部经拦截器链调用内层标注方法。
         *
         * @return 处理结果
         * @throws Exception 内层调用失败
         */
        @Audit(action = "order.outer")
        public String outer() throws Exception {
            Invocation inner = AuditTestUtil.invocation(NestedService.class, "inner",
                    new Object[0], new AuditInterceptor());
            inner.invoke();
            return "outer";
        }

        /**
         * 内层标注方法。
         *
         * @return 处理结果
         */
        @Audit(action = "order.inner")
        public String inner() {
            return "inner";
        }
    }

    /**
     * 内层拦截器：不推进业务直接否决。
     */
    public static class VetoInterceptor implements Interceptor {

        /**
         * 直接抛异常，模拟内层拦截器否决。
         *
         * @param inv 调用现场
         * @throws Exception 否决异常
         */
        @Override
        public void intercept(Invocation inv) throws Exception {
            throw new IllegalStateException("veto");
        }
    }

    /**
     * 未标注方法落点收 0 条、标注方法恰收 1 条。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void unannotatedMethodProducesNoEventWhileAnnotatedProducesOne() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation plain = AuditTestUtil.invocation(Service.class, "plain", new Object[]{"o-1"},
                new AuditInterceptor());
        plain.invoke();
        Assert.assertEquals("未标注方法不得产事件", 0, sink.count());
        Assert.assertEquals("plain-o-1", plain.getReturnValue());

        Invocation annotated = AuditTestUtil.invocation(Service.class, "cancel",
                new Object[]{"o-1"}, new AuditInterceptor());
        annotated.invoke();
        Assert.assertEquals("标注方法每次调用恰 1 条", 1, sink.count());
    }

    /**
     * 成功事件携带 21 要素中的默认取值：必填项成立，未采集维度为 null 或空。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void successEventCarriesRequiredElementsAndDefaults() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin().setActorSupplier(new ConstantSupplier("u-1"))
                .setTraceIdSupplier(new ConstantSupplier("trace-1"))
                .setTenantIdSupplier(new ConstantSupplier("T-01")), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "describe", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertTrue("事件号应为 32 位十六进制: " + event.getEventId(),
                event.getEventId().matches("[0-9a-f]{32}"));
        Assert.assertTrue("发生时刻应大于 0", event.getOccurredAt() > 0L);
        Assert.assertEquals("order.cancel", event.getActionCode());
        Assert.assertEquals(AuditEvent.ActionType.OTHER, event.getActionType());
        Assert.assertEquals("取消订单", event.getDesc());
        Assert.assertEquals(AuditEvent.Result.SUCCESS, event.getResult());
        Assert.assertNull(event.getErrorCode());
        Assert.assertNull(event.getErrorMessage());
        Assert.assertTrue("耗时不得为负", event.getElapsedMillis() >= 0L);
        Assert.assertEquals("u-1", event.getActorId());
        Assert.assertEquals("trace-1", event.getTraceId());
        Assert.assertEquals("T-01", event.getTenantId());
        Assert.assertNull("默认不填模块", event.getModule());
        Assert.assertNull("默认不填目标对象", event.getTarget());
        Assert.assertNull("默认不记录入参摘要", event.getInSummary());
        Assert.assertNull("默认不记录返回值摘要", event.getOutSummary());
        Assert.assertNull("默认不填操作人名", event.getActorName());
        Assert.assertNull("默认不填终端", event.getTerminal());
        Assert.assertNull("默认不填访问入口", event.getAccess());
        Assert.assertNull("默认不填实例", event.getServerInstance());
        Assert.assertTrue("默认无扩展", event.getExtensions().isEmpty());
        Assert.assertEquals("ok", inv.getReturnValue());
    }

    /**
     * 业务异常先产 1 条失败事件，再原样上抛同一异常实例。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void failureEventIsRecordedAndBusinessExceptionIsRethrown() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "boom", new Object[]{"o-3"},
                new AuditInterceptor());
        Throwable caught = null;
        try {
            inv.invoke();
        } catch (Throwable e) {
            caught = e;
        }

        Assert.assertSame("业务异常必须原样上抛同一实例", Service.thrown, caught);
        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals(AuditEvent.Result.FAILURE, event.getResult());
        Assert.assertEquals(IllegalStateException.class.getName(), event.getErrorCode());
        Assert.assertEquals("boom:o-3", event.getErrorMessage());
    }

    /**
     * 同一标注方法连续调用 3 次：收 3 条、动作码相同、事件号两两不同。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void repeatedCallsProduceDistinctEventIds() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        for (int i = 0; i < 3; i++) {
            Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
                    new Object[]{"o-" + i}, new AuditInterceptor());
            inv.invoke();
        }

        Assert.assertEquals(3, sink.count());
        java.util.Set<String> ids = new java.util.HashSet<String>();
        for (int i = 0; i < sink.events().size(); i++) {
            AuditEvent event = sink.events().get(i);
            Assert.assertEquals("order.cancel", event.getActionCode());
            ids.add(event.getEventId());
        }
        Assert.assertEquals("3 次调用事件号应两两不同", 3, ids.size());
    }

    /**
     * 标注方法 A 调用标注方法 B：各产 1 条，B 先于 A 交付，不建父子关系、不去重。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void nestedAnnotatedCallsDeliverInnerFirstWithoutDedup() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(NestedService.class, "outer", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("两层调用各产 1 条", 2, sink.count());
        Assert.assertEquals("order.inner", sink.events().get(0).getActionCode());
        Assert.assertEquals("order.outer", sink.events().get(1).getActionCode());
        Assert.assertFalse("事件号不得去重",
                sink.events().get(0).getEventId().equals(sink.events().get(1).getEventId()));
    }

    /**
     * 采集构件注册在链首、内层拦截器抛异常：仍产 1 条失败事件，异常原样上抛。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void innerInterceptorFailureStillProducesOneFailureEvent() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "cancel", new Object[]{"o-4"},
                new AuditInterceptor(), new VetoInterceptor());
        Throwable caught = null;
        try {
            inv.invoke();
        } catch (Throwable e) {
            caught = e;
        }

        Assert.assertNotNull("内层否决异常应上抛", caught);
        Assert.assertEquals("veto", caught.getMessage());
        Assert.assertEquals("采集在外层，仍应产 1 条失败事件", 1, sink.count());
        Assert.assertEquals(AuditEvent.Result.FAILURE, sink.first().getResult());
    }

    /**
     * 恒返回固定字符串的取值器。
     */
    static final class ConstantSupplier implements java.util.function.Supplier<String> {

        private final String value;

        /**
         * @param value 固定值
         */
        ConstantSupplier(String value) {
            this.value = value;
        }

        /**
         * 返回固定值。
         *
         * @return 固定值
         */
        @Override
        public String get() {
            return value;
        }
    }
}
