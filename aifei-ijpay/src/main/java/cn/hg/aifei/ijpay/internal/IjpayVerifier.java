/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import java.util.Map;

/**
 * 通道验签与参数表契约：每个通道实现同时承担客户端与验签器职责。
 *
 * <p>实现必须是纯函数：不修改入参、不写缓存、不产生副作用，同一入参重复调用结果恒等。</p>
 */
public interface IjpayVerifier {

    /**
     * 校验回调报文签名。
     *
     * @param body    渠道原生原始报文
     * @param headers 报文头（可为空表，不修改）
     * @return 验签通过为 {@code true}
     */
    boolean verify(String body, Map<String, String> headers);

    /**
     * 从原始报文构造回调参数表（JSON 渠道含写入后的标准键）。
     *
     * @param body    渠道原生原始报文
     * @param headers 报文头（可为空表，不修改）
     * @return 参数表
     */
    Map<String, String> params(String body, Map<String, String> headers);
}
