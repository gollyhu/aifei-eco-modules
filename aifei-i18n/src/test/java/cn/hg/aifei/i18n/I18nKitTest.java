/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n;

import cn.hg.aifei.i18n.internal.I18nConfig;
import cn.hg.aifei.i18n.internal.I18nEngine;
import cn.hg.aifei.i18n.internal.I18nHolder;
import cn.hg.aifei.i18n.internal.LocaleContext;
import cn.hg.aifei.i18n.support.FakeMessageSource;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * 取文案核心路径单测（回退链、叠加顺序、缓存、并发、入参校验）。
 */
public class I18nKitTest {

    @After
    public void tearDown() {
        I18nHolder.clear();
        LocaleContext.clear();
    }

    private static void install(String defaultLocale, long ttl, FakeMessageSource... sources) {
        Properties props = new Properties();
        props.setProperty(I18nConfig.KEY_DEFAULT_LOCALE, defaultLocale);
        props.setProperty(I18nConfig.KEY_CACHE_TTL, String.valueOf(ttl));
        I18nConfig config = I18nConfig.parse(props);
        List<MessageSource> list = new ArrayList<MessageSource>(Arrays.asList(sources));
        I18nHolder.install(new I18nEngine(config, list));
    }

    @Test
    public void messageHitWithLocale() {
        install("en", 60000, new FakeMessageSource("properties").put("zh-CN", "login.title", "登录"));
        assertEquals("登录", I18nKit.message(Locale.forLanguageTag("zh-CN"), "login.title"));
    }

    @Test
    public void messagePlaceholderMissingArgKeptAsIs() {
        install("en", 60000, new FakeMessageSource("properties").put("en", "hello", "hello {0}"));
        assertEquals("hello Bob", I18nKit.messageOrDefault(Locale.forLanguageTag("en"), "hello", null, "Bob"));
        assertEquals("hello {0}", I18nKit.message(Locale.forLanguageTag("en"), "hello"));
    }

    @Test
    public void messageMissReturnsKeyNoThrow() {
        install("en", 60000, new FakeMessageSource("properties"));
        assertEquals("no.such.key", I18nKit.message(Locale.forLanguageTag("zh-CN"), "no.such.key"));
    }

    @Test
    public void emptyStringIsHit() {
        install("en", 60000, new FakeMessageSource("properties").put("zh-CN", "empty", ""));
        assertEquals("", I18nKit.message(Locale.forLanguageTag("zh-CN"), "empty"));
    }

