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
 * 并读取签名相关请求头，故对外暴露 {@code path()} / {@code header(String)} / {@code headers()}，
 * 且桥接实例绑定当前请求。</p>
 */
public interface PayIo {

    String path();

    String param(String name);

    Map<String, String> params();

    String header(String name);

    Map<String, String> headers();

    String body();

    /**
     * 写回回调应答。
     *
     * @param status   HTTP 状态码
     * @param response 应答体
     */
    void reply(int status, String response);
}
