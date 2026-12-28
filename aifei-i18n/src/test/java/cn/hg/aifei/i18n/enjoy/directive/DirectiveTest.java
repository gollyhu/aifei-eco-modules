/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.enjoy.directive;

import cn.aifei.enjoy.Engine;
import cn.hg.aifei.i18n.MessageSource;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * {@code #i18n} 指令单测。
 *
 * <p>全部用例用真实 Enjoy Engine 渲染内存模板（零联网、零 HTTP 依赖）；语言包由内存来源提供，
 * 引擎与门面每例重装，请求上下文每例前后清理，用例间无共享可变状态。</p>
 *
 * <pre>
 * testLocalePositionIndependence       三式写法输出逐字相等
 * testLocaleAnyPositionKeepsArgsOrder  locale 置首 / 中 / 尾均提取，剩余参数顺序不变
 * testInterpolationAndMissingArg       {0} 插值 + 缺参占位符原样保留
 * testNestedBracesInterpolation        花括号不再整体保留，内层占位符照常替换
 * testNoLocaleUsesEffectiveLocale      无 locale 走当前生效 locale
 * testBlankLocaleMeansNotProvided      locale='' 视为未提供，走生效 locale
 * testIllegalIae                       locale 重复 / 非法 / 缺 key → IAE
 * testNullKeyIae                       首参为 null 字面量或空变量 → IAE；非字符串非 null 走 String.valueOf
 * testStringLiteralNotNamedArg         字符串常量不被误判为具名参数
 * testPipeInKeyIsOrdinaryCharacter     key 内的 | 是普通字符，整串直传
 * testRealEngineEndToEnd               真实引擎端到端逐字比对
 * testSameThreadNoLeak                 同线程连续渲染不串
 * </pre>
 */
public class DirectiveTest {

    private static final String ZH_HELLO = "你好，Bob";
    private static final String EN_HELLO = "Hello, Bob";
    private static final String AR_HELLO = "مرحباً، Bob";

    private Engine engine;

    @Before
    public void setUp() {
        installFacade();
        // 独立引擎名，避免与 demo 的 "AIFEI" 主引擎及用例间相互污染
        this.engine = Engine.create("DirectiveTest-" + System.nanoTime());
        this.engine.setCacheStringTemplate(false);
        engine.addDirective("i18n", I18nDirective.class, true);
        Locales.clear();
    }

    @After
    public void tearDown() {
        Locales.clear();
        I18nEngine.clear();
    }

    /** 安装门面：内存来源提供 zh-CN / en-US / ja-JP / ar-SA 文案。 */
    private static void installFacade() {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "zh-CN");
        List<MessageSource> sources = new ArrayList<MessageSource>();
        sources.add(new FakeMessageSource("properties")
                .put("zh-CN", "hello", "你好，{0}")
                .put("en-US", "hello", "Hello, {0}")
                .put("ja-JP", "hello", "こんにちは、{0}")
                .put("ar-SA", "hello", "مرحباً، {0}")
                .put("zh-CN", "pair", "{0}->{1}")
                .put("en-US", "pair", "{0}->{1}")
                .put("zh-CN", "nested", "{{0}}")
                .put("zh-CN", "a|b", "含竖线文案")
                .put("en-US", "noarg", "no-arg"));
        I18nEngine.install(new I18nEngine(I18nConfig.parse(props), sources));
    }

    /** 真实引擎渲染内存模板（零联网、零 HTTP）。 */
    private String render(String template) {
        return engine.getTemplateByString(template).renderToString(new HashMap<String, Object>());
    }

    /** 断言渲染抛 IllegalArgumentException，且消息含全部给定片段。 */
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

    @Test
    public void testLocalePositionIndependence() {
        String middle = render("#i18n('hello', locale='zh-CN', 'Bob')");
        String first = render("#i18n(locale='zh-CN', 'hello', 'Bob')");
        String last = render("#i18n('hello', 'Bob', locale='zh-CN')");
        assertEquals(ZH_HELLO, middle);
        assertEquals("locale 置中应与置首逐字相等", middle, first);
        assertEquals("locale 置中应与置尾逐字相等", middle, last);
    }

    @Test
    public void testLocaleAnyPositionKeepsArgsOrder() {
        String middle = render("#i18n('pair', locale='zh-CN', 'A', 'B')");
        String first = render("#i18n(locale='zh-CN', 'pair', 'A', 'B')");
        String last = render("#i18n('pair', 'A', 'B', locale='zh-CN')");
        assertEquals("剩余参数须按原顺序 A->B", "A->B", middle);
        assertEquals("locale 置首不应打乱 args 顺序", middle, first);
        assertEquals("locale 置尾不应打乱 args 顺序", middle, last);
    }

    @Test
    public void testInterpolationAndMissingArg() {
        assertEquals("有参应插值", ZH_HELLO, render("#i18n('hello', locale='zh-CN', 'Bob')"));
        assertEquals("缺参应原样保留占位符", "你好，{0}", render("#i18n('hello', locale='zh-CN')"));
    }

    @Test
    public void testNestedBracesInterpolation() {
        assertEquals("花括号不再整体保留", "{Bob}", render("#i18n('nested', locale='zh-CN', 'Bob')"));
    }

    @Test
    public void testNoLocaleUsesEffectiveLocale() {
        Locales.bind("en-US");
        assertEquals("无 locale 走请求上下文", EN_HELLO, render("#i18n('hello','Bob')"));
        Locales.clear();
        assertEquals("无上下文落 defaultLocale", ZH_HELLO, render("#i18n('hello','Bob')"));
    }

    @Test
    public void testBlankLocaleMeansNotProvided() {
        Locales.bind("en-US");
        assertEquals("locale='' 视为未提供", EN_HELLO, render("#i18n('hello', locale='', 'Bob')"));
        assertEquals("纯空白同样视为未提供", EN_HELLO, render("#i18n('hello', locale='   ', 'Bob')"));
    }

    @Test
    public void testIllegalIae() {
        assertIae("#i18n(locale='zh-CN', locale='en-US', 'hello')", "i18n 指令具名参数 locale 重复");
        assertIae("#i18n('hello', locale='zh_CN_', 'Bob')", "locale 非法", "zh_CN_");
        assertIae("#i18n(locale='zh-CN')", "key 不能为空");
    }

    @Test
    public void testNullKeyIae() {
        assertIae("#i18n(null)", "key 不能为空");
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("nullKey", null);
        try {
            engine.getTemplateByString("#i18n(nullKey)").renderToString(data);
            fail("变量求值为 null 时应抛 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue("异常消息应含 [key 不能为空]，实际: " + e.getMessage(),
                    e.getMessage() != null && e.getMessage().contains("key 不能为空"));
        }
        assertEquals("非字符串非 null 的 key 按 String.valueOf 处理", "123", render("#i18n(123)"));
    }

    @Test
    public void testStringLiteralNotNamedArg() {
        assertEquals("字符串常量应作为普通 {0} 参数", "你好，locale='x'",
                render("#i18n('hello', \"locale='x'\", 'Bob')"));
    }

    @Test
    public void testPipeInKeyIsOrdinaryCharacter() {
        assertEquals("含 | 的 key 按整串命中", "含竖线文案",
                render("#i18n('a|b', locale='zh-CN')"));
        assertEquals("未命中返回含 | 的 key 原文，不切分", "no.such|key",
                render("#i18n('no.such|key', locale='zh-CN', 'Bob')"));
    }

    @Test
    public void testRealEngineEndToEnd() {
        assertEquals("中文 + 局部阿文 + 局部日文：逐字相等",
                ZH_HELLO + "|" + AR_HELLO + "|こんにちは、Bob",
                render("#i18n('hello','Bob')|#i18n('hello', locale='ar-SA','Bob')"
                        + "|#i18n('hello', locale='ja-JP','Bob')"));
    }

    @Test
    public void testSameThreadNoLeak() {
        Locales.bind("en-US");
        assertEquals(EN_HELLO, render("#i18n('hello','Bob')"));
        Locales.clear();
        assertEquals("不得继承上一次请求的语言", ZH_HELLO, render("#i18n('hello','Bob')"));
    }
}
