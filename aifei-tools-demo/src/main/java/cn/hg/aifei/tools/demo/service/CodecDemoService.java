/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.codec.CodecUtil;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * codec 演示端点：生成演示 gzip 字节并解压。
 *
 * <p>{@code gzip} 用 JDK {@link GZIPOutputStream} 造样本（不属于工具能力）；
 * {@code gunzip} 必须调用 {@link CodecUtil#gunzip(byte[])}。</p>
 */
@Path("/tools/demo/codec")
public class CodecDemoService {

    /** 演示文本上限（字节）。 */
    private static final int MAX_TEXT_BYTES = 8 * 1024;

    /** 解码后 gzip 字节上限（防误用）。 */
    private static final int MAX_GZIP_BYTES = 1024 * 1024;

    /**
     * 生成演示用 gzip 字节。
     *
     * @param text 原文，必填，UTF-8 字节数不超过 8 KB
     * @return {@code data} 为 {@code { input, inputBytes, gzipBytes, gzipBase64 }}
     */
    @Path("gzip")
    public Out gzip(String text) {
        if (text == null || text.isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：text");
        }

        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        if (raw.length > MAX_TEXT_BYTES) {
            return Out.fail(OutCode.PARAM_INVALID,
                    "参数非法：text 超过 8 KB（实际 " + raw.length + " 字节）");
        }

        byte[] gzipped;
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            GZIPOutputStream out = new GZIPOutputStream(buffer);
            try {
                out.write(raw);
                out.finish();
            } finally {
                out.close();
            }
            gzipped = buffer.toByteArray();
        } catch (IOException e) {
            return Out.fail(OutCode.PARAM_INVALID, "gzip 生成失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("input", text);
        data.put("inputBytes", raw.length);
        data.put("gzipBytes", gzipped.length);
        data.put("gzipBase64", Base64.getEncoder().encodeToString(gzipped));
        return Out.ok().data(data);
    }

    /**
     * 解压 gzip 字节。
     *
     * @param gzipBase64 标准 Base64 编码的 gzip 字节，必填；解码后不超过 1 MB
     * @return {@code data} 为 {@code { text, bytes }}
     */
    @Path("gunzip")
    public Out gunzip(String gzipBase64) {
        if (gzipBase64 == null || gzipBase64.isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：gzipBase64");
        }

        byte[] compressed;
        try {
            compressed = Base64.getDecoder().decode(gzipBase64);
        } catch (IllegalArgumentException e) {
            return Out.fail(OutCode.PARAM_INVALID, "解压失败：输入不是合法的 gzip 字节");
        }
        if (compressed.length > MAX_GZIP_BYTES) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：gzipBase64 解码后超过 1 MB");
        }

        byte[] plain;
        try {
            plain = CodecUtil.gunzip(compressed);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "解压失败：输入不是合法的 gzip 字节");
        }
        if (plain == null) {
            plain = new byte[0];
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("text", new String(plain, StandardCharsets.UTF_8));
        data.put("bytes", plain.length);
        return Out.ok().data(data);
    }
}
