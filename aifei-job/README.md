# aifei-job

给 aifei 应用补齐**应用内定时任务**：业务只写一个方法 + 一个注解，调度、并发控制、异常隔离与停机收敛由模块统一负责。

## 目录

- [1. 定位与场景](#1-定位与场景)
- [2. 5 分钟快速开始](#2-5-分钟快速开始)
- [3. 常用用法](#3-常用用法)
- [4. 深入使用](#4-深入使用)
- [5. 高级使用](#5-高级使用)
- [6. 注意事项与技术难点](#6-注意事项与技术难点)
- [7. 参考](#7-参考)
- [极简设计](#极简设计)

## 1. 定位与场景

- 适合：应用内的周期任务（固定频率 / 固定延迟）与 cron 定点任务；需要统一配置与优雅停机的场景。
- 不适合：分布式调度（选主 / 分片 / 任务分发）、工作流与 DAG 编排、批处理框架、任务管理后台、动态脚本任务、任务传参（v1 均不做）。
- 坐标：`io.github.gollyhu:aifei-job:1.0.0-SNAPSHOT`（单 `jar`，**库模块**，不是应用工程）
- 包名：`cn.hg.aifei.job`｜技术基线：**Java 8**（语法与 API 双约束，主 JAR class major = 52）
- 调度内核：JDK `ScheduledThreadPoolExecutor` 上的**单飞自续排模型**：每个任务始终至多一个待触发实例，执行结束后重算下次延迟并重排，**不重叠、不堆叠、不补跑是结构属性**；cron 解析委托 Quartz `CronExpression`（唯一用途）
- 构建本模块需 Maven 3.6+（`maven-compiler-plugin` 3.15.0 的最低要求）
- 依赖要点：`aifei` 为 `provided`（**消费方须自带**），Quartz 与 slf4j-api 会传递（详见 [7.3](#73-依赖与日志)）

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-job</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 框架内核：本模块对它是 provided，不传递，必须由你的应用自带 -->
<dependency>
    <groupId>cn.aifei</groupId>
    <artifactId>aifei</artifactId>
    <version>1.1.2</version>
</dependency>
```

### 2.2 写配置

`app-config.txt` 里加（`job.scan.packages` 是**唯一必填键**）：

```properties
job.scan.packages = com.acme.job
```

### 2.3 装配插件

```java
public class AppConfig implements AifeiConfig<In, Out> {

    @Override
    public void config(Plugins plugins) {
        plugins.add(new JobPlugin(PropKit.use("app-config.txt")));
    }
}
```

构造函数只保存 `Prop` 引用：**不解析、不校验、不建线程池**；`job.*` 的解析与校验、扫描与装配全部在 `start()` 完成。

### 2.4 写任务

任务 = 一个容器内的**单例 Bean** + 一个被 `@Job` 标注的**无参方法**：

```java
@Service
public class CouponIssueJob {

    @Job(cron = "0 0/5 * * * ?")     // 6 段含秒（可选第 7 段年），Quartz 语义
    public void issue() {
        // 每 5 分钟发放一批待发券
    }
}
```

任务方法一律**无参**、`public`、非 `static`、返回 `void`。任务名自动生成为 `类全名#方法名`（如 `com.acme.job.CouponIssueJob#issue`），它是 `JobEvent#taskName()` 的取值，也是全部错误消息的定位口径。

### 2.5 确认跑通

实现一个 `JobListener`（见 [5.1](#51-监听器joblistener)）即可看到每次触发的事件流。模块**不提供公共观测面**、也**不保留任务最近终态**：需要任务状态请在监听器内自行缓存（见 [6.4](#64-模块不提供公共观测面)）。

## 3. 常用用法

### 3.1 `@Job` 与三个触发属性

三个触发属性**三选一**：

```java
@Service
public class InventorySyncJob {

    // fixedRate：以上次"开始"为基准；initialDelay 只影响首次
    @Job(fixedRate = 3000, initialDelay = 2000)
    public void poll() {
        // 每 3 秒执行一次，首次延后 2 秒
    }

    // fixedDelay：以上次"结束"为基准
    @Job(fixedDelay = 5000)
    public void flush() {
        // 上次执行结束 5 秒后再执行
    }
}
```

cron 写法见 [2.4](#24-写任务)。三个属性的语义：

| 属性 | 默认值 | 语义 | 首次触发基准 |
| --- | --- | --- | --- |
| `cron` | `""`（空白 = 未设置） | Quartz 表达式（6 段含秒，可选第 7 段年） | 表达式自身定义（**不可**与 `initialDelay > 0` 同时给出） |
| `fixedRate` | `0`（`0` = 未设置，`>= 1` 选中） | 以上次**开始**为基准的间隔，毫秒 | `initialDelay` |
| `fixedDelay` | `0`（`0` = 未设置，`>= 1` 选中） | 以上次**结束**为基准的延迟，毫秒 | `initialDelay` |
| `initialDelay` | `0` | 首次触发延迟，毫秒，`>= 0`，**只影响首次**；只对 `fixedRate` / `fixedDelay` 有意义 | — |

- 三个触发属性**三选一**：`cron` 非空白、`fixedRate >= 1`、`fixedDelay >= 1` **恰好一个**成立；一个都没设置或设置了多个都**启动失败**；`cron` 与 `initialDelay > 0` 同时给出同样**启动失败**。
- `0` 与空白字符串视为「未设置」；负数属越界、**启动失败**；时间单位一律**毫秒**。
- `@Job` 没有「任务名 / 分组 / 优先级 / 允许重叠 / 入参」属性。

### 3.2 触发与执行语义表

| 场景 | 约定 |
| --- | --- |
| **同一任务重叠** | **恒串行**：同一任务任何时刻至多一个待触发实例，不重叠、不堆叠、不排队；**没有**「允许重叠」开关 |
| **错过不补跑** | 停机期间未触发的计划点**一律跳过，不做补偿执行**；重启后也不补 |
| fixedRate 执行结束时下一个计划点已过 | 分发一条 `SKIPPED`（事件时间取原计划触发时刻 `lastStart + fixedRate`，不是当前时刻），以当前时刻为新基准立即重排，已过触发点**不补跑** |
| 执行池队列满（提交被拒） | 唤醒层捕获 `RejectedExecutionException` → 分发 `SKIPPED` → 重置该任务节拍基准为当前时刻 → **唤醒层就地重排**；唤醒线程全程不阻塞、异常不向调用方外抛 |
| 首次提交即被拒 | 与后续周期同口径，不另开分支（`isFirst` 置 `false`，不重复消费 `initialDelay`） |
| `initialDelay` 未到即停机 / 错过该点 | 不触发、不补跑、不分发任何事件 |
| 唤醒线程因 GC / 系统调度延迟取到已到期任务 | 照常提交（**延迟执行，不是补跑、不分发 `SKIPPED`**），`lastStart` 取实际开始时刻，节拍随之后移 |
| 任务耗时超过间隔 | 结束后按「上次开始 + 间隔」重算；已过时间点不补跑，按跳过规则分发事件 |
| **任务抛异常** | **就地隔离**：捕获并记录堆栈（含 `Error`），不影响其他任务与后续触发；本次触发不重试；续排不受影响 |
| 任务在队列等待 | 等待**不计入** `lastStart`（`lastStart` = 任务体实际开始执行的时刻） |
| 应用停机 | 停止新触发 → 等待在途任务至固定 10 秒上限 → 超时 `shutdownNow()`，未执行任务分发 `SKIPPED` 并留日志 |
| 未设置触发属性 / 多个触发属性 / 非法 cron | 配置错误，**启动即失败**（指出任务名与属性名 / 表达式原文） |

`SKIPPED` 三类事件的时间口径统一为「原计划触发时刻 / `lastStart + fixedRate`」，一律不晚于新基准，所以事件流里不会出现「跳过时间晚于下次触发时间」的倒挂。

### 3.3 任务方法签名约束

| 规则 | 违规结果 |
| --- | --- |
| 必须 `public` 实例方法、非 `static`、返回 `void` | 启动失败并指出任务名 |
| 方法必须**无参**（`()`） | 同上 |
| 同一方法只能标注一个 `@Job`，且触发属性三选一 | 启动失败（避免语义歧义） |
| 同一任务名只能出现一次 | 启动失败（多个扫描包存在包含关系时同一方法会被扫两次，**不静默去重**） |
| 任务所在类必须是容器内的**单例** Bean（`@Service` 等） | 取不到 → 启动失败；多例（prototype）→ 启动失败 |

- 任务实例一律**从 aifei 容器按类型取**（取出的是代理对象，事务与日志生效），不做反射 `new` 兜底。
- 只注册**被扫到类自身声明**的方法（继承 / 接口默认实现上的注解不会被注册）。

### 3.4 任务参数：由业务自行获取

**v1 不支持任务传参**：注解没有「任务入参」属性，`JobEvent` 也没有参数字段。任务的输入由业务**经自身注入的 Service / 配置获取**（示例见 [4.1](#41-每天凌晨生成日报cron-任务)）。`fixedRate` / `fixedDelay` / `initialDelay` 是**节拍属性**，不属于任务参数。

## 4. 深入使用

### 4.1 每天凌晨生成日报：cron 任务

业务问题：每天 02:00 生成前一天的日报，参数（哪一天、写哪个目录）从业务 Service 与配置取，不通过注解传。

```java
@Service
public class ReportJob {

    @Inject ReportService reportService;   // 参数从自己的 Service / 配置里拿

    @Job(cron = "0 0 2 * * ?")
    public void build() {
        reportService.buildDaily();
    }
}
```

会影响这段业务的语义：cron 只认 Quartz 6 段写法（[6.3](#63-cron-只认-quartz-6-段写法)）；任务抛异常就地隔离、本次不重试、续排不受影响（[3.2](#32-触发与执行语义表)）。

### 4.2 每 3 秒轮询外部状态：固定频率

业务问题：每 3 秒拉一次外部订单状态，首次启动后延后 2 秒再开始，任务耗时可能超过间隔。

```java
@Service
public class OrderSyncJob {

    @Inject OrderSyncService syncService;

    @Job(fixedRate = 3000, initialDelay = 2000)
    public void poll() {
        syncService.pullPending();
    }
}
```

会影响这段业务的语义：同一任务恒串行（不会出现两次并发执行）；任务耗时超过间隔时，结束后按「上次开始 + 间隔」重算，已过时间点不补跑、分发 `SKIPPED`；任务在队列等待的时间不计入 `lastStart`。

### 4.3 停机前把缓冲数据刷盘：固定延迟

业务问题：内存缓冲每 5 秒刷一次盘，应用停机时希望正在跑的那一次能跑完。

```java
@Service
public class FlushJob {

    @Inject BufferService bufferService;

    @Job(fixedDelay = 5000)
    public void flush() {
        bufferService.flush();          // 停机前的一次执行要能跑完
    }
}
```

会影响这段业务的语义：`fixedDelay` 以上次**结束**为基准，不会与上一次重叠；应用停机时模块等待在途任务至**固定 10 秒上限**，超时 `shutdownNow()` 并把未执行任务分发 `SKIPPED`；模块不保证强制终止，任务体必须自行响应中断（[6.2](#62-停机任务须自行响应中断)）。

## 5. 高级使用

### 5.1 监听器：JobListener

```java
@Service
public class AuditJobListener implements JobListener {

    @Override
    public void onEvent(JobEvent event) {
        // 必须快速返回：不要在这里做阻塞 IO、长计算或同步等待
    }
}
```

- 监听器可选且是单例：容器里没有 `JobListener` 实现时应用正常启动、任务照常触发，只是没有任何事件送达方（**不启动失败**）。多例（prototype）Bean → **启动失败**。
- **须自行注册进容器**（如 `@Service`）：本模块不会替你 `new`；**未注册则无任何事件**。`start()` 按类型从容器取**一次**并长期持有，启动后再往容器注册新实现**不会生效**。
- v1 **不支持多个监听器**：框架按类型注册，同类型重复注册会抛 `Singleton object already exists`，且没有 `@Order` / 按名通道。需要多路分发时，自行实现**一个** `JobListener` 做组合转发。
- 同步回调：`onEvent` 运行在**产生该事件的线程**上（执行层线程 / 唤醒层线程 / `stop()` 调用线程），没有异步派发、没有监听队列与监听线程池。因此必须：快速返回、无阻塞 IO 与长计算、线程安全（不同任务的事件可并发到达同一实例）、不依赖线程局部变量。
- 慢监听器会拖慢全部任务的到点触发：`STARTED` 回调在任务体之前同步执行，而唤醒层只有 1 个线程，一次缓慢回调会推迟所有任务的到点唤醒。模块**不做回调超时中断**，耗时完全由使用方承担。
- 回调异常被捕获并记录，**不影响**任务执行与续排。
- 顺序：同一任务的事件按 `STARTED → 终态` 串行到达。**事件流是唯一观测通道**：模块不保留最近终态、不提供公共观测面，需要任务状态请在监听器内自行缓存。

`JobEvent` 的字段：`taskName()`（`类全名#方法名`）、`triggerTime()`（`long`，epoch 毫秒）、`phase()`（`STARTED` / `SUCCESS` / `FAILED` / `SKIPPED`）、`error()`（仅 `FAILED` 非 `null`）。公共面**不提供**触发方式与「下次触发时间」，需要时请业务侧自行计算。

### 5.2 线程模型

线程模型**不可配置**，是语义的一部分：

- 唤醒层：`ScheduledThreadPoolExecutor`，**固定 1 线程**（`aifei-job-wake`），只做「提交到执行层」，微秒级返回，长任务不会拖慢其他任务的到点唤醒。
- 执行层：`ThreadPoolExecutor`，`job.pool.size` 线程（`aifei-job-worker-N`）+ `job.pool.queue` 有界队列，拒绝策略固定为「不执行 + 抛 `RejectedExecutionException`」（`AbortPolicy`）。
- 两层线程均为 **daemon**：插件未 `stop()` 时不拖住 JVM 退出。

## 6. 注意事项与技术难点

### 6.1 启动期失败一律 `IllegalArgumentException`

模块**没有自定义异常类型**，启动期失败一律抛 `IllegalArgumentException`（配置、注解、扫描与容器校验的失败消息由内部 `JobErrors` 统一生产）。

覆盖：`job.*` 缺失或越界、扫描包为空或扫不到任务、注解与方法签名非法、任务方法未设置或设置了多个触发属性、`cron` 与 `initialDelay` 冲突、cron 非法、`fixedRate` / `fixedDelay` / `initialDelay` 越界、任务实例取不到或为多例、同一任务名重复、监听器为多例。

- 消息**必含定位信息**（任务名 / 键名与原值 / 表达式原文），底层异常（如 Quartz `ParseException`）保留在 `getCause()`。
- 任一环节失败都会**回滚**：已启动的调度停止，**不留半装配状态**。
- `JobPlugin` 构造期 `prop == null` 同样抛 `IllegalArgumentException("prop can not be null")`（调用方编程错误，早于 `start()`）。
- 运行期不抛它：任务体异常、续排被拒、监听器回调异常一律就地捕获记录。
- 模块不提供观测面，也没有「未启动返回空集合」一类的例外语义。

### 6.2 停机：任务须自行响应中断

停机顺序固定：置停机标志 → 唤醒层停止新触发 → 执行层 `shutdown()`（已提交任务继续执行）→ 等待在途任务至**固定 10 秒上限** → 超时 `shutdownNow()` 并把未执行任务分发 `SKIPPED`。等待上限是模块常量，不提供配置键。

- 停机期间**未到点**的待触发实例直接丢弃、不分发事件（属「停机期间错过」，不补跑）。
- 模块不保证强制终止：超时后只能靠**中断**提示在途任务。任务体必须自行检查中断标志 / 响应 `InterruptedException` 并及时返回，否则该任务会一直跑下去（线程是 daemon，「进程退出即停」）。
- 执行层 `shutdown()` 之后**已提交任务继续执行**属预期行为。

### 6.3 cron 只认 Quartz 6 段写法

6 段含秒、可选第 7 段年；字段与特殊字符 `* , - / ? L W #` 全按 Quartz 语义。**不做 5 段兼容写法**（Quartz 不接受，写错即启动失败）。

### 6.4 模块不提供公共观测面

模块**不保留任务最近终态**，也**不提供** `state()` / `names()` 之类的查询入口；`JobEvent` 也没有 `period` / `cron` / `nextFireTime` 字段。观测只能通过 `JobListener` 事件流，需要「任务清单 / 最近阶段 / 下次触发时间」这类状态时，请在业务侧按自身配置自算，并在监听器内自行缓存（示例工程 `aifei-job-demo` 即如此）。

### 6.5 v1 不支持多实例互斥

**v1 不支持多实例互斥**：多实例部署时同一个任务在**每个实例上都会各跑一次**。因此**业务任务必须自行幂等**（按业务唯一键去重 / 用条件更新兜底），不要假设「同一时刻只有一台机器在跑」。

执行互斥计划在 v1.1 经 `aifei-lock` 增补（租约到期仍可能重复执行，幂等要求不变）；v1 不提供任何相关配置键、桩代码与占位开关。

### 6.6 执行池队列默认值只适合开发环境

`job.pool.queue` 默认 `256` **只适合开发 / 低负载环境**，正式环境须按「任务数 × 单批堆积量」评估后取一个更大的值；过小会让到点任务频繁被拒并分发 `SKIPPED`（[3.2](#32-触发与执行语义表)）。

## 7. 参考

### 7.1 配置键总表

| 键 | 必填 | 默认值 | 规则 / 说明 |
| --- | --- | --- | --- |
| `job.scan.packages` | **是** | — | 逗号分隔、每项 `trim()`；空值或含空项即启动失败 |
| `job.pool.size` | 否 | `Runtime.getRuntime().availableProcessors()` | 执行层线程数，`≥ 1` |
| `job.pool.queue` | 否 | `256` | 执行层有界队列容量，`≥ 1`（默认值口径见 [6.6](#66-执行池队列默认值只适合开发环境)） |

### 7.2 异常对照

| 情形 | 结果 |
| --- | --- |
| 启动期：配置 / 注解 / 扫描 / 容器校验失败，`prop == null` | `IllegalArgumentException`（消息含任务名 / 键名与原值 / 表达式原文，`getCause()` 保留底层异常） |
| 运行期：任务体异常、续排被拒、监听器回调异常 | 不外抛，就地捕获并记录；任务异常分发 `FAILED` 事件，续排不受影响 |

模块没有自定义异常类型，也没有「未启动返回空集合」一类的例外语义。

### 7.3 依赖与日志

| 依赖 | 范围 | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 框架内核（`Plugin` / `Aop` / `Prop` / `Scanner` / `Log`）；**不向消费方传递** |
| `org.quartz-scheduler:quartz:2.3.2` | `compile` | 仅用于 `CronExpression`（表达式校验 + 下次触发计算）；**会向消费方传递** |
| `org.slf4j:slf4j-api:1.7.30` | `compile` | **仅 Quartz 内部日志门面**；模块代码零 `org.slf4j.*` 引用 |

- 消费方须自带 `aifei`：本模块对它是 `provided`，**不传递**。只引核心 `cn.aifei:aifei` 时 `cn.aifei.log` 不在 classpath，运行期会以 `NoClassDefFoundError: cn/aifei/log/Log` 失败（早于任何可读错误），看到这个错误先查依赖。
- Quartz 2.3.2 会向消费方传递：若你的应用已有其它 Quartz 版本，请自行 `exclusion` 或**显式对齐版本**。Quartz 只被当作「表达式解析器 + 时刻计算器」使用，**不启动任何调度器、不建表、不连库**（`Scheduler` / `JobDetail` / `Trigger` / `JobDataMap` / JobStore / misfire 策略一概不用）。
- Quartz 的三个连接池 / JDBC 传递项（`com.mchange:c3p0` / `com.mchange:mchange-commons-java` / `com.zaxxer:HikariCP-java7`）已被本模块排空，不会传给你的应用。
- 消费方**不得**把本模块带来的 `slf4j-api` 当作自身日志门面（本模块不承诺其日志语义）。
- 本模块**不引入任何日志绑定**（`slf4j-simple` / `logback` / `log4j` / `commons-logging` 一律没有）。
- 日志：模块自身的记录（任务异常与堆栈、跳过原因、停机续排终止）统一经 aifei 框架 `Log`（`cn.aifei.log.Log`，`Log.get(本类.class)`），不使用 `System.err` / `System.out`，也没有自建记录通道。
- **未装配 `LogFactory` 时按框架既有语义**：框架默认的 `NoLogFactory` 每次调用都抛 `IllegalStateException`；本模块带 `slf4j-api` 时框架通常探测到 `Slf4jLogFactory`（无绑定 → SLF4J 打印一次 NOP 警告、日志静默）。要看到模块日志，请按你自己的日志方案装配 `LogFactory`。

### 7.4 常见问题

- **任务没跑起来，日志也没有**：先看 `job.scan.packages` 是否覆盖任务类所在包、任务类是容器单例 Bean，再看 [6.1](#61-启动期失败一律-illegalargumentexception) 的启动失败消息。
- **事件一条都收不到**：`JobListener` 必须自行注册进容器，且 `start()` 之后注册的新实现不生效（[5.1](#51-监听器joblistener)）。
- **多实例为什么各跑了一次**：v1 不支持多实例互斥，业务任务须自行幂等（[6.5](#65-v1-不支持多实例互斥)）。
- **任务怎么会重叠**：不会，同一任务恒串行；耗时超过间隔按跳过规则分发 `SKIPPED`（[3.2](#32-触发与执行语义表)）。
- **怎么做任务重试**：模块不做重试，任务体异常本次即结束；需要重试由任务体自身或下次触发兜住（[3.2](#32-触发与执行语义表)）。
- **cron 写成 5 段为什么启动失败**：只认 Quartz 6 段写法（[6.3](#63-cron-只认-quartz-6-段写法)）。
- **停机时任务还在跑会怎样**：等至 10 秒上限，超时 `shutdownNow()`，未执行任务分发 `SKIPPED`（[6.2](#62-停机任务须自行响应中断)）。

### 7.5 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 模块定位、公共 API 契约、调度语义、装配链路与门禁设计（事实来源） |
| [docs/testing.md](docs/testing.md) | 测试策略与用例清单 |
| [AGENTS.md](AGENTS.md) | 开发约束与验证命令 |

## 极简设计

- 一个方法 + 一个注解：业务只写无参任务方法并标注 `@Job` 的三个触发属性之一，调度、并发控制、异常隔离与停机收敛由模块统一负责。
- 三个公共类型：`@Job` + `JobEvent` + `JobListener`；没有观测门面、任务注册表、Builder 或管理 API，也不保留任务状态。
- 语义靠模型保证：单飞自续排让每任务恒至多一个待触发实例，不重叠、不堆叠、不补跑；不是靠配置开关约束。
- 配置只 3 键：cron 解析只借 Quartz `CronExpression`，不启动 Quartz 调度器、不建表、不连库。
- 边界直说：v1 不支持多实例互斥、任务传参、动态任务管理，也不提供公共观测面；多实例各跑一次，业务任务须自行幂等。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
