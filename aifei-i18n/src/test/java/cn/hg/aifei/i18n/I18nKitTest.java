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
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 取文案核心路径单测：回退链、叠加顺序、缓存、并发、入参校验、生效语言、外部语种串解析。
 */
public class I18nKitTest {

    @After
    public void tearDown() {
        I18nEngine.clear();
        Locales.clear();
    }

    /** 安装内存引擎：默认 locale + 说明顺序的来源。 */
    private static void install(String defaultLocale, FakeMessageSource... sources) {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, defaultLocale);
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> list = new ArrayList<MessageSource>(Arrays.asList(sources));
        I18nEngine.install(new I18nEngine(config, list));
    }

    @Test
    public void messageHitWithExplicitLocale() {
        install("en", new FakeMessageSource("properties").put("zh-CN", "login.title", "登录"));
        assertEquals("登录", I18nKit.message(Locale.forLanguageTag("zh-CN"), "login.title"));
    }

    @Test
    public void messageUsesEffectiveLocaleFromContext() {
        install("en", new FakeMessageSource("properties")
                .put("zh-CN", "k", "中文").put("en", "k", "English"));
        Locales.bind("zh-CN");
        assertEquals("中文", I18nKit.message("k"));
        assertEquals("zh-CN", I18nKit.locale().toLanguageTag());
    }

    @Test
    public void messageFallsBackToDefaultLocaleWhenNoContext() {
        install("en", new FakeMessageSource("properties").put("en", "k", "English"));
        assertEquals("English", I18nKit.message("k"));
        assertEquals("en", I18nKit.locale().toLanguageTag());
    }

    @Test
    public void messageInterpolatesPositionalArgs() {
        install("en", new FakeMessageSource("properties").put("en", "hello", "hello {0}"));
        assertEquals("hello Bob", I18nKit.message(Locale.forLanguageTag("en"), "hello", "Bob"));
    }

    @Test
    public void messageMissingArgKeepsPlaceholder() {
        install("en", new FakeMessageSource("properties")
                .put("en", "hello", "hello {0}")
                .put("en", "hello2", "hello {1}"));
        assertEquals("hello {0}", I18nKit.message(Locale.forLanguageTag("en"), "hello"));
        assertEquals("缺参占位符原样保留", "hello {1}", I18nKit.message(Locale.forLanguageTag("en"), "hello2", "Bob"));
    }

    /** 插值只替换严格 {@code {n}}；花括号不再整体保留，内层占位符照常替换。 */
    @Test
    public void messageKeepsNonStrictPlaceholders() {
        install("en", new FakeMessageSource("properties")
                .put("en", "nested", "{{0}}")
                .put("en", "padded", "{ 0 }|{00}|{0,number}|{0"));
        assertEquals("{{0}} 内层占位符照常替换", "{Bob}",
                I18nKit.message(Locale.forLanguageTag("en"), "nested", "Bob"));
        assertEquals("{ 0 }|{00}|{0,number}|{0",
                I18nKit.message(Locale.forLanguageTag("en"), "padded", "Bob"));
    }

    @Test
    public void messageMissReturnsKeyWithoutThrow() {
        install("en", new FakeMessageSource("properties"));
        assertEquals("no.such.key", I18nKit.message(Locale.forLanguageTag("zh-CN"), "no.such.key"));
    }

    @Test
    public void emptyStringIsHit() {
        install("en", new FakeMessageSource("properties").put("zh-CN", "empty", ""));
        assertEquals("", I18nKit.message(Locale.forLanguageTag("zh-CN"), "empty"));
    }

    @Test
    public void fallbackToDefaultLocaleAcrossSources() {
        install("en",
                new FakeMessageSource("db"),
                new FakeMessageSource("properties").put("en", "k", "default-value"));
        assertEquals("default-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void overlayOrderFirstHitWins() {
        install("en",
                new FakeMessageSource("first").put("zh-CN", "k", "first-value"),
                new FakeMessageSource("second").put("zh-CN", "k", "second-value"));
        assertEquals("first-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void cacheHitWithinTtl() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install("en", source);
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        assertEquals("TTL 内来源只被调用一次", 1, source.getCalls());
    }

    @Test
    public void refreshClearsCache() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install("en", source);
        assertEquals("v", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        I18nKit.refresh();
        assertEquals("v", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        assertEquals("refresh 后重新回源", 2, source.getCalls());
    }

    @Test
    public void sourceFailureFallsBackNoThrow() {
        install("en",
                new FakeMessageSource("db").failing(true),
                new FakeMessageSource("properties").put("zh-CN", "k", "ok"));
        assertEquals("ok", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void allSourcesFailReturnsKey() {
        install("en",
                new FakeMessageSource("db").failing(true),
                new FakeMessageSource("remote").failing(true));
        assertEquals("k", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void sourceFailureTriggersDefaultLocaleFallback() {
        install("en",
                new FakeMessageSource("db").failing(true),
                new FakeMessageSource("properties").put("en", "k", "en-value"));
        assertEquals("en-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void rootLocaleTreatedAsAbsent() {
        install("zh-CN", new FakeMessageSource("properties").put("zh-CN", "k", "值"));
        assertEquals("ROOT 视为未提供 → 落 defaultLocale", "值", I18nKit.message(Locale.ROOT, "k"));
    }

    @Test
    public void blankKeyThrows() {
        install("en", new FakeMessageSource("properties"));
        assertEquals("key 不能为空",
                assertThrows(IllegalArgumentException.class, () -> I18nKit.message((String) null)).getMessage());
        assertEquals("key 不能为空",
                assertThrows(IllegalArgumentException.class, () -> I18nKit.message("  ")).getMessage());
        assertEquals("key 不能为空",
                assertThrows(IllegalArgumentException.class,
                        () -> I18nKit.message(Locale.forLanguageTag("en"), "")).getMessage());
    }

    @Test
    public void dirFollowsEffectiveLocale() {
        install("zh-CN", new FakeMessageSource("properties"));
        assertEquals("ltr", I18nKit.dir());
        Locales.bind("ar-SA");
        assertEquals("rtl", I18nKit.dir());
    }

    @Test
    public void concurrentLocalesDoNotBleed() throws InterruptedException {
        install("en", new FakeMessageSource("properties")
                .put("zh-CN", "k", "中文").put("en", "k", "English"));
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> zhResult = new AtomicReference<String>();
        final AtomicReference<String> enResult = new AtomicReference<String>();
        Thread zh = new Thread(new Runnable() {
            @Override
            public void run() {
                await(latch);
                zhResult.set(I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
            }
        });
        Thread en = new Thread(new Runnable() {
            @Override
            public void run() {
                await(latch);
                enResult.set(I18nKit.message(Locale.forLanguageTag("en"), "k"));
            }
        });
        zh.start();
        en.start();
        latch.countDown();
        zh.join();
        en.join();
        assertEquals("中文", zhResult.get());
        assertEquals("English", enResult.get());
    }

    @Test
    public void localeOfNormalTag() {
        assertEquals("zh-CN", I18nKit.localeOf("zh-CN").toLanguageTag());
        assertEquals("zh-Hans-CN", I18nKit.localeOf("zh-Hans-CN").toLanguageTag());
        assertEquals("ar-SA", I18nKit.localeOf("ar-SA").toLanguageTag());
        assertEquals("xx", I18nKit.localeOf("xx").toLanguageTag());
    }

    @Test
    public void localeOfNormalizesCase() {
        assertEquals("zh-CN", I18nKit.localeOf("zh-cn").toLanguageTag());
        assertEquals("zh-CN", I18nKit.localeOf("ZH-CN").toLanguageTag());
        assertEquals("zh-Hant-TW", I18nKit.localeOf("ZH_hant_tw").toLanguageTag());
    }

    @Test
    public void localeOfAcceptsUnderscoreAndBlanksAround() {
        assertEquals("zh-CN", I18nKit.localeOf("zh_CN").toLanguageTag());
        assertEquals("zh-CN", I18nKit.localeOf(" zh_CN ").toLanguageTag());
    }

    @Test
    public void localeOfBlankReturnsNull() {
        assertNull(I18nKit.localeOf(""));
        assertNull(I18nKit.localeOf("   "));
    }

    @Test
    public void localeOfIllegalReturnsNull() {
        assertNull(I18nKit.localeOf("garbage!!"));
        assertNull(I18nKit.localeOf("zh_CN_"));
        assertNull(I18nKit.localeOf("zh_CN.UTF-8"));
        assertNull(I18nKit.localeOf("en-US;q=0.8"));
        assertNull(I18nKit.localeOf("en-US,zh-CN"));
    }

    @Test
    public void localeOfUndReturnsNull() {
        assertNull(I18nKit.localeOf("und"));
        assertNull(I18nKit.localeOf("und-US"));
    }

    @Test
    public void localeOfNullReturnsNull() {
        assertNull(I18nKit.localeOf(null));
    }

    /** 纯静态解析：不依赖装配、不看白名单、不读写请求上下文。 */
    @Test
    public void localeOfWorksWithoutPluginAndIgnoresWhitelistAndContext() {
        I18nEngine.clear();
        Locales.clear();
        assertEquals("未装配也可用", "ja-JP", I18nKit.localeOf("ja-JP").toLanguageTag());
        assertNull("不读写请求上下文", Locales.context());

        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "zh-CN");
        props.setProperty(I18nConfig.KEY_LOCALES, "zh-CN,en-US");
        I18nEngine.install(new I18nEngine(I18nConfig.parse(props), new ArrayList<MessageSource>()));
        assertNotNull("白名单外的语种仍可解析", I18nKit.localeOf("ja-JP"));
        assertNull("解析后不写入上下文", Locales.context());
    }

    /** localeOf 的 null 结果可直接喂取文案入口（等于未提供）。 */
    @Test
    public void localeOfNullResultFeedsMessageAsAbsent() {
        install("en", new FakeMessageSource("properties").put("en", "k", "English"));
        assertEquals("English", I18nKit.message(I18nKit.localeOf("  "), "k"));
    }

    @Test
    public void unassembledCallFails() {
        I18nEngine.clear();
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> I18nKit.message("k"));
        assertEquals("i18n 未装配或已停止，请先注册 I18nPlugin", error.getMessage());
        assertTrue(assertThrows(IllegalStateException.class, () -> I18nKit.refresh()).getMessage().contains("未装配"));
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
