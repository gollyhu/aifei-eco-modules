# aifei-websocket 设计文档

本文是 `aifei-websocket` 契约、内部结构与设计取舍的事实来源。用法与配置示例见 [README.md](../README.md)，测试分层与用例清单见 [testing.md](testing.md)，开发约束见 [AGENTS.md](../AGENTS.md)。

## 定位与边界

`aifei-websocket` 为 aifei 应用补齐 WebSocket 双向通信能力，含两个**独立装配、独立生命周期、不共用接口**的子能力：

- **客户端**（`WebSocketClient`）：主动出站连接第三方 WebSocket 服务，收发文本 / 二进制消息；心跳与断线自动重连内建。
- **服务端**（`WebSocketServer`）：让 aifei 应用接受 WebSocket 连接、管理会话、广播消息；心跳内建。

明确不做（边界）：

- 不做发送队列、背压、投递保证与重试补偿；非 `OPEN` 发送直接失败并丢弃，缓冲与补发由业务侧表达（README「深入使用」给出可直接复制的业务示例）。
- 服务端只支持明文 `ws`（监听地址固定为通配地址，无证书 / 私钥配置），需要 TLS 时由前置代理终结；客户端支持 `ws` 与 `wss`。
- 不做 `permessage-deflate` 压缩、`Sec-WebSocket-Protocol` 子协议协商与扩展协商。
- 服务端不做空闲会话回收，由业务用 `sessions()` + 自己的活跃度判定与定时任务表达。
- 不做多后端 / SPI / 注册表 / `type` 配置：传输层唯一内建实现（纯 JDK），`WebSocketUtil` 与两个插件直接构造实现类。
- 不做鉴权、签名、重连终态与重连回调。

### 公共面收敛纪律

- 根包 `cn.hg.aifei.websocket` 的公共类型**精确 9 个**（由架构门禁 `publicSurfaceExact` 断言）；另有装配包 `cn.hg.aifei.websocket.aifei` 的两个插件类。新增、改名或删除公共类型须先过设计决策。
- 公共 API 零第三方类型、零框架类型；`cn.aifei.*` 只允许出现在 `aifei` 装配包。
- `internal` 包是实现细节，不是承诺 API：其类可以 `public`（供跨包调用），消费方不得引用。
- 不设 `spi` 包，不引入 `ServiceLoader` 或任何注册机制。

### 设计原则

- **先想怎么用，再想怎么实现**：对外只有两个可观察量——连接是否存在与 `isOpen()`；用户不需要记忆状态枚举与合法迁移顺序，`connect()` / `close()` / `start()` / `stop()` 一律幂等。
- **行为内置而非配置**：心跳默认开启（30 秒）、客户端断线自动重连且无限重试、广播自动跳过不可用会话。
- **单一关闭收敛点**：所有连接终结路径收敛到一处，保证 `onClose` 恰好一次、`reason` 永不为 `null`。
- **失败语义统一**：运行态故障只有 `WebSocketException`；参数与配置错误为 `IllegalArgumentException`；连接未就绪时发送为 `IllegalStateException`。
- **每类规则唯一定义点**：见「唯一定义点」，实现类不得复制。

## 术语

| 术语 | 含义 | 归属 |
| --- | --- | --- |
| **子能力** | `client` / `server`：模块内两个独立子能力，不共用接口 | 根包 |
| **会话** | `WebSocketSession`：服务端侧一条已建立的连接 | 根包 |
| **会话标识** | `WebSocketSession.id()`：进程内自增十进制字符串，连接存续期间稳定、不复用 | `internal.JdkWebSocketSession` |
| **连接对象** | `JdkWebSocketConnection`：一条连接的传输内核，每次建连新建、不可复用 | `internal` |
| **心跳** | RFC6455 ping / pong **控制帧**，两端按 `heartbeat-seconds` 自动收发；不上浮为消息、不产生回调 | `internal.JdkWebSocketConnection` |
| **探活超时** | `1.5 × heartbeat-seconds` 内未收到 pong 即判定连接丢失并收敛 | `internal.JdkWebSocketConnection` |
| **自动重连** | 客户端在连接终结且用户未 `close()` 时按退避无限重试 | `internal.JdkWebSocketClient` |
| **无关闭帧** | 连接终结时没有可用关闭帧（对端断开、握手失败、心跳超时等），回调 `code = -1` | 关闭收敛 |
| **用户关闭标记** | 客户端 `close()` 置位、`connect()` 清除的标记，置位期间不安排自动重连 | `internal.JdkWebSocketClient` |

## 公共接口

### 类型清单

