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
import java.util.Arrays;
import java.util.Locale;

/**
 * {@code #i18n(...)} 取文案指令（非承诺 API）。
 *
 * <p>位置无关抽取两个具名参数 {@code locale=} / {@code default=}，其余按原顺序切为 key + args，
 * 选语言层后统一经 {@link I18nKit#messageOrDefault(Locale, String, String, Object...)} 分发；
 * 回退链 / 规范化 / 插值 / 默认文案三分支全部由 I18nKit 内部唯一定义点完成，本类零复制。</p>
 *
 * <pre>
 * #i18n('hello', locale='zh-CN', 'Bob')
 * #i18n(locale='zh-CN', 'hello', 'Bob')            → key=hello, locale=zh-CN, args=[Bob]
 * #i18n('greet', default='你好 {0}', 'Bob')        → key=greet, default=你好 {0}, args=[Bob]
 * </pre>
 */
public class I18nDirective extends Directive {

    private Assign localeAssign;
    private Assign defaultAssign;
    private Expr[] positional;

    /**
     * 解析期只做结构化切分，不求值（具名参数重复在此抛出）。
     */
    @Override
    public void setExprList(ExprList exprList) {
        this.localeAssign = DirectiveArgs.findNamedAssign(exprList, DirectiveArgs.LOCALE_PARAM);
        this.defaultAssign = DirectiveArgs.findNamedAssign(exprList, DirectiveArgs.DEFAULT_PARAM);
        this.positional = DirectiveArgs.positionalOf(exprList, this.localeAssign, this.defaultAssign);
    }

    @Override
    public void exec(Env env, Scope scope, Writer writer) {
        // ① 局部 locale（具名参数右值读值，禁用 Assign.eval 以免污染 scope）；空白 = 未提供
        String localeVal = null;
        if (localeAssign != null) {
            localeVal = DirectiveArgs.normalizeLangOptional(localeAssign.getRight().eval(scope));
        }

        // ② 默认文案（具名参数右值读值）；null 右值 = 未提供，其余按字符串
        String defaultVal = null;
        if (defaultAssign != null) {
            Object raw = defaultAssign.getRight().eval(scope);
            defaultVal = raw == null ? null : String.valueOf(raw);
        }

        // ③ 位置参数按序求值：第一个 = key，第二个起 = args
        if (positional.length == 0) {
            throw new IllegalArgumentException("key 不能为空");
        }
        Object[] pos = new Object[positional.length];
        for (int i = 0; i < positional.length; i++) {
            pos[i] = positional[i].eval(scope);
        }
        String key = String.valueOf(pos[0]);
        Object[] args = positional.length > 1
                ? Arrays.copyOfRange(pos, 1, pos.length) : new Object[0];

        // ④ 选语言层：局部 locale > 页面级 #lang > 当前生效 locale（唯一落点）
        String effLocale = localeVal != null ? localeVal : DirectivePageState.effectivePageLang();

        // ⑤ 单一分发：统一走 messageOrDefault 四参入口（无参路径同样走此入口）
        write(writer, I18nKit.messageOrDefault(Locale.forLanguageTag(effLocale), key, defaultVal, args));
    }
}
