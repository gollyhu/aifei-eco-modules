/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal;

import cn.hg.aifei.email.EmailException;

/**
 * {@link EmailException} 唯一构造点与全部异常消息措辞唯一定义点。
 *
 * <p>门禁锁定消息前缀只出现在本类；各实现类只调用本类工厂方法，不自拼消息、不泄漏第三方类型名。
 * 消息正文只取被包装原因的 {@code getMessage()}，不含第三方异常类名。</p>
 */
public final class EmailErrors {

    private static final String EMPTY = "<empty>";

    private EmailErrors() {
    }

    /** 装配入口构造时配置源为 {@code null}。 */
    public static EmailException propNull() {
        return new EmailException("email: prop can not be null");
    }

    /** 发送的消息对象为 {@code null}。 */
    public static EmailException messageNull() {
        return new EmailException("email: message must not be null");
    }

    /** 消息构建时收件人列表为空。 */
    public static EmailException emptyRecipients() {
        return new EmailException("email: recipient list must not be empty");
    }

    /** 消息构建时主题为空白。 */
    public static EmailException blankSubject() {
        return new EmailException("email: subject must not be blank");
    }

    /** 配置必填项缺失或为空白（消息含完整键名与原值）。 */
    public static EmailException requiredConfig(String fullKey, String rawValue) {
        return new EmailException("email: config " + fullKey + " is required but was: " + display(rawValue));
    }

    /** 配置项非法：键形状、通道名、选项、端口、TLS 取值或默认通道（消息含完整键名、原值与原因）。 */
    public static EmailException invalidConfig(String fullKey, String rawValue, String reason) {
        return new EmailException("email: config " + fullKey + " is invalid but was: " + display(rawValue)
                + ", reason: " + reason);
    }

    /** 插件未启动或已停止时调用门面或已持有的客户端。 */
    public static EmailException notStarted() {
        return new EmailException("email: plugin not started or stopped, call EmailPlugin.start() first");
    }

    /** 通道不存在（按名取用未登记通道或默认通道未登记）。 */
    public static EmailException channelNotFound(String name) {
        return new EmailException("email: channel not found: " + display(name));
    }

    /** 邮件内核（com.sun.mail:javax.mail）或其传递依赖缺失。 */
    public static EmailException dependencyMissing() {
        return new EmailException("email: com.sun.mail:javax.mail:1.6.2 is required,"
                + " add it to your dependencies");
    }

    /** 地址非法（发件地址装配期解析失败，或收件人 / 抄送 / 密送解析失败）。 */
    public static EmailException invalidAddress(String rawValue) {
        return new EmailException("email: invalid address: " + display(rawValue));
    }

    /** SMTP 返回错误（认证失败 / 收件人被拒等），保留 cause。 */
    public static EmailException smtpError(String channel, Throwable cause) {
        return new EmailException("email: smtp error on channel " + channel + ", cause: " + causeMessage(cause), cause);
    }

    /** 发送底层网络异常，保留 cause。 */
    public static EmailException networkError(String channel, Throwable cause) {
        return new EmailException("email: network error on channel " + channel + ", cause: " + causeMessage(cause),
                cause);
    }

    /**
     * 空白与 {@code null} 原值统一显示占位符，其余原样返回。
     *
     * @param value 配置原值
     * @return 可读原值
     */
    private static String display(String value) {
        return value == null || value.trim().isEmpty() ? EMPTY : value;
    }

    /**
     * 取被包装原因的可读描述：沿 cause 链取最深一层的非空消息。
     *
     * <p>外层包装异常的 {@code getMessage()} 通常是内层异常的 {@code toString()}（含第三方异常类名），
     * 故下沉到最深层，保证消息正文不含第三方类型名。</p>
     *
     * @param cause 被包装原因
     * @return 可读描述，无可用消息时返回占位符
     */
    private static String causeMessage(Throwable cause) {
        String message = null;
        Throwable current = cause;
        while (current != null) {
            String text = current.getMessage();
            if (text != null && !text.trim().isEmpty()) {
                message = text;
            }
            current = current.getCause();
        }
        return message == null ? EMPTY : message;
    }
}
