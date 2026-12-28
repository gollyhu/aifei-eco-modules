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
import java.util.Map;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 单点取文案与整包导出的取值一致性边界。
 *
 * <p>覆盖「缓存已存在时」与「refresh() 后」两条路径，并验证仅存于不可列举来源的 key
 * 是整包不含的合法例外。</p>
 */
public class QaConsistencyTest {

    @Before
    public void setUp() {
        Locales.clear();
    }

    @After
    public void tearDown() {
        Locales.clear();
        I18nEngine.clear();
    }

    /** 安装内存引擎：默认 locale 固定 en，来源按传入顺序叠加。 */
    private static void install(FakeMessageSource... sources) {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "en");
        List<MessageSource> list = new ArrayList<MessageSource>(Arrays.asList(sources));
        I18nEngine.install(new I18nEngine(I18nConfig.parse(props), list));
    }

    /** 逐 key 比对整包与单点取文案的取值。 */
    private static void assertBundleMatchesSingleEntry(LanguageBundle bundle, String locale) {
        int compared = 0;
        for (Map.Entry<String, String> entry : bundle.messages().entrySet()) {
            assertEquals("缓存/刷新后单点与整包对 key=" + entry.getKey() + " 应一致",
                    entry.getValue(), I18nKit.message(Locale.forLanguageTag(locale), entry.getKey()));
            compared++;
        }
        assertTrue("至少比对一个 key", compared > 0);
    }

    @Test
    public void consistentWhenCachePopulated() {
        install(new FakeMessageSource("properties").put("zh-CN", "k1", "v1").put("zh-CN", "k2", "v2"));
        assertEquals("v1", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k1"));
        assertEquals("v2", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k2"));
        assertBundleMatchesSingleEntry(I18nKit.bundle(Locale.forLanguageTag("zh-CN")), "zh-CN");
    }

    @Test
    public void consistentAfterRefresh() {
        install(new FakeMessageSource("properties").put("zh-CN", "k1", "v1").put("zh-CN", "k2", "v2"));
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k1");
        I18nKit.refresh();
        assertBundleMatchesSingleEntry(I18nKit.bundle(Locale.forLanguageTag("zh-CN")), "zh-CN");
    }

    @Test
    public void nonListableOnlyKeyIsLegitimateException() {
        FakeMessageSource listable = new FakeMessageSource("properties").put("zh-CN", "shared", "S");
        FakeMessageSource nonListable = new FakeMessageSource("remote").listable(false)
                .put("zh-CN", "shared", "R").put("zh-CN", "remote.only", "RO");
        install(listable, nonListable);

        LanguageBundle bundle = I18nKit.bundle(Locale.forLanguageTag("zh-CN"));
        assertEquals("S", bundle.messages().get("shared"));
        assertEquals("S", I18nKit.message(Locale.forLanguageTag("zh-CN"), "shared"));
        assertEquals("RO", I18nKit.message(Locale.forLanguageTag("zh-CN"), "remote.only"));
        assertTrue("仅不可列举来源的 key 不应出现在整包", !bundle.messages().containsKey("remote.only"));
    }
}
