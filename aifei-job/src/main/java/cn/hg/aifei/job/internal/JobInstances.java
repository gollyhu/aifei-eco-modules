/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

/**
 * 容器实例获取与多例判定的唯一实现：任务实例与监听器共用同一判定语句，只是两个入口的失败语义不同——任务实例取不到属
 * <b>配置错误</b>（启动失败），监听器取不到属<b>正常</b>（观测为可选设施）返回 {@code null}；两者都认为<b>多例 Bean
 * 是配置错误</b>。
 */
public final class JobInstances {

    /** 禁止创建工具类实例。 */
    private JobInstances() {
    }

    /** 取必需的实例：取不到即启动失败，多例亦启动失败（消息经 {@code taskName} 定位）。 */
    public static <T> T requireSingle(JobContainer container, Class<T> type, String taskName) {
        T instance;
        try {
            instance = container.get(type);
        } catch (RuntimeException e) {
            throw JobErrors.instanceMissing(taskName, type.getName(), e);
        }
        if (instance == null) {
            throw JobErrors.instanceMissing(taskName, type.getName(), null);
        }
        if (!container.isSingleton(type)) {
            throw JobErrors.prototypeBean(taskName, type.getName());
        }
        return instance;
    }

    /** 取可选的实例：取不到返回 {@code null}，多例即启动失败。 */
    public static <T> T optionalSingle(JobContainer container, Class<T> type) {
        T instance;
        try {
            instance = container.get(type);
        } catch (RuntimeException e) {
            return null;
        }
        if (instance == null) {
            return null;
        }
        if (!container.isSingleton(type)) {
            throw JobErrors.prototypeListener(type.getName());
        }
        return instance;
    }
}
