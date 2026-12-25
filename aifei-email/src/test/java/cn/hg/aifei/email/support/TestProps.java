/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.support;

import cn.aifei.util.Prop;

/**
 * 测试配置构造工具：{@code Prop} 不提供键值写入入口，故统一在此按 {@code Properties} 写入，
 * 避免各测试类各自拼写键名与合法配置样板。
 */
public final class TestProps {

    private static final String DEFAULT_PORT = "465";
    private static final String DEFAULT_PASSWORD = "secret";

    /**
     * 私有构造：工具类不允许实例化。
     */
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
     * 追加一条最小通道配置：只写两个必填键（主机与发件地址），端口与 TLS 取默认值、不启用认证。
     *
     * @param prop 配置源
     * @param name 通道名
     * @param host SMTP 服务器主机
     * @param from 发件地址
     */
    public static void appendMinimalChannel(Prop prop, String name, String host, String from) {
        set(prop, "email." + name + ".host", host);
        set(prop, "email." + name + ".from", from);
    }

    /**
     * 追加一条完整通道配置：主机、端口、发件地址、认证用户名与密码。
     *
     * @param prop 配置源
     * @param name 通道名
     * @param host SMTP 服务器主机
     * @param from 发件地址（同时作为认证用户名）
     */
    public static void appendChannel(Prop prop, String name, String host, String from) {
        set(prop, "email." + name + ".host", host);
        set(prop, "email." + name + ".port", DEFAULT_PORT);
        set(prop, "email." + name + ".from", from);
        set(prop, "email." + name + ".username", from);
        set(prop, "email." + name + ".password", DEFAULT_PASSWORD);
    }

    /**
     * 单通道配置：通道名 {@code notice}，未声明默认通道（单通道自动成为默认通道）。
     *
     * @param host SMTP 服务器主机
     * @return 配置源
     */
    public static Prop singleChannel(String host) {
        Prop prop = empty();
        appendChannel(prop, "notice", host, "a@notice.test");
        set(prop, "email.notice.nick-name", "订单中心");
        return prop;
    }

    /**
     * 双通道配置：{@code notice} 与 {@code marketing}，默认通道显式指定为 {@code notice}。
     *
     * @param noticeHost    {@code notice} 通道的 SMTP 服务器主机
     * @param marketingHost {@code marketing} 通道的 SMTP 服务器主机
     * @return 配置源
     */
    public static Prop twoChannels(String noticeHost, String marketingHost) {
        Prop prop = empty();
        appendChannel(prop, "notice", noticeHost, "a@notice.test");
        set(prop, "email.notice.nick-name", "订单中心");
        appendChannel(prop, "marketing", marketingHost, "b@market.test");
        set(prop, "email.marketing.nick-name", "品牌活动");
        set(prop, "email.default-channel", "notice");
        return prop;
    }
}
