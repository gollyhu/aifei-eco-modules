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

/**
 * 门面后端编排器：持有 config / sources / cache；{@code key} 非空校验与三分支返回的唯一定义点，
 * 其余规则（locale 解析 / 回退 / 缓存 / 插值 / 导出）全部转发规则类，本类不复制。
 */
public final class I18nEngine {

    private final I18nConfig config;
    private final List<MessageSource> sources;
    private final CacheLayer cache;

    /**
     * @param config  已解析配置
     * @param sources 按叠加顺序排列的来源
     */
    public I18nEngine(I18nConfig config, List<MessageSource> sources) {
        this.config = config;
        this.sources = sources;
        this.cache = new CacheLayer(config.cacheTtlMillis());
    }

    /** 配置（只读）。 */
    public I18nConfig config() {
        return config;
    }

    /** 按叠加顺序排列的来源（只读）。 */
    public List<MessageSource> sources() {
        return sources;
    }

    /**
     * 取文案：校验 {@code key} → 解析生效 locale → 回退链 → 三分支返回，
     * 分支语义见 {@link cn.hg.aifei.i18n.I18nKit#messageOrDefault(Locale, String, String, Object...)}。
     *
     * @param locale         显式 locale；{@code null} / 空白 = 未提供（走四级优先级）
     * @param key            文案 key，必填非空白；{@code |} 是普通字符、按整串查询
     * @param defaultMessage 未命中的兜底文案；{@code null} 表示无默认文案
     * @param args           插值参数，{@code null} / 空数组等价无参数
     * @return 译文 / 默认文案 / {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白（消息逐字：key 不能为空）
     */
    public String message(String locale, String key, String defaultMessage, Object... args) {
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalArgumentException("key 不能为空");
        }
        String effectiveLocale = LocaleResolver.resolve(locale);
        String hit = FallbackChain.getOrNull(key, effectiveLocale, sources, config.defaultLocale(), cache);
        if (hit != null) {
            return MessageInterpolator.format(hit, args);
        }
        if (defaultMessage != null) {
            return MessageInterpolator.format(defaultMessage, args);
        }
        return key;
    }

    /**
     * 取文案（{@link Locale} 入口，无兜底）：{@code null} / {@link Locale#ROOT} = 未提供。
     *
     * @param locale 显式 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param key    文案 key，必填非空白
     * @param args   插值参数，{@code null} / 空数组等价无参数
     * @return 译文，或未命中时的 {@code key} 原文
     */
    public String message(Locale locale, String key, Object... args) {
        return message(LocaleResolver.tagOf(locale), key, null, args);
    }

    /**
     * 取文案（{@link Locale} 入口，带兜底）：三分支语义同
     * {@link #message(String, String, String, Object...)}。
     *
     * @param locale         显式 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param key            文案 key，必填非空白
     * @param defaultMessage 未命中的兜底文案；{@code null} 表示无默认文案
     * @param args           插值参数，{@code null} / 空数组等价无参数
     * @return 译文 / 兜底文案 / {@code key} 原文
     */
    public String messageOrDefault(Locale locale, String key, String defaultMessage, Object... args) {
        return message(LocaleResolver.tagOf(locale), key, defaultMessage, args);
    }

    /**
     * 整包导出（{@link Locale} 入口，显式 locale，不受上下文影响）。
     *
     * @param locale 显式 locale；{@code null} / {@link Locale#ROOT} / 非法 → IAE
     * @return 不可变语言包
     */
    public LanguageBundle bundle(Locale locale) {
        return BundleExporter.export(LocaleResolver.tagOf(locale), sources);
    }

    /** 显式全清缓存并逐个触发来源刷新；单个来源故障 WARN 后继续其它来源；幂等。 */
    public void refresh() {
        cache.clearAll();
        for (MessageSource source : sources) {
            try {
                source.refresh();
            } catch (RuntimeException e) {
                warn(source.name(), e);
            }
        }
    }

    private static void warn(String sourceName, RuntimeException cause) {
        try {
            Log log = Log.get(I18nEngine.class);
            log.warn("i18n 来源 " + sourceName + " 刷新失败，已跳过该来源: 原因=" + cause);
        } catch (Throwable ignored) {
            // 日志通道不可用不影响刷新
        }
    }
}
