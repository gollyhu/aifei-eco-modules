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
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 枚举契约用例：动作类型闭集、{@code code()} / {@code label()} 纪律、默认兜底与注解显式声明口径。
 */
public class ActionTypeContractTest {

    private static LogFactory previous;

    /**
     * 换入记录型日志工厂。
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
     * 每个用例后清理装配状态。
     */
    @After
    public void tearDown() {
        AuditTestUtil.reset();
    }

    /**
     * 动作类型对照对象：动作码形似取消 / 登录，注解不声明动作类型。
     */
    public static class TypeService {

        /**
         * 取消订单。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "order.cancel", desc = "取消订单")
        public String cancel(String orderId) {
            return "cancelled-" + orderId;
        }

        /**
         * 登录。
         *
         * @param user 用户名
         * @return 处理结果
         */
        @Audit(action = "login", desc = "登录")
        public String login(String user) {
            return "ok:" + user;
        }

        /**
         * 显式声明动作类型为删除。
         *
         * @param orderId 订单号
         * @return 处理结果
         */
        @Audit(action = "order.delete", type = AuditEvent.ActionType.DELETE)
        public String remove(String orderId) {
            return "removed-" + orderId;
        }
    }

    /**
     * 动作类型恰 11 个常量，且覆盖全部标准动作语义。
     */
    @Test
    public void actionTypeIsClosedSetOfElevenConstants() {
        AuditEvent.ActionType[] values = AuditEvent.ActionType.values();
        Assert.assertEquals("动作类型应为 11 个常量的闭集", 11, values.length);
        String[] required = {"LOGIN", "LOGOUT", "QUERY", "CREATE", "UPDATE", "DELETE", "EXPORT",
                "IMPORT", "GRANT", "REVOKE", "OTHER"};
        for (int i = 0; i < required.length; i++) {
            AuditEvent.ActionType constant = AuditEvent.ActionType.valueOf(required[i]);
            Assert.assertNotNull("缺少必需常量: " + required[i], constant);
        }
        Assert.assertEquals("登录", AuditEvent.ActionType.LOGIN.label());
        Assert.assertEquals("权限回收", AuditEvent.ActionType.REVOKE.label());
        Assert.assertEquals("其他", AuditEvent.ActionType.OTHER.label());
    }

    /**
     * 每个常量的 {@code code()} 唯一非空白、{@code label()} 非空白。
     */
    @Test
    public void actionTypeCodesAreUniqueAndLabelsNonBlank() {
        AuditEvent.ActionType[] values = AuditEvent.ActionType.values();
        Set<String> codes = new HashSet<String>();
        for (int i = 0; i < values.length; i++) {
            String code = values[i].code();
            String label = values[i].label();
            Assert.assertNotNull("code() 不得为 null: " + values[i].name(), code);
            Assert.assertFalse("code() 不得为空白: " + values[i].name(), code.trim().isEmpty());
            Assert.assertTrue("code() 在同一枚举内必须唯一: " + code, codes.add(code));
            Assert.assertNotNull("label() 不得为 null: " + values[i].name(), label);
            Assert.assertFalse("label() 不得为空白: " + values[i].name(), label.trim().isEmpty());
        }
        Assert.assertEquals("去重后 code 数量应等于常量数", values.length, codes.size());
    }

