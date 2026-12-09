/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */
package cn.hg.aifei.tools.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import cn.hg.aifei.tools.ipdb.internal.GeoIpReader;
import cn.hg.aifei.tools.ipdb.internal.GeoIpState;

/**
 * 可计数、可编排的 GeoLite2 读取器桩（测试支持件，非产品代码）。
 *
 * <p>同时实现 {@link GeoIpReader} 与 {@link GeoIpState.ReaderFactory}：注入
 * {@code GeoIpState.useReaderFactory(stub)} 后，会话创建期调用 {@code open} 得到的
 * 读取器就是本桩自身，因此 {@code open} / {@code lookup} / {@code close} 三个动作的
 * 调用次数都可在同一对象上观测，用于断言「每会话 open 1 次」「每 search lookup 1 次」
 * 「close 幂等后各资源恰好关闭 1 次」。</p>
 *
 * <p>行为按 {@code RETURN_RECORD} / {@code RETURN_NULL} / {@code THROW_IO} /
 * {@code THROW_RUNTIME} 四档编排，覆盖映射、回退与「不静默降级」三类判据。
 * 本类不做线程同步之外的任何缓存，也不模拟真实 MMDB 结构。</p>
 */
public final class GeoIpStub implements GeoIpReader, GeoIpState.ReaderFactory {

    /** 每次 lookup 返回构造时给定的记录 Map。 */
    public static final int RETURN_RECORD = 0;

    /** 每次 lookup 返回 null（模拟库中无该网段）。 */
    public static final int RETURN_NULL = 1;

    /** 每次 lookup 抛构造时给定的 {@link IOException}。 */
    public static final int THROW_IO = 2;

    /** 每次 lookup 抛构造时给定的 {@link RuntimeException}。 */
    public static final int THROW_RUNTIME = 3;

    private static final byte PLACEHOLDER_CONTENT = 0;

    private final int mode;

    private final Map<String, Object> recordData;

    /** 按 IP 分派的记录表；null 表示所有 IP 共用 {@link #recordData}。键缺失时返回 null。 */
    private final Map<String, Map<String, Object>> recordsByIp;

    private final IOException ioFailure;

    private final RuntimeException runtimeFailure;

    private final AtomicInteger openCount = new AtomicInteger();

    private final AtomicInteger lookupCount = new AtomicInteger();

    private final AtomicInteger closeCount = new AtomicInteger();

    private final List<String> openedPaths = Collections.synchronizedList(new ArrayList<String>());

    private final List<String> lookedUpIps = Collections.synchronizedList(new ArrayList<String>());

    private GeoIpStub(int mode, Map<String, Object> recordData, Map<String, Map<String, Object>> recordsByIp,
                      IOException ioFailure, RuntimeException runtimeFailure) {
        this.mode = mode;
        this.recordData = recordData;
        this.recordsByIp = recordsByIp;
        this.ioFailure = ioFailure;
        this.runtimeFailure = runtimeFailure;
    }

    /** 构造「每次 lookup 返回同一记录」的桩。 */
    public static GeoIpStub returning(Map<String, Object> recordData) {
        return new GeoIpStub(RETURN_RECORD, recordData, null, null, null);
    }

    /**
     * 构造「按 IP 分派记录」的桩：表内命中的 IP 返回对应记录，未命中的 IP 返回 null。
     *
     * <p>用于需要逐 IP 可分辨的场景（如并发无串扰：不同 IP 必须得到不同结果）。</p>
     *
     * @param recordsByIp IP → 记录
     * @return 桩实例
     */
    public static GeoIpStub returningByIp(Map<String, Map<String, Object>> recordsByIp) {
        return new GeoIpStub(RETURN_RECORD, null, recordsByIp, null, null);
    }

    /** 构造「每次 lookup 返回 null」的桩（记录不存在）。 */
    public static GeoIpStub returningNull() {
        return new GeoIpStub(RETURN_NULL, null, null, null, null);
    }

    /** 构造「每次 lookup 抛 IOException」的桩（单条查询 IO 失败）。 */
    public static GeoIpStub throwingIo(String message) {
        return new GeoIpStub(THROW_IO, null, null, new IOException(message), null);
    }

    /** 构造「每次 lookup 抛 RuntimeException」的桩（模拟库结构损坏）。 */
    public static GeoIpStub throwingRuntime(String message) {
        return new GeoIpStub(THROW_RUNTIME, null, null, null, new IllegalStateException(message));
    }

    // ------------------------------------------------------------ 工厂 / 读取器

