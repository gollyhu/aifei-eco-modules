/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.ijpay;

/**
 * 通道客户端的公共父接口：9 个落地通道的客户端接口均继承本接口。
 *
 * <p>{@link #channelName()} 恒为装配时的 {@code pay.<name>} 的 {@code <name>}，非空；
 * 停止装配后已持有的实例仍返回原通道名，但经门面取用一律失败。</p>
 */
public interface IjpayClient {

    /**
     * @return 通道名（{@code pay.<name>} 的 {@code <name>}），非空
     */
    String channelName();
}
