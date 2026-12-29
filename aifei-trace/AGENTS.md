# aifei-trace 开发约束

`aifei-trace` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（§5 签名、§7 契约、§10 门禁）、`docs/testing.md`。

## 专属硬约束

- **依赖**：pom 只允许 `cn.aifei:aifei`（`provided`，消费方自带）+ `junit`（`test`）；不得新增 `optional` / `compile` 第三方依赖；不得引入任何日志绑定；不得声明 `cn.aifei:aifei-log`（Log / LogFactory 在内核 `cn.aifei:aifei`）；全模块禁 `import java.sql.`。
- **零框架装配**：无 Plugin、无 SPI、无 `META-INF/services`（`src/main/resources` 下不得存在该目录）、无配置键、无自动装配。
- **禁改写 JVM 全局状态**：不得出现 `System.setProperty` / `System.getProperties().put` / `System.setErr` / `System.setOut`。
- **公共面收敛**：根包 `cn.hg.aifei.trace` 精确 2 个公共类型（`TraceKit` / `TraceLogFactory`）+ 包级 `TraceLog`；`web` 包精确 1 个（`TraceHandler`）；不得增删改名。无 `internal` 包（全部实现即这 4 个类，不得引入隐藏实现类）；全模块主源文件 4 个，自主公共成员 7 个（`TraceKit` 4 个静态方法 + `TraceLogFactory` 构造器 + `TraceHandler` 两个构造器）。
- **公共面框架类型例外（本模块已声明，见 `docs/design.md` §5）**：`TraceLogFactory`（公共）与包级 `TraceLog` 暴露 `cn.aifei.log.Log` / `LogFactory`，`web.TraceHandler` 暴露 `cn.aifei.core.Handler` / `Input` / `Output`；其余公共面零第三方类型。新增例外须先改设计决策再改门禁。
- **永不失败**：模块方法不抛任何模块异常（不存在也不得引入 `TraceException`）；受检异常仅在 `TraceHandler.handle` 签名透传；调用方参数写错用 `IllegalArgumentException`，两处 null 入参消息逐字对齐 `docs/design.md` §7.3 表（均为 `delegate can not be null.`）。
- **`TraceKit` 命名例外**：无装配生命周期、任何时刻调用成立、永不抛「未装配」；不得据此把需要装配的类型照此命名。生成格式契约（非空、32 位小写 `[0-9a-f]`）由 `TraceKit` javadoc 声明，运行期不校验绑定值。
- **包级 `TraceLog` 不得升为 public**：用户经 `TraceLogFactory` 获取 Log；提取能力只以 `java.util.function.Function` 构造参数提供，不得另立提取器接口。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

- ① `noThirdPartyReference`：每条 `import` 以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.trace.` 开头。
- ② `frameworkScopeRules`：`cn.aifei.core.*` 只在 `web`；`cn.aifei.log.*` 只在根包且不在 `web`；其余 `cn.aifei.*` 一律失败。
- ③ `publicSurfaceExact`：根包直接子文件精确 3 个（公共 2 + 包级 `TraceLog`），`web` 精确 1 个且集合相等。
- ④ `noSqlReference`；⑤ `noJvmGlobalPropertyWrite`；⑥ `threadLocalOnlyInTraceKit`（白名单 `TraceKit.java`）；⑦ `uuidOnlyInTraceKit`（白名单 `TraceKit.java`）；⑧ `java8Compatibility`；⑨ `noServiceProvider`；⑩ `testSourcesOfflineOnly`（测试源 URL host 仅 `127.0.0.1` / `localhost`）。
- 必须在 `aifei-trace/` 根目录执行。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| ThreadLocal 字段与读写（get / set / remove） | `TraceKit` |
| TraceId 生成算法（UUID 去横线） | `TraceKit#generate` |
| `init` trim 与空白回退 | `TraceKit#init(String)` |
| 清理语义（`remove`，幂等） | `TraceKit#clear` |
| 生成格式契约（非空 / 32 位小写 `[0-9a-f]`） | `TraceKit` javadoc |
| `[traceId] ` 前缀拼装与缺失回退空串 | `TraceLog#prefix` |
| Supplier 懒求值包装 | `TraceLog` 各变体 |
| LogFactory 装饰与防自包装 | `TraceLogFactory` |
| 提取异常吞并、finally 清理、`next == null` 结束 | `web.TraceHandler#handle` |
| 提取契约（null / 空白回退、异常被吞、原值不校验、Input 无 header 边界） | `web.TraceHandler` 构造器 javadoc |
| `IllegalArgumentException` 消息措辞 | `docs/design.md` §7.3 表 |

