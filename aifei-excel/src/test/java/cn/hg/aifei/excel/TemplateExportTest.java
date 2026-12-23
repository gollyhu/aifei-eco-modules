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
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 模板导出集成测试：
 * 列表填充闭环、同会话多批追加、空列表合法、占位符按字段名原样匹配与排除字段、
 * 默认产出 .xlsx（PK 起始，由内核决定）、成功路径不关闭流、会话创建不写字节与收尾幂等、页脚下推、
 * LocalTime 填充往返、未填充直接 finish 原样输出模板、fillTemplate 一次入口等价；
 * 真实 .xls 模板在创建会话阶段按模板无效失败（场景 14，保留最内层 cause，不写出字节、不关闭流）。
 */
public class TemplateExportTest {

    @Test
    public void template_fillList_outputsXlsxAndRoundTripsWithStaticHeader() {
        byte[] template = SampleFactory.template(orderTemplate());
        List<OrderRow> rows = Arrays.asList(
                order("O-1001", "12.5"),
                order("O-1002", "20.25"),
                order("O-1003", "7.75"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class);
        session.fill(rows);
        session.finish();

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        List<OrderRow> back = ExcelUtil.readAll(new ByteArrayInputStream(bytes), OrderRow.class);
        assertEquals(3, back.size());
        for (int i = 0; i < rows.size(); i++) {
            assertEquals(rows.get(i).getOrderNo(), back.get(i).getOrderNo());
            assertAmountEquals(rows.get(i).getAmount(), back.get(i).getAmount());
        }
        List<List<String>> raw = SampleFactory.rawRows(bytes);
        assertEquals("首行静态表头须保留", Arrays.asList("orderNo", "amount"), raw.get(0));
    }

    @Test
    public void template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea() {
        byte[] template = SampleFactory.template(orderTemplate());
        List<OrderRow> batch1 = Arrays.asList(order("M-1", "1.5"), order("M-2", "2.5"));
        List<OrderRow> batch2 = Arrays.asList(order("M-3", "3.5"), order("M-4", "4.5"), order("M-5", "5.5"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class);
        session.fill(batch1);
        session.fill(batch2);
        session.finish();

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        List<OrderRow> back = ExcelUtil.readAll(new ByteArrayInputStream(bytes), OrderRow.class);
        assertEquals(5, back.size());
        List<OrderRow> expected = new ArrayList<OrderRow>(batch1);
        expected.addAll(batch2);
        for (int i = 0; i < expected.size(); i++) {
            assertEquals("第 " + i + " 行顺序须为批 1 后接批 2", expected.get(i).getOrderNo(), back.get(i).getOrderNo());
            assertAmountEquals(expected.get(i).getAmount(), back.get(i).getAmount());
        }
        List<List<String>> raw = SampleFactory.rawRows(bytes);
        assertEquals("表头与静态区不重复：表头 1 行 + 数据 5 行", 6, raw.size());
        assertEquals(Arrays.asList("orderNo", "amount"), raw.get(0));
        assertEquals("M-1", raw.get(1).get(0));
        assertEquals("M-5", raw.get(5).get(0));
    }

    @Test
    public void template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent() {
        byte[] template = SampleFactory.template(orderTemplate());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class);
        session.fill(new ArrayList<OrderRow>());
        session.finish();

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        List<OrderRow> back = ExcelUtil.readAll(new ByteArrayInputStream(bytes), OrderRow.class);
        assertEquals("空列表填充读回 0 数据行", 0, back.size());
        List<List<String>> raw = SampleFactory.rawRows(bytes);
        assertFalse("输出须保留静态内容", raw.isEmpty());
        assertEquals("静态表头须保留", Arrays.asList("orderNo", "amount"), raw.get(0));
        assertFalse("占位符字面量不得残留", containsText(raw, "{.orderNo}"));
        assertFalse("占位符字面量不得残留", containsText(raw, "{.amount}"));
    }

    @Test
    public void template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank() {
        List<List<Object>> templateRows = Arrays.asList(
                SampleFactory.cells("客户名", "orderNo", "amount"),
                SampleFactory.cells("{.customerName}", "{.orderNo}", "{.amount}"));
        byte[] template = SampleFactory.template(templateRows);

        CustomerRow first = new CustomerRow();
        first.customerName = "客户甲";
        first.orderNo = "T-1";
        first.amount = new BigDecimal("5.5");
        first.internalSecret = "IGNORE_SENTINEL";
        first.transientSecret = "TRANSIENT_SENTINEL";
        CustomerRow second = new CustomerRow();
        second.customerName = "客户乙";
        second.orderNo = "T-2";
        second.amount = null;
        second.internalSecret = "IGNORE_SENTINEL";
        second.transientSecret = "TRANSIENT_SENTINEL";

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, CustomerRow.class);
        session.fill(Arrays.asList(first, second));
        session.finish();

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        List<CustomerRow> back = ExcelUtil.readAll(new ByteArrayInputStream(bytes), CustomerRow.class);
        assertEquals(2, back.size());
        assertEquals("客户甲", back.get(0).customerName);
        assertEquals("T-1", back.get(0).orderNo);
        assertAmountEquals(first.amount, back.get(0).amount);
        assertEquals("客户乙", back.get(1).customerName);
        assertEquals("T-2", back.get(1).orderNo);
        assertNull("字段值为 null 的单元格须留空", back.get(1).amount);

        List<List<String>> raw = SampleFactory.rawRows(bytes);
        assertFalse("被忽略字段哨兵不得出现在输出", containsText(raw, "IGNORE_SENTINEL"));
        assertFalse("static 字段哨兵不得出现在输出", containsText(raw, "STATIC_SENTINEL"));
        assertFalse("transient 字段哨兵不得出现在输出", containsText(raw, "TRANSIENT_SENTINEL"));
        assertEquals("静态表头首列使用 @ExcelColumn.value", "客户名", raw.get(0).get(0));
    }

