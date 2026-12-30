# aifei-websocket

## 定位与场景

`aifei-websocket` 为 aifei 应用补齐 WebSocket 双向通信能力，含两个**独立装配、独立生命周期**的子能力：

- **客户端**：主动连接第三方 WebSocket 服务，收发文本 / 二进制消息，内置心跳与断线自动重连。
- **服务端**：让 Aifei 应用接收 WebSocket 连接、管理会话并向全部会话广播。

适合：对接第三方 WS 推送、给浏览器或客户端应用的某个业务场景推送通知、进程内回环演示。不适合：需要大流量扇出、背压或消息可靠投递的 IM / 网关场景（本模块不提供发送队列与重投，见「深入使用」的业务缓冲示例）；服务端只支持明文 `ws`，需要 TLS 时由前置代理终结。

## 5 分钟快速开始

### 1. 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-websocket</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

`cn.aifei:aifei` 为 `provided`，由应用自带；**运行时零第三方依赖**（传输层是内建 JDK 实现），不需要额外引入传输库或日志绑定。

### 2. 配置（`app-config.txt`）

每个必填键对应一个子能力，装哪个插件就配哪一侧（缺失即应用启动失败）：

```properties
websocket.server.port = 18091
websocket.client.uri = ws://127.0.0.1:18091/ws
```

心跳默认 30 秒，需要调整时再加 `websocket.server.heartbeat-seconds` / `websocket.client.heartbeat-seconds`（`0` 表示禁用）。全部配置键见「参考 · 配置键总表」。

### 3. 装配（`AppConfig`）

监听器是对象引用，经插件构造器传入；插件启动时解析配置、建实例、注册为单例，应用里用 `@Inject` 取用：

```java
@Override
public void config(Plugins plugins) {
    plugins.add(new WebSocketServerPlugin(p, new OrderReceiptListener()));
    plugins.add(new WebSocketClientPlugin(p, new OrderUpstreamListener()));
}
```

两个监听器的方法**全部有默认实现**，按需覆写即可（最小监听器只需覆写想处理的那一个回调）：

```java
/** 服务端监听器：收到对端上报的订单文本后回执。 */
public class OrderReceiptListener implements ServerListener {

    @Override
    public void onText(WebSocketSession session, String text) {
        session.send("{\"type\":\"ack\"}");
    }
}

/** 客户端监听器：打印上游推送；断开、异常等回调保持默认实现。 */
public class OrderUpstreamListener implements ClientListener {

    @Override
    public void onText(String text) {
        System.out.println("upstream: " + text);
    }
}
```

### 4. 看到一个结果

```java
@Path("/order/notify")
public class OrderNotifyService {

    @Inject
    WebSocketClient client;   // 装配入口注册的客户端单例；服务端用 @Inject WebSocketServer

    /** 把订单通知发给对接方。 */
    @Path("send")
    public String send(@Para(name = "orderJson") String orderJson) {
        client.send(orderJson);
        return "sent";
    }
}
```

访问一次 `GET /order/notify/send?orderJson=...`，对端收到文本即链路打通；仓库另带示例工程 `aifei-websocket-demo`（含浏览器演示页），可直接看到建连、收发与断线重连。

## 常用用法

### 监听器回调

两个监听器的方法都有默认实现，签名如下：

| 监听器 | 回调 | 触发时机 |
| --- | --- | --- |
| `ClientListener` | `onOpen()` | 每次建连成功（含自动重连成功） |
| | `onText(String text)` | 收到一条完整文本消息 |
| | `onBinary(byte[] bytes)` | 收到一条完整二进制消息 |
| | `onClose(int code, String reason)` | 连接终结（每次连接尝试恰好一次） |
| | `onError(Throwable error)` | 运行态故障；`error` 均为 `WebSocketException` |
| `ServerListener` | `onOpen(WebSocketSession session)` | 新会话握手完成、登记入册后 |
| | `onText(WebSocketSession session, String text)` | 收到某会话的一条完整文本消息 |
| | `onBinary(WebSocketSession session, byte[] bytes)` | 收到某会话的一条完整二进制消息 |
| | `onClose(WebSocketSession session, int code, String reason)` | 会话终结（此时仍可读 `id()` / `remoteAddress()`） |
| | `onError(WebSocketSession session, Throwable error)` | 会话级或服务器级（`session` 为 `null`）故障 |

回调里抛出的异常会被模块捕获并转投 `onError`，不会中断收发线程。

### 发送与广播

