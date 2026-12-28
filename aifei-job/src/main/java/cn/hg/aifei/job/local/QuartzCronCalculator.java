/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job.local;

import cn.hg.aifei.job.internal.CronCalculator;
import cn.hg.aifei.job.internal.JobErrors;
import java.text.ParseException;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.quartz.CronExpression;

/**
 * cron 计算的唯一实现，也是<b>全模块唯一出现 {@code org.quartz.*} 的地方</b>：校验即构造
 * {@link CronExpression}，下次触发即 {@link CronExpression#getNextValidTimeAfter(Date)}；Quartz 只被当作
 * 「表达式解析器 + 时刻计算器」，不启用它的调度器、触发器、任务存储与 misfire 策略。
 *
 * <p>{@link CronExpression} 构造有解析开销，故按<b>归一化后的表达式</b>缓存在 {@link ConcurrentHashMap} 中，命中后
 * 只调只读的 {@code getNextValidTimeAfter}、可被多个执行线程共用同一实例；解析失败不写缓存，异常留作
 * {@code cause}。</p>
 */
public final class QuartzCronCalculator implements CronCalculator {

    /** 归一化表达式到已解析对象的缓存，只增不改。 */
    private final Map<String, CronExpression> cache = new ConcurrentHashMap<>();

    /** 校验表达式：能构造出 {@link CronExpression} 即合法，否则抛 {@code IllegalArgumentException}。 */
    @Override
    public void validate(String expression, String taskName) {
        compile(expression, taskName);
    }

    /** 计算基准时刻之后（严格晚于该时刻）的第一个触发时刻；永不再触发时返回 {@code NO_NEXT}。 */
    @Override
    public long nextAfter(String expression, long epochMillis, String taskName) {
        Date next = compile(expression, taskName).getNextValidTimeAfter(new Date(epochMillis));
        return next == null ? NO_NEXT : next.getTime();
    }

    /**
     * 取已解析对象：命中缓存直接返回，否则构造、缓存并返回。缓存键取 {@code trim()} 后的表达式（带两侧空白与
     * 已归一的同一表达式只占一个条目）；判空保留，因本类是契约的直接实现，不假设入参已由 {@code JobTrigger} 归一。
     *
     * @throws IllegalArgumentException 表达式为 {@code null}、空白或无法解析
     */
    private CronExpression compile(String expression, String taskName) {
        if (expression == null || expression.trim().isEmpty()) {
            throw JobErrors.illegalCron(taskName, expression, null);
        }
        return cache.computeIfAbsent(expression.trim(), key -> {
            try {
                return new CronExpression(key);
            } catch (ParseException e) {
                throw JobErrors.illegalCron(taskName, key, e);
            }
        });
    }
}
