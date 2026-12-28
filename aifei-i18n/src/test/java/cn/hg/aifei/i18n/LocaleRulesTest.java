/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.Locales;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

/**
 * locale 规则单测：规范化、生效 locale 三级解析、语种声明解析与白名单、请求上下文、书写方向。
 */
public class LocaleRulesTest {

    @After
    public void tearDown() {
        Locales.clear();
    }

    @Test
    public void normalizeConvertsUnderscoreAndCase() {
        assertEquals("zh-CN", Locales.normalize("zh_CN"));
        assertEquals("zh-CN", Locales.normalize("zh-cn"));
        assertEquals("zh-Hant-TW", Locales.normalize("ZH_hant_tw"));
        assertEquals("zh-Hans", Locales.normalize(" zh-Hans "));
    }

    @Test
    public void normalizeIllegalThrows() {
        assertEquals("locale 非法: zh_CN_（不是合法 BCP 47）",
                assertThrows(IllegalArgumentException.class, () -> Locales.normalize("zh_CN_")).getMessage());
        assertEquals("locale 非法: null（不是合法 BCP 47）",
                assertThrows(IllegalArgumentException.class, () -> Locales.normalize(null)).getMessage());
        assertEquals("locale 非法:    （不是合法 BCP 47）",
                assertThrows(IllegalArgumentException.class, () -> Locales.normalize("   ")).getMessage());
    }

    @Test
    public void tryNormalizeReturnsNullForBlankAndIllegal() {
        assertNull(Locales.tryNormalize(null));
        assertNull(Locales.tryNormalize("  "));
        assertNull(Locales.tryNormalize("garbage!!"));
        assertNull(Locales.tryNormalize("en-US;q=0.8"));
        assertNull(Locales.tryNormalize("en-US,zh-CN"));
    }

    @Test
    public void tryNormalizeFoldsEmptyLanguageToNull() {
        assertNull("und 折叠为 null", Locales.tryNormalize("und"));
        assertNull("und-US 语言部分为空，同样折叠", Locales.tryNormalize("und-US"));
    }

    @Test
    public void tagOfTreatsNullAndRootAsAbsent() {
        assertNull(Locales.tagOf(null));
        assertNull(Locales.tagOf(Locale.ROOT));
        assertEquals("zh-CN", Locales.tagOf(Locale.forLanguageTag("zh-CN")));
    }

    @Test
    public void toLocaleReturnsRootWhenUnparsable() {
        assertEquals(Locale.ROOT, Locales.toLocale(null));
        assertEquals(Locale.ROOT, Locales.toLocale("  "));
        assertEquals(Locale.ROOT, Locales.toLocale("garbage!!"));
        assertEquals("zh-CN", Locales.toLocale("zh_CN").toLanguageTag());
    }

    @Test
    public void resolveExplicitWinsOverContextAndDefault() {
        Locales.bind("ja-JP");
        assertEquals("zh-CN", Locales.resolve("zh_CN", Locales.context(), "en-US"));
    }

    @Test
    public void resolveContextWinsOverDefaultWhenExplicitAbsent() {
        Locales.bind("ja-JP");
        assertEquals("ja-JP", Locales.resolve(null, Locales.context(), "en-US"));
        assertEquals("ja-JP", Locales.resolve("  ", Locales.context(), "en-US"));
    }

    @Test
    public void resolveFallsBackToDefaultWhenNothingProvided() {
        assertEquals("en-US", Locales.resolve(null, Locales.context(), "en-US"));
    }

    @Test
    public void resolveIllegalExplicitThrows() {
        assertThrows(IllegalArgumentException.class, () -> Locales.resolve("zh_CN_", null, "en-US"));
    }

    @Test
    public void parseAcceptLanguageTakesFirstLegalSegment() {
        assertEquals("zh-CN", Locales.parseAcceptLanguage("zh-CN,en;q=0.8", Collections.<String>emptyList()));
        assertEquals("ja-JP", Locales.parseAcceptLanguage("garbage!!,ja-JP", null));
    }

    @Test
    public void parseAcceptLanguageAppliesWhitelist() {
        List<String> whitelist = Arrays.asList("zh-CN", "en-US");
        assertEquals("en-US", Locales.parseAcceptLanguage("fr-FR,en-US", whitelist));
        assertNull("白名单外一律不接受", Locales.parseAcceptLanguage("fr-FR,de-DE", whitelist));
        assertEquals("未设白名单时接受首个合法语种", "fr-FR",
                Locales.parseAcceptLanguage("fr-FR", Collections.<String>emptyList()));
    }

    @Test
    public void parseAcceptLanguageBlankReturnsNull() {
        assertNull(Locales.parseAcceptLanguage(null, null));
        assertNull(Locales.parseAcceptLanguage("   ", null));
        assertNull(Locales.parseAcceptLanguage(";q=0.8", null));
    }

    @Test
    public void contextBindGetClear() {
        assertNull("默认未绑定", Locales.context());
        Locales.bind("zh-CN");
        assertEquals("zh-CN", Locales.context());
        Locales.bind(null);
        assertNull("绑 null 等价移除", Locales.context());
        Locales.bind("en-US");
        Locales.clear();
        assertNull(Locales.context());
    }

    @Test
    public void dirComesFromJdk() {
        assertEquals("rtl", Locales.dir(Locale.forLanguageTag("ar-SA")));
        assertEquals("ltr", Locales.dir(Locale.forLanguageTag("zh-CN")));
    }
}
