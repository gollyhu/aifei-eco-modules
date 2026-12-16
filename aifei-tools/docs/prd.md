# PRD：aifei-tools（极简通用工具集）

> 关联：`aifei-cache`（验证码答案共享存储，`optional`）；`org.lionsoul:ip2region`（IP 归属地数据内核，`optional`）；`com.google.zxing:core`（二维码编解码内核，`optional`）；`com.maxmind.db:maxmind-db:2.1.0`（GeoLite2 数据读取器，`optional`，零传递依赖）。

## 一、定位

本模块是**极简工具集**：一个 JAR 收纳多个互不相关的工具，按子包隔离、各自独立可用，不做跨工具抽象。首批工具为验证码（captcha）、IP 归属地查询（ipdb）、二维码（qr）、脱敏（mask）。

## 二、范围

- 交付 `io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT`，包名 `cn.hg.aifei.tools`，Java 8（class major 52）
- 首批工具（4 个，各自独立可用）：验证码落 `cn.hg.aifei.tools.captcha` 子包；IP 归属地查询落 `cn.hg.aifei.tools.ipdb` 子包；二维码落 `cn.hg.aifei.tools.qr` 子包；脱敏落 `cn.hg.aifei.tools.mask` 子包
- 后续工具按需追加（候选：其它极简工具），本版不预置空壳、不留占位类
- 零**强制**第三方运行依赖；`aifei-all` 为 `provided`；第三方能力内核为 `optional`（captcha 的 `aifei-cache`、ipdb 的 `org.lionsoul:ip2region:3.3.7` 与 `com.maxmind.db:maxmind-db:2.1.0`、qr 的 `com.google.zxing:core:3.5.3`），缺失时首次调用抛可读异常，对齐 `aifei-excel` 的 EasyExcel 先例

**不做**（边界）：

1. 滑块 / 点选行为验证：需前端配合，超出后端极简定位。
2. 短信 / 邮件验证码发送：属 `aifei-sms` 通道范畴。
3. 风控画像、设备指纹、频率策略编排。
4. 工具之间的公共抽象层（如统一 `Tool` 接口）——各工具互不相关，抽象只增加认知成本。

## 四、captcha 工具要求

- **生成**：字符型与算式型两类；纯 JDK `Graphics2D` 绘制 PNG（不引第三方图形库）；接口返回 token、图片字节、过期时刻
- **校验**：`verify(token, input)` 一次性消费——校验成功即删除答案，重复提交同一 token 必定失败
- **答案存储**：默认进程内 LRU（容量与 TTL 可配，单机可用）；引入 `aifei-cache` 时改走共享存储以支持多实例与多语言环境下的集群校验
- **约束**：TTL 默认 2 分钟；错误次数上限可配，超限即失效（防枚举）；token 必须不可猜（安全随机）
- **不做**：音频验证码、无状态签名式验证码（答案随 token 下发会被直接解码，仅可作前端免交互场景，不在本版）

## 五、ip 工具要求

- **定位与场景**：离线 IP 归属地查询（城市级），输入 IPv4 / IPv6 文本，返回「国家|省份|城市|ISP|ISO 国家码」五段结果（境内中文、境外英文）。典型场景：日志/审计标注来源地域、请求地域统计、内容地域化。无 Plugin、无配置键、随取随用（对齐 `aifei-excel` / `aifei-trace` 的无装配门面型）。
- **依赖策略**：唯一**默认生效**的第三方内核 `org.lionsoul:ip2region:3.3.7`（与 `aifei-tools/pom.xml` 的 `<ip2region.version>3.3.7</ip2region.version>` 及根 `README.md` 依赖说明一致）为 `optional`、阻断传递；`aifei-all` 为 `provided`；库模块零 `cn.aifei.*` 引用、零日志绑定。依赖缺失时首次调用抛可读 `IpException`（收敛 `NoClassDefFoundError` / `ClassNotFoundException`），不得裸抛。双许可 Apache-2.0 OR MIT，署名与许可说明见第三方声明文件。开关打开时另需 `com.maxmind.db:maxmind-db:2.1.0` 这一可选内核（`optional`、仅 `ipdb/internal/` 可 import、缺失→可读 `IpException`、`Apache-2.0`）；开关关闭时该内核不参与任何代码路径。
- **公共面**：落 `cn.hg.aifei.tools.ipdb` 子包，精确 5 个类型——`IpKit`（便捷门面，`search(v4Xdb, v6Xdb, ip[, mode])`）、`IpRegion`（结果值对象）、`IpQueryMode`（查询模式枚举）、`IpException`（统一异常）、`IpSearcher`（`AutoCloseable` 会话）。公共签名零第三方、零框架类型，不得暴露 ip2region 的 `Searcher`。region 五段解析（含「0」/未知值语义）唯一定义点放 `internal`，公共层与实现层不得复制。
- **数据文件策略**：xdb 为独立二进制数据文件、不打包进 jar，由消费方自带并经入参显式传入路径（不设配置键、不内置默认文件、不联网下载）。IPv4 / IPv6 分别对应 `ip2region_v4.xdb` / `ip2region_v6.xdb`。`GeoLite2-City.mmdb` 同策略——由消费方自备、经 `IpKit.enableGeoIp(mmdbPath)` 显式传入，不打包、不入仓、不联网下载、无默认路径。
- **查询模式**：`IpQueryMode` 枚举 `FILE_ONLY`（内存最低、每次磁盘 IO）、`VECTOR_INDEX`（固定 512 KiB 索引缓存，约 100µs，默认）、`CONTENT`（全文件内存，约 10µs）三选一，由入参指定；三种模式对同一 IP 与同一 xdb 的归属地结果须一致，差异只在性能/内存占用。
- **并发与生命周期契约**：`Searcher` 非线程安全，并发策略按模式定档（每次查询新建 / ThreadLocal / 实例独占等），不得在无保护下单实例共享；三种模式均持有需关闭的资源，`close()` 须幂等，关闭后查询抛可读异常（统一为 `IpException`）。
- **异常**：统一收敛为 `IpException`——参数非法（null / 非法 IP 文本）、xdb 文件缺失或不可读、依赖缺失、解析失败均给可读消息与 cause；不向调用方抛底层原始异常。
- **不做**（边界）：
  1. xdb 文件的生成、更新与联网下载（数据文件由消费方自备）。
  2. 联网 API 查询、在线 IP 库回退（本工具纯离线）。
  3. 经纬度 / 运营商精细画像、风控、代理识别等归属地之外的语义。
  4. 配置键与自动加载；db 路径必须显式入参。
  5. 跨工具公共抽象层（同「二、范围」不做第 4 条）。
  6. **任何需商业授权的 GeoIP2 商业组件 / 商业数据 / 账号 / 下载密钥**（只用免费 GeoLite2）。