    @Test
    public void template_namedSheet_outputsPkAndRoundTrips() {
        byte[] template = SampleFactory.template(orderTemplate(), "订单");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class, "订单");
        session.fill(Collections.singletonList(order("S-1", "3.5")));
        session.finish();

        assertPkHeader(out.toByteArray());
        List<OrderRow> back = ExcelUtil.readAll(new ByteArrayInputStream(out.toByteArray()), OrderRow.class);
        assertEquals(1, back.size());
        assertEquals("S-1", back.get(0).getOrderNo());
        assertAmountEquals(new BigDecimal("3.5"), back.get(0).getAmount());
    }

    @Test
    public void template_successPath_doesNotCloseTemplateOrOutputStreams() {
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        byte[] template = SampleFactory.template(orderTemplate());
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
        ExcelSession session = ExcelUtil.template(in, out, OrderRow.class);
        session.fill(Collections.singletonList(order("C-1", "8.5")));
        session.finish();

        assertFalse("模板输入流不得被关闭", inClosed[0]);
        assertFalse("输出流不得被关闭", outClosed[0]);
    }

    @Test
    public void template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected() {
        byte[] template = SampleFactory.template(orderTemplate());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class);
        assertEquals("创建模板会话不得写出任何字节", 0, out.size());

        session.fill(Collections.singletonList(order("I-1", "6.5")));
        session.finish();
        byte[] finished = out.toByteArray();
        assertPkHeader(finished);

        session.finish();
        session.close();
        assertArrayEquals("重复 finish / close 不得追加字节", finished, out.toByteArray());

        ExcelException ex = assertThrows(ExcelException.class,
                () -> session.fill(Collections.singletonList(order("I-2", "7.5"))));
        assertEquals("excel: template session already finished, create a new template session", ex.getMessage());
        assertEquals(1, ExcelUtil.readAll(new ByteArrayInputStream(out.toByteArray()), OrderRow.class).size());
    }

    @Test
    public void fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen() {
        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        byte[] template = SampleFactory.template(orderTemplate());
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
        List<OrderRow> rows = Arrays.asList(order("K-1", "2.5"), order("K-2", "4.5"));
        ExcelUtil.fillTemplate(in, out, OrderRow.class, rows);

        byte[] bytes = ((ByteArrayOutputStream) out).toByteArray();
        assertPkHeader(bytes);
        List<OrderRow> back = ExcelUtil.readAll(new ByteArrayInputStream(bytes), OrderRow.class);
        assertEquals(2, back.size());
        assertEquals("K-1", back.get(0).getOrderNo());
        assertEquals("K-2", back.get(1).getOrderNo());
        assertAmountEquals(rows.get(1).getAmount(), back.get(1).getAmount());
        assertFalse("fillTemplate 不得关闭模板流", inClosed[0]);
        assertFalse("fillTemplate 不得关闭输出流", outClosed[0]);

        ByteArrayOutputStream namedOut = new ByteArrayOutputStream();
        byte[] namedTemplate = SampleFactory.template(orderTemplate(), "导出页");
        ExcelUtil.fillTemplate(new ByteArrayInputStream(namedTemplate), namedOut, OrderRow.class, "导出页", rows);
        assertPkHeader(namedOut.toByteArray());
        assertEquals(2,
                ExcelUtil.readAll(new ByteArrayInputStream(namedOut.toByteArray()), OrderRow.class).size());
    }

    @Test
    public void template_footerRow_pushedDownAcrossBatches() {
        List<List<Object>> templateRows = Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("{.orderNo}", "{.amount}"),
                SampleFactory.cells("TOTAL", "999"));
        byte[] template = SampleFactory.template(templateRows);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class);
        session.fill(Arrays.asList(order("F-1", "1.5"), order("F-2", "2.5")));
        session.fill(Collections.singletonList(order("F-3", "3.5")));
        session.finish();

        assertPkHeader(out.toByteArray());
        List<List<String>> raw = SampleFactory.rawRows(out.toByteArray());
        assertEquals("表头 + 数据 3 行 + 页脚 1 行", 5, raw.size());
        assertEquals("F-1", raw.get(1).get(0));
        assertEquals("F-2", raw.get(2).get(0));
        assertEquals("F-3", raw.get(3).get(0));
        assertEquals("页脚须保留在末行首列", "TOTAL", raw.get(4).get(0));
        assertEquals("页脚须保留在末行次列", "999", raw.get(4).get(1));
    }

    @Test
    public void template_localTimeField_fillRoundTrips() {
        List<List<Object>> templateRows = Arrays.asList(
                SampleFactory.cells("orderNo", "time"),
                SampleFactory.cells("{.orderNo}", "{.time}"));
        byte[] template = SampleFactory.template(templateRows);
        TimedTemplateRow row = new TimedTemplateRow();
        row.orderNo = "LT-1";
        row.time = LocalTime.of(14, 5, 30);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, TimedTemplateRow.class);
        session.fill(Collections.singletonList(row));
        session.finish();

        assertPkHeader(out.toByteArray());
        List<TimedTemplateRow> back = ExcelUtil.readAll(new ByteArrayInputStream(out.toByteArray()),
                TimedTemplateRow.class);
        assertEquals(1, back.size());
        assertEquals("LT-1", back.get(0).orderNo);
        assertEquals(LocalTime.of(14, 5, 30), back.get(0).time);
    }

    @Test
    public void template_finishWithoutFill_outputsTemplateVerbatim() {
        byte[] template = SampleFactory.template(orderTemplate());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelSession session = ExcelUtil.template(new ByteArrayInputStream(template), out, OrderRow.class);
        session.finish();

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        List<List<String>> raw = SampleFactory.rawRows(bytes);
        assertEquals("未填充直接 finish 输出与模板行内容一致", SampleFactory.rawRows(template), raw);
        assertTrue("占位符字面量须保留", containsText(raw, "{.orderNo}"));
        assertTrue("占位符字面量须保留", containsText(raw, "{.amount}"));
    }

    @Test
    public void template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen() {
        byte[] xlsTemplate = SampleFactory.xlsTemplate(orderTemplate());
        assertOle2Header(xlsTemplate);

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
        ExcelException templateEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.template(in, out, OrderRow.class));
        assertInvalidTemplateException(templateEx, "OLE2NotOfficeXmlFileException");
        assertEquals("模板创建会话失败不得写出字节", 0, out.size());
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
                () -> ExcelUtil.fillTemplate(utilIn, utilOut, OrderRow.class,
                        Collections.singletonList(order("X-1", "1.5"))));
        assertInvalidTemplateException(kitEx, "OLE2NotOfficeXmlFileException");
        assertEquals("fillTemplate 失败不得写出字节", 0, utilOut.size());
        assertFalse("模板失败不得关闭模板流", utilInClosed[0]);
        assertFalse("模板失败不得关闭输出流", utilOutClosed[0]);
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

    private static void assertAmountEquals(BigDecimal expected, BigDecimal actual) {
        if (expected == null) {
            assertNull("金额应为 null", actual);
            return;
        }
        assertTrue("金额应非 null", actual != null);
        assertEquals("金额数值须一致", 0, expected.compareTo(actual));
    }

    private static void assertPkHeader(byte[] bytes) {
        assertTrue("输出须为 xlsx 字节", bytes.length >= 4);
        assertEquals("PK 本地文件头第 1 字节", 0x50, bytes[0] & 0xFF);
        assertEquals("PK 本地文件头第 2 字节", 0x4B, bytes[1] & 0xFF);
        assertEquals("PK 本地文件头第 3 字节", 0x03, bytes[2] & 0xFF);
        assertEquals("PK 本地文件头第 4 字节", 0x04, bytes[3] & 0xFF);
    }

    private static void assertOle2Header(byte[] bytes) {
        assertTrue("xls 模板须为非空 OLE2 字节", bytes.length >= 4);
        assertEquals("OLE2 头第 1 字节", 0xD0, bytes[0] & 0xFF);
        assertEquals("OLE2 头第 2 字节", 0xCF, bytes[1] & 0xFF);
        assertEquals("OLE2 头第 3 字节", 0x11, bytes[2] & 0xFF);
        assertEquals("OLE2 头第 4 字节", 0xE0, bytes[3] & 0xFF);
    }

    private static void assertInvalidTemplateException(ExcelException ex, String expectedInnermostType) {
        assertNotNull("模板无效须保留最内层 cause", ex.getCause());
        assertNull("cause 须为最内层原始异常", ex.getCause().getCause());
        assertEquals("模板无效消息须逐字包含最内层原因",
                "excel: template is not a valid excel file, cause: " + ex.getCause().getMessage(),
                ex.getMessage());
        assertEquals("最内层 cause 类型不符", expectedInnermostType,
                ex.getCause().getClass().getSimpleName());
        assertFalse("消息不得含 .xlsx 格式限定", ex.getMessage().contains(".xlsx"));
    }

    private static boolean containsText(List<List<String>> rows, String text) {
        for (List<String> row : rows) {
            for (String cell : row) {
                if (cell != null && cell.contains(text)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static class CustomerRow {
        public String orderNo;
        public BigDecimal amount;

        @ExcelColumn(value = "客户名", index = 0)
        public String customerName;

        @ExcelIgnore
        public String internalSecret;

        public static String STATIC_SECRET = "STATIC_SENTINEL";
        public transient String transientSecret;
    }

    public static class TimedTemplateRow {
        public String orderNo;
        public LocalTime time;
    }
}
