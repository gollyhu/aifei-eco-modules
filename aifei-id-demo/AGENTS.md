# aifei-id-demo 开发约束

`aifei-id-demo`：`aifei-id` 的雪花与号段双策略演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`README.md`。

## 专属硬约束

- **只调公共面**：端点只调用 `IdKit` / `IdGenerator`，不触碰 `aifei-id` 内部实现；两种策略各配一份配置，不为 demo 新增配置键。
- **官方同步件**：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- **入口与启停**：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `start-demo.sh`（雪花）与 `start-demo-segment.bat` / `start-demo-segment.sh`（号段，`local` 存储、`step=200`），以及 `stop-demo.bat` / `stop-demo.sh`；两策略同端口互斥运行。
- **离线可跑**：不依赖 Redis 或其它外部服务，号段用 `local` 存储；零 CDN、零前端构建工具。
- **示例代码口径**：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 验证

先在 `aifei-id` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18140/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

## 极简约束

- **两脚本、两策略、互斥运行**：雪花只配 `id.strategy` 与 `workerId`，号段只改策略与本地存储参数；四个场景一页看完，不给 demo 加额外存储或降级路径。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
