/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.sentinel.aifei;

import com.alibaba.csp.sentinel.datasource.Converter;
import com.alibaba.csp.sentinel.datasource.FileRefreshableDataSource;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityRule;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowRuleManager;
import com.alibaba.csp.sentinel.slots.system.SystemRule;
import com.alibaba.csp.sentinel.slots.system.SystemRuleManager;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 规则加载与热生效：
 *  - load(...)：一次性加载，用于 classpath 资源或无需监控的场景；
 *  - watch(file, refreshMs)：基于 FileRefreshableDataSource，规则文件变化后自动刷新。
 *
 * <p>两条路径对「键存在即覆盖」的处理一致：规则 JSON 中某类规则的键值为空数组时，该类规则被清空而不是被忽略；
 * {@link #load(String)} 对缺省的键保留该类规则现状。</p>
 *
 * <p>仅限 {@code aifei} 包内使用：生产调用方只有 {@link SentinelPlugin}，业务代码不直接引用。</p>
 */
final class SentinelRuleLoader {

    private static final int DEFAULT_BUF_SIZE = 1024 * 1024;

    /** fastjson2 的标记类：仅用于反射探测，缺失时给出可读异常而不是 {@code NoClassDefFoundError} */
    private static final String FASTJSON_MARKER = "com.alibaba.fastjson2.JSON";

    /**
     * 以本类类加载器探测 fastjson2 是否可用（装配期调用）。
     *
     * @throws IllegalStateException 缺少 fastjson2 依赖
     */
    static void ensureFastjson() {
        ensureFastjson(SentinelRuleLoader.class.getClassLoader());
    }

    /**
     * 以指定类加载器探测 fastjson2（供测试模拟依赖缺失）。
     *
     * @param classLoader 类加载器
     * @throws IllegalStateException 缺少 fastjson2 依赖
     */
    static void ensureFastjson(ClassLoader classLoader) {
        try {
            Class.forName(FASTJSON_MARKER, false, classLoader);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("缺少 fastjson2 依赖，请为消费方引入 com.alibaba.fastjson2:fastjson2", e);
        } catch (LinkageError e) {
            throw new IllegalStateException("缺少 fastjson2 依赖，请为消费方引入 com.alibaba.fastjson2:fastjson2", e);
        }
    }

    /**
     * 从物理文件一次性加载规则。
     *
     * @param file 规则文件路径
     * @throws IllegalStateException 读取失败
     */
    static void load(Path file) {
        try {
            load(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("读取 Sentinel 规则文件失败: " + file, e);
        }
    }

    /**
     * 从 classpath 资源一次性加载规则。
     *
     * @param classLoader 类加载器
     * @param resource    资源路径
     * @throws IllegalStateException 资源不存在或读取失败
     */
    static void load(ClassLoader classLoader, String resource) {
        try (InputStream in = classLoader.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("未找到 Sentinel 规则资源: " + resource);
            }
            load(new String(readFully(in), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("读取 Sentinel 规则资源失败: " + resource, e);
        }
    }

    /**
     * 解析 JSON 字符串并一次性加载全部类型规则。
     *
     * <p>覆盖语义：{@code flowRules} / {@code degradeRules} / {@code systemRules} / {@code paramFlowRules} /
     * {@code authorityRules} 五类规则各自独立判定 —— 键存在即无条件覆盖（键值为空数组时清空该类规则），
     * 键缺省则保留该类规则现状。「键存在即覆盖」这一语义与 {@link #watch(Path, int)} 的数据源刷新一致。</p>
     *
     * @param json 规则 JSON，不得为 {@code null} 或空白
     * @throws IllegalArgumentException JSON 为 {@code null} / 空白、无法解析为 JSON 对象（含语法错误）；
     *         语法错误时 {@code cause} 为底层解析异常
     */
    static void load(String json) {
        ensureFastjson();
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Sentinel 规则 JSON 不能为空");
        }
        JSONObject root;
        try {
            root = JSON.parseObject(json);
        } catch (JSONException e) {
            throw new IllegalArgumentException("Sentinel 规则 JSON 语法错误: " + e.getMessage(), e);
        }
        if (root == null) {
            throw new IllegalArgumentException("Sentinel 规则 JSON 无法解析为对象: " + json);
        }

        if (root.containsKey("flowRules")) {
            FlowRuleManager.loadRules(toList(root, "flowRules", FlowRule.class));
        }
        if (root.containsKey("degradeRules")) {
            DegradeRuleManager.loadRules(toList(root, "degradeRules", DegradeRule.class));
        }
        if (root.containsKey("systemRules")) {
            SystemRuleManager.loadRules(toList(root, "systemRules", SystemRule.class));
        }
        if (root.containsKey("paramFlowRules")) {
            ParamFlowRuleManager.loadRules(toList(root, "paramFlowRules", ParamFlowRule.class));
        }
        if (root.containsKey("authorityRules")) {
            AuthorityRuleManager.loadRules(toList(root, "authorityRules", AuthorityRule.class));
        }
    }

    /**
     * 监听规则文件，文件变化后自动刷新对应规则。
     *
     * @param file      规则文件
     * @param refreshMs 刷新间隔（毫秒）
     * @return 五类规则的热读数据源，须在应用关闭时 close
     * @throws IllegalStateException 创建数据源失败
     */
    static List<FileRefreshableDataSource<?>> watch(Path file, int refreshMs) {
        ensureFastjson();
        List<FileRefreshableDataSource<?>> sources = new ArrayList<>(5);
        try {
            FileRefreshableDataSource<List<FlowRule>> flow = createDataSource(file, refreshMs, "flowRules", FlowRule.class);
            FlowRuleManager.register2Property(flow.getProperty());
            sources.add(flow);

            FileRefreshableDataSource<List<DegradeRule>> degrade = createDataSource(file, refreshMs, "degradeRules", DegradeRule.class);
            DegradeRuleManager.register2Property(degrade.getProperty());
            sources.add(degrade);

            FileRefreshableDataSource<List<SystemRule>> system = createDataSource(file, refreshMs, "systemRules", SystemRule.class);
            SystemRuleManager.register2Property(system.getProperty());
            sources.add(system);

            FileRefreshableDataSource<List<ParamFlowRule>> paramFlow = createDataSource(file, refreshMs, "paramFlowRules", ParamFlowRule.class);
            ParamFlowRuleManager.register2Property(paramFlow.getProperty());
            sources.add(paramFlow);

            FileRefreshableDataSource<List<AuthorityRule>> authority = createDataSource(file, refreshMs, "authorityRules", AuthorityRule.class);
            AuthorityRuleManager.register2Property(authority.getProperty());
            sources.add(authority);

        } catch (FileNotFoundException e) {
            // 构造器声明该受检异常以对齐 Sentinel API；首次加载的异常由 Sentinel 内部吞掉（只记日志），保留此分支仅为满足编译
            closeQuietly(sources);
            throw new IllegalStateException("创建 Sentinel 规则数据源失败: " + file, e);
        }
        return sources;
    }

    /**
     * 五参构造显式指定刷新间隔，避免三参构造的 int 被误当作 bufSize。
     *
     * @param file      规则文件
     * @param refreshMs 刷新间隔（毫秒）
     * @param key       该类规则在 JSON 中的 key
     * @param type      规则类型
     * @return 该类型规则的热读数据源
     * @throws FileNotFoundException 规则文件不存在
     */
    private static <T> FileRefreshableDataSource<List<T>> createDataSource(
            Path file, int refreshMs, String key, Class<T> type) throws FileNotFoundException {
        return new FileRefreshableDataSource<List<T>>(
                file.toFile(),
                converter(key, type),
                refreshMs,
                DEFAULT_BUF_SIZE,
                StandardCharsets.UTF_8);
    }

    /**
     * 构造规则文件内容到该类型规则列表的转换器。
     *
     * @param key  该类规则在 JSON 中的 key
     * @param type 规则类型
     * @return JSON 文本到规则列表的转换器
     */
    private static <T> Converter<String, List<T>> converter(String key, Class<T> type) {
        return source -> toList(JSON.parseObject(source), key, type);
    }

    /**
     * 从规则 JSON 根对象中取出某类规则；key 缺省视为空列表。
     *
     * @param root 规则 JSON 根对象
     * @param key  该类规则在 JSON 中的 key
     * @param type 规则类型
     * @return 规则列表，key 缺省时为空列表
     */
    private static <T> List<T> toList(JSONObject root, String key, Class<T> type) {
        JSONArray array = root.getJSONArray(key);
        return array == null ? Collections.<T>emptyList() : array.toJavaList(type);
    }

    /**
     * 关闭数据源并忽略关闭异常：清理路径不应因个别关闭失败中断主流程。
     *
     * @param sources 待关闭的数据源
     */
    static void closeQuietly(List<? extends FileRefreshableDataSource<?>> sources) {
        for (FileRefreshableDataSource<?> ds : sources) {
            try {
                ds.close();
            } catch (Exception ignored) {
                // 关闭失败不影响主流程
            }
        }
    }

    /**
     * 读尽输入流。
     *
     * @param in 输入流
     * @return 全部字节
     * @throws IOException 读取失败
     */
    private static byte[] readFully(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private SentinelRuleLoader() {}
}
