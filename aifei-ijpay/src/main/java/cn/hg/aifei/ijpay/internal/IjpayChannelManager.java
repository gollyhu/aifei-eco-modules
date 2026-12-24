/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.IjpayClient;
import cn.hg.aifei.ijpay.spi.IjpayNotify;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行期注册表：按通道名保存通道类型、客户端与验签器，并维护默认通道、全局回调地址与装配状态。
 *
 * <p>状态用 {@link ConcurrentHashMap} 与 {@code volatile} 维护；原生对象在装配期一次性构建并只读共享。
 * 未装配或已停止时所有取用与验签入口一律抛 {@code IjpayException("支付模块未装配或已停止")}。</p>
 */
public final class IjpayChannelManager {

    private static final ConcurrentHashMap<String, Entry> CHANNELS = new ConcurrentHashMap<String, Entry>();

    private static volatile String defaultChannel;

    private static volatile boolean started;

    private static volatile String notifyUrl = "";

    private static volatile String returnUrl = "";

    private IjpayChannelManager() {
    }

    /**
     * 登记一个已装配的通道。
     *
     * @param name     通道名
     * @param type     通道类型
     * @param client   通道客户端
     * @param verifier 通道验签器
     */
    public static void register(String name, String type, IjpayClient client, IjpayVerifier verifier) {
        CHANNELS.put(name, new Entry(type, client, verifier));
    }

    /**
     * 指定默认通道（必须已登记）。
     *
     * @param name 通道名
     * @throws cn.hg.aifei.ijpay.IjpayException 通道未登记
     */
    public static void registerDefault(String name) {
        if (name == null || !CHANNELS.containsKey(name)) {
            throw IjpayErrors.channelNotFound(name);
        }
        defaultChannel = name;
    }

    /**
     * 记录全局默认回调地址。
     *
     * @param globalNotifyUrl 全局默认异步回调地址，可为 {@code null}
     * @param globalReturnUrl 全局默认同步跳转地址，可为 {@code null}
     */
    public static void configure(String globalNotifyUrl, String globalReturnUrl) {
        notifyUrl = globalNotifyUrl == null ? "" : globalNotifyUrl;
        returnUrl = globalReturnUrl == null ? "" : globalReturnUrl;
    }

    /**
     * 设置装配状态。
     *
     * @param value 是否已装配
     */
    public static void setStarted(boolean value) {
        started = value;
    }

    /**
     * 清空注册表、默认通道、全局回调地址与装配状态。
     */
    public static void clear() {
        CHANNELS.clear();
        defaultChannel = null;
        started = false;
        notifyUrl = "";
        returnUrl = "";
    }

    /**
     * 按通道名取用客户端并校验接口类型。
     *
     * @param name       通道名
     * @param clientType 期望的客户端接口类型
     * @param <C>        客户端接口类型
     * @return 通道客户端实例
     */
    public static <C extends IjpayClient> C use(String name, Class<C> clientType) {
        requireStarted();
        return checked(name, entry(name), clientType);
    }

    /**
     * 取默认通道客户端并校验接口类型。
     *
     * @param clientType 期望的客户端接口类型
     * @param <C>        客户端接口类型
     * @return 默认通道客户端实例
     */
    public static <C extends IjpayClient> C defaultClient(Class<C> clientType) {
        requireStarted();
        String name = defaultName();
        return checked(name, entry(name), clientType);
    }

    /**
     * 取默认通道客户端（不做接口类型校验，供装配期注册容器单例使用）。
     *
     * @return 默认通道客户端实例
     */
    public static IjpayClient defaultClient() {
        requireStarted();
        return entry(defaultName()).client;
    }

    /**
     * @return 已装配的通道名集合（不可变、含占位通道）
     */
    public static Set<String> channels() {
        requireStarted();
        return Collections.unmodifiableSet(new LinkedHashSet<String>(CHANNELS.keySet()));
    }

    /**
     * @return 全局默认异步回调地址；未配置时为空串
     */
    public static String notifyUrl() {
        requireStarted();
        return notifyUrl;
    }

    /**
     * @return 全局默认同步跳转地址；未配置时为空串
     */
    public static String returnUrl() {
        requireStarted();
        return returnUrl;
    }

