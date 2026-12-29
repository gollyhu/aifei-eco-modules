/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.internal;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 参数与配置校验的唯一定义点：配置字段的校验在配置 setter 内调用，跨字段校验在构建实例时调用。
 *
 * <p>全部方法返回校验后的值，便于在赋值处直接使用。越界或非法一律抛 {@link IllegalArgumentException}，
 * 消息只描述约束与实参，不含任何第三方类型名，以守住公共面零第三方类型。本类属内部实现，不是公共 API。</p>
 */
public final class WebSocketValidator {

    /**
     * 以秒为单位的字段上限：对齐底层连接丢失检测的最大可表达时长。
     */
    private static final int SECONDS_LIMIT = 2147483;

    /**
     * 禁止创建工具类实例。
     */
    private WebSocketValidator() {
    }

    /**
     * 校验心跳间隔在 {@code [0, 2147483]} 内；{@code 0} 表示禁用。
     *
     * @param seconds 心跳间隔（秒）
     * @return 校验后的心跳间隔（秒）
     * @throws IllegalArgumentException {@code seconds} 超出 {@code [0, 2147483]}
     */
    public static int requireHeartbeatSeconds(int seconds) {
        if (seconds < 0 || seconds > SECONDS_LIMIT) {
            throw new IllegalArgumentException("heartbeatSeconds must be in [0, " + SECONDS_LIMIT
                    + "] but was " + seconds);
        }
        return seconds;
    }

    /**
     * 校验目标地址非空白；协议是否合法由构建时的 {@link #requireUriScheme(String)} 负责。
     *
     * @param uri 目标地址
     * @return 校验后的目标地址
     * @throws IllegalArgumentException {@code uri} 为 {@code null} 或空白
     */
    public static String requireUri(String uri) {
        if (isBlank(uri)) {
            throw new IllegalArgumentException("uri can not be blank");
        }
        return uri;
    }

    /**
     * 校验目标地址协议为 {@code ws} 或 {@code wss}；跨字段校验，供构建实例时调用。
     *
     * @param uri 目标地址
     * @return 校验后的目标地址
     * @throws IllegalArgumentException {@code uri} 为空白或协议不是 {@code ws://} / {@code wss://}
     */
    public static String requireUriScheme(String uri) {
        String value = requireUri(uri);
        if (!value.startsWith("ws://") && !value.startsWith("wss://")) {
            throw new IllegalArgumentException("uri must start with ws:// or wss:// but was " + value);
        }
        return value;
    }

    /**
     * 校验监听端口在 {@code [0, 65535]} 内；{@code 0} 表示由系统分配随机端口。
     *
     * @param port 监听端口
     * @return 校验后的监听端口
     * @throws IllegalArgumentException {@code port} 超出 {@code [0, 65535]}
     */
    public static int requirePort(int port) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port must be in [0, 65535] but was " + port);
        }
        return port;
    }

    /**
     * 校验握手附加请求头并做副本：拒绝 {@code null} 名值、含 {@code ':'} 的头名与含 CR、LF 的名值。
     *
     * @param headers 请求头
     * @return 请求头副本
     * @throws IllegalArgumentException {@code headers} 为 {@code null}，头名或头值为 {@code null}，
     *         头名含 {@code ':'}，或头名 / 头值含 CR、LF
     */
    public static Map<String, String> requireHeaders(Map<String, String> headers) {
        if (headers == null) {
            throw new IllegalArgumentException("headers can not be null");
        }
        Map<String, String> copy = new LinkedHashMap<String, String>(headers.size());
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String name = entry.getKey();
            String value = entry.getValue();
            if (name == null || value == null) {
                throw new IllegalArgumentException("header name and value can not be null");
            }
            if (name.indexOf(':') >= 0) {
                throw new IllegalArgumentException("header name must not contain ':' but was " + name);
            }
            if (name.indexOf('\r') >= 0 || name.indexOf('\n') >= 0
                    || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("header name and value must not contain CR or LF");
            }
            copy.put(name, value);
        }
        return copy;
    }

    /**
     * 判断字符串是否为 {@code null} 或全空白。
     *
     * @param value 待判定字符串
     * @return 为 {@code null} 或全空白时 {@code true}
     */
    private static boolean isBlank(String value) {
        if (value == null) {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isWhitespace(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
