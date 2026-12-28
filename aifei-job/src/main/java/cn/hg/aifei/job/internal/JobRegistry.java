/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

/**
 * 运行期任务表（只读）唯一定义点。
 *
 * <p>任务清单构造期插入并判重、之后只读：同一任务名出现两次即启动失败、不静默去重（多个扫描包存在包含关系时
 * 同一方法会被扫多次，静默去重会掩盖配置冗余），并<b>按任务名排序</b>暴露使排期与日志顺序稳定。</p>
 */
public final class JobRegistry {

    private final List<JobTask> ordered;

    /**
     * 建立任务表并在插入期判重（{@code tasks} 为 {@code null} 视为空清单）。
     *
     * @param tasks 任务定义
     * @throws IllegalArgumentException 同一任务名出现两次
     */
    public JobRegistry(Collection<JobTask> tasks) {
        TreeMap<String, JobTask> map = new TreeMap<>();
        if (tasks != null) {
            for (JobTask task : tasks) {
                if (map.put(task.name(), task) != null) {
                    throw JobErrors.duplicateTask(task.name());
                }
            }
        }
        this.ordered = Collections.unmodifiableList(new ArrayList<>(map.values()));
    }

    /** @return 不可变的、按任务名排序的任务清单 */
    public List<JobTask> tasks() {
        return ordered;
    }
}
