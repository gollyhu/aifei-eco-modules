/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 审计事件：21 个要素平铺持有，构造完成即不可变，可直接交付落点。
 *
 * <p>唯一构造器按语义分为 6 个分类值对象 + 扩展 map 共 7 参；6 个分类值对象只作构造参数载体，
 * 事件自身仍是 21 个 {@code final} 字段与一一对应的只读 getter，不设分组访问器。</p>
 *
 * <p>不覆写 {@code equals} / {@code hashCode}：事件是流水记录，无业务等价语义。</p>
 */
public final class AuditEvent {

    /**
     * 结果二值枚举；作为事件字段的承载类型，不计入根包顶层类型。
     */
    public enum Result {
        SUCCESS("成功"),
        FAILURE("失败");

        private final String label;

        /**
         * 保存可读名。
         *
         * @param label 可读名
         */
        Result(String label) {
            this.label = label;
        }

        /**
         * @return 失败为 {@code true}
         */
        public boolean isFailure() {
            return this == FAILURE;
        }

        /**
         * @return 稳定机器码（与常量名逐字一致，统计 / 检索 / 落库唯一键，封版后不得变更）
         */
        public String code() {
            return name();
        }

        /**
         * @return 简体中文可读名（仅展示）
         */
        public String label() {
            return label;
        }
    }

    /**
     * 动作类型（闭集）：只能显式声明，不由动作码推导。
     */
    public enum ActionType {
        LOGIN("登录"),
        LOGOUT("登出"),
        QUERY("查询"),
        CREATE("新增"),
        UPDATE("修改"),
        DELETE("删除"),
        EXPORT("导出"),
        IMPORT("导入"),
        GRANT("授权"),
        REVOKE("权限回收"),
        OTHER("其他");

        private final String label;

        /**
         * 保存可读名。
         *
         * @param label 可读名
         */
        ActionType(String label) {
            this.label = label;
        }

        /**
         * @return 稳定机器码（与常量名逐字一致，统计 / 检索 / 落库唯一键，封版后不得变更）
         */
        public String code() {
            return name();
        }

        /**
         * @return 简体中文可读名（仅展示）
         */
        public String label() {
            return label;
        }
    }

    /**
     * 访问渠道（闭集）：渠道由接入方给出，业务不可扩。
     */
    public enum Channel {
        WEB_CONSOLE("Web 控制台"),
        MOBILE("移动端"),
        MINI_PROGRAM("小程序"),
        OPEN_API("开放 API"),
        BATCH_JOB("批量任务"),
        MQ_CONSUMER("消息消费"),
        SCHEDULER("定时任务"),
        OTHER("其他");

        private final String label;

        /**
         * 保存可读名。
         *
         * @param label 可读名
         */
        Channel(String label) {
            this.label = label;
        }

        /**
         * @return 稳定机器码（与常量名逐字一致，统计 / 检索 / 落库唯一键，封版后不得变更）
         */
        public String code() {
            return name();
        }

        /**
         * @return 简体中文可读名（仅展示）
         */
        public String label() {
            return label;
        }
    }

    /**
     * 来源终端值对象：7 个子项全可空，构造完成即不可变。
     */
    public static final class Terminal {

        private final String ip;

        private final String browser;

        private final String browserVersion;

        private final String os;

        private final String deviceId;

        private final String appVersion;

        private final String userAgent;

        /**
         * @param ip             客户端 IP，可空
         * @param browser        浏览器名，可空
         * @param browserVersion 浏览器版本，可空
         * @param os             操作系统，可空
         * @param deviceId       设备标识，可空
         * @param appVersion     客户端版本，可空
         * @param userAgent      User-Agent 原文，可空
         */
        public Terminal(String ip, String browser, String browserVersion, String os,
                        String deviceId, String appVersion, String userAgent) {
            this.ip = ip;
            this.browser = browser;
            this.browserVersion = browserVersion;
            this.os = os;
            this.deviceId = deviceId;
            this.appVersion = appVersion;
            this.userAgent = userAgent;
        }

