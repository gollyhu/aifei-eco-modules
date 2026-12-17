/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.satoken;

import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 架构门禁：分层边界收敛与公共面锁定。
 *
 * <pre>
 * ① cn.aifei.aop.* 只允许出现在 satoken/aifei 包
 * ② io.undertow.* 只允许出现在 satoken/undertow 包
 * ③ cn.hg.aifei.cache.* 只允许出现在 satoken/dao 包
 * ④ 不存在 arch / sql 引用
 * ⑤ 根包不直接放置任何公共类型（均归属 aifei / undertow / dao / spi / internal）
 * ⑥ 源码为 Java 8 语法与 API
 * ⑦ 测试源码离线：不得出现真实外网访问行为
 * </pre>
 */
public class KernelBindingTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    private static final Path TEST_SOURCE_ROOT = Paths.get("src/test/java");

    private static final String AIFEI_BRIDGE_PACKAGE = "cn/hg/aifei/satoken/aifei/";
    private static final String UNDERTOW_BRIDGE_PACKAGE = "cn/hg/aifei/satoken/undertow/";
    private static final String DAO_PACKAGE = "cn/hg/aifei/satoken/dao/";

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/satoken/";

    /**
     * 根包直接子文件的精确名称集合（门禁⑤用）：根包不直接放置任何类型。
     */
    private static final List<String> ROOT_PUBLIC_TYPES = Collections.emptyList();

    /**
     * Java 8 不兼容的源码字面量（门禁⑥用）。
     *
     * <p>{@code switch (} 在 Java 8 合法（传统 switch 语句），不在此列；
     * Java 14+ 的 switch 表达式由 {@code case ... ->} 箭头形式单独检测。</p>
     */
    private static final List<String> JAVA9_TOKENS = Arrays.asList(
            "List.of(", "Map.of(", "Set.of(", "var ", "record ", "sealed ");

    /**
     * 测试禁止的真实网络行为（门禁⑦用）；本地回环 Socket 不构成外网依赖。
     */
    private static final List<String> FORBIDDEN_NETWORK_CALLS = Arrays.asList(
            "openConnection(", "openStream(", "HttpURLConnection", "HttpClient.newHttpClient",
            "URLConnection");

    /**
     * 本门禁自身路径（门禁⑦用）：它包含全部禁用词常量，自扫会恒定误报。
     */
    private static final String SELF_FILE = "KernelBindingTest.java";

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

    @Test
    public void undertowImportOnlyInUndertowPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import io.undertow.") && !normalize(file).contains(UNDERTOW_BRIDGE_PACKAGE)) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("io.undertow.* 只允许出现在桥接层包，违规文件：" + offenders, offenders.isEmpty());
    }

    @Test
    public void cacheImportOnlyInDaoPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import cn.hg.aifei.cache.") && !normalize(file).contains(DAO_PACKAGE)) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("cn.hg.aifei.cache.* 只允许出现在持久层包，违规文件：" + offenders, offenders.isEmpty());
    }

    @Test
    public void noArchOrSqlReference() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String content = read(file);
            if (content.contains("cn.aifei.vip.") || content.contains("java.sql.")) {
                offenders.add(file.toString());
            }
        }
        Assert.assertTrue("SDK 不得依赖 arch / sql，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑤：根包不直接放置任何类型，防止实现类涌入根包。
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
        Assert.assertEquals("根包公共类型应精确为 " + expected + "，实际为 " + names, expected, names);
    }

    /**
     * 门禁⑥：源码为 Java 8 语法与 API。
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
     * 门禁⑦：测试源码离线——不得出现真实外网访问行为。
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
     * 剥离源码中的块注释与行注释，避免版权头与说明文字误报。
     *
     * @param content 源码全文
     * @return 剥离注释后的文本
     */
    private static String stripComments(String content) {
        String noBlock = content.replaceAll("(?s)/\\*.*?\\*/", "");
        return noBlock.replaceAll("(?m)^\\s*//.*$", "");
    }

    private static List<Path> javaFiles() throws IOException {
        Assert.assertTrue("源码目录不存在，测试需在模块根目录执行：" + SOURCE_ROOT.toAbsolutePath(),
                Files.exists(SOURCE_ROOT));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(SOURCE_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        Assert.assertFalse("未扫描到任何 Java 源码", files.isEmpty());
        return files;
    }

    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
