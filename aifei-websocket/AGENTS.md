# aifei-websocket 开发约束

`aifei-websocket` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、决策、验收）、`docs/testing.md`。

## 专属硬约束

- **依赖**：依赖恰两条——`cn.aifei:aifei` 为 `provided`（消费方自带）、`junit:junit` 为 `test`；**运行时零第三方依赖**，不得引入任何第三方传输库（含已删除的 `org.java-websocket:Java-WebSocket`）、日志绑定或 `aifei-tools`（握手 SHA-1 用 JDK `MessageDigest`）；全模块禁 `org.java_websocket.*`、`java.sql.*`。
- **公共面精确 9 类型（全部在根包）**：`WebSocketClient` / `ClientListener` / `WebSocketServer` / `ServerListener` / `WebSocketSession` / `ClientConfig` / `ServerConfig` / `WebSocketException` / `WebSocketUtil`；装配包 `cn.hg.aifei.websocket.aifei` 仅两个插件 `WebSocketClientPlugin` / `WebSocketServerPlugin` 与包级私有 `WebSocketConfigLoader`。**无 `spi` 包、无传输后端 SPI、无注册表与 `type` 配置**；公共 API 零第三方类型、零框架类型；新增、改名或删除公共类型必须先过设计决策。
- **非承诺 API**：`internal` 包（10 个实现类）与 `aifei` 装配包（两个插件 + 包级私有配置读取器）不属公共 API；实现类可声明为 `public` 供跨包调用，但消费方不得依赖；异常消息不得包含任何第三方类型名，底层异常（`IOException` / `SSLException` / 协议错误）一律包装为 `WebSocketException` 后再上浮或交回调。
- **两个子能力**：client 与 server 独立装配、独立生命周期、不共用接口；传输实现唯一且内建（`internal` 下的 `Jdk*`），`WebSocketUtil` 与两个插件直接 `new` 实现类，不得为单实现加 provider 抽象。
- **配置定义点恰 5 个**（不得增减或改名）：`websocket.client.uri`、`websocket.client.heartbeat-seconds`、`websocket.client.header.<name>`、`websocket.server.port`、`websocket.server.heartbeat-seconds`；默认值（心跳 `30`、端口 `0` 随机、无附加请求头）只在 `ClientConfig` / `ServerConfig` 定义，读取方不重复声明。
- **装配入口**：两个 `Plugin` 各只有一个两参数构造器 `(Prop, Listener)`；构造期只校验非空并持有引用，`start()` 内完成「读配置 → 创建 → `connect()` / `start()` → `AopKit` 注册单例」，`start()` / `stop()` 幂等。

## 包边界与门禁（`ArchitectureBoundaryTest`，不得放宽）

扫描 `src/main/java` 全部 `.java`（依赖面与协议保留项另读 `pom.xml` 与对应源文件），必须在模块根目录执行：

- `noJavaWebsocketReference`：全模块不出现 `org.java_websocket`。
- `frameworkOnlyInBridgePackage`：`import cn.aifei.*`（除 `cn.hg.aifei.websocket.*`）只允许出现在 `cn/hg/aifei/websocket/aifei/`。
- `noSqlReference`：全模块不出现 `import java.sql.`。
- `aifeiBridgePackageExists`：接入包存在且含 `WebSocketClientPlugin.java` / `WebSocketServerPlugin.java`。
- `publicSurfaceExact`：根包公共类型精确 9 个、名单固定，且不存在 `spi` 包。
- `singleExceptionType`：根包只有 `WebSocketException.java` 一个异常类型。
- `internalPackageFlattened`：`internal` 为单层包且非空，不存在 `internal.jdk` 子包。
- `legacyTypesRemoved`：已删除的 7 个历史类型文件不再出现。
- `noAifeiToolsOrTransportDependency`：`pom.xml` 不含 `aifei-tools` 与 `java-websocket`。
- `wssHostnameVerificationRetained`：`JdkSocketUtil` 保留 `setEndpointIdentificationAlgorithm("HTTPS")`。

不得为兼容错误用法而放宽或绕过门禁断言。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 参数与配置值校验（心跳区间 / URI / 协议前缀 / 端口 / 请求头） | `internal.WebSocketValidator` |
| 重连退避常量与计算（500 毫秒起、翻倍、封顶 30 秒、20% 抖动） | `internal.Backoff`（纯函数，可独立单测） |
| 回调保护（异常转投 `onError`） | `internal.ListenerGuard` |
| 5 个配置键名、解析与配置错误消息格式 | `aifei.WebSocketConfigLoader`（包级私有） |
| 心跳默认值 30 秒 | `ClientConfig` / `ServerConfig` |
| 连接状态迁移与统一关闭收敛（`finish` / `fail`） | `internal.JdkWebSocketConnection` |
| 「未连接」表达、用户关闭标记与重连调度 | `internal.JdkWebSocketClient` |
| 服务端会话表登记 / 注销、启停与广播跳过规则 | `internal.JdkWebSocketServer` |
| 会话标识生成（进程内静态原子计数） | `internal.JdkWebSocketSession` |
| HTTP Upgrade 握手校验与 `Sec-WebSocket-Accept` 计算 | `internal.Rfc6455Handshake` |
| 帧编解码（掩码 / 长度 / opcode / 控制帧 / 关闭码 / 关闭载荷 / 严格 UTF-8） | `internal.Rfc6455FrameCodec` |
| Socket 创建与连接超时、`wss` 主机名校验、地址格式化、安全关闭 | `internal.JdkSocketUtil` |
| 装配入口次序（读配置 → 创建 → 启动 → 注册单例） | `aifei.WebSocketClientPlugin` / `aifei.WebSocketServerPlugin` |

