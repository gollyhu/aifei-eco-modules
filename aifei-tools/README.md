# aifei-tools

## 1. 定位与场景

把“几十行就能写完、却每个应用都要抄一遍”的极简能力收拢到一个 JAR：**图形验证码、离线 IP 归属地、二维码、通用脱敏、KDF 密钥派生、摘要与消息认证码、安全随机、XML 安全解析、gzip 解压**，九个工具互不相关、各用一个子包，取用哪个就只用哪个，互不牵连。

- 坐标：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT`（`packaging=jar`）
- 包名：`cn.hg.aifei.tools`；Java 8（class major 52）；根包零公共类型
- 九个工具：`captcha` 验证码 / `ipdb` IP 归属地（可选 GeoLite2 双源） / `qr` 二维码 / `mask` 脱敏 / `kdf` 密钥派生 / `crypto` 摘要与认证码 / `random` 安全随机 / `xml` 解析与转义 / `codec` gzip 解压

**适合**：单体或小应用里需要上述某一项能力、又不愿为它单独引一个框架或起一个服务；**不适合**：滑块 / 点选行为验证、短信邮件验证码发送、联网 IP 库、经纬度与风控画像——这些都不在本模块范围内。

## 2. 5 分钟快速开始

加依赖：

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-tools</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

`aifei:1.1.2` 由消费方自带（本模块源码零引用、不传递）。九个工具各给一个最小闭环，按需取用即可。

**脱敏（纯 JDK，零额外依赖）**

```java
import cn.hg.aifei.tools.mask.MaskKit;

String safePhone = MaskKit.maskPhone("13800138000");   // 138****8000
String safeIp = MaskKit.maskIp("192.168.2.1");          // 192.*.*.*
```

**验证码（默认进程内存储，单机开箱即用）**

```java
import cn.hg.aifei.tools.captcha.Captcha;
import cn.hg.aifei.tools.captcha.CaptchaKit;

// 登录页生成验证码，把 token 下发前端、把图片字节写给浏览器
Captcha captcha = CaptchaKit.generate();
String token = captcha.getToken();
byte[] png = captcha.getImageBytes();

// 用户提交后校验：同一个 token 校验成功一次即失效
boolean passed = CaptchaKit.verify(token, userInput);
```

**二维码（需显式引入 `com.google.zxing:core:3.5.3`，只引 `core`、不引 `javase`——后者会额外拖入命令行与图像 IO 库）**

```xml
<dependency>
    <groupId>com.google.zxing</groupId>
    <artifactId>core</artifactId>
    <version>3.5.3</version>
</dependency>
```

```java
import cn.hg.aifei.tools.qr.QrUtil;

byte[] png = QrUtil.encode("https://example.com/order/12345");
String text = QrUtil.decode(png);   // 还原为原文
```

**IP 归属地（需显式引入 `org.lionsoul:ip2region:3.3.7`，xdb 数据文件需自备、显式传路径）**

```xml
<dependency>
    <groupId>org.lionsoul</groupId>
    <artifactId>ip2region</artifactId>
    <version>3.3.7</version>
</dependency>
```

```java
import cn.hg.aifei.tools.ipdb.IpKit;
import cn.hg.aifei.tools.ipdb.IpRegion;

// v4 / v6 数据文件由你自备、显式传路径；本模块不打包、不联网下载
IpRegion region = IpKit.search("/data/ip2region_v4.xdb", "/data/ip2region_v6.xdb", "1.2.3.4");
String country = region.getCountry();   // 中国
```

**GeoLite2 双源增强（可选，需显式引入 `com.maxmind.db:maxmind-db:2.1.0`；mmdb 数据文件同样自备、显式传路径）**

> **有海外业务时建议开启 GeoLite2**：GeoLite2-City 的境外覆盖与准确度优于免费 xdb，境外查询建议以它为准；境内流量仍由 ip2region 提供更细的中文省份 / 城市与运营商。开关默认关闭仅为兼容既有调用方——若你的业务涉及海外用户或境外 IP，建议显式调用 `IpKit.enableGeoIp(...)` 打开。

```xml
<dependency>
    <groupId>com.maxmind.db</groupId>
    <artifactId>maxmind-db</artifactId>
    <version>2.1.0</version>
