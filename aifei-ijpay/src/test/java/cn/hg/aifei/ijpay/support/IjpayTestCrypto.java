/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.support;

import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.DERBitString;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x509.Certificate;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.asn1.x509.TBSCertificate;
import org.bouncycastle.asn1.x509.Time;
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator;

/**
 * 测试凭据工厂：运行期生成 2048 位 RSA 密钥对与对应的自签 X.509 证书，并提供签名侧工具。
 *
 * <p>仓库内不存放任何凭据，密钥、证书与有效期全部由本类现场生成。此处密钥、证书与签名向量只用于验证
 * 验签算法与凭据轮换，与任何真实商户无关，不得用于生产。</p>
 *
 * <p>签名侧辅助按渠道公开规范独立实现或使用渠道官方工具，不是被测模块的代码。</p>
 */
public final class IjpayTestCrypto {

    /**
     * 证书生效时间：2020-01-01 00:00:00 UTC，固定值保证同一进程内生成的证书字节稳定。
     */
    private static final long NOT_BEFORE_MILLIS = 1577836800000L;

    /**
     * 证书失效时间：2040-01-01 00:00:00 UTC。
     */
    private static final long NOT_AFTER_MILLIS = 2208988800000L;

    /**
     * 旧凭据的证书序列号。
     */
    private static final long SERIAL_OLD = 20260101001L;

    /**
     * 新凭据的证书序列号。
     */
    private static final long SERIAL_NEW = 20261231002L;

    /**
     * 证书主体与签发者的组织名。
     */
    private static final String ORGANIZATION = "O=aifei-ijpay-test";

    /**
     * PEM 每行长度。
     */
    private static final int PEM_LINE_LENGTH = 64;

    /**
     * 旧密钥对。
     */
    public static final KeyPair KEY_PAIR_OLD = generateKeyPair();

    /**
     * 新密钥对。
     */
    public static final KeyPair KEY_PAIR_NEW = generateKeyPair();

    /**
     * 旧凭据的应用私钥（PKCS#8 PEM 文本）。
     */
    public static final String PRIVATE_KEY_OLD = privateKeyPem(KEY_PAIR_OLD);

    /**
     * 新凭据的应用私钥（PKCS#8 PEM 文本）。
     */
    public static final String PRIVATE_KEY_NEW = privateKeyPem(KEY_PAIR_NEW);

    /**
     * 旧凭据的裸 Base64 公钥（X.509 SubjectPublicKeyInfo 编码）。
     */
    public static final String PUBLIC_KEY_OLD = publicKeyBase64(KEY_PAIR_OLD);

    /**
     * 新凭据的裸 Base64 公钥。
     */
    public static final String PUBLIC_KEY_NEW = publicKeyBase64(KEY_PAIR_NEW);

    /**
     * 旧凭据的自签证书（PEM 文本）。
     */
    public static final String CERT_OLD = selfSignedCertPem(KEY_PAIR_OLD, "alipay-public-old", SERIAL_OLD);

    /**
     * 新凭据的自签证书（PEM 文本）。
     */
    public static final String CERT_NEW = selfSignedCertPem(KEY_PAIR_NEW, "alipay-public-new", SERIAL_NEW);

    /**
     * 一个不会命中任何已生成证书的证书序列号（32 位小写十六进制）。
     */
    public static final String UNKNOWN_CERT_SN = "0123456789abcdef0123456789abcdef";

    /**
     * 禁止创建工具类实例。
     */
    private IjpayTestCrypto() {
    }

