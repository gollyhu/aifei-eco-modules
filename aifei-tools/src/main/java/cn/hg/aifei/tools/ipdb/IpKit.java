/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.ipdb;

import cn.hg.aifei.tools.ipdb.internal.GeoIpState;
import cn.hg.aifei.tools.ipdb.internal.IpDeps;
import cn.hg.aifei.tools.ipdb.internal.IpSession;

/**
 * IP 归属地便捷门面：一次查询即开即关，无需手动管理会话生命周期。
 *
 * <p>批量查询请用 {@link IpSearcher} 复用会话以减少 xdb 打开开销。</p>
 */
public final class IpKit {

    private IpKit() {
    }

    /**
     * 以默认 {@link IpQueryMode#VECTOR_INDEX} 模式查询。
     *
     * @param v4Xdb IPv4 xdb 文件路径，可为 null
     * @param v6Xdb IPv6 xdb 文件路径，可为 null
     * @param ip IP 文本
     * @return 五段结果，字段永不为 null；未命中时五字段均为空串
     * @throws IpException 参数非法、路径不可读、IP 非法或内核依赖缺失
     */
    public static IpRegion search(String v4Xdb, String v6Xdb, String ip) {
        return search(v4Xdb, v6Xdb, ip, IpQueryMode.VECTOR_INDEX);
    }

    /**
     * 以指定模式查询。
     *
     * @param v4Xdb IPv4 xdb 文件路径，可为 null
     * @param v6Xdb IPv6 xdb 文件路径，可为 null
     * @param ip IP 文本
     * @param mode 查询模式
     * @return 五段结果，字段永不为 null；未命中时五字段均为空串
     * @throws IpException 参数非法、路径不可读、IP 非法或内核依赖缺失
     */
    public static IpRegion search(String v4Xdb, String v6Xdb, String ip, IpQueryMode mode) {
        IpDeps.requireIp2Region();
        IpSession session = IpSession.build(v4Xdb, v6Xdb, mode);
        try {
            return session.search(ip);
        } finally {
            session.close();
        }
    }

    /**
     * 打开 GeoLite2 数据源（默认关闭，开启后新建会话自动使用）。
     *
     * <p>语义：</p>
     * <ul>
     *   <li><strong>默认关闭</strong>：未调用本方法时行为与仅用 xdb 时逐字一致；</li>
     *   <li><strong>幂等</strong>：重复调用为覆盖写，同路径或异路径都不抛异常；</li>
     *   <li><strong>路径显式入参</strong>：数据文件由调用方自备，模块不打包、不下载；</li>
     *   <li><strong>当场校验</strong>：路径为 null、空白、不存在、非普通文件或不可读时立即抛
     *       {@link IpException}（消息含具体路径），不静默降级；</li>
     *   <li><strong>只影响新建会话</strong>：已打开的 {@link IpSearcher} 沿用其打开时的设置，
     *       不受本方法影响。</li>
     * </ul>
     *
     * <p>数据源为可选的 GeoLite2 读取器：依赖缺失时不影响本方法，而在之后
     * {@link #search(String, String, String)} / {@link IpSearcher#open(String, String)}
     * 新建会话时抛可读 {@link IpException}。</p>
     *
     * @param mmdbPath GeoLite2 城市库文件路径
     * @throws IpException 路径为 null、空白、不可读或不是普通文件
     */
    public static void enableGeoIp(String mmdbPath) {
        GeoIpState.enable(mmdbPath);
    }

    /**
     * 关闭 GeoLite2 数据源，之后新建的会话回到仅用 xdb 的单源行为。
     *
     * <p>幂等，可重复调用；不关闭任何已打开会话的读取器（已开会话沿用打开时的设置）。</p>
     */
    public static void disableGeoIp() {
        GeoIpState.disable();
    }
}
