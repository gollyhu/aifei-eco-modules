# aifei-id 开发约束

`aifei-id` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（公共类型签名、行为契约、异常消息表与门禁验收）。

## 专属硬约束

- **依赖**：pom 只允许 `cn.aifei:aifei`（`provided`）+ `io.github.gollyhu:aifei-cache` / `aifei-lock`（`optional`）+ `junit`（`test`）；不得新增依赖，不得引入任何日志绑定（`slf4j` / `logback` / `log4j` 禁止）；零 DB（全模块禁 `import java.sql.`）；不得出现 `ServiceLoader` / `META-INF/services` 或 `src/main/resources/META-INF/services/` 目录。
- **禁改写 JVM 全局状态**：不得出现 `System.setProperty` / `System.getProperties().put` / `System.setErr` / `System.setOut`。
- **异常分层固定**：`IdException`（模块启动期与运行期失败）、`IllegalArgumentException`（仅 `new IdPlugin(null)`）、`IllegalStateException`（仅 `IdKit` 未装配）。运行期**永不降级**：不返回 0、不回退本地、不静默重试。
- **日志纪律**：只允许 `cn.aifei.log.Log.get(本类.class)` 且惰性获取（实例类在构造内、静态工具类在方法内；**禁止** `static` 字段持有 `Log`）。
- **公共面精确**：根包 `cn.hg.aifei.id` 精确 3 个公共类型（`IdGenerator` / `IdKit` / `IdException`）；装配包 `cn.hg.aifei.id.aifei` 精确 1 个（`IdPlugin`）；均与 1.0.0 逐字一致、主动保留，不得增删改名。根包零框架类型、零第三方类型；`IdPlugin` 为唯一框架触点（非承诺 API），暴露 `cn.aifei.plugin.Plugin` / `cn.aifei.util.Prop` / `cn.aifei.aop.AopKit`。不提供 `SnowflakeConfig` / `SegmentConfig` 值对象、状态查询 API、命名实例（`id.names`）、provider 扩展点、UUID / 短链 / 业务前缀编码、指标上报。
- **包结构与依赖方向**：根包 → 纯 JDK；`aifei` 包 → `internal` + `cn.aifei.plugin` / `cn.aifei.util.Prop` / `cn.aifei.aop.AopKit` / `cn.aifei.log.*`；`internal` → `cn.aifei.log.*` + `cn.hg.aifei.cache.*` / `cn.hg.aifei.lock.*`（可选依赖只在此出现）；任何文件不得 `import java.sql.*` 或第三方包。
- **失败与配置变更落点**：新增失败路径必须同时落三处（`internal.IdErrors` 消息构造、`docs/design.md` 异常消息表、测试逐字断言）；新增配置键必须同时落三处（`internal.IdConfig` 常量与解析校验、`docs/design.md` 配置表、`README.md` 配置总览）；不得因 `aifei-id-demo` 需求要求模块新增公共 API（状态查询等由 demo 自算或取自身配置）。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

