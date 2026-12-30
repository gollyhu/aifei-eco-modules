# aifei-sentinel 测试文档

## 1. 测试原则

- 单元测试**不启动 HTTP、不连接 Dashboard、不连库**，可在任意环境离线执行。
- 用**真实**的 aifei `Invocation`（两种构造器直连）+ **真实**的 Sentinel 规则管理器驱动，不用 mock 替代被测行为。
- 断言只依赖可观察行为（规则是否生效、规则文件内容、系统属性、规则管理器中的规则），不反射插件或拦截器的私有字段。
- 架构约束与公共面边界交给门禁测试守住，不依赖人工 review。

## 2. 测试分层

| 测试类 | 层次 | 覆盖 |
|---|---|---|
| `KernelBindingTest` | 架构门禁（源码扫描 + 反射） | 内核绑定收敛、零硬引用 transport、根包为空、公共面精确集合与签名、Java 8、测试源码离线 |
| `SentinelInterceptorTest` | 行为（接入层） | 未命中规则放行透传、命中限流走降级、注解资源名命中、空白注解回退默认名、资源名解析缓存与并发一致性、封禁原因映射、AOP 路径 `@Para` 自动取实参与缺值安全、无 `@Para` 与不支持类型均空实参放行、同 Class 多方法元数据隔离 |
| `SentinelRuleWatchTest` | 热生效（aifei 包） | `watch` 后改文件自动刷新规则 |
| `SentinelRuleLoaderTest` | 契约（aifei 包） | `load` 拒绝空 / 空白 / `"null"` 入参、空数组清空该类规则、键缺省保留该类规则、fastjson2 缺失快速失败 |
| `SentinelPluginTest` | 装配与模式（aifei 包） | 本地模式热读且不回写、Dashboard 模式回写、缺 `app.name` 与 `refreshMs` 非法 fail-fast、启动失败回滚、系统属性还原与清除、启停幂等、停止后再启动重新装配、构造器拒绝 null 配置源 |

`SentinelRuleLoaderTest` / `SentinelRuleWatchTest` 与被测的 `SentinelRuleLoader` 同在 `cn.hg.aifei.sentinel.aifei` 包：loader 是包级私有类型，同包测试直接调用即等价于生产调用点；原「模式分流」用例已随 `SentinelKit` 删除，由 `SentinelPluginTest` 以插件生命周期口径覆盖。

## 3. 用例清单

### 3.1 架构门禁 `KernelBindingTest`

对 `src/main/java` 下全部 `.java` 做源码扫描，并配合反射校验公共面签名（门禁共 9 例）：

| 用例 | 断言 |
|---|---|
| `noArchOrUndertowOrSqlReference` | 不存在 `cn.aifei.vip.` / `io.undertow.` / `java.sql.` 引用 |
| `aopImportOnlyInAifeiPackage` | `import cn.aifei.aop.` 只出现在 `cn/hg/aifei/sentinel/aifei/` 包 |
| `coreImportOnlyInAifeiPackage` | `import cn.aifei.core.` 只出现在接入层包 |
| `noHardReferenceToTransportClasses` | 不存在 `import com.alibaba.csp.sentinel.transport.`（消费方未引 transport 时不得 `NoClassDefFoundError`） |
| `rootPublicSurfaceExact` | 根包目录无任何源文件（根包类型精确 0 个） |
| `java8Compatibility` | 主源码不含 Java 8 之后的语法字面量（`var ` / `record ` / `sealed ` / `List.of(` 等、`instanceof` 模式匹配、`case ... ->`） |
| `testSourcesOfflineOnly` | 测试源码不出现真实外网访问行为（本地回环除外） |
| `publicSurfaceExact` | 顶层 public 类型精确为 5 个：`aifei.SentinelPlugin`、`aifei.SentinelInterceptor`、`spi.SentinelBlockHandler`、`spi.SentinelBlockReason`、`annotation.SentinelResource`；且主源码 public 类型声明总条数（含缩进的嵌套 public 类型）同为 5 |
| `publicSurfaceSignatures` | 签名比较含形参类型简单名（防同名重载绕过）：`SentinelPlugin` 的 public 方法仅 `start()` / `stop()`、public 构造器仅 `SentinelPlugin(Prop)`；`SentinelInterceptor` 的 public 方法仅 `intercept(Invocation)`、public 构造器仅 `SentinelInterceptor(SentinelBlockHandler)`，且 `argsOf(Invocation)` / `resourceOf(Invocation)` 仍是 `protected`；`SentinelBlockHandler` 标注 `@FunctionalInterface`、唯一抽象方法为 `handle(SentinelBlockReason)` 且返回 `Object` |

