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
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * key 内联默认文本（{@code 真key|默认文本}）的语义单测。
 *
 * <pre>
 * 切分          无分隔符 / realKey|你好 {0} / realKey|A|B（只切第一个 |）/ realKey|（空默认文本）/ |你好（真空 key）
 * 命中 / 未命中  命中忽略默认文本并按 args 插值；未命中默认文本占位符清空（含 {0,number} 兜底）
 * 缓存 / 日志    同一真 key 两种默认文本只产生一个缓存条目；未命中 DEBUG 只含真 key + locale
 * </pre>
 */
public class InlineDefaultTextTest {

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

    private static Localizer zh() {
        return I18nKit.local("zh-CN");
    }

    /** 无分隔符：未命中返回 key 原文（有参 / 无参一致），与改动前逐字一致。 */
    @Test
    public void noSeparatorKeepsExistingBehavior() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("no.such.key", zh().message("no.such.key"));
        assertEquals("no.such.key", zh().message("no.such.key", "aifei"));
        assertEquals("no.such.key", I18nKit.message("no.such.key"));
    }

    /** 命中译文时完全忽略内联默认文本，按译文 + args 用 MessageFormat 插值。 */
    @Test
    public void hitIgnoresInlineDefaultText() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "greet", "你好，{0}"));
        assertEquals("你好，aifei", zh().message("greet|默认文本 {0}", "aifei"));
        assertEquals("默认文本与实际译文无关", "你好，aifei", zh().message("greet|完全不同的默认文本", "aifei"));
    }

    /** 只按第一个 {@code |} 切分：真 key 截到首个分隔符，其余整段（含后续 |）都是默认文本。 */
    @Test
    public void multiSeparatorSplitsOnFirstOnly() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "realKey", "命中值"));
        assertEquals("真 key 应为 realKey", "命中值", zh().message("realKey|A|B"));
        assertEquals("默认文本应为 A|B", "A|B", zh().message("missingKey|A|B"));
    }

    /** {@code realKey|} → 默认文本为空串，未命中返回空串。 */
    @Test
    public void emptyDefaultTextReturnsEmptyString() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("", zh().message("missing|"));
        assertEquals("空默认文本不受 args 影响", "", zh().message("missing|", "aifei"));
    }

    /** 未命中且带默认文本：占位符替换为空串（不是用 args 填充），尾随空格逐字保留。 */
    @Test
    public void missClearsPlaceholdersInDefaultText() {
        install(60000, new FakeMessageSource("properties"));
        String actual = zh().message("missing|你好 {0}", "aifei");
        assertEquals("占位符应清空为空串并保留尾随空格", "你好 ", actual);
        assertEquals("尾随空格必须逐字保留", 3, actual.length());
        assertEquals("无参时同样清空占位符", "你好 ", zh().message("missing|你好 {0}"));
        assertEquals("多占位符一并清空", "共  条（> ）", zh().message("missing|共 {0} 条（> {1}）"));
    }

    /** 空串无法填充的格式类型（{@code {0,number}}）也要清空且绝不抛。 */
    @Test
    public void missClearsFormattedPlaceholdersWithoutThrow() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("共  条", zh().message("missing|共 {0,number} 条"));
        assertEquals("日期类型同样清空", "于  发布", zh().message("missing|于 {0,date,short} 发布"));
        assertEquals("无占位符原样返回", "原文", MessageInterpolator.formatEmpty("原文"));
    }

    /** 默认文本的单引号转义口径与命中插值一致（委派 MessageFormat）。 */
    @Test
    public void missKeepsQuoteEscapingConsistent() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("it's ", zh().message("missing|it''s {0}"));
    }

    /** 真 key 为空 / 空白（含 {@code |你好}）→ IAE，消息沿用既有逐字文案。 */
    @Test
    public void blankRealKeyThrows() {
        install(60000, new FakeMessageSource("properties"));
        assertKeyEmptyIae("|你好");
        assertKeyEmptyIae("   |你好");
        assertKeyEmptyIae("  ");
        assertKeyEmptyIae(null);
    }

    /** 命中译文 + args 的插值回归：缺参占位符原样保留。 */
    @Test
    public void hitInterpolationRegression() {
        install(60000, new FakeMessageSource("properties").put("en", "hello", "hello {0}"));
        assertEquals("hello Bob", I18nKit.message("hello", "Bob"));
        assertEquals("缺参原样保留", "hello {0}", I18nKit.message("hello"));
        assertEquals("hello {0}", I18nKit.local("en").message("hello", new Object[0]));
    }

    /** 同一真 key 两种默认文本只产生一个缓存条目（缓存键只用真 key）。 */
    @Test
    public void sameRealKeySharesOneCacheEntry() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install(60000, source);
        assertEquals("v", zh().message("k|默认A"));
        assertEquals("v", zh().message("k|默认B"));
        assertEquals("缓存键只用真 key：两次调用只回源一次", 1, source.getCalls());
    }

    /** 未命中哨兵同样按真 key 缓存：不同默认文本不重复回源。 */
    @Test
    public void missSentinelSharedPerRealKey() {
        FakeMessageSource source = new FakeMessageSource("properties");
        install(60000, source);
        assertEquals("默认A", zh().message("k|默认A"));
        assertEquals("默认B", zh().message("k|默认B"));
        // 生效 locale zh-CN 与默认 locale en 各回源一次，之后命中未命中哨兵
        assertEquals("未命中哨兵按真 key 缓存", 2, source.getCalls());
    }

    /** 未命中 DEBUG 只含真 key + locale，不含默认文本；无 WARN / ERROR。 */
    @Test
    public void debugLogOnlyRealKeyAndLocale() {
        install(60000, new FakeMessageSource("properties"));
        recorder.clear();
        assertEquals("默认文本", zh().message("miss.key|默认文本"));
        assertTrue("未命中应 DEBUG 且含真 key + locale，实际=" + recorder.events(),
                recorder.has("DEBUG", "miss.key", "zh-CN"));
        assertFalse("DEBUG 不得包含默认文本，实际=" + recorder.events(),
                recorder.has("DEBUG", "默认文本"));
        assertTrue("未命中不应有 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("未命中不应有 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    private static void assertKeyEmptyIae(String key) {
        try {
            I18nKit.local("zh-CN").message(key);
            fail("期望 IllegalArgumentException，key=" + key);
        } catch (IllegalArgumentException e) {
            assertEquals("key 不能为空", e.getMessage());
        }
    }
}
