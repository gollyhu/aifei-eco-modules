# aifei-mq

## 1. 定位与场景

给 aifei 应用补齐**异步消息**能力：业务只在「发送」和「订阅」两处写代码，消息走内存、RocketMQ 还是 Kafka 由配置决定。

- **适合**：进程内解耦 / 削峰；同一套业务代码要在多种消息后端之间切换。
- **不适合**：延迟 / 定时消息（`send` 一律立即投递，请在业务侧自行调度）；事务消息、消息回溯、死信管理等 broker 高级特性（公共 API 未覆盖）。
- 坐标：`io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT`（单 `jar`，内置 7 个后端）｜包名 `cn.hg.aifei.mq`｜Java 8

---

## 2. 5 分钟快速开始

内存后端零第三方依赖、不装中间件，同一进程内就能跑通「配置 → 装配 → 订阅 → 发送 → 回调」。**先跑通这一节，再考虑换真实后端。**

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-mq</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

框架内核 `cn.aifei:aifei:1.1.2` 为 `provided`，由你的应用自带。**`memory` 后端不需要任何额外依赖**；用其他后端时客户端要自己引入（见 [7.1](#71-选型总表)）。

### 2.2 写配置

`app-config.txt` 里加一行（`memory` 是默认值，整份不写也能跑）：

```properties
mq.type = memory
```

### 2.3 装配插件

在应用配置类里注册插件：

```java
public class AppConfig implements AifeiConfig<In, Out> {

    @Override
    public void config(Plugins plugins) {
        plugins.add(new MqPlugin(PropKit.use("app-config.txt")));
    }
}
```

### 2.4 订阅与发送

在应用启动后的初始化入口**登记一次**订阅：

```java
MqKit.subscribe("order-events", message ->
        System.out.println("收到 " + message.topic() + ": "
                + new String(message.payload(), StandardCharsets.UTF_8)));
```

然后在业务里发送：

```java
@Service
public class OrderService {

    @Inject MqClient mqClient;

    public void placeOrder(String orderId) {
        mqClient.send("order-events",
                "{\"type\":\"created\",\"version\":1,\"orderId\":\"" + orderId + "\"}");
    }
}
```

### 2.5 确认跑通

触发一次 `placeOrder`，控制台应打印回调。内存后端是**同步投递**：`send` 返回时回调已经执行完毕。

到这里就完成了最小闭环。换真实后端时**这段业务代码一个字都不用改**，只改配置（并引入对应客户端）。

---

## 3. 常用用法

### 3.1 取用 `MqClient`

```java
// 方式一：注入（只对应主实例）
@Service
public class OrderService {

    @Inject MqClient mqClient;
}

// 方式二：静态门面（不注入也能用，作用于主实例）
MqKit.send("order-events", "A1001");
MqKit.subscribe("order-events", message -> handle(message));

// 显式取实例
MqClient main = MqKit.use();               // 主实例，与 @Inject 是同一个对象
MqClient audit = MqKit.use("audit");       // 命名实例（见 4.6）
```

两种方式取到的是**主实例的同一个对象**。`MqKit` 与注入的 `MqClient` 都**只在插件启动后可用**（未启动 / 已停止时调用抛 `IllegalStateException`）。

`MqClient` 一共 5 个方法：3 个 `send` 重载 + `subscribe` + `unsubscribe`。

### 3.2 订阅与取消订阅

```java
// 登记：此后该 topic 上到达的每条消息都会回调该监听器
MqKit.subscribe("order-events", message -> {
    String json = new String(message.payload(), StandardCharsets.UTF_8);   // payload() 每次返回副本
    System.out.println(message.topic() + " -> " + json);
});

// 取消：传当初登记的同一个对象
MessageListener listener = message -> handle(message);
MqKit.subscribe("order-events", listener);
MqKit.unsubscribe("order-events", listener);
```

- `subscribe` 是**登记**而非拉取；历史消息是否补发由后端决定（内存后端不补发）。
- `unsubscribe` 按**对象身份**移除该监听器（不用 `equals`）；**重复取消**与**取消从未登记过的订阅**表现相同：**幂等静默 no-op，不报错**。
- 取消后本进程不再向该监听器派发该 topic 的消息；真实后端**不撤销** broker 侧订阅（尽力语义）。
- 取消最后一个监听器后，该 topic 的空登记会**保留**，不会自动移除。

### 3.3 发送与返回值

```java
SendResult send(Message message);
SendResult send(String topic, byte[] payload);
SendResult send(String topic, String text);   // 文本以 UTF-8 编码为字节
```

- `SendResult` 只有 `topic` 与 `messageId`，**没有 success 布尔**：发送失败一律抛异常，返回即成功。
- `messageId` 用于**诊断**，唯一性只在本进程 / 单次投递范围内成立，**不要当幂等键**。
- 消息体是 `byte[]`，序列化 / 反序列化由业务侧负责（推荐 JSON）。
- 传字面 `null` 校验时，因 `byte[]` / `String` 两个重载二义，须写 `(byte[]) null` 或 `(String) null`。

### 3.4 一个 topic 多个监听器 / 一个监听器多个 topic

- 同一实例内对同一 topic 登记多个监听器：**每个监听器都会收到每条消息**，按 `subscribe` 登记顺序回调。
- 一个监听器订阅多个 topic：对每个 topic 各调用一次 `subscribe`；`unsubscribe(topic, listener)` 只解除**这一个组合**。

> 订阅时机很关键：**内存后端必须先订阅再发送**，否则消息直接丢弃；真实后端的首次订阅还会在 broker 侧建队列 / 起消费者。见 [6.3](#63-内存后端必须先订阅再发送)。

---

## 4. 深入使用

> 每个小节写一个业务场景：先给配置，再给发送端与消费端业务代码，最后只列**会影响这段业务**的语义差异。**换后端时业务代码保持不变**，只换配置与客户端依赖。

### 4.1 订单落库后通知下游（RocketMQ）

订单落库后发事件，库存、积分、通知各自订阅同一主题；消费失败可重试、消息不丢。

```properties
mq.type = rocketmq
mq.rocketmq.namesrv-addr = 10.0.0.11:9876;10.0.0.12:9876   # 必填，多个用 ';' 分隔
mq.rocketmq.producer-group = ORDER_PRODUCER                 # 可选，默认 DEFAULT_PRODUCER
mq.rocketmq.consumer-group = ORDER_CONSUMER                 # 可选，默认 DEFAULT_CONSUMER
```

发送端：

```java
@Service
public class OrderService {

    @Inject MqClient mqClient;

    public void placeOrder(String orderId) {
        saveOrder(orderId);                       // 先落库再发消息，避免消费者查不到订单
        mqClient.send("order-events",
                "{\"type\":\"created\",\"version\":1,\"orderId\":\"" + orderId + "\"}");
    }
}
```

消费端：

```java
// 启动期一次性登记；一个 topic、两类事件，订阅侧本地按 type 分发
MqKit.subscribe("order-events", message -> {
    String json = new String(message.payload(), StandardCharsets.UTF_8);
    if (!stockService.once(message.topic() + ":" + message.messageId())) {
        return;                                   // at-least-once：按业务唯一键挡住重复投递
    }
    eventDispatcher.dispatch(json);
});
```

会影响这段业务的差异：

- **at-least-once**：故障、重试都可能重复投递，消费端必须幂等（用业务唯一键，不要用 `messageId` 当幂等键）。
- `send` 返回成功只表示**已提交 broker**，不代表已被消费；回调发生在 broker 客户端线程，不要在回调里做长事务或同步等待。
- 无订阅者时消息留在 broker，消费者上线后仍会消费；`unsubscribe` 是尽力语义，不撤销 broker 侧订阅。
- **懒连接**：`producer` 启动不校验 nameserver 连通性，应用启动成功不代表后端可达（[6.1](#61-启动成功不等于后端可达)）。

### 4.2 把耗时任务交给 worker 池（RabbitMQ）

报表生成、图片处理这类任务不适合占用 Web 请求；提交后入队，多台 worker 竞争消费。

```properties
mq.type = rabbitmq
mq.rabbitmq.host = 10.0.0.21        # 必填
mq.rabbitmq.prefetch = 5            # 每个 worker 的在途任务上限
mq.rabbitmq.exchange = aifei.jobs   # 可选；非空才走交换机
```

内网 broker 要求 TLS 时（`port` 不会随 `ssl.enabled` 自动切换，TLS 端口通常是 `5671`，须显式配置）：

```properties
mq.rabbitmq.ssl.enabled = true
mq.rabbitmq.port = 5671
mq.rabbitmq.ssl.trust-store = certs/truststore.p12   # 校验服务端证书；不配则用 JVM 默认信任库
mq.rabbitmq.ssl.trust-store-password = changeit
mq.rabbitmq.ssl.key-store = certs/client.p12         # 双向认证的客户端证书；不配则不提交
mq.rabbitmq.ssl.key-store-password = changeit
```

发送端：

```java
@Service
public class ReportService {

    @Inject MqClient mqClient;

    public void requestReport(String reportId) {
        mqClient.send("report-jobs",
                "{\"type\":\"generate\",\"version\":1,\"reportId\":\"" + reportId + "\"}");
    }
}
```

消费端（每台 worker 起来时登记一次）：

```java
MqKit.subscribe("report-jobs", message -> {
    String json = new String(message.payload(), StandardCharsets.UTF_8);
    reportWorker.generateOnce(json);              // 手动确认：处理到一半断开会被重投，须幂等
});
```

会影响这段业务的差异：

- `topic` 精确匹配 = **队列名**。队列由第一次 `subscribe` 声明，**worker 必须先起来**；发往不存在队列的消息会被 broker 静默丢弃（`send` 仍成功）。
- **at-least-once**：手动确认，worker 处理到一半断开任务会被重投。
- 投递异步：未开 `publisher-confirms` 时 `send` 不等待 broker 回应；开启后 `SendResult.messageId` 取确认序号，可落库对账。
- **「组 = 队列」**：同一队列多消费者天然竞争消费；需要多组各收一份时用命名实例表达（[4.6](#46-同一进程多个实例命名实例)）。
- `ssl.enabled=true` 时证书与算法问题表现为**应用启动失败**。

### 4.3 物联网设备状态上报（MQTT：`mqtt` / `mqtt5`）

连锁门店设备按「区域 / 门店 / 设备 / 状态」分层上报，平台侧用一层订阅覆盖整个区域。v3.1.1 与 v5.0 是**两个独立后端**（`mq.mqtt.*` / `mq.mqtt5.*`，没有 `mq.mqtt.version` 键，两域互不相通）。

```properties
# 平台侧：MQTT v3.1.1
mq.type = mqtt
mq.mqtt.broker-url = ssl://mqtt.example.com:8883   # 必填
mq.mqtt.client-id = store-platform-01             # 同 broker 下需唯一
mq.mqtt.qos = 1
mq.mqtt.clean-session = false                     # 断线后由 broker 保留会话与离线消息
mq.mqtt.username = platform
mq.mqtt.password = ******

# 改用 MQTT v5 时只换命名空间
# mq.type = mqtt5
# mq.mqtt5.broker-url = ssl://mqtt.example.com:8884
# mq.mqtt5.clean-start = false
# mq.mqtt5.session-expiry-interval-seconds = 3600
```

发送端（设备侧或网关侧，发送侧必须是精确主题名）：

```java
MqClient mqClient = MqKit.use();

public void reportStatus(String region, String storeId, String deviceId, byte[] status) {
    mqClient.send("store/" + region + "/" + storeId + "/device/" + deviceId + "/status", status);
}
```

消费端（平台侧，订阅侧是过滤器）：

```java
// 上海浦东所有门店的全部设备状态
MqKit.subscribe("store/shanghai-pudong/#", message ->
        dashboard.update(message.topic(), decode(message.payload())));

// 所有区域的设备告警：+ 只匹配一层
MqKit.subscribe("store/+/+/device/alarm", message ->
        alarmService.raise(message.topic(), decode(message.payload())));
```

会影响这段业务的差异：

- 订阅侧 `topic` 是**过滤器**（`+` 单层、`#` 多层且只能作最后一段），发送侧必须是**精确主题名**；`message.topic()` 返回实际发布的主题，不是过滤器。
- 投递保证随 `qos` 而变（默认 `0` = 至多一次）；`messageId` 由适配器本地生成（`mqtt:<client-id>:<seq>`），仅供诊断。
- 启动期 **fail-fast**：broker 不可达即应用启动失败。
- v5 共享订阅写在 topic 里：`subscribe("$share/alarm-workers/store/+/+/device/alarm", …)`（同组分摊、不同组各收一份），`send` 仍用真实主题。
- 同一实例登记**重叠**过滤器时是否重复回调由 broker 决定，本模块不去重。

### 4.4 同一份埋点，实时与归档各收一份（Kafka）

同一份埋点数据，实时指标和离线归档**各收一份**——用**不同消费组**表达，不改业务代码。

```properties
# 实时指标服务
mq.type = kafka
mq.kafka.bootstrap-servers = 10.0.0.31:9092,10.0.0.32:9092   # 必填，多个用 ',' 分隔
mq.kafka.group-id = behavior-realtime                        # 消费组
mq.kafka.acks = all                                          # 埋点宁可重发也不要丢
mq.kafka.auto-offset-reset = latest                          # 新组从最新开始，避免回放历史

# 归档服务：同一 topic、另一个消费组，因此也能收到完整数据
# mq.kafka.group-id = behavior-archive
# mq.kafka.auto-offset-reset = earliest
```

发送端：

```java
@Service
public class BehaviorCollector {

    @Inject MqClient mqClient;

    public void collect(String eventJson) {
        mqClient.send("behavior-events", eventJson);
    }
}
```

消费端：

```java
MqKit.subscribe("behavior-events", message ->
        metricsService.accumulate(decode(message.payload())));
```

会影响这段业务的差异：

- **消费组决定分发**：同组多实例分摊；不同组各收一份（上例实时与归档互不影响）。
- 异步生产 + 拉取消费：`send` 成功只表示 broker 已接收，`messageId` 由 broker 生成（`<topic>-<partition>@<offset>`）。
- 公共面**不暴露 message key**，无法控制分区：需要按业务键保序时只能拆 topic。
- `auto-offset-reset` 只在消费组无位点 / 位点越界时生效，已有位点时不回退。
- **懒连接**：启动成功 ≠ broker 可达；客户端**锁定 3.x**（4.x 要求 Java 11+）。

### 4.5 不想再部署一套 MQ：用现成 Redis 兜底（Redis Streams）

中小项目已经有 Redis 时，可以直接用它做消息队列；配合 `pending` 与 `claim` 实现重启补漏、宕机接管。

```properties
mq.type = redisstream
mq.redisstream.host = 10.0.0.41                    # 必填
mq.redisstream.group = order-group                 # 消费组，流不存在时自动创建
mq.redisstream.consumer-name = order-worker-01     # 同组内必须唯一
mq.redisstream.start-mode = pending                # 重启后先补读本消费者未确认的消息
mq.redisstream.claim-enabled = true                # 接管同组内宕机实例的超时未确认消息
mq.redisstream.claim-idle-millis = 120000
```

发送端与消费端与 [4.1](#41-订单落库后通知下游rocketmq) 的写法完全相同（只换 `send` / `subscribe` 的 topic 名），因为公共 API 不变：

```java
MqKit.send("order-events", "{\"type\":\"paid\",\"version\":1,\"orderId\":\"A1001\"}");

MqKit.subscribe("order-events", message -> {
    orderEventService.handleOnce(decode(message.payload()));   // 重复面更大，必须幂等
});
```

会影响这段业务的差异：

- `topic` = **流键**，`messageId` 为条目 ID（`毫秒-序号`）。
- `start-mode=new`（默认）只读订阅之后的新消息；`pending` 先重读本消费者未确认消息，**重复面随之扩大**。
- `claim-enabled=true` 会把同组内空闲超时的 pending 收归本消费者（宕机接管），同样扩大重复面。
- `maxlen` 是**近似裁剪**，超限的旧条目会被丢弃，不适合当消息存档。
- **懒连接**：启动成功 ≠ Redis 可达。

> 以上后端（`rocketmq` / `rabbitmq` / `kafka` / `redisstream`）的消费端都可能被重读或被其它实例接管，**务必按业务唯一键幂等**。

### 4.6 同一进程多个实例（命名实例）

业务事件要正常消费，审计流水要**独立消费组**再收一份，归档又走另一个后端——用 `mq.names` 声明多个实例，经 `use(name)` 取用。

```properties
# 主实例：业务事件
mq.type = rocketmq
mq.rocketmq.namesrv-addr = 10.0.0.11:9876
mq.rocketmq.consumer-group = ORDER_CONSUMER

# 命名实例：审计（独立消费组）与归档（另一个后端）
mq.names = audit,archive

mq.audit.type = rocketmq
mq.audit.rocketmq.namesrv-addr = 10.0.0.11:9876
mq.audit.rocketmq.consumer-group = AUDIT_CONSUMER

mq.archive.type = kafka
mq.archive.kafka.bootstrap-servers = 10.0.0.31:9092
mq.archive.kafka.group-id = archive-writer
```

```java
// 主实例：正常业务
MqKit.send("order-events", payload);
MqKit.subscribe("order-events", message -> orderEventHandler.handle(message));

// 命名实例 audit：独立消费组，能收到该主题的另一份
MqKit.use("audit").subscribe("order-events", message -> auditService.record(message));

// 命名实例 archive：写到另一个后端
MqKit.use("archive").subscribe("order-events", message -> archiveService.store(message));
```

约束：

- 主实例走根级 `mq.*`，命名实例走 `mq.<name>.*`，后端专有键为 `mq.<name>.<type>.*`（如 `mq.audit.rocketmq.namesrv-addr`）。
- `@Inject` 只对应**主实例**；命名实例只能经 `MqKit.use(name)` 取。
- 每个实例各自一条连接、各自一份订阅，同一 topic 名在实例之间互不影响。
- `mq.names` 出现空项 / 重名 / 保留名（`type` / `names`）/ `__MAIN__` 即启动失败。

### 4.7 扩容与分工消费

订单量上来后，把消费者部署成多个实例即可，**不需要改代码**——同一消费组内由 broker 自动分摊：

```properties
# 两台订单服务实例，配置完全一致
mq.type = rocketmq
mq.rocketmq.consumer-group = ORDER_CONSUMER
```

- RocketMQ：同组实例必须订阅**相同 topic 集合**，否则 rebalance 异常；订阅集合不同就配不同组。
- Kafka：同 `group-id` 分摊；要「每台各收一份」就配不同组。
- 反向需求（广播 / 每台各收一份）一律用**不同消费组**表达；单进程内多个组用[命名实例](#46-同一进程多个实例命名实例)。
- 新实例加入会触发一次 rebalance / 分区重分配，出现短暂停顿属正常。

---

## 5. 高级使用

### 5.1 扩展新后端

新增一种后端 = **在本 JAR 内新增实现包 + 在内部工厂登记一行**，装配逻辑与业务代码无需改动：

1. 新增实现包（如 `cn.hg.aifei.mq.xxx`）与一个类 `XxxMessageBus extends AbstractMessageBus`：
   - `public static final String TYPE = "xxx"`（后端标识字面量唯一定义点）；
   - 构造器 `XxxMessageBus(MqConfig config)` 内建连，配置取值现读现用；
   - `@Override publish(Message)`：首行 `requireOpen()`，然后投递给后端；
   - `@Override protected void closeResources()`：释放协议资源（自行隔离关闭期异常）；
   - 需要向 broker 登记主题时覆写 `protected void onSubscribe(topic)`（同一主题再次订阅也会调用，须幂等）。
2. 在内部工厂 `MqBusFactory` 的类型集合与分派分支各加一行（只引用该 `TYPE` 常量，不写第二份字面量）。
3. 重新发布本 JAR。

约束：**不要**再写生产者 / 消费者视图类（`MqClient` 视图统一由框架提供）；**不要**在实现包里自建订阅表或声明 `subscribe` / `unsubscribe`——订阅登记、按身份取消、顺序派发、监听器异常隔离、关闭校验与清理都在 `AbstractMessageBus` 里；配置一律经 `MqConfig` 的类型化读取方法（`textValue` / `stringValue` / `booleanValue` / `intValue` / `longValue`，区间校验随读取一并完成）读取，**不要手写** `"mq.<type>."` 前缀。

### 5.2 topic 使用模式

推荐用法：**topic 表达稳定业务域，事件类型放 payload 业务字段，订阅侧本地分发**。

- **topic 集合固定、不在运行期增减**：7 个后端中仅 MQTT（`+` / `#`）与 RabbitMQ（配置交换机后）有 topic 级通配；「只 send 从未订阅的 topic」在 RabbitMQ 下会被 broker 静默丢弃。固定 topic 集合是唯一跨后端一致的模式。
- **命名与载荷**：小写 kebab-case 领域名；单进程 topic 个位数到低两位数（消费方集合与保序 / 权限需求相同的才合并）；payload 用 JSON（`type` + `version` + 业务字段），模块不解析。
- **订阅即契约**：启动期一次性 `subscribe` 完毕，运行期不增减 topic。

```java
mqClient.send("order-events", "{\"type\":\"created\",\"version\":1,\"orderId\":\"A1001\"}");
MqKit.subscribe("order-events", message -> dispatch(decode(message.payload())));
```

> 合并 topic 会共享单主题 FIFO 保序流（状态变迁类事件是收益，需独立并行保序时拆 topic），过滤后置到消费侧，并失去 broker 级 ACL / 配额隔离粒度。

### 5.3 生命周期

- `start()`：解析配置（含 `mq.names`）→ 按实例创建连接 → 登记各实例（主实例同时注册为 `@Inject` 的单例）。重复启动不重复装配；配置有误（必填键缺失或非法 / `mq.names` 非法 / `mq.type` 不在已知类型内）即失败，且**不留半装配**（已登记实例回滚、已建连接关闭）。只校验**配置**，不校验连通性（见 [6.1](#61-启动成功不等于后端可达)）。
- `stop()`：注销各实例（此后取用即失败）→ 关闭全部实例。重复停止不重复关闭。
- 只支持**单次启动**，不支持 `stop()` 后原地重启（已注入的 `MqClient` 引用不会刷新，需重启应用进程）。

---

## 6. 注意事项与技术难点

### 6.1 「启动成功」不等于「后端可达」

| 后端 | 启动期行为 | 故障暴露时机 |
| --- | --- | --- |
| `mqtt` / `mqtt5` / `rabbitmq` | 构造期即建连（fail-fast） | **应用启动失败** |
| `rocketmq` / `kafka` / `redisstream` | 懒连接 | 首次 `send` / 消费拉取时 `MqException` |

不要把「应用启动成功」当作「后端可用」。`rocketmq` 的 `producer` 启动明确**不校验** nameserver 连通性；启动后请以**实际收发探活**确认。

注意区分：`mq.type` 不在已知类型内、必填键缺失等**配置错误**仍在启动期立即失败。

### 6.2 客户端必须自行引入

6 个后端客户端在本模块以 `optional` 声明：它们在**模块内部**编译与测试期可用，但**不向下游传递**。因此：

- 用 `memory`：只引 `aifei-mq` 即可。
- 用其他后端：**必须**在应用中显式声明对应客户端（版本见 [7.1](#71-选型总表)）。
- 漏引客户端又配了该 `mq.type`：插件会回滚、不留半装配，但抛出的是 `NoClassDefFoundError`（**不是** `MqException`）——看到这个错误先查依赖。

### 6.3 内存后端必须先订阅再发送

`memory` 后端只在**本进程**内投递，且**没有暂存队列**：未订阅时 `send` 仍返回成功，但消息被直接丢弃。因此必须在应用初始化阶段完成订阅，不要等「第一次用到」才订阅。

真实后端一般由 broker 暂存，但仍建议启动期一次性订阅（见 [5.2](#52-topic-使用模式)）。

### 6.4 重复订阅会重复回调

模块**不做去重**：同一 listener 对同一 topic 调用两次 `subscribe`，每条消息会被回调**两次**（MQTT 只向客户端登记一次过滤器，但本地派发仍按登记次数）。请只在初始化路径登记一次，或用集合标记防重。

### 6.5 unsubscribe 按对象身份

`unsubscribe(topic, listener)` 必须传**当初登记的同一个对象**。`message -> handle(message)` 每写一次就是新对象，用它取消不掉任何订阅——需要取消时把 listener 存成字段或变量。

取消最后一个监听器后，该 topic 的空登记会保留，不会自动移除。

### 6.6 at-least-once 与幂等

`rocketmq` / `rabbitmq` / `kafka` / `redisstream` 均为 **at-least-once**：故障、重投、位点回退都可能导致**重复消费**，监听器必须自行幂等（按业务唯一键；`messageId` 只供诊断）。内存后端是进程内一次性回调，不重复。

### 6.7 实验性后端不承诺语义

`mqtt` / `mqtt5` / `kafka` / `redisstream` 随包提供，但**运行期语义未做真机验证、不在 1.0.0 稳定支持矩阵**；支持矩阵内的 `rocketmq` 同样**未做真机验证**（懒连接，见 [6.1](#61-启动成功不等于后端可达)）。当前**仅 `rabbitmq` 已真机验证**（2026-11-06，CloudAMQP，RabbitMQ 4.3.6）。生产环境请优先使用 `memory` / `rocketmq` / `rabbitmq`，并在上线前按 [7.4](#74-集成测试) 对所用后端跑一遍集成用例。

### 6.8 已裁掉的调优配置键不再读取

纯客户端调优参数不再作配置键（共删 22 个），相应能力退回**客户端默认或实现常量**。配置里保留这些旧键会被**静默忽略**（不报错、不生效）：

| 后端 | 已裁键（配置了也不生效） | 现在的行为 |
| --- | --- | --- |
| `rabbitmq` | `connection-timeout-millis`、`auto-reconnect`、`network-recovery-interval-millis`、`topology-recovery` | 建连超时 60 秒、网络恢复间隔 5 秒、自动恢复与拓扑恢复恒开 |
| `mqtt` | `keep-alive-seconds`、`connection-timeout-seconds`、`auto-reconnect`、`reconnect-delay-max-millis` | 心跳 60 秒、连接超时 30 秒、自动重连恒开且退避上限 30 秒 |
| `mqtt5` | `keep-alive-seconds`、`connection-timeout-seconds`、`auto-reconnect`、`reconnect-delay-millis`、`reconnect-delay-max-millis` | 心跳 60 秒、连接超时 30 秒、自动重连恒开、退避 1 秒起 / 上限 30 秒 |
| `kafka` | `client-id`、`request-timeout-ms`、`reconnect-backoff-ms`、`retry-backoff-ms`、`poll-timeout-ms` | 客户端标识每次构造生成为 `kafka-<UUID>`；请求超时与退避取客户端默认；拉取阻塞上限 1 秒 |
| `redisstream` | `count`、`block-ms`、`timeout-millis`、`auto-reconnect` | 批量 100、单次阻塞 2 秒、连接与读写超时 2 秒、连接池自愈恒开 |

> 现役配置键共 **58** 个：模块级 2 个（`mq.type` / `mq.names`）+ 各后端 56 个（完整清单见 [7.3](#73-配置键总表)）。

### 6.9 易错点速查

| 现象 | 原因 |
| --- | --- |
| 发送成功但收不到 | 内存后端先发后订阅（消息已丢弃）；或订阅写在了另一个实例上 |
| 同一条消息回调两次 | 同一 listener 对同一 topic 重复 `subscribe` |
| `unsubscribe` 没反应 | 传的是新写的 lambda，不是当初登记的那个对象 |
| 启动报 `MqException` | 真实后端订阅失败 / 配置非法（队列声明、消费者启动、必填键缺失） |
| 启动报 `MqException`（提示 `unsupported mq.type=…`） | `mq.type` 拼错，或不是本 JAR 提供的 7 个后端之一 |
| 启动报 `NoClassDefFoundError` | 配了真实后端但没引入对应客户端（见 [6.2](#62-客户端必须自行引入)） |
| 启动成功但一发消息就报错 | 懒连接后端不可达（`rocketmq` / `kafka` / `redisstream`，见 [6.1](#61-启动成功不等于后端可达)） |
| 改了旧配置键没反应 | 该键属 [6.8](#68-已裁掉的调优配置键不再读取) 的已裁调优键 |
| 跨机器收不到 | 用的是内存后端，它只在当前进程内投递 |
| RabbitMQ 收不到 | 该 topic 从未被任何实例订阅过，队列不存在，broker 丢弃消息 |

---

## 7. 参考

### 7.1 选型总表

**表 A · 接入与运维**

| `mq.type` | 支持级别 | 必填键 | 启动期连通性 | 首次 `subscribe(topic)` 的动作 | 需自行引入的客户端 |
| --- | --- | --- | --- | --- | --- |
| `memory`（默认） | **稳定** | 无 | 不涉及 | 仅登记到本进程订阅表 | 无需额外引入 |
| `rocketmq` | **稳定** | `namesrv-addr` | 懒连接 | 向消费者登记该 topic；首次订阅时启动消费者 | `org.apache.rocketmq:rocketmq-client:4.9.7` |
| `rabbitmq` | **稳定** | `host` | 建连即校验 | `queueDeclare(topic)`；配置 `exchange` 时再声明交换机并绑定 | `com.rabbitmq:amqp-client:5.21.0` |
| `mqtt` | 随包提供 · 不承诺语义 | `broker-url` | 建连即校验 | 向客户端登记该 topic 过滤器（同过滤器只登记一次） | `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5` |
| `mqtt5` | 随包提供 · 不承诺语义 | `broker-url` | 建连即校验 | 同上 | `org.eclipse.paho:org.eclipse.paho.mqttv5.client:1.2.5` |
| `kafka` | 随包提供 · 不承诺语义 | `bootstrap-servers` | 懒连接 | 首个主题时创建消费者、订阅并启动拉取循环 | `org.apache.kafka:kafka-clients:3.9.1`（**版本锁定在 3.x，勿升 4.x**） |
| `redisstream` | 随包提供 · 不承诺语义 | `host` | 懒连接 | 建消费组并启动拉取循环 | `redis.clients:jedis:8.0.1` |

> 「建连即校验」= broker 不可达则**应用启动失败**；「懒连接」= 应用能启动，故障延迟到首次收发才以 `MqException` 暴露。详见 [6.1](#61-启动成功不等于后端可达)。

**表 B · 语义差异**（调用方不得假设这些维度跨后端一致）

| `mq.type` | 无订阅者时 `send` 的消息 | 投递保证 | 保序范围 | 订阅侧 `topic` 读作 | `messageId` |
| --- | --- | --- | --- | --- | --- |
| `memory` | **丢弃**（`send` 仍成功） | 一次性派发 | 单主题 FIFO | 精确名 | 进程内单调递增十进制字符串 |
| `rocketmq` | broker 存储，消费者上线后消费 | at-least-once | 队列内 | 精确名 | broker 返回的 `msgId` |
| `rabbitmq` | 默认交换机下队列不存在 → **broker 静默丢弃**<br>队列已存在则留存 | at-least-once | 单队列 FIFO | 队列名（routing key）；配置 `exchange` 后由 broker 侧绑定承担通配 | 未开确认：`rabbitmq:<host:port>:<seq>`<br>开启确认：确认序号 |
| `mqtt` | retain 消息留存；非 retain 且无人订阅时丢弃 | 随 `qos` 而变（默认 `0` = 至多一次） | 单 topic 内按 broker 投递顺序 | **过滤器**：`+` 单层、`#` 多层（只能作最后一段） | `mqtt:<client-id>:<seq>`（本地生成） |
| `mqtt5` | 同 `mqtt` | 同 `mqtt` | 同 `mqtt` | 过滤器（可表达 `$share/...` 共享订阅） | `mqtt5:<client-id>:<seq>`（本地生成） |
| `kafka` | broker 按保留策略留存 | at-least-once | 分区内 | 精确名 | `<topic>-<partition>@<offset>` |
| `redisstream` | 留存于流中（受 `maxlen` 约束） | at-least-once | 流内按条目 ID（追加序） | 精确名（流键 stream key） | 流条目 ID（`毫秒-序号`） |

> 这张表解释了为什么本模块把 **topic 集合当作订阅契约**：RabbitMQ 在默认交换机下「发了没人订」不会报错，只会悄悄丢消息。

客户端在本模块以 `optional` 声明（不随包传递），**必须由你的应用显式引入**（见 [6.2](#62-客户端必须自行引入)）。

### 7.2 异常对照

| 场景 | 异常 |
| --- | --- |
| 参数非法（topic 空、payload / text / listener / message 为 null、`use(name)` 实例名非法、数值键越界） | `IllegalArgumentException` |
| 状态非法（停止后 `send` / `subscribe` / `unsubscribe`；未启动时取实例） | `IllegalStateException` |
| 运行时故障（`mq.type` 不在已知类型内、真实后端连接失败、发送未成功、装配失败） | `MqException` |
| 配了 `mq.type` 但未引入对应客户端 | `NoClassDefFoundError`（不是 `MqException`，见 [6.2](#62-客户端必须自行引入)） |

监听器自身抛出的运行时异常由消息层**就地隔离**：不中断同主题其他订阅者、不上抛给生产者。

### 7.3 配置键总表

共 **58** 键：模块级 2 + 后端 56。凭据类键（`username` / `password` / `sasl-jaas-config` 等）只从配置读取、不进公共 API；异常消息只出现键名，不出现取值。

**通用键**

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `mq.type` | 否 | `memory` | 主实例后端类型；不在已知类型内时启动立即失败 |
| `mq.<type>.*` | 后端自定 | — | 后端专有配置；**内存后端无额外键** |
| `mq.names` | 否 | — | 声明命名实例（逗号分隔）；主实例恒存在、无需声明 |
| `mq.<name>.type` / `mq.<name>.<type>.*` | 否 | — | 命名实例的类型与专有配置 |

**`rocketmq`**（前缀 `mq.rocketmq.`，3 键）

| 键 | 必填 | 默认 |
| --- | --- | --- |
| `namesrv-addr` | **是** | — |
| `producer-group` | 否 | `DEFAULT_PRODUCER` |
| `consumer-group` | 否 | `DEFAULT_CONSUMER` |

**`rabbitmq`**（前缀 `mq.rabbitmq.`，18 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `host` | **是** | — | broker 主机名 / IP |
| `port` | 否 | `5672` | TLS 端口通常 5671，须显式配置 |
| `virtual-host` | 否 | `/` | vhost |
| `username` / `password` | 否 | — | 凭据（只进配置域） |
| `exchange` / `exchange-type` | 否 | 空 / `topic` | 为空走默认交换机（`topic` 即队列名） |
| `durable` / `prefetch` | 否 | `true` / `0` | 队列持久化 / 消费预取上限 |
| `publisher-confirms` | 否 | `false` | 开启后 `messageId` 取确认序号 |
| `ssl.enabled` | 否 | `false` | TLS 开关；关闭时其余 7 个 `ssl.*` 一律不读 |
| `ssl.algorithm` | 否 | `TLSv1.2` | SSL 上下文算法 |
| `ssl.trust-store` / `ssl.trust-store-type` / `ssl.trust-store-password` | 否 | — / `PKCS12` / — | 信任库（按文件系统路径解析） |
| `ssl.key-store` / `ssl.key-store-type` / `ssl.key-store-password` | 否 | — / `PKCS12` / — | 客户端证书（双向认证） |

**`mqtt`**（前缀 `mq.mqtt.`，7 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `broker-url` | **是** | — | `tcp://host:1883` / `ssl://host:8883` |
| `client-id` | 否 | 客户端生成 | 同一 broker 下需唯一 |
| `clean-session` | 否 | `true` | `false` 时依赖 broker 保留会话与离线消息 |
| `qos` / `retain` | 否 | `0` / `false` | 订阅与发布的默认值（配置域，不进 `send` 签名） |
| `username` / `password` | 否 | — | 认证凭据 |

**`mqtt5`**（前缀 `mq.mqtt5.`，8 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `broker-url` | **是** | — | v5 客户端口径的 server URI |
| `client-id` | 否 | 适配器生成 | v5 无「生成 client-id」API，未配置时由适配器生成 |
| `clean-start` / `session-expiry-interval-seconds` | 否 | `true` / `0` | v5 会话语义 |
| `qos` / `retain` | 否 | `0` / `false` | 订阅与发布默认值 |
| `username` / `password` | 否 | — | 认证凭据 |

**`kafka`**（前缀 `mq.kafka.`，9 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `bootstrap-servers` | **是** | — | broker 地址列表，多个用 `,` |
| `group-id` | 否 | `aifei-mq` | 消费组（同组多实例分摊） |
| `auto-offset-reset` | 否 | `earliest` | 无位点 / 越界时起点（`earliest` / `latest` / `none`） |
| `acks` | 否 | `1` | 生产者应答级别（`0` / `1` / `all`） |
| `security-protocol` / `sasl-mechanism` | 否 | 明文 / — | 安全协议与 SASL 机制 |
| `username` / `password` / `sasl-jaas-config` | 否 | — | 凭据；仅 `PLAIN` / `SCRAM-SHA-256` / `SCRAM-SHA-512` 由适配器拼 JAAS |

**`redisstream`**（前缀 `mq.redisstream.`，11 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `host` | **是** | — | Redis 主机 |
| `port` / `database` | 否 | `6379` / `0` | 端口 / 库号 |
| `username` / `password` | 否 | — | 凭据（Redis 6+ ACL） |
| `group` / `consumer-name` | 否 | `aifei-mq` / 实现生成 | 消费组（流不存在时创建）/ 同组内唯一消费者名 |
| `start-mode` | 否 | `new` | `new` 只读新消息；`pending` 先重读未确认消息 |
| `claim-enabled` / `claim-idle-millis` | 否 | `true` / `60000` | 接管同组内空闲超时的 pending |
| `maxlen` | 否 | 空（不裁剪） | 流长度上限（近似裁剪） |

### 7.4 集成测试

6 个真实后端的端到端用例**默认关闭**，需具备对应中间件后显式开启；**开启后连不上必须失败**。命令在 `aifei-mq/` 模块根执行，PowerShell 下 `-D` 参数须整体加引号：

```bash
mvn test "-Dtest=RocketMqMessageBusContractTest" "-Drocketmq.integration=true" "-Drocketmq.namesrv-addr=127.0.0.1:9876"
mvn test "-Dtest=MqttMessageBusContractTest" "-Dmqtt.integration=true" "-Dmqtt.broker-url=tcp://127.0.0.1:1883"
mvn test "-Dtest=Mqtt5MessageBusContractTest" "-Dmqtt5.integration=true" "-Dmqtt5.broker-url=tcp://127.0.0.1:1883"
mvn test "-Dtest=RabbitMqMessageBusContractTest" "-Drabbitmq.integration=true" "-Drabbitmq.host=127.0.0.1" "-Drabbitmq.port=5672"
mvn test "-Dtest=KafkaMessageBusContractTest" "-Dkafka.integration=true" "-Dkafka.bootstrap-servers=127.0.0.1:9092"
mvn test "-Dtest=RedisStreamMessageBusContractTest" "-Dredisstream.integration=true" "-Dredisstream.host=127.0.0.1" "-Dredisstream.port=6379"
```

### 7.5 常见问题

**Q：怎么确认真的能收发？**
启动后发一条并观察订阅回调（[2.4](#24-订阅与发送) 就是最小闭环）；真实后端按 [7.4](#74-集成测试) 连上中间件跑契约用例。

**Q：需要延迟消息 / 定时消息怎么办？**
本模块不提供；请在业务侧用调度器定时后再 `send`。

**Q：消息体怎么序列化？**
模块只传 `byte[]`（文本以 UTF-8 编码），序列化与反序列化由业务侧负责。

**Q：旧配置里的 `keep-alive-seconds`、`count` 之类键还生效吗？**
不生效，也不报错——它们属已裁掉的调优键，见 [6.8](#68-已裁掉的调优配置键不再读取)。

### 7.6 文档

- 公共面与行为契约：`docs/design.md`（类图唯一来源 `docs/diagrams/class.mermaid`）
- 开发约束：`AGENTS.md`
- 测试策略与用例清单：`docs/testing.md`

## 极简设计

- **六个公共类型**：`Message` / `MqClient` / `MessageListener` / `SendResult` / `MqException` / `MqKit`；业务只依赖这组接口与门面。
- **两处业务代码**：发送调 `send`、订阅调 `subscribe`；取用二选一（`@Inject MqClient` 或 `MqKit`），不新增 Manager / Session / 模板对象。
- **换后端只改配置**：`mq.type` 选择 `memory` / `rocketmq` / `mqtt` / `mqtt5` / `rabbitmq` / `kafka` / `redisstream`；内存后端零第三方依赖开箱即用，其余客户端由消费方按需自带。
- **投递语义直白**：同步投递、单 topic FIFO、多订阅者按登记顺序回调；无订阅者视为成功，监听器异常就地隔离；失败统一 `MqException`。
- **不做多余能力**：延迟 / 定时消息、事务消息、消息回溯、死信管理不封装；公共面不暴露任何 MQ 客户端类型；纯客户端调优参数不设配置键（用客户端默认或实现常量）。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
