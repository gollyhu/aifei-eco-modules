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
import java.util.function.Consumer;

/**
 * Excel 无状态静态入口：一次性全量读、流式分批读、一次性写、模板一次填充与两类会话创建。
 *
 * <p>全静态入口，结果仅由入参决定，无运行期装配；静态方法无共享状态，可并发调用。
 * 需要分步追加写入或多次填充模板时，经 {@link #writer} / {@link #template} 创建
 * {@link ExcelSession} 会话对象（非线程安全，须单线程使用）。</p>
 *
 * <p><b>一次性入口</b>：{@link #readAll} 一次性把全部数据行读进列表，<b>内存 O(行数)，仅定位小文件，
 * 大文件请用 {@link #read} 分批回调</b>；{@link #write} 是「{@link #writer} 会话 + 一批写 + finish」的语法糖；
 * {@link #fillTemplate} 是「{@link #template} 会话 + 一批填充 + finish」的语法糖。</p>
 *
 * <p><b>流式读</b>：{@link #read} 按行 SAX 解析，累积满批大小回调一次，末批不足亦回调；
 * 峰值内存 O(batchSize × 单对象大小)，与文件总行数无关；回调后本模块不再持有该批引用。</p>
 *
 * <p><b>模板填充</b>：行模型按字段名原样匹配模板列表占位符；模板填充为对象模型，<b>内存与模板及产出规模相关，
 * 不承诺 O(batchSize)</b>，大文件无模板导出请用 {@link #writer}。</p>
 *
 * <p><b>格式</b>：读入的 {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，模块不前置判定格式；
 * 模板格式交 EasyExcel 处理，当前可填充 {@code .xlsx} 模板，{@code .xls} 模板交内核处理并在失败时统一抛
 * {@link ExcelException}，不承诺填充；写出不指定格式，默认产出由底层库决定（当前为 {@code .xlsx}），
 * 不提供格式选择参数。</p>
 *
 * <p><b>流所有权</b>：一律不关闭调用方传入的 {@link InputStream} / {@link OutputStream}（含模板输入流）；
 * 流的开关与生命周期由调用方负责。</p>
 */
public final class ExcelUtil {

    /** 两参 read 重载的默认批大小。 */
    private static final int DEFAULT_BATCH_SIZE = 1000;

    private ExcelUtil() {
    }

    /**
     * 一次性全量读：返回全部数据行；无数据行时返回空列表（非 null）。
     *
     * <p>内存 O(行数)，仅用于小文件；大文件请用 {@link #read} 分批回调。
     * 读入的 {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，不依赖文件名，不关闭入参流。</p>
     *
     * @param in   输入流，本方法不关闭
     * @param type 行模型类型
     * @param <T>  行模型类型
     * @return 全部数据行，无数据时为空列表
     * @throws ExcelException 参数为 null、内核依赖缺失、行模型映射非法、IO 失败、
     *                        内容损坏或解析转换失败时抛出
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
     * 流式读（默认批大小 1000），逐批回调；等价于 {@code read(in, type, 1000, batchConsumer)}。
     *
     * <p>{@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，不关闭入参流。</p>
     *
     * @param in            输入流，本方法不关闭
     * @param type          行模型类型
     * @param batchConsumer 每读满一批触发的回调，末批不足亦触发一次
     * @param <T>           行模型类型
     * @throws ExcelException 参数为 null、内核依赖缺失、行模型映射非法、IO 失败、内容损坏或解析转换失败、
     *                        回调自身抛异常时抛出
     */
    public static <T> void read(InputStream in, Class<T> type, Consumer<List<T>> batchConsumer) {
        read(in, type, DEFAULT_BATCH_SIZE, batchConsumer);
    }

    /**
     * 流式读（指定批大小），逐批回调。
     *
     * <p>按行 SAX 解析，累积满 {@code batchSize} 行回调一次，末批不足亦回调一次；0 数据行（仅表头 / 空 Sheet）
     * 不回调空批；峰值内存 O(batchSize)，与文件总行数无关；回调后本模块不再持有该批引用。
     * {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，不关闭入参流。</p>
     *
     * @param in            输入流，本方法不关闭
     * @param type          行模型类型
     * @param batchSize     批大小，须大于 0
     * @param batchConsumer 每读满一批触发的回调，末批不足亦触发一次
     * @param <T>           行模型类型
     * @throws ExcelException 参数为 null 或 batchSize 非正、内核依赖缺失、行模型映射非法、IO 失败、
     *                        内容损坏或解析转换失败、回调自身抛异常时抛出
     */
    public static <T> void read(InputStream in, Class<T> type, int batchSize,
                                Consumer<List<T>> batchConsumer) {
        if (in == null) {
            throw ExcelErrors.argument("read", "in");
        }
        if (type == null) {
            throw ExcelErrors.argument("read", "type");
        }
        if (batchConsumer == null) {
            throw ExcelErrors.argument("read", "batchConsumer");
        }
        if (batchSize <= 0) {
            throw ExcelErrors.positiveBatchSize(batchSize);
        }
        ExcelDeps.requireEasyExcel();
        RowMapper<T> mapper = RowMapper.build(type);
        ExcelReaderAdapter.stream(in, mapper, batchSize, batchConsumer);
    }

