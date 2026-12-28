# aifei-mq 设计文档

本文是 `aifei-mq` 的设计事实来源：模块定位、公共 API 契约、装配链路与后端工厂表以本文为准。面向使用者（安装 / 用法 / 配置）的说明见 `README.md`；面向开发代理的约束见模块 `AGENTS.md`；测试策略见 `docs/testing.md`。

`aifei-mq` 是 aifei 生态的库模块（可被应用依赖的 SDK），不是应用工程：没有 `AppConfig` / `Launcher` / `service/` 包 / `webapp/` / HTTP 路由 / HIO / 表结构 / Db+Row / Generator，只有「公共 API + 内部实现 + 一个装配用 `MqPlugin`」。工程结构为单模块 `io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT`（`packaging=jar`），内含 7 个后端；主源码 21 个 / 测试文件 23 个。**真机验证状态**：仅 `rabbitmq` 已真机验证（2026-11-06，CloudAMQP，RabbitMQ 4.3.6）；`rocketmq` / `mqtt` / `mqtt5` / `kafka` / `redisstream` 的运行期语义**未做真机 broker 验证**。

---

## 1. 模块定位与设计原则

### 1.1 定位

`aifei-mq` 为 aifei 应用补齐框架未覆盖的**异步消息能力**（解耦、削峰）。业务只依赖根包 6 个公共类型（`Message` / `MqClient` / `MessageListener` / `SendResult` / `MqException` / `MqKit`），取用方式为 `@Inject MqClient` 或 `MqKit` 静态门面：**发送与订阅代码保持一致；投递、持久化、顺序和重复语义由后端决定**（不承诺「换后端只改配置即行为等价」）。

- 坐标：`io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT`（`packaging=jar`）
- 包名：`cn.hg.aifei.mq`
- 技术基线：**Java 8**（语法与 API 双约束，主 JAR class major version = 52）

### 1.3 「单模块 + 显式引客户端 + 内置后端工厂表」

`aifei-mq` 一个 JAR 承载**公共 API 6 类型 + `internal` + `aifei.MqPlugin` + 7 个后端实现包**。只引本依赖即可用默认 `memory`（零第三方运行依赖）；使用真实后端须**自行引入对应客户端**。

- **稳定支持矩阵**：`memory` / `rocketmq` / `rabbitmq`；`mqtt` / `mqtt5` / `kafka` / `redisstream` **随包提供但不承诺运行期语义**（未做真机 broker 验证）。
- **真机验证状态**：当前**仅 `rabbitmq` 已真机验证**（2026-11-06，CloudAMQP，RabbitMQ 4.3.6）；`rocketmq` / `mqtt` / `mqtt5` / `kafka` / `redisstream` **均未做真机 broker 验证**——与上面的**支持级别无关**（`rocketmq` 仍属稳定支持矩阵）。
- **后端工厂表**：`internal.MqBusFactory` 是类型到总线的唯一登记点——`types()` 返回 7 个已知类型，`create(MqConfig)` 按 `config.type()` 分派到对应后端总线；不引入 `ServiceLoader` 等运行时发现机制。
- **新增后端 = 在本 JAR 内新增实现包**：新增 `XxxMessageBus extends AbstractMessageBus`（`TYPE` 常量 + `publish` + `closeResources`，需要时覆写 `onSubscribe`）+ 在 `MqBusFactory` 登记一行分支；装配逻辑与 `MqPlugin` 无需改动。
- **客户端依赖一律 `optional`**：6 个中间件客户端在本模块编译与测试期可见，但**不向下游传递**；消费方按 `mq.type` 自行引入（版本见 §9）。未引入客户端而配置该 `type` 属配置错误，`MqPlugin.start()` 回滚后抛 `NoClassDefFoundError`。
- 后端配置沿用 `mq.<type>.*`；**内存后端无额外键**（**不引入** `mq.memory.*`）；RocketMQ 后端键见 §4.3 / §5.5。
- **MQTT 是两个独立后端**：v3.1.1（`mqtt`）与 v5.0（`mqtt5`）各有自己的总线类与配置命名空间 `mq.mqtt.*` 与 `mq.mqtt5.*`，**不引入** `mq.mqtt.version` 键。
- 各后端实现表见 §4.6–§4.10，差异落点见 §5.6 (C)，依赖见 §9。

### 1.4 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | **公共 API 零第三方类型**：根包 6 个公共类型**不含**任何第三方类型 |
| 2 | **公共 API 零框架类型**：`cn.aifei.*` 只允许出现在 `cn.hg.aifei.mq.aifei` 接入包（即只允许 `MqPlugin` 一个类引用框架） |
| 3 | 根包公共类型**逐个列出并说明职责**（§3），**精确 6 个**；新增公共类型必须先过设计决策 |
| 4 | **第三方依赖分层隔离**：契约层（根包 / `internal` / `aifei`）**零第三方类型**；6 个客户端以 `optional` 声明、只被实现包使用且**不向下游传递**（见 §9）；框架内核 `cn.aifei:aifei:1.1.2` 为 `provided`，测试依赖 `junit` 为 `test` |
| 5 | Java 8 语法与 API；主 JAR class major version = 52 |
| 6 | 每类规则只有一个定义点（校验 / 配置域常量 / 编解码 / 注册表 / 总线投递 / 单例持有） |

> 第 1、2 条由**架构门禁测试** `ArchitectureBoundaryTest` 强制（§12，共 7 例），不得放宽或绕过。

### 1.5 设计原则

1. **接口极简、实现无关**：业务只依赖根包 6 类型；实现经 `@Inject MqClient` 或 `MqKit` 静态门面取用；引本依赖即可用默认 `memory`，真实后端另引客户端（§1.3）。
2. **零依赖优先**：契约层与 `memory` 后端均零第三方运行依赖；`aifei` 为 `provided`。
3. **行为契约可测**：投递语义、异常分类、关闭语义、配置键名均表述到「可写断言」的程度（§5）。
4. **保持极简**：不做未被需求驱动的抽象；后端工厂表是需求内唯一允许的抽象。
5. **基线一致**：无页面，故无 UI 基线；公共面与配置键名对齐需求文档第四节。
6. **公共面准入判据**：公共 API 的**每个参数**与共同底线 (A) 的**每条条款**，都必须能被**每一个后端有意义地实现**；只能被部分后端实现的后端特有概念**不得**进入 (A) 与公共方法签名。正式表述与来源见 §5.7。

---

## 2. 术语表

| 术语 | 含义 | 归属 |
| --- | --- | --- |
| **主题 topic** | 消息的投递通道名；订阅与发送都以它配对 | 根包 / 配置 |
| **消息 Message** | 一次消息载荷：主题 + `byte[]`，不可变、防御性拷贝 | 根包（公共） |
| **消息客户端 MqClient** | 发送端与订阅端合一：3 个 `send` 重载 + `subscribe` / `unsubscribe` | 根包（公共接口） |
| **监听器 MessageListener** | 消费回调：`onMessage(Message)`，函数式接口 | 根包（公共接口） |
| **发送结果 SendResult** | `topic` + `messageId`；失败即抛异常，**无 success 布尔** | 根包（公共） |
| **消息客户端门面 MqKit** | 静态取用 `use()` / `use(instanceName)` + 5 个静态镜像（`send`×3、`subscribe`、`unsubscribe`） | 根包（公共） |
| **命名实例** | 由 `mq.names` 声明的扩展实例；主实例走根级 `mq.*`，命名实例走 `mq.<name>.*` | 配置域 |
| **总线 MessageBus** | 后端统一内部对象：`publish` / `subscribe` / `unsubscribe` / `close` 四方法；跨后端共同底线由基类 `AbstractMessageBus` 实现，面向应用的视图由 `internal.BusClient` 薄封装 | `internal`（契约）/ 各实现包 |
| **后端标识 type** | `mq.type` 取值，如 `"memory"`；类型集合由 `MqBusFactory.types()` 提供 | `internal` |
| **后端工厂表 MqBusFactory** | 后端标识到总线实现的唯一登记与分派：`types()` 返回 7 个类型、`create(MqConfig)` 建对应后端总线；新增后端在此登记 | `internal` |
| **实例注册表 MqInstanceManager** | 运行期按**实例名**登记 / 取用 `MqClient`（多实例），供 `MqKit` 取用 | `internal` |

---

## 3. 公共 API 契约（根包精确 6 类型）

根包 `cn.hg.aifei.mq` **精确 6 个公共类型**：`Message` / `MqClient` / `MessageListener` / `SendResult` / `MqException` / `MqKit`。此清单为门禁断言 `EXPECTED_PUBLIC_TYPES` 的**唯一事实来源**。


### 3.1 `Message`（不可变值对象）

```java
public final class Message {
    private final String topic;
    private final byte[] payload;

    private Message(String topic, byte[] payload) { ... }

    public static Message of(String topic, byte[] payload);   // 唯一工厂
    public String topic();
    public byte[] payload();                                  // 防御性拷贝（出参）
    // equals / hashCode / toString（值语义）
}
```

- **私有构造 + 唯一静态工厂 `of`**；**不提供** String 工厂、**不提供**任何解码访问器（如 `asString()` / `text()`）。
- 校验经 `internal.MqValidator`（`requireTopic` 非空非空白 + `requirePayload` 非空）——**校验唯一定义点**，不在本类内联复制规则。
- `payload` **入参出参双向防御性拷贝**（`of` 时 clone、`payload()` 返回 clone）。
- `equals` 按「`topic` + `payload` 字节内容」判定；`hashCode` 用 `Arrays.hashCode`。

### 3.2 `MqClient`（公共接口：发送与订阅合一）

```java
public interface MqClient {
    SendResult send(Message message);
    SendResult send(String topic, byte[] payload);
    SendResult send(String topic, String text);   // 便捷重载：text 以 UTF-8 编码为 payload
    void subscribe(String topic, MessageListener listener);
    void unsubscribe(String topic, MessageListener listener);
}
```

- **发送端恰好 3 个 `send` 重载**，不多不少；**订阅端 2 个方法均返回 `void`**。
- `send(topic, null)` 因 `byte[]` / `String` 两个重载二义而无法编译；按契约传 `null` 触发 `IllegalArgumentException` 时需写 `(byte[]) null` 或 `(String) null`（`MqKit` 的静态 `send` 同）。
- 发送语义：**同步投递**（§5.1）；**无订阅者时 `send` 仍成功返回 `SendResult`（含 `messageId`）——属跨后端共同底线（§5.6 A5）**；而消息**被丢弃还是留存随后端而变**（内存后端丢弃，broker 独立存储、待消费者上线后消费，§5.6 B6）。
- `subscribe`：**登记**——把监听器登记到该主题，此后该主题上的消息都会回调该监听器；**登记语义属共同底线**（§5.6 A3）。
- `unsubscribe`：**取消**——从该主题的登记列表中移除**该监听器实例**。语义如下：

| 维度 | 语义 |
| --- | --- |
| 签名 | `void unsubscribe(String topic, MessageListener listener)` |
| 取消粒度 | 移除该主题登记列表中**该 listener 实例**；**按实例身份（引用相等）判定，不用 `equals`** |
| 重复取消 | **幂等静默 no-op**（不抛） |
| 取消未登记的订阅 | **幂等静默 no-op**（不抛）——与「取消已被取消的 listener」表现相同 |
| `close()` / `stop()` 后调用 | **`IllegalStateException`**（状态非法；与 `subscribe` 停止后语义一致，§5.4 / §5.6 A9） |
| 参数非法 | `topic` 空 / 空白、`listener` 为 `null` → **`IllegalArgumentException`**，校验复用 `internal.MqValidator.requireTopic` / `requireListener`（**校验唯一定义点**，§5.6 A8） |

- **为何按实例身份（引用相等）而非 `equals`**：`MessageListener` 是**函数式接口**，实际入参多为 lambda 或方法引用，其 `equals` **无可靠语义**（同一「逻辑」在不同调用点可能是不等实例，接口也未约定值语义）；按**实例身份**移除才能与「`subscribe` 当时登记的就是这个实例」严格对应，语义可判定、可断言。
- **跨后端分层**：`unsubscribe` 的**共同底线**只保证「**取消后本进程不再向该 listener 派发该主题的消息**」（§5.6 A3）；真实后端（RocketMQ 等）在**拉取 / 消费组**模型下的「按 listener 取消」属**尽力语义**（§5.6 B10）。此外，「无订阅者」须区分**共同底线**（`send` 仍成功返回 `SendResult`，§5.6 A5）与**后端差异**（消息被丢弃 / 留存，§5.6 B6）；消费位点 / 消费组等其它差异维度见 §5.6（B）。

### 3.3 `MessageListener`（公共函数式接口）

```java
@FunctionalInterface
public interface MessageListener {
    void onMessage(Message message);
}
```

### 3.4 `SendResult`（不可变值对象）

```java
public final class SendResult {
    private final String topic;
    private final String messageId;

    private SendResult(String topic, String messageId) { ... }

    public static SendResult of(String topic, String messageId);   // 唯一工厂
    public String topic();
    public String messageId();
    // equals / hashCode / toString（值语义）
}
```

- 字段**仅** `topic` + `messageId`，**无 success 布尔**（失败即抛 `MqException`；参数非法抛 `IllegalArgumentException`）。
- `messageId` 由**实现**（后端或适配器）生成且**恒非空**；内存后端格式见 §5.1，各后端取值口径与本地生成格式见 §5.6 B7。
- 校验经 `internal.MqValidator`（`requireTopic` + `requireMessageId`）。
- **`messageId` 的使用边界**：仅供诊断与排障；唯一性范围**仅本进程**，禁止用作业务幂等键、跨进程对账凭据或 broker 侧查询键（完整口径见 §5.6）。`SendResult` 保留，不改 `send` 返回类型。

### 3.5 `MqException`（唯一未受检异常）

```java
public class MqException extends RuntimeException {
    public MqException(String message);
    public MqException(String message, Throwable cause);
}
```

- **单一未受检异常**，**不细分**连接异常（层次不细分）。
- **仅在「运行时故障」场景抛出**；参数非法用 `IllegalArgumentException`、状态非法用 `IllegalStateException`（分类见 §5.4）。
- 内存后端**无外部运行时故障源**，故本版不会从 `memory` 抛出 `MqException`；该类型为后续真实后端与运行时故障保留。

### 3.6 `MqKit`（公共静态门面）

`final` + 私有构造的**零实例状态门面类**，只在取用期经 `internal.MqInstanceManager` 按实例名取运行期实例（形态对齐 `aifei-cache` 的 `CacheKit` / `CounterKit`）。

```java
public final class MqKit {
    public static MqClient use();                          // 主实例
    public static MqClient use(String instanceName);       // 命名实例
    public static SendResult send(Message message);        // ↓ 静态镜像：一律作用于主实例
    public static SendResult send(String topic, byte[] payload);
    public static SendResult send(String topic, String text);
    public static void subscribe(String topic, MessageListener listener);
    public static void unsubscribe(String topic, MessageListener listener);
}
```

- **取用**：`use()` 取**主实例**（对齐 `Config.MAIN_INSTANCE_NAME` 机制，§5.5）、`use(name)` 取 `mq.names` 声明的**命名实例**；取到的是与 `@Inject MqClient` 注入的**同一个对象**（`@Inject` 只对应主实例）。
- **镜像**：`send`×3、`subscribe`、`unsubscribe` 一律**只做转发**——**不重复校验、不转换异常**；参数 / 异常契约同 `MqClient` 对应方法（含「按实例身份移除 listener」「重复 / 未登记取消为幂等 no-op」，§3.2；文本 UTF-8 编码由 `internal.BusClient` 完成）。
- **异常口径（先状态、后参数）**：未启动 / 已停止 → `IllegalStateException`（`use()` 与全部镜像）；实例名为空 / 非法 / 保留名 / 未注册 → `IllegalArgumentException`（仅 `use(name)`）。与 `aifei-cache` 的 `CacheManager.lookup` 逐条对齐。

### 3.7 公共面计数口径（供门禁复用）

「根包公共类型」= `src/main/java/cn/hg/aifei/mq/` **目录直接子级的 `.java` 文件**（不含子包；`MqPlugin` 在 `.../mq/aifei/`、`internal` / 各后端实现包均不计入）：`Message`（final class）/ `MqClient`（interface）/ `MessageListener`（interface，函数式）/ `SendResult`（final class）/ `MqException`（class，`extends RuntimeException`）/ `MqKit`（final 静态工具）——**精确 6 个**，为门禁断言 `EXPECTED_PUBLIC_TYPES` / `EXPECTED_ROOT_TYPES` 的唯一事实来源（§12.2）。

---

## 4. 内部结构

### 4.1 `internal`（非承诺 API，**框架无关**）

> 关键约束：门禁规定 `cn.aifei.*` 只允许出现在 `aifei` 接入包，**故 `internal` 与 `memory` 一律不得 import `Prop` 等框架类型**。配置**对象**与**键常量**留 `internal`；`Prop` 转 JDK `Properties` 由 `aifei.MqPlugin` 直接调用 `prop.getProperties()` 后交给 `MqConfig`（§4.4）。