    /**
     * 取通道类型（供应答文本按类型选择）。
     *
     * @param channelName 通道名
     * @return 通道类型；未登记时为空串
     */
    public static String typeOf(String channelName) {
        Entry entry = channelName == null ? null : CHANNELS.get(channelName);
        return entry == null ? "" : entry.type;
    }

    /**
     * 校验回调报文签名（唯一验签调用点）。
     *
     * @param channelName 通道名
     * @param body        原始报文
     * @param headers     报文头，可为 {@code null}
     * @return 验签通过为 {@code true}；失败路径经 {@link IjpayLog} 告警一次
     */
    public static boolean verify(String channelName, String body, Map<String, String> headers) {
        requireStarted();
        Entry entry = entry(channelName);
        if (entry.verifier instanceof UnsupportedChannel) {
            throw IjpayErrors.channelUnsupported(channelName, entry.type);
        }
        if (body == null) {
            throw IjpayErrors.nullParam("body");
        }
        Map<String, String> copy = IjpayForms.copy(headers);
        boolean passed;
        if (body.trim().isEmpty()) {
            passed = false;
        } else {
            try {
                passed = entry.verifier.verify(body, copy);
            } catch (IllegalArgumentException e) {
                passed = false;
            }
        }
        if (!passed) {
            IjpayLog.warn(IjpayErrors.verifyFailed(channelName).getMessage());
            return false;
        }
        return true;
    }

    /**
     * 验签并解析为统一回调事件：先调 {@link #verify}，通过后读取参数表并构造事件。
     *
     * @param channelName 通道名
     * @param body        原始报文
     * @param headers     报文头，可为 {@code null}
     * @return 统一回调事件
     * @throws cn.hg.aifei.ijpay.IjpayException 验签失败或前置校验失败
     */
    public static IjpayNotify verifyAndParse(String channelName, String body, Map<String, String> headers) {
        if (!verify(channelName, body, headers)) {
            throw IjpayErrors.verifyFailed(channelName);
        }
        Entry entry = entry(channelName);
        Map<String, String> params;
        try {
            params = entry.verifier.params(body, IjpayForms.copy(headers));
        } catch (IllegalArgumentException e) {
            params = Collections.emptyMap();
        }
        return IjpayNotifies.of(channelName, entry.type, body, params);
    }

    /**
     * 取默认通道名。
     *
     * @return 默认通道名
     */
    private static String defaultName() {
        String name = defaultChannel;
        if (name == null) {
            throw IjpayErrors.notStarted();
        }
        return name;
    }

    /**
     * 按通道名取登记项。
     *
     * @param name 通道名
     * @return 登记项
     */
    private static Entry entry(String name) {
        Entry entry = name == null ? null : CHANNELS.get(name);
        if (entry == null) {
            throw IjpayErrors.channelNotFound(name);
        }
        return entry;
    }

    /**
     * 校验通道未落地、接口类型非空且与通道类型绑定一致。
     *
     * @param name       通道名
     * @param entry      登记项
     * @param clientType 期望的客户端接口类型
     * @param <C>        客户端接口类型
     * @return 通道客户端实例
     */
    private static <C extends IjpayClient> C checked(String name, Entry entry, Class<C> clientType) {
        if (entry.client instanceof UnsupportedChannel) {
            throw IjpayErrors.channelUnsupported(name, entry.type);
        }
        if (clientType == null) {
            throw IjpayErrors.nullParam("clientType");
        }
        Class<? extends IjpayClient> expected = IjpayTypes.clientType(entry.type);
        if (expected == null || !expected.equals(clientType)) {
            throw IjpayErrors.channelTypeMismatch(name, entry.type,
                    expected == null ? IjpayClient.class : expected);
        }
        return clientType.cast(entry.client);
    }

    /**
     * 校验已装配。
     */
    private static void requireStarted() {
        if (!started) {
            throw IjpayErrors.notStarted();
        }
    }

    /**
     * 单个通道的运行期登记项。
     */
    private static final class Entry {

        private final String type;

        private final IjpayClient client;

        private final IjpayVerifier verifier;

        private Entry(String type, IjpayClient client, IjpayVerifier verifier) {
            this.type = type;
            this.client = client;
            this.verifier = verifier;
        }
    }
}
