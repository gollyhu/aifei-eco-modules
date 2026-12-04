/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;

/**
 * 根路径入口：把 {@code /} 引导至跳转页 {@code /demo/redirect.html}。
 */
@Path("/")
public class RootPageService {

    /**
     * 根路径视图。
     *
     * @return 模板路径，必须以 {@code /} 开头
     */
    public String index() {
        return "/demo/redirect.html";
    }
}
