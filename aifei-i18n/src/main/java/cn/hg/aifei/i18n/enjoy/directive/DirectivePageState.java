/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.enjoy.directive;

import cn.hg.aifei.i18n.internal.LocaleResolver;

/**
 * 页面级 lang / dir 覆盖的 ThreadLocal 唯一持有点（非承诺 API）。
 *
 * <p>与普通 {@code internal.LocaleContext}（请求级上下文 locale）刻意分离：本类承载「一次模板渲染期」的
 * 页面级默认值，由 {@code #lang('xxx')} / {@code #dir('xxx')} 设置，生命周期是一次 render。
 * 消费方须在渲染入口 try/finally 调 {@link #clear()}（渲染前先清、finally 再清），防线程池复用串页。</p>
 *
 * <p><b>lang 与 dir 的语义差异</b>：{@code pageLang} 是页面级默认语言，参与语言取值优先级链
 * （{@link #effectivePageLang()}，影响无 {@code locale=} 的 {@code #i18n} 与 {@code #lang()} 的读取结果）；
 * {@code pageDirOverride} 只是页面方向覆盖，仅作用于 {@code #dir()} 读取，不影响任何语言解析。
 * 名称上 dir 带 {@code Override}、lang 不带，正对应「方向是覆盖、语言是默认值」这一差异。</p>
 *
 * <p>普通 {@code ThreadLocal}（非 Inheritable），幂等清理；零业务语义、不写 LocaleContext。</p>
 */
public final class DirectivePageState {

    private static final ThreadLocal<String> PAGE_LANG_TL = new ThreadLocal<String>();
    private static final ThreadLocal<String> PAGE_DIR_TL = new ThreadLocal<String>();

    private DirectivePageState() {
    }

    /** 设置页面级默认语言（调用方须先规范化）；{@code null} 等价于移除。 */
    public static void setPageLang(String locale) {
        if (locale == null) {
            PAGE_LANG_TL.remove();
        } else {
            PAGE_LANG_TL.set(locale);
        }
    }

    /** @return 页面级默认语言 tag，未设置返回 {@code null} */
    public static String pageLang() {
        return PAGE_LANG_TL.get();
    }

    /**
     * 语言取值唯一优先级链的后两级：页面级 {@code #lang('xxx')} &gt; 当前生效 locale；
     * 局部 {@code locale=} 由 I18nDirective 在调用前先判，不进入本方法，从而构成完整三级链且不互相污染。
     *
     * @return 页面级 lang（若已设）否则 {@code LocaleResolver.resolve(null)}（四级优先级唯一定义点）
     */
    static String effectivePageLang() {
        String page = pageLang();
        if (page != null) {
            return page;
        }
        return LocaleResolver.resolve((String) null);
    }

    /** 设置页面级方向覆盖，仅允许 {@code ltr} / {@code rtl}（校验在 DirDirective，本类只持有）；{@code null} 等价于移除。 */
    public static void setPageDirOverride(String dir) {
        if (dir == null) {
            PAGE_DIR_TL.remove();
        } else {
            PAGE_DIR_TL.set(dir);
        }
    }

    /** @return 页面级方向覆盖，未设置返回 {@code null} */
    public static String pageDirOverride() {
        return PAGE_DIR_TL.get();
    }

    /** 同时清空页面级 lang 与 dir；幂等，异常路径同样生效。 */
    public static void clear() {
        PAGE_LANG_TL.remove();
        PAGE_DIR_TL.remove();
    }
}
