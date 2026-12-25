# aifei-websocket-demo 开发约束

`aifei-websocket-demo`：`aifei-websocket` 的本机回环 WebSocket 演示示例（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`README.md`。

## 专属硬约束

- **只演示公共用法**：客户端与服务端均在装配入口注册，Service 用 `@Inject WebSocketClient` / `@Inject WebSocketServer` 取用，不引用 `aifei-websocket` 内部实现；端口、心跳、重连参数由 `app-config.txt` 显式给出。
- **官方同步件**：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- **入口与启停**：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- **离线可跑**：进程内本机回环，零外部服务、零 CDN、零前端构建工具。
- **示例代码口径**：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 验证

先在 `aifei-websocket` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18090/` 实测演示页可进入（WebSocket 监听 18091）。本示例工程无自动化测试，以真实启动、页面可用为准。

## 极简约束

- **最小自写**：沿用官方同步 HIO + `RootPageService` 跳转页，只保留演示所需监听器与页面；配置即语义，演示行为与 `README.md` 配置一一对应。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
