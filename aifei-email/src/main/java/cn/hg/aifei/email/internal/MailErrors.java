/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal;

import cn.hg.aifei.email.MailException;

/**
 * {@link MailException} 唯一构造点与全部异常消息措辞唯一定义点。
 *
 * <p>门禁锁定消息前缀只出现在本类；各实现类只调用本类工厂方法，不自拼消息、不泄漏第三方类型名。
 * 消息正文只取被包装原因的 {@code getMessage()}，不含第三方异常类名。</p>
 */
public final class MailErrors {

    private static final String EMPTY = "<empty>";

    private MailErrors() {
    }

    /** 装配入口构造时配置源为 {@code null}。 */
    public static MailException propNull() {
        return new MailException("email: prop can not be null");
    }

    /** 发送的消息对象为 {@code null}。 */
    public static MailException messageNull() {
        return new MailException("email: message must not be null");
    }

    /** 消息构建时收件人列表为空。 */
    public static MailException emptyRecipients() {
        return new MailException("email: recipient list must not be empty");
    }

    /** 消息构建时主题为空白。 */
    public static MailException blankSubject() {
        return new MailException("email: subject must not be blank");
    }

    /** 主实例或已声明扩展实例的必填项缺失或为空白（消息含完整键名与原值）。 */
    public static MailException requiredConfig(String fullKey, String rawValue) {
        return new MailException("email: config " + fullKey + " is required but was: " + display(rawValue));
    }

    /** 插件未启动或已停止时调用门面。 */
    public static MailException notStarted() {
        return new MailException("email: plugin not started or stopped, call EmailPlugin.start() first");
    }

    /** 按名取用的通道未登记（含默认通道缺失）。 */
    public static MailException channelNotFound(String name) {
        return new MailException("email: channel not found: " + display(name));
    }

    /** 扩展实例名单项非法（空项 / 含非法字符 / 保留字 / 重名 / 占用了主实例名）。 */
    public static MailException invalidConfig(String fullKey, String rawValue, String reason) {
        return new MailException("email: config " + fullKey + " is invalid but was: " + display(rawValue)
                + ", reason: " + reason);
    }

    /** 邮件内核（sms4j-Email-core）探测失败。 */
    public static MailException sms4jMissing() {
        return new MailException("email: org.dromara.sms4j:sms4j-Email-core:3.3.6 is required,"
                + " add it to your dependencies");
    }

    /** 整数配置项格式非法（消息含键名与原值）。 */
    public static MailException invalidInteger(String fullKey, String rawValue) {
        return new MailException("email: config " + fullKey + " must be an integer but was: " + display(rawValue));
    }

    /** SMTP 返回错误（认证失败 / 收件人拒绝等），保留 cause。 */
    public static MailException smtpError(String channel, Throwable cause) {
        return new MailException("email: smtp error on channel " + channel + ", cause: " + causeMessage(cause), cause);
    }

    /** 发送底层网络异常，保留 cause。 */
    public static MailException networkError(String channel, Throwable cause) {
        return new MailException("email: network error on channel " + channel + ", cause: " + causeMessage(cause),
                cause);
    }

    /** 消息构建时 HTML 内容串与 HTML 模板名同时非空（互斥）。 */
    public static MailException mutuallyExclusiveHtml() {
        return new MailException("email: htmlContent and htmlTemplateName are mutually exclusive");
    }

    /** 附件字节写入临时文件失败，保留 cause。 */
    public static MailException attachmentWriteFailed(String name, Throwable cause) {
        return new MailException("email: failed to write attachment " + name + " to temp file, cause: "
                + causeMessage(cause), cause);
    }

    /** HTML 模板经上下文类加载器从 classpath 加载不到。 */
    public static MailException htmlTemplateNotFound(String name) {
        return new MailException("email: html template not found: " + display(name) + " on classpath template/");
    }

    /** 装配期构建 SMTP 客户端失败，保留 cause。 */
    public static MailException buildClientFailed(String channel, Throwable cause) {
        return new MailException("email: failed to build smtp client for channel " + channel + ", cause: "
                + causeMessage(cause), cause);
    }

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
