/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.pay.internal;

import com.alipay.v3.ApiClient;
import com.alipay.v3.ApiException;
import com.alipay.v3.util.GenericExecuteApi;
import com.alipay.v3.util.model.AlipayConfig;
import java.util.Locale;

/**
 * {@code ApiClient} 与 {@code GenericExecuteApi} 的构建与缓存：每个通道独占一套实例。
 *
 * <p>不使用进程级默认客户端，也不使用静态多应用注册表——否则多通道会互相覆盖网关与凭据。
 * 缓存是「装配期一次建成、调用期只读」的形态，因此网关与凭据在同一进程内不可变。</p>
 */
public final class AliPayV3Clients {

    private final PayConfig config;

    private final Object lock = new Object();

    /**
     * 通道独占的客户端实例（延迟构建）。
     */
    private volatile ApiClient apiClient;

    /**
     * 通道独占的页面接口实例（H5 / PC 下单必须走它，才有多通道隔离）。
     */
    private volatile GenericExecuteApi pageApi;

    /**
     * @param config 配置域
     */
    public AliPayV3Clients(PayConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        this.config = config;
    }

    /**
     * 预建客户端与页面接口：装配期把内核类型的构造动作集中完成，避免调用期首次构造失败。
     */
    public void preload() {
        String appId = config.app().appId();
        apiClient(appId);
        pageApi(appId);
    }

    /**
     * 取客户端，缺失时构建并缓存。
     *
     * @param appId 商户 / 应用标识，空白取通道默认商户
     * @return 通道独占的客户端实例
     */
    public ApiClient apiClient(String appId) {
        config.resolve(appId);
        ApiClient cached = apiClient;
        if (cached != null) {
            return cached;
        }
        synchronized (lock) {
            if (apiClient == null) {
                apiClient = build(config.app());
            }
            return apiClient;
        }
    }

    /**
     * 取页面接口，缺失时构建并缓存。
     *
     * @param appId 商户 / 应用标识，空白取通道默认商户
     * @return 通道独占的页面接口实例
     */
    public GenericExecuteApi pageApi(String appId) {
        ApiClient client = apiClient(appId);
        GenericExecuteApi cached = pageApi;
        if (cached != null) {
            return cached;
        }
        synchronized (lock) {
            if (pageApi == null) {
                pageApi = new GenericExecuteApi(client);
            }
            return pageApi;
        }
    }

    /**
     * 构建通道客户端。
     *
     * @param app 应用配置
     * @return 客户端实例
     */
    private ApiClient build(PayAppConfig app) {
        ApiClient client = new ApiClient();
        client.setBasePath(app.gatewayUrl());
        client.setConnectTimeout(app.connectTimeout());
        client.setReadTimeout(app.readTimeout());
        AlipayConfig alipayConfig = new AlipayConfig();
        alipayConfig.setAppId(app.appId());
        alipayConfig.setPrivateKey(app.privateKey());
        if (app.certMode()) {
            alipayConfig.setAppCertContent(app.appCert());
            alipayConfig.setAlipayPublicCertContent(firstCertContent(app));
            alipayConfig.setRootCertContent(app.rootCert());
        } else {
            alipayConfig.setAlipayPublicKey(app.verifyKeys().get(0).publicKeyText());
        }
        try {
            client.setAlipayConfig(alipayConfig);
        } catch (ApiException e) {
            throw PayErrors.kernelFailure("初始化 ApiClient", e);
        }
        return client;
    }

    /**
     * 取第一个证书类型凭据的证书内容，用于证书模式下单时的支付宝公钥证书注入。
     *
     * @param app 应用配置
     * @return 证书内容
     */
    private static String firstCertContent(PayAppConfig app) {
        for (PayVerifyKey key : app.verifyKeys()) {
            if (key.type() == PayVerifyKey.Type.CERT) {
                return key.certContent();
            }
        }
        throw PayErrors.invalidConfig(PayConfig.CHANNEL_PREFIX + app.appId() + ".verify.0.type",
                PayVerifyKey.Type.CERT.name().toLowerCase(Locale.ROOT),
                "证书模式下单要求至少配置一组 cert 类型的验签凭据");
    }
}
