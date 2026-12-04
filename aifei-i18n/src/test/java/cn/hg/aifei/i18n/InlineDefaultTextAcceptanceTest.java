/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.aifei.log.LogFactory;
import cn.aifei.log.LogKit;
import cn.hg.aifei.i18n.internal.DefaultTextResolver;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * key 内联默认文本（{@code 真key|默认文本}）验收级独立用例：预期值直接取自锁定需求，不看实现取反。
 *
 * <pre>
 * 切分        无分隔符 / 单分隔符 / 多分隔符只看第一个 / 尾分隔符 / 首分隔符 / 空白 key / null / 空串
 * 校验        真 key 空或空白（含首分隔符写法）→ IAE，文案逐字「key 不能为空」
 * 未命中清空   {0} / {0} {1} / {0,number} / {0,date,short} / 引号 '{0}' / don''t / 无占位符 / 空默认文本
 * 命中       忽略默认文本、译文==真 key、译文为空串（空串是命中）、命中与未命中同 args 结果不同
 * 缓存       同一真 key 三种默认文本：命中态只回源 1 次、未命中态只回源 2 次（locale + default）
 * 日志       DEBUG 只含真 key + locale；命中不产未命中 DEBUG；来源故障 WARN 只含真 key
 * 回归       无 | 的未命中仍返回 key 原文、命中插值口径不变、null args 不炸
 * </pre>
 */
public class InlineDefaultTextAcceptanceTest {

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

    private static void assertSplit(String input, String expectedKey, String expectedDefaultText) {
        DefaultTextResolver.Split split = DefaultTextResolver.split(input);
        assertEquals("真 key 不符，入参=" + input, expectedKey, split.key());
        assertEquals("默认文本不符，入参=" + input, expectedDefaultText, split.defaultText());
    }

    private static void assertKeyEmptyIae(String key) {
        try {
            zh().message(key);
            fail("期望 IllegalArgumentException，key=" + key);
        } catch (IllegalArgumentException e) {
            assertEquals("异常文案必须逐字一致", "key 不能为空", e.getMessage());
        }
    }

    // ─────────── 切分 ───────────

    /** 无分隔符：真 key 原文，默认文本为 null。 */
    @Test
    public void splitNoSeparatorKeepsKeyAndNullDefaultText() {
        assertSplit("greet", "greet", null);
        assertSplit("a.b.c", "a.b.c", null);
        assertSplit("", "", null);
    }

    /** 单分隔符：分隔符前后各归一段。 */
    @Test
    public void splitSingleSeparator() {
        assertSplit("realKey|你好", "realKey", "你好");
        assertSplit("realKey| ", "realKey", " ");
    }

    /** 多分隔符：只按第一个切，其余 | 全部保留在默认文本内。 */
    @Test
    public void splitOnlyAtFirstSeparator() {
        assertSplit("realKey|A|B", "realKey", "A|B");
        assertSplit("a|b|c|d", "a", "b|c|d");
        assertSplit("|", "", "");
    }

    /** 尾分隔符：默认文本为空串（不是 null）。 */
    @Test
    public void splitTrailingSeparatorGivesEmptyDefaultText() {
        assertSplit("realKey|", "realKey", "");
    }

    /** 首分隔符：真 key 为空串 / 空白串，默认文本正常切出（校验交给 engine）。 */
    @Test
    public void splitLeadingSeparatorGivesBlankRealKey() {
        assertSplit("|你好", "", "你好");
        assertSplit("   |你好", "   ", "你好");
        assertSplit("\t|你好", "\t", "你好");
    }

    /** null 入参：两段都为 null，不抛。 */
    @Test
    public void splitNullReturnsNullBoth() {
        DefaultTextResolver.Split split = DefaultTextResolver.split(null);
        assertNull(split.key());
        assertNull(split.defaultText());
    }

    // ─────────── 真 key 校验 ───────────

    /** 真 key 空 / 空白（含首分隔符写法）→ IAE，文案逐字。 */
    @Test
    public void blankRealKeyRejectedWithExactMessage() {
        install(60000, new FakeMessageSource("properties"));
        assertKeyEmptyIae("|你好");
        assertKeyEmptyIae("   |你好");
        assertKeyEmptyIae("\t|你好");
        assertKeyEmptyIae("|");
        assertKeyEmptyIae("");
        assertKeyEmptyIae("   ");
        assertKeyEmptyIae(null);
    }

    // ─────────── 未命中：默认文本占位符清空 ───────────

    /** 单占位符清空为空串，尾随空格逐字保留；args 不参与填充。 */
    @Test
    public void missClearsSinglePlaceholderKeepingTrailingSpace() {
        install(60000, new FakeMessageSource("properties"));
        String actual = zh().message("miss.key|你好 {0}", "aifei");
        assertEquals("你好 ", actual);
        assertEquals("尾随空格必须逐字保留", 3, actual.length());
        assertEquals("无参时同样清空", "你好 ", zh().message("miss.key|你好 {0}"));
        assertEquals("null args 时同样清空", "你好 ",
                zh().message("miss.key|你好 {0}", (Object[]) null));
    }

