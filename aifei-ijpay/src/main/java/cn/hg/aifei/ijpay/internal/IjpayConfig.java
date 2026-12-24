/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import java.util.Properties;

/**
 * 全局配置键（{@code pay.default-channel} / 超时 / 默认回调地址）的键名、默认值、解析与校验的唯一定义点。
 *
 * <p>解析是装配期的一次性动作，产物为不可变快照；任一校验失败立即抛
 * {@link cn.hg.aifei.ijpay.IjpayException}。</p>
 */
public final class IjpayConfig {

    /**
     * 全局键：默认通道。
     */
    public static final String KEY_DEFAULT_CHANNEL = "pay.default-channel";

    /**
     * 全局键：连接超时（毫秒）。
     */
    public static final String KEY_CONNECT_TIMEOUT = "pay.connect-timeout";

    /**
     * 全局键：读取超时（毫秒）。
     */
    public static final String KEY_READ_TIMEOUT = "pay.read-timeout";

    /**
     * 全局键：默认异步回调地址。
     */
    public static final String KEY_NOTIFY_URL = "pay.notify-url";

    /**
     * 全局键：默认同步跳转地址。
     */
    public static final String KEY_RETURN_URL = "pay.return-url";

    /**
     * 通道键前缀。
     */
    public static final String CHANNEL_PREFIX = "pay.";

    /**
     * 通道通用键后缀：通道类型。
     */
    public static final String KEY_TYPE = "type";

    /**
     * 通道通用键后缀：通道默认商户 / 应用标识。
     */
    public static final String KEY_DEFAULT_MERCHANT_ID = "default-merchant-id";

    /**
     * 默认连接超时（毫秒）。
     */
    public static final String DEFAULT_CONNECT_TIMEOUT = "5000";

    /**
     * 默认读取超时（毫秒）。
     */
    public static final String DEFAULT_READ_TIMEOUT = "15000";

    /**
     * 环境标签：沙箱。
     */
    public static final String ENV_SANDBOX = "sandbox";

    /**
     * 环境标签：生产。
     */
    public static final String ENV_PRODUCTION = "production";

    private final int connectTimeout;

    private final int readTimeout;

    private final String notifyUrl;

    private final String returnUrl;

    private IjpayConfig(int connectTimeout, int readTimeout, String notifyUrl, String returnUrl) {
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.notifyUrl = notifyUrl;
        this.returnUrl = returnUrl;
    }

    /**
     * 解析并校验全局配置键。
     *
     * @param properties 配置源
     * @return 全局配置快照
     * @throws cn.hg.aifei.ijpay.IjpayException 配置源为 {@code null} 或超时不是正整数
     */
    public static IjpayConfig parse(Properties properties) {
        if (properties == null) {
            throw IjpayErrors.nullSource();
        }
        int connectTimeout = positiveInt(KEY_CONNECT_TIMEOUT,
                text(properties, KEY_CONNECT_TIMEOUT, DEFAULT_CONNECT_TIMEOUT));
        int readTimeout = positiveInt(KEY_READ_TIMEOUT,
                text(properties, KEY_READ_TIMEOUT, DEFAULT_READ_TIMEOUT));
        return new IjpayConfig(connectTimeout, readTimeout, url(properties, KEY_NOTIFY_URL),
                url(properties, KEY_RETURN_URL));
    }

    /**
     * @return 连接超时（毫秒）
     */
    public int connectTimeout() {
        return connectTimeout;
    }

    /**
     * @return 读取超时（毫秒）
     */
    public int readTimeout() {
        return readTimeout;
    }

    /**
     * @return 全局默认异步回调地址；未配置时为空串
     */
    public String notifyUrl() {
        return notifyUrl;
    }

    /**
     * @return 全局默认同步跳转地址；未配置时为空串
     */
    public String returnUrl() {
        return returnUrl;
    }

    /**
     * 判断字符串是否为空或仅含空白。
     *
     * @param value 字符串
     * @return 空 / 空白 / {@code null} 时 {@code true}
     */
    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * 取字符串配置值，空 / 空白时回落默认值。
     *
     * @param properties   配置源
     * @param key          键名
     * @param defaultValue 默认值
     * @return 配置值
     */
    static String text(Properties properties, String key, String defaultValue) {
        String value = optional(properties, key);
        return isBlank(value) ? defaultValue : value;
    }

    /**
     * 取可选字符串配置值。
     *
     * @param properties 配置源
     * @param key        键名
     * @return 去首尾空白的值；未配置时为 {@code null}
     */
    static String optional(Properties properties, String key) {
        String value = properties.getProperty(key);
        return value == null ? null : value.trim();
    }

    /**
     * 解析地址类全局键：未配置或空白时为空串。
     *
     * @param properties 配置源
     * @param key        键名
     * @return 去首尾空白的值；未配置时为空串
     */
    private static String url(Properties properties, String key) {
        String value = optional(properties, key);
        return isBlank(value) ? "" : value;
    }

    /**
     * 解析正整数配置值。
     *
     * @param key  键名
     * @param text 值文本
     * @return 正整数值
     */
    private static int positiveInt(String key, String text) {
        try {
            int value = Integer.parseInt(text);
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException e) {
            // 非数字与「不大于 0」同归为非法配置，统一在下方抛出
        }
        throw IjpayErrors.invalidConfig(key, text, "必须为正整数（毫秒）");
    }
}
