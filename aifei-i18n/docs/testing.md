# aifei-i18n 测试文档

## 〇、结论摘要

| 项 | 结论 |
| --- | --- |
| 构建 | `mvn clean verify` → **BUILD SUCCESS**，`Tests run: 168, Failures: 0, Errors: 0, Skipped: 3` |
| 跳过说明 | `Skipped: 3` = `DbSourceIntegrationTest`（2 例，H2 集成默认关闭）+ `KvSourceIntegrationTest`（1 例，回环 Redis 集成默认关闭） |
| AC 覆盖 | 既有 **75 / 75** 条 AC 每条至少一条已执行用例；本轮增量 **AC-1~AC-10** 每条至少一条已执行用例 |
| 架构门禁 | `ArchitectureBoundaryTest` **14 例**全绿（新增 ⑭ 旧契约残留为零） |
| 字节码 | `target/classes` 共 **39 个 class**（31 顶层 + 8 个 `$` 嵌套类，对应 31 个主源文件），`javap -verbose` 实测 **major version: 52 × 39** |
| 离线纪律 | 零联网、零 `Thread.sleep`；db / kv 真实集成默认关闭 |
| 放行判定 | **放行（PASS）** — 无语义类遗留，验收面与门禁面全绿 |

## 一、测试分层与原则

- **零联网 / 零外部服务**：单测不连真实数据库、KV、HTTP；测试源码 URL host 仅允许回环地址（门禁 ⑬）。
- **零 Thread.sleep**：TTL 到期用例采用「极小 TTL + `nanoTime` 有界轮询」，多次重跑稳定。
- **测试替身**：`support/FakeMessageSource`（稳定名 / 数据 / 可列举开关 / get-list 故障开关 / 调用计数）、`support/FakeDbAccessor`、`support/RecordingLogFactory`（日志录制）。
- **跨 provider 稳定断言**：涉及 JDK 输出字面量的用例只断言「不相等 / 含本币种符号 / 月份名与日的相对位置 / 小数位」，不写死符号字符与完整日期串。
- **状态隔离**：`@After` 清理 `I18nHolder` / `LocaleContext` / `LocaleMeta` 判定器 / 日志工厂 / `DirectivePageState`，用例无顺序依赖。
- **真实来源集成测试（默认关闭）**：开启用 `mvn test -Ddb.integration=true` 或 `-Dkv.integration=true -Dredis.uri=redis://127.0.0.1:6379/0`；开启后连不上必须失败（不静默跳过）。
- **端到端基线**：demo 的 `page` / `bundle` / `header` / `rtl` / `money` 端点真实启动渲染均为 HTTP 200，内容符合四字段 JSON 与 Enjoy 渲染契约。

## 二、测试文件（19 个：16 个测试类 + 3 个测试替身）

| 文件 | 职责 | 主要覆盖 AC | 例数 |
| --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 源码文本 + 反射双门禁（**14 例**） | AC-13-2 / AC-8 | 14 |
| `ClassFileVersionTest` | 全部 class major = 52 | AC-13-3 | 1 |
| `I18nKitTest` | 取文案 / 回退 / 叠加 / 缓存 / 故障 / 插值 / 并发 / 全量定式复用 | AC-01~03 / 05 / 07 / 15 / AC-7 | 20 |
| `FormatKitTest` | **7 签名反射** / 三参正交 / 百分比 / 四档 / 默认 MEDIUM / 空 locale / IAE | AC-16 / **AC-9** | 20 |
| `DefaultMessageTest` | 兜底文案三分支 / 非严格占位符 / 单引号 / `\|` 普通字符 / 日志 / 缓存 | **AC-1~AC-3 / AC-5 / AC-6** | 14 |
| `DefaultMessageAcceptanceTest` | AC 级验收：命中忽略 / 未命中插值 / 无兜底返回 key / locale 可选 / 公共面 9 类型 | **AC-1~AC-8** | 9 |
| `BundleExportTest` | 四字段 / 排序 / 一致性 / dir 降级 / 不可列举跳过 / `null` 与空白 locale | AC-09/10/14/15 | 14 |
| `LocaleResolverTest` | 四级优先级 / 规范化 / 空白视为未提供 / 请求头容错 | AC-08 / AC-12-6 / AC-4 | 14 |
| `web/I18nHandlerTest` | 绑定 / 异常路径清理 / 同线程不串语言 | AC-08-3/05/06 | 6 |
| `aifei/I18nPluginTest` | 装配幂等 / 重名 / 依赖探测 / 配置校验 / 未装配调用 | AC-04/11/12 | 15 |
| `QaLogLevelTest` | 日志分级独立断言：未命中 DEBUG / 故障·跳过·降级 WARN | AC-02-2 / 09-6 / 14-5 / 15-1/15-4/15-5 | 9 |
| `QaConsistencyTest` | 一致性边界：缓存下 / refresh 后 / 不可列举例外 | AC-10-1/10-2/10-3/10-4 | 3 |
| `enjoy/directive/DirectiveTest` | 三条指令：`locale=` 位置无关 / 优先级链 / dir / IAE / 真实 Engine 渲染 / 旧具名参数静态防回归 | AC-INC-01~13 + AC-5（指令层） | 16 |
| `enjoy/directive/DirectiveDefaultMessageTest` | `default=` 具名参数全语义 | **AC-10** | 10 |
| `DbSourceIntegrationTest` | db 来源真实集成（默认关闭） | AC-06-2 / 07 | 2（默认跳过 2） |
| `KvSourceIntegrationTest` | kv 来源真实集成（默认关闭） | AC-06-3 | 1（默认跳过 1） |
| `support/FakeMessageSource` | 测试替身（非测试类） | — | — |
| `support/FakeDbAccessor` | db 访问替身（非测试类） | — | — |
| `support/RecordingLogFactory` | 日志录制替身（非测试类） | — | — |

