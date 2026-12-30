/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.spi;

/**
 * 被限流 / 熔断 / 系统保护等命中时的降级策略：返回值即 action 的返回值，消费方返回自己的 Out.fail 或抛异常。
 * 位于 spi 层，不依赖 aifei 内核类型，也不暴露 Sentinel 类型。
 */
@FunctionalInterface
public interface SentinelBlockHandler {

    /**
     * 处理被封禁的调用。
     *
     * @param reason 命中的封禁原因
     * @return 作为 action 返回值写入的结果
     */
    Object handle(SentinelBlockReason reason);
}
