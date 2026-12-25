/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.aifei;

import cn.aifei.util.Prop;
import cn.hg.aifei.email.EmailException;
import cn.hg.aifei.email.internal.EmailErrors;
import cn.hg.aifei.email.internal.smtp.SmtpAccount;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * 配置键名解析、校验与默认通道的唯一定义点：键名、选项白名单、默认值与校验规则只在本类声明。
 *
 * <p>通道由 {@code email.<name>.<option>} 键发现（任选项键即声明该通道），选项限 {@code host} /
 * {@code port} / {@code tls} / {@code username} / {@code password} / {@code from} / {@code nick-name}；
 * 键名与通道名排序后逐一校验，同一份非法配置的报错稳定可复现；未知键与非法键形状一律启动失败。
 * 默认通道取 {@code email.default-channel}，单通道可缺省、多通道必填。本类属接入层非承诺构件，
 * 仅由同包调用方（装配入口与示例桥接）使用，不进入公共面。</p>
 */
public final class EmailConfigLoader {

    private static final String PREFIX = "email.";
    private static final String DEFAULT_CHANNEL_KEY = "email.default-channel";
    private static final String CHANNEL_HOST_PLACEHOLDER = "email.<name>.host";

    private static final String OPTION_HOST = "host";
    private static final String OPTION_PORT = "port";
    private static final String OPTION_TLS = "tls";
    private static final String OPTION_USERNAME = "username";
    private static final String OPTION_PASSWORD = "password";
    private static final String OPTION_FROM = "from";
    private static final String OPTION_NICK_NAME = "nick-name";

    private static final Set<String> OPTION_KEYS = optionKeys();

    private static final Pattern CHANNEL_NAME = Pattern.compile("[A-Za-z0-9_-]+");
    private static final int DEFAULT_PORT = 465;
    private static final String DEFAULT_TLS = "ssl";
    private static final String PORT_REASON = "must be an integer between 1 and 65535";
    private static final String TLS_REASON = "must be one of ssl, starttls, none";

    private EmailConfigLoader() {
    }

    /**
     * 选项白名单（7 项）的唯一来源。
     *
     * @return 不可变选项名集合
     */
    private static Set<String> optionKeys() {
        Set<String> keys = new TreeSet<String>();
        keys.add(OPTION_HOST);
        keys.add(OPTION_PORT);
        keys.add(OPTION_TLS);
        keys.add(OPTION_USERNAME);
        keys.add(OPTION_PASSWORD);
        keys.add(OPTION_FROM);
        keys.add(OPTION_NICK_NAME);
        return Collections.unmodifiableSet(keys);
    }

    /**
     * 全量发现并校验全部通道配置。
     *
     * @param prop 配置源
     * @return 全部通道配置（不可变，按通道名排序）
     * @throws EmailException 配置源为空、无任何通道、键形状 / 通道名 / 选项非法、必填项缺失、
     *                       端口或 TLS 取值非法
     */
    static List<SmtpAccount> load(Prop prop) {
        requireProp(prop);
        Map<String, Map<String, String>> channels = discover(prop.getProperties());
        if (channels.isEmpty()) {
            throw EmailErrors.requiredConfig(CHANNEL_HOST_PLACEHOLDER, null);
        }
        List<String> names = new ArrayList<String>(channels.keySet());
        Collections.sort(names);
        List<SmtpAccount> accounts = new ArrayList<SmtpAccount>();
        for (String name : names) {
            accounts.add(toAccount(name, channels.get(name)));
        }
        return Collections.unmodifiableList(accounts);
    }

    /**
     * 解析默认通道名：显式声明必须是已发现通道名；未声明时单通道取唯一通道、多通道失败。
     *
     * @param prop     配置源
     * @param accounts 已校验的通道配置
     * @return 默认通道名
     * @throws EmailException 配置源为空、多通道未声明默认通道、默认通道名未知
     */
    static String defaultChannel(Prop prop, List<SmtpAccount> accounts) {
        requireProp(prop);
        String raw = prop.getProperties().getProperty(DEFAULT_CHANNEL_KEY);
        if (blank(raw)) {
            if (accounts.size() == 1) {
                return accounts.get(0).name();
            }
            throw EmailErrors.invalidConfig(DEFAULT_CHANNEL_KEY, raw,
                    "required when multiple channels are declared");
        }
        String name = raw.trim();
        for (SmtpAccount account : accounts) {
            if (account.name().equals(name)) {
                return name;
            }
        }
        throw EmailErrors.invalidConfig(DEFAULT_CHANNEL_KEY, raw, "unknown channel");
    }

