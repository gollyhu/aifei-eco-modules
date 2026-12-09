/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
import org.junit.Test;

/**
 * 架构门禁：内核绑定收敛与公共面锁定。
 *
 * <pre>
 * ① 不存在 cn.aifei.vip.* 与 io.undertow.* 的 import（对 arch / undertow 零依赖）
 * ② 不存在 java.sql.* 的 import（多租户反查归应用侧）
 * ③ cn.aifei.core.* 的 import 只允许出现在 cn.hg.aifei.weixin.aifei 包
 * ④ 接入层包存在且含唯一边界类 WeixinHandler
 * ⑤ 根包公共类型精确 4 个（MsgHandler / MsgUtil / WxApiConfig / WxConsts）
 * ⑥ 源码为 Java 8 语法与 API（不得出现 Java 9+ 集合工厂、var、模式匹配、record 等）
 * ⑦ 测试源码离线：剥离注释后只允许本地地址与作为断言数据出现的微信官方域名
 * </pre>
 */
public class KernelBindingTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    private static final Path TEST_SOURCE_ROOT = Paths.get("src/test/java");

    private static final String AIFEI_BRIDGE_PACKAGE = "cn/hg/aifei/weixin/aifei/";

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/weixin/";

    /**
     * 根包公共类型的精确名称集合（门禁⑤用）。
     */
    private static final List<String> ROOT_PUBLIC_TYPES =
            Arrays.asList("MsgHandler", "MsgUtil", "WxApiConfig", "WxConsts");

    /**
     * Java 8 不兼容的源码字面量（门禁⑥用）。
     *
     * <p>注意 {@code switch (} 在 Java 8 完全合法（传统 switch 语句），故不在此列；
     * Java 14+ 的 switch 表达式由 {@code case ... ->} 箭头形式单独检测。</p>
     */
    private static final List<String> JAVA9_TOKENS = Arrays.asList(
            "List.of(", "Map.of(", "Set.of(", "var ", "record ", "sealed ");

    /**
     * 测试禁止的真实网络行为（门禁⑦用）。
     *
     * <p>本地回环 {@code ServerSocket} / {@code Socket} 不在此列——它们不构成外网依赖。</p>
     */
    private static final List<String> FORBIDDEN_NETWORK_CALLS = Arrays.asList(
            "openConnection(", "openStream(", "HttpURLConnection", "HttpClient.newHttpClient",
            "URLConnection");

    /**
     * 本门禁自身路径（门禁⑦用）：它包含全部禁用词常量，自扫会恒定误报。
     */
    private static final String SELF_FILE = "KernelBindingTest.java";

    @Test
    public void noArchOrUndertowReference() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String content = read(file);
            if (content.contains("cn.aifei.vip.") || content.contains("io.undertow.")) {
                offenders.add(file.toString());
            }
        }
        assertTrue("SDK 不得依赖 arch 或 undertow，违规文件：" + offenders, offenders.isEmpty());
    }

    @Test
    public void noSqlReference() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import java.sql.")) {
                offenders.add(file.toString());
            }
        }
        assertTrue("SDK 禁止直连数据库（多租户反查归应用侧），违规文件：" + offenders, offenders.isEmpty());
    }

    @Test
    public void kernelCoreImportOnlyInAifeiPackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles()) {
            String content = read(file);
            if (content.contains("import cn.aifei.core.") && !normalize(file).contains(AIFEI_BRIDGE_PACKAGE)) {
                offenders.add(file.toString());
            }
        }
        assertTrue("cn.aifei.core.* 只允许出现在 cn.hg.aifei.weixin.aifei 包，违规文件：" + offenders, offenders.isEmpty());
    }

    @Test
    public void aifeiBridgePackageExists() throws IOException {
        assertTrue("接入层包不应为空", Files.exists(SOURCE_ROOT.resolve(AIFEI_BRIDGE_PACKAGE)));
        assertFalse("唯一边界类 WeixinHandler 应存在于接入层包",
                javaFiles().stream().noneMatch(p -> normalize(p).contains(AIFEI_BRIDGE_PACKAGE + "WeixinHandler.java")));
    }

    /**
     * 门禁⑤：根包公共类型精确 4 个且名称固定，防止实现类继续涌入根包。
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
        assertEquals("根包公共类型应精确为 " + expected + "，实际为 " + names, expected, names);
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
        assertTrue("Java 8 不兼容字面量：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑦：测试源码离线——不得出现真实外网访问行为。
     *
     * <p>判据是**网络行为**而非 URL 字面量：测试报文样例里大量出现
     * {@code http://a} / {@code https://demo} 这类占位 URL（用于校验签名串与 XML 渲染），
     * 它们不发起任何请求，按字面量禁止会误报。真正需要禁止的是
     * {@code openConnection} / {@code openStream} / {@code HttpURLConnection} 等会建连的调用。</p>
     *
     * <p>本地回环（{@code new ServerSocket(0)} / {@code 127.0.0.1}）是允许的，
     * 它用于验证失败路径与回环服务，不构成外网依赖。</p>
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void testSourcesOfflineOnly() throws IOException {
        assertTrue("测试源码目录不存在，测试需在模块根目录执行：" + TEST_SOURCE_ROOT.toAbsolutePath(),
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
        assertTrue("测试禁止真实外网访问（本地回环除外）：" + offenders, offenders.isEmpty());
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

    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
