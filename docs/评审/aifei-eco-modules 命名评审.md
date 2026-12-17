# aifei-eco-modules 类命名与方法命名评审

- 评审日期：2026-12-17
- 评审范围：33 个模块（19 个库模块 + 14 个示例工程）的 `src/main/java` 全部类型与方法；`*-demo` 区分官方同步件（`cn/aifei/eco/arch/**`、`Generator.java`，按根 `AGENTS.md` 逐字照抄，不在改名建议范围）与本地示例代码
- 评审基准：根 `AGENTS.md`「面向 AI Coding 的设计目标」「极简设计」「极简代码准则」「命名约定（类型后缀语义）」及各模块 `AGENTS.md` / `README.md` / `docs/design.md`
- 评审方式：只读静态评审（7 个批次并行 + QA 抽样复核 25 条关键结论，25/25 可复现）；未修改任何代码、未执行构建；行号为评审时工作区行号
- 口径：评级 `A` 极简 / `B` 良好 / `C` 可精简 / `D` 偏重；优先级 `P1` 高 / `P2` 中 / `P3` 低；影响面：`冻结`（已发布公共面）/ `公共 API（SNAPSHOT）` / `纯内部` / `仅 demo` / `仅文档`
- 冻结提示：`aifei-cache` 已有正式发布版本（仓库记录冻结基线 `1.1.0`，当前主线 `1.2.0-SNAPSHOT`，`aifei-cache/pom.xml:9` 可证）。本报告对 `aifei-cache` 公共 API 的条目一律标注「冻结，不建议改」，只列纯内部可选项，不做任何公共签名改名建议。

> 说明：本报告是评审结论与改造候选清单，不是立即施工单。凡涉及公共 API、契约测试、架构门禁、冻结契约的条目，须先走设计决策（先改 `docs/design.md` 再改代码与测试）。本报告未修改任何文件。

---

## 1. 总体结论

- 共 **151 条**发现：**P1 8 条 / P2 52 条 / P3 91 条**（无 P0）。
- 库模块评级：`A` 4 个（`aifei-id`、`aifei-mq`、`aifei-sentinel`、`aifei-excel`）、`B` 9 个（`aifei-i18n`、`aifei-job`、`aifei-lock`、`aifei-oss`、`aifei-pay`、`aifei-tools`、`aifei-trace`、`aifei-websocket`、`aifei-weixin`）、`C` 6 个（`aifei-audit`、`aifei-cache`（冻结面）、`aifei-email`、`aifei-http`、`aifei-sa-token`、`aifei-sms`）。
- 示例工程评级：`A` 3 个（`excel`、`id`、`trace`）、`B` 9 个、`C` 2 个（`aifei-mq-demo`、`aifei-sentinel-demo`）。
- 整体底子：多数公共类型名实相符，`Util`/`Kit`/`Manager`/实现前缀判定大部分正确，异常族（`XxxException`）、SPI 命名与九子包结构（`aifei-tools`）高度一致。问题集中在四类：

  1. **后缀 / 约定漂移**：`SaTokenAifeiPlugin`（全仓唯一带 `Aifei` 的插件）、`SaTokenDaoForCache`（唯一 `For` 后缀公共类）、`DefaultHttpClient`（未用 `Jdk` 实现前缀）、`PlatformCertManager`（`Manager` 被用作公共值来源类）、`MqHolder`/`OssClients`/`MailClients` 等注册表未统一 `XxxManager`、`aifei-i18n` 的 `defaultSource` 包名含大写字母。
  2. **名实不符或语义含糊**：`OssClient.copyTo(destPlatform, sourcePath, destPath)` 名称与参数序误导；`WebSocketClient/Server#backendType()` 是已删 provider 的概念残留（恒返回 `"jdk"`）；`SentinelRuleLoader` 是绕过 `SentinelKit` 的第二公共入口；`PayNotifyKit.verify` 多重载同名异参；`TraceContext` 与 `TraceKit` 双入口；`HttpKit` 5 个便捷方法零生产调用；`AuditKit` 8 个重载成笛卡尔积；`ApiCaller` 16 个静态方法含死重载；`LockKit` 缺 `withLock` 单表达式入口。
  3. **零引用公共面 / 假想预留**：`SmsMessage`、`PayHolder`（内部死代码）、`MailProvider` SPI（单实现为「未来接入」预留全套）、`MailResult.success` 仓内唯一构造点恒传 true、`I18nHandler.setExtractor` / 无参构造、`PropertiesSource()` 等。
  4. **示例工程跨 14 个漂移**：主页面承载类 3 种（`<Module>DemoService` 10 个 / `HomePageService` 2 个 / `MetaDemoService` 1 个，另 `oss` 双端点）、方法名 `page` vs `index`、返回 `String` vs `Out`；运行态配置镜像 2 种落点；`http-demo` 包名 `demo.demo`；`sentinel-demo` 的 `DemoService` 是唯一无模块前缀的主服务类；`mq-demo` 残留方案代号前缀 `E2*` 及失效文档类名 `MqPageService`。

### 1.1 P1 优先清单（8 条）

| # | ID | 模块 | 建议 | 兼容性 / 门禁 |
|---|---|---|---|---|
| 1 | TR-1 | trace | `TraceContext` 降包级，或至少把 `setTraceId/setSpanId` 降包级，使 `TraceKit` 成为唯一公共入口（消除绕过 trim/回退的误用通道） | 公共 API（SNAPSHOT）；同步 `ArchitectureBoundaryTest#publicSurfaceExact`（根包 6 + web 2）与 design §5，先过设计决策 |
| 2 | LK-1 | lock | 新增 `LockKit.withLock(name, lease, Supplier<T>)` 单表达式入口：抢不到返回 `null`、存储故障照抛 `LockException`、finally 释放；保留 `tryLock` 两重载 | 公共 API（SNAPSHOT）新增方法；同步 README/design/测试；不新增文件、不触门禁 |
| 3 | WX-01 | weixin | `PlatformCertManager` → `PlatformCertKeySource`（`Manager` 专指 internal 注册表；本类实为公钥来源） | 公共 API（SNAPSHOT）；不触门禁；同步 `WxPayConfig` javadoc、design、接入规范、测试 |
| 4 | P-01 | pay | 删除死代码 `internal/PayHolder`，文档统一指向 `PayChannelManager` | 纯内部非承诺；AGENTS/design/testing 文档同步 |
| 5 | S-01 | sms | 删除零引用公共类型 `SmsMessage`（根包 5→4），同步两份测试名单与文档 | 公共 API（SNAPSHOT）；触 `PublicApiContractTest` 与 `ArchitectureBoundaryTest` 类型名单 |
| 6 | SAT-01 | sa-token | `SaTokenAifeiPlugin` → `SaTokenPlugin` 并移入 `satoken.aifei` 包，对齐主源码 15 个 `*Plugin` 惯例 | 公共 API（SNAPSHOT）；触 `KernelBindingTest.ROOT_PUBLIC_TYPES`；同步 README/design/CODEBUDDY/demo/测试 |
| 7 | AUD-01 | audit | `AuditKit` 8 个重载收敛为 4 个（`record` 2 + `recordFailure` 2），统一 `(action, type, desc, target)` 参数序 | 公共 API（SNAPSHOT）；同步 `Manual*` 测试与 README；不触 G-01（G-01~G-15 需复跑） |
| 8 | D01 | demo（10 个） | 统一 14 个 demo 主页面入口约定：推荐 `<Module>DemoService.page()`；`sentinel/websocket` 的 `HomePageService.index()` 并入（或改 `page()` 并返回 `Out.of().view(...)`）；`oss` 收敛双端点；`i18n` 保留 `Out page(In)` 并在 README 注明；URL 可不变 | 仅 demo；不改路由路径时页面无感；同步 README 表格 |

---

## 2. 19 个库模块全景

| 模块 | 主文件 | 公共类型（含接入/SPI） | 门面 / 关键公共方法 | 评级 | 首要发现 |
|---|---|---|---|---|---|
| aifei-audit | 24 | 20（含嵌套、SPI） | AuditKit 8 | **C** | AuditKit 8 重载；AuditEvent 扁平/分组双套访问器 |
| aifei-cache | 33 | 27（根 6 + 实现/接口；另包级 NullValue） | CacheKit 26 + CounterKit 19 | **C（冻结面）** | 45 个镜像方法与三重载造成 API 过载（冻结）；`CacheProviderManager` 实例化怪癖 |
| aifei-email | 19 | 6（根 5 + spi 1） | MailKit 4 | **C** | 单实现 `MailProvider` SPI 整套预留；`MailResult` 恒真字段 |
| aifei-excel | 14 | 6 | Excel 10 + ExcelReadUtil 1 + ExcelWriteUtil 4 | **A** | 极简；仅 internal 两处小项 |
| aifei-http | 18 | 7（根 6 + 接入 1） | HttpKit 7；HttpRequest 26；HttpResponse 9 | **C** | HttpKit 5 便捷方法零生产调用；`DefaultHttpClient` 未用 `Jdk` 前缀 |
| aifei-i18n | 30 | 9 承诺（+非承诺 public 8） | I18nKit 6 + FormatKit 7 | **B** | `defaultSource` 包名大写；零引用公共成员 |
| aifei-id | 19 | 4 | IdKit 2 | **A** | 公共面最小；仅 internal 工具命名 |
| aifei-job | 25 | 7 | JobKit 2 | **B** | `state/snapshot/installedState` 词汇漂移；JobErrors 不对称 |
| aifei-lock | 9 | 5（根 3 + LockPlugin + CacheLockStore） | LockKit 2 | **B** | 缺 `withLock` 单表达式入口；LockErrors 工厂风格混用 |
| aifei-mq | 32 | 8 根（+ MqPlugin） | ProducerKit 5 + ConsumerKit 4 | **A** | `MqHolder` 未用 Manager；`MemoryMqProvider` 多带 `Mq` 中缀 |
| aifei-oss | 16 | 6 根（+ 接入 2） | OssKit 3 | **B** | `copyTo` 名与参数序；`OssClients` 未用 Manager |
| aifei-pay | 54 | 10 承诺（根 4 + model 4 + spi 2；另 aifei 3） | PayKit 3 + PayNotifyKit 6；PayClient 4 | **B** | `PayHolder` 死代码；`verify` 重载；V2/V3 命名与重复凭据选择 |
| aifei-sa-token | 15 | 8 | 无 Kit；SaTokenInterceptor 6 | **C** | 唯一 `*AifeiPlugin`；唯一 `For` 后缀；undertow 两套前缀 |
| aifei-sentinel | 6 | 5 | SentinelKit 2（另 SentinelRuleLoader 4 公开 static） | **A** | `SentinelRuleLoader` 是第二公共入口并暴露 SDK 类型 |
| aifei-sms | 21 | 7（根 5 + spi 2） | SmsKit 4 | **C** | `SmsMessage` 零引用公共类型；README 示例不可编译 |
| aifei-tools | 64 | 28 承诺（+ internal 非承诺） | 9 工具合计 41 静态 | **B** | 三个 Kit 与根 AGENTS Kit 定义字面冲突；`IpSearcher`/「会话」三名 |
| aifei-trace | 8 | 8（根 6 + web 2） | TraceKit 8 | **B** | `TraceContext` 双入口绕过 `init` 校验；`startSpan` 命名 |
| aifei-websocket | 30 | 15 根（+ 接入 3） | WebSocketUtil 2；Client 10 / Server 9 / Session 9 | **B** | `backendType()` 概念残留；配置基类 setter 断链式 |
| aifei-weixin | 72 | 72 | 约 285 公共方法 | **B（pay 子包 C）** | `PlatformCertManager` 误用 Manager；`ApiCaller` 死重载与命名 |

