/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.id;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import cn.hg.aifei.id.internal.CacheSegmentStore;
import cn.hg.aifei.id.internal.SegmentIdGenerator;
import cn.hg.aifei.id.support.FakeCounter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import org.junit.Test;

/**
 * 号段生成器单元测试：段内连续、耗尽取段、取段参数下传、取段失败包装、回退拦截与并发唯一性。
 *
 * <p>由 {@link CacheSegmentStore} 与脚本化 {@link FakeCounter} 驱动：计数器按脚本给出段末端或注入故障，
 * 逻辑键与参数下传、失败包装与回退检测全部走真实实现，零外部服务且用例可重复。</p>
 */
public class SegmentIdGeneratorTest {

    /**
     * 默认号段键。
     */
    private static final String DEFAULT_KEY = "default";

    /**
     * 用例使用的状态有效期（毫秒）。
     */
    private static final long TTL_MILLIS = 123456L;

    // ─────────── 段内连续与取段 ───────────

    /**
     * 首次发号即取段，段内从 {@code end - step + 1} 起连续递增。
     */
    @Test
    public void firstSegmentStartsFromOneAndStaysContiguous() {
        FakeCounter counter = new FakeCounter().scriptEnd(3L);
        SegmentIdGenerator generator = new SegmentIdGenerator(new CacheSegmentStore(counter),
                DEFAULT_KEY, 3, TTL_MILLIS);
        assertEquals(1L, generator.nextId());
        assertEquals(2L, generator.nextId());
        assertEquals(3L, generator.nextId());
        assertEquals("段内不应重复取段", 1, counter.calls());
    }

    /**
     * 号段用尽时在锁内同步取下一段，跨段继续递增且不重号。
     */
    @Test
    public void refillsAfterSegmentExhausted() {
        FakeCounter counter = new FakeCounter().scriptEnd(2L).scriptEnd(4L);
        SegmentIdGenerator generator = new SegmentIdGenerator(new CacheSegmentStore(counter),
                "orders", 2, TTL_MILLIS);
        assertEquals(1L, generator.nextId());
        assertEquals(2L, generator.nextId());
        assertEquals(3L, generator.nextId());
        assertEquals(4L, generator.nextId());
        assertEquals(2, counter.calls());
    }

    /**
     * 取段时把分区名、段键、段长与有效期如实下传给计数器。
     */
    @Test
    public void storeReceivesKeyStepAndTtl() {
        FakeCounter counter = new FakeCounter().scriptEnd(5L);
        SegmentIdGenerator generator = new SegmentIdGenerator(new CacheSegmentStore(counter),
                "orders", 5, TTL_MILLIS);
        assertEquals(1L, generator.nextId());
        assertEquals("__ID__", counter.lastCounterName());
        assertEquals("segment.orders", counter.lastKey());
        assertEquals(5L, counter.lastStep());
        assertEquals(Duration.ofMillis(TTL_MILLIS), counter.lastTtl());
    }

    // ─────────── 失败路径 ───────────

    /**
     * 取段时存储抛异常被包装为模块异常，消息逐字且保留根因。
     */
    @Test
    public void storeFailureWrappedWithCause() {
        IllegalStateException cause = new IllegalStateException("redis timeout");
        FakeCounter counter = new FakeCounter().failWith(cause);
        SegmentIdGenerator generator = new SegmentIdGenerator(new CacheSegmentStore(counter),
                "orders", 10, TTL_MILLIS);
        try {
            generator.nextId();
            fail("取段失败应抛出 IdException");
        } catch (IdException e) {
            assertEquals("segment store failed, cache: __ID__, key: orders, cause: redis timeout",
                    e.getMessage());
            assertSame("必须保留根因，便于定位底层存储问题", cause, e.getCause());
        }
    }