        /**
         * @return 客户端 IP，可空
         */
        public String getIp() {
            return ip;
        }

        /**
         * @return 浏览器名，可空
         */
        public String getBrowser() {
            return browser;
        }

        /**
         * @return 浏览器版本，可空
         */
        public String getBrowserVersion() {
            return browserVersion;
        }

        /**
         * @return 操作系统，可空
         */
        public String getOs() {
            return os;
        }

        /**
         * @return 设备标识，可空
         */
        public String getDeviceId() {
            return deviceId;
        }

        /**
         * @return 客户端版本，可空
         */
        public String getAppVersion() {
            return appVersion;
        }

        /**
         * @return User-Agent 原文，可空
         */
        public String getUserAgent() {
            return userAgent;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Terminal{ip=" + ip + ",browser=" + browser + ",browserVersion=" + browserVersion
                    + ",os=" + os + ",deviceId=" + deviceId + ",appVersion=" + appVersion
                    + ",userAgent=" + userAgent + "}";
        }
    }

    /**
     * 访问入口值对象：渠道 + 具体入口，构造完成即不可变。
     */
    public static final class Access {

        private final Channel channel;

        private final String entry;

        /**
         * @param channel 访问渠道，不得为 null
         * @param entry   具体入口；空白归一为 {@code null}
         * @throws IllegalArgumentException channel 为 null
         */
        public Access(Channel channel, String entry) {
            if (channel == null) {
                throw new IllegalArgumentException("channel 不能为 null");
            }
            this.channel = channel;
            this.entry = entry == null || entry.trim().isEmpty() ? null : entry;
        }

        /**
         * @return 访问渠道
         */
        public Channel getChannel() {
            return channel;
        }

        /**
         * @return 具体入口，可空
         */
        public String getEntry() {
            return entry;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Access{channel=" + channel.code() + ",entry=" + entry + "}";
        }
    }

    /**
     * 标识、归属与时间分组：事件号、发生时刻、链路标识、租户标识，构造完成即不可变。
     */
    public static final class Identity {

        private final String eventId;

        private final long occurredAt;

        private final String traceId;

        private final String tenantId;

        /**
         * @param eventId    事件号，不得为空白
         * @param occurredAt 发生时刻（epoch 毫秒）
         * @param traceId    链路标识，可空
         * @param tenantId   租户标识，可空（不做空白归一或非空校验）
         * @throws IllegalArgumentException eventId 为 null 或空白
         */
        public Identity(String eventId, long occurredAt, String traceId, String tenantId) {
            if (eventId == null || eventId.trim().isEmpty()) {
                throw new IllegalArgumentException("eventId 不能为空白");
            }
            this.eventId = eventId;
            this.occurredAt = occurredAt;
            this.traceId = traceId;
            this.tenantId = tenantId;
        }

        /**
         * @return 事件号
         */
        public String getEventId() {
            return eventId;
        }

        /**
         * @return 发生时刻（epoch 毫秒）
         */
        public long getOccurredAt() {
            return occurredAt;
        }

        /**
         * @return 链路标识，可空
         */
        public String getTraceId() {
            return traceId;
        }

        /**
         * @return 租户标识，可空
         */
        public String getTenantId() {
            return tenantId;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Identity{eventId=" + eventId + ",occurredAt=" + occurredAt
                    + ",traceId=" + traceId + ",tenantId=" + tenantId + "}";
        }
    }

    /**
     * 主体分组：操作人标识与名称，全可空，构造完成即不可变。
     */
    public static final class Actor {

        private final String actorId;

        private final String actorName;

        /**
         * @param actorId   操作人 id，可空
         * @param actorName 操作人名，可空
         */
        public Actor(String actorId, String actorName) {
            this.actorId = actorId;
            this.actorName = actorName;
        }

        /**
         * @return 操作人 id，可空
         */
        public String getActorId() {
            return actorId;
        }

        /**
         * @return 操作人名，可空
         */
        public String getActorName() {
            return actorName;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Actor{actorId=" + actorId + ",actorName=" + actorName + "}";
        }
    }