---

## 3. 14 个示例工程全景

| demo | 本地类数 | 本地方法数（约） | 主页面入口 | 评级 | 备注 |
|---|---|---|---|---|---|
| aifei-audit-demo | 14 | 98 | `AuditDemoService.page(): String` | B | `SinkCounters` 自增方法无动词；`failMode` 同名重载 |
| aifei-email-demo | 10 | 62 | `EmailDemoService.page(): String` | B | 两个 Bridge 落在库包名下且命名不成对 |
| aifei-excel-demo | 6 | 98 | `ExcelDemoService.page(): String` | A | 结构最收敛；仅 `ConsoleLog.HISTORY` 可见性小项 |
| aifei-http-demo | 8 | 140 | `HttpDemoService.page(): String` | B | 包名 `demo.demo`；`DemoAppConfig` 兼带 URL 推导 |
| aifei-i18n-demo | 7 | 115 | `I18nDemoService.page(In): Out` | B | 唯一 `page()` 返回 Out 且带 model 的变体 |
| aifei-id-demo | 6 | 106 | `IdDemoService.page(): String` | A | 镜像 getter 塞在 `DemoAppConfig` |
| aifei-job-demo | 16 | 116 | `JobDemoService.page(): String` | B | 唯一另立 `DemoRuntimeConfig`；任务方法名偏口语 |
| aifei-mq-demo | 12 | 224 | `MqDemoService.page(): String` | C | `E2*` 代号前缀；监听器前缀不齐；design 残留 `MqPageService` |
| aifei-oss-demo | 4 | 21 | `OssDemoService.index(): String` + `page(...): Out` | B | 同服务双端点 `index`/`page` |
| aifei-sentinel-demo | 6 | 18 | `HomePageService.index(): String` | C | 唯一 `DemoService`（无模块前缀）；`slow`/`detail` 未标 `@Path` |
| aifei-sms-demo | 10 | 59 | `SmsDemoService.page(): String` | B | `ReceiptRecorder` 缺 `Mock` 前缀 |
| aifei-tools-demo | 18 | 258 | `MetaDemoService.page(): String` | B | `IpGeoManager` 后缀与根约定冲突 |
| aifei-trace-demo | 6 | 91 | `TraceDemoService.page(): String` | A | 命名统一；`ConsoleLog` 体量偏大 |
| aifei-websocket-demo | 8 | 62 | `HomePageService.index(): String` | B | 主页入口与 sentinel 同为例外写法 |

---

## 4. 跨模块一致性议题

| # | 议题 | 现状 | 建议 | 关联条目 |
|---|---|---|---|---|
| X-A | 取已装配实例的入口名 | mq/cache 用 `use()`/`use(name)`；oss 用 `defaultClient()`（已有 `use(String)`）；http 用 `client()` | 统一为 `use()`/`use(name)`：`OssKit.use()` + `use(platform)`、`HttpKit.use()`；`defaultClient()` 保留为兼容别名 | X-1 |
| X-B | 值对象访问器风格 | mq/ws/http 为无前缀访问器 + 静态工厂；oss/weixin(部分)/tools 为 `getXxx`；i18n 无前缀；sms/pay 为 `getX`；样式对象 `OssObject` 自身也混用 | 不强行回溯存量（公共 API 冻结）；根 `AGENTS.md` 记默认口径，新代码向无前缀访问器看齐 | X-2、E-05、I-05、OSS-3 |
| X-C | boolean 读取命名 | 接口层多用 `isXxx`；配置/结果出现 `autoReconnect()`、`reuseAddress()`、`isSucceed()`、`cacheNull()` | 新代码统一 `isXxx()`；新增 `isAutoReconnect()`/`isSuccess()` | WS-3、WX-11、CA-2 |
| X-D | 注册表命名 | `CacheProviderManager`/`MqProviderManager`/`MailProviderManager`/`PayChannelManager`/`MaskManager`/`SourceManager` 已符合「`XxxManager` 在 `internal`」；`MqHolder`/`OssClients`/`MailClients` 未对齐 | 三个内部注册表改 `XxxManager` 系列（`MqInstanceManager`/`OssClientManager` 等），并统一 `MqProviderManager` 与发现类职责命名 | MQ-1、OSS-1、E-04 |
| X-E | 根 AGENTS 的 Kit 定义 vs 无 Plugin 模块 | 根 `AGENTS.md:118` 称 Kit「取用前依赖 `Plugin.start()` 装配完成」；`aifei-tools` 无 `*Plugin` 却有 `IpKit`/`CaptchaKit`/`MaskKit`（操作进程内全局开关/存储） | 不改名；根 `AGENTS.md` 补充「无 Plugin 模块：操作进程内全局开关/注册表/进程内存储的门面同用 Kit；Util 仍限纯函数」 | D-01 |
| X-F | 未装配 / 未启动异常术语 | pay 用 `notInstalled`，sms/email 用 `notStarted` | 统一英文术语，异常消息字面量（逐字契约）不动 | P-06 |
| X-G | 配置可变对象的链式风格 | websocket 配置基类 setter 返回 `WebSocketConfig`，子类链式只在一个方向成立 | 基类改自类型泛型或子类协变覆写；文档给出正确用法 | WS-2 |
| X-H | 跨模块同名类型 | `cn.hg.aifei.mq.Message` 与 `cn.hg.aifei.websocket.Message` | 不改名（领域词，破坏面大）；各自 README/design 加同名提示 | X-3 |

---

## 5. 分模块发现明细

### 5.1 aifei-audit（C）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| AUD-01 | `AuditKit.java:32-158` | 8 个静态方法：`record` 4 重载 + `recordFailure` 4 重载，且 `record(action, type, desc, target)` 的 `type` 在 `desc` 前，与 `@Audit`（`Audit.java:30-65`）顺序不一致 → 收敛为 4 个：`record(action, desc, target)`、`record(action, type, desc, target, extensions)`、`recordFailure(action, desc, target, error)`、`recordFailure(action, type, desc, target, errorCode, errorMessage)`，统一 `(action, type, desc, target)` 顺序 | 公共 API（SNAPSHOT） | P1 |
| AUD-02 | `AuditEvent.java:651-788`（对照 270-590） | 20 个扁平 getter 与 6 个分组 getter 双入口并存；`getAction()` 返回码而 `getActionInfo().getAction()` 同义 → 与既有公共面瘦身决策合并、二选一，不单独改名；若保留扁平可评估 `getActionCode()` | 公共 API（SNAPSHOT）；G-01/G-12 与 AGENTS/design/README | P2 |
| AUD-03 | `Audit.java:44,65`、`AuditEvent.java:557-584,736-743`、`AuditConfig.java:131,145`、`EventFactory.java:119,128` | 同一「入参/返回值摘要」概念三套词汇：注解 `args()/out()`、配置 `argsEnabled()/outEnabled()`、字段 `inSummary/outSummary`、Builder `inSummary()/out()` → 字段与落库列冻结不动；文档统一称「返回值摘要」；下版评估注解属性 `recordArgs()/recordOut()` | 公共 API（SNAPSHOT，注解属性）/文档 | P2 |
| AUD-04 | `AuditConfig.java:138`（对照 :145,:152） | `maxLength()` 实为入参摘要上限，返回值上限叫 `outMaxLength()` → `argsMaxLength()` | 纯内部 | P2 |
| AUD-05 | `internal/SafeInvoker.java:23,168,182,196` | 名只表「失败隔离」，还承担唯一日志写入、类加载、主机名解析；`supply` 与 `supplyObject` 仅差泛型 → 维持可接受；若拆：日志/主机名到 `AuditLog`，`SafeInvoker` 只做隔离（触 G-03/G-09） | 纯内部（门禁锁定文件名） | P2 |
| AUD-06 | `internal/Truncator.java:26,47,69` | 名只表截断，还做参数位脱敏、容器/二进制分流、摘要拼装 → 不改名（G-08 断言文件名与 `summary(`/`truncate(`） | 纯内部（门禁锁定） | P3 |
| AUD-07 | `AuditEvent.java:228,362,557` | 分组类型后缀不统一（`Access`/`ActionInfo`/`Params`/`Outcome`），`Terminal`/`Access` 属 `Source` 却与 `Source` 平级嵌套 → 若做公共面重构则统一后缀并收进 `Source` | 公共 API（SNAPSHOT） | P3 |

### 5.2 aifei-cache（C，1.1.0 冻结基线，公共 API 不建议改）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| CA-1 | `Cache.java:84,142,110` | `expire(...)`/`expireIfEquals(...)` 语义为续期，读取侧叫 `getTtl(...)` → 1.x 不动；下个大版本评估 `renewTtl`/`renewTtlIfEquals` | 冻结（1.1.0） | P3 |
| CA-2 | `Cache.java:195`、`internal/Config.java:166,170` | `cacheNull()` 名词式 boolean，`Config` 中 getter/setter 同名 `cacheNull`/`cacheNull(boolean)` → 冻结面不改；文档保持单术语 | 冻结 / 内部 | P3 |
| CA-3 | `internal/CacheValidator.java:32,43` | 同族两个布尔判定 `isValidCacheNameAndKey`（肯定）与 `isInvalidCounterNameAndKey`（否定）极性相反且不成对 → 统一为肯定式 `isValidCounterNameAndKey`（调用处取反）或统一否定式；规则与异常消息不变 | 纯内部 | P2 |
| CA-4 | `internal/Config.java:24,148` | 抽象类 `Config` 名过泛，兼「实例配置值对象」与「静态解析/校验工具」→ 保留单类，javadoc 点明双重身份；或内部改名 `CacheConfig` 使 `CaffeineConfig`/`RedisConfig` 成层级 | 纯内部 | P3 |
| CA-5 | `internal/CacheProviderManager.java:21,36,49`、`CachePlugin.java:28,72,142` | 无实例字段、数据在静态 `PROVIDERS`，却以 `new CacheProviderManager()` 调用；兄弟 `CacheManager` 全静态 → 改全静态 + 私有构造，`types()`→`supportedTypes()`，`CachePlugin` 删字段 | 纯内部 | P2 |
| CA-6 | `internal/AbstractCacheProvider.java:30,48,20-23` | 模板方法 `initConfig` 与钩子 `buildConfig` 一字之差、职责不同；`:20-23` 重复声明接口已有的 `type()`/`buildCache(...)` → `initConfig`→`assembleConfig`（或 `buildConfig` 作模板 + 子类钩子 `applyBackendConfig`）；删重复 abstract 声明 | 纯内部 | P3 |
| CA-7 | `internal/KeyRanges.java:17,33` | 类名「范围」，实为筛选 + 排序 + 分页，方法 `select` 过泛 → 改名 `KeyPaging`（或 `KeyPage`）+ `page(...)`；调用点 2 处 | 纯内部 | P3 |
| CA-8 | `caffeine/CaffeineLocks.java:12` | 与 Caffeine 无关的纯 JDK 分段锁 → 改名 `LockStripes`（包私有，不新增公共类型） | 纯内部（包私有） | P3 |
| CA-9 | `redis/RedisCacheProvider.java:30`、`RedisConfig.java:40`、`RedisCache.java:30` | 包/类名 `Redis*`，但后端类型标识 `jedis`、配置分段 `cache.jedis.*` → 字面量与配置键属已发布格式不改；README/文档说明对应关系 | 冻结（配置格式） | P3（不建议改） |
| CA-10 | `redis/RedisCache.java:81`、`caffeine/CaffeineCache.java:71`（调用 `RedisCacheProvider.java:43`、`CaffeineCacheProvider.java:36`） | provider 把配置值拆成位置参数重复传入，连排 `long/boolean` 易错位；`RedisCache(RedisConfig)` 已存在 → provider 改用单参构造；`CaffeineCache` 增对称构造或把测试构造降包级 | 非承诺实现类（测试同步） | P2 |

