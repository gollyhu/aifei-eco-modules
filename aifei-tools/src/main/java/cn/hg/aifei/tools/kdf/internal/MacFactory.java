/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.kdf.internal;

import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import cn.hg.aifei.tools.kdf.KdfHash;

/**
 * HMAC 原语构造的唯一实现点：把「取算法实例 + 用密钥初始化」这段样板收敛在此。
 *
 * <p>三个派生引擎（{@link HkdfEngine} / {@link Pbkdf2Engine} / {@link HmacEngine}）都遵循
 * RFC 2104 的 {@code HMAC(K, text)} 两入参约定，密钥初始化逻辑同构；本类保证该逻辑只有一份，
 * 避免三处各自演化出不同的异常语义。</p>
 *
 * <p>异常收敛规则（与既有实现逐字一致）：算法不可用 → {@code algorithmNotAvailable}；
 * 密钥非法 → {@code deriveFailed(alg, hashName, e)}。本类不吞异常、不做兜底。</p>
 */
final class MacFactory {

    private MacFactory() {
    }

    /**
     * 取 Mac 算法实例（不初始化密钥）。
     *
     * @param macAlg Mac 算法名，如 {@code HmacSHA256}
     * @return 未初始化的 Mac 实例
     * @throws cn.hg.aifei.tools.kdf.KdfException 算法不可用
     */
    static Mac newMac(String macAlg) {
        try {
            return Mac.getInstance(macAlg);
        } catch (NoSuchAlgorithmException e) {
            throw KdfErrors.algorithmNotAvailable(macAlg, e);
        }
    }

    /**
     * 取 Mac 算法实例并用密钥初始化（RFC 2104 的 K）。
     *
     * @param macAlg Mac 算法名
     * @param key    密钥字节（RFC 2104 的 K）
     * @param hash   派生哈希（异常消息用）
     * @param alg    派生算法名（异常消息用），如 {@code HKDF} / {@code PBKDF2} / {@code HMAC}
     * @return 已初始化的 Mac 实例
     * @throws cn.hg.aifei.tools.kdf.KdfException 算法不可用或密钥非法
     */
    static Mac newMac(String macAlg, byte[] key, KdfHash hash, String alg) {
        Mac mac = newMac(macAlg);
        try {
            mac.init(new SecretKeySpec(key, macAlg));
        } catch (InvalidKeyException e) {
            throw KdfErrors.deriveFailed(alg, hash.name(), e);
        }
        return mac;
    }
}
