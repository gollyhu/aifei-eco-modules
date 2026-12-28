/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.lock.support;

import cn.hg.aifei.cache.Cache;
import cn.hg.aifei.cache.Counter;
import cn.hg.aifei.cache.internal.CacheProviders;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 缓存替身工厂：以动态代理实现 {@link Cache} 与 {@link CacheProviders.CounterSource}，仅支持 {@code supportsCas}
 * 与 {@code createCounter}，其余方法抛 {@link UnsupportedOperationException}。
 */
public final class FakeCaches {

    /**
     * 禁止创建工具类实例。
     */
    private FakeCaches() {
    }

    /**
     * 创建能力声明为指定值的主缓存替身。
     *
     * @param supportsCas 能力声明返回值
     * @param checks 能力查询计数；为 {@code null} 时不计数
     * @return 缓存替身
     */
    public static CacheProviders.Instance capability(boolean supportsCas, AtomicInteger checks) {
        return new CacheProviders.Instance(create(supportsCas, checks, null), null);
    }

    /**
     * 创建能力查询自身抛异常的主缓存替身。
     *
     * @param error 能力查询要抛出的异常
     * @return 缓存替身
     */
    public static CacheProviders.Instance failingCapability(RuntimeException error) {
        return new CacheProviders.Instance(create(false, null, error), null);
    }

    /**
     * 创建缓存替身。
     *
     * @param supportsCas 能力声明返回值
     * @param checks 能力查询计数
     * @param capabilityError 能力查询要抛出的异常；非空时优先于返回值
     * @return 缓存替身
     */
    private static Cache create(boolean supportsCas, AtomicInteger checks,
                                RuntimeException capabilityError) {
        final Counter counter = (Counter) Proxy.newProxyInstance(
                FakeCaches.class.getClassLoader(),
                new Class<?>[]{Counter.class},
                new UnsupportedHandler("counter"));
        InvocationHandler handler = new InvocationHandler() {
            /** 处理能力查询与计数器工厂，其余方法一律不支持。 */
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                if (method.getDeclaringClass() == Object.class) {
                    return objectMethod(proxy, "FakeCache", method, args);
                }
                String name = method.getName();
                if ("createCounter".equals(name)) {
                    return counter;
                }
                if ("supportsCas".equals(name)) {
                    if (capabilityError != null) {
                        throw capabilityError;
                    }
                    if (checks != null) {
                        checks.incrementAndGet();
                    }
                    return supportsCas;
                }
                throw new UnsupportedOperationException("cache." + name);
            }
        };
        return (Cache) Proxy.newProxyInstance(
                FakeCaches.class.getClassLoader(),
                new Class<?>[]{Cache.class, CacheProviders.CounterSource.class},
                handler);
    }

    /**
     * 统一处理 {@code Object} 的 toString / hashCode / equals。
     *
     * @param proxy 代理对象
     * @param label {@code toString} 返回的标签
     * @param method 被调用的方法
     * @param args 调用参数
     * @return 方法返回值
     */
    private static Object objectMethod(Object proxy, String label, Method method, Object[] args) {
        String name = method.getName();
        if ("toString".equals(name)) {
            return label;
        }
        if ("hashCode".equals(name)) {
            return System.identityHashCode(proxy);
        }
        return proxy == args[0];
    }

    /**
     * 除 {@code Object} 方法外一律不支持的处理器。
     */
    private static final class UnsupportedHandler implements InvocationHandler {

        /**
         * 异常消息前缀，用于区分被调用的替身。
         */
        private final String prefix;

        /**
         * 用指定前缀创建处理器。
         *
         * @param prefix 异常消息前缀
         */
        private UnsupportedHandler(String prefix) {
            this.prefix = prefix;
        }

        /** {@code Object} 方法照常处理，其余一律抛 {@link UnsupportedOperationException}。 */
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if (method.getDeclaringClass() == Object.class) {
                return objectMethod(proxy, "Fake" + prefix, method, args);
            }
            throw new UnsupportedOperationException(prefix + "." + method.getName());
        }
    }
}
