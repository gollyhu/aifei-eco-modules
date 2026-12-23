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
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 异常语义测试：
 * 两段构造器、参数 null 逐字消息、batchSize<=0、index<0 非错误、cause 保留、
 * 场景 14–20 逐字消息与 cause 策略（模板无效保留最内层原始异常）、
 * 行模型无可用无参构造器（场景 21，经 ExcelUtil.readAll 触发）逐字消息、
 * EasyExcel 缺失可读失败（隔离 classloader 实测，覆盖读、写、模板会话与模板一次填充入口，禁止裸 NoClassDefFoundError）。
 */
public class ExcelExceptionTest {

    @Test
    public void constructors_keepMessageAndCause() {
        ExcelException bare = new ExcelException("m");
        assertEquals("m", bare.getMessage());
        assertNull(bare.getCause());
        IllegalStateException cause = new IllegalStateException("root");
        ExcelException wrapped = new ExcelException("m2", cause);
        assertEquals("m2", wrapped.getMessage());
        assertSame(cause, wrapped.getCause());
        assertTrue(wrapped instanceof RuntimeException);
    }

    @Test
    public void read_nullArguments_exactMessages() {
        assertEquals("excel: read argument in must not be null",
                assertThrows(ExcelException.class,
                        () -> ExcelUtil.read(null, UserRow.class, batch -> {
                        })).getMessage());
        assertEquals("excel: read argument type must not be null",
                assertThrows(ExcelException.class,
                        () -> ExcelUtil.read(new ByteArrayInputStream(new byte[0]), null, batch -> {
                        })).getMessage());
        Consumer<List<UserRow>> nullConsumer = null;
        assertEquals("excel: read argument batchConsumer must not be null",
                assertThrows(ExcelException.class,
                        () -> ExcelUtil.read(new ByteArrayInputStream(new byte[0]), UserRow.class, nullConsumer))
                        .getMessage());
    }

    @Test
    public void writer_nullArguments_exactMessages() {
        assertEquals("excel: writer argument out must not be null",
                assertThrows(ExcelException.class, () -> ExcelUtil.writer(null, UserRow.class)).getMessage());
        assertEquals("excel: writer argument type must not be null",
                assertThrows(ExcelException.class,
                        () -> ExcelUtil.writer(new ByteArrayOutputStream(), null)).getMessage());
    }

    @Test
    public void batchSize_nonPositive_exactMessages() {
        for (int n : new int[]{0, -1, -100}) {
            assertEquals("excel: batchSize must be positive, but was: " + n,
                    assertThrows(ExcelException.class,
                            () -> ExcelUtil.read(new ByteArrayInputStream(new byte[0]), UserRow.class, n,
                                    batch -> {
                                    })).getMessage());
        }
    }

    @Test
    public void negativeExplicitIndex_treatedAsUnspecified_notError() {
        List<List<Object>> sheet = new ArrayList<List<Object>>();
        sheet.add(SampleFactory.cells("Maybe"));
        sheet.add(SampleFactory.cells("V"));
        List<NegativeIndexRow> rows = ExcelUtil.readAll(
                new ByteArrayInputStream(SampleFactory.xlsx(sheet)), NegativeIndexRow.class);
        assertEquals(1, rows.size());
        assertEquals("V", rows.get(0).value);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelUtil.write(out, NegativeIndexRow.class, java.util.Collections.singletonList(new NegativeIndexRow()));
        assertTrue(out.size() > 0);
    }

