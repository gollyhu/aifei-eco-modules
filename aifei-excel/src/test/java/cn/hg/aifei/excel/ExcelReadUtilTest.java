/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel;

import cn.hg.aifei.excel.support.OrderRow;
import cn.hg.aifei.excel.support.SampleFactory;
import cn.hg.aifei.excel.support.UserRow;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

/**
 * 一次性全量读工具类测试：
 * readAll 空结果空 List、小文件全量读回、.xls / .xlsx 按内容自动识别、不关闭入参流、
 * null 参数逐字消息（in / type 校验顺序）、依赖缺失隔离类加载可读失败。
 */
public class ExcelReadUtilTest {

    @Test
    public void readAll_emptyFile_returnsEmptyList() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelWriteUtil.write(out, UserRow.class, new ArrayList<UserRow>());
        List<UserRow> rows = ExcelReadUtil.readAll(new ByteArrayInputStream(out.toByteArray()), UserRow.class);
        assertNotNull("空结果不得为 null", rows);
        assertEquals(0, rows.size());
    }

    @Test
    public void readAll_smallFile_returnsAllRowsInOrder() {
        List<List<Object>> sheet = new ArrayList<List<Object>>();
        sheet.add(SampleFactory.cells("orderNo", "amount"));
        for (int i = 0; i < 12; i++) {
            sheet.add(SampleFactory.cells("O-" + i, i + ".5"));
        }
        final boolean[] closed = {false};
        InputStream in = tracked(SampleFactory.xlsx(sheet), closed);
        List<OrderRow> rows = ExcelReadUtil.readAll(in, OrderRow.class);
        assertEquals("12 行样本须全部读回", 12, rows.size());
        for (int i = 0; i < 12; i++) {
            assertEquals("O-" + i, rows.get(i).getOrderNo());
            assertEquals("第 " + i + " 行金额须一致", 0,
                    new BigDecimal(i + ".5").compareTo(rows.get(i).getAmount()));
        }
        assertFalse("readAll 不得关闭入参流", closed[0]);
    }

    @Test
    public void readAll_xlsAndXlsx_autoDetectedByContent() {
        List<List<Object>> sheet = new ArrayList<List<Object>>();
        sheet.add(SampleFactory.cells("name", "Age", "score"));
        sheet.add(SampleFactory.cells("Alice", "30", "95.5"));
        sheet.add(SampleFactory.cells("Bob", "41", "88.25"));

        byte[] xls = SampleFactory.xls(sheet);
        assertEquals("xls 样本须为 OLE2 头", 0xD0, xls[0] & 0xFF);
        List<UserRow> fromXls = ExcelReadUtil.readAll(new ByteArrayInputStream(xls), UserRow.class);
        assertEquals(2, fromXls.size());
        assertEquals("Alice", fromXls.get(0).getName());
        assertEquals(30, fromXls.get(0).getAge());
        assertEquals(95.5D, fromXls.get(0).getScore(), 0.0001D);

        byte[] xlsx = SampleFactory.xlsx(sheet);
        assertEquals("xlsx 样本须为 ZIP 头", 0x50, xlsx[0] & 0xFF);
        List<UserRow> fromXlsx = ExcelReadUtil.readAll(new ByteArrayInputStream(xlsx), UserRow.class);
        assertEquals(2, fromXlsx.size());
        assertEquals("Bob", fromXlsx.get(1).getName());
        assertEquals(41, fromXlsx.get(1).getAge());
        assertEquals(88.25D, fromXlsx.get(1).getScore(), 0.0001D);
    }

    @Test
    public void readAll_doesNotCloseInputStream() {
        final boolean[] closed = {false};
        byte[] xls = SampleFactory.xls(Arrays.asList(
                SampleFactory.cells("name", "Age", "score"),
                SampleFactory.cells("Alice", "30", "95.5")));
        ExcelReadUtil.readAll(tracked(xls, closed), UserRow.class);
        assertFalse("readAll 不得关闭入参流", closed[0]);
    }

    @Test
    public void readAll_nullArguments_exactMessages() {
        ExcelException inNull = assertThrows(ExcelException.class,
                () -> ExcelReadUtil.readAll(null, UserRow.class));
        assertEquals("excel: readAll argument in must not be null", inNull.getMessage());
        assertNull("参数错误不得携带 cause", inNull.getCause());

        ExcelException typeNull = assertThrows(ExcelException.class,
                () -> ExcelReadUtil.readAll(new ByteArrayInputStream(new byte[0]), null));
        assertEquals("excel: readAll argument type must not be null", typeNull.getMessage());
        assertNull("参数错误不得携带 cause", typeNull.getCause());

        assertEquals("校验顺序须为先 in 后 type",
                "excel: readAll argument in must not be null",
                assertThrows(ExcelException.class, () -> ExcelReadUtil.readAll(null, null)).getMessage());
    }

    @Test
    public void readAll_missingEasyExcel_throwsReadableExceptionViaIsolatedClassLoader() throws Exception {
        URL classes = Paths.get("target/classes").toAbsolutePath().toUri().toURL();
        URLClassLoader isolated = new URLClassLoader(new URL[]{classes}, null) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.alibaba.") || name.startsWith("org.apache.poi.")
                        || name.startsWith("org.slf4j.")) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };
        try {
            final boolean[] closed = {false};
            InputStream in = tracked(new byte[0], closed);
            Class<?> readUtil = Class.forName("cn.hg.aifei.excel.ExcelReadUtil", true, isolated);
            Method readAll = readUtil.getMethod("readAll", InputStream.class, Class.class);
            InvocationTargetException ite = assertThrows(InvocationTargetException.class,
                    () -> readAll.invoke(null, in, UserRow.class));
            Throwable cause = ite.getCause();
            assertFalse("依赖缺失不得抛裸 NoClassDefFoundError", cause instanceof NoClassDefFoundError);
            assertEquals("cn.hg.aifei.excel.ExcelException", cause.getClass().getName());
            assertEquals("excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies",
                    cause.getMessage());
            assertFalse("依赖缺失路径不得关闭入参流", closed[0]);
        } finally {
            isolated.close();
        }
    }

    private static InputStream tracked(byte[] bytes, final boolean[] closed) {
        return new ByteArrayInputStream(bytes) {
            @Override
            public void close() {
                closed[0] = true;
            }
        };
    }
}