### 5.3 aifei-email（C）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| E-01 | `spi/MailProvider.java:20-37`、`internal/MailProviderManager.java:24-117`、`internal/smtp/SmtpMailProvider.java:20`、`META-INF/services/cn.hg.aifei.email.spi.MailProvider`、`MailErrors.java:93-118` | 为首期唯一实现 SMTP 预留整套公共 SPI + ServiceLoader + 类型索引 + 查重异常 + 类加载器钩子 → 过设计决策后删除 SPI/发现层，`EmailPlugin` 直接构建 SMTP 客户端（公共面 6→5） | 公共 API（SNAPSHOT）+ 契约/门禁/文档/资源 | P2 |
| E-02 | `MailResult.java:16-55`、`SmtpMailSender.java:26,62` | 三字段中 `success` 仓内唯一构造点恒传 true、`message` 恒 `"sent"`；`getMessage()` 与异常消息易混 → 精简为 `MailResult(String channelName)` 或文档标注恒真；删字段需同步契约测试/README/design/demo | 公共 API（SNAPSHOT） | P2 |
| E-03 | `MailMessage.java:19-21,57,64-129,175-350` | 25 个公共方法；`to/cc/bcc` 各有 `String...` 与 `List` 双份，`attachment/attachments` 两套；互斥校验滞后到发送期；`htmlTemplate` 实为模板名 → 删零调用的 `cc(List)/bcc(List)/attachments(Map)`；互斥校验前移到 `build()`；文档/名称强调 templateName | 公共 API（SNAPSHOT） | P2 |
| E-04 | `internal/MailClients.java:23,97,131`、`MailProviderManager.java:24`、`smtp/SmtpClientFactory.java:29-61` | 按名取实例注册表叫 `MailClients`，`Manager` 名被「Provider 发现缓存」占用；`SmtpClientFactory` 同时是配置键/默认值唯一定义点 → 注册表与发现类命名统一（如 `MailChannelManager` + `MailProviderFinder`），或三模块统一口径 | 纯内部 | P3 |
| E-05 | 值对象访问器（email/sms `getX/isX` vs pay/weixin 字段式 vs i18n/tools 无前缀或 `getXxx`） | 生态值对象访问器风格不统一 → 根 `AGENTS.md` 裁决口径；存量冻结、新代码执行 | 跨模块文档/公共 API | P3 |
| E-06 | `smtp/SmtpMappers.java:47`、`SmtpMailSender.java:60` | `toSms4jMessage(MailMessage)` 返回内部 `MappedMessage`，名字写成「转成 sms4j 消息」 → `toMappedMessage` 或 `map` | 纯内部 | P3 |

### 5.4 aifei-excel（A）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| E-01 | `internal/easyexcel/RowMapper.java:140` | `public List<FieldMeta> fields()` 全仓零引用且返回包私有类型 → 删除 | 纯内部 | P3 |
| E-02 | `Excel.java:122,136,161,181`（对照 :78,:94）、`internal/easyexcel/ExcelWriterAdapter.java:57,78` | 静态入口 `read` 为动词、`writer/template` 为名词；同一写入动作公共叫 `write(rows)`、适配器叫 `appendRows(rows)` → 公共名不改；适配器 `appendRows`→`writeRows` 对齐 | 内部（公共不改） | P3 |
| E-03 | `internal/easyexcel/RowMapper.java:41`（389 行） | 单类同时承担字段元数据、表头解析、双向映射、值转换、类型校验 → 不拆（唯一定义点）；类 javadoc 列明 5 项规则 | 纯内部/文档 | P3 |

### 5.5 aifei-http（C）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| HTTP-1 | `internal/DefaultHttpClient.java:30` | 实现 `HttpClient` 的类叫 `DefaultHttpClient`，未用 `Jdk` 实现前缀（根 AGENTS 示例即 `JdkHttpClient`，同模块有 `JdkHttpTransport`） → 改 `JdkHttpClient` | 纯内部；同步 HttpPlugin/测试/文档 | P2 |
| HTTP-2 | `HttpKit.java:55-111` | 7 个静态方法中 5 个（`exec(HttpRequest.get/post/put/delete/head(url))` 便捷形态）零生产调用、不设 Content-Type、无 patch，语义弱于 `HttpRequest` → 公共面收敛为取实例 + `exec(HttpRequest)`，删 5 便捷方法 | 公共 API（SNAPSHOT） | P2 |
| HTTP-3 | `HttpRequest.java:161,176,195` | `header(name, value)` 覆盖，而 `query(name, value)` 追加，同为名词式修改器 → 签名不动，`query` javadoc 首句写明「追加，不覆盖同名参数」 | 公共 API（文档） | P3 |
| HTTP-4 | `HttpRequest.java:229,241`、`HttpResponse.java:94,102` | `body(null)` 编译期二义；`header(name)` 返回首值 String、`headers(name)` 返回 List，仅差一个 `s` → 文档注明需 `(String) null`/`(byte[]) null` 强转；`headers(name)` 可改 `headerValues(name)` | 公共 API（SNAPSHOT） | P3 |
| HTTP-5 | `HttpRequest.java:293,310,412`、`HttpResponse.java:130`、`HttpInterceptor.java:66` | 次数术语 `retryTimes()`/`retry(...)`/`attempts()`/`attempt()` 混用，`attempt.attempt()` 拗口 → 现名可接受；破坏性变更时索引改 `index()` | 公共 API（SNAPSHOT） | P3 |

### 5.6 aifei-i18n（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| I-01 | `defaultSource/PropertiesSource.java:7`（同 `DbSource.java:7`、`KvSource.java:7`） | 包名 `cn.hg.aifei.i18n.defaultSource` 含大写 S，全仓唯一含大写包名 → 改 `defaultsource`（非承诺包）；同步 `ArchitectureBoundaryTest.DEFAULT_SRC`、测试/import、design §5.1 | 非承诺公共包/门禁常量 | P2 |
| I-02 | `web/I18nHandler.java:52` | `public I18nHandler<I,O> setExtractor(LocaleExtractor<I>)` 全仓零引用，与构造器能力重叠 → 保留（冻结面）或 README 给链式示例；按设计决策评估移除 | 公共 API（SNAPSHOT） | P2 |
| I-03 | `web/I18nHandler.java:34` | 无参构造零引用（demo 使用单参构造） → 与 I-02 一并收敛，或 README 写清「无参 = 不提取头，落默认 locale」 | 公共 API（SNAPSHOT） | P3 |
| I-04 | `defaultSource/PropertiesSource.java:49,111` | 无参构造零引用；`refresh()` 为空覆写 → 删无参构造（`PropertiesSource(String)` + `DEFAULT_RESOURCE` 已覆盖）；去空覆写或注明「改值须重启」 | 非承诺类型/测试 | P3 |
| I-05 | `LanguageBundle.java:68,73,78,83`（对照 tools 值对象 `getXxx()`） | i18n 值对象无 get 前缀，tools 值对象全 `getXxx` → 不改名；根 `AGENTS.md` 记默认口径 | 文档 | P3 |
| I-06 | `I18nException.java:18` | 非 final（同批 tools 11 个异常与 `ExcelException` 均 `public final`） → 收紧为 `final` | 公共 API（收紧，低风险） | P3 |
| I-07 | `web/LocaleExtractor.java:22,28` | 名像产出 Locale，实为返回原始 Accept-Language 头串 → 冻结不改；javadoc 统一术语，下个大版本评估 `AcceptLanguageExtractor` | 公共 API/文档 | P3 |
| I-08 | `enjoy/directive/DirectivePageState.java:27,36,41,50` | `setPageLang/pageLang` 与 `setPageDirOverride/pageDirOverride` 名称不对称 → 非承诺可统一（都带/都不带 Override）或 javadoc 一行说明差异 | 非承诺实现 | P3 |
| I-09 | `enjoy/directive/DirectiveArgs.java:41` | `effectivePageLang()`（页面级语言优先级链）藏在「实参处理」类 → 不强制迁；design §9.3 标注唯一定义点，或移入 `DirectivePageState` | 非承诺实现/文档 | P3 |
| I-10 | `MessageSource.java:35,40`（对照 `I18nKit.java:57`） | 扩展点 `get(key, locale)` key 在前，门面 `message(locale, key, ...)` locale 在前 → 不改签名；`MessageSource` javadoc 加一句顺序相反提示 | 公共 API/文档 | P3 |

### 5.7 aifei-id（A）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| ID-01 | `internal/CacheAccess.java:45`、`internal/IdDeps.java:45,56` | 依赖探测两个静态工具：`CacheAccess.requireSharedCounter()` 与 `IdDeps.requireCache()/requireLock()` → 将 `requireSharedCounter()` 并入 `IdDeps` 并删 `CacheAccess`（或改名 `CacheCounter`） | 纯内部 | P3 |
| ID-02 | `internal/SegmentStore.java:32`、`CacheSegmentStore.java:50`、`LocalSegmentStore.java:40` | 接口方法 `nextSegmentMax(String key, int step, Duration ttl)` 读不出「领下一段并返回该段上界」 → `nextSegment()` + javadoc 写明返回上界，或 `allocateMax()` | 纯内部 | P3 |
| ID-03 | `internal/IdErrors.java:41-100` | 六个 `config*` 异常工厂命名各异且与 audit/job 的 `configInvalid(key, raw, rule)` 不一致 → 统一 `configInvalid(...)` 系列，消息字面量不变 | 纯内部 | P3 |
| ID-04 | `IdKit.java:50`、`internal/IdHolder.java:63` | `nextIdStr()` 用缩写；`IdHolder.get()` 与 audit `AuditHolder.snapshot()` 不一致 → `nextIdStr()` 保留（短名是优点）；`IdHolder.get()`→`snapshot()` 可选 | 公共（不动）/内部 | P3 |