| 类型 | 形态 | 职责 |
| --- | --- | --- |
| `MqValidator` | final + 静态方法 | **参数校验唯一定义点**：`requireTopic` / `requirePayload` / `requireText` / `requireMessage` / `requireMessageId` / `requireListener`（违规抛 `IllegalArgumentException`） |
| `MqConfig` | final 值对象 | **配置域与键常量唯一定义点**：`ROOT_PREFIX="mq"`、`TYPE_KEY="mq.type"`、`NAMES_KEY="mq.names"`、`DEFAULT_TYPE="memory"`、`MAIN_INSTANCE_NAME="__MAIN__"`；`parseInstanceNames(Properties, String)`（解析并校验 `mq.names`：空项 / 重名 / 保留名 / `__MAIN__` 即 `IllegalArgumentException`）；`requireInstanceName(String)`（实例名合法性唯一定义点）；`parse(Properties, Set, String instanceName)`（按实例名派生**实例前缀**——主实例 `mq`、命名实例 `mq.<name>`——读 `<实例前缀>.type`，缺省 `memory`，未注册类型抛 `MqException`）；`type()` / `prefix()`（实例前缀）/ `get(relativeKey)`（读 `<实例前缀>.<type>.<relativeKey>`，不剥离空白）；**读取与取值校验合一**的类型化读取 `textValue` / `stringValue` / `booleanValue` / `intValue(key, default, min, max)` / `longValue(key, default, min, max)`（区间越界即 `IllegalArgumentException`，消息形如 `<type> config value must be within <min>-<max>: <key>=<value>`；默认值不再校验）；未注册类型的异常构造 `unsupportedType(type, knownTypes)`（包内可见，配置校验与工厂共用一处措辞） |
| `MqInstanceManager` | final + 静态方法 | **运行期实例注册表唯一定义点（多实例）**：`register(String instanceName, MqClient)` / `client(String instanceName)` / `clear()`（清空全部实例）；**取用期先生命周期后参数**——未启动 / 已停止（尚未登记过任何实例、或已 `clear()`）抛 `IllegalStateException`，实例名为空 / 非法 / 未注册抛 `IllegalArgumentException` |
| `MessageBus` | interface（`extends AutoCloseable`） | **总线契约（4 方法）**：`publish(Message)` / `subscribe(String, MessageListener)` / `unsubscribe(String, MessageListener)` / `close()` |
| `AbstractMessageBus` | abstract class（implements `MessageBus`） | **跨后端共同底线唯一定义点**：`subscribe` / `unsubscribe` / `close` 为 **final**（订阅登记表 `Map<String, List<MessageListener>>`、按实例身份取消、顺序派发 `dispatch(String, Message)` 与 `dispatch(String, String, byte[])`、监听器异常隔离、关闭状态校验 `requireOpen()`、`isClosed()`）；`close()` 幂等（仅**首次**调用清空登记表并执行资源清理）；两个扩展点——`protected void onSubscribe(String topic)`（默认空实现，在**本地登记之后**、仍在订阅串行区内调用；抛异常时基类撤回本次本地登记再把异常上抛）与 `protected abstract void closeResources()`（仅首次 `close()` 调用一次） |
| `BusClient` | final（非承诺 API，装配层使用） | **消息客户端视图唯一定义点**：实现公共 `MqClient` 的 3 个 `send` 重载（经 `MqValidator` 校验后委托 `bus.publish`；`send(topic, String)` 在此做 **UTF-8 编码**）+ `subscribe` / `unsubscribe`（校验后委托总线） |
| `MqBusFactory` | final（全静态，私有构造） | **后端工厂表唯一定义点**：`types()` 返回 7 个已知类型的不可修改集合（顺序 `memory` / `rocketmq` / `mqtt` / `mqtt5` / `rabbitmq` / `kafka` / `redisstream`）；`create(MqConfig)` 按 `config.type()` 建对应后端总线；类型未命中抛 `MqException`（消息提示排查 `mq.type` 与客户端依赖，并列出已知类型）；类型字面量只在各后端的 `TYPE` 常量定义，工厂只引用这些常量 |

> 不提供**运行时注册入口**（无 `register` 一类公开方法）：扩展后端的既定方式是**新增实现包 + 在 `MqBusFactory` 登记一行分支**（§4.5 / §15），契约层不感知具体后端实现；类型集合即 `types()`，未命中的 `mq.type` 在启动期明确报错，不静默回落。

### 4.2 `memory`（默认后端实现，`cn.hg.aifei.mq.memory`）

| 类型 | 形态 | 职责 |
| --- | --- | --- |
| `MemoryMessageBus` | extends `AbstractMessageBus` | 进程内发布-订阅总线：`TYPE` 引用 `MqConfig.DEFAULT_TYPE`（内存后端无额外配置键，构造只做 `config` 非空校验）；订阅登记、按实例身份取消、顺序派发、监听器异常隔离与关闭状态校验一律继承 `internal.AbstractMessageBus`；另有 `AtomicLong`（messageId 序号）；`@Override publish(Message)` 只做「关闭校验 → 分配 messageId → 派发 → 返回 `SendResult`」；`closeResources()` 为空（无进程外资源） |

**投递实现要点**：`publish` 先做关闭校验（`requireOpen()`），再分配 `messageId`，再**按订阅登记顺序**逐个同步回调（基类 `dispatch`）；单个监听器抛出的 `RuntimeException` **就地隔离捕获**（不中断其余订阅者、不上抛），返回 `SendResult`。

**取消登记实现要点（基类 `AbstractMessageBus`）**：`unsubscribe` 先判 `closed`（已关闭抛 `IllegalStateException`），再从该主题的 `CopyOnWriteArrayList` 中**按实例身份**移除该 listener——即迭代列表、以 `==` 比对引用、移除**首个引用相等**的元素（`list.removeIf(entry -> entry == listener)`）；目标主题未登记或列表内无该实例时**静默返回**（幂等 no-op、不抛）。要点与理由：

1. **空列表保留、不移除主题键**：取消最后一个监听器后**保留该主题的空列表**，不 `remove` 主题键。理由：① 值的列表对象在并发 `subscribe`（`computeIfAbsent`）下是稳定锚点，删键会与并发追加竞争、可能丢失登记；② 「未订阅」与「曾订阅后全部取消」表现一致（均为不再派发），无需引入键移除的额外同步面。
2. **迭代安全**：`CopyOnWriteArrayList` 的迭代基于**快照**，取消不影响**正在进行**的 `publish` 迭代；`unsubscribe` 返回后**后续** `send` 不再回调该 listener。同步投递下，`unsubscribe` 的**事后语义**（返回后新发起的投递不再派发该 listener）成立；与**并发** `send` 的竞态不作保证（与「并发 `send` 相对顺序不作保证」同一取舍，§5.1）。
3. **值类型是 `List<MessageListener>`**：基类以 `Map<String, List<MessageListener>>` 声明、值对象为 `CopyOnWriteArrayList`，`unsubscribe` 不改变该结构约定。


### 4.3 `rocketmq`（真实后端实现，`cn.hg.aifei.mq.rocketmq`）

> 本包是**第三方类型（`org.apache.rocketmq.*`）唯一允许的落点**（与 `memory` 同属实现包，门禁自动放行，§12.1）。

| 类型 | 形态 | 职责 |
| --- | --- | --- |
| `RocketMqMessageBus` | extends `AbstractMessageBus` | RocketMQ 总线：构造内读配置并启动 `DefaultMQProducer`、创建 `DefaultMQPushConsumer`；订阅登记与关闭状态继承 `AbstractMessageBus`，`onSubscribe(topic)` 负责首次订阅该主题时向消费者登记并启动、`closeResources()` 关闭两个客户端；`@Override publish(Message)` 同步发送 |

**配置键**（经 `MqConfig.get(relativeKey)` 读取；键名字面量集中在本实现包，**不得**手写 `"mq.rocketmq."` 前缀——命名实例下实际前缀为 `mq.<name>.rocketmq.`，仍由 `MqConfig.get(relativeKey)` 统一拼装）：

| 键（相对 `<实例前缀>.rocketmq.`；主实例即 `mq.rocketmq.`） | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `namesrv-addr` | **是** | — | nameserver 地址，形如 `host:port`（多个以 `;` 分隔）；缺失即 `MqException`（**配置错误**：启动期失败，不留半装配；**不校验连通性**，见下方「装配与建连时机」与 §5.6 B12） |
| `producer-group` | 否 | `DEFAULT_PRODUCER` | `DefaultMQProducer` 生产者组 |
| `consumer-group` | 否 | `DEFAULT_CONSUMER` | `DefaultMQPushConsumer` 消费者组 |

> **无 topic 相关键**：发送 / 订阅主题由调用方在 `send` / `subscribe` 时给定；topic 是否自动创建属 broker 侧设置（§5.6 B6 / B11）。

**装配与建连时机（须区分「配置」与「连通性」）**：链路为 `MqPlugin.start()` → `MqConfig.parse` → `MqBusFactory.create(config)` → `new RocketMqMessageBus(config)`。

- **配置层面（启动期完成，失败即启动失败，不留半装配）**：`mq.type` 未命中工厂表（`MqBusFactory.types()` 无该类型）、必填键 `namesrv-addr` 缺失或值非法，均在 `MqPlugin.start()` 链路内**立即**抛出（`IllegalArgumentException` / `MqException`）；此时尚未注册任何实例，**不留半装配状态**（§5.5）。
- **连通性层面（随后端而定，RocketMQ 不保证启动期暴露）**：producer 在总线构造内调用 `DefaultMQProducer#start()`，但**该调用不校验 nameserver 连通性**（懒连接：初始化即可成功，真正连网发生在首次发送 / 拉取）。故 nameserver 不可达时 `MqPlugin.start()` **不会失败**，应用照常启动，故障**延迟到首次 `send`（或消费拉取）才暴露**为 `MqException`。即**「启动成功」≠「后端可达」**（§5.6 B12 与 (C) B12）。
- **consumer 延迟启动**：订阅主题在启动时未知，故 `consumer.subscribe(topic, "*")` + `consumer.start()` 延迟到**首次订阅该主题**（由 `onSubscribe` 挂钩完成）；后续新增主题再次 `consumer.subscribe(...)`。首次订阅时 consumer 启动失败抛 `MqException`（运行时故障，§5.4）。

**投递 / 消费映射**：`publish` → `DefaultMQProducer.send(org.apache.rocketmq.common.message.Message)`（**同步发送**）→ 取 broker 返回的 `SendResult.getMsgId()` 作为 `messageId`（§5.6 B7）；非 `SEND_OK` 或抛出 `MQClientException` / `MQBrokerException` / `RemotingException` / `InterruptedException` → 包装为 `MqException`（`InterruptedException` 需回填中断标志）。消费适配器在 RocketMQ **消费线程**内按本地登记顺序回调，`MessageExt.getBody()` 经 `Message.of(topic, body)` 构造 `Message`；单个监听器异常就地隔离（§5.6 A4）。

- **真机验证状态**：未做真机 broker 验证（本模块当前**仅 `rabbitmq` 已真机验证**，见 §4.8）。

### 4.4 `aifei`（装配接入，`cn.hg.aifei.mq.aifei`）

| 类型 | 形态 | 职责 |
| --- | --- | --- |
| `MqPlugin` | implements `cn.aifei.plugin.Plugin` | **全模块唯一 import 框架类型的类**；构造只持 `Prop`；`start()` 按 `mq.names` 装配**多个实例**（主实例 + 命名实例）并注册，`stop()` 注销并关闭**全部**实例 |

装配细节：`MqPlugin` 构造器 `MqPlugin(Prop prop)`（`prop == null` 抛 `IllegalArgumentException`），**单构造器**（每个实例一条总线、一个 `MqClient` 视图，发送与订阅共用同一后端实例与 `mq.*` 配置体系）。

**多实例装配口径（对齐 `aifei-cache` 的 `CachePlugin`）**：

- **实例名单**：`MqConfig.parseInstanceNames(prop.getProperties(), MqConfig.NAMES_KEY)` 解析 `mq.names` 得到命名实例；待装配名单 = **主实例（恒在首位）** + 命名实例（`mq.names` 顺序）。
- **逐实例装配**：对每个实例名，`MqConfig.parse(prop.getProperties(), MqBusFactory.types(), instanceName)` → `MqBusFactory.create(config)` → 装配层 `new BusClient(bus)` → `MqInstanceManager.register(instanceName, client)`；同时把该实例的总线纳入本次装配的关闭清单。
- **主实例与命名实例的注册**：`@Inject` 只注入**主实例**（`AopKit.addSingletonObject(MqClient.class, 主实例 client)`）——`AopKit` **按类型注册、无按名通道**（与 `aifei-cache` 现状一致），命名实例只能经 `MqKit.use(name)` 取。主实例名取 `MqConfig.MAIN_INSTANCE_NAME`（`"__MAIN__"`，沿用 `aifei-cache` 的 `Config.MAIN_INSTANCE_NAME` 机制，§5.5）。
- **装配原子性**：任一实例装配失败（配置非法 / `mq.type` 未命中工厂表 / 建总线失败）→ **立即抛出**（`IllegalArgumentException` / `MqException`），`start()` **不留半装配**——已登记的实例全部回滚（`MqInstanceManager.clear()`）并关闭已建成的总线（关闭失败挂到原始异常的抑制异常上，不掩盖原始故障），应用启动失败。
- **生命周期**：`stop()` 关闭**全部**实例（幂等，§5.3）。

### 4.5 后端实现包的共用约定

> 每个后端是一个**实现包**（`memory` / `rocketmq` / `rabbitmq` / `mqtt` / `mqtt5` / `kafka` / `redisstream`），**各 1 个类**（`XxxMessageBus`）。第三方客户端类型**只允许**出现在实现包内；契约层不含任何后端实现（§15）。后端类型与实现包的对应由 `MqBusFactory` 登记（§4.1），不引入 `ServiceLoader` 之类的运行时发现。

**命名约定**：类名取「**`<产品名>` + `MessageBus`**」，产品名分别为 `Memory` / `RocketMq` / `Mqtt` / `Mqtt5` / `RabbitMq` / `Kafka` / `RedisStream`。包名与后端标识字面量同名：`cn.hg.aifei.mq.memory` / `.rocketmq` / `.mqtt` / `.mqtt5` / `.rabbitmq` / `.kafka` / `.redisstream`，`TYPE` 分别取 `"memory"` / `"rocketmq"` / `"mqtt"` / `"mqtt5"` / `"rabbitmq"` / `"kafka"` / `"redisstream"`。

**共用骨架（每个后端逐条遵守）**：

| # | 约定 |
| --- | --- |
| 1 | `XxxMessageBus extends AbstractMessageBus`：`public static final String TYPE`（该后端标识字面量唯一定义点；`memory` 引用 `MqConfig.DEFAULT_TYPE`）、构造器 `XxxMessageBus(MqConfig config)`（建连与配置取值在构造内现读现用）、`@Override publish(Message)`（首行 `requireOpen()` 关闭校验）与 `@Override protected void closeResources()`（协议资源清理，自行隔离关闭期异常）；需要向 broker 登记主题的后端覆写 `protected void onSubscribe(String topic)` |
| 2 | **该后端专有配置键名常量集中于此**（键名常量唯一定义点），键值一律经 `MqConfig` 读取（`get` / `textValue` / `stringValue` / `booleanValue` / `intValue` / `longValue`，取值区间由读取方法自带），**不得手写** `"mq.mqtt."` / `"mq.kafka."` 之类前缀（命名实例下实际前缀为 `mq.<name>.<type>.`，§5.5） |
| 3 | **订阅底线一律复用基类**：不得在实现包内声明 `subscribe` / `unsubscribe` 方法或自建订阅登记表（门禁⑦强制）；后端只提供「该主题首次被订阅时做什么」（`onSubscribe`）——本地登记、按实例身份取消、顺序派发、监听器异常隔离、关闭状态校验与清理全在 `AbstractMessageBus` |
| 4 | **登记**：在 `MqBusFactory` 的 `types()` 集合与 `create(config)` 分派中各加一行（只引用该后端的 `TYPE` 常量，**不写第二份字面量**）；**不回头改** `MqPlugin` 与装配逻辑 |
| 5 | **配置键名风格**：一律 kebab-case（与既有 `namesrv-addr` / `producer-group` 一致）；键名相对 `<实例前缀>.<type>.`；面向使用者的键表见 `README.md`，本文只列「必填 + 改变可观测行为」的键。**唯一例外**：`rabbitmq` 的 SSL 参数用 `ssl.*` 点号分层（`ssl.enabled` / `ssl.algorithm` / `ssl.trust-store[-type|-password]` / `ssl.key-store[-type|-password]`），对齐 TLS 配置惯例 |
| 6 | **公共面零扩张**：不新增公共类型、不改 `MqClient.send`（仍恰好 3 个重载）、不改 `MqClient` 的订阅签名；新能力一律经「后端实现 + 配置域 + §5.6 (B)/(C)」表达 |

> **§4.6–§4.10 的定位**：只写**该后端相对共同骨架（本节）的差异要点**——类清单恒为「1 个总线类」，配置键名以各总线键名常量为准（§11.1），行为差异的权威表在 §5.6 (C)；`mqtt` / `mqtt5` / `kafka` / `redisstream` **未做真机 broker 验证、不承诺行为**（§15），`rabbitmq` 的验证状态见 §4.8（当前**唯一**已真机验证的后端）。


### 4.6 `mqtt`（MQTT v3.1.1，实验性 · 随包提供，`cn.hg.aifei.mq.mqtt`）

单一类：`MqttMessageBus`（`TYPE = "mqtt"`；持单一 MQTT 客户端、本地 `messageId` 序号；订阅登记与关闭状态继承 `AbstractMessageBus`，`onSubscribe` 向客户端登记过滤器）。**配置键**以 `MqttMessageBus` 键名常量为准（§11.1），取值经 `MqConfig` 类型化读取；必填 `broker-url`（缺失即启动期失败、不留半装配），键面共 7 个：`broker-url` / `client-id` / `clean-session` / `qos` / `retain` / `username` / `password`。心跳 60 秒、连接超时 30 秒、原生自动重连恒开且重连退避上限 30 秒均退为实现常量（`KEEP_ALIVE_SECONDS` / `CONNECTION_TIMEOUT_SECONDS` / `RECONNECT_DELAY_MAX_MILLIS`），不再作配置项。

