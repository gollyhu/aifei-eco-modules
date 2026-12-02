/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb;

import java.io.IOException;
import java.util.Map;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import cn.hg.aifei.tools.ipdb.internal.GeoIpMapper;
import cn.hg.aifei.tools.ipdb.internal.GeoIpReader;
import cn.hg.aifei.tools.ipdb.internal.MmdbGeoIpReader;
import cn.hg.aifei.tools.support.IpSampleData;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 真实 GeoLite2 数据文件的集成用例（<strong>默认跳过</strong>）。
 *
 * <p>运行方式：</p>
 * <pre>
 * mvn test -Dtest=GeoIpIntegrationTest -Dgeoip.integration=true -Dgeoip.mmdb=&lt;mmdb 绝对路径&gt;
 * </pre>
 *
 * <p>仓库内不存放任何 {@code .mmdb} 二进制与外部链接，数据文件路径一律由
 * {@code -Dgeoip.mmdb} 传入。开关未打开时本类 2 例跳过；一旦显式打开，则
 * 「路径未给 / 文件读不了 / 内容非法」<strong>必须失败</strong>，不得静默跳过。</p>
 *
 * <p><strong>判据纪律</strong>：内嵌 xdb 样本与真实 GeoLite2 的 CN 集合交集为空，
 * 因此「CN 二次查询确实执行」在本层不可分辨（两侧观察值同为全空串），该分支由
 * {@code GeoIpDualSourceTest} 以桩覆盖；此处只断言端到端结果与开关关闭态逐字段相等，
 * 并用「不得等于 GeoLite2 的 China / Hangzhou 值」作为可分辨的反向锚点。</p>
 */
public class GeoIpIntegrationTest {

    private static final String SWITCH_PROPERTY = "geoip.integration";

    private static final String MMDB_PROPERTY = "geoip.mmdb";

    private static final String V4_PATH = IpSampleDataHolder.v4();

    private static final String V6_PATH = IpSampleDataHolder.v6();

    private String mmdbPath;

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
    public void requireRealDatabase() {
        Assume.assumeTrue("真实 mmdb 集成用例默认跳过：需 -Dgeoip.integration=true 且 -Dgeoip.mmdb=<path>",
                Boolean.getBoolean(SWITCH_PROPERTY));
        mmdbPath = System.getProperty(MMDB_PROPERTY);
        assertNotNull("已开启 -D" + SWITCH_PROPERTY + "=true，必须同时提供 -D" + MMDB_PROPERTY
                + "=<mmdb 路径>", mmdbPath);
        // 路径不可读 / 内容非法时 enableGeoIp 会抛异常 —— 即失败而非跳过
        IpKit.enableGeoIp(mmdbPath);
    }

    @After
    public void disableGeoIp() {
        IpKit.disableGeoIp();
    }

    @Test
    public void realMmdb_mappingLayer_fourIps() throws IOException {
        GeoIpReader reader = MmdbGeoIpReader.open(mmdbPath);
        try {
            IpRegion us = GeoIpMapper.toRegion(reader.lookup("128.101.101.101"));
            assertEquals("United States", us.getCountry());
            assertEquals("Minnesota", us.getProvince());
            assertEquals("Minneapolis", us.getCity());
            assertEquals("isp 恒为空串", "", us.getIsp());
            assertEquals("US", us.getIsoCode());

            IpRegion cn = GeoIpMapper.toRegion(reader.lookup("223.5.5.5"));
            assertEquals("China", cn.getCountry());
            assertEquals("Zhejiang", cn.getProvince());
            assertEquals("Hangzhou", cn.getCity());
            assertEquals("", cn.getIsp());
            assertEquals("CN", cn.getIsoCode());

            IpRegion cnNoCity = GeoIpMapper.toRegion(reader.lookup("114.114.114.114"));
            assertEquals("China", cnNoCity.getCountry());
            assertEquals("该网段无 subdivisions，省份须为空串", "", cnNoCity.getProvince());
            assertEquals("该网段无 city，城市须为空串", "", cnNoCity.getCity());
            assertEquals("CN", cnNoCity.getIsoCode());

            IpRegion au = GeoIpMapper.toRegion(reader.lookup("1.2.3.4"));
            assertEquals("内嵌 xdb 把该 IP 记为 中国，真实库记为 Australia，两侧刻意相反",
                    "Australia", au.getCountry());
            assertEquals("", au.getProvince());
            assertEquals("", au.getCity());
            assertEquals("AU", au.getIsoCode());

            Map<String, Object> reserved = reader.lookup("10.1.1.1");
            assertTrue("保留段在真实库中无记录，须返回 null（不抛异常）", reserved == null);
        } finally {
            reader.close();
        }
    }

    @Test
    public void realMmdb_endToEnd_routing() {
        IpRegion us = IpKit.search(V4_PATH, V6_PATH, "128.101.101.101");
        assertEquals("United States", us.getCountry());
        assertEquals("Minnesota", us.getProvince());
        assertEquals("Minneapolis", us.getCity());
        assertEquals("非 CN 直返时 isp 恒为空串", "", us.getIsp());
        assertEquals("US", us.getIsoCode());

        IpRegion au = IpKit.search(V4_PATH, V6_PATH, "1.2.3.4");
        assertEquals("非 CN 须直返 GeoLite2 值", "Australia", au.getCountry());
        assertEquals("AU", au.getIsoCode());
        assertFalse("若误走 ip2region 必为 中国/北京市/北京市/联通/CN",
                "中国".equals(au.getCountry()));

        IpRegion expectedOff;
        IpKit.disableGeoIp();
        try {
            expectedOff = IpKit.search(V4_PATH, V6_PATH, "223.5.5.5");
        } finally {
            IpKit.enableGeoIp(mmdbPath);
        }
        IpRegion actual = IpKit.search(V4_PATH, V6_PATH, "223.5.5.5");
        assertRegionEquals("CN 判定后最终结果须与开关关闭态逐字段相等", expectedOff, actual);
        assertEquals("真实库判 CN 后必须切到 ip2region；内嵌样本未收录该 IP → 五段全空（isoCode 亦为空）",
                "", actual.getIsoCode());
        assertFalse("不得直接返回 GeoLite2 的 China 值", "China".equals(actual.getCountry()));
        assertFalse("不得直接返回 GeoLite2 的 Hangzhou 值", "Hangzhou".equals(actual.getCity()));

        IpRegion reserved = IpKit.search(V4_PATH, V6_PATH, "10.1.1.1");
        assertAllEmpty(reserved);
    }

    // ---------------------------------------------------------------- 工具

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
