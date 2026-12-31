# aifei-audit 开发约束

`aifei-audit` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。契约事实来源：[docs/design.md](docs/design.md)、[docs/testing.md](docs/testing.md)。

## 专属硬约束

### 公共面与依赖

- 依赖：pom 只有 `cn.aifei:aifei`（`provided`）+ `junit`（`test`），`<dependency>` 恰 3 条；零第三方 compile / runtime；测试期也不得引入日志绑定。
- 单包与公共面：主源码全在 `cn.hg.aifei.audit`，恰 6 文件、6 个 public 顶层类型（`Audit` / `AuditEvent` / `AuditInterceptor` / `AuditKit` / `AuditPlugin` / `AuditSink`）；无子包、无包内实现类、无额外 SPI、配置键或构造扩展点。
- 注解与入口：`@Audit` 恰六属性 `action` / `desc` / `args` / `mask` / `type` / `out`，不得增属性；`AuditInterceptor` 无字段、隐式 public 无参构造，接入只有 `routes.scan(..., new AuditInterceptor())`；`AuditKit` 公共面恰 `record` / `recordFailure` 两法。
- 框架引用白名单：`cn.aifei.*` 只允许出现在 `AuditPlugin`（`Aop` / `Plugin`）、`AuditInterceptor`（`Interceptor` / `Invocation`）、`AuditKit`（`Log`）；`cn.aifei.log.` 只在 `AuditKit`。
- 零副作用：不创建线程 / 线程池 / 定时器，不出现 `java.sql.`、标准输出、`printStackTrace`、日志绑定，不引用任何生态模块。

### 事件与采集

- 事件模型：`AuditEvent` 恰 21 个 `private final` 字段、21 个一一对应扁平访问器（不带 `get` 前缀，`action` → `actionCode()`）、唯一 7 参 public 分类构造、11 个嵌套类型（3 枚举 + `Terminal` / `Access` + 6 分类值对象）；不设分组访问器、setter、Builder，不覆写 `equals` / `hashCode`。字段顺序、校验消息、`toString` 格式与 `tenantId` 落位以 `docs/design.md` §3 为准。
- 唯一定义点：事件号（`UUID`）、时钟、失败隔离与告警、摘要与截断、事件组装（唯一 `new AuditEvent(`）全部在 `AuditKit`；门禁对 `System.currentTimeMillis` / `System.nanoTime` / `UUID` / `new AuditEvent(` 做单点断言。
- 摘要口径：入参 `#i=渲染值` 以 `;` 分隔，命中 `mask` 记 `<masked>`、null 记 `<null>`；返回值只记标量文本或 `类型名[size=N]`，`null` / `File` / `Path` / `byte[]` / `ByteBuffer` / 流不记；超 512 截断为前 509 + `...`。
- 渠道闭集：`Channel` 9 个常量的名称与声明顺序由 `ActionTypeContractTest` 的码值快照逐字锁定（label 由同一用例对关键取值断言）；增删改须同步快照断言与 `docs/design.md` §3.1。

### 装配、隔离与交付

- 插件与状态：`AuditPlugin` 无参构造、3 个 supplier（`setActorSupplier` / `setTraceIdSupplier` / `setTenantIdSupplier`）、`start()` / `stop()` 幂等；未启动 / 已停止 / 无落点运行期一致；`stop()` 只清自身生效快照。
- 失败隔离：一次失败恰一条 WARN；无 `fail-fast` 开关；业务异常永远原样上抛同一实例；采集期异常（空白动作码、摘要渲染、注入取值）隔离且本次不产事件；落点异常独立隔离。

## 按任务阅读

改动前按任务范围读下表中的章节，并按变更影响范围核对实际入口、调用方和测试；发现需求、文档、代码或测试不一致时，先核实行为与业务依据再一并修正。上述硬约束仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改 `pom.xml`、依赖 scope、Java 8 基线或门禁断言 | [定位与边界](docs/design.md#1-定位与边界)、[门禁与验证](docs/design.md#7-门禁与验证)、[门禁（`MinimalBoundaryTest`）](docs/testing.md#3-门禁minimalboundarytest)、[本地验证](../docs/本地验证与发布.md#2-本地验证) |
| 改公共面、`@Audit` 属性、`AuditEvent` 字段 / 嵌套类型 / 构造 | [公共面](docs/design.md#2-公共面6-个文件单包)、[事件模型](docs/design.md#3-事件模型)（§3.1 字段与构造、§3.2 采集口径） |
| 改入参 / 返回值摘要、脱敏 `mask`、512 截断 | [摘要口径](docs/design.md#33-摘要口径)、[声明采集范围：`@Audit` 六属性](README.md#31-声明采集范围audit-六属性) |
| 改注解采集、手动埋点、拦截器或事件组装（唯一 `new AuditEvent(`） | [采集链路](docs/design.md#4-采集链路)（§4.1 注解路径 / §4.2 手动埋点路径 / §4.3 共用组装与交付） |
| 改 `AuditPlugin` 装配、三个 supplier、`start()` / `stop()` 或两态语义 | [装配与状态](docs/design.md#5-装配与状态)、[两态语义](README.md#63-两态语义) |
| 改失败隔离、告警条数或异常上抛语义 | [失败隔离](docs/design.md#6-失败隔离)、[失败诊断要点](docs/testing.md#4-失败诊断要点)、[落点契约](README.md#62-落点契约必读) |
| 改测试支撑、用例或严格度登记 | [测试支撑](docs/testing.md#1-测试支撑)、[测试类与覆盖](docs/testing.md#2-测试类与覆盖)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 `README.md` 接入、能力边界或下线步骤 | [5 分钟快速开始](README.md#2-5-分钟快速开始)、[启动验证清单](README.md#72-启动验证清单)、[能力边界与已知限制](README.md#64-能力边界与已知限制)、[下线与回滚](README.md#65-下线与回滚) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md) |

## 验证与交付

- 在 `aifei-audit/` 目录执行 `mvn -o clean verify`（门禁扫描依赖模块根下的相对路径）；`MinimalBoundaryTest`（6 组门禁，逐条断言见 `docs/testing.md` §3）必须通过。库模块严格度（用例总数、门禁 / 专项例数、更严要求）统一见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。
- 告警计数用 `RecordingLogFactory`（`@BeforeClass` 安装、`@AfterClass` 还原、用例前 `clear()`）；装配用 `AuditTestUtil.start(...)` / `startWithoutSink(...)`，`@After` 调 `reset()`，不引静态 Holder。
- 注解路径单测用 `AuditTestUtil.invocation(...)`（不经 HTTP）；事件模型口径以 `AuditEventModelTest` 为准，摘要与类型口径以 `AnnotationSummaryTest` / `ActionTypeContractTest` 为准。
- 按 [README 启动验证清单](README.md#72-启动验证清单) 核对落点收到的事件；端到端按 `aifei-audit-demo/start-demo.bat` 启动实测。交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 极简约束

- 公共面精确为根包 6 文件、6 个 public 顶层类型；不新增公共类型、SPI、配置键、分组访问器、Builder、构造扩展点或线程 / 队列 / 重试 / 存储，新增能力先过设计决策。
- 事件组装、摘要、事件号、时钟、失败隔离、告警只在 `AuditKit` 一处实现，注解与手动入口不得各写一套；未注入即 `null`，不造空对象或占位串。
- 主流程保持扁平，失败隔离口径不得放宽。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
