/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal.smtp;

import cn.hg.aifei.email.EmailClient;
import cn.hg.aifei.email.EmailException;
import cn.hg.aifei.email.EmailMessage;
import cn.hg.aifei.email.internal.EmailChannelManager;
import cn.hg.aifei.email.internal.EmailErrors;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.Map;
import javax.activation.DataHandler;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Session;
import javax.mail.internet.AddressException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeBodyPart;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.mail.internet.MimePart;
import javax.mail.internet.MimeUtility;
import javax.mail.util.ByteArrayDataSource;

/**
 * {@link EmailClient} 的 SMTP 发送实现：消息校验 → 地址解析 → 每次发送新建 {@code MimeMessage} 并组装
 * MIME（正文 text/plain 在前、text/html 在后，附件字节内存直传）→ 经 {@code Transport} 发送 → 异常分类。
 *
 * <p>每次 {@code send} 新建 {@code MimeMessage}，发送之间不共享可变对象；{@code Session} 与发件地址
 * 只读共享，可并发调用，模块不额外加锁。停止装配后已持有的客户端经装配状态检查同样调用失败。</p>
 */
public final class SmtpEmailClient implements EmailClient {

    /**
     * MIME 发送函数（测试注入点，非公共面）：默认实现调用 {@code javax.mail.Transport.send}。
     */
    public interface Transport {

        /**
         * 发送已组装完成的 MIME 消息。
         *
         * @param message MIME 消息
         * @throws MessagingException SMTP 或网络失败
         */
        void send(MimeMessage message) throws MessagingException;
    }

    private static final String CHARSET = "UTF-8";
    private static final String HTML_TYPE = "text/html; charset=UTF-8";
    private static final String OCTET_STREAM = "application/octet-stream";
    private static final int MAX_CAUSE_DEPTH = 16;

    private final String channelName;
    private final Session session;
    private final InternetAddress from;

    /**
     * 仅由同包 {@link SmtpClientFactory} 构建调用。
     *
     * @param channelName 通道标识
     * @param session     JavaMail 会话（线程安全，只读共享）
     * @param from        已解析的发件地址
     */
    SmtpEmailClient(String channelName, Session session, InternetAddress from) {
        this.channelName = channelName;
        this.session = session;
        this.from = from;
    }

    /**
     * {@inheritDoc}
     *
     * @throws EmailException 消息为空、插件未启动或已停止、地址非法、SMTP 返回错误、网络异常
     */
    @Override
    public void send(EmailMessage message) {
        if (message == null) {
            throw EmailErrors.messageNull();
        }
        if (!EmailChannelManager.isStarted()) {
            throw EmailErrors.notStarted();
        }
        InternetAddress[] to = parseAddresses(message.to());
        InternetAddress[] cc = parseAddresses(message.cc());
        InternetAddress[] bcc = parseAddresses(message.bcc());
        try {
            MimeMessage mime = compose(message, to, cc, bcc);
            dispatch(mime);
        } catch (MessagingException e) {
            throw translate(e);
        }
    }

    /**
     * 返回本实例绑定的通道标识。
     *
     * @return 通道标识
     */
    @Override
    public String channelName() {
        return channelName;
    }

    /**
     * 组装一封完整的 MIME 消息：发件人、收件人 / 抄送 / 密送、UTF-8 主题与正文 / 附件内容。
     *
     * @param message 邮件消息
     * @param to      收件人
     * @param cc      抄送
     * @param bcc     密送
     * @return 组装完成的 MIME 消息（本次调用独有）
     * @throws MessagingException MIME 头或内容写入失败
     */
    private MimeMessage compose(EmailMessage message, InternetAddress[] to, InternetAddress[] cc,
            InternetAddress[] bcc) throws MessagingException {
        MimeMessage mime = new MimeMessage(session);
        mime.setFrom(from);
        mime.setRecipients(Message.RecipientType.TO, to);
        if (cc.length > 0) {
            mime.setRecipients(Message.RecipientType.CC, cc);
        }
        if (bcc.length > 0) {
            mime.setRecipients(Message.RecipientType.BCC, bcc);
        }
        mime.setSubject(message.subject(), CHARSET);
        applyContent(mime, message);
        return mime;
    }

    /**
     * 写入正文与附件：无附件时正文直接作为消息内容，有附件时正文与附件构成 multipart/mixed。
     *
     * @param mime    目标 MIME 消息
     * @param message 邮件消息
     * @throws MessagingException 内容写入失败
     */
    private void applyContent(MimeMessage mime, EmailMessage message) throws MessagingException {
        Map<String, byte[]> attachments = message.attachments();
        if (attachments.isEmpty()) {
            applyBody(mime, message);
            return;
        }
        MimeMultipart mixed = new MimeMultipart("mixed");
        MimeBodyPart body = new MimeBodyPart();
        applyBody(body, message);
        mixed.addBodyPart(body);
        for (Map.Entry<String, byte[]> entry : attachments.entrySet()) {
            mixed.addBodyPart(attachmentPart(entry.getKey(), entry.getValue()));
        }
        mime.setContent(mixed);
    }

