# aifei-job 测试文档

> 版本：1.0.0 ｜ 关联：`docs/design.md`（设计依据）、`README.md`（使用说明）

本文说明测试结构、用例矩阵、表达式用例清单与 demo 验收口径。

## 1. 运行方式

命令一律在模块根 `aifei-job/` 执行（门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                              # 必须 0 failure / 0 error
mvn test -Dtest=CronExpressionCasesTest       # 单类
mvn test -Dtest=JobScheduleTest#nextDelayOfFixedRateIsBasedOnLastStart   # 单方法
```

默认可执行测试**零外部依赖**：无中间件、无数据库、无网络、**无真实时钟等待**。测试依赖只有 JUnit 4.13.2（`test` 范围）。

## 2. 测试结构

| 测试类 | 类型 | 覆盖 | 对应验收项 |
| --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 架构门禁（**6 例**） | 包边界、公共面 3 类型、`local` 包唯一 Quartz 触点、`cn.aifei.log.*` 例外、接入包存在（设计 §10） | A02 |
| `CronExpressionCasesTest` | 单元（纯计算） | 表达式用例 **≥20**：合法（含月末 / 闰年 / 跨年 / `?` `L` `W` `#`）与非法（越界 / 段数不足 / 非法字符） | A03 |
| `JobConfigTest` | 单元 | 3 个配置键：缺必填、空项、默认值、越界、非整数；消息含键名与原值 | A11 |
| `JobTriggerTest` | 单元 | `@Job` 属性三选一与越界：全不选、空白 cron 视为未设置、多选、`cron` 与 `initialDelay` 冲突、负数、越界优先于多选、合法单属性；工厂的越界消息含属性名与原值 | A11 |
| `JobScannerTest` | 单元 | 任务名格式（硬编码 `类全名#方法名`）、重载同名与继承取声明类、方法签名校验（`static` / 有返回值 / 有参数 / 非 `public`）、属性未设置与越界、重复扫描判重、扫不到任务、cron 非法定位 | A10 / A11 / A12 |
| `JobScheduleTest` | 单元（纯函数） | `nextDelay` 三触发方式唯一分叉、`isFirst` 为真返回 `initialDelay` / 为假完全忽略、`overduePlanTime` 超时判定与事件时间 | A06 / A16（纯计算部分） |
| `JobEventTest` | 单元 | 不可变形态、`of` 唯一工厂、`triggerTime` 为 `long`、`Phase` 取值、`error` 仅 `FAILED` 非空、每次 `of` 都是新实例 | A13 |
| `JobRegistryTest` | 单元 | 任务清单按任务名排序、不可修改、空表合法、重复任务名判重（消息含任务名） | A10 / A12 |
| `JobInstancesTest` | 单元（容器替身） | 取不到 → 任务实例失败 / 监听器为 `null`；多例 → 两者均失败（消息区分）；单例 → 正常 | A10 / A15 |
| `JobEventsTest` | 单元 | 无监听器时 `dispatch` 静默；回调抛异常被隔离（不外抛、不改变事件）；同步执行在调用线程 | A13 / A14 |
| `JobRunnerSemanticsTest` | 语义 | 「注册 → 触发 → 执行」闭环、同任务不重叠、异常隔离（含 `Error` 原样解包并续排不断链）、固定延迟闭环 | A04 / A05 |
| `FixedRateSkipTest` | 语义 | fixedRate 任务耗时超过间隔：分发 `SKIPPED`（事件时间 = `lastStart + fixedRate`）、立即重排、已过触发点不补跑 | A05 |
| `InitialDelayTest` | 语义 | `initialDelay` 只作用于首次（首次不早于该延迟、第二次起间隔回到 `fixedRate`）；首次即被拒与后续周期同口径 | A06 / A16 |
| `LongTaskDoesNotBlockWakeupTest` | 语义 | 长任务不阻塞唤醒层：一个任务阻塞时其余任务照常到点触发 | A07 |
| `RejectionRescheduleTest` | 语义 | 队列占满时：唤醒线程不阻塞、本轮分发 `SKIPPED`、不产生提交空转、队列腾空后该任务下一周期仍触发、`SKIPPED` 事件时间取原计划触发时刻 | A08 / A16 |
| `ShutdownTest` | 语义 | 优雅停机等待、超时后 `shutdownNow` 剩余任务分发 `SKIPPED`（事件时间 = 其 `plannedTime`）、在途任务续排被拒不外抛、`stop()` 幂等、负停机等待上限构造期拒绝 | A09 |
| `ListenerContractTest` | 语义 | `STARTED` 先于任务体、`STARTED` 先于 `lastStart` 采样（回调耗时不计入 fixedRate 超时、事件时间不晚于任务体开始）、`STARTED → 终态` 顺序、回调异常不影响事件送达与后续触发、回调跑在产生事件的线程上、双任务并发各自成对 | A14 / A15 |
| `StartupExceptionContractTest` | 单元 | 启动期异常契约汇总：配置 / 触发属性 / 签名 / 表达式 / 容器五类失败一律 `IllegalArgumentException`，消息含定位片段、底层异常留在 `getCause()` | A10 / A11 / A12 |
| `JobPluginTest` | 装配（真实 `AopKit` / `AopFactory`） | 构造期 `prop == null` 抛 `IllegalArgumentException`；`start()` / `stop()` 幂等且停机后可再次启动；启动失败不留半装配、补全配置后可重试；`AifeiJobContainer#isSingleton` 三分支（映射到实现类、实现类带 `@Singleton`、无注解回落默认） | A15 / A17 |

