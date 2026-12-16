/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.mask;

import cn.hg.aifei.tools.mask.internal.MaskErrors;

/**
 * 无状态脱敏工具：按保留位数通用打码，结果仅由入参决定。
 *
 * <p>九条默认规则的具名脱敏方法读注册表，属 {@link MaskKit} 的有状态门面方法；
 * value 为 null 返回 null、空串返回空串。</p>
 */
public final class MaskUtil {

    private MaskUtil() {
    }

    /**
     * 按保留位数打码，掩码字符为星号。
     *
     * @param value 原值
     * @param keepLeft 左侧保留位数
     * @param keepRight 右侧保留位数
     * @return 脱敏结果；value 为 null 返回 null，空串返回空串
     * @throws MaskException 保留位数为负
     */
    public static String mask(String value, int keepLeft, int keepRight) {
        return mask(value, keepLeft, keepRight, '*');
    }

    /**
     * 按保留位数与指定掩码字符打码。
     *
     * @param value 原值
     * @param keepLeft 左侧保留位数
     * @param keepRight 右侧保留位数
     * @param maskChar 掩码字符
     * @return 脱敏结果；value 为 null 返回 null，空串返回空串
     * @throws MaskException 保留位数为负
     */
    public static String mask(String value, int keepLeft, int keepRight, char maskChar) {
        if (value == null) {
            return null;
        }
        if (value.isEmpty()) {
            return value;
        }
        if (keepLeft < 0 || keepRight < 0) {
            throw MaskErrors.negativeKeep();
        }
        int length = value.length();
        int left = Math.min(keepLeft, length);
        int right = Math.min(keepRight, length - left);
        int middle = length - left - right;
        StringBuilder out = new StringBuilder(length);
        out.append(value, 0, left);
        for (int i = 0; i < middle; i++) {
            out.append(maskChar);
        }
        out.append(value, length - right, length);
        return out.toString();
    }
}
