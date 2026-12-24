/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Assert;
import org.junit.Test;

/**
 * 扩展字段不可变性用例：防御性拷贝、不可修改视图、未提供为空 map、空白键值丢弃。
 */
public class ExtensionsImmutabilityTest {

    /**
     * 外部修改原 map 不影响已构造事件（防御性拷贝）。
     */
    @Test
    public void mutatingSourceMapDoesNotAffectEvent() {
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("sourceSystem", "erp");
        source.put("orderNo", "SO-9");
        AuditEvent event = event(source);

        Assert.assertEquals("事件应只保留原 2 个条目", 2, event.getExtensions().size());
        Assert.assertEquals("erp", event.getExtensions().get("sourceSystem"));
        Assert.assertEquals("SO-9", event.getExtensions().get("orderNo"));

        source.put("sourceSystem", "crm");
        source.put("extra", "leaked");
        source.remove("orderNo");

        Assert.assertEquals("外部改值不得影响事件", "erp", event.getExtensions().get("sourceSystem"));
        Assert.assertEquals("外部追加键不得进入事件", 2, event.getExtensions().size());
        Assert.assertEquals("外部删除键不得影响事件", "SO-9",
                event.getExtensions().get("orderNo"));
        Assert.assertNull("外部追加键不得进入事件", event.getExtensions().get("extra"));
    }

    /**
     * 读取返回不可修改视图，写操作一律抛异常且事件内容不变。
     */
    @Test
    public void writeOperationsOnReturnedMapAreRejected() {
        Map<String, String> source = new HashMap<String, String>();
        source.put("sourceSystem", "erp");
        source.put("orderNo", "SO-9");
        AuditEvent event = event(source);
        Map<String, String> view = event.getExtensions();

        UnsupportedOperationException putFailure = null;
        try {
            view.put("sourceSystem", "crm");
        } catch (UnsupportedOperationException e) {
            putFailure = e;
        }
        Assert.assertNotNull("put 必须抛不支持操作异常", putFailure);

        UnsupportedOperationException removeFailure = null;
        try {
            view.remove("sourceSystem");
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
        Assert.assertEquals("erp", event.getExtensions().get("sourceSystem"));
        Assert.assertEquals("SO-9", event.getExtensions().get("orderNo"));
    }

    /**
     * 传入 null 与传入空 map 均为空 map（非 null），且 toString 渲染空扩展。
     */
    @Test
    public void nullOrEmptyExtensionsBecomeEmptyMap() {
        AuditEvent nullEvent = event(null);
        AuditEvent emptyEvent = event(new LinkedHashMap<String, String>());

        Assert.assertNotNull("extensions 永不为 null", nullEvent.getExtensions());
        Assert.assertTrue("null 应视同空 map", nullEvent.getExtensions().isEmpty());
        Assert.assertNotNull("extensions 永不为 null", emptyEvent.getExtensions());
        Assert.assertTrue("空 map 仍为空 map", emptyEvent.getExtensions().isEmpty());
        Assert.assertTrue("toString 应渲染空扩展: " + nullEvent,
                nullEvent.toString().contains("extensions={}"));
    }

    /**
     * 键或值为空白的条目被丢弃，其余条目保留插入序。
     */
    @Test
    public void blankKeysAndValuesAreDiscarded() {
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put("  ", "blank-key");
        source.put("blank-value", "   ");
        source.put(" ", " ");
        source.put(null, "null-key");
        source.put("null-value", null);
        source.put("b", "2");
        source.put("a", "1");

        AuditEvent event = event(source);
        Map<String, String> extensions = event.getExtensions();
        Assert.assertEquals("只应保留 b / a 两个条目", 2, extensions.size());
        Assert.assertEquals("2", extensions.get("b"));
        Assert.assertEquals("1", extensions.get("a"));
        Assert.assertFalse(extensions.containsKey("  "));
        Assert.assertFalse(extensions.containsKey("blank-value"));
        Assert.assertFalse(extensions.containsKey("null-value"));
        Iterator<String> keys = extensions.keySet().iterator();
        Assert.assertEquals("应保留插入序", "b", keys.next());
        Assert.assertEquals("应保留插入序", "a", keys.next());
    }

    /**
     * 全空白条目等价于未提供，仍为空 map。
     */
    @Test
    public void allBlankEntriesDegradeToEmptyMap() {
        Map<String, String> source = new LinkedHashMap<String, String>();
        source.put(" ", "x");
        source.put("y", "  ");

        AuditEvent event = event(source);
        Assert.assertNotNull(event.getExtensions());
        Assert.assertTrue(event.getExtensions().isEmpty());
    }

    /**
     * 以给定扩展 map 构造一份完整事件。
     *
     * @param extensions 业务私有扩展，可为 null
     * @return 事件
     */
    private static AuditEvent event(Map<String, String> extensions) {
        return new AuditEvent(
                new AuditEvent.Identity("evt-ext-1", 1700000000000L, "trace-ext-1", "T-01"),
                new AuditEvent.Actor("alice", "Alice"),
                new AuditEvent.ActionInfo("order.create", AuditEvent.ActionType.CREATE, "demo",
                        "创建订单", "order-9"),
                new AuditEvent.Source(null, null, "node-1"),
                new AuditEvent.Outcome(AuditEvent.Result.SUCCESS, null, null, 5L),
                new AuditEvent.Params(null, null),
                extensions);
    }
}