    /**
     * 遍历全部嵌套枚举，{@code code()} 唯一非空白、{@code label()} 非空白。
     *
     * @throws Exception 反射调用失败
     */
    @Test
    public void everyNestedEnumExposesCodeAndLabel() throws Exception {
        Class<?>[] nested = AuditEvent.class.getDeclaredClasses();
        int enumCount = 0;
        for (int i = 0; i < nested.length; i++) {
            Class<?> type = nested[i];
            if (!type.isEnum()) {
                continue;
            }
            enumCount++;
            Assert.assertTrue("嵌套枚举必须 public: " + type.getSimpleName(),
                    Modifier.isPublic(type.getModifiers()));
            Assert.assertTrue("嵌套枚举必须 static: " + type.getSimpleName(),
                    Modifier.isStatic(type.getModifiers()));

            Method code = type.getMethod("code");
            Method label = type.getMethod("label");
            Object[] constants = type.getEnumConstants();
            Assert.assertNotNull("枚举应有常量: " + type.getSimpleName(), constants);
            Set<String> codes = new HashSet<String>();
            for (int j = 0; j < constants.length; j++) {
                Object constant = constants[j];
                Object codeValue = code.invoke(constant);
                Object labelValue = label.invoke(constant);
                Assert.assertNotNull(type.getSimpleName() + ".code() 不得为 null", codeValue);
                Assert.assertFalse(type.getSimpleName() + ".code() 不得为空白",
                        ((String) codeValue).trim().isEmpty());
                Assert.assertTrue(type.getSimpleName() + ".code() 必须唯一: " + codeValue,
                        codes.add((String) codeValue));
                Assert.assertNotNull(type.getSimpleName() + ".label() 不得为 null", labelValue);
                Assert.assertFalse(type.getSimpleName() + ".label() 不得为空白: " + constant,
                        ((String) labelValue).trim().isEmpty());
            }
            Assert.assertEquals("去重后 code 数量应等于常量数: " + type.getSimpleName(),
                    constants.length, codes.size());
        }
        Assert.assertEquals("事件类型内应恰有 3 个枚举（Result / ActionType / Channel）", 3, enumCount);
    }

    /**
     * {@code Result} 两常量均具备 {@code code()} / {@code label()}，失败判定语义不变。
     */
    @Test
    public void resultCodesAndFailureSemantics() {
        Assert.assertEquals("SUCCESS", AuditEvent.Result.SUCCESS.code());
        Assert.assertEquals("FAILURE", AuditEvent.Result.FAILURE.code());
        Assert.assertEquals("成功", AuditEvent.Result.SUCCESS.label());
        Assert.assertEquals("失败", AuditEvent.Result.FAILURE.label());
        Assert.assertFalse("SUCCESS 不是失败", AuditEvent.Result.SUCCESS.isFailure());
        Assert.assertTrue("FAILURE 是失败", AuditEvent.Result.FAILURE.isFailure());
        Assert.assertEquals("结果仍为两值枚举", 2, AuditEvent.Result.values().length);
    }

    /**
     * 码值快照：码值即落库唯一键，重命名常量即变更落库码，故逐字锁定。
     */
    @Test
    public void codeValuesAreSnapshotLocked() {
        String[] expectedResults = {"SUCCESS", "FAILURE"};
        String[] expectedActionTypes = {"LOGIN", "LOGOUT", "QUERY", "CREATE", "UPDATE", "DELETE",
                "EXPORT", "IMPORT", "GRANT", "REVOKE", "OTHER"};
        String[] expectedChannels = {"WEB_BROWSER", "MOBILE_APP", "MINI_PROGRAM", "OPEN_API",
                "BATCH_JOB", "MQ_CONSUMER", "SCHEDULER", "PC_APP", "OTHER"};

        AuditEvent.Result[] results = AuditEvent.Result.values();
        Assert.assertEquals("结果常量数应与码值快照条数相等", expectedResults.length, results.length);
        Set<String> resultCodes = new HashSet<String>();
        for (int i = 0; i < results.length; i++) {
            Assert.assertEquals("结果码值必须逐字锁定", expectedResults[i], results[i].code());
            Assert.assertTrue("结果码值不得重复: " + results[i].code(),
                    resultCodes.add(results[i].code()));
        }
        Assert.assertEquals("去重后结果码值数应等于常量数", results.length, resultCodes.size());

        AuditEvent.ActionType[] actionTypes = AuditEvent.ActionType.values();
        Assert.assertEquals("动作类型常量数应与码值快照条数相等", expectedActionTypes.length,
                actionTypes.length);
        Set<String> actionTypeCodes = new HashSet<String>();
        for (int i = 0; i < actionTypes.length; i++) {
            Assert.assertEquals("动作类型码值必须逐字锁定", expectedActionTypes[i],
                    actionTypes[i].code());
            Assert.assertTrue("动作类型码值不得重复: " + actionTypes[i].code(),
                    actionTypeCodes.add(actionTypes[i].code()));
        }
        Assert.assertEquals("去重后动作类型码值数应等于常量数", actionTypes.length,
                actionTypeCodes.size());

        AuditEvent.Channel[] channels = AuditEvent.Channel.values();
        Assert.assertEquals("渠道常量数应与码值快照条数相等", expectedChannels.length, channels.length);
        Set<String> channelCodes = new HashSet<String>();
        for (int i = 0; i < channels.length; i++) {
            Assert.assertEquals("渠道码值必须逐字锁定", expectedChannels[i], channels[i].code());
            Assert.assertTrue("渠道码值不得重复: " + channels[i].code(),
                    channelCodes.add(channels[i].code()));
        }
        Assert.assertEquals("去重后渠道码值数应等于常量数", channels.length, channelCodes.size());

        Assert.assertEquals("Web 浏览器", AuditEvent.Channel.WEB_BROWSER.label());
        Assert.assertEquals("手机 App", AuditEvent.Channel.MOBILE_APP.label());
        Assert.assertEquals("PC 客户端", AuditEvent.Channel.PC_APP.label());
    }

