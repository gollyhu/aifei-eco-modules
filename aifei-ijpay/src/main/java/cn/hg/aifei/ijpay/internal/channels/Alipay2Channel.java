/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.Alipay2Client;
import cn.hg.aifei.ijpay.internal.AlipayChannelConfig;
import cn.hg.aifei.ijpay.internal.AlipayVerifyKey;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.domain.AlipayTradePagePayModel;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.domain.AlipayTradeWapPayModel;
import com.alipay.api.internal.util.AlipaySignature;
import com.alipay.api.response.AlipayTradePrecreateResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.alipay.api.response.AlipayTradeRefundResponse;
import com.ijpay.alipay.AliPayApi;
import com.ijpay.alipay.AliPayApiConfig;
import java.util.Map;

/**
 * 支付宝 V2 通道：经 {@link AliPayApiConfig} 显式构建通道独占的 {@link AlipayClient}，
 * 只调用 {@link AliPayApi} 带显式客户端的重载，验签委托 {@link AlipaySignature}。
 *
 * <p>不使用读取进程级配置的静态重载；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class Alipay2Channel implements Alipay2Client, IjpayVerifier {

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

    private final AlipayClient client;

    private final Api api;

    /**
     * 装配期构造：按通道配置创建通道独占的 V2 客户端（不联网）。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public Alipay2Channel(String channelName, AlipayChannelConfig config) {
        this(channelName, config, realClient(config), new RealApi());
    }

    /**
     * 测试注入构造：接受可替换的客户端与交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param client      显式客户端（测试替身可传 {@code null}）
     * @param api         交易委托
     */
    Alipay2Channel(String channelName, AlipayChannelConfig config, AlipayClient client, Api api) {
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
        this.client = client;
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
     * @param model     原生下单模型
     * @param notifyUrl 异步回调地址
     * @return 原生响应模型
     * @throws AlipayApiException SDK 原生异常
     */
    @Override
    public AlipayTradePrecreateResponse precreate(AlipayTradePrecreateModel model, String notifyUrl)
            throws AlipayApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        if (notifyUrl == null) {
            throw IjpayErrors.nullParam("notifyUrl");
        }
        return api.precreate(client, model, notifyUrl);
    }

    /**
     * 查单。
     *
     * @param model 原生查单模型
     * @return 原生响应模型
     * @throws AlipayApiException SDK 原生异常
     */
    @Override
    public AlipayTradeQueryResponse query(AlipayTradeQueryModel model) throws AlipayApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        return api.query(client, model);
    }

    /**
     * 退款。
     *
     * @param model 原生退款模型
     * @return 原生响应模型
     * @throws AlipayApiException SDK 原生异常
     */
    @Override
    public AlipayTradeRefundResponse refund(AlipayTradeRefundModel model) throws AlipayApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        return api.refund(client, model);
    }

    /**
     * 手机网站下单。
     *
     * @param model     原生下单模型
     * @param returnUrl 同步跳转地址
     * @param notifyUrl 异步回调地址
     * @return 原生载荷字符串
     * @throws AlipayApiException SDK 原生异常
     */
    @Override
    public String wapPay(AlipayTradeWapPayModel model, String returnUrl, String notifyUrl) throws AlipayApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        if (returnUrl == null) {
            throw IjpayErrors.nullParam("returnUrl");
        }
        if (notifyUrl == null) {
            throw IjpayErrors.nullParam("notifyUrl");
        }
        return api.wapPay(client, model, returnUrl, notifyUrl);
    }

    /**
     * 电脑网站下单。
     *
     * @param model     原生下单模型
     * @param returnUrl 同步跳转地址
     * @param notifyUrl 异步回调地址
     * @return 原生载荷字符串
     * @throws AlipayApiException SDK 原生异常
     */
    @Override
    public String pagePay(AlipayTradePagePayModel model, String returnUrl, String notifyUrl)
            throws AlipayApiException {
        if (model == null) {
            throw IjpayErrors.nullParam("model");
        }
        if (returnUrl == null) {
            throw IjpayErrors.nullParam("returnUrl");
        }
        if (notifyUrl == null) {
            throw IjpayErrors.nullParam("notifyUrl");
        }
        return api.pagePay(client, model, returnUrl, notifyUrl);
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
        IjpayDeps.requireAlipay2();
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
    private static boolean matches(AlipayVerifyKey key, Map<String, String> params) {
        try {
            return AlipaySignature.rsaCheckV1(IjpayForms.copy(params), key.publicKeyText(), CHARSET, SIGN_TYPE);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 校验配置后构建通道独占的 V2 客户端。
     *
     * @param config 通道配置
     * @return 客户端实例
     */
    private static AlipayClient realClient(AlipayChannelConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        AliPayApiConfig apiConfig = AliPayApiConfig.builder()
                .setAppId(config.appId())
                .setPrivateKey(config.privateKey())
                .setServiceUrl(config.gatewayUrl())
                .setCharset(config.charset())
                .setSignType(config.signType());
        try {
            if (config.certMode()) {
                apiConfig.setCertModel(true)
                        .setAppCertContent(config.appCert())
                        .setAliPayCertContent(config.firstCertContent())
                        .setAliPayRootCertContent(config.rootCert())
                        .buildByCertContent();
            } else {
                apiConfig.setAliPayPublicKey(config.firstKeyPublicKey()).build();
            }
        } catch (Exception e) {
            throw IjpayErrors.channelInitFailed(config.channelName(), e);
        }
        return apiConfig.getAliPayClient();
    }

    /**
     * 交易委托契约：封装对 {@link AliPayApi} 带显式客户端重载的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 当面付扫码预下单。
         *
         * @param client    显式客户端
         * @param model     原生下单模型
         * @param notifyUrl 异步回调地址
         * @return 原生响应模型
         * @throws AlipayApiException SDK 原生异常
         */
        AlipayTradePrecreateResponse precreate(AlipayClient client, AlipayTradePrecreateModel model,
                                               String notifyUrl) throws AlipayApiException;

        /**
         * 查单。
         *
         * @param client 显式客户端
         * @param model  原生查单模型
         * @return 原生响应模型
         * @throws AlipayApiException SDK 原生异常
         */
        AlipayTradeQueryResponse query(AlipayClient client, AlipayTradeQueryModel model) throws AlipayApiException;

        /**
         * 退款。
         *
         * @param client 显式客户端
         * @param model  原生退款模型
         * @return 原生响应模型
         * @throws AlipayApiException SDK 原生异常
         */
        AlipayTradeRefundResponse refund(AlipayClient client, AlipayTradeRefundModel model) throws AlipayApiException;

        /**
         * 手机网站下单。
         *
         * @param client    显式客户端
         * @param model     原生下单模型
         * @param returnUrl 同步跳转地址
         * @param notifyUrl 异步回调地址
         * @return 原生载荷字符串
         * @throws AlipayApiException SDK 原生异常
         */
        String wapPay(AlipayClient client, AlipayTradeWapPayModel model, String returnUrl, String notifyUrl)
                throws AlipayApiException;

        /**
         * 电脑网站下单。
         *
         * @param client    显式客户端
         * @param model     原生下单模型
         * @param returnUrl 同步跳转地址
         * @param notifyUrl 异步回调地址
         * @return 原生载荷字符串
         * @throws AlipayApiException SDK 原生异常
         */
        String pagePay(AlipayClient client, AlipayTradePagePayModel model, String returnUrl, String notifyUrl)
                throws AlipayApiException;
    }

    /**
     * 真实交易委托：全部调用带显式 {@link AlipayClient} 的 {@link AliPayApi} 重载。
     */
    static final class RealApi implements Api {

        @Override
        public AlipayTradePrecreateResponse precreate(AlipayClient client, AlipayTradePrecreateModel model,
                                                      String notifyUrl) throws AlipayApiException {
            return AliPayApi.tradePrecreatePayToResponse(client, Boolean.TRUE, model, notifyUrl);
        }

        @Override
        public AlipayTradeQueryResponse query(AlipayClient client, AlipayTradeQueryModel model)
                throws AlipayApiException {
            return AliPayApi.tradeQueryToResponse(client, Boolean.TRUE, model);
        }

        @Override
        public AlipayTradeRefundResponse refund(AlipayClient client, AlipayTradeRefundModel model)
                throws AlipayApiException {
            return AliPayApi.tradeRefundToResponse(client, Boolean.TRUE, model);
        }

        @Override
        public String wapPay(AlipayClient client, AlipayTradeWapPayModel model, String returnUrl, String notifyUrl)
                throws AlipayApiException {
            return AliPayApi.wapPayStr(client, model, returnUrl, notifyUrl);
        }

        @Override
        public String pagePay(AlipayClient client, AlipayTradePagePayModel model, String returnUrl, String notifyUrl)
                throws AlipayApiException {
            return AliPayApi.tradePage(client, model, returnUrl, notifyUrl);
        }
    }
}
