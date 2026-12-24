# aifei-mq-demo

`aifei-mq` 的多后端演示工程（**示例工程，不发布**）：在同一个进程内装配**多个**消息实例（主实例 `memory` + 三个命名实例），用 HTTP 端点与两个浏览器页面演示 **装配 → 发送 → 订阅消费** 的完整闭环，并以固定 topic + payload 内 `type` 路由键的方式演示「事件类型由消费侧分发」。

- 结构对齐 `aifei-sentinel-demo` / `aifei-websocket-demo`：`DemoApp` → `Aifei.start(DemoAppConfig)`，HIO 逐字同步自官方 `jfinal/aifei-eco`（包名本地化为 `cn.aifei.eco.arch`，版权块保留）+ 两个 Just Service（`service` 包）。
- 生产者 / 消费者由 `MqPlugin` 注册为 `@Inject` 单例，Service 里 `@Inject Producer` / `@Inject Consumer` 取用；订阅则用静态门面 `ConsumerKit.use().subscribe(...)` —— 两种取用方式都被演示。
- 页面为 Aifei 静态层（`src/main/webapp/`，原生 HTML/CSS/JS + 本地全局 Vue，无构建工具）：实例入口页按 `mq.type` / `mq.names` 列出全部实例，点击实例卡在**新标签页**打开该实例的演示页（同一实例复用同一个标签页）。

## 目录

