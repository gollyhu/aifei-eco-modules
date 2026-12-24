/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.hg.aifei.audit.support.AuditTestUtil;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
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
 * 注解摘要与动作类型验收用例：入参摘要逐位拼接与脱敏（含越界 / 重复 / 乱序下标）、返回值摘要按标量与容器规模、
 * 二进制与流不记内容、512 截断、采集失败隔离恰一条 WARN、显式动作类型与其余维度保持空值。
 */
public class AnnotationSummaryTest {

    private static LogFactory previous;

    /**
     * 换入记录型日志工厂，供告警计数断言。
     */
    @BeforeClass
    public static void setUpClass() {
        previous = RecordingLogFactory.install();
    }

    /**
     * 还原日志工厂。
     */
    @AfterClass
    public static void tearDownClass() {
        RecordingLogFactory.restore(previous);
    }

    /**
     * 每个用例前清空日志记录。
     */
    @Before
    public void setUp() {
        RecordingLogFactory.clear();
    }

    /**
     * 每个用例后停止插件并重置容器。
     */
    @After
    public void tearDown() {
        AuditTestUtil.reset();
    }

    /**
     * {@code toString} 恒抛异常的入参对象。
     */
    public static class ExplodingValue {

        /**
         * @return 不会返回
         */
        @Override
        public String toString() {
            throw new IllegalStateException("toString-down");
        }
    }

    /**
     * 被采集的业务对象：覆盖入参摘要、返回值摘要与显式动作类型三类声明。
     */
    public static class Service {

        /**
         * 多参方法，记录入参摘要。
         *
         * @param orderId 订单号
         * @param count   数量
         * @return 处理结果
         */
        @Audit(action = "m.multi", args = true)
        public String multi(String orderId, Integer count) {
            return "ok";
        }

        /**
         * 第二位脱敏的入参方法。
         *
         * @param visible 可记录入参
         * @param secret  脱敏入参
         * @return 处理结果
         */
        @Audit(action = "m.masked", args = true, mask = {1})
        public String masked(String visible, String secret) {
            return "ok";
        }

        /**
         * 脱敏下标乱序、重复且含越界值。
         *
         * @param first  第一位入参
         * @param second 第二位入参
         * @param third  第三位入参
         * @return 处理结果
         */
        @Audit(action = "m.weird-mask", args = true, mask = {2, 0, 0, 99})
        public String weirdMask(String first, String second, String third) {
            return "ok";
        }

        /**
         * 唯一入参为 null。
         *
         * @param value 入参，可为 null
         * @return 处理结果
         */
        @Audit(action = "m.null-arg", args = true)
        public String nullArg(Object value) {
            return "ok";
        }

        /**
         * 无入参方法，声明记入参摘要。
         *
         * @return 处理结果
         */
        @Audit(action = "m.no-arg", args = true)
        public String noArg() {
            return "ok";
        }

        /**
         * 未声明 {@code args} 的方法。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "m.args-absent")
        public String argsAbsent(String orderId) {
            return "ok";
        }

        /**
         * 返回标量文本并记录返回值摘要。
         *
         * @return 标量文本
         */
        @Audit(action = "out.scalar", out = true)
        public String scalarOut() {
            return "ok";
        }

        /**
         * 返回 {@code ArrayList}。
         *
         * @return 列表
         */
        @Audit(action = "out.list", out = true)
        public List<String> listOut() {
            List<String> list = new ArrayList<String>();
            list.add("a");
            list.add("b");
            return list;
        }

        /**
         * 返回 {@code HashMap}。
         *
         * @return 映射
         */
        @Audit(action = "out.map", out = true)
        public Map<String, String> mapOut() {
            Map<String, String> map = new HashMap<String, String>();
            map.put("k", "v");
            return map;
        }

        /**
         * 返回基本类型数组。
         *
         * @return 整型数组
         */
        @Audit(action = "out.ints", out = true)
        public int[] intsOut() {
            return new int[]{1, 2, 3};
        }

        /**
         * 返回引用类型数组。
         *
         * @return 字符串数组
         */
        @Audit(action = "out.strings", out = true)
        public String[] stringsOut() {
            return new String[]{"a", "b"};
        }

        /**
         * 返回 null。
         *
         * @return null
         */
        @Audit(action = "out.null", out = true)
        public String nullOut() {
            return null;
        }

        /**
         * 返回文件对象。
         *
         * @return 文件
         */
        @Audit(action = "out.file", out = true)
        public File fileOut() {
            return new File("demo.txt");
        }

        /**
         * 返回路径对象。
         *
         * @return 路径
         */
        @Audit(action = "out.path", out = true)
        public Path pathOut() {
            return Paths.get("demo.txt");
        }

        /**
         * 返回字节数组。
         *
         * @return 字节数组
         */
        @Audit(action = "out.bytes", out = true)
        public byte[] bytesOut() {
            return new byte[]{1, 2};
        }

