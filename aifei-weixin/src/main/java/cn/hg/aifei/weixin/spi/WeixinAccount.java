/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.spi;

import java.util.Objects;

/**
 * 公众号账号凭据（不可变值对象）。
 *
 * <p>明文模式只使用 appId/secret/token；安全模式额外使用 43 字符 EncodingAESKey。
 */
public class WeixinAccount {

    private final String appId;
    private final String secret;
    private final String token;
    private final String encodingAESKey;

    private WeixinAccount(String appId, String secret, String token, String encodingAESKey) {
        this.appId = appId;
        this.secret = secret;
        this.token = token;
        this.encodingAESKey = encodingAESKey;
    }

    /**
     * fail-fast 构造：appId/token 非空；encodingAESKey 为 null/空（明文模式）或 43 字符（安全模式）
     */
    public static WeixinAccount of(String appId, String secret, String token, String encodingAESKey) {
        requireNotBlank(appId, "appId");
        requireNotBlank(token, "token");

        String normalizedEncodingAESKey = isBlank(encodingAESKey) ? null : encodingAESKey.trim();
        if (normalizedEncodingAESKey != null && normalizedEncodingAESKey.length() != 43) {
            throw new IllegalArgumentException("encodingAESKey 必须为 43 字符（明文模式请传 null）");
        }

        return new WeixinAccount(appId.trim(), secret, token.trim(), normalizedEncodingAESKey);
    }

    private static void requireNotBlank(String value, String name) {
        if (isBlank(value)) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * encodingAESKey 非空即为安全模式（消息加密）
     */
    public boolean isSafeMode() {
        return encodingAESKey != null;
    }

    /**
     * @return 公众号 appId（构造时已 trim）
     */
    public String getAppId() {
        return appId;
    }

    /**
     * @return 公众号 secret（凭据，禁止写入日志）
     */
    public String getSecret() {
        return secret;
    }

    /**
     * @return 用于验签的 token（构造时已 trim）
     */
    public String getToken() {
        return token;
    }

    /**
     * @return 43 字符 EncodingAESKey；明文模式为 {@code null}
     */
    public String getEncodingAESKey() {
        return encodingAESKey;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WeixinAccount)) {
            return false;
        }
        WeixinAccount that = (WeixinAccount) o;
        return appId.equals(that.appId)
                && Objects.equals(secret, that.secret)
                && token.equals(that.token)
                && Objects.equals(encodingAESKey, that.encodingAESKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(appId, secret, token, encodingAESKey);
    }

    @Override
    public String toString() {
        // 刻意只输出 appId 与 safeMode；secret / token / encodingAESKey 属凭据，禁止加入 toString 以免随日志泄露。
        return "WeixinAccount{appId=" + appId + ", safeMode=" + isSafeMode() + "}";
    }
}
