/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

/**
 * 客户端能力接口：主动向第三方 WebSocket 服务发起并维持一条出站连接，内置心跳保活与断线自动重连。
 *
 * <p>业务代码只依赖本接口，通过 {@code @Inject} 注入装配好的实例，或用 {@link WebSocketUtil} 自行创建；
 * 传输层为内建实现，无可替换的后端扩展点。</p>
 *
 * <p>本接口所有方法均可从任意线程调用，也允许在 {@link ClientListener} 回调内调用。连接结果与断线事件经
 * {@link ClientListener} 回调；本接口不提供阻塞等待方法，需要同步等待时由调用方借助回调与同步器自行实现。</p>
 */
public interface WebSocketClient {

    /**
     * 异步发起连接；立即返回，建连结果经 {@link ClientListener} 回调。
     *
     * <p>幂等：已有连接（建连中、已连接或关闭中）时为无操作，不抛异常。用户 {@link #close()} 之后可再次调用。
     * 握手成功后触发 {@link ClientListener#onOpen()}；握手失败触发
     * {@link ClientListener#onError(Throwable)} 与 {@link ClientListener#onClose(int, String)}，
     * 随后按内置退避策略自动重连。</p>
     */
    void connect();

    /**
     * 关闭连接；幂等，关闭后不再自动重连，直到再次 {@link #connect()}。
     *
     * <p>连接已建立时发起正常关闭（关闭码 {@code 1000}），尚在建连时只中止本次建连；两种情况都取消待定的重连任务。
     * 当前没有连接（尚未连接或已关闭）时为无操作。关闭收敛后触发 {@link ClientListener#onClose(int, String)}，
     * 每条连接恰好触发一次。</p>
     */
    void close();

    /**
     * 发送一条文本消息。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     * @throws IllegalStateException 连接未就绪；消息不进任何队列、被丢弃
     * @throws WebSocketException 写出失败（发送瞬间连接中断）
     */
    void send(String text);

    /**
     * 发送一条二进制消息。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     * @throws IllegalStateException 连接未就绪；消息不进任何队列、被丢弃
     * @throws WebSocketException 写出失败（发送瞬间连接中断）
     */
    void send(byte[] bytes);

    /**
     * 返回连接是否已建立且可收发。
     *
     * @return 已建立且可收发时 {@code true}
     */
    boolean isOpen();
}