    /**
     * 新段起点不大于上次段末端（计数器过期或被重置）时拒绝发号，回退消息逐字。
     */
    @Test
    public void rollbackRejected() {
        FakeCounter counter = new FakeCounter().scriptEnd(2L).scriptEnd(2L);
        SegmentIdGenerator generator = new SegmentIdGenerator(new CacheSegmentStore(counter),
                "orders", 2, TTL_MILLIS);
        assertEquals(1L, generator.nextId());
        assertEquals(2L, generator.nextId());
        try {
            generator.nextId();
            fail("号段回退应抛出 IdException");
        } catch (IdException e) {
            assertEquals("segment rolled back, lastMax: 2, newSegment: [1, 2], "
                    + "the counter may have expired or been reset", e.getMessage());
        }
    }

    // ─────────── 共享存储语义与并发 ───────────

    /**
     * 共享计数器按 key 各自一条序列，互不干扰。
     */
    @Test
    public void sharedStoreKeepsKeysIndependent() {
        CacheSegmentStore store = new CacheSegmentStore(new FakeCounter());
        SegmentIdGenerator orders = new SegmentIdGenerator(store, "orders", 3, TTL_MILLIS);
        SegmentIdGenerator invoices = new SegmentIdGenerator(store, "invoices", 3, TTL_MILLIS);
        assertEquals(1L, orders.nextId());
        assertEquals(1L, invoices.nextId());
        assertEquals(2L, orders.nextId());
        assertEquals(3L, orders.nextId());
        assertEquals("orders 号段用尽后继续下一段", 4L, orders.nextId());
        assertEquals(2L, invoices.nextId());
    }

    /**
     * 计数器重置后新生成器从 1 重新开始，与重置前的号重叠——因此生成器必须做回退检测。
     */
    @Test
    public void counterResetRestartsFromOne() {
        SegmentIdGenerator beforeReset =
                new SegmentIdGenerator(new CacheSegmentStore(new FakeCounter()), "orders", 3, TTL_MILLIS);
        assertEquals(1L, beforeReset.nextId());
        assertEquals(2L, beforeReset.nextId());
        SegmentIdGenerator afterReset =
                new SegmentIdGenerator(new CacheSegmentStore(new FakeCounter()), "orders", 3, TTL_MILLIS);
        assertEquals("计数器重置后新实例重新从 1 开始", 1L, afterReset.nextId());
    }

    /**
     * 并发取号不重号，且每个线程内部严格递增（号段分配在锁内串行）。
     */
    @Test
    public void concurrentGenerationIsUniqueAndIncreasing() throws InterruptedException {
        final int threadCount = 8;
        final int idsPerThread = 500;
        final SegmentIdGenerator generator = new SegmentIdGenerator(
                new CacheSegmentStore(new FakeCounter()), "orders", 64, TTL_MILLIS);
        final CountDownLatch startGate = new CountDownLatch(1);
        final List<List<Long>> buckets = new ArrayList<>();
        final List<Throwable> failures = new ArrayList<>();
        List<Thread> workers = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final List<Long> bucket = new ArrayList<>(idsPerThread);
            buckets.add(bucket);
            Thread worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startGate.await();
                        for (int n = 0; n < idsPerThread; n++) {
                            bucket.add(Long.valueOf(generator.nextId()));
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        synchronized (failures) {
                            failures.add(e);
                        }
                    } catch (RuntimeException e) {
                        synchronized (failures) {
                            failures.add(e);
                        }
                    }
                }
            });
            workers.add(worker);
            worker.start();
        }
        startGate.countDown();
        for (Thread worker : workers) {
            worker.join(30000L);
            assertFalse("生成线程应在超时前结束", worker.isAlive());
        }
        assertTrue("生成线程不应抛出异常：" + failures, failures.isEmpty());

        Set<Long> unique = new HashSet<>();
        for (List<Long> bucket : buckets) {
            assertEquals(idsPerThread, bucket.size());
            long previous = 0L;
            for (Long id : bucket) {
                assertTrue("ID 必须恒正", id.longValue() > 0L);
                if (previous != 0L) {
                    assertTrue("同一线程内必须严格递增", id.longValue() > previous);
                }
                previous = id.longValue();
            }
            unique.addAll(bucket);
        }
        assertEquals(threadCount * idsPerThread, unique.size());
    }
}
