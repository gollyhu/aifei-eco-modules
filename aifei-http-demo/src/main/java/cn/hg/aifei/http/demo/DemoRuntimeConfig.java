/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http.demo;

import cn.aifei.util.Prop;
import cn.aifei.util.StrUtil;

/**
 * demo 侧运行态配置镜像：缓存装配期推导出的回环基址，供 {@code HttpDemoService} 与 {@code EchoHandler}
 * 拼装请求目标。
 *
 * <p><b>只是展示与回环请求用的镜像</b>：回环基址优先取显式配置 {@code demo.self-base-url}（非空时去尾斜杠），
 * 否则按 {@code undertow.port} 推导为 {@code http://127.0.0.1:<port>}（缺失或非法回退 80）；host 恒为
 * {@code 127.0.0.1}，不读 {@code undertow.host}，守住零外网硬约束。</p>
 *
 * <p>由 {@link DemoAppConfig#config(cn.aifei.config.Settings)} 在装配早期调用 {@link #init(Prop)} 写入一次，
 * 其余类只读静态 getter。</p>
 */
public final class DemoRuntimeConfig {

    /**
     * 回环目标 host：恒为本机，绝不读取 {@code undertow.host}（它可能是 0.0.0.0）。
     */
    private static final String LOOPBACK_HOST = "127.0.0.1";

    /**
     * Undertow 端口系统属性名；回环基址端口跟随它推导。
     */
    private static final String UNDERTOW_PORT_KEY = "undertow.port";

    /**
     * 回环目标默认端口，与 Undertow 未配置 {@code undertow.port} 时的默认端口一致。
     */
    private static final String DEFAULT_HTTP_PORT = "80";

    /**
     * 回环基址（已去掉结尾斜杠）；装配期由 {@link #init(Prop)} 按配置或端口推导写入。
     */
    private static volatile String selfBaseUrl = "http://" + LOOPBACK_HOST + ":" + DEFAULT_HTTP_PORT;

    private DemoRuntimeConfig() {
    }

    /**
     * 按配置源计算回环基址：显式配置 {@link DemoAppConfig#SELF_BASE_URL_KEY} 且非空时以其为准，
     * 否则按 {@code undertow.port} 推导。
     *
     * @param prop 已载入的配置源，可为 {@code null}（此时按端口推导）
     */
    public static void init(Prop prop) {
        if (prop == null) {
            selfBaseUrl = deriveSelfBaseUrl();
            return;
        }
        String configured = prop.get(DemoAppConfig.SELF_BASE_URL_KEY, "");
        selfBaseUrl = StrUtil.isBlank(configured) ? deriveSelfBaseUrl() : trimTrailingSlash(configured);
    }

    /**
     * 当前回环基址（形如 {@code http://127.0.0.1:18120}，无结尾斜杠）。
     *
     * @return 回环基址
     */
    public static String selfBaseUrl() {
        return selfBaseUrl;
    }

    /**
     * 可控回环目标端点的完整 URL。
     *
     * @return {@code 回环基址 + /demo/echo}
     */
    public static String echoUrl() {
        return selfBaseUrl + DemoAppConfig.ECHO_PATH;
    }

    /**
     * 把页面传入的相对路径拼成回环绝对 URL，并拒绝任何外部地址（禁外网硬约束）。
     *
     * @param path 以 {@code /} 开头的相对路径，空白表示 {@link DemoAppConfig#ECHO_PATH}
     * @return 回环绝对 URL
     * @throws IllegalArgumentException 路径含协议前缀（{@code ://}）时抛出
     */
    public static String resolveSelfUrl(String path) {
        String p = StrUtil.isBlank(path) ? DemoAppConfig.ECHO_PATH : path.trim();
        if (p.contains("://")) {
            throw new IllegalArgumentException("本 demo 只允许访问本机回环路径，禁止外部地址: " + p);
        }
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return selfBaseUrl + p;
    }

    /**
     * 按 {@code undertow.port} 推导回环基址：缺失取 80，非法值回退 80 并告警。
     * host 固定为 {@link #LOOPBACK_HOST}，与监听地址解耦，守住零外网硬约束。
     */
    private static String deriveSelfBaseUrl() {
        String port = System.getProperty(UNDERTOW_PORT_KEY, DEFAULT_HTTP_PORT);
        if (!isUsablePort(port)) {
            System.out.println("[aifei-http-demo] 忽略非法 " + UNDERTOW_PORT_KEY + "=" + port
                    + "，回环基址端口回退为 " + DEFAULT_HTTP_PORT);
            port = DEFAULT_HTTP_PORT;
        }
        return "http://" + LOOPBACK_HOST + ":" + port.trim();
    }

    private static boolean isUsablePort(String value) {
        if (StrUtil.isBlank(value)) {
            return false;
        }
        try {
            int port = Integer.parseInt(value.trim());
            return port >= 1 && port <= 65535;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String trimTrailingSlash(String url) {
        String u = url.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }
}
