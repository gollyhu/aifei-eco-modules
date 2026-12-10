/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import cn.hg.aifei.audit.AuditEvent;
import java.util.Collections;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 采集编排唯一入口（非承诺 API）：注解路径与手动埋点共用同一事件构造、同一落点、同一隔离策略。
 *
 * <p>注解路径只认 {@link AuditInvocation} 端口（框架调用现场由接入层适配），入参与返回值只能在
 * {@code proceed()} 之后读取，故采集全部落在 {@code finally}；业务异常先记录再原样上抛。</p>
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
        final AuditAnnotations.ActionSpec spec = AuditAnnotations.of(inv.method());
        final AuditRuntime rt = AuditHolder.snapshot();
        if (spec == null || rt == null || rt.sink() == null) {
            inv.proceed();
            return;
        }

        final long startNanos = Clock.startNanos();
        final long occurredAt = Clock.epochMillis();
        final Throwable[] failure = new Throwable[1];
        try {
            inv.proceed();
        } catch (Throwable t) {
            failure[0] = t;
            throw t;
        } finally {
            final AuditInvocation invocation = inv;
            AuditEvent event = SafeInvoker.capture(new Supplier<AuditEvent>() {
                @Override
                public AuditEvent get() {
                    return build(rt, spec, invocation, occurredAt, startNanos, failure[0]);
                }
            });
            if (event != null) {
                SafeInvoker.deliver(rt, event, failure[0] != null);
            }
        }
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
        final AuditRuntime rt = AuditHolder.snapshot();
        if (rt == null) {
            throw AuditErrors.notStarted();
        }
        if (rt.sink() == null) {
            return;
        }
        final String actionCode = action;
        final AuditEvent.ActionType type = actionType;
        final String description = desc;
        final String targetId = target;
        final AuditEvent.Result finalResult = result;
        final String code = errorCode;
        final String message = errorMessage;
        final Map<String, String> extra = extensions;
        AuditEvent event = SafeInvoker.capture(new Supplier<AuditEvent>() {
            @Override
            public AuditEvent get() {
                return buildManual(rt, actionCode, type, description, targetId, finalResult, code,
                        message, extra);
            }
        });
        if (event != null) {
            SafeInvoker.deliver(rt, event, false);
        }
    }

    private static AuditEvent build(AuditRuntime rt, AuditAnnotations.ActionSpec spec, AuditInvocation inv,
                                    long occurredAt, long startNanos, Throwable businessFailure) {
        AuditConfig config = rt.config();
        String action = spec.getAction();
        String actorId = SafeInvoker.actorId(rt);
        String actorName = actorId == null ? null : SafeInvoker.actorName(rt);
        String argsSummary = config.argsEnabled() || spec.isArgs()
                ? Truncator.summary(inv.args(), spec.getMask(), config.maxLength())
                : null;
        String outSummary = (config.outEnabled() || spec.isOut()) && businessFailure == null
                ? Truncator.out(inv.returnValue(), config.outMaxLength())
                : null;
        AuditEvent.Result result = ResultPolicy.resolve(businessFailure, inv.returnValue(), action, rt.judge());
        AuditEvent.Access access = limitEntry(SafeInvoker.supplyObject(rt.accessSupplier(), "access"),
                config.maxLength());
        AuditContext ctx = new AuditContext(action, spec.getActionType(), spec.getDesc(), config.module(),
                null, argsSummary, outSummary, occurredAt, Clock.elapsedMillis(startNanos), actorId,
                actorName, SafeInvoker.supply(rt.traceIdSupplier()),
                SafeInvoker.supplyObject(rt.terminalSupplier(), "terminal"),
                access,
                config.instance(), Collections.<String, String>emptyMap());
        String errorMessage = businessFailure == null ? null : businessFailure.getMessage();
        return EventFactory.of(ctx, result, ResultPolicy.errorCode(businessFailure, result), errorMessage);
    }

    private static AuditEvent buildManual(AuditRuntime rt, String action, AuditEvent.ActionType actionType,
                                          String desc, String target, AuditEvent.Result result,
                                          String errorCode, String errorMessage,
                                          Map<String, String> extensions) {
        AuditConfig config = rt.config();
        String actorId = SafeInvoker.actorId(rt);
        String actorName = actorId == null ? null : SafeInvoker.actorName(rt);
        AuditContext ctx = new AuditContext(action, actionType, desc, config.module(), target, null, null,
                Clock.epochMillis(), 0L, actorId, actorName, SafeInvoker.supply(rt.traceIdSupplier()),
                SafeInvoker.supplyObject(rt.terminalSupplier(), "terminal"),
                limitEntry(SafeInvoker.supplyObject(rt.accessSupplier(), "access"), config.maxLength()),
                config.instance(), extensions);
        return EventFactory.of(ctx, result, errorCode, errorMessage);
    }

    /**
     * 入口原文受摘要长度上限约束：超限按唯一截断实现截断；上限非正时不记入口（不留入参占位符）；
     * 入口为空时保持 {@code null}，不凭空造值。
     *
     * @param access    已取值的访问入口，可为 null
     * @param maxLength 摘要长度上限
     * @return 归一后的访问入口
     */
    private static AuditEvent.Access limitEntry(AuditEvent.Access access, int maxLength) {
        if (access == null || access.getEntry() == null) {
            return access;
        }
        if (maxLength <= 0) {
            return new AuditEvent.Access(access.getChannel(), null);
        }
        return new AuditEvent.Access(access.getChannel(), Truncator.truncate(access.getEntry(), maxLength));
    }
}
