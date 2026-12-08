/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import java.util.Locale;
import cn.aifei.util.Prop;
import cn.hg.aifei.i18n.aifei.I18nPlugin;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 装配级（端到端）验证：{@code i18n.defaultLocale} 配置经 {@code SourceRegistry} 落到
 * {@code PropertiesSource} 的默认语言，进而由 {@code i18n.properties} 承载默认语言文案。
 *
 * <p>{@link PropertiesSourceTest} 只验证来源自身语义；本类验证「配置 → 装配 → 门面取文案」这一层，
 * 覆盖验收点：基文件映射默认语言、语种文件按规范化 locale 命中、语种整包不补齐默认语言。</p>
 */
public class PropertiesWiringTest {

    @After
    public void tearDown() {
        LocaleContext.clear();
        I18nHolder.clear();
    }

    private static Prop prop(String... keyValues) {
        Prop prop = new Prop();
        java.util.Properties properties = prop.getProperties();
        for (int i = 0; i < keyValues.length; i += 2) {
            properties.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return prop;
    }

    /** 装配仅 properties 来源的插件，默认语言固定 zh-CN。 */
    private static I18nPlugin startPlugin(String defaultLocale) {
        I18nPlugin plugin = new I18nPlugin(prop(
                "i18n.defaultLocale", defaultLocale,
                "i18n.sources", "properties"));
        plugin.start();
        return plugin;
    }

    /** 默认语言：{@code i18n.properties} 承载；同名 key 由 {@code i18n_<defaultLocale>.properties} 覆盖（此处无该文件，取基文件值）。 */
    @Test
    public void defaultLocaleReadsBaseFile() {
        startPlugin("zh-CN");
        assertEquals("基文件-默认语言", I18nKit.message(Locale.forLanguageTag("zh-CN"), "wiring.base"));
        assertTrue("默认语言整包应含基文件 key",
                I18nKit.bundle(Locale.forLanguageTag("zh-CN")).messages().containsKey("wiring.base"));
    }

    /** 语种文件按规范化 locale 命中：{@code en_us} → {@code en-US} → {@code i18n_en_US.properties}。 */
    @Test
    public void localeFileHitAfterNormalization() {
        startPlugin("zh-CN");
        assertEquals("EN-only", I18nKit.message(Locale.forLanguageTag("en-us"), "wiring.en"));
        assertEquals("同名 key 以语种文件为准", "EN-覆盖值", I18nKit.message(Locale.forLanguageTag("en-US"), "wiring.shared"));
        assertEquals("默认语言同名 key 取基文件值", "基文件-共享值", I18nKit.message(Locale.forLanguageTag("zh-CN"), "wiring.shared"));
    }

    /** 语种整包只含该语种文件内容，不补齐默认语言缺译。 */
    @Test
    public void localeBundleDoesNotFillDefaultLocale() {
        startPlugin("zh-CN");
        LanguageBundle en = I18nKit.bundle(Locale.forLanguageTag("en-US"));
        assertEquals(Locale.forLanguageTag("en-US"), en.locale());
        assertEquals("EN-only", en.messages().get("wiring.en"));
        assertFalse("语种整包不得混入仅默认语言才有的 key", en.messages().containsKey("wiring.base"));
        assertEquals("语种文件同名 key 覆盖基文件值", "EN-覆盖值", en.messages().get("wiring.shared"));
        assertEquals("语种整包 key 数应等于语种文件条目数", 2, en.messages().size());
    }

    /** 缺失语种文件：不启动失败、单点回退默认语言、不抛异常。 */
    @Test
    public void missingLocaleFileFallsBackWithoutFailure() {
        startPlugin("zh-CN");
        assertEquals("缺失语种文件时回退默认语言", "基文件-默认语言", I18nKit.message(Locale.forLanguageTag("fr-FR"), "wiring.base"));
        assertTrue("缺失语种文件时整包为空", I18nKit.bundle(Locale.forLanguageTag("fr-FR")).messages().isEmpty());
    }
}
