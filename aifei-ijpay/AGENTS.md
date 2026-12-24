# aifei-ijpay 开发约束

本文件面向开发代理与贡献者：改本模块代码前必须遵守的硬约束、公共面白名单、包边界与门禁、唯一定义点清单、行为契约要点与验证命令。

三份文档分工：`README.md` 面向使用者（安装、用法、配置）；`docs/design.md` 面向设计者与实现者（契约、决策、验收，是**设计事实来源**）；`docs/prd.md` 是需求事实来源；本文件面向开发代理与贡献者；`docs/testing.md` 面向测试维护者。

## 开发前提

- **改代码前必读 `docs/design.md`**（尤其 §3 公共 API 逐字签名、§4 公共面白名单、§5 包结构与唯一定义点、§6 配置模型、§7 依赖与探测、§9 门禁）。
- **需求与设计冲突时，先改设计决策再改代码**；设计决策变更须回写 `docs/design.md` 对应章节。
- 未经设计决策，不得自行确定契约类行为（异常类型与消息、回调事件字段、配置键名、验签凭据选取规则、依赖坐标等），也不得新增或扩大公共 API 面。

## 硬性约束

### 技术基线

- **Java 8 双约束（语法 + API）**：`source`/`target` = `1.8`；主 JAR 内全部 class major = **52**（含嵌套类型，无豁免）。禁 `var` / `record` / `switch` 表达式 / text block（`"""`）/ `sealed` / pattern matching；禁 `List.of` / `Map.of` / `Set.of` 等 Java 9+ 集合工厂与其它 Java 8 后 API。
- 源码 **UTF-8**；缩进 4 空格；注释一律**简体中文**（保留英文原文的只有 javadoc 标签名、代码标识符、配置键名与异常消息）；原创文件写统一版权头，既有版权块不得改写。
- **零 DB**：全模块禁 `import java.sql.`，不依赖 `aifei-db`。
- **零日志绑定**：pom 直接依赖禁 `slf4j*` / `logback*` / `log4j*` / `commons-logging` / `tinylog`。模块自身记录走 `cn.aifei.log.Log`，且只出现在 `internal/IjpayLog.java` 一个文件。
- **禁进程级可变全局状态**：不得调用 `Configuration.setDefaultApiClient` / `Configuration.getDefaultApiClient`，不得使用任何 `*ApiConfigKit`，不得 `Security.addProvider`，不得 `System.setProperty` / `System.getProperties().put`，不得使用 `ThreadLocal`。**唯一登记例外**：`internal/channels/PaypalChannel.java` 允许调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`（装配期注册与 `stop()` 注销），且不得使用其线程绑定形态。
- **不产出任何容器化产物**：不得新增容器构建文件、编排清单或 `helm/` / `charts/` 目录；`src/main/java` 不得出现 `public static void main(String[]`。
- **零联网纪律**：`src/test/java` 内不得出现任何 `http://` / `https://` 字面量；单测只允许手工桩与本地密码学运算。`src/main/java` 的 `https://` 字面量**只允许**出现在 `internal/IjpayGateways.java` 的支付宝官方网关常量。

### 公共面收敛与白名单（不得放宽）

- 根包 `cn.hg.aifei.ijpay` **精确 4 个公共类型**：`IjpayException` / `IjpayClient` / `IjpayKit` / `IjpayNotifyKit`。
- `cn.hg.aifei.ijpay.client` **精确 9 个通道客户端接口**：`Alipay3Client` / `Alipay2Client` / `StripeClient` / `QqClient` / `JdpayClient` / `UnionpayClient` / `FuiyouClient` / `XpayClient` / `PaypalClient`；`spi` 包精确 2 个类型：`IjpayNotify`（嵌套 `Type`）/ `IjpayNotifyListener`。
- 公共面（根包 + `client` + `spi`）第三方类型集合**精确等于**设计登记白名单的 24 项（逐项见 `docs/design.md` §4.1）：集合相等断言，不得前缀放行、不得增删；`cn.aifei.*` 与 `java.util.function.*` 在公共面为零；禁止 `extends com.*` / `implements com.*`。
- 公共面**方法签名**不得出现 `internal.*` 类型；仅根包门面文件 `IjpayKit.java` / `IjpayNotifyKit.java` 允许 import `cn.hg.aifei.ijpay.internal.*` 做门面转发，其余公共面文件（`IjpayException` / `IjpayClient` / `client/*` / `spi/*`）零 internal 引用。
- 交易入参 / 返回值 / 异常即 IJPay 契约：**不建** `*OrderResult` / `*QueryResult` / `*RefundResult` 值对象，不做结果字段映射，不做金额单位换算，不重命名请求字段；模块自判失败抛 `IjpayException`，IJPay / 渠道 SDK 的原生异常与原生错误响应**原样透传**。
- `aifei` 包（`IjpayPlugin` / `IjpayHandler` / `IjpayIo`）为**非承诺接入层**；`internal`（含 `internal.channels`）为内部实现，消费方不得引用。
- 本模块与 `aifei-pay` / `aifei-weixin` 零代码依赖：不得 import `cn.aifei.pay` / `cn.aifei.weixin`，不得修改 `aifei-pay`。

### 依赖纪律

| 构件 | scope | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei` | `provided` | 消费方自带，不向下游传递 |
| `com.github.javen205:IJPay-AliPay-V3` | `optional` | 支付宝 V3 内核（`alipay3`） |
| `com.github.javen205:IJPay-AliPay` | `optional` | 支付宝 V2 内核（`alipay2`） |
| `com.alipay.sdk:alipay-sdk-java-v3` | `optional` | 显式声明以**锁定版本** `3.1.89.ALL` |
| `com.alipay.sdk:alipay-sdk-java` | `optional` | 显式声明以**锁定版本** `4.40.1067.ALL` |
| `com.alibaba:fastjson` | `optional` | Stripe / PayPal 回调 JSON 读取（唯一出现点 `internal/IjpayJson.java`） |
| `com.squareup.okhttp3:okhttp` | `optional` | 支付宝 V2 运行期依赖，锁定 `4.12.0` |
| `org.dom4j:dom4j` | `optional` | 锁定 `2.1.5`（2.2.0 起字节码 55） |
| `org.bouncycastle:bcprov-jdk18on` | `optional` | 锁定 `1.86`；证书模式运行期必需 |
| `com.github.javen205:IJPay-QQ` / `IJPay-JDPay` / `IJPay-UnionPay` / `IJPay-PayPal` / `IJPay-Stripe` / `IJPay-FuiYou` / `IJPay-XPay` | `optional` | 七渠道，版本统一 `3.0.0`，按 `pay.<name>.type` 选择 |
| `com.stripe:stripe-java` | `optional` | 锁定 `34.1.0`，Stripe 渠道显式客户端 |
| `junit:junit` | `test` | — |

- **除上表外不得新增直接依赖**（含测试期 mock 框架）。需要替身时用 `internal/channels` 的包级可见委托接口手工桩。
- **不得移除两代支付宝 SDK 上的 exclusion**：V3 的 `dom4j:dom4j` / `org.bouncycastle:bcprov-jdk15on` / `org.openapitools:jackson-databind-nullable`，V2 的 `dom4j:dom4j` / `org.bouncycastle:bcprov-jdk15on` / `com.alibaba:fastjson` / `com.squareup.okhttp3:okhttp` / `com.squareup.okio:okio`。`jackson-databind-nullable` 的排除基于「该 SDK 版本被引用 0 次」的结论；**升级 SDK 版本时必须重跑该验证**。
- **不得再显式引入 `bcprov-jdk15on`**（会与 `bcprov-jdk18on` 同名类冲突）。

## 包边界与门禁

`ArchitectureBoundaryTest`（10 例）扫描 `src/main/java`（`a04OfflineOnly` 另扫 `src/test/java`）全部 `.java`，扫描前剥离注释：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| **G-01** | `g01PublicSurfaceExact` | 根包直接子文件集合精确等于 4 个公共类型；`client/` 9 个客户端接口（含 `PaypalClient`）、`spi/` 2 个类型精确相等；全部 `public`；`IjpayNotify$Type` 为 public 嵌套枚举；公共面方法签名不含 `internal.*` 类型；仅 `IjpayKit.java` / `IjpayNotifyKit.java` 允许 import `internal.*` |
| **G-02** | `g02PublicSurfaceThirdPartyWhitelist` | 根包 / `client` / `spi` 的第三方类型集合精确等于登记白名单 24 项；`cn.aifei.*` 与 `java.util.function.*` 为零；无 `extends com.*` / `implements com.*` |
| **G-03** | `g03NoSqlNoWeixinNoPayNoWxpay` | 零 `import java.sql.`；零 `cn.aifei.weixin` / `cn.aifei.pay` 引用；零 `IJPay-Servlet-` 与 `IJPay-WxPay` 构件引用 |
| **G-04** | `g04LayerBoundary` | `cn.aifei.*` 仅在 `aifei/` 与例外表 `{internal/IjpayLog.java → cn.aifei.log.}`；第三方类型只在登记的内部文件（`com.alipay.v3.*`→`channels/Alipay3Channel.java`；`com.alipay.api.*`→`channels/Alipay2Channel.java`；`com.stripe.*`/`com.ijpay.stripe.*`→`StripeChannel`；`com.ijpay.alipay.*`→`Alipay3Channel`/`Alipay2Channel`；`com.ijpay.qqpay.*`→`QqChannel`；`com.ijpay.jdpay.*`→`JdpayChannel`；`com.ijpay.unionpay.*`→`UnionpayChannel`；`com.ijpay.fuiyou.*`→`FuiyouChannel`；`com.ijpay.xpay.*`→`XpayChannel`；`com.ijpay.paypal.*`→仅 `channels/PaypalChannel.java`；`com.ijpay.core.*`→`XpayChannel`/`QqChannel`/`UnionpayChannel`/`FuiyouChannel`/`PaypalChannel`；`com.alibaba.fastjson.*`→`internal/IjpayJson.java`；`cn.aifei.log.*`→`internal/IjpayLog.java`）；`internal.*` 仅 `aifei/`、`internal/` 与根包门面 `IjpayKit.java` / `IjpayNotifyKit.java` 可引用 |
| **G-05** | `g05Java8AndBytecode` | `target/classes` 全部 class major == 52；源码无 Java 8 后语法与集合工厂；无 `extends com.ijpay.` / `extends com.alipay.` / `extends com.stripe.` |
| **G-06** | `g06DependencyDiscipline` | pom 直接依赖集合精确等于 18 项（scope 亦精确）；无日志门面/绑定坐标；6 个 exclusion 坐标精确存在 |
| **G-07** | `g07NoResultValueObjectsNoMappingNoConversion` | 主源码无交易结果值对象族、无 `BigDecimal` / `Long.parseLong` / `Double.parseDouble` / `doubleValue` / `fenToYuan` / `yuanToFen`；`internal/channels` 内无 `put(` / `putIfAbsent(` / `.remove(`；无 `xmlToMap` / `parseObj` 响应归一与结果映射方法名 |
| **G-08** | `g08PublicSignatureTypes` | 公共类型所有 `public` 方法的参数 / 返回 / `throws` 类型集合 ⊆ {24 项白名单} ∪ {`String`、`boolean`、`int`、`Map`、`Set`、`Class`、`Type`/`IjpayNotify` 等模块公共类型}；无裸 `Object` 返回值、`JSONObject`、`okhttp3.*`、`internal.*` |
| **A-01** | `a01NoContainerArtifacts` | 无容器化构建/编排产物；`src/main/java` 无 `public static void main(String[]` |
| **A-02** | `a02NoForbiddenDocWord` | `README.md` / `AGENTS.md` / `docs/**/*.md` 不含项目禁用词根 |
| **A-03** | `a03NoGlobalMutableState` | 唯一登记例外：仅 `internal/channels/PaypalChannel.java` 调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`；其余主源码无任何 `*ApiConfigKit` 调用、`ThreadLocal`、`Configuration.setDefaultApiClient` / `getDefaultApiClient`、`Security.addProvider`、`System.setProperty`、`System.getProperties().put`、`Stripe.apiKey`；`PaypalChannel` 不得出现线程绑定调用 |
| **A-04** | `a04OfflineOnly` | `src/test/java` 零 `http://` / `https://` 字面量；`src/main/java` 的 `https://` 只在 `internal/IjpayGateways.java` |

门禁**不得为兼容错误用法而放宽或绕过**；扫描依赖相对路径 `src/main/java`，**必须在 `aifei-ijpay/` 根目录执行**（`surefire` 的 `workingDirectory` 已固定为 `${project.basedir}`）。

`IjpayDepsBytecodeTest` 承载依赖侧断言：classpath 中每个 JAR 的 `.class`（跳过 `module-info.class` 与 `META-INF/versions/**`）major ≤ 52；classpath 不存在 `dom4j:dom4j` 与 `bcprov-jdk15on`，存在 `org.dom4j:dom4j:2.1.5`、`bcprov-jdk18on:1.86`、`stripe-java:34.1.0`、IJPay 各构件 `3.0.0`。

## 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 通道类型白名单（10 项）、合法值串联、type→公共接口绑定 | `internal.IjpayTypes` |
| 全局配置键名 / 默认值 / 解析 / 校验 | `internal.IjpayConfig` |
| 单通道配置快照与 `pay.<name>.*` 收拢（含 `@file:` 展开）、非支付宝通道必填键 | `internal.IjpayChannelConfig` + `internal.IjpayChannelConfigLoader` |
| 支付宝通道键解析校验与候选验签凭据选择 | `internal.AlipayChannelConfig` |
| 证书序列号计算与公钥提取（纯 JDK） | `internal.AlipayVerifyKey` |
| 异常构造与消息模板 | `internal.IjpayErrors` |
| 敏感值脱敏与凭据键判定 | `internal.IjpayMask` |
| 凭据文本读取（`@file:` / 内联 PEM / 拒绝 `classpath:`） | `internal.IjpayResource` |
| 表单 / XML 报文体解析、`Map` 防御性拷贝、请求头大小写不敏感取值 | `internal.IjpayForms` |
| 统一回调事件字段读取（标准键 → `IjpayNotify`） | `internal/IjpayForms` 同文件的 `IjpayNotifies` |
| JSON 回调报文读取、扁平化与标准键写入（唯一 fastjson 出现点） | `internal.IjpayJson` |
| 支付宝官方网关常量（唯一 `https://` 出现点） | `internal.IjpayGateways` |
| 回调应答文本（按 type） | `internal.IjpayAcks` |
| `cn.aifei.log.Log` 出现点（唯一文件） | `internal.IjpayLog` |
| 可选依赖探测（唯一 `Class.forName` 点） | `internal.IjpayDeps` |
| 运行期注册表、默认通道、装配状态与取用校验 | `internal.IjpayChannelManager` |
| 验签与参数表契约（内部接口） | `internal.IjpayVerifier` |
| 内核调用与验签调用（每 type 一个文件） | `internal.channels.*Channel` |
| `PayPalApiConfigKit` 登记 / 注销（唯一登记例外） | `internal.channels.PaypalChannel` |
| 装配顺序与容器注册 | `aifei.IjpayPlugin` |
| 回调路径前缀与状态码（`/ijpay/notify/`、`200` / `400`） | `aifei.IjpayHandler` |

## 行为契约要点速查

- **取用校验顺序**：未装配 / 已停止 → `支付模块未装配或已停止`；通道名不存在 → `支付通道不存在：<name>`；`wxpay` → `支付通道适配器未落地：<name>（type=wxpay）`；`clientType == null` → `支付入参不能为 null：clientType`；接口不匹配 → `支付通道类型不匹配：<name>（type=<type>），期望 <接口全限定名>`。同一通道多次取用返回同一实例；`defaultClient` 与容器内 `@Inject IjpayClient` 为同一对象。
- **`wxpay` 占位**：可装配、出现在 `channels()`；取用（任意客户端接口）与 `IjpayNotifyKit.verify/verifyAndParse` 均抛 `支付通道适配器未落地：<name>（type=wxpay）`。
- **`paypal` 交易与注册**：`PaypalChannel` 装配期构造 `PayPalApiConfig`（`clientId=default-merchant-id`、`secret`、`sandbox→setSandBox(true)`）并调用 `PayPalApiConfigKit.putApiConfig`；`stop()` 经其 `unregister()` 调 `removeApiConfig(clientId)`；交易调用 `PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)` 透传。不得使用 `setThreadLocalApiConfig` / `setThreadLocalClientId`。
- **验签不改入参、不写缓存**：表单渠道先 `IjpayForms#parse(body)`，验签前经 `IjpayForms#copy` 防御性拷贝（上游 `getSignCheckContentV1` 会原地删 `sign` / `sign_type`）；同一入参 N 次调用结果恒等。
- **支付宝验签**：`verify.<n>` 轮换任一通过即通过；报文带 `alipay_cert_sn` 时只匹配序列号相等的 `cert` 凭据（无匹配即失败）；未带序列号时仅当只有一张 `cert` 凭据可用它，多张不猜测；`key` 类凭据始终可用；单组凭据校验异常只淘汰该组。
- **证书口径**：`AlipayVerifyKey` 用纯 JDK 解析 X.509 证书：序列号 = `MD5(issuerX500Principal.getName() + serialNumber)` 补足 32 位小写 hex；公钥 = `Base64(cert.getPublicKey().getEncoded())`。`verify.<n>.cert-sn` 显式配置时须与计算值一致，否则启动失败并指键。
- **证书模式依赖**：`sign-mode=cert` 或存在 `cert` 类型验签凭据时，装配期调用 `IjpayDeps.requireBouncyCastle()`（SDK 的证书解析强依赖 BC provider）。
- **回调事件**：`IjpayNotify` 字段缺失归一为空串，`params()` 不可变；`type` 判定：`stripe` 看事件 `type` 是否以 `refund.` 开头、`paypal` 看 `event_type` 是否含 `REFUND`、其余渠道 `refund_fee` 键存在或 `out_request_no` 非空为 `REFUND`。
- **`IjpayNotifyKit.verify`**：通过 `true`；签名缺失 / 类型不支持 / 凭据不匹配 / 校验失败 `false`（失败路径经 `IjpayLog` warn 一次，不含报文与凭据）；未知通道 / 未装配 / 已停止 / `wxpay` / `body == null` 抛 `IjpayException`；空白 `body` 按验签失败处理。
- **`IjpayHandler`**：路径 `/ijpay/notify/<通道名>`；成功 `reply(200, IjpayAcks.ack(type, true))`；验签失败 / 路径非法 / 监听器抛 `IjpayException` → `reply(400, IjpayAcks.ack(type, false))`，不向容器外抛；失败时监听器调用 0 次。
- **启动失败不留半装配态**：`IjpayPlugin#start` 捕获 `RuntimeException | Error` 后注销已注册的 PayPal 配置并 `IjpayChannelManager.clear()` 再重抛；`start()` / `stop()` 幂等；`stop()` 先注销 PayPal 配置再清注册表。

## 测试可注入性策略

- 每个 `internal/channels/*Channel` 内嵌一个**包级可见**的委托接口（如 `Alipay3Channel.Api` / `Alipay2Channel.Api` / `StripeChannel.Api` / `QqChannel.Api` / `JdpayChannel.Api` / `UnionpayChannel.Api` / `FuiyouChannel.Api` / `XpayChannel.Api` / `PaypalChannel.Api`），封装该通道对 IJPay / 渠道 SDK 的交易调用；默认 `public XxxChannel(String channelName, XxxConfig config)` 构造创建真实委托（`new RealApi(...)`）。
- 另提供**包级构造重载**接受委托实例（`Alipay3Channel(String, AlipayChannelConfig, Api)`、`Alipay2Channel(String, AlipayChannelConfig, AlipayClient, Api)`、其余 `XxxChannel(String, IjpayChannelConfig, Api)`），供同包测试（`src/test/java/cn/hg/aifei/ijpay/internal/channels/`）注入手工桩而不联网；委托接口与重载构造不得进入公共面。
- 验签不走桩：`AlipaySignature.rsaCheckV1`、`WxPayKit.verifyNotify`、`FuiYouPayCore.verifyNotify`、`VerifySignatureUtl.decryptMerchant`、`StripeClient#constructEvent`、JDK `Signature("SHA256withRSA")` 均为本地密码学运算，测试现场生成密钥 / 证书即可离线覆盖。
- `PaypalChannel` 真实调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig`（内存注册表，离线可测）；`PaypalChannel#unregister()` 供测试与 `IjpayPlugin#stop()` 注销。

## 注释规范

- **语言**：一律简体中文；保留英文原文的只有 javadoc 标签名、代码标识符、配置键名、异常消息。
- **javadoc**：公共类型与公共成员**必须**书写并写全 `@param` / `@return` / `@throws`；`internal` / `aifei` 成员在非自明处书写。公共面不得出现内部行话。
- **只写最终事实**：禁止引用设计文档章节号、内部追踪编号、角色署名与过程留痕；不复述下一行代码、不写行尾注释、不留被注释掉的死代码 / TODO。

## 验证

**命令在 `aifei-ijpay/` 根目录执行**（门禁依赖相对路径 `src/main/java`）：

```bash
mvn -o clean verify                                  # 必须 0 failure / 0 error
mvn -o -q compile                                    # 仅编译主源码
mvn -o test -Dtest=ArchitectureBoundaryTest          # 仅跑架构门禁（10 例）
mvn -o test -Dtest=PassthroughGateTest               # 透传与公共签名门禁（2 例）
mvn -o test -Dtest=IjpayDepsBytecodeTest             # 依赖字节码与坐标断言
mvn -o dependency:tree                               # 断言：scope 与 exclusion 与 docs/design.md §7 一致
javap -verbose target/classes/cn/hg/aifei/ijpay/IjpayKit.class | grep major   # 断言 52
```

## 文档同步要求

- 涉及**公共行为**的改动，必须同步 `docs/design.md`（契约）与 `README.md`（用法 / 配置），并更新 `docs/testing.md`。
- 术语与 `docs/design.md` 统一：通道客户端 `XxxClient` / 门面 `IjpayKit` / 验签门面 `IjpayNotifyKit` / 统一异常 `IjpayException` / 回调事件 `IjpayNotify` / 通道类型 type / 通道名 name。

## 极简约束

- 公共面固定为根包 4 + `client` 9 + `spi` 2 类型（+ 非承诺接入层 3 类型）；不得新增公共类型、方法、配置键或渠道幽灵实现，新增渠道先过设计决策。
- **不得**引入交易结果值对象、结果映射层、金额换算与交易参数校验、响应归一工具、幂等去重 / 状态机 / 落库；交易入参与返回值即 IJPay 原生模型，原生异常与原生错误响应原样透传。
- 配置只留模块真正消费的键：全局 5 键 + 通道通用 2 键 + 分类型键；不做未消费键的「占位配置」。
- 支付内核依赖保持 `optional`（`cn.aifei:aifei` 为 `provided`）；不得新增必选第三方或日志绑定；保持零 DB、零容器产物。
- 进程级全局状态仅 `paypal` 通道在 `PaypalChannel` 的 `PayPalApiConfigKit` 登记例外，且禁线程绑定；其余通道与文件零进程级全局配置。
- 规则保持唯一定义点；交付前按 [`../docs/极简设计准则.md`](../docs/极简设计准则.md) 第四章对照 diff 复核并同步文档。