| 类型 | 形态 | 职责 |
| --- | --- | --- |
| `WebSocketClient` | 接口 | 客户端：建连、关闭、收发、是否可收发 |
| `ClientListener` | 接口（5 个 `default` 方法） | 客户端回调：建连、文本、二进制、关闭、故障 |
| `WebSocketServer` | 接口 | 服务端：启停、状态、端口、会话快照、广播 |
| `ServerListener` | 接口（5 个 `default` 方法） | 服务端回调：会话打开、文本、二进制、会话关闭、故障 |
| `WebSocketSession` | 接口 | 会话：标识、远端地址、是否可收发、发送、关闭 |
| `ClientConfig` | `final` 类，静态工厂 + 链式 setter | 客户端配置：目标地址、心跳间隔、握手附加请求头 |
| `ServerConfig` | `final` 类，静态工厂 + 链式 setter | 服务端配置：监听端口、心跳间隔 |
| `WebSocketException` | `RuntimeException` 子类 | 唯一运行态故障类型 |
| `WebSocketUtil` | `final` 类，私有构造，纯静态 | 程序化创建客户端 / 服务端实例 |

装配包 `cn.hg.aifei.websocket.aifei`：`WebSocketClientPlugin`、`WebSocketServerPlugin`（两个 `Plugin` 实现）。

### WebSocketClient

| 方法 | 契约 |
| --- | --- |
| `connect()` | 异步发起建连，不阻塞调用方；已有连接对象（建连中 / `OPEN` / 关闭中）时为无操作、不抛异常；发起前取消待定重连并清除用户关闭标记与退避计数 |
| `close()` | 关闭当前连接（发关闭帧 `1000`、原因 `""`）并取消待定重连；置用户关闭标记，此后不再自动重连直到再次 `connect()`；无连接对象时只置标记；幂等 |
| `send(String text)` / `send(byte[] bytes)` | 仅 `isOpen()` 时成功；`null` 抛 `IllegalArgumentException`；非 `OPEN` 抛 `IllegalStateException` 且消息丢弃（不排队）；写出失败抛 `WebSocketException` |
| `isOpen()` | 当前连接已 `OPEN` 且可收发 |

### ClientListener

所有方法均为 `default` 空实现，监听器按需覆写任意方法。

| 回调 | 契约 |
| --- | --- |
| `onOpen()` | 每次建连成功（含自动重连成功）触发一次；回调时连接已 `OPEN`，可直接 `send` |
| `onText(String text)` | 收到一条完整文本消息（分片已聚合、UTF-8 已校验）；连接已收敛时不上浮 |
| `onBinary(byte[] bytes)` | 收到一条完整二进制消息（分片已聚合）；连接已收敛时不上浮 |
| `onClose(int code, String reason)` | 每次连接尝试的终结恰好触发一次；`reason` 永不为 `null`（无原因时为 `""`）；没有可用关闭帧时 `code = -1`；回调时 `isOpen()` 为 `false` |
| `onError(Throwable error)` | 运行态故障；`error` 一律为 `WebSocketException`（底层异常作为 cause） |

### WebSocketServer

| 方法 | 契约 |
| --- | --- |
| `start()` | 绑定 `config.port()` 并开始接受连接；已启动时为无操作；绑定失败抛 `WebSocketException` |
| `stop()` | 停止接受连接、释放监听端口、等待接受线程退出（至多 1000 毫秒），并向每个会话发关闭帧 `1001`、原因 `server going away`；未启动时为无操作；幂等 |
| `isStarted()` | 已启动且未停止 |
| `port()` | 实际绑定端口；未启动时为 `0`（配置 `0` 时由系统分配随机端口） |
| `sessions()` | 当前已登记会话的不可变快照，按登记顺序 |
| `broadcast(String text)` / `broadcast(byte[] bytes)` | 向全部会话发送；`null` 抛 `IllegalArgumentException`；非 `OPEN` 会话静默跳过；单个会话发送失败被跳过，不中断其余会话 |

### ServerListener

| 回调 | 契约 |
| --- | --- |
| `onOpen(WebSocketSession session)` | 握手完成、会话登记入册后触发；回调时会话已 `OPEN`，且已在 `sessions()` 快照内 |
| `onText(WebSocketSession session, String text)` | 收到该会话的一条完整文本消息 |
| `onBinary(WebSocketSession session, byte[] bytes)` | 收到该会话的一条完整二进制消息 |
| `onClose(WebSocketSession session, int code, String reason)` | 会话终结恰好一次；回调时会话仍在 `sessions()` 快照内，可读 `id()` 与 `remoteAddress()`；回调结束后会话从会话表移除 |
| `onError(WebSocketSession session, Throwable error)` | 会话级故障携带会话；服务器级故障（握手失败、接受异常）`session` 为 `null`；`error` 一律为 `WebSocketException` |

### WebSocketSession

