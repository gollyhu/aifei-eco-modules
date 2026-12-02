/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import cn.hg.aifei.tools.ipdb.internal.GeoIpMapper;
import cn.hg.aifei.tools.ipdb.internal.GeoIpState;
import cn.hg.aifei.tools.support.GeoIpStub;
import cn.hg.aifei.tools.support.IpSampleData;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 双源归属地功能测试：五段映射（6 例）+ 双源路由（11 例）。
 *
 * <p><strong>判据纪律</strong>：凡「证明某条路径被执行过」的断言，锚点一律两侧可分辨——
 * 桩 GeoLite2 值与内嵌 xdb 值刻意取不同（例如 xdb 把 {@code 1.2.3.4} 记为
 * {@code 中国|北京市|北京市|联通|CN}，桩记为 {@code Australia}），以免观察值撞车；
 * {@code 10.1.1.1} 只用于断言「保留段归一为全空」，<strong>不</strong>当作回退证据；
 * {@code 203.0.113.5}（两侧同为未收录）不参与双源判据。「回退确实发生」由
 * 「桩查询计数 == 1 + 命中样本 {@code 100.1.1.1} 回退后 {@code isp="电信"} 可观测」共同证明。</p>
 */
public class GeoIpDualSourceTest {

    private static final String V4_PATH = IpSampleDataHolder.v4();
    private static final String V6_PATH = IpSampleDataHolder.v6();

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

    // ================================================================ 映射 6 例

    @Test
    public void mapper_enPreferredOverZhCn() {
        Map<String, Object> data = GeoIpStub.entry(
                GeoIpStub.countryNode("US", GeoIpStub.names("United States", "美国")),
                GeoIpStub.subdivisions(GeoIpStub.placeNode(GeoIpStub.names("Minnesota", "明尼苏达州"))),
                GeoIpStub.placeNode(GeoIpStub.names("Minneapolis", "明尼阿波利斯")));
        IpRegion region = GeoIpMapper.toRegion(data);
        assertEquals("United States", region.getCountry());
        assertEquals("Minnesota", region.getProvince());
        assertEquals("Minneapolis", region.getCity());
        assertEquals("", region.getIsp());
        assertEquals("US", region.getIsoCode());
    }

    @Test
    public void mapper_zhCnFallback() {
        Map<String, Object> data = GeoIpStub.entry(
                GeoIpStub.countryNode("CN", GeoIpStub.names(null, "中国")),
                GeoIpStub.subdivisions(GeoIpStub.placeNode(GeoIpStub.names(null, "浙江省"))),
                GeoIpStub.placeNode(GeoIpStub.names(null, "杭州市")));
        IpRegion region = GeoIpMapper.toRegion(data);
        assertEquals("中国", region.getCountry());
        assertEquals("浙江省", region.getProvince());
        assertEquals("杭州市", region.getCity());
        assertEquals("", region.getIsp());
        assertEquals("CN", region.getIsoCode());
    }

    @Test
    public void mapper_namesMissing_allEmpty() {
        Map<String, Object> data = GeoIpStub.entry(
                GeoIpStub.countryNode("US", null),
                GeoIpStub.subdivisions(GeoIpStub.placeNode(null)),
                GeoIpStub.placeNode(null));
        IpRegion region = GeoIpMapper.toRegion(data);
        assertNotNull("映射结果不得为 null", region);
        assertEquals("names 缺失时国家须为空串而不是 null / \"0\"", "", region.getCountry());
        assertEquals("", region.getProvince());
        assertEquals("", region.getCity());
        assertEquals("", region.getIsp());
        assertEquals("省份 / 城市 names 缺失不影响 iso_code 取值", "US", region.getIsoCode());
    }

    @Test
    public void mapper_provinceFromFirstSubdivision() {
        Map<String, Object> data = GeoIpStub.entry(
                GeoIpStub.countryNode("US", GeoIpStub.names("United States", null)),
                GeoIpStub.subdivisions(
                        GeoIpStub.placeNode(GeoIpStub.names("Minnesota", null)),
                        GeoIpStub.placeNode(GeoIpStub.names("Ignored", null))),
                null);
        assertEquals("省份取 subdivisions[0]", "Minnesota", GeoIpMapper.toRegion(data).getProvince());
        assertEquals("城市节点缺失须为空串", "", GeoIpMapper.toRegion(data).getCity());

        Map<String, Object> noSubs = GeoIpStub.entry(
                GeoIpStub.countryNode("US", GeoIpStub.names("United States", null)), null, null);
        assertEquals("无 subdivisions 时省份须为空串", "", GeoIpMapper.toRegion(noSubs).getProvince());
    }

