# aifei-sms 设计文档

> 本文是 `aifei-sms` 的设计事实来源：公共 API 签名、包边界与门禁断言、配置键全集、行为契约与验收映射以本文为准。面向使用者的用法见 `README.md`；面向开发代理的约束见模块 `AGENTS.md`；测试策略与用例清单见 `docs/testing.md`。
>
> `aifei-sms` 是 aifei 生态的库模块（SDK，可被应用依赖），只有「根包公共 API + `internal` 适配层 + `aifei` 接入层 + `spi` 公共扩展」四层，零存储（禁 `java.sql.*`），无 `AppConfig` / `Launcher` / `@Path` / 业务库表 / `Db+Row` / `Generator`。
>
> **坐标**：`io.github.gollyhu:aifei-sms:1.0.0-SNAPSHOT`（`packaging=jar`）；根包 `cn.hg.aifei.sms`；接入层 `cn.hg.aifei.sms.aifei`；适配层 `cn.hg.aifei.sms.internal`；公共扩展 `cn.hg.aifei.sms.spi`；**Java 8**（语法与 API 双约束，主 JAR class major = 52）；sms4j 内核 `org.dromara.sms4j:sms4j-core:3.3.6` 为 `optional`，`aifei:1.1.2` 为 `provided`。
>
> **技术路线**：基于 **sms4j v3.3.6**（dromara 社区，Apache-2.0，JDK 8+）二次封装，以「引入核心 + `internal` 适配层隔离」落地，不自行实现短信发送协议；禁 `sms4j-spring-boot-starter` / `sms4j-solon-plugin`。发送内核走 sms4j 的 `SmsFactory` / `SmsBlend`；本模块 `internal` 只做配置解析、类型映射、依赖探测、异常翻译、回执验签与结果适配。

---

## 1. 模块定位与设计原则

### 1.1 定位

aifei 生态有 `aifei-weixin` 覆盖微信通道，但**短信通道缺位**：业务普遍各自裸用阿里云 / 腾讯云 / 华为云 SDK，模板 ID、签名、变量拼装、回执接收各写各的，换厂商即重写发送代码。本模块基于 sms4j 补齐**统一短信通道**：以一套接口聚合多厂商（首期落地阿里云），换厂商只改 `sms.*` 配置不改业务代码。

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | **统一发送门面** | `SmsClient`（接口）/ `SmsKit`（静态门面）模板化发送；底层经 sms4j `SmsBlend`（§7） |
| 2 | **多厂商聚合** | 基于 sms4j 聚合 23 家厂商；首期落地 `alibaba`，其余按通道追加 |
| 3 | **类型隔离** | `org.dromara.sms4j.*` 只在 `internal.sms4j`；公共面零第三方 / 零框架类型（§4.2） |
| 4 | **回执接收** | `aifei.SmsHandler` + `spi.SmsReceiptListener` + 阿里云 HMAC-SHA1 验签（§8） |

### 1.2 基于 sms4j 二次封装（非自实现，铁律）

本模块**不自行实现任何短信发送协议、厂商 HTTP 签名与模板拼装逻辑**，而是基于 sms4j 3.3.6 二次封装。本模块只做六件事：

1. **装配**：实现 aifei `Plugin`，在 `start()` 读 `sms.*` 配置，经 `SmsFactory.createSmsBlend(supplierConfig)`（返回 `void`、内部注册）后按 `configId` 用 `SmsFactory.getSmsBlend(configId)` 取回 sms4j `SmsBlend`（§7.6 / §7.2）。
2. **薄门面**：对外暴露 aifei 风格极简 API（`SmsClient` / `SmsKit`）。
3. **类型收敛**：sms4j 类型**不得**出现在公共 API 面。
4. **框架接线**：经 `@Inject` 注入客户端、经 `app-config.txt` 的 `Prop` 承载配置。
5. **回执验签补充**：sms4j 是**出站发送**聚合框架，**不提供入站回执验签**，故阿里云回调验签由 `internal` 用纯 JDK `javax.crypto.Mac` 实现——这是 sms4j 未覆盖能力的补充，**不是**对发送内核的「自研顶替」。
6. **统一异常与依赖探测**：失败收敛 `SmsException`；sms4j 缺失时可读失败（§7.4 / §7.5）。

### 1.3 设计原则（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | **根包 `cn.hg.aifei.sms` 精确 4 个公共类型**：`SmsClient` / `SmsKit` / `SmsResult` / `SmsException`；**`spi` 精确 3 个**：`SmsReceiptListener` / `SmsReceipt` / `SmsIo`。不得增删、不得改名；变更须先改本文 §5 与公共面名单（§5.5） |
| 2 | **公共签名零第三方类型、零框架类型**：只用 JDK 类型 + 本模块类型；不出现 `org.dromara.sms4j.*` / `cn.aifei.*` |
| 3 | **sms4j 唯一内核**：`org.dromara.sms4j:*` 为 `optional`；仅 `sms4j-core`（传递 provider/api/comm）引入；禁 starter / solon plugin；由 `internal.sms4j` 单点引用 |
| 4 | **唯一定义点**：配置键名解析、通道类型映射、异常消息措辞、依赖探测、验签算法各只有一处实现（§7.1 标 ★） |
| 5 | **零存储 / 零日志绑定**：`src/main/java` 禁 `import java.sql.` / `io.undertow.*`；不声明任何日志绑定实现 |
| 6 | **同步发送**：公共面只提供同步发送，不暴露异步 API、不自带线程池 |
| 7 | **Java 8 双约束**：语法与 API 均限 Java 8，主 JAR class major = 52 |

> 第 1、2、3、4、5、7 条由架构门禁 `ArchitectureBoundaryTest`（§9）与公共面契约测试强制，**不得放宽或绕过**。

### 1.4 本期不做清单（能力边界）

| 不做项 | 边界说明 |
| --- | --- |
| 邮件 / APP 推送 | 属其它通道范畴，规划明确不建或未排期 |
| 短信模板 CRUD / 审核 | 属消费方业务系统；本模块只「用已有模板发送」 |
| 内容审核 / 敏感词过滤 | 由消费方在调用前自行处理 |
| 频率限制 / 防刷 | 属风控范畴，消费方自行实现（可配 `aifei-sentinel` / `aifei-cache`） |
| 多厂商负载均衡 / 故障切换 | 只「按配置指定厂商发送」，不做 failover / 权重路由 |
| 异步发送 API / 内置线程池 / 批量群发 | 公共面只同步；异步与批量由消费方包装 |
| 内容直发（无模板发送） | 公共面只提供模板化发送 |
| 发送记录持久化 / 回执去重 | 零存储；落库与幂等由消费方承担 |
| 国际短信特殊处理 | P1，本期不做 |

---

## 4. 架构分层与包边界

### 4.1 包结构

```text
cn.hg.aifei.sms                    根包：4 公共类型（发送门面 / 结果 / 异常），零第三方、零框架类型
cn.hg.aifei.sms.spi                公共扩展（3 公共类型）：SmsReceiptListener（消费方实现）+ SmsReceipt（回执值对象）
                                              + SmsIo（回执传输桥接），零第三方、零框架类型
cn.hg.aifei.sms.aifei              接入层：SmsPlugin / SmsHandler / SmsConfigLoader（包内可见）—— 唯一允许 import cn.aifei.* 的包
cn.hg.aifei.sms.internal           适配层：通道注册表 / 通道配置值对象 / 异常构造
   └─ internal.sms4j               唯一允许 import org.dromara.sms4j.* 的子包：发送实现 / 装配 / 依赖探测 / 厂商映射 / 回执验签
```

**依赖方向（单向，门禁 §9 强制）**：

```text
根包 / spi      ──→ 纯 JDK + 本模块类型（不反向依赖 internal 具体类型）
aifei 接入包     ──→ 根包 + spi + internal + cn.aifei.*（框架 Plugin / Prop / AopKit / Handler）
internal        ──→ 根包 + spi + JDK
internal.sms4j  ──→ 根包 + spi + internal + sms4j API + JDK；不得引用 cn.aifei.*
禁止：根包 / spi 出现 org.dromara.sms4j.* / cn.aifei.*；
      任何库模块 .java import io.undertow.* / java.sql.*；
      internal（除 sms4j 子包）import org.dromara.sms4j.*；
      任何 .java import org.slf4j.*（库模块零日志绑定）
```

### 4.2 架构门禁（`ArchitectureBoundaryTest`）