    /**
     * 注解不声明动作类型，一律兜底 {@code OTHER}，且不按动作码字符串推导；动作码原样保留。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void annotationPathAlwaysFallsBackToOtherWithoutDerivation() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation cancel = AuditTestUtil.invocation(TypeService.class, "cancel",
                new Object[]{"o-1"}, new AuditInterceptor());
        cancel.invoke();
        Invocation login = AuditTestUtil.invocation(TypeService.class, "login",
                new Object[]{"alice"}, new AuditInterceptor());
        login.invoke();

        Assert.assertEquals(2, sink.count());
        AuditEvent cancelEvent = sink.events().get(0);
        AuditEvent loginEvent = sink.events().get(1);
        Assert.assertEquals("未声明 type 应兜底 OTHER", AuditEvent.ActionType.OTHER,
                cancelEvent.actionType());
        Assert.assertEquals("order.cancel", cancelEvent.actionCode());
        Assert.assertEquals("cancelled-o-1", cancel.getReturnValue());
        Assert.assertEquals("未声明 type 应兜底 OTHER", AuditEvent.ActionType.OTHER,
                loginEvent.actionType());
        Assert.assertNotSame("action=login 不得被推导为登录", AuditEvent.ActionType.LOGIN,
                loginEvent.actionType());
        Assert.assertEquals("动作码原样保留", "login", loginEvent.actionCode());
        Assert.assertEquals("ok:alice", login.getReturnValue());
        Assert.assertEquals("兜底不得产生告警", 0, RecordingLogFactory.count("warn"));
    }

    /**
     * 注解显式声明动作类型即逐项落到事件，动作码不被改写，其余未采集维度保持空值。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void annotationCanDeclareActionTypeVerbatim() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation inv = AuditTestUtil.invocation(TypeService.class, "remove",
                new Object[]{"o-1"}, new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals(1, sink.count());
        AuditEvent event = sink.first();
        Assert.assertEquals("actionType 取注解声明值", AuditEvent.ActionType.DELETE,
                event.actionType());
        Assert.assertEquals("action 码不得被 actionType 改写", "order.delete",
                event.actionCode());
        Assert.assertEquals("removed-o-1", inv.getReturnValue());
        Assert.assertNull("默认不填模块", event.module());
        Assert.assertNull("默认不填目标", event.target());
        Assert.assertNull("默认不记录入参摘要", event.inSummary());
        Assert.assertNull("默认不记录返回值摘要", event.outSummary());
        Assert.assertNull("默认不填终端", event.terminal());
        Assert.assertNull("默认不填访问入口", event.access());
        Assert.assertNull("默认不填实例标识", event.serverInstance());
        Assert.assertNull("默认不填操作人名", event.actorName());
        Assert.assertTrue("默认无扩展", event.extensions().isEmpty());
    }
}
