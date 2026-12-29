/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

/**
 * 运行态故障：建连失败、传输错误、协议错误、心跳超时与端口绑定失败都用本类型表达。
 *
 * <p>用户错误（参数为 {@code null}、取值越界、连接未就绪等）不与本类型混用，分别抛
 * {@link IllegalArgumentException} 与 {@link IllegalStateException}。底层故障一律包装为 {@code cause} 保留，
 * 异常消息中不含任何第三方类型名。</p>
 */
public class WebSocketException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 用消息构造异常。
     *
     * @param message 异常消息
     */
    public WebSocketException(String message) {
        super(message);
    }

    /**
     * 用消息与原因构造异常。
     *
     * @param message 异常消息
     * @param cause 底层故障
     */
    public WebSocketException(String message, Throwable cause) {
        super(message, cause);
    }
}
