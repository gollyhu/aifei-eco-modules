# aifei-i18n 测试文档

契约口径见 `docs/design.md`，开发约束见 `AGENTS.md`，用法见 `README.md`。本文只记测试结构、覆盖结论与运行方式。

## 一、结论摘要

| 项 | 结论 |
| --- | --- |
| 构建 | `mvn clean verify`（JDK 8、离线）→ BUILD SUCCESS，`Tests run: 147, Failures: 0, Errors: 0, Skipped: 2` |
| 跳过说明（两种口径） | 默认 `mvn clean verify`：Tests run 147, Skipped 2 = `DbSourceIntegrationTest`（2 例，真实 DB 集成默认关闭）；开 `-Ddb.integration=true`：同为 147 例、Skipped 0 全过（须连上真实 DB，连不上必须失败） |
| 需求覆盖 | `docs/prd.md` 的 13 条 P0（REQ-P0-01~13）均有已执行用例（见 §四） |
| 架构门禁 | `ArchitectureBoundaryTest` **8 例**全绿；`ClassFileVersionTest` 断言 class major 52 |
| 字节码 | `target/classes` 全部 class `javap -verbose` major 52 |
| 离线纪律 | 零联网（测试源码 URL host 仅回环地址）、零 `Thread.sleep`；db 真实集成默认关闭 |
| 放行判定 | 放行：无遗留语义缺口，验收面与门禁面全绿 |

## 二、测试分层与原则

- **零联网 / 零外部服务**：单测不连真实 DB、HTTP；测试源码 URL host 仅回环地址（门禁⑧）。
- **零 `Thread.sleep`**：缓存与上下文用例以直接操作与确定性调用验证，不依赖真实等待。
- **测试替身**：`support/FakeMessageSource`（稳定名 / 数据 / 可列举开关 / 故障开关 / 刷新计数）、`support/FakeDbAccessor`、`support/RecordingLogFactory`（日志录制）。
- **跨 provider 稳定断言**：格式化用例只断言「两 locale 不相等 / 含本币种符号 / 月份名与日的相对位置 / 小数位」，不写死符号字符与完整日期串（口径见 `docs/design.md` §8.5）。
- **状态隔离**：`@After` 清理 `I18nEngine.clear()` / `Locales.clear()` / 日志工厂，用例无顺序依赖。
- **真实集成默认关闭**：`-Ddb.integration=true` 开启；开启后连不上必须失败，不静默跳过。

## 三、测试文件（13 个测试类 + 3 个替身 = 147 例）

| 文件 | 职责 | 主要覆盖 | 例数 |
| --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 源码文本 + 反射门禁 | 公共面 / 包边界 / 规则唯一定义点 / 离线 | 8 |
| `ClassFileVersionTest` | 全部 class major = 52 | Java 8 字节码 | 1 |
| `I18nKitTest` | 取文案 / 回退 / 叠加 / 缓存 / 故障 / 插值 / 并发 / `dir` / `localeOf`（8 组）/ 未装配 | REQ-P0-01/02/04/05/13 | 29 |
| `FormatKitTest` | 5 签名反射 / 三参正交 / 百分比 / 四档 / 默认 MEDIUM / 空 locale / IAE | REQ-P0-11 | 20 |
| `LocaleRulesTest` | 规范化与严格校验 / 容错解析 / `tagOf` / 三级解析 / 语种声明解析 / 上下文 / `dir` | REQ-P0-05/06/10 | 15 |
| `BundleExportTest` | 语言名与方向 / 合并与排序 / 上下文无关 / 原文值 / 不可列举跳过 / 整包不补齐缺译 / 单点一致 / 空 locale / `of` 校验 / 不可变 | REQ-P0-07/10 | 15 |
| `PropertiesSourceTest` | 默认语言基文件合并 / 语种文件 / 按需缓存 / 不补齐 / `|` 普通字符 / 资源缺失静默 / 单文件模式 | REQ-P0-03/01 | 11 |
| `QaConsistencyTest` | 单点与整包一致性：缓存下 / `refresh()` 后 / 不可列举例外 | REQ-P0-07/04 | 3 |
| `QaLogLevelTest` | 日志分级独立断言（DEBUG 仅未命中、WARN 含稳定名、日志异常隔离） | REQ-P0-13 | 8 |
| `aifei/I18nPluginTest` | 装配幂等 / 重名 / 未注册 / 配置校验 / 未声明的来源不实例化 / 停止 / 仅 3 键 / 已删配置键迁移容忍 | REQ-P0-08/02/09 | 15 |
| `web/I18nHandlerTest` | 请求头绑定 / query lambda 同效 / 异常路径清理 / 未装配分支 / 同线程不串 / 取值器异常 / null 取值器 | REQ-P0-06 | 8 |
| `enjoy/directive/DirectiveTest` | `locale=` 位置无关 / 插值 / 嵌套花括号 / 生效 locale / 空白与非法 / 首参为 null 的 key / 字面量不误判 / `|` 普通字符 / 真实引擎 / 同线程不串 | REQ-P0-12 | 12 |
| `DbSourceIntegrationTest` | db 来源真实集成（H2，默认关闭） | REQ-P0-03/04 | 2（跳过） |
| `support/FakeMessageSource`、`support/FakeDbAccessor`、`support/RecordingLogFactory` | 测试替身（非测试类） | — | — |

