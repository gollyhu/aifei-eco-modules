/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * 架构门禁：以源码文本扫描断言包边界、公共面规模、依赖面与协议保留项，不得为兼容错误用法而放宽。
 *
 * <pre>
 * ① 全模块禁止 org.java_websocket（第三方 WebSocket 传输库无任何包可豁免）
 * ② import cn.aifei.*（除 cn.hg.aifei.websocket.*）只允许出现在 cn.hg.aifei.websocket.aifei 包
 * ③ 全模块禁止 import java.sql.
 * ④ 接入包非空且两个 Plugin 文件（WebSocketClientPlugin.java / WebSocketServerPlugin.java）存在
 * ⑤ 根包公共类型精确 9 个、类型名单固定，且不存在 spi 包
 * ⑥ 根包只有一个异常类型 WebSocketException
 * ⑦ internal 为单层包，不再有 internal.jdk 子包
 * ⑧ 已删除的 7 个历史类型不再出现在主源码中
 * ⑨ pom 不再声明 aifei-tools 与第三方 WebSocket 库依赖
 * ⑩ wss 主机名校验调用保留在 JdkSocketUtil
 * </pre>
 *
 * <p>扫描对象为 {@code src/main/java} 下全部 {@code .java}（依赖面与协议保留项另读 {@code pom.xml} 与对应源文件），
 * 因此本测试必须在模块根目录（{@code aifei-websocket}）内执行。</p>
 */
public class ArchitectureBoundaryTest {

    /**
     * 主源码根目录，相对模块根。
     */
    private static final Path SOURCE_ROOT = Paths.get("src/main/java");

    /**
     * 模块构建文件，相对模块根。
     */
    private static final Path POM = Paths.get("pom.xml");

    /**
     * 框架类型唯一允许出现的接入包。
     */
    private static final String BRIDGE_PACKAGE = "cn/hg/aifei/websocket/aifei/";

    /**
     * 根包目录（相对 {@code src/main/java}）。
     */
    private static final String ROOT_PACKAGE = "cn/hg/aifei/websocket/";

    /**
     * 内部实现包目录（相对 {@code src/main/java}）。
     */
    private static final String INTERNAL_PACKAGE = ROOT_PACKAGE + "internal/";

    /**
     * 根包公共类型的期望个数。
     */
    private static final int EXPECTED_PUBLIC_TYPES = 9;

    /**
     * 根包公共类型的完整名单（文件名）。
     */
    private static final List<String> EXPECTED_ROOT_TYPE_FILES = Arrays.asList(
            "WebSocketClient.java",
            "ClientListener.java",
            "WebSocketServer.java",
            "ServerListener.java",
            "WebSocketSession.java",
            "ClientConfig.java",
            "ServerConfig.java",
            "WebSocketException.java",
            "WebSocketUtil.java");

    /**
     * 已删除的历史类型文件（相对 {@code src/main/java}）。
     */
    private static final List<String> REMOVED_TYPE_FILES = Arrays.asList(
            ROOT_PACKAGE + "Message.java",
            ROOT_PACKAGE + "MessageCodec.java",
            ROOT_PACKAGE + "ConnectionState.java",
            ROOT_PACKAGE + "WebSocketConfig.java",
            ROOT_PACKAGE + "WebSocketCodecException.java",
            ROOT_PACKAGE + "WebSocketConnectionException.java",
            INTERNAL_PACKAGE + "MessageCodecs.java");

