# aifei-job 开发约束

`aifei-job` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`（契约、依赖、门禁）、`docs/testing.md`。

## 专属硬约束

- **v1 无预留**：不建 `cluster` 包、不声明 `job.cluster.*` 键、不留 `TODO` / 注释掉的代码 / 未使用参数。
- **依赖**：`cn.aifei:aifei` 为 `provided`（消费方自带；README 必须声明「消费方须自带 `aifei`」）；`org.quartz-scheduler:quartz:2.3.2` 与 `org.slf4j:slf4j-api:1.7.30` 为 `compile` 例外（本模块已声明，见 `docs/design.md` §9.5）；不得引入任何日志绑定，不得新增其它直接依赖。Quartz 只允许使用 `CronExpression`（`local` 包为唯一触点），禁 `Scheduler` / `JobDetail` / `Trigger` / `JobDataMap` / `JobStore`；模块代码零 `org.slf4j.*` 引用。
- **exclusion 只写实测存在项**：当前 3 条（`com.mchange:c3p0` / `com.mchange:mchange-commons-java` / `com.zaxxer:HikariCP-java7`）；`c3p0:c3p0` 旧 groupId 在 Quartz 2.3.2 不存在，不得写入。实测允许清单 5 构件见 `docs/design.md` §9.3。
- **日志**：模块自身记录统一走 `cn.aifei.log.Log`，惰性获取（方法内 / 构造内），禁 `static` 字段持有 `Log`；`cn.aifei.log.*` 是唯一允许出现在任意包的框架类型（仅 4 个 `internal` 文件：`JobRunner` / `JobWakeTask` / `JobScheduler` / `JobEvents`，新增第 5 处属行为变更）；`aifei` 包引用其它 `cn.aifei.*` 仅限 `JobPlugin` 与 `AifeiJobContainer`；禁 `System.err` / `System.out`。
- **公共面收敛**：公共 API 零第三方类型、零框架类型；根包公共类型固定 7 个（`JobKit` / `JobEvent` / `JobListener` / `JobException` / `Cron` / `FixedRate` / `FixedDelay`）；`JobKit` 只有 `state()` / `names()` 两个只读方法；`JobException` 唯一构造点是 `internal.JobErrors`，业务方只 `catch` 不 `new`；`internal` / `local` / `aifei` 为非承诺 API；公共面不得出现内部行话。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

- ① 第三方 import 只在 `local` 且必须是 `org.quartz.*`（`org.quartz.*` 只在 `local`）。
- ② `cn.aifei.*`（除本模块）只在 `aifei`；唯一例外 `cn.aifei.log.*` 任意包可用。
- ③ 全模块禁 `import org.slf4j.`；④ 全模块禁 `import java.sql.`。
- ⑤ 根包顶层公共 `.java` 精确 7 个且文件名集合精确相等（`JobEvent.Phase` 为嵌套类型）。
- ⑥ 接入包 `cn/hg/aifei/job/aifei/` 存在且含 `JobPlugin.java`。
- 新增包引入新第三方类型须先更新 `docs/design.md` §10 门禁表再改断言；必须在 `aifei-job/` 根目录执行。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 任务名生成（`类全名#方法名`） | `internal.JobNames#of` |
| cron 校验与下次触发计算 | `local.QuartzCronCalculator`（`internal.CronCalculator` 契约） |
| 下次触发延迟（三触发方式唯一分叉点） | `internal.JobSchedule#nextDelay` |
| fixedRate 超时跳过判定与跳过事件时间 | `internal.JobSchedule#overduePlanTime` |
| 拒绝记账与节拍基准重置 | `internal.JobWakeTask#run` 的 `catch` 块 |
| 状态记录顺序与终态记账 | `internal.JobRunner` + `internal.JobStore#record` |
| `JobEvent` 不可变装配点 | `JobEvent#of` |
| 监听器解析（缺失即无、多例即失败） | `internal.JobInstances#optionalSingle` |
| 监听器分发与回调异常捕获 | `internal.JobEvents#dispatch` |
| 容器单例语义映射（与 `AopFactory#doGet` 一致） | `aifei.AifeiJobContainer#isSingleton` |
| 配置键 / 默认值 / 解析校验 | `internal.JobConfig` |
| 任务名判重 | `internal.JobStore` 构造期 |
| 续排投递 | `internal.JobScheduler#reschedule` |
| 观测面安装 / 清除 | 安装 `internal.JobStore#install`；清除 `internal.JobScheduler#stop` |

## 行为契约红线

- **调度模型**：唤醒层 `ScheduledThreadPoolExecutor` 固定 1 线程（只提交）；执行层 `ThreadPoolExecutor`（`job.pool.size` + `job.pool.queue` 有界队列）。禁 >1 唤醒线程、禁 `CallerRunsPolicy`、禁静默丢弃 handler、禁阻塞 `put`。
- **同任务恒串行**；不提供重叠开关。续排只有两处：执行结束点（`JobRunner` 的 `finally`）与提交被拒点（`JobWakeTask` 的 `catch`）。
- **被拒重排入参**：`isFirst = false`，`lastStart` 与 `lastEnd` 同置同一个 `now`（一次取时刻）。
- **`SKIPPED` 事件时间**：提交被拒 = 原计划触发时刻；fixedRate 超时 = `lastStart + period`；停机剩余 = 原计划触发时刻；一律不晚于新基准 `now`。
- **停机顺序**：`stopping` → 唤醒层 `setExecuteExistingDelayedTasksAfterShutdownPolicy(false)` + `shutdown()` → 执行层 `shutdown()` → `awaitTermination(job.shutdown.timeoutMillis)` → 超时 `shutdownNow()` 记 `SKIPPED` → 唤醒层 `shutdownNow()`。执行层队列已到点未执行的记 `SKIPPED`；唤醒层未到点的直接丢弃不记账。
- **异常隔离**：任务体异常（含 `Error`）就地捕获，`finally` 续排不断链；`InvocationTargetException` 解包为 `error`。
- **监听器**：可选单例、`start()` 取一次；同步回调在产生事件线程；终态先记账再回调；`STARTED` 在 `lastStart` 采样之前发出。
- **`JobKit` 未启动 / 已停机**：`state()` / `names()` 返回空集合且不抛（`docs/design.md` §3.4 的唯一让步）。
- **启动期只抛 `JobException`**（`JobPlugin` 构造期 `prop == null` 抛 `IllegalArgumentException` 为例外）；运行期不抛；配置解析全部在 `JobPlugin.start()`，失败即回滚不留半装配。
- **方法发现**：只扫类自身声明方法（跳过 synthetic / bridge），须 `public` 实例、非 `static`、返回 `void`、参数 `()` 或 `(JobEvent)`；候选类发现只用框架 `cn.aifei.scanner.Scanner`（仅 `aifei` 包）。

## 验证

**命令在 `aifei-job/` 根目录执行**：`mvn clean verify`（单用例 `mvn test -Dtest=类名#方法名`）；`mvn dependency:tree -Dverbose`（核对允许清单）。测试不依赖真实时钟、禁秒级 `Thread.sleep`（`CountDownLatch` + ≤5s 超时）；`@BeforeClass` 调 `TestLogs.install()`。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 公共面精确 7 类型；不得新增公共类型、方法、配置键或 SPI；v1 不留桩代码、`TODO`、预留参数与集群配置。
- 单飞自续排、拒绝重排与停机收敛语义不得被配置放宽或改写；并发结构改动须先更新设计决策。
- Quartz 仅用于 `CronExpression`；事件、异常、配置解析、任务命名保持唯一定义点；不新增管理 API 或额外线程池。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
