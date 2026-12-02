/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb.internal;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.lionsoul.ip2region.xdb.InetAddressException;
import org.lionsoul.ip2region.xdb.Util;

import com.maxmind.db.Reader;

/**
 * MMDB 格式 GeoLite2 读取器的真实实现（（非承诺）实现细节）。
 *
 * <p>全模块唯一引用 MaxMind 读取器内核的文件：以内存映射方式打开、按嵌套
 * {@code Map} 结构取值；IP 文本 → {@link InetAddress} 复用 ip2region 内核的解析器
 * （与单源路径同一解析器、同一异常口径），本类不做二次解析、也不额外引入名称解析：
 * {@link InetAddress#getByAddress(byte[])} 只接字节；内核 {@code Util.parseIP} 对短段文本 /
 * hostname 形式文本的既有宽松行为沿用单源口径，本增量不改变也不收紧。</p>
 */
public final class MmdbGeoIpReader implements GeoIpReader {

    private final Reader reader;

    private final AtomicBoolean closed = new AtomicBoolean(false);

    private MmdbGeoIpReader(Reader reader) {
        this.reader = reader;
    }

    /**
     * 打开 mmdb 文件。
     *
     * @param mmdbPath mmdb 文件路径
     * @return 读取器，由会话独占
     * @throws cn.hg.aifei.tools.ipdb.IpException 文件不可读或内容非合法 MMDB（保留根因）
     */
    public static GeoIpReader open(String mmdbPath) {
        Reader opened = null;
        try {
            opened = new Reader(new File(mmdbPath), Reader.FileMode.MEMORY_MAPPED);
            // 读取头部元信息即完成格式校验：非 MMDB 或损坏库在此抛 InvalidDatabaseException（⊆ IOException）
            opened.getMetadata();
            return new MmdbGeoIpReader(opened);
        } catch (IOException e) {
            releaseAfterFailure(opened, e);
            throw IpErrors.unreadableMmdb(mmdbPath, e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>已关闭后调用抛可读异常；无该网段返回 null，IO 失败原样抛出由调用方决定回退。</p>
     */
    @Override
    public Map<String, Object> lookup(String ip) throws IOException {
        if (closed.get()) {
            throw IpErrors.closed();
        }
        return read(address(ip));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() throws IOException {
        if (closed.compareAndSet(false, true)) {
            reader.close();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> read(InetAddress address) throws IOException {
        return reader.get(address, Map.class);
    }

    private static InetAddress address(String ip) throws IOException {
        try {
            return InetAddress.getByAddress(Util.parseIP(ip));
        } catch (InetAddressException e) {
            throw IpErrors.invalidIp(ip, e);
        }
    }

    private static void releaseAfterFailure(Reader opened, IOException failure) {
        if (opened == null) {
            return;
        }
        try {
            opened.close();
        } catch (IOException e) {
            // 打开失败路径的清理：主异常已确定，释放失败作为被抑制异常保留、不覆盖
            failure.addSuppressed(e);
        }
    }
}
