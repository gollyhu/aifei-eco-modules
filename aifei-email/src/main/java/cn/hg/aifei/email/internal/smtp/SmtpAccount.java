/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.internal.smtp;

/**
 * 单通道 SMTP 配置值对象（不可变，配置校验的强类型产物）。
 *
 * <p>由配置解析方完成全部校验后构造：{@code username} 为 {@code null} 表示不启用认证，
 * 此时 {@code password} 亦为 {@code null}；{@code from} 为裸发件地址，显示名单独存放。</p>
 */
public final class SmtpAccount {

    /**
     * TLS 模式：{@code SSL} 隐式 TLS（默认）、{@code STARTTLS} 明文连接后强制升级、
     * {@code NONE} 不加密（仅本地 / 内网中继）。
     */
    public enum Tls {
        SSL,
        STARTTLS,
        NONE
    }

    private final String name;
    private final String host;
    private final int port;
    private final Tls tls;
    private final String username;
    private final String password;
    private final String from;
    private final String nickName;

    /**
     * @param name     通道标识
     * @param host     SMTP 服务器主机
     * @param port     SMTP 服务器端口
     * @param tls      TLS 模式
     * @param username 认证用户名，空白视为不启用认证
     * @param password 认证密码，未启用认证时忽略
     * @param from     发件地址（裸地址）
     * @param nickName 发件人显示名，空白视为未设置
     */
    public SmtpAccount(String name, String host, int port, Tls tls, String username, String password, String from,
            String nickName) {
        this.name = name;
        this.host = host == null ? null : host.trim();
        this.port = port;
        this.tls = tls;
        this.username = blankToNull(username);
        this.password = this.username == null ? null : password;
        this.from = from == null ? null : from.trim();
        this.nickName = blankToNull(nickName);
    }

    /**
     * @return 通道标识
     */
    public String name() {
        return name;
    }

    /**
     * @return SMTP 服务器主机
     */
    public String host() {
        return host;
    }

    /**
     * @return SMTP 服务器端口
     */
    public int port() {
        return port;
    }

    /**
     * @return TLS 模式
     */
    public Tls tls() {
        return tls;
    }

    /**
     * @return 认证用户名，不启用认证时为 {@code null}
     */
    public String username() {
        return username;
    }

    /**
     * @return 认证密码，不启用认证时为 {@code null}
     */
    public String password() {
        return password;
    }

    /**
     * @return 发件地址（裸地址）
     */
    public String from() {
        return from;
    }

    /**
     * @return 发件人显示名，未设置时为 {@code null}
     */
    public String nickName() {
        return nickName;
    }

    /**
     * 空白串归一为 {@code null}，其余去除首尾空白。
     *
     * @param value 原值
     * @return 归一值
     */
    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
