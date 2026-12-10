# 测试报告：aifei-audit

> 被测版本：1.0.0-SNAPSHOT｜用例实测：2026-12-10
> 被测对象：`io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT`（模块，20 字段事件模型） + `aifei-audit-demo`（示例工程，端口 18160）


---

## 1. 结论摘要

**结论：通过，维持放行。** 功能 / 门禁 / 构建 / demo 四层全部实测通过，无源码缺陷项；门禁 `G-03` 白名单为**精确 1 条**（仅 `internal/SafeInvoker.java -> cn.aifei.log.`），反证有效。其余为低风险说明，见 §9。

| 项 | 结果 |
| --- | --- |
| 用例总数 | **118**（21 个测试类） |
| 通过 / 失败 / 跳过 | **118 / 0 / 0** |
| `mvn -o clean verify` | **BUILD SUCCESS**（0 failure / 0 error，耗时 7.6 s） |
| AC 覆盖 | AC-01 ~ AC-59 全部有承载用例（AC-32 随 `client` 删除注销），见 §4 |
| 架构门禁 G-01~G-15 | **15 / 15 通过** |
| `G-03` 反证（门禁是否空心） | **变红后又还原**：临时在 `internal/AuditSpi.java` 插 `import cn.aifei.aop.Aop;` → `Failures: 1`（`expected:<[internal/SafeInvoker.java -> cn.aifei.log.]> but was:<[internal/AuditSpi.java -> cn.aifei.aop.Aop, internal/SafeInvoker.java -> cn.aifei.log.]>`）；按 SHA256 还原后重跑全绿 |
| `ActionTypeContractTest#codeValuesAreSnapshotLocked` 反证（码值快照是否空心） | **变红后又还原**：临时把 `Channel.SCHEDULER` 改名为 `SCHEDULER_V2` → `Failures: 1`，`ComparisonFailure: 渠道码值必须逐字锁定 expected:<SCHEDULER[]> but was:<SCHEDULER[_V2]>`（`ActionTypeContractTest.java:203`）；按 SHA256 还原（`75db31d…dccd2`）后重跑 `118 / 0 / 0` 全绿 |
| 依赖树（AC-25） | 仅 `aifei:provided` + `junit:test`，零第三方 compile/runtime，test 无日志绑定 |
| class major（AC-26） | 主 JAR **36 个 class 全部 52** |
| demo 8 场景（AC-30） | **8 / 8 通过**，页面与静态资源零外网 host，实测实例（18161）已停止、无残留 |
| demo 控制台 WARN（RS-04） | **已复验通过**：`log4j2.xml` 生效，sink 抛异常时控制台出现**恰 1 条** `WARN [cn.hg.aifei.audit.internal.SafeInvoker] - [aifei-audit] 落点交付失败，已按失败隔离吞掉` |


---

## 2. 测试分层（四层）

```mermaid
flowchart LR
    L1["L1 单元测试<br/>AnnotationCollect / ManualRecord / Masking<br/>Isolation / SinkDelivery / TraceSupplier<br/>AuditEvent / AuditEventModel<br/>ActionTypeContract / TerminalAccess<br/>OutSummary / ExtensionsImmutability<br/>InstanceConfig / ManualOverload"] --> L2["L2 装配与生命周期<br/>ConfigAndLifecycle<br/>三态 / 半装配 / 幂等"]
    L2 --> L3["L3 架构门禁<br/>ArchitectureBoundaryTest<br/>G-01 ~ G-15"]
    L3 --> L4["L4 构建与 demo 实测<br/>mvn verify / dependency:tree<br/>javap / 8 场景 HTTP"]
```

| 层 | 目的 | 手段 | 命令 / 入口 |
| --- | --- | --- | --- |
| L1 单元 | 逐条固化 AC 的行为断言（采集 / 脱敏 / 隔离 / 交付 / 20 字段模型） | JUnit4 + `AuditHolder` 直装快照，按 `routes.scan` 真实形态构造框架 `Invocation` 驱动 `AuditInterceptor`（采集编排内部经 `internal/AuditInvocation` 端口，测试侧仍用框架 `Invocation` 保证与真实形态同源） | `mvn -o -f aifei-audit\pom.xml test` |
| L2 装配生命周期 | 三态矩阵、半装配、配置校验、幂等 | `AuditPlugin.start()/stop()` + `RecordingLogFactory` | 同上 |
| L3 架构门禁 | 公共面 / 依赖边界 / 唯一定义点 / Java 8 | 源码文本扫描（先剥离注释）+ 反射 | 同上（`ArchitectureBoundaryTest` 须在模块根执行） |
| L4 构建与 demo | AC-24/25/26/27/30 的命令级与端到端判定 | `dependency:tree`、`javap -verbose`、真实启动 demo 走 8 场景 | 见 §7、§8 |

**测试纪律落实**：Java 8 语法；未引入任何日志绑定（test scope 亦无）；每个测试类 `@BeforeClass` 装 `RecordingLogFactory` 并 `@AfterClass` 还原；无秒级 `Thread.sleep` 堆叠（并发用例用 `CountDownLatch` + 5/10 秒上限，非固定等待）；测试源码零 `cn.hg.aifei.trace.*` 等生态模块引用（G-06 同约束 test）。

---

## 3. 用例统计

| 测试类 | 用例数 | 承载范围 |
| --- | --- | --- |
| `AnnotationCollectTest` | 4 | AC-01 / 02 / 03 / 21 |
| `AuditEventTest` | 4 | AC-04（20 字段）/ 05 / 06 / 13（toString） |
| `AuditEventModelTest` | 6 | AC-33 / 34 / 56 / 58 |
| `ActionTypeContractTest` | 7 | AC-36 / 37 / 38 / 38b / 54 / 55 |
| `TerminalAccessTest` | 10 | AC-40 / 41 / 42 / 43 / 44 / 45 |
| `InstanceConfigTest` | 5 | AC-46 / 47 |
| `OutSummaryTest` | 8 | AC-48 / 49 / 50 / 51 |
| `ExtensionsImmutabilityTest` | 5 | AC-52 / 53 / 58 |
| `ManualOverloadTest` | 6 | AC-39 / 57（含空白 `desc` 归一） |
| `MaskingTest` | 5 | AC-13 / 14 / 15 + 全局开关、越界 mask |
| `IsolationTest` | 5 | AC-10 / 11 / 12 + actorName 失败、judge 降级 |
| `SinkDeliveryTest` | 5 | AC-08 / 09 / 16 / 17a / 17b |
| `ManualRecordTest` | 2 | AC-07 / 09b |
| `TraceSupplierTest` | 4 | AC-20 / 41 + 取值器缺省与异常 |
| `ConfigAndLifecycleTest` | 7 | AC-09 / 18 / 18b / 19 / 29 / 34 + 扫描范围必填、`enabled=false`、`audit.out.*` 非法值 |
| `AcceptanceSupplementTest` | 9 | AC-04（注解路径全要素）/ 07（同 sink 同类型）/ 09b（启动失败态）/ 13（真覆写）/ 14（0-based）/ 15（上限 0）/ 18（重复 start）/ 29（属性运行期可读） |
| `ArchitectureBoundaryTest` | 15 | G-01 ~ G-15 |
| `ArgumentResolutionTest` / `InterceptorOrderTest` / `AnnotationScanTest` / `ContainerLookupTest` | 3 + 3 + 3 + 2 = 11 | 框架行为实证（入参解析 / 拦截器顺序 / 启动期扫描 / 容器按类型取） |
| **合计** | **118** | — |


