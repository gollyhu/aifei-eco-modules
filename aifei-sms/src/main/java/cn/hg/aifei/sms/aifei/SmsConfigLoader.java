/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.aifei;

import cn.aifei.util.Prop;
import cn.hg.aifei.sms.internal.SmsChannelConfig;
import cn.hg.aifei.sms.internal.SmsErrors;
import cn.hg.aifei.sms.internal.sms4j.SmsSuppliers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * {@code sms.*} 配置键名解析、校验与默认通道的唯一定义点：键名、通道发现规则与校验顺序只在本类声明。
 *
 * <p>通道由 {@code sms.<name>.<option>} 键发现（任一项键即声明该通道，{@code <name>} 不得为空白、
 * 不得含 {@code .}）；键名与通道名排序后逐一校验，同一份非法配置的报错稳定可复现。未知键、键形状非法、
 * 类型未知、必填项缺失一律启动期失败，消息含完整键名与原值。默认通道取 {@code sms.default-channel}，
 * 单通道可缺省、多通道必填。本类属接入层非承诺构件，仅由装配入口调用，不进入公共面。</p>
 */
final class SmsConfigLoader {

    private static final String PREFIX = "sms.";
    private static final String DEFAULT_CHANNEL_KEY = "sms.default-channel";
    private static final String TYPE_OPTION = "type";
    private static final String CHANNEL_PLACEHOLDER = "sms.<name>.type";
    private static final String KEY_SHAPE_REASON = "expected sms.<name>.<option>";

    private SmsConfigLoader() {
    }

    /**
     * 全量发现并校验全部通道配置。
     *
     * @param prop 配置源
     * @return 全部通道配置（不可变，按通道标识排序）
     * @throws cn.hg.aifei.sms.SmsException 配置源为空、无任何通道、键形状 / 通道名非法、类型未知、
     *                                      未知配置项或必填项缺失
     */
    static List<SmsChannelConfig> load(Prop prop) {
        requireProp(prop);
        Map<String, Map<String, String>> channels = discover(prop.getProperties());
        if (channels.isEmpty()) {
            throw SmsErrors.requiredConfig(CHANNEL_PLACEHOLDER, null);
        }
        List<String> names = new ArrayList<String>(channels.keySet());
        Collections.sort(names);
        List<SmsChannelConfig> configs = new ArrayList<SmsChannelConfig>();
        for (String name : names) {
            configs.add(toConfig(name, channels.get(name)));
        }
        return Collections.unmodifiableList(configs);
    }

    /**
     * 解析默认通道标识：显式声明必须指向已声明通道；未声明时单通道取唯一通道、多通道失败。
     *
     * @param prop    配置源
     * @param configs 已校验的通道配置
     * @return 默认通道标识
     * @throws cn.hg.aifei.sms.SmsException 配置源为空、无通道、多通道未声明默认通道、默认通道指向未知通道
     */
    static String defaultChannel(Prop prop, List<SmsChannelConfig> configs) {
        requireProp(prop);
        if (configs == null || configs.isEmpty()) {
            throw SmsErrors.requiredConfig(CHANNEL_PLACEHOLDER, null);
        }
        String raw = prop.getProperties().getProperty(DEFAULT_CHANNEL_KEY);
        if (blank(raw)) {
            if (configs.size() == 1) {
                return configs.get(0).getName();
            }
            throw SmsErrors.invalidConfig(DEFAULT_CHANNEL_KEY, raw, "required when multiple channels are declared");
        }
        String declared = raw.trim();
        for (SmsChannelConfig config : configs) {
            if (config.getName().equals(declared)) {
                return declared;
            }
        }
        throw SmsErrors.invalidConfig(DEFAULT_CHANNEL_KEY, raw, "unknown channel");
    }