### 5.8 aifei-job（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| JOB-01 | `JobKit.java:46`、`internal/JobStore.java:114,147,159` | 同一视图三名 `state()`/`installedState()`/`snapshot()`；`state()` 单数却返回 `Map<String,JobEvent>` → 内部统一 `snapshot()`/`installedSnapshot()`；`JobKit.state()` 保留并在 javadoc 写明「按任务名索引的最近终态快照」 | 纯内部/文档 | P2 |
| JOB-02 | `internal/JobEvents.java:24,52,61`、`JobEvent.java:92` | 装配动词 `JobEvent.of(...)` 与 `JobEvents.assemble(...)` 并存，`assemble` 只是 `of` 转手 → 统一经 `assemble` 或删 `assemble` 让 `of` 唯一 | 纯内部 | P3 |
| JOB-03 | `aifei/AifeiJobContainer.java:25` | 包名已含 `aifei`，类名再冠 `Aifei`（全仓唯一 `Aifei*` 实现类） → 可保留（`Aifei` 即实现前缀），或 `DefaultJobContainer` | 纯内部（不改名亦可） | P3 |
| JOB-04 | `internal/JobErrors.java:146,157` | `prototypeBean(taskName, typeName)` 与 `listenerPrototype(typeName)` 词序相反、参数数不同 → 统一 `prototypeBean`/`listenerPrototype` 系列词序；消息字面量不动 | 纯内部 | P3 |
| JOB-05 | `JobEvent.java:92` | `public static JobEvent of(...)` 自述内部装配入口却公开（跨包所限） → 不改，javadoc 补「非承诺 API，消费方不得自行构造」 | 公共 API（文档） | P3 |
| JOB-06 | `internal/JobConfig.java:131` | `poolQueue()` 对应 `job.pool.queue`，与 `poolSize()` 不对称 → `poolQueueSize()` | 纯内部 | P3 |

### 5.9 aifei-lock（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| LK-1 | `LockKit.java:50,68` | 仅 `tryLock(name, lease)`/`tryLock(name, lease, wait)`；README 五处场景样板 4–6 行 → 新增 `withLock(String name, Duration lease, Supplier<T> action)`：抢不到返回 `null` 且不执行、存储故障照抛 `LockException`、finally 释放；保留原两重载 | 公共 API（SNAPSHOT） | P1 |
| LK-2 | `internal/LockErrors.java:46-150` | 12 个静态工厂三种风格：`notSharedStore()`/`blankName()` 像布尔谓词、`capabilityCheckFailed(cause)` 过去分词、`wrap(operation, name, cause)` 用 String 传操作名 → 统一 `newXxx` 或压缩为 2–3 个通用工厂；消息字面量原样保留 | 纯内部 | P2 |
| LK-3 | `internal/LockNames.java:16,41,61` | 类名「Names」还装 `newToken()`、`CACHE_NAME`；`requireValid(name)` 省略宾语 → `requireValid`→`requireName`；`CACHE_NAME` 移入唯一使用处 `CacheLockStore` | 纯内部 | P3 |
| LK-4 | `cache/CacheLockStore.java:47` | 静态 `open()` 只做 `CacheKit.use()` + CAS 校验 + 包装，无 I/O、无 close 配对 → `fromMainCache()` 或 `forMainCache()`；唯一调用点 `LockPlugin.java:36` | 纯内部（cache 子包） | P3 |

### 5.10 aifei-mq（A）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| MQ-1 | `internal/MqHolder.java:22,48-88` | 按实例名登记/取用的静态注册表叫 `MqHolder`，同包 `MqProviderManager` 已用 `*Manager` → 改名 `MqInstanceManager`，同步 MqPlugin/ProducerKit/ConsumerKit/测试/design/AGENTS | 纯内部 | P2 |
| MQ-2 | `memory/MemoryMqProvider.java:16` | 7 个 provider 仅 memory 多带 `Mq` 中缀；同包兄弟是 `MemoryMessageBus` → 改 `MemoryProvider`（同步 services 一行与文档） | 纯内部 SPI | P3 |
| MQ-3 | `internal/MqProviderManager.java:30,40,91,104`、`MqPlugin.java:33,68` | 状态全在静态 `PROVIDERS`，插件却每次 `new MqProviderManager()` 并以实例调用 → 可保持，或改全静态/注明「无状态门面」 | 纯内部 | P3 |
| MQ-4 | `Producer.java:24,34,44`、`ProducerKit.java:50-76` | `send(String, byte[])` 与 `send(String, String)` 并存，javadoc 称 null 抛 IAE，但 `send(topic, null)` 编译期二义 → 签名不改，javadoc 注明需 `(String) null`/`(byte[]) null` 强转 | 文档 | P3 |

### 5.11 aifei-oss（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| OSS-1 | `internal/OssClients.java:26,56-138` | 按平台登记/取用的静态注册表叫 `OssClients`，未用 `XxxManager` → 改 `OssClientManager` | 纯内部 | P2 |
| OSS-2 | `OssClient.java:149`（对照 :138） | `copyTo(String destPlatform, String sourcePath, String destPath)`：首参是平台、参数序与 `copy(sourcePath, destPath)` 相反，全仓零测试/零 demo 调用 → `copyTo(String sourcePath, String destPlatform, String destPath)` 或改 `copyToPlatform(destPlatform, sourcePath, destPath)`，并补契约测试 | 公共 API（SNAPSHOT） | P2 |
| OSS-3 | `OssFileInfo.java:59,75-117`、`OssPage.java:28,40-62`、`OssObject.java:24-36` | 值对象公有构造 + `getXxx()`；`OssObject` 混用 `getContentLength()/getContentType()` 与 `bytes()/writeTo(out)`；`getContentLength()` 与 `OssFileInfo.getSize()` 同义异名 → 记录「OSS 值对象 JavaBean 风格」为有意差异；至少把 `getContentLength()` 对齐 `getSize()` | 公共 API（SNAPSHOT） | P3 |
| OSS-4 | `aifei/OssConfigLoader.java:39,77,107` | `public final` 却把 `internal.OssConfig` 写进公共方法签名；测试在根包 → 降包级并把 `OssConfigTest` 迁入 `oss.aifei` 包 | 纯内部/测试 | P3 |

### 5.12 aifei-pay（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| P-01 | `internal/PayHolder.java:17-99` | 完整实现 `install/client/verifier/clear`，全仓（main/test/demo）零引用；真实持有者 `PayChannelManager`；AGENTS/design/testing 仍写 `PayHolder` → 删除 `PayHolder`，文档统一指向 `PayChannelManager` | 纯内部 + 文档 | P1 |
| P-02 | `PayHandler.java:23,68-74`、`PayPlugin.java:65-68` | `success/failure(channel)` 实为按 `"wxpay".equals(channel)` 返回 JSON 应答体，其余返回 `"success"/"failure"` → 改名 `responseBody(channel, ok)` 或 `ack/failBody`，渠道应答文本收敛到通道应答定义点 | aifei 非承诺构件 + 测试 | P2 |
| P-03 | `PayNotifyKit.java:35,43,50,57,64,76` | `verify/verifyAndParse` 各 3 形态，`(String merchantId, Map)` 与 `(String merchantId, String formBody)` 同名，测试出现 `(String) null` 强转 → 收敛为显式 channel 主签名 + 最多一种默认通道便捷形态，或 String 重载改 `verifyForm/verifyAndParseForm` | 公共 API（SNAPSHOT） | P2 |
| P-04 | `PayVerifier.java:76,112-140`、`AliPayV2Verifier.java:64-90`、`PayDeps.java:84-86`、`AliPayV2PayKernel.java:21`、`IjpayPayKernel.java:25` | V3 核心叫通用名 `PayVerifier`、V2 叫 `AliPayV2Verifier`；`requireKernel()` 只是 `requireV3Kernel()` 别名；两处各复制 `candidates()` 凭据选择；词形 `AliPay`/`Ijpay` 不一 → `PayVerifier`→`AliPayV3Verifier`；删别名统一 `requireV3Kernel()`；抽 `PayVerifyKeys.candidates` 唯一定义点；统一 V2/V3 适配器命名与可见性 | 纯内部 | P2 |
| P-05 | `PayKit.java:17-18`、`PayConfig.java:325` | 通用 `PayKit` 上挂 `GATEWAY_SANDBOX/GATEWAY_PRODUCTION` 两个支付宝专用 URL，被门禁 a04 字面量白名单锁死 → 保留现名并补强 javadoc「支付宝网关」；长期改名须先设计决策并同步 a04 与 8 处测试引用 | 公共 API（SNAPSHOT）+ 门禁 | P3 |
| P-06 | `PayConfig.java:196`（对照 `PayAppConfig.java:133`）、`PayErrors.java:26,120` | 同为证书模式判断：`certMode()` vs `isCertMode()`；未装配异常 `notInstalled` vs sms/email `notStarted` → 统一 `certMode()` 与未启动英文术语，异常消息逐字契约不动 | 纯内部 | P3 |
| P-07 | `PayChannelManager.java:75`、`AliPayChannelVerifier.java:30` | `isStarted()`/`delegate()` 为 public，全仓 0 调用 → 删除或降包级/私有 | 纯内部 | P3 |
| P-08 | `PayNotify.java:79-85`、`spi` 包布局 | 值对象 `PayNotify` 与 SPI 监听器同放 `spi`，且混有从 params 派生的 getter → 包位置受 G-01 锁定不迁移；javadoc 标注派生 getter 取值来源 | 公共 API（文档） | P3 |

### 5.13 aifei-sa-token（C）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| SAT-01 | `SaTokenAifeiPlugin.java:28` | 主源码 15 个 `*Plugin` 中唯一带 `Aifei`（13 个在 `<module>.aifei` 包叫 `XxxPlugin`，另 2 个在根包：`CachePlugin` 与它） → 改名 `SaTokenPlugin` 并移入 `satoken.aifei` | 公共 API（SNAPSHOT）；触 `KernelBindingTest.ROOT_PUBLIC_TYPES` 与文档/demo/测试 | P1 |
| SAT-02 | `aifei/SaTokenErrorUtil.java:18,28`、`spi/SaTokenErrorHandler.java:23` | Util `handle(...)` 返回 `boolean` 与 SPI `handle(SaTokenException)` 返回 Object 同名异义 → 改 `translate(...)` 或 `resolve(...)`；类名保留 `SaTokenErrorUtil` | 包私有/文档 | P2 |
| SAT-03 | `aifei/SaAnnotationInterceptor.java:21`、`aifei/SaTokenInterceptor.java:34` | 前缀不对称，`SaTokenInterceptor` 实为路径拦截器（默认兼做注解校验） → 与既有 SA-1 联动：删 `SaAnnotationInterceptor` 保留 `SaTokenInterceptor`，或改 `SaPathInterceptor` + `SaAnnotationInterceptor` | 公共 API（SNAPSHOT） | P2 |
| SAT-04 | `dao/SaTokenDaoForCache.java:22` | 本仓唯一公共 `XxxForYyy` 命名 → 改 `CacheSaTokenDao`（与 `CacheSegmentStore`/`CacheWorkerIdSource` 同构），同步 README/design/AGENTS/测试类名 | 公共 API（SNAPSHOT） | P2 |
| SAT-05 | `undertow/SaRequestForUndertow.java:23`、`SaResponseForUndertow.java:20`、`SaStorageForUndertow.java:19`、`SaTokenUndertowDispatcher.java:27`、`SaTokenUndertowContext.java:18`、`SaTokenUndertowError.java:18,25` | 同包两套前缀（`Sa*ForUndertow` 与 `SaTokenUndertow*`）；`SaTokenUndertowError` 名像异常实为静态 `defaultHandler()` 策略工厂 → 桥接三件套改 `SaTokenUndertowRequest/Response/Storage`；`SaTokenUndertowError`→`SaTokenUndertowDefaults` 或 `SaTokenUndertowErrorHandler` | 桥接包私有；`SaTokenUndertowError` 公共 API（SNAPSHOT） | P2 |
| SAT-06 | `aifei/SaTokenInterceptor.java:120,127` | `getIncludeList()/getExcludeList()` 仅测试引用 → 删除两 getter（与既有 SA-3 一致） | 公共 API（SNAPSHOT） | P2 |
| SAT-07 | `spi/SaAuthStrategy.java:16,23`、`spi/SaTokenErrorHandler.java:15,23` | 同包两个 SPI 前缀（`Sa`/`SaToken`）与角色词（`Strategy`/`Handler`）均不对称 → `SaAuthChecker` 成对，或统一 `SaAuthHandler`/`SaTokenErrorHandler` | 公共 API（SNAPSHOT） | P3 |
| SAT-08 | `internal/SaTokenConfigLoader.java:29`、`internal/PathPatternMatcher.java:32` | 配置装载动词 `load` 与其余模块 `parse` 不一；`get(expr)` 做带缓存工厂不自解释 → `load`→`parse`；`get`→`of(expr)` | 纯内部 | P3 |
| SAT-09 | `aifei/SaTokenInterceptor.java:99` | `setAuth(null)` 静默忽略（既有 SA-2） → 随 SA-2 改抛 `IllegalArgumentException` | 公共 API（SNAPSHOT） | P3 |

