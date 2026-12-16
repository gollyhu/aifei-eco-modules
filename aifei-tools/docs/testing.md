# aifei-tools 测试文档

> 版本：1.0.0 ｜ 关联：`docs/design.md`（设计依据）、`README.md`（使用说明）
> 本文给出用例清单与运行结果。
> 本模块为库模块，无 Plugin / 门面装配 / Web 面，测试全部在模块内完成，0 failure / 0 error 为准入线（根 `AGENTS.md`）。

## 1. 测试方式

| 方式 | 做法 |
| --- | --- | --- |
| **全离线** | 测试源无任何外部 URL（门禁⑭断言 host 仅 `127.0.0.1` / `localhost`）；无联网 IP 查询、无外部服务 |
| **xdb 样本内嵌** | 最小 v4/v6 xdb 以 gzip + base64 常量固化在 `support/IpSampleData.java`（源码零二进制）；首次取用解码到 `target/`，不入库 |
| **依赖缺失隔离实测** | 用 `support/HiddenClassClassLoader` 隐藏内核包前缀，反射调用 `*Deps` 探测方法，断言抛可读模块异常 |
| **集群存储内存 Mock** | `CaptchaStoreTest` 用动态代理实现 `Cache` / `CounterFactory`，值存内存 `ConcurrentHashMap`，注册进 `CacheManager` |

样本内容（真实 ip2region 3.3.7 的 xdb 结构 3.0 一次性生成后固化）：境内 IPv4 中文五段、境外 IPv4 英文五段、Reserved 保留段、含 `"0"` 哨兵段、IPv6 中文段、IPv6 保留段、未收录 IP。三模式一致性用同一份样本、同一 IP 逐字比对。

## 2. 用例构成与结果

实测口径来自 `mvn clean verify` 的 surefire 报告（`EXIT=0`、`BUILD SUCCESS`），全量 **269** 例（门禁 34 + 功能 235；其中 `GeoIpIntegrationTest` 2 例默认 skipped，实跑 267 例）。

| 分组 | 测试类 | 用例数 |
| --- | --- | --- |
| 架构门禁 | `ArchitectureBoundaryTest` | 34 |
| ipdb | `IpSearcherTest` 15 / `IpRegionTest` 8 / `IpKitTest` 3 / `PublicApiContractIpTest` 9 / `GeoIpSwitchTest` 13 / `GeoIpDualSourceTest` 17 / `GeoIpIntegrationTest` 2（默认 skipped） | 67 |
| captcha | `CaptchaKitTest` 10 / `CaptchaStoreTest` 7 / `PublicApiContractCaptchaTest` 8 | 25 |
| qr | `QrUtilTest` 11 / `PublicApiContractQrTest` 8 | 19 |
| mask | `MaskUtilTest` 4 / `MaskKitTest` 17 / `PublicApiContractMaskTest` 7 | 28 |
| kdf | `HkdfTest` 6 / `Pbkdf2Test` 6 / `HmacTest` 10 / `KdfUtilTest` 20 / `PublicApiContractKdfTest` 9 | 51 |
| crypto | `CryptoTest` 10 / `PublicApiContractCryptoTest` 4 | 14 |
| random | `RandomUtilTest` 4 / `PublicApiContractRandomTest` 4 | 8 |
| xml | `XmlUtilTest` 8 / `PublicApiContractXmlTest` 4 | 12 |
| codec | `CodecUtilTest` 4 / `PublicApiContractCodecTest` 4 | 8 |
| 合规 | `SourceReuseComplianceTest` 3 | 3 |
| **合计** | 门禁 34 + 功能 235（含集成 2 例默认 skipped） | **269** |

**结果：`Tests run: 269, Failures: 0, Errors: 0, Skipped: 2`。** `target/aifei-tools-1.0.0.jar` 产出，主 JAR class major 52（门禁⑨ + 各 `PublicApiContract*Test.mainClasses_majorVersionIsJava8` 双重断言）。

> 数字口径：用例总数 **269（门禁 34 + 功能 235）**，其中 kdf 子包 51 例、ipdb 双源 32 例（2 例默认 skipped）。数字以磁盘源码 `@Test` 与 surefire 报告为准；除集成用例的显式开关外无任何跳过。

## 3. 用例清单（按子包）

### 3.1 架构门禁 `ArchitectureBoundaryTest`（34 例）

对应 §6.2 定档的 21 条，原 17 例断言逐字保留，kdf 追加 ⑱⑲⑳⑳′ 四例：

| # | 方法 | 判定口径 |
| --- | --- | --- |
| ① | `rootPackageEmpty` | 根包直接 `.java` 精确 0 |
| ② | `ipPublicSurfaceExact` | `ipdb/` 公共类型精确 5 且集合相等 |
| ③ | `captchaPublicSurfaceExact` | `captcha/` 精确 4 且集合相等 |
| ④ | `ip2regionOnlyInIpInternal` | `import org.lionsoul.` 仅 `ipdb/internal/` |
| ⑤ | `cacheOnlyInCaptchaInternal` | `import cn.hg.aifei.cache.` 仅 `captcha/internal/` |
| ⑥ | `noFrameworkReference` | 全模块禁 `import cn.aifei.` |
| ⑦ | `noWebSqlOrLogBinding` | 禁 undertow / `java.sql` / slf4j，pom 无日志绑定 |
| ⑧ | `publicSignaturesNoThirdParty` | 五子包公共层源码无第三方 / 框架类型字面量（kdf 扩充覆盖扫描） |
| ⑨ | `java8Compatibility` | 禁 `var` / `record` / `List.of` / text block 等 Java 8+ 语法 API |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 仅 `*Deps` 两个文件 |
| ⑪ | `errorMessagesOnlyInErrors` | 五类消息前缀（ip/captcha/qr/mask/kdf）仅 `*Errors` 定义（kdf 扩充覆盖） |
| ⑫ | `regionParsingOnlyInParser` | region 分隔符与 `"0"` / `"Reserved"` 归空串唯一实现在 `RegionParser` |
| ⑬ | `noServiceProvider` | 禁 `ServiceLoader` / `META-INF/services` |
| ⑭ | `testSourcesOfflineOnly` | 测试源 URL host 仅回环地址，base64 常量允许 |
| ⑮ | `qrPublicSurfaceExact` | `qr/` 精确 4 且集合相等 |
| ⑯ | `zxingOnlyInQrInternal` | `import com.google.zxing.` 仅 `qr/internal/` |
| ⑰ | `maskPublicSurfaceExact` | `mask/` 精确 3 且集合相等 |
| ⑱ | `kdfPublicSurfaceExact` | `kdf/` 精确 4 且集合相等 = {KdfUtil,KdfSpec,KdfHash,KdfException} |
| ⑲ | `cryptoOnlyInKdfInternal` | `import javax.crypto.` 仅 `kdf/internal/`；`import java.security.` 仅 `kdf/internal/` 与 `captcha/internal/`（既有 SecureRandom 保留） |
| ⑳ | `kdfPrefixOnlyInErrors` | `kdf: ` 前缀仅 `KdfErrors.java` |
| ⑳′ | `publicSignaturesNoThirdPartyKdf` | kdf 公共层零 JDK 加密类型 / 零第三方字面量 |

