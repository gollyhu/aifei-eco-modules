/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.JdpayClient;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.ijpay.jdpay.JdPayApi;
import com.ijpay.jdpay.util.VerifySignatureUtl;
import java.util.Map;
import java.util.TreeMap;

/**
 * 京东支付通道：透传 {@link JdPayApi} 的静态 XML 入口，验签委托 {@link VerifySignatureUtl#decryptMerchant}。
 *
 * <p>请求 XML 由调用方按 IJPay 原生模型生成；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class JdpayChannel implements JdpayClient, IjpayVerifier {

    /**
     * 配置键：回调验签公钥。
     */
    private static final String KEY_RSA_PUBLIC_KEY = "rsa-public-key";

    /**
     * 参数键：签名值。
     */
    private static final String PARAM_SIGN = "sign";

    private final String channelName;

    private final IjpayChannelConfig config;

    private final Api api;

    /**
     * 装配期构造：按通道配置创建交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public JdpayChannel(String channelName, IjpayChannelConfig config) {
        this(channelName, config, new RealApi());
    }

    /**
     * 测试注入构造：接受可替换的交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    JdpayChannel(String channelName, IjpayChannelConfig config, Api api) {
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
     * 统一下单。
     *
     * @param reqXml 原生请求 XML
     * @return 渠道原生响应文本
     */
    @Override
    public String uniOrder(String reqXml) {
        if (reqXml == null) {
            throw IjpayErrors.nullParam("reqXml");
        }
        return api.uniOrder(reqXml);
    }

    /**
     * 订单查询。
     *
     * @param reqXml 原生请求 XML
     * @return 渠道原生响应文本
     */
    @Override
    public String queryOrder(String reqXml) {
        if (reqXml == null) {
            throw IjpayErrors.nullParam("reqXml");
        }
        return api.queryOrder(reqXml);
    }

    /**
     * 退款申请。
     *
     * @param reqXml 原生请求 XML
     * @return 渠道原生响应文本
     */
    @Override
    public String refund(String reqXml) {
        if (reqXml == null) {
            throw IjpayErrors.nullParam("reqXml");
        }
        return api.refund(reqXml);
    }

    /**
     * 验签：参数按键名字典序拼接为 {@code k=v&...}（不含 {@code sign}），委托
     * {@link VerifySignatureUtl#decryptMerchant} 校验。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 验签通过为 {@code true}
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        IjpayDeps.requireJdpay();
        Map<String, String> params = IjpayForms.parse(body);
        if (params.isEmpty()) {
            return false;
        }
        String sign = params.get(PARAM_SIGN);
        if (IjpayConfig.isBlank(sign)) {
            return false;
        }
        TreeMap<String, String> sorted = new TreeMap<String, String>(params);
        StringBuilder source = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (PARAM_SIGN.equals(entry.getKey())) {
                continue;
            }
            if (source.length() > 0) {
                source.append('&');
            }
            source.append(entry.getKey()).append('=').append(entry.getValue());
        }
        try {
            return VerifySignatureUtl.decryptMerchant(source.toString(), sign, config.require(KEY_RSA_PUBLIC_KEY));
        } catch (RuntimeException e) {
            return false;
        }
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
     * 交易委托契约：封装对 {@link JdPayApi} 静态入口的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 统一下单。
         *
         * @param reqXml 原生请求 XML
         * @return 渠道原生响应文本
         */
        String uniOrder(String reqXml);

        /**
         * 订单查询。
         *
         * @param reqXml 原生请求 XML
         * @return 渠道原生响应文本
         */
        String queryOrder(String reqXml);

        /**
         * 退款申请。
         *
         * @param reqXml 原生请求 XML
         * @return 渠道原生响应文本
         */
        String refund(String reqXml);
    }

    /**
     * 真实交易委托：调用 {@link JdPayApi} 的静态 XML 入口。
     */
    static final class RealApi implements Api {

        @Override
        public String uniOrder(String reqXml) {
            return JdPayApi.uniOrder(reqXml);
        }

        @Override
        public String queryOrder(String reqXml) {
            return JdPayApi.queryOrder(reqXml);
        }

        @Override
        public String refund(String reqXml) {
            return JdPayApi.refund(reqXml);
        }
    }
}