    /**
     * 门禁①：全模块不得出现第三方 WebSocket 传输库。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void noJavaWebsocketReference() throws IOException {
        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles()) {
            if (read(file).contains("org.java_websocket")) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("全模块不得出现 org.java_websocket，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁②：框架类型只允许出现在接入包，业务共享层不得绑定 aifei 内核。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void frameworkOnlyInBridgePackage() throws IOException {
        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles()) {
            if (hasFrameworkImport(read(file)) && !normalize(file).contains(BRIDGE_PACKAGE)) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("import cn.aifei.*（除 cn.hg.aifei.websocket.*）只允许出现在 " + BRIDGE_PACKAGE
                + "，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁③：全模块不得引用 JDBC（本模块不承担数据库职责）。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void noSqlReference() throws IOException {
        List<String> offenders = new ArrayList<String>();
        for (Path file : javaFiles()) {
            if (read(file).contains("import java.sql.")) {
                offenders.add(normalize(file));
            }
        }
        assertTrue("不得出现 import java.sql.，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁④：接入包存在且非空，两个装配入口文件齐备。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void aifeiBridgePackageExists() throws IOException {
        assertTrue("接入层包不应为空", Files.isDirectory(SOURCE_ROOT.resolve(BRIDGE_PACKAGE)));

        List<String> files = new ArrayList<String>();
        for (Path file : javaFiles()) {
            files.add(normalize(file));
        }
        assertTrue("WebSocketClientPlugin 应存在于接入层包",
                containsSuffix(files, BRIDGE_PACKAGE + "WebSocketClientPlugin.java"));
        assertTrue("WebSocketServerPlugin 应存在于接入层包",
                containsSuffix(files, BRIDGE_PACKAGE + "WebSocketServerPlugin.java"));
    }

    /**
     * 门禁⑤：根包公共类型精确 9 个、名单固定，且不存在 {@code spi} 包。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void publicSurfaceExact() throws IOException {
        List<String> rootTypes = new ArrayList<String>();
        List<String> spiFiles = new ArrayList<String>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (path.contains("/spi/")) {
                spiFiles.add(path);
            }
            if (isDirectRootFile(path)) {
                rootTypes.add(path.substring(path.lastIndexOf('/') + 1));
            }
        }
        assertTrue("不再有 spi 包，违规文件：" + spiFiles, spiFiles.isEmpty());
        assertEquals("根包公共类型应精确为 " + EXPECTED_PUBLIC_TYPES + " 个，实际为 " + rootTypes,
                EXPECTED_PUBLIC_TYPES, rootTypes.size());
        assertEquals("根包公共类型名单应与契约完全一致",
                new LinkedHashSet<String>(EXPECTED_ROOT_TYPE_FILES), new LinkedHashSet<String>(rootTypes));
    }

    /**
     * 门禁⑥：根包只有一个异常类型 {@code WebSocketException}。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void singleExceptionType() throws IOException {
        List<String> exceptionFiles = new ArrayList<String>();
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (isDirectRootFile(path) && path.endsWith("Exception.java")) {
                exceptionFiles.add(path.substring(path.lastIndexOf('/') + 1));
            }
        }
        assertEquals("根包应只有唯一的异常类型，实际为 " + exceptionFiles,
                Arrays.asList("WebSocketException.java"), exceptionFiles);
    }

    /**
     * 门禁⑦：{@code internal} 为单层包，不再有 {@code internal.jdk} 子包，且包内非空。
     *
     * @throws IOException 遍历目录失败
     */
    @Test
    public void internalPackageFlattened() throws IOException {
        assertTrue("internal 包不存在", Files.isDirectory(SOURCE_ROOT.resolve(INTERNAL_PACKAGE)));
        assertFalse("不再有 internal.jdk 子包", Files.exists(SOURCE_ROOT.resolve(INTERNAL_PACKAGE + "jdk")));

        List<String> nestedJdkFiles = new ArrayList<String>();
        int internalTypes = 0;
        for (Path file : javaFiles()) {
            String path = normalize(file);
            if (path.contains("/internal/jdk/")) {
                nestedJdkFiles.add(path);
            }
            if (isDirectInternalFile(path)) {
                internalTypes++;
            }
        }
        assertTrue("不再有 internal.jdk 下的源码，违规文件：" + nestedJdkFiles, nestedJdkFiles.isEmpty());
        assertTrue("internal 包应有实现类，实际为 " + internalTypes, internalTypes > 0);
    }

