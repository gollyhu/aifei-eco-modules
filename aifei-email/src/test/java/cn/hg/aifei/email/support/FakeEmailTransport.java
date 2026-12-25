/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.support;

import cn.hg.aifei.email.internal.smtp.SmtpEmailClient;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Multipart;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeUtility;

/**
 * 模拟 SMTP 传输：捕获即将发出的 MIME 消息并按「序列化后重新解析」的方式暴露可断言结构。
 *
 * <p>捕获到的消息会先写出为字节再解析回 {@code MimeMessage}，因此断言对象就是真正会出现在连接上的
 * 头部与内容（RFC 2047 编码的主题、发件人显示名与附件显示名、multipart 层次、附件字节）；
 * 全程零网络。预置失败异常时 {@link #send(MimeMessage)} 直接抛出它，用于覆盖发送期异常分类。</p>
 */
public final class FakeEmailTransport implements SmtpEmailClient.Transport {

    private final List<Sent> sent = Collections.synchronizedList(new ArrayList<Sent>());
    private volatile MessagingException failure;

    /**
     * 发送消息：预置失败异常时抛出它，否则捕获并解析消息以便断言。
     *
     * @param message 已组装完成的 MIME 消息
     * @throws MessagingException 预置的失败异常
     */
    @Override
    public void send(MimeMessage message) throws MessagingException {
        MessagingException preset = failure;
        if (preset != null) {
            throw preset;
        }
        sent.add(new Sent(message));
    }

    /**
     * 预置下一次及之后每次发送都会抛出的异常。
     *
     * @param value 待抛出的异常
     */
    public void failWith(MessagingException value) {
        this.failure = value;
    }

    /**
     * 取消预置的失败异常，恢复捕获消息。
     */
    public void clearFailure() {
        this.failure = null;
    }

    /**
     * @return 已捕获消息的数量
     */
    public int count() {
        return sent.size();
    }

    /**
     * @return 最近一次捕获的消息
     */
    public Sent last() {
        if (sent.isEmpty()) {
            throw new IllegalStateException("尚未捕获到任何邮件");
        }
        return sent.get(sent.size() - 1);
    }

    /**
     * @return 全部捕获消息（按发送顺序）
     */
    public List<Sent> all() {
        synchronized (sent) {
            return new ArrayList<Sent>(sent);
        }
    }

    /**
     * 一条已捕获消息的断言视图。
     */
    public static final class Sent {

        private final MimeMessage original;
        private final MimeMessage wire;
        private final List<Leaf> leaves;

        /**
         * 保存原始消息引用，并把消息写出后重新解析为便于断言的 {@code MimeMessage}。
         *
         * @param original 传输函数收到的原始消息
         */
        Sent(MimeMessage original) {
            this.original = original;
            try {
                original.saveChanges();
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                original.writeTo(buffer);
                this.wire = new MimeMessage(Session.getInstance(new Properties()),
                        new ByteArrayInputStream(buffer.toByteArray()));
                this.leaves = parse(wire);
            } catch (MessagingException e) {
                throw new IllegalStateException("模拟传输序列化消息失败", e);
            } catch (IOException e) {
                throw new IllegalStateException("模拟传输序列化消息失败", e);
            }
        }

        /**
         * @return 传输函数收到的原始消息实例
         */
        public MimeMessage original() {
            return original;
        }

        /**
         * @return 解码后的主题
         */
        public String subject() {
            try {
                return wire.getSubject();
            } catch (MessagingException e) {
                throw new IllegalStateException("读取主题失败", e);
            }
        }

        /**
         * @return 主题头原值（可用于断言 RFC 2047 编码）
         */
        public String rawSubject() {
            return header("Subject");
        }

        /**
         * @return 发件人裸地址
         */
        public String fromAddress() {
            return from().getAddress();
        }

        /**
         * @return 发件人显示名（已解码，未设置时为 {@code null}）
         */
        public String fromPersonal() {
            return from().getPersonal();
        }

        /**
         * @return 发件人头原值（可用于断言 RFC 2047 编码）
         */
        public String rawFrom() {
            return header("From");
        }

        /**
         * 取指定类型的收件人地址列表。
         *
         * @param type 收件人类型
         * @return 地址列表（无该类型收件人时为空列表）
         */
        public List<String> recipients(Message.RecipientType type) {
            try {
                javax.mail.Address[] addresses = wire.getRecipients(type);
                if (addresses == null) {
                    return Collections.emptyList();
                }
                List<String> result = new ArrayList<String>();
                for (javax.mail.Address address : addresses) {
                    result.add(((InternetAddress) address).getAddress());
                }
                return result;
            } catch (MessagingException e) {
                throw new IllegalStateException("读取收件人失败", e);
            }
        }

        /**
         * @return 顶层内容类型（去掉参数部分，如 {@code multipart/mixed}）
         */
        public String topLevelContentType() {
            try {
                return baseType(wire.getContentType());
            } catch (MessagingException e) {
                throw new IllegalStateException("读取内容类型失败", e);
            }
        }

        /**
         * @return 正文各部件的内容类型（按在消息中出现的顺序，不含附件）
         */
        public List<String> bodyContentTypes() {
            List<String> types = new ArrayList<String>();
            for (Leaf leaf : leaves) {
                if (leaf.fileName() == null) {
                    types.add(leaf.contentType());
                }
            }
            return types;
        }

        /**
         * @return 纯文本正文，不存在时为 {@code null}
         */
        public String plainBody() {
            for (Leaf leaf : leaves) {
                if (leaf.fileName() == null && "text/plain".equals(leaf.contentType())) {
                    return leaf.text();
                }
            }
            return null;
        }