**测试替身（`src/test/java/cn/hg/aifei/job/support/`）**：

| 替身 | 用途 |
| --- | --- |
| `NoopLog` / `NoopLogFactory` | 从 `aifei-weixin` 的同名类**复制**（保留詹波原版权头，仅改 `package`）；由 `TestLogs` 装配进 `LogKit` |
| `TestLogs` | 测试期日志装配入口：`@BeforeClass` 调 `install()` 把框架日志工厂换成 `NoopLogFactory`（19 个测试类中 18 个经它装配；`ArchitectureBoundaryTest` 不涉框架类型、不调它） |
| `TestJobContainer` | `internal.JobContainer` 的测试实现：预置「类型 → 实例」与「类型 → 是否单例」，可构造「取不到」与「多例」两种情形 |
| `StubCronCalculator` | `internal.CronCalculator` 的替身：预置某个表达式被接受时的 `nextAfter` 返回值（使用方：`JobScannerTest`、`JobScheduleTest`、`StartupExceptionContractTest`） |
| `EventProbe` | 实现 `JobListener` 的探针：线程安全记录全部事件与**回调线程**，提供 `awaitPhase(taskName, phase, count, timeoutMillis)` / `events()` / `eventsOf(taskName)` / `phasesOf(taskName)` / `count(taskName, phase)` |
| `TestJobs` | 带 `@Job` 的测试任务类集合（可注入 `CountDownLatch`、可抛异常、可阻塞），供语义用例服用 |
| `PluginTask`（`support/plugin/`） | 装配用例的最小任务类：包内唯一任务方法且首次延迟一小时，使 `JobPlugin` 扫描该包时任务表精确只有一项、用例期间不触发 |

> **装配路径两条，用途不同**：① **语义用例直接构造** `internal.JobScheduler`（`JobRegistry` / `JobEvents` / `JobSchedule` / `JobConfig` / 停机等待上限手工装配）——不出线程池以外的装配噪声，可在毫秒级控制；② **装配用例走 `aifei.JobPlugin`**（`JobPluginTest`，真实 `AopKit` / `AopFactory` 容器）——验证容器解析、监听器解析与启动失败回滚语义。

## 3. 用例矩阵（与需求验收项对齐）

> 编号 `A01`–`A21` 与验收标准的 21 项逐项对应（顺序一致）；`N1` 为 v1.1 项，不建用例。