门禁还自带前置校验：源码目录存在、扫描结果非空。

### 3.2 行为测试 `SentinelInterceptorTest`

以「真实 `Invocation` + 真实 Sentinel」驱动，不启动 HTTP（共 16 例；每例前后清空流控与热点参数规则管理器）：

| 用例 | 断言 |
|---|---|
| `testPassThroughWhenNoRule` | 无规则时业务方法被执行且返回值透传 |
| `testBlockedWhenFlowRuleHit` | 命中 `FlowRule`（QPS=0）时降级返回值被写入、业务方法**未执行** |
| `testAnnotatedResourceNameIsUsed` | 方法标注 `@SentinelResource("unit.logic")` 后以该逻辑名为资源名，命中 QPS=0 规则 → 降级返回值被写入、业务未执行 |
| `testBlankAnnotationFallsBackToDefault` | `@SentinelResource("   ")` 空白值回退「全限定类名#方法名」，命中该默认名的 QPS=0 规则 → 降级返回值被写入、业务未执行 |
| `testAnnotatedResourceNameCached` | 注解方法重复解析返回同一实例，且 `RESOURCE_CACHE` 中存在该 `Method` 条目 |
| `testDefaultResourceNameCached` | 未标注方法回退默认名同样被缓存，重复解析返回同一实例 |
| `testConcurrentResourceNameConsistent` | 8 线程并发解析同一 `Method`，结果全部一致 |
| `testParamFlowHitWithMethodArgs` | Proxy 路径构造期带入实参，`ParamFlowRule`（count=0, paramIdx=0）命中 → 降级返回值被写入、业务未执行 |
| `testParamFlowHitWithOverriddenArgs` | AOP 路径构造期 args 为空，覆盖 `argsOf` 提供实参后热点规则命中 → 降级返回值被写入、业务未执行 |
| `testParamFlowPassWhenArgsMissing` | Proxy 路径无实参时 `ParamFlowChecker` 下标越界直接放行 → 业务执行（回归保护：热点规则不静默拒绝） |
| `testBlockReasonMapsEachBlockException` | 同包调用 `SentinelInterceptor.reasonOf`：`FlowException`→`FLOW`、`DegradeException`→`DEGRADE`、`ParamFlowException`→`PARAM_FLOW`、`SystemBlockException`→`SYSTEM`、`AuthorityException`→`AUTHORITY`、自定义 `BlockException` 子类→`FLOW` |
| `testParamFlowAutoReadsParaArgFromInput` | AOP 路径（`Action` + `Invocation(Action, target, input, output)`；`Input` 用 JDK 动态代理按名返回 `id=7`）上默认 `argsOf` 按形参 `@Para(name="id")` 取值，热点规则命中 → 降级返回值被写入、业务未执行 |
| `testParamFlowPassesWhenParaValueMissing` | 同一 AOP 方法但 `Input` 的 `getInt("id")` 返回 `null` → 空实参、不抛异常、业务执行（放行） |
| `testParamFlowPassesWhenNoParaAnnotation` | AOP 路径形参无 `@Para`（`Input` 里虽有同名的 `id`）→ 空实参、不抛异常、业务执行（热点规则不生效） |
| `testParamFlowPassesWhenParamTypeUnsupported` | AOP 路径形参类型为 `Date`（不在支持范围）且 `Input` 有该名值 → 空实参、不抛异常、业务执行 |
| `testParamMetaIsolatedPerMethod` | 同一 Class 的 `byId(@Para("id"))` 与 `byUid(@Para("uid"))` 共用一份 `Input`（仅含 `id`）：`byId` 命中热点规则被拦、`byUid` 取不到值放行（元数据不跨方法串值） |

内嵌 `DemoService` 不加注解，覆盖默认资源名的回退路径；`AnnotatedService` 覆盖注解命中；`ParamService`（资源名 `unit.param.hot`）覆盖 Proxy 路径带参；`AutoParamService`（资源名 `unit.param.auto`，形参带 `@Para`）覆盖 AOP 路径自动取实参与缺值边界；`BoundaryParamService` 覆盖无 `@Para`、类型不支持与同 Class 多方法元数据隔离三种边界。热点用例用 `count=0` 使判定不依赖时间窗口。

### 3.3 热生效测试 `SentinelRuleWatchTest`

