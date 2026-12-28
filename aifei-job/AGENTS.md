# aifei-job 开发约束

`aifei-job` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、依赖、门禁）、`docs/testing.md`。

## 专属硬约束

- **v1 无预留**：不建 `cluster` 包、不声明 `job.cluster.*` 键、不留 `TODO` / 注释掉的代码 / 未使用参数。
- **依赖**：`cn.aifei:aifei` 为 `provided`（消费方自带；README 必须声明「消费方须自带 `aifei`」）；`org.quartz-scheduler:quartz:2.3.2` 与 `org.slf4j:slf4j-api:1.7.30` 为 `compile` 例外（本模块已声明，见 `docs/design.md` §9.5）；不得引入任何日志绑定，不得新增其它直接依赖。Quartz 只允许使用 `CronExpression`（`local` 包为唯一触点），禁 `Scheduler` / `JobDetail` / `Trigger` / `JobDataMap` / `JobStore`；模块代码零 `org.slf4j.*` 引用。
- **exclusion 只写实测存在项**：当前 3 条（`com.mchange:c3p0` / `com.mchange:mchange-commons-java` / `com.zaxxer:HikariCP-java7`）；`c3p0:c3p0` 旧 groupId 在 Quartz 2.3.2 不存在，不得写入。实测允许清单 5 构件见 `docs/design.md` §9.3。
- **日志**：模块自身记录统一走 `cn.aifei.log.Log`，惰性获取（方法内 / 构造内），禁 `static` 字段持有 `Log`；`cn.aifei.log.*` 是唯一允许出现在任意包的框架类型（仅 4 个 `internal` 文件：`JobRunner` / `JobWakeTask` / `JobScheduler` / `JobEvents`，新增第 5 处属行为变更）；`aifei` 包引用其它 `cn.aifei.*` 仅限 `JobPlugin` 与 `AifeiJobContainer`；禁 `System.err` / `System.out`。
- **公共面收敛**：公共 API 零第三方类型、零框架类型；根包公共类型固定 3 个（`Job` / `JobEvent` / `JobListener`），无观测门面、无自定义异常类型、无任务状态存储；启动期失败一律 `IllegalArgumentException`，消息由 `internal.JobErrors` 唯一生产；`internal` / `local` / `aifei` 为非承诺 API；公共面不得出现内部行话。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

- ① 第三方 import 只在 `local` 且必须是 `org.quartz.*`（`org.quartz.*` 只在 `local`）。
- ② `cn.aifei.*`（除本模块）只在 `aifei`；唯一例外 `cn.aifei.log.*` 任意包可用。
- ③ 全模块禁 `import org.slf4j.`；④ 全模块禁 `import java.sql.`。
- ⑤ 根包顶层公共 `.java` 精确 3 个且文件名集合精确相等（`JobEvent.Phase` 为嵌套类型）。
- ⑥ 接入包 `cn/hg/aifei/job/aifei/` 存在且含 `JobPlugin.java`。
- 新增包引入新第三方类型须先更新 `docs/design.md` §10 门禁表再改断言；必须在 `aifei-job/` 根目录执行。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 任务名生成（`类全名#方法名`） | `internal.JobScanner#taskNameOf` |
| 触发属性三选一与越界校验 | `internal.JobTrigger#of`（三个静态工厂为属性归一入口） |
| cron 校验与下次触发计算 | `local.QuartzCronCalculator`（`internal.CronCalculator` 契约） |
| 下次触发延迟（三触发方式唯一分叉点） | `internal.JobSchedule#nextDelay` |
| fixedRate 超时跳过判定与跳过事件时间 | `internal.JobSchedule#overduePlanTime` |
| 被拒事件分发与节拍基准重置 | `internal.JobWakeTask#run` 的 `catch` 块 |
| 事件装配与分发顺序（`STARTED` 先于 `lastStart`） | `JobEvent#of` + `internal.JobRunner` |
| 监听器解析（缺失即无、多例即失败） | `internal.JobInstances#optionalSingle` |
| 监听器分发与回调异常捕获 | `internal.JobEvents#dispatch` |
| 容器单例语义映射（与 `AopFactory#doGet` 一致） | `aifei.AifeiJobContainer#isSingleton` |
| 配置键 / 默认值 / 解析校验 | `internal.JobConfig` |
| 任务名判重 | `internal.JobRegistry` 构造期 |
| 续排投递 | `internal.JobScheduler#reschedule` |
| 启动期失败消息生产（配置、注解、扫描与容器校验） | `internal.JobErrors`；仅两处构造期参数校验例外、直接 `new IllegalArgumentException`：`JobPlugin` 的 `prop == null`、`JobScheduler` 的 `shutdownTimeoutMillis < 0` |
| 停机等待上限 | `internal.JobScheduler#DEFAULT_SHUTDOWN_TIMEOUT_MILLIS` |

