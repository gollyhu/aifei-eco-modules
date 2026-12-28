/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import cn.hg.aifei.i18n.defaultsource.PropertiesSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * i18n 配置域：{@code i18n.*} 三个键的键名、默认值、解析与校验的唯一定义点。
 *
 * <p>其余类不得手写键名字面量，一律引用本类常量；无启用开关、无第四键。</p>
 */
public final class I18nConfig {

    /** 回退链终点 locale，必填。 */
    public static final String KEY_DEFAULT_LOCALE = "i18n.defaultLocale";
    /** 受支持语种白名单（仅用于请求过滤）；空列表 = 不设白名单。 */
    public static final String KEY_LOCALES = "i18n.locales";
    /** 来源稳定名有序清单，顺序即叠加与回退顺序。 */
    public static final String KEY_SOURCES = "i18n.sources";
    /** 未配置来源时的默认来源（零第三方、开箱可用）。 */
    public static final String DEFAULT_SOURCE = PropertiesSource.NAME;

    private final String defaultLocale;
    private final List<String> locales;
    private final List<String> sources;

    private I18nConfig(String defaultLocale, List<String> locales, List<String> sources) {
        this.defaultLocale = defaultLocale;
        this.locales = locales;
        this.sources = sources;
    }

    /**
     * 解析并校验配置；任一键非法即失败，不产出半成品。
     *
     * @param properties 配置源，可为 {@code null}（等价全默认，但默认 locale 仍必填 → 失败）
     * @return 配置值对象
     * @throws IllegalStateException 默认 locale 缺失 / 任一配置非法（消息含键名与原值）
     */
    public static I18nConfig parse(Properties properties) {
        Properties source = properties == null ? new Properties() : properties;

        String rawDefault = source.getProperty(KEY_DEFAULT_LOCALE);
        if (rawDefault == null || rawDefault.trim().isEmpty()) {
            throw new IllegalStateException("缺少必填配置项 " + KEY_DEFAULT_LOCALE);
        }
        String defaultLocale;
        try {
            defaultLocale = Locales.normalize(rawDefault);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "配置项 " + KEY_DEFAULT_LOCALE + " 非法: " + rawDefault + "（不是合法 BCP 47）", e);
        }
        return new I18nConfig(defaultLocale,
                parseLocales(source.getProperty(KEY_LOCALES)),
                parseSources(source.getProperty(KEY_SOURCES)));
    }

    /** @return 回退链终点 locale（已规范化），必非 {@code null} */
    public String defaultLocale() {
        return defaultLocale;
    }

    /** @return 受支持语种白名单（已规范化）；空列表 = 不设白名单 */
    public List<String> locales() {
        return locales;
    }

    /** @return 来源稳定名有序清单，至少含一个 */
    public List<String> sources() {
        return sources;
    }

    /** 解析语种白名单：逗号分隔，任一片段非法即启动失败。 */
    private static List<String> parseLocales(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<String>();
        for (String part : raw.split(",")) {
            String tag = part.trim();
            if (tag.isEmpty()) {
                continue;
            }
            String normalized = Locales.tryNormalize(tag);
            if (normalized == null) {
                throw new IllegalStateException("配置项 " + KEY_LOCALES + " 非法: " + raw + "（含非法 BCP 47 片段）");
            }
            result.add(normalized);
        }
        return Collections.unmodifiableList(result);
    }

    /** 解析来源稳定名清单：逗号分隔，未配置时默认仅 {@code properties}。 */
    private static List<String> parseSources(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.singletonList(DEFAULT_SOURCE);
        }
        List<String> result = new ArrayList<String>();
        for (String part : raw.split(",")) {
            String name = part.trim();
            if (name.isEmpty()) {
                continue;
            }
            result.add(name);
        }
        if (result.isEmpty()) {
            return Collections.singletonList(DEFAULT_SOURCE);
        }
        return Collections.unmodifiableList(result);
    }
}