| 用例 | 断言 |
|---|---|
| `testRuleHotReload` | 写入 QPS=0 规则 → 命中限流；改文件为 QPS=1000 → 等待刷新后放行（无需重启） |

用例结束在 `finally` 中关闭数据源并删除临时文件。

### 3.4 装配与模式测试 `SentinelPluginTest`

以插件生命周期口径覆盖两种模式与启停语义（共 14 例；`@Before` / `@After` 停止插件、清空五类规则管理器、清理 `csp.sentinel.dashboard.server` 与 `project.name` 两个系统属性、删除临时文件）：

| 用例 | 断言 |
|---|---|
| `localModeHotReadsRuleFileWithoutWriteBack` | 启动即加载文件规则（QPS=0 命中限流）；改文件为 QPS=1000 等待刷新后放行（热生效）；此后内存规则变更时文件内容保持不变（不回写） |
| `localModeStartIsIdempotent` | 重复 `start()` 不抛错，已加载的规则仍生效 |
| `refreshMsNonPositiveFailsFast` | 物理规则文件 + `refreshMs = 0` → 启动抛 `IllegalStateException`，消息含 `sentinel.rules.refreshMs` 并以 `: 0` 结尾（原值）；不落到 Sentinel 数据源的无键名内部异常 |
| `refreshMsOverflowFailsFast` | 物理规则文件 + `refreshMs = 3000000000`（超出 int 范围）→ 启动抛 `IllegalStateException`，消息含键名并以 `: 3000000000` 结尾；把配置改回合法值后可重新 `start()` 成功（失败不留半装配，无规则即放行） |
| `dashboardModeWritesBackOnRuleChange` | 启动后两个系统属性为配置值；内存规则变更后文件出现 `flowRules` 与对应资源名（回写 property 生效即证明热读未接管） |
| `dashboardModeFailsFastWithoutAppName` | 配了 Dashboard 但缺 `sentinel.app.name` → 抛 `IllegalStateException`，消息含 `sentinel.app.name`，且既有系统属性值未被改写 |
| `startFailureRollsBackPropertiesAndWriter` | 规则文件为非法 JSON 使启动失败（`IllegalArgumentException`）后：两个系统属性还原为启动前原值，且此后的内存规则变更不再写入文件（回写已关闭） |
| `stopRestoresPreviousSystemProperties` | 启动前把两个系统属性设为 `old:1` / `old-app` → 启动后变为配置值 → `stop()` 后恢复为原值 |
| `stopClearsPropertiesThatWereNotSet` | 启动前两个属性均未设置 → 启动后已注入 → `stop()` 后两者为 `null`（被清除） |
| `startIsIdempotent` | Dashboard 模式重复 `start()` 不改写注入值，`stop()` 后仍还原到启动前原值（快照未被二次启动覆盖） |
| `stopIsIdempotent` | 连续两次 `stop()` 不再改写已还原的原值 |
| `stopBeforeStartDoesNothing` | 未启动直接 `stop()` 不抛异常、不改动系统属性 |
| `restartAfterStopReassembles` | Dashboard 模式 `stop()` 后再 `start()`：两个系统属性重新注入、回写重新生效（内存规则变更加入文件）；再次 `stop()` 仍还原到最初原值（原本未设置的应用名再次清空） |
| `constructorRejectsNullProp` | `new SentinelPlugin(null)` 抛 `IllegalArgumentException`，消息为 `prop 不能为 null` |

「Dashboard 模式不热读」不采用「等待后文件无变化」的时间断言：回写生效本身即证明规则管理器持有的 property 是回写器而非热读数据源；本地模式的热读行为由 `localModeHotReadsRuleFileWithoutWriteBack` 正面覆盖。

### 3.5 加载契约测试 `SentinelRuleLoaderTest`

| 用例 | 断言 |
|---|---|
| `blankJsonIsRejected` | `load("")` 与 `load("   ")` 抛 `IllegalArgumentException` |
| `nullLiteralJsonIsRejected` | `load("null")` 抛 `IllegalArgumentException`（不静默当作空规则） |
| `malformedJsonIsRejected` | `load("not-a-json")` 抛 `IllegalArgumentException`，`cause` 为底层 JSON 解析异常 |
| `emptyFlowRuleArrayClearsExistingFlowRules` | 先加载 1 条 `flowRules`，再 `load("{\"flowRules\":[]}")` → `FlowRuleManager.getRules()` 为空 |
| `missingKeyKeepsExistingRulesOfThatType` | 预置 1 条 `degradeRules` 后加载只含 `flowRules` 的 JSON → `degradeRules` 未被清空 |
| `missingFastjsonFailsFastWithReadableMessage` | 用不委托系统类加载器的 `ClassLoader` 调 `ensureFastjson(loader)` → 抛 `IllegalStateException`，消息含 `fastjson2` |

