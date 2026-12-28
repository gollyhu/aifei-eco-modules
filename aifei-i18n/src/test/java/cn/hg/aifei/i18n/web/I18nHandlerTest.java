/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.web;

import cn.aifei.core.Handler;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.Locales;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Properties;
import java.util.function.Function;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Web 入口语言绑定与清理单测：绑定、白名单过滤、异常路径清理、同线程不串语言、未装配分支。
 */
public class I18nHandlerTest {

    private final Input input = (Input) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{Input.class}, (proxy, method, args) -> null);
    private final Output output = (Output) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{Output.class}, (proxy, method, args) -> null);

    @Before
    public void setUp() {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, "en");
        props.setProperty(I18nConfig.KEY_LOCALES, "zh-CN,en");
        I18nEngine.install(new I18nEngine(I18nConfig.parse(props), new ArrayList<cn.hg.aifei.i18n.MessageSource>()));
        Locales.clear();
    }

    @After
    public void tearDown() {
        Locales.clear();
        I18nEngine.clear();
    }

    @Test
    public void bindsLocaleForDownstream() throws Exception {
        final String[] observed = new String[1];
        TestableHandler handler = new TestableHandler(in -> "zh-CN,en;q=0.8");
        handler.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) {
                observed[0] = Locales.context();
            }
        });
        handler.handle("/", input, output);
        assertEquals("zh-CN", observed[0]);
    }

    @Test
    public void queryStringLambdaBindsSameAsHeader() throws Exception {
        final String[] observed = new String[1];
        // 消费方 lambda 读查询串：与读请求头走同一条解析与绑定链路
        TestableHandler handler = new TestableHandler(in -> "ja_JP");
        handler.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) {
                observed[0] = Locales.context();
            }
        });
        handler.handle("/", input, output);
        assertNull("白名单外的语种不绑定", observed[0]);
    }

    @Test
    public void clearsLocaleAfterRequest() throws Exception {
        TestableHandler handler = new TestableHandler(in -> "zh-CN");
        handler.handle("/", input, output);
        assertNull("请求结束应清理绑定", Locales.context());
    }

    @Test
    public void sameThreadTwoRequestsDoNotBleed() throws Exception {
        final String[] observed = new String[2];
        final int[] extractIndex = new int[1];
        TestableHandler handler = new TestableHandler(in -> extractIndex[0]++ == 0 ? "zh-CN" : "en");
        handler.setNext(new Handler<Input, Output>() {
            private int index;

            @Override
            public void handle(String path, Input in, Output out) {
                observed[index++] = Locales.context();
            }
        });
        handler.handle("/", input, output);
        handler.handle("/", input, output);
        assertEquals("zh-CN", observed[0]);
        assertEquals("en", observed[1]);
    }

    @Test
    public void clearsOnDownstreamException() {
        TestableHandler handler = new TestableHandler(in -> "zh-CN");
        handler.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) throws Exception {
                throw new IllegalStateException("业务异常");
            }
        });
        try {
            handler.handle("/", input, output);
            fail("下游异常应原样抛出");
        } catch (Exception e) {
            assertEquals("业务异常", e.getMessage());
        }
        assertNull("异常路径仍应清理绑定", Locales.context());
    }

    @Test
    public void extractorExceptionSwallowed() throws Exception {
        TestableHandler handler = new TestableHandler(in -> {
            throw new RuntimeException("取值失败");
        });
        handler.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) {
                assertNull("取值失败不绑定，落默认", Locales.context());
            }
        });
        handler.handle("/", input, output);
    }

    @Test
    public void nullExtractorFallsBackToDefault() throws Exception {
        final String[] observed = new String[1];
        TestableHandler testable = new TestableHandler(null);
        testable.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) {
                observed[0] = Locales.context();
            }
        });
        testable.handle("/", input, output);
        assertNull("未提供取值器时不绑定", observed[0]);
    }

    /** 未装配时非空声明抛未装配异常且不残留上下文；空白声明不访问引擎、直接透传。 */
    @Test
    public void unassembledWithDeclarationThrowsAndBlankPassesThrough() throws Exception {
        I18nEngine.clear();
        TestableHandler handler = new TestableHandler(in -> "zh-CN");
        try {
            handler.handle("/", input, output);
            fail("未装配且声明非空时应抛 IllegalStateException");
        } catch (IllegalStateException e) {
            assertTrue("异常消息应含未装配提示，实际: " + e.getMessage(),
                    e.getMessage() != null
                            && e.getMessage().contains("i18n 未装配或已停止，请先注册 I18nPlugin"));
        }
        assertNull("异常后上下文应为空", Locales.context());

        final boolean[] passed = new boolean[1];
        TestableHandler blank = new TestableHandler(in -> "   ");
        blank.setNext(new Handler<Input, Output>() {
            @Override
            public void handle(String path, Input in, Output out) {
                passed[0] = true;
            }
        });
        blank.handle("/", input, output);
        assertTrue("空白声明应直接透传下游", passed[0]);
        assertNull("空白声明不绑定上下文", Locales.context());
    }

    /** 暴露 protected next 的测试子类。 */
    private static final class TestableHandler extends I18nHandler<Input, Output> {
        private TestableHandler(Function<Input, String> acceptLanguage) {
            super(acceptLanguage);
        }

        private void setNext(Handler<Input, Output> nextHandler) {
            this.next = nextHandler;
        }
    }
}
