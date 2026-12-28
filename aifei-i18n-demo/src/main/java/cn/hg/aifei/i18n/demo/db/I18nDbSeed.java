/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.i18n.demo.db;

import cn.aifei.db.core.DbConfig;
import cn.aifei.db.core.DbKit;
import cn.aifei.util.PropKit;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import org.h2.jdbcx.JdbcDataSource;

/**
 * H2 内存库初始化：建 i18n_message 表并把 classpath 多文件语言包迁为初始译文。
 *
 * <p>多文件规范：{@code i18n.properties} 承载 {@code i18n.defaultLocale} 的默认语言文案，
 * {@code i18n_<locale>.properties}（文件名 {@code -} 换 {@code _}）为各语种；同名 key 以语种文件为准。
 * 默认语言取自 {@code app-config.txt}，与库解析口径一致，避免硬编码漂移。</p>
 *
 * <p>必须在 I18nPlugin.start() 前调用，保证 DbSource 取得到 DbKit 主配置；重启即复位。</p>
 */
public final class I18nDbSeed {

    private static final String JDBC_URL =
            "jdbc:h2:mem:i18n_demo;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    private static final String DEFAULT_LOCALE_KEY = "i18n.defaultLocale";
    /** 默认语言资源名，承载 {@code i18n.defaultLocale} 的文案。 */
    private static final String DEFAULT_RESOURCE = "i18n.properties";
    /** demo 的语言包文件清单（不扫描 classpath，演示工程显式列出）。 */
    private static final String[] LOCALE_RESOURCES = {
            "i18n_en_US.properties", "i18n_ja_JP.properties", "i18n_ar_SA.properties"
    };

    private I18nDbSeed() {
    }

    /** 建表 + 清空 + 迁移；任何失败直接抛出，装配中止而不是留半初始化状态。 */
    public static void init() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL(JDBC_URL);
        dataSource.setUser("sa");
        dataSource.setPassword("");
        DbKit.addConfig(new DbConfig(DbKit.MAIN_CONFIG_ID, dataSource));

        Connection connection = null;
        try {
            connection = dataSource.getConnection();
            createTable(connection);
            seed(connection);
        } catch (SQLException e) {
            throw new IllegalStateException("i18n-demo H2 初始化失败", e);
        } finally {
            closeQuietly(connection);
        }
    }

    private static void createTable(Connection connection) throws SQLException {
        Statement statement = connection.createStatement();
        try {
            statement.execute("CREATE TABLE IF NOT EXISTS i18n_message ("
                    + "locale VARCHAR(32) NOT NULL, "
                    + "msg_key VARCHAR(255) NOT NULL, "
                    + "content VARCHAR(4096) NOT NULL, "
                    + "PRIMARY KEY (locale, msg_key))");
            statement.execute("DELETE FROM i18n_message");
        } finally {
            statement.close();
        }
    }

    private static void seed(Connection connection) throws SQLException {
        String defaultLocale = PropKit.get(DEFAULT_LOCALE_KEY);
        if (defaultLocale == null || defaultLocale.trim().isEmpty()) {
            throw new IllegalStateException("app-config.txt 缺少必填配置项 " + DEFAULT_LOCALE_KEY);
        }
        Map<String, Map<String, String>> data = collect(defaultLocale.trim());

        PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO i18n_message(locale, msg_key, content) VALUES (?, ?, ?)");
        try {
            for (Map.Entry<String, Map<String, String>> localeEntry : data.entrySet()) {
                for (Map.Entry<String, String> message : localeEntry.getValue().entrySet()) {
                    ps.setString(1, localeEntry.getKey());
                    ps.setString(2, message.getKey());
                    ps.setString(3, message.getValue());
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        } finally {
            ps.close();
        }
    }

    /** locale → (key → 原文)：基文件落默认语言，语种文件覆盖同名 key，主键天然唯一。 */
    private static Map<String, Map<String, String>> collect(String defaultLocale) {
        Map<String, Map<String, String>> data = new LinkedHashMap<String, Map<String, String>>();
        merge(data, defaultLocale, DEFAULT_RESOURCE);
        for (String resource : LOCALE_RESOURCES) {
            merge(data, localeOf(resource), resource);
        }
        return data;
    }

    private static void merge(Map<String, Map<String, String>> data, String locale, String resource) {
        Map<String, String> bucket = data.get(locale);
        if (bucket == null) {
            bucket = new LinkedHashMap<String, String>();
            data.put(locale, bucket);
        }
        bucket.putAll(read(resource));
    }

    private static Map<String, String> read(String resource) {
        InputStream in = I18nDbSeed.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IllegalStateException("classpath 缺少 " + resource);
        }
        Properties properties = new Properties();
        try {
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("读取 " + resource + " 失败", e);
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // 内容已读入，关闭失败不影响迁移
            }
        }
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (String name : properties.stringPropertyNames()) {
            result.put(name, properties.getProperty(name));
        }
        return result;
    }

    /** {@code i18n_en_US.properties} → {@code en-US}。 */
    private static String localeOf(String resource) {
        String name = resource.substring(resource.indexOf('_') + 1, resource.lastIndexOf('.'));
        return name.replace('_', '-');
    }

    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException ignored) {
            // 建表与迁移已在 close 前完成
        }
    }
}
