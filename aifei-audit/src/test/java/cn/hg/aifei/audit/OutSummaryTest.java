/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.aifei.AuditInterceptor;
import cn.hg.aifei.audit.internal.AuditHolder;
import cn.hg.aifei.audit.support.AuditTestSupport;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 返回值摘要用例：默认关闭、注解 / 全局 OR 口径、三类强制排除、容器只记规模、超长截断。
 *
 * <p>覆盖 AC-I-16、AC-I-17、AC-I-18、AC-I-19。</p>
 */
public class OutSummaryTest {

    private static final String SECRET = "SECRET-OUT-XYZ";

    private static final String ELEMENT_PREFIX = "ELEM-SECRET-";

    private static LogFactory previous;

    @BeforeClass
    public static void setUpClass() {
        previous = RecordingLogFactory.install();
    }

    @AfterClass
    public static void tearDownClass() {
        RecordingLogFactory.restore(previous);
    }

    @Before
    public void setUp() {
        RecordingLogFactory.clear();
    }

    @After
    public void tearDown() {
        AuditHolder.clear();
    }

    /**
     * 返回各种形态取值的业务对象。
     */
    public static class OutService {

        @Audit(action = "order.secret", desc = "默认不记录返回值")
        public String secret() {
            return SECRET;
        }

        @Audit(action = "order.out", desc = "注解开启返回值", out = true)
        public String annotated() {
            return SECRET;
        }

        @Audit(action = "order.file", desc = "文件返回值", out = true)
        public Object file() {
            return new File("/tmp/report-" + SECRET + ".txt");
        }

        @Audit(action = "order.bytes", desc = "二进制返回值", out = true)
        public Object bytes() {
            return new byte[]{1, 2, 3, 4};
        }

        @Audit(action = "order.stream", desc = "流返回值", out = true)
        public Object stream() {
            InputStream input = new ByteArrayInputStream(new byte[]{1, 2, 3});
            return input;
        }

        @Audit(action = "order.list", desc = "集合返回值", out = true)
        public Object list() {
            List<String> values = new ArrayList<String>();
            for (int i = 0; i < 1000; i++) {
                values.add(ELEMENT_PREFIX + i);
            }
            return values;
        }

        @Audit(action = "order.array", desc = "数组返回值", out = true)
        public Object array() {
            String[] values = new String[1000];
            for (int i = 0; i < values.length; i++) {
                values[i] = ELEMENT_PREFIX + i;
            }
            return values;
        }

        @Audit(action = "order.map", desc = "映射返回值", out = true)
        public Object map() {
            Map<String, String> values = new HashMap<String, String>();
            for (int i = 0; i < 500; i++) {
                values.put("K" + i, ELEMENT_PREFIX + i);
            }
            return values;
        }

        @Audit(action = "order.long", desc = "超长返回值", out = true)
        public String longText() {
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < 10000; i++) {
                builder.append('a');
            }
            return builder.toString();
        }

