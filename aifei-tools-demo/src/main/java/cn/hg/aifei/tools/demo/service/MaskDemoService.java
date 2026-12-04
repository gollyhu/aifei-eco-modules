/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.mask.MaskKit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * mask 演示端点：按内置规则脱敏。
 *
 * <p>{@code rule} 缺省为 {@code phone}；九条默认规则由 {@code MaskKit} 在册，
 * 未知名直接按入参非法处理（不把库的英文异常透传给前端）。</p>
 */
@Path("/tools/demo/mask")
public class MaskDemoService {

    /**
     * 内置规则名（与 {@code DefaultMasks} 一致），顺序用于前端下拉框。
     */
    private static final List<String> RULES = Arrays.asList(
            "phone", "idCard", "bankCard", "email", "name",
            "fixedPhone", "password", "address", "ip");

    /**
     * 默认规则。
     */
    private static final String DEFAULT_RULE = "phone";

    /**
     * 按规则脱敏。
     *
     * @param rule  规则名，缺省 {@code phone}
     * @param value 原值，必填
     * @return {@code data} 为 {@code { rule, input, output }}
     */
    @Path("apply")
    public Out apply(String rule, String value) {
        String r = rule == null || rule.trim().isEmpty() ? DEFAULT_RULE : rule.trim();
        if (!RULES.contains(r)) {
            return Out.fail(OutCode.PARAM_INVALID, "参数非法：rule=" + r);
        }
        if (value == null || value.trim().isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：value");
        }

        String output;
        try {
            output = MaskKit.use(r).apply(value);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "脱敏失败：规则参数不合法");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("rule", r);
        data.put("input", value);
        data.put("output", output);
        return Out.ok().data(data);
    }

    /**
     * 内置规则名列表。
     *
     * @return {@code data} 为 {@code { rules:[...] }}
     */
    @Path("rules")
    public Out rules() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("rules", RULES);
        return Out.ok().data(data);
    }
}
