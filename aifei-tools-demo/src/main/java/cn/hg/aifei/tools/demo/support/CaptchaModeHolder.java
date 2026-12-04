/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.support;

import cn.hg.aifei.tools.captcha.CaptchaKit;

/**
 * CaptchaModeHolder：验证码存储模式的 Demo 侧镜像。
 *
 * <p>{@code CaptchaKit.enableClusterStore()} 是<b>单向不可逆</b>的：模块只提供切换、不提供
 * disable，也不暴露模式查询 API。本类因此是模式的唯一可信镜像，切换成功后置位，
 * 进程重启自然回到单机。</p>
 *
 * <p>切换失败时不改状态（{@code cluster} 保持 false），单机形态继续可用。</p>
 */
public final class CaptchaModeHolder {

    /** 集群验证码依赖的 aifei-cache 版本（与根 BOM 一致）。 */
    private static final String CACHE_VERSION = "1.2.0-SNAPSHOT";

    private static volatile boolean cluster;

    private CaptchaModeHolder() {
    }

    /**
     * 当前是否已切到集群存储。
     *
     * @return true 表示集群
     */
    public static boolean isCluster() {
        return cluster;
    }

    /**
     * 一次性切到集群存储；幂等。
     *
     * @return 恒为 true
     * @throws cn.hg.aifei.tools.captcha.CaptchaException 共享缓存依赖缺失或未装配；此时状态不变
     */
    public static synchronized boolean enableCluster() {
        if (cluster) {
            return true;
        }
        // 失败会抛 CaptchaException，cluster 保持 false（单机仍可用）
        CaptchaKit.enableClusterStore();
        cluster = true;
        return true;
    }

    /**
     * 当前存储模式。
     *
     * @return {@code local} 或 {@code cluster}
     */
    public static String storeMode() {
        return cluster ? "cluster" : "local";
    }

    /**
     * aifei-cache 版本。
     *
     * @return 版本号
     */
    public static String cacheVersion() {
        return CACHE_VERSION;
    }
}
