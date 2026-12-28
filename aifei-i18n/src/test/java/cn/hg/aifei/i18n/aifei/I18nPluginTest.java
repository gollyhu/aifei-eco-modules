/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.aifei;

import cn.aifei.util.Prop;
import cn.hg.aifei.i18n.I18nKit;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 装配插件单测：配置键口径、幂等、来源解析、失败回滚与未装配调用。
 */
public class I18nPluginTest {

    @After
    public void tearDown() {
        Locales.clear();
        I18nEngine.clear();
    }

    /** 构造配置源，参数为 key/value 交替。 */
    private static Prop prop(String... keyValues) {
        Prop prop = new Prop();
        Properties properties = prop.getProperties();
        for (int i = 0; i < keyValues.length; i += 2) {
            properties.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return prop;
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullPropThrows() {
        new I18nPlugin(null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullSourceThrows() {
        new I18nPlugin(prop("i18n.defaultLocale", "en")).addSource(null);
    }

    @Test
    public void startInstallsEngineAndIsIdempotent() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "zh_CN", "i18n.sources", "properties"));
        plugin.start();
        plugin.start();
        assertEquals("默认 locale 规范化后入配置", "zh-CN", I18nEngine.current().config().defaultLocale());
        assertTrue("未配置 locales 时不设白名单", I18nEngine.current().config().locales().isEmpty());
        plugin.stop();
        plugin.stop();
    }

    @Test
    public void defaultSourceIsProperties() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en"));
        plugin.start();
        assertEquals(1, I18nEngine.current().sources().size());
        assertEquals("properties", I18nEngine.current().sources().get(0).name());
    }

    @Test
    public void customSourceRegisteredInOrder() {
        FakeMessageSource custom = new FakeMessageSource("remote").put("zh-CN", "k", "remote-value");
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en", "i18n.sources", "remote"))
                .addSource(custom);
        plugin.start();
        assertEquals("remote-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void duplicateStableNameFailsStartup() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en"))
                .addSource(new FakeMessageSource("properties"));
        IllegalStateException error = assertThrows(IllegalStateException.class, plugin::start);
        assertEquals("来源稳定名重复: properties", error.getMessage());
        assertThrows("启动失败后不得留半装配", IllegalStateException.class,
                () -> I18nKit.message(Locale.forLanguageTag("en"), "k"));
    }

    @Test
    public void unregisteredSourceFailsStartup() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en", "i18n.sources", "foo"));
        assertEquals("来源未注册: foo", assertThrows(IllegalStateException.class, plugin::start).getMessage());
    }

    @Test
    public void missingDefaultLocaleFailsStartup() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.sources", "properties"));
        assertEquals("缺少必填配置项 i18n.defaultLocale",
                assertThrows(IllegalStateException.class, plugin::start).getMessage());
    }

    @Test
    public void illegalDefaultLocaleFailsStartup() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "zh_CN_"));
        assertEquals("配置项 i18n.defaultLocale 非法: zh_CN_（不是合法 BCP 47）",
                assertThrows(IllegalStateException.class, plugin::start).getMessage());
    }

    @Test
    public void illegalLocalesFailsStartup() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en", "i18n.locales", "zh-CN,garbage!!"));
        assertEquals("配置项 i18n.locales 非法: zh-CN,garbage!!（含非法 BCP 47 片段）",
                assertThrows(IllegalStateException.class, plugin::start).getMessage());
    }

    @Test
    public void addSourceAfterStartFails() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en"));
        plugin.start();
        assertEquals("i18n 已启动，不能再注册来源",
                assertThrows(IllegalStateException.class, () -> plugin.addSource(new FakeMessageSource("late")))
                        .getMessage());
    }

    @Test
    public void undeclaredSourceNotInstantiated() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en", "i18n.sources", "properties"));
        plugin.start();
        assertEquals("未声明的来源不实例化", 1, I18nEngine.current().sources().size());
        assertEquals("properties", I18nEngine.current().sources().get(0).name());
    }

    @Test
    public void stopClearsEngineAndUnassembledCallFails() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en"));
        plugin.start();
        plugin.stop();
        assertEquals("i18n 未装配或已停止，请先注册 I18nPlugin",
                assertThrows(IllegalStateException.class,
                        () -> I18nKit.message(Locale.forLanguageTag("en"), "k")).getMessage());
    }

    @Test
    public void onlyThreeConfigKeysRecognized() {
        List<String> keys = Arrays.asList(I18nConfig.KEY_DEFAULT_LOCALE,
                I18nConfig.KEY_LOCALES, I18nConfig.KEY_SOURCES);
        assertEquals("配置键恰为 3 个", 3, keys.size());
        assertTrue(keys.contains("i18n.defaultLocale"));
        assertTrue(keys.contains("i18n.locales"));
        assertTrue(keys.contains("i18n.sources"));
    }

    /** 已删配置键（i18n.cache.ttlMillis）按迁移容忍处理：启动与取文案照常。 */
    @Test
    public void removedCacheKeyConfigIsTolerated() {
        I18nPlugin plugin = new I18nPlugin(prop("i18n.defaultLocale", "en-US", "i18n.cache.ttlMillis", "60000"));
        plugin.start();
        assertEquals("已删配置键不阻断启动，也不影响取文案", "Sign in", I18nKit.message("login.title"));
    }
}
