/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import cn.hg.aifei.i18n.internal.MessageInterpolator;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import cn.hg.aifei.i18n.support.RecordingLogFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 显式默认文案（{@code defaultMessage}）与纯 {@code {n}} 插值的语义单测。
 *
 * <pre>
 * 三分支   命中忽略默认文案并按 args 插值 / 未命中用默认文案插值 / 未命中无默认返回 key 原文
 * 插值     严格 {n} 替换、缺参与非严格形态原样、单引号不转义、args 元素 null 输出 null
 * key      含 | 为普通字符、整串查询；空白 key → IAE「key 不能为空」
 * 缓存/日志 同一 key 只回源一次；未命中 DEBUG 只含 key + locale，无 WARN / ERROR
 * </pre>
 */
public class DefaultMessageTest {

    private LogFactory originalLogFactory;
    private RecordingLogFactory recorder;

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

    private static void install(long ttl, FakeMessageSource... sources) {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "en");
        props.setProperty(I18nConfig.KEY_CACHE_TTL, String.valueOf(ttl));
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> list = new ArrayList<MessageSource>(Arrays.asList(sources));
        I18nHolder.install(new I18nEngine(config, list));
    }

    /** 命中译文时默认文案被完全忽略，按译文 + args 插值。 */
    @Test
    public void hitIgnoresDefaultMessage() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "greet", "你好，{0}"));
        assertEquals("你好，aifei", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "greet", "备用文案 {0}", "aifei"));
        assertEquals("默认文案与译文无关", "你好，aifei",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "greet", "完全不同的默认文案", "aifei"));
        assertEquals("无 args 时译文占位符原样保留", "你好，{0}",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "greet", "备用文案 {0}"));
    }

    /** 空串是命中：不得被默认文案顶替。 */
    @Test
    public void hitEmptyStringIsHit() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "empty", ""));
        assertEquals("", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "empty", "备用文案"));
    }

    /** 未命中且给了默认文案：默认文案按 args 正常插值（不出现空槽、不清空占位符）。 */
    @Test
    public void missUsesDefaultMessageWithArgs() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("你好 Bob", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "你好 {0}", "Bob"));
        assertEquals("缺参占位符原样保留", "你好 Bob {1}",
                I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "你好 {0} {1}", "Bob"));
        assertEquals("空串是合法默认文案", "", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", ""));
        assertEquals("空串默认文案不插值出空槽", "", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "no.such.key", "", "Bob"));
    }

    /** 未命中且无默认文案：返回 key 原文，不做插值。 */
    @Test
    public void missWithoutDefaultReturnsKeyRaw() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("no.such.key", I18nKit.message(Locale.forLanguageTag("zh-CN"), "no.such.key"));
        assertEquals("key 原文不插值", "raw{0}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "raw{0}", null, "Bob"));
    }

    /** 严格 {n} 之外的形态一律原样保留：{00} / { 0 } / {0,number} / 未闭合 / 孤立 }。 */
    @Test
    public void nonStrictPlaceholderKeptAsIs() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("{00}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "{00}", "Bob"));
        assertEquals("{ 0 }", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "{ 0 }", "Bob"));
        assertEquals("{0,number}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "{0,number}", 1234));
        assertEquals("ab{c", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "ab{c", "Bob"));
        assertEquals("x}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "x}", "Bob"));
        assertEquals("嵌套原样", "{0{1}}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "{0{1}}", "Bob", "Ann"));
    }

    /** 单引号不做转义：don't 原样输出。 */
    @Test
    public void singleQuoteNotEscaped() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("don't Bob", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "don't {0}", "Bob"));
        assertEquals("双写单引号原样保留两个", "don''t", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "don''t"));
    }

    /** args 为 null / 空数组等价无参数：原文返回。 */
    @Test
    public void argsNullOrEmptyReturnsPatternAsIs() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("你好 {0}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "你好 {0}", (Object[]) null));
        assertEquals("你好 {0}", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "你好 {0}", new Object[0]));
        assertEquals("你好 {0}", MessageInterpolator.format("你好 {0}"));
    }

    /** args 元素为 null：输出字面量 null。 */
    @Test
    public void nullArgElementRendersNullLiteral() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("你好 null", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "你好 {0}", (Object) null));
        assertEquals("null", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "{0}", new Object[]{null}));
    }

    /** key 内的 | 是普通字符：整串查询，命中返回译文、未命中返回 key 原文。 */
    @Test
    public void pipeInKeyIsOrdinaryCharacter() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "a|b", "X"));
        assertEquals("整串命中", "X", I18nKit.message(Locale.forLanguageTag("zh-CN"), "a|b"));
        assertEquals("未命中返回整串 key", "c|d", I18nKit.message(Locale.forLanguageTag("zh-CN"), "c|d"));
        assertEquals("尾随 | 不被吃掉", "a|", I18nKit.message(Locale.forLanguageTag("zh-CN"), "a|"));
        assertEquals("默认文案由参数承载", "d", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "c|d", "d"));
    }

    /** key 为 null / 空白 → IAE，消息逐字。 */
    @Test
    public void blankKeyThrows() {
        install(60000, new FakeMessageSource("properties"));
        assertKeyEmptyIae(null);
        assertKeyEmptyIae("");
        assertKeyEmptyIae("   ");
        assertKeyEmptyIae("\t");
    }

    /** 未命中 DEBUG 只含 key + locale，不含默认文案；无 WARN / ERROR。 */
    @Test
    public void debugLogOnlyKeyAndLocale() {
        install(60000, new FakeMessageSource("properties"));
        recorder.clear();
        assertEquals("备用文案", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "miss.key", "备用文案"));
        assertTrue("未命中应 DEBUG 且含 key + locale，实际=" + recorder.events(),
                recorder.has("DEBUG", "miss.key", "zh-CN"));
        assertTrue("DEBUG 不得含默认文案，实际=" + recorder.events(),
                !containsAny(recorder.ofLevel("DEBUG"), "备用文案"));
        assertTrue("未命中不应有 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("未命中不应有 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    /** 命中不产生未命中 DEBUG。 */
    @Test
    public void hitLogsNoMissDebug() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "k", "v"));
        recorder.clear();
        assertEquals("v", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "备用文案"));
        assertTrue("命中不应有 DEBUG，实际=" + recorder.events(), recorder.ofLevel("DEBUG").isEmpty());
    }

    /** 同一 key 只回源一次：默认文案不参与缓存键。 */
    @Test
    public void cacheSingleEntryPerKey() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install(60000, source);
        assertEquals("v", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认A"));
        assertEquals("v", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认B"));
        assertEquals("v", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认C {0}", "x"));
        assertEquals("命中态只回源一次，实际=" + source.getCalls(), 1, source.getCalls());

        FakeMessageSource missSource = new FakeMessageSource("properties");
        install(60000, missSource);
        assertEquals("默认A", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认A"));
        assertEquals("默认B", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认B"));
        assertEquals("未命中哨兵按 key 缓存（locale + 默认 locale 各一轮）",
                2, missSource.getCalls());
    }

    /** refresh() 清掉未命中哨兵后，来源补上译文即按命中返回。 */
    @Test
    public void refreshClearsMissSentinel() {
        FakeMessageSource source = new FakeMessageSource("properties");
        install(60000, source);
        assertEquals("默认A", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认A"));
        source.put("zh-CN", "k", "v");
        assertEquals("缓存未清前仍返回默认文案", "默认B", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认B"));
        I18nKit.refresh();
        assertEquals("v", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "k", "默认C"));
    }

    private static void assertKeyEmptyIae(String key) {
        assertEquals("异常文案必须逐字一致", "key 不能为空",
                assertThrows(IllegalArgumentException.class,
                        () -> I18nKit.messageOrDefault(key, "备用")).getMessage());
    }

    private static boolean containsAny(List<RecordingLogFactory.Event> events, String fragment) {
        for (RecordingLogFactory.Event event : events) {
            if (event.message.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
