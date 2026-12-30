/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel;

import cn.aifei.aop.Invocation;
import cn.hg.aifei.sentinel.aifei.SentinelInterceptor;
import cn.hg.aifei.sentinel.aifei.SentinelPlugin;
import cn.hg.aifei.sentinel.spi.SentinelBlockHandler;
import cn.hg.aifei.sentinel.spi.SentinelBlockReason;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 架构门禁：内核绑定收敛与公共面锁定。
 * ① 不存在 cn.aifei.vip.* / io.undertow.* / java.sql.* 引用（对 arch / undertow / DB 零依赖）
 * ② cn.aifei.aop.* 与 cn.aifei.core.* 的 import 只允许出现在接入层包 cn.hg.aifei.sentinel.aifei
 * ③ 不硬引用 com.alibaba.csp.sentinel.transport.*（SDK 零硬引用，仅运行时反射探测）
 * ④ 根包公共类型精确 0 个（全部类型按职责下沉到 aifei / annotation / spi）
 * ⑤ 源码为 Java 8 语法与 API
 * ⑥ 测试源码离线：不得出现真实外网访问行为
 * ⑦ 公共面精确集合：顶层 public 类型精确为 5 个（插件、拦截器、降级 SPI、降级原因、资源注解），
 *    且主源码 public 类型声明总数（含嵌套 public 类型）同为 5
 * ⑧ 公共面签名：插件只有 start()/stop()、拦截器只有 intercept(Invocation)，签名含形参类型（防同名重载绕过），
 *    钩子保持 protected，降级 SPI 保持单方法函数式接口
 */