### 5.14 aifei-sentinel（A）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| SE-1 | `core/SentinelRuleLoader.java:45,49,57,79,111` | 公开 `final` 静态工具类（既非 Util 也非 Kit），4 个 public static；唯一生产调用方是 `SentinelKit`；`watch(...)` 返回 `List<FileRefreshableDataSource<?>>` 暴露 SDK 类型，并可绕过 `sentinel.enable` 与本地/Dashboard 模式分流 → 首选降为包级（`SentinelKit` 与 core 包测试可直接用）；若保留公开则改名 `SentinelRuleUtil` 并收回 `watch` 返回类型 | 公共 API（SNAPSHOT） | P2 |
| SE-2 | `core/SentinelKit.java:26,45,115` | 模块唯一门面只有 `loadRules(Prop)` 与 `shutdown()`，无业务期方法，名为 Kit 实为生命周期入口且位于 `core` 子包 → 本轮不改名（文档/测试已绑定）；若后续补 `SentinelPlugin` 承接装配再重新定位 | 公共 API（不改名） | P3 |
| SE-3 | `core/SentinelRuleWriter.java:35,52` | 包私有 `Closeable`，静态工厂 `register(Path)` 实际返回 `SentinelRuleWriter`，`SentinelKit` 只能存 `List<Closeable>` → 返回类型收窄为 `SentinelRuleWriter`，或改名 `install(Path)` | 纯内部 | P3 |
| SE-4 | `core/SentinelKit.java:45,90-96` | `loadRules(Prop)` 在 Dashboard 分支写 `System.setProperty("csp.sentinel.*")` 并注册回写，名字看不出副作用 → 不改名，javadoc 首句补副作用说明 | 公共 API（文档） | P3 |

### 5.15 aifei-sms（C）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| S-01 | `SmsMessage.java:18-64`、`docs/design.md:160-175`、`ArchitectureBoundaryTest.java:48-49`、`PublicApiContractTest.java:36-39` | 公共 final 值对象，全仓零调用（仅定义/文档/门禁名单） → 删除 `SmsMessage`（根包 5→4），同步两份测试名单、README、AGENTS、design/prd | 公共 API（SNAPSHOT）+ 契约/门禁测试 | P1 |
| S-02 | `README.md:40`、`SmsKit.java:63`、`SmsClient.java:38` | README 示例 `SmsKit.send("13800138000","短信内容")` 无法编译（`SmsKit.send` 只有三参模板形态） → 二选一：给 `SmsKit` 补两参内容直发委托 `defaultClient()`，或改 README 为 `SmsKit.defaultClient().send(phone, msg)`；javadoc 区分两义重载 | README；补方法不改现有签名 | P2 |
| S-03 | `SmsClient.java:28,38`、`SmsKit.java:63`、`SmsMessage.java:32,62` | 公共签名写死 `LinkedHashMap<String,String>`，与 Mail/Pay 的 `Map<String,String>` 不一致 → 公共签名改 `Map<String,String>`，内部按需复制为 `LinkedHashMap` | 公共 API（SNAPSHOT） | P2 |
| S-04 | `internal/sms4j/SmsSender.java:24`、`internal/SmsClients.java:21` | 实现 `SmsClient` 的类叫 `SmsSender`（同类为 `DefaultSmsClientProxy`/`SmtpMailSender`）；注册表叫 `SmsClients` 未用 `Manager` → `Sms4jClient` 或 `DefaultSmsClient`；`SmsClients`→`SmsChannelManager` 或三模块统一口径 | 纯内部 | P3 |
| S-05 | `SmsErrors.java:24-90` | 异常工厂以问题名命名（`blankPhoneNumber()`/`channelNotFound()` 等），`throw SmsErrors.blankPhoneNumber();` 读起来像返回值 → 存量保留（消息逐字测试密集）；新增用形容词式并统一三模块 Errors 命名规则 | 纯内部 | P3 |
| S-06 | `SmsHandler.java:37,123`、`ReceiptTest.java:145` | `DEFAULT_PREFIX` 为 public static final 但外部零引用；`lastListenerError()` 仅测试诊断 → `DEFAULT_PREFIX` 降 private；`lastListenerError()` 降包级 | aifei 非承诺 + 测试 | P3 |
| S-07 | `SmsIo.java:19-44`、`PayIo.java:14-28` | 同为回调传输桥接：SMS 为 `params(in)/body(in)/reply(in,status,json)`，Pay 为 `path()/param()/params()/header()/headers()/body()/write(status,response)` → 统一 `reply`/`write` 用词与参数序；文档说明入参差异原因 | aifei 非承诺 + demo | P3 |

### 5.16 aifei-tools（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| D-01 | 根 `AGENTS.md:118-119`（对照 `aifei-tools/docs/design.md:514,1021`） | 根约定 Kit 依赖 `Plugin.start()` 装配；tools 无 `Plugin` 却存在 `IpKit`/`CaptchaKit`/`MaskKit`（进程内全局开关/存储门面） → 不改名；根 `AGENTS.md` 补充「无 Plugin 模块：操作进程内全局开关/注册表/进程内存储的门面同用 Kit；Util 仍限纯函数」 | 文档 | P2 |
| T-01 | `ipdb/IpSearcher.java:17,33,46`、`ipdb/internal/IpSession.java:29` | 同一概念三名（`IpSearcher`/`IpSession`/文档「会话」） → 不改公共名；javadoc/design §7.1 明示「IpSearcher 即会话（internal 载体 IpSession）」 | 公共 API（文档） | P3 |
| T-02 | `ipdb/IpKit.java:15` 及 ipdb 全部 5 类型 | 子包名 `ipdb` 是九子包中唯一包名与类型前缀不一致（其余八包同名同前缀） → 保留 `Ip*` 前缀；design §1.1/§7.1 登记「ipdb = IP database，公共前缀 Ip」 | 文档 | P3 |
| T-03 | `random/RandomUtil.java:28,37` | `randomString(int)` 与 `token()` 命名不对称（动词+名词 vs 纯名词） → 不改签名（契约测试逐签名）；README/javadoc 统一称「随机令牌」 | 公共 API（不改）/文档 | P3 |
| T-04 | `codec/CodecUtil.java:16,28` | 包/类名 `codec` 但仅 1 方法 `gunzip`，名大于实 → 不改名；README 注明「当前只提供 gzip 解压，不扩面」 | 文档 | P3 |
| T-05 | `kdf/KdfSpec.java:19-26,56,76,100`、`KdfUtil.java:42,58` | 值对象 `getAlgorithm()` 返 String、`getHash()` 返枚举；`derive(spec, ikm, data)` 的 `data` 仅 HMAC 生效 → 不改（design 已论证并冻结签名），javadoc 保持说明 | 公共 API（不改）/文档 | P3 |
| T-06 | `ipdb/IpKit.java:29-72` | 门面混「查询」`search` 与「全局开关」`enableGeoIp/disableGeoIp` 两职责 → 保留（Kit 成立）；类 javadoc 注明结果随全局开关变化 | 公共 API（文档） | P3 |
| T-07 | `captcha/CaptchaKit.java:97,110,124,137` | setter 形参名不齐（`ttl` vs `newCapacity` vs `newMaxFailures`）；`enableClusterStore()` 单向无 disable，与 IpKit 成对风格不一致 → 签名与消息冻结；下个 major 统一形参名并评估 `disableClusterStore()` | 公共 API（形参名）/文档 | P3 |
| T-08 | `captcha/internal/LruCaptchaStore.java:86` | `public synchronized int size()` 全仓仅本类自用 → 改 private | 纯内部 | P3 |
| T-09 | `captcha/internal/TokenGenerator.java:35,47` | `newToken()`/`newQuestion(...)` 工厂动词与同模块 `build/open/draw` 不一 → 顺手统一（如 `createToken`/`buildQuestion`） | 纯内部 | P3 |
| T-10 | `ipdb/IpRegion.java:39` | 公共 `of(country, province, city, isp, isoCode)` 五连 String，仅 internal 与单测调用 → 保留（design 已登记）；javadoc 保持「供 internal 组装用」，不写入 README 业务用法 | 公共 API（文档） | P3 |

### 5.17 aifei-trace（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| TR-1 | `TraceContext.java:26,57,70`、`TraceKit.java:76` | `TraceContext` 全静态名像值对象，实为 ThreadLocal 持有器；`setTraceId/setSpanId` 与 `TraceKit.init/startSpan` 同义异名且跳过 trim/回退 → 降包级（`TraceKit` 唯一公共入口）或至少降两个 setter；同步 `ArchitectureBoundaryTest#publicSurfaceExact`（根包 6 + web 2）与 design §5 | 公共 API（SNAPSHOT） | P1 |
| TR-2 | `TraceKit.java:66,76,87` | 绑定动作三名 `init()`/`init(String)`/`startSpan()`，`startSpan` 语感像生命周期操作且无 `endSpan` → 本轮不改（高频绑定）；下个大版本评估 `bindTraceId`/`newSpanId` | 公共 API（不改） | P3 |
| TR-3 | `web/TraceHandler.java:49,57,67` | 三种配置通道并存（无参构造、单参构造、`setExtractor` 链式） → 只留 `TraceHandler(TraceIdExtractor<I>)`（允许 null），删无参构造与 `setExtractor`；同步 design/README/demo/测试 | 公共 API（SNAPSHOT） | P2 |
| TR-4 | `TraceIdGenerator.java:21,31`（使用点 `TraceKit.java:88`） | 名只表 TraceId，同一生成器也产 SpanId → 不改名；javadoc 点明同用于 SpanId，或大版本评估 `IdGenerator` | 公共 API（文档） | P3 |
| TR-5 | `TraceKit.java:42,54` | `getTraceIdGenerator()/setTraceIdGenerator(...)` 的 set/get 前缀与模块无前缀风格并存 → 不改（design §5.1 钉死），仅记录 | 公共 API（不改） | P3 |

