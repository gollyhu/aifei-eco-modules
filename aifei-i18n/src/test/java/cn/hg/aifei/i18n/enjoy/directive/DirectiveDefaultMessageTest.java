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
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * {@code #i18n} 的具名 {@code default=} 与既有位置参数写法：真实 Enjoy Engine 渲染内存模板（零 HTTP）。
 *
 * <pre>
 * 未命中   #i18n('miss.key', default='你好 {0}', 'Bob')  → 你好 Bob
 * 命中     #i18n('greet', default='备用', 'Bob')          → 译文，default 被忽略
 * 位置参数 #i18n('hello','Bob')                          → Bob 是 args[0]，不是默认文案
 * 具名     locale= / default= 位置无关、可同时出现；重复 → IAE；缺 key → IAE「key 不能为空」
 * 边界     default='' 合法；default=null 视为未提供；"default='x'" / "locale='x'" 只是普通参数
 * 不变     #i18n(locale='') 走页面级；#lang('') 仍 IAE；#lang() / #dir() 行为不变
 * </pre>
 */
public class DirectiveDefaultMessageTest {

    private Engine engine;

    @Before
    public void setUp() {
        installFacade();
        this.engine = Engine.create("DirectiveDefaultMessageTest-" + System.nanoTime());
        this.engine.setCacheStringTemplate(false);
        DirectiveRegistrar.register(this.engine);
        LocaleContext.clear();
        DirectivePageState.clear();
    }

    @After
    public void tearDown() {
        LocaleContext.clear();
        DirectivePageState.clear();
        I18nHolder.clear();
    }

    private static void installFacade() {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "zh-CN");
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> sources = new ArrayList<MessageSource>();
        sources.add(new FakeMessageSource("properties")
                .put("zh-CN", "greet", "你好，{0}")
                .put("en-US", "greet", "Hello, {0}")
                .put("zh-CN", "hello", "你好，{0}")
                .put("en-US", "hello", "Hello, {0}")
                .put("zh-CN", "pair", "{0}->{1}"));
        I18nHolder.install(new I18nEngine(config, sources));
    }

    private String render(String template) {
        return render(template, new HashMap<String, Object>());
    }

    private String render(String template, Map<String, Object> data) {
        return engine.getTemplateByString(template).renderToString(data);
    }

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

    /** 未命中：default= 参与渲染并按 args 插值。 */
    @Test
    public void defaultAppliesOnMissWithArgs() {
        assertEquals("你好 Bob", render("#i18n('miss.key', default='你好 {0}', 'Bob')"));
        assertEquals("缺参占位符原样保留", "你好 Bob {1}",
                render("#i18n('miss.key', default='你好 {0} {1}', 'Bob')"));
        assertEquals("无参形态也能用默认文案", "备用文案",
                render("#i18n('miss.key', default='备用文案')"));
    }

    /** 命中：default= 被完全忽略。 */
    @Test
    public void defaultIgnoredOnHit() {
        assertEquals("你好，Bob", render("#i18n('greet', default='备用文案', 'Bob')"));
        assertEquals("默认文案与译文无关", "你好，Bob",
                render("#i18n('greet', locale='zh-CN', default='完全不同的默认文案 {0}', 'Bob')"));
        assertEquals("无 args 时译文占位符原样保留", "你好，{0}",
                render("#i18n('greet', default='备用文案')"));
    }

    /** 既有写法不被破坏：第二个位置参数恒为 args[0]，永不是默认文案。 */
    @Test
    public void positionalArgsUnchanged() {
        assertEquals("第二位置参数是插值参数", "你好，Bob", render("#i18n('hello','Bob')"));
        assertEquals("无参数形态输出译文原文", "你好，{0}", render("#i18n('hello')"));
        assertEquals("args[0] 确为 Bob，args[1] 缺参", "Bob->{1}", render("#i18n('pair','Bob')"));
        assertEquals("两参按序插入", "A->B", render("#i18n('pair','A','B')"));
    }

    /** 具名参数位置无关：locale= 与 default= 任意位置、可同时出现，输出逐字相等。 */
    @Test
    public void namedParamsPositionIndependent() {
        String middle = render("#i18n('miss.key', locale='zh-CN', default='备用 {0}', 'Bob')");
        assertEquals("备用 Bob", middle);
        assertEquals("default= 置于 locale= 之后应逐字相等", middle,
                render("#i18n('miss.key', default='备用 {0}', 'Bob', locale='zh-CN')"));
        assertEquals("default= 置于最前应逐字相等", middle,
                render("#i18n(default='备用 {0}', 'miss.key', 'Bob', locale='zh-CN')"));
        assertEquals("locale= 置于最前应逐字相等", middle,
                render("#i18n(locale='zh-CN', default='备用 {0}', 'miss.key', 'Bob')"));
        assertEquals("两具名参数分列位置参数两侧应逐字相等", middle,
                render("#i18n(locale='zh-CN', 'miss.key', 'Bob', default='备用 {0}')"));
    }

    /** 具名参数重复 → IAE，消息逐字可定位。 */
    @Test
    public void duplicateNamedParamRejected() {
        assertIae("#i18n('hello', locale='zh-CN', locale='en-US', 'Bob')",
                "i18n 指令具名参数 locale 重复");
        assertIae("#i18n('hello', default='A', default='B', 'Bob')",
                "i18n 指令具名参数 default 重复");
    }

    /** 缺 key → IAE「key 不能为空」。 */
    @Test
    public void missingKeyRejected() {
        assertIae("#i18n(default='备用')", "key 不能为空");
        assertIae("#i18n(locale='zh-CN')", "key 不能为空");
        assertIae("#i18n(locale='zh-CN', default='备用')", "key 不能为空");
    }

    /** default='' 是合法默认文案；default=null 视为未提供，退回 key 原文。 */
    @Test
    public void emptyAndNullDefaultValue() {
        assertEquals("空串是合法默认文案", "", render("#i18n('miss.key', locale='zh-CN', default='')"));
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("nullDefault", null);
        assertEquals("null 右值视为未提供，未命中返回 key 原文", "miss.key",
                render("#i18n('miss.key', locale='zh-CN', default=nullDefault)", data));
        assertNull("数据位未参与其它语义", data.get("nullDefault"));
    }

    /** 字符串常量 "default='x'" / "locale='x'" 视为普通参数，不被误判为具名参数。 */
    @Test
    public void stringLiteralNotTreatedAsNamedParam() {
        assertEquals("字符串常量应作为 args[0]", "你好，default='x'",
                render("#i18n('hello', \"default='x'\", 'Bob')", new HashMap<String, Object>()));
        assertEquals("真 default= 优先，字符串常量仍只作参数", "备用 default='x'",
                render("#i18n('miss.key', locale='zh-CN', default='备用 {0}', \"default='x'\")"));
        assertEquals("locale 字符串常量同样只作参数", "你好，locale='x'",
                render("#i18n('hello', \"locale='x'\")"));
        assertEquals("真 locale= 优先，locale 字符串常量仍只作 args[0]", "Hello, locale='x'",
                render("#i18n('hello', locale='en-US', \"locale='x'\")"));
    }

    /** locale='' / 纯空白视为未提供、走页面级或当前生效 locale；非空非法仍 IAE。 */
    @Test
    public void blankLocaleFallsBackToPageLevel() {
        assertEquals("locale='' 应走页面级 en-US", "Hello, Bob",
                render("#lang('en-US')#i18n('hello', locale='', 'Bob')"));
        DirectivePageState.clear();
        assertEquals("纯空白 locale='   ' 同样视为未提供，走页面级 en-US", "Hello, Bob",
                render("#lang('en-US')#i18n('hello', locale='   ', 'Bob')"));
        DirectivePageState.clear();
        LocaleContext.set("en-US");
        assertEquals("无页面级时 locale='' 走当前生效 locale", "Hello, Bob",
                render("#i18n('hello', locale='', 'Bob')"));
        DirectivePageState.clear();
        LocaleContext.clear();
        assertIae("#i18n('hello', locale='zh_CN_', 'Bob')", "locale 非法", "zh_CN_");
    }

    /** #lang('') 仍 IAE（与 locale='' 是两条契约）；#lang() / #dir() 行为不变。 */
    @Test
    public void langDirContractsUnchanged() {
        assertIae("#lang('')", "locale 非法");
        assertEquals("指令名 lang 不变：locale='' 合法而 #lang('') 非法", "Hello, Bob",
                render("#lang('en-US')#i18n('hello', locale='', 'Bob')"));
        assertEquals("页面级读写不变", "zh-CN|你好，Bob",
                render("#lang('zh-CN')#lang()|#i18n('hello','Bob')"));
        DirectivePageState.clear();
        assertEquals("dir 读值仍走 JDK 判定", "ltr", render("#lang('zh-CN')#dir()"));
    }
}