</dependency>
```

```java
import cn.hg.aifei.tools.ipdb.IpKit;
import cn.hg.aifei.tools.ipdb.IpRegion;

// 默认关闭：不调用 enableGeoIp 时，行为与只用 xdb 时完全一致
IpKit.enableGeoIp("/data/GeoLite2-City.mmdb");   // 全局开关：只影响之后新建的会话
try {
    IpRegion r = IpKit.search("/data/ip2region_v4.xdb", "/data/ip2region_v6.xdb", "223.5.5.5");
} finally {
    IpKit.disableGeoIp();                        // 幂等；不关闭已打开的会话
}
```

打开开关后查询先走 GeoLite2：归属非中国时直接返回（国家 / 省份 / 城市 / ISO 码来自 GeoLite2，运营商为空串），境外覆盖与准确度优于免费 xdb；判定为中国（ISO 码 `CN`）时再用 xdb 补充省份 / 城市 / 运营商，境内数据更细且为中文。数据与许可口径见 §5「IP 数据文件」。

> `ip` / `qr` 的内核以及 `ip` 的 GeoLite2 增强读取器都是**可选依赖**，不会随本模块传递。要用这两个工具，须在你的工程里显式加上对应依赖（见 §5、§7 依赖表）。未引入时首次调用抛可读异常，提示补齐坐标，而不是裸 `NoClassDefFoundError`。`captcha` 单机、`mask`、`crypto`、`random`、`xml`、`codec` 全程零依赖。

**摘要与认证码 / 安全随机 / XML / gzip 解压（纯 JDK，零额外依赖）**

```java
import java.util.Map;

import cn.hg.aifei.tools.crypto.CryptoUtil;
import cn.hg.aifei.tools.random.RandomUtil;
import cn.hg.aifei.tools.xml.XmlUtil;
import cn.hg.aifei.tools.codec.CodecUtil;

String hex = CryptoUtil.sha1Hex("abc");                    // 40 位小写十六进制
String mac = CryptoUtil.hmacSha256("my-secret", "payload"); // 标准 Base64
boolean same = CryptoUtil.constantTimeEquals(mac, received); // 常量时间比较
String nonce = RandomUtil.randomString(16);               // 62 字符集的随机串
String token = RandomUtil.token();                        // 随机令牌：32 字节随机源 → 43 字符 Base64URL
Map<String, String> fields = XmlUtil.parse(xmlText);      // 保序、禁用外部实体
String escaped = XmlUtil.escape("a&b<c>\"d\"'");            // 五实体转义
byte[] plain = CodecUtil.gunzip(compressed);              // null / 空数组原样返回
```

## 3. 常用用法

九个工具各是一个静态门面 / 无状态工具，随取随用，没有装配期、没有配置键。

### 验证码：`CaptchaKit`

```java
import cn.hg.aifei.tools.captcha.*;

Captcha chart = CaptchaKit.generate();                 // 默认字符型
Captcha math = CaptchaKit.generate(CaptchaType.ARITHMETIC);  // 算式型
byte[] png = chart.getImageBytes();
long expireAt = chart.getExpireAt();                   // 过期时刻（毫秒时间戳）

boolean ok = CaptchaKit.verify(chart.getToken(), userInput);  // 一次性消费
```

### IP 归属地：`IpSearcher` / `IpKit`

多次查询用一个会话，用完关闭（可放进 try-with-resources，它实现了 `AutoCloseable`）：

```java
import cn.hg.aifei.tools.ipdb.*;

try (IpSearcher searcher = IpSearcher.open("/data/ip2region_v4.xdb", "/data/ip2region_v6.xdb")) {
    IpRegion a = searcher.search("1.2.3.4");       // 境内，中文五段
    IpRegion b = searcher.search("8.8.8.8");       // 境外，英文五段
    // 五段：getCountry / getProvince / getCity / getIsp / getIsoCode
}
```

只查一次可用便捷门面 `IpKit.search(v4Xdb, v6Xdb, ip)`（内部即“开会话 → 查 → 关”）。

打开 GeoLite2 双源（既有两个 `search` 签名与行为不变）：

```java
import cn.hg.aifei.tools.ipdb.IpKit;

