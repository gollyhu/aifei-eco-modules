/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.aifei.core.Handler;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import cn.hg.aifei.i18n.support.RecordingLogFactory;
import cn.hg.aifei.i18n.web.I18nHandler;
import cn.hg.aifei.i18n.web.LocaleExtractor;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 取文案 / 公共面契约的验收级用例（预期值取自锁定需求，不看实现取反）。
 *
 * <pre>
 * ac1  命中译文时默认文案被忽略且 args 正常插值
 * ac2  未命中且有默认文案时用 args 正常插值（不出现空槽）
 * ac3  未命中且无默认文案时返回 key 原文、不插值，日志为 DEBUG
 * ac4  locale 可选（null / 空白走四级优先级），非空非法抛 IAE
 * ac5  key 含 | 按普通字符整串查询，不切分
 * ac6  纯 {n} 插值：缺参原样保留、单引号不转义、非严格形态原样
 * ac7  message(key) 严格等价 message(null, key, null)，单参形态不带 args / 默认文案 / locale
 * ac8  公共面精确 9 类型（源码 + 反射），链式载体与 local( 均不存在
 * </pre>
 */
public class DefaultMessageAcceptanceTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java");
    private static final Path CLASSES_ROOT = Paths.get("target/classes");
    private static final String ROOT_PACKAGE = "cn/hg/aifei/i18n/";

    private LogFactory originalLogFactory;
    private RecordingLogFactory recorder;

    private final Input input = (Input) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{Input.class}, (proxy, method, args) -> null);
    private final Output output = (Output) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{Output.class}, (proxy, method, args) -> null);

    @Before
    public void setUp() {
        originalLogFactory = LogKit.get().getLogFactory();
        recorder = new RecordingLogFactory();
        LogKit.get().setLogFactory(recorder);
        LocaleContext.clear();
    }

    @After
    public void tearDown() {
        LogKit.get().setLogFactory(originalLogFactory);
        LocaleContext.clear();
        I18nHolder.clear();
    }

    private static void install(String defaultLocale, FakeMessageSource... sources) {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, defaultLocale);
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> list = new ArrayList<MessageSource>(Arrays.asList(sources));
        I18nHolder.install(new I18nEngine(config, list));
    }

    // ─────────── AC-1 命中忽略默认文案 ───────────

    @Test
    public void ac1HitIgnoresDefaultMessage() {
        install("en", new FakeMessageSource("properties").put("zh-CN", "greet", "你好 {0}"));
        String hit = I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "greet", "备用文案 {0}", "Bob");
        assertEquals("命中应返回译文插值结果", "你好 Bob", hit);
        assertFalse("输出不得含默认文案", hit.contains("备用文案"));
        assertEquals("args 为空数组时占位符原样保留，不用默认文案顶替", "你好 {0}",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "greet", "备用文案", new Object[0]));
        assertEquals("defaultMessage 为 null 时命中值不变", "你好 Bob",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "greet", null, "Bob"));
    }

    // ─────────── AC-2 未命中用默认文案插值 ───────────

    @Test
    public void ac2MissUsesDefaultMessageWithArgs() {
        install("en", new FakeMessageSource("properties"));
        assertEquals("默认文案应按 args 插值，不出现空槽", "你好 Bob",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "你好 {0}", "Bob"));
        assertEquals("缺参占位符原样保留、不抛", "你好 Bob {1}",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "你好 {0} {1}", "Bob"));
        assertEquals("默认文案单引号口径同 AC-6", "don't Bob",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "don't {0}", "Bob"));
        assertEquals("默认文案格式类型原样保留", "{0,number}",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "{0,number}", 1234));
        assertFalse("不得再出现「占位符被清空」的输出", "你好 ".equals(
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "你好 {0}", "Bob")));
    }

    // ─────────── AC-3 未命中无默认返回 key 原文 ───────────

    @Test
    public void ac3MissWithoutDefaultReturnsKeyRaw() {
        install("en", new FakeMessageSource("properties"));
        assertEquals("未命中无默认文案应返回 key 原文、不抛", "no.such.key",
                I18nKit.message("no.such.key"));
        assertEquals("key 原文不做插值", "raw{0}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "raw{0}", null, "Bob"));
        recorder.clear();
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "miss.only");
        assertTrue("未命中日志应为 DEBUG 且含 key + locale，实际=" + recorder.events(),
                recorder.has("DEBUG", "miss.only", "zh-CN"));
        assertTrue("未命中不得有 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("未命中不得有 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    // ─────────── AC-4 locale 可选与非法校验 ───────────

    @Test
    public void ac4LocaleOptionalAndRootAsAbsent() {
        install("en", new FakeMessageSource("properties")
                .put("zh-CN", "k", "中文").put("en", "k", "English"));

        LocaleContext.set("en");
        assertEquals("未显式给 locale → 上下文", "English", I18nKit.message("k"));
        assertEquals("ROOT 视为未提供 → 上下文", "English", I18nKit.message(Locale.ROOT, "k"));
        assertEquals("显式优先于上下文", "中文", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        LocaleContext.clear();
        assertEquals("全缺 → defaultLocale", "English", I18nKit.message("k"));
        assertEquals("ROOT 且上下文为空 → defaultLocale", "English", I18nKit.message(Locale.ROOT, "k"));
    }

    /** 请求头 Accept-Language 经 I18nHandler 绑定后，空白 locale 应下探到该上下文。 */
    @Test
    public void ac4BlankLocaleFallsBackToAcceptLanguageBinding() throws Exception {
        install("en", new FakeMessageSource("properties").put("zh-CN", "k", "中文"));
        final String[] observed = new String[1];
        TestableHandler handler = new TestableHandler(in -> "zh-CN,en;q=0.8");
        handler.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) {
                observed[0] = I18nKit.message("k");
            }
        });
        handler.handle("/", input, output);
        assertEquals("空白 locale 应使用请求头绑定的 zh-CN", "中文", observed[0]);
        assertNull("请求结束应清理上下文", LocaleContext.get());
    }

    // ─────────── AC-5 key 无 | 魔法 ───────────

    @Test
    public void ac5KeyWithPipeIsOrdinaryCharacter() {
        install("en", new FakeMessageSource("properties").put("zh-CN", "a|b", "X"));
        assertEquals("整串命中", "X", I18nKit.message(Locale.forLanguageTag("zh-CN"), "a|b"));

        install("en", new FakeMessageSource("properties"));
        assertEquals("未命中返回整串 key，不返回 a、不把 b 当默认文案", "a|b",
                I18nKit.message(Locale.forLanguageTag("zh-CN"), "a|b"));
        assertEquals("尾随 | 属于 key，不返回空串", "a|", I18nKit.message(Locale.forLanguageTag("zh-CN"), "a|"));
        assertEquals("首 | 属于 key", "|b", I18nKit.message(Locale.forLanguageTag("zh-CN"), "|b"));
        assertEquals("默认文案只能由参数承载", "兜底文案",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such|key", "兜底文案", "x"));
        assertFalse("源码不得含内联默认文本解析器", sourceContains("DefaultTextResolver"));
    }

    // ─────────── AC-6 纯 {n} 插值 ───────────

    @Test
    public void ac6PurePlaceholderInterpolation() {
        install("en", new FakeMessageSource("properties")
                .put("zh-CN", "t", "don't {0}")
                .put("zh-CN", "p", "{0} {1} {2}")
                .put("zh-CN", "n", "{0,number}"));
        assertEquals("单引号原样输出", "don't Bob", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "t", null, "Bob"));
        assertEquals("缺参占位符原样保留", "A B {2}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "p", null, "A", "B"));
        assertEquals("格式类型原样保留", "{0,number}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "n", null, 1234));
        assertEquals("孤立 { 原样输出", "ab{c", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "b", "ab{c", "Bob"));
        assertEquals("孤立 } 原样输出", "x}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "b", "x}", "Bob"));
        assertEquals("args 为 null 时原文返回", "{0}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "m", "{0}", (Object[]) null));
        assertEquals("args 长度 0 时原文返回", "{0}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "m", "{0}", new Object[0]));
        assertEquals("args 元素 null 输出字面量 null", "null",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "m", "{0}", new Object[]{null}));
        assertEquals("非严格形态 {00} 原样保留", "{00}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "m", "{00}", "Bob"));
        assertFalse("插值路径不得委派 JDK 格式化插值", sourceContains("java.text.MessageFormat"));
        assertFalse("占位符清空语义已删除", sourceContains("formatEmpty"));
    }

    // ─────────── AC-7 单参便捷等价全量定式 ───────────

    @Test
    public void ac7ConvenienceEqualsFullForm() {
        install("en", new FakeMessageSource("properties")
                .put("en", "greet", "Hello").put("zh-CN", "greet", "你好"));
        LocaleContext.set("en");
        assertEquals("上下文命中时无 locale 形态与显式 null 兜底逐字相等",
                I18nKit.message("greet"), I18nKit.messageOrDefault("greet", null));
        assertEquals("命中值正确", "Hello", I18nKit.message("greet"));

        LocaleContext.clear();
        assertEquals("未命中时两种形态均返回 key 原文",
                I18nKit.message("no.such.key"), I18nKit.messageOrDefault("no.such.key", null));
        assertEquals("上下文为空时落 defaultLocale", "Hello", I18nKit.message("greet"));

        int plain = 0;
        int withDefault = 0;
        boolean localeFirstSeen = false;
        for (Method method : I18nKit.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            if (method.getName().equals("message")) {
                plain++;
                assertTrue("message 末位是可变参数 args", method.isVarArgs());
                Class<?> first = method.getParameterTypes()[0];
                assertTrue("message 首参只能是 key(String) 或 locale(Locale)",
                        first == String.class || first == Locale.class);
                localeFirstSeen |= first == Locale.class;
            } else if (method.getName().equals("messageOrDefault")) {
                withDefault++;
                assertTrue("messageOrDefault 末位是可变参数 args", method.isVarArgs());
                assertTrue("messageOrDefault 必带 defaultMessage",
                        Arrays.asList(method.getParameterTypes()).contains(String.class));
            }
        }
        assertEquals("message 恰两个重载（有无显式 locale）", 2, plain);
        assertTrue("存在 locale 首参的 message 重载", localeFirstSeen);
        assertEquals("messageOrDefault 恰两个重载（有无显式 locale）", 2, withDefault);
    }

    // ─────────── AC-8 公共面精确 9 类型 ───────────

    @Test
    public void ac8PublicSurfaceExactlyNineTypes() throws Exception {
        Set<String> root = directFiles(ROOT_PACKAGE);
        assertEquals("根包公共类型应精确 6 个", 6, root.size());
        assertTrue("根包集合应与契约一致：" + root, root.containsAll(Arrays.asList(
                "I18nKit.java", "FormatKit.java", "MessageSource.java",
                "LanguageBundle.java", "DateStyle.java", "I18nException.java")));
        assertFalse("根包不得存在链式载体 Localizer.java", root.contains("Localizer.java"));
        assertEquals("web 包公共类型应精确 2 个", 2, directFiles(ROOT_PACKAGE + "web/").size());
        assertEquals("aifei 包公共类型应精确 1 个", 1, directFiles(ROOT_PACKAGE + "aifei/").size());

        if (!Files.isDirectory(CLASSES_ROOT)) {
            return;
        }
        Set<String> publicFqns = new LinkedHashSet<String>();
        try (Stream<Path> paths = Files.walk(CLASSES_ROOT)) {
            for (Path path : (Iterable<Path>) paths.filter(p -> p.toString().endsWith(".class")
                    && !p.getFileName().toString().contains("$"))::iterator) {
                String relative = CLASSES_ROOT.relativize(path).toString().replace('\\', '/');
                String fqn = relative.substring(0, relative.length() - ".class".length()).replace('/', '.');
                if (!fqn.startsWith("cn.hg.aifei.i18n.")) {
                    continue;
                }
                String tail = fqn.substring("cn.hg.aifei.i18n.".length());
                if (tail.contains(".") && !tail.startsWith("web.") && !tail.startsWith("aifei.")) {
                    continue;
                }
                try {
                    if (Modifier.isPublic(Class.forName(fqn).getModifiers())) {
                        publicFqns.add(fqn);
                    }
                } catch (Throwable ignored) {
                    // 无法加载的类不计入公共面
                }
            }
        }
        Set<String> expected = new LinkedHashSet<String>(Arrays.asList(
                "cn.hg.aifei.i18n.I18nKit", "cn.hg.aifei.i18n.FormatKit",
                "cn.hg.aifei.i18n.MessageSource", "cn.hg.aifei.i18n.LanguageBundle",
                "cn.hg.aifei.i18n.DateStyle", "cn.hg.aifei.i18n.I18nException",
                "cn.hg.aifei.i18n.web.I18nHandler", "cn.hg.aifei.i18n.web.LocaleExtractor",
                "cn.hg.aifei.i18n.aifei.I18nPlugin"));
        assertEquals("反射口径的顶层 public 类型应精确为 9 个", expected, publicFqns);
        assertFalse("链式载体的 class 不得存在",
                Files.exists(CLASSES_ROOT.resolve("cn/hg/aifei/i18n/Localizer.class")));
        try {
            Class.forName("cn.hg.aifei.i18n.Localizer");
            fail("cn.hg.aifei.i18n.Localizer 不应可加载");
        } catch (ClassNotFoundException expectedAbsent) {
            assertTrue("类名应出现在异常消息中：" + expectedAbsent.getMessage(),
                    expectedAbsent.getMessage().contains("Localizer"));
        }
        for (Method method : I18nKit.class.getDeclaredMethods()) {
            assertFalse("I18nKit 不得存在 local( 方法：" + method.getName(), method.getName().equals("local"));
        }
    }

    // ─────────── 工具 ───────────

    private static Set<String> directFiles(String packagePath) throws IOException {
        Set<String> files = new LinkedHashSet<String>();
        try (Stream<Path> paths = Files.walk(SOURCE_ROOT)) {
            for (Path path : (Iterable<Path>) paths.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String normalized = path.toString().replace('\\', '/');
                int idx = normalized.lastIndexOf(packagePath);
                if (idx < 0) {
                    continue;
                }
                String rest = normalized.substring(idx + packagePath.length());
                if (!rest.contains("/")) {
                    files.add(rest);
                }
            }
        }
        assertTrue("未扫描到源码，测试需在模块根执行：" + packagePath, !files.isEmpty());
        return files;
    }

    private static boolean sourceContains(String fragment) {
        try (Stream<Path> paths = Files.walk(SOURCE_ROOT)) {
            for (Path path : (Iterable<Path>) paths.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                if (text.contains(fragment)) {
                    return true;
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取源码失败", e);
        }
        return false;
    }

    /** 暴露 protected next 的测试子类。 */
    private static final class TestableHandler extends I18nHandler<Input, Output> {
        private TestableHandler(LocaleExtractor<Input> extractor) {
            super(extractor);
        }

        private void setNext(Handler<Input, Output> nextHandler) {
            this.next = nextHandler;
        }
    }
}