### 3.2 ipdb（35 例）

对应 §9「三模式一致 / 双库命中 / 未知段语义 / 异常 / 并发 / 生命周期」验收要点：

- **`IpSearcherTest`（15）**：三模式 FILE_ONLY / VECTOR_INDEX / CONTENT 对同 IP 同 xdb 结果逐字一致；两参 `open` 默认等于 VECTOR_INDEX；境内 IPv4 中文五段 + 境外 IPv4 英文五段命中；保留段与 `"0"` 哨兵归一；IPv6 中文段与保留段；未收录 IP 全空；`close()` 连续三次幂等；关闭后 `search` 抛 `ip: session is closed`；双路径 null / mode null / ip null / 非法 IP（保留 cause）/ xdb 不可读（含路径）均抛可读 `IpException`；隐藏 `org.lionsoul.` 后首次调用抛带坐标的 `IpException`；8 线程 80 次并发查询无串扰。
- **`IpRegionTest`（8）**：五段逐字段映射；`"0"` / `"Reserved"` → 空串；部分 `"0"` 混合字段；null / 空 raw 返回非 null 全空对象；短段缺字段补空；`IpRegion.of` 工厂全 null → 五字段全空、正常值保留。
- **`IpKitTest`（3）**：便捷门面两参 / 四参重载默认走 VECTOR_INDEX，与会话直查一致。
- **`PublicApiContractIpTest`（9）**：`IpSearcher` / `IpKit` / `IpRegion` / `IpException` / `IpQueryMode` 类型 final 且形态正确、逐字签名（含 `IpRegion.of` 工厂与 5 getter）、枚举常量精确、异常仅两个公共构造、公共方法无 `throws`、公共签名零第三方类型、class major 52。

**权威口径（§8-E1 / §7.2，QA 固定断言）**：`IpRegion.of` 五参 null → 五字段均为 `""`；**空白串属合法内容、原样保留，不 trim、不归一**（`" "` / `"\t"` 逐字保留）。region raw 的 `"0"` / `"Reserved"` → 空串；查不到返回五字段全空的非 null 对象。

### 3.3 captcha（25 例）

对应 §9「一次性消费 / TTL / 错误次数 / token 安全 / 单机与集群」验收要点：

- **`CaptchaKitTest`（10）**：生成 → 校验成功 → 同 token 二次失败（一次性消费）；算式型题目答案正确；答错只计数不消费；TTL 到期失效；超错误次数后即使用正确答案也失败；null 输入返回 false；token 唯一且不可从图片字节反推；`generate(null)` 抛可读异常；ttl / capacity / maxFailures 非正数抛 `captcha: ... must be positive`；缺 `aifei-cache` 时 `enableClusterStore()` 抛带坐标的 `CaptchaException`。
- **`CaptchaStoreTest`（7）**：LRU 容量淘汰（访问刷新最近使用）、TTL 过期视为未命中并删除、三态（成功删 / 失败只计数 / 超限删）；`CaptchaStore` 默认 `remove` 空实现使最小桩可编译；Cluster 存储经内存 Mock 覆盖 save/consume/remove 往返、TTL 过期、三态。
- **`PublicApiContractCaptchaTest`（8）**：`Captcha` / `CaptchaKit` / `CaptchaType` / `CaptchaException` 类型 final、逐字签名、枚举常量 CHAR/ARITHMETIC 精确、异常仅两公共构造、公共方法无 `throws`、零第三方类型、class major 52。

### 3.4 qr（19 例）

对应 §9「闭环 / 四档 EC 与 options / 中文 UTF-8 / 流不关闭 / 缺失异常 / 公共面」验收要点：

- **`QrUtilTest`（11）**：ASCII 与中文 UTF-8 encode→decode 往返；空串 `""` 出图并还原为空串；四档纠错 L/M/Q/H 全部往返；`size` / `margin` 生效（150 vs 400 像素，字节不同且均可还原）；`decode(InputStream)` 不关闭调用方流；`encode(null)`、`decode(null)`、`decode(空 byte[])`、`decode((InputStream)null)` 抛措辞精确的可读 `QrException`；`QrOptions.of(...,null)` 与 `encode(...,null)` 抛可读异常；非法图片 decode 抛 `QrException` 且保留 cause；隐藏 `com.google.zxing.` 后首次调用抛带坐标的 `QrException`。
- **`PublicApiContractQrTest`（8）**：`QrUtil` / `QrOptions` / `QrErrorCorrection` / `QrException` 类型 final、逐字签名、`defaults()` = 300/4/M、枚举常量 L/M/Q/H 精确、异常仅两公共构造、公共方法无 `throws`、零第三方类型、class major 52。

**权威口径（§8-C2）**：空串 `""` 是合法内容、encode→decode 正常往返；实现用私有区哨兵 U+E000 达成——**「文本恰好是单个 U+E000 字符的往返」属已知边界，设计未覆盖、不列入验收，QA 不对此落断言**（测试清单无该用例，符合定档）。null / 空输入抛可读 `QrException`；decode 失败抛异常保留 cause、不返回 null（§8-C1/C3）。

