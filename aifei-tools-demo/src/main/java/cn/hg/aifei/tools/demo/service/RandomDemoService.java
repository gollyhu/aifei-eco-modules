/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.random.RandomUtil;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * random 演示端点：安全随机串与令牌。
 */
@Path("/tools/demo/random")
public class RandomDemoService {

    private static final int DEFAULT_LENGTH = 16;
    private static final int MAX_LENGTH = 256;

    /**
     * 生成指定长度的字母数字随机串。
     *
     * @param length 长度，缺省 16，范围 1..256
     * @return {@code data} 为 {@code { length, value }}
     */
    @Path("string")
    public Out randomString(Integer length) {
        int len = length == null ? DEFAULT_LENGTH : length.intValue();
        if (len < 1 || len > MAX_LENGTH) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：length=" + len + "（允许范围 1..256）");
        }

        String value;
        try {
            value = RandomUtil.randomString(len);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "随机串生成失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("length", len);
        data.put("value", value);
        return Out.ok().data(data);
    }

    /**
     * 生成 43 字符 Base64URL 令牌。
     *
     * @return {@code data} 为 {@code { token, length:43 }}
     */
    @Path("token")
    public Out token() {
        String token;
        try {
            token = RandomUtil.token();
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "令牌生成失败：内核执行异常");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("token", token);
        data.put("length", token.length());
        return Out.ok().data(data);
    }
}
