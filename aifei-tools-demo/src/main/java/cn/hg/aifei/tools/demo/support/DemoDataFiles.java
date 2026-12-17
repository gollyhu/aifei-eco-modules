/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.support;

import cn.aifei.util.PropKit;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * DemoDataFiles：把 classpath 内的 IP 数据文件落到临时目录，并计算指纹。
 *
 * <p>为什么必须落盘：{@code IpSearcher.open} 与 MaxMind {@code Reader} 都只接受文件路径，
 * JAR 内条目没有文件系统路径。落盘副本同时便于验收比对 SHA-256。</p>
 *
 * <p>数据来源：</p>
 * <ul>
 *   <li>{@code ipdb/ip2region_v4.xdb}、{@code ipdb/ip2region_v6.xdb}：随包，恒从 classpath 复制；</li>
 *   <li>{@code ipdb/GeoLite2-City-Test.mmdb}：随包测试样本；当 {@code demo.mmdb.path} 非空时，
 *       改用配置路径且不回退（避免「配了却没用」的静默）。</li>
 * </ul>
 *
 * <p>本类不打开 {@code IpSearcher}、不联网、不向调用方暴露临时目录绝对路径。</p>
 */
public final class DemoDataFiles {

    /** 随包 IPv4 xdb 文件名。 */
    public static final String V4_NAME = "ip2region_v4.xdb";

    /** 随包 IPv6 xdb 文件名。 */
    public static final String V6_NAME = "ip2region_v6.xdb";

    /** 随包测试 mmdb 文件名。 */
    public static final String MMDB_NAME = "GeoLite2-City-Test.mmdb";

    /** classpath 数据目录。 */
    private static final String CLASSPATH_DIR = "ipdb/";

    /** 校验清单文件名。 */
    private static final String CHECKSUMS_NAME = "CHECKSUMS.txt";

    /** 配置项：完整 mmdb 路径覆盖。 */
    public static final String MMDB_PATH_KEY = "demo.mmdb.path";

    /** 缓冲区大小（1 MiB）。 */
    private static final int BUFFER = 1024 * 1024;

    private static final Object LOCK = new Object();

    private static volatile boolean initialized;
    private static volatile boolean ready;
    private static volatile String error;
    private static volatile String checksumWarning;

    private static File tempDir;
    private static File v4File;
    private static File v6File;
    private static File mmdbFile;
    private static String mmdbOrigin;
    private static boolean mmdbBundled;
    private static String mmdbSourceUrl;

    private static long v4Bytes;
    private static long v6Bytes;
    private static long mmdbBytes;
    private static String v4Sha;
    private static String v6Sha;
    private static String mmdbSha;

    private DemoDataFiles() {
    }

    /**
     * 初始化（幂等、线程安全）：落盘三份数据、计算指纹、与 {@code CHECKSUMS.txt} 比对。
     *
     * <p>失败不抛给调用方，而是置 {@link #error()}；指纹不符只记 {@link #checksumWarning()}，
     * 仍尝试打开（数据可能被本地替换为兼容版本）。</p>
     */
    public static void init() {
        if (initialized) {
            return;
        }
        synchronized (LOCK) {
            if (initialized) {
                return;
            }
            try {
                doInit();
                ready = true;
            } catch (Throwable e) {
                ready = false;
                error = readable(e);
            } finally {
                initialized = true;
            }
        }
    }

    private static void doInit() throws IOException {
        Map<String, long[]> expectedBytes = new LinkedHashMap<String, long[]>();
        Map<String, String> expectedSha = new LinkedHashMap<String, String>();
        readChecksums(expectedBytes, expectedSha);

        File dir = Files.createTempDirectory("aifei-tools-demo-ipdb-").toFile();
        tempDir = dir;

        v4File = copy(CLASSPATH_DIR + V4_NAME, new File(dir, V4_NAME));
        v6File = copy(CLASSPATH_DIR + V6_NAME, new File(dir, V6_NAME));
        v4Bytes = v4File.length();
        v6Bytes = v6File.length();
        v4Sha = sha256(v4File);
        v6Sha = sha256(v6File);

        String configured = trim(PropKit.get(MMDB_PATH_KEY, ""));
        if (configured.isEmpty()) {
            mmdbFile = copy(CLASSPATH_DIR + MMDB_NAME, new File(dir, MMDB_NAME));
            mmdbOrigin = "classpath:" + CLASSPATH_DIR + MMDB_NAME;
            mmdbBundled = true;
            mmdbSourceUrl = "https://github.com/maxmind/MaxMind-DB/tree/main/test-data";
            mmdbBytes = mmdbFile.length();
            mmdbSha = sha256(mmdbFile);
        } else {
            File file = new File(configured);
            if (!file.isFile() || !file.canRead()) {
                throw new IOException("配置的 GeoLite2 文件不可读：" + MMDB_PATH_KEY
                        + "（请填写完整 GeoLite2-City.mmdb 的有效路径，或留空使用随包测试样本）");
            }
            mmdbFile = file;
            mmdbOrigin = "config:" + MMDB_PATH_KEY;
            mmdbBundled = false;
            mmdbSourceUrl = "config:" + MMDB_PATH_KEY;
            mmdbBytes = file.length();
            mmdbSha = sha256(file);
        }

        checksumWarning = verify(expectedBytes, expectedSha, v4Bytes, v4Sha, v6Bytes, v6Sha,
                mmdbBundled ? mmdbBytes : -1L, mmdbBundled ? mmdbSha : null);
    }

