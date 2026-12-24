/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq.internal;

import cn.hg.aifei.mq.Message;
import cn.hg.aifei.mq.MessageListener;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 各后端共用的本地订阅登记与派发：主题到监听器列表的登记表、按实例身份取消、顺序派发与监听器异常隔离，
 * 以及关闭状态校验与清理，均只在本类定义。
 *
 * <p>七个后端在「订阅登记、取消、关闭」上共用这一底线；实现包只保留协议对接（建连、broker 侧订阅、
 * 拉取 / 回调适配）与各自的配置读取。本类不校验 {@code topic} / {@code listener} 参数合法性（属
 * {@link MqValidator} 与视图层），也不感知任何协议与线程模型。</p>
 *
 * <p>非承诺 API，仅供实现包使用。</p>
 */
public final class LocalSubscriptions {

    /**
     * 主题到监听器列表的登记表；值对象 {@link CopyOnWriteArrayList} 保证派发遍历不受并发登记 / 取消影响，
     * 登记顺序即派发顺序。
     */
    private final Map<String, List<MessageListener>> subscriptions = new ConcurrentHashMap<>();

    /**
     * 总线是否已关闭。
     */
    private volatile boolean closed;

    /**
     * 返回总线是否已关闭。
     *
     * @return 已关闭返回 {@code true}
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * 校验总线未关闭。
     *
     * @throws IllegalStateException 总线已关闭
     */
    public void requireOpen() {
        if (closed) {
            throw new IllegalStateException("message bus has been closed");
        }
    }

    /**
     * 登记监听器：校验未关闭后追加到该主题的监听器列表，不改变已有登记顺序。
     *
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalStateException 总线已关闭
     */
    public void subscribe(String topic, MessageListener listener) {
        requireOpen();
        subscriptions.computeIfAbsent(topic, key -> new CopyOnWriteArrayList<>()).add(listener);
    }

    /**
     * 按<b>实例身份</b>（引用相等，不用 {@code equals}）移除该监听器；主题未登记或目标不存在时静默返回。
     * 取消最后一个监听器后保留该主题的空列表（主题键不移除）。
     *
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalStateException 总线已关闭
     */
    public void unsubscribe(String topic, MessageListener listener) {
        requireOpen();
        List<MessageListener> listeners = subscriptions.get(topic);
        if (listeners == null) {
            return;
        }
        listeners.removeIf(e -> e == listener);
    }

    /**
     * 顺序派发一条已构造的消息：按登记顺序逐个回调该主题的监听器；单个监听器抛出的
     * {@link RuntimeException} 就地隔离，不中断其余订阅者、不上抛给调用方。无登记时静默返回。
     *
     * @param topic 主题
     * @param message 消息
     */
    public void dispatch(String topic, Message message) {
        List<MessageListener> listeners = subscriptions.get(topic);
        if (listeners == null || listeners.isEmpty()) {
            return;
        }
        dispatchListeners(listeners, message);
    }

    /**
     * 从原始字节构造消息后顺序派发：无登记时不构造 {@link Message}；登记键与消息主题分离，以支持
     * 「订阅键是过滤器 / 队列，消息主题是实际主题」的后端。{@code payload} 为 {@code null} 时静默返回。
     * {@code messageTopic} 非法时抛 {@link IllegalArgumentException}，由调用方决定是否终止拉取循环。
     *
     * @param key 登记键（该后端 {@code subscribe} 时使用的主题标识）
     * @param messageTopic 消息携带的主题
     * @param payload 字节载荷，可为 {@code null}
     * @throws IllegalArgumentException {@code messageTopic} 为空或空白（仅在有登记且载荷非空时触发）
     */
    public void dispatch(String key, String messageTopic, byte[] payload) {
        if (payload == null) {
            return;
        }
        List<MessageListener> listeners = subscriptions.get(key);
        if (listeners == null || listeners.isEmpty()) {
            return;
        }
        dispatchListeners(listeners, Message.of(messageTopic, payload));
    }

    /**
     * 关闭：首次调用置为已关闭并清空登记表，返回 {@code true}；重复调用返回 {@code false}。实现包据此保持
     * {@code close()} 幂等，协议资源只清理一次。
     *
     * @return 本次调用完成关闭状态跃迁时 {@code true}
     */
    public synchronized boolean close() {
        if (closed) {
            return false;
        }
        closed = true;
        subscriptions.clear();
        return true;
    }

    /**
     * 按登记顺序逐个回调监听器，并就地隔离单个监听器的运行时异常。
     *
     * @param listeners 监听器列表
     * @param message 消息
     */
    private static void dispatchListeners(List<MessageListener> listeners, Message message) {
        for (MessageListener listener : listeners) {
            try {
                listener.onMessage(message);
            } catch (RuntimeException e) {
                // 监听器异常就地隔离：不中断其余订阅者、不上抛给生产者
            }
        }
    }
}
