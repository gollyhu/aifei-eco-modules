/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.console;

import cn.aifei.log.Log;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * ConsoleLog：demo 自带的极简 Log 实现，全部输出走 {@code System.out}，
 * <b>不引入任何 slf4j / log4j 绑定</b>（维持 demo 零第三方依赖纪律）。
 */
public class ConsoleLog implements Log {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    final String name;

    /**
     * 构造方法。
     *
     * @param name 日志名，通常为类名
     */
    public ConsoleLog(String name) {
        this.name = name;
    }

    // ----------------------------------------------------------------------------------
    // 五级开关：trace / debug 关闭，info / warn / error 开启
    // ----------------------------------------------------------------------------------

    @Override
    public boolean isTraceEnabled() {
        return false;
    }

    @Override
    public boolean isDebugEnabled() {
        return false;
    }

    @Override
    public boolean isInfoEnabled() {
        return true;
    }

    @Override
    public boolean isWarnEnabled() {
        return true;
    }

    @Override
    public boolean isErrorEnabled() {
        return true;
    }

    @Override
    public String getName() {
        return name;
    }

    // ----------------------------------------------------------------------------------
    // 各级别打印方法
    // ----------------------------------------------------------------------------------

    @Override
    public void trace(String msg) {
        // trace 级别关闭，静默丢弃
    }

    @Override
    public void trace(String msg, Throwable t) {
        // trace 级别关闭，静默丢弃
    }

    @Override
    public void trace(String format, Object arg) {
        // trace 级别关闭，静默丢弃
    }

    @Override
    public void trace(String format, Object arg1, Object arg2) {
        // trace 级别关闭，静默丢弃
    }

    @Override
    public void trace(String format, Object... arguments) {
        // trace 级别关闭，静默丢弃
    }

    @Override
    public void trace(java.util.function.Supplier<String> messageSupplier) {
        // trace 级别关闭，静默丢弃（Supplier 不求值，零开销）
    }

    @Override
    public void debug(String msg) {
        // debug 级别关闭，静默丢弃
    }

    @Override
    public void debug(String msg, Throwable t) {
        // debug 级别关闭，静默丢弃
    }

    @Override
    public void debug(String format, Object arg) {
        // debug 级别关闭，静默丢弃
    }

    @Override
    public void debug(String format, Object arg1, Object arg2) {
        // debug 级别关闭，静默丢弃
    }

    @Override
    public void debug(String format, Object... arguments) {
        // debug 级别关闭，静默丢弃
    }

    @Override
    public void debug(java.util.function.Supplier<String> messageSupplier) {
        // debug 级别关闭，静默丢弃（Supplier 不求值，零开销）
    }

    @Override
    public void info(String msg) {
        println("INFO", msg, null);
    }

    @Override
    public void info(String msg, Throwable t) {
        println("INFO", msg, t);
    }

    @Override
    public void info(String format, Object arg) {
        println("INFO", format(format, arg), null);
    }

    @Override
    public void info(String format, Object arg1, Object arg2) {
        println("INFO", format(format, arg1, arg2), null);
    }

    @Override
    public void info(String format, Object... arguments) {
        println("INFO", format(format, arguments), null);
    }

    @Override
    public void info(java.util.function.Supplier<String> messageSupplier) {
        println("INFO", messageSupplier.get(), null);
    }

    @Override
    public void warn(String msg) {
        println("WARN", msg, null);
    }

    @Override
    public void warn(String msg, Throwable t) {
        println("WARN", msg, t);
    }

    @Override
    public void warn(String format, Object arg) {
        println("WARN", format(format, arg), null);
    }

    @Override
    public void warn(String format, Object arg1, Object arg2) {
        println("WARN", format(format, arg1, arg2), null);
    }

    @Override
    public void warn(String format, Object... arguments) {
        println("WARN", format(format, arguments), null);
    }

    @Override
    public void warn(java.util.function.Supplier<String> messageSupplier) {
        println("WARN", messageSupplier.get(), null);
    }

    @Override
    public void error(String msg) {
        println("ERROR", msg, null);
    }

    @Override
    public void error(String msg, Throwable t) {
        println("ERROR", msg, t);
    }

    @Override
    public void error(String format, Object arg) {
        println("ERROR", format(format, arg), null);
    }

    @Override
    public void error(String format, Object arg1, Object arg2) {
        println("ERROR", format(format, arg1, arg2), null);
    }

    @Override
    public void error(String format, Object... arguments) {
        println("ERROR", format(format, arguments), null);
    }

    @Override
    public void error(java.util.function.Supplier<String> messageSupplier) {
        println("ERROR", messageSupplier.get(), null);
    }

    // ----------------------------------------------------------------------------------
    // 内部工具
    // ----------------------------------------------------------------------------------

    /**
     * 唯一输出点：控制台打印一行。
     */
    private void println(String level, String msg, Throwable t) {
        String line = LocalDateTime.now().format(TIME_FORMAT) + " [" + level + "] " + name + " : " + msg;
        if (t != null) {
            line = line + System.lineSeparator() + stackTraceOf(t);
        }
        System.out.println(line);
    }

    /**
     * 以 {@code {}} 占位替换参数（与 aifei-log 各实现用法保持一致）。
     */
    private static String format(String format, Object... arguments) {
        if (format == null || arguments == null || arguments.length == 0) {
            return format;
        }
        StringBuilder ret = new StringBuilder(format.length() + 32);
        int argIndex = 0;
        for (int i = 0; i < format.length(); i++) {
            char c = format.charAt(i);
            if (c == '{' && argIndex < arguments.length
                    && i + 1 < format.length() && format.charAt(i + 1) == '}') {
                ret.append(arguments[argIndex++]);
                i++;    // 跳过 '}'
            } else {
                ret.append(c);
            }
        }
        return ret.toString();
    }

    private static String stackTraceOf(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }
}
