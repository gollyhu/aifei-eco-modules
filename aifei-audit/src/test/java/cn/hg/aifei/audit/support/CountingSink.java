/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.support;

import cn.hg.aifei.audit.AuditEvent;
import cn.hg.aifei.audit.AuditSink;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 计数 + 收集型落点：记录事件与交付线程；可配「先记录再抛」，用于断言先交付后隔离。
 */
public final class CountingSink implements AuditSink {

    private final List<AuditEvent> received = Collections.synchronizedList(new ArrayList<AuditEvent>());

    private final List<String> threads = Collections.synchronizedList(new ArrayList<String>());

    private final RuntimeException failure;

    /**
     * 正常落点：只记录不抛异常。
     */
    public CountingSink() {
        this(null);
    }

    /**
     * @param failure 交付时抛出的异常，可为 null
     */
    public CountingSink(RuntimeException failure) {
        this.failure = failure;
    }

    /**
     * @param failure 交付时抛出的异常
     * @return 先记录再抛出该异常的落点
     */
    public static CountingSink recordingThenFailing(RuntimeException failure) {
        return new CountingSink(failure);
    }

    @Override
    public void accept(AuditEvent event) {
        received.add(event);
        threads.add(Thread.currentThread().getName());
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * @return 已接收事件条数
     */
    public int count() {
        return received.size();
    }

    /**
     * @return 已接收事件快照
     */
    public List<AuditEvent> events() {
        synchronized (received) {
            return new ArrayList<AuditEvent>(received);
        }
    }

    /**
     * @return 交付线程名快照
     */
    public List<String> threads() {
        synchronized (threads) {
            return new ArrayList<String>(threads);
        }
    }

    /**
     * @return 第一条事件；无事件为 {@code null}
     */
    public AuditEvent first() {
        List<AuditEvent> all = events();
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * @return 最后一条事件；无事件为 {@code null}
     */
    public AuditEvent last() {
        List<AuditEvent> all = events();
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    /**
     * 清空已记录事件与线程名。
     */
    public void reset() {
        received.clear();
        threads.clear();
    }
}
