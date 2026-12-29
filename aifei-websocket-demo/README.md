# aifei-websocket-demo

`aifei-websocket` 的本地回环演示工程（**示例工程，不发布**）：在**同一个进程内**装配一个 WebSocket 服务端与
一个 WebSocket 客户端，客户端连接服务端，用来现场演示 **建连 → 收发 → 心跳 → 断线自动重连** 的全过程。

- 结构对齐 `aifei-sentinel-demo`：`DemoApp` → `Aifei.start(DemoAppConfig)`，HIO 逐字同步自官方
  `jfinal/aifei-eco`（包名本地化为 `cn.aifei.eco.arch`，版权块保留）+ 一个 Just Service（`service` 包）。
- 两个 WebSocket 实例都由装配入口注册，Service 里用 `@Inject WebSocketClient` / `@Inject WebSocketServer` 取用，
  即 `aifei-websocket` 推荐的标准用法。

## 端口

| 用途 | 端口 | 来源 |
| --- | --- | --- |
| HTTP（演示端点） | **18090** | `start-demo.bat` / `start-demo.sh` 的 `-Dundertow.port=18090` |
| WebSocket 服务端（本地回环） | **18091** | `app-config.txt` 的 `websocket.server.port` |

两个端口都与 `aifei-sentinel-demo` 的 80（可用 `DEMO_PORT=18080` 换端口）错开。客户端地址为 `ws://127.0.0.1:18091/ws`。

## 前置：先把 aifei-websocket 装入本地仓库

