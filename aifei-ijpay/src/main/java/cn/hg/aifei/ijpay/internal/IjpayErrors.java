/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay.internal;

import cn.hg.aifei.ijpay.IjpayException;

/**
 * 异常构造与消息模板的唯一入口：全模块对外抛出的 {@link IjpayException} 都经本类创建。
 *
 * <p>拼接配置值到消息只允许经 {@link IjpayMask}；异常消息不得含凭据明文与回调报文原文，
 * 成因对象只作 {@code cause} 保留、不进入消息正文。</p>
 */
public final class IjpayErrors {

    /**
     * 未装配 / 已停止的固定消息。
     */
    public static final String NOT_STARTED = "支付模块未装配或已停止";

    private IjpayErrors() {
    }

    /**
     * 配置源为 {@code null}。
     *
     * @return 统一异常
     */
    public static IjpayException nullSource() {
        return new IjpayException("支付配置源不能为 null");
    }

    /**
     * 配置缺失。
     *
     * @param key 缺失的完整键名
     * @return 统一异常
     */
    public static IjpayException missingConfig(String key) {
        return new IjpayException("支付配置缺失：" + key);
    }

    /**
     * 配置非法。
     *
     * @param key    键名
     * @param value  原始值（按 {@link IjpayMask} 规则脱敏后进消息）
     * @param reason 失败原因
     * @return 统一异常
     */
    public static IjpayException invalidConfig(String key, String value, String reason) {
        return new IjpayException("支付配置非法：" + key + "=" + IjpayMask.mask(key, value) + "，" + reason);
    }

    /**
     * 通道类型未登记。
     *
     * @param key   键名（{@code pay.<name>.type}）
     * @param value 配置的类型值
     * @return 统一异常，消息列出全部合法类型值
     */
    public static IjpayException invalidType(String key, String value) {
        return invalidConfig(key, value, "合法值：" + IjpayTypes.LEGAL_VALUES);
    }

    /**
     * 证书序列号与证书实际序列号不一致。
     *
     * @param key 证书序列号键名
     * @return 统一异常
     */
    public static IjpayException certSnMismatch(String key) {
        return new IjpayException("支付配置非法：" + key + "（与证书实际序列号不一致）");
    }

    /**
     * 默认通道指向未声明的通道。
     *
     * @param name 默认通道名
     * @return 统一异常
     */
    public static IjpayException defaultChannelUnknown(String name) {
        return new IjpayException("支付默认通道未登记：" + name);
    }

    /**
     * 未装配或已停止。
     *
     * @return 统一异常，消息固定为 {@link #NOT_STARTED}
     */
    public static IjpayException notStarted() {
        return new IjpayException(NOT_STARTED);
    }

    /**
     * 通道不存在。
     *
     * @param name 通道名
     * @return 统一异常
     */
    public static IjpayException channelNotFound(String name) {
        return new IjpayException("支付通道不存在：" + name);
    }

    /**
     * 通道已登记但适配器未落地。
     *
     * @param name 通道名
     * @param type 通道类型
     * @return 统一异常
     */
    public static IjpayException channelUnsupported(String name, String type) {
        return new IjpayException("支付通道适配器未落地：" + name + "（type=" + type + "）");
    }

    /**
     * 取用时的客户端接口类型与通道类型不匹配。
     *
     * @param name     通道名
     * @param type     通道类型
     * @param expected 该通道类型绑定的客户端接口
     * @return 统一异常
     */
    public static IjpayException channelTypeMismatch(String name, String type, Class<?> expected) {
        return new IjpayException("支付通道类型不匹配：" + name + "（type=" + type + "），期望 "
                + expected.getName());
    }

    /**
     * 可选依赖缺失。
     *
     * @param groupId    缺失构件坐标
     * @param artifactId 缺失构件坐标
     * @param version    缺失构件坐标
     * @param cause      原始异常，可为 {@code null}
     * @return 统一异常
     */
    public static IjpayException missingDependency(String groupId, String artifactId, String version,
                                                   Throwable cause) {
        return new IjpayException("缺少支付通道依赖：" + groupId + ":" + artifactId + ":" + version
                + "（optional，需消费方自带）", cause);
    }

    /**
     * 通道初始化失败。
     *
     * @param channelName 通道名
     * @param cause       原始异常，不进入消息正文
     * @return 统一异常
     */
    public static IjpayException channelInitFailed(String channelName, Throwable cause) {
        return new IjpayException("支付通道初始化失败：channel=" + channelName, cause);
    }

    /**
     * 回调验签失败。
     *
     * @param channelName 通道名
     * @return 统一异常
     */
    public static IjpayException verifyFailed(String channelName) {
        return new IjpayException("支付回调验签失败：channel=" + channelName);
    }

    /**
     * 业务入参为 {@code null}。
     *
     * @param param 参数名
     * @return 统一异常
     */
    public static IjpayException nullParam(String param) {
        return new IjpayException("支付入参不能为 null：" + param);
    }

    /**
     * 回调路径非法。
     *
     * @param path 请求路径，可为 {@code null}
     * @return 统一异常
     */
    public static IjpayException invalidNotifyPath(String path) {
        return new IjpayException("回调路径非法：" + path);
    }
}
