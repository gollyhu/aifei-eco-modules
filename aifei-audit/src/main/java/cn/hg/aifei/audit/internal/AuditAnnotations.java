/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import cn.hg.aifei.audit.Audit;
import java.lang.reflect.Method;

/**
 * 注解属性读取唯一实现点（非承诺 API）：调用期反射读，不建运行期索引（无共享可变状态、无清理面）。
 *
 * <p>直接返回注解实例：JDK 注解代理不可变，数组属性每次返回新副本，无需另建属性快照。</p>
 */
public final class AuditAnnotations {

    private AuditAnnotations() {
    }

    /**
     * @param method 被拦截的方法
     * @return 方法上的 {@link Audit} 注解；方法为 null 或未标注时为 {@code null}
     */
    public static Audit of(Method method) {
        if (method == null) {
            return null;
        }
        return method.getAnnotation(Audit.class);
    }
}
