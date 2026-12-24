/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 21 字段事件模型契约用例：字段集合 / 声明顺序 / 不可变性 / 无分组访问器 / 无 {@code client} 残留。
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
     * 与字段顺序一一对应的 21 个 getter 名称（{@code action} 字段的 getter 为 {@code getActionCode}）。
     */
    private static final List<String> GETTER_ORDER = Arrays.asList(
            "getEventId", "getOccurredAt", "getActionCode", "getActionType", "getModule", "getDesc",
            "getActorId", "getActorName", "getTarget", "getInSummary", "getOutSummary", "getResult",
            "getErrorCode", "getErrorMessage", "getElapsedMillis", "getTraceId", "getTenantId",
            "getTerminal", "getAccess", "getServerInstance", "getExtensions");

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
     * 全要素取值的事件，供 toString / 反射用例复用。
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
     * 事件类型既无 {@code client} 字段，也无 {@code getClient}；装配入口无客户端 supplier。
     *
     * @throws Exception 反射取方法失败
     */
    @Test
    public void clientSurfaceIsCompletelyRemoved() throws Exception {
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
    }

    /**
     * {@code toString()} 不含 {@code client=} 段，且 21 个要素段（含租户一等字段）仍逐项可见。
     */
    @Test
    public void toStringCarriesNoClientSegment() {
        AuditEvent event = fullEvent();
        String text = event.toString();
        Assert.assertFalse("toString 不得出现 client= 段: " + text, text.contains("client="));
        Assert.assertFalse("toString 段名不得以 client 命名: " + text, text.contains("client"));
        Assert.assertTrue("toString 应含动作类型码", text.contains("actionType=DELETE"));
        Assert.assertTrue("toString 应含结果码", text.contains("result=SUCCESS"));
        Assert.assertTrue("toString 应含实例标识", text.contains("serverInstance=audit-node-01"));
        Assert.assertTrue("toString 应含租户字段", text.contains("tenantId=T-01"));
        Assert.assertTrue("toString 应含扩展内容", text.contains("orderNo=SO-9"));
        Assert.assertFalse("租户不得再写入扩展槽: " + text, text.contains("tenant=T-01"));
    }

    /**
     * 字段恰 21 个、getter 恰 21 个（一一对应），字段与声明顺序逐项对应。
     */
    @Test
    public void fieldsAndGettersAreExactlyTwentyOneInDeclarationOrder() throws Exception {
        Field[] fields = AuditEvent.class.getDeclaredFields();
        Assert.assertEquals("事件字段数应为 21", FIELD_ORDER.size(), fields.length);

        List<String> names = new ArrayList<String>();
        for (int i = 0; i < fields.length; i++) {
            names.add(fields[i].getName());
        }
        Assert.assertEquals("字段声明顺序必须与契约顺序一致", FIELD_ORDER, names);

        int getterCount = 0;
        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            if (method.getName().startsWith("get") && method.getParameterTypes().length == 0
                    && !Modifier.isStatic(method.getModifiers())) {
                getterCount++;
            }
        }
        Assert.assertEquals("getter 应恰为 21 个", GETTER_ORDER.size(), getterCount);

        for (int i = 0; i < GETTER_ORDER.size(); i++) {
            String getter = GETTER_ORDER.get(i);
            Method method = AuditEvent.class.getMethod(getter);
            Assert.assertEquals("getter 不得有参数: " + getter, 0, method.getParameterTypes().length);
            Assert.assertNotSame("getter 不得返回 void: " + getter, Void.TYPE, method.getReturnType());
        }
    }

    /**
     * 21 个 getter 的名字、参数个数、返回类型逐项锁定，{@code getArgsSummary} 已不存在。
     */
    @Test
    public void flatGetterSignaturesAreLocked() throws Exception {
        String[] names = {"getEventId", "getOccurredAt", "getActionCode", "getActionType", "getModule",
                "getDesc", "getActorId", "getActorName", "getTarget", "getInSummary",
                "getOutSummary", "getResult", "getErrorCode", "getErrorMessage",
                "getElapsedMillis", "getTraceId", "getTenantId", "getTerminal", "getAccess",
                "getServerInstance", "getExtensions"};
        Class<?>[] returns = {String.class, long.class, String.class,
                AuditEvent.ActionType.class, String.class, String.class, String.class, String.class,
                String.class, String.class, String.class, AuditEvent.Result.class, String.class,
                String.class, long.class, String.class, String.class, AuditEvent.Terminal.class,
                AuditEvent.Access.class, String.class, Map.class};

        Assert.assertEquals("扁平 getter 清单应恰为 21 项", 21, names.length);
        Assert.assertEquals("返回类型清单应与 getter 清单等长", names.length, returns.length);
        for (int i = 0; i < names.length; i++) {
            Method method = AuditEvent.class.getMethod(names[i]);
            Assert.assertEquals("扁平 getter 不得有参数: " + names[i], 0,
                    method.getParameterTypes().length);
            Assert.assertEquals("扁平 getter 返回类型不得变: " + names[i], returns[i],
                    method.getReturnType());
            Assert.assertFalse("扁平 getter 不得为静态: " + names[i],
                    Modifier.isStatic(method.getModifiers()));
        }

        try {
            AuditEvent.class.getMethod("getArgsSummary");
            Assert.fail("getArgsSummary 必须已删除");
        } catch (NoSuchMethodException expected) {
            // 期望路径：旧 getter 已删除
        }
    }

    /**
     * 21 个字段全 {@code final}，且不存在 setter。
     */
    @Test
    public void everyFieldIsFinalAndNoSetterExists() {
        Field[] fields = AuditEvent.class.getDeclaredFields();
        Assert.assertEquals(21, fields.length);
        for (int i = 0; i < fields.length; i++) {
            Assert.assertTrue("字段必须 final: " + fields[i].getName(),
                    Modifier.isFinal(fields[i].getModifiers()));
            Assert.assertFalse("字段不得 static: " + fields[i].getName(),
                    Modifier.isStatic(fields[i].getModifiers()));
        }

        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            boolean setter = method.getName().startsWith("set");
            Assert.assertFalse("不得存在 setter: " + method.getName(), setter);
        }
    }

    /**
     * 不开放访问权时反射置值一律被拒；不可变性由「20 字段全 final + 无 setter」共同保证。
     *
     * <p>注意：{@code Field#setAccessible(true)} 对非静态 final 字段可绕过 final 检查（JDK 语义），
     * 故此用例不开放访问权，按既有 {@code AuditEventTest} 的口径断言反射写入被拒。</p>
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
        Assert.assertEquals("反射尝试不得改变事件内容", "order.cancel", event.getActionCode());
    }

    /**
     * 事件自身仍不开放分组访问器；嵌套类型为 3 枚举 + 2 既有值对象 + 6 个构造分类值对象。
     *
     * @throws Exception 反射取方法 / 嵌套类失败
     */
    @Test
    public void groupedAccessorsAreAbsentAndNestedTypesAreExactlyEleven() throws Exception {
        String[] removedGetters = {"getIdentity", "getActor", "getActionInfo", "getSource",
                "getOutcome", "getParams", "getAction"};
        for (int i = 0; i < removedGetters.length; i++) {
            try {
                AuditEvent.class.getMethod(removedGetters[i]);
                Assert.fail("旧访问器必须已删除: " + removedGetters[i]);
            } catch (NoSuchMethodException expected) {
                // 期望路径：访问器已删除
            }
        }

        Class<?>[] nested = AuditEvent.class.getDeclaredClasses();
        List<String> nestedNames = new ArrayList<String>();
        for (int i = 0; i < nested.length; i++) {
            nestedNames.add(nested[i].getSimpleName());
        }
        List<String> expected = Arrays.asList("Result", "ActionType", "Channel", "Terminal", "Access",
                "Identity", "Actor", "ActionInfo", "Source", "Outcome", "Params");
        java.util.Collections.sort(nestedNames);
        List<String> sortedExpected = new ArrayList<String>(expected);
        java.util.Collections.sort(sortedExpected);
        Assert.assertEquals("AuditEvent 嵌套类型应精确为 11 个（3 枚举 + 2 既有值对象 + 6 分类值对象）",
                sortedExpected, nestedNames);
    }

    /**
     * 模块源码不再残留客户端键名与客户端取值 API。
     *
     * @throws IOException 读源码失败
     */
    @Test
    public void mainSourcesHaveNoResidualClientSurface() throws IOException {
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
     * @param root 扫描根
     * @return 全部 {@code .java} 文件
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
