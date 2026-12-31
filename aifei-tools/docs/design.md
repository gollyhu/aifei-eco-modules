# aifei-tools 设计文档

> 本文是 `aifei-tools` 模块的设计事实来源，供开发、测试、发布共同遵守。
> 模块坐标：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT`，包名 `cn.hg.aifei.tools`，Java 8（class major 52）。

## 1. 模块与选型

### 1.1 模块划分（库模块，无 Plugin 门面）

由仓库根 pom 聚合，通过 import 根 BOM 统一依赖版本，模块可独立构建。根包 `cn.hg.aifei.tools` 零公共类型，九个工具各占一个子包，互不牵连、无跨工具抽象。九子包共 **28 个公共类型**。

| 子包 | 公共类型（N） | internal（非承诺） |
| --- | --- | --- |
| `ipdb` | `IpSearcher` / `IpKit` / `IpRegion` / `IpException` / `IpQueryMode`（N=5） | `IpDeps` / `IpErrors` / `IpSession` / `RegionParser` / `GeoIpReader` / `MmdbReader` / `GeoIpMapper` / `GeoIpState`（含嵌套 `ReaderFactory`） |
| `captcha` | `Captcha` / `CaptchaKit` / `CaptchaType` / `CaptchaException`（N=4） | `CaptchaStore` / `LruCaptchaStore` / `ClusterCaptchaStore` / `CaptchaDeps` / `CaptchaErrors` / `TokenGenerator` / `ImageGenerator` |
| `qr` | `QrUtil` / `QrOptions` / `QrErrorCorrection` / `QrException`（N=4） | `QrDeps` / `QrErrors` / `ImageCodec` |
| `mask` | `MaskUtil` / `MaskKit` / `MaskException`（N=3） | `MaskManager` / `MaskErrors` / `DefaultMasks` |
| `kdf` | `KdfUtil` / `KdfSpec` / `KdfHash` / `KdfException`（N=4） | `KdfErrors` / `HkdfEngine` / `Pbkdf2Engine` / `HmacEngine` / `MacFactory` |
| `crypto` | `CryptoUtil` / `CryptoException`（N=2） | `CryptoErrors` / `Sha1Engine` / `HmacEngine` / `ConstantTimeEngine` |
| `random` | `RandomUtil` / `RandomException`（N=2） | `RandomErrors` / `RandomEngine` |
| `xml` | `XmlUtil` / `XmlException`（N=2） | `XmlErrors` / `XmlParser` |
| `codec` | `CodecUtil` / `CodecException`（N=2） | `CodecErrors` / `GzipEngine` |

术语：子包名 `ipdb` 即 IP database，其公共类型与 internal 统一用 `Ip` 前缀；`IpSearcher` 即查询会话（internal 载体为 `IpSession`）；`IpRegion.of(...)` 是供 `ipdb.internal` 组装五段结果的静态工厂，不属于业务侧构造用法。

无 Plugin、无配置键、无 SPI、无 `aifei` 接入包、零 `cn.aifei.*` 引用、零日志绑定、无 DB / Web 面。

### 1.2 技术选型

- 语言 / 构建：Java 8 + Maven（`source/target=1.8`、UTF-8、surefire `workingDirectory=${project.basedir}`）。
- `ipdb`：`org.lionsoul:ip2region:3.3.7`（optional，双库 v4 / v6 自动路由）；GeoLite2 双源增强用 `com.maxmind.db:maxmind-db:2.1.0`（optional，Apache-2.0，零传递依赖，class major 52）。不用 `com.maxmind.geoip2:geoip2`：其 Java 8 可用版本 2.17.0 会拖入 httpclient + commons-codec + commons-logging + jackson，与本模块零日志绑定 / 零 Web 面纪律冲突，3.x 起要求 Java 11。
- `captcha`：纯 JDK `Graphics2D` + `ImageIO` 生成 PNG；`SecureRandom` 生成 token；默认进程内 LRU，集群存储走 optional `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT`。
- `qr`：`com.google.zxing:core:3.5.3`（optional），不引 javase；`BitMatrix` → PNG 自写。
- `mask`：纯 JDK + `ConcurrentHashMap`。
- `kdf` / `crypto` / `random`：纯 JDK 加密原语（`javax.crypto` / `java.security`），零第三方。
- `xml`：JDK `javax.xml.parsers` + `org.w3c.dom`；`codec`：JDK `java.util.zip`。
- 各内核依赖缺失均抛可读模块异常，不裸抛 `NoClassDefFoundError`。

### 1.3 数据流

- `ip`：调用方传 v4 / v6 xdb 路径 + 模式 → `IpSearcher` 内部 `IpSession` 用 `ConfigBuilder` 构建双 Config → `Ip2Region.create(v4Cfg, v6Cfg)` → `search(ip)` 内核按 IP 版本自动路由 → 原始 region 字符串 → `RegionParser`（唯一定义点）解析五段、`"0"` / `Reserved` 归空串 → `IpRegion`。
- `ip` 双源（GeoLite2）：默认关闭，链路与单源逐字一致（无 mmdb 访问、无 MaxMind 类加载）。`IpKit.enableGeoIp(mmdbPath)` 打开全局开关（`GeoIpState` 以 `volatile` 持路径）→ 建会话时快照一次 → `IpDeps.requireGeoIp()` → 会话独占 `GeoIpReader`（`MmdbReader` 内 `Reader(File, MEMORY_MAPPED)`）→ `search` 先 `lookup` 取记录 → `GeoIpMapper` 映射五段 → `isoCode == "CN"` 才二次走 ip2region，非 CN（含空串）直返 GeoLite2 五段；无记录 / 读取 IO 异常回退单源；`close()` 释放两个资源各恰好 1 次。详见 §7。
- `captcha`：`generate(type)` → `TokenGenerator`（SecureRandom token + 字符 / 算式题及答案）→ `ImageGenerator`（Graphics2D PNG）→ 存答案进 `CaptchaStore`（默认 LRU / 可切集群）→ 返回 `Captcha`；`verify(token, input)` → 比对答案（一次性消费，成功即删、失败计数超限失效）→ boolean。
- `qr`：`encode(text[, options])` → `QrDeps.requireZxing()` → `QrOptions`（size=300 / margin=4 / EC=M，UTF-8 内部固定）→ ZXing `MultiFormatWriter` 出 `BitMatrix` → `ImageCodec.toPng`（Graphics2D / ImageIO）→ PNG 字节；`decode(byte[]|InputStream)` → `ImageCodec` 还原 `BitMatrix` → ZXing `MultiFormatReader` → 文本（InputStream 变体不关闭调用方流）。
- `mask`：`DefaultMasks` 初始化时把九个默认规则注册进 `MaskManager`（唯一 `ConcurrentHashMap`）→ `MaskKit.register/replace/use` 操作注册表 → `MaskKit.maskXxx(x)` 转发 `use("xxx").apply(x)`；`MaskUtil.mask(value, keepLeft, keepRight[, maskChar])` 无状态，按保留位数打码。
- `kdf`：`KdfUtil.derive(spec, ikm[, data])` 按 `spec.algorithm()` 分派。HKDF 走 `HkdfEngine`（extract `HMAC(salt, IKM)` 得 PRK，expand `HMAC(PRK, info‖counter)`）；PBKDF2 走 `Pbkdf2Engine`（手动 HMAC PRF 循环 RFC 8018 §5.2，`DK = T_1‖…‖T_l`，`U_1 = HMAC(P, S‖INT_32_BE(i))`、`U_j = HMAC(P, U_{j-1})`；不走 `SecretKeyFactory`，因为 SunJCE 的 `PBKDF2SecretKey.getEncoded()` 返回长度受 PBE cipher 约束，无法满足任意 keyLen）；HMAC 走 `HmacEngine`（`HMAC(secret, data)`，secret 取 `ikm`、message 取第三入参，对齐 RFC 2104 `HMAC(K, text)`）。`KdfHash` 决定 `Mac` / `MessageDigest` 的算法名后缀。
- `crypto`：`Sha1Engine`（`MessageDigest("SHA-1")` → 40 位小写 hex / 标准 Base64）、`HmacEngine`（`Mac("HmacSHA1"|"HmacSHA256")` → 标准 Base64）、`ConstantTimeEngine`（`MessageDigest.isEqual`）。
- `random`：`RandomEngine` 单例 `SecureRandom`；`randomString` 62 字符集取样，`token` 32 字节转 Base64URL 无填充。
- `xml`：`XmlParser` 每次新建 `DocumentBuilderFactory` + `DocumentBuilder`，六项 XXE 硬化，取根节点直接子元素为保序 `LinkedHashMap`；`escape` 单次五实体替换。
- `codec`：`GzipEngine` 以 `GZIPInputStream` + 8192 缓冲解压；null / 空数组原样返回。

## 2. 目录结构

```
aifei-tools/
├── pom.xml                    Java 8；ip2region / aifei-cache / zxing / maxmind-db 均 optional；junit test；零日志绑定
├── README.md                  用法、边界、optional 依赖警告；许可署名指向 THIRD_PARTY_NOTICES.md
├── AGENTS.md                  模块专属硬约束、唯一定义点与门禁
├── THIRD_PARTY_NOTICES.md     第三方运行内核版权与许可署名（不复制许可全文）
├── docs/
│   ├── design.md              本文（契约事实来源）
│   └── testing.md             测试策略与用例清单
└── src/
    ├── main/java/cn/hg/aifei/tools/       根包：零 .java（不创建 package-info.java）
    │   ├── ipdb/                          公共 5 类型
    │   │   └── internal/                  IpDeps / IpErrors / IpSession / RegionParser
    │   │                                  GeoIpReader / MmdbReader / GeoIpMapper / GeoIpState
    │   ├── captcha/                       公共 4 类型
    │   │   └── internal/                  CaptchaStore / LruCaptchaStore / ClusterCaptchaStore
    │   │                                  CaptchaDeps / CaptchaErrors / TokenGenerator / ImageGenerator
    │   ├── qr/                            公共 4 类型
    │   │   └── internal/                  QrDeps / QrErrors / ImageCodec
    │   ├── mask/                          公共 3 类型
    │   │   └── internal/                  MaskManager / MaskErrors / DefaultMasks
    │   ├── kdf/                           公共 4 类型
    │   │   └── internal/                  KdfErrors / HkdfEngine / Pbkdf2Engine / HmacEngine / MacFactory
    │   ├── crypto/                        公共 2 类型
    │   │   └── internal/                  CryptoErrors / Sha1Engine / HmacEngine / ConstantTimeEngine
    │   ├── random/                        公共 2 类型
    │   │   └── internal/                  RandomErrors / RandomEngine
    │   ├── xml/                           公共 2 类型
    │   │   └── internal/                  XmlErrors / XmlParser
    │   └── codec/                         公共 2 类型
    │       └── internal/                  CodecErrors / GzipEngine
    └── test/java/cn/hg/aifei/tools/
        ├── ArchitectureBoundaryTest.java  门禁 34 例
        ├── ipdb/                          IpSearcherTest / IpRegionTest / IpKitTest
        │                                  GeoIpSwitchTest / GeoIpDualSourceTest / GeoIpIntegrationTest
        │                                  PublicApiContractIpTest
        ├── captcha/                       CaptchaKitTest / CaptchaStoreTest / PublicApiContractCaptchaTest
        ├── qr/                            QrUtilTest / PublicApiContractQrTest
        ├── mask/                          MaskUtilTest / MaskKitTest / PublicApiContractMaskTest
        ├── kdf/                           HkdfTest / Pbkdf2Test / HmacTest / KdfUtilTest / PublicApiContractKdfTest
        ├── crypto/                        CryptoTest / PublicApiContractCryptoTest
        ├── random/                        RandomUtilTest / PublicApiContractRandomTest
        ├── xml/                           XmlUtilTest / PublicApiContractXmlTest
        ├── codec/                         CodecUtilTest / PublicApiContractCodecTest
        └── support/                       IpSampleData / GeoIpStub / HiddenClassClassLoader / SourceReuseComplianceTest
