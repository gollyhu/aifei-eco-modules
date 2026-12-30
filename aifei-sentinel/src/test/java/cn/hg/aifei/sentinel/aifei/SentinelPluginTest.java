/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.aifei;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.proxy.Callback;
import cn.aifei.util.Prop;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityRule;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import com.alibaba.csp.sentinel.slots.system.SystemRule;
import com.alibaba.csp.sentinel.slots.system.SystemRuleManager;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 装配入口测试：本地模式热读且不回写、Dashboard 模式回写、装配错误 fail-fast、
 * 启动失败回滚、系统属性还原与启停幂等。断言只依赖可观察行为（规则是否生效、文件内容、
 * 系统属性、规则管理器中的规则），不读取插件的私有字段。
 */
public class SentinelPluginTest {

    private static final String DASHBOARD_PROP = "csp.sentinel.dashboard.server";
    private static final String APP_NAME_PROP = "project.name";
    private static final String RESOURCE = Svc.class.getName() + "#run";

    private static final SentinelInterceptor INTERCEPTOR = new SentinelInterceptor(reason -> "blocked");

    /** 被埋点的目标方法：资源名取默认「全限定类名#run」。 */
    public static class Svc {
        /** 业务方法：返回 ok 供断言放行。 */
        public String run() {
            return "ok";
        }
    }

    private final List<SentinelPlugin> plugins = new ArrayList<>();
    private final List<Path> tempFiles = new ArrayList<>();

    /** 每个用例前清空五类规则与自建系统属性。 */
    @Before
    public void setUp() {
        clearAllRules();
        System.clearProperty(DASHBOARD_PROP);
        System.clearProperty(APP_NAME_PROP);
    }

    /** 每个用例后停止插件、清空规则、清理系统属性与临时文件。 */
    @After
    public void tearDown() throws Exception {
        for (SentinelPlugin plugin : plugins) {
            plugin.stop();
        }
        plugins.clear();
        clearAllRules();
        System.clearProperty(DASHBOARD_PROP);
        System.clearProperty(APP_NAME_PROP);
        for (Path file : tempFiles) {
            Files.deleteIfExists(file);
        }
        tempFiles.clear();
    }

    /** 本地模式：改规则文件热生效，且内存规则变更不回写文件。 */
    @Test
    public void localModeHotReadsRuleFileWithoutWriteBack() throws Exception {
        Path file = tempRulesFile(flowRulesJson(0));
        start(localProp(file, 100));
        Assert.assertEquals("启动时应已加载文件规则（QPS=0 命中限流）", "blocked", invoke());

        Files.write(file, flowRulesJson(1000).getBytes(StandardCharsets.UTF_8));
        Thread.sleep(2000);
        Assert.assertEquals("改规则文件后应热生效（QPS=1000 放行）", "ok", invoke());

        FlowRuleManager.loadRules(Collections.singletonList(flowRule(7.0)));
        Assert.assertEquals("本地模式不应回写规则文件", flowRulesJson(1000), read(file));
    }

    /** 本地模式启动幂等：重复启动不抛错，已加载的规则仍生效。 */
    @Test
    public void localModeStartIsIdempotent() throws Exception {
        Path file = tempRulesFile(flowRulesJson(0));
        SentinelPlugin plugin = start(localProp(file, 60000));

        plugin.start();

        Assert.assertEquals("重复启动后规则仍应生效", "blocked", invoke());
    }

    /** 刷新间隔为 0（非正数）时启动期 fail-fast，消息含配置键名与原值。 */
    @Test
    public void refreshMsNonPositiveFailsFast() throws Exception {
        Path file = tempRulesFile("{}");
        try {
            start(localProp(file, 0));
            Assert.fail("refreshMs=0 应抛 IllegalStateException");
        } catch (IllegalStateException expected) {
            Assert.assertTrue("消息应含配置键名，实际：" + expected.getMessage(),
                    expected.getMessage().contains("sentinel.rules.refreshMs"));
            Assert.assertTrue("消息应含原值，实际：" + expected.getMessage(),
                    expected.getMessage().endsWith(": 0"));
        }
    }

