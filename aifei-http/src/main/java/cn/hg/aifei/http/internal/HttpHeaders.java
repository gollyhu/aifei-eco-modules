/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 头名匹配：大小写不敏感的头名查找与移除只在本类定义。
 *
 * <p>匹配不区分大小写，但不改写头表里键的原始大小写；头名与头表为 {@code null} 时按「不存在」处理。</p>
 */
public final class HttpHeaders {

    /**
     * 禁止创建工具类实例。
     */
    private HttpHeaders() {
    }

    /**
     * 大小写不敏感地判断是否存在同名头。
     *
     * @param headers 头表
     * @param name    头名
     * @return 存在时 {@code true}
     */
    public static boolean contains(Map<String, List<String>> headers, String name) {
        if (headers == null || name == null) {
            return false;
        }
        for (String key : headers.keySet()) {
            if (key != null && key.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 大小写不敏感地取首个同名头的取值列表；返回头表里的原始列表，调用方可以就地追加。
     *
     * @param headers 头表
     * @param name    头名
     * @return 取值列表；不存在时返回 {@code null}
     */
    public static List<String> firstEntry(Map<String, List<String>> headers, String name) {
        if (headers == null || name == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * 大小写不敏感地取同名头的全部取值：仅大小写不同的多个键合并为一个不可变列表。
     *
     * @param headers 头表
     * @param name    头名
     * @return 取值列表；不存在或 {@code name} 为 {@code null} 时返回空列表（非 {@code null}）
     */
    public static List<String> values(Map<String, List<String>> headers, String name) {
        if (name == null) {
            return Collections.emptyList();
        }
        List<String> merged = new ArrayList<>();
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                    merged.addAll(entry.getValue());
                }
            }
        }
        return Collections.unmodifiableList(merged);
    }

    /**
     * 大小写不敏感地移除全部同名头。
     *
     * @param headers 头表
     * @param name    头名
     */
    public static void remove(Map<String, List<String>> headers, String name) {
        if (headers == null || name == null) {
            return;
        }
        List<String> obsoleteKeys = new ArrayList<>();
        for (String key : headers.keySet()) {
            if (key != null && key.equalsIgnoreCase(name)) {
                obsoleteKeys.add(key);
            }
        }
        for (String key : obsoleteKeys) {
            headers.remove(key);
        }
    }
}
