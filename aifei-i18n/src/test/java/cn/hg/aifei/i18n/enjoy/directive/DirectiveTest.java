/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.enjoy.directive;

import cn.aifei.enjoy.Engine;
import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.MessageSource;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import cn.hg.aifei.i18n.internal.LocaleMeta;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import cn.hg.aifei.i18n.support.RecordingLogFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Enjoy 三条指令单测：
 *
 * <p>全部用例使用<strong>真实 Enjoy Engine</strong> 渲染内存模板（{@code getTemplateByString(...).renderToString(...)}），
 * 不靠模拟函数替代；零联网、零 HTTP 依赖。语言包由 {@link FakeMessageSource} 内存提供，引擎与门面每例重装，
 * 页面级 state 与请求级 LocaleContext 每例前后清理，用例间无共享可变状态。</p>
 *
 * <pre>
 * testLocalePositionIndependence     三式写法输出逐字相等
 * testLocaleAnyPositionKeepsArgsOrder  locale 置首/中/尾均提取，剩余参数顺序不变
 * testInterpolationAndMissingArg     {0} 插值 + 缺参占位符原样保留
 * testNoLocaleUsesEffectiveLocale    无 locale 走当前生效 locale
 * testPageLangGoverns                #lang('zh-CN') 后无 locale 文案跟随
 * testLocalOverrideNotPollutePage    局部 locale= 覆盖且不污染页面级
 * testBlankLocaleMeansNotProvided    locale='' / 纯空白 = 未提供，走页面级或当前生效 locale
 * testDirReadWriteAndIllegal         #dir 读写 + 非法值 IAE
 * testDirFallback                    dir 能力不可用 → ltr + WARN，不抛
 * testIllegalIae                     locale 重复 / 非法 / 缺 key → IAE
 * testPipeInKeyIsOrdinaryCharacter   key 内的 | 是普通字符，整串直传
 * testStringLiteralNotNamedArg       字符串常量 "locale='x'" 不被误判为具名参数
 * testLegacyLangParamAbsentFromTests 测试模板旧具名参数零残留（迁移防回归）
 * testRealEngineEndToEnd             真实引擎端到端逐字比对，零联网
 * testSameThreadNoLeak               同线程连续渲染不串
 * testPriorityChainNoFallback        优先级链高优先级不回退
 * </pre>
 */
public class DirectiveTest {

    private static final String ZH_HELLO = "你好，Bob";
    private static final String EN_HELLO = "Hello, Bob";
    private static final String AR_HELLO = "مرحباً، Bob";

    /** 迁移防回归扫描根：测试源码与测试资源（模块根执行）。 */
    private static final Path[] TEST_SCAN_ROOTS = {
            Paths.get("src/test/java"), Paths.get("src/test/resources")
    };
    /** 旧具名参数探测器：同一行的指令调用实参内出现 lang= 才算命中，不跨行、不含 HTML 属性/查询串/#lang 指令。 */
    private static final Pattern LEGACY_NAMED_PARAM =
            Pattern.compile("#i18n\\([^)\\r\\n]*\\blang\\s*=");

    private Engine engine;
    private LogFactory originalLogFactory;

    @Before
    public void setUp() {
        originalLogFactory = LogKit.get().getLogFactory();
        installFacade();
        // 独立引擎名，避免与 demo 的 "AIFEI" 主引擎及用例间相互污染
        this.engine = Engine.create("DirectiveTest-" + System.nanoTime());
        this.engine.setCacheStringTemplate(false);
        DirectiveRegistrar.register(this.engine);
        LocaleContext.clear();
        DirectivePageState.clear();
    }

    @After
    public void tearDown() {
        LogKit.get().setLogFactory(originalLogFactory);
        LocaleMeta.setDirectionResolver(null);
        LocaleContext.clear();
        DirectivePageState.clear();
        I18nHolder.clear();
    }