| 类型族 / 规则 | 允许范围 | 门禁断言方法 |
| --- | --- | --- |
| `org.dromara.sms4j.*` | **仅** `cn/hg/aifei/sms/internal/sms4j/` | `sms4jOnlyInAdapter` |
| `cn.aifei.*` | **仅** `cn/hg/aifei/sms/aifei/` | `frameworkOnlyInBridgePackage` |
| `java.sql.*` / `io.undertow.*` | **全模块禁止**（pom 无 DB 坐标） | `noSqlOrUndertowInLibrary` |
| `org.slf4j.*`（含 test） | **全模块禁止**（pom 无日志绑定） | `noSlf4jBinding` |
| 公共类型数量与名单 | 根包精确 4 / `spi` 精确 3，文件名集合精确相等 | `publicSurfaceExact` |
| `Class.forName` 唯一 | 仅 `internal/sms4j/SmsDeps.java` | `classForNameOnlyInDeps` |
| 异常消息前缀唯一 | 仅 `internal/SmsErrors.java` | `errorMessagesOnlyInErrors` |
| Java 8 语法 / API | 全模块 | `java8Compatibility` |
| starter / solon / Spring | pom 禁止 | `noStarterDependency` |
| 测试零外网 | `src/test/java` 的 http(s) host 仅 `127.0.0.1` / `localhost` | `testSourcesOfflineOnly` |
| 配置键解析唯一 | 仅 `aifei/SmsConfigLoader.java` | `configKeysOnlyInLoader` |
| supplier 字面量唯一 | 仅 `internal/sms4j/SmsSuppliers.java` | `supplierTypesOnlyInFactory` |

完整断言清单（12 例）见 §9；公共签名与形态由 `PublicApiContractTest`（3 例，反射）断言。

---

## 5. 公共接口契约（根包精确 4 类型 + `spi` 精确 3 类型）

根包 `cn.hg.aifei.sms` **精确 4 个公共类型**、`cn.hg.aifei.sms.spi` **精确 3 个公共类型**，为本节与门禁 `EXPECTED_ROOT_TYPES_SET` / `EXPECTED_SPI_TYPES_SET`（§9）的**唯一事实来源**。逐字签名如下（`static` 与否、返回类型、参数顺序均不得改动）。所有公共方法均**不声明 `throws` 子句**（`SmsException` 为 `RuntimeException`），但 javadoc **必须**写全 `@param` / `@return` / `@throws SmsException`。

公共成员共 21 个：根包 11（`SmsClient` 2 方法 + `SmsKit` 3 静态方法 + `SmsResult` 1 构造 + 3 访问器 + `SmsException` 2 构造），`spi` 10（`SmsReceiptListener` 1 方法 + `SmsReceipt` 1 构造 + 5 访问器 + `SmsIo` 3 方法）。

### 5.1 `SmsClient`（发送门面接口）

```java
public interface SmsClient {
    SmsResult send(String phoneNumber, String templateId, Map<String, String> variables);
    String channelName();
}
```

契约要点：

| 方法 | 契约 | 失败 |
| --- | --- | --- |
| `send(phone, templateId, variables)` | **模板化发送**（主路径，也是唯一发送动作）：同步阻塞至厂商返回；`variables` 为模板变量 key-value（可为 `null` 或空 `Map`，视为无变量）；成功返回 `SmsResult` | 参数非法 / 插件未启动 / 依赖缺失 / 厂商错误 / 网络异常 → `SmsException` |
| `channelName()` | 返回该实例绑定的通道标识（`sms.<name>.*` 的 `<name>`），便于日志与排障 | 无 |

- 由 `SmsPlugin` 把注册表的**注入用稳定代理**（`internal.SmsChannelRegistry.proxy()`）注册为单例，经 `@Inject SmsClient` 取**默认通道**；命名通道经 `SmsKit.use(name)`。代理不缓存具体客户端，每次调用现取当前默认通道客户端，故停止后换配置重新装配即时生效。
- **线程安全**：实现无可变共享状态，`SmsBlend` 线程安全由 sms4j 保证；模块不额外加锁。

### 5.2 `SmsKit`（静态门面，`final` + 私有构造 + 全 `static`）

```java
public final class SmsKit {
    private SmsKit() {
    }

    public static SmsClient use();
    public static SmsClient use(String channelName);
    public static Set<String> channels();
}
```

契约要点：

| 方法 | 契约 | 失败 |
| --- | --- | --- |
| `use()` | 取默认通道客户端（多通道由 `sms.default-channel` 指定，单通道即唯一通道） | 未装配 / 已停止 → `SmsException("sms: plugin not started or stopped ...")`（§7.5 场景 6） |
| `use(channelName)` | 按通道标识取命名通道客户端 | 未装配 / 已停止 / 通道名不存在 → `SmsException` |
| `channels()` | 返回已装配通道标识集合（不可变 `Set`，顺序不保证） | 未装配 / 已停止 → `SmsException` |

- **属 Kit**（有状态门面）：须先 `SmsPlugin.start()` 装配；未装配 / 已停止调用即失败（对齐 `EmailKit` / `OssKit`）。
- 取默认通道统一叫 `use()`（对齐根 `AGENTS.md` 命名约定），**不提供** `defaultClient()`、也不提供 `send(...)` 静态重载：发送要能一眼看出走哪条通道，写 `SmsKit.use().send(...)` 或 `SmsKit.use(name).send(...)`。
- 命名依据见 §5.6，不得改名 `SmsUtil`。

### 5.3 `SmsResult`（发送结果值对象，不可变）

```java
public final class SmsResult {
    public SmsResult(String channelName, String requestId, String message);
    public String channelName();
    public String requestId();      // 厂商流水号 / 回执 ID，可空
    public String message();        // 厂商描述，可空
}
```

- 字段语义：
  - `channelName`：通道标识；
  - `requestId`：厂商流水号 / 回执 ID（取自厂商响应数据中的 `BizId` / `MessageId` / `RequestId`，可空）；
  - `message`：厂商描述（取厂商响应数据中的 `Message`，无则取原始数据文本，可空）。
- **没有 `success` 字段**：发送失败一律抛 `SmsException`（§7.5），本对象只表达厂商已受理时的结果，不用布尔字段制造「失败也是一次正常返回」的第二条路径。
- 访问器不带 `get` 前缀（根 `AGENTS.md` 命名约定：值对象访问器默认 `channelName()` / `requestId()` / `message()`）。

### 5.4 接入构件与公共扩展（非根包计数）

```java
// cn.hg.aifei.sms.aifei —— 接入层，唯一允许 import cn.aifei.*；均经 import 引入简名
public final class SmsPlugin implements Plugin {
    public SmsPlugin(Prop prop);                 // prop == null → SmsErrors.propNull()
    @Override public synchronized void start();
    @Override public synchronized void stop();
}

// Handler 是抽象类（非接口）：须 extends；框架 Output 为空接口、无写响应能力，
// 故读写交换经 spi 包 SmsIo<I> 桥接（消费方提供实现，见下）
public final class SmsHandler<I extends Input, O extends Output> extends Handler<I, O> {
    public SmsHandler(SmsIo<I> io, List<SmsReceiptListener> listeners);   // 唯一构造，回调路径固定 /sms/callback/{channel}
    @Override public void handle(String path, I in, O out) throws Exception;   // 见 §8.2
}

// SmsConfigLoader（同包，包内可见非承诺构件，不进入公共面）：配置键解析与校验唯一定义点
final class SmsConfigLoader {
    static List<SmsChannelConfig> load(Prop prop);
    static String defaultChannel(Prop prop, List<SmsChannelConfig> configs);
}

// cn.hg.aifei.sms.spi —— 公共扩展（3 个公共类型），零第三方 / 零框架类型
public interface SmsReceiptListener {
    void onReceipt(SmsReceipt receipt);
}

// cn.hg.aifei.sms.spi.SmsReceipt —— 回执内容值对象（不可变），供监听器读取
public final class SmsReceipt {
    public SmsReceipt(String channelName, String phoneNumber, String status, String requestId, long reportTime);
    public String channelName();      // 通道标识
    public String phoneNumber();      // 手机号（脱敏由消费方处理）
    public String status();           // 厂商状态码（如阿里云 OK / 失败码）
    public String requestId();        // 厂商流水号 / 回执 ID
    public long reportTime();         // 回执时间（毫秒时间戳；厂商报文无时间时用接收时刻）
}

// cn.hg.aifei.sms.spi.SmsIo —— 回执传输桥接（泛型无上界、零第三方 / 零框架类型）
public interface SmsIo<I> {
    Map<String, String> params(I in);
    String body(I in);
    void reply(I in, int status, String json);
}
```

> **SPI 签名**：`SmsReceipt`（回执值对象）与 `SmsIo`（回执传输桥接）与 `SmsReceiptListener` 共同构成 `spi` 的 3 个公共类型——三者均为本模块类型、纯 JDK 字段，零第三方 / 零框架类型。**理由**：公共扩展的签名不得引用 `internal`（非承诺实现层）类型，否则消费方被迫依赖可随时重构的内部包；把二者放在 `spi` 使公共契约自洽、实现无关。`SmsIo` 因框架 `Output` 为空接口、无写响应能力而必需，由消费方按传输层（Undertow 等）提供实现。
>
> `SmsReceipt` **不含原始报文**：原始回调报文由消费方自己的 `SmsIo` 实现读取（`params` / `body`），业务需要留存时在传输实现或业务侧处理，公共契约只给解析后的字段。