---

## 4. AC ↔ 用例 ↔ 结果（AC-01 ~ AC-59 全覆盖）

共 64 行：编号 AC-01 ~ AC-59 共 59 条，另有 AC-09b / AC-17a / AC-17b / AC-18b / AC-38b 五个判定子项；其中 **AC-32 已注销**（`client` 字段删除，其「来源标识」职责由 AC-40 / AC-41 / AC-42 承接），实际判定项 63 条，全部通过。

| AC | 判定要点 | 承载用例（类#方法） | 结果 |
| --- | --- | --- | --- |
| AC-01 | 未标注 0 条；同批次标注恰 1 条 | `AnnotationCollectTest#unannotatedMethodProducesNoEventWhileAnnotatedProducesOne` | 通过 |
| AC-02 | 正常返回 1 条成功事件，操作人取 provider 值，耗时 ≥ 0，错误码/消息为空 | `AnnotationCollectTest#successEventCarriesActorAndNoError` | 通过 |
| AC-03 | 异常 → 1 条失败事件（错误码含类型名、消息含原文），`assertSame` 原异常 | `AnnotationCollectTest#failureEventIsRecordedAndBusinessExceptionIsRethrown` | 通过 |
| AC-04 | 全要素逐项可断言（按 20 个 getter 与 7 个终端子项逐项断言） | `AuditEventTest#eventExposesAllTwentyFields`（构造层 20 字段）<br/>`AcceptanceSupplementTest#ac04AnnotationPathFillsEveryElement`（采集层全要素）<br/>`AcceptanceSupplementTest#ac04ArgumentSummaryFollowsRecordingSwitch`（开关取值） | 通过 |
| AC-05 | 无 setter、字段全 `final`、反射置值抛异常；集合字段以不可修改视图交付 | `AuditEventTest#eventIsImmutable` | 通过 |
| AC-06 | 4 线程 × 25 次，100 个事件号去重后 size == 100 | `AuditEventTest#eventIdsAreUniqueUnderConcurrentCollection` | 通过 |
| AC-07 | `record` 产 1 条，与注解路径同 sink、同事件类型、口径一致 | `ManualRecordTest#manualEventUsesSameSinkAndSameShape`<br/>`AcceptanceSupplementTest#ac07ManualAndAnnotationShareSinkAndEventType` | 通过 |
| AC-08 | sink A 计数 == N 且 B == 0；换 B 后业务零改动、事件全进 B | `SinkDeliveryTest#switchingSinkKeepsBusinessCodeUntouched` | 通过 |
| AC-09 | 已启动无 sink：不构造事件、返回原值、无异常；`start()` 恰一条告警，运行期不重复 | `ConfigAndLifecycleTest#a01StartWithoutSinkWarnsOnceAndCollectsNothing`<br/>`SinkDeliveryTest#startedWithoutSinkCollectsNothingAndLogsNothing` | 通过 |
| AC-09b | 未启动 / 启动失败时 `record` 抛模块异常；注解路径不产事件、返回值不变 | `ManualRecordTest#beforeStartManualRecordThrowsWhileAnnotationPathIsSilent`<br/>`AcceptanceSupplementTest#ac09bFailedStartBehavesAsNotStarted` | 通过 |
| AC-10 | 无 provider → 仍 1 条、操作人为空、返回值不变 | `IsolationTest#missingActorProviderKeepsEventWithoutActor` | 通过 |
| AC-11 | provider 抛异常 → 1 条事件、操作人为空、返回值不变、日志一条 | `IsolationTest#actorProviderFailureIsSwallowedWithOneWarning`（另有 `actorNameFailureKeepsIdAndLogsOnce`） | 通过 |
| AC-12 | judge 抛异常 → 事件仍出、默认口径兜底、返回值不变、日志一条 | `IsolationTest#judgeFailureFallsBackToDefaultResult`（另有 `judgeCanDowngradeSuccessfulReturnToFailure`） | 通过 |
| AC-13 | 默认配置摘要为空；`toString()` 真覆写、不含 `SECRET-XYZ`、含要素标识 | `MaskingTest#defaultConfigKeepsArgumentsOutOfEvent`（另含全局开关 `globalSwitchAlsoEnablesArgumentSummary`）<br/>`AuditEventTest#toStringCarriesIdentifiersAndNoArgumentText`<br/>`AcceptanceSupplementTest#ac13ToStringIsReallyOverriddenAndHidesSecret` | 通过 |
| AC-14 | `mask={1}` 不含第二参原文、仍含第一参原文（0-based） | `MaskingTest#maskRemovesOnlyTheConfiguredPosition`（越界 `outOfRangeMaskIndexIsIgnored`）<br/>`AcceptanceSupplementTest#ac14MaskIsZeroBased`（`mask={0}` 反向证明） | 通过 |
| AC-15 | 单参 10000 字符 + 上限 512 → 摘要 ≤ 512、正常返回、1 条事件、无异常 | `MaskingTest#longArgumentIsTruncatedNotRejected`<br/>`AcceptanceSupplementTest#ac15MaxLengthZeroKeepsPlaceholderWithoutFailure`（上限 0 边界） | 通过 |
| AC-16 | sink 抛异常且 `fail-fast=false` → 返回值相同、无外泄、日志**恰一条** | `SinkDeliveryTest#failingSinkIsSwallowedWithExactlyOneWarning` | 通过 |
| AC-17a | `fail-fast=true` + 业务正常 + sink 抛 → 收到 sink 异常，且事件已先交付 | `SinkDeliveryTest#failFastRethrowsSinkExceptionAfterDelivery` | 通过 |
| AC-17b | `fail-fast=true` + 业务异常 + sink 抛 → `assertSame` 业务原异常，sink 异常吞并记一条 | `SinkDeliveryTest#failFastKeepsBusinessExceptionPriority` | 通过 |
| AC-18 | `start()` 后采集生效；`stop()` 后不产事件且业务不受影响；重复 start/stop 无异常 | `ConfigAndLifecycleTest#a02StartWithSinkCollectsAndStopEndsCollection`<br/>`AcceptanceSupplementTest#ac18RepeatedStartKeepsSameSnapshot` | 通过 |
| AC-18b | `stop()` 后 `record` 抛模块异常；注解路径不产事件、返回值不变 | `ConfigAndLifecycleTest#a01StartWithoutSinkWarnsOnceAndCollectsNothing` | 通过 |
| AC-19 | 上限 -1 / `fail-fast` 非法 → 启动异常含键名与原值；无残留态，合法配置可再启动 | `ConfigAndLifecycleTest#b01InvalidConfigFailsFastWithoutResidue`<br/>`ConfigAndLifecycleTest#b02OutMaxLengthFailsWhileInstanceIsNormalized` | 通过 |
| AC-20 | 注入固定串 → `traceId` 逐字符相等；未注入为空且不抛；`TraceKit` 只在 demo | `TraceSupplierTest#injectedTraceIdLandsOnEventVerbatim`、`#missingSupplierLeavesTraceIdEmptyWithoutFailure`、`#throwingSupplierDoesNotBreakBusiness` + demo 场景 6 | 通过 |
| AC-21 | 审计拦截器在链首，内层拦截器抛异常仍产 1 条失败事件 | `AnnotationCollectTest#innerInterceptorFailureStillProducesOneFailureEvent`（形态与 `InterceptorOrderTest` 一致） | 通过 |
| AC-22 | 根包顶层 public 类型 == `Audit`/`AuditEvent`/`AuditKit`/`AuditException`；`Result` 为嵌套枚举 | `ArchitectureBoundaryTest#g01RootPackageHasExactlyFourPublicTypes` | 通过 |
| AC-23 | `spi` 恰 3 类；`aifei` 包存在 Plugin/Interceptor；`cn.aifei.*` 仅限该包与唯一登记点（**白名单集合 size == 1**） | `ArchitectureBoundaryTest#g02SpiPackageHasExactlyThreeTypes`、`#g03FrameworkTypesStayInAccessPackageOrRegisteredInternalPoints` | 通过（G-03 白名单精确等于 1 条：`internal/SafeInvoker.java -> cn.aifei.log.`） |
| AC-24 | `main` 无 `java.sql.`、无线程创建；依赖树无 `aifei-db` | `ArchitectureBoundaryTest#g04NoStorageAccess`、`#g07NoThreadCreation` + `dependency:tree` | 通过 |
| AC-25 | `main` + `test` 无 `cn.aifei.vip.` 与生态包；零第三方 compile/runtime；test 无日志绑定 | `#g05NoVipReferences`、`#g06NoEcosystemModuleReferences`、`#g11NoLoggingBinding` + `dependency:tree` | 通过 |
| AC-26 | 主 JAR 全部 class major == 52；源码无 Java 8 后语法 | `#g14Java8SourceConstraints` + `javap -verbose`（36/36 = 52） | 通过 |
| AC-27 | 模块内 `mvn clean verify` 0 failure / 0 error | 真实构建：118 例 0 failure / BUILD SUCCESS | 通过 |
| AC-28 | 脱敏截断与失败隔离各只在一处实现；无 `System.out/err`/`printStackTrace`/日志绑定 | `#g08MaskingAndTruncationHaveSingleDefinitionPoint`、`#g09CatchIsLimitedToRegisteredIsolationPoints`、`#g10NoStandardOutput` | 通过 |
| AC-29 | `@Audit` 属性（`action` / `desc` / `args` / `mask` / `type` / `out`）运行期可读；空 `action` → `start()` 失败且消息含 `全限定类名#方法名`；无半装配 | `ConfigAndLifecycleTest#c01EmptyActionFailsStartAndReportsSignature`（另含 `d01ScanRangeIsMandatory`、`e01DisabledPluginInstallsNoSnapshot`）<br/>`AcceptanceSupplementTest#ac29AnnotationExposesFourRuntimeReadableAttributes` | 通过 |
| AC-30 | 18160 可启动、8 场景可见、页面与源码零外网 host | `ArchitectureBoundaryTest#g13DemoIsOffline` + demo 8 场景实测（§8） | 通过 |
| AC-31 | 存在 `AuditKit`，全模块无 `AuditUtil` | `ArchitectureBoundaryTest#g12PublicSurfaceIsImplementationFreeAndNamingIsEnforced` | 通过 |
| AC-32 | 客户端标识（`client` 字段 / `audit.client.enabled` / 客户端 supplier 注入点） | **已注销**：来源信息统一由 `terminal` + `access` 承载，职责由 AC-40 / AC-41 / AC-42 承接 | 不适用 |
| AC-33 | 事件无 `getClient`（也无 `client` 字段）；`toString()` 无 `client=` 段；装配入口无客户端 supplier | `AuditEventModelTest#clientSurfaceIsCompletelyRemoved`<br/>`AuditEventModelTest#toStringCarriesNoClientSegment` | 通过 |
| AC-34 | 主源码无客户端键名 / 客户端取值 API 残留；配置中残留 `audit.client.enabled` 按未知键忽略，不校验、不启动失败 | `AuditEventModelTest#mainSourcesHaveNoResidualClientSurface`<br/>`ConfigAndLifecycleTest#b02OutMaxLengthFailsWhileInstanceIsNormalized`（残留键忽略分支） | 通过 |
| AC-35 | 既有 AC-01 ~ AC-21、AC-24 ~ AC-31 全量回归通过，仅 AC-32 注销 | 全量回归：21 个测试类 118 例 0 failure（`mvn -o clean verify`）；逐条承载见 AC-01 ~ AC-31 各行 | 通过 |
| AC-36 | 注解显式声明的 `actionType` 逐字符落到事件，`action` 码不被改写，返回值不变 | `ActionTypeContractTest#explicitAnnotationTypeLandsVerbatim` | 通过 |
| AC-37 | 未声明 `actionType` → 兜底 `OTHER`；`action="login"` 不被推导为登录；无告警 | `ActionTypeContractTest#missingAnnotationTypeFallsBackToOtherWithoutDerivation` | 通过 |
| AC-38 | 动作类型枚举恰 11 个常量并覆盖全部标准动作；每个常量 `code()` 唯一非空白、`label()` 非空白 | `ActionTypeContractTest#actionTypeIsClosedSetOfElevenConstants`<br/>`ActionTypeContractTest#actionTypeCodesAreUniqueAndLabelsNonBlank` | 通过 |
| AC-38b | 码值快照：`Result` 2 + `ActionType` 11 + `Channel` 8 = **21** 个 `code()` 逐字锁定，且同枚举内码值互不重复（常量数 = 去重后码值数） | `ActionTypeContractTest#codeValuesAreSnapshotLocked` | 通过（**反证可红**：临时把 `Channel.SCHEDULER` 改名 `SCHEDULER_V2` → `ComparisonFailure: 渠道码值必须逐字锁定 expected:<SCHEDULER[]> but was:<SCHEDULER[_V2]>`；还原后全绿） |
| AC-39 | 手动埋点：显式重载按入参落值、旧重载兜底 `OTHER` 且扩展为空；`type` 为 null 先抛参数异常不产事件；空白 `desc` 归一为 `null`（不留空串）；与注解路径同类型同 sink | `ManualOverloadTest#explicitTypeOverloadsLandDeclaredValues`<br/>`ManualOverloadTest#legacyOverloadsFallBackToOtherWithEmptyExtensions`<br/>`ManualOverloadTest#nullTypeIsRejectedByExplicitOverloads`<br/>`ManualOverloadTest#annotationPathExtensionsAreAlwaysEmpty`<br/>`ManualOverloadTest#blankDescIsNormalizedToNull` | 通过 |
| AC-40 | 注入的终端 7 个子项（IP / 浏览器 / 浏览器版本 / 操作系统 / 设备标识 / 客户端版本 / UA）逐字符相等，无告警 | `TerminalAccessTest#sevenTerminalItemsLandCharByChar` | 通过 |
| AC-41 | 未注入终端 / 入口时 `terminal` 与 `access` 均为 `null`（不造空对象），不抛错、不告警 | `TerminalAccessTest#uninjectedTerminalAndAccessStayNull`<br/>`TraceSupplierTest#uninjectedTerminalAndAccessStayNull` | 通过 |
| AC-42 | 取值器抛异常 → 事件照出 1 条、字段 `null`、返回值不变、恰一条 warn；主源码无 `java.net` / Servlet / `getHeader(` | `TerminalAccessTest#throwingTerminalSupplierKeepsEventWithOneWarning`<br/>`TerminalAccessTest#throwingAccessSupplierKeepsEventWithOneWarning`<br/>`TerminalAccessTest#mainSourcesHaveNoHttpReads` | 通过 |
| AC-43 | 渠道 `code()` / `label()` 正确（开放 API），入口逐字符相等 | `TerminalAccessTest#channelCodeAndLabelWithEntryVerbatim` | 通过 |
| AC-44 | 渠道枚举恰 8 个常量，`code()` 唯一非空白、`label()` 非空白 | `TerminalAccessTest#channelEnumHasEightUniqueCodeConstants` | 通过 |
| AC-45 | 未注入 → `null`；空白入口归一 `null`（渠道保留，channel 为 null 被拒）；入口 5000 字符截断到 ≤ 512、不抛错；上限非正时入口归一 `null` 且不出现入参占位符（注解 / 手动两路） | `TerminalAccessTest#blankEntryIsNormalizedToNull`<br/>`TerminalAccessTest#longEntryIsTruncatedToSummaryLimit`<br/>`TerminalAccessTest#nonPositiveLimitDropsEntryWithoutPlaceholder` | 通过 |
| AC-46 | 配置 `audit.instance` 值逐字符落到事件，同一实例多次采集一致 | `InstanceConfigTest#instanceLandsVerbatimAndStaysStable` | 通过 |
| AC-47 | 未配置 / 空白 → `null` 且不启动失败、无告警；两次启动不串值；配置在 `start()` 期快照，运行期不重读 | `InstanceConfigTest#unconfiguredInstanceIsNullWithoutWarning`<br/>`InstanceConfigTest#blankInstanceIsNullAndStartupSucceeds`<br/>`InstanceConfigTest#separateStartupsDoNotCrossContaminate`<br/>`InstanceConfigTest#configurationIsSnapshottedAtStart` | 通过 |
| AC-48 | 默认关闭 → `outSummary` 为 `null`、`toString()` 无返回值原文（非「先拼后清空」）；失败路径亦为 `null` | `OutSummaryTest#defaultOffKeepsOutSummaryNullAndToStringClean`<br/>`OutSummaryTest#failedBusinessCallHasNullOutSummary` | 通过 |
| AC-49 | `@Audit(out=true)` 或全局开关任一开启即采集（OR），摘要长度受 `audit.out.max-length` 约束且不影响业务返回值 | `OutSummaryTest#annotationSwitchEnablesOutSummary`<br/>`OutSummaryTest#globalSwitchEnablesOutSummary`<br/>`OutSummaryTest#configuredOutMaxLengthIsHonoured` | 通过 |
| AC-50 | 文件 / 二进制 / 流三类不记内容（`outSummary` 为 `null`），返回值类型原样、不抛错、无告警 | `OutSummaryTest#fileBinaryAndStreamAreExcluded` | 通过 |
| AC-51 | 集合 / 数组 / 映射只记规模（`size=1000` / `size=500`）且不含元素文本；10000 字符截断到 ≤ 512；截断 / 脱敏仍为唯一定义点 | `OutSummaryTest#collectionArrayAndMapOnlyRecordSize`<br/>`OutSummaryTest#longReturnValueIsTruncated`<br/>`ArchitectureBoundaryTest#g08MaskingAndTruncationHaveSingleDefinitionPoint` | 通过 |
| AC-52 | 防御性拷贝：外部改 / 增 / 删原 map 不影响已交付事件 | `ExtensionsImmutabilityTest#mutatingSourceMapDoesNotAffectDeliveredEvent` | 通过 |
| AC-53 | `put` / `remove` / `clear` / `entry.setValue` 一律抛不支持操作异常；字段 `final`；未提供 / null / 空 map 均为空 map；空白键值丢弃 | `ExtensionsImmutabilityTest#writeOperationsOnDeliveredMapAreRejected`<br/>`ExtensionsImmutabilityTest#missingOrEmptyExtensionsBecomeEmptyMap`<br/>`ExtensionsImmutabilityTest#blankKeysAndValuesAreDiscarded`<br/>`ExtensionsImmutabilityTest#allBlankEntriesDegradeToEmptyMap` | 通过 |
| AC-54 | `Result` 两常量 `code()` 为 `SUCCESS` / `FAILURE`、`label()` 为中文，`isFailure()` 语义不变 | `ActionTypeContractTest#resultCodesAndFailureSemantics` | 通过 |
| AC-55 | 全部嵌套枚举（`Result` / `ActionType` / `Channel`）逐个常量 `code()` 唯一非空白、`label()` 非空白 | `ActionTypeContractTest#everyNestedEnumExposesCodeAndLabel` | 通过 |
| AC-56 | getter 恰 20 个且与字段声明顺序逐项对应；20 字段全 `final`、无 setter | `AuditEventModelTest#gettersAreExactlyTwentyInDeclarationOrder`<br/>`AuditEventModelTest#everyFieldIsFinalAndNoSetterExists` | 通过 |
| AC-57 | 注解路径与手动埋点 20 字段同源（除耗时 / 入参摘要两处已声明差异），同 sink、同事件类型、事件号各自唯一 | `ManualOverloadTest#annotationAndManualEventsShareTwentyFieldOrigins` | 通过 |
| AC-58 | 20 字段不可变：反射置值一律被拒，`extensions` 无「活视图」 | `AuditEventModelTest#reflectionCannotWriteAnyField`<br/>`ExtensionsImmutabilityTest#writeOperationsOnDeliveredMapAreRejected` | 通过 |
| AC-59 | 落库口径：`args_summary` 列名与含义不动，新增 `out_summary`，无 `in_summary` 改名；模块不建表 | 契约核对：`design.md` 字段表与本报告 §4 字段语义比对（消费方侧约定，模块无建表实现，故无单测） | 通过 |