    /** 多占位符与带格式类型的占位符全部清空，且绝不抛。 */
    @Test
    public void missClearsMultipleAndTypedPlaceholders() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals(" ", zh().message("miss.key|{0} {1}"));
        assertEquals("共  条（> ）", zh().message("miss.key|共 {0} 条（> {1}）"));
        assertEquals("共  条", zh().message("miss.key|共 {0,number} 条"));
        assertEquals("于  发布", zh().message("miss.key|于 {0,date,short} 发布"));
    }

    /** 引号区内的 {0} 是字面量而非占位符；无占位符的默认文本原样返回（含 don''t）。 */
    @Test
    public void missKeepsQuotedLiteralAndPlainText() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("引号内是字面量", "{0}", zh().message("miss.key|'{0}'"));
        assertEquals("无占位符原样返回", "纯文本", zh().message("miss.key|纯文本"));
        assertEquals("无占位符不做单引号折叠", "don''t", zh().message("miss.key|don''t"));
        assertEquals("有占位符时单引号口径与命中插值一致", "it's ", zh().message("miss.key|it''s {0}"));
    }

    /** 空默认文本：未命中返回空串，args 不影响。 */
    @Test
    public void missWithEmptyDefaultTextReturnsEmptyString() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("", zh().message("miss.key|"));
        assertEquals("", zh().message("miss.key|", "aifei"));
    }

    /** 未命中且多分隔符：默认文本为第一分隔符之后的整段（含后续 |）。 */
    @Test
    public void missWithMultiSeparatorKeepsWholeTail() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("A|B", zh().message("miss.key|A|B"));
        assertEquals("你好 |尾巴", zh().message("miss.key|你好 {0}|尾巴"));
    }

    // ─────────── 命中分支 ───────────

    /** 命中译文时完全忽略默认文本，按译文 + args 插值。 */
    @Test
    public void hitIgnoresDefaultTextAndInterpolatesTranslation() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "greet", "你好，{0}"));
        assertEquals("你好，aifei", zh().message("greet|你好 {0}", "aifei"));
        assertEquals("默认文本与译文无关", "你好，aifei", zh().message("greet|完全不同的默认文本", "aifei"));
        assertEquals("无 args 时缺参占位符原样保留", "你好，{0}", zh().message("greet|你好 {0}"));
    }

    /** 译文恰好等于真 key 也算命中，不得被当成未命中而返回默认文本。 */
    @Test
    public void hitWhenTranslationEqualsRealKey() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "greet", "greet"));
        assertEquals("greet", zh().message("greet|这行默认文本不应出现"));
        assertEquals("greet", zh().message("greet|默认文本 {0}"));
    }

    /** 译文为空串也是命中，返回空串而不是默认文本。 */
    @Test
    public void hitWhenTranslationIsEmptyString() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "empty", ""));
        assertEquals("", zh().message("empty|默认文本"));
        assertEquals("", zh().message("empty|默认文本 {0}", "aifei"));
    }

    /** 命中 + 空默认文本：返回译文而不是空串（空默认文本不能压过命中）。 */
    @Test
    public void hitWithEmptyDefaultTextReturnsTranslation() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "greet", "你好"));
        assertEquals("你好", zh().message("greet|"));
    }

    /** 命中判定跨回退链：生效 locale 未命中、默认 locale 命中，也算命中并忽略默认文本。 */
    @Test
    public void hitAcrossFallbackChainIgnoresDefaultText() {
        install(60000, new FakeMessageSource("properties").put("en", "greet", "Hello, {0}"));
        assertEquals("Hello, aifei", zh().message("greet|你好 {0}", "aifei"));
    }

    /** 同一 args：命中用译文插值，未命中把占位符清空。 */
    @Test
    public void hitAndMissDifferOnSameArgs() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "greet", "你好，{0}"));
        assertEquals("命中：用译文插值", "你好，aifei", zh().message("greet|你好 {0}", "aifei"));
        assertEquals("未命中：占位符清空", "你好 ", zh().message("miss.key|你好 {0}", "aifei"));
    }

    // ─────────── 缓存 ───────────

    /** 同一真 key 三种默认文本：命中态只回源一次（缓存键只用真 key）。 */
    @Test
    public void cacheSingleEntryPerRealKeyOnHit() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install(60000, source);
        assertEquals("v", zh().message("k|默认A"));
        assertEquals("v", zh().message("k|默认B"));
        assertEquals("v", zh().message("k|默认C {0}"));
        assertEquals("同一真 key 只回源一次，实际=" + source.getCalls(), 1, source.getCalls());
    }

    /** 未命中哨兵同样只按真 key 缓存：三种默认文本只回源 2 次（zh-CN 一轮 + 默认 locale 一轮）。 */
    @Test
    public void cacheSingleEntryPerRealKeyOnMiss() {
        FakeMessageSource source = new FakeMessageSource("properties");
        install(60000, source);
        assertEquals("默认A", zh().message("k|默认A"));
        assertEquals("默认B", zh().message("k|默认B"));
        assertEquals("默认C", zh().message("k|默认C"));
        assertEquals("未命中哨兵按真 key 缓存，实际=" + source.getCalls(), 2, source.getCalls());
    }

    /** refresh() 清掉未命中哨兵后，来源补上译文即按命中返回，默认文本不再出现。 */
    @Test
    public void refreshClearsMissSentinelForInlineDefaultText() {
        FakeMessageSource source = new FakeMessageSource("properties");
        install(60000, source);
        assertEquals("默认A", zh().message("k|默认A"));
        source.put("zh-CN", "k", "v");
        assertEquals("缓存未清前仍返回默认文本", "默认B", zh().message("k|默认B"));
        I18nKit.refresh();
        assertEquals("v", zh().message("k|默认C"));
    }

    // ─────────── 日志 ───────────

    /** 未命中 DEBUG 只含真 key + locale，绝不含默认文本；无 WARN / ERROR。 */
    @Test
    public void debugLogOnlyRealKeyAndLocaleOnMiss() {
        install(60000, new FakeMessageSource("properties"));
        recorder.clear();
        assertEquals("默认文本 ", zh().message("miss.key|默认文本 {0}"));
        assertTrue("未命中应 DEBUG 且含真 key + locale，实际=" + recorder.events(),
                recorder.has("DEBUG", "miss.key", "zh-CN"));
        assertTrue("DEBUG 不得含默认文本，实际=" + recorder.events(),
                !containsAny(recorder.ofLevel("DEBUG"), "默认文本"));
        assertTrue("未命中不应有 WARN，实际=" + recorder.events(), recorder.ofLevel("WARN").isEmpty());
        assertTrue("未命中不应有 ERROR，实际=" + recorder.events(), recorder.ofLevel("ERROR").isEmpty());
    }

    /** 命中不产生未命中 DEBUG。 */
    @Test
    public void hitLogsNoMissDebug() {
        install(60000, new FakeMessageSource("properties").put("zh-CN", "k", "v"));
        recorder.clear();
        assertEquals("v", zh().message("k|默认文本"));
        assertTrue("命中不应有未命中 DEBUG，实际=" + recorder.events(), recorder.ofLevel("DEBUG").isEmpty());
    }

    /** 来源故障 WARN 口径不变：只含真 key，不含默认文本；仍按未命中返回默认文本。 */
    @Test
    public void sourceFailureWarnCarriesOnlyRealKey() {
        install(60000, new FakeMessageSource("properties").failing(true));
        recorder.clear();
        assertEquals("默认文本", zh().message("k|默认文本"));
        assertTrue("应 WARN 且含真 key，实际=" + recorder.events(), recorder.has("WARN", "key=k"));
        assertTrue("WARN 不得含默认文本，实际=" + recorder.events(),
                !containsAny(recorder.ofLevel("WARN"), "默认文本"));
        assertTrue("应 DEBUG 未命中，实际=" + recorder.events(), recorder.has("DEBUG", "key=k"));
    }

    // ─────────── 回归（无 | 的既有语义） ───────────

    /** 无 | 未命中：返回 key 原文，有参无参一致，门面同样。 */
    @Test
    public void regressionNoSeparatorMissReturnsKeyVerbatim() {
        install(60000, new FakeMessageSource("properties"));
        assertEquals("no.such.key", zh().message("no.such.key"));
        assertEquals("no.such.key", zh().message("no.such.key", "aifei"));
        assertEquals("no.such.key", I18nKit.message("no.such.key"));
        assertEquals("no.such.key", I18nKit.message("no.such.key", "aifei"));
    }

    /** 无 | 命中：插值口径与改动前一致（缺参原样保留、空数组等价无参）。 */
    @Test
    public void regressionHitInterpolationUnchanged() {
        install(60000, new FakeMessageSource("properties").put("en", "hello", "hello {0}"));
        assertEquals("hello Bob", I18nKit.message("hello", "Bob"));
        assertEquals("hello {0}", I18nKit.message("hello"));
        assertEquals("hello {0}", I18nKit.message("hello", new Object[0]));
        assertEquals("hello {0}", zh().message("hello", new Object[0]));
    }

    private static boolean containsAny(List<RecordingLogFactory.Event> events, String fragment) {
        for (RecordingLogFactory.Event event : events) {
            if (event.message.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
