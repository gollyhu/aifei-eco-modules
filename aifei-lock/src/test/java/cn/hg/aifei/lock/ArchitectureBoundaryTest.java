/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.lock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
import org.junit.Test;

/**
 * 架构门禁：以源码文本扫描与反射断言包边界与公共面大小，不得为兼容错误用法而放宽。
 *
 * <pre>
 * ① cn.hg.aifei.cache.* 只允许出现在 lock/cache 包
 * ② cn.aifei.*（框架类型）只允许出现在 lock/aifei 包，唯一例外是日志门面 cn.aifei.log
 * ③ 根包公共面精确：根包直属 .java 文件名集合固定，正文不含存储与序列化实现标识符与非日志门面的
 *    cn.aifei.*，三类的公共方法、构造器与父类精确
 * ④ 源码限 Java 8 语法：按词表扫描 Java 9+ 集合工厂、text block、var / record / sealed 声明、
 *    instanceof 模式匹配
 * ⑤ 异常消息字面量只允许出现在 internal/LockErrors.java
 * ⑥ 测试源码离线：剥离注释后不得出现 http(s) 地址字面量
 * </pre>
 *
 * <p>扫描对象为 {@code src/main/java} 下全部 {@code .java}，门禁⑥另扫 {@code src/test/java}，
 * 因此本测试必须在模块根目录内执行。</p>
 */
public class ArchitectureBoundaryTest {

    /**
     * 主源码根目录，相对模块根。
     */
    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    /**
     * cache 类型的唯一允许包。
     */
    private static final String CACHE_PACKAGE = "cn/hg/aifei/lock/cache/";

    /**
     * 框架类型的唯一允许包。
     */
    private static final String BRIDGE_PACKAGE = "cn/hg/aifei/lock/aifei/";

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/lock/";

    /**
     * 允许出现在任意包的框架类型前缀。
     */
    private static final String LOG_PACKAGE = "import cn.aifei.log.";

    /**
     * 测试源码根目录，相对模块根（门禁⑥用）。
     */
    private static final Path TEST_SOURCE_ROOT = Paths.get("src/test/java");

    /**
     * 根包直属文件的精确文件名集合（门禁③用）。
     */
    private static final List<String> ROOT_PUBLIC_FILES =
            Arrays.asList("Lock.java", "LockKit.java", "LockException.java");

    /**
     * 根包文件正文中禁止出现的存储与序列化实现标识符（门禁③用）。
     *
     * <p>日志门面 {@code cn.aifei.log.Log} 是门禁②显式允许的例外，故不在清单内。</p>
     */
    private static final List<String> FORBIDDEN_IN_ROOT_FILES = Arrays.asList(
            "cn.hg.aifei.cache", "redis.clients.", "org.apache.fury");

    /**
     * 根包文件中禁止出现的非日志门面框架类型（门禁③用）。
     */
    private static final Pattern NON_LOG_FRAMEWORK = Pattern.compile("cn\\.aifei\\.(?!log\\.)");

    /**
     * Lock 的公共方法签名集合（门禁③用）。
     */
    private static final List<String> LOCK_PUBLIC_METHODS = Arrays.asList(
            "close()void", "name()java.lang.String", "release()boolean", "renew()boolean");

    /**
     * LockKit 的公共方法签名集合（门禁③用）。
     */
    private static final List<String> LOCKKIT_PUBLIC_METHODS = Arrays.asList(
            "tryLock(java.lang.String,java.time.Duration)cn.hg.aifei.lock.Lock",
            "tryLock(java.lang.String,java.time.Duration,java.time.Duration)cn.hg.aifei.lock.Lock",
            "withLock(java.lang.String,java.time.Duration,java.util.function.Supplier)java.lang.Object");

    /**
     * LockException 的公共构造器签名集合（门禁③用）。
     */
    private static final List<String> LOCK_EXCEPTION_CONSTRUCTORS = Arrays.asList(
            "(java.lang.String)", "(java.lang.String,java.lang.Throwable)");

    /**
     * Java 8 不兼容的集合工厂与 text block 字面量（门禁④用）。
     */
    private static final List<String> JAVA9_TOKENS = Arrays.asList(
            "List.of(", "Map.of(", "Set.of(", "\"\"\"");

