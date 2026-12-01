# aifei-tools-ipdb 双源归属地（ip2region + GeoIP）需求

> 关联模块：`aifei-tools`（承载 `ipdb` 子包，本次能力扩展的唯一落点）；`aifei-eco-bom`（内核版本统一管理）。
> 业务背景：新用户首次打开前端确定默认语言时，浏览器语言检测之后需要一路 GeoIP 兜底信号；`ipdb` 为纯离线查询能力，可在服务端完成 IP → 区域推断后注入前端。
> 公共 API 与契约细节由 `aifei-tools/docs/design.md` 定稿。

## 一、缺口与目标

用户识别出：`aifei-tools` 的 `ipdb` 子包当前仅支持单一内核 `ip2region`，境外区域数据以英文五段呈现、粒度与准确度受免费 xdb 数据限制；而 GeoIP（MaxMind）在境外数据更全、更新更及时。

新增诉求：**同一套 `ipdb` 公共接口不变，增加 GeoIP 作为第二数据源**，由开关控制（默认不开）。打开后优先查 GeoIP；若判定为中国区域，再用 ip2region 查一次并采用其结果——两次查询开销可忽略，换取「境外用 GeoIP 更全、境内用 ip2region 更细」的互补效果。

**三个目标**：

| # | 目标 | 具体含义 |
| --- | --- | --- |
| 1 | **双源互补** | 境外以 GeoIP 结果为准（数据更全），中国境内以 ip2region 结果为准（省份/城市/ISP 更细且中文） |
| 2 | **接口零破坏** | 既有 5 个公共类型、签名、行为契约不变；开关关闭时行为与现状逐字一致 |
| 3 | **既有架构约束不破** | 内核 optional 不传递、内核 import 限定 internal、公共面无第三方类型、Java 8、零配置键 |

## 二、非目标（能力边界）

| # | 边界 | 后果（README 与 `design.md` 必须声明） |
| --- | --- | --- |
| 1 | **不新增公共类型** | `ipdb/` 直接子级公共类型仍精确 5 个：`IpSearcher` / `IpKit` / `IpRegion` / `IpException` / `IpQueryMode`；门禁②③集合相等不变 |
| 2 | **不做国家→语言映射** | 本模块只输出 `IpRegion` 五段；由调用方用 `isoCode` 自行映射到语种。不内置语言表 |
| 3 | **境外 ISP 不补全** | GeoIP2 城市库无 ISP 字段，境外结果 `isp` 留空串；不为此引入 MaxMind ISP/ASN 库 |
| 4 | **不联网下载数据文件** | mmdb 与 xdb 一样由消费方自备、显式传路径；本模块不打包、不联网下载、不设路径配置键 |
| 5 | **不做 GeoIP 服务化** | 不做 HTTP 入口、不引入 Web 面、不自建 HTTP 栈；纯离线 reader 查询 |
| 6 | **不改变默认行为** | 开关默认关闭；未显式打开时全部既有调用路径与结果逐字不变 |
| 7 | **不复制解析逻辑** | 双源结果均汇入 `IpRegion.of(...)`；ip2region 串解析仍由 `RegionParser` 唯一定义，GeoIP 映射另设唯一定义点 |

## 三、需求约束（设计不得推翻）

