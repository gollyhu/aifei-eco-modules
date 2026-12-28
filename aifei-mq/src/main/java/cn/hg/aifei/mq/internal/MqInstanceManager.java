/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.internal;

import cn.hg.aifei.mq.MqClient;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运行期实例注册表：按实例名登记装配好的消息客户端，供 {@code MqKit} 取用。
 *
 * <p>登记与清除发生在应用装配的启动 / 停止阶段；尚未登记过任何实例（或已清除）时取用抛
 * {@link IllegalStateException}，实例名非法或未登记抛 {@link IllegalArgumentException}——取用期一律
 * <b>先生命周期、后参数</b>。实例的持有只在本类定义。</p>
 */
public final class MqInstanceManager {

    /**
     * 持有锁，登记、取用与清除共用。
     */
    private static final Object LOCK = new Object();

    /**
     * 实例名到消息客户端的映射；保持登记顺序以便异常消息稳定。
     */
    private static final Map<String, MqClient> REGISTRY = new LinkedHashMap<>();

    /**
     * 禁止创建工具类实例。
     */
    private MqInstanceManager() {
    }

    /**
     * 登记一个实例的消息客户端，覆盖同名的既有登记。
     *
     * @param instanceName 实例名；主实例传 {@link MqConfig#MAIN_INSTANCE_NAME}
     * @param client 该实例的消息客户端
     * @throws IllegalArgumentException 实例名非法，或 {@code client} 为 {@code null}
     */
    public static void register(String instanceName, MqClient client) {
        MqConfig.requireInstanceName(instanceName);
        if (client == null) {
            throw new IllegalArgumentException("client can not be null");
        }
        synchronized (LOCK) {
            REGISTRY.put(instanceName, client);
        }
    }

    /**
     * 取指定实例的消息客户端。
     *
     * @param instanceName 实例名；主实例传 {@link MqConfig#MAIN_INSTANCE_NAME}
     * @return 已登记的客户端
     * @throws IllegalStateException 尚未登记过任何实例，或登记已被清除
     * @throws IllegalArgumentException 实例名非法或该实例未登记
     */
    public static MqClient client(String instanceName) {
        synchronized (LOCK) {
            return lookup(instanceName);
        }
    }

    /**
     * 清除全部实例的登记；清除后取用立即失败。
     */
    public static void clear() {
        synchronized (LOCK) {
            REGISTRY.clear();
        }
    }

    /**
     * 取用期判定，先生命周期后参数。
     */
    private static MqClient lookup(String instanceName) {
        if (REGISTRY.isEmpty()) {
            throw new IllegalStateException(
                    "MqInstanceManager has not been initialized. Add MqPlugin first."
            );
        }
        MqConfig.requireInstanceName(instanceName);
        MqClient client = REGISTRY.get(instanceName);
        if (client == null) {
            throw new IllegalArgumentException(
                    "unknown mq instance: " + instanceName
                            + ", registered instances: " + new ArrayList<>(REGISTRY.keySet())
            );
        }
        return client;
    }
}