## 行为契约红线

- **ThreadLocal 刻意不继承**：禁用可继承 ThreadLocal；跨线程必须手动传递。
- **`init` trim 后绑定**：`init("  abc  ")` 绑定 `"abc"`；null / 空 / 空白回退生成；返回值恒为最终生效值。
- **前缀拼装在打印时刻**：String 变体调用时刻拼接；Supplier 变体懒求值；TraceId 缺失时消息原样透出。
- **`TraceHandler` 执行序**：提取（异常吞掉回退）→ `TraceKit.init` → `next` 透传 → finally `clear()`；下游异常原样传播；`next == null` 安全结束；必须第一个 `addHandler`。
- **未绑定返回 null 不抛异常**；**绑定值不校验**（调用方传入任何非空白值都按原值绑定）。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [架构门禁设计（ArchitectureBounda…](docs/design.md#10-架构门禁设计architectureboundarytest)、[依赖与构建](docs/design.md#11-依赖与构建)、[模块定位与边界](docs/design.md#1-模块定位与边界) |
| 改配置、装配或生命周期 | [日志贯通（装配期一次性）](docs/design.md#82-日志贯通装配期一次性) |
| 改行为契约、异常语义或核心流程 | [行为契约要点与异常语义表](docs/design.md#7-行为契约要点与异常语义表)、[行为契约要点速查](docs/design.md#71-行为契约要点速查)、[异常语义表（全部失败路径，无遗漏）](docs/design.md#72-异常语义表全部失败路径无遗漏) |
| 改唯一定义点或跨文件规则 | [内部结构](docs/design.md#6-内部结构)、[唯一定义点清单（实现类不得复制）](docs/design.md#63-唯一定义点清单实现类不得复制) |
| 改测试、用例或验证命令 | [验证命令（模块根目录 aifei-trace/ 执…](docs/testing.md#3-验证命令模块根目录-aifei-trace-执行)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [参考](README.md#6-参考)、[注意事项与技术难点](README.md#5-注意事项与技术难点)、[分钟快速开始](README.md#2-5-分钟快速开始) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-trace/` 根目录执行**：`mvn clean verify`（**40 例** = 门禁 15 + `TraceKitTest` 8 + `TraceLogTest` 7 + `TraceLogFactoryTest` 4 + `TraceHandlerTest` 6）；`mvn test -Dtest=ArchitectureBoundaryTest`（**15 例** = 10 门禁 + 5 自证）；`mvn test -Dtest=TraceKitTest`；`mvn dependency:tree`（仅 `aifei(provided)` + `junit(test)`）。测试零联网、无 `Thread.sleep`；`@After` 只 `TraceKit.clear()`（模块无可变配置面）。构建后 `javap -verbose` 抽查 major = 52。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面固定根包 2 + `web` 1；包级 `TraceLog` 不得升为 public；不得新增公共类型、Plugin、配置键或异常类型；不得复活生成器接口、提取器接口或 spanId。
- 上下文绑定清理、前缀格式、提取失败回退语义不得改写；零第三方、零日志绑定、零 DB；禁 `System` 全局改写；不得改用 `InheritableThreadLocal`。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