    /**
     * 门禁⑧：已删除的历史类型不再出现在主源码中。
     */
    @Test
    public void legacyTypesRemoved() {
        List<String> offenders = new ArrayList<String>();
        for (String removed : REMOVED_TYPE_FILES) {
            if (Files.exists(SOURCE_ROOT.resolve(removed))) {
                offenders.add(removed);
            }
        }
        assertTrue("已删除的历史类型不应再出现，违规文件：" + offenders, offenders.isEmpty());
    }

    /**
     * 门禁⑨：构建文件不再声明 {@code aifei-tools} 与第三方 WebSocket 库依赖。
     *
     * @throws IOException 读取构建文件失败
     */
    @Test
    public void noAifeiToolsOrTransportDependency() throws IOException {
        assertTrue("构建文件不存在，测试需在模块根目录执行：" + POM.toAbsolutePath(), Files.exists(POM));
        String content = read(POM);
        assertNotNull(content);
        assertFalse("不得再声明 aifei-tools 依赖", content.contains("aifei-tools"));
        assertFalse("不得声明第三方 WebSocket 传输库", content.contains("java-websocket"));
    }

    /**
     * 门禁⑩：{@code wss} 的主机名校验调用保留（不得只完成 TLS 握手而跳过身份校验）。
     *
     * @throws IOException 读取源码失败
     */
    @Test
    public void wssHostnameVerificationRetained() throws IOException {
        Path socketUtil = SOURCE_ROOT.resolve(INTERNAL_PACKAGE + "JdkSocketUtil.java");
        assertTrue("JdkSocketUtil 应存在：" + socketUtil.toAbsolutePath(), Files.exists(socketUtil));
        String content = read(socketUtil);
        assertTrue("wss 必须启用 HTTPS 主机名校验",
                content.contains("setEndpointIdentificationAlgorithm(\"HTTPS\")"));
    }

    /**
     * 收集主源码下全部 Java 文件，作为门禁扫描对象。
     *
     * @return Java 源码文件列表
     * @throws IOException 遍历目录失败
     */
    private static List<Path> javaFiles() throws IOException {
        assertTrue("源码目录不存在，测试需在模块根目录执行：" + SOURCE_ROOT.toAbsolutePath(),
                Files.exists(SOURCE_ROOT));
        List<Path> files = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(SOURCE_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        assertFalse("未扫描到任何 Java 源码", files.isEmpty());
        return files;
    }

    /**
     * 判断是否为根包的直接子文件：位于根包目录下，且不属于 {@code internal} / {@code aifei} 子包。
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
     * 判断是否为 {@code internal} 包的直接子文件（不含更深的子包）。
     *
     * @param path 归一化后的源码路径
     * @return 为 internal 包直接子文件时 {@code true}
     */
    private static boolean isDirectInternalFile(String path) {
        int internalIndex = path.lastIndexOf(INTERNAL_PACKAGE);
        if (internalIndex < 0) {
            return false;
        }
        String relative = path.substring(internalIndex + INTERNAL_PACKAGE.length());
        return !relative.contains("/");
    }

    /**
     * 判断源码文本是否含框架类型 import；{@code cn.hg.aifei.websocket.*} 属本模块自身，不算框架类型。
     *
     * @param content 源码全文
     * @return 含非本模块的 aifei import 时 {@code true}
     */
    private static boolean hasFrameworkImport(String content) {
        for (String raw : content.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("import cn.aifei.") && !line.startsWith("import cn.hg.aifei.websocket.")) {
                return true;
            }
        }
        return false;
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
     * 判断文件路径集合中是否存在以指定后缀结尾的项（路径含 {@code src/main/java} 前缀，故按后缀匹配）。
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
     * 以 UTF-8 读取文本文件。
     *
     * @param path 文件路径
     * @return 文件全文
     * @throws IOException 读取失败
     */
    private static String read(Path path) throws IOException {
        String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        assertNotNull(content);
        return content;
    }
}
