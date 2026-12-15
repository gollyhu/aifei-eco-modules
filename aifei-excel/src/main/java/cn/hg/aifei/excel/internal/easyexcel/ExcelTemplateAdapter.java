/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel.internal.easyexcel;

import cn.hg.aifei.excel.ExcelException;
import com.alibaba.excel.EasyExcelFactory;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.alibaba.excel.write.metadata.fill.FillConfig;
import org.apache.poi.ss.usermodel.Sheet;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 模板填充会话实现：唯一持有模板 {@code ExcelWriter} 的类型。
 *
 * <p>以模板字节与输出流构建 writer，不指定输出格式（默认产出由内核决定，当前为 {@code .xlsx}），
 * 构建期不向输出流写字节；Sheet 缺省定位模板第 0 个 Sheet，指定名称时要求模板中存在同名 Sheet；
 * 填充固定 {@code forceNewRow=true}，空列表同样交由内核处理模板占位行；{@link #finish()} 幂等收尾
 * 且不关闭调用方输出流；填充失败后会话终止，后续填充被拒绝且 {@link #finish()} 不再写出数据。</p>
 */
public final class ExcelTemplateAdapter {

    private static final int READ_BUFFER_SIZE = 8192;

    private final ExcelWriter writer;
    private final WriteSheet sheet;
    private final RowMapper<?> mapper;
    private final FillConfig fillConfig;

    private boolean closed;

    /**
     * 读取模板输入流的全部字节；读取失败抛 IO 异常（场景 22），不关闭输入流，不依赖 mark。
     *
     * @param in 模板输入流（本方法不关闭）
     * @return 模板全部字节
     */
    public static byte[] readTemplateBytes(InputStream in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[READ_BUFFER_SIZE];
        try {
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (count > 0) {
                    out.write(buffer, 0, count);
                }
            }
        } catch (IOException e) {
            throw ExcelErrors.io("template read", e);
        } catch (RuntimeException e) {
            throw ExcelErrors.io("template read", e);
        }
        return out.toByteArray();
    }

    /**
     * 构建模板填充会话，此时不向输出流写任何字节。
     *
     * @param templateBytes 模板字节
     * @param out           输出流（本类不关闭）
     * @param mapper        行映射定义
     * @param sheetName     目标 Sheet 名，为空时定位模板第 0 个 Sheet
     */
    public ExcelTemplateAdapter(byte[] templateBytes, OutputStream out, RowMapper<?> mapper, String sheetName) {
        this.mapper = mapper;
        try {
            this.writer = EasyExcelFactory.write(out)
                    .autoCloseStream(false)
                    .withTemplate(new ByteArrayInputStream(templateBytes))
                    .build();
        } catch (RuntimeException e) {
            throw ExcelErrors.invalidTemplate(e);
        }
        this.sheet = resolveSheet(writer, sheetName);
        this.fillConfig = FillConfig.builder().forceNewRow(Boolean.TRUE).build();
    }

    private static WriteSheet resolveSheet(ExcelWriter writer, String sheetName) {
        if (sheetName == null || sheetName.length() == 0) {
            return EasyExcelFactory.writerSheet(Integer.valueOf(0)).build();
        }
        Sheet templateSheet = writer.writeContext().writeWorkbookHolder().getWorkbook().getSheet(sheetName);
        if (templateSheet == null) {
            throw ExcelErrors.templateSheetNotFound(sheetName);
        }
        return EasyExcelFactory.writerSheet(sheetName).build();
    }

    /**
     * 把一批行模型按序填充到模板列表占位符，后一批接在前一批之后；空列表同样交由内核处理。
     *
     * <p>映射或填充失败时会话终止：本模块异常原样抛出，其它运行时异常包装为写操作 IO 异常。</p>
     *
     * @param rows 数据行列表，非 null 且不含 null 元素（公共入口已校验）
     */
    public void fill(List<?> rows) {
        if (closed) {
            throw ExcelErrors.templateFinished();
        }
        try {
            List<Map<String, Object>> data = new ArrayList<Map<String, Object>>(rows.size());
            for (Object row : rows) {
                data.add(castMapper().templateValues(row));
            }
            writer.fill(data, fillConfig, sheet);
        } catch (ExcelException e) {
            closed = true;
            throw e;
        } catch (RuntimeException e) {
            closed = true;
            throw ExcelErrors.io("write", e);
        }
    }

    /**
     * 结束会话：flush 并关闭底层 writer，将模板与填充结果写入输出流；幂等；不关闭输出流。
     *
     * <p>填充失败已终止的会话调用本方法不再写出数据。</p>
     */
    public void finish() {
        if (closed) {
            return;
        }
        try {
            writer.finish();
        } catch (ExcelException e) {
            throw e;
        } catch (RuntimeException e) {
            throw ExcelErrors.io("finish", e);
        } finally {
            closed = true;
        }
    }

    /**
     * 会话是否已结束（已完成或已因填充失败终止）。
     *
     * @return 已结束返回 true
     */
    public boolean isClosed() {
        return closed;
    }

    @SuppressWarnings("unchecked")
    private RowMapper<Object> castMapper() {
        return (RowMapper<Object>) mapper;
    }
}