    /** 安装 I18nKit 门面：内存 FakeMessageSource 提供 zh-CN/en-US/ja-JP/ar-SA 文案。 */
    private static void installFacade() {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "zh-CN");
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> sources = new ArrayList<MessageSource>();
        sources.add(new FakeMessageSource("properties")
                .put("zh-CN", "hello", "你好，{0}")
                .put("en-US", "hello", "Hello, {0}")
                .put("ja-JP", "hello", "こんにちは、{0}")
                .put("ar-SA", "hello", "مرحباً، {0}")
                .put("zh-CN", "pair", "{0}->{1}")
                .put("en-US", "pair", "{0}->{1}")
                .put("ar-SA", "pair", "{0}->{1}")
                .put("zh-CN", "noarg", "无参文案")
                .put("zh-CN", "a|b", "含竖线文案")
                .put("en-US", "noarg", "no-arg"));
        I18nHolder.install(new I18nEngine(config, sources));
    }

    /** 真实引擎渲染内存模板（零联网、零 HTTP）。 */
    private String render(String template) {
        return engine.getTemplateByString(template).renderToString(new HashMap<String, Object>());
    }

    /** 断言模板渲染抛 IllegalArgumentException，且消息含全部给定片段（消息可定位）。 */
    private void assertIae(String template, String... fragments) {
        try {
            render(template);
            fail("期望抛出 IllegalArgumentException，模板: " + template);
        } catch (IllegalArgumentException e) {
            String message = e.getMessage();
            for (String fragment : fragments) {
                assertTrue("异常消息应含 [" + fragment + "]，实际: " + message,
                        message != null && message.contains(fragment));
            }
        }
    }

    /** 三式写法（locale 置中/置首/置尾）输出逐字相等。 */
    @Test
    public void testLocalePositionIndependence() {
        String middle = render("#i18n('hello', locale='zh-CN', 'Bob')");
        String first = render("#i18n(locale='zh-CN', 'hello', 'Bob')");
        String last = render("#i18n('hello', 'Bob', locale='zh-CN')");
        assertEquals(ZH_HELLO, middle);
        assertEquals("locale 置中应与置首逐字相等", middle, first);
        assertEquals("locale 置中应与置尾逐字相等", middle, last);
    }

    /** locale 置首/中/尾均提取，剩余位置参数顺序不变（双参数 {0}->{1}）。 */
    @Test
    public void testLocaleAnyPositionKeepsArgsOrder() {
        String middle = render("#i18n('pair', locale='zh-CN', 'A', 'B')");
        String first = render("#i18n(locale='zh-CN', 'pair', 'A', 'B')");
        String last = render("#i18n('pair', 'A', 'B', locale='zh-CN')");
        assertEquals("剩余参数须按原顺序 A->B", "A->B", middle);
        assertEquals("locale 置首不应打乱 args 顺序", middle, first);
        assertEquals("locale 置尾不应打乱 args 顺序", middle, last);
    }

    /** {0} 插值生效；缺参时占位符原样保留。 */
    @Test
    public void testInterpolationAndMissingArg() {
        assertEquals("有参应插值", ZH_HELLO, render("#i18n('hello', locale='zh-CN', 'Bob')"));
        assertEquals("缺参应原样保留占位符", "你好，{0}", render("#i18n('hello', locale='zh-CN')"));
    }

    /** 无 locale 时走当前生效 locale（请求级 LocaleContext）。 */
    @Test
    public void testNoLocaleUsesEffectiveLocale() {
        LocaleContext.set("en-US");
        assertEquals("无 locale 应走请求级 en-US", EN_HELLO + "|en-US",
                render("#i18n('hello','Bob')|#lang()"));
    }

    /** #lang('xxx') 设置页面级语言后，无 locale 的 #i18n 跟随该值。 */
    @Test
    public void testPageLangGoverns() {
        assertEquals("页面级 zh-CN 应生效", ZH_HELLO, render("#lang('zh-CN')#i18n('hello','Bob')"));
        DirectivePageState.clear();
        assertEquals("页面级 en-US 应生效", EN_HELLO, render("#lang('en-US')#i18n('hello','Bob')"));
    }

    /** 局部 ar-SA 取阿文，#lang() 仍读页面级 zh-CN（局部覆盖不污染页面值）。 */
    @Test
    public void testLocalOverrideNotPollutePage() {
        assertEquals("局部阿文且页面值不被污染", AR_HELLO + "|zh-CN",
                render("#lang('zh-CN')#i18n('hello', locale='ar-SA', 'Bob')|#lang()"));
        DirectivePageState.clear();
        assertEquals("局部条为阿文、其后无 locale 条仍跟随页面级 zh-CN", AR_HELLO + ZH_HELLO,
                render("#lang('zh-CN')#i18n('hello', locale='ar-SA','Bob')#i18n('hello','Bob')"));
    }

    /** locale='' / 纯空白 = 未提供：先页面级、再当前生效 locale；非空非法仍 IAE。 */
    @Test
    public void testBlankLocaleMeansNotProvided() {
        assertEquals("locale='' 应走页面级 en-US", EN_HELLO,
                render("#lang('en-US')#i18n('hello', locale='', 'Bob')"));
        DirectivePageState.clear();
        assertEquals("纯空白 locale='   ' 同样视为未提供，走页面级 zh-CN", ZH_HELLO,
                render("#lang('zh-CN')#i18n('hello', locale='   ', 'Bob')"));
        DirectivePageState.clear();
        LocaleContext.set("ar-SA");
        assertEquals("无页面级时 locale='' 走当前生效 locale ar-SA", AR_HELLO,
                render("#i18n('hello', locale='', 'Bob')"));
        DirectivePageState.clear();
        LocaleContext.clear();
        assertIae("#i18n('hello', locale='zh_CN_', 'Bob')", "locale 非法", "zh_CN_");
    }

    /** #dir('rtl') 后 #dir()=rtl；合法 locale 走 JDK 判定；非法值抛 IAE。 */
    @Test
    public void testDirReadWriteAndIllegal() {
        assertEquals("显式写 rtl 后读回 rtl", "rtl|rtl", render("#dir('rtl')|#dir()"));
        DirectivePageState.clear();
        assertEquals("ar-SA 复用 LocaleMeta/JDK 判定为 rtl", "rtl", render("#lang('ar-SA')#dir()"));
        DirectivePageState.clear();
        assertEquals("zh-CN 判定为 ltr", "ltr", render("#lang('zh-CN')#dir()"));
        assertIae("#dir('bad')", "dir 非法", "bad", "ltr / rtl");
    }

    /** dir 判定能力不可用 → ltr + WARN，不抛（注入判定器替身隔离，断言输出 + 日志级别）。 */
    @Test
    public void testDirFallback() {
        final RecordingLogFactory recorder = new RecordingLogFactory();
        LogKit.get().setLogFactory(recorder);
        LocaleMeta.setDirectionResolver(new LocaleMeta.DirectionResolver() {
            @Override
            public String resolve(Locale locale) {
                throw new LinkageError("模拟 java.desktop 缺失");
            }
        });
        recorder.clear();
        assertEquals("dir 降级为 ltr 且不抛", "你好，Bob|ltr",
                render("#lang('zh-CN')#i18n('hello','Bob')|#dir()"));
        assertTrue("dir 降级应 WARN 且含 dir/ltr/locale，实际=" + recorder.events(),
                recorder.has("WARN", "dir", "ltr", "locale="));
    }

    /** locale 具名参数重复 / 非法 BCP47 / 缺 key → IAE，消息可定位。 */
    @Test
    public void testIllegalIae() {
        assertIae("#i18n(locale='zh-CN', locale='en-US', 'hello')",
                "i18n 指令具名参数 locale 重复");
        assertIae("#i18n('hello', locale='zh_CN_', 'Bob')", "locale 非法", "zh_CN_");
        assertIae("#i18n(locale='zh-CN')", "key 不能为空");
    }

    /** args 中字符串常量 "locale='x'" 视为普通参数，不被当作具名参数。 */
    @Test
    public void testStringLiteralNotNamedArg() {
        assertEquals("字符串常量应作为普通 {0} 参数", "你好，locale='x'",
                render("#i18n('hello', \"locale='x'\", 'Bob')"));
        assertEquals("真 locale 优先，字符串常量仍只作普通参数", "Hello, locale='x'",
                render("#i18n('hello', locale='en-US', \"locale='x'\", 'Bob')"));
    }

    /** 迁移防回归：测试源码/资源中的模板不得再出现旧具名参数（探测器正负样本 + 全量扫描）。 */
    @Test
    public void testLegacyLangParamAbsentFromTests() throws IOException {
        // 正负样本：探测器须命中旧写法，且不误判 HTML lang 属性 / 查询串 / #lang 指令 / 新写法
        String call = "#i18n(";
        String legacy = "lang=";
        String legacyTemplate = call + "'hello', " + legacy + "'zh-CN', 'Bob')";
        assertEquals("探测器须命中旧写法", 1, countLegacyNamedParam(legacyTemplate));
        assertEquals("HTML lang 属性不得误判", 0, countLegacyNamedParam("<html lang=\"zh-CN\">"));
        assertEquals("查询串 ?lang= 不得误判", 0, countLegacyNamedParam("/i18n?lang=zh-CN"));
        assertEquals("#lang 指令不得误判", 0,
                countLegacyNamedParam("#lang('zh-CN')#i18n('hello','Bob')"));
        assertEquals("新写法 locale= 不得误判", 0,
                countLegacyNamedParam("#i18n('hello', locale='zh-CN', 'Bob')"));

        // 旧写法已非具名参数：'zh-CN' 沦为 args[0]，语言仍走页面级（迁移语义锁死）
        assertEquals("旧写法不得再切语言", "你好，zh-CN", render("#lang('zh-CN')" + legacyTemplate));

        // 全量扫描：残留文件一个都不允许；且必须真扫到文件（防空扫描假通过）
        List<String> offenders = new ArrayList<String>();
        int scanned = 0;
        for (Path root : TEST_SCAN_ROOTS) {
            if (!Files.exists(root)) {
                continue;
            }
            for (Path file : textFiles(root)) {
                scanned++;
                String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                int hits = countLegacyNamedParam(content);
                if (hits > 0) {
                    offenders.add(normalizePath(file) + "(x" + hits + ")");
                }
            }
        }
        assertTrue("须扫描到测试源码，实际文件数=" + scanned, scanned > 0);
        assertEquals("测试模板仍残留旧具名参数 " + legacy + "，" + offenders, 0, offenders.size());
    }

    /** 真实 Engine 渲染场景，输出逐字相等，零联网。 */
    @Test
    public void testRealEngineEndToEnd() {
        assertEquals("中文页嵌阿文 + 页面读值 + 方向：逐字相等",
                ZH_HELLO + "|" + AR_HELLO + "|zh-CN|ltr",
                render("#lang('zh-CN')#i18n('hello','Bob')|#i18n('hello', locale='ar-SA','Bob')|#lang()|#dir()"));
        DirectivePageState.clear();
        assertEquals("插值/字面量 + dir 显式覆盖：逐字相等",
                "你好，locale='x'|rtl|rtl",
                render("#i18n('hello', \"locale='x'\", 'Bob')|#dir('rtl')|#dir()"));
    }

    /** 同线程连续两次不同语言渲染不串（渲染前后 clear 隔离）。 */
    @Test
    public void testSameThreadNoLeak() {
        // 第一次渲染：页面级 zh-CN（模拟 IoHandler：render 前 clear）
        DirectivePageState.clear();
        String first = render("#lang('zh-CN')#i18n('hello','Bob')|#lang()");
        assertEquals(ZH_HELLO + "|zh-CN", first);

        // 第二次渲染：先 clear（finally 已清 + 渲染前再清），不设页面级，请求级 en-US
        DirectivePageState.clear();
        LocaleContext.set("en-US");
        String second = render("#i18n('hello','Bob')|#lang()");
        assertEquals("不得继承第一次的 zh-CN", EN_HELLO + "|en-US", second);

        // 第三次渲染：再 clear，请求级也清空 → 回落 defaultLocale，不继承上一次的 en-US
        DirectivePageState.clear();
        LocaleContext.clear();
        assertEquals("回落 defaultLocale，不串上一次请求级 en-US", ZH_HELLO + "|zh-CN",
                render("#i18n('hello','Bob')|#lang()"));
    }

    /** key 内的 | 是普通字符：按整串查询，命中返回译文、未命中返回 key 原文。 */
    @Test
    public void testPipeInKeyIsOrdinaryCharacter() {
        assertEquals("含 | 的 key 按整串命中", "含竖线文案",
                render("#i18n('a|b', locale='zh-CN', 'Bob')"));
        assertEquals("未命中返回含 | 的 key 原文，不切分", "no.such|key",
                render("#i18n('no.such|key', locale='zh-CN', 'Bob')"));
        assertEquals("尾随 | 仍是 key 的一部分", "a|",
                render("#i18n('a|', locale='zh-CN')"));
    }

    /** 请求头 en-US + 页面 zh-CN + 局部 ar-SA；高优先级存在时不向下回退。 */
    @Test
    public void testPriorityChainNoFallback() {
        LocaleContext.set("en-US");
        assertEquals("局部 ar-SA / 无 locale 与 #lang() 均 zh-CN（高优先级不回退）",
                AR_HELLO + "|" + ZH_HELLO + "|zh-CN",
                render("#lang('zh-CN')#i18n('hello', locale='ar-SA','Bob')|#i18n('hello','Bob')|#lang()"));
    }

    /** 统计文本中旧具名参数的命中次数。 */
    private static int countLegacyNamedParam(String text) {
        Matcher matcher = LEGACY_NAMED_PARAM.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /** 递归收集扫描根下的文本类文件（java / html / js / json / properties）。 */
    private static List<Path> textFiles(Path root) throws IOException {
        final List<Path> files = new ArrayList<Path>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile).filter(DirectiveTest::isTemplateFile).forEach(files::add);
        }
        return files;
    }

    private static boolean isTemplateFile(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".java") || name.endsWith(".html") || name.endsWith(".htm")
                || name.endsWith(".js") || name.endsWith(".json") || name.endsWith(".properties");
    }

    private static String normalizePath(Path path) {
        return path.toString().replace('\\', '/');
    }
}
