/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal.smtp;

import cn.hg.aifei.email.MailClient;
import cn.hg.aifei.email.MailException;
import cn.hg.aifei.email.internal.MailErrors;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * SMTP 客户端构建唯一装配点，兼两职责：
 * <ol>
 *   <li><b>配置键名与默认值唯一定义点</b>：kebab-case 配置键名（{@code smtp-server} 等）与缺省默认值常量
 *       只在本类声明；配置解析方（{@code EmailConfigLoader}）复用同一组常量做必填校验与默认值填充，
 *       键名与默认值不在两处各写一份；</li>
 *   <li><b>SMTP 客户端构建</b>：原始配置项 → 内核配置对象 → 内核客户端 → 模块发送实现
 *       （{@link SmtpMailSender}）。</li>
 * </ol>
 *
 * <p>默认经内核编程式构建 API 生成客户端（无静态注册表副作用，停止时无需清理内核全局状态）；
 * 包级注入点 {@link #setClientFactory(Function)} 供测试与示例工程注入模拟客户端，不进入公共面。
 * 装配入口 {@code EmailPlugin.start()} 直接调用 {@link #create(String, Map)} 构建每个通道的客户端
 * （首期唯一通道类型为 SMTP，无 Provider 发现层）。本类返回模块 {@link MailClient}，使内核客户端类型不出适配层。</p>
 */
public final class SmtpClientFactory {

    /** 实例级配置键（不含 {@code email.} 前缀与实例名前缀）。 */
    public static final String KEY_SMTP_SERVER = "smtp-server";
    /** 实例级配置键。 */
    public static final String KEY_PORT = "port";
    /** 实例级配置键。 */
    public static final String KEY_FROM_ADDRESS = "from-address";
    /** 实例级配置键。 */
    public static final String KEY_USERNAME = "username";
    /** 实例级配置键。 */
    public static final String KEY_PASSWORD = "password";
    /** 实例级配置键。 */
    public static final String KEY_IS_SSL = "is-ssl";
    /** 实例级配置键。 */
    public static final String KEY_IS_AUTH = "is-auth";
    /** 实例级配置键。 */
    public static final String KEY_NICK_NAME = "nick-name";
    /** 实例级配置键。 */
    public static final String KEY_RETRY_INTERVAL = "retry-interval";
    /** 实例级配置键。 */
    public static final String KEY_MAX_RETRIES = "max-retries";

    /** 布尔项缺失时的默认值。 */
    public static final String DEFAULT_TRUE = "true";
    /** 重试间隔（秒）缺失时的默认值。 */
    public static final int DEFAULT_RETRY_INTERVAL = 5;
    /** 重试次数缺失时的默认值（关闭重试）。 */
    public static final int DEFAULT_MAX_RETRIES = 0;

    private static final Set<String> OPTION_KEYS = Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(
            KEY_SMTP_SERVER, KEY_PORT, KEY_FROM_ADDRESS, KEY_USERNAME, KEY_PASSWORD,
            KEY_IS_SSL, KEY_IS_AUTH, KEY_NICK_NAME, KEY_RETRY_INTERVAL, KEY_MAX_RETRIES)));

    private static final Function<org.dromara.email.comm.config.MailSmtpConfig,
            org.dromara.email.api.MailClient> DEFAULT_FACTORY =
            new Function<org.dromara.email.comm.config.MailSmtpConfig, org.dromara.email.api.MailClient>() {
                @Override
                public org.dromara.email.api.MailClient apply(org.dromara.email.comm.config.MailSmtpConfig config) {
                    try {
                        return org.dromara.email.core.service.MailBuild.build(config);
                    } catch (javax.mail.MessagingException e) {
                        throw new org.dromara.email.comm.errors.MailException(e);
                    }
                }
            };

    private static volatile Function<org.dromara.email.comm.config.MailSmtpConfig,
            org.dromara.email.api.MailClient> clientFactory = DEFAULT_FACTORY;

    private SmtpClientFactory() {
    }

    /**
     * 替换客户端构建函数；传 {@code null} 恢复默认真实构建。
     *
     * @param factory 构建函数（包级注入点，仅同包测试 / 反射桥接调用）
     */
    static void setClientFactory(Function<org.dromara.email.comm.config.MailSmtpConfig,
            org.dromara.email.api.MailClient> factory) {
        clientFactory = factory == null ? DEFAULT_FACTORY : factory;
    }

    /**
     * @return 全部 kebab-case 配置键（不可变，保持字段顺序）
     */
    public static Set<String> optionKeys() {
        return OPTION_KEYS;
    }

    /**
     * 按通道配置项构建该通道的发送客户端。
     *
     * @param channelName 通道标识
     * @param options     原始配置项（kebab-case 键名到值；未知键忽略；缺省键按默认值填充）
     * @return 该通道的模块发送客户端
     * @throws MailException 整数配置项格式非法、客户端构建失败
     */
    public static MailClient create(String channelName, Map<String, String> options) {
        Map<String, String> values = options == null
                ? Collections.<String, String>emptyMap() : options;
        org.dromara.email.comm.config.MailSmtpConfig config =
                org.dromara.email.comm.config.MailSmtpConfig.builder()
                        .smtpServer(values.get(KEY_SMTP_SERVER))
                        .port(values.get(KEY_PORT))
                        .fromAddress(values.get(KEY_FROM_ADDRESS))
                        .username(values.get(KEY_USERNAME))
                        .password(values.get(KEY_PASSWORD))
                        .nickName(values.get(KEY_NICK_NAME))
                        .isSSL(valueOrDefault(values.get(KEY_IS_SSL), DEFAULT_TRUE))
                        .isAuth(valueOrDefault(values.get(KEY_IS_AUTH), DEFAULT_TRUE))
                        .retryInterval(intValue(values, KEY_RETRY_INTERVAL, DEFAULT_RETRY_INTERVAL))
                        .maxRetries(intValue(values, KEY_MAX_RETRIES, DEFAULT_MAX_RETRIES))
                        .build();
        org.dromara.email.api.MailClient delegate;
        try {
            delegate = clientFactory.apply(config);
        } catch (RuntimeException e) {
            throw MailErrors.buildClientFailed(channelName, rootCause(e));
        }
        return new SmtpMailSender(channelName, delegate);
    }

    private static String valueOrDefault(String value, String defaultValue) {
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }

    private static int intValue(Map<String, String> values, String key, int defaultValue) {
        String raw = values.get(key);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            // 装配期已在配置解析层校验并报出完整键名；此处为二次防线
            throw MailErrors.invalidInteger(key, raw);
        }
    }

    private static Throwable rootCause(RuntimeException cause) {
        Throwable current = cause.getCause();
        return current == null ? cause : current;
    }
}