### 5.18 aifei-websocket（B）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| WS-1 | `WebSocketClient.java:103`、`WebSocketServer.java:93`、`internal/WebSocketBackend.java:15` | 两公共接口声明恒返回 `"jdk"` 的 `backendType()`，内部 `WebSocketBackend` 只存一个常量，属已删 provider 的概念残留 → 过设计决策后删除 `backendType()` 与 `internal.WebSocketBackend` | 公共 API（SNAPSHOT，破坏性）+ demo/README/design/测试 | P2 |
| WS-2 | `WebSocketConfig.java:59,71`、`ClientConfig.java`、`ServerConfig.java` | 基类 setter 返回 `WebSocketConfig`，`setUri(..).setCodec(..)` 可编译而 `setCodec(..).setUri(..)` 不成立 → 自类型泛型 `WebSocketConfig<C extends WebSocketConfig<C>>` 或两子类协变覆写 | 公共 API（SNAPSHOT，源码不兼容） | P2 |
| WS-3 | `ClientConfig.java:108`、`ServerConfig.java:90` | `autoReconnect()`/`reuseAddress()` 无 `is`，而接口 `isOpen()/isStarted()/isText()` 有 → 改 `isAutoReconnect()`/`isReuseAddress()` | 公共 API（SNAPSHOT） | P3 |

### 5.19 aifei-weixin（B；pay / pay-core 子包 C）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| WX-01 | `pay/core/PlatformCertManager.java:35` | 公共类名 `PlatformCertManager` 实为公钥来源（缓存 + 下载），非按名取实例注册表 → `PlatformCertKeySource`（或 `PlatformCertStore`）；同步 `WxPayConfig.java:19,42` javadoc、design §8.4、接入规范、`PlatformCertManagerTest` | 公共 API（SNAPSHOT） | P1 |
| WX-02 | `pay/core/PlatformKeySource.java:22`（实现 `PlatformCertManager.java:64`） | SPI 方法 `bySerial(String serialNo)` 无动词 → `getBySerial(...)` 或 `publicKey(...)`；同步 `PayVerifier.java:48`、`PayNotifyUtil`、测试与文档 | 公共 API（SNAPSHOT） | P2 |
| WX-03 | `core/api/ApiCaller.java:31` | 名为 `Caller`，实为依赖 `WxApiConfig` 静态装配的有状态门面，同仓同角色为 `*Kit` → 改 `ApiKit`（或 `WxApiKit`）并在 design §6.1 登记；不可移根包（门禁⑤锁 4 类型） | 公共 API（SNAPSHOT） | P2 |
| WX-04 | `core/api/ApiCaller.java:214,231,239,250,274` | 16 个 public static：`postDownload(WeixinAccount, ...)` 零调用；`isTokenInvalid/isTokenInvalidJson` 仅类内用；`requestWithoutToken` 只发 GET → 删 `postDownload(WeixinAccount, ...)`；内部辅助降包级；`requestWithoutToken`→`getWithoutToken`；冗余重载收窄到 `MiniAppApi` 实际需要 | 公共 API（SNAPSHOT）+ 测试 | P2 |
| WX-05 | `miniapp/Code2Session.java:17` | 结果值对象以接口动作命名，与 `MiniAppApi.code2Session(...)` 同名 → `Code2SessionResult`（或 `MiniAppSession`）；`MiniAppApi.code2Session` 保留 | 公共 API（SNAPSHOT） | P2 |
| WX-06 | `miniapp/Code2Session.java:47,52`、`pay/PayApi.java:37` | `getOpenid()/getUnionid()` 与同模块 `getAppId()`/`openId` 大小写不一 → `getOpenId()/getUnionId()`、参数 `openId` | 公共 API（SNAPSHOT） | P3 |
| WX-07 | `core/msg/News.java:14`、`core/msg/OutNewsMsg.java:24,28` | 单篇图文叫 `News`，使用处叫 `article` → `NewsArticle`（同步 `OutNewsMsg` 泛型） | 公共 API（SNAPSHOT） | P2 |
| WX-08 | `core/api/QrcodeApi.java:19`（对照 `core/msg/InQrCodeEvent.java:12`） | 同概念两种拼写 `Qrcode`/`QrCode` → 统一 `QrCode`：`QrCodeApi`、`showQrCodeUrl` | 公共 API（SNAPSHOT） | P3 |
| WX-09 | `core/api/QrcodeApi.java:28,32` | `showQrcodeUrl(...)`（纯拼接用 `show`，与 `buildAuthorizeUrl` 不一）、`shortUrl(...)` 名词短语 → `buildQrcodeUrl`、`shortUrl`→`toShortUrl`/`shortenUrl` | 公共 API（SNAPSHOT） | P3 |
| WX-10 | `pay/PayApi.java:36,105` | `jsapi(...)` 为产品名无动词，且 `buildJsapiPayParams(appId, merchant, prepayId)` 把 merchant 放第 2 位（其余 4 方法 merchant 首位） → `jsapi`→`jsapiPrepay` 或 `createJsapiOrder`；参数序 `(merchant, appId, prepayId)`，`PaySignature.buildJsapiPayParams` 同步 | 公共 API（SNAPSHOT） | P2 |
| WX-11 | `common/ApiResult.java:51` | `isSucceed()`（succeed 为动词） → `isSuccess()` | 公共 API（SNAPSHOT） | P3 |
| WX-12 | `MsgUtil.java:163` | boolean 方法 `checkSignature(token, signature, timestamp, nonce, String... encrypt)` 用 `check`，且可变参数实际只读 `encrypt[0]` → 改 `isSignatureValid(...)` 并拆 4 参/5 参重载 | 公共 API（SNAPSHOT） | P2 |
| WX-13 | `WxConsts.java:75,78` | `public static final String[] EventType.CUSTOM/VERIFY` 公开可变数组可被外部改写 → 改 `private static final`（外部经 `isCustomEvent/isVerifyEvent`） | 公共 API（SNAPSHOT，外部零引用） | P2 |
| WX-14 | `pay/PayNotifyUtil.java:24-27` | 4 个 public header 常量挂在 `*Util` 上（约定 Util 只提供静态方法，协议字面量集中 `WxConsts`） → 移入 `WxConsts` 或 pay 包内常量类型 | 公共 API（SNAPSHOT） | P3 |
| WX-15 | `aifei/WeixinHandler.java:86` | `accountId(I in, String path)` 参数序与 `handle(String path, I in, O out)` 相反，返回值即 appId → `resolveAppId(String path, I in)` | 公共 API（SNAPSHOT，覆写点） | P3 |
| WX-16 | `spi/WeixinIo.java:22` | `Io` 后缀泛泛，与其它 SPI 后缀不一 → 可选 `WeixinTransport`；不改则在 design §5.1 写明「Io = 回调传输 SPI」 | 公共 API（文档） | P3 |
| WX-17 | `core/msg/InUnFollowEvent.java:12`、`MsgHandler.java:119` | `UnFollow` 非标准拼写（应 `Unfollow`） → `InUnfollowEvent`/`processInUnfollowEvent` | 公共 API（SNAPSHOT） | P3 |
| WX-18 | `core/cache/AccessTokenCache.java:15,22` | 接口名只表 access_token，实际也存 `jsapi_ticket`；参数 `token` 在 ticket 场景名不副实 → `TokenCache`（或 `WxTokenCache`），参数 `token`→`value` | 公共 API（SNAPSHOT，经 `WxApiConfig.set` 暴露） | P3 |
| WX-19 | `core/msg/InVerifyEvent.java:12`、`WxConsts.java:106` | `verify`（微信认证）与全模块「验签 verify」语义冲突 → 可选 `InCertificationEvent`；不改则在 design §4.4 注明 | 公共 API（文档） | P3 |
| WX-20 | `pay/core/PayHttpResponse.java:35,51`、`pay/PayNotifyUtil.java:70`、`core/util/XmlBuilder.java:65`、`common/ApiResult.java:72` | `header(String)`/`getHeaders()`/`XmlBuilder.raw`/`ApiResult.getJson()` 全仓零调用；`PayHttpResponse.header` 与 `PayNotifyUtil.header` 重复实现大小写不敏感取头规则 → 删除或合并到唯一定义点；`getJson` 与 `getData` 名混 | 公共 API（SNAPSHOT） | P2 |
| WX-21 | `miniapp/MiniAppApi.java:41,63` | `subscribeSend`（名+动倒装）、`getWxacodeUnlimit`（Wxacode 不成词） → `sendSubscribeMessage`、`getWxaCodeUnlimit`（或 `createWxaCode`）；`code2Session` 保留官方名 | 公共 API（SNAPSHOT） | P3 |
| WX-22 | `MsgUtil.java:190,203`、`core/encrypt/WxCrypt.java:55,77`、`spi/WeixinAccount.java:86` | 同一 43 字符密钥三种叫法：`aesKey`/`encodingAESKey`/`getAesKey()` → 统一用 `encodingAESKey`（或统一 `aesKey`）并写入 design 术语表；`apiV3Key` 是支付另一概念保持 | 公共 API（SNAPSHOT）/文档 | P3 |

### 5.20 示例工程发现（14 个 demo）

