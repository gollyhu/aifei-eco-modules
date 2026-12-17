# Changelog

本文件记录 `aifei-tools` 模块的版本变更，按时间倒序。版本号遵循语义化版本（capability 扩展走 minor 递增、缺陷修复走 patch、破坏性变更走 major）；SNAPSHOT 未定版阶段不适用升位，变更写入当前版本条目。

## [1.0.0-SNAPSHOT] - 2026-11-27

### 概述

新增四个纯 JDK 通用原语子包 `crypto` / `random` / `xml` / `codec`，模块公共类型由 20 增至 **28**（最终九子包），架构门禁由 21 增至 **33**；pom 依赖清单不变，**零新增第三方依赖、零配置键、零 Plugin / SPI、零日志绑定**。既有五子包（ipdb / captcha / qr / mask / kdf）公共面、签名、行为与依赖冻结不变，根包仍精确 0 公共类型。

### 新增四子包（每子包公共类型 N=2）

| 子包 | 公共类型 | 公共原语 | internal |
| --- | --- | --- | --- |
| `crypto` | `CryptoUtil` / `CryptoException` | `sha1Hex` / `sha1Base64` / `hmacSha1` / `hmacSha256` / `constantTimeEquals`（5） | `CryptoErrors` / `Sha1Engine` / `HmacEngine` / `ConstantTimeEngine` |
| `random` | `RandomUtil` / `RandomException` | `randomString(int)` / `token()`（2） | `RandomErrors` / `RandomEngine` |
| `xml` | `XmlUtil` / `XmlException` | `parse(String)` / `escape(String)`（2） | `XmlErrors` / `XmlParser` |
| `codec` | `CodecUtil` / `CodecException` | `gunzip(byte[])`（1） | `CodecErrors` / `GzipEngine` |

- `crypto` 文本编码固定 UTF-8，摘要输出 40 位小写十六进制或标准 Base64，HMAC 按 RFC 2104 `HMAC(K, text)` 顺序传参并输出标准 Base64；`constantTimeEquals` 遇 null 返回 false 不抛异常
- `random` 使用 62 个 ASCII 字母数字字符，`length >= 0`、0 返回空串；`token()` 为 32 字节安全随机源转无填充 Base64URL（43 字符）
- `xml` 在 `XmlParser` 单点完成六项 XXE 硬化，文档类型声明命中即抛异常不展开；`parse` 返回 JDK 保序映射、同名取首；`escape` 只做五实体单次替换；不硬编码协议根节点与字段名
- `codec` 的 `gunzip` 对 null / 空数组原样返回，失败抛 `CodecException` 并保留 cause；不读取配置键、不干涉传输层协商
- 四个新子包互不引用，也不被既有五子包引用；公共层零 JDK 加密类型、零第三方 / 框架字面量；`javax.crypto.*` / `java.security.*` 仅 `crypto/internal` / `random/internal`（及既有 `kdf/internal` / `captcha/internal`）使用
- 全部新增 `.java` 使用仓库统一原创版权头，按公开算法与规范自行重写，不复制来源模块的源码、注释、协议串或字段名

### 依赖口径

