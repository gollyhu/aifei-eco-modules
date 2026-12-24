/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.QqClient;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.ijpay.core.enums.SignType;
import com.ijpay.core.kit.WxPayKit;
import com.ijpay.qqpay.QqPayApi;
import java.util.Map;

/**
 * QQ 钱包通道：透传 {@link QqPayApi} 的静态显式参数入口，验签委托 {@link WxPayKit#verifyNotify}。
 *
 * <p>不触碰进程级配置；交易参数由调用方按 IJPay 原生要求组装；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class QqChannel implements QqClient, IjpayVerifier {

    /**
     * 配置键：回调验签密钥。
     */
    private static final String KEY_PARTNER_KEY = "partner-key";

    private final String channelName;

    private final IjpayChannelConfig config;

    private final Api api;

    /**
     * 装配期构造：按通道配置创建交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public QqChannel(String channelName, IjpayChannelConfig config) {
        this(channelName, config, new RealApi());
    }

    /**
     * 测试注入构造：接受可替换的交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    QqChannel(String channelName, IjpayChannelConfig config, Api api) {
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
     * @param params 原生请求参数
     * @return 渠道原生响应文本
     */
    @Override
    public String unifiedOrder(Map<String, String> params) {
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        return api.unifiedOrder(params);
    }

    /**
     * 订单查询。
     *
     * @param params 原生请求参数
     * @return 渠道原生响应文本
     */
    @Override
    public String orderQuery(Map<String, String> params) {
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        return api.orderQuery(params);
    }

    /**
     * 申请退款。
     *
     * @param params       原生请求参数
     * @param certPath     退款证书路径
     * @param certPassword 退款证书密码
     * @return 渠道原生响应文本
     */
    @Override
    public String orderRefund(Map<String, String> params, String certPath, String certPassword) {
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        if (certPath == null) {
            throw IjpayErrors.nullParam("certPath");
        }
        if (certPassword == null) {
            throw IjpayErrors.nullParam("certPassword");
        }
        return api.orderRefund(params, certPath, certPassword);
    }

    /**
     * 验签：委托 {@link WxPayKit#verifyNotify(Map, String, SignType)}。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 验签通过为 {@code true}
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        IjpayDeps.requireQq();
        Map<String, String> params = IjpayForms.parse(body);
        if (params.isEmpty()) {
            return false;
        }
        try {
            return WxPayKit.verifyNotify(IjpayForms.copy(params), config.require(KEY_PARTNER_KEY), SignType.MD5);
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
     * 交易委托契约：封装对 {@link QqPayApi} 静态入口的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 统一下单。
         *
         * @param params 原生请求参数
         * @return 渠道原生响应文本
         */
        String unifiedOrder(Map<String, String> params);

        /**
         * 订单查询。
         *
         * @param params 原生请求参数
         * @return 渠道原生响应文本
         */
        String orderQuery(Map<String, String> params);

        /**
         * 申请退款。
         *
         * @param params       原生请求参数
         * @param certPath     退款证书路径
         * @param certPassword 退款证书密码
         * @return 渠道原生响应文本
         */
        String orderRefund(Map<String, String> params, String certPath, String certPassword);
    }

    /**
     * 真实交易委托：调用 {@link QqPayApi} 的静态显式参数入口。
     */
    static final class RealApi implements Api {

        @Override
        public String unifiedOrder(Map<String, String> params) {
            return QqPayApi.unifiedOrder(params);
        }

        @Override
        public String orderQuery(Map<String, String> params) {
            return QqPayApi.orderQuery(params);
        }

        @Override
        public String orderRefund(Map<String, String> params, String certPath, String certPassword) {
            return QqPayApi.orderRefund(params, certPath, certPassword);
        }
    }
}