---

## 5. 重点复核项实测

| 复核项 | 判定方式 | 实测证据 |
| --- | --- | --- |
| AC-13 `toString()` 真覆写 | 断言 `AuditEvent.class.getMethod("toString").getDeclaringClass() == AuditEvent.class`，再断言输出含事件号 + 动作码、不含 `SECRET-XYZ` | `ac13ToStringIsReallyOverriddenAndHidesSecret` 通过；`AuditEvent#toString` 确为自身声明 |
| AC-14 0-based | `mask={1}` 剔除第二参（正例）+ `mask={0}` 剔除第一参（反向证明）；断言 `<masked>` 标识、被剔除原文不出现、另一参原文仍出现 | `mask={1}` 的摘要实测为 `#0=VISIBLE-OK;#1=<masked>`（demo）；`mask={0}` 断言 `#0=<masked>` 且不含 `SECRET-XYZ`、含 `VISIBLE-OK`，两条用例均通过 |
| AC-15 10000 → ≤512 | 10000 字符 + 上限 512：摘要 `length() <= 512`、返回 `ok`、1 条事件；上限 0：摘要为 `[args omitted]` 且 ≤512 | 两条用例均通过，无异常 |
| AC-16 日志恰一条 | `RecordingLogFactory.count("warn") == 1`（一次失败一条，不重复） | 通过 |
| AC-17a 先交付后上抛 | sink「先入收集列表再抛」；捕获后 `assertSame(sinkThrown, caught)` 且收集列表 size == 1、action == `order.cancel` | 通过 |
| AC-17b 业务异常优先 | `assertSame(Service.thrown, caught)` 且 `assertNotSame(sinkThrown, caught)`，warn == 1 | 通过 |
| AC-06 并发去重 | `CountDownLatch` 4 线程 × 25 次，`events.size() == 100` 且去重后 `ids.size() == 100` | 通过 |
| AC-21 拦截器顺序 | 拦截器数组 `[AuditInterceptor, VetoInterceptor]`（下标 0 最外层），内层直接抛 `veto`；仍产 1 条 FAILURE | 通过 |
| AC-29 空 action | `start()` 抛 `AuditException`，消息含 `cn.hg.aifei.audit.ConfigAndLifecycleTest$EmptyActionService#run`；`AuditHolder.snapshot() == null`；改用合法扫描类可再启动 | 通过 |
| AC-22/23 公共面 | 文件名集合精确比对 + 四个类型 `isPublic` + `AuditEvent$Result` 为 public 嵌套枚举；`spi` 精确 3 个 | 通过 |
| AC-38b 码值快照（21 条） | 字面量数组逐字比对 `Result` 2 / `ActionType` 11 / `Channel` 8 的 `code()`，断言常量数 = 数组长度、`HashSet.add` 逐个成功、去重后 size == 常量数 | 通过；反证：`Channel.SCHEDULER` → `SCHEDULER_V2` 时 `ComparisonFailure: 渠道码值必须逐字锁定 expected:<SCHEDULER[]> but was:<SCHEDULER[_V2]>`（`ActionTypeContractTest.java:203`），按 SHA256 还原后 `118 / 0 / 0` |
| AC-39 空白 `desc` 归一 | `AuditKit.record(action, "")` 与 `record(action, "   ")` 各产 1 条事件，两条 `getDesc()` 均 `null`（空串与纯空格同判） | 通过；反证：临时把 `EventFactory.Builder#action` 的空白判断改为直赋 → `AssertionError: 空串 desc 应归一为 null，不得留空串 expected null, but was:<>`（`ManualOverloadTest.java:263`），还原后 `118 / 0 / 0` |
| AC-23 `G-03` 非空心 | ① `assertEquals(1, INTERNAL_FRAMEWORK_ALLOWED.size())`；② 扫描 `main` 下非 `aifei/` 文件的 `cn.aifei.` 出现位置（剥离注释后），组装 `文件 -> 前缀` 集合，`assertEquals(EXPECTED_INTERNAL_FRAMEWORK_POINTS, observed)` | 通过；且反证成立：注入 `import cn.aifei.aop.Aop;` 到 `internal/AuditSpi.java` → `expected:<[internal/SafeInvoker.java -> cn.aifei.log.]> but was:<[internal/AuditSpi.java -> cn.aifei.aop.Aop, ...]>`（`ArchitectureBoundaryTest.java:149`），移除后 15 / 15 全绿 |
| AC-40 终端 7 子项 | 7 个子项逐个断言非空 + 长度一致 + `equals` + 逐字符相等；正常注入 0 告警 | `sevenTerminalItemsLandCharByChar` 通过 |
| AC-42 取值异常隔离 | 终端 / 入口取值器各抛一次 → 事件 1 条、字段 `null`、返回值不变、`count("warn") == 1`、告警文案标识注入点名 | 两条用例均通过 |
| AC-45 入口超长 / 上限非正 | 5000 字符 → `entry.length() <= 512`；上限 0 → 渠道保留、入口 `null`、`toString()` 无 `[args omitted]`（注解 + 手动两路） | 两条用例均通过 |
| AC-49 out 双开关 | 注解 `out=true` 与全局 `audit.out.enabled=true` 各自单独开启即采集；`audit.out.max-length=32` 时摘要 ≤ 32 且业务返回值仍为 10000 字符 | 三条用例均通过 |
| AC-50 三类返回值排除 | `File` / `byte[]` / `InputStream` 各产 1 条事件，`outSummary` 全为 `null`，返回值类型原样，0 告警 | 通过 |
| AC-51 容器只记规模 | `List(1000)` / 数组 1000 / `Map(500)` 摘要含 `size=…`、不含元素前缀、长度 ≤ 512 | 通过 |
| AC-52/53 扩展不可变 | 外部改原 map 后事件仍为原 2 条原值；`put` / `remove` / `clear` / `entry.setValue` 全抛 `UnsupportedOperationException`；未提供 / null / 空 map 均 `isEmpty()` | 五条用例均通过 |
| AC-56 20 字段 | 字段数 20、声明顺序与契约列表相等、getter 20 个、全 `final`、无 setter | `gettersAreExactlyTwentyInDeclarationOrder`、`everyFieldIsFinalAndNoSetterExists` 通过 |
| AC-57 两路径同源 | 注解路径与手动埋点逐项比对 20 字段（除 `elapsedMillis` / `argsSummary` 两处已声明差异），终端 7 子项与渠道 / 入口逐项相等 | 通过 |

