/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.websocket.demo.ws;

import cn.hg.aifei.websocket.ClientListener;

/** 客户端监听器演示实现：把建连、收发、关闭与故障事件记入 {@link DemoEventLog}。 */
public class DemoClientListener implements ClientListener {

    /**
     * 创建监听器；无状态，可安全地被单个客户端实例持有。
     */
    public DemoClientListener() {
    }

    /**
     * 每次成功建连（含自动重连成功）时记录一条日志。
     */
    @Override
    public void onOpen() {
        DemoEventLog.record("CLIENT_ON_OPEN", "建连成功");
    }

    /**
     * 收到一条文本消息时记录一条日志。
     *
     * @param text 收到的文本
     */
    @Override
    public void onText(String text) {
        DemoEventLog.record("CLIENT_ON_TEXT", "收到文本: " + text);
    }

    /**
     * 收到一条二进制消息时记录一条日志。
     *
     * @param bytes 收到的二进制内容
     */
    @Override
    public void onBinary(byte[] bytes) {
        DemoEventLog.record("CLIENT_ON_BINARY", "收到二进制 " + bytes.length + " 字节");
    }

    /**
     * 连接终结时记录一条日志。
     *
     * @param code 关闭码；无关闭帧时为 {@code -1}
     * @param reason 关闭原因；不为 {@code null}
     */
    @Override
    public void onClose(int code, String reason) {
        DemoEventLog.record("CLIENT_ON_CLOSE", "code=" + code + ", reason=" + reason);
    }

    /**
     * 运行态故障时记录一条日志。
     *
     * @param error 故障；已包装为 {@code WebSocketException}
     */
    @Override
    public void onError(Throwable error) {
        DemoEventLog.record("CLIENT_ON_ERROR",
                error.getClass().getSimpleName() + ": " + error.getMessage());
    }
}