        /**
         * 返回输入流。
         *
         * @return 输入流
         */
        @Audit(action = "out.stream", out = true)
        public InputStream streamOut() {
            return new ByteArrayInputStream(new byte[]{1, 2});
        }

        /**
         * 未声明 {@code out} 的方法。
         *
         * @return 标量文本
         */
        @Audit(action = "out.absent")
        public String outAbsent() {
            return "ok";
        }

        /**
         * 同时声明入参摘要与返回值摘要，业务必然抛异常。
         *
         * @param orderId 订单号
         * @return 不会返回
         */
        @Audit(action = "out.fail", args = true, out = true)
        public String failOut(String orderId) {
            throw new IllegalStateException("biz");
        }

        /**
         * 入参为超长文本。
         *
         * @param text 超长文本
         * @return 处理结果
         */
        @Audit(action = "long.in", args = true)
        public String longIn(String text) {
            return "ok";
        }

        /**
         * 返回超长文本。
         *
         * @return 超长文本
         */
        @Audit(action = "long.out", out = true)
        public String longOut() {
            return repeat('x', 600);
        }

        /**
         * 入参的 {@code toString} 抛异常。
         *
         * @param value 异常入参
         * @return 处理结果
         */
        @Audit(action = "bad.tostring", args = true)
        public String badArg(ExplodingValue value) {
            return "ok";
        }

        /**
         * 显式声明动作类型为删除。
         *
         * @return 处理结果
         */
        @Audit(action = "typed.delete", type = AuditEvent.ActionType.DELETE)
        public String typedDelete() {
            return "ok";
        }
    }