### 3.5 mask（28 例）

对应 §9「通用 mask / 9 默认规则 / 三态 / replace 跟随 / 公共面」验收要点：

- **`MaskUtilTest`（4）**：通用 mask 保留左/右位与自定义掩码字符（保留合计超长度时原样）；通用口径 value null→null、空串→空串（含自定义掩码字符重载）；负数保留位抛 `mask: keepLeft and keepRight must not be negative`。
- **`MaskKitTest`（17）**：`register` 已存在抛、`replace` 不存在抛、`use` 未注册抛、name/fn 为 null 抛；默认规则初始在册、不可删；九条具名默认脱敏统一口径（value null→null、空串→空串）；9 默认规则全部示例值（phone/idCard/bankCard/email/name/fixedPhone/password/address/ip）；`maskFixedPhone` 无 `-` 退化为前 4 后 4；`maskPassword` 恒定 6 星不随长度变化；`maskAddress` 短值全打码；`maskIp` IPv4 与 IPv6 压缩式；IPv6 压缩式与展开式等价且 7 个 `*`；畸形文本健壮退化不抛异常；§8-D14 权威向量逐字断言（三写法逐字断言为 `2001:*:*:*:*:*:*:*`）；`replace` 后 `MaskKit.maskXxx` 跟随新规则（`maskXxx(x) ≡ use("xxx").apply(x)` 冻结契约）。
- **`PublicApiContractMaskTest`（7）**：`MaskUtil` / `MaskKit` / `MaskException` 类型 final、逐字签名（`MaskUtil` 两个通用 mask 重载；`MaskKit` register/replace/use + 9 个具名脱敏方法）、异常仅两公共构造、公共方法无 `throws`、零第三方类型、class major 52。

**权威口径（§8-D14，实测向量，QA 固定断言）**：`maskIp` 保留首段、其余每段一个 `*`；IPv4 `192.168.2.1` → `192.*.*.*`；IPv6 压缩式 `2001:db8:85a3::8a2e:370:7334` 与逐段补全式 `2001:0db8:85a3:0000:0000:8a2e:0370:7334` 与展开式 `2001:db8:85a3:0:0:8a2e:370:7334` **三者结果一致**，均 → `2001:*:*:*:*:*:*:*`（**7 个 `*`**，`::` 先展开为完整 8 段再打码）；畸形输入（`::` / `:::` / `:a::b` / 超 9 段 / 非法字符 / `garbage` / `a.b.c`）健壮不抛异常，无分隔符特征者退化为保留首字符 + 其余等长 `*`。文本内容非法一律不抛异常，`MaskException` 仅用于规则注册与负数保留位（§8-D13）。

### 3.6 kdf（51 例）

对应 §9「HKDF/PBKDF2/HMAC 三算法对标 RFC 测试向量 + 三算法分派 + 参数非法 + 公共面」验收要点：

- **`HkdfTest`（6）**：RFC 5869 附录 A 测试向量——SHA-256 档照抄 Case 1（IKM=0x0b*22, salt=0..12, info=0xf0..0xf9, L=42）与 Case 2（salt/info 空）的 OKM 逐字比对；SHA-512 档输入同 Case 1/2、OKM 为按 RFC 5869 算法用 HmacSHA512 独立计算的参考值（RFC 5869 附录 A 无 SHA-512 向量，F9-b 硬编码常量）；HKDF keyLen 超 RFC5869 上限（255×HashLen=8160）抛 `kdf: keyLen 8161 exceeds RFC5869 maximum 8160 for SHA256`；keyLen 恰为 HashLen 倍数边界。
- **`Pbkdf2Test`（6）**：RFC 7914 §B.1 两组 SHA-256 官方向量（passwd/salt/1/64、Password/NaCl/80000/64）逐字比对；SHA-512 档输入同第一组、OKM 为按 RFC 8018 §5.2 用 HmacSHA512 独立计算的参考值；任意 keyLen 输出（跨块 50、整块 64、SHA-512 100）；不同迭代次数输出必然不同；null ikm 抛 `kdf: input key material must not be null`。
- **`HmacTest`（10）**：RFC 4231 标准向量验证 JDK `Mac` 实现正确（TC2/TC3/TC6 三组，间接证明 HmacEngine 依赖的 Mac 正确）；HmacEngine 输出 = `HMAC(ikm, ikm)` 与 JDK Mac 独立计算逐字一致（SHA-256/SHA-512 两档，F9-b 硬编码常量）；HMAC 原始输出 HashLen 字节、spec.keyLen 不影响输出长度。
- **`KdfUtilTest`（20）**：三算法分派（HKDF/PBKDF2/HMAC 各档 keyLen 正确，含 HMAC 三参重载 data=message 路径、keyLen 截断与扩展）；参数非法路径全覆盖——null spec / null ikm / HKDF keyLen≤0 / PBKDF2 salt null / iterations≤0 / keyLen≤0 / HMAC keyLen≤0 / 三工厂 hash null（断言 `kdf: hash must not be null`）；HKDF 任意 keyLen 输出（1/100/500）。
- **`PublicApiContractKdfTest`（9）**：`KdfUtil` / `KdfSpec` / `KdfHash` / `KdfException` 类型 final、逐字签名（KdfSpec 三静态工厂 + 6 getter、KdfHash SHA256/SHA512 常量）、异常仅两公共构造、公共方法无 `throws`、签名零第三方类型、KdfSpec 不可变（salt/info 防御性拷贝、getter 返回副本）、class major 52。

**权威口径（design §7）**：当前 JDK（实测 JDK 19 SunJCE）`PBKDF2WithHmacSHA256` / `PBKDF2WithHmacSHA512` / `HmacSHA256` / `HmacSHA512` **四算法名全部可用**。但 SunJCE 的 `SecretKeyFactory.generateSecret(PBEKeySpec).getEncoded()` 返回的 key 长度由 PBE cipher 约束决定（默认 8 字节），不等于 `PBEKeySpec` 请求的 keyLen，无法满足"任意 keyLen 输出"契约；故 `Pbkdf2Engine` 改用手动 HMAC PRF 循环实现 RFC 8018 §5.2（纯 JDK、零第三方，实现手法见 design §7）。

