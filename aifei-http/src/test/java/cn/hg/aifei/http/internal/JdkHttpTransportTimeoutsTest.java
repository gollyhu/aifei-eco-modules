/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.http.internal;

import static org.junit.Assert.assertEquals;

import java.util.Properties;
import org.junit.Test;

/**
 * 超时合并：逐请求值优先，未设置（{@code <= 0}）时取全局默认；两段相互独立。
 */
public class JdkHttpTransportTimeoutsTest {

    /**
     * 逐请求值优先于全局默认。
     */
    @Test
    public void shouldPreferRequestValues() {
        HttpConfig config = config("5000", "10000");

        assertEquals(120, JdkHttpTransport.connectTimeoutMillis(120, config));
        assertEquals(340, JdkHttpTransport.readTimeoutMillis(340, config));
    }

    /**
     * 逐请求未设置时继承全局默认。
     */
    @Test
    public void shouldFallBackToConfig() {
        HttpConfig config = config("1500", "2500");

        assertEquals(1500, JdkHttpTransport.connectTimeoutMillis(0, config));
        assertEquals(2500, JdkHttpTransport.readTimeoutMillis(0, config));
    }

    /**
     * 两段超时相互独立：只覆盖读超时时建连超时仍取全局默认。
     */
    @Test
    public void shouldResolveReadSegmentIndependently() {
        HttpConfig config = config("1500", "2500");

        assertEquals(1500, JdkHttpTransport.connectTimeoutMillis(0, config));
        assertEquals(100, JdkHttpTransport.readTimeoutMillis(100, config));
    }

    /**
     * 两段超时相互独立：只覆盖建连超时时读超时仍取全局默认。
     */
    @Test
    public void shouldResolveConnectSegmentIndependently() {
        HttpConfig config = config("1500", "2500");

        assertEquals(200, JdkHttpTransport.connectTimeoutMillis(200, config));
        assertEquals(2500, JdkHttpTransport.readTimeoutMillis(0, config));
    }

    /**
     * 构造配置。
     *
     * @param connectMillis 建连超时
     * @param readMillis    读超时
     * @return 配置域
     */
    private static HttpConfig config(String connectMillis, String readMillis) {
        Properties properties = new Properties();
        properties.setProperty(HttpConfig.KEY_CONNECT_TIMEOUT, connectMillis);
        properties.setProperty(HttpConfig.KEY_READ_TIMEOUT, readMillis);
        return HttpConfig.parse(properties);
    }
}