- **生产与消费共用一个客户端（一条连接）**：3.1.1 是「一个 `client-id` 一条连接」，故无「producer 先启、consumer 延迟」的分段——总线构造内即建连并 **fail-fast**（broker 不可达 → `MqException` → `MqPlugin.start()` 失败并回滚，§4.4），**与 RocketMQ 的懒连接相反**（§5.6 B12）。
- **投递 / 消费映射**：`publish` 以配置 `qos` / `retain` 发布原始字节（无序列化层）；`messageId` 由**适配器本地生成**（格式见 §5.6 (B)）；回调在**客户端回调线程**、按本地登记顺序派发，监听器异常就地隔离（A4）；同一过滤器只向客户端登记一次（去重），派发仍按本地登记顺序。
- **`unsubscribe` 只解除本地按实例身份登记**（不向 broker 发送，§5.6 B10）；`close()` 后不再重连。
- **运行期语义未做真机 broker 验证**（当前仅 `rabbitmq` 已真机验证，见 §4.8）。

### 4.7 `mqtt5`（MQTT v5.0，实验性 · 随包提供，`cn.hg.aifei.mq.mqtt5`）

**独立后端**：与 `mqtt` 各有总线类与命名空间（`mq.mqtt5.*` 与 `mq.mqtt.*` 互不相通），**不引入** `mq.mqtt.version` 键。单一类：`Mqtt5MessageBus`（`TYPE = "mqtt5"`）。

- **与 v3 的键面差异**：`clean-session` → `clean-start` + `session-expiry-interval-seconds`；`client-id` 缺省由**适配器**生成（v5 客户端无「生成 client-id」API，仅用于建连、不写回配置）；键面共 8 个（`broker-url` / `client-id` / `clean-start` / `session-expiry-interval-seconds` / `qos` / `retain` / `username` / `password`）；心跳 60 秒、连接超时 30 秒、原生自动重连恒开且重连退避 1 秒起 / 上限 30 秒退为实现常量（`KEEP_ALIVE_SECONDS` / `CONNECTION_TIMEOUT_SECONDS` / `RECONNECT_DELAY_MILLIS` / `RECONNECT_DELAY_MAX_MILLIS`），不再作配置项。
- **建连与投递语义**与 §4.6 **同构**：单一客户端、构造内建连 **fail-fast**、回调在客户端线程、`messageId` 适配器本地生成、`unsubscribe` 本地尽力语义；v5 的**共享订阅** `$share/<group>/<topic>` 由**调用方在 topic 内**表达。
- **运行期语义未做真机 broker 验证**（当前仅 `rabbitmq` 已真机验证，见 §4.8）。

### 4.8 `rabbitmq`（RabbitMQ，稳定 · 发布，`cn.hg.aifei.mq.rabbitmq`）

单一类：`RabbitMqMessageBus`（`TYPE = "rabbitmq"`）。**配置键**以总线键名常量为准（§11.1）：必填 `host`；键面共 10 个——`host` / `port`（默认 `5672`）/ `virtual-host` / `username` / `password` / `exchange` / `exchange-type` / `durable` / `prefetch` / `publisher-confirms`，另有 TLS 的 8 个 `ssl.*` 键（`ssl.enabled` 关闭时不读取）。建连超时 60 秒、网络恢复间隔 5 秒、客户端原生自动恢复与拓扑恢复恒开均退为实现常量/常量设置（`CONNECTION_TIMEOUT_MILLIS` / `NETWORK_RECOVERY_INTERVAL_MILLIS`），不再作配置项。

- **建连时机**：`Connection` + 发布 `Channel` 在总线构造内建立（**eager**）——broker 不可达即 `MqException`、**启动期暴露连通性故障**（§5.6 B12）；**消费侧延迟到首次 `subscribe`**：按 `durable` 声明队列 →（配置了 `exchange` 时按 `exchange-type` 声明交换机并绑定，binding key = topic）→ 开始投递。
- **投递 / 消费映射**：`publish` → `basicPublish`（routing key = topic）；未开 `publisher-confirms` 时 `messageId` 由适配器本地生成，开启时取确认序号；消费侧 **`autoAck=false` + 逐条派发后确认**（监听器异常就地隔离、不触发协议层重投，未确认即断开则 broker 重投 = at-least-once）；`publisher-confirms=true` 时 `publish` **同步等待**确认（无超时键，按客户端默认）。
- **TLS（`ssl.*`）**：`ssl.enabled=true` 时在 `newConnection()` **之前**用 JDK `SSLContext` 装配上下文——`ssl.trust-store` 缺省走 JVM 默认信任库，`ssl.key-store` 缺省不提交客户端证书（双向认证须显式配证书库），库类型缺省 `PKCS12`；上下文构建失败与建连失败同为**启动期失败**。`ssl.enabled=false` 时其余 `ssl.*` 键**一律不读取**。`port` 不随开关自动切换（RabbitMQ 的 TLS 常规端口 `5671` 由使用者显式配置）；主机名校验不额外开启（沿用 amqp-client 默认）。
- **`unsubscribe` 只解除本地按实例身份登记**（不发取消投递指令，避免影响同 topic 其它本地监听器，§5.6 B10）；`close()` 幂等且不再重连。
- **真机验证状态**：**已真机验证**——2026-11-06 在 CloudAMQP（RabbitMQ 4.3.6）通过端到端集成用例（本模块当前唯一已真机验证的后端）。

### 4.9 `kafka`（Apache Kafka，实验性 · 随包提供，`cn.hg.aifei.mq.kafka`）

单一类：`KafkaMessageBus`（`TYPE = "kafka"`）。**配置键**以总线键名常量为准（§11.1）：必填 `bootstrap-servers`；键面共 9 个——`bootstrap-servers` / `group-id`（默认 `aifei-mq`，消费组唯一载体）/ `auto-offset-reset`（默认 `earliest`，与 RocketMQ 的 `CONSUME_FROM_FIRST_OFFSET` 取舍一致）/ `acks`（默认 `1`）/ `security-protocol` / `sasl-mechanism` / `username` / `password` / `sasl-jaas-config`；客户端标识每次构造生成为 `kafka-<UUID>`，请求超时与重连 / 重试退避走客户端默认，拉取循环阻塞上限固定 1 秒（常量 `POLL_TIMEOUT_MILLIS`），均不再作配置项。

- **建连时机**：生产者客户端在总线构造内创建但**自身懒连接** → **「启动成功」≠「broker 可达」**（与 RocketMQ 同构，§5.6 B12）；**消费者延迟到首次订阅**（`onSubscribe` 挂钩）创建并订阅，随后启动**拉取循环线程**（按 `POLL_TIMEOUT_MILLIS` 阻塞）。
- **投递 / 消费映射**：`publish` 走生产者（`acks` 生效），`messageId` 由 **broker 生成**（拼为 `<topic>-<partition>@<offset>`）；拉取循环按批读取、逐条按本地登记顺序回调（监听器异常就地隔离，A4）；位点由 `group-id` 维护、`enable.auto.commit` 走客户端默认（`true`）。
- **连接恢复无独立开关**（客户端内部退避承担，本模块不暴露退避键，也**不列** `auto-reconnect`）；`unsubscribe` 只解除本地登记（不离开消费组，§5.6 B10）。
- **运行期语义未做真机 broker 验证**（当前仅 `rabbitmq` 已真机验证，见 §4.8）。

### 4.10 `redisstream`（Redis Streams，实验性 · 随包提供，`cn.hg.aifei.mq.redisstream`）

单一类：`RedisStreamMessageBus`（`TYPE = "redisstream"`）；**Jedis 直连**——此为本模块**已声明的「Redis 出口」基线例外（见本模块 `AGENTS.md`）**（stream / consumer-group / `XREADGROUP` 语义超出 `aifei-cache` 的 Cache / Counter 抽象；实验性、未做真机验证，§9）。**配置键**以总线键名常量为准（§11.1）：必填 `host`；键面共 11 个——`host` / `port`（默认 `6379`）/ `database`（默认 `0`）/ `username` / `password` / `group`（默认 `aifei-mq`）/ `consumer-name` / `start-mode`（`new` 只读新消息、`pending` 先重读本消费者未确认消息）/ `claim-enabled`（默认 `true`）/ `claim-idle-millis`（默认 `60000`）/ `maxlen`（近似裁剪）；批量条数 100、单次阻塞读 2000 毫秒、连接与读写超时 2000 毫秒、连接池自愈恒开均退为实现常量（`READ_COUNT` / `BLOCK_MILLIS` / `TIMEOUT_MILLIS`），不再作配置项。

- **建连时机**：**Jedis 连接池**在总线构造内创建但**池懒建连**，故构造期不校验连通性（「启动成功」≠「Redis 可达」，§5.6 B12）；**消费者延迟到首次订阅**（`onSubscribe` 挂钩）——创建消费组并启动**拉取循环线程**（按 `BLOCK_MILLIS` 阻塞读，`claim-enabled` 时空闲回收）。
- **投递 / 消费映射**：`publish` 追加到流（`maxlen` 生效），`messageId` 取**流条目 ID**（`毫秒-序号`，broker 生成）；拉取按批（`READ_COUNT`）逐条按本地登记顺序回调（监听器异常就地隔离，A4）；位点 = 各消费者的 pending 列表；**流条目固定以单一字段 `payload` 承载原始字节**（常量 `PAYLOAD_FIELD` 在 `RedisStreamMessageBus`，投递与读取共用，不引入序列化层）；`unsubscribe` 只解除本地登记（不删消费者、不删流，§5.6 B10）。
- **真机验证状态**：**未做真机 broker 验证**（本模块当前仅 `rabbitmq` 已真机验证，见 §4.8）；待验证项为 `start-mode` 两种起始语义与 pending 回收（含回收后是否重复派发）。

---

## 5. 行为契约

### 5.1 投递语义

**结论**：

| 维度 | 语义 |
| --- | --- |
| 投递模型 | **同步投递**：`send` 在**调用线程内**依次同步回调订阅者，返回前回调已完成 |
| 线程模型 | 回调**在同一线程直接执行**（生产者的调用线程），本模块**不引入任何线程池 / 队列 / 背压** |
| 有序范围 | **单主题 FIFO**：同一主题内，`publish` 的完成顺序即投递顺序；**不保证跨主题顺序** |
| 多订阅者顺序 | 同一主题多个订阅者按 **`subscribe` 登记顺序**（`CopyOnWriteArrayList` 迭代顺序）依次回调 |
| 无订阅者 | **视为成功**：消息丢弃，仍返回 `SendResult`（`messageId` 已分配） |
| `messageId`（内存后端） | 进程内**全局单调递增**的长整型**十进制字符串**（`Long.toString(messageSeq.incrementAndGet())`）；唯一定义点 `MemoryMessageBus` |

**补充说明**：① **跨线程并发**——多个线程并发 `send` 同一主题时相对顺序不作保证（各自仍在自己的调用线程内同步完成），单线程连续 `send` 的次序**严格保序**；② **重入**——允许在 `onMessage` 内再次 `send`（同步、可重入），调用方自行避免无限递归。

> **分层提示**：本节为**内存后端**的行为；其中「同步投递 / 不引入线程池与背压 / 单主题 FIFO / `messageId` 十进制递增格式」等**不属跨后端共同底线**。**「无订阅者」须区分**：**`send` 仍成功返回 `SendResult`（含 `messageId`）属共同底线（§5.6 A5）**；**消息被丢弃还是留存属后端差异（§5.6 B6）**。跨后端的**共同底线**与**允许差异**清单见 §5.6（唯一分层事实来源）。

### 5.2 后端工厂表与共用总线底线（4 方法总线 + `AbstractMessageBus`）

**结论**：后端由 `internal.MqBusFactory` 的**静态工厂表**建出；一条总线只暴露**四个后端原语**，面向应用的 `MqClient` 视图由 `internal.BusClient` 薄封装，**跨后端共同底线由 `AbstractMessageBus` 以 final 方法统一实现**（单 `MqPlugin` 每个实例只建一条总线，发送与订阅共用，避免二者各建连）。

精确签名定格：

```java
// internal.MqBusFactory —— 类型到总线的唯一登记点（全静态，私有构造）
public final class MqBusFactory {
    private MqBusFactory() { }
    public static Set<String> types();                          // 7 个已知类型（不可修改集合）
    public static AbstractMessageBus create(MqConfig config);   // 按 config.type() 建总线；未命中抛 MqException
}
// internal.MessageBus —— 统一内部总线契约（4 方法）
public interface MessageBus extends AutoCloseable {
    SendResult publish(Message message);
    void subscribe(String topic, MessageListener listener);
    void unsubscribe(String topic, MessageListener listener);
    @Override void close();
}
// internal.AbstractMessageBus —— 共同底线的唯一实现（订阅登记 / 取消 / 派发 / 异常隔离 / 关闭校验与幂等）
public abstract class AbstractMessageBus implements MessageBus {
    public final boolean isClosed();
    public final void requireOpen();
    public final void subscribe(String topic, MessageListener listener);       // 本地登记 → onSubscribe
    public final void unsubscribe(String topic, MessageListener listener);     // 按实例身份移除
    public final void close();                                                // 幂等，仅首次执行清理
    public final void dispatch(String topic, Message message);
    public final void dispatch(String key, String messageTopic, byte[] payload);
    protected void onSubscribe(String topic) { }                              // 后端挂钩（默认空）
    protected abstract void closeResources();                                 // 协议资源清理
}
// internal.BusClient —— MqClient 视图唯一定义点（校验 → UTF-8 编码 → 委托总线）
public final class BusClient implements MqClient { /* 3 个 send 重载 + subscribe / unsubscribe */ }
```

**接口粒度取舍**：`MessageBus` 保留四个原语，把「共同底线」下沉到 `AbstractMessageBus` 的 final 方法——后端只写 `publish`（真正不同的原语）与建连 / 资源关闭（`closeResources`），需要向 broker 登记主题时再覆写 `onSubscribe`；订阅登记、按实例身份取消、顺序派发、异常隔离、关闭状态校验与清理因此全网只有一处实现（门禁⑦防复制，§12.1）。参数校验与文本编码不落在后端，统一在 `MqValidator` 与 `BusClient`。

**订阅与关闭的实现口径（`AbstractMessageBus`）**：

1. `subscribe`：`requireOpen` → 进入订阅串行区后再次 `requireOpen` → 本地登记监听器 → 调用 `onSubscribe(topic)`；`onSubscribe` 抛异常时**撤回本次本地登记**并把异常上抛（「订阅失败即未订阅」）。
2. `onSubscribe` 每次订阅都会调用（同一主题再次订阅亦然），故后端须自行按主题幂等去重（如以「该主题是否已向 broker 登记」的集合判断）。
3. `close`：首次调用置为已关闭并清空登记表，随后调用 `closeResources()`；重复调用幂等静默、不再清理资源。关闭后 `publish` / `subscribe` / `unsubscribe` 一律 `IllegalStateException`。

**理由**：与 `aifei-cache` 同范式——静态门面 + 显式工厂 + 有生命周期实例；本模块单 JAR 内含 7 个后端实现包，按 `mq.type` 在 `MqBusFactory` 内静态分派即可，**不再引入 `ServiceLoader`** 之类的运行时发现：它把「后端集合」变成隐式的 classpath 事实，既增加启动期反射与错误面，也让「新增后端」须同时维护一份资源文件。


### 5.3 关闭语义

| 维度 | 语义 |
| --- | --- |
| `MqPlugin.stop()` 幂等 | **是**：未启动时直接返回，不重复关闭 |
| `stop()` 关闭范围 | **全部实例**：关闭**主实例与全部命名实例**（`mq.names` 声明的每个实例各一条总线），**不是**只关主实例 |
| drain 在途消息 | **不需要**：同步投递下 `send` 返回即已投递完毕，总线上无在途消息 |
| `stop()` 后 `send` / `subscribe` / `unsubscribe` | **抛 `IllegalStateException`**（`unsubscribe` 与 `subscribe` 同属「状态非法」） |
| 监听器运行时异常 | **由总线就地隔离捕获**：不中断同主题其他订阅者、**不上抛**给生产者 |
| `MqPlugin.stop()` 与总线 `close()` 关系 | `stop()` 内**先** `MqInstanceManager.clear()`（此后 `MqKit` 取实例即失败——`use()` 与静态镜像均命中）、**再**逐个 `bus.close()`（**关闭全部实例**，各总线 `close()` 幂等）、最后清空实例清单；`started=false` |
| plugin 生命周期 | `start()`：解析配置（`mq.names`）→ **逐实例装配**（`MqBusFactory.create` → `new BusClient(bus)` → `MqInstanceManager.register(instanceName, client)`，**主实例**另经 `AopKit.addSingletonObject(MqClient.class)` 挂单例）；`stop()`：注销（`MqInstanceManager.clear()`）→ 关闭**全部**实例总线 |
| 单次启动契约 | **插件只支持单次启动，不支持 `stop()` 后原地重启**：`AopKit` 无移除已注册单例的公开通道，重启后新注册对象不会刷新业务字段中已注入的旧 `MqClient` 引用；需再现时请重启应用进程 |


**监听器异常隔离的取舍**：本模块零第三方依赖、公共面无框架类型，**不引入任何日志依赖**，故监听器抛出的 `RuntimeException` **静默丢弃**（不上抛、不打印）。这是本版已知取舍；后端实现可自行补充可观测性（属实现包自由，不进公共面）。