## 4. 运行方法

模块单独构建、测试时在**模块目录**执行（门禁测试依赖相对路径 `src/main/java`）；仓库根 pom 兼作聚合器与 BOM，先 `mvn -N install` 安装根 BOM 后可在根执行全量 reactor：

```bash
cd aifei-tools
mvn clean verify                                  # 全部 269 例（集成 2 例默认 skipped），0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest           # 仅门禁 34 例
mvn test -Dtest=IpSearcherTest                     # 仅 ip 会话功能 15 例
mvn test -Dtest="GeoIpSwitchTest,GeoIpDualSourceTest"  # ipdb 双源桩用例 30 例（默认跑）
mvn test -Dtest="cn.hg.aifei.tools.qr.*"           # 仅 qr 子包
mvn test -Dtest="HkdfTest,Pbkdf2Test,HmacTest,KdfUtilTest,PublicApiContractKdfTest"  # 仅 kdf 子包 51 例
mvn dependency:tree                               # 依赖口径核对（kdf 无新增第三方）
```

- **默认无需任何开关**：ip 测试走内嵌 xdb 样本（解码到 `target/`），不依赖外部数据文件与网络；GeoLite2 侧默认由桩覆盖分支；captcha 集群用内存 Mock，不连 Redis。设计 §8-A1 提及的「默认关闭的 xdb 集成测试退化方案」**未启用**（因 maker 一次性生成样本已成功固化，无需外部 xdb）。唯一的存在性开关为 `-Dgeoip.integration=true` + `-Dgeoip.mmdb=<path>`（真实 GeoLite2 数据端到端用例，默认关闭；未提供数据文件时不执行，提供了却读不了则失败），详见 §6.3。
- surefire `workingDirectory=${project.basedir}`，保证门禁相对路径稳定。
- 构建期断言（门禁外）：主 JAR 全 class major 52；`dependency:tree` 仅 §6.1 清单（含 zxing core、无 javase / jcommander / jai-imageio）。

## 5. 结果台账（AC ↔ 用例 ↔ 结果）

| 验收主题（§9） | 落点用例 | 结果 |
| --- | --- | --- |
| 生成→校验→二次失败、TTL、超限、token 不可反推、单机/集群 | `CaptchaKitTest` / `CaptchaStoreTest` | PASS |
| 三模式一致、双库命中、境内中文境外英文、`"0"`/保留段语义、未命中全空 | `IpSearcherTest` / `IpRegionTest` / `IpKitTest` | PASS |
| 非法参数 / xdb 不可读 / 依赖缺失 / 关闭后查询 → 可读 `IpException` | `IpSearcherTest.dependencyMissing_readableException` 等 | PASS |
| 并发无串扰、`close()` 幂等 | `IpSearcherTest.concurrent_noCrosstalk` / `close_idempotent` | PASS |
| 二维码闭环、四档 EC、中文 UTF-8、流不关闭、空串往返、依赖缺失 | `QrUtilTest` | PASS |
| 通用 mask 打码与 null/空串口径 | `MaskUtilTest` | PASS |
| 9 条具名默认脱敏（座机/密码/地址/IP 新规则、IPv6 7 星与畸形健壮）、三态异常、默认规则在册不可删、replace 跟随 | `MaskKitTest` | PASS |
| 公共面形态 / 签名逐字一致 / 零第三方 / class major 52 | 五 `PublicApiContract*Test` | PASS |
| 根包零类型 + 各子包精确 N、依赖边界、Java8、离线 | `ArchitectureBoundaryTest`（34） | PASS |
| kdf HKDF/PBKDF2/HMAC 对标 RFC 测试向量逐字比对、三算法分派、参数非法、任意 keyLen | `HkdfTest` / `Pbkdf2Test` / `HmacTest` / `KdfUtilTest` | PASS |
| ipdb 双源：开关默认关闭 / fail-fast / 快照语义 / 五段映射 / CN 与非 CN 路由 / 回退四类 / 资源释放（P0-01～P0-12 映射见 §6.4） | `GeoIpSwitchTest` / `GeoIpDualSourceTest` / `GeoIpIntegrationTest`（默认 skipped） | PASS |

> 全部 269 例 0 failure / 0 error（集成 2 例默认 skipped，见 §6）；门禁断言不得放宽；冻结契约的判定规则与异常消息变更须先更新断言（根 `AGENTS.md`）。

## 3.7 crypto（14 例）

对应 `docs/design.md` §11.3.1 / §11.10，验证五个原语的向量一致性、null/空串语义与公共面。全部测试零联网，向量以 JDK 独立参考实现 + 公开 RFC 向量表达，**不复制来源模块源码 / 协议串 / 字段名**。

- **`CryptoTest`（10）**：
  1. `sha1Hex_knownVector`：`"abc"` → `a9993e364706816aba3e25717850c26c9cd0d89d`（40 位小写十六进制），与 `Sha1Util.sha1` 同口径。
  2. `sha1Hex_matchesJdkReference`：多组 ASCII / UTF-8 中文入参，断言结果与 JDK `MessageDigest.getInstance("SHA-1")` 逐字节推导的 40 位小写 hex 逐字符相等（独立参考，不依赖来源模块）。
  3. `sha1Base64_matchesJdkReference`：`Base64.getEncoder().encodeToString(SHA1(UTF8(text)))` 独立参考逐字节比对；含空串 `""` 输入。
  4. `sha1Base64_rfc6455Vector`：以 RFC 6455 公开向量 `Sec-WebSocket-Key=dGhlIHNhbXBsZSBub25jZQ==` 与公开 accept 值验证 `sha1Base64(key + GUID)` 与 `acceptFor(key)` 等价（GUID 由测试以 RFC 字面量拼接，不进入被测源码，不迁入 aifei-tools 依赖）。
  5. `hmacSha1_rfc4231AndJdkReference`：RFC 4231 HMAC-SHA1 向量 + JDK `Mac("HmacSHA1")`+`Base64` 独立参考逐字节比对。
  6. `hmacSha256_rfc4231AndJdkReference`：RFC 4231 HMAC-SHA256 官方向量 + JDK `Mac("HmacSHA256")`+`Base64` 独立参考比对。
  7. `hmac_keyDataOrder`：调 key/data 顺序，断言结果不同（证明 `HMAC(K, text)` 参数顺序正确）。
  8. `constantTimeEquals_trueAndFalse`：相等串 → true；不同串、不同长度串 → false；两个空串 → true。
  9. `constantTimeEquals_nullReturnsFalse`：expected/actual 任一为 null → false（不抛异常）。
  10. `nullAndInvalidParams_readableException`：`sha1Hex(null)` / `sha1Base64(null)` → `crypto: text must not be null`；`hmacSha1(null,"x")` / `hmacSha256(null,"x")` → `crypto: key must not be null`；`hmacSha1("k",null)` → `crypto: data must not be null`（逐字断言，不用常量拼期望）。
