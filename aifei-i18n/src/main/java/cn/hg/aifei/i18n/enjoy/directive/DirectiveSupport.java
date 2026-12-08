/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.enjoy.directive;

import cn.aifei.enjoy.expr.ast.Assign;
import cn.aifei.enjoy.expr.ast.Expr;
import cn.aifei.enjoy.expr.ast.ExprList;
import cn.hg.aifei.i18n.internal.LocaleNormalizer;
import cn.hg.aifei.i18n.internal.LocaleResolver;
import java.util.ArrayList;
import java.util.List;

/**
 * 三条指令的共享工具（非承诺 API，非规则定义点）。
 *
 * <p>本类只做「选语言层 + 具名参数扫描 + 取值规范化」，规则本身（规范化、回退、插值、dir 判定）一律委派
 * 唯一定义点 {@link LocaleNormalizer} / {@link LocaleResolver} / {@code I18nKit} / {@code LocaleMeta}，
 * 零复制。语言取值优先级链（局部 &gt; 页面级 &gt; 当前生效 locale）在 {@link #effectivePageLang()} 单点落地。</p>
 */
public final class DirectiveSupport {

    /** {@code #i18n} 的局部 locale 具名参数名。 */
    public static final String LOCALE_PARAM = "locale";

    /** {@code #i18n} 的默认文案具名参数名。 */
    public static final String DEFAULT_PARAM = "default";

    private DirectiveSupport() {
    }

    /**
     * 语言取值唯一优先级链的后两级：页面级 {@code #lang('xxx')} &gt; 当前生效 locale。
     *
     * <p>局部 {@code locale=} 由 I18nDirective 在调用前先判，不进入本方法，从而构成完整三级链且不互相污染。</p>
     *
     * @return 页面级 lang（若已设）否则 {@code LocaleResolver.resolve(null)}（四级优先级唯一定义点）
     */
    public static String effectivePageLang() {
        String page = DirectivePageState.pageLang();
        if (page != null) {
            return page;
        }
        return LocaleResolver.resolve(null);
    }

    /**
     * 把取值转为规范化 locale tag；空白也走严格校验（非法即 IAE）。
     *
     * @param raw 取值结果，可 {@code null}
     * @return 规范化 BCP 47 tag
     * @throws IllegalArgumentException 空白或非法 BCP 47
     */
    public static String normalizeLang(Object raw) {
        String tag = raw == null ? null : String.valueOf(raw);
        return LocaleNormalizer.normalize(tag);
    }

    /**
     * 把取值转为规范化 locale tag，{@code null} / 纯空白表示「未提供」。
     *
     * <p>仅供 {@code #i18n} 的具名参数 {@code locale=} 使用；{@code #lang} / {@code #dir} 走严格版 {@link #normalizeLang(Object)}。</p>
     *
     * @param raw 取值结果，可 {@code null}
     * @return 规范化 BCP 47 tag；{@code null} / 空白返回 {@code null}
     * @throws IllegalArgumentException 非空非法 BCP 47
     */
    public static String normalizeLangOptional(Object raw) {
        String tag = raw == null ? null : String.valueOf(raw);
        if (tag == null || tag.trim().isEmpty()) {
            return null;
        }
        return LocaleNormalizer.normalize(tag);
    }

    /**
     * 扫描表达式列表，抽出指定具名参数节点，只记录节点不求值；同名重复即 IAE。
     *
     * <p>字符串字面量（字符串常量表达式）天然不是 {@link Assign}，不会被误判为具名参数。</p>
     *
     * @param exprList 指令实参表达式列表
     * @param name     具名参数名
     * @return 该具名参数的赋值节点；未给返回 {@code null}
     * @throws IllegalArgumentException 同名具名参数重复
     */
    public static Assign findNamedAssign(ExprList exprList, String name) {
        Assign found = null;
        for (Expr expr : exprList.getExprArray()) {
            if (expr instanceof Assign && name.equals(((Assign) expr).getId())) {
                if (found != null) {
                    throw new IllegalArgumentException("i18n 指令具名参数 " + name + " 重复");
                }
                found = (Assign) expr;
            }
        }
        return found;
    }

    /**
     * 按原书写顺序返回位置参数（剔除已识别的具名参数节点）。
     *
     * <p>未识别的具名参数（如 {@code foo=1}）留在位置参数中，与字符串常量一视同仁。</p>
     *
     * @param exprList 指令实参表达式列表
     * @param excludes 已识别的具名参数节点，可 {@code null}
     * @return 位置参数表达式数组（保序，可变副本）
     */
    public static Expr[] positionalOf(ExprList exprList, Assign... excludes) {
        Expr[] all = exprList.getExprArray();
        if (excludes == null || excludes.length == 0) {
            return all.clone();
        }
        List<Expr> positional = new ArrayList<Expr>(all.length);
        for (Expr expr : all) {
            if (!isExcluded(expr, excludes)) {
                positional.add(expr);
            }
        }
        return positional.toArray(new Expr[positional.size()]);
    }

    private static boolean isExcluded(Expr expr, Assign[] excludes) {
        for (Assign exclude : excludes) {
            if (exclude != null && expr == exclude) {
                return true;
            }
        }
        return false;
    }
}
