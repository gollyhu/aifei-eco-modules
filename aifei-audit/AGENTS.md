# AGENTS.md — aifei-audit 开发约束

> 面向开发代理。契约事实来源：`docs/design.md`（事件模型见 §3）；需求：`docs/prd.md`；门禁与测试纪律：`docs/testing.md`。

## 硬约束

1. **Java 8**：`source/target 1.8`；禁 `var` / `record` / `switch` 表达式 / text block / `List.of` / `Map.of`。
2. **依赖纪律**：模块 pom 只有 `cn.aifei:aifei:1.1.2`（`provided`）+ junit（test）。零第三方 compile / runtime；test scope 也不得出现任何日志绑定。
3. **单包与公共面**：全部主源码在 `cn.hg.aifei.audit` 一个包内，恰 6 个文件、恰 6 个 public 顶层类型（`Audit` / `AuditEvent` / `AuditInterceptor` / `AuditKit` / `AuditPlugin` / `AuditSink`），无包内实现类、无子包（`spi` / `aifei` / `internal` 已删除）；门面必须是 Kit，不得改名；`AuditSink` 是唯一落点 SPI，不得新增扩展点或 SPI。
4. **事件模型**：`AuditEvent` 恰 **21 个实例字段**（全 `final`），顺序 `eventId, occurredAt, action, actionType, module, desc, actorId, actorName, target, inSummary, outSummary, result, errorCode, errorMessage, elapsedMillis, traceId, tenantId, terminal, access, serverInstance, extensions`；**唯一 7 参 public 构造器** `(Identity, Actor, ActionInfo, Source, Outcome, Params, Map<String, String>)`；21 个只读扁平 getter 与字段一一对应（`action` 的 getter 为 `getActionCode()`），**不设分组访问器**、无 `getAction()`。
    - **嵌套类型恰 11 个**：3 枚举（`Result` / `ActionType` / `Channel`）+ 2 既有值对象（`Terminal` / `Access`）+ 6 构造分类值对象（`Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params`），不得另建根包文件；值对象为叶子：不嵌类型、无 Builder、无 setter、不覆写 `equals` / `hashCode`。
    - **分组校验**：6 个分类值对象不得为 `null`（分别抛 `<name> 不能为 null`）；必填校验集中在 `Identity`（`eventId 不能为空白`）、`ActionInfo`（`action 不能为空白` / `actionType 不能为 null`）、`Outcome`（`result 不能为 null`）；`extensions` 为 `null` 视同空 map。
    - **租户落位**：`tenantId` 只由 `Identity` 承载并经 `getTenantId()` 读取，不写入 `extensions`；可空、不 trim、不做非空校验；来源经 `AuditPlugin.setTenantIdSupplier` 预填，未注入为 `null`。
    - **命名与输出**：入参摘要字段名为 `inSummary`（`getInSummary()`），不存在 `argsSummary` / `getArgsSummary()`；**不设 `client`**；`toString()` 输出 21 项（`traceId` 之后为 `tenantId` 段）；`extensions` 防御性拷贝 + 不可修改视图（空白键值条目丢弃，保留插入序）。
