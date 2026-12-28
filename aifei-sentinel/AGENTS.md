# aifei-sentinel 开发约束

`aifei-sentinel` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`、`docs/testing.md`。

## 专属硬约束

- 保持 `SentinelKit` 门面极简，业务代码零 Sentinel 类型；它只提供装配期生命周期方法 `loadRules(Prop)` / `shutdown()`，不提供业务期入口。`SentinelRuleLoader` / `SentinelRuleWriter` 为 `core` 包级内部类型，不在公共面。
- 业务代码只注册 `SentinelInterceptor`、实现 `SentinelBlockHandler`，不引用 `Entry`、`FlowRule`、`BlockException` 等 Sentinel 类型。
- `cn.aifei.aop.*` 与 `cn.aifei.core.*` 只允许出现在 `cn.hg.aifei.sentinel.aifei` 包。
- `cn.aifei.vip.*`、`io.undertow.*`、`java.sql.*` 零引用。
- `sentinel-transport-*` 不得硬引用，只能在运行时反射探测。
- 两种运行模式互斥，不得同时启用规则文件热读与回写。
- `SentinelInterceptor` 中 `entry` 与 `entry.exit` 必须成对，`exit` 放在 `finally`。
- 未经设计决策，不得自行确定资源名规则、模式分流条件、fail-fast 行为或回写策略。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [transport 依赖策略](docs/design.md#63-transport-依赖策略)、[3 依赖设计](docs/design.md#33-依赖设计)、[2 架构约束](docs/design.md#32-架构约束)、[1 架构门禁 KernelBindingTest](docs/testing.md#31-架构门禁-kernelbindingtest) |
| 改配置、装配或生命周期 | [配置项与注入时序](docs/design.md#7-配置项与注入时序)、[运行模式（两种，互斥）](docs/design.md#6-运行模式两种互斥) |
| 改测试、用例或验证命令 | [运行方式](docs/testing.md#4-运行方式)、[测试分层](docs/testing.md#2-测试分层)、[测试原则](docs/testing.md#1-测试原则)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置与注入](README.md#配置与注入)、[快速接入](README.md#快速接入) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令一律在模块目录内执行**：`cd aifei-sentinel && mvn test`（单元 + 门禁测试）；发布前 `mvn clean verify`（打包并检查 JAR、源码包与 Java 8 字节码）。测试全部离线，不启动 HTTP、不连 Dashboard、不连库；transport 缺失、Dashboard 端到端等分支由 `docs/testing.md` 第 5 节列明，需人工验证。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 保持 `SentinelKit` 仅为装配期门面（`loadRules` / `shutdown`）；业务代码零 Sentinel 类型；不得新增业务期入口或公共类型。
- 唯一拦截器 + 唯一 `SentinelBlockHandler` SPI；新治理能力经既有埋点与规则类型扩展，不得复制 `entry` / `entry.exit` 或另设拦截器。
- 两种运行模式互斥，不得同时启用；`sentinel-transport-*` 不得硬引用，只能运行时反射探测。
- 规则加载 / 回写、资源名与降级判定各保持唯一定义点；`exit` 必须位于 `finally`，`cn.aifei.aop.*` / `cn.aifei.core.*` 只在 `aifei` 包。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