    @Test
    public void mapper_ispAlwaysEmpty() {
        Map<String, Object> data = GeoIpStub.entry(
                GeoIpStub.countryNode("US", GeoIpStub.names("United States", null)), null, null);
        data.put("isp", "Comcast");
        IpRegion region = GeoIpMapper.toRegion(data);
        assertEquals("isp 恒为空串：GeoLite2-City 无该字段，不得读同名顶层键", "", region.getIsp());
        assertEquals("United States", region.getCountry());
    }

    @Test
    public void mapper_nullRecord_allEmpty() {
        IpRegion region = GeoIpMapper.toRegion(null);
        assertNotNull("null 记录须返回非 null 对象", region);
        assertAllEmpty(region);
    }

    // ================================================================ 路由 11 例

    @Test
    public void search_isoCn_finalEqualsSingleSource() {
        IpRegion expected = singleSource(IpSampleData.V4_CN_IP);
        GeoIpStub stub = GeoIpStub.returning(
                GeoIpStub.entry("Nowhere", "CN", "NowhereProvince", "NowhereCity"));
        try {
            IpRegion actual = dualSource(stub, IpSampleData.V4_CN_IP);
            assertRegionEquals("isoCode=CN 须回落到 ip2region 结果", expected, actual);
            assertEquals("中国", actual.getCountry());
            assertEquals("联通", actual.getIsp());
            assertEquals("每次 search 的 GeoLite2 查询恰好 1 次", 1, stub.lookupCount());
        } finally {
            reset();
        }
    }

    @Test
    public void search_isoCn_ispFromIp2region() {
        GeoIpStub stub = GeoIpStub.returning(
                GeoIpStub.entry("Nowhere", "CN", "NowhereProvince", "NowhereCity"));
        try {
            IpRegion region = dualSource(stub, IpSampleData.V4_ZERO_IP);
            assertEquals("中国", region.getCountry());
            assertEquals("省份须来自 ip2region 而不是桩值", "", region.getProvince());
            assertEquals("", region.getCity());
            assertEquals("ISP 须来自 ip2region", "电信", region.getIsp());
            assertEquals("CN", region.getIsoCode());
        } finally {
            reset();
        }
    }

    @Test
    public void search_chinaNameWithUsIso_returnsGeoIpValues() {
        GeoIpStub stub = GeoIpStub.returning(
                GeoIpStub.entry("China", "US", "Somewhere", "Metropolis"));
        try {
            IpRegion region = dualSource(stub, IpSampleData.V4_CN_IP);
            assertEquals("isoCode=US 即为非 CN，不得按 country 字符串匹配",
                    "China", region.getCountry());
            assertEquals("Somewhere", region.getProvince());
            assertEquals("Metropolis", region.getCity());
            assertEquals("非 CN 直返时 isp 恒为空串", "", region.getIsp());
            assertEquals("US", region.getIsoCode());
            assertFalse("不得出现 ip2region 的中文结果", "中国".equals(region.getCountry()));
        } finally {
            reset();
        }
    }

    @Test
    public void search_isoEmpty_treatedAsNonCn() {
        GeoIpStub emptyIso = GeoIpStub.returning(
                GeoIpStub.entry("Nowhereland", "", null, null));
        GeoIpStub missingIso = GeoIpStub.returning(
                GeoIpStub.entry("Nowhereland", null, null, null));
        try {
            IpRegion empty = dualSource(emptyIso, IpSampleData.V4_CN_IP);
            assertEquals("iso_code 为空串须视为非 CN，直返 GeoLite2 五段",
                    "Nowhereland", empty.getCountry());
            assertEquals("", empty.getIsoCode());
            assertEquals("", empty.getIsp());
            assertFalse("不得出现 ip2region 的中文结果", "中国".equals(empty.getCountry()));

            IpRegion missing = dualSource(missingIso, IpSampleData.V4_CN_IP);
            assertEquals("iso_code 键缺失同样视为非 CN", "Nowhereland", missing.getCountry());
            assertEquals("", missing.getIsoCode());
        } finally {
            reset();
        }
    }

