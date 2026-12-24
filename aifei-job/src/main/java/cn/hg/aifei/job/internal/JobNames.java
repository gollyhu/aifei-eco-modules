/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import java.lang.reflect.Method;

/**
 * 任务名的唯一定义点：任务名 = {@code 类全名#方法名}（如 {@code com.acme.OrderJob#clean}）。本类虽只有一个主代码
 * 调用点（{@code JobScanner}），但<b>刻意不内联</b>：任务名是 {@code JobKit.names()} / {@code state()} 的 key、
 * 事件取值与全部错误消息的定位口径，散回调用方会出现多处拼字符串；格式另有 {@code JobNamesTest} 直测。
 */
public final class JobNames {

    /** 类全名与方法名之间的分隔符。 */
    private static final String SEPARATOR = "#";

    /** 禁止创建工具类实例。 */
    private JobNames() {
    }

    /** 取方法对应的任务名；同名重载方法得到相同任务名，随后在任务表构造期按重名判失败（不静默去重）。 */
    public static String of(Method method) {
        return method.getDeclaringClass().getName() + SEPARATOR + method.getName();
    }
}