| 编号 | 验收项 | 覆盖测试 | 关键断言 |
| --- | --- | --- | --- |
| A01 | 模块内 `mvn clean verify` 通过 | — | `Tests run` 无 failure / error（计数见 §7） |
| A02 | `ArchitectureBoundaryTest` 全部断言 | `ArchitectureBoundaryTest` | 6 例全绿；根包公共类型**精确 3**（`Job` / `JobEvent` / `JobListener`）、`org.quartz.*` 只在 `local`、无 `java.sql.*`、无 `org.slf4j.*`、`cn.aifei.log.*` 例外生效 |
| A03 | 表达式用例 ≥20 条 | `CronExpressionCasesTest` | §4 清单共 **31 条**（合法 22 + 非法 9），期望值一律硬编码字面量 |
| A04 | 「注册 → 触发 → 执行」闭环 | `JobRunnerSemanticsTest` | `initialDelay = 0` + 短间隔 → `EventProbe` 在 5s 内收到 `STARTED` / `SUCCESS`，任务体副作用可见 |
| A05 | 语义用例：不重叠 / 超时跳过 / 不补跑 / 异常隔离 / 优雅停机 / 属性多选 / 非法表达式 | `JobRunnerSemanticsTest` + `ShutdownTest` + `FixedRateSkipTest` + `JobScannerTest` | 见 §5 构造方案 |
| A06 | `initialDelay` 只作用于首次 | `JobScheduleTest`（纯计算）+ `InitialDelayTest` | `isFirst=true` 返回 `initialDelay`；`isFirst=false` 时把 `initialDelay` 改成任意值结果**完全不变**；语义层首次不早于 `initialDelay`、第二次起间隔 ≈ `fixedRate` |
| A07 | 触发与执行分离 | `LongTaskDoesNotBlockWakeupTest` | `pool.size=2`：任务 A 阻塞期间任务 B 仍连续触发 |
| A08 | 执行池拒绝 | `RejectionRescheduleTest` | 唤醒线程不阻塞、`SKIPPED` 事件到达、队列腾空后下一周期仍触发、`SKIPPED` 事件时间取原计划触发时刻 |
| A09 | 停机用例 | `ShutdownTest` | 在途任务续排被拒时不外抛（`Thread.setDefaultUncaughtExceptionHandler` 收集器为空）、无未捕获堆栈、`stop()` 幂等 |
| A10 | 方法签名 / 多例 / 重复扫描 | `JobScannerTest` + `JobInstancesTest` + `JobRegistryTest` | 各情形抛 `IllegalArgumentException` 且消息含方法全名或任务名 |
| A11 | 启动期异常契约 | `JobConfigTest` + `JobTriggerTest` + `JobScannerTest` + `StartupExceptionContractTest` | 全部为 `IllegalArgumentException`（模块无自定义异常类型），消息含定位信息，底层异常在 `getCause()` |
| A12 | 任务名契约 | `JobScannerTest` + `StartupExceptionContractTest` | `JobEvent#taskName()` 与全部错误消息一律 `类全名#方法名`，格式唯一定义点为 `JobScanner#taskNameOf` |
| A13 | 不可变与监听器基础 | `JobEventTest` + `JobEventsTest` | `JobEvent` 不可变形态、每次 `of` 返回新实例；同步执行于产生事件的线程；回调抛异常不影响调度 |
| A14 | 监听器耗时与异常隔离 | `ListenerContractTest` | `STARTED` 先于任务体；事件时间 ≤ `lastStart`；耗时不计入 fixedRate 判定（纯计算）；终态回调抛异常后续排与事件送达不受影响 |
| A15 | 监听器注册 | `JobEventsTest` + `JobInstancesTest` + `StartupExceptionContractTest` + `JobPluginTest` + `ListenerContractTest` | 无监听器：`JobEventsTest#dispatchWithoutListenerIsQuiet`（`dispatch` 静默不抛）、`JobPluginTest#startAndStopAreIdempotent` 与 `#failedStartLeavesNothingAndCanRetry`（容器无 `JobListener` 时 `start()` 不抛）；监听器解析：`JobInstancesTest#optionalSingleReturnsNullWhenMissing` / `#optionalSingleReturnsNullWhenContainerFails`（取不到 → `null`）、`#optionalSinglePrototypeFails` 与 `StartupExceptionContractTest#prototypeListenerIsIllegalArgument`（多例 → `IllegalArgumentException`，消息含监听器类全名与 `singleton`）；事件送达：`ListenerContractTest`（探针直接注入 `JobEvents`）。**无自动化用例（源码核对）**：`start()` 只解析一次（`JobPlugin#start` 仅在未启动时执行、`stop()` 后再次 `start()` 重新取）、容器注册监听器经 `JobPlugin.start()` 的端到端送达 |
| A16 | 被拒重排入参 | `RejectionRescheduleTest` + `JobScheduleTest` + `InitialDelayTest` | `isFirst` 已置 `false`（不重复消费 `initialDelay`、连续被拒不累加）；`lastStart` / `lastEnd` 取自同一 `now`；`SKIPPED` 事件时间 = 原计划触发时刻 ≠ 重置基准 |
| A17 | 公共面零框架 / 零第三方类型 + 依赖树 | `ArchitectureBoundaryTest` + 人工核对 | 门禁①–⑥ 通过；`mvn dependency:tree` 与设计 §9.3 允许清单一致，无日志绑定；`aifei` 为 `provided` |
| A18 | 日志装配 | 全部测试 | 模块代码零 `org.slf4j.*`（门禁③）；用例 `@BeforeClass` 装配 Noop 工厂后无日志相关异常 |
| A19 | README 七处声明 | 人工核对 | 语义表 / v1 不支持多实例互斥 / 参数由业务自行获取 / 慢监听器拖慢全部触发 / 监听器可选且单例须自行注册 / 日志经 aifei `Log` / **消费方须自带 `aifei`** |
| A20 | 四份文档齐备且与实现一致 | 人工核对 | `design.md` / `testing.md` / `README.md` / `AGENTS.md` |
| A21 | demo 静态原型 + 完整 Demo | demo 工程（§6） | 观测点 5 项逐项验收；完整 demo 端口 `18110` 可启动 |
| N1 | v1.1 集群互斥（**不验收**） | — | 无用例、无桩代码 |