5. **唯一定义点**：事件号（`UUID`）、时钟（`System.currentTimeMillis` / `System.nanoTime`）、失败隔离与告警（`AuditKit#deliver` / `#safeGet` / `#warn`）、摘要与截断（`AuditKit#summarizeArgs` / `#summarizeReturn` / `#truncate`）、事件组装（`AuditKit#event` 是 `src/main/java` 内唯一 `new AuditEvent(` 调用点）。这些 token 在门禁里是唯一落点断言，实现类不得复制规则。
6. **框架类型边界**：`cn.aifei.*` 只允许出现在 `AuditPlugin`（`Aop` / `Plugin`）、`AuditInterceptor`（`Interceptor` / `Invocation`）、`AuditKit`（`Log`）三个文件；`cn.aifei.log.` 只在 `AuditKit`。
7. **日志**：只用 `AuditKit.warn`（惰性获取、获取失败吞掉、前缀 `[aifei-audit] `）。禁 `System.out` / `System.err` / `printStackTrace`、禁任何日志绑定。
8. **零线程 / 零存储**：不得创建线程、线程池、定时器；不得出现 `java.sql.`；不得引用任何生态模块（`cn.aifei.vip.` 及 `cn.hg.aifei.<module>` 前缀）。
9. **失败隔离口径**：一次失败一条 `warn`；无 `fail-fast` 开关；业务异常永远原样上抛（`assertSame`）；采集期任何异常（空白动作码、摘要渲染抛异常、注入取值异常）由 `AuditKit.deliver` 隔离并恰记一条 WARN，本次不产事件；落点异常独立隔离并恰记一条 WARN。
10. **采集时机**：`AuditInterceptor.intercept` 先读 `inv.getMethod()` 上的 `@Audit`，未标注或 `AuditPlugin.active() == null` 直接 `inv.invoke()`；否则取 `startNanos` / `occurredAt` → `try { inv.invoke(); } catch (Throwable businessFailure) { emit(...); throw businessFailure; }` → `emit(..., inv.getReturnValue(), null, ...)`；无 `finally` 块。
11. **注解**：`@Audit` 恰六个属性：`action()`（动作码，必填）、`desc() default ""`、`args() default false`、`mask() default {}`、`type() default AuditEvent.ActionType.OTHER`、`out() default false`；不得新增属性或配置键。
12. **插件与状态**：`AuditPlugin` 无参构造，零配置键；三个 supplier 注入点 `setActorSupplier` / `setTraceIdSupplier` / `setTenantIdSupplier`（`Supplier<String>`），链式返回自身；`start()` / `stop()` 幂等；容器探测落点 `Aop.get(AuditSink.class)` 失败即 `null`；未启动 / 已停止 / 无落点运行期一致（不产事件、不抛、不重复记日志）。
13. **接入形态**：`AuditInterceptor` 无字段、隐式 public 无参构造（恰一个 public 构造器），不提供带参构造或可插拔实现；接入只有 `routes.scan(..., new AuditInterceptor())` 一种。
14. **枚举口径**：`Result` / `ActionType` / `Channel` 均须 `String code()` 与 `String label()`；`code()` 大写下划线，`Result` 为 `SUCCESS` / `FAILURE`；`actionType` 由注解 `type` 显式声明，缺省 `OTHER`，不由 `action` 推导。
15. **手动埋点门面**：`AuditKit` 公共面恰 **2 个**方法：`record(action, desc)`、`recordFailure(action, desc, error)`；`action` 空白抛 `IllegalArgumentException("action 不能为空白")`，`error` 为 null 抛 `IllegalArgumentException("error 不能为 null")`；未装配静默返回；耗时恒 `0`、摘要恒 `null`、`actionType` 恒 `OTHER`。
16. **摘要口径**：入参摘要按位 `#i=渲染值`、位间 `;`，命中 `mask` 渲染 `<masked>`、`null` 渲染 `<null>`；返回值摘要记标量文本或 `类型名[size=N]`，`null` / `File` / `Path` / `byte[]` / `ByteBuffer` / `InputStream` / `OutputStream` / `Reader` / `Writer` 不记；超 512 字符截断为前 509 字符 + `...`。

## 测试纪律

- 每个测试类 `@BeforeClass` 装 `RecordingLogFactory`，`@AfterClass` 还原（框架默认 `NoLogFactory` 取日志直接抛异常）。
- 断言「恰一条告警」用 `RecordingLogFactory.count("warn")`，不要抓标准输出。
- 注解路径单测不启动 HTTP：`AuditTestUtil.invocation(...)` 按 `Action + Invocation` 真实形态驱动。
- 装插件统一走 `AuditTestUtil.start(plugin, sink)` / `startWithoutSink(plugin)`，`@After` 调 `AuditTestUtil.reset()`（停止插件 + `AopKit.get().setAopFactory(new AopFactory())` 重置容器）；不要再引入静态 Holder。
- 构造侧测试使用 7 参分类构造器；事件结构断言以 `AuditEventModelTest` 为准（21 字段 / 21 getter / 11 嵌套类型 / 唯一 7 参构造器）。
- 摘要与动作类型口径以 `AnnotationSummaryTest` 与 `ActionTypeContractTest` 为准。
- 门禁测试 `MinimalBoundaryTest` 扫描根为模块根下相对路径，**必须在模块根目录执行**。

## 门禁

`mvn clean verify` 会跑 `MinimalBoundaryTest`（G-01~G-06：公共面精确集合、时钟/事件号单点、日志与框架引用落点、无副作用与生态引用、Java 8 与依赖边界、事件构造单点与分类值对象只读）。

## 极简约束

- 公共面精确为根包 6 个文件、6 个 public 顶层类型；事件嵌套类型精确为 3 枚举 + 2 既有值对象 + 6 构造分类值对象；不得新增公共类型、SPI、配置键、分组访问器、Builder 或构造扩展点，新增能力先过设计决策。
- 事件模型保持 21 字段平铺与唯一 7 参分类构造；`new AuditEvent(` 只在 `AuditKit#event` 出现；未注入即 `null`，不造空对象、占位串或多余默认值。
- 事件组装、摘要、事件号、时钟、失败隔离、告警只在 `AuditKit` 一处实现，注解与手动入口不得各写一套。
- 不新增线程池、队列、重试、存储、配置键或 `catch` 白名单外捕获；主流程保持扁平，失败隔离口径不得放宽。
- 交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核，清理本次变更废弃的代码并与 `README.md` / `docs/design.md` 同步。
