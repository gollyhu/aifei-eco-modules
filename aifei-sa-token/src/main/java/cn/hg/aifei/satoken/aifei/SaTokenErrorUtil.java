/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.satoken.aifei;

import cn.aifei.aop.Invocation;
import cn.hg.aifei.satoken.spi.SaTokenErrorHandler;
import cn.dev33.satoken.exception.BackResultException;
import cn.dev33.satoken.exception.SaTokenException;
import cn.dev33.satoken.exception.StopMatchException;

/**
 * Sa-Token 异常到 aifei 返回值的转换，唯一定义点。
 */
final class SaTokenErrorUtil {

    /**
     * 把异常转换为 action 的返回值；不归本类处理的异常返回 {@code false} 由调用方原样上抛。
     *
     * @param inv 当前调用上下文
     * @param e 捕获到的异常
     * @param errorHandler 鉴权失败策略
     * @return {@code true} 表示异常已转换完毕，调用方无需再抛出；{@code false} 表示不归本类处理
     */
    static boolean translate(Invocation inv, Throwable e, SaTokenErrorHandler errorHandler) {
        if (e instanceof StopMatchException) {
            return false;
        }
        if (e instanceof BackResultException) {
            inv.setReturnValue(((BackResultException) e).result);
            return true;
        }
        if (e instanceof SaTokenException) {
            // 策略的返回值直接作为 action 返回值，交消费方 IoHandler 渲染；策略自身抛出的异常照常向上传播
            inv.setReturnValue(errorHandler.handle((SaTokenException) e));
            return true;
        }
        return false;
    }

    private SaTokenErrorUtil() {}
}
