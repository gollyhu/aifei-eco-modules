# 测试报告：aifei-audit

> 被测版本：1.0.0-SNAPSHOT｜用例实测：2026-12-10
> 被测对象：`io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT`（模块，7 分类分组事件模型：7 个分组成员 + 20 个扁平委托 getter） + `aifei-audit-demo`（示例工程，端口 18160）


---

## 1. 结论摘要

**结论：通过，维持放行。** 功能 / 门禁 / 构建 / demo 四层全部实测通过，无源码缺陷项；门禁 `G-03` 白名单为**精确 1 条**（仅 `internal/SafeInvoker.java -> cn.aifei.log.`），反证有效。其余为低风险说明，见 §9。

| 项 | 结果 |
| --- | --- |
| 用例总数 | **121**（21 个测试类） |
| 通过 / 失败 / 跳过 | **121 / 0 / 0** |
| `mvn -o clean verify` | **BUILD SUCCESS**（0 failure / 0 error，耗时 7.470 s） |
| AC 覆盖 | AC-01 ~ AC-59 全部有承载用例（AC-32 随 `client` 删除注销），见 §4 |
| 架构门禁 G-01~G-15 | **15 / 15 通过** |
| 契约形状（AC-56） | 反射核对：`AuditEvent` 声明字段 **7**、public getter **26**（20 扁平 + 6 分组）、唯一构造器 **7 参**；`getArgsSummary` 已不存在 |
| `inSummary` 改名 | 全仓代码侧（`src/` + `aifei-audit-demo/src/`）0 处旧名残留；落库列名 `in_summary` 与 `out_summary` 对称 |
| 反证（门禁 / 码值快照 / 委托错序是否空心） | 三处均**变红后又还原**：`G-03` 注入 `cn.aifei.aop.Aop` → `Failures: 1`；`Channel.SCHEDULER` 改名 `SCHEDULER_V2` → `Failures: 1`；`AuditEvent#getActorId()` 改委托 `actor.getActorName()` → `Failures: 2`。均按 SHA256（`75db31d…dccd2` / `99a1eb1…72fca`）还原后 `121 / 0 / 0` 全绿；失败消息全文见 §5、§6 |
| 依赖树（AC-25） | 仅 `aifei:provided` + `junit:test`，零第三方 compile/runtime，test 无日志绑定 |
| class major（AC-26） | 主 JAR **42 个 class 全部 52** |
| demo 8 场景（AC-30） | **8 / 8 通过**，页面与静态资源零外网 host，实测实例（18160）已停止、无残留 |
| demo 控制台 WARN（RS-04） | **已复验通过**：`log4j2.xml` 生效，sink 抛异常时控制台出现**恰 1 条** `WARN [cn.hg.aifei.audit.internal.SafeInvoker] - [aifei-audit] 落点交付失败，已按失败隔离吞掉` |


---

## 2. 测试分层（四层）

> `L1 单元`（AnnotationCollect / ManualRecord / Masking / Isolation / SinkDelivery / TraceSupplier / AuditEvent / AuditEventModel / ActionTypeContract / TerminalAccess / OutSummary / ExtensionsImmutability / InstanceConfig / ManualOverload）→ `L2 装配与生命周期`（ConfigAndLifecycle：三态 / 半装配 / 幂等）→ `L3 架构门禁`（ArchitectureBoundaryTest：G-01 ~ G-15）→ `L4 构建与 demo 实测`（mvn verify / dependency:tree / javap / 8 场景 HTTP）

| 层 | 目的 | 手段 | 命令 / 入口 |
| --- | --- | --- | --- |
| L1 单元 | 逐条固化 AC 的行为断言（采集 / 脱敏 / 隔离 / 交付 / 7 分类分组事件模型） | JUnit4 + `AuditHolder` 直装快照，按 `routes.scan` 真实形态构造框架 `Invocation` 驱动 `AuditInterceptor`（编排经 `internal/AuditInvocation` 端口，测试侧仍用框架 `Invocation` 与真实形态同源） | `mvn -o -f aifei-audit\pom.xml test` |
| L2 装配生命周期 | 三态矩阵、半装配、配置校验、幂等 | `AuditPlugin.start()/stop()` + `RecordingLogFactory` | 同上 |
| L3 架构门禁 | 公共面 / 依赖边界 / 唯一定义点 / Java 8 | 源码文本扫描（先剥离注释）+ 反射 | 同上（`ArchitectureBoundaryTest` 须在模块根执行） |
| L4 构建与 demo | AC-24/25/26/27/30 的命令级与端到端判定 | `dependency:tree`、`javap -verbose`、真实启动 demo 走 8 场景 | 见 §7、§8 |

**测试纪律**：Java 8 语法；test scope 未引入任何日志绑定；每类 `@BeforeClass` 装 `RecordingLogFactory`、`@AfterClass` 还原；无秒级 `Thread.sleep`（并发用例用 `CountDownLatch` + 5/10 秒上限）；测试源码零 `cn.hg.aifei.trace.*` 等生态模块引用（G-06 同约束 test）。

---

## 3. 用例统计

