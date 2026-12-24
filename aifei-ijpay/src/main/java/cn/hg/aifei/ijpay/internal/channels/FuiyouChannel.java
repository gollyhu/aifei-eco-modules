/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal.channels;

import cn.hg.aifei.ijpay.client.FuiyouClient;
import cn.hg.aifei.ijpay.internal.IjpayChannelConfig;
import cn.hg.aifei.ijpay.internal.IjpayConfig;
import cn.hg.aifei.ijpay.internal.IjpayDeps;
import cn.hg.aifei.ijpay.internal.IjpayErrors;
import cn.hg.aifei.ijpay.internal.IjpayForms;
import cn.hg.aifei.ijpay.internal.IjpayVerifier;
import com.ijpay.fuiyou.FuiYouPayApi;
import com.ijpay.fuiyou.FuiYouPayCore;
import com.ijpay.fuiyou.enums.FuiYouApiEnum;
import java.util.Map;

/**
 * 富友通道：只透传 {@link FuiYouPayApi#execution(FuiYouApiEnum, Map)} 显式入口，验签委托
 * {@link FuiYouPayCore#verifyNotify}。
 *
 * <p>不使用读取进程级配置的便捷方法；交易参数由调用方按 IJPay 原生要求组装；验签为纯函数，不改入参、不写缓存。</p>
 */
public final class FuiyouChannel implements FuiyouClient, IjpayVerifier {

    /**
     * 配置键：回调验签密钥。
     */
    private static final String KEY_MCHNT_KEY = "mchnt-key";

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
    public FuiyouChannel(String channelName, IjpayChannelConfig config) {
        this(channelName, config, new RealApi());
    }

    /**
     * 测试注入构造：接受可替换的交易委托。
     *
     * @param channelName 通道名
     * @param config      通道配置
     * @param api         交易委托
     */
    FuiyouChannel(String channelName, IjpayChannelConfig config, Api api) {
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
     * 执行富友接口调用。
     *
     * @param api    渠道接口枚举（取值见 {@code FuiYouApiType}）
     * @param params 原生请求参数
     * @return 渠道原生响应文本
     */
    @Override
    public String execution(FuiYouApiEnum api, Map<String, String> params) {
        if (api == null) {
            throw IjpayErrors.nullParam("api");
        }
        if (params == null) {
            throw IjpayErrors.nullParam("params");
        }
        return this.api.execution(api, params);
    }

    /**
     * 验签：委托 {@link FuiYouPayCore#verifyNotify}。
     *
     * @param body    原始回调报文
     * @param headers 报文头
     * @return 验签通过为 {@code true}
     */
    @Override
    public boolean verify(String body, Map<String, String> headers) {
        IjpayDeps.requireFuiyou();
        Map<String, String> params = IjpayForms.parse(body);
        if (params.isEmpty()) {
            return false;
        }
        String sign = params.get(PARAM_SIGN);
        if (IjpayConfig.isBlank(sign)) {
            return false;
        }
        try {
            return FuiYouPayCore.verifyNotify(sign, value(params, "mchnt_cd"), value(params, "mchnt_order_no"),
                    value(params, "settle_order_amt"), value(params, "order_amt"), value(params, "txn_fin_ts"),
                    value(params, "reserved_fy_settle_dt"), value(params, "random_str"),
                    config.require(KEY_MCHNT_KEY));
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
     * 取参数值，缺失为空串。
     *
     * @param params 参数表
     * @param key    键名
     * @return 值或空串
     */
    private static String value(Map<String, String> params, String key) {
        String value = params.get(key);
        return value == null ? "" : value;
    }

    /**
     * 交易委托契约：封装对 {@link FuiYouPayApi#execution(FuiYouApiEnum, Map)} 的调用，供测试注入替身。
     */
    interface Api {

        /**
         * 执行富友接口调用。
         *
         * @param api    渠道接口枚举
         * @param params 原生请求参数
         * @return 渠道原生响应文本
         */
        String execution(FuiYouApiEnum api, Map<String, String> params);
    }

    /**
     * 真实交易委托：调用 {@link FuiYouPayApi#execution(FuiYouApiEnum, Map)}。
     */
    static final class RealApi implements Api {

        @Override
        public String execution(FuiYouApiEnum api, Map<String, String> params) {
            return FuiYouPayApi.execution(api, params);
        }
    }
}