### 5.5 公共面精确名单

| 包 | 精确类型 | 数量 | 门禁常量 |
| --- | --- | --- | --- |
| 根包 `cn.hg.aifei.sms` | `SmsClient` / `SmsKit` / `SmsResult` / `SmsException` | **4** | `EXPECTED_ROOT_TYPES_SET`（§9） |
| `cn.hg.aifei.sms.spi` | `SmsReceiptListener` / `SmsReceipt` / `SmsIo` | **3** | `EXPECTED_SPI_TYPES = 3`（§9） |
| `cn.hg.aifei.sms.aifei` | `SmsPlugin` / `SmsHandler`（`SmsConfigLoader` 包内可见） | 2（接入构件，非承诺 API，不计数） | — |

**根包公共类型精确 4 个**、**`spi` 包精确 3 个**（文件名集合精确相等，多一个或少一个即失败）。`SmsException` 的 `public` 构造器不增加顶层类型计数（同一文件）。`SmsPlugin` / `SmsHandler`（aifei）不计入根包 4 个。此表即门禁断言的冻结名单。

### 5.6 命名依据汇总

| 类型 | 形态 | 命名依据 |
| --- | --- | --- |
| `SmsClient` | 接口，名词性后缀 | 对齐 `HttpClient` / `OssClient`（根 `AGENTS.md` 命名约定） |
| `SmsKit` | `public final` + 私有构造 + 全 `static` | 有状态门面（需先 `SmsPlugin.start()`），对齐 `OssKit` / `EmailKit` |
| `SmsResult` | `public final` 不可变值对象 | 名词，发送结果语义（失败走异常，不返回失败结果） |
| `SmsException` | `public final extends RuntimeException` | 模块唯一异常；`public` 构造器因唯一构造点在异包 `internal`（§7.5） |
| `SmsReceiptListener` | 接口，公共扩展 | 回执监听器扩展点，消费方实现 |
| `SmsReceipt` | `public final` 不可变值对象 | 回执内容数据契约，名词（spi 包） |
| `SmsIo` | 接口，泛型无上界 | 对齐 `WeixinIo` 先例：传输桥接接口 |
| `SmsPlugin` / `SmsHandler` | 接入构件 | 对齐 `OssPlugin` / `WeixinHandler` |

---

## 6. 配置模型（`sms.*`）

### 6.1 配置键全集（7 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `sms.default-channel` | 多通道时必填 | — | 默认通道标识；`@Inject SmsClient` 与 `SmsKit.use()` 对应此通道；单通道时可缺省（取唯一通道） |
| `sms.<name>.type` | 是 | — | 厂商类型（supplier 字面量，首期白名单 = `alibaba`） |
| `sms.<name>.access-key` | 视厂商（阿里云必填） | — | 阿里云 `AccessKeyId`（写入 `BaseConfig.setAccessKeyId`） |
| `sms.<name>.secret-key` | 视厂商（阿里云必填） | — | 阿里云 `AccessKeySecret`（写入 `setAccessKeySecret`）；**同时作为回执验签密钥**（§8.3） |
| `sms.<name>.signature` | 视厂商（阿里云必填） | — | 短信签名（写入 `setSignature`） |
| `sms.<name>.region-id` | 否 | `cn-hangzhou` | 阿里云地域（写入 `AlibabaConfig.setRegionId`；缺省沿用 sms4j 默认值） |
| `sms.<name>.endpoint` | 否 | sms4j 默认 | 厂商请求地址（写入 `AlibabaConfig.setRequestUrl`） |

- **凭据安全**：`access-key` / `secret-key` 等敏感值一律走 `app-config.txt`，禁止硬编码。
- **已删除的键**：`template-id`（模板由每次调用的入参给出）、`weight` / `max-retries` / `retry-interval` / `timeout`（sms4j 透传参数，本期不做负载均衡与重试）、`access-key-id` / `access-key-secret`（验签复用 `secret-key`，单密钥）。
- **未知键即失败**：`sms.` 前缀下、非 `sms.default-channel` 的键必须是 `sms.<name>.<option>` 且 `<option>` 在 §6.2 的配置键表内；否则启动失败（§6.3 步骤 5）。

### 6.2 通道类型映射（唯一定义点 `internal.sms4j.SmsSuppliers`）

| 配置 `type` 值 | sms4j supplier 字面量 | sms4j 配置类 | 配置键表 | 本期状态 |
| --- | --- | --- | --- | --- |
| `alibaba` | `alibaba` | `org.dromara.sms4j.aliyun.config.AlibabaConfig` | `access-key`（必填）/ `secret-key`（必填）/ `signature`（必填）/ `region-id`（可选）/ `endpoint`（可选） | **首期落地** |
| 其余 24 项 | 同名 | 各 `*Config` | 各家自定 | P1，按通道追加；首期不在白名单 → 配置即报「类型未知」 |

> supplier 字面量共 **25** 项。首期 `SmsSuppliers.supported()` 只返回 `{alibaba}`；其余类型在后续通道追加任务中逐个登记（每追加一家：加映射 + 必填键 + 单测），**不属于本期 P0**。

**配置键单点定义**：某厂商的 kebab-case 配置键（键名、必填性、写哪个 setter）只在一张映射表里出现一次；必填键集合与合法键集合都由该表推导，`SmsConfigLoader` 的校验与 `SmsSuppliers.newSupplierConfig` 的填充共用同一份定义。

### 6.3 配置解析与校验规则（唯一定义点 `aifei.SmsConfigLoader` + `internal.sms4j.SmsSuppliers`）

> 对齐 `aifei-email`：`EmailConfigLoader` 在 `aifei` 包（可读 `Prop`），选项白名单与校验规则集中一处；本模块同理：`aifei.SmsConfigLoader`（包内可见）读 `Prop`，类型与选项规则在 `internal.sms4j.SmsSuppliers`，装配期判定一次，之后不再二次校验。

1. **键扫描**：取全部以 `sms.` 开头的键并按键名排序，保证同一份非法配置的报错稳定可复现；`sms.default-channel` 跳过。
2. **键形状**：去掉 `sms.` 后必须是 `<name>.<option>`——`<name>` 非空白且不含 `.`，`<option>` 非空且不含 `.`；否则启动失败，消息含完整键名与原值（如 `sms.a.b.type`）。
3. **至少一条通道**：无任何 `sms.<name>.<option>` 键 → 启动失败，消息为 `sms: config sms.<name>.type is required but was: <empty>`。
4. **类型合法**：`sms.<name>.type` 缺失 → 必填失败；不在 `SmsSuppliers.supported()` → 启动失败，消息含类型键名与原值。
5. **未知键即失败**：该通道的每个配置键必须在 `SmsSuppliers.optionKeys(type)` 内（按键名排序首个非法键即失败），消息含完整键名与原值；不静默忽略。
6. **必填项**：按 `SmsSuppliers.requiredKeys(type)` 逐一校验非空白；缺失 → 启动失败，消息含**完整键名与原值**（原值为空显示 `<empty>`）。阿里云必填 = `{access-key, secret-key, signature}`。
7. **默认通道**：显式声明必须指向已声明通道（取首尾空白后比较）；未声明时单通道取唯一通道、多通道失败。
8. **失败不改动运行状态**：`SmsPlugin.start()` 内先全量解析校验成 `List<SmsChannelConfig>`、再构建全部客户端，全部通过后才一次安装进通道注册表；任一步失败注册表保持原样，不留半装配（§7.2）。

---

## 7. 内部结构、依赖探测与行为契约

### 7.1 各类型职责（★ 后为该规则的唯一定义点）

