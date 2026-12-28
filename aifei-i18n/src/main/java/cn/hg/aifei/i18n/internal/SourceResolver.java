/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.internal;

import cn.hg.aifei.i18n.MessageSource;
import cn.hg.aifei.i18n.defaultsource.DbSource;
import cn.hg.aifei.i18n.defaultsource.PropertiesSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 来源稳定名解析的唯一定义点：把 {@code i18n.sources} 声明的稳定名解析为有序来源实例。
 *
 * <p>两个默认来源（{@code properties} / {@code db}）按名惰性构造，显式注册的来源按稳定名并入注册表；
 * 重名、未注册名一律启动失败，消息含稳定名。未声明的来源不实例化。</p>
 */
public final class SourceResolver {

    private SourceResolver() {
    }

    /**
     * 构建有序来源列表：稳定名注册表 + 按配置顺序排列。
     *
     * @param config          已解析配置
     * @param explicitSources 消费方显式注册的来源，可 {@code null}
     * @return 按叠加顺序排列的只读来源列表
     * @throws IllegalStateException 稳定名重复 / 来源未注册
     */
    public static List<MessageSource> resolve(I18nConfig config, List<MessageSource> explicitSources) {
        Map<String, MessageSource> byName = new HashMap<String, MessageSource>();
        byName.put(PropertiesSource.NAME, new PropertiesSource(PropertiesSource.DEFAULT_RESOURCE, config.defaultLocale()));
        byName.put(DbSource.NAME, new DbSource());

        if (explicitSources != null) {
            for (MessageSource source : explicitSources) {
                String name = source.name();
                if (byName.containsKey(name)) {
                    throw new IllegalStateException("来源稳定名重复: " + name);
                }
                byName.put(name, source);
            }
        }

        List<MessageSource> ordered = new ArrayList<MessageSource>();
        for (String name : config.sources()) {
            MessageSource source = byName.get(name);
            if (source == null) {
                throw new IllegalStateException("来源未注册: " + name);
            }
            ordered.add(source);
        }
        return Collections.unmodifiableList(ordered);
    }
}
