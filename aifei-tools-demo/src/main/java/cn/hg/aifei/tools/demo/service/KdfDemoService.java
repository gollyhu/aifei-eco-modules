/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.kdf.KdfHash;
import cn.hg.aifei.tools.kdf.KdfKit;
import cn.hg.aifei.tools.kdf.KdfSpec;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * kdf 演示端点：HKDF / PBKDF2 / HMAC 三种派生。
 *
 * <p>文本一律 UTF-8；salt / info 为空串时传空字节（不传 null，保证可复现）。
 * 入参范围在 Service 内先校验，异常文案不透传库的英文原文。</p>
 */
@Path("/tools/demo/kdf")
public class KdfDemoService {

    private static final int KEY_LEN_MIN = 1;
    private static final int KEY_LEN_MAX = 1024;
    private static final int ITERATIONS_MAX = 1000000;

    /**
     * HKDF 派生。
     *
     * @param ikm    输入密钥材料，缺省 {@code demo-ikm}
     * @param salt   盐，缺省 {@code demo-salt}；空串按空字节
     * @param info   上下文信息，缺省 {@code demo-info}；空串按空字节
     * @param keyLen 输出字节长度，缺省 32，范围 1..1024
     * @param hash   哈希档位，缺省 {@code SHA256}，仅接受 SHA256 / SHA512
     * @return {@code data} 为 {@code { algorithm, hash, keyLen, ikm, salt, info, keyHex }}
     */
    @Path("hkdf")
    public Out hkdf(String ikm, String salt, String info, Integer keyLen, String hash) {
        String in = orDefault(ikm, "demo-ikm");
        String sl = orDefault(salt, "demo-salt");
        String nf = orDefault(info, "demo-info");
        int len = keyLen == null ? 32 : keyLen.intValue();
        String h = orDefault(hash, "SHA256").toUpperCase();

        Out invalid = validate(len, h);
        if (invalid != null) {
            return invalid;
        }

        String keyHex;
        try {
            KdfSpec spec = KdfSpec.hkdf(hashOf(h), bytes(sl), bytes(nf), len);
            keyHex = hex(KdfKit.derive(spec, bytes(in)));
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "密钥派生失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("algorithm", KdfSpec.HKDF);
        data.put("hash", h);
        data.put("keyLen", len);
        data.put("ikm", in);
        data.put("salt", sl);
        data.put("info", nf);
        data.put("keyHex", keyHex);
        return Out.ok().data(data);
    }

    /**
     * PBKDF2 派生。
     *
     * @param password   口令，缺省 {@code demo-password}
     * @param salt       盐，缺省 {@code demo-salt}；空串按空字节
     * @param iterations 迭代次数，缺省 10000，范围 1..1000000
     * @param keyLen     输出字节长度，缺省 32，范围 1..1024
     * @param hash       哈希档位，缺省 {@code SHA256}，仅接受 SHA256 / SHA512
     * @return {@code data} 为 {@code { algorithm, hash, iterations, keyLen, keyHex }}
     */
    @Path("pbkdf2")
    public Out pbkdf2(String password, String salt, Integer iterations, Integer keyLen, String hash) {
        String pwd = orDefault(password, "demo-password");
        String sl = orDefault(salt, "demo-salt");
        int iter = iterations == null ? 10000 : iterations.intValue();
        int len = keyLen == null ? 32 : keyLen.intValue();
        String h = orDefault(hash, "SHA256").toUpperCase();

        Out invalid = validate(len, h);
        if (invalid != null) {
            return invalid;
        }
        if (iter < 1 || iter > ITERATIONS_MAX) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：iterations=" + iter + "（允许范围 1..1000000）");
        }

        String keyHex;
        try {
            KdfSpec spec = KdfSpec.pbkdf2(hashOf(h), bytes(sl), iter, len);
            keyHex = hex(KdfKit.derive(spec, bytes(pwd)));
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "密钥派生失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("algorithm", KdfSpec.PBKDF2);
        data.put("hash", h);
        data.put("iterations", iter);
        data.put("keyLen", len);
        data.put("keyHex", keyHex);
        return Out.ok().data(data);
    }

    /**
     * HMAC 派生原语。
     *
     * @param secret 密钥，缺省 {@code demo-secret}
     * @param keyLen 输出字节长度，缺省 64，范围 1..1024
     * @param hash   哈希档位，缺省 {@code SHA512}，仅接受 SHA256 / SHA512
     * @return {@code data} 为 {@code { algorithm, hash, keyLen, keyHex }}
     */
    @Path("hmac")
    public Out hmac(String secret, Integer keyLen, String hash) {
        String sc = orDefault(secret, "demo-secret");
        int len = keyLen == null ? 64 : keyLen.intValue();
        String h = orDefault(hash, "SHA512").toUpperCase();

        Out invalid = validate(len, h);
        if (invalid != null) {
            return invalid;
        }

        String keyHex;
        try {
            KdfSpec spec = KdfSpec.hmac(hashOf(h), len);
            keyHex = hex(KdfKit.derive(spec, bytes(sc)));
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "密钥派生失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("algorithm", KdfSpec.HMAC);
        data.put("hash", h);
        data.put("keyLen", len);
        data.put("keyHex", keyHex);
        return Out.ok().data(data);
    }

    // ===== 内部工具 =====================================================================

    private static Out validate(int keyLen, String hash) {
        if (keyLen < KEY_LEN_MIN || keyLen > KEY_LEN_MAX) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：keyLen=" + keyLen + "（允许范围 1..1024）");
        }
        if (!"SHA256".equals(hash) && !"SHA512".equals(hash)) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：hash=" + hash + "（仅支持 SHA256 / SHA512）");
        }
        return null;
    }

    private static KdfHash hashOf(String hash) {
        return "SHA512".equals(hash) ? KdfHash.SHA512 : KdfHash.SHA256;
    }

    private static byte[] bytes(String text) {
        return text == null ? new byte[0] : text.getBytes(StandardCharsets.UTF_8);
    }

    private static String orDefault(String value, String defaultValue) {
        return value == null ? defaultValue : value;
    }

    private static String hex(byte[] raw) {
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (byte b : raw) {
            String s = Integer.toHexString(b & 0xFF);
            if (s.length() == 1) {
                sb.append('0');
            }
            sb.append(s);
        }
        return sb.toString();
    }
}
