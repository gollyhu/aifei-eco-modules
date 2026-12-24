/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.aop.Aop;
import cn.aifei.plugin.Plugin;
import java.util.function.Supplier;

/**
 * 装配入口（接入构件，非承诺 API）：无参构造、零配置项，启动时经 {@link Aop} 容器探测唯一
 * {@link AuditSink} 并发布生效快照。
 *
 * <p>运行期只有「装配 / 未装配」两态：未启动、已停止、已启动但容器内无落点三者运行期可观测行为
 * 一致（不产事件、不抛异常、不重复记日志）；{@code start()} / {@code stop()} 幂等。</p>
 */
public final class AuditPlugin implements Plugin {

    private static volatile AuditPlugin active;

    private Supplier<String> actorSupplier;

    private Supplier<String> traceIdSupplier;

    private Supplier<String> tenantIdSupplier;

    private AuditSink sink;

    private boolean started;

    /**
     * 创建零配置插件（无参构造）。
     */
    public AuditPlugin() {
    }

    /**
     * 注入操作人标识取值（如当前登录用户 id）；null 表示不采集。
     *
     * @param supplier 取值器
     * @return 自身
     */
    public AuditPlugin setActorSupplier(Supplier<String> supplier) {
        this.actorSupplier = supplier;
        return this;
    }

    /**
     * 注入链路标识取值（如 {@code TraceKit::getTraceId}）；null 表示不采集。
     *
     * @param supplier 取值器
     * @return 自身
     */
    public AuditPlugin setTraceIdSupplier(Supplier<String> supplier) {
        this.traceIdSupplier = supplier;
        return this;
    }

    /**
     * 注入租户标识取值；null 表示事件 {@code tenantId} 恒为 null，注解路径与手动埋点同时生效。
     *
     * @param supplier 取值器
     * @return 自身
     */
    public AuditPlugin setTenantIdSupplier(Supplier<String> supplier) {
        this.tenantIdSupplier = supplier;
        return this;
    }

    /**
     * 启动采集：容器内探测到唯一 {@link AuditSink} 即发布生效快照，否则记一条启动告警且不采集。
     */
    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        sink = lookupSink();
        if (sink == null) {
            AuditKit.warn("容器内未发现 AuditSink 实现，本次启动不采集事件");
            return;
        }
        active = this;
    }

    /**
     * 停止采集：清空生效快照，已注册拦截器与手动埋点随后立即不产事件。
     */
    @Override
    public synchronized void stop() {
        if (!started) {
            return;
        }
        started = false;
        sink = null;
        if (active == this) {
            active = null;
        }
    }

    /**
     * @return 生效插件；未装配或已停止为 {@code null}
     */
    static AuditPlugin active() {
        return active;
    }

    /**
     * @return 启动时探测到的落点，非空
     */
    AuditSink sink() {
        return sink;
    }

    /**
     * @return 操作人取值器，可为 null
     */
    Supplier<String> actorSupplier() {
        return actorSupplier;
    }

    /**
     * @return 链路标识取值器，可为 null
     */
    Supplier<String> traceIdSupplier() {
        return traceIdSupplier;
    }

    /**
     * @return 租户标识取值器，可为 null
     */
    Supplier<String> tenantIdSupplier() {
        return tenantIdSupplier;
    }

    /**
     * 容器按类型探测落点：框架对未注册类型抛异常而非返回 null，故「异常即未装配」。
     *
     * @return 落点实现；未装配为 {@code null}
     */
    private static AuditSink lookupSink() {
        try {
            return Aop.get(AuditSink.class);
        } catch (Throwable t) {
            return null;
        }
    }
}