| 方法 | 契约 |
| --- | --- |
| `id()` | 会话标识：进程内自增十进制字符串，不复用；`onClose` 回调内仍可读 |
| `remoteAddress()` | 对端地址，形如 `host:port`；不可用时为 `null`；`onClose` 回调内仍可读 |
| `isOpen()` | 会话已建立且可收发 |
| `send(String text)` / `send(byte[] bytes)` | 与客户端 `send` 同语义：非 `OPEN` 抛 `IllegalStateException` 且消息丢弃；`null` 抛 `IllegalArgumentException`；写出失败抛 `WebSocketException` |
| `close()` | 关闭该会话（发关闭帧 `1000`、原因 `""`）；幂等 |

### ClientConfig

- `of(String uri)`：唯一创建入口；`uri` 为 `null` 或空白抛 `IllegalArgumentException`；协议（`ws://` / `wss://`）在创建客户端实例（`WebSocketUtil.createClient`）时校验。
- `uri()`：目标地址。
- `heartbeatSeconds()`：心跳间隔（秒），**默认 `30`**，`0` 表示禁用。
- `setHeartbeatSeconds(int seconds)`：值域 `[0, 2147483]`，越界抛 `IllegalArgumentException`；返回本对象。
- `headers()`：握手附加请求头的只读视图（不为 `null`）。
- `setHeaders(Map<String, String> headers)`：做副本保存；`headers` 为 `null`、头名或头值为 `null`、头名含 `:`、头名或头值含 CR / LF 均抛 `IllegalArgumentException`；返回本对象。
- 默认值只在本类定义，配置读取方不重复声明。

### ServerConfig

- `of(int port)`：唯一创建入口；`port` 取值 `[0, 65535]`，`0` 表示由系统分配随机端口；越界抛 `IllegalArgumentException`。
- `port()`：监听端口。
- `heartbeatSeconds()`：心跳间隔（秒），**默认 `30`**，`0` 表示禁用。
- `setHeartbeatSeconds(int seconds)`：值域 `[0, 2147483]`，越界抛 `IllegalArgumentException`；返回本对象。
- 监听地址固定为通配地址，不提供 host、TLS、空闲超时等字段。

### WebSocketException

唯一异常类型，`RuntimeException` 子类，构造器为 `WebSocketException(String message)` 与 `WebSocketException(String message, Throwable cause)`。运行态故障（建连 / 握手失败、写出失败、心跳超时、端口绑定失败、停止时等待被中断）一律以本类型上抛或经 `onError` 回调，底层异常作为 cause；异常消息不包含第三方类型名。

### WebSocketUtil

- `createClient(ClientConfig config, ClientListener listener)`：参数 `null` 或 `config` 的目标地址协议不是 `ws://` / `wss://` 抛 `IllegalArgumentException`；返回初始未连接的客户端实例，不自动 `connect()`。
- `createServer(ServerConfig config, ServerListener listener)`：参数 `null` 抛 `IllegalArgumentException`；返回初始未启动的服务端实例，不自动 `start()`。
- 两个方法直接构造内建实现，不经任何注册表或 provider。

## 配置模型

配置只在 `aifei` 装配包读取（`WebSocketConfigLoader`），定义点恰好 5 个；配置对象默认值只在 `ClientConfig` / `ServerConfig` 定义，未配置的键不改动配置对象。键名与格式属契约，不得更改。

| 配置键 | 必填 | 未配置时 | 规范 |
| --- | --- | --- | --- |
| `websocket.client.uri` | 是 | 启动失败 | 目标地址；缺失抛 `websocket config invalid: websocket.client.uri=, reason=value is required` |
| `websocket.client.heartbeat-seconds` | 否 | 沿用默认 `30` | 心跳间隔（秒），`0` 禁用；非整数或越界即启动失败 |
| `websocket.client.header.<name>` | 否 | 无附加请求头 | 握手附加请求头，`<name>` 为前缀后的非空段；可多行；取值非 `null` 才收集 |
| `websocket.server.port` | 是 | 启动失败 | 监听端口（`0` 为随机端口）；缺失抛同格式错误 |
| `websocket.server.heartbeat-seconds` | 否 | 沿用默认 `30` | 心跳间隔（秒），`0` 禁用；非整数或越界即启动失败 |

校验与错误：

- 必填键缺失与整数键非整数由读取方抛 `IllegalArgumentException`，消息格式为 `websocket config invalid: <键>=<值>, reason=<原因>`，`reason` 取 `value is required` / `must be an integer`。
- 取值本身非法（地址空白、地址协议不符、端口越界、心跳越界）由 `ClientConfig` / `ServerConfig` / 客户端构造期校验抛 `IllegalArgumentException`（如 `heartbeatSeconds must be in [0, 2147483] but was ...`、`uri must start with ws:// or wss:// but was ...`）。
- 上述异常都自 `Plugin.start()` 抛出，表现为应用启动失败，不会注册半成品实例。
- 前置空值校验：配置读取的 `prop`、两个插件构造器的 `prop` 与 `listener` 为 `null` 时抛 `IllegalArgumentException`。