    /** 刷新间隔超出 int 范围（3000000000）时启动期 fail-fast，修正配置后可重新装配。 */
    @Test
    public void refreshMsOverflowFailsFast() throws Exception {
        Path file = tempRulesFile("{}");
        Prop prop = localProp(file, 3000000000L);
        try {
            start(prop);
            Assert.fail("refreshMs 超出 int 范围应抛 IllegalStateException");
        } catch (IllegalStateException expected) {
            Assert.assertTrue("消息应含配置键名，实际：" + expected.getMessage(),
                    expected.getMessage().contains("sentinel.rules.refreshMs"));
            Assert.assertTrue("消息应含原值，实际：" + expected.getMessage(),
                    expected.getMessage().endsWith(": 3000000000"));
        }

        // 修正配置后重新装配：失败不留半装配
        prop.getProperties().setProperty("sentinel.rules.refreshMs", "60000");
        SentinelPlugin plugin = new SentinelPlugin(prop);
        plugins.add(plugin);
        plugin.start();
        Assert.assertEquals("修正配置后应能正常装配（无规则即放行）", "ok", invoke());
    }

    /**
     * Dashboard 模式：内存规则变更回写文件，且不启热读。
     *
     * <p>「不启热读」由回写生效反证：规则管理器持有的 property 若是热读数据源的，回写就不会发生；
     * 本地模式的热读行为由 {@link #localModeHotReadsRuleFileWithoutWriteBack()} 正面覆盖，
     * 故无需对 Dashboard 模式做「等待后文件无变化」的时间断言。</p>
     */
    @Test
    public void dashboardModeWritesBackOnRuleChange() throws Exception {
        Path file = tempRulesFile("{}");
        start(dashboardProp(file, "demo-app"));
        Assert.assertEquals("启动后应注入 Dashboard 地址", "127.0.0.1:8858", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("启动后应注入应用名", "demo-app", System.getProperty(APP_NAME_PROP));

        FlowRuleManager.loadRules(Collections.singletonList(flowRule(7.0)));

        String content = read(file);
        Assert.assertTrue("应回写 flowRules，实际：" + content, content.contains("flowRules"));
        Assert.assertTrue("应含资源名，实际：" + content, content.contains(RESOURCE));
    }

    /** 配了 Dashboard 却缺 {@code sentinel.app.name} 时 fail-fast，且不改写系统属性。 */
    @Test
    public void dashboardModeFailsFastWithoutAppName() throws Exception {
        Path file = tempRulesFile("{}");
        System.setProperty(DASHBOARD_PROP, "old:1");
        try {
            start(dashboardProp(file, null));
            Assert.fail("应抛 IllegalStateException");
        } catch (IllegalStateException expected) {
            Assert.assertTrue("消息应含 sentinel.app.name，实际：" + expected.getMessage(),
                    expected.getMessage().contains("sentinel.app.name"));
        }
        Assert.assertEquals("装配失败不得改写系统属性", "old:1", System.getProperty(DASHBOARD_PROP));
    }

    /** 启动失败回滚：注入属性后加载非法规则 JSON 抛错，属性还原且已注册的回写被关闭。 */
    @Test
    public void startFailureRollsBackPropertiesAndWriter() throws Exception {
        Path file = tempRulesFile("not-a-json");
        System.setProperty(DASHBOARD_PROP, "old:1");
        System.setProperty(APP_NAME_PROP, "old-app");
        try {
            start(dashboardProp(file, "demo-app"));
            Assert.fail("非法规则 JSON 应使启动失败");
        } catch (IllegalArgumentException expected) {
            Assert.assertNotNull(expected.getMessage());
        }

        Assert.assertEquals("失败后应还原 Dashboard 地址", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("失败后应还原应用名", "old-app", System.getProperty(APP_NAME_PROP));

        FlowRuleManager.loadRules(Collections.singletonList(flowRule(7.0)));
        Assert.assertEquals("失败后回写应已关闭，不得改写文件", "not-a-json", read(file));
    }

    /** 停止时把注入过的系统属性还原为启动前原值。 */
    @Test
    public void stopRestoresPreviousSystemProperties() throws Exception {
        Path file = tempRulesFile("{}");
        System.setProperty(DASHBOARD_PROP, "old:1");
        System.setProperty(APP_NAME_PROP, "old-app");
        SentinelPlugin plugin = start(dashboardProp(file, "demo-app"));
        Assert.assertEquals("启动后应注入配置值", "127.0.0.1:8858", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("启动后应注入配置值", "demo-app", System.getProperty(APP_NAME_PROP));

        plugin.stop();

        Assert.assertEquals("停止后应还原 Dashboard 地址", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("停止后应还原应用名", "old-app", System.getProperty(APP_NAME_PROP));
    }

    /** 启动前未设置的 Dashboard 系统属性在停止后应被清除。 */
    @Test
    public void stopClearsPropertiesThatWereNotSet() throws Exception {
        Path file = tempRulesFile("{}");
        SentinelPlugin plugin = start(dashboardProp(file, "demo-app"));
        Assert.assertNotNull("启动后应已注入 Dashboard 地址", System.getProperty(DASHBOARD_PROP));

        plugin.stop();

        Assert.assertNull("原本未设置的 Dashboard 地址应被清除", System.getProperty(DASHBOARD_PROP));
        Assert.assertNull("原本未设置的应用名应被清除", System.getProperty(APP_NAME_PROP));
    }

    /** 启动幂等：重复启动不改写启动前原值快照，停止后仍能还原。 */
    @Test
    public void startIsIdempotent() throws Exception {
        Path file = tempRulesFile("{}");
        System.setProperty(DASHBOARD_PROP, "old:1");
        System.setProperty(APP_NAME_PROP, "old-app");
        SentinelPlugin plugin = start(dashboardProp(file, "demo-app"));

        plugin.start();

        Assert.assertEquals("重复启动不应改写注入值", "127.0.0.1:8858", System.getProperty(DASHBOARD_PROP));
        plugin.stop();
        Assert.assertEquals("重复启动不得覆盖启动前原值", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("重复启动不得覆盖启动前原值", "old-app", System.getProperty(APP_NAME_PROP));
    }

    /** 停止幂等：重复停止不再改写已还原的系统属性。 */
    @Test
    public void stopIsIdempotent() throws Exception {
        Path file = tempRulesFile("{}");
        System.setProperty(DASHBOARD_PROP, "old:1");
        System.setProperty(APP_NAME_PROP, "old-app");
        SentinelPlugin plugin = start(dashboardProp(file, "demo-app"));

        plugin.stop();
        plugin.stop();

        Assert.assertEquals("重复停止不得抹掉已还原的原值", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("重复停止不得抹掉已还原的原值", "old-app", System.getProperty(APP_NAME_PROP));
    }

    /** 未启动直接停止无副作用：不动系统属性、不抛异常。 */
    @Test
    public void stopBeforeStartDoesNothing() throws Exception {
        System.setProperty(DASHBOARD_PROP, "old:1");
        SentinelPlugin plugin = new SentinelPlugin(dashboardProp(tempRulesFile("{}"), "demo-app"));

        plugin.stop();

        Assert.assertEquals("未启动时停止不得改动系统属性", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertNull("未启动时停止不得改动系统属性", System.getProperty(APP_NAME_PROP));
    }

    /** 停止后重新启动：属性重新注入、回写重新生效，再次停止仍还原到最初的原值。 */
    @Test
    public void restartAfterStopReassembles() throws Exception {
        Path file = tempRulesFile("{}");
        System.setProperty(DASHBOARD_PROP, "old:1");
        SentinelPlugin plugin = start(dashboardProp(file, "demo-app"));
        plugin.stop();
        Assert.assertEquals("停止后应还原为启动前原值", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertNull("原本未设置的应用名应被清除", System.getProperty(APP_NAME_PROP));

        plugin.start();

        Assert.assertEquals("重新启动应再次注入 Dashboard 地址", "127.0.0.1:8858", System.getProperty(DASHBOARD_PROP));
        Assert.assertEquals("重新启动应再次注入应用名", "demo-app", System.getProperty(APP_NAME_PROP));
        FlowRuleManager.loadRules(Collections.singletonList(flowRule(7.0)));
        Assert.assertTrue("重新启动后回写应重新生效，实际：" + read(file), read(file).contains("flowRules"));

        plugin.stop();
        Assert.assertEquals("再次停止仍应还原为最初原值", "old:1", System.getProperty(DASHBOARD_PROP));
        Assert.assertNull("应用名原本未设置，再次停止后仍应为空", System.getProperty(APP_NAME_PROP));
    }

    /** 构造器拒绝 null 配置源，异常消息固定。 */
    @Test
    public void constructorRejectsNullProp() {
        try {
            new SentinelPlugin(null);
            Assert.fail("prop 为 null 时应抛 IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals("prop 不能为 null", expected.getMessage());
        }
    }

    /** 创建并启动插件，同时登记到用例结束统一停止。 */
    private SentinelPlugin start(Prop prop) {
        SentinelPlugin plugin = new SentinelPlugin(prop);
        plugins.add(plugin);
        plugin.start();
        return plugin;
    }

    /** 本地模式配置：指定规则文件与刷新间隔，不配 Dashboard 地址。 */
    private static Prop localProp(Path file, long refreshMs) {
        Prop prop = new Prop();
        prop.getProperties().setProperty("sentinel.rules.file", file.toString());
        prop.getProperties().setProperty("sentinel.rules.refreshMs", String.valueOf(refreshMs));
        return prop;
    }

    /** Dashboard 模式配置：在本地模式配置上补 Dashboard 地址与可选的 {@code sentinel.app.name}。 */
    private static Prop dashboardProp(Path file, String appName) {
        Prop prop = localProp(file, 60000);
        prop.getProperties().setProperty("sentinel.dashboard.server", "127.0.0.1:8858");
        if (appName != null) {
            prop.getProperties().setProperty("sentinel.app.name", appName);
        }
        return prop;
    }

    /** 创建临时规则文件并登记到用例结束删除。 */
    private Path tempRulesFile(String content) throws Exception {
        Path file = Files.createTempFile("sentinel-rules", ".json");
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
        tempFiles.add(file);
        return file;
    }

    /** 生成只含一条 flowRules 的规则 JSON。 */
    private static String flowRulesJson(double count) {
        return "{\"flowRules\":[{\"resource\":\"" + RESOURCE + "\",\"grade\":" + RuleConstant.FLOW_GRADE_QPS
                + ",\"count\":" + count + "}]}";
    }

    /** 生成一条针对目标资源名的 QPS 限流规则。 */
    private static FlowRule flowRule(double count) {
        FlowRule rule = new FlowRule(RESOURCE);
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(count);
        return rule;
    }

    /** 读取规则文件全文并去除首尾空白。 */
    private static String read(Path file) throws Exception {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8).trim();
    }

    /** 经真实拦截器与真实 Invocation 调用目标方法，返回最终返回值。 */
    private static Object invoke() throws Exception {
        Svc target = new Svc();
        Method m = Svc.class.getMethod("run");
        Callback callback = args -> {
            try {
                return m.invoke(target, args);
            } catch (InvocationTargetException e) {
                Throwable t = e.getTargetException();
                throw t instanceof Exception ? (Exception) t : new RuntimeException(t);
            }
        };
        Invocation inv = new Invocation(target, m, new Object[0], new Interceptor[]{INTERCEPTOR}, callback);
        inv.invoke();
        return inv.getReturnValue();
    }

    /** 以空列表重置五类规则管理器。 */
    private static void clearAllRules() {
        FlowRuleManager.loadRules(new ArrayList<FlowRule>());
        DegradeRuleManager.loadRules(new ArrayList<DegradeRule>());
        SystemRuleManager.loadRules(new ArrayList<SystemRule>());
        ParamFlowRuleManager.loadRules(new ArrayList<ParamFlowRule>());
        AuthorityRuleManager.loadRules(new ArrayList<AuthorityRule>());
    }
}