> **分层提示**：「`close()` 幂等」「`stop()` 后 `send` / `subscribe` / `unsubscribe` 抛 `IllegalStateException`」「监听器异常就地隔离、不中断同主题其它订阅者、不上抛」属**共同底线**（§5.6 A4 / A9）；而「异常隔离后是否可观测（静默 / 打印 / 上报）」属**允许差异**（§5.6 B8）。

### 5.4 异常分类

| 场景 | 异常 |
| --- | --- |
| **参数非法**（topic 空、payload / text / listener / message / prop / messageId 为 null；`use(instanceName)` 的实例名为空 / 含非法字符 / 为保留名 / 未注册；含 `unsubscribe` 的 topic 空 / 空白与 listener 为 null） | `IllegalArgumentException` |
| **状态非法**（`stop()` 后 `send` / `subscribe` / `unsubscribe`；`MqKit` **未启动 / 已停止**时取 `use()` / `use(name)` 或调用静态镜像） | `IllegalStateException` |
| **运行时故障 / 装配失败**（后端运行时错误；真实后端连接失败；`mq.type` 未命中工厂表） | `MqException` |

> **分层提示**：本分类属**共同底线**（§5.6 A6），任一后端一致；后端新增的**运行时故障**一律归 `MqException`，**不得新增异常类型或改变既有分类**。

### 5.5 配置域

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `mq.type` | **可选** | `memory` | **主实例**的后端类型；指向**未命中**的 `type`（不在 `MqBusFactory.types()` 内）时 `start()` **立即** `MqException`，**不留半装配状态** |
| `mq.names` | 可选 | — | 声明**命名实例**，逗号分隔；**主实例不在此声明**（主实例恒存在、无需声明）；空项 / 重名 / 保留名 / `__MAIN__` 即 `IllegalArgumentException`（校验口径见下） |
| `mq.<type>.*` | 后端自定 | — | **主实例**的后端专有配置，经 `MqConfig.get(relativeKey)` 读取；**内存后端无额外键**（**不引入** `mq.memory.*`） |
| `mq.rocketmq.*` | 见 §4.3 | — | **主实例**的 RocketMQ 后端专有键（`namesrv-addr` 必填；`producer-group` / `consumer-group` 可选） |
| `mq.rabbitmq.*` | 见 §4.8 | — | **`rabbitmq`（稳定）的键域**：必填 `host`；其余键见 §4.8 与源码常量（§11.1） |
| `mq.mqtt.*` / `mq.mqtt5.*` / `mq.kafka.*` / `mq.redisstream.*` | 见 §4.6 / §4.7 / §4.9 / §4.10 | — | **实验性后端的键域**（已实现、随包提供）：必填键分别为 `broker-url` ×2 / `bootstrap-servers` / `host`；其余键见各节差异要点与源码常量（§11.1）。**MQTT 两域互不相通**，且**无** `mq.mqtt.version` 键 |
| `mq.<name>.type` | 可选 | `memory` | **命名实例** `name` 的后端类型（命名实例的实例前缀为 `mq.<name>`，故其类型键为 `mq.<name>.type`） |
| `mq.<name>.<type>.*` | 后端自定 | — | **命名实例** `name` 的后端专有配置（如 `mq.orders.rocketmq.namesrv-addr`），同样经 `MqConfig.get(relativeKey)` 读取 |

**配置键面纪律**：

- **判据**：每个公开配置键必须对应一个**可观察行为**；**纯客户端调优参数**（连接超时、心跳、自动重连、重连退避、请求超时、批量条数、阻塞读取上限、客户端标识）**不作配置键**——退回客户端默认或实现常量（见 §4.x 各后端）；「死键」指**配置了完全无效的键**，必须删除。**键面总计 58 个**：模块级 2 个（`mq.type` / `mq.names`）+ 各后端 56 个（`rocketmq` 3 / `rabbitmq` 18（含 8 个 `ssl.*`）/ `mqtt` 7 / `mqtt5` 8 / `kafka` 9 / `redisstream` 11；`memory` 0）。**已裁的 22 个透传键不再被读取，旧配置里保留这些键会被静默忽略**（不报错、不生效）：`rabbitmq` 4 个（`connection-timeout-millis` / `auto-reconnect` / `network-recovery-interval-millis` / `topology-recovery`）、`mqtt` 4 个（`keep-alive-seconds` / `connection-timeout-seconds` / `auto-reconnect` / `reconnect-delay-max-millis`）、`mqtt5` 5 个（`keep-alive-seconds` / `connection-timeout-seconds` / `auto-reconnect` / `reconnect-delay-millis` / `reconnect-delay-max-millis`）、`kafka` 5 个（`client-id` / `request-timeout-ms` / `reconnect-backoff-ms` / `retry-backoff-ms` / `poll-timeout-ms`）、`redisstream` 4 个（`count` / `block-ms` / `timeout-millis` / `auto-reconnect`）。
- **稳定后端（`memory` / `rocketmq` / `rabbitmq`）**：`memory` 无后端键；`rocketmq` 的 `namesrv-addr` / `producer-group` / `consumer-group` 均改变可观测行为，全部保留；`rabbitmq` 保留 10 个普通键 + 8 个 `ssl.*` 键（§4.8）；凭据类键同属保留项。
- **实验性后端（`mqtt` / `mqtt5` / `kafka` / `redisstream`）**：键域**冻结**（`mqtt` 7 / `mqtt5` 8 / `kafka` 9 / `redisstream` 11）；纯调优键已删且不再回归。
- **键只增不破坏**：未来按需加回键零兼容负担；先删后加优于先加后删。

**键归属与实例前缀**（对齐 `aifei-cache` 的 `cache.names` 做法）：

- **主实例**：配置走**根级** `mq.*`——类型键 `mq.type`、后端专有键 `mq.<type>.*`。
- **命名实例**：配置走 `mq.<name>.*`——其**实例前缀**为 `mq.<name>`，故类型键为 `mq.<name>.type`、后端专有键为 `mq.<name>.<type>.*`。
- **主实例名**：`MqConfig.MAIN_INSTANCE_NAME = "__MAIN__"`（**沿用 `aifei-cache` 的 `Config.MAIN_INSTANCE_NAME` 实际取值**）；`use()` 取主实例、`use(name)` 取命名实例，**取到的是与 `@Inject` 注入的同一对象**（`@Inject` 只对应主实例）。
- **命名实例下的前缀一致性**：任一后端的专有键在命名实例下的前缀恒为 **`mq.<name>.<type>.*`**（如 `mq.orders.rabbitmq.prefetch`、`mq.pay.kafka.group-id`、`mq.order.mqtt.client-id`），由 `MqConfig.get(relativeKey)` **统一拼装**；实现类只持有「相对键名」，**不得**感知实例名、**不得**手写 `"mq.<type>."` 前缀（§11.1）。

**`mq.names` 校验口径**（逐项去空白后校验；任一不过即 `IllegalArgumentException`，由 `MqConfig.parseInstanceNames` 唯一实现，与 `aifei-cache` 的 `Config.parseInstanceNames` 同构）：

| 校验 | 规则 |
| --- | --- |
| 空项 | 逗号分隔后出现空白项（如 `a,,b`、尾随逗号）→ 失败 |
| 非法字符 | 实例名含 `.` / `=` / `:` 或空白字符 → 失败 |
| 保留名 | 实例名为**根级配置键名**（`type` / `names`）→ 失败 |
| 主实例名 | 实例名为 `__MAIN__` → 失败（属保留名，不可作为命名实例声明） |
| 重名 | 同一 `mq.names` 内重复出现 → 失败 |

配置解析**全部在 `MqPlugin.start()` 内**完成；构造函数只持 `Prop` 引用，不解析、不校验。使用 RocketMQ 后端时**必须显式**配 `mq.type = rocketmq`（缺省仍是 `memory`；命名实例同理，需**显式**配 `mq.<name>.type`）。

> **注意**：此处「解析」仅指**配置**层面（键存在性与取值合法性），**不含**对外部**连通性**的校验；真实后端是否在启动期校验后端可达性**随后端而定**（RocketMQ **不**校验，见 §4.3 与 §5.6 B12 / (C) B12）。

### 5.6 跨后端契约：共同底线与允许差异（**分层表述**）

> 本模块以**内置后端工厂表（`MqBusFactory`）**支持多后端：**已实现** = 内存后端 `memory`、`rocketmq`、`rabbitmq` 与 `mqtt`（MQTT v3.1.1）/ `mqtt5`（MQTT v5.0）/ `kafka` / `redisstream`（§4.6–§4.10）；新增后端在本 JAR 内追加实现包并在 `MqBusFactory` 登记。不同后端的**公共类型与公共行为并非逐一等同**——一部分属**所有后端必须一致**的**共同底线**（(A) 表），另一部分**允许随后端实现而变**（(B) 表为通用差异维度，(C) 表为 `rocketmq` 逐项落点）。本节是这一分层判定的**唯一事实来源**；**新增后端时，凡与共同底线之外的行为不同，必须在 (B) 逐项列明，并按 (C) 的样式补出该后端的实际落点**，不得只在实现包内默默不同。本节条款的**准入判据**（哪些概念有资格进入 (A) 与公共方法签名）见 §5.7。

#### （A）所有后端共同底线（任一后端都必须遵守）

| # | 类型 / 行为 | 底线条款 |
| --- | --- | --- |
| A1 | `Message` | **不可变值对象**；**唯一工厂** `Message.of(String topic, byte[] payload)`（私有构造，不额外提供 String 工厂或解码访问器）；`payload` **入参出参双向防御性拷贝**（`of` 时 clone、`payload()` 返回 clone）；`equals` / `hashCode` 按 `topic` + `payload` 字节内容判定（**值语义**）。 |
| A2 | `MqClient` 的发送端 | **恰好 3 个 `send` 重载**（`Message` / `byte[]` / `String`），不多不少；`send(String topic, String text)` **以 UTF-8 编码**为 payload（编码唯一定义点 `internal.BusClient`）。 |
| A3 | `MqClient` 的订阅端（登记与取消） | `subscribe(String, MessageListener)`：**登记语义**——把监听器登记到该**主题标识**，此后**匹配该标识**的消息回调该监听器（**「主题标识」读作「精确主题名」或「过滤器」，精确匹配是通配匹配的特例**，`memory` / `rocketmq` 行为不变，逐后端匹配语义见 B14）。`unsubscribe(String, MessageListener)`：**取消语义**——从该**主题标识**的登记列表中移除**该监听器实例**（**按实例身份**判定，不用 `equals`）；**重复取消 / 取消未登记的订阅**均为**幂等静默 no-op**；`close()` / `stop()` 后调用抛 `IllegalStateException`；参数非法抛 `IllegalArgumentException`（校验唯一定义点 `internal.MqValidator`）。二者均返回 `void`。**共同底线只保证「取消后本进程不再向该 listener 派发匹配该标识的消息」**（取消的后端差异见 B10）。 |
| A4 | `MessageListener` | **函数式单方法** `onMessage(Message)`（`@FunctionalInterface`）；**监听器异常隔离**——监听器抛出的 `RuntimeException` **不中断同主题其它订阅者**、**不上抛给生产者**。 |
| A5 | `SendResult` | 字段**仅** `topic` + `messageId`，**无 success 布尔**；**失败一律抛异常**（不返回「失败结果」）；唯一工厂 `SendResult.of`。 |
| A6 | `MqException` | **唯一未受检异常**（`extends RuntimeException`，层次不细分）。**异常分类**：参数非法 → `IllegalArgumentException`；状态非法 → `IllegalStateException`；运行时故障 → `MqException`。 |
| A7 | `MqKit` | **未启动 / 已停止**时 `use()`、`use(name)` 与全部静态镜像（`send`×3、`subscribe`、`unsubscribe`）→ **`IllegalStateException`**；`use(name)` 的实例名为空 / 含非法字符 / 为保留名 / **未注册** → **`IllegalArgumentException`**（**先判状态、后判参数**）。全部静态镜像**只做转发**——**不重复校验、不转换异常**。 |
| A8 | 参数校验 | **唯一定义点** `internal.MqValidator`；任一后端与门面**不得复制校验规则**（topic / payload / text / message / messageId / listener）。 |
| A9 | 生命周期 | 总线 `close()` 与插件 `stop()` **幂等**；**`stop()` 后 `send` / `subscribe` / `unsubscribe` → `IllegalStateException`**。 |
| A10 | 配置契约 | 键名口径一致（`mq.type` + `mq.<type>.*`）；配置解析**一律在 `MqPlugin.start()` 内**完成，构造只持 `Prop`；**每实例一条总线**，配置取值在建总线时现读现用。 |

#### （B）允许后端差异（须在本节列明）

> 下列各项**不属共同底线**：不同后端**允许给出不同行为**，**调用方不得假设这些维度跨后端一致**。**每一新增后端都必须把本后端在这些维度上的实际落点补充进下表**（「真实后端可以是什么样」一列按实际填写或确认适用）。

| # | 维度 | 内存后端（`memory`） | 真实后端可以是什么样 |
| --- | --- | --- | --- |
| B1 | **投递模型** | **同步投递**：`send` 在调用线程内依次同步回调订阅者，返回前回调已完成（§5.1）。 | **异步生产 + 拉取消费**：`send` 只完成「已提交到 broker」，**返回 `SendResult` ≠ 已被消费**。 |
| B2 | **线程模型** | **不引入任何线程池 / 队列 / 背压**；回调在生产者的调用线程内直接执行。 | 后端**自建**拉取线程池（长轮询 / 拉取循环），消费回调发生在**后端自有线程**。 |
| B3 | **有序性** | **单主题 FIFO**（同一主题内 `publish` 完成顺序即投递顺序）；不保证跨主题顺序。 | 按**队列 / 分区**保序；**不保证全局 FIFO**（跨分区 / 跨队列可能乱序）。 |
| B4 | **投递保证与重复** | **精确一次派发**（进程内同步派发，不重复）。 | **at-least-once**：故障 / 重试 / 位点回退下**可能重复消费**，消费端需幂等。 |
| B5 | **持久化** | **不持久**：总线在内存中，进程退出即丢失。 | **broker 持久化**：消息落盘，重启后仍可消费。 |
| B6 | **无订阅者语义** | **视为发送成功**：消息丢弃，仍返回 `SendResult`（`messageId` 已分配）（§5.1）。 | broker **独立存储**：无在线消费者时消息留存，**待消费者上线后消费**。 |
| B7 | **`messageId` 生成口径（本地生成 vs broker 生成）** | 进程内**全局单调递增**的长整型**十进制字符串**（§5.1，唯一定义点 `MemoryMessageBus`）。 | **由实现（后端或适配器）生成且恒非空**。两类口径：① **broker 生成**——取 broker 返回的标识 / 位点（RocketMQ `msgId`；Kafka「分区 + 位点」；Redis Streams 流条目 ID；RabbitMQ 开启发布确认时的确认序号）；② **适配器本地生成**——broker 不回标识时（MQTT v3/v5；RabbitMQ 未开确认）由本模块生成，**格式见下方「本地 `messageId` 格式」**。逐后端落点见 (C) 各表 B7 行。 |
| B8 | **可观测性** | 监听器异常**静默丢弃**（零日志依赖、公共面无框架类型，§5.3）。 | 后端可**打印 / 上报**监听器异常（属实现包自由，**不进公共面**）。 |
| B9 | **消费位点 / 消费组** | **无此概念**（进程内发布-订阅，无位点、无消费组）。 | 真实后端**特有**：消费位点（offset）与消费组（consumer group）由后端定义与维护。 |
| B10 | **取消订阅语义** | **精确移除**：`unsubscribe` 按**实例身份**从该主题登记列表中立即移除，此后本进程不再向其派发该主题消息（与 A3 一致）。 | 在**拉取 / 消费组**模型下，「按 listener 取消」属**尽力语义**：仅解除本进程对该 listener 的本地绑定 / 本地派发，**不保证** broker 侧订阅、消费组关系或已拉取批次立即撤销；「已取消」与「不再消费」之间**无强保证**（重试 / 位点回退下仍可能到达）。 |
| B11 | **消息大小上限** | **无显式上限**（仅受 JVM 内存约束）。 | 受 broker **单条消息大小上限**约束（RocketMQ 默认 4MB），超限即发送失败（`MqException`）；公共 API 不声明大小上限，调用方按后端实际能力自控。 |
| B12 | **启动期连通性校验** | **不涉及**：无任何外部中间件依赖，启动即就绪，不存在「连不上」问题。 | **随后端而定，未必在启动期校验**：客户端可能**懒连接**——如 RocketMQ 的 `producer.start()` **不校验 nameserver 连通性**，故**「启动成功」不等于「后端可达」**，故障可能**延迟到首次使用**（发送 / 拉取）才以运行时故障暴露。本维度**与共同底线（A）无关**：A 部分**不涉及任何外部连通性**，A10 的「配置解析在 `MqPlugin.start()` 内、配置错误即启动失败、不留半装配」**不受本维度影响**。 |
| B13 | **连接恢复 / 自动重连** | **不涉及**：无外部连接，不存在断线。 | **以「各客户端原生自愈机制 + 实现常量」表达**：本模块**不自建**重连循环、**不扩张公共面**、**不新增配置键**。各后端以客户端原生恢复机制承担——MQTT v3 客户端自动重连（退避上限 30 秒常量）、v5 客户端自动重连（退避 1 秒起 / 上限 30 秒常量）；RabbitMQ 自动恢复 + 拓扑恢复（网络恢复间隔 5 秒常量）；Kafka 连接层自动重连与请求重试退避（客户端默认）；Redis Streams 连接池借出时校验并重建失效连接。**「关闭后不再重连」属共同底线**（A9：`close()` 幂等、停止后调用抛 `IllegalStateException`）——各后端一致。逐后端实际落点见 (C) 各表 B13 行。 |
| B14 | **topic 匹配语义（精确名 vs 通配过滤器）** | **精确主题名**：`publish` 与 `subscribe` 均按精确名配对。 | **随后端而定**：`topic` 读作「**主题标识**」——**精确匹配是通配匹配的特例**；A3 与 §3.2 的措辞已按此放宽，而 **`MqClient.subscribe` 签名不变**。哪些后端支持 `+` / `#` 一类通配，见 (C) 各表 B14 行。 |
| B15 | **逐条消息属性（QoS / retain 等）** | **无逐条属性**：消息只有 `topic` + `payload`。 | **只落配置域，不进公共面**：MQTT 的 QoS / retain 由 `mq.mqtt.qos` / `mq.mqtt.retain`（v5 同构，落 `mq.mqtt5.*`）表达；Kafka 的 `acks`、RabbitMQ 的 `durable` / 发布确认、Redis Streams 的 `maxlen` 同属**配置域**。**任一后端均不得**为此新增 `send` 重载（`MqClient` 的 `send` 维持恰好 3 个，A2）。 |
| B16 | **凭据 / 认证** | **不涉及**：无连接、无认证。 | **只落配置域**：`mq.<type>.username` / `password`（Kafka 另含 `security-protocol` / `sasl-mechanism` / `sasl-jaas-config`；RabbitMQ 另含 `virtual-host`；Redis Streams 另含 `database`）。**凭据不进公共 API**，也不出现在 `Message` / `SendResult` 中；**异常消息只出现键名、绝不出现取值**（§11.2 硬纪律）。逐后端键名见 §4.6–§4.10 与各总线常量（§11.1）。 |

