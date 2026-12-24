/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import com.ijpay.core.IJPayHttpResponse;
import com.ijpay.xpay.PayUrl;
import java.util.Map;

/**
 * XPay 通道客户端：透传 {@code PayApi#exePost(String, PayUrl, Map)} 入口。
 *
 * <p>入参与返回值即 IJPay 原生对象；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；IJPay 原生异常原样外抛。</p>
 */
public interface XpayClient extends IjpayClient {

    /**
     * 执行 XPay 接口调用。
     *
     * @param serverUrl 渠道网关地址
     * @param url       渠道接口枚举（取值见 {@code WxPayUrlEnum} / {@code AliPayUrlEnum}）
     * @param params    原生请求参数
     * @return IJPay 原生 HTTP 响应
     */
    IJPayHttpResponse exePost(String serverUrl, PayUrl url, Map<String, String> params);
}
