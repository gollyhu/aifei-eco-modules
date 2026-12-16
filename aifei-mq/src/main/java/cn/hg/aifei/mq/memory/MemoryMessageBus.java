/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.memory;

import cn.hg.aifei.mq.Message;
import cn.hg.aifei.mq.MessageListener;
import cn.hg.aifei.mq.SendResult;
import cn.hg.aifei.mq.internal.LocalSubscriptions;
import cn.hg.aifei.mq.internal.MessageBus;
import cn.hg.aifei.mq.internal.MqConfig;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内发布-订阅总线：同步投递、单主题保序；订阅登记、按实例身份取消、顺序派发、监听器异常隔离与
 * 关闭状态校验均委托 {@link LocalSubscriptions}。
 *
 * <p>投递在调用线程内按登记顺序回调；关闭幂等，关闭后发送、订阅与取消均非法。各后端在共同底线之上
 * 允许差异。</p>
 */
public class MemoryMessageBus implements MessageBus {

    private final LocalSubscriptions subscriptions = new LocalSubscriptions();

    /** 消息序号：messageId 即其自增后的十进制字符串（进程内单调递增）。 */
    private final AtomicLong messageSeq = new AtomicLong();

    /**
     * 创建总线；内存后端无额外配置，配置仅作非空校验。
     *
     * @param config 配置对象
     * @throws IllegalArgumentException {@code config} 为 {@code null}
     */
    public MemoryMessageBus(MqConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config can not be null");
        }
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        subscriptions.close();
    }

    /**
     * 同步投递：按登记顺序回调，无订阅者时消息丢弃但仍成功（内存后端不做留存）。
     *
     * @param message 消息
     * @return 发送结果，messageId 为进程内递增序号
     * @throws IllegalStateException 总线已关闭
     */
    @Override
    public SendResult publish(Message message) {
        subscriptions.requireOpen();
        String messageId = Long.toString(messageSeq.incrementAndGet());
        subscriptions.dispatch(message.topic(), message);
        return SendResult.of(message.topic(), messageId);
    }

    /**
     * 追加订阅登记。
     *
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalStateException 总线已关闭
     */
    @Override
    public void subscribe(String topic, MessageListener listener) {
        subscriptions.subscribe(topic, listener);
    }

    /**
     * 按<b>实例身份</b>（引用相等，非 {@code equals}）移除该监听器；目标不存在时静默返回。
     *
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalStateException 总线已关闭
     */
    @Override
    public void unsubscribe(String topic, MessageListener listener) {
        subscriptions.unsubscribe(topic, listener);
    }
}
