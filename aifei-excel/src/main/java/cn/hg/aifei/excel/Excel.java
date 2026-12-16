/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel;

import cn.hg.aifei.excel.internal.easyexcel.ExcelDeps;
import cn.hg.aifei.excel.internal.easyexcel.ExcelErrors;
import cn.hg.aifei.excel.internal.easyexcel.ExcelReaderAdapter;
import cn.hg.aifei.excel.internal.easyexcel.ExcelTemplateAdapter;
import cn.hg.aifei.excel.internal.easyexcel.ExcelWriterAdapter;
import cn.hg.aifei.excel.internal.easyexcel.RowMapper;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.function.Consumer;

/**
 * Excel 门面：静态分批读 + 有状态 writer 会话 + 有状态模板填充会话。
 *
 * <p><b>流式读</b>：{@link #read} 按行 SAX 解析，累积满批大小回调一次，末批不足亦回调；
 * 峰值内存 O(batchSize × 单对象大小)，与文件总行数无关；回调后本模块不再持有该批引用。</p>
 *
 * <p><b>流式写</b>：{@link #writer} 创建会话，{@link #write} 可对同一会话多次追加，行按调用顺序写入同一 Sheet；
 * {@link #finish} / {@link #close} 幂等收尾。</p>
 *
 * <p><b>模板填充</b>：{@link #template} 读取模板字节后创建会话，{@link #fill} 可按调用顺序多次填充，
 * 后一批接在前一批之后；行模型按字段名原样匹配模板列表占位符；模板填充为对象模型，
 * 内存与模板及产出规模相关，不承诺 O(batchSize)。</p>
 *
 * <p><b>格式</b>：读入的 {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，模块不前置判定格式；
 * 模板格式交 EasyExcel 处理，当前可填充 {@code .xlsx} 模板，{@code .xls} 模板交内核处理并在失败时统一抛
 * {@link ExcelException}，不承诺填充；写出不指定格式，默认产出由底层库决定（当前为 {@code .xlsx}），
 * 不提供格式选择参数。</p>
 *
 * <p><b>线程安全</b>：静态读无共享状态，可并发调用；writer 会话与模板会话均非线程安全，
 * 须单线程使用；不同会话互不干扰。</p>
 *
 * <p><b>流所有权</b>：本门面一律不关闭调用方传入的 {@link InputStream} / {@link OutputStream}（含模板流）；
 * 流的开关与生命周期由调用方负责。</p>
 */
public final class Excel implements AutoCloseable {

    /** 两参 read 重载的默认批大小。 */
    private static final int DEFAULT_BATCH_SIZE = 1000;

    private final ExcelWriterAdapter writerAdapter;
    private final ExcelTemplateAdapter templateAdapter;

    private Excel(OutputStream out, Class<?> type, String sheetName) {
        ExcelDeps.requireEasyExcel();
        RowMapper<?> mapper = RowMapper.build(type);
        this.writerAdapter = new ExcelWriterAdapter(out, mapper, sheetName);
        this.templateAdapter = null;
    }

    private Excel(InputStream templateIn, OutputStream out, Class<?> type, String sheetName) {
        ExcelDeps.requireEasyExcel();
        RowMapper<?> mapper = RowMapper.build(type);
        byte[] templateBytes = ExcelTemplateAdapter.readTemplateBytes(templateIn);
        this.writerAdapter = null;
        this.templateAdapter = new ExcelTemplateAdapter(templateBytes, out, mapper, sheetName);
    }

    /**
     * 流式读（默认批大小 1000），逐批回调；{@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，
     * 不关闭入参流。
     *
     * @param in            输入流，本方法不关闭
     * @param type          行模型类型
     * @param batchConsumer 每读满一批触发的回调，末批不足亦触发一次
     * @param <T>           行模型类型
     * @throws ExcelException 参数为 null、IO 失败、内容损坏或解析转换失败、回调自身抛异常
     *                        或内核依赖缺失时抛出
     */
    public static <T> void read(InputStream in, Class<T> type, Consumer<List<T>> batchConsumer) {
        read(in, type, DEFAULT_BATCH_SIZE, batchConsumer);
    }