- **`PublicApiContractCryptoTest`（4）**：`CryptoUtil` / `CryptoException` 均 `final`；`CryptoUtil` 私有构造且 5 个公共方法 static、逐字签名（`String`/`boolean` 白名单）；`CryptoException` 仅两个公共构造、无 `throws`；公共层零 JDK 加密 / 第三方字面量（门禁 ⑳′ 同款断言）；class major 52。

## 3.8 random（8 例）

- **`RandomUtilTest`（4）**：`randomString(0)` → `""`，`randomString(1/16/64)` 长度精确且每个字符 ∈ `[A-Za-z0-9]`；多次调用不重复（统计抽样）；`token()` 结果恰为 43 字符、字符集为 Base64URL（`[A-Za-z0-9-_]`）、无 `=` 填充；多线程并发调用无异常、无重复（抽样）。
- **`PublicApiContractRandomTest`（4）**：`RandomUtil` / `RandomException` 均 `final`、私有构造 / 逐字签名 / 异常两构造 / 无 `throws`；公共层零 `java.security.` / 第三方字面量（且不出现 `Captcha`/`TokenGenerator`）；class major 52；负长度 `randomString(-1)` → `random: length must not be negative, but was: -1`（逐字断言）。

## 3.9 xml（12 例）

- **`XmlUtilTest`（8）**：
  1. `parse_directChildrenOrdered`：通用 XML（**不使用 `<xml>` 根节点 / 微信字段名**）解析为保序 `LinkedHashMap`，值为 `getTextContent()`。
  2. `parse_duplicateNameKeepsFirst`：同名子元素保留首个。
  3. `parse_nonElementNodesSkipped`：文本 / 注释节点不进 map。
  4. `parse_nullOrEmpty_readableException`：null / `""` / 全空白 → `xml: content must not be null or empty`。
  5. `parse_doctypeRejected`：含 `<!DOCTYPE ...>` 输入**抛异常不展开**，断言 `xml: failed to parse content, cause: {msg}` 前缀且不含被声明实体内容。
  6. `parse_externalEntityNotExpanded`：声明外部普通 / 参数实体与外部 DTD 均不展开（用 `file://` 指向临时占位路径，断言不读取 / 原样失败，零联网）。
  7. `escape_fiveEntities`：`& < > " '` 五字符 → `&amp; &lt; &gt; &quot; &apos;`，与来源 `XmlBuilder.escape` 通用规则逐字符一致；`""` → `""`；null → `xml: text must not be null`。
  8. `escape_noDoubleEscaping`：`&amp;` 输入 → `&amp;amp;`（先转 `&` 再转其余，不二次转义）。
- **`PublicApiContractXmlTest`（4）**：`XmlUtil` / `XmlException` 均 `final`、私有构造 / 逐字签名（`Map<String,String>` 返回类型写全）/ 异常两构造 / 无 `throws`；公共层零第三方字面量且不出现 `"<xml>"` / `ToUserName` / `FromUserName`；class major 52。

## 3.10 codec（8 例）

- **`CodecUtilTest`（4）**：`gunzip_roundTrip` 用 `GZIPOutputStream` 内存生成压缩字节，解压后与原文逐字节相等（零外链样本）；`gunzip_nullAndEmptyPassthrough`：null → null、空数组 → 同一空数组（原样返回）；`gunzip_invalidBytes_readableException`：非 gzip 字节 / 截断流 → `codec: gunzip failed, cause: {msg}` 且保留 cause、不返回 null；`gunzip_largePayload`：大字节流跨缓冲区边界正确。
- **`PublicApiContractCodecTest`（4）**：`CodecUtil` / `CodecException` 均 `final`、私有构造 / 逐字签名 / 异常两构造 / 无 `throws`；公共层零第三方字面量且不出现 `HttpConfig` / `http.gzip` / `Accept-Encoding`；class major 52。

## 3.11 授权 / 版权静态合规（`SourceReuseComplianceTest`，3 例）

静态扫描四个新子包（含 internal）与对应测试的全部 `.java` 源码文本（`stripComments` 后）：

1. `allNewFilesCarryOriginalCopyrightHeader`：每个新 `.java` 首部含 `Copyright 2014-2026 糊搞 (3722711@qq.com)` 与 `https://gitee.com/gollyhu`。
2. `noAifeiVipLicenseNotice`：不出现 `aifei vip 订阅用户` / `詹波` / `aifei.cn` / `Copyright 2011-2035`（逐字面量断言）。
3. `noProtocolStringsLeaked`：不出现 `sortedSign` / `258EAFA5-E914-47DA-95CA-C5AB0DC85B11` / `canonical` / `"signature"` / `"<xml>"` / `ToUserName` / `FromUserName` / `http.gzip` / `Accept-Encoding` / `HttpConfig` / `Captcha` / `TokenGenerator` / `ImageGenerator`（测试以 RFC 字面量表达向量时，把该字面量放测试内独立常量并在扫描白名单中按文件排除；被测源码零例外）。

> 静态检查是**授权复核结论的落地 guard**（设计 §11.2）：按公开算法 / 规范自行重写，任何来源源码注释、协议串、字段名进入新子包即失败。

## 3.12 门禁扩充（`ArchitectureBoundaryTest`，34 例）