## 六、qr 工具要求

- **定位与场景**：二维码生成与解码，落 `cn.hg.aifei.tools.qr` 子包，子包隔离、各自独立可用（同「二、范围」定位）。
- **依赖策略**：唯一第三方内核 `com.google.zxing:core:3.5.3` 为 `optional`、零传递依赖已实证，不引 `javase`；库模块公共签名零第三方、零框架类型。ZXing 缺失探测放 `internal`，缺失时首次调用抛可读 `QrException`（不得裸抛），对齐 `aifei-excel` 的 EasyExcel 先例。
- **公共面（精确 4 个，冻结）**：落 `cn.hg.aifei.tools.qr` 子包，类型与签名如下：

```java
public final class QrUtil {
    private QrUtil();
    public static byte[] encode(String text);                     // 等价于 encode(text, QrOptions.defaults())
    public static byte[] encode(String text, QrOptions options);
    public static String decode(byte[] pngBytes);
    public static String decode(InputStream in);                  // 不关闭调用方传入的流
}
public final class QrOptions {
    public static QrOptions defaults();                           // size=300, margin=4, EC=M, UTF-8 内部固定
    public static QrOptions of(int size, int margin, QrErrorCorrection ec);
    public int getSize(); public int getMargin(); public QrErrorCorrection getErrorCorrection();
}
public enum QrErrorCorrection { L, M, Q, H }
public final class QrException extends RuntimeException {
    public QrException(String message); public QrException(String message, Throwable cause);
}
```

## 七、mask 工具要求

- **定位与场景**：通用脱敏 + 9 个默认规则，落 `cn.hg.aifei.tools.mask` 子包，子包隔离、各自独立可用；纯 JDK 零依赖，无第三方内核、无配置键、随取随用。
- **公共面（精确 3 个，冻结）**：落 `cn.hg.aifei.tools.mask` 子包，类型与签名如下：

```java
public final class MaskUtil {
    private MaskUtil();
    public static String mask(String value, int keepLeft, int keepRight);
    public static String mask(String value, int keepLeft, int keepRight, char maskChar);
}
public final class MaskKit {
    private MaskKit();
    public static void register(String name, UnaryOperator<String> masker);      // 已存在→MaskException
    public static void replace(String name, UnaryOperator<String> masker);       // 不存在→MaskException
    public static UnaryOperator<String> use(String name);                        // 未注册→MaskException
    // 默认规则具名脱敏：读注册表，replace 后跟随
    public static String maskPhone(String value);
    public static String maskIdCard(String value);
    public static String maskBankCard(String value);
    public static String maskEmail(String value);
    public static String maskName(String value);
    public static String maskFixedPhone(String value);
    public static String maskPassword(String value);
    public static String maskAddress(String value);
    public static String maskIp(String value);
}
public final class MaskException extends RuntimeException {
    public MaskException(String message); public MaskException(String message, Throwable cause);
}
```

