/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.mq.internal.MqBusFactory;
import cn.hg.aifei.mq.internal.MqConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * 架构门禁：以源码文本扫描断言包边界、公共面大小与后端结构，不得为兼容错误用法而放宽。
 *
 * <pre>
 * ① 第三方 / 其它模块 import 只允许出现在实现包（根包 / internal / aifei 包均禁止）
 * ② import cn.aifei.*（除 cn.hg.aifei.mq.*）只允许出现在接入包 cn.hg.aifei.mq.aifei
 * ③ 全模块禁止 import java.sql.
 * ④ 接入包存在且含 MqPlugin.java
 * ⑤ 根包公共类型精确 6 个，且文件名集合精确等于那 6 个
 * ⑥ 实现包目录与 MqBusFactory.types() 精确一致（7 个后端），且每个实现包恰有一个总线类、其类型常量与包同名
 * ⑦ 实现包内的类必须继承 AbstractMessageBus，且不得自行声明 subscribe / unsubscribe 方法
 * </pre>
 *
 * <p>扫描对象为 {@code src/main/java} 下全部 {@code .java}，因此本测试必须在模块根目录（{@code aifei-mq}）
 * 内执行。</p>
 */
public class ArchitectureBoundaryTest {

    /**
     * 主源码根目录，相对模块根。
     */
    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/mq/";

    /**
     * 框架类型唯一允许出现的接入包。
     */
    private static final String BRIDGE_PACKAGE = "cn/hg/aifei/mq/aifei/";

    /**
     * 根包公共类型的期望个数。
     */
    private static final int EXPECTED_PUBLIC_TYPES = 6;

    /**
     * 根包公共类型的期望文件名集合（唯一事实来源，防同名替换）。
     */
    private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<>(Arrays.asList(
            "Message.java",
            "MqClient.java",
            "MessageListener.java",
            "SendResult.java",
            "MqException.java",
            "MqKit.java"
    ));

    /**
     * 实现包的期望目录名集合，同时也是后端类型集合。
     */
    private static final Set<String> EXPECTED_BACKEND_TYPES = new LinkedHashSet<>(Arrays.asList(
            "memory",
            "rocketmq",
            "rabbitmq",
            "mqtt",
            "mqtt5",
            "kafka",
            "redisstream"
    ));

    /**
     * 方法声明形态的订阅 / 取订方法：类型名以空白分隔、方法名后紧跟左括号（{@code client.subscribe(} 这类调用
     * 不匹配，因为名称前是 {@code .} 而不是空白）。
     */
    private static final Pattern DECLARES_SUBSCRIPTION_METHOD = Pattern.compile(
            "(?:^|[\\s;{}])(?:[A-Za-z_$][\\w$<>\\[\\],.?]*\\s+)+(?:subscribe|unsubscribe)\\s*\\(");

