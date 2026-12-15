/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel.support;

import com.alibaba.excel.EasyExcelFactory;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.read.listener.ReadListener;
import com.alibaba.excel.support.ExcelTypeEnum;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 测试样本工厂：用 EasyExcel 内核在内存中生成「表头行 + 数据行」的 xlsx / xls 字节、
 * 模板字节（静态行 + 占位符行，可含页脚与 Sheet 名；模板格式支持 xlsx 与 xls）；
 * 并提供读取原始单元格文本的辅助方法。样本不落盘、不提交二进制。
 */
public final class SampleFactory {

    private SampleFactory() {
    }

    /** 生成一行单元格值。 */
    public static List<Object> cells(Object... values) {
        return new ArrayList<Object>(Arrays.asList(values));
    }

    /** 用指定 Excel 类型生成工作簿字节（rows 的第一行会被视为表头行）。 */
    public static byte[] workbook(ExcelTypeEnum type, List<List<Object>> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcelFactory.write(out).excelType(type).sheet(0).doWrite(rows);
        return out.toByteArray();
    }

    /** 生成 xlsx 字节。 */
    public static byte[] xlsx(List<List<Object>> rows) {
        return workbook(ExcelTypeEnum.XLSX, rows);
    }

    /**
     * 生成真实 xls 样本字节（OLE2 头起始），供读取回归用例使用。
     */
    public static byte[] xls(List<List<Object>> rows) {
        return workbook(ExcelTypeEnum.XLS, rows);
    }

    /**
     * 生成 xls 模板字节（静态表头行 + 占位符行）；当前内核按 OOXML 解析模板，
     * 该样本用于模板导出创建会话阶段失败的用例。
     */
    public static byte[] xlsTemplate(List<List<Object>> rows) {
        return workbook(ExcelTypeEnum.XLS, rows);
    }

    /** 生成默认 Sheet 的 xlsx 模板字节（rows 为表头、占位符与可选页脚等模板行）。 */
    public static byte[] template(List<List<Object>> rows) {
        return template(rows, null);
    }

    /** 生成指定 Sheet 名的 xlsx 模板字节；sheetName 为 null 时使用内核默认 Sheet 名。 */
    public static byte[] template(List<List<Object>> rows, String sheetName) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (sheetName == null) {
            EasyExcelFactory.write(out).excelType(ExcelTypeEnum.XLSX).sheet(0).doWrite(rows);
        } else {
            EasyExcelFactory.write(out).excelType(ExcelTypeEnum.XLSX).sheet(0, sheetName).doWrite(rows);
        }
        return out.toByteArray();
    }

    /** 读取 xlsx 字节的全部原始行（按行号升序，行内按列号补 null）。 */
    public static List<List<String>> rawRows(byte[] xlsx) {
        final Map<Integer, Map<Integer, String>> rows = new TreeMap<Integer, Map<Integer, String>>();
        EasyExcelFactory.read(new ByteArrayInputStream(xlsx))
                .headRowNumber(0)
                .autoCloseStream(false)
                .registerReadListener(new ReadListener<Map<Integer, String>>() {
                    @Override
                    public void invoke(Map<Integer, String> data, AnalysisContext context) {
                        rows.put(Integer.valueOf(context.readRowHolder().getRowIndex()), data);
                    }

                    @Override
                    public void doAfterAllAnalysed(AnalysisContext context) {
                    }
                })
                .sheet(0)
                .doRead();
        List<List<String>> result = new ArrayList<List<String>>(rows.size());
        for (Map<Integer, String> row : rows.values()) {
            int max = -1;
            for (Integer column : row.keySet()) {
                if (column.intValue() > max) {
                    max = column.intValue();
                }
            }
            List<String> cells = new ArrayList<String>(max + 1);
            for (int i = 0; i <= max; i++) {
                cells.add(row.get(Integer.valueOf(i)));
            }
            result.add(cells);
        }
        return result;
    }
}
