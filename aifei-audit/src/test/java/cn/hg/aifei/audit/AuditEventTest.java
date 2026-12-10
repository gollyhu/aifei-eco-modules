/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.hg.aifei.audit.aifei.AuditInterceptor;
import cn.hg.aifei.audit.internal.AuditHolder;
import cn.hg.aifei.audit.support.AuditTestSupport;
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

    @BeforeClass
    public static void setUpClass() {
        previous = RecordingLogFactory.install();
    }

    @AfterClass
    public static void tearDownClass() {
        RecordingLogFactory.restore(previous);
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

    @Test
    public void eventExposesAllFieldsThroughGroups() {
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("tenant", "T-01");
        AuditEvent.Identity identity = new AuditEvent.Identity("id-1", 1700000000000L, "trace-1");
        AuditEvent.Actor actor = new AuditEvent.Actor("alice", "Alice");
        AuditEvent.ActionInfo actionInfo = new AuditEvent.ActionInfo("order.cancel",
                AuditEvent.ActionType.DELETE, "demo", "取消订单", "order-9");
        AuditEvent.Source source = new AuditEvent.Source(
                new AuditEvent.Terminal("127.0.0.1", "Chrome", "131.0", "Windows 11",
                        "demo-device", "1.0.0", "aifei-audit-demo"),
                new AuditEvent.Access(AuditEvent.Channel.WEB_CONSOLE, "/audit/demo"),
                "audit-demo-01");
        AuditEvent.Outcome outcome = new AuditEvent.Outcome(AuditEvent.Result.FAILURE,
                "java.lang.IllegalStateException", "boom", 7L);
        AuditEvent.Params params = new AuditEvent.Params("#0=<masked>", "#0=cancelled");
        AuditEvent event = new AuditEvent(identity, actor, actionInfo, source, outcome, params,
                extensions);

        Assert.assertEquals("id-1", event.getEventId());
        Assert.assertEquals(1700000000000L, event.getOccurredAt());
        Assert.assertEquals("order.cancel", event.getAction());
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
        Assert.assertEquals("T-01", event.getExtensions().get("tenant"));
    }

    /**
     * 20 个字段取互不相同的值：扁平 getter 与分组 getter 逐项一致，证明委托无错序。
     */
    @Test
    public void flatGettersDelegateToGroups() {
        AuditEvent.Identity identity = new AuditEvent.Identity("evt-delegate-1", 1700000000123L,
                "trace-delegate-1");
        AuditEvent.Actor actor = new AuditEvent.Actor("actor-7", "Actor Seven");
        AuditEvent.ActionInfo actionInfo = new AuditEvent.ActionInfo("action-code-9",
                AuditEvent.ActionType.REVOKE, "module-3", "desc-4", "target-5");
        AuditEvent.Source source = new AuditEvent.Source(
                new AuditEvent.Terminal("ip-1", "browser-2", "browserVersion-3", "os-4",
                        "deviceId-5", "appVersion-6", "userAgent-7"),
                new AuditEvent.Access(AuditEvent.Channel.SCHEDULER, "entry-8"), "instance-6");
        AuditEvent.Outcome outcome = new AuditEvent.Outcome(AuditEvent.Result.FAILURE, "errorCode-1",
                "errorMessage-2", 4242L);
        AuditEvent.Params params = new AuditEvent.Params("inSummary-1", "outSummary-2");
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("extKey-1", "extValue-1");
        AuditEvent event = new AuditEvent(identity, actor, actionInfo, source, outcome, params,
                extensions);

        Assert.assertNotNull("identity 分组不得为 null", event.getIdentity());
        Assert.assertNotNull("actor 分组不得为 null", event.getActor());
        Assert.assertNotNull("actionInfo 分组不得为 null", event.getActionInfo());
        Assert.assertNotNull("source 分组不得为 null", event.getSource());
        Assert.assertNotNull("outcome 分组不得为 null", event.getOutcome());
        Assert.assertNotNull("params 分组不得为 null", event.getParams());

        Assert.assertEquals(event.getIdentity().getEventId(), event.getEventId());
        Assert.assertEquals(event.getIdentity().getOccurredAt(), event.getOccurredAt());
        Assert.assertEquals(event.getIdentity().getTraceId(), event.getTraceId());
        Assert.assertEquals(event.getActor().getActorId(), event.getActorId());
        Assert.assertEquals(event.getActor().getActorName(), event.getActorName());
        Assert.assertEquals(event.getActionInfo().getAction(), event.getAction());
        Assert.assertEquals(event.getActionInfo().getActionType(), event.getActionType());
        Assert.assertEquals(event.getActionInfo().getModule(), event.getModule());
        Assert.assertEquals(event.getActionInfo().getDesc(), event.getDesc());
        Assert.assertEquals(event.getActionInfo().getTarget(), event.getTarget());
        Assert.assertEquals(event.getSource().getTerminal(), event.getTerminal());
        Assert.assertEquals(event.getSource().getAccess(), event.getAccess());
        Assert.assertEquals(event.getSource().getServerInstance(), event.getServerInstance());
        Assert.assertEquals(event.getOutcome().getResult(), event.getResult());
        Assert.assertEquals(event.getOutcome().getErrorCode(), event.getErrorCode());
        Assert.assertEquals(event.getOutcome().getErrorMessage(), event.getErrorMessage());
        Assert.assertEquals(event.getOutcome().getElapsedMillis(), event.getElapsedMillis());
        Assert.assertEquals(event.getParams().getInSummary(), event.getInSummary());
        Assert.assertEquals(event.getParams().getOutSummary(), event.getOutSummary());
        Assert.assertEquals("extValue-1", event.getExtensions().get("extKey-1"));

        String text = event.toString();
        Assert.assertTrue("toString 应含入参摘要段: " + text, text.contains("inSummary=inSummary-1"));
        Assert.assertFalse("toString 不得渲染分组段: " + text, text.contains("Identity{"));
    }

    @Test
    public void eventIsImmutable() throws Exception {
        AuditEvent event = new AuditEvent(new AuditEvent.Identity("id-2", 1L, null),
                new AuditEvent.Actor(null, null),
                new AuditEvent.ActionInfo("a", AuditEvent.ActionType.OTHER, null, null, null),
                new AuditEvent.Source(null, null, null),
                new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 0L),
                new AuditEvent.Params(null, null), null);

        Field[] fields = AuditEvent.class.getDeclaredFields();
        Assert.assertEquals("字段数应为 7", 7, fields.length);
        for (int i = 0; i < fields.length; i++) {
            Assert.assertTrue("字段必须 final: " + fields[i].getName(), Modifier.isFinal(fields[i].getModifiers()));
        }

        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            String name = methods[i].getName();
            boolean setter = name.startsWith("set") && methods[i].getParameterTypes().length == 1;
            Assert.assertFalse("不得存在 setter: " + name, setter);
        }

        Field actionInfo = AuditEvent.class.getDeclaredField("actionInfo");
        boolean blocked;
        try {
            actionInfo.set(event, new AuditEvent.ActionInfo("tampered",
                    AuditEvent.ActionType.OTHER, null, null, null));
            blocked = false;
        } catch (IllegalAccessException e) {
            blocked = true;
        }
        Assert.assertTrue("反射置值应抛异常（无 setter、字段不可写）", blocked);
    }

    /**
     * 6 个分组对象任一为 {@code null} 即拒绝构造，消息含分组字段名。
     */
    @Test
    public void nullGroupIsRejected() {
        AuditEvent.Identity identity = new AuditEvent.Identity("id-3", 1L, null);
        AuditEvent.Actor actor = new AuditEvent.Actor(null, null);
        AuditEvent.ActionInfo actionInfo = new AuditEvent.ActionInfo("a",
                AuditEvent.ActionType.OTHER, null, null, null);
        AuditEvent.Source source = new AuditEvent.Source(null, null, null);
        AuditEvent.Outcome outcome = new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null,
                0L);
        AuditEvent.Params params = new AuditEvent.Params(null, null);

        assertRejected(null, actor, actionInfo, source, outcome, params, "identity");
        assertRejected(identity, null, actionInfo, source, outcome, params, "actor");
        assertRejected(identity, actor, null, source, outcome, params, "actionInfo");
        assertRejected(identity, actor, actionInfo, null, outcome, params, "source");
        assertRejected(identity, actor, actionInfo, source, null, params, "outcome");
        assertRejected(identity, actor, actionInfo, source, outcome, null, "params");
    }

    private static void assertRejected(AuditEvent.Identity identity, AuditEvent.Actor actor,
                                       AuditEvent.ActionInfo actionInfo, AuditEvent.Source source,
                                       AuditEvent.Outcome outcome, AuditEvent.Params params,
                                       String group) {
        try {
            new AuditEvent(identity, actor, actionInfo, source, outcome, params, null);
            Assert.fail(group + " 为 null 时应抛 IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(group + " 不能为 null", expected.getMessage());
        }
    }

    @Test
    public void eventIdsAreUniqueUnderConcurrentCollection() throws Exception {
        final CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        final int threads = 4;
        final int perThread = 25;
        final CountDownLatch ready = new CountDownLatch(threads);
        final CountDownLatch go = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < threads; i++) {
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        ready.countDown();
                        try {
                            go.await();
                            for (int j = 0; j < perThread; j++) {
                                Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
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
            AuditHolder.clear();
        }

        List<AuditEvent> events = sink.events();
        Assert.assertEquals(threads * perThread, events.size());
        Set<String> ids = new HashSet<String>();
        for (int i = 0; i < events.size(); i++) {
            ids.add(events.get(i).getEventId());
        }
        Assert.assertEquals("100 次采集事件号去重后应恰为 100", threads * perThread, ids.size());
    }

    @Test
    public void toStringCarriesIdentifiersAndNoArgumentText() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));
        try {
            Invocation inv = AuditTestSupport.invocation(Service.class, "cancel",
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
            AuditHolder.clear();
        }
    }
}