    /**
     * 读取 CHECKSUMS.txt；格式 {@code 文件名|字节数|SHA-256|来源|许可}，{@code #} 开头为注释。
     */
    private static void readChecksums(Map<String, long[]> bytes, Map<String, String> shas) {
        InputStream in = null;
        try {
            in = DemoDataFiles.class.getClassLoader().getResourceAsStream(CLASSPATH_DIR + CHECKSUMS_NAME);
            if (in == null) {
                return;
            }
            byte[] raw = readAll(in);
            String text = new String(raw, "UTF-8");
            for (String line : text.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                String[] parts = trimmed.split("\\|");
                if (parts.length < 3) {
                    continue;
                }
                String name = parts[0].trim();
                try {
                    bytes.put(name, new long[]{Long.parseLong(parts[1].trim())});
                } catch (NumberFormatException ignored) {
                    // 清单损坏不阻塞启动：仅缺少该项的预期体积
                }
                shas.put(name, parts[2].trim().toLowerCase(Locale.ROOT));
            }
        } catch (IOException ignored) {
            // 清单不可读不阻塞启动；指纹自检降级为「无预期值」
        } finally {
            closeQuietly(in);
        }
    }

    private static String verify(Map<String, long[]> expectedBytes, Map<String, String> expectedSha,
                                 long b4, String s4, long b6, String s6, long bm, String sm) {
        StringBuilder warning = new StringBuilder();
        check("ip2region_v4.xdb", b4, s4, expectedBytes, expectedSha, warning);
        check("ip2region_v6.xdb", b6, s6, expectedBytes, expectedSha, warning);
        if (bm >= 0) {
            check(MMDB_NAME, bm, sm, expectedBytes, expectedSha, warning);
        }
        return warning.length() == 0 ? null : warning.toString();
    }

    private static void check(String name, long actualBytes, String actualSha,
                              Map<String, long[]> expectedBytes, Map<String, String> expectedSha,
                              StringBuilder warning) {
        long[] bytes = expectedBytes.get(name);
        String sha = expectedSha.get(name);
        if (bytes != null && bytes[0] != actualBytes) {
            append(warning, name + " 字节数不符（实际 " + actualBytes + "，预期 " + bytes[0] + "）");
        }
        if (sha != null && !sha.equalsIgnoreCase(actualSha)) {
            append(warning, name + " SHA-256 不符");
        }
    }

    private static void append(StringBuilder sb, String item) {
        if (sb.length() > 0) {
            sb.append("；");
        }
        sb.append(item);
    }