- [1. 快速开始](#1-快速开始)
- [2. 演示页面](#2-演示页面)
- [3. 演示端点](#3-演示端点)
- [4. 演示脚本](#4-演示脚本)
- [5. E2 事件演示](#5-e2-事件演示)
- [6. 配置要点](#6-配置要点)
- [7. 语义说明](#7-语义说明)
- [8. 依赖说明](#8-依赖说明)
- [9. 文档](#9-文档)

---

## 1. 快速开始

### 1.1 先装入 aifei-mq

demo 依赖 `aifei-mq:1.0.0-SNAPSHOT`，首次运行前先把它装入本地仓库：

```bat
cd aifei-mq && mvn -B clean install
```

### 1.2 启动

```bat
start-demo.bat    :: 启动 demo（HTTP 18100），按 Ctrl+C 或运行 stop-demo.bat 结束，Windows
stop-demo.bat     :: 按端口 18100 找到监听进程并结束，Windows
```

```bash
./start-demo.sh    # 启动 demo（HTTP 18100），Linux / macOS
./stop-demo.sh     # 按端口 18100 找到监听进程并结束，Linux / macOS
```

HTTP 端口不在配置文件里，由 `start-demo.bat`（Windows）/ `start-demo.sh`（Linux、macOS）的 `-Dundertow.port=18100` 传入；需要换配置源时用 `-Ddemo.config=<file>`。

| 用途 | 端口 | 来源 |
| --- | --- | --- |
| HTTP（页面 + 演示端点） | **18100** | `start-demo.bat` / `start-demo.sh` 的 `-Dundertow.port=18100` |

主实例的内存后端在进程内、不监听端口；`demoA`（MQTT v3.1.1）/ `demoB`（Redis Stream）/ `demoC`（MQTT v5）连外部服务，也不额外占用本机端口。故本 demo 只占一个 HTTP 端口，与 `aifei-sentinel-demo` 的 80（可用 `DEMO_PORT=18080` 换端口）、`aifei-websocket-demo` 的 18090 / 18091 均错开。

### 1.3 验证

打开 <http://localhost:18100/> 即可——根路径返回 200 跳转页（meta refresh），自动进入主实例演示页 `/mq/demo/page`；需要看 **4 张实例卡**（`__MAIN__` / memory、`demoA` / mqtt、`demoB` / redisstream、`demoC` / mqtt5）时，访问 <http://localhost:18100/view/mq/index.html>。

访问 <http://localhost:18100/mq/demo/state>，看到 `mqType=memory`、`subscribedTopics` 含默认主题即为正常（省略 `instance` 时取主实例）。

> `demoA` / `demoC` 在启动期即建连，公共 broker 不可达会导致**启动失败**；`demoB` 需要本机 `127.0.0.1:6379` 的 Redis 可用（懒连接，故障延迟到首次收发）。

---

## 2. 演示页面

| 页面 | 地址 | 内容 |
| --- | --- | --- |
| 根路径跳转页 | `GET /` | 返回跳转页并 meta refresh 到 `/mq/demo/page`（省略 `instance` 时为主实例）；不再直接列出实例卡 |
| 实例演示页 | `GET /mq/demo/page?instance=<实例名>` | 订阅区（可运行时订阅 / 取消）+ 发布区（文本捷径 / Message 对象两种方式）+ **E2 事件演示区**（业务域 / 事件类型 / 命中表）+ 消息流日志（2 秒轮询）；顶部「返回实例列表」在由首页打开时**关闭该标签页**，直接访问时回首页 |

![演示页面](./demo.png)

![测试页面](./testing.png)

两个页面的固定提示文案都按实例数据生成（类型取自 `/mq/demo/instances` 与 `/mq/demo/state`），**不写死实例名**，增删 `mq.names` 无需改页面。订阅是进程级全局副作用（影响访问同一实例的所有浏览器会话）；装配期订阅的 chip 不可从页面取消；消息记录、发送 / 接收计数均**按实例隔离**。

---

## 3. 演示端点

所有端点都是 GET，返回 `{"code":0,"msg":...,"data":...}`（HTTP 恒 200，语义由 `code` 承载；`0` 为成功）。除 `instances` / `page` 外均支持可选参数 `instance`（省略即主实例 `__MAIN__`；未知实例返回 `code=10001` 并附可用实例清单）。

| 端点 | 作用 |
| --- | --- |
| `GET /` | 根路径跳转页视图 |
| `GET /mq/demo/page?instance=...` | 实例演示页视图（`instance` 仅由前端读取） |
| `GET /mq/demo/instances` | 实例清单：`__MAIN__` 在首，其后按 `mq.names` 声明顺序；每项含 `instanceName` / `type` / `main` / `configPrefix` / `ready` / `subscribedTopicCount` / `messageLogSize` / `messageLogCapacity` |
| `GET /mq/demo/state` | 现场快照（按实例）：`mqType` / `configPrefix` / `subscribedTopics` / `subscribers`（含 `source`：`startup` / `page`）/ `sentCount` / `receivedCount` / `messageLogSize` / `messageLogCapacity` |
| `GET /mq/demo/send?topic=...&text=hello` | 发送文本消息（`producer.send(topic, text)`），返回 `topic` / `messageId` / `text` / `delivered` / `deliveredRefTopic` / `receivedCount` |
| `GET /mq/demo/send/message?topic=...&text=hello` | 以 `Message` 对象发送（`producer.send(Message.of(...))`），较上面多一项 `payloadSize` |
| `GET /mq/demo/messages` | 订阅侧收到的消息记录（按实例，最新在前，每实例上限 200 条） |
| `GET /mq/demo/messages/clear` | 清空**该实例**的消息记录与累计计数（订阅保留） |
| `GET /mq/demo/subscribe?topic=...` | 运行时订阅（页面订阅用独立监听器，登记为 `page` 来源） |
| `GET /mq/demo/unsubscribe?topic=...` | 取消**页面订阅**；装配期订阅（`startup` 来源）未登记，对其调用返回 `code=10001` |
| `GET /mq/demo/event/send?domain=...&type=...&bizId=...` | **E2 发送事件**：`domain` 缺省 `order-events`、`type` 缺省该域首类型、`bizId` 缺省 `A1001`；返回 `payload` / `payloadSize` / `messageId` / `delivered` / `hitCount` |
| `GET /mq/demo/event/dispatch` | **E2 分发统计**（按实例）：`domainTopics` / `rows[{domain,type,count,lastBizId,lastAt}]`（每域含一行 `unknown` 兜底桶）/ `totalReceived` / `unknownCount` / `lastPayload` |
| `GET /mq/demo/event/dispatch/clear` | 清空**该实例**的事件分发命中统计（订阅保留，不影响消息流） |

`topic` / `text` 的缺省值分别是默认主题 `aifei.mq.demo.topic` 与 `hello`；参数省略或为空串时取缺省值（`code=0`），仅含空白字符时返回 `code=10001`。

---

## 4. 演示脚本

### 4.1 自由 topic（约 30 秒）

1. `GET /mq/demo/state` → `mqType=memory`、`subscribedTopics=[aifei.mq.demo.topic, order-events, pay-events]`、`sentCount=0`、`receivedCount=0`。
2. `GET /mq/demo/send?text=hello` → `code=0`、`delivered=1`、`messageId=1`（内存后端同步投递，返回前订阅者回调已执行完毕）。
3. `GET /mq/demo/messages` → 1 条记录，`text=hello`。
4. `GET /mq/demo/send?text=hi&topic=other.topic` → `code=0`、`delivered=0`、`messageId=2`：**无订阅者的主题仍视为发送成功**，消息被丢弃。
5. `GET /mq/demo/messages/clear` 后再 `GET /mq/demo/messages` → `count=0`。

### 4.2 E2 事件（约 20 秒）

1. `GET /mq/demo/event/dispatch` → `domainTopics=[order-events, pay-events]`、`totalReceived=0`、8 行全 0。
2. `GET /mq/demo/event/send?domain=order-events&type=created&bizId=A1001` → `code=0`、`delivered=1`、`hitCount=1`、`payload={"type":"created","version":1,"bizId":"A1001"}`。
3. `GET /mq/demo/event/dispatch` → `order-events/created` 计数 1、`lastBizId=A1001`、`lastAt` 非空；其余行仍 0。
4. `GET /mq/demo/event/dispatch?instance=demoA` → 全 0（**计数按实例隔离**）；对 `__MAIN__` 再发一次才变化。
5. 打开实例演示页的「E2 事件演示」卡 → 换业务域（类型随域联动）、点「发送事件」→ 命中表随 2 秒轮询自动刷新。
6. `GET /mq/demo/event/send?domain=nope` → `code=10001` + 可用业务域提示；`GET /mq/demo/event/dispatch/clear` → 该实例统计归零（订阅与消息流不受影响）。

---

## 5. 事件类型分发演示

topic 表达**稳定业务域**，事件类型放 payload 的 `type` 字段，由**订阅侧本地分发**——broker 不需要知道事件类型，运行期不增减 topic。

- 业务域（固定常量，不进配置）：`order-events`（`created` / `paid` / `cancelled`）、`pay-events`（`paid` / `refunded` / `failed`）。
- 装配期为**每个实例**订阅这两个业务域（`source=startup`，页面不可取消）；payload 形如 `{"type":"paid","version":1,"bizId":"A1001"}`。
- 事件走**独立监听器**，**不进右侧消息流**——与自由 topic 演示形成干净对照：自由 topic 演示「任意 topic + 无订阅者即丢弃」，E2 演示「topic 固定 + 订阅即契约 + 消费侧分发」。
- 命中表恒含每域一行 `unknown` 兜底桶（畸形 payload / 未知 type 落这里，不抛异常）。

> 在订阅区手动订阅 `order-events` / `pay-events` 会让同一事件被记录两次（`delivered` 叠加）——装配期与页面订阅是两个独立监听器，这是既有订阅语义的正常表现。

实现类命名：事件演示类为 `DemoEventTopics`、`DemoEventDispatchTable`、`DemoEventListener`，装配期自由 topic 监听器为 `DemoMessageListener`，页面订阅监听器为 `DemoPageListener`；`MqInstanceCatalog` 作为 demo 侧实例清单镜像契约保留原名（命名例外，不作为其他示例工程的模板）。

---

## 6. 配置要点

`src/main/resources/app-config.txt`：

| 键 | 值 | 说明 |
| --- | --- | --- |
| `mq.type` | `memory` | 主实例（`__MAIN__`）的后端类型；缺省即 `memory` |
| `mq.names` | `demoA,demoB,demoC` | 命名实例清单；实例卡顺序 = 主实例在前 + 本行声明顺序 |
| `mq.demoA.type` | `mqtt` | MQTT v3.1.1，构造期立即连 `wss://broker.emqx.io:8084` |
| `mq.demoB.type` | `redisstream` | Redis Stream，懒连接，需本机 `127.0.0.1:6379` 可用 |
| `mq.demoC.type` | `mqtt5` | MQTT v5.0，构造期立即连 `wss://broker.hivemq.com:8884`；会话语义由 `clean-start` + `session-expiry-interval-seconds` 表达（v5 无 `clean-session`） |
| `enjoyDevMode` | `true` | 模板热加载：改 `view/*.html` 后刷新浏览器即生效 |
| `printAction` | `true` | 打开后每个 action 调用打印到控制台（排查 `GET /` 是否命中 action 时可临时打开） |

后端专有键的完整形态是 `mq.<实例名>.<type>.<relativeKey>`（主实例为 `mq.<type>.<relativeKey>`），由 `MqConfig.get(relativeKey)` 拼装读取；`memory` 无任何专有键。配置文件里：

- **已放开**：`memory` / `mqtt` / `mqtt5` / `redisstream`（mqtt 11 项、mqtt5 13 项、redisstream 15 项）。
- **未放开**：`rabbitmq` / `kafka` / `rocketmq`，共 31 项以注释形式给出全量模板；启用时改 `type`、把键前缀换成目标实例、再去掉行首 `#`。其中 `rabbitmq` 构造期立即建连，`kafka` / `rocketmq` 懒连接。

`demoA`（MQTT v3）与 `demoC`（MQTT v5）连的是**不同的公共 broker**（emqx / hivemq）：两者订阅登记互相独立、`mqtt` 与 `mqtt5` 的键域也互不相通。

`pom.xml` 已引入全部 6 个后端客户端，切换 `type` 无需改依赖（见 [8. 依赖说明](#8-依赖说明)）。

---

## 7. 语义说明

- **主实例的内存后端是进程内的**：消息不过进程边界，**应用重启即清空**；`messageId` 是**每实例**进程内单调递增的十进制字符串（从 `1` 开始）。命名实例的 `messageId` 由各自后端生成，格式不同（如 `mqtt5:<client-id>:<序号>`）。
- **同步投递仅适用于内存后端**：主实例的 `send` 在调用线程内直接回调订阅者后才返回，因此「发送后立刻查询 `messages`」必定能看到刚发的那条；`demoA` / `demoB` / `demoC` 经外部服务中转，接收是异步的。主题上没有订阅者时视为成功，消息被丢弃但仍返回 `messageId`。
- **订阅与取消订阅**：`unsubscribe` 按**实例身份**（引用相等）从该主题移除监听器实例——`MessageListener` 是函数式接口，lambda / 方法引用的 `equals` 无可靠语义，故不按 `equals` 判定；**重复取消**与**取消一个从未登记过的订阅**均为**幂等静默 no-op**（不抛异常），总线停止后调用抛 `IllegalStateException`。装配期订阅只注册**主实例**的默认主题（保自由 topic 演示对照）；页面订阅用独立监听器（`page` 来源，可取消），对已被装配期订阅的主题再订阅会使同一消息被记录多次（`delivered` 叠加）——页面已提示这一现象。
- **`send(topic, byte[])` 与 `send(topic, String)` 等价**：`/mq/demo/send` 走文本捷径，`/mq/demo/send/message` 走 `Message` 对象路径，两者除返回体多一项 `payloadSize` 外行为一致。
- **收到的消息无 `messageId`**：`messageId` 只存在于发送结果 `SendResult` 上，订阅侧拿到的 `Message` 只有主题与字节载荷，文本由 demo 自行按 UTF-8 解码后记录。
- **E2 事件与自由 topic 消息互不污染**：E2 事件经独立监听器（`DemoEventListener`）记入**分发表**，不写 `DemoMessageLog`；`/mq/demo/messages` 与 `/mq/demo/event/dispatch` 两套状态各自独立清空。装配期订阅口径：默认主题 `aifei.mq.demo.topic` **仅主实例**，两个 E2 业务域**覆盖全部就绪实例**。

---

## 8. 依赖说明

| 依赖 | 用途 |
| --- | --- |
| `cn.aifei:aifei` | 框架内核（`aifei-mq` 内为 `provided`，消费方自带） |
| `io.github.gollyhu:aifei-mq` | 消息能力（`MqPlugin` + 8 个公共类型 + 7 个后端实现） |
| `org.apache.rocketmq:rocketmq-client`<br>`org.eclipse.paho:org.eclipse.paho.client.mqttv3`<br>`org.eclipse.paho:org.eclipse.paho.mqttv5.client`<br>`com.rabbitmq:amqp-client`<br>`org.apache.kafka:kafka-clients`<br>`redis.clients:jedis` | 后端客户端：`aifei-mq` 以 `optional` 声明、不向下游传递，由 demo 自行声明以演示多后端切换 |
| `io.undertow:undertow-core` | HTTP 命令式服务端（不用 Servlet） |
| `org.apache.logging.log4j:log4j-core` | `Log4jLogFactory` 的运行时实现 |

内存后端零第三方运行依赖。未提供 `log4j2.xml`，log4j2 以默认配置运行（控制台 ERROR 级），启动时的 "No Log4j2 configuration file found" 属预期提示。

---

## 9. 文档

| 文档 | 性质 | 内容 |
| --- | --- | --- |
| `docs/aifei-mq-demo/prd.md` | 现行 | 需求与验收口径 |
| `docs/aifei-mq-demo/design.md` | 现行 | 实例分片与页面契约设计 |
| `docs/aifei-mq-demo/design-e2.md` | 现行 | E2 事件演示契约 |
| `docs/aifei-mq-demo/ui-prototype.md` | 现行 | 页面原型与文案 |
| `docs/archive/` | **历史快照，不再维护** | 验收测试报告 ×2、基线锁定件（其中仍保留改名前的旧类名，不回改） |

## 极简设计

- **只演示公共面**：只依赖 `aifei-mq` 的公共类型与 `MqPlugin`，不引入其后端实现，也不为 demo 修改库。
- **一次展示两种取用**：`@Inject Producer/Consumer` 与 `ConsumerKit.use().subscribe(...)` 都在同一工程演示，不造第三种封装。
- **最小装配**：默认同时装配内存主实例与若干命名实例，演示自由 topic 与 E2 事件两种 topic 用法，二者各自独立计数、互不叠加。
- **离线前端**：本地全局 Vue + 原生 HTML/CSS/JS，无构建工具、零 CDN；默认外部后端依赖与离线精简写法已在 README 说明。
- **示例专用状态最小**：事件流、落点计数与分发表都是 demo 内的简单容器，不包装成通用框架。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
