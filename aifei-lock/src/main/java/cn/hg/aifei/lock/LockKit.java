/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.lock;

import cn.hg.aifei.lock.internal.LockErrors;
import cn.hg.aifei.lock.internal.LockHolder;
import cn.hg.aifei.lock.internal.LockNames;
import cn.hg.aifei.lock.internal.LockStore;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * 加锁入口：唯一创建 {@link Lock} 句柄的地方。
 *
 * <p>锁语义只依赖存储侧三条原子命令；参数校验先于装配检查，因此「参数错误」不会被「模块未装配」
 * 掩盖。锁只尝试一次：抢不到返回 {@code null}，等待与重试由调用方决定；存储故障抛
 * {@link LockException}，两者严格区分。</p>
 */
public final class LockKit {

    /**
     * 租约下限，与 cache 侧 TTL 校验对齐；上限由 cache 承担。
     */
    private static final Duration MIN_LEASE = Duration.ofMillis(1);

    /** 禁止创建工具类实例。 */
    private LockKit() {
    }

    /**
     * 尝试加锁一次，不等待。
     *
     * @param name 锁名
     * @param lease 租约时长，至少 1ms
     * @return 成功时返回句柄；抢不到时返回 {@code null}
     * @throws IllegalArgumentException 锁名为空、含空白、长度超过 128，租约为 {@code null} 或小于 1ms
     * @throws IllegalStateException 本模块未装配
     * @throws LockException 存储不可用、超时或序列化失败；不返回 {@code null}
     */
    public static Lock tryLock(String name, Duration lease) {
        LockNames.requireName(name);
        requireLease(lease);
        return acquire(LockHolder.get(), name, lease);
    }

    /**
     * 加锁后执行动作并自动释放：抢不到锁时返回 {@code null} 且不执行 {@code action}。
     *
     * <p>等价于 {@code tryLock(name, lease)} 成功后执行 {@code action}、finally 中调 {@link Lock#close()}：
     * {@code action} 的返回值原样返回，{@code action} 抛出的异常原样传播，锁仍会释放。释放失败按 ERROR
     * 记录并吞掉（同 {@link Lock#close()}），不覆盖 {@code action} 的结果或异常。</p>
     *
     * @param name 锁名
     * @param lease 租约时长，至少 1ms
     * @param action 持锁期间执行的动作，不得为 {@code null}
     * @param <T> 动作返回值类型
     * @return 动作的返回值；抢不到锁时返回 {@code null}
     * @throws IllegalArgumentException 锁名非法、租约为 {@code null} 或小于 1ms，或 {@code action} 为 {@code null}
     * @throws IllegalStateException 本模块未装配
     * @throws LockException 加锁时存储不可用、超时或序列化失败；不返回 {@code null}
     */
    public static <T> T withLock(String name, Duration lease, Supplier<T> action) {
        LockNames.requireName(name);
        requireLease(lease);
        if (action == null) {
            throw LockErrors.newNullAction();
        }
        LockStore store = LockHolder.get();
        Lock lock = acquire(store, name, lease);
        if (lock == null) {
            return null;
        }
        try {
            return action.get();
        } finally {
            lock.close();
        }
    }

    /** 生成标识并尝试一次加锁；存储异常按包装规则上抛。 */
    private static Lock acquire(LockStore store, String name, Duration lease) {
        String token = LockNames.newToken();
        boolean acquired;
        try {
            acquired = store.tryAcquire(name, token, lease);
        } catch (RuntimeException e) {
            throw LockErrors.wrap("acquire", name, e);
        }
        return acquired ? new Lock(name, token, lease, store) : null;
    }

    /** 校验租约非空且不低于下限；上限由 cache 的 TTL 校验承担并原样抛出 {@link IllegalArgumentException}。 */
    private static void requireLease(Duration lease) {
        if (lease == null) {
            throw LockErrors.newNullLease();
        }
        if (lease.compareTo(MIN_LEASE) < 0) {
            throw LockErrors.newLeaseTooSmall();
        }
    }
}