| 类型 | 包 | 职责 |
| --- | --- | --- |
| `SmsClient` / `SmsKit` | 根 | 发送门面；委托 `internal.SmsChannelRegistry` 取实例 |
| `SmsResult` / `SmsException` | 根 | 结果值对象 / 统一异常（构造器 public，唯一构造点在 `SmsErrors`） |
| `SmsReceiptListener` / `SmsReceipt` / `SmsIo` | spi | 回执监听器 + 回执内容值对象 + 回执传输桥接（公共承诺） |
| `SmsPlugin` | aifei | ★ 装配生命周期：`implements Plugin`、`start/stop` 幂等、一次安装注册表快照、注册 `@Inject` 稳定代理（类级双检守卫 `singletonRegistered`）、调用 `SmsConfigLoader` |
| `SmsHandler` | aifei | ★ 回执路由：`extends Handler`（抽象类，非 implements）+ `handle(String path, I in, O out)`；固定前缀 `/sms/callback/{channel}`、验签、解析、监听器交付与响应闭环（§8） |
| `SmsConfigLoader` | aifei | ★ `sms.*` 配置键名解析与校验唯一定义点（包内可见；读 `Prop`，返回 `List<SmsChannelConfig>`）；类型与选项判定经 `SmsSuppliers` |
| `SmsChannelRegistry` | internal | ★ 通道注册表：单 `volatile` 不可变快照（`clients` / `configs` / `defaultChannel`），`install` / `clear` / `defaultClient` / `use` / `channels` / `config` / `isStarted`（快照判空）/ `proxy`（注入用稳定代理，委托逻辑内联在注册表内） |
| `SmsChannelConfig` | internal | 单通道配置值对象（不可变）：`name` / `type` / 原始 kebab-case `options`；验签密钥等经 `getOption` 按原键名读取 |
| `SmsSuppliers` | internal.sms4j | ★ 厂商映射唯一定义点：类型白名单 + 配置键表（键名 / 必填性 / setter 单点定义）+ 回调参数 → 回执字段映射；`supported` / `isSupported` / `requiredKeys` / `optionKeys` / `newSupplierConfig` / `toReceipt` |
| `SmsBlendFactory` | internal.sms4j | ★ 客户端批量构建唯一装配点：`buildClients(List<SmsChannelConfig>) → Map<String, SmsClient>`，内部经 `SmsSuppliers.newSupplierConfig` 建配置 → `SmsFactory.createSmsBlend(config)`（返回 **void**）→ `SmsFactory.getSmsBlend(configId)` 取回 → `new Sms4jClient(name, blend)`；★ mock 注入点 `setBlendFactory(Function)` |
| `Sms4jClient` | internal.sms4j | 发送实现：`implements SmsClient`，调 `SmsBlend.sendMessage`，结果映射（流水号 / 厂商描述）与异常翻译都在本类内完成 |
| `SmsReceiptVerifier` | internal.sms4j | ★ 阿里云回执验签唯一实现（HMAC-SHA1，§8.3）；`verify(Map<String,String> params, String secret)` |
| `SmsDeps` | internal.sms4j | ★ 唯一 `Class.forName` 点（`org.dromara.sms4j.core.factory.SmsFactory`，不初始化，第二参 `false`）；`requireSms4j()` + 包级 `requireSms4j(ClassLoader)`（测试注入）；缺失抛可读异常 |
| `SmsErrors` | internal | ★ `SmsException` 唯一构造点 + ★ 全部异常消息措辞唯一定义点（§7.5） |

> **非承诺构件计数口径**：`SmsChannelConfig` / `SmsChannelRegistry` / `SmsConfigLoader` 等属非承诺实现层与接入层构件，与 `SmsPlugin` / `SmsHandler` 同类——**不计入根包 4 个公共类型与 `spi` 3 个公共类型**（门禁 `publicSurfaceExact` 的计数口径不变，仍按 §5.5 冻结名单断言）。公共签名零第三方 / 零框架类型约束对 `spi` 三类型同样适用，由 `PublicApiContractTest` 反射断言。

### 7.2 装配生命周期（`SmsPlugin`）

对齐 `OssPlugin` / `EmailPlugin` 范式：

> 下列流程与实际 `SmsPlugin` 源码一致（签名以 `aifei/SmsPlugin.java` 为准）：

```text
SmsPlugin(Prop prop)               // 构造期只持引用，null → SmsErrors.propNull()，不解析不校验
  - if (prop == null) throw SmsErrors.propNull()
  - this.prop = prop

start()  [synchronized, 幂等]
  if started → return
  SmsDeps.requireSms4j()                                   // ① 依赖探测（启动即失败）
  List<SmsChannelConfig> configs = SmsConfigLoader.load(prop)   // ② 全量解析 + 校验（失败含键名原值）
  String defaultChannel = SmsConfigLoader.defaultChannel(prop, configs)   // ③ 默认通道
  Map<String, SmsClient> clients = SmsBlendFactory.buildClients(configs) // ④ 构建全部客户端
  if (!singletonRegistered):                               // ⑤ @Inject 单例 = 注册表的稳定代理
      synchronized (SmsPlugin.class):                      //    addSingletonObject 不幂等，仅注册一次；
          if (!singletonRegistered):                       //    标志类级静态、方法锁实例锁 → 类级双检
              AopKit.get().addSingletonObject(SmsClient.class, SmsChannelRegistry.proxy())
              singletonRegistered = true
  SmsChannelRegistry.install(clients, configs, defaultChannel)   // ⑥ 一次安装快照（装配生效点）
  started = true

stop()   [synchronized, 幂等]
  if !started → return
  SmsChannelRegistry.clear()                               // 清空快照：门面与回执接收统一失败
  started = false
  // 说明：singletonRegistered 不复位（框架无注销 @Inject 单例的公开 API，对齐 OssPlugin / EmailPlugin）；
  //       已注册的是不缓存客户端的稳定代理，重装配后自动指向新发送器，停止期间调用抛「插件未启动或已停止」。
```

**装配生效点只有一次（AC-05）**：依赖探测、配置校验、客户端构建都在安装快照之前完成；任一步失败**不改动注册表**，因此既「不留半装配」，也不会因为一次失败的装配把已在运行的通道清空。`start()` 随后以合法配置重试即可正常工作。

**stop() 后调用语义（AC-04）**：快照为空即未装配，`SmsKit.*` 调用抛 `SmsException("sms: plugin not started or stopped, call SmsPlugin.start() first")`（§7.5 场景 6）；已注入的 `SmsClient` 是稳定代理，取当前默认通道客户端时同样因快照为空抛该异常。故即使 `@Inject` 单例仍被持有，也不会出现「持有旧实例仍发送成功」。

**幂等**：`start()` / `stop()` 均 `synchronized` + `started` 守卫；连续两次无副作用、状态不叠加。

### 7.3 发送链路

> 下列为调用链**示意**，实际签名见 `internal/sms4j/Sms4jClient.java`。

```text
SmsKit.use().send(phone, templateId, variables)        // 默认通道
  或 SmsKit.use(name).send(...)                        // 命名通道
  或 @Inject SmsClient（稳定代理 → 现取默认通道客户端）
  → Sms4jClient.send(...)
      → 参数校验（phone / templateId 非空白，§7.5 场景 4/5）
      → SmsChannelRegistry.isStarted() 校验（场景 6）
      → SmsBlend.sendMessage(phone, templateId, variables)   // sms4j 内核（同步阻塞）
          · sms4j 内部：ProviderFactory → AlibabaSmsImpl → AliyunUtils 出站签名 → HTTP POST
      → 成功：response.isSuccess() → new SmsResult(channelName, requestIdOf(data), messageOf(data))
      → 厂商错误：response 为空或 !isSuccess() → SmsErrors.supplierError(code, message) → SmsException
      → 网络异常 / sms4j 异常：catch → SmsErrors.networkError(channelName, e) → SmsException（保留 cause）
```

- **换厂商只改配置**（AC-03）：业务代码只认 `SmsClient.send`；切换 `sms.<name>.type` + 厂商配置项后，`SmsBlendFactory` 构建对应厂商 `SmsBlend`，发送代码零改动。
- **多通道独立实例**（AC-02）：每个 `sms.<name>` 独立构建 `SmsBlend`（独立 configId），`SmsKit.use(name)` 取各自 `Sms4jClient`；默认通道由 `sms.default-channel` 切换。
- **并发**（Q-08）：注册表快照不可变（一次 `volatile` 写、多线程读同一快照）；`Sms4jClient` 无可变字段；`SmsBlend` 带线程安全的内部代理；模块不额外加锁。
- **结果映射口径**：`requestId` 依次取厂商数据中 `BizId` / `MessageId` / `RequestId` / `bizId` / `messageId` 的首个非空白值；`message` 取 `Message` 字段，无则取原始数据文本。只读 Map 形态的厂商数据，不做字符串猜测。

### 7.4 依赖缺失探测

- **唯一探测点**：`internal.sms4j.SmsDeps.requireSms4j()`。
- **方式**：`Class.forName("org.dromara.sms4j.core.factory.SmsFactory", false, loader)`（第二参 `false` = 不初始化类）；捕获 `ClassNotFoundException` / `LinkageError`（含 `NoClassDefFoundError`）。
- **时机**：`SmsPlugin.start()`（启动即失败）。
- **缺失行为**：抛 `SmsException("sms: org.dromara.sms4j:sms4j-core:3.3.6 is required, add it to your dependencies")`（场景 8），**不裸抛** `NoClassDefFoundError`。
- **门禁**：`classForNameOnlyInDeps` 断言全模块仅此一处 `Class.forName`。