- 模块坐标：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT`
- 依赖清单：`ip2region` / `zxing` / `aifei-cache` / `maxmind-db`(optional) + `junit`(test)；`aifei` 经 `aifei-cache` 以 optional 传递引入、本模块源码零引用；四个新子包纯 JDK

### ipdb 双源增强（GeoLite2，2026-12-01）

`ipdb` 子包新增**可选**的 GeoLite2 第二数据源，与既有 ip2region 组成双源归属地查询。`ipdb` 公共类型仍精确 5、既有两个 `search` 签名与默认行为逐字不变；八子包（`captcha` / `qr` / `mask` / `kdf` / `crypto` / `random` / `xml` / `codec`）零改动；架构门禁共 **34** 例（含 `geoipOnlyInIpInternal`）。

- 公共方法：`IpKit.enableGeoIp(String mmdbPath)` / `IpKit.disableGeoIp()`；默认关闭，未调用时行为与仅用 xdb 完全一致
- 新增 internal 类型（非承诺）：`GeoIpState`（全局开关，`volatile` + 无锁幂等）/ `GeoIpState.ReaderFactory` / `GeoIpReader` / `MmdbReader`（全模块唯一引用读取器内核）/ `GeoIpMapper`（五段映射唯一定义点）
- 改造：`IpDeps.requireGeoIp()`（两参 `Class.forName`，缺失收敛为可读 `IpException`）/ `IpErrors` 新增四条消息构造 / `IpSession` 快照开关 + reader 生命周期 + 双源路由 / `IpKit` 方法体转发 / `IpSearcher` javadoc 说明快照语义
- 路由语义：先查 GeoLite2，`isoCode == "CN"` 才二次 ip2region 补充省份 / 城市 / 运营商；`isoCode` 为空串视为非 CN；运营商恒为空串（GeoLite2-City 无该字段）
- 回退语义：库中无该网段（含保留段，`get()` 返回 null）与单条查询 `IOException` 均回退 xdb 单源，结果与关闭开关时一致；依赖缺失、数据文件损坏等系统性故障抛可读 `IpException` 并保留 cause，不静默降级
- 资源语义：reader 随会话创建与释放（每会话 `open` 1 次、`close` 1 次），`close()` 先关 reader 后关 ip2region、各恰好 1 次且幂等；会话在 `open` 时快照开关，`disableGeoIp()` 只影响之后新建的会话
- 依赖：新增 `com.maxmind.db:maxmind-db:2.1.0`（`optional`、零传递依赖、阻断传递、仅 `ipdb/internal` 引用）；版本由 BOM 属性 `maxmind-db.version` 管理；数据文件（GeoLite2-City `.mmdb`）由消费方自备、不打包不联网
- 许可：读取器 `Apache-2.0`、数据 `CC BY-SA 4.0`（遵循 GeoLite2 EULA），**只用免费 GeoLite2、无任何商业授权要求**；署名见 `THIRD_PARTY_NOTICES.md`
- 文档：同步 `README.md`（用法 / 依赖 / 数据与许可口径 / 异常说明）、`AGENTS.md`（依赖表 / 门禁㉞ / 唯一定义点 / 契约红线）、`THIRD_PARTY_NOTICES.md`（读取器与数据两块署名）、`docs/design.md` §13（含实现期参数命名补漏）

### 公共面命名对齐（类型后缀语义，2026-12-01）

按「无状态函数集合用 `XxxUtil`、面向有生命周期或运行期装配对象的有状态门面用 `XxxKit`」统一公共类型后缀，公共类型总数与每子包类型集合不变（`qr` 4 / `mask` 3 / `kdf` 4，九子包共 28）：

- `qr`：`QrKit` → **`QrUtil`**（`encode(String)` / `encode(String, QrOptions)` / `decode(byte[])` / `decode(InputStream)`）——全部 `public static`、结果仅由入参（含 `QrOptions`）决定，无注册表 / 装配依赖，属无状态工具
- `kdf`：`KdfKit` → **`KdfUtil`**（`derive(KdfSpec, byte[])` / `derive(KdfSpec, byte[], byte[])`）——KDF 是纯函数，结果仅由入参（含 `KdfSpec`）决定，属无状态工具
- `mask`：九条具名默认脱敏 `maskPhone` / `maskIdCard` / `maskBankCard` / `maskEmail` / `maskName` / `maskFixedPhone` / `maskPassword` / `maskAddress` / `maskIp` 由 `MaskUtil` 移入 **`MaskKit`**——这些方法读规则注册表、随 `replace` 跟随新实现，结果不由入参单独决定，属有状态门面方法
- `mask`：**`MaskUtil`** 只保留通用按位打码 `mask(String, int, int)` / `mask(String, int, int, char)`——纯入参决定，属无状态工具
- 行为契约不变：九条具名方法仍等价于 `MaskKit.use("规则名").apply(value)`，`replace` 后自动跟随；空值 / 空串口径、异常类型与消息（`mask: ` 由 `MaskErrors` 唯一定义）、`qr: ` / `kdf: ` 消息与守卫逻辑均逐字不变
- 调用方与文档同步：`aifei-tools-demo` 的 `QrDemoService` / `KdfDemoService` / `MaskDemoService`，测试类 `QrUtilTest` / `KdfUtilTest` / `MaskUtilTest` / `MaskKitTest` 与 `PublicApiContractQrTest` / `PublicApiContractKdfTest` / `PublicApiContractMaskTest` / `ArchitectureBoundaryTest` 的公共面期望集合，以及 `README.md` / `AGENTS.md` / `docs/design.md` / `docs/prd.md` / `docs/testing.md`

### 内部命名整理与文档对齐（2026-12-17）

公共类型、公共方法签名与行为契约均不变；仅 internal 整理与文档对齐：

- `captcha/internal/LruCaptchaStore.size()` 降为 `private`（仅本类自用）
- `captcha/internal/TokenGenerator`：`newToken()` → `createToken()`，`newQuestion(CaptchaType)` → `buildQuestion(CaptchaType)`，调用点 `CaptchaKit` 同步
- `captcha/CaptchaKit`：`setTtlSeconds` / `setCapacity` / `setMaxFailures` 形参名规整为 `ttlSeconds` / `capacity` / `maxFailures`（源码级，二进制签名不变）；`enableClusterStore()` 的 javadoc 与 design 注明为单向切换（无关闭入口）
- `ipdb/IpKit` javadoc 注明查询结果随 GeoLite2 全局开关变化；`random/RandomUtil.token()`、`codec/CodecUtil` 的 javadoc 与 `README.md` 文案对齐（随机令牌、codec 仅 gzip 解压不扩面）
- `docs/design.md` §1.1 / §7.1 补术语说明：`ipdb` = IP database、`IpSearcher` 即查询会话（internal 载体 `IpSession`）、`IpRegion.of(...)` 仅作 internal 组装入口

## [1.0.0] - 2026-11-24

### 概述

aifei 生态的极简工具集库模块（SDK，可被应用依赖），定位「几十行就能写完、却每个应用都要抄一遍」的能力收拢到一个 JAR。五个工具按子包隔离、各自独立可用、互不牵连：`captcha` 验证码 / `ipdb` IP 归属地 / `qr` 二维码 / `mask` 脱敏 / `kdf` 密钥派生。

- 坐标：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.tools`；Java 8（class major 52）；根包零公共类型

