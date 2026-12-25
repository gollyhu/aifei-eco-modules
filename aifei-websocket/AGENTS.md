# aifei-websocket 开发约束

`aifei-websocket` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`（契约、决策、验收）、`docs/testing.md`。

## 专属硬约束

- **依赖**：`cn.aifei:aifei` 为 `provided`；传输层为纯 JDK 自实现（`java.net.Socket` / `javax.net.ssl.SSLSocket` 实现 RFC6455），**不得引入任何第三方传输库**（含已删除的 `org.java-websocket:Java-WebSocket`）；消费方无需自带传输库与日志绑定；全模块禁 `org.java_websocket.*`、`java.sql.*`。
- **公共面精确 15 类型（全部在根包）**：`WebSocketClient` / `ClientListener` / `WebSocketServer` / `ServerListener` / `WebSocketSession` / `ConnectionState` / `Message` / `WebSocketConfig` / `ClientConfig` / `ServerConfig` / `MessageCodec` / `WebSocketException` / `WebSocketConnectionException` / `WebSocketCodecException` / `WebSocketUtil`；**无 `spi` 包、无传输后端 SPI**（`WebSocketProvider` / `AbstractWebSocketProvider` 已删除）；新增公共类型必须先过设计决策。公共 API 零第三方类型、零框架类型。
- **非承诺 API**：`internal` / `internal.jdk` 属非承诺 API（实现类可 `public` 但不属公共 API，消费方不得引用）；异常消息不得包含任何第三方类型名，底层异常（`IOException` / `SSLException` / 协议错误）一律包装为本模块异常类型后再上浮或交回调。
- **两个子能力**：client 与 server 独立装配、独立生命周期、不共用接口（客户端主动维持出站连接，服务端被动接收并管理会话）；传输实现唯一且内建（`internal.jdk`）——无 provider 扩展点、无注册表、无 `type` 配置；`WebSocketUtil` 与两个 `Plugin` 直接 `new` JDK 实现。

## 包边界与门禁（`ArchitectureBoundaryTest`，不得放宽）

扫描 `src/main/java` 全部 `.java`，必须在模块根目录执行：

- `org.java_websocket.*` 全模块禁止；`cn.aifei.*`（除 `cn.hg.aifei.websocket.*`）只允许在 `cn.hg.aifei.websocket.aifei`；`java.sql.*` 全模块禁止。
- `aifeiBridgePackageExists`：接入包非空且 `WebSocketClientPlugin.java` / `WebSocketServerPlugin.java` 存在；`publicSurfaceExact`：根包公共类型精确 15 个且不存在 `spi` 包。
- 不得为兼容错误用法而放宽或绕过门禁断言。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 状态迁移 | `internal.jdk.JdkWebSocketClient` / `internal.jdk.JdkWebSocketServer` |
| 指数退避 + 抖动 | `internal.Backoff`（纯函数，可独立单测） |
| 参数与配置校验 | `internal.WebSocketValidator` |
| 回调保护（异常转投 `onError`） | `internal.ListenerGuard` |
| 会话标识生成 | `internal.jdk.JdkWebSocketSession`（进程内静态原子计数） |
| 业务对象 → `Message` 编码入口 | `internal.MessageCodecs` |
| HTTP Upgrade 握手（`Sec-WebSocket-Accept` 计算） | `internal.jdk.Rfc6455Handshake` |
| RFC6455 帧编解码（掩码 / 长度 / opcode / 控制帧 / 分片聚合，上限 16 MiB → 关闭码 `1009`） | `internal.jdk.Rfc6455FrameCodec` |
| Socket 创建与连接超时、`wss` 主机名校验、地址格式化、安全关闭 | `internal.jdk.JdkSocketUtil` |
| 配置键名与解析（`Prop` → 配置对象） | `aifei.WebSocketConfigLoader`（包级私有） |

## 行为契约红线

- **状态机**：`CLOSED →（connect）CONNECTING →（握手成功）OPEN`；`OPEN →（close）CLOSING → CLOSED`；`OPEN →（对端关闭 / 传输错误 / 心跳超时）CLOSED`；状态变更必须原子。`CONNECTING` / `OPEN` / `CLOSING` 期间 `connect()` 抛 `IllegalStateException`；`CLOSED` 期间 `close()` 为无操作。
- **心跳**：RFC6455 ping/pong 控制帧由 `internal.jdk` 按 `heartbeatSeconds` 周期收发，`0` = 禁用（默认）；ping/pong 不上浮为 `Message`、不产生回调；收到 ping 自动回 pong；`1.5 × heartbeatSeconds` 内无 pong 判连接丢失并关闭。
- **自动重连（仅客户端）**：指数退避 + 抖动；重连成功复位计数；连续失败达 `maxRetries` 进入终态并触发一次 `onReconnectExhausted`，此后须再次显式 `connect()`。**用户主动 `close()` 永不触发重连**：`close()` 置标记并取消待定重连任务，标记在下次显式 `connect()` 时清除；重连执行不经传输回调线程，一律经客户端自有调度线程发起。
- **发送不排队**：`send*` / `broadcast*` 仅在 `OPEN` 时成功，否则抛 `IllegalStateException` 且消息被丢弃；不提供发送队列与背压。
- **`onClose` 恰好一次**：无论主动或异常、无论是否重连（含初始握手失败），所有连接尝试的终结都收敛到同一关闭路径，`onClose` 恰好触发一次；无可用关闭帧时 `code = -1`。
- **回调线程与重入禁忌**：客户端回调在读线程、服务端回调在各自读 / 接受线程、重连调度在客户端自有调度线程；回调内可安全 `send` / `close`，**禁止**客户端回调内 `connect()`、**禁止**服务端回调内 `server.stop()`、不得做耗时阻塞；监听器异常由 `ListenerGuard` 捕获转投 `onError`，不中断传输线程。
- **服务端会话**：`sessions()` 返回不可变快照；`broadcast*` 对已关闭 / 正在关闭会话静默跳过；`onClose` 先触发、随后注销会话；空闲回收按 `sessionIdleTimeoutSeconds`（`0` = 禁用）扫描，pong 计入活跃，最坏回收延迟约 `2 × 阈值`。
- **传输层要点**：客户端发帧必须掩码、服务端发帧不掩码；完整支持 7 / 16 / 64 位长度与 `continuation` 分片（含控制帧穿插）；分片聚合上限固定 16 MiB，超限以关闭码 1009 关闭（不新增公共配置项）；错误映射 1002 / 1007 / 1009；客户端支持 `ws` / `wss`（`wss` 必须启用主机名校验），服务端本轮仅支持 `ws`；不实现 `permessage-deflate` 与 `Sec-WebSocket-Protocol` 子协议协商。

## 验证

在 `aifei-websocket/` 根目录执行：`mvn clean verify`；单用例 `mvn test -Dtest=BackoffTest#shouldRespectJitterBounds`。公共接口契约测试以 `ClientContractTest` / `ServerContractTest` 基类承载，由唯一实现 `internal.jdk` 继承运行。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 不得恢复多后端、`type` 配置、SPI 或为单实现造抽象骨架；传输唯一实现固定在 `internal.jdk`。
- 公共面零第三方 / 零框架类型；客户端与服务端不得合并接口；新增公共类型先过设计决策。
- 心跳 / 重连默认关闭、非 `OPEN` 抛 `IllegalStateException`、无发送队列 / 背压等行为契约不得擅改；规则（帧、状态机、退避）保持唯一定义点。
- 运行时零第三方依赖、零日志绑定；不得新增 optional 第三方或引入线程 / 队列语义掩盖失败。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