```

演示工程 `aifei-tools-demo/` 是独立模块，见其 `README.md` 与 `docs/design.md`。

## 3. 公共类型签名

九子包公共面共 28 个类型；签名只含 JDK 类型 + 本模块类型，零 `org.lionsoul.*` / `com.google.zxing.*` / `com.maxmind.*` / `cn.aifei.*` / `cn.hg.aifei.cache.*`。公共方法不写 `throws` 子句（各异常均为 `RuntimeException`），javadoc 写全 `@param` / `@return` / `@throws`。

### 3.1 ipdb 子包（N=5）

```java
public final class IpSearcher implements AutoCloseable {         // 查询会话
    public static IpSearcher open(String v4Xdb, String v6Xdb);    // 默认 VECTOR_INDEX
    public static IpSearcher open(String v4Xdb, String v6Xdb, IpQueryMode mode);
    public IpRegion search(String ip);                            // 内核按 IP 版本自动路由双库
    public void close();                                          // 幂等
}
public final class IpKit {                                        // 便捷门面（全 static）
    private IpKit();
    public static IpRegion search(String v4Xdb, String v6Xdb, String ip);                 // 默认 VECTOR_INDEX
    public static IpRegion search(String v4Xdb, String v6Xdb, String ip, IpQueryMode mode);
    public static void enableGeoIp(String mmdbPath);              // 全局开关，幂等，默认关闭
    public static void disableGeoIp();                            // 幂等
}
public final class IpRegion {                                     // 五段值对象，字段永不为 null
    public static IpRegion of(String country, String province, String city, String isp, String isoCode); // 供 ipdb.internal 构造；5 参 null 归一为 ""，空白串原样保留；不暴露构造器
    public String country();     public String province();    public String city();
    public String isp();         public String isoCode();
}
public enum IpQueryMode { FILE_ONLY, VECTOR_INDEX, CONTENT }     // → 内核 NoCache / VIndexCache / FullCache
public final class IpException extends RuntimeException {
    public IpException(String message);
    public IpException(String message, Throwable cause);
}
```

`IpKit.enableGeoIp` / `disableGeoIp` 只转发 `GeoIpState`，方法体零消息字面量；`IpSearcher` 仅在 javadoc 说明「会话在 `open` 时快照全局开关」。`IpSession` 负责 `ConfigBuilder` → `Config` → `Ip2Region.create(v4, v6)`、`close()` 幂等（`AtomicBoolean`）与内核 `IOException` / `InterruptedException` 包装。

### 3.2 captcha 子包（N=4）

```java
public final class Captcha {                                      // 生成结果值对象
    public String token(); public byte[] imageBytes(); public long expireAt();
}
public final class CaptchaKit {                                   // 门面（全 static；操作有生命周期的存储）
    private CaptchaKit();
    public static Captcha generate();                             // 默认 CHAR
    public static Captcha generate(CaptchaType type);
    public static boolean verify(String token, String input);     // 一次性消费；业务失败返回 false
    public static void setTtlSeconds(int ttlSeconds);             // 默认 120
    public static void setCapacity(int capacity);                 // LRU 容量，默认 10000
    public static void setMaxFailures(int maxFailures);           // 默认 5
    public static void enableClusterStore();                      // 切 aifei-cache 共享存储（单向，无关闭入口）；缺失抛 CaptchaException
}
public enum CaptchaType { CHAR, ARITHMETIC }
public final class CaptchaException extends RuntimeException {
    public CaptchaException(String message);
    public CaptchaException(String message, Throwable cause);
}
```

存储接口 `CaptchaStore`（internal）四方法：`save(token, answer, expireAt)` / `consume(token)` / `fail(token)` / `default remove(token)`（默认空实现，两个真实存储均覆盖）；`LruCaptchaStore`（LinkedHashMap + TTL + 失败计数）为默认，`ClusterCaptchaStore` 经 `aifei-cache` 的 `Cache` 存 answers。token = `SecureRandom` 32 字节 → Base64URL 无填充，不可从图片字节或 token 反推答案。

### 3.3 qr 子包（N=4）

```java
public final class QrUtil {                                        // 无状态工具（全 static）
    private QrUtil();
    public static byte[] encode(String text);                     // 默认 QrOptions.defaults()，返回 PNG 字节
    public static byte[] encode(String text, QrOptions options);
    public static String decode(byte[] imageBytes);
    public static String decode(InputStream in);                  // 不关闭调用方流
}
public final class QrOptions {                                    // 值对象；UTF-8 内部固定，不暴露
    public static QrOptions defaults();                           // size=300 / margin=4 / EC=M
    public static QrOptions of(int size, int margin, QrErrorCorrection ec);
    public int size();
    public int margin();
    public QrErrorCorrection errorCorrection();
}
public enum QrErrorCorrection { L, M, Q, H }
public final class QrException extends RuntimeException {
    public QrException(String message);
    public QrException(String message, Throwable cause);
}
```

`decode(InputStream)` 的入参类型为 `java.io.InputStream`（JDK 类型）。

### 3.4 mask 子包（N=3）

```java
public final class MaskUtil {                                     // 无状态工具（全 static）
    private MaskUtil();
    public static String mask(String value, int keepLeft, int keepRight);
    public static String mask(String value, int keepLeft, int keepRight, char maskChar);
}
public final class MaskKit {                                      // 注册表门面（全 static；具名脱敏读注册表）
    private MaskKit();
    public static void register(String name, UnaryOperator<String> fn);  // 已存在→MaskException
    public static void replace(String name, UnaryOperator<String> fn);   // 不存在→MaskException
    public static UnaryOperator<String> use(String name);                // 未注册→MaskException
    public static String maskPhone(String value);                 // ≡ use("phone").apply(value)
    public static String maskIdCard(String value);                // ≡ use("idCard")
    public static String maskBankCard(String value);              // ≡ use("bankCard")
    public static String maskEmail(String value);                 // ≡ use("email")
    public static String maskName(String value);                  // ≡ use("name")
    public static String maskFixedPhone(String value);            // 保留区号（含 -）+ 后 4 位，中间等长 *；无 - 退化为前 4 后 4（0571-88886666→0571-****6666）
    public static String maskPassword(String value);              // 恒定 ******，不保留原长度、不泄露位数（abc123→******）
    public static String maskAddress(String value);               // 保留前 6 字符、其余等长 *，长度 ≤6 全打码（浙江省杭州市金城坊街2号→浙江省杭州市******）
    public static String maskIp(String value);                    // 保留首段、其余每段一个 *；IPv4 按 . 分段，IPv6 按 : 分段且 :: 先展开为完整 8 段；192.168.2.1→192.*.*.*
}
public final class MaskException extends RuntimeException {
    public MaskException(String message);
    public MaskException(String message, Throwable cause);
}
```

`UnaryOperator` 为 `java.util.function.UnaryOperator`（JDK 类型）。九条具名方法均转发注册表，`replace` 后自动跟随（冻结契约）；`MaskUtil.mask(...)` 只由入参决定。

### 3.5 kdf 子包（N=4）

算法名以 `String` 常量表达（`KdfSpec` 内校验合法值集合 `{"HKDF","PBKDF2","HMAC"}`），哈希档位以 `KdfHash` 枚举表达。不采用 `HKDF_SHA256` 式笛卡尔枚举：三算法入参集合异构，扩档位只需给 `KdfHash` 加一行。

```java
public final class KdfUtil {                                        // 无状态工具（全 static）
    private KdfUtil();
    public static byte[] derive(KdfSpec spec, byte[] ikm);         // 两参重载：data 传 null；HKDF/PBKDF2 忽略 data、HMAC 视 data 为空字节（HMAC(ikm, "")）
    public static byte[] derive(KdfSpec spec, byte[] ikm, byte[] data);  // 三参重载：ikm 为 HKDF 的 IKM / PBKDF2 的 password / HMAC 的 secret；data 为 HMAC 的 message
}
public final class KdfSpec {                                       // 派生参数值对象，不可变（salt/info 防御性拷贝，getter 返回副本）
    public static final String HKDF = "HKDF";                      // algorithm 合法值常量（另有 PBKDF2 / HMAC）
    public static KdfSpec hkdf(KdfHash hash, byte[] salt, byte[] info, int keyLen);       // salt 可空（RFC5869 默认全 0 HashLen 字节）、info 可空、keyLen > 0 且 ≤ 255×HashLen
    public static KdfSpec pbkdf2(KdfHash hash, byte[] salt, int iterations, int keyLen);  // salt 不可空、iterations > 0、keyLen > 0
    public static KdfSpec hmac(KdfHash hash, int keyLen);                                 // 只持 hash + keyLen，不持运行期 secret/data
    public String algorithm();                                     // "HKDF"/"PBKDF2"/"HMAC"
    public KdfHash hash();                                         // SHA256/SHA512
    public byte[] salt();                                          // HKDF 可空；PBKDF2 非空；HMAC 返回 null
    public int iterations();                                       // 仅 PBKDF2 用；HKDF/HMAC 返回 0
    public byte[] info();                                          // 仅 HKDF 用；PBKDF2/HMAC 返回 null
    public int keyLen();                                           // > 0；HMAC 模式 keyLen ≤ HashLen 截前 keyLen 字节，超过按 RFC5869 expand 风格循环扩展
}
public enum KdfHash { SHA256, SHA512 }                             // → HmacSHA256 / HmacSHA512
public final class KdfException extends RuntimeException {
    public KdfException(String message);
    public KdfException(String message, Throwable cause);
}
```

三静态工厂 `hkdf` / `pbkdf2` / `hmac` 是构造唯一入口（私有构造器）；`iterations()` / `info()` / `salt()` 在不适用的算法上返回 0 / null / null，便于调用方无差别读取。

### 3.6 crypto 子包（N=2）

```java
public final class CryptoUtil {                                  // 无状态工具（全 static）
    private CryptoUtil();
    public static String sha1Hex(String text);                   // SHA-1 → 40 位小写十六进制
    public static String sha1Base64(String text);                // SHA-1 → 标准 Base64
    public static String hmacSha1(String key, String data);      // HMAC-SHA1 → 标准 Base64
    public static String hmacSha256(String key, String data);    // HMAC-SHA256 → 标准 Base64
    public static boolean constantTimeEquals(String expected, String actual); // 常量时间比较
}
public final class CryptoException extends RuntimeException {
    public CryptoException(String message);
    public CryptoException(String message, Throwable cause);
}
```

字符编码统一 `StandardCharsets.UTF_8`，不暴露字符集参数。`sha1Hex("abc")` = `a9993e364706816aba3e25717850c26c9cd0d89d`；`sha1Base64(key + GUID)` 与 `acceptFor(key)` 逐字节相等（GUID 由调用方拼接，不在本子包）；`hmacSha1` / `hmacSha256` 参数顺序遵循 RFC 2104 `HMAC(K, text)`。`constantTimeEquals` 任一入参为 null 返回 `false` 不抛异常，两个空串为 `true`，长度不同也走常量时间路径。

### 3.7 random 子包（N=2）

```java
public final class RandomUtil {                                  // 无状态工具（全 static）
    private RandomUtil();
    public static String randomString(int length);               // [A-Za-z0-9] 安全随机串，length = 字符数
    public static String token();                                // 32 字节 SecureRandom → Base64URL 无填充（43 字符）
}
public final class RandomException extends RuntimeException {
    public RandomException(String message);
    public RandomException(String message, Throwable cause);
}
```

字符集固定 62 个 ASCII 字母数字；`length = 0` 返回空串，负数抛 `RandomException`。`RandomEngine` 内单个 `static final SecureRandom`（JDK 保证线程安全），无其它可变静态状态。不与 `captcha` 互相引用。

### 3.8 xml 子包（N=2）

```java
public final class XmlUtil {                                     // 无状态工具（全 static）
    private XmlUtil();
    public static Map<String, String> parse(String xml);         // XXE 安全 DOM 解析：根节点直接子元素名 → 文本
    public static String escape(String text);                    // 文本节点实体转义 & < > " '
}
public final class XmlException extends RuntimeException {
    public XmlException(String message);
    public XmlException(String message, Throwable cause);
}
```

`parse` 返回 `LinkedHashMap<String,String>`（JDK 类型、保序）：根节点下直接子元素的节点名 → `getTextContent()`，同名节点保留首个，非元素节点跳过；不硬编码任何协议根节点或字段名。`XmlParser` 每次新建 `DocumentBuilderFactory` / `DocumentBuilder`（`DocumentBuilder` 非线程安全，不缓存共享实例）。`escape` 先转 `&` 再转其余四实体，避免二次转义；不含 CDATA / 构建器能力。

### 3.9 codec 子包（N=2）

```java
public final class CodecUtil {                                   // 无状态工具（全 static）
    private CodecUtil();
    public static byte[] gunzip(byte[] raw);                     // null / 空数组原样返回；失败抛 CodecException
}
public final class CodecException extends RuntimeException {
    public CodecException(String message);
    public CodecException(String message, Throwable cause);
}
```

只提供 gzip 解压，不提供压缩或其它编解码入口。`http.gzip` 配置键、`Accept-Encoding` 决策、`HttpConfig` 依赖不在本子包（是否传入压缩字节由调用方决定）。

## 4. 调用流程（Mermaid）

### 4.1 ip 查询三模式（同一入口，模式只影响 Config 策略）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Ip as IpSearcher / IpKit
    participant Dep as IpDeps
    participant S as IpSession(internal)
    participant R as Ip2Region(内核)
    participant P as RegionParser
    Biz->>Ip: open(v4,v6,mode) / search(ip)
    Ip->>Dep: requireIp2Region()
    Dep--xIp: 缺失→IpException(可读)
    Ip->>S: build(v4,v6,mode)
    S->>R: Ip2Region.create(v4Cfg, v6Cfg)
    Note over R: 内部 SearcherPool（searchers / fairLock）
    S->>R: search(ip)  // 内核自动 v4/v6 路由
    R-->>S: "国家|省|市|ISP|iso"
    S->>P: parse(raw)
    P-->>S: IpRegion（"0"/"Reserved"→""）
    S-->>Biz: IpRegion（三模式结果一致）
    Biz->>Ip: close()
    Ip->>R: close()（幂等；再 search→IpException）
```