## 装配与生命周期

### aifei 应用：两个插件

- `WebSocketClientPlugin(Prop prop, ClientListener listener)` 与 `WebSocketServerPlugin(Prop prop, ServerListener listener)` 是 `cn.aifei.core.Plugin` 实现，**各只有一个两参数构造器**（监听器是对象引用，配置里表达不了，故经构造器传入）。构造期只做非空校验并持有引用。
- `start()`（`synchronized`，幂等）：已持有实例则直接返回；否则依次执行「读取 `Prop` 得到配置对象 → `WebSocketUtil.create*` → `connect()` / `start()` → `AopKit.get().addSingletonObject(WebSocketClient.class | WebSocketServer.class, 实例)`」。任一步失败都抛出异常，不注册单例。
- `stop()`（`synchronized`，幂等）：未持有实例则直接返回；否则客户端调 `close()`、服务端调 `stop()`。实例引用保留，重复 `stop()` 为无操作。
- 应用侧通过 `@Inject WebSocketClient` / `@Inject WebSocketServer` 取用装配入口注册的单例；客户端单例在插件 `start()` 内已发起建连（异步）。
- 需要多条出站连接或多个监听端口时，用 `WebSocketUtil` 自建实例并自行持有引用；它们与插件注册的单例互不影响。

### 服务顺序

插件按注册顺序 `start()`。同进程回环（如 demo）须先注册服务端插件、再注册客户端插件，使客户端首次建连即能成功；顺序相反时首次建连失败会进入自动重连，服务端启动后仍会连上。

## 行为契约

### 连接状态机（内部）

- 状态是 `internal.JdkWebSocketConnection` 的**私有枚举** `State { CONNECTING, OPEN, CLOSING, CLOSED }`，不对外暴露，也没有公共状态类型。
- 对外可观察量只有两个：连接对象是否存在（客户端 `connection == null` 即未连接）与 `isOpen()`（连接状态为 `OPEN`）。
- 迁移：`CONNECTING → OPEN`（握手成功）；`CONNECTING → CLOSED`（建连 / 握手失败，或建连期间被关闭；不写关闭帧，按无关闭帧收敛）；`OPEN → CLOSING → CLOSED`（本端关闭或故障收敛）；`OPEN → CLOSED`（对端关闭帧、读循环结束、协议错误、心跳超时）；`CLOSING` / `CLOSED` 时再 `close` 为无操作。
- 状态迁移在连接状态锁内完成；数据帧、控制帧与关闭帧的写出共用同一写锁，保证帧边界不交错。

### 幂等语义

| 入口 | 幂等行为 |
| --- | --- |
| `client.connect()` | 已有连接对象（任何状态，含建连中与关闭中）时无操作；否则取消待定重连、清用户关闭标记与退避计数、新建连接对象并异步建连 |
| `client.close()` | 置用户关闭标记、取消待定重连、关闭当前连接；无连接对象时只置标记；重复调用无副作用 |
| `server.start()` | 已启动时无操作；启停由独立生命周期锁串行化 |
| `server.stop()` | 未启动时无操作；重复调用无副作用 |
| `session.close()` / 连接关闭 | `CLOSING` / `CLOSED` 时无操作 |

`client.close()` 同步收敛：返回时当前连接已终结、连接对象引用已清空（`onClose` 在调用线程内已触发一次），因此随后 `connect()` 会新建连接。

### 关闭收敛与 onClose

`finish(code, reason)` 是连接终结的唯一收敛点：置 `CLOSED`、释放套接字与心跳任务，并在「已上报」标记保护下触发恰好一次关闭回调。各关闭来源与上报值：

| 关闭来源 | 关闭帧 | 回调 `(code, reason)` |
| --- | --- | --- |
| `client.close()` | `1000`，`""` | `(1000, "")` |
| `session.close()` | `1000`，`""` | `(1000, "")` |
| `server.stop()` 关闭在册会话 | `1001`，`server going away` | `(1001, "server going away")` |
| 对端关闭帧（含关闭码） | 回显同码、空原因 | 对端 code / reason |
| 对端关闭帧（无关闭码） | 回显空载荷 | `(-1, "")` |
| 对端直接断开、读循环 EOF、建连 / 握手失败、心跳超时、传输故障 | 不发关闭帧 | `(-1, "")` |
| 协议错误 `1002` / 非法 UTF-8 `1007` / 聚合超限 `1009` | 发出对应码 | 对应码，`""` |

