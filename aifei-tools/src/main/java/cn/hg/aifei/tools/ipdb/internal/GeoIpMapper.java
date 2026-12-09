/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb.internal;

import java.util.List;
import java.util.Map;

import cn.hg.aifei.tools.ipdb.IpRegion;

/**
 * GeoLite2 记录 → 五段结果的映射唯一定义点：国家 / 省份 / 城市取 {@code names.en}，缺失才回落 {@code names["zh-CN"]}。
 *
 * <p>ISO 码只认 {@code country.iso_code}，运营商恒为空串；中间节点为 null 或类型非预期时该段为空串，不抛 NPE。</p>
 */
public final class GeoIpMapper {

    private static final String NODE_COUNTRY = "country";
    private static final String NODE_SUBDIVISIONS = "subdivisions";
    private static final String NODE_CITY = "city";
    private static final String NODE_NAMES = "names";
    private static final String NAME_EN = "en";
    private static final String NAME_ZH_CN = "zh-CN";
    private static final String FIELD_ISO_CODE = "iso_code";

    private GeoIpMapper() {
    }

    /**
     * 把一条 GeoLite2 记录映射为五段结果。
     *
     * @param data 记录映射，可为 null（无记录时五段全空串）
     * @return 五段结果，字段永不为 null
     */
    public static IpRegion toRegion(Map<String, Object> data) {
        if (data == null) {
            return IpRegion.of("", "", "", "", "");
        }
        Map<String, Object> country = asMap(data.get(NODE_COUNTRY));
        Map<String, Object> province = asMap(first(data.get(NODE_SUBDIVISIONS)));
        Map<String, Object> city = asMap(data.get(NODE_CITY));
        return IpRegion.of(
                name(country),
                name(province),
                name(city),
                "",
                text(child(country, FIELD_ISO_CODE)));
    }

    private static String name(Map<String, Object> node) {
        Map<String, Object> names = asMap(child(node, NODE_NAMES));
        if (names == null) {
            return "";
        }
        Object en = names.get(NAME_EN);
        if (en instanceof String) {
            return (String) en;
        }
        Object zhCn = names.get(NAME_ZH_CN);
        if (zhCn instanceof String) {
            return (String) zhCn;
        }
        return "";
    }

    private static Object child(Map<String, Object> node, String key) {
        return node == null ? null : node.get(key);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) {
            return null;
        }
        return (Map<String, Object>) value;
    }

    private static Object first(Object value) {
        if (!(value instanceof List)) {
            return null;
        }
        List<?> list = (List<?>) value;
        return list.isEmpty() ? null : list.get(0);
    }

    private static String text(Object value) {
        return value instanceof String ? (String) value : "";
    }
}
