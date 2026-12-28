/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.internal;

import cn.hg.aifei.mq.Message;
import cn.hg.aifei.mq.MessageListener;
import cn.hg.aifei.mq.MqClient;
import cn.hg.aifei.mq.SendResult;
import java.nio.charset.StandardCharsets;

/**
 * 消息客户端视图：校验参数后把收发委托给所属总线，本身不持有订阅登记。
 *
 * <p>全部后端共用这一实现。文本载荷的 UTF-8 编码规则只在本类定义。非承诺 API：仅供装配与后端实现使用，
 * 不属于公共契约面。</p>
 */
public final class BusClient implements MqClient {

    /**
     * 所属总线。
     */
    private final MessageBus bus;

    /**
     * 创建消息客户端视图。
     *
     * @param bus 所属总线
     * @throws IllegalArgumentException {@code bus} 为 {@code null}
     */
    public BusClient(MessageBus bus) {
        if (bus == null) {
            throw new IllegalArgumentException("bus can not be null");
        }
        this.bus = bus;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SendResult send(Message message) {
        MqValidator.requireMessage(message);
        return bus.publish(message);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SendResult send(String topic, byte[] payload) {
        return send(Message.of(topic, payload));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SendResult send(String topic, String text) {
        MqValidator.requireText(text);
        // 文本载荷的 UTF-8 编码：全模块唯一定义点
        return send(Message.of(topic, text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void subscribe(String topic, MessageListener listener) {
        MqValidator.requireTopic(topic);
        MqValidator.requireListener(listener);
        bus.subscribe(topic, listener);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void unsubscribe(String topic, MessageListener listener) {
        MqValidator.requireTopic(topic);
        MqValidator.requireListener(listener);
        bus.unsubscribe(topic, listener);
    }
}
