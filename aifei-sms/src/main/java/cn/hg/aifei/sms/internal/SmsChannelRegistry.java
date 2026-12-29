/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sms.internal;

import cn.hg.aifei.sms.SmsClient;
import cn.hg.aifei.sms.SmsException;
import cn.hg.aifei.sms.SmsResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 进程内通道注册表（非缓存出口）：整体持有一次装配的结果，供门面取客户端、供回执 Handler 取通道配置。
 *
 * <p>装配状态只有一份 {@code volatile} 不可变快照（客户端、通道配置、默认通道标识）：装配入口
 * 校验与构建全部完成后一次安装，停止时清空；快照为空即「未装配」，故门面调用与回执接收都以快照
 * 为空作为统一失败判据，不会出现半装配。模块不自建线程池、不持久化。</p>
 */
public final class SmsChannelRegistry {

    /** 注入用稳定代理：不缓存具体客户端，每次调用现取当前默认通道客户端。 */
    private static final SmsClient PROXY = new DefaultClientProxy();

    private static volatile Snapshot snapshot;

    private SmsChannelRegistry() {
    }

    /**
     * 安装一次装配结果（整体替换快照）。
     *
     * @param clients        通道标识到客户端实例的映射
     * @param configs        已校验的通道配置（按通道标识）
     * @param defaultChannel 默认通道标识
     */
    public static void install(Map<String, SmsClient> clients, List<SmsChannelConfig> configs,
                               String defaultChannel) {
        Map<String, SmsChannelConfig> configMap = new LinkedHashMap<String, SmsChannelConfig>();
        for (SmsChannelConfig config : configs) {
            configMap.put(config.getName(), config);
        }
        snapshot = new Snapshot(clients, configMap, defaultChannel);
    }

    /**
     * 清空装配快照（停止后门面调用与回执接收统一失败）。
     */
    public static void clear() {
        snapshot = null;
    }

    /**
     * 取注入用稳定代理（可注册为 {@code @Inject SmsClient} 单例）。
     *
     * @return 注入用稳定代理（同一实例，不随装配变化）
     */
    public static SmsClient proxy() {
        return PROXY;
    }

    /**
     * 取默认通道客户端。
     *
     * @return 默认通道客户端
     * @throws SmsException 插件未启动或已停止
     */
    public static SmsClient defaultClient() {
        Snapshot current = requireSnapshot();
        return clientOf(current, current.defaultChannel);
    }

    /**
     * 按标识取命名通道客户端。
     *
     * @param name 通道标识
     * @return 命名通道客户端
     * @throws SmsException 插件未启动或已停止 / 通道不存在
     */
    public static SmsClient use(String name) {
        return clientOf(requireSnapshot(), name);
    }

    /**
     * @return 已装配通道标识的不可变快照
     * @throws SmsException 插件未启动或已停止
     */
    public static Set<String> channels() {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(requireSnapshot().clients.keySet()));
    }

    /**
     * 供回执 Handler 按通道读取配置（验签密钥来源）。
     *
     * @param name 通道标识
     * @return 通道配置；未装配或通道未知时返回 {@code null}
     */
    public static SmsChannelConfig config(String name) {
        Snapshot current = snapshot;
        return current == null || name == null ? null : current.configs.get(name);
    }

    /**
     * @return 当前是否已装配且未停止
     */
    public static boolean isStarted() {
        return snapshot != null;
    }

    /**
     * 取当前快照，未装配或已停止即抛统一异常。
     *
     * @return 当前装配快照
     * @throws SmsException 插件未启动或已停止
     */
    private static Snapshot requireSnapshot() {
        Snapshot current = snapshot;
        if (current == null) {
            throw SmsErrors.notStarted();
        }
        return current;
    }

    /**
     * 在给定快照中按标识取客户端，缺失即抛统一异常。
     *
     * @param current 当前装配快照
     * @param name    通道标识
     * @return 通道客户端
     * @throws SmsException 通道不存在
     */
    private static SmsClient clientOf(Snapshot current, String name) {
        SmsClient client = name == null ? null : current.clients.get(name);
        if (client == null) {
            throw SmsErrors.channelNotFound(name);
        }
        return client;
    }

    /**
     * 一次装配的不可变快照：客户端、通道配置与默认通道标识同时生效、同时失效。
     */
    private static final class Snapshot {

        private final Map<String, SmsClient> clients;
        private final Map<String, SmsChannelConfig> configs;
        private final String defaultChannel;

        /**
         * 复制入参为不可变映射，防止装配后外部改动影响注册表。
         *
         * @param clients        通道标识到客户端实例的映射
         * @param configs        通道标识到通道配置的映射
         * @param defaultChannel 默认通道标识
         */
        private Snapshot(Map<String, SmsClient> clients, Map<String, SmsChannelConfig> configs,
                         String defaultChannel) {
            this.clients = Collections.unmodifiableMap(new LinkedHashMap<String, SmsClient>(clients));
            this.configs = Collections.unmodifiableMap(new LinkedHashMap<String, SmsChannelConfig>(configs));
            this.defaultChannel = defaultChannel;
        }
    }

    /**
     * 注入用动态委托代理：实现 {@link SmsClient} 但不缓存具体客户端。
     *
     * <p>每次调用都现取当前快照的默认通道客户端再委托，故装配 → 停止 → 重新装配（换凭据）后，
     * 注入单例自动指向新装配的发送实例；停止后调用同样触发「插件未启动或已停止」失败。</p>
     */
    private static final class DefaultClientProxy implements SmsClient {

        /**
         * 委托当前默认通道客户端发送。
         *
         * @param phoneNumber 手机号
         * @param templateId  模板 ID
         * @param variables   模板变量（可为 {@code null} 或空 Map）
         * @return 发送结果
         * @throws SmsException 插件未启动或已停止 / 参数非法 / 依赖缺失 / 厂商错误 / 网络异常
         */
        @Override
        public SmsResult send(String phoneNumber, String templateId, Map<String, String> variables) {
            return SmsChannelRegistry.defaultClient().send(phoneNumber, templateId, variables);
        }

        /**
         * 委托当前默认通道客户端，返回其通道标识。
         *
         * @return 当前默认通道标识
         * @throws SmsException 插件未启动或已停止
         */
        @Override
        public String channelName() {
            return SmsChannelRegistry.defaultClient().channelName();
        }
    }
}
