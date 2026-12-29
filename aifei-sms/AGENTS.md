# aifei-sms 开发约束

`aifei-sms` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`、`docs/prd.md`、`docs/testing.md`。

## 专属硬约束

- **技术路线**：基于 `org.dromara.sms4j:sms4j-core:3.3.6` 二次封装（`optional`，消费方显式引入；`cn.aifei:aifei` 为 `provided`）；发送一律经 `SmsFactory` / `SmsBlend`，**不得自研等价顶替**；禁 starter / solon；缺失时 `start()` 抛可读 `SmsException`，不裸抛 `NoClassDefFoundError`。
- **公共面**：根包 `cn.hg.aifei.sms` 精确 4 个公共类型（`SmsClient` / `SmsKit` / `SmsResult` / `SmsException`）；`spi` 包精确 3 个（`SmsIo` / `SmsReceipt` / `SmsReceiptListener`）；文件名集合精确相等，公共成员共 21 个。`org.dromara.sms4j.*` 只在 `internal.sms4j`；`cn.aifei.*` 只在 `aifei` 包；根包与 `spi` 的公共签名零第三方 / 零框架类型。
- **能力边界**：只做模板化同步发送与回执接收；不提供异步、批量、内容直发、模板管理、频控、落库、幂等去重入口。零存储、不引入 `aifei-db`。
- **零泄漏**：全模块禁 `java.sql.*` / `io.undertow.*` / `org.slf4j.*`（含测试）；零日志绑定实现。`Class.forName` 仅 `internal/sms4j/SmsDeps.java`；`sms: ` 异常消息措辞仅 `internal/SmsErrors.java`；supplier 字面量与回执字段映射仅 `internal/sms4j/SmsSuppliers.java`；配置键解析仅 `aifei/SmsConfigLoader.java`（包内可见，不进公共面）。
- **配置键**：`sms.*` 恰好 7 键（`sms.default-channel`，以及每通道 `type` / `access-key` / `secret-key` / `signature` / `region-id` / `endpoint`）；`sms.<name>.*` 出现即声明该通道；未知键、未知类型、未知选项、必填缺失均启动即失败，消息含键名与原值。
- **回执验签**：单密钥复用 `sms.<name>.secret-key`；纯 JDK HMAC-SHA1 + 常量时间比较；验签失败返回 403 `{"Status":"FAIL"}`，不交付监听器、不抛异常。
- **注入单例**：一律注册注册表的动态委托代理（`internal.SmsChannelRegistry.proxy()`，每次现取当前默认通道客户端）；禁止把具体 `SmsClient` 实例注册进 `AopKit` 单例，否则停止后换配置重新装配会留下旧发送器。注册用类级双检（`synchronized (SmsPlugin.class)`），框架 `addSingletonObject` 不幂等。

## 唯一定义点

| 规则 | 唯一位置 |
| --- | --- |
| 异常消息措辞与构造 | `internal/SmsErrors.java` |
| 依赖探测 | `internal/sms4j/SmsDeps.java` |
| 通道类型 / 必填键 / setter 映射 / 回执字段映射 | `internal/sms4j/SmsSuppliers.java` |
| 配置键解析与校验 | `aifei/SmsConfigLoader.java`（包内可见） |
| sms4j 装配与 mock 注入 | `internal/sms4j/SmsBlendFactory.java` |
| 阿里云回执验签 | `internal/sms4j/SmsReceiptVerifier.java` |
| 通道注册表与注入代理 | `internal/SmsChannelRegistry.java` |
| 装配生命周期 | `aifei/SmsPlugin.java` |
| 回执路由与响应闭环 | `aifei/SmsHandler.java` |

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [内部结构、依赖探测与行为契约](docs/design.md#7-内部结构依赖探测与行为契约)、[架构门禁设计（ArchitectureBoundaryTest）](docs/design.md#9-架构门禁设计architectureboundarytest)、[依赖与构建](docs/design.md#10-依赖与构建) |
| 改配置、装配或生命周期 | [配置模型（sms.）](docs/design.md#6-配置模型sms)、[配置键全集（7 键）](docs/design.md#61-配置键全集7-键)、[装配生命周期（SmsPlugin）](docs/design.md#72-装配生命周期smsplugin) |
| 改行为契约、异常语义或核心流程 | [回执接收设计](docs/design.md#8-回执接收设计r-05--ac-07)、[内部结构、依赖探测与行为契约](docs/design.md#7-内部结构依赖探测与行为契约)、[回执内容解析与响应契约（按通道定稿）](docs/design.md#84-回执内容解析与响应契约按通道定稿) |
| 改唯一定义点或跨文件规则 | [内部结构、依赖探测与行为契约](docs/design.md#7-内部结构依赖探测与行为契约)、[跨文件约定](docs/design.md#11-跨文件约定) |
| 改测试、用例或验证命令 | [验证命令（模块根目录）](docs/testing.md#验证命令模块根目录)、[测试分层](docs/testing.md#测试分层)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置键总表（7 键）](README.md#配置键总表7-键)、[异常对照表（11 条，消息逐字稳定）](README.md#异常对照表11-条消息逐字稳定) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

- 门禁（12 条）：`sms4jOnlyInAdapter` / `frameworkOnlyInBridgePackage` / `noSqlOrUndertowInLibrary` / `noSlf4jBinding` / `publicSurfaceExact` / `classForNameOnlyInDeps` / `errorMessagesOnlyInErrors` / `java8Compatibility` / `noStarterDependency` / `testSourcesOfflineOnly` / `configKeysOnlyInLoader` / `supplierTypesOnlyInFactory`；公共面形态与签名另由反射契约测试 `PublicApiContractTest`（3 例）断言。逐条断言见 `docs/testing.md`，不得放宽。
- 全部单测零外网：经 `SmsBlendFactory.setBlendFactory(Function)` 包级注入点返回预设 `SmsResponse`，不真实发短信；测试源码 http(s) host 只能是 `127.0.0.1` / `localhost`。凭据不硬编码，走配置中心。
- 模块根目录执行 `mvn clean verify`；`mvn dependency:tree` 只含 `docs/design.md` 允许清单。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面精确根包 4 + `spi` 3 类型、21 个公共成员；不得新增公共类型、方法、配置键或 SPI；公共签名零第三方 / 零框架类型。
- 发送必须经 `SmsFactory` / `SmsBlend`，不得自研协议或换等价顶替；`sms4j-core` 保持 `optional`，`aifei` 保持 `provided`。
- 注入必须使用动态委托代理，禁止把具体 `SmsClient` 实例注册进 `AopKit` 单例；注册双检保持类级。
- 配置解析、错误消息、供应商与回执映射、回执验签只在唯一定义点实现；保持同步发送、零存储、零日志绑定，禁 `java.sql` / `io.undertow` / `org.slf4j`。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
