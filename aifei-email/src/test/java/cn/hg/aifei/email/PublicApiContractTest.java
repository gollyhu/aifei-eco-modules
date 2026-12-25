/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.smtp.TestHooks;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 公共面契约：根包精确 4 类型 24 公共成员、门面与值对象形态、签名零第三方 / 零框架类型、
 * 构建期忽略规则与不可变副本。
 */
public class PublicApiContractTest {

    private static final String MODULE_PACKAGE_PREFIX = "cn.hg.aifei.email.";
    private static final Set<String> ROOT_TYPES = new LinkedHashSet<String>(Arrays.asList(
            "EmailClient.java", "EmailKit.java", "EmailMessage.java", "EmailException.java"));
    private static final int EXPECTED_PUBLIC_MEMBERS = 24;

    /**
     * 清理共享装配状态与发送函数注入点，避免与其他用例互相影响。
     */
    @After
    public void tearDown() {
        EmailChannelManager.clear();
        TestHooks.resetTransport();
    }

    /** 根包顶层类型精确 4 个（文件名集合精确相等）。 */
    @Test
    public void rootPackageHasExactlyFourTypes() throws IOException {
        Set<String> names = typeNames("src/main/java/cn/hg/aifei/email");
        assertEquals("根包公共类型数量必须为 4", ROOT_TYPES.size(), names.size());
        assertEquals("根包公共类型集合必须精确相等", ROOT_TYPES, names);
    }