| 测试类 | 用例数 | 承载范围 |
| --- | --- | --- |
| `AnnotationCollectTest` | 4 | AC-01 / 02 / 03 / 21 |
| `AuditEventTest` | 6 | AC-04（20 个扁平 getter 全要素）/ 05 / 06 / 13（toString）+ 扁平 getter 委托一致性、6 分组 null 拒绝 |
| `AuditEventModelTest` | 7 | AC-33 / 34 / 56 / 58（7 字段 + 26 getter + 扁平签名不变） |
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
| **合计** | **121** | — |


---

## 4. AC ↔ 用例 ↔ 结果（AC-01 ~ AC-59 全覆盖）

共 64 行：AC-01 ~ AC-59 共 59 条，另有 AC-09b / AC-17a / AC-17b / AC-18b / AC-38b 五个判定子项；其中 **AC-32 已注销**（`client` 字段删除，其「来源标识」职责由 AC-40 / AC-41 / AC-42 承接），实际判定项 63 条，全部通过。

| AC | 判定要点 | 承载用例（类#方法） | 结果 |
| --- | --- | --- | --- |
| AC-01 | 未标注 0 条；同批次标注恰 1 条 | `AnnotationCollectTest#unannotatedMethodProducesNoEventWhileAnnotatedProducesOne` | 通过 |
| AC-02 | 正常返回 1 条成功事件；操作人取 provider 值、耗时 ≥ 0、错误码/消息为空 | `AnnotationCollectTest#successEventCarriesActorAndNoError` | 通过 |
| AC-03 | 异常 → 1 条失败事件（错误码含类型名、消息含原文）；`assertSame` 原异常重抛 | `AnnotationCollectTest#failureEventIsRecordedAndBusinessExceptionIsRethrown` | 通过 |
| AC-04 | 20 个扁平 getter 与 7 个终端子项逐项可断言 | `AuditEventTest#eventExposesAllFieldsThroughGroups`（构造层 20 要素）<br/>`AcceptanceSupplementTest#ac04AnnotationPathFillsEveryElement`（采集层全要素）<br/>`AcceptanceSupplementTest#ac04ArgumentSummaryFollowsRecordingSwitch`（开关取值） | 通过 |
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
| AC-26 | 主 JAR 全部 class major == 52；源码无 Java 8 后语法 | `#g14Java8SourceConstraints` + `javap -verbose`（42/42 = 52） | 通过 |
| AC-27 | 模块内 `mvn clean verify` 0 failure / 0 error | 真实构建：121 例 0 failure / BUILD SUCCESS | 通过 |
| AC-28 | 脱敏截断与失败隔离各只在一处实现；无 `System.out/err`/`printStackTrace`/日志绑定 | `#g08MaskingAndTruncationHaveSingleDefinitionPoint`、`#g09CatchIsLimitedToRegisteredIsolationPoints`、`#g10NoStandardOutput` | 通过 |
| AC-29 | `@Audit` 属性（`action` / `desc` / `args` / `mask` / `type` / `out`）运行期可读；空 `action` → `start()` 失败且消息含 `全限定类名#方法名`；无半装配 | `ConfigAndLifecycleTest#c01EmptyActionFailsStartAndReportsSignature`（另含 `d01ScanRangeIsMandatory`、`e01DisabledPluginInstallsNoSnapshot`）<br/>`AcceptanceSupplementTest#ac29AnnotationExposesFourRuntimeReadableAttributes` | 通过 |
| AC-30 | 18160 可启动、8 场景可见、页面与源码零外网 host | `ArchitectureBoundaryTest#g13DemoIsOffline` + demo 8 场景实测（§8） | 通过 |
| AC-31 | 存在 `AuditKit`，全模块无 `AuditUtil` | `ArchitectureBoundaryTest#g12PublicSurfaceIsImplementationFreeAndNamingIsEnforced` | 通过 |
| AC-32 | 客户端标识（`client` 字段 / `audit.client.enabled` / 客户端 supplier 注入点） | **已注销**：来源信息统一由 `terminal` + `access` 承载，职责由 AC-40 / AC-41 / AC-42 承接 | 不适用 |
| AC-33 | 事件无 `getClient`（也无 `client` 字段）；`toString()` 无 `client=` 段；装配入口无客户端 supplier | `AuditEventModelTest#clientSurfaceIsCompletelyRemoved`<br/>`AuditEventModelTest#toStringCarriesNoClientSegment` | 通过 |
| AC-34 | 主源码无客户端键名 / 客户端取值 API 残留；配置中残留 `audit.client.enabled` 按未知键忽略，不校验、不启动失败 | `AuditEventModelTest#mainSourcesHaveNoResidualClientSurface`<br/>`ConfigAndLifecycleTest#b02OutMaxLengthFailsWhileInstanceIsNormalized`（残留键忽略分支） | 通过 |
| AC-35 | 既有 AC-01 ~ AC-21、AC-24 ~ AC-31 全量回归通过，仅 AC-32 注销 | 全量回归：21 个测试类 121 例 0 failure（`mvn -o clean verify`）；逐条承载见 AC-01 ~ AC-31 各行 | 通过 |
| AC-36 | 注解显式声明的 `actionType` 逐字符落到事件，`action` 码不被改写，返回值不变 | `ActionTypeContractTest#explicitAnnotationTypeLandsVerbatim` | 通过 |
| AC-37 | 未声明 `actionType` → 兜底 `OTHER`；`action="login"` 不被推导为登录；无告警 | `ActionTypeContractTest#missingAnnotationTypeFallsBackToOtherWithoutDerivation` | 通过 |
| AC-38 | 动作类型枚举恰 11 个常量并覆盖全部标准动作；每个常量 `code()` 唯一非空白、`label()` 非空白 | `ActionTypeContractTest#actionTypeIsClosedSetOfElevenConstants`<br/>`ActionTypeContractTest#actionTypeCodesAreUniqueAndLabelsNonBlank` | 通过 |
| AC-38b | 码值快照：`Result` 2 + `ActionType` 11 + `Channel` 8 = **21** 个 `code()` 逐字锁定，且同枚举内码值互不重复（常量数 = 去重后码值数） | `ActionTypeContractTest#codeValuesAreSnapshotLocked` | 通过（**反证可红**：临时把 `Channel.SCHEDULER` 改名 `SCHEDULER_V2` → `ComparisonFailure: 渠道码值必须逐字锁定 expected:<SCHEDULER[]> but was:<SCHEDULER[_V2]>`；还原后全绿） |
| AC-39 | 手动埋点：显式重载按入参落值、旧重载兜底 `OTHER` 且扩展为空；`type` 为 null 先抛参数异常不产事件；空白 `desc` 归一为 `null`（不留空串）；与注解路径同类型同 sink | `ManualOverloadTest#explicitTypeOverloadsLandDeclaredValues`<br/>`ManualOverloadTest#legacyOverloadsFallBackToOtherWithEmptyExtensions`<br/>`ManualOverloadTest#nullTypeIsRejectedByExplicitOverloads`<br/>`ManualOverloadTest#annotationPathExtensionsAreAlwaysEmpty`<br/>`ManualOverloadTest#blankDescIsNormalizedToNull` | 通过 |
| AC-40 | 注入的终端 7 个子项（IP / 浏览器 / 浏览器版本 / 操作系统 / 设备标识 / 客户端版本 / UA）逐字符相等，无告警 | `TerminalAccessTest#sevenTerminalItemsLandCharByChar` | 通过 |
| AC-41 | 未注入终端 / 入口时 `terminal` 与 `access` 均为 `null`（不造空对象），不抛错、不告警 | `TerminalAccessTest#uninjectedTerminalAndAccessStayNull`<br/>`TraceSupplierTest#uninjectedTerminalAndAccessStayNull` | 通过 |
| AC-42 | 取值器抛异常 → 事件照出 1 条、字段 `null`、返回值不变、恰一条 warn；主源码无 HTTP 客户端类型（`java.net.URL` / `HttpURLConnection` / `Socket`）/ Servlet / `getHeader(` | `TerminalAccessTest#throwingTerminalSupplierKeepsEventWithOneWarning`<br/>`TerminalAccessTest#throwingAccessSupplierKeepsEventWithOneWarning`<br/>`TerminalAccessTest#mainSourcesHaveNoHttpReads` | 通过 |
| AC-43 | 渠道 `code()` / `label()` 正确（开放 API），入口逐字符相等 | `TerminalAccessTest#channelCodeAndLabelWithEntryVerbatim` | 通过 |
| AC-44 | 渠道枚举恰 8 个常量，`code()` 唯一非空白、`label()` 非空白 | `TerminalAccessTest#channelEnumHasEightUniqueCodeConstants` | 通过 |
| AC-45 | 未注入 → `null`；空白入口归一 `null`（渠道保留，channel 为 null 被拒）；入口 5000 字符截断到 ≤ 512、不抛错；上限非正时入口归一 `null` 且不出现入参占位符（注解 / 手动两路） | `TerminalAccessTest#blankEntryIsNormalizedToNull`<br/>`TerminalAccessTest#longEntryIsTruncatedToSummaryLimit`<br/>`TerminalAccessTest#nonPositiveLimitDropsEntryWithoutPlaceholder` | 通过 |
| AC-46 | 配置 `audit.instance` 值逐字符落到事件，同一实例多次采集一致 | `InstanceConfigTest#instanceLandsVerbatimAndStaysStable` | 通过 |
| AC-47 | 未配置 / 空白 → 本机主机名（解析不到为 `null`）且不启动失败、无告警；两次启动不串值；配置在 `start()` 期快照，运行期不重读 | `InstanceConfigTest#unconfiguredInstanceFallsBackToHostName`<br/>`InstanceConfigTest#blankInstanceFallsBackToHostNameAndStartupSucceeds`<br/>`InstanceConfigTest#separateStartupsDoNotCrossContaminate`<br/>`InstanceConfigTest#configurationIsSnapshottedAtStart` | 通过 |
| AC-48 | 默认关闭 → `outSummary` 为 `null`、`toString()` 无返回值原文（非「先拼后清空」）；失败路径亦为 `null` | `OutSummaryTest#defaultOffKeepsOutSummaryNullAndToStringClean`<br/>`OutSummaryTest#failedBusinessCallHasNullOutSummary` | 通过 |
| AC-49 | `@Audit(out=true)` 或全局开关任一开启即采集（OR），摘要长度受 `audit.out.max-length` 约束且不影响业务返回值 | `OutSummaryTest#annotationSwitchEnablesOutSummary`<br/>`OutSummaryTest#globalSwitchEnablesOutSummary`<br/>`OutSummaryTest#configuredOutMaxLengthIsHonoured` | 通过 |
| AC-50 | 文件 / 二进制 / 流三类不记内容（`outSummary` 为 `null`），返回值类型原样、不抛错、无告警 | `OutSummaryTest#fileBinaryAndStreamAreExcluded` | 通过 |
| AC-51 | 集合 / 数组 / 映射只记规模（`size=1000` / `size=500`）且不含元素文本；10000 字符截断到 ≤ 512；截断 / 脱敏仍为唯一定义点 | `OutSummaryTest#collectionArrayAndMapOnlyRecordSize`<br/>`OutSummaryTest#longReturnValueIsTruncated`<br/>`ArchitectureBoundaryTest#g08MaskingAndTruncationHaveSingleDefinitionPoint` | 通过 |
| AC-52 | 防御性拷贝：外部改 / 增 / 删原 map 不影响已交付事件 | `ExtensionsImmutabilityTest#mutatingSourceMapDoesNotAffectDeliveredEvent` | 通过 |
| AC-53 | `put` / `remove` / `clear` / `entry.setValue` 一律抛不支持操作异常；字段 `final`；未提供 / null / 空 map 均为空 map；空白键值丢弃 | `ExtensionsImmutabilityTest#writeOperationsOnDeliveredMapAreRejected`<br/>`ExtensionsImmutabilityTest#missingOrEmptyExtensionsBecomeEmptyMap`<br/>`ExtensionsImmutabilityTest#blankKeysAndValuesAreDiscarded`<br/>`ExtensionsImmutabilityTest#allBlankEntriesDegradeToEmptyMap` | 通过 |
| AC-54 | `Result` 两常量 `code()` 为 `SUCCESS` / `FAILURE`、`label()` 为中文，`isFailure()` 语义不变 | `ActionTypeContractTest#resultCodesAndFailureSemantics` | 通过 |
| AC-55 | 全部嵌套枚举（`Result` / `ActionType` / `Channel`）逐个常量 `code()` 唯一非空白、`label()` 非空白 | `ActionTypeContractTest#everyNestedEnumExposesCodeAndLabel` | 通过 |
| AC-56 | 字段级 getter 恰 20 个且与字段清单编号 1~20 逐项对应；另有恰 6 个分类访问器（`getIdentity` / `getActor` / `getActionInfo` / `getSource` / `getOutcome` / `getParams`），分类视图取值与扁平 getter 恒等，`getAction()` 返回 `String`、`getResult()` 返回 `Result`；7 个分组成员字段全 `final`、无 setter | `AuditEventModelTest#gettersAreExactlyTwentySixInDeclarationOrder`<br/>`AuditEventModelTest#flatGetterSignaturesAreUnchanged`<br/>`AuditEventModelTest#everyFieldIsFinalAndNoSetterExists`<br/>`AuditEventTest#flatGettersDelegateToGroups` | 通过 |
| AC-57 | 注解路径与手动埋点 20 个字段取值规则一致（除 `elapsedMillis` 与入参 / 返回值摘要来源两处已声明差异），6 个分类视图口径同样一致（分组不引入路径差异），同 sink、同事件类型、事件号各自唯一 | `ManualOverloadTest#annotationAndManualEventsShareTwentyFieldOrigins` | 通过 |
| AC-58 | 事件不可变：7 个分组成员字段全 `final` 且无 setter，反射置值一律被拒，`extensions` 无「活视图」，20 要素经扁平 getter 只读 | `AuditEventModelTest#reflectionCannotWriteAnyField`<br/>`ExtensionsImmutabilityTest#writeOperationsOnDeliveredMapAreRejected` | 通过 |
| AC-59 | 落库口径：入参摘要列名为 `in_summary`、返回值摘要列为 `out_summary`（二者对称），入参摘要列不保留旧列名、不做新旧双列并存；列集合恒 20 列、与字段清单一一对应；模块不建表 | 契约核对：`design.md` §3.1 字段表 / 落库列口径与本报告 §4 字段语义比对（消费方侧约定，模块无建表实现，故无单测） | 通过 |

