/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import java.util.Locale;

/**
 * 取文案 / 整包导出 / 刷新的公共静态门面。
 *
 * <p>有状态门面：{@code final} + 私有构造、零实例字段；全部方法经 {@link I18nHolder} 取当前引擎，
 * 未装配 / 已停止 → {@link I18nException}，不静默返回 {@code null}。</p>
 *
 * <p>取文案四个入口由两个维度正交组合：<b>是否显式 locale</b>（首参 {@link Locale} / 省略）
 * × <b>是否带兜底文案</b>（{@code message} / {@code messageOrDefault}）。两个维度分别由参数类型
 * 与方法名区分，不依赖参数个数或 {@code null} 占位。{@code key} 校验、locale 解析、回退链、
 * 插值规则全在唯一定义点 {@link I18nEngine}，本类零复制。</p>
 *
 * <p>{@code locale} 为 {@code null} 或 {@link Locale#ROOT} 均表示「未提供」，走四级优先级：
 * 显式 &gt; 上下文 &gt; Accept-Language &gt; {@code i18n.defaultLocale}。</p>
 */
public final class I18nKit {

    private I18nKit() {
    }

    /**
     * 取文案：不显式指定 locale、不带兜底文案。
     *
     * <p>locale 走四级优先级；未命中返回 {@code key} 原文、不插值。</p>
     *
     * @param key  文案 key，非空 / 非空白
     * @param args 插值参数，{@code null} / 空数组等价无参数
     * @return 译文，或未命中时的 {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白（逐字：key 不能为空）
     */
    public static String message(String key, Object... args) {
        return I18nHolder.engine().message((Locale) null, key, args);
    }

    /**
     * 取文案：显式指定 locale、不带兜底文案。
     *
     * <p>未命中返回 {@code key} 原文、不插值。</p>
     *
     * @param locale 目标 locale；{@code null} / {@link Locale#ROOT} = 未提供（走四级优先级）
     * @param key    文案 key，非空 / 非空白；{@code |} 是普通字符、按整串查询
     * @param args   插值参数，{@code null} / 空数组等价无参数
     * @return 译文，或未命中时的 {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白
     */
    public static String message(Locale locale, String key, Object... args) {
        return I18nHolder.engine().message(locale, key, args);
    }

    /**
     * 取文案：不显式指定 locale、带兜底文案。
     *
     * <p>命中 → 译文 + {@code args} 插值（忽略 {@code defaultMessage}）；未命中且
     * {@code defaultMessage} 非 {@code null} → 兜底文案 + 插值；未命中且 {@code defaultMessage}
     * 为 {@code null} → 等价 {@link #message(String, Object...)}。</p>
     *
     * @param key            文案 key，非空 / 非空白
     * @param defaultMessage 兜底文案；{@code null} = 无兜底，空串是合法兜底文案
     * @param args           插值参数，{@code null} / 空数组等价无参数
     * @return 译文 / 兜底文案 / {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白
     */
    public static String messageOrDefault(String key, String defaultMessage, Object... args) {
        return I18nHolder.engine().messageOrDefault((Locale) null, key, defaultMessage, args);
    }

    /**
     * 取文案：显式指定 locale、带兜底文案。
     *
     * <p>三分支同 {@link #messageOrDefault(String, String, Object...)}。</p>
     *
     * @param locale         目标 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param key            文案 key，非空 / 非空白
     * @param defaultMessage 兜底文案；{@code null} = 无兜底
     * @param args           插值参数，{@code null} / 空数组等价无参数
     * @return 译文 / 兜底文案 / {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白
     */
    public static String messageOrDefault(Locale locale, String key, String defaultMessage, Object... args) {
        return I18nHolder.engine().messageOrDefault(locale, key, defaultMessage, args);
    }

    /**
     * 整包导出：显式 locale、不受上下文影响；不可列举来源跳过 + WARN；{@code dir} 不可用时降级
     * {@code ltr} + WARN；value 为原文（含 {@code {n}}），不补齐缺译。
     *
     * @param locale BCP 47 locale；导出不适用「未提供」语义，{@code null} / {@link Locale#ROOT} / 非法均 IAE
     * @return 不可变语言包
     * @throws IllegalArgumentException {@code locale} 为 {@code null} / {@link Locale#ROOT} / 非法
     */
    public static LanguageBundle bundle(Locale locale) {
        return I18nHolder.engine().bundle(locale);
    }

    /**
     * 显式全清所有来源的本地缓存（db/kv 懒缓存与缓存层），{@code properties} 资源仍须重启才变；幂等。
     */
    public static void refresh() {
        I18nHolder.engine().refresh();
    }
}