## 行为契约红线

- **状态机内部化、启停幂等**：连接状态是 `internal.JdkWebSocketConnection` 的私有枚举，对外只有「连接是否存在 + `isOpen()`」；`connect()` / `close()` / `start()` / `stop()` / `session.close()` 全部幂等，`CLOSING` / `CLOSED` 时关闭为无操作；`client.close()` 同步收敛（返回时连接对象已清空，随后 `connect()` 新建连接）。
- **`onClose` 恰好一次、`reason` 非空**：所有连接终结路径收敛到同一处；`reason` 为 `null` 时归一为 `""`；本端关闭 `1000`、服务端 `stop()` 对会话 `1001`（`server going away`）、协议错误 `1002`、非法 UTF-8 `1007`、聚合超限 `1009`、无可用关闭帧 `-1`；故障收敛先 `onError(WebSocketException)` 再 `onClose`。
- **心跳两端共用**：按 `heartbeat-seconds` 周期发 RFC6455 ping（默认 30 秒，`0` 禁用）；`1.5 ×` 周期内未收到 pong 判连接丢失（`WebSocketException("heartbeat timeout: no pong received")` → `onClose(-1, "")`）；收到 ping 自动回 pong；ping / pong 不上浮为文本 / 二进制回调。
- **内置自动重连（仅客户端）**：连接终结且用户未 `close()` 时触发，退避常量固定在 `internal.Backoff`（常量与公式不得复制到调用方）；**无限重试、无终态、无重连回调**；重连成功复位计数；`close()` 置用户关闭标记并取消待定重连，标记在下一次 `connect()` 清除；重连在类级调度线程发起，不在传输线程内。
- **发送不排队**：`client.send` / `session.send` 仅在 `OPEN` 时成功，否则抛 `IllegalStateException` 且消息丢弃（不缓存、不补发）；`broadcast` 跳过非 `OPEN` 会话与单会话发送异常；本模块不提供发送队列与背压。
- **服务端边界**：`sessions()` 返回不可变快照；`onClose` 先于会话注销触发（回调内仍可读 `id()` / `remoteAddress()`）；仅支持 `ws`、监听地址固定通配、**不做空闲回收**；会话关闭码与关闭原因在 `server.stop()` / `session.close()` 处按契约固定。
- **回调与线程**：客户端回调在建连 / 读线程，服务端回调在连接初始化 / 读线程（`stop()` 触发的关闭回调在调用线程）；回调内允许 `send` / `close` / 客户端回调内 `connect()`，禁止耗时阻塞与服务端回调内 `server.stop()`；监听器异常由 `ListenerGuard` 捕获转投 `onError`。
- **传输层要点**：客户端发帧必须掩码、服务端发帧不掩码；完整支持 7 / 16 / 64 位长度与 `continuation` 分片（含控制帧穿插）；分片聚合上限固定 16 MiB，超限以 `1009` 关闭（不得新增公共配置项）；客户端支持 `ws` / `wss`（`wss` 必须启用 HTTPS 端点主机名校验），服务端仅 `ws`；不实现 `permessage-deflate` 与 `Sec-WebSocket-Protocol` 子协议协商。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [公共接口](docs/design.md#公共接口)、[Maven 依赖](docs/design.md#maven-依赖)、[包边界与门禁](docs/design.md#包边界与门禁)、[架构门禁](docs/testing.md#5-架构门禁) |
| 改配置、装配或生命周期 | [配置模型](docs/design.md#配置模型)、[装配与生命周期](docs/design.md#装配与生命周期) |
| 改行为契约、异常语义或传输层 | [行为契约](docs/design.md#行为契约)、[唯一定义点](docs/design.md#唯一定义点) |
| 改测试、用例或验证命令 | [架构门禁](docs/testing.md#5-架构门禁)、[运行方式](docs/testing.md#1-运行方式)、[测试分层与文件清单](docs/testing.md#2-测试分层与文件清单)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 用法、配置或示例 | [配置键总表](README.md#配置键总表)、[注意事项与技术难点](README.md#注意事项与技术难点)、[程序化创建](README.md#程序化创建) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

在 `aifei-websocket/` 根目录执行：`mvn clean verify`；单用例 `mvn test -Dtest=<测试类>#<方法名>`。测试分层与用例清单见 [docs/testing.md](docs/testing.md)；严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 不得恢复消息对象、编解码器、连接状态枚举或额外异常类型；公共面保持 9 个根包类型 + 2 个插件，零第三方 / 零框架类型；新增公共类型先过设计决策。
- 不得新增配置键、重连开关或默认值副本：配置面固定 5 个定义点，心跳默认值只在配置对象。
- 不设 SPI / provider / 注册表 / `type` 配置与多后端；传输唯一实现固定在 `internal`。
- 心跳默认 30 秒、自动重连内置无限重试、服务端不做空闲回收、非 `OPEN` 抛 `IllegalStateException`、无发送队列等行为契约不得擅改；规则（校验、退避、握手、帧、状态机）保持唯一定义点。
- 运行时零第三方依赖、零日志绑定；不得引入 `aifei-tools` 或线程 / 队列语义掩盖失败。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
