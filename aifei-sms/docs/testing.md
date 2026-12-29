# aifei-sms 测试文档

> 判据：模块根目录 `mvn clean verify` **0 failure / 0 error**；全部单测零外网、零真实短信。

## 测试分层

| 层 | 覆盖 | 判据 |
| --- | --- | --- |
| 架构门禁 | `ArchitectureBoundaryTest` 12 例（`docs/design.md` §9） | 全绿，不得放宽 |
| 公共面契约 | `PublicApiContractTest` 3 例：公共类型集合、形态与成员数量、签名只含 JDK 与本模块类型（反射） | 全绿 |
| 字节码 | 抽验 `SmsClient` / `SmsKit` / `SmsPlugin` / `SmsDeps` 的 class major | 恒 52 |
| 发送契约 | `SendContractTest` 4 例：模板化发送 / 多通道独立实例 / 默认通道切换 / 并发 | AC-01~AC-03 / Q-08 |
| 装配生命周期 | `PluginLifecycleTest` 7 例：start 可用 / stop 后失败 / 幂等 / 失败不改动注册表 / 注入单例跟随重装配 / 并发 start | AC-04~AC-05 |
| 配置校验 | `ConfigValidationTest` 8 例：无通道 / 必填缺失 / 类型未知 / 未知配置项 / 键形状 / 默认通道 | AC-05 |
| 依赖缺失 | `DependencyMissingTest` 2 例：隔离类加载器模拟缺失，可读异常无裸 `NoClassDefFoundError` | AC-06 |
| 回执 | `ReceiptTest` 6 例：验签通过 / 失败 / 缺密钥 / 未知通道 / 监听器异常 / 非回执路径 | AC-07 |
| 异常契约 | `ExceptionContractTest` 6 例：参数 / 厂商 / 网络 / 通道不存在 / 解析失败逐字消息 + cause | AC-08 |
| 依赖树 | `mvn dependency:tree` | 仅允许清单，无 Spring / 日志绑定 / starter |

## 用例与 AC 映射

### 架构门禁（`ArchitectureBoundaryTest`，12 例）

| 用例 | 验证点 |
| --- | --- |
| `sms4jOnlyInAdapter` | `org.dromara.sms4j.*` import 仅出现在 `internal/sms4j/` |
| `frameworkOnlyInBridgePackage` | `cn.aifei.*` import 仅出现在 `aifei/` |
| `noSqlOrUndertowInLibrary` | 主源码零 `java.sql.` / `io.undertow.`，pom 零 DB 坐标 |
| `noSlf4jBinding` | 主源码与测试零 `org.slf4j.`，pom 零日志绑定 |
| `publicSurfaceExact` | 根包恰 4、`spi` 恰 3，文件名集合精确相等 |
| `classForNameOnlyInDeps` | `Class.forName` 仅 `SmsDeps.java` |
| `errorMessagesOnlyInErrors` | `sms: ` 前缀仅 `SmsErrors.java` |
| `java8Compatibility` | 无 Java 8 之后语法 / API |
| `noStarterDependency` | pom 无 starter / solon / Spring |
| `testSourcesOfflineOnly` | 测试源码 http(s) host 仅 `127.0.0.1` / `localhost` |
| `configKeysOnlyInLoader` | `sms.` 前缀与 `sms.default-channel` 仅 `SmsConfigLoader.java` |
| `supplierTypesOnlyInFactory` | supplier 字面量 `"alibaba"` 仅 `SmsSuppliers.java` |

### 公共面契约（3 例）

| 用例 | 对应 AC | 验证点 |
| --- | --- | --- |
| `PublicApiContractTest.publicSurfaceMatchesFrozenNames` | AC-10 | 根包 4 个、`spi` 3 个公共类型文件名集合精确相等 |
| `PublicApiContractTest.publicTypesKeepFrozenShape` | AC-09 / AC-10 | `SmsKit` final + 私有构造 + 全静态且 3 方法、`SmsClient` 接口 2 方法、`SmsResult` 1 构造 3 访问器、`SmsReceipt` 1 构造 5 访问器、`SmsException` 2 构造、`SmsIo` 恰 `params`/`body`/`reply` 且类型参数无上界、`SmsPlugin` 实现 `Plugin`、`SmsHandler` 继承 `Handler` 且单一构造、无 `lastListenerError` |
| `PublicApiContractTest.publicSignaturesUseOnlyJdkAndModuleTypes` | AC-09 | 7 个公共类型的方法返回值 / 参数与构造参数只出现 JDK 与本模块类型 |

### 发送、装配、配置、依赖与回执用例

