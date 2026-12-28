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
 * 各后端共用总线的共同底线：订阅登记表、按实例身份取消、顺序派发、监听器异常隔离、关闭状态校验与清理，
 * 均以 final 方法只在本类定义。
 *
 * <p>实现包只提供三件事：{@link #publish(Message)}、建连（构造期）与 {@link #closeResources()}；
 * 需要向 broker 登记主题的后端覆写 {@link #onSubscribe(String)}。本类不校验 {@code topic} / {@code listener}
 * 参数合法性（属 {@link MqValidator} 与视图层），也不感知任何协议与线程模型。</p>
 *
 * <p>非承诺 API，仅供实现包使用。</p>
 */
public abstract class AbstractMessageBus implements MessageBus {

    /**
     * 主题到监听器列表的登记表；值对象 {@link CopyOnWriteArrayList} 保证派发遍历不受并发登记 / 取消影响，
     * 登记顺序即派发顺序。
     */
    private final Map<String, List<MessageListener>> subscriptions = new ConcurrentHashMap<>();

    /**
     * 串行化订阅：本地登记与 {@link #onSubscribe(String)} 作为一次整体执行，避免并发订阅重复向 broker 登记。
     */
    private final Object subscribeLock = new Object();

    /**
     * 串行化关闭：保证资源清理只执行一次。
     */
    private final Object closeLock = new Object();

    /**
     * 总线是否已关闭。
     */
    private volatile boolean closed;

    /**
     * 返回总线是否已关闭。
     *
     * @return 已关闭返回 {@code true}
     */
    public final boolean isClosed() {
        return closed;
    }

    /**
     * 校验总线未关闭。
     *
     * @throws IllegalStateException 总线已关闭
     */
    public final void requireOpen() {
        if (closed) {
            throw new IllegalStateException("message bus has been closed");
        }
    }

    /**
     * 登记监听器：校验未关闭后追加到该主题的监听器列表，不改变已有登记顺序；随后调用
     * {@link #onSubscribe(String)} 完成后端侧登记，后端登记失败时回滚本次本地登记并把异常上抛。
     *
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalStateException 总线已关闭
     */
    @Override
    public final void subscribe(String topic, MessageListener listener) {
        requireOpen();
        synchronized (subscribeLock) {
            requireOpen();
            List<MessageListener> listeners = subscriptions.computeIfAbsent(topic,
                    key -> new CopyOnWriteArrayList<>());
            listeners.add(listener);
            try {
                onSubscribe(topic);
            } catch (RuntimeException | Error e) {
                // 后端登记失败：撤回本次本地登记，使「订阅失败即未订阅」对调用方成立
                listeners.removeIf(entry -> entry == listener);
                throw e;
            }
        }
    }

    /**
     * 按<b>实例身份</b>（引用相等，不用 {@code equals}）移除该监听器；主题未登记或目标不存在时静默返回。
     * 取消最后一个监听器后保留该主题的空列表（主题键不移除）。
     *
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalStateException 总线已关闭
     */
    @Override
    public final void unsubscribe(String topic, MessageListener listener) {
        requireOpen();
        List<MessageListener> listeners = subscriptions.get(topic);
        if (listeners == null) {
            return;
        }
        listeners.removeIf(entry -> entry == listener);
    }

    /**
     * 关闭：首次调用置为已关闭、清空登记表并调用 {@link #closeResources()} 释放协议资源；重复调用幂等静默，
     * 不再重复清理资源。关闭后 {@code publish} / {@code subscribe} / {@code unsubscribe} 均视为状态非法。
     */
    @Override
    public final void close() {
        synchronized (closeLock) {
            if (closed) {
                return;
            }
            closed = true;
            subscriptions.clear();
        }
        closeResources();
    }

    /**
     * 顺序派发一条已构造的消息：按登记顺序逐个回调该主题的监听器；单个监听器抛出的 {@link RuntimeException}
     * 就地隔离，不中断其余订阅者、不上抛给调用方。无登记时静默返回。
     *
     * @param topic 主题
     * @param message 消息
     */
    public final void dispatch(String topic, Message message) {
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
    public final void dispatch(String key, String messageTopic, byte[] payload) {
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
     * 后端订阅挂钩：在本地登记该主题的监听器之后、且仍处于订阅串行区内调用；同一主题再次订阅时也会调用，
     * 故实现必须幂等（如以「该主题是否已向 broker 登记」的集合去重）。
     *
     * <p>抛出异常即视为订阅失败：本类会撤回本次本地登记并把异常上抛，实现须自行撤回本次已做的后端侧登记。</p>
     *
     * @param topic 主题
     */
    protected void onSubscribe(String topic) {
    }

    /**
     * 释放协议资源：仅在首次 {@link #close()} 时调用一次，实现须自行隔离关闭期异常，不因关闭失败而上抛。
     */
    protected abstract void closeResources();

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
