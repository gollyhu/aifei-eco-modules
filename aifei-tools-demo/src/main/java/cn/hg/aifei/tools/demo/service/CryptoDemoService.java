/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.crypto.CryptoUtil;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * crypto 演示端点：SHA-1 摘要、HMAC-SHA256 与常量时间比较。
 */
@Path("/tools/demo/crypto")
public class CryptoDemoService {

    /**
     * 摘要端点：同时给出 SHA-1 十六进制 / Base64 与 HMAC-SHA256。
     *
     * @param text 待摘要文本，缺省 {@code aifei-tools demo}
     * @param key  HMAC 密钥，缺省 {@code demo-secret}
     * @return {@code data} 为 {@code { text, key, sha1Hex, sha1Base64, hmacSha256 }}
     */
    @Path("digest")
    public Out digest(String text, String key) {
        String t = text == null ? "aifei-tools demo" : text;
        String k = key == null ? "demo-secret" : key;

        String sha1Hex;
        String sha1Base64;
        String hmacSha256;
        try {
            sha1Hex = CryptoUtil.sha1Hex(t);
            sha1Base64 = CryptoUtil.sha1Base64(t);
            hmacSha256 = CryptoUtil.hmacSha256(k, t);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "摘要计算失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("text", t);
        data.put("key", k);
        data.put("sha1Hex", sha1Hex);
        data.put("sha1Base64", sha1Base64);
        data.put("hmacSha256", hmacSha256);
        return Out.ok().data(data);
    }

    /**
     * 常量时间比较。
     *
     * @param expected 期望文本，必填
     * @param actual   实际文本，必填
     * @return {@code data} 为 {@code { expected, actual, equal }}
     */
    @Path("compare")
    public Out compare(String expected, String actual) {
        if (expected == null) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：expected");
        }
        if (actual == null) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：actual");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("expected", expected);
        data.put("actual", actual);
        data.put("equal", Boolean.valueOf(CryptoUtil.constantTimeEquals(expected, actual)));
        return Out.ok().data(data);
    }
}
