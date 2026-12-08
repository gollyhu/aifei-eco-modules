/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.defaultSource;

import cn.aifei.log.Log;
import cn.hg.aifei.i18n.MessageSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 默认来源·properties：零第三方依赖，按 locale 精确拼资源名并按需载入、内存缓存。
 *
 * <p>资源命名遵循 JDK properties 多文件规范：{@link #DEFAULT_RESOURCE}（{@code i18n.properties}）
 * 承载 {@code i18n.defaultLocale} 的默认语言文案；其它语种为 {@code i18n_<locale>.properties}，
 * 文件名中的 locale 由规范化 tag 把 {@code -} 换成 {@code _}（如 {@code zh-CN} → {@code i18n_zh_CN.properties}）。</p>
 *
 * <p>默认语言同时存在 {@code i18n_<defaultLocale>.properties} 时，同名 key 以后者为准。
 * 文件均为 UTF-8、标准 {@code key=value} 格式；改值须重启（{@link #refresh()} 无操作）。
 * 资源缺失按空映射处理（不 WARN、不启动失败）。</p>
 */
public final class PropertiesSource implements MessageSource {

    /** 默认 classpath 资源名（默认语言文案基文件）。 */
    public static final String DEFAULT_RESOURCE = "i18n.properties";

    private final String resourceName;
    private final String defaultLocale;
    /** 内存快照（测试替身 / 消费方内嵌）；非 {@code null} 时不读资源。 */
    private final Map<String, Map<String, String>> snapshot;
    /** locale → 不可变映射；空映射即「已加载但无内容」。 */
    private final Map<String, Map<String, String>> cache =
            new ConcurrentHashMap<String, Map<String, String>>();

    /**
     * 单文件模式：所有 locale 均读 {@link #DEFAULT_RESOURCE}。资源不存在时为空来源（不启动失败）。
     */
    public PropertiesSource() {
        this(DEFAULT_RESOURCE, null);
    }

    /**
     * 单文件模式：所有 locale 均读指定 classpath 资源。
     *
     * @param resourceName classpath 资源名（根路径）
     */
    public PropertiesSource(String resourceName) {
        this(resourceName, null);
    }

    /**
     * 多文件模式（生产路径）：按 locale 精确拼资源名并按需载入。
     *
     * @param resourceName  classpath 资源名（默认语言基文件）
     * @param defaultLocale 默认语言 locale；{@code null} 退化为单文件模式
     */
    public PropertiesSource(String resourceName, String defaultLocale) {
        this.resourceName = resourceName;
        this.defaultLocale = defaultLocale;
        this.snapshot = null;
    }

    /**
     * 以内存数据构造（测试替身 / 消费方内嵌快照用）。
     *
     * @param data locale → (key → 原文) 的映射，方法内做不可变深拷贝
     */
    public PropertiesSource(Map<String, Map<String, String>> data) {
        Map<String, Map<String, String>> copy = new HashMap<String, Map<String, String>>();
        if (data != null) {
            for (Map.Entry<String, Map<String, String>> entry : data.entrySet()) {
                Map<String, String> inner = entry.getValue() == null
                        ? Collections.<String, String>emptyMap()
                        : Collections.unmodifiableMap(new HashMap<String, String>(entry.getValue()));
                copy.put(entry.getKey(), inner);
            }
        }
        this.resourceName = DEFAULT_RESOURCE;
        this.defaultLocale = null;
        this.snapshot = Collections.unmodifiableMap(copy);
    }

    @Override
    public String name() {
        return "properties";
    }

    @Override
    public String get(String key, String locale) {
        return messages(locale).get(key);
    }

    @Override
    public Map<String, String> list(String locale) {
        return messages(locale);
    }

    /**
     * properties 来源不支持运行期刷新：资源改动须重启应用（README 已声明）。
     */
    @Override
    public void refresh() {
        // 无操作：启动快照不可变
    }

    private Map<String, String> messages(String locale) {
        if (snapshot != null) {
            Map<String, String> messages = locale == null ? null : snapshot.get(locale);
            return messages == null ? Collections.<String, String>emptyMap() : messages;
        }
        if (locale == null) {
            return Collections.<String, String>emptyMap();
        }
        // containsKey 区分「已缓存空映射」与「未加载」，避免重复 IO
        if (!cache.containsKey(locale)) {
            cache.putIfAbsent(locale, load(locale));
        }
        return cache.get(locale);
    }

    private Map<String, String> load(String locale) {
        if (defaultLocale == null) {
            return loadResource(resourceName);
        }
        if (!locale.equals(defaultLocale)) {
            return loadResource(localeResourceName(locale));
        }
        Map<String, String> merged = new HashMap<String, String>(loadResource(resourceName));
        merged.putAll(loadResource(localeResourceName(defaultLocale)));
        return Collections.unmodifiableMap(merged);
    }

    private String localeResourceName(String locale) {
        String suffix = locale.replace('-', '_');
        int dot = resourceName.lastIndexOf('.');
        if (dot <= 0) {
            return resourceName + "_" + suffix;
        }
        return resourceName.substring(0, dot) + "_" + suffix + resourceName.substring(dot);
    }

    private static Map<String, String> loadResource(String name) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = PropertiesSource.class.getClassLoader();
        }
        InputStream stream = loader.getResourceAsStream(name);
        if (stream == null) {
            return Collections.<String, String>emptyMap();
        }
        Properties properties = new Properties();
        try {
            Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            try {
                properties.load(reader);
            } finally {
                reader.close();
            }
        } catch (IOException e) {
            warn(name, e);
        }
        // 读取失败时同样收录已解析条目：降级为空/部分来源，不向上抛
        Map<String, String> result = new HashMap<String, String>();
        for (String key : properties.stringPropertyNames()) {
            result.put(key, properties.getProperty(key));
        }
        return Collections.unmodifiableMap(result);
    }

    private static void warn(String resourceName, IOException cause) {
        try {
            Log log = Log.get(PropertiesSource.class);
            log.warn("i18n properties 资源读取失败，已按已读内容处理: resource=" + resourceName + ", 原因=" + cause);
        } catch (Throwable ignored) {
            // 日志通道不可用不影响启动
        }
    }
}
