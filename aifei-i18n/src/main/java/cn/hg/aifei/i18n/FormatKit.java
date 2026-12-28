/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.format.FormatStyle;
import java.util.Currency;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Locale 贯通的格式化薄门面：数值、百分比、货币、日期、日期时间五项。
 *
 * <p>全部方法 {@code locale} 首参，可 {@code null} / {@link Locale#ROOT}（= 未提供，按
 * 「显式 &gt; 请求上下文 &gt; {@code i18n.defaultLocale}」解析）。维度正交：币种、时区是独立参数，
 * 不从 locale 反推；日期类档位取 JDK {@link FormatStyle}，{@code null} 按 {@link FormatStyle#MEDIUM}。
 * 格式化规则全部由 JDK 的 {@link NumberFormat} / {@link DateFormat} / {@link Currency} 提供，本类零自建。</p>
 */
public final class FormatKit {

    /** 默认档位：硬编码契约，不占配置键。 */
    private static final FormatStyle DEFAULT_STYLE = FormatStyle.MEDIUM;

    private FormatKit() {
    }

    /**
     * 数值格式化，分隔符随 locale。
     *
     * @param locale 目标 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param value  待格式化的数值（{@code BigDecimal} 等子类型不丢精度）；{@code null} → IAE
     * @return 本地化字符串
     * @throws IllegalArgumentException {@code value} 为 {@code null}（消息逐字：值不能为 null）
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String formatNumber(Locale locale, Number value) {
        if (value == null) {
            throw new IllegalArgumentException("值不能为 null");
        }
        return NumberFormat.getNumberInstance(effective(locale)).format(value);
    }

    /**
     * 百分比格式化（{@code 0.85} → {@code 85%}），写法随 locale。
     *
     * @param locale 目标 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param ratio  比例值；{@code null} → IAE
     * @return 本地化字符串
     * @throws IllegalArgumentException {@code ratio} 为 {@code null}
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String formatPercent(Locale locale, Number ratio) {
        if (ratio == null) {
            throw new IllegalArgumentException("值不能为 null");
        }
        return NumberFormat.getPercentInstance(effective(locale)).format(ratio);
    }

    /**
     * 货币格式化：符号与位置随 locale，小数位由币种决定。
     *
     * @param locale       目标 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param amount       金额；{@code null} → IAE
     * @param currencyCode 币种代码（如 {@code USD}），独立参数；{@code null} → IAE，非法由 JDK 透传 IAE
     * @return 本地化字符串
     * @throws IllegalArgumentException {@code amount} / {@code currencyCode} 为 {@code null}，或币种代码非法
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String formatCurrency(Locale locale, Number amount, String currencyCode) {
        if (amount == null) {
            throw new IllegalArgumentException("值不能为 null");
        }
        if (currencyCode == null) {
            throw new IllegalArgumentException("币种代码不能为 null");
        }
        Currency currency = Currency.getInstance(currencyCode.trim());
        NumberFormat format = NumberFormat.getCurrencyInstance(effective(locale));
        format.setCurrency(currency);
        int fractionDigits = currency.getDefaultFractionDigits();
        if (fractionDigits >= 0) {
            format.setMinimumFractionDigits(fractionDigits);
            format.setMaximumFractionDigits(fractionDigits);
        }
        return format.format(amount);
    }

    /**
     * 日期格式化，显式档位。
     *
     * @param locale 目标 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param value  时间点；{@code null} → IAE
     * @param style  风格档位；{@code null} → {@link FormatStyle#MEDIUM}
     * @return 本地化字符串
     * @throws IllegalArgumentException {@code value} 为 {@code null}
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String formatDate(Locale locale, Date value, FormatStyle style) {
        if (value == null) {
            throw new IllegalArgumentException("值不能为 null");
        }
        return DateFormat.getDateInstance(toJdkStyle(style), effective(locale)).format(value);
    }

    /**
     * 日期时间格式化，时区是独立参数，与 locale 正交。
     *
     * @param locale 目标 locale；{@code null} / {@link Locale#ROOT} = 未提供
     * @param value  时间点；{@code null} → IAE
     * @param zone   时区，独立参数；{@code null} / 非法 → IAE
     * @param style  风格档位；{@code null} → {@link FormatStyle#MEDIUM}
     * @return 本地化字符串
     * @throws IllegalArgumentException {@code value} / {@code zone} 为 {@code null}，或时区 id 非法
     * @throws IllegalStateException    i18n 未装配或已停止
     */
    public static String formatDateTime(Locale locale, Date value, TimeZone zone, FormatStyle style) {
        if (value == null) {
            throw new IllegalArgumentException("值不能为 null");
        }
        if (zone == null) {
            throw new IllegalArgumentException("时区不能为 null");
        }
        String zoneId = zone.getID();
        try {
            ZoneId.of(zoneId);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("时区非法: " + zoneId, e);
        }
        int jdkStyle = toJdkStyle(style);
        DateFormat format = DateFormat.getDateTimeInstance(jdkStyle, jdkStyle, effective(locale));
        format.setTimeZone(zone);
        return format.format(value);
    }

    /** 生效 locale：未提供（{@code null} / {@link Locale#ROOT}）按三级优先级解析。 */
    private static Locale effective(Locale locale) {
        return Locales.toLocale(I18nEngine.current().effectiveTag(locale));
    }

    /** 档位归一：{@code null} → {@link FormatStyle#MEDIUM}，返回永不为 {@code null}。 */
    private static FormatStyle styleOrDefault(FormatStyle style) {
        return style == null ? DEFAULT_STYLE : style;
    }

    /** 档位 → JDK {@link DateFormat} 常量（唯一映射定义点）；{@code null} 档位按默认档位处理。 */
    private static int toJdkStyle(FormatStyle style) {
        switch (styleOrDefault(style)) {
            case SHORT:
                return DateFormat.SHORT;
            case LONG:
                return DateFormat.LONG;
            case FULL:
                return DateFormat.FULL;
            default:
                return DateFormat.MEDIUM;
        }
    }
}