**`messageId` 使用语义（公共面承诺边界）**：

- `messageId` **仅供诊断与排障**（日志、问题定位）；
- **唯一性范围仅本进程**——即使是 broker 生成的标识，也不承诺跨后端口径一致、不承诺跨进程唯一、不承诺可在 broker 侧查询；
- **禁止**用作业务幂等键、跨进程对账凭据；
- `SendResult` 保留（承载「无订阅者时 `send` 仍成功返回结果」的语义），**不改 `send` 返回类型**。

**本地 `messageId` 格式（broker 不回标识时的统一口径）**：

```
<type>:<token>:<seq>
```

- `<type>`：后端标识字面量（如 `mqtt` / `mqtt5` / `rabbitmq`），取自各后端总线的 `TYPE`（`XxxMessageBus.TYPE`）；
- `<token>`：该后端的**本地实例标识**，**恒非空**——MQTT 取生效的 `client-id`（未配置时为客户端自动生成的标识），RabbitMQ 取 `host:port`（或实现生成的等价非空标识）；
- `<seq>`：该总线内 `AtomicLong` **从 1 起单调递增**的十进制字符串；
- 示例：`mqtt:app-orders:17`、`rabbitmq:127.0.0.1:5672:2048`。

约定与边界：

1. **恒非空**：三段皆非空，故恒满足 A5 与 §3.4 的 `requireMessageId` 校验；
2. **唯一性范围**：**本进程内**、跨实例（含 `<type>` 与 `<token>`）**唯一**；**跨进程不承诺**（除非 `client-id` 等标识全局唯一）；
3. **与 broker 的关系**：**不是** broker 的标识——MQTT 的 QoS packet identifier 仅在该连接内有效（随重传复用），**不得**用作 `messageId`；
4. **唯一定义点**：**文档级**唯一事实来源 = 本段（并入 (B) B7 口径）；**实现级**生成点**每个后端各一处**——`mqtt.MqttMessageBus` / `mqtt5.Mqtt5MessageBus` / `rabbitmq.RabbitMqMessageBus`（§11.1）；**不得**在视图类（`internal.BusClient`）中重复生成。

#### （C）`rocketmq` 后端的差异落点

> 下表把 (B) 各维度在 **RocketMQ 后端**的**实际行为**逐项落实。后续再增真实后端时，应照此样式另起一表（或将 (B) 第三列改为「后端实际」列），**不得**只在本表内默默扩展含义。

| # | 维度 | RocketMQ 后端（`rocketmq`）的实际落点 |
| --- | --- | --- |
| B1 | 投递模型 | **异步生产 + 拉取消费**：`send` 同步调用 `DefaultMQProducer.send`，返回 broker 的发送结果；**返回 `SendResult` ≠ 已被消费**。 |
| B2 | 线程模型 | 消费回调发生在 **RocketMQ 自有消费线程池**（`DefaultMQPushConsumer` 的 ConsumeMessage 线程），**非**生产者调用线程；本版**不暴露**线程池配置键（遵循后端默认）。 |
| B3 | 有序性 | 按**队列**保序；topic 默认多队列，故**不保证全局 FIFO**。 |
| B4 | 投递保证与重复 | **at-least-once**：监听器抛异常 / 进程异常时消费重试，**可能重复消费**，监听器须幂等（本版未开启事务消息 / 幂等去重）。 |
| B5 | 持久化 | **broker 持久化**（刷盘策略由 broker 配置决定，本模块不设置）。 |
| B6 | 无订阅者语义 | broker **独立存储**：无在线消费者时消息留存，待消费者上线后消费；依赖 broker 的 topic 自动创建（关闭自动创建时须预建 topic）。 |
| B7 | `messageId` 生成 | 取 broker 返回的 `SendResult.getMsgId()`（**全局唯一**标识，**非**十进制递增）。 |
| B8 | 可观测性 | 监听器异常**静默丢弃**（本版不调用任何日志 API）；实现包内后续可自行补充（不进公共面）。 |
| B9 | 消费位点 / 消费组 | 位点由 broker 维护；消费组经 `mq.rocketmq.consumer-group` 配置（默认 `DEFAULT_CONSUMER`）；**同一消费组的多个实例须有相同订阅集合**，否则 rebalance 异常。 |
| B10 | 取消订阅语义 | **尽力语义**：`unsubscribe` 仅从**本进程**登记表按实例身份移除该 listener（此后本进程不再向其派发）；**不调用** broker 侧 `consumer.unsubscribe`（避免影响同 topic 其它本地监听器与消费组一致性），故 broker 侧订阅关系、已拉取批次不撤销。 |
| B11 | 消息大小上限 | 受 broker 单条消息上限约束（RocketMQ 默认 4MB），超限抛 `MqException`；topic 自动创建关闭时须预建 topic。 |
| B12 | 启动期连通性校验 | **不校验**：`DefaultMQProducer#start()` **不校验 nameserver 连通性**（懒连接），nameserver 不可达时 `MqPlugin.start()` **仍成功**；故障**延迟到首次 `send`（或消费拉取）**才以 `MqException` 暴露。故 **「启动成功」≠「nameserver 可达」**；运维上须在实际收发时探活，**不能**以启动结果判定后端可用。（配置错误仍在启动期立即失败，见 (A) A10 与 §5.5。） |

> **测试落点**：共同底线由契约测试基类 `MessageBusContractTest` 断言（各后端继承运行）；(B) / (C) 各项差异**不得**写入契约基类，须放各后端子类的测试（见 `docs/testing.md`）。其中两处**测试口径**尤须注意：**B4（投递保证与重复）**——基类只断言「**至少收到且内容正确**」，**不得**断言「**恰好一次**」（真实后端 at-least-once、可能重复消费；「恰好一次」属内存后端特性，落 `MemoryMessageBusContractTest`；**B6（无订阅者语义）**——基类只断言 (A) A5 的「**无订阅者时 `send` 仍成功返回 `SendResult`（含 `messageId`）**」，**不**断言「消息丢弃 / 留存」（后者是本 (B) B6 差异）。

#### （C2）其余 5 个后端的差异落点

> 下表把 (B) **B1–B16** 各维度在 5 个新后端上的**实际落点**逐项落实。**共同底线 (A) 对全部后端一致**；下表只列**差异**。
>
> 下列 5 张表的条目均已实现；其中**仅 `rabbitmq` 已真机验证**（2026-11-06，CloudAMQP，RabbitMQ 4.3.6），`mqtt` / `mqtt5` / `kafka` / `redisstream` 的运行期语义**未做真机 broker 验证**（`rocketmq` 的验证状态见 §4.3）。

##### `mqtt`（MQTT v3.1.1）

| # | 维度 | `mqtt` 后端的实际落点 |
| --- | --- | --- |
| B1 | 投递模型 | **异步**：`send` 只表示「已交给客户端发布」，**返回 `SendResult` ≠ 已被消费**。 |
| B2 | 线程模型 | 消费回调发生在**客户端网络 / 回调线程**（**非**生产者调用线程）；本模块不自建线程池。 |
| B3 | 有序性 | 单 topic 内按 broker 投递顺序回调；**跨 topic 不保证**；QoS 0 无重传补序保证。 |
| B4 | 投递保证与重复 | **随 `qos` 而变**：QoS 0 = 至多一次（可能丢）；QoS 1 = **至少一次**（可能重复）；QoS 2 = 协议层恰好一次（实现程度依 broker）。**默认 `qos=0`**；监听器异常被就地隔离后**不**触发协议层重投（§5.6 A4）。 |
| B5 | 持久化 | **随后端而定**：retain 消息与 `clean-session=false` 的离线会话由 broker 保留；普通消息**不承诺**持久。 |
| B6 | 无订阅者语义 | broker 侧处理：**retain 消息留存**（新订阅者可见），非 retain 且无人订阅时**丢弃**；`send` 仍成功（A5）。 |
| B7 | `messageId` 生成 | **适配器本地生成**（broker 不提供消息标识）——`mqtt:<client-id>:<seq>`（§5.6 (B) 本地格式）；**禁用** QoS packet identifier 充当 `messageId`。 |
| B8 | 可观测性 | 监听器异常**静默丢弃**；连接异常不回调给调用方（仅在 `send` 当下失败时以 `MqException` 抛出）。 |
| B9 | 消费位点 / 消费组 | **v3 无位点、无消费组**；会话保留（`clean-session=false`）由 broker 承担；共享订阅（若 broker 支持）须由**调用方在 topic 内**表达，非本模块键。 |
| B10 | 取消订阅语义 | **尽力语义**：本进程不再向该 listener 派发（A3）；**不**向 broker 发送取消订阅（同 topic 其它本地 listener 的 filter 保持有效）。 |
| B11 | 消息大小上限 | 受 **broker / 协议**限制（实现不设本地上限）；超限即 `MqException`。 |
| B12 | 启动期连通性校验 | **校验且 fail-fast**：构造内即建连，broker 不可达 → `MqException` → `MqPlugin.start()` 失败并回滚（§4.4）——**与 RocketMQ 的懒连接相反**。 |
| B13 | 连接恢复 / 自动重连 | 客户端**原生自动重连**恒开（退避上限 30 秒，均为实现常量、无配置键）；**`close()` 后不再重连**（A9）。 |
| B14 | topic 匹配语义 | **过滤器**：`subscribe` 支持 `+`（单层）/ `#`（多层）**通配匹配**，精确名是其特例；`send` 的 topic 为**精确主题名**。 |
| B15 | 逐条消息属性 | **仅配置域**：`qos` / `retain`（`mq.mqtt.qos` / `mq.mqtt.retain`）；**不进** `send` 签名（公共面准入判据见 §5.7）。 |
| B16 | 凭据 / 认证 | **仅配置域**：`username` / `password`；异常消息**只出现键名**（§11.2）。 |

##### `mqtt5`（MQTT v5.0）

| # | 维度 | `mqtt5` 后端的实际落点 |
| --- | --- | --- |
| B1–B3 | 投递模型 / 线程模型 / 有序性 | **同 `mqtt`**（异步、回调在客户端线程、单 topic 内按投递顺序）。 |
| B4 | 投递保证与重复 | **同 `mqtt`**（随 `qos` 而变；默认 `qos=0`）。 |
| B5 | 持久化 | **v5 会话**：`clean-start=false` + `session-expiry-interval-seconds` 控制 broker 端会话与离线消息保留时长；普通消息仍**不承诺**持久。 |
| B6 | 无订阅者语义 | 同 `mqtt`（retain 留存 / 非 retain 丢弃）。 |
| B7 | `messageId` 生成 | **适配器本地生成**——`mqtt5:<client-id>:<seq>`（§5.6 (B) 本地格式）。 |
| B8 | 可观测性 | 同 `mqtt`（静默丢弃）。 |
| B9 | 消费位点 / 消费组 | **无「消费组」配置键**；v5 的**共享订阅** `$share/<group>/<topic>` 由**调用方在 topic 内**表达。 |
| B10 | 取消订阅语义 | 同 `mqtt`（本地尽力语义）。 |
| B11 | 消息大小上限 | 同 `mqtt`（受 broker / 协议限制）。 |
| B12 | 启动期连通性校验 | **同 `mqtt`：构造内建连、fail-fast**。 |
| B13 | 连接恢复 / 自动重连 | **与 `mqtt` 同构、退避有区间**：v5 客户端提供自动重连退避 **min/max** API，本模块以常量设起始 1 秒 / 上限 30 秒（自动重连恒开、无配置键）；**`close()` 后不再重连**（A9）。 |
| B14 | topic 匹配语义 | **过滤器**（同 `mqtt`；另可表达 `$share/...` 共享订阅）。 |
| B15 | 逐条消息属性 | **仅配置域**：`qos` / `retain`（`mq.mqtt5.qos` / `mq.mqtt5.retain`）。 |
| B16 | 凭据 / 认证 | **仅配置域**：`username` / `password`。 |

##### `rabbitmq`

| # | 维度 | `rabbitmq` 后端的实际落点 |
| --- | --- | --- |
| B1 | 投递模型 | **异步**：`basicPublish` 提交到 broker（未开 `publisher-confirms` 时**不等待** broker 回应）；返回 `SendResult` ≠ 已被消费。 |
| B2 | 线程模型 | 消费回调在**客户端投递线程**内（非生产者调用线程）。 |
| B3 | 有序性 | **单队列内**按 FIFO 派发（同一消费者串行）；**跨队列无顺序保证**；重投可能造成乱序。 |
| B4 | 投递保证与重复 | **at-least-once**：消费侧未确认即崩溃 / 断开时 broker **重投**，**可能重复**；监听器异常被就地隔离后本版**不主动重投**，但重连 / 恢复仍可能带来重复。 |
| B5 | 持久化 | **broker 持久化**：队列按 `durable` 声明；消息是否持久属 broker / 实现固定口径（本模块不暴露逐条属性，B15）。 |
| B6 | 无订阅者语义 | **留存**：无消费者时消息留在队列，待消费者上线后消费。 |
| B7 | `messageId` 生成 | **适配器本地生成**（未开 `publisher-confirms`）——`rabbitmq:<host:port>:<seq>`；**开启发布确认**时可取确认序号（仍属实现细节，不改外部契约）。 |
| B8 | 可观测性 | 监听器异常**静默丢弃**。 |
| B9 | 消费位点 / 消费组 | **无 offset 概念**；「**组 = 队列**」——同一队列多消费者**天然竞争消费**；「多组」以**命名实例**表达。`prefetch` 控制预取。 |
| B10 | 取消订阅语义 | **尽力语义**：只解除本地按实例身份的登记，**不**发取消投递指令（不影响同 topic 其它本地 listener）。 |
| B11 | 消息大小上限 | 受 broker 最大消息体 / 帧大小限制；超限即 `MqException`。 |
| B12 | 启动期连通性校验 | **校验且 fail-fast**：构造内建连（`Connection` + 发布 `Channel`），broker 不可达 → `MqException` → 启动失败并回滚。 |
| B13 | 连接恢复 / 自动重连 | 客户端**原生自动恢复**恒开（网络恢复间隔 5 秒、恢复后重建队列 / 绑定，均为实现常量、无配置键）；`close()` 后不再重连。 |
| B14 | topic 匹配语义 | **精确**：`topic` = **队列名**（routing key 精确匹配，走默认交换机）；配置 `exchange` + `exchange-type=topic` 时，**通配匹配由 broker 侧「绑定」承担**，本模块的 `topic` 仍是精确 routing key。 |
| B15 | 逐条消息属性 | **仅配置域**：`durable` / `publisher-confirms`（不暴露逐条属性，`send` 签名不变）。 |
| B16 | 凭据 / 认证 | **仅配置域**：`username` / `password` / `virtual-host`。 |

##### `kafka`

