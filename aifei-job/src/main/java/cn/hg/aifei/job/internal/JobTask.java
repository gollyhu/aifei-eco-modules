/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * 任务定义（不可变）：一个「业务方法 + 一个触发方式」的组合；实例取自容器（代理对象，事务与日志生效），方法与
 * 触发方式在扫描期已校验，故本类运行期不做校验、只负责调用。业务异常<b>不在本类吞掉</b>：统一由调用方解包
 * {@link InvocationTargetException} 后作为事件原因分发。
 */
public final class JobTask {

    /** 任务名，格式为「类全名#方法名」。 */
    private final String name;

    /** 任务所在类的实例（容器取出的代理对象）。 */
    private final Object instance;

    private final Method method;

    private final JobTrigger trigger;

    /** 创建任务定义。 */
    public JobTask(String name, Object instance, Method method, JobTrigger trigger) {
        this.name = name;
        this.instance = instance;
        this.method = method;
        this.trigger = trigger;
    }

    /** @return 任务名，格式为「类全名#方法名」 */
    public String name() {
        return name;
    }

    /** @return 触发方式 */
    public JobTrigger trigger() {
        return trigger;
    }

    /**
     * 调用任务体：扫描期已保证方法无参，故直接调用。
     *
     * @throws InvocationTargetException 任务体自身抛出异常时被包装在此，由调用方解包后作为事件原因
     * @throws ReflectiveOperationException 方法不可访问等反射故障；扫描期已校验 {@code public}，正常不会出现
     */
    public void invoke() throws ReflectiveOperationException {
        method.invoke(instance);
    }
}