## 4. 表达式用例清单（`CronExpressionCasesTest`，共 31 条）

**时间字面量约定**：用例统一用 `at("yyyy-MM-dd HH:mm:ss")` 把字面量转为 epoch 毫秒——`SimpleDateFormat` + **固定默认时区**（`@BeforeClass` 设 `TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))`，`@AfterClass` 还原原值）。

**硬性纪律**：期望值**一律以硬编码时刻字面量书写**；用例内**不得**用被测实现（`QuartzCronCalculator` 或任何 `CronExpression` 调用）推导期望值，否则断言恒真、锁不住语义。

### 4.1 合法表达式（22 条）

| # | 表达式 | 参考时刻 | 期望下次触发 | 覆盖点 |
| --- | --- | --- | --- | --- |
| 1 | `0 0/5 * * * ?` | `2021-03-01 10:02:30` | `2021-03-01 10:05:00` | 步进分钟 |
| 2 | `0 0/5 * * * ?` | `2021-03-01 10:05:00` | `2021-03-01 10:10:00` | **严格晚于**参考时刻（命中点不返回自身） |
| 3 | `*/10 * * * * ?` | `2021-03-01 10:00:05` | `2021-03-01 10:00:10` | 秒级步进 |
| 4 | `0 0 12 * * ?` | `2021-03-01 11:59:59` | `2021-03-01 12:00:00` | 每日定点 |
| 5 | `0 0 12 * * ?` | `2021-03-01 12:00:00` | `2021-03-02 12:00:00` | 命中后取次日 |
| 6 | `0 0 12 * * ?` | `2021-12-31 13:00:00` | `2022-01-01 12:00:00` | **跨年** |
| 7 | `0 0 0 1 1 ? *` | `2021-06-01 00:00:00` | `2022-01-01 00:00:00` | 每年定点 |
| 8 | `0 30 4 ? * SUN` | `2021-03-01 00:00:00` | `2021-03-07 04:30:00` | 周字段（`SUN`） |
| 9 | `0 0/30 9-17 ? * MON-FRI` | `2021-03-06 10:00:00` | `2021-03-08 09:00:00` | 区间 + 工作日（周六跳至周一） |
| 10 | `0 0 0 L * ?` | `2021-02-01 00:00:00` | `2021-02-28 00:00:00` | **月末 `L`**（非闰 2 月） |
| 11 | `0 0 0 L * ?` | `2021-02-28 00:00:00` | `2021-03-31 00:00:00` | `L` 跨月 |
| 12 | `0 0 0 L * ?` | `2020-02-01 00:00:00` | `2020-02-29 00:00:00` | **闰年 2 月末** |
| 13 | `0 0 0 29 2 ? *` | `2021-03-01 00:00:00` | `2024-02-29 00:00:00` | **闰日跨年**（2024） |
| 14 | `0 0 0 29 2 ? *` | `2024-02-29 00:00:00` | `2028-02-29 00:00:00` | 闰日下一闰年（2028） |
| 15 | `0 15 10 ? * 6L` | `2021-03-01 00:00:00` | `2021-03-26 10:15:00` | **`L` 于周字段**（当月最后一个周五） |
| 16 | `0 15 10 ? * 6L` | `2021-03-26 10:15:00` | `2021-04-30 10:15:00` | 最后一个周五跨月 |
| 17 | `0 0 12 15W * ?` | `2021-08-01 00:00:00` | `2021-08-16 12:00:00` | **`W`**：15 日为周日 → 顺延到周一 16 日 |
| 18 | `0 0 12 15W * ?` | `2021-05-01 00:00:00` | `2021-05-14 12:00:00` | **`W`**：15 日为周六 → 提前到周五 14 日 |
| 19 | `0 0 12 ? * 6#3` | `2021-03-01 00:00:00` | `2021-03-19 12:00:00` | **`#`**：当月第 3 个周五 |
| 20 | `0 0 12 ? * 2#1` | `2021-03-01 00:00:00` | `2021-03-01 12:00:00` | **`#`**：当月第 1 个周一（当日即命中） |
| 21 | `0 0 0 1,15 * ?` | `2021-03-10 00:00:00` | `2021-03-15 00:00:00` | 列表字段 |
| 22 | `0 0 0 1 6 ? 2030` | `2021-03-01 00:00:00` | `2030-06-01 00:00:00` | **第 7 段年** |

> 第 2、5、11、14、16、20 行是「命中点 / 边界」用例（参考时刻正好落在触发点上，必须返回**严格更晚**的下一次）。

### 4.2 非法表达式（9 条）

