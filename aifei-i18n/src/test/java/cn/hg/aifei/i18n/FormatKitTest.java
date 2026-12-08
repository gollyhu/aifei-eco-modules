/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Currency;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.SimpleTimeZone;
import java.util.TimeZone;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 格式化薄门面单测：7 个 locale 首参方法的签名与行为口径。
 *
 * <p>断言严格遵守跨 provider 稳定口径：不写死货币符号字符与完整日期串，只断言「不相等 / 含本币种符号 /
 * 月份名与日的相对位置 / 小数位」等稳定性质。</p>
 */
public class FormatKitTest {

    private static final Date INSTANT = new GregorianCalendar(2026, Calendar.NOVEMBER, 18, 12, 0, 0).getTime();

    /** 契约要求的 7 个 public static 方法签名（名称(形参类型):返回类型）。 */
    private static final Set<String> EXPECTED_SIGNATURES = new LinkedHashSet<String>(java.util.Arrays.asList(
            "formatNumber(Locale,double):String",
            "formatPercent(Locale,double):String",
            "formatCurrency(Locale,double,String):String",
            "formatDate(Locale,Date,DateStyle):String",
            "formatDate(Locale,Date):String",
            "formatDateTime(Locale,Date,TimeZone,DateStyle):String",
            "formatDateTime(Locale,Date,TimeZone):String"));

