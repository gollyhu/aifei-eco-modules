/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Aop;
import cn.aifei.aop.AopKit;
import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.log.LogFactory;
import cn.aifei.plugin.Plugin;
import cn.hg.aifei.audit.support.AuditTestUtil;
import cn.hg.aifei.audit.support.CountingSink;
import cn.hg.aifei.audit.support.RecordingLogFactory;
import java.lang.reflect.Method;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 装配与生命周期、框架接入形态验收用例：两态生命周期、无落点启动告警、容器唯一注册与拦截器首位要求。
 */
public class LifecycleAndFrameworkTest {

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
     * 清空日志记录。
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
     * 被采集的业务对象。
     */
    public static class Service {

        /**
         * 标注方法。
         *
         * @return 处理结果
         */
        @Audit(action = "order.ok")
        public String ok() {
            return "ok";
        }
    }

    /**
     * 包装型拦截器：推进内层调用后再返回，用于验证拦截器顺序。
     */
    public static class PassThroughInterceptor implements Interceptor {

        /**
         * 推进调用链。
         *
         * @param inv 调用现场
         * @throws Exception 内层异常
         */
        @Override
        public void intercept(Invocation inv) throws Exception {
            inv.invoke();
        }
    }

    /**
     * 否决型拦截器：不推进调用链直接抛异常。
     */
    public static class VetoInterceptor implements Interceptor {

        /**
         * 直接抛异常。
         *
         * @param inv 调用现场
         * @throws Exception 否决异常
         */
        @Override
        public void intercept(Invocation inv) throws Exception {
            throw new IllegalStateException("veto");
        }
    }

    /**
     * {@code start()} → 采集 → {@code stop()} → 再采集；两端重复调用均幂等。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void startCollectStopAndRestartAreIdempotent() throws Exception {
        CountingSink sink = new CountingSink();
        AuditPlugin plugin = AuditTestUtil.start(new AuditPlugin(), sink);
        plugin.start();

        AuditTestUtil.invocation(Service.class, "ok", new Object[0], new AuditInterceptor()).invoke();
        AuditKit.record("order.batch", "b-1");
        Assert.assertEquals("启动后注解与手动手路径均生效", 2, sink.count());

        plugin.stop();
        plugin.stop();
        AuditTestUtil.invocation(Service.class, "ok", new Object[0], new AuditInterceptor()).invoke();
        AuditKit.record("order.batch", "b-2");
        Assert.assertEquals("停止后两路径均不产事件", 2, sink.count());

        plugin.start();
        AuditTestUtil.invocation(Service.class, "ok", new Object[0], new AuditInterceptor()).invoke();
        AuditKit.record("order.batch", "b-3");
        Assert.assertEquals("再次启动后恢复采集", 4, sink.count());
    }

    /**
     * 停旧插件不得清除当前生效插件：后启动者仍可采集。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void stoppingStalePluginKeepsCurrentPluginActive() throws Exception {
        CountingSink sink = new CountingSink();
        AuditPlugin first = AuditTestUtil.start(new AuditPlugin(), sink);
        AuditPlugin second = new AuditPlugin();
        second.start();
        first.stop();

        AuditTestUtil.invocation(Service.class, "ok", new Object[0], new AuditInterceptor()).invoke();
        Assert.assertEquals("停旧插件不得清除当前生效插件", 1, sink.count());
        second.stop();
    }

    /**
     * {@code start()} 时容器内无 {@code AuditSink}：启动恰记一条 WARN，运行期不重复记日志、两路径不产事件。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void startWithoutSinkWarnsOnceAndNeverCollects() throws Exception {
        AuditTestUtil.startWithoutSink(new AuditPlugin());
        Assert.assertEquals("启动恰记一条 WARN", 1, RecordingLogFactory.count("warn"));

        for (int i = 0; i < 3; i++) {
            Invocation inv = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                    new AuditInterceptor());
            inv.invoke();
            Assert.assertEquals("ok", inv.getReturnValue());
            AuditKit.record("order.batch", "b-" + i);
        }
        Assert.assertEquals("运行期不得重复记日志", 1, RecordingLogFactory.count("warn"));
    }

    /**
     * 插件从未 {@code start()} 与「已启动无落点」可观测行为一致：不产事件、不抛异常、不记日志。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void neverStartedBehavesLikeStopped() throws Exception {
        AuditKit.record("order.batch", "never-started");
        Invocation inv = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                new AuditInterceptor());
        inv.invoke();

        Assert.assertEquals("ok", inv.getReturnValue());
        Assert.assertEquals("未启动不记日志", 0, RecordingLogFactory.total());
    }

    /**
     * 同一类型二次注册落点由框架在注册阶段即拒绝。
     */
    @Test
    public void secondSinkRegistrationIsRejectedByFramework() {
        CountingSink first = new CountingSink();
        AopKit.get().addSingletonObject(AuditSink.class, first);

        RuntimeException failure = null;
        try {
            AopKit.get().addSingletonObject(AuditSink.class, new CountingSink());
        } catch (RuntimeException e) {
            failure = e;
        }
        Assert.assertNotNull("同类型二次注册应被框架拒绝", failure);
        Assert.assertTrue("拒绝消息应指明类型已存在: " + failure.getMessage(),
                failure.getMessage().contains("already exists"));
        Assert.assertSame("拒绝后原实例继续生效", first, Aop.get(AuditSink.class));
    }

    /**
     * 接入形态：真实实现 {@code Plugin} / {@code Interceptor}，无参构造，落点经容器探测。
     *
     * @throws Exception 反射失败
     */
    @Test
    public void frameworkInterfacesAndContainerProbeAreReal() throws Exception {
        Assert.assertTrue("AuditPlugin 必须实现 cn.aifei.plugin.Plugin",
                Plugin.class.isAssignableFrom(AuditPlugin.class));
        Assert.assertTrue("AuditInterceptor 必须实现 cn.aifei.aop.Interceptor",
                Interceptor.class.isAssignableFrom(AuditInterceptor.class));
        Method intercept = AuditInterceptor.class.getMethod("intercept", Invocation.class);
        Assert.assertEquals("intercept 声明 throws Exception", Exception.class,
                intercept.getExceptionTypes()[0]);

        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);
        AuditTestUtil.invocation(Service.class, "ok", new Object[0], new AuditInterceptor()).invoke();
        Assert.assertEquals("落点经 Aop.get 容器探测并生效", 1, sink.count());
    }

    /**
     * 拦截器顺序：采集构件在链首才能观察到内层异常；放在链尾时内层直接抛异常、完全不采集。
     *
     * @throws Exception 调用失败
     */
    @Test
    public void interceptorAtHeadObservesInnerFailureWhileAtTailMissesIt() throws Exception {
        CountingSink sink = new CountingSink();
        AuditTestUtil.start(new AuditPlugin(), sink);

        Invocation head = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                new AuditInterceptor(), new PassThroughInterceptor());
        head.invoke();
        Assert.assertEquals("链首采集仍正常产事件", 1, sink.count());

        Invocation tail = AuditTestUtil.invocation(Service.class, "ok", new Object[0],
                new VetoInterceptor(), new AuditInterceptor());
        Throwable caught = null;
        try {
            tail.invoke();
        } catch (Throwable e) {
            caught = e;
        }
        Assert.assertNotNull("内层否决异常应上抛", caught);
        Assert.assertEquals("拦截器位于否决之后则一条都不记", 1, sink.count());
    }
}
