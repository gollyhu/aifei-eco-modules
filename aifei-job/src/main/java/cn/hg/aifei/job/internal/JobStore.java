/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.hg.aifei.job.JobEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 运行期任务表的唯一定义点：任务清单、最近终态记账与 {@code JobKit} 的静态取用通道。
 *
 * <p>任务清单构造期插入并判重、之后只读；同一任务名出现两次即启动失败、不静默去重（多个扫描包存在包含关系时同一方法
 * 会被扫多次，静默去重会掩盖配置冗余），并<b>按任务名排序</b>暴露使观测面与日志顺序稳定。终态只收 {@code SUCCESS} /
 * {@code FAILED} / {@code SKIPPED}，{@code STARTED} 直接忽略（故既不覆盖也不清除上一次终态）；快照每次都是新的不可变
 * {@code Map} 与新的 {@link JobEvent} 值，不暴露内部记录实例、不返回活视图；记账与取快照同步。静态取用通道在未安装
 * （未启动）或已清除（已停机）时返回<b>空集合且不抛异常</b>——本模块对「门面未装配即失败」的唯一有意让步，只覆盖两个
 * 只读取用方法。</p>
 */
public final class JobStore {

    /** 安装与清除共用的锁。 */
    private static final Object LOCK = new Object();

    /** 当前装配的运行期任务表；未安装时为 {@code null}。 */
    private static JobStore current;

    private final List<JobTask> ordered;

    private final Set<String> names;

    /** 任务名到最近一次终态快照的映射，按任务名排序。 */
    private final Map<String, JobEvent> terminal = new TreeMap<>();

    /**
     * 建立运行期任务表并在插入期判重（{@code tasks} 为 {@code null} 视为空清单）。
     *
     * @throws cn.hg.aifei.job.JobException 同一任务名出现两次
     */
    public JobStore(Collection<JobTask> tasks) {
        TreeMap<String, JobTask> map = new TreeMap<>();
        if (tasks != null) {
            for (JobTask task : tasks) {
                if (map.put(task.name(), task) != null) {
                    throw JobErrors.duplicateTask(task.name());
                }
            }
        }
        this.ordered = Collections.unmodifiableList(new ArrayList<>(map.values()));
        this.names = Collections.unmodifiableSet(new LinkedHashSet<>(map.keySet()));
    }

    /** @return 不可变的、按任务名排序的任务清单 */
    public List<JobTask> tasks() {
        return ordered;
    }

    /** @return 不可变的、按任务名排序的任务名集合 */
    public Set<String> names() {
        return names;
    }

    /** 记录一次终态；{@code event} 或 {@code phase} 为 {@code null}、以及 {@code Phase.STARTED} 一律忽略。 */
    public synchronized void record(JobEvent event) {
        if (event == null || event.phase() == null) {
            return;
        }
        if (event.phase() == JobEvent.Phase.STARTED) {
            return;
        }
        terminal.put(event.taskName(), event);
    }

    /**
     * 取最近一次终态快照：key 为任务名、value 为复制的 {@link JobEvent} 新实例，返回新的不可变映射（无记录时为空映射）。
     */
    public synchronized Map<String, JobEvent> snapshot() {
        Map<String, JobEvent> snapshot = new TreeMap<>();
        for (Map.Entry<String, JobEvent> entry : terminal.entrySet()) {
            JobEvent value = entry.getValue();
            snapshot.put(entry.getKey(), JobEvent.of(value.taskName(), value.triggerTime(),
                    value.phase(), value.error()));
        }
        return Collections.unmodifiableMap(snapshot);
    }

    /** 安装当前运行期任务表，覆盖既有安装。 */
    public static void install(JobStore store) {
        synchronized (LOCK) {
            current = store;
        }
    }

    /** 清除安装；清除后取用立即返回空集合。 */
    public static void clear() {
        synchronized (LOCK) {
            current = null;
        }
    }

    /** @return 已安装任务表的任务名集合；未安装时返回空集合 */
    public static Set<String> installedNames() {
        synchronized (LOCK) {
            if (current == null) {
                return Collections.emptySet();
            }
            return current.names();
        }
    }

    /** @return 已安装任务表的终态快照；未安装时返回空映射 */
    public static Map<String, JobEvent> installedSnapshot() {
        synchronized (LOCK) {
            if (current == null) {
                return Collections.emptyMap();
            }
            return current.snapshot();
        }
    }
}