    @Test
    public void search_nonCn_returnsGeoIpDistinctFromXdb() {
        GeoIpStub stub = GeoIpStub.returning(GeoIpStub.entry("Australia", "AU", null, null));
        try {
            IpRegion region = dualSource(stub, IpSampleData.V4_CN_IP);
            assertEquals("Australia", region.getCountry());
            assertEquals("", region.getProvince());
            assertEquals("", region.getCity());
            assertEquals("", region.getIsp());
            assertEquals("AU", region.getIsoCode());
            assertFalse("若误走 ip2region 必为 中国/北京市/北京市/联通/CN",
                    "中国".equals(region.getCountry()));
            assertEquals(1, stub.lookupCount());
        } finally {
            reset();
        }
    }

    @Test
    public void search_recordNull_fallsBackObservably() {
        IpRegion expected = singleSource(IpSampleData.V4_ZERO_IP);
        GeoIpStub stub = GeoIpStub.returningNull();
        try {
            IpRegion actual = dualSource(stub, IpSampleData.V4_ZERO_IP);
            assertRegionEquals("记录为 null 须回退单源，结果与开关关闭态逐字段相等", expected, actual);
            assertEquals("回退后可观测的命中锚点", "电信", actual.getIsp());
            assertEquals("回退判据：GeoLite2 查询确实被调用过 1 次", 1, stub.lookupCount());
        } finally {
            reset();
        }
    }

    @Test
    public void search_reservedIp_allEmptyNoThrow() {
        GeoIpStub stub = GeoIpStub.returningNull();
        try {
            // 仅断言 P0-07 的归一语义（不抛 + 五段全空），不作「回退发生过」的证据
            IpRegion region = dualSource(stub, IpSampleData.V4_RESERVED_IP);
            assertAllEmpty(region);
        } finally {
            reset();
        }
    }

    @Test
    public void search_lookupIoException_fallsBack() {
        IpRegion expected = singleSource(IpSampleData.V4_CN_IP);
        GeoIpStub stub = GeoIpStub.throwingIo("simulated single-query io failure");
        try {
            IpRegion actual = dualSource(stub, IpSampleData.V4_CN_IP);
            assertRegionEquals("单条查询 IOException 须回退单源且不向上抛", expected, actual);
            assertEquals("中国", actual.getCountry());
            assertEquals(1, stub.lookupCount());
        } finally {
            reset();
        }
    }

    @Test
    public void search_lookupRuntimeException_readableFailure() {
        GeoIpStub stub = GeoIpStub.throwingRuntime("boom");
        try {
            dualSource(stub, IpSampleData.V4_CN_IP);
            fail("非 IO 运行时异常须收敛为可读查询失败，不得静默降级");
        } catch (IpException e) {
            assertEquals("ip: search failed for \"1.2.3.4\", cause: boom", e.getMessage());
            assertNotNull("须保留根因", e.getCause());
            assertEquals("boom", e.getCause().getMessage());
            assertEquals(1, stub.lookupCount());
        } finally {
            reset();
        }
    }

    @Test
    public void session_openOnceCloseOnce_andClosedAfterClose() {
        GeoIpStub stub = GeoIpStub.returning(
                GeoIpStub.entry("United States", "US", "Minnesota", "Minneapolis"));
        GeoIpState.useReaderFactory(stub);
        IpKit.enableGeoIp(GeoIpStub.placeholderMmdb());
        IpSearcher s = IpSearcher.open(V4_PATH, V6_PATH);
        try {
            s.search(IpSampleData.V4_CN_IP);
            s.search(IpSampleData.V4_FOREIGN_IP);
            s.search(IpSampleData.UNKNOWN_IP);
            assertEquals("一次会话内 mmdb 读取器只构造 1 次", 1, stub.openCount());
            assertEquals("每次 search 各查询 GeoLite2 1 次", 3, stub.lookupCount());
        } finally {
            s.close();
        }
        try {
            s.close();
            s.close();
            assertEquals("close 幂等：GeoLite2 读取器恰好关闭 1 次", 1, stub.closeCount());
            try {
                s.search(IpSampleData.V4_CN_IP);
                fail("关闭后查询须抛可读异常");
            } catch (IpException e) {
                assertEquals("ip: session is closed, create a new IpSearcher", e.getMessage());
            }
        } finally {
            reset();
        }
    }