```java
// 客户端发文本 / 二进制；连接未就绪时抛 IllegalStateException，消息不排队、直接丢弃
client.send("{\"type\":\"ping\"}");
client.send(new byte[]{1, 2, 3});

// 服务端向全部会话广播；会话级 send 只发给一个会话
server.broadcast("{\"type\":\"notice\"}");
session.send("{\"type\":\"ack\"}");
```

### 会话与状态

```java
client.isOpen();               // 已建连且可收发
server.isStarted();            // 已启动且未停止
server.port();                 // 实际绑定端口；未启动为 0
Collection<WebSocketSession> sessions = server.sessions();   // 会话快照（不可变）
session.id();                  // 会话标识
session.remoteAddress();       // 对端地址，形如 127.0.0.1:53211
session.isOpen();
session.close();               // 关闭单个会话
```

### 启停与关闭

```java
client.connect();   // 异步发起连接；已有连接时无效果
client.close();     // 关闭当前连接并停止自动重连；此后不再自动重连，直到再次 connect()
server.start();     // 绑定端口并开始接受连接；已启动时无效果
server.stop();      // 停止接受新连接、向全部会话发 1001 关闭帧、释放端口；未启动时无效果
```

`connect()` / `close()` / `start()` / `stop()` 都幂等，不需要先查状态再动作。

### 异常

只有一种业务异常：`WebSocketException`（运行态故障，如建连失败、握手被拒、写出失败、心跳超时）。参数不合法（空值、地址协议不是 `ws://` / `wss://`、端口越界、心跳秒数越界、请求头含 CR / LF）抛 `IllegalArgumentException`；非 `OPEN` 时发送抛 `IllegalStateException`。

## 深入使用

### 断线后恢复：把重连期间的通知补发出去

**业务问题**：客户端内置了自动重连，但「重连期间的业务消息」本模块不管（发送不排队）。订单通知不能在断线时丢：业务侧把通知放进自己的队列，连接可用时冲刷，重连成功后在 `onOpen` 里再冲刷一次。

```java
/** 订单通知器：自建客户端，把断线期间的通知暂存在业务队列，重连成功后按序补发。 */
public class OrderNotifier implements ClientListener {

    private final Queue<String> pending = new ConcurrentLinkedQueue<String>();
    private WebSocketClient client;

    /** 按配置创建客户端并立即建连；由本对象持有客户端引用，供补发时发送。 */
    public void start(ClientConfig config) {
        client = WebSocketUtil.createClient(config, this);
        client.connect();
    }

    /** 登记一条订单通知：连接可用时立刻发出，否则留在队列等下一次 onOpen。 */
    public void notifyOrder(String orderJson) {
        pending.offer(orderJson);
        flush();
    }

    /** 连接可收发时按序冲刷队列；业务线程与重连线程都会调用，加锁保证每条通知只发一次。 */
    private synchronized void flush() {
        if (client == null) {
            return;
        }
        while (client.isOpen()) {
            String json = pending.peek();
            if (json == null) {
                return;
            }
            try {
                client.send(json);
            } catch (RuntimeException e) {
                // 连接恰好在此刻断开时留在队列，等下一次 onOpen 再补发
                return;
            }
            pending.poll();
        }
    }

    /** 每次建连成功（含自动重连成功）后补发积压的通知。 */
    @Override
    public void onOpen() {
        flush();
    }
}
```

用法是 `new OrderNotifier().start(ClientConfig.of("wss://push.example.com/ws"))`：队列与补发都在业务侧，模块只负责重连——无需关心退避参数，也没有重连回调可等，每次重连成功都会走一遍 `onOpen`。`flush()` 在 `onOpen` 的回调线程里也会执行，加锁后每条通知只会发出一次；发送失败时通知保留在队列里，不会丢。

### 服务端向全部在线会话推送公告

**业务问题**：后台改了一条公告，要让当前所有连着的客户端立刻看到。用 `broadcast` 即可，正在关闭的会话会被自动跳过，不会因为一个坏会话打断其余推送：

```java
/** 公告服务：广播给当前全部在线会话。 */
public class NoticeService {

    @Inject
    WebSocketServer server;

    /** 把公告推给所有已连接客户端。 */
    public void publish(String noticeJson) {
        server.broadcast(noticeJson);
    }
}
```

需要按业务条件挑人时，用 `server.sessions()` 拿快照后自行过滤再 `session.send(...)`（快照遍历期间新接入或已断开的会话不会影响遍历）。

### 按业务活跃度回收会话

**业务问题**：服务端不做空闲回收，长连接上的「僵尸会话」由业务自己判定。做法是业务维护自己的活跃时间（例如在 `onText` 里刷新），再配一个定时任务扫 `sessions()` 关掉不活跃的会话：