| # | 前提 | 需求含义 |
| --- | --- | --- |
| 1 | **模块定位不变** | `io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT`，包 `cn.hg.aifei.tools`，Java 8（class major 52）；本次仅扩展 `ipdb` 子包能力 |
| 2 | **接口不变** | 5 个公共类型的公共方法签名不改；`IpRegion` 五字段「永不为 null、未命中归空串」契约不变；`IpQueryMode` 三模式语义不变 |
| 3 | **开关形态** | 在配置中增加开关，**默认关闭**。模块现状为「零配置键」（无 properties/yaml/system property），开关形态须与之一致——建议采用编程式开关，对齐 `CaptchaKit.enableClusterStore()` 先例；具体形态由 `design.md` 定稿（见 §六 待定稿决策 1） |
| 4 | **双源优先级** | 开关打开时：① 先查 GeoIP；② 若判定为中国区域，再查 ip2region 并以 ip2region 结果为准；③ 非中国区域直接返回 GeoIP 结果 |
| 5 | **「中国」判定口径** | 以 `isoCode == "CN"` 判定，**不得用 country 字符串匹配**——GeoIP 中文库返回「中国」、英文库返回「China」，字符串不稳定；ISO 3166 双字母码与语言/区域设置无关 |
| 6 | **内核 optional 隔离** | GeoIP 内核依赖一律 `optional`（阻断传递），仅 `ipdb/internal/` 下可 import；缺失时首次调用抛可读 `IpException`、写明需补齐的坐标，不裸抛 `NoClassDefFoundError` |
| 7 | **版本统一管理** | GeoIP 内核版本由 pom 属性管理，与 `ip2region.version` 并列；版本值收口到已 import 的 `aifei-eco-bom`，不在模块内散落 |
| 8 | **数据文件自备** | mmdb 路径显式传入（与 xdb 的 v4/v6 路径传法对齐）；路径不可读抛可读异常并含具体路径 |
| 9 | **reader 生命周期** | GeoIP reader 须随 `IpSession` 会话复用（打开 mmdb 为一次性开销，不得每次 `search` 新建）；`close()` 幂等、同时释放 ip2region 与 GeoIP 两个资源 |
| 10 | **架构门禁** | 新增 `geoipOnlyInIpInternal` 门禁：`import com.maxmind.` 仅允许 `ipdb/internal/`；既有门禁②③④逐条保持通过 |
| 11 | **第三方署名** | `THIRD_PARTY_NOTICES.md` 补 MaxMind GeoIP2 库（Apache-2.0）与数据库（CC-BY-SA 4.0）署名，对齐 ip2region 双许可的处理方式 |

## 四、功能需求

| 需求编号 | 能力 | 说明 |
| --- | --- | --- |
| `R-01` | 开关控制 | 提供开启/关闭 GeoIP 双源的入口，默认关闭；开启时需显式传入 mmdb 路径；重复开启/关闭幂等 |
| `R-02` | GeoIP 查询 | 开关打开时优先用 GeoIP reader 查询 IP，映射为 `IpRegion` 五段（country / province / city / isp / isoCode），映射为唯一定义点 |
| `R-03` | 中国判定与二次查询 | GeoIP 结果 `isoCode == "CN"` 时，再用 ip2region 查同一 IP，以 ip2region 五段为最终返回；GeoIP 查询失败不得阻断 ip2region 回退 |
| `R-04` | 非中国直返 | GeoIP 结果非 CN（含 isoCode 为空串）时直接返回 GeoIP 五段，不触发 ip2region 查询 |
| `R-05` | 结果归一 | 双源结果均经 `IpRegion.of(...)` 构造，五字段永不为 null、缺失归空串；调用方无感知来源差异 |
| `R-06` | 会话与资源 | GeoIP reader 随 `IpSearcher` 会话创建/复用/释放；关闭后再查询抛可读 `IpException`；`close()` 幂等 |
| `R-07` | 依赖探测 | GeoIP 内核缺失时抛可读 `IpException`，消息含需补齐的坐标与保留 cause；探测用不触发静态初始化的方式 |
| `R-08` | 路径校验 | mmdb 路径不可读抛可读异常并含具体路径；v4/v6 xdb 与 mmdb 的路径组合校验沿用既有规则 |

**默认关闭时的兼容性**：所有既有 `IpKit.search(...)` / `IpSearcher.open(...)` 调用路径与结果逐字不变，无需修改消费方代码。

## 五、验收要点

每条均**可机械验证**：能被单测、门禁断言或 `mvn dependency:tree` / `javap` 类命令固定判定的。

