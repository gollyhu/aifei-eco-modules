# AGENTS.md — aifei-audit 开发约束

> 面向开发代理。契约事实来源：`docs/design.md`（事件模型见 §3.1.2 与 §3.4）；需求：`docs/prd.md`；门禁与测试纪律：`docs/testing.md`。

## 硬约束

1. **Java 8**：`source/target 1.8`；禁 `var` / `record` / `switch` 表达式 / text block / `List.of` / `Map.of`。
2. **依赖纪律**：模块 pom 只有 `cn.aifei:aifei:1.1.2`（`provided`）+ junit（test）。零第三方 compile / runtime；test scope 也不得出现任何日志绑定。
3. **公共面**：根包顶层 public 类型精确 4 个（`Audit` / `AuditEvent` / `AuditKit` / `AuditException`），`spi` 精确 3 个，`aifei` 2 个。事件模型的枚举与值对象**只能是 `AuditEvent` 的 public static 嵌套类型**（清单见条目 12：`Result` / `ActionType` / `Channel` / `Terminal` / `Access`）——不得另建根包文件（`G-01` 文件集合等值），不得新增 SPI（`G-02`）。`Terminal` / `Access` 是**叶子值对象**：内部不得再嵌类型、不得带 Builder、不得覆写 `equals` / `hashCode`。事件公共面只有 20 个扁平 getter，**不设分组访问器与分组值对象**。新增公共类型须先过设计决策；门面必须是 Kit，不得改名。
4. **唯一定义点**：事件构造（`internal/EventFactory`）、脱敏截断（`internal/Truncator`，`#summary` 与 `#out` 共用 `#truncate`）、成败判定兜底（`internal/ResultPolicy`）、失败隔离 `catch`（`internal/SafeInvoker` / `internal/AuditSpi` / `internal/AuditCollector#intercept`）、事件号（`internal/EventIds`）、时钟（`internal/Clock`）、配置键与默认值（`internal/AuditConfig`）、注解属性读取（`internal/AuditAnnotations`）。实现类不得复制这些规则。
5. **`catch` 白名单**：`src/main/java` 中只有三个文件可出现 `catch (`，且 `AuditCollector` 的每个 `catch` 块必须在 200 字符内 `throw`。新增隔离点须同步门禁与设计文档。
6. **框架类型边界**：`cn.aifei.*` 只在 `aifei` 包；`internal` 内**唯一**登记点是 `SafeInvoker` → `cn.aifei.log.*`（白名单恒 1 条，多一条即门禁红）。需要框架能力的另外两处一律经端口由接入包注入：`AuditInvocation`（调用现场）、`AuditSpi.Environment`（容器查找 + 包扫描）。不许为其它 `internal` 类型开口子；改结构必须同步 `ArchitectureBoundaryTest`。
7. **日志**：只用 `SafeInvoker#warn`（惰性获取、获取失败吞掉）。禁 `System.out` / `System.err` / `printStackTrace`、禁任何日志绑定。
8. **零线程 / 零存储**：不得创建线程、线程池、定时器；不得出现 `java.sql.`。
9. **失败隔离口径**：一次失败一条 `warn`；`fail-fast` 只覆盖落点契约违约；业务异常永远原样上抛（`assertSame`）。
10. **采集时机**：入参只能在 `inv.invoke()` 之后读取，返回值摘要（`outSummary`）同源同期，采集在 `proceed()` 返回之后与捕获业务异常处两处（`try` 成功后 `record(..., null)`；`catch (Throwable businessFailure)` 内 `record(...)` 后原样 `throw`，无 `finally` 块）；`outSummary` 在业务失败时恒 `null`；`deliver` 先判断 `businessFailed` 再决定是否上抛落点异常。
11. **`internal` 可见性与定位**：全部类型 `public` 是 Java 跨包硬约束（根包与 `aifei` 包必须调用），属**非承诺 API**；消费方不得引用 `cn.hg.aifei.audit.internal.*`，模块不保证其兼容性。
12. **事件契约**：`AuditEvent` 恰 **20 个实例字段**（20 个要素平铺，全 `final`），顺序 `eventId, occurredAt, action, actionType, module, desc, actorId, actorName, target, inSummary, outSummary, result, errorCode, errorMessage, elapsedMillis, traceId, terminal, access, serverInstance, extensions`；**唯一 20 参 public 构造器**（参数顺序 = 字段顺序），无 Builder、无 EMPTY、无其它参数个数的重载。要点三条：
    - **访问器**：20 个只读 getter 与 20 个字段一一对应（`getEventId()`、`getActionCode()` 恒返回业务码 `String`、`getActionType()`、`getResult()` → `Result`、`getTerminal()`、`getAccess()`、`getServerInstance()`、`getExtensions()` …），直接读各自 `final` 字段；`action` 字段的 getter 命名为 `getActionCode()`（与 `getActionType()` 同族，避免与动作类型混淆）；**不设** `getIdentity()` / `getActor()` / `getActionInfo()` / `getSource()` / `getOutcome()` / `getParams()` 等分组访问器，**不设** `getAction()`，也不设分组值对象。
    - **命名与禁用项**：入参摘要字段名为 `inSummary`（`getInSummary()`，落库列 `in_summary`），不存在 `argsSummary` / `getArgsSummary()` / `args_summary`；**不设 `client`** —— 无 `getClient`、无 `toString` 段、无 `audit.client.enabled` 键、无 `setClientSupplier`（来源信息由 `terminal` / `access` / `serverInstance` 承载）。
    - **取值与输出**：`@Audit` 的 `type()` / `out()` 只能显式声明，`action` 码不推导 `actionType`；`terminal` / `access` 未注入即 `null`（不造空对象、不用占位串）；`extensions` 未提供即空 map（防御性拷贝 + 不可修改视图，空白键值条目丢弃）；`AuditEvent` 自身不设 Builder，内部构造统一经 `internal/EventFactory.Builder#build`（`build()` 是唯一 20 参调用点，`eventId` / `action` 空白与 `actionType` / `result` 为 null 在构造器内校验，一律 `throw` 不 `catch`）；`toString()` 恒输出 20 个要素的扁平段，不出现已删除的分组段。
