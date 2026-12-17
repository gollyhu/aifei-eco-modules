/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.pay.core;

/**
 * 支付接口 HTTP 响应：状态码 / 响应体。非 2xx 不在传输层抛错
 * （V3 错误信息随非 2xx + JSON body 下发，由调用方判别）。
 */
public class PayHttpResponse {

    private final int statusCode;
    private final String body;

    public PayHttpResponse(int statusCode, String body) {
        this.statusCode = statusCode;
        this.body = body;
    }

    public boolean is2xx() {
        return statusCode >= 200 && statusCode < 300;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getBody() {
        return body;
    }
}
