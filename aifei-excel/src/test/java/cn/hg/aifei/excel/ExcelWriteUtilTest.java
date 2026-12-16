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
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 一次性写与模板一次填充工具类测试：
 * write 两个重载读回一致、指定 Sheet 生效、null / 空 rows 仅写表头、不关闭输出流、
 * null 参数逐字消息（out / type 校验顺序）；fillTemplate 两个重载闭环、空列表合法、
 * null 参数与 null 元素逐字消息、模板流与输出流不关闭。
 */
public class ExcelWriteUtilTest {

    @Test
    public void write_defaultSheet_outputsXlsxAndRoundTrips() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<UserRow> rows = Arrays.asList(
                new UserRow("a", 10, 1.5D, "x"),
                new UserRow("b", 20, 2.5D, "x"),
                new UserRow("c", 30, 3.5D, "x"));
        ExcelWriteUtil.write(out, UserRow.class, rows);

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        List<UserRow> back = ExcelReadUtil.readAll(new ByteArrayInputStream(bytes), UserRow.class);
        assertEquals(3, back.size());
        for (int i = 0; i < rows.size(); i++) {
            assertEquals(rows.get(i).getName(), back.get(i).getName());
            assertEquals(rows.get(i).getAge(), back.get(i).getAge());
            assertEquals(rows.get(i).getScore(), back.get(i).getScore(), 0.0001D);
            assertNull("被忽略字段不得读回", back.get(i).getInternalNote());
        }
    }

    @Test
    public void write_withSheetName_outputsNamedSheetAndRoundTrips() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<UserRow> rows = Arrays.asList(
                new UserRow("a", 10, 1.5D, "x"),
                new UserRow("b", 20, 2.5D, "x"));
        ExcelWriteUtil.write(out, UserRow.class, "订单", rows);

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        String workbook = workbookXml(bytes);
        assertTrue("Sheet 名须写入工作簿: " + workbook, workbook.contains("name=\"订单\""));
        List<UserRow> back = ExcelReadUtil.readAll(new ByteArrayInputStream(bytes), UserRow.class);
        assertEquals(2, back.size());
        assertEquals("a", back.get(0).getName());
        assertEquals("b", back.get(1).getName());
        assertEquals(20, back.get(1).getAge());
    }

    @Test
    public void write_nullOrEmptyRows_writesHeaderOnlyWithoutError() {
        assertHeaderOnlyWrite(null, false);
        assertHeaderOnlyWrite(new ArrayList<UserRow>(), false);
        assertHeaderOnlyWrite(null, true);
        assertHeaderOnlyWrite(new ArrayList<UserRow>(), true);
    }

    @Test
    public void write_doesNotCloseOutputStream() {
        final boolean[] closed = {false};
        OutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                closed[0] = true;
            }
        };
        ExcelWriteUtil.write(out, UserRow.class, Arrays.asList(new UserRow("a", 1, 1D, "x")));
        assertFalse("三参 write 不得关闭输出流", closed[0]);

        final boolean[] namedClosed = {false};
        OutputStream namedOut = new ByteArrayOutputStream() {
            @Override
            public void close() {
                namedClosed[0] = true;
            }
        };
        ExcelWriteUtil.write(namedOut, UserRow.class, "DemoSheet", Arrays.asList(new UserRow("b", 2, 2D, "x")));
        assertFalse("四参 write 不得关闭输出流", namedClosed[0]);
    }

    @Test
    public void write_nullArguments_exactMessagesAndNoOutput() {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final List<UserRow> rows = new ArrayList<UserRow>();

        ExcelException outNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.write(null, UserRow.class, rows));
        assertEquals("excel: write argument out must not be null", outNull.getMessage());
        assertNull("参数错误不得携带 cause", outNull.getCause());

        ExcelException typeNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.write(out, null, rows));
        assertEquals("excel: write argument type must not be null", typeNull.getMessage());
        assertNull("参数错误不得携带 cause", typeNull.getCause());

        ExcelException namedOutNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.write(null, UserRow.class, "DemoSheet", rows));
        assertEquals("excel: write argument out must not be null", namedOutNull.getMessage());
        assertNull("参数错误不得携带 cause", namedOutNull.getCause());

        ExcelException namedTypeNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.write(out, null, "DemoSheet", rows));
        assertEquals("excel: write argument type must not be null", namedTypeNull.getMessage());
        assertNull("参数错误不得携带 cause", namedTypeNull.getCause());

        ExcelException outFirst = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.write(null, null, rows));
        assertEquals("校验顺序须为先 out 后 type",
                "excel: write argument out must not be null", outFirst.getMessage());
        assertEquals("参数校验失败前不得写出字节", 0, out.size());
    }

    @Test
    public void fillTemplate_bothOverloads_roundTripAndKeepStreamsOpen() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final List<OrderRow> rows = Arrays.asList(order("K-1", "2.5"), order("K-2", "4.5"));

        final boolean[] inClosed = {false};
        final boolean[] outClosed = {false};
        InputStream in = tracked(template, inClosed);
        ByteArrayOutputStream out = trackedOut(outClosed);
        ExcelWriteUtil.fillTemplate(in, out, OrderRow.class, rows);

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        assertOrders(rows, ExcelReadUtil.readAll(new ByteArrayInputStream(bytes), OrderRow.class));
        assertEquals("静态表头须保留", Arrays.asList("orderNo", "amount"),
                SampleFactory.rawRows(bytes).get(0));
        assertFalse("fillTemplate 不得关闭模板流", inClosed[0]);
        assertFalse("fillTemplate 不得关闭输出流", outClosed[0]);

        final boolean[] namedInClosed = {false};
        final boolean[] namedOutClosed = {false};
        InputStream namedIn = tracked(SampleFactory.template(orderTemplate(), "导出页"), namedInClosed);
        ByteArrayOutputStream namedOut = trackedOut(namedOutClosed);
        ExcelWriteUtil.fillTemplate(namedIn, namedOut, OrderRow.class, "导出页", rows);

        byte[] namedBytes = namedOut.toByteArray();
        assertPkHeader(namedBytes);
        assertOrders(rows, ExcelReadUtil.readAll(new ByteArrayInputStream(namedBytes), OrderRow.class));
        assertFalse("指定 Sheet 的 fillTemplate 不得关闭模板流", namedInClosed[0]);
        assertFalse("指定 Sheet 的 fillTemplate 不得关闭输出流", namedOutClosed[0]);
    }

    @Test
    public void fillTemplate_emptyList_isValidAndKeepsStaticContent() {
        byte[] template = SampleFactory.template(orderTemplate());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class,
                new ArrayList<OrderRow>());

        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        assertEquals("空列表填充读回 0 数据行", 0,
                ExcelReadUtil.readAll(new ByteArrayInputStream(bytes), OrderRow.class).size());
        List<List<String>> raw = SampleFactory.rawRows(bytes);
        assertFalse("输出须保留静态内容", raw.isEmpty());
        assertEquals("静态表头须保留", Arrays.asList("orderNo", "amount"), raw.get(0));
        assertFalse("占位符字面量不得残留", containsText(raw, "{.orderNo}"));
        assertFalse("占位符字面量不得残留", containsText(raw, "{.amount}"));
    }

    @Test
    public void fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput() {
        final byte[] template = SampleFactory.template(orderTemplate());
        final List<OrderRow> rows = Collections.singletonList(order("P-1", "1.5"));
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        ExcelException templateInNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(null, out, OrderRow.class, rows));
        assertEquals("excel: fillTemplate argument templateIn must not be null", templateInNull.getMessage());
        assertNull("参数错误不得携带 cause", templateInNull.getCause());

        ExcelException outNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), null, OrderRow.class, rows));
        assertEquals("excel: fillTemplate argument out must not be null", outNull.getMessage());
        assertNull("参数错误不得携带 cause", outNull.getCause());

        ExcelException typeNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, null, rows));
        assertEquals("excel: fillTemplate argument type must not be null", typeNull.getMessage());
        assertNull("参数错误不得携带 cause", typeNull.getCause());

        ExcelException rowsNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class, null));
        assertEquals("excel: fillTemplate argument rows must not be null", rowsNull.getMessage());
        assertNull("参数错误不得携带 cause", rowsNull.getCause());

        ExcelException namedRowsNull = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class,
                        "任意", null));
        assertEquals("excel: fillTemplate argument rows must not be null", namedRowsNull.getMessage());
        assertNull("参数错误不得携带 cause", namedRowsNull.getCause());

        ExcelException nullElement = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class,
                        Arrays.asList(rows.get(0), null, rows.get(0))));
        assertEquals("excel: fillTemplate argument rows must not contain null element at index 1",
                nullElement.getMessage());
        assertNull("参数错误不得携带 cause", nullElement.getCause());

        ExcelException namedNullElement = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(new ByteArrayInputStream(template), out, OrderRow.class,
                        "任意", Arrays.asList((OrderRow) null)));
        assertEquals("excel: fillTemplate argument rows must not contain null element at index 0",
                namedNullElement.getMessage());
        assertNull("参数错误不得携带 cause", namedNullElement.getCause());

        ExcelException templateInFirst = assertThrows(ExcelException.class,
                () -> ExcelWriteUtil.fillTemplate(null, null, null, null));
        assertEquals("校验顺序须为先 templateIn 后其余入参",
                "excel: fillTemplate argument templateIn must not be null", templateInFirst.getMessage());
        assertEquals("参数校验失败前不得写出字节", 0, out.size());
    }

    // ---------------------------------------------------------------- 工具

    private static void assertHeaderOnlyWrite(List<UserRow> rows, boolean named) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (named) {
            ExcelWriteUtil.write(out, UserRow.class, "仅表头", rows);
        } else {
            ExcelWriteUtil.write(out, UserRow.class, rows);
        }
        byte[] bytes = out.toByteArray();
        assertPkHeader(bytes);
        assertEquals("null / 空 rows 仅写出表头", 0,
                ExcelReadUtil.readAll(new ByteArrayInputStream(bytes), UserRow.class).size());
    }

    private static List<List<Object>> orderTemplate() {
        return Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("{.orderNo}", "{.amount}"));
    }

    private static OrderRow order(String orderNo, String amount) {
        return new OrderRow(orderNo, new BigDecimal(amount));
    }

    private static void assertOrders(List<OrderRow> expected, List<OrderRow> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i).getOrderNo(), actual.get(i).getOrderNo());
            assertEquals(0, expected.get(i).getAmount().compareTo(actual.get(i).getAmount()));
        }
    }

    private static void assertPkHeader(byte[] bytes) {
        assertTrue("输出须为 xlsx 字节", bytes.length >= 4);
        assertEquals("PK 本地文件头第 1 字节", 0x50, bytes[0] & 0xFF);
        assertEquals("PK 本地文件头第 2 字节", 0x4B, bytes[1] & 0xFF);
        assertEquals("PK 本地文件头第 3 字节", 0x03, bytes[2] & 0xFF);
        assertEquals("PK 本地文件头第 4 字节", 0x04, bytes[3] & 0xFF);
    }

    private static String workbookXml(byte[] xlsx) throws Exception {
        ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(xlsx));
        try {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("xl/workbook.xml".equals(entry.getName())) {
                    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                    byte[] chunk = new byte[1024];
                    int read;
                    while ((read = zip.read(chunk)) > 0) {
                        buffer.write(chunk, 0, read);
                    }
                    return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
                }
            }
        } finally {
            zip.close();
        }
        return "";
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

    private static InputStream tracked(byte[] bytes, final boolean[] closed) {
        return new ByteArrayInputStream(bytes) {
            @Override
            public void close() {
                closed[0] = true;
            }
        };
    }

    private static ByteArrayOutputStream trackedOut(final boolean[] closed) {
        return new ByteArrayOutputStream() {
            @Override
            public void close() {
                closed[0] = true;
            }
        };
    }
}
