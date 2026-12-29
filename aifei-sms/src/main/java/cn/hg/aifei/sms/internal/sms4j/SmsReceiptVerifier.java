/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 回执验签唯一实现：阿里云状态报告回调的 HMAC-SHA1 验签，纯 JDK、常量时间比较。
 *
 * <p>sms4j 只覆盖出站发送、不提供入站回执验签，故本类是职责边界补充，不替换发送内核。
 * 验签只用 JDK 密码学 API，无第三方依赖，不存在「可选依赖缺失 → 验签恒 false」的失败模式。</p>
 */
public final class SmsReceiptVerifier {

    private static final String SIGNATURE_KEY = "signature";
    private static final String SIGNATURE_KEY_ALT = "Signature";
    private static final String ALGORITHM = "HmacSHA1";

    /**
     * 校验回调签名。
     *
     * @param params 回调参数（含 signature 字段）
     * @param secret 回执验签密钥（通道配置 {@code sms.<name>.secret-key}）
     * @return 验签是否通过；参数 / 密钥 / 签名缺失或算法异常均返回 {@code false}
     */
    public boolean verify(Map<String, String> params, String secret) {
        if (params == null || secret == null || secret.trim().isEmpty()) {
            return false;
        }
        String provided = params.get(SIGNATURE_KEY);
        if (provided == null) {
            provided = params.get(SIGNATURE_KEY_ALT);
        }
        if (provided == null || provided.trim().isEmpty()) {
            return false;
        }
        try {
            List<String> keys = new ArrayList<String>(params.keySet());
            keys.remove(SIGNATURE_KEY);
            keys.remove(SIGNATURE_KEY_ALT);
            Collections.sort(keys);
            StringBuilder canonical = new StringBuilder();
            for (String key : keys) {
                String value = params.get(key);
                canonical.append(key).append(value == null ? "" : value);
            }
            byte[] expected = base64HmacSha1(secret, canonical.toString());
            return MessageDigest.isEqual(expected, provided.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    /**
     * 计算 HMAC-SHA1 并返回标准 Base64 文本的 UTF-8 字节（与验签入参同口径比较）。
     *
     * @param secret HMAC 密钥
     * @param data   待签名规范串
     * @return 签名文本的 UTF-8 字节
     * @throws GeneralSecurityException 本机不支持 HmacSHA1 或密钥非法
     */
    private static byte[] base64HmacSha1(String secret, String data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(ALGORITHM);
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
        String base64 = Base64.getEncoder().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        return base64.getBytes(StandardCharsets.UTF_8);
    }
}
