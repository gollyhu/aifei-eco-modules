/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel;

import cn.hg.aifei.excel.internal.easyexcel.ExcelDeps;
import cn.hg.aifei.excel.internal.easyexcel.ExcelErrors;
import cn.hg.aifei.excel.internal.easyexcel.ExcelTemplateAdapter;
import cn.hg.aifei.excel.internal.easyexcel.ExcelWriterAdapter;
import cn.hg.aifei.excel.internal.easyexcel.RowMapper;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * Excel 有状态会话对象：writer 追加写会话与模板填充会话的统一载体，由 {@link ExcelUtil#writer} /
 * {@link ExcelUtil#template} 创建。
 *
 * <p>创建会话时不向输出流写任何字节；{@link #finish()} / {@link #close()} 幂等收尾（flush 并关闭底层
 * writer，不关闭调用方输出流）；会话已结束或填充失败终止后再 {@link #write} / {@link #fill} 均抛
 * {@link ExcelException}。</p>
 *
 * <p>writer 会话只可 {@link #write}，模板会话只可 {@link #fill}，互斥误用抛 {@link ExcelException}
 * 且不改变会话状态；模板填充为对象模型，内存与模板及产出规模相关，不承诺 O(batchSize)。</p>
 *
 * <p>会话对象非线程安全，须单线程使用；不同会话互不干扰；一律不关闭调用方传入的
 * {@link InputStream} / {@link OutputStream}（含模板输入流）。</p>
 */
public final class ExcelSession implements AutoCloseable {

    private final ExcelWriterAdapter writerAdapter;
    private final ExcelTemplateAdapter templateAdapter;

    private ExcelSession(OutputStream out, Class<?> type, String sheetName) {
        ExcelDeps.requireEasyExcel();
        RowMapper<?> mapper = RowMapper.build(type);
        this.writerAdapter = new ExcelWriterAdapter(out, mapper, sheetName);
        this.templateAdapter = null;
    }

    private ExcelSession(InputStream templateIn, OutputStream out, Class<?> type, String sheetName) {
        ExcelDeps.requireEasyExcel();
        RowMapper<?> mapper = RowMapper.build(type);
        byte[] templateBytes = ExcelTemplateAdapter.readTemplateBytes(templateIn);
        this.writerAdapter = null;
        this.templateAdapter = new ExcelTemplateAdapter(templateBytes, out, mapper, sheetName);
    }

    /**
     * 创建 writer 会话，此时不写输出流。
     *
     * @param out       输出流（本类不关闭）
     * @param type      行模型类型
     * @param sheetName Sheet 名，为空时使用默认名
     * @return writer 会话
     */
    static ExcelSession openWriter(OutputStream out, Class<?> type, String sheetName) {
        return new ExcelSession(out, type, sheetName);
    }

    /**
     * 创建模板填充会话，此时不写输出流。
     *
     * @param templateIn 模板输入流（本类不关闭）
     * @param out        输出流（本类不关闭）
     * @param type       行模型类型
     * @param sheetName  目标 Sheet 名，为空时定位模板第 0 个 Sheet
     * @return 模板会话
     */
    static ExcelSession openTemplate(InputStream templateIn, OutputStream out, Class<?> type, String sheetName) {
        return new ExcelSession(templateIn, out, type, sheetName);
    }

    /**
     * 向同一 writer 会话追加一批数据行；可多次调用，行按调用顺序写入同一 Sheet。
     *
     * <p>null / 空列表仅确保表头后无操作；首次 {@link #write}（含空列表）写一次表头。</p>
     *
     * @param rows 数据行列表，可为空
     * @param <T>  行模型类型
     * @throws ExcelException 对模板会话调用、会话已结束、字段类型不支持、转换失败或 IO 失败时抛出
     */
    public <T> void write(List<T> rows) {
        if (templateAdapter != null) {
            throw ExcelErrors.writeOnTemplateSession();
        }
        if (writerAdapter.isClosed()) {
            throw ExcelErrors.writerFinished();
        }
        writerAdapter.writeHeader();
        writerAdapter.writeRows(rows);
    }

    /**
     * 向模板会话填充一批数据行；按调用顺序追加，后一批接在前一批之后，空列表合法且不新增数据行。
     *
     * <p>字段值为 null 时对应单元格留空；映射或填充失败后会话终止。</p>
     *
     * @param rows 数据行列表，不可为 null，且不得含 null 元素
     * @param <T>  行模型类型
     * @throws ExcelException 对 writer 会话调用、会话已结束、参数为 null 或含 null 元素、
     *                        字段类型不支持、转换失败或填充期 IO 失败时抛出
     */
    public <T> void fill(List<T> rows) {
        if (writerAdapter != null) {
            throw ExcelErrors.fillOnWriterSession();
        }
        if (templateAdapter.isClosed()) {
            throw ExcelErrors.templateFinished();
        }
        requireRows(rows, "fill");
        templateAdapter.fill(rows);
    }

    /**
     * 校验 {@code rows} 非 null 且不含 null 元素。
     *
     * @param rows   数据行列表
     * @param method 公共方法名：fill / fillTemplate
     * @param <T>    行模型类型
     */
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

    /** 填充已按 {@code fillTemplate} 校验过的数据行，避免对同一列表二次扫描。 */
    <T> void fillValidated(List<T> rows) {
        templateAdapter.fill(rows);
    }

    /**
     * 结束会话：writer 会话补写表头（若尚未写）后 flush 并关闭底层 writer，模板会话写入填充结果；
     * 幂等；不关闭调用方输出流。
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
