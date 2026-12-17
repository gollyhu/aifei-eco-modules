/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.support;

/**
 * 测试用隔离类加载器工厂：以真实类加载行为模拟「内核依赖缺失」环境。
 *
 * <p>不修改任何全局状态、不替换线程上下文加载器，只在被测代码显式传入时生效。</p>
 */
public final class IsolatedClassLoaders {

    private static final String CORE_PACKAGE_PREFIX = "org.dromara.email.";

    private IsolatedClassLoaders() {
    }

    /**
     * 屏蔽邮件内核包（{@code org.dromara.email.*}）的类加载器（模拟未引入内核依赖）。
     *
     * @return 类加载器
     */
    public static ClassLoader blockingMailCore() {
        return new ClassLoader(IsolatedClassLoaders.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith(CORE_PACKAGE_PREFIX)) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };
    }
}
