/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import java.util.List;
import java.util.Locale;

/**
 * 生效 locale 四级优先级 + Accept-Language 解析的唯一定义点。
 *
 * <p>优先级：显式传参 &gt; 上下文 Locale &gt; 请求头 Accept-Language &gt; {@code i18n.defaultLocale}。
 * 取文案与格式化路径共用本类的同一实现，不得另写一套解析。请求头级由 {@code web.I18nHandler} 解析后
 * 写入 {@link LocaleContext}，故 {@link #resolve(String)} 只需处理「显式 &gt; 上下文 &gt; 默认」三级；
 * 请求头的解析落在 {@link #parseAcceptLanguage(String)}。</p>
 */
public final class LocaleResolver {

    private LocaleResolver() {
    }

    /**
     * 三级解析（格式化与取文案共用）：显式 &gt; 上下文 &gt; 默认 locale。{@code null} / 空白显式值 =
     * 未提供（逐级下探，不抛）；非空显式值走严格规范化（非法抛 IAE）；上下文值由 Web 入口写入、
     * 已规范化，直接采用；缺省落 {@code config.defaultLocale}（已规范化）。
     *
     * @param locale 显式 locale（可为 {@code null} / 空白 / 下划线写法）
     * @return 生效的规范化 locale tag
     * @throws IllegalArgumentException 非空显式 locale 非法
     */
    public static String resolve(String locale) {
        if (locale != null && !locale.trim().isEmpty()) {
            return LocaleNormalizer.normalize(locale);
        }
        String context = LocaleContext.get();
        if (context != null) {
            return context;
        }
        return I18nHolder.engine().config().defaultLocale();
    }

    /**
     * 三级解析的 {@link Locale} 入口：{@code null} / {@link Locale#ROOT} = 未提供，其余转 BCP 47 tag
     * 后与 {@link #resolve(String)} 走同一条路径（含严格规范化与非法校验）。
     *
     * @param locale 显式 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @return 生效的规范化 locale tag
     * @throws IllegalArgumentException 显式 locale 转出的 tag 非法
     */
    public static String resolve(Locale locale) {
        return resolve(tagOf(locale));
    }

    /**
     * {@link Locale} → BCP 47 tag：{@code null} / {@link Locale#ROOT} 返回 {@code null}（= 未提供）。
     *
     * @param locale 目标 locale，可 {@code null}
     * @return BCP 47 tag，或 {@code null}
     */
    public static String tagOf(Locale locale) {
        if (locale == null || Locale.ROOT.equals(locale)) {
            return null;
        }
        return locale.toLanguageTag();
    }

    /**
     * 解析 Accept-Language 原始头，返回首个受支持的规范化语种（忽略 q 权重）：逗号分段，每段取
     * {@code ;} 之前的部分；非法片段静默忽略（{@code tryNormalize}）；配置了白名单时只接受白名单内的
     * 语种；全部不可用时返回 {@code null}（由调用方落 default）。
     *
     * @param raw 原始 Accept-Language 头（可 {@code null}）
     * @return 首个受支持的规范化 locale tag；无可用片段返回 {@code null}
     */
    public static String parseAcceptLanguage(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        List<String> whitelist = I18nHolder.engine().config().locales();
        for (String segment : raw.split(",")) {
            String tag = segment.split(";")[0].trim();
            String normalized = LocaleNormalizer.tryNormalize(tag);
            if (normalized == null) {
                continue;
            }
            if (whitelist.isEmpty() || whitelist.contains(normalized)) {
                return normalized;
            }
        }
        return null;
    }
}