    @Test
    public void concurrent_dualSourceNoCrosstalk() throws Exception {
        Map<String, Map<String, Object>> records = new LinkedHashMap<String, Map<String, Object>>();
        records.put(IpSampleData.V4_CN_IP,
                GeoIpStub.entry("Nowhere", "CN", "NowhereProvince", "NowhereCity"));
        records.put(IpSampleData.V4_FOREIGN_IP,
                GeoIpStub.entry("United States", "US", "California", "Los Angeles"));
        records.put(IpSampleData.V6_CN_IP,
                GeoIpStub.entry("Nowhere", "CN", "NowhereProvince", "NowhereCity"));
        records.put(IpSampleData.V4_ZERO_IP,
                GeoIpStub.entry("Nowhere", "CN", "NowhereProvince", "NowhereCity"));
        GeoIpStub stub = GeoIpStub.returningByIp(records);
        GeoIpState.useReaderFactory(stub);
        IpKit.enableGeoIp(GeoIpStub.placeholderMmdb());
        final IpSearcher s = IpSearcher.open(V4_PATH, V6_PATH);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            final String[] ips = {
                    IpSampleData.V4_CN_IP, IpSampleData.V4_FOREIGN_IP,
                    IpSampleData.V6_CN_IP, IpSampleData.V4_ZERO_IP
            };
            List<Future<Boolean>> results = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 80; i++) {
                final int idx = i;
                results.add(pool.submit(new Callable<Boolean>() {
                    @Override
                    public Boolean call() {
                        String ip = ips[idx % ips.length];
                        return Boolean.valueOf(verifyDualSource(ip, s.search(ip)));
                    }
                }));
            }
            for (Future<Boolean> f : results) {
                assertTrue("并发双源查询结果串扰", f.get().booleanValue());
            }
            assertEquals("每 task 各查询 GeoLite2 1 次", 80, stub.lookupCount());
            assertEquals(1, stub.openCount());
        } finally {
            pool.shutdownNow();
            s.close();
            reset();
        }
    }

    // ---------------------------------------------------------------- 工具

    /** 单源基线：调用时开关必须关闭。 */
    private static IpRegion singleSource(String ip) {
        IpRegion region = IpKit.search(V4_PATH, V6_PATH, ip);
        assertNotNull("结果不得为 null", region);
        return region;
    }

    /** 注入桩、打开开关、新建会话查询单条 IP（会话用完即关）。 */
    private static IpRegion dualSource(GeoIpStub stub, String ip) {
        GeoIpState.useReaderFactory(stub);
        IpKit.enableGeoIp(GeoIpStub.placeholderMmdb());
        IpSearcher s = IpSearcher.open(V4_PATH, V6_PATH);
        try {
            return s.search(ip);
        } finally {
            s.close();
        }
    }

    private static void reset() {
        GeoIpState.useReaderFactory(null);
        IpKit.disableGeoIp();
    }

    private static boolean verifyDualSource(String ip, IpRegion region) {
        if (IpSampleData.V4_CN_IP.equals(ip)) {
            return "中国".equals(region.getCountry()) && "北京市".equals(region.getProvince())
                    && "联通".equals(region.getIsp()) && "CN".equals(region.getIsoCode());
        }
        if (IpSampleData.V4_FOREIGN_IP.equals(ip)) {
            return "United States".equals(region.getCountry())
                    && "California".equals(region.getProvince())
                    && "Los Angeles".equals(region.getCity())
                    && "".equals(region.getIsp()) && "US".equals(region.getIsoCode());
        }
        if (IpSampleData.V6_CN_IP.equals(ip)) {
            return "中国".equals(region.getCountry()) && "广东省".equals(region.getProvince())
                    && "深圳市".equals(region.getCity()) && "电信".equals(region.getIsp());
        }
        return "中国".equals(region.getCountry()) && "".equals(region.getProvince())
                && "".equals(region.getCity()) && "电信".equals(region.getIsp());
    }

    private static void assertRegionEquals(String message, IpRegion expected, IpRegion actual) {
        assertNotNull(message + "（实际为 null）", actual);
        assertEquals(message + " [country]", expected.getCountry(), actual.getCountry());
        assertEquals(message + " [province]", expected.getProvince(), actual.getProvince());
        assertEquals(message + " [city]", expected.getCity(), actual.getCity());
        assertEquals(message + " [isp]", expected.getIsp(), actual.getIsp());
        assertEquals(message + " [isoCode]", expected.getIsoCode(), actual.getIsoCode());
    }

    private static void assertAllEmpty(IpRegion region) {
        assertNotNull("结果不得为 null", region);
        assertEquals("", region.getCountry());
        assertEquals("", region.getProvince());
        assertEquals("", region.getCity());
        assertEquals("", region.getIsp());
        assertEquals("", region.getIsoCode());
    }
}
