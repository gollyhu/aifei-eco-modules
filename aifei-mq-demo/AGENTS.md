# aifei-mq-demo 开发约束

`aifei-mq-demo`：`aifei-mq` 的消息收发演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`README.md`、`docs/design.md`。

## 专属硬约束

- **只演示公共面**：只用 `aifei-mq` 公共类型与 `MqPlugin`，不引入其后端内部实现，也不引用库的 `internal` 包；`@Inject MqClient` 与 `MqKit.use().subscribe(...)` 两种取用同页演示，不造第三种封装。实例清单与后端类型由 `MqInstanceCatalog` 自读 demo 自身配置（`mq.names` / `mq.<name>.type`）得出，仅用于展示；`instance` 是否可用以公共 `MqKit.use(name)` 为准。
- **官方同步件**：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- **入口与启停**：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- **离线可跑**：默认走内存实例离线可跑；外部后端依赖与离线精简写法以 `README.md` 说明为准；前端本地 Vue，零 CDN、零构建工具。
- **示例代码口径**：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改示例接线、端点或运行脚本 | [配置要点](README.md#6-配置要点)、[演示端点](README.md#3-演示端点)、[启动](README.md#12-启动) |
| 改演示页面、离线约束或数据样本 | [事件类型分发演示](README.md#5-事件类型分发演示)、[演示脚本](README.md#4-演示脚本)、[依赖说明](README.md#8-依赖说明) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

先在 `aifei-mq` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18100/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

交付时说明实际验证结果与未验证项。

## 极简约束

- **最小装配 + 独立计数**：自由 topic 与事件 topic 两种用法各自独立计数、互不叠加；实例入口页按 `mq.type` / `mq.names` 列出全部实例，不在 demo 增加通用消息框架或 UI 构建链。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