- **默认规则与注册表**：默认规则名 `phone`/`idCard`/`bankCard`/`email`/`name`/`fixedPhone`/`password`/`address`/`ip` 初始即在注册表；`MaskKit.maskXxx(x)` ≡ `use("规则名").apply(x)`（如 `MaskKit.maskPhone(x)` ≡ `use("phone").apply(x)`）；默认规则不可删；注册表 `ConcurrentHashMap`；九条具名方法读注册表，`replace` 后跟随新规则；通用 `MaskUtil.mask(...)` 只由入参决定。
- **自定义规则**：类型为 `UnaryOperator<String>`，调用 `use("xxx").apply(value)`；`register`/`replace`/`use` 均用全拼写。
- **默认规则格式（中国大陆格式假设）**：手机号 11 位前 3 后 4、身份证 18 位前 6 后 4、银行卡前 6 后 4、邮箱 @ 前保留首尾各 1 位、姓名保留姓；座机保留区号（含 `-`）与后 4 位、中间等长 `*`，无 `-` 时退化为保留前 4 后 4（`0571-88886666` → `0571-****6666`）；密码恒定返回 `******`，不保留原长度、不泄露位数（`abc123` → `******`）；地址保留前 6 字符、其余等长 `*`，长度 ≤6 时全打码（`浙江省杭州市金城坊街2号` → `浙江省杭州市******`）；IP 保留首段、其余每段一个 `*`，IPv4 用 `.` 分段、IPv6 用 `:` 分段（`192.168.2.1` → `192.*.*.*`；`2001:db8:85a3::8a2e:370:7334` → `2001:*:*:*:*:*:*:*`）——实现期可演进的约定，不臆造其它格式。
- **异常**：统一收敛为 `MaskException`——重复 `register`、`replace` 不存在的规则、`use` 未注册规则均抛 `MaskException`。

## 八、验收要点

- 生成 → 校验成功 → 同 token 二次校验失败（一次性消费）
- TTL 到期失效；超过错误次数上限失效；token 不可从图片字节反推
- 未引入 `aifei-cache` 时单机可用；引入后集群内跨实例校验成功
- 门禁按定档口径断言：根包零类型、`captcha` 子包公共类型精确 N 个
- 文档四件套齐备 + 根 `README.md` 模块总览补条目
- 同一 IP 与同一 xdb，`FILE_ONLY` / `VECTOR_INDEX` / `CONTENT` 三种模式返回相同的 `IpRegion` 五段结果
- IPv4 用 `ip2region_v4.xdb`、IPv6 用 `ip2region_v6.xdb` 均能命中并返回预期五段；境内样本返回中文、境外样本返回英文，未知段按定档的「0」语义表达
- 非法 IP 文本 / null 入参、xdb 文件不存在或不可读、未引入 ip2region 依赖 → 首次调用均抛 `IpException` 且消息可读，无裸 `NoClassDefFoundError` / `NullPointerException`
- 多线程并发查询（按定档并发策略）无结果串扰、无 `Searcher` 共享异常
- `close()` 连续调用幂等；关闭后查询抛可读异常（符合定档语义）
- 门禁按定档口径断言：根包公共类型为零、`ipdb` 子包公共类型精确 5 个（`IpKit` / `IpRegion` / `IpQueryMode` / `IpException` / `IpSearcher`，N=5 已随实现定档）
- 测试不提交 xdb 二进制
- qr：`encode` 产出可被 `decode` 还原的 PNG。
- qr：四档纠错等级与 `size`/`margin` 选项生效。
- qr：中文文本 UTF-8 不乱码。
- qr：`decode` 不关闭调用方流。
- qr：未引入 ZXing 依赖时首次调用抛可读 `QrException`。
- qr：门禁断言根包公共类型为零、`qr` 子包公共类型精确 4 个。
- mask：通用 `mask` 按保留位数与掩码字符输出。
- mask：9 个默认规则按标注格式脱敏。
- mask：未注册规则名 `use` 抛 `MaskException`。
- mask：重复 `register` 抛 `MaskException`。
- mask：`replace` 不存在的规则抛 `MaskException`。
- mask：`replace` 后 `MaskKit` 九条具名默认脱敏方法跟随新规则。
- mask：默认规则不可删除。
- mask：门禁断言 `mask` 子包公共类型精确 3 个。
- mask：`MaskKit.maskFixedPhone` 按座机规则脱敏，`0571-88886666` → `0571-****6666`；且 `MaskKit.maskFixedPhone(x)` ≡ `use("fixedPhone").apply(x)`，`fixedPhone` 初始在册，`replace("fixedPhone", ...)` 后跟随新规则。
- mask：`MaskKit.maskPassword` 恒定返回 `******`，`abc123` → `******`，不保留原长度、不泄露位数；且 `MaskKit.maskPassword(x)` ≡ `use("password").apply(x)`，`password` 初始在册，`replace("password", ...)` 后跟随新规则。
- mask：`MaskKit.maskAddress` 保留前 6 字符、其余等长 `*`，`浙江省杭州市金城坊街2号` → `浙江省杭州市******`，长度 ≤6 时全打码；且 `MaskKit.maskAddress(x)` ≡ `use("address").apply(x)`，`address` 初始在册，`replace("address", ...)` 后跟随新规则。
- mask：`maskIp` 保留首段、其余每段一个 `*`，IPv4/IPv6 分别按 `.`/`:` 分段，`192.168.2.1` → `192.*.*.*`、`2001:db8:85a3::8a2e:370:7334` → `2001:*:*:*:*:*:*:*`；且 `maskIp(x)` ≡ `use("ip").apply(x)`，`ip` 初始在册，`replace("ip", ...)` 后跟随新规则。

