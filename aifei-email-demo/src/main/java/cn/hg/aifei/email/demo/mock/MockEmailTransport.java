/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.demo.mock;

import cn.hg.aifei.email.internal.smtp.SmtpEmailClient;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import javax.mail.Address;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Multipart;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeUtility;

/**
 * demo 用 MIME 发送函数：把即将发送的 {@code MimeMessage} 写出字节后重新解析为可展示摘要，零外网。
 *
 * <p>摘要取自真正会出现在连接上的报文（RFC 2047 编码后的主题 / 显示名 / 附件名还原为原文、
 * multipart 层次、附件字节数），因此页面看到的就是本次发送的 MIME 实际形态；绝不建立 SMTP 连接、
 * 绝不外发邮件。</p>
 */
public final class MockEmailTransport implements SmtpEmailClient.Transport {

    private final List<Map<String, Object>> captured =
            Collections.synchronizedList(new ArrayList<Map<String, Object>>());

    /**
     * 捕获一封邮件：序列化后重解析为摘要并记录，不抛异常即模拟发送成功。
     *
     * @param message 已组装完成的 MIME 消息
     * @throws MessagingException 序列化或解析失败
     */
    @Override
    public void send(MimeMessage message) throws MessagingException {
        Map<String, Object> summary = summarize(message);
        captured.add(summary);
        System.out.println("[mock-transport] captured to=" + summary.get("to")
                + ", subject=" + summary.get("subject")
                + ", attachments=" + ((List<?>) summary.get("attachments")).size());
    }

    /**
     * @return 全部已捕获摘要（按捕获顺序的只读快照）
     */
    public List<Map<String, Object>> captured() {
        synchronized (captured) {
            return Collections.unmodifiableList(new ArrayList<Map<String, Object>>(captured));
        }
    }

    /**
     * @return 最近一次捕获摘要，尚无捕获时为 {@code null}
     */
    public Map<String, Object> last() {
        synchronized (captured) {
            return captured.isEmpty() ? null : captured.get(captured.size() - 1);
        }
    }

    /**
     * @return 已捕获数量
     */
    public int count() {
        return captured.size();
    }

    /**
     * 清空已捕获摘要（页面回到空态）。
     */
    public void clear() {
        captured.clear();
    }

    /**
     * 写出消息字节并重新解析，提取发件人 / 收件人 / 主题 / 正文 / 附件等可展示字段。
     *
     * @param original 发送函数收到的消息
     * @return 可展示摘要（Map 字段顺序稳定）
     * @throws MessagingException 写出或重解析失败
     */
    private static Map<String, Object> summarize(MimeMessage original) throws MessagingException {
        try {
            original.saveChanges();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            original.writeTo(buffer);
            MimeMessage wire = new MimeMessage(Session.getInstance(new Properties()),
                    new ByteArrayInputStream(buffer.toByteArray()));
            Map<String, Object> summary = new LinkedHashMap<String, Object>();
            Address[] from = wire.getFrom();
            summary.put("from", addressOf(from));
            summary.put("fromName", personalOf(from));
            summary.put("to", addressesOf(wire.getRecipients(Message.RecipientType.TO)));
            summary.put("cc", addressesOf(wire.getRecipients(Message.RecipientType.CC)));
            summary.put("bcc", addressesOf(wire.getRecipients(Message.RecipientType.BCC)));
            summary.put("subject", wire.getSubject());
            summary.put("topLevelContentType", baseType(wire.getContentType()));
            summary.put("text", null);
            summary.put("html", null);
            List<Map<String, Object>> attachments = new ArrayList<Map<String, Object>>();
            collect(wire, summary, attachments);
            summary.put("attachments", attachments);
            return summary;
        } catch (IOException e) {
            throw new MessagingException("mock transport 序列化消息失败", e);
        }
    }

    /**
     * 递归遍历 multipart 容器：正文写入 {@code text} / {@code html}，带显示名的部件记为附件摘要。
     *
     * @param part        当前部件
     * @param summary     摘要（正文直接写入）
     * @param attachments 附件摘要收集结果
     * @throws MessagingException 读取部件失败
     * @throws IOException        读取内容失败
     */
    private static void collect(Part part, Map<String, Object> summary, List<Map<String, Object>> attachments)
            throws MessagingException, IOException {
        Object content = part.getContent();
        if (content instanceof Multipart) {
            Multipart multipart = (Multipart) content;
            for (int i = 0; i < multipart.getCount(); i++) {
                collect(multipart.getBodyPart(i), summary, attachments);
            }
            return;
        }
        String fileName = part.getFileName();
        if (fileName != null) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("name", decodeText(fileName));
            item.put("size", Integer.valueOf(readAll(part.getInputStream()).length));
            item.put("contentType", baseType(part.getContentType()));
            attachments.add(item);
            return;
        }
        if (!(content instanceof String)) {
            return;
        }
        String type = baseType(part.getContentType());
        if ("text/html".equals(type)) {
            summary.put("html", content);
        } else if ("text/plain".equals(type)) {
            summary.put("text", content);
        }
    }

    /**
     * 取首个地址的裸地址，无发件人时返回 {@code null}。
     *
     * @param addresses 地址数组
     * @return 裸地址或 {@code null}
     */
    private static String addressOf(Address[] addresses) {
        InternetAddress first = firstOf(addresses);
        return first == null ? null : first.getAddress();
    }

    /**
     * 取首个地址的显示名（已解码），未设置时返回 {@code null}。
     *
     * @param addresses 地址数组
     * @return 显示名或 {@code null}
     */
    private static String personalOf(Address[] addresses) {
        InternetAddress first = firstOf(addresses);
        return first == null ? null : first.getPersonal();
    }

    /**
     * 取地址数组首项，空数组或 {@code null} 返回 {@code null}。
     *
     * @param addresses 地址数组
     * @return 首个地址或 {@code null}
     */
    private static InternetAddress firstOf(Address[] addresses) {
        return addresses == null || addresses.length == 0 ? null : (InternetAddress) addresses[0];
    }

    /**
     * 把地址数组转为裸地址列表，{@code null} 视为空列表。
     *
     * @param addresses 地址数组
     * @return 裸地址列表
     */
    private static List<String> addressesOf(Address[] addresses) {
        if (addresses == null) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<String>();
        for (Address address : addresses) {
            result.add(((InternetAddress) address).getAddress());
        }
        return result;
    }

    /**
     * 解码 RFC 2047 编码字面为原文，无法解码时原样返回。
     *
     * @param value 头原值
     * @return 解码后的文本
     */
    private static String decodeText(String value) {
        try {
            return MimeUtility.decodeText(value);
        } catch (UnsupportedEncodingException e) {
            return value;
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
     * 读取输入流全部字节并关闭流。
     *
     * @param in 输入流
     * @return 内容字节
     * @throws IOException 读取失败
     */
    private static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read = in.read(buffer);
            while (read >= 0) {
                out.write(buffer, 0, read);
                read = in.read(buffer);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
