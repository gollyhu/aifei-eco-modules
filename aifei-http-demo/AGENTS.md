# aifei-http-demo 开发约束

`aifei-http-demo`：`aifei-http` 的本机回环四类出站能力的演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`README.md`。

## 专属硬约束

- 只走统一客户端：所有出站请求经 `@Inject HttpClient`，不手写 `HttpURLConnection`；服务端仅提供回环靶子端点，不改 `aifei-http`。
- 官方同步件：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- 入口与启停：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- 离线可跑：**全程零外网**：请求目标只能是本机回环 `127.0.0.1:<port>`，外部地址在入口直接拒绝；零外部服务、零 CDN、零前端构建工具。
- 示例代码口径：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改示例接线、端点或运行脚本 | [端点全表（全部 GET，HTTP 恒 200，语义…](README.md#端点全表全部-gethttp-恒-200语义由业务-code-承载0-为成功)、[前置：先把 aifei-http 装入本地仓库](README.md#前置先把-aifei-http-装入本地仓库)、[配置（src/main/resources/app…](README.md#配置srcmainresourcesapp-configtxt) |
| 改演示页面、离线约束或数据样本 | [演示步骤（可直接用 curl 验证）](README.md#演示步骤可直接用-curl-验证)、[全程零外网](README.md#全程零外网) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

先在 `aifei-http` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18120/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

交付时说明实际验证结果与未验证项。

## 极简约束

- 回环自证 + 示例即用法：端点只做「拼请求 → 调客户端 → 返回结果」，不引额外封装层；超时、重试、拦截、gzip、资源名都靠本机端点现场观察。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