- `reason` 在收敛点归一：来源传 `null` 时回调侧收到 `""`。
- 故障收敛（`fail`）：先以 `WebSocketException` 触发 `onError`；若连接已 `OPEN` 且映射出关闭码（`1002` / `1007` / `1009`）则发关闭帧，再 `finish` 上报；连接已在 `CLOSING` / `CLOSED` 或已上报时不再上报（本端关闭后不重复回调）。
- 关闭回调前已释放套接字与心跳，但保留套接字引用：`session.remoteAddress()` 在 `onClose` 回调内仍可读。

### 心跳

- 客户端与服务端连接共用同一实现，周期为 `heartbeat-seconds`；`0` 禁用；默认由配置对象给出 `30`。
- 启用心跳时按 200 毫秒节拍检查：距上次发 ping 达到周期则写出一次空载荷 ping；`now - lastPong > 1.5 × 周期` 判连接丢失，走故障收敛（`onError(WebSocketException("heartbeat timeout: no pong received"))` → `onClose(-1, "")`）。
- 收到 ping 自动回 pong（回显原载荷）；收到 pong 刷新最近 pong 时间；ping / pong 不上浮为消息、不产生 `onText` / `onBinary` 回调。
- 心跳在连接 `OPEN` 后启动（客户端握手成功、服务端会话登记后），关闭时取消。
- 心跳超时后客户端（未被用户 `close()` 时）按自动重连策略继续尝试。

### 内置自动重连（仅客户端）

- 触发条件：连接终结且用户未调用 `close()`；`connect()` 与 `close()` 会取消待定重连。
- 退避：`Backoff.delayMillis(attempt, r) = min(500ms × 2^(attempt-1), 30s) × (1 - 0.2 + 0.4r)`，`r ∈ [0, 1)` 由 `ThreadLocalRandom` 给出。即首次约 400~600 毫秒、逐次翻倍、基值封顶 30 秒（约 24~36 秒）。
- **无限重试**：无次数上限、无终态、无重连回调；每次重连失败表现为一次 `onError(WebSocketException)` + 一次 `onClose(-1, "")`。
- 计数：每次安排重连前自增；任一连接建连成功即复位为 0。
- 调度：在类级单线程守护调度器上安排，不在收发线程内发起重连；调度任务执行时若用户已 `close()` 或已有连接对象则放弃。
- 重连期间不缓存、不重放消息（发送不排队）。

### 会话与广播

- 登记：服务端握手校验通过、回 101 后创建会话对象（`id` 由进程级原子计数自增），先登记入表再触发 `onOpen`（因此 `onOpen` 中 `sessions()` 已含本会话），随后启动读循环与心跳。
- 会话表按登记顺序保存在链式映射中，由会话锁保护；`sessions()` 返回不可变快照，持锁期间不做 I/O 与回调。
- 注销：会话终结时先触发 `onClose`（此时仍在表内），再从表移除。
- 广播：遍历会话快照，跳过非 `OPEN` 会话，单会话发送异常被跳过；`null` 参数抛 `IllegalArgumentException`。
- 服务端停止：置停止状态、关闭监听套接字、等待接受线程退出（至多 1000 毫秒，被中断时恢复中断位并抛 `WebSocketException`），再对快照中的每个会话发起 `1001 server going away` 关闭（关闭回调在 `stop()` 的调用线程内执行）。
- 服务端不做空闲回收。

### 发送语义

- 仅 `OPEN` 可发：数据帧在写锁内编码、写出并立即刷新。
- 非 `OPEN`（含无连接对象）时 `send` 抛 `IllegalStateException`，消息丢弃、不排队、不补发；`send` 不做连接等待。
- `null` 参数抛 `IllegalArgumentException`；写出 `IOException` 包装为 `WebSocketException("failed to send frame", cause)`。
- 控制帧（pong、心跳 ping、关闭回显）写出失败被忽略（尽力而为），由读循环或心跳探活收敛连接。
- 帧掩码：客户端发出的帧必须掩码，服务端发出的帧不得掩码。

### 异常模型

| 异常 | 产生位置 | 语义 |
| --- | --- | --- |
| `IllegalArgumentException` | 构造器、`ClientConfig` / `ServerConfig` 的 `of` / `set*`、`WebSocketUtil.create*`、`send(null)` / `broadcast(null)`、配置读取 | 参数或配置非法 |
| `IllegalStateException` | `client.send`、`session.send`（`broadcast` 内单会话发送遇到时跳过） | 连接非 `OPEN`（消息丢弃） |
| `WebSocketException` | `server.start()` 绑定失败、`server.stop()` 等待被中断、发送写出失败、连接故障（经 `onError`） | 运行态故障 |

