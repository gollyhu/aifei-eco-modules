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
 * 可选上下文注入与失败隔离验收用例：注入值落位、未注入为 null、取值器 / 落点 / 空白动作码异常恰一条 WARN。
 */
public class ContextAndIsolationTest {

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
     * 清空日志记录。
     */
    @Before
    public void setUp() {
        RecordingLogFactory.clear();
    }

    /**
     * 每个用例后停止插件并重置容器。
     */
    @After
    public void tearDown() {
        AuditTestUtil.reset();
    }

    /**
     * 被采集的业务对象。
     */
    public static class Service {

        static RuntimeException thrown;

        /**
         * 正常返回。
         *
         * @return 处理结果
         */
        @Audit(action = "order.ok")
        public String ok() {
            return "ok";
        }

        /**
         * 抛出业务异常。
         *
         * @return 不会返回
         */
        @Audit(action = "order.boom")
        public String boom() {
            thrown = new IllegalStateException("biz");
            throw thrown;
        }

        /**
         * 动作码为空白的方法。
         *
         * @return 处理结果
         */
        @Audit(action = " ")
        public String blankAction() {
            return "blank";
        }
    }

    /**
     * 注入 {@code actor}、{@code traceId}、{@code tenantId} 取值器：注解与手动两路径对应字段相等。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void injectedContextValuesLandOnEvent() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin().setActorSupplier(new ConstantSupplier("u-1"))
                .setTraceIdSupplier(new ConstantSupplier("trace-1"))
                .setTenantIdSupplier(new ConstantSupplier("T-01")), sink);

        AuditTestUtil.invocation(Service.class, "ok", new Object[0], new AuditInterceptor()).invoke();
        AuditKit.record("order.batch", "batch");

        Assert.assertEquals(2, sink.count());
        for (int i = 0; i < sink.events().size(); i++) {
            AuditEvent event = sink.events().get(i);
            Assert.assertEquals("u-1", event.getActorId());
            Assert.assertEquals("trace-1", event.getTraceId());
            Assert.assertEquals("T-01", event.getTenantId());
        }
    }

    /**
     * 未注入任一取值器：两路径仍产出事件，对应字段为 null（不是空串或占位值）。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void uninjectedSuppliersKeepFieldsNull() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                new AuditInterceptor());
        inv.invoke();
        AuditKit.record("order.batch", "batch");

        Assert.assertEquals(2, sink.count());
        Assert.assertEquals("ok", inv.getReturnValue());
        for (int i = 0; i < sink.events().size(); i++) {
            AuditEvent event = sink.events().get(i);
            Assert.assertNull(event.getActorId());
            Assert.assertNull(event.getTraceId());
            Assert.assertNull(event.getTenantId());
        }
    }

    /**
     * 取值器每次抛 {@code RuntimeException}：事件仍产出、对应字段为 null、恰一条 WARN、业务返回值不变。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void throwingSupplierKeepsEventWithOneWarning() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin().setActorSupplier(new ThrowingSupplier()), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        Assert.assertNull("取值失败字段为 null", sink.first().getActorId());
        Assert.assertEquals("ok", inv.getReturnValue());
        Assert.assertEquals("恰记一条 WARN", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 落点抛异常、业务正常返回：调用方收到返回值、无异常外泄，恰一条 WARN。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void sinkFailureWithSuccessfulBusinessKeepsResultAndOneWarning() throws Exception {
        CountingSink sink = new CountingSink(new IllegalStateException("sink-down"));
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("ok", inv.getReturnValue());
        Assert.assertEquals(1, sink.count());
        Assert.assertEquals("恰一条 WARN", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 落点抛异常、业务同时抛异常：调用方收到业务原异常，落点异常被吞并记恰一条 WARN。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void sinkFailureWithBusinessExceptionKeepsOriginalExceptionAndOneWarning() throws Exception {
        CountingSink sink = new CountingSink(new IllegalStateException("sink-down"));
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "boom", new Object[0],
                new AuditInterceptor());
        Throwable caught = null;
        try {
            inv.invoke();
        } catch (Throwable e) {
            caught = e;
        }

        Assert.assertSame("业务原异常优先", Service.thrown, caught);
        Assert.assertEquals(1, sink.count());
        Assert.assertEquals("恰一条 WARN", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 标注方法动作码为空白：不产事件、恰一条 WARN、业务返回值不变。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void blankActionOnAnnotationIsIsolatedWithOneWarning() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "blankAction", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(0, sink.count());
        Assert.assertEquals("blank", inv.getReturnValue());
        Assert.assertEquals("恰一条 WARN", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 恒返回固定字符串的取值器。
     */
    private static final class ConstantSupplier implements Supplier<String> {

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

    /**
     * 恒抛运行时异常的取值器。
     */
    private static final class ThrowingSupplier implements Supplier<String> {

        /**
         * 抛出运行时异常。
         *
         * @return 不会返回
         */
        @Override
        public String get() {
            throw new IllegalStateException("supplier-down");
        }
    }
}
