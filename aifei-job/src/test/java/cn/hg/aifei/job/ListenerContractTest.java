/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import cn.hg.aifei.job.internal.JobEvents;
import cn.hg.aifei.job.internal.JobSchedule;
import cn.hg.aifei.job.internal.JobScheduler;
import cn.hg.aifei.job.internal.JobTask;
import cn.hg.aifei.job.local.QuartzCronCalculator;
import cn.hg.aifei.job.support.EventProbe;
import cn.hg.aifei.job.support.TestJobs;
import cn.hg.aifei.job.support.TestLogs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 监听器契约（线程归属）：{@code STARTED} 先于任务体开始、同任务事件顺序 {@code STARTED → 终态}、
 * 回调异常不影响事件送达与后续触发、回调跑在产生事件的线程上、{@code STARTED} 先于 {@code lastStart} 采样（回调耗时不计入 fixedRate 超时）、双任务并发各自成对。
 *
 * <p>监听器实现 {@link HookedListener} 把全部记录委托给 {@link EventProbe}（复用替身），只额外提供「在回调内阻塞」
 * 「在回调内抛异常」两个钩子——这是<b>行为注入</b>，不是另造一份探针。</p>
 */
public class ListenerContractTest {

    /**
     * 触发间隔，单位毫秒。
     */
    private static final long PERIOD = 20L;

    /**
     * 本类装配过的任务体。
     */
    private final List<TestJobs.Task> bodies = new ArrayList<>();

    /**
     * 未捕获异常收集器。
     */
    private final List<Throwable> uncaught = Collections.synchronizedList(new ArrayList<Throwable>());

    /**
     * 调度器。
     */
    private JobScheduler scheduler;

    /**
     * 事件探针。
     */
    private EventProbe probe;

    /**
     * 用例前的默认未捕获异常处理器。
     */
    private Thread.UncaughtExceptionHandler previousHandler;

    /**
     * 装配空日志工厂。
     */
    @BeforeClass
    public static void beforeClass() {
        TestLogs.install();
    }

