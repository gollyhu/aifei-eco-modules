/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.enjoy.directive;

import cn.aifei.enjoy.Engine;
import cn.hg.aifei.i18n.MessageSource;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * {@code #i18n} 指令对内联默认文本的透传：key 原样进 I18nKit，切分/校验/清空全部由 engine 完成。
 *
 * <pre>
 * 命中   #i18n('greet|你好 {0}', 'aifei')          → 用译文插值
 * 未命中 #i18n('miss.key|你好 {0}', 'aifei', lang='zh-CN') → 占位符清空
 * 空默认 #i18n('miss.key|', lang='zh-CN')          → ""
 * 空白键 #i18n('|你好', lang='zh-CN')              → IAE「key 不能为空」
 * </pre>
 */
public class InlineDefaultTextDirectiveTest {

    private Engine engine;

    @Before
    public void setUp() {
        installFacade();
        this.engine = Engine.create("InlineDefaultTextDirectiveTest-" + System.nanoTime());
        this.engine.setCacheStringTemplate(false);
        DirectiveRegistrar.register(this.engine);
        LocaleContext.clear();
        DirectivePageState.clear();
    }

    @After
    public void tearDown() {
        LocaleContext.clear();
        DirectivePageState.clear();
        I18nHolder.clear();
    }

    private static void installFacade() {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "zh-CN");
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> sources = new ArrayList<MessageSource>();
        sources.add(new FakeMessageSource("properties").put("zh-CN", "greet", "你好，{0}"));
        I18nHolder.install(new I18nEngine(config, sources));
    }

    private String render(String template) {
        return engine.getTemplateByString(template).renderToString(new HashMap<String, Object>());
    }

    /** 命中：默认文本被完全忽略，按译文 + args 插值。 */
    @Test
    public void directiveHitIgnoresDefaultText() {
        assertEquals("你好，aifei", render("#i18n('greet|你好 {0}', 'aifei')"));
        assertEquals("你好，aifei", render("#i18n('greet|完全不同的默认文本', 'aifei', lang='zh-CN')"));
        assertEquals("你好，{0}", render("#i18n('greet|默认文本 {0}', lang='zh-CN')"));
    }

    /** 未命中：默认文本占位符清空（不使用 args 填充），尾随空格保留。 */
    @Test
    public void directiveMissClearsDefaultTextPlaceholders() {
        assertEquals("你好 ", render("#i18n('miss.key|你好 {0}', 'aifei', lang='zh-CN')"));
        assertEquals("共  条", render("#i18n('miss.key|共 {0,number} 条', lang='zh-CN')"));
    }

    /** 未命中 + 空默认文本：输出空串。 */
    @Test
    public void directiveMissWithEmptyDefaultText() {
        assertEquals("", render("#i18n('miss.key|', lang='zh-CN')"));
    }

    /** 真 key 空 / 空白：IAE，文案逐字「key 不能为空」。 */
    @Test
    public void directiveBlankRealKeyRejected() {
        assertIae("#i18n('|你好', lang='zh-CN')");
        assertIae("#i18n('   |你好', lang='zh-CN')");
    }

    private void assertIae(String template) {
        try {
            render(template);
            fail("期望 IllegalArgumentException，模板: " + template);
        } catch (IllegalArgumentException e) {
            assertTrue("异常消息应为「key 不能为空」，实际: " + e.getMessage(),
                    e.getMessage() != null && e.getMessage().contains("key 不能为空"));
        }
    }
}