```java
// 业务侧的按需回收：每 60 秒扫一次会话快照，由业务自己的活跃度判定决定关谁
ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor();
cleaner.scheduleWithFixedDelay(() -> {
    for (WebSocketSession session : server.sessions()) {
        if (isIdle(session)) {        // isIdle：业务自维护的最近活跃时间判断
            session.close();
        }
    }
}, 60, 60, TimeUnit.SECONDS);
```

该定时任务由业务在应用停止时自行关闭；`session.close()` 幂等，重复关闭无副作用。

### 给第三方推送服务附上鉴权头

**业务问题**：第三方 WS 服务在握手时校验自建 token，不在 URL 上放凭据。用 `websocket.client.header.<name>` 前缀键配置，握手请求会带上这些头：

```properties
websocket.client.header.Authorization = Bearer eyJhbGciOi...
websocket.client.header.X-Client-Id = order-service
```

请求头只在建连握手时发出，运行时不能改：要换头就更新配置对象后 `close()` 再 `connect()`（每次建连都读当时配置），或直接新建一个客户端实例。

## 高级使用

### 程序化创建

多连接 / 非 aifei 环境：不用插件，直接按配置创建实例，由调用方决定何时建连 / 启动：

```java
ClientConfig config = ClientConfig.of("wss://push.example.com/ws")
        .setHeartbeatSeconds(20)
        .setHeaders(Collections.singletonMap("Authorization", "Bearer " + token));
WebSocketClient client = WebSocketUtil.createClient(config, listener);

ServerConfig serverConfig = ServerConfig.of(0)      // 0 = 由系统分配随机端口
        .setHeartbeatSeconds(0);                    // 0 = 禁用心跳
WebSocketServer server = WebSocketUtil.createServer(serverConfig, serverListener);
```

`WebSocketUtil.createClient` / `createServer` 返回的实例**不会自动建连或启动**：分别调用 `client.connect()` / `server.start()`；随机端口下用 `server.port()` 取实际端口。

### 自定义握手请求头与心跳间隔（程序化）

`ClientConfig` 的 setter 都可省略：`of(uri)` 后心跳为默认 30 秒、无附加请求头；`setHeaders(map)` 做副本保存，要求头名不含 `:`、头名与头值都不含 CR / LF，否则抛 `IllegalArgumentException`。

### 在 aifei 应用里同时用多个实例

`@Inject` 只能取到装配入口注册的那一个实例。要多条出站连接或多个监听端口，用 `WebSocketUtil` 自建实例并自行持有引用；它们与 `@Inject` 的实例互不影响，各自独立启停。

## 注意事项与技术难点

- **启动期配置错误会让应用启动失败**：错误自 `Plugin.start()` 抛出，消息形如 `websocket config invalid: websocket.client.uri=, reason=value is required`（含键名与实参），不会带着半套配置跑起来。`websocket.client.uri` 与 `websocket.server.port` 必填；整数键填了非整数同样在启动失败。
- **发送不排队**：连接非 `OPEN`（未连接、建连中、关闭中）时 `send` / `broadcast` 抛 `IllegalStateException` 且消息丢弃，不会缓存、不会在重连后补发；`broadcast` 对已关闭或关闭中的会话静默跳过，不中断其余会话。缓冲与补发由业务侧处理（见「深入使用」）。
- **`onClose` 恰好一次、`reason` 非空**：每次连接尝试的终结（主动关闭、对端关闭、握手/传输/心跳失败）都会收敛到同一关闭路径，`onClose` 恰好触发一次；`reason` 永不为 `null`（无原因时为 `""`）；中间没有收到关闭帧时 `code = -1`，本端主动 `close()` 为 `1000`，服务端 `stop()` 给会话发的是 `1001`。
- **内置自动重连（仅客户端）**：断线且**非**用户调用 `close()` 时自动重连，退避 500 毫秒起、每次翻倍、封顶 30 秒、带 20% 抖动，**无限重试**；重连成功复位退避。没有「重连中 / 达到上限」的回调或终态，每次重连失败表现为一次 `onError(WebSocketException)` + 一次 `onClose(-1, "")`；用户 `close()` 会取消待定重连，直到再次 `connect()` 才恢复。重连在模块自己的调度线程发起，不占用收发线程。
- **心跳两端都可开**：按 `heartbeat-seconds` 周期发 RFC6455 ping，`0` 禁用（默认 30 秒）；收到 ping 自动回 pong，ping / pong 不会上浮为 `onText` / `onBinary`；`1.5 × heartbeat-seconds` 内没收到 pong 即判连接丢失（先 `onError` 再 `onClose(-1, "")`，客户端随后走自动重连）。
- **回调线程与重入**：回调在模块的收发线程上执行，可安全调用 `send` / `close`（发送有独立写锁）；回调内不要做耗时阻塞（会挡住同线程后续收发），不要在服务端回调内调用 `server.stop()`（会等待自己所在的线程而卡住）。客户端回调内可以调用 `connect()`（只登记连接、不阻塞）。
- **服务端只支持明文 `ws`**：监听地址固定为通配地址，不提供证书 / 私钥配置，需要 TLS 时由前置代理终结；客户端支持 `ws` 与 `wss`（`wss` 强制校验主机名）。不实现 `permessage-deflate` 压缩与 `Sec-WebSocket-Protocol` 子协议协商。
- **消息尺寸与协议限制**：分片聚合上限固定 16 MiB（超出以 `1009` 关闭）；文本帧必须为合法 UTF-8，否则以 `1007` 关闭；协议错误以 `1002` 关闭；关闭原因最长 123 字节，超出截断。
- **`close()` 之后连接已终结**：`close()` 会发出 1000 关闭帧并上报 `onClose(1000, "")`；之后再 `connect()` 会新建连接，旧连接对象不会被复用。