### 5.1 三态矩阵逐格验证（AC-09 / 09b / 18 / 18b）

| 状态 | 注解路径 | 手动埋点 `record` | 模块日志 | 实测用例 |
| --- | --- | --- | --- | --- |
| ① 未启动 / `start()` 失败 | 不采集、不抛、返回值不变 | 抛 `AuditException`（含「插件未启动或已停止」） | 不记 | `ManualRecordTest#beforeStartManualRecordThrowsWhileAnnotationPathIsSilent`、`AcceptanceSupplementTest#ac09bFailedStartBehavesAsNotStarted` |
| ② 已启动、无 sink | 不构造事件、直接返回、返回值不变 | 静默返回、不抛 | `start()` 恰一条 warn，运行期不重复 | `ConfigAndLifecycleTest#a01...`、`SinkDeliveryTest#startedWithoutSinkCollectsNothingAndLogsNothing` |
| ③ 已停止 | 不产事件、返回值不变 | 抛 `AuditException` | 不记 | `ConfigAndLifecycleTest#a01...`（`stop()` 后两路径） |

> 口径说明：「不构造事件」在无 sink 时无可观测落点，故以「sink 计数为 0 + 无异常 + 返回值不变」间接判定；事件构造点本身由 `SafeInvoker.capture` 包裹，缺陷时只记日志不产事件（`IsolationTest` / 门禁 G-09 共同约束）。

