/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.aifei;

import java.util.Map;

/**
 * 回调传输桥接：由接入方适配实际 HTTP 容器。
 *
 * <p>与 SMS 的 {@code SmsIo} 同用 {@code reply} 写回应答；差异在于支付需按回调路径中的通道名路由、
 * 并读取签名相关请求头，故对外暴露 {@code path()} 与 {@code headers()}，且桥接实例绑定当前请求。</p>
 */
public interface PayIo {

    /**
     * @return 请求路径，形如 {@code /pay/notify/<通道名>}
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
     * @param response 应答体
     */
    void reply(int status, String response);
}
