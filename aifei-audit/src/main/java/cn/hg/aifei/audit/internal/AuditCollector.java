/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import cn.hg.aifei.audit.Audit;
import cn.hg.aifei.audit.AuditEvent;
import java.util.Map;

/**
 * 采集编排唯一入口（非承诺 API）：注解路径与手动埋点共用同一事件构造、同一落点、同一隔离策略。
 *
 * <p>注解路径只认 {@link AuditInvocation} 端口（框架调用现场由接入层适配），入参与返回值只能在
 * {@code proceed()} 之后读取，故采集落在 {@code proceed()} 返回之后或业务异常捕获处；业务异常先记录再原样上抛。
 * 采集本身（事件构造）异常由 {@link SafeInvoker#capture} 吞并，落点交付按 {@link SafeInvoker#deliver} 的
 * fail-fast / 业务异常优先口径处理。</p>
 */
public final class AuditCollector {

    private AuditCollector() {
    }

    /**
     * 注解路径。
     *
     * @param inv 调用现场端口
     * @throws Exception 业务方法原样抛出的异常（或 fail-fast 下的落点异常）
     */
    public static void intercept(AuditInvocation inv) throws Exception {
        Audit spec = AuditAnnotations.of(inv.method());
        AuditRuntime rt = AuditHolder.snapshot();
        if (spec == null || rt == null || rt.sink() == null) {
            inv.proceed();
            return;
        }

        long startNanos = Clock.startNanos();
        long occurredAt = Clock.epochMillis();
        try {
            inv.proceed();
        } catch (Throwable businessFailure) {
            record(rt, spec, inv, occurredAt, startNanos, businessFailure);
            throw businessFailure;
        }
        record(rt, spec, inv, occurredAt, startNanos, null);
    }

    /**
     * 手动埋点路径：入参与返回值摘要恒空、耗时恒 {@code 0}、目标对象只能由调用方给出。
     *
     * @param action       动作码
     * @param actionType   动作类型
     * @param desc         描述
     * @param target       目标对象标识
     * @param result       结果
     * @param errorCode    错误码
     * @param errorMessage 错误消息
     * @param extensions   业务私有扩展，可为 null
     * @throws cn.hg.aifei.audit.AuditException 插件未启动或已停止
     */
    public static void manual(String action, AuditEvent.ActionType actionType, String desc,
                              String target, AuditEvent.Result result, String errorCode,
                              String errorMessage, Map<String, String> extensions) {
        AuditRuntime rt = AuditHolder.snapshot();
        if (rt == null) {
            throw AuditErrors.notStarted();
        }
        if (rt.sink() == null) {
            return;
        }
        AuditEvent event = SafeInvoker.capture(() -> EventFactory.builder(rt)
                .action(action, actionType, desc).target(target)
                .extensions(extensions).result(result)
                .error(errorCode, errorMessage)
                .build());
        if (event != null) {
            SafeInvoker.deliver(rt, event, false);
        }
    }

    /**
     * 注解路径的「采集 + 交付」单点：先构造事件（构造异常吞并、本次不产事件），再交付落点。
     */
    private static void record(AuditRuntime rt, Audit spec, AuditInvocation inv, long occurredAt,
                               long startNanos, Throwable businessFailure) {
        AuditEvent event = SafeInvoker.capture(
                () -> build(rt, spec, inv, occurredAt, startNanos, businessFailure));
        if (event != null) {
            SafeInvoker.deliver(rt, event, businessFailure != null);
        }
    }

    private static AuditEvent build(AuditRuntime rt, Audit spec, AuditInvocation inv,
                                    long occurredAt, long startNanos, Throwable businessFailure) {
        AuditConfig config = rt.config();
        String inSummary = config.argsEnabled() || spec.args()
                ? Truncator.summary(inv.args(), spec.mask(), config.argsMaxLength())
                : null;
        String outSummary = (config.outEnabled() || spec.out()) && businessFailure == null
                ? Truncator.out(inv.returnValue(), config.outMaxLength())
                : null;
        AuditEvent.Result result = ResultPolicy.resolve(businessFailure, inv.returnValue(),
                spec.action(), rt.judge());
        return EventFactory.builder(rt)
                .action(spec.action(), spec.type(), spec.desc())
                .inSummary(inSummary).out(outSummary).occurredAt(occurredAt)
                .elapsed(Clock.elapsedMillis(startNanos)).result(result)
                .error(ResultPolicy.errorCode(businessFailure, result),
                        businessFailure == null ? null : businessFailure.getMessage())
                .build();
    }
}
