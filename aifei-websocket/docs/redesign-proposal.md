# aifei-websocket 极简重设计提案

> **文档性质**：设计提案（**待用户裁决**）。本轮只读代码、只新增本文档，未改动任何源码、测试或既有文档。
> **范围**：`aifei-websocket`（库模块），以及 `aifei-websocket-demo` 的连带影响面。
> **基线版本**：`io.github.gollyhu:aifei-websocket:1.0.0-SNAPSHOT`（未发布，兼容负担低）。
> **约束依据**：根 `AGENTS.md`、`docs/极简设计准则.md`、`.codebuddy/rules/engineering-standards.md` 第 3 节、模块 `AGENTS.md`（其中「公共面精确 15 类型」等条目本轮属**待裁决对象**，见 §4）。

---

## 0. 一页摘要

| 维度 | 现有 | 本提案 | 变化 |
| --- | --- | --- | --- |
| 根包公共类型 | 15 | **9** | −6（−40%） |
| 公共成员（方法/构造器） | 88 | **42** | −46（−52%） |
| 主源码类数 | 29 | **22** | −7（−24%） |
| 主源码行数 | 5268 | **≈3470** | −1800（−34%） |
| 配置键定义点 | 15（14 标量 + 1 前缀） | **5**（4 标量 + 1 前缀） | −10（−67%） |
| 自定义异常类型 | 3 | **1** | −2 |
| 进程级线程池 | 4 | **2** | −2 |
| 监听器最小实现方法数 | 7（client 4 + server 3） | **0**（全 `default`，常规写 1） | −7 |
| 用户必须掌握的概念 | ≈19 | **≈12** | −7 |
| 测试用例 | 123 | 预估 **≈85** | −38 |

**一句话结论**：现实现已做过一轮「删后端、删 SPI」的止血；但它是**按能力清单堆出来的 API**——把「连接状态机、消息载体、编解码器、抽象配置基类、三种异常、两套保活机制、五个重连参数」都摆到了公共面。真正的需求只有两条：**出站连上去能收发**、**接进来能收发**。本提案按「先写调用代码、再反推类型」重做一次，把协议层能力（RFC6455 帧/握手/心跳/重连/关闭收敛）**一条不减**地保下来，把接口层的历史堆积全部收掉。

**需要用户拍板的 8 项决策见 §5**，按对设计形态影响从大到小排。§2–§3 描述的是「把 8 项都选推荐项」时的完整形态，也是后续实施任务（§7）的前提。

---

## 1. 现状基线（实测，非推断）

### 1.1 规模

| 项 | 实测值 | 说明 |
| --- | --- | --- |
| 主源码 | **29 个类、5268 行** | 根包 15 / `internal` 4 / `internal.jdk` 7 / `aifei` 3 |
| 测试 | **14 个类、4367 行、123 用例** | 12 个可运行类 + 2 个抽象契约基类 |
| 公共类型 | **15 个**（全部根包） | 由 `ArchitectureBoundaryTest#publicSurfaceExact` 锁定 |
| 公共成员 | **88 个** | 接口与值类型成员 50（5 个接口 38 + `Message` 6 + `MessageCodec` 2 + `WebSocketConfig` 4）+ 配置 getter/setter 30 + 工厂与异常构造 8 |
| 配置键 | **15 个定义点** | 客户端 8 标量 + 服务端 6 标量 + 1 个 `header.` 前缀键 |
| 依赖 | `cn.aifei:aifei`(provided.1.1.2) / `aifei-tools`(optional) / `junit`(test.4.13.2) | 版本由 `aifei-eco-bom` 统一 |
| 进程级线程池 | **4 个** | 心跳定时、心跳写、客户端重连调度、服务端空闲扫描 |
| 文档 | README 460 行 / `docs/design.md` 1216 行 / `docs/testing.md` 82 行 / `AGENTS.md` 79 行 | 合计 1837 行 |

> 任务说明中写「24 个类、约 5268 行」：行数与实测一致；`src/main` 下实测为 **29 个类**（根包 15 + `internal` 4 + `internal.jdk` 7 + `aifei` 3）。

### 1.2 现状中已证实的「堆积」证据（逐条可在源码核对）

| # | 证据 | 位置 |
| --- | --- | --- |
| 1 | `MessageCodec#decode` **全仓库零调用**：模块只上浮 `Message`，从不做反向解码；测试桩也实现它但从没被调到 | `MessageCodec.java`；全仓 `grep "\.decode("` 仅命中 `Rfc6455FrameCodec`/`Base64` |
| 2 | 只有 1 个 `heartbeatSeconds` 字段被两端共有，`codec` 删除后 `WebSocketConfig` 抽象基类只剩 1 个字段 + 4 个方法（含 2 个子类协变覆写） | `WebSocketConfig.java` / `ClientConfig.java#setCodec,setHeartbeatSeconds` / `ServerConfig.java` 同 |
| 3 | `reuse-address`（默认 `true`）、`max-pending-connections`（默认 `-1` 不设置）、`host`（默认 `0.0.0.0`）三个键的默认值即几乎全部真实取值 | `ServerConfig.java`；`JdkWebSocketServer#bindAndAccept` |
| 4 | 「空闲会话回收」与「心跳探活」是两套独立机制，前者还额外引入 1 个调度线程、`refreshSessionActivity` 入参、以及「pong 计入活跃」这条专门规则 | `JdkWebSocketServer#scheduleIdleScan/recycleIdleSessions/refreshActivity`、`JdkWebSocketConnection#handleFrame(OPCODE_PONG)` |
| 5 | 客户端 `onReconnect(attempt, delay)` 只上报「已决定的计划」，调用方无法影响决策；`onReconnectExhausted` 只上报终态 | `JdkWebSocketClient#maybeReconnect` |
| 6 | 服务端 `onStart()` / `onStop()` 通知的正是调用方刚刚主动发起的 `start()` / `stop()` | `JdkWebSocketServer#start/stop` |
| 7 | `WebSocketConfigLoader` 261 行中约 150 行是「遍历 14 个键逐个 if 存在则覆写」的样板 | `aifei/WebSocketConfigLoader.java` |
| 8 | 只为 1 处 SHA-1 计算（RFC6455 握手 `Sec-WebSocket-Accept`）引入 `aifei-tools`（optional）依赖与 `CryptoException` 捕获 | `Rfc6455Handshake#acceptFor` → `CryptoUtil.sha1Base64` |
| 9 | 文档漂移 1 处：`docs/design.md §7.1` 写「本期不含 Maven Central 发布 profile」，而 `pom.xml` 已有 `central-release` profile | 比对 `design.md:871` 与 `pom.xml:124-166` |

---

## 2. 从 0 重设计

> 方法：假装现有实现不存在。先写「使用者最想写的那几行」，再反推类型、配置与契约。

### 2.1 到底要交付什么能力

| 能力 | 是真实需求？ | 判断依据 |
| --- | --- | --- |
| 出站客户端（连第三方 WS，文本 + 二进制，`ws`/`wss`） | **是** | aifei 无 WS 能力；第三方推送/行情/回调类对接的刚需 |
| 入站服务端（接收连接、会话、广播） | **是** | 浏览器/小程序直连应用；aifei 服务端是 Undertow，WS 不在框架白名单 |
| 心跳（RFC6455 ping/pong 保活 + 探活） | **是** | 代理 / NAT 静默掉线是常态，无心跳只能等 TCP 超时 |
| 断线自动重连（仅客户端） | **是** | 出站连接的网络抖动是常态；不自动重连等于要求业务自己写调度 |
| 握手附加请求头 | **是** | 第三方鉴权 token 必须能进握手请求 |
| 会话快照 + 广播 | **是** | 服务端最常用的两个动作 |
| RFC6455 全帧能力（掩码 / 3 档长度 / 分片 / 控制帧 / 关闭握手 / 关闭码映射 / 16 MiB 上限） | **是** | 协议正确性底线，不依赖第三方库（选型门禁：公共面零第三方、运行时不引 WS 库） |
| **对象编解码 `MessageCodec`** | **否（伪需求）** | 模块不内置 JSON，业务本来就要自带库；业务侧一行 `ws.send(json.write(order))` 等价，且 `decode` 从未被调用（§1.2 证据 1） |
| **消息载体 `Message`** | **否（堆积）** | 协议只有「文本 / 二进制」两态，回调拆成两个方法即可，不需要承载对象 |
| **连接状态枚举 `ConnectionState`** | **半真** | 用户只关心「现在能不能发」（`isOpen()`）；四态是 W3C API 的投影，中间态对调用方不可决策 |
| **3 个异常类型** | **半真** | 只有「运行态故障」需要模块自己的类型；参数错/状态错用标准异常已经足够且更直白 |
| **`WebSocketConfig` 抽象基类** | **否（堆积）** | 删掉 `codec` 后只剩 `heartbeatSeconds` |
| **服务端空闲会话回收** | **否（职责错位）** | 「多久不说话就踢人」是业务策略，业务用 `sessions()` + 自己的定时器即可；为它在传输模块里养 1 个调度线程 + 1 条「pong 计入活跃」规则不划算 |
| **重连 4 个调参键 + 终态回调** | **否（堆积）** | 出站客户端的行业默认是「退避封顶、无限重试」；需要停止时 `close()` 就够了 |
| **`reuse-address` / `max-pending-connections` / `host` / `connect-timeout`** | **否（堆积）** | 默认值即真实取值，属于「把常量都变成配置项」 |
| **`onStart` / `onStop` / `onReconnect` / `onReconnectExhausted`** | **否（堆积）** | 只做通知、不承载动作 |
| **发送队列 / 背压 / 重放 / 离线消息 / 集群广播 / 子协议协商 / permessage-deflate** | **否** | 维持现状：不做（见 §2.8） |

