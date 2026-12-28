/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 整包导出的合并、排序、跳过与值对象契约单测。
 */
public class BundleExportTest {

    @Before
    public void setUp() {
        install(new FakeMessageSource("properties"));
    }

    @After
    public void tearDown() {
        Locales.clear();
        I18nEngine.clear();
    }

    /** 用当前默认 locale 安装引擎，来源按传入顺序叠加。 */
    private static void install(FakeMessageSource... sources) {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "en");
        I18nEngine.install(new I18nEngine(I18nConfig.parse(props),
                new ArrayList<MessageSource>(Arrays.asList(sources))));
    }

    private static LanguageBundle export(FakeMessageSource... sources) {
        install(sources);
        return I18nKit.bundle(Locale.forLanguageTag("zh-CN"));
    }

    @Test
    public void localeNameComesFromJdk() {
        LanguageBundle bundle = export(new FakeMessageSource("properties").put("zh-CN", "login.title", "登录"));
        Locale zh = Locale.forLanguageTag("zh-CN");
        assertEquals(zh.getDisplayName(zh), bundle.localeName());
        assertEquals("ltr", bundle.dir());
    }

    @Test
    public void dirRtlFromJdk() {
        install(new FakeMessageSource("properties"));
        assertEquals("rtl", I18nKit.bundle(Locale.forLanguageTag("ar")).dir());
        assertEquals("ltr", I18nKit.bundle(Locale.forLanguageTag("zh-CN")).dir());
    }

    @Test
    public void mergesListableSources() {
        LanguageBundle bundle = export(
                new FakeMessageSource("a").put("zh-CN", "k1", "v1"),
                new FakeMessageSource("b").put("zh-CN", "k2", "v2"));
        assertEquals("v1", bundle.messages().get("k1"));
        assertEquals("v2", bundle.messages().get("k2"));
    }

    @Test
    public void firstSourceWinsForDuplicateKey() {
        LanguageBundle bundle = export(
                new FakeMessageSource("a").put("zh-CN", "k", "first"),
                new FakeMessageSource("b").put("zh-CN", "k", "second"));
        assertEquals("first", bundle.messages().get("k"));
    }

    @Test
    public void keyOrderIsNaturalOrder() {
        FakeMessageSource source = new FakeMessageSource("properties")
                .put("zh-CN", "z.key", "z").put("zh-CN", "a.key", "a").put("zh-CN", "m.key", "m");
        LanguageBundle bundle = export(source);
        List<String> keys = new ArrayList<String>(bundle.messages().keySet());
        List<String> sorted = new ArrayList<String>(keys);
        Collections.sort(sorted);
        assertEquals("key 应按 String 自然序升序", sorted, keys);
    }

    @Test
    public void repeatedExportValuesEqual() {
        FakeMessageSource source = new FakeMessageSource("properties")
                .put("zh-CN", "k1", "v1").put("zh-CN", "k2", "v2");
        assertEquals(export(source).messages(), export(source).messages());
    }

    @Test
    public void exportIgnoresContext() {
        Locales.bind("en");
        LanguageBundle bundle = export(new FakeMessageSource("properties").put("zh-CN", "k", "中文"));
        assertEquals("中文", bundle.messages().get("k"));
    }

    @Test
    public void valuesAreRawStringsWithPlaceholders() {
        LanguageBundle bundle = export(new FakeMessageSource("properties").put("zh-CN", "hello", "hello {0}"));
        assertEquals("hello {0}", bundle.messages().get("hello"));
    }

    @Test
    public void nonListableSourceSkippedButSingleHitWorks() {
        FakeMessageSource nonListable = new FakeMessageSource("remote").listable(false)
                .put("zh-CN", "only", "remote-value");
        assertFalse(export(nonListable).messages().containsKey("only"));
        assertEquals("remote-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "only"));
    }

    @Test
    public void listFailureSkippedExportSucceeds() {
        LanguageBundle bundle = export(new FakeMessageSource("db").listFailing(true));
        assertNotNull("列举故障不应阻断导出", bundle);
        assertTrue(bundle.messages().isEmpty());
    }

    @Test
    public void singleAndBundleConsistent() {
        FakeMessageSource source = new FakeMessageSource("properties")
                .put("zh-CN", "k1", "v1").put("zh-CN", "k2", "v2");
        LanguageBundle bundle = export(source);
        for (Map.Entry<String, String> entry : bundle.messages().entrySet()) {
            assertEquals("单点与整包取值应一致: " + entry.getKey(),
                    entry.getValue(), I18nKit.message(Locale.forLanguageTag("zh-CN"), entry.getKey()));
        }
    }

    /** 整包导出不补齐缺译：默认语言独有的 key 不进其它语言整包，只有单点取文案走回退链。 */
    @Test
    public void bundleDoesNotFillMissingFromDefaultLocale() {
        install(new FakeMessageSource("properties").put("en", "default.only", "default value"));
        LanguageBundle zh = I18nKit.bundle(Locale.forLanguageTag("zh-CN"));
        assertTrue("目标语言整包不得混入默认语言缺译", zh.messages().isEmpty());
        assertEquals("单点取文案仍走默认语言回退", "default value",
                I18nKit.message(Locale.forLanguageTag("zh-CN"), "default.only"));
        assertEquals("默认语言整包含该 key", "default value",
                I18nKit.bundle(Locale.forLanguageTag("en")).messages().get("default.only"));
    }

    /** 导出不适用「未提供」语义：null 与 ROOT 均 IAE。 */
    @Test
    public void nullOrRootLocaleThrows() {
        Locales.bind("en");
        assertThrows(IllegalArgumentException.class, () -> I18nKit.bundle(null));
        assertEquals("locale 非法: null（不是合法 BCP 47）",
                assertThrows(IllegalArgumentException.class, () -> I18nKit.bundle((Locale) null)).getMessage());
        assertEquals("locale 非法: null（不是合法 BCP 47）",
                assertThrows(IllegalArgumentException.class, () -> I18nKit.bundle(Locale.ROOT)).getMessage());
    }

    @Test
    public void ofRejectsNullArguments() {
        assertEquals("locale 不能为 null", assertThrows(IllegalArgumentException.class,
                () -> LanguageBundle.of(null, new LinkedHashMap<String, String>())).getMessage());
        assertEquals("messages 不能为 null", assertThrows(IllegalArgumentException.class,
                () -> LanguageBundle.of(Locale.forLanguageTag("zh-CN"), null)).getMessage());
    }

    @Test
    public void messagesAreImmutableAndSorted() {
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("b", "2");
        source.put("a", "1");
        LanguageBundle bundle = LanguageBundle.of(Locale.forLanguageTag("zh-CN"), source);
        assertEquals(Arrays.asList("a", "b"), new ArrayList<String>(bundle.messages().keySet()));
        assertThrows(UnsupportedOperationException.class, () -> bundle.messages().put("c", "3"));
    }
}