        /**
         * @return HTML 正文，不存在时为 {@code null}
         */
        public String htmlBody() {
            for (Leaf leaf : leaves) {
                if (leaf.fileName() == null && "text/html".equals(leaf.contentType())) {
                    return leaf.text();
                }
            }
            return null;
        }

        /**
         * @return 附件部件（按在消息中出现的顺序）
         */
        public List<Leaf> attachmentLeaves() {
            List<Leaf> result = new ArrayList<Leaf>();
            for (Leaf leaf : leaves) {
                if (leaf.fileName() != null) {
                    result.add(leaf);
                }
            }
            return result;
        }

        /**
         * @return 附件映射：解码后的显示名 → 字节
         */
        public Map<String, byte[]> attachments() {
            Map<String, byte[]> result = new LinkedHashMap<String, byte[]>();
            for (Leaf leaf : attachmentLeaves()) {
                result.put(leaf.fileName(), leaf.bytes());
            }
            return result;
        }

        /**
         * 读取指定名称的头原值。
         *
         * @param name 头名称
         * @return 头原值，不存在时为 {@code null}
         */
        private String header(String name) {
            try {
                String[] values = wire.getHeader(name);
                return values == null || values.length == 0 ? null : values[0];
            } catch (MessagingException e) {
                throw new IllegalStateException("读取邮件头失败: " + name, e);
            }
        }

        /**
         * 取发件人地址对象。
         *
         * @return 发件人地址对象
         */
        private InternetAddress from() {
            try {
                javax.mail.Address[] addresses = wire.getFrom();
                if (addresses == null || addresses.length == 0) {
                    throw new IllegalStateException("邮件缺少发件人");
                }
                return (InternetAddress) addresses[0];
            } catch (MessagingException e) {
                throw new IllegalStateException("读取发件人失败", e);
            }
        }
    }

    /**
     * 消息叶子部件（正文部件或附件部件）的断言视图。
     */
    public static final class Leaf {

        private final String contentType;
        private final String fileName;
        private final String rawDisposition;
        private final byte[] bytes;
        private final String text;

        /**
         * @param contentType    基础内容类型
         * @param fileName       解码后的显示名（正文部件为 {@code null}）
         * @param rawDisposition 附件处置头原值
         * @param bytes          部件内容字节
         * @param text           文本部件的正文（非文本部件为 {@code null}）
         */
        Leaf(String contentType, String fileName, String rawDisposition, byte[] bytes, String text) {
            this.contentType = contentType;
            this.fileName = fileName;
            this.rawDisposition = rawDisposition;
            this.bytes = bytes;
            this.text = text;
        }

        /**
         * @return 基础内容类型
         */
        public String contentType() {
            return contentType;
        }

        /**
         * @return 解码后的显示名，正文部件为 {@code null}
         */
        public String fileName() {
            return fileName;
        }

        /**
         * @return 附件处置头原值（可用于断言 RFC 2047 编码）
         */
        public String rawDisposition() {
            return rawDisposition;
        }

        /**
         * @return 部件内容字节副本
         */
        public byte[] bytes() {
            return bytes.clone();
        }

        /**
         * @return 文本部件的正文，非文本部件为 {@code null}
         */
        public String text() {
            return text;
        }
    }

    /**
     * 递归收集全部叶子部件。
     *
     * @param part 起始部件
     * @return 叶子部件列表（按在消息中出现的顺序）
     */
    private static List<Leaf> parse(Part part) throws MessagingException, IOException {
        List<Leaf> leaves = new ArrayList<Leaf>();
        collect(part, leaves);
        return Collections.unmodifiableList(leaves);
    }

    /**
     * 递归遍历 multipart 容器，把正文部件与附件部件收集为叶子。
     *
     * @param part   当前部件
     * @param leaves 收集结果
     */
    private static void collect(Part part, List<Leaf> leaves) throws MessagingException, IOException {
        Object content = part.getContent();
        if (content instanceof Multipart) {
            Multipart multipart = (Multipart) content;
            for (int i = 0; i < multipart.getCount(); i++) {
                collect(multipart.getBodyPart(i), leaves);
            }
            return;
        }
        String rawType = part.getContentType();
        String rawDisposition = rawDisposition(part);
        leaves.add(new Leaf(baseType(rawType), decodeFileName(part.getFileName()), rawDisposition,
                readAll(part.getInputStream()), content instanceof String ? (String) content : null));
    }

    /**
     * 取附件的处置头原值。
     *
     * @param part 当前部件
     * @return 处置头原值，不存在时为 {@code null}
     */
    private static String rawDisposition(Part part) throws MessagingException {
        String[] values = part.getHeader("Content-Disposition");
        return values == null || values.length == 0 ? null : values[0];
    }

    /**
     * 解码附件显示名（RFC 2047 编码字面还原为原文）。
     *
     * @param fileName 显示名原值
     * @return 解码后的显示名，原值为空时返回 {@code null}
     */
    private static String decodeFileName(String fileName) {
        if (fileName == null) {
            return null;
        }
        try {
            return MimeUtility.decodeText(fileName);
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException("解码附件显示名失败: " + fileName, e);
        }
    }

    /**
     * 取内容类型的基础部分（去掉 {@code ;} 之后的参数）。
     *
     * @param rawType 内容类型原值
     * @return 基础内容类型
     */
    private static String baseType(String rawType) {
        if (rawType == null) {
            return null;
        }
        int separator = rawType.indexOf(';');
        return (separator < 0 ? rawType : rawType.substring(0, separator)).trim();
    }

    /**
     * 读取部件内容字节。
     *
     * @param in 内容流
     * @return 内容字节
     */
    private static byte[] readAll(InputStream in) throws IOException, MessagingException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read = in.read(buffer);
            while (read > 0) {
                out.write(buffer, 0, read);
                read = in.read(buffer);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
