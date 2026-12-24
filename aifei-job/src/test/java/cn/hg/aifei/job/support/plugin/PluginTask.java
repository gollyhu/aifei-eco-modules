/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.support.plugin;

import cn.hg.aifei.job.FixedRate;

/**
 * 装配入口用例的最小任务类：本包下只有这一个类与一个任务方法，使 {@code JobPlugin} 扫描本包时任务表精确只有一项。
 *
 * <p>首次延迟与间隔都取一小时，用例执行期间不会真的触发，因此无需任何等待或清理动作。</p>
 */
public final class PluginTask {

    /** 唯一任务方法：一小时延迟，用例期间不触发。 */
    @FixedRate(period = 3600000L, initialDelay = 3600000L)
    public void tick() {
    }
}
