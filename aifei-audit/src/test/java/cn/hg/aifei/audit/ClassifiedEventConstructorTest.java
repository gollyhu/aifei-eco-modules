/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Assert;
import org.junit.Test;

/**
 * 分类构造事件用例：7 参唯一构造器、6 个分类值对象、租户落位与既有 toString 呈现。
 */
public class ClassifiedEventConstructorTest {

    /**
     * 事件恰有一个 public 7 参分类构造器，21 个字段 / 21 个 getter / 11 个嵌套类型。
     *
     * @throws Exception 反射取构造器 / 字段 / 方法失败
     */
    @Test
    public void eventExposesOneSevenParameterClassifiedConstructor() throws Exception {
        Constructor<?>[] constructors = AuditEvent.class.getDeclaredConstructors();
        Assert.assertEquals("事件应恰有一个构造器", 1, constructors.length);
        Assert.assertTrue("构造器必须 public", Modifier.isPublic(constructors[0].getModifiers()));
        Class<?>[] parameterTypes = constructors[0].getParameterTypes();
        Class<?>[] expected = {AuditEvent.Identity.class, AuditEvent.Actor.class,
                AuditEvent.ActionInfo.class, AuditEvent.Source.class, AuditEvent.Outcome.class,
                AuditEvent.Params.class, Map.class};
        Assert.assertArrayEquals("构造器参数必须为 6 个分类值对象 + 扩展 map", expected, parameterTypes);

        Field[] fields = AuditEvent.class.getDeclaredFields();
        Assert.assertEquals("事件字段数应为 21", 21, fields.length);
        for (int i = 0; i < fields.length; i++) {
            Assert.assertTrue("字段必须 private final: " + fields[i].getName(),
                    Modifier.isPrivate(fields[i].getModifiers())
                            && Modifier.isFinal(fields[i].getModifiers()));
        }

        int getters = 0;
        Method[] methods = AuditEvent.class.getDeclaredMethods();
        for (int i = 0; i < methods.length; i++) {
            Method method = methods[i];
            if (method.getName().startsWith("get") && method.getParameterTypes().length == 0
                    && !Modifier.isStatic(method.getModifiers())) {
                getters++;
            }
        }
        Assert.assertEquals("只读 getter 应恰为 21 个", 21, getters);

        List<String> nestedNames = new ArrayList<String>();
        Class<?>[] nested = AuditEvent.class.getDeclaredClasses();
        for (int i = 0; i < nested.length; i++) {
            nestedNames.add(nested[i].getSimpleName());
        }
        Collections.sort(nestedNames);
        List<String> expectedNested = new ArrayList<String>(Arrays.asList("Result", "ActionType",
                "Channel", "Terminal", "Access", "Identity", "Actor", "ActionInfo", "Source",
                "Outcome", "Params"));
        Collections.sort(expectedNested);
        Assert.assertEquals("嵌套类型应为 3 枚举 + 2 既有值对象 + 6 分类值对象", expectedNested, nestedNames);
    }

    /**
     * 7 个构造参数逐一置 null：分类分组抛对应消息，扩展 map 为 null 视同空 map。
     */
    @Test
    public void nullGroupsAreRejectedWithExactMessages() {
        AuditEvent.Identity identity = new AuditEvent.Identity("evt-1", 1L, null, null);
        AuditEvent.Actor actor = new AuditEvent.Actor(null, null);
        AuditEvent.ActionInfo actionInfo = new AuditEvent.ActionInfo("a", AuditEvent.ActionType.OTHER,
                null, null, null);
        AuditEvent.Source source = new AuditEvent.Source(null, null, null);
        AuditEvent.Outcome outcome = new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 0L);
        AuditEvent.Params params = new AuditEvent.Params(null, null);

        assertRejected(null, actor, actionInfo, source, outcome, params, null, "identity 不能为 null");
        assertRejected(identity, null, actionInfo, source, outcome, params, null, "actor 不能为 null");
        assertRejected(identity, actor, null, source, outcome, params, null, "actionInfo 不能为 null");
        assertRejected(identity, actor, actionInfo, null, outcome, params, null, "source 不能为 null");
        assertRejected(identity, actor, actionInfo, source, null, params, null, "outcome 不能为 null");
        assertRejected(identity, actor, actionInfo, source, outcome, null, null, "params 不能为 null");

