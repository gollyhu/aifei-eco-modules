/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache.internal;

import cn.hg.aifei.cache.Cache;
import cn.hg.aifei.cache.CacheTestUtil;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * {@link CacheProviders} 的内置后端、按类型复用、异常用例与「无注册通道」用例。
 */
public class CacheProvidersTest {

    /**
     * 装配表<b>内置</b> {@code jedis} 与 {@code caffeine} 两个后端，无需外部注册。
     *
     * <p>只断言「包含」而不断言「恰好等于」：内置后端集合是进程级静态的。</p>
     */
    @Test
    public void shouldHaveBuiltInBackends() {
        assertTrue(CacheProviders.supportedTypes().containsAll(Arrays.asList("jedis", "caffeine")));
        assertEquals("jedis", CacheProviders.getProvider("jedis").type());
        assertEquals("caffeine", CacheProviders.getProvider("caffeine").type());
    }

    /**
     * {@code getProvider} 按类型复用同一个 provider；provider 无状态，配置在
     * {@link CacheProviders.Provider#build} 内现读现用，因此复用安全。
     */
    @Test
    public void shouldReturnReusableProvider() {
        assertSame(CacheProviders.getProvider("caffeine"), CacheProviders.getProvider("caffeine"));
        assertSame(CacheProviders.getProvider("jedis"), CacheProviders.getProvider("jedis"));
    }

    /**
     * 无状态（防回归）：同一个被复用的 provider 连续两次 {@code build(...)}，各自按传入的
     * {@code prefix} 解析，产出互不影响的实例。
     *
     * <p>反例：provider 把解析结果存进自身字段，同一后端的多实例会互相串配置。本用例用「两个实例的
     * namespace 必须各自正确」钉死该不变量。</p>
     */
    @Test
    public void shouldBuildIndependentCachesFromReusedProvider() {
        CacheProviders.Provider reusable = CacheProviders.getProvider("caffeine");

        Cache first = reusable.build("first", "cache.first",
                CacheTestUtil.prop("cache.first.type", "caffeine", "cache.first.namespace", "ns-first")).cache();
        Cache second = reusable.build("second", "cache.second",
                CacheTestUtil.prop("cache.second.type", "caffeine", "cache.second.namespace", "ns-second")).cache();

        assertEquals("ns-first", first.namespace());
        assertEquals("ns-second", second.namespace());
    }

    /**
     * 后端集合是编译期事实：装配表不提供运行期注册通道，避免「谁都能往全局表里加后端」。
     */
    @Test
    public void shouldExposeNoRegistrationChannel() {
        for (Method method : CacheProviders.class.getDeclaredMethods()) {
            assertFalse("CacheProviders 不得暴露运行期注册通道: " + method.getName(),
                    "register".equals(method.getName()));
        }
    }

    /**
     * 未知类型的异常消息必须列出<b>已注册类型</b> —— 使类型白名单只有一个定义点。
     */
    @Test
    public void shouldListSupportedTypesForUnknownType() {
        IllegalArgumentException exception =
                assertThrows(IllegalArgumentException.class, () -> CacheProviders.getProvider("ghost"));
        assertTrue(exception.getMessage().contains("unsupported cache type: ghost"));
        assertTrue(exception.getMessage().contains("jedis"));
        assertTrue(exception.getMessage().contains("caffeine"));
    }

    /**
     * 装配表是纯静态工具类：不可实例化，{@code supportedTypes()} 不可修改。
     */
    @Test
    public void shouldExposeUnmodifiableTypes() throws Exception {
        assertThrows(UnsupportedOperationException.class, () -> CacheProviders.supportedTypes().add("gamma"));
        assertEquals("CacheProviders 只能有一个私有构造",
                1, CacheProviders.class.getDeclaredConstructors().length);
        assertTrue("CacheProviders 构造必须私有",
                Modifier.isPrivate(
                        CacheProviders.class.getDeclaredConstructors()[0].getModifiers()));
    }
}
