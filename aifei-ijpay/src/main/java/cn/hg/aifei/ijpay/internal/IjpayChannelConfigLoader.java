/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.IjpayException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * 通道配置解析：从 {@code pay.<name>.type} 推导通道清单、确定默认通道，并把
 * {@code pay.<name>.*} 收拢为非支付宝通道的配置快照（含 {@code @file:} 展开与必填键校验）。
 */
public final class IjpayChannelConfigLoader {

    private static final String PREFIX = IjpayConfig.CHANNEL_PREFIX;

    private static final String TYPE_SUFFIX = "." + IjpayConfig.KEY_TYPE;

    private static final String MERCHANT_SUFFIX = "." + IjpayConfig.KEY_DEFAULT_MERCHANT_ID;

    private static final String KEY_ENV = "env";

    private static final Map<String, String[]> REQUIRED_KEYS;

    static {
        Map<String, String[]> required = new LinkedHashMap<String, String[]>();
        required.put(IjpayTypes.STRIPE, new String[]{"api-key", "webhook-secret"});
        required.put(IjpayTypes.PAYPAL, new String[]{"secret", "webhook-id", "webhook-cert"});
        required.put(IjpayTypes.QQ, new String[]{"partner-key"});
        required.put(IjpayTypes.JDPAY, new String[]{"rsa-public-key"});
        required.put(IjpayTypes.UNIONPAY, new String[]{"api-key"});
        required.put(IjpayTypes.FUIOU, new String[]{"mchnt-key"});
        required.put(IjpayTypes.XPAY, new String[]{"api-key"});
        REQUIRED_KEYS = Collections.unmodifiableMap(required);
    }

    private IjpayChannelConfigLoader() {
    }

    /**
     * 解析全部通道：类型必须在白名单内，{@code default-merchant-id} 必须非空。
     *
     * @param properties 配置源
     * @return 通道摘要列表（按通道名字典序）
     * @throws IjpayException 配置源为空、未声明任何通道、类型未登记或缺少 {@code default-merchant-id}
     */
    public static List<ChannelSpec> load(Properties properties) {
        if (properties == null) {
            throw IjpayErrors.nullSource();
        }
        List<ChannelSpec> specs = new ArrayList<ChannelSpec>();
        for (String name : channelNames(properties)) {
            String typeKey = PREFIX + name + TYPE_SUFFIX;
            String type = IjpayTypes.requireSupported(typeKey, properties.getProperty(typeKey));
            String merchantId = required(properties, PREFIX + name + MERCHANT_SUFFIX);
            specs.add(new ChannelSpec(name, type, merchantId));
        }
        if (specs.isEmpty()) {
            throw IjpayErrors.missingConfig(PREFIX + "<name>" + TYPE_SUFFIX);
        }
        return Collections.unmodifiableList(specs);
    }

    /**
     * 确定默认通道：显式 {@code pay.default-channel} 必须指向已声明通道；只声明一个通道时可省略。
     *
     * @param properties 配置源
     * @param specs      已解析通道
     * @return 默认通道名
     * @throws IjpayException 默认通道未登记或多通道未配置默认通道
     */
    public static String defaultChannel(Properties properties, List<ChannelSpec> specs) {
        String declared = properties.getProperty(IjpayConfig.KEY_DEFAULT_CHANNEL);
        if (!IjpayConfig.isBlank(declared)) {
            String name = declared.trim();
            for (ChannelSpec spec : specs) {
                if (spec.name().equals(name)) {
                    return name;
                }
            }
            throw IjpayErrors.defaultChannelUnknown(declared);
        }
        if (specs.size() == 1) {
            return specs.get(0).name();
        }
        throw IjpayErrors.missingConfig(IjpayConfig.KEY_DEFAULT_CHANNEL);
    }

    /**
     * 收拢单个非支付宝通道的配置快照：去掉 {@code type} / {@code default-merchant-id}，凭据类键展开
     * {@code @file:} 引用，并校验该类型的必填键与可选的 {@code env}。
     *
     * @param properties  配置源
     * @param channelName 通道名
     * @param type        通道类型
     * @param merchantId  通道默认商户 / 应用标识
     * @return 通道配置快照
     * @throws IjpayException 必填键缺失、凭据不可读或 {@code env} 非法
     */
    public static IjpayChannelConfig loadChannel(Properties properties, String channelName, String type,
                                                 String merchantId) {
        if (properties == null) {
            throw IjpayErrors.nullSource();
        }
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (IjpayTypes.WXPAY.equals(type)) {
            return new IjpayChannelConfig(channelName, type, merchantId, values);
        }
        String prefix = PREFIX + channelName + ".";
        for (String key : properties.stringPropertyNames()) {
            if (!key.startsWith(prefix)) {
                continue;
            }
            String suffix = key.substring(prefix.length());
            if (suffix.isEmpty() || IjpayConfig.KEY_TYPE.equals(suffix)
                    || IjpayConfig.KEY_DEFAULT_MERCHANT_ID.equals(suffix)) {
                continue;
            }
            String raw = properties.getProperty(key);
            if (IjpayMask.isCredential(suffix)) {
                values.put(suffix, IjpayResource.read(key, raw));
            } else {
                values.put(suffix, raw == null ? null : raw.trim());
            }
        }
        if (IjpayTypes.PAYPAL.equals(type)) {
            normalizePaypalEnv(prefix, values);
        }
        String[] required = REQUIRED_KEYS.get(type);
        if (required != null) {
            for (String key : required) {
                String value = values.get(key);
                if (IjpayConfig.isBlank(value)) {
                    throw IjpayErrors.missingConfig(prefix + key);
                }
            }
        }
        return new IjpayChannelConfig(channelName, type, merchantId, values);
    }

    /**
     * 校验并归一化 PayPal 的可选 {@code env} 键。
     *
     * @param prefix 通道键前缀
     * @param values 相对键映射
     */
    private static void normalizePaypalEnv(String prefix, Map<String, String> values) {
        String env = values.get(KEY_ENV);
        if (IjpayConfig.isBlank(env)) {
            values.remove(KEY_ENV);
            return;
        }
        String normalized = env.trim().toLowerCase(Locale.ROOT);
        if (!IjpayConfig.ENV_SANDBOX.equals(normalized) && !IjpayConfig.ENV_PRODUCTION.equals(normalized)) {
            throw IjpayErrors.invalidConfig(prefix + KEY_ENV, env, "合法值为 " + IjpayConfig.ENV_SANDBOX + " / "
                    + IjpayConfig.ENV_PRODUCTION);
        }
        values.put(KEY_ENV, normalized);
    }

    /**
     * 取必填配置值。
     *
     * @param properties 配置源
     * @param key        完整键名
     * @return 去首尾空白的值
     */
    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (IjpayConfig.isBlank(value)) {
            throw IjpayErrors.missingConfig(key);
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