        AuditEvent event = new AuditEvent(identity, actor, actionInfo, source, outcome, params, null);
        Assert.assertTrue("扩展为 null 时视同空 map", event.getExtensions().isEmpty());
    }

    /**
     * 分类对象的必填校验消息与既有构造器逐字一致。
     */
    @Test
    public void categoryRequiredValidationMessagesMatchLegacy() {
        assertCategoryRejected(new CategoryFactory() {
            /**
             * 触发对应分类构造器的必填校验。
             */
            @Override
            public void create() {
                new AuditEvent.Identity(null, 1L, null, null);
            }
        }, "eventId 不能为空白");
        assertCategoryRejected(new CategoryFactory() {
            /**
             * 触发对应分类构造器的必填校验。
             */
            @Override
            public void create() {
                new AuditEvent.Identity("   ", 1L, null, null);
            }
        }, "eventId 不能为空白");
        assertCategoryRejected(new CategoryFactory() {
            /**
             * 触发对应分类构造器的必填校验。
             */
            @Override
            public void create() {
                new AuditEvent.ActionInfo(null, AuditEvent.ActionType.OTHER, null, null, null);
            }
        }, "action 不能为空白");
        assertCategoryRejected(new CategoryFactory() {
            /**
             * 触发对应分类构造器的必填校验。
             */
            @Override
            public void create() {
                new AuditEvent.ActionInfo("  ", AuditEvent.ActionType.OTHER, null, null, null);
            }
        }, "action 不能为空白");
        assertCategoryRejected(new CategoryFactory() {
            /**
             * 触发对应分类构造器的必填校验。
             */
            @Override
            public void create() {
                new AuditEvent.ActionInfo("a", null, null, null, null);
            }
        }, "actionType 不能为 null");
        assertCategoryRejected(new CategoryFactory() {
            /**
             * 触发对应分类构造器的必填校验。
             */
            @Override
            public void create() {
                new AuditEvent.Outcome(null, null, null, 0L);
            }
        }, "result 不能为 null");
    }

    /**
     * 租户标识只由 Identity 承载并经 getTenantId() 读取，不写入扩展 map，也不做归一或非空校验。
     */
    @Test
    public void tenantIdLandsOnlyInGetterAndNeverInExtensions() {
        Map<String, String> extensions = new LinkedHashMap<String, String>();
        extensions.put("orderNo", "SO-9");
        AuditEvent withTenant = event("T-01", extensions);
        Assert.assertEquals("T-01", withTenant.getTenantId());
        Assert.assertFalse("租户不得写入扩展 map", withTenant.getExtensions().containsKey("tenant"));
        Assert.assertEquals("SO-9", withTenant.getExtensions().get("orderNo"));

        AuditEvent withoutTenant = event(null, null);
        Assert.assertNull("未提供租户时为 null", withoutTenant.getTenantId());
        Assert.assertTrue(withoutTenant.getExtensions().isEmpty());

        AuditEvent blankTenant = event("   ", null);
        Assert.assertEquals("租户不做空白归一", "   ", blankTenant.getTenantId());
    }

    /**
     * toString() 既有 20 项输出顺序与格式不变，仅在 traceId 之后追加 tenantId 段。
     */
    @Test
    public void toStringKeepsLegacyFormatAndAppendsTenantId() {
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
        Assert.assertEquals("toString 既有输出顺序与格式不得变", expected, event.toString());
    }

    /**
     * 6 个分类值对象与既有 Terminal / Access 全 final 字段、只读 getter、无 setter / Builder / 嵌套类型。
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
            Assert.assertEquals("值对象不得有嵌套类型: " + names[i], 0, type.getDeclaredClasses().length);

            Field[] fields = type.getDeclaredFields();
            Assert.assertTrue("值对象应有实例字段: " + names[i], fields.length > 0);
            for (int j = 0; j < fields.length; j++) {
                int fieldModifiers = fields[j].getModifiers();
                Assert.assertTrue("字段必须 private final 且非静态: " + names[i] + "." + fields[j].getName(),
                        Modifier.isPrivate(fieldModifiers) && Modifier.isFinal(fieldModifiers)
                                && !Modifier.isStatic(fieldModifiers));
            }

            Method[] methods = type.getDeclaredMethods();
            for (int j = 0; j < methods.length; j++) {
                String methodName = methods[j].getName();
                boolean setter = methodName.startsWith("set")
                        && methods[j].getParameterTypes().length == 1;
                Assert.assertFalse("值对象不得有 setter: " + names[i] + "." + methodName, setter);
                Assert.assertFalse("值对象不得有 Builder: " + names[i] + "." + methodName,
                        "builder".equals(methodName));
                Assert.assertTrue("值对象只允许只读 getter 与 toString: " + names[i] + "." + methodName,
                        "toString".equals(methodName) || methodName.startsWith("get"));
            }
        }
    }

    /**
     * 以给定租户构造一份完整事件。
     *
     * @param tenantId   租户标识
     * @param extensions 业务私有扩展，可为 null
     * @return 事件
     */
    private static AuditEvent event(String tenantId, Map<String, String> extensions) {
        return new AuditEvent(
                new AuditEvent.Identity("evt-1", 1700000000000L, "trace-1", tenantId),
                new AuditEvent.Actor("alice", "Alice"),
                new AuditEvent.ActionInfo("order.cancel", AuditEvent.ActionType.DELETE, "demo",
                        "取消订单", "order-9"),
                new AuditEvent.Source(null, null, "node-1"),
                new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 5L),
                new AuditEvent.Params(null, null),
                extensions);
    }

    /**
     * 断言指定分组为 null 时抛出预期消息。
     */
    private static void assertRejected(AuditEvent.Identity identity, AuditEvent.Actor actor,
                                       AuditEvent.ActionInfo actionInfo, AuditEvent.Source source,
                                       AuditEvent.Outcome outcome, AuditEvent.Params params,
                                       Map<String, String> extensions, String message) {
        try {
            new AuditEvent(identity, actor, actionInfo, source, outcome, params, extensions);
            Assert.fail("应抛 IllegalArgumentException: " + message);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(message, expected.getMessage());
        }
    }

    /**
     * 断言分类对象构造抛出预期消息。
     */
    private static void assertCategoryRejected(CategoryFactory factory, String message) {
        try {
            factory.create();
            Assert.fail("应抛 IllegalArgumentException: " + message);
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals(message, expected.getMessage());
        }
    }

    /**
     * 分类对象构造动作。
     */
    private interface CategoryFactory {

        /**
         * 构造一个分类对象。
         */
        void create();
    }
}
