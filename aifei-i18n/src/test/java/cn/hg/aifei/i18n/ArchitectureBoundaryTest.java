/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * 架构门禁：以源码文本扫描 + 反射断言包边界、公共面精确集合与规则唯一定义点，不得放宽。
 *
 * <pre>
 *  ① noThirdPartyReference     import 只能来自 JDK / aifei / 本模块（零第三方）
 *  ② frameworkScopeRules       框架类型白名单：Prop/Plugin → aifei，core → web，log → 日志落点类，enjoy → 指令包
 *  ③ publicSurfaceExact        公共类型恰 6 个（根 4 / web 1 / aifei 1），I18nKit 公开静态方法恰 7 个
 *  ④ noSqlOrServiceProvider    不得 import java.sql.*，不得用 ServiceLoader / META-INF/services
 *  ⑤ java8Compatibility        不得使用 Java 8 之后的语法与集合工厂
 *  ⑥ noSelfBuiltRuleData       无 pattern 字面量 / 货币符号表 / 语言→方向表；小数位只取 Currency
 *  ⑦ ruleSingleDefinition      setLanguageTag、ComponentOrientation 仅在 Locales；main 源码零 forLanguageTag
 *  ⑧ testSourcesOfflineOnly    测试源码 URL host 只能是回环地址
 * </pre>
 *
 * <p>扫描对象为 {@code src/main/java}（⑧ 为 {@code src/test/java}），须在模块根执行
 * （surefire {@code workingDirectory=${project.basedir}} 保证）。</p>
 */
