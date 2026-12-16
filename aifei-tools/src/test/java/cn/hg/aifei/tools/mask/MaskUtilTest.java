/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.mask;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

/**
 * 脱敏通用打码工具测试。
 *
 * <p>覆盖：通用 mask 的左右保留位与自定义掩码字符、null/空串统一口径、
 * 负数 keep 抛异常；九条具名默认规则依赖注册表，测试见 `MaskKitTest`。</p>
 */
public class MaskUtilTest {

    @Test
    public void genericMask_keepLeftAndRight() {
        assertEquals("138****8000", MaskUtil.mask("13800138000", 3, 4));
        assertEquals("ab****gh", MaskUtil.mask("abcdefgh", 2, 2));
        assertEquals("abcd", MaskUtil.mask("abcd", 2, 2)); // 保留位合计超过长度
    }

    @Test
    public void genericMask_customMaskChar() {
        assertEquals("138####8000", MaskUtil.mask("13800138000", 3, 4, '#'));
    }

    @Test
    public void genericMask_nullToNull_emptyToEmpty() {
        assertNull(MaskUtil.mask(null, 3, 4));
        assertNull(MaskUtil.mask(null, 3, 4, '#'));
        assertEquals("", MaskUtil.mask("", 3, 4));
        assertEquals("", MaskUtil.mask("", 3, 4, '#'));
    }

    @Test
    public void negativeKeep_throwsMaskException() {
        assertNegativeKeep(-1, 0);
        assertNegativeKeep(0, -1);
        assertNegativeKeep(-2, -3);
    }

    // ---------------------------------------------------------------- 工具

    private static void assertNegativeKeep(int left, int right) {
        try {
            MaskUtil.mask("abcdef", left, right);
            fail("keepLeft/keepRight 为负应抛 MaskException");
        } catch (MaskException e) {
            assertEquals("mask: keepLeft and keepRight must not be negative", e.getMessage());
        }
    }
}