## 四、需求覆盖结论

| 需求组 | 覆盖用例 | 结论 |
| --- | --- | --- |
| REQ-P0-01 单条取文案与插值 | `I18nKitTest#message*` / `#messageInterpolates*` / `#messageMissingArg*` / `#emptyStringIsHit` / `#fallbackToDefaultLocaleAcrossSources` 等 | PASS |
| REQ-P0-02 来源扩展与故障降级 | `I18nKitTest#overlayOrderFirstHitWins` / `#sourceFailure*` / `#allSourcesFailReturnsKey`；`I18nPluginTest#customSourceRegisteredInOrder` / `#duplicateStableNameFailsStartup` / `#unregisteredSourceFailsStartup` | PASS |
| REQ-P0-03 两个默认来源 | `PropertiesSourceTest` 全类；`DbSourceIntegrationTest`（默认关闭） | PASS（集成默认关闭） |
| REQ-P0-04 缓存与刷新 | `I18nKitTest#cacheHitWithinTtl` / `#refreshClearsCache`；`QaConsistencyTest#consistentAfterRefresh`；`QaLogLevelTest#refreshFailureLogsWarnAndContinuesOtherSources` | PASS |
| REQ-P0-05 规范化与 `localeOf` | `LocaleRulesTest#normalize*` / `#tryNormalize*`；`I18nKitTest#localeOf*`（8 组） | PASS |
| REQ-P0-06 Web 入口绑定与清理 | `web/I18nHandlerTest` 全类（含 `#unassembledWithDeclarationThrowsAndBlankPassesThrough`）；`LocaleRulesTest#contextBindGetClear` | PASS |
| REQ-P0-07 整包导出与一致性 | `BundleExportTest` 全类（含 `#bundleDoesNotFillMissingFromDefaultLocale`）；`QaConsistencyTest` 全类 | PASS |
| REQ-P0-08 配置键最小集 | `aifei/I18nPluginTest#missingDefaultLocale*` / `#illegalDefaultLocale*` / `#illegalLocalesFailsStartup` / `#defaultSourceIsProperties` / `#onlyThreeConfigKeysRecognized` / `#removedCacheKeyConfigIsTolerated` | PASS |
| REQ-P0-09 公共面收敛 | `ArchitectureBoundaryTest#publicSurfaceExact`；`FormatKitTest#exactlyFivePublicStaticMethods`；`ClassFileVersionTest` | PASS |
| REQ-P0-10 语言包元数据 | `BundleExportTest#localeNameComesFromJdk` / `#dirRtlFromJdk`；`LocaleRulesTest#dirComesFromJdk` | PASS |
| REQ-P0-11 格式化 | `FormatKitTest` 全类 | PASS |
| REQ-P0-12 模板指令 | `enjoy/directive/DirectiveTest` 全类（含 `#testNullKeyIae`） | PASS |
| REQ-P0-13 异常与日志纪律 | `QaLogLevelTest` 全类；`I18nKitTest#blankKeyThrows` / `#unassembledCallFails`；`FormatKitTest#null*` / `#illegal*`；`I18nPluginTest#nullPropThrows` / `#nullSourceThrows` / `#addSourceAfterStartFails` | PASS |

门禁断言清单见 `docs/design.md` §10。

## 五、边界保障点