| # | 表达式 | 非法原因 | 期望 |
| --- | --- | --- | --- |
| 1 | `0 70 * * * ?` | 分钟越界（0–59） | `IllegalArgumentException`，消息含表达式原文，`getCause()` 为底层解析异常 |
| 2 | `0 0 25 * * ?` | 小时越界（0–23） | 同上 |
| 3 | `0 0 12 32 * ?` | 日越界（1–31） | 同上 |
| 4 | `0 0 12 * 13 ?` | 月越界（1–12） | 同上 |
| 5 | `0 0 12 ? * 8` | 周越界（1–7） | 同上 |
| 6 | `0 0 12 * *` | **5 段写法**（本模块不做 5 段兼容） | 同上 |
| 7 | `0 0 12 ? * 6#6` | `#` 值越界（1–5） | 同上 |
| 8 | `0 0 12 * * $` | 不支持的字符 | 同上 |
| 9 | 空串 `""` | 空值 | 同上 |

> 非法用例 9 条（上表 #6 的 5 段写法是需求点名项，必须保留）。

**合计 22 + 9 = 31 条表达式用例**，满足「≥20」并覆盖 `?` / `L` / `W` / `#` 全部特殊字符语义与月末 / 闰年 / 跨年。

## 5. 语义用例构造方案

### 5.1 队列占满（拒绝路径，A08 / A16）

构造：`job.pool.size = 1` + `job.pool.queue = 1` + 阻塞任务。

```
TaskA（@Job(fixedRate = 20)，任务体 await(holdLatch)）  → 占住唯一工作线程
TaskB（@Job(fixedRate = 20)，任务体立即返回）           → 占住容量为 1 的队列
TaskC（@Job(fixedRate = 20)，任务体立即返回）           → 提交必被拒
```

断言顺序：

1. `probe.awaitPhase(C, SKIPPED, 1, 5s)` 成功 → 拒绝确实发生且**已分发事件**；
2. 断言 `TaskC` 的 `SKIPPED` 事件时间 = 原计划触发时刻（`plannedTime ≤ SKIPPED.triggerTime` 且 `SKIPPED.triggerTime < 事件观测时刻`）——证明事件时间不是「重置基准的 now」；
3. 断言唤醒线程未被阻塞：`TaskA` 仍阻塞期间，`TaskC` 的 `SKIPPED` 计数持续增长（`probe.awaitPhase(C.name(), Phase.SKIPPED, 3, 5s)`）——唤醒层在 1 个线程内连续按节拍投递；同时断言 `TaskC` 未出现任何 `STARTED` 且 `runs() == 0`，全部 `SKIPPED` 的回调线程是唤醒层同一线程、且不同于 `TaskA` 任务体所在的执行层线程；
4. `holdLatch.countDown()` 释放 `TaskA` → `probe.awaitPhase(C.name(), Phase.SUCCESS, 1, 5s)` 成功（且 `runs() >= 1`）→ **队列腾空后被拒任务下一周期恢复触发**（证明唤醒层已就地重排、未永久停摆）；
5. 拒绝信号以 `RejectedExecutionException` 到达唤醒层：拒绝策略固定为 `AbortPolicy`（不静默丢弃、不阻塞提交方），模块内**只有** `JobWakeTask#run` 一处 `catch RejectedExecutionException`，故「每次拒绝恰好产生 1 条 `SKIPPED`」即证明该异常确实沿提交路径回到唤醒层；本类与 `RejectionRescheduleTest` 共同锁定该点，不存在自定义 `RejectedExecutionHandler` 分发点。

### 5.2 被拒重排的入参（A16）

分两层验证：

- **纯计算层**（`JobScheduleTest`）：`nextDelay(task, now, now, now, false)` 对 fixedRate 返回 `fixedRate`、对 fixedDelay 返回 `fixedDelay`；同一 `task` 把 `initialDelay` 改成任意值，`isFirst=false` 的结果**完全不变**（证明「为假完全不读该值」）；`isFirst=true` 返回 `initialDelay`。
- **语义层**（`InitialDelayTest` / `RejectionRescheduleTest`）：`TaskC` 的首次触发即被拒（`initialDelay` 取大值、间隔取小值）。若 `isFirst` 未置 `false`，下次唤醒将再次等待 `initialDelay` 且累加；断言「连续被拒在 5s 宽松超时内到齐、相邻拒绝间隔远小于 `initialDelay`」即证明未重复消费 `initialDelay`。

### 5.3 长任务不阻塞唤醒层（A07）

`pool.size = 2`；`TaskA` 立即阻塞（`await(holdLatch)`）；`TaskB` 短间隔且立即返回。断言 `TaskB` 在 `TaskA` 仍阻塞期间 `STARTED` 计数 ≥ 3——若唤醒层被 `TaskA` 拖住（如 `CallerRunsPolicy`），`TaskB` 不可能触发。

### 5.4 fixedRate 超时跳过（A05）