---

## 5. 重点复核项实测

| 复核项 | 实测结论 |
| --- | --- |
| AC-13 `toString()` 真覆写 | `AuditEvent#toString` 由自身声明；输出含事件号 + 动作码、不含 `SECRET-XYZ` |
| AC-14 0-based | `mask={1}` 摘要 `#0=VISIBLE-OK;#1=<masked>`；`mask={0}` 为 `#0=<masked>` 且含 `VISIBLE-OK`；两条通过 |
| AC-29 空 action | `start()` 抛 `AuditException`，消息含 `cn.hg.aifei.audit.ConfigAndLifecycleTest$EmptyActionService#run`；`AuditHolder.snapshot() == null`；合法扫描类可再启动 |
| AC-38b 码值快照（21 条） | 21 条 `code()` 逐字比对，常量数 = 数组长度、`HashSet.add` 逐个成功、去重后 size == 常量数；反证 `SCHEDULER_V2` → `expected:<SCHEDULER[]> but was:<SCHEDULER[_V2]>`（`ActionTypeContractTest.java:203`），还原后 `121 / 0 / 0` |
| AC-39 空白 `desc` 归一 | 空串与纯空格各 1 条、`getDesc()` 均 `null`；反证改直赋 → `AssertionError: 空串 desc 应归一为 null，不得留空串 expected null, but was:<>`（`ManualOverloadTest.java:263`），还原后 `121 / 0 / 0` |
| AC-23 `G-03` 非空心 | ① `INTERNAL_FRAMEWORK_ALLOWED.size() == 1`；② 剥离注释后 `main` 非 `aifei/` 文件的 `文件 -> 前缀` 集合精确相等。反证：注入 `Aop` → `expected:<[internal/SafeInvoker.java -> cn.aifei.log.]> but was:<[internal/AuditSpi.java -> cn.aifei.aop.Aop, ...]>`（`ArchitectureBoundaryTest.java:149`），移除后 15 / 15 全绿 |
| AC-56 契约形状 | 7 字段（`identity` / `actor` / `actionInfo` / `source` / `outcome` / `params` / `extensions`）声明顺序与契约一致；`get` 前缀零参方法 **26** 个（20 扁平 + 6 分组）；20 个扁平 getter 返回类型逐个核对（`getAction`→`String`、`getResult`→`Result`、`getExtensions`→`Map`、`getOccurredAt` / `getElapsedMillis`→`long`），`getArgsSummary` 取不到 |
| AC-56 委托恒等 | 20 要素取互不相同值（`action-code-9` / `actor-7` …），逐项 `getXxx() == get<Group>().getXxx()`；`toString()` 含 `inSummary=`、不含 `Identity{`；反证 `AuditEvent#getActorId()` 改委托 `actor.getActorName()` → `Failures: 2`（`expected:<[a]lice> but was:<[A]lice>`、`expected:<[actor-7]> but was:<[Actor Seven]>`），按 SHA256（`99a1eb1…72fca`）还原后 121 / 0 / 0 |
| AC-56 分组 null 拒绝 | 6 分组逐一置 null 抛 `IllegalArgumentException`，消息「<分组名> 不能为 null」；多组同 null 时顺序 `Identity → Actor → ActionInfo → Source → Outcome → Params`（探针复验：6 组全 null → `identity`；`identity+actor` → `identity`；`actor+actionInfo` → `actor`；`actionInfo+source` → `actionInfo`；`source+outcome` → `source`；`outcome+params` → `outcome`） |
| `inSummary` 改名彻底性 | 全仓 grep `argsSummary\|args_summary\|getArgsSummary`：`src/`（main + test）与 `aifei-audit-demo/src/` **0 处残留**（唯一命中为 `AuditEventModelTest#flatGetterSignaturesAreUnchanged` 的「取不到即通过」断言）；文档侧仅 `AGENTS.md` 排他声明，属规范表述；demo 响应键实测 `inSummary`；`in_summary` / `out_summary` 对称 |
| `desc` 归一单点 | `ActionInfo` 构造器直赋不 trim，归一仅在 `EventFactory.Builder#action`；探针 `new ActionInfo(.., "  ", ..).getDesc()` 返回两个空格；`ManualOverloadTest#blankDescIsNormalizedToNull` 通过 |
| 其余复核项（逐条一次通过，断言语义见 §4） | AC-15 摘要 ≤ 512、上限 0 为 `[args omitted]`；AC-16 `count("warn") == 1`；AC-17a `assertSame(sinkThrown, caught)`、size == 1、`order.cancel`；AC-17b `assertSame(Service.thrown, caught)`、warn == 1；AC-06 4 × 25 次后 `events.size() == 100`、`ids.size() == 100`；AC-21 链首仍产 1 条 FAILURE；AC-22/23 文件名集合精确相等、四类型 `isPublic`、`spi` 3 个；AC-40 7 子项逐字符相等、0 告警；AC-42 1 条事件 + `warn == 1`；AC-45 5000 字符 ≤ 512、上限 0 时入口 `null`；AC-49 双开关各自生效、`max-length=32` 仍返回 10000 字符；AC-50 `File` / `byte[]` / `InputStream` 的 `outSummary` 全 `null`；AC-51 只记 `size=…`、≤ 512；AC-52/53 四种写操作抛 `UnsupportedOperationException`、空 map 均 `isEmpty()`；AC-57 20 字段一致（两处已声明差异） |

