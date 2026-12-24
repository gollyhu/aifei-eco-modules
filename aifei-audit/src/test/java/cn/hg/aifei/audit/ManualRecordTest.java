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
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 手动埋点验收用例：两法产事件、参数校验先于装配状态、未装配或已停止静默返回。
 */
public class ManualRecordTest {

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
     * 被采集的业务对象，用于对照注解路径与手动埋点同形。
     */
    public static class Service {

        /**
         * 标注方法。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "order.cancel")
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }
    }

    /**
     * {@code record} 产成功事件，与注解路径同一事件类型、同一落点，耗时恒 0。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void recordProducesSuccessEventSameShapeAsAnnotation() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        AuditKit.record("order.batch", "order-1");
        Invocation inv = AuditTestUtil.invocation(Service.class, "cancel", new Object[]{"o-1"},
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("两路径落到同一落点", 2, sink.count());
        AuditEvent manual = sink.events().get(0);
        AuditEvent annotation = sink.events().get(1);
        Assert.assertSame("两路径事件类型一致", annotation.getClass(), manual.getClass());
        Assert.assertEquals("order.batch", manual.getActionCode());
        Assert.assertEquals("order-1", manual.getDesc());
        Assert.assertEquals(0L, manual.getElapsedMillis());
        Assert.assertTrue(manual.getOccurredAt() > 0L);
        Assert.assertTrue(manual.getEventId().matches("[0-9a-f]{32}"));
        Assert.assertEquals(AuditEvent.Result.SUCCESS, manual.getResult());
        Assert.assertNull(manual.getErrorCode());
        Assert.assertNull(manual.getErrorMessage());
        Assert.assertNull("手动埋点不带方法现场", manual.getInSummary());
        Assert.assertNull(manual.getOutSummary());
        Assert.assertNull(manual.getTarget());
    }

    /**
     * {@code recordFailure} 产失败事件：错误码取异常类全名、错误消息取 {@code getMessage()}。
     */
    @Test
    public void recordFailureProducesFailureEventWithErrorText() {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        AuditKit.recordFailure("order.batch", "order-1", new IllegalStateException("biz"));

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals("order.batch", event.getActionCode());
        Assert.assertEquals("order-1", event.getDesc());
        Assert.assertEquals(AuditEvent.Result.FAILURE, event.getResult());
        Assert.assertEquals(IllegalStateException.class.getName(), event.getErrorCode());
        Assert.assertEquals("biz", event.getErrorMessage());
        Assert.assertEquals(0L, event.getElapsedMillis());
    }

    /**
     * 任意装配状态下空白 {@code action} 与 {@code null} {@code error} 均抛 {@code IllegalArgumentException} 且不产事件。
     */
    @Test
    public void invalidArgumentsAreRejectedInAnyState() {
        CountingSink sink = new CountingSink();
        assertEqualsMessage(new Assertion() {
            /**
             * 执行待测调用。
             */
            @Override
            public void run() {
                AuditKit.record(" ", "desc");
            }
        }, "action 不能为空白");
        assertEqualsMessage(new Assertion() {
            /**
             * 执行待测调用。
             */
            @Override
            public void run() {
                AuditKit.record(null, "desc");
            }
        }, "action 不能为空白");
        assertEqualsMessage(new Assertion() {
            /**
             * 执行待测调用。
             */
            @Override
            public void run() {
                AuditKit.recordFailure("order.batch", null, null);
            }
        }, "error 不能为 null");

        AuditTestUtil.start(new AuditPlugin(), sink);
        assertEqualsMessage(new Assertion() {
            /**
             * 执行待测调用。
             */
            @Override
            public void run() {
                AuditKit.recordFailure("order.batch", "order-1", null);
            }
        }, "error 不能为 null");
        Assert.assertEquals("非法入参不得产事件", 0, sink.count());
    }

    /**
     * 未装配或已停止时两手动方法不产事件、不抛异常。
     */
    @Test
    public void unstartedOrStoppedManualCallsAreSilent() {
        AuditKit.record("order.batch", "order-1");
        AuditKit.recordFailure("order.batch", "order-1", new IllegalStateException("biz"));

        CountingSink sink = new CountingSink();
        AuditPlugin plugin = AuditTestUtil.start(new AuditPlugin(), sink);
        plugin.stop();
        AuditKit.record("order.batch", "order-1");
        AuditKit.recordFailure("order.batch", "order-1", new IllegalStateException("biz"));
        Assert.assertEquals("已停止后两路径均不产事件", 0, sink.count());
    }

    /**
     * 断言指定动作抛出预期消息的 {@code IllegalArgumentException}。
     *
     * @param assertion 待执行动作
     * @param message   预期消息
     */
    private static void assertEqualsMessage(Assertion assertion, String message) {
        try {
            assertion.run();
            Assert.fail("应抛 IllegalArgumentException: " + message);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(message, expected.getMessage());
        }
    }

    /**
     * 待断言动作。
     */
    private interface Assertion {

        /**
         * 执行动作。
         */
        void run();
    }
}