## 九、ipdb 双源归属地（ip2region + GeoLite2）

> 能力落点 `cn.hg.aifei.tools.ipdb` 子包；`captcha` / `qr` / `mask` / `kdf` / `crypto` / `random` / `xml` / `codec` 八个子包不受影响。

### 9.1 产品目标

在**不改变 `ipdb` 公共接口、不改变默认行为**的前提下，为已有消费方增加一个由开关控制的第二归属地数据源：开关打开后境外以免费 **GeoLite2-City** 结果为返回依据、中国境内仍以 ip2region 结果为返回依据；全程只用免费许可组件（开源 MaxMind DB 读取器 Apache-2.0 + GeoLite2-City 数据 CC BY-SA 4.0），不产生任何商业授权成本。成功标准：开关关闭时既有调用路径与结果**逐字不变**；开关打开后境外结果的覆盖与准确度更好（国家/省份/城市有值率高），境内结果与开关关闭时完全一致。

### 9.2 用户故事

- 作为**业务侧后端开发者**，我希望在不修改任何既有调用代码的前提下打开境外增强数据源，以便用一行开关获得覆盖与准确度更好的境外归属地，而不承担改造成本与回归风险。
- 作为**国际化/前端负责人**，我希望境外结果给出英文名的国家/省份/城市以及 ISO 国家码，以便由我自己按 `isoCode` 决定默认语言，而不是被工具内置的语言表绑定。
- 作为**运维/部署人员**，我希望数据文件由我方自备、路径显式传入、模块不联网下载，以便在隔离网络环境部署并自行控制数据更新节奏。
- 作为**合规负责人**，我希望运行期只依赖免费许可组件并在第三方声明中保留署名，以便不产生任何商业授权费用与许可违规风险。
- 作为**库维护者**，我希望开关默认关闭、公共面类型与方法签名冻结，以便对既有消费方零破坏。

### 9.3 需求池

#### 9.3.1 P0（必须）

> **验收判据纪律**：任何「**证明某条路径被执行过**」的断言，必须选**两侧可分辨**的锚点（例：xdb 命中值与桩 GeoLite2 值刻意相反）；若只能观测到两侧**同值**，则只断言「不抛异常 + 结果符合归一语义」，**不得**断言「发生过」。