    /**
     * 列表一次写（默认 Sheet 名），写完即结束会话。
     *
     * <p>等价于「{@link #writer(OutputStream, Class)} → {@link ExcelSession#write(List)} → finish」；
     * {@code rows} 为 null / 空时写表头后结束，不抛异常；默认产出由底层库决定（当前为 {@code .xlsx}），
     * 不关闭输出流。</p>
     *
     * @param out  输出流，本方法不关闭
     * @param type 行模型类型
     * @param rows 数据行列表，可为空
     * @param <T>  行模型类型
     * @throws ExcelException 参数为 null、内核依赖缺失、行模型映射非法、字段类型不支持、
     *                        转换失败或 IO 失败时抛出
     */
    public static <T> void write(OutputStream out, Class<T> type, List<T> rows) {
        write(out, type, null, rows);
    }

    /**
     * 列表一次写（指定 Sheet 名），写完即结束会话。
     *
     * <p>等价于「{@link #writer(OutputStream, Class, String)} → {@link ExcelSession#write(List)} → finish」；
     * {@code rows} 为 null / 空时写表头后结束，不抛异常；默认产出由底层库决定（当前为 {@code .xlsx}），
     * 不关闭输出流。</p>
     *
     * @param out       输出流，本方法不关闭
     * @param type      行模型类型
     * @param sheetName Sheet 名，为空时使用默认名
     * @param rows      数据行列表，可为空
     * @param <T>       行模型类型
     * @throws ExcelException 参数为 null、内核依赖缺失、行模型映射非法、字段类型不支持、
     *                        转换失败或 IO 失败时抛出
     */
    public static <T> void write(OutputStream out, Class<T> type, String sheetName, List<T> rows) {
        if (out == null) {
            throw ExcelErrors.argument("write", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("write", "type");
        }
        ExcelSession session = ExcelSession.openWriter(out, type, sheetName);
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
        ExcelSession.requireRows(rows, "fillTemplate");
        ExcelSession session = ExcelSession.openTemplate(templateIn, out, type, sheetName);
        session.fillValidated(rows);
        session.finish();
    }

    /**
     * 创建 writer 会话（默认 Sheet 名），此时不向输出流写任何字节；默认产出由底层库决定（当前为 {@code .xlsx}）。
     *
     * @param out  输出流，本会话不关闭
     * @param type 行模型类型
     * @param <T>  行模型类型
     * @return writer 会话（非线程安全）
     * @throws ExcelException 参数为 null、内核依赖缺失或行模型映射非法时抛出
     */
    public static <T> ExcelSession writer(OutputStream out, Class<T> type) {
        return writer(out, type, null);
    }

    /**
     * 创建 writer 会话（指定 Sheet 名），此时不向输出流写任何字节；默认产出由底层库决定（当前为 {@code .xlsx}）。
     *
     * @param out       输出流，本会话不关闭
     * @param type      行模型类型
     * @param sheetName Sheet 名，为空时使用默认名
     * @param <T>       行模型类型
     * @return writer 会话（非线程安全）
     * @throws ExcelException 参数为 null、内核依赖缺失或行模型映射非法时抛出
     */
    public static <T> ExcelSession writer(OutputStream out, Class<T> type, String sheetName) {
        if (out == null) {
            throw ExcelErrors.argument("writer", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("writer", "type");
        }
        return ExcelSession.openWriter(out, type, sheetName);
    }

    /**
     * 创建模板填充会话（填充模板第 0 个 Sheet），此时不向输出流写任何字节。
     *
     * <p>模板字节读取后交 EasyExcel 解析：当前 {@code .xlsx} 模板可填充；{@code .xls} 模板交内核处理，
     * 解析失败时统一抛 {@link ExcelException}，不承诺填充；无法解析或已损坏的模板在创建会话时拒绝，
     * 且不向输出流写出任何字节；模板输入流与输出流均不关闭。</p>
     *
     * @param templateIn 模板输入流，本会话不关闭
     * @param out        输出流，本会话不关闭
     * @param type       行模型类型
     * @param <T>        行模型类型
     * @return 模板会话（非线程安全）
     * @throws ExcelException 参数为 null、内核依赖缺失、行模型映射非法、模板无法解析或构建、
     *                        模板读取失败时抛出
     */
    public static <T> ExcelSession template(InputStream templateIn, OutputStream out, Class<T> type) {
        return template(templateIn, out, type, null);
    }

    /**
     * 创建模板填充会话（指定模板 Sheet），此时不向输出流写任何字节。
     *
     * <p>模板字节读取后交 EasyExcel 解析：当前 {@code .xlsx} 模板可填充；{@code .xls} 模板交内核处理，
     * 解析失败时统一抛 {@link ExcelException}，不承诺填充；无法解析、已损坏或指定 Sheet 不存在时拒绝，
     * 且不向输出流写出任何字节；模板输入流与输出流均不关闭。</p>
     *
     * @param templateIn 模板输入流，本会话不关闭
     * @param out        输出流，本会话不关闭
     * @param type       行模型类型
     * @param sheetName  目标 Sheet 名；为空时定位模板第 0 个 Sheet
     * @param <T>        行模型类型
     * @return 模板会话（非线程安全）
     * @throws ExcelException 参数为 null、内核依赖缺失、行模型映射非法、模板无法解析或构建、
     *                        模板读取失败或指定 Sheet 不存在时抛出
     */
    public static <T> ExcelSession template(InputStream templateIn, OutputStream out, Class<T> type, String sheetName) {
        if (templateIn == null) {
            throw ExcelErrors.argument("template", "templateIn");
        }
        if (out == null) {
            throw ExcelErrors.argument("template", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("template", "type");
        }
        return ExcelSession.openTemplate(templateIn, out, type, sheetName);
    }
}
