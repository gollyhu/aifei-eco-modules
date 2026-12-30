/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.aifei;

import cn.aifei.plugin.Plugin;
import cn.aifei.util.Prop;
import com.alibaba.csp.sentinel.datasource.FileRefreshableDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Sentinel 在 aifei 下的装配入口：装配期完成规则加载、Dashboard 属性注入与规则回写注册。
 *
 * <p>两种互斥模式由 {@code sentinel.dashboard.server} 分流：未配置为本地模式（规则文件热读）；
 * 已配置为 Dashboard 模式（注入 Dashboard 属性 + 一次性初始加载 + 回写本地文件，关热读避免回环）。</p>
 *
 * <p>{@link #start()} 幂等，早于端口接收请求完成装配；{@link #stop()} 关闭热读数据源与回写并还原注入的系统属性。
 * 启动过程中任何失败都先清理已完成的部分装配再原样抛出，不留半装配。</p>
 *
 * <p>装配示例：</p>
 * <pre>
 * public void config(Plugins plugins) {
 *     plugins.add(new SentinelPlugin(PropKit.use("app-config.txt")));
 * }
 * </pre>
 */
public class SentinelPlugin implements Plugin {

    private static final String KEY_RULES_FILE = "sentinel.rules.file";
    private static final String KEY_REFRESH_MS = "sentinel.rules.refreshMs";
    private static final String KEY_DASHBOARD = "sentinel.dashboard.server";
    private static final String KEY_APP_NAME = "sentinel.app.name";
    private static final String KEY_WRITABLE = "sentinel.rules.writable";

    private static final String DEFAULT_RULES_FILE = "sentinel-rules.json";
    private static final long DEFAULT_REFRESH_MS = 3000L;

    /** 注入给 Sentinel 的系统属性名：Sentinel 原生通过 JVM 参数读取 Dashboard 地址与应用名 */
    private static final String PROP_DASHBOARD_SERVER = "csp.sentinel.dashboard.server";
    private static final String PROP_APP_NAME = "project.name";

    /** transport 模块的标记类：仅用于反射探测，SDK 不 import 任何 transport 类型 */
    private static final String TRANSPORT_MARKER = "com.alibaba.csp.sentinel.transport.config.TransportConfig";

    private final Prop prop;

    /** 本次装配建立的热读数据源，停止或启动失败时关闭 */
    private final List<FileRefreshableDataSource<?>> dataSources = new ArrayList<>(5);

    /** 本次装配注册的回写器，停止或启动失败时关闭 */
    private final List<SentinelRuleWriter> writers = new ArrayList<>(1);

    /** Dashboard 属性注入前的原值（原本未设置时为 null）与是否已注入的标记 */
    private String previousDashboardServer;
    private String previousAppName;
    private boolean dashboardPropertyInjected;

    private volatile boolean started;

    /**
     * 创建插件实例：只持有配置源引用，不解析、不装配。
     *
     * @param prop 配置源，键前缀为 {@code sentinel.}
     * @throws IllegalArgumentException {@code prop} 为 {@code null}
     */
    public SentinelPlugin(Prop prop) {
        if (prop == null) {
            throw new IllegalArgumentException("prop 不能为 null");
        }
        this.prop = prop;
    }

    /**
     * 装配：按是否配置 Dashboard 地址分流两种互斥模式。重复启动不作任何事。
     *
     * @throws IllegalStateException 缺少 fastjson2 依赖、{@code sentinel.rules.refreshMs} 非法、配了 Dashboard 却未引入 transport、Dashboard 模式缺 {@code sentinel.app.name}
     */
    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        try {
            SentinelRuleLoader.ensureFastjson();
            String file = rulesFile();
            Path path = Paths.get(file);
            String dashboard = trimToEmpty(prop.get(KEY_DASHBOARD));
            if (dashboard.isEmpty()) {
                startLocalMode(file, path);
            } else {
                startDashboardMode(file, path, dashboard);
            }
        } catch (RuntimeException | Error e) {
            release();
            throw e;
        }
        started = true;
    }

    /**
     * 停止：关闭热读数据源与回写、还原注入的系统属性。未启动或重复停止不作任何事。
     */
    @Override
    public synchronized void stop() {
        if (!started) {
            return;
        }
        release();
        started = false;
    }

    /**
     * 本地模式：物理文件走热读，否则把规则文件当 classpath 资源一次性加载。
     *
     * @param file 规则文件路径或 classpath 资源名
     * @param path 规则文件路径
     */
    private void startLocalMode(String file, Path path) {
        if (Files.isRegularFile(path)) {
            dataSources.addAll(SentinelRuleLoader.watch(path, refreshMs()));
        } else {
            SentinelRuleLoader.load(SentinelPlugin.class.getClassLoader(), file);
        }
    }

    /**
     * Dashboard 模式：探测 transport、注入系统属性、注册回写并一次性加载初始规则；不启热读（否则与回写回环）。
     *
     * @param file      规则文件路径或 classpath 资源名
     * @param path      规则文件路径
     * @param dashboard Dashboard 地址
     * @throws IllegalStateException 未引入 transport 或缺 {@code sentinel.app.name}
     */
    private void startDashboardMode(String file, Path path, String dashboard) {
        if (!transportPresent()) {
            throw new IllegalStateException("已配置 " + KEY_DASHBOARD
                    + " 但未引入 sentinel-transport-simple-http，请为消费方添加该依赖");
        }
        String appName = trimToEmpty(prop.get(KEY_APP_NAME));
        if (appName.isEmpty()) {
            throw new IllegalStateException("Dashboard 模式必须配置 " + KEY_APP_NAME);
        }
        // 属性必须先于 transport 初始化（transport 在首次埋点时初始化），故由 Plugin.start() 在端口收请求前完成
        previousDashboardServer = System.getProperty(PROP_DASHBOARD_SERVER);
        previousAppName = System.getProperty(PROP_APP_NAME);
        System.setProperty(PROP_DASHBOARD_SERVER, dashboard);
        System.setProperty(PROP_APP_NAME, appName);
        dashboardPropertyInjected = true;

        // 先替换为可回写的 property（替换会清空内存），再加载初始规则以恢复并持久化
        if (!"false".equalsIgnoreCase(trimToEmpty(prop.get(KEY_WRITABLE)))) {
            writers.add(SentinelRuleWriter.register(path));
        }
        if (Files.isRegularFile(path)) {
            SentinelRuleLoader.load(path);
        } else if (SentinelPlugin.class.getClassLoader().getResource(file) != null) {
            SentinelRuleLoader.load(SentinelPlugin.class.getClassLoader(), file);
        }
    }

    /**
     * 清理本次装配已建立的资源并还原系统属性；未建立的资源按空集合跳过，重复调用无副作用。
     */
    private void release() {
        SentinelRuleLoader.closeQuietly(dataSources);
        dataSources.clear();
        for (SentinelRuleWriter writer : writers) {
            writer.close();
        }
        writers.clear();
        if (dashboardPropertyInjected) {
            restoreProperty(PROP_DASHBOARD_SERVER, previousDashboardServer);
            restoreProperty(PROP_APP_NAME, previousAppName);
            previousDashboardServer = null;
            previousAppName = null;
            dashboardPropertyInjected = false;
        }
    }

    /**
     * 还原单个系统属性：原本未设置（原值为 null）时清除，否则设回原值。
     *
     * @param key      系统属性名
     * @param previous 注入前的原值
     */
    private static void restoreProperty(String key, String previous) {
        if (previous == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, previous);
        }
    }

    /**
     * 读取规则文件路径：未配置或空白时取缺省名。
     *
     * @return 规则文件路径或 classpath 资源名
     */
    private String rulesFile() {
        String file = prop.get(KEY_RULES_FILE);
        return file == null || file.trim().isEmpty() ? DEFAULT_RULES_FILE : file.trim();
    }

    /**
     * 探测 transport 是否在 classpath：SDK 零硬引用，仅反射。
     *
     * @return transport 存在时 {@code true}
     */
    private static boolean transportPresent() {
        try {
            Class.forName(TRANSPORT_MARKER, false, SentinelPlugin.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * 去除首尾空白；{@code null} 视为空串。
     *
     * @param str 原值
     * @return 处理后的字符串
     */
    private static String trimToEmpty(String str) {
        return str == null ? "" : str.trim();
    }

    /**
     * 解析并校验热读刷新间隔：未配置、空白或非数字取默认值；合法值须为 1..{@link Integer#MAX_VALUE} 的毫秒数。
     *
     * <p>非正数被 Sentinel 数据源拒绝时只报其内部消息（不含配置键名），超出 int 范围的 long 直接强转会被截成负数，
     * 故在此统一校验并把键名与原值写进消息。</p>
     *
     * @return 刷新间隔（毫秒）
     * @throws IllegalStateException 配置值不在合法范围
     */
    private int refreshMs() {
        String raw = prop.get(KEY_REFRESH_MS);
        long value = parseLong(raw, DEFAULT_REFRESH_MS);
        if (value <= 0 || value > Integer.MAX_VALUE) {
            throw new IllegalStateException("配置 " + KEY_REFRESH_MS
                    + " 非法（需为 1..2147483647 的毫秒数）: " + raw);
        }
        return (int) value;
    }

    /**
     * 解析长整型配置：未配置、空白或格式非法时取默认值。
     *
     * @param str          原值
     * @param defaultValue 默认值
     * @return 解析结果
     */
    private static long parseLong(String str, long defaultValue) {
        if (str == null || str.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(str.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
