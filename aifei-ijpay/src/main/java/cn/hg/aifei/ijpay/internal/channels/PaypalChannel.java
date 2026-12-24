/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.PaypalClient;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayJson;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.ijpay.core.IJPayHttpResponse;
import com.ijpay.paypal.PayPalApi;
import com.ijpay.paypal.PayPalApiConfig;
import com.ijpay.paypal.PayPalApiConfigKit;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.util.Base64;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * PayPal 通道：装配期构造通道独占的 {@link PayPalApiConfig} 并向 {@link PayPalApiConfigKit} 注册
 * （{@code stop()} 时经 {@link #unregister()} 注销），交易入口透传
 * {@link PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)}，回调验签为 JDK
 * {@code SHA256withRSA} 实现。
 *
 * <p>不使用 {@link PayPalApiConfigKit} 的线程绑定形态；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class PaypalChannel implements PaypalClient, IjpayVerifier {

    /**
     * 配置键：PayPal 应用密钥。
     */
    private static final String KEY_SECRET = "secret";

    /**
     * 配置键：Webhook 标识。
     */
    private static final String KEY_WEBHOOK_ID = "webhook-id";

    /**
     * 配置键：Webhook 验签证书（PEM）。
     */
    private static final String KEY_WEBHOOK_CERT = "webhook-cert";

    /**
     * 配置键：运行环境。
     */
    private static final String KEY_ENV = "env";

    /**
     * 请求头：回调签名。
     */
    private static final String HEADER_SIGNATURE = "paypal-transmission-sig";

    /**
     * 请求头：传输标识。
     */
    private static final String HEADER_TRANSMISSION_ID = "paypal-transmission-id";

    /**
     * 请求头：传输时间。
     */
    private static final String HEADER_TRANSMISSION_TIME = "paypal-transmission-time";

    /**
     * 验签算法：SHA256withRSA。
     */
    private static final String SIGNATURE_ALGORITHM = "SHA256withRSA";

    private final String channelName;

    private final IjpayChannelConfig config;

    private final PayPalApiConfig apiConfig;

    private final Api api;

    /**
     * 装配期构造：构造通道配置并完成进程级注册（不联网）。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public PaypalChannel(String channelName, IjpayChannelConfig config) {
        this(channelName, config, new RealApi());
    }

    /**
     * 测试注入构造：接受可替换的交易委托，同时完成进程级注册。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    PaypalChannel(String channelName, IjpayChannelConfig config, Api api) {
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
        this.apiConfig = buildApiConfig(config);
        this.api = api;
        PayPalApiConfigKit.putApiConfig(apiConfig);
    }

    /**
     * @return 通道名
     */
    @Override
    public String channelName() {
        return channelName;
    }

    /**
     * 注销本通道在 {@link PayPalApiConfigKit} 的进程级注册（按 clientId 移除）。
     */
    public void unregister() {
        PayPalApiConfigKit.removeApiConfig(apiConfig.getClientId());
    }

    /**
     * 创建订单。
     *
     * @param data 渠道原生下单 JSON
     * @return IJPay 原生 HTTP 响应
     */
    @Override
    public IJPayHttpResponse createOrder(String data) {
        if (data == null) {
            throw IjpayErrors.nullParam("data");
        }
        return api.createOrder(apiConfig, data);
    }

    /**
     * 查询订单。
     *
     * @param orderId 渠道订单标识
     * @return IJPay 原生 HTTP 响应
     */
    @Override
    public IJPayHttpResponse queryOrder(String orderId) {
        if (orderId == null) {
            throw IjpayErrors.nullParam("orderId");
        }
        return api.queryOrder(apiConfig, orderId);
    }

    /**
     * 退款。
     *
     * @param captureId 渠道收款标识
     * @param data      渠道原生退款 JSON
     * @return IJPay 原生 HTTP 响应
     */
    @Override
    public IJPayHttpResponse refund(String captureId, String data) {
        if (captureId == null) {
            throw IjpayErrors.nullParam("captureId");
        }
        if (data == null) {
            throw IjpayErrors.nullParam("data");
        }
        return api.refund(apiConfig, captureId, data);
    }

    /**
     * 验签：以 {@code transmissionId|transmissionTime|webhookId|crc32(body)} 为签名原文，
     * 用 Webhook 证书公钥校验 {@code SHA256withRSA} 签名。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 验签通过为 {@code true}
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        if (body == null || body.trim().isEmpty()) {
            return false;
        }
        String signature = IjpayForms.header(headers, HEADER_SIGNATURE);
        String transmissionId = IjpayForms.header(headers, HEADER_TRANSMISSION_ID);
        String transmissionTime = IjpayForms.header(headers, HEADER_TRANSMISSION_TIME);
        if (IjpayConfig.isBlank(signature) || IjpayConfig.isBlank(transmissionId)
                || IjpayConfig.isBlank(transmissionTime)) {
            return false;
        }
        try {
            String message = transmissionId + "|" + transmissionTime + "|" + config.require(KEY_WEBHOOK_ID) + "|"
                    + crc32(body);
            Signature verifier = Signature.getInstance(SIGNATURE_ALGORITHM);
            verifier.initVerify(publicKey(config.require(KEY_WEBHOOK_CERT)));
            verifier.update(message.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signature.trim()));
        } catch (Exception e) {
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
        return IjpayJson.paypalNotify(body);
    }

    /**
     * 构造通道独占的 {@link PayPalApiConfig}。
     *
     * @param config 通道配置
     * @return PayPal 配置
     */
    private static PayPalApiConfig buildApiConfig(IjpayChannelConfig config) {
        PayPalApiConfig apiConfig = new PayPalApiConfig();
        apiConfig.setClientId(config.merchantId());
        apiConfig.setSecret(config.require(KEY_SECRET));
        apiConfig.setSandBox(IjpayConfig.ENV_SANDBOX.equals(config.value(KEY_ENV, IjpayConfig.ENV_PRODUCTION)));
        return apiConfig;
    }

    /**
     * 计算报文的 CRC32 值。
     *
     * @param body 原始报文
     * @return CRC32 数值
     */
    private static long crc32(String body) {
        CRC32 crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }

    /**
     * 从 PEM 证书文本提取公钥。
     *
     * @param certificate 证书文本（可含 PEM 头尾与空白）
     * @return 公钥
     * @throws Exception 证书不可解析
     */
    private static PublicKey publicKey(String certificate) throws Exception {
        String normalized = certificate.replace("-----BEGIN CERTIFICATE-----", "")
                .replace("-----END CERTIFICATE-----", "").replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(normalized);
        return CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(der)).getPublicKey();
    }

    /**
     * 交易委托契约：封装对 {@link PayPalApi} 显式配置入口的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 创建订单。
         *
         * @param config PayPal 配置
         * @param data   渠道原生下单 JSON
         * @return IJPay 原生 HTTP 响应
         */
        IJPayHttpResponse createOrder(PayPalApiConfig config, String data);

        /**
         * 查询订单。
         *
         * @param config  PayPal 配置
         * @param orderId 渠道订单标识
         * @return IJPay 原生 HTTP 响应
         */
        IJPayHttpResponse queryOrder(PayPalApiConfig config, String orderId);

        /**
         * 退款。
         *
         * @param config    PayPal 配置
         * @param captureId 渠道收款标识
         * @param data      渠道原生退款 JSON
         * @return IJPay 原生 HTTP 响应
         */
        IJPayHttpResponse refund(PayPalApiConfig config, String captureId, String data);
    }

    /**
     * 真实交易委托：调用 {@link PayPalApi} 的显式配置入口。
     */
    static final class RealApi implements Api {

        @Override
        public IJPayHttpResponse createOrder(PayPalApiConfig config, String data) {
            return PayPalApi.createOrder(config, data);
        }

        @Override
        public IJPayHttpResponse queryOrder(PayPalApiConfig config, String orderId) {
            return PayPalApi.queryOrder(config, orderId);
        }

        @Override
        public IJPayHttpResponse refund(PayPalApiConfig config, String captureId, String data) {
            return PayPalApi.refund(config, captureId, data);
        }
    }
}
