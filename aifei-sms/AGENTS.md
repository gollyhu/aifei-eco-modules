# aifei-sms 开发约束

`aifei-sms` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`、`docs/prd.md`、`docs/testing.md`。

## 专属硬约束

- **技术路线**：基于 `org.dromara.sms4j:sms4j-core:3.3.6` 二次封装（`optional`，消费方显式引入；`aifei` 为 `provided`）；发送一律经 `SmsFactory` / `SmsBlend`，**不得自研等价顶替**；禁 starter / solon；缺失时 `start()` 抛可读 `SmsException`，不裸抛 `NoClassDefFoundError`。
- **公共面**：根包 `cn.hg.aifei.sms` 精确 4 个公共类型（`SmsClient` / `SmsKit` / `SmsResult` / `SmsException`）；`spi` 包精确 2 个（`SmsReceiptListener` / `SmsReceipt`）；文件名集合精确相等。`org.dromara.sms4j.*` 只在 `internal.sms4j`；`cn.aifei.*` 只在 `aifei` 包；根包与 `spi` 的公共签名零第三方 / 零框架类型。
- **零泄漏**：全模块禁 `java.sql.*` / `io.undertow.*` / `org.slf4j.*`（含测试）；零日志绑定实现。`Class.forName` 仅 `internal/sms4j/SmsDeps.java`；`sms: ` 异常消息措辞仅 `internal/SmsErrors.java`；supplier 字面量映射仅 `internal/sms4j/SmsSupplierTypes.java`；配置键解析仅 `aifei/SmsConfigLoader.java`。
- **同步发送**：不暴露异步 API、不建线程池；零存储、不做幂等去重；不引入 `aifei-db`。
- **注入单例**：一律注册动态委托代理 `internal/DefaultSmsClientProxy`（每次现取 `SmsChannelManager.defaultClient()`）；禁止把具体 `SmsClient` 实例注册进 `AopKit` 单例，否则停止后换配置重新装配会留下旧发送器。注册用类级双检（`synchronized (SmsPlugin.class)`），框架 `addSingletonObject` 不幂等。

## 唯一定义点

| 规则 | 唯一位置 |
| --- | --- |
| 异常消息措辞与构造 | `internal/SmsErrors.java` |
| 依赖探测 | `internal/sms4j/SmsDeps.java` |
| 通道类型 / 必填键 / setter 映射 | `internal/sms4j/SmsSupplierTypes.java` |
| 配置键解析与校验 | `aifei/SmsConfigLoader.java` |
| sms4j 装配与 mock 注入 | `internal/sms4j/SmsBlendFactory.java` |
| 阿里云回执验签 | `internal/sms4j/AliyunReceiptVerifier.java` |
| 通道注册表 | `internal/SmsChannelManager.java` |
| 装配生命周期 | `aifei/SmsPlugin.java` |
| 回执路由与响应闭环 | `aifei/SmsHandler.java` |

## 测试与门禁

- 门禁：`sms4jOnlyInAdapter` / `frameworkOnlyInBridgePackage` / `noSqlOrUndertowInLibrary` / `noSlf4jBinding` / `publicSurfaceExact` / `publicSignaturesNoThirdParty` / `classForNameOnlyInDeps` / `errorMessagesOnlyInErrors` / `java8Compatibility` / `noStarterDependency` / `supplierTypesOnlyInFactory` / `pluginBridgeContract` / `configKeysOnlyInLoader` / `testSourcesOfflineOnly`；逐条断言见 `docs/testing.md`，不得放宽。
- 全部单测零外网：经 `SmsBlendFactory.setBlendFactory(Function)` 包级注入点返回预设 `SmsResponse`，不真实发短信；测试源码 http(s) host 只能是 `127.0.0.1` / `localhost`。凭据不硬编码，走配置中心。
- 模块根目录执行 `mvn clean verify`；`mvn dependency:tree` 只含 `docs/design.md` 允许清单。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 公共面精确根包 4 + `spi` 2 类型；不得新增公共类型、方法、配置键或 SPI；公共签名零第三方 / 零框架类型。
- 发送必须经 `SmsFactory` / `SmsBlend`，不得自研协议或换等价顶替；`sms4j-core` 保持 `optional`，`aifei` 保持 `provided`。
- 注入必须使用动态委托代理，禁止把具体 `SmsClient` 实例注册进 `AopKit` 单例；注册双检保持类级。
- 配置解析、错误消息、供应商映射与回执验签只在唯一定义点实现；保持同步发送、零存储、零日志绑定，禁 `java.sql` / `io.undertow` / `org.slf4j`。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
