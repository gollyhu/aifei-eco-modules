/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.internal.AuditHolder;
import cn.hg.aifei.audit.support.AuditTestSupport;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 扩展字段不可变性用例：防御性拷贝、不可修改视图、未提供为空 map、空白键值丢弃。
 *
 * <p>覆盖 AC-I-20、AC-I-21。</p>
 */
public class ExtensionsImmutabilityTest {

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
        AuditHolder.clear();
    }

    @After
    public void tearDown() {
        AuditHolder.clear();
    }

    /**
     * AC-I-20：外部修改原 map 不影响已交付事件（防御性拷贝）。
     */
    @Test
    public void mutatingSourceMapDoesNotAffectDeliveredEvent() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("tenant", "T-01");
        source.put("orderNo", "SO-9");
        AuditKit.record("order.create", AuditEvent.ActionType.CREATE, "创建订单", "order-9", source);

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals("事件应只保留原 2 个条目", 2, event.getExtensions().size());
        Assert.assertEquals("T-01", event.getExtensions().get("tenant"));
        Assert.assertEquals("SO-9", event.getExtensions().get("orderNo"));

        source.put("tenant", "T-02");
        source.put("extra", "leaked");
        source.remove("orderNo");

        Assert.assertEquals("外部改值不得影响事件", "T-01", event.getExtensions().get("tenant"));
        Assert.assertEquals("外部追加键不得进入事件", 2, event.getExtensions().size());
        Assert.assertEquals("外部删除键不得影响事件", "SO-9",
                event.getExtensions().get("orderNo"));
        Assert.assertNull("外部追加键不得进入事件", event.getExtensions().get("extra"));
    }

    /**
     * AC-I-21 / AC-I-26：读取返回不可修改视图，写操作一律抛异常且事件内容不变。
     */
    @Test
    public void writeOperationsOnDeliveredMapAreRejected() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Map<String, String> source = new HashMap<String, String>();
        source.put("tenant", "T-01");
        source.put("orderNo", "SO-9");
        AuditKit.record("order.create", AuditEvent.ActionType.CREATE, "创建订单", null, source);

        AuditEvent event = sink.first();
        Map<String, String> view = event.getExtensions();

        UnsupportedOperationException putFailure = null;
        try {
            view.put("tenant", "T-02");
        } catch (UnsupportedOperationException e) {
            putFailure = e;
        }
        Assert.assertNotNull("put 必须抛不支持操作异常", putFailure);

        UnsupportedOperationException removeFailure = null;
        try {
            view.remove("tenant");
        } catch (UnsupportedOperationException e) {
            removeFailure = e;
        }
        Assert.assertNotNull("remove 必须抛不支持操作异常", removeFailure);

        UnsupportedOperationException clearFailure = null;
        try {
            view.clear();
        } catch (UnsupportedOperationException e) {
            clearFailure = e;
        }
        Assert.assertNotNull("clear 必须抛不支持操作异常", clearFailure);

        UnsupportedOperationException entryFailure = null;
        Iterator<Map.Entry<String, String>> iterator = view.entrySet().iterator();
        if (iterator.hasNext()) {
            try {
                iterator.next().setValue("tampered");
            } catch (UnsupportedOperationException e) {
                entryFailure = e;
            }
        }
        Assert.assertNotNull("条目视图不得可写（无活视图）", entryFailure);

        Assert.assertEquals("写尝试后事件内容不得改变", 2, event.getExtensions().size());
        Assert.assertEquals("T-01", event.getExtensions().get("tenant"));
        Assert.assertEquals("SO-9", event.getExtensions().get("orderNo"));
    }

    /**
     * AC-I-21：未提供扩展、传入 null、传入空 map 三种情况均为空 map（非 null）。
     */
    @Test
    public void missingOrEmptyExtensionsBecomeEmptyMap() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        AuditKit.record("order.a", AuditEvent.ActionType.OTHER, "未提供扩展", null);
        AuditKit.record("order.b", AuditEvent.ActionType.OTHER, "传入 null", null, null);
        AuditKit.record("order.c", AuditEvent.ActionType.OTHER, "传入空 map", null,
                new LinkedHashMap<String, String>());

        Assert.assertEquals(3, sink.count());
        for (int i = 0; i < sink.events().size(); i++) {
            Map<String, String> extensions = sink.events().get(i).getExtensions();
            Assert.assertNotNull("extensions 永不为 null: " + sink.events().get(i).getAction(),
                    extensions);
            Assert.assertTrue("无扩展时应为空 map: " + sink.events().get(i).getAction(),
                    extensions.isEmpty());
        }
        String text = sink.first().toString();
        Assert.assertNotNull("空扩展不得使 toString 抛异常", text);
        Assert.assertTrue("toString 应渲染空扩展: " + text, text.contains("extensions={}"));
    }

    /**
     * AC-I-21：键或值为空白的条目被丢弃，其余条目保留插入序。
     */
    @Test
    public void blankKeysAndValuesAreDiscarded() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("  ", "blank-key");
        source.put("blank-value", "   ");
        source.put(" ", " ");
        source.put(null, "null-key");
        source.put("null-value", null);
        source.put("tenant", "T-01");

        AuditKit.record("order.create", AuditEvent.ActionType.CREATE, "创建订单", null, source);

        Map<String, String> extensions = sink.first().getExtensions();
        Assert.assertEquals("只应保留 tenant 一个条目", 1, extensions.size());
        Assert.assertEquals("T-01", extensions.get("tenant"));
        Assert.assertFalse(extensions.containsKey("  "));
        Assert.assertFalse(extensions.containsKey("blank-value"));
        Assert.assertFalse(extensions.containsKey("null-value"));
    }

    /**
     * AC-I-21：全空白条目等价于未提供，仍为空 map。
     */
    @Test
    public void allBlankEntriesDegradeToEmptyMap() {
        CountingSink sink = new CountingSink();
        AuditTestSupport.install(AuditTestSupport.runtime(sink, null, null, null, null, null));

        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put(" ", "x");
        source.put("y", "  ");

        AuditKit.record("order.create", AuditEvent.ActionType.CREATE, "创建订单", null, source);

        Assert.assertNotNull(sink.first().getExtensions());
        Assert.assertTrue(sink.first().getExtensions().isEmpty());
    }
}