    /**
     * 写入正文：纯文本与 HTML 同时存在时构成 multipart/alternative（text/plain 在前、text/html 在后），
     * 只有一项时直接作为该部分内容，都没有时按空纯文本发送。
     *
     * @param target  承载正文的消息或消息部件
     * @param message 邮件消息
     * @throws MessagingException 内容写入失败
     */
    private void applyBody(MimePart target, EmailMessage message) throws MessagingException {
        String body = message.body();
        String html = message.html();
        boolean hasBody = notBlank(body);
        boolean hasHtml = notBlank(html);
        if (hasBody && hasHtml) {
            MimeMultipart alternative = new MimeMultipart("alternative");
            alternative.addBodyPart(textPart(body));
            alternative.addBodyPart(htmlPart(html));
            target.setContent(alternative);
        } else if (hasHtml) {
            target.setContent(html, HTML_TYPE);
        } else {
            target.setText(hasBody ? body : "", CHARSET);
        }
    }

    /**
     * 构建 text/plain 正文部件（UTF-8）。
     *
     * @param text 纯文本正文
     * @return 正文部件
     * @throws MessagingException 内容写入失败
     */
    private MimeBodyPart textPart(String text) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setText(text, CHARSET);
        return part;
    }

    /**
     * 构建 text/html 正文部件（UTF-8）。
     *
     * @param html HTML 内容
     * @return 正文部件
     * @throws MessagingException 内容写入失败
     */
    private MimeBodyPart htmlPart(String html) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setContent(html, HTML_TYPE);
        return part;
    }

    /**
     * 构建附件部件：字节经内存数据源直传（不落盘），显示名按 RFC 2047 编码。
     *
     * @param name 附件显示名
     * @param data 附件字节
     * @return 附件部件
     * @throws MessagingException 内容写入失败
     */
    private MimeBodyPart attachmentPart(String name, byte[] data) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new ByteArrayDataSource(data, OCTET_STREAM)));
        try {
            part.setFileName(MimeUtility.encodeText(name, CHARSET, "B"));
        } catch (UnsupportedEncodingException e) {
            throw new MessagingException("attachment name encoding failed", e);
        }
        return part;
    }

    /**
     * 发送 MIME 消息：未注入发送函数时调用 {@code javax.mail.Transport.send}，否则交由注入函数。
     *
     * @param mime MIME 消息
     * @throws MessagingException SMTP 或网络失败
     */
    private void dispatch(MimeMessage mime) throws MessagingException {
        Transport injected = SmtpClientFactory.transport();
        if (injected == null) {
            javax.mail.Transport.send(mime);
            return;
        }
        injected.send(mime);
    }

    /**
     * 解析地址列表：任一项解析失败即报地址非法。
     *
     * @param addresses 地址原文列表（构建期已过滤空白项）
     * @return 解析后的地址数组
     * @throws EmailException 地址非法
     */
    private static InternetAddress[] parseAddresses(List<String> addresses) {
        InternetAddress[] parsed = new InternetAddress[addresses.size()];
        for (int i = 0; i < addresses.size(); i++) {
            String raw = addresses.get(i);
            try {
                parsed[i] = new InternetAddress(raw);
            } catch (AddressException e) {
                throw EmailErrors.invalidAddress(raw);
            }
        }
        return parsed;
    }

    /**
     * 按异常链分类：链上任一层为 {@link IOException}（含套接字异常 / 连接异常 / 超时异常）判为网络错误，
     * 否则判为 SMTP 返回错误。
     *
     * @param cause MIME 发送抛出的异常
     * @return 模块统一异常（保留原因为 cause）
     */
    private EmailException translate(MessagingException cause) {
        if (hasNetworkCause(cause, 0)) {
            return EmailErrors.networkError(channelName, cause);
        }
        return EmailErrors.smtpError(channelName, cause);
    }

    /**
     * 判定异常链中是否存在网络类异常：同时遍历 {@code getCause()} 链与
     * {@link MessagingException#getNextException()} 链，深度上限用于防御异常链环。
     *
     * @param error 起始异常
     * @param depth 当前深度
     * @return 是否存在网络类异常
     */
    private boolean hasNetworkCause(Throwable error, int depth) {
        if (error == null || depth > MAX_CAUSE_DEPTH) {
            return false;
        }
        if (error instanceof IOException) {
            return true;
        }
        if (error instanceof MessagingException) {
            MessagingException messaging = (MessagingException) error;
            if (hasNetworkCause(messaging.getNextException(), depth + 1)) {
                return true;
            }
        }
        return hasNetworkCause(error.getCause(), depth + 1);
    }

    /**
     * 判断字符串非空白。
     *
     * @param value 待判定值
     * @return 非 {@code null} 且去空白后非空
     */
    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
