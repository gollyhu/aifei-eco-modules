# AGENTS.md — aifei-audit 开发约束

> 面向开发代理。契约事实来源：`docs/design.md`；需求与验收：`docs/prd.md`；测试与门禁：`docs/testing.md`。以下只列不可违反的硬约束，细节以这三份文档为准。

## 硬约束

1. **Java 8**：`source/target 1.8`；禁 `var` / `record` / `switch` 表达式 / text block / `List.of` / `Map.of` / `Set.of`。
2. **依赖纪律**：pom 只有 `cn.aifei:aifei`（`provided`）+ `junit`（`test`），`<dependency>` 恰 3 条；零第三方 compile / runtime；测试期也不得引入日志绑定。
3. **单包与公共面**：主源码全在 `cn.hg.aifei.audit`，恰 6 文件、6 个 public 顶层类型（`Audit` / `AuditEvent` / `AuditInterceptor` / `AuditKit` / `AuditPlugin` / `AuditSink`）；无子包、无包内实现类、无额外 SPI、配置键或构造扩展点。
4. **事件模型**：`AuditEvent` 恰 21 个 `private final` 字段、21 个一一对应扁平 getter（`action` → `getActionCode()`）、唯一 7 参 public 分类构造、11 个嵌套类型（3 枚举 + `Terminal` / `Access` + 6 分类值对象）；不设分组访问器、setter、Builder，不覆写 `equals` / `hashCode`。字段顺序、校验消息、`toString` 格式与 `tenantId` 落位以 `docs/design.md` §3 为准。
5. **唯一定义点**：事件号（`UUID`）、时钟、失败隔离与告警、摘要与截断、事件组装（唯一 `new AuditEvent(`）全部在 `AuditKit`；门禁对 `System.currentTimeMillis` / `System.nanoTime` / `UUID` / `new AuditEvent(` 做单点断言。
6. **框架引用白名单**：`cn.aifei.*` 只允许出现在 `AuditPlugin`（`Aop` / `Plugin`）、`AuditInterceptor`（`Interceptor` / `Invocation`）、`AuditKit`（`Log`）；`cn.aifei.log.` 只在 `AuditKit`。
7. **零副作用**：不创建线程 / 线程池 / 定时器，不出现 `java.sql.`、标准输出、`printStackTrace`、日志绑定，不引用任何生态模块。
8. **失败隔离**：一次失败恰一条 WARN；无 `fail-fast` 开关；业务异常永远原样上抛同一实例；采集期异常（空白动作码、摘要渲染、注入取值）隔离且本次不产事件；落点异常独立隔离。
9. **注解与入口**：`@Audit` 恰六属性 `action` / `desc` / `args` / `mask` / `type` / `out`，不得增属性；`AuditInterceptor` 无字段、隐式 public 无参构造，接入只有 `routes.scan(..., new AuditInterceptor())`；`AuditKit` 公共面恰 `record` / `recordFailure` 两法。
10. **插件与状态**：`AuditPlugin` 无参构造、3 个 supplier（`setActorSupplier` / `setTraceIdSupplier` / `setTenantIdSupplier`）、`start()` / `stop()` 幂等；未启动 / 已停止 / 无落点运行期一致；`stop()` 只清自身生效快照。
11. **摘要口径**：入参 `#i=渲染值` 以 `;` 分隔，命中 `mask` 记 `<masked>`、null 记 `<null>`；返回值只记标量文本或 `类型名[size=N]`，`null` / `File` / `Path` / `byte[]` / `ByteBuffer` / 流不记；超 512 截断为前 509 + `...`。

## 测试纪律

- 告警计数用 `RecordingLogFactory`（`@BeforeClass` 安装、`@AfterClass` 还原、用例前 `clear()`）；装配用 `AuditTestUtil.start(...)` / `startWithoutSink(...)`，`@After` 调 `reset()`，不引静态 Holder。
- 注解路径单测用 `AuditTestUtil.invocation(...)`（不经 HTTP）；事件模型口径以 `AuditEventModelTest` 为准，摘要与类型口径以 `AnnotationSummaryTest` / `ActionTypeContractTest` 为准。
- 每个类与方法都要有一行说明注释；`MinimalBoundaryTest` 依赖模块根相对路径，必须在 `aifei-audit` 目录内执行。

## 门禁

`mvn -o clean verify` 必须全绿；`MinimalBoundaryTest`（G-01~G-06）的逐条断言见 `docs/testing.md` §3。

## 极简约束

- 公共面精确为根包 6 文件、6 个 public 顶层类型；不新增公共类型、SPI、配置键、分组访问器、Builder、构造扩展点或线程 / 队列 / 重试 / 存储，新增能力先过设计决策。
- 事件组装、摘要、事件号、时钟、失败隔离、告警只在 `AuditKit` 一处实现，注解与手动入口不得各写一套；未注入即 `null`，不造空对象或占位串。
- 主流程保持扁平，失败隔离口径不得放宽；交付前对照 `docs/极简设计准则.md` 复核 diff，清理废弃代码并同步 `README.md` / `docs/design.md`。
