/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import cn.hg.aifei.audit.spi.AuditActorProvider;
import cn.hg.aifei.audit.spi.AuditResultJudge;
import cn.hg.aifei.audit.spi.AuditSink;
import java.util.Set;

/**
 * 启动期 SPI 探测的唯一实现点（非承诺 API）：容器按类型取，取不到即「未装配」。
 *
 * <p>容器访问全部经 {@link Environment} 端口；框架对未注册类型抛异常而非返回 null，
 * 故三个方法都用「异常即未装配」判定。模块不向容器注册任何对象，无半装配回滚面。</p>
 */
public final class AuditSpi {

    private AuditSpi() {
    }

    /** 框架能力端口：容器按类型取 + 包扫描；唯一实现在 aifei 接入包。 */
    public interface Environment {

        /**
         * 按类型取容器内实例。
         *
         * @param type 类型
         * @param <T>  类型
         * @return 容器内实例
         * @throws RuntimeException 容器内无该类型（由 {@link AuditSpi} 捕获后判定「未装配」）
         */
        <T> T lookup(Class<T> type);

        /**
         * 扫描包内的类。
         *
         * @param packageName 包名
         * @return 包内的类集合；空包返回空集合
         */
        Set<Class<?>> scan(String packageName);
    }

    /**
     * @param env 框架能力端口
     * @return 容器内的落点实现；未装配为 {@code null}
     */
    public static AuditSink sink(Environment env) {
        return lookup(env, AuditSink.class);
    }

    /**
     * @param env 框架能力端口
     * @return 容器内的操作人实现；未装配为 {@code null}
     */
    public static AuditActorProvider actorProvider(Environment env) {
        return lookup(env, AuditActorProvider.class);
    }

    /**
     * @param env 框架能力端口
     * @return 容器内的结果判定实现；未装配为 {@code null}
     */
    public static AuditResultJudge judge(Environment env) {
        return lookup(env, AuditResultJudge.class);
    }

    /**
     * @param env  框架能力端口
     * @param type 待取类型
     * @param <T>  类型
     * @return 容器内实例；容器抛异常即未装配，返回 {@code null}
     */
    private static <T> T lookup(Environment env, Class<T> type) {
        try {
            return env.lookup(type);
        } catch (Throwable t) {
            return null;
        }
    }
}
