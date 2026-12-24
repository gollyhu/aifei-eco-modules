/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 一组支付宝验签凭据：类型 + 凭据文本 + 公钥文本 + 证书序列号。
 *
 * <p>证书序列号与公钥提取只在本类发生，使用纯 JDK 解析 X.509 证书：
 * 序列号 = {@code MD5(issuerX500Principal.getName() + serialNumber)} 补足 32 位小写 hex；
 * 公钥 = {@code Base64(cert.getPublicKey().getEncoded())}，与开放平台 SDK 的证书口径一致。</p>
 */
public final class AlipayVerifyKey {

    /**
     * 凭据类型。
     */
    public enum Type {

        /**
         * 普通公钥模式：凭据文本即支付宝公钥。
         */
        KEY,

        /**
         * 公钥证书模式：凭据文本是支付宝公钥证书，需先取公钥与序列号。
         */
        CERT
    }

    /**
     * 证书序列号的合法形态：32 位小写 hex。
     */
    private static final Pattern CERT_SN_PATTERN = Pattern.compile("[0-9a-f]{32}");

    /**
     * 凭据类型配置值：证书。
     */
    private static final String TYPE_TEXT_CERT = "cert";

    /**
     * 凭据类型配置值：公钥。
     */
    private static final String TYPE_TEXT_KEY = "key";

    /**
     * 凭据取值键后缀。
     */
    private static final String SUFFIX_VALUE = ".value";

    /**
     * 凭据类型键后缀。
     */
    private static final String SUFFIX_TYPE = ".type";

    /**
     * 证书序列号键后缀。
     */
    private static final String SUFFIX_CERT_SN = ".cert-sn";

    private final Type type;

    private final String content;

    private final String publicKeyText;

    private final String certSn;

    private AlipayVerifyKey(Type type, String content, String publicKeyText, String certSn) {
        this.type = type;
        this.content = content;
        this.publicKeyText = publicKeyText;
        this.certSn = certSn;
    }

    /**
     * 构造凭据：读取凭据文本，证书类型额外计算序列号并提取公钥。
     *
     * @param baseKey    凭据配置键前缀（如 {@code pay.<name>.verify.<n>}）
     * @param typeText   类型配置值 {@code cert} / {@code key}
     * @param rawValue   凭据原始配置值（内联 PEM 或 {@code @file:} 路径）
     * @param certSnText 显式配置的证书序列号，可为 {@code null}
     * @return 验签凭据
     * @throws cn.hg.aifei.ijpay.IjpayException 类型非法、凭据读取失败、证书不可解析、序列号非法或与证书不一致
     */
    public static AlipayVerifyKey of(String baseKey, String typeText, String rawValue, String certSnText) {
        Type type = typeOf(baseKey, typeText);
        String content = IjpayResource.read(baseKey + SUFFIX_VALUE, rawValue);
        if (type == Type.KEY) {
            return new AlipayVerifyKey(type, content, content, null);
        }
        X509Certificate certificate = parseCertificate(baseKey, content);
        String computed = certSn(certificate);
        String declared = certSnText == null ? null : certSnText.trim().toLowerCase(Locale.ROOT);
        if (declared != null && !declared.isEmpty()) {
            verifyDeclaredCertSn(baseKey + SUFFIX_CERT_SN, declared, computed);
        }
        String publicKey = Base64.getEncoder().encodeToString(certificate.getPublicKey().getEncoded());
        return new AlipayVerifyKey(type, content, publicKey, computed);
    }

    /**
     * @return 凭据类型
     */
    public Type type() {
        return type;
    }

    /**
     * @return 验签用公钥文本：{@code KEY} 类型即凭据本身，{@code CERT} 类型为从证书提取的 Base64 公钥
     */
    public String publicKeyText() {
        return publicKeyText;
    }

    /**
     * @return 证书序列号；{@code KEY} 类型为 {@code null}
     */
    public String certSn() {
        return certSn;
    }

    /**
     * @return 凭据原始文本（{@code CERT} 类型为证书内容）
     */
    public String content() {
        return content;
    }

    /**
     * 解析类型配置值。
     *
     * @param baseKey  凭据配置键前缀
     * @param typeText 类型配置值
     * @return 凭据类型
     */
    private static Type typeOf(String baseKey, String typeText) {
        String text = typeText == null ? "" : typeText.trim();
        if (TYPE_TEXT_CERT.equalsIgnoreCase(text)) {
            return Type.CERT;
        }
        if (TYPE_TEXT_KEY.equalsIgnoreCase(text)) {
            return Type.KEY;
        }
        throw IjpayErrors.invalidConfig(baseKey + SUFFIX_TYPE, text,
                "合法值为 " + TYPE_TEXT_CERT + " / " + TYPE_TEXT_KEY);
    }

    /**
     * 用 JDK 证书工厂解析 X.509 证书。
     *
     * @param baseKey 凭据配置键前缀
     * @param content 证书 PEM 文本
     * @return X.509 证书
     */
    private static X509Certificate parseCertificate(String baseKey, String content) {
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            Certificate certificate = factory.generateCertificate(
                    new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
            if (!(certificate instanceof X509Certificate)) {
                throw IjpayErrors.invalidConfig(baseKey + SUFFIX_VALUE, content, "证书不是 X.509 格式");
            }
            return (X509Certificate) certificate;
        } catch (CertificateException e) {
            throw IjpayErrors.invalidConfig(baseKey + SUFFIX_VALUE, content, "证书解析失败");
        }
    }

    /**
     * 计算证书序列号：MD5(issuerX500Principal.getName() + serialNumber) 补足 32 位小写 hex。
     *
     * @param certificate X.509 证书
     * @return 32 位小写 hex 序列号
     */
    private static String certSn(X509Certificate certificate) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            String source = certificate.getIssuerX500Principal().getName() + certificate.getSerialNumber();
            byte[] hash = digest.digest(source.getBytes(StandardCharsets.UTF_8));
            String hex = new BigInteger(1, hash).toString(16);
            StringBuilder padded = new StringBuilder();
            for (int i = hex.length(); i < 32; i++) {
                padded.append('0');
            }
            return padded.append(hex).toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前运行环境不支持 MD5", e);
        }
    }

    /**
     * 校验显式配置的证书序列号：形态必须为 32 位 hex，且必须与证书实际序列号一致。
     *
     * @param certSnKey 证书序列号键名
     * @param declared  显式配置值（已转小写）
     * @param computed  实际计算值
     */
    private static void verifyDeclaredCertSn(String certSnKey, String declared, String computed) {
        if (!CERT_SN_PATTERN.matcher(declared).matches()) {
            throw IjpayErrors.invalidConfig(certSnKey, declared, "证书序列号必须为 32 位 hex");
        }
        if (computed == null || !declared.equalsIgnoreCase(computed)) {
            throw IjpayErrors.certSnMismatch(certSnKey);
        }
    }
}
