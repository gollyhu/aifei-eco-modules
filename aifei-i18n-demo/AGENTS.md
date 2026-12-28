# aifei-i18n-demo 开发约束

`aifei-i18n-demo`：`aifei-i18n` 的Enjoy 指令与语言包演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`README.md`。

## 专属硬约束

- **只用公开 API**：页面只调用 `I18nKit` / `FormatKit`，模板只走 `#i18n` 指令，不依赖库内部实现。
- **官方同步件**：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。**已声明例外（仅 `arch/IoHandler.java`，两处改动点）**：① 指令注册注入口——`import cn.hg.aifei.i18n.enjoy.directive.I18nDirective;` 与构造引擎后的一次 `engine.addDirective("i18n", I18nDirective.class, true)` 调用，及说明该注册的 javadoc 差异段；② 渲染处移除随库删除的 `DirectivePageState` 清理（`clear()` 与 try/finally 包裹，回归官方 render 形态）。HIO 本体（`In` / `InParser` / `IoDispatcher` / `Out` / `OutCode` / `ContentType` / `TargetFactory`）与 `handle` 分发、view 渲染流程的其它部分一律照旧不得改动，其余同步件不适用本例外。原因：本示例只有一条 `#i18n` 指令、无指令注册器概念，官方三指令时代的 `DirectiveRegistrar` / `DirectivePageState` 已随库删除。
- **入口与启停**：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- **离线可跑**：数据种子随包迁入内存库，离线可跑；不引入 Redis 等外部服务，零 CDN、零前端构建工具。
- **示例代码口径**：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改示例接线、端点或运行脚本 | [启动](README.md#启动)、[端点](README.md#端点) |
| 改演示页面、离线约束或数据样本 | [演示点核对](README.md#演示点核对)、[指令演示](README.md#指令演示) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

先在 `aifei-i18n` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18170/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

交付时说明实际验证结果与未验证项。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- **最小来源组合**：以 `i18n.sources = db,properties` 演示「db 优先、properties 兜底」与保存后刷新；语言包四字段 JSON、RTL iframe、金额格式化、请求头切换与编辑回填集中少量端点，单页可逐项核对。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
