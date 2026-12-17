/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.demo.feed;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 落点计数：交付总数 + 三个落点各自被调用次数 + mq 消费次数。
 */
public final class SinkCounters {

    private static final SinkCounters INSTANCE = new SinkCounters();

    private final AtomicInteger delivered = new AtomicInteger();

    private final AtomicInteger memory = new AtomicInteger();

    private final AtomicInteger console = new AtomicInteger();

    private final AtomicInteger mq = new AtomicInteger();

    private final AtomicInteger mqConsumed = new AtomicInteger();

    private SinkCounters() {
    }

    /**
     * @return 单例
     */
    public static SinkCounters get() {
        return INSTANCE;
    }

    /** 记录一次交付。 */
    public void markDelivered() {
        delivered.incrementAndGet();
    }

    /** 记录一次 memory 落点调用。 */
    public void markMemory() {
        memory.incrementAndGet();
    }

    /** 记录一次 console 落点调用。 */
    public void markConsole() {
        console.incrementAndGet();
    }

    /** 记录一次 mq 落点调用。 */
    public void markMq() {
        mq.incrementAndGet();
    }

    /** 记录一次 mq 消费回调。 */
    public void markMqConsumed() {
        mqConsumed.incrementAndGet();
    }

    /**
     * @return 计数快照
     */
    public Map<String, Object> snapshot() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("delivered", delivered.get());
        data.put("memory", memory.get());
        data.put("console", console.get());
        data.put("mq", mq.get());
        data.put("mqConsumed", mqConsumed.get());
        return data;
    }

    /**
     * 计数归零（与 feed 清空同步）。
     */
    public void reset() {
        delivered.set(0);
        memory.set(0);
        console.set(0);
        mq.set(0);
        mqConsumed.set(0);
    }
}