    /**
     * 多参方法记录逐位摘要：位间以 {@code ;} 分隔，位序与实参顺序一致。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void multiArgumentSummaryJoinsEachPositionInOrder() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("multi", new Object[]{"o-1", Integer.valueOf(42)});

        Assert.assertEquals(1, sink.count());
        Assert.assertEquals("#0=o-1;#1=42", sink.first().getInSummary());
        Assert.assertNull("未声明 out 不记录返回值摘要", sink.first().getOutSummary());
        Assert.assertEquals("采集不应产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 命中掩码位渲染占位文本，被剔除位的原文不出现在摘要。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void maskedPositionNeverLeaksOriginalText() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("masked", new Object[]{"visible-0", "SECRET-XYZ"});

        String summary = sink.first().getInSummary();
        Assert.assertEquals("#0=visible-0;#1=<masked>", summary);
        Assert.assertFalse("被剔除位原文不得出现: " + summary, summary.contains("SECRET-XYZ"));
    }

    /**
     * 掩码下标乱序、重复、越界均不抛错，命中位仍正确脱敏。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void duplicatedUnorderedAndOutOfRangeMaskIndexesAreTolerated() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("weirdMask", new Object[]{"alpha-0", "visible-1", "gamma-2"});

        String summary = sink.first().getInSummary();
        Assert.assertEquals("#0=<masked>;#1=visible-1;#2=<masked>", summary);
        Assert.assertFalse("越界下标不影响第一位脱敏", summary.contains("alpha-0"));
        Assert.assertFalse("越界下标不影响第三位脱敏", summary.contains("gamma-2"));
        Assert.assertEquals("越界下标不得产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * null 入参位渲染占位文本；无入参方法即使声明 {@code args} 也不记摘要。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void nullArgumentAndNoArgumentCases() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("nullArg", new Object[]{null});
        invoke("noArg", new Object[0]);

        Assert.assertEquals(2, sink.count());
        Assert.assertEquals("#0=<null>", sink.events().get(0).getInSummary());
        Assert.assertNull("无入参不记摘要", sink.events().get(1).getInSummary());
    }

    /**
     * {@code args} 缺省不记入参摘要。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void argsAttributeDefaultsToFalse() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("argsAbsent", new Object[]{"o-9"});

        Assert.assertEquals(1, sink.count());
        Assert.assertNull("args 缺省不记入参摘要", sink.first().getInSummary());
    }

    /**
     * 返回值摘要：标量记原文，容器与数组只记类型名与规模。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void returnSummaryKeepsScalarTextAndContainerScale() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("scalarOut", new Object[0]);
        invoke("listOut", new Object[0]);
        invoke("mapOut", new Object[0]);
        invoke("intsOut", new Object[0]);
        invoke("stringsOut", new Object[0]);

        Assert.assertEquals(5, sink.count());
        Assert.assertEquals("ok", sink.events().get(0).getOutSummary());
        Assert.assertEquals("ArrayList[size=2]", sink.events().get(1).getOutSummary());
        Assert.assertEquals("HashMap[size=1]", sink.events().get(2).getOutSummary());
        Assert.assertEquals("int[size=3]", sink.events().get(3).getOutSummary());
        Assert.assertEquals("String[size=2]", sink.events().get(4).getOutSummary());
    }

    /**
     * 不可记内容与缺省声明：null 返回值、文件、路径、二进制、流与未声明 {@code out} 均不记返回值摘要。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void unrecordableReturnValuesAndAbsentOutProduceNoSummary() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("nullOut", new Object[0]);
        invoke("fileOut", new Object[0]);
        invoke("pathOut", new Object[0]);
        invoke("bytesOut", new Object[0]);
        invoke("streamOut", new Object[0]);
        invoke("outAbsent", new Object[0]);

        Assert.assertEquals(6, sink.count());
        for (int i = 0; i < sink.events().size(); i++) {
            Assert.assertNull("第 " + i + " 条不应记返回值摘要",
                    sink.events().get(i).getOutSummary());
        }
        Assert.assertEquals("不可记内容不应产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 业务异常路径：结果 FAILURE、错误码取异常类全名，返回值摘要不记而入参摘要照常记录。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void businessFailureKeepsInputSummaryAndDropsReturnSummary() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(Service.class, "failOut", new Object[]{"o-1"},
                new AuditInterceptor());
        IllegalStateException failure = null;
        try {
            inv.invoke();
            Assert.fail("业务异常应原样上抛");
        } catch (IllegalStateException expected) {
            failure = expected;
        }

        Assert.assertNotNull(failure);
        Assert.assertEquals("biz", failure.getMessage());
        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals(AuditEvent.Result.FAILURE, event.getResult());
        Assert.assertEquals(IllegalStateException.class.getName(), event.getErrorCode());
        Assert.assertEquals("biz", event.getErrorMessage());
        Assert.assertNull("失败路径不记返回值摘要", event.getOutSummary());
        Assert.assertEquals("#0=o-1", event.getInSummary());
    }

    /**
     * 超长入参与超长返回值一律截断到 512 字符并以 {@code ...} 结尾。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void longSummariesAreTruncatedTo512WithEllipsis() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("longIn", new Object[]{repeat('a', 600)});
        invoke("longOut", new Object[0]);

        String inSummary = sink.events().get(0).getInSummary();
        String outSummary = sink.events().get(1).getOutSummary();
        Assert.assertNotNull(inSummary);
        Assert.assertEquals("入参摘要超限应截断到 512 字符", 512, inSummary.length());
        Assert.assertTrue("入参摘要截断应以 ... 结尾: " + inSummary,
                inSummary.endsWith("..."));
        Assert.assertNotNull(outSummary);
        Assert.assertEquals("返回值摘要超限应截断到 512 字符", 512, outSummary.length());
        Assert.assertTrue("返回值摘要截断应以 ... 结尾: " + outSummary,
                outSummary.endsWith("..."));
    }

    /**
     * 入参 {@code toString} 抛异常：业务返回正常、不产事件、恰记一条告警。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void throwingToStringIsIsolatedWithSingleWarning() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = invoke("badArg", new Object[]{new ExplodingValue()});

        Assert.assertEquals("业务返回值不变", "ok", inv.getReturnValue());
        Assert.assertEquals("采集失败不产事件", 0, sink.count());
        Assert.assertEquals("恰记一条告警", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 显式声明动作类型逐项落到事件，其余未采集维度保持 null 或空集合。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void explicitActionTypeLandsWhileOtherDimensionsStayEmpty() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        invoke("typedDelete", new Object[0]);

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals(AuditEvent.ActionType.DELETE, event.getActionType());
        Assert.assertEquals("typed.delete", event.getActionCode());
        Assert.assertNull("默认不填业务模块", event.getModule());
        Assert.assertNull("默认不填目标对象", event.getTarget());
        Assert.assertNull("默认不填来源终端", event.getTerminal());
        Assert.assertNull("默认不填访问入口", event.getAccess());
        Assert.assertNull("默认不填操作人名", event.getActorName());
        Assert.assertNull("默认不填实例标识", event.getServerInstance());
        Assert.assertTrue("默认无扩展", event.getExtensions().isEmpty());
    }

    /**
     * 用无参拦截器调用被测对象的方法。
     *
     * @param methodName 方法名
     * @param args       实参
     * @return 调用现场
     * @throws Exception 调用失败
     */
    private static Invocation invoke(String methodName, Object[] args) throws Exception {
        Invocation inv = AuditTestUtil.invocation(Service.class, methodName, args,
                new AuditInterceptor());
        inv.invoke();
        return inv;
    }

    /**
     * 生成重复字符文本。
     *
     * @param ch    字符
     * @param count 重复次数
     * @return 重复文本
     */
    private static String repeat(char ch, int count) {
        StringBuilder builder = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            builder.append(ch);
        }
        return builder.toString();
    }
}