IpKit.enableGeoIp("/data/GeoLite2-City.mmdb");   // 打开开关，仅影响之后新建的会话
// ... 业务查询 ...
IpKit.disableGeoIp();                            // 关闭开关，回到单源
```

| 操作 | 行为 |
| --- | --- |
| 首次 / 重复 `enableGeoIp(path)` | 校验通过后覆盖写全局路径，同路径或异路径都不抛异常；已打开会话不受影响 |
| `enableGeoIp(null)` / 全空白 | 当场抛可读 `IpException`（分别提示不得为 null / 不得为空白） |
| `enableGeoIp(不存在 / 非普通文件 / 不可读)` | 当场抛可读 `IpException`，消息含具体路径，不静默降级 |
| `disableGeoIp()`（任意次数） | 幂等置空，不关闭任何已打开的读取器；之后新建会话回到单源 |

会话在打开时**快照**开关设置：`disableGeoIp()` 之后，已打开的 `IpSearcher` 仍按打开时的设置工作，只有之后新建的会话回到单源。

### 二维码：`QrUtil`

```java
import cn.hg.aifei.tools.qr.*;

byte[] png = QrUtil.encode("订单 12345 已发货");             // 默认 300×300、边距 4、纠错 M
String text = QrUtil.decode(png);                            // byte[] 解码
String fromStream = QrUtil.decode(inputStream);              // 流解码，不关闭你的流
```

### 脱敏：`MaskUtil` 与 `MaskKit`

```java
import cn.hg.aifei.tools.mask.*;

String a = MaskUtil.mask("13800138000", 3, 4);   // 通用：保留左 3 右 4，中间 ****
String b = MaskUtil.mask("13800138000", 3, 4, '#');  // 自定义掩码字符
String c = MaskKit.maskPhone("13800138000");
String d = MaskKit.maskIdCard("110101199001011234");
String e = MaskKit.maskEmail("zhangsan@example.com");
String f = MaskKit.maskPassword("abc123");             // 恒为 ******
```

九个默认规则：`phone` / `idCard` / `bankCard` / `email` / `name` / `fixedPhone` / `password` / `address` / `ip`，均有具名方法 `MaskKit.maskPhone` / `maskIdCard` / `maskBankCard` / `maskEmail` / `maskName` / `maskFixedPhone` / `maskPassword` / `maskAddress` / `maskIp`（读注册表，规则被 `replace` 后自动跟随），也可经 `MaskKit.use("规则名")` 取用；规则可自定义注册与替换（见 §4 场景四）。通用按位打码 `MaskUtil.mask(...)` 只由入参决定。

### 密钥派生：`KdfUtil`（纯 JDK，零额外依赖）

```java
import cn.hg.aifei.tools.kdf.KdfHash;
import cn.hg.aifei.tools.kdf.KdfUtil;
import cn.hg.aifei.tools.kdf.KdfSpec;

// HKDF（RFC 5869）：从 IKM 派生 32 字节密钥，salt/info 可空
KdfSpec hkdf = KdfSpec.hkdf(KdfHash.SHA256, salt, info, 32);
byte[] key1 = KdfUtil.derive(hkdf, ikm);

// PBKDF2（RFC 8018）：口令 + 盐 + 迭代次数派生密钥
KdfSpec pbkdf2 = KdfSpec.pbkdf2(KdfHash.SHA256, salt, 10000, 32);
byte[] key2 = KdfUtil.derive(pbkdf2, "user-password".getBytes());

// HMAC 派生原语（RFC 4231）：HMAC(ikm, ikm) → HashLen 字节
KdfSpec hmac = KdfSpec.hmac(KdfHash.SHA512, 64);
byte[] key3 = KdfUtil.derive(hmac, secret);
```

三种算法 + 两档哈希（SHA-256 / SHA-512）经 `KdfSpec` 工厂组合，`KdfUtil.derive` 按 `algorithm` 分派；`javax.crypto` / `java.security` 仅 `kdf/internal`、`crypto/internal`、`random/internal` 引用，公共签名零 JDK 加密类型。

### 摘要与认证码：`CryptoUtil`（纯 JDK，零额外依赖）

```java
import cn.hg.aifei.tools.crypto.CryptoUtil;

