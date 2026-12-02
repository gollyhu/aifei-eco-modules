/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb.internal;

/**
 * GeoLite2 读取器创建唯一定义点（（非承诺）实现细节）。
 *
 * <p>未注入实现时使用默认工厂 {@link MmdbGeoIpReader#open(String)}；
 * 测试可注入桩实现以避免依赖真实数据文件。</p>
 */
public interface GeoIpReaderFactory {

    /**
     * 打开读取器。
     *
     * @param mmdbPath mmdb 文件路径
     * @return 读取器，由会话独占并在会话关闭时释放
     * @throws cn.hg.aifei.tools.ipdb.IpException 文件不可读或内容非合法 MMDB
     */
    GeoIpReader open(String mmdbPath);
}
