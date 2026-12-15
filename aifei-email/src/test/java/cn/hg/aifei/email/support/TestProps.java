/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.support;

import cn.aifei.util.Prop;

/**
 * 测试配置构造工具：{@link Prop} 不提供键值写入入口，故统一在此按 {@code Properties} 写入，
 * 避免各测试类各自拼写键名与合法配置样板。
 */
public final class TestProps {

    private TestProps() {
    }

    /**
     * @return 空配置源
     */
    public static Prop empty() {
        return new Prop();
    }

    /**
     * 写入单个配置项。
     *
     * @param prop  配置源
     * @param key   键名
     * @param value 值
     */
    public static void set(Prop prop, String key, String value) {
        prop.getProperties().setProperty(key, value);
    }

    /**
     * 删除单个配置项。
     *
     * @param prop 配置源
     * @param key  键名
     */
    public static void remove(Prop prop, String key) {
        prop.getProperties().remove(key);
    }

    /**
     * 按前缀追加一条合法实例配置（SMTP 服务器 / 端口 / 发件人 / 用户名 / 密码）。
     *
     * @param prop   配置源
     * @param prefix 实例键前缀（主实例 {@code email.}，扩展实例 {@code email.<name>.}）
     * @param server SMTP 服务器地址
     * @param port   端口
     * @param from   发件人地址（同时作为用户名）
     */
    public static void appendValidChannelAt(Prop prop, String prefix, String server, String port, String from) {
        set(prop, prefix + "smtp-server", server);
        set(prop, prefix + "port", port);
        set(prop, prefix + "from-address", from);
        set(prop, prefix + "username", from);
        set(prop, prefix + "password", "secret");
    }

    /**
     * 追加一条合法扩展实例配置。
     *
     * @param prop   配置源
     * @param name   扩展实例名
     * @param server SMTP 服务器地址
     * @param port   端口
     * @param from   发件人地址（同时作为用户名）
     */
    public static void appendValidChannel(Prop prop, String name, String server, String port, String from) {
        appendValidChannelAt(prop, "email." + name + ".", server, port, from);
    }

    /**
     * 追加主实例配置（根级 {@code email.*}）。
     *
     * @param prop   配置源
     * @param server SMTP 服务器地址
     * @param port   端口
     * @param from   发件人地址（同时作为用户名）
     */
    public static void appendMainChannel(Prop prop, String server, String port, String from) {
        appendValidChannelAt(prop, "email.", server, port, from);
    }

    /**
     * 单实例配置：仅主实例（{@code email.channelNames} 缺省，无扩展实例）。
     *
     * @param server SMTP 服务器地址
     * @return 配置源
     */
    public static Prop singleChannel(String server) {
        Prop prop = empty();
        appendMainChannel(prop, server, "465", "a@qq.test");
        set(prop, "email.nick-name", "Aifei");
        return prop;
    }

    /**
     * 主实例 + 一个扩展实例（扩展名 {@code corp}，覆盖 SSL 与重试次数）。
     *
     * @param qqServer   主实例的 SMTP 服务器地址
     * @param corpServer 扩展实例 {@code corp} 的 SMTP 服务器地址
     * @return 配置源
     */
    public static Prop twoChannels(String qqServer, String corpServer) {
        Prop prop = empty();
        appendMainChannel(prop, qqServer, "465", "a@qq.test");
        set(prop, "email.nick-name", "Aifei");
        set(prop, "email.channelNames", "corp");
        appendValidChannel(prop, "corp", corpServer, "587", "b@corp.test");
        set(prop, "email.corp.is-ssl", "false");
        set(prop, "email.corp.max-retries", "3");
        return prop;
    }

    /**
     * 未声明任何通道的空壳配置（可用 {@link #set(Prop, String, String)} 逐步补键）。
     *
     * @return 配置源
     */
    public static Prop channelSkeleton() {
        return empty();
    }
}
