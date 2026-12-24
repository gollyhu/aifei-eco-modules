/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.Alipay3Client;
import cn.hg.aifei.ijpay.internal.AlipayChannelConfig;
import cn.hg.aifei.ijpay.internal.AlipayVerifyKey;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.alipay.v3.ApiClient;
import com.alipay.v3.ApiException;
import com.alipay.v3.model.AlipayTradePrecreateModel;
import com.alipay.v3.model.AlipayTradePrecreateResponseModel;
import com.alipay.v3.model.AlipayTradeQueryModel;
import com.alipay.v3.model.AlipayTradeQueryResponseModel;
import com.alipay.v3.model.AlipayTradeRefundModel;
import com.alipay.v3.model.AlipayTradeRefundResponseModel;
import com.alipay.v3.util.AlipaySignature;
import com.alipay.v3.util.GenericExecuteApi;
import com.alipay.v3.util.model.AlipayConfig;
import com.ijpay.alipay.v3.AliPayTradeApi;
import java.util.Map;

/**
 * 支付宝 V3 通道：显式构造通道独占的 {@link ApiClient}（{@link AliPayTradeApi} / {@link GenericExecuteApi}），
 * 交易入口透传开放平台 V3 SDK 原生模型，验签委托 {@link AlipaySignature}。
 *
 * <p>不使用进程级默认客户端与静态多应用注册表；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class Alipay3Channel implements Alipay3Client, IjpayVerifier {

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

    private final String channelName;

    private final AlipayChannelConfig config;

    private final Api api;

    /**
     * 装配期构造：按通道配置创建通道独占的交易委托（不联网）。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public Alipay3Channel(String channelName, AlipayChannelConfig config) {
        this(channelName, config, realApi(config));
    }

    /**
     * 测试注入构造：接受可替换的交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    Alipay3Channel(String channelName, AlipayChannelConfig config, Api api) {
        if (channelName == null || channelName.trim().isEmpty()) {
            throw new IllegalArgumentException("channelName 不能为空");
        }
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        if (api == null) {
            throw new IllegalArgumentException("api 不能为 null");
        }
        this.channelName = channelName;
        this.config = config;
        this.api = api;
    }

    /**
     * @return 通道名
     */
    @Override
    public String channelName() {
        return channelName;
    }

    /**
     * 当面付扫码预下单。
     *
     * @param model 原生下单模型
     * @return 原生响应模型
     * @throws ApiException SDK 原生异常
     */
    @Override
    public AlipayTradePrecreateResponseModel precreate(AlipayTradePrecreateModel model) throws ApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        return api.precreate(model);
    }

    /**
     * 查单。
     *
     * @param model 原生查单模型
     * @return 原生响应模型
     * @throws ApiException SDK 原生异常
     */
    @Override
    public AlipayTradeQueryResponseModel query(AlipayTradeQueryModel model) throws ApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        return api.query(model);
    }

    /**
     * 退款。
     *
     * @param model 原生退款模型
     * @return 原生响应模型
     * @throws ApiException SDK 原生异常
     */
    @Override
    public AlipayTradeRefundResponseModel refund(AlipayTradeRefundModel model) throws ApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        return api.refund(model);
    }

    /**
     * 页面类下单：走通道独占的 {@link GenericExecuteApi}，避免进程级默认客户端串扰。
     *
     * @param apiMethod  开放平台接口方法名
     * @param httpMethod {@code GET} 返回跳转 URL，{@code POST} 返回自提交表单 HTML
     * @param bizParams  业务参数
     * @return 原生载荷字符串
     * @throws ApiException SDK 原生异常
     */
    @Override
    public String pagePay(String apiMethod, String httpMethod, Map<String, Object> bizParams) throws ApiException {
        if (apiMethod == null) {
            throw IjpayErrors.nullParam("apiMethod");
        }
        if (httpMethod == null) {
            throw IjpayErrors.nullParam("httpMethod");
        }
        if (bizParams == null) {
            throw IjpayErrors.nullParam("bizParams");
        }
        return api.pageExecute(apiMethod, httpMethod, bizParams);
    }

    /**
     * 验签：任一候选凭据通过即通过，单个凭据校验异常只淘汰该凭据、不中断轮换。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 验签通过为 {@code true}
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        IjpayDeps.requireAlipay3();
        Map<String, String> params = IjpayForms.parse(body);
        if (IjpayConfig.isBlank(params.get(PARAM_SIGN))) {
            return false;
        }
        String signType = params.get(PARAM_SIGN_TYPE);
        if (!IjpayConfig.isBlank(signType) && !SIGN_TYPE.equalsIgnoreCase(signType.trim())) {
            return false;
        }
        for (AlipayVerifyKey key : config.candidates(params.get(PARAM_ALIPAY_CERT_SN))) {
            if (matches(key, params)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 回调参数表：按表单 / XML 报文解析。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 参数表
     */
    @Override
    public Map<String, String> params(String body, Map<String, String> headers) {
        return IjpayForms.parse(body);
    }

    /**
     * 用单个凭据校验一次。
     *
     * @param key    验签凭据
     * @param params 报文参数
     * @return 通过为 {@code true}；该凭据校验异常时为 {@code false}
     */
    @SuppressWarnings("deprecation")
    private static boolean matches(AlipayVerifyKey key, Map<String, String> params) {
        try {
            return AlipaySignature.rsaCheckV1(IjpayForms.copy(params), key.publicKeyText(), CHARSET, SIGN_TYPE);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 校验配置后创建真实交易委托。
     *
     * @param config 通道配置
     * @return 交易委托
     */
    private static Api realApi(AlipayChannelConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        return new RealApi(config);
    }

    /**
     * 交易委托契约：封装对 {@link AliPayTradeApi} 与 {@link GenericExecuteApi} 的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 当面付扫码预下单。
         *
         * @param model 原生下单模型
         * @return 原生响应模型
         * @throws ApiException SDK 原生异常
         */
        AlipayTradePrecreateResponseModel precreate(AlipayTradePrecreateModel model) throws ApiException;

        /**
         * 查单。
         *
         * @param model 原生查单模型
         * @return 原生响应模型
         * @throws ApiException SDK 原生异常
         */
        AlipayTradeQueryResponseModel query(AlipayTradeQueryModel model) throws ApiException;

        /**
         * 退款。
         *
         * @param model 原生退款模型
         * @return 原生响应模型
         * @throws ApiException SDK 原生异常
         */
        AlipayTradeRefundResponseModel refund(AlipayTradeRefundModel model) throws ApiException;

        /**
         * 页面类下单。
         *
         * @param apiMethod  开放平台接口方法名
         * @param httpMethod HTTP 方法
         * @param bizParams  业务参数
         * @return 原生载荷字符串
         * @throws ApiException SDK 原生异常
         */
        String pageExecute(String apiMethod, String httpMethod, Map<String, Object> bizParams) throws ApiException;
    }

    /**
     * 真实交易委托：每个通道独占一套 {@link AliPayTradeApi} 与 {@link GenericExecuteApi} 实例。
     */
    static final class RealApi implements Api {

        private final AliPayTradeApi tradeApi;

        private final GenericExecuteApi pageApi;

        RealApi(AlipayChannelConfig config) {
            ApiClient client = buildClient(config);
            this.tradeApi = new AliPayTradeApi(client);
            this.pageApi = new GenericExecuteApi(client);
        }

        @Override
        public AlipayTradePrecreateResponseModel precreate(AlipayTradePrecreateModel model) throws ApiException {
            return tradeApi.precreate(model);
        }

        @Override
        public AlipayTradeQueryResponseModel query(AlipayTradeQueryModel model) throws ApiException {
            return tradeApi.query(model);
        }

        @Override
        public AlipayTradeRefundResponseModel refund(AlipayTradeRefundModel model) throws ApiException {
            return tradeApi.refund(model);
        }

        @Override
        public String pageExecute(String apiMethod, String httpMethod, Map<String, Object> bizParams)
                throws ApiException {
            return pageApi.pageExecute(apiMethod, httpMethod, bizParams);
        }

        /**
         * 构建通道独占的 {@link ApiClient}：显式网关、超时与凭据。
         *
         * @param config 通道配置
         * @return 客户端实例
         */
        private static ApiClient buildClient(AlipayChannelConfig config) {
            ApiClient client = new ApiClient();
            client.setBasePath(config.gatewayUrl());
            client.setConnectTimeout(config.connectTimeout());
            client.setReadTimeout(config.readTimeout());
            AlipayConfig alipayConfig = new AlipayConfig();
            alipayConfig.setAppId(config.appId());
            alipayConfig.setPrivateKey(config.privateKey());
            if (config.certMode()) {
                alipayConfig.setAppCertContent(config.appCert());
                alipayConfig.setAlipayPublicCertContent(config.firstCertContent());
                alipayConfig.setRootCertContent(config.rootCert());
            } else {
                alipayConfig.setAlipayPublicKey(config.firstKeyPublicKey());
            }
            try {
                client.setAlipayConfig(alipayConfig);
            } catch (ApiException e) {
                throw IjpayErrors.channelInitFailed(config.channelName(), e);
            }
            return client;
        }
    }
}
