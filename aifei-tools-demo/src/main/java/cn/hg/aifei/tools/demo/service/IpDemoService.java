/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.tools.demo.service;

import cn.aifei.core.Path;
import cn.hg.aifei.tools.demo.arch.Out;
import cn.hg.aifei.tools.demo.arch.OutCode;
import cn.hg.aifei.tools.demo.support.DemoDataFiles;
import cn.hg.aifei.tools.demo.support.IpGeoManager;
import cn.hg.aifei.tools.ipdb.IpException;
import cn.hg.aifei.tools.ipdb.IpRegion;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * ipdb 演示端点：数据状态、归属地查询与 GeoLite2 开关。
 *
 * <p><b>零外网前置</b>：IP 必须先做字面量校验（IPv4 四段 0..255；IPv6 含 {@code :} 且仅
 * {@code [0-9a-fA-F:.]}），通过后才交给 {@code IpSearcher}，避免 ip2region 的宽松解析把
 * hostname 当成 IP 触发 DNS。</p>
 */
@Path("/tools/demo/ipdb")
public class IpDemoService {

    /** 区块固定说明。 */
    private static final String NOTE =
            "数据文件随 Demo 打包，无需自备；mmdb 为 MaxMind 官方测试样本，非完整 GeoLite2-City";

    /** IPv4 单段：0 或非零开头的最多 3 位数字。 */
    private static final Pattern IPV4_SEGMENT = Pattern.compile("^(0|[1-9][0-9]{0,2})$");

    /** IPv6 字面量字符集。 */
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9a-fA-F:.]+$");

    /**
     * 数据状态；恒 {@code code=0}，用字段表达降级。
     *
     * @return {@code data} 为 {@code { ready, error, checksumWarning, origin, geoIpEnabled, mode, v4, v6, mmdb, note }}
     */
    @Path("state")
    public Out state() {
        return Out.ok().data(IpGeoManager.state());
    }

    /**
     * 查询五段归属地。
     *
     * @param ip IPv4/IPv6 字面量，必填
     * @return {@code data} 为 {@code { ip, country, province, city, isp, isoCode, matched, geoIpEnabled, costMillis }}
     */
    @Path("search")
    public Out search(String ip) {
        if (ip == null || ip.trim().isEmpty()) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：ip");
        }
        String value = ip.trim();
        if (!isLiteral(value)) {
            return Out.fail(OutCode.PARAM_INVALID,
                    "IP 文本非法：\"" + value + "\"（仅支持 IPv4/IPv6 字面量）");
        }

        IpGeoManager.warmUp();
        if (!Boolean.TRUE.equals(IpGeoManager.state().get("ready"))) {
            return Out.fail(OutCode.UNAVAILABLE, "IP 数据文件尚未就绪，请查看服务端启动日志");
        }

        long begin = System.currentTimeMillis();
        IpRegion region;
        try {
            region = IpGeoManager.search(value);
        } catch (IpException e) {
            if (e.getMessage() != null && e.getMessage().contains("尚未就绪")) {
                return Out.fail(OutCode.UNAVAILABLE, "IP 数据文件尚未就绪，请查看服务端启动日志");
            }
            return Out.fail(OutCode.PARAM_INVALID,
                    "IP 文本非法：\"" + value + "\"（仅支持 IPv4/IPv6 字面量）");
        }
        long cost = System.currentTimeMillis() - begin;

        boolean matched = !(isEmpty(region.getCountry()) && isEmpty(region.getProvince())
                && isEmpty(region.getCity()) && isEmpty(region.getIsp()) && isEmpty(region.getIsoCode()));

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("ip", value);
        data.put("country", region.getCountry());
        data.put("province", region.getProvince());
        data.put("city", region.getCity());
        data.put("isp", region.getIsp());
        data.put("isoCode", region.getIsoCode());
        data.put("matched", Boolean.valueOf(matched));
        data.put("geoIpEnabled", Boolean.valueOf(IpGeoManager.geoIpEnabled()));
        data.put("costMillis", cost);
        return Out.ok().data(data);
    }

    /**
     * 切换 GeoLite2 双源开关。
     *
     * @param enabled 目标状态，必填（null 按缺参处理，避免「未传=关闭」歧义）
     * @return {@code data} 为 {@code { geoIpEnabled, mmdb:{name,bundled,testSample}, note }}
     */
    @Path("geoip")
    public Out geoip(Boolean enabled) {
        if (enabled == null) {
            return Out.fail(OutCode.PARAM_INVALID, "参数缺失或为空：enabled");
        }

        try {
            IpGeoManager.setGeoIp(enabled.booleanValue());
        } catch (IpException e) {
            return Out.fail(OutCode.UNAVAILABLE,
                    "GeoLite2 开关切换失败：数据文件或内核不可用，已保持原状态");
        }

        Map<String, Object> info = DemoDataFiles.info();
        @SuppressWarnings("unchecked")
        Map<String, Object> mmdbInfo = (Map<String, Object>) info.get("mmdb");

        Map<String, Object> mmdb = new LinkedHashMap<String, Object>();
        mmdb.put("name", mmdbInfo.get("name"));
        mmdb.put("bundled", mmdbInfo.get("bundled"));
        mmdb.put("testSample", mmdbInfo.get("testSample"));

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("geoIpEnabled", Boolean.valueOf(IpGeoManager.geoIpEnabled()));
        data.put("mmdb", mmdb);
        data.put("note", NOTE);
        return Out.ok().data(data);
    }

    // ===== 字面量校验 ===================================================================

    private static boolean isLiteral(String ip) {
        if (ip.indexOf(':') >= 0) {
            return IPV6_CHARS.matcher(ip).matches() && ip.indexOf(':') >= 0;
        }
        String[] parts = ip.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (!IPV4_SEGMENT.matcher(part).matches()) {
                return false;
            }
            if (Integer.parseInt(part) > 255) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }
}
