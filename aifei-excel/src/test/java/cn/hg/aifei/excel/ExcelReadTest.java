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
import java.lang.ref.WeakReference;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 流式读测试：
 * 分批回调（默认与自定义批大小、末批兜底、批次数/顺序/总量）、回调异常包装、IO 包装、
 * 前导读取失败包装、不关闭入参流、12000 行内存边界与批引用释放（弱引用可观测）；
 * 真实 .xls 经 ExcelUtil.readAll 与 ExcelUtil.read 两参 / 四参读回、非 mark 流可读 .xls / .xlsx；
 * 空内容与截断 .xls 按读 IO 失败包装并保留 cause。
 */
public class ExcelReadTest {

    @Test
    public void read_customBatchSize_deliversBatchesInOrderWithTail() {
        List<List<UserRow>> batches = new ArrayList<List<UserRow>>();
        ExcelUtil.read(new ByteArrayInputStream(userSheet(7)), UserRow.class, 3,
                batch -> batches.add(batch));

        assertEquals("7 行 / batchSize=3 应为 3 批", 3, batches.size());
        assertEquals(3, batches.get(0).size());
        assertEquals(3, batches.get(1).size());
        assertEquals("末批不足 3 应单独回调一次", 1, batches.get(2).size());
        int total = batches.get(0).size() + batches.get(1).size() + batches.get(2).size();
        assertEquals("总量须为 7", 7, total);
        assertEquals("批内顺序不得打乱", "u0", batches.get(0).get(0).getName());
        assertEquals("跨批顺序不得打乱", "u3", batches.get(1).get(0).getName());
        assertEquals("末批内容正确", "u6", batches.get(2).get(0).getName());
    }

    @Test
    public void read_defaultBatchSize_isOneThousand() {
        final List<Integer> sizes = new ArrayList<Integer>();
        ExcelUtil.read(new ByteArrayInputStream(userSheet(1005)), UserRow.class,
                batch -> sizes.add(Integer.valueOf(batch.size())));

        assertEquals("1005 行按默认 1000 应为 2 批", 2, sizes.size());
        assertEquals(Integer.valueOf(1000), sizes.get(0));
        assertEquals(Integer.valueOf(5), sizes.get(1));
    }

    @Test
    public void read_consumerThrows_wrappedWithCauseAndBatchIndex() {
        RuntimeException boom = new RuntimeException("boom");
        ExcelException ex = assertThrows(ExcelException.class,
                () -> ExcelUtil.read(new ByteArrayInputStream(userSheet(5)), UserRow.class, 2,
                        batch -> {
                            throw boom;
                        }));
        assertEquals("excel: batch consumer failed at batch 0, cause: boom", ex.getMessage());
        assertSame("cause 须为回调原异常", boom, ex.getCause());
    }

    @Test
    public void read_doesNotCloseInputStream() {
        final boolean[] closed = {false};
        InputStream tracked = trackingStream(userSheet(3), closed);
        ExcelUtil.read(tracked, UserRow.class, 2, batch -> {
        });
        assertFalse("读侧不得关闭调用方入参流", closed[0]);
    }

    @Test
    public void read_ioFailure_wrappedAsIoError() {
        InputStream broken = new ByteArrayInputStream(userSheet(3)) {
            @Override
            public synchronized int read(byte[] b, int off, int len) {
                throw new RuntimeException("simulated io failure");
            }

            @Override
            public synchronized int read() {
                throw new RuntimeException("simulated io failure");
            }
        };
        ExcelException ex = assertThrows(ExcelException.class,
                () -> ExcelUtil.read(broken, UserRow.class, 1, batch -> {
                }));
        assertTrue(ex.getMessage(), ex.getMessage().startsWith("excel: io error during read"));
        assertTrue("cause 须保留", ex.getCause() != null);
    }