    /**
     * Java 8 不兼容的声明形式（门禁④用；带词边界，避免误伤同名标识符）。
     */
    private static final List<Pattern> JAVA9_PATTERNS = Arrays.asList(
            Pattern.compile("\\bvar\\s+[A-Za-z_]"),
            Pattern.compile("\\brecord\\s+[A-Za-z_]"),
            Pattern.compile("\\bsealed\\s+(class|interface)"),
            Pattern.compile("instanceof\\s+[A-Za-z_][A-Za-z0-9_]*\\s+[a-z_]"));

    /**
     * 异常消息字面量的唯一允许文件（门禁⑤用）。
     */
    private static final String ERRORS_FILE = "cn/hg/aifei/lock/internal/LockErrors.java";

    /**
     * 门禁①：cache 类型只允许出现在 cache 实现包。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void cacheTypesOnlyInCachePackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("cn.hg.aifei.cache") && !normalize(file).contains(CACHE_PACKAGE)) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("cn.hg.aifei.cache.* 只允许出现在 " + CACHE_PACKAGE + "，违规文件：" + offenders,
                offenders.isEmpty());
    }

    /**
     * 门禁②：框架类型只允许出现在接入包，日志门面例外。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void frameworkTypesOnlyInBridgePackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (hasFrameworkImport(read(file)) && !normalize(file).contains(BRIDGE_PACKAGE)) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("cn.aifei.*（日志门面除外）只允许出现在 " + BRIDGE_PACKAGE + "，违规文件：" + offenders,
                offenders.isEmpty());
    }

    /**
     * 门禁③：根包公共面精确——文件集合、正文标识符、公共方法 / 构造器 / 父类。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void rootPublicSurfaceExact() throws IOException {
        List<String> rootFiles = new ArrayList<>();
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (!isDirectRootFile(path)) {
                continue;
            }
            String fileName = path.substring(path.lastIndexOf('/') + 1);
            rootFiles.add(fileName);
            String code = stripComments(read(file));
            for (String forbidden : FORBIDDEN_IN_ROOT_FILES) {
                if (code.contains(forbidden)) {
                    offenders.add(fileName + " -> " + forbidden);
                }
            }
            if (NON_LOG_FRAMEWORK.matcher(code).find()) {
                offenders.add(fileName + " -> 非日志门面的 cn.aifei.*");
            }
        }
        Collections.sort(rootFiles);
        assertEquals("根包直属 .java 应精确为 " + sorted(ROOT_PUBLIC_FILES) + "，实际为 " + rootFiles,
                sorted(ROOT_PUBLIC_FILES), rootFiles);
        assertTrue("根包文件正文不得含存储 / 序列化实现标识符与非日志门面框架类型：" + offenders,
                offenders.isEmpty());

        assertEquals("Lock 的公共方法应精确为 " + sorted(LOCK_PUBLIC_METHODS),
                sorted(LOCK_PUBLIC_METHODS), publicMethodSignatures(Lock.class));
        assertTrue("Lock 不得有 public 构造器：" + publicConstructorSignatures(Lock.class),
                publicConstructorSignatures(Lock.class).isEmpty());
        assertEquals("LockKit 的公共方法应精确为 " + sorted(LOCKKIT_PUBLIC_METHODS),
                sorted(LOCKKIT_PUBLIC_METHODS), publicMethodSignatures(LockKit.class));
        assertTrue("LockKit 的公共方法必须全为静态", publicMethodsAllStatic(LockKit.class));
        assertEquals("LockException 的父类应为 RuntimeException",
                RuntimeException.class, LockException.class.getSuperclass());
        assertEquals("LockException 的公共构造器应精确为 " + sorted(LOCK_EXCEPTION_CONSTRUCTORS),
                sorted(LOCK_EXCEPTION_CONSTRUCTORS), publicConstructorSignatures(LockException.class));
    }

    /**
     * 门禁④：按词表扫描 Java 9+ 语法与集合工厂；词表之外的 Java 9+ API 不在扫描范围内
     * （{@code -source} / {@code target} 1.8 不限制 JDK 自带 API），编码时不得使用。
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
            for (Pattern pattern : JAVA9_PATTERNS) {
                if (pattern.matcher(code).find()) {
                    offenders.add(path + " -> " + pattern.pattern());
                }
            }
        }
        assertTrue("Java 8 不兼容字面量：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑤：异常消息字面量只允许出现在 internal/LockErrors.java。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void errorMessagesOnlyInErrors() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (path.endsWith(ERRORS_FILE)) {
                continue;
            }
            String code = stripComments(read(file));
            if (Pattern.compile("new\\s+(LockException|IllegalStateException|IllegalArgumentException)"
                    + "\\s*\\(\\s*\"").matcher(code).find()) {
                offenders.add(path);
            }
        }
        assertTrue("异常消息字面量只允许在 " + ERRORS_FILE + "：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑥：测试源码离线——剥离注释后不得出现 http(s) 地址字面量。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void testSourcesOfflineOnly() throws IOException {
        assertTrue("测试源码目录不存在，测试需在模块根目录执行：" + TEST_SOURCE_ROOT.toAbsolutePath(),
                Files.exists(TEST_SOURCE_ROOT));
        List<String> offenders = new ArrayList<>();
        Pattern url = Pattern.compile("https?://");
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(TEST_SOURCE_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        for (Path file : files) {
            String code = stripComments(read(file));
            Matcher matcher = url.matcher(code);
            if (matcher.find()) {
                offenders.add(normalize(file) + " -> " + matcher.group());
            }
        }
        assertTrue("测试禁止外网地址：" + offenders, offenders.isEmpty());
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
     * 收集主源码下全部 Java 文件。
     *
     * @return Java 源码文件列表
     * @throws IOException 遍历目录失败
     */
    private static List<Path> javaFiles() throws IOException {
        assertTrue("源码目录不存在，测试需在模块根目录执行：" + SOURCE_ROOT.toAbsolutePath(),
                Files.exists(SOURCE_ROOT));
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
     * 判断源码是否引用了框架类型；日志门面允许出现在任意包。
     *
     * @param content 源码全文
     * @return 含非本模块且非日志门面的 aifei import 时 {@code true}
     */
    private static boolean hasFrameworkImport(String content) {
        for (String raw : content.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("import cn.aifei.") && !line.startsWith(LOG_PACKAGE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取公共方法签名（名称 + 参数类型 + 返回类型），并按签名排序。
     *
     * @param type 目标类型
     * @return 排序后的公共方法签名列表
     */
    private static List<String> publicMethodSignatures(Class<?> type) {
        List<String> signatures = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers())) {
                signatures.add(method.getName() + argumentTypes(method.getParameterTypes())
                        + method.getReturnType().getName());
            }
        }
        Collections.sort(signatures);
        return signatures;
    }

    /**
     * 取公共构造器签名（括号包围的参数类型），并按签名排序。
     *
     * @param type 目标类型
     * @return 排序后的公共构造器签名列表
     */
    private static List<String> publicConstructorSignatures(Class<?> type) {
        List<String> signatures = new ArrayList<>();
        for (Constructor<?> constructor : type.getConstructors()) {
            signatures.add(argumentTypes(constructor.getParameterTypes()));
        }
        Collections.sort(signatures);
        return signatures;
    }

    /**
     * 判断类型的公共方法是否全为静态。
     *
     * @param type 目标类型
     * @return 全部公共方法为静态时 {@code true}
     */
    private static boolean publicMethodsAllStatic(Class<?> type) {
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !Modifier.isStatic(method.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    /**
     * 拼装参数类型列表，形如 {@code (java.lang.String,java.time.Duration)}。
     *
     * @param parameterTypes 参数类型数组
     * @return 括号包围的逗号分隔类型名
     */
    private static String argumentTypes(Class<?>[] parameterTypes) {
        StringBuilder builder = new StringBuilder("(");
        for (int i = 0; i < parameterTypes.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(parameterTypes[i].getName());
        }
        return builder.append(')').toString();
    }

    /**
     * 返回排序后的副本，便于精确比较名称与签名集合。
     *
     * @param values 原列表
     * @return 排序后的新列表
     */
    private static List<String> sorted(List<String> values) {
        List<String> copy = new ArrayList<>(values);
        Collections.sort(copy);
        return copy;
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
