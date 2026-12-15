/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.aifei;

import cn.aifei.util.Prop;
import cn.hg.aifei.email.internal.MailChannelConfig;
import cn.hg.aifei.email.internal.MailErrors;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * 邮件配置键名解析与校验的唯一定义点（门禁锁定配置前缀只出现在本类）。
 *
 * <p>主实例恒存在，配置在根级 {@code email.*}；扩展实例由 {@code email.channelNames} 声明，
 * 配置在 {@code email.<name>.*}。必填项、整数项与实例名规则均在装配期校验，错误消息含完整键名与原值。
 * 本类属接入层非承诺构件，方法与返回值按包内可见收敛，仅由装配入口调用，不作为公共 API 暴露。</p>
 */
public final class EmailConfigLoader {

    private static final String PREFIX = "email.";
    static final String MAIN_INSTANCE_NAME = "__MAIN__";
    private static final String CHANNEL_NAMES_KEY = "email.channelNames";
    private static final String SMTP_SERVER_KEY = "smtp-server";
    private static final String IS_SSL_KEY = "is-ssl";
    private static final String IS_AUTH_KEY = "is-auth";
    private static final String RETRY_INTERVAL_KEY = "retry-interval";
    private static final String MAX_RETRIES_KEY = "max-retries";
    private static final String DEFAULT_TRUE = "true";
    private static final String DEFAULT_RETRY_INTERVAL = "5";
    private static final String DEFAULT_MAX_RETRIES = "0";

    private static final String[] REQUIRED_KEYS = {
        SMTP_SERVER_KEY, "port", "from-address", "username", "password"
    };
    private static final String[] INTEGER_KEYS = {RETRY_INTERVAL_KEY, MAX_RETRIES_KEY};
    private static final Set<String> RESERVED_CHANNEL_NAMES = new LinkedHashSet<String>(Arrays.asList(
            "channelNames", "default-channel", SMTP_SERVER_KEY, "port", "from-address", "username",
            "password", IS_SSL_KEY, IS_AUTH_KEY, "nick-name", RETRY_INTERVAL_KEY, MAX_RETRIES_KEY));

    private EmailConfigLoader() {
    }

    /**
     * 全量解析并校验全部实例配置：主实例在首，其后按 {@code email.channelNames} 声明顺序排列扩展实例。
     *
     * @param prop 配置源
     * @return 全部实例配置（不可变；选项已填充默认值）
     * @throws cn.hg.aifei.email.MailException 配置源为空、主实例必填项缺失、实例名非法、扩展实例必填项缺失、
     *                                          整数项格式非法
     */
    static List<MailChannelConfig> load(Prop prop) {
        requireProp(prop);
        Properties properties = prop.getProperties();
        List<MailChannelConfig> configs = new ArrayList<MailChannelConfig>();
        configs.add(channelConfig(properties, MAIN_INSTANCE_NAME, PREFIX));
        for (String name : channelNames(properties)) {
            configs.add(channelConfig(properties, name, PREFIX + name + "."));
        }
        return Collections.unmodifiableList(configs);
    }

    private static MailChannelConfig channelConfig(Properties properties, String name, String prefix) {
        validateRequired(properties, prefix);
        validateIntegers(properties, prefix);
        return new MailChannelConfig(name, optionsOf(properties, prefix));
    }

    private static void requireProp(Prop prop) {
        if (prop == null) {
            throw MailErrors.propNull();
        }
    }

    private static List<String> channelNames(Properties properties) {
        String raw = properties.getProperty(CHANNEL_NAMES_KEY);
        List<String> names = new ArrayList<String>();
        if (raw == null || raw.trim().isEmpty()) {
            return names;
        }
        for (String item : raw.split(",", -1)) {
            String name = item.trim();
            if (name.isEmpty()) {
                throw MailErrors.invalidConfig(CHANNEL_NAMES_KEY, raw, "channel name must not be blank");
            }
            validateChannelName(raw, name);
            if (names.contains(name)) {
                throw MailErrors.invalidConfig(CHANNEL_NAMES_KEY, raw, "duplicate channel name: " + name);
            }
            names.add(name);
        }
        return names;
    }

    private static void validateChannelName(String raw, String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '.' || c == '=' || c == ':' || Character.isWhitespace(c)) {
                throw MailErrors.invalidConfig(CHANNEL_NAMES_KEY, raw,
                        "channel name must not contain '.', '=', ':' or whitespace: " + name);
            }
        }
        if (MAIN_INSTANCE_NAME.equals(name)) {
            throw MailErrors.invalidConfig(CHANNEL_NAMES_KEY, raw,
                    "channel name must not be " + MAIN_INSTANCE_NAME + ": " + name);
        }
        if (RESERVED_CHANNEL_NAMES.contains(name)) {
            throw MailErrors.invalidConfig(CHANNEL_NAMES_KEY, raw, "channel name is reserved: " + name);
        }
    }

    private static void validateRequired(Properties properties, String prefix) {
        for (String required : REQUIRED_KEYS) {
            String fullKey = prefix + required;
            String value = properties.getProperty(fullKey);
            if (value == null || value.trim().isEmpty()) {
                throw MailErrors.requiredConfig(fullKey, value);
            }
        }
    }

    private static void validateIntegers(Properties properties, String prefix) {
        for (String key : INTEGER_KEYS) {
            String fullKey = prefix + key;
            String value = properties.getProperty(fullKey);
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            try {
                Integer.parseInt(value.trim());
            } catch (NumberFormatException e) {
                throw MailErrors.invalidInteger(fullKey, value);
            }
        }
    }

    private static Map<String, String> optionsOf(Properties properties, String prefix) {
        Map<String, String> options = new LinkedHashMap<String, String>();
        for (String key : properties.stringPropertyNames()) {
            if (!key.startsWith(prefix)) {
                continue;
            }
            String option = key.substring(prefix.length());
            if (option.isEmpty() || option.indexOf('.') >= 0 || "channelNames".equals(option)) {
                continue;
            }
            options.put(option, properties.getProperty(key));
        }
        putDefault(options, IS_SSL_KEY, DEFAULT_TRUE);
        putDefault(options, IS_AUTH_KEY, DEFAULT_TRUE);
        putDefault(options, RETRY_INTERVAL_KEY, DEFAULT_RETRY_INTERVAL);
        putDefault(options, MAX_RETRIES_KEY, DEFAULT_MAX_RETRIES);
        return options;
    }

    private static void putDefault(Map<String, String> options, String key, String value) {
        String current = options.get(key);
        if (current == null || current.trim().isEmpty()) {
            options.put(key, value);
        }
    }
}
