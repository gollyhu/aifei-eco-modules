# aifei-tools 开发约束

`aifei-tools` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（§3 签名、§6 门禁、§7 契约、§13 ipdb 双源）、`docs/testing.md`。

## 专属硬约束

- **依赖（不可推翻）**：pom 只允许六项——`cn.aifei:aifei`（未直接声明，由 `aifei-cache` optional 传递，源码零引用）、`org.lionsoul:ip2region:3.3.7`（optional）、`com.maxmind.db:maxmind-db:2.1.0`（optional）、`io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT`（optional）、`com.google.zxing:core:3.5.3`（optional）、`junit:junit:4.13.2`（test）。不得新增其它第三方依赖（含 `com.maxmind.geoip2`），不得引入任何日志绑定；版本属性在根 BOM。ip2region 锁 3.3.7、maxmind-db 锁 2.1.0（3.0.0 起 major 55）、zxing 不引 javase。
- **公共面**：根包 `cn.hg.aifei.tools` 精确 0 公共类型（不创建 `package-info.java`）；九子包共精确 28 个公共类型，不得增删改名——

| 子包 | 公共类型 |
| --- | --- |
| `ipdb` | `IpSearcher` / `IpKit` / `IpRegion` / `IpException` / `IpQueryMode` |
| `captcha` | `Captcha` / `CaptchaKit` / `CaptchaType` / `CaptchaException` |
| `qr` | `QrUtil` / `QrOptions` / `QrErrorCorrection` / `QrException` |
| `mask` | `MaskUtil` / `MaskKit` / `MaskException` |
| `kdf` | `KdfUtil` / `KdfSpec` / `KdfHash` / `KdfException` |
| `crypto` | `CryptoUtil` / `CryptoException` |
| `random` | `RandomUtil` / `RandomException` |
| `xml` | `XmlUtil` / `XmlException` |
| `codec` | `CodecUtil` / `CodecException` |

- 公共方法级例外两处（冻结）：`IpRegion.of(String,String,String,String,String)`（供 `ipdb.internal` 构造，五段字段永不为 null）；`IpKit.enableGeoIp(String)` / `IpKit.disableGeoIp()`（只转发 `ipdb.internal.GeoIpState`，方法体零消息字面量）。
- 公共签名零第三方、零框架类型（只含 JDK + 本模块类型）；无 Plugin、无配置键、无 SPI、无 `aifei` 接入包、零 `cn.aifei.*`、零日志绑定、零 DB、零 Web 面；`internal` 为非承诺 API。
- **包边界**：`org.lionsoul.*` / `com.maxmind.*` 只在 `ipdb/internal/`；`cn.hg.aifei.cache.*` 只在 `captcha/internal/`；`com.google.zxing.*` 只在 `qr/internal/`；`javax.crypto.*` / `java.security.*` 只在 `kdf/internal/`、`captcha/internal/`、`crypto/internal/`、`random/internal/`；`javax.xml.parsers.*` / `org.w3c.dom.*` 只在 `xml/internal/`；`java.util.zip.*` 只在 `codec/internal/`。工具之间零互引、无跨工具抽象层。
- **规则落点**：`Class.forName` 仅 `IpDeps` / `CaptchaDeps`；九组异常消息前缀只允许在对应 `*Errors`（`ip: ` / `captcha: ` / `qr: ` / `mask: ` / `kdf: ` / `crypto: ` / `random: ` / `xml: ` / `codec: `）；region 五段解析与 `"0"` / `Reserved`→空串只在 `RegionParser`；无 `ServiceLoader` / `META-INF/services`。
- **命名**：无状态工具 `XxxUtil`（全 static，结果只由入参决定）；有状态门面 `XxxKit`；值对象 / 会话用名词；`internal` 用 `Deps/Errors/Session/Parser/Store/Generator/Manager/Codec/Registry`。

## 门禁（`ArchitectureBoundaryTest`，不得删改放宽）

- 逐子包公共面精确断言（文件数 + 类型集合相等，防同名替换）；根包精确 0 文件。
- 边界断言：上述六类 import 的允许包范围（按包级允许，不写死单文件名）。
- `noFrameworkReference`（全模块禁 `import cn.aifei.`）、`noWebSqlOrLogBinding`（禁 `io.undertow.` / `java.sql.` / `org.slf4j.`，pom 不声明日志绑定）、`noServiceProvider`、`java8Compatibility`（Java 8 基线见根 `AGENTS.md`）。
- 九组消息前缀断言；`regionParsingOnlyInParser`；`classForNameOnlyInDeps`。
- 公共签名零第三方断言（`ipdb` / `captcha` / `qr` / `mask` 及 `kdf` / `crypto` / `random` / `xml` / `codec` 公共层零 JDK 加密、第三方与框架字面量，并禁各自专属字段名）。
- `testSourcesOfflineOnly`：测试源 URL host 仅 `127.0.0.1` / `localhost`（`IpSampleData` base64 常量允许）。
- 新增例外须先改 `docs/design.md` 再改断言并登记；必须在 `aifei-tools/` 根目录执行。构建期另需 `javap` 抽查 class major=52，`mvn dependency:tree` 符合依赖清单（maxmind-db 下无子节点，无 httpclient / jackson / commons-*）。

