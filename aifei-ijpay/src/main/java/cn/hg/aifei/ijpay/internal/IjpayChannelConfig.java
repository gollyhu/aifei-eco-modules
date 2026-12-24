/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单个非支付宝通道的不可变配置快照：装配期一次性建成，调用期只读。
 *
 * <p>键为去掉 {@code pay.<name>.} 前缀后的相对键名；凭据类键的 {@code @file:} 引用已在解析期展开为文本内容。</p>
 */
public final class IjpayChannelConfig {

    private final String channelName;

    private final String type;

    private final String merchantId;

    private final Map<String, String> values;

    /**
     * 由配置解析器构造。
     *
     * @param channelName 通道名
     * @param type        通道类型
     * @param merchantId  通道默认商户 / 应用标识
     * @param values      相对键配置
     */
    IjpayChannelConfig(String channelName, String type, String merchantId, Map<String, String> values) {
        this.channelName = channelName;
        this.type = type;
        this.merchantId = merchantId;
        Map<String, String> source = values == null ? Collections.<String, String>emptyMap() : values;
        this.values = Collections.unmodifiableMap(new LinkedHashMap<String, String>(source));
    }

    /**
     * @return 通道名
     */
    public String channelName() {
        return channelName;
    }

    /**
     * @return 通道类型
     */
    public String type() {
        return type;
    }

    /**
     * @return 通道默认商户 / 应用标识
     */
    public String merchantId() {
        return merchantId;
    }

    /**
     * 取相对键配置值，缺失或空白返回 {@code null}。
     *
     * @param key 相对键名
     * @return 配置值；缺失或空白时为 {@code null}
     */
    public String value(String key) {
        String value = values.get(key);
        return value == null || value.trim().isEmpty() ? null : value;
    }

    /**
     * 取相对键配置值，缺失时回落默认值。
     *
     * @param key          相对键名
     * @param defaultValue 默认值
     * @return 配置值或默认值
     */
    public String value(String key, String defaultValue) {
        String value = value(key);
        return value == null ? defaultValue : value;
    }

    /**
     * 取必填配置值。
     *
     * @param key 相对键名
     * @return 配置值
     * @throws cn.hg.aifei.ijpay.IjpayException 键缺失或空白，消息含完整键名
     */
    public String require(String key) {
        String value = value(key);
        if (value == null) {
            throw IjpayErrors.missingConfig(IjpayConfig.CHANNEL_PREFIX + channelName + "." + key);
        }
        return value;
    }
}
