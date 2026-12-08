/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;

/**
 * 取文案 / 整包导出 / 刷新的公共静态门面。
 *
 * <p>有状态门面：{@code final} + 私有构造、零实例字段；全部方法经 {@link I18nHolder} 取当前引擎，
 * 未装配 / 已停止 → {@link I18nException}，不静默返回 {@code null}。</p>
 *
 * <p>取文案只有两种入口：单参便捷 {@link #message(String)} 与全量定式
 * {@link #message(String, String, String, Object...)}；门面纯转发，
 * {@code key} 校验、locale 解析、回退链、插值规则全在唯一定义点 {@link I18nEngine}，本类零复制。</p>
 */
public final class I18nKit {

    private I18nKit() {
    }

    /**
     * 便捷形态取文案，严格等价 {@code message(null, key, null)}。
     *
     * <p>无显式 locale（走四级优先级）、无默认文案、无插值参数；需要参数或默认文案必须走全量定式。</p>
     *
     * @param key 文案 key，非空 / 非空白
     * @return 译文，或未命中时的 {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白（逐字：key 不能为空）
     */
    public static String message(String key) {
        return message(null, key, null);
    }

    /**
     * 全量定式取文案。
     *
     * <p>三分支：命中译文 → 译文 + {@code args} 插值（忽略 {@code defaultMessage}）；未命中且
     * {@code defaultMessage} 非 {@code null} → 默认文案 + {@code args} 插值；未命中且
     * {@code defaultMessage} 为 {@code null} → {@code key} 原文、不插值。</p>
     *
     * @param locale         BCP 47 locale；{@code null} / 空白 = 未提供（走四级优先级），非空非法 → IAE
     * @param key            文案 key，必填非空白；{@code |} 是普通字符、按整串查询
     * @param defaultMessage 未命中的兜底文案；{@code null} 表示无默认文案，空串是合法默认文案
     * @param args           插值参数，{@code null} / 空数组等价无参数
     * @return 译文 / 默认文案 / {@code key} 原文
     * @throws IllegalArgumentException {@code key} 为 {@code null} / 空白，或 {@code locale} 非空非法
     */
    public static String message(String locale, String key, String defaultMessage, Object... args) {
        return I18nHolder.engine().message(locale, key, defaultMessage, args);
    }

    /**
     * 整包导出：显式 locale、不受上下文影响；不可列举来源跳过 + WARN；{@code dir} 不可用时降级 {@code ltr} + WARN。
     *
     * @param locale BCP 47 locale；导出不适用「未提供」语义，{@code null} / 空白 / 非法均 IAE
     * @return 不可变语言包
     * @throws IllegalArgumentException {@code locale} 为 {@code null} / 空白 / 非法
     */
    public static LanguageBundle bundle(String locale) {
        return I18nHolder.engine().bundle(locale);
    }

    /**
     * 显式全清所有来源的本地缓存（db/kv 懒缓存与缓存层）；{@code properties} 资源仍须重启才变。
     * 幂等，空来源刷新无副作用。
     */
    public static void refresh() {
        I18nHolder.engine().refresh();
    }
}