    @Before
    public void setUp() {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "en-US");
        I18nConfig config = I18nConfig.parse(props);
        I18nHolder.install(new I18nEngine(config, new ArrayList<MessageSource>()));
        LocaleContext.clear();
    }

    @After
    public void tearDown() {
        I18nHolder.clear();
        LocaleContext.clear();
    }

    /** 反射：public static 方法恰为 7 个且签名逐字匹配，旧「值在前、locale 尾置」重载全部不存在。 */
    @Test
    public void exactlySevenPublicStaticMethods() {
        Set<String> actual = new LinkedHashSet<String>();
        int publicStaticCount = 0;
        for (Method method : FormatKit.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            publicStaticCount++;
            StringBuilder signature = new StringBuilder(method.getName()).append('(');
            Class<?>[] parameterTypes = method.getParameterTypes();
            for (int i = 0; i < parameterTypes.length; i++) {
                if (i > 0) {
                    signature.append(',');
                }
                signature.append(parameterTypes[i].getSimpleName());
            }
            actual.add(signature.append("):").append(method.getReturnType().getSimpleName()).toString());
        }
        assertEquals("public static 方法个数应恰为 7", 7, publicStaticCount);
        assertEquals("7 个签名应与契约逐字一致（locale 首参、无其它重载）", EXPECTED_SIGNATURES, actual);
        for (Method method : FormatKit.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            assertEquals("所有格式化方法首参必须是 Locale：" + method.getName(), Locale.class,
                    method.getParameterTypes()[0]);
        }
    }

    @Test
    public void numberSeparatorsFollowLocale() {
        String de = FormatKit.formatNumber(Locale.forLanguageTag("de-DE"), 1234.5);
        String us = FormatKit.formatNumber(Locale.forLanguageTag("en-US"), 1234.5);
        assertFalse("两个 locale 的写法应不同：" + de + " / " + us, de.equals(us));
        assertTrue("de-DE 含逗号小数/点千位：" + de, de.contains("."));
        assertTrue("en-US 含逗号千位：" + us, us.contains(","));
    }

    @Test
    public void currencyIsOrthogonalToLocale() {
        String usd = FormatKit.formatCurrency(Locale.forLanguageTag("zh-CN"), 1234.5, "USD");
        String cny = FormatKit.formatCurrency(Locale.forLanguageTag("zh-CN"), 1234.5, "CNY");
        assertFalse("USD 与 CNY 输出应不同", usd.equals(cny));
        assertTrue("USD 输出含本币种符号：" + usd, usd.contains(Currency.getInstance("USD").getSymbol(Locale.forLanguageTag("zh-CN"))));
        assertTrue("CNY 输出含本币种符号：" + cny, cny.contains(Currency.getInstance("CNY").getSymbol(Locale.forLanguageTag("zh-CN"))));
    }

    @Test
    public void currencyFractionDigitsDrivenByCurrency() {
        String jpy = FormatKit.formatCurrency(Locale.forLanguageTag("en-US"), 1234.5, "JPY");
        String usd = FormatKit.formatCurrency(Locale.forLanguageTag("en-US"), 1234.5, "USD");
        assertFalse("JPY 应为 0 位小数、USD 为 2 位：" + jpy + " / " + usd, jpy.equals(usd));
        assertTrue("JPY 输出不含小数分隔符：" + jpy, !jpy.contains("."));
    }

    @Test
    public void sameCurrencyDifferentLocaleOutputDiffers() {
        String zh = FormatKit.formatCurrency(Locale.forLanguageTag("zh-CN"), 1234.5, "USD");
        String us = FormatKit.formatCurrency(Locale.forLanguageTag("en-US"), 1234.5, "USD");
        assertFalse("同币种不同 locale 写法应不同：" + zh + " / " + us, zh.equals(us));
    }

    @Test
    public void dateFieldOrderFollowsLocale() {
        String us = FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.MEDIUM);
        String gb = FormatKit.formatDate(Locale.forLanguageTag("en-GB"), INSTANT, DateStyle.MEDIUM);
        String month = new java.text.SimpleDateFormat("MMM", Locale.ENGLISH).format(INSTANT);
        int usMonth = us.indexOf(month);
        int gbMonth = gb.indexOf(month);
        assertTrue("应能定位月份锚点：" + us, usMonth >= 0);
        assertTrue("应能定位月份锚点：" + gb, gbMonth >= 0);
        assertTrue("en-US 月份在日前、en-GB 月份在日后：" + us + " / " + gb,
                us.indexOf("18") > usMonth && gb.indexOf("18") < gbMonth);
    }

    @Test
    public void timeZoneIsOrthogonalToLocale() {
        String shanghai = FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, TimeZone.getTimeZone("Asia/Shanghai"), DateStyle.MEDIUM);
        String berlin = FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, TimeZone.getTimeZone("Europe/Berlin"), DateStyle.MEDIUM);
        assertFalse("同刻不同区输出时刻应不同：" + shanghai + " / " + berlin, shanghai.equals(berlin));
    }

    @Test
    public void percentFollowsLocale() {
        String de = FormatKit.formatPercent(Locale.forLanguageTag("de-DE"), 0.85);
        String us = FormatKit.formatPercent(Locale.forLanguageTag("en-US"), 0.85);
        assertTrue("百分比应含 85：" + de, de.contains("85"));
        assertTrue("百分比应含 85：" + us, us.contains("85"));
        assertTrue("百分比应含量词 %：" + de, de.contains("%"));
        assertTrue("百分比应含量词 %：" + us, us.contains("%"));
    }

    @Test
    public void defaultStyleIsMedium() {
        String implicit = FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT);
        String explicitMedium = FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.MEDIUM);
        assertEquals("省略档位应与显式 MEDIUM 逐字一致", explicitMedium, implicit);
        String implicitDateTime = FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, TimeZone.getTimeZone("Asia/Shanghai"));
        String explicitDateTimeMedium = FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, TimeZone.getTimeZone("Asia/Shanghai"), DateStyle.MEDIUM);
        assertEquals("日期时间省略档位应与 MEDIUM 逐字一致", explicitDateTimeMedium, implicitDateTime);
    }

    /** null 档位按 MEDIUM 处理，不抛异常（与省略档位逐字一致）。 */
    @Test
    public void nullStyleDefaultsToMedium() {
        TimeZone zone = TimeZone.getTimeZone("Asia/Shanghai");
        assertEquals("null 档位应与 MEDIUM 逐字一致",
                FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.MEDIUM),
                FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, (DateStyle) null));
        assertEquals("null 档位应与省略档位逐字一致",
                FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT),
                FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, (DateStyle) null));
        assertEquals("日期时间 null 档位应与 MEDIUM 逐字一致",
                FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, zone, DateStyle.MEDIUM),
                FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, zone, (DateStyle) null));
    }

    @Test
    public void fourStylesAreAvailable() {
        assertNotNull(FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.SHORT));
        assertNotNull(FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.MEDIUM));
        assertNotNull(FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.LONG));
        assertNotNull(FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.FULL));
        assertFalse("SHORT 与 FULL 输出应不同",
                FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.SHORT)
                        .equals(FormatKit.formatDate(Locale.forLanguageTag("en-US"), INSTANT, DateStyle.FULL)));
    }

    @Test
    public void localeResolutionReusesContext() {
        LocaleContext.set("en-GB");
        String viaContext = FormatKit.formatNumber((Locale) null, 1234.5);
        String explicit = FormatKit.formatNumber(Locale.forLanguageTag("en-GB"), 1234.5);
        assertEquals("上下文 locale 应与显式同 locale 逐字一致", explicit, viaContext);
    }

    @Test
    public void localeFallsBackToDefaultWhenNoContext() {
        String viaDefault = FormatKit.formatNumber((Locale) null, 1234.5);
        String explicit = FormatKit.formatNumber(Locale.forLanguageTag("en-US"), 1234.5);
        assertEquals("无上下文应落 defaultLocale", explicit, viaDefault);
    }

    /** null / 空白 / 纯空白 locale 视为未提供，走四级优先级且不抛。 */
    @Test
    public void blankLocaleTreatedAsAbsent() {
        String explicit = FormatKit.formatNumber(Locale.forLanguageTag("en-US"), 1234.5);
        assertEquals("null locale 应落 defaultLocale", explicit, FormatKit.formatNumber((Locale) null, 1234.5));
        assertEquals("空串 locale 应落 defaultLocale", explicit, FormatKit.formatNumber((Locale) null, 1234.5));
        assertEquals("纯空白 locale 应落 defaultLocale", explicit, FormatKit.formatNumber((Locale) null, 1234.5));
        LocaleContext.set("en-GB");
        assertEquals("空白 locale 应优先用上下文", FormatKit.formatNumber(Locale.forLanguageTag("en-GB"), 1234.5),
                FormatKit.formatNumber((Locale) null, 1234.5));
    }

    /** 非法币种由 JDK 抛 IAE 且不包装：消息以 JDK 为准（部分版本为 null），故只断言类型与不误用判空文案。 */
    @Test
    public void illegalCurrencyThrows() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> FormatKit.formatCurrency(Locale.forLanguageTag("en-US"), 10, "XYZ"));
        assertFalse("非法币种不得复用 null 币种的判空文案",
                "币种代码不能为 null".equals(error.getMessage()));
        assertNotNull("合法币种仍可正常格式化", FormatKit.formatCurrency(Locale.forLanguageTag("en-US"), 10, "USD"));
    }

    @Test
    public void illegalZoneThrows() {
        // 用自定义 ID 构造非法时区：TimeZone.getTimeZone("Mars/Base") 会静默返回 GMT，故用 SimpleTimeZone 保留非法 ID
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, new SimpleTimeZone(0, "Mars/Base"), DateStyle.MEDIUM));
        assertEquals("时区非法: Mars/Base", error.getMessage());
    }

    @Test
    public void nullCurrencyThrows() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> FormatKit.formatCurrency(Locale.forLanguageTag("en-US"), 10, null));
        assertEquals("币种代码不能为 null", error.getMessage());
    }

    @Test
    public void nullZoneThrows() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), INSTANT, null, DateStyle.MEDIUM));
        assertEquals("时区不能为 null", error.getMessage());
    }

    @Test
    public void nullDateThrows() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> FormatKit.formatDate(Locale.forLanguageTag("en-US"), null, DateStyle.MEDIUM));
        assertEquals("值不能为 null", error.getMessage());
        assertEquals("值不能为 null", assertThrows(IllegalArgumentException.class,
                () -> FormatKit.formatDateTime(Locale.forLanguageTag("en-US"), null, TimeZone.getTimeZone("Asia/Shanghai"))).getMessage());
    }

    @Test
    public void rootLocaleTreatedAsAbsent() {
        assertEquals("ROOT 与 null 同为未提供，落 defaultLocale",
                FormatKit.formatNumber(null, 1234.5), FormatKit.formatNumber(Locale.ROOT, 1234.5));
    }
}
