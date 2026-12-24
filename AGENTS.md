# aifei-eco-modules 开发约束（全体模块共同遵守）

本文件适用于仓库内全部模块（发布模块：`aifei-cache` / `aifei-sentinel` / `aifei-weixin` / `aifei-sa-token` / `aifei-websocket` / `aifei-mq` / `aifei-oss` / `aifei-lock` / `aifei-job` / `aifei-id` / `aifei-trace` / `aifei-http` / `aifei-excel` / `aifei-i18n`；示例工程：`aifei-sentinel-demo` / `aifei-websocket-demo` / `aifei-mq-demo` / `aifei-oss-demo` / `aifei-job-demo` / `aifei-id-demo` / `aifei-trace-demo` / `aifei-http-demo` / `aifei-excel-demo` / `aifei-i18n-demo`）及其后续新增模块，供开发代理与项目贡献者使用。此处「发布模块」指规划上会发布的库模块（区别于示例工程），与「是否已正式发布到仓库」是两个不同维度——当前仅 `aifei-cache` 已正式发布；版本号是否带 `-SNAPSHOT` 由后者决定，详见下文与 `.codebuddy/rules/engineering-standards.md` §2。

各模块的专属约束与验证命令见其自身 `AGENTS.md`。模块文件可**补充、收紧**本文件，但不得**放宽**；两者不一致时以更严格者为执行标准，并应及时消除不一致。

## 面向 AI Coding 的设计目标

Aifei 面向 AI Coding 设计，通过 Just Service 开发范式尽可能压缩应用代码的层级、代码量与概念数量，减少 Token 消耗、上下文噪音和跨层映射，让大模型的注意力集中于业务语义。

aifei-eco-modules 延续这一目标：各个基础能力模块尽量通过 ModuleKit 或 ModuleUtil 提供静态的能力操作，以及 @Inject 注入式的能力操作。修改模块时，同时考虑实现本身是否简洁，以及公共 API 是否让应用表达更直接；不要将模块内部的复杂性转移成应用中的样板代码，也不要建立超过三层的机构体系。