| # | 保障点 | 落点 |
| --- | --- | --- |
| 1 | 公共面精确 6 类型（源码集合 + 反射集合双断言） | 门禁③ |
| 2 | `I18nKit` 恰 7 个公开静态方法、`FormatKit` 恰 5 个 | 门禁③、`FormatKitTest#exactlyFivePublicStaticMethods` |
| 3 | locale 规则唯一定义点（`setLanguageTag` / `ComponentOrientation` 只在 `Locales`；`parseAcceptLanguage` 定义只在 `Locales`、调用点另含 `web/I18nHandler.java`；主源码零 `forLanguageTag`） | 门禁⑦ |
| 4 | 日志分级：未命中 DEBUG、故障 / 跳过 / 降级 / 读取失败 WARN | `QaLogLevelTest` |
| 5 | 单点与整包一致性：缓存下 / `refresh` 后 / 不可列举例外 | `QaConsistencyTest` |
| 6 | 非法时区不被静默吞（`ZoneId.of` 校验） | `FormatKitTest#illegalZoneThrows` |
| 7 | 回退链默认 locale 段不被删 | `I18nKitTest#fallbackToDefaultLocaleAcrossSources` / `#sourceFailureTriggersDefaultLocaleFallback` |
| 8 | 零联网（测试源码仅回环 host） | 门禁⑧ |
| 9 | 嵌套花括号口径（`{{0}}` → `{Bob}`） | `DirectiveTest#testNestedBracesInterpolation`；`I18nKitTest#messageKeepsNonStrictPlaceholders` |
| 10 | `localeOf` 未装配可用且不看白名单 / 不读写上下文 | `I18nKitTest#localeOfWorksWithoutPluginAndIgnoresWhitelistAndContext` |
| 11 | 整包导出不补齐缺译（目标语言包不含仅存在于默认语言的 key） | `BundleExportTest#bundleDoesNotFillMissingFromDefaultLocale` |
| 12 | 指令首参为 `null` 时抛 IAE（`key 不能为空`），非字符串非 null 按 `String.valueOf` | `DirectiveTest#testNullKeyIae` |
| 13 | 未装配 + 非空语种声明抛 `IllegalStateException` 且不留上下文；空白声明直接透传 | `web/I18nHandlerTest#unassembledWithDeclarationThrowsAndBlankPassesThrough` |

**门禁强度由断言本身保证**：门禁以「集合相等 + 逐文件扫描」判定，不依赖文本计数或临时探针。

## 六、遗留风险

1. **`dir` 降级分支无自动化用例**：`ComponentOrientation` 不可用 → `ltr` + WARN 的路径靠代码审查与 jlink 裁剪手测验证。
2. **`db` 真实集成默认关闭**：`Skipped: 2` 即 `DbSourceIntegrationTest`，属纪律要求而非缺陷；改动 db 来源或 SQL 时须执行 `mvn verify -Ddb.integration=true`。
3. **`properties` 改值须重启**：测试以 `PropertiesSourceTest#refreshKeepsSnapshot` 固化该行为，属既定契约。
4. **`ClassFileVersionTest` 在 `target/classes` 不存在时跳过**：纯 IDE 环境可能跳过字节码断言；`mvn clean verify` 下必然存在。
5. **未做物理断网实测**：离线性结论来自「门禁⑧ + 零外网 URL + 零真实外部服务」的组合证据；等价证据为 `-o` 离线模式 + 不可达代理（`127.0.0.1:1`）下 `mvn clean verify` 全绿且日志零下载。
6. **跨 JDK 格式化差异**：用例按跨 provider 稳定性质断言（§二），不承诺跨 JDK 字节级一致。

## 七、验证命令（模块根执行）

```bash
mvn clean verify                                                    # 主验证：0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest,ClassFileVersionTest       # 仅跑双门禁（8+1 例）
mvn test -Dtest=I18nKitTest,FormatKitTest,LocaleRulesTest           # 门面与规则（29+20+15 例）
mvn test -Dtest=BundleExportTest,QaConsistencyTest,QaLogLevelTest   # 导出 / 一致性 / 日志（15+3+8 例）
mvn test -Dtest=DirectiveTest,I18nHandlerTest,I18nPluginTest        # 指令 / Web / 装配（12+8+15 例）
mvn dependency:tree                                                 # 依赖范围核对（provided / test）
mvn verify -Ddb.integration=true                                    # db 真实集成（H2，默认关闭）
```

## 八、新增约定

- 新增用例前先读 `docs/design.md` §4（公共签名）与 §7（行为契约）；**不得**为让用例通过而放宽门禁或扩大公共面。
- 用例中不得自写语种串解析（如 `replace('_','-')` + `forLanguageTag`），需要规范化结果时用 `Locales.normalize` / `tryNormalize`。
- 断言日志分级统一用 `RecordingLogFactory`，只断言级别 + 关键片段，不写死完整消息。
- 涉及公共调用入口的用例须在 `@After` 中清理引擎与上下文（`I18nEngine.clear()` / `Locales.clear()`）。
