/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.client;

import cn.hg.aifei.ijpay.IjpayClient;
import java.util.Map;

/**
 * 银联通道客户端：透传 {@code UnionPayApi#execution(String, Map)} 入口。
 *
 * <p>请求参数由调用方按 IJPay 原生要求组装（动作由 {@code service} 参数决定）；入参为 {@code null} 时抛
 * {@code IjpayException("支付入参不能为 null：<param>")}；IJPay 原生异常原样外抛。</p>
 */
public interface UnionpayClient extends IjpayClient {

    /**
     * 执行银联接口调用。
     *
     * @param gatewayUrl 渠道网关地址
     * @param params     原生请求参数
     * @return 渠道原生响应文本
     */
    String execution(String gatewayUrl, Map<String, String> params);
}
