/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal.sms4j;

import java.util.function.Function;
import org.dromara.sms4j.api.SmsBlend;
import org.dromara.sms4j.api.universal.SupplierConfig;

/**
 * demo 桥接类：与适配层同包（split package），直接调用包级 mock 注入点与依赖探测入口，<b>不使用反射</b>。
 *
 * <p>命名以 {@code Demo} 前缀标明仅随示例工程编译、不进入库 JAR；生产代码不得依赖本类。</p>
 */
public final class DemoSmsMockBridge {

    private DemoSmsMockBridge() {
    }

    /**
     * 替换 sms4j 构建函数（mock 注入点）；传 {@code null} 恢复默认真实工厂。
     *
     * @param factory 构建函数
     */
    public static void installBlendFactory(Function<SupplierConfig, SmsBlend> factory) {
        SmsBlendFactory.setBlendFactory(factory);
    }

    /**
     * 以指定类加载器执行依赖探测。
     *
     * @param loader 类加载器
     * @throws cn.hg.aifei.sms.SmsException sms4j 缺失
     */
    public static void requireSms4j(ClassLoader loader) {
        SmsDeps.requireSms4j(loader);
    }

    /**
     * 以当前类加载器执行依赖探测。
     *
     * @throws cn.hg.aifei.sms.SmsException sms4j 缺失
     */
    public static void requireSms4j() {
        SmsDeps.requireSms4j();
    }
}