13. **枚举口径**：`Result` / `ActionType` / `Channel` 均须 `String code()`（稳定机器码，统计 / 检索 / 落库唯一键）与 `String label()`（简体中文，仅展示）；`code()` 取大写下划线，`Result` 沿用 `SUCCESS` / `FAILURE`。
14. **手动埋点门面**：`AuditKit` 公共面恰 **4 个**方法：`record(action, desc, target)`、`record(action, type, desc, target, extensions)`、`recordFailure(action, desc, target, error)`、`recordFailure(action, type, desc, target, errorCode, errorMessage)`；参数序统一 `(action, type, desc, target, ...)`，不带 `type` 的两个方法动作类型恒 `OTHER`；`action` 空白或 `type` / `error` 为 null 抛 `IllegalArgumentException`。

## 测试纪律

- 每个测试类 `@BeforeClass` 装 `RecordingLogFactory`，`@AfterClass` 还原（框架默认 `NoLogFactory` 取日志直接抛异常）。
- 断言「恰一条告警」用 `RecordingLogFactory.count("warn")`，不要抓标准输出。
- 注解路径单测不启动 HTTP：`AuditTestUtil.invocation(...)` 按 `Action + Invocation` 真实形态驱动。
- 框架拒绝同类型二次注册：`AuditSink` 只在 `ConfigAndLifecycleTest` 里注册一次，其余用例直接装运行期快照（`AuditHolder`）。
- 装快照统一走 `AuditTestUtil.runtime(sink, actor, judge, trace, terminal, access, 配置键值对...)`：**6 个可空参数**（对应 `AuditRuntime` 的 7 参构造器），不提供其它参数个数的兼容重载；`terminal` / `access` 无需注入时显式传 `null`。

## 门禁

`mvn clean verify` 会跑 `ArchitectureBoundaryTest`（G-01~G-15），扫描根为模块根下相对路径，**必须在模块根目录执行**。

## 极简约束

- 公共面精确为根包 4 个 + `spi` 3 个 + `aifei` 2 个类型；不得新增公共类型、SPI、事件分组访问器或 Builder，新增能力先过设计决策。
- 事件模型保持 20 字段平铺与唯一 20 参构造；未注入即 `null`，不造空对象、占位串或多余默认值。
- 事件构造、脱敏截断、成败判定、失败隔离、配置键只在既有唯一定义点实现，采集与手动入口不得各写一套。
- 不新增线程池、队列、重试、存储或 `catch` 白名单外捕获；主流程保持扁平，失败隔离口径不得放宽。
- 交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核，清理本次变更废弃的代码并与 `README.md` / `docs/design.md` 同步。