### 2.2 最自然的用法（先看调用代码）

**aifei 装配路径 —— 3 步**

第 1 步：配置（两行就够，其余走默认值）

```properties
websocket.client.uri = ws://127.0.0.1:9000/ws
websocket.server.port = 9000
```

第 2 步：写监听器（**只写你关心的方法**，不写就不会被调用）

```java
// 服务端：回声
plugins.add(new WebSocketServerPlugin(prop, new ServerListener() {
    @Override
    public void onText(WebSocketSession session, String text) {
        session.send(text);
    }
}));

// 客户端：收第三方的推送
plugins.add(new WebSocketClientPlugin(prop, new ClientListener() {
    @Override
    public void onText(String text) {
        OrderEvents.onNotice(text);
    }
}));
```

第 3 步：业务里注入使用

```java
@Inject WebSocketClient client;
@Inject WebSocketServer server;

client.send("hello");                 // 非 OPEN 抛 IllegalStateException（不排队）
server.broadcast("notice");           // 跳过已关闭会话
```

> 现状对应的写法：配置 15 个键（必填 2 个）、客户端监听器必须有 4 个方法体、服务端监听器必须有 3 个方法体、还要决定「要不要用编解码器 → 用 2 参还是 3 参构造器」。

**程序化路径（非 aifei 环境 / 多实例）**

```java
WebSocketClient client = WebSocketUtil.createClient(
        ClientConfig.of("ws://127.0.0.1:9000/ws")
                .setHeartbeatSeconds(15),
        new ClientListener() {
            @Override
            public void onText(String text) { /* ... */ }
        });
client.connect();                      // 幂等；异步；失败自动退避重连

WebSocketServer server = WebSocketUtil.createServer(ServerConfig.of(0), listener);
server.start();                        // 幂等
int port = server.port();              // 0 = 系统分配，实际端口在此读
server.stop();
```

### 2.3 最小公共 API 面

**根包 9 个类型**（现 15）。「为什么必须存在」一列即删除判定依据。

| # | 类型 | 修饰 | 成员 | 为什么必须存在 |
| --- | --- | --- | --- | --- |
| 1 | `WebSocketClient` | interface | `connect()` `close()` `send(String)` `send(byte[])` `isOpen()` | 出站能力的唯一入口：**连 / 断 / 发 / 问状态**，四个动作就是全部 |
| 2 | `ClientListener` | interface | `onOpen()` `onText(String)` `onBinary(byte[])` `onClose(int,String)` `onError(Throwable)`，**全部 `default {}`** | 连接是被动事件源，必须有回调出口；全默认让「只关心一件事」的人只写一个方法 |
| 3 | `WebSocketServer` | interface | `start()` `stop()` `isStarted()` `port()` `sessions()` `broadcast(String)` `broadcast(byte[])` | 入站能力的唯一入口；`port()` 是随机端口场景的必要出口 |
| 4 | `ServerListener` | interface | `onOpen(session)` `onText(session,String)` `onBinary(session,byte[])` `onClose(session,int,String)` `onError(session,Throwable)`，全 `default {}` | 同上；会话随回调传入，不另立 `SessionListener` |
| 5 | `WebSocketSession` | interface | `id()` `remoteAddress()` `isOpen()` `send(String)` `send(byte[])` `close()` | 服务端单条连接的句柄：`send` 需要一个可命名对象，否则要退化成 `server.send(id, text)` |
| 6 | `ClientConfig` | final class | `of(uri)` `uri()` `heartbeatSeconds()` `setHeartbeatSeconds()` `headers()` `setHeaders()` | 程序化路径必须能表达「地址 + 心跳 + 握手头」三件事 |
| 7 | `ServerConfig` | final class | `of(port)` `port()` `heartbeatSeconds()` `setHeartbeatSeconds()` | 同上，服务端只有「端口 + 心跳」 |
| 8 | `WebSocketException` | class | `(message)` `(message, cause)` | 运行态故障需要一个模块自己的 catch 点；底层 `IOException`/`SSLException` 一律包装 |
| 9 | `WebSocketUtil` | final class | `createClient(config, listener)` `createServer(config, listener)` | 公共 API 不暴露实现类型，程序化路径必须有一个工厂（根 `AGENTS.md` 命名约定：无状态工厂 → `XxxUtil`） |

**装配面（`aifei` 包，不计入根包公共面）**：`WebSocketClientPlugin` / `WebSocketServerPlugin`（各 **1 个** 2 参构造器）+ 包级私有 `WebSocketConfigLoader`。

**能删 / 能合并的，逐个提出**：

| 现有类型 | 处置 | 理由 | 决策 |
| --- | --- | --- | --- |
| `Message` | **删** | 协议只有文本/二进制两态；用两个 `default` 回调表达比「一个载体 + `isText()` 分叉」更直白，还免掉「对二进制调 `asText()` 抛 `IllegalStateException`」这条必须记住的规则 | D2 |
| `MessageCodec` | **删** | 见 §2.1；`decode` 零调用。业务侧字符串化是一行代码 | D1 |
| `ConnectionState` | **删** | 公共面只回答「能不能用」；四态保留在内部状态机里。交给 `isOpen()` / `isStarted()` 两个谓词 | D3 |
| `WebSocketConfig` | **删** | `codec` 删除后只剩 1 个字段；为 1 个字段造抽象基类 + 2 处协变覆写没有收益 | D1 |
| `WebSocketCodecException` | **删** | 编解码能力删除后无宿主；且它只是「运行态故障」的一种 | D1 / D8 |
| `WebSocketConnectionException` | **合并**进 `WebSocketException` | 用户 catch 时只关心「这个模块出错了」；建连失败 / 传输失败 / 心跳超时用 `message` 区分 | D8 |
| `WebSocketUtil` | **保留** | 程序化路径的唯一入口；`Util` 后缀符合「无状态工具类」命名约定 | D7 |
| `internal.MessageCodecs` | **删** | 宿主能力已删 | D1 |
| `internal` / `internal.jdk` 两层 | **合并**为 `internal` 一层 | 传输实现唯一且内建、无 SPI；「共享工具 vs 传输实现」的分层不再有分辨力（常见场景只引一个包就够了） | — |

### 2.4 配置模型

**5 个定义点**（现 15）：4 个标量键 + 1 个前缀键。

| 键 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `websocket.client.uri` | String | **是** | — | `ws://` 或 `wss://`；缺失即**应用启动失败** |
| `websocket.client.heartbeat-seconds` | int | 否 | **30** | `0` = 禁用；`1.5 ×` 周期内无 pong 判连接丢失 |
| `websocket.client.header.<name>` | String | 否 | 空 | 握手附加请求头（map 无法扁平表达，沿用前缀方案） |
| `websocket.server.port` | int | **是** | — | `0` = 随机端口（`0` 也须显式写出）；缺失即**应用启动失败** |
| `websocket.server.heartbeat-seconds` | int | 否 | **30** | `0` = 禁用 |

**默认值只在配置对象内定义**，`WebSocketConfigLoader` 只在键存在时覆写（与现状同一纪律）。
**取值校验**：范围越界在 setter 内抛 `IllegalArgumentException`（唯一定义点 `internal.WebSocketValidator`），语法非法由 loader 报 `websocket config invalid: <键>=<值>, reason=<原因>`——两种失败都表现为**应用启动失败**。
**刻意删掉的 10 个键**：`auto-reconnect` / `max-retries` / `initial-retry-delay-millis` / `max-retry-delay-millis` / `retry-jitter-ratio`（重连内置，见 §2.6.4）、`connect-timeout-millis`（内部常量 5000）、`host`（固定 `0.0.0.0`）、`reuse-address`（默认 `true` 即真实取值）、`session-idle-timeout-seconds`（能力删除）、`max-pending-connections`（用 OS 默认）。

### 2.5 装配与生命周期

```java
public class WebSocketClientPlugin implements Plugin {
    public WebSocketClientPlugin(Prop prop, ClientListener listener);   // 唯一构造器
}
public class WebSocketServerPlugin implements Plugin {
    public WebSocketServerPlugin(Prop prop, ServerListener listener);   // 唯一构造器
}
```

- **两个 Plugin，各自独立**：只出站的应用不必配 `websocket.server.*`，只做服务端的不必配 `websocket.client.*`（与 `aifei-mq`「一个 `Plugin` = 一件被装配的事」同粒度）。
- **构造期只持引用、守卫 `null`**，不解析、不建连、不监听端口；`start()` 内「解析配置 → 构建实例 → `connect()` / `start()` → `AopKit` 注册单例」；`start()` / `stop()` **幂等**；配置错误的表现是**应用启动失败**（不留半装配）。
- **只校验配置，不校验对端连通性**：`websocket.client.uri` 指向的服务此刻没起来，应用照常启动，客户端在后台退避重连（对齐 `aifei-mq` 的同一约定）。
- **单实例**：`@Inject WebSocketClient` / `@Inject WebSocketServer` 各一个。**不引入实例名与 `use(name)` 门面**：多连接场景由 `WebSocketUtil` 程序化创建，调用方自己持有引用，不需要注册表。
- **`WebSocketUtil` 是必要的**：公共 API 零实现类型，没有它就没有非 `@Inject` 的取用路径；也正因它是纯工厂（无注册表、无状态），后缀取 `Util` 而非 `Kit`。

### 2.6 行为契约要点

