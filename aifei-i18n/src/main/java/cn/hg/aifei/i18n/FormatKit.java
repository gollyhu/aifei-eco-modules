/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.LocaleResolver;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Currency;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Locale 贯通的格式化薄门面：数值（含百分比）/ 货币 / 日期 / 日期时间四项。
 *
 * <p>全部方法 {@code locale} 首参，可 {@code null} / {@link Locale#ROOT}（= 未提供，经
 * {@link LocaleResolver#resolve(Locale)} 走四级优先级，最终回退运行期默认 locale），
 * 显式非法 tag 抛 {@link IllegalArgumentException}。维度正交：币种、时区是独立参数（不从 locale 反推），档位仅日期类有
 * （{@code null} 或省略 → {@link DateStyle#MEDIUM}）。规则数据全部由 JDK 提供，本类零自建：
 * 生效 Locale 交给 {@link NumberFormat} / {@link DateFormat} / {@link Currency}。</p>
 */
public final class FormatKit {

    /** 默认风格档位：硬编码契约，不占配置键。 */
    private static final DateStyle DEFAULT_STYLE = DateStyle.MEDIUM;

    private FormatKit() {
    }

    /**
     * 数值格式化，分隔符随 locale。
     *
     * @param locale 见类注释
     * @param value  待格式化的数值
     * @return 本地化字符串
     */
    public static String formatNumber(Locale locale, double value) {
        return NumberFormat.getNumberInstance(localeOf(locale)).format(value);
    }

    /**
     * 百分比格式化（{@code 0.85} → {@code 85%}），写法随 locale。
     *
     * @param locale 见类注释
     * @param ratio  比例值
     * @return 本地化字符串
     */
    public static String formatPercent(Locale locale, double ratio) {
        return NumberFormat.getPercentInstance(localeOf(locale)).format(ratio);
    }

    /**
     * 货币格式化：符号与位置随 locale，小数位由币种决定。
     *
     * @param locale       见类注释
     * @param amount       金额
     * @param currencyCode 币种代码（如 {@code USD}），独立参数；{@code null} → IAE，非法由 JDK 透传 IAE
     * @return 本地化字符串
     */
    public static String formatCurrency(Locale locale, double amount, String currencyCode) {
        if (currencyCode == null) {
            throw new IllegalArgumentException("币种代码不能为 null");
        }
        Currency currency = Currency.getInstance(currencyCode.trim());
        NumberFormat format = NumberFormat.getCurrencyInstance(localeOf(locale));
        format.setCurrency(currency);
        int fractionDigits = currency.getDefaultFractionDigits();
        if (fractionDigits >= 0) {
            format.setMinimumFractionDigits(fractionDigits);
            format.setMaximumFractionDigits(fractionDigits);
        }
        return format.format(amount);
    }

    /**
     * 日期格式化，显式档位；档位为 {@code null} 时按默认档位处理。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @param style  风格档位；{@code null} → MEDIUM
     * @return 本地化字符串
     */
    public static String formatDate(Locale locale, Date value, DateStyle style) {
        if (value == null) {
            throw new IllegalArgumentException("值不能为 null");
        }
        return DateFormat.getDateInstance(toJdkStyle(style), localeOf(locale)).format(value);
    }

    /**
     * 日期格式化，档位默认 MEDIUM。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @return 本地化字符串
     */
    public static String formatDate(Locale locale, Date value) {
        return formatDate(locale, value, null);
    }

    /**
     * 日期时间格式化，显式档位；时区是独立参数，与 locale 正交。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @param zone   时区，独立参数；{@code null} / 非法 → IAE
     * @param style  风格档位；{@code null} → MEDIUM
     * @return 本地化字符串
     */
    public static String formatDateTime(Locale locale, Date value, TimeZone zone, DateStyle style) {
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
        DateFormat format = DateFormat.getDateTimeInstance(jdkStyle, jdkStyle, localeOf(locale));
        format.setTimeZone(zone);
        return format.format(value);
    }

    /**
     * 日期时间格式化，档位默认 MEDIUM。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @param zone   时区，独立参数；{@code null} / 非法 → IAE
     * @return 本地化字符串
     */
    public static String formatDateTime(Locale locale, Date value, TimeZone zone) {
        return formatDateTime(locale, value, zone, null);
    }

    /**
     * 档位归一：{@code null} → {@link DateStyle#MEDIUM}，与「省略档位」逐字一致；返回永不为 {@code null}。
     */
    private static DateStyle styleOrDefault(DateStyle style) {
        return style == null ? DEFAULT_STYLE : style;
    }

    /** 档位枚举 → JDK {@link DateFormat} 常量（唯一映射定义点）；{@code null} 档位按默认档位处理。 */
    private static int toJdkStyle(DateStyle style) {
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

    /** 生效 locale：未提供（{@code null} / {@link Locale#ROOT}）经 {@link LocaleResolver} 走四级优先级。 */
    private static Locale localeOf(Locale locale) {
        return Locale.forLanguageTag(LocaleResolver.resolve(locale));
    }
}
