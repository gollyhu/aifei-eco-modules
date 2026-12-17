/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * 验签凭据选择的唯一定义点：V3 / V2 两个验签器共用同一套「本次报文要尝试哪些凭据」规则。
 *
 * <p>证书模式且报文带 {@code alipay_cert_sn} 时只尝试序列号相等者，无匹配即整体失败
 * （普通公钥凭据也不参与）；报文未带序列号时，仅当只有一张证书可直接使用，
 * 多张证书无法确定归属，交回失败。</p>
 */
public final class PayVerifyKeys {

    private PayVerifyKeys() {
    }

    /**
     * 选出本次报文要尝试的凭据。
     *
     * @param app        应用配置
     * @param certSnText 报文中的证书序列号，可为 {@code null}
     * @return 待尝试的凭据列表（空表示无法确定或不匹配）
     */
    public static List<PayVerifyKey> candidates(PayAppConfig app, String certSnText) {
        List<PayVerifyKey> plainKeys = new ArrayList<PayVerifyKey>();
        List<PayVerifyKey> certKeys = new ArrayList<PayVerifyKey>();
        for (PayVerifyKey key : app.verifyKeys()) {
            if (key.type() == PayVerifyKey.Type.CERT) {
                certKeys.add(key);
            } else {
                plainKeys.add(key);
            }
        }
        if (certKeys.isEmpty()) {
            return plainKeys;
        }
        String certSn = certSnText == null ? "" : certSnText.trim();
        if (certSn.isEmpty()) {
            if (certKeys.size() == 1) {
                plainKeys.add(certKeys.get(0));
            }
            return plainKeys;
        }
        boolean matched = false;
        for (PayVerifyKey certKey : certKeys) {
            if (certSn.equalsIgnoreCase(certKey.certSn())) {
                plainKeys.add(certKey);
                matched = true;
            }
        }
        return matched ? plainKeys : new ArrayList<PayVerifyKey>();
    }
}