    /**
     * {@inheritDoc}
     *
     * <p>记录入参路径并返回本桩自身，使 open 与 lookup 计数落在同一对象上。</p>
     */
    @Override
    public GeoIpReader open(String mmdbPath) {
        openCount.incrementAndGet();
        openedPaths.add(mmdbPath);
        return this;
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, Object> lookup(String ip) throws IOException {
        lookupCount.incrementAndGet();
        lookedUpIps.add(ip);
        switch (mode) {
            case RETURN_NULL:
                return null;
            case THROW_IO:
                throw ioFailure;
            case THROW_RUNTIME:
                throw runtimeFailure;
            case RETURN_RECORD:
            default:
                return recordsByIp == null ? recordData : recordsByIp.get(ip);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void close() throws IOException {
        closeCount.incrementAndGet();
    }

    // ------------------------------------------------------------ 计数与观测

    /** 返回 {@code open}（即读取器构造）次数。 */
    public int openCount() {
        return openCount.get();
    }

    /** 返回 {@code lookup} 次数。 */
    public int lookupCount() {
        return lookupCount.get();
    }

    /** 返回 {@code close} 次数。 */
    public int closeCount() {
        return closeCount.get();
    }

    /** 返回首次 {@code open} 收到的路径；未打开时为 null。 */
    public String firstOpenedPath() {
        synchronized (openedPaths) {
            return openedPaths.isEmpty() ? null : openedPaths.get(0);
        }
    }

    /** 返回 lookup 收到的 IP 序列快照。 */
    public List<String> lookedUpIps() {
        synchronized (lookedUpIps) {
            return new ArrayList<String>(lookedUpIps);
        }
    }

    /** 清零全部计数与观测记录（同一用例内多阶段比对时使用）。 */
    public void resetCounters() {
        openCount.set(0);
        lookupCount.set(0);
        closeCount.set(0);
        openedPaths.clear();
        lookedUpIps.clear();
    }

    // ------------------------------------------------------------ 记录构造件

    /** 构造 {@code names} 节点：只放非 null 的语言键，二者皆 null 时为空节点。 */
    public static Map<String, Object> names(String en, String zhCn) {
        Map<String, Object> node = new LinkedHashMap<String, Object>();
        if (en != null) {
            node.put("en", en);
        }
        if (zhCn != null) {
            node.put("zh-CN", zhCn);
        }
        return node;
    }

    /** 构造国家节点：{@code iso_code} 与 {@code names} 仅在非 null 时放入。 */
    public static Map<String, Object> countryNode(String isoCode, Map<String, Object> names) {
        Map<String, Object> node = new LinkedHashMap<String, Object>();
        if (isoCode != null) {
            node.put("iso_code", isoCode);
        }
        if (names != null) {
            node.put("names", names);
        }
        return node;
    }

    /** 构造省 / 市节点（与国家级同构，只含 {@code names}）。 */
    public static Map<String, Object> placeNode(Map<String, Object> names) {
        Map<String, Object> node = new LinkedHashMap<String, Object>();
        if (names != null) {
            node.put("names", names);
        }
        return node;
    }

    /** 构造 subdivisions 列表（元素为 {@link #placeNode(Map)} 产物）。 */
    public static List<Object> subdivisions(Object... places) {
        List<Object> list = new ArrayList<Object>();
        for (Object place : places) {
            list.add(place);
        }
        return list;
    }

    /** 构造一条记录；{@code country} / {@code subs} / {@code city} 为 null 时不放该键。 */
    public static Map<String, Object> entry(Object country, Object subs, Object city) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        if (country != null) {
            data.put("country", country);
        }
        if (subs != null) {
            data.put("subdivisions", subs);
        }
        if (city != null) {
            data.put("city", city);
        }
        return data;
    }

    /**
     * 构造「国家 / 省份 / 城市三段各取 names.en 优先」的常规记录。
     *
     * @param countryEn 国家英文名，null 表示不放 {@code names}
     * @param isoCode ISO 国家码，null 表示不放该键
     * @param provinceEn 省份英文名，null 表示无 subdivisions
     * @param cityEn 城市英文名，null 表示无 city 节点
     * @return 记录 Map
     */
    public static Map<String, Object> entry(String countryEn, String isoCode,
                                            String provinceEn, String cityEn) {
        Map<String, Object> country = countryNode(isoCode, countryEn == null ? null : names(countryEn, null));
        List<Object> subs = provinceEn == null ? null
                : subdivisions(placeNode(names(provinceEn, null)));
        Map<String, Object> city = cityEn == null ? null : placeNode(names(cityEn, null));
        return entry(country, subs, city);
    }

    // ------------------------------------------------------------ 占位数据文件

    /**
     * 返回 {@code target/} 下 1 字节占位「mmdb」文件路径。
     *
     * <p>仅用于通过 {@code enableGeoIp} 的存在性 / 可读性校验（该阶段不读内容）；
     * 桩工厂不读文件内容，故 1 字节足够，且样本不入仓。</p>
     *
     * @return 绝对路径
     */
    public static String placeholderMmdb() {
        return writeSample("geoip-placeholder.mmdb", new byte[]{PLACEHOLDER_CONTENT});
    }

    /**
     * 返回 {@code target/} 下 10 字节非 MMDB 文件路径。
     *
     * <p>用于「路径校验可过、内容非法」场景：默认工厂打开时须抛
     * {@code ip: mmdb file not readable: {path}} 并保留根因。</p>
     *
     * @return 绝对路径
     */
    public static String brokenMmdb() {
        byte[] bytes = new byte[10];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) ('a' + i);
        }
        return writeSample("geoip-broken.mmdb", bytes);
    }

    private static String writeSample(String fileName, byte[] content) {
        try {
            Path dir = Paths.get("target");
            Files.createDirectories(dir);
            Path file = dir.resolve(fileName);
            Files.write(file, content);
            return file.toAbsolutePath().toString();
        } catch (IOException e) {
            throw new IllegalStateException("failed to prepare geoip sample file: " + fileName, e);
        }
    }
}
