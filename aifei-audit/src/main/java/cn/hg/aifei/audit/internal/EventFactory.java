/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import cn.hg.aifei.audit.AuditEvent;
import java.util.Map;

/**
 * 事件构造唯一实现点（非承诺 API）：以运行期快照预填来源类字段，链上补齐动作与结果，产出不可变事件。
 */
public final class EventFactory {

    private EventFactory() {
    }

    /**
     * 以运行期快照预填来源类字段，返回待补动作与结果的事件构造器。
     *
     * @param rt 运行期快照
     * @return 事件构造器
     */
    public static Builder builder(AuditRuntime rt) {
        AuditConfig config = rt.config();
        String actorId = SafeInvoker.actorId(rt);
        return new Builder(config.module(), config.instance(), actorId,
                actorId == null ? null : SafeInvoker.actorName(rt),
                SafeInvoker.supply(rt.traceIdSupplier()),
                SafeInvoker.supplyObject(rt.terminalSupplier(), "terminal"),
                limitEntry(SafeInvoker.supplyObject(rt.accessSupplier(), "access"), config.maxLength()),
                Clock.epochMillis());
    }

    /**
     * 事件构造链：来源类字段已预填，链上只补动作、结果与异常信息；未设置的字段取缺省值。
     */
    public static final class Builder {

        private final String module;

        private final String serverInstance;

        private final String actorId;

        private final String actorName;

        private final String traceId;

        private final AuditEvent.Terminal terminal;

        private final AuditEvent.Access access;

        private long occurredAt;

        private String action;

        private AuditEvent.ActionType actionType;

        private String desc;

        private String target;

        private String inSummary;

        private String outSummary;

        private AuditEvent.Result result = AuditEvent.Result.SUCCESS;

        private String errorCode;

        private String errorMessage;

        private long elapsedMillis;

        private Map<String, String> extensions;

        private Builder(String module, String serverInstance, String actorId, String actorName,
                        String traceId, AuditEvent.Terminal terminal, AuditEvent.Access access,
                        long occurredAt) {
            this.module = module;
            this.serverInstance = serverInstance;
            this.actorId = actorId;
            this.actorName = actorName;
            this.traceId = traceId;
            this.terminal = terminal;
            this.access = access;
            this.occurredAt = occurredAt;
        }

        /**
         * @param code 动作码
         * @param type 动作类型
         * @param desc 描述；空白归一为 {@code null}
         * @return 自身
         */
        public Builder action(String code, AuditEvent.ActionType type, String desc) {
            this.action = code;
            this.actionType = type;
            this.desc = desc == null || desc.trim().isEmpty() ? null : desc;
            return this;
        }

        /**
         * @param target 目标对象标识
         * @return 自身
         */
        public Builder target(String target) {
            this.target = target;
            return this;
        }

        /**
         * @param inSummary 脱敏后的入参摘要
         * @return 自身
         */
        public Builder inSummary(String inSummary) {
            this.inSummary = inSummary;
            return this;
        }

        /**
         * @param outSummary 返回值摘要
         * @return 自身
         */
        public Builder out(String outSummary) {
            this.outSummary = outSummary;
            return this;
        }

        /**
         * @param extensions 业务私有扩展，null 视同空 map
         * @return 自身
         */
        public Builder extensions(Map<String, String> extensions) {
            this.extensions = extensions;
            return this;
        }

        /**
         * @param occurredAt 发生时刻（epoch 毫秒），缺省为构造器创建时刻
         * @return 自身
         */
        public Builder occurredAt(long occurredAt) {
            this.occurredAt = occurredAt;
            return this;
        }

        /**
         * @param elapsedMillis 耗时毫秒
         * @return 自身
         */
        public Builder elapsed(long elapsedMillis) {
            this.elapsedMillis = elapsedMillis;
            return this;
        }

        /**
         * @param result 结果，缺省 {@code SUCCESS}
         * @return 自身
         */
        public Builder result(AuditEvent.Result result) {
            this.result = result;
            return this;
        }

        /**
         * @param errorCode    错误码
         * @param errorMessage 错误消息
         * @return 自身
         */
        public Builder error(String errorCode, String errorMessage) {
            this.errorCode = errorCode;
            this.errorMessage = errorMessage;
            return this;
        }

        /**
         * @return 已构造完成的事件；事件号在此生成
         */
        public AuditEvent build() {
            // 7 个具名对象：跨组错序由类型系统挡住；组内同类相邻项（ActionInfo 的
            // module / desc / target）仍靠此处唯一构造点约束
            return new AuditEvent(
                    new AuditEvent.Identity(EventIds.next(), occurredAt, traceId),
                    new AuditEvent.Actor(actorId, actorName),
                    new AuditEvent.ActionInfo(action, actionType, module, desc, target),
                    new AuditEvent.Source(terminal, access, serverInstance),
                    new AuditEvent.Outcome(result, errorCode, errorMessage, elapsedMillis),
                    new AuditEvent.Params(inSummary, outSummary),
                    extensions);
        }
    }

    /**
     * 入口原文受摘要长度上限约束：超限按唯一截断实现截断；上限非正时丢入口原文、保留渠道。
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
