/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.trace;

import java.util.UUID;

/**
 * 链路追踪门面：当前线程 TraceId 的绑定、读取与清理，以及 TraceId 生成算法均由本类唯一定义。
 *
 * <p>命名例外说明：本类无装配生命周期、任何时刻调用都成立（未做任何配置时 getTraceId() 返回 null、
 * init() 直接生成），永不抛「未装配」类异常；属 Kit 判据的显式例外（有状态门面，对齐 LogKit 形态）。</p>
 *
 * <p>常用用法：</p>
 * <ol>
 *   <li>请求进入时绑定 TraceId（由 web.TraceHandler 自动完成，业务一般无需手动调用）：
 *       {@code TraceKit.init(extractedTraceId);}（提取为 null / 空白时自动生成）</li>
 *   <li>业务代码获取当前 TraceId：{@code String traceId = TraceKit.getTraceId();}</li>
 *   <li>线程池 / 异步场景在子线程恢复链路（处理完务必 try/finally clear）：
 *       {@code TraceKit.init(parentTraceId);}</li>
 *   <li>请求结束清理（由 web.TraceHandler 在 finally 中保证）：{@code TraceKit.clear();}</li>
 * </ol>
 *
 * <p>生成格式契约：本类生成的新 TraceId 非空、仅含 [0-9a-f]、固定 32 位小写十六进制（UUID 去横线）。
 * 该契约只约束本类的产出，模块对调用方传入的绑定值不做格式校验，按原值绑定。</p>
 */
public final class TraceKit {

    /**
     * 当前线程的 TraceId；唯一读写点是本类，不得在别处复制 ThreadLocal 状态。
     * 刻意使用普通 ThreadLocal 而非 InheritableThreadLocal：避免线程池复用线程时把上一个任务的
     * TraceId 串到下一个任务；跨线程由业务手动 init 恢复，处理完 clear。
     */
    private static final ThreadLocal<String> traceIdTL = new ThreadLocal<String>();

    private TraceKit() {
    }

    /**
     * 生成并绑定新 TraceId，等价 init(null)。
     *
     * @return 新生成并绑定的 TraceId（32 位小写十六进制）
     */
    public static String init() {
        return init(null);
    }

    /**
     * 绑定 TraceId：traceId 先 trim，trim 后非空白则原样绑定；为 null / 空白则回退生成新 TraceId 并绑定。
     *
     * @param traceId 待绑定的 TraceId，可为 null 或空白（此时走回退生成分支）；非空白值不做格式校验
     * @return 最终生效的 TraceId（trim 后的原值，或回退生成的新值）
     */
    public static String init(String traceId) {
        String ret = traceId != null && traceId.trim().length() != 0 ? traceId.trim() : generate();
        traceIdTL.set(ret);
        return ret;
    }

    /**
     * 获取当前线程绑定的 TraceId。
     *
     * @return 当前线程绑定的 TraceId，未绑定时返回 null（不抛异常）
     */
    public static String getTraceId() {
        return traceIdTL.get();
    }

    /**
     * 清理当前线程绑定的 TraceId；重复调用安全。
     *
     * <p>请求结束必须清理：线程池复用线程时残留值会串到下一个请求。Web 请求由 web.TraceHandler
     * 在 finally 中保证；手动 init 的场景（异步任务、消费端）由业务自行 try/finally 调用。</p>
     */
    public static void clear() {
        traceIdTL.remove();
    }

    /**
     * 生成新 TraceId（本模块生成算法的唯一定义点）。
     *
     * @return 非空、仅含 [0-9a-f]、固定 32 位小写十六进制
     */
    private static String generate() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
