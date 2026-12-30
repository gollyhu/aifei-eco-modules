# aifei-trace-demo 开发约束

`aifei-trace-demo`：`aifei-trace` 的链路贯通演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`README.md`。

## 专属硬约束

- 只演示公共用法：链路展示、日志前缀、线程池传递、请求头提取与回退均由 `TraceKit` / `TraceLogFactory` / `TraceHandler` 公共面完成；不改 `aifei-trace`。
- 官方同步件：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- 入口与启停：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- 离线可跑：零外部服务、零外网；单页 + 本地 Vue，零 CDN、零前端构建工具（页面模板 `view/demo/index.html`）。
- 示例代码口径：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改示例接线、端点或运行脚本 | [配置出处](README.md#配置出处)、[演示端点（全部 GET，HTTP 恒 200，语义…](README.md#演示端点全部-gethttp-恒-200语义由信封-code-承载0-成功)、[前置：先把 aifei-trace 装入本地仓库](README.md#前置先把-aifei-trace-装入本地仓库) |
| 改演示页面、离线约束或数据样本 | [演示端点（全部 GET，HTTP 恒 200，语义…](README.md#演示端点全部-gethttp-恒-200语义由信封-code-承载0-成功) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

先在 `aifei-trace` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18130/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

交付时说明实际验证结果与未验证项。

## 极简约束

- 最小装配：应用 `AppConfig` 设置日志工厂并挂第一个 `TraceHandler`，其余沿用同步 HIO；提取失败与空白输入回退直接由库给出，demo 不伪造结果。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