| 编号 | 需求 | 验收标准（Given / When / Then） |
|---|---|---|
| **P0-01** | 全局开关：`IpKit.enableGeoIp(String mmdbPath)` / `IpKit.disableGeoIp()` | **G** 上一次 `disableGeoIp()` 之后（或进程刚启动、从未 enable）；**W** 调用任意既有 `IpKit.search(v4,v6,ip[,mode])` 或 `IpSearcher.open(v4,v6[,mode])`；**T** 该调用全部内部路径与返回结果与未开开关时逐字一致；既有行为断言全部通过，`ipKit_signaturesExactly` 期望集合包含 `enableGeoIp(String)` / `disableGeoIp()` 之外的既有方法签名不变。**G** 已 enable 后再 enable（同路径或不同路径）；**W** 调用；**T** 不抛异常。**G** 连续调用两次 `disableGeoIp()`；**W** 调用；**T** 不抛异常。 |
| **P0-02** | 会话自动感知当前全局设置（`open` 时快照） | **G** 已 `enableGeoIp(path)`；**W** 用**既有两参签名** `IpSearcher.open(v4, v6)` 开会话并 `search`；**T** 该会话走 GeoLite2 双源路径（无异常、无需新增 open 参数），且会话在 `open` 时**快照**当时的全局开关、`search` 期间不再读全局状态。**G** 会话已 open（当时开关为开）后调用 `disableGeoIp()`；**W** 该会话继续 `search`；**T** 仍按双源执行（快照语义），而**此后新建**的会话为单源。**G** 未 enable；**W** 同签名 open + search；**T** 只走 ip2region 单源，且**不打开 mmdb**。 |
| **P0-03** | GeoLite2 查询与五段映射（含字段语言口径） | **G** 桩记录 `country.iso_code`=`US`、`country.names.en`=`United States`、`subdivisions[0].names.en`=`Minnesota`、`city.names.en`=`Minneapolis`；**W** `search`；**T** `country`==`"United States"`、`province`==`"Minnesota"`、`city`==`"Minneapolis"`、`isoCode`==`"US"`、`isp`==`""`。**G** 桩记录仅有 `names["zh-CN"]`（无 `names.en`）；**W** 查询；**T** 三段取 `names["zh-CN"]` 的值。**G** 桩记录 country/province/city 的 `names` 全缺；**W** 查询；**T** 对应字段为 `""`（不是 null、不是 `"0"`）。**G** 外部提供真实 `GeoLite2-City.mmdb`（默认关闭的集成用例，开启后连不上必须失败）；**W** `search("128.101.101.101")`；**T** `isoCode`==`"US"`、`province`==`"Minnesota"`、`city`==`"Minneapolis"`、`isp`==`""`。 |
| **P0-04** | 「中国」判定口径 = `isoCode == "CN"` | **判据说明**：ip2region 查询次数在公共 API **不可观测**（`IpSearcher` 不暴露计数、内核 `getIOCount()` 不在服务层；「只开 v4 库查 v6」「查未收录 IP」均返回全空串而非抛异常，不能当探针），采用**可分辨结果判据**，计数断言**只用于 GeoLite2 侧**（桩 reader 可计数）。**G** 桩 reader 返回 `isoCode`==`"US"` 但 `country.names.en`==`"China"`；**W** `search`；**T** 返回 **GeoLite2 五段**（`country` 为 `"China"` 等英文值、`isp`==`""`），**不出现** ip2region 的中文五段与 ISP；GeoLite2 侧查询次数 == 1。**G** 桩 reader 返回 `isoCode`==`"CN"` 且 `names.en` 缺失（样本 `1.2.3.4`，xdb 记为 `中国\|北京市\|北京市\|联通\|CN`）；**W** `search("1.2.3.4")`；**T** 返回结果**与同 xdb、同 IP、开关关闭时逐字段相等**（含中文省份/城市与 `isp`）——此即「发生了二次查询」的可观测证据。**G** 桩 reader 返回 `isoCode`==`""`；**W** `search`；**T** 返回 GeoLite2 五段（可为全空串），**不出现** ip2region 结果。 |
| **P0-05** | CN 二次查询与最终返回（境内结果不变） | **G** 开关打开、桩 reader 对 `1.2.3.4` 返回 `isoCode`==`"CN"` 且五段与 xdb 刻意不同；**W** `search("1.2.3.4")`；**T** 最终五段 == xdb 值（`中国`/`北京市`/`北京市`/`联通`/`CN`），且与该 IP 在「同一 xdb、开关关闭」时的返回**逐字段相等**（含 `isp`）；GeoIP 侧 lookup 恰好 1 次。**G** 样本保留段 IP `100.1.1.1`（xdb 记 `中国\|""\|…\|电信\|CN`）、桩 reader 返回 `isoCode`==`"CN"`；**W** `search("100.1.1.1")`；**T** 最终 `isp`==`"电信"`、`province`==`""`——即 ISP 与省市均来自 ip2region，**不是**桩 GeoLite2 的空串。 |
| **P0-06** | 非 CN 直返，不触发 ip2region | **G** 开关打开、桩 reader 返回 `isoCode`==`"AU"`、`country.names.en`==`"Australia"`、`province`/`city`/`isp` 全 `""`（样本 `1.2.3.4`：内嵌 xdb 记为 `中国\|北京市\|北京市\|联通\|CN`，两侧刻意相反）；**W** `search("1.2.3.4")`；**T** 返回 **GeoLite2 五段**（`Australia`/`""`/`""`/`""`/`AU`）且 `isp`==`""`；若误走 ip2region，结果必为该 xdb 的中文五段（`中国/北京市/北京市/联通/CN`），与 GeoLite2 值可区分；GeoLite2 侧查询次数 == 1。**G** 桩 reader 返回 `isoCode`==`""` 的非 CN 样本；**W** `search`；**T** 同样返回 GeoLite2 五段（可为全空串）、`isp`==`""`，不出现 ip2region 结果。 |
| **P0-07** | 结果归一与缺失语义（含回退分类） | **G** 任意路径（单源 / 双源 / 未命中）；**W** `search` 返回；**T** 返回对象非 null、五段均非 null（未命中为 `""`）。**G** IP 落在保留段（如 `10.1.1.1`）；**W** `search`；**T** 不抛异常，返回五段全 `""` 的非 null 对象。**G** 桩 reader 对该 IP 返回 null（记录不存在）；**W** `search`；**T** 回退单源 ip2region，返回 `==` 开关关闭时同 IP 结果（**样本纪律**：`203.0.113.5` 仅用于单源「未收录返回全空串而不抛」，**不得**作为双源回退判据——真实 mmdb 对同一 IP 也返回 null，观察值会与「保留段回退」撞车，无法区分「发生了回退」与「根本没查」）。**G** 桩 reader 抛 `java.io.IOException`；**W** `search`；**T** 回退单源 ip2region，不向上抛异常，结果 `==` 开关关闭时同 IP 结果。**G** 桩 reader 抛非 IO 的运行时解析异常（仅坏库场景）；**W** `search`；**T** 抛可读 `IpException`（消息含该 IP、`cause` 保留），**不静默降级**。**G** 双源均命中；**W** 取五段；**T** 调用方无需感知数据来源（不新增方法或字段区分来源）。 |
| **P0-08** | reader 复用与资源释放 | **G** 一次 `IpSearcher` 会话；**W** 连续 `search` 3 个 IP；**T** mmdb 打开/读取器构造次数 == 1。**G** 会话已 `close()`；**W** 再调用 `close()`；**T** 无异常，且 ip2region 与 GeoLite2 两个资源各关闭恰好 1 次。**G** 会话已 `close()`；**W** `search`；**T** 抛 `IpException`（可读消息，非 NPE / 非裸 `IllegalStateException`）。 |
| **P0-09** | 依赖缺失与路径校验的异常收敛（含抛出时机） | **G** 类路径无 `com.maxmind.db:maxmind-db`、mmdb 路径合法已 `enableGeoIp`；**W** `IpSearcher.open(v4, v6)`；**T** 在 **open 期**抛 `IpException`，消息含需补齐的坐标、`cause` 保留（非 null），且**不**出现裸 `NoClassDefFoundError`（对齐既有 `requireIp2Region` 口径）。**G** `mmdbPath` 为 `null` / 空串 / 指向不存在文件 / 指向目录；**W** 调用 `enableGeoIp`；**T** **当场 fail-fast** 抛 `IpException`，消息含该**具体路径字符串**（`null`/空串各有专属消息），且不加载依赖、不持有资源。**G** mmdb 内容非法（`target/` 下 10 字节非 MMDB 文件，路径校验可过）；**W** `IpSearcher.open`；**T** 抛 `IpException`（消息含路径、`cause` 保留）。**G** 开关打开但 ip2region xdb 路径非法；**W** 调用；**T** 沿用既有 xdb 路径校验行为不变。 |
| **P0-10** | 零商业依赖与第三方署名 | **G** 构建产物；**W** 执行 `mvn dependency:tree` 与文档清点；**T** 唯一的 GeoIP 读取器为 `com.maxmind.db:maxmind-db:2.1.0`（`optional`、**零传递**），依赖树中不存在任何需商业授权的 GeoIP2 组件，许可标识只有读取器的 `Apache-2.0` 与数据的 `CC BY-SA 4.0`，无账号/密钥要求。**G** `THIRD_PARTY_NOTICES.md`；**W** 查阅；**T** 含两块署名（`com.maxmind.db:maxmind-db:2.1.0` + `GeoLite2-City` 数据）及 MaxMind 要求的署名句与 EULA/CC BY-SA 链接，不粘贴许可全文。**G** `README.md`；**W** 查阅；**T** 有「只用免费 GeoLite2、无任何商业授权要求」的显式声明。 |
| **P0-11** | 公共面冻结与门禁边界 | **G** 源码树；**W** 跑架构门禁 + `javap` 公共签名比对；**T** `ipdb/` 直接子公共类型精确 5 且集合 == {IpSearcher, IpKit, IpRegion, IpException, IpQueryMode}；既有公共方法签名逐字未改；`import com.maxmind.` 仅出现在 `ipdb/internal/`；公共层源码零第三方类型；门禁共 34 例，含 `geoipOnlyInIpInternal`。 |
| **P0-12** | Java 8、文档同步与仓库纪律 | **G** 主 JAR；**W** `javap -verbose` + 门禁正则；**T** 全 class major == 52，源码无 `var` / `record` / `switch` 表达式 / text block / `List.of(` / `Map.of(`。**G** 文档；**W** 清点；**T** `README.md`（开关用法 + 依赖坐标 + 数据自备说明）、`docs/design.md`（契约、依赖清单、样本策略）、`AGENTS.md`（门禁表含 `geoipOnlyInIpInternal` 行）、`THIRD_PARTY_NOTICES.md`（两块署名）、`docs/prd.md`（本章）齐备。**G** 仓库；**W** 文件清点 + `git status`；**T** 无 `.mmdb` / `.mmdb.gz` 等数据二进制入仓，`C:\Workspace\opensource\*` 未被写入构建脚本或测试资源，pom `<version>` 仍为 `1.0.0-SNAPSHOT`。 |

