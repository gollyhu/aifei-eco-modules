/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit;

import cn.aifei.log.Log;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Array;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 手动埋点门面，也是事件组装、事件号、时钟、摘要、失败隔离与告警的唯一实现点。
 *
 * <p>注解路径（{@link AuditInterceptor}）与手动埋点（{@link #record} / {@link #recordFailure}）
 * 共用同一组装实现，因此事件构造、事件号生成、上下文取值隔离与落点交付均只有一处实现。
 * 未装配或已停止时静默返回，不产事件、不抛异常。</p>
 */
public final class AuditKit {

    private static final String PREFIX = "[aifei-audit] ";

    private static final String MASKED = "<masked>";

    private static final String NULL_VALUE = "<null>";

    private static final String ELLIPSIS = "...";

    private static final int SUMMARY_MAX_LENGTH = 512;

    private static volatile Log logInstance;

    /**
     * 工具类不实例化。
     */
    private AuditKit() {
    }

    /**
     * 产出成功事件；与注解路径共用事件组装与落点，耗时恒 {@code 0}。
     *
     * @param action 动作码，不得为空白
     * @param desc   描述或目标标识，可空（空白归一为 {@code null}）
     * @throws IllegalArgumentException action 为空白
     */
    public static void record(String action, String desc) {
        requireAction(action);
        emitManual(action, desc, null);
    }

    /**
     * 产出失败事件；错误码取异常类全名、错误消息取 {@code getMessage()}。
     *
     * @param action 动作码，不得为空白
     * @param desc   描述或目标标识，可空（空白归一为 {@code null}）
     * @param error  业务异常，不得为 null
     * @throws IllegalArgumentException action 为空白或 error 为 null
     */
    public static void recordFailure(String action, String desc, Throwable error) {
        requireAction(action);
        if (error == null) {
            throw new IllegalArgumentException("error 不能为 null");
        }
        emitManual(action, desc, error);
    }

    /**
     * 注解路径采集入口：按 {@link Audit} 声明取入参摘要、返回值摘要并组装事件，失败隔离后交付落点。
     *
     * @param spec            方法上的注解声明
     * @param args            业务方法实参，可为 null 或空
     * @param returnValue     业务方法返回值，异常路径为 {@code null}
     * @param businessFailure 业务方法原始异常，无异常为 {@code null}
     * @param occurredAt      动作开始时刻（epoch 毫秒）
     * @param elapsedMillis   耗时毫秒
     */
    static void emit(Audit spec, Object[] args, Object returnValue, Throwable businessFailure,
                     long occurredAt, long elapsedMillis) {
        AuditPlugin plugin = AuditPlugin.active();
        if (plugin == null) {
            return;
        }
        deliver(plugin, () -> {
            String inSummary = spec.args() ? summarizeArgs(args, spec.mask()) : null;
            String outSummary = spec.out() && businessFailure == null
                    ? summarizeReturn(returnValue) : null;
            return event(plugin, spec.action(), spec.type(), spec.desc(), inSummary, outSummary,
                    businessFailure, occurredAt, elapsedMillis);
        });
    }

    /**
     * 取动作开始时刻（epoch 毫秒）；两路径的时钟读取只在 {@link AuditKit}。
     *
     * @return 当前 epoch 毫秒
     */
    static long epochMillis() {
        return System.currentTimeMillis();
    }

    /**
     * 取单调时钟起点（纳秒），用于计算动作耗时。
     *
     * @return 单调时钟起点
     */
    static long startNanos() {
        return System.nanoTime();
    }

    /**
     * 计算耗时毫秒，负数归一为 {@code 0}。
     *
     * @param startNanos {@link #startNanos()} 的返回值
     * @return 已耗时毫秒
     */
    static long elapsedMillis(long startNanos) {
        long elapsed = (System.nanoTime() - startNanos) / 1000000L;
        return elapsed < 0L ? 0L : elapsed;
    }

    /**
     * 生成事件号：{@code UUID} 去横线的 32 位十六进制，模块内唯一。
     *
     * @return 事件号
     */
    static String nextEventId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 记一条模块告警；日志通道不可用时静默放弃（不得改用标准输出）。
     *
     * @param message 消息
     */
    static void warn(String message) {
        Log logger = log();
        if (logger == null) {
            return;
        }
        try {
            logger.warn(PREFIX + message);
        } catch (Throwable t) {
            // 日志失败不影响业务
        }
    }

    /**
     * 手动埋点两方法的共用实现：未装配直接返回，已装配按发生时刻与耗时 {@code 0} 组装事件。
     *
     * @param action 动作码，已校验非空白
     * @param desc   描述或目标标识，可空
     * @param error  业务异常，成功路径为 {@code null}
     */
    private static void emitManual(String action, String desc, Throwable error) {
        AuditPlugin plugin = AuditPlugin.active();
        if (plugin == null) {
            return;
        }
        long occurredAt = epochMillis();
        deliver(plugin, () -> event(plugin, action, AuditEvent.ActionType.OTHER, desc, null, null,
                error, occurredAt, 0L));
    }

    /**
     * 事件组装唯一落点：注解路径与手动埋点共用，未采集的维度一律为 {@code null} 或空集合。
     *
     * @param plugin          生效插件，提供注入取值器
     * @param action          动作码，不得为空白
     * @param actionType      动作类型，不得为 null
     * @param desc            描述或目标标识，可空
     * @param inSummary       入参摘要，可空
     * @param outSummary      返回值摘要，可空
     * @param businessFailure 业务方法原始异常，无异常为 {@code null}
     * @param occurredAt      动作开始时刻（epoch 毫秒）
     * @param elapsedMillis   耗时毫秒
     * @return 组装完成的事件
     */
    private static AuditEvent event(AuditPlugin plugin, String action,
                                    AuditEvent.ActionType actionType, String desc,
                                    String inSummary, String outSummary,
                                    Throwable businessFailure, long occurredAt,
                                    long elapsedMillis) {
        boolean success = businessFailure == null;
        return new AuditEvent(
                new AuditEvent.Identity(nextEventId(), occurredAt,
                        safeGet(plugin.traceIdSupplier(), "traceId"),
                        safeGet(plugin.tenantIdSupplier(), "tenantId")),
                new AuditEvent.Actor(safeGet(plugin.actorSupplier(), "actor"), null),
                new AuditEvent.ActionInfo(action, actionType, null, blankToNull(desc), null),
                new AuditEvent.Source(null, null, null),
                new AuditEvent.Outcome(success ? AuditEvent.Result.SUCCESS : AuditEvent.Result.FAILURE,
                        success ? null : businessFailure.getClass().getName(),
                        success ? null : businessFailure.getMessage(), elapsedMillis),
                new AuditEvent.Params(inSummary, outSummary),
                Collections.emptyMap());
    }

    /**
     * 采集与交付的失败隔离：组装异常与落点异常各自就地吞掉并记一条 WARN，不向调用方抛出。
     *
     * @param plugin        生效插件，提供落点
     * @param eventSupplier 事件组装闭包
     */
    private static void deliver(AuditPlugin plugin, Supplier<AuditEvent> eventSupplier) {
        AuditEvent event;
        try {
            event = eventSupplier.get();
        } catch (Throwable t) {
            warn("采集失败，本次不产事件: " + t);
            return;
        }
        try {
            plugin.sink().accept(event);
        } catch (Throwable t) {
            warn("落点交付失败，已按失败隔离吞掉: " + t);
        }
    }

    /**
     * 入参摘要：按位拼接 {@code #i=渲染值}，位间以 {@code ;} 分隔，超长截断；无入参返回 {@code null}。
     *
     * @param args 业务方法实参，可为 null 或空
     * @param mask 脱敏参数位（0-based），可为 null、重复、乱序或越界
     * @return 摘要；无入参为 {@code null}
     */
    private static String summarizeArgs(Object[] args, int[] mask) {
        if (args == null || args.length == 0) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                builder.append(';');
            }
            builder.append('#').append(i).append('=');
            builder.append(isMasked(mask, i) ? MASKED : render(args[i]));
        }
        return truncate(builder.toString());
    }

    /**
     * 返回值摘要：只记标量文本或容器规模，文件 / 二进制 / 流不记内容；{@code null} 返回值不记。
     *
     * @param value 业务方法返回值，可为 null
     * @return 摘要；不可记为 {@code null}
     */
    private static String summarizeReturn(Object value) {
        if (value == null) {
            return null;
        }
        if (isBinaryOrStream(value)) {
            return null;
        }
        if (value instanceof Collection) {
            return simpleNameOr(value, "Collection") + "[size=" + ((Collection<?>) value).size()
                    + "]";
        }
        if (value instanceof Map) {
            return simpleNameOr(value, "Map") + "[size=" + ((Map<?, ?>) value).size() + "]";
        }
        if (value.getClass().isArray()) {
            return componentName(value) + "[size=" + Array.getLength(value) + "]";
        }
        return truncate(String.valueOf(value));
    }

    /**
     * 超长截断：超过上限时保留前 {@code 512 - 3} 个字符并追加 {@code ...}。
     *
     * @param text 原文，可为 null
     * @return 截断后的文本
     */
    private static String truncate(String text) {
        if (text == null || text.length() <= SUMMARY_MAX_LENGTH) {
            return text;
        }
        return text.substring(0, SUMMARY_MAX_LENGTH - ELLIPSIS.length()) + ELLIPSIS;
    }

    /**
     * 单个入参的渲染值：{@code null} 渲染为占位文本，其余取 {@code String.valueOf}。
     *
     * @param arg 入参
     * @return 渲染值
     */
    private static String render(Object arg) {
        return arg == null ? NULL_VALUE : String.valueOf(arg);
    }

    /**
     * 判断参数位是否命中脱敏：不存在命中的下标即不脱敏。
     *
     * @param mask  脱敏参数位，可为 null
     * @param index 当前参数位
     * @return 命中为 {@code true}
     */
    private static boolean isMasked(int[] mask, int index) {
        if (mask == null) {
            return false;
        }
        for (int i = 0; i < mask.length; i++) {
            if (mask[i] == index) {
                return true;
            }
        }
        return false;
    }

    /**
     * 文件 / 二进制 / 流一律不记内容：判定必须先于数组与容器分支（{@code byte[]} 属二进制）。
     *
     * @param value 返回值
     * @return 属二进制或流为 {@code true}
     */
    private static boolean isBinaryOrStream(Object value) {
        return value instanceof File
                || value instanceof Path
                || value instanceof byte[]
                || value instanceof ByteBuffer
                || value instanceof InputStream
                || value instanceof OutputStream
                || value instanceof Reader
                || value instanceof Writer;
    }

    /**
     * 容器类型简单名，匿名类简单名为空时退化为兜底名。
     *
     * @param value    容器对象
     * @param fallback 兜底名
     * @return 类型名
     */
    private static String simpleNameOr(Object value, String fallback) {
        String name = value.getClass().getSimpleName();
        return name.isEmpty() ? fallback : name;
    }

    /**
     * 数组元素类型简单名，匿名元素类型简单名为空时退化为 {@code Object[]}。
     *
     * @param array 数组对象
     * @return 元素类型名
     */
    private static String componentName(Object array) {
        String name = array.getClass().getComponentType().getSimpleName();
        return name.isEmpty() ? "Object[]" : name;
    }

    /**
     * 取注入值：未注入或取值失败为 {@code null}，取值失败记一条 WARN 并继续采集；空白归一为 {@code null}。
     *
     * @param supplier 注入的取值器，可为 null
     * @param label    注入点名称（用于区分告警来源）
     * @return 取值结果
     */
    private static String safeGet(Supplier<String> supplier, String label) {
        if (supplier == null) {
            return null;
        }
        try {
            return blankToNull(supplier.get());
        } catch (Throwable t) {
            warn("注入值取值失败（" + label + "），已按失败隔离吞掉: " + t);
            return null;
        }
    }

    /**
     * 惰性获取模块日志：应用未装配 {@code LogFactory} 时 {@code Log.get} 直接抛异常，吞掉并放弃本条日志。
     *
     * @return 日志实例；不可用为 {@code null}
     */
    private static Log log() {
        Log current = logInstance;
        if (current == null) {
            try {
                current = Log.get(AuditKit.class);
                logInstance = current;
            } catch (Throwable t) {
                return null;
            }
        }
        return current;
    }

    /**
     * 校验动作码非空白。
     *
     * @param action 动作码
     * @throws IllegalArgumentException 为 null 或空白
     */
    private static void requireAction(String action) {
        if (action == null || action.trim().isEmpty()) {
            throw new IllegalArgumentException("action 不能为空白");
        }
    }

    /**
     * 空白串归一为 {@code null}，其余原样返回。
     *
     * @param value 原值，可空
     * @return 归一结果
     */
    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value;
    }
}
