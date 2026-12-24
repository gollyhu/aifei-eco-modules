/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.aifei;

import java.util.Map;

/**
 * 回调传输桥接：由接入方适配实际 HTTP 容器，桥接实例绑定当前请求。
 *
 * <p>回调路径形如 {@code /ijpay/notify/<通道名>}；Handler 经 {@link #body()} 与 {@link #headers()}
 * 读取原始报文与签名相关请求头，经 {@link #reply(int, String)} 写回应答。</p>
 */
public interface IjpayIo {

    /**
     * @return 请求路径，形如 {@code /ijpay/notify/<通道名>}
     */
    String path();

    /**
     * @param name 参数名
     * @return 查询参数值，缺失为 {@code null}
     */
    String param(String name);

    /**
     * @return 查询参数表，永不为 {@code null}
     */
    Map<String, String> params();

    /**
     * @return 请求头表，永不为 {@code null}
     */
    Map<String, String> headers();

    /**
     * @return 原始报文体，无报文体时为 {@code null}
     */
    String body();

    /**
     * 写回回调应答。
     *
     * @param status   HTTP 状态码
     * @param response 应答体，可为空串
     */
    void reply(int status, String response);
}
