/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import java.util.Collection;

/**
 * 配置、注解、扫描与容器校验的启动期失败消息唯一生产点：这些启动期失败一律经本类的静态方法构造并抛出。
 *
 * <p>两处构造期参数校验不走本类、直接 {@code new IllegalArgumentException}：{@code JobPlugin} 的 {@code prop == null}
 * （{@code "prop can not be null"}）与 {@code JobScheduler} 的 {@code shutdownTimeoutMillis < 0}
 * （{@code "shutdownTimeoutMillis must be >= 0"}）。</p>
 *
 * <p>方法<b>返回</b>异常对象而不是直接抛出，便于调用方决定是否附带 {@code cause}。消息一律携带定位信息（任务名即
 * 「类全名#方法名」、配置键名与原值、表达式原文），文本用英文与仓库其它模块一致。</p>
 */
public final class JobErrors {

    /** 禁止创建工具类实例。 */
    private JobErrors() {
    }

    /** 配置项取值非法：消息含键名、原值与期望规则。 */
    public static IllegalArgumentException configInvalid(String key, Object value, String rule) {
        return new IllegalArgumentException("job config '" + key + "' is invalid: " + value
                + ", required: " + rule);
    }

    /** 配置项取值非法并携带根因（如数值解析失败）；消息口径同三参版。 */
    public static IllegalArgumentException configInvalid(String key, Object value, String rule, Throwable cause) {
        return new IllegalArgumentException("job config '" + key + "' is invalid: " + value
                + ", required: " + rule, cause);
    }

    /** 扫描包配置缺失、为空或含空项：消息含键名与原值。 */
    public static IllegalArgumentException scanPackagesEmpty(String key, String raw) {
        return new IllegalArgumentException("job config '" + key
                + "' must be a comma separated package list without blank item, but was: " + raw);
    }

    /** 扫描包内没有任何任务方法：消息列出全部扫描包。 */
    public static IllegalArgumentException noTaskFound(Collection<String> scanPackages) {
        return new IllegalArgumentException("no job task found in scan packages: " + scanPackages);
    }

    /** 任务方法签名非法（非 {@code public}、{@code static}、有返回值或有参数）。 */
    public static IllegalArgumentException illegalSignature(String taskName, String rule) {
        return new IllegalArgumentException("illegal job method " + taskName + ", required: " + rule);
    }

    /** 任务方法一个触发属性都没设置：消息含任务名与三个属性名。 */
    public static IllegalArgumentException noTrigger(String taskName) {
        return new IllegalArgumentException("job method " + taskName
                + " must declare exactly one of cron, fixedRate, fixedDelay");
    }

    /** 同一方法声明了多个触发属性（含 cron 与 initialDelay 组合冲突）：消息列出属性名。 */
    public static IllegalArgumentException multipleTriggers(String taskName, Collection<String> attributes) {
        return new IllegalArgumentException("job method " + taskName
                + " declares multiple trigger attributes: " + attributes);
    }

    /** cron 表达式非法：消息含方法全名与表达式原文，底层解析异常作 {@code cause}。 */
    public static IllegalArgumentException illegalCron(String taskName, String expression, Throwable cause) {
        return new IllegalArgumentException("illegal cron expression for job method " + taskName
                + ": " + expression, cause);
    }

    /** 触发属性越界：消息含属性名、属性取值与期望规则。 */
    public static IllegalArgumentException illegalParameter(String taskName, String parameter, long value,
            String rule) {
        return new IllegalArgumentException("illegal trigger parameter '" + parameter + "' = " + value
                + " for job method " + taskName + ", required: " + rule);
    }

    /** 任务实例从容器取不到：消息含任务名与类全名，容器抛出的异常作 {@code cause}。 */
    public static IllegalArgumentException instanceMissing(String taskName, String typeName, Throwable cause) {
        String message = "can not get the instance of " + typeName + " for job method " + taskName
                + ", register it as a bean first";
        return cause == null ? new IllegalArgumentException(message) : new IllegalArgumentException(message, cause);
    }

    /** 任务所在类是多例 Bean：消息含任务名与类全名。 */
    public static IllegalArgumentException prototypeBean(String taskName, String typeName) {
        return new IllegalArgumentException("job method " + taskName + " is declared on a prototype bean: " + typeName
                + ", job tasks must be singleton beans");
    }

    /** 监听器是多例 Bean：消息含监听器实现类全名。 */
    public static IllegalArgumentException prototypeListener(String typeName) {
        return new IllegalArgumentException("job listener " + typeName + " must be a singleton bean");
    }

    /** 同一任务名被注册两次（多个扫描包存在包含关系导致重复扫描）：消息含任务名并提示检查包嵌套。 */
    public static IllegalArgumentException duplicateTask(String taskName) {
        return new IllegalArgumentException("duplicate job task: " + taskName
                + ", check the tree of job.scan.packages for nested packages");
    }
}