## 行为契约红线

- **调度模型**：唤醒层 `ScheduledThreadPoolExecutor` 固定 1 线程（只提交）；执行层 `ThreadPoolExecutor`（`job.pool.size` + `job.pool.queue` 有界队列）。禁 >1 唤醒线程、禁 `CallerRunsPolicy`、禁静默丢弃 handler、禁阻塞 `put`。
- **同任务恒串行**；不提供重叠开关。续排只有两处：执行结束点（`JobRunner` 的 `finally`）与提交被拒点（`JobWakeTask` 的 `catch`）。
- **被拒重排入参**：`isFirst = false`，`lastStart` 与 `lastEnd` 同置同一个 `now`（一次取时刻）。
- **`SKIPPED` 事件时间**：提交被拒 = 原计划触发时刻；fixedRate 超时 = `lastStart + fixedRate`；停机剩余 = 原计划触发时刻；一律不晚于新基准 `now`。
- **停机顺序**：`stopping` → 唤醒层 `setExecuteExistingDelayedTasksAfterShutdownPolicy(false)` + `shutdown()` → 执行层 `shutdown()` → `awaitTermination(DEFAULT_SHUTDOWN_TIMEOUT_MILLIS)`（固定 10 秒，不提供配置键）→ 超时 `shutdownNow()` 分发 `SKIPPED` → 唤醒层 `shutdownNow()`。执行层队列已到点未执行的分发 `SKIPPED`；唤醒层未到点的直接丢弃、不分发事件。
- **异常隔离**：任务体异常（含 `Error`）就地捕获，`finally` 续排不断链；`InvocationTargetException` 解包为 `error`。
- **监听器**：可选单例、`start()` 取一次；同步回调在产生事件线程；`STARTED` 在 `lastStart` 采样之前发出；模块不保留最近终态，观测只经事件流。
- **启动期只抛 `IllegalArgumentException`**（`JobPlugin` 构造期 `prop == null` 同一类型）；运行期不抛；配置解析全部在 `JobPlugin.start()`，失败即回滚不留半装配。
- **方法发现**：只扫类自身声明方法（跳过 synthetic / bridge），须 `public` 实例、非 `static`、返回 `void`、无参，且 `@Job` 的三个触发属性恰好一个成立；候选类发现只用框架 `cn.aifei.scanner.Scanner`（仅 `aifei` 包）。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [架构门禁设计（ArchitectureBounda…](docs/design.md#10-架构门禁设计architectureboundarytest)、[依赖](docs/design.md#9-依赖)、[公共 API 契约（根包精确 3 类型）](docs/design.md#3-公共-api-契约根包精确-3-类型)、[门禁与契约抽查（未改动用例，仅复核）](docs/testing.md#96-门禁与契约抽查未改动用例仅复核) |
| 改配置、装配或生命周期 | [配置键与注解属性](docs/design.md#8-配置键与注解属性)、[配置键（3 个，构造期只持 Prop 引用，解…](docs/design.md#81-配置键3-个构造期只持-prop-引用解析与校验全部在-start) |
| 改行为契约、异常语义或核心流程 | [程序调用流程（时序图）](docs/design.md#7-程序调用流程时序图) |
| 改唯一定义点或跨文件规则 | [内部结构](docs/design.md#4-内部结构)、[每类规则的唯一定义点（实现类不得复制）](docs/design.md#43-每类规则的唯一定义点实现类不得复制) |
| 改测试、用例或验证命令 | [新增约定](docs/testing.md#8-新增约定)、[运行方式](docs/testing.md#1-运行方式)、[表达式用例清单（CronExpressionCas…](docs/testing.md#4-表达式用例清单cronexpressioncasestest共-31-条)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置参考](README.md#3-配置参考)、[注意事项](README.md#6-注意事项)、[快速开始](README.md#1-快速开始) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-job/` 根目录执行**：`mvn clean verify`（单用例 `mvn test -Dtest=类名#方法名`）；`mvn dependency:tree -Dverbose`（核对允许清单）。测试不依赖真实时钟、禁秒级 `Thread.sleep`（`CountDownLatch` + ≤5s 超时）；`@BeforeClass` 调 `TestLogs.install()`。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面精确 3 类型（`Job` / `JobEvent` / `JobListener`）；不得新增公共类型、方法、配置键或 SPI；不提供公共观测面与任务状态存储；v1 不留桩代码、`TODO`、预留参数与集群配置。
- 单飞自续排、拒绝重排与停机收敛语义不得被配置放宽或改写；并发结构改动须先更新设计决策。
- Quartz 仅用于 `CronExpression`；事件、失败消息、配置解析、任务命名与触发属性校验保持唯一定义点；不新增管理 API 或额外线程池。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