String hex = CryptoUtil.sha1Hex("abc");                         // a9993e364706816aba3e25717850c26c9cd0d89d
String base64 = CryptoUtil.sha1Base64("abc");                   // 标准 Base64（带填充）
String sign1 = CryptoUtil.hmacSha1("secret", "message");        // RFC 2104：key 在前、data 在后
String sign256 = CryptoUtil.hmacSha256("secret", "message");
boolean ok = CryptoUtil.constantTimeEquals(sign256, received);  // 任一方为 null 返回 false
```

文本按 UTF-8 编码；摘要与认证码均输出标准 Base64；参数非法或算法不可用抛 `CryptoException`，公共方法不声明 `throws`。协议约定（拼接串、握手常量、字段名）由调用方自行处理，本子包只做通用计算。

### 安全随机：`RandomUtil`（纯 JDK，零额外依赖）

```java
import cn.hg.aifei.tools.random.RandomUtil;

String nonce = RandomUtil.randomString(16);   // A-Z / a-z / 0-9，长度即字符数
String token = RandomUtil.token();            // 随机令牌：32 字节随机源 → 43 字符 Base64URL，无等号填充
```

`randomString(0)` 返回空串，负长度抛 `RandomException`；随机源为 JDK 保证线程安全的 `SecureRandom`，可并发调用。不读取任何配置键，也不与既有 `captcha` 子包互相引用。

### XML 安全解析与转义：`XmlUtil`（纯 JDK，零额外依赖）

```java
import java.util.Map;
import cn.hg.aifei.tools.xml.XmlUtil;

Map<String, String> fields = XmlUtil.parse(xmlText);  // 根节点直接子元素名 → 文本，保序、同名取首
String safe = XmlUtil.escape("a&b<c>\"d\"'");          // & < > " ' 五实体转义
```

解析禁用文档类型声明与外部实体（命中即抛 `XmlException`，不展开），每次调用新建解析器；返回 JDK 自带的保序映射，不硬编码任何协议根节点或字段名。文本内容为 null 或全空白抛 `XmlException`。

### gzip 解压：`CodecUtil`（纯 JDK，零额外依赖）

```java
import cn.hg.aifei.tools.codec.CodecUtil;

byte[] plain = CodecUtil.gunzip(compressed);  // null → null，空数组 → 原数组
```

只做解压计算：是否传入压缩字节由调用方决定，本子包不读取配置键、不干涉传输层请求头。当前子包只提供 gzip 解压，不提供压缩或其它编解码入口，不扩面。字节非法或流损坏抛 `CodecException` 并保留根因，不静默返回 null。

## 4. 深入使用

### 场景一：多实例部署的登录验证码共享

业务问题：登录页由多个实例提供服务，验证码在一台实例生成、请求落到另一台实例校验，默认进程内存储会校验失败。

给工程加上 `aifei-cache:1.2.0-SNAPSHOT`，启动时切一次共享存储，之后业务代码不变：

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-cache</artifactId>
    <version>1.1.0</version>
</dependency>
```

```java
public class LoginConfig {
    public void init() {
        CaptchaKit.enableClusterStore();   // 全局切到共享存储；无 aifei-cache 时抛 CaptchaException
    }
}

public class LoginService {
    public boolean checkCode(String token, String input) {
        return CaptchaKit.verify(token, input);   // 与单机写法逐字一致
    }
}
```

切换前后 `generate` / `verify` 的业务代码完全相同，只是答案的存放位置从本进程换成了共享缓存。

### 场景二：日志审计标注请求来源地域

业务问题：访问日志要标注来源国家 / 省份，数据量大、查询频繁，希望查找够快又不把整份数据文件塞进内存。

同一份数据文件，用查询模式在“省内存”与“更快”之间切换，业务代码不变：

```java
public class AccessLogService {
    private final IpSearcher searcher = IpSearcher.open(
            "/data/ip2region_v4.xdb", "/data/ip2region_v6.xdb", IpQueryMode.VECTOR_INDEX);

    public String regionOf(String clientIp) {
        IpRegion r = searcher.search(clientIp);
        return r.getCountry() + r.getProvince();
    }
    // 应用退出时调用 searcher.close()
}
```

三种模式对**同一 IP、同一数据文件返回完全相同的五段结果**，差异只在性能与内存：