#### 9.3.2 P1（建议）

| 编号 | 需求 | 验收标准 |
|---|---|---|
| **P1-01** | `README.md` 含 GeoLite2 开关用法示例与性能建议（高频场景用 `IpSearcher` 会话复用，避免 `IpKit.search(...)` 每次开会话重复打开 mmdb） | 文档清点：README「IP 归属地」章节含 `enableGeoIp` / `disableGeoIp` 代码示例与一句性能建议；示例中 mmdb 路径为占位路径，不含真实数据 |
| **P1-02** | 验证策略：mmdb 样本沿用「base64 内嵌 + 测试期解码到 `target/`」，并给出无样本时的退化方案（桩 reader 覆盖分支；真数据端到端用例默认关闭） | `design.md` §7.4 / §13.10 有对应书面策略；测试源无外链、仓库无二进制样本；用例台账与执行方式见 `docs/testing.md` |

#### 9.3.3 P2（不在范围内）

| 编号 | 需求 | 说明 |
|---|---|---|
| **P2-01** | 境外 ISP / ASN 补全 | 需引入 MaxMind ISP/ASN 库与对应数据文件，属新增数据源，不在范围内 |
| **P2-02** | 内置 `isoCode` → 语种/locale 映射表 | 由调用方自行映射，模块不内置语言表 |
| **P2-03** | 数据文件版本读取与更新提示（读取 mmdb 构建时间/版本） | 不做数据新鲜度提示，更新由消费方自行负责 |
| **P2-04** | 数据源插件化（支持第三数据源） | 固定双源，不做 SPI / 插件机制 |
| **P2-05** | 严格字面量 IP 校验（拒绝 `"1.2.3"` / hostname 等宽松形式，单源与双源同时生效，消除可能的 DNS 行为） | 不收紧（会破坏既有行为一致性）；需独立立项，与 §9.4 第 10 条配套 |