理解框架可查阅 [Aifei 官方文档](https://aifei.cn/doc)。工作区包含 Aifei 源码时，可先阅读其 README 与相关模块；使用 API 仍以本仓库和 `pom.xml` 对应版本的依赖源码为准，不能直接照搬官网示例或 JFinal 的旧 API。源码中的设计注释也是重要依据；注释、示例与实现不一致时，区分设计意图和当前行为，核实后再修改，不把过时说明写成承诺。

## 极简设计

完整准则（总纲与定位、极简设计、代码组织与简洁准则、交付前复核与打磨）见 [docs/极简设计准则.md](docs/极简设计准则.md)；以下为面向改代码场景的摘要，模块文档按各自场景展开模块化要点并链接全文。

**从使用者出发，直指目标，用最少的概念、最自然的表达，让事情本该有多简单，就有多简单。**

1. **先想怎么用，再想怎么实现。** 假如我是使用者，要做成什么事？手里已经有什么？希望直接得到什么？设计界面，先走一遍最自然的操作。设计接口、类和方法，先写出自己最想写的那几行调用代码，再从用法反推职责、名称、参数和返回值。
2. **直指目标。** 让使用者直接表达意图，无需了解内部的实现步骤。每多一步操作、一个参数或一份状态，都要追问它解决了什么问题。若问题是设计本身带来的，先看能否换个设计，让问题根本不出现。
3. **让正确的用法最自然。** 名称贴近使用者的说法，操作和参数的顺序符合使用者的思路。学会一种用法，就能推知同类用法。能从上下文确定的值，无需重复提供。默认行为要清楚，使用者的明确选择要保留。
4. **用最少的概念建立模型。** 把几种实际用法放在一起，找出共同点，让特殊用法只需补充真正的差异。优先组合已有概念，用尽量少的规则涵盖这些用法。试着逐个删去概念，直到再少一个就说不清某项需求，或无法保证某条必要的规则。使用者必须记住的参数组合、调用顺序和隐含约定也要算进去。

## 极简代码准则

- 先找到问题所属的职责，再做最小而完整的修改。能在现有方法中清楚表达，就不新增一层抽象。
- 抽象必须减少实际复杂度。不要为一个实现配接口、为一次调用配工厂、为假想需求配策略体系，也不要仅为缩短方法而拆碎连续逻辑。
- 主流程按阅读顺序展开。先处理不满足条件的分支，再直写正常路径；避免深层嵌套、双重否定、晦涩三元表达式和无必要的 Stream 链。
- 名称准确，代码自解释。保持相邻代码的缩进、命名、链式调用与可见性习惯，不顺手全库格式化。
- 复用已有能力，删除真正的重复。几行直白代码优于一套需要追踪跳转的“通用方案”，但不要复制协议规则形成多个真相来源。
- 健壮性来自清楚的契约和边界处理。校验外部输入，内部保持不变量；不要处处判空、吞异常或返回默认成功来掩盖错误。
- 只为真实需求增加配置、依赖、缓存和异步机制。已有固定约定优先直接表达，不把每个常量都变成配置项。
- 热路径保持克制：延迟解析、按需创建对象、避免重复反射和数据转换。性能改动要有依据，不照抄注释中的历史性能数字作为测量结论。
- 注释解释设计原因、契约、取舍和容易踩的坑，不复述代码。不删除仍有价值的设计说明，也不把所有历史注释都当成必须延续的行为。
- 公共 API 的成本包括 IDE 提示噪音、误用可能和兼容负担。优先小而好用的接口，不为“完整性”补齐无用重载、getter 或 setter。

## 交付前复核与打磨

每次开发交付前，必须按 [docs/极简设计准则.md](docs/极简设计准则.md) 第四章复核、打磨并验证最终实现；按变更影响和风险决定复核深度，不设固定轮数：

- **维护者视角**：对照需求检查变更，结合 `git diff` 重读完整代码与调用链；检查职责归属、结构与协作必要性、调用方是否依赖内部细节，避免理解一个操作反复跨函数跨文件。
- **职责边界**：后端从 Action 入口核对校验、查询、写入与结果处理，以及事务范围、并发保护、失败回滚与提交后动作；前端对照模板与 `setup()` 核对状态归属与协作，拆分/合并后完整操作应更易读懂。
- **使用者视角**：回到实际界面或调用处，检查能否直接看出要做什么、会得到什么；核对主流程、退出条件、状态变化与失败 / 取消 / 重试 / 连续操作 / 异步等待期间的切换与清理。
- **独立审查**：涉及核心架构、共享能力、跨模块协作、复杂状态、权限、事务或数据一致性时，可请未参与实现的 Agent 独立审查；主 Agent 负责核实意见、决定取舍并完成修改与验证。
- **主动改进**：依据明确、有实质收益的改进直接落实并复核；清理本次变更废弃的代码与资源，同步必要文档；不扩大需求或进行无关重构。

## 适用范围与文档分工

- 本仓库是多个 aifei 生态组件集合。根 `pom.xml` 兼作 **BOM + reactor 聚合器**：`dependencyManagement` 统一管理依赖版本，`<modules>` 列出全部 33 个模块；子模块不设 parent，各自 import 根 BOM（`<aifei.eco.bom.version>`）。
- 构建顺序：**先 `mvn -N install` 安装根 BOM**，之后可 `mvn clean verify` 全量 reactor 构建，或进入模块目录单独构建。BOM 必须先 release 发布，子模块才能发布；14 个 `*-demo` 不发布。
- 文档分工固定，不得混用：
  - `README.md`：面向使用者（怎么装、怎么用、怎么配）。
  - `docs/design.md`：面向设计者与实现者（契约、决策、验收），是**事实来源**。
  - `docs/testing.md`（模块存在时）：面向实现者（测试策略与用例清单）。
  - 模块 `AGENTS.md`：面向开发代理与贡献者（该模块改代码前必须遵守什么、怎么验证）。
  - 本文件：面向开发代理与贡献者（**所有模块**必须共同遵守的底线）。
- 跨模块的**术语必须一致**（实例名 / 缓存名 / 命名空间 / 物理 key / 资源名 / 消息与事件类型等），不得各模块各写一套叫法。
- 条款须区分两类并标注清楚：**冻结契约**（已发布、不得变更）与**可自主演进**。

### 模块文档的极简内容（所有模块必须遵守）

每个模块（库模块与 `*-demo` 示例工程）的文档都必须包含结合本模块的「极简内容」，不照抄通用条文，并在文末链接完整准则 `docs/极简设计准则.md`：

- **库模块**：`README.md` 含 `## 极简设计`（面向使用者：本模块如何以最少概念满足需求、刻意不做什么）；`docs/design.md` 含 `## 极简设计取舍`（面向设计者：公共面规模、刻意不引入的概念 / 抽象 / 配置、规则唯一定义点）；`AGENTS.md` 含 `## 极简约束`（面向贡献者：改代码时不可突破的极简红线）。
- **示例工程**：`README.md` 含 `## 极简设计`（最小装配、示例代码一眼可仿、不反向要求库扩 API）；有设计文档的（`docs/design.md` 等）含 `## 极简设计取舍`。
- 极简内容必须与模块当前实现一致，随功能变更同步；**新增模块（含示例工程）缺少上述内容不得合并、不得计入交付**。

### README 结构（面向使用者，由浅入深）

所有模块的 `README.md` 一律按**用户视角、由浅入深**递进组织，不得按「实现分层 / 设计章节」的顺序罗列：

1. **定位与场景**：解决什么问题、适合与不适合什么（3–5 行）。
2. **5 分钟快速开始**：最小可运行闭环（加依赖 → 最少配置 → 装配 → 一个可观测结果），默认走零外部依赖路径。
3. **常用用法**：日常 80% 场景（取用方式、典型 API、最常见配置），保持「复制即可用」。
4. **深入使用**：按需切换 / 扩展的用法（换后端、多实例），**一律以业务场景驱动**——每个场景先写业务问题，再给该场景的配置，再给发送端与消费端的业务代码，最后只列「会影响这段业务」的语义差异；不得按后端 / 配置项平铺罗列。
5. **高级使用**：扩展点、定制、与框架的深度集成。
6. **注意事项与技术难点**：踩坑清单、启动期与运行期失败位置、幂等与重复、凭据与证书、容量与性能边界。
7. **参考**：配置键总表、异常对照、常见问题、文档索引。

约束：

- 前 3 节必须让新用户**不读源码、不读 `docs/design.md`** 即可跑通；契约细节与决策理由留在 `docs/design.md`，README 只给结论与指针。
- 顺序不得倒置：**不得**把「注意事项 / 技术难点」放在快速开始之前，也**不得**把高级用法置于常用用法之前。
- 同一事实只写一处，其余位置用锚点链接指向，避免两处各自漂移。
- 内部实现术语（注册表、总线、唯一定义点等）不得出现在前 3 节。
- **「深入使用」以业务场景为小节单位**：标题写场景（如「下单后异步履约」「行为埋点供实时与归档共用」），不写实现（如「RocketMQ 小节」「RabbitMQ 小节」）；每个场景必须给出**可运行的业务代码**（发送端 + 消费端），而不是只有配置片段。
- **跨后端能力必须体现「业务代码不变」**：同一能力换后端时，业务代码保持同一套写法，只有配置项与客户端依赖不同——这是 README 要传达的核心结论，示例必须能证明它。
- **示例命名必须是业务视角**（`OrderService.placeOrder` / `InventoryConsumer` 之类），不得出现 `foo` / `bar` / `test` 等无业务含义的命名；序列化、去重、对账等业务侧职责用占位调用表达，不得暗示模块提供这些工具类。
- **适用范围**：新增模块与发生重大改版的模块必须按本结构组织；存量模块在下次功能改版时对齐，不要求为对齐结构而单独重写文档。

## 开发前提

- 改代码前必须先读**该模块**的 `docs/design.md` 与其 `AGENTS.md`。
- 需求与现有设计冲突时，**先明确并更新设计决策，再改代码**。
- **未经设计决策**，不得自行确定契约类行为：空值语义、过期语义、序列化格式、异常类型与消息、key 命名规则、资源名规则、模式分流条件、失败策略等。
- 未经设计决策，不得新增或扩大公共 API 面。
- **版本纪律（SNAPSHOT 不升位）**：全部模块源码主线保持 `x.y.z-SNAPSHOT`；已发布的 `aifei-cache:1.1.0` 为**冻结基线**，源码主线为 `1.2.0-SNAPSHOT`。SNAPSHOT 未定版阶段不适用升位，以本节条款为准。以下五条为强制口径：
  - ① `-SNAPSHOT` 表示未定版；SNAPSHOT 阶段功能新增 / 缺陷修复 / 重构 / 文档与门禁调整一律不提升版本号（含 minor / patch），保持原 `<version>`，不得把 `1.0.0-SNAPSHOT` 改成 `1.1.0-SNAPSHOT`。
  - ② `CHANGELOG.md` 当前条目标题与正文坐标必须与 pom `<version>` 一致；SNAPSHOT 阶段变更写入同一条目，不新建更高版本条目。
  - ③ 跨模块依赖 SNAPSHOT 模块时，依赖 `<version>` 必须与被引模块 pom 当前版本一致；SNAPSHOT 期间不因被依赖模块变更而升位。
  - ④ 只有用户明确授权正式发布、去掉 SNAPSHOT 时，才按语义化版本递增并走发布关卡。
  - ⑤ 与用户当次明确指示冲突时，以用户指示为准。
  - 细则见 `.codebuddy/rules/engineering-standards.md` §7「版本纪律（SNAPSHOT 不升位）」（该文件当前被 gitignore，仅作本地 Supplement）。

## 硬性约束

### 技术基线

- 代码、依赖与 API 必须兼容 **Java 8**：`source` / `target` 均为 `1.8`，主 JAR 内全部 class 的 major version 必须为 52。
- 不得使用 Java 8 之后才有的**语法**：`var`、`record`、`switch` 表达式、text block（`"""`）、`sealed`、pattern matching。
- 不得使用 Java 8 之后才有的 **API**：如 `List.of` / `Map.of` 等 Java 9+ 集合工厂方法、`Optional.orElseThrow()` 无参版等。
- 源码编码 **UTF-8**；缩进 4 空格。
- 第三方依赖一律 `optional` 或 `provided`：不向下游传递，由消费方按需自带。
- **已登记的 `compile` 例外**（模块须先在自身 `docs/design.md` 作出设计决策，并在此登记后方可落地）：
  - `aifei-oss` 的 `org.dromara.x-file-storage:x-file-storage-core` 为 `compile`——它是该模块的实现内核，脱离它门面无任何功能，标 `optional` 只会迫使消费方重复声明；理由见 `aifei-oss/docs/design.md` §3.2。
  - `aifei-sa-token` 的 `cn.dev33:sa-token-core` 为 `compile`——公共 API 签名直接暴露其类型（`StpInterface` / `SaTokenDao` 等），插件与上下文桥接也以内核实现为前提，标 `optional` 会让消费方被迫重复声明且编译期缺类型；理由见 `aifei-sa-token/docs/design.md` §3.3。
  - `aifei-job` 的 `org.quartz-scheduler:quartz` 为 `compile`——cron 表达式校验与下次触发计算依赖其 `CronExpression`，是本模块的实现内核（非 Quartz 调度运行时，`Scheduler` / `JobStore` / `Trigger` 均不用），标 `optional` 只会迫使消费方重复声明；理由见 `aifei-job/docs/design.md` §10。
  - `aifei-job` 的 `org.slf4j:slf4j-api` 为 `compile`——Quartz 内部日志门面，排掉会导致类加载失败，故显式直接声明（不靠 Quartz 传递，避免 Quartz 变动后门面消失）；本模块自身零 `org.slf4j.*` 引用（门禁断言）；理由同上。
  - `aifei-sentinel` 的 `com.alibaba.csp:sentinel-core` / `sentinel-parameter-flow-control` / `sentinel-datasource-extension` 为 `compile`（随 SDK 传递）——三者是 Sentinel 治理能力的实现内核（埋点、热点参数限流、规则文件热读），标 `optional` 只会迫使消费方重复声明；`sentinel-transport-simple-http` 仍为 `provided + optional`；理由见 `aifei-sentinel/docs/design.md` §3.3。
  **新增例外一律须先在此登记**，不得由模块文档单方面声明。
- **已登记的第三方许可证留痕**（下列依赖仍为 `optional` / `provided`，**不属**上面的 `compile` 例外；compile 例外清单不变，登记目的是合规追溯与版本变更时同步声明）：
  - `aifei-email` 的唯一实现内核 `org.dromara.sms4j:sms4j-Email-core:3.3.6`（Apache-2.0）为 **`optional`**（不向下游传递）；其传递依赖 `com.sun.mail:javax.mail:1.6.2`（JavaMail）与 `javax.activation` / `com.sun.activation:javax.activation` 的许可证为 **CDDL 1.1 + GPL 2.0 with Classpath Exception**，**法务已确认 CPE（Classpath Exception）豁免可接受**。声明落地在 `aifei-email/LICENSE` / `aifei-email/NOTICE` / `aifei-email/README.md` 三处；登记依据见 `aifei-email/docs/design.md` §10。升级内核版本或新增传递依赖时须同步更新这三处声明。
- 公共 API 一律**极简、实现无关**：不得暴露 Caffeine、Jedis、Fury、okhttp、jackson 等具体实现类型或框架内部类型；使用者代码只依赖接口，通过 `@Inject` 注入实现。
- **已登记的公共面框架类型例外**（须先在此登记，模块文档不得单方面声明）：
  - `aifei-trace` 的 `TraceLog` / `TraceLogFactory` 暴露 `cn.aifei.log.Log` / `cn.aifei.log.LogFactory`——日志门面接口即框架公共契约，包装实现收进 `internal` 会使使用方 `settings.setLogFactory(new TraceLogFactory(...))` 这一核心用法失效；`web.TraceHandler` / `web.TraceIdExtractor` 暴露 `cn.aifei.core.Handler` / `Input` / `Output`——Web 接入点即 Handler 链成员，必须可被使用方 `addHandler` 进链；理由见 `aifei-trace/docs/design.md` §5。
  - `aifei-i18n` 的 `web.I18nHandler` / `web.LocaleExtractor` 暴露 `cn.aifei.core.Handler` / `Input` / `Output`——Web 接入点即 Handler 链成员，必须可被使用方 `addHandler` 进链（与 `aifei-trace` 同构）；理由见 `aifei-i18n/docs/design.md` §4 的 `web.I18nHandler` 条目。
- **已登记的公共面第三方类型例外**（属「公共 API 不得暴露第三方类型」的同级例外，须先在此登记，模块文档不得单方面声明）：
  - `aifei-ijpay` 的公共面（`cn.hg.aifei.ijpay` / `cn.hg.aifei.ijpay.client` / `cn.hg.aifei.ijpay.spi`）允许出现**登记白名单内**的第三方类型——例外类型范围：IJPay 透传入口类型（`com.ijpay.core.IJPayHttpResponse`、`com.ijpay.xpay.PayUrl`、`com.ijpay.fuiyou.enums.FuiYouApiEnum`）与 IJPay 交易方法签名必然带出的渠道模型类型（`com.alipay.v3.*` 的 6 个交易入参/响应模型 + `ApiException`、`com.alipay.api.*` 的 6 个交易入参/响应模型 + 2 个页面下单模型 + `AlipayApiException`、`com.stripe.*` 的 `PaymentIntentCreateParams` / `PaymentIntent` / `RefundCreateParams` / `Refund` / `StripeException`），合计 24 项（逐项清单见 `aifei-ijpay/docs/design.md` §4.1）；理由：**用户裁决「公共 API 透传 IJPay 原生 API」**——交易入参与返回值即 IJPay 原生模型，模块不建交易结果值对象、不做结果映射与金额换算，透传必然让上述类型进入公共签名。
  - **被改写的门禁条目与口径**：`aifei-ijpay` 的公共面第三方类型断言由「公共面零第三方类型」改写为「公共面第三方类型集合**精确等于** 24 项登记白名单（集合相等，不得前缀放行）」；`cn.aifei.*` 在公共面仍为零、`java.util.function.*` 仍为零、`extends/implements com.*` 仍禁止，其余门禁（公共面自有类型名单精确、包边界、Java 8 字节码、依赖 discipline、单测零外网、无进程级全局状态）**一条不放宽**；不得以「透传」为由放宽依赖 scope、引入进程级全局 SDK 配置 / 线程绑定，或让业务代码依赖模块内部实现。理由与调用边界见 `aifei-ijpay/docs/design.md` §4、§2.5。
  - **已登记的进程级全局配置例外（用户裁决方案 B）**：除 `aifei-ijpay` 的 `paypal` 通道在 `internal/channels/PaypalChannel.java` 中登记调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig` 外，不引入进程级全局 SDK 配置 / 线程绑定；`paypal` 通道不得使用 `setThreadLocalApiConfig` / `setThreadLocalClientId`，其余通道与主源码其余文件仍为零进程级全局配置（`A-03` 口径见 `aifei-ijpay/docs/design.md` §9）。
- **缓存 / Redis 出口基线**：**跨实例 / 公共缓存**与 Redis 场景一律优先自研库 `aifei-cache`，不得直接引入 Jedis / Redisson / Lettuce / Spring Data Redis（`aifei-cache` 自身的实现内核除外）。
- **内部内存缓存不受上一条约束**：模块内部为消除重复计算而使用的**进程内内存缓存**（如反射元数据 / 方法注解解析结果缓存、静态常量映射、`ClassValue` / `ConcurrentHashMap` 等纯 JDK 结构）属实现细节，**不属于**「缓存 / Redis 出口基线」的管辖范围，**应按需保留使用**，不得以「不加缓存」为由一并禁用。此类缓存须满足：不引入外部依赖、不改变公共行为、随对象 / 类生命周期正确回收（优先 `ClassValue` 等可随类卸载回收的结构，避免静态容器强引用 `Class` / `Method` 阻塞卸载）。
- **已登记的 Redis 出口例外**（模块须先在此登记，模块文档不得单方面声明；除此之外 Redis 场景仍一律优先 `aifei-cache`）：
  - `aifei-mq` 的 `redisstream` 后端使用 `redis.clients:jedis:8.0.1` 直连 Redis，**不经过 `aifei-cache`**——Redis Streams 的 stream / consumer-group / `XREADGROUP` 语义超出 `aifei-cache` 的 Cache / Counter 抽象，无法经其门面表达；该后端标注**实验性、未真机验证**，随包提供但不承诺运行期语义；理由见 `aifei-mq/docs/design.md` §4.10 / §9。
- 不得引入模块 `AGENTS.md` 明确禁止的依赖，也不得为绕开约束而引入等价替身。

### 命名约定（类型后缀语义）

- **`XxxUtil`：无状态工具类**——只提供 `public static` 方法，结果仅由入参决定，不依赖运行期装配（容器 / 注册表 / 连接 / 配置），任何时刻调用都成立。
- **`XxxKit`：有状态门面**——等价于传统 Java 习惯里的 `XxxManager`：面向**有生命周期**的运行期对象，取用前依赖装配入口已完成（`Plugin.start()`），取用后与实例生命周期绑定，未装配 / 已停止时调用即失败。它可以仍是 `final` + 私有构造的纯静态形态——**「有状态」指它操作的对象有状态，不要求它自身持有实例字段**。
- **无 `Plugin` 装配生命周期的模块**：操作进程内全局开关、注册表或进程内存储的门面同样用 `Kit`（如 `aifei-tools` 的 `IpKit` / `CaptchaKit` / `MaskKit`）；`Util` 仍只限纯函数。
- **判定口径**：去掉入参就产不出结果的 → `XxxUtil`；需要先从注册表 / 容器（含进程内全局状态）取到实例或状态才能干活的 → `XxxKit`。
- **接口、实现类与值对象不适用本条**，按 Java 习惯用名词性后缀：接口用 `XxxClient`（如 `HttpClient`），实现类冠以实现前缀（如 `JdkHttpClient`）。
- **值对象访问器默认不带 `get` 前缀**（如 `locale()` / `dir()` / `name()` / `size()`）；JavaBean `getXxx()` 仅用于兼容既有类型与已声明的差异（如 OSS 值对象）。
- **boolean 读取统一 `isXxx()`**（如 `isOpen()` / `isStarted()`），存量冻结类型与已声明差异除外；新代码一律遵循。
- **取已装配主实例统一用 `use()` / `use(name)`**（如 `CacheKit.use()`、`ProducerKit.use(name)`）；存量非 `use` 入口（如 `defaultClient()`）按模块改造或登记为已声明差异。
- 不得另立 `XxxHelper` / `XxxSupport` / `XxxTool` 等语义重叠的后缀；「按名取实例」的注册表本身用 `XxxManager`，且必须放在 `internal`。
- 本条不改变既有分层约束：`XxxKit` 允许有状态**不等于**放宽「provider 必须无状态」与「`Cache` / `Counter` 接口不得声明 static」——后两者约束实现类与接口，本条只约束门面后缀。

### 契约与数据格式

- 已发布的**数据格式 / 协议格式**不得更改：序列化字节格式、物理 key 与缓存键格式、空值哨兵类型、协议字面量、报文布局、签名串格式等。此类改动会导致跨版本或跨实例不互通。确需改动时，先在 `docs/design.md` 记录决策，再补齐固定向量用例后实施。
- **每类规则只允许一个唯一定义点**：校验规则、配置域常量、物理 key 拼装、编解码、白名单、唯一名判定等，实现类**不得复制**；转发层只做转发并指向定义点。
- 同一接口的**多个实现**必须遵循**共同的契约底线**（公共类型、关键行为与异常分类保持一致），但**允许存在因后端 / 实现差异而必然不同的行为**；此类差异**必须在该模块 `docs/design.md` 中逐项列明**（分别给出「共同底线」与「允许差异」两份清单），不得只在实现内默默不同。**单实现模块不适用本条。**
- 冻结契约的判定规则与异常消息若要变更，必须先更新测试断言。

### 结构分层

- 分层边界由**架构门禁测试**断言（禁止包引用、`cn.aifei.core.*` 仅限接入层等）。不得删除、放宽或绕过门禁断言来"兼容"错误用法；具体边界与白名单见各模块 `AGENTS.md`。
- 新增公共类型、跨层引用、基类边界，均须先过设计决策。

## 注释规范

- 语言一律**简体中文**。保留英文原文的只有：javadoc 标签名（`@param` / `@return` / `@throws`）、代码标识符、配置键名、协议字面量与异常消息。
- 公共类型与公共成员**必须**书写 javadoc，并写全 `@param` / `@return` / `@throws`；非自明处不得省略。
- 只在代码无法表达「为什么」时书写注释：不复述下一行代码，不写行尾注释，不留被注释掉的死代码。
- 注释必须与当前实现一致；同一说明只保留一处，转发层只写摘要并指向唯一定义点，不得两处各自漂移。
- **注释只写最终事实，不写设计过程**：不得出现设计/需求/测试过程留下的标记、过程与结果。具体包括——指向内部文档的章节引用（`设计 §X`、`docs/design.md §X`、`testing.md §X`、`测试策略 §X`）；内部追踪编号（`AC-xx` / `G-xx` / `T-xx` / `PV-xx` / `Dxx` / `Qxx` / `§8-Fx` 等，含方法级 javadoc 前缀）；角色署名（「由 XX 工程师产出」「测试工程师 XX」）；过程状态与结论留痕（`QA 自修`、`本轮优化`、`前置实证`、`实现期偏离`、`用户裁决`、`实测结论`、`待主理人回写`、`原 N + 追加 M`）。
- **删除过程内容后必须自包含**：删引用/编号时保留其承载的技术事实并改为客观陈述，不留以冒号、顿号开头的残句；只有编号、无技术文字的注释整行删除；不得破坏 javadoc 标签与配对（`@param` / `@return` / `@throws` / `{@link}` / `<p>` / `</p>`）。
- **允许保留**：RFC 等外部标准条款号（`RFC 8018 §5.2`）、技术事实、行为语义、对外能力边界（`本期不支持` / `v1 不提供`），以及业务语义中的「追加」「本次调用/本次尝试/本次扫描」。
- **文件头版权块属归属信息，不得改写或统一。**


### 包名与版权

- 模块包名统一以 `cn.hg.aifei.<module>` 开头；新增子包不得脱离该前缀。
- 原创 Java 文件（非导入或复制）必须在文件头使用统一版权声明：
  ```java
  /*
   * Copyright 2014-2026 糊搞 (3722711@qq.com)
   *
   * https://gitee.com/gollyhu
   */
  ```
- 导入或复制的 Java 文件保留其原有版权块，不强行统一；本模块既有历史版权块（第三方归属）为既有事实，不在本次调整范围内回溯改写。

### 官方源码同步（仅示例工程 `*-demo`）

- 示例工程允许从官方仓库 `jfinal/aifei-eco` 的 `aifei-demo/src/main/java/cn/aifei/demo/common` 同步 Java 源码，这是「包名统一以 `cn.hg.aifei.<module>` 开头」的**唯一例外**；发布型模块不得据此例外引入 `cn.aifei.demo.*`。
- 同步时**类内容逐字照抄**：文件头版权块（詹波 / aifei.cn）、原始缩进（官方为混合缩进，如 `ContentType.java` 用 TAB）、代码逻辑与注释均不得改写、本地化或重新排版。**唯一允许且必须做的改写是包名本地化**：
  - HIO（`common/arch/**`）→ `package cn.aifei.eco.arch;`（14 个 demo 统一；2026-12 由官方 `cn.aifei.demo.common.arch` 收敛而来）
  - db 生成器（`common/Generator.java`）→ `package cn.aifei.<module>.common;`（如 `aifei-mq-demo` 落 `cn.aifei.mq.common`），同时其内部 `basePackage` 变量同步改为 `cn.aifei.<module>.common.db`
- 同步文件必须落在与 `package` 声明一致的目录（`src/main/java/cn/aifei/eco/arch/...`、`src/main/java/cn/aifei/<module>/common/`）；被替换的旧本地实现包随之删除，不得两套并存。
- 同步范围：`common/arch/**` 全部 Java 与 `common/Generator.java`；`common/db/**` 与 `common/AppConfig.java` 不入库——需要模型时用 `Generator` 生成，装配类由本地 `DemoAppConfig` 自行承担。
- 适配只能发生在本地装配层与业务代码（改 `import`、改构造调用等）；**除上述包名改写外，不得反向修改同步文件**以迁就本地。
- 同步后必须在模块目录内实测编译通过（`mvn clean compile`），并在提交说明中标注官方来源。

### 示例工程入口与启停约定（仅示例工程 `*-demo`）

- 每个示例工程必须在根路径提供跳转入口：`demo/service/RootPageService`（`@Path("/")`，`index()` 返回 `Out.of().view("/demo/redirect.html")`）+ `webapp/view/demo/redirect.html`（`<meta http-equiv="refresh" content="0;url=<演示页路径>">`）。启动后打开 `http://localhost:<port>/` 即自动进入演示页，不要求用户记演示页路径；根路径不得返回「资源不存在」。
- 启停脚本双平台对等：Windows 用 `start-demo.bat` / `stop-demo.bat`，Linux 与 macOS 用 `start-demo.sh` / `stop-demo.sh`。两侧的端口、host 绑定、`-Ddemo.config`、classpath 前缀、主类必须逐项等价；新增变体脚本（如号段模式、Dashboard 模式）同样补齐两侧。

## 构建与验证

- 构建、测试可在仓库根执行 reactor（`mvn clean verify`，需先 `mvn -N install` 安装 BOM），也可在模块目录内单独执行；部分门禁测试依赖模块根相对路径 `src/main/java`，逐模块执行时须在该模块目录内进行。
- 提交前模块验证必须 **0 failure / 0 error**；具体命令与严格度以该模块 `AGENTS.md` 为准。
- **公共接口 + 多实现**的模块必须先写**契约测试基类**，各实现继承运行。
- 已修复的缺陷必须固化为**回归测试**；测试须独立且幂等。
- 依赖外部服务（如 Redis）的集成测试**默认关闭**；一旦开启，连不上必须使测试失败，不得静默跳过。
- 涉及公共行为的改动必须同步 `docs/design.md` 与 `README.md`，其他相关文档按模块 `AGENTS.md` 的要求同步。

## 批量改写与脚本约定

- 批量改写一律用**一次性脚本**：整文件读入内存 → 逐处断言命中次数 → 全部通过才单次写回。**不得对同一文件并发多次编辑**（后写覆盖先写，工具仍逐个报成功）。
- 优先用 Python；脚本与中间产物放临时目录，不留在仓库里；构建日志不得重定向进 `target/`。
- **保持文件原有行尾**：工作区文本文件为 CRLF（`core.autocrlf=true`），脚本按字节读写，不得归一成 LF。
- 在 PowerShell 下：脚本正文只用 ASCII（无 BOM 的 `.ps1` 按 GBK 解码，中文会乱码并吞掉换行）；`-D` 形式的 Maven 参数要整体加引号，否则会在冒号处被切断。

## 安全与提交

- 不得提交：构建产物、IDE 文件、日志、凭据、签名密钥、数据库 URL、发布 token（凭据一律留在仓库之外）。
- 提交信息用 Conventional Commit 风格（短祈使句 + 类型，如 `fix:` / `refactor:` / `docs:`）；生态模块可用中文动宾短句（如 `修复任务列表查询`）。公共 API 变更须说明**兼容性影响**。
- 提交前 `git status` 不得有「已暂存但工作区已删」（`AD`）的残留。
- 当日工作日志追加到仓库根的协作记忆目录（`YYYY-MM-DD.md`，追加式）；该目录属项目数据，不得删除。

## 提交前检查清单

- [ ] 已在模块目录执行该模块 `AGENTS.md` 指定的验证命令，且 0 failure / 0 error。
- [ ] 未引入 Java 8 之后才有的语法 / API；未新增未声明 `optional` 或 `provided` 的第三方依赖（本文件已登记的 `compile` 例外除外）。
- [ ] 未改动已发布的冻结契约与数据格式；如确需改动，已先在 `docs/design.md` 记录决策并补齐固定向量用例。
- [ ] 每类规则仍只有唯一定义点，实现类未复制规则；多实现模块已遵循共同契约底线，允许差异已在模块 `docs/design.md` 逐项列明（单实现模块不适用）。
- [ ] 架构门禁测试未被放宽；公共 API 未暴露具体实现类型。
- [ ] 公共行为变化已同步 `docs/design.md` 与 `README.md`（及其他相关文档），并有测试覆盖。
- [ ] 本模块文档已包含与本模块实现一致的「极简」内容（库模块：README `## 极简设计` / `docs/design.md` `## 极简设计取舍` / `AGENTS.md` `## 极简约束`；示例工程：README `## 极简设计` 与设计文档 `## 极简设计取舍`），并链接 `docs/极简设计准则.md`。
- [ ] 新增/改动的注释符合「注释规范」，文件头版权块未被改写。
- [ ] 新增类型的后缀符合「命名约定」：无状态工具类用 `Util`，有状态门面用 `Kit`。
- [ ] `git status` 无 `AD` 残留；未提交构建产物、IDE 文件、日志与凭据。
- [ ] 当日工作日志已追加到仓库根的协作记忆目录。
