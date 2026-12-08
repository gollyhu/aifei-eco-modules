/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.defaultSource.PropertiesSource;
import cn.hg.aifei.i18n.support.RecordingLogFactory;
import java.util.HashMap;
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
 * properties 来源·多文件规范（JDK 风格）。
 *
 * <p>基资源 {@code i18n-test.properties} 承载默认语言；{@code i18n-test_zh_CN.properties} /
 * {@code i18n-test_ja_JP.properties} 为语种资源（文件名 {@code -} 换 {@code _}）。
 * 断言：默认语言命中基资源、同名 key 被语种文件覆盖、按需加载 + 缓存、缺失 locale 空结果、
 * 整包导出不补齐默认语言缺译、{@code |} 为普通字符、UTF-8 中文正确、资源缺失不 WARN 不失败。</p>
 */
public class PropertiesSourceTest {

    private static final String RESOURCE = "i18n-test.properties";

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

    private PropertiesSource source() {
        return new PropertiesSource(RESOURCE, "zh-CN");
    }

    /** 默认语言读基资源（含 UTF-8 中文与占位符原样）。 */
    @Test
    public void defaultLocaleReadsBaseResource() {
        PropertiesSource source = source();
        assertEquals("仅默认", source.get("only.default", "zh-CN"));
        assertEquals("你好", source.get("utf8.hello", "zh-CN"));
        assertEquals("占位符原样下发", "你好，{0}", source.get("placeholder", "zh-CN"));
        assertTrue("资源缺失亦不应 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
    }

    /** 默认语言存在语种文件时，同名 key 覆盖基资源。 */
    @Test
    public void defaultLocaleFileOverridesBaseKey() {
        PropertiesSource source = source();
        assertEquals("登录-中文", source.get("login.title", "zh-CN"));
        assertEquals("仅中文", source.get("only.zh", "zh-CN"));
    }

    /** 非默认语言按规范化 locale 精确命中 {@code i18n-test_ja_JP.properties}，不叠加基资源。 */
    @Test
    public void nonDefaultLocaleReadsOwnFileOnly() {
        PropertiesSource source = source();
        assertEquals("ログイン", source.get("login.title", "ja-JP"));
        assertEquals("こんにちは {0}", source.get("hello", "ja-JP"));
        assertNull("语种文件缺译不补齐默认语言", source.get("only.default", "ja-JP"));
    }

    /** 缺失 locale：整包为空、单点 null，且不 WARN。 */
    @Test
    public void missingLocaleYieldsEmptyResult() {
        PropertiesSource source = source();
        recorder.clear();
        Map<String, String> messages = source.list("fr-FR");
        assertNotNull(messages);
        assertTrue("缺失 locale 应为空映射", messages.isEmpty());
        assertNull("缺失 locale 单点应为 null", source.get("login.title", "fr-FR"));
        assertTrue("资源缺失不应 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("资源缺失不应 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    /** 整包导出不补齐默认语言缺译（保持既有契约）。 */
    @Test
    public void listDoesNotFillDefaultLocaleMessages() {
        PropertiesSource source = source();
        Map<String, String> ja = source.list("ja-JP");
        assertEquals("仅含 ja-JP 文件自身 key", 2, ja.size());
        assertEquals("ログイン", ja.get("login.title"));
        assertTrue("不得混入默认语言 key", !ja.containsKey("only.default"));
        assertTrue("不得混入默认语言 key", !ja.containsKey("utf8.hello"));
    }

    /** {@code |} 是普通字符，不再是 locale/key 分隔符。 */
    @Test
    public void pipeIsOrdinaryCharacter() {
        PropertiesSource source = source();
        assertEquals("竖线是普通字符", source.get("a|b", "zh-CN"));
        assertTrue("含竖线的 key 出现在整包中", source.list("zh-CN").containsKey("a|b"));
    }

    /** 资源缺失：不 WARN、不失败，按空来源处理。 */
    @Test
    public void missingResourceIsSilentEmptySource() {
        PropertiesSource source = new PropertiesSource("no-such-i18n.properties", "zh-CN");
        recorder.clear();
        assertNull(source.get("any.key", "zh-CN"));
        assertTrue("资源不存在应为空映射", source.list("zh-CN").isEmpty());
        assertEquals("properties", source.name());
        assertTrue("资源不存在不应 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("资源不存在不应 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    /** 已加载 locale 结果被缓存：同一实例重复列举返回同一不可变映射，不再回源。 */
    @Test
    public void loadedLocaleIsCached() {
        PropertiesSource source = source();
        assertSame("同一 locale 的整包映射应走缓存", source.list("ja-JP"), source.list("ja-JP"));
        assertSame("默认语言同样缓存", source.list("zh-CN"), source.list("zh-CN"));
    }

    /** 单文件模式（重载构造器，defaultLocale 缺省）：所有 locale 读同一资源。 */
    @Test
    public void singleFileModeIgnoresLocale() {
        PropertiesSource source = new PropertiesSource(RESOURCE);
        assertEquals("登录-默认", source.get("login.title", "zh-CN"));
        assertEquals("单文件模式所有 locale 共用基资源", "登录-默认", source.get("login.title", "ja-JP"));
    }

    /** 内存快照构造器（测试替身）：深拷贝且不可变。 */
    @Test
    public void mapConstructorDeepCopies() {
        Map<String, String> inner = new HashMap<String, String>();
        inner.put("k", "v");
        Map<String, Map<String, String>> data = new HashMap<String, Map<String, String>>();
        data.put("zh-CN", inner);

        PropertiesSource source = new PropertiesSource(data);
        inner.put("k", "changed");
        data.clear();

        assertEquals("构造后外部修改不影响快照", "v", source.get("k", "zh-CN"));
        assertTrue("未知 locale 为空映射", source.list("en-US").isEmpty());
        assertNull("null locale 不命中", source.get("k", null));
    }

    /** refresh 为无操作：快照语义不变。 */
    @Test
    public void refreshKeepsSnapshot() {
        PropertiesSource source = source();
        assertEquals("登录-中文", source.get("login.title", "zh-CN"));
        source.refresh();
        assertEquals("refresh 后快照不变", "登录-中文", source.get("login.title", "zh-CN"));
    }
}
