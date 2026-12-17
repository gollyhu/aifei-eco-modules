/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.aifei;

/**
 * 测试探针：把包级诊断访问器 {@link SmsHandler#lastListenerError()} 暴露给跨包用例。
 */
public final class HandlerProbe {

    private HandlerProbe() {
    }

    /**
     * @param handler 回执 Handler
     * @return 最近一次监听器异常（无则为 {@code null}）
     */
    public static Throwable lastListenerError(SmsHandler<?, ?> handler) {
        return handler.lastListenerError();
    }
}