## 唯一定义点（实现类不得复制）

| 归属 | 唯一定义点（规则） |
| --- | --- |
| `ipdb` | `IpDeps`（`requireIp2Region` / `requireGeoIp`，唯一 `Class.forName` 点之一）；`IpErrors`（全部 `ip: ` 消息）；`GeoIpState`（GeoLite2 全局开关，唯一 `volatile` 路径，内嵌 `ReaderFactory`）；`MmdbReader`（全模块唯一 `com.maxmind.` 引用，IP 解析复用内核 `Util.parseIP`）；`GeoIpMapper`（en → zh-CN → 空串、`isp` 恒空、只认 `country`）；`RegionParser`；`IpSession`（Config 构建 / create / `close()` 幂等） |
| `captcha` | `CaptchaDeps`（aifei-cache 探测，唯一 `Class.forName` 点之一）；`CaptchaErrors`；`TokenGenerator`；`CaptchaStore`（save/consume/fail/remove 三态 + 两个实现） |
| `qr` | `QrDeps`（方法内延迟解析 + catch `NoClassDefFoundError` / `LinkageError`，禁 `Class.forName`）；`QrErrors`；`ImageCodec`（`BitMatrix`↔PNG 与空串哨兵） |
| `mask` | `MaskManager`（唯一 `ConcurrentHashMap`）；`MaskErrors`；`DefaultMasks`（9 默认规则初始注册，不可删） |
| `kdf` | `KdfErrors`；`HkdfEngine`（RFC 5869）；`Pbkdf2Engine`（RFC 8018 §5.2 手动 HMAC PRF 循环）；`HmacEngine`（RFC 4231） |
| `crypto` | `CryptoErrors`；`Sha1Engine`；`HmacEngine`；`ConstantTimeEngine` |
| `random` | `RandomErrors`；`RandomEngine`（安全随机取样与 Base64URL 令牌） |
| `xml` | `XmlErrors`；`XmlParser`（DOM 解析与六项 XXE 硬化） |
| `codec` | `CodecErrors`；`GzipEngine` |

## 行为契约红线（`docs/design.md` §7 定档）

- **ip**：默认 `VECTOR_INDEX`；三模式映射内核 NoCache / VIndexCache / FullCache，同 IP 同 xdb 结果一致；并发 = 实例独占 + 内核 `SearcherPool`（不裸用 `xdb.Searcher`、不自建 `ThreadLocal`）；`IpRegion` 五段永不为 null，`"0"` / `Reserved`→空串，查不到返回全空串对象；`close()` 幂等、关闭后查询抛 `IpException`。**GeoLite2**：默认关闭，`enableGeoIp` / `disableGeoIp` 幂等且只影响之后新建会话（`open` 时快照）；开关打开后先走 GeoLite2，`isoCode == "CN"` 才二次 ip2region，`isoCode` 空串视为非 CN；记录缺失与单条 `IOException` 回退单源，依赖缺失 / 坏库抛 `IpException`；`close()` 先关读取器再关 ip2region 各 1 次。`IpRegion.of` 只把 null 归一空串，空白串原样保留。
- **captcha**：`verify` 一次性消费（成功即删、失败计数、超限失效，业务失败返回 `false`）；默认 TTL=120s / capacity=10000 / maxFailures=5；默认进程内 LRU，集群走 optional aifei-cache；token = `SecureRandom` 32 字节 Base64URL 无填充。
- **qr**：`encode` / `decode` 保留；null / 空 `byte[]` 抛 `QrException`；空串可往返（`\uE000` 哨兵，单字符往返归一为空串属已知限制）；`decode(InputStream)` 不关闭调用方流；`QrOptions` 冻结为 size / margin / EC 三项。
- **mask**：`MaskUtil` 纯入参决定；`MaskKit` 九条具名方法读注册表（`maskXxx(x) ≡ use("xxx").apply(x)`，`replace` 后跟随）；null → null、空串 → 空串；`keepLeft` / `keepRight` 负数抛 `MaskException`；`maskIp` 含 `.` 按 `.` 分段、含 `:` 视为 IPv6 且 `::` 先展开 8 段再打码，无分隔符保留首字符 + 等长 `*`；内容文本非法不抛 `MaskException`。
- **kdf**：`KdfUtil.derive(spec, ikm)` 按 `algorithm` 分派；合法值 {HKDF, PBKDF2, HMAC} 在 `KdfSpec` 工厂校验；`KdfSpec` 三静态工厂是唯一入口、不可变（salt / info 防御性拷贝）；HKDF salt 可空、PBKDF2 salt 不可空且 iterations > 0、HMAC 输出恒 HashLen；公共签名零 JDK 加密类型。
- **crypto**：文本编码 UTF-8；SHA-1 输出 40 位小写 hex 或标准 Base64；HMAC 按 RFC 2104 参数顺序（key 在前）；`expected` / `actual` 任一为 null 时比较返回 `false` 不抛。
- **random**：`randomString(length)` 字符集固定 62 个 ASCII 字母数字，`length >= 0`、负数抛 `RandomException`；`token()` = 32 字节安全随机转无填充 Base64URL（43 字符）；不与 captcha 互引。
- **xml**：`parse` 返回 JDK 保序映射、只取根节点直接子元素、同名取首；六项 XXE 硬化在 `XmlParser` 单点；`escape` 只做五实体单次替换；不硬编码协议根节点。
- **codec**：`gunzip(null)` 返回 null、`gunzip(空数组)` 返回该数组；解压失败抛 `CodecException` 保留 cause。

