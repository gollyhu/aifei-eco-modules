/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

/**
 * 落点（唯一存储侧 SPI）：接管单条事件。消费方实现并在容器注册唯一实例，模块按类型探测。
 *
 * <p>调用发生在业务方法所在线程且同步直写（不排队、不重试、不异步）；
 * 实现须线程安全，不得抛受检异常，不得回调业务方法（避免递归采集）。</p>
 */
public interface AuditSink {

    /**
     * 接收一条已构造完成的事件。
     *
     * @param event 已构造完成、不可变的事件；不为 null
     */
    void accept(AuditEvent event);
}