    /**
     * 动作分组：动作码、动作类型、业务模块、描述、目标对象，构造完成即不可变。
     */
    public static final class ActionInfo {

        private final String action;

        private final ActionType actionType;

        private final String module;

        private final String desc;

        private final String target;

        /**
         * @param action     动作码，不得为空白
         * @param actionType 动作类型，不得为 null
         * @param module     业务模块，可空
         * @param desc       描述，可空
         * @param target     目标对象标识，可空
         * @throws IllegalArgumentException action 为空白，或 actionType 为 null
         */
        public ActionInfo(String action, ActionType actionType, String module, String desc,
                          String target) {
            if (action == null || action.trim().isEmpty()) {
                throw new IllegalArgumentException("action 不能为空白");
            }
            if (actionType == null) {
                throw new IllegalArgumentException("actionType 不能为 null");
            }
            this.action = action;
            this.actionType = actionType;
            this.module = module;
            this.desc = desc;
            this.target = target;
        }

        /**
         * @return 动作码
         */
        public String getAction() {
            return action;
        }

        /**
         * @return 动作类型
         */
        public ActionType getActionType() {
            return actionType;
        }

        /**
         * @return 业务模块，可空
         */
        public String getModule() {
            return module;
        }

        /**
         * @return 描述，可空
         */
        public String getDesc() {
            return desc;
        }

        /**
         * @return 目标对象标识，可空
         */
        public String getTarget() {
            return target;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "ActionInfo{action=" + action + ",actionType=" + actionType.code()
                    + ",module=" + module + ",desc=" + desc + ",target=" + target + "}";
        }
    }

    /**
     * 来源分组：来源终端、访问入口、服务端实例标识，全可空，构造完成即不可变。
     */
    public static final class Source {

        private final Terminal terminal;

        private final Access access;

        private final String serverInstance;

        /**
         * @param terminal       来源终端，可空
         * @param access         访问入口，可空
         * @param serverInstance 服务端实例标识，可空
         */
        public Source(Terminal terminal, Access access, String serverInstance) {
            this.terminal = terminal;
            this.access = access;
            this.serverInstance = serverInstance;
        }

        /**
         * @return 来源终端，可空
         */
        public Terminal getTerminal() {
            return terminal;
        }

        /**
         * @return 访问入口，可空
         */
        public Access getAccess() {
            return access;
        }

        /**
         * @return 服务端实例标识，可空
         */
        public String getServerInstance() {
            return serverInstance;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Source{terminal=" + terminal + ",access=" + access
                    + ",serverInstance=" + serverInstance + "}";
        }
    }

    /**
     * 结果分组：成败、错误码、错误消息、耗时，构造完成即不可变。
     */
    public static final class Outcome {

        private final Result result;

        private final String errorCode;

        private final String errorMessage;

        private final long elapsedMillis;

        /**
         * @param result        结果，不得为 null
         * @param errorCode     错误码，可空
         * @param errorMessage  错误消息，可空
         * @param elapsedMillis 耗时毫秒
         * @throws IllegalArgumentException result 为 null
         */
        public Outcome(Result result, String errorCode, String errorMessage, long elapsedMillis) {
            if (result == null) {
                throw new IllegalArgumentException("result 不能为 null");
            }
            this.result = result;
            this.errorCode = errorCode;
            this.errorMessage = errorMessage;
            this.elapsedMillis = elapsedMillis;
        }

        /**
         * @return 结果（SUCCESS / FAILURE）
         */
        public Result getResult() {
            return result;
        }

        /**
         * @return 错误码，可空
         */
        public String getErrorCode() {
            return errorCode;
        }

        /**
         * @return 错误消息，可空
         */
        public String getErrorMessage() {
            return errorMessage;
        }

        /**
         * @return 耗时毫秒
         */
        public long getElapsedMillis() {
            return elapsedMillis;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Outcome{result=" + result.code() + ",errorCode=" + errorCode
                    + ",errorMessage=" + errorMessage + ",elapsedMillis=" + elapsedMillis + "}";
        }
    }

