/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.mqtt5;

import cn.hg.aifei.mq.internal.MessageBus;
import cn.hg.aifei.mq.internal.MqConfig;
import cn.hg.aifei.mq.internal.MqProvider;

/**
 * MQTT v5.0 后端 provider：无状态，按配置创建 {@link Mqtt5MessageBus}；与 {@code mqtt} 各有独立命名空间、
 * 无 {@code version} 选择键。
 */
public class Mqtt5Provider implements MqProvider {

    /** 后端类型标识，也是后端标识字面量的唯一定义点。 */
    public static final String TYPE = "mqtt5";

    /** {@inheritDoc} */
    @Override
    public String type() {
        return TYPE;
    }

    /** {@inheritDoc} 未配置 broker 地址或构造期内建连失败即抛 {@link cn.hg.aifei.mq.MqException}（fail-fast，
     * 与 RocketMQ 的懒连接相反）。 */
    @Override
    public MessageBus createBus(MqConfig config) {
        return new Mqtt5MessageBus(config);
    }
}
