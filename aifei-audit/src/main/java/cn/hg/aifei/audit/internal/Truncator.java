/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Array;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;

/**
 * 脱敏与截断唯一实现点（非承诺 API）：按参数位剔除 + 长度截断（超限截断而非抛错）。
 *
 * <p>摘要形如 {@code #0=visible;#1=<masked>}，不用 JSON：无需转义逻辑，且「哪些位被剔除」一眼可验。
 * 返回值摘要只记标量文本或容器规模，文件 / 二进制 / 流一律不记内容。</p>
 */
public final class Truncator {

    private static final String MASKED = "<masked>";

    private static final String NULL_VALUE = "<null>";

    private static final String ARGS_OMITTED = "[args omitted]";

    private static final String ELLIPSIS = "...";

    private Truncator() {
    }

    /**
     * @param args      业务方法实参，可为 null 或空
     * @param mask      剔除的参数位（0-based），可为 null
     * @param maxLength 摘要长度上限
     * @return 摘要；无入参时为 {@code null}（不记录）
     */
    public static String summary(Object[] args, int[] mask, int maxLength) {
        if (args == null || args.length == 0) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                builder.append(';');
            }
            builder.append('#').append(i).append('=');
            builder.append(isMasked(mask, i) ? MASKED : render(args[i]));
        }
        return truncate(builder.toString(), maxLength);
    }

    /**
     * 返回值摘要：只记标量文本或容器规模，文件 / 二进制 / 流不记内容。
     *
     * @param value     业务方法返回值，可为 null
     * @param maxLength 摘要长度上限
     * @return 摘要；无返回值、上限非正、内容不可记时为 {@code null}（不记录，也不用 args 占位串）
     */
    public static String out(Object value, int maxLength) {
        if (value == null) {
            return null;
        }
        if (maxLength <= 0) {
            return null;
        }
        if (isBinaryOrStream(value)) {
            return null;
        }
        if (value instanceof Collection) {
            return simpleNameOr(value, "Collection") + "[size=" + ((Collection<?>) value).size() + "]";
        }
        if (value instanceof Map) {
            return simpleNameOr(value, "Map") + "[size=" + ((Map<?, ?>) value).size() + "]";
        }
        if (value.getClass().isArray()) {
            return componentName(value) + "[size=" + Array.getLength(value) + "]";
        }
        return truncate(String.valueOf(value), maxLength);
    }

    /**
     * @param text      原文，可为 null
     * @param maxLength 长度上限；{@code <= 0} 返回 {@code [args omitted]}（out 与 entry 调用前已自行挡掉非正上限）
     * @return 截断后的文本
     */
    public static String truncate(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        if (maxLength <= 0) {
            return ARGS_OMITTED;
        }
        if (text.length() > maxLength) {
            if (maxLength <= ELLIPSIS.length()) {
                return text.substring(0, maxLength);
            }
            return text.substring(0, maxLength - ELLIPSIS.length()) + ELLIPSIS;
        }
        return text;
    }

    private static String render(Object arg) {
        return arg == null ? NULL_VALUE : String.valueOf(arg);
    }

    private static boolean isMasked(int[] mask, int index) {
        if (mask == null) {
            return false;
        }
        for (int i = 0; i < mask.length; i++) {
            if (mask[i] == index) {
                return true;
            }
        }
        return false;
    }

    /**
     * 文件 / 二进制 / 流一律不记内容：判定必须先于数组与容器分支（{@code byte[]} 属二进制）。
     */
    private static boolean isBinaryOrStream(Object value) {
        return value instanceof File
                || value instanceof Path
                || value instanceof byte[]
                || value instanceof ByteBuffer
                || value instanceof InputStream
                || value instanceof OutputStream
                || value instanceof Reader
                || value instanceof Writer;
    }

    private static String simpleNameOr(Object value, String fallback) {
        String name = value.getClass().getSimpleName();
        return name.isEmpty() ? fallback : name;
    }

    private static String componentName(Object array) {
        String name = array.getClass().getComponentType().getSimpleName();
        return name.isEmpty() ? "Object[]" : name;
    }
}
