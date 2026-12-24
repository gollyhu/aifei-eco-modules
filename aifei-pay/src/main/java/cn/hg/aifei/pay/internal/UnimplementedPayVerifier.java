/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import java.util.Map;

/**
 * 未落地通道的验签器占位：验签一律失败。
 */
public final class UnimplementedPayVerifier implements PayChannelVerifier {

    /**
     * 恒返回 {@code false}：未落地通道不接受任何回调。
     */
    @Override
    public boolean verify(String merchantId, Map<String, String> params) {
        return false;
    }
}