| 模式 | 内核策略 | 特点 |
| --- | --- | --- |
| `FILE_ONLY` | NoCache | 每次读磁盘，内存最低 |
| `VECTOR_INDEX`（默认） | VIndexCache | 固定约 512 KiB 索引缓存，约 100µs，折中最优 |
| `CONTENT` | FullCache | 整份文件驻留内存，约 10µs，内存占用最高 |

IPv4 与 IPv6 分别传各自的数据文件（`ip2region_v4.xdb` / `ip2region_v6.xdb`），查询时按 IP 版本自动路由，业务无需判断版本。查不到的地址返回五段全为空串的结果对象（非 null）。

### 场景三：给不同内容生成合适容量的二维码

业务问题：短链接用小图即可，含大量信息的票据码则需要更高纠错与更大尺寸。

四档纠错 `L` / `M` / `Q` / `H`（容错由低到高）与 `size` / `margin` 通过 `QrOptions` 指定：

```java
public class QrCodeService {
    public byte[] shortLinkQr(String url) {
        return QrUtil.encode(url);   // 默认 300 / 4 / M
    }

    public byte[] ticketQr(String payload) {
        QrOptions opt = QrOptions.of(500, 4, QrErrorCorrection.H);  // 大尺寸 + 高纠错
        return QrUtil.encode(payload, opt);
    }
}
```

文本按 UTF-8 编码，中文不乱码；空串也是合法内容，可正常出图并还原为空串。

### 场景四：客户资料导出的统一脱敏口径

业务问题：不同团队导出的客户资料，脱敏格式不一致；公司新规要求订单号按统一规则打码，且手机号规则要临时调整为只留后 4 位。

新增规则用 `register`，覆盖已有规则用 `replace`；九个具名方法 `MaskKit.maskXxx` 会跟随替换后的规则：

```java
public class ExportMaskConfig {
    public void init() {
        MaskKit.register("orderNo", v -> v.length() <= 4 ? v : "****" + v.substring(v.length() - 4));
        MaskKit.replace("phone", v -> v == null || v.length() < 4 ? v : "****" + v.substring(v.length() - 4));
    }
}

public class CustomerExportService {
    public String maskOrderNo(String orderNo) {
        return MaskKit.use("orderNo").apply(orderNo);
    }
    public String maskPhone(String phone) {
        return MaskKit.maskPhone(phone);   // 自动跟随上面 replace 后的 phone 规则
    }
}
```

`register` 同名已存在会报错、`replace` 不存在的规则会报错；九个默认规则初始即在册、不可删除（但可 `replace`）。

## 5. 高级使用

### 可选依赖策略

本模块坚持“零强制第三方运行依赖”：能力内核全部为 `optional`、都不向下游传递（`aifei:1.1.2` 经 `aifei-cache` 以 optional 传递引入，本模块源码零引用）。

