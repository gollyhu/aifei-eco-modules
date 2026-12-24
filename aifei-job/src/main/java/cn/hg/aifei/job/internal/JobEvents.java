/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.internal;

import cn.aifei.log.Log;
import cn.hg.aifei.job.JobEvent;
import cn.hg.aifei.job.JobListener;

/**
 * 监听器分发的唯一定义点：同步回调、运行在产生该事件的线程上，回调抛出的任何 {@link Throwable} 都被就地捕获记录
 * 且<b>绝不上抛</b>（监听器属可选观测设施，不得影响任务执行、终态记账与后续触发）。事件装配的唯一入口是
 * {@link JobEvent#of(String, long, JobEvent.Phase, Throwable)}，本类与调度内核都不自行构造事件；无监听器时直接
 * 返回，事件照常产生与记账，只是没有送达方。
 */
public final class JobEvents {

    /** 监听器；容器中没有实现时为 {@code null}（视为无观测，不视为错误）。 */
    private final JobListener listener;

    private final Log log = Log.get(JobEvents.class);

    /** 创建分发器（{@code listener} 为 {@code null} 表示容器中没有该类型的实现）。 */
    public JobEvents(JobListener listener) {
        this.listener = listener;
    }

    /** 同步分发事件给监听器；无监听器或事件为 {@code null} 直接返回，回调异常被隔离。 */
    public void dispatch(JobEvent event) {
        if (listener == null || event == null) {
            return;
        }
        try {
            listener.onEvent(event);
        } catch (Throwable t) {
            log.error("job listener failed on " + event.taskName() + " " + event.phase()
                    + " event at " + event.triggerTime(), t);
        }
    }
}
