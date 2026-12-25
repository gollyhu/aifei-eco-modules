/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal.smtp;

import cn.hg.aifei.email.EmailClient;
import cn.hg.aifei.email.EmailException;
import cn.hg.aifei.email.internal.EmailErrors;
import java.io.UnsupportedEncodingException;
import java.util.Properties;
import javax.mail.Authenticator;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.internet.AddressException;
import javax.mail.internet.InternetAddress;

/**
 * SMTP 客户端构建唯一装配点：强类型配置 → JavaMail {@code Session} + 认证器 + 发件地址 →
 * {@link SmtpEmailClient}。
 *
 * <p>{@code password} 只经 {@code Authenticator} 提供，不写入会话 {@code Properties}；
 * {@code tls != none} 时显式开启服务器主机名校验。包级注入点 {@link #setTransport} 替换 MIME 发送函数
 * 供测试与示例工程离线验证，传 {@code null} 恢复默认 {@code javax.mail.Transport.send}。</p>
 */
public final class SmtpClientFactory {

    private static final String CHARSET = "UTF-8";

    private static volatile SmtpEmailClient.Transport transport;

    private SmtpClientFactory() {
    }

    /**
     * 替换 MIME 发送函数（包级注入点，仅同包测试 / 示例桥接调用）；传 {@code null} 恢复默认发送。
     *
     * @param value MIME 发送函数，{@code null} 恢复默认
     */
    static void setTransport(SmtpEmailClient.Transport value) {
        transport = value;
    }

    /**
     * 返回当前注入的 MIME 发送函数，未注入时为 {@code null}（发送实现走默认发送）。
     *
     * @return 当前注入的发送函数
     */
    static SmtpEmailClient.Transport transport() {
        return transport;
    }

    /**
     * 按通道配置构建 SMTP 发送客户端。
     *
     * @param account 已校验的通道配置
     * @return 该通道的发送客户端
     * @throws EmailException 发件地址非法
     */
    public static EmailClient create(SmtpAccount account) {
        Authenticator authenticator = account.username() == null ? null : authenticator(account);
        Session session = Session.getInstance(sessionProperties(account), authenticator);
        return new SmtpEmailClient(account.name(), session, fromAddress(account));
    }

    /**
     * 构建 JavaMail 会话属性：主机、端口、TLS 与认证开关（凭据不写入属性）。
     *
     * @param account 通道配置
     * @return 会话属性
     */
    private static Properties sessionProperties(SmtpAccount account) {
        Properties props = new Properties();
        props.setProperty("mail.smtp.host", account.host());
        props.setProperty("mail.smtp.port", String.valueOf(account.port()));
        applyTls(props, account.tls());
        if (account.username() != null) {
            props.setProperty("mail.smtp.auth", "true");
        }
        return props;
    }

    /**
     * 映射 TLS 三模式：{@code ssl} 隐式 TLS、{@code starttls} 强制升级、{@code none} 明文；
     * 非 {@code none} 均显式开启服务器主机名校验。
     *
     * @param props 会话属性
     * @param tls   TLS 模式
     */
    private static void applyTls(Properties props, SmtpAccount.Tls tls) {
        if (tls == SmtpAccount.Tls.NONE) {
            return;
        }
        props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        if (tls == SmtpAccount.Tls.SSL) {
            props.setProperty("mail.smtp.ssl.enable", "true");
            return;
        }
        props.setProperty("mail.smtp.starttls.enable", "true");
        props.setProperty("mail.smtp.starttls.required", "true");
    }

    /**
     * 构建认证器：凭据只经 {@code Authenticator} 返回，不落入会话属性。
     *
     * @param account 通道配置（已启用认证）
     * @return 认证器
     */
    private static Authenticator authenticator(final SmtpAccount account) {
        return new Authenticator() {
            /**
             * 返回配置的用户名与密码。
             */
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(account.username(), account.password());
            }
        };
    }

    /**
     * 装配期解析发件地址（裸地址 + 可选显示名，显示名按 UTF-8 编码）；解析失败报地址非法。
     *
     * @param account 通道配置
     * @return 发件地址
     * @throws EmailException 发件地址非法
     */
    private static InternetAddress fromAddress(SmtpAccount account) {
        try {
            InternetAddress from = new InternetAddress(account.from(), account.nickName(), CHARSET);
            from.validate();
            return from;
        } catch (UnsupportedEncodingException | AddressException e) {
            throw EmailErrors.invalidAddress(account.from());
        }
    }
}
