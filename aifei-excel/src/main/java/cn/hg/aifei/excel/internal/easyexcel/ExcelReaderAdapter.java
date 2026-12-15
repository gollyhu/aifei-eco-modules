/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel.internal.easyexcel;

import cn.hg.aifei.excel.ExcelException;
import com.alibaba.excel.EasyExcelFactory;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 读装配点：{@code EasyExcelFactory.read(...)} builder 配置的唯一落点。
 *
 * <p>统一关闭底层流自动关闭开关（不关闭调用方入参流），以关闭抑制包装交内核读取第 0 个 Sheet；
 * {@code .xls} / {@code .xlsx} 由内核按文件内容自动识别；底层失败收敛为 {@code ExcelException}，
 * 不向公共面泄漏内核异常类型。</p>
 */
public final class ExcelReaderAdapter {

    private static final int READ_ALL_BATCH = 512;

    private ExcelReaderAdapter() {
    }

    /**
     * 流式读：包装调用方输入流后交内核按文件内容自动识别格式并逐行解析、按批回调。
     *
     * @param in        输入流（本方法不关闭）
     * @param mapper    行映射定义
     * @param batchSize 批大小，须为正数（公共入口已校验）
     * @param consumer  分批回调
     * @param <T>       行模型类型
     */
    public static <T> void stream(InputStream in, RowMapper<T> mapper, int batchSize,
                                  Consumer<List<T>> consumer) {
        InputStream wrapped = new NonClosingInputStream(in);
        BatchReadListener<T> listener = new BatchReadListener<T>(mapper, batchSize, consumer);
        try {
            EasyExcelFactory.read(wrapped)
                    .headRowNumber(0)
                    .autoCloseStream(false)
                    .registerReadListener(listener)
                    .sheet(0)
                    .doRead();
        } catch (ExcelException e) {
            throw e;
        } catch (RuntimeException e) {
            Throwable cause = findIoCause(e);
            throw ExcelErrors.io("read", cause == null ? e : cause);
        }
    }

    /**
     * 一次性全量读：内部仍逐行解析，但把所有行聚合进一个列表返回（内存 O(行数)，仅小文件）。
     *
     * @param in     输入流（本方法不关闭）
     * @param mapper 行映射定义
     * @param <T>    行模型类型
     * @return 全部数据行；无数据行时返回空列表
     */
    public static <T> List<T> readAll(InputStream in, RowMapper<T> mapper) {
        final List<T> all = new ArrayList<T>();
        stream(in, mapper, READ_ALL_BATCH, new Consumer<List<T>>() {
            @Override
            public void accept(List<T> batch) {
                all.addAll(batch);
            }
        });
        return all;
    }

    private static Throwable findIoCause(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof IOException) {
                return current;
            }
            current = current.getCause();
        }
        return null;
    }

    /** 关闭抑制包装：{@code close()} 为空操作，防止内核关闭调用方输入流。 */
    private static final class NonClosingInputStream extends FilterInputStream {

        NonClosingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public void close() {
            // 不关闭调用方流
        }
    }
}