| # | 维度 | `kafka` 后端的实际落点 |
| --- | --- | --- |
| B1 | 投递模型 | **异步生产 + 拉取消费**：`send` 返回「broker 已接收」（受 `acks` 影响），≠ 已被消费。 |
| B2 | 线程模型 | 消费在**实现启动的拉取循环线程**内（单次阻塞上限 1 秒常量），非生产者调用线程。 |
| B3 | 有序性 | **分区内保序**；topic 默认为多分区，故**不保证全局 FIFO**。 |
| B4 | 投递保证与重复 | **at-least-once**（本版**不启用**事务 / 幂等生产者）→ 重试 / 位点回退下**可能重复消费**，监听器须幂等。 |
| B5 | 持久化 | **broker 持久化**（副本与保留 / 压缩策略由 broker 决定）。 |
| B6 | 无订阅者语义 | **留存**：消息按 topic 保留策略留存，新消费组按 `auto-offset-reset` 起始消费。 |
| B7 | `messageId` 生成 | **broker 生成**：取发送返回的**分区 + 位点**元数据拼装（字符串形式属实现细节）。 |
| B8 | 可观测性 | 监听器异常**静默丢弃**。 |
| B9 | 消费位点 / 消费组 | **位点由 `group-id` 维护**；同组多实例**竞争消费**（rebalance 由客户端承担，约束同 RocketMQ §5.6 (C) B9）；`auto-offset-reset` 默认 `earliest`。 |
| B10 | 取消订阅语义 | **尽力语义**：只解除本地登记，**不**离开消费组、**不**撤销 broker 侧订阅。 |
| B11 | 消息大小上限 | 受客户端 / broker 请求大小上限约束（实现不设本地上限）；超限即 `MqException`。 |
| B12 | 启动期连通性校验 | **不校验**（客户端懒连接）：生产者构造不探测 broker，`MqPlugin.start()` **仍成功**；故障延迟到首次 `send` / 拉取才以 `MqException` 暴露——**与 RocketMQ 同构**（「启动成功」≠「broker 可达」）。 |
| B13 | 连接恢复 / 自动重连 | 客户端**无独立自动重连开关**：连接恢复由客户端**内部退避**承担（取客户端默认，本模块不暴露退避键、也**无** `auto-reconnect` 键，§4.9 键表不列）；`close()` 后不再重连。 |
| B14 | topic 匹配语义 | **精确**：`topic` = Kafka topic 名（精确名）。 |
| B15 | 逐条消息属性 | **仅配置域**：`acks`（不暴露逐条属性）。 |
| B16 | 凭据 / 认证 | **仅配置域**：`security-protocol` / `sasl-mechanism` / `username` / `password` / `sasl-jaas-config`。 |

##### `redisstream`

| # | 维度 | `redisstream` 后端的实际落点 |
| --- | --- | --- |
| B1 | 投递模型 | **异步**：追加返回条目 ID，表示「已写入流」，≠ 已被消费。 |
| B2 | 线程模型 | 消费在**实现启动的拉取循环线程**内（单次阻塞上限 2 秒常量），非生产者调用线程。 |
| B3 | 有序性 | **流内按条目 ID（追加序）保序**；多消费者并行时**跨消费者无顺序保证**。 |
| B4 | 投递保证与重复 | **at-least-once**：未确认（pending）消息可重读 / 被回收 → **可能重复**；`start-mode=pending` 与 `claim-enabled` 会**扩大**重复面，监听器须幂等。 |
| B5 | 持久化 | **Redis 持久化**（RDB / AOF 策略由部署决定）；`maxlen` 裁剪会**丢弃**旧条目。 |
| B6 | 无订阅者语义 | **留存**：消息留在流中（受 `maxlen` 约束），消费者上线后按 `start-mode` 消费。 |
| B7 | `messageId` 生成 | **broker 生成**：取追加返回的**流条目 ID**（形如 `毫秒-序号`）。 |
| B8 | 可观测性 | 监听器异常**静默丢弃**。 |
| B9 | 消费位点 / 消费组 | **消费组 `group` + 消费者名 `consumer-name`**；位点 = 各消费者的 **pending 列表**；起始与回收见 `start-mode` / `claim-enabled` / `claim-idle-millis`。 |
| B10 | 取消订阅语义 | **尽力语义**：只解除本地登记，**不**删除消费者、**不**删除流 / 消费组。 |
| B11 | 消息大小上限 | 受 Redis 单值 / 协议限制（实现不设本地上限）；超限即 `MqException`。 |
| B12 | 启动期连通性校验 | **不校验**（连接池懒建连）：`MqPlugin.start()` 仍成功；故障延迟到首次收发才以 `MqException` 暴露。 |
| B13 | 连接恢复 / 自动重连 | **连接池原生自愈**（借出时校验失效连接并重建，恒开、无配置键）；本模块**不自建**重连循环；`close()` 后不再重连。 |
| B14 | topic 匹配语义 | **精确**：`topic` = **流键（stream key）**。 |
| B15 | 逐条消息属性 | **仅配置域**：`maxlen`（近似裁剪）。 |
| B16 | 凭据 / 认证 | **仅配置域**：`username` / `password` / `database`。 |

> **待验证项（诚实标注）**：① MQTT v3/v5 的**启动期 fail-fast 建连**、`clean-session` / `clean-start` + 会话过期、通配过滤器的实际匹配面；② Kafka 的 `auto-offset-reset=earliest` 实际起点与 rebalance 行为；③ Redis Streams 的 `start-mode` 两种起始与 **pending 回收是否重复派发**；④ RocketMQ 的消费位点与消费组 rebalance 行为。以上**均未做真机 broker 验证**（本模块当前**仅 `rabbitmq` 已真机验证**：2026-11-06，CloudAMQP，RabbitMQ 4.3.6），须在具备环境后执行各后端集成测试并回填本表；**RabbitMQ 的拓扑恢复**与「组 = 队列」的竞争消费仍属后端差异行为、不写契约断言。

### 5.7 公共面准入判据（(A) 与公共方法签名的门槛）

**准入判据**：公共 API 的**每个参数**、共同底线 (A) 的**每条条款**，都必须能被**每一个后端有意义地实现**；只能被部分后端实现的概念（消费组、分区、QoS、保留消息等**后端特有概念**）**不得**进入 (A)，也**不得**进入公共方法签名——只能落在 **(B) 允许差异**、**(C) 后端落点**或**配置域**（`mq.<type>.*`）。该判据源于引入第二个后端时暴露的 6 类「内存后端专属却被写成普适断言」问题（B12 连通性 / B1·B2 同步投递 / B6 无订阅者 / B7 `messageId` / B4 恰好一次 / A6 运行时故障边界）。

**落地方式**：新增后端时逐条复核 (A)；若结论要求放宽某条 (A)，先更新本文再改代码。

### 5.8 Topic 使用模式（固定少量 topic + payload 内路由键）

> 本节为使用模式：不新增 / 不改动任何公共类型与行为契约（§3 与 §5.6 (A) 全部不变），只把「topic 集合如何设计、事件类型放哪里」定为模块推荐用法。适用契约版本为 `aifei-mq:1.0.0-SNAPSHOT` 公共 API 面。

#### 5.8.1 使用模式声明

**使用模式**：topic 表达**稳定的业务域**（少量、启动前确定、终身不变）；**事件类型降级为 payload 内的业务字段**，由订阅侧本地分发。发送侧 `send(topic, payload)` 的 topic 取业务域，消费侧 `subscribe(topic, listener)` 的 topic 与之严格一致。运行期不增减 topic 集合：本模块不提供运行期动态 topic 机制，topic 集合在启动前确定。

#### 5.8.3 对现有契约的核对

| 核对项 | 结论 |
| --- | --- |
| 根包公共 6 类型（§3.7 / 门禁 `publicSurfaceExact`） | **不变**：`Message` / `MqClient` / `MessageListener` / `SendResult` / `MqException` / `MqKit` 全部按现状使用 |
| (A) 共同底线（§5.6 (A) A1–A10） | **不变**：A3 的登记 / 取消语义本就按「主题标识」措辞表述，本节只是把标识集合收窄为静态精确名 |
| topic 匹配语义（§5.6 (B) B14） | **不变**：本节不改变任何后端的匹配语义，MQTT 的 `+` / `#` 与各后端精确名维持原状 |
| 生命周期（§4.4 / §5.5） | **不变**：无新增配置键、无新增装配行为、无重建机制 |
| `Message` 载荷（A1） | **兼容**：A1 只约定不可变 + 双向防御性拷贝，payload 内容业务自有；与 `redisstream` 后端「单一字段 `payload` 承载原始字节、不引入序列化层」（§4.10）口径一致 |

#### 5.8.4 后端语义矩阵（静态 topic 模式下）

引 §5.6 (B) B14 不重述；仅列静态 topic 模式下各后端的差异化注意点：

| 后端 | 静态 topic 模式下注意点 |
| --- | --- |
| `memory` | 启动即完成全部订阅登记，「无订阅者即丢弃」（(B) B6 内存列）的正常路径不再出现 |
| `rabbitmq` | **核心收益**：订阅集合 = topic 集合，`subscribe` 即 `queueDeclare` + `queueBind`（§4.8），「只 send 未订阅 topic 被静默丢弃且 `send` 仍成功」的坑不再出现（除非运维配错订阅集合） |
| `rocketmq` / `kafka` | 订阅集合静态化顺带消除「同一消费组多实例须相同订阅集合」约束（§5.6 (C) B9）的运行期风险；topic 由运维一次性预建或确认 broker 自动创建开关 |
| `mqtt` / `mqtt5` | 可继续用 `+` / `#` 过滤器（B14），也可按本节用精确名——两者不互斥 |
| `redisstream` | `topic` = 流键（B14）；启动即建组并起拉取循环（§4.10） |

#### 5.8.5 使用模式规范

**topic 命名约定**：小写 kebab-case 领域名（如 `order-events` / `pay-events`），单进程 topic 数量建议个位数到低两位数。归并判据：**消费方集合相同 + 保序 / 保留 / 权限需求相同**的事件进同一 topic；消费方差异大或故障域需硬隔离的，保持拆分。

**payload 结构约定**（业务侧自有，模块不解析）：JSON 对象，含 `type`（事件类型，如 `created` / `paid`）+ `version`（载荷版本，供演进）+ 业务字段。

**运维约定**：topic 集合即订阅契约——订阅在应用启动期一次性登记完毕，运行期不增减 topic；RabbitMQ 场景下不存在「先 send 后 subscribe」的合法路径。

**订阅侧过滤后置代码模式**：一个订阅入口 + 本地按 `type` 分发；新事件类型 = 分发表加一行，框架零感知。未知 `type` 的兜底策略（丢弃 / 告警 / 死信）由业务决定。

```java
// 发送侧：topic 取业务域，事件类型进 payload（文本以 UTF-8 编码，§3.2）
client.send("order-events", "{\"type\":\"created\",\"version\":1,\"orderId\":\"A1001\"}");
client.send("order-events", "{\"type\":\"paid\",\"version\":1,\"orderId\":\"A1001\"}");

// 订阅侧：启动期一次性登记，本地按 type 分发
MqKit.subscribe("order-events", message -> dispatch(decode(message.payload())));
```

#### 5.8.6 风险登记

| 风险 | 说明 |
| --- | --- |
| 保序语义共享（双刃剑） | 单主题 FIFO（§5.6 (B) B3）：合并后多种事件共享同一条保序流——状态变迁类事件（订单 `created` → `paid` → `cancelled`）这是**特性**；但需要独立并行保序通道的场景，共享 topic 会把它们串行化到同一队列 / 分区。且 `Message` 无 message key 字段（A1 冻结），无法像裸 Kafka（按 key 分区）/ 裸 RocketMQ（`MessageQueueSelector`）在 broker 侧再分流——要更细的并行度只能加 topic |
| 过滤后置消费侧 | broker 不再按 topic 过滤，所有事件都到达消费方，带宽与反序列化成本上升（对比 MQTT 通配过滤在 broker 侧）；低频事件混入高频 topic 时尤其明显 |
| broker 级粒度丧失 | ACL、配额、限流、保留策略、位点监控只能按粗粒度 topic 划分，「某类事件单独限流 / 单独清理」做不了；运维排查需在单 topic 内多种事件间下钻 payload |

#### 5.8.7 不适用场景与回退判据

出现以下情形之一即**不应采用本节的静态 topic 模式**，回归多 topic（并按各后端既有语义管理 topic 集合）：

1. 多租户场景需要 broker 级隔离（每租户独立配额 / 独立清理位点）；
2. 消费方差异大、故障域需要硬隔离；
3. 按事件类型有独立的保序 / 并行要求（需 broker 侧分流的 key 保序场景）。

**回退判据**：上述场景出现时拆分 topic 集合，同时重新评估「该后端是否有 broker 级过滤工具可用」（RabbitMQ 通配绑定 / MQTT 过滤器），而非回到「运行期动态增删 topic」。

#### 5.8.8 版本适用范围

本节结论仅对 `aifei-mq:1.0.0-SNAPSHOT` 公共 API 面有效。后续任何偏离——改公共面（§3 / §5.7）、改 (A) 共同底线（§5.6 (A)）、改 topic 匹配语义（§5.6 (B) B14）、或 §5.8.7 回退判据被触发——本节结论失效。

---

## 6. 数据结构与接口（类图）

> **类图唯一来源**：`docs/diagrams/class.mermaid`（1.0.0 目标态）；本文不再内嵌副本，避免两处双写漂移，类与关系要点见 §6.1。
>
> 结构：单模块 `io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT`；契约层承载公共面 6 类型 + `internal` 7 类型 + `MqPlugin`；每个后端实现包只有 1 个类——`XxxMessageBus extends AbstractMessageBus`（`TYPE` 常量 + `publish` + `closeResources`）；`MqClient` 视图统一由 `internal.BusClient` 提供；后端类型到实现的登记在 `internal.MqBusFactory`（无 `ServiceLoader`）。

### 6.1 类图事实要点（摘要）

- **根包（公共 6 类型）**：`Message`（`of` 唯一工厂，`topic` + `payload` 值语义）、`MqClient`（3 个 `send` + `subscribe` / `unsubscribe`）、`MessageListener`（`@FunctionalInterface`）、`SendResult`（`of`，`topic` + `messageId`）、`MqException`、`MqKit`（静态门面，经 `MqInstanceManager` 按实例名取）。
- **`internal`**：`MqValidator`（校验唯一定义点）、`MqConfig`（键常量 + `parse` / `parseInstanceNames` + 合一取值与区间校验的读取方法）、`MqInstanceManager`（多实例运行期注册表）、`MessageBus`（4 方法总线）、`AbstractMessageBus`（共同底线：订阅登记 / 按实例身份取消 / 顺序派发与监听器异常隔离 / 关闭校验与幂等清理的唯一实现，含 `onSubscribe` 与 `closeResources` 两个扩展点）、`BusClient`（`MqClient` 视图唯一定义点）、`MqBusFactory`（后端类型到总线的唯一登记与分派）。
- **`aifei`**：`MqPlugin implements cn.aifei.plugin.Plugin`——唯一引用框架类型的类；`start()` 经 `AopKit` 挂主实例、`stop()` 关闭全部实例。
- **各实现包**：恒为 `XxxMessageBus extends AbstractMessageBus` 一个类；依赖方向为「实现包 → `internal` 契约」与「`MqBusFactory` → 各后端实现类」，契约层其余类不 import 任何后端实现或第三方客户端类型。

---

## 7. 程序调用流程（时序图）

> 覆盖 1.0.0 目标态的三段关键链路：① **装配**（`MqPlugin.start()` → `MqConfig.parse` → `MqBusFactory.create` → `BusClient` → `MqInstanceManager.register` → `AopKit`）② **发送**（`@Inject MqClient` 或 `MqKit` → `BusClient.send` → `MessageBus.publish`）③ **停止**（`MqInstanceManager.clear` → 逐个 `AbstractMessageBus.close`）。参与者名与代码类名一致，类结构见 §6。
>
> **适用范围（不误导声明）**：本图以 `memory` 后端（**同步投递**）为例——`publish` 在调用线程内按订阅登记顺序同步回调全部订阅者，无订阅者也成功。`rocketmq` / `rabbitmq` 与 4 个实验性后端（`mqtt` / `mqtt5` / `kafka` / `redisstream`）均为**异步生产 + 拉取（或回调）消费**：`send` 只把消息交给 broker / 客户端即返回 `SendResult`（**≠ 已被消费**），`subscribe` 的回调发生在**后端自有线程**（RocketMQ 消费线程 / MQTT 客户端回调线程 / RabbitMQ 投递线程 / Kafka、Redis Streams 拉取循环线程），而非生产者调用线程；本图**未**把该异步语义画成同步，各后端的权威描述见 §4.3–§4.10 与 §5.6 (C)。
>
> **多实例**：`MqPlugin.start()` 按「主实例（`__MAIN__`）+ `mq.names` 声明的命名实例」逐实例装配，图中以单实例示意；`@Inject MqClient` 只对应主实例，命名实例经 `MqKit.use(name)` 取用。

```mermaid
sequenceDiagram
    autonumber

    participant App as 业务应用
    participant Aifei as Aifei（框架）
    participant Plugin as MqPlugin
    participant Factory as MqBusFactory
    participant Cfg as MqConfig
    participant Bus as MemoryMessageBus
    participant Client as BusClient
    participant Holder as MqInstanceManager
    participant Aop as AopKit（框架）

    %% ===================== ① 装配 =====================
    Note over App,Aop: ① 装配：逐实例 parse → 工厂建总线 → 包一层 BusClient → 登记 → 主实例挂 @Inject 单例
    App->>Aifei: AppConfig.config(Plugins)：plugins.add(new MqPlugin(prop))
    Aifei->>Plugin: start()
    Plugin->>Factory: types()
    Factory-->>Plugin: 7 个已知类型（memory / rocketmq / mqtt / mqtt5 / rabbitmq / kafka / redisstream）
    Plugin->>Cfg: parse(prop.getProperties(), types(), instanceName)
    Cfg-->>Plugin: MqConfig(type = memory, prefix)
    Plugin->>Factory: create(config)
    Factory-->>Plugin: new MemoryMessageBus(config)
    Plugin->>Client: new BusClient(bus)
    Plugin->>Holder: register(instanceName, client)
    Plugin->>Aop: addSingletonObject(MqClient.class, 主实例 client)
    Note over Plugin,Bus: 任一实例失败 → MqInstanceManager.clear() + 已建总线逐个 close() 回滚，不留半装配

    %% ===================== ② 发送 =====================
    Note over App,Bus: ② 发送：@Inject MqClient 与 MqKit 取到同一个 BusClient；校验后一律委托 bus.publish
    App->>Holder: MqKit.use() / use("order")（@Inject 时对象由 AopKit 给出）
    Holder-->>App: BusClient（未装配 → IllegalStateException）
    App->>Client: send(message) / send(topic, payload) / send(topic, text)
    Client->>Client: MqValidator 校验；文本按 UTF-8 编码为 byte[]
    Client->>Bus: publish(message)
    alt memory（本图）
        Bus->>Bus: requireOpen；messageId = messageSeq.incrementAndGet()；dispatch 同步回调订阅者
        Bus-->>Client: SendResult(topic, messageId)
    else 真实后端（异步）
        Bus->>Bus: 交给 broker / 客户端后即返回；回调在后端自有线程
        Bus-->>Client: SendResult
    end
    Client-->>App: SendResult

    %% ===================== ③ 停止 =====================
    Note over Aifei,Bus: ③ 停止（幂等）：先注销登记，再逐个关闭总线（首次 close 才清理协议资源）
    Aifei->>Plugin: stop()
    Plugin->>Holder: clear()（此后 MqKit 取用 → IllegalStateException）
    loop 本次装配的每条总线
        Plugin->>Bus: close() → closeResources()
        Bus-->>Plugin: void
    end
    Plugin->>Plugin: buses 清空，started = false
```


