/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.XpayClient;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.ijpay.core.IJPayHttpResponse;
import com.ijpay.core.enums.SignType;
import com.ijpay.core.kit.WxPayKit;
import com.ijpay.xpay.PayApi;
import com.ijpay.xpay.PayUrl;
import java.util.Map;

/**
 * XPay 通道：透传 {@link PayApi#exePost(String, PayUrl, Map)} 入口，验签委托 {@link WxPayKit#verifyNotify}。
 *
 * <p>不触碰进程级配置；交易参数由调用方按 IJPay 原生要求组装；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class XpayChannel implements XpayClient, IjpayVerifier {

    /**
     * 配置键：回调验签密钥。
     */
    private static final String KEY_API_KEY = "api-key";

    private final String channelName;

    private final IjpayChannelConfig config;

    private final Api api;

    /**
     * 装配期构造：按通道配置创建交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     */
    public XpayChannel(String channelName, IjpayChannelConfig config) {
        this(channelName, config, new RealApi());
    }

    /**
     * 测试注入构造：接受可替换的交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    XpayChannel(String channelName, IjpayChannelConfig config, Api api) {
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
     * 执行 XPay 接口调用。
     *
     * @param serverUrl 渠道网关地址
     * @param url       渠道接口枚举（取值见 {@code WxPayUrlEnum} / {@code AliPayUrlEnum}）
     * @param params    原生请求参数
     * @return IJPay 原生 HTTP 响应
     */
    @Override
    public IJPayHttpResponse exePost(String serverUrl, PayUrl url, Map<String, String> params) {
        if (serverUrl == null) {
            throw IjpayErrors.nullParam("serverUrl");
        }
        if (url == null) {
            throw IjpayErrors.nullParam("url");
        }
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        return api.exePost(serverUrl, url, params);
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
        IjpayDeps.requireXpay();
        Map<String, String> params = IjpayForms.parse(body);
        if (params.isEmpty()) {
            return false;
        }
        try {
            return WxPayKit.verifyNotify(IjpayForms.copy(params), config.require(KEY_API_KEY), SignType.MD5);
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
     * 交易委托契约：封装对 {@link PayApi#exePost(String, PayUrl, Map)} 的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 执行 XPay 接口调用。
         *
         * @param serverUrl 渠道网关地址
         * @param url       渠道接口枚举
         * @param params    原生请求参数
         * @return IJPay 原生 HTTP 响应
         */
        IJPayHttpResponse exePost(String serverUrl, PayUrl url, Map<String, String> params);
    }

    /**
     * 真实交易委托：调用 {@link PayApi#exePost(String, PayUrl, Map)}。
     */
    static final class RealApi implements Api {

        @Override
        public IJPayHttpResponse exePost(String serverUrl, PayUrl url, Map<String, String> params) {
            return PayApi.exePost(serverUrl, url, params);
        }
    }
}
