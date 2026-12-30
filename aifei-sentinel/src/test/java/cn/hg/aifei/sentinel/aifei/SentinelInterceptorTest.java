/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.aifei;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.argument.Argument;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.aifei.core.Para;
import cn.aifei.proxy.Callback;
import cn.aifei.router.Action;
import cn.hg.aifei.sentinel.annotation.SentinelResource;
import cn.hg.aifei.sentinel.spi.SentinelBlockHandler;
import cn.hg.aifei.sentinel.spi.SentinelBlockReason;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import com.alibaba.csp.sentinel.slots.system.SystemBlockException;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * 行为测试：以真实 Invocation（Proxy 路径与 AOP 路径两种构造器）+ 真实 Sentinel 驱动，
 * 覆盖放行透传、限流降级、注解资源名命中 / 回退、封禁原因映射与热点参数实参解析，不启动 HTTP。
 */
public class SentinelInterceptorTest {

    private static final String BLOCKED = "blocked";
    private static final SentinelBlockHandler BLOCK_HANDLER = reason -> BLOCKED;
    private static final SentinelInterceptor INTERCEPTOR = new SentinelInterceptor(BLOCK_HANDLER);

    /** 未加注解的服务：覆盖默认资源名回退路径。 */
    public static class DemoService {
        int indexCalls;
        int blockedCalls;

        /** 被限流的目标方法：资源名为默认「全限定类名#index」。 */
        public String index() {
            indexCalls++;
            return "ok";
        }

        /** 被限流的目标方法：资源名为默认「全限定类名#blocked」。 */
        public String blocked() {
            blockedCalls++;
            return "ok";
        }
    }

    /** 加注解的服务：覆盖注解资源名与空白值回退路径。 */
    public static class AnnotatedService {
        int logicCalls;
        int blankCalls;

        /** 注解 value 非空白：资源名取注解值。 */
        @SentinelResource("unit.logic")
        public String logic() {
            logicCalls++;
            return "ok";
        }

        /** 注解 value 为空白：回退默认资源名。 */
        @SentinelResource("   ")
        public String blank() {
            blankCalls++;
            return "ok";
        }
    }

    /** 热点参数服务（Proxy 路径）：形参不带 @Para，实参由构造期传入。 */
    public static class ParamService {
        int calls;

        /** 被热点参数限流的目标方法。 */
        @SentinelResource("unit.param.hot")
        public String detail(int id) {
            calls++;
            return "ok-" + id;
        }
    }

    /** 热点参数服务（AOP 路径）：形参带 @Para，默认 argsOf 从 Input 按名取值。 */
    public static class AutoParamService {
        int calls;

        /** 形参带 @Para(name)：拦截器执行时实参由默认 argsOf 解析。 */
        @SentinelResource("unit.param.auto")
        public String detail(@Para(name = "id") Integer id) {
            calls++;
            return "ok-" + id;
        }
    }

    /** AOP 路径实参解析边界：无 @Para、类型不支持、同 Class 多方法 @Para 名各不相同。 */
    public static class BoundaryParamService {
        int noParaCalls;
        int unsupportedCalls;
        int idCalls;
        int uidCalls;

        /** 形参无 @Para：取不到实参，热点规则不生效。 */
        @SentinelResource("unit.param.nopara")
        public String noPara(Integer id) {
            noParaCalls++;
            return "ok";
        }

        /** 形参类型不在支持范围（Date）：不参与取值。 */
        @SentinelResource("unit.param.unsupported")
        public String unsupported(@Para(name = "day") Date day) {
            unsupportedCalls++;
            return "ok";
        }

        /** 同 Class 第一个方法：@Para 名为 id。 */
        @SentinelResource("unit.param.iso.id")
        public String byId(@Para(name = "id") Integer id) {
            idCalls++;
            return "ok";
        }

        /** 同 Class 第二个方法：@Para 名为 uid，元数据不得与 byId 串值。 */
        @SentinelResource("unit.param.iso.uid")
        public String byUid(@Para(name = "uid") Integer uid) {
            uidCalls++;
            return "ok";
        }
    }

    /** 自定义封禁异常：Sentinel 扩展点，映射时兜底为流量控制。 */
    private static class CustomBlockException extends BlockException {
        /** @param message 异常消息 */
        CustomBlockException(String message) {
            super(message);
        }
    }