#### 2.6.1 状态机（内部，不公共）

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> CONNECTING : connect()
    CONNECTING --> OPEN : 握手成功
    CONNECTING --> CLOSED : 握手失败
    OPEN --> CLOSING : close()
    OPEN --> CLOSED : 对端关闭 / 传输错误 / 心跳超时
    CLOSING --> CLOSED : 关闭完成
    CLOSED --> CONNECTING : 自动重连（仅客户端，非用户关闭）
```

- 迁移在内部锁内原子完成，对外只暴露谓词（`isOpen()` / `isStarted()`）。
- **幂等**：`connect()` 在 `CONNECTING` / `OPEN` / `CLOSING` 期间**无操作**（不抛异常）；`close()` 在 `CLOSING` / `CLOSED` 期间无操作；`start()` 已启动时无操作；`stop()` 未启动时无操作。**用户不需要先查状态再动作**——这是本提案去掉 `state()` 的前提。
- `close()` 之后允许再次 `connect()`（重连计数复位；「用户主动关闭不自动重连」只约束**自动**路径）。

#### 2.6.2 关闭语义

- 用户 `close()` → 发关闭码 `1000`；服务端 `stop()` → 向全部会话发 `1001`（GOING_AWAY）。
- 收到对端关闭帧 → 回显后关闭，`onClose(code, reason)` 上浮对端关闭码与原因。
- **`onClose` 恰好一次**：主动关闭、对端关闭、握手失败、传输错误、心跳超时，全部收敛到同一条关闭路径。
- **无可用关闭帧**（握手失败 / 连接中断 / IO 错误）→ `code = -1`（保留现有哨兵；不用 `1006`，避免与「对端发来的关闭码」混淆）。`reason` **永不为 `null`**（无则 `""`），调用方无需判空。
- **删 `remote` 参数**：是否「我主动关的」调用方本来就知道；「是对方关的还是断的」由 `code` 表达（`1000` 对方正常关、`1001` 对端下线、`-1` 无关闭帧）。少一个必须解释的布尔参数，少一次「`remote=false` 但 `code=-1` 意味着什么」的歧义。
- 协议错误 → 关闭码映射（不变）：帧格式/掩码/非法 opcode/控制帧分片 `1002`；文本非法 UTF-8 `1007`；聚合超 16 MiB `1009`。
- **公共 `close(int code, String reason)` 取消**：业务极少需要自定义关闭码；关闭码常量（`1000` / `1001` / `1002` / `1007` / `1009`）全部收进内部，公共面不再需要「关闭码取值 `[1000,4999]` 校验」这条规则。

#### 2.6.3 心跳（两端共用一套实现）

- 由传输层按 `heartbeat-seconds` 周期发 **ping 控制帧**，**`1.5 × 周期`内未收到 pong 判连接丢失**并关闭（走 §2.6.2 同一收敛路径：`onError` → `onClose(-1, "")`）。
- ping / pong **不上浮**为消息、不产生回调；收到 ping **自动回 pong**。
- `0` = 禁用。默认 `30` 秒（**改**：现状默认 `0` 禁用、需显式开启——「开箱即能用」优先于「默认什么都不做」，见 D5）。
- 客户端心跳超时触发关闭 → 自动重连（与其它中断同一路径）。

#### 2.6.4 自动重连（仅客户端，内置，无配置）

- 断线（且非用户 `close()`）→ 退避重连：**500ms 起、每次翻倍、封顶 30s**，内部固定 20% 抖动（避免多实例同时重连的尖峰）；**不设重试上限**，一直重试到成功或用户 `close()`。
- 重连成功 → 计数复位；**用户 `close()`（含其内部取消待定任务）→ 此后永不自动重连**，直到再次显式 `connect()`。
- 重连**不在传输线程内发起**，由进程级定时线程调度（避免在 I/O 线程里重入）。
- 删除 `onReconnect` / `onReconnectExhausted`：前者只上报「已定的计划」且无法影响决策，后者绑定的「终态」概念随无限重试一起消失。

#### 2.6.5 服务端会话与广播

- `sessions()` 返回**不可变快照**（可能含正在关闭的会话）。
- `broadcast(String)` / `broadcast(byte[])`：向快照内全部会话发送，**已关闭 / 正在关闭的会话静默跳过**，无会话为无操作；`null` 参数抛 `IllegalArgumentException`。
- 会话标识 `id()`：进程内唯一、连接存续期稳定（静态原子计数，格式不承诺）。
- `onOpen(session)` 在登记完成、可收发后触发；`onClose(session, code, reason)` 在注销前触发（此时 `send` 已失败，`id()` / `remoteAddress()` 仍可读）。
- **删除空闲会话回收**：不再有 `session-idle-timeout-seconds`、扫描线程、「pong 计入活跃」、以及「最坏回收延迟 ≈ 2 × 阈值」这条要背的规则。业务要「踢掉不说话的人」时：`server.sessions()` + 自己的定时器 + `session.close()`。

#### 2.6.6 发送语义（不变）

- **不提供发送队列与背压**：非 `OPEN` 发送 → `IllegalStateException`，消息**不进队列、直接丢弃**。
- 「重连期间缓冲并在 `onOpen` 后重放」是调用方职责（README 保留该示例）。
- 写失败（发送瞬间连接中断）→ `WebSocketException`，随后由关闭收敛路径收敛。
- `null` 参数 → `IllegalArgumentException`。

#### 2.6.7 异常模型

```
RuntimeException
└─ WebSocketException        （运行态故障：建连 / 传输 / 协议 / 心跳超时 / 服务端停止）
```

| 类别 | 异常 | 场景 |
| --- | --- | --- |
| 用户错误 | `IllegalArgumentException` | `null` 参数、`port` 越界、`uri` 协议非法、`heartbeat-seconds` 越界 |
| 用户错误 | `IllegalStateException` | 非 `OPEN` 时 `send` |
| 运行态故障 | `WebSocketException` | 建连失败、传输 IO 错误、协议错误、心跳超时（底层异常一律包装成 `cause`，异常消息不含第三方类型名） |
| 回调内抛错 | 交 `onError` 出口 | 由 `ListenerGuard` 捕获转投 `onError`，不中断传输线程 |

#### 2.6.8 线程模型

| 项 | 约定 |
| --- | --- |
| 读 | 每连接一个读线程（客户端：建连 + 握手 + 读循环在同一线程） |
| 写 | 调用线程持连接写锁直接写（同步）；控制帧（pong / 关闭帧）同样经写锁串行化 |
| 定时 | **2 个进程级守护线程**：`定时`（心跳检查 + 重连调度）、`心跳写`（ping 的阻塞写独立成线程，避免慢连接拖垮其它连接的心跳） |
| 回调执行 | 客户端回调在建连 / 读线程；服务端回调在会话读线程（`onOpen` 在握手线程） |
| 回调内可做 | `send` / `close` / `connect`（幂等 + 另起线程，无重入风险）；**禁止 `server.stop()`**（可能自 join 接受线程） |
| 回调内不可做 | 耗时阻塞操作（业务耗时任务自行投递线程池） |
| 回调顺序 | 单连接 `onOpen` → `onText`/`onBinary`* → `onClose`，`onClose` 恰好一次 |

#### 2.6.9 传输层能力（全部保留，不变）

客户端发帧必须掩码、服务端发帧不掩码；7 / 16 / 64 位长度字段；`continuation` 分片聚合（含控制帧穿插）；分片聚合上限固定 **16 MiB**（内部常量，不设配置项），超限以 `1009` 关闭；文本按严格 UTF-8 解码（非法 → `1007`）；客户端支持 `ws` / `wss`（`wss` 必须启用主机名校验）；服务端仅 `ws`；不实现 `permessage-deflate` 与 `Sec-WebSocket-Protocol` 协商；不校验 `Origin`。

### 2.7 内部结构与文件清单

```
cn.hg.aifei.websocket                根包：9 个公共类型（零第三方类型 / 零框架类型）
cn.hg.aifei.websocket.aifei          接入包：2 Plugin + 1 包级私有 loader（唯一允许出现 cn.aifei.* 的包）
cn.hg.aifei.websocket.internal       内部实现：10 个类（合并原 internal 与 internal.jdk）
```

| 文件（相对 `aifei-websocket/`） | 现行数 | 预估行数 | 说明 |
| --- | --- | --- | --- |
| `src/main/java/cn/hg/aifei/websocket/WebSocketClient.java` | 97 | 55 | 5 个方法 |
| `src/main/java/cn/hg/aifei/websocket/ClientListener.java` | 63 | 55 | 5 个全 `default` 回调 |
| `src/main/java/cn/hg/aifei/websocket/WebSocketServer.java` | 87 | 60 | 7 个方法 |
| `src/main/java/cn/hg/aifei/websocket/ServerListener.java` | 65 | 55 | 5 个全 `default` 回调 |
| `src/main/java/cn/hg/aifei/websocket/WebSocketSession.java` | 86 | 50 | 6 个方法 |
| `src/main/java/cn/hg/aifei/websocket/ClientConfig.java` | 253 | 95 | 3 字段（uri / heartbeatSeconds / headers） |
| `src/main/java/cn/hg/aifei/websocket/ServerConfig.java` | 171 | 70 | 2 字段（port / heartbeatSeconds） |
| `src/main/java/cn/hg/aifei/websocket/WebSocketException.java` | 37 | 37 | 唯一异常类型 |
| `src/main/java/cn/hg/aifei/websocket/WebSocketUtil.java` | 63 | 55 | 2 个工厂方法 |
| `src/main/java/cn/hg/aifei/websocket/aifei/WebSocketConfigLoader.java` | 261 | 120 | 5 个键的解析 |
| `src/main/java/cn/hg/aifei/websocket/aifei/WebSocketClientPlugin.java` | 119 | 80 | 单构造器 |
| `src/main/java/cn/hg/aifei/websocket/aifei/WebSocketServerPlugin.java` | 121 | 80 | 单构造器 |
| `src/main/java/cn/hg/aifei/websocket/internal/WebSocketValidator.java` | 275 | 70 | 校验唯一定点（字段少了一半以上） |
| `src/main/java/cn/hg/aifei/websocket/internal/ListenerGuard.java` | 202 | 140 | 回调保护唯一定点 |
| `src/main/java/cn/hg/aifei/websocket/internal/Backoff.java` | 65 | 50 | 退避纯函数；退避常量收进此类 |
| `src/main/java/cn/hg/aifei/websocket/internal/JdkSocketUtil.java` | 134 | 130 | Socket 创建 / TLS 主机名校验 / 安全关闭 |
| `src/main/java/cn/hg/aifei/websocket/internal/Rfc6455Handshake.java` | 451 | 430 | 握手唯一定点（内联 `MessageDigest` 算 SHA-1） |
| `src/main/java/cn/hg/aifei/websocket/internal/Rfc6455FrameCodec.java` | 420 | 420 | 帧编解码唯一定点 |
| `src/main/java/cn/hg/aifei/websocket/internal/JdkWebSocketConnection.java` | 799 | 700 | 单条连接：读循环 / 写 / 关闭握手 / 心跳 |
| `src/main/java/cn/hg/aifei/websocket/internal/JdkWebSocketClient.java` | 390 | 280 | 客户端：幂等状态机 + 内置重连 |
| `src/main/java/cn/hg/aifei/websocket/internal/JdkWebSocketServer.java` | 521 | 330 | 服务端：接受 / 会话表 / 广播 / 启停 |
| `src/main/java/cn/hg/aifei/websocket/internal/JdkWebSocketSession.java` | 166 | 105 | 会话：标识 + 收发翻译 |
| **合计** | **5268** | **≈3470** | 22 个类 |

**删除的 7 个类**：`Message`（140）、`MessageCodec`（39）、`ConnectionState`（33）、`WebSocketConfig`（78）、`WebSocketCodecException`（36）、`WebSocketConnectionException`（36）、`internal/MessageCodecs`（60）——合计 422 行。

**唯一定义点（更新后）**

| 规则 | 唯一定义点 |
| --- | --- |
| 状态迁移与幂等 | `internal.JdkWebSocketClient` / `internal.JdkWebSocketServer` |
| 退避公式与退避常量 | `internal.Backoff`（纯函数，`r` 由调用方传入，可独立单测） |
| 参数与配置校验 | `internal.WebSocketValidator` |
| 回调保护 | `internal.ListenerGuard` |
| 会话标识生成 | `internal.JdkWebSocketSession`（进程内静态原子计数） |
| HTTP Upgrade 握手与 `Sec-WebSocket-Accept` | `internal.Rfc6455Handshake` |
| RFC6455 帧编解码与关闭码映射 | `internal.Rfc6455FrameCodec` |
| Socket 创建 / 连接超时 / `wss` 主机名校验 / 安全关闭 | `internal.JdkSocketUtil` |
| 配置键名与解析 | `aifei.WebSocketConfigLoader`（包级私有） |
| 心跳周期与探活比例（1.5 ×） | `internal.JdkWebSocketConnection` |

### 2.8 刻意不做

| 能力 | 结论 | 理由 |
| --- | --- | --- |
| 对象编解码（`MessageCodec` / `send(Object)` / `broadcast(Object)`） | 不做 | 业务自带 JSON 库，一行字符串化即可；接口只会引入不会有人调的 `decode` |
| 发送队列 / 背压 / 重连期重放 | 不做 | 队列策略必须由业务定（有界/丢弃/落盘）；模块内做只会隐藏失败 |
| 空闲会话回收 | 不做 | 业务策略，用 `sessions()` + 自己的定时器表达 |
| 重连参数与终态 | 不做（内置常量） | 行业默认「退避封顶、无限重试」；要停下就 `close()` |
| 服务端 `wss`（证书 / `SSLContext` 配置） | 不做 | 需要证书管理，属独立议题；需 TLS 时在前面挂 Nginx / Undertow 终结 |
| `permessage-deflate`、子协议协商、`Origin` 校验 | 不做 | 现状即不做，无需求驱动 |
| 集群广播 / 离线消息 / 持久化 | 不做 | 需要外部存储与节点间通道，属 `aifei-mq` / `aifei-cache` 的职责 |
| 可替换传输后端 / SPI / `type` 配置 | 不做 | 唯一实现自实现 RFC6455，换实现不是使用场景 |
| 收发指标与日志 | 不做 | 模块不引日志门面；业务在自己的监听器里记录 |

### 2.9 关键链路时序

**客户端建连 / 断线 / 重连 / 主动关闭**

```mermaid
sequenceDiagram
    autonumber
    participant App as 业务
    participant C as WebSocketClient
    participant T as 连接（传输）
    participant S as 定时线程
    participant L as ClientListener

    App->>C: connect()（幂等）
    C->>T: 新建连接对象 + 异步建连（写线程 + 握手）
    T-->>C: 握手成功
    C->>L: onOpen()
    App->>C: send("hello")
    C->>T: 写掩码文本帧（非 OPEN 则抛 IllegalStateException）
    Note over T: 每 30s 发 ping；1.5×30s 无 pong 判死
    T-->>C: 连接中断（对端关闭 / IO 错误 / 心跳超时）
    C->>L: onError(WebSocketException) → onClose(code, reason)
    C->>S: 退避 0.5s / 1s / 2s…（封顶 30s，抖动 20%）
    S->>C: 发起重连（新连接对象）
    C->>L: onOpen()（成功则计数复位）
    App->>C: close()
    Note over C: 置用户关闭标记 + 取消待定重连 → 此后不再自动重连；onClose 恰好一次
