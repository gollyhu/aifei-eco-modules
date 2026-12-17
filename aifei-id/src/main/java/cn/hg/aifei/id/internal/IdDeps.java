/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.id.internal;

import cn.hg.aifei.cache.CacheKit;
import cn.hg.aifei.cache.Counter;
import cn.hg.aifei.cache.CounterKit;
import cn.hg.aifei.id.IdException;

/**
 * 可选依赖探测与共享后端能力校验的唯一定义点：本类是全模块唯一出现 {@code Class.forName} 的地方。
 *
 * <p>{@code aifei-cache} 与 {@code aifei-lock} 都是 {@code optional} 依赖，缺失时的默认后果是
 * {@code NoClassDefFoundError}（发生时机不可控，可能在首次发号的热路径上），对使用方不可读。本模块的
 * 策略与 workerId 来源由<b>配置在运行期决定</b>，因此在装配分支里按需探测，缺失即给出「请加哪个坐标」
 * 的明确消息，绝不降级。</p>
 *
 * <p>探测只做 {@code Class.forName(name, false, loader)}（不初始化类、不实例化、不扫描 SPI），探测通过后
 * 才由调用方引用相应类型。</p>
 *
 * <p>号段取段与 cache 模式 workerId 都依赖「一次原子自增拿到唯一区间 / 唯一序号」，这要求后端是
 * <b>共享存储</b>（{@code Cache#supportsCas() == true}，如 Redis）。本地 Caffeine 后端不支持条件操作，
 * 多实例会各自从 1 开始、必然重号，因此 {@link #requireSharedCounter()} 在启动期直接拒绝，不做降级。</p>
 *
 * <p>非承诺 API。</p>
 */
public final class IdDeps {

    /**
     * 计数门面类名，代表 {@code aifei-cache} 模块可用。
     */
    private static final String COUNTER_KIT_CLASS_NAME = "cn.hg.aifei.cache.CounterKit";

    /**
     * 锁门面类名，代表 {@code aifei-lock} 模块可用。
     */
    private static final String LOCK_KIT_CLASS_NAME = "cn.hg.aifei.lock.LockKit";

    /**
     * 协同模块名，用于装配未就绪时的消息定位。
     */
    private static final String DEPENDENCY = "aifei-cache";

    /**
     * 禁止创建工具类实例。
     */
    private IdDeps() {
    }

    /**
     * 探测 {@code aifei-cache} 是否在 classpath 上。
     *
     * @throws cn.hg.aifei.id.IdException {@code aifei-cache} 缺失
     */
    public static void requireCache() {
        if (!isPresent(COUNTER_KIT_CLASS_NAME)) {
            throw IdErrors.cacheMissing();
        }
    }

    /**
     * 探测 {@code aifei-lock} 是否在 classpath 上。
     *
     * @throws cn.hg.aifei.id.IdException {@code aifei-lock} 缺失
     */
    public static void requireLock() {
        if (!isPresent(LOCK_KIT_CLASS_NAME)) {
            throw IdErrors.lockMissing();
        }
    }

    /**
     * 取主计数器并校验后端为共享存储；只在 {@link #requireCache()} 探测通过后被调用。
     *
     * @return 主缓存派生出的主计数器，与号段分区共用命名空间
     * @throws IdException 缓存实例不可用（装配未就绪）或后端不是共享存储
     */
    public static Counter requireSharedCounter() {
        Counter counter;
        boolean shared;
        try {
            counter = CounterKit.use();
            shared = CacheKit.use().supportsCas();
        } catch (IdException e) {
            throw e;
        } catch (RuntimeException e) {
            throw IdErrors.assemblyNotReady(DEPENDENCY, String.valueOf(e.getMessage()));
        }
        if (!shared) {
            throw IdErrors.notSharedBackend();
        }
        return counter;
    }

    /**
     * 判断指定类是否可被加载（不初始化、不实例化）。
     *
     * @param className 全限定类名
     * @return 可加载时 {@code true}；类不存在或其依赖缺失（{@link LinkageError}）时 {@code false}
     */
    private static boolean isPresent(String className) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = IdDeps.class.getClassLoader();
        }
        try {
            Class.forName(className, false, loader);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        } catch (LinkageError e) {
            return false;
        }
    }
}
