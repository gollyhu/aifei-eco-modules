/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.excel;

import cn.hg.aifei.excel.support.OrderRow;
import cn.hg.aifei.excel.support.SampleFactory;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 模板导出异常测试：
 * 必填入参与 null 元素（场景 1 / 21）、不支持类型与重复 index（场景 9 / 10）、
 * 真实 .xls 模板 / 非 Excel / 空模板 / 截断模板按模板无效失败（场景 16，保留最内层 cause）、
 * 指定 Sheet 不存在（场景 17）、会话混用（场景 19 / 20）、模板流读取失败（场景 22）、
 * 依赖缺失隔离加载（场景 12）、填充期与 finish 期 IO 失败包装（场景 6 / 13）、
 * 失败路径流不关闭与会话终止。
 */
public class TemplateExceptionTest {

    @Test
    public void template_nullArguments_exactMessagesWithoutCauseAndNoOutput() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        ExcelException templateInNull = assertThrows(ExcelException.class,
                () -> Excel.template(null, out, OrderRow.class));
        assertEquals("excel: template argument templateIn must not be null", templateInNull.getMessage());
        assertNull("参数错误不得携带 cause", templateInNull.getCause());
        assertEquals(0, out.size());

        ExcelException outNull = assertThrows(ExcelException.class,
                () -> Excel.template(new ByteArrayInputStream(template), null, OrderRow.class));
        assertEquals("excel: template argument out must not be null", outNull.getMessage());
        assertNull("参数错误不得携带 cause", outNull.getCause());