| 测试类 · 用例 | 对应 AC | 验证点 |
| --- | --- | --- |
| `SendContractTest.templateSendReturnsResultWithRequestId` | AC-01 | `SmsKit.use().send` 返回通道、流水号、厂商描述 |
| `SendContractTest.namedChannelsAreIndependentInstances` | AC-02 | 两通道各取独立实例，`channels()` 快照含两者，默认通道取配置值 |
| `SendContractTest.defaultChannelSwitchChangesOnlyConfiguration` | AC-02 / AC-03 | 仅改 `sms.default-channel` 即切换默认通道，发送代码不变 |
| `SendContractTest.concurrentSendHasNoStatePollution` | Q-08 | 8 线程共用一个客户端并发发送，结果一致无异常 |
| `PluginLifecycleTest.sendAvailableAfterStart` | AC-04 | start 后注册表已装配且发送返回流水号 |
| `PluginLifecycleTest.stopThenSendFailsWithReadableMessage` | AC-04 | stop 后抛「插件未启动或已停止」逐字消息 |
| `PluginLifecycleTest.stopThenChannelsAndUseFail` | AC-04 | stop 后 `channels()` / `use(name)` 同样失败 |
| `PluginLifecycleTest.repeatedStartAndStopAreIdempotent` | AC-04 | start×2 / stop×2 幂等、状态不叠加 |
| `PluginLifecycleTest.failedStartLeavesNoStateAndCanRecover` | AC-05 | 非法配置失败后无装配状态，合法配置可重装配 |
| `PluginLifecycleTest.injectedSingletonFollowsNewSenderAfterRestart` | AC-04 / AC-05 | 注入单例是注册表稳定代理，停止后失败，重装配后用新凭据发送器 |
| `PluginLifecycleTest.concurrentStartsDoNotDuplicateSingletonRegistration` | AC-04 | 4 线程并发装配不重复注册单例、不抛异常 |
| `ConfigValidationTest.noChannelDeclaredFails` | AC-05 | 无通道消息含 `sms.<name>.type` 与 `<empty>` |
| `ConfigValidationTest.missingRequiredKeyShowsFullKeyAndEmpty` | AC-05 | 必填缺失消息含完整键名与原值 |
| `ConfigValidationTest.unknownTypeShowsKeyAndValue` | AC-05 | 类型未知消息含键名、原值与原因 |
| `ConfigValidationTest.unknownOptionKeyFailsWithKeyAndValue` | AC-05 | 未知配置项（如 `template-id`）启动即失败 |
| `ConfigValidationTest.malformedKeyFailsWithKeyAndValue` | AC-05 | 键形状非法（`sms.orders.v2.type`）启动即失败 |
| `ConfigValidationTest.invalidDefaultChannelFails` | AC-05 | 默认通道指向未知通道 |
| `ConfigValidationTest.multiChannelWithoutDefaultFails` | AC-05 | 多通道缺默认通道，消息说明该键必填 |
| `ConfigValidationTest.nullPropFails` | R-03 | 构造期 `null` 配置源可读失败 |
| `DependencyMissingTest.missingSms4jThrowsReadableSmsException` | AC-06 | 可读坐标消息、非 `Error`（无裸 `NoClassDefFoundError`） |
| `DependencyMissingTest.availableSms4jPassesProbe` | R-04 | 依赖存在时探测通过 |
| `ReceiptTest.verifiedReceiptIsParsedAndDelivered` | AC-07 | 真实验签 → 解析 → 监听器收到通道 / 状态 / 流水号 / 手机号 / 时间，应答 200 |
| `ReceiptTest.badSignatureIsRejectedWithoutDelivery` | AC-07 | 验签失败 403 FAIL、不交付 |
| `ReceiptTest.missingSecretIsRejected` | AC-07 | 通道缺 `secret-key` 时按验签失败处理 |
| `ReceiptTest.unknownChannelReturns404` | AC-07 | 未知通道 404 FAIL |
| `ReceiptTest.listenerFailureReturns500` | AC-07 | 监听器异常 500 FAIL 且不记录回执 |
| `ReceiptTest.nonCallbackPathIsIgnored` | AC-07 | 非回执路径不写回执响应 |
| `ExceptionContractTest.blankPhoneNumberUsesExactMessage` / `blankTemplateIdUsesExactMessage` | AC-08 | 参数消息逐字 |
| `ExceptionContractTest.supplierErrorUsesVendorCodeAndMessage` | AC-08 | 厂商错误含码与描述、不含第三方类型名 |
| `ExceptionContractTest.networkErrorKeepsCause` | AC-08 | 网络异常保留 cause |
| `ExceptionContractTest.channelNotFoundUsesExactMessage` | AC-08 | 通道不存在逐字消息 |
| `ExceptionContractTest.parseFailedMessageIsExact` | AC-08 | 回执解析失败逐字消息 + cause |

## 离线与 mock

- 全部发送经 `SmsBlendFactory.setBlendFactory(Function)` 包级注入点注入 `MockSmsBlend`，返回预设 `SmsResponse` 或抛预设异常；**不真实发短信、不访问外网**。需要该注入点的用例与辅助类放在 `cn.hg.aifei.sms.internal.sms4j` 测试包直调，不用反射。
- 测试源码 http(s) 字面量 host 仅允许 `127.0.0.1` / `localhost`（门禁 10）。
- 测试数据自包含、用例独立；`SmsChannelRegistry.clear()` 与 `SmsBlendFactory.setBlendFactory(null)` 复位保证无用例间状态污染。

## 验证命令（模块根目录）

```bash
mvn clean verify                                        # 48 例全绿（门禁 12 + 公共面契约 3 + 行为用例 33）
mvn test -Dtest=ArchitectureBoundaryTest                # 仅门禁 12 例
mvn test -Dtest=PublicApiContractTest                   # 仅公共面契约 3 例
mvn dependency:tree                                     # 依赖范围核对
javap -verbose target/classes/cn/hg/aifei/sms/SmsClient.class | findstr "major version"   # 52
```