```

**服务端接收连接 / 回声 / 停止**

```mermaid
sequenceDiagram
    autonumber
    participant Far as 远端客户端
    participant T as 连接（传输）
    participant S as WebSocketServer
    participant Ses as WebSocketSession
    participant L as ServerListener

    S->>S: start()：绑定端口 + 接受线程（幂等）
    Far->>T: TCP + Upgrade 握手（仅 ws）
    T->>T: Rfc6455Handshake 校验并回 101
    T->>S: 登记会话（id 原子计数）
    S->>L: onOpen(session)
    Far->>T: 文本 / 二进制帧（可分片、可穿插控制帧）
    T->>L: onText(session, text) / onBinary(session, bytes)
    L->>Ses: send(text)（回调内回声安全）
    App->>S: broadcast("notice")
    S->>Ses: 遍历快照，跳过已关闭会话
    Far-->>T: 关闭帧 / 断开
    T->>L: onClose(session, code, reason)
    T->>S: 注销会话
    App->>S: stop()（幂等）
    S->>Ses: close() → 发 1001 GOING_AWAY，释放端口
```

**类图**

```mermaid
classDiagram
    direction LR

    class WebSocketClient {
        <<interface>>
        +connect()
        +close()
        +send(String)
        +send(byte[])
        +isOpen() boolean
    }
    class ClientListener {
        <<interface>>
        +onOpen()
        +onText(String)
        +onBinary(byte[])
        +onClose(int, String)
        +onError(Throwable)
    }
    class WebSocketServer {
        <<interface>>
        +start()
        +stop()
        +isStarted() boolean
        +port() int
        +sessions() Collection
        +broadcast(String)
        +broadcast(byte[])
    }
    class ServerListener {
        <<interface>>
        +onOpen(WebSocketSession)
        +onText(WebSocketSession, String)
        +onBinary(WebSocketSession, byte[])
        +onClose(WebSocketSession, int, String)
        +onError(WebSocketSession, Throwable)
    }
    class WebSocketSession {
        <<interface>>
        +id() String
        +remoteAddress() String
        +isOpen() boolean
        +send(String)
        +send(byte[])
        +close()
    }
    class ClientConfig {
        +of(String) ClientConfig
        +uri() String
        +heartbeatSeconds() int
        +headers() Map
    }
    class ServerConfig {
        +of(int) ServerConfig
        +port() int
        +heartbeatSeconds() int
    }
    class WebSocketException
    class WebSocketUtil {
        +createClient(ClientConfig, ClientListener) WebSocketClient
        +createServer(ServerConfig, ServerListener) WebSocketServer
    }
    class WebSocketClientPlugin
    class WebSocketServerPlugin

    WebSocketClientPlugin ..|> WebSocketClient
    WebSocketServerPlugin ..|> WebSocketServer
    WebSocketUtil ..> WebSocketClient
    WebSocketUtil ..> WebSocketServer
    ClientListener ..> WebSocketClient
    ServerListener ..> WebSocketSession
