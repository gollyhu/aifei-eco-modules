# AGENTS.md — aifei-audit 开发约束

> 面向开发代理。契约事实来源：`docs/design.md`（事件模型见 §3.1.2 与 §3.4）；需求：`docs/prd.md`；门禁与测试纪律：`docs/testing.md`。

## 硬约束

1. **Java 8**：`source/target 1.8`；禁 `var` / `record` / `switch` 表达式 / text block / `List.of` / `Map.of`。
2. **依赖纪律**：模块 pom 只有 `cn.aifei:aifei:1.1.2`（`provided`）+ junit（test）。零第三方 compile / runtime；test scope 也不得出现任何日志绑定。
3. **公共面**：根包顶层 public 类型精确 4 个（`Audit` / `AuditEvent` / `AuditKit` / `AuditException`），`spi` 精确 3 个，`aifei` 2 个。事件模型的枚举与值对象**只能是 `AuditEvent` 的 public static 嵌套类型**：`Result` / `ActionType`（11 常量）/ `Channel`（8 常量）/ `Terminal`（7 子项）/ `Access`（channel + entry）——不得另建根包文件（`G-01` 文件集合等值），不得新增 SPI（`G-02`）。新增公共类型须先过设计决策；门面必须是 Kit，不得改名。
4. **唯一定义点**：事件构造（`internal/EventFactory`）、脱敏截断（`internal/Truncator`，`#summary` 与 `#out` 共用 `#truncate`）、成败判定兜底（`internal/ResultPolicy`）、失败隔离 `catch`（`internal/SafeInvoker` / `internal/AuditSpi` / `internal/AuditCollector#intercept`）、事件号（`internal/EventIds`）、时钟（`internal/Clock`）、配置键与默认值（`internal/AuditConfig`）、注解属性读取（`internal/AuditAnnotations`）。实现类不得复制这些规则。
5. **`catch` 白名单**：`src/main/java` 中只有三个文件可出现 `catch (`，且 `AuditCollector` 的每个 `catch` 块必须在 200 字符内 `throw`。新增隔离点须同步门禁与设计文档。
6. **框架类型边界**：`cn.aifei.*` 只在 `aifei` 包；`internal` 内**唯一**登记点是 `SafeInvoker` → `cn.aifei.log.*`（白名单恒 1 条，多一条即门禁红）。需要框架能力的另外两处一律经端口由接入包注入：`AuditInvocation`（调用现场）、`AuditSpi.Environment`（容器查找 + 包扫描）。不许为其它 `internal` 类型开口子；改结构必须同步 `ArchitectureBoundaryTest`。
7. **日志**：只用 `SafeInvoker#warn`（惰性获取、获取失败吞掉）。禁 `System.out` / `System.err` / `printStackTrace`、禁任何日志绑定。
8. **零线程 / 零存储**：不得创建线程、线程池、定时器；不得出现 `java.sql.`。
9. **失败隔离口径**：一次失败一条 `warn`；`fail-fast` 只覆盖落点契约违约；业务异常永远原样上抛（`assertSame`）。
10. **采集时机**：入参只能在 `inv.invoke()` 之后读取，返回值摘要（`outSummary`）同源同期，采集全部在 `finally`；`outSummary` 在业务失败时恒 `null`；`deliver` 先判断 `businessFailed` 再决定是否上抛落点异常。
11. **`internal` 可见性与定位**：全部类型 `public` 是 Java 跨包硬约束（根包与 `aifei` 包必须调用），属**非承诺 API**；消费方不得引用 `cn.hg.aifei.audit.internal.*`，模块不保证其兼容性。
12. **事件契约**：`AuditEvent` 恰 **20 字段**，顺序 `eventId, occurredAt, action, actionType, module, desc, actorId, actorName, target, argsSummary, outSummary, result, errorCode, errorMessage, elapsedMillis, traceId, terminal, access, serverInstance, extensions`；**唯一 20 参 public 构造器**（无 Builder、无 EMPTY、无其它参数个数的重载）。不设 `client` 字段：无 `getClient`、无 `toString` 段、无 `audit.client.enabled` 键、无 `setClientSupplier`（来源信息由 `terminal` / `access` / `serverInstance` 承载）。`terminal` / `access` 未注入即 `null`（不造空对象、不用占位串）；`extensions` 未提供即空 map（防御性拷贝 + 不可修改视图，空白键值条目丢弃）。`@Audit` 的 `type()` / `out()` 只能显式声明，`action` 码不推导 `actionType`。`AuditEvent` 自身不设 Builder，内部构造统一经 `internal/EventFactory.Builder#build`（`build()` 是唯一 20 参调用点）。
13. **枚举口径**：`Result` / `ActionType` / `Channel` 均须 `String code()`（稳定机器码，统计 / 检索 / 落库唯一键）与 `String label()`（简体中文，仅展示）；`code()` 取大写下划线，`Result` 沿用 `SUCCESS` / `FAILURE`。

## 测试纪律

- 每个测试类 `@BeforeClass` 装 `RecordingLogFactory`，`@AfterClass` 还原（框架默认 `NoLogFactory` 取日志直接抛异常）。
- 断言「恰一条告警」用 `RecordingLogFactory.count("warn")`，不要抓标准输出。
- 注解路径单测不启动 HTTP：`AuditTestSupport.invocation(...)` 按 `Action + Invocation` 真实形态驱动。
- 框架拒绝同类型二次注册：`AuditSink` 只在 `ConfigAndLifecycleTest` 里注册一次，其余用例直接装运行期快照（`AuditHolder`）。
- 装快照统一走 `AuditTestSupport.runtime(sink, actor, judge, trace, terminal, access, 配置键值对...)`：**6 个可空参数**（对应 `AuditRuntime` 的 7 参构造器），不提供其它参数个数的兼容重载；`terminal` / `access` 无需注入时显式传 `null`。

## 门禁

`mvn clean verify` 会跑 `ArchitectureBoundaryTest`（G-01~G-15），扫描根为模块根下相对路径，**必须在模块根目录执行**。
