/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.xml.XmlUtil;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * xml 演示端点：XXE 安全解析与五实体转义。
 *
 * <p>解析结果用数组而非对象：库返回保序 {@code Map}，数组显式保留顺序；同名子元素取首个，
 * 数组长度即 {@code count}。库不返回根元素名，故契约不含 {@code root} 字段。</p>
 */
@Path("/tools/demo/xml")
public class XmlDemoService {

    /**
     * 安全解析：取根节点直接子元素的有序字段表。
     *
     * @param xml XML 文本，必填
     * @return {@code data} 为 {@code { count, fields:[{name,value}] }}
     */
    @Path("parse")
    public Out parse(String xml) {
        if (xml == null || xml.trim().isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：xml");
        }

        Map<String, String> parsed;
        try {
            parsed = XmlUtil.parse(xml);
        } catch (RuntimeException e) {
            String reason = xml.toLowerCase(Locale.ROOT).contains("<!doctype")
                    ? "检测到 DOCTYPE 声明，已禁用文档类型与外部实体"
                    : "内容不是合法 XML 或缺少根节点";
            return Out.fail(OutCode.PARAM_INVALID,
                    "XML 解析失败（本工具已禁用 DOCTYPE 与外部实体）：" + reason);
        }

        List<Map<String, Object>> fields = new ArrayList<Map<String, Object>>(parsed.size());
        for (Map.Entry<String, String> entry : parsed.entrySet()) {
            Map<String, Object> field = new LinkedHashMap<String, Object>();
            field.put("name", entry.getKey());
            field.put("value", entry.getValue());
            fields.add(field);
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("count", fields.size());
        data.put("fields", fields);
        return Out.ok().data(data);
    }

    /**
     * 五实体转义（{@code & < > " '}）。
     *
     * @param text 待转义文本，必填
     * @return {@code data} 为 {@code { input, escaped }}
     */
    @Path("escape")
    public Out escape(String text) {
        if (text == null || text.isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：text");
        }

        String escaped;
        try {
            escaped = XmlUtil.escape(text);
        } catch (RuntimeException e) {
            return Out.fail(OutCode.PARAM_INVALID, "转义失败：文本不合法");
        }

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("input", text);
        data.put("escaped", escaped);
        return Out.ok().data(data);
    }
}
