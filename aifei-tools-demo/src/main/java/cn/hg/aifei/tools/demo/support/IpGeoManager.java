/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.support;

import cn.hg.aifei.tools.ipdb.IpException;
import cn.hg.aifei.tools.ipdb.IpKit;
import cn.hg.aifei.tools.ipdb.IpQueryMode;
import cn.hg.aifei.tools.ipdb.IpRegion;
import cn.hg.aifei.tools.ipdb.IpSearcher;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * IpGeoManager：唯一的 {@link IpSearcher} 持有者，负责会话生命周期与 GeoLite2 开关。
 *
 * <p><b>快照语义</b>：{@code IpSearcher.open} 在建会话时快照全局 GeoLite2 开关，
 * {@code IpKit.disableGeoIp()} 不影响已开会话。因此切换必须按
 * 「改全局开关 → 开新会话 → 发布 → 关旧会话」执行，并用读写锁隔离在途查询。</p>
 *
 * <p>失败回滚：新会话打开失败时恢复旧全局开关并保留旧会话，状态仍自洽。</p>
 *
 * <p>生命周期：首次 {@link #warmUp()} 时注册 JVM shutdown hook 调用 {@link #close()}，
 * 因此 T01 的 {@code onStop()} 不依赖本类即可编译。</p>
 */
public final class IpGeoManager {

    /** 区块固定说明。 */
    private static final String NOTE =
            "数据文件随 Demo 打包，无需自备；mmdb 为 MaxMind 官方测试样本，非完整 GeoLite2-City";

    /** 数据未就绪提示。 */
    private static final String NOT_READY = "IP 数据文件尚未就绪，请查看服务端启动日志";

    private static final ReentrantReadWriteLock LOCK = new ReentrantReadWriteLock();
    private static final Object INIT_LOCK = new Object();

    private static volatile boolean initialized;
    private static volatile boolean ready;
    private static volatile String error;
    private static volatile boolean geoIp;
    private static volatile IpSearcher searcher;
    private static volatile boolean hookRegistered;

    private IpGeoManager() {
    }

    /**
     * 预热（幂等）：落盘数据文件并打开查询会话；失败只置状态，不向调用方抛异常。
     */
    public static void warmUp() {
        if (initialized) {
            return;
        }
        synchronized (INIT_LOCK) {
            if (initialized) {
                return;
            }
            registerHook();

            DemoDataFiles.init();
            if (!DemoDataFiles.isReady()) {
                ready = false;
                error = DemoDataFiles.error();
                initialized = true;
                return;
            }

            LOCK.writeLock().lock();
            try {
                IpKit.disableGeoIp();
                geoIp = false;
                searcher = IpSearcher.open(
                        DemoDataFiles.v4File().getAbsolutePath(),
                        DemoDataFiles.v6File().getAbsolutePath(),
                        IpQueryMode.VECTOR_INDEX);
                ready = true;
                error = null;
                System.out.println("[aifei-tools-demo] IP 数据就绪：v4=" + DemoDataFiles.v4File().length()
                        + "B v6=" + DemoDataFiles.v6File().length()
                        + "B mmdb=" + (DemoDataFiles.mmdbFile() == null ? "-" : DemoDataFiles.mmdbFile().length() + "B"));
                System.out.println("[aifei-tools-demo] 数据指纹：v4=" + DemoDataFiles.v4Sha()
                        + " v6=" + DemoDataFiles.v6Sha()
                        + " mmdb=" + DemoDataFiles.mmdbSha());
                if (DemoDataFiles.checksumWarning() != null) {
                    System.out.println("[aifei-tools-demo] 指纹自检提示：" + DemoDataFiles.checksumWarning());
                }
            } catch (RuntimeException e) {
                ready = false;
                error = "IP 数据文件初始化失败：无法打开数据文件";
                closeSearcherQuietly(searcher);
                searcher = null;
            } finally {
                initialized = true;
                LOCK.writeLock().unlock();
            }
        }
    }

    /**
     * 查询归属地（读锁，与开关切换互斥）。
     *
     * @param ip 已通过字面量校验的 IP 文本
     * @return 五段结果
     * @throws IpException 数据未就绪、会话已关闭或查询失败
     */
    public static IpRegion search(String ip) throws IpException {
        warmUp();
        if (!ready) {
            throw new IpException(NOT_READY);
        }
        LOCK.readLock().lock();
        try {
            IpSearcher current = searcher;
            if (current == null) {
                throw new IpException(NOT_READY);
            }
            return current.search(ip);
        } finally {
            LOCK.readLock().unlock();
        }
    }

    /**
     * 切换 GeoLite2 双源开关（写锁）。
     *
     * @param enabled true 开启双源，false 回到单源
     * @throws IpException 数据未就绪或切换失败；失败时全局开关与旧会话均已回滚
     */
    public static void setGeoIp(boolean enabled) throws IpException {
        warmUp();
        if (!ready) {
            throw new IpException(NOT_READY);
        }

        LOCK.writeLock().lock();
        try {
            if (geoIp == enabled) {
                return;
            }
            boolean previous = geoIp;
            IpSearcher oldSearcher = searcher;
            File mmdb = DemoDataFiles.mmdbFile();
            try {
                // 先归零，再按目标状态设置：避免上一轮残留路径影响新会话
                IpKit.disableGeoIp();
                if (enabled) {
                    if (mmdb == null) {
                        throw new IpException("GeoLite2 数据文件不可用");
                    }
                    IpKit.enableGeoIp(mmdb.getAbsolutePath());
                }
                IpSearcher fresh = IpSearcher.open(
                        DemoDataFiles.v4File().getAbsolutePath(),
                        DemoDataFiles.v6File().getAbsolutePath(),
                        IpQueryMode.VECTOR_INDEX);
                searcher = fresh;
                geoIp = enabled;
                closeSearcherQuietly(oldSearcher);
            } catch (RuntimeException e) {
                // 回滚全局开关，保留旧会话（旧会话按旧快照继续工作）
                try {
                    if (previous) {
                        IpKit.enableGeoIp(mmdb == null ? null : mmdb.getAbsolutePath());
                    } else {
                        IpKit.disableGeoIp();
                    }
                } catch (RuntimeException ignored) {
                    // 回滚尽力而为；旧会话仍按旧快照工作
                }
                throw new IpException("GeoLite2 开关切换失败：数据文件或内核不可用", e);
            }
        } finally {
            LOCK.writeLock().unlock();
        }
    }

    /**
     * 当前 GeoLite2 开关状态。
     *
     * @return true 表示双源
     */
    public static boolean geoIpEnabled() {
        return geoIp;
    }

    /**
     * 数据与开关状态（状态端点恒成功，用字段表达降级）。
     *
     * @return 状态字段
     */
    public static Map<String, Object> state() {
        warmUp();

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("ready", Boolean.valueOf(ready));
        data.put("error", error);
        data.put("checksumWarning", DemoDataFiles.checksumWarning());
        data.put("origin", DemoDataFiles.mmdbOrigin());
        data.put("geoIpEnabled", Boolean.valueOf(geoIp));
        data.put("mode", IpQueryMode.VECTOR_INDEX.name());

        Map<String, Object> info = DemoDataFiles.info();
        data.put("v4", info.get("v4"));
        data.put("v6", info.get("v6"));
        data.put("mmdb", info.get("mmdb"));
        data.put("note", NOTE);
        return data;
    }

    /**
     * 释放会话并尽力删除临时目录；幂等。
     */
    public static void close() {
        LOCK.writeLock().lock();
        try {
            closeSearcherQuietly(searcher);
            searcher = null;
            ready = false;
        } finally {
            LOCK.writeLock().unlock();
        }
        DemoDataFiles.close();
    }

    private static void closeSearcherQuietly(IpSearcher target) {
        if (target == null) {
            return;
        }
        try {
            target.close();
        } catch (RuntimeException e) {
            System.out.println("[aifei-tools-demo] IP 会话关闭异常（已忽略）：" + e.getClass().getSimpleName());
        }
    }

    private static void registerHook() {
        if (hookRegistered) {
            return;
        }
        synchronized (IpGeoManager.class) {
            if (hookRegistered) {
                return;
            }
            try {
                Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
                    @Override
                    public void run() {
                        close();
                    }
                }, "aifei-tools-demo-ipdb-shutdown"));
                hookRegistered = true;
            } catch (IllegalStateException e) {
                // JVM 已在关闭，无需再注册
            }
        }
    }
}