    /**
     * 扫描全部配置前缀下的键：按键名排序校验键形状与通道名，按通道归集原始配置项。
     *
     * @param properties 配置源
     * @return 通道标识到「配置项名 → 原值」的映射（保持键名字典序）
     * @throws cn.hg.aifei.sms.SmsException 键形状非法或通道名为空白
     */
    private static Map<String, Map<String, String>> discover(Properties properties) {
        List<String> keys = new ArrayList<String>();
        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith(PREFIX)) {
                keys.add(key);
            }
        }
        Collections.sort(keys);
        Map<String, Map<String, String>> channels = new LinkedHashMap<String, Map<String, String>>();
        for (String key : keys) {
            if (DEFAULT_CHANNEL_KEY.equals(key)) {
                continue;
            }
            String value = properties.getProperty(key);
            String remainder = key.substring(PREFIX.length());
            if (!wellFormed(remainder)) {
                throw SmsErrors.invalidConfig(key, value, KEY_SHAPE_REASON);
            }
            int dot = remainder.indexOf('.');
            String name = remainder.substring(0, dot);
            Map<String, String> options = channels.get(name);
            if (options == null) {
                options = new LinkedHashMap<String, String>();
                channels.put(name, options);
            }
            options.put(remainder.substring(dot + 1), value);
        }
        return channels;
    }

    /**
     * 校验键剩余部分是否符合 {@code <name>.<option>}：通道名非空白且不含 {@code .}，配置项名非空且不含 {@code .}。
     *
     * @param remainder 去掉 {@code sms.} 前缀后的键
     * @return 形状合法时 {@code true}
     */
    private static boolean wellFormed(String remainder) {
        int dot = remainder.indexOf('.');
        if (dot <= 0 || dot == remainder.length() - 1 || remainder.indexOf('.', dot + 1) >= 0) {
            return false;
        }
        return !remainder.substring(0, dot).trim().isEmpty();
    }

    /**
     * 校验单个通道并构造配置值对象：类型 → 配置项白名单 → 必填项。
     *
     * @param name    通道标识
     * @param options 配置项名到原值的映射
     * @return 通道配置
     * @throws cn.hg.aifei.sms.SmsException 类型缺失或未知、配置项未知、必填项缺失
     */
    private static SmsChannelConfig toConfig(String name, Map<String, String> options) {
        String rawType = options.get(TYPE_OPTION);
        if (blank(rawType)) {
            throw SmsErrors.requiredConfig(key(name, TYPE_OPTION), rawType);
        }
        String type = rawType.trim();
        if (!SmsSuppliers.isSupported(type)) {
            throw SmsErrors.invalidConfig(key(name, TYPE_OPTION), rawType, "unknown channel type");
        }
        Set<String> allowed = SmsSuppliers.optionKeys(type);
        for (String option : new TreeSet<String>(options.keySet())) {
            if (!TYPE_OPTION.equals(option) && !allowed.contains(option)) {
                throw SmsErrors.invalidConfig(key(name, option), options.get(option), "unknown option");
            }
        }
        for (String required : SmsSuppliers.requiredKeys(type)) {
            String value = options.get(required);
            if (blank(value)) {
                throw SmsErrors.requiredConfig(key(name, required), value);
            }
        }
        Map<String, String> channelOptions = new LinkedHashMap<String, String>(options);
        channelOptions.remove(TYPE_OPTION);
        return new SmsChannelConfig(name, type, channelOptions);
    }

    /**
     * 拼接完整配置键名。
     *
     * @param name   通道标识
     * @param option 配置项名
     * @return 完整键名
     */
    private static String key(String name, String option) {
        return PREFIX + name + "." + option;
    }

    /**
     * 配置源为空即报错。
     *
     * @param prop 配置源
     * @throws cn.hg.aifei.sms.SmsException 配置源为 {@code null}
     */
    private static void requireProp(Prop prop) {
        if (prop == null) {
            throw SmsErrors.propNull();
        }
    }

    /**
     * 判断取值为 {@code null} 或空白。
     *
     * @param value 待判定值
     * @return 为 {@code null} 或去空白后为空时 {@code true}
     */
    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
