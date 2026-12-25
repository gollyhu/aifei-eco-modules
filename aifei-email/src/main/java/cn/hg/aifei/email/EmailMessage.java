/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email;

import cn.hg.aifei.email.internal.EmailErrors;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 发送消息值对象（不可变，Builder 模式）：承载收件人、抄送、密送、主题、纯文本正文、HTML 内容与附件字节。
 *
 * <p>构建期（{@link Builder#build()}）校验收件人非空、主题非空白；正文与 HTML 均未设置时按空正文发送。
 * 集合与附件字节在构建期复制，实例可安全跨线程复用。</p>
 */
public final class EmailMessage {

    private final List<String> to;
    private final List<String> cc;
    private final List<String> bcc;
    private final String subject;
    private final String body;
    private final String html;
    private final Map<String, byte[]> attachments;

    /**
     * 由 Builder 组装的包内构造器：全部字段按不可变副本保存，附件字节即刻复制。
     *
     * @param builder 已校验的构建器
     */
    EmailMessage(Builder builder) {
        this.to = immutableList(builder.to);
        this.cc = immutableList(builder.cc);
        this.bcc = immutableList(builder.bcc);
        this.subject = builder.subject;
        this.body = builder.body;
        this.html = builder.html;
        this.attachments = immutableAttachments(builder.attachments);
    }

    /**
     * 创建消息构建器。
     *
     * @return 新的构建器实例
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return 收件人列表（不可变副本，至少一个元素）
     */
    public List<String> to() {
        return to;
    }

    /**
     * @return 抄送列表（不可变副本，无抄送时为空列表）
     */
    public List<String> cc() {
        return cc;
    }

    /**
     * @return 密送列表（不可变副本，无密送时为空列表）
     */
    public List<String> bcc() {
        return bcc;
    }

    /**
     * @return 邮件主题（非空白）
     */
    public String subject() {
        return subject;
    }

    /**
     * @return 纯文本正文，未设置时为 {@code null}
     */
    public String body() {
        return body;
    }

    /**
     * @return HTML 内容，未设置时为 {@code null}
     */
    public String html() {
        return html;
    }

    /**
     * 附件（显示名 → 字节）；每次调用逐项复制字节数组与映射，防止外部篡改内部状态。
     *
     * @return 附件 Map（不可变结构，值为字节副本，无附件时为空 Map）
     */
    public Map<String, byte[]> attachments() {
        return immutableAttachments(attachments);
    }

    /**
     * 复制为不可变列表。
     *
     * @param source 原列表
     * @return 不可变副本
     */
    private static List<String> immutableList(List<String> source) {
        return Collections.unmodifiableList(new ArrayList<String>(source));
    }

    /**
     * 复制附件映射并对每个字节数组做防御性克隆，返回不可变 Map。
     *
     * @param source 原附件映射
     * @return 不可变副本（值为字节副本）
     */
    private static Map<String, byte[]> immutableAttachments(Map<String, byte[]> source) {
        Map<String, byte[]> copy = new LinkedHashMap<String, byte[]>();
        for (Map.Entry<String, byte[]> entry : source.entrySet()) {
            byte[] data = entry.getValue();
            copy.put(entry.getKey(), data == null ? null : data.clone());
        }
        return Collections.unmodifiableMap(copy);
    }

    /**
     * 消息构建器（内部类，不增加根包公共类型计数）。
     *
     * <p>非线程安全、一次性使用；{@link #build()} 校验收件人非空、主题非空白；空白地址与
     * 名称为空白或字节为 {@code null} / 空数组的附件在追加时忽略。</p>
     */
    public static final class Builder {

        private final List<String> to = new ArrayList<String>();
        private final List<String> cc = new ArrayList<String>();
        private final List<String> bcc = new ArrayList<String>();
        private final Map<String, byte[]> attachments = new LinkedHashMap<String, byte[]>();

        private String subject;
        private String body;
        private String html;

        /**
         * 构造空构建器。
         */
        Builder() {
        }

        /**
         * 追加收件人（可变参数）。
         *
         * @param addresses 收件人地址，空白项忽略
         * @return 本构建器
         */
        public Builder to(String... addresses) {
            addAll(to, addresses);
            return this;
        }

        /**
         * 追加抄送（可变参数）。
         *
         * @param addresses 抄送地址，空白项忽略
         * @return 本构建器
         */
        public Builder cc(String... addresses) {
            addAll(cc, addresses);
            return this;
        }

        /**
         * 追加密送（可变参数）。
         *
         * @param addresses 密送地址，空白项忽略
         * @return 本构建器
         */
        public Builder bcc(String... addresses) {
            addAll(bcc, addresses);
            return this;
        }

        /**
         * 设置主题。
         *
         * @param value 主题，不得为空白
         * @return 本构建器
         */
        public Builder subject(String value) {
            this.subject = value;
            return this;
        }

        /**
         * 设置纯文本正文。
         *
         * @param value 正文，可为 {@code null}
         * @return 本构建器
         */
        public Builder body(String value) {
            this.body = value;
            return this;
        }

        /**
         * 设置 HTML 内容。
         *
         * @param value 已渲染好的完整 HTML 内容，可为 {@code null}
         * @return 本构建器
         */
        public Builder html(String value) {
            this.html = value;
            return this;
        }

        /**
         * 追加单个附件。
         *
         * @param name 附件显示名，空白时忽略
         * @param data 附件字节，{@code null} 或空数组时忽略
         * @return 本构建器
         */
        public Builder attachment(String name, byte[] data) {
            if (name != null && !name.trim().isEmpty() && data != null && data.length > 0) {
                this.attachments.put(name, data.clone());
            }
            return this;
        }

        /**
         * 构建不可变消息对象。
         *
         * @return 消息值对象
         * @throws EmailException 收件人为空、主题为空白
         */
        public EmailMessage build() {
            if (to.isEmpty()) {
                throw EmailErrors.emptyRecipients();
            }
            if (subject == null || subject.trim().isEmpty()) {
                throw EmailErrors.blankSubject();
            }
            return new EmailMessage(this);
        }

        /**
         * 追加多个地址，{@code null} 数组忽略。
         *
         * @param target    目标地址列表
         * @param addresses 地址数组
         * @return 本构建器
         */
        private Builder addAll(List<String> target, String... addresses) {
            if (addresses != null) {
                for (String address : addresses) {
                    add(target, address);
                }
            }
            return this;
        }

        /**
         * 追加单个地址，空白项忽略。
         *
         * @param target  目标地址列表
         * @param address 地址
         */
        private static void add(List<String> target, String address) {
            if (address != null && !address.trim().isEmpty()) {
                target.add(address.trim());
            }
        }
    }
}
