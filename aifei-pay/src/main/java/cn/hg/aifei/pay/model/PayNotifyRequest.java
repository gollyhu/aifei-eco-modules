/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 多渠道回调入参：统一表达参数、请求头与原始报文体。
 *
 * <p>构造时对三个来源做防御性拷贝并冻结，调用方后续改动原 Map 不影响本对象。</p>
 */
public final class PayNotifyRequest {

    private final Map<String, String> params;
    private final Map<String, String> headers;
    private final String body;

    /**
     * @param params  查询参数表
     * @param headers 请求头表
     * @param body    原始报文体
     */
    private PayNotifyRequest(Map<String, String> params, Map<String, String> headers, String body) {
        this.params = copy(params);
        this.headers = copy(headers);
        this.body = body;
    }

    /**
     * 参数表形态：公开验签入口的常规入参。
     *
     * @param params 回调参数表
     * @return 回调入参
     */
    public static PayNotifyRequest of(Map<String, String> params) {
        return new PayNotifyRequest(params, null, null);
    }

    /**
     * 报文体形态：请求头 + 未解析的 urlencoded 报文。
     *
     * @param headers 请求头表
     * @param body    原始报文体
     * @return 回调入参
     */
    public static PayNotifyRequest of(Map<String, String> headers, String body) {
        return new PayNotifyRequest(null, headers, body);
    }

    /**
     * @return 查询参数表（不可变），未提供时为空表
     */
    public Map<String, String> params() {
        return params;
    }

    /**
     * @return 请求头表（不可变），未提供时为空表
     */
    public Map<String, String> headers() {
        return headers;
    }

    /**
     * @return 原始报文体，未提供时为 {@code null}
     */
    public String body() {
        return body;
    }

    /**
     * 冻结拷贝一份 Map。
     *
     * @param source 原 Map，可为 {@code null}
     * @return 不可变副本
     */
    private static Map<String, String> copy(Map<String, String> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<String, String>(source));
    }
}
