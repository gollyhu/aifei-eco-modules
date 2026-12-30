/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.aifei;

import cn.aifei.aop.Interceptor;
import cn.aifei.aop.Invocation;
import cn.aifei.core.Input;
import cn.aifei.core.Para;
import cn.hg.aifei.sentinel.annotation.SentinelResource;
import cn.hg.aifei.sentinel.spi.SentinelBlockHandler;
import cn.hg.aifei.sentinel.spi.SentinelBlockReason;
import com.alibaba.csp.sentinel.Entry;
import com.alibaba.csp.sentinel.EntryType;
import com.alibaba.csp.sentinel.SphU;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.alibaba.csp.sentinel.slots.system.SystemBlockException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sentinel 埋点拦截器：以方法注解的逻辑资源名为 entry，未标注时回退「全限定类名#方法名」，
 * 命中封禁时把原因映射为 {@link SentinelBlockReason} 交给降级策略。
 * 本类是 SDK 中唯一 import aifei 内核（cn.aifei.aop.*）的类。
 */
public class SentinelInterceptor implements Interceptor {

    /**
     * Method → 资源名缓存：注解为静态元数据、运行期不变，故无需失效。
     * 用 ClassValue 让缓存随类卸载一并回收，避免强引用 Method 阻塞 ClassLoader 释放。
     */
    static final ClassValue<ConcurrentHashMap<Method, String>> RESOURCE_CACHE =
            new ClassValue<ConcurrentHashMap<Method, String>>() {
                @Override
                protected ConcurrentHashMap<Method, String> computeValue(Class<?> type) {
                    return new ConcurrentHashMap<Method, String>();
                }
            };

    /**
     * Method → 形参元数据缓存：{@code @Para} 名与形参类型同属静态元数据，故无需失效；
     * 与 {@link #RESOURCE_CACHE} 一样用 ClassValue 承载，随类卸载回收。
     */
    private static final ClassValue<ConcurrentHashMap<Method, ParamMeta>> PARAM_META_CACHE =
            new ClassValue<ConcurrentHashMap<Method, ParamMeta>>() {
                @Override
                protected ConcurrentHashMap<Method, ParamMeta> computeValue(Class<?> type) {
                    return new ConcurrentHashMap<Method, ParamMeta>();
                }
            };

    private static final Object[] EMPTY_ARGS = new Object[0];

    private final SentinelBlockHandler blockHandler;

    /**
     * @param blockHandler 命中封禁时的降级策略
     */
    public SentinelInterceptor(SentinelBlockHandler blockHandler) {
        this.blockHandler = blockHandler;
    }

    /**
     * 埋点并执行调用：放行时走后续拦截器与业务方法，命中封禁时把降级策略返回值写入 action 返回值。
     *
     * @param inv 调用上下文
     * @throws Exception 业务或后续拦截器抛出的异常
     */
    @Override
    public void intercept(Invocation inv) throws Exception {
        Object[] args = argsOf(inv);
        try (Entry entry = SphU.entry(resourceOf(inv), EntryType.IN, 1, args != null ? args : EMPTY_ARGS)) {
            inv.invoke();
        } catch (BlockException e) {
            inv.setReturnValue(blockHandler.handle(reasonOf(e)));
        }
    }

    /**
     * 埋点实参：Proxy 路径取构造期已就位的实参；AOP 路径（拦截器执行时实参尚未解析）按形参的
     * {@code @Para(name = ...)} 从 Input 按形参类型取值。
     *
     * <p>边界：所有形参都取到非 null 值时才携带实参；任一形参无有效 {@code @Para}、Input 中缺值或不支持该参数类型时
     * 统一返回空数组 —— 空实参下热点规则不生效但调用照常放行，不抛异常，也不以占位值参与统计。
     * 子类覆盖本方法可完全自定义。</p>
     *
     * @param inv 调用上下文
     * @return 埋点实参；无法全部取到时为空数组
     */
    protected Object[] argsOf(Invocation inv) {
        Object[] args = inv.getArgs();
        if (args != null && args.length > 0) {
            return args;
        }
        Input input = inv.getInput();
        if (input == null) {
            return EMPTY_ARGS;
        }
        Method m = inv.getMethod();
        ParamMeta meta = PARAM_META_CACHE.get(m.getDeclaringClass()).computeIfAbsent(m, SentinelInterceptor::paramMetaOf);
        Object[] values = new Object[meta.names.length];
        for (int i = 0; i < values.length; i++) {
            Object value = meta.names[i] == null ? null : readArg(input, meta.names[i], meta.types[i]);
            if (value == null) {
                return EMPTY_ARGS;
            }
            values[i] = value;
        }
        return values;
    }

