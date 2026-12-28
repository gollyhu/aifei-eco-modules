/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.demo.service;

import cn.aifei.core.Path;
import cn.aifei.db.core.Db;
import cn.aifei.db.core.Row;
import cn.aifei.util.PropKit;
import cn.aifei.util.StrUtil;
import cn.hg.aifei.i18n.FormatKit;
import cn.hg.aifei.i18n.I18nKit;
import cn.hg.aifei.i18n.LanguageBundle;
import cn.aifei.eco.arch.In;
import cn.aifei.eco.arch.Out;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 演示 Service：真实 Enjoy 渲染 #i18n 指令 + 语言包下发 + 货币格式化。
 *
 * <p>请求语言统一由 {@code I18nHandler} 从 {@code ?lang=} 或 {@code Accept-Language} 绑定，
 * 端点内一律读 {@link I18nKit#locale()}；所有端点 HTTP 状态恒 200，语义由信封 code 承载。
 * 页面结构 / 状态卡 / 优先级卡由模板指令渲染；控件文案走 bundle JSON；货币符号由
 * {@link FormatKit} 产出，demo 不写死符号常量。</p>
 */
@Path("/i18n/demo")
public class I18nDemoService {

    /** money 端点默认演示金额。 */
    private static final double DEFAULT_AMOUNT = 12800.0D;

    /**
     * 演示主页面：把生效 locale 与整包元数据放 model，模板用 {@code #(lang)} / {@code #(dir)} 输出。
     *
     * @return view，data = { lang, localeName, dir, defaultLocale }
     */
    @Path("page")
    public Out page() {
        return Out.ok().view("/i18n/index.html").data(pageModel());
    }

    /**
     * 语言包下发：前端控件文案走此四字段 JSON（原文含 {0}）。
     *
     * @return data = { locale, localeName, dir, messages }
     */
    @Path("bundle")
    public Out bundle() {
        Locale locale = I18nKit.locale();
        LanguageBundle bundle = I18nKit.bundle(locale);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("locale", locale.toLanguageTag());
        data.put("localeName", bundle.localeName());
        data.put("dir", bundle.dir());
        data.put("messages", bundle.messages());
        return Out.ok().data(data);
    }

    /**
     * Accept-Language 端到端：请求头经 I18nHandler 绑定上下文，页面 locale 自动切换。
     *
     * @param in 请求输入（Accept-Language 头）
     * @return data = { acceptLanguage, title, hello }，文案本身证明 locale 切换生效
     */
    @Path("header")
    public Out header(In in) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("acceptLanguage", in.getHeader("Accept-Language"));
        data.put("title", I18nKit.message("page.title"));
        data.put("hello", I18nKit.message("hello", "Bob"));
        return Out.ok().data(data);
    }

    /**
     * RTL iframe 页面：iframe 以 {@code ?lang=ar-SA} 请求，绑定后 {@code #i18n(key)} 与
     * {@code #(dir)} 全部按该语言渲染。
     *
     * @return view，data 同 {@link #page()}
     */
    @Path("rtl")
    public Out rtl() {
        return Out.ok().view("/i18n/rtl.html").data(pageModel());
    }

    /**
     * 货币展示：demo 演示逻辑选币种（en-US→USD / ja-JP→JPY / 其它→CNY），
     * 符号与小数位一律由 {@link FormatKit} 产出，demo 不写死符号表。
     *
     * @param in 请求输入（可选 {@code ?amount=yy}）
     * @return data = { locale, currencyCode, amount, formatted, symbol }
     */
    @Path("money")
    public Out money(In in) {
        Locale locale = I18nKit.locale();
        String tag = locale.toLanguageTag();
        String currencyCode = "en-US".equals(tag) ? "USD" : "ja-JP".equals(tag) ? "JPY" : "CNY";
        Double amountParam = in.getDouble("amount");
        double amount = amountParam == null ? DEFAULT_AMOUNT : amountParam.doubleValue();
        String formatted = FormatKit.formatCurrency(locale, amount, currencyCode);

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("locale", tag);
        data.put("currencyCode", currencyCode);
        data.put("amount", amount);
        data.put("formatted", formatted);
        data.put("symbol", leadingSymbol(formatted));
        return Out.ok().data(data);
    }

    /**
     * 可编辑译文列表：只列 Db 表中该 locale 已有的 key，避免改了却 UPDATE 不到。
     *
     * @return data = { locale, items: [{ key, value }] }
     */
    @Path("editable")
    public Out editable() {
        String locale = I18nKit.locale().toLanguageTag();
        List<Row> rows = Db.sql("SELECT msg_key, content FROM i18n_message WHERE locale=? ORDER BY msg_key", locale).find();
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        if (rows != null) {
            for (Row row : rows) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("key", row.getStr("msg_key"));
                item.put("value", row.getStr("content"));
                items.add(item);
            }
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("locale", locale);
        data.put("items", items);
        return Out.ok().data(data);
    }

    /**
     * 保存译文：命中已有行才 UPDATE，成功后立即刷新门面（TTL 内不刷新仍读旧值）。
     *
     * @param in 请求输入（{@code ?lang=} 绑定 locale；JSON body { key, value }）
     * @return code=0 已保存并刷新；参数空白或译文不存在返回 fail
     */
    @Path("save")
    public Out save(In in) {
        String key = in.getStr("key");
        String value = in.getStr("value");
        if (StrUtil.isBlank(key) || StrUtil.isBlank(value)) {
            return Out.fail("key / value 不能为空");
        }
        int rows = Db.sql("UPDATE i18n_message SET content=? WHERE locale=? AND msg_key=?",
                value, I18nKit.locale().toLanguageTag(), key).update();
        if (rows == 0) {
            return Out.fail("译文不存在，请刷新列表");
        }
        I18nKit.refresh();
        return Out.ok("已保存并刷新");
    }

    /** 页面 model：生效 locale、语言名、方向与默认语言（page 与 rtl 共用）。 */
    private static Map<String, Object> pageModel() {
        Locale locale = I18nKit.locale();
        Map<String, Object> model = new LinkedHashMap<String, Object>();
        model.put("lang", locale.toLanguageTag());
        model.put("localeName", I18nKit.bundle(locale).localeName());
        model.put("dir", I18nKit.dir());
        model.put("defaultLocale", PropKit.get("i18n.defaultLocale"));
        return model;
    }

    /** 从 FormatKit 输出中截取首个数字之前的符号片段（符号来自 JDK，不自建映射表）。 */
    private static String leadingSymbol(String formatted) {
        for (int i = 0; i < formatted.length(); i++) {
            char c = formatted.charAt(i);
            if (Character.isDigit(c)) {
                return formatted.substring(0, i).trim();
            }
        }
        return "";
    }
}
