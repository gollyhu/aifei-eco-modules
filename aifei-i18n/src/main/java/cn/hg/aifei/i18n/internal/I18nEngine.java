/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import cn.aifei.log.Log;
import cn.hg.aifei.i18n.LanguageBundle;
import cn.hg.aifei.i18n.MessageSource;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * 运行期引擎：当前引擎的唯一持有点，也是取文案、整包导出与刷新三条流程的唯一实现。
 *
 * <p>取文案自上而下读完：{@code key} 校验 → 生效 locale → 回退链（含缓存与来源故障降级）→
 * {@code {n}} 插值；全部未命中返回 {@code key} 原文并记 DEBUG。整包导出按叠加顺序合并可列举来源，
 * 不补齐缺译。</p>
 */
public final class I18nEngine {

    /** 模块缓存存活时间（毫秒）：固定常量，不占配置键。 */
    private static final long CACHE_TTL_MILLIS = 60000L;

    private static volatile I18nEngine current;

    private final I18nConfig config;
    private final List<MessageSource> sources;
    private final MessageCache cache;

    /**
     * @param config  已解析配置
     * @param sources 按叠加顺序排列的来源
     */
    public I18nEngine(I18nConfig config, List<MessageSource> sources) {
        this.config = config;
        this.sources = sources;
        this.cache = new MessageCache(CACHE_TTL_MILLIS);
    }

    /**
     * 安装当前引擎（装配入口调用）。
     *
     * @param engine 引擎实例
     */
    public static void install(I18nEngine engine) {
        current = engine;
    }

    /**
     * @return 当前引擎
     * @throws IllegalStateException 未装配或已停止
     */
    public static I18nEngine current() {
        I18nEngine engine = current;
        if (engine == null) {
            throw new IllegalStateException("i18n 未装配或已停止，请先注册 I18nPlugin");
        }
        return engine;
    }

    /** 清除当前引擎；幂等。 */
    public static void clear() {
        current = null;
    }

    /** @return 配置（只读） */
    public I18nConfig config() {
        return config;
    }

    /** @return 按叠加顺序排列的来源（只读） */
    public List<MessageSource> sources() {
        return sources;
    }

    /**
     * 解析一次调用的生效 locale：显式 &gt; 请求上下文 &gt; 默认 locale。
     *
     * @param locale 显式 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @return 生效的规范化 locale tag
     * @throws IllegalArgumentException 非空显式 locale 非法
     */
    public String effectiveTag(Locale locale) {
        return Locales.resolve(Locales.tagOf(locale), Locales.context(), config.defaultLocale());
    }