### 5.1 三态矩阵逐格验证（AC-09 / 09b / 18 / 18b）

| 状态 | 注解路径 | 手动埋点 `record` | 模块日志 | 实测用例 |
| --- | --- | --- | --- | --- |
| ① 未启动 / `start()` 失败 | 不采集、不抛、返回值不变 | 抛 `AuditException`（含「插件未启动或已停止」） | 不记 | `ManualRecordTest#beforeStartManualRecordThrowsWhileAnnotationPathIsSilent`、`AcceptanceSupplementTest#ac09bFailedStartBehavesAsNotStarted` |
| ② 已启动、无 sink | 不构造事件、直接返回、返回值不变 | 静默返回、不抛 | `start()` 恰一条 warn，运行期不重复 | `ConfigAndLifecycleTest#a01...`、`SinkDeliveryTest#startedWithoutSinkCollectsNothingAndLogsNothing` |
| ③ 已停止 | 不产事件、返回值不变 | 抛 `AuditException` | 不记 | `ConfigAndLifecycleTest#a01...`（`stop()` 后两路径） |

> 口径：「不构造事件」在无 sink 时无可观测落点，故以「sink 计数为 0 + 无异常 + 返回值不变」间接判定；事件构造点本身由 `SafeInvoker.capture` 包裹，缺陷时只记日志不产事件（`IsolationTest` / 门禁 G-09 共同约束）。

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