## 8. 模块结构

> 以下结构为当前态（排除 `target/`）：单模块 1 个（`packaging=jar`）；主源码 21 个（公共面 6 + `internal` 7 + `aifei` 1 + 7 个实现包各 1）、测试文件 23 个。
>
> **公共面收敛**：每个后端实现包**只有** 一个 `XxxMessageBus`，**不含任何生产者 / 消费者视图类**（视图由 `BusClient` 统一承担，§5.2），也**不得**自建订阅登记与派发（门禁⑦）。新增后端 = **新增实现包 + 在 `MqBusFactory` 登记一行**。

### 8.1 工程根

```text
aifei-mq/                                  io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT（packaging=jar）
├── pom.xml                                # 单模块构建；6 个客户端 optional
├── README.md                              # 用法 / 配置（面向使用者）
├── AGENTS.md                              # 开发约束（面向开发代理）
└── docs/
    ├── design.md                          # ★ 本文（契约事实来源）
    ├── testing.md                         # 测试策略与用例清单
    └── diagrams/
        └── class.mermaid                  # 类图唯一来源（本文不内嵌副本，摘要见 §6.1）
```

### 8.2 主源码与测试（主源 21 / 测试 23）

```text
src/main/java/cn/hg/aifei/mq/
  Message / MqClient / MessageListener /
  SendResult / MqException / MqKit                      公共 6 类型（§3）
  internal/  MqValidator · MqConfig · MqInstanceManager      校验 / 配置 / 实例注册表唯一定义点
             MessageBus · AbstractMessageBus                 4 方法总线 + 共同底线唯一实现
             BusClient                                       MqClient 视图唯一定义点
             MqBusFactory                                    后端工厂表（类型 → 总线）
  aifei/MqPlugin.java                                        唯一 import 框架类型的类
  memory/ rocketmq/ rabbitmq/ mqtt/ mqtt5/ kafka/ redisstream/
            各 1 个 MessageBus（共 7）
src/test/java/cn/hg/aifei/mq/
  ArchitectureBoundaryTest（门禁 7 例，§12）· MessageBusContractTest（契约基类）
  公共面 / internal / memory 单元测试
  7 个后端：契约子类（集成默认关闭）· 配置校验 6 个（rabbitmq 5 例，其余 5 个各 1 例）
```

### 8.3 后端实现包（7 个）

| 实现包 | 实现类 | 客户端（`optional`，不向下游传递） |
| --- | --- | --- |
| `memory` | `MemoryMessageBus`（`TYPE` 引用 `MqConfig.DEFAULT_TYPE`） | 无 |
| `rocketmq` | `RocketMqMessageBus` | `rocketmq-client:4.9.7` |
| `rabbitmq` | `RabbitMqMessageBus` | `amqp-client:5.21.0` |
| `mqtt` | `MqttMessageBus` | `org.eclipse.paho.client.mqttv3:1.2.5` |
| `mqtt5` | `Mqtt5MessageBus` | `org.eclipse.paho.mqttv5.client:1.2.5` |
| `kafka` | `KafkaMessageBus` | `kafka-clients:3.9.1`（**锁定 3.x**，4.x 要 Java 11+） |
| `redisstream` | `RedisStreamMessageBus` | `jedis:8.0.1`（Jedis 直连，**本模块已声明的 Redis 出口例外，见本模块 `AGENTS.md`**） |

```text
具体结构见 §8.2：主源码 `src/main/java/cn/hg/aifei/mq/<type>/` 各 1 类（无资源文件、无 services 声明）；
测试在 `src/test/java/cn/hg/aifei/mq/<type>/`（契约子类 + 配置校验）。
```

### 8.4 支持矩阵与计数

| 后端（`mq.type`） | 支持级别 | 主源 | 测试 |
| --- | --- | --- | --- |
| `memory`（默认值） | **稳定** | 1 | 1 |
| `rocketmq` | **稳定** | 1 | 2 |
| `rabbitmq` | **稳定** | 1 | 2 |
| `mqtt` | 随包提供 · 不承诺语义 | 1 | 2 |
| `mqtt5` | 随包提供 · 不承诺语义 | 1 | 2 |
| `kafka` | 随包提供 · 不承诺语义 | 1 | 2 |
| `redisstream` | 随包提供 · 不承诺语义 | 1 | 2 |
| 公共面 + `internal` + `aifei` | — | 14 | 10 |
| **合计** | — | **21** | **23** |

- **无资源文件**：主源码不含 `META-INF/services` 之类声明，后端与类型的对应关系唯一落在 `MqBusFactory`（门禁 ⑥ 断言 `MqBusFactory.types()` 与实现包目录互相锁定，§12）。
- **测试列口径**：按后端归属计——`memory` 的 1 个是根包下的 `MemoryMessageBusContractTest`，其余 6 个后端的文件都在各自实现包内（契约子类 + 配置校验各 1）；「公共面 + `internal` + `aifei`」为根包下其余 9 个测试类 + `internal/MqBusFactoryTest`。
- **6 个真实后端各有 1 个配置校验类**（`rabbitmq` 5 例，其余 5 个各 1 例；`memory` 无后端键，故无此类）：缺必填键时构造期在任何建连动作之前以 `MqException` 失败，默认执行、不建连。
- **发布件**：`io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT` 单个 `jar`（§15.3）。
- **不计入本清单的目录**：`aifei-mq-demo/` 位于**仓库根**、与本工程平级（§15.1）。


## 9. 依赖包

### 9.1 依赖分层

单模块依赖按「**契约层零第三方、客户端 optional**」分层：

| 依赖 | 范围 | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 框架内核；仅 `aifei.MqPlugin` 使用，不向下游传递 |
| `org.apache.rocketmq:rocketmq-client:4.9.7` | `optional` | `rocketmq` 后端客户端；不向下游传递 |
| `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5` | `optional` | `mqtt` 后端客户端 |
| `org.eclipse.paho:org.eclipse.paho.mqttv5.client:1.2.5` | `optional` | `mqtt5` 后端客户端 |
| `com.rabbitmq:amqp-client:5.21.0` | `optional` | `rabbitmq` 后端客户端 |
| `org.apache.kafka:kafka-clients:3.9.1` | `optional` | `kafka` 后端客户端（**锁定 3.x**） |
| `redis.clients:jedis:8.0.1` | `optional` | `redisstream` 后端客户端 |
| `junit:junit:4.13.2` | `test` | 单元测试与架构门禁 |

- **为什么 `optional`**：消费方只用到其中一个后端，全量传递会强加 6 个客户端及其传递依赖（含 RocketMQ 的 fastjson / netty，CVE 面显著扩大）；`optional` 在**本模块**编译与测试期仍在 classpath，故全部用例照常运行。
- **代价**（既定取舍）：未引入对应客户端而配置该 `mq.type` 时，`MqPlugin.start()` 回滚后抛 `NoClassDefFoundError`，**不**转换为 `MqException`；消费方须按 `README.md` 依赖表自行引入。

### 9.2 客户端版本与传递依赖口径

> 下列**版本、传递依赖与 Java 8 兼容性结论**为当前基线（依赖声明以 `aifei-mq/pom.xml` 为准）。

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 框架内核：`cn.aifei.plugin.Plugin` / `cn.aifei.aop.AopKit` / `cn.aifei.util.Prop`（**仅 `aifei` 接入包使用**） |
| `org.apache.rocketmq:rocketmq-client:4.9.7` | `optional` | **RocketMQ** 客户端；仅 `rocketmq` 实现包使用 |
| `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5` | `optional` | **`mqtt`**（v3.1.1）客户端；仅 `mqtt` 实现包使用 |
| `org.eclipse.paho:org.eclipse.paho.mqttv5.client:1.2.5` | `optional` | **`mqtt5`**（v5.0）客户端——与 v3 客户端**互不替代**（两个独立后端，§1.3） |
| `com.rabbitmq:amqp-client:5.21.0` | `optional` | **`rabbitmq`** 客户端；经 `slf4j-api`（门面）带来传递依赖 |
| `org.apache.kafka:kafka-clients:3.9.1` | `optional` | **`kafka`** 客户端；**锁定 3.x**（4.x 要 Java 11+） |
| `redis.clients:jedis:8.0.1` | `optional` | **`redisstream`** 客户端；**Jedis 直连、不经过 `aifei-cache`——本模块已声明的 Redis 出口例外，见本模块 `AGENTS.md`**（与 `aifei-cache` 版本对齐；stream / consumer-group / `XREADGROUP` 语义超出 Cache / Counter 抽象；实验性、未做真机验证） |
| `junit:junit:4.13.2` | `test` | 单元测试与架构门禁 |

- **第三方依赖分层**：内存后端**零第三方运行依赖**；6 个客户端以 `optional` 统一声明在 `aifei-mq/pom.xml`、只被实现包使用。**契约层（根包 / `internal` / `aifei`）不得出现任何第三方类型**；`cn.aifei:aifei` 仅 `aifei` 接入包使用；**不引入日志绑定**（`slf4j-api` 只以门面身份随传递依赖出现）。
- **关键传递依赖**（`mvn dependency:tree` 实测，无需额外显式声明）：
  - `rocketmq-client:4.9.7` 子树：`rocketmq-common` / `rocketmq-remoting` / `rocketmq-logging`（皆 4.9.7）、`com.alibaba:fastjson:2.0.66`（其下 `com.alibaba.fastjson2:fastjson2-extension:2.0.66` → `fastjson2:2.0.66`）、`io.netty:netty-all:4.1.65.Final`、`commons-validator:1.7`（另带 commons-beanutils 1.9.4 / commons-digester 2.1 / commons-logging 1.2 / commons-collections 3.2.2）、`org.apache.commons:commons-lang3:3.4`；当前树中未出现 `io.opentracing` 条目。
  - `kafka-clients:3.9.1` 子树：`com.github.luben:zstd-jni:1.5.6-4`、`org.lz4:lz4-java:1.8.0`、`org.xerial.snappy:snappy-java:1.1.10.5`（`runtime`）。
  - `amqp-client:5.21.0` 子树：`org.slf4j:slf4j-api:1.7.36`（只有门面，无任何日志绑定实现）。
  - `jedis:8.0.1` 子树：`org.apache.commons:commons-pool2:2.13.1`、`org.json:json:20260719`、`com.google.code.gson:gson:2.14.0`、`redis.clients.authentication:redis-authx-core:0.1.1-beta2`。
- **Java 8 兼容性**：`rocketmq-client:4.9.7` 以 `source/target 1.6` 编译，class major version = **50**（≤ 52），与本模块 Java 8 基线兼容。
- **5 个客户端的 Java 8 兼容性**：`org.eclipse.paho.client.mqttv3:1.2.5` / `org.eclipse.paho.mqttv5.client:1.2.5` / `amqp-client:5.21.0` / `kafka-clients:3.9.1` / `jedis:8.0.1` 的**全部 class major version = 52**，故在 **Java 8 下加载无障碍**。**`kafka-clients` 锁定 3.x**——4.x 以 Java 11+ 编译，会直接破坏本模块的 Java 8 基线。
- **依赖边界硬约束**：**除上表客户端外不新增任何直接依赖**；**不得引入任何日志绑定**（`slf4j-simple` / `logback` / `log4j` 等一律禁止）；传递依赖（`commons-pool2`、`slf4j-api` 门面等）可接受。
- 构建插件：`maven-compiler-plugin:3.15.0`（`source`/`target` = `1.8`，UTF-8）、`maven-surefire-plugin:3.2.5`。与 `aifei-websocket/pom.xml` 一致。

---

## 11. 共享知识（跨文件横切约定）

### 11.1 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 参数校验（topic / payload / text / message / messageId / listener） | `internal.MqValidator` |
| 配置域与键常量、`mq.type` 解析与校验、`mq.names` 解析与实例名校验、`<实例前缀>.<type>.<relative>` 键拼装 | `internal.MqConfig` |
| 后端共用的配置取值读取（text / string / boolean / int / long）与取值区间校验（越界即 `IllegalArgumentException`） | `internal.MqConfig`（`textValue` / `stringValue` / `booleanValue` / `intValue` / `longValue`） |
| 未注册类型的异常消息口径（`unsupported mq.type=...; check mq.type and add the matching client dependency; known types: [...]`） | `internal.MqConfig.unsupportedType`（配置解析与工厂共用一处） |
| 本地订阅登记表、按实例身份取消、顺序派发与监听器异常隔离、关闭状态校验与幂等清理 | `internal.AbstractMessageBus`（final 方法；后端不得自行声明 `subscribe` / `unsubscribe`，门禁⑦） |
| `String` → `byte[]` 编码（UTF-8） | `internal.BusClient` |
| 总线契约（4 方法：`publish` / `subscribe` / `unsubscribe` / `close`） | `internal.MessageBus` |
| `MqClient` 视图的 3 个 `send` 重载与 `subscribe` / `unsubscribe`（校验 → 编码 → 委托总线） | `internal.BusClient` |
| 运行期实例注册表（多实例，按实例名登记 / 取用 `MqClient`） | `internal.MqInstanceManager` |
| 后端类型 → 总线实现的唯一登记与分派、已知类型集合 `types()`、未命中类型的报错 | `internal.MqBusFactory`（类型字面量只在各后端 `TYPE` 常量，工厂只引用常量） |
| 内存 `publish` 装配（序号 → 派发 → `SendResult`）与 `closeResources()` | `memory.MemoryMessageBus` |
| 内存 `messageId` 生成 | `memory.MemoryMessageBus` |
| 后端标识字面量 `"memory"` | `internal.MqConfig.DEFAULT_TYPE`（`MemoryMessageBus.TYPE` 引用之） |
| 后端标识字面量 `"rocketmq"` | `rocketmq.RocketMqMessageBus.TYPE` |
| RocketMQ 投递（同步 `send`）、建连（构造内启动生产者）、`onSubscribe`（首次订阅启动消费者）与 `closeResources()` 资源清理 | `rocketmq.RocketMqMessageBus` |
| RocketMQ 后端专有配置键名（`namesrv-addr` / `producer-group` / `consumer-group`） | `rocketmq.RocketMqMessageBus`（键名常量集中于此；前缀经 `MqConfig` 拼装，不手写 `"mq.rocketmq."`） |
| 后端标识字面量 `"mqtt"` / `"mqtt5"` / `"rabbitmq"` / `"kafka"` / `"redisstream"` | 各自总线的 `TYPE`（`mqtt.MqttMessageBus` / `mqtt5.Mqtt5MessageBus` / `rabbitmq.RabbitMqMessageBus` / `kafka.KafkaMessageBus` / `redisstream.RedisStreamMessageBus`） |
| 各后端专有配置键名（§4.6–§4.10 各节；**一后端一处**） | 各后端**各自**的总线类——`mqtt.MqttMessageBus`（`broker-url` / `client-id` / `clean-session` / `qos` / `retain` / `username` / `password`）、`mqtt5.Mqtt5MessageBus`（另有 `clean-start` / `session-expiry-interval-seconds`）、`rabbitmq.RabbitMqMessageBus`（`host` / `port` / `virtual-host` / `username` / `password` / `exchange` / `exchange-type` / `durable` / `prefetch` / `publisher-confirms` + 8 个 `ssl.*`）、`kafka.KafkaMessageBus`（`bootstrap-servers` / `group-id` / `auto-offset-reset` / `acks` / `security-protocol` / `sasl-mechanism` / `username` / `password` / `sasl-jaas-config`）、`redisstream.RedisStreamMessageBus`（`host` / `port` / `database` / `username` / `password` / `group` / `consumer-name` / `start-mode` / `claim-enabled` / `claim-idle-millis` / `maxlen`）。键名常量集中于此；前缀经 `MqConfig` 拼装，**不得手写** `"mq.mqtt."` / `"mq.kafka."` 等字面量 |
| 各后端的协议对接、投递（拉取 / 回调适配）、建连时机、`onSubscribe`、`closeResources()` 资源清理（**一后端一处**） | 各后端**各自**的总线类——`mqtt.MqttMessageBus`（构造内建连 + 回调适配 + 释放客户端）/ `mqtt5.Mqtt5MessageBus`（同构）/ `rabbitmq.RabbitMqMessageBus`（构造内建连；首次订阅声明队列并投递）/ `kafka.KafkaMessageBus`（构造内建 producer；首次订阅起拉取循环）/ `redisstream.RedisStreamMessageBus`（连接池；首次订阅建组并起拉取循环）。订阅登记与派发一律继承 `internal.AbstractMessageBus`，**不得复制**登记 / 派发 / 取消逻辑 |
| 本地 `messageId` 生成（`<type>:<token>:<seq>`） | **文档级**唯一事实来源 = §5.6 (B)「本地 `messageId` 格式」段；**实现级**生成点**各后端一处**：`mqtt.MqttMessageBus` / `mqtt5.Mqtt5MessageBus` / `rabbitmq.RabbitMqMessageBus`（**仅** broker 不回消息标识的后端才有本地生成点；Kafka / Redis Streams 取 broker 标识，**无**本地生成点） |

