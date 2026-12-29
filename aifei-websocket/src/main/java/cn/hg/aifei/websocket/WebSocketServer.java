/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket;

import java.util.Collection;

/**
 * 服务端能力接口：绑定监听端口、接收 WebSocket 连接、管理会话与广播。
 *
 * <p>业务代码只依赖本接口，通过 {@code @Inject} 注入装配好的实例，或用 {@link WebSocketUtil} 自行创建；
 * 传输层为内建实现，无可替换的后端扩展点。</p>
 *
 * <p>本接口所有方法均可从任意线程调用。但<b>禁止在 {@link ServerListener} 回调内调用 {@link #stop()}</b>：
 * 停止流程会等待接受连接的线程退出，在回调线程内调用可能死锁；需要停止时请投递到外部线程执行。</p>
 */
public interface WebSocketServer {

    /**
     * 绑定端口并开始接受连接；幂等，已启动时为无操作。
     *
     * <p>配置端口为 {@code 0} 时由系统分配随机端口，实际端口经 {@link #port()} 读取。</p>
     *
     * @throws WebSocketException 端口绑定失败
     */
    void start();

    /**
     * 停止接受新连接、向全部会话发出关闭帧（关闭码 {@code 1001}，即 RFC6455 的 GOING_AWAY）并释放监听端口；幂等，
     * 未启动时为无操作。
     *
     * @throws WebSocketException 停止过程中发生运行态故障
     */
    void stop();

    /**
     * 返回是否已启动且未停止。
     *
     * @return 已启动且未停止时 {@code true}
     */
    boolean isStarted();

    /**
     * 返回实际绑定的监听端口。
     *
     * @return 实际端口；未启动时为 {@code 0}
     */
    int port();

    /**
     * 返回当前已登记会话的不可变快照；快照内可能含正在关闭中的会话。
     *
     * @return 会话快照；不为 {@code null}
     */
    Collection<WebSocketSession> sessions();

    /**
     * 向全部会话广播一条文本消息；对已关闭或正在关闭的会话静默跳过，无会话时为无操作。
     *
     * @param text 文本内容
     * @throws IllegalArgumentException {@code text} 为 {@code null}
     */
    void broadcast(String text);

    /**
     * 向全部会话广播一条二进制消息；对已关闭或正在关闭的会话静默跳过，无会话时为无操作。
     *
     * @param bytes 二进制内容
     * @throws IllegalArgumentException {@code bytes} 为 {@code null}
     */
    void broadcast(byte[] bytes);
}
