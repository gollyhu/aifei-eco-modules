/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.audit.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * 配置域：键名常量、默认值与严格解析的唯一实现点（非承诺 API）。
 *
 * <p>只读原始字符串自行解析：框架 {@code Prop#getBoolean} 的非法值消息不含键名，不满足「启动失败须指出键名与原值」。
 * 校验顺序固定：enabled → fail-fast → args.enabled → args.max-length → out.enabled → out.max-length →
 * module → instance → scan.packages → scan.classes，顺序即错误优先级。</p>
 *
 * <p>{@code audit.instance} 未配置或为空白时取本机主机名（JVM 内只解析一次），解析失败退回 {@code null}。</p>
 */
public final class AuditConfig {

    static final String ENABLED_KEY = "audit.enabled";

    static final String FAIL_FAST_KEY = "audit.fail-fast";

    static final String ARGS_ENABLED_KEY = "audit.args.enabled";

    static final String ARGS_MAX_LENGTH_KEY = "audit.args.max-length";

    static final String OUT_ENABLED_KEY = "audit.out.enabled";

    static final String OUT_MAX_LENGTH_KEY = "audit.out.max-length";

    static final String MODULE_KEY = "audit.module";

    static final String INSTANCE_KEY = "audit.instance";

    static final String SCAN_PACKAGES_KEY = "audit.scan.packages";

    static final String SCAN_CLASSES_KEY = "audit.scan.classes";

    private static final boolean DEFAULT_ENABLED = true;

    private static final boolean DEFAULT_FAIL_FAST = false;

    private static final boolean DEFAULT_ARGS_ENABLED = false;

    private static final boolean DEFAULT_OUT_ENABLED = false;

    private static final int DEFAULT_MAX_LENGTH = 512;

    private static final String RULE_BOOLEAN = "只接受 true / false";

    private static final String RULE_NON_NEGATIVE = "要求 >= 0";

    private static final String RULE_PACKAGE = "每项须为非空包名";

    private static final String RULE_CLASS = "每项须为全限定类名";

    private final boolean enabled;

    private final boolean failFast;

    private final boolean argsEnabled;

    private final int argsMaxLength;

    private final boolean outEnabled;

    private final int outMaxLength;

    private final String module;

    private final String instance;

    private final List<String> scanPackages;

    private final List<String> scanClasses;

    private AuditConfig(boolean enabled, boolean failFast, boolean argsEnabled, int argsMaxLength,
                        boolean outEnabled, int outMaxLength, String module, String instance,
                        List<String> scanPackages, List<String> scanClasses) {
        this.enabled = enabled;
        this.failFast = failFast;
        this.argsEnabled = argsEnabled;
        this.argsMaxLength = argsMaxLength;
        this.outEnabled = outEnabled;
        this.outMaxLength = outMaxLength;
        this.module = module;
        this.instance = instance;
        this.scanPackages = scanPackages;
        this.scanClasses = scanClasses;
    }

    /**
     * 解析并校验全部已出现的配置项；缺省项取默认值，空白值视同缺省。
     *
     * @param props 配置源，可为 null（全部取默认值）
     * @return 不可变配置对象
     * @throws cn.hg.aifei.audit.AuditException 任一键取值非法
     */
    public static AuditConfig parse(Properties props) {
        boolean enabled = parseBoolean(props, ENABLED_KEY, DEFAULT_ENABLED);
        boolean failFast = parseBoolean(props, FAIL_FAST_KEY, DEFAULT_FAIL_FAST);
        boolean argsEnabled = parseBoolean(props, ARGS_ENABLED_KEY, DEFAULT_ARGS_ENABLED);
        int argsMaxLength = parseNonNegativeInt(props, ARGS_MAX_LENGTH_KEY, DEFAULT_MAX_LENGTH);
        boolean outEnabled = parseBoolean(props, OUT_ENABLED_KEY, DEFAULT_OUT_ENABLED);
        int outMaxLength = parseNonNegativeInt(props, OUT_MAX_LENGTH_KEY, DEFAULT_MAX_LENGTH);
        String module = normalize(text(props, MODULE_KEY));
        String instance = normalize(text(props, INSTANCE_KEY));
        if (instance == null) {
            instance = LocalHost.NAME;
        }
        List<String> scanPackages = parseItems(props, SCAN_PACKAGES_KEY, RULE_PACKAGE);
        List<String> scanClasses = parseItems(props, SCAN_CLASSES_KEY, RULE_CLASS);
        return new AuditConfig(enabled, failFast, argsEnabled, argsMaxLength, outEnabled, outMaxLength,
                module, instance, scanPackages, scanClasses);
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean failFast() {
        return failFast;
    }

    public boolean argsEnabled() {
        return argsEnabled;
    }

    /**
     * @return 入参摘要长度上限
     */
    public int argsMaxLength() {
        return argsMaxLength;
    }

    /**
     * @return 是否记录返回值摘要
     */
    public boolean outEnabled() {
        return outEnabled;
    }

    /**
     * @return 返回值摘要长度上限（与入参上限各自独立）
     */
    public int outMaxLength() {
        return outMaxLength;
    }

    /**
     * @return 业务模块标识；未配置或空白为 {@code null}
     */
    public String module() {
        return module;
    }

    /**
     * @return 服务端实例标识；未配置或空白时为本机主机名，主机名解析失败为 {@code null}
     */
    public String instance() {
        return instance;
    }

    public List<String> scanPackages() {
        return scanPackages;
    }

    public List<String> scanClasses() {
        return scanClasses;
    }

    /**
     * 本机主机名缺省值：JVM 内只解析一次（{@code getLocalHost} 可能触发反向解析，不放到每条事件上）。
     * 取值与失败隔离都在 {@link SafeInvoker}（模块唯一的异常隔离点），解析失败退回 {@code null}。
     */
    private static final class LocalHost {

        static final String NAME = SafeInvoker.localHostName();
    }

    private static String text(Properties props, String key) {
        return props == null ? null : props.getProperty(key);
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        return value.isEmpty() ? null : value;
    }

    private static boolean parseBoolean(Properties props, String key, boolean defaultValue) {
        String raw = text(props, key);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        String value = raw.trim();
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        throw AuditErrors.configInvalid(key, value, RULE_BOOLEAN);
    }

    /**
     * 只认十进制非负整数：逐字符校验，避免 {@code NumberFormatException} 把配置错误变成运行期缺陷。
     */
    private static int parseNonNegativeInt(Properties props, String key, int defaultValue) {
        String raw = text(props, key);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        String value = raw.trim();
        long parsed = 0L;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                throw AuditErrors.configInvalid(key, value, RULE_NON_NEGATIVE);
            }
            parsed = parsed * 10L + (c - '0');
            if (parsed > Integer.MAX_VALUE) {
                throw AuditErrors.configInvalid(key, value, RULE_NON_NEGATIVE);
            }
        }
        return (int) parsed;
    }

    private static List<String> parseItems(Properties props, String key, String rule) {
        String raw = text(props, key);
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String[] parts = raw.split(",", -1);
        List<String> items = new ArrayList<String>(parts.length);
        for (int i = 0; i < parts.length; i++) {
            String item = parts[i].trim();
            if (item.isEmpty()) {
                throw AuditErrors.configInvalid(key, raw, rule);
            }
            items.add(item);
        }
        return Collections.unmodifiableList(items);
    }
}
