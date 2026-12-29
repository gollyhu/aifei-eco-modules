/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import cn.hg.aifei.sms.SmsException;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 依赖缺失测试：以隔离类加载器模拟 sms4j 缺失，断言可读异常而非裸 NoClassDefFoundError。
 */
public class DependencyMissingTest {

    /** 隔离类加载器探测不到 sms4j 时抛含坐标与引入提示的模块异常。 */
    @Test
    public void missingSms4jThrowsReadableSmsException() {
        ClassLoader isolated = new ClassLoader(null) {
        };
        try {
            SmsDeps.requireSms4j(isolated);
            fail("sms4j 缺失应抛异常");
        } catch (Throwable e) {
            assertTrue("应抛模块异常", e instanceof SmsException);
            assertTrue("不得裸抛 NoClassDefFoundError 等错误", !(e instanceof Error));
            assertEquals("sms: org.dromara.sms4j:sms4j-core:3.3.6 is required, add it to your dependencies",
                    e.getMessage());
        }
    }

    /** 依赖存在时探测通过。 */
    @Test
    public void availableSms4jPassesProbe() {
        SmsDeps.requireSms4j();
    }
}
