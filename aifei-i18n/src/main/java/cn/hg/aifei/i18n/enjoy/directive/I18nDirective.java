/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.enjoy.directive;

import cn.aifei.enjoy.Directive;
import cn.aifei.enjoy.Env;
import cn.aifei.enjoy.expr.ast.Assign;
import cn.aifei.enjoy.expr.ast.Expr;
import cn.aifei.enjoy.expr.ast.ExprList;
import cn.aifei.enjoy.io.Writer;
import cn.aifei.enjoy.stat.Scope;
import cn.hg.aifei.i18n.I18nKit;
import cn.hg.aifei.i18n.internal.Locales;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * {@code #i18n(key, [locale=], args...)} 取文案指令（非承诺 API）。
 *
 * <p>具名参数 {@code locale=} 位置无关，其余按书写顺序为 {@code key} 与 {@code args}；
 * 取值校验、回退链与插值全部由 {@link I18nKit#message(Locale, String, Object...)} 统一完成，
 * 本类只做参数切分与求值。</p>
 *
 * <pre>
 * #i18n('hello', locale='zh-CN', 'Bob')
 * #i18n(locale='zh-CN', 'hello', 'Bob')     → key=hello, locale=zh-CN, args=[Bob]
 * #i18n('hello', 'Bob')                     → 生效 locale，Bob 是 args[0]
 * </pre>
 */
public class I18nDirective extends Directive {

    /** 局部语言具名参数名。 */
    private static final String LOCALE_PARAM = "locale";

    private Assign localeAssign;
    private Expr[] positional;

    /** 解析期只做结构化切分、不求值（具名参数重复在此抛出）。 */
    @Override
    public void setExprList(ExprList exprList) {
        this.localeAssign = findLocaleAssign(exprList);
        this.positional = positionalOf(exprList, this.localeAssign);
    }

    @Override
    public void exec(Env env, Scope scope, Writer writer) {
        Locale locale = localeValue(scope);
        Object[] values = new Object[positional.length];
        for (int i = 0; i < positional.length; i++) {
            values[i] = positional[i].eval(scope);
        }
        String key = positional.length == 0 || values[0] == null ? null : String.valueOf(values[0]);
        Object[] args = positional.length > 1 ? Arrays.copyOfRange(values, 1, values.length) : new Object[0];
        write(writer, I18nKit.message(locale, key, args));
    }

    /** 抽出具名参数 {@code locale=} 的赋值节点（只记节点不求值）；同名重复即 IAE。 */
    private static Assign findLocaleAssign(ExprList exprList) {
        Assign found = null;
        for (Expr expr : exprList.getExprArray()) {
            if (expr instanceof Assign && LOCALE_PARAM.equals(((Assign) expr).getId())) {
                if (found != null) {
                    throw new IllegalArgumentException("i18n 指令具名参数 " + LOCALE_PARAM + " 重复");
                }
                found = (Assign) expr;
            }
        }
        return found;
    }

    /** 按书写顺序返回位置参数（剔除已识别的 {@code locale=} 节点）。 */
    private static Expr[] positionalOf(ExprList exprList, Assign localeAssign) {
        List<Expr> positional = new ArrayList<Expr>();
        for (Expr expr : exprList.getExprArray()) {
            if (localeAssign == null || expr != localeAssign) {
                positional.add(expr);
            }
        }
        return positional.toArray(new Expr[positional.size()]);
    }

    /** 求值具名参数 {@code locale=}：未给 / 空白 = 未提供（{@code null}），非空非法即 IAE。 */
    private Locale localeValue(Scope scope) {
        if (localeAssign == null) {
            return null;
        }
        Object raw = localeAssign.getRight().eval(scope);
        String tag = raw == null ? null : String.valueOf(raw);
        if (tag == null || tag.trim().isEmpty()) {
            return null;
        }
        return Locales.toLocale(Locales.normalize(tag));
    }
}
