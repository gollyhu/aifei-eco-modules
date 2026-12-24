/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

/**
 * 支付模块的统一异常：模块自身判定的失败（配置非法、未装配、通道不存在、依赖缺失、验签失败、入参为空）一律抛出本类型。
 *
 * <p>IJPay 与渠道 SDK 的原生异常原样透传，不收敛为本类型；本类型不设错误码，
 * 错误码与错误消息来自原生异常或原生响应。</p>
 */
public class IjpayException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 只带消息构造。
     *
     * @param message 脱敏后的可读消息
     */
    public IjpayException(String message) {
        super(message);
    }

    /**
     * 带消息与成因构造。
     *
     * @param message 脱敏后的可读消息
     * @param cause   原始异常，仅用于排查，不进入消息文本
     */
    public IjpayException(String message, Throwable cause) {
        super(message, cause);
    }
}
