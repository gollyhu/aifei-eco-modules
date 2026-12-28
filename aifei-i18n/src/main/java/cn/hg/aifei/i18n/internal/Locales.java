/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import cn.aifei.log.Log;
import java.awt.ComponentOrientation;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;

/**
 * locale 规则全集：规范化与严格校验、外部语种串容错解析、生效 locale 三级解析、
 * 语种声明解析、请求上下文与书写方向判定，全模块只在本类实现。
 *
 * <p>规范化只走 Java 8 {@code Locale.Builder#setLanguageTag}（严格）：{@code _} 归一为 {@code -}，
 * 语言码小写、地区码大写、脚本码首字母大写由 JDK 完成。严格与宽松两条路径共用同一条规则，
 * 差别仅在报错方式——非法时前者抛 {@link IllegalArgumentException}，后者返回 {@code null}。</p>
 */
public final class Locales {

    private static final ThreadLocal<String> CONTEXT = new ThreadLocal<String>();

    private Locales() {
    }

    /**
     * 严格规范化语种串（显式入参路径）。
     *
     * @param locale 原始语种串，可 {@code null}
     * @return 规范化后的 BCP 47 tag（如 {@code zh_CN → zh-CN}、{@code zh-hant-tw → zh-Hant-TW}）
     * @throws IllegalArgumentException {@code locale} 为 {@code null} / 空白 / 非法 BCP 47
     */
    public static String normalize(String locale) {
        String normalized = tryNormalize(locale);
        if (normalized == null) {
            throw new IllegalArgumentException("locale 非法: " + locale + "（不是合法 BCP 47）");
        }
        return normalized;
    }

    /**
     * 容错规范化语种串：与 {@link #normalize(String)} 同一条规则，但不抛异常。
     *
     * @param languageTag 原始语种串，可 {@code null}
     * @return 规范化后的 BCP 47 tag；{@code null} / 空白 / 语法非法 / 语言部分为空（{@code und}）返回 {@code null}
     */
    public static String tryNormalize(String languageTag) {
        if (languageTag == null || languageTag.trim().isEmpty()) {
            return null;
        }
        String dashed = languageTag.trim().replace('_', '-');
        Locale parsed;
        try {
            parsed = new Locale.Builder().setLanguageTag(dashed).build();
        } catch (IllformedLocaleException e) {
            return null;
        }
        if (parsed.getLanguage().isEmpty()) {
            return null;
        }
        return parsed.toLanguageTag();
    }

    /**
     * {@link Locale} → BCP 47 tag：{@code null} 与 {@link Locale#ROOT} 表示「未提供」。
     *
     * @param locale 目标 locale，可 {@code null}
     * @return BCP 47 tag，或 {@code null}（未提供）
     */
    public static String tagOf(Locale locale) {
        if (locale == null || Locale.ROOT.equals(locale)) {
            return null;
        }
        return locale.toLanguageTag();
    }

    /**
     * 语种串 → {@link Locale}：解析不出可用语言时返回 {@link Locale#ROOT}。
     *
     * @param languageTag 语种串，可 {@code null}
     * @return 规范化 tag 对应的 {@link Locale}，或 {@link Locale#ROOT}
     */
    public static Locale toLocale(String languageTag) {
        String tag = tryNormalize(languageTag);
        if (tag == null) {
            return Locale.ROOT;
        }
        return new Locale.Builder().setLanguageTag(tag).build();
    }

    /**
     * 生效 locale 三级解析：显式 &gt; 请求上下文 &gt; 默认 locale。空白显式值视为未提供，逐级下探不抛。
     *
     * @param explicit      显式 locale 的 tag，可 {@code null}
     * @param context       请求上下文绑定的 locale，可 {@code null}
     * @param defaultLocale 默认 locale（必非 {@code null}）
     * @return 生效的规范化 locale tag
     * @throws IllegalArgumentException 非空显式 locale 非法
     */
    public static String resolve(String explicit, String context, String defaultLocale) {
        if (explicit != null && !explicit.trim().isEmpty()) {
            return normalize(explicit);
        }
        if (context != null) {
            return context;
        }
        return defaultLocale;
    }

    /**
     * 绑定当前线程的请求语言（已规范化）；{@code null} 等价于移除绑定。
     *
     * @param locale 请求语言 tag，可 {@code null}
     */
    public static void bind(String locale) {
        if (locale == null) {
            CONTEXT.remove();
        } else {
            CONTEXT.set(locale);
        }
    }

    /** @return 当前线程绑定的请求语言；未绑定返回 {@code null} */
    public static String context() {
        return CONTEXT.get();
    }

    /** 清理当前线程的请求语言绑定，防线程复用串语言；对未绑定线程幂等。 */
    public static void clear() {
        CONTEXT.remove();
    }

    /**
     * 解析语种声明（可为逗号分隔的声明列表，如 {@code zh-CN,en;q=0.8}）：返回首个合法且被白名单接受的语种。
     *
     * @param raw       原始语种声明，可 {@code null}
     * @param whitelist 受支持语种白名单；{@code null} / 空 = 不设白名单
     * @return 首个可接受的规范化 locale tag；无可用片段返回 {@code null}
     */
    public static String parseAcceptLanguage(String raw, List<String> whitelist) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        for (String segment : raw.split(",")) {
            String candidate = segment.split(";")[0].trim();
            String normalized = tryNormalize(candidate);
            if (normalized == null) {
                continue;
            }
            if (whitelist == null || whitelist.isEmpty() || whitelist.contains(normalized)) {
                return normalized;
            }
        }
        return null;
    }

    /**
     * 书写方向：只走 JDK {@link ComponentOrientation}；判定能力不可用时降级 {@code ltr} 并记 WARN。
     *
     * @param locale 目标 locale
     * @return {@code ltr} 或 {@code rtl}
     */
    public static String dir(Locale locale) {
        try {
            return ComponentOrientation.getOrientation(locale).isLeftToRight() ? "ltr" : "rtl";
        } catch (LinkageError | RuntimeException e) {
            warnDir(locale, e);
            return "ltr";
        }
    }

    /** 书写方向判定能力不可用的降级告警：含 locale，日志通道不可用不影响降级。 */
    private static void warnDir(Locale locale, Throwable cause) {
        try {
            Log log = Log.get(Locales.class);
            log.warn("i18n dir 判定能力不可用，已降级为 ltr: locale=" + locale + ", 原因=" + cause);
        } catch (Throwable ignored) {
            // 日志通道不可用不影响降级
        }
    }
}