### 4.2 captcha 生成与校验（一次性消费）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant K as CaptchaKit
    participant T as TokenGenerator
    participant I as ImageGenerator
    participant St as CaptchaStore(LRU/Cluster)
    Biz->>K: generate(CHAR/ARITHMETIC)
    K->>T: createToken()+buildQuestion(type)
    T-->>K: token + answer
    K->>I: draw(question)
    I-->>K: pngBytes
    K->>St: save(token, answer, now+ttl)
    K-->>Biz: Captcha(token, pngBytes, expireAt)
    Biz->>K: verify(token, input)
    K->>St: consume(token)
    alt token 存在且未过期且输入正确
        St->>St: remove(token)（一次性消费）
        K-->>Biz: true
    else 失败（错答案/过期/已消费/超限）
        St->>St: fail(token) 计数，超限 remove
        K-->>Biz: false
    end
```

### 4.3 qr 生成与识别

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant K as QrUtil
    participant D as QrDeps(internal)
    participant I as ImageCodec(internal)
    participant Z as ZXing core(optional)
    Biz->>K: encode(text[, options])
    K->>D: requireZxing()
    D--xK: 缺失→QrException(可读)
    K->>Z: MultiFormatWriter.encode(text, ec, w, h, margin)
    Z-->>K: BitMatrix
    K->>I: toPng(BitMatrix)
    I-->>K: pngBytes
    Biz->>K: decode(pngBytes 或 InputStream)
    K->>I: toBitMatrix(输入)
    I-->>K: BitMatrix
    K->>Z: MultiFormatReader.decode(BitMatrix)
    Z-->>K: 文本
    K-->>Biz: String（InputStream 变体不关闭调用方流）
```

