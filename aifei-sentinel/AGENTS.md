# aifei-sentinel 开发约束

`aifei-sentinel` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`、`docs/testing.md`。

## 专属硬约束

- **公共面精确 5 个顶层 public 类型**：`aifei.SentinelPlugin`、`aifei.SentinelInterceptor`、`spi.SentinelBlockHandler`、`spi.SentinelBlockReason`、`annotation.SentinelResource`；根包为空。增删公共类型或公共方法必须先过设计决策，并同步 `KernelBindingTest` 的公共面精确集合与签名门禁。
- **唯一装配期入口**是 `SentinelPlugin(Prop)`：`start()` 幂等、`stop()` 释放数据源与回写并还原注入的系统属性、启动失败先回滚再原样抛出（不留半装配）。不提供手工装配门面（无 `SentinelKit` 式静态入口），业务代码不写 `onStart` / `onStop` 调用 SDK 生命周期。
- `SentinelRuleLoader` 与 `SentinelRuleWriter` 位于 `aifei` 包并保持**包级私有**：唯一生产调用方是同包的 `SentinelPlugin`，不得为跨包访问放开为 public，也不新建 `internal` 层次。
- 业务代码零 Sentinel 类型：`SentinelBlockHandler` 只接收自建的 `SentinelBlockReason` 五值（`FLOW` / `DEGRADE` / `SYSTEM` / `PARAM_FLOW` / `AUTHORITY`），`spi` 与 `annotation` 包零 aifei 内核依赖、零 Sentinel 类型。
- `SentinelInterceptor` 只需 `intercept` 对外：`reasonOf` 保持包级（同包测试直接断言），`argsOf` / `resourceOf` 保持 `protected` 钩子；覆盖 `resourceOf` 后注解与资源名缓存均不生效。
- 埋点实参契约：Proxy 路径取构造期实参；AOP 路径按形参有效 `@Para(name)`（非空白且不等于 `Para.UNSET`）从 `Input` 按声明类型取值，**所有形参都取到非 null 才携带实参，否则返回空数组**（热点规则不生效但放行，不抛异常、不用占位值）。不得改成「部分取到也带上」或「缺值抛异常」。
- `cn.aifei.aop.*` 与 `cn.aifei.core.*` 只允许出现在 `cn.hg.aifei.sentinel.aifei` 包。
- `cn.aifei.vip.*`、`io.undertow.*`、`java.sql.*` 零引用。
- `sentinel-transport-*` 不得硬引用，只能在运行时反射探测。
- 两种运行模式互斥，不得同时启用规则文件热读与回写。
- `SentinelInterceptor` 中 `entry` 与 `entry.exit` 必须成对，`exit` 放在 `finally`。
- 配置键固定 5 个：`sentinel.rules.file`、`sentinel.rules.refreshMs`、`sentinel.dashboard.server`、`sentinel.app.name`、`sentinel.rules.writable`。**`sentinel.enable` 已移除**：关闭治理 = 不注册插件，不得再引入总开关键或等价的「插件空转」开关。`sentinel.rules.refreshMs` 仅在本地模式且规则文件为物理文件时生效：空白 / 非数字取默认 3000，`<= 0` 或超出 `Integer.MAX_VALUE` 必须在启动期抛含键名与原值的 `IllegalStateException`（不得把校验留给 Sentinel 数据源或直接强转 int）；Dashboard 模式不启热读、不校验该键。
- 系统属性 `csp.sentinel.dashboard.server` / `project.name` 只在 Dashboard 模式由插件启动注入、`stop()` 或失败回滚时还原（原值为 `null` 则清除）；不得在业务期改写，也不得省略还原。
- **依赖 scope 已声明现状**（变更须先改 `docs/design.md` 与本条）：
  - `com.alibaba.csp:sentinel-core`、`sentinel-parameter-flow-control`、`sentinel-datasource-extension` 为已登记的 `compile` 例外（范围与理由见 [2.3 依赖设计](docs/design.md#23-依赖设计)）；
  - `com.alibaba.csp:sentinel-transport-simple-http` 为 `provided + optional`（仅反射探测）；
  - `com.alibaba.fastjson2:fastjson2` 为 `provided`，由 `SentinelRuleLoader.ensureFastjson()` 在插件启动与 `load` / `watch` 入口探测，缺失抛带依赖坐标的 `IllegalStateException`；不得删探测退化为 `NoClassDefFoundError`。
- 未经设计决策，不得自行确定资源名规则、模式分流条件、fail-fast 行为、回写策略或 `SentinelBlockReason` 映射（含兜底值）。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [5.3 transport 依赖策略](docs/design.md#53-transport-依赖策略)、[2.3 依赖设计](docs/design.md#23-依赖设计)、[2.2 架构约束](docs/design.md#22-架构约束)、[3.1 架构门禁 KernelBindingTest](docs/testing.md#31-架构门禁-kernelbindingtest) |
| 改配置、装配或生命周期 | [3.5 装配入口：SentinelPlugin](docs/design.md#35-装配入口sentinelplugin)、[6. 配置项与注入时序](docs/design.md#6-配置项与注入时序)、[5. 运行模式（两种，互斥）](docs/design.md#5-运行模式两种互斥)、[4.5 系统属性](docs/design.md#45-系统属性) |
| 改热点参数、实参或降级原因 | [4.4 埋点实参（热点参数）](docs/design.md#44-埋点实参热点参数)、[4.3 降级策略与封禁原因](docs/design.md#43-降级策略与封禁原因) |
| 改测试、用例或验证命令 | [4. 运行方式](docs/testing.md#4-运行方式)、[2. 测试分层](docs/testing.md#2-测试分层)、[1. 测试原则](docs/testing.md#1-测试原则)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置键总表](README.md#配置键总表)、[5 分钟快速开始](README.md#5-分钟快速开始)、[注意事项与技术难点](README.md#注意事项与技术难点) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令一律在模块目录内执行**：`cd aifei-sentinel && mvn test`（单元 + 门禁测试）；发布前 `mvn clean verify`（打包并检查 JAR、源码包与 Java 8 字节码）。测试全部离线，不启动 HTTP、不连 Dashboard、不连库；transport 缺失、Dashboard 端到端、demo 真实请求链路等分支由 `docs/testing.md` 第 5 节列明，需人工验证。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面固定 5 个类型（插件 + 拦截器 + 降级 SPI 与原因枚举 + 资源注解），根包为空；装配只经 `SentinelPlugin` 的 `start` / `stop`，不新增业务期入口、静态门面或配置键。
- 唯一拦截器 + 唯一 `SentinelBlockHandler` SPI；新治理能力经既有埋点、规则类型与 `SentinelBlockReason` 扩展，不得复制 `entry` / `entry.exit` 或另设拦截器。
- 热点参数默认经 `@Para` 自动取实参，消费方零覆盖；缺值统一空实参安全放行，不得引入占位值或为此新增配置键。
- 两种运行模式互斥，不得同时启用；`sentinel-transport-*` 不得硬引用，只能运行时反射探测；`fastjson2` 保持 `provided` 并以启动期探测给出可读错误。
- 规则加载 / 回写、资源名、封禁原因与降级判定各保持唯一定义点；`exit` 必须位于 `finally`，`cn.aifei.aop.*` / `cn.aifei.core.*` 只在 `aifei` 包，`SentinelRuleLoader` / `SentinelRuleWriter` 保持包级私有。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
