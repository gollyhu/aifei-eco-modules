/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.hg.aifei.sms.internal.SmsChannelConfig;
import cn.hg.aifei.sms.internal.SmsErrors;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import org.dromara.sms4j.aliyun.config.AlibabaConfig;
import org.dromara.sms4j.api.universal.SupplierConfig;

/**
 * 厂商类型映射唯一定义点：合法值集合、必填键集合、配置项到 sms4j 配置对象 setter 的填充，
 * 全部由单张配置键表驱动（键名、必填性、setter 只定义一处）。
 *
 * <p>首期白名单仅 {@code alibaba}；其余厂商按通道追加任务逐个登记（加映射 + 必填键 + 单测）。</p>
 */
public final class SmsSupplierTypes {

    private static final String ALIBABA = "alibaba";

    /**
     * 单个配置键的定义：是否必填 + 写入 sms4j 配置对象的方式。
     */
    private static final class Option {

        private final boolean required;
        private final BiConsumer<AlibabaConfig, String> setter;

        private Option(boolean required, BiConsumer<AlibabaConfig, String> setter) {
            this.required = required;
            this.setter = setter;
        }
    }

    /** 阿里云配置键唯一表：键名、必填性、setter 映射单点定义。 */
    private static final Map<String, Option> ALIBABA_OPTIONS = alibabaOptions();

    private static final Map<String, Set<String>> REQUIRED_KEYS = requiredKeysOf();

    private SmsSupplierTypes() {
    }

    /**
     * @return 本期支持的厂商类型集合（不可变）
     */
    public static Set<String> supported() {
        return REQUIRED_KEYS.keySet();
    }

    /**
     * @param type 厂商类型字面量
     * @return 是否支持
     */
    public static boolean isSupported(String type) {
        return type != null && REQUIRED_KEYS.containsKey(type);
    }

    /**
     * 取某厂商类型的必填配置键。
     *
     * @param type 厂商类型字面量
     * @return 必填键集合（不可变）；未知类型为空集合
     */
    public static Set<String> requiredKeys(String type) {
        Set<String> keys = type == null ? null : REQUIRED_KEYS.get(type);
        return keys == null ? Collections.<String>emptySet() : keys;
    }

    /**
     * 构建 sms4j 配置对象：按厂商类型实例化配置类并填充 setter，未知配置项忽略（便于透传新参数）。
     *
     * @param channelConfig 已校验的通道配置
     * @return sms4j 配置对象
     * @throws cn.hg.aifei.sms.SmsException 厂商类型未知（消息含完整类型键名与原值）
     */
    public static SupplierConfig newSupplierConfig(SmsChannelConfig channelConfig) {
        if (!isSupported(channelConfig.getType())) {
            throw SmsErrors.unknownChannelType(channelConfig.getTypeKey(), channelConfig.getType());
        }
        return newAlibabaConfig(channelConfig.getName(), channelConfig.getOptions());
    }

    private static SupplierConfig newAlibabaConfig(String channel, Map<String, String> options) {
        AlibabaConfig config = new AlibabaConfig();
        config.setConfigId(channel);
        if (options == null) {
            return config;
        }
        for (Map.Entry<String, String> entry : options.entrySet()) {
            Option option = ALIBABA_OPTIONS.get(entry.getKey());
            String value = entry.getValue();
            if (option == null || value == null || value.trim().isEmpty()) {
                // 验签专用键（如 access-key-secret）与 sms4j 新增键不在本表内，按未知项忽略。
                continue;
            }
            option.setter.accept(config, value);
        }
        return config;
    }

    /** 必填键集合由配置键表推导，避免键名在「校验」与「填充」两处各写一份。 */
    private static Map<String, Set<String>> requiredKeysOf() {
        Set<String> required = new LinkedHashSet<String>();
        for (Map.Entry<String, Option> entry : ALIBABA_OPTIONS.entrySet()) {
            if (entry.getValue().required) {
                required.add(entry.getKey());
            }
        }
        Map<String, Set<String>> table = new LinkedHashMap<String, Set<String>>();
        table.put(ALIBABA, Collections.unmodifiableSet(required));
        return Collections.unmodifiableMap(table);
    }

    private static Map<String, Option> alibabaOptions() {
        Map<String, Option> options = new LinkedHashMap<String, Option>();
        options.put("access-key", new Option(true, (config, value) -> config.setAccessKeyId(value)));
        options.put("secret-key", new Option(true, (config, value) -> config.setAccessKeySecret(value)));
        options.put("signature", new Option(true, (config, value) -> config.setSignature(value)));
        options.put("template-id", new Option(false, (config, value) -> config.setTemplateId(value)));
        options.put("region-id", new Option(false, (config, value) -> config.setRegionId(value)));
        options.put("endpoint", new Option(false, (config, value) -> config.setRequestUrl(value)));
        options.put("weight", new Option(false, (config, value) -> config.setWeight(Integer.valueOf(value.trim()))));
        options.put("max-retries",
                new Option(false, (config, value) -> config.setMaxRetries(Integer.parseInt(value.trim()))));
        options.put("retry-interval",
                new Option(false, (config, value) -> config.setRetryInterval(Integer.parseInt(value.trim()))));
        options.put("timeout",
                new Option(false, (config, value) -> config.setTimeout(Integer.parseInt(value.trim()))));
        return Collections.unmodifiableMap(options);
    }
}