- ① `noThirdPartyReference`：import 限 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.id.` / `cn.hg.aifei.cache.` / `cn.hg.aifei.lock.`；② `optionalModuleScopeRules`：`cn.hg.aifei.cache.*` 与 `cn.hg.aifei.lock.*` 只在 `internal` 包。
- ③ `frameworkOnlyInBridgeExceptLog`：`cn.aifei.log.*` 只在 `internal` 与装配包；其余 `cn.aifei.*` 只在装配包。
- ④ `publicSurfaceExact`：根包直接子 `.java` 精确 3 个、装配包精确 1 个且文件名集合相等（公共面精确 3+1 主动保留）；⑤ `noSqlReference`；⑥ `noJvmGlobalPropertyWrite`；⑦ `java8Compatibility`（禁 Java 8 后语法 / API，基线见根 `AGENTS.md`）；⑧ `noServiceProvider`。
- ⑨ `clockOnlyInSnowflake`：`System.currentTimeMillis` / `System::currentTimeMillis` 与纪元字面量 `1704067200000` 只允许在 `internal/SnowflakeIdGenerator.java`。
- ⑩ `cacheNamesOnlyInIdNames`：`"__ID__"` / `"segment."` / `"worker"` 只允许在 `internal/IdNames.java`。
- ⑪ `classForNameOnlyInIdDeps`；⑫ `threadCreationOnlyInWorkerLease`（`new Thread(` / `Executors.` / `ThreadPoolExecutor` 只在 `internal/LockWorkerIdSource.java`）；⑬ `configKeysOnlyInIdConfig`（`"id.` 前缀唯一落点且配置键集合精确为 6 个）；⑭ `testSourcesOfflineOnly`（测试源码 `http(s)://` host 只能是 `127.0.0.1` / `localhost`）。
- 门禁不得为兼容错误用法而放宽或绕过；新增例外先改 `docs/design.md` 再改断言；必须在 `aifei-id/` 根目录执行。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 雪花位宽 / 移位 / EPOCH / 序列上限 / 回拨容差常量 / 时刻采样 / 两条等待路径 | `internal.SnowflakeIdGenerator` |
| 号段分配、耗尽取段、回退检测、取段失败包装 | `internal.SegmentIdGenerator` |
| 分区名 `__ID__`、段键 `segment.<key>`、workerId 计数键、锁名、workerId 范围 | `internal.IdNames` |
| 配置键名、默认值常量、`id.*` 解析与校验（分策略） | `internal.IdConfig` |
| 20 条 `IdException` 消息模板的构造与措辞（另有 2 条框架级消息：`IdPlugin` 的 `IllegalArgumentException`、`IdHolder` 的 `IllegalStateException`，合计 22 条逐字消息模板） | `internal.IdErrors` |
| 未装配异常（`IllegalStateException`）与消息 | `internal.IdHolder#snapshot` |
| 缓存模式 workerId 取模规则 | `internal.CacheWorkerIdSource` |
| 共享后端能力校验（`supportsCas`） | `internal.IdDeps#requireSharedCounter` |
| 可选依赖探测（唯一 `Class.forName` 点） | `internal.IdDeps` |
| 后台线程创建（唯一） | `internal.LockWorkerIdSource` |
| `long → 十进制字符串` | `IdKit#nextIdStr` |
| 装配、失败回滚、停机收敛、启动 INFO | `aifei.IdPlugin#start` / `#stop` |

## 行为契约红线

- **雪花位布局（冻结数据格式）**：`[1 符号=0][41 毫秒][10 workerId][12 序列]`，`EPOCH = 1704067200000L`，`TIMESTAMP_SHIFT = 22`、`WORKER_ID_SHIFT = 12`，单节点 4096/ms；位布局与纪元不是配置项、发布后不得更改。
- **时钟回拨**：≤ 5ms 在锁内等时钟追上，追上后按同一毫秒继续（序列号 +1）；> 5ms 抛 `IdException`；永不更换 workerId；时钟早于纪元、时间戳超 41 位同样失败。
- **线程安全**：两个生成器 `nextId()` 均为 `synchronized`（锁对象 = 实例），不用 `AtomicLong` + CAS 自旋；`IdHolder` 用 `volatile` 引用。
- **号段**：`value/max/lastMax` 三段状态，`value > max` 时锁内同步取段；`start <= lastMax` 即回退失败；单 buffer、无预取、无常驻线程；唯一落共享缓存，启动期校验 `supportsCas()==true`，无本地退化。
- **workerId 两来源**：`cache`（默认，`aifei-cache` 计数器 `(计数 - 1) % 1024`，无租约，会回绕）、`lock`（`aifei-lock` 的 `0..1023` 升序 `tryLock` + 后台续期，全占用即启动失败，续期丢失不可自愈）；`CachePlugin` 必须先于 `IdPlugin`，`lock` 来源时 `LockPlugin` 也须在 `IdPlugin` 之前。
- **失败 / 幂等 / 停机**：运行期不可用一律抛 `IdException` 并停止发号；装配失败回滚到未装配，不留半装配；`IdPlugin.start()` 重复调用直接返回，`stop()` 重复或未启动为空操作，`WorkerIdSource.acquire()` 幂等；`IdKit` 停机后立刻抛 `IllegalStateException`，AOP 容器单例不注销、停机后不得继续用注入引用发号。
- **可选依赖缺失与共享后端前提**：`aifei-cache` 缺失或共享后端不在线 / 不支持 CAS（如本地 Caffeine）时启动期抛 `IdException`，`aifei-lock` 缺失同样抛带坐标的 `IdException`；不降级、不回退本地实现。

## 测试纪律

- 全部零联网、零外部服务、可重复执行；不得用秒级 `Thread.sleep` 堆叠。
- 雪花用例必须注入假时钟（包级双参构造 `SnowflakeIdGenerator(WorkerIdSource, LongSupplier)`），故 `SnowflakeIdGeneratorTest` 位于 `cn.hg.aifei.id.internal` 包；等待路径与序列耗尽靠脚本化时钟覆盖。
- 桩一律放 `src/test/java/cn/hg/aifei/id/support/`（`FakeClock` / `FakeCounter` / `FakeCache` / `FakeWorkerIdSource` / `FakeIdGenerator` / `NoopLogFactory` / `NoopLog`）；`id.worker.source=lock` 用 `FakeLockStore` 离线覆盖 `0..1023` 抢占、全占用消息与停机释放，租约丢失用 `FakeWorkerIdSource#breakLease()`；涉及 `IdPlugin` 的用例每例前换容器（`AopKit.get().setAopFactory(new AopFactory())`），不修改被测代码。
- 消息断言照抄异常消息表逐字措辞，不得用常量拼期望值。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [架构门禁设计（ArchitectureBounda…](docs/design.md#10-架构门禁设计architectureboundarytest)、[依赖与构建](docs/design.md#11-依赖与构建)、[模块定位与边界](docs/design.md#1-模块定位与边界)、[架构门禁 14 例](docs/testing.md#4-架构门禁-14-例) |
| 改配置、装配或生命周期 | [配置键（6 个，构造期只持 Prop，解析校验全部…](docs/design.md#8-配置键6-个构造期只持-prop解析校验全部在-start)、[公共 API 契约（根包精确 3 + 装配包精确 …](docs/design.md#5-公共-api-契约根包精确-3--装配包精确-1)、[时序图 ①：装配（IdPlugin#start）](docs/design.md#92-时序图-①装配idpluginstart) |
| 改行为契约、异常语义或核心流程 | [行为契约与异常语义](docs/design.md#7-行为契约与异常语义)、[异常语义表（全部失败路径，无遗漏）](docs/design.md#75-异常语义表全部失败路径无遗漏) |
| 改唯一定义点或跨文件规则 | [内部结构](docs/design.md#6-内部结构)、[各类型职责（★ 后为该规则的唯一定义点）](docs/design.md#62-各类型职责-后为该规则的唯一定义点) |
| 改测试、用例或验证命令 | [验证命令与运行方式](docs/testing.md#5-验证命令与运行方式)、[架构门禁 14 例](docs/testing.md#4-架构门禁-14-例)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [参考](README.md#7-参考)、[注意事项与技术难点](README.md#6-注意事项与技术难点)、[分钟快速开始](README.md#2-5-分钟快速开始) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

在 `aifei-id/` 根目录执行：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn test -Dtest=SnowflakeIdGeneratorTest`；`mvn dependency:tree`（仅 `aifei(provided)` + `cache` / `lock(optional)` + `junit(test)`）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面固定为根包 3 类型 + `aifei.IdPlugin`（非承诺，与 1.0.0 逐字一致、主动保留）；不得新增公共类型、方法、策略或配置键，新增能力先过设计决策。
- 配置键精确 6 个、号段唯一落共享缓存，不引入本地退化；雪花位布局、EPOCH、workerId 范围、TTL 等冻结契约不得改动；workerId 分配与号段规则只在既有唯一定义点实现，不得复制。
- 失败口径保持 fail-fast（抛 `IdException`），禁止改为返回 0、回退本地、静默重试或增加降级路径。
- 零第三方、零日志绑定、零 `java.sql`；`aifei-cache` / `aifei-lock` 保持 `optional`，不得升为 `compile`；禁改写 JVM 全局状态。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
