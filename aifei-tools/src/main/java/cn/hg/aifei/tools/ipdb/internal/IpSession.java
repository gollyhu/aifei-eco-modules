/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb.internal;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.lionsoul.ip2region.service.Config;
import org.lionsoul.ip2region.service.ConfigBuilder;
import org.lionsoul.ip2region.service.InvalidConfigException;
import org.lionsoul.ip2region.service.Ip2Region;
import org.lionsoul.ip2region.xdb.InetAddressException;
import org.lionsoul.ip2region.xdb.XdbException;

import cn.hg.aifei.tools.ipdb.IpException;
import cn.hg.aifei.tools.ipdb.IpQueryMode;
import cn.hg.aifei.tools.ipdb.IpRegion;

/**
 * IP 会话内核（Config 构建 / 双库创建 / close 幂等的唯一定义点）。
 *
 * <p>每个会话独占一个 ip2region 内核与（可选的）GeoLite2 读取器，由内核自带
 * SearcherPool 与读取器自身的线程安全保证并发查询；本类不自建 ThreadLocal、
 * 不裸用底层 Searcher。全局开关在建会话时一次快照，之后不再读取。</p>
 */
public final class IpSession {

    /** 内核池大小：按可用处理器数设定，不暴露为公共配置项。 */
    private static final int SEARCHERS = Math.max(1, Runtime.getRuntime().availableProcessors());

    private static final String COUNTRY_CN = "CN";

    private final Ip2Region region;

    /** GeoLite2 读取器；null 表示建会话时全局开关关闭，走 ip2region 单源。 */
    private final GeoIpReader geoIpReader;

    private final AtomicBoolean closed = new AtomicBoolean(false);

    private IpSession(Ip2Region region, GeoIpReader geoIpReader) {
        this.region = region;
        this.geoIpReader = geoIpReader;
    }

    /**
     * 构建双源会话。
     *
     * @param v4Xdb IPv4 xdb 路径，可为 null（禁用 v4 检索）
     * @param v6Xdb IPv6 xdb 路径，可为 null（禁用 v6 检索）
     * @param mode 查询模式
     * @return 会话
     * @throws cn.hg.aifei.tools.ipdb.IpException 参数非法、xdb 不可读、开关路径不可用或读取器依赖缺失
     */
    public static IpSession build(String v4Xdb, String v6Xdb, IpQueryMode mode) {
        if (v4Xdb == null && v6Xdb == null) {
            throw IpErrors.noPath();
        }
        if (mode == null) {
            throw IpErrors.nullArgument("open", "mode");
        }
        int policy = cachePolicy(mode);
        Config v4Config = null;
        Config v6Config = null;
        try {
            if (v4Xdb != null) {
                v4Config = config(v4Xdb, policy).asV4();
            }
            if (v6Xdb != null) {
                v6Config = config(v6Xdb, policy).asV6();
            }
        } catch (IOException | XdbException | InvalidConfigException e) {
            throw IpErrors.unreadableXdb(v4Xdb != null ? v4Xdb : v6Xdb, e);
        }
        Ip2Region created;
        try {
            created = Ip2Region.create(v4Config, v6Config);
        } catch (IOException e) {
            throw IpErrors.unreadableXdb(v4Xdb != null ? v4Xdb : v6Xdb, e);
        }
        String mmdbPath = GeoIpState.currentPath();
        GeoIpReader reader = null;
        if (mmdbPath != null) {
            try {
                IpDeps.requireGeoIp();
                reader = GeoIpState.openReader(mmdbPath);
            } catch (RuntimeException e) {
                // 不留半个会话：已建成的 ip2region 内核必须先释放
                releaseAfterFailure(created, e);
                throw e;
            }
        }
        return new IpSession(created, reader);
    }

    /**
     * 查询归属地；开关打开时先查 GeoLite2，判定为中国后再用 ip2region 补充运营商等字段。
     *
     * @param ip IP 文本
     * @return 五段结果，字段永不为 null
     * @throws cn.hg.aifei.tools.ipdb.IpException 会话已关闭、参数非法、IP 非法或查询失败
     */
    public IpRegion search(String ip) {
        if (closed.get()) {
            throw IpErrors.closed();
        }
        if (ip == null) {
            throw IpErrors.nullArgument("search", "ip");
        }
        if (geoIpReader != null) {
            Map<String, Object> entry;
            try {
                entry = geoIpReader.lookup(ip);
            } catch (IOException e) {
                // 单条查询 IO 失败可归因于瞬时/单条数据：回退单源，不让整次查询失败
                entry = null;
            } catch (IpException e) {
                throw e;
            } catch (RuntimeException e) {
                // 非 IO 的运行时异常意味着整库结构不可信：不静默回退，收敛为可读查询失败
                throw IpErrors.searchFailed(ip, e);
            }
            if (entry != null) {
                IpRegion geoIpRegion = GeoIpMapper.toRegion(entry);
                if (!COUNTRY_CN.equals(geoIpRegion.getIsoCode())) {
                    return geoIpRegion;
                }
            }
        }
        return singleSource(ip);
    }

    /**
     * 关闭会话，幂等；重复调用不重复关闭任何资源。
     *
     * @throws cn.hg.aifei.tools.ipdb.IpException 关闭过程失败（以首个失败为根因）
     */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        Throwable failure = null;
        try {
            if (geoIpReader != null) {
                try {
                    geoIpReader.close();
                } catch (IOException e) {
                    failure = e;
                }
            }
        } finally {
            try {
                region.close();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (failure == null) {
                    failure = e;
                }
            }
        }
        if (failure != null) {
            throw IpErrors.closeFailed(failure);
        }
    }

    private IpRegion singleSource(String ip) {
        String raw;
        try {
            raw = region.search(ip);
        } catch (InetAddressException e) {
            throw IpErrors.invalidIp(ip, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw IpErrors.searchFailed(ip, e);
        } catch (IOException e) {
            throw IpErrors.searchFailed(ip, e);
        }
        return RegionParser.parse(raw);
    }

    private static void releaseAfterFailure(Ip2Region region, RuntimeException failure) {
        try {
            region.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failure.addSuppressed(e);
        }
    }

    private static ConfigBuilder config(String xdbPath, int policy) {
        return new ConfigBuilder()
                .setCachePolicy(policy)
                .setXdbPath(xdbPath)
                .setSearchers(SEARCHERS)
                .setFairLock(false);
    }

    private static int cachePolicy(IpQueryMode mode) {
        switch (mode) {
            case FILE_ONLY:
                return Config.NoCache;
            case CONTENT:
                return Config.FullCache;
            case VECTOR_INDEX:
            default:
                return Config.VIndexCache;
        }
    }
}
