/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.job;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记一个周期任务方法并声明其触发方式。
 *
 * <p>触发属性<b>三选一</b>，必须恰好设置一个：{@link #cron()} 非空白、{@link #fixedRate()} {@code >= 1}、
 * {@link #fixedDelay()} {@code >= 1}；一个都没设置或设置了多个都属启动失败。属性默认值 {@code 0} 与空白字符串视为
 * <b>未设置</b>，负数属越界、启动失败；时间单位一律毫秒。</p>
 *
 * <p>{@link #cron()} 为 Quartz 语义（6 段含秒，可选第 7 段年），首次触发点由表达式自身定义，故不可与
 * {@link #initialDelay()} {@code > 0} 同时给出。{@link #fixedRate()} 以上次任务体<b>开始</b>的时刻为基准，
 * {@link #fixedDelay()} 以上次任务体<b>结束</b>的时刻为基准；{@link #initialDelay()} 只影响首次触发。</p>
 *
 * <p>被注解的方法必须是 {@code public} 实例方法、非 {@code static}、返回 {@code void} 且<b>无参</b>；继承而来的方法
 * 不注册。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Documented
public @interface Job {

    /**
     * @return cron 表达式（6 段含秒，可选第 7 段年）；空白视为未设置
     */
    String cron() default "";

    /**
     * @return 固定频率的间隔，单位毫秒；{@code >= 1} 视为选中，{@code 0} 视为未设置，负数越界
     */
    long fixedRate() default 0;

    /**
     * @return 固定延迟的延迟，单位毫秒；{@code >= 1} 视为选中，{@code 0} 视为未设置，负数越界
     */
    long fixedDelay() default 0;

    /**
     * @return 首次触发延迟，单位毫秒；{@code >= 0}，只影响首次触发，仅对 {@link #fixedRate()} / {@link #fixedDelay()}
     *         有意义，与 {@link #cron()} 不可同时给出
     */
    long initialDelay() default 0;
}