| 能力 | 内核依赖 | 缺失时 |
| --- | --- | --- |
| IP 归属地 | `org.lionsoul:ip2region:3.3.7` | 首次调用 `IpSearcher` / `IpKit` 抛可读 `IpException` |
| IP 归属地（GeoLite2 双源增强） | `com.maxmind.db:maxmind-db:2.1.0` | 启用双源后建会话时抛可读 `IpException`（消息含依赖坐标） |
| 二维码 | `com.google.zxing:core:3.5.3` | 首次调用 `QrUtil` 抛可读 `QrException` |
| 验证码集群存储 | `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | 调用 `enableClusterStore()` 抛可读 `CaptchaException` |
| 密钥派生 | 无（纯 JDK `javax.crypto` / `java.security`） | 始终可用，无缺失场景 |
| 摘要与认证码 | 无（纯 JDK） | 始终可用，无缺失场景 |
| 安全随机 | 无（纯 JDK） | 始终可用，无缺失场景 |
| XML 解析与转义 | 无（纯 JDK） | 始终可用，无缺失场景 |
| gzip 解压 | 无（纯 JDK） | 始终可用，无缺失场景 |

- 验证码单机模式、脱敏、密钥派生与 `crypto` / `random` / `xml` / `codec` 四个子包不依赖任何内核，引了本模块即可用，**零依赖、零配置键**。
- `zxing` 只引 `core`，**不引 `javase`**（后者会额外拖入命令行与图像 IO 库）；二维码 PNG 由模块内部绘制。
- 缺失内核时抛的是本模块异常、消息里写明需要补齐的坐标，且保留底层 cause——这是“能力按需引入”，不是“功能降级”。
- 版本口径：`ip2region` / `zxing` / `maxmind-db` 版本由仓库根 pom（兼 BOM）的属性（`ip2region.version` / `zxing.version` / `maxmind-db.version`）管理；`aifei-cache` 版本由属性 `aifei-cache.version` 管理。消费方需与上表坐标一致。

### IP 数据文件

`ip2region` 的 xdb 是独立二进制数据文件，不打包进 JAR、不设配置键、不联网下载，由消费方自备并在调用时显式传路径。IPv4 / IPv6 分别对应 v4 / v6 两份文件；本模块只按 ip2region 3.3.7 的 xdb 格式读取，数据文件的生成与更新请用 ip2region 官方 maker。

GeoLite2 的 `.mmdb` 同样是独立数据文件：不打包进 JAR、不设配置键、不联网下载，由消费方自备并经 `IpKit.enableGeoIp(path)` 显式传入；本模块只按 MMDB 格式读取，以内存映射方式打开、不把整份数据读入堆内存。

**免费数据口径（显式声明）**：GeoLite2 双源增强**只用 MaxMind 免费的 GeoLite2 城市库，无任何商业授权要求**——不涉及 GeoIP2 商业库、商业数据、账号或密钥；双源依赖为读取器 `com.maxmind.db:maxmind-db`（Apache-2.0）。数据文件为 GeoLite2-City（CC BY-SA 4.0，遵循 GeoLite2 EULA），获取与更新请遵循 MaxMind 官方发布渠道与许可条款，署名要求见 `THIRD_PARTY_NOTICES.md`。

## 6. 注意事项与技术难点

- **可选内核缺失时首次调用抛可读异常**：对齐 `aifei-excel` 的 EasyExcel 先例——不引内核时首次调用抛带坐标提示的模块异常，不是裸 `NoClassDefFoundError`。引了哪个内核才解锁哪个能力。
- **验证码 token 一次性消费**：`verify` 成功即删除答案，同一 token 二次提交必定失败；答错只累计失败次数、不消费 token，失败次数超过上限（默认 5）后即使答对也失效；过期（默认 120 秒）同样失效。这三类业务失败都返回 `false`，不抛异常。
- **验证码容量与 TTL 默认**：TTL 默认 120 秒、进程内存储容量默认 10000、失败上限默认 5，均可经 `CaptchaKit.setTtlSeconds` / `setCapacity` / `setMaxFailures` 调整（须为正数）。容量满时按最近最少使用淘汰。
- **IP归属地五段语义**：字段永不为 null；内核的保留值 `0` / `Reserved` 归一为空串 `""`，查不到的地址返回五段全空串的对象（非 null）。调用方无需识别内核哨兵。
- **IP 文本解析沿用内核既有宽松性**：双源与单源共用 `ip2region` 内核的同一解析器，`"1.2.3"` 这类短段文本、以及 hostname 形式文本会按内核既有规则被接受（`"1.2.3"` → `1.2.0.3`）；hostname 形式**可能触发名称解析（DNS）**。该行为在引入 GeoLite2 双源之前即已存在，此处原样沿用、不新增也不收紧（严格校验见 PRD P2-05）；需要严格口径请在调用前自行校验入参为字面量 IPv4 / IPv6。模块自身仍不下载数据、不发起业务网络请求。
- **IP 会话生命周期**：`close()` 幂等，可重复调用；关闭后再 `search` 抛可读 `IpException`。一个 `IpSearcher` 会话可被多线程并发查询、结果互不串扰，但请用一个会话对应一个内核实例，用完关闭。
- **xdb 由消费方自备**：显式传路径、不打包、不联网下载；路径不可读会以可读异常报出具体路径。
- **GeoLite2 开关是会话快照**：会话在 `IpSearcher.open` / `IpKit.search` 时快照全局设置，`disableGeoIp()` 只影响之后新建的会话，已打开会话沿用打开时的设置直到 `close()`；`enableGeoIp` 对 null / 空白 / 不存在 / 非普通文件 / 不可读路径当场抛可读 `IpException`（含具体路径），不静默降级；数据文件内容非法（非 MMDB / 损坏）在建会话时同样以 `IpException` 报出。
- **GeoLite2 记录缺失与单条查询失败都回退单源**：库中无该网段（含保留段）或单次查询 IO 失败时自动回退 xdb，结果与关闭开关时逐字一致；只有依赖缺失、库结构损坏这类系统性故障才抛可读 `IpException`。
- **二维码解码的私有区哨兵边缘**：为让空串能正常往返，内部用一个 Unicode 私有区字符（U+E000）作占位；若待编码文本**恰好是单个 U+E000 字符**，解码会被还原成空串。该字符属私有区、不作为常规文本使用，此边缘行为已知且接受。
- **二维码解码失败不静默**：无法识别的图片抛 `QrException` 并保留 cause，不返回 null；`decode(InputStream)` 不关闭调用方传入的流，流的开关由调用方负责。
- **脱敏是宽松文本处理**：`maskIp` 对非法文本不抛异常——按分隔符特征打码，`::` 压缩形式会先展开为完整 8 段再打码（如 `2001:db8:85a3::8a2e:370:7334` → `2001:*:*:*:*:*:*:*`），等价写法结果一致，畸形输入健壮退化。`value` 为 null 返回 null、空串返回空串；`MaskException` 只用于规则注册类错误与负数保留位。
- **双许可署名**：`ip2region` 采用 **Apache-2.0 OR MIT** 双许可。消费方引入该内核时，须按其许可要求随产品保留相应署名与许可声明；许可文本随依赖自带，本模块不复制。完整署名与许可信息见 `THIRD_PARTY_NOTICES.md`。
- **GeoLite2 署名**：启用双源增强的产品须保留 MaxMind 要求的署名句——This product includes GeoLite2 Data created by MaxMind, available from https://www.maxmind.com.
- **密钥派生与新增原语纯 JDK**：`kdf` 子包用 JDK 8 自带的 `javax.crypto.Mac` / `java.security` 实现 HKDF（RFC 5869）、PBKDF2（RFC 8018）、HMAC（RFC 4231）三算法，零第三方依赖；`javax.crypto` / `java.security` import 仅出现在 `kdf/internal/`、`crypto/internal/`、`random/internal/`，公共签名零 JDK 加密类型。四个新子包互不引用、零新增第三方依赖。

## 7. 参考

### 公共类型一览（九子包共 28 个，根包零公共类型）

| 子包 | 公共类型 |
| --- | --- |
| `cn.hg.aifei.tools.captcha` | `Captcha` / `CaptchaKit` / `CaptchaType` / `CaptchaException` |
| `cn.hg.aifei.tools.ipdb` | `IpSearcher` / `IpKit` / `IpRegion` / `IpException` / `IpQueryMode` |
| `cn.hg.aifei.tools.qr` | `QrUtil` / `QrOptions` / `QrErrorCorrection` / `QrException` |
| `cn.hg.aifei.tools.mask` | `MaskUtil` / `MaskKit` / `MaskException` |
| `cn.hg.aifei.tools.kdf` | `KdfUtil` / `KdfSpec` / `KdfHash` / `KdfException` |
| `cn.hg.aifei.tools.crypto` | `CryptoUtil` / `CryptoException` |
| `cn.hg.aifei.tools.random` | `RandomUtil` / `RandomException` |
| `cn.hg.aifei.tools.xml` | `XmlUtil` / `XmlException` |
| `cn.hg.aifei.tools.codec` | `CodecUtil` / `CodecException` |

### 依赖坐标

| 依赖 | scope | 传递 | 用途 |
| --- | --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | 经 `aifei-cache` 以 optional 传递引入（本模块 pom 未直接声明） | 否 | 生态底座，本模块源码零引用 |
| `org.lionsoul:ip2region:3.3.7` | optional | 否 | IP 归属地内核 |
| `com.maxmind.db:maxmind-db:2.1.0` | optional | 否 | GeoLite2 读取器（IP 双源增强），零传递依赖 |
| `com.google.zxing:core:3.5.3` | optional | 否 | 二维码内核，零传递依赖、不引 javase |
| `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | optional | 否 | 验证码集群共享存储 |
| `junit:junit:4.13.2` | test | 否 | 单测与架构门禁 |

