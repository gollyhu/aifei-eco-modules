/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.internal;

import cn.hg.aifei.mq.MqException;
import cn.hg.aifei.mq.kafka.KafkaMessageBus;
import cn.hg.aifei.mq.memory.MemoryMessageBus;
import cn.hg.aifei.mq.mqtt.MqttMessageBus;
import cn.hg.aifei.mq.mqtt5.Mqtt5MessageBus;
import cn.hg.aifei.mq.rabbitmq.RabbitMqMessageBus;
import cn.hg.aifei.mq.redisstream.RedisStreamMessageBus;
import cn.hg.aifei.mq.rocketmq.RocketMqMessageBus;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 后端类型到总线的唯一定义点：按 {@code mq.type} 创建对应后端的总线，并给出全部已知类型。
 *
 * <p>类型字面量只在各后端总线的 {@code TYPE} 常量定义，本类只引用这些常量，不得另写一份字面量。新增后端 =
 * 新增实现包并在此登记一行，装配逻辑无需改动。</p>
 *
 * <p>本类为全静态入口，禁止创建实例。</p>
 */
public final class MqBusFactory {

    /**
     * 已知类型集合，顺序固定：内存、RocketMQ、MQTT、MQTT v5、RabbitMQ、Kafka、Redis Streams。
     */
    private static final Set<String> TYPES = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            MemoryMessageBus.TYPE,
            RocketMqMessageBus.TYPE,
            MqttMessageBus.TYPE,
            Mqtt5MessageBus.TYPE,
            RabbitMqMessageBus.TYPE,
            KafkaMessageBus.TYPE,
            RedisStreamMessageBus.TYPE
    )));

    /**
     * 禁止创建实例。
     */
    private MqBusFactory() {
    }

    /**
     * 返回全部已知后端类型，供配置校验的类型白名单派生使用。
     *
     * @return 不可修改的已知类型集合
     */
    public static Set<String> types() {
        return TYPES;
    }

    /**
     * 按配置的后端类型创建总线：建连（构造期）与协议对接由实现包完成，配置取值一律现读现用。
     *
     * @param config 配置对象
     * @return 对应后端的总线
     * @throws IllegalArgumentException {@code config} 为 {@code null}
     * @throws MqException 类型没有对应的后端实现，或该后端构建总线失败（如必填配置缺失、客户端启动失败）；
     *         构建总线<b>不校验</b>后端连通性（如 RocketMQ nameserver 不可达不在此抛）；内存后端不抛
     */
    public static AbstractMessageBus create(MqConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config can not be null");
        }
        String type = config.type();
        if (MemoryMessageBus.TYPE.equals(type)) {
            return new MemoryMessageBus(config);
        }
        if (RocketMqMessageBus.TYPE.equals(type)) {
            return new RocketMqMessageBus(config);
        }
        if (MqttMessageBus.TYPE.equals(type)) {
            return new MqttMessageBus(config);
        }
        if (Mqtt5MessageBus.TYPE.equals(type)) {
            return new Mqtt5MessageBus(config);
        }
        if (RabbitMqMessageBus.TYPE.equals(type)) {
            return new RabbitMqMessageBus(config);
        }
        if (KafkaMessageBus.TYPE.equals(type)) {
            return new KafkaMessageBus(config);
        }
        if (RedisStreamMessageBus.TYPE.equals(type)) {
            return new RedisStreamMessageBus(config);
        }
        throw MqConfig.unsupportedType(type, TYPES);
    }
}