任务体耗时远大于间隔：`fixedRate = 20ms`，任务体 `slow(400ms)`。断言：

1. 收到 `SKIPPED`，其 `triggerTime == lastStart + fixedRate`（事件时间口径），且不晚于终态事件时间（无倒挂）；
2. `SUCCESS` 与 `SKIPPED` 的到达顺序为 `SUCCESS` → `SKIPPED`（事件流顺序即契约）；
3. 之后不出现「补跑」：相邻 `SKIPPED` 事件时间相隔任务体耗时，`STARTED` 计数不因过期计划点而额外增加。

### 5.5 错过不补跑 / 异常隔离（A05）

- 不补跑：`initialDelay` 较大的任务在 `stop()` 前未到点 → 重新 `start()` 后**不出现**该任务的任何事件（`JobRegistry` 只保留任务清单，从未执行过即无事件）。
- 异常隔离：`BadTask`（必抛 `RuntimeException`）+ `GoodTask`（正常）同批装配；断言 `BadTask` 收到 `FAILED`（`error()` 非空）后 `GoodTask` 的 `STARTED` 计数继续增长，且 `BadTask` 自身后续周期**继续触发**（不重试、不断链）。

### 5.6 同任务不重叠（A05）

任务体计数 `AtomicInteger running` 并在体内 `await(holdLatch)`；断言任意时刻 `running.get() <= 1`（在体内断言 + 结束后断言峰值 1）。结构依据：同一任务只有一个待触发实例。

### 5.7 停机收敛（A09）

- **等待在途**：任务体阻塞在 latch 上（非秒级 sleep），`stop()` 期间 `awaitTermination` 覆盖该在途任务 → `stop()` 正常返回、`SUCCESS` 已到达、无 `SKIPPED`。
- **超时中断**：任务体长期阻塞（`await(releaseLatch)`，由 `@After` 释放避免泄漏），向 `JobScheduler` 构造传短等待上限（50ms）→ 超时后 `shutdownNow()`；断言：① 队列中未执行任务分发 `SKIPPED`（事件时间 = 其 `plannedTime`）；② 在途任务因中断响应而结束；③ 在途任务 `finally` 的续排被拒 → **无未捕获异常**（`Thread.setDefaultUncaughtExceptionHandler` 收集器为空，`@Before` 安装 / `@After` 还原并断言为空）。
- **幂等**：连续调用 `stop()` 两次不抛、不重复分发事件、不改变事件总数。

### 5.8 监听器相关（A13 / A14 / A15）

- **同步线程**：`EventProbe` 记录回调线程，断言回调线程不是测试主线程，且同任务 `STARTED` 与终态在同一执行层线程上串行到达（比对 `Thread` 引用，**不依赖线程名**）。
- **`STARTED` 先于任务体**：监听器 `STARTED` 分支阻塞在 latch 上 → 稳定等待期间任务体 `runs()` 为 0，释放后任务体跑完。
- **事件时间 ≤ `lastStart`**：监听器 `STARTED` 记录 `triggerTime`；任务体记录 `firstSeen = System.currentTimeMillis()`；断言 `triggerTime <= firstSeen`（同 JVM 内同一毫秒或更早）。
- **耗时不计入 fixedRate**：纯计算断言（`JobScheduleTest`）：`nextDelay` 只依赖 `lastStart` / `lastEnd` / `now` / `isFirst`，不存在监听器耗时入参。
- **可选与多例**：无监听器时 `dispatch` 静默由 `JobEventsTest#dispatchWithoutListenerIsQuiet` 覆盖；容器未注册 `JobListener` 时 `JobPlugin.start()` 不抛由 `JobPluginTest#startAndStopAreIdempotent` 与 `#failedStartLeavesNothingAndCanRetry` 覆盖；多例监听器在解析层由 `JobInstancesTest#optionalSinglePrototypeFails` 与 `StartupExceptionContractTest#prototypeListenerIsIllegalArgument` 锁定（抛 `IllegalArgumentException`，消息含监听器类全名与 `singleton`）；事件送达由 `ListenerContractTest` 用探针直接注入 `JobEvents` 覆盖。「`start()` 只解析一次」与「容器注册监听器经 `JobPlugin.start()` 端到端送达」**无自动化用例**，属源码核对项。
- **并发不冲突**：两个任务同时触发，`EventProbe` 用线程安全容器收集，断言两任务的 `STARTED → 终态` 各自成对且顺序正确。

### 5.9 启动期异常（A10 / A11 / A12）

统一断言模板：