    /**
     * 扫描全部配置前缀下的键：按键名排序校验键形状、通道名与选项白名单，按通道归集原值。
     *
     * @param properties 配置源
     * @return 通道名 → 选项名到原值的映射
     * @throws EmailException 键形状非法、通道名非法或选项未知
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
            int dot = remainder.indexOf('.');
            if (dot <= 0 || dot == remainder.length() - 1 || remainder.indexOf('.', dot + 1) >= 0) {
                throw EmailErrors.invalidConfig(key, value, "expected email.<name>.<option>");
            }
            String name = remainder.substring(0, dot);
            String option = remainder.substring(dot + 1);
            if (!CHANNEL_NAME.matcher(name).matches()) {
                throw EmailErrors.invalidConfig(key, value, "invalid channel name");
            }
            if (!OPTION_KEYS.contains(option)) {
                throw EmailErrors.invalidConfig(key, value, "unknown option");
            }
            Map<String, String> options = channels.get(name);
            if (options == null) {
                options = new LinkedHashMap<String, String>();
                channels.put(name, options);
            }
            options.put(option, value);
        }
        return channels;
    }

    /**
     * 校验单个通道并构造强类型配置：必填项 → 端口 → TLS → 条件密码。
     *
     * @param name    通道名
     * @param options 选项名到原值的映射
     * @return 通道配置
     * @throws EmailException 必填项缺失、端口或 TLS 非法、填了用户名未填密码
     */
    private static SmtpAccount toAccount(String name, Map<String, String> options) {
        String host = options.get(OPTION_HOST);
        if (blank(host)) {
            throw EmailErrors.requiredConfig(key(name, OPTION_HOST), host);
        }
        String from = options.get(OPTION_FROM);
        if (blank(from)) {
            throw EmailErrors.requiredConfig(key(name, OPTION_FROM), from);
        }
        int port = port(name, options);
        SmtpAccount.Tls tls = tls(name, options);
        String username = options.get(OPTION_USERNAME);
        String password = options.get(OPTION_PASSWORD);
        if (!blank(username) && blank(password)) {
            throw EmailErrors.requiredConfig(key(name, OPTION_PASSWORD), password);
        }
        return new SmtpAccount(name, host, port, tls, username, password, from, options.get(OPTION_NICK_NAME));
    }

    /**
     * 解析端口：缺省 465，非整数或超出 1–65535 报非法。
     *
     * @param name    通道名
     * @param options 选项名到原值的映射
     * @return 端口号
     * @throws EmailException 端口非法
     */
    private static int port(String name, Map<String, String> options) {
        String raw = options.get(OPTION_PORT);
        if (blank(raw)) {
            return DEFAULT_PORT;
        }
        String fullKey = key(name, OPTION_PORT);
        Integer value = null;
        try {
            value = Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            value = null;
        }
        if (value == null || value.intValue() < 1 || value.intValue() > 65535) {
            throw EmailErrors.invalidConfig(fullKey, raw, PORT_REASON);
        }
        return value.intValue();
    }

    /**
     * 解析 TLS 模式：缺省 ssl，非法取值报非法。
     *
     * @param name    通道名
     * @param options 选项名到原值的映射
     * @return TLS 模式
     * @throws EmailException TLS 取值非法
     */
    private static SmtpAccount.Tls tls(String name, Map<String, String> options) {
        String raw = options.get(OPTION_TLS);
        SmtpAccount.Tls tls = tlsOf(blank(raw) ? DEFAULT_TLS : raw.trim());
        if (tls == null) {
            throw EmailErrors.invalidConfig(key(name, OPTION_TLS), raw, TLS_REASON);
        }
        return tls;
    }

    /**
     * TLS 字面量到枚举的映射，未知取值返回 {@code null}。
     *
     * @param value TLS 字面量
     * @return TLS 模式，未知时 {@code null}
     */
    private static SmtpAccount.Tls tlsOf(String value) {
        if ("ssl".equals(value)) {
            return SmtpAccount.Tls.SSL;
        }
        if ("starttls".equals(value)) {
            return SmtpAccount.Tls.STARTTLS;
        }
        if ("none".equals(value)) {
            return SmtpAccount.Tls.NONE;
        }
        return null;
    }

    /**
     * 拼接完整配置键名。
     *
     * @param name   通道名
     * @param option 选项名
     * @return 完整键名
     */
    private static String key(String name, String option) {
        return PREFIX + name + "." + option;
    }

    /**
     * 配置源为空即报错（装配入口与同包桥接调用共用入口校验）。
     *
     * @param prop 配置源
     * @throws EmailException 配置源为 {@code null}
     */
    private static void requireProp(Prop prop) {
        if (prop == null) {
            throw EmailErrors.propNull();
        }
    }

    /**
     * 判断字符串为 {@code null} 或空白。
     *
     * @param value 待判定值
     * @return 为 {@code null} 或去空白后为空时 {@code true}
     */
    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