---

## 6. 架构门禁 G-01 ~ G-15 实测结论

| 门禁 | 断言 | 实测 | 结论 |
| --- | --- | --- | --- |
| G-01 | 根包顶层 public 类型精确 4 个；`Result` 为嵌套枚举 | 文件名集合精确相等；4 类型 `isPublic`；`AuditEvent$Result` `isEnum` | 通过 |
| G-02 | `spi` 顶层 public 类型精确 3 个 | 集合精确相等 | 通过 |
| G-03 | `aifei` 包存在 Plugin/Interceptor；`cn.aifei.*` 出现位置集合**精确等于**「`aifei` 包 ∪ 唯一 `internal` 登记点」；白名单登记表 `size() == 1` | 两文件存在；`INTERNAL_FRAMEWORK_ALLOWED.size() == 1`；非 `aifei` 文件实测集合 == `{internal/SafeInvoker.java -> cn.aifei.log.}`（`TreeSet` 精确相等，非子集判定） | 通过（**反证可红**：临时给 `internal/AuditSpi.java` 加 `import cn.aifei.aop.Aop;` → `Tests run: 15, Failures: 1`，报 `expected:<[internal/SafeInvoker.java -> cn.aifei.log.]> but was:<[internal/AuditSpi.java -> cn.aifei.aop.Aop, internal/SafeInvoker.java -> cn.aifei.log.]>`；还原后 15 / 15 全绿） |
| G-04 | `main` 无 `java.sql.` | 0 命中 | 通过 |
| G-05 | `main` + `test` 无 `cn.aifei.vip.` | 0 命中 | 通过 |
| G-06 | `main` + `test` 无 13 个生态模块包引用 | 0 命中 | 通过 |
| G-07 | `main` 无线程 / 线程池 / 定时器 | 0 命中 | 通过 |
| G-08 | 脱敏截断唯一定义点（`length() >` / `substring(` / `"<masked>"` 只在 `Truncator`） | 仅 `internal/Truncator.java` 命中；`summary` / `out` / `truncate` 存在 | 通过 |
| G-09 | `catch (` 白名单（`SafeInvoker` / `AuditSpi` / `AuditCollector`）；`AuditCollector` 的 catch 200 字符内 `throw`；根包/spi/aifei 零 catch | 全部满足 | 通过 |
| G-10 | 无 `System.out` / `System.err` / `printStackTrace` | 0 命中 | 通过 |
| G-11 | 无 `org.slf4j.` / `log4j` / `logback` | 0 命中 | 通过 |
| G-12 | 公共面 import 仅 `java.` / `javax.` / `cn.hg.aifei.audit.`；存在 `AuditKit`；全模块无 `AuditUtil` | 全部满足 | 通过 |
| G-13 | demo 内 URL host 只能是 `127.0.0.1` / `localhost` | demo 目录存在并扫描；页面/JS/CSS 零外网 URL（仅版权注释与示例注释被剥离） | 通过 |
| G-14 | Java 8 兜底：`var` / `record` / `sealed` 用**语法模式**（`\bvar\s+标识符\s*=`、`\brecord\s+大写类名\s*\(`、`\bsealed\s+(class\|interface)\b`）+ 字面量 `"""` / `List.of(` / `Map.of(` / `Set.of(`；扫 `main` 与 `test` | 0 命中（语法模式避免误伤 `for (String record : RECORDS)`，非放宽） | 通过 |
| G-15 | 时钟 / 事件号 / 配置键 / 注解读取唯一定义点 | `System.nanoTime`、`currentTimeMillis` → `Clock`；`UUID` → `EventIds`；`"audit.` → `AuditConfig`；`getAnnotation(Audit.class)` → `AuditAnnotations` | 通过 |