对应 `docs/design.md` §11.7。原有断言保留，`cryptoOnlyInKdfInternal`（原 ⑲）的 import 允许路径作了扩充。

| 类别 | 方法（新增 12） | 判定口径 |
| --- | --- | --- |
| 公共面（+4） | `cryptoPublicSurfaceExact` / `randomPublicSurfaceExact` / `xmlPublicSurfaceExact` / `codecPublicSurfaceExact` | `assertPublicSurface(..., 2, label)`：精确 2 且集合 = {`XxxUtil.java`,`XxxException.java`} |
| 前缀唯一（+4） | `cryptoPrefixOnlyInErrors` / `randomPrefixOnlyInErrors` / `xmlPrefixOnlyInErrors` / `codecPrefixOnlyInErrors` | `crypto: `/`random: `/`xml: `/`codec: ` 仅对应 `*Errors.java`，口径同 ⑳ |
| 公共层零字面量（+4） | `publicSignaturesNoThirdPartyCrypto` / `...Random` / `...Xml` / `...Codec` | 公共层零 `javax.crypto.`/`java.security.`/第三方 / 框架字面量 + 各子包协议串禁用（§11.7） |
| import 边界（修改 1，不新增方法） | `cryptoOnlyInKdfInternal` | 放宽为允许 `kdf/internal` / `captcha/internal` / `crypto/internal` / `random/internal` 使用 `javax.crypto.`/`java.security.`；既有断言文本与集合不改 |

**例数口径**：门禁 **34** + 功能 235 = **269 例**（其中 GeoLite2 集成 2 例默认 skipped），0 failure / 0 error。`rootPackageEmpty`（①）断言根包精确 0，不创建 `package-info.java`。

## 4.1 新增子包运行方法（补充）

