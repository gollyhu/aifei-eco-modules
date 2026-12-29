/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms;

import cn.aifei.plugin.Plugin;
import cn.hg.aifei.sms.aifei.SmsHandler;
import cn.hg.aifei.sms.aifei.SmsPlugin;
import cn.hg.aifei.sms.spi.SmsIo;
import cn.hg.aifei.sms.spi.SmsReceipt;
import cn.hg.aifei.sms.spi.SmsReceiptListener;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 公共面契约测试：公共类型集合、形态与成员数量、公共签名零第三方 / 零框架类型。
 *
 * <p>公开类型集合与成员数量按冻结名单逐项断言；形态断言只依赖 JDK 反射，不读源码文本。</p>
 */
public class PublicApiContractTest {

    /** 根包与 spi 包的公共类型文件集合与冻结名单精确相等。 */
    @Test
    public void publicSurfaceMatchesFrozenNames() throws IOException {
        assertEquals(new LinkedHashSet<String>(Arrays.asList(
                        "SmsClient.java", "SmsKit.java", "SmsResult.java", "SmsException.java")),
                fileNames(Paths.get("src/main/java/cn/hg/aifei/sms")));
        assertEquals(new LinkedHashSet<String>(Arrays.asList(
                        "SmsReceiptListener.java", "SmsReceipt.java", "SmsIo.java")),
                fileNames(Paths.get("src/main/java/cn/hg/aifei/sms/spi")));
    }

    /** 公共类型形态与成员数量契约：接口 / 不可变值对象 / 异常 / 静态门面 / 接入构件逐项固定。 */
    @Test
    public void publicTypesKeepFrozenShape() throws Exception {
        assertTrue("SmsClient 必须是接口", SmsClient.class.isInterface());
        assertEquals("SmsClient 公共方法数量", 2, SmsClient.class.getDeclaredMethods().length);
        assertKitShape();
        assertEquals("SmsKit 静态方法数量", 3, SmsKit.class.getDeclaredMethods().length);
        assertValueShape(SmsResult.class, 1, 3);
        assertTrue("SmsException 必须是非受检异常", RuntimeException.class.isAssignableFrom(SmsException.class));
        assertEquals("SmsException 构造器数量", 2, SmsException.class.getConstructors().length);
        assertTrue("SmsReceiptListener 必须是接口", SmsReceiptListener.class.isInterface());
        assertEquals("SmsReceiptListener 方法数量", 1, SmsReceiptListener.class.getDeclaredMethods().length);
        assertValueShape(SmsReceipt.class, 1, 5);
        assertIoShape();
        assertBridgeShape();
    }

    /** 公共签名只出现 JDK 与本模块类型（方法返回值、参数与构造参数逐项检查）。 */
    @Test
    public void publicSignaturesUseOnlyJdkAndModuleTypes() {
        List<Class<?>> types = Arrays.<Class<?>>asList(
                SmsClient.class, SmsKit.class, SmsResult.class, SmsException.class,
                SmsReceiptListener.class, SmsReceipt.class, SmsIo.class);
        for (Class<?> type : types) {
            for (Method method : type.getDeclaredMethods()) {
                assertJdkOrModule(type, method.getReturnType(), method.getName());
                for (Class<?> parameter : method.getParameterTypes()) {
                    assertJdkOrModule(type, parameter, method.getName());
                }
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                for (Class<?> parameter : constructor.getParameterTypes()) {
                    assertJdkOrModule(type, parameter, constructor.getName());
                }
            }
        }
    }

    /** 校验 SmsKit 形态：final、唯一私有构造、方法全为 static。 */
    private static void assertKitShape() {
        assertTrue("SmsKit 必须是 final", Modifier.isFinal(SmsKit.class.getModifiers()));
        Constructor<?>[] constructors = SmsKit.class.getDeclaredConstructors();
        assertEquals("SmsKit 构造器数量", 1, constructors.length);
        assertTrue("SmsKit 构造器必须私有", Modifier.isPrivate(constructors[0].getModifiers()));
        for (Method method : SmsKit.class.getDeclaredMethods()) {
            assertTrue("SmsKit 方法必须为 static: " + method.getName(), Modifier.isStatic(method.getModifiers()));
        }
    }

    /** 校验值对象形态：final、指定构造器与访问方法数量。 */
    private static void assertValueShape(Class<?> type, int constructors, int methods) {
        assertTrue(type.getSimpleName() + " 必须是 final", Modifier.isFinal(type.getModifiers()));
        assertEquals(type.getSimpleName() + " 构造器数量", constructors, type.getDeclaredConstructors().length);
        assertEquals(type.getSimpleName() + " 访问方法数量", methods, type.getDeclaredMethods().length);
    }

    /** 校验 SmsIo 形态：接口、恰有 params / body / reply 三个方法，泛型无上界。 */
    private static void assertIoShape() {
        assertTrue("SmsIo 必须是接口", SmsIo.class.isInterface());
        Set<String> names = new LinkedHashSet<String>();
        for (Method method : SmsIo.class.getDeclaredMethods()) {
            names.add(method.getName());
        }
        assertEquals("SmsIo 方法集合", new LinkedHashSet<String>(Arrays.asList("params", "body", "reply")), names);
        assertEquals("SmsIo 类型参数数量", 1, SmsIo.class.getTypeParameters().length);
        assertEquals("SmsIo 类型参数不得有上界", Object.class,
                SmsIo.class.getTypeParameters()[0].getBounds()[0]);
    }

    /** 校验接入构件形态：SmsPlugin 实现 Plugin；SmsHandler 继承 Handler 且只有单一构造。 */
    private static void assertBridgeShape() {
        assertTrue("SmsPlugin 必须实现 Plugin", Plugin.class.isAssignableFrom(SmsPlugin.class));
        assertEquals("SmsPlugin 公共构造器数量", 1, SmsPlugin.class.getConstructors().length);
        assertTrue("SmsHandler 必须继承 cn.aifei.core.Handler",
                cn.aifei.core.Handler.class.isAssignableFrom(SmsHandler.class));
        assertEquals("SmsHandler 公共构造器数量", 1, SmsHandler.class.getConstructors().length);
        assertEquals("SmsHandler 构造参数数量", 2,
                SmsHandler.class.getConstructors()[0].getParameterTypes().length);
        for (Method method : SmsHandler.class.getDeclaredMethods()) {
            assertFalse("SmsHandler 不得保留诊断访问器: " + method.getName(),
                    "lastListenerError".equals(method.getName()));
        }
    }

    /** 断言类型不属于第三方（sms4j）或框架（cn.aifei）。 */
    private static void assertJdkOrModule(Class<?> owner, Class<?> type, String method) {
        String name = type.getName();
        assertTrue("公共签名不得含第三方/框架类型: " + owner.getSimpleName() + "." + method + " -> " + name,
                !name.startsWith("org.dromara.") && !name.startsWith("cn.aifei."));
    }

    /** 列出目录下全部 Java 文件的文件名集合。 */
    private static Set<String> fileNames(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .map(p -> p.getFileName().toString())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
    }
}