每个用例的 `@Before` / `@After` 都以空列表重置五类规则管理器，用例之间无顺序依赖。

## 4. 运行方式

```shell
# 模块根目录（aifei-sentinel）执行
mvn clean verify   # 主验证命令：测试 + 打包 + 检查实际 JAR、源码包与 Java 8 字节码，必须 0 failure / 0 error
mvn test           # 快速迭代：仅跑测试阶段（架构门禁 KernelBindingTest 为 surefire 用例，test 阶段即执行；本模块无 verify 专属门禁）
```

- `KernelBindingTest` 依赖相对路径 `src/main/java`，**必须在模块根目录执行**。
- 测试全部离线，无外部服务依赖；Dashboard 相关行为通过系统属性与内存规则验证，不真连 Dashboard。

### 验证结果

在模块根目录执行 `mvn -B clean verify`：**46 个用例全部通过（0 failure / 0 error / 0 skipped）**，其中门禁 `KernelBindingTest` 9 例，行为与装配 / 规则测试 37 例（`SentinelInterceptorTest` 16、`SentinelPluginTest` 14、`SentinelRuleLoaderTest` 6、`SentinelRuleWatchTest` 1）。

demo 端到端人工验证覆盖本地模式规则热读、Dashboard 模式推送与合并回写（无回环），以及流控 / 热点参数 / 熔断三卡连发结果；验证方法见 `aifei-sentinel-demo/README.md`。

## 5. 未覆盖项与人工验证

| 项 | 说明 |
|---|---|
| transport 缺失的 fail-fast 分支 | `sentinel-transport-simple-http` 是 `provided`，测试类路径上存在；配了 Dashboard 但 classpath 无 transport 时抛 `IllegalStateException` 的分支无自动用例，需人工构造缺依赖场景。fastjson2 缺失分支已用不委托系统类加载器的 `ClassLoader` 自动覆盖 |
| Dashboard 端到端 | 起官方控制台 → 控制台改规则 → 本地 `sentinel-rules.json` 更新 → 重启规则仍在，由 demo 人工验证（`start-dashboard.bat` / `start-demo-dashboard.bat`） |
| transport 推送链路 | `sentinel-transport-simple-http` 的命令处理与推送依赖真实控制台，单测不覆盖 |
| demo 中 `@Para` 实参的真实请求链路 | 单测用动态代理 `Input` 驱动 AOP 路径；真实 Undertow 入参解析由 demo 的 `/sentinel/demo/detail?id=1` 端点人工验证 |
| 系统保护 / 黑白名单 | 依赖机器负载、`ContextUtil.enter(origin)` 等运行时上下文，当前仅覆盖流控与热点参数路径，其余共用同一埋点与加载链路 |
| Dashboard 控制台「拒绝 QPS」实时展示 | 需真实控制台与 transport 推送，单测不覆盖；由 demo 端到端连发验证返回码 |
| `@Para(path = true)` 路径形参与 `@Para(defaultValue=…)` 缺值 | 路径参数只按序号从 `Input` 取、按名不可取，SDK 不套 `@Para(defaultValue=…)`：两者都不携带热点实参（契约见 `docs/design.md` §4.4）；`@Para(defaultValue)` 语义由 `testParamFlowPassesWhenParaValueMissing` 覆盖，`@Para(path = true)` 无自动用例 |

## 6. 变更时的测试要求

- 新增或改变公共行为（配置键、资源名规则、注解命中与回退、封禁原因映射、`argsOf` 取值规则、模式分流、回写策略、系统属性生命周期）时，同步更新本文件的用例清单与 `docs/design.md`。
- 新增公共注解时补「注解命中 + 空白回退」两类用例，并确认 `KernelBindingTest` 仍通过（注解类不得引入 `cn.aifei.*` / Sentinel / Spring 类型）。
- 新增或删除公共类型、公共方法时，同步更新 `KernelBindingTest` 的公共面精确集合与签名门禁，不通过放宽断言来「兼容」新增入口。
- 触及内核绑定边界（`cn.aifei.aop.*` / `cn.aifei.core.*` 引用位置、新增对 arch / undertow / sql / transport 的引用）时，必须先让 `KernelBindingTest` 通过。
