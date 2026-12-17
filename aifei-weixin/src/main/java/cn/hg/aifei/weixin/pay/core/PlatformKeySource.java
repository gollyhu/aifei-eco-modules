/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.pay.core;

import java.security.PublicKey;

/**
 * 平台验签公钥数据源：按应答 / 回调头 {@code Wechatpay-Serial} 取平台公钥。
 *
 * <p>生产实现为 {@link PlatformCertKeySource}（自动下载平台证书）；也可直接持有
 * 微信支付公钥（pub_key.pem）做静态实现。
 */
public interface PlatformKeySource {

    /**
     * @param serialNo 平台证书 / 公钥序列号
     * @return 对应公钥；未知序列号返回 {@code null}（调用方以验签失败处理）
     */
    PublicKey getBySerial(String serialNo);
}