    /**
     * 取文案：{@code key} 校验 → 生效 locale → 回退链 → 插值。
     *
     * @param locale 显式 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param key    文案 key，必填非空白；{@code |} 是普通字符、按整串查询
     * @param args   插值参数，{@code null} / 空数组等价无参数
     * @return 译文，或全部未命中时的 {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白（消息逐字：key 不能为空）
     */
    public String message(Locale locale, String key, Object... args) {
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalArgumentException("key 不能为空");
        }
        String hit = fallback(key, effectiveTag(locale));
        return hit == null ? key : interpolate(hit, args);
    }

    /**
     * 整包导出：按叠加顺序合并可列举来源，先命中先返回，key 按 {@code String} 自然序升序；
     * value 恒为原文（含 {@code {n}}），不补齐缺译。
     *
     * @param locale 显式 locale（必填）；{@code null} / {@link Locale#ROOT} / 非法均 IAE
     * @return 不可变语言包
     * @throws IllegalArgumentException {@code locale} 为 {@code null} / {@link Locale#ROOT} / 非法
     */
    public LanguageBundle bundle(Locale locale) {
        String tag = Locales.normalize(Locales.tagOf(locale));
        TreeMap<String, String> messages = new TreeMap<String, String>();
        for (MessageSource source : sources) {
            Map<String, String> listed;
            try {
                listed = source.list(tag);
            } catch (RuntimeException e) {
                warn("i18n 来源 " + source.name() + " 整包列举失败，已跳过: " + e);
                continue;
            }
            if (listed == null) {
                warn("i18n 来源 " + source.name() + " 不支持整包列举，已跳过");
                continue;
            }
            for (Map.Entry<String, String> entry : listed.entrySet()) {
                if (!messages.containsKey(entry.getKey())) {
                    messages.put(entry.getKey(), entry.getValue());
                }
            }
        }
        return LanguageBundle.of(Locales.toLocale(tag), messages);
    }

    /** 刷新：先清模块缓存，再逐个刷新来源；单个来源故障记 WARN 后继续其它来源。 */
    public void refresh() {
        cache.clear();
        for (MessageSource source : sources) {
            try {
                source.refresh();
            } catch (RuntimeException e) {
                warnSource(source.name(), e);
            }
        }
    }

    /** 回退链：生效 locale 逐来源 → 默认 locale 逐来源 → 未命中（记 DEBUG）。 */
    private String fallback(String key, String locale) {
        String hit = lookup(key, locale);
        if (hit != null) {
            return hit;
        }
        String defaultLocale = config.defaultLocale();
        if (!locale.equals(defaultLocale)) {
            hit = lookup(key, defaultLocale);
            if (hit != null) {
                return hit;
            }
        }
        debugMiss(key, locale);
        return null;
    }

    /** 单轮逐来源取值（整轮结果整体进缓存）：先命中先返回，来源故障 WARN 后继续下一个来源。 */
    private String lookup(final String key, final String locale) {
        return cache.get(locale, key, new Supplier<String>() {
            @Override
            public String get() {
                for (MessageSource source : sources) {
                    try {
                        String value = source.get(key, locale);
                        if (value != null) {
                            return value;
                        }
                    } catch (RuntimeException e) {
                        warnSource(source.name(), e);
                    }
                }
                return null;
            }
        });
    }

    /**
     * 纯 {@code {n}} 位置插值：只替换严格 {@code {十进制数字}}（无前导零，或恰为 {@code 0}），
     * 单趟扫描、不识别嵌套 / 格式类型 / 单引号转义；缺参与非严格形态一律原样保留、绝不抛。
     */
    private static String interpolate(String pattern, Object[] args) {
        if (pattern == null || args == null || args.length == 0) {
            return pattern;
        }
        StringBuilder out = new StringBuilder(pattern.length() + 16);
        int index = 0;
        while (index < pattern.length()) {
            char current = pattern.charAt(index);
            int end = current == '{' ? pattern.indexOf('}', index + 1) : -1;
            int argumentIndex = end < 0 ? -1 : strictIndex(pattern, index + 1, end);
            if (argumentIndex >= 0 && argumentIndex < args.length) {
                out.append(String.valueOf(args[argumentIndex]));
                index = end + 1;
            } else {
                out.append(current);
                index++;
            }
        }
        return out.toString();
    }

    /**
     * 判定 {@code [from, to)} 是否为严格序号形态：非空、全为十进制数字、无前导零（单个 {@code 0} 合法）；
     * 非严格形态返回 -1，序号超出 {@code int} 范围返回 {@link Integer#MAX_VALUE}（按缺参处理）。
     */
    private static int strictIndex(String pattern, int from, int to) {
        int digits = to - from;
        if (digits <= 0) {
            return -1;
        }
        for (int cursor = from; cursor < to; cursor++) {
            char current = pattern.charAt(cursor);
            if (current < '0' || current > '9') {
                return -1;
            }
        }
        if (digits > 1 && pattern.charAt(from) == '0') {
            return -1;
        }
        if (digits > 9) {
            return Integer.MAX_VALUE;
        }
        int number = 0;
        for (int cursor = from; cursor < to; cursor++) {
            number = number * 10 + (pattern.charAt(cursor) - '0');
        }
        return number;
    }

    /** 未命中 DEBUG：含 key 与生效 locale，日志通道不可用不影响取文案。 */
    private static void debugMiss(String key, String locale) {
        try {
            Log.get(I18nEngine.class).debug("i18n 文案未命中，返回 key 原文: key=" + key + ", locale=" + locale);
        } catch (Throwable ignored) {
            // 日志通道不可用不影响取文案
        }
    }

    /** 来源运行期故障（取文案 / 刷新共用同一措辞）：含稳定名，后续来源不被中断。 */
    private static void warnSource(String sourceName, RuntimeException cause) {
        warn("i18n 来源 " + sourceName + " 故障，已跳过该来源: 原因=" + cause);
    }

    /** WARN 输出：日志通道不可用不影响业务。 */
    private static void warn(String message) {
        try {
            Log.get(I18nEngine.class).warn(message);
        } catch (Throwable ignored) {
            // 日志通道不可用不影响回退与导出
        }
    }
}
