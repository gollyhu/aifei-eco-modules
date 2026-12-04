/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo;

import cn.aifei.core.Aifei;

/**
 * 启动入口：把控制权交给 Aifei 内核，装配逻辑见 {@link DemoAppConfig}。
 *
 * <p>HTTP 端口与绑定地址由 {@code -Dundertow.port=18200} / {@code -Dundertow.host=127.0.0.1}
 * 传入（见 {@code start-demo.bat}），不写入配置文件。</p>
 */
public class DemoApp {

    /**
     * 启动 demo 应用。
     *
     * @param args 命令行参数，原样交给 aifei 内核
     */
    public static void main(String[] args) {
        Aifei.start(new DemoAppConfig(), args);
    }
}