    /**
     * 安装未捕获异常收集器。
     */
    @Before
    public void setUp() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                uncaught.add(error);
            }
        });
        probe = new EventProbe();
    }

    /**
     * 释放任务体、停机、还原处理器，并断言无未捕获异常。
     */
    @After
    public void tearDown() {
        for (TestJobs.Task body : bodies) {
            body.unblock();
        }
        if (scheduler != null) {
            scheduler.stop();
        }
        Thread.setDefaultUncaughtExceptionHandler(previousHandler);
        assertTrue("监听器异常必须被隔离，不得外抛，实际收到：" + uncaught, uncaught.isEmpty());
    }

    // ------------------------------------------------------------------ STARTED 先于任务体

    /**
     * {@code STARTED} 先于任务体开始：监听器在 {@code STARTED} 回调内阻塞时，任务体<b>尚未执行</b>。
     */
    @Test
    public void startedCallbackRunsBeforeTaskBody() {
        TestJobs.Task body = new TestJobs.Task();
        bodies.add(body);
        JobTask task = TestJobs.fixedRate(body, "alpha", PERIOD, 0L);
        HookedListener listener = new HookedListener(probe);
        listener.blockOnStarted();
        start(listener, task);

        assertTrue("监听器应已进入 STARTED 回调", listener.awaitStartedCallback(TestJobs.TIMEOUT_MILLIS));
        // 稳定等待：回调正在阻塞，期间任务体若会执行，20ms 量级的调度早已消化。
        TestJobs.stableWait(TestJobs.STABLE_WAIT_MILLIS);
        assertEquals("STARTED 回调返回前任务体不得开始执行", 0, body.runs());

        listener.releaseStartedCallback();
        assertTrue("释放后应跑完任务体", probe.awaitPhase(task.name(), JobEvent.Phase.SUCCESS, 1,
                TestJobs.TIMEOUT_MILLIS));
        assertEquals("任务体应执行一次", 1, body.runs());
    }

    // ------------------------------------------------------------------ 顺序

    /**
     * 同一任务的事件顺序恒为 {@code STARTED → 终态}，连续多轮亦然。
     */
    @Test
    public void eventsArriveInStartedThenTerminalOrder() {
        TestJobs.Task body = new TestJobs.Task();
        bodies.add(body);
        JobTask task = TestJobs.fixedRate(body, "alpha", PERIOD, 0L);
        start(new HookedListener(probe), task);

        assertTrue("应至少完成两轮", probe.awaitPhase(task.name(), JobEvent.Phase.SUCCESS, 2,
                TestJobs.TIMEOUT_MILLIS));
        List<JobEvent.Phase> phases = probe.phasesOf(task.name());
        assertEquals("事件顺序应为 STARTED → 终态 反复", JobEvent.Phase.STARTED, phases.get(0));
        assertEquals(JobEvent.Phase.SUCCESS, phases.get(1));
        assertEquals(JobEvent.Phase.STARTED, phases.get(2));
        assertEquals(JobEvent.Phase.SUCCESS, phases.get(3));
    }

    // ------------------------------------------------------------------ 异常隔离

    /**
     * 监听器抛异常不影响事件送达与后续触发：事件照常分发、任务照常续排、异常不外抛。
     */
    @Test
    public void listenerExceptionDoesNotAffectTriggering() {
        TestJobs.Task body = new TestJobs.Task();
        bodies.add(body);
        JobTask task = TestJobs.fixedRate(body, "alpha", PERIOD, 0L);
        HookedListener listener = new HookedListener(probe);
        listener.throwOnTerminal();
        start(listener, task);

        assertTrue("终态回调抛异常后仍应继续触发",
                listener.awaitTerminalCallbacks(2, TestJobs.TIMEOUT_MILLIS));
        assertTrue("事件仍应正常送达探针", probe.awaitPhase(task.name(), JobEvent.Phase.STARTED, 2,
                TestJobs.TIMEOUT_MILLIS));
        assertTrue("回调抛异常不得影响任务体执行，实际执行 " + body.runs() + " 次", body.runs() >= 2);
        assertTrue("监听器异常不得外抛，实际收到：" + uncaught, uncaught.isEmpty());
    }

    // ------------------------------------------------------------------ 回调线程

    /**
     * 回调同步运行在<b>产生事件的线程</b>上：不是主线程，且同任务 {@code STARTED} 与终态在同一线程。
     */
    @Test
    public void callbackRunsOnProducingThread() {
        TestJobs.Task body = new TestJobs.Task();
        bodies.add(body);
        JobTask task = TestJobs.fixedRate(body, "alpha", PERIOD, 0L);
        start(new HookedListener(probe), task);

        assertTrue("应完成一轮", probe.awaitPhase(task.name(), JobEvent.Phase.SUCCESS, 1,
                TestJobs.TIMEOUT_MILLIS));
        List<Thread> threads = probe.callbackThreads();
        assertNotSame("回调应运行在产生事件的线程，而不是测试主线程", Thread.currentThread(), threads.get(0));
        assertSame("同任务的 STARTED 与终态应在同一执行层线程上串行到达", threads.get(0), threads.get(1));
    }

    // ------------------------------------------------------------------ 监听器耗时与 lastStart 采样

    /**
     * {@code STARTED} 先于 {@code lastStart} 采样：监听器在 {@code STARTED} 回调内的阻塞时间<b>不计入</b>
     * fixedRate 的耗时判定——回调返回后任务体才真正开始，第一轮结束时不产生 {@code SKIPPED}；同时断言
     * {@code STARTED} 事件时间不晚于任务体开始时刻。
     */
    @Test
    public void listenerCostInStartedIsNotCountedAsFixedRateOverdue() {
        TestJobs.Task body = new TestJobs.Task();
        bodies.add(body);
        JobTask task = TestJobs.fixedRate(body, "alpha", PERIOD, 0L);
        HookedListener listener = new HookedListener(probe).blockOnStarted();
        start(listener, task);

        assertTrue("监听器应已进入 STARTED 回调", listener.awaitStartedCallback(TestJobs.TIMEOUT_MILLIS));
        // 稳定等待两倍于稳定窗口（远大于 period）：若 lastStart 在回调之前采样，第一轮结束时下一个计划点早已过去。
        TestJobs.stableWait(2 * TestJobs.STABLE_WAIT_MILLIS);
        listener.releaseStartedCallback();

        assertTrue("释放后应跑完第一轮", probe.awaitPhase(task.name(), JobEvent.Phase.SUCCESS, 1,
                TestJobs.TIMEOUT_MILLIS));
        assertTrue("任务体应已真正开始", body.awaitFirstEntry(TestJobs.TIMEOUT_MILLIS));

        JobEvent started = probe.eventsOf(task.name()).get(0);
        assertEquals("首个事件应为 STARTED", JobEvent.Phase.STARTED, started.phase());
        assertTrue("STARTED 事件时间不得晚于任务体开始时刻，实际事件时间 " + started.triggerTime()
                        + "，任务体开始 " + body.startTime(0),
                started.triggerTime() <= body.startTime(0));
        assertEquals("监听器在 STARTED 回调内的阻塞不得计入 fixedRate 耗时判定", 0,
                probe.count(task.name(), JobEvent.Phase.SKIPPED));
    }

    // ------------------------------------------------------------------ 并发任务

    /**
     * 两个任务并发触发时，监听器仍为每个任务各自保持 {@code STARTED → SUCCESS} 顺序且探针的线程安全收集不丢事件。
     */
    @Test
    public void concurrentTasksKeepPerTaskEventOrder() {
        TestJobs.Task first = new TestJobs.Task();
        TestJobs.Task second = new TestJobs.Task();
        bodies.add(first);
        bodies.add(second);
        JobTask alpha = TestJobs.fixedRate(first, "alpha", PERIOD, 0L);
        JobTask beta = TestJobs.fixedRate(second, "beta", PERIOD, 0L);
        start(new HookedListener(probe), alpha, beta);

        assertTrue("任务 alpha 应至少完成两轮", probe.awaitPhase(alpha.name(), JobEvent.Phase.SUCCESS, 2,
                TestJobs.TIMEOUT_MILLIS));
        assertTrue("任务 beta 应至少完成两轮", probe.awaitPhase(beta.name(), JobEvent.Phase.SUCCESS, 2,
                TestJobs.TIMEOUT_MILLIS));

        for (String name : new String[] {alpha.name(), beta.name()}) {
            List<JobEvent.Phase> phases = probe.phasesOf(name);
            assertTrue("任务 " + name + " 应至少有两轮事件，实际 " + phases, phases.size() >= 4);
            assertEquals("任务 " + name + " 第 1 个事件应为 STARTED", JobEvent.Phase.STARTED, phases.get(0));
            assertEquals("任务 " + name + " 第 2 个事件应为 SUCCESS", JobEvent.Phase.SUCCESS, phases.get(1));
            assertEquals("任务 " + name + " 第 3 个事件应为 STARTED", JobEvent.Phase.STARTED, phases.get(2));
            assertEquals("任务 " + name + " 第 4 个事件应为 SUCCESS", JobEvent.Phase.SUCCESS, phases.get(3));
        }
        assertTrue("两个任务都应真正执行过", first.runs() >= 2 && second.runs() >= 2);
    }

    // ------------------------------------------------------------------ 装配

    /**
     * 手工装配单任务调度内核并启动。
     *
     * @param listener 监听器
     * @param task 任务定义
     */
    private void start(JobListener listener, JobTask... tasks) {
        scheduler = new JobScheduler(TestJobs.config(2, 4), TestJobs.registry(tasks), new JobEvents(listener),
                new JobSchedule(new QuartzCronCalculator()), 500L);
        scheduler.start();
    }

    /**
     * 记录委托给 {@link EventProbe}、并额外提供「回调内阻塞 / 抛异常」两个钩子的监听器。
     */
    private static final class HookedListener implements JobListener {

        /**
         * 事件与回调线程的真实记录方。
         */
        private final EventProbe probe;

        /**
         * 保护 {@link #startedCallbacks} / {@link #terminalCallbacks} 并用于通知的监视器。
         */
        private final Object monitor = new Object();

        /**
         * 已执行的 {@code STARTED} 回调数。
         */
        private int startedCallbacks;

        /**
         * 已执行的终态回调数。
         */
        private int terminalCallbacks;

        /**
         * 是否在首个 {@code STARTED} 回调内阻塞。
         */
        private volatile boolean blockOnStarted;

        /**
         * 是否在终态回调内抛异常。
         */
        private volatile boolean throwOnTerminal;

        /**
         * 首个 {@code STARTED} 回调已进入阻塞点。
         */
        private final CountDownLatch startedEntered = new CountDownLatch(1);

        /**
         * 释放首个 {@code STARTED} 回调的阻塞。
         */
        private final CountDownLatch startedGate = new CountDownLatch(1);

        /**
         * 是否已阻塞过首个 {@code STARTED} 回调。
         */
        private final AtomicBoolean blockedOnce = new AtomicBoolean();

        /**
         * @param probe 事件探针
         */
        HookedListener(EventProbe probe) {
            this.probe = probe;
        }

        /**
         * 让首个 {@code STARTED} 回调阻塞，直到 {@link #releaseStartedCallback()}。
         *
         * @return 本对象，便于链式装配
         */
        HookedListener blockOnStarted() {
            this.blockOnStarted = true;
            return this;
        }

        /**
         * 让每次终态回调都抛异常。
         *
         * @return 本对象，便于链式装配
         */
        HookedListener throwOnTerminal() {
            this.throwOnTerminal = true;
            return this;
        }

        @Override
        public void onEvent(JobEvent event) {
            probe.onEvent(event);
            if (event.phase() == JobEvent.Phase.STARTED) {
                onStarted();
            } else {
                onTerminal();
            }
        }

        /**
         * {@code STARTED} 分支：登记计数，并按需阻塞首个回调。
         */
        private void onStarted() {
            synchronized (monitor) {
                startedCallbacks++;
                monitor.notifyAll();
            }
            if (blockOnStarted && blockedOnce.compareAndSet(false, true)) {
                startedEntered.countDown();
                try {
                    startedGate.await(TestJobs.TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        /**
         * 终态分支：登记计数，并按需抛异常。
         */
        private void onTerminal() {
            synchronized (monitor) {
                terminalCallbacks++;
                monitor.notifyAll();
            }
            if (throwOnTerminal) {
                throw new IllegalStateException("listener boom");
            }
        }

        /**
         * @param timeoutMillis 超时上限
         * @return 是否已进入首个 {@code STARTED} 回调的阻塞点
         */
        boolean awaitStartedCallback(long timeoutMillis) {
            try {
                return startedEntered.await(timeoutMillis, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        /**
         * 释放 {@code STARTED} 回调阻塞。
         */
        void releaseStartedCallback() {
            startedGate.countDown();
        }

        /**
         * @param expected 期望的终态回调数
         * @param timeoutMillis 超时上限
         * @return 是否到达期望值
         */
        boolean awaitTerminalCallbacks(int expected, long timeoutMillis) {
            long deadline = System.currentTimeMillis() + timeoutMillis;
            synchronized (monitor) {
                while (terminalCallbacks < expected) {
                    long remaining = deadline - System.currentTimeMillis();
                    if (remaining <= 0L) {
                        return false;
                    }
                    try {
                        monitor.wait(remaining);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
                return true;
            }
        }
    }
}
