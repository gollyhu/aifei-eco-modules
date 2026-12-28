/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.demo.job;

import cn.aifei.aop.Singleton;
import cn.aifei.log.Log;
import cn.hg.aifei.job.Job;

/**
 * cron 演示任务：表达式自身定义触发点（每 5 秒），用于观测「到点触发」。
 *
 */
@Singleton(true)
public class DemoCronJob {

    /**
     * demo 日志通道（按 aifei 框架 {@code Log} 记录，日志实现由装配期配置）。
     */
    private static final Log log = Log.get(DemoCronJob.class);

    /**
     * 每 5 秒触发一次，任务体只做一次日志记录（微秒级返回，不影响其他任务的到点唤醒）。
     */
    @Job(cron = DemoJobCatalog.CRON_EXPRESSION)
    public void tick() {
        long triggerTime = System.currentTimeMillis();
        log.info("DemoCronJob#tick 到点触发，triggerTime = " + DemoFormatsUtil.clockText(triggerTime));
    }
}
