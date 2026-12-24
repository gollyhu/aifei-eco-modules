/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import cn.hg.aifei.pay.PayException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * 通道配置解析：从 {@code pay.<name>.type} 推导通道列表，并校验类型白名单与必填键。
 */
public final class PayChannelConfigLoader {

    private static final String PREFIX = PayConfig.CHANNEL_PREFIX;
    private static final String TYPE_SUFFIX = ".type";
    private static final String DEFAULT_CHANNEL_KEY = "pay.default-channel";
    private static final String MERCHANT_KEY = PayConfig.KEY_DEFAULT_MERCHANT_ID;

    private PayChannelConfigLoader() {
    }

    /**
     * 解析全部通道：类型必须在白名单内，{@code default-merchant-id} 与该类型的必填键必须非空。
     *
     * @param properties 配置源
     * @return 通道摘要列表
     */
    public static List<ChannelSpec> load(Properties properties) {
        if (properties == null) {
            throw new PayException("支付配置源不能为 null");
        }
        List<ChannelSpec> specs = new ArrayList<ChannelSpec>();
        for (String name : channelNames(properties)) {
            String typeKey = PREFIX + name + TYPE_SUFFIX;
            String type = PayTypes.requireSupported(typeKey, properties.getProperty(typeKey));
            String merchantId = required(properties, PREFIX + name + "." + MERCHANT_KEY);
            for (String required : PayTypes.requiredKeys(type)) {
                if (!MERCHANT_KEY.equals(required)) {
                    required(properties, PREFIX + name + "." + required);
                }
            }
            specs.add(new ChannelSpec(name, type, merchantId));
        }
        if (specs.isEmpty()) {
            throw new PayException("支付配置缺失：pay.<name>.type");
        }
        return Collections.unmodifiableList(specs);
    }

    /**
     * 确定默认通道：显式 {@code pay.default-channel} 必须指向已声明通道；只声明一个通道时可省略。
     *
     * @param properties 配置源
     * @param specs      已解析通道
     * @return 默认通道名
     */
    public static String defaultChannel(Properties properties, List<ChannelSpec> specs) {
        String declared = properties.getProperty(DEFAULT_CHANNEL_KEY);
        if (declared != null && !declared.trim().isEmpty()) {
            for (ChannelSpec spec : specs) {
                if (spec.name().equals(declared.trim())) {
                    return declared.trim();
                }
            }
            throw new PayException("支付默认通道未登记：" + declared);
        }
        if (specs.size() == 1) {
            return specs.get(0).name();
        }
        throw new PayException("支付配置缺失：" + DEFAULT_CHANNEL_KEY);
    }

    /**
     * 取必填配置值。
     *
     * @param properties 配置源
     * @param key        键名
     * @return 去首尾空白的值
     */
    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            throw new PayException("支付配置缺失：" + key);
        }
        return value.trim();
    }

    /**
     * 收集已声明的通道名（按字典序，{@code <name>} 不含点号）。
     *
     * @param properties 配置源
     * @return 通道名集合
     */
    private static Set<String> channelNames(Properties properties) {
        Set<String> names = new TreeSet<String>();
        for (String key : properties.stringPropertyNames()) {
            if (!key.startsWith(PREFIX) || !key.endsWith(TYPE_SUFFIX)) {
                continue;
            }
            String name = key.substring(PREFIX.length(), key.length() - TYPE_SUFFIX.length());
            if (!name.isEmpty() && name.indexOf('.') < 0 && !name.trim().isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }

    /**
     * 单个通道的配置摘要。
     */
    public static final class ChannelSpec {

        private final String name;
        private final String type;
        private final String merchantId;

        /**
         * @param name       通道名
         * @param type       通道类型
         * @param merchantId 通道默认商户 / 应用标识
         */
        ChannelSpec(String name, String type, String merchantId) {
            this.name = name;
            this.type = type;
            this.merchantId = merchantId;
        }

        /**
         * @return 通道名
         */
        public String name() {
            return name;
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
    }
}
