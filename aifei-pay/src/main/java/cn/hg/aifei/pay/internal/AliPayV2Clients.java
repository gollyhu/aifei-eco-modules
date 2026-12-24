/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import cn.hg.aifei.pay.PayException;
import com.alipay.api.AlipayClient;
import com.ijpay.alipay.AliPayApiConfig;

/**
 * 支付宝 V2 客户端缓存：按通道配置构建并复用唯一的 {@link AlipayClient}。
 */
public final class AliPayV2Clients {

    private final PayConfig config;

    private final Object lock = new Object();

    private volatile AlipayClient client;

    /**
     * @param config 配置域
     */
    public AliPayV2Clients(PayConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        this.config = config;
    }

    /**
     * 预建通道的 V2 客户端，把内核构造动作集中在装配期。
     */
    public void preload() {
        client(config.app().appId());
    }

    /**
     * 取通道的 V2 客户端，缺失时构建并缓存。
     *
     * @param appId 商户 / 应用标识，空白取通道默认商户
     * @return 通道独占的客户端实例
     */
    public AlipayClient client(String appId) {
        config.resolve(appId);
        AlipayClient cached = client;
        if (cached != null) {
            return cached;
        }
        synchronized (lock) {
            if (client == null) {
                client = build(config.app());
            }
            return client;
        }
    }

    /**
     * 构建 V2 客户端。
     *
     * @param app 应用配置
     * @return 客户端实例
     */
    private static AlipayClient build(PayAppConfig app) {
        PayDeps.requireV2Kernel();
        AliPayApiConfig apiConfig = AliPayApiConfig.builder()
                .setAppId(app.appId())
                .setPrivateKey(app.privateKey())
                .setServiceUrl(app.gatewayUrl())
                .setCharset(app.charset())
                .setSignType(app.signType());
        try {
            if (app.certMode()) {
                apiConfig.setCertModel(true)
                        .setAppCertContent(app.appCert())
                        .setAliPayCertContent(verifyContent(app, true))
                        .setAliPayRootCertContent(app.rootCert())
                        .buildByCertContent();
            } else {
                apiConfig.setAliPayPublicKey(verifyContent(app, false)).build();
            }
        } catch (Exception e) {
            throw new PayException("支付宝 V2 客户端构建失败：" + app.appId(), e);
        }
        AlipayClient created = apiConfig.getAliPayClient();
        if (created == null) {
            throw new PayException("支付宝 V2 客户端构建失败：" + app.appId());
        }
        return created;
    }

    /**
     * 取第一个指定类型的验签凭据内容，用于构建 V2 客户端。
     *
     * @param app  应用配置
     * @param cert 取证书类型（{@code true}）还是公钥类型
     * @return 凭据内容
     */
    private static String verifyContent(PayAppConfig app, boolean cert) {
        for (PayVerifyKey key : app.verifyKeys()) {
            if ((key.type() == PayVerifyKey.Type.CERT) == cert) {
                return key.certContent();
            }
        }
        throw new PayException("支付宝 V2 验签凭据缺失：" + app.appId());
    }
}
