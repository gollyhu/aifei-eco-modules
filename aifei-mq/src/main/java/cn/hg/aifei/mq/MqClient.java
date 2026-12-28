/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.mq;

/**
 * 消息客户端：既能向主题投递消息（{@code send}），也能为某个主题登记或取消监听器（{@code subscribe} /
 * {@code unsubscribe}）；{@code unsubscribe} 按实例身份移除（不用 {@code equals}）。
 *
 * <p>内存后端为<b>同步投递</b>（{@code send} 返回前订阅者回调已执行完毕），真实后端为<b>异步生产 + 拉取消费</b>，
 * 返回 {@link SendResult} 不等于已被消费。同一主题的多个监听器按 {@code subscribe} 登记顺序回调。无订阅者时
 * {@code send} 仍成功返回 {@link SendResult}（共同底线），消息被丢弃还是留存属后端差异。</p>
 */
public interface MqClient {

    /**
     * @param message 消息
     * @return 发送结果
     * @throws IllegalArgumentException {@code message} 为 {@code null}
     * @throws IllegalStateException 发送时所属实例已停止
     * @throws MqException 真实后端运行时故障（如 broker 不可达、发送未成功）时抛出；内存后端不抛
     */
    SendResult send(Message message);

    /**
     * <p>直接传 {@code null} 字面量会与 {@link #send(String, String)} 二义而无法编译，需写 {@code (byte[]) null}。</p>
     * @param topic 主题
     * @param payload 字节载荷
     * @return 发送结果
     * @throws IllegalArgumentException {@code topic} 空白或 {@code payload} 为 {@code null}
     * @throws IllegalStateException 发送时所属实例已停止
     * @throws MqException 真实后端运行时故障时抛出；内存后端不抛
     */
    SendResult send(String topic, byte[] payload);

    /**
     * <p>直接传 {@code null} 字面量会与 {@link #send(String, byte[])} 二义而无法编译，需写 {@code (String) null}。</p>
     * @param topic 主题
     * @param text 文本载荷，以 UTF-8 编码为字节后发送
     * @return 发送结果
     * @throws IllegalArgumentException {@code topic} 空白或 {@code text} 为 {@code null}
     * @throws IllegalStateException 发送时所属实例已停止
     * @throws MqException 真实后端运行时故障时抛出；内存后端不抛
     */
    SendResult send(String topic, String text);

    /**
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalArgumentException {@code topic} 空白或 {@code listener} 为 {@code null}
     * @throws IllegalStateException 订阅时所属实例已停止
     * @throws MqException 真实后端订阅主题或启动消费者失败时抛出；内存后端不抛
     */
    void subscribe(String topic, MessageListener listener);

    /**
     * 取消后本进程不再向该监听器派发该主题消息；重复取消、取消从未登记的订阅均为幂等静默 no-op。
     * @param topic 主题
     * @param listener 监听器
     * @throws IllegalArgumentException {@code topic} 为空或只含空白、或 {@code listener} 为 {@code null}
     * @throws IllegalStateException 所属实例已停止
     */
    void unsubscribe(String topic, MessageListener listener);
}