    private static File copy(String resource, File target) throws IOException {
        InputStream in = DemoDataFiles.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("classpath 缺少数据文件：" + resource);
        }
        OutputStream out = new FileOutputStream(target);
        try {
            byte[] buf = new byte[BUFFER];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            out.flush();
        } finally {
            closeQuietly(out);
            closeQuietly(in);
        }
        return target;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int len;
        while ((len = in.read(buf)) != -1) {
            out.write(buf, 0, len);
        }
        return out.toByteArray();
    }

    /**
     * 计算文件 SHA-256，输出 64 位小写十六进制。
     *
     * @param file 目标文件
     * @return 十六进制摘要
     * @throws IOException 读取失败或算法缺失
     */
    public static String sha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 算法不可用", e);
        }
        InputStream in = new java.io.FileInputStream(file);
        try {
            byte[] buf = new byte[BUFFER];
            int len;
            while ((len = in.read(buf)) != -1) {
                digest.update(buf, 0, len);
            }
        } finally {
            closeQuietly(in);
        }
        byte[] hash = digest.digest();
        StringBuilder hex = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            String s = Integer.toHexString(b & 0xFF);
            if (s.length() == 1) {
                hex.append('0');
            }
            hex.append(s);
        }
        return hex.toString();
    }

    /**
     * 是否已成功完成初始化。
     *
     * @return true 表示三份文件已落盘且可读
     */
    public static boolean isReady() {
        return ready;
    }

    /**
     * 初始化失败原因（可读中文，不含路径）。
     *
     * @return 失败原因；成功时为 null
     */
    public static String error() {
        return error;
    }

    /**
     * 指纹自检警告。
     *
     * @return 不符项摘要；全部相符时为 null
     */
    public static String checksumWarning() {
        return checksumWarning;
    }

    /**
     * IPv4 xdb 落盘副本。
     *
     * @return 文件；未初始化或失败时为 null
     */
    public static File v4File() {
        return v4File;
    }

    /**
     * IPv6 xdb 落盘副本。
     *
     * @return 文件；未初始化或失败时为 null
     */
    public static File v6File() {
        return v6File;
    }

    /**
     * mmdb 文件（随包副本或配置路径）。
     *
     * @return 文件；未初始化或失败时为 null
     */
    public static File mmdbFile() {
        return mmdbFile;
    }

    /**
     * mmdb 来源标识。
     *
     * @return {@code classpath:ipdb/...} 或 {@code config:demo.mmdb.path}
     */
    public static String mmdbOrigin() {
        return mmdbOrigin;
    }

    /**
     * mmdb 是否随包。
     *
     * @return true 表示使用随包测试样本
     */
    public static boolean isMmdbBundled() {
        return mmdbBundled;
    }

    /**
     * IPv4 xdb 的 SHA-256。
     *
     * @return 64 位小写十六进制；未初始化时为 null
     */
    public static String v4Sha() {
        return v4Sha;
    }

    /**
     * IPv6 xdb 的 SHA-256。
     *
     * @return 64 位小写十六进制；未初始化时为 null
     */
    public static String v6Sha() {
        return v6Sha;
    }

    /**
     * mmdb 的 SHA-256。
     *
     * @return 64 位小写十六进制；未初始化时为 null
     */
    public static String mmdbSha() {
        return mmdbSha;
    }

    /**
     * 组装给前端的文件指纹信息。
     *
     * @return {@code { v4:{...}, v6:{...}, mmdb:{...}, origin, checksumWarning }}
     */
    public static Map<String, Object> info() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();

        Map<String, Object> v4 = new LinkedHashMap<String, Object>();
        v4.put("name", V4_NAME);
        v4.put("bytes", v4Bytes);
        v4.put("sha256", v4Sha);

        Map<String, Object> v6 = new LinkedHashMap<String, Object>();
        v6.put("name", V6_NAME);
        v6.put("bytes", v6Bytes);
        v6.put("sha256", v6Sha);

        Map<String, Object> mmdb = new LinkedHashMap<String, Object>();
        String mmdbName = mmdbFile == null ? MMDB_NAME : mmdbFile.getName();
        mmdb.put("name", mmdbName);
        mmdb.put("bytes", mmdbBytes);
        mmdb.put("sha256", mmdbSha);
        mmdb.put("bundled", mmdbBundled);
        mmdb.put("testSample", mmdbBundled || isTestSampleName(mmdbName));
        mmdb.put("sourceUrl", mmdbSourceUrl);

        data.put("v4", v4);
        data.put("v6", v6);
        data.put("mmdb", mmdb);
        data.put("origin", mmdbOrigin);
        data.put("checksumWarning", checksumWarning);
        return data;
    }

    private static boolean isTestSampleName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("test") || lower.contains("sample");
    }

    /**
     * 尽量删除临时目录（Windows 下 mmdb 内存映射未释放时可能失败，失败仅记日志）。
     */
    public static void close() {
        File dir = tempDir;
        tempDir = null;
        if (dir == null) {
            return;
        }
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.delete() && f.exists()) {
                    System.out.println("[aifei-tools-demo] 临时文件暂未删除（重启后目录唯一，不影响使用）：" + f.getName());
                }
            }
        }
        if (!dir.delete() && dir.exists()) {
            System.out.println("[aifei-tools-demo] 临时目录暂未删除（不影响使用）");
        }
    }

    private static String readable(Throwable e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "IP 数据文件初始化失败";
        }
        return message.trim();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
                // 关闭失败无补救动作
            }
        }
    }
}
