/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeMap;

/**
 * 支付宝通道（{@code alipay3} / {@code alipay2} 共用键集）的配置解析、校验与候选验签凭据选择的唯一定义点。
 *
 * <p>解析是装配期的一次性动作，产物为不可变快照；任一校验失败立即抛
 * {@link cn.hg.aifei.ijpay.IjpayException}。凭据字段存的是读取后的文本内容（{@code @file:} 已在解析期展开）。</p>
 */
public final class AlipayChannelConfig {

    /**
     * 签名方式配置值：公钥证书模式。
     */
    public static final String SIGN_MODE_CERT = "cert";

    /**
     * 签名方式配置值：普通公钥模式。
     */
    public static final String SIGN_MODE_KEY = "key";

    /**
     * 默认签名方式：公钥证书模式。
     */
    public static final String DEFAULT_SIGN_MODE = SIGN_MODE_CERT;

    /**
     * 默认字符集（内核仅支持 UTF-8）。
     */
    public static final String DEFAULT_CHARSET = "UTF-8";

    /**
     * 默认签名类型（内核仅支持 RSA2）。
     */
    public static final String DEFAULT_SIGN_TYPE = "RSA2";

    /**
     * 网关 scheme 的合法值（沙箱与生产官方网关均为 https）。
     */
    private static final String SCHEME_HTTPS = "https";

    private static final String SUFFIX_ENV = "env";
    private static final String SUFFIX_GATEWAY_URL = "gateway-url";
    private static final String SUFFIX_SIGN_MODE = "sign-mode";
    private static final String SUFFIX_PRIVATE_KEY = "private-key";
    private static final String SUFFIX_APP_CERT = "app-cert";
    private static final String SUFFIX_ROOT_CERT = "root-cert";
    private static final String SUFFIX_CHARSET = "charset";
    private static final String SUFFIX_SIGN_TYPE = "sign-type";
    private static final String SUFFIX_VERIFY = "verify.";
    private static final String SUFFIX_VERIFY_TYPE = ".type";
    private static final String SUFFIX_VERIFY_VALUE = ".value";
    private static final String SUFFIX_VERIFY_CERT_SN = ".cert-sn";

    private final String channelName;
    private final String type;
    private final String appId;
    private final String env;
    private final String gatewayUrl;
    private final String signMode;
    private final String privateKey;
    private final String appCert;
    private final String rootCert;
    private final String charset;
    private final String signType;
    private final int connectTimeout;
    private final int readTimeout;
    private final List<AlipayVerifyKey> verifyKeys;

    private AlipayChannelConfig(String channelName, String type, String appId, String env, String gatewayUrl,
                                String signMode, String privateKey, String appCert, String rootCert,
                                String charset, String signType, int connectTimeout, int readTimeout,
                                List<AlipayVerifyKey> verifyKeys) {
        this.channelName = channelName;
        this.type = type;
        this.appId = appId;
        this.env = env;
        this.gatewayUrl = gatewayUrl;
        this.signMode = signMode;
        this.privateKey = privateKey;
        this.appCert = appCert;
        this.rootCert = rootCert;
        this.charset = charset;
        this.signType = signType;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.verifyKeys = Collections.unmodifiableList(new ArrayList<AlipayVerifyKey>(verifyKeys));
    }

