/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.hg.aifei.audit.support.AuditTestUtil;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 事件模型用例（toString 部分）。
 */
public class AuditEventTest {

    private static cn.aifei.log.LogFactory previous;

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
     * 被采集的业务对象。
     */
    public static class Service {

        /**
         * 被采集的取消订单方法。
         *
         * @param orderId 订单号
         * @return 取消结果
         */
        @Audit(action = "order.cancel", desc = "取消订单")
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }
    }

    /**
     * 21 个字段都能经扁平 getter 读取，取值与构造入参一致。
     */
    @Test
    public void eventExposesAllFieldsThroughFlatGetters() {
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("orderNo", "SO-9");
        AuditEvent.Terminal terminal = new AuditEvent.Terminal("127.0.0.1", "Chrome", "131.0",
                "Windows 11", "demo-device", "1.0.0", "aifei-audit-demo");
        AuditEvent.Access access = new AuditEvent.Access(AuditEvent.Channel.WEB_CONSOLE,
                "/audit/demo");
        AuditEvent event = new AuditEvent(
                new AuditEvent.Identity("id-1", 1700000000000L, "trace-1", "T-01"),
                new AuditEvent.Actor("alice", "Alice"),
                new AuditEvent.ActionInfo("order.cancel", AuditEvent.ActionType.DELETE, "demo",
                        "取消订单", "order-9"),
                new AuditEvent.Source(terminal, access, "audit-demo-01"),
                new AuditEvent.Outcome(AuditEvent.Result.FAILURE,
                        "java.lang.IllegalStateException", "boom", 7L),
                new AuditEvent.Params("#0=<masked>", "#0=cancelled"),
                extensions);

        Assert.assertEquals("id-1", event.getEventId());
        Assert.assertEquals(1700000000000L, event.getOccurredAt());
        Assert.assertEquals("order.cancel", event.getActionCode());
        Assert.assertEquals(AuditEvent.ActionType.DELETE, event.getActionType());
        Assert.assertEquals("demo", event.getModule());
        Assert.assertEquals("取消订单", event.getDesc());
        Assert.assertEquals("alice", event.getActorId());
        Assert.assertEquals("Alice", event.getActorName());
        Assert.assertEquals("order-9", event.getTarget());
        Assert.assertEquals("#0=<masked>", event.getInSummary());
        Assert.assertEquals("#0=cancelled", event.getOutSummary());
        Assert.assertTrue(event.getResult().isFailure());
        Assert.assertEquals("java.lang.IllegalStateException", event.getErrorCode());
        Assert.assertEquals("boom", event.getErrorMessage());
        Assert.assertEquals(7L, event.getElapsedMillis());
        Assert.assertEquals("trace-1", event.getTraceId());
        Assert.assertEquals("T-01", event.getTenantId());
        Assert.assertEquals("127.0.0.1", event.getTerminal().getIp());
        Assert.assertEquals("Chrome", event.getTerminal().getBrowser());
        Assert.assertEquals("131.0", event.getTerminal().getBrowserVersion());
        Assert.assertEquals("Windows 11", event.getTerminal().getOs());
        Assert.assertEquals("demo-device", event.getTerminal().getDeviceId());
        Assert.assertEquals("1.0.0", event.getTerminal().getAppVersion());
        Assert.assertEquals("aifei-audit-demo", event.getTerminal().getUserAgent());
        Assert.assertEquals(AuditEvent.Channel.WEB_CONSOLE, event.getAccess().getChannel());
        Assert.assertEquals("/audit/demo", event.getAccess().getEntry());
        Assert.assertEquals("audit-demo-01", event.getServerInstance());
        Assert.assertEquals("SO-9", event.getExtensions().get("orderNo"));
        Assert.assertFalse("租户不写入扩展槽", event.getExtensions().containsKey("tenant"));
    }

    /**
     * 21 个要素取互不相同的值：每个 getter 返回对应要素，不串位。
     */
    @Test
    public void flatGettersReturnEachElementIndependently() {
        AuditEvent.Terminal terminal = new AuditEvent.Terminal("ip-1", "browser-2",
                "browserVersion-3", "os-4", "deviceId-5", "appVersion-6", "userAgent-7");
        AuditEvent.Access access = new AuditEvent.Access(AuditEvent.Channel.SCHEDULER, "entry-8");
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("extKey-1", "extValue-1");
        AuditEvent event = new AuditEvent(
                new AuditEvent.Identity("evt-delegate-1", 1700000000123L, "trace-delegate-1",
                        "tenant-10"),
                new AuditEvent.Actor("actor-7", "Actor Seven"),
                new AuditEvent.ActionInfo("action-code-9", AuditEvent.ActionType.REVOKE,
                        "module-3", "desc-4", "target-5"),
                new AuditEvent.Source(terminal, access, "instance-6"),
                new AuditEvent.Outcome(AuditEvent.Result.FAILURE, "errorCode-1", "errorMessage-2",
                        4242L),
                new AuditEvent.Params("inSummary-1", "outSummary-2"),
                extensions);

        Assert.assertEquals("evt-delegate-1", event.getEventId());
        Assert.assertEquals(1700000000123L, event.getOccurredAt());
        Assert.assertEquals("action-code-9", event.getActionCode());
        Assert.assertEquals(AuditEvent.ActionType.REVOKE, event.getActionType());
        Assert.assertEquals("module-3", event.getModule());
        Assert.assertEquals("desc-4", event.getDesc());
        Assert.assertEquals("actor-7", event.getActorId());
        Assert.assertEquals("Actor Seven", event.getActorName());
        Assert.assertEquals("target-5", event.getTarget());
        Assert.assertEquals("inSummary-1", event.getInSummary());
        Assert.assertEquals("outSummary-2", event.getOutSummary());
        Assert.assertEquals(AuditEvent.Result.FAILURE, event.getResult());
        Assert.assertEquals("errorCode-1", event.getErrorCode());
        Assert.assertEquals("errorMessage-2", event.getErrorMessage());
        Assert.assertEquals(4242L, event.getElapsedMillis());
        Assert.assertEquals("trace-delegate-1", event.getTraceId());
        Assert.assertEquals("tenant-10", event.getTenantId());
        Assert.assertSame(terminal, event.getTerminal());
        Assert.assertSame(access, event.getAccess());
        Assert.assertEquals("instance-6", event.getServerInstance());
        Assert.assertEquals("extValue-1", event.getExtensions().get("extKey-1"));

        String text = event.toString();
        Assert.assertTrue("toString 应含入参摘要段: " + text, text.contains("inSummary=inSummary-1"));
        Assert.assertTrue("toString 应含租户段: " + text, text.contains("tenantId=tenant-10"));
        Assert.assertFalse("toString 不得渲染分组段: " + text, text.contains("Identity{"));
    }

    /**
     * 字段全 final 且无 setter，反射写入被拒。
     *
     * @throws Exception 反射失败
     */
    @Test
    public void eventIsImmutable() throws Exception {
        AuditEvent event = event("id-2", "a", AuditEvent.ActionType.OTHER,
                AuditEvent.Result.SUCCESS);

        Field[] fields = AuditEvent.class.getDeclaredFields();
        Assert.assertEquals("字段数应为 21", 21, fields.length);
        for (int i = 0; i < fields.length; i++) {
            Assert.assertTrue("字段必须 final: " + fields[i].getName(), Modifier.isFinal(fields[i].getModifiers()));
        }

        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            String name = methods[i].getName();
            boolean setter = name.startsWith("set") && methods[i].getParameterTypes().length == 1;
            Assert.assertFalse("不得存在 setter: " + name, setter);
        }

        Field action = AuditEvent.class.getDeclaredField("action");
        boolean blocked;
        try {
            action.set(event, "tampered");
            blocked = false;
        } catch (IllegalAccessException e) {
            blocked = true;
        }
        Assert.assertTrue("反射置值应抛异常（无 setter、字段不可写）", blocked);
        Assert.assertEquals("a", event.getActionCode());
    }

    /**
     * 必填要素非法即拒绝构造，消息逐字锁定。
     */
    @Test
    public void invalidRequiredElementsAreRejected() {
        assertRejected(null, "a", AuditEvent.ActionType.OTHER, AuditEvent.Result.SUCCESS,
                "eventId 不能为空白");
        assertRejected("   ", "a", AuditEvent.ActionType.OTHER, AuditEvent.Result.SUCCESS,
                "eventId 不能为空白");
        assertRejected("id-3", null, AuditEvent.ActionType.OTHER, AuditEvent.Result.SUCCESS,
                "action 不能为空白");
        assertRejected("id-3", "  ", AuditEvent.ActionType.OTHER, AuditEvent.Result.SUCCESS,
                "action 不能为空白");
        assertRejected("id-3", "a", null, AuditEvent.Result.SUCCESS, "actionType 不能为 null");
        assertRejected("id-3", "a", AuditEvent.ActionType.OTHER, null, "result 不能为 null");
    }

    private static AuditEvent event(String eventId, String action, AuditEvent.ActionType actionType,
                                    AuditEvent.Result result) {
        return new AuditEvent(
                new AuditEvent.Identity(eventId, 1L, null, null),
                new AuditEvent.Actor(null, null),
                new AuditEvent.ActionInfo(action, actionType, null, null, null),
                new AuditEvent.Source(null, null, null),
                new AuditEvent.Outcome(result, null, null, 0L),
                new AuditEvent.Params(null, null),
                null);
    }

    private static void assertRejected(String eventId, String action,
                                       AuditEvent.ActionType actionType, AuditEvent.Result result,
                                       String message) {
        try {
            event(eventId, action, actionType, result);
            Assert.fail("应抛 IllegalArgumentException: " + message);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(message, expected.getMessage());
        }
    }

    /**
     * 多线程并发采集时事件号互不重复。
     *
     * @throws Exception 并发调用失败
     */
    @Test
    public void eventIdsAreUniqueUnderConcurrentCollection() throws Exception {
        final CountingSink sink = new CountingSink();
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
                                Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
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
            AuditTestUtil.reset();
        }

        List<AuditEvent> events = sink.events();
        Assert.assertEquals(threads * perThread, events.size());
        Set<String> ids = new HashSet<String>();
        for (int i = 0; i < events.size(); i++) {
            ids.add(events.get(i).getEventId());
        }
        Assert.assertEquals("100 次采集事件号去重后应恰为 100", threads * perThread, ids.size());
    }

    /**
     * toString 含标识信息且不泄露入参原文。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void toStringCarriesIdentifiersAndNoArgumentText() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);
        try {
            Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
                    new Object[]{"SECRET-XYZ"}, new AuditInterceptor());
            inv.invoke();
            AuditEvent event = sink.first();
            Assert.assertNotNull(event);
            Assert.assertNull("默认不记录入参", event.getInSummary());
            String text = event.toString();
            Assert.assertTrue("toString 应含事件号", text.contains(event.getEventId()));
            Assert.assertTrue("toString 应含动作码", text.contains("order.cancel"));
            Assert.assertFalse("toString 不得出现入参原文", text.contains("SECRET-XYZ"));
        } finally {
            AuditTestUtil.reset();
        }
    }
}