## 测试纪律

- 全部零联网；不提交 xdb 二进制——内嵌 base64 最小样本（`support/IpSampleData.java`）解码到 `target/`。
- 断言消息照抄 `docs/design.md` §7.2 与 `*Errors` 逐字措辞，不得用常量拼期望值；新增失败路径须同时落 `*Errors`、design §7.2 表、测试逐字断言三处。

## 扩展新工具（追加子包，不得放开既有契约）

1. 新增子包 `cn.hg.aifei.tools.<工具>`，公共类型在子包直接子级、实现落 `<子包>/internal/`；根包仍精确 0 类型。
2. 门禁**纯追加**：追加公共面精确集合断言、新内核 import 边界断言、消息前缀与公共签名零第三方扩充；既有断言不删改、不放宽。
3. 不改既有 28 类型与签名；公共签名只含 JDK + 本模块类型、无 `throws`、javadoc 写全；后缀沿用 `Util` / `Kit`，不另立 `Helper` / `Support` / `Tool`。
4. 先更新 `docs/design.md` 过设计决策，再落地新子包与门禁断言。
5. 新内核一律 `optional`、阻断传递、缺失首次调用抛可读模块异常；不做跨工具抽象、公共基类或 `common/` 层。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [依赖与门禁](docs/design.md#6-依赖与门禁)、[optional 依赖与消费方声明](docs/design.md#124-optional-依赖与消费方声明)、[7 门禁扩充（ArchitectureBounda…](docs/design.md#117-门禁扩充architectureboundarytest21--33-例)、[12 门禁扩充（ArchitectureBound…](docs/testing.md#312-门禁扩充architectureboundarytest34-例) |
| 改行为契约、异常语义或核心流程 | [跨文件约定 + 异常语义 + 测试样本](docs/design.md#7-跨文件约定--异常语义--测试样本)、[调用流程（Mermaid）](docs/design.md#4-调用流程mermaid)、[异常语义表（唯一措辞来源 Errors）](docs/design.md#72-异常语义表唯一措辞来源-errors) |
| 改唯一定义点或跨文件规则 | [跨文件约定 + 异常语义 + 测试样本](docs/design.md#7-跨文件约定--异常语义--测试样本)、[跨文件约定](docs/design.md#119-跨文件约定) |
| 改测试、用例或验证命令 | [用例清单（按子包）](docs/testing.md#3-用例清单按子包)、[运行方式](docs/testing.md#63-运行方式)、[1 架构门禁 ArchitectureBounda…](docs/testing.md#31-架构门禁-architectureboundarytest34-例)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [参考](README.md#7-参考)、[注意事项与技术难点](README.md#6-注意事项与技术难点)、[分钟快速开始](README.md#2-5-分钟快速开始) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-tools/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn dependency:tree`（核对依赖清单）；`javap -verbose` 抽查主 class major = 52。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 根包零公共类型，工具只落各自子包；不得新增跨工具抽象、公共基类或共享状态。
- 公共签名零第三方 / 零框架类型；第三方仅限已登记 `optional` 内核，不得新增必选依赖、日志绑定、DB 或 Web 面。
- 规则与默认值单点定义；不预置空壳、占位类或跨工具「通用方案」；新工具按同构范式实现。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
