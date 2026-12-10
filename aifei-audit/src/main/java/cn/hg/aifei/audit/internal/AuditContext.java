/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import cn.hg.aifei.audit.AuditEvent;
import java.util.Map;

/**
 * 采集现场值对象（非承诺 API）：只承载已取值字段，构造完成即不可变。
 */
public final class AuditContext {

    private final String action;

    private final AuditEvent.ActionType actionType;

    private final String desc;

    private final String module;

    private final String target;

    private final String argsSummary;

    private final String outSummary;

    private final long occurredAt;

    private final long elapsedMillis;

    private final String actorId;

    private final String actorName;

    private final String traceId;

    private final AuditEvent.Terminal terminal;

    private final AuditEvent.Access access;

    private final String serverInstance;

    private final Map<String, String> extensions;

    /**
     * @param action         动作码
     * @param actionType     动作类型
     * @param desc           描述；空白归一为 {@code null}
     * @param module         业务模块
     * @param target         目标对象标识
     * @param argsSummary    入参摘要
     * @param outSummary     返回值摘要
     * @param occurredAt     发生时刻
     * @param elapsedMillis  耗时毫秒
     * @param actorId        操作人 id
     * @param actorName      操作人名
     * @param traceId        链路标识
     * @param terminal       来源终端
     * @param access         访问入口
     * @param serverInstance 服务端实例标识
     * @param extensions     业务私有扩展
     */
    public AuditContext(String action, AuditEvent.ActionType actionType, String desc, String module,
                        String target, String argsSummary, String outSummary, long occurredAt,
                        long elapsedMillis, String actorId, String actorName, String traceId,
                        AuditEvent.Terminal terminal, AuditEvent.Access access,
                        String serverInstance, Map<String, String> extensions) {
        this.action = action;
        this.actionType = actionType;
        this.desc = desc == null || desc.trim().isEmpty() ? null : desc;
        this.module = module;
        this.target = target;
        this.argsSummary = argsSummary;
        this.outSummary = outSummary;
        this.occurredAt = occurredAt;
        this.elapsedMillis = elapsedMillis;
        this.actorId = actorId;
        this.actorName = actorName;
        this.traceId = traceId;
        this.terminal = terminal;
        this.access = access;
        this.serverInstance = serverInstance;
        this.extensions = extensions;
    }

    public String getAction() {
        return action;
    }

    public AuditEvent.ActionType getActionType() {
        return actionType;
    }

    public String getDesc() {
        return desc;
    }

    public String getModule() {
        return module;
    }

    public String getTarget() {
        return target;
    }

    public String getArgsSummary() {
        return argsSummary;
    }

    public String getOutSummary() {
        return outSummary;
    }

    public long getOccurredAt() {
        return occurredAt;
    }

    public long getElapsedMillis() {
        return elapsedMillis;
    }

    public String getActorId() {
        return actorId;
    }

    public String getActorName() {
        return actorName;
    }

    public String getTraceId() {
        return traceId;
    }

    public AuditEvent.Terminal getTerminal() {
        return terminal;
    }

    public AuditEvent.Access getAccess() {
        return access;
    }

    public String getServerInstance() {
        return serverInstance;
    }

    public Map<String, String> getExtensions() {
        return extensions;
    }
}
