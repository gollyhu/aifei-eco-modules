/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.StripeClient;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayJson;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.ijpay.stripe.StripeApi;
import com.ijpay.stripe.StripeApiConfig;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import java.util.Map;

/**
 * Stripe 通道：经显式 {@link StripeApiConfig} 取得通道独占的 {@code com.stripe.StripeClient}，交易入口透传官方服务调用，
 * 验签委托 {@code StripeClient#constructEvent}。
 *
 * <p>不使用进程级默认客户端与静态密钥；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class StripeChannel implements StripeClient, IjpayVerifier {

    /**
     * 请求头：Stripe 回调签名。
     */
    private static final String HEADER_SIGNATURE = "Stripe-Signature";

    /**
     * 配置键：Webhook 签名密钥。
     */
    private static final String KEY_WEBHOOK_SECRET = "webhook-secret";

    private final String channelName;

    private final IjpayChannelConfig config;

    private final Api api;

    /**
     * 装配期构造：按通道配置创建通道独占的 Stripe 委托（不联网）。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public StripeChannel(String channelName, IjpayChannelConfig config) {
        this(channelName, config, realApi(config));
    }

    /**
     * 测试注入构造：接受可替换的交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    StripeChannel(String channelName, IjpayChannelConfig config, Api api) {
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
     * 创建支付意图。
     *
     * @param params 原生创建参数
     * @return 原生支付意图对象
     * @throws StripeException SDK 原生异常
     */
    @Override
    public PaymentIntent create(PaymentIntentCreateParams params) throws StripeException {
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        return api.create(params);
    }

    /**
     * 查询支付意图。
     *
     * @param paymentIntentId 支付意图标识
     * @return 原生支付意图对象
     * @throws StripeException SDK 原生异常
     */
    @Override
    public PaymentIntent query(String paymentIntentId) throws StripeException {
        if (paymentIntentId == null) {
            throw IjpayErrors.nullParam("paymentIntentId");
        }
        return api.retrieve(paymentIntentId);
    }

    /**
     * 创建退款。
     *
     * @param params 原生退款参数
     * @return 原生退款对象
     * @throws StripeException SDK 原生异常
     */
    @Override
    public Refund refund(RefundCreateParams params) throws StripeException {
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        return api.refund(params);
    }

    /**
     * 验签：委托 {@code StripeClient#constructEvent(payload, sigHeader, webhookSecret)}。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 验签通过为 {@code true}
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        IjpayDeps.requireStripe();
        IjpayDeps.requireJson();
        String signature = IjpayForms.header(headers, HEADER_SIGNATURE);
        if (signature.trim().isEmpty() || body == null || body.trim().isEmpty()) {
            return false;
        }
        try {
            return api.verifyWebhook(body, signature, config.require(KEY_WEBHOOK_SECRET));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 回调参数表：拍平 JSON 报文并写入标准键。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 含标准键的参数表
     */
    @Override
    public Map<String, String> params(String body, Map<String, String> headers) {
        IjpayDeps.requireJson();
        return IjpayJson.stripeNotify(body);
    }

    /**
     * 校验配置后创建真实交易委托。
     *
     * @param config 通道配置
     * @return 交易委托
     */
    private static Api realApi(IjpayChannelConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config 不能为 null");
        }
        return new RealApi(config);
    }

    /**
     * 交易委托契约：封装对 {@code com.stripe.StripeClient} 的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 创建支付意图。
         *
         * @param params 原生创建参数
         * @return 原生支付意图对象
         * @throws StripeException SDK 原生异常
         */
        PaymentIntent create(PaymentIntentCreateParams params) throws StripeException;

        /**
         * 查询支付意图。
         *
         * @param paymentIntentId 支付意图标识
         * @return 原生支付意图对象
         * @throws StripeException SDK 原生异常
         */
        PaymentIntent retrieve(String paymentIntentId) throws StripeException;

        /**
         * 创建退款。
         *
         * @param params 原生退款参数
         * @return 原生退款对象
         * @throws StripeException SDK 原生异常
         */
        Refund refund(RefundCreateParams params) throws StripeException;

        /**
         * 校验并构造 Webhook 事件。
         *
         * @param payload  原始报文
         * @param sigHeader 签名请求头
         * @param secret   Webhook 签名密钥
         * @return 校验通过为 {@code true}
         */
        boolean verifyWebhook(String payload, String sigHeader, String secret);
    }

    /**
     * 真实交易委托：通过显式 {@link StripeApiConfig} 取得的 {@code com.stripe.StripeClient} 调用官方服务。
     */
    static final class RealApi implements Api {

        private final com.stripe.StripeClient client;

        RealApi(IjpayChannelConfig config) {
            StripeApiConfig stripeConfig = new StripeApiConfig();
            stripeConfig.setApiKey(config.require("api-key"));
            stripeConfig.setWebhookSecret(config.value(KEY_WEBHOOK_SECRET));
            this.client = StripeApi.getStripeClient(stripeConfig);
        }

        @Override
        public PaymentIntent create(PaymentIntentCreateParams params) throws StripeException {
            return client.v1().paymentIntents().create(params);
        }

        @Override
        public PaymentIntent retrieve(String paymentIntentId) throws StripeException {
            return client.v1().paymentIntents().retrieve(paymentIntentId);
        }

        @Override
        public Refund refund(RefundCreateParams params) throws StripeException {
            return client.v1().refunds().create(params);
        }

        @Override
        public boolean verifyWebhook(String payload, String sigHeader, String secret) {
            try {
                client.constructEvent(payload, sigHeader, secret);
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }
}
