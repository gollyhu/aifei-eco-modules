/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.spi;

/**
 * 调用被封禁的原因：由 Sentinel 的封禁异常类别映射而来，公共面不出现任何 Sentinel 类型。
 */
public enum SentinelBlockReason {

    /**
     * 流量控制命中：QPS 或并发线程数超出阈值。
     */
    FLOW,

    /**
     * 熔断降级命中：平均响应时间、异常比例或异常数超出阈值。
     */
    DEGRADE,

    /**
     * 系统自适应保护命中：整机负载、平均响应时间、并发线程数或整体 QPS 超出阈值。
     */
    SYSTEM,

    /**
     * 热点参数限流命中：某个参数值超出该参数的独立阈值。
     */
    PARAM_FLOW,

    /**
     * 黑白名单命中：调用来源不在授权规则允许的范围内。
     */
    AUTHORITY
}
