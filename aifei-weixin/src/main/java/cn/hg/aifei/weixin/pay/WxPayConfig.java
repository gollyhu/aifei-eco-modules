/*
 * Copyright 2011-2035 詹波 (aifei.cn)
 *
 * https://aifei.cn
 */

package cn.hg.aifei.weixin.pay;

import cn.hg.aifei.weixin.common.WxApiException;
import cn.hg.aifei.weixin.pay.core.PlatformKeySource;

/**
 * 支付链路配置入口：静态 {@code PayApi} / {@code PlatformCertKeySource} 由此取得
 * {@link PayHttpClient} 与 {@link PlatformKeySource}。
 *
 * <pre>
 * 使用约定（模式对齐公众号 WxApiConfig）：
 *  1: 应用启动时装配一次 WxPayConfig.set(http, keySource)
 *  2: keySource 常为 PlatformCertKeySource（同一商户实例），或持有微信支付公钥的静态实现
 *  3: 允许重复调用覆盖，以最后一次为准（仅供测试场景隔离使用）
 *  4: 未装配即调用 → 抛 WxApiException，避免隐式 NPE
 * </pre>
 */
public class WxPayConfig {

    private static volatile PayHttpClient http;
    private static volatile PlatformKeySource keySource;

    public static void set(PayHttpClient httpClient, PlatformKeySource platformKeySource) {
        http = httpClient;
        keySource = platformKeySource;
    }

    public static PayHttpClient http() {
        PayHttpClient ret = http;
        if (ret == null) {
            throw new WxApiException("WxPayConfig 未初始化，请先在应用启动时调用 WxPayConfig.set(http, keySource)");
        }
        return ret;
    }

    public static PlatformKeySource keySource() {
        PlatformKeySource ret = keySource;
        if (ret == null) {
            throw new WxApiException("WxPayConfig 未初始化，请先在应用启动时调用 WxPayConfig.set(http, keySource)");
        }
        return ret;
    }

    private WxPayConfig() {
    }
}