### 4.4 mask 注册与取用

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Kit as MaskKit
    participant R as MaskManager(internal, CHM)
    participant Def as DefaultMasks(internal)
    participant U as MaskUtil
    Note over R,Def: 初始化：DefaultMasks 注册 phone/idCard/bankCard/email/name/fixedPhone/password/address/ip（不可删）
    Biz->>Kit: register(name, fn)
    alt name 已存在
        Kit--xBiz: MaskException(已存在)
    else 新增
        Kit->>R: putIfAbsent(name, fn)
    end
    Biz->>Kit: replace(name, fn)
    alt name 不存在
        Kit--xBiz: MaskException(不存在)
    else 覆盖（含默认规则）
        Kit->>R: put(name, fn)
    end
    Biz->>Kit: maskPhone(x) 等九条具名脱敏
    Kit->>R: get(name)
    alt 未注册
        Kit--xBiz: MaskException(未注册)
    else 命中
        R-->>Kit: UnaryOperator<String>
        Kit->>Kit: fn.apply(x)（replace 后跟随新 fn）
    end
    Biz->>U: mask(value, l, r[, c])
    U-->>Biz: 按保留位数打码（结果仅由入参决定）
```

### 4.5 kdf 密钥派生（三算法分派）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Kit as KdfUtil
    participant Err as KdfErrors(internal)
    participant H as HkdfEngine(internal)
    participant P as Pbkdf2Engine(internal)
    participant M as HmacEngine(internal)
    participant JCE as javax.crypto.Mac (JDK)
    Biz->>Kit: derive(spec, ikm) 或 derive(spec, ikm, data)
    Kit->>Err: 校验 spec/ikm 非空（缺失→KdfException 可读）
    alt algorithm = HKDF
        Kit->>H: derive(spec, ikm)（data 忽略）
        H->>JCE: Mac.getInstance("Hmac"+hash)
        H->>H: extract HMAC(salt, IKM) → PRK；expand HMAC(PRK, info‖counter) 循环到 keyLen
    else algorithm = PBKDF2
        Kit->>P: derive(spec, ikm)（data 忽略）
        P->>JCE: Mac.getInstance("Hmac"+hash) + SecretKeySpec(ikm, ...)
        P->>P: 手动 PRF 循环 RFC8018 §5.2：DK=T_1‖…‖T_l，T_i=F(P,S,c,i)
    else algorithm = HMAC
        Kit->>M: derive(spec, ikm, data)（data 传 null→空字节）
        M->>JCE: init(SecretKeySpec(ikm=secret)); doFinal(data=message)
        M->>M: keyLen≤HashLen 截前 keyLen；超过按 RFC5869 expand 风格循环扩展
    end
    Kit-->>Biz: byte[] 密钥（keyLen 字节）
```

## 5. 依赖与门禁

### 5.1 依赖清单（artifact / version / scope）

