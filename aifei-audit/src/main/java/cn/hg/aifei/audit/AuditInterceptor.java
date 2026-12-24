/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import java.lang.reflect.Method;

/**
 * 采集拦截器（接入构件，非承诺 API）：观察注解方法、按 {@link Audit} 声明产出一条事件，
 * 业务异常先采集失败事件再原样上抛。
 *
 * <p>无字段、无状态，隐式 public 无参构造即唯一样式。必须第一个传入 {@code routes.scan(...)}：
 * 拦截器数组下标 0 即最外层，顺序颠倒时审计完全失效。因无状态，
 * {@code start()} / {@code stop()} 立即对已注册实例生效，无需重新扫描路由。</p>
 */
public final class AuditInterceptor implements Interceptor {

    /**
     * 未标注方法直通放行（不采时钟、不构造事件）；已标注方法在调用完成后采集，业务异常原样上抛。
     *
     * @param inv 调用现场
     * @throws Exception 业务方法原样抛出的异常
     */
    @Override
    public void intercept(Invocation inv) throws Exception {
        Method method = inv.getMethod();
        Audit spec = method == null ? null : method.getAnnotation(Audit.class);
        if (spec == null || AuditPlugin.active() == null) {
            inv.invoke();
            return;
        }
        long startedNanos = AuditKit.startNanos();
        long occurredAt = AuditKit.epochMillis();
        try {
            inv.invoke();
        } catch (Throwable businessFailure) {
            AuditKit.emit(spec, inv.getArgs(), null, businessFailure, occurredAt,
                    AuditKit.elapsedMillis(startedNanos));
            throw businessFailure;
        }
        AuditKit.emit(spec, inv.getArgs(), inv.getReturnValue(), null, occurredAt,
                AuditKit.elapsedMillis(startedNanos));
    }
}
