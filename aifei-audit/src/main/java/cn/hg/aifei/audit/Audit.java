/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 采集声明：标注在业务方法上，方法每次执行产出一条审计事件。
 *
 * <p>注解属性只接受字面量（不支持表达式），且必须在运行期可读（{@code RUNTIME}）。
 * 动态目标标识由 {@link AuditKit#record(String, String)} 的 {@code desc} 承载。</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audit {

    /**
     * 动作码，必填且不得为空白；空白动作码在运行期隔离告警且不产事件。
     *
     * @return 动作码
     */
    String action();

    /**
     * 人读描述，缺省为空串；空白归一为 {@code null}。
     *
     * @return 描述
     */
    String desc() default "";

    /**
     * 是否记录本方法入参摘要；缺省不记录。
     *
     * @return 记录入参摘要为 {@code true}
     */
    boolean args() default false;

    /**
     * 不记录原文的参数位（0-based 下标）；越界下标在采集期忽略、不抛错。
     *
     * @return 脱敏参数位，缺省为空数组
     */
    int[] mask() default {};

    /**
     * 动作类型，只能显式声明；缺省兜底 {@code OTHER}，不由动作码推导。
     *
     * @return 动作类型
     */
    AuditEvent.ActionType type() default AuditEvent.ActionType.OTHER;

    /**
     * 是否记录本方法返回值摘要；业务失败时不记录。
     *
     * @return 记录返回值摘要为 {@code true}
     */
    boolean out() default false;
}