    /**
     * 流式读（指定批大小），逐批回调；{@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别，
     * 不关闭入参流。
     *
     * @param in            输入流，本方法不关闭
     * @param type          行模型类型
     * @param batchSize     批大小，须大于 0
     * @param batchConsumer 每读满一批触发的回调，末批不足亦触发一次
     * @param <T>           行模型类型
     * @throws ExcelException 参数为 null 或 batchSize 非正、IO 失败、内容损坏或解析转换失败、
     *                        回调自身抛异常或内核依赖缺失时抛出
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
     * 创建 writer 会话（默认 Sheet 名），此时不向输出流写任何字节；默认产出由底层库决定（当前为 {@code .xlsx}）。
     *
     * @param out  输出流，本会话不关闭
     * @param type 行模型类型
     * @param <T>  行模型类型
     * @return writer 会话（非线程安全）
     * @throws ExcelException 参数为 null、内核依赖缺失或构建 writer 失败时抛出
     */
    public static <T> Excel writer(OutputStream out, Class<T> type) {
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
     * @throws ExcelException 参数为 null、内核依赖缺失或构建 writer 失败时抛出
     */
    public static <T> Excel writer(OutputStream out, Class<T> type, String sheetName) {
        if (out == null) {
            throw ExcelErrors.argument("writer", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("writer", "type");
        }
        return new Excel(out, type, sheetName);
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
    public static <T> Excel template(InputStream templateIn, OutputStream out, Class<T> type) {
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
    public static <T> Excel template(InputStream templateIn, OutputStream out, Class<T> type, String sheetName) {
        if (templateIn == null) {
            throw ExcelErrors.argument("template", "templateIn");
        }
        if (out == null) {
            throw ExcelErrors.argument("template", "out");
        }
        if (type == null) {
            throw ExcelErrors.argument("template", "type");
        }
        return new Excel(templateIn, out, type, sheetName);
    }

    /**
     * 向同一 writer 会话追加一批数据行；可多次调用，行按调用顺序写入；null / 空列表仅确保表头后无操作。
     *
     * <p>仅 writer 会话可调用；模板会话调用、会话已结束或字段类型不支持时抛 {@link ExcelException}。
     * 会话非线程安全，须单线程调用。</p>
     *
     * @param rows 数据行列表，可为空
     * @param <T>  行模型类型
     * @throws ExcelException 对模板会话调用、会话已结束、字段类型不支持、转换失败或 IO 失败时抛出
     */
    public <T> void write(List<T> rows) {
        if (writerAdapter == null) {
            throw ExcelErrors.writeOnTemplateSession();
        }
        if (writerAdapter.isClosed()) {
            throw ExcelErrors.writerFinished();
        }
        writerAdapter.writeHeader();
        writerAdapter.appendRows(rows);
    }

    /**
     * 向模板会话填充一批数据行；按调用顺序追加，后一批接在前一批之后，空列表合法且不新增数据行。
     *
     * <p>仅模板会话可调用；writer 会话调用、会话已结束、rows 为 null 或列表含 null 元素时抛
     * {@link ExcelException}。字段值为 null 时对应单元格留空；映射或填充失败后会话终止。
     * 模板填充为对象模型，内存与模板及产出规模相关，不承诺 O(batchSize)。会话非线程安全，须单线程调用。</p>
     *
     * @param rows 数据行列表，不可为 null，且不得含 null 元素
     * @param <T>  行模型类型
     * @throws ExcelException 对 writer 会话调用、会话已结束、参数为 null 或含 null 元素、
     *                        字段类型不支持、转换失败或填充期 IO 失败时抛出
     */
    public <T> void fill(List<T> rows) {
        if (templateAdapter == null) {
            throw ExcelErrors.fillOnWriterSession();
        }
        if (templateAdapter.isClosed()) {
            throw ExcelErrors.templateFinished();
        }
        requireRows(rows, "fill");
        templateAdapter.fill(rows);
    }

    /** 填充已按 {@code fillTemplate} 校验过的数据行，避免对同一列表二次扫描。 */
    <T> void fillValidated(List<T> rows) {
        templateAdapter.fill(rows);
    }

    /** 校验 {@code rows} 非 null 且不含 null 元素；{@code method} 为公共方法名，用于异常消息（fill / fillTemplate）。 */
    static <T> void requireRows(List<T> rows, String method) {
        if (rows == null) {
            throw ExcelErrors.argument(method, "rows");
        }
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i) == null) {
                throw ExcelErrors.nullRow(method, i);
            }
        }
    }

    /**
     * 结束会话：writer 会话补写表头（若尚未写）后 flush 并关闭底层 writer，模板会话写入填充结果；
     * 成功产出默认由底层库决定（当前为 {@code .xlsx}）；幂等；不关闭调用方输出流。
     *
     * @throws ExcelException 底层 flush / 写出 / close 失败时抛出
     */
    public void finish() {
        if (templateAdapter != null) {
            templateAdapter.finish();
        } else {
            writerAdapter.finish();
        }
    }

    /**
     * 等价于 {@link #finish()}，便于 try-with-resources；不关闭调用方输出流。
     *
     * @throws ExcelException 底层 flush / 写出 / close 失败时抛出
     */
    @Override
    public void close() {
        finish();
    }
}
