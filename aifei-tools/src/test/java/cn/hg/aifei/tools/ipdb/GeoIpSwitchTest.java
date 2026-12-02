/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import cn.hg.aifei.tools.ipdb.internal.GeoIpState;
import cn.hg.aifei.tools.support.GeoIpStub;
import cn.hg.aifei.tools.support.HiddenClassClassLoader;
import cn.hg.aifei.tools.support.IpSampleData;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

/**
 * GeoLite2 全局开关（{@code IpKit.enableGeoIp} / {@code IpKit.disableGeoIp}）功能测试。
 *
 * <p>覆盖：默认关闭且不打开 mmdb、enable 同路径 / 异路径幂等、disable 重复幂等、
 * 四类 fail-fast 校验消息逐字（null / 空白 / 文件不存在 / 非普通文件）与
 * {@code getCause()} 语义（开关期无根因、建会话期保留根因）、开关打开后的
 * open 与 lookup 计数、快照语义（已开会话在 disable 后仍双源、新会话回单源）、
 * 关闭后重开、依赖缺失在 open 期收敛为可读异常。</p>
 *
 * <p>全局状态复位采取双保险：每个用例 {@code try/finally} 复位，另加
 * {@link #resetGlobalState()} / {@link #cleanupGlobalState()} 前后各一次，
 * 确保不污染既有 {@code IpSearcherTest} / {@code IpKitTest}。</p>
 */
public class GeoIpSwitchTest {

    private static final String V4_PATH = IpSampleDataHolder.v4();
    private static final String V6_PATH = IpSampleDataHolder.v6();

    private static final String MISSING_MMDB = "target/__no_such_mmdb__.mmdb";
    private static final String DIRECTORY_MMDB = "target";

    /** 延迟取路径，避免在静态初始化阶段写 target/。 */
    private static final class IpSampleDataHolder {
        private static String v4() {
            return IpSampleData.v4Path();
        }
        private static String v6() {
            return IpSampleData.v6Path();
        }
    }

    @Before
    public void resetGlobalState() {
        GeoIpState.useReaderFactory(null);
        IpKit.disableGeoIp();
    }

    @After
    public void cleanupGlobalState() {
        GeoIpState.useReaderFactory(null);
        IpKit.disableGeoIp();
    }

    // ---------------------------------------------------------------- 默认关闭