| 依赖 | scope | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | 经 `aifei-cache` 以 optional 传递引入（本模块 pom 未直接声明） | 生态底座；本模块源码零引用、不传递 |
| `org.lionsoul:ip2region:3.3.7` | optional | ip 内核，只在 `ipdb/internal` 引用；缺失 → `IpException` |
| `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | optional | captcha 集群存储，只在 `captcha/internal` 反射探测；缺失 → `CaptchaException` |
| `com.google.zxing:core:3.5.3` | optional | qr 内核，只在 `qr/internal` 引用；零传递依赖；不引 javase；缺失 → `QrException` |
| `com.maxmind.db:maxmind-db:2.1.0` | optional | GeoLite2 读取器（Apache-2.0），只在 `ipdb/internal` 引用；零传递依赖（不拖 httpclient / jackson / commons-*）；缺失 → `IpException` |
| `junit:junit:4.13.2` | test | 单测与门禁 |

版本属性收口到根 pom（兼 BOM）：`ip2region.version` / `zxing.version` / `maxmind-db.version` / `aifei-cache.version`。零日志绑定（禁 slf4j / logback / log4j）、零 DB、零 Web；本模块无已声明例外。`kdf` / `crypto` / `random` / `xml` / `codec` 均为纯 JDK 工具，不引入任何第三方内核。

### 5.2 optional 依赖与消费方声明

1. 消费方需自行声明要用的内核坐标（表见 §5.1）；`mvn dependency:tree` 中它们标 `optional` 且不向下游传递。
2. 未声明内核时，其未触及该能力的代码路径不受影响；首次调用该能力抛可读模块异常（消息含依赖坐标、保留底层 cause），不裸抛 `NoClassDefFoundError`。
3. 不得改为强依赖，不得为消费方增加兼容方法或转发类型。
4. 读取器版本三处同步：根 pom 属性、`IpErrors.missingGeoDependency` 消息坐标、`THIRD_PARTY_NOTICES.md`。

### 5.3 第三方许可署名

`THIRD_PARTY_NOTICES.md` 逐一记录每个第三方运行内核的版权归属、许可 SPDX 标识与来源地址，以及 ip2region 的 Apache-2.0 OR MIT 双许可说明；不粘贴许可全文（全文随各依赖 jar 自带）。署名范围：`org.lionsoul:ip2region:3.3.7`、`com.maxmind.db:maxmind-db:2.1.0`、`com.google.zxing:core:3.5.3`，以及数据文件 GeoLite2-City（CC BY-SA 4.0，须保留 MaxMind 署名句）；`io.github.gollyhu:aifei-cache` 为生态自家模块、`junit` 仅 test scope，均不列入。

### 5.4 门禁 `ArchitectureBoundaryTest`（34 例）

在 `aifei-tools/` 根目录执行；新增例外须先改本文再改断言。公共面断言一律「文件数 + 类型集合相等」，防同名替换；边界断言按包级允许，不写死单文件名。

| # | 方法 | 判定口径 |
| --- | --- | --- |
| ① | `rootPackageEmpty` | 根包 `cn/hg/aifei/tools/` 直接子级 `.java` 精确 0 |
| ② | `ipPublicSurfaceExact` | `ipdb/` 精确 5 且集合 = {IpSearcher, IpKit, IpRegion, IpException, IpQueryMode} |
| ③ | `captchaPublicSurfaceExact` | `captcha/` 精确 4 且集合 = {Captcha, CaptchaKit, CaptchaType, CaptchaException} |
| ④ | `ip2regionOnlyInIpInternal` | `import org.lionsoul.` 仅 `ipdb/internal/` |
| ⑤ | `cacheOnlyInCaptchaInternal` | `import cn.hg.aifei.cache.` 仅 `captcha/internal/` |
| ⑥ | `noFrameworkReference` | 全模块禁 `import cn.aifei.` |
| ⑦ | `noWebSqlOrLogBinding` | 禁 `io.undertow.` / `java.sql.` / `org.slf4j.`；pom 不声明日志绑定 |
| ⑧ | `publicSignaturesNoThirdParty` | 公共层源码无 `org.lionsoul.` / `com.google.zxing.` / `com.maxmind.` / `cn.aifei.` / `cn.hg.aifei.cache.` 字面量 |
| ⑨ | `java8Compatibility` | 禁 `var` / `record` / `List.of(` / `Map.of(` / `Set.of(` / text block / `sealed` / `instanceof` 模式匹配 |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 仅 `IpDeps.java` / `CaptchaDeps.java` |
| ⑪ | `errorMessagesOnlyInErrors` | 消息前缀只在对应 `*Errors.java`（测试断言与公共 javadoc 除外） |
| ⑫ | `regionParsingOnlyInParser` | region 分隔符与 `"0"` / `"Reserved"` 归空串唯一实现在 `RegionParser` |
| ⑬ | `noServiceProvider` | 禁 `ServiceLoader` / `META-INF/services` |
| ⑭ | `testSourcesOfflineOnly` | 测试源 URL host 仅 `127.0.0.1` / `localhost`（`IpSampleData` base64 常量允许） |
| ⑮ | `qrPublicSurfaceExact` | `qr/` 精确 4 且集合 = {QrUtil, QrOptions, QrErrorCorrection, QrException} |
| ⑯ | `zxingOnlyInQrInternal` | `import com.google.zxing.` 仅 `qr/internal/` |
| ⑰ | `maskPublicSurfaceExact` | `mask/` 精确 3 且集合 = {MaskUtil, MaskKit, MaskException} |
| ⑱ | `kdfPublicSurfaceExact` | `kdf/` 精确 4 且集合 = {KdfUtil, KdfSpec, KdfHash, KdfException} |
| ⑲ | `cryptoOnlyInKdfInternal` | `javax.crypto.` 仅 `kdf/internal` / `crypto/internal` / `random/internal`；`java.security.` 另含 `captcha/internal`（既有 `SecureRandom`） |
| ⑳ | `kdfPrefixOnlyInErrors` | `kdf: ` 前缀仅 `KdfErrors.java` |
| ㉑ | `publicSignaturesNoThirdPartyKdf` | `kdf/` 公共层零 `javax.crypto.` / `java.security.` / 第三方 / 框架字面量 |
| ㉒ | `cryptoPublicSurfaceExact` | `crypto/` 精确 2 且集合 = {CryptoUtil, CryptoException} |
| ㉓ | `randomPublicSurfaceExact` | `random/` 精确 2 且集合 = {RandomUtil, RandomException} |
| ㉔ | `xmlPublicSurfaceExact` | `xml/` 精确 2 且集合 = {XmlUtil, XmlException} |
| ㉕ | `codecPublicSurfaceExact` | `codec/` 精确 2 且集合 = {CodecUtil, CodecException} |
| ㉖ | `cryptoPrefixOnlyInErrors` | `crypto: ` 前缀仅 `CryptoErrors.java` |
| ㉗ | `randomPrefixOnlyInErrors` | `random: ` 前缀仅 `RandomErrors.java` |
| ㉘ | `xmlPrefixOnlyInErrors` | `xml: ` 前缀仅 `XmlErrors.java` |
| ㉙ | `codecPrefixOnlyInErrors` | `codec: ` 前缀仅 `CodecErrors.java` |
| ㉚ | `publicSignaturesNoThirdPartyCrypto` | `crypto/` 公共层零 JDK 加密 / 第三方 / 框架字面量，并禁协议串（GUID / `sortedSign` / `canonical` / `"signature"`） |
| ㉛ | `publicSignaturesNoThirdPartyRandom` | `random/` 公共层零 `java.security.` 等字面量，并禁 `Captcha` / `TokenGenerator` / `ImageGenerator` |
| ㉜ | `publicSignaturesNoThirdPartyXml` | `xml/` 公共层零第三方字面量，并禁 `"<xml>"` / `ToUserName` / `FromUserName` |
| ㉝ | `publicSignaturesNoThirdPartyCodec` | `codec/` 公共层零第三方字面量，并禁 `http.gzip` / `Accept-Encoding` / `HttpConfig` |
| ㉞ | `geoipOnlyInIpInternal` | `com.maxmind.` 字面量仅 `ipdb/internal/`；公共层禁该坐标（坐标只允许出现在 `IpErrors`） |

门禁之外另需构建期核对：主 JAR 全 class major = 52（`javap -verbose` 抽查），`mvn dependency:tree` 符合 §5.1（maxmind-db 下无子节点，无 httpclient / jackson / commons-*）。`SourceReuseComplianceTest` 静态扫描五个 JDK 原语子包（含 internal）与对应测试源码：版权头为仓库统一原创声明、不含 `aifei vip 订阅用户` / `詹波` / `aifei.cn` / `Copyright 2011-2035`、不含来源协议串（`sortedSign` / RFC6455 GUID / `canonical` / `"<xml>"` / `ToUserName` / `http.gzip` / `Accept-Encoding` / `HttpConfig` / `Captcha` / `TokenGenerator` / `ImageGenerator`）。

## 6. 跨文件约定 + 异常语义 + 测试样本

### 6.1 命名与唯一定义点

- 后缀：无状态工具 `XxxUtil`（全 static，结果只由入参决定）；有状态门面 `XxxKit`（操作有生命周期的会话 / 注册表 / 存储）；值对象 / 会话用名词（`IpSearcher` / `IpRegion` / `Captcha` / `QrOptions` / `KdfSpec`）；枚举与异常按 Java 习惯；internal 用 `Deps` / `Errors` / `Session` / `Parser` / `Store` / `Generator` / `Manager` / `Codec` / `Engine` / `Registry` 类语义，不另立 `Helper` / `Support` / `Tool`。
- 唯一定义点：依赖探测 = `IpDeps` / `CaptchaDeps`；异常构造与消息 = 各 `*Errors`；region 五段解析 = `RegionParser`；Config 构建与 close 幂等 = `IpSession`；token 随机与题目生成 = `TokenGenerator`；`BitMatrix` ↔ PNG = `ImageCodec`；mask 注册表（唯一 `ConcurrentHashMap`）= `MaskManager`；九个默认规则初始注册 = `DefaultMasks`；三算法引擎 = `HkdfEngine` / `Pbkdf2Engine` / `HmacEngine`（`MacFactory` 收敛 `Mac` 获取）；SHA-1 / HMAC / 常量时间比较 = `Sha1Engine` / `HmacEngine` / `ConstantTimeEngine`；随机取样 = `RandomEngine`；DOM 解析与 XXE 硬化 = `XmlParser`；gzip 解压 = `GzipEngine`。
- 每类规则只一处；公共 javadoc 简体中文、写全标签；文件头统一版权块；源码 UTF-8、4 空格缩进、`.md` 用 CRLF。
- 值对象访问器：按根 `AGENTS.md`「值对象访问器默认不带 `get` 前缀」，公共值对象 `IpRegion` / `Captcha` / `QrOptions` / `KdfSpec` 与 internal 值对象（`TokenGenerator.Question`）的访问器一律不带 `get` 前缀、与字段同名（`country()` / `token()` / `size()` / `algorithm()` 等）；不保留 `getXxx()` 兼容重载，公共面门禁按当前方法名逐字断言。

### 6.2 异常语义表（唯一措辞来源 `*Errors`）

**ip（前缀 `ip: `）**

| 场景 | 行为 / 消息 | cause |
| --- | --- | --- |
| null 参数（路径 / ip / mode） | `ip: {method} argument {name} must not be null` | — |
| v4、v6 路径都为 null | `ip: at least one of v4/v6 xdb path must be provided` | — |
| 非法 IP 文本 | `ip: invalid ip address "{ip}"` | `InetAddressException` |
| xdb 不可读 | `ip: xdb file not readable: {path}` | IO 异常 |
| 依赖缺失 | `ip: org.lionsoul:ip2region:3.3.7 is required, add it to your dependencies` | 链接错误 |
| 会话已 close 后再 search | `ip: session is closed, create a new IpSearcher` | — |
| 解析失败 / 搜索异常 | `ip: failed to parse region "{raw}"` / `ip: search failed for "{ip}", cause: {msg}` | 原异常 |
| `enableGeoIp(null)` | `ip: enableGeoIp argument mmdbPath must not be null` | — |
| `enableGeoIp("")` / 全空白 | `ip: enableGeoIp argument mmdbPath must not be blank` | — |
| mmdb 路径不存在 / 非普通文件 / 不可读（`enableGeoIp` 当场 fail-fast） | `ip: mmdb file not readable: {path}` | fail-fast 时无 cause |
| mmdb 内容非法（非 MMDB / 损坏）或打开失败（建会话时） | `ip: mmdb file not readable: {path}` | `IOException`（含 `InvalidDatabaseException`） |
| GeoLite2 读取器依赖缺失（建会话时） | `ip: com.maxmind.db:maxmind-db:2.1.0 is required, add it to your dependencies` | `ClassNotFoundException` / `LinkageError` |
| GeoIP 侧 IP 文本非法 | 复用 `ip: invalid ip address "{ip}"`（逐字不变） | `InetAddressException` |
| GeoIP 单次查询 `IOException` / 无记录 | 不抛，回退单源 ip2region（见 §7.4） | — |

**captcha（前缀 `captcha: `）**

| 场景 | 行为 / 消息 |
| --- | --- |
| ttl / capacity / maxFailures ≤ 0 | `captcha: {name} must be positive, but was: {n}` |
| 启用集群存储但无 aifei-cache | `captcha: io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT is required for cluster store` |
| token 无效 / 已消费 / 过期 / 错误次数超限 | `verify` 返回 `false`（不抛异常） |
| 系统级错误（存储不可用等） | 抛 `CaptchaException` 并保留 cause |

**qr（前缀 `qr: `）**

| 场景 | 行为 / 消息 | cause |
| --- | --- | --- |
| ZXing 依赖缺失 | `qr: com.google.zxing:core:3.5.3 is required, add it to your dependencies` | 链接错误 |
| `encode(null)` | `qr: text must not be null` | — |
| `decode(null)` / `decode(空 byte[])` | `qr: image bytes must not be null or empty` | — |
| encode 失败（内容过长 / EC 不匹配等） | `qr: failed to encode text, cause: {msg}` | 原异常 |
| decode 失败（无法识别 / 格式非法等） | `qr: failed to decode image, cause: {msg}`，不返回 null | 原异常 |
| 空串 `""` 输入 | 合法内容：`encode("")` 正常出图，`decode` 还原为空串 | — |

空串往返实现：`ImageCodec` 以 Unicode 私有区单字符 `\uE000` 作内部哨兵——`encode` 遇空串先替换为该哨兵，`decode` 仅当结果恰为该单字符时归一为空串。已知边界：文本恰为单个 U+E000 时会被误归一为空串；该字符不作常规文本，此边界不列入验收。

**mask（前缀 `mask: `）**

| 场景 | 行为 / 消息 |
| --- | --- |
| register 同名已存在 | `mask: rule "{name}" already registered` |
| replace 同名不存在 / use 未注册 | `mask: rule "{name}" is not registered` |
| name / fn 为 null | `mask: rule name must not be null` / `mask: mask function must not be null` |
| value 为 null / 空串（`MaskUtil.mask` 与九条具名脱敏统一口径） | 返回 `null` / 返回空串 `""`，不抛异常 |
| `keepLeft` / `keepRight` 为负数 | `mask: keepLeft and keepRight must not be negative` |
| `maskIp` 文本分段 | 含 `.` 按 `.` 分段；含 `:` 视为 IPv6，`::` 先展开为完整 8 段再分段（保留首段，其余每段一个 `*`）；等价写法结果一致（`2001:db8:85a3::8a2e:370:7334` 与 `2001:db8:85a3:0:0:8a2e:370:7334` 均 → `2001:*:*:*:*:*:*:*`）；两者皆无则保留首字符 + 其余等长 `*`；畸形输入按宽松退化处理、不抛异常 |

**kdf（前缀 `kdf: `）**

| 场景 | 行为 / 消息 | cause |
| --- | --- | --- |
| spec 为 null | `kdf: spec must not be null` | — |
| ikm 为 null | `kdf: input key material must not be null` | — |
| hash 为 null | `kdf: hash must not be null` | — |
| algorithm 非法 | `kdf: unknown algorithm "{alg}", expected one of: HKDF, PBKDF2, HMAC` | — |
| keyLen ≤ 0 | `kdf: keyLen must be positive, but was: {n}` | — |
| PBKDF2 salt 为 null | `kdf: salt must not be null for PBKDF2` | — |
| PBKDF2 iterations ≤ 0 | `kdf: iterations must be positive, but was: {n}` | — |
| HKDF keyLen 超过 255 × HashLen | `kdf: keyLen {n} exceeds RFC5869 maximum {max} for {hash}` | — |
| 底层 JDK 算法不可用 | `kdf: algorithm "{alg}" not available in this JDK, cause: {msg}` | `NoSuchAlgorithmException` |
| 派生过程运行时异常 | `kdf: derive failed for {alg}-{hash}, cause: {msg}` | 原异常 |

**crypto（前缀 `crypto: `）**：`crypto: text must not be null`、`crypto: key must not be null`、`crypto: data must not be null`、`crypto: algorithm "{alg}" not available in this JDK, cause: {msg}`、`crypto: hmac failed, cause: {msg}`。

**random（前缀 `random: `）**：`random: length must not be negative, but was: {n}`。

**xml（前缀 `xml: `）**：`xml: content must not be null or empty`、`xml: failed to parse content, cause: {msg}`、`xml: missing root element`、`xml: XXE protection feature not supported, cause: {msg}`、`xml: text must not be null`。

**codec（前缀 `codec: `）**：`codec: gunzip failed, cause: {msg}`（保留 cause；null 与空数组原样返回不抛异常）。

区域字段「0」语义：五段字段永不为 null；raw 值为 `"0"` 或 `"Reserved"` 归一为空串 `""`；查不到 IP 返回五字段全 `""` 的非 null 对象。理由：对外语义干净，调用方无需识别内核哨兵。

### 6.3 默认值与并发口径

- 默认查询模式 `VECTOR_INDEX`：512 KiB 固定索引缓存、约 100µs，内存 / 性能折中最佳。`IpKit` 两参重载与 `IpSearcher.open` 两参重载均用它。
- 并发 = 实例独占 + 内核 `SearcherPool`：每个 `IpSearcher` 会话独占一个 `Ip2Region`，线程安全由内核池保证（searchers = `availableProcessors()`、fairLock = false，internal 设定，不暴露为公共配置项）。不自建 `ThreadLocal`，不裸用 `xdb.Searcher`。
- 验证码默认：TTL 120 秒、进程内存储容量 10000、失败上限 5；容量满按最近最少使用淘汰。
- 各 `XxxUtil` 全 static、无实例字段；`RandomEngine` 的 `SecureRandom` 是唯一共享可变状态；`XmlParser` 每次新建 `DocumentBuilder`；公共方法均可并发调用。

### 6.4 测试样本策略

- 全部测试零联网；不提交 xdb 二进制——最小 v4 / v6 xdb 以 gzip + base64 常量固化在 `support/IpSampleData.java`，首次取用解码到 `target/`。
- 样本内容（真实 ip2region 3.3.7 的 xdb 结构 3.0 生成后固化）：境内 IPv4 中文五段、境外 IPv4 英文五段、Reserved 保留段、含 `"0"` 哨兵段、IPv6 中文段、IPv6 保留段、未收录 IP。三模式一致性用同一份样本、同一 IP 逐字比对。
- 断言消息逐字照抄 §6.2 与 `*Errors`，不用常量拼期望值；新增失败路径须同时落 `*Errors`、§6.2 表与测试逐字断言三处。
- gzip 样本用 `GZIPOutputStream` 内存生成，XML 样本为内嵌字符串常量，不引测试向量库、不落外部文件。
- 依赖缺失用 `support/HiddenClassClassLoader` 隐藏内核包前缀后反射调用 `*Deps` 探测方法断言可读异常；captcha 集群存储用动态代理内存 Mock（值存 `ConcurrentHashMap`，注册进 `CacheManager`）。GeoLite2 侧样本策略见 §7.6。

## 7. ipdb 双源 GeoLite2

能力全部收在 `ipdb` 子包：公共层不加类型，只加 2 个静态方法；其余八子包零改动。公共类型仍精确 28（`ipdb` 仍精确 5），门禁 34 例，版本保持 `1.0.0-SNAPSHOT`。

### 7.1 选型依据

读取器取 `com.maxmind.db:maxmind-db:2.1.0`（optional、零传递依赖、class major 52）；数据取免费 `GeoLite2-City.mmdb`（CC BY-SA 4.0），由消费方自备、不入仓、不下载。MMDB 以 `Reader.FileMode.MEMORY_MAPPED` 打开，不把整份数据读入堆内存。

IP 文本 → `InetAddress` 复用 ip2region 内核的 `Util.parseIP` + `InetAddress.getByAddress`，禁用 `getByName`（会触发名称解析且 cause 漂移）。这样双源与单源共用同一解析器，合法 / 非法判定与 `InetAddressException` cause 类型一致，`ip: invalid ip address "{ip}"` 可逐字保持不变。同一个 `Reader` 实例线程安全，可在会话内多线程共享。

### 7.2 公共面与开关语义

```java
public final class IpKit {
    private IpKit();
    public static IpRegion search(String v4Xdb, String v6Xdb, String ip);                  // 既有
    public static IpRegion search(String v4Xdb, String v6Xdb, String ip, IpQueryMode mode); // 既有
    public static void enableGeoIp(String mmdbPath);   // 追加：全局开关
    public static void disableGeoIp();                 // 追加：幂等关闭
}
```

`enableGeoIp` 的 javadoc 只能写「GeoLite2 读取器（可选依赖）」（公共层禁 `com.maxmind.` 字面量），并写明：默认关闭、幂等、显式传路径、不得为 null / 空白、路径须存在且可读否则当场抛 `IpException`（含具体路径）、仅影响之后新建的会话、失败不静默降级。`disableGeoIp` 写明：幂等、不关闭已打开会话的读取器、之后新建会话回到单源。

| 场景 | 行为 |
| --- | --- |
| 首次 `enableGeoIp(path)` | 校验通过 → 写入 `volatile` 路径 |
| 重复 `enableGeoIp`（同路径 / 异路径） | 覆盖写，不抛异常；已打开会话不受影响 |
| `enableGeoIp(null)` | `ip: enableGeoIp argument mmdbPath must not be null` |
| `enableGeoIp("")` / 全空白 | `ip: enableGeoIp argument mmdbPath must not be blank` |
| `enableGeoIp(路径不存在 / 非普通文件 / 不可读)` | `ip: mmdb file not readable: {path}`（fail-fast） |
| `disableGeoIp()`（任意次数） | 置空路径，不抛异常，不关闭任何读取器 |

### 7.3 internal 类型职责与签名（非承诺）

```java
public interface GeoIpReader {                                     // 读取器抽象，签名只含 JDK 类型
    Map<String, Object> lookup(String ip) throws java.io.IOException;   // 无记录返回 null；IP 非法抛 IpException
    void close() throws java.io.IOException;
}
public interface ReaderFactory {                                   // GeoIpState 的嵌套接口：reader 创建唯一定义点
    GeoIpReader open(String mmdbPath);                             // 失败抛 IpException(unreadableMmdb)
}
public final class MmdbReader implements GeoIpReader {             // 全模块唯一 import com.maxmind. 的文件
    public static GeoIpReader open(String mmdbPath);               // Reader(File, MEMORY_MAPPED) + getMetadata() 校验
    public Map<String, Object> lookup(String ip) throws java.io.IOException;
    public void close() throws java.io.IOException;
}
public final class GeoIpMapper {                                   // 五段映射唯一定义点
    public static IpRegion toRegion(Map<String, Object> data);     // data 为 null → 五段全空串
}
public final class GeoIpState {                                    // 全局开关持有者（volatile + 幂等）
    public static void enable(String mmdbPath);                    // 校验 null / blank / isFile / canRead → 写 volatile
    public static void disable();                                  // 置 null，幂等
    public static String currentPath();                            // null 表示关闭；会话快照唯一来源
    public static GeoIpReader openReader(String mmdbPath);         // 经当前工厂创建（默认 MmdbReader.open）
    public static void useReaderFactory(ReaderFactory factory);    // 测试注入接缝；传 null 恢复默认工厂
}
// IpDeps 追加：requireGeoIp()——Class.forName("com.maxmind.db.Reader", false, loader)（两参重载，不触发静态初始化）
// IpErrors 追加：blankArgument(method, name) / unreadableMmdb(path) / unreadableMmdb(path, cause) / missingGeoDependency(cause)
```

`GeoIpMapper` 取值口径（冻结）：`country` ← `country.names.en` → `country.names["zh-CN"]` → `""`；`province` ← `subdivisions[0].names.en` → `[0].names["zh-CN"]` → `""`（无 `subdivisions` / 空数组 → `""`）；`city` ← `city.names.en` → `city.names["zh-CN"]` → `""`；`isoCode` ← `country.iso_code` → `""`（只认 `country`，不读 `registered_country` / `continent`）；`isp` 恒 `""`（GeoLite2-City 无 ISP 字段）。任何中间节点为 null / 类型非预期 → 该段 `""`，不抛 NPE、不返回 `"0"`；不做 trim、不做大小写归一、不做语言探测。

`MmdbReader.open` 内部顺序固定：调用方先 `IpDeps.requireGeoIp()` → `new File(mmdbPath)` → `new Reader(file, MEMORY_MAPPED)` → `getMetadata()`（校验确为 MMDB）→ 任一步 `IOException` 一律 `IpErrors.unreadableMmdb(mmdbPath, e)`。`close()` 以 `AtomicBoolean` 幂等；关闭后 `lookup` 抛 `IpErrors.closed()`。

### 7.4 双源路由与回退语义

```mermaid
flowchart TD
    A["search(ip)"] --> B{"会话已 close？"}
    B -- "是" --> C["抛 IpException<br/>ip: session is closed, create a new IpSearcher"]
    B -- "否" --> D{"ip == null？"}
    D -- "是" --> E["抛 IpException<br/>ip: search argument ip must not be null"]
    D -- "否" --> F{"会话快照的 GeoIpReader != null？"}
    F -- "否" --> Z["ip2region 单源<br/>region.search + RegionParser.parse"]
    F -- "是" --> G["GeoIpReader.lookup(ip)"]
    G -- "InetAddressException" --> H["抛 IpException<br/>ip: invalid ip address \"{ip}\""]
    G -- "IOException" --> Z
    G -- "记录为 null" --> Z
    G -- "记录 Map" --> I["GeoIpMapper.toRegion(entry)"]
    I --> J{"isoCode == \"CN\"？"}
    J -- "否（含空串）" --> K["直接返回 GeoLite2 五段<br/>isp 恒为空串"]
    J -- "是" --> Z
    Z --> L["返回 IpRegion（五段永不为 null）"]
    K --> L
```

总原则：可用性优先、系统性故障必须可见——能归因到单个 IP 数据缺失的回退单源，不能归因的抛可读异常。

| 类别 | 场景 | 行为 |
| --- | --- | --- |
| 依赖缺失 | 类路径无读取器 | 抛 `IpException`（`ip: com.maxmind.db:maxmind-db:2.1.0 is required, add it to your dependencies`），保留 cause，不裸抛 `NoClassDefFoundError`；时机 = 建会话 |
| 记录不存在 | 保留段（`10.1.1.1`）/ 库中无该网段 | 不抛，回退单源 ip2region，结果与开关关闭时逐字一致 |
| 单次查询 `IOException` | `ClosedDatabaseException` / `InvalidDatabaseException` / 其它 IO | 不抛，回退单源 |
| 单次查询 `RuntimeException`（如 `DeserializationException`） | 视为系统性坏库 | 抛 `IpException`：`ip: search failed for "{ip}", cause: {msg}`，保留 cause，不静默降级 |
| 库整体不可用 | 损坏 / 非 MMDB | 已在建会话期 fail-fast（构造 + `getMetadata()` 校验） |
| 会话 `close()` 后再 `search` | — | 先判 `closed` 抛 `ip: session is closed, create a new IpSearcher`，不走回退 |
| 中国判定 | — | `isoCode == "CN"`；`isoCode` 为 `""` 视为非 CN，直接返回 GeoLite2 五段（此时五段可能全为空串），不再查 ip2region。不得用 country 字符串匹配（`zh-CN` 库返回「中国」、`en` 库返回 `China`） |

### 7.5 开关时序与校验时机

- 会话在 `open` 时快照全局设置，`search` 不再读全局状态：reader 是会话字段，全局状态只决定「建会话时是否建 reader」，二者同一时刻取定；避免查询中途换库导致会话内语义漂移；`close()` 的「两资源各恰好 1 次」成为纯粹会话内因果。契约后果：`disableGeoIp()` 后已打开的会话继续按快照走双源，只有之后新建的会话回到单源。
- `mmdbPath` 的 null / 空串 / 不存在 / 不可读在 `enableGeoIp` 当场 fail-fast（只做 `File.isFile()` / `canRead()`，无需加载可选依赖）。mmdb 内容合法性需构造 `Reader`、会长期占资源，故归建会话期判定；两者消息同一条 `ip: mmdb file not readable: {path}`。
- GeoLite2 依赖缺失在建会话时探测（`IpDeps.requireGeoIp()`），不在 `enableGeoIp` 期探测：与 `requireIp2Region()` 的「首次使用能力即探测」口径一致，且保证「拿到的会话一定能服务双源」。
- 全部会话 close 后再 enable 另一路径，新路径只影响之后新建会话；reader 全部会话私有，无全局引用计数，无泄漏与双关闭风险。
- 并发可见性用 `volatile` 单字段（`GeoIpState.mmdbPath`）与 `volatile` 工厂字段；`enable` / `disable` 为无锁覆盖写，天然幂等；`currentPath()` 单次读即可快照。reader 由各会话各自打开，不全局共享。

`IpSession` 接线顺序即契约：

```java
// 建会话：既有成功/失败顺序逐字保留，GeoIP 动作一律排在其后
build(v4Xdb, v6Xdb, mode):
    if (v4Xdb == null && v6Xdb == null) throw IpErrors.noPath();
    if (mode == null) throw IpErrors.nullArgument("open", "mode");
    v4Config/v6Config ← config(...)；失败 → IpErrors.unreadableXdb(...)
    region ← Ip2Region.create(v4Config, v6Config)；失败 → IpErrors.unreadableXdb(...)
    mmdbPath ← GeoIpState.currentPath();                    // 快照，仅此一次
    reader ← null
    if (mmdbPath != null) {
        try {
            IpDeps.requireGeoIp();                          // 缺失 → IpException（含坐标）
            reader ← GeoIpState.openReader(mmdbPath);        // 失败 → IpException(unreadableMmdb)
        } catch (RuntimeException e) {
            region.close();                                 // 不留半个会话
            throw e;
        }
    }
    return new IpSession(region, reader)

// 查询：closed / null 先判，判定顺序与既有实现一致
search(ip):
    if (closed.get()) throw IpErrors.closed();
    if (ip == null) throw IpErrors.nullArgument("search", "ip");
    if (reader != null) {
        Map entry = null
        try { entry ← reader.lookup(ip) }                   // IpException 原样上抛（invalidIp 消息不变）
        catch (IOException e) { entry ← null }              // 回退，不抛
        catch (IpException e) { throw e }                    // 不二次包裹
        catch (RuntimeException e) { throw IpErrors.searchFailed(ip, e) }
        if (entry != null) {
            IpRegion geo ← GeoIpMapper.toRegion(entry)
            if (!"CN".equals(geo.isoCode())) return geo    // 非 CN（含空串）直返
        }
        // 记录为 null / IO 回退 / isoCode == "CN" → 落到单源
    }
    raw ← region.search(ip)（既有 try/catch）
    return RegionParser.parse(raw)

// 关闭：两资源各恰好 1 次；先 GeoLite2 后 ip2region；首个失败统一收敛
close():
    if (closed.compareAndSet(false, true)) {
        failure ← null
        if (reader != null) { try { reader.close() } catch (IOException e) { failure ← e } }
        try { region.close() } catch (InterruptedException e) { Thread.currentThread().interrupt(); if (failure == null) failure ← e }
        if (failure != null) throw IpErrors.closeFailed(failure)
    }
```

非 IO 运行时异常的收敛只在 `IpSession.search` 一处（`MmdbReader.lookup` 不二次包裹）；桩注入路径与真实读取器路径行为一致。

### 7.6 测试样本与判据锚点

- 不提交二进制、不联网下载。`GeoLite2-City.mmdb` 解压后约 49 MB，严禁入仓、入 `src/test/resources`、入 base64 常量；`maxmind-db` 主 jar 不含 `Writer`，故 mmdb 无法在仓库内生成，样本策略走「桩 + 默认关闭的集成用例」。
- 默认必跑：经 `GeoIpState.ReaderFactory` 注入桩 `support/GeoIpStub`，覆盖 en / 仅 zh-CN / names 全缺 / isoCode = CN / 非 CN / 空 / 记录 null / 抛 `IOException` / 抛 `RuntimeException`，并对 `open` / `lookup` / `close` 计数；路径校验用 `target/` 下 1 字节占位文件与 10 字节非 MMDB 文件（验证默认工厂打开期失败）。
- 真实 mmdb 用例 `GeoIpIntegrationTest` 仅在 `-Dgeoip.integration=true` 时执行（`Assume` 只在未开开关时跳过），开启后文件缺失 / 不可读 / 内容非法一律失败；mmdb 路径经 `-Dgeoip.mmdb=<path>` 传入，不写死源码。任何 enable 过开关的用例以 `try/finally` + `@After` 双保险复位（`GeoIpState.useReaderFactory(null)` + `IpKit.disableGeoIp()`）。
- 真实 mmdb 固定断言（`GeoIpMapper` 映射 / 端到端路由）：`128.101.101.101` → `United States` / `Minnesota` / `Minneapolis` / `""` / `US`（非 CN 直返）；`223.5.5.5` → `China` / `Zhejiang` / `Hangzhou` / `""` / `CN`（判定 CN → 二次 ip2region，内嵌样本未收录该 IP → 五段全空串）；`114.114.114.114` → `China` / `""` / `""` / `""` / `CN`；`1.2.3.4` → `Australia` / `""` / `""` / `""` / `AU`（内嵌 xdb 样本把它记为 `中国|北京市|北京市|联通|CN`，两侧刻意相反，用于证伪「误用 ip2region 结果」）；`10.1.1.1` 记录为 null → 回退 → 五段全空串。
- 判据锚点纪律（三档互不撞车）：① 保留段归一 → `10.1.1.1`；② 回退确实发生 → 桩返回 null + 命中样本 `100.1.1.1`（回退后 `isp="电信"` 可观测）；③ 单源未收录 → `203.0.113.5`（真实 mmdb 对它同为 null，不作双源判据）。CN 二次查询分支在内嵌样本与真实 GeoLite2 下交集为空，故该分支只由桩用例覆盖。
- 「两资源各关闭恰好 1 次」用推导链而非直接计数：ip2region 内核不暴露 close 计数，故以三层合取代替——桩侧 `geoIpReader.closeCount() == 1`、`close()` 连调 3 次不抛、关闭后 `search` 抛 `ip: session is closed, create a new IpSearcher`；推导依据是 `IpSession.close()` 的 CAS 块内含且仅含两处释放（reader 在 try、ip2region 在 finally）。不为 ip2region 加计数接缝，不在 `IpSession` 加测试专用状态。
- 已知限制：`Util.parseIP` 对 `"1.2.3"` / hostname 形式文本的宽松接受是内核既有行为，双源路径沿用、不收紧；测试不把 hostname 用例当「离线」证据（门禁⑭只扫 URL）。需要严格口径时在调用前自行校验入参为字面量 IPv4 / IPv6。

## 8. 扩展新工具约定

1. 新增子包 `cn.hg.aifei.tools.<工具>`：公共类型放子包直接子级、实现落 `<子包>/internal/`；根包仍精确 0 类型，`<新工具>/internal` 不得被其它子包 import。
2. 门禁纯追加：追加公共面精确集合断言、新内核 import 边界断言、消息前缀断言、公共签名零第三方扫描；既有 34 例不删改、不放宽。
3. 不改既有 28 类型与签名；公共签名只含 JDK + 本模块类型、不写 `throws`、javadoc 写全；后缀沿用 `Util`（无状态）/ `Kit`（有状态门面），不另立 `Helper` / `Support` / `Tool`。
4. 新内核一律 `optional`、阻断传递、版本用独立 pom 属性、署名同步 `THIRD_PARTY_NOTICES.md`；缺失时首次调用抛可读模块异常；探测逻辑集中在 `<Tool>Deps`。
5. 不为多工具引入统一接口、公共基类、`common/` 抽象层或共享注册表；允许复用约定与范式，不复用代码抽象。
6. 文档与测试同步：先回写本文（子包表、目录结构、逐字签名、异常表、门禁表），再改门禁与代码；`README.md`、`AGENTS.md`、`docs/testing.md` 同步。
7. 版本策略：保持 `1.0.0-SNAPSHOT`，SNAPSHOT 未定版阶段不升位；以 [docs/本地验证与发布.md](../../docs/本地验证与发布.md) §3.1「版本纪律」为准。

## 极简设计取舍

- 根包零公共类型、九个子包隔离；允许复用约定与范式，不复用代码抽象——不为跨工具共性建公共层或基类，保持各工具独立可读。
- 不引入强制第三方：`ip2region` / `maxmind-db` / `zxing-core` / `aifei-cache` 保持 `optional`，其余纯 JDK；零日志绑定、零 DB、零 Web。
- 默认值用常量与约定直白表达，无配置键、无 Plugin、无 SPI；规则仅在各自工具内单点定义，不设跨子包全局状态。
- 纯 JDK 能完成的不引库；不预置空壳或「将来扩展」占位。
- 新工具按既定子包结构、异常与测试范式同构追加，不改变极简的单元边界。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
