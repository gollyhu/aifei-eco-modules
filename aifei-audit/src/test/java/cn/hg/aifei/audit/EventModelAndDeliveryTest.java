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
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 统一事件模型与唯一落点交付验收用例：两路径同形、计时口径、事件号并发唯一、
 * 落点同步单次交付与运行期切换。
 */
public class EventModelAndDeliveryTest {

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

        /**
         * 延迟 30 毫秒返回。
         *
         * @return 处理结果
         * @throws InterruptedException 休眠中断
         */
        @Audit(action = "order.slow")
        public String slow() throws InterruptedException {
            Thread.sleep(30L);
            return "slow";
        }

        /**
         * 带空白描述的方法。
         *
         * @return 处理结果
         */
        @Audit(action = "order.pay", desc = "   ")
        public String pay() {
            return "paid";
        }

        /**
         * 同一动作的注解方法，用于与手动埋点比对同形。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "order.done")
        public String done(String orderId) {
            return "done-" + orderId;
        }

        /**
         * 带敏感入参的方法，用于 toString 断言。
         *
         * @param secret 敏感入参
         * @return 处理结果
         */
        @Audit(action = "order.secret")
        public String secret(String secret) {
            return "ok";
        }
    }

    /**
     * 注解方法业务延迟 30 毫秒：发生时刻为调用开始时刻，耗时覆盖业务且非负。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void elapsedCoversBusinessWorkAndOccurredAtIsStartTime() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        long before = System.currentTimeMillis();
        Invocation inv = AuditTestUtil.invocation(Service.class, "slow", new Object[0],
                new AuditInterceptor());
        inv.invoke();
        long after = System.currentTimeMillis();

        AuditEvent event = sink.first();
        Assert.assertNotNull(event);
        Assert.assertTrue("发生时刻应不早于调用开始: " + event.getOccurredAt(),
                event.getOccurredAt() >= before);
        Assert.assertTrue("发生时刻应不晚于调用结束: " + event.getOccurredAt(),
                event.getOccurredAt() <= after);
        Assert.assertTrue("耗时至少覆盖业务休眠 30ms: " + event.getElapsedMillis(),
                event.getElapsedMillis() >= 30L);
    }

    /**
     * 注解空白 {@code desc} 与手动空白 {@code desc} 均归一为 {@code null}，不出现空串占位。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void blankDescNormalizesToNullOnBothPaths() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "pay", new Object[0],
                new AuditInterceptor());
        inv.invoke();
        AuditKit.record("order.batch", "   ");

        Assert.assertEquals(2, sink.count());
        Assert.assertNull("注解空白 desc 归一为 null", sink.events().get(0).getDesc());
        Assert.assertNull("手动空白 desc 归一为 null", sink.events().get(1).getDesc());
    }

    /**
     * 同一动作经注解与手动路径采集：字段集合、类型与除耗时 / 事件号 / 时刻外取值一致。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void annotationAndManualPathsShareShapeAndValues() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin().setActorSupplier(new ConstantSupplier("u-1"))
                .setTraceIdSupplier(new ConstantSupplier("trace-1"))
                .setTenantIdSupplier(new ConstantSupplier("T-01")), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "done", new Object[]{"o-1"},
                new AuditInterceptor());
        inv.invoke();
        AuditKit.record("order.done", "");

        AuditEvent annotation = sink.events().get(0);
        AuditEvent manual = sink.events().get(1);
        Assert.assertSame(annotation.getClass(), manual.getClass());
        Assert.assertEquals(annotation.getActionCode(), manual.getActionCode());
        Assert.assertEquals(annotation.getActionType(), manual.getActionType());
        Assert.assertEquals(annotation.getModule(), manual.getModule());
        Assert.assertEquals(annotation.getDesc(), manual.getDesc());
        Assert.assertEquals(annotation.getActorId(), manual.getActorId());
        Assert.assertEquals(annotation.getActorName(), manual.getActorName());
        Assert.assertEquals(annotation.getTarget(), manual.getTarget());
        Assert.assertEquals(annotation.getInSummary(), manual.getInSummary());
        Assert.assertEquals(annotation.getOutSummary(), manual.getOutSummary());
        Assert.assertEquals(annotation.getResult(), manual.getResult());
        Assert.assertEquals(annotation.getErrorCode(), manual.getErrorCode());
        Assert.assertEquals(annotation.getErrorMessage(), manual.getErrorMessage());
        Assert.assertEquals(annotation.getTraceId(), manual.getTraceId());
        Assert.assertEquals(annotation.getTenantId(), manual.getTenantId());
        Assert.assertEquals(annotation.getTerminal(), manual.getTerminal());
        Assert.assertEquals(annotation.getAccess(), manual.getAccess());
        Assert.assertEquals(annotation.getServerInstance(), manual.getServerInstance());
        Assert.assertEquals(annotation.getExtensions(), manual.getExtensions());
        Assert.assertEquals("手动埋点耗时恒 0", 0L, manual.getElapsedMillis());
    }

    /**
     * 4 线程各采集 25 次：收齐 100 条事件，事件号去重后恰为 100。
     *
     * @throws Exception 并发执行失败
     */
    @Test
    public void concurrentCollectionYieldsUniqueEventIds() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        final int threads = 4;
        final int perThread = 25;
        final CountDownLatch ready = new CountDownLatch(threads);
        final CountDownLatch go = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < threads; i++) {
                pool.execute(new Runnable() {
                    /**
                     * 并发执行采集。
                     */
                    @Override
                    public void run() {
                        ready.countDown();
                        try {
                            go.await();
                            for (int j = 0; j < perThread; j++) {
                                Invocation inv = AuditTestUtil.invocation(Service.class, "done",
                                        new Object[]{"o-" + j}, new AuditInterceptor());
                                inv.invoke();
                            }
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        } finally {
                            done.countDown();
                        }
                    }
                });
            }
            Assert.assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();
            Assert.assertTrue("采集应在 10 秒内完成", done.await(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        Assert.assertEquals(threads * perThread, sink.count());
        Set<String> ids = new HashSet<String>();
        for (int i = 0; i < sink.events().size(); i++) {
            ids.add(sink.events().get(i).getEventId());
        }
        Assert.assertEquals("事件号去重后应恰为 100", threads * perThread, ids.size());
    }

    /**
     * 落点与业务方法同线程、同步恰调用 1 次，不攒批、不重试、不异步派发。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void sinkRunsOnBusinessThreadSynchronouslyOnce() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "done", new Object[]{"o-1"},
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("恰调用 1 次", 1, sink.count());
        Assert.assertEquals("交付发生在业务线程", Thread.currentThread().getName(),
                sink.threads().get(0));
    }

    /**
     * 落点每次抛异常：{@code accept} 仅被调用 1 次、无重试无死信，事件仍被交付、恰记一条 WARN。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void failingSinkIsCalledExactlyOnceWithoutRetry() throws Exception {
        CountingSink sink = new CountingSink(new IllegalStateException("sink-down"));
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "done", new Object[]{"o-1"},
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("落点恰被调用 1 次", 1, sink.count());
        Assert.assertEquals("落点异常被吞掉，业务返回值不变", "done-o-1", inv.getReturnValue());
        Assert.assertEquals("恰记一条 WARN", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 运行期切换落点：消费方注册委托落点，把当前目标从 A 换到 B，两段事件分别进入 A、B，业务代码零改动。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void delegatingSinkSwitchRoutesEventsWithoutTouchingBusinessCode() throws Exception {
        final CountingSink sinkA = new CountingSink();
        final CountingSink sinkB = new CountingSink();
        final AuditSink[] delegate = {sinkA};
        AuditSink delegating = new AuditSink() {
            /**
             * 转交给当前委托落点。
             *
             * @param event 事件
             */
            @Override
            public void accept(AuditEvent event) {
                delegate[0].accept(event);
            }
        };
        AuditTestUtil.start(new AuditPlugin(), delegating);

        for (int i = 0; i < 3; i++) {
            AuditTestUtil.invocation(Service.class, "done", new Object[]{"a-" + i},
                    new AuditInterceptor()).invoke();
        }
        delegate[0] = sinkB;
        for (int i = 0; i < 2; i++) {
            AuditTestUtil.invocation(Service.class, "done", new Object[]{"b-" + i},
                    new AuditInterceptor()).invoke();
        }

        Assert.assertEquals("切换前 3 条全进 A", 3, sinkA.count());
        Assert.assertEquals("切换后 2 条全进 B", 2, sinkB.count());
        for (int i = 0; i < sinkA.events().size(); i++) {
            Assert.assertEquals("order.done", sinkA.events().get(i).getActionCode());
        }
        for (int i = 0; i < sinkB.events().size(); i++) {
            Assert.assertEquals("order.done", sinkB.events().get(i).getActionCode());
        }
    }

    /**
     * {@code toString()} 含全部要素标识且不含入参原文。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void toStringCarriesIdentifiersAndNoArgumentText() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin().setTenantIdSupplier(new ConstantSupplier("T-01")), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "secret", new Object[]{"SECRET-XYZ"},
                new AuditInterceptor());
        inv.invoke();

        AuditEvent event = sink.first();
        Assert.assertNotNull(event);
        Assert.assertNull("默认不记录入参", event.getInSummary());
        String text = event.toString();
        Assert.assertTrue("toString 应含事件号", text.contains(event.getEventId()));
        Assert.assertTrue("toString 应含动作码", text.contains("order.secret"));
        Assert.assertTrue("toString 应含租户段", text.contains("tenantId=T-01"));
        Assert.assertTrue("toString 应含结果段", text.contains("result=SUCCESS"));
        Assert.assertFalse("toString 不得出现入参原文", text.contains("SECRET-XYZ"));
    }

    /**
     * 恒返回固定字符串的取值器。
     */
    static final class ConstantSupplier implements Supplier<String> {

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
