/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.arch;

import cn.aifei.core.Output;
import java.text.MessageFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Out：统一响应对象（demo 简化版）。
 *
 * <pre>
 * 契约：
 * 1: HTTP 恒 200，业务语义由 code 承载，0 为成功。
 * 2: 信封字段固定 {@code code} / {@code msg} / {@code data}，不输出 {@code message}（PRD Q7）。
 * 3: data 恒为对象；无数据时输出 {@code {}}。
 * 4: 支持 view(...) 渲染 enjoy 模板，或 data(...) 输出 json。
 * </pre>
 */
public class Out implements Output {

    int code;
    String msg;
    Object data;

    String view;    // enjoy 引擎

    /**
     * 构造空响应；序列化前须由 {@link #setOk()} / {@link #setFail()} 定状态。
     */
    public Out() {
        this.code = OutCode.OK.code();
        this.msg = OutCode.OK.msg();
        this.data = new LinkedHashMap<String, Object>();
    }

    Out(int code, String msg) {
        this.code = code;
        this.msg = msg;
        this.data = new LinkedHashMap<String, Object>();
    }

    // 有状态静态构造方法 ------------------------------------------------------------------------

    /**
     * 创建 out，状态置为成功。
     *
     * @return 成功响应
     */
    public static Out ok() {
        return new Out(OutCode.OK.code(), OutCode.OK.msg());
    }

    /**
     * 创建 out，状态置为成功并传入 msg。
     *
     * @param msg 提示文案
     * @return 成功响应
     */
    public static Out ok(String msg) {
        return new Out(OutCode.OK.code(), msg);
    }

    /**
     * 创建 out，状态置为成功并使用 {@link MessageFormat} 格式化 msg。
     *
     * @param format 模板
     * @param args   参数
     * @return 成功响应
     */
    public static Out ok(String format, Object... args) {
        return new Out(OutCode.OK.code(), MessageFormat.format(format, args));
    }

    /**
     * 创建 out，状态置为工具业务失败（{@link OutCode#TOOL_FAIL}）并传入 msg。
     *
     * @param msg 可读中文原因
     * @return 失败响应
     */
    public static Out fail(String msg) {
        return new Out(OutCode.TOOL_FAIL.code(), msg);
    }

    /**
     * 创建 out，状态置为失败并传入 OutCode。
     *
     * @param outCode 错误码
     * @return 失败响应
     */
    public static Out fail(OutCode outCode) {
        return new Out(outCode.code(), outCode.msg());
    }

    /**
     * 创建 out，状态置为指定错误码并传入 msg。
     *
     * @param outCode 错误码
     * @param msg     可读中文原因
     * @return 失败响应
     */
    public static Out fail(OutCode outCode, String msg) {
        return new Out(outCode.code(), msg);
    }

    /**
     * 创建 out，状态置为指定错误码并传入 msg。
     *
     * @param code 错误码数值
     * @param msg  可读中文原因
     * @return 失败响应
     */
    public static Out fail(int code, String msg) {
        return new Out(code, msg);
    }

    // 无状态静态构造方法 ------------------------------------------------------------------------

    /**
     * 创建 out 并传入 data 数据。
     *
     * @param data 响应数据对象
     * @return 成功响应
     */
    public static Out of(Object data) {
        return new Out().data(data);
    }

    /**
     * 创建 out 并传入 field、value 数据。
     *
     * @param field 字段名
     * @param value 字段值
     * @return 成功响应
     */
    public static Out of(String field, Object value) {
        return new Out().set(field, value);
    }

    /**
     * 创建空 out
     */
    public static Out of() {
        return new Out();
    }

    // 链式 setters -----------------------------------------------------------------------

    /**
     * 设置为成功状态。
     *
     * @return 自身
     */
    public Out setOk() {
        this.code = OutCode.OK.code();
        if (this.msg == null) {
            this.msg = OutCode.OK.msg();
        }
        return this;
    }

    /**
     * 设置为工具业务失败状态。
     *
     * @return 自身
     */
    public Out setFail() {
        this.code = OutCode.TOOL_FAIL.code();
        if (this.msg == null) {
            this.msg = OutCode.TOOL_FAIL.msg();
        }
        return this;
    }

    /**
     * 设置 msg。
     *
     * @param msg 提示文案
     * @return 自身
     */
    public Out msg(String msg) {
        this.msg = msg;
        return this;
    }

    /**
     * 设置 data。
     *
     * @param data 响应数据
     * @return 自身
     */
    public Out data(Object data) {
        this.data = data;
        return this;
    }

    /**
     * 将 key、value 存入 data。
     *
     * @param field 字段名
     * @param value 字段值
     * @return 自身
     */
    @SuppressWarnings("unchecked")
    public Out set(String field, Object value) {
        if (data instanceof Map) {
            ((Map<String, Object>) data).put(field, value);
        } else if (data == null) {
            data = new LinkedHashMap<String, Object>();
            ((LinkedHashMap<String, Object>) data).put(field, value);
        } else {
            throw new IllegalStateException("Out 状态异常，data 必须为 Map 类型或 null");
        }
        return this;
    }

    /**
     * 设置 enjoy 模板。
     *
     * @param view 模板路径
     * @return 自身
     */
    public Out view(String view) {
        this.view = view;
        return this;
    }

    // 供 json 转换用 getter、setter 方法 ------------------------------------------------------

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getMsg() {
        return msg;
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    public Object getData() {
        return data;
    }

    public void setData(Object data) {
        this.data = data;
    }
}