        ExcelException typeNull = assertThrows(ExcelException.class,
                () -> Excel.template(new ByteArrayInputStream(template), out, null));
        assertEquals("excel: template argument type must not be null", typeNull.getMessage());
        assertNull("参数错误不得携带 cause", typeNull.getCause());
        assertEquals("参数校验失败前不得写出字节", 0, out.size());
    }

    @Test
    public void fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final List<OrderRow> rows = Collections.singletonList(order("P-1", "1.5"));
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        ExcelException templateInNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(null, out, OrderRow.class, rows));
        assertEquals("excel: fillTemplate argument templateIn must not be null", templateInNull.getMessage());
        assertNull(templateInNull.getCause());
        assertEquals(0, out.size());

        ExcelException outNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), null, OrderRow.class, rows));
        assertEquals("excel: fillTemplate argument out must not be null", outNull.getMessage());
        assertNull(outNull.getCause());

        ExcelException typeNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, null, rows));
        assertEquals("excel: fillTemplate argument type must not be null", typeNull.getMessage());
        assertNull(typeNull.getCause());

        ExcelException rowsNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class, null));
        assertEquals("excel: fillTemplate argument rows must not be null", rowsNull.getMessage());
        assertNull(rowsNull.getCause());

        ExcelException rowsNullNamed = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class, "任意", null));
        assertEquals("excel: fillTemplate argument rows must not be null", rowsNullNamed.getMessage());
        assertNull(rowsNullNamed.getCause());

        ExcelException nullElement = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class,
                        Arrays.asList(rows.get(0), null, rows.get(0))));
        assertEquals("excel: fillTemplate argument rows must not contain null element at index 1",
                nullElement.getMessage());
        assertNull(nullElement.getCause());
        assertEquals("参数校验失败前不得写出字节", 0, out.size());
    }

    @Test
    public void fill_nullRowsOrNullElement_exactMessagesAndNoOutput() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        Excel session = Excel.template(new ByteArrayInputStream(template), out, OrderRow.class);

        ExcelException rowsNull = assertThrows(ExcelException.class, () -> session.fill(null));
        assertEquals("excel: fill argument rows must not be null", rowsNull.getMessage());
        assertNull(rowsNull.getCause());
        assertEquals(0, out.size());

        ExcelException nullElement = assertThrows(ExcelException.class,
                () -> session.fill(Arrays.asList(order("N-1", "2.5"), null, order("N-2", "3.5"))));
        assertEquals("excel: fill argument rows must not contain null element at index 1",
                nullElement.getMessage());
        assertNull(nullElement.getCause());
        assertEquals("列表中的 null 元素不得被静默跳过或写出字节", 0, out.size());
    }

    @Test
    public void template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession() {
        final byte[] template = SampleFactory.template(Arrays.asList(
                SampleFactory.cells("orderNo", "attributes"),
                SampleFactory.cells("{.orderNo}", "{.attributes}")));
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        Excel session = Excel.template(new ByteArrayInputStream(template), out, UnsupportedTemplateRow.class);
        final UnsupportedTemplateRow row = new UnsupportedTemplateRow();
        row.orderNo = "U-1";
        row.attributes = Collections.singletonMap("k", "v");

        ExcelException ex = assertThrows(ExcelException.class, () -> session.fill(Collections.singletonList(row)));
        assertEquals("excel: unsupported field type java.util.Map on field attributes", ex.getMessage());
        assertNull("参数类异常不得携带 cause", ex.getCause());
        assertEquals(0, out.size());

        ExcelException afterFailure = assertThrows(ExcelException.class,
                () -> session.fill(Collections.singletonList(row)));
        assertEquals("excel: template session already finished, create a new template session",
                afterFailure.getMessage());
        session.finish();
        assertEquals("填充失败终止后 finish 不得再写出数据", 0, out.size());

        ByteArrayOutputStream utilOut = new ByteArrayOutputStream();
        ExcelException kitEx = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), utilOut,
                        UnsupportedTemplateRow.class, Collections.singletonList(row)));
        assertEquals("excel: unsupported field type java.util.Map on field attributes", kitEx.getMessage());
        assertEquals(0, utilOut.size());
    }

    @Test
    public void template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelException ex = assertThrows(ExcelException.class,
                () -> Excel.template(new ByteArrayInputStream(template), out, DupIndexTemplateRow.class));
        assertEquals("excel: duplicated column index 0 on fields alpha and beta", ex.getMessage());
        assertNull("参数类异常不得携带 cause", ex.getCause());
        assertEquals(0, out.size());

        ByteArrayOutputStream utilOut = new ByteArrayOutputStream();
        ExcelException kitEx = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), utilOut, DupIndexTemplateRow.class,
                        Collections.singletonList(new DupIndexTemplateRow())));
        assertEquals("excel: duplicated column index 0 on fields alpha and beta", kitEx.getMessage());
        assertEquals(0, utilOut.size());
    }

    @Test
    public void template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen() {
        final byte[] xlsTemplate = SampleFactory.xlsTemplate(orderTemplate());
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = new ByteArrayInputStream(xlsTemplate) {
            @Override
            public void close() {
                inClosed[0] = true;
            }
        };
        final ByteArrayOutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                outClosed[0] = true;
            }
        };
        ExcelException ex = assertThrows(ExcelException.class,
                () -> Excel.template(in, out, OrderRow.class));
        assertInvalidTemplate(ex, "OLE2NotOfficeXmlFileException");
        assertEquals("模板无效时不得向输出流写出任何字节", 0, out.size());
        assertFalse("模板失败不得关闭模板流", inClosed[0]);
        assertFalse("模板失败不得关闭输出流", outClosed[0]);

        final boolean[] utilInClosed = {false};
        final boolean[] utilOutClosed = {false};
        InputStream utilIn = new ByteArrayInputStream(xlsTemplate) {
            @Override
            public void close() {
                utilInClosed[0] = true;
            }
        };
        final ByteArrayOutputStream utilOut = new ByteArrayOutputStream() {
            @Override
            public void close() {
                utilOutClosed[0] = true;
            }
        };
        ExcelException kitEx = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(utilIn, utilOut, OrderRow.class,
                        Collections.singletonList(order("X-2", "2.5"))));
        assertInvalidTemplate(kitEx, "OLE2NotOfficeXmlFileException");
        assertEquals("一次模板入口失败不得向输出流写出任何字节", 0, utilOut.size());
        assertFalse("一次模板入口失败不得关闭模板流", utilInClosed[0]);
        assertFalse("一次模板入口失败不得关闭输出流", utilOutClosed[0]);
    }

    @Test
    public void template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen() {
        assertTemplateRejectedWithoutOutput("not an excel".getBytes(StandardCharsets.UTF_8),
                "NotOfficeXmlFileException");
    }

    @Test
    public void template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen() {
        assertTemplateRejectedWithoutOutput(new byte[0], "EmptyFileException");
    }

    @Test
    public void template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final byte[] truncated = Arrays.copyOf(template, template.length / 2);
        assertTrue("截断样本须仍以 ZIP 本地头起始", truncated.length >= 4
                && truncated[0] == 0x50 && truncated[1] == 0x4B);
        assertTemplateRejectedWithoutOutput(truncated, "IOException");
    }

    @Test
    public void template_truncatedXls_throwsScene16WithOle2CauseAndStreamsOpen() {
        final byte[] xlsTemplate = SampleFactory.xlsTemplate(orderTemplate());
        final byte[] truncated = Arrays.copyOf(xlsTemplate, xlsTemplate.length / 2);
        assertTrue("截断样本须仍以 OLE2 头起始", truncated.length >= 4
                && (truncated[0] & 0xFF) == 0xD0 && (truncated[1] & 0xFF) == 0xCF
                && (truncated[2] & 0xFF) == 0x11 && (truncated[3] & 0xFF) == 0xE0);
        assertTemplateRejectedWithoutOutput(truncated, "OLE2NotOfficeXmlFileException");
    }

    @Test
    public void template_validationFailure_doesNotCloseStreams() {
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = new ByteArrayInputStream("not an excel".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() {
                inClosed[0] = true;
            }
        };
        OutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                outClosed[0] = true;
            }
        };
        assertThrows(ExcelException.class, () -> Excel.template(in, out, OrderRow.class));
        assertFalse("模板校验失败不得关闭模板流", inClosed[0]);
        assertFalse("模板校验失败不得关闭输出流", outClosed[0]);
    }

    @Test
    public void template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput() throws Exception {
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
            Class<?> excel = Class.forName("cn.hg.aifei.excel.Excel", true, isolated);
            Method template = excel.getMethod("template", InputStream.class, OutputStream.class, Class.class);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            InvocationTargetException ite = assertThrows(InvocationTargetException.class,
                    () -> template.invoke(null, new ByteArrayInputStream(new byte[0]), out, OrderRow.class));
            assertMissingDependencyException(ite.getCause());
            assertEquals("依赖缺失时不得向输出流写出字节", 0, out.size());

            Class<?> kit = Class.forName("cn.hg.aifei.excel.ExcelWriteUtil", true, isolated);
            Method fillTemplate = kit.getMethod("fillTemplate", InputStream.class, OutputStream.class,
                    Class.class, List.class);
            ByteArrayOutputStream utilOut = new ByteArrayOutputStream();
            InvocationTargetException kitIte = assertThrows(InvocationTargetException.class,
                    () -> fillTemplate.invoke(null, new ByteArrayInputStream(new byte[0]), utilOut,
                            OrderRow.class, Collections.singletonList(order("D-1", "1.5"))));
            assertMissingDependencyException(kitIte.getCause());
            assertEquals("依赖缺失时不得向输出流写出字节", 0, utilOut.size());
        } finally {
            isolated.close();
        }
    }

    @Test
    public void template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = new ByteArrayInputStream(template) {
            @Override
            public void close() {
                inClosed[0] = true;
            }
        };
        OutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                outClosed[0] = true;
            }
        };
        Excel session = Excel.template(in, out, DoubleTemplateRow.class);
        DoubleTemplateRow bad = new DoubleTemplateRow();
        bad.orderNo = "W-1";
        bad.amount = Double.NaN;

        ExcelException ex = assertThrows(ExcelException.class, () -> session.fill(Collections.singletonList(bad)));
        assertTrue(ex.getMessage(), ex.getMessage().startsWith("excel: io error during write, cause: "));
        assertTrue("消息须包含填充期原始异常信息", ex.getMessage().contains("NaN"));
        assertNotNull("填充期运行时异常须保留 cause", ex.getCause());
        assertEquals("填充失败不得向输出流写字节", 0, ((ByteArrayOutputStream) out).size());

        ExcelException afterFailure = assertThrows(ExcelException.class,
                () -> session.fill(Collections.singletonList(bad)));
        assertEquals("excel: template session already finished, create a new template session",
                afterFailure.getMessage());
        session.finish();
        assertEquals("终止后 finish 不得写出数据", 0, ((ByteArrayOutputStream) out).size());
        assertFalse("填充失败路径不得关闭模板流", inClosed[0]);
        assertFalse("填充失败路径不得关闭输出流", outClosed[0]);
    }

    @Test
    public void template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = new ByteArrayInputStream(template) {
            @Override
            public void close() {
                inClosed[0] = true;
            }
        };
        OutputStream out = new OutputStream() {
            private final ByteArrayOutputStream delegate = new ByteArrayOutputStream();

            @Override
            public void write(int b) {
                delegate.write(b);
            }

            @Override
            public void write(byte[] b, int off, int len) {
                delegate.write(b, off, len);
            }

            @Override
            public void flush() throws IOException {
                throw new IOException("flush failed");
            }

            @Override
            public void close() {
                outClosed[0] = true;
            }
        };
        Excel session = Excel.template(in, out, OrderRow.class);
        session.fill(Collections.singletonList(order("IO-1", "9.5")));

        ExcelException ex = assertThrows(ExcelException.class, session::finish);
        assertTrue(ex.getMessage(), ex.getMessage().startsWith("excel: io error during finish, cause: "));
        assertNotNull("finish 期 IO 失败须保留 cause", ex.getCause());
        assertTrue("cause 链须保留原始 IOException", hasCauseMessage(ex, "flush failed"));
        assertFalse("finish 失败不得关闭模板流", inClosed[0]);
        assertFalse("finish 失败不得关闭输出流", outClosed[0]);

        session.finish();
        assertFalse("失败后再次 finish 不得重试写出或关闭流", outClosed[0]);
    }

    @Test
    public void template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause() {
        final byte[] template = SampleFactory.template(orderTemplate());
        OutputStream out = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("disk full");
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                throw new IOException("disk full");
            }
        };
        Excel session = Excel.template(new ByteArrayInputStream(template), out, OrderRow.class);
        session.fill(Collections.singletonList(order("IO-2", "1.5")));

        ExcelException ex = assertThrows(ExcelException.class, session::finish);
        assertTrue(ex.getMessage(), ex.getMessage().startsWith("excel: io error during finish, cause: "));
        assertNotNull("finish 期写出失败须保留 cause", ex.getCause());
        Throwable root = ex.getCause();
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        assertTrue("最内层 cause 须为 IOException", root instanceof IOException);
    }

    @Test
    public void template_sheetNotFound_throwsScene17MessageAndZeroOutput() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelException ex = assertThrows(ExcelException.class,
                () -> Excel.template(new ByteArrayInputStream(template), out, OrderRow.class, "不存在"));
        assertEquals("excel: template sheet \"不存在\" not found", ex.getMessage());
        assertNull("参数类异常不得携带 cause", ex.getCause());
        assertEquals(0, out.size());

        ByteArrayOutputStream utilOut = new ByteArrayOutputStream();
        ExcelException kitEx = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), utilOut, OrderRow.class, "不存在",
                        Collections.singletonList(order("S-1", "1.5"))));
        assertEquals("excel: template sheet \"不存在\" not found", kitEx.getMessage());
        assertEquals(0, utilOut.size());
    }

    @Test
    public void sessionTypeMixUp_throwsScene19AndScene20WithZeroOutput() {
        final ByteArrayOutputStream writerOut = new ByteArrayOutputStream();
        Excel writer = Excel.writer(writerOut, OrderRow.class);
        assertEquals("创建 writer 会话不写字节", 0, writerOut.size());
        ExcelException fillOnWriter = assertThrows(ExcelException.class,
                () -> writer.fill(Collections.singletonList(order("M-1", "1.5"))));
        assertEquals("excel: fill requires a template session created by Excel.template(...)",
                fillOnWriter.getMessage());
        assertNull(fillOnWriter.getCause());
        assertEquals(0, writerOut.size());

        final byte[] template = SampleFactory.template(orderTemplate());
        final ByteArrayOutputStream templateOut = new ByteArrayOutputStream();
        Excel templateSession = Excel.template(new ByteArrayInputStream(template), templateOut, OrderRow.class);
        ExcelException writeOnTemplate = assertThrows(ExcelException.class,
                () -> templateSession.write(Collections.singletonList(order("M-2", "2.5"))));
        assertEquals("excel: write requires a writer session created by Excel.writer(...)",
                writeOnTemplate.getMessage());
        assertNull(writeOnTemplate.getCause());
        assertEquals(0, templateOut.size());
    }

    @Test
    public void templateReadIoFailure_wrappedAsScene22WithCauseAndStreamsOpen() {
        final IOException failure = new IOException("template input broken");
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw failure;
            }

            @Override
            public void close() {
                inClosed[0] = true;
            }
        };
        OutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                outClosed[0] = true;
            }
        };
        ExcelException ex = assertThrows(ExcelException.class,
                () -> Excel.template(in, out, OrderRow.class));
        assertEquals("excel: io error during template read, cause: template input broken", ex.getMessage());
        assertSame("cause 须为模板流读取的原始 IO 异常", failure, ex.getCause());
        assertEquals(0, ((ByteArrayOutputStream) out).size());
        assertFalse("模板读取失败不得关闭模板流", inClosed[0]);
        assertFalse("模板读取失败不得关闭输出流", outClosed[0]);
    }

    // ---------------------------------------------------------------- 测试工具与模型

    private static List<List<Object>> orderTemplate() {
        return Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("{.orderNo}", "{.amount}"));
    }

    private static OrderRow order(String orderNo, String amount) {
        return new OrderRow(orderNo, new BigDecimal(amount));
    }

    private static void assertMissingDependencyException(Throwable cause) {
        assertEquals("cn.hg.aifei.excel.ExcelException", cause.getClass().getName());
        assertFalse("缺依赖不得抛裸 NoClassDefFoundError", cause instanceof NoClassDefFoundError);
        assertEquals("excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies",
                cause.getMessage());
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

    private static void assertTemplateRejectedWithoutOutput(byte[] templateBytes, String expectedInnermostType) {
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = new ByteArrayInputStream(templateBytes) {
            @Override
            public void close() {
                inClosed[0] = true;
            }
        };
        final ByteArrayOutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                outClosed[0] = true;
            }
        };
        ExcelException ex = assertThrows(ExcelException.class,
                () -> Excel.template(in, out, OrderRow.class));
        assertInvalidTemplate(ex, expectedInnermostType);
        assertEquals("模板无效时不得向输出流写出任何字节", 0, out.size());
        assertFalse("模板失败不得关闭模板流", inClosed[0]);
        assertFalse("模板失败不得关闭输出流", outClosed[0]);
    }

    private static boolean hasCauseMessage(Throwable error, String message) {
        Throwable current = error.getCause();
        while (current != null) {
            if (message.equals(current.getMessage())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    public static class UnsupportedTemplateRow {
        public String orderNo;
        public Map<String, String> attributes;
    }

    public static class DupIndexTemplateRow {
        @ExcelColumn(index = 0)
        public String alpha;

        @ExcelColumn(index = 0)
        public String beta;
    }

    public static class DoubleTemplateRow {
        public String orderNo;
        public double amount;
    }
}