#### 9.3.4 与既有能力的关系

| 既有条目（本文件 §八） | 影响 |
|---|---|
| 三模式返回相同五段、v4/v6 命中、境内中文境外英文、未知段「0」语义 | **不变**；开关关闭时仍为唯一口径 |
| 非法 IP / xdb 缺失 / 依赖缺失抛可读 `IpException` | **不变**；新增 GeoLite2 侧同类要求为其超集（P0-09） |
| 并发无串扰、`close()` 幂等、门禁 `ipdb` 精确 5、测试不提交 xdb 二进制 | **不变**；本次逐条沿用并扩展覆盖到 mmdb（P0-08 / P0-11 / P0-12） |
| **`PublicApiContractIpTest#ipKit_signaturesExactly` 期望集合（`IpKit` 公共方法恰 2 条）** | 集合包含 `enableGeoIp(String)` / `disableGeoIp()` 两个方法名，既有方法签名与其余断言不变 |
| 文档 | 含开关用法、GeoLite2 依赖坐标与两块署名 |

### 9.4 能力边界

| # | 不做 | 理由 / 可验证边界 |
|---|---|---|
| 1 | **不新增公共类型** | `ipdb` 直接子级公共类型仍精确 5 个，集合相等；开关只以 `IpKit` 的静态方法追加 |
| 2 | **不做国家→语言映射** | 模块只输出 `IpRegion` 五段；`isoCode` → 语种的映射由调用方负责，不内置语言表 |
| 3 | **境外 ISP 不补全** | GeoLite2-City 数据无 ISP 字段，境外 `isp` 恒为空串；不引 ISP/ASN 库 |
| 4 | **不联网下载数据** | mmdb 与 xdb 一样由消费方自备、显式传路径；不打包、不下载、不设配置键、不做自动更新 |
| 5 | **不做服务化** | 无 HTTP 入口、无 Web 面、无自建 HTTP 栈、无 SPI，纯离线读取 |
| 6 | **不改变默认行为** | 开关默认关闭；未显式打开时所有既有路径与结果逐字不变 |
| 7 | **不复制解析逻辑** | 双源结果均汇入 `IpRegion.of(...)`；ip2region 串解析仍由 `RegionParser` 唯一定义，GeoLite2 映射另设唯一定义点，两处均不得出现第二份解析实现 |
| 8 | **不引入任何商业授权组件** | 无 GeoIP2 商业库 / 商业数据 / 账号 / 下载密钥；不要求消费方持有 MaxMind 账号 |
| 9 | **不在模块内读取或内置默认数据文件路径** | 无默认 mmdb 路径、无 classpath 兜底资源 |
| 10 | **不收紧既有的宽松 IP 文本解析** | 内核 `Util.parseIP` 对 `"1.2.3"/"example.com"` 等宽松解析（hostname 可能触发 DNS）是**改造前既有行为**，沿用同一解析器；收紧会破坏既有行为一致性，严格字面量校验见 P2-05 |

> **已知限制**：既有宽松解析意味着传入 hostname 形式文本时，内核**可能发起 DNS 解析**，与「纯离线」承诺存在张力。该行为保持不变，README 已如实记录；不得把 hostname 用例当作「离线」证据。

### 9.5 界面与交互要点

本模块无 UI。**入口清单**只有公共 API 一处：

| 入口 | 形态 | 关键交互与约束 |
|---|---|---|
| `IpKit.enableGeoIp(String mmdbPath)` | 静态方法 | 显式传入 mmdb 路径；默认关闭；幂等；不改任何既有配置键 |
| `IpKit.disableGeoIp()` | 静态方法 | 幂等；关闭后既有调用路径回到单源行为 |
| `IpSearcher.open(v4Xdb, v6Xdb[, mode])` | 既有签名不变 | 会话自动感知当前全局设置，消费方无需改代码 |
| `IpSearcher.search(ip)` / `IpKit.search(...)` | 既有签名不变 | 双源优先级对调用方透明，返回值仍是 `IpRegion` 五段 |

开关打开后单次 `search` 的分支（需求层口径）：

