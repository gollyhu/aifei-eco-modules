/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.qr.QrErrorCorrection;
import cn.hg.aifei.tools.qr.QrKit;
import cn.hg.aifei.tools.qr.QrOptions;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * qr 演示端点：文本与 PNG 互转（ZXing core 可选内核）。
 */
@Path("/tools/demo/qr")
public class QrDemoService {

    private static final int DEFAULT_SIZE = 300;
    private static final int DEFAULT_MARGIN = 4;
    private static final int SIZE_MIN = 100;
    private static final int SIZE_MAX = 1000;
    private static final int MARGIN_MAX = 16;

    /** 解码输入上限（BASE64 解码后字节数）。 */
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;

    /**
     * 编码文本为 PNG。
     *
     * @param text   待编码文本，必填
     * @param size   图片边长，缺省 300，范围 100..1000
     * @param margin 静区边距，缺省 4，范围 0..16
     * @param ecc    纠错等级，缺省 {@code M}，可选 L / M / Q / H
     * @return {@code data} 为 {@code { text, size, margin, ecc, pngBytes, pngBase64 }}
     */
    @Path("encode")
    public Out encode(String text, Integer size, Integer margin, String ecc) {
        if (text == null || text.isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：text");
        }
        int sz = size == null ? DEFAULT_SIZE : size.intValue();
        int mg = margin == null ? DEFAULT_MARGIN : margin.intValue();
        String level = ecc == null || ecc.trim().isEmpty() ? "M" : ecc.trim().toUpperCase(Locale.ROOT);

        if (sz < SIZE_MIN || sz > SIZE_MAX) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：size=" + sz + "（允许范围 100..1000）");
        }
        if (mg < 0 || mg > MARGIN_MAX) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：margin=" + mg + "（允许范围 0..16）");
        }

        QrErrorCorrection correction;
        try {
            correction = QrErrorCorrection.valueOf(level);
        } catch (IllegalArgumentException e) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：ecc=" + level + "（仅支持 L / M / Q / H）");
        }

        byte[] png;
        try {
            png = QrKit.encode(text, QrOptions.of(sz, mg, correction));
        } catch (RuntimeException e) {
            if (isMissingKernel(e)) {
                return Out.fail(OutCode.UNAVAILABLE,
                        "二维码内核不可用：请在 classpath 引入 com.google.zxing:core");
            }
            return Out.fail(OutCode.PARAM_INVALID, "二维码编码失败：内容过长或参数不合法");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("text", text);
        data.put("size", sz);
        data.put("margin", mg);
        data.put("ecc", level);
        data.put("pngBytes", png.length);
        data.put("pngBase64", Base64.getEncoder().encodeToString(png));
        return Out.ok().data(data);
    }

    /**
     * 解码 PNG（BASE64）为文本。
     *
     * @param pngBase64 PNG 字节的标准 Base64，必填
     * @return {@code data} 为 {@code { text, bytes }}
     */
    @Path("decode")
    public Out decode(String pngBase64) {
        if (pngBase64 == null || pngBase64.isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：pngBase64");
        }

        byte[] image;
        try {
            image = Base64.getDecoder().decode(pngBase64);
        } catch (IllegalArgumentException e) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：pngBase64 不是合法的 Base64 编码");
        }
        if (image.length > MAX_IMAGE_BYTES) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：图片超过 2 MB");
        }

        String text;
        try {
            text = QrKit.decode(image);
        } catch (RuntimeException e) {
            if (isMissingKernel(e)) {
                return Out.fail(OutCode.UNAVAILABLE,
                        "二维码内核不可用：请在 classpath 引入 com.google.zxing:core");
            }
            return Out.fail(OutCode.PARAM_INVALID, "二维码解码失败：图片中未识别到有效二维码");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("text", text);
        data.put("bytes", image.length);
        return Out.ok().data(data);
    }

    private static boolean isMissingKernel(RuntimeException e) {
        String message = e.getMessage();
        return message != null && message.contains("com.google.zxing");
    }
}
