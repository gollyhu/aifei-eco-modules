/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.captcha.Captcha;
import cn.hg.aifei.tools.captcha.CaptchaKit;
import cn.hg.aifei.tools.captcha.CaptchaType;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.demo.support.CaptchaModeHolder;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * captcha 演示端点：生成 / 校验 / 存储模式 / 切换集群（不可逆）。
 *
 * <p>校验成功即消费 token；失败不区分「答案错 / 已消费 / 过期 / 超限」，统一一条可读文案。
 * 模式取自 {@link CaptchaModeHolder}（模块无查询 API，不伪造模块状态）。</p>
 */
@Path("/tools/demo/captcha")
public class CaptchaDemoService {

    /** 不可逆说明（UI 与 note 固定文案）。 */
    private static final String IRREVERSIBLE_NOTE =
            "切换后本进程所有验证码均走集群存储，恢复单机需重启 Demo";

    /** 校验失败统一文案。 */
    private static final String VERIFY_FAIL_MSG =
            "验证码校验失败：答案错误或该 token 已失效（校验成功即消费，一次性使用）";

    /**
     * 生成验证码。
     *
     * @param type 题目类型，缺省 {@code CHAR}，可选 {@code CHAR} / {@code ARITHMETIC}
     * @return {@code data} 为 {@code { token, type, imageBase64, expireAt, ttlSeconds, storeMode }}
     */
    @Path("generate")
    public Out generate(String type) {
        CaptchaType captchaType;
        if (type == null || type.trim().isEmpty()) {
            captchaType = CaptchaType.CHAR;
        } else {
            try {
                captchaType = CaptchaType.valueOf(type.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return Out.fail(OutCode.PARAM_INVALID, "参数非法：type=" + type + "（仅支持 CHAR / ARITHMETIC）");
            }
        }

        Captcha captcha;
        try {
            captcha = CaptchaKit.generate(captchaType);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.UNAVAILABLE, "验证码生成失败：存储不可用，请检查服务端启动日志");
        }

        long now = System.currentTimeMillis();
        long ttlMillis = captcha.getExpireAt() - now;
        long ttlSeconds = Math.max(1L, (ttlMillis + 999L) / 1000L);

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("token", captcha.getToken());
        data.put("type", captchaType.name());
        data.put("imageBase64", Base64.getEncoder().encodeToString(captcha.getImageBytes()));
        data.put("expireAt", captcha.getExpireAt());
        data.put("ttlSeconds", ttlSeconds);
        data.put("storeMode", CaptchaModeHolder.storeMode());
        return Out.ok().data(data);
    }

    /**
     * 校验（一次性消费）。
     *
     * @param token 生成时返回的令牌，必填
     * @param input 用户输入答案，必填
     * @return 成功 {@code data} 为 {@code { passed:true, storeMode }}；失败 {@code code=90000}
     */
    @Path("verify")
    public Out verify(String token, String input) {
        if (token == null || token.trim().isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：token");
        }
        if (input == null) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：input");
        }

        boolean passed;
        try {
            passed = CaptchaKit.verify(token.trim(), input);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.UNAVAILABLE, VERIFY_FAIL_MSG);
        }
        if (!passed) {
            return Out.fail(OutCode.TOOL_FAIL, VERIFY_FAIL_MSG);
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("passed", Boolean.TRUE);
        data.put("storeMode", CaptchaModeHolder.storeMode());
        return Out.ok().data(data);
    }

    /**
     * 当前存储模式。
     *
     * @return {@code data} 为 {@code { storeMode, cluster, cacheVersion, cacheType, irreversible, note }}
     */
    @Path("mode")
    public Out mode() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("storeMode", CaptchaModeHolder.storeMode());
        data.put("cluster", Boolean.valueOf(CaptchaModeHolder.isCluster()));
        data.put("cacheVersion", CaptchaModeHolder.cacheVersion());
        data.put("cacheType", "caffeine");
        data.put("irreversible", Boolean.TRUE);
        data.put("note", IRREVERSIBLE_NOTE);
        return Out.ok().data(data);
    }

    /**
     * 切换到集群存储（不可逆，幂等）。
     *
     * @return 成功 {@code data} 为 {@code { storeMode:"cluster", cluster:true, cacheVersion, note }}；
     *         失败 {@code code=90001}，单机形态仍可用
     */
    @Path("cluster/enable")
    public Out enableCluster() {
        try {
            CaptchaModeHolder.enableCluster();
        } catch (RuntimeException e) {
            return Out.fail(OutCode.UNAVAILABLE,
                    "集群存储不可用：aifei-cache 未装配或共享缓存不可用，单机形态仍可用");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("storeMode", "cluster");
        data.put("cluster", Boolean.TRUE);
        data.put("cacheVersion", CaptchaModeHolder.cacheVersion());
        data.put("note", IRREVERSIBLE_NOTE + "；切换前发出的 token 存在旧存储，请重新生成验证码");
        return Out.ok().data(data);
    }
}