```java
try {
    plugin.start();   // 或 new JobScanner(...).scan(...) / JobConfig.parse(...)
    fail("应抛 IllegalArgumentException");
} catch (IllegalArgumentException e) {
    assertTrue(e.getMessage().contains("com.acme.BadJob#badMethod"));   // 定位信息
    assertTrue(e.getMessage().contains("0 70 * * * ?"));                // 表达式原文（cron 场景）
    assertNotNull(e.getCause());                                        // 底层异常
}
```

覆盖矩阵：缺失 `job.scan.packages`、含空项、`pool.size` / `pool.queue` 越界与非整数、扫不到任务、`static` 方法、有返回值方法、有参数方法、属性全未设置、属性多选、`cron` 与 `initialDelay` 冲突、属性负数、重复扫描（`cn.foo` 与 `cn.foo.bar` 同时声明）、任务实例取不到、任务实例多例、监听器多例。

## 6. demo 观测点清单与验收（A21）

> 本节是 demo 的验收依据与联调清单。端口 `18110`、端点契约、5 个观测点见 `docs/design.md` §11。

### 6.1 观测点 5 项（逐项验收）

| # | 观测点 | 验收判据 |
| --- | --- | --- |
| 1 | **任务列表** | 列出全部已注册任务（`类全名#方法名`）、触发方式、最近触发时间、阶段；执行中的任务显示「执行中」而非从列表消失 |
| 2 | **到点触发** | 触发瞬间该行高亮（事件流 `STARTED` 驱动），并显示距下次触发的倒计时 |
| 3 | **跳过 `SKIPPED`** | `SKIPPED` 与 `SUCCESS` 视觉可区分；行内可见其事件时间（原计划触发时刻）与当前时间的差 |
| 4 | **异常隔离** | 一个任务 `FAILED`（红色 + 异常摘要）时，其他任务的触发点**照常推进**（不集体停摆） |
| 5 | **停机收敛** | 停机过程中可见「等待中（在途任务数）」与「已中断（`shutdownNow` 后 `SKIPPED` 计数）」 |

> 观测点 1 的「任务清单 / 最近阶段」由 demo 端按自身配置自算并在自己的 `JobListener` 内缓存——模块不提供公共观测面。

### 6.2 原型验收清单（静态页面，假数据）

- [ ] 单页 HTML，无构建工具、无 npm；可直接双击打开或由静态服务器打开；
- [ ] 5 个观测点在**假数据**下均可演示（含「执行中」状态与 `SKIPPED` 行）；
- [ ] 页面不出现模块不提供的字段（**无** `nextFireTime` 来自公共面、**无** `period` / `cron` 来自 `JobEvent`）——「触发方式」与「下次触发时间」由 demo 端自算；
- [ ] 术语与 `docs/design.md` §2 一致（任务 / 触发方式 / 阶段 / 终态 / 跳过）；

### 6.3 完整 demo 验收清单

> 实测回填：**2026-12-28 复核**（Windows；`start-demo.bat` 实跑启动、`stop-demo.bat` 实跑停止，端口 18110 释放后无 `DemoApp` java 进程残留）。

- [x] `start-demo.bat` / `stop-demo.bat` 可用（Linux / macOS 为 `.sh`，参数与 `.bat` 逐项等价），HTTP 端口 **18110**；
- [x] 端点全部 GET、`/job/demo/...` 命名空间、HTTP 恒 200、语义由业务 `code` 承载（`/job/demo/names` 与 `/job/demo/state` 已删除，请求返回 `code=10004`「资源不存在」）；
- [x] 覆盖 cron / fixedRate / fixedDelay / 异常任务 / 长任务（超时跳过）/ 停机任务六类演示任务（`/job/demo/tasks` 返回 6 条，`trigger` 为 `@Job(...)` 文案，`lastPhase` / `running` 取事件流）；
- [x] 停机收敛可在页面上演示（只读三步与在途 / 跳过统计；`/job/demo/shutdown` 无 `timeoutMillis` 字段，第二步文案为「最多等待 10 秒（模块固定常量）」）；
- [ ] 页面无 JS 报错、轮询失败可见降级、保留上次成功数据（只核对页面模板 / 脚本字段与端点返回一致，未做无头浏览器实测）。

## 7. 计数与状态

| 项 | 状态 |
| --- | --- |
| `mvn clean verify` 的 `Tests run / Failures / Errors` | **176 / 0 / 0**（`Skipped: 0`，详见 §9.1） |
| 表达式用例条数 | 实测 **30 个用例方法**（`CronExpressionCasesTest`，覆盖 §4 的 31 条断言口径：22 合法 + 9 非法），满足「≥20」 |
| 门禁用例条数 | **6**（`ArchitectureBoundaryTest`，全绿） |
| 测试类数 | **19** 个 |

## 8. 新增约定

