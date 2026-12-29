/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.hg.aifei.sms.internal.SmsChannelConfig;
import cn.hg.aifei.sms.internal.SmsErrors;
import cn.hg.aifei.sms.spi.SmsReceipt;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import org.dromara.sms4j.aliyun.config.AlibabaConfig;
import org.dromara.sms4j.api.universal.SupplierConfig;

/**
 * 厂商相关映射唯一定义点：合法类型集合、各类型配置键（键名、必填性、写哪个 setter）与回调字段映射，
 * 全部由单张配置键表驱动（键名、必填性、setter 只定义一处）。
 *
 * <p>首期白名单仅 {@code alibaba}；其余厂商按通道追加任务逐个登记（加映射 + 必填键 + 单测）。
 * 类型合法性由配置解析期判定，本类不再二次校验。</p>
 */
public final class SmsSuppliers {

    private static final String ALIBABA = "alibaba";

    /**
     * 单个配置键的定义：是否必填 + 写入 sms4j 配置对象的方式。
     */
    private static final class Option {

        private final boolean required;
        private final BiConsumer<AlibabaConfig, String> setter;

        /**
         * @param required 是否必填
         * @param setter   写入 sms4j 配置对象的方式
         */
        private Option(boolean required, BiConsumer<AlibabaConfig, String> setter) {
            this.required = required;
            this.setter = setter;
        }
    }

    /** 阿里云配置键唯一表：键名、必填性、setter 映射单点定义。 */
    private static final Map<String, Option> ALIBABA_OPTIONS = alibabaOptions();

    private static final Map<String, Set<String>> REQUIRED_KEYS = keysOf(true);

    private static final Map<String, Set<String>> OPTION_KEYS = keysOf(false);

    private SmsSuppliers() {
    }

    /**
     * @return 本期支持的厂商类型集合（不可变）
     */
    public static Set<String> supported() {
        return OPTION_KEYS.keySet();
    }

    /**
     * @param type 厂商类型字面量
     * @return 是否支持
     */
    public static boolean isSupported(String type) {
        return type != null && OPTION_KEYS.containsKey(type);
    }

    /**
     * 取某厂商类型的必填配置键。
     *
     * @param type 厂商类型字面量
     * @return 必填键集合（不可变）；未知类型为空集合
     */
    public static Set<String> requiredKeys(String type) {
        return keysFor(REQUIRED_KEYS, type);
    }

    /**
     * 取某厂商类型的全部合法配置键（含必填与可选）。
     *
     * @param type 厂商类型字面量
     * @return 合法键集合（不可变）；未知类型为空集合
     */
    public static Set<String> optionKeys(String type) {
        return keysFor(OPTION_KEYS, type);
    }

    /**
     * 按通道配置构建 sms4j 配置对象：按配置键表填充 setter，表中没有的键忽略。
     *
     * @param channelConfig 已校验的通道配置
     * @return sms4j 配置对象
     */
    public static SupplierConfig newSupplierConfig(SmsChannelConfig channelConfig) {
        AlibabaConfig config = new AlibabaConfig();
        config.setConfigId(channelConfig.getName());
        for (Map.Entry<String, String> entry : channelConfig.getOptions().entrySet()) {
            Option option = ALIBABA_OPTIONS.get(entry.getKey());
            String value = entry.getValue();
            if (option == null || value == null || value.trim().isEmpty()) {
                continue;
            }
            option.setter.accept(config, value);
        }
        return config;
    }

