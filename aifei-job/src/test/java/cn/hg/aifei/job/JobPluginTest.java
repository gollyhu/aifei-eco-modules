/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import cn.aifei.aop.AopFactory;
import cn.aifei.aop.AopKit;
import cn.aifei.aop.Singleton;
import cn.aifei.util.Prop;
import cn.hg.aifei.job.aifei.AifeiJobContainer;
import cn.hg.aifei.job.aifei.JobPlugin;
import cn.hg.aifei.job.internal.JobConfig;
import cn.hg.aifei.job.internal.JobStore;
import cn.hg.aifei.job.support.TestLogs;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 装配入口单元测试：生命周期幂等、启动失败后不留半装配状态并可重试、构造期入口校验，以及容器语义（单例判定）
 * 与 aifei 容器的真实映射一致性。
 *
 * <p>全部用例走真实 {@code AopKit} / {@code AopFactory} 与真实扫描器，扫描包固定为 {@code support.plugin}
 * （其中只有一个任务类且首次延迟一小时，用例期间不会真的触发任务体），因此不依赖任何定时等待。</p>
 */
public class JobPluginTest {

    /**
     * 扫描包：只含 {@code PluginTask} 一个任务类。
     */
    private static final String SCAN_PACKAGES = "cn.hg.aifei.job.support.plugin";

    /**
     * 扫描出的唯一任务名。
     */
    private static final String TASK_NAME = "cn.hg.aifei.job.support.plugin.PluginTask#tick";

    /**
     * 用例替换前的 AOP 工厂，结束后恢复，避免污染其它测试类。
     */
    private AopFactory previousFactory;

    /**
     * 本用例装配的插件，用于结束后收敛。
     */
    private JobPlugin plugin;

    /**
     * 预装空日志工厂：启动成功与停机路径都会记录日志，预装后这些路径真实执行且零副作用。
     */
    @BeforeClass
    public static void installNoopLogFactory() {
        TestLogs.install();
    }

    /**
     * 每个用例前清空观测面、换新 AOP 容器（默认值回到出厂态）。
     */
    @Before
    public void isolateEnvironment() {
        JobStore.clear();
        previousFactory = AopKit.get().getAopFactory();
        AopKit.get().setAopFactory(new AopFactory());
        plugin = null;
    }

    /**
     * 收敛：停机（幂等）、清空观测面、还原 AOP 容器。
     */
    @After
    public void restoreEnvironment() {
        if (plugin != null) {
            plugin.stop();
            plugin = null;
        }
        JobStore.clear();
        AopKit.get().setAopFactory(previousFactory);
    }

    // ------------------------------------------------------------------ 入口校验

    /**
     * 构造期拒绝空配置，消息固定。
     */
    @Test
    public void nullPropRejected() {
        try {
            new JobPlugin(null);
            fail("new JobPlugin(null) 应抛出 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertEquals("prop can not be null", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 生命周期

    /**
     * 重复 {@code start()} 不重复装配；重复 {@code stop()} 不报错；停机后观测面为空，可再次启动。
     */
    @Test
    public void startAndStopAreIdempotent() {
        plugin = new JobPlugin(propWithScanPackages());
        plugin.start();
        plugin.start();
        assertEquals("重复 start() 不应改变任务表", Collections.singleton(TASK_NAME), JobKit.names());
        assertTrue("首次触发尚未到点，终态应为空", JobKit.state().isEmpty());
        plugin.stop();
        plugin.stop();
        assertTrue("停机后任务名应清空", JobKit.names().isEmpty());
        assertTrue("停机后终态应清空", JobKit.state().isEmpty());
        plugin.start();
        assertEquals("停机后应可再次启动", Collections.singleton(TASK_NAME), JobKit.names());
    }

    /**
     * 启动失败（缺 {@code job.scan.packages}）后观测面为空且不留半装配状态，补全配置后可再次启动成功。
     */
    @Test
    public void failedStartLeavesNothingAndCanRetry() {
        Prop prop = new Prop();
        plugin = new JobPlugin(prop);
        try {
            plugin.start();
            fail("缺少 job.scan.packages 应抛 JobException");
        } catch (JobException e) {
            assertTrue("消息应含配置键 " + JobConfig.SCAN_PACKAGES_KEY + "，实际：" + e.getMessage(),
                    e.getMessage().contains(JobConfig.SCAN_PACKAGES_KEY));
        }
        assertTrue("启动失败后任务名应为空", JobKit.names().isEmpty());
        assertTrue("启动失败后终态应为空", JobKit.state().isEmpty());
        prop.getProperties().setProperty(JobConfig.SCAN_PACKAGES_KEY, SCAN_PACKAGES);
        plugin.start();
        assertEquals("补全配置后应可启动", Collections.singleton(TASK_NAME), JobKit.names());
    }

    // ------------------------------------------------------------------ 容器语义

    /**
     * 映射到实现类：单例判定先按映射解析出实现类，再取实现类上的 {@link Singleton}，故显式注解覆盖默认值。
     */
    @Test
    public void mappedTypeFollowsAnnotationOnImplementation() {
        AopKit.get().setSingleton(false);
        AopKit.get().addMapping(MappedApi.class, MappedImpl.class);
        assertTrue("映射到实现类后应读到实现的 @Singleton(true)",
                new AifeiJobContainer().isSingleton(MappedApi.class));
    }

    /**
     * 实现类自身带 {@link Singleton} 时注解优先于容器默认值。
     */
    @Test
    public void concreteTypeWithSingletonAnnotationOverridesDefault() {
        AopKit.get().setSingleton(false);
        assertTrue("实现类上的 @Singleton(true) 应覆盖默认值",
                new AifeiJobContainer().isSingleton(MappedImpl.class));
    }

    /**
     * 无 {@link Singleton} 注解时回落容器全局默认值（跟随 {@code AopKit#setSingleton}）。
     */
    @Test
    public void typeWithoutAnnotationFallsBackToContainerDefault() {
        AifeiJobContainer container = new AifeiJobContainer();
        assertTrue("默认值应为单例", container.isSingleton(PlainBean.class));
        AopKit.get().setSingleton(false);
        assertFalse("默认值改为多例后应回落 false", container.isSingleton(PlainBean.class));
    }

    // ------------------------------------------------------------------ 辅助

    /**
     * 构造只含扫描包的配置源。
     *
     * @return 配置源
     */
    private static Prop propWithScanPackages() {
        Prop prop = new Prop();
        prop.getProperties().setProperty(JobConfig.SCAN_PACKAGES_KEY, SCAN_PACKAGES);
        return prop;
    }

    /**
     * 映射分支用的接口。
     */
    public interface MappedApi {
    }

    /**
     * 映射分支的实现类：显式声明单例。
     */
    @Singleton(true)
    public static class MappedImpl implements MappedApi {
    }

    /**
     * 无注解的普通类：用于验证默认值回落。
     */
    public static class PlainBean {
    }
}