    /** 根包公共成员（方法与构造器）总数精确为 24。 */
    @Test
    public void rootPublicMemberCountIsTwentyFour() {
        int members = 0;
        for (Class<?> type : Arrays.asList(EmailClient.class, EmailKit.class, EmailMessage.class,
                EmailMessage.Builder.class, EmailException.class)) {
            for (Method method : type.getDeclaredMethods()) {
                if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic()) {
                    members++;
                }
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                if (Modifier.isPublic(constructor.getModifiers()) && !constructor.isSynthetic()) {
                    members++;
                }
            }
        }
        assertEquals("根包公共成员数量必须为 24", EXPECTED_PUBLIC_MEMBERS, members);
    }

    /** 发送句柄为接口，仅两个方法、无受检异常、返回值与参数类型符合契约。 */
    @Test
    public void emailClientIsMinimalInterface() {
        assertTrue(EmailClient.class.isInterface());
        Set<String> methods = methodNames(EmailClient.class);
        assertEquals(new LinkedHashSet<String>(Arrays.asList("send", "channelName")), methods);
        for (Method method : EmailClient.class.getDeclaredMethods()) {
            assertNoCheckedExceptions("EmailClient", method);
        }
        assertEquals("send 返回 void", void.class,
                declaredMethod(EmailClient.class, "send", EmailMessage.class).getReturnType());
        assertEquals("channelName 返回通道标识", String.class,
                declaredMethod(EmailClient.class, "channelName").getReturnType());
    }

    /** 静态门面为 final + 私有构造 + 全静态方法，只暴露 use()/use(name)/channels()/send()。 */
    @Test
    public void emailKitExposesUseChannelsAndSend() {
        assertTrue("EmailKit 必须为 final", Modifier.isFinal(EmailKit.class.getModifiers()));
        Constructor<?>[] constructors = EmailKit.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue("EmailKit 构造器必须私有", Modifier.isPrivate(constructors[0].getModifiers()));

        Set<String> signatures = new LinkedHashSet<String>();
        for (Method method : EmailKit.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            assertTrue("EmailKit 公共方法必须全为 static: " + method.getName(),
                    Modifier.isStatic(method.getModifiers()));
            signatures.add(method.getName() + "/" + method.getParameterTypes().length);
        }
        assertEquals(new LinkedHashSet<String>(Arrays.asList("use/0", "use/1", "channels/0", "send/1")),
                signatures);
        assertEquals(EmailClient.class, declaredMethod(EmailKit.class, "use").getReturnType());
        assertEquals(EmailClient.class, declaredMethod(EmailKit.class, "use", String.class).getReturnType());
        assertEquals(Set.class, declaredMethod(EmailKit.class, "channels").getReturnType());
        assertEquals(void.class, declaredMethod(EmailKit.class, "send", EmailMessage.class).getReturnType());
    }

    /** 消息值对象为 final，仅可经 Builder 构造，Builder 为唯一的嵌套类型。 */
    @Test
    public void emailMessageIsImmutableWithInternalBuilder() {
        assertTrue(Modifier.isFinal(EmailMessage.class.getModifiers()));
        for (Constructor<?> constructor : EmailMessage.class.getDeclaredConstructors()) {
            assertFalse("EmailMessage 不得暴露公共构造器", Modifier.isPublic(constructor.getModifiers()));
        }
        Class<?>[] nested = EmailMessage.class.getDeclaredClasses();
        assertEquals("Builder 必须是唯一的嵌套类型（不新增顶层类型）", 1, nested.length);
        assertEquals("cn.hg.aifei.email.EmailMessage$Builder", nested[0].getName());
        assertEquals(EmailMessage.class.getName(), nested[0].getDeclaringClass().getName());
        assertTrue(Modifier.isPublic(nested[0].getModifiers()));
        assertTrue(Modifier.isStatic(nested[0].getModifiers()));
        assertEquals(nested[0].getName(), builderMethod().getReturnType().getName());
    }

    /** 值对象访问器不带 get 前缀，返回类型与语义一致。 */
    @Test
    public void accessorsHaveNoGetPrefix() {
        Set<String> names = new LinkedHashSet<String>();
        for (Method method : EmailMessage.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            if ("builder".equals(method.getName())) {
                continue;
            }
            names.add(method.getName());
            assertFalse("访问器不得带 get 前缀: " + method.getName(), method.getName().startsWith("get"));
            assertFalse("访问器不得带 is 前缀: " + method.getName(), method.getName().startsWith("is"));
        }
        assertEquals(new LinkedHashSet<String>(Arrays.asList("to", "cc", "bcc", "subject", "body", "html",
                "attachments")), names);
        assertEquals(List.class, declaredMethod(EmailMessage.class, "to").getReturnType());
        assertEquals(List.class, declaredMethod(EmailMessage.class, "cc").getReturnType());
        assertEquals(List.class, declaredMethod(EmailMessage.class, "bcc").getReturnType());
        assertEquals(String.class, declaredMethod(EmailMessage.class, "subject").getReturnType());
        assertEquals(String.class, declaredMethod(EmailMessage.class, "body").getReturnType());
        assertEquals(String.class, declaredMethod(EmailMessage.class, "html").getReturnType());
        assertEquals(Map.class, declaredMethod(EmailMessage.class, "attachments").getReturnType());
    }

    /** 构建器对外只暴露追加与构建方法，追加方法返回构建器自身，均不声明受检异常。 */
    @Test
    public void builderMethodsAreFluent() {
        Set<String> names = new LinkedHashSet<String>();
        for (Method method : EmailMessage.Builder.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            names.add(method.getName());
            assertNoCheckedExceptions("EmailMessage.Builder", method);
            if ("build".equals(method.getName())) {
                assertEquals(EmailMessage.class, method.getReturnType());
                assertEquals(0, method.getParameterTypes().length);
            } else {
                assertEquals("追加方法必须返回构建器自身: " + method.getName(),
                        EmailMessage.Builder.class, method.getReturnType());
            }
        }
        assertEquals(new LinkedHashSet<String>(Arrays.asList("to", "cc", "bcc", "subject", "body", "html",
                "attachment", "build")), names);
    }

    /** 统一异常为 final 且非受检，只提供消息与带原因两个公共构造器。 */
    @Test
    public void emailExceptionIsUncheckedWithTwoConstructors() {
        assertTrue(Modifier.isFinal(EmailException.class.getModifiers()));
        assertTrue(RuntimeException.class.isAssignableFrom(EmailException.class));
        assertEquals(0, EmailException.class.getDeclaredMethods().length);

        Set<String> signatures = new LinkedHashSet<String>();
        for (Constructor<?> constructor : EmailException.class.getDeclaredConstructors()) {
            assertTrue("异常构造器必须公开", Modifier.isPublic(constructor.getModifiers()));
            signatures.add(Arrays.toString(constructor.getParameterTypes()));
        }
        assertEquals(new LinkedHashSet<String>(Arrays.asList(
                "[class java.lang.String]", "[class java.lang.String, class java.lang.Throwable]")), signatures);
    }

    /** 根包全部公共成员（含 Builder）签名只出现 JDK 与本模块类型，且不声明受检异常。 */
    @Test
    public void publicSignaturesUseOnlyJdkAndModuleTypes() {
        List<Class<?>> types = new ArrayList<Class<?>>(Arrays.asList(
                EmailClient.class, EmailKit.class, EmailMessage.class, EmailMessage.Builder.class,
                EmailException.class));
        for (Class<?> type : types) {
            for (Method method : type.getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers())) {
                    continue;
                }
                assertNoCheckedExceptions(type.getSimpleName(), method);
                assertAllowedType(method.getGenericReturnType());
                for (Type parameterType : method.getGenericParameterTypes()) {
                    assertAllowedType(parameterType);
                }
            }
        }
    }

    /** 构建期忽略规则：空白地址、空白附件名与空附件字节一律忽略，地址保留去空白后的值。 */
    @Test
    public void builderIgnoresBlankAddressesAndEmptyAttachments() {
        EmailMessage message = EmailMessage.builder()
                .to("  a@buyer.test  ", "   ", "", null)
                .cc("", "  ")
                .bcc((String[]) null)
                .subject("忽略规则")
                .attachment("", new byte[] {1})
                .attachment("   ", new byte[] {1})
                .attachment("empty.bin", new byte[0])
                .attachment("null.bin", null)
                .build();

        assertEquals(Arrays.asList("a@buyer.test"), message.to());
        assertTrue("空白抄送被忽略", message.cc().isEmpty());
        assertTrue("空白密送被忽略", message.bcc().isEmpty());
        assertTrue("空附件被忽略", message.attachments().isEmpty());
        assertNull("未设置纯文本正文", message.body());
        assertNull("未设置 HTML 正文", message.html());
        assertEquals("忽略规则", message.subject());
    }

    /** 构建期校验：收件人为空与主题为空白均以统一异常拒绝。 */
    @Test
    public void builderRejectsIncompleteMessages() {
        try {
            EmailMessage.builder().subject("no recipient").build();
            fail("收件人为空时必须拒绝");
        } catch (EmailException e) {
            assertEquals("email: recipient list must not be empty", e.getMessage());
        }
        try {
            EmailMessage.builder().to("a@buyer.test").subject("   ").build();
            fail("主题为空白时必须拒绝");
        } catch (EmailException e) {
            assertEquals("email: subject must not be blank", e.getMessage());
        }
    }

    /** 值对象不可变：集合与附件映射不可修改，附件字节逐次复制、与外部数组解耦。 */
    @Test
    public void builderEnforcesImmutabilityAndDefensiveByteCopy() {
        byte[] payload = new byte[] {1, 2, 3};
        EmailMessage message = EmailMessage.builder()
                .to("a@buyer.test")
                .subject("immutable")
                .attachment("a.bin", payload)
                .build();
        payload[0] = 9;
        assertArrayEquals("构建期必须复制附件字节，外部修改不得影响消息", new byte[] {1, 2, 3},
                message.attachments().get("a.bin"));

        message.attachments().get("a.bin")[1] = 8;
        assertArrayEquals("每次读取附件都应返回字节副本", new byte[] {1, 2, 3},
                message.attachments().get("a.bin"));
        assertNotSame("每次调用都应返回新的附件映射实例", message.attachments(), message.attachments());

        try {
            message.to().add("b@buyer.test");
            fail("收件人列表必须不可变");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }
        try {
            message.cc().add("b@buyer.test");
            fail("抄送列表必须不可变");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }
        try {
            message.bcc().add("b@buyer.test");
            fail("密送列表必须不可变");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }
        try {
            message.attachments().put("b.bin", new byte[] {9});
            fail("附件映射结构必须不可变");
        } catch (UnsupportedOperationException expected) {
            assertNotNull(expected);
        }
    }

    // ---------------------------------------------------------------- 工具方法

    /**
     * 列出目录下顶层 Java 类型文件名。
     *
     * @param directory 源码目录
     * @return 类型文件名集合
     */
    private static Set<String> typeNames(String directory) throws IOException {
        Path root = Paths.get(directory);
        assertTrue("源码目录必须存在: " + directory, Files.isDirectory(root));
        try (Stream<Path> stream = Files.list(root)) {
            return stream.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".java"))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
    }

    /**
     * 取类型声明的方法名集合。
     *
     * @param type 目标类型
     * @return 方法名集合
     */
    private static Set<String> methodNames(Class<?> type) {
        Set<String> names = new LinkedHashSet<String>();
        for (Method method : type.getDeclaredMethods()) {
            if (!method.isSynthetic()) {
                names.add(method.getName());
            }
        }
        return names;
    }

    /**
     * 按名称与参数类型查找声明方法。
     *
     * @param type           目标类型
     * @param name           方法名
     * @param parameterTypes 参数类型
     * @return 方法对象
     */
    private static Method declaredMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        try {
            return type.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("未找到方法: " + type.getName() + "#" + name, e);
        }
    }

    /**
     * 取消息值对象的构建器工厂方法。
     *
     * @return {@code builder()} 方法
     */
    private static Method builderMethod() {
        return declaredMethod(EmailMessage.class, "builder");
    }

    /**
     * 断言方法不声明受检异常。
     *
     * @param where  所属类型名
     * @param method 方法对象
     */
    private static void assertNoCheckedExceptions(String where, Method method) {
        for (Class<?> exceptionType : method.getExceptionTypes()) {
            assertFalse("公共方法不得声明受检异常: " + where + "#" + method.getName() + " -> " + exceptionType,
                    Exception.class.isAssignableFrom(exceptionType)
                            && !RuntimeException.class.isAssignableFrom(exceptionType));
        }
    }

    /**
     * 断言签名类型只允许 JDK 与本模块类型。
     *
     * @param type 签名类型
     */
    private static void assertAllowedType(Type type) {
        if (type instanceof Class) {
            Class<?> clazz = (Class<?>) type;
            if (clazz.isPrimitive() || void.class.equals(clazz)) {
                return;
            }
            if (clazz.isArray()) {
                assertAllowedType(clazz.getComponentType());
                return;
            }
            String name = clazz.getName();
            assertTrue("公共签名只允许 JDK 与本模块类型: " + name,
                    name.startsWith("java.") || name.startsWith(MODULE_PACKAGE_PREFIX));
            return;
        }
        if (type instanceof ParameterizedType) {
            ParameterizedType parameterized = (ParameterizedType) type;
            assertAllowedType(parameterized.getRawType());
            for (Type argument : parameterized.getActualTypeArguments()) {
                assertAllowedType(argument);
            }
            return;
        }
        fail("公共签名出现未预期的泛型形态: " + type);
    }
}