    /**
     * 厂商回调参数 → 回执值对象（阿里云状态报告字段，缺失字段按空串 / 接收时刻兜底）。
     *
     * @param channel 路由得到的通道标识
     * @param params  回调参数（验签已通过）
     * @return 回执值对象
     * @throws cn.hg.aifei.sms.SmsException 回调参数为空（解析失败，保留 cause）
     */
    public static SmsReceipt toReceipt(String channel, Map<String, String> params) {
        if (params == null) {
            throw SmsErrors.parseFailed(channel, new IllegalArgumentException("callback params is null"));
        }
        String status = firstNonBlank(params.get("ResultCode"), params.get("Status"));
        String requestId = firstNonBlank(params.get("MessageId"), params.get("BizId"));
        String phone = firstNonBlank(params.get("PhoneNumber"), params.get("DestCode"));
        long reportTime = parseReportTime(firstNonBlank(params.get("ReportTime"), params.get("NotifyTime")));
        return new SmsReceipt(channel, blankIfNull(phone), blankIfNull(status), blankIfNull(requestId), reportTime);
    }

    /**
     * 按配置键表推导各类型的键集合（必填集合或全量集合），避免键名在校验与填充两处各写一份。
     *
     * @param requiredOnly {@code true} 只收集必填键
     * @return 厂商类型到键集合的不可变映射
     */
    private static Map<String, Set<String>> keysOf(boolean requiredOnly) {
        Set<String> keys = new LinkedHashSet<String>();
        for (Map.Entry<String, Option> entry : ALIBABA_OPTIONS.entrySet()) {
            if (!requiredOnly || entry.getValue().required) {
                keys.add(entry.getKey());
            }
        }
        Map<String, Set<String>> table = new LinkedHashMap<String, Set<String>>();
        table.put(ALIBABA, Collections.unmodifiableSet(keys));
        return Collections.unmodifiableMap(table);
    }

    /**
     * 在按类型索引的键集合表中取指定类型，未知类型返回空集合。
     *
     * @param table 类型到键集合的映射
     * @param type  厂商类型字面量
     * @return 键集合（不可变）
     */
    private static Set<String> keysFor(Map<String, Set<String>> table, String type) {
        Set<String> keys = type == null ? null : table.get(type);
        return keys == null ? Collections.<String>emptySet() : keys;
    }

    /**
     * 阿里云配置键表：键名到（必填性 + setter）的唯一声明处。
     *
     * @return 不可变配置键表
     */
    private static Map<String, Option> alibabaOptions() {
        Map<String, Option> options = new LinkedHashMap<String, Option>();
        options.put("access-key", new Option(true, (config, value) -> config.setAccessKeyId(value)));
        options.put("secret-key", new Option(true, (config, value) -> config.setAccessKeySecret(value)));
        options.put("signature", new Option(true, (config, value) -> config.setSignature(value)));
        options.put("region-id", new Option(false, (config, value) -> config.setRegionId(value)));
        options.put("endpoint", new Option(false, (config, value) -> config.setRequestUrl(value)));
        return Collections.unmodifiableMap(options);
    }

    /**
     * 取首个非空白取值。
     *
     * @param first  首选字段值
     * @param second 备用字段值
     * @return 首个非空白值，都为空时返回 {@code null}
     */
    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.trim().isEmpty()) {
            return first;
        }
        return second != null && !second.trim().isEmpty() ? second : null;
    }

    /**
     * {@code null} 显示为空串，其余原样返回。
     *
     * @param value 字段值
     * @return 非空文本
     */
    private static String blankIfNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * 解析回执时间：数字按秒或毫秒判别，{@code yyyy-MM-dd HH:mm:ss} 按本地时区解析，缺失或无法解析时取接收时刻。
     *
     * @param value 厂商报文中的时间文本
     * @return 毫秒时间戳
     */
    private static long parseReportTime(String value) {
        if (value == null || value.trim().isEmpty()) {
            return System.currentTimeMillis();
        }
        String text = value.trim();
        if (text.matches("\\d+")) {
            long number = Long.parseLong(text);
            return number < 100000000000L ? number * 1000L : number;
        }
        try {
            Date parsed = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(text);
            return parsed == null ? System.currentTimeMillis() : parsed.getTime();
        } catch (ParseException e) {
            return System.currentTimeMillis();
        }
    }
}