零日志绑定、零 DB、零 Web 面、无 Plugin、无配置键。

### 异常对照

九个工具各有统一异常，均为 `RuntimeException`，公共方法不声明 `throws`；业务只 `catch`、不 `new`。

| 异常 | 典型场景 | 备注 |
| --- | --- | --- |
| `IpException` | 参数非法 / IP 文本非法 / xdb 或 mmdb 不可读 / 内核缺失（ip2region 或 GeoLite2 读取器）/ 会话已关闭 / 查询失败 | 消息前缀 `ip: `，保留 cause |
| `CaptchaException` | 配置项非正 / 集群存储缺 `aifei-cache` / 存储不可用 | 消息前缀 `captcha: `；token 业务失败返回 `false` 不抛异常 |
| `QrException` | 内核缺失 / null 或空输入 / 编解码失败 | 消息前缀 `qr: `，失败保留 cause、不返回 null |
| `MaskException` | 规则重复注册 / 替换或取用未注册规则 / 名称或函数 null / 保留位为负 | 消息前缀 `mask: `；文本内容非法不抛异常 |
| `KdfException` | spec/ikm 为 null / algorithm 非法 / keyLen 非正 / PBKDF2 salt 为 null 或 iterations 非正 / HKDF 超 RFC5869 上限 / 底层 JDK 算法不可用 / 派生失败 | 消息前缀 `kdf: `，保留 cause |
| `CryptoException` | 摘要文本 / 认证码密钥或消息为 null / 底层算法不可用 / 认证码计算失败 | 消息前缀 `crypto: `，保留 cause；常量时间比较遇 null 返回 false 不抛异常 |
| `RandomException` | 随机串长度为负数 | 消息前缀 `random: ` |
| `XmlException` | 内容为 null 或全空白 / 解析失败（含文档类型声明与外部实体命中）/ 缺少根节点 / 硬化特性不可用 / 待转义文本为 null | 消息前缀 `xml: `，保留 cause |
| `CodecException` | gzip 字节非法 / 流截断 / 校验失败 | 消息前缀 `codec: `，保留 cause；null 与空数组原样返回不抛异常 |

