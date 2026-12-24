/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.support;

import cn.aifei.aop.AopFactory;
import cn.aifei.aop.AopKit;
import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.argument.Argument;
import cn.aifei.core.Input;
import cn.aifei.core.Output;
import cn.aifei.router.Action;
import cn.hg.aifei.audit.AuditPlugin;
import cn.hg.aifei.audit.AuditSink;
import java.lang.reflect.Method;

/**
 * 测试装配助手：按框架真实形态重置容器、注册落点、启动插件，并构造与 {@code routes.scan} 同形的
 * {@link Invocation}（不经 HTTP）。
 */
public final class AuditTestUtil {

    private static AuditPlugin current;

    private AuditTestUtil() {
    }

    /**
     * 重置容器、注册落点并启动插件；记录当前插件以便 {@link #reset()} 兜底停止。
     *
     * @param plugin 待启动插件
     * @param sink   落点
     * @return 已启动的插件
     */
    public static AuditPlugin start(AuditPlugin plugin, AuditSink sink) {
        reset();
        AopKit.get().addSingletonObject(AuditSink.class, sink);
        plugin.start();
        current = plugin;
        return plugin;
    }

    /**
     * 重置容器（不注册落点）后启动插件，用于「已启动无落点」场景。
     *
     * @param plugin 待启动插件
     * @return 已启动的插件
     */
    public static AuditPlugin startWithoutSink(AuditPlugin plugin) {
        reset();
        plugin.start();
        current = plugin;
        return plugin;
    }

    /**
     * 停止当前插件并重置容器，清空进程级静态状态，避免用例间相互污染。
     */
    public static void reset() {
        if (current != null) {
            current.stop();
            current = null;
        }
        AopKit.get().setAopFactory(new AopFactory());
    }

    /**
     * 按 routes.scan 的真实形态构造调用现场。
     *
     * @param targetClass  被调用的类
     * @param methodName   方法名
     * @param args         实参（类型取实参自身类型）
     * @param interceptors 拦截器数组，下标 0 为最外层
     * @return 调用现场
     * @throws Exception 方法不存在或实例化失败
     */
    public static Invocation invocation(Class<?> targetClass, String methodName, Object[] args,
                                        Interceptor... interceptors) throws Exception {
        Class<?>[] types = new Class<?>[args.length];
        Argument<?, ?, ?>[] arguments = new Argument<?, ?, ?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i] == null ? Object.class : args[i].getClass();
            arguments[i] = fixed(args[i]);
        }
        Method method = targetClass.getMethod(methodName, types);
        Object target = targetClass.getDeclaredConstructor().newInstance();
        Action action = new Action("targetPath", "/test/" + methodName, interceptors, targetClass,
                method, arguments);
        return new Invocation(action, target, null, null);
    }

    /**
     * 固定取值的参数解析器。
     *
     * @param value 固定值
     * @return 参数解析器
     */
    private static Argument<Input, Output, Object> fixed(final Object value) {
        return new Argument<Input, Output, Object>() {
            /**
             * 返回固定值。
             *
             * @param input  框架输入
             * @param output 框架输出
             * @return 固定值
             */
            @Override
            public Object getValue(Input input, Output output) {
                return value;
            }
        };
    }
}
