/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import java.util.Map;

/**
 * 通道验签器：公共验签入口与 Handler 共用的内部契约。
 */
public interface PayChannelVerifier {

    /**
     * 校验回调报文签名，不改入参。
     *
     * @param merchantId 商户 / 应用标识
     * @param params     回调报文参数
     * @return 通过为 {@code true}
     */
    boolean verify(String merchantId, Map<String, String> params);
}