        @Audit(action = "order.boom", desc = "失败路径", out = true)
        public String boom() {
            throw new IllegalStateException("out-boom");
        }
    }

    /**
     * AC-I-16：默认关闭时 {@code outSummary} 为 null，且 {@code toString()} 不含返回值原文。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void defaultOffKeepsOutSummaryNullAndToStringClean() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Invocation inv = AuditTestSupport.invocation(OutService.class, "secret",
                new Object[0], new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertNull("默认关闭不得记录返回值", event.getOutSummary());
        Assert.assertFalse("toString 不得含返回值原文（禁止先拼后清空）: " + event,
                event.toString().contains(SECRET));
        Assert.assertEquals("方法返回值不变", SECRET, inv.getReturnValue());
    }

    /**
     * AC-I-17：{@code @Audit(out=true)} 单方法开启即采集，长度不超过上限。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void annotationSwitchEnablesOutSummary() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditTestSupport.invocation(OutService.class, "annotated", new Object[0],
                new AuditInterceptor()).invoke();

        AuditEvent event = sink.first();
        Assert.assertNotNull("注解 out=true 应记录返回值", event.getOutSummary());
        Assert.assertFalse("摘要不得为空白", event.getOutSummary().trim().isEmpty());
        Assert.assertTrue("摘要应含返回值可读内容: " + event.getOutSummary(),
                event.getOutSummary().contains(SECRET));
        Assert.assertTrue("摘要长度应 <= 512，实际 " + event.getOutSummary().length(),
                event.getOutSummary().length() <= 512);
    }

    /**
     * AC-I-17：全局开关开启、注解未声明时同样采集（OR 关系）。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void globalSwitchEnablesOutSummary() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null,
                "audit.out.enabled", "true"));

        AuditTestSupport.invocation(OutService.class, "secret", new Object[0],
                new AuditInterceptor()).invoke();

        String summary = sink.first().getOutSummary();
        Assert.assertNotNull("全局开关打开后应采集返回值", summary);
        Assert.assertTrue("摘要应含返回值原文: " + summary, summary.contains(SECRET));
    }

    /**
     * AC-I-17：摘要长度受 {@code audit.out.max-length} 约束。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void configuredOutMaxLengthIsHonoured() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null,
                "audit.out.enabled", "true", "audit.out.max-length", "32"));

        Invocation inv = AuditTestSupport.invocation(OutService.class, "longText", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        String summary = sink.first().getOutSummary();
        Assert.assertNotNull(summary);
        Assert.assertTrue("摘要长度应 <= 32，实际 " + summary.length(), summary.length() <= 32);
        Assert.assertEquals("截断不得影响返回", 10000, ((String) inv.getReturnValue()).length());
    }

    /**
     * AC-I-18：文件 / 二进制 / 流三类不记内容，均不抛错且事件照出。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void fileBinaryAndStreamAreExcluded() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Invocation fileCall = AuditTestSupport.invocation(OutService.class, "file", new Object[0],
                new AuditInterceptor());
        fileCall.invoke();
        Invocation bytesCall = AuditTestSupport.invocation(OutService.class, "bytes",
                new Object[0], new AuditInterceptor());
        bytesCall.invoke();
        Invocation streamCall = AuditTestSupport.invocation(OutService.class, "stream",
                new Object[0], new AuditInterceptor());
        streamCall.invoke();

        Assert.assertEquals("三类各产 1 条事件", 3, sink.count());
        List<AuditEvent> events = sink.events();
        for (int i = 0; i < events.size(); i++) {
            Assert.assertNull("文件 / 二进制 / 流不得记录内容: " + events.get(i).getAction(),
                    events.get(i).getOutSummary());
        }
        Assert.assertTrue("文件返回值应原样返回", fileCall.getReturnValue() instanceof File);
        Assert.assertTrue("二进制返回值应原样返回", bytesCall.getReturnValue() instanceof byte[]);
        Assert.assertTrue("流返回值应原样返回", streamCall.getReturnValue() instanceof InputStream);
        Assert.assertEquals("排除分支不得产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * AC-I-19：集合 / 数组 / 映射只记规模，不含任何元素文本。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void collectionArrayAndMapOnlyRecordSize() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditTestSupport.invocation(OutService.class, "list", new Object[0],
                new AuditInterceptor()).invoke();
        AuditTestSupport.invocation(OutService.class, "array", new Object[0],
                new AuditInterceptor()).invoke();
        AuditTestSupport.invocation(OutService.class, "map", new Object[0],
                new AuditInterceptor()).invoke();

        List<AuditEvent> events = sink.events();
        Assert.assertEquals(3, events.size());

        String listSummary = events.get(0).getOutSummary();
        Assert.assertNotNull(listSummary);
        Assert.assertTrue("集合摘要应只体现规模: " + listSummary, listSummary.contains("size=1000"));
        Assert.assertFalse("集合摘要不得含元素文本: " + listSummary,
                listSummary.contains(ELEMENT_PREFIX));

        String arraySummary = events.get(1).getOutSummary();
        Assert.assertNotNull(arraySummary);
        Assert.assertTrue("数组摘要应只体现规模: " + arraySummary, arraySummary.contains("size=1000"));
        Assert.assertFalse("数组摘要不得含元素文本: " + arraySummary,
                arraySummary.contains(ELEMENT_PREFIX));

        String mapSummary = events.get(2).getOutSummary();
        Assert.assertNotNull(mapSummary);
        Assert.assertTrue("映射摘要应只体现规模: " + mapSummary, mapSummary.contains("size=500"));
        Assert.assertFalse("映射摘要不得含元素文本: " + mapSummary,
                mapSummary.contains(ELEMENT_PREFIX));

        for (int i = 0; i < events.size(); i++) {
            Assert.assertTrue("规模摘要长度应 <= 512", events.get(i).getOutSummary().length() <= 512);
        }
    }

    /**
     * AC-I-19：10000 字符返回值截断到上限内，方法正常返回、事件 1 条、无异常。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void longReturnValueIsTruncated() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Invocation inv = AuditTestSupport.invocation(OutService.class, "longText", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        Assert.assertEquals("方法应正常返回", 10000, ((String) inv.getReturnValue()).length());
        String summary = sink.first().getOutSummary();
        Assert.assertNotNull(summary);
        Assert.assertTrue("摘要长度应 <= 512，实际 " + summary.length(), summary.length() <= 512);
    }

    /**
     * 业务失败时 {@code outSummary} 恒 null（异常路径没有返回值可记）。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void failedBusinessCallHasNullOutSummary() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Invocation inv = AuditTestSupport.invocation(OutService.class, "boom", new Object[0],
                new AuditInterceptor());
        IllegalStateException caught = null;
        try {
            inv.invoke();
        } catch (IllegalStateException e) {
            caught = e;
        }

        Assert.assertNotNull("业务异常必须原样上抛", caught);
        Assert.assertEquals("out-boom", caught.getMessage());
        Assert.assertEquals(1, sink.count());
        Assert.assertTrue(sink.first().getResult().isFailure());
        Assert.assertNull("失败路径不得记录返回值摘要", sink.first().getOutSummary());
    }
}