### 7.5 异常语义表（全部失败路径，无遗漏）

消息**逐字**由 `SmsErrors` 构造；`{...}` 为占位拼接值。分类：**参**=参数错误 / **依赖**=依赖缺失 / **装配**=装配期 / **厂商**=厂商返回错误 / **网络**=网络异常 / **解析**=回执解析失败 / **状态**=插件状态错误。

| # | 类 | 场景 | 行为 | 消息（逐字，唯一措辞来源） |
| --- | --- | --- | --- | --- |
| 1 | 装配 | 装配入口 `Prop` 为 `null` | 拒绝 | `sms: prop can not be null` |
| 2 | 装配 | 未声明任何通道 / 必填项缺失或为空白 | 启动失败 | `sms: config {fullKey} is required but was: {rawValue}`（空值显示 `<empty>`） |
| 3 | 装配 | 配置项非法：键形状 / 未知配置项 / 通道类型 / 默认通道 | 启动失败 | `sms: config {fullKey} is invalid but was: {rawValue}, reason: {reason}` |
| 4 | 参 | `send` 手机号为 `null` / 空白 | 拒绝 | `sms: phoneNumber must not be blank` |
| 5 | 参 | `send` 模板 ID 为 `null` / 空白 | 拒绝 | `sms: templateId must not be blank` |
| 6 | 状态 | 插件未启动 / 已停止时调用门面或已持有的客户端 | 拒绝 | `sms: plugin not started or stopped, call SmsPlugin.start() first` |
| 7 | 状态 | `SmsKit.use(name)` 通道不存在 | 拒绝 | `sms: channel not found: {name}` |
| 8 | 依赖 | sms4j 缺失（探测失败） | 包装可读异常 | `sms: org.dromara.sms4j:sms4j-core:3.3.6 is required, add it to your dependencies` |
| 9 | 厂商 | 厂商返回错误应答 | 包装 | `sms: supplier error on channel {name}, code: {vendorCode}, message: {vendorMsg}` |
| 10 | 网络 | 发送底层网络异常 | 包装 | `sms: network error on channel {name}, cause: {causeMsg}`（cause=原异常） |
| 11 | 解析 | 回执报文解析失败（回调参数为空） | 拒绝回执 | `sms: receipt parse failed on channel {name}, cause: {causeMsg}`（cause=原异常） |

- 场景 3 的 `reason` 取值：`expected sms.<name>.<option>` / `unknown option` / `unknown channel type` / `unknown channel` / `required when multiple channels are declared`。
- **不降级**：任何失败都抛 `SmsException`，不返回半截数据、不静默吞错、不吞 cause；**回执验签失败不是异常**，由 `SmsHandler` 以 `403 {"Status":"FAIL"}` 应答（§8.4）。
- **cause 保留**：场景 10/11 用 `new SmsException(msg, cause)`，其余 `new SmsException(msg)`。
- **消息不含第三方类型名**：`causeMsg` 沿 cause 链取最深一层的非空 `getMessage()`，厂商异常的类名（如 `SmsBlendException`）不得进入消息。
- **枚举值**：以上措辞为唯一定义点，测试按表逐字断言；门禁 `errorMessagesOnlyInErrors` 锁定 `sms: ` 前缀仅出现在 `internal/SmsErrors.java`。
- **异常工厂**：存量方法名不改（问题名式，如 `blankPhoneNumber()` / `requiredConfig(...)` / `channelNotFound(...)`）；新增用形容词 / 状态式（如 `notStarted()` / `invalidConfig(...)` / `sms4jMissing()`）。

### 7.6 mock 可注入点

> 下列签名与实际 `internal/sms4j/SmsBlendFactory.java` 一致（`SmsFactory.createSmsBlend` 返回 `void`，不可写作方法引用 `SmsFactory::createSmsBlend`）：

```java
// internal.sms4j.SmsBlendFactory —— 默认装配函数：createSmsBlend 返回 void，需再按 configId 取回
private static final Function<SupplierConfig, SmsBlend> DEFAULT_FACTORY =
        new Function<SupplierConfig, SmsBlend>() {
            public SmsBlend apply(SupplierConfig config) {
                SmsFactory.createSmsBlend(config);                    // void：内部注册
                return SmsFactory.getSmsBlend(config.getConfigId());  // 取回已注册实例
            }
        };

private static Function<SupplierConfig, SmsBlend> blendFactory = DEFAULT_FACTORY;

// 包级可见（同包测试直调、示例工程经反射调用）；factory == null 时恢复 DEFAULT_FACTORY：
static void setBlendFactory(Function<SupplierConfig, SmsBlend> factory) { ... }
```

- **注入对象**是 sms4j 的 `SmsBlend` 接口（测试自行实现 mock，返回预设 `SmsResponse`），**不涉及真实短信**。
- 注入点位于 `internal`，**不进入公共面**（门禁不计数）；注入时机在 `SmsPlugin.start()` 之前。
- 测试与模块同包（`cn.hg.aifei.sms.internal.sms4j` 测试包）直调该注入点，不用反射；示例工程（`aifei-sms-demo`）不同包，经反射调用。

---

## 8. 回执接收设计（R-05 / AC-07）

### 8.1 回执链路总览

> 下列链路与实际 `aifei/SmsHandler.java` 一致；读写交换经 `spi.SmsIo<I>` 桥接（`params` / `body` / `reply`）：

```text
厂商 HTTP 回调 POST /sms/callback/{channel}
  → SmsHandler.handle(String path, I in, O out)   [extends Handler（抽象类）；aifei 接入层，唯一 import cn.aifei.* 的回执构件]
      → 前缀判断：path 不以 /sms/callback/ 开头 → 交 next.handle(...)，非回执路径不处理
      → 路由：channelOf(path) 取 {channel} 段 → SmsChannelRegistry.config(channel)
          · 未装配或通道未知（config == null）→ io.reply(in, 404, FAIL_JSON)，结束交换
      → 读参数：io.params(in) → Map<String,String>（抛 RuntimeException → io.reply 500 FAIL）
      → 验签：SmsReceiptVerifier.verify(params, config.getOption("secret-key"))
          · 密钥取自通道配置的 secret-key（§8.3）
          · 验签失败 → io.reply(in, 403, FAIL_JSON)，不交付监听器，结束交换（不抛异常）
      → 解析：SmsSuppliers.toReceipt(channel, params) → SmsReceipt（状态 / 流水号 / 手机号 / 时间）
          · 解析失败（异常）→ io.reply(in, 500, FAIL_JSON)
      → 交付：遍历已注册的 SmsReceiptListener → onReceipt(receipt)（同步调用；单个监听器异常不阻断其余监听器）
      → 响应：任一监听器异常 → io.reply(in, 500, FAIL_JSON)；全部成功 → io.reply(in, 200, SUCCESS_JSON)，结束交换
```

- **注册顺序敏感**（对齐 `aifei-weixin` 的 `WeixinHandler` 须在 `FrontHandler` 之前）：`SmsHandler` 必须注册在渲染首页的 Handler 之前，否则回调请求被渲染成首页。
- **模块不落库、不做幂等去重**：重复投递由消费方监听器按流水号自行处理（对齐 `aifei-weixin` 契约）。
- **不记录监听器异常**：零日志绑定，监听器异常以 500 FAIL 回执厂商（促使厂商重投），失败细节由消费方在自己的监听器内处理。

### 8.2 `SmsHandler` 契约（`cn.hg.aifei.sms.aifei`）

**形态**：`public final class SmsHandler<I extends Input, O extends Output> extends Handler<I, O>`（`Handler` 是**抽象类**，须 `extends` 而非 `implements`）。**唯一构造** `SmsHandler(SmsIo<I> io, List<SmsReceiptListener> listeners)`；入口 `handle(String path, I in, O out) throws Exception`。因框架 `Output` 为空接口、无写响应能力，读写交换一律经 `SmsIo<I>` 桥接（§5.4）。

| 关注点 | 行为 |
| --- | --- |
| 前缀 | 固定 `/sms/callback`（私有常量），回执路径恒为 `/sms/callback/{channel}`；不做自定义前缀 |
| 路由 | 取前缀后第一段为通道标识；`SmsChannelRegistry.config(channel)` 取不到配置（含未装配）→ `io.reply(in, 404, FAIL_JSON)` 并结束交换 |
| 验签 | `SmsReceiptVerifier.verify(params, config.getOption("secret-key"))` 为假 → `io.reply(in, 403, FAIL_JSON)`；不做类型二次判定（配置期已保证类型在合法白名单内） |
| 闭环 | 匹配到回执路径即经 `SmsIo` 自行读写响应、**结束交换**，不再调用 `next.handle(...)`；非回执路径交 `next` |
| 构造校验 | `io` / `listeners` 均非 null（空监听器列表 → 验签通过后仅回 SUCCESS，不交付） |
| 交付 | 监听器按注册顺序同步调用；单个监听器抛异常不阻断其余监听器，最终应答 500 FAIL |