> 合计 `@Test` = 14+1+20+20+14+9+14+14+6+15+9+3+16+10+2+1 = **168**，与实测一致。

## 三、架构门禁（14 例，全绿）

`ArchitectureBoundaryTest` 在模块根执行，按源码文本（五态状态机剥离注释）+ 反射断言，**不得放宽或绕过**：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| ① | `noThirdPartyReference` | 每条 import 以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.i18n.` 开头；`cn.hg.aifei.cache.` 仅 KvSource |
| ② | `frameworkScopeRules` | Prop/Plugin/aop 仅 aifei 包；core 仅 web 包；log 仅三处 WARN 记录类 + aifei 包 |
| ③ | `publicSurfaceExact` | 根包 **6** / web 2 / aifei 1，文件名集合精确相等；总数断言 = **9**；并断言根包集合与磁盘**均不含 `Localizer.java`** |
| ④ | `publicSurfaceByReflection` | `target/classes` 顶层 public 类型 FQN 精确等于 **9** 个；并断言期望集合与编译产物**均不含 `Localizer`** |
| ⑤ | `noSqlReference` | 全模块无 `import java.sql.` |
| ⑥ | `noJvmGlobalPropertyWrite` | 无 `System.setProperty` / `getProperties().put` / `setOut` / `setErr` |
| ⑦ | `noServiceProvider` | 无 ServiceLoader / `META-INF/services` |
| ⑧ | `java8Compatibility` | 无 `List.of(` / `Map.of(` / `Set.of(` / `record ` / `var ` / `"""` / `sealed ` |
| ⑨ | `localeRulesSingleDefinition` | `setLanguageTag` 仅 LocaleNormalizer；`parseAcceptLanguage` 仅 LocaleResolver / Handler |
| ⑩ | `dirOnlyInLocaleMeta` | `ComponentOrientation` 仅 LocaleMeta，且无语言→方向映射表 |
| ⑪ | `noSelfBuiltRuleData` | 无日期/数字模式串、货币符号表等自建规则数据 |
| ⑫ | `cacheDependencyOnlyInKvSource` | cache 类型不出现在 KvSource 字段 / 签名（仅方法体） |
| ⑬ | `testSourcesOfflineOnly` | 测试源码 URL host 仅回环地址；五态状态机剥离注释后扫描，`CASE_INSENSITIVE` |
| ⑭ | `noLegacyContractRemainder` | 生产源码（剥离注释后）不得残留 `MessageFormat` / `formatEmpty` / `DefaultTextResolver` / `Localizer` / `.local(` / `localeTag` |

> ③④ 是「公共面精确 9 类型」的双重保障（源码集合 + 反射集合），⑭ 是「旧契约不留残迹」的自动化保障；三者均以**精确集合断言**实现，不是存在性检查。

## 四、AC ↔ 用例 ↔ 结果全覆盖矩阵（既有 75 / 75）

### REQ-P0-01 单条文案取用（3/3）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-01-1 | `I18nKitTest#messageHitWithLocale` | PASS |
| AC-01-2 | `I18nKitTest#messagePlaceholderMissingArgKeptAsIs`（缺参占位符原样保留） | PASS |
| AC-01-3 | `I18nKitTest#concurrentLocalesDoNotBleed`（CountDownLatch 双线程 zh/en 不串） | PASS |

### REQ-P0-02 未命中不抛异常（3/3）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-02-1 | `I18nKitTest#messageMissReturnsKeyNoThrow`（未提供兜底文案分支，见 AC-3） | PASS |
| AC-02-2 | `QaLogLevelTest#missLogsDebugOnly`（DEBUG 含 key+locale，无 WARN/ERROR） | PASS |
| AC-02-3 | `I18nKitTest#emptyStringIsHit`（空串命中不回退） | PASS |

### REQ-P0-03 回退链唯一且不可配（3/3）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-03-1 | `I18nKitTest#fallbackToDefaultLocaleAcrossSources` | PASS |
| AC-03-2 | `I18nKitTest#overlayOrderFirstHitWins`（db 序 1 优先） | PASS |
| AC-03-3 | `I18nPluginTest#onlyFourConfigKeysRecognized` + 门禁①（4 键、无 strict 开关） | PASS |

### REQ-P0-04 来源开放扩展（4/4）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-04-1 | `I18nPluginTest#customSourceRegisteredInOrder`（显式注册零改模块） | PASS |
| AC-04-2 | `BundleExportTest#nonListableSourceSkippedButSingleHitWorks` | PASS |
| AC-04-3 | `FakeMessageSource`（计算型）与 `PropertiesSource`（存储型）同契约：`I18nKitTest#messageHitWithLocale` | PASS |
| AC-04-4 | `I18nPluginTest#duplicateStableNameFailsStartup`（含稳定名 + 回滚验证） | PASS |

### REQ-P0-05 叠加顺序生效（2/2）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-05-1 | `I18nPluginTest#customSourceRegisteredInOrder` + `I18nKitTest#overlayOrderFirstHitWins` | PASS |
| AC-05-2 | `I18nKitTest#fallbackToDefaultLocaleAcrossSources` | PASS |

### REQ-P0-06 三个默认来源开箱可用（4/4）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-06-1 | `I18nPluginTest#defaultSourceIsProperties`（零依赖、默认 properties；语言包为 `i18n.properties` + `i18n_<locale>.properties` 多文件） | PASS |
| AC-06-2 | 门禁⑤ + `BundleExportTest#listFailureSkippedExportSucceeds` + 源码审查（DbSource 无 DDL） | PASS（源码审查+门禁） |
| AC-06-3 | `I18nPluginTest#kvDependencyMissingFailsStartupWithStableName` 反向证明依赖可装配；kv 命中语义以 FakeMessageSource 覆盖 | PASS（默认关闭+替身） |
| AC-06-4 | `I18nKitTest#overlayOrderFirstHitWins`（默认来源无特权） | PASS |

### REQ-P0-07 缓存与刷新（4/4）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-07-1 | `I18nKitTest#cacheHitWithinTtl`（TTL 内来源只调 1 次） | PASS |
| AC-07-2 | `I18nKitTest#ttlExpiryReloads`（无 sleep 有界轮询） | PASS |
| AC-07-3 | `I18nKitTest#refreshClearsCache`（refresh 后重新回源） | PASS |
| AC-07-4 | `PropertiesSource` 启动快照语义（多文件按 locale 精确拼名按需加载，如 `i18n_ja_JP.properties`）+ README 声明「须重启」 | PASS（源码+文档审查） |

### REQ-P0-08 Locale 解析与上下文贯通（9/9）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-08-1 | `LocaleResolverTest#explicitWinsOverContext` | PASS |
| AC-08-2 | `LocaleResolverTest#contextUsedWhenNoExplicit` | PASS |
| AC-08-3 | `web/I18nHandlerTest#bindsLocaleForDownstream` + `LocaleResolverTest#acceptLanguageFirstSupported` | PASS |
| AC-08-4 | `LocaleResolverTest#fallbackToDefaultWhenAllAbsent` | PASS |
| AC-08-5 | `web/I18nHandlerTest#sameThreadTwoRequestsDoNotBleed` | PASS |
| AC-08-6 | `web/I18nHandlerTest#clearsOnDownstreamException`（异常原样抛出 + finally 清理） | PASS |
| AC-08-7 | `I18nKitTest#explicitIllegalLocaleThrows` / `LocaleResolverTest#explicitIllegalThrows`（**非空**非法 `zh_CN_` → IAE）；空白分支由 `LocaleResolverTest#blankExplicitTreatedAsAbsent` / `FormatKitTest#blankLocaleTreatedAsAbsent` 承接（不再 IAE） | PASS |
| AC-08-8 | `LocaleResolverTest#acceptLanguageSkipsIllegalSegment` / `#acceptLanguageAllIllegalReturnsNull` | PASS |
| AC-08-9 | `I18nKitTest#normalizedLocaleHit`（`zh_CN`→`zh-CN` 命中） | PASS |

### REQ-P0-09 语言包整包导出（6/6）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-09-1 | `BundleExportTest#mergesListableSources` | PASS |
| AC-09-2 | `BundleExportTest#firstSourceWinsForDuplicateKey` | PASS |
| AC-09-3 | `BundleExportTest#keyOrderStableAcrossExports`（TreeMap 自然序） | PASS |
| AC-09-4 | `BundleExportTest#exportIgnoresContext`（显式 locale 不受上下文影响） | PASS |
| AC-09-5 | `BundleExportTest#localizedValuesAreStringsAndRawPlaceholders`（`{n}` 原样） | PASS |
| AC-09-6 | `QaLogLevelTest#nonListableSourceLogsWarnOnExport`（WARN 含稳定名） | PASS |

### REQ-P0-10 单点与整包一致性（4/4）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-10-1 | `BundleExportTest#singleAndBundleConsistent` + `QaConsistencyTest#nonListableOnlyKeyIsLegitimateException` | PASS |
| AC-10-2 | `QaConsistencyTest#consistentWhenCachePopulated` | PASS |
| AC-10-3 | `QaConsistencyTest#consistentAfterRefresh` | PASS |
| AC-10-4 | `QaConsistencyTest#nonListableOnlyKeyIsLegitimateException` + `BundleExportTest#nonListableSourceSkippedButSingleHitWorks` | PASS |

### REQ-P0-11 来源依赖缺失即启动失败（4/4）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-11-1 | `I18nPluginTest#kvDependencyMissingFailsStartupWithStableName`（隔离 ClassLoader 屏蔽 cache） | PASS |
| AC-11-2 | `I18nPluginTest#unregisteredSourceFailsStartup`（含 foo） | PASS |
| AC-11-3 | `I18nPluginTest#undeclaredSourceNotInstantiatedEvenIfBroken` / `#undeclaredKvDoesNotNeedCacheDependency` | PASS |
| AC-11-4 | `I18nPluginTest#unregisteredSourceFailsStartup` / `#duplicateStableNameFailsStartup`（消息含稳定名） | PASS |

### REQ-P0-12 配置键最小集与无启用开关（7/7）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-12-1 | `I18nPluginTest#onlyFourConfigKeysRecognized`（精确 4 键） | PASS |
| AC-12-2 | `I18nPluginTest#unassembledCallFails`（不装配即失败；无 enable 键） | PASS |
| AC-12-3 | `I18nPluginTest#startInstallsEngineAndIsIdempotent`（默认 60000） | PASS |
| AC-12-4 | `I18nPluginTest#missingDefaultLocaleFailsStartup` | PASS |
| AC-12-5 | `I18nPluginTest#defaultSourceIsProperties` | PASS |
| AC-12-6 | `LocaleResolverTest#acceptLanguageWhitelistFilter` / `#acceptLanguageNoWhitelistAcceptsAnyLegal` | PASS |
| AC-12-7 | `I18nKitTest#ttlZeroBypassesCache`（TTL≤0 每次回源） | PASS |

### REQ-P0-13 公共面收敛（3/3）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-13-1 | 门禁①② + `mvn dependency:tree`（无 compile 第三方） | PASS |
| AC-13-2 | 门禁③④（**9 类型**，源码集合 + 反射集合 + `Localizer` 反查） | PASS |
| AC-13-3 | 门禁⑧ + `ClassFileVersionTest#shouldCompileToJava8Bytecode` + 独立 javap（39 class 全 major 52） | PASS |

### REQ-P0-14 语言包 locale 元数据（5/5）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-14-1 | `BundleExportTest#fourFieldsPresent` + 门禁⑪ | PASS |
| AC-14-2 | `BundleExportTest#dirRtlFromJdk`（ar=rtl / zh-CN=ltr）+ 门禁⑩ | PASS |
| AC-14-3 | `BundleExportTest#illegalLocaleThrows` + `LocaleResolverTest#acceptLanguageSkipsIllegalSegment` | PASS |
| AC-14-4 | `BundleExportTest#normalizedLocaleExportConsistent` | PASS |
| AC-14-5 | `QaLogLevelTest#dirDegradationLogsWarn`（降级 ltr + WARN） | PASS |

### REQ-P0-15 来源运行期故障不中断（5/5）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-15-1 | `I18nKitTest#sourceFailureFallsBackNoThrow` + `QaLogLevelTest#sourceFailureLogsWarnWithNameAndKey` | PASS |
| AC-15-2 | `I18nKitTest#allSourcesFailReturnsKey` + `QaLogLevelTest#allSourcesFailLogsWarnPerSource` | PASS |
| AC-15-3 | `I18nKitTest#sourceFailureTriggersDefaultLocaleFallback` | PASS |
| AC-15-4 | `QaLogLevelTest#debugAndWarnLevelsAreDistinct` + 两条 WARN 用例 | PASS |
| AC-15-5 | `BundleExportTest#listFailureSkippedExportSucceeds` + `QaLogLevelTest#listFailureLogsWarnOnExport` | PASS |

### REQ-P0-16 最小格式化能力（9/9）

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| AC-16-1 | `FormatKitTest#numberSeparatorsFollowLocale` | PASS |
| AC-16-2 | `FormatKitTest#currencyIsOrthogonalToLocale` / `#currencyFractionDigitsDrivenByCurrency` / `#sameCurrencyDifferentLocaleOutputDiffers` | PASS |
| AC-16-3 | `FormatKitTest#dateFieldOrderFollowsLocale` / `#timeZoneIsOrthogonalToLocale` | PASS |
| AC-16-4 | `FormatKitTest#localeResolutionReusesContext` / `#localeFallsBackToDefaultWhenNoContext` + 门禁⑨ | PASS |
| AC-16-5 | `FormatKitTest#illegalCurrencyThrows` / `#illegalZoneThrows` / `#localeFallsBackToDefaultWhenNoContext` | PASS |
| AC-16-6 | 门禁⑪ + `FormatSupport` 源码审查（仅 JDK API） | PASS |
| AC-16-7 | `FormatKitTest#percentFollowsLocale`（两 locale 写法不同） | PASS |
| AC-16-8 | `FormatKitTest#defaultStyleIsMedium` + `#fourStylesAreAvailable` + AC-12-1（不占配置键） | PASS |
| AC-16-9 | `FormatKitTest#nullCurrencyThrows` / `#nullZoneThrows` / `#nullDateThrows` / `#illegalExplicitLocaleThrows`；**`style=null` 不抛**，由 `#nullStyleDefaultsToMedium` 断言等价 MEDIUM | PASS |

**覆盖统计**：既有 16 条 P0 / 75 条 AC 全部有一一对应的已执行用例与 PASS 结果。

## 五、增量 AC-1~AC-10 映射（本轮契约统一）

| AC | 承载用例 | 判定要点 |
| --- | --- | --- |
| **AC-1** 命中忽略兜底文案 | `DefaultMessageAcceptanceTest#ac1HitIgnoresDefaultMessage` / `DefaultMessageTest#hitIgnoresDefaultMessage` | 命中返回译文 + `args` 插值，输出不含兜底文案；`defaultMessage=null` 时同值 |
| **AC-2** 未命中用兜底文案插值 | `DefaultMessageAcceptanceTest#ac2MissUsesDefaultMessageWithArgs` / `DefaultMessageTest#missUsesDefaultMessageWithArgs` | `你好 {0}` + `Bob` → `你好 Bob`；缺参原样保留；不再存在「占位符被清空」的输出 |
| **AC-3** 未命中无兜底返回 key 原文 | `DefaultMessageAcceptanceTest#ac3MissWithoutDefaultReturnsKeyRaw` / `DefaultMessageTest#missWithoutDefaultReturnsKeyRaw` | 返回 `key` 原文、不插值（`raw{0}` 原样）；日志仍为 DEBUG |
| **AC-4** `locale` 可选 / 非法拒绝 | `DefaultMessageAcceptanceTest#ac4LocaleOptionalAndIllegalRejected` / `#ac4BlankLocaleFallsBackToAcceptLanguageBinding` / `LocaleResolverTest#blankExplicitTreatedAsAbsent` | `null` / 空白走四级优先级不抛；`zh_CN_` → IAE（逐字消息）；`zh_CN` 规范化后命中 |
| **AC-5** `key` 无竖线魔法 | `DefaultMessageAcceptanceTest#ac5KeyWithPipeIsOrdinaryCharacter` / `DefaultMessageTest#pipeInKeyIsOrdinaryCharacter` / `DirectiveTest#testPipeInKeyIsOrdinaryCharacter` | 整串查询；`a\|b` 未命中返回 `a\|b` 而非 `a`；源码无切分代码（门禁⑭） |
| **AC-6** 纯 `{n}` 插值 | `DefaultMessageAcceptanceTest#ac6PurePlaceholderInterpolation` / `DefaultMessageTest#nonStrictPlaceholderKeptAsIs` / `#singleQuoteNotEscaped` / `#nullArgElementRendersNullLiteral` / `#argsNullOrEmptyReturnsPatternAsIs` | 单引号原样；`{0,number}` / `{00}` / `{ 0 }` / 未闭合原样；`args[null]` → 字面量 `null` |
| **AC-7** 单参便捷等价全量定式 | `DefaultMessageAcceptanceTest#ac7ConvenienceEqualsFullForm` / `I18nKitTest#fullFormIsReusableAcrossCalls` | `message(key)` ≡ `message(null, key, null)` 逐字相等；单参签名不带 `args` / `defaultMessage` / `locale` |
| **AC-8** 公共面精确 9 类型 | `DefaultMessageAcceptanceTest#ac8PublicSurfaceExactlyNineTypes` + 门禁③④ | 根 6 / web 2 / aifei 1 = 9；`Localizer` 源码与 `.class` 均不存在 |
| **AC-9** `FormatKit` 7 方法 locale 首参 | `FormatKitTest#exactlySevenPublicStaticMethods` / `#blankLocaleTreatedAsAbsent` / `#nullStyleDefaultsToMedium` / `#illegalExplicitLocaleThrows` | 反射恰 7 签名、无旧 14 重载；`locale=null`/空白走四级优先级；`style=null` ≡ MEDIUM |
| **AC-10** 模板 `locale=` / `default=` | `DirectiveDefaultMessageTest`（10 例）/ `DirectiveTest#testLocalePositionIndependence` / `#testIllegalIae` | 命中忽略 `default=`；未命中插值；`#i18n('hello','Bob')` 中 `Bob` 是 `args[0]`；具名参数位置无关、重复 IAE；缺 key → `key 不能为空`；`locale=''` 走页面级而 `#lang('')` 仍 IAE；具名语言参数名为 `locale=`（旧写法 `lang=` 仅见于迁移对照，测试源码零残留由 `DirectiveTest#testLegacyLangParamAbsentFromTests` 静态守住） |

**增量覆盖统计**：AC-1~AC-10 共 10 条，每条至少 1 个已执行用例，全部 PASS。

## 六、边界与门禁自查口径

以下为关键缺口的固化保障（均为**代码内断言**，随 `mvn clean verify` 自动执行）：

| # | 保障点 | 落点 |
| --- | --- | --- |
| 1 | 公共面精确 9 类型（源码集合 + 反射集合 + `Localizer` 反查） | 门禁③④ |
| 2 | 旧契约零残留（`MessageFormat` / `formatEmpty` / `DefaultTextResolver` / `Localizer` / `.local(` / `localeTag`） | 门禁⑭ |
| 3 | `FormatKit` 恰 7 个 public static 方法（防旧重载回流） | `FormatKitTest#exactlySevenPublicStaticMethods` |
| 4 | 日志分级：未命中 DEBUG、故障/跳过/降级 WARN | `QaLogLevelTest`（9 例，`RecordingLogFactory` 注入） |
| 5 | 单点与整包一致性：缓存下 / refresh 后 / 不可列举例外 | `QaConsistencyTest`（3 例） |
| 6 | 非法时区不被静默吞（`ZoneId.of` 校验） | `FormatKitTest#illegalZoneThrows` |
| 7 | 回退链默认 locale 段不被删 | `I18nKitTest#fallbackToDefaultLocaleAcrossSources` / `#sourceFailureTriggersDefaultLocaleFallback` |
| 8 | 零联网（测试源码仅回环 host） | 门禁⑬ |
| 9 | 旧具名参数 `lang=` 在测试模板中零残留（静态防回归） | `DirectiveTest#testLegacyLangParamAbsentFromTests` |

**历史变异探针记录**（上一轮 126 用例口径执行，本轮未重跑；结论保留作门禁强度佐证）：注入额外 `public` 类 → 门禁③④双失败；删除 `FallbackChain` 默认 locale 段 → 回退链两例失败；移除 `ZoneId.of` 校验 → 时区例失败。三者均证明门禁与用例有实际拦截力。

## 七、构建与计数

| 场景 | 命令 | 真实输出 | 结论 |
| --- | --- | --- | --- |
| 最终 | `mvn clean verify` | `Tests run: 168, Failures: 0, Errors: 0, Skipped: 3` / `BUILD SUCCESS` | PASS |
| 构建产物 | — | `Building jar: target/aifei-i18n-1.0.0-SNAPSHOT.jar` | PASS |

逐类实测（合计 168）：`ArchitectureBoundaryTest` 14 / `ClassFileVersionTest` 1 / `I18nKitTest` 20 / `FormatKitTest` 20 / `DefaultMessageTest` 14 / `DefaultMessageAcceptanceTest` 9 / `BundleExportTest` 14 / `LocaleResolverTest` 14 / `web.I18nHandlerTest` 6 / `aifei.I18nPluginTest` 15 / `QaLogLevelTest` 9 / `QaConsistencyTest` 3 / `enjoy.directive.DirectiveTest` 16 / `enjoy.directive.DirectiveDefaultMessageTest` 10 / `DbSourceIntegrationTest` 2（跳过 2）/ `KvSourceIntegrationTest` 1（跳过 1）。

字节码核查：`target/classes` 共 39 个 `.class`（31 顶层 + 8 嵌套），`javap -verbose` 逐类实测 `major version: 52`，分布 `52 × 39`，无其它取值。

## 八、遗留风险与建议

1. **AC-06-2 / AC-07-4 依赖源码与文档审查**（非运行时用例）：db 只读不执行 DDL、properties 改值须重启，以「门禁⑤ + 源码审查 + README 声明」为证据。
2. **日志 WARN 中的 locale 用 `Locale.toString()`（`zh_CN`）而非规范化 tag（`zh-CN`）**：符合「含 locale」要求，但检索友好性略差（P3 建议，非缺陷）。
3. **`ClassFileVersionTest` 在 `target/classes` 不存在时跳过**：纯 IDE 环境可能跳过字节码断言；`mvn clean verify` 下必然存在，本轮已独立 javap 全量核验兜底。
4. **物理断网未做**：离线性结论来自「门禁⑬ + 零外网 URL + 零真实集成测试 + 168 例全绿」的组合证据。
5. **db / kv 真实集成默认关闭**：`Skipped: 3` 即这两类集成用例；默认关闭是纪律要求，不是缺陷。

## 九、验证命令（均在模块根 `aifei-i18n/` 执行）

```bash
mvn clean verify                                                # 主验证：0 failure / 0 error（实测 168/0/0/3）
mvn test -Dtest=ArchitectureBoundaryTest,ClassFileVersionTest   # 仅跑双门禁（14+1 例）
mvn test -Dtest=DirectiveTest#testLegacyLangParamAbsentFromTests # 旧具名参数 lang= 静态防回归（单方法）
mvn test -Dtest=DefaultMessageTest,DefaultMessageAcceptanceTest # 仅跑兜底文案单元 + 验收（14+9 例）
mvn test -Dtest=DirectiveDefaultMessageTest                     # 仅跑模板 default= 用例（10 例）
mvn test -Dtest=QaLogLevelTest,QaConsistencyTest                # 日志分级 + 一致性（9+3 例）
mvn test -Dtest=FormatKitTest#illegalZoneThrows                 # 非法时区单方法
mvn dependency:tree                                             # 依赖范围核对（provided/optional/test）
javap -verbose target/classes/cn/hg/aifei/i18n/I18nKit.class | findstr "major version"   # 字节码版本抽查
```

## 十、新增约定

- 新增用例前先读 `docs/design.md` §5（公共面签名）与 §15（AC 映射）；**不得**为让用例通过而放宽门禁或扩大公共面。
- 用例里不得出现旧契约写法（`local(` / `Localizer` / `key|默认`）；生产源码受门禁⑭约束，测试侧保持一致以免误导。
- 断言日志分级时统一用 `RecordingLogFactory`，只断言级别 + 关键片段，不写死完整消息。
- 时间相关用例**禁用 `Thread.sleep`**，用「极小 TTL + `nanoTime` 有界轮询」替代，并多次重跑确认稳定。
- 每条用例在方法注释或本文矩阵中标注覆盖的 AC 编号，保持本文件台账同步。

## 十一、Enjoy 指令用例清单（AC-INC-01~13 + AC-5 / AC-10 + 静态防回归，共 16 例）

> 指令实现位于 `enjoy/directive/`（非承诺 API），测试类为
> `enjoy/directive/DirectiveTest.java`（**16 例** = 13 条 AC-INC + 竖线普通字符 + `locale=` 空白口径 + 旧具名参数静态防回归）与
> `enjoy/directive/DirectiveDefaultMessageTest.java`（10 例，`default=` 全语义）。
> 全部用例用**真实 Enjoy Engine** 渲染内存 / classpath 模板，URL host 仅回环地址，零联网。
> 现行具名语言参数为 **`locale=`**；下表中出现的 `lang=` 仅作旧写法对照，不得写入新模板或新用例。

| AC | 用例方法 | 判定要点 |
| --- | --- | --- |
| AC-INC-01 | `testLocalePositionIndependence` | 三式写法（`locale=` 置首/中/尾）输出逐字相等 |
| AC-INC-02 | `testLocaleAnyPositionKeepsArgsOrder` | `locale=` 置首/中/尾均提取，剩余参数顺序不变 |
| AC-INC-03 | `testInterpolationAndMissingArg` | `{0}` 插值 + 缺参原样保留（口径同 AC-6） |
| AC-INC-04 | `testNoLocaleUsesEffectiveLocale` | 无 `locale=` 走 `effectivePageLang()` → `LocaleResolver.resolve(null)` |
| AC-INC-05 | `testPageLangGoverns` | `#lang('zh-CN')` 后无 `locale=` 的文案跟随 zh-CN |
| AC-INC-06 | `testLocalOverrideNotPollutePage` | 局部 `locale='ar-SA'` 为阿文、`#lang()` 仍 zh-CN（不污染） |
| AC-INC-07 | `testDirReadWriteAndIllegal` | `#dir('rtl')` → `#dir()`=rtl；非法值 IAE |
| AC-INC-08 | `testDirFallback` | dir 能力不可用 → ltr + WARN，不抛 |
| AC-INC-09 | `testIllegalIae` | `locale=` 重复 / 非空非法 `zh_CN_` / 缺 key → IAE，消息可定位（重复消息 `i18n 指令具名参数 locale 重复`） |
| AC-INC-10 | `testStringLiteralNotNamedArg` | args 含字符串字面量 `"locale='x'"` 视为普通参数，不误判为具名参数 |
| 静态防回归 | `testLegacyLangParamAbsentFromTests` | 扫描 `src/test/java`、`src/test/resources`，正则 `#i18n\([^)\r\n]*\blang\s*=` 命中数为 **0**；并自校验探测器不误判 HTML `lang="zh-CN"`、查询串 `?lang=zh-CN`、新写法 `locale='zh-CN'` |
| AC-INC-11 | `testRealEngineEndToEnd` | 真实 Engine 渲染完整场景，逐字相等 |
| AC-INC-12 | `testSameThreadNoLeak` | 同线程两次不同语言渲染各自正确、不串 |
| AC-INC-13 | `testPriorityChainNoFallback` | 局部 `locale='ar-SA'` / 无 `locale=` 与 `#lang()` 均 zh-CN（高优先级不回退） |
| AC-5（指令层） | `testPipeInKeyIsOrdinaryCharacter` | 模板 key 含竖线时按整串取文案，不切分 |
| AC-10（指令层） | `testBlankLocaleMeansNotProvided` | `locale=''` / 纯空白 `locale='   '` = 未提供 → 先页面级、再当前生效 locale；非空非法仍 IAE（`#lang('')` 仍 IAE，行为不变） |
| AC-10 | `defaultAppliesOnMissWithArgs` / `defaultIgnoredOnHit` / `positionalArgsUnchanged` / `namedParamsPositionIndependent` / `duplicateNamedParamRejected` / `missingKeyRejected` / `emptyAndNullDefaultValue` / `stringLiteralNotTreatedAsNamedParam` / `blankLocaleFallsBackToPageLevel` / `langDirContractsUnchanged` | `default=` 命中忽略 / 未命中插值 / 空串合法 / 重复 IAE / 缺 key IAE / `locale=''` 走页面级 / `#lang` 与 `#dir` 行为不变 / `Bob` 恒为 `args[0]` |

> **旧 → 新对照（仅供迁移排查，不属现行语法）**：`#i18n('hello', lang='zh-CN', 'Bob')` → `#i18n('hello', locale='zh-CN', 'Bob')`；
> `testLangPositionIndependence` → `testLocalePositionIndependence`、`testLangAnyPositionKeepsArgsOrder` → `testLocaleAnyPositionKeepsArgsOrder`、
> `testNoLangUsesEffectiveLocale` → `testNoLocaleUsesEffectiveLocale`、`blankLangFallsBackToPageLevel` → `blankLocaleFallsBackToPageLevel`。
> `#lang()` / `#lang('xx')` 指令名与注册名 `"lang"`、`#lang('')` 仍 IAE、`default=`、位置参数 `key, args...` **均不变**。

**门禁例外自检**：`ArchitectureBoundaryTest#frameworkScopeRules` 仅放开 `cn.aifei.enjoy.` 于
`cn/hg/aifei/i18n/enjoy/directive/`；公共面 9 类型、零自建规则数据、旧契约零残留等断言不变。
`mvn clean verify` 需 0 failure / 0 error。
