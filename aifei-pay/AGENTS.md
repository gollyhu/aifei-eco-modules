# aifei-pay 开发约束

`aifei-pay` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、依赖、门禁）、`docs/testing.md`。

## 专属硬约束

- **依赖**：除 `docs/design.md` §2.1 登记表外不得新增直接依赖（含测试期 mock 框架）；`cn.aifei:aifei` 为 `provided`，其余内核 / SDK / 渠道构件为 `optional` 且版本锁定（V3 SDK `3.1.89.ALL`、V2 SDK `4.40.1067.ALL`、fastjson `2.0.66`、okhttp `4.12.0`、dom4j `2.1.5`、bcprov-jdk18on `1.86`、stripe-java `34.1.0`、七个渠道构件 `3.0.0`）。不得移除两代支付宝 SDK 上的 exclusion；`jackson-databind-nullable` 排除基于引用 0 次，升级 SDK 须重跑验证；不得再显式引入 `bcprov-jdk15on`。
- **零 DB / 零日志绑定**：全模块禁 `import java.sql.`；pom 直接依赖禁日志门面与绑定；模块日志走 `cn.aifei.log.Log`，方法内 `Log.get(本类.class)`（禁 `static` 字段），只出现在 `internal.PayErrors` 与 `internal.AliPayV3Verifier` 两处。
- **禁进程级可变全局状态**：不得 `Configuration.setDefaultApiClient` / `getDefaultApiClient`、任意 `*ApiConfigKit`、`AccessTokenKit.get`、`Security.addProvider`、`System.setProperty` / `System.getProperties().put`、`ThreadLocal`。
- **零联网 / 零容器产物**：`src/test/java` 零 `http://` / `https://` 字面量；`src/main/java` 的 `https://` 只允许出现在 `PayKit.java` 的 `GATEWAY_SANDBOX` / `GATEWAY_PRODUCTION`；不产出容器构建 / 编排产物，主源码无 `main`。
- **公共面收敛**：根包 `cn.hg.aifei.pay` 固定 4 类型（`PayClient` / `PayKit` / `PayNotifyKit` / `PayException`），`model` 固定 4 类型（`PayOrderResult` / `PayQueryResult` / `PayRefundResult` / `PayNotifyRequest`），`spi` 固定 2 类型（`PayNotify` / `PayNotifyListener`）；零第三方类型、零框架类型；公共签名只用 `String` / `long` / `boolean` / `Map<String,String>` / `Throwable` / 本模块类型，不出现 `JSONObject`、内核 `Response` / `Model`、`java.util.function.*`；禁 `extends com.ijpay.*` / `extends com.alipay.*`；公共面不得出现内部行话。`internal` / `aifei` 为非承诺 API。
- **多渠道纪律**：通道由 `pay.<name>.type` 与 `PayTypes` 白名单定义，未登记 type 启动失败，已登记未实装报「适配器未落地」；`PayNotifyKit` 与 `PayHandler` 共用同一验签核心；本模块 `wxpay` 与 `aifei-weixin` 并存，源码零 `cn.aifei.weixin` 引用；不得新增 `AliPay*` 兼容类型。
- **命名语义**：`PayKit` / `PayNotifyKit` 是有状态门面（依赖插件 `start()` 装配，未装配 / 已停止即失败）；不提供 `AliPayUtil`。

## 门禁（`ArchitectureBoundaryTest` + `PayDepsBytecodeTest`，不得放宽）

| # | 断言要点 |
| --- | --- |
| G-01 | 根包 4 / `model` 4 / `spi` 2 类型集合精确相等且均 `public`；嵌套枚举为 public |
| G-02 | 根包与 `model` 不得 import 或继承 `com.ijpay.*` / `com.alipay.*` / `com.alibaba.fastjson*` / `cn.aifei.*` |
| G-03 | 全模块无 `import java.sql.`、无 `cn.aifei.weixin` 引用、无 `IJPay-Servlet-` 构件 |
| G-04 | `cn.aifei.*` 只在 `aifei/` 与登记两文件（`internal/PayErrors`、`internal/AliPayV3Verifier`）；第三方类型只在登记的 `internal` 文件 |
| G-05 | 全部 class major == 52；无 Java 8 后语法 / API（基线见根 `AGENTS.md`）；无继承 IJPay / 支付宝类型 |
| G-06 | pom 直接依赖集合精确等于 18 项（scope 亦精确）；六个 exclusion 精确存在；无日志绑定直接依赖 |
| A-01~A-04 | 无容器产物；文档无禁用词根；无全局可变状态；测试源码零 URL、主源码 `https://` 仅在 `PayKit` 两常量 |