public class ArchitectureBoundaryTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java");
    private static final Path TEST_ROOT = Paths.get("src/test/java");
    private static final Path CLASSES_ROOT = Paths.get("target/classes");

    private static final String ROOT_PACKAGE = "cn/hg/aifei/i18n/";
    private static final String WEB_PACKAGE = "cn/hg/aifei/i18n/web/";
    private static final String AIFEI_PACKAGE = "cn/hg/aifei/i18n/aifei/";
    private static final String INTERNAL_PACKAGE = "cn/hg/aifei/i18n/internal/";
    private static final String DEFAULT_SRC = "cn/hg/aifei/i18n/defaultsource/";
    /** 门禁例外：Enjoy 类型仅允许出现在指令实现包。 */
    private static final String DIRECTIVE_PACKAGE = "cn/hg/aifei/i18n/enjoy/directive/";

    private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<>(Arrays.asList(
            "I18nKit.java", "FormatKit.java", "MessageSource.java", "LanguageBundle.java"));
    private static final Set<String> EXPECTED_WEB_TYPES = new LinkedHashSet<>(Arrays.asList(
            "I18nHandler.java"));
    private static final Set<String> EXPECTED_AIFEI_TYPES = new LinkedHashSet<>(Arrays.asList(
            "I18nPlugin.java"));
    private static final Set<String> EXPECTED_PUBLIC_FQNS = new LinkedHashSet<>(Arrays.asList(
            "cn.hg.aifei.i18n.I18nKit",
            "cn.hg.aifei.i18n.FormatKit",
            "cn.hg.aifei.i18n.MessageSource",
            "cn.hg.aifei.i18n.LanguageBundle",
            "cn.hg.aifei.i18n.web.I18nHandler",
            "cn.hg.aifei.i18n.aifei.I18nPlugin"));

    /** 门禁例外：日志只允许在这三个类的显式 WARN / DEBUG 点获取。 */
    private static final Set<String> LOG_RECORDERS = new LinkedHashSet<>(Arrays.asList(
            "I18nEngine.java", "Locales.java", "PropertiesSource.java"));

    /** 门禁例外：框架 db 类型只允许在 db 来源类的方法体内以全限定名出现。 */
    private static final String DB_ACCESSOR = "cn.aifei.db.";

    private static final Set<String> LOOPBACK_HOSTS = new LinkedHashSet<>(Arrays.asList("127.0.0.1", "localhost"));
    private static final Pattern URL_PATTERN = Pattern.compile("https?://([^/\\s\"'<>]+)", Pattern.CASE_INSENSITIVE);

    private static final int STATE_CODE = 0;
    private static final int STATE_LINE_COMMENT = 1;
    private static final int STATE_BLOCK_COMMENT = 2;
    private static final int STATE_STRING = 3;
    private static final int STATE_CHAR = 4;

    private static final String[] POST_JAVA8_FRAGMENTS = {
            "List.of(", "Map.of(", "Set.of(", "record ", "var ", "\"\"\"", "sealed "
    };

    /** 门禁⑥禁止的模式串 / 自建数据表片段。 */
    private static final String[] SELF_BUILT_RULE_FRAGMENTS = {
            "yyyy-MM-dd", "#,##0", "\"US$\"", "\"$\"", "\"€\""
    };

    /** ① import 白名单前缀（零第三方）。 */
    private static boolean isAllowedImport(String fqn) {
        return fqn.startsWith("java.") || fqn.startsWith("javax.")
                || fqn.startsWith("cn.aifei.") || fqn.startsWith("cn.hg.aifei.i18n.");
    }

    @Test
    public void noThirdPartyReference() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            for (String fqn : imports(read(file))) {
                if (!isAllowedImport(fqn)) {
                    offenders.add(path + " -> " + fqn);
                }
            }
        }
        assertTrue("import 仅允许 java./javax./cn.aifei./cn.hg.aifei.i18n.（零第三方），违规：" + offenders,
                offenders.isEmpty());
    }

    @Test
    public void frameworkScopeRules() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            for (String fqn : imports(read(file))) {
                if (!fqn.startsWith("cn.aifei.") || fqn.startsWith("cn.hg.aifei.")) {
                    continue;
                }
                boolean pluginOnly = fqn.startsWith("cn.aifei.util.Prop") || fqn.startsWith("cn.aifei.plugin.Plugin");
                boolean webOnly = fqn.startsWith("cn.aifei.core.");
                boolean logOnly = fqn.startsWith("cn.aifei.log.");
                boolean directiveOnly = fqn.startsWith("cn.aifei.enjoy.");
                boolean allowed = (pluginOnly && path.contains(AIFEI_PACKAGE))
                        || (webOnly && path.contains(WEB_PACKAGE))
                        || (logOnly && isLogRecorder(path))
                        || (directiveOnly && path.contains(DIRECTIVE_PACKAGE));
                if (!allowed) {
                    offenders.add(path + " -> " + fqn);
                }
            }
            String code = stripComments(read(file));
            if (code.contains(DB_ACCESSOR) && !path.endsWith(DEFAULT_SRC + "DbSource.java")) {
                offenders.add(path + " -> " + DB_ACCESSOR + "（仅允许 db 来源）");
            }
        }
        assertTrue("框架类型包边界违规：" + offenders, offenders.isEmpty());
    }

    @Test
    public void publicSurfaceExact() throws IOException {
        assertEquals("根包公共类型应精确 4 个", EXPECTED_ROOT_TYPES, directFiles(ROOT_PACKAGE));
        assertEquals("web 包公共类型应精确 1 个", EXPECTED_WEB_TYPES, directFiles(WEB_PACKAGE));
        assertEquals("aifei 包公共类型应精确 1 个", EXPECTED_AIFEI_TYPES, directFiles(AIFEI_PACKAGE));
        assertEquals("公共类型总数应为 6", 6,
                EXPECTED_ROOT_TYPES.size() + EXPECTED_WEB_TYPES.size() + EXPECTED_AIFEI_TYPES.size());

        Map<String, Integer> methods = new HashMap<>();
        for (Method method : I18nKit.class.getDeclaredMethods()) {
            if (method.isSynthetic()) {
                continue;
            }
            assertTrue("I18nKit 方法应为 public static: " + method.getName(),
                    Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()));
            Integer old = methods.get(method.getName());
            methods.put(method.getName(), old == null ? 1 : old + 1);
        }
        Map<String, Integer> expectedMethods = new HashMap<>();
        expectedMethods.put("message", 2);
        expectedMethods.put("bundle", 1);
        expectedMethods.put("locale", 1);
        expectedMethods.put("dir", 1);
        expectedMethods.put("localeOf", 1);
        expectedMethods.put("refresh", 1);
        assertEquals("I18nKit 公开静态方法应恰为 7 个", expectedMethods, methods);

        if (!Files.isDirectory(CLASSES_ROOT)) {
            return;
        }
        Set<String> actual = new LinkedHashSet<>();
        try (Stream<Path> paths = Files.walk(CLASSES_ROOT)) {
            for (Path path : (Iterable<Path>) paths.filter(p -> p.toString().endsWith(".class")
                    && !p.getFileName().toString().contains("$"))::iterator) {
                String rel = CLASSES_ROOT.relativize(path).toString().replace('\\', '/');
                String fqn = rel.substring(0, rel.length() - ".class".length()).replace('/', '.');
                String prefix = "cn.hg.aifei.i18n.";
                if (!fqn.startsWith(prefix)) {
                    continue;
                }
                String tail = fqn.substring(prefix.length());
                // 只有根包 / web / aifei 三包计入公共面；其余子包是非承诺实现
                if (tail.contains(".") && !tail.startsWith("web.") && !tail.startsWith("aifei.")) {
                    continue;
                }
                try {
                    Class<?> type = Class.forName(fqn);
                    if (Modifier.isPublic(type.getModifiers())) {
                        actual.add(fqn);
                    }
                } catch (Throwable ignored) {
                    // 无法加载的类不计入公共面
                }
            }
        }
        assertEquals("反射口径的顶层 public 类型集合应精确为 6 个", EXPECTED_PUBLIC_FQNS, actual);
    }

    @Test
    public void noSqlOrServiceProvider() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String content = read(file);
            String path = normalize(file);
            if (content.contains("import java.sql.")) {
                offenders.add(path + " -> import java.sql.");
            }
            for (String fragment : new String[]{"ServiceLoader", "META-INF/services"}) {
                if (content.contains(fragment)) {
                    offenders.add(path + " -> " + fragment);
                }
            }
        }
        assertTrue("不得 import java.sql.* 或使用 SPI，违规：" + offenders, offenders.isEmpty());
        Path spiDir = SOURCE_ROOT.resolve("../resources/META-INF/services");
        assertFalse("不得存在 META-INF/services 目录：" + spiDir, Files.isDirectory(spiDir));
    }

    @Test
    public void java8Compatibility() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String content = stripComments(read(file));
            for (String fragment : POST_JAVA8_FRAGMENTS) {
                if (content.contains(fragment)) {
                    offenders.add(normalize(file) + " -> " + fragment);
                }
            }
        }
        assertTrue("不得使用 Java 8 之后的语法 / API，违规：" + offenders, offenders.isEmpty());
    }

    @Test
    public void noSelfBuiltRuleData() throws IOException {
        List<String> offenders = new ArrayList<>();
        boolean fractionDigitsInFormatKit = false;
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file));
            for (String fragment : SELF_BUILT_RULE_FRAGMENTS) {
                if (code.contains(fragment)) {
                    offenders.add(path + " -> " + fragment);
                }
            }
            if (code.contains("getDefaultFractionDigits(")) {
                if (path.endsWith(ROOT_PACKAGE + "FormatKit.java")) {
                    fractionDigitsInFormatKit = true;
                } else {
                    offenders.add(path + " -> getDefaultFractionDigits(");
                }
            }
            if (code.contains("\"rtl\"") && code.matches("(?s).*\\{\\s*\"(ar|he|fa|ur)\".*")) {
                offenders.add(path + " -> 疑似语言→方向映射表");
            }
        }
        assertTrue("禁止自建格式规则数据（模式串 / 货币符号表 / 方向表），违规：" + offenders, offenders.isEmpty());
        assertTrue("货币小数位应取自 Currency#getDefaultFractionDigits", fractionDigitsInFormatKit);
    }

    @Test
    public void ruleSingleDefinition() throws IOException {
        List<String> offenders = new ArrayList<>();
        boolean localeRuleOwnerSeen = false;
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            String code = stripComments(read(file));
            boolean localeRuleOwner = path.endsWith(INTERNAL_PACKAGE + "Locales.java");
            if (localeRuleOwner) {
                localeRuleOwnerSeen = true;
            }
            if (code.contains("setLanguageTag(") && !localeRuleOwner) {
                offenders.add(path + " -> setLanguageTag");
            }
            if (code.contains("ComponentOrientation") && !localeRuleOwner) {
                offenders.add(path + " -> ComponentOrientation");
            }
            if (code.contains("forLanguageTag")) {
                offenders.add(path + " -> forLanguageTag");
            }
            if (code.contains("parseAcceptLanguage(") && !localeRuleOwner
                    && !path.endsWith(WEB_PACKAGE + "I18nHandler.java")) {
                offenders.add(path + " -> parseAcceptLanguage");
            }
        }
        assertTrue("locale 规范化 / 方向 / 语种声明解析各只有一个定义点，违规：" + offenders, offenders.isEmpty());
        assertTrue("locale 规则唯一定义点 internal/Locales.java 必须存在", localeRuleOwnerSeen);
    }

    @Test
    public void testSourcesOfflineOnly() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : javaFiles(TEST_ROOT)) {
            for (String url : nonLoopbackUrls(stripComments(read(file)))) {
                offenders.add(normalize(file) + " -> " + url);
            }
        }
        assertTrue("测试源码只允许回环地址（" + LOOPBACK_HOSTS + "），违规：" + offenders, offenders.isEmpty());
    }

    // ─────────── 工具方法 ───────────

    private static boolean isLogRecorder(String path) {
        for (String name : LOG_RECORDERS) {
            if (path.endsWith("/" + name)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> directFiles(String packagePath) throws IOException {
        Set<String> files = new LinkedHashSet<>();
        for (Path file : javaFiles(SOURCE_ROOT)) {
            String path = normalize(file);
            int idx = path.lastIndexOf(packagePath);
            if (idx < 0) {
                continue;
            }
            String rest = path.substring(idx + packagePath.length());
            if (!rest.contains("/")) {
                files.add(rest);
            }
        }
        return files;
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        assertTrue("源码目录不存在，测试需在模块根目录执行：" + root.toAbsolutePath(), Files.exists(root));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(p -> p.toString().endsWith(".java"))
                    .filter(Files::isRegularFile)
                    .forEach(files::add);
        }
        assertFalse("未扫描到任何 Java 源码：" + root.toAbsolutePath(), files.isEmpty());
        return files;
    }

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

    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static List<String> nonLoopbackUrls(String codeText) {
        List<String> offenders = new ArrayList<>();
        Matcher matcher = URL_PATTERN.matcher(codeText);
        while (matcher.find()) {
            String authority = matcher.group(1);
            int colon = authority.indexOf(':');
            String host = colon >= 0 ? authority.substring(0, colon) : authority;
            if (!LOOPBACK_HOSTS.contains(host.toLowerCase(java.util.Locale.ROOT))) {
                offenders.add(matcher.group());
            }
        }
        return offenders;
    }

    private static String read(Path path) throws IOException {
        String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        assertNotNull(content);
        return content;
    }

    private static String stripComments(String content) {
        StringBuilder code = new StringBuilder(content.length());
        int state = STATE_CODE;
        int index = 0;
        int length = content.length();
        while (index < length) {
            char current = content.charAt(index);
            char next = index + 1 < length ? content.charAt(index + 1) : '\0';
            switch (state) {
                case STATE_CODE:
                    if (current == '/' && next == '/') {
                        state = STATE_LINE_COMMENT;
                        index += 2;
                    } else if (current == '/' && next == '*') {
                        state = STATE_BLOCK_COMMENT;
                        index += 2;
                    } else if (current == '"') {
                        state = STATE_STRING;
                        code.append(current);
                        index++;
                    } else if (current == '\'') {
                        state = STATE_CHAR;
                        code.append(current);
                        index++;
                    } else {
                        code.append(current);
                        index++;
                    }
                    break;
                case STATE_LINE_COMMENT:
                    if (current == '\n') {
                        state = STATE_CODE;
                        code.append(current);
                    }
                    index++;
                    break;
                case STATE_BLOCK_COMMENT:
                    if (current == '*' && next == '/') {
                        state = STATE_CODE;
                        index += 2;
                    } else {
                        if (current == '\n') {
                            code.append(current);
                        }
                        index++;
                    }
                    break;
                case STATE_STRING:
                case STATE_CHAR: {
                    char terminator = state == STATE_STRING ? '"' : '\'';
                    code.append(current);
                    index++;
                    if (current == '\\' && index < length) {
                        code.append(content.charAt(index));
                        index++;
                    } else if (current == terminator) {
                        state = STATE_CODE;
                    }
                    break;
                }
                default:
                    code.append(current);
                    index++;
                    break;
            }
        }
        return code.toString();
    }
}
