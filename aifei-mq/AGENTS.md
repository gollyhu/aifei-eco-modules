# aifei-mq 开发约束

`aifei-mq` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、决策、§11.1 唯一定义点权威版）、`docs/testing.md`。

## 专属硬约束

- **依赖**：`cn.aifei:aifei` 为 `provided`；6 个后端客户端一律 `optional`（不向下游传递，只能被实现包使用；契约层根包 / `internal` / `aifei` 零第三方类型）；不引入任何日志绑定（`slf4j-api` 仅以门面身份随传递依赖出现）；除这 6 个客户端外不新增任何直接依赖；零 DB（全模块禁 `import java.sql.`）。
- **客户端版本锁定**：`rocketmq-client:4.9.7`、`org.eclipse.paho.client.mqttv3:1.2.5`、`org.eclipse.paho.mqttv5.client:1.2.5`、`amqp-client:5.21.0`、`kafka-clients:3.9.1`（必须停 3.x，4.x 要求 Java 11+）、`jedis:8.0.1`（与 `aifei-cache` 对齐）。
- **公共面**：公共 API 零第三方类型、零框架类型；根包公共类型固定 8 个：`Message` / `Producer` / `Consumer` / `MessageListener` / `SendResult` / `MqException` / `ProducerKit` / `ConsumerKit`；新增公共类型必须先过设计决策；`internal` / 各实现包 / `aifei` 均属非承诺 API；公共面不得出现 `internal` 包行话（唯一定义点、注册表、总线、视图等）。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

扫描 `src/main/java` 全部 `.java`，必须在 `aifei-mq/` 根目录执行：

- ① 第三方 / 其它模块 import 只允许出现在 7 个实现包（根包 / `internal` / `aifei` 均禁止）。
- ② `cn.aifei.*`（除 `cn.hg.aifei.mq.*`）只允许出现在 `cn.hg.aifei.mq.aifei`。
- ③ 全模块禁止 `import java.sql.`；④ 接入包存在且含 `MqPlugin.java`；⑤ 根包公共类型精确 8 个且文件名集合精确相等。
- ⑥ `META-INF/services/...MqProvider` 恰 7 行、无重复，每行 provider 的 `type()` 与其实现包同名，且类型集合与 `MqProviderManager.types()` 一致。
- 门禁不得为兼容错误用法而放宽或绕过。

## 唯一定义点（实现类不得复制；权威版 `docs/design.md` §11.1）

| 规则 | 唯一定义点 |
| --- | --- |
| 参数校验（topic / payload / text / message / messageId / listener / producer / consumer） | `internal.MqValidator` |
| 配置域与键常量、`mq.type` / `mq.names` 解析与校验、`<实例前缀>.<type>.<relative>` 键拼装 | `internal.MqConfig` |
| 消息文本载荷编码（`send(topic, String)` 的 UTF-8） | `internal.BusProducer` |
| 运行期实例注册表（多实例，按实例名登记 / 取用） | `internal.MqInstanceManager` |
| 总线契约（`publish` / `subscribe` / `unsubscribe` / `close`） | `internal.MessageBus` |
| 生产视图 3 个 `send` 重载 | `internal.BusProducer` |
| 消费视图 `subscribe` / `unsubscribe` | `internal.BusConsumer` |
| 后端扩展点契约 | `internal.MqProvider` |
| provider 发现（`ServiceLoader` + 按 `type` 索引）与未注册提示 | `internal.MqProviderManager` |
| 本地订阅登记表、按实例身份取消、顺序派发、监听器异常隔离、关闭状态校验与清理 | `internal.LocalSubscriptions` |
| 后端共用配置取值读取与取值校验 | `internal.MqConfig` |
| 各后端标识字面量、专有配置键名、协议对接 / 建连 / `close()` 资源清理（一后端一处） | 各实现包的 `XxxProvider.TYPE` 与 `XxxMessageBus` |

## 行为契约红线

跨后端共同底线与允许差异见 `docs/design.md` §5.6（以内存后端为基准；新增后端差异须逐项写入 §5.6 (B)，不得只藏在实现里）：

