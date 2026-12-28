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

import cn.hg.aifei.job.internal.JobRegistry;
import cn.hg.aifei.job.internal.JobTask;
import cn.hg.aifei.job.internal.JobTrigger;
import cn.hg.aifei.job.support.TestLogs;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * 运行期任务表用例（{@code internal.JobRegistry}）：按任务名排序、不可修改与构造期判重。
 */
public class JobRegistryTest {

    /**
     * 任务 A 的任务名。
     */
    private static final String TASK_A = "com.acme.AJob#alpha";

    /**
     * 任务 B 的任务名。
     */
    private static final String TASK_B = "com.acme.BJob#beta";

    /**
     * 任务 C 的任务名。
     */
    private static final String TASK_C = "com.acme.CJob#gamma";

    /**
     * 装配空日志工厂。
     */
    @BeforeClass
    public static void beforeClass() {
        TestLogs.install();
    }

    // ------------------------------------------------------------------ 排序

    /**
     * 任务清单按任务名排序（与插入顺序无关），使排期与日志顺序稳定。
     */
    @Test
    public void tasksAreOrderedByTaskName() {
        JobRegistry registry = new JobRegistry(Arrays.asList(task(TASK_C), task(TASK_B), task(TASK_A)));
        List<JobTask> tasks = registry.tasks();
        assertEquals("应有 3 个任务", 3, tasks.size());
        assertEquals("第 1 个任务名", TASK_A, tasks.get(0).name());
        assertEquals("第 2 个任务名", TASK_B, tasks.get(1).name());
        assertEquals("第 3 个任务名", TASK_C, tasks.get(2).name());
    }

    // ------------------------------------------------------------------ 不可修改

    /**
     * 任务清单不可修改：写入即 {@link UnsupportedOperationException}。
     */
    @Test
    public void tasksIsUnmodifiable() {
        JobRegistry registry = new JobRegistry(Collections.singletonList(task(TASK_A)));
        try {
            registry.tasks().add(task(TASK_B));
            fail("任务清单应为不可修改视图");
        } catch (UnsupportedOperationException expected) {
            // 预期：不可修改视图拒绝写入
        }
    }

    // ------------------------------------------------------------------ 空表

    /**
     * 任务清单为 {@code null} 时按空清单处理。
     */
    @Test
    public void nullTasksIsTreatedAsEmpty() {
        assertTrue("null 任务清单应按空处理", new JobRegistry(null).tasks().isEmpty());
    }

    /**
     * 空任务清单合法：构造成功且任务清单为空。
     */
    @Test
    public void emptyTasksIsAllowed() {
        assertTrue("空任务清单应被接受", new JobRegistry(new ArrayList<JobTask>()).tasks().isEmpty());
    }

    // ------------------------------------------------------------------ 判重

    /**
     * 同一任务名出现两次：构造期失败，消息含任务名并提示检查包嵌套（不静默去重）。
     */
    @Test
    public void duplicateTaskFailsWithTaskName() {
        JobTask task = task(TASK_A);
        try {
            new JobRegistry(Arrays.asList(task, task));
            fail("重复任务名应在任务表构造期抛 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue("消息应含重复的任务名 " + TASK_A + "，实际：" + e.getMessage(),
                    e.getMessage().contains(TASK_A));
            assertTrue("消息应提示检查扫描包嵌套，实际：" + e.getMessage(),
                    e.getMessage().contains("job.scan.packages"));
        }
    }

    /**
     * 两个不同任务名并存时不判重，两个都在清单里。
     */
    @Test
    public void distinctTasksAreBothKept() {
        JobRegistry registry = new JobRegistry(Arrays.asList(task(TASK_A), task(TASK_B)));
        assertEquals("两个不同任务名都应保留", 2, registry.tasks().size());
        assertFalse("任务清单不应为空", registry.tasks().isEmpty());
    }

    // ------------------------------------------------------------------ 辅助方法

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