- `onError` 的 `error` 一律为 `WebSocketException`，非该类型的底层异常（`IOException`、协议错误等）统一包装为 `WebSocketException` 并以 cause 携带。
- 回调抛出的任何异常由 `ListenerGuard` 捕获并转投 `onError`；`onError` 自身再抛错被吞掉（它是最末端的故障出口，保护传输线程）。

### 线程模型

全部工作线程为守护线程：

| 线程名 | 数量 | 职责 |
| --- | --- | --- |
| `aifei-websocket-client-N` | 每条客户端连接 | 建连 → 握手 → `onOpen` → 读循环（同一线程顺序执行） |
| `aifei-websocket-reconnect-N` | 进程级 1 个（类级调度器，永不关闭） | 重连调度 |
| `aifei-websocket-accept` | 每个服务端实例 | 接受连接循环 |
| `aifei-websocket-connection-<port>` | 每条入站连接 | 握手、建会话、启动读循环 |
| `aifei-websocket-reader-N` | 每条服务端连接 | 读循环 |
| `aifei-websocket-heartbeat-N` | 进程级 2 个（调度 1 个 + 写出 1 个） | 心跳节拍检查（200 毫秒固定延迟）与 ping 写出 |

- 回调线程：客户端回调在建连 / 读线程；服务端 `onOpen` 在连接初始化线程，`onText` / `onBinary` 在读线程，`onClose` 在触发关闭的线程（读线程、`stop()` 调用线程或心跳线程）；`client.close()` 触发的 `onClose` 在调用线程。
- 锁：连接状态锁与写锁分离（写锁只包住单帧写出）；服务端生命周期锁与会话锁分离，避免停止时等待关闭回调与会话登记成环。持锁不做 I/O、不回调。
- 回调内允许：`send`、`close`、客户端回调内 `connect()`（只新建连接对象并启动新线程，不阻塞）。
- 回调内禁止：耗时阻塞（会挡住同线程后续收发）；服务端回调内调用 `server.stop()`（停止流程等待会话关闭与接受线程，会与回调线程成环）。
- `ListenerGuard` 保证监听器异常不中断传输线程。

### 传输层（RFC6455）

- **握手**：客户端生成 16 字节随机 Key（Base64），发送 `GET <target> HTTP/1.1` + `Host` + `Upgrade: websocket` + `Connection: Upgrade` + `Sec-WebSocket-Key` + `Sec-WebSocket-Version: 13` + 配置的附加请求头；服务端校验方法为 `GET`、`Upgrade` 含 `websocket`、`Connection` 含 `Upgrade`、版本为 `13`、存在非空 Key，通过则回 `101 Switching Protocols` 与 `Sec-WebSocket-Accept`，否则回 `400 Bad Request` 并关闭连接；客户端校验状态为 `101` 且 `Sec-WebSocket-Accept` 与本地计算值一致。`Sec-WebSocket-Accept = Base64(SHA-1(key + GUID))`，`GUID = 258EAFA5-E914-47DA-95CA-C5AB0DC85B11`，摘要用 JDK `MessageDigest`（SHA-1）。握手头块（单行与整块）上限 16384 字节；头名按小写建索引、大小写不敏感取值。
- **帧**：opcode 支持 `0x0` 延续、`0x1` 文本、`0x2` 二进制、`0x8` 关闭、`0x9` ping、`0xA` pong；长度为 7 位（≤125）/ 16 位（≤65535）/ 64 位三档；控制帧载荷 ≤125 字节且必须 FIN；客户端发出的帧必须掩码、服务端发出的帧不得掩码，读方向不符合即协议错误。
- **分片**：文本 / 二进制首帧加延续帧序列聚合，控制帧可穿插在分片序列中间（先于聚合处理）；聚合上限 16 MiB，超出以 `1009` 关闭；延续帧无起始帧、分片未结束又起始新数据帧均为协议错误 `1002`。
- **文本**：按 UTF-8 严格解码，非法序列以 `1007` 关闭。
- **关闭帧**：载荷为 2 字节大端关闭码 + UTF-8 原因；原因超过 123 字节时截断（关闭载荷总长上限 125）；空载荷视为无关闭码（`-1`）。
- **客户端地址与 TLS**：`ws` / `wss` 默认端口 80 / 443，路径缺省 `/`，保留 query；非默认端口时 `Host` 头带 `:port`；`wss` 使用 `SSLSocket` 并启用 HTTPS 端点主机名校验（`SSLParameters#setEndpointIdentificationAlgorithm("HTTPS")` + `startHandshake()`）；建连超时 5000 毫秒；连接建立后开启 `TCP_NODELAY`。

## 内部结构与文件清单

### 根包 `cn.hg.aifei.websocket`（9 个文件）