> 门禁按 **15 个可执行用例**记录，与 `ArchitectureBoundaryTest` 的 15 个 `@Test` 一一对应。G-03 断言之二为白名单登记表 `size == 1`，断言之三为非 `aifei` 包文件的 `cn.aifei.*` 出现位置集合**精确等于** `{internal/SafeInvoker.java -> cn.aifei.log.}`，为集合相等判定。

---

## 7. 构建与环境自检（AC-24 / 25 / 26 / 27）

### 7.1 构建（AC-27）

命令（PowerShell，使用 `-f` 避免 `cd /d` 无效）：

```bat
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml clean verify
```

关键输出：

```text
[INFO] Tests run: 118, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time:  7.479 s
```

分模块结果：`AcceptanceSupplementTest 9`、`ActionTypeContractTest 7`、`AnnotationCollectTest 4`、`AnnotationScanTest 3`、`ArchitectureBoundaryTest 15`、`ArgumentResolutionTest 3`、`AuditEventModelTest 6`、`AuditEventTest 4`、`ConfigAndLifecycleTest 7`、`ContainerLookupTest 2`、`ExtensionsImmutabilityTest 5`、`InstanceConfigTest 5`、`InterceptorOrderTest 3`、`IsolationTest 5`、`ManualOverloadTest 6`、`ManualRecordTest 2`、`MaskingTest 5`、`OutSummaryTest 8`、`SinkDeliveryTest 5`、`TerminalAccessTest 10`、`TraceSupplierTest 4`。

### 7.2 依赖树（AC-24 / AC-25）

```bat
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml dependency:tree
```

关键行：

```text
io.github.gollyhu:aifei-audit:jar:1.0.0
+- cn.aifei:aifei:jar:1.1.2:provided
|  \- com.alibaba.fastjson2:fastjson2:jar:2.0.66:provided
\- junit:junit:jar:4.13.2:test
   \- org.hamcrest:hamcrest-core:jar:1.3:test
```

