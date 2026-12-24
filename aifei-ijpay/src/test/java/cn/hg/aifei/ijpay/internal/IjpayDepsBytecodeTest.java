/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.Test;

/**
 * 依赖侧的 Java 8 基线断言：独立于架构门禁，因为它需要解析 classpath 而不是读源码文本。
 *
 * <p>判定口径：对依赖树中每个 JAR，排除 {@code module-info.class} 与 {@code META-INF/versions/**} 后的
 * 全部 {@code .class}，major 必须不大于 52。这两类条目对 Java 8 运行期不可达。主 JAR 自身的断言不放宽，
 * 由架构门禁强制 major 等于 52。</p>
 */
public class IjpayDepsBytecodeTest {

    /**
     * Java 8 的 class major。
     */
    private static final int JAVA8_MAJOR = 52;

    /**
     * JPMS 模块描述符文件名。
     */
    private static final String MODULE_INFO = "module-info.class";

    /**
     * Multi-Release JAR 的版本化目录前缀。
     */
    private static final String MULTI_RELEASE_PREFIX = "META-INF/versions/";

    /**
     * class 文件头长度（魔数 4 + minor 2 + major 2）。
     */
    private static final int CLASS_HEADER_LENGTH = 8;

    /**
     * 期望存在的锁定构件（jar 文件名）。
     */
    private static final String[] EXPECTED_JARS = {
            "IJPay-AliPay-V3-3.0.0.jar",
            "IJPay-AliPay-3.0.0.jar",
            "IJPay-QQ-3.0.0.jar",
            "IJPay-JDPay-3.0.0.jar",
            "IJPay-UnionPay-3.0.0.jar",
            "IJPay-PayPal-3.0.0.jar",
            "IJPay-Stripe-3.0.0.jar",
            "IJPay-FuiYou-3.0.0.jar",
            "IJPay-XPay-3.0.0.jar",
            "IJPay-Core-3.0.0.jar",
            "alipay-sdk-java-v3-3.1.89.ALL.jar",
            "alipay-sdk-java-4.40.1067.ALL.jar",
            "fastjson-2.0.66.jar",
            "okhttp-4.12.0.jar",
            "dom4j-2.1.5.jar",
            "bcprov-jdk18on-1.86.jar",
            "stripe-java-34.1.0.jar"
    };

    /**
     * IJPay 构件的前缀。
     */
    private static final String IJPAY_JAR_PREFIX = "IJPay-";

    /**
     * 依赖 JAR 数量的下限：依赖树为 30 余个依赖 JAR，再加测试期 JUnit 与 Hamcrest。
     */
    private static final int MINIMUM_DEPENDENCY_JARS = 35;

