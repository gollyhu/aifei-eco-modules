/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import java.util.Locale;

/**
 * 取文案 / 整包导出 / 当前语言 / 外部语种串解析 / 刷新的公共门面。
 *
 * <p>有状态门面：{@code final} + 私有构造、零实例字段，全部方法转发 {@link I18nEngine}
 * 与 {@link Locales}，本类零规则复制；未装配 / 已停止时取文案与导出抛
 * {@link IllegalStateException}，不静默返回 {@code null}。</p>
 *
 * <p>取文案只有两个入口：省略 locale 与显式 {@link Locale} 首参——是否指定语言由参数类型区分，
 * 不靠参数个数或 {@code null} 占位。{@code locale} 为 {@code null} 或 {@link Locale#ROOT} 均表示
 * 「未提供」，按「显式 &gt; 请求上下文 &gt; {@code i18n.defaultLocale}」解析生效语言。</p>
 */
public final class I18nKit {

    private I18nKit() {
    }

    /**
     * 取文案：不显式指定 locale。
     *
     * <p>未命中时返回 {@code key} 原文、不插值。</p>
     *
     * @param key  文案 key，非空 / 非空白
     * @param args 插值参数，{@code null} / 空数组等价无参数
     * @return 译文，或未命中时的 {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白（消息逐字：key 不能为空）
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String message(String key, Object... args) {
        return I18nEngine.current().message(null, key, args);
    }

    /**
     * 取文案：显式指定 locale。
     *
     * @param locale 目标 locale；{@code null} / {@link Locale#ROOT} = 未提供（走三级优先级）
     * @param key    文案 key，非空 / 非空白；{@code |} 是普通字符、按整串查询
     * @param args   插值参数，{@code null} / 空数组等价无参数
     * @return 译文，或未命中时的 {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String message(Locale locale, String key, Object... args) {
        return I18nEngine.current().message(locale, key, args);
    }

    /**
     * 整包导出：显式 locale、不受请求上下文影响；不可列举或故障来源跳过并记 WARN；
     * value 恒为原文（含 {@code {n}}），不补齐缺译。
     *
     * @param locale 目标 locale；导出不适用「未提供」语义，{@code null} / {@link Locale#ROOT} / 非法均 IAE
     * @return 不可变语言包
     * @throws IllegalArgumentException {@code locale} 为 {@code null} / {@link Locale#ROOT} / 非法
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static LanguageBundle bundle(Locale locale) {
        return I18nEngine.current().bundle(locale);
    }

    /**
     * 当前生效 locale：按「显式为空 &gt; 请求上下文 &gt; {@code i18n.defaultLocale}」解析。
     *
     * @return 生效的 locale，永不为 {@code null}
     * @throws IllegalStateException i18n 未装配或已停止
     */
    public static Locale locale() {
        return Locales.toLocale(I18nEngine.current().effectiveTag(null));
    }

    /**
     * 当前生效 locale 的书写方向。
     *
     * @return {@code ltr} 或 {@code rtl}
     * @throws IllegalStateException i18n 未装配或已停止
     */
    public static String dir() {
        return Locales.dir(locale());
    }

    /**
     * 外部语种串 → {@link Locale}：解析不出可用语言时返回 {@code null}。
     *
     * <p>纯静态解析：不抛异常、不看 {@code i18n.locales} 白名单、不读不写请求上下文、
     * 不依赖 {@code I18nPlugin} 装配；{@code null} / 空白 / 非法标签 / 语言部分为空（{@code und}）
     * 一律返回 {@code null}（= 未提供，可直接传给 {@link #message(Locale, String, Object...)}）。</p>
     *
     * @param languageTag 外部语种串（如 {@code zh-CN} / {@code zh_CN} / {@code zh-cn}）
     * @return 规范化后的 locale；未提供返回 {@code null}
     */
    public static Locale localeOf(String languageTag) {
        String tag = Locales.tryNormalize(languageTag);
        return tag == null ? null : Locales.toLocale(tag);
    }

    /**
     * 清模块缓存并逐个刷新来源（单个来源故障记 WARN 后继续）；幂等。
     * {@code properties} 来源改值仍须重启应用才生效。
     *
     * @throws IllegalStateException i18n 未装配或已停止
     */
    public static void refresh() {
        I18nEngine.current().refresh();
    }
}