| 文件 | 职责 |
| --- | --- |
| `WebSocketClient.java` | 客户端接口 |
| `ClientListener.java` | 客户端回调接口（全 `default`） |
| `WebSocketServer.java` | 服务端接口 |
| `ServerListener.java` | 服务端回调接口（全 `default`） |
| `WebSocketSession.java` | 会话接口 |
| `ClientConfig.java` | 客户端配置与默认心跳 30 秒 |
| `ServerConfig.java` | 服务端配置与默认心跳 30 秒 |
| `WebSocketException.java` | 唯一运行态异常 |
| `WebSocketUtil.java` | 程序化工厂 |

### `cn.hg.aifei.websocket.internal`（10 个文件）

| 文件 | 职责 |
| --- | --- |
| `WebSocketValidator.java` | 参数与配置值校验（心跳、URI、协议前缀、端口、请求头） |
| `Backoff.java` | 重连退避常量与计算（纯函数、无溢出） |
| `ListenerGuard.java` | 客户端 / 服务端回调调用保护，异常转投 `onError` |
| `JdkSocketUtil.java` | Socket 创建与连接超时、`wss` 主机名校验、地址格式化、安全关闭 |
| `Rfc6455Handshake.java` | 握手读写与校验、`Sec-WebSocket-Accept` 计算；内部类 `Request` / `Response` |
| `Rfc6455FrameCodec.java` | 帧编解码、opcode 与关闭码常量、关闭载荷、严格 UTF-8；内部类 `Frame` / `ProtocolException` |
| `JdkWebSocketConnection.java` | 连接内核（两端共用）：状态机、读循环、分片聚合、心跳、关闭收敛；私有枚举 `State` |
| `JdkWebSocketClient.java` | 客户端实现：连接对象管理、发送前置校验、内置自动重连、事件入口 |
| `JdkWebSocketServer.java` | 服务端实现：接受循环、会话表、广播、启停；内部类 `ConnectionInitializer` |
| `JdkWebSocketSession.java` | 会话实现：会话标识生成、委托连接对象收发与关闭 |

### `cn.hg.aifei.websocket.aifei`（3 个文件）

| 文件 | 职责 |
| --- | --- |
| `WebSocketConfigLoader.java` | 包级私有；5 个配置定义点的键名、解析与错误格式 |
| `WebSocketClientPlugin.java` | 客户端装配插件：解析配置 → 创建 → `connect()` → 注册 `@Inject` 单例 |
| `WebSocketServerPlugin.java` | 服务端装配插件：解析配置 → 创建 → `start()` → 注册 `@Inject` 单例 |

### 包边界与门禁

`src/test/java/cn/hg/aifei/websocket/ArchitectureBoundaryTest.java` 扫描 `src/main/java` 全部 `.java`（依赖面与协议保留项另读 `pom.xml` 与对应源文件；因此必须在模块根目录执行），断言 10 条且不得放宽：

1. `noJavaWebsocketReference`：全模块不出现 `org.java_websocket`；
2. `frameworkOnlyInBridgePackage`：`import cn.aifei.*`（除 `cn.hg.aifei.websocket.*`）只允许出现在 `cn/hg/aifei/websocket/aifei/`；
3. `noSqlReference`：全模块不出现 `import java.sql.`；
4. `aifeiBridgePackageExists`：接入包存在且含 `WebSocketClientPlugin.java` / `WebSocketServerPlugin.java`；
5. `publicSurfaceExact`：根包公共类型精确 9 个、名单固定，且不存在 `spi` 包；
6. `singleExceptionType`：根包只有 `WebSocketException.java` 一个异常类型；
7. `internalPackageFlattened`：`internal` 为单层包且非空，不存在 `internal.jdk` 子包；
8. `legacyTypesRemoved`：已删除的 7 个历史类型文件不再出现；
9. `noAifeiToolsOrTransportDependency`：`pom.xml` 不含 `aifei-tools` 与 `java-websocket`；
10. `wssHostnameVerificationRetained`：`JdkSocketUtil` 保留 `setEndpointIdentificationAlgorithm("HTTPS")`。

## 唯一定义点

| 规则 | 唯一定义点 |
| --- | --- |
| 参数与配置值校验（心跳区间、URI、协议前缀、端口、请求头） | `internal.WebSocketValidator` |
| 重连退避的初始值、上限、抖动比例与计算 | `internal.Backoff` |
| 回调异常隔离与转投 `onError` | `internal.ListenerGuard` |
| 5 个配置键名、解析与配置错误消息格式 | `aifei.WebSocketConfigLoader` |
| 心跳默认值 30 秒 | `ClientConfig` / `ServerConfig`（各自定义，读取方不重复） |
| 连接状态迁移与统一关闭收敛 | `internal.JdkWebSocketConnection`（`finish` / `fail`） |
| 「未连接」表达、用户关闭标记与重连调度 | `internal.JdkWebSocketClient` |
| 服务端会话表登记 / 注销、启停与广播跳过规则 | `internal.JdkWebSocketServer` |
| 会话标识生成 | `internal.JdkWebSocketSession` |
| `Sec-WebSocket-Accept` 计算与握手校验项 | `internal.Rfc6455Handshake` |
| 帧编解码、opcode、长度边界、关闭码、关闭载荷与严格 UTF-8 | `internal.Rfc6455FrameCodec` |
| Socket 创建 / 连接超时 / `wss` 主机名校验 / 地址格式化 / 关闭 | `internal.JdkSocketUtil` |
| 装配入口次序（读配置 → 创建 → 启动 → 注册单例） | `aifei.WebSocketClientPlugin` / `aifei.WebSocketServerPlugin` |