```

---

## 3. 与现有实现逐项对比

### 3.1 量化对比

| 维度 | 现有 | 提案 | 变化 |
| --- | --- | --- | --- |
| 根包公共类型 | 15 | 9 | **−6** |
| 公共成员 | 88 | 42 | **−46（−52%）** |
| 主源码类数 | 29 | 22 | **−7** |
| 主源码行数 | 5268 | ≈3470 | **−1800（−34%）** |
| 包数量 | 4（根 / `internal` / `internal.jdk` / `aifei`） | 3（根 / `internal` / `aifei`） | −1 包 |
| 配置键定义点 | 15 | 5 | **−10** |
| 自定义异常 | 3 | 1 | **−2** |
| 监听器回调数 | 12（client 6 + server 6） | 10（client 5 + server 5，全 default） | −2 |
| 监听器须实现的方法数 | 7 | **0**（通常 1） | −7 |
| 进程级线程池 | 4 | 2 | −2 |
| 配置对象字段 | 13（客户端 8 + 服务端 5）+ 2 继承 | 5（3 + 2） | −10 |
| 概念数量（类型 + 机制） | ≈19 | ≈12 | −7 |
| 最小闭环步骤 | 4（配置 15 键 → 实现 7 方法 → 2 插件 → 注入） | 4（配置 2 键 → 实现 0~1 方法 → 2 插件 → 注入） | 步骤同，每步内容骤减 |
| 测试类 / 用例 | 14 / 123 | 9 / ≈85 | −5 / −38 |
| 文档体量 | 1837 行（4 份） | 预估 ≈1000 行 | **−800** |

### 3.2 差异表

判定：**删除 / 合并 / 保留 / 简化 / 新增**。

| # | 项 | 现有 | 提案 | 判定 | 收益 | 风险与缓解 | 兼容性影响 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | 对象编解码 | `MessageCodec`（2 方法，`decode` 零调用）+ `send(Object)`/`broadcast(Object)`/`session.send(Object)` + `internal.MessageCodecs` + 3 参 Plugin 构造器 + 「未配置编解码器抛 `IllegalStateException`」规则 | 无 | **删除** | −1 公共类型 −1 internal 类 −3 公共方法 −2 构造器 −1 条错误规则 −1 章节 | 需业务自带 JSON 库（本来就要）：README 给一行示例 | 破坏性；仓库内唯一消费方是 demo（未发布，无外部负担） |
| 2 | 消息载体 | `Message`（140 行，含防御性拷贝、`equals/hashCode`、`asText/asBytes` 类型不符抛异常） | `onText(String)` / `onBinary(byte[])` | **删除** | −1 公共类型 −1 条必须记住的异常规则；回调免 `isText()` 分叉 | 二进制回调多一个方法（`default`，不写不痛） | 破坏性 |
| 3 | 连接状态 | `ConnectionState` 枚举 + `state()` ×2（client / session） | 删除枚举，留 `isOpen()` ×2（+ `isStarted()`） | **删除** | −1 公共类型 −2 公共方法 −1 概念；调用方不再需要「先查状态再动作」 | 无法区分 `CONNECTING` / `CLOSING`；演示页/日志少一档信息（可用回调时序替代） | 破坏性 |
| 4 | 重复调用语义 | `connect()` / `start()` 在非初始态抛 `IllegalStateException` | **幂等无操作** | **简化** | 去掉「调之前先查状态」这条必经路径（配合 #3） | 误用不再被告警；代价是真调两次也只有一次连接 | 破坏性（行为） |
| 5 | 异常模型 | `WebSocketException` + `WebSocketConnectionException` + `WebSocketCodecException` | 1 个 `WebSocketException` | **合并** | −2 公共类型；catch 点唯一 | 无法按子类区分「编解码 vs 传输」——编解码能力已删，只剩传输 | 破坏性 |
| 6 | 配置抽象 | `WebSocketConfig` 抽象基类 + 2 子类协变覆写 | 两配置类独立 | **删除** | −1 公共类型 −4 公共成员（基类 4 方法 + 4 处协变覆写合并为各 2 个自有方法）；没有「为 1 个字段造基类」的空壳 | 心跳校验规则可能被复制 → 由 `internal.WebSocketValidator` 保持唯一 | 破坏性 |
| 7 | 心跳 | 两端支持，默认 `0` 禁用；`1.5 ×` 探活 | 保留，**默认 30 秒开启** | **简化（默认值）** | 「装了就保活」，用户少配 1 键；死连接发现更快 | 默认多一条周期性 ping（RFC 要求对端必须回 pong，浏览器亦然）；不想要就写 `0` | 行为变化 |
| 8 | 自动重连 | 5 个配置键 + `onReconnect` + `onReconnectExhausted` + 终态 | 内置开启、无键、无回调、无限重试（0.5s→30s，20% 抖动） | **简化** | −4 配置键 −2 回调 −1 概念（终态）；去掉「默认关闭→线上静默不重连」的陷阱 | 无法关闭重连 → D4-B 给回 `auto-reconnect` 键；无法设上限 → 业务在 `onClose` 里计数 `close()` | 行为变化（默认从关变开） |
| 9 | 服务端空闲回收 | `session-idle-timeout-seconds` + 扫描线程 + 活跃刷新 + 「pong 计入活跃」规则 | 无 | **删除** | −1 键 −1 线程 −1 internal 入口 −1 条规则 −1 个「最坏 2× 延迟」的话术 | 业务要清理静默连接需自己写定时器（3 行） | 破坏性 |
| 10 | `reuse-address` / `max-pending-connections` | 2 个键 | 无（`true` / OS 默认） | **删除** | −2 键 −2 setter | 端口复用异常场景需改代码 → 极罕见 | 破坏性（配置键消失） |
| 11 | `host` / `connect-timeout-millis` | 2 个键 | 无（`0.0.0.0` / 内部常量 5000ms） | **删除** | −2 键 −2 setter | 多网卡绑定 / 超时需调 → D6-B 保留 | 破坏性 |
| 12 | 握手请求头 | `websocket.client.header.<name>` + `setHeaders` | **保留** | **保留** | 鉴权必需；前缀方案是 map 的唯一扁平表达 | — | 兼容 |
| 13 | 发送语义 | 不排队；非 `OPEN` 抛 `IllegalStateException` | **保留** | **保留** | 明确的背压归属 | — | 兼容 |
| 14 | `onClose` 参数 | `(code, reason, remote)`，`reason` 可为 `null` | `(code, reason)`，`reason` 永不为 `null`；`code = -1` 表示无关闭帧 | **简化** | 少一个要解释的布尔；调用方不用判空 | 「谁发起的关闭」需自行记录（调用方本来知道） | 破坏性 |
| 15 | 公共 `close(code, reason)` | client / session 各有 2 参重载 + 关闭码 `[1000,4999]` 校验 | 只留无参 `close()`，关闭码内部常量化 | **删除** | −2 公共方法 −1 条校验规则 −1 个 validator 方法 | 无法用自定义码踢人（业务可用 `session.close()` + 自己的原因记录） | 破坏性 |
| 16 | `onStart` / `onStop` | 服务端 2 个默认回调 | 删除 | **删除** | −2 回调（只通知刚发生的动作） | 无 | 破坏性 |
| 17 | 监听器抽象度 | client 4 个抽象 + 2 默认；server 3 抽象 + 3 默认 | **全部 `default {}`** | **简化** | 最小实现从 7 个空方法体降到 0；不再被迫实现不关心的事件 | 「空监听器」成为合法写法 → 属使用者选择 | 破坏性（源码） |
| 18 | 回调内 `connect()` | 禁止（可能重入 I/O 线程） | **允许**（幂等 + 每次重连另起线程） | **简化** | 去掉一条禁忌；「在 `onClose` 里手动重连」成为合法写法 | 需保证 `connect()` 绝不在调用线程内做 I/O | 行为放宽 |
| 19 | 回调内 `server.stop()` | 禁止 | **保持禁止** | **保留** | 避免在（接受线程上的）`onError` 回调里自 join | — | 兼容 |
| 20 | 状态机 / 关闭收敛 / `onClose` 恰好一次 | 有 | **保留**（移入内部） | **保留** | 这些是模块最值钱的正确性资产 | — | 兼容 |
| 21 | RFC6455 帧 / 握手 / 掩码 / 分片 / 16 MiB / 关闭码映射 | 有 | **保留**（不改协议语义） | **保留** | 协议正确性不回退 | 16 MiB 仍是内部常量 | 兼容 |
| 22 | `wss`（客户端）+ 主机名校验 | 有 | **保留** | **保留** | 第三方 HTTPS/WSS 端点必需 | — | 兼容 |
| 23 | 服务端仅 `ws` | 有 | **保留**（并在文档写明「不做 + 需 TLS 时的做法」） | **保留** | 证书管理不属本模块 | 若后续要做，是新增公共 API，需先立契约 | 兼容 |
| 24 | `aifei-tools` 依赖 | `optional`，仅用于握手 1 处 SHA-1 | 内联 `MessageDigest.getInstance("SHA-1")`，**删依赖** | **删除** | −1 依赖 + 「运行时零第三方依赖」从「附带可选依赖」变成字面事实 | 6 行 JDK 代码替代；`NoSuchAlgorithmException` 已是既有的 `IOException` 分支 | 依赖面变化（消费方不感知） |
| 25 | `internal` / `internal.jdk` 分包 | 两层 | 合为一层 `internal` | **简化** | −1 包 −1 层导航；10 个类一目了然 | 门禁断言不依赖包内层数（仅断言根包类型数与 `aifei` 包存在性） | 内部，不承诺 |
| 26 | `WebSocketUtil` | 2 个工厂方法 | **保留**（同签名） | **保留** | 程序化路径的唯一入口；`Util` 后缀合规 | — | 兼容 |
| 27 | 两个 `Plugin` + 单例 `@Inject` | 有 | **保留**（构造器 2 参 / 3 参 → 只有 2 参） | **简化** | −2 构造器 | 对象编解码删除后 3 参无意义 | 破坏性（构造器） |
| 28 | 契约测试基类 + 子类 | `ClientContractTest`/`ServerContractTest` 抽象基类 + 2 个继承类 | 单实现 → 直接按公共 API 断言，不再分基类/子类 | **简化** | −2 测试类；断言路径短一跳 | 若将来出现第 2 个传输实现，再抽基类 | 仅测试结构 |
| 29 | 目标/文档漂移 | `design.md §7.1` 称「无 Central 发布 profile」 | 同步修正 | **新增（文档）** | 消除 1 处矛盾 | — | 无 |

### 3.3 用户点名的设计点逐条结论

| 设计点 | 结论 | 理由（一句话） | 依赖决策 |
| --- | --- | --- | --- |
| `WebSocketUtil` | **保留** | 公共 API 零实现类型时，它是唯一的程序化取用入口；纯工厂用 `Util` 合规 | D7 |
| `Message` 载体 | **删除** | 协议只有文本/二进制两态，两个 `default` 回调比「载体 + 类型分叉」更直白 | D2 |
| `MessageCodec` / `send(Object)` / `broadcast(Object)` | **删除** | `decode` 全仓零调用，模块不内置 JSON，业务一行字符串化等价 | D1 |
| `ConnectionState` 枚举 | **删除** | 公共面只需回答「能不能用」；中间态调用方无法决策 | D3 |
| 3 个异常类型 | **合并为 1 个** | 编解码异常失去宿主，剩下只有一类「运行态故障」 | D8 |
| `ClientConfig`/`ServerConfig` 继承 `WebSocketConfig` | **删除基类** | `codec` 删除后基类只剩 1 个字段 + 2 处协变覆写 | D1 |
| `onReconnect`/`onReconnectExhausted` | **删除** | 前者只播报既定计划、无法干预；后者绑定的「终态」随无限重试消失 | D4 |
| `onStart`/`onStop` | **删除** | 通知的正是调用方刚调用的 `start()` / `stop()` | — |
| 心跳（客户端 + 服务端） | **保留，两端共用一套**；默认 30 秒开启 | 死连接发现与保活是真实需求；默认开启避免「装了却没保活」 | D5 |
| 自动重连全套参数 | **删除**（收进 `Backoff` 常量） | 行业默认即「退避封顶、无限重试」，参数属偶发调优 | D4 |
| 会话空闲回收 | **删除** | 业务策略（多久不说话踢人），不该由传输模块代管 | D5 |
| 客户端 `wss` / 服务端仅 `ws` | **保留** | `wss` 是连第三方的刚需；服务端 TLS 需证书管理，明确「不做」并给出替代做法 | — |
| headers 配置 | **保留** | 第三方鉴权 token 必须能进握手请求 | D6 |
| `reuse-address` / `max-pending-connections` | **删除** | 默认值即真实取值，属「把常量变成配置项」 | D6 |
| `onClose(code, reason, remote)` 的 `remote` 与 `-1` 哨兵 | **删 `remote`，保留 `-1`**；`reason` 永不为 `null` | 布尔冗余且语义有歧义；`-1` 已写入契约且避免与 `1006` 混淆 | D2/D3 |

### 3.4 保留的能力清单（防误伤）

以下能力看似可砍，实为重设计里**必须原样保留**的部分，实施阶段不得顺手简化：

- 四态内部状态机与「`onClose` 恰好一次」的关闭收敛。
- RFC6455 掩码规则（客户端必掩、服务端不掩）、7/16/64 位长度、`continuation` 分片 + 控制帧穿插、控制帧 `≤125` 且不得分片。
- 16 MiB 聚合上限与 `1009` 关闭；`1002` / `1007` 错误映射；`-1` 无关闭帧哨兵。
- 客户端 `wss` 的**主机名校验**（`SSLParameters` 的 HTTPS endpoint identification），不得只握手不验身份。
- 握手 `Sec-WebSocket-Accept` 计算式与 GUID 字面量唯一出现。
- 心跳 `1.5 ×` 探活比例；ping / pong 不上浮、收到 ping 自动回 pong。
- 「用户主动 `close()` 永不自动重连」；重连不在传输线程内发起。
- 发送不排队、非 `OPEN` 抛 `IllegalStateException`、广播跳过已关闭会话。
- 配置默认值单点定义（只在配置对象内，loader 不硬编码默认值）；配置错误表现为**应用启动失败**。
- 回调保护（监听器抛错转投 `onError`，不中断传输线程）。
- 规则唯一定义点纪律与架构门禁的**强度**（`java.sql.*`、`org.java_websocket.*` 全模块禁、框架类型只在 `aifei` 包）。

---

## 4. 约束突破点（需用户明确同意）

现有模块 `AGENTS.md` 与 `docs/design.md` 中的下列条目在本提案下**会被改写或放宽**，按根 `AGENTS.md` 的纪律，必须由用户逐项同意后才能实施：

| # | 现有约束条目 | 提案要求 | 突破范围 |
| --- | --- | --- | --- |
| B1 | 「公共面精确 15 类型（全部在根包）」，门禁 `publicSurfaceExact` 断言 15 | 改为 **9**，同步改门禁期望值 | 仅数量；「新增公共类型先过设计决策」的纪律保留 |
| B2 | 「两个子能力 / 传输唯一内建 / 无 SPI / `WebSocketUtil` 与 Plugin 直接 `new` JDK 实现」 | **保留，不突破** | — |
| B3 | 行为契约红线：`connect()` 在非 `CLOSED` 抛 `IllegalStateException`；`start()` 重复抛错 | 改为**幂等无操作** | 状态机的对外可观察语义 |
| B4 | 行为契约红线：`onClose(code, reason, remote)` 与 `onStart`/`onStop`/`onReconnect`/`onReconnectExhausted` 回调 | 删 `remote`、删 `onStart`/`onStop`/`onReconnect*`；监听器改全 `default`；`reason` 永不为 `null` | 回调签名与集合 |
| B5 | 行为契约红线：「空闲会话回收按 `sessionIdleTimeoutSeconds` 扫描、pong 计入活跃」 | 整条删除 | 移除一项服务端行为 |
| B6 | 行为契约红线：「连续失败达 `maxRetries` 进入终态并触发 `onReconnectExhausted`」；「心跳/重连默认关闭」 | 改为无限重试 + 内置退避；心跳与重连**默认开启** | 默认值与重连策略 |
| B7 | 行为契约红线：「`send*` 仅 `OPEN` 时成功，否则抛 `IllegalStateException`」 | **保留，不突破** | — |
| B8 | 「唯一定义点」表含 `internal.MessageCodecs`、`refreshSessionActivity` | 删除相应条目，补 `Backoff` 常量、心跳周期与 1.5× 比例的定义点 | 定义点清单 |
| B9 | 「公共 `close(int, String)` + 关闭码 `[1000,4999]` 校验」 | 公共面取消该重载与该校验规则 | 公共方法与校验规则 |
| B10 | 「`onError` 参数为 `WebSocketConnectionException`」 | 改为 `WebSocketException`（唯一类型） | 异常类型 |
| B11 | 「回调内禁止 `connect()`」 | 放开（`connect()` 幂等且不阻塞） | 使用禁忌收窄 |
| B12 | `docs/design.md §4.9`「`WebSocketConfig` 为 `abstract class`」等章节 | 随公共面整体重写 | 文档 |
| B13 | 模块 `AGENTS.md` 读写规则：本轮只出提案，未获同意前不改任何既有文件 | 同意后按 §7 任务执行 | 流程 |

> 未被突破的约束：Java 8 基线、公共面零第三方 / 零框架类型、传输层自实现 RFC6455 且不引第三方 WS 库、`cn.aifei:aifei` 为 `provided`、门禁强度不放宽、每类规则唯一单一定义点、注释规范与版权块。

---

## 5. 决策选项清单（供用户拍板）

> 说明：每项独立互斥；「推荐」是本文 §2–§3 采用的形态。**A/B/C 之外的组合若被选择，视为混合方案，需明确各子项。**

### D1 对象编解码路径（影响最大）

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）删除** | 删 `MessageCodec`、`send(Object)`、`broadcast(Object)`、`session.send(Object)`、`internal.MessageCodecs`、3 参 Plugin 构造器、`WebSocketConfig` 基类；业务侧 `ws.send(json.write(order))` | −1 公共类型、−3 公共方法、−1 internal 类、−2 构造器、−1 条错误规则、−1 章 README；业务需自带 JSON 库（本来就要） |
| B 只留 `encode` | 保留编解码器但删掉零调用的 `decode`，`MessageCodec` 仍是 1 方法接口 | −1 公共方法（`decode`）；仍付：+1 公共类型、+2 重载、+2 构造器、+1 条「未配置编解码器」规则；且必须保留 `Message` 载体 |
| C 保留现状 | `encode` + `decode` + 三条 `send(Object)` 重载 | 保留全部现状成本（含永不被调用的 `decode`） |

**推荐 A**：模块不内置 JSON，「对象编解码」在这一层没有净收益；`decode` 更是从未被调用。

### D2 消息载体与回调形态

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）删 `Message`** | 回调拆为 `onText(String)` / `onBinary(byte[])`（均 `default {}`）；发送仍是 `send(String)` / `send(byte[])` | −1 公共类型（140 行）、−1 条「对二进制调 `asText()` 抛异常」规则；回调方法数 1→2（但全默认，写哪个用哪个） |
| B 保留 `Message` | 回调 `onMessage(Message)` | 保留 `isText()` 分叉与 `asText/asBytes` 类型不符异常；保留「防御性拷贝 / `equals` / `size`」等必须记住的细节 |
| C 只支持文本 | 删 `Message`，只留 `onText(String)`；删 `send(byte[])`、`broadcast(byte[])`、`onBinary` | 最激进：`ClientListener` 可做 `@FunctionalInterface`，可直接 lambda 传参（`createClient(cfg, this::onNotice)`）；**代价**：无法接二进制端点（行情/语音/文件类第三方） |

**推荐 A**。若目标是「最小可用且够用」，C 也自洽——但会用二进制端点的人必须改库，属不可逆选择。

### D3 连接状态表达与重复调用语义

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）** | 删 `ConnectionState` 与 `state()`；留 `isOpen()`（client / session）与 `isStarted()`（server）；`connect()` / `start()` **幂等**；两端只留无参 `close()` | −1 公共类型、−2 公共方法（`state()`）、−2 公共方法（`close(code,reason)`）、−1 条关闭码校验规则；调用方无法观测 `CONNECTING` / `CLOSING` |
| B | 删枚举，但 `connect()` / `start()` **仍抛** `IllegalStateException` | 调用方必须先 `isOpen()` 或 `try/catch` 才能安全连——「先查状态再动作」的路径回来了 |
| C 保留现状 | 保留 `ConnectionState` + `state()` + 抛错语义 + `close(code, reason)` | 保留 4 态概念、枚举类型、关闭码范围校验；调用方要多记一套状态机 |

**推荐 A**：`close()` 的自定义关闭码与「中间态可观测」是仅有的两处能力损失，都不构成业务阻塞。

### D4 自动重连策略

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）内置开启、无配置键** | 断线即重连：500ms→翻倍→封顶 30s、固定 20% 抖动、无限重试；`close()` 停止；无 `onReconnect*` 回调 | −4 配置键、−2 回调、−1 概念（终态）；**无法关闭自动重连**（要停就 `close()`）；无法限制重试次数 |
| B 保留 1 个开关 | 保留 `websocket.client.auto-reconnect`（默认 `true`），其余退避参数仍内置 | +1 配置键、+1 setter；给「必须由上层控重连」的人一个开关 |
| C 保留现状 | 5 个键 + 2 个回调 + 终态语义 | 保留「默认关闭 → 线上静默不重连」的陷阱，及「`onReconnect` 无法干预」的空回调 |

**推荐 A**。若担心「无限重连」在**某些**场景不可接受，B 是最小成本回退。

### D5 服务端保活与回收

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）** | 两端共用心跳，**默认 30 秒开启**（`heartbeat-seconds = 0` 可关）；**删除**主空闲会话回收（键、扫描线程、活跃刷新、「pong 计入活跃」规则一并删） | −1 配置键、−1 线程、−1 internal 入口、−1 条规则；「踢掉静默连接」需业务自写定时器（3 行） |
| B 都保留（默认值可调） | 心跳（默认 30s）+ 空闲回收（键保留，默认 `0` 禁用） | 保留 2 套机制与它们的区别解释；多 1 个线程 |
| C 都删 | 不提供心跳、不提供回收（连接死掉靠 TCP 读错误发现） | −2 配置键、−2 线程；**风险**：经代理/NAT 的半开连接可能长时间不被发现 |

**推荐 A**。C 的收益（少 2 个键）不足以抵消「死连接发现慢」的运维成本。

### D6 配置键裁剪口径

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）** | 只有 `uri` / `port` / `heartbeat-seconds`×2 / `header.<name>` = **5 个定义点**；`host`（固定 `0.0.0.0`）、`connect-timeout`（常量 5000ms）、`reuse-address`、`max-pending-connections` 全部删除 | 键 15→5；多网卡绑定、慢网络调大连接超时需改代码 |
| B A + 2 键 | 额外保留 `websocket.server.host` 与 `websocket.client.connect-timeout-millis` = 7 个定义点 | 覆盖多网卡与慢网络两种部署 |
| C 保留现状 | 15 个定义点 | 保留 4 个几乎从不改的键与对应 setter |

**推荐 A**；若部署环境存在多网卡或已知慢连接场景，选 B。

### D7 装配与多实例取用

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）** | 两个 `Plugin`（各 1 个 2 参构造器）+ `@Inject` 各一个单例 + `WebSocketUtil` 程序化创建多实例（调用方自持引用） | 多实例不经容器/配置中心，需代码装配；不引入实例名 |
| B 加命名实例 | 对齐 `aifei-mq`：`websocket.client.names = a,b` 前缀键 + `WebSocketKit.use(name)`；`@Inject` 只对应主实例 | +1 公共类型（`WebSocketKit`）+ 命名实例配置模型 + 配置键按实例倍增 |
| C 合并为一个 `WebSocketPlugin` | 一个插件同时装配两端 + 静态门面 | 只做服务端或只做出站的应用被迫引入另一端（与「两端生命周期独立」冲突） |

**推荐 A**。选 B 的前提是「一个应用要多条出站连接且要经配置中心声明」——若确有该场景，B 比 A 更合适。

### D8 异常模型

| 选项 | 含义 | 代价 / 影响面 |
| --- | --- | --- |
| **A（推荐）1 个** | 只留 `WebSocketException`（运行态故障）；参数错/状态错用 `IllegalArgumentException` / `IllegalStateException` | −2 公共类型；无法按子类区分失败类别（靠 `message` 与 `cause`） |
| B 2 个 | `WebSocketException` + 1 个连接子类（`WebSocketConnectionException`） | 保留「传输失败可单独 catch」的便利；+1 公共类型 |
| C 0 个 | 不定义模块异常，运行态失败用 `IllegalStateException` / `UncheckedIOException` | 公共面最小，但调用方无法用类型区分「本模块故障」与「其它 `IllegalStateException`」 |

**推荐 A**。若业务侧确实需要「只处理传输故障」的 catch 分支，选 B。

---

## 6. 影响面

| 面 | 影响 | 说明 |
| --- | --- | --- |
| `aifei-websocket` 主源码 | 22 个文件改写 / 新增，7 个文件删除 | 见 §2.7 文件清单 |
| `aifei-websocket` 测试 | 14 类 123 例 → 预估 9 类 ≈85 例 | 删 `MessageTest` / `ConnectionStateTest` / `ConfigChainTest`；契约基类并入实现测试；`ArchitectureBoundaryTest` 期望值 15→9；`WebSocketConfigLoaderTest` 键集重写；协议与回环用例保留并调整回调签名 |
| `aifei-websocket-demo` | 7 个文件改动 | `app-config.txt`（15 键→5 键）、`DemoClientListener`（→ `onText`/`onBinary`，去重连回调）、`DemoServerListener`（`onClose` 3 参，去 `onStart`/`onStop`）、`WebSocketDemoService`（`state()`→`isOpen()`，`clientState` 字段改由 `isOpen()` 派生）、`README.md`（配置表与演示说明）、`AGENTS.md`（极简约束里的公共面描述）；页面 JS / HTML **可保持不变**（沿用 `clientState` / `serverStarted` / `serverPort` 三个 JSON 字段名） |
| 仓库级文档 | 3 处 | `docs/本地验证与发布.md §2.1`（用例数 123 → 实测值）、根 `README.md`（第 93–102、301 行片段）、`CODEBUDDY.md`（第 270–275、433 行片段，含「根包公共类型精确 15 个」表述） |
| 依赖 | `aifei-tools`（optional）删除 | 消费方无感知；模块的「运行时零第三方依赖」变为字面事实 |
| 版本 | 仍为 `1.0.0-SNAPSHOT` | 未发布，无兼容包袱（按版本纪律不升位） |
| 既有文档 | 全部需重写 | `README.md`（460→约 260 行）、`docs/design.md`（1216→约 600 行）、`docs/testing.md`（82 行）、`AGENTS.md`（79 行） |

---

## 7. 实施任务预览（决策确定后执行）

> 本轮不实施。下表用于让用户看清「决策 → 工作量 → 文件」的对应关系；文件与任务一一归属，无文件重复、无文件遗漏。

| 任务 | 内容 | 文件（相对 `aifei-websocket/`） | 依赖 |
| --- | --- | --- | --- |
| **T01** | 基础设施与公共契约：清依赖、定契约（根包 9 类型） | `pom.xml`、`src/main/java/cn/hg/aifei/websocket/WebSocketException.java`、`ClientConfig.java`、`ServerConfig.java`、`WebSocketClient.java`、`ClientListener.java`、`WebSocketServer.java`、`ServerListener.java`、`WebSocketSession.java`、`WebSocketUtil.java` | — |
| **T02** | 内部共享单点（校验 / 退避 / 回调保护） | `src/main/java/cn/hg/aifei/websocket/internal/WebSocketValidator.java`、`Backoff.java`、`ListenerGuard.java` | T01 |
| **T03** | 协议件（握手 / 帧 / Socket） | `.../internal/Rfc6455Handshake.java`、`Rfc6455FrameCodec.java`、`JdkSocketUtil.java` | T01 |
| **T04** | 单条连接传输体（读循环 / 写 / 关闭握手 / 心跳） | `.../internal/JdkWebSocketConnection.java` | T02、T03 |
| **T05** | 客户端实现（幂等状态机 + 内置重连） | `.../internal/JdkWebSocketClient.java` | T04 |
| **T06** | 服务端实现（接受 / 会话表 / 广播 / 启停） | `.../internal/JdkWebSocketServer.java`、`JdkWebSocketSession.java` | T04 |
| **T07** | 装配层（两个 Plugin + 配置解析） | `.../aifei/WebSocketConfigLoader.java`、`WebSocketClientPlugin.java`、`WebSocketServerPlugin.java` | T05、T06 |
| **T08** | 测试重写与门禁 | `src/test/java/cn/hg/aifei/websocket/ArchitectureBoundaryTest.java`、`WebSocketClientTest.java`、`WebSocketServerTest.java`、`LoopbackTest.java`、`BackoffTest.java`、`WebSocketConfigLoaderTest.java`、`internal/Rfc6455FrameCodecTest.java`、`internal/Rfc6455HandshakeTest.java`、`internal/JdkWebSocketConnectionTest.java`、`docs/testing.md` | T07 |
| **T09** | 模块文档重写 | `README.md`、`docs/design.md`、`AGENTS.md` | T08 |
| **T10** | 示例工程与仓库级文档同步 | `aifei-websocket-demo/src/main/resources/app-config.txt`、`.../demo/ws/DemoClientListener.java`、`.../demo/ws/DemoServerListener.java`、`.../demo/service/WebSocketDemoService.java`、`aifei-websocket-demo/README.md`、`aifei-websocket-demo/AGENTS.md`、`docs/本地验证与发布.md`、根 `README.md`、`CODEBUDDY.md` | T09 |

**删除清单（不占任务，随 T01/T07 一并移除）**：`Message.java`、`MessageCodec.java`、`ConnectionState.java`、`WebSocketConfig.java`、`WebSocketCodecException.java`、`WebSocketConnectionException.java`、`internal/MessageCodecs.java`；测试 `MessageTest.java`、`ConnectionStateTest.java`、`ConfigChainTest.java`、`ClientContractTest.java`、`ServerContractTest.java`、`internal/jdk/JdkWebSocketClientTest.java`、`internal/jdk/JdkWebSocketServerTest.java`；`internal/jdk/` 目录（T03–T06 的类迁至 `internal/`）。

**建议实施顺序**：T01 → T02/T03（可并行）→ T04 → T05/T06（可并行）→ T07 → T08 → T09 → T10。验证口径：各阶段在模块根目录 `mvn clean verify`，0 failure / 0 error。

---

## 8. 依赖清单

| 坐标 | 版本 | scope / optional | 用途 | 变化 |
| --- | --- | --- | --- | --- |
| `cn.aifei:aifei` | `1.1.2`（由根 BOM 管理） | `provided` | `Plugin` / `Prop` / `AopKit` | 不变 |
| `junit:junit` | `4.13.2`（由根 BOM 管理） | `test` | 单元 / 回环 / 门禁测试 | 不变 |
| ~~`io.github.gollyhu:aifei-tools`~~ | — | — | 仅握手 1 处 SHA-1 | **删除**（内联 `MessageDigest.getInstance("SHA-1")` + `Base64`，6 行 JDK 代码） |

- 版本管理：模块 `pom.xml` 继续 `import` `aifei-eco-bom:1.0.0-SNAPSHOT`，不自行写版本号。
- Java 8 基线不变（`source` / `target` = `1.8`，主 JAR class major version = 52）。
- **零第三方运行时依赖**、**零日志门面**不变（运行态故障经异常与 `onError` 上浮）。
- 无新增依赖；不引第三方 WS 库（选型门禁：公共面零第三方类型 + 传输自实现 RFC6455）。

---

## 9. 跨文件约定（工程师与 QA 共同遵守）

| 项 | 约定 |
| --- | --- |
| 包名 | 根包 `cn.hg.aifei.websocket`；接入包 `cn.hg.aifei.websocket.aifei`；内部 `cn.hg.aifei.websocket.internal`（两层合并后**不再有** `internal.jdk`） |
| 公共面边界 | 根包恰 9 个类型；`cn.aifei.*`（非本模块）只允许出现在 `aifei` 包；`org.java_websocket.*`、`java.sql.*` 全模块禁止（门禁断言保持强度） |
| 内部类型 | `internal` 包内实现类可 `public`（装配需要），但**不属公共 API**，消费方不得引用 |
| 命名 | 无状态工厂 `XxxUtil`；接口名词性（`WebSocketClient` / `WebSocketSession`）；配置值对象访问器不带 `get`（`uri()` / `port()` / `heartbeatSeconds()`）；boolean 读取 `isOpen()` / `isStarted()` |
| 异常与消息 | 用户错误用 `IllegalArgumentException` / `IllegalStateException`；运行态故障一律 `WebSocketException`；异常消息**不含第三方类型名**、不含内部文档章节号与追踪编号 |
| 错误消息格式 | 配置错误统一 `websocket config invalid: <键>=<值>, reason=<原因>`（唯一定义点在 `WebSocketConfigLoader`） |
| 关闭码常量 | `1000` 正常关闭、`1001` 服务端 GOING_AWAY、`1002` 协议错误、`1007` 非法数据、`1009` 消息过大；`-1` 表示「无关闭帧」；常量集中在 `internal.Rfc6455FrameCodec`（与 `JdkWebSocketConnection` 引用同一处，不得各写一份） |
| 上限与默认值常量 | 分片聚合上限 16 MiB（`Rfc6455FrameCodec`）；连接超时 5000ms、心跳默认 30s、探活比例 1.5×、退避 500ms / 封顶 30s / 抖动 0.2（`Backoff` + 配置对象） |
| 回调约定 | 全部 `default {}`；回调内可 `send` / `close` / `connect`，**禁止 `server.stop()`**；回调内不做耗时阻塞；抛出的异常由 `ListenerGuard` 转投 `onError` |
| 配置默认值 | 只在配置对象内定义；loader 只覆写存在的键 |
| 注释 | 公共类型与公共成员必须写 javadoc（`@param` / `@return` / `@throws`）；每个方法（含私有）至少一行说明；只写最终事实，不写设计过程与编号 |
| 版权块 | 新增 / 保留的 Java 文件统一使用根 `AGENTS.md` 规定的版权块，不改写 |

---

## 10. 待明确事项与假设

1. **假设**：`aifei-websocket` 的消费方除仓内 `aifei-websocket-demo` 外为空（`1.0.0-SNAPSHOT` 未发布）。若有仓外私有消费方，D2/D3/D4 的默认值变更需提前告知。
2. **待确认**：默认开启心跳（D5-A）是否会被「我方服务端 ping 频率」这类外部对端限制约束？若第三方 WS 服务对 ping 频率有限制，需保留把默认值降到 0 的余地（键保留，默认值可调）。
3. **待确认**：不要重连终态是否可接受（D4-A/B）。若某些场景必须「重试 N 次后放弃并由上层报警」，建议先按 A 实施，由业务在 `onClose` 内计数后 `close()`（README 给示例），而不是把 4 个参数留在公共配置里。
4. **待确认**：`websocket.server.host` 与 `connect-timeout-millis`（D6-B）在你们的部署环境是否需要？若部署在容器/多网卡上，建议取 B。
5. **待确认**：删除 `close(int, String)`（D3-A）是否可接受。若业务有「按自定义关闭码踢人」的需求（如 `4001` 令牌失效），需在 D3 选 B/C 或在该场景改走 `session.close()` + 业务侧通知。
6. **待确认**：`docs/本地验证与发布.md §2.1`（用例数登记）与根 `README.md` / `CODEBUDDY.md` 属仓库级文档，本轮提案不改；实施时是否允许同步（T10）。
7. **记录（本提案不改）**：`docs/design.md §7.1` 与 `pom.xml` 的 Central 发布 profile 存在 1 处矛盾；`docs/计划/aifei-eco-modules 模块规划与排期.md:150` 仍称 `aifei-websocket` 使用「后端扩展点 + 静态注册表 + 命名实例」范式（实际早已删除）。这两处属文档面偏差，建议在 T09/T10 顺带修正。
8. **假设**：D7 选 A（不引入命名实例/`WebSocketKit`）时，多连接场景完全由调用方持有实例；`WebSocketUtil` 返回的实例不自动 `connect()` / `start()`（与现状一致）。
9. **假设**：服务端保持仅 `ws`；需要 TLS 时由前置代理终结（README 写明替代做法）。
10. **风险**：默认开启心跳 + 无限重连会让「对端不可达」表现为持续的后台重试（每 30s 一次 connect 尝试）。这是有意的（对齐 `aifei-mq`「只校验配置不校验连通性」的约定），但 README 必须写明这条语义，否则用户会在「以为连上了」的错觉下排查。

---

## 11. 参考（本次实测阅读的文件）

| 类别 | 文件 |
| --- | --- |
| 约束 | 根 `AGENTS.md`、`docs/极简设计准则.md`、`.codebuddy/rules/engineering-standards.md`、`.codebuddy/rules/quality-gates.md`、`aifei-websocket/AGENTS.md` |
| 模块文档 | `aifei-websocket/README.md`、`docs/design.md`、`docs/testing.md` |
| 模块源码（全部 29 个类） | 根包 15 类、`internal` 4 类、`internal.jdk` 7 类、`aifei` 3 类；`pom.xml` |
| 示例工程 | `aifei-websocket-demo`：`DemoAppConfig`、`DemoClientListener`、`DemoServerListener`、`WebSocketDemoService`、`app-config.txt`、`README.md`、`webapp/assets/js/ws-test.js`、`webapp/view/ws/index.html` |
| 同仓极简口径参照 | `aifei-http/README.md`（极简设计）、`aifei-mq/README.md`、`aifei-mq/aifei/MqPlugin.java`、`aifei-http/aifei/HttpPlugin.java`、`aifei-sentinel/README.md` |
| 背景（已过时，仅参照） | `docs/评审/aifei-eco-modules 极简设计评审与改造探索.md §5.6` |
| 仓库级登记 | `docs/本地验证与发布.md §2.1`、根 `README.md`、`CODEBUDDY.md`、`docs/计划/aifei-eco-modules 模块规划与排期.md` |