    /**
     * 解析并校验单通道支付宝配置。
     *
     * @param properties  配置源
     * @param global      全局配置（提供连接 / 读取超时）
     * @param channelName 通道名（键前缀 {@code pay.<channelName>.}）
     * @param type        通道类型 {@code alipay3} / {@code alipay2}
     * @param merchantId  通道应用标识（{@code pay.<channelName>.default-merchant-id}）
     * @return 配置快照
     * @throws cn.hg.aifei.ijpay.IjpayException 配置缺失或非法
     */
    public static AlipayChannelConfig parse(Properties properties, IjpayConfig global, String channelName,
                                            String type, String merchantId) {
        if (properties == null) {
            throw IjpayErrors.nullSource();
        }
        if (global == null) {
            throw new IllegalArgumentException("global 不能为 null");
        }
        String name = channelName == null ? "" : channelName.trim();
        String prefix = IjpayConfig.CHANNEL_PREFIX + name + ".";
        if (IjpayConfig.isBlank(merchantId)) {
            throw IjpayErrors.missingConfig(prefix + IjpayConfig.KEY_DEFAULT_MERCHANT_ID);
        }
        String env = env(properties, prefix);
        String gatewayUrl = gatewayUrl(properties, prefix, env);
        String signMode = signMode(properties, prefix);
        String privateKey = IjpayResource.read(prefix + SUFFIX_PRIVATE_KEY,
                IjpayConfig.optional(properties, prefix + SUFFIX_PRIVATE_KEY));
        boolean certMode = SIGN_MODE_CERT.equals(signMode);
        String appCert = certMode
                ? IjpayResource.read(prefix + SUFFIX_APP_CERT, IjpayConfig.optional(properties, prefix + SUFFIX_APP_CERT))
                : null;
        String rootCert = certMode
                ? IjpayResource.read(prefix + SUFFIX_ROOT_CERT,
                        IjpayConfig.optional(properties, prefix + SUFFIX_ROOT_CERT))
                : null;
        String charset = charset(properties, prefix);
        String signType = signType(properties, prefix);
        List<AlipayVerifyKey> verifyKeys = verifyKeys(properties, prefix);
        return new AlipayChannelConfig(name, type, merchantId.trim(), env, gatewayUrl, signMode, privateKey,
                appCert, rootCert, charset, signType, global.connectTimeout(), global.readTimeout(), verifyKeys);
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
     * @return 应用标识（即通道 {@code default-merchant-id}，用作 {@code appId}）
     */
    public String appId() {
        return appId;
    }

    /**
     * @return 环境标签 {@code sandbox} / {@code production}
     */
    public String env() {
        return env;
    }

    /**
     * @return 网关地址
     */
    public String gatewayUrl() {
        return gatewayUrl;
    }

    /**
     * @return 签名方式 {@code cert} / {@code key}
     */
    public String signMode() {
        return signMode;
    }

    /**
     * @return 是否为公钥证书模式
     */
    public boolean certMode() {
        return SIGN_MODE_CERT.equals(signMode);
    }

    /**
     * @return 应用私钥内容
     */
    public String privateKey() {
        return privateKey;
    }

    /**
     * @return 应用公钥证书内容；{@code key} 模式下为 {@code null}
     */
    public String appCert() {
        return appCert;
    }

    /**
     * @return 支付宝根证书内容；{@code key} 模式下为 {@code null}
     */
    public String rootCert() {
        return rootCert;
    }

    /**
     * @return 字符集
     */
    public String charset() {
        return charset;
    }

    /**
     * @return 签名类型
     */
    public String signType() {
        return signType;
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
     * @return 有序验签凭据列表（轮换期新旧并存）
     */
    public List<AlipayVerifyKey> verifyKeys() {
        return verifyKeys;
    }

    /**
     * @return 是否配置了至少一组 {@code cert} 类型验签凭据
     */
    public boolean hasCertVerifyKey() {
        for (AlipayVerifyKey key : verifyKeys) {
            if (key.type() == AlipayVerifyKey.Type.CERT) {
                return true;
            }
        }
        return false;
    }

    /**
     * 选出本次报文要尝试的验签凭据。
     *
     * <p>证书类凭据的选取规则：报文带 {@code alipay_cert_sn} 时只保留序列号相等者，无匹配即整体失败；
     * 报文未带序列号时仅当只有一张证书可直接使用，多张证书不猜测；{@code key} 类凭据始终可用。</p>
     *
     * @param certSnText 报文中的证书序列号，可为 {@code null}
     * @return 待尝试的凭据列表（空表示无法确定或不匹配）
     */
    public List<AlipayVerifyKey> candidates(String certSnText) {
        List<AlipayVerifyKey> plainKeys = new ArrayList<AlipayVerifyKey>();
        List<AlipayVerifyKey> certKeys = new ArrayList<AlipayVerifyKey>();
        for (AlipayVerifyKey key : verifyKeys) {
            if (key.type() == AlipayVerifyKey.Type.CERT) {
                certKeys.add(key);
            } else {
                plainKeys.add(key);
            }
        }
        if (certKeys.isEmpty()) {
            return plainKeys;
        }
        String certSn = certSnText == null ? "" : certSnText.trim();
        if (certSn.isEmpty()) {
            if (certKeys.size() == 1) {
                plainKeys.add(certKeys.get(0));
            }
            return plainKeys;
        }
        boolean matched = false;
        for (AlipayVerifyKey certKey : certKeys) {
            if (certSn.equalsIgnoreCase(certKey.certSn())) {
                plainKeys.add(certKey);
                matched = true;
            }
        }
        return matched ? plainKeys : new ArrayList<AlipayVerifyKey>();
    }

    /**
     * 取第一张证书类型凭据的证书内容，用于证书模式下单时注入 SDK。
     *
     * @return 证书内容
     * @throws cn.hg.aifei.ijpay.IjpayException 证书模式未配置 {@code cert} 类型验签凭据
     */
    public String firstCertContent() {
        for (AlipayVerifyKey key : verifyKeys) {
            if (key.type() == AlipayVerifyKey.Type.CERT) {
                return key.content();
            }
        }
        throw IjpayErrors.invalidConfig(prefix() + SUFFIX_VERIFY + "0" + SUFFIX_VERIFY_TYPE, SIGN_MODE_CERT,
                "证书模式要求至少配置一组 cert 类型的验签凭据");
    }

    /**
     * 取第一组公钥类型凭据的公钥文本，用于普通公钥模式下单时注入 SDK。
     *
     * @return 支付宝公钥文本
     * @throws cn.hg.aifei.ijpay.IjpayException 公钥模式未配置 {@code key} 类型验签凭据
     */
    public String firstKeyPublicKey() {
        for (AlipayVerifyKey key : verifyKeys) {
            if (key.type() == AlipayVerifyKey.Type.KEY) {
                return key.publicKeyText();
            }
        }
        throw IjpayErrors.invalidConfig(prefix() + SUFFIX_VERIFY + "0" + SUFFIX_VERIFY_TYPE, SIGN_MODE_KEY,
                "公钥模式要求至少配置一组 key 类型的验签凭据");
    }

    /**
     * 通道键前缀。
     *
     * @return {@code pay.<name>.}
     */
    private String prefix() {
        return IjpayConfig.CHANNEL_PREFIX + channelName + ".";
    }

    /**
     * 解析并校验环境标签。
     *
     * @param properties 配置源
     * @param prefix     通道键前缀
     * @return 归一化后的环境标签
     */
    private static String env(Properties properties, String prefix) {
        String key = prefix + SUFFIX_ENV;
        String env = IjpayConfig.optional(properties, key);
        if (IjpayConfig.isBlank(env)) {
            throw IjpayErrors.missingConfig(key);
        }
        if (IjpayConfig.ENV_SANDBOX.equalsIgnoreCase(env)) {
            return IjpayConfig.ENV_SANDBOX;
        }
        if (IjpayConfig.ENV_PRODUCTION.equalsIgnoreCase(env)) {
            return IjpayConfig.ENV_PRODUCTION;
        }
        throw IjpayErrors.invalidConfig(key, env, "合法值为 " + IjpayConfig.ENV_SANDBOX + " / "
                + IjpayConfig.ENV_PRODUCTION);
    }

    /**
     * 解析并校验网关：缺省取环境对应官方网关；显式配置时 scheme 与 host 必须与环境一致。
     *
     * @param properties 配置源
     * @param prefix     通道键前缀
     * @param env        环境标签
     * @return 网关地址
     */
    private static String gatewayUrl(Properties properties, String prefix, String env) {
        String official = IjpayGateways.of(env);
        String key = prefix + SUFFIX_GATEWAY_URL;
        String configured = IjpayConfig.optional(properties, key);
        if (IjpayConfig.isBlank(configured)) {
            return official;
        }
        URI uri;
        try {
            uri = new URI(configured);
        } catch (URISyntaxException e) {
            throw IjpayErrors.invalidConfig(key, configured, "不是合法的 URL");
        }
        if (!SCHEME_HTTPS.equalsIgnoreCase(uri.getScheme())) {
            throw IjpayErrors.invalidConfig(key, configured, "scheme 必须为 " + SCHEME_HTTPS);
        }
        String expectedHost = hostOf(official);
        String actualHost = uri.getHost() == null ? "" : uri.getHost();
        if (!actualHost.equalsIgnoreCase(expectedHost)) {
            throw IjpayErrors.invalidConfig(key, configured, "host 必须与环境 " + env + " 对应的官方网关一致（期望 "
                    + expectedHost + "）");
        }
        return configured;
    }

    /**
     * 解析并校验签名方式。
     *
     * @param properties 配置源
     * @param prefix     通道键前缀
     * @return 归一化后的签名方式
     */
    private static String signMode(Properties properties, String prefix) {
        String key = prefix + SUFFIX_SIGN_MODE;
        String signMode = IjpayConfig.text(properties, key, DEFAULT_SIGN_MODE).toLowerCase(Locale.ROOT);
        if (SIGN_MODE_CERT.equals(signMode) || SIGN_MODE_KEY.equals(signMode)) {
            return signMode;
        }
        throw IjpayErrors.invalidConfig(key, signMode, "合法值为 " + SIGN_MODE_CERT + " / " + SIGN_MODE_KEY);
    }

    /**
     * 解析并校验字符集（内核仅支持 UTF-8）。
     *
     * @param properties 配置源
     * @param prefix     通道键前缀
     * @return 归一化后的字符集
     */
    private static String charset(Properties properties, String prefix) {
        String key = prefix + SUFFIX_CHARSET;
        String charset = IjpayConfig.text(properties, key, DEFAULT_CHARSET);
        if (!DEFAULT_CHARSET.equalsIgnoreCase(charset)) {
            throw IjpayErrors.invalidConfig(key, charset, "内核仅支持 " + DEFAULT_CHARSET);
        }
        return DEFAULT_CHARSET;
    }

    /**
     * 解析并校验签名类型（内核仅支持 RSA2）。
     *
     * @param properties 配置源
     * @param prefix     通道键前缀
     * @return 归一化后的签名类型
     */
    private static String signType(Properties properties, String prefix) {
        String key = prefix + SUFFIX_SIGN_TYPE;
        String signType = IjpayConfig.text(properties, key, DEFAULT_SIGN_TYPE).toUpperCase(Locale.ROOT);
        if (!DEFAULT_SIGN_TYPE.equals(signType)) {
            throw IjpayErrors.invalidConfig(key, signType, "内核仅支持 " + DEFAULT_SIGN_TYPE);
        }
        return DEFAULT_SIGN_TYPE;
    }

    /**
     * 解析有序验签凭据列表：序号必须从 0 起连续，类型与取值必须成对。
     *
     * @param properties 配置源
     * @param prefix     通道键前缀
     * @return 有序凭据列表
     */
    private static List<AlipayVerifyKey> verifyKeys(Properties properties, String prefix) {
        String verifyPrefix = prefix + SUFFIX_VERIFY;
        TreeMap<Integer, Boolean> indexes = new TreeMap<Integer, Boolean>();
        for (String name : properties.stringPropertyNames()) {
            if (!name.startsWith(verifyPrefix)) {
                continue;
            }
            String rest = name.substring(verifyPrefix.length());
            int dot = rest.indexOf('.');
            String indexText = dot < 0 ? rest : rest.substring(0, dot);
            indexes.put(verifyIndex(name, indexText), Boolean.TRUE);
        }
        if (indexes.isEmpty()) {
            throw IjpayErrors.missingConfig(verifyPrefix + "0" + SUFFIX_VERIFY_TYPE);
        }
        int expected = 0;
        for (Integer index : indexes.keySet()) {
            if (index != expected) {
                throw IjpayErrors.invalidConfig(verifyPrefix + expected + SUFFIX_VERIFY_TYPE, null,
                        "凭据序号必须从 0 起连续，缺少序号 " + expected);
            }
            expected++;
        }
        List<AlipayVerifyKey> keys = new ArrayList<AlipayVerifyKey>();
        for (Integer index : indexes.keySet()) {
            String base = verifyPrefix + index;
            String typeKey = base + SUFFIX_VERIFY_TYPE;
            String valueKey = base + SUFFIX_VERIFY_VALUE;
            String typeText = IjpayConfig.optional(properties, typeKey);
            String rawValue = IjpayConfig.optional(properties, valueKey);
            if (IjpayConfig.isBlank(typeText)) {
                throw IjpayErrors.missingConfig(typeKey);
            }
            if (IjpayConfig.isBlank(rawValue)) {
                throw IjpayErrors.missingConfig(valueKey);
            }
            keys.add(AlipayVerifyKey.of(base, typeText, rawValue,
                    IjpayConfig.optional(properties, base + SUFFIX_VERIFY_CERT_SN)));
        }
        return keys;
    }

    /**
     * 解析凭据序号。
     *
     * @param name      完整键名（用于异常消息）
     * @param indexText 序号文本
     * @return 序号
     */
    private static int verifyIndex(String name, String indexText) {
        try {
            int index = Integer.parseInt(indexText.trim());
            if (index < 0) {
                throw IjpayErrors.invalidConfig(name, indexText, "凭据序号必须为非负整数");
            }
            return index;
        } catch (NumberFormatException e) {
            throw IjpayErrors.invalidConfig(name, indexText, "凭据序号必须为非负整数");
        }
    }

    /**
     * 取 URL 的 host（小写）。
     *
     * @param url URL 文本
     * @return host；无法解析时为空串
     */
    private static String hostOf(String url) {
        try {
            String host = new URI(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (URISyntaxException e) {
            return "";
        }
    }
}