    @Test
    public void fallbackToDefaultLocaleAcrossSources() {
        install("en", 60000,
                new FakeMessageSource("db"),
                new FakeMessageSource("properties").put("en", "k", "default-value"));
        assertEquals("default-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void overlayOrderFirstHitWins() {
        install("en", 60000,
                new FakeMessageSource("first").put("zh-CN", "k", "first-value"),
                new FakeMessageSource("second").put("zh-CN", "k", "second-value"));
        assertEquals("first-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void cacheHitWithinTtl() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install("en", 60000, source);
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        assertEquals("TTL 内来源只被调用一次", 1, source.getCalls());
    }

    @Test
    public void ttlZeroBypassesCache() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install("en", 0, source);
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        assertEquals("TTL≤0 每次回源", 2, source.getCalls());
    }

    @Test
    public void ttlExpiryReloads() {
        // TTL 到期由时间自然推进触发，用例不使用 Thread.sleep。
        // 采用极小 TTL + 有界轮询（nanoTime 截止时间），时间推进后即触发回源。
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install("en", 1L, source);
        I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"); // 首次加载并写入缓存
        long deadlineNanos = System.nanoTime() + 2_000_000_000L; // 2 秒上限，防止死循环
        while (source.getCalls() < 2 && System.nanoTime() < deadlineNanos) {
            I18nKit.message(Locale.forLanguageTag("zh-CN"), "k");
        }
        assertEquals("TTL 到期后回源", 2, source.getCalls());
    }

    @Test
    public void refreshClearsCache() {
        FakeMessageSource source = new FakeMessageSource("properties").put("zh-CN", "k", "v");
        install("en", 60000, source);
        assertEquals("v", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        I18nKit.refresh();
        assertEquals("v", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
        assertEquals("refresh 后重新回源", 2, source.getCalls());
    }

    @Test
    public void sourceFailureFallsBackNoThrow() {
        install("en", 60000,
                new FakeMessageSource("db").failing(true),
                new FakeMessageSource("properties").put("zh-CN", "k", "ok"));
        assertEquals("ok", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void allSourcesFailReturnsKey() {
        install("en", 60000,
                new FakeMessageSource("db").failing(true),
                new FakeMessageSource("kv").failing(true));
        assertEquals("k", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void sourceFailureTriggersDefaultLocaleFallback() {
        install("en", 60000,
                new FakeMessageSource("db").failing(true),
                new FakeMessageSource("properties").put("en", "k", "en-value"));
        assertEquals("en-value", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void normalizedLocaleHit() {
        install("en", 60000, new FakeMessageSource("properties").put("zh-CN", "k", "规范值"));
        assertEquals("规范值", I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
    }

    @Test
    public void rootLocaleTreatedAsAbsent() {
        install("zh-CN", 60000, new FakeMessageSource("properties").put("zh-CN", "k", "值"));
        assertEquals("ROOT 视为未提供 → 走四级优先级落 defaultLocale",
                "值", I18nKit.message(Locale.ROOT, "k"));
    }

    @Test
    public void blankKeyThrows() {
        install("en", 60000, new FakeMessageSource("properties"));
        assertEquals("key 不能为空",
                assertThrows(IllegalArgumentException.class, () -> I18nKit.message(null)).getMessage());
        assertEquals("key 不能为空",
                assertThrows(IllegalArgumentException.class, () -> I18nKit.message(null)).getMessage());
    }

    @Test
    public void concurrentLocalesDoNotBleed() throws InterruptedException {
        install("en", 60000,
                new FakeMessageSource("properties")
                        .put("zh-CN", "k", "中文").put("en", "k", "English"));
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> zhResult = new AtomicReference<>();
        final AtomicReference<String> enResult = new AtomicReference<>();
        Thread zh = new Thread(new Runnable() {
            @Override
            public void run() {
                await(latch);
                zhResult.set(I18nKit.message(Locale.forLanguageTag("zh-CN"), "k"));
            }
        });
        Thread en = new Thread(new Runnable() {
            @Override
            public void run() {
                await(latch);
                enResult.set(I18nKit.message(Locale.forLanguageTag("en"), "k"));
            }
        });
        zh.start();
        en.start();
        latch.countDown();
        zh.join();
        en.join();
        assertEquals("中文", zhResult.get());
        assertEquals("English", enResult.get());
    }

    @Test
    public void serviceAndTemplateRenderShareSameEntry() {
        install("en", 60000, new FakeMessageSource("properties").put("zh-CN", "login.title", "登录"));
        String serviceValue = I18nKit.message(Locale.forLanguageTag("zh-CN"), "login.title");
        // 消费方模板函数的一行调用：与服务层同一入口、同一回退语义
        java.util.function.Function<String, String> template = key -> I18nKit.message(Locale.forLanguageTag("zh-CN"), key);
        assertEquals(serviceValue, template.apply("login.title"));
        assertTrue("模板渲染应逐字等价服务层", "登录".equals(template.apply("login.title")));
    }

    @Test
    public void fullFormIsReusableAcrossCalls() {
        install("en", 60000, new FakeMessageSource("properties")
                .put("zh-CN", "hello", "你好，{0}").put("zh-CN", "plain", "纯文案"));
        assertEquals("你好，Bob", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "hello", null, "Bob"));
        assertEquals("纯文案", I18nKit.message(Locale.forLanguageTag("zh-CN"), "plain"));
        assertEquals("同一入口重复调用结果稳定", "你好，Ann", I18nKit.messageOrDefault(Locale.forLanguageTag("zh-CN"), "hello", null, "Ann"));
    }

    @Test
    public void secondPositionalIsArgNotLocale() {
        install("en", 60000, new FakeMessageSource("properties")
                .put("en", "hello", "hello {0}")
                .put("zh-CN", "hello", "你好，{0}"));
        assertEquals("第二位置参是 {0} 插值参数，非 locale", "hello Bob",
                I18nKit.messageOrDefault("hello", null, "Bob"));
        assertEquals("无参路径保留占位符", "hello {0}", I18nKit.message("hello"));
        assertEquals("合法 locale 串作参数仍不切换 locale", "hello zh-CN",
                I18nKit.messageOrDefault("hello", null, "zh-CN"));
    }

    /** 公共方法与设计文档逐字一致：4 个方法名、6 个签名，无旧契约载体方法。 */
    @Test
    public void publicMethodSurfaceMatchesDesign() {
        Map<String, Integer> counts = new HashMap<String, Integer>();
        for (Method method : I18nKit.class.getDeclaredMethods()) {
            if (method.isSynthetic()) {
                continue;
            }
            assertTrue("I18nKit 方法应为 public static: " + method.getName(),
                    Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()));
            Integer old = counts.get(method.getName());
            counts.put(method.getName(), old == null ? 1 : old + 1);
        }
        Map<String, Integer> expected = new HashMap<String, Integer>();
        expected.put("message", 2);
        expected.put("messageOrDefault", 2);
        expected.put("bundle", 1);
        expected.put("refresh", 1);
        assertEquals("I18nKit 公共方法集合应与设计文档逐字一致", expected, counts);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
