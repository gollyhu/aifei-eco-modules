/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.Assert;
import org.junit.Test;

/**
 * 最小门禁：公共面精确集合、时钟与事件号唯一落点、日志与框架引用白名单、零副作用与零生态依赖、
 * Java 8 与依赖边界、事件构造单点。
 *
 * <p>源码扫描先剥离注释再断言，避免说明文字误报；扫描根为模块根目录下的相对路径，
 * 故必须在模块根目录执行（surefire 的 workingDirectory 已固定）。</p>
 */
public class MinimalBoundaryTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private static final Path BASE = Paths.get("").toAbsolutePath();

    private static final Path MAIN = BASE.resolve("src/main/java");

    private static final Path TEST = BASE.resolve("src/test/java");

    private static final Path MAIN_PKG = MAIN.resolve("cn/hg/aifei/audit");

    private static final List<String> MAIN_FILES = Arrays.asList(
            "Audit.java", "AuditEvent.java", "AuditInterceptor.java", "AuditKit.java",
            "AuditPlugin.java", "AuditSink.java");

    private static final List<String> PUBLIC_TYPES = Arrays.asList(
            "Audit", "AuditEvent", "AuditInterceptor", "AuditKit", "AuditPlugin", "AuditSink");

    /**
     * 根包顶层文件与 public 类型精确匹配，且不得存在子包。
     *
     * @throws Exception 检查失败
     */
    @Test
    public void g01PublicSurfaceIsExactSetInSinglePackage() throws Exception {
        Set<String> names = new TreeSet<String>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(MAIN_PKG)) {
            for (Path path : stream) {
                if (path.toString().endsWith(".java")) {
                    names.add(path.getFileName().toString());
                } else if (Files.isDirectory(path)) {
                    Assert.fail("不得存在子包: " + path.getFileName());
                }
            }
        }
        Assert.assertEquals("根包顶层文件集合必须精确匹配", new TreeSet<String>(MAIN_FILES), names);

        Set<String> publics = new TreeSet<String>();
        for (String name : MAIN_FILES) {
            String typeName = name.substring(0, name.length() - ".java".length());
            Class<?> type = Class.forName("cn.hg.aifei.audit." + typeName);
            if (Modifier.isPublic(type.getModifiers())) {
                publics.add(typeName);
            }
        }
        Assert.assertEquals("public 顶层类型集合必须精确匹配", new TreeSet<String>(PUBLIC_TYPES),
                publics);
    }

    /**
     * 时钟与事件号只能定义在 AuditKit。
     *
     * @throws Exception 检查失败
     */
    @Test
    public void g02ClockAndEventIdHaveSingleDefinitionPoint() throws Exception {
        assertOnlyInMain("System.currentTimeMillis", "AuditKit.java");
        assertOnlyInMain("System.nanoTime", "AuditKit.java");
        assertOnlyInMain("UUID", "AuditKit.java");
    }

    /**
     * 框架与日志引用限定在三个文件，且禁标准输出与日志绑定。
     *
     * @throws Exception 检查失败
     */
    @Test
    public void g03LogAndFrameworkReferencesStayInThreeFiles() throws Exception {
        assertOnlyInMain("cn.aifei.log.", "AuditKit.java");
        for (Path file : javaFiles(MAIN)) {
            String text = stripComments(read(file));
            String relative = relativePath(file);
            if (!text.contains("cn.aifei.")) {
                continue;
            }
            Assert.assertTrue("框架引用只允许出现在接入与日志文件: " + relative,
                    "AuditPlugin.java".equals(relative) || "AuditInterceptor.java".equals(relative)
                            || "AuditKit.java".equals(relative));
        }
        String plugin = stripComments(read(MAIN_PKG.resolve("AuditPlugin.java")));
        Assert.assertTrue(plugin.contains("cn.aifei.aop.Aop"));
        Assert.assertTrue(plugin.contains("cn.aifei.plugin.Plugin"));
        String interceptor = stripComments(read(MAIN_PKG.resolve("AuditInterceptor.java")));
        Assert.assertTrue(interceptor.contains("cn.aifei.aop.Interceptor"));
        Assert.assertTrue(interceptor.contains("cn.aifei.aop.Invocation"));

        assertAbsentInMains("System.out", "禁止标准输出");
        assertAbsentInMains("System.err", "禁止标准错误输出");
        assertAbsentInMains("printStackTrace", "禁止 printStackTrace");
        assertAbsentInMains("org.slf4j.", "禁止日志绑定");
        assertAbsentInMains("log4j", "禁止日志绑定");
        assertAbsentInMains("logback", "禁止日志绑定");
    }

    /**
     * 主源码不得出现存储、线程、生态模块或已删子包引用。
     *
     * @throws Exception 检查失败
     */
    @Test
    public void g04NoSideEffectsAndNoEcosystemReferences() throws Exception {
        assertAbsentInMains("java.sql.", "禁止任何存储访问");
        String[] tokens = {"new Thread(", "Executors.", "ThreadPoolExecutor", "ForkJoinPool",
                "java.util.Timer", "ScheduledExecutorService"};
        for (int i = 0; i < tokens.length; i++) {
            assertAbsentInMains(tokens[i], "禁止线程 / 线程池 / 定时器");
        }
        assertAbsentInMains("cn.aifei.vip.", "禁止会员模块引用");
        String[] modules = {"cn.hg.aifei.satoken", "cn.hg.aifei.mq", "cn.hg.aifei.trace",
                "cn.hg.aifei.cache", "cn.hg.aifei.lock", "cn.hg.aifei.sentinel", "cn.hg.aifei.weixin",
                "cn.hg.aifei.oss", "cn.hg.aifei.job", "cn.hg.aifei.http", "cn.hg.aifei.id",
                "cn.hg.aifei.excel", "cn.hg.aifei.websocket", "cn.hg.aifei.audit.spi",
                "cn.hg.aifei.audit.internal", "cn.hg.aifei.audit.aifei"};
        for (int i = 0; i < modules.length; i++) {
            assertAbsentInMains(modules[i], "禁止生态模块或已删除子包引用");
        }
    }

    /**
     * 源码与 pom 满足 Java 8 语法与依赖边界。
     *
     * @throws Exception 检查失败
     */
    @Test
    public void g05Java8SyntaxAndDependencyBoundary() throws Exception {
        Pattern[] patterns = {
                Pattern.compile("\\bvar\\s+[A-Za-z_$]\\w*\\s*="),
                Pattern.compile("\\brecord\\s+[A-Z]\\w*\\s*\\("),
                Pattern.compile("\\bsealed\\s+(class|interface)\\b")};
        String[] tokens = {"\"\"\"", "List.of(", "Map.of(", "Set.of("};
        for (Path root : Arrays.asList(MAIN, TEST)) {
            for (Path file : javaFiles(root)) {
                String text = stripComments(read(file));
                for (int i = 0; i < patterns.length; i++) {
                    Assert.assertFalse("Java 8 不允许该语法: " + file,
                            patterns[i].matcher(text).find());
                }
                for (int i = 0; i < tokens.length; i++) {
                    Assert.assertFalse("Java 8 不允许该语法（" + tokens[i] + "）: " + file,
                            text.contains(tokens[i]));
                }
            }
        }
        String pom = read(BASE.resolve("pom.xml"));
        Assert.assertTrue("编译源版本必须为 1.8", pom.contains("<maven.compiler.source>1.8<"));
        Assert.assertTrue("编译目标版本必须为 1.8", pom.contains("<maven.compiler.target>1.8<"));
        Assert.assertTrue("框架依赖必须为 provided", pom.contains("<scope>provided</scope>"));
        Assert.assertTrue("测试依赖必须为 test", pom.contains("<scope>test</scope>"));
        // BOM import + cn.aifei:aifei + junit:junit，恰三项，无第三方 compile / runtime 依赖
        Assert.assertEquals("依赖块只应声明 BOM、框架与 junit 三项", 3, count(pom, "<dependency>"));
        Assert.assertTrue("测试依赖必须为 junit", pom.contains("<artifactId>junit</artifactId>"));
        Assert.assertFalse("不得引入第三方编译依赖", pom.contains("compile</scope>"));
    }

    /**
     * 事件构造单点在 AuditKit，拦截器仅无参公开构造，分类值对象只读。
     *
     * @throws Exception 检查失败
     */
    @Test
    public void g06EventConstructionHasSinglePointAndCategoryTypesStayReadOnly() throws Exception {
        String owner = "AuditKit.java";
        for (Path file : javaFiles(MAIN)) {
            if (stripComments(read(file)).contains("new AuditEvent(")) {
                Assert.assertEquals("new AuditEvent( 只允许出现在事件组装唯一落点", owner,
                        relativePath(file));
            }
        }
        Assert.assertTrue("AuditKit 必须真实构造事件",
                stripComments(read(MAIN_PKG.resolve(owner))).contains("new AuditEvent("));

        Constructor<?>[] constructors = AuditInterceptor.class.getConstructors();
        Assert.assertEquals("AuditInterceptor 恰有一个 public 构造器", 1, constructors.length);
        Assert.assertEquals("AuditInterceptor 构造器必须无参",
                0, constructors[0].getParameterTypes().length);

        String[] categories = {"Identity", "Actor", "ActionInfo", "Source", "Outcome", "Params"};
        for (int i = 0; i < categories.length; i++) {
            Class<?> type = Class.forName("cn.hg.aifei.audit.AuditEvent$" + categories[i]);
            int modifiers = type.getModifiers();
            Assert.assertTrue("分类值对象必须 public static final: " + categories[i],
                    Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers)
                            && Modifier.isFinal(modifiers));
            Assert.assertEquals("分类值对象不得有嵌套类型: " + categories[i], 0,
                    type.getDeclaredClasses().length);
            Field[] fields = type.getDeclaredFields();
            Assert.assertTrue("分类值对象应有实例字段: " + categories[i], fields.length > 0);
            for (int j = 0; j < fields.length; j++) {
                Assert.assertTrue("分类字段必须 private final: " + categories[i],
                        Modifier.isPrivate(fields[j].getModifiers())
                                && Modifier.isFinal(fields[j].getModifiers()));
            }
            Method[] methods = type.getDeclaredMethods();
            for (int j = 0; j < methods.length; j++) {
                String name = methods[j].getName();
                Assert.assertFalse("分类值对象不得有 setter: " + name,
                        name.startsWith("set") && methods[j].getParameterTypes().length == 1);
                Assert.assertFalse("分类值对象不得有 Builder 方法: " + name, "builder".equals(name));
            }
        }
    }

    /**
     * 统计片段出现次数。
     *
     * @param text  文本
     * @param token 片段
     * @return 次数
     */
    private static int count(String text, String token) {
        int count = 0;
        int from = 0;
        int index;
        while ((index = text.indexOf(token, from)) >= 0) {
            count++;
            from = index + token.length();
        }
        return count;
    }

    /**
     * 取相对包根的源码路径（统一 {@code /} 分隔）。
     *
     * @param file 源码文件
     * @return 相对路径
     */
    private static String relativePath(Path file) {
        return MAIN_PKG.relativize(file).toString().replace('\\', '/');
    }

    /**
     * 按 UTF-8 读取文件全文。
     *
     * @param file 文件
     * @return 全文
     * @throws IOException 读取失败
     */
    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), UTF8);
    }

    /**
     * 列出源码文件；门禁用例自身存放了全部被禁字面量，作为被测对象豁免。
     *
     * @param root 扫描根
     * @return 源码文件
     * @throws IOException 遍历失败
     */
    private static List<Path> javaFiles(Path root) throws IOException {
        List<Path> files = new ArrayList<Path>();
        if (!Files.isDirectory(root)) {
            return files;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.getFileName().toString().equals("MinimalBoundaryTest.java"))
                    .forEach(path -> files.add(path));
        }
        return files;
    }

    /**
     * 断言主源码（剥离注释后）不含指定片段。
     *
     * @param token  片段
     * @param reason 断言说明
     * @throws IOException 读取失败
     */
    private static void assertAbsentInMains(String token, String reason) throws IOException {
        for (Path file : javaFiles(MAIN)) {
            Assert.assertFalse(reason + "（" + token + "）: " + file,
                    stripComments(read(file)).contains(token));
        }
    }

    /**
     * 断言片段只在指定文件出现，且该文件确实含此片段。
     *
     * @param token            片段
     * @param expectedRelative 期望所在文件
     * @throws IOException 读取失败
     */
    private static void assertOnlyInMain(String token, String expectedRelative) throws IOException {
        for (Path file : javaFiles(MAIN)) {
            String relative = relativePath(file);
            if (stripComments(read(file)).contains(token)) {
                Assert.assertEquals("唯一定义点: " + token, expectedRelative, relative);
            }
        }
        String expected = stripComments(read(MAIN_PKG.resolve(expectedRelative)));
        Assert.assertTrue("唯一定义点必须真实存在: " + token, expected.contains(token));
    }

    /**
     * 剥离行注释与块注释（保留字符串字面量，供字面量断言使用）。
     *
     * @param source 源码
     * @return 剥离注释后的文本
     */
    private static String stripComments(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (c == '/' && i + 1 < source.length() && source.charAt(i + 1) == '/') {
                while (i < source.length() && source.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < source.length() && source.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < source.length()
                        && !(source.charAt(i) == '*' && source.charAt(i + 1) == '/')) {
                    i++;
                }
                i += 2;
            } else if (c == '"') {
                out.append(c);
                i++;
                while (i < source.length()) {
                    char d = source.charAt(i);
                    out.append(d);
                    i++;
                    if (d == '\\' && i < source.length()) {
                        out.append(source.charAt(i));
                        i++;
                    } else if (d == '"') {
                        break;
                    }
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }
}