- **投递语义**：同步投递，回调在生产者调用线程内直接执行；无线程池 / 队列 / 背压。单主题 FIFO、同一主题多个订阅者按 `subscribe` 登记顺序回调；不保证跨主题顺序。
- **无订阅者**：`send` 仍成功返回 `SendResult`（`messageId` 已分配）；消息被丢弃还是留存随后端而变。
- **取消订阅**：按实例身份移除（不用 `equals`）；重复取消 / 取消未登记订阅幂等静默 no-op。
- **关闭与异常**：`close()` 幂等，关闭后 `send` / `subscribe` / `unsubscribe` 抛 `IllegalStateException`；监听器异常就地隔离，不中断同主题其他订阅者、不上抛（本版静默丢弃，不引入日志依赖）；参数非法 `IllegalArgumentException`、状态非法 `IllegalStateException`、运行时故障 `MqException`。
- **provider 与配置**：provider 必须无状态（配置在 `createBus(config)` 内现读现用）；配置解析一律在 `MqPlugin.start()` 完成，构造函数只保留 `Prop` 引用；后端专有键一律经 `MqConfig.get(relativeKey)`，不得手写 `"mq.memory."` 等字面量。
- **启动期连通性**：`mqtt` / `mqtt5` / `rabbitmq` 构造期即建连、fail-fast；`kafka` / `redisstream` / `rocketmq` 懒连接——「启动成功」≠「后端可达」。
- **Topic 使用模式**：固定少量 topic + payload 内路由键，运行期不增减 topic（`docs/design.md` §5.8）。
- **后端扩展**：新增后端只能在本 JAR 内新增实现包（`XxxProvider implements MqProvider`（public 无参构造 + `type()` + `createBus(MqConfig)`）+ `XxxMessageBus implements MessageBus`）+ 在 `META-INF/services/cn.hg.aifei.mq.internal.MqProvider` 追加一行；`MqProviderManager` 不提供 `register` 公开方法。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [架构门禁设计（ArchitectureBounda…](docs/design.md#12-架构门禁设计architectureboundarytest)、[工程结构与依赖基线](docs/design.md#15-工程结构与依赖基线)、[依赖包](docs/design.md#9-依赖包)、[架构门禁](docs/testing.md#架构门禁) |
| 改配置、装配或生命周期 | [aifei（装配接入，cn.hg.aifei.…](docs/design.md#44-aifei装配接入cnhgaifeimqaifei) |
| 改行为契约、异常语义或核心流程 | [程序调用流程（时序图）](docs/design.md#7-程序调用流程时序图)、[行为契约](docs/design.md#5-行为契约) |
| 改唯一定义点或跨文件规则 | [内部结构](docs/design.md#4-内部结构)、[模块结构](docs/design.md#8-模块结构) |
| 改测试、用例或验证命令 | [新增约定](docs/testing.md#新增约定)、[架构门禁](docs/testing.md#架构门禁)、[运行方式](docs/testing.md#运行方式)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [常用用法](README.md#3-常用用法)、[配置参考](README.md#5-配置参考)、[参考](README.md#8-参考) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

在 `aifei-mq/` 根目录执行：`mvn clean verify`；单用例 `mvn test -Dtest=MqConfigTest`。后端集成测试 6 个开关默认关闭（未开启整类经 `Assume` 跳过）；**一旦开启连不上必须使测试失败**：`-Drocketmq.integration=true -Drocketmq.namesrv-addr=127.0.0.1:9876`、`-Dmqtt.integration=true -Dmqtt.broker-url=tcp://127.0.0.1:1883`、`-Dmqtt5.integration=true -Dmqtt5.broker-url=tcp://127.0.0.1:1883`、`-Drabbitmq.integration=true -Drabbitmq.host=127.0.0.1 -Drabbitmq.port=5672`、`-Dkafka.integration=true -Dkafka.bootstrap-servers=127.0.0.1:9092`、`-Dredisstream.integration=true -Dredisstream.host=127.0.0.1 -Dredisstream.port=6379`。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面精确 8 类型；不得新增公共类型、方法、配置键或 SPI；provider 是唯一扩展点，不得引入 Manager / Factory 等公共抽象。
- 契约层（根包 / `internal` / `aifei`）零第三方与零框架类型；后端客户端一律 `optional` 且只允许出现在实现包；禁新增直接依赖与日志绑定。
- 投递、异常、关闭、取消订阅等公共契约底线不得被单个后端改写；后端允许差异必须逐项写入 `docs/design.md`。
- 配置解析、订阅派发等规则收敛到唯一定义点，各后端不得复制；新增后端按统一模板接入。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