    @Test
    public void easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader() throws Exception {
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
            Class<?> util = Class.forName("cn.hg.aifei.excel.ExcelUtil", true, isolated);
            Method readAll = util.getMethod("readAll", InputStream.class, Class.class);
            InvocationTargetException ite = assertThrows(InvocationTargetException.class,
                    () -> readAll.invoke(null, new ByteArrayInputStream(new byte[0]), UserRow.class));
            assertMissingDependency(ite.getCause());

            Method read = util.getMethod("read", InputStream.class, Class.class, Consumer.class);
            InvocationTargetException readIte = assertThrows(InvocationTargetException.class,
                    () -> read.invoke(null, new ByteArrayInputStream(new byte[0]), UserRow.class,
                            (Consumer<List<UserRow>>) batch -> {
                            }));
            assertMissingDependency(readIte.getCause());

            Method template = util.getMethod("template", InputStream.class, OutputStream.class, Class.class);
            ByteArrayOutputStream templateOut = new ByteArrayOutputStream();
            InvocationTargetException templateIte = assertThrows(InvocationTargetException.class,
                    () -> template.invoke(null, new ByteArrayInputStream(new byte[0]), templateOut,
                            OrderRow.class));
            assertMissingDependency(templateIte.getCause());
            assertEquals("模板入口依赖缺失时不得写出字节", 0, templateOut.size());

            Method write = util.getMethod("write", OutputStream.class, Class.class, List.class);
            ByteArrayOutputStream writeOut = new ByteArrayOutputStream();
            InvocationTargetException writeIte = assertThrows(InvocationTargetException.class,
                    () -> write.invoke(null, writeOut, UserRow.class, new ArrayList<UserRow>()));
            assertMissingDependency(writeIte.getCause());
            assertEquals("一次写入口依赖缺失时不得写出字节", 0, writeOut.size());

            Method fillTemplate = util.getMethod("fillTemplate", InputStream.class, OutputStream.class,
                    Class.class, List.class);
            ByteArrayOutputStream fillOut = new ByteArrayOutputStream();
            InvocationTargetException fillIte = assertThrows(InvocationTargetException.class,
                    () -> fillTemplate.invoke(null, new ByteArrayInputStream(new byte[0]), fillOut,
                            OrderRow.class, new ArrayList<OrderRow>()));
            assertMissingDependency(fillIte.getCause());
            assertEquals("一次模板入口依赖缺失时不得写出字节", 0, fillOut.size());
        } finally {
            isolated.close();
        }
    }

    @Test
    public void ioAndConvertFailures_preserveCause() {
        final IOException ioFailure = new IOException("read boom");
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw ioFailure;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw ioFailure;
            }
        };
        ExcelException ioEx = assertThrows(ExcelException.class, () -> ExcelUtil.readAll(broken, UserRow.class));
        assertEquals("excel: io error during read, cause: read boom", ioEx.getMessage());
        assertSame("IO 失败须保留原始 cause", ioFailure, ioEx.getCause());

        List<List<Object>> sheet = new ArrayList<List<Object>>();
        sheet.add(SampleFactory.cells("name", "Age", "score"));
        sheet.add(SampleFactory.cells("Alice", "not-a-number", "1.0"));
        ExcelException convertEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.readAll(new ByteArrayInputStream(SampleFactory.xlsx(sheet)), UserRow.class));
        assertTrue(convertEx.getMessage(), convertEx.getMessage().startsWith("excel: convert failed at row 1, column 1"));
        assertNotNull("转换失败须保留 cause", convertEx.getCause());
    }

    @Test
    public void templateStateAndNullElementScenes15To19_exactMessagesWithoutCause() {
        byte[] template = SampleFactory.template(orderTemplate());

        ByteArrayOutputStream missingSheetOut = new ByteArrayOutputStream();
        ExcelException sheetNotFound = assertThrows(ExcelException.class,
                () -> ExcelUtil.template(new ByteArrayInputStream(template), missingSheetOut, OrderRow.class, "missing"));
        assertEquals("excel: template sheet \"missing\" not found", sheetNotFound.getMessage());
        assertNull(sheetNotFound.getCause());
        assertEquals(0, missingSheetOut.size());

        ByteArrayOutputStream writerOut = new ByteArrayOutputStream();
        ExcelSession writer = ExcelUtil.writer(writerOut, OrderRow.class);
        ExcelException fillOnWriter = assertThrows(ExcelException.class,
                () -> writer.fill(Collections.singletonList(new OrderRow("E-1", new java.math.BigDecimal("1.5")))));
        assertEquals("excel: fill requires a template session created by ExcelUtil.template(...)",
                fillOnWriter.getMessage());
        assertNull(fillOnWriter.getCause());

        ByteArrayOutputStream templateOut = new ByteArrayOutputStream();
        ExcelSession templateSession = ExcelUtil.template(new ByteArrayInputStream(template), templateOut,
                OrderRow.class);
        ExcelException writeOnTemplate = assertThrows(ExcelException.class,
                () -> templateSession.write(
                        Collections.singletonList(new OrderRow("E-2", new java.math.BigDecimal("2.5")))));
        assertEquals("excel: write requires a writer session created by ExcelUtil.writer(...)",
                writeOnTemplate.getMessage());
        assertNull(writeOnTemplate.getCause());

        templateSession.finish();
        ExcelException finished = assertThrows(ExcelException.class,
                () -> templateSession.fill(new ArrayList<OrderRow>()));
        assertEquals("excel: template session already finished, create a new template session",
                finished.getMessage());
        assertNull(finished.getCause());

        ByteArrayOutputStream nullRowOut = new ByteArrayOutputStream();
        ExcelSession fillSession = ExcelUtil.template(new ByteArrayInputStream(template), nullRowOut,
                OrderRow.class);
        ExcelException fillNullRow = assertThrows(ExcelException.class,
                () -> fillSession.fill(Arrays.asList(new OrderRow(), null, new OrderRow())));
        assertEquals("excel: fill argument rows must not contain null element at index 1",
                fillNullRow.getMessage());
        assertNull(fillNullRow.getCause());

        ByteArrayOutputStream fillTemplateOut = new ByteArrayOutputStream();
        ExcelException fillTemplateNullRow = assertThrows(ExcelException.class,
                () -> ExcelUtil.fillTemplate(new ByteArrayInputStream(template), fillTemplateOut, OrderRow.class,
                        Arrays.asList((OrderRow) null)));
        assertEquals("excel: fillTemplate argument rows must not contain null element at index 0",
                fillTemplateNullRow.getMessage());
        assertNull(fillTemplateNullRow.getCause());
        assertEquals(0, fillTemplateOut.size());
    }

    @Test
    public void templateFormatScene14And20_exactMessagesAndCausePolicy() {
        byte[] xlsTemplate = SampleFactory.xlsTemplate(orderTemplate());
        ByteArrayOutputStream xlsOut = new ByteArrayOutputStream();
        ExcelException xlsEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.template(new ByteArrayInputStream(xlsTemplate), xlsOut, OrderRow.class));
        assertInvalidTemplate(xlsEx, "OLE2NotOfficeXmlFileException");
        assertEquals(0, xlsOut.size());

        ByteArrayOutputStream plainOut = new ByteArrayOutputStream();
        ExcelException plainEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.template(new ByteArrayInputStream("not an excel".getBytes(StandardCharsets.UTF_8)),
                        plainOut, OrderRow.class));
        assertInvalidTemplate(plainEx, "NotOfficeXmlFileException");
        assertEquals(0, plainOut.size());

        byte[] template = SampleFactory.template(orderTemplate());
        byte[] truncated = Arrays.copyOf(template, template.length / 2);
        ByteArrayOutputStream truncatedOut = new ByteArrayOutputStream();
        ExcelException truncatedEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.template(new ByteArrayInputStream(truncated), truncatedOut, OrderRow.class));
        assertInvalidTemplate(truncatedEx, "IOException");
        assertEquals(0, truncatedOut.size());

        final IOException readFailure = new IOException("template read broken");
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw readFailure;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw readFailure;
            }
        };
        ByteArrayOutputStream readOut = new ByteArrayOutputStream();
        ExcelException scene20 = assertThrows(ExcelException.class,
                () -> ExcelUtil.template(broken, readOut, OrderRow.class));
        assertEquals("excel: io error during template read, cause: template read broken",
                scene20.getMessage());
        assertSame("场景 20 须保留原始 IO cause", readFailure, scene20.getCause());
        assertEquals(0, readOut.size());
    }

    @Test
    public void noUsableNoArgConstructor_throwsScene21MessageWithoutCause() {
        List<List<Object>> sheet = new ArrayList<List<Object>>();
        sheet.add(SampleFactory.cells("orderNo"));
        sheet.add(SampleFactory.cells("N-1"));
        final boolean[] inClosed = {false};
        InputStream in = new ByteArrayInputStream(SampleFactory.xlsx(sheet)) {
            @Override
            public void close() {
                inClosed[0] = true;
            }
        };

        ExcelException ex = assertThrows(ExcelException.class, () -> ExcelUtil.readAll(in, NoCtorRow.class));
        assertEquals("excel: row type " + NoCtorRow.class.getName()
                + " must have an accessible no-arg constructor", ex.getMessage());
        assertNull("场景 21 不得携带 cause", ex.getCause());
        assertFalse("读路径不得关闭调用方流", inClosed[0]);
    }

    private static void assertInvalidTemplate(ExcelException ex, String expectedInnermostType) {
        assertNotNull("模板无效须保留最内层 cause", ex.getCause());
        assertNull("cause 须为最内层原始异常", ex.getCause().getCause());
        assertNotNull("最内层 cause 消息须可读", ex.getCause().getMessage());
        assertEquals("模板无效消息须逐字包含最内层原因",
                "excel: template is not a valid excel file, cause: " + ex.getCause().getMessage(),
                ex.getMessage());
        assertEquals("最内层 cause 类型不符", expectedInnermostType,
                ex.getCause().getClass().getSimpleName());
        assertFalse("消息不得含 .xlsx 格式限定", ex.getMessage().contains(".xlsx"));
    }

    private static void assertMissingDependency(Throwable cause) {
        assertFalse("依赖缺失不得抛裸 NoClassDefFoundError", cause instanceof NoClassDefFoundError);
        assertEquals("cn.hg.aifei.excel.ExcelException", cause.getClass().getName());
        assertEquals("excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies",
                cause.getMessage());
    }

    private static List<List<Object>> orderTemplate() {
        return Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("{.orderNo}", "{.amount}"));
    }

    public static class NegativeIndexRow {
        @ExcelColumn(value = "Maybe", index = -5)
        public String value;
    }

    public static class NoCtorRow {
        public String orderNo;

        private NoCtorRow() {
        }
    }
}