### 五子包与公共类型（共 20 个，根包零公共类型）

| 子包 | 公共类型（N） | 内核 | 缺失时 |
| --- | --- | --- | --- |
| `ipdb` | `IpSearcher` / `IpKit` / `IpRegion` / `IpException` / `IpQueryMode`（5） | `org.lionsoul:ip2region:3.3.7`（optional） | 首次调用抛可读 `IpException` |
| `captcha` | `Captcha` / `CaptchaKit` / `CaptchaType` / `CaptchaException`（4） | `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT`（optional，仅集群存储） | 单机零依赖；切集群缺 aifei-cache 抛可读 `CaptchaException` |
| `qr` | `QrKit` / `QrOptions` / `QrErrorCorrection` / `QrException`（4） | `com.google.zxing:core:3.5.3`（optional，不引 javase） | 首次调用抛可读 `QrException` |
| `mask` | `MaskUtil` / `MaskKit` / `MaskException`（3） | 无（纯 JDK） | 始终可用 |
| `kdf` | `KdfKit` / `KdfSpec` / `KdfHash` / `KdfException`（4） | 无（纯 JDK `javax.crypto` / `java.security`） | 始终可用 |

### kdf 子包（纯 JDK 零第三方实现）

- 三算法：HKDF（RFC 5869 extract+expand）、PBKDF2（RFC 8018 §5.2）、HMAC 派生原语（RFC 4231）
- 两档哈希：SHA-256 / SHA-512（`KdfHash` 枚举）
- internal 4 类型：`KdfErrors`（`kdf: ` 消息唯一定义点）/ `HkdfEngine` / `Pbkdf2Engine` / `HmacEngine`
- `javax.crypto.*` / `java.security.*` import 仅 `kdf/internal/`，公共签名零 JDK 加密类型
- HMAC 方案①（`KdfKit.derive` 两重载 + data 第三入参）：`derive(spec, ikm)` 与 `derive(spec, ikm, data)`；HMAC 派生原语为 `HMAC(ikm, ikm)`（自 HMAC，输出 HashLen 字节，spec.keyLen 仅校验合法性、不影响输出长度）

### 依赖清单

`aifei`(provided) + `ip2region`/`aifei-cache`/`zxing`(optional) + `junit`(test)；kdf 纯 JDK，不新增任何第三方依赖。零日志绑定、零 DB、零 Web 面、无 Plugin、无配置键、无 SPI。
