/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import com.alipay.api.internal.util.AlipaySignature;
import java.util.Map;

/**
 * 支付宝 V2 验签器（{@link PayChannelVerifier} 的 V2 实现）：使用 alipay-sdk-java 4.x 的
 * {@code rsaCheckV1}；与 {@link AliPayV3Verifier} 对称，候选凭据选择委托 {@link PayVerifyKeys}。
 *
 * <p><b>纯函数</b>：不修改入参、不写缓存、不产生副作用，同一入参重复调用结果恒等。</p>
 */
public final class AliPayV2Verifier implements PayChannelVerifier {

    /**
     * 验签字符集：内核仅支持 UTF-8。
     */
    private static final String CHARSET = "UTF-8";

    /**
     * 验签签名类型：内核仅支持 RSA2。
     */
    private static final String SIGN_TYPE = "RSA2";

    /**
     * 报文键：签名值。
     */
    private static final String PARAM_SIGN = "sign";

    /**
     * 报文键：签名类型。
     */
    private static final String PARAM_SIGN_TYPE = "sign_type";

    /**
     * 报文键：支付宝公钥证书序列号（证书模式通知携带）。
     */
    private static final String PARAM_ALIPAY_CERT_SN = "alipay_cert_sn";

    private final PayConfig config;

    /**
     * @param config 通道配置域（装配期快照，本类只读）
     */
    public AliPayV2Verifier(PayConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        this.config = config;
    }

    /**
     * 验签：任一凭据通过即通过，单个凭据校验异常只淘汰该凭据、不中断轮换。
     *
     * @param merchantId 商户 / 应用标识，空白取通道默认商户
     * @param params     报文参数（本方法不修改它）
     * @return 通过为 {@code true}；签名缺失、签名类型不受支持、凭据不匹配或校验不通过均为 {@code false}
     * @throws cn.hg.aifei.pay.PayException 内核依赖缺失、merchantId 非该通道商户、报文为 {@code null}
     */
    @Override
    public boolean verify(String merchantId, Map<String, String> params) {
        PayDeps.requireV2Kernel();
        PayAppConfig app = config.resolve(merchantId);
        if (params == null) {
            throw PayErrors.verifyFailed(merchantId, "报文参数为 null");
        }
        Map<String, String> copy = PayForms.copy(params);
        if (PayConfig.isBlank(copy.get(PARAM_SIGN))) {
            return false;
        }
        String signType = copy.get(PARAM_SIGN_TYPE);
        if (!PayConfig.isBlank(signType) && !SIGN_TYPE.equalsIgnoreCase(signType.trim())) {
            return false;
        }
        for (PayVerifyKey key : PayVerifyKeys.candidates(app, copy.get(PARAM_ALIPAY_CERT_SN))) {
            if (matches(key, copy)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 用单个凭据校验一次。
     *
     * @param key    验签凭据
     * @param params 报文参数
     * @return 通过为 {@code true}；该凭据校验异常时为 {@code false}
     */
    private static boolean matches(PayVerifyKey key, Map<String, String> params) {
        try {
            return AlipaySignature.rsaCheckV1(PayForms.copy(params), key.publicKeyText(), CHARSET, SIGN_TYPE);
        } catch (Exception e) {
            return false;
        }
    }
}