    /**
     * 生成 2048 位 RSA 密钥对。
     *
     * @return 密钥对
     */
    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048, new SecureRandom());
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("生成 RSA 密钥对失败", e);
        }
    }

    /**
     * 取公钥的裸 Base64 文本（X.509 SubjectPublicKeyInfo 编码，不带 PEM 头尾）。
     *
     * @param keyPair 密钥对
     * @return 裸 Base64 公钥文本
     */
    public static String publicKeyBase64(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
    }

    /**
     * 取私钥的裸 Base64 文本（PKCS#8 编码，不带 PEM 头尾）。
     *
     * @param keyPair 密钥对
     * @return 裸 Base64 私钥文本
     */
    public static String privateKeyBase64(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
    }

    /**
     * 取私钥的 PKCS#8 PEM 文本。
     *
     * @param keyPair 密钥对
     * @return PEM 文本
     */
    public static String privateKeyPem(KeyPair keyPair) {
        return pem("PRIVATE KEY", keyPair.getPrivate().getEncoded());
    }

    /**
     * 生成自签 X.509 证书（v3、SHA256withRSA、无扩展项），返回 PEM 文本。
     *
     * @param keyPair    密钥对，证书公钥取自此密钥对的公钥
     * @param commonName 证书主体与签发者的 CN
     * @param serial     证书序列号
     * @return 证书 PEM 文本
     */
    public static String selfSignedCertPem(KeyPair keyPair, String commonName, long serial) {
        try {
            AlgorithmIdentifier signatureAlgorithm = new AlgorithmIdentifier(
                    PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE);
            X500Name subject = new X500Name("CN=" + commonName + "," + ORGANIZATION);
            V3TBSCertificateGenerator generator = new V3TBSCertificateGenerator();
            generator.setSerialNumber(new ASN1Integer(BigInteger.valueOf(serial)));
            generator.setIssuer(subject);
            generator.setSubject(subject);
            generator.setStartDate(new Time(new Date(NOT_BEFORE_MILLIS)));
            generator.setEndDate(new Time(new Date(NOT_AFTER_MILLIS)));
            generator.setSignature(signatureAlgorithm);
            generator.setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(keyPair.getPublic().getEncoded()));
            TBSCertificate tbsCertificate = generator.generateTBSCertificate();
            byte[] tbsDer = tbsCertificate.getEncoded(ASN1Encoding.DER);
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(keyPair.getPrivate());
            signer.update(tbsDer);
            byte[] signature = signer.sign();
            Certificate certificate = new Certificate(tbsCertificate, signatureAlgorithm,
                    new DERBitString(signature));
            return pem("CERTIFICATE", certificate.getEncoded(ASN1Encoding.DER));
        } catch (Exception e) {
            throw new IllegalStateException("生成自签证书失败", e);
        }
    }

    /**
     * 计算证书序列号：{@code MD5(issuerX500Principal.getName() + serialNumber)} 补足 32 位小写十六进制。
     *
     * @param certPem 证书 PEM 文本
     * @return 32 位小写十六进制序列号
     */
    public static String certSn(String certPem) {
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            X509Certificate certificate = (X509Certificate) factory.generateCertificate(
                    new java.io.ByteArrayInputStream(certPem.getBytes(StandardCharsets.UTF_8)));
            MessageDigest digest = MessageDigest.getInstance("MD5");
            String source = certificate.getIssuerX500Principal().getName() + certificate.getSerialNumber();
            String hex = new BigInteger(1, digest.digest(source.getBytes(StandardCharsets.UTF_8))).toString(16);
            StringBuilder padded = new StringBuilder();
            for (int i = hex.length(); i < 32; i++) {
                padded.append('0');
            }
            return padded.append(hex).toString();
        } catch (Exception e) {
            throw new IllegalStateException("计算证书序列号失败", e);
        }
    }

    /**
     * 计算支付宝公开规范下的待签串：键名升序拼接 {@code k=v}，跳过空键空值，排除 {@code sign} 与
     * {@code sign_type}。
     *
     * @param params 报文参数
     * @return 待签串
     */
    public static String signContent(Map<String, String> params) {
        List<String> keys = new ArrayList<String>(params.keySet());
        Collections.sort(keys);
        StringBuilder content = new StringBuilder();
        int index = 0;
        for (String key : keys) {
            if (key == null || key.isEmpty()) {
                continue;
            }
            String value = params.get(key);
            if (value == null || value.isEmpty()) {
                continue;
            }
            if ("sign".equals(key) || "sign_type".equals(key)) {
                continue;
            }
            if (index > 0) {
                content.append('&');
            }
            content.append(key).append('=').append(value);
            index++;
        }
        return content.toString();
    }

    /**
     * 用给定密钥对的私钥对待签串做 SHA256withRSA 签名。
     *
     * @param params  报文参数
     * @param keyPair 签名用的密钥对
     * @return Base64 签名值
     */
    public static String sign(Map<String, String> params, KeyPair keyPair) {
        return signText(signContent(params), keyPair);
    }

    /**
     * 给报文补上签名与签名类型，模拟支付宝发出的合法报文。
     *
     * @param params  报文参数（就地写入 {@code sign} / {@code sign_type}）
     * @param keyPair 签名侧密钥对
     * @return 入参本身，便于链式使用
     */
    public static Map<String, String> signNotify(Map<String, String> params, KeyPair keyPair) {
        String sign = sign(params, keyPair);
        params.put("sign_type", "RSA2");
        params.put("sign", sign);
        return params;
    }

    /**
     * 把参数表编码为表单报文体（UTF-8 urlencoded，保持参数顺序）。
     *
     * @param params 参数表
     * @return 表单报文体
     */
    public static String formBody(Map<String, String> params) {
        StringBuilder body = new StringBuilder();
        try {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (body.length() > 0) {
                    body.append('&');
                }
                body.append(URLEncoder.encode(entry.getKey(), "UTF-8"));
                body.append('=');
                body.append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), "UTF-8"));
            }
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException("生成表单报文失败", e);
        }
        return body.toString();
    }

    /**
     * 对任意文本做 SHA256withRSA 签名。
     *
     * @param text    待签文本
     * @param keyPair 签名侧密钥对
     * @return Base64 签名值
     */
    public static String signText(String text, KeyPair keyPair) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(keyPair.getPrivate());
            signature.update(text.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception e) {
            throw new IllegalStateException("生成签名失败", e);
        }
    }

    /**
     * 构造 Stripe Webhook 签名请求头：{@code t=<秒级时间戳>,v1=<HMAC-SHA256(secret, t + "." + payload)>}。
     *
     * @param payload 原始报文
     * @param secret  Webhook 签名密钥
     * @return 签名请求头值
     */
    public static String stripeSignatureHeader(String payload, String secret) {
        long timestamp = System.currentTimeMillis() / 1000L;
        return stripeSignatureHeader(payload, secret, timestamp);
    }

    /**
     * 按指定时间戳构造 Stripe Webhook 签名请求头。
     *
     * @param payload   原始报文
     * @param secret    Webhook 签名密钥
     * @param timestamp 秒级时间戳
     * @return 签名请求头值
     */
    public static String stripeSignatureHeader(String payload, String secret, long timestamp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signature = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : signature) {
                hex.append(String.format("%02x", b & 0xFF));
            }
            return "t=" + timestamp + ",v1=" + hex;
        } catch (Exception e) {
            throw new IllegalStateException("生成 Stripe 签名失败", e);
        }
    }

    /**
     * 构造 PayPal Webhook 签名：以 {@code transmissionId|transmissionTime|webhookId|crc32(body)} 为原文，
     * 用签名侧密钥对的私钥做 SHA256withRSA 签名。
     *
     * @param body             原始报文
     * @param transmissionId   传输标识
     * @param transmissionTime 传输时间
     * @param webhookId        Webhook 标识
     * @param keyPair          签名侧密钥对
     * @return Base64 签名值
     */
    public static String paypalSignature(String body, String transmissionId, String transmissionTime,
                                         String webhookId, KeyPair keyPair) {
        CRC32 crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.UTF_8));
        String message = transmissionId + "|" + transmissionTime + "|" + webhookId + "|" + crc.getValue();
        return signText(message, keyPair);
    }

    /**
     * 把 DER 字节编码为 PEM 文本。
     *
     * @param type 内容类型，如 {@code CERTIFICATE}
     * @param der  DER 编码字节
     * @return PEM 文本
     */
    private static String pem(String type, byte[] der) {
        String base64 = Base64.getMimeEncoder(PEM_LINE_LENGTH, new byte[]{'\n'}).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + base64 + "\n-----END " + type + "-----";
    }
}