- 新增或改变**公共行为**时，先在 `docs/design.md` 明确契约，再补测试；已修复的缺陷固化为回归测试。
- **测试不引入任何日志绑定**；日志路径一律经 `support/NoopLogFactory` 装配。
- 语义用例的等待**只允许** `CountDownLatch` + 宽松超时（≤ 5s）；**禁止** `Thread.sleep`（含 100ms 级）、禁止断言精确毫秒时序。
- 用例须独立、幂等：每例自建 `JobScheduler` / `JobPlugin`，`@After` 释放 latch、`stop()` 调度器、还原默认时区与未捕获异常处理器。
- 表达式期望值**必须**是硬编码字面量；需要新用例时按 §4 表格追加一行，**不得**用被测实现生成期望值。
- 任务名期望值**不得经被测的 `JobScanner#taskNameOf` 推导**：格式用例写硬编码字面量（含嵌套类名里的 `$`），错误消息定位用例用 `type.getName() + "#" + methodName` 反射拼接（`JobScannerTest#taskName`、`StartupExceptionContractTest#name`），二者都不经 `taskNameOf`，避免循环验证。

## 9. 实测结果

> 环境：Windows（win32）+ Maven 3.6+ + JDK 8 编译目标。全部命令在模块根目录执行。

### 9.1 库本体全量回归

```bash
cd aifei-job && mvn -B clean verify      # Tests run: 176, Failures: 0, Errors: 0, Skipped: 0 → BUILD SUCCESS
cd aifei-job && mvn -B -DskipTests install   # BUILD SUCCESS（装入本地仓库，供 demo 消费）
```

逐类实测计数（Surefire 输出，共 **19** 个测试类）：

| 测试类 | 用例数 | 测试类 | 用例数 |
| --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 6 | `JobRunnerSemanticsTest` | 6 |
| `CronExpressionCasesTest` | 30 | `JobScannerTest` | 14 |
| `FixedRateSkipTest` | 2 | `JobScheduleTest` | 18 |
| `InitialDelayTest` | 2 | `JobTriggerTest` | 18 |
| `JobConfigTest` | 12 | `ListenerContractTest` | 6 |
| `JobEventsTest` | 10 | `LongTaskDoesNotBlockWakeupTest` | 1 |
| `JobEventTest` | 11 | `RejectionRescheduleTest` | 2 |
| `JobInstancesTest` | 8 | `ShutdownTest` | 5 |
| `JobPluginTest` | 6 | `StartupExceptionContractTest` | 13 |
| `JobRegistryTest` | 6 | **合计** | **176** |

### 9.6 门禁与契约抽查（未改动用例，仅复核）

| # | 项 | 结论 | 实测 |
| --- | --- | --- | --- |
| 1 | `ArchitectureBoundaryTest` 6 条断言 | PASS | `Tests run: 6, Failures: 0` |
| 2 | 根包顶层公共类型 = 3 | PASS | `src/main/java/cn/hg/aifei/job/*.java` 恰 3：`Job` / `JobEvent` / `JobListener` |
| 3 | `org.quartz.*` 仅在 `local/QuartzCronCalculator.java` | PASS | `src/main` 全量 grep 命中仅在该文件 |
| 4 | `org.slf4j.*` 零引用 | PASS | `src/main/java` 命中数 **0** |
| 5 | `java.sql.*` 零引用 | PASS | `src/main/java` 命中数 **0** |
| 6 | `aifei` 为 `provided` | PASS | `dependency:tree` → `cn.aifei:aifei:jar:1.1.2:provided`；`pom.xml` 显式 `<scope>provided</scope>` |
| 7 | 无日志绑定 | PASS | `dependency:tree -Dscope=runtime` 仅 `quartz:2.3.2` + `slf4j-api:1.7.30`（均 compile），无 `log4j` / `logback` / `jcl-over-slf4j` 等绑定 |
| 8 | 无分层污染 | PASS | 模块包结构仅 `cn.hg.aifei.job`（3 类型）/ `.aifei`（`JobPlugin`）/ `.internal` / `.local`；无 controller / repository / mapper / dto / render 包 |
| 9 | Java 8 兼容 | PASS | 主 JAR `.class` 头 `CAFEBABE` + `major=52`；pom `maven.compiler.source/target=1.8` |
| 10 | 无观测面与任务状态存储 | PASS | 公共面无查询类 API；`internal` 无静态安装槽、无终态容器（旧观测门面、任务表与模块异常类型的符号命中 0） |
| 11 | 事务用法 | PASS | 库本体无 `commit()` / `@Transactional` / `Db.` 查询 |
| 12 | 能力边界 | PASS | 库本体只依赖框架 `Plugin` / `Aop` / `Prop` / `Scanner` / `Log`（`aifei` 包）与 `CronExpression`（`local` 包）；对 `cn.hg.aifei.job.internal` 的对外暴露仅为 `JobEvent#of` 与非承诺 API |