结论：零第三方 compile/runtime；`aifei` 为 provided 且其传递依赖同为 provided；test scope 仅 JUnit + Hamcrest，**无任何日志绑定**；无 `aifei-db`。

### 7.3 class major（AC-26）

命令（PowerShell，对 `target/classes` 逐类 `javap -verbose`；`clean` 后无遗留脚本，故直接内联执行）：

```powershell
$root='d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\target\classes'
$classes = Get-ChildItem -Recurse -Path $root -Filter *.class
$r = foreach ($c in $classes) {
  $n = ($c.FullName.Substring($root.Length + 1)) -replace '\\','.' -replace '\.class$',''
  $o = & javap -verbose -classpath $root $n 2>$null | Select-String 'major version'
  "$n = $($o.Line.Trim())"
}
$r; "total: " + $r.Count; "major52: " + ($r | Where-Object { $_ -match 'major version: 52' }).Count
```

结果（36 行逐类输出，此处摘 `internal` 包 15 个顶层类型，其余为根包 / `spi` / `aifei` 与编译器生成的嵌套 / 匿名类）：

```text
...
cn.hg.aifei.audit.internal.AuditAnnotations = major version: 52
cn.hg.aifei.audit.internal.AuditCollector = major version: 52
cn.hg.aifei.audit.internal.AuditConfig = major version: 52
cn.hg.aifei.audit.internal.AuditErrors = major version: 52
cn.hg.aifei.audit.internal.AuditHolder = major version: 52
cn.hg.aifei.audit.internal.AuditInvocation = major version: 52
cn.hg.aifei.audit.internal.AuditRuntime = major version: 52
cn.hg.aifei.audit.internal.AuditScanner = major version: 52
cn.hg.aifei.audit.internal.AuditSpi = major version: 52
cn.hg.aifei.audit.internal.Clock = major version: 52
cn.hg.aifei.audit.internal.EventFactory = major version: 52
cn.hg.aifei.audit.internal.EventIds = major version: 52
cn.hg.aifei.audit.internal.ResultPolicy = major version: 52
cn.hg.aifei.audit.internal.SafeInvoker = major version: 52
cn.hg.aifei.audit.internal.Truncator = major version: 52
...
total: 36
major52: 36
```

结论：主 JAR 全部 36 个 class 的 `major version` 均为 **52**（Java 8），与 `target/aifei-audit-1.0.0-SNAPSHOT.jar` 内的 36 个 class 条目一致（jar 体积随构建时间戳浮动，不作判据）。

---

## 8. demo 实测（AC-30）

### 8.1 启动方式

```bat
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml install
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit-demo\pom.xml compile dependency:build-classpath "-Dmdep.outputFile=target/cp.txt"
java -Ddemo.config=app-config.txt -Dundertow.port=18160 -cp ".\target\classes;<cp.txt>" cn.hg.aifei.audit.demo.DemoApp
```

就绪探针：`GET /audit/demo/state` → 200，`Started in 0.82 s`（`sink=memory`，`sinks=[memory,console,mq]`，`config.argsEnabled=false / maxLength=512 / failFast=false / outEnabled=false / outMaxLength=512 / module=aifei-audit-demo / instance=audit-demo-01`，`delivered / memory / console / mq / mqConsumed` 计数全 0）。

页面与静态资源（本机加载，均 200）：

```text
/audit/demo/page           -> 200 len=9729
/assets/css/audit-demo.css -> 200 len=11874
/assets/js/audit-demo.js   -> 200 len=19365
```

零外网：`src/main/webapp/**` 与 demo 源码中无任何外网 URL（G-13 实测通过）；页面资源引用为站内相对路径 `/assets/...`，无 CDN、无构建工具。事件视图 `feed/EventFeed#view` 平铺 **20 个标准字段 + 展示序号 `seq`**（`terminal` 展开为 7 个子项、`access` 展开为渠道 `code()` + 入口、`extensions` 为只读映射）。

### 8.2 8 场景实测记录

| # | 场景 | 触发 | 关键响应摘要 | 结论 |
| --- | --- | --- | --- | --- |
| 0 | 空态（场景 7 前置） | `GET /reset` | `seq=0`、`events=[]`；sink 计数同时归零；页面含占位文案「还没有采集到事件」 | 通过 |
| 1 | 注解采集 + 未标注对照 | `GET /annotated` ×2、`GET /unannotated` ×1 | 事件 +2；`action=order.cancel`、`actionType=OTHER`（注解未声明 `type`，兜底「其他」）、`module=aifei-audit-demo`、`desc=取消订单`、`result=SUCCESS`、`elapsedMillis` 0~1（≥0）；`terminal` 七子项为 `127.0.0.1 / Chrome / 131.0 / Windows 11 / demo-device / 1.0.0 / aifei-audit-demo`，`access=WEB_CONSOLE + /audit/demo`，`serverInstance=audit-demo-01`，`extensions={}`；未登录（Sa-Token 无会话）时 `actorId` / `actorName` 为空（null 键省略，`SaTokenActorProvider` 按未登录返回 null）；未标注动作返回 `no-audit-1` 且事件不增 | 通过 |
| 2 | 手动埋点 | `GET /manual?times=3` | `recorded=3`，事件 +3；`action=order.batch`、`desc=批量任务项`、`target=item-1/2/3`、`elapsedMillis=0`，形状与场景 1 一致 | 通过 |
| 3 | 脱敏前后对照 | `GET /masked?keep=VISIBLE-OK&secret=SECRET-XYZ` / `GET /masked/off?...` | 前者 `argsSummary=#0=VISIBLE-OK;#1=<masked>`（不含 `SECRET-XYZ`）、`recordArgs=true`；后者无 `argsSummary` 键（null）、`recordArgs=false` | 通过 |
| 4 | 落点切换 | `GET /sink/switch?name=console\|mq\|memory` | console：`sink=console`，console 计数 0→1、memory 不变；mq：mq 0→1 且 `mqConsumed` 0→1；非法名 → `code=400, msg=未知落点: nope`；可切回 memory | 通过 |
| 5 | 业务异常失败事件 | `GET /failure` + `GET /failure/evidence` | `/failure` 为 HTTP 200 + `{"code":20000,"msg":"服务端错误"}`（语义由业务码承载）；evidence：`thrown.type=java.lang.IllegalStateException`、`thrown.message=order-cancel-rejected`、`thrown.sameInstance=true`；`lastFailure.result=FAILURE`、`errorCode=java.lang.IllegalStateException`、`errorMessage=order-cancel-rejected` | 通过 |
| 6 | `traceId` 关联 | `GET /annotated` + `GET /events` | 触发请求返回的 `traceId`（如 `acc7f71b70224693ba9e7f1ba23f014f`）与该请求所产事件的 `traceId` 逐字符相等；`state.traceId` 为当次轮询请求自身的链路标识，与历史事件不同属正常 | 通过 |
| 7 | 空态 | `GET /reset` | `seq=0`、`events=[]`；列表占位文案可见，不残留上次数据 | 通过 |
| 8 | 错误态（sink 抛异常） | `GET /sink/fail?on=true` + `GET /annotated` | `sinkFailMode=true`；业务返回 `cancelled-6`（未变）；`delivered` 0→1、`memory` 0、`events=[]`（事件列表不新增）；页面含「异常被吞掉并记一条模块日志，业务返回值不变」提示 | 通过 |