## 参考

### 配置键总表

| 键 | 作用域 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- | --- |
| `websocket.client.uri` | 客户端 | 是 | — | 目标地址，须以 `ws://` 或 `wss://` 开头；缺失、空值或协议不符即启动失败 |
| `websocket.client.heartbeat-seconds` | 客户端 | 否 | `30` | 心跳间隔（秒），`0` 禁用；取值区间 `[0, 2147483]` |
| `websocket.client.header.<name>` | 客户端 | 否 | 无 | 握手附加请求头，`<name>` 为头名；可写多行 |
| `websocket.server.port` | 服务端 | 是 | — | 监听端口（`0` 表示系统分配随机端口）；缺失即启动失败 |
| `websocket.server.heartbeat-seconds` | 服务端 | 否 | `30` | 心跳间隔（秒），`0` 禁用；取值区间 `[0, 2147483]` |

注意心跳默认值是 30 秒（不是禁用）：不需要心跳时显式写 `0`。整数键取值不是整数同样在启动时失败。

### 异常对照

| 异常 | 何时抛出 | 典型场景 |
| --- | --- | --- |
| `WebSocketException` | 运行态故障 | 建连失败 / 握手被拒、发送写出失败、心跳超时、服务端端口绑定失败；进入 `onError` 的 `error` 也一定是它 |
| `IllegalArgumentException` | 参数或配置不合法 | 构造器 / 工厂传 `null`、地址协议不符、端口或心跳越界、请求头含 CR / LF、配置键缺失或非整数 |
| `IllegalStateException` | 连接未就绪时发送 | 非 `OPEN` 时 `client.send` / `session.send` |

### 公共 API 速查

根包 `cn.hg.aifei.websocket` 恰好 9 个公共类型：

- 接口：`WebSocketClient`、`ClientListener`、`WebSocketServer`、`ServerListener`、`WebSocketSession`
- 配置：`ClientConfig`、`ServerConfig`
- 异常：`WebSocketException`
- 工厂：`WebSocketUtil`
- 装配（子包 `cn.hg.aifei.websocket.aifei`）：`WebSocketClientPlugin`、`WebSocketServerPlugin`

`internal` 包是实现细节，不是承诺 API，消费方不得引用。

### 文档索引

- [docs/design.md](docs/design.md)：契约、决策与内部结构的事实来源
- [docs/testing.md](docs/testing.md)：测试策略与用例清单
- [docs/极简设计准则.md](../docs/极简设计准则.md)：本仓库通用极简准则
- `aifei-websocket-demo`：本地回环演示工程

## 极简设计

- **两个子能力、一套极简接口**：根包 9 个公共类型覆盖全部用法；监听器方法全 `default`，最小用法只覆写需要的那一个回调；`connect()` / `close()` / `start()` / `stop()` 幂等，用不着先查状态再动作。
- **默认行为替用户做决定**：心跳默认开 30 秒、断线自动重连内置且无限重试、服务端广播自动跳过坏会话；这些行为不提供开关或重连回调——心跳关闭只需把 `heartbeat-seconds` 写 `0`，没有重连次数上限，也没有重连状态回调。
- **刻意不做**：消息对象 / 编解码器抽象、连接状态枚举、发送队列与重投、服务端空闲回收、TLS 配置与子协议协商、多后端 SPI。需要时由业务用 `sessions()`、`isOpen()`、业务队列与定时任务自己表达（见「深入使用」）。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