### 11.2 通用约定

- **语言 / 编码**：源码 UTF-8；缩进 4 空格；注释一律**简体中文**（保留英文原文的只有 javadoc 标签名、代码标识符、配置键名与异常消息）。
- **版权头**：原创 Java 文件使用统一版权头（`Copyright 2014-2026 糊搞 (3722711@qq.com)` + `https://gitee.com/gollyhu`，格式见既有源文件）。
- **javadoc**：公共类型与公共成员**必须**写全 javadoc（`@param` / `@return` / `@throws`）；`internal` / 各实现包成员在非自明处书写；`aifei` 包公共类写全。公共面不得出现 `internal` 包行话（唯一定义点、注册表、总线、视图等）。
- **Java 8 双约束**：禁 `var` / `record` / `switch` 表达式 / text block / `sealed` / pattern matching；禁 `List.of` / `Map.of` 等 Java 9+ API；主 JAR class major = 52。
- **框架隔离**：`cn.aifei.*` 只出现在 `cn.hg.aifei.mq.aifei`；`internal` / `memory` **一律不 import** `Prop` 等框架类型。
- **第三方隔离**：第三方类型只允许出现在**实现包**内；契约层（根包 / `internal` / `aifei`）**零第三方类型、零第三方运行依赖**；客户端以 `optional` 声明（§9.1）。
- **服务方法契约**：`send` / `subscribe` / `unsubscribe` 失败时的异常分类见 §5.4；参数非法 `IllegalArgumentException`、状态非法 `IllegalStateException`、运行时故障 `MqException`。
- **配置解析时机**：一律在 `MqPlugin.start()` 内完成；构造函数只保留 `Prop` 引用，不解析、不校验、不建总线。
- **配置读取唯一口径**：后端专有键一律经 `MqConfig` 读取（`get` 与类型化 `textValue` / `stringValue` / `booleanValue` / `intValue(key, default, min, max)` / `longValue(key, default, min, max)`），**不得手写** `"mq.memory."` 等字面量，也不得在后端自行补区间判断（区间随读取方法一并校验）。
- **凭据硬纪律**：`username` / `password`（Kafka 另含 `security-protocol` / `sasl-mechanism` / `sasl-jaas-config`；RabbitMQ 另含 `virtual-host`；Redis Streams 另含 `database`）**只进配置域** `mq.<type>.*`，**不进公共 API**——既不进任何方法签名，也不进 `Message` / `SendResult`；**异常消息只出现键名、绝不出现取值**（`MqException` / `IllegalArgumentException` 的消息串**不得**拼接凭据内容）。
- **异常消息统一英文**：`IllegalArgumentException` / `IllegalStateException` / `MqException` 的消息串一律**英文**（如 `unsupported mq.type=nosuch; check mq.type and add the matching client dependency; known types: [...]`），并保留关键上下文——配置键名、后端 `type`、已发现类型列表与排查提示；注释仍是简体中文。
- **后端类的形态**：`XxxMessageBus extends AbstractMessageBus`，构造器 `XxxMessageBus(MqConfig config)` 内建连并现读现用配置（不在静态字段缓存配置解析结果）；`publish` 首行 `requireOpen()`；`closeResources()` 只做协议资源释放并自行隔离关闭期异常；需要向 broker 登记主题的后端覆写 `onSubscribe(topic)` 且须幂等。
- **命名一致**：术语一律用「主题 topic / 消息 Message / 消息客户端 MqClient / 监听器 MessageListener / 总线 MessageBus / 后端总线 XxxMessageBus / 后端标识 type」，不得另起叫法（不再使用「生产者 Producer / 消费者 Consumer」这套旧称）。
- **门禁执行**：在 `aifei-mq/` 根目录执行 `mvn clean verify`；门禁依赖相对路径 `src/main/java`，不得在其他目录执行。
- **文档同步**：公共行为变化须同步 `docs/design.md`（契约）与 `README.md`（用法 / 配置），并更新 `docs/testing.md`。

---

## 12. 架构门禁设计（`ArchitectureBoundaryTest`）

- **位置 / 机制**：`src/test/java/cn/hg/aifei/mq/ArchitectureBoundaryTest.java`；`Files.walk(Paths.get("src/main/java"))` 收集全部 `.java`，按**源码文本**断言（路径分隔符归一化为 `/`）。
- **执行位置**：**必须在各模块根目录**（依赖相对路径 `src/main/java`），不得放宽断言。
- **关键常量**：`SOURCE_ROOT = "src/main/java"`、`ROOT_PACKAGE = "cn/hg/aifei/mq/"`、`BRIDGE_PACKAGE = "cn/hg/aifei/mq/aifei/"`、`EXPECTED_PUBLIC_TYPES = 6`、`EXPECTED_ROOT_TYPES`（6 个文件名）、`EXPECTED_BACKEND_TYPES`（7 个实现包名）。

### 12.1 断言清单

| # | 测试方法 | 断言口径 |
| --- | --- | --- |
| ① | `thirdPartyOnlyInImplementationPackage` | 对每个 `.java` 的每条 `import`：若 FQN **不以** `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.mq.` 开头（即第三方或其它模块），则该文件路径**必须位于实现包**（既不是根包直接子文件、也不含 `/internal/`、也不含 `/aifei/`）；否则失败。7 个实现包自动放行。 |
| ② | `frameworkOnlyInBridgePackage` | 含框架 import（`import cn.aifei.…` 且**不是** `import cn.hg.aifei.mq.…`）的文件，其路径必须包含 `BRIDGE_PACKAGE`，否则失败。 |
| ③ | `noSqlReference` | 全模块不得出现 `import java.sql.`，否则失败。 |
| ④ | `aifeiBridgePackageExists` | `SOURCE_ROOT/BRIDGE_PACKAGE` 必须为目录（接入包非空）；且存在以 `BRIDGE_PACKAGE + "MqPlugin.java"` 结尾的源文件。 |
| ⑤ | `publicSurfaceExact` | 根包**直接子文件**（路径含 `ROOT_PACKAGE` 且其后不再含 `/`）的 `.java` 数量**精确等于** `EXPECTED_PUBLIC_TYPES`（= 6）；且其文件名集合**精确等于**下方 6 个名字。 |
| ⑥ | `backendTypesMatchImplementationPackages` | 实现包目录集合（根包直接子目录去掉 `internal` / `aifei`）**精确等于** `EXPECTED_BACKEND_TYPES`（7 个）；`MqBusFactory.types()` 大小 7 且集合与之**精确一致**；每个实现包**恰有 1 个 `.java`**，其 `public static final String TYPE` 常量值等于包名（`memory` 允许 `= MqConfig.DEFAULT_TYPE`）。 |
| ⑦ | `implementationPackagesReuseSharedBaseline` | 实现包内每个 `.java`（去注释后）必须 `extends AbstractMessageBus`，且**不得出现 `subscribe` / `unsubscribe` 方法声明**——匹配口径为「空白分隔的类型词 + 方法名 + `(`」（故 `client.subscribe(` 这类调用不误伤）。防共同底线被复制到实现包。 |

### 12.2 `EXPECTED_PUBLIC_TYPES` 钉死（唯一事实来源）

```java
private static final int EXPECTED_PUBLIC_TYPES = 6;
// 断言 ⑤ 同时校验文件名集合精确相等（防同名替换）
private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<>(Arrays.asList(
        "Message.java", "MqClient.java", "MessageListener.java",
        "SendResult.java", "MqException.java", "MqKit.java"));
// 断言 ⑥ 的后端集合（与 MqBusFactory.types() 互相锁定）
private static final Set<String> EXPECTED_BACKEND_TYPES = new LinkedHashSet<>(Arrays.asList(
        "memory", "rocketmq", "rabbitmq", "mqtt", "mqtt5", "kafka", "redisstream"));
```

> 口径说明：**「根包公共类型数量」= `src/main/java/cn/hg/aifei/mq/` 目录的直接子 `.java` 文件数**（子包 `internal` / `aifei` / 各后端实现包均不计入；`isDirectRootFile(path)` 即 `path` 含 `ROOT_PACKAGE` 且其后不含 `/`）。门禁 ⑥ ⑦ 的强度只增不减：⑥ 把 `MqBusFactory.types()` 与实现包目录互相锁定（漏登记 / 多登记即失败），⑦ 已做变异验证——在实现包临时加 `public void subscribe(String topic)` 即失败（7 例跑出 1 失败），还原后复绿。

### 12.3 契约测试与单元测试（按模块分布）

- `MessageBusContractTest`（abstract）：抽象工厂 `protected abstract AbstractMessageBus newBus();`，并以 `client(bus)` 取 `BusClient` 视图；只覆盖**共同底线**（§5.6 A）：「生产 → 订阅 → 消费」闭环（**只断言「至少收到且内容正确」**）、无订阅者成功（**仅断言 (A) A5 的「`send` 仍成功返回 `SendResult`（含 `messageId`）」；「消息丢弃 / 留存」属 (B) B6，不在该用例断言范围**）、`close()` 幂等、`close()` 后 `send`/`subscribe`/`unsubscribe` 抛 `IllegalStateException`、监听器异常隔离不中断其余订阅者、「取消后不再向该 listener 派发」（`unsubscribe` 生效）、「重复 / 未登记的取消为幂等 no-op」（`unsubscribe` 幂等）、按实例身份移除；为真实后端提供**异步轮询等待钩子**。**投递强度**：基类只断言「**至少收到且内容正确**」，**不得**断言「**恰好一次**」——「恰好一次」属 (B) B4 差异（真实后端 at-least-once、可能重复消费），其强度落**内存专有**子类 `MemoryMessageBusContractTest`。**单主题 FIFO / 多订阅者登记顺序 / `messageId` 递增格式 / 同一消息对象**属 §5.6 (B) 差异，**已移出基类**、放 `MemoryMessageBusContractTest`（见 `docs/testing.md`）。
- `MemoryMessageBusContractTest extends MessageBusContractTest`：`newBus()` 返回 `new MemoryMessageBus(config)`；另承载内存专有用例（含上述被移入的 4 项）。
- `RocketMqMessageBusContractTest extends MessageBusContractTest`：`newBus()` 返回 RocketMQ 总线；**默认关闭**，`-Drocketmq.integration=true` 开启后须连上 broker（后端不可达时用例失败，**不得**用 `Assume` 掩盖；因 `producer.start()` **不校验**连通性，失败通常出现在**首个 `send` / `subscribe`** 而非 `newBus()` 建总线处，见 §5.6 B12 与 `docs/testing.md`）。
- **5 个后端子类**（`MqttMessageBusContractTest` / `Mqtt5MessageBusContractTest` / `RabbitMqMessageBusContractTest` / `KafkaMessageBusContractTest` / `RedisStreamMessageBusContractTest`，均 `extends MessageBusContractTest`）：只继承运行**共同底线**、不写后端差异断言；**默认关闭**（各自整类经 `Assume` 跳过），开关为 `-Dmqtt.integration=true` / `-Dmqtt5.integration=true` / `-Drabbitmq.integration=true` / `-Dkafka.integration=true` / `-Dredisstream.integration=true`（沿用既有 `-Drocketmq.integration=true` 范式）；**开启后连不上必须失败**（**不得**用 `Assume` 掩盖）——`kafka` / `redisstream` 客户端懒连接，故障通常延迟到首次收发（见 `docs/testing.md`）。**每个子类固定 10 项**（即共同底线用例数），故 6 个集成子类（RocketMQ + 其余 5 个）合计**跳过 60 项**。
- **用例分布**：`ArchitectureBoundaryTest` **7** + `MqBusFactoryTest` 4 + `MqConfigTest` 13 + `MessageTest` 5 + `MqValidatorTest` 6 + `MqInstanceManagerTest` 5 + `MqKitTest` 4 + `SendResultTest` 3 + `MemoryMessageBusContractTest` 20 + `MqPluginTest` 12 = **79** 项零跳过；`RabbitMqConfigValidationTest` **5** + `mqtt` / `mqtt5` / `kafka` / `redisstream` / `rocketmq` 各 **1** = **10** 项配置校验（6 个真实后端各 1 个配置校验类）；6 个真实后端契约子类各 **10** 默认跳过。`mvn clean verify` 的结果为 `Tests run: 149 / Failures: 0 / Errors: 0 / Skipped: 60`（实际执行 89 例）。

> **「新实现包与门禁合规性」论证**：各后端实现包一律落**子包**（`cn.hg.aifei.mq.<type>`）、只引本模块客户端类型且不引 `cn.aifei.*`，故门禁① ② 自动放行；门禁 ⑤ `publicSurfaceExact` 仍为 6（**公共面零扩张**，§1.4）；新增后端须同步改 `MqBusFactory`（⑥ 会把「有实现包但未登记」判失败）。

---


## 15. 工程结构与依赖基线

### 15.1 结构

```text
aifei-mq/                      单模块 io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT（packaging=jar）
  src/main/java/cn/hg/aifei/mq/
    根包                       公共 API 6 类型
    internal/                  校验 / 配置 / 实例注册表 / 总线契约与共同底线 / 视图 / 工厂表
    aifei/                     MqPlugin（唯一 import 框架类型的类）
    memory/ rocketmq/ rabbitmq/ mqtt/ mqtt5/ kafka/ redisstream/
                              7 个实现包，各 1 个 MessageBus（extends AbstractMessageBus）
  （无资源文件：后端与类型的对应只在 MqBusFactory）
                              
  src/test/java/cn/hg/aifei/mq/
                             23 个测试类（含 ArchitectureBoundaryTest 7 例）
aifei-mq-demo/                 仓库根平级：依赖 aifei-mq，自行声明 6 个客户端
```

- 依赖方向：后端实现包 → `internal` 契约；契约层零第三方类型；`cn.aifei.*` 仅出现在 `aifei` 包。
- `MqPlugin` 只支持单次启动，不支持 `stop()` 后原地重启。

### 15.2 支持矩阵

支持矩阵（支持级别与源码 / 测试计数）见 §8.4；各后端的启动期连通性（建连即校验 / 懒连接）见 §5.6 B12 与 `README.md` §6.1。

### 15.3 发布

- **发布件**：`io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT` 单个 `jar`，内含全部 7 个后端。
- **客户端**：6 个 `optional` 依赖不随包传递；消费方按 `mq.type` 自行引入（§9.1）。
- **实验性后端**：`mqtt` / `mqtt5` / `kafka` / `redisstream` 随包提供，**不承诺运行期语义**（`mqtt` / `mqtt5` / `kafka` / `redisstream` 均未做真机 broker 验证；当前**仅 `rabbitmq` 已真机验证**）。
- **未引客户端的表现**：`mq.type` 未命中工厂表 → `MqException`；类型已登记但客户端缺失 → `NoClassDefFoundError`；两者都由 `MqPlugin.start()` 回滚，不留半装配。
- **发布路径**：本模块 `pom.xml` 已含 Maven Central 必需元数据与 `central-release` profile（`mvn -Pcentral-release clean deploy`）；本仓库当前仅 `aifei-cache` 完成过正式发布。


---

> **一句话总览**：`io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT` 单模块 —— 根包 6 个公共类型（`Message` / `MqClient` / `MessageListener` / `SendResult` / `MqException` / `MqKit`）+ `internal` 非承诺支撑（校验 / 配置 / 多实例注册表 / 总线契约与共用底线 / 客户端视图 / 后端工厂表）+ `aifei.MqPlugin` 单一装配入口（按 `mq.names` 装配多实例、关闭全部实例）+ 7 个后端实现包。稳定后端 `memory` / `rocketmq` / `rabbitmq`；`mqtt` / `mqtt5` / `kafka` / `redisstream` 随包提供但不承诺运行期语义。客户端一律 `optional`，消费方按 `mq.type` 自行引入；新增后端 = 新增实现包 + 在 `MqBusFactory` 登记一行 + 重新发版。

## 极简设计取舍

- 公共面精确 6 类型；收发合一为 `MqClient` 一个接口 + `MqKit` 一个静态门面，不把 7 个后端各自的客户端模型带进公共 API。
- 单 JAR 内置 7 个后端，由 `MqBusFactory` 这一处内部工厂表登记与分派（不引入 `ServiceLoader` 等运行时发现，也不暴露公共 Factory / 注册表 API）；新增后端只动「新增实现包 + 工厂一行」。
- 公共契约底线（投递、异常、关闭与取消订阅语义）统一为单一口径并落在 `AbstractMessageBus` 的 final 方法上，后端只写 `publish`、建连与资源关闭（门禁⑦防复制）；后端允许的差异在本文档逐项列明。
- 客户端依赖全部 `optional`、只在实现包出现；不引入日志绑定，公共签名不出现第三方与框架类型。
- 不封装延迟 / 事务 / 回溯 / 死信等 broker 高级能力，不新增配置键或假想扩展。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