    /**
     * 参数分组：脱敏后的入参摘要与返回值摘要，全可空，构造完成即不可变。
     */
    public static final class Params {

        private final String inSummary;

        private final String outSummary;

        /**
         * @param inSummary  脱敏后的入参摘要，可空
         * @param outSummary 返回值摘要，可空
         */
        public Params(String inSummary, String outSummary) {
            this.inSummary = inSummary;
            this.outSummary = outSummary;
        }

        /**
         * @return 脱敏后的入参摘要，可空
         */
        public String getInSummary() {
            return inSummary;
        }

        /**
         * @return 返回值摘要，可空
         */
        public String getOutSummary() {
            return outSummary;
        }

        /**
         * 输出各子项，供诊断与日志使用。
         *
         * @return 文本
         */
        @Override
        public String toString() {
            return "Params{inSummary=" + inSummary + ",outSummary=" + outSummary + "}";
        }
    }

    private final String eventId;

    private final long occurredAt;

    private final String action;

    private final ActionType actionType;

    private final String module;

    private final String desc;

    private final String actorId;

    private final String actorName;

    private final String target;

    private final String inSummary;

    private final String outSummary;

    private final Result result;

    private final String errorCode;

    private final String errorMessage;

    private final long elapsedMillis;

    private final String traceId;

    private final String tenantId;

    private final Terminal terminal;

    private final Access access;

    private final String serverInstance;

    private final Map<String, String> extensions;

    /**
     * 唯一构造器（7 参，按语义分类）。仅供模块内部（{@link AuditKit}）组装事件使用。
     *
     * @param identity   标识、归属与时间分组，不得为 null
     * @param actor      主体分组，不得为 null
     * @param actionInfo 动作分组，不得为 null
     * @param source     来源分组，不得为 null
     * @param outcome    结果分组，不得为 null
     * @param params     参数分组，不得为 null
     * @param extensions 业务私有扩展，null 视同空 map
     * @throws IllegalArgumentException 任一分类分组为 null；分组内必填校验由各分类构造器完成
     */
    public AuditEvent(Identity identity, Actor actor, ActionInfo actionInfo, Source source,
                      Outcome outcome, Params params, Map<String, String> extensions) {
        if (identity == null) {
            throw new IllegalArgumentException("identity 不能为 null");
        }
        if (actor == null) {
            throw new IllegalArgumentException("actor 不能为 null");
        }
        if (actionInfo == null) {
            throw new IllegalArgumentException("actionInfo 不能为 null");
        }
        if (source == null) {
            throw new IllegalArgumentException("source 不能为 null");
        }
        if (outcome == null) {
            throw new IllegalArgumentException("outcome 不能为 null");
        }
        if (params == null) {
            throw new IllegalArgumentException("params 不能为 null");
        }
        this.eventId = identity.getEventId();
        this.occurredAt = identity.getOccurredAt();
        this.action = actionInfo.getAction();
        this.actionType = actionInfo.getActionType();
        this.module = actionInfo.getModule();
        this.desc = actionInfo.getDesc();
        this.actorId = actor.getActorId();
        this.actorName = actor.getActorName();
        this.target = actionInfo.getTarget();
        this.inSummary = params.getInSummary();
        this.outSummary = params.getOutSummary();
        this.result = outcome.getResult();
        this.errorCode = outcome.getErrorCode();
        this.errorMessage = outcome.getErrorMessage();
        this.elapsedMillis = outcome.getElapsedMillis();
        this.traceId = identity.getTraceId();
        this.tenantId = identity.getTenantId();
        this.terminal = source.getTerminal();
        this.access = source.getAccess();
        this.serverInstance = source.getServerInstance();
        this.extensions = copyExtensions(extensions);
    }

    /**
     * @return 事件号
     */
    public String getEventId() {
        return eventId;
    }

    /**
     * @return 发生时刻（epoch 毫秒）
     */
    public long getOccurredAt() {
        return occurredAt;
    }

    /**
     * @return 动作码
     */
    public String getActionCode() {
        return action;
    }

    /**
     * @return 动作类型
     */
    public ActionType getActionType() {
        return actionType;
    }