在 `aifei-tools/` 模块目录执行（门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                              # 全量（期望 269 例，集成 2 例 skipped，0 failure / 0 error）
mvn test -Dtest=ArchitectureBoundaryTest                       # 门禁 34 例
mvn test -Dtest="CryptoTest,PublicApiContractCryptoTest"        # crypto
mvn test -Dtest="RandomUtilTest,PublicApiContractRandomTest"    # random
mvn test -Dtest="XmlUtilTest,PublicApiContractXmlTest"          # xml
mvn test -Dtest="CodecUtilTest,PublicApiContractCodecTest"      # codec
mvn test -Dtest=SourceReuseComplianceTest                       # 授权 / 版权静态合规
javap -verbose target/classes/cn/hg/aifei/tools/crypto/CryptoUtil.class | findstr "major version"  # 52
```

## 6. ipdb 双源归属地（ip2region + GeoLite2）

对照 `docs/prd.md` §九（P0-01～P0-12）与 `docs/design.md` §13。测试源码**零二进制、零外链**：GeoLite2 侧全部分支由 `support/GeoIpStub` 注入桩覆盖；真实数据用例默认关闭，数据文件路径一律由 `-Dgeoip.mmdb` 传入，仓库内不存放、不下载任何 `.mmdb`。

### 6.1 用例构成（32 例 = 13 + 17 + 2）

| 测试类 | 例数 | 覆盖 |
| --- | --- | --- |
| `GeoIpSwitchTest` | 13 | 开关默认关闭、enable / disable 幂等、四类 fail-fast 消息逐字、`getCause()` 语义、open / lookup 计数、快照语义、关闭后重开、依赖缺失在 open 期收敛 |
| `GeoIpDualSourceTest` | 17 | 五段映射 6 例 + 双源路由 11 例（CN 判定、非 CN 直返、回退四类、close 幂等、并发无串扰） |
| `GeoIpIntegrationTest` | 2 | 真实 mmdb：映射层 4 个 IP + 端到端路由；**默认 skipped** |

支撑件（非用例）：`support/GeoIpStub` 同时实现 `GeoIpReader` 与 `GeoIpState.ReaderFactory`，可编排「返回记录 / 返回 null / 抛 `IOException` / 抛 `RuntimeException`」四档，并对 `open` / `lookup` / `close` 计数；另提供 `target/` 下 1 字节占位文件（过 `enable` 路径校验）与 10 字节非 MMDB 文件（验证默认工厂的打开期失败）。

### 6.2 用例明细

**`GeoIpSwitchTest`（13 例）**

| # | 方法 | 断言要点 |
| --- | --- | --- |
| 1 | `defaultOff_singleSourceAndNoReaderOpened` | 默认关闭：结果与单源基线逐字一致，且桩 `open` / `lookup` 计数均为 0（不打开 mmdb） |
| 2 | `enable_samePath_idempotent` | 同路径重复 `enable` 不抛，`currentPath` 不变 |
| 3 | `enable_differentPath_overwrites` | 异路径 `enable` 不抛，`currentPath` 取后一次 |
| 4 | `disable_idempotent` | `disable` 连续 3 次不抛，`currentPath` 为 null |
| 5 | `enable_null_failFastMessage` | `ip: enableGeoIp argument mmdbPath must not be null`；`getCause()` 为 null；开关状态不变 |
| 6 | `enable_blank_failFastMessage` | `ip: enableGeoIp argument mmdbPath must not be blank`（`""` / `" "` / `"   "` / `"\t"` 四个等价类）；`getCause()` 为 null |
| 7 | `enable_missingFile_failFastMessage` | `ip: mmdb file not readable: target/__no_such_mmdb__.mmdb`（含具体路径）；`getCause()` 为 null |
| 8 | `enable_directoryPath_failFastMessage` | 目录路径同一消息（路径为 `target`），验证 `isFile()` 口径 |
| 9 | `open_brokenMmdb_readableExceptionWithCause` | 10 字节非 MMDB + **默认工厂**：`ip: mmdb file not readable: {path}` 且 `cause` 非 null |
| 10 | `openOncePerSession_lookupPerSearch` | 同会话 2 次 `search`：`open` 1 次、`lookup` 2 次；工厂收到开关登记的路径 |
| 11 | `disableAfterOpen_sessionKeepsDualSource_newSessionSingleSource` | `disable` 后已开会话仍双源（`Australia`）且不再新建读取器；**新建**会话回单源（`中国` / `北京市` / `联通`）且不再 `lookup` |
| 12 | `reEnableAfterDisable_dualSourceAgain` | 关闭后重开另一路径：新会话重新双源，工厂收到新路径 |
| 13 | `dependencyMissing_atOpenTime_readableExceptionWithCause` | 隐藏 `com.maxmind.db.` 后经隔离加载器调 `IpSearcher.open` → `ip: com.maxmind.db:maxmind-db:2.1.0 is required, add it to your dependencies`，根因为 `ClassNotFoundException`，**不**裸抛 `NoClassDefFoundError` |

**`GeoIpDualSourceTest`（17 例）**

| # | 方法 | 断言要点 |
| --- | --- | --- |
| 1 | `mapper_enPreferredOverZhCn` | `names.en` 与 `names["zh-CN"]` 同时存在时三段取 `en`；`isp` 为 `""` |
| 2 | `mapper_zhCnFallback` | 仅 `names["zh-CN"]` 时三段取 `zh-CN` |
| 3 | `mapper_namesMissing_allEmpty` | 三段 `names` 全缺 → 均为 `""`（非 null、非 `"0"`）；`iso_code` 不受影响 |
| 4 | `mapper_provinceFromFirstSubdivision` | 省份取 `subdivisions[0]`（多元素时忽略其余）；无 `subdivisions` → `""` |
| 5 | `mapper_ispAlwaysEmpty` | 记录中出现同名顶层键 `isp` 也不被读取，`isp` 恒 `""` |
| 6 | `mapper_nullRecord_allEmpty` | `toRegion(null)` → 非 null 且五段全空 |
| 7 | `search_isoCn_finalEqualsSingleSource` | `isoCode="CN"`（桩给 `Nowhere`）→ 最终五段 == 开关关闭态（`中国` / `北京市` / `北京市` / `联通` / `CN`），`lookup` 1 次 |
| 8 | `search_isoCn_ispFromIp2region` | `100.1.1.1` + 桩 `CN`：`province` / `city` 为 `""`（**不是**桩值）、`isp="电信"` —— ISP 与省市来自 ip2region |
| 9 | `search_chinaNameWithUsIso_returnsGeoIpValues` | `names.en="China"` 但 `isoCode="US"` → 直返 GeoLite2 五段，不出现中文五段（不得按国家字符串匹配） |
| 10 | `search_isoEmpty_treatedAsNonCn` | `iso_code=""` 与 `iso_code` 键缺失两种等价类均视为非 CN → 直返 GeoLite2 五段 |
| 11 | `search_nonCn_returnsGeoIpDistinctFromXdb` | 桩 `Australia` vs xdb `中国` 两侧刻意相反：结果 == `Australia` / `""` / `""` / `""` / `AU`，`lookup` 1 次 |
| 12 | `search_recordNull_fallsBackObservably` | 记录 null + **命中样本** `100.1.1.1`：结果 == 开关关闭态且 `isp="电信"`，`lookup` 1 次 —— 回退**确实发生** |
| 13 | `search_reservedIp_allEmptyNoThrow` | 保留段 `10.1.1.1` + 记录 null：不抛、五段全空（**仅**断言归一语义，不作回退证据） |
| 14 | `search_lookupIoException_fallsBack` | 桩抛 `IOException`：不向上抛，结果 == 开关关闭态 |
| 15 | `search_lookupRuntimeException_readableFailure` | 桩抛非 IO 运行时异常：抛 `ip: search failed for "1.2.3.4", cause: boom`，`cause` 保留，**不静默降级** |
| 16 | `session_openOnceCloseOnce_andClosedAfterClose` | 3 次 `search` → `open` 1 次、`lookup` 3 次；`close` 3 次后读取器恰好关闭 1 次；关闭后 `search` 抛 `ip: session is closed, create a new IpSearcher` |
| 17 | `concurrent_dualSourceNoCrosstalk` | 8 线程 80 次、按 IP 分派不同记录（CN / 非 CN 混合）：逐任务校验结果无串扰，`lookup` 80 次、`open` 1 次 |

**`GeoIpIntegrationTest`（2 例，默认 skipped）**

| # | 方法 | 断言要点 |
| --- | --- | --- |
| 1 | `realMmdb_mappingLayer_fourIps` | `128.101.101.101` → `United States` / `Minnesota` / `Minneapolis` / `""` / `US`；`223.5.5.5` → `China` / `Zhejiang` / `Hangzhou` / `CN`；`114.114.114.114` → `China` / `""` / `""` / `CN`；`1.2.3.4` → `Australia` / `AU`（与内嵌 xdb 的 `中国` 刻意相反）；`10.1.1.1` 记录为 null |
| 2 | `realMmdb_endToEnd_routing` | `128.101.101.101` 非 CN 直返（`isp=""`）；`1.2.3.4` == `Australia` 且 ≠ `中国`；`223.5.5.5`（真实库为 CN）最终五段与开关关闭态逐字段相等，且 ≠ GeoLite2 的 `China` / `Hangzhou` 值；`10.1.1.1` 五段全空且不抛 |

### 6.3 运行方式

```bash
cd aifei-tools
mvn clean verify                                   # 全量 269 例；集成 2 例 skipped
mvn test -Dtest=ArchitectureBoundaryTest            # 门禁 34 例（含 ㉞ geoipOnlyInIpInternal）
mvn test -Dtest="GeoIpSwitchTest,GeoIpDualSourceTest"   # 双源桩用例 30 例（默认跑）

