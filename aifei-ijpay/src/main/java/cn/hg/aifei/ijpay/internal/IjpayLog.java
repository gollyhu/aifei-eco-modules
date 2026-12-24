/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.aifei.log.Log;

/**
 * 模块自身日志记录的唯一出现点：所有告警经本类转发到 {@code cn.aifei.log.Log}。
 *
 * <p>日志内容只含通道名与接口语义，不含报文原文与凭据。</p>
 */
public final class IjpayLog {

    private IjpayLog() {
    }

    /**
     * 记录一条告警。
     *
     * @param message 脱敏后的消息文本
     */
    public static void warn(String message) {
        Log.get(IjpayLog.class).warn(message);
    }
}