    @Test
    public void defaultOff_singleSourceAndNoReaderOpened() {
        GeoIpStub stub = GeoIpStub.returning(GeoIpStub.entry("United States", "US", "Minnesota", "Minneapolis"));
        GeoIpState.useReaderFactory(stub);
        try {
            assertNull("默认状态下开关路径须为 null", GeoIpState.currentPath());
            IpSearcher s = IpSearcher.open(V4_PATH, V6_PATH);
            try {
                IpRegion region = s.search(IpSampleData.V4_CN_IP);
                assertEquals("中国", region.getCountry());
                assertEquals("北京市", region.getProvince());
                assertEquals("北京市", region.getCity());
                assertEquals("联通", region.getIsp());
                assertEquals("CN", region.getIsoCode());
            } finally {
                s.close();
            }
            assertEquals("开关关闭时不得创建 GeoLite2 读取器", 0, stub.openCount());
            assertEquals("开关关闭时不得发生 GeoLite2 查询", 0, stub.lookupCount());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    // ---------------------------------------------------------------- 幂等

    @Test
    public void enable_samePath_idempotent() {
        String mmdb = GeoIpStub.placeholderMmdb();
        try {
            IpKit.enableGeoIp(mmdb);
            IpKit.enableGeoIp(mmdb);
            assertEquals("同路径重复 enable 为覆盖写，路径不变", mmdb, GeoIpState.currentPath());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    @Test
    public void enable_differentPath_overwrites() {
        String first = GeoIpStub.placeholderMmdb();
        String second = GeoIpStub.brokenMmdb();
        try {
            IpKit.enableGeoIp(first);
            IpKit.enableGeoIp(second);
            assertEquals("异路径 enable 为覆盖写，路径取后一次", second, GeoIpState.currentPath());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    @Test
    public void disable_idempotent() {
        try {
            IpKit.enableGeoIp(GeoIpStub.placeholderMmdb());
            IpKit.disableGeoIp();
            IpKit.disableGeoIp();
            IpKit.disableGeoIp();
            assertNull("重复 disable 后开关路径须为 null", GeoIpState.currentPath());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    // ---------------------------------------------------------------- fail-fast

    @Test
    public void enable_null_failFastMessage() {
        try {
            IpKit.enableGeoIp(null);
            fail("null 路径应在 enable 当场 fail-fast");
        } catch (IpException e) {
            assertEquals("ip: enableGeoIp argument mmdbPath must not be null", e.getMessage());
            assertNull("开关期路径校验不带根因", e.getCause());
        }
        assertNull("校验失败不得改动开关状态", GeoIpState.currentPath());
    }

    @Test
    public void enable_blank_failFastMessage() {
        String[] blanks = {"", " ", "   ", "\t"};
        for (String blank : blanks) {
            try {
                IpKit.enableGeoIp(blank);
                fail("空白路径应在 enable 当场 fail-fast: \"" + blank + "\"");
            } catch (IpException e) {
                assertEquals("ip: enableGeoIp argument mmdbPath must not be blank", e.getMessage());
                assertNull("开关期路径校验不带根因", e.getCause());
            }
        }
        assertNull("校验失败不得改动开关状态", GeoIpState.currentPath());
    }

    @Test
    public void enable_missingFile_failFastMessage() {
        try {
            IpKit.enableGeoIp(MISSING_MMDB);
            fail("不存在的路径应在 enable 当场 fail-fast");
        } catch (IpException e) {
            assertEquals("ip: mmdb file not readable: " + MISSING_MMDB, e.getMessage());
            assertNull("开关期路径校验不带根因", e.getCause());
        }
        assertNull("校验失败不得改动开关状态", GeoIpState.currentPath());
    }

    @Test
    public void enable_directoryPath_failFastMessage() {
        try {
            IpKit.enableGeoIp(DIRECTORY_MMDB);
            fail("目录路径不是普通文件，应在 enable 当场 fail-fast");
        } catch (IpException e) {
            assertEquals("ip: mmdb file not readable: " + DIRECTORY_MMDB, e.getMessage());
            assertNull("开关期路径校验不带根因", e.getCause());
        }
        assertNull("校验失败不得改动开关状态", GeoIpState.currentPath());
    }

    // ---------------------------------------------------------------- 建会话期失败

    @Test
    public void open_brokenMmdb_readableExceptionWithCause() {
        // 刻意不注入桩：本用例要验证默认工厂对「路径校验可过、内容非 MMDB」的收敛
        GeoIpState.useReaderFactory(null);
        String broken = GeoIpStub.brokenMmdb();
        IpKit.enableGeoIp(broken);
        try {
            IpSearcher.open(V4_PATH, V6_PATH);
            fail("非 MMDB 内容应在建会话期抛可读异常");
        } catch (IpException e) {
            assertEquals("ip: mmdb file not readable: " + broken, e.getMessage());
            assertNotNull("建会话期须保留根因", e.getCause());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    // ---------------------------------------------------------------- 计数

    @Test
    public void openOncePerSession_lookupPerSearch() {
        GeoIpStub stub = GeoIpStub.returning(GeoIpStub.entry("United States", "US", "Minnesota", "Minneapolis"));
        GeoIpState.useReaderFactory(stub);
        String mmdb = GeoIpStub.placeholderMmdb();
        IpKit.enableGeoIp(mmdb);
        try {
            IpSearcher s = IpSearcher.open(V4_PATH, V6_PATH);
            try {
                s.search(IpSampleData.V4_CN_IP);
                s.search(IpSampleData.V4_CN_IP);
            } finally {
                s.close();
            }
            assertEquals("每会话 mmdb 读取器只构造 1 次", 1, stub.openCount());
            assertEquals("每次 search 恰好查询 GeoLite2 1 次", 2, stub.lookupCount());
            assertEquals("查询须带上调用方的 IP 原文", 2, stub.lookedUpIps().size());
            assertEquals(IpSampleData.V4_CN_IP, stub.lookedUpIps().get(1));
            assertEquals("工厂须收到开关登记的路径", mmdb, stub.firstOpenedPath());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    // ---------------------------------------------------------------- 快照语义

    @Test
    public void disableAfterOpen_sessionKeepsDualSource_newSessionSingleSource() {
        GeoIpStub stub = GeoIpStub.returning(GeoIpStub.entry("Australia", "AU", null, null));
        GeoIpState.useReaderFactory(stub);
        IpKit.enableGeoIp(GeoIpStub.placeholderMmdb());
        IpSearcher opened = null;
        IpSearcher fresh = null;
        try {
            opened = IpSearcher.open(V4_PATH, V6_PATH);
            IpRegion dual = opened.search(IpSampleData.V4_CN_IP);
            assertEquals("开关打开时境外结果取自 GeoLite2", "Australia", dual.getCountry());
            assertEquals("AU", dual.getIsoCode());

            IpKit.disableGeoIp();
            assertNull("disable 后开关路径须为 null", GeoIpState.currentPath());

            IpRegion afterDisable = opened.search(IpSampleData.V4_CN_IP);
            assertEquals("已开会话沿用 open 时的快照，disable 后仍走双源",
                    "Australia", afterDisable.getCountry());
            assertEquals("已开会话 disable 后不得新建读取器", 1, stub.openCount());

            fresh = IpSearcher.open(V4_PATH, V6_PATH);
            IpRegion single = fresh.search(IpSampleData.V4_CN_IP);
            assertEquals("disable 后新建会话回到单源", "中国", single.getCountry());
            assertEquals("北京市", single.getProvince());
            assertEquals("联通", single.getIsp());
            assertEquals("新建单源会话不得再建读取器", 1, stub.openCount());
            assertEquals("新建单源会话不得查询 GeoLite2", 2, stub.lookupCount());
        } finally {
            if (opened != null) {
                opened.close();
            }
            if (fresh != null) {
                fresh.close();
            }
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    @Test
    public void reEnableAfterDisable_dualSourceAgain() {
        GeoIpStub stub = GeoIpStub.returning(GeoIpStub.entry("Australia", "AU", null, null));
        GeoIpState.useReaderFactory(stub);
        String second = GeoIpStub.brokenMmdb();
        try {
            IpKit.enableGeoIp(GeoIpStub.placeholderMmdb());
            IpKit.disableGeoIp();
            IpKit.enableGeoIp(second);
            assertEquals("重开开关后路径须为新路径", second, GeoIpState.currentPath());

            IpSearcher s = IpSearcher.open(V4_PATH, V6_PATH);
            try {
                IpRegion region = s.search(IpSampleData.V4_CN_IP);
                assertEquals("关闭后重开，新会话重新走双源", "Australia", region.getCountry());
                assertEquals("AU", region.getIsoCode());
            } finally {
                s.close();
            }
            assertEquals(1, stub.openCount());
            assertEquals(second, stub.firstOpenedPath());
        } finally {
            GeoIpState.useReaderFactory(null);
            IpKit.disableGeoIp();
        }
    }

    // ---------------------------------------------------------------- 依赖缺失

    @Test
    public void dependencyMissing_atOpenTime_readableExceptionWithCause() throws Exception {
        ClassLoader cl = new HiddenClassClassLoader("com.maxmind.db.");
        Class<?> kit = Class.forName("cn.hg.aifei.tools.ipdb.IpKit", true, cl);
        Method enable = kit.getMethod("enableGeoIp", String.class);
        enable.invoke(null, GeoIpStub.placeholderMmdb());
        assertEquals("隔离加载器内开关应已登记路径",
                GeoIpStub.placeholderMmdb(),
                reflectCurrentPath(cl));

        Class<?> searcher = Class.forName("cn.hg.aifei.tools.ipdb.IpSearcher", true, cl);
        Method open = searcher.getMethod("open", String.class, String.class);
        try {
            open.invoke(null, V4_PATH, null);
            fail("读取器依赖被隐藏时应在 open 期抛可读异常");
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            assertNotNull("须抛出模块异常而非裸链接错误", cause);
            assertEquals("cn.hg.aifei.tools.ipdb.IpException", cause.getClass().getName());
            assertEquals("ip: com.maxmind.db:maxmind-db:2.1.0 is required, add it to your dependencies",
                    cause.getMessage());
            assertNotNull("须保留根因", cause.getCause());
            assertEquals("根因须为依赖探测的 ClassNotFoundException",
                    "java.lang.ClassNotFoundException", cause.getCause().getClass().getName());
            assertFalse("不得裸抛 NoClassDefFoundError", cause instanceof LinkageError);
        }
    }

    private static Object reflectCurrentPath(ClassLoader cl) throws Exception {
        Class<?> state = Class.forName("cn.hg.aifei.tools.ipdb.internal.GeoIpState", true, cl);
        return state.getMethod("currentPath").invoke(null);
    }
}