    /**
     * @return 业务模块，可空
     */
    public String getModule() {
        return module;
    }

    /**
     * @return 描述，可空
     */
    public String getDesc() {
        return desc;
    }

    /**
     * @return 操作人 id，可空
     */
    public String getActorId() {
        return actorId;
    }

    /**
     * @return 操作人名，可空
     */
    public String getActorName() {
        return actorName;
    }

    /**
     * @return 目标对象标识，可空
     */
    public String getTarget() {
        return target;
    }

    /**
     * @return 脱敏后的入参摘要，可空
     */
    public String getInSummary() {
        return inSummary;
    }

    /**
     * @return 返回值摘要，可空
     */
    public String getOutSummary() {
        return outSummary;
    }

    /**
     * @return 结果（SUCCESS / FAILURE）
     */
    public Result getResult() {
        return result;
    }

    /**
     * @return 错误码，可空
     */
    public String getErrorCode() {
        return errorCode;
    }

    /**
     * @return 错误消息，可空
     */
    public String getErrorMessage() {
        return errorMessage;
    }

    /**
     * @return 耗时毫秒
     */
    public long getElapsedMillis() {
        return elapsedMillis;
    }

    /**
     * @return 链路标识，可空
     */
    public String getTraceId() {
        return traceId;
    }

    /**
     * @return 租户标识，可空
     */
    public String getTenantId() {
        return tenantId;
    }

    /**
     * @return 来源终端，可空
     */
    public Terminal getTerminal() {
        return terminal;
    }

    /**
     * @return 访问入口，可空
     */
    public Access getAccess() {
        return access;
    }

    /**
     * @return 服务端实例标识，可空
     */
    public String getServerInstance() {
        return serverInstance;
    }

    /**
     * @return 业务私有扩展；空表示无，永不为 {@code null}
     */
    public Map<String, String> getExtensions() {
        return extensions;
    }

    /**
     * 输出全部要素标识（含事件号、动作码与租户），空值渲染为 {@code null}。
     *
     * @return 事件文本
     */
    @Override
    public String toString() {
        return "AuditEvent{eventId=" + getEventId()
                + ", occurredAt=" + getOccurredAt()
                + ", action=" + getActionCode()
                + ", actionType=" + getActionType().code()
                + ", module=" + getModule()
                + ", desc=" + getDesc()
                + ", actorId=" + getActorId()
                + ", actorName=" + getActorName()
                + ", target=" + getTarget()
                + ", inSummary=" + getInSummary()
                + ", outSummary=" + getOutSummary()
                + ", result=" + getResult().code()
                + ", errorCode=" + getErrorCode()
                + ", errorMessage=" + getErrorMessage()
                + ", elapsedMillis=" + getElapsedMillis()
                + ", traceId=" + getTraceId()
                + ", tenantId=" + getTenantId()
                + ", terminal=" + getTerminal()
                + ", access=" + getAccess()
                + ", serverInstance=" + getServerInstance()
                + ", extensions=" + renderExtensions(getExtensions())
                + "}";
    }

    /**
     * 防御性拷贝：保留插入序，丢弃键或值为空白的条目，返回不可修改视图。
     */
    private static Map<String, String> copyExtensions(Map<String, String> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> copy = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> entry : source.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || key.trim().isEmpty() || value == null || value.trim().isEmpty()) {
                continue;
            }
            copy.put(key, value);
        }
        if (copy.isEmpty()) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(copy);
    }

    /**
     * 渲染扩展表为 {@code {k=v; ...}} 文本，空表为 {@code {}}。
     *
     * @param source 扩展表
     * @return 渲染文本
     */
    private static String renderExtensions(Map<String, String> source) {
        if (source.isEmpty()) {
            return "{}";
        }
        StringBuilder builder = new StringBuilder();
        builder.append('{');
        boolean first = true;
        for (Map.Entry<String, String> entry : source.entrySet()) {
            if (!first) {
                builder.append("; ");
            }
            builder.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        return builder.append('}').toString();
    }
}
