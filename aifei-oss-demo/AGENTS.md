# aifei-oss-demo 开发约束

`aifei-oss-demo`：`aifei-oss` 的对象存储（默认本地平台）演示示例（示例工程，不发布）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`README.md`。

## 专属硬约束

- 只演示公共 API：上传 / 下载 / 删除 / 签名 URL 均经 `OssClient` / `OssKit`，不改 `aifei-oss`，不依赖云厂商 SDK；切换平台只改配置。
- 官方同步件：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- 入口与启停：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- 离线可跑：默认本地平台离线可跑，不强制任何云账号或外部存储服务；零 CDN、零前端构建工具。
- 示例代码口径：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 按任务阅读

改动前按任务范围读下表中的章节，并按变更影响范围核对实际入口、调用方和测试；发现需求、文档、代码或测试不一致时，先核实行为与业务依据再一并修正。上述硬约束仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改示例接线、端点或运行脚本 | [配置](README.md#配置)、[运行](README.md#运行)、[演示端点（均为 GET，HTTP 恒 200，业务…](README.md#演示端点均为-gethttp-恒-200业务状态由-code-承载) |
| 改演示页面、离线约束或数据样本 | [Web 演示台](README.md#web-演示台)、[演示端点（均为 GET，HTTP 恒 200，业务…](README.md#演示端点均为-gethttp-恒-200业务状态由-code-承载) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

先在 `aifei-oss` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:80/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

交付时说明实际验证结果与未验证项。

## 极简约束

- 默认本地平台 + 示例即用法：每个端点只做参数收集与一次库调用，不额外包装服务层或抽象；最小页面（原生前端、零构建工具、零 CDN）。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