| ID | 位置 | 现状 → 建议 | 影响面 | 优先级 |
|---|---|---|---|---|
| D01 | 10 个 demo：`AuditDemoService.java:36-37`、`EmailDemoService.java:43-44`、`ExcelDemoService.java:51-52`、`HttpDemoService.java:65-66`、`IdDemoService.java:80-81`、`JobDemoService.java:44-45`、`MqDemoService.java:425-426`、`SmsDemoService.java:46-47`、`TraceDemoService.java:72-73`、`tools` 的 `MetaDemoService.java:44-45`；另 `sentinel/websocket` 的 `HomePageService.java:12-14`、`oss/OssDemoService.java:55-56,154-155`、`i18n/I18nDemoService.java:43-44` | 主页面入口 3 种承载 + 2 种方法名 + 2 种返回类型：`<Module>DemoService.page():String`（10 个，其中 tools 类名为 `MetaDemoService`）、`HomePageService.index():String`（sentinel、websocket）、`OssDemoService.index():String` 与 `page(path,...):Out` 双端点、`I18nDemoService.page(In):Out` → 约定主页面端点为 `<Module>DemoService.page()`（方法名统一 `page`）；i18n/oss 因需注入 model 保留 `Out page(...)` 并在 README 注明；oss 去掉 `/oss/demo/index` 或改名；URL 可保持不变 | 仅 demo（README 表格） | P1 |
| D02 | `aifei-sentinel-demo/.../service/DemoService.java:23-24,27,33-34,43-44,53-54` | 类名 `DemoService`（14 个 demo 中唯一无模块前缀），类级 `@Path("/demo")`；`index`/`state` 写了 `@Path`，`slow`/`detail` 未写靠内核默认映射 → 更名 `SentinelDemoService`；四个方法统一显式 `@Path` | 仅 demo（不改路径无行为影响） | P2 |
| D03 | `aifei-mq-demo/.../mq/E2Topics.java:27`、`E2DispatchTable.java:27`、`E2EventListener.java:23`、`PageDemoListener.java:19`、`DemoMessageListener.java:19`、`MqInstanceCatalog.java:33` | `E2*` 为设计阶段方案代号；三个消费者前缀方向不齐（`Demo*`/`PageDemo*`/`E2*`） → `E2*` 改业务语义（如 `DemoEventTopics`/`DemoEventDispatchTable`/`DemoEventListener`）；`PageDemoListener`→`DemoPageListener`；`MqInstanceCatalog` 若作为已入 design 的术语保留，并在 README 标注例外 | 仅 demo（URL/行为不变） | P2 |
| D04 | `aifei-mq-demo/docs/aifei-mq-demo/design.md:28,141,159,176,351,377` | 6 处引用已不存在的 `MqPageService`（已并入 `MqDemoService.page()`） → 文档改为 `MqDemoService.page()` | 仅文档 | P2 |
| D05 | `aifei-job-demo/.../DemoRuntimeConfig.java:18,76,91,98,105` 对照 audit/id/sentinel/http/tools 的 `DemoAppConfig` | 运行态展示镜像：job 另建 `DemoRuntimeConfig`（静态 `init(Prop)` + 3 getter），其余 5 个把静态 getter 挂在 `DemoAppConfig` → 二选一并写入各 demo README；建议统一拆 `DemoRuntimeConfig`（或 `DemoRuntimeState`，只读镜像），避免 `DemoAppConfig` 既装配又兼运行态读取面 | 仅 demo | P2 |
| D06 | `aifei-http-demo/.../demo/DemoInterceptor.java:7`、`HttpTrace.java:7`；`aifei-email-demo/.../email/aifei/ConfigBridge.java:7`、`email/internal/smtp/MailMockBridge.java:7` | http 两个本地类放在 `cn.hg.aifei.http.demo.demo`（包路径双重 `demo`）；email 两个 demo 专属桥接类使用库包名，且命名不成对（`ConfigBridge` vs `MailMockBridge`） → http 包改 `cn.hg.aifei.http.demo.internal`（或按职责 `trace`/`intercept`）；email 桥接类名成对（`DemoConfigBridge`/`DemoMailMockBridge`）并在 README 说明「桥接类仅随 demo 编译、不入发布库」 | 仅 demo（包内 import/README） | P2 |
| D07 | `aifei-tools-demo/.../support/IpGeoManager.java:31,56,112,135,219`、`CaptchaModeHolder.java:20`、`DemoDataFiles.java:37,91,290,353` | 三个 support 类都是有状态静态门面，后缀各异（Manager/Holder/Files）；`XxxManager` 按根约定只用于「按名取实例的注册表」且必须在 `internal` → `IpGeoManager`→`IpGeoKit`（或 `IpGeoState` 与 `CaptchaModeHolder` 对齐）；`CaptchaModeHolder` 可保留或改 `CaptchaModeState`；`DemoDataFiles` 保留或 `DemoDataStore`（同步 support 内约 20 处引用） | 仅 demo（tools 内部引用） | P2 |
| D08 | `aifei-audit-demo/.../feed/SinkCounters.java:40-58`、`sink/SwitchableAuditSink.java:114,121`、`biz/AuditedOrderService.java:97,104` | `SinkCounters.delivered()`/`memory()`/`console()`/`mq()`/`mqConsumed()` 实为自增动作，无动词；`SwitchableAuditSink` 用同名重载 `boolean failMode()`/`void failMode(boolean on)`；`thrownByBiz()`/`propagated()` 实为读上次捕获异常 → 自增补动词（`markDelivered()` 等或 `record(SinkKind)`）；开关改 `isFailMode()`/`setFailMode(boolean)`；异常读取改 `capturedThrownByBiz()`/`capturedPropagated()` | 仅 demo（audit 内部） | P2 |
| D09 | `aifei-job-demo/.../job/DemoFailingJob.java:32`、`DemoSlowJob.java:37`、`DemoShutdownJob.java:45`、`DemoFixedDelayJob.java:36`、`DemoFixedRateJob.java:37`、`DemoCronJob.java:34`、`DemoJobCatalog.java:151`、`DemoFormats.java:18` | 任务方法名偏口语或与语义无关（`boom`/`waiting`/`flush`/`poll`）；`tick(JobEvent)` 是唯一带参任务方法；`DemoJobCatalog.Task` 与模块「任务」概念撞名；`DemoFormats` 复数无后缀 → 任务体按业务动作命名（`failOnce()`/`runSlow()`/`blockUntilInterrupted()`/`flushPending()`/`refreshStatus()`/`tick()` + javadoc）；`Task`→`DemoJobCatalog.Entry` 或 `JobMeta`；`DemoFormats`→`DemoFormatsUtil`（或 `JobText`）；同步注解/README | 仅 demo | P2 |
| D10 | `aifei-tools-demo/.../support/DemoDataFiles.java:290,353`、`CaptchaModeHolder.java:35`、`IpGeoManager.java:188`、`aifei-audit-demo/.../sink/SwitchableAuditSink.java:114`、`aifei-tools-demo/.../service/IpDemoService.java:108` | boolean 读取四套叫法：`isXxx`、`xxxEnabled`、`xxxBundled`（无 is）、`failMode()`（无 is）；`geoip(Boolean enabled)` 名词方法兼查询与开关 → 统一 `isXxx()`（或统一 `xxxEnabled()`）；`geoip` 方法拆 `geoipState()` 或改名 `setGeoipEnabled(Boolean)`，URL 不变 | 仅 demo | P3 |
| D11 | `audit/AuditDemoService.java:178-179`、`sms/SmsDemoService.java:131-132`、`job/JobDemoService.java:101-102`、`mq/MqDemoService.java:169-170,286-287`、`trace/TraceDemoService.java:147-148`、`websocket/WebSocketDemoService.java:64-65`、`http/HttpDemoService.java:447-448` | 「清空演示状态」两套动词（`reset`/`clear*`），且 `clearMessages`（动宾）与 `clearEventDispatch`（名词短语）结构不一 → 约定整体归零用 `reset()`、分项清空用 `clear<Item>()`；`clearEventDispatch`→`clearEventStats()`、`resetEchoState`→`resetEcho()`，URL 不变 | 仅 demo | P3 |
| D12 | `aifei-sentinel-demo/.../DemoService.java:23`（`/demo`）、`HomePageService.java:12`（`/demo/page`）；`aifei-websocket-demo/.../WebSocketDemoService.java:26`（`/ws/demo`）、`HomePageService.java:12`（`/ws/demo/page`） | 两个 demo 的 URL 前缀与模块名不一致（sentinel 无前缀、websocket 用 `ws` 简写），其余 12 个为 `/<module>/demo` → 可接受现状则在 README「快速开始」注明例外；否则对齐为 `/sentinel/demo`、`/websocket/demo`（同步 README/前端 JS/脚本提示） | 仅 demo | P3 |
| D13 | `aifei-audit-demo/.../feed/EventFeed.java:36`、`SinkCounters.java:36`、`sink/SwitchableAuditSink.java:72`；`aifei-mq-demo/.../mq/DemoMessageLog.java:91`、`E2DispatchTable.java:103` | 单例/分片取得入口两套：无参 `get()`（audit）与按 key 的 `of(name)`（mq） → 无需强改；后续新 demo 约定「无参单例 `get()`、按 key 分片 `of(key)`」 | 仅 demo | P3 |
| D14 | `aifei-excel-demo/.../console/ConsoleLog.java:38`、`aifei-id-demo/.../console/ConsoleLog.java:38`、`aifei-trace-demo/.../console/ConsoleLog.java:39` | `static final ArrayDeque<String> HISTORY` 全大写常量名 + 包级可见但内容可变 → 改 `private static final Deque<String> history`，同包只走 `recentLines()`/`clearHistory()`；7 份 `ConsoleLog` 命名一致（`ConsoleLog`/`ConsoleLogFactory`），不建议为统一而改名或合并 | 仅 demo | P3 |
| D15 | `aifei-audit-demo/.../feed/SinkCounters.java:7`、`aifei-mq-demo/.../mq/MqInstanceCatalog.java:53` | `SinkCounters` 是落点计数不属事件流却放在 `feed` 包；`MqInstanceCatalog.REGISTRY` 全大写常量名持有可变注册表实例 → `feed` 包注明「演示观测数据（事件流 + 计数）」或包名改 `observe`；`REGISTRY` 按实例字段语义小写 `registry`（或注明） | 仅 demo | P3 |

---

## 6. 落地建议与门禁联动

### 6.1 分阶段建议（按风险从低到高）

1. **纯内部 / 仅文档（不改任何公共 API，可先行）**：CA-3、CA-4、CA-5、CA-6、CA-7、CA-8、CA-10、LK-2、LK-3、LK-4、MQ-1、MQ-2、MQ-3、OSS-1、OSS-4、P-04、P-06、P-07、D-04、T-08、T-09、E-01（excel）、E-02（excel 适配器）、E-04、E-06、SAT-08、JOB-01、JOB-02、JOB-04、JOB-06、ID-01、ID-02、ID-03，以及各条的 javadoc/README 补充（AUD-04 为内部方法改名）。
2. **零引用公共面收敛（需设计决策 + 契约/门禁名单同步）**：S-01、P-01（内部但文档多处引用）、E-01（email SPI）、E-02（email）、I-02、I-03、I-04、I-06、HTTP-2、WS-1、WX-04、WX-13、WX-20、SAT-06、TR-1、TR-3、SE-1、WX-14、WX-18（可选）。
3. **公共 API 改名批次（均为 `1.0.0-SNAPSHOT`，须先改 `docs/design.md`）**：SAT-01、SAT-04、SAT-05、WX-01、WX-02、WX-03、WX-05、WX-07、WX-10、WX-12、HTTP-1（内部）、OSS-2、WS-2、WS-3、SE-1、I-01、TR-1，以及 isXxx/访问器统一类（WS-3、WX-11、CA-2 冻结不动）。
4. **API 表达力增补 / 重构**：LK-1（`withLock`）、AUD-01、AUD-02/03（需先做公共面决策）、X-1（`use()` 统一）、D-07/D-01 等 demo 约定。
5. **示例工程（不发布，独立于库模块）**：D01、D02、D03、D04、D05、D06、D07、D08、D09，URL 变更类（D12）建议放最后或仅在 README 注明。

### 6.2 门禁与契约测试联动（改名前必须核对）

