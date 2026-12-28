/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.Locales;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 语言包的不可变值对象：一次整包导出的「语言名 + 书写方向 + 全部文案」。
 *
 * <p>{@code locale} 由调用方自己持有（写整包 JSON 时用 {@link Locale#toLanguageTag()} 取规范化 tag），
 * 模块只给语言名、方向与有序文案三项；模块自身不序列化 JSON。</p>
 */
public final class LanguageBundle {

    private final String localeName;
    private final String dir;
    private final Map<String, String> messages;

    private LanguageBundle(String localeName, String dir, Map<String, String> messages) {
        this.localeName = localeName;
        this.dir = dir;
        this.messages = messages;
    }

    /**
     * 唯一构造入口：语言名与书写方向由 JDK 派生，文案深拷贝为按 {@code String} 自然序排列的不可变映射。
     *
     * @param locale   目标 locale（语言名与方向据此派生）
     * @param messages key 到原文（含 {@code {n}} 占位符）的映射
     * @return 不可变语言包
     * @throws IllegalArgumentException {@code locale} 或 {@code messages} 为 {@code null}
     */
    public static LanguageBundle of(Locale locale, Map<String, String> messages) {
        if (locale == null) {
            throw new IllegalArgumentException("locale 不能为 null");
        }
        if (messages == null) {
            throw new IllegalArgumentException("messages 不能为 null");
        }
        Map<String, String> ordered = new TreeMap<String, String>(messages);
        return new LanguageBundle(locale.getDisplayName(locale), Locales.dir(locale),
                Collections.unmodifiableMap(ordered));
    }

    /** @return 该语言在该语言中的名称（JDK 内置能力，非译名表） */
    public String localeName() {
        return localeName;
    }

    /** @return {@code ltr} 或 {@code rtl} */
    public String dir() {
        return dir;
    }

    /** @return 不可变有序映射（{@code String} 自然序）、value 恒为原文字符串 */
    public Map<String, String> messages() {
        return messages;
    }
}