| # | 判定条件（可度量） | 验证方式 |
| --- | --- | --- |
| 1 | **接口不变**：`ipdb/` 直接子公共类型精确 5 且集合 = {IpSearcher, IpKit, IpRegion, IpException, IpQueryMode}；既有公共方法签名逐字未改 | 门禁 `ipPublicSurfaceExact` + `javap` 公共签名比对 |
| 2 | **默认关闭**：未调用开关时，同一 IP 的结果与改造前逐字一致（回归既有 `IpSearcherTest` 全绿） | 单元测试（既有测试零修改跑通） |
| 3 | **双源优先级**：开关打开后，CN 样本 IP 返回 ip2region 五段（中文省份/城市、含 ISP）；非 CN 样本返回 GeoIP 五段 | 集成测试（真实 mmdb 样本 + 固定 IP 断言） |
| 4 | **中国判定**：用 `isoCode == "CN"` 判定；构造 GeoIP 返回 country 为「中国」/「China」但 isoCode 非 CN 的桩，断言不触发 ip2region 二次查询 | 单元测试（桩 reader） |
| 5 | **二次查询开销**：对同一 CN IP，一次 `search` 内 GeoIP 与 ip2region 各查恰好 1 次；reader 不重复打开 | 单元测试（计数桩 + 构造次数断言） |
| 6 | **依赖隔离**：`import com.maxmind.` 仅出现在 `ipdb/internal/`；公共签名零第三方类型 | 门禁源码扫描 |
| 7 | **optional 不传递**：`mvn dependency:tree` 中 GeoIP 内核为 optional、无传递；消费方未显式引入时调用抛可读 `IpException` | `dependency:tree` 断言 + 缺依赖单测 |
| 8 | **资源释放**：`close()` 幂等可重复调用；关闭两个资源各恰好 1 次；关闭后 `search` 抛可读异常 | 单元测试（计数桩） |
| 9 | **Java 8**：主 JAR 全 class major == 52；源码无 `var` / `record` / `switch` 表达式 / text block / `List.of(` / `Map.of(` | `javap -verbose` + 门禁正则扫描 |
| 10 | **文档同步**：`README.md` / `docs/design.md` / `THIRD_PARTY_NOTICES.md` 更新双源说明、开关用法、依赖坐标与署名 | 文档清点 |

## 六、待定稿决策点

以下 4 点在 `design.md` 定稿前不视为既定需求，实施前须确认：

| # | 决策点 | 选项 | 建议 |
| --- | --- | --- | --- |
| 1 | 开关形态 | 全局 `IpKit.enableGeoIp(mmdb)`（对齐 captcha 先例）／会话级 `IpSearcher.open(..., mmdb)` 重载／两者都给 | 全局开关 + 会话自动感知 |
| 2 | GeoIP 内核坐标 | `com.maxmind.geoip2:geoip2`（高层 API）／`com.maxmind.db:maxmind-db`（轻量 reader） | 按是否需 `CityResponse` 高层结构定；倾向 `geoip2` |
| 3 | 境外 ISP | 留空串／引入 MaxMind ISP 库补全 | 留空串（零额外库，符合字段契约） |
| 4 | 版本管理位置 | 进 `aifei-eco-bom`／模块 pom 属性 | 进 BOM，与 `ip2region.version` 同处统一 |

## 七、性能说明

需求方明确「两次查询开销可忽略」——成立，但以 reader 复用为前提：

- GeoIP2 `DatabaseReader` 查询为内存/MMap 查找，微秒级；打开 mmdb 是一次性开销（数十毫秒量级），**不得每次 `search` 新建**。
- ip2region `VECTOR_INDEX` 默认模式约 100µs、固定 512KiB 索引缓存。
- 两者合计远低于一次网络请求开销；但 `IpKit.search(...)` 便捷门面每次「开会话 → 查 → 关」的模式会使 mmdb 反复打开，建议高频场景用 `IpSearcher` 会话复用（与既有 xdb 的用法建议一致）。
