/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import java.text.MessageFormat;

/**
 * {@code {0}} 位置占位的唯一插值定义点。
 *
 * <p>委派 JDK {@link MessageFormat}：缺参占位符原样保留、不抛；整包导出下发原文、不经本类。</p>
 */
public final class MessageInterpolator {

    private MessageInterpolator() {
    }

    /**
     * 插值：用 {@code args} 替换 {@code pattern} 中的 {@code {0}}{@code {1}} 位置占位符。
     *
     * @param pattern 文案原文（含占位符）
     * @param args    位置参数，可为 {@code null} / 空数组（等价无参数）
     * @return 插值后的字符串；参数不足时缺参占位符原样保留；插值异常时退回原文，绝不因文案内容而 500
     */
    public static String format(String pattern, Object... args) {
        if (pattern == null) {
            return null;
        }
        Object[] actual = args == null ? new Object[0] : args;
        if (actual.length == 0) {
            return pattern;
        }
        try {
            return MessageFormat.format(pattern, actual);
        } catch (IllegalArgumentException e) {
            // 文案原文格式异常（如孤立的单引号/花括号）时退回原文，不向业务抛
            return pattern;
        }
    }

    /**
     * 清空插值：把 {@code pattern} 中的 {@code {0}} / {@code {0,number}} 等占位符整体替换为空串。
     *
     * <p>用于「key 内联默认文本」的未命中分支——此处没有真实参数，默认文本里的占位符应消失而不是保留；
     * 同样委派 {@link MessageFormat} 以保证单引号转义口径与 {@link #format} 一致。无占位符时原样返回；
     * 任何格式异常都降级为删除占位符，绝不抛。</p>
     *
     * @param pattern 默认文本（可含占位符）
     * @return 占位符已清空的文本；{@code pattern} 为 {@code null} 时返回 {@code null}
     */
    public static String formatEmpty(String pattern) {
        if (pattern == null) {
            return null;
        }
        int count = maxArgumentIndex(pattern) + 1;
        if (count <= 0) {
            return pattern;
        }
        Object[] blanks = new Object[count];
        for (int i = 0; i < count; i++) {
            blanks[i] = "";
        }
        try {
            return MessageFormat.format(pattern, blanks);
        } catch (RuntimeException e) {
            // {0,number} 等格式类型无法用空串填充（以及模式本身非法）时，退化为按元素删除占位符
            return erasePlaceholders(pattern);
        }
    }

    /**
     * 扫描出最大占位符序号（{@code {n}} / {@code {n,type,style}} 中的 n）；无占位符返回 -1。
     *
     * <p>不区分引号区：引号内的 {@code {n}} 会被多算，但多出来的空串参数不影响 {@link MessageFormat} 结果。</p>
     */
    private static int maxArgumentIndex(String pattern) {
        int max = -1;
        int length = pattern.length();
        int index = 0;
        while (index < length) {
            if (pattern.charAt(index) != '{') {
                index++;
                continue;
            }
            int cursor = index + 1;
            int number = 0;
            boolean hasDigit = false;
            while (cursor < length && pattern.charAt(cursor) >= '0' && pattern.charAt(cursor) <= '9') {
                number = number * 10 + (pattern.charAt(cursor) - '0');
                hasDigit = true;
                cursor++;
            }
            if (hasDigit && number > max) {
                max = number;
            }
            index = cursor;
        }
        return max;
    }

    /**
     * 兜底：删除未处于引号区内的 {@code {...}} 元素，其余字符（含引号）原样保留。
     */
    private static String erasePlaceholders(String pattern) {
        StringBuilder out = new StringBuilder(pattern.length());
        int length = pattern.length();
        int index = 0;
        boolean quoted = false;
        while (index < length) {
            char current = pattern.charAt(index);
            if (current == '\'') {
                if (index + 1 < length && pattern.charAt(index + 1) == '\'') {
                    out.append('\'');
                    index += 2;
                    continue;
                }
                quoted = !quoted;
                out.append(current);
                index++;
                continue;
            }
            if (current == '{' && !quoted) {
                int end = pattern.indexOf('}', index + 1);
                index = end < 0 ? length : end + 1;
                continue;
            }
            out.append(current);
            index++;
        }
        return out.toString();
    }
}
