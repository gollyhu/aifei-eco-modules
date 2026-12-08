/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.FormatSupport;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Locale 贯通的格式化薄门面：数值（含百分比）/ 货币 / 日期 / 日期时间四项。
 *
 * <p>全部方法 {@code locale} 首参，可 {@code null} / {@link Locale#ROOT}（= 未提供，走四级优先级），
 * 显式非法 tag 抛 {@link IllegalArgumentException}。维度正交：币种、时区是独立参数（不从 locale 反推），档位仅日期类有
 * （{@code null} 或省略 → {@link DateStyle#MEDIUM}）。规则数据全部由 JDK 提供，本类零自建。</p>
 */
public final class FormatKit {

    private FormatKit() {
    }

    /**
     * 数值格式化。
     *
     * @param locale 见类注释
     * @param value  待格式化的数值
     * @return 本地化字符串
     */
    public static String formatNumber(Locale locale, double value) {
        return FormatSupport.number(locale, value);
    }

    /**
     * 百分比格式化（{@code 0.85} → {@code 85%}）。
     *
     * @param locale 见类注释
     * @param ratio  比例值
     * @return 本地化字符串
     */
    public static String formatPercent(Locale locale, double ratio) {
        return FormatSupport.percent(locale, ratio);
    }

    /**
     * 货币格式化：符号与位置随 locale，小数位由币种决定。
     *
     * @param locale       见类注释
     * @param amount       金额
     * @param currencyCode 币种代码（如 {@code USD}），独立参数；{@code null} / 非法 → IAE
     * @return 本地化字符串
     */
    public static String formatCurrency(Locale locale, double amount, String currencyCode) {
        return FormatSupport.currency(locale, amount, currencyCode);
    }

    /**
     * 日期格式化，显式档位。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @param style  风格档位；{@code null} → MEDIUM
     * @return 本地化字符串
     */
    public static String formatDate(Locale locale, Date value, DateStyle style) {
        return FormatSupport.date(locale, value, style);
    }

    /**
     * 日期格式化，档位默认 MEDIUM。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @return 本地化字符串
     */
    public static String formatDate(Locale locale, Date value) {
        return FormatSupport.date(locale, value, null);
    }

    /**
     * 日期时间格式化，显式档位。
     *
     * @param locale 见类注释
     * @param value  时间点；{@code null} → IAE
     * @param zone   时区，独立参数；{@code null} / 非法 → IAE
     * @param style  风格档位；{@code null} → MEDIUM
     * @return 本地化字符串
     */
    public static String formatDateTime(Locale locale, Date value, TimeZone zone, DateStyle style) {
        return FormatSupport.dateTime(locale, value, zone, style);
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
        return FormatSupport.dateTime(locale, value, zone, null);
    }
}
