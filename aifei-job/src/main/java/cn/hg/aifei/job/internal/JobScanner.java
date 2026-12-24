/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.hg.aifei.job.Cron;
import cn.hg.aifei.job.FixedDelay;
import cn.hg.aifei.job.FixedRate;
import cn.hg.aifei.job.JobEvent;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * 注解识别与方法签名校验的唯一定义点：把「候选类集合」翻译成「任务定义清单」。
 *
 * <p>只扫被扫到类<b>自身声明</b>的方法（{@code getDeclaredMethods()}）：继承而来的注解方法不注册，避免子类与
 * 父类各自注册导致任务名判重误报；桥方法 / 合成方法直接跳过。任务名判重归 {@link JobStore} 构造期，本类不做；
 * 失败一律经 {@link JobErrors} 抛启动期异常并带定位信息。</p>
 */
public final class JobScanner {

    /** 签名规则描述常量，只在错误消息里使用。 */
    private static final String RULE_PUBLIC = "a public instance method";

    private static final String RULE_NON_STATIC = "a non-static method";

    private static final String RULE_VOID = "return type void";

    private static final String RULE_PARAMETERS = "parameters () or (JobEvent)";

    /** 触发注解简单名，只在错误消息里使用。 */
    private static final String NAME_CRON = "Cron";

    private static final String NAME_FIXED_RATE = "FixedRate";

    private static final String NAME_FIXED_DELAY = "FixedDelay";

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
     * 扫描候选类，产出任务定义清单（空结果即失败）。每个方法的处理顺序即错误优先级：识别触发注解 → 多注解即失败 →
     * 校验方法签名 → 校验属性并建立触发方式 → 校验 cron 表达式 → 从容器取单例实例。
     *
     * @param candidates 候选类集合；为 {@code null} 视为空集合
     * @return 任务定义清单，保持候选类与方法的反射顺序
     * @throws cn.hg.aifei.job.JobException 多触发注解、签名非法、属性越界、表达式非法、实例取不到或多例、以及一个任务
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

    /** 把单个方法翻译成任务定义；不是任务方法（无触发注解）时返回 {@code null}。 */
    private JobTask toTask(Method method) {
        if (method.isSynthetic() || method.isBridge()) {
            return null;
        }
        // 三个触发注解各只读一次，识别、多注解报错与建触发方式共用同一批取值
        Cron cronAnnotation = method.getAnnotation(Cron.class);
        FixedRate rateAnnotation = method.getAnnotation(FixedRate.class);
        FixedDelay delayAnnotation = method.getAnnotation(FixedDelay.class);
        List<String> annotations = triggerNames(cronAnnotation, rateAnnotation, delayAnnotation);
        if (annotations.isEmpty()) {
            return null;
        }
        String taskName = JobNames.of(method);
        if (annotations.size() > 1) {
            throw JobErrors.multipleTriggers(taskName, annotations);
        }
        validateSignature(method, taskName);
        JobTrigger trigger = buildTrigger(cronAnnotation, rateAnnotation, delayAnnotation, taskName);
        Object instance = JobInstances.requireSingle(container, method.getDeclaringClass(), taskName);
        return new JobTask(taskName, instance, method, trigger);
    }

    /** 收集方法上的触发注解简单名（无触发注解时为空列表）。 */
    private static List<String> triggerNames(Cron cronAnnotation, FixedRate rateAnnotation,
            FixedDelay delayAnnotation) {
        List<String> names = new ArrayList<>(3);
        if (cronAnnotation != null) {
            names.add(NAME_CRON);
        }
        if (rateAnnotation != null) {
            names.add(NAME_FIXED_RATE);
        }
        if (delayAnnotation != null) {
            names.add(NAME_FIXED_DELAY);
        }
        return names;
    }

    /** 校验方法签名：{@code public} 实例方法、非 {@code static}、返回 {@code void}、参数为 {@code ()} 或 {@code (JobEvent)}；首个不满足的规则即失败。 */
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
        if (!hasValidParameters(method)) {
            throw JobErrors.illegalSignature(taskName, RULE_PARAMETERS);
        }
    }

    /** 判定参数形态是否为 {@code ()} 或 {@code (JobEvent)}。 */
    private static boolean hasValidParameters(Method method) {
        int count = method.getParameterCount();
        if (count == 0) {
            return true;
        }
        return count == 1 && method.getParameterTypes()[0] == JobEvent.class;
    }

    /** 按注解建立触发方式并校验：属性越界归 {@link JobTrigger} 的工厂，cron 表达式另经 {@link CronCalculator} 校验。 */
    private JobTrigger buildTrigger(Cron cronAnnotation, FixedRate rateAnnotation, FixedDelay delayAnnotation,
            String taskName) {
        if (cronAnnotation != null) {
            JobTrigger trigger = JobTrigger.cron(cronAnnotation.value(), taskName);
            cron.validate(trigger.cron(), taskName);
            return trigger;
        }
        if (rateAnnotation != null) {
            return JobTrigger.fixedRate(rateAnnotation.period(), rateAnnotation.initialDelay(), taskName);
        }
        return JobTrigger.fixedDelay(delayAnnotation.delay(), delayAnnotation.initialDelay(), taskName);
    }
}
