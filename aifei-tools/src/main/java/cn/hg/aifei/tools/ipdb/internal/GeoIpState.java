/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb.internal;

import java.io.File;

/**
 * GeoLite2 全局开关持有者：只决定新建会话是否创建读取器，已打开会话按打开时的快照执行。
 */
public final class GeoIpState {

    private static volatile String mmdbPath;

    private static volatile ReaderFactory readerFactory;

    private GeoIpState() {
    }

    /**
     * 打开全局开关并记录路径；重复调用为覆盖写，不关闭任何已打开的读取器。
     *
     * @param path mmdb 文件路径
     * @throws cn.hg.aifei.tools.ipdb.IpException 路径为 null、空白、非普通文件或不可读
     */
    public static void enable(String path) {
        if (path == null) {
            throw IpErrors.nullArgument("enableGeoIp", "mmdbPath");
        }
        if (path.trim().isEmpty()) {
            throw IpErrors.blankArgument("enableGeoIp", "mmdbPath");
        }
        File file = new File(path);
        if (!file.isFile() || !file.canRead()) {
            throw IpErrors.unreadableMmdb(path);
        }
        mmdbPath = path;
    }

    /**
     * 关闭全局开关；幂等，不关闭任何已打开的读取器。
     */
    public static void disable() {
        mmdbPath = null;
    }

    /**
     * 读取当前路径快照，供新建会话一次性取定。
     *
     * @return mmdb 路径；null 表示开关关闭
     */
    public static String currentPath() {
        return mmdbPath;
    }

    /**
     * 经当前工厂创建读取器；未注入工厂时回落 {@link MmdbReader#open(String)}。
     *
     * @param path mmdb 文件路径
     * @return 读取器，由会话独占
     * @throws cn.hg.aifei.tools.ipdb.IpException 文件不可读或内容非合法 MMDB
     */
    public static GeoIpReader openReader(String path) {
        ReaderFactory factory = readerFactory;
        if (factory != null) {
            return factory.open(path);
        }
        return MmdbReader.open(path);
    }

    /**
     * 注入读取器工厂（测试接缝）；传 null 恢复默认实现。
     *
     * @param factory 工厂实现
     */
    public static void useReaderFactory(ReaderFactory factory) {
        readerFactory = factory;
    }

    /** 读取器创建接缝：默认实现为 {@link MmdbReader#open(String)}，测试可注入桩。 */
    public interface ReaderFactory {

        /**
         * 打开读取器。
         *
         * @param mmdbPath mmdb 文件路径
         * @return 读取器，由会话独占并在会话关闭时释放
         */
        GeoIpReader open(String mmdbPath);
    }
}
