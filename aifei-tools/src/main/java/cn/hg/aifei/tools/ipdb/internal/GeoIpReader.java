/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb.internal;

import java.io.IOException;
import java.util.Map;

/**
 * GeoLite2 读取器抽象（（非承诺）实现细节）。
 *
 * <p>方法签名只含 JDK 类型，便于测试注入桩实现；真实实现见 {@link MmdbGeoIpReader}。</p>
 */
public interface GeoIpReader {

    /**
     * 查询单条记录。
     *
     * @param ip IP 文本
     * @return 记录映射；库中无该网段（含保留段）时返回 null
     * @throws IOException 单次查询 IO 失败，由调用方决定回退
     * @throws cn.hg.aifei.tools.ipdb.IpException IP 文本非法或读取器已关闭
     */
    Map<String, Object> lookup(String ip) throws IOException;

    /**
     * 关闭读取器，幂等。
     *
     * @throws IOException 关闭失败
     */
    void close() throws IOException;
}