### 8.3 阿里云验签实现（首期落地）

- **算法**：HMAC-SHA1（阿里云短信状态报告回调签名 `signature` = Base64(HMAC-SHA1(secret, 排序后的参数规范串))）。
- **实现**：`SmsReceiptVerifier.verify(Map<String,String> params, String secret)`：
  1. 取回调参数中 `signature`（兼容 `Signature`），缺失 → false；
  2. 剔除 `signature` 键，其余参数按 key 字典序排序，拼 `key+value`（不加分隔符，符合阿里云规范）；
  3. `Mac.getInstance("HmacSHA1")` + `SecretKeySpec(secret.getBytes(UTF_8), "HmacSHA1")` → `doFinal` → `Base64`；
  4. `MessageDigest.isEqual(expectedBytes, providedBytes)` 常量时间比较（防时序攻击）→ 布尔结果。
- **密钥来源**：`sms.<channel>.secret-key`（§6.1），从 `SmsChannelConfig` 取；缺失或空白 → 验签失败（403）。
- **纯 JDK**：仅用 `javax.crypto.Mac` / `java.security.MessageDigest` / `java.util.Base64`；不引入任何第三方密码学库。

### 8.4 回执内容解析与响应契约（按通道定稿）

**阿里云回执字段解析**（`SmsSuppliers.toReceipt`）：

| `SmsReceipt` 字段 | 阿里云回调来源 | 缺省处理 |
| --- | --- | --- |
| `status` | `ResultCode`（如 `OK` / 失败码）或 `Status` | 缺失 → 空串 |
| `requestId`（流水号） | `MessageId` / `BizId` | 缺失 → 空串 |
| `reportTime`（时间） | `ReportTime` / `NotifyTime`（数字按秒或毫秒判别，日期按 `yyyy-MM-dd HH:mm:ss` 解析） | 缺失或无法解析 → 接收时刻 `System.currentTimeMillis()` |
| `phoneNumber` | `PhoneNumber` / `DestCode` | 缺失 → 空串 |
| `channelName` | URL 路由得到的通道标识 | 必有 |

**响应契约**：

| 场景 | HTTP 状态 | 响应体 | 是否交付监听器 |
| --- | --- | --- | --- |
| 验签通过 + 解析/交付成功 | 200 | `{"Status":"SUCCESS"}` | 是 |
| 验签失败（含密钥缺失 / 签名缺失） | 403 | `{"Status":"FAIL"}` | **否** |
| 解析失败 / 监听器抛异常 | 500 | `{"Status":"FAIL"}` | 否（异常监听器不影响其他监听器，应答仍为 FAIL） |
| 未知通道 / 插件未装配 | 404 | `{"Status":"FAIL"}` | 否 |

- HTTP 状态码与响应体双表达（便于排障）；对齐阿里云回调应答约定。
- `SmsReceiptListener` 同步调用（在回调线程内），消费方耗时逻辑应自行转异步（对齐 `aifei-weixin`「回调链路禁止同步调用 Api」的教训）。

---

## 9. 架构门禁设计（`ArchitectureBoundaryTest`）

- **位置 / 机制**：`src/test/java/cn/hg/aifei/sms/ArchitectureBoundaryTest.java`；`Files.walk(Paths.get("src/main/java"))` 收集全部 `.java`，按**源码文本**断言（路径分隔符归一化为 `/`，注释剥离后匹配字面量）。
- **执行位置**：必须在 `aifei-sms/` 根目录（依赖相对路径 `src/main/java`），不得放宽断言。
- **关键常量**：

```java
private static final Path   SOURCE_ROOT = Paths.get("src/main/java");
private static final String ROOT_PACKAGE     = "cn/hg/aifei/sms/";
private static final String SPI_PACKAGE      = "cn/hg/aifei/sms/spi/";
private static final String BRIDGE_PACKAGE   = "cn/hg/aifei/sms/aifei/";
private static final String ADAPTER_PACKAGE  = "cn/hg/aifei/sms/internal/";
private static final String SMS4J_PACKAGE    = "cn/hg/aifei/sms/internal/sms4j/";
private static final int    EXPECTED_ROOT_TYPES = 4;
private static final int    EXPECTED_SPI_TYPES = 3;
private static final Set<String> EXPECTED_ROOT_TYPES_SET = new LinkedHashSet<>(Arrays.asList(
        "SmsClient.java", "SmsKit.java", "SmsResult.java", "SmsException.java"));
private static final Set<String> EXPECTED_SPI_TYPES_SET = new LinkedHashSet<>(Arrays.asList(
        "SmsReceiptListener.java", "SmsReceipt.java", "SmsIo.java"));
```

### 9.1 断言清单（12 例，方法名可直接照写为测试方法）

| # | 测试方法 | 判定口径 | 风险针对 |
| --- | --- | --- | --- |
| 1 | `sms4jOnlyInAdapter` | 每条 `import org.dromara.sms4j.` 只允许出现在 `SMS4J_PACKAGE` 下文件；出现在根包 / spi / aifei / internal 其它子包即失败 | 第三方实现类型泄漏 |
| 2 | `frameworkOnlyInBridgePackage` | `import cn.aifei.` 只允许出现在 `BRIDGE_PACKAGE` 下文件 | 框架引用被绕过 |
| 3 | `noSqlOrUndertowInLibrary` | 全模块 `.java` 不得 `import io.undertow.` / `import java.sql.`；pom 不得有 JDBC / `aifei-db` | 库模块零 Web / 零 DB |
| 4 | `noSlf4jBinding` | 全模块（含 test）`.java` 不得 `import org.slf4j.`；pom 不声明 `slf4j-simple` / `logback` / `log4j` | 日志绑定被悄悄引入 |
| 5 | `publicSurfaceExact` | 根包直接子 `.java` 数量精确 = 4 且集合等于 `EXPECTED_ROOT_TYPES_SET`；`spi` 包精确 = 3 且集合等于 `EXPECTED_SPI_TYPES_SET` | 同名替换 / 增删公共类型 |
| 6 | `classForNameOnlyInDeps` | `Class.forName` 只允许出现在 `internal/sms4j/SmsDeps.java` | 依赖探测散落（§7.4） |
| 7 | `errorMessagesOnlyInErrors` | 消息前缀 `sms: ` 只允许出现在 `internal/SmsErrors.java` | 异常消息措辞唯一定义点（§7.5） |
| 8 | `java8Compatibility` | 不得出现 `List.of(` / `Map.of(` / `Set.of(` / `record ` / `var ` 局部声明 / `"""` / `sealed ` / `instanceof` 模式匹配 | Java 8 兼容底线 |
| 9 | `noStarterDependency` | pom 不得出现 `sms4j-spring-boot-starter` / `sms4j-solon-plugin` / `org.springframework` / `org.noear` | 禁 starter / solon |
| 10 | `testSourcesOfflineOnly` | 扫描 `src/test/java`：`http://` / `https://` 字面量 host 只能是 `127.0.0.1` / `localhost`（注释先剥离） | 测试联网 |
| 11 | `configKeysOnlyInLoader` | 字面量 `sms.default-channel` 与 `"sms."` 配置前缀只允许出现在 `aifei/SmsConfigLoader.java` | 配置键名唯一定义点（§6.3） |
| 12 | `supplierTypesOnlyInFactory` | supplier 字面量集合（如 `"alibaba"`）的映射定义只允许出现在 `internal/sms4j/SmsSuppliers.java` | 通道类型映射唯一定义点（§6.2） |

> 公共签名零第三方 / 零框架类型与接入构件形态不再用源码文本扫描断言，改由 `PublicApiContractTest` 的 3 例反射契约承接（公共类型集合与成员数量、形态、签名类型）。
>
> **实现要点**：私有工具 `javaFiles(Path)` / `imports(String)` / `stripComments(String)` / `normalize(Path)` / `isDirectChild(String, String)`；异常消息须列出**违规文件 + 违规内容**。
> 门禁**不得为兼容错误用法而放宽或绕过**；新增例外必须先改本文契约章节再改断言，并在本文与模块 `AGENTS.md` 登记。
> 门禁外的构建期断言：主 JAR 全部 class major = 52（`javap -verbose` 抽查 `SmsClient.class` / `SmsKit.class` / `SmsPlugin.class` / `SmsDeps.class`）；`mvn dependency:tree` 只出现依赖允许清单。

---

## 10. 依赖与构建

