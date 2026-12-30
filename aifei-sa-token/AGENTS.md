# aifei-sa-token 开发约束

`aifei-sa-token` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`、`docs/testing.md`。

## 专属硬约束

- 保持分层边界：`cn.aifei.aop.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.aifei` 包；`io.undertow.*` 只允许出现在 `cn.hg.aifei.satoken.undertow` 包；`cn.hg.aifei.cache.*` 只允许出现在 `cn.hg.aifei.satoken.dao` 包；持久层不得反向引用 Web Server 与拦截器。不得放宽门禁来「兼容」错误用法。
- 根包不直接放置任何类型：装配入口 `SaTokenPlugin` 位于 `cn.hg.aifei.satoken.aifei`，公共面全部落在子包（`KernelBindingTest` 门禁⑤）。
- 鉴权拦截器唯一：`SaTokenInterceptor` 同时承担路径鉴权与方法注解校验。只做注解鉴权时不调用 `addInclude` 与 `setAuth`；只做路径鉴权时用 `setAnnotationCheck(false)` 关闭注解层；`setAuth(null)` 抛 `IllegalArgumentException`；规则列表不对外暴露。
- 持久层的委托层（`CacheSaTokenDao` 的 `delegate`）只允许以 `SaTokenDao` 接口形态出现：不得引入 JDBC、消费方表结构或任何具体持久化实现类型。`CacheSaTokenDao` **不转发** `init()` / `destroy()` 属既定决策；如需改为转发，先更新 `docs/design.md` 再改代码。
- `cn.aifei.vip.*`、`java.sql.*` 零引用。
- **不得擅自更换上下文挂载点**（当前为装饰 `Dispatcher`），属设计决策（见 `docs/design.md` §4.1）。
- 上下文清理必须在 `finally` 中完成（`clearContext` + `clearInput` + `clearExchange`），否则线程复用会串号。
- 桥接对象（`SaRequest` / `SaResponse` / `SaStorage` 实现）必须无状态，请求相关数据放线程变量或 `exchange`；不得在桥接层调用 `exchange.endExchange()`（响应输出由消费方 IoHandler 统一负责）。
- **唯一定义点**：配置映射（`SaTokenConfigLoader`）、异常分类（`SaTokenInterceptor.translate`）、路径匹配（`PathPatternMatcher`）、默认鉴权失败语义（`SaTokenUndertowErrorHandler`）、超时换算与搜索分页（`CacheSaTokenDao`）；实现类不得复制。
- **依赖 scope 锁定**：`cn.aifei:aifei` 与 `io.undertow:undertow-core` 保持 `provided`（不得改成 `compile` 向下游传递框架 JAR）；`io.github.gollyhu:aifei-cache` 保持 `optional`（不得把所有使用者运行时绑上缓存组件）；`cn.dev33:sa-token-core` 必须保持 `compile`（本模块已声明例外，见 `docs/design.md`：公共 API 签名暴露 `StpInterface` / `SaTokenDao` 等类型，改 `optional` / `provided` 会迫使消费方重复声明并在编译期缺类型）。
- 未经设计决策，不得自行确定：失败响应的状态码语义、上下文清理顺序、路径匹配语义、插件启动/停止的还原范围、Sa-Token 超时值与缓存 TTL 的换算语义。
- 公共 API 保持极简：不暴露 Undertow 与 Sa-Token 的内部实现类型，不新增转发型工具类。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [依赖设计](docs/design.md#33-依赖设计)、[2 架构约束](docs/design.md#32-架构约束)、[1 KernelBindingTest（架构门禁，…](docs/testing.md#31-kernelbindingtest架构门禁7-例) |
| 改配置、装配或生命周期 | [配置项](docs/design.md#6-配置项)、[上下文生命周期](docs/design.md#53-上下文生命周期)、[7 装配入口：SaTokenPlugin](docs/design.md#47-装配入口satokenplugin) |
| 改测试、用例或验证命令 | [用例清单](docs/testing.md#3-用例清单)、[测试分层](docs/testing.md#1-测试分层)、[运行方式](docs/testing.md#2-运行方式)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [快速开始](README.md#快速开始)、[配置项](README.md#配置项)、[配置并注册 CachePlugin](README.md#2-配置并注册-cacheplugin) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

在 `aifei-sa-token/` 目录执行：`mvn clean test`。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 鉴权拦截器唯一（`SaTokenInterceptor`）；不得恢复或新增 `SaAnnotationInterceptor` 之类的重复拦截器；路径规则与注解校验口径不得复制。
- 不得更换上下文挂载点（装饰 `Dispatcher`）；`finally` 清理（`clearContext` / `clearInput` / `clearExchange`）不得省略。
- 分层门禁不得放宽：`cn.aifei.aop.*` 只在 `aifei` 包、`io.undertow.*` 只在 `undertow` 包、`cn.hg.aifei.cache.*` 只在 `dao` 包；根包不直接放类型。
- 持久层只以 `SaTokenDao` 接口形态委托，不得引入 JDBC 或具体持久化实现；`CacheSaTokenDao` 不转发 `init()` / `destroy()` 为既定决策。
- 公共 API 保持极简，不新增转发型工具类。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
