/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.defaultsource.PropertiesSource;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import cn.hg.aifei.i18n.support.RecordingLogFactory;
import java.io.IOException;
import java.io.InputStream;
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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 日志分级口径：未命中只给 DEBUG，来源故障 / 整包跳过 / 资源读取失败只给 WARN，两级不混用。
 */
public class QaLogLevelTest {

    private LogFactory original;
    private RecordingLogFactory recorder;
    private ClassLoader originalLoader;

    @Before
    public void setUp() {
        original = LogKit.get().getLogFactory();
        originalLoader = Thread.currentThread().getContextClassLoader();
        recorder = new RecordingLogFactory();
        LogKit.get().setLogFactory(recorder);
        Locales.clear();
    }

    @After
    public void tearDown() {
        LogKit.get().setLogFactory(original);
        Thread.currentThread().setContextClassLoader(originalLoader);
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

    @Test
    public void missLogsDebugOnly() {
        install(new FakeMessageSource("properties"));
        recorder.clear();
        assertEquals("no.such.key", I18nKit.message(Locale.forLanguageTag("zh-CN"), "no.such.key"));
        assertTrue("未命中应有 DEBUG 且含 key+locale，实际=" + recorder.events(),
                recorder.has("DEBUG", "no.such.key", "zh-CN"));
        assertTrue("未命中不应有任何 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("未命中不应有任何 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    @Test
    public void sourceFailureLogsWarnWithStableName() {
        install(new FakeMessageSource("db").failing(true),
                new FakeMessageSource("properties").put("zh-CN", "k", "ok"));
        recorder.clear();
        assertEquals("ok", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        assertTrue("故障应产生 WARN 且含稳定名 db，实际=" + recorder.events(), recorder.has("WARN", "db"));
        assertTrue("故障后命中不应有 DEBUG，实际=" + recorder.events(), recorder.ofLevel("DEBUG").isEmpty());
    }

    @Test
    public void allSourcesFailLogsWarnPerSource() {
        install(new FakeMessageSource("db").failing(true), new FakeMessageSource("remote").failing(true));
        recorder.clear();
        assertEquals("k", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        assertTrue("db 故障应 WARN，实际=" + recorder.events(), recorder.has("WARN", "db"));
        assertTrue("remote 故障应 WARN，实际=" + recorder.events(), recorder.has("WARN", "remote"));
        assertTrue("运行期故障不应产生 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    @Test
    public void nonListableSourceLogsWarnOnExport() {
        install(new FakeMessageSource("remote").listable(false));
        recorder.clear();
        LanguageBundle bundle = I18nKit.bundle(Locale.forLanguageTag("zh-CN"));
        assertFalse("不可列举来源的 key 不应出现在整包", bundle.messages().containsKey("only"));
        assertTrue("不可列举来源跳过应 WARN 且含稳定名 remote，实际=" + recorder.events(),
                recorder.has("WARN", "remote", "整包列举"));
    }

    @Test
    public void listFailureLogsWarnOnExport() {
        install(new FakeMessageSource("db").listFailing(true));
        recorder.clear();
        LanguageBundle bundle = I18nKit.bundle(Locale.forLanguageTag("zh-CN"));
        assertEquals("列举故障不影响导出成功", 0, bundle.messages().size());
        assertTrue("列举故障应 WARN 且含稳定名 db，实际=" + recorder.events(),
                recorder.has("WARN", "db", "整包列举失败"));
    }

    @Test
    public void refreshFailureLogsWarnAndContinuesOtherSources() {
        FakeMessageSource broken = new FakeMessageSource("db").refreshFailing(true);
        FakeMessageSource healthy = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install(broken, healthy);
        broken.resetCalls();
        healthy.resetCalls();
        recorder.clear();

        I18nKit.refresh();

        assertEquals("故障来源 refresh 应被调用一次", 1, broken.refreshCalls());
        assertEquals("健康来源 refresh 不被中断，仍应被调用一次", 1, healthy.refreshCalls());
        assertTrue("refresh 故障应 WARN 且含稳定名 db，实际=" + recorder.events(), recorder.has("WARN", "db"));
        assertTrue("refresh 故障不应产生 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    @Test
    public void propertiesReadFailureLogsWarnAndYieldsEmptySource() {
        final String resource = "qa-broken-i18n.properties";
        Thread.currentThread().setContextClassLoader(new ClassLoader(originalLoader) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if (!resource.equals(name)) {
                    return super.getResourceAsStream(name);
                }
                return new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("模拟资源读取故障");
                    }

                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        throw new IOException("模拟资源读取故障");
                    }
                };
            }
        });
        recorder.clear();

        PropertiesSource source = new PropertiesSource(resource);

        assertNull("读取失败应为空来源：get 返回 null", source.get("k", "zh-CN"));
        assertTrue("读取失败应为空来源：list 返回空", source.list("zh-CN").isEmpty());
        assertTrue("读取失败应 WARN 且含资源名，实际=" + recorder.events(),
                recorder.has("WARN", resource, "资源读取失败"));
        assertTrue("读取失败不应产生 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    @Test
    public void debugAndWarnLevelsAreDistinct() {
        install(new FakeMessageSource("properties"));
        recorder.clear();
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "miss.only");
        assertEquals("纯未命中：WARN=0", 0, recorder.ofLevel("WARN").size());
        assertTrue("纯未命中应有 DEBUG", recorder.ofLevel("DEBUG").size() >= 1);

        install(new FakeMessageSource("db").failing(true),
                new FakeMessageSource("properties").put("zh-CN", "k", "ok"));
        recorder.clear();
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        assertEquals("故障后命中：DEBUG=0", 0, recorder.ofLevel("DEBUG").size());
        assertTrue("故障后命中应有 WARN", recorder.ofLevel("WARN").size() >= 1);
    }
}
