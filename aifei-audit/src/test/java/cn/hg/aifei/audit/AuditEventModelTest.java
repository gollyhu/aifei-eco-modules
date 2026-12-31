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
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 21 字段事件模型契约用例：唯一 7 参分类构造、字段与访问器签名锁定、只读值对象、租户落位、
 * toString 呈现、必填校验、扩展不可变性与并发采集事件号唯一。
 */
public class AuditEventModelTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private static final Path MAIN = Paths.get("").toAbsolutePath().resolve("src/main/java");

    /**
     * 契约字段顺序（21 个要素平铺，含租户一等字段）：只允许在其后追加。
     */
    private static final List<String> FIELD_ORDER = Arrays.asList(
            "eventId", "occurredAt", "action", "actionType", "module", "desc", "actorId",
            "actorName", "target", "inSummary", "outSummary", "result", "errorCode", "errorMessage",
            "elapsedMillis", "traceId", "tenantId", "terminal", "access", "serverInstance",
            "extensions");

    /**
     * 与字段顺序一一对应的 21 个访问器名称（不带 {@code get} 前缀；{@code action} 字段的访问器为
     * {@code actionCode}）。
     */
    private static final List<String> ACCESSOR_ORDER = Arrays.asList(
            "eventId", "occurredAt", "actionCode", "actionType", "module", "desc", "actorId",
            "actorName", "target", "inSummary", "outSummary", "result", "errorCode", "errorMessage",
            "elapsedMillis", "traceId", "tenantId", "terminal", "access", "serverInstance",
            "extensions");

    /**
     * 与 21 个访问器一一对应的返回类型。
     */
    private static final Class<?>[] ACCESSOR_TYPES = {String.class, long.class, String.class,
            AuditEvent.ActionType.class, String.class, String.class, String.class, String.class,
            String.class, String.class, String.class, AuditEvent.Result.class, String.class,
            String.class, long.class, String.class, String.class, AuditEvent.Terminal.class,
            AuditEvent.Access.class, String.class, Map.class};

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
     * 唯一 7 参分类构造器、21 个字段声明顺序、21 个扁平访问器及其返回类型、无 get 前缀方法 /
     * setter / 分组访问器、嵌套类型恰 11 个。
     *
     * @throws Exception 反射取构造器 / 字段 / 方法失败
     */
    @Test
    public void constructorIsSingleSevenParameterClassified() throws Exception {
        Constructor<?>[] constructors = AuditEvent.class.getDeclaredConstructors();
        Assert.assertEquals("事件应恰有一个构造器", 1, constructors.length);
        Assert.assertTrue("构造器必须 public", Modifier.isPublic(constructors[0].getModifiers()));
        Class<?>[] expectedParams = {AuditEvent.Identity.class, AuditEvent.Actor.class,
                AuditEvent.ActionInfo.class, AuditEvent.Source.class, AuditEvent.Outcome.class,
                AuditEvent.Params.class, Map.class};
        Assert.assertArrayEquals("构造器参数必须为 6 个分类值对象 + 扩展 map", expectedParams,
                constructors[0].getParameterTypes());

        Field[] fields = AuditEvent.class.getDeclaredFields();
        Assert.assertEquals("事件字段数应为 21", FIELD_ORDER.size(), fields.length);
        List<String> fieldNames = new ArrayList<String>();
        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            Assert.assertTrue("字段必须 private final 且非静态: " + field.getName(),
                    Modifier.isPrivate(field.getModifiers())
                            && Modifier.isFinal(field.getModifiers())
                            && !Modifier.isStatic(field.getModifiers()));
            fieldNames.add(field.getName());
        }
        Assert.assertEquals("字段声明顺序必须与契约顺序一致", FIELD_ORDER, fieldNames);

        int accessorCount = 0;
        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            Assert.assertFalse("不得存在 setter: " + method.getName(),
                    method.getName().startsWith("set") && method.getParameterTypes().length == 1);
            Assert.assertFalse("访问器不得带 get 前缀: " + method.getName(),
                    method.getName().startsWith("get") && method.getParameterTypes().length == 0
                            && !Modifier.isStatic(method.getModifiers()));
            if (ACCESSOR_ORDER.contains(method.getName())
                    && method.getParameterTypes().length == 0
                    && !Modifier.isStatic(method.getModifiers())) {
                accessorCount++;
            }
        }
        Assert.assertEquals("扁平访问器应恰为 21 个", ACCESSOR_ORDER.size(), accessorCount);
        for (int i = 0; i < ACCESSOR_ORDER.size(); i++) {
            Method method = AuditEvent.class.getMethod(ACCESSOR_ORDER.get(i));
            Assert.assertEquals("扁平访问器不得有参数: " + ACCESSOR_ORDER.get(i), 0,
                    method.getParameterTypes().length);
            Assert.assertEquals("扁平访问器返回类型不得变: " + ACCESSOR_ORDER.get(i),
                    ACCESSOR_TYPES[i], method.getReturnType());
            Assert.assertFalse("扁平访问器不得为静态: " + ACCESSOR_ORDER.get(i),
                    Modifier.isStatic(method.getModifiers()));
        }

        String[] absent = {"getArgsSummary", "getIdentity", "getActor", "getActionInfo",
                "getSource", "getOutcome", "getParams", "getAction", "getEventId", "getOccurredAt",
                "getActionCode", "getActionType", "getModule", "getDesc", "getActorId",
                "getActorName", "getTarget", "getInSummary", "getOutSummary", "getResult",
                "getErrorCode", "getErrorMessage", "getElapsedMillis", "getTraceId",
                "getTenantId", "getTerminal", "getAccess", "getServerInstance", "getExtensions",
                "action"};
        for (int i = 0; i < absent.length; i++) {
            try {
                AuditEvent.class.getMethod(absent[i]);
                Assert.fail("不得存在该访问器: " + absent[i]);
            } catch (NoSuchMethodException expected) {
                // 期望路径：访问器已删除
            }
        }

        List<String> nestedNames = new ArrayList<String>();
        Class<?>[] nested = AuditEvent.class.getDeclaredClasses();
        for (int i = 0; i < nested.length; i++) {
            nestedNames.add(nested[i].getSimpleName());
        }
        List<String> expectedNested = new ArrayList<String>(Arrays.asList("Result", "ActionType",
                "Channel", "Terminal", "Access", "Identity", "Actor", "ActionInfo", "Source",
                "Outcome", "Params"));
        Collections.sort(nestedNames);
        Collections.sort(expectedNested);
        Assert.assertEquals("嵌套类型应精确为 11 个（3 枚举 + 2 既有值对象 + 6 分类值对象）",
                expectedNested, nestedNames);
    }

    /**
     * 不开放访问权时反射置值一律被拒，事件内容不变。
     */
    @Test
    public void reflectionCannotWriteAnyField() {
        AuditEvent event = fullEvent();
        Field[] fields = AuditEvent.class.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            boolean blocked;
            try {
                field.set(event, replacement(field.getType()));
                blocked = false;
            } catch (IllegalAccessException e) {
                blocked = true;
            } catch (RuntimeException e) {
                blocked = true;
            }
            Assert.assertTrue("反射置值应抛异常（无访问权）: " + field.getName(), blocked);
        }
        Assert.assertEquals("反射尝试不得改变事件内容", "order.cancel", event.actionCode());
    }

    /**
     * 21 个要素取互不相同的值：每个访问器返回对应要素，不串位；终端与入口按引用持有。
     */
    @Test
    public void flatAccessorsExposeEachOfTwentyOneElements() {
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

        Assert.assertEquals("evt-delegate-1", event.eventId());
        Assert.assertEquals(1700000000123L, event.occurredAt());
        Assert.assertEquals("action-code-9", event.actionCode());
        Assert.assertEquals(AuditEvent.ActionType.REVOKE, event.actionType());
        Assert.assertEquals("module-3", event.module());
        Assert.assertEquals("desc-4", event.desc());
        Assert.assertEquals("actor-7", event.actorId());
        Assert.assertEquals("Actor Seven", event.actorName());
        Assert.assertEquals("target-5", event.target());
        Assert.assertEquals("inSummary-1", event.inSummary());
        Assert.assertEquals("outSummary-2", event.outSummary());
        Assert.assertEquals(AuditEvent.Result.FAILURE, event.result());
        Assert.assertEquals("errorCode-1", event.errorCode());
        Assert.assertEquals("errorMessage-2", event.errorMessage());
        Assert.assertEquals(4242L, event.elapsedMillis());
        Assert.assertEquals("trace-delegate-1", event.traceId());
        Assert.assertEquals("tenant-10", event.tenantId());
        Assert.assertSame(terminal, event.terminal());
        Assert.assertEquals("ip-1", event.terminal().ip());
        Assert.assertEquals("browser-2", event.terminal().browser());
        Assert.assertEquals("browserVersion-3", event.terminal().browserVersion());
        Assert.assertEquals("os-4", event.terminal().os());
        Assert.assertEquals("deviceId-5", event.terminal().deviceId());
        Assert.assertEquals("appVersion-6", event.terminal().appVersion());
        Assert.assertEquals("userAgent-7", event.terminal().userAgent());
        Assert.assertSame(access, event.access());
        Assert.assertEquals(AuditEvent.Channel.SCHEDULER, event.access().channel());
        Assert.assertEquals("entry-8", event.access().entry());
        Assert.assertEquals("instance-6", event.serverInstance());
        Assert.assertEquals("extValue-1", event.extensions().get("extKey-1"));
        Assert.assertFalse("租户不写入扩展槽", event.extensions().containsKey("tenant"));

        String text = event.toString();
        Assert.assertTrue("toString 应含入参摘要段: " + text, text.contains("inSummary=inSummary-1"));
        Assert.assertTrue("toString 应含租户段: " + text, text.contains("tenantId=tenant-10"));
        Assert.assertFalse("toString 不得渲染分组段: " + text, text.contains("Identity{"));
    }

    /**
     * 客户端维度已彻底移除：无 {@code client} 字段 / 访问器 / supplier，主源码无残留，toString 无 client 段；
     * 正向对照为租户 supplier 仍在。
     *
     * @throws Exception 反射取方法失败
     * @throws IOException 读源码失败
     */
    @Test
    public void clientSurfaceIsCompletelyAbsent() throws Exception {
        try {
            AuditEvent.class.getDeclaredField("client");
            Assert.fail("事件类型不得再声明 client 字段");
        } catch (NoSuchFieldException expected) {
            // 期望路径：字段已删除
        }
        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Assert.assertFalse("不得存在 getClient: " + methods[i].getName(),
                    "getClient".equals(methods[i].getName()));
        }
        Method[] pluginMethods = AuditPlugin.class.getMethods();
        for (int i = 0; i < pluginMethods.length; i++) {
            Assert.assertFalse("装配入口不得保留客户端 supplier 注入点: " + pluginMethods[i].getName(),
                    "setClientSupplier".equals(pluginMethods[i].getName()));
        }
        try {
            AuditPlugin.class.getMethod("setTerminalSupplier", Supplier.class);
            Assert.fail("装配入口不得保留终端 supplier 注入点");
        } catch (NoSuchMethodException expected) {
            // 期望路径：终端维度已删除
        }
        Assert.assertNotNull("正向对照：租户注入点应存在",
                AuditPlugin.class.getMethod("setTenantIdSupplier", Supplier.class));

        String text = fullEvent().toString();
        Assert.assertFalse("toString 不得出现 client: " + text, text.contains("client"));
        Assert.assertTrue("toString 应含动作类型码", text.contains("actionType=DELETE"));
        Assert.assertTrue("toString 应含结果码", text.contains("result=SUCCESS"));
        Assert.assertTrue("toString 应含实例标识", text.contains("serverInstance=audit-node-01"));
        Assert.assertTrue("toString 应含租户字段", text.contains("tenantId=T-01"));
        Assert.assertTrue("toString 应含扩展内容", text.contains("orderNo=SO-9"));
        Assert.assertFalse("租户不得再写入扩展槽: " + text, text.contains("tenant=T-01"));

        Assert.assertTrue("扫描根应存在: " + MAIN, Files.isDirectory(MAIN));
        String[] forbidden = {"audit.client.enabled", "getClient", "setClientSupplier",
                "clientSupplier", "clientEnabled"};
        List<Path> files = javaFiles(MAIN);
        Assert.assertFalse("应扫描到主源码", files.isEmpty());
        for (int i = 0; i < files.size(); i++) {
            String source = new String(Files.readAllBytes(files.get(i)), UTF8);
            for (int j = 0; j < forbidden.length; j++) {
                Assert.assertFalse("主源码不得残留 " + forbidden[j] + ": " + files.get(i),
                        source.contains(forbidden[j]));
            }
        }
    }

    /**
     * 必填要素与 6 个分类分组非法即拒绝构造，消息逐字锁定；扩展 map 为 null 视同空 map。
     */
    @Test
    public void invalidRequiredElementsAreRejectedWithExactMessages() {
        assertRequiredRejected(null, "a", AuditEvent.ActionType.OTHER, AuditEvent.Result.SUCCESS,
                "eventId 不能为空白");
        assertRequiredRejected("   ", "a", AuditEvent.ActionType.OTHER, AuditEvent.Result.SUCCESS,
                "eventId 不能为空白");
        assertRequiredRejected("id-3", null, AuditEvent.ActionType.OTHER,
                AuditEvent.Result.SUCCESS, "action 不能为空白");
        assertRequiredRejected("id-3", "  ", AuditEvent.ActionType.OTHER,
                AuditEvent.Result.SUCCESS, "action 不能为空白");
        assertRequiredRejected("id-3", "a", null, AuditEvent.Result.SUCCESS,
                "actionType 不能为 null");
        assertRequiredRejected("id-3", "a", AuditEvent.ActionType.OTHER, null,
                "result 不能为 null");

        AuditEvent.Identity identity = new AuditEvent.Identity("evt-1", 1L, null, null);
        AuditEvent.Actor actor = new AuditEvent.Actor(null, null);
        AuditEvent.ActionInfo actionInfo = new AuditEvent.ActionInfo("a",
                AuditEvent.ActionType.OTHER, null, null, null);
        AuditEvent.Source source = new AuditEvent.Source(null, null, null);
        AuditEvent.Outcome outcome = new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null,
                0L);
        AuditEvent.Params params = new AuditEvent.Params(null, null);

        assertGroupRejected(null, actor, actionInfo, source, outcome, params, "identity 不能为 null");
        assertGroupRejected(identity, null, actionInfo, source, outcome, params, "actor 不能为 null");
        assertGroupRejected(identity, actor, null, source, outcome, params,
                "actionInfo 不能为 null");
        assertGroupRejected(identity, actor, actionInfo, null, outcome, params, "source 不能为 null");
        assertGroupRejected(identity, actor, actionInfo, source, null, params,
                "outcome 不能为 null");
        assertGroupRejected(identity, actor, actionInfo, source, outcome, null, "params 不能为 null");

        AuditEvent event = new AuditEvent(identity, actor, actionInfo, source, outcome, params,
                null);
        Assert.assertTrue("扩展为 null 时视同空 map", event.extensions().isEmpty());
    }

    /**
     * 租户标识只由 Identity 承载并经 tenantId() 读取，不写入扩展 map，也不做空白归一或非空校验。
     */
    @Test
    public void tenantIdLandsOnlyInAccessorAndNeverInExtensions() {
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("orderNo", "SO-9");
        AuditEvent withTenant = event("T-01", extensions);
        Assert.assertEquals("T-01", withTenant.tenantId());
        Assert.assertFalse("租户不得写入扩展 map", withTenant.extensions().containsKey("tenant"));
        Assert.assertEquals("SO-9", withTenant.extensions().get("orderNo"));

        AuditEvent withoutTenant = event(null, null);
        Assert.assertNull("未提供租户时为 null", withoutTenant.tenantId());
        Assert.assertTrue(withoutTenant.extensions().isEmpty());

        AuditEvent blankTenant = event("   ", null);
        Assert.assertEquals("租户不做空白归一", "   ", blankTenant.tenantId());
    }

    /**
     * toString() 逐项输出 21 个要素（traceId 之后为 tenantId 段），默认空扩展渲染为 {@code {}}。
     */
    @Test
    public void toStringRendersAllElementsInFixedOrder() {
        AuditEvent event = new AuditEvent(
                new AuditEvent.Identity("e1", 1L, null, "T-1"),
                new AuditEvent.Actor(null, null),
                new AuditEvent.ActionInfo("a", AuditEvent.ActionType.OTHER, null, null, null),
                new AuditEvent.Source(null, null, null),
                new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 0L),
                new AuditEvent.Params(null, null),
                null);
        String expected = "AuditEvent{eventId=e1, occurredAt=1, action=a, actionType=OTHER, "
                + "module=null, desc=null, actorId=null, actorName=null, target=null, "
                + "inSummary=null, outSummary=null, result=SUCCESS, errorCode=null, "
                + "errorMessage=null, elapsedMillis=0, traceId=null, tenantId=T-1, terminal=null, "
                + "access=null, serverInstance=null, extensions={}}";
        Assert.assertEquals("toString 输出顺序与格式不得变", expected, event.toString());
    }

    /**
     * 注解采集到的事件：默认不记入参摘要，toString 含事件号与动作码且不泄露入参原文。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void toStringOfCollectedEventCarriesIdsAndNoArgumentText() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);
        try {
            Invocation inv = AuditTestUtil.invocation(Service.class, "cancel",
                    new Object[]{"SECRET-XYZ"}, new AuditInterceptor());
            inv.invoke();
            AuditEvent event = sink.first();
            Assert.assertNotNull(event);
            Assert.assertNull("默认不记录入参", event.inSummary());
            String text = event.toString();
            Assert.assertTrue("toString 应含事件号", text.contains(event.eventId()));
            Assert.assertTrue("toString 应含动作码", text.contains("order.cancel"));
            Assert.assertFalse("toString 不得出现入参原文", text.contains("SECRET-XYZ"));
        } finally {
            AuditTestUtil.reset();
        }
    }

    /**
     * 6 个分类值对象与既有 Terminal / Access 全 final 字段、与字段同名且不带 {@code get} 前缀的只读访问器
     * （覆盖全部字段）、无 setter / Builder / 嵌套类型。
     *
     * @throws Exception 反射取类失败
     */
    @Test
    public void categoryValueObjectsAreReadOnly() throws Exception {
        String[] names = {"Identity", "Actor", "ActionInfo", "Source", "Outcome", "Params",
                "Terminal", "Access"};
        for (int i = 0; i < names.length; i++) {
            Class<?> type = Class.forName("cn.hg.aifei.audit.AuditEvent$" + names[i]);
            int modifiers = type.getModifiers();
            Assert.assertTrue("值对象必须 public static final: " + names[i],
                    Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers)
                            && Modifier.isFinal(modifiers));
            Assert.assertEquals("值对象不得有嵌套类型: " + names[i], 0,
                    type.getDeclaredClasses().length);

            Field[] fields = type.getDeclaredFields();
            Assert.assertTrue("值对象应有实例字段: " + names[i], fields.length > 0);
            for (int j = 0; j < fields.length; j++) {
                int fieldModifiers = fields[j].getModifiers();
                Assert.assertTrue("字段必须 private final 且非静态: " + names[i] + "."
                        + fields[j].getName(), Modifier.isPrivate(fieldModifiers)
                        && Modifier.isFinal(fieldModifiers) && !Modifier.isStatic(fieldModifiers));
            }

            Set<String> fieldNames = new HashSet<String>();
            for (int j = 0; j < fields.length; j++) {
                fieldNames.add(fields[j].getName());
            }

            Set<String> accessorNames = new HashSet<String>();
            Method[] methods = type.getDeclaredMethods();
            for (int j = 0; j < methods.length; j++) {
                String methodName = methods[j].getName();
                Assert.assertFalse("值对象不得有 setter: " + names[i] + "." + methodName,
                        methodName.startsWith("set") && methods[j].getParameterTypes().length == 1);
                Assert.assertFalse("值对象不得有 Builder: " + names[i] + "." + methodName,
                        "builder".equals(methodName));
                Assert.assertFalse("值对象访问器不得带 get 前缀: " + names[i] + "." + methodName,
                        methodName.startsWith("get"));
                Assert.assertTrue("值对象只允许与字段同名的只读访问器与 toString: " + names[i] + "."
                                + methodName,
                        "toString".equals(methodName) || fieldNames.contains(methodName));
                if (!"toString".equals(methodName)) {
                    Assert.assertTrue("值对象访问器必须 public: " + names[i] + "." + methodName,
                            Modifier.isPublic(methods[j].getModifiers()));
                    Assert.assertEquals("值对象访问器必须无参: " + names[i] + "." + methodName, 0,
                            methods[j].getParameterTypes().length);
                    accessorNames.add(methodName);
                }
            }
            Assert.assertEquals("值对象每个字段都应有同名访问器: " + names[i], fieldNames,
                    accessorNames);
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
            ids.add(events.get(i).eventId());
        }
        Assert.assertEquals("100 次采集事件号去重后应恰为 100", threads * perThread, ids.size());
    }

    /**
     * 外部修改原 map 不影响已构造事件（防御性拷贝）。
     */
    @Test
    public void mutatingSourceMapDoesNotAffectEvent() {
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("sourceSystem", "erp");
        source.put("orderNo", "SO-9");
        AuditEvent event = event("T-01", source);

        Assert.assertEquals("事件应只保留原 2 个条目", 2, event.extensions().size());
        source.put("sourceSystem", "crm");
        source.put("extra", "leaked");
        source.remove("orderNo");

        Assert.assertEquals("外部改值不得影响事件", "erp", event.extensions().get("sourceSystem"));
        Assert.assertEquals("外部追加键不得进入事件", 2, event.extensions().size());
        Assert.assertEquals("外部删除键不得影响事件", "SO-9",
                event.extensions().get("orderNo"));
        Assert.assertNull("外部追加键不得进入事件", event.extensions().get("extra"));
    }

    /**
     * 读取返回不可修改视图，写操作一律抛异常且事件内容不变。
     */
    @Test
    public void writeOperationsOnReturnedMapAreRejected() {
        Map<String, String> source = new HashMap<String, String>();
        source.put("sourceSystem", "erp");
        source.put("orderNo", "SO-9");
        AuditEvent event = event("T-01", source);
        Map<String, String> view = event.extensions();

        UnsupportedOperationException putFailure = null;
        try {
            view.put("sourceSystem", "crm");
        } catch (UnsupportedOperationException e) {
            putFailure = e;
        }
        Assert.assertNotNull("put 必须抛不支持操作异常", putFailure);

        UnsupportedOperationException removeFailure = null;
        try {
            view.remove("sourceSystem");
        } catch (UnsupportedOperationException e) {
            removeFailure = e;
        }
        Assert.assertNotNull("remove 必须抛不支持操作异常", removeFailure);

        UnsupportedOperationException clearFailure = null;
        try {
            view.clear();
        } catch (UnsupportedOperationException e) {
            clearFailure = e;
        }
        Assert.assertNotNull("clear 必须抛不支持操作异常", clearFailure);

        UnsupportedOperationException entryFailure = null;
        Iterator<Map.Entry<String, String>> iterator = view.entrySet().iterator();
        if (iterator.hasNext()) {
            try {
                iterator.next().setValue("tampered");
            } catch (UnsupportedOperationException e) {
                entryFailure = e;
            }
        }
        Assert.assertNotNull("条目视图不得可写（无活视图）", entryFailure);
        Assert.assertEquals("写尝试后事件内容不得改变", 2, event.extensions().size());
    }

    /**
     * 扩展表空值归一：null、空 map 与全空白条目均为空 map（非 null），空白键值条目丢弃并保留插入序。
     */
    @Test
    public void nullEmptyAndBlankExtensionsDegradeToEmptyMap() {
        AuditEvent nullEvent = event("T-01", null);
        AuditEvent emptyEvent = event("T-01", new LinkedHashMap<String, String>());
        Assert.assertNotNull("extensions 永不为 null", nullEvent.extensions());
        Assert.assertTrue("null 应视同空 map", nullEvent.extensions().isEmpty());
        Assert.assertTrue("空 map 仍为空 map", emptyEvent.extensions().isEmpty());
        Assert.assertTrue("toString 应渲染空扩展: " + nullEvent,
                nullEvent.toString().contains("extensions={}"));

        Map<String, String> allBlank = new LinkedHashMap<String, String>();
        allBlank.put(" ", "x");
        allBlank.put("y", "  ");
        Assert.assertTrue("全空白条目等价于未提供", event("T-01", allBlank).extensions().isEmpty());

        Map<String, String> mixed = new LinkedHashMap<String, String>();
        mixed.put("  ", "blank-key");
        mixed.put("blank-value", "   ");
        mixed.put(" ", " ");
        mixed.put(null, "null-key");
        mixed.put("null-value", null);
        mixed.put("b", "2");
        mixed.put("a", "1");
        Map<String, String> extensions = event("T-01", mixed).extensions();
        Assert.assertEquals("只应保留 b / a 两个条目", 2, extensions.size());
        Assert.assertEquals("2", extensions.get("b"));
        Assert.assertEquals("1", extensions.get("a"));
        Assert.assertFalse(extensions.containsKey("  "));
        Assert.assertFalse(extensions.containsKey("blank-value"));
        Assert.assertFalse(extensions.containsKey("null-value"));
        Iterator<String> keys = extensions.keySet().iterator();
        Assert.assertEquals("应保留插入序", "b", keys.next());
        Assert.assertEquals("应保留插入序", "a", keys.next());
    }

    /**
     * 全要素取值的事件，供反射与 toString 用例复用。
     *
     * @return 构造完成的事件
     */
    private static AuditEvent fullEvent() {
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("orderNo", "SO-9");
        AuditEvent.Terminal terminal = new AuditEvent.Terminal("10.0.0.7", "Chrome", "131.0",
                "Windows 11", "dev-abc", "2.3.1",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0");
        AuditEvent.Access access = new AuditEvent.Access(AuditEvent.Channel.OPEN_API,
                "/open/v1/orders/{id}");
        return new AuditEvent(
                new AuditEvent.Identity("evt-model-1", 1700000000000L, "trace-model-1", "T-01"),
                new AuditEvent.Actor("alice", "Alice"),
                new AuditEvent.ActionInfo("order.cancel", AuditEvent.ActionType.DELETE,
                        "demo-module", "取消订单", "order-9"),
                new AuditEvent.Source(terminal, access, "audit-node-01"),
                new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 7L),
                new AuditEvent.Params("#0=<masked>", "#0=cancelled"),
                extensions);
    }

    /**
     * 以给定租户与扩展表构造一份样例事件。
     *
     * @param tenantId   租户标识，可为 null
     * @param extensions 业务私有扩展，可为 null
     * @return 事件
     */
    private static AuditEvent event(String tenantId, Map<String, String> extensions) {
        return new AuditEvent(
                new AuditEvent.Identity("evt-ext-1", 1700000000000L, "trace-ext-1", tenantId),
                new AuditEvent.Actor("alice", "Alice"),
                new AuditEvent.ActionInfo("order.create", AuditEvent.ActionType.CREATE, "demo",
                        "创建订单", "order-9"),
                new AuditEvent.Source(null, null, "node-1"),
                new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 5L),
                new AuditEvent.Params(null, null),
                extensions);
    }

    /**
     * 以四个必填要素构造最小事件。
     *
     * @param eventId    事件号
     * @param action     动作码
     * @param actionType 动作类型
     * @param result     结果
     * @return 事件
     */
    private static AuditEvent required(String eventId, String action,
                                       AuditEvent.ActionType actionType, AuditEvent.Result result) {
        return new AuditEvent(
                new AuditEvent.Identity(eventId, 1L, null, null),
                new AuditEvent.Actor(null, null),
                new AuditEvent.ActionInfo(action, actionType, null, null, null),
                new AuditEvent.Source(null, null, null),
                new AuditEvent.Outcome(result, null, null, 0L),
                new AuditEvent.Params(null, null),
                null);
    }

    /**
     * 断言必填要素非法时抛出预期消息。
     *
     * @param eventId    事件号
     * @param action     动作码
     * @param actionType 动作类型
     * @param result     结果
     * @param message    预期消息
     */
    private static void assertRequiredRejected(String eventId, String action,
                                               AuditEvent.ActionType actionType,
                                               AuditEvent.Result result, String message) {
        try {
            required(eventId, action, actionType, result);
            Assert.fail("应抛 IllegalArgumentException: " + message);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(message, expected.getMessage());
        }
    }

    /**
     * 断言指定分类分组为 null 时抛出预期消息。
     *
     * @param identity   标识分组
     * @param actor      主体分组
     * @param actionInfo 动作分组
     * @param source     来源分组
     * @param outcome    结果分组
     * @param params     参数分组
     * @param message    预期消息
     */
    private static void assertGroupRejected(AuditEvent.Identity identity, AuditEvent.Actor actor,
                                            AuditEvent.ActionInfo actionInfo,
                                            AuditEvent.Source source,
                                            AuditEvent.Outcome outcome, AuditEvent.Params params,
                                            String message) {
        try {
            new AuditEvent(identity, actor, actionInfo, source, outcome, params, null);
            Assert.fail("应抛 IllegalArgumentException: " + message);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(message, expected.getMessage());
        }
    }

    /**
     * 按字段类型给出一个「不同值」，仅供反射写入尝试使用。
     *
     * @param type 字段类型
     * @return 替换值
     */
    private static Object replacement(Class<?> type) {
        if (type == String.class) {
            return "tampered";
        }
        if (type == long.class) {
            return Long.valueOf(99L);
        }
        if (type == AuditEvent.ActionType.class) {
            return AuditEvent.ActionType.OTHER;
        }
        if (type == AuditEvent.Result.class) {
            return AuditEvent.Result.FAILURE;
        }
        if (type == AuditEvent.Terminal.class) {
            return new AuditEvent.Terminal(null, null, null, null, null, null, null);
        }
        if (type == AuditEvent.Access.class) {
            return new AuditEvent.Access(AuditEvent.Channel.OTHER, null);
        }
        if (Map.class.isAssignableFrom(type)) {
            return new HashMap<String, String>();
        }
        return null;
    }

    /**
     * 列出目录下全部 {@code .java} 文件。
     *
     * @param root 扫描根
     * @return 全部 Java 源文件
     * @throws IOException 遍历失败
     */
    private static List<Path> javaFiles(Path root) throws IOException {
        final List<Path> files = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> files.add(path));
        }
        return files;
    }
}