# 真实数据集成（需自备 GeoLite2-City.mmdb，路径放系统临时目录，禁止入仓）
mvn test -Dtest=GeoIpIntegrationTest -Dgeoip.integration=true -Dgeoip.mmdb="<mmdb 绝对路径>"
```

- 集成用例的跳过条件**只有**「未开启 `-Dgeoip.integration=true`」；一旦开启，路径缺失 / 不可读 / 内容非法一律**失败**（实测反证：`-Dgeoip.mmdb=<不存在路径>` → 2 例 `Errors: 2`，消息 `ip: mmdb file not readable: ...`）。
- 全局状态纪律：任何 enable 过开关的用例均以 `try/finally` + `@After` 双保险复位（`GeoIpState.useReaderFactory(null)` + `IpKit.disableGeoIp()`），保证既有 `IpSearcherTest` / `IpKitTest` 不受污染。

### 6.4 P0 覆盖映射（P0-01～P0-12，一条不落）

| PRD 条目 | 覆盖用例 |
| --- | --- |
| P0-01 全局开关 / 幂等 / 默认关闭兼容 | `GeoIpSwitchTest` #1（默认关闭零 mmdb 访问）、#2、#3、#4；`PublicApiContractIpTest#ipKit_signaturesExactly`（期望集合含两个新方法）、门禁② |
| P0-02 会话自动感知（既有两参 `open` 签名 + open 时快照） | `GeoIpSwitchTest` #1（单源不打开 mmdb）、#10、#11（快照语义：已开会话仍双源 / 新会话回单源）、#12 |
| P0-03 GeoLite2 查询与五段映射（含语言口径） | `GeoIpDualSourceTest` #1、#2、#3、#4、#5；`GeoIpIntegrationTest` #1（真实库四 IP） |
| P0-04 中国判定 = `isoCode == "CN"`（空串视为非 CN） | `GeoIpDualSourceTest` #9（`China` + `US` 不二次查）、#10（`""` / 键缺失）、#7（`CN` 才二次查） |
| P0-05 CN 二次查询与最终返回（ISP 来自 ip2region） | `GeoIpDualSourceTest` #7（== 开关关闭态）、#8（`100.1.1.1` → `isp="电信"`、`province=""`） |
| P0-06 非 CN 直返（不触发 ip2region） | `GeoIpDualSourceTest` #11（`Australia` vs `中国` 刻意相反）、#10、#9；`GeoIpIntegrationTest` #2 |
| P0-07 结果归一与缺失语义（回退四类） | `GeoIpDualSourceTest` #12（记录 null + 命中样本 → 回退可观测）、#13（保留段归一全空）、#14（`IOException` 回退）、#15（非 IO 运行时异常 → `ip: search failed for "{ip}"` + cause）、#6、#8 |
| P0-08 reader 复用与资源释放（判据为推导链，见 §6.5 第 5 条） | `GeoIpSwitchTest` #10（每会话 `open` 1 次）；`GeoIpDualSourceTest` #16（3 次 search 共享 1 个读取器、`close` 幂等后 reader 关闭 1 次、关闭后 `search` 抛 `ip: session is closed, create a new IpSearcher`）、#17 |
| P0-09 依赖缺失与路径校验异常收敛 | `GeoIpSwitchTest` #5～#8（四类 fail-fast 逐字消息 + `getCause()` 语义）、#9（内容非法在 open 期）、#13（依赖缺失在 open 期，含坐标与根因） |
| P0-10 零商业依赖与第三方署名 | 静态核验：`mvn dependency:tree` 中 `com.maxmind.db:maxmind-db:jar:2.1.0:compile (optional)` 且**无子节点**，无 `httpclient` / `commons-logging` / `jackson`；署名见 `THIRD_PARTY_NOTICES.md` |
| P0-11 公共面冻结与门禁边界 | 门禁②`ipPublicSurfaceExact`、④`ip2regionOnlyInIpInternal`、⑧`publicSignaturesNoThirdParty`（含 `com.maxmind.` 字面量）、㉞`geoipOnlyInIpInternal`；`PublicApiContractIpTest`（9 例，含 `ipKit_signaturesExactly`） |
| P0-12 Java 8 / 文档同步 / 仓库纪律 | 门禁⑨`java8Compatibility`；`javap` 实测主 JAR 与新测试类 major 均为 52；门禁⑭`testSourcesOfflineOnly`；`git status` 确认无 `.mmdb` / `.mmdb.gz` 入仓 |

### 6.5 判据口径

1. **回退证据只用可分辨锚点**：`10.1.1.1` 仅断言「保留段归一为全空」，不作回退证据（两侧观察值同为全空）；`203.0.113.5`（两侧同为未收录）不参与任何双源判据；「回退确实发生」由「桩 `lookup` 计数 == 1 + `100.1.1.1` 回退后 `isp="电信"` 可观测」共同证明。
2. **ip2region 查询次数不可观测**：`IpSearcher` 不暴露计数，故 P0-04 / P0-05 / P0-06 采用**可分辨结果判据**（两侧取值刻意相反），计数断言只用于 GeoLite2 侧（桩可计数）。
3. **集成层不可覆盖 CN 二次查询**：内嵌 xdb 样本与真实 GeoLite2 的 CN 集合交集为空，该分支由 `GeoIpDualSourceTest` #7 / #8 以桩覆盖；`GeoIpIntegrationTest` #2 只断言「结果与开关关闭态逐字段相等」，并用「不得等于 GeoLite2 的 `China` / `Hangzhou`」作反向可分辨锚点。
4. **已知限制**：`Util.parseIP` 对 `"1.2.3"` / hostname 形式文本的宽松解析是改造前既有行为，该行为保持不变；测试**不**把 hostname 用例当作「离线」证据（门禁⑭ 只扫 URL，扫不出 DNS 语义）。
5. **P0-08「两资源各关闭恰好 1 次」用推导链而非直接计数**：ip2region 内核不暴露 close 计数、`Ip2Region` 实例不可观测，故不作「两侧各自直接计数」的承诺，改为三层合取——① 桩侧 `geoIpReader.closeCount()==1`；② `close()` 连调 3 次不抛；③ 关闭后 `search` 抛 `ip: session is closed, create a new IpSearcher`。推导依据：`IpSession.close()` 的 CAS 块内含且仅含两处释放（reader 在 try、ip2region 在 finally），块进入次数为 1 ⇒ 两者各执行恰 1 次；reader 侧抛 `IOException` 时 `finally` 仍执行一次，结论不变；内核侧 `SearcherPool.close` 二次调用幂等。**不为 ip2region 加计数接缝、不在 `IpSession` 加测试专用状态**（生产代码不为可观测性引入非业务字段）。详见 `design.md` §13.12 第 12 条。