    @Test
    public void read_prefixIoFailure_wrappedAsIoErrorWithCause() {
        final IOException failure = new IOException("prefix read broken");
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw failure;
            }
        };
        ExcelException ex = assertThrows(ExcelException.class,
                () -> ExcelUtil.read(broken, UserRow.class, 1, batch -> {
                }));
        assertEquals("excel: io error during read, cause: prefix read broken", ex.getMessage());
        assertSame("cause 须为前导读取的原始 IO 异常", failure, ex.getCause());
    }

    @Test
    public void read_xls_deliversRowsThroughAllThreeEntryPoints() {
        byte[] xls = SampleFactory.xls(xlsOrderSheet());
        assertXlsHeader(xls);

        final boolean[] readAllClosed = {false};
        List<OrderRow> all = ExcelUtil.readAll(trackingStream(xls, readAllClosed), OrderRow.class);
        assertEquals("readAll 须读回全部 5 行", 5, all.size());
        assertXlsOrders(all);
        assertFalse("readAll 读 .xls 不得关闭入参流", readAllClosed[0]);

        final boolean[] twoArgClosed = {false};
        final List<List<OrderRow>> twoArgBatches = new ArrayList<List<OrderRow>>();
        ExcelUtil.read(trackingStream(xls, twoArgClosed), OrderRow.class, batch -> twoArgBatches.add(batch));
        assertEquals("两参默认 batchSize=1000 时 5 行应为 1 批", 1, twoArgBatches.size());
        assertEquals(5, twoArgBatches.get(0).size());
        assertXlsOrders(twoArgBatches.get(0));
        assertFalse("两参 read 读 .xls 不得关闭入参流", twoArgClosed[0]);

        final boolean[] fourArgClosed = {false};
        final List<List<OrderRow>> fourArgBatches = new ArrayList<List<OrderRow>>();
        ExcelUtil.read(trackingStream(xls, fourArgClosed), OrderRow.class, 2, batch -> fourArgBatches.add(batch));
        assertEquals("四参 batchSize=2 时 5 行应为 3 批", 3, fourArgBatches.size());
        assertEquals(2, fourArgBatches.get(0).size());
        assertEquals(2, fourArgBatches.get(1).size());
        assertEquals("末批不足 2 应单独回调一次", 1, fourArgBatches.get(2).size());
        List<OrderRow> flattened = new ArrayList<OrderRow>();
        for (List<OrderRow> batch : fourArgBatches) {
            flattened.addAll(batch);
        }
        assertXlsOrders(flattened);
        assertFalse("四参 read 读 .xls 不得关闭入参流", fourArgClosed[0]);
    }

    @Test
    public void read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen() {
        byte[] xls = SampleFactory.xls(Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("X-1", "1.5"),
                SampleFactory.cells("X-2", "2.5")));

        NonMarkInputStream readAllIn = new NonMarkInputStream(xls);
        List<OrderRow> rows = ExcelUtil.readAll(readAllIn, OrderRow.class);
        assertEquals(2, rows.size());
        assertEquals("X-1", rows.get(0).getOrderNo());
        assertEquals(0, new BigDecimal("1.5").compareTo(rows.get(0).getAmount()));
        assertEquals("X-2", rows.get(1).getOrderNo());
        assertFalse("readAll 读非 mark .xls 流不得关闭入参流", readAllIn.closed);

        final List<String> readOrderNos = new ArrayList<String>();
        NonMarkInputStream readIn = new NonMarkInputStream(xls);
        ExcelUtil.read(readIn, OrderRow.class, 1, batch -> {
            for (OrderRow row : batch) {
                readOrderNos.add(row.getOrderNo());
            }
        });
        assertEquals(Arrays.asList("X-1", "X-2"), readOrderNos);
        assertFalse("read 读非 mark .xls 流不得关闭入参流", readIn.closed);
    }

    @Test
    public void read_nonMarkStream_xlsxBytes_readsThrough() {
        byte[] xlsx = SampleFactory.xlsx(Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("Y-1", "1.5"),
                SampleFactory.cells("Y-2", "2.5")));

        NonMarkInputStream readAllIn = new NonMarkInputStream(xlsx);
        List<OrderRow> rows = ExcelUtil.readAll(readAllIn, OrderRow.class);
        assertEquals(2, rows.size());
        assertEquals("Y-1", rows.get(0).getOrderNo());
        assertEquals(0, new BigDecimal("1.5").compareTo(rows.get(0).getAmount()));
        assertEquals("Y-2", rows.get(1).getOrderNo());
        assertFalse("readAll 读非 mark .xlsx 流不得关闭入参流", readAllIn.closed);

        final List<String> batchOrderNos = new ArrayList<String>();
        NonMarkInputStream readIn = new NonMarkInputStream(xlsx);
        ExcelUtil.read(readIn, OrderRow.class, 1, batch -> {
            for (OrderRow row : batch) {
                batchOrderNos.add(row.getOrderNo());
            }
        });
        assertEquals(Arrays.asList("Y-1", "Y-2"), batchOrderNos);
        assertFalse("read 读非 mark .xlsx 流不得关闭入参流", readIn.closed);
    }

    @Test
    public void read_emptyContent_wrappedAsIoErrorWithCause() {
        ExcelException readAllEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.readAll(new ByteArrayInputStream(new byte[0]), OrderRow.class));
        assertReadIoError(readAllEx);
        assertTrue("最内层 cause 须说明内容为空",
                innermost(readAllEx.getCause()).getMessage().toLowerCase().contains("empty"));

        final int[] calls = {0};
        ExcelException readEx = assertThrows(ExcelException.class,
                () -> ExcelUtil.read(new ByteArrayInputStream(new byte[0]), OrderRow.class, 10,
                        batch -> calls[0]++));
        assertReadIoError(readEx);
        assertEquals("读取失败不得触发批次回调", 0, calls[0]);
    }

    @Test
    public void read_truncatedXls_wrappedAsIoErrorWithCause() {
        byte[] xls = SampleFactory.xls(Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("X-1", "1.5"),
                SampleFactory.cells("X-2", "2.5"),
                SampleFactory.cells("X-3", "3.5")));
        byte[] truncated = Arrays.copyOf(xls, xls.length / 2);
        assertXlsHeader(truncated);

        ExcelException ex = assertThrows(ExcelException.class,
                () -> ExcelUtil.readAll(new ByteArrayInputStream(truncated), OrderRow.class));
        assertReadIoError(ex);
        Throwable root = innermost(ex.getCause());
        assertNotNull("最内层 cause 须存在", root);
        assertNotNull("最内层 cause 须可读", root.getMessage());
    }

    @Test
    public void read_twelveThousandRows_batchCountCorrect_andReleasesPastBatches() {
        final int[] seen = {0};
        final List<WeakReference<List<UserRow>>> batchRefs = new ArrayList<WeakReference<List<UserRow>>>();
        ExcelUtil.read(new ByteArrayInputStream(userSheet(12000)), UserRow.class, 1000,
                batch -> {
                    seen[0] += batch.size();
                    batchRefs.add(new WeakReference<List<UserRow>>(batch));
                });

        assertEquals("总量须为 12000", 12000, seen[0]);
        assertEquals("12000 行 / batchSize=1000 应为 12 批", 12, batchRefs.size());

        // 弱引用可观测：回调返回后模块不再持有历史批，GC 后应可回收（至少 11/12）。
        boolean released = false;
        for (int attempt = 0; attempt < 20 && !released; attempt++) {
            System.gc();
            try {
                Thread.sleep(30L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            int cleared = 0;
            for (WeakReference<List<UserRow>> ref : batchRefs) {
                if (ref.get() == null) {
                    cleared++;
                }
            }
            released = cleared >= 11;
        }
        assertTrue("回调后历史批引用应被释放（弱引用 GC 观测，至少 11/12）", released);
    }

    // ---------------------------------------------------------------- 工具

    private static List<List<Object>> xlsOrderSheet() {
        return Arrays.asList(
                SampleFactory.cells("orderNo", "amount"),
                SampleFactory.cells("X-1", "1.5"),
                SampleFactory.cells("X-2", "2.5"),
                SampleFactory.cells("X-3", "3.5"),
                SampleFactory.cells("X-4", "4.5"),
                SampleFactory.cells("X-5", "5.5"));
    }

    private static void assertXlsHeader(byte[] bytes) {
        assertTrue("xls 样本须非空", bytes.length >= 4);
        assertEquals("OLE2 头第 1 字节", 0xD0, bytes[0] & 0xFF);
        assertEquals("OLE2 头第 2 字节", 0xCF, bytes[1] & 0xFF);
        assertEquals("OLE2 头第 3 字节", 0x11, bytes[2] & 0xFF);
        assertEquals("OLE2 头第 4 字节", 0xE0, bytes[3] & 0xFF);
    }

    private static void assertXlsOrders(List<OrderRow> rows) {
        assertEquals(5, rows.size());
        String[] expectedOrderNos = {"X-1", "X-2", "X-3", "X-4", "X-5"};
        String[] expectedAmounts = {"1.5", "2.5", "3.5", "4.5", "5.5"};
        for (int i = 0; i < expectedOrderNos.length; i++) {
            assertEquals("第 " + i + " 行订单号须一致", expectedOrderNos[i], rows.get(i).getOrderNo());
            assertEquals("第 " + i + " 行金额须一致", 0,
                    new BigDecimal(expectedAmounts[i]).compareTo(rows.get(i).getAmount()));
        }
    }

    private static void assertReadIoError(ExcelException ex) {
        assertNotNull("读失败须保留 cause", ex.getCause());
        assertTrue("消息须为读 IO 错误: " + ex.getMessage(),
                ex.getMessage().startsWith("excel: io error during read, cause: "));
        assertEquals("消息须带原始异常信息",
                "excel: io error during read, cause: " + ex.getCause().getMessage(), ex.getMessage());
    }

    private static Throwable innermost(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root;
    }

    private static InputStream trackingStream(byte[] bytes, final boolean[] closed) {
        return new ByteArrayInputStream(bytes) {
            @Override
            public void close() {
                closed[0] = true;
            }
        };
    }

    private static byte[] userSheet(int rows) {
        List<UserRow> data = new ArrayList<UserRow>(rows);
        for (int i = 0; i < rows; i++) {
            data.add(new UserRow("u" + i, i, i * 1.0D, "secret-" + i));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelUtil.write(out, UserRow.class, data);
        return out.toByteArray();
    }

    /** 明确不支持 mark / reset 的输入流，用于验证格式识别与读取不依赖 mark。 */
    private static final class NonMarkInputStream extends InputStream {

        private final ByteArrayInputStream delegate;

        private boolean closed;

        NonMarkInputStream(byte[] bytes) {
            this.delegate = new ByteArrayInputStream(bytes);
        }

        @Override
        public int read() {
            return delegate.read();
        }

        @Override
        public int read(byte[] b, int off, int len) {
            return delegate.read(b, off, len);
        }

        @Override
        public boolean markSupported() {
            return false;
        }

        @Override
        public synchronized void mark(int readlimit) {
            throw new UnsupportedOperationException("mark unsupported");
        }

        @Override
        public synchronized void reset() throws IOException {
            throw new IOException("reset unsupported");
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
