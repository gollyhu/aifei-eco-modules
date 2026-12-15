/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel;

import cn.hg.aifei.excel.internal.easyexcel.ExcelDeps;
import cn.hg.aifei.excel.internal.easyexcel.ExcelErrors;
import cn.hg.aifei.excel.internal.easyexcel.ExcelReaderAdapter;
import cn.hg.aifei.excel.internal.easyexcel.RowMapper;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * Excel 一次性便捷门面：全静态、随取随用，无 Plugin 装配期。
 *
 * <p>{@link #readAll} 一次性把全部行读进列表返回，<b>内存 O(行数)，仅定位小文件，大文件请用
 * {@link Excel#read} 分批</b>；{@link #write} 是「writer 会话 + 一批写 + finish」的语法糖；
 * {@link #fillTemplate} 是「模板会话 + 一批填充 + finish」的语法糖，模板填充为对象模型，
 * <b>内存与模板及产出规模相关，不承诺 O(batchSize)</b>，大文件无模板导出请用 {@link Excel#writer}。</p>
 *
 * <p>与 {@code HttpKit}「未装配即失败」不同，本门面任何时刻都可调用；
 * 一律不关闭调用方传入的流（含模板输入流）。读入的 {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别；
 * 写与模板填充默认产出由底层库决定（当前为 {@code .xlsx}）。</p>
 */
public final class ExcelKit {

    private ExcelKit() {
    }

    /**
     * 一次性全量读：返回全部数据行；无数据行时返回空列表（非 null）。
     * 内存 O(行数)，仅用于小文件；大文件请用 {@link Excel#read} 分批。
     * {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，不关闭入参流。
     *
     * @param in   输入流，本方法不关闭
     * @param type 行模型类型
     * @param <T>  行模型类型
     * @return 全部数据行，无数据时为空列表
     * @throws ExcelException 参数为 null、IO 失败、内容损坏或解析转换失败或内核依赖缺失时抛出
     */
    public static <T> List<T> readAll(InputStream in, Class<T> type) {
        if (in == null) {
            throw ExcelErrors.argument("readAll", "in");
        }
        if (type == null) {
            throw ExcelErrors.argument("readAll", "type");
        }
        ExcelDeps.requireEasyExcel();
        RowMapper<T> mapper = RowMapper.build(type);
        return ExcelReaderAdapter.readAll(in, mapper);
    }

    /**
     * 列表一次写（默认 Sheet 名），写完即结束会话；默认产出由底层库决定（当前为 {@code .xlsx}），不关闭输出流。
     * rows 为 null / 空时写表头后结束，不抛异常。
     *
     * @param out  输出流，本方法不关闭
     * @param type 行模型类型
     * @param rows 数据行列表，可为空
     * @param <T>  行模型类型
     * @throws ExcelException 参数为 null、IO 失败、字段类型不支持、转换失败或内核依赖缺失时抛出
     */
    public static <T> void write(OutputStream out, Class<T> type, List<T> rows) {
        write(out, type, null, rows);
    }

    /**
     * 列表一次写（指定 Sheet 名），写完即结束会话；默认产出由底层库决定（当前为 {@code .xlsx}），不关闭输出流。
     * rows 为 null / 空时写表头后结束，不抛异常。
     *
     * @param out       输出流，本方法不关闭
     * @param type      行模型类型
     * @param sheetName Sheet 名，为空时使用默认名
     * @param rows      数据行列表，可为空
     * @param <T>       行模型类型
     * @throws ExcelException 参数为 null、IO 失败、字段类型不支持、转换失败或内核依赖缺失时抛出
     */
    public static <T> void write(OutputStream out, Class<T> type, String sheetName, List<T> rows) {
        if (out == null) {
            throw ExcelErrors.argument("write", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("write", "type");
        }
        Excel session = Excel.writer(out, type, sheetName);
        session.write(rows);
        session.finish();
    }

    /**
     * 模板一次填充导出（填充模板第 0 个 Sheet）：等价于「创建模板会话 + 一批填充 + finish」。
     *
     * <p>模板字节读取后交 EasyExcel 解析：当前 {@code .xlsx} 模板可填充，{@code .xls} 模板交内核处理并在
     * 失败时统一抛 {@link ExcelException}，不承诺填充；占位符按行模型字段名原样匹配；rows 为空列表合法
     * （导出可读回 0 数据行且保留模板静态内容）；默认产出由底层库决定（当前为 {@code .xlsx}），
     * 不关闭模板输入流与输出流；模板解析与构建失败前不向输出流写字节。模板填充为对象模型，
     * 内存与模板及产出规模相关，不承诺 O(batchSize)。</p>
     *
     * @param templateIn 模板输入流，本方法不关闭
     * @param out        输出流，本方法不关闭
     * @param type       行模型类型
     * @param rows       数据行列表，不可为 null，且不得含 null 元素；可为空列表
     * @param <T>        行模型类型
     * @throws ExcelException 参数为 null 或含 null 元素、内核依赖缺失、行模型映射非法、
     *                        模板无法解析或构建、模板读取失败、字段类型不支持、转换失败或 IO 失败时抛出
     */
    public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type, List<T> rows) {
        fillTemplate(templateIn, out, type, null, rows);
    }

    /**
     * 模板一次填充导出（指定模板 Sheet）：等价于「创建模板会话 + 一批填充 + finish」。
     *
     * <p>模板字节读取后交 EasyExcel 解析：当前 {@code .xlsx} 模板可填充，{@code .xls} 模板交内核处理并在
     * 失败时统一抛 {@link ExcelException}，不承诺填充；sheetName 为空时定位模板第 0 个 Sheet，非空时
     * 要求模板中存在同名 Sheet；占位符按行模型字段名原样匹配；rows 为空列表合法（导出可读回 0 数据行
     * 且保留模板静态内容）；默认产出由底层库决定（当前为 {@code .xlsx}），不关闭模板输入流与输出流；
     * 模板解析与构建失败前不向输出流写字节。模板填充为对象模型，内存与模板及产出规模相关，
     * 不承诺 O(batchSize)。</p>
     *
     * @param templateIn 模板输入流，本方法不关闭
     * @param out        输出流，本方法不关闭
     * @param type       行模型类型
     * @param sheetName  目标 Sheet 名；为空时定位模板第 0 个 Sheet
     * @param rows       数据行列表，不可为 null，且不得含 null 元素；可为空列表
     * @param <T>        行模型类型
     * @throws ExcelException 参数为 null 或含 null 元素、内核依赖缺失、行模型映射非法、
     *                        模板无法解析或构建、模板读取失败、指定 Sheet 不存在、
     *                        字段类型不支持、转换失败或 IO 失败时抛出
     */
    public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type,
                                        String sheetName, List<T> rows) {
        if (templateIn == null) {
            throw ExcelErrors.argument("fillTemplate", "templateIn");
        }
        if (out == null) {
            throw ExcelErrors.argument("fillTemplate", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("fillTemplate", "type");
        }
        if (rows == null) {
            throw ExcelErrors.argument("fillTemplate", "rows");
        }
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i) == null) {
                throw ExcelErrors.nullRow("fillTemplate", i);
            }
        }
        Excel session = Excel.template(templateIn, out, type, sheetName);
        session.fill(rows);
        session.finish();
    }
}
