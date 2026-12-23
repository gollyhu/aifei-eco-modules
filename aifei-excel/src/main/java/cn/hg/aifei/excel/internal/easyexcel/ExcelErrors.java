/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel.internal.easyexcel;

import cn.hg.aifei.excel.ExcelException;

/**
 * {@link ExcelException} 的唯一构造点与全部异常消息措辞的唯一定义点。
 *
 * <p>本类为非承诺实现层组件，仅供适配层内部调用；所有消息统一带 {@code excel: } 前缀。
 * 需要异常时使用本类工厂方法，不得在别处自拼消息。</p>
 */
public final class ExcelErrors {

    private ExcelErrors() {
    }

    /**
     * 必填入参为 null 的异常。
     *
     * @param method 公共方法名
     * @param name   为 null 的参数名
     */
    public static ExcelException argument(String method, String name) {
        return new ExcelException("excel: " + method + " argument " + name + " must not be null");
    }

    /** 批大小非正的异常。 */
    public static ExcelException positiveBatchSize(int n) {
        return new ExcelException("excel: batchSize must be positive, but was: " + n);
    }

    /** 已结束的 writer 会话再次写入的异常。 */
    public static ExcelException writerFinished() {
        return new ExcelException("excel: writer session already finished, create a new writer");
    }

    /**
     * 分批回调自身抛异常的包装（cause 为回调抛出的原异常）。
     *
     * @param batchIndex 批次序号（从 0 起）
     */
    public static ExcelException consumerFailed(int batchIndex, Throwable cause) {
        return new ExcelException("excel: batch consumer failed at batch " + batchIndex
                + ", cause: " + causeMessage(cause), cause);
    }

    /**
     * 底层 IO 失败的包装（cause 为原异常）。
     *
     * @param operation 操作名：read / write / finish / template read
     */
    public static ExcelException io(String operation, Throwable cause) {
        return new ExcelException("excel: io error during " + operation
                + ", cause: " + causeMessage(cause), cause);
    }

    /**
     * 单元格值转换为字段类型失败的包装（cause 为转换失败的原异常）。
     *
     * @param row   行号（从 0 起，表头为第 0 行）
     * @param col   列号（从 0 起）
     * @param field 字段名
     * @param type  目标 Java 类型
     */
    public static ExcelException convert(int row, int col, String field, Class<?> type, Throwable cause) {
        return new ExcelException("excel: convert failed at row " + row + ", column " + col
                + ", field " + field + ", type " + type.getName()
                + ", cause: " + causeMessage(cause), cause);
    }

    /**
     * 表头出现重复名称的异常。
     *
     * @param header 重复的表头名
     * @param col1   首次出现的列号
     * @param col2   再次出现的列号
     */
    public static ExcelException duplicatedHeader(String header, int col1, int col2) {
        return new ExcelException("excel: duplicated header \"" + header
                + "\" at column " + col1 + " and " + col2);
    }

    /**
     * 两个字段声明相同列序的异常。
     *
     * @param index 重复的列序
     * @param f1    首次声明该列序的字段名
     * @param f2    再次声明该列序的字段名
     */
    public static ExcelException duplicatedIndex(int index, String f1, String f2) {
        return new ExcelException("excel: duplicated column index " + index
                + " on fields " + f1 + " and " + f2);
    }

    /** 字段类型不在内置支持范围的异常（写侧与模板填充共用该口径）。 */
    public static ExcelException unsupportedType(Class<?> type, String field) {
        return new ExcelException("excel: unsupported field type " + type.getName()
                + " on field " + field);
    }

    /** 可选依赖缺失的异常；可读消息，禁止泄漏裸链接错误。 */
    public static ExcelException missingDependency() {
        return new ExcelException("excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies");
    }

    /**
     * 模板内容无法被解析或构建工作簿的异常。
     *
     * @param cause 模板解析或构建失败的原始异常，取最内层原始异常作为 cause
     */
    public static ExcelException invalidTemplate(Throwable cause) {
        Throwable root = cause;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return new ExcelException("excel: template is not a valid excel file, cause: "
                + causeMessage(root), root);
    }

    /** 模板中不存在指定 Sheet 的异常。 */
    public static ExcelException templateSheetNotFound(String sheetName) {
        return new ExcelException("excel: template sheet \"" + sheetName + "\" not found");
    }

    /** 已结束的模板会话再次填充的异常。 */
    public static ExcelException templateFinished() {
        return new ExcelException("excel: template session already finished, create a new template session");
    }

    /** 对 writer 会话调用填充的异常。 */
    public static ExcelException fillOnWriterSession() {
        return new ExcelException("excel: fill requires a template session created by ExcelUtil.template(...)");
    }

    /** 对模板会话调用写入的异常。 */
    public static ExcelException writeOnTemplateSession() {
        return new ExcelException("excel: write requires a writer session created by ExcelUtil.writer(...)");
    }

    /**
     * 行列表包含 null 元素的异常。
     *
     * @param method 公共方法名：fill / fillTemplate
     * @param index  null 元素的下标（从 0 起）
     */
    public static ExcelException nullRow(String method, int index) {
        return new ExcelException("excel: " + method + " argument rows must not contain null element at index "
                + index);
    }

    /** 行模型类型无法实例化的异常（无可访问的无参构造器）。 */
    public static ExcelException noDefaultConstructor(Class<?> type) {
        return new ExcelException("excel: row type " + type.getName()
                + " must have an accessible no-arg constructor");
    }

    private static String causeMessage(Throwable cause) {
        if (cause == null) {
            return "";
        }
        String msg = cause.getMessage();
        return msg == null ? cause.getClass().getName() : msg;
    }
}
