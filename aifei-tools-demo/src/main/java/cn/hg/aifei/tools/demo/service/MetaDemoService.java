/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.DemoAppConfig;
import cn.hg.aifei.tools.demo.arch.Out;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 站点入口：演示页渲染与元信息。
 *
 * <p>{@code page} 渲染 {@code webapp/view/tools/index.html}；{@code meta} 返回版本、
 * 端口与示例工程标识，供页面徽标展示。</p>
 */
@Path("/tools/demo")
public class MetaDemoService {

    /**
     * 被演示库版本（与根 BOM 的 {@code aifei-module.version} 一致）。
     */
    private static final String TOOLS_VERSION = "1.0.0-SNAPSHOT";

    /**
     * 集群验证码依赖的 aifei-cache 版本（与根 BOM 一致）。
     */
    private static final String CACHE_VERSION = "1.2.0-SNAPSHOT";

    /**
     * 默认端口（可用 {@code -Dundertow.port} 覆盖）。
     */
    private static final int DEFAULT_PORT = 18200;

    /**
     * 演示页视图：由 Enjoy 从 {@code webapp/view/tools/index.html} 渲染（模板根为 {@code webapp/view}）。
     *
     * @return 模板名，必须以 {@code /} 开头
     */
    @Path("page")
    public String page() {
        return "/tools/index.html";
    }

    /**
     * 元信息。
     *
     * @return {@code data} 为版本 / 端口 / 示例工程标识
     */
    @Path("meta")
    public Out meta() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("demoVersion", DemoAppConfig.version());
        data.put("toolsVersion", TOOLS_VERSION);
        data.put("cacheVersion", CACHE_VERSION);
        data.put("javaVersion", System.getProperty("java.version"));
        data.put("port", Integer.getInteger("undertow.port", DEFAULT_PORT));
        data.put("sampleOnly", Boolean.TRUE);
        data.put("published", Boolean.FALSE);
        return Out.ok().data(data);
    }
}