> 场景 8 的「记一条模块日志」有两层证据：
> ① **单元层**：`SinkDeliveryTest#failingSinkIsSwallowedWithExactlyOneWarning` 以 `RecordingLogFactory.count("warn") == 1` 精确判定；
> ② **demo 控制台**：按 `GET /reset` → `GET /sink/fail?on=true` → `GET /annotated` 实测，`state` 显示 `delivered=1 / memory=0`（事件已交付但落点失败）、业务返回值未变，控制台出现**恰好 1 条** WARN：
>
> ```text
> 11:57:06.698 WARN  [cn.hg.aifei.audit.internal.SafeInvoker] - [aifei-audit] 落点交付失败，已按失败隔离吞掉: java.lang.IllegalStateException: demo-sink-failure
> ```
>
> 控制台输出取自 **18161** 端口的独立实例。

### 8.3 进程清理

8 场景在 **18161** 端口的独立实例上复核（18160 已有实例在跑，未干扰），结束后按端口结束进程并复核：

```text
stop: cn.hg.aifei.audit.demo.DemoApp（18161）
port 18161: 无 LISTENING（仅 TIME_WAIT 残留）
```

> 测试结束后无实测启动的 `DemoApp` 进程残留。

---

## 9. 遗留风险与未覆盖项

| 编号 | 事项 | 影响 | 建议 / 责任 |
| --- | --- | --- | --- |
| RS-01 | 门禁 G-03 白名单曾存在被拓宽风险 | 已收敛：`internal` 框架引用只剩 `SafeInvoker → cn.aifei.log.`，白名单登记表 `size() == 1` | 门禁已变严：白名单 `size() == 1` + 出现位置集合精确相等，反证可红（注入 `cn.aifei.aop.Aop` → `Failures: 1`）。无后续动作 |
| RS-02 | G-13 协议相对 URL 可绕过（已修复） | 门禁可绕过面；实测 demo 静态资源无协议相对引用 | 已加协议相对 URL 正则 `(?<!:)//host`，与 http(s) 分支同判据；反证注入 `//cdn.example.com/x.js` 变红、还原后全绿 |
| RS-03（非缺陷） | demo JSON 省略 null 字段：`EventFeed` 视图含 20 个标准字段，fastjson2 默认 writer 不输出 null，实际响应常缺 `actorId / actorName / target / argsSummary / outSummary / errorCode / errorMessage` 等键（`terminal`、`access`、`serverInstance`、`extensions` 在有值 / 空 map 时仍出现） | 页面按「键缺失 == null」渲染（`undefined` 与 `null` 同处理为 `-`），8 场景与字段语义均不受影响；问题在字段示例字面而非实现 | 非缺陷：fastjson2 `2.0.66` 实测值为 `null` 的键不出现，无需改 demo |
| RS-04 | demo 控制台需能看到模块 WARN | 演示者需要看到「一条模块日志」 | demo 已提供 `aifei-audit-demo/src/main/resources/log4j2.xml`（`cn.hg.aifei.audit` 放开到 WARN、根 logger 保持 ERROR、纯控制台 appender、无外网），实测见 §8.2（恰 1 条 WARN）；模块侧由单测精确断言 |
| RS-05 | AC-09「不构造事件」无直接观测点（无 sink 时事件不落地） | 判定依赖「计数 0 + 无异常 + 返回值不变」的间接组合 | 如需直接证明，可在测试中注入事件构造计数桩（需模块暴露构造点，属 P1） |
| RS-06 | AC-26 的 `javap` 与 AC-30 的 demo 实测不在 `mvn test` 内 | 属发布前自检项，长期依赖人工/脚本执行 | 已在本报告固化命令与结果；建议纳入发布检查清单 |
| RS-07 | AC-04 的「要素」计数与 20 个 getter 的口径差异 | 不影响断言完整性（按 getter 与终端子项逐项断言，覆盖更全） | 按 getter 逐项断言，覆盖更全 |
| RS-08 | `terminal` 的 7 个子项不做截断 | 接入方注入超长 User-Agent / 设备标识时原样落进事件，事件体积完全由接入方决定 | 由接入方在 supplier 内自行收敛；模块不做二次截断，避免在唯一摘要实现之外产生第二处截断点 |
| RS-09 | `access.entry` 复用 `audit.args.max-length` | 该上限被设为 0 时，入口归一为 `null`，同一次采集里入参摘要也只剩占位符 `[args omitted]`，两处会一起退化 | 需要「入口可见 + 入参不可见」时，用 `audit.args.enabled=false` 关闭入参而非把上限设为 0；后续若确需独立上限再拆键 |
| RS-10 | `AuditKit` 的失败重载不携带 `extensions` | 失败事件无法挂业务私有维度（异常 / 错误码重载签名均无扩展入参） | 需要为失败事件挂维度时，改用「成功重载 + 结果语义」表达，或后续追加带 `extensions` 的失败重载（属 API 追加，非本期范围） |
| RS-11 | `extensions` 既不脱敏也不截断 | 业务放入明文密码 / 证件号等敏感原文会原样进入事件与 `toString()` | 由业务自负：模块只在契约层声明该边界，不做键名校验、不做脱敏，消费方须自行约束入参内容 |
| RS-12 | `desc` 空白归一（空串 / 纯空格 → `null`）的用例兜底 | 规则单点实现在 `EventFactory.Builder#action`（`desc == null \|\| desc.trim().isEmpty()`），注解路径与手动埋点共用 | **已闭环**：由 `ManualOverloadTest#blankDescIsNormalizedToNull` 覆盖（空串与纯空格各 1 条事件、`getDesc() == null`）；反证去掉该判断即变红。无后续动作 |

**未覆盖项**：无 P0/P1 功能缺口。P1 能力（异步投递、重试、采样、多实现分发等）不在本期范围，未设计用例。

---

## 10. 复现命令

```bat
rem 1) 模块全量（118 例）
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml clean verify

rem 2) 依赖树
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml dependency:tree

rem 3) class major：构建后对 target/classes 下每个 class 批量 javap（脚本见 §7.3）
rem    javap -verbose -classpath target\classes <全限定类名> | findstr "major version"
rem    实测 36 个 class 全为 52

rem 4) demo（端口 18160；若被占用可改 -Dundertow.port=18161 并在响应侧同步端口）
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml install
cd /d d:\WorkspaceIdea\aifei-eco-modules\aifei-audit-demo
start-demo.bat

rem 5) demo 结束后释放端口（PowerShell）
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 18160 -State Listen | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }"
```

---