```mermaid
flowchart TD
    A["search(ip)"] --> B{"全局开关已开启？"}
    B -- "否（默认）" --> C["仅 ip2region<br/>结果与改造前逐字一致"]
    B -- "是" --> D["GeoLite2 查询"]
    D --> E{"isoCode == 'CN'？"}
    E -- "是" --> F["再查 ip2region<br/>以 ip2region 五段返回"]
    E -- "否 / 空串" --> G["直接返回 GeoLite2 五段<br/>isp 恒为空串"]
    D -. "无记录 / 查询异常" .-> H["回退单源 ip2region"]
```

### 9.6 非功能要求

| 维度 | 要求 |
|---|---|
| 性能 | mmdb 打开为一次性开销（数十毫秒量级），会话内复用，**不得每次 `search` 新建**；单次 GeoLite2 查询为内存/MMap 查找（微秒级）；CN IP 单次 `search` 内 GeoLite2 查 1 次、ip2region 查 1 次（验证方式见 P0-05 的可分辨结果判据） |
| 内存 | 不额外缓存全量数据，以 `MEMORY_MAPPED` 方式打开；ip2region 侧内存占用不变 |
| 并发 | 沿用既有口径（`IpSearcher` 实例独占 + 内核池），不因新增数据源引入新的共享可变状态；并发下结果互不串扰 |
| 安全 | **数据侧**不联网：不下载 mmdb、无凭据、无配置键、不打包数据文件。**入参侧须如实记录既有例外**：内核 `Util.parseIP` 的宽松解析（`"1.2.3"` / hostname 形式文本可能触发 DNS）是改造前既有行为，该行为保持不变（见 §9.4 第 10 条与 P2-05）；IP 文本与路径入参校验沿用既有规则 |
| 兼容 | Java 8（class major 52）；既有调用方零改动；公共面类型数与方法签名冻结 |
| 许可合规 | 读取器 `Apache-2.0`、数据 `CC BY-SA 4.0`（遵循 GeoLite2 EULA）；第三方声明保留 MaxMind 署名句，不粘贴许可全文 |
| 版本 | SNAPSHOT 期间不升位，`aifei-tools` 保持 `1.0.0-SNAPSHOT`；内核版本收口到根仓库 `aifei-eco-bom` |

### 9.7 回归红线（不可让步）

**开关关闭时，既有行为与现状逐字一致。** 具体表现为三条必须同时成立：

1. 既有**行为**断言零修改通过：`IpSearcherTest` / `IpKitTest` / `PublicApiContractIpTest` 的行为与契约检查全绿。公共契约断言随公共面追加 `enableGeoIp` / `disableGeoIp` 同步，其余断言不变；
2. 开关关闭路径下**不得**出现任何 mmdb 文件访问、MaxMind 类加载或新增 IO（可用「未提供 mmdb 路径仍能正常查询」用例反证）；
3. 既有公共方法签名与 `IpRegion` 五段契约（永不为 null、未命中归空串、`"0"`→`""`）逐字不变。

### 9.8 关键口径

> 详细契约见 `design.md` §13。

| # | 主题 | 口径 |
|---|---|---|
| 1 | GeoLite2 读取器内核坐标 | **`com.maxmind.db:maxmind-db:2.1.0`**（`optional`、零传递依赖、class major 52）。**弃用** `com.maxmind.geoip2:geoip2:2.17.0`：虽 class major 52，但拖入 httpclient 4.5.14 + commons-codec + commons-logging + jackson 2.16.0 三件套，与本模块「零强制依赖、极简」定位不符；`geoip2` 3.0.0（major 55）/ 5.0.0（major 61）Java 8 不可用 |
| 2 | 开关时序与校验时机 | ① 会话在 **`open` 时快照**全局开关，`search` 不再读全局（对应 P0-02）；② `mmdbPath` 为 `null` / 空串 / 不存在 / 不可读 → **`enableGeoIp` 当场 fail-fast**（`File.isFile()` / `canRead()`，不加载依赖、不持资源）；③ mmdb **内容**非法（损坏 / 非 MMDB）→ `open` 建会话期抛；④ 依赖缺失 → `open` 期抛（对齐既有 `requireIp2Region` 口径）；⑤ reader **各会话各自打开、不全局共享**（对应 P0-08「每会话 open 1 次、各 close 1 次」） |
| 3 | 无记录 / 查询异常的回退语义（四类） | **(a)** 依赖缺失 → 抛可读 `IpException`（含坐标、保留 `cause`）；**(b)** 记录不存在（`get()` 返回 null）→ 回退单源 ip2region；**(c)** 单次查询 `IOException` → 回退单源；**(c′)** 非 IO 的运行时解析异常（`DeserializationException`，仅坏库）→ 视为系统性故障，抛 `IpException`（消息含 IP、保留 `cause`），**不静默**。`isoCode` 为空串一律视为非 CN。 |

### 9.9 关联文档

- 需求原件：本文 §九（P0-01～P0-12）
- 契约与实现细节：`aifei-tools/docs/design.md`（§3.1 ipdb、§6.1 依赖、§7.3 并发、§7.4 测试样本策略、§13 ipdb 双源归属地）
- 使用说明：`aifei-tools/README.md`；署名：`THIRD_PARTY_NOTICES.md`

