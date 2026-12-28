/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.defaultsource.PropertiesSource;
import cn.hg.aifei.i18n.support.RecordingLogFactory;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * properties 来源单测：多文件命名规范、同名 key 覆盖、按需加载与缓存、资源缺失降级。
 *
 * <p>基资源 {@code i18n.properties} 承载默认语言；{@code i18n_zh_CN.properties} 形式的语种资源
 * 由规范化 tag 把 {@code -} 换成 {@code _} 得到，本类用 {@code i18n_en_US.properties}（默认语言）
 * 与 {@code i18n_ja_JP.properties}（非默认语言）覆盖这两条路径。</p>
 */
public class PropertiesSourceTest {

    private static final String RESOURCE = "i18n.properties";
    private static final String DEFAULT_LOCALE = "en-US";

    private LogFactory original;
    private RecordingLogFactory recorder;

    @Before
    public void setUp() {
        original = LogKit.get().getLogFactory();
        recorder = new RecordingLogFactory();
        LogKit.get().setLogFactory(recorder);
    }

    @After
    public void tearDown() {
        LogKit.get().setLogFactory(original);
    }

    /** 多文件模式：默认语言读基资源并叠加语种资源。 */
    private PropertiesSource source() {
        return new PropertiesSource(RESOURCE, DEFAULT_LOCALE);
    }

    @Test
    public void nameIsReservedStableName() {
        assertEquals("properties", source().name());
    }

    /** 默认语言读基资源，UTF-8 与占位符原样；语种资源同名 key 覆盖基资源。 */
    @Test
    public void defaultLocaleMergesBaseAndLocaleFile() {
        PropertiesSource source = source();
        assertEquals("语种资源覆盖同名 key", "Sign in", source.get("login.title", DEFAULT_LOCALE));
        assertEquals("基资源 key 仍在", "default-only", source.get("only.default", DEFAULT_LOCALE));
        assertEquals("语种资源自有 key", "only-en", source.get("only.en", DEFAULT_LOCALE));
        assertEquals("占位符原样下发", "Hello, {0}", source.get("say.hello", DEFAULT_LOCALE));
        assertTrue("正常读取不应有 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
    }

    /** 非默认语言只读自己的语种资源，不叠加基资源。 */
    @Test
    public void nonDefaultLocaleReadsOwnFileOnly() {
        PropertiesSource source = source();
        assertEquals("ログイン", source.get("login.title", "ja-JP"));
        assertEquals("こんにちは {0}", source.get("say.hello", "ja-JP"));
        assertNull("语种资源缺译不补齐默认语言", source.get("only.default", "ja-JP"));
    }

    /** 缺失 locale：整包为空映射、单点为 null，且不 WARN。 */
    @Test
    public void missingLocaleYieldsEmptyResult() {
        PropertiesSource source = source();
        recorder.clear();
        Map<String, String> messages = source.list("fr-FR");
        assertNotNull(messages);
        assertTrue("缺失 locale 应为空映射", messages.isEmpty());
        assertNull("缺失 locale 单点应为 null", source.get("login.title", "fr-FR"));
        assertTrue("资源缺失不应 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
    }

    /** 整包导出不补齐默认语言缺译。 */
    @Test
    public void listDoesNotFillDefaultLocaleMessages() {
        Map<String, String> ja = source().list("ja-JP");
        assertEquals("仅含 ja-JP 文件自身 key", 2, ja.size());
        assertEquals("ログイン", ja.get("login.title"));
        assertTrue("不得混入默认语言 key", !ja.containsKey("only.default"));
    }

    /** {@code |} 是普通字符。 */
    @Test
    public void pipeIsOrdinaryCharacter() {
        PropertiesSource source = source();
        assertEquals("pipe-is-plain", source.get("a|b", DEFAULT_LOCALE));
        assertTrue("含竖线的 key 出现在整包中", source.list(DEFAULT_LOCALE).containsKey("a|b"));
    }

    @Test
    public void missingResourceIsSilentEmptySource() {
        PropertiesSource source = new PropertiesSource("no-such-i18n.properties", DEFAULT_LOCALE);
        recorder.clear();
        assertNull(source.get("any.key", DEFAULT_LOCALE));
        assertTrue("资源不存在应为空映射", source.list(DEFAULT_LOCALE).isEmpty());
        assertTrue("资源不存在不应 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
    }

    @Test
    public void loadedLocaleIsCached() {
        PropertiesSource source = source();
        assertSame("同一 locale 的整包映射应走缓存", source.list("ja-JP"), source.list("ja-JP"));
        assertSame("默认语言同样缓存", source.list(DEFAULT_LOCALE), source.list(DEFAULT_LOCALE));
    }

    @Test
    public void singleFileModeIgnoresLocale() {
        PropertiesSource source = new PropertiesSource(RESOURCE);
        assertEquals("Login", source.get("login.title", DEFAULT_LOCALE));
        assertEquals("单文件模式所有 locale 共用基资源", "Login", source.get("login.title", "ja-JP"));
    }

    @Test
    public void nullLocaleMisses() {
        PropertiesSource source = source();
        assertTrue("null locale 列举为空映射", source.list(null).isEmpty());
        assertNull("null locale 不命中", source.get("login.title", null));
    }

    @Test
    public void refreshKeepsSnapshot() {
        PropertiesSource source = source();
        assertEquals("Sign in", source.get("login.title", DEFAULT_LOCALE));
        source.refresh();
        assertEquals("refresh 后快照不变（改值须重启）", "Sign in", source.get("login.title", DEFAULT_LOCALE));
    }
}
