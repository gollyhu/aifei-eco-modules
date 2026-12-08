/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

/**
 * 纯 {@code {n}} 位置插值的唯一定义点。
 *
 * <p>单趟扫描自实现：只替换<b>严格</b>形态 {@code {} + 十进制数字（无前导零，或恰为单个 0）+ {@code }}，
 * 替换值为 {@code String.valueOf(args[n])}。</p>
 *
 * <p>不做格式类型、不做单引号转义、不做嵌套、不识别前导零；缺参、非严格形态、未闭合一律原样保留，
 * 绝不抛。{@code args} 为 {@code null} 或长度 0 时原文返回。整包导出下发原文、不经本类。</p>
 */
public final class MessageInterpolator {

    private MessageInterpolator() {
    }

    /**
     * 用 {@code args} 替换 {@code pattern} 中的严格 {@code {n}} 占位符。
     *
     * @param pattern 文案原文（含占位符），可为 {@code null}
     * @param args    位置参数，可为 {@code null} / 空数组（等价无参数）
     * @return 插值后的字符串；{@code pattern} 为 {@code null} 时返回 {@code null}
     */
    public static String format(String pattern, Object... args) {
        if (pattern == null) {
            return null;
        }
        if (args == null || args.length == 0) {
            return pattern;
        }
        StringBuilder out = new StringBuilder(pattern.length() + 16);
        int length = pattern.length();
        int index = 0;
        while (index < length) {
            char current = pattern.charAt(index);
            if (current != '{') {
                out.append(current);
                index++;
                continue;
            }
            int end = matchingBrace(pattern, index);
            if (end < 0) {
                // 未闭合的 { 原样保留
                out.append(current);
                index++;
                continue;
            }
            int argumentIndex = strictIndex(pattern, index + 1, end);
            if (argumentIndex >= 0 && argumentIndex < args.length) {
                out.append(String.valueOf(args[argumentIndex]));
            } else {
                // 缺参或非严格形态：整段原样保留
                out.append(pattern, index, end + 1);
            }
            index = end + 1;
        }
        return out.toString();
    }

    /**
     * 找出与 {@code start} 处 {@code {} 配对的 {@code }}（含嵌套深度计数）。
     *
     * @return 配对右花括号的下标；未闭合返回 -1
     */
    private static int matchingBrace(String pattern, int start) {
        int depth = 0;
        for (int cursor = start; cursor < pattern.length(); cursor++) {
            char current = pattern.charAt(cursor);
            if (current == '{') {
                depth++;
            } else if (current == '}') {
                depth--;
                if (depth == 0) {
                    return cursor;
                }
            }
        }
        return -1;
    }

    /**
     * 判定 {@code [from, to)} 是否为严格序号形态：非空、全为十进制数字、无前导零（单个 {@code 0} 合法）。
     *
     * @return 合法的参数序号；非严格形态返回 -1；序号超出 {@code int} 范围返回 {@link Integer#MAX_VALUE}
     */
    private static int strictIndex(String pattern, int from, int to) {
        int digits = to - from;
        if (digits <= 0) {
            return -1;
        }
        for (int cursor = from; cursor < to; cursor++) {
            char current = pattern.charAt(cursor);
            if (current < '0' || current > '9') {
                return -1;
            }
        }
        if (digits > 1 && pattern.charAt(from) == '0') {
            return -1;
        }
        if (digits > 9) {
            return Integer.MAX_VALUE;
        }
        int number = 0;
        for (int cursor = from; cursor < to; cursor++) {
            number = number * 10 + (pattern.charAt(cursor) - '0');
        }
        return number;
    }
}