### 10.1 依赖表

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | **`provided`** | 生态底座（`Plugin` / `Prop` / `AopKit` / `Handler` / `Input` / `Output`）；本模块源码仅 `aifei` 包引用；消费方自带、不传递 |
| `org.dromara.sms4j:sms4j-core:3.3.6` | **`optional`** | 唯一实现内核，经 `internal.sms4j` 引用；不传递，缺失时启动期可读失败（场景 8） |
| `junit:junit:4.13.2` | `test` | 单元测试 + 架构门禁 |
| （测试辅助）mock `SmsBlend` | test 源码 | 测试自行实现 `SmsBlend` 接口返回预设 `SmsResponse`，不真实发短信、不提交二进制 |

> 回执验签只用 JDK 密码学 API（`javax.crypto.Mac` + `MessageDigest.isEqual`），**不引入任何第三方密码学依赖**，也不存在「可选依赖缺失 → 验签恒 false」的失败模式。

- **零日志绑定**：不声明 `slf4j-simple` / `logback` / `log4j`（sms4j 传递的 `slf4j-api` 仅 API，无绑定；消费方自选）。
- **零 DB / 零 Web 容器**：无 JDBC / 连接池；不引入 `io.undertow.*`（库模块本体）。
- pom 对齐同仓库模块模板：`maven-compiler-plugin`（`source`/`target` 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory = ${project.basedir}`，门禁依赖相对路径）+ forceCreation source plugin + javadoc plugin（`excludePackageNames` 排除 `internal.*` 与 `aifei`）+ Central 发布元数据与 `central-release` profile。

### 10.2 `dependency:tree` 允许清单

以依赖树为准。断言口径重申：① 除 `aifei:provided` / `sms4j-core:optional` 及其传递项 / `junit:test` 外，出现任何条目即依赖失控；② sms4j 全传递项均 `optional`；③ 无日志绑定实现；④ 无 Spring / JDBC / 连接池；⑤ 无 starter / solon；⑥ 允许清单额外登记两项**受限传递依赖**——`fastjson2`（scope `provided`，由消费方自带）与 `hamcrest-core`（scope `test`，由 `junit` 传递），二者均非本模块 pom 直接声明、不进消费方运行 classpath，**不违背**「零强制第三方运行依赖 / 无日志绑定 / sms4j optional」纪律；精确坐标与版本以 `mvn dependency:tree` 为准。

### 10.3 验证命令（模块根目录）

```bash
cd aifei-sms
mvn clean verify                                                        # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest                                # 仅架构门禁（12 例）
mvn test -Dtest=PublicApiContractTest                                   # 仅公共面契约（3 例）
mvn dependency:tree                                                     # 断言：仅依赖允许清单
javap -verbose target/classes/cn/hg/aifei/sms/SmsClient.class | findstr "major version"   # 期望 52
```

---

## 11. 跨文件约定

| 约定 | 内容 |
| --- | --- |
| **命名** | 根包与 `spi` 公共类型逐字按 §5；值对象访问器不带 `get` 前缀；`internal` / `aifei` 类型按 §7.1 表名；测试用 mock 用业务视角命名，禁 `foo`/`bar`/`test` 无义名；文件头版权块按根 `AGENTS.md` 统一声明 |
| **公共方法 javadoc** | 简体中文；根包 4 类型 + `spi` 3 类型的每个公共成员写全 `@param` / `@return` / `@throws SmsException`；`SmsKit` 明确「须先 `SmsPlugin.start()`」 |
| **异常消息** | 唯一定义点 `SmsErrors`，逐字对齐 §7.5；`sms: ` 前缀；禁止在其它实现类自拼（门禁 7） |
| **异常工厂命名** | 存量方法名不改（问题名式）；新增用形容词 / 状态式（如 `notStarted()` / `invalidConfig(...)` / `sms4jMissing()`） |
| **依赖探测** | 唯一 `Class.forName` 点 `SmsDeps`（门禁 6）；不反射实例化厂商、不 `ServiceLoader` |
| **配置键解析** | 唯一 `aifei/SmsConfigLoader`（门禁 11）；类型与选项映射唯一 `internal/sms4j/SmsSuppliers`（门禁 12） |
| **通道注册表** | 唯一 `internal/SmsChannelRegistry`：单 `volatile` 不可变快照，装配一次安装、停止一次清空；注入用稳定代理的委托逻辑内联在注册表内 |
| **回执验签** | 唯一 `internal/sms4j/SmsReceiptVerifier`；纯 JDK `HmacSHA1`，常量时间比较；密钥只从通道配置的 `secret-key` 取 |
| **线程安全** | 注册表快照不可变；`Sms4jClient` 无可变字段；`SmsPlugin.start/stop` synchronized；模块不自建线程池 |
| **行尾与编码** | `.md` / `.java` 一律 CRLF、UTF-8（根 `AGENTS.md`，`core.autocrlf=true`）；批量改写按字节读写、整文件读入断言后单次写回 |
| **测试离线** | 全部单测零外网；mock `SmsBlend` 返回预设 `SmsResponse`，不真实发短信；门禁 10 扫测试源码 host |
| **git 纪律** | Conventional Commit；`git status` 无 `AD` 残留；当日工作日志追加仓库根协作记忆目录 |

---

## 12. 测试策略与 demo 端点清单

### 12.1 测试策略

| 层 | 覆盖 | 判据 |
| --- | --- | --- |
| **架构门禁** | `ArchitectureBoundaryTest` 12 例（§9） | 全绿；不得放宽 |
| **公共面契约** | `PublicApiContractTest` 3 例：公共类型集合精确相等、形态与成员数量、公共签名只出现 JDK 与本模块类型（反射） | §5 / Q-01 |
| **字节码** | 主 JAR 全部 class major = 52（`javap` 抽查 `SmsClient` / `SmsKit` / `SmsPlugin` / `SmsDeps`） | 恒 52 |
| **发送契约** | `SendContractTest` 4 例：模板化发送返回 `SmsResult` / 多通道独立实例 / 仅改默认通道配置 / 并发无状态污染 | §5.1 / §7.3 / AC-01~AC-03 / Q-08 |
| **装配生命周期** | `PluginLifecycleTest` 7 例：start 后可用 / stop 后抛场景 6 / 通道集合与命名通道同样失败 / start×2、stop×2 幂等 / 失败不改动注册表且可重装配 / 注入单例跟随新装配 / 并发 start 不重复注册单例 | §7.2 / AC-04~AC-05 |
| **配置校验** | `ConfigValidationTest` 8 例：无通道 / 必填缺失 / 类型未知 / 未知配置项 / 键形状非法 / 默认通道非法 / 多通道缺默认 / 空 Prop | §6.3 / AC-05 |
| **依赖缺失** | `DependencyMissingTest` 2 例：隔离类加载器模拟缺失抛场景 8 可读异常，无裸 `NoClassDefFoundError`；依赖存在时探测通过 | §7.4 / AC-06 |
| **回执** | `ReceiptTest` 6 例：验签通过交付并解析字段 / 验签失败 403 不交付 / 缺验签密钥按失败处理 / 未知通道 404 / 监听器异常 500 / 非回执路径不写响应 | §8 / AC-07 |
| **异常契约** | `ExceptionContractTest` 6 例：参数 / 厂商 / 网络 / 通道不存在 / 解析失败逐字消息 + cause 保留 + 消息不含第三方类型名 | §7.5 / AC-08 |
| **依赖树** | `mvn dependency:tree` 仅依赖允许清单；无 Spring / 日志绑定 / starter | §10.2 / Q-03 |

- **离线**：全部单测零外网；mock `SmsBlend` 返回预设 `SmsResponse`（门禁 10）。
- **测试与实现同包**：需要访问包级注入点的用例与辅助类放在 `cn.hg.aifei.sms.internal.sms4j` 测试包直调，不用反射；mock 实现放在 `cn.hg.aifei.sms.support`。
- **判据**：`aifei-sms/` 内 `mvn clean verify` **0 failure / 0 error**（现状 48 例）。

### 12.2 demo 端点清单（`aifei-sms-demo`，不发布）

- **位置**：仓库根 `aifei-sms-demo/`（与 `aifei-sms/` 平级）；依赖 `io.github.gollyhu:aifei-sms:1.0.0-SNAPSHOT` + `org.dromara.sms4j:sms4j-core:3.3.6`（demo 以 `compile` 自带，验证 optional 口径）+ `cn.aifei:aifei`（demo 以 `compile` 自带，验证 provided 口径）。
- **端口**：**18180**（18100 mq / 18110 job / 18120 http / 18130 trace / 18140 id / 18150 excel / 18160 audit / 18170 i18n / 18190 email / 18200 tools 已占用）。
- **形态**：官方同步 HIO 件（`cn/aifei/eco/arch/**`）+ `console/**`（自带日志）+ `service/**`（`SmsDemoService` / 根路径跳转页）+ `mock/**`（mock 发送内核、回执记录、回执传输桥接）+ `DemoAppConfig` + `start-demo.bat` / `start-demo.sh`；离线可跑、零外网。
- **mock**：demo 经 §7.6 注入点设 `MockSmsBlend`（返回预设 `SmsResponse`），**不真实发短信**（反射调用包级注入点，允许）。
- **端点契约**（信封 `code` / `data` / `msg`，HTTP 状态恒 200，语义由 `code` 承载；`/sms/demo/...` 命名空间；回执 Handler 端点除外）：

| 端点 | 方法 | 请求 | `data` 内容 | 对应场景 |
| --- | --- | --- | --- | --- |
| `/` | GET | — | 跳转页（meta refresh 至演示页） | 入口 |
| `/sms/demo/page` | GET | — | 页面（静态层 HTML） | 页面 |
| `/sms/demo/send` | POST | 通道名 + 手机号 + 模板 ID + 变量 JSON | `{ channel, requestId, message }` —— 经 mock `SmsBlend` 返回 | 场景 1 模板化发送 |
| `/sms/demo/channels` | GET | — | `{ channels: [...], default: "..." }` —— 已装配通道与默认通道 | 场景 2 多通道切换 |
| `/sms/demo/config-error` | GET | — | `{ error: "sms: config sms.aliyun.access-key is required but was: <empty>" }` —— `new SmsPlugin(非法配置).start()` 的真实失败消息 | 场景 3 配置错误态 |
| `/sms/demo/dependency-missing` | GET | — | `{ error: "sms: org.dromara.sms4j:sms4j-core:3.3.6 is required ..." }` —— 隔离类加载器真实探测失败的消息 | 场景 4 依赖缺失态 |
| `/sms/callback/{channel}`（Handler） | POST | 模拟厂商回调报文 + 签名 | 走真实 `SmsHandler`：验签 → 解析 → 监听器 → `{"Status":"SUCCESS"/"FAIL"}`（200 / 403 / 404 / 500） | 场景 5 回执接收 |
| `/sms/demo/receipt-sign` | POST | 回调参数 JSON | `{ signature: "..." }` —— 按阿里云规范计算演示签名（JDK HMAC-SHA1），供页面 POST 到真实回调端点 | 场景 5 辅助 |
| `/sms/demo/receipts` | GET | — | `{ receipts: [ {status, requestId, reportTime, phoneNumber, channel} ] }` —— 监听器记录内容 | 场景 5 展示 |
| `/sms/demo/reset` | POST | — | 清空回执记录 | 场景 6 空态复位 |
| `/sms/demo/state` | GET | — | `{ sms4jAvailable: true, version: "3.3.6", channels: {...} }` | 依赖状态展示 |

- **端点真实性**：`/send` 必须真实走 `SmsKit`→`Sms4jClient`→mock `SmsBlend` 全链路（不得静态假数据）；`/sms/callback/{channel}` 必须经真实 `SmsHandler` 验签与解析；`/config-error` 与 `/dependency-missing` 的消息由真实装配失败与真实探测产生（非硬编码字符串）。

### 12.3 demo 页面展示内容（6 场景）

1. **模板化发送**：填手机号 + 选模板 + 填变量 → 发送 → 展示通道、厂商流水号与厂商描述（mock，不真实发短信）。
2. **多通道切换**：下拉切换通道 → 同一发送代码不变、结果落点不同（不同通道标识）。
3. **配置错误态**：展示必填项缺失的真实启动失败消息（含键名与原值）。
4. **依赖缺失态**：展示「未引入 sms4j」时的真实可读异常（含依赖坐标与引入提示）。
5. **回执接收**：模拟厂商回调 POST → 展示回执内容（状态 / 流水号 / 时间）；验签失败展示拒绝结果。
6. **空态**：首次进入、未触发操作时列表显示占位文案，不残留上次数据。

- **离线可跑**：页面零外网请求；启动后浏览器访问 `http://localhost:18180/` 可完成一轮「发送 → 切换通道 → 模拟回执」闭环。

---

## 14. 验收标准（AC）映射

| # | 判定条件 | 验证通道 | 对应 P0 |
| --- | --- | --- | --- |
| AC-01 | 配置阿里云通道 → `SmsKit.use()` / `@Inject` 取实例 → 模板化发送返回 `SmsResult`（含通道、流水号、描述）；失败抛可读 `SmsException`（mock，不真实发） | `SendContractTest` + §7.6 mock 注入点 | R-01 |
| AC-02 | 两通道各取独立实例分别发送；仅改 `sms.default-channel` 默认通道切换、业务代码不变 | `SendContractTest` | R-02 |
| AC-03 | 换厂商只改 `sms.*` 配置，业务发送代码零改动仍成功 | `SendContractTest`（换通道配置 + mock 厂商响应） | R-01 |
| AC-04 | start 后可用；stop 后发送抛「插件未启动或已停止」；start×2 / stop×2 幂等 | `PluginLifecycleTest` + §7.2 | R-03 |
| AC-05 | 配置非法启动即失败、消息含键名与原值；失败不改动注册表、合法重装配可用 | `ConfigValidationTest` + `PluginLifecycleTest` | R-03 |
| AC-06 | 缺 sms4j 时启动抛可读 `SmsException`（含坐标），无裸 `NoClassDefFoundError` | `DependencyMissingTest` + 门禁 6 | R-04 |
| AC-07 | 回调验签通过 → 监听器收到解析回执（状态/流水号）；验签失败不交付、返回约定错误响应 | `ReceiptTest` + §8 | R-05 |
| AC-08 | 参数/厂商/网络/状态/解析错误收敛 `SmsException`、保留 cause、消息可读且不含第三方类型名 | `ExceptionContractTest` + 门禁 7 | R-06 |
| AC-09 | 根包/`spi` 零第三方、零框架；`org.dromara.sms4j.*` import 仅 `internal.sms4j` | 门禁 1、2 + `PublicApiContractTest` 签名反射 | Q-01 |
| AC-10 | 根包公共类型精确 4（`SmsClient`/`SmsKit`/`SmsResult`/`SmsException`），`spi` 精确 3（`SmsReceiptListener`/`SmsReceipt`/`SmsIo`） | 门禁 5 + `PublicApiContractTest` | Q-01 |
| AC-11 | `cn.aifei.*` 仅 `aifei` 包；`java.sql.*` / `io.undertow.*` 全模块禁止 | 门禁 2、3 | Q-01/Q-07 |
| AC-12 | 主 JAR 全 class major 52；源码无 Java 8 之后语法/API | 门禁 8 + `javap` 抽查 | Q-02 |
| AC-13 | 除 aifei(provided) 外 sms4j optional、无其它第三方编译/运行依赖、无日志绑定、无 starter | 门禁 4、9 + `dependency:tree` | Q-03 |
| AC-14 | 模块目录 `mvn clean verify` 0 failure / 0 error | 构建日志 | Q-04 |
| AC-15 | 文档四件套齐备 + 根 README 补条目 | 文件检查 | Q-05 |
| AC-16 | demo 端口 18180 可启动、六场景可见、零外网 host | 门禁 10（库测试）+ demo 启动实测 | Q-06 |

> **P0 覆盖核对**：R-01~R-06 + Q-01~Q-08 全部映射到 AC-01~AC-16 与 §9 门禁，无遗漏。Q-08（线程安全）在 §5.1 / §7.3 / §11 以契约 + 实现约定覆盖，并由 `SendContractTest` 并发用例验证。

---

## 极简设计取舍

- 薄门面：公共面固定根包 4 + `spi` 3 类型、共 21 个公共成员；发送全部经 sms4j `SmsFactory` / `SmsBlend`，不自实现协议、不提供多套 Provider 抽象。
- 一个发送动作：只保留「模板化发送」，不提供内容直发、批量、异步、重试与线程池；`SmsResult` 不带 `success`（失败即异常），`SmsReceipt` 不带原始报文。
- 配置 7 键收敛：模板 ID 由调用入参给出、sms4j 透传参数一律不进配置、验签复用 `secret-key`；未知 `sms.<name>.*` 键启动即失败，不静默忽略。
- 取用入口统一为 `use()` / `use(name)`，不保留 `defaultClient()` 与 `send(...)` 静态重载。
- 注册表单快照：一次安装、一次清空，装配状态与数据同时生效；注入用稳定代理内联在注册表内，避免为代理单设一层；装配生效点是 `install`，失败不改动注册表。
- 规则单点：配置解析、错误消息、厂商映射（含回执字段）、回执验签各一处实现；`Sms4jClient` 自带结果映射，不再单设映射类。
- 内核 `sms4j-core` 保持 `optional`，缺失时 `start()` 以可读 `SmsException` fail-fast；零存储、零日志绑定、零线程池。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