    /** 每个用例前清空规则管理器，避免用例间串扰。 */
    @Before
    public void resetRules() {
        clearRules();
    }

    /** 每个用例后清空规则管理器，避免用例间串扰。 */
    @After
    public void clearRulesAfterCase() {
        clearRules();
    }

    /** 无规则时业务方法被执行且返回值透传。 */
    @Test
    public void testPassThroughWhenNoRule() throws Exception {
        DemoService svc = new DemoService();
        Object ret = invoke(svc, "index");
        Assert.assertEquals("ok", ret);
        Assert.assertEquals(1, svc.indexCalls);
    }

    /** 命中流控规则（QPS=0）时降级返回值被写入、业务未执行。 */
    @Test
    public void testBlockedWhenFlowRuleHit() throws Exception {
        // QPS=0：任何请求都被拒绝
        FlowRule rule = new FlowRule(DemoService.class.getName() + "#blocked");
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(0);
        FlowRuleManager.loadRules(Collections.singletonList(rule));

        DemoService svc = new DemoService();
        Object ret = invoke(svc, "blocked");
        Assert.assertEquals(BLOCKED, ret);       // 降级返回值
        Assert.assertEquals(0, svc.blockedCalls); // 业务未执行
    }

    /** 注解 value 非空白时以该逻辑名为资源名命中规则。 */
    @Test
    public void testAnnotatedResourceNameIsUsed() throws Exception {
        FlowRule rule = new FlowRule("unit.logic");
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(0);
        FlowRuleManager.loadRules(Collections.singletonList(rule));

        AnnotatedService svc = new AnnotatedService();
        Object ret = invoke(svc, "logic");
        Assert.assertEquals(BLOCKED, ret);
        Assert.assertEquals(0, svc.logicCalls);
    }

    /** 注解 value 空白时回退默认资源名命中规则。 */
    @Test
    public void testBlankAnnotationFallsBackToDefault() throws Exception {
        FlowRule rule = new FlowRule(AnnotatedService.class.getName() + "#blank");
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(0);
        FlowRuleManager.loadRules(Collections.singletonList(rule));

        AnnotatedService svc = new AnnotatedService();
        Object ret = invoke(svc, "blank");
        Assert.assertEquals(BLOCKED, ret);
        Assert.assertEquals(0, svc.blankCalls);
    }

    /** 注解资源名解析结果按 Method 缓存，重复解析返回同一实例。 */
    @Test
    public void testAnnotatedResourceNameCached() throws Exception {
        Method m = AnnotatedService.class.getMethod("logic");
        Invocation inv = invocationOf(new AnnotatedService(), m);

        Assert.assertEquals("unit.logic", INTERCEPTOR.resourceOf(inv));
        String cached = INTERCEPTOR.resourceOf(inv);
        Assert.assertSame(cached, INTERCEPTOR.resourceOf(inv));
        Assert.assertTrue(SentinelInterceptor.RESOURCE_CACHE.get(AnnotatedService.class).containsKey(m));
    }

    /** 未标注方法回退的默认资源名同样被缓存。 */
    @Test
    public void testDefaultResourceNameCached() throws Exception {
        Method m = DemoService.class.getMethod("index");
        String expected = DemoService.class.getName() + "#index";
        Invocation inv = invocationOf(new DemoService(), m);

        Assert.assertEquals(expected, INTERCEPTOR.resourceOf(inv));
        String cached = INTERCEPTOR.resourceOf(inv);
        Assert.assertSame(cached, INTERCEPTOR.resourceOf(inv));
        Assert.assertTrue(SentinelInterceptor.RESOURCE_CACHE.get(DemoService.class).containsKey(m));
    }

