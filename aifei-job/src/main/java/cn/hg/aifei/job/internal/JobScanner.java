/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.hg.aifei.job.Job;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * 注解识别、任务名生成与方法签名校验的唯一定义点：把「候选类集合」翻译成「任务定义清单」。
 *
 * <p>只扫被扫到类<b>自身声明</b>的方法（{@code getDeclaredMethods()}）：继承而来的注解方法不注册，避免子类与
 * 父类各自注册导致任务名判重误报；桥方法 / 合成方法直接跳过。任务名判重归 {@link JobRegistry} 构造期，本类不做；
 * 失败一律经 {@link JobErrors} 抛启动期 {@link IllegalArgumentException} 并带定位信息。</p>
 */
public final class JobScanner {

    /** 类全名与方法名之间的分隔符。 */
    private static final String TASK_NAME_SEPARATOR = "#";

    /** 签名规则描述常量，只在错误消息里使用。 */
    private static final String RULE_PUBLIC = "a public instance method";

    private static final String RULE_NON_STATIC = "a non-static method";

    private static final String RULE_VOID = "return type void";

    private static final String RULE_PARAMETERS = "no parameters";

    private final JobContainer container;

    private final CronCalculator cron;

    /** 本次扫描的包清单，只用于「扫不到任务」时的错误消息。 */
    private final List<String> scanPackages;

    /** 创建扫描器（{@code scanPackages} 为 {@code null} 时按空清单处理）。 */
    public JobScanner(JobContainer container, CronCalculator cron, Collection<String> scanPackages) {
        if (container == null || cron == null) {
            throw new NullPointerException("container and cron calculator must not be null");
        }
        this.container = container;
        this.cron = cron;
        this.scanPackages = scanPackages == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(scanPackages));
    }

    /**
     * 取方法对应的任务名（{@code 类全名#方法名}）：事件取值与全部错误消息的定位口径，格式只在此定义。
     *
     * @param method 任务方法
     * @return 任务名；同名重载方法得到相同任务名，随后在任务表构造期按重名判失败（不静默去重）
     */
    public static String taskNameOf(Method method) {
        return method.getDeclaringClass().getName() + TASK_NAME_SEPARATOR + method.getName();
    }

    /**
     * 扫描候选类，产出任务定义清单（空结果即失败）。每个方法的处理顺序即错误优先级：识别注解 → 校验方法签名 →
     * 校验属性并建立触发方式 → 校验 cron 表达式 → 从容器取单例实例。
     *
     * @param candidates 候选类集合；为 {@code null} 视为空集合
     * @return 任务定义清单，保持候选类与方法的反射顺序
     * @throws IllegalArgumentException 签名非法、属性越界或未设置 / 多选、表达式非法、实例取不到或多例、以及一个任务
     *         都没扫到
     */
    public List<JobTask> scan(Collection<Class<?>> candidates) {
        List<JobTask> tasks = new ArrayList<>();
        if (candidates != null) {
            for (Class<?> type : candidates) {
                if (type == null) {
                    continue;
                }
                for (Method method : type.getDeclaredMethods()) {
                    JobTask task = toTask(method);
                    if (task != null) {
                        tasks.add(task);
                    }
                }
            }
        }
        if (tasks.isEmpty()) {
            throw JobErrors.noTaskFound(scanPackages);
        }
        return tasks;
    }

    /** 把单个方法翻译成任务定义；没有 {@link Job} 注解时返回 {@code null}。 */
    private JobTask toTask(Method method) {
        if (method.isSynthetic() || method.isBridge()) {
            return null;
        }
        Job annotation = method.getAnnotation(Job.class);
        if (annotation == null) {
            return null;
        }
        String taskName = taskNameOf(method);
        validateSignature(method, taskName);
        JobTrigger trigger = buildTrigger(annotation, taskName);
        Object instance = JobInstances.requireSingle(container, method.getDeclaringClass(), taskName);
        return new JobTask(taskName, instance, method, trigger);
    }

    /** 校验方法签名：{@code public} 实例方法、非 {@code static}、返回 {@code void}、无参；首个不满足的规则即失败。 */
    private static void validateSignature(Method method, String taskName) {
        int modifiers = method.getModifiers();
        if (!Modifier.isPublic(modifiers)) {
            throw JobErrors.illegalSignature(taskName, RULE_PUBLIC);
        }
        if (Modifier.isStatic(modifiers)) {
            throw JobErrors.illegalSignature(taskName, RULE_NON_STATIC);
        }
        if (method.getReturnType() != void.class) {
            throw JobErrors.illegalSignature(taskName, RULE_VOID);
        }
        if (method.getParameterCount() != 0) {
            throw JobErrors.illegalSignature(taskName, RULE_PARAMETERS);
        }
    }

    /** 按注解建立触发方式并校验：属性规则归 {@link JobTrigger#of}，cron 表达式另经 {@link CronCalculator} 校验。 */
    private JobTrigger buildTrigger(Job annotation, String taskName) {
        JobTrigger trigger = JobTrigger.of(annotation, taskName);
        if (trigger.kind() == JobTrigger.Kind.CRON) {
            cron.validate(trigger.cron(), taskName);
        }
        return trigger;
    }
}
