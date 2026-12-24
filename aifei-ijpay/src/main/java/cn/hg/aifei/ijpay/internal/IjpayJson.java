/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON 回调报文读取、扁平化与标准键写入的唯一入口（全模块唯一的 fastjson 出现点）。
 *
 * <p>扁平化把嵌套对象展开为点分路径键（如 {@code data.object.status}），数组元素追加
 * {@code [下标]}；随后为 {@code stripe} / {@code paypal} 写入统一回调事件读取的标准键
 * {@code out_trade_no} / {@code out_request_no} / {@code trade_status} / {@code total_amount}。</p>
 */
public final class IjpayJson {

    private IjpayJson() {
    }

    /**
     * 把 JSON 报文拍平为扁平 Map。
     *
     * @param body 原始 JSON 报文，可为 {@code null} / 空白
     * @return 扁平参数表；非 JSON 对象根时为空表
     */
    public static Map<String, String> flatten(String body) {
        Map<String, String> flat = new LinkedHashMap<String, String>();
        if (body == null || body.trim().isEmpty()) {
            return flat;
        }
        Object parsed = JSON.parse(body);
        if (parsed instanceof JSONObject) {
            flattenObject("", (JSONObject) parsed, flat);
        }
        return flat;
    }

    /**
     * 解析 Stripe 回调报文：拍平后写入标准键。
     *
     * @param body 原始 JSON 报文
     * @return 含标准键的扁平参数表
     */
    public static Map<String, String> stripeNotify(String body) {
        Map<String, String> flat = flatten(body);
        flat.put("out_trade_no", text(flat, "data.object.metadata.out_trade_no"));
        flat.put("out_request_no", text(flat, "data.object.metadata.out_request_no"));
        flat.put("trade_status", text(flat, "data.object.status"));
        flat.put("total_amount", text(flat, "data.object.amount"));
        return flat;
    }

    /**
     * 解析 PayPal 回调报文：拍平后写入标准键。
     *
     * @param body 原始 JSON 报文
     * @return 含标准键的扁平参数表
     */
    public static Map<String, String> paypalNotify(String body) {
        Map<String, String> flat = flatten(body);
        String resourceId = text(flat, "resource.id");
        String relatedOrderId = text(flat, "resource.supplementary_data.related_ids.order_id");
        flat.put("out_trade_no", resourceId);
        flat.put("out_request_no", relatedOrderId.isEmpty() ? resourceId : relatedOrderId);
        flat.put("trade_status", text(flat, "resource.status"));
        flat.put("total_amount", text(flat, "resource.amount.value"));
        return flat;
    }

    /**
     * 递归拍平对象。
     *
     * @param prefix 键前缀
     * @param object 当前对象
     * @param flat   目标参数表
     */
    private static void flattenObject(String prefix, JSONObject object, Map<String, String> flat) {
        for (Map.Entry<String, Object> entry : object.entrySet()) {
            String key = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
            flattenValue(key, entry.getValue(), flat);
        }
    }

    /**
     * 拍平单个值：对象递归、数组按下标展开、标量转字符串。
     *
     * @param key   键路径
     * @param value 原始值
     * @param flat  目标参数表
     */
    private static void flattenValue(String key, Object value, Map<String, String> flat) {
        if (value == null) {
            flat.put(key, "");
            return;
        }
        if (value instanceof JSONObject) {
            flattenObject(key, (JSONObject) value, flat);
            return;
        }
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.size(); i++) {
                flattenValue(key + "[" + i + "]", array.get(i), flat);
            }
            return;
        }
        flat.put(key, String.valueOf(value));
    }

    /**
     * 取扁平键值，缺失为空串。
     *
     * @param flat 扁平参数表
     * @param key  键路径
     * @return 值或空串
     */
    private static String text(Map<String, String> flat, String key) {
        String value = flat.get(key);
        return value == null ? "" : value;
    }
}
