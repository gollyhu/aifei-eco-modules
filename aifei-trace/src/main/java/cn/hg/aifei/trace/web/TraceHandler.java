/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.trace.web;

import java.util.function.Function;
import cn.aifei.core.Handler;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.hg.aifei.trace.TraceKit;

/**
 * Web 接入点：请求进入时提取（或生成）TraceId 并绑定，请求结束在 finally 中清理，
 * 随后传递给链上 next Handler。本类是「提取异常吞并回退 + finally 清理」的唯一定义点。
 *
 * <p>语义：</p>
 * <ol>
 *   <li>无参构造为纯生成模式，直接生成新 TraceId；构造传入提取函数则为提取模式。</li>
 *   <li>提取返回 null / 空白时，回退为生成新 TraceId（经 TraceKit.init 语义）。</li>
 *   <li>提取抛出任何异常时，吞掉并回退为生成新 TraceId，
 *       任何路径下都不让 trace 失败影响业务请求。</li>
 *   <li>无论下游 Handler 成功返回还是抛出异常，均在 finally 中执行 TraceKit.clear()，
 *       杜绝线程池复用线程导致的 TraceId 污染；下游异常原样向上传播（不捕获、不包装）。</li>
 *   <li>next == null 时安全结束（框架 Handler 的 next 字段本类可直接访问）。</li>
 * </ol>
 *
 * <p>用法（Handler 链顺序即语义，TraceHandler 必须第一个 addHandler，才能覆盖全部下游 Handler）：</p>
 * <pre>{@code settings.addHandler(new TraceHandler<InputImpl, OutputImpl>(input -> ...提取...));}</pre>
 *
 * <p>静态资源请求在 undertow IO 线程即被资源处理拦截，不进 Dispatcher / Handler 链，
 * 天然不产生 TraceId，无需在 trace 侧排除。</p>
 *
 * @param <I> 请求输入类型，须为框架 Input 的子类型
 * @param <O> 请求输出类型，须为框架 Output 的子类型
 */
public class TraceHandler<I extends Input, O extends Output> extends Handler<I, O> {

    /**
     * TraceId 提取函数；null 表示纯生成模式
     */
    private final Function<I, String> extractor;

    /**
     * 构造纯生成模式的处理器：不提取上游 TraceId，每个请求直接生成新 TraceId。
     */
    public TraceHandler() {
        this(null);
    }

    /**
     * 构造处理器：传入提取函数进入提取模式，装配处通常写作
     * {@code new TraceHandler<In, Out>(input -> input.getHeader("X-Trace-Id"))}。
     *
     * <p>提取契约（本构造器即契约定义点）：</p>
     * <ol>
     *   <li>返回 null 或空白时，回退为生成新 TraceId。</li>
     *   <li>抛出任何异常时被吞掉并回退为生成新 TraceId——trace 失败不影响业务请求。</li>
     *   <li>返回非空白值时按原值绑定（trim 后），模块不做格式校验。</li>
     *   <li>{@code cn.aifei.core.Input} 公开接口只提供参数读取能力、没有 header 访问能力：
     *       跨服务透传（如 X-Trace-Id 请求头）需业务侧自定义 Input 实现暴露 header 后在此提取，
     *       本模块不做任何「万能提取器」。</li>
     *   <li>传 null 等价纯生成模式（容忍历史写法），但请改用无参构造，勿显式传 null。</li>
     * </ol>
     *
     * @param extractor TraceId 提取函数，从当前请求读取上游透传的 TraceId；null 等价纯生成模式
     */
    public TraceHandler(Function<I, String> extractor) {
        this.extractor = extractor;
    }

    /**
     * 提取（或生成）并绑定 TraceId，透传链上后续 Handler，结束后在 finally 中清理链路上下文。
     *
     * <p>执行序：extractor 非 null 时提取（异常吞掉回退）→ TraceKit.init 绑定（含空白回退语义）
     * → next 非 null 时透传下游 → finally 中 TraceKit.clear()。</p>
     *
     * <p>异常语义：下游 Handler 抛出的异常原样向上传播（finally 照常清理）；
     * extractor 抛出的异常被吞掉并回退为生成新 TraceId。</p>
     *
     * @param path  请求路径
     * @param input 请求输入对象
     * @param output 请求输出对象
     * @throws Exception 下游 Handler 抛出的异常原样透传（extractor 的异常不会从此方法抛出）
     */
    @Override
    public void handle(String path, I input, O output) throws Exception {
        try {
            String traceId = null;
            if (extractor != null) {
                try {
                    traceId = extractor.apply(input);
                } catch (Exception e) {
                    // 提取失败不影响业务请求，traceId 保持 null，走回退生成分支
                }
            }
            TraceKit.init(traceId);

            if (next != null) {
                next.handle(path, input, output);
            }
        } finally {
            TraceKit.clear();
        }
    }
}
