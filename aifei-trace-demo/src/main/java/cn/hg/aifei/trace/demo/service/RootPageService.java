/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.trace.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.trace.demo.arch.Out;

/** 根路径入口：把 {@code /} 引导至演示主页面 {@code /trace/demo/page}。 */
@Path("/")
public class RootPageService {
    public Out index() {
        return Out.of().view("/demo/redirect.html");
    }
}