    /**
     * 断言 classpath 上的全部依赖 JAR 中可加载的 class 均在 Java 8 基线内。
     *
     * @throws IOException 读取 JAR 失败
     */
    @Test
    public void classpathClassesAreJava8() throws IOException {
        List<Path> jars = classpathJars();
        assertTrue("未从 classpath 解析到足够的依赖 JAR，实际为 " + jars.size() + " 个",
                jars.size() >= MINIMUM_DEPENDENCY_JARS);

        List<String> offenders = new ArrayList<String>();
        int scanned = 0;
        for (Path jar : jars) {
            try (ZipFile zipFile = new ZipFile(jar.toFile())) {
                Enumeration<? extends ZipEntry> entries = zipFile.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory() || !entry.getName().endsWith(".class")) {
                        continue;
                    }
                    if (isUnreachableOnJava8(entry.getName())) {
                        continue;
                    }
                    int major = majorVersion(zipFile.getInputStream(entry));
                    scanned++;
                    if (major > JAVA8_MAJOR) {
                        offenders.add(jar.getFileName() + "!" + entry.getName() + " -> " + major);
                    }
                }
            }
        }
        assertTrue("未扫描到任何 class 条目", scanned > 0);
        assertTrue("依赖 JAR 的 class major 必须不大于 " + JAVA8_MAJOR + "，违规：" + offenders, offenders.isEmpty());
    }

    /**
     * 断言依赖坐标锁定：旧 {@code dom4j:dom4j} 与 {@code bcprov-jdk15on} 不存在；锁定版本存在；
     * IJPay 各构件版本统一 {@code 3.0.0}。
     */
    @Test
    public void dependencyCoordinatesPinned() {
        List<Path> jars = classpathJars();
        Set<String> names = new LinkedHashSet<String>();
        for (Path jar : jars) {
            names.add(jar.getFileName().toString());
        }

        Set<String> dom4jJars = jarNamesStartingWith(names, "dom4j-");
        assertEquals("dom4j 只允许锁定版本 2.1.5（旧坐标 dom4j:dom4j 的 1.x 不得出现）",
                new LinkedHashSet<String>(Arrays.asList("dom4j-2.1.5.jar")), dom4jJars);

        Set<String> bcprovJars = new LinkedHashSet<String>();
        List<String> jdk15 = new ArrayList<String>();
        for (String name : names) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.startsWith("bcprov-")) {
                bcprovJars.add(name);
            }
            if (lower.contains("bcprov-jdk15on")) {
                jdk15.add(name);
            }
        }
        assertTrue("classpath 不得包含 bcprov-jdk15on，违规：" + jdk15, jdk15.isEmpty());
        assertEquals("bcprov 只允许锁定版本 bcprov-jdk18on-1.86",
                new LinkedHashSet<String>(Arrays.asList("bcprov-jdk18on-1.86.jar")), bcprovJars);

        Set<String> stripeJars = jarNamesStartingWith(names, "stripe-java-");
        assertEquals("stripe-java 只允许锁定版本 34.1.0",
                new LinkedHashSet<String>(Arrays.asList("stripe-java-34.1.0.jar")), stripeJars);

        Set<String> ijpayJars = jarNamesStartingWith(names, IJPAY_JAR_PREFIX);
        Set<String> expectedIjpay = new LinkedHashSet<String>();
        for (String expected : EXPECTED_JARS) {
            if (expected.startsWith(IJPAY_JAR_PREFIX)) {
                expectedIjpay.add(expected);
            }
        }
        assertEquals("IJPay 各构件应全部存在且版本统一 3.0.0，实际为 " + ijpayJars, expectedIjpay, ijpayJars);

        List<String> missing = new ArrayList<String>();
        for (String expected : EXPECTED_JARS) {
            if (!names.contains(expected)) {
                missing.add(expected);
            }
        }
        assertEquals("依赖坐标必须锁定为 " + Arrays.toString(EXPECTED_JARS) + "，缺失：" + missing,
                new ArrayList<String>(), missing);
        assertFalse("classpath 上的依赖 JAR 不应为空", names.isEmpty());
    }

    /**
     * 收集以指定前缀开头的 jar 文件名。
     *
     * @param names  全部 jar 文件名
     * @param prefix 文件名前缀（大小写不敏感匹配）
     * @return 匹配的文件名集合
     */
    private static Set<String> jarNamesStartingWith(Set<String> names, String prefix) {
        Set<String> matched = new LinkedHashSet<String>();
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        for (String name : names) {
            if (name.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                matched.add(name);
            }
        }
        return matched;
    }

    /**
     * 判断条目对 Java 8 运行期是否不可达（JPMS 描述符或 Multi-Release 变体）。
     *
     * @param entryName JAR 内条目名
     * @return 不可达时 {@code true}
     */
    private static boolean isUnreachableOnJava8(String entryName) {
        return entryName.startsWith(MULTI_RELEASE_PREFIX) || entryName.endsWith("/" + MODULE_INFO)
                || MODULE_INFO.equals(entryName);
    }

    /**
     * 读取 class 条目的 major version。
     *
     * @param input 条目输入流（本方法负责关闭）
     * @return major version
     * @throws IOException 读取失败
     */
    private static int majorVersion(InputStream input) throws IOException {
        try (InputStream stream = input) {
            byte[] header = new byte[CLASS_HEADER_LENGTH];
            int read = 0;
            while (read < CLASS_HEADER_LENGTH) {
                int count = stream.read(header, read, CLASS_HEADER_LENGTH - read);
                if (count < 0) {
                    break;
                }
                read += count;
            }
            assertTrue("class 文件头不完整", read == CLASS_HEADER_LENGTH);
            return ((header[6] & 0xFF) << 8) | (header[7] & 0xFF);
        }
    }

    /**
     * 解析当前 classpath 上的全部 JAR；若 classpath 只有测试执行器的清单 JAR，则按其清单项展开。
     *
     * @return JAR 路径列表
     */
    private static List<Path> classpathJars() {
        Set<Path> jars = new LinkedHashSet<Path>();
        String classpath = System.getProperty("java.class.path");
        assertFalse("java.class.path 为空", classpath == null || classpath.isEmpty());
        String[] entries = classpath.split(Pattern.quote(File.pathSeparator));
        for (String entry : entries) {
            Path path = Paths.get(entry);
            if (isJar(path)) {
                addJarAndManifestEntries(path, jars, 0);
            }
        }
        return new ArrayList<Path>(jars);
    }

    /**
     * 加入一个 JAR，并按其清单的 {@code Class-Path} 展开关联 JAR。
     *
     * @param jar   JAR 路径
     * @param jars  收集结果
     * @param depth 递归深度
     */
    private static void addJarAndManifestEntries(Path jar, Set<Path> jars, int depth) {
        if (depth > 2 || !isJar(jar) || !jars.add(jar.toAbsolutePath().normalize())) {
            return;
        }
        List<String> classPathEntries = new ArrayList<String>();
        try (JarFile jarFile = new JarFile(jar.toFile())) {
            Manifest manifest = jarFile.getManifest();
            if (manifest == null) {
                return;
            }
            String classPath = manifest.getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
            if (classPath == null || classPath.trim().isEmpty()) {
                return;
            }
            for (String token : classPath.trim().split("\\s+")) {
                if (!token.isEmpty()) {
                    classPathEntries.add(token);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取 JAR 清单失败：" + jar, e);
        }
        for (String token : classPathEntries) {
            Path resolved = resolveManifestEntry(jar, token);
            if (isJar(resolved)) {
                addJarAndManifestEntries(resolved, jars, depth + 1);
            }
        }
    }

    /**
     * 解析清单中的 {@code Class-Path} 项为本地路径。
     *
     * @param baseJar 清单所属 JAR
     * @param token   清单项
     * @return 本地路径
     */
    private static Path resolveManifestEntry(Path baseJar, String token) {
        try {
            if (token.startsWith("file:")) {
                return Paths.get(URI.create(token));
            }
            Path parent = baseJar.toAbsolutePath().getParent();
            return parent == null ? Paths.get(token) : parent.resolve(token).normalize();
        } catch (RuntimeException e) {
            String raw = token.startsWith("file:") ? token.substring("file:".length()) : token;
            if (raw.startsWith("/") && raw.length() > 2 && raw.charAt(2) == ':') {
                raw = raw.substring(1);
            }
            return Paths.get(raw);
        }
    }

    /**
     * 判断路径是否为存在的 JAR 文件。
     *
     * @param path 路径
     * @return 是 JAR 文件时 {@code true}
     */
    private static boolean isJar(Path path) {
        return Files.isRegularFile(path) && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar");
    }
}
