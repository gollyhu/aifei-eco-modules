/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.email.support;

/**
 * 测试用隔离类加载器工厂：以真实类加载行为模拟「邮件内核依赖缺失」环境。
 *
 * <p>不修改任何全局状态、不替换线程上下文加载器，只在被测代码显式传入时生效。</p>
 */
public final class IsolatedClassLoaders {

    private static final String MAIL_PACKAGE_PREFIX = "javax.mail.";
    private static final String ACTIVATION_PACKAGE_PREFIX = "javax.activation.";

    /**
     * 私有构造：工具类不允许实例化。
     */
    private IsolatedClassLoaders() {
    }

    /**
     * 屏蔽邮件协议包与激活框架包（{@code javax.mail.*} 与 {@code javax.activation.*}）的类加载器。
     *
     * @return 类加载器
     */
    public static ClassLoader blockingMailCore() {
        return new BlockingClassLoader(MAIL_PACKAGE_PREFIX, ACTIVATION_PACKAGE_PREFIX);
    }

    /**
     * 只屏蔽激活框架包（{@code javax.activation.*}）的类加载器：邮件协议包仍可正常加载。
     *
     * @return 类加载器
     */
    public static ClassLoader blockingActivation() {
        return new BlockingClassLoader(ACTIVATION_PACKAGE_PREFIX);
    }

    /**
     * 按前缀屏蔽类加载的类加载器（未命中的类交给父加载器正常加载）。
     */
    private static final class BlockingClassLoader extends ClassLoader {

        private final String[] blockedPrefixes;

        /**
         * @param blockedPrefixes 需要屏蔽的包前缀
         */
        BlockingClassLoader(String... blockedPrefixes) {
            super(IsolatedClassLoaders.class.getClassLoader());
            this.blockedPrefixes = blockedPrefixes.clone();
        }

        /**
         * 命中屏蔽前缀即报告类不存在，其余交给父加载器。
         *
         * @param name    类全限定名
         * @param resolve 是否解析
         * @return 类对象
         * @throws ClassNotFoundException 命中屏蔽前缀
         */
        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            for (String prefix : blockedPrefixes) {
                if (name.startsWith(prefix)) {
                    throw new ClassNotFoundException(name);
                }
            }
            return super.loadClass(name, resolve);
        }
    }
}