门禁必须在 `aifei-pay/` 根目录执行。`PayDepsBytecodeTest`：classpath 每个 JAR 的 `.class`（跳过 `module-info.class` 与 `META-INF/versions/**`）major ≤ 52；不存在 `dom4j:dom4j` 与 `bcprov-jdk15on`，存在 `org.dom4j:dom4j:2.1.5` 与 `bcprov-jdk18on:1.86`。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 配置键名 / 默认值 / 解析 / 校验 / 非法消息 | `internal.PayConfig` |
| 敏感值脱敏规则 | `internal.PayMask` |
| 异常构造与消息格式 | `internal.PayErrors` |
| 可选依赖探测（`Class.forName`） | `internal.PayDeps` |
| 运行期实例持有与未装配消息 | `internal.PayChannelManager` |
| 分 ↔ 元换算、金额正数校验 | `internal.PayAmounts` |
| 交易文本必填与长度上限校验 | `internal.PayTexts` |
| 凭据文本读取（`@file:` / 内联 PEM） | `internal.PayResource` |
| 证书序列号计算与公钥提取 | `internal.PayVerifyKey` |
| 验签凭据选择（V3 / V2 共用） | `internal.PayVerifyKeys` |
| `ApiClient` / `GenericExecuteApi` 构建与缓存 | `internal.AliPayV3Clients` |
| 内核调用（IJPay / SDK 出现点） | `internal.AliPayV3PayKernel` |
| 内核响应 → 公共值对象转换 | `internal.PayResults` |
| urlencoded 解析与 `Map` 防御性拷贝 | `internal.PayForms` |
| 验签 | `internal.AliPayV3Verifier`（V3）、`internal.AliPayV2Verifier`（V2） |
| 回调应答文本 | `internal.channels.ChannelAcks` |
| 装配顺序与容器注册 | `aifei.PayPlugin` |

## 行为契约红线

- **金额单位非对称**：入参 `long ...Fen`（必须 `> 0`），出参内核原样元字符串；换算唯一点 `PayAmounts.fenToYuan`，禁 `double` / `float`。
- **多商户**：`merchantId` 为每个交易方法的第一参数；`null` / 空白回退 `pay.<name>.default-merchant-id`；通道未配置抛 `PayException`；不用 `ThreadLocal`。
- **H5 / PC 下单必须走 `new GenericExecuteApi(apiClient).pageExecute(...)`**，不得用 `AliPayApi.tradeWapPay` / `tradePagePay`（共享进程级默认 ApiClient）。
- **载荷类型**：`pay.page-http-method=POST`（默认）→ `FORM`；`GET` → `URL`；扫码恒 `QRCODE`。
- **验签不改入参**：先 `PayForms.copy`；不写缓存；`sign_type` 仅 `RSA2`、`charset` 仅 `UTF-8`。
- **证书验签**：不得把证书 PEM 文本传给 `AlipaySignature.getCertSN(path)` / `getAlipayPublicKey(path)`；内容形态直接调 `AntCertificationUtil.getCertSN/getCertPublicKey` 再 `rsaCheckV1(params, publicKey, "UTF-8", "RSA2")`；不得使用已废弃的 `rsaCertCheckV1` / `rsaCertCheckV2`。证书模式装配期要求 BouncyCastle（`PayDeps.requireBouncyCastle()`）。
- **异常分类**：调用方参数写错 → `IllegalArgumentException`；配置非法 / 未装配 / 依赖缺失 / 内核失败 / 验签失败 → `PayException`（受检异常不得外泄）；`code()` 透出内核错误码，`cause` 保留但不进入消息。
- **脱敏**：凭据类键的值在任何消息与日志中一律 `***`；未知键默认 `***`；拼接配置值到消息只允许经 `PayMask` + `PayErrors`。
- **查单不存在**：抛 `PayException` 且 `code() = ACQ.TRADE_NOT_EXIST`。
- **退款幂等**：`outRequestNo` 原样透传，模块不去重。
- **装配幂等**：重复 `start()` / `stop()` 无副作用；配置非法不留半装配；`PayKit.defaultClient()` 与 `@Inject PayClient` 同对象。

## 测试纪律

- 单测零联网、零第三方 mock 框架；内核替身 `internal/PayKernelStub.java`（同包）。验签用 JDK `Signature` 现场签名。
- 测试凭据运行期生成，禁止入库：`src/test/resources/` 不得出现私钥、证书或二进制夹具；自签证书由 `support/PayTestCrypto` 进程内生成。日志静默用 `support/NoOpLogFactory.java`。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [公共 API 逐字签名（门禁 G-01 / G-0…](docs/design.md#6-公共-api-逐字签名门禁-g-01--g-02-判定依据)、[架构门禁（ArchitectureBoundary…](docs/design.md#8-架构门禁architectureboundarytest10-例)、[依赖与 Java 8 基线](docs/design.md#2-依赖与-java-8-基线) |
| 改配置、装配或生命周期 | [配置模型](docs/design.md#5-配置模型)、[装配（PayPlugin#start）](docs/design.md#71-装配paypluginstart) |
| 改行为契约、异常语义或核心流程 | [调用流程](docs/design.md#7-调用流程) |
| 改唯一定义点或跨文件规则 | [包结构与唯一定义点](docs/design.md#3-包结构与唯一定义点) |
| 改测试、用例或验证命令 | [本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [支付宝通道接入细节（通道化配置见 §1.1）](README.md#2-支付宝通道接入细节通道化配置见-11)、[全局配置键](README.md#3-全局配置键)、[最小接入](README.md#11-最小接入) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-pay/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn test -Dtest=PayDepsBytecodeTest`；`mvn test -Dtest=PayConfigTest`（单用例）；`mvn dependency:tree`。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面固定根包 4 + `model` 4 + `spi` 2 类型（+ 非承诺接入层）；不得新增公共类型、方法、配置键或渠道幽灵实现；新增渠道先过设计决策。
- 金额单位「分」、`merchantId` 首参、`PayException` 错误口径、回调验签双模式语义不得擅改；渠道差异只在 `internal` 处理。
- 支付内核保持 `optional`；不得新增必选第三方或日志绑定；保持零 DB、零存储、不做幂等状态机。
- 禁止进程级全局改写；规则保持唯一定义点。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
