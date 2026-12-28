/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.web;

import cn.aifei.core.Handler;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import java.util.function.Function;

/**
 * Web 入口的语言绑定处理器。
 *
 * <p>执行序：消费方 lambda 取原始语种声明（读请求头还是读查询串由消费方决定）→
 * {@link Locales#parseAcceptLanguage(String, java.util.List)} 取首个合法且受白名单接受的语种 →
 * 成功则绑定当前线程 → 透传下游 → <b>finally 无条件清理</b>。</p>
 *
 * <p>下游异常原样向上传播（不捕获、不包装），finally 照常清理，杜绝线程池复用串语言；
 * 本类必须第一个 addHandler。绑定值只影响生效 locale，不改 {@code i18n.locales} 白名单判定。</p>
 *
 * @param <I> 请求输入类型
 * @param <O> 请求输出类型
 */
public class I18nHandler<I extends Input, O extends Output> extends Handler<I, O> {

    private final Function<I, String> acceptLanguage;

    /**
     * @param acceptLanguage 原始语种声明的取值器；{@code null} 等价不提取（落默认 locale）
     */
    public I18nHandler(Function<I, String> acceptLanguage) {
        this.acceptLanguage = acceptLanguage;
    }

    @Override
    public void handle(String path, I input, O output) throws Exception {
        try {
            String raw = extract(input);
            if (raw != null && !raw.trim().isEmpty()) {
                String locale = Locales.parseAcceptLanguage(raw, I18nEngine.current().config().locales());
                if (locale != null) {
                    Locales.bind(locale);
                }
            }
            if (next != null) {
                next.handle(path, input, output);
            }
        } finally {
            Locales.clear();
        }
    }

    /** 取原始语种声明：取值器异常或缺失时返回 {@code null}（不绑定，不影响业务请求）。 */
    private String extract(I input) {
        if (acceptLanguage == null) {
            return null;
        }
        try {
            return acceptLanguage.apply(input);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