### 文档索引

| 文档 | 内容 |
| --- | --- |
| `docs/design.md` | 公共面签名、异常语义与架构约束 |
| `docs/testing.md` | 测试策略与用例清单 |
| `THIRD_PARTY_NOTICES.md` | 第三方运行内核的版权与许可署名声明 |

### 构建与验证

```bash
cd aifei-tools
mvn clean verify                 # 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest   # 仅跑架构门禁（34 例）
mvn dependency:tree              # 核对：ip2region / aifei-cache / zxing / maxmind-db 均为 optional 且不传递 + junit(test)；maxmind-db 下无子节点
javap -verbose target/classes/cn/hg/aifei/tools/ipdb/IpSearcher.class | findstr "major version"   # 期望 52
javap -verbose target/classes/cn/hg/aifei/tools/kdf/KdfUtil.class | findstr "major version"        # 期望 52
javap -verbose target/classes/cn/hg/aifei/tools/crypto/CryptoUtil.class | findstr "major version"  # 期望 52
```

## 极简设计

- **根包零公共类型**：九个工具各占一个子包，取用哪个就只依赖那个子包的 `Util` / `Kit` / 值对象，互不牵连。
- **不抽跨工具公共层**：不为少量共用骨架造公共基类或通用框架；重复的骨架宁可同构，保持每个工具几十行可读。
- **按需引入内核**：`ip2region`（IP 归属地）、`zxing-core`（二维码）、`aifei-cache`（验证码集群存储）均为 `optional`；未用到这些内核的能力纯 JDK 零依赖。
- **零配置键、无框架面**：默认值由常量与约定表达，不把每个常量变成配置项；无 Plugin、无 DB、无 Web、无日志绑定。
- **能力边界克制**：滑块 / 点选行为验证、短信邮件验证码发送、联网 IP 库等不属于定位；取用方式按「无状态 `Util` / 有状态 `Kit`」统一。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