`aifei-websocket` 是库模块，需先安装到本地仓库（或按 [根 README 构建小节](../README.md#构建) 安装全部模块）：

```bat
cd ../aifei-websocket
mvn -q -DskipTests clean install
cd ../aifei-websocket-demo
```

## 运行

```bat
start-demo.bat    :: 启动 demo（HTTP 18090 / WS 18091），按 Ctrl+C 或运行 stop-demo.bat 结束，Windows
stop-demo.bat     :: 按端口 18090 找到监听进程并结束，Windows
```

```bash
./start-demo.sh    # 启动 demo（HTTP 18090 / WS 18091），Linux / macOS
./stop-demo.sh     # 按端口 18090 找到监听进程并结束，Linux / macOS
```

启动后访问 <http://localhost:18090/> 即为正常：根路径返回 200 跳转页（meta refresh），自动进入演示页 `/websocket/demo/page`；状态直达地址 <http://localhost:18090/websocket/demo/state>（客户端为 `OPEN`）。

## Web 演示页面

浏览器打开 <http://localhost:18090/> 即进入演示页面（由根路径跳转页进入 `/websocket/demo/page`；直达地址 `http://localhost:18090/websocket/demo/page`）。

主页面端点为 `WebSocketDemoService.page()`（类级 `@Path("/websocket/demo")` + `@Path("page")`，渲染 `/ws/index.html`），与其余示例工程的 `<Module>DemoService.page()` 约定一致。

![演示页面](demo.png)

页面自上而下共五区（顶部信息栏 → 连接栏 → 发送消息栏 → 消息日志栏 → 功能说明抽屉），要点：

- **发送**：文本 / JSON / HEX / Base64 四种模式，`Ctrl/⌘+Enter` 发送、`↑↓` 翻历史，可格式化 JSON 与清空输入。
- **心跳**：可设间隔秒数与心跳内容，一键「开始 / 停止心跳」。
- **日志**：最新在下并自动滚动、JSON 自动美化，可复制 / 清空，上限 200 条，二进制帧以十六进制展示。
- **自测闭环**：服务端对每条文本帧**原样回声**，页面「发什么收什么」，可直接验证收发闭环。
- **两条硬契约**（与端点一致）：主动「断开」**永不**触发自动重连；非 `OPEN` 状态发送**直接失败并丢弃**（不排队、
  不补发，按钮此时禁用）。
- **功能说明抽屉**：页面内自带使用说明与 9 个 demo 端点速查；顶部信息栏右段每 2 秒轮询 `/websocket/demo/state` 显示
  demo 状态（`clientState` / `serverStarted` / `serverPort` / `会话数`）。

## 演示端点

所有端点都是 GET，返回 `{"code":0,"msg":...,"data":...}`（HTTP 恒 200，语义由 `code` 承载；`0` 为成功）。

| 端点 | 作用 |
| --- | --- |
| `GET /websocket/demo/state` | 现场快照：客户端是否可收发（`clientOpen`，`clientState` 为 `OPEN` / `CLOSED`）、服务端是否启动 / 端口 / 会话清单（每项 `id` / `open` / `remoteAddress`）、事件日志 |
| `GET /websocket/demo/log` | 只返回事件日志（最新在前，容量上限 200 条） |
| `GET /websocket/demo/log/clear` | 清空事件日志 |
| `GET /websocket/demo/echo/send?text=hello` | 通过**客户端** `send(text)` 发出；服务端监听器**回声**回同一会话；客户端监听器记录收到的回声 |
| `GET /websocket/demo/broadcast?text=notice` | 通过**服务端** `broadcast(text)` 广播给全部会话；客户端监听器记录收到的广播 |
| `GET /websocket/demo/server/stop` | 停掉服务端（`server.stop()`），在册会话收到 `1001` 关闭帧，客户端随后按内置退避自动重连 |
| `GET /websocket/demo/server/start` | 重新启动服务端（`server.start()`），客户端重连成功回到 `OPEN` |
| `GET /websocket/demo/client/connect` | 手动发起建连（`connect()` 幂等，已连接或建连中时调用无效果） |
| `GET /websocket/demo/client/disconnect` | 手动关闭客户端（`close()` 之后不再自动重连，直到再次显式 `connect()`） |

事件日志里的类型包括：`SERVER_ON_OPEN` / `SERVER_ON_TEXT` / `SERVER_ON_BINARY` / `SERVER_ECHO` /
`SERVER_ECHO_FAIL` / `SERVER_ON_CLOSE` / `SERVER_ON_ERROR`、`CLIENT_ON_OPEN` / `CLIENT_ON_TEXT` /
`CLIENT_ON_BINARY` / `CLIENT_ON_CLOSE` / `CLIENT_ON_ERROR`，以及演示端点自身打点的
`DEMO_CLIENT_SEND` / `DEMO_SERVER_BROADCAST`。

## 现场演示脚本（约 30 秒）

1. `GET /websocket/demo/state` → `clientState = OPEN`、`clientOpen = true`、`serverSessionCount = 1`、
   `serverSessions[0].open = true`。
2. `GET /websocket/demo/echo/send?text=hello` → 日志出现 `DEMO_CLIENT_SEND` → `SERVER_ON_TEXT` → `SERVER_ECHO`
   → `CLIENT_ON_TEXT 收到文本: hello`（客户端 → 服务端 → 客户端 闭环）。
3. `GET /websocket/demo/broadcast?text=notice` → 日志出现 `DEMO_SERVER_BROADCAST` 与 `CLIENT_ON_TEXT 收到文本: notice`。
4. `GET /websocket/demo/server/stop` → 稍等 1~2 秒查 `/websocket/demo/state`：`clientState = CLOSED`、`clientOpen = false`、`serverStarted = false`，
   日志出现 `SERVER_ON_CLOSE (code=1001, reason=server going away)`、`CLIENT_ON_CLOSE (code=1001, reason=server going away)`；
   此后每次重连失败都会打一条 `CLIENT_ON_ERROR (WebSocketException ...)` 与一条 `CLIENT_ON_CLOSE (code=-1, reason=)`，
   退避从约 500 毫秒起逐次翻倍、封顶约 30 秒（无限重试、无重连回调）。
5. `GET /websocket/demo/server/start` → 稍等 1~2 秒查 `/websocket/demo/state`：客户端**自动**回到 `OPEN`，日志出现
   `SERVER_ON_OPEN`、`CLIENT_ON_OPEN`（此时 `serverSessionCount` 又是 1）。

## 配置要点

配置文件：`src/main/resources/app-config.txt`。websocket 配置只有 5 类键（其余键不会读取）：

| 键 | 值 | 说明 |
| --- | --- | --- |
| `websocket.server.port` | `18091` | 接入层**必填**键，缺失即应用启动失败 |
| `websocket.server.heartbeat-seconds` | `10` | 服务端每 10 秒发 ping 并探活；默认 `30`，`0` = 禁用 |
| `websocket.client.uri` | `ws://127.0.0.1:18091/ws` | 接入层**必填**键，须以 `ws://` 或 `wss://` 开头 |
| `websocket.client.heartbeat-seconds` | `10` | 客户端同样发 ping（控制帧不上浮为消息）；默认 `30`，`0` = 禁用 |
| `websocket.client.header.X-Demo-Client` | `aifei-websocket-demo` | 握手附加请求头的前缀键写法 |

- 心跳：两端按各自间隔发 RFC6455 ping，收到 ping 自动回 pong；`1.5 × 间隔` 内未收到 pong 判连接丢失。
  demo 用 10 秒而非默认 30 秒，便于现场确认心跳在工作。
- 自动重连**无需配置**：断线且非用户 `close()` 时库内建自动重连（约 500 毫秒起、逐次翻倍、封顶约 30 秒、
  20% 抖动、无限重试）；没有重连开关、次数上限或重连回调。

## 依赖说明

`aifei-websocket` 传输层为纯 JDK 内建实现（`java.net.Socket` / `javax.net.ssl.SSLSocket` 自实现 RFC6455），
**运行时零第三方依赖**。本 demo 因此**无需额外引入任何传输库或日志绑定**。

## 极简设计

- **只演示公共用法**：客户端与服务端均在装配入口注册，Service 用 `@Inject WebSocketClient` / `@Inject WebSocketServer` 取用；不引用内部实现，不改 `aifei-websocket`。
- **进程内回环**：同一进程起服务端与客户端，本机回环完成建连、收发、心跳、断线自动重连演示；零外部服务、零 CDN。
- **最小自写**：沿用官方同步 HIO 与 `RootPageService` 跳转页，只保留演示所需的监听器与页面；不引入额外前端构建工具。
- **配置即语义**：端口、心跳与握手附加请求头由 `app-config.txt` 的 5 类 websocket 键显式给出；心跳探测与自动重连是库的内置行为，demo 不提供开关。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
