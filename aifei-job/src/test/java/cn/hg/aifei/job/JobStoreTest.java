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
import static org.junit.Assert.fail;

import cn.hg.aifei.job.internal.JobStore;
import cn.hg.aifei.job.internal.JobTask;
import cn.hg.aifei.job.internal.JobTrigger;
import cn.hg.aifei.job.support.TestLogs;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 运行期任务表用例（{@code internal.JobStore}）：终态记账、静态安装通道与判重。
 *
 * <p><b>记账口径</b>（{@link JobStore#record(JobEvent)} / {@link JobStore#snapshot()}）：只收终态、后写覆盖先写、
 * 快照每次新实例且不可修改、按任务名排序。「只收终态」是 {@code state()} 观测口径的实现依据：
 * {@link JobEvent.Phase#STARTED} 既不覆盖也不清除上一次终态，因此<b>执行中的任务不会从观测面消失</b>；
 * 从未产生终态的任务不会出现。</p>
 *
 * <p><b>安装通道</b>（{@link JobStore#install(JobStore)} / {@link JobStore#clear()}）：安装覆盖、清除幂等、
 * 并发只读不抛。并发用例只用 {@link CountDownLatch} + {@link ExecutorService} 与<b>宽松超时</b>（5s），
 * <b>不使用</b> {@code Thread.sleep}：读线程与写线程通过启动闸门同时放行，读线程跑固定轮次后退出，
 * 断言「无任何异常逃出」与「在超时内完成」。</p>
 */
public class JobStoreTest {

    /**
     * 任务 A 的任务名。
     */
    private static final String TASK_A = "com.acme.AJob#alpha";

    /**
     * 任务 B 的任务名。
     */
    private static final String TASK_B = "com.acme.BJob#beta";

    /**
     * 用例统一使用的触发时间，epoch 毫秒。
     */
    private static final long TIME = 1609430400000L;

    /**
     * 第一组安装中的任务名。
     */
    private static final String FIRST = "com.acme.FirstJob#run";

    /**
     * 第二组安装中的任务名。
     */
    private static final String SECOND = "com.acme.SecondJob#run";

    /**
     * 并发只读的线程数。
     */
    private static final int READER_COUNT = 4;

    /**
     * 每个读线程的轮次。
     */
    private static final int READER_ROUNDS = 500;

    /**
     * 主线程安装 / 清除的轮次。
     */
    private static final int WRITER_ROUNDS = 200;

    /**
     * 并发用例的宽松超时，单位秒。
     */
    private static final long TIMEOUT_SECONDS = 5L;

    /**
     * 被测运行期任务表（空任务清单）。
     */
    private JobStore store;

    /**
     * 装配空日志工厂。
     */
    @BeforeClass
    public static void beforeClass() {
        TestLogs.install();
    }

    /**
     * 每例自建任务表并回到「未安装」状态，保证用例独立。
     */
    @Before
    public void setUp() {
        JobStore.clear();
        store = new JobStore(null);
    }

    /**
     * 每例结束后清除安装。
     */
    @After
    public void tearDown() {
        JobStore.clear();
    }

    // ------------------------------------------------------------------ 只收终态

    /**
     * {@code STARTED} 被忽略：从未有终态的任务不出现在快照里。
     */
    @Test
    public void startedIsIgnored() {
        store.record(event(TASK_A, JobEvent.Phase.STARTED, null));
        assertEquals("STARTED 不应进入状态记录", 0, store.snapshot().size());
    }

    /**
     * 三种终态都能记账。
     */
    @Test
    public void allTerminalPhasesAreRecorded() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        store.record(event(TASK_B, JobEvent.Phase.SKIPPED, null));
        store.record(event("com.acme.CJob#gamma", JobEvent.Phase.FAILED, new IllegalStateException("boom")));
        Map<String, JobEvent> snapshot = store.snapshot();
        assertEquals("应记录 3 个任务的终态", 3, snapshot.size());
        assertSame("SUCCESS 应被记录", JobEvent.Phase.SUCCESS, snapshot.get(TASK_A).phase());
        assertSame("SKIPPED 应被记录", JobEvent.Phase.SKIPPED, snapshot.get(TASK_B).phase());
        assertSame("FAILED 应被记录", JobEvent.Phase.FAILED,
                snapshot.get("com.acme.CJob#gamma").phase());
    }

    /**
     * 同一任务后写的终态覆盖先写的：状态是「最近一次终态」，不是历史。
     */
    @Test
    public void laterTerminalOverwritesEarlier() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        store.record(event(TASK_A, JobEvent.Phase.FAILED, new IllegalStateException("boom"), TIME + 50L));
        Map<String, JobEvent> snapshot = store.snapshot();
        assertEquals("同一任务只保留一条", 1, snapshot.size());
        assertSame("应保留后写的阶段", JobEvent.Phase.FAILED, snapshot.get(TASK_A).phase());
        assertEquals("应保留后写的事件时间", TIME + 50L, snapshot.get(TASK_A).triggerTime());
    }

    /**
     * {@code STARTED} 不覆盖也不清除上一次终态：执行中的任务保留上一次结果的可见性。
     */
    @Test
    public void startedDoesNotClearPreviousTerminal() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        store.record(event(TASK_A, JobEvent.Phase.STARTED, null, TIME + 10L));
        Map<String, JobEvent> snapshot = store.snapshot();
        assertEquals("执行中的任务不应从观测面消失", 1, snapshot.size());
        assertSame("应保留上一次终态", JobEvent.Phase.SUCCESS, snapshot.get(TASK_A).phase());
        assertEquals("应保留上一次终态的时间", TIME, snapshot.get(TASK_A).triggerTime());
    }

    /**
     * {@code null} 事件被忽略且不抛异常。
     */
    @Test
    public void nullEventIsIgnored() {
        store.record(null);
        assertEquals("null 事件不应记账", 0, store.snapshot().size());
    }

    // ------------------------------------------------------------------ 快照实例与不可修改

    /**
     * 每次 {@code snapshot()} 都返回<b>新的 {@code Map}</b>。
     */
    @Test
    public void snapshotReturnsNewMapEachCall() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        Map<String, JobEvent> first = store.snapshot();
        Map<String, JobEvent> second = store.snapshot();
        assertNotSame("两次快照应是不同 Map 实例", first, second);
        assertEquals("两次快照内容应一致", first.keySet(), second.keySet());
    }

    /**
     * 每次 {@code snapshot()} 的 value 也是<b>新的 {@link JobEvent} 实例</b>，不暴露内部记录。
     */
    @Test
    public void snapshotReturnsNewEventInstances() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        JobEvent first = store.snapshot().get(TASK_A);
        JobEvent second = store.snapshot().get(TASK_A);
        assertNotSame("快照的 value 应是新实例", first, second);
        assertEquals("两个实例的任务名一致", first.taskName(), second.taskName());
        assertEquals("两个实例的事件时间一致", first.triggerTime(), second.triggerTime());
        assertSame("两个实例的阶段一致", first.phase(), second.phase());
    }

    /**
     * 快照不可修改：写入即 {@link UnsupportedOperationException}。
     */
    @Test
    public void snapshotIsUnmodifiable() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        Map<String, JobEvent> snapshot = store.snapshot();
        try {
            snapshot.put(TASK_B, event(TASK_B, JobEvent.Phase.SUCCESS, null));
            fail("快照应为不可修改视图");
        } catch (UnsupportedOperationException expected) {
            // 预期：不可修改视图拒绝写入
        }
    }

    /**
     * 快照与后续记账解耦：取过快照之后的新终态不改变旧快照。
     */
    @Test
    public void snapshotIsDetachedFromLaterRecords() {
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        Map<String, JobEvent> before = store.snapshot();
        store.record(event(TASK_A, JobEvent.Phase.FAILED, new IllegalStateException("boom"), TIME + 50L));
        assertSame("旧快照不应被后续记账改动", JobEvent.Phase.SUCCESS, before.get(TASK_A).phase());
        assertEquals("旧快照不应被后续记账改动", TIME, before.get(TASK_A).triggerTime());
        assertSame("新快照应反映最新终态", JobEvent.Phase.FAILED, store.snapshot().get(TASK_A).phase());
    }

    // ------------------------------------------------------------------ 排序

    /**
     * 快照按任务名排序（与插入顺序无关），使观测面与日志顺序稳定。
     */
    @Test
    public void snapshotIsOrderedByTaskName() {
        store.record(event("com.acme.CJob#gamma", JobEvent.Phase.SUCCESS, null));
        store.record(event(TASK_B, JobEvent.Phase.SUCCESS, null));
        store.record(event(TASK_A, JobEvent.Phase.SUCCESS, null));
        List<String> keys = new ArrayList<>(store.snapshot().keySet());
        assertEquals("应按任务名升序排列", 3, keys.size());
        assertEquals("第 1 个任务名", TASK_A, keys.get(0));
        assertEquals("第 2 个任务名", TASK_B, keys.get(1));
        assertEquals("第 3 个任务名", "com.acme.CJob#gamma", keys.get(2));
    }

    // ------------------------------------------------------------------ 安装与覆盖

    /**
     * 再次安装覆盖既有安装：观测面立即切换到新一组数据。
     */
    @Test
    public void installOverridesPreviousInstallation() {
        JobStore.install(new JobStore(Arrays.asList(task(FIRST))));
        assertEquals("首次安装后应看到 1 个任务", 1, JobStore.installedNames().size());
        assertTrue("首次安装后应含 FIRST", JobStore.installedNames().contains(FIRST));

        JobStore second = new JobStore(Arrays.asList(task(SECOND)));
        second.record(JobEvent.of(SECOND, 1609430400000L, JobEvent.Phase.SUCCESS, null));
        JobStore.install(second);

        Set<String> names = JobStore.installedNames();
        assertEquals("再次安装应覆盖既有安装", 1, names.size());
        assertTrue("覆盖后应只剩 SECOND，实际：" + names, names.contains(SECOND));
        Map<String, JobEvent> state = JobStore.installedSnapshot();
        assertEquals("覆盖后状态记录应来自新安装", 1, state.size());
        assertTrue("覆盖后状态记录应含 SECOND", state.containsKey(SECOND));
    }

    /**
     * 安装空任务表也是合法安装：观测面为空但不抛异常。
     */
    @Test
    public void installEmptyStoreIsAllowed() {
        JobStore.install(new JobStore(null));
        assertTrue("空任务表安装后 names() 应为空", JobStore.installedNames().isEmpty());
        assertTrue("空任务表安装后 snapshot() 应为空", JobStore.installedSnapshot().isEmpty());
    }

    // ------------------------------------------------------------------ 清除幂等

    /**
     * 清除幂等：连续多次清除不抛异常，且观测面保持为空。
     */
    @Test
    public void clearIsIdempotent() {
        JobStore.install(new JobStore(Arrays.asList(task(FIRST))));
        JobStore.clear();
        JobStore.clear();
        JobStore.clear();
        assertTrue("多次清除后 names() 应为空", JobStore.installedNames().isEmpty());
        assertTrue("多次清除后 snapshot() 应为空", JobStore.installedSnapshot().isEmpty());
    }

    /**
     * 从未安装即清除也是安全的。
     */
    @Test
    public void clearBeforeInstallIsSafe() {
        JobStore.clear();
        assertTrue("未安装即清除后 names() 应为空", JobStore.installedNames().isEmpty());
        assertTrue("未安装即清除后 snapshot() 应为空", JobStore.installedSnapshot().isEmpty());
    }

    // ------------------------------------------------------------------ 并发只读

    /**
     * 并发只读与「安装 / 清除」交错发生时不抛异常、不死锁。
     */
    @Test
    public void concurrentReadsNeverThrow() throws Exception {
        final JobStore shared = new JobStore(Arrays.asList(task(FIRST), task(SECOND)));
        shared.record(JobEvent.of(FIRST, 1609430400000L, JobEvent.Phase.SUCCESS, null));

        final CountDownLatch start = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(READER_COUNT);
        final Queue<Throwable> failures = new ConcurrentLinkedQueue<>();
        ExecutorService readers = Executors.newFixedThreadPool(READER_COUNT);
        try {
            for (int i = 0; i < READER_COUNT; i++) {
                readers.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            start.await();
                            for (int round = 0; round < READER_ROUNDS; round++) {
                                JobStore.installedNames();
                                JobStore.installedSnapshot();
                            }
                        } catch (Throwable t) {
                            failures.add(t);
                        } finally {
                            done.countDown();
                        }
                    }
                });
            }
            start.countDown();
            for (int round = 0; round < WRITER_ROUNDS; round++) {
                JobStore.install(shared);
                JobStore.clear();
            }
            assertTrue("并发只读应在 " + TIMEOUT_SECONDS + "s 内完成",
                    done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            readers.shutdownNow();
            assertTrue("线程池应能收敛", readers.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
        assertTrue("并发只读不得抛异常，实际：" + failures, failures.isEmpty());
    }

    // ------------------------------------------------------------------ 辅助方法

    /**
     * @param taskName 任务名
     * @param phase 阶段
     * @param error 故障原因
     * @return 事件快照
     */
    private static JobEvent event(String taskName, JobEvent.Phase phase, Throwable error) {
        return event(taskName, phase, error, TIME);
    }

    /**
     * @param taskName 任务名
     * @param phase 阶段
     * @param error 故障原因
     * @param triggerTime 触发时间
     * @return 事件快照
     */
    private static JobEvent event(String taskName, JobEvent.Phase phase, Throwable error, long triggerTime) {
        return JobEvent.of(taskName, triggerTime, phase, error);
    }

    /**
     * 构造一个只用于占位的任务定义（任务表只读取其任务名）。
     *
     * @param name 任务名
     * @return 任务定义
     */
    private static JobTask task(String name) {
        try {
            Method method = SampleJob.class.getDeclaredMethod("tick");
            return new JobTask(name, new SampleJob(), method, JobTrigger.fixedRate(1000L, 0L, name));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("测试用任务方法缺失", e);
        }
    }

    /**
     * 占位任务类。
     */
    private static final class SampleJob {

        /**
         * 任务方法。
         */
        public void tick() {
        }
    }
}
