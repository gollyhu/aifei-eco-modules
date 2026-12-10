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
 * 审计事件：全字段为 {@code final}，构造完成即不可变，可直接交付落点。
 *
 * <p>不覆写 {@code equals} / {@code hashCode}：事件是流水记录，无业务等价语义。</p>
 */
public final class AuditEvent {

    /**
     * 结果二值枚举；作为事件字段的承载类型，不计入根包顶层类型。
     */
    public enum Result {
        SUCCESS("SUCCESS", "成功"),
        FAILURE("FAILURE", "失败");

        private final String code;

        private final String label;

        Result(String code, String label) {
            this.code = code;
            this.label = label;
        }

        /**
         * @return 失败为 {@code true}
         */
        public boolean isFailure() {
            return this == FAILURE;
        }

        /**
         * @return 稳定机器码（统计 / 检索 / 落库唯一键，封版后不得变更）
         */
        public String code() {
            return code;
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
        LOGIN("LOGIN", "登录"),
        LOGOUT("LOGOUT", "登出"),
        QUERY("QUERY", "查询"),
        CREATE("CREATE", "新增"),
        UPDATE("UPDATE", "修改"),
        DELETE("DELETE", "删除"),
        EXPORT("EXPORT", "导出"),
        IMPORT("IMPORT", "导入"),
        GRANT("GRANT", "授权"),
        REVOKE("REVOKE", "权限回收"),
        OTHER("OTHER", "其他");

        private final String code;

        private final String label;

        ActionType(String code, String label) {
            this.code = code;
            this.label = label;
        }

        /**
         * @return 稳定机器码（统计 / 检索 / 落库唯一键，封版后不得变更）
         */
        public String code() {
            return code;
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
        WEB_CONSOLE("WEB_CONSOLE", "Web 控制台"),
        MOBILE("MOBILE", "移动端"),
        MINI_PROGRAM("MINI_PROGRAM", "小程序"),
        OPEN_API("OPEN_API", "开放 API"),
        BATCH_JOB("BATCH_JOB", "批量任务"),
        MQ_CONSUMER("MQ_CONSUMER", "消息消费"),
        SCHEDULER("SCHEDULER", "定时任务"),
        OTHER("OTHER", "其他");

        private final String code;

        private final String label;

        Channel(String code, String label) {
            this.code = code;
            this.label = label;
        }

        /**
         * @return 稳定机器码（统计 / 检索 / 落库唯一键，封版后不得变更）
         */
        public String code() {
            return code;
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

        @Override
        public String toString() {
            return "Access{channel=" + channel.code() + ",entry=" + entry + "}";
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

    private final String argsSummary;

    private final String outSummary;

    private final Result result;

    private final String errorCode;

    private final String errorMessage;

    private final long elapsedMillis;

    private final String traceId;

    private final Terminal terminal;

    private final Access access;

    private final String serverInstance;

    private final Map<String, String> extensions;

    /**
     * 唯一全参构造器（20 参，参数顺序 = 字段顺序）。仅供模块内部（事件工厂）与测试构造。
     *
     * @param eventId        事件号，不得为空白
     * @param occurredAt     发生时刻（epoch 毫秒）
     * @param action         动作码，不得为空白
     * @param actionType     动作类型，不得为 null
     * @param module         业务模块，可空
     * @param desc           描述，可空
     * @param actorId        操作人 id，可空
     * @param actorName      操作人名，可空
     * @param target         目标对象标识，可空
     * @param argsSummary    脱敏后的入参摘要，可空
     * @param outSummary     返回值摘要，可空
     * @param result         结果，不得为 null
     * @param errorCode      错误码，可空
     * @param errorMessage   错误消息，可空
     * @param elapsedMillis  耗时毫秒
     * @param traceId        链路标识，可空
     * @param terminal       来源终端，可空
     * @param access         访问入口，可空
     * @param serverInstance 服务端实例标识，可空
     * @param extensions     业务私有扩展，null 视同空 map
     * @throws IllegalArgumentException eventId / action 为空白，actionType / result 为 null
     */
    public AuditEvent(String eventId, long occurredAt, String action, ActionType actionType,
                      String module, String desc, String actorId, String actorName, String target,
                      String argsSummary, String outSummary, Result result,
                      String errorCode, String errorMessage, long elapsedMillis, String traceId,
                      Terminal terminal, Access access, String serverInstance,
                      Map<String, String> extensions) {
        if (eventId == null || eventId.trim().isEmpty()) {
            throw new IllegalArgumentException("eventId 不能为空白");
        }
        if (action == null || action.trim().isEmpty()) {
            throw new IllegalArgumentException("action 不能为空白");
        }
        if (actionType == null) {
            throw new IllegalArgumentException("actionType 不能为 null");
        }
        if (result == null) {
            throw new IllegalArgumentException("result 不能为 null");
        }
        this.eventId = eventId;
        this.occurredAt = occurredAt;
        this.action = action;
        this.actionType = actionType;
        this.module = module;
        this.desc = desc;
        this.actorId = actorId;
        this.actorName = actorName;
        this.target = target;
        this.argsSummary = argsSummary;
        this.outSummary = outSummary;
        this.result = result;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.elapsedMillis = elapsedMillis;
        this.traceId = traceId;
        this.terminal = terminal;
        this.access = access;
        this.serverInstance = serverInstance;
        this.extensions = copyExtensions(extensions);
    }

    /** @return 事件号 */
    public String getEventId() {
        return eventId;
    }

    /** @return 发生时刻（epoch 毫秒） */
    public long getOccurredAt() {
        return occurredAt;
    }

    /** @return 动作码 */
    public String getAction() {
        return action;
    }

    /** @return 动作类型 */
    public ActionType getActionType() {
        return actionType;
    }

    /** @return 业务模块，可空 */
    public String getModule() {
        return module;
    }

    /** @return 描述，可空 */
    public String getDesc() {
        return desc;
    }

    /** @return 操作人 id，可空 */
    public String getActorId() {
        return actorId;
    }

    /** @return 操作人名，可空 */
    public String getActorName() {
        return actorName;
    }

    /** @return 目标对象标识，可空 */
    public String getTarget() {
        return target;
    }

    /** @return 脱敏后的入参摘要，可空 */
    public String getArgsSummary() {
        return argsSummary;
    }

    /** @return 返回值摘要，可空 */
    public String getOutSummary() {
        return outSummary;
    }

    /** @return 结果（SUCCESS / FAILURE） */
    public Result getResult() {
        return result;
    }

    /** @return 错误码，可空 */
    public String getErrorCode() {
        return errorCode;
    }

    /** @return 错误消息，可空 */
    public String getErrorMessage() {
        return errorMessage;
    }

    /** @return 耗时毫秒 */
    public long getElapsedMillis() {
        return elapsedMillis;
    }

    /** @return 链路标识，可空 */
    public String getTraceId() {
        return traceId;
    }

    /** @return 来源终端，可空 */
    public Terminal getTerminal() {
        return terminal;
    }

    /** @return 访问入口，可空 */
    public Access getAccess() {
        return access;
    }

    /** @return 服务端实例标识，可空 */
    public String getServerInstance() {
        return serverInstance;
    }

    /** @return 业务私有扩展；空表示无，永不为 {@code null} */
    public Map<String, String> getExtensions() {
        return extensions;
    }

    /**
     * 输出全部要素标识（含事件号与动作码），空值渲染为 {@code null}。
     *
     * @return 事件文本
     */
    @Override
    public String toString() {
        return "AuditEvent{eventId=" + eventId
                + ", occurredAt=" + occurredAt
                + ", action=" + action
                + ", actionType=" + actionType.code()
                + ", module=" + module
                + ", desc=" + desc
                + ", actorId=" + actorId
                + ", actorName=" + actorName
                + ", target=" + target
                + ", argsSummary=" + argsSummary
                + ", outSummary=" + outSummary
                + ", result=" + result.code()
                + ", errorCode=" + errorCode
                + ", errorMessage=" + errorMessage
                + ", elapsedMillis=" + elapsedMillis
                + ", traceId=" + traceId
                + ", terminal=" + terminal
                + ", access=" + access
                + ", serverInstance=" + serverInstance
                + ", extensions=" + renderExtensions(extensions)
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
