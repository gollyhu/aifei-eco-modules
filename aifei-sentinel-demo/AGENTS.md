# aifei-sentinel-demo 开发约束

`aifei-sentinel-demo`：`aifei-sentinel` 的最小接入演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`README.md`。

## 专属硬约束

- **业务零 Sentinel 类型**：演示代码只注册 `SentinelInterceptor`、实现降级策略并返回业务码，不接触 Sentinel API；不改 `aifei-sentinel`。
- **官方同步件**：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- **入口与启停**：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `start-demo.sh`（本地模式）、`start-demo-dashboard.bat` / `start-demo-dashboard.sh`（Dashboard 模式）、`start-dashboard.bat` / `start-dashboard.sh`（可选控制台，端口 8858）、`stop-demo.bat` / `stop-demo.sh`；两侧逐项对等。
- **离线可跑**：本地模式离线可跑，默认端口 80，可用脚本参数 / 环境变量 `DEMO_PORT` 换端口；Dashboard 模式依赖本地 Sentinel 控制台，属可选运行方式。
- **示例代码口径**：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改示例接线、端点或运行脚本 | [两种运行模式（互斥）](README.md#两种运行模式互斥)、[演示端点](README.md#演示端点)、[前置：先把 aifei-sentinel 装入本地…](README.md#前置先把-aifei-sentinel-装入本地仓库) |
| 改演示页面、离线约束或数据样本 | [现场演示脚本（约 1 分钟）](README.md#现场演示脚本约-1-分钟)、[依赖说明](README.md#依赖说明)、[演示端点](README.md#演示端点) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

先在 `aifei-sentinel` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:80/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

交付时说明实际验证结果与未验证项。

## 极简约束

- **最小接入示例**：官方同步 HIO + 一个 Just Service 就是一整个 demo；本地 / Dashboard 模式仅由启动脚本与配置切换，演示代码不变；控制台只是可选依赖。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