## Maven 依赖

- 子模块不设 parent，通过 `dependencyManagement` 导入根 `aifei-eco-bom`（`<aifei.eco.bom.version>`）统一版本。
- 依赖恰两条：`cn.aifei:aifei`（`provided`，消费方应用自带，不向下游传递）与 `junit:junit`（`test`）。
- **运行时零第三方依赖**：传输层只用 JDK（`java.net.Socket` / `javax.net.ssl.SSLSocket` / `MessageDigest` / `Base64`），不引传输库、不引日志绑定、不引 `aifei-tools`。
- Java 8 基线（`source` / `target` 均为 `1.8`）。
- 发布：`central-release` profile 绑定 `maven-gpg-plugin`（`verify` 阶段签名）与 `central-publishing-maven-plugin`（`autoPublish=false`、`waitUntil=validated`、发布服务器 id 取自 `central.publishing.server.id`）；`distributionManagement` 只声明 `central-portal-snapshots` 快照仓库，release 由 central-publishing 插件以 bundle 提交，不经 `maven-deploy-plugin`。元数据（licenses / organization / developers / scm）在 `pom.xml` 内声明，许可证与仓库根 `LICENSE` 一致（Apache License 2.0）。
- 消费方除 `cn.aifei:aifei` 外无需自带任何依赖。

## 验收与约束说明

- 验证在 `aifei-websocket` 模块根目录执行：`mvn clean verify`（必须 0 failure / 0 error）。架构门禁 `ArchitectureBoundaryTest` 依赖相对路径扫描源码，必须在模块目录内执行；用例总数与严格度登记见 [本地验证与发布](../../docs/本地验证与发布.md)。
- 公共行为改动必须同步本文件与 [README.md](../README.md)，并补齐对应测试；测试分层、用例清单与契约测试机制以 [testing.md](testing.md) 为准。
- 门禁断言不得删除、放宽或绕过；公共类型数量、包边界、依赖 scope 的变更须先过设计决策。
- 改动前必读项与约束红线见模块 [AGENTS.md](../AGENTS.md)。

## 极简设计取舍

- **公共面 9 类型 + 2 装配入口**：消息回调直接以 `String` / `byte[]` 表达，不设消息对象（`Message`）与编解码器抽象（`MessageCodec`）；连接状态机内部化，不暴露状态枚举（`ConnectionState`）；异常只留 `WebSocketException` 一个类型。
- **回调与参数收敛**：客户端监听器只有 `onOpen` / `onText` / `onBinary` / `onClose(code, reason)` / `onError`；服务端监听器为对应的会话版；`onClose` 不带 `remote` 参数（`reason` 永不为 `null`，无关闭帧 `code = -1`）；全部方法 `default`，最小监听器只覆写需要的方法；监听器不设生命周期回调（无 `onStart` / `onStop`），也没有任何重连回调。
- **行为内置**：心跳默认开启（30 秒）、客户端断线自动重连且无限重试（退避常量固定于 `internal.Backoff`，20% 抖动）；配置面收敛到 5 个定义点，不提供自动重连开关、重试次数、退避参数、连接超时、会话空闲超时、监听地址与后端类型等配置项。
- **关闭与启停幂等**：`connect()` / `close()` / `start()` / `stop()` 重复调用无副作用；`close()` 只留无参形式，关闭码由本端按场景决定（本端 `1000`、服务端停止 `1001`）。
- **服务端不做空闲回收**：业务用 `sessions()` 快照 + 自己的活跃度判定与定时任务表达，库内不引入「活跃度」概念与扫描线程。
- **无发送队列**：非 `OPEN` 发送直接失败，缓冲与重放在业务侧用一个队列加 `onOpen` 冲刷表达。
- **唯一传输实现**：无 provider、注册表、`type` 配置与 SPI；需要多条连接或多个监听端口时用 `WebSocketUtil` 新建实例。
- **规则单点**：校验、退避、回调保护、握手、帧编解码、关闭收敛、会话标识、配置读取各只有一处定义，见「唯一定义点」。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