    /**
     * 资源名：方法标注 {@link SentinelResource} 且 value 非空白时取 value（trim 后），否则回退「全限定类名#方法名」。
     * 结果按 Method 缓存；子类覆盖本方法时注解与缓存均不生效。
     *
     * @param inv 调用上下文
     * @return 埋点资源名
     */
    protected String resourceOf(Invocation inv) {
        Method m = inv.getMethod();
        return RESOURCE_CACHE.get(m.getDeclaringClass()).computeIfAbsent(m, SentinelInterceptor::resolve);
    }

    /**
     * 把封禁异常映射为降级原因。
     *
     * <p>五类内置子类按类别映射；自定义 {@code BlockException} 子类（Sentinel 扩展点）无对应原因，
     * 兜底归入 {@link SentinelBlockReason#FLOW}，保证降级策略始终拿到确定的入参而不必判空。</p>
     *
     * @param e 封禁异常
     * @return 对应的封禁原因
     */
    static SentinelBlockReason reasonOf(BlockException e) {
        if (e instanceof ParamFlowException) {
            return SentinelBlockReason.PARAM_FLOW;
        }
        if (e instanceof FlowException) {
            return SentinelBlockReason.FLOW;
        }
        if (e instanceof DegradeException) {
            return SentinelBlockReason.DEGRADE;
        }
        if (e instanceof SystemBlockException) {
            return SentinelBlockReason.SYSTEM;
        }
        if (e instanceof AuthorityException) {
            return SentinelBlockReason.AUTHORITY;
        }
        return SentinelBlockReason.FLOW;
    }

    /**
     * 解析方法形参元数据：逐个形参记录有效 {@code @Para} 名（无则 null）与声明类型。
     *
     * @param m 方法
     * @return 形参元数据
     */
    private static ParamMeta paramMetaOf(Method m) {
        Class<?>[] types = m.getParameterTypes();
        Annotation[][] annotations = m.getParameterAnnotations();
        String[] names = new String[types.length];
        for (int i = 0; i < types.length; i++) {
            names[i] = paraNameOf(annotations[i]);
        }
        return new ParamMeta(names, types);
    }

    /**
     * 取形参上的有效 {@code @Para} 名。
     *
     * @param annotations 该形参上的全部注解
     * @return 有效 {@code @Para} 名；注解缺失、name 未设置（{@link Para#UNSET}）或空白时返回 null
     */
    private static String paraNameOf(Annotation[] annotations) {
        for (Annotation annotation : annotations) {
            if (!(annotation instanceof Para)) {
                continue;
            }
            String name = ((Para) annotation).name();
            if (!Para.UNSET.equals(name) && !name.trim().isEmpty()) {
                return name.trim();
            }
        }
        return null;
    }

    /**
     * 按形参声明类型从 Input 按名取值：只支持 Input 已提供按名读取的标量类型，其它类型不取名。
     *
     * @param input 请求入参
     * @param name  {@code @Para} 名
     * @param type  形参声明类型
     * @return 取到的值；Input 缺值或不支持该类型时为 null
     */
    private static Object readArg(Input input, String name, Class<?> type) {
        if (type == String.class) {
            return input.getStr(name);
        }
        if (type == int.class || type == Integer.class) {
            return input.getInt(name);
        }
        if (type == long.class || type == Long.class) {
            return input.getLong(name);
        }
        if (type == double.class || type == Double.class) {
            return input.getDouble(name);
        }
        if (type == boolean.class || type == Boolean.class) {
            return input.getBoolean(name);
        }
        if (type == BigDecimal.class) {
            return input.getBigDecimal(name);
        }
        return null;
    }

    /**
     * 计算方法的默认资源名。
     *
     * @param m 方法
     * @return 注解 value（trim 后）或「全限定类名#方法名」
     */
    private static String resolve(Method m) {
        SentinelResource anno = m.getAnnotation(SentinelResource.class);
        if (anno != null && anno.value() != null && !anno.value().trim().isEmpty()) {
            return anno.value().trim();
        }
        return m.getDeclaringClass().getName() + "#" + m.getName();
    }

    /**
     * 方法形参的 {@code @Para} 名与声明类型：names 与形参下标对齐，形参无有效注解时该位为 null。
     */
    private static final class ParamMeta {

        private final String[] names;
        private final Class<?>[] types;

        /**
         * @param names 各形参的 {@code @Para} 名，无有效注解处为 null
         * @param types 各形参的声明类型
         */
        private ParamMeta(String[] names, Class<?>[] types) {
            this.names = names;
            this.types = types;
        }
    }
}