public class KernelBindingTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    private static final Path TEST_SOURCE_ROOT = Paths.get("src/test/java");

    private static final String AIFEI_BRIDGE_PACKAGE = "cn/hg/aifei/sentinel/aifei/";

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/sentinel/";

    /**
     * 根包公共类型的精确名称集合（门禁④用）：刻意为空，全部类型按职责下沉到子包。
     */
    private static final List<String> ROOT_PUBLIC_TYPES = new ArrayList<String>();

    /**
     * 公共面顶层 public 类型全限定名的精确集合（门禁⑦用）：增删公共类型必须同步此清单。
     */
    private static final List<String> PUBLIC_SURFACE = Arrays.asList(
            "cn.hg.aifei.sentinel.aifei.SentinelPlugin",
            "cn.hg.aifei.sentinel.aifei.SentinelInterceptor",
            "cn.hg.aifei.sentinel.spi.SentinelBlockHandler",
            "cn.hg.aifei.sentinel.spi.SentinelBlockReason",
            "cn.hg.aifei.sentinel.annotation.SentinelResource");

    /**
     * Java 8 不兼容的源码字面量（门禁⑤用）。
     *
     * <p>{@code switch (} 在 Java 8 合法（传统 switch 语句），不在此列；
     * Java 14+ 的 switch 表达式由 {@code case ... ->} 箭头形式单独检测。</p>
     */
    private static final List<String> JAVA9_TOKENS = Arrays.asList(
            "List.of(", "Map.of(", "Set.of(", "var ", "record ", "sealed ");

    /**
     * 测试禁止的真实网络行为（门禁⑥用）；本地回环 Socket 不构成外网依赖。
     */
    private static final List<String> FORBIDDEN_NETWORK_CALLS = Arrays.asList(
            "openConnection(", "openStream(", "HttpURLConnection", "HttpClient.newHttpClient",
            "URLConnection");

    /**
     * 本门禁自身路径（门禁⑥用）：它包含全部禁用词常量，自扫会恒定误报。
     */
    private static final String SELF_FILE = "KernelBindingTest.java";

    /**
     * 门禁①：不存在 arch / undertow / sql 引用。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void noArchOrUndertowOrSqlReference() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String content = read(file);
            if (content.contains("cn.aifei.vip.") || content.contains("io.undertow.") || content.contains("java.sql.")) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("SDK 不得依赖 arch / undertow / sql，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁②之一：{@code cn.aifei.aop.*} 只出现在接入层包。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void aopImportOnlyInAifeiPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import cn.aifei.aop.") && !normalize(file).contains(AIFEI_BRIDGE_PACKAGE)) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("cn.aifei.aop.* 只允许出现在接入层包，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁②之二：{@code cn.aifei.core.*} 只出现在接入层包。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void coreImportOnlyInAifeiPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import cn.aifei.core.") && !normalize(file).contains(AIFEI_BRIDGE_PACKAGE)) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("cn.aifei.core.* 只允许出现在接入层包，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁③：不硬引用 transport 类。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void noHardReferenceToTransportClasses() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import com.alibaba.csp.sentinel.transport.")) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("SDK 不得硬引用 sentinel-transport-* 类（须反射探测，否则消费方未引 transport 时 NoClassDefFoundError），违规文件："
                + offenders, offenders.isEmpty());
    }

    /**
     * 门禁④：根包公共类型精确 0 个，全部类型按职责下沉到子包。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void rootPublicSurfaceExact() throws IOException {
        List<String> names = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (!isDirectRootFile(path)) {
                continue;
            }
            names.add(path.substring(path.lastIndexOf('/') + 1).replace(".java", ""));
        }
        Collections.sort(names);
        List<String> expected = new ArrayList<String>(ROOT_PUBLIC_TYPES);
        Collections.sort(expected);
        Assert.assertEquals("根包公共类型应精确为 " + expected + "（刻意为空），实际为 " + names,
                expected, names);
    }

    /**
     * 门禁⑤：源码为 Java 8 语法与 API。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void java8Compatibility() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            String code = stripComments(read(file));
            for (String token : JAVA9_TOKENS) {
                if (code.contains(token)) {
                    offenders.add(path + " -> " + token);
                }
            }
            if (Pattern.compile("instanceof\\s+[A-Za-z_][A-Za-z0-9_]*\\s+[a-z_]").matcher(code).find()) {
                offenders.add(path + " -> instanceof 模式匹配");
            }
            if (Pattern.compile("case\\s+[^:\\n]*->").matcher(code).find()) {
                offenders.add(path + " -> switch 表达式（Java 14+）");
            }
        }
        Assert.assertTrue("Java 8 不兼容字面量：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑥：测试源码离线——不得出现真实外网访问行为。
     *
     * <p>判据是**网络行为**而非 URL 字面量：测试夹具里的占位 URL（校验签名串 / 报文渲染）
     * 不发起任何请求，按字面量禁止会误报。本地回环 Socket 是允许的。</p>
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void testSourcesOfflineOnly() throws IOException {
        Assert.assertTrue("测试源码目录不存在，测试需在模块根目录执行：" + TEST_SOURCE_ROOT.toAbsolutePath(),
                Files.exists(TEST_SOURCE_ROOT));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(TEST_SOURCE_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        List<String> offenders = new ArrayList<>();
        for (Path file : files) {
            // 排除本门禁自身：它必然包含全部禁用词常量，自扫会恒定误报
            if (normalize(file).endsWith(SELF_FILE)) {
                continue;
            }
            String code = stripComments(read(file));
            for (String token : FORBIDDEN_NETWORK_CALLS) {
                if (code.contains(token)) {
                    offenders.add(normalize(file) + " -> " + token);
                }
            }
        }
        Assert.assertTrue("测试禁止真实外网访问（本地回环除外）：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑦：顶层 public 类型精确等于 {@link #PUBLIC_SURFACE}；主源码 public 类型声明总数与之一致
     * （含缩进声明的嵌套 public 类型，防止在类内新增 public 嵌套类型绕过顶层扫描）。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void publicSurfaceExact() throws IOException {
        List<String> names = new ArrayList<>();
        int declarations = 0;
        for (Path file : javaFiles()) {
            names.addAll(publicTypesOf(file));
            declarations += publicTypeDeclarationsOf(file);
        }
        Collections.sort(names);
        List<String> expected = new ArrayList<String>(PUBLIC_SURFACE);
        Collections.sort(expected);
        Assert.assertEquals("顶层 public 类型应精确为 " + expected, expected, names);
        Assert.assertEquals("主源码 public 类型声明总数应等于公共面数量（含嵌套 public 类型）",
                PUBLIC_SURFACE.size(), declarations);
    }

    /**
     * 门禁⑧：公共面签名锁定——插件只有 start/stop、拦截器只有 intercept，钩子保持 protected，
     * 降级 SPI 保持单抽象方法且返回 Object。
     *
     * @throws Exception 反射查找方法失败
     */
    @Test
    public void publicSurfaceSignatures() throws Exception {
        Assert.assertEquals("SentinelPlugin 的 public 方法应只有 start()/stop()",
                sorted("start()", "stop()"), publicMethodSignatures(SentinelPlugin.class));
        Assert.assertEquals("SentinelPlugin 的 public 构造器应只有 (Prop)",
                Collections.singletonList("SentinelPlugin(Prop)"), publicConstructorSignatures(SentinelPlugin.class));

        Assert.assertEquals("SentinelInterceptor 的 public 方法应只有 intercept(Invocation)",
                Collections.singletonList("intercept(Invocation)"),
                publicMethodSignatures(SentinelInterceptor.class));
        Assert.assertEquals("SentinelInterceptor 的 public 构造器应只有 (SentinelBlockHandler)",
                Collections.singletonList("SentinelInterceptor(SentinelBlockHandler)"),
                publicConstructorSignatures(SentinelInterceptor.class));
        Assert.assertTrue("argsOf 应仍是 protected 钩子", Modifier.isProtected(
                SentinelInterceptor.class.getDeclaredMethod("argsOf", Invocation.class).getModifiers()));
        Assert.assertTrue("resourceOf 应仍是 protected 钩子", Modifier.isProtected(
                SentinelInterceptor.class.getDeclaredMethod("resourceOf", Invocation.class).getModifiers()));

        Assert.assertNotNull("SentinelBlockHandler 应标注 @FunctionalInterface",
                SentinelBlockHandler.class.getAnnotation(FunctionalInterface.class));
        Assert.assertEquals("SentinelBlockHandler 应有且仅有一个抽象方法",
                Collections.singletonList("handle(SentinelBlockReason)"),
                abstractMethodSignatures(SentinelBlockHandler.class));
        Method handle = SentinelBlockHandler.class.getDeclaredMethod("handle", SentinelBlockReason.class);
        Assert.assertEquals("降级处理器应返回 Object", Object.class, handle.getReturnType());
    }

    /**
     * 判断是否为根包直接子文件：位于根包目录下且不含子目录层级。
     *
     * @param path 归一化后的源码路径
     * @return 为根包直接子文件时 {@code true}
     */
    private static boolean isDirectRootFile(String path) {
        int rootIndex = path.lastIndexOf(ROOT_PACKAGE);
        if (rootIndex < 0) {
            return false;
        }
        return !path.substring(rootIndex + ROOT_PACKAGE.length()).contains("/");
    }

    /**
     * 收集单个源文件中的顶层 public 类型全限定名：只匹配顶格声明的 public 类型，缩进声明的嵌套类型不在其列。
     *
     * @param file 源文件
     * @return 该文件内的顶层 public 类型全限定名
     * @throws IOException 读取源码失败
     */
    private static List<String> publicTypesOf(Path file) throws IOException {
        String code = stripComments(read(file));
        Matcher pkgMatcher = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(code);
        String pkg = pkgMatcher.find() ? pkgMatcher.group(1) : "";
        Matcher typeMatcher = Pattern
                .compile("(?m)^public\\s+(?:(?:final|abstract)\\s+)*(?:class|interface|enum|@interface)\\s+(\\w+)")
                .matcher(code);
        List<String> names = new ArrayList<>();
        while (typeMatcher.find()) {
            names.add(pkg.isEmpty() ? typeMatcher.group(1) : pkg + "." + typeMatcher.group(1));
        }
        return names;
    }

    /**
     * 统计单个源文件中 public 类型声明条数：包含缩进声明的嵌套类型，只统计类型声明本身。
     *
     * @param file 源文件
     * @return public 类型声明条数
     * @throws IOException 读取源码失败
     */
    private static int publicTypeDeclarationsOf(Path file) throws IOException {
        String code = stripComments(read(file));
        Matcher declarationMatcher = Pattern
                .compile("(?m)^\\s*public\\s+(?:(?:static|final|abstract)\\s+)*(?:class|interface|enum|@interface)\\s+\\w+")
                .matcher(code);
        int count = 0;
        while (declarationMatcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * 取类中声明的 public 方法签名（方法名 + 形参类型简单名，按字典序排序），防同名重载绕过。
     *
     * @param type 目标类
     * @return 排序后的 public 方法签名
     */
    private static List<String> publicMethodSignatures(Class<?> type) {
        List<String> signatures = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())) {
                signatures.add(signature(method.getName(), method.getParameterTypes()));
            }
        }
        Collections.sort(signatures);
        return signatures;
    }

    /**
     * 取类中声明的 public 构造器签名（类简单名 + 形参类型简单名，按字典序排序）。
     *
     * @param type 目标类
     * @return 排序后的 public 构造器签名
     */
    private static List<String> publicConstructorSignatures(Class<?> type) {
        List<String> signatures = new ArrayList<>();
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (Modifier.isPublic(constructor.getModifiers())) {
                signatures.add(signature(type.getSimpleName(), constructor.getParameterTypes()));
            }
        }
        Collections.sort(signatures);
        return signatures;
    }

    /**
     * 取接口中声明的抽象方法签名（方法名 + 形参类型简单名，按字典序排序）。
     *
     * @param type 目标接口
     * @return 排序后的抽象方法签名
     */
    private static List<String> abstractMethodSignatures(Class<?> type) {
        List<String> signatures = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isAbstract(method.getModifiers())) {
                signatures.add(signature(method.getName(), method.getParameterTypes()));
            }
        }
        Collections.sort(signatures);
        return signatures;
    }

    /**
     * 拼接「名称(形参类型简单名,...)」形式的签名。
     *
     * @param name   方法或构造器所属类型名
     * @param params 形参类型
     * @return 签名字符串
     */
    private static String signature(String name, Class<?>[] params) {
        StringBuilder signature = new StringBuilder(name).append('(');
        for (int i = 0; i < params.length; i++) {
            if (i > 0) {
                signature.append(',');
            }
            signature.append(params[i].getSimpleName());
        }
        return signature.append(')').toString();
    }

    /**
     * 构造排序后的签名列表，便于与 {@link #publicMethodSignatures(Class)} 比较。
     *
     * @param names 方法签名
     * @return 排序后的签名列表
     */
    private static List<String> sorted(String... names) {
        List<String> list = new ArrayList<String>(Arrays.asList(names));
        Collections.sort(list);
        return list;
    }

    /**
     * 剥离源码中的块注释与行注释，避免版权头与说明文字误报。
     *
     * @param content 源码全文
     * @return 剥离注释后的文本
     */
    private static String stripComments(String content) {
        String noBlock = content.replaceAll("(?s)/\\*.*?\\*/", "");
        return noBlock.replaceAll("(?m)^\\s*//.*$", "");
    }

    /**
     * 列出全部主源码文件（相对路径列表），并校验源码目录存在且非空。
     *
     * @return 主源码 Java 文件列表
     * @throws IOException 遍历目录失败
     */
    private static List<Path> javaFiles() throws IOException {
        Assert.assertTrue("源码目录不存在，测试需在模块根目录执行：" + SOURCE_ROOT.toAbsolutePath(), Files.exists(SOURCE_ROOT));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(SOURCE_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        Assert.assertFalse("未扫描到任何 Java 源码", files.isEmpty());
        return files;
    }

    /**
     * 把路径分隔符归一化为 {@code /}。
     *
     * @param path 源码路径
     * @return 归一化后的路径文本
     */
    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    /**
     * 以 UTF-8 读取文件全文。
     *
     * @param path 文件路径
     * @return 文件全文
     * @throws IOException 读取失败
     */
    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