> 门禁记为 **15 个可执行用例**，与 `ArchitectureBoundaryTest` 的 15 个 `@Test` 一一对应。G-03 断言之二为白名单 `size == 1`，断言之三为非 `aifei` 包文件 `cn.aifei.*` 出现位置集合**精确等于** `{internal/SafeInvoker.java -> cn.aifei.log.}`（集合相等，非子集）。G-01 的「4 个根包顶层类型」按**文件名口径**判定：6 个分类值对象 `Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params` 全是 `AuditEvent` 的 `public static` 嵌套类，编译后为 11 个 `AuditEvent$…` 嵌套 class（6 值对象 + `Result` / `ActionType` / `Channel` / `Terminal` / `Access`），根包顶层 class 仍恰 4 个（`Audit` / `AuditEvent` / `AuditException` / `AuditKit`），门禁口径未被稀释。

---

## 7. 构建与环境自检（AC-24 / 25 / 26 / 27）

### 7.1 构建（AC-27）

命令（PowerShell，使用 `-f` 避免 `cd /d` 无效）：

```bat
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml clean verify
```

关键输出：

```text
[INFO] Tests run: 121, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time:  7.470 s
```

逐类用例数见 §3（合计 121）。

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

结果（42 行逐类输出，此处摘 `internal` 包 15 个顶层类型，其余为根包 / `spi` / `aifei` 与编译器生成的嵌套 / 匿名类）：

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
total: 42
major52: 42
```

结论：主 JAR 全部 42 个 class 的 `major version` 均为 **52**（Java 8），与 `target/aifei-audit-1.0.0-SNAPSHOT.jar` 内的 42 个 class 条目一致（多出的 6 个是 `AuditEvent$Identity` / `$Actor` / `$ActionInfo` / `$Source` / `$Outcome` / `$Params` 嵌套值对象；jar 体积随构建时间戳浮动，不作判据）。

---

## 8. demo 实测（AC-30）

### 8.1 启动方式

```bat
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml install
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit-demo\pom.xml compile dependency:build-classpath "-Dmdep.outputFile=target/cp.txt"
java -Ddemo.config=app-config.txt -Dundertow.port=18160 -cp ".\target\classes;<cp.txt>" cn.hg.aifei.audit.demo.DemoApp
```

就绪探针：`GET /audit/demo/state` → 200，`Started in 0.77 s`（`sink=memory`，`sinks=[memory,console,mq]`，`config.argsEnabled=false / maxLength=512 / failFast=false / outEnabled=false / outMaxLength=512 / module=aifei-audit-demo / instance=audit-demo-01`，`delivered / memory / console / mq / mqConsumed` 计数全 0；两次独立启动分别 `0.77 s` / `0.85 s`）。

页面与静态资源（本机加载，均 200）：

```text
/audit/demo/page           -> 200 len=9729
/assets/css/audit-demo.css -> 200 len=11874
/assets/js/audit-demo.js   -> 200 len=19363
```

零外网：`src/main/webapp/**` 与 demo 源码中无任何外网 URL（G-13 实测通过）；页面资源引用为站内相对路径 `/assets/...`，无 CDN、无构建工具。事件视图 `feed/EventFeed#view` 平铺 **20 个标准字段 + 展示序号 `seq`**（`terminal` 展开为 7 个子项、`access` 展开为渠道 `code()` + 入口、`extensions` 为只读映射）。

### 8.2 8 场景实测记录

| # | 场景 | 触发 | 实测值 | 结论 |
| --- | --- | --- | --- | --- |
| 0 | 空态（场景 7 前置） | `GET /reset` | `seq=0`、`events=[]`；sink 计数同时归零；页面含占位文案「还没有采集到事件」 | 通过 |
| 1 | 注解采集 + 未标注对照 | `GET /annotated` ×2、`GET /unannotated` ×1 | 事件 +2；`action=order.cancel`、`actionType=OTHER`（注解未声明 `type`，兜底「其他」）、`module=aifei-audit-demo`、`desc=取消订单`、`result=SUCCESS`、`elapsedMillis` 0~1（≥0）；`terminal` 七子项 `127.0.0.1 / Chrome / 131.0 / Windows 11 / demo-device / 1.0.0 / aifei-audit-demo`，`access=WEB_CONSOLE + /audit/demo`，`serverInstance=audit-demo-01`，`extensions={}`；未登录（Sa-Token 无会话）时 `actorId` / `actorName` 为空（null 键省略，`SaTokenActorProvider` 按未登录返回 null）；未标注动作返回 `no-audit-1` 且事件不增 | 通过 |
| 2 | 手动埋点 | `GET /manual?times=3` | `recorded=3`，事件 +3；`action=order.batch`、`desc=批量任务项`、`target=item-1/2/3`、`elapsedMillis=0`，形状与场景 1 一致 | 通过 |
| 3 | 脱敏前后对照 | `GET /masked?keep=VISIBLE-OK&secret=SECRET-XYZ` / `GET /masked/off?...` | 前者 `inSummary=#0=VISIBLE-OK;#1=<masked>`（不含 `SECRET-XYZ`）、`recordArgs=true`；后者无 `inSummary` 键（null）、`recordArgs=false` | 通过 |
| 4 | 落点切换 | `GET /sink/switch?name=console\|mq\|memory` | console：`sink=console`，console 计数 0→1、memory 不变；mq：mq 0→1 且 `mqConsumed` 0→1；非法名 → `code=400, msg=未知落点: nope`；可切回 memory | 通过 |
| 5 | 业务异常失败事件 | `GET /failure` + `GET /failure/evidence` | `/failure` 为 HTTP 200 + `{"code":20000,"msg":"服务端错误"}`（语义由业务码承载）；evidence：`thrown.type=java.lang.IllegalStateException`、`thrown.message=order-cancel-rejected`、`thrown.sameInstance=true`；`lastFailure.result=FAILURE`、`errorCode=java.lang.IllegalStateException`、`errorMessage=order-cancel-rejected` | 通过 |
| 6 | `traceId` 关联 | `GET /annotated` + `GET /events` | 触发请求返回的 `traceId`（如 `bb17b8a66d6b4a62a2d2bd3b6c25b5c8`）与该请求所产事件的 `traceId` 逐字符相等（实测 `equal=True`）；`state.traceId` 为当次轮询请求自身的链路标识，与历史事件不同属正常 | 通过 |
| 7 | 空态 | `GET /reset` | `seq=0`、`events=[]`；列表占位文案可见，不残留上次数据 | 通过 |
| 8 | 错误态（sink 抛异常） | `GET /sink/fail?on=true` + `GET /annotated` | `sinkFailMode=true`；业务返回 `cancelled-4`（未变）；`delivered` 7→8（+1，事件已交付）、`memory` 保持 7（落点未收到）、`events` 仍 7 条（列表不新增）；页面含「异常被吞掉并记一条模块日志，业务返回值不变」提示 | 通过 |

> 场景 8 的「记一条模块日志」两层证据：① **单元层** `SinkDeliveryTest#failingSinkIsSwallowedWithExactlyOneWarning` 以 `RecordingLogFactory.count("warn") == 1` 精确判定；② **demo 控制台** 按 `GET /sink/fail?on=true` → `GET /annotated` 实测，`state` 显示 `delivered` +1 而 `memory` 不增（事件已交付但落点失败）、业务返回值未变，控制台出现**恰好 1 条** WARN：
>
> ```text
> 14:41:17.685 WARN  [cn.hg.aifei.audit.internal.SafeInvoker] - [aifei-audit] 落点交付失败，已按失败隔离吞掉: java.lang.IllegalStateException: demo-sink-failure
> ```
>
> 控制台输出取自 **18160** 端口的实测实例（8 场景全部在该实例上复跑）。

### 8.3 进程清理

8 场景在 **18160** 端口实例上串行复跑，结束后按端口结束进程并复核：

```text
stop: cn.hg.aifei.audit.demo.DemoApp（18160）
port 18160: 无 LISTENING
```

> 测试结束后无实测启动的 `DemoApp` 进程残留。

---

## 9. 遗留风险与未覆盖项

| 编号 | 事项 | 影响 | 建议 / 责任 |
| --- | --- | --- | --- |
| RS-01 | 门禁 G-03 白名单曾存在被拓宽风险 | 已收敛：`internal` 框架引用只剩 `SafeInvoker → cn.aifei.log.`，白名单登记表 `size() == 1` | 门禁已变严（`size() == 1` + 位置集合精确相等），反证可红（注入 `cn.aifei.aop.Aop` → `Failures: 1`）。无后续动作 |
| RS-02 | G-13 协议相对 URL 可绕过（已修复） | 门禁可绕过面；实测 demo 静态资源无协议相对引用 | 已加正则 `(?<!:)//host`，与 http(s) 分支同判据；注入 `//cdn.example.com/x.js` 变红、还原后全绿 |
| RS-03（非缺陷） | demo JSON 省略 null 字段：`EventFeed` 视图含 20 个标准字段，fastjson2 默认 writer 不输出 null，响应常缺 `actorId / actorName / target / inSummary / outSummary / errorCode / errorMessage` 等键（`terminal`、`access`、`serverInstance`、`extensions` 有值时仍出现） | 页面按「键缺失 == null」渲染（`undefined` 与 `null` 同处理为 `-`），8 场景与字段语义不受影响 | 非缺陷：fastjson2 `2.0.66` 实测 null 键不出现，字段口径不变，无需改 demo |
| RS-04 | demo 控制台需能看到模块 WARN | 无此配置则演示看不到「一条模块日志」 | demo 已提供 `aifei-audit-demo/src/main/resources/log4j2.xml`（`cn.hg.aifei.audit` 放开到 WARN、根 logger 保持 ERROR、纯控制台 appender、无外网），实测见 §8.2（恰 1 条 WARN）；模块侧由单测精确断言 |
| RS-05 | AC-09「不构造事件」无直接观测点（无 sink 时事件不落地） | 判定依赖「计数 0 + 无异常 + 返回值不变」的间接组合 | 如需直接证明，可注入事件构造计数桩（需模块暴露构造点，属 P1） |
| RS-06 | AC-26 的 `javap` 与 AC-30 的 demo 实测不在 `mvn test` 内 | 发布前自检项，长期依赖人工 / 脚本执行 | 命令与结果已固化在本报告；建议纳入发布检查清单 |
| RS-07 | AC-04 的「要素」计数与 20 个 getter 的口径差异 | 不影响断言完整性 | 按 getter 与终端子项逐项断言，覆盖更全 |
| RS-08 | `terminal` 的 7 个子项不做截断 | 超长 User-Agent / 设备标识原样落进事件，体积由接入方决定 | 由接入方在 supplier 内收敛；模块不做二次截断，避免第二处截断点 |
| RS-09 | `access.entry` 复用 `audit.args.max-length` | 上限设 0 时入口归一 `null`，同次采集的入参摘要也只剩 `[args omitted]`，两处一起退化 | 需要「入口可见 + 入参不可见」时用 `audit.args.enabled=false`，而非把上限设为 0；确需独立上限再拆键 |
| RS-10 | `AuditKit` 的失败重载不携带 `extensions` | 失败事件无法挂业务私有维度（异常 / 错误码重载签名均无扩展入参） | 改用「成功重载 + 结果语义」表达，或追加带 `extensions` 的失败重载（API 追加，非本期范围） |
| RS-11 | `extensions` 既不脱敏也不截断 | 明文密码 / 证件号等敏感原文会原样进入事件与 `toString()` | 由业务自负：模块只在契约层声明边界，不做键名校验与脱敏 |
| RS-12 | `desc` 空白归一（空串 / 纯空格 → `null`）的用例兜底 | 规则单点在 `EventFactory.Builder#action`（`desc == null \|\| desc.trim().isEmpty()`），注解路径与手动埋点共用 | **已闭环**：`ManualOverloadTest#blankDescIsNormalizedToNull` 覆盖（各 1 条事件、`getDesc() == null`）；反证去掉该判断即变红。无后续动作 |
| RS-13 | 7 参构造只消除**跨组**错序：`ActionInfo(action, actionType, module, desc, target)` 组内 `module` / `desc` / `target` 仍是连续 3 个 `String`，错一位编译器无感 | 风险面比原 20 参位置对齐小得多（原 `module` / `desc` / `actorId` / `actorName` / `target` / `inSummary` / `outSummary` 连续 7 个 `String` 全错一位都可能漏检），但**未归零** | 触发条件：新增字段进入 `ActionInfo`，或 `EventFactory.Builder#build` 的 `new AuditEvent.ActionInfo(..)` 调用点被改动。防线为「`build()` 是唯一 7 参构造点」+ `AuditEventTest#flatGettersDelegateToGroups` 以互不相同的取值（`module-3` / `desc-4` / `target-5`）逐项断言，错到相邻项即红（§5）。**不需要**新增门禁条款 |
| RS-14 | `AuditEvent.java` 体量上升（**858 行**，7 分类值对象全部写在单文件内） | 单文件偏长，合并冲突与阅读成本上升；换来 7 个有名字的概念与「构造器 7 参、跨组错序编译期可查」，且 6 个值对象不进根包顶层（G-01 仍精确 4 个文件） | 触发条件：行数继续膨胀或值对象需独立演进。可把值对象抽到 `internal` 包（会变成非承诺 API），属独立决策，当前不拆 |

**未覆盖项**：无 P0/P1 功能缺口。P1 能力（异步投递、重试、采样、多实现分发等）不在本期范围，未设计用例。

---

## 10. 复现命令

```bat
rem 1) 模块全量（121 例）
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml clean verify

rem 2) 依赖树
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml dependency:tree

rem 3) class major：构建后对 target/classes 下每个 class 批量 javap（脚本见 §7.3）
rem    javap -verbose -classpath target\classes <全限定类名> | findstr "major version"
rem    实测 42 个 class 全为 52

rem 4) demo（端口 18160；若被占用可改 -Dundertow.port=18161 并在响应侧同步端口）
mvn -o -f d:\WorkspaceIdea\aifei-eco-modules\aifei-audit\pom.xml install
cd /d d:\WorkspaceIdea\aifei-eco-modules\aifei-audit-demo
start-demo.bat

rem 5) demo 结束后释放端口（PowerShell）
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 18160 -State Listen | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }"
```

---