    /** 多线程并发解析同一 Method 的结果一致。 */
    @Test
    public void testConcurrentResourceNameConsistent() throws Exception {
        Method m = AnnotatedService.class.getMethod("logic");
        final Invocation inv = invocationOf(new AnnotatedService(), m);
        final String[] results = new String[8];
        Thread[] threads = new Thread[results.length];
        for (int i = 0; i < threads.length; i++) {
            final int idx = i;
            threads[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    results[idx] = INTERCEPTOR.resourceOf(inv);
                }
            });
            threads[i].start();
        }
        for (Thread t : threads) {
            t.join();
        }
        for (String r : results) {
            Assert.assertEquals("unit.logic", r);
        }
    }

    /** Proxy 路径实参构造期就位，热点规则命中后业务未执行。 */
    @Test
    public void testParamFlowHitWithMethodArgs() throws Exception {
        paramRule();
        ParamService svc = new ParamService();
        Method m = ParamService.class.getMethod("detail", int.class);
        Callback callback = args -> {
            svc.calls++;
            return "ok";
        };

        Assert.assertEquals(BLOCKED, invokeWithArgs(new SentinelInterceptor(BLOCK_HANDLER), svc, m,
                new Object[]{7}, callback));
        Assert.assertEquals(0, svc.calls);
    }

    /** 覆盖 argsOf 提供实参时热点规则同样命中（自定义实参的逃生口）。 */
    @Test
    public void testParamFlowHitWithOverriddenArgs() throws Exception {
        paramRule();
        ParamService svc = new ParamService();
        Method m = ParamService.class.getMethod("detail", int.class);
        SentinelInterceptor interceptor = new SentinelInterceptor(BLOCK_HANDLER) {
            @Override
            protected Object[] argsOf(Invocation inv) {
                return new Object[]{7};
            }
        };
        Callback callback = args -> {
            svc.calls++;
            return "ok";
        };

        // AOP 路径实参尚未解析，由覆盖的 argsOf 提供实参以命中热点规则
        Assert.assertEquals(BLOCKED, invokeWithArgs(interceptor, svc, m, new Object[]{}, callback));
        Assert.assertEquals(0, svc.calls);
    }

    /** Proxy 路径无实参时热点规则不生效，调用放行（回归保护：不静默拒绝）。 */
    @Test
    public void testParamFlowPassWhenArgsMissing() throws Exception {
        paramRule();
        ParamService svc = new ParamService();
        Method m = ParamService.class.getMethod("detail", int.class);
        Callback callback = args -> {
            svc.calls++;
            return "ok";
        };

        Assert.assertEquals("ok", invokeWithArgs(new SentinelInterceptor(BLOCK_HANDLER), svc, m,
                new Object[]{}, callback));
        Assert.assertEquals(1, svc.calls);
    }

    /** 封禁原因映射：五类内置封禁异常各归其类，自定义子类兜底为流量控制。 */
    @Test
    public void testBlockReasonMapsEachBlockException() {
        Assert.assertEquals(SentinelBlockReason.FLOW, SentinelInterceptor.reasonOf(new FlowException("flow")));
        Assert.assertEquals(SentinelBlockReason.DEGRADE, SentinelInterceptor.reasonOf(new DegradeException("degrade")));
        Assert.assertEquals(SentinelBlockReason.PARAM_FLOW,
                SentinelInterceptor.reasonOf(new ParamFlowException("unit.param.auto", "0")));
        Assert.assertEquals(SentinelBlockReason.SYSTEM,
                SentinelInterceptor.reasonOf(new SystemBlockException("unit.system", "qps")));
        Assert.assertEquals(SentinelBlockReason.AUTHORITY,
                SentinelInterceptor.reasonOf(new AuthorityException("authority")));
        Assert.assertEquals("自定义封禁异常兜底为流量控制", SentinelBlockReason.FLOW,
                SentinelInterceptor.reasonOf(new CustomBlockException("custom")));
    }

    /** AOP 路径默认 argsOf 按 @Para 名从 Input 取实参，热点规则命中且业务未执行。 */
    @Test
    public void testParamFlowAutoReadsParaArgFromInput() throws Exception {
        autoParamRule();
        AutoParamService svc = new AutoParamService();
        Method m = AutoParamService.class.getMethod("detail", Integer.class);
        Invocation inv = aopInvocation(svc, m, inputWithId(7));

        inv.invoke();

        Assert.assertEquals("应按 Input 中的 @Para 实参命中热点规则", BLOCKED, inv.getReturnValue());
        Assert.assertEquals("业务方法不应执行", 0, svc.calls);
    }

    /** AOP 路径 Input 缺 @Para 值时返回空实参：不抛异常，调用放行。 */
    @Test
    public void testParamFlowPassesWhenParaValueMissing() throws Exception {
        autoParamRule();
        AutoParamService svc = new AutoParamService();
        Method m = AutoParamService.class.getMethod("detail", Integer.class);
        Invocation inv = aopInvocation(svc, m, inputWithId(null));

        inv.invoke();

        Assert.assertEquals("缺值时热点规则不生效，业务照常执行", "ok-null", inv.getReturnValue());
        Assert.assertEquals("业务方法应执行一次", 1, svc.calls);
    }

    /** AOP 路径形参无 {@code @Para}：不抛异常，按空实参放行（热点规则不生效）。 */
    @Test
    public void testParamFlowPassesWhenNoParaAnnotation() throws Exception {
        ParamFlowRuleManager.loadRules(Collections.singletonList(paramFlowRule("unit.param.nopara")));
        BoundaryParamService svc = new BoundaryParamService();
        Method m = BoundaryParamService.class.getMethod("noPara", Integer.class);
        Invocation inv = aopInvocationOf(svc, BoundaryParamService.class, m,
                inputReturning(Collections.singletonMap("id", 7)));

        inv.invoke();

        Assert.assertEquals("形参无 @Para 时应放行且不抛异常", "ok", inv.getReturnValue());
        Assert.assertEquals("业务方法应执行一次", 1, svc.noParaCalls);
    }

    /** AOP 路径形参类型不在支持范围（{@code Date}）：Input 有值也不携带实参，放行且不抛异常。 */
    @Test
    public void testParamFlowPassesWhenParamTypeUnsupported() throws Exception {
        ParamFlowRuleManager.loadRules(Collections.singletonList(paramFlowRule("unit.param.unsupported")));
        BoundaryParamService svc = new BoundaryParamService();
        Method m = BoundaryParamService.class.getMethod("unsupported", Date.class);
        Map<String, Object> values = new HashMap<String, Object>();
        values.put("day", new Date());
        Invocation inv = aopInvocationOf(svc, BoundaryParamService.class, m, inputReturning(values));

        inv.invoke();

        Assert.assertEquals("不支持的类型不参与取值，应放行且不抛异常", "ok", inv.getReturnValue());
        Assert.assertEquals("业务方法应执行一次", 1, svc.unsupportedCalls);
    }

    /** 同一 Class 的两个方法 {@code @Para} 名不同：形参元数据按方法隔离，不跨方法串值。 */
    @Test
    public void testParamMetaIsolatedPerMethod() throws Exception {
        ParamFlowRuleManager.loadRules(Arrays.asList(paramFlowRule("unit.param.iso.id"),
                paramFlowRule("unit.param.iso.uid")));
        BoundaryParamService svc = new BoundaryParamService();
        Input input = inputReturning(Collections.singletonMap("id", 7));

        Method idMethod = BoundaryParamService.class.getMethod("byId", Integer.class);
        Invocation idInv = aopInvocationOf(svc, BoundaryParamService.class, idMethod, input);
        idInv.invoke();

        Method uidMethod = BoundaryParamService.class.getMethod("byUid", Integer.class);
        Invocation uidInv = aopInvocationOf(svc, BoundaryParamService.class, uidMethod, input);
        uidInv.invoke();

        Assert.assertEquals("@Para(name=\"id\") 的方法应命中热点规则", BLOCKED, idInv.getReturnValue());
        Assert.assertEquals("byId 业务方法不应执行", 0, svc.idCalls);
        Assert.assertEquals("byUid 的 @Para 名为 uid，Input 无该值应放行（不得复用 byId 的元数据）",
                "ok", uidInv.getReturnValue());
        Assert.assertEquals("byUid 业务方法应执行一次", 1, svc.uidCalls);
    }

    /** 构造 Proxy 路径的热点参数规则（count=0，命中即拒绝，不依赖时间窗口）。 */
    private static void paramRule() {
        ParamFlowRuleManager.loadRules(Collections.singletonList(paramFlowRule("unit.param.hot")));
    }

    /** 构造 AOP 路径的热点参数规则（count=0，paramIdx=0 对齐 @Para 形参）。 */
    private static void autoParamRule() {
        ParamFlowRuleManager.loadRules(Collections.singletonList(paramFlowRule("unit.param.auto")));
    }

    /** 构造一条针对给定资源名的热点参数规则（count=0，paramIdx=0，命中即拒绝）。 */
    private static ParamFlowRule paramFlowRule(String resource) {
        ParamFlowRule rule = new ParamFlowRule(resource);
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(0);
        rule.setParamIdx(0);
        return rule;
    }

    /** 以空列表重置流控与热点参数规则管理器。 */
    private static void clearRules() {
        FlowRuleManager.loadRules(Collections.<FlowRule>emptyList());
        ParamFlowRuleManager.loadRules(Collections.<ParamFlowRule>emptyList());
    }

    /** 经 Proxy 路径 Invocation 调用目标方法并返回返回值。 */
    private static Object invokeWithArgs(SentinelInterceptor interceptor, Object target, Method m,
                                         Object[] args, Callback callback) throws Exception {
        Invocation inv = new Invocation(target, m, args, new Interceptor[]{interceptor}, callback);
        inv.invoke();
        return inv.getReturnValue();
    }

    /** 构造仅用于资源名解析的 Proxy 路径 Invocation。 */
    private static Invocation invocationOf(Object target, Method m) {
        Callback callback = args -> null;
        return new Invocation(target, m, new Object[]{}, new Interceptor[]{}, callback);
    }

    /** 经真实 Interceptor 与 Proxy 路径 Invocation 调用无参方法并返回返回值。 */
    private static Object invoke(Object target, String methodName) throws Exception {
        Method m = target.getClass().getMethod(methodName);
        Callback callback = args -> {
            try {
                return m.invoke(target, args);
            } catch (InvocationTargetException e) {
                Throwable t = e.getTargetException();
                throw t instanceof Exception ? (Exception) t : new RuntimeException(t);
            }
        };
        Invocation inv = new Invocation(target, m, new Object[]{}, new Interceptor[]{INTERCEPTOR}, callback);
        inv.invoke();
        return inv.getReturnValue();
    }

    /**
     * 构造 AOP 路径 Invocation：实参由 Argument 在拦截器链跑完后才解析，
     * 故拦截器进入时 {@code inv.getArgs()} 为 null，须从 Input 取值。
     */
    private static Invocation aopInvocation(AutoParamService target, Method m, Input input) {
        Argument<Input, Output, Integer> argument = new Argument<Input, Output, Integer>() {
            @Override
            public Integer getValue(Input in, Output out) {
                return in.getInt("id");
            }
        };
        Action action = new Action("/unit/param/auto", "/unit/param/auto",
                new Interceptor[]{new SentinelInterceptor(BLOCK_HANDLER)}, AutoParamService.class, m,
                new Argument<?, ?, ?>[]{argument});
        return new Invocation(action, target, input, null);
    }

    /** 用 JDK 动态代理构造 AOP 路径 Input：{@code getInt("id")} 返回给定值，其余方法按返回类型取默认值。 */
    private static Input inputWithId(final Integer id) {
        return (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class},
                (proxy, method, args) -> {
                    if ("getInt".equals(method.getName()) && args != null && args.length == 1
                            && "id".equals(args[0])) {
                        return id;
                    }
                    return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
    }

    /**
     * 构造 AOP 路径 Invocation（按形参个数给占位 Argument）：实参由 Argument 在拦截器链跑完后才解析，
     * 故拦截器进入时 {@code inv.getArgs()} 为 null，须从 Input 取值。
     */
    private static Invocation aopInvocationOf(Object target, Class<?> serviceClass, Method m, Input input) {
        Argument<?, ?, ?>[] arguments = new Argument<?, ?, ?>[m.getParameterTypes().length];
        for (int i = 0; i < arguments.length; i++) {
            arguments[i] = new Argument<Input, Output, Object>() {
                @Override
                public Object getValue(Input in, Output out) {
                    return null;
                }
            };
        }
        Action action = new Action("/unit/param/boundary", "/unit/param/boundary",
                new Interceptor[]{new SentinelInterceptor(BLOCK_HANDLER)}, serviceClass, m, arguments);
        return new Invocation(action, target, input, null);
    }

    /** 构造 AOP 路径 Input：按名返回给定值，其余方法按返回类型取默认值。 */
    private static Input inputReturning(final Map<String, Object> values) {
        return (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[]{Input.class},
                (proxy, method, args) -> {
                    if (args != null && args.length == 1 && args[0] instanceof String
                            && values.containsKey(args[0])) {
                        return values.get(args[0]);
                    }
                    return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
    }
}
