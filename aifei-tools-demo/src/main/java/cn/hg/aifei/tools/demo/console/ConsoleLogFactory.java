/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.console;

import cn.aifei.log.Log;
import cn.aifei.log.LogFactory;

/**
 * ConsoleLogFactory：demo 自带的极简 LogFactory 实现。
 *
 * <p>aifei 内核默认的 {@code NoLogFactory} 每次取日志即抛，必须给一个真实实现；
 * demo 要求零日志绑定，故用 {@code System.out} 落地（不引 slf4j / log4j）。</p>
 */
public class ConsoleLogFactory implements LogFactory {

    @Override
    public Log getLog() {
        return new ConsoleLog("anonymous");
    }

    @Override
    public Log getLog(Class<?> clazz) {
        return new ConsoleLog(clazz.getName());
    }

    @Override
    public Log getLog(String name) {
        return new ConsoleLog(name);
    }
}