    /**
     * 门禁①：第三方 / 其它模块 import 只允许出现在实现包。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void thirdPartyOnlyInImplementationPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (inImplementationPackage(path)) {
                continue;
            }
            for (String fqn : imports(read(file))) {
                if (!isAllowedImport(fqn)) {
                    offenders.add(path + " -> " + fqn);
                }
            }
        }
        assertTrue("第三方 / 其它模块 import 只允许出现在实现包，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁②：框架类型只允许出现在接入包，内部与实现包不得绑定 aifei 内核。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void frameworkOnlyInBridgePackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (hasFrameworkImport(read(file)) && !normalize(file).contains(BRIDGE_PACKAGE)) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("import cn.aifei.*（除 cn.hg.aifei.mq.*）只允许出现在 " + BRIDGE_PACKAGE
                + "，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁③：全模块不得引用 JDBC（本模块不承担数据库职责）。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void noSqlReference() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import java.sql.")) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("不得出现 import java.sql.，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁④：接入包存在且非空，装配入口文件齐备。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void aifeiBridgePackageExists() throws IOException {
        assertTrue("接入层包不应为空", Files.isDirectory(SOURCE_ROOT.resolve(BRIDGE_PACKAGE)));

        List<String> files = new ArrayList<>();
        for (Path file : javaFiles()) {
            files.add(normalize(file));
        }
        assertTrue("MqPlugin 应存在于接入层包",
                containsSuffix(files, BRIDGE_PACKAGE + "MqPlugin.java"));
    }

    /**
     * 门禁⑤：根包公共类型精确 6 个，且文件名集合精确相等。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void publicSurfaceExact() throws IOException {
        List<String> rootTypes = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (isDirectRootFile(path)) {
                rootTypes.add(path.substring(path.lastIndexOf('/') + 1));
            }
        }
        assertEquals("根包公共类型应精确为 " + EXPECTED_PUBLIC_TYPES + " 个，实际为 " + rootTypes,
                EXPECTED_PUBLIC_TYPES, rootTypes.size());
        assertEquals("根包文件名集合应精确匹配，实际为 " + rootTypes,
                EXPECTED_ROOT_TYPES, new LinkedHashSet<>(rootTypes));
    }

    /**
     * 门禁⑥：实现包目录与 {@link MqBusFactory#types()} 精确一致（7 个后端），且每个实现包恰有一个总线类、
     * 其类型常量与该包的目录名同名（内存后端引用配置域的默认类型常量）。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void backendTypesMatchImplementationPackages() throws IOException {
        Set<String> packages = implementationPackageNames();
        assertEquals("实现包目录应为那 7 个后端，实际为 " + packages, EXPECTED_BACKEND_TYPES, packages);

        Set<String> types = new LinkedHashSet<>(MqBusFactory.types());
        assertEquals("MqBusFactory.types() 应精确为 7 个，实际为 " + types, 7, MqBusFactory.types().size());
        assertEquals("MqBusFactory.types() 应与实现包目录精确一致，实际为 " + types,
                EXPECTED_BACKEND_TYPES, types);

        for (String packageName : packages) {
            List<String> files = filesOfPackage(packageName);
            assertEquals("实现包 " + packageName + " 应恰有一个总线类，实际为 " + files, 1, files.size());
            String code = read(SOURCE_ROOT.resolve(files.get(0)));
            assertTrue("实现包 " + packageName + " 的类型常量应等于包名：" + files,
                    declaresOwnType(packageName, code));
        }
    }

    /**
     * 门禁⑦：实现包内的类必须继承 {@code AbstractMessageBus}，且不得自行声明 {@code subscribe} /
     * {@code unsubscribe} 方法——订阅登记、按实例身份取消、顺序派发、监听器异常隔离与关闭状态校验只允许
     * 在共用基类定义，后端不得复制一套底线。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void implementationPackagesReuseSharedBaseline() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (!inImplementationPackage(path)) {
                continue;
            }
            String code = stripComments(read(file));
            if (!code.contains("extends AbstractMessageBus")) {
                offenders.add(path + " 未继承 AbstractMessageBus");
                continue;
            }
            if (DECLARES_SUBSCRIPTION_METHOD.matcher(code).find()) {
                offenders.add(path + " 自行声明了 subscribe / unsubscribe 方法");
            }
        }
        assertTrue("实现包必须复用 AbstractMessageBus 的订阅底线（extends AbstractMessageBus 且不得自行声明 "
                + "subscribe / unsubscribe），违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 收集主源码下全部 Java 文件，作为门禁扫描对象。
     *
     * @return Java 源码文件列表
     * @throws IOException 遍历目录失败
     */
    private static List<Path> javaFiles() throws IOException {
        assertTrue("源码目录不存在，测试需在模块根目录执行：" + SOURCE_ROOT.toAbsolutePath(), Files.exists(SOURCE_ROOT));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(SOURCE_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        assertFalse("未扫描到任何 Java 源码", files.isEmpty());
        return files;
    }

    /**
     * 收集实现包目录名：根包直接子目录中除 {@code internal} 与 {@code aifei} 之外的包即实现包。
     *
     * @return 实现包目录名集合
     * @throws IOException 遍历目录失败
     */
    private static Set<String> implementationPackageNames() throws IOException {
        Path packageRoot = SOURCE_ROOT.resolve(ROOT_PACKAGE);
        Set<String> names = new LinkedHashSet<>();
        try (Stream<Path> stream = Files.walk(packageRoot, 1)) {
            stream.filter(Files::isDirectory)
                    .filter(path -> !path.equals(packageRoot))
                    .forEach(path -> {
                        String name = path.getFileName().toString();
                        if (!"internal".equals(name) && !"aifei".equals(name)) {
                            names.add(name);
                        }
                    });
        }
        return names;
    }

    /**
     * 收集某个实现包内的 Java 文件（归一化后的路径）。
     *
     * @param packageName 实现包目录名
     * @return Java 文件路径列表
     * @throws IOException 遍历目录失败
     */
    private static List<String> filesOfPackage(String packageName) throws IOException {
        List<String> files = new ArrayList<>();
        String prefix = ROOT_PACKAGE + packageName + "/";
        for (Path file : javaFiles()) {
            String path = normalize(file);
            int index = path.lastIndexOf(prefix);
            if (index >= 0) {
                files.add(path.substring(index));
            }
        }
        return files;
    }

    /**
     * 判断实现包的基线类是否声明了与包名同名的类型常量；内存后端引用配置域的默认类型常量。
     *
     * @param packageName 实现包目录名
     * @param code 源码全文
     * @return 命中时 {@code true}
     */
    private static boolean declaresOwnType(String packageName, String code) {
        if (code.contains("public static final String TYPE = \"" + packageName + "\";")) {
            return true;
        }
        return MqConfig.DEFAULT_TYPE.equals(packageName)
                && code.contains("public static final String TYPE = MqConfig.DEFAULT_TYPE;");
    }

    /**
     * 去除块注释与行注释，避免注释文本干扰方法声明的文本匹配。
     *
     * @param content 源码全文
     * @return 去掉注释后的文本
     */
    private static String stripComments(String content) {
        String withoutBlockComments = content.replaceAll("(?s)/\\*.*?\\*/", " ");
        return withoutBlockComments.replaceAll("(?m)//.*$", " ");
    }

    /**
     * 判断文件是否位于实现包：既不是根包直接子文件，也不属于 {@code internal} 或 {@code aifei} 包。
     *
     * @param path 归一化后的源码路径
     * @return 位于实现包时 {@code true}
     */
    private static boolean inImplementationPackage(String path) {
        return !isDirectRootFile(path)
                && !path.contains("/internal/")
                && !path.contains(BRIDGE_PACKAGE);
    }

    /**
     * 判断 import 是否为允许的 JDK / 框架 / 本模块类型。
     *
     * @param fqn import 的全限定名
     * @return 允许时 {@code true}
     */
    private static boolean isAllowedImport(String fqn) {
        return fqn.startsWith("java.")
                || fqn.startsWith("javax.")
                || fqn.startsWith("cn.aifei.")
                || fqn.startsWith("cn.hg.aifei.mq.");
    }

    /**
     * 判断是否为根包的直接子文件：位于根包目录下，且 ROOT_PACKAGE 之后的相对路径不含 {@code /}。
     *
     * @param path 归一化后的源码路径
     * @return 为根包直接子文件时 {@code true}
     */
    private static boolean isDirectRootFile(String path) {
        int rootIndex = path.lastIndexOf(ROOT_PACKAGE);
        if (rootIndex < 0) {
            return false;
        }
        String relative = path.substring(rootIndex + ROOT_PACKAGE.length());
        return !relative.contains("/");
    }

    /**
     * 判断源码文本是否含框架类型 import；{@code cn.hg.aifei.mq.*} 属本模块自身，不算框架类型。
     *
     * @param content 源码全文
     * @return 含非本模块的 aifei import 时 {@code true}
     */
    private static boolean hasFrameworkImport(String content) {
        for (String raw : content.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("import cn.aifei.") && !line.startsWith("import cn.hg.aifei.mq.")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从源码文本提取全部 import 的全限定名。
     *
     * @param content 源码全文
     * @return 全限定名列表
     */
    private static List<String> imports(String content) {
        List<String> fqns = new ArrayList<>();
        for (String raw : content.split("\n")) {
            String line = raw.trim();
            if (!line.startsWith("import ")) {
                continue;
            }
            String body = line.substring("import ".length()).trim();
            if (body.startsWith("static ")) {
                body = body.substring("static ".length()).trim();
            }
            int end = body.indexOf(';');
            fqns.add(end >= 0 ? body.substring(0, end).trim() : body);
        }
        return fqns;
    }

    /**
     * 归一化路径分隔符，使断言不受操作系统影响。
     *
     * @param path 源码路径
     * @return 以 {@code /} 分隔的相对路径
     */
    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    /**
     * 判断文件路径集合中是否存在以指定后缀结尾的项。
     *
     * @param files 归一化后的文件路径集合
     * @param suffix 期望的相对路径后缀
     * @return 存在时 {@code true}
     */
    private static boolean containsSuffix(List<String> files, String suffix) {
        for (String file : files) {
            if (file.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 以 UTF-8 读取源码文本。
     *
     * @param path 源码路径
     * @return 源码全文
     * @throws IOException 读取失败
     */
    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