- **全仓通用**：`ArchitectureBoundaryTest` 多以「精确公共类型文件名集合 / 公共方法签名集合」断言；公共类型改名、增删、移包必同步测试常量；`PublicApiContractTest` 的签名列表同理。
- **aifei-cache**：`FacadeMirrorTest` 逐签名锁定 `CacheKit`/`CounterKit` 与 `Cache`/`Counter` 镜像关系及构造形态；任何公共改动都是破坏性变更，本轮不做。
- **aifei-audit**：G-01~G-15；G-01 精确公共类型集合、G-03/G-08/G-09 锁定 `SafeInvoker`/`Truncator` 等内部文件名、G-12 锁 `AuditKit` 名与扁平 getter。
- **aifei-job / aifei-id / aifei-sa-token**：门禁均对公共类型文件名集合精确断言（job ⑤、id ④、sa-token `KernelBindingTest.ROOT_PUBLIC_TYPES = ["SaTokenAifeiPlugin"]`）；id ⑨~⑫ 锁 `SnowflakeIdGenerator`/`IdNames`/`IdDeps`/`LockWorkerIdSource`。
- **aifei-tools**：9 个 `PublicApiContract*Test` 逐签名断言 + `ArchitectureBoundaryTest` 34 例（公共面精确集合）；`QrErrorCorrection`/`KdfHash`/`IpQueryMode`/`CaptchaType` 等均被钉死。
- **aifei-excel**：`PublicApiContractTest` 精确根类 6 类型、`Excel` 10 方法、`ExcelReadUtil` 1、`ExcelWriteUtil` 4；`ArchitectureBoundaryTest` 14 例。
- **aifei-i18n**：`ArchitectureBoundaryTest` 精确 9 个公共 FQN + `DEFAULT_SRC` 常量（I-01 要改）；`FormatKitTest#exactlySevenPublicStaticMethods`；`DefaultMessageAcceptanceTest` 锁 `message/messageOrDefault` 各 2 重载。
- **aifei-sms**：`PublicApiContractTest` 锁根包 5 文件名（S-01 要改 4）、spi 2 个、Kit 形态；`ArchitectureBoundaryTest` 锁 `SmsErrors`/`SmsSupplierTypes`/`SmsConfigLoader`/`SmsDeps`。
- **aifei-email**：`PublicApiContractTest` 锁 `MailProvider` SPI、`MailResult` 3 参构造与 getter 集、`MailKit` 方法集、`Builder` 为内部类；`ArchitectureBoundaryTest` 锁 `MailErrors`/`EmailConfigLoader`/`MailDeps` 与 spi 1 类型。
- **aifei-weixin**：`KernelBindingTest:55` 锁根包 4 类型（`MsgHandler/MsgUtil/WxApiConfig/WxConsts`），`:45,117` 锁 `aifei/WeixinHandler.java` 路径与文件名；WX-01/04/12/13 均不触发根包类型集合，但须同步测试与 4 份文档（design/testing/接入规范/README）。
- **aifei-websocket / aifei-mq / aifei-oss / aifei-http**：根包公共类型精确集合（ws 15 / mq 8 / oss 6 / http 6 及各自 Plugin 断言）；WS-1 删方法不触门禁，WS-2 改返回类型不触门禁但需设计决策；内部改名（MQ-1/OSS-1/HTTP-1）不触门禁。
- **aifei-lock / aifei-sentinel / aifei-trace**：`rootPackageExactThreeFiles`（lock：`Lock/LockKit/LockException`）；sentinel `KernelBindingTest#rootPublicSurfaceExact`（根包为空）；trace `ArchitectureBoundaryTest#publicSurfaceExact`（根包 6 + web 2）。
- **demo**：官方同步件（`cn/aifei/eco/arch/**`、`cn/aifei/<module>/common/Generator.java`）逐字照抄，类名/方法名/字段名不得改；本地示例代码改动仅需同步各自 README/前端 JS/脚本提示。

---

## 7. 做得好的、不建议改的（防误伤）

- **aifei-cache（冻结面全部维持）**：6 个根公共类型后缀判定正确（`CacheKit`/`CounterKit` 为取实例门面、`CachePlugin` 装配、`CacheKeyMatchType` 枚举、`Cache`/`Counter` 能力接口）；`NullValue` 全限定名已写入存储格式（`FuryRedisValueCodec`/`SentinelDefinitionPointTest`），绝对不动；`CacheKit`/`CounterKit` 45 个镜像方法、TTL 三形态重载、`expire`/`cacheNull`/`namespace`/`supportsCas` 命名均被 `FacadeMirrorTest` 逐签名锁定且被 i18n/id/lock/sa-token/tools 直接调用；`CacheManager`、`CacheProviderManager`、`KeyRanges` 等内部类除纯内部小项外不批次大改；`RedisConfig` 的 `jedis` 分段与 `resolve*` 命名保留。
- **不硬改门禁锁定名**：audit 的 `Truncator`/`SafeInvoker`/`AuditKit`，job 的 `JobKit.names()/state()`，id 的 `SnowflakeIdGenerator`/`IdNames`/`IdDeps`/`LockWorkerIdSource`，trace 的 8 个公共类型与 `TraceKit` 方法名，excel 的 `Excel` 公共 10 方法，tools 的全部公共签名，i18n 的 `FormatKit` 7 方法、`I18nKit` 双入口。
- **aifei-tools**：九子包同构（`<子包>Exception` 九族、`*Deps/*Errors` 唯一定义点、`MaskUtil` 纯函数 vs `MaskKit` 读注册表、`MaskManager`/`SourceManager` 合规）；`QrOptions.defaults()/of()`、`KdfSpec.hkdf/pbkdf2/hmac`、`LanguageBundle.of()` 工厂自然；`IpKit`/`CaptchaKit`/`MaskKit` 判 Kit 有实据（操作进程内全局状态），只需补根文档口径。
- **aifei-weixin**：`MsgUtil`/`PayNotifyUtil`/`Sha1Util`/`RandomUtil`/`XmlUtil` 无状态 Util 正确（不要因为 pay 有 `PayNotifyKit` 就把 weixin 的 `PayNotifyUtil` 改成 Kit）；`WxCrypt`/`AesGcm`/`InMsgParser`/`OutMsgXmlBuilder` 领域名词类可保留；`HttpClient`/`JdkHttpClient`、`PayHttpClient`/`JdkPayHttpClient` 前缀规范；`In*/Out*` 25 个消息类与 `WxConsts` 常量映射一一对应，POJO getter/setter 属 jfinal-weixin 迁移契约，不改 record/builder；`Wx*` 与 `Weixin*` 双前缀属历史移植约定，不建议全量统一；`JsapiPayParams.getPackageValue()`（保留字兼容）、`PayHttpResponse.is2xx()`、`OutNewsMsg.addArticle(...)` 自然保留。
- **aifei-mq**：`ProducerKit`/`ConsumerKit` 与 `use()/use(name)` 同构；`SendResult.topic()/messageId()` 精确；`Message` 静态工厂 + 双向拷贝；总线 `publish` 与用户面 `send` 分层动词合理。
- **aifei-websocket**：`WebSocketUtil` 判 Util 正确；`ConnectionState` 四常量贴合 RFC6455/W3C；`ClientListener`/`ServerListener` 的 `onOpen/onMessage/onClose/onError/onReconnect*` 一致；`Message.isText()/asText()/asBytes()` 不另设 `isBinary()` 合理；client `connect/close` 与 server `start/stop` 动词差异反映语义；`WebSocketClientPlugin`/`WebSocketServerPlugin` 命名与接口对应。
- **aifei-oss / aifei-http**：`OssKit`/`XfsOssClient`/`XfsOssObject` 实现前缀对齐；`upload/uploadIfAbsent`/`listFiles`/`generatePresignedUrl`/`exists` 语义直观；`HttpClient` 单方法 `exec` 极简、`HttpInterceptor.before/after` + 嵌套 `HttpAttempt` 贴切、`HttpResponse` 9 方法无废方法。
- **aifei-audit**：`AuditEvent` 不可变七分组 + `code()/label()` 机器码与展示名分离；`getInSummary` 与落库列 `in_summary` 一致不动；G-12 锁定的 20 个扁平 getter 不手改。
- **aifei-job / aifei-id / aifei-lock / aifei-sa-token**：`@Cron(value)`/`@FixedRate(period, initialDelay)`/`@FixedDelay(delay, initialDelay)` 复刻 Quartz/Spring 术语；`JobEvent.taskName()/triggerTime()/phase()/error()` 短准一致；`IdKit.nextId()/nextIdStr()` 与 `IdGenerator.nextId()` 极简；`Lock.release()/renew()/close()` 与 `LockStore.tryAcquire/release/renew` 动宾一致；`SaTokenErrorUtil` 包私有静态合规。
- **aifei-excel / aifei-i18n / aifei-sentinel / aifei-trace**：excel 读写/模板参数顺序统一「流→类型→可选项→数据」，`Excel` 会话与 `ExcelReadUtil.readAll` 一次性入口区分清晰；i18n 四入口靠类型+方法名区分、`DateStyle` 对齐 JDK `DateFormat`、`DirDirective`/`LangDirective`/`I18nDirective` 按指令名命名一致；sentinel `SentinelInterceptor.intercept/argsOf/resourceOf`、`SentinelBlockHandler.handle(BlockException)` 清晰；trace `TraceIdGenerator.generate()` ↔ `TraceIdExtractor.extract(I)` 成对、`DefaultTraceIdGenerator` 前缀正确。
- **demo**：14/14 `DemoApp` + `DemoAppConfig` 五件套（`config(Settings)/config(Routes)/config(Plugins)/onStart/onStop`）与 `RootPageService` 逐字一致，保持；13/14 `<Module>DemoService` 与端点方法名（`send/upload/download/copy/delete/list/exists/login/logout/next/batch/segment/...`）与 URL 末段一一对应；13/14 `state()`（Out）一致；7 个 demo 的 `ConsoleLog`/`ConsoleLogFactory` 命名一致，不建议为改名而合并；`Mock*Installer`/`Mock*` 前缀直白（仅 `ReceiptRecorder` 小题）。

---

## 8. 评审与复核记录

- 批次 A（`aifei-cache`/`lock`/`sentinel`/`trace`）：23 条（P1 2 / P2 6 / P3 15）
- 批次 B（`aifei-weixin`）：22 条（P1 1 / P2 9 / P3 12）
- 批次 C（`pay`/`sms`/`email`）：21 条（P1 2 / P2 8 / P3 11）
- 批次 D（`mq`/`websocket`/`oss`/`http`）：20 条（P1 0 / P2 8 / P3 12；其中 16 条列于 §5.5/§5.10/§5.11/§5.18，跨模块条目 X-1~X-4 列于 §4）
- 批次 E（`tools`/`excel`/`i18n`）：24 条（P1 0 / P2 3 / P3 21）
- 批次 F（`audit`/`job`/`id`/`sa-token`）：26 条（P1 2 / P2 10 / P3 14）
- 批次 G（14 个 demo）：15 条（P1 1 / P2 8 / P3 6）
- QA 抽样复核 25 条关键结论：25/25 可复现（0 否定）；报告中已吸收 5 处措辞限定（trace 门禁为根包 6 + web 2；tools 主页面实现类为 `MetaDemoService`；`LockKit` 共 7 个方法其中 2 个 public static；cache 冻结基线依据为 pom 版本与提交记录而非 git tag；`MailResult.success` 恒真限定为「仓内唯一构造点」；`I18nHandler` 零调用限定为「无参构造」）。
- 本报告未改动任何代码与文档以外的仓库文件，未运行构建。
