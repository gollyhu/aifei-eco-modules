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
import java.util.List;

/**
 * Excel 一次性全量读无状态工具类：全静态，结果仅由入参决定，无运行期装配、无 Plugin 装配期。
 *
 * <p>{@link #readAll} 一次性把全部数据行读进列表返回，<b>内存 O(行数)，仅定位小文件，大文件请用
 * {@link Excel#read} 分批回调</b>。读入的 {@code .xls} / {@code .xlsx} 由底层库按文件内容自动识别；
 * 一律不关闭调用方传入的流。</p>
 */
public final class ExcelReadUtil {

    private ExcelReadUtil() {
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
}
