# aifei-eco-modules 极简设计评审与改造探索

- 评审日期：2026-12-16
- 评审范围：33 个模块（19 个库模块 + 14 个示例工程），逐模块阅读 README、`docs/design.md`、公共类型与关键实现
- 评审基准：根 `AGENTS.md` 新增的「面向 AI Coding 的设计目标」「极简设计」「极简代码准则」，以及既有硬约束（Java 8、冻结契约、门禁、命名约定、注释规范等）
- 评审方式：只读静态评审，未修改任何代码、未执行构建；「零引用 / 未使用」结论经全仓（main / test / demo）grep 核对。行号为评审时工作区行号
- 口径：`A` 极简 / `B` 良好 / `C` 可精简 / `D` 偏重；四轴为「概念模型 / 公共 API / 结构层级 / 代码写法」，各 1–5 分（5 为最好）

> 说明：本报告是「可能性探索」与改造候选清单，不是立即施工单。凡涉及公共 API、门禁断言、冻结契约的条目，均需先走设计决策（先改 `docs/design.md`，再改代码与测试）。

---

## 1. 总体结论

1. **19 个库模块整体底子不差**：多数模块的公共面克制、文档体系（README / design / AGENTS）清晰、异常类型统一。评级分布：`A` 2 个（sentinel、tools）、`B` 9 个（lock、id、trace、http、sa-token、excel、oss、job、email）、`C` 8 个（cache、websocket、mq、weixin、pay、i18n、audit、sms）。
2. **问题不在「代码脏」，而在四类结构性浪费**：
   - **历史/假想抽象未回收**：单一实现配 SPI/抽象骨架、预留「未来扩展」字段与常量（websocket 的 `backendType` + `Abstract*`、mq 的 Provider/ServiceLoader、email 的 `MailProvider`、pay 的 `wxpay` 幽灵通道、sms 的 `SmsMessage`）。
   - **共同规则在多处复制**：mq 7 个后端各写一份订阅表/派发/配置解析；http 头名大小写查找三份；weixin `JdkHttpClient` 三段连接逻辑重复；pay 两套交易客户端校验重复。
   - **公共 API 过载**：同一操作多重载/双入口/哨兵约定（cache 45 个门面镜像方法、audit 8 个 `record` 重载 + 两套事件访问器、weixin 72 个公共类型 / 约 285 个公共方法、sms 的 `LinkedHashMap` 签名）。
   - **示例工程层叠重复**：6 份 5 个版本的 `ConsoleLog`、三套参数绑定写法、两套错误码口径、7 份零引用的 `CorsHandler`，以及 email/sms demo 用 split-package / 反射调 internal 的「黑魔法」。
3. **一份顺带发现的正确性问题**（非极简议题但优先级最高）：`aifei-sms` 把 `SmsClients.defaultClient()` 具体对象注册进 `AopKit` 单例，`stop() → start()` 换配置后 `@Inject SmsClient` 仍指向旧发送器（旧凭据/旧厂商），且并发 start 有重复注册竞态；`aifei-email` 已用 `DefaultMailClientProxy` 解决同一问题（SMS-1）。
4. **改造潜力最大的 6 个模块**：`aifei-mq`（约 500 行重复 + 9 个空壳类可去）、`aifei-audit`（公共面重构可删约 300 行 + 6 个公共嵌套类型）、`aifei-weixin`（公共面治理）、`aifei-pay`（幽灵通道与伪 Handler）、`aifei-websocket`（多后端遗留）、`aifei-demo` 群（ConsoleLog 约 1400 行 + CorsHandler 约 1176 行死代码）。

### 最值得优先做的 10 件事（按价值/风险排序）

| # | 改造 | 模块 | 类型 | 预期收益 |
|---|---|---|---|---|
| 1 | `@Inject SmsClient` 改用动态委托代理 | sms | 正确性 + 对齐 email | 修复换配置后仍用旧凭据的真实缺陷 |
| 2 | 7 后端订阅/派发/关闭校验收敛为 `LocalSubscriptions`，配置读取上收 `MqConfig` | mq | 纯内部 | 约 -500 行，7 份共同底线回到单一定义点 |
| 3 | 删除 `MqProvider/Registry` SPI 空壳，改内部工厂表 | mq | 内部 + 门禁同步 | -9 类 -1 资源，去反射与 ServiceLoader |
| 4 | 公共面重构：8 重载→4，两套访问器→一套，隐藏 6 个分组类型 | audit | 公共 API（SNAPSHOT） | `AuditEvent` 约 -300 行，公共嵌套类型 -6 |
| 5 | 拆 `backendType`/`WebSocketBackend` 与单实现 `Abstract*` 骨架 | websocket | 内部 + 公共 API | -2 抽象类 -1 接口，回调链 4 跳→2 跳 |
| 6 | 删 `wxpay` 幽灵通道；`PayHandler`/`PayIo` 二选一；`PayKit` 去支付宝域名常量 | pay | 公共 API + 内部 | 去假概念，配置错误启动期暴露 |
| 7 | 删 `SaAnnotationInterceptor`（与 `SaTokenInterceptor` 重复）；`SaTokenInterceptor` 兼做注解校验 | sa-token | 公共 API（SNAPSHOT） | -1 公共类型 -1 条误用规则 |
| 8 | demo `ConsoleLog` 统一最小版；清理 `CorsHandler` 等零引用同步件差异（走官方同步源决策） | 14 demo | 示例层 | 自写约 -1400 行；零引用死代码约 -1176 行 |
| 9 | `CacheKit/CounterKit` 取用改无锁只读快照 + 删不可达 `register`/死代码 | cache | 纯内部 | 热路径去全局锁与 O(n) 校验，零 API 变化 |
| 10 | 确定性清理：`HttpGzip` 直用 JDK、`OssStorageFactory` 零引用方法、`Excel` rows 校验去重、`JobStore` 合一、`DirectiveSupport` 包私有改名、`TraceContext` 双入口收敛 | http / oss / excel / job / i18n / trace / tools | 混合 | 逐项小改，合计概念与代码量均下降 |

---

## 2. 评审基准（操作化）

把新增三节转成可核对的检查问题：

| 维度 | 检查问题 |
|---|---|
| 先想怎么用 | 写出调用方最想写的 2–4 行代码，与现有 API 对照；别扭处是否由 API 形状造成？ |
| 直指目标 | 每多一步操作/参数/状态，解决了什么问题？是否为设计自造的麻烦？ |
| 正确用法最自然 | 名称是否贴近使用者说法？同类用法能否互推？上下文可定的值是否仍要求重复提供？ |
| 最少概念 | 逐个删概念直到再少一个就不成立；参数组合、调用顺序、隐含约定（如「lambda 取消不了」）是否计入？ |
| 抽象必要性 | 是否为单实现配接口、为一次调用配工厂、为假想需求配策略？抽象是否真的降低理解成本？ |
| 重复与唯一真相 | 共同契约底线、校验规则、编解码、配置解析是否在多实现里复制并已开始漂移？ |
| 公共 API 成本 | 无用重载/getter/构造器/公共常量/暴露的第三方类型；IDE 噪音、误用可能、兼容负担 |
| 配置克制 | 常量是否都变成了配置项？是否为客户端默认值的纯透传？ |
| 健壮性与契约 | 是否处处判空、吞异常、返回默认成功、静默忽略非法入参？ |
| 热路径 | 是否每次调用做重复校验、取锁、反射、重复转换？ |
| 注释与令牌 | 公共 javadoc 是否自包含；内部注释是否与 design 双写复述；是否残留过时表述 |
| 示例工程 | 自写应用层是否最少、一眼可仿；同步件与统一约定是否被尊重 |

**限制**：未执行构建/测试；未逐一核对每条改造建议涉及的测试引用（报告内已逐条标注「需先 grep 测试」）；demo 前端资源只做了函数级抽样对比。

---

## 3. 全景画像

### 3.1 19 个库模块

| 模块 | 主源文件 / LOC | 非 internal 公共类型 | 门面 / 公共方法（约） | 配置键 | 评级 | 四轴 | 首要发现 |
|---|---|---|---|---|---|---|---|
| aifei-sentinel | 6 / 557 | 5 | SentinelKit 2 | 6 | **A** | 5/4/5/4 | `SentinelRuleLoader` 应包内；`enable` 名不副实 |
| aifei-tools | 64 / 4589 | 28 | 9 Kit/Util，约 45 方法 | 0 | **A** | 4/4/5/4 | `MaskKit/MaskUtil` 名实错位（冻结）；KdfSpec 哨兵字段；GeoIpState 测试接缝 |
| aifei-lock | 9 / 806 | 5 | LockKit 2 | 0 | **B** | 5/5/4/4 | 缺 `withLock` 直指目标入口；`LockErrors` 11 工厂样板 |
| aifei-id | 19 / 2343 | 4 | IdKit 2 | 8 | **B** | 3/5/4/3 | `IdConfig` 577 行 / 20+ public 常量；`IdErrors` 16 工厂 |
| aifei-trace | 8 / 940 | 8 | TraceKit 8 | 0 | **B** | 4/4/5/4 | `TraceContext`/`TraceKit` 双入口；`TraceHandler` 三种配置方式 |
| aifei-http | 18 / 2581 | 7 | HttpKit 7 | 7 | **B** | 4/4/4/4 | gzip 绕道 optional `aifei-tools`；retry 重载 + `-1` 哨兵且注释与实现矛盾 |
| aifei-excel | 14 / 1720 | 6 | ExcelReadKit 1 + ExcelWriteKit 4 | 0 | **B** | 4/3/5/4 | rows null 校验扫描两遍；`Excel<T>` 泛型缺失（签名冻结） |
| aifei-oss | 16 / 2109 | 6 | OssKit 3 | 前缀透传 | **B** | 4/4/4/4 | `OssStorageFactory` 3 个零引用公共方法；upload 管线两处重复 |
| aifei-job | 27 / 2801 | 7 | JobKit 2 | 4 | **B** | 4/5/3/4 | Registry/State/Holder 三载体可合为 `JobStore`；注释占 50.6% |
| aifei-sa-token | 15 / 1429 | 8 | 拦截器 + Plugin | 21 | **B** | 4/4/4/4 | `SaAnnotationInterceptor` 与 `SaTokenInterceptor` 重复；`setAuth(null)` 静默忽略 |
| aifei-email | 19 / 1937 | 5 + SPI 1 | MailKit 4 | 11 | **B** | 3/4/3/4 | 单实现 `MailProvider` SPI 预留；`MailResult` 恒真字段；配置默认值两处 |
| aifei-websocket | 33 / 5450 | 15 | WebSocketUtil 2 | 15 | **C** | 2/3/2/4 | `backendType()`/`WebSocketBackend` 空壳 + 单实现 `Abstract*` 骨架 4 跳回调 |
| aifei-mq | 31 / 4647 | 8 | ProducerKit 5 + ConsumerKit 4 | 通用 3 + 后端约 78 | **C** | 3/4/2/3 | 7 后端复制订阅/派发与配置读取（约 -500 行）；SPI 空壳；配置键过多 |
| aifei-weixin | 72 / 4977 | 72 | 5 个 Util（无 Kit） | 静态 set 装配 | **C** | 3/2/3/3 | 72 类型 / 约 285 方法；公共面暴露 fastjson2 `JSONObject`；三套错误契约；两组全局静态装配 |
| aifei-pay | 53 / 5939 | 13（+嵌套枚举） | PayKit 3 + PayNotifyUtil 6 | 6 + 通道键 | **C** | 3/4/2/3 | `wxpay` 幽灵通道；`PayHandler/PayIo` 不是 aifei Handler；双配置域 / 双客户端 |
| aifei-i18n | 31 / 2502 | 18（承诺 9） | I18nKit 6 + FormatKit 7 | 4 | **C** | 3/3/3/3 | `DirectiveSupport` 公共 + 禁用后缀；5 跳主链路；测试接缝与冗余入口 |
| aifei-audit | 24 / 2927 | 4 + SPI 3 | AuditKit 8 | 10 | **C** | 2/2/2/3 | 8 重载、两套访问器 + 6 个分组类型（`AuditEvent` 858 行）；args/out 开关双来源 |
| aifei-cache | 33 / 5173 | 16 | CacheKit 26 + CounterKit 19 | 38 | **C** | 2/2/3/3 | TTL 三形态 × 门面全量镜像；Redis 32 个透传调优键；热路径全局锁；不可达 `register` |
| aifei-sms | 20 / 1647 | 5 + SPI 2 | SmsKit 4 | 14 | **C** | 3/3/3/3 | `SmsMessage` 零使用公共类型；`LinkedHashMap` 入公共签名；`SmsKit` 缺 README 已写的 `send(phone,msg)`；注入单例不刷新 |

> 注：`aifei-cache` 有 1.1.0 已发布冻结基线（源码主线 1.2.0-SNAPSHOT），其公共调用面删改只能留待下一大版本；其余库模块为 1.0.0-SNAPSHOT（未发布），公共面精简的兼容负担低，但仍须先设计决策并同步门禁/测试。

### 3.2 14 个示例工程（自写代码，排除 `cn/aifei/eco/arch/**`）

| demo | 自写文件 / LOC | arch 类数 | @Path 类 / 方法 | 评级 | 一句话 |
|---|---|---|---|---|---|
| aifei-oss-demo | 5 / 425 | 11 | 2 / 11 | **A-** | 最精简，仅 try/catch 模板重复 |
| aifei-sentinel-demo | 7 / 317 | 11 | 3 / 2 | **A-** | 极小；`HomePageService` 属入口组织差异 |
| aifei-email-demo | 10 / 644 | 8 | 2 / 7 | **B** | 干净，但含 2 个 split-package 桥接类 |
| aifei-excel-demo | 6 / 685 | 8 | 2 / 5 | **B** | 309 行 ConsoleLog 占 45%，服务本体清爽 |
| aifei-i18n-demo | 7 / 708 | 8 | 2 / 7 | **B** | 服务直写 `Db.sql`，整体可控 |
| aifei-id-demo | 6 / 874 | 8 | 2 / 5 | **B** | 208 行配置镜像属库缺状态查询 API 的后果 |
| aifei-sms-demo | 10 / 681 | 8 | 2 / 9 | **B** | 反射调 internal 探活是硬伤 |
| aifei-trace-demo | 6 / 744 | 8 | 2 / 8 | **B** | 服务 240 行干净，310 行 ConsoleLog 偏重 |
| aifei-websocket-demo | 9 / 760 | 11 | 3 / 9 | **B** | 8 个端点重复 `requireInjected()` |
| aifei-audit-demo | 14 / 1125 | 11 | 4 / 13 | **C** | 3 个 25 行 sink 可折成 lambda；`configView` 手写解析 |
| aifei-http-demo | 8 / 1640 | 11 | 2 / 10 | **C** | 653 行服务 + 718 行自写 echo 设施，手写 parseInt/Map |
| aifei-job-demo | 16 / 1625 | 11 | 2 / 7 | **C** | javadoc 占 45%，358 行任务目录 + 311 行事件日志 |
| aifei-tools-demo | 18 / 2384 | 8 | 11 / 24 | **C** | 10 个同构子服务平铺，规模大但单文件尚合理 |
| aifei-mq-demo | 13 / 2417 | 11 | 2 / 12 | **D** | 最臃肿：重解析内部配置 + 7 个支撑类，注释 41% |

---

## 4. 跨模块共性问题

### 共性问题 1：历史 / 假想抽象未回收

外部条件已经变化（多后端取消、只有一个实现、只是预留），但抽象层还留着：

- **websocket**：`backendType()` 恒返回 `"jdk"`，`WebSocketBackend` 只有常量，`AbstractWebSocketClient/Server` 唯一子类是 `internal.jdk.*`，事件从连接 → `Callback` → `TransportCallback` → `handle*` → `ListenerGuard` → 监听器共 4 跳。
- **mq**：7 个后端同在一个 JAR，却经 `META-INF/services` + `ServiceLoader` + 7 个几乎空壳的 `*Provider` 类发现，设计文档的「因后端实现必须分模块」理由已过时。
- **email**：唯一实现 `smtp` 仍配 `MailProvider` 公共 SPI + `MailProviderRegistry`（双类加载器回退、重复类型检测）+ services 文件 + 测试用 `setDiscoveryClassLoader`，理由是「未来接厂商 HTTP API」。
- **pay**：白名单里躺着不可工作的 `wxpay` 通道（注册 `UnimplementedPayClient`，所有动作抛「未落地」），`PayHandler` 还有一段永远走不通的 wxpay 特判。
- **sms**：`SmsMessage` 是零发送入口的公共类型；`MailResult` 的 `success` 恒 `true`、`message` 恒 `"sent"`。
- **cache**：`CacheProviderRegistry.register` 全仓无调用方（registry 实例是 Plugin 私有字段）。
- **weixin**：`MiniAppAccountProvider` 全仓无消费方；`ApiCaller` 自述「非对外 Api」却 public 16 个静态方法。
- **sa-token**：`SaAnnotationInterceptor` 与默认配置的 `SaTokenInterceptor` 能力重复。
- **常见成因**：上一代设计退场后没有做「概念回收」；建议在每个模块设计文档里固定一节「概念清单」，每次删能力时同步清点。

### 共性问题 2：共同规则在多实现中复制，已开始漂移

- **mq**（最大）：7 个后端各写一份本地订阅表、按身份取消、顺序派发、监听器异常隔离、`closed` 校验；`subscribe` 的关闭校验有的加锁有的不加（已漂移）。配置读取 helper（text/string/boolean/int/long）在 5 个后端整段复制，约 300 行。
- **pay**：`DefaultPayClient` 与 `ChannelPayClient` 各写一份 `MAX_TRADE_NO_LENGTH=64`、`MAX_SUBJECT_LENGTH=256`、`requireText`；支付宝与七渠道是两套配置模型、两套客户端、两套验签入口。
- **weixin**：`JdkHttpClient` 的 `request/download/postDownload` 三段连接逻辑近乎逐行重复（约 40–55 行）。
- **http**：头名大小写不敏感查找在 `HttpRequest`（两处）、`HttpResponse`、`JdkHttpTransport` 各写一遍。
- **excel**：`rows` 含 null 元素的校验循环在 `Excel.fill` 与 `ExcelWriteKit.fillTemplate` 各一遍，且大列表扫两遍。
- **email**：4 个配置键名与默认值在 `EmailConfigLoader` 与 `SmtpClientFactory` 各定义一份。

### 共性问题 3：公共 API 的「过载」形态

- **多重载 + 哨兵**：cache 同一操作三种 TTL 表达（`Duration` / `int ttlSeconds` / 省略）再由两个 Kit 镜像成 45 个静态方法；audit 8 个 `record` 重载对应稀疏笛卡尔积；pay `PayNotifyUtil` 6 重载；sms/weixin 多处成对重载。
- **双入口**：trace `TraceContext` vs `TraceKit`（且 `TraceContext.setTraceId` 可绕过 trim）；audit 扁平 20 getter vs 6 个分组访问器（`getAction()` 与 `getActionInfo().getAction()`）；sa-token 两个拦截器；mq 的 `use()`/`use(name)` 尚可接受。
- **暴露具体实现类型 / 第三方类型**：weixin 的支付与回调公共签名返回 fastjson2 `JSONObject`（与同仓 `aifei-pay` 明文「返回自有值对象」相悖）；sms 入参写死 `LinkedHashMap<String,String>`；tools `MaskKit.use(name)` 返回 `UnaryOperator<String>`。
- **配置的完整性癖**：cache Redis 32 个透传调优键（`jmxNamePrefix`、`softMinEvictableIdleTimeMillis`…）；mq 后端约 78 键，大量是客户端默认值的纯透传。
- **可控但需登记的「为跨包访问而 public」**：`JobEvent.of`、`ExcelException`、`LanguageBundle.of`、`IpRegion.of`、`OssStorageFactory` 等整类 public；i18n 实有 18 个非 internal 类型而承诺 9 个。

### 共性问题 4：生产代码里的测试接缝

- `tools`：`GeoIpState.ReaderFactory` + `useReaderFactory`（一个实现 + volatile 字段 + 测试 setter）。
- `i18n`：`LocaleMeta.DirectionResolver` + `setDirectionResolver`；`PropertiesSource` 4 个构造器里 3 个只服务测试。
- `email`：`MailProviderRegistry.setDiscoveryClassLoader/reset`。
- 建议统一口径：默认不为测试留接口；坏数据用临时文件/测试夹具驱动；确需注入的收进包内测试可见并写明。

### 共性问题 5：注释与文档双写、体量失控

- `aifei-job` 注释 50.6%（1416/2801），多段复述 `design.md`；`aifei-mq-demo` 注释 41%；`aifei-job-demo` javadoc 45%。
- `XxxErrors` 静态工厂膨胀：`LockErrors` 12 工厂 151 行、`IdErrors` 16 工厂 243 行、`JobErrors` 12 工厂；每个都是「1 行 new + 8 行 javadoc」。
- 设计文档已过期：`aifei-mq/docs/design.md` 仍称「后端实现必须分模块」「已实现 = memory 与 rocketmq」；`aifei-sms` design 一处写「纯 JDK 验签」、另一处又登记 `aifei-tools` 依赖。

### 共性问题 6：示例工程层叠重复与约定漂移

- **ConsoleLog**：6 个 demo 各写一份、5 个版本（79 / 214 / 264 / 309 / 309 / 310 行，合计约 1485 行）。
- **参数绑定三套并存**：`@Para` 全 String + 手写 parseInt/clamp；`In.getStr`；裸参数直绑；类型化 `@Para` 仅少数 demo 用。
- **错误码两套**：11 类组 `OutCode` 15 常量，8 类组仅 4 常量，tools 自定 6 常量。
- **HIO 实际 7 种指纹**（非严格两套）：11 类组 1 种；8 类组 6 种（Out 103→258 行不等）。`CorsHandler`（168 行 × 7 份 = 1176 行）在 7 个 demo 中零引用；`ActionPrinter` 仅 mq 的 `printAction=true` 可达。
- **前端**：14 套独立资源；email 与 sms 的 `getJSON/postJSON` 逐字相同；mq/tools/trace/oss/job 各自重复 fetch 封装。
- **demo 越界调 internal**：email demo 用 split-package 的 `ConfigBridge`/`MailMockBridge`；sms demo 反射 `SmsDeps.requireSms4j`；mq demo 新建 `MqProviderRegistry` 并复制 `parseInstanceNames` 校验（只因库没有实例清单查询 API）。
- **游离产物**：`aifei-mq-demo` 下两个泄漏的 MQTT 客户端目录、`demo.png`、`testing.png`、`docs/` 5 文件 1479 行；`aifei-tools-demo/docs/` 4 文件 1439 行；`aifei-websocket-demo` 的 `.iml` 与图片。

### 共性问题 7：示例工程反推的库 API 缺口（真实调用需求）

| 缺口 | 证据 / 期望 |
|---|---|
| mq 无实例清单查询 | demo import `internal.MqConfig/MqProviderRegistry`、重建 `mq.names` 解析（约 150 行）→ 期望 `MqKit.instances()`（名称/类型/就绪态） |
| email / sms 无公开校验、依赖探测、测试注入入口 | demo 靠 split-package 或反射调 internal → 期望 `validate(Prop)` / `available()` / 客户端工厂注入点 |
| sms 无默认 `SmsIo` 实现 | demo 自写 113 行直读 `HttpServerExchange` → 期望库提供默认 `In` 级适配 |
| tools Qr 缺内核判定、Codec 缺 gzip、Captcha 缺 ttl | demo 判异常消息含 `com.google.zxing`、手写 `GZIPOutputStream`、自算过期秒数 |
| id / job 无只读状态查询 | demo 用「调 `IdKit.nextId()` 是否抛异常」探测装配、镜像 5 个配置键 → 期望 `JobKit.poolSize()` 等只读查询 |
| http 响应缺 `header(name)` | demo 手写大小写不敏感从 `List` 取值 |
| core `Input` 无 header 读取 | trace/i18n demo 只能自写匿名 `In` 重写 `getHeader` |

---

## 5. 分模块详评

> 每模块给出评级、关键改造项（P0 最高）、「若只做一件事」与「应保留的复杂度」。完整证据与推理见上述编号项。

### 5.1 aifei-cache（C｜2/2/3/3）

- **改造项**
  - `CACHE-1`（P1，冻结约束）：TTL 三形态与 45 个门面镜像方法。建议下一大版本统一为 `Duration` + 省略默认，`CacheKit/CounterKit` 只留 `use()/use(name)` 与少量高频镜像。1.1.0 已冻结调用面，只能留待大版本并写迁移说明。
  - `CACHE-2`（P1）：Redis 配置透传 32 键、`RedisConfig` 684 行 35 个链式 setter → 收敛为连接/超时/池 3 类约 14 键；旧键先保留读取并告警。
  - `CACHE-3`（P0）：`CacheProviderRegistry.register` 全仓无调用方且 registry 不对外暴露 → 删除（约 20 行、一个不可达概念），保留 `CacheProvider` 接口。
  - `CACHE-4`（P0，推荐首选）：`CacheKit/CounterKit` 每次调用走 `CacheManager` 全局 `synchronized` + `Config.requireRegisteredInstanceName` 逐字符扫描。注册表启动后只读 → 改用 volatile 不可变快照无锁读，实例名校验只留注册期；保持异常类型与消息。
  - `CACHE-5`（P0）：死代码 `CacheValidator.requireValue`、`Config.isValidInstanceName`、`Config implements Serializable`（无使用）→ 删除（先核对测试引用与 AGENTS「13 条校验」口径）。
  - `CACHE-7`（P1）：`CaffeineCache`/`RedisCache` 公开构造器与 `RedisConfig` 构成第二条装配入口，绕过配置校验/注册/生命周期 → 构造器收窄或 javadoc 声明非承诺 API。
  - `CACHE-6/8`（P2）：接口 javadoc 外提 README 造成潜在双真相；四层命名（实例/缓存/namespace/key）不建议在 1.x 动。
- **若只做一件事**：`CACHE-4`（纯内部，所有静态调用热路径受益，零 API 变化）。
- **应保留**：哨兵编解码与物理 key 唯一定义点、`CacheValidator` 校验、`SingleFlight`、`KeyRanges`；`CacheProvider/AbstractCacheProvider` 双实现共用；`supportsCas()/cacheNull()/namespace()/ttl()` 被 lock/id 与 aifei 能力探测依赖。

### 5.2 aifei-lock（B｜5/5/4/4）

- **改造项**
  - `LOCK-2`（P1，新增）：README 五处场景都是 `try (Lock l = LockKit.tryLock(...)) { if (l == null) return ...; ... }` 四行样板 → 增设 `LockKit.withLock(name, lease, Supplier<T>)`（抢不到返回 null，存储故障仍按 `LockException` 抛），内部复用现有语义。
  - `LOCK-1`（P2）：`LockErrors` 11 个静态工厂 151 行纯消息样板 → 合并为 2–3 个通用构造（消息值不变）。
  - `Lock.name()` 保留（设计明示契约，排障需要）。
- **若只做一件事**：`LOCK-2`（唯一能从调用方视角显著减少样板的地方）。
- **应保留**：`LockStore` 接口（单实现，但它是隔离 `cn.hg.aifei.cache.*` 的门禁接缝与测试注入点，不可删）；CAS 语义、租约、结果未知与已丢失的区分、中断语义。

### 5.3 aifei-id（B｜3/5/4/3）

- **改造项**
  - `ID-4`（P0）：`IdPlugin.start()` 两个 catch 块体完全相同 → 合并为 `catch (RuntimeException | Error e)`。
  - `ID-1`（P2）：`IdConfig` 577 行（代码仅约 219 行），20+ 个 `public static final` 常量逐个 5 行 javadoc → 多数常量降包级可见（仅保留 `IdPlugin` 实际引用的 4 个 public），去样板 javadoc。
  - `ID-2`（P2）：`IdErrors` 16 工厂 243 行 → 压缩为 3–4 个通用构造，消息字面量不变。
  - `ID-3`（P2）：workerId 范围校验两个点，构造期守卫复用了「配置键」错误消息 → 守卫改抛 `IllegalArgumentException` 独立消息，语义更准。
  - `ID-5`（P2 观察）：2 策略 × 3 workerId 来源 × 2 号段存储 = 可见 4 种运行形态 + 8 键；每种都有真实取舍（文档已载明风险），不建议硬收敛。
- **若只做一件事**：`ID-1`（去掉 `IdConfig` 过量 public 常量与样板，唯一有量级的内部精简）。
- **应保留**：雪花位布局/时钟回拨策略、号段回退、三 workerId 来源、`IdDeps` 探测、未装配即失败；`IdKit.nextId()/nextIdStr()` 已是 A 级公共面。

### 5.4 aifei-trace（B｜4/4/5/4）

- **改造项**
  - `TRACE-1`（P1）：`TraceContext`（5 个 public static，含 `setTraceId` 绕过 trim/回退）与 `TraceKit`（3 个委托 + `init` 做 trim）双入口 → `TraceContext` 降包级（或至少写方法降包级），`TraceKit` 作唯一公共入口；同步 8 类型清单与门禁说明。
  - `TRACE-2`（P1/P2）：`TraceHandler` 无参构造 = `TraceHandler(null)`，`setExtractor` 是构造后可变状态但挂链后无场景 → 只留带参构造（允许 null），删除另两者。
  - `TRACE-3`（P2 不改）：`init()` 是比 `init(null)` 更自然的表达，保留。
  - `TRACE-4`（P2，文档）：README 示例用匿名类写 `TraceIdExtractor`，而接口是 `@FunctionalInterface` → 改 lambda，少 6 行样板。
- **若只做一件事**：`TRACE-1`。
- **应保留**：`TraceLog` 30 个覆写与 3 个工厂重载（接口强制）、懒求值语义；`TraceHandler` 的提取异常回退与 finally clear；可替换 `TraceIdGenerator`；普通 `ThreadLocal` 而非 `InheritableThreadLocal`。

### 5.5 aifei-http（B｜4/4/4/4）

- **改造项**
  - `HTTP-1`（P1，推荐首选）：gzip 解压经 `HttpGzip.GzipHolder` 反射式调用 optional `aifei-tools`，而 `aifei-tools` 内部也是 `GZIPInputStream` → 直接用 `java.util.zip.GZIPInputStream`，删可选依赖、`GzipHolder`、缺失依赖失败模式（约 -25 行）。
  - `HTTP-2`（P2）：`HttpAttempt.method()/url()` 与 `request().method()/url()` 重复 → 删除两个方法（8→6）。
  - `HTTP-3`（P2）：逐请求重试间隔双入口 + `-1` 哨兵，且 javadoc 说 -1 继承全局、实现却对 -1 抛错 → 优先删 `retry(times, interval)` 及字段/分支（demo 与两处测试需改），至少修正矛盾。
  - `HTTP-4`（P2）：`header(name, null)` 表示删除，而 `addHeader(name, null)` 抛错；重试场景靠文档警告「拦截器必须用 header」 → 统一语义，去掉 null 魔法。
  - `HTTP-5`（P2）：`HttpTimeouts`（58 行，一个调用点）并回 `JdkHttpTransport`；头名查找三处复制收敛为一个 internal 实现。
- **若只做一件事**：`HTTP-1`（零兼容代价，直接减少依赖、类与失败模式）。
- **应保留**：拦截器正逆序与收尾语义、资源名冻结、单一 `HttpException` 与非 2xx 不抛、响应体上限、`HttpTransport` 包级注入缝（即便只有一个实现，它是离线测试的唯一接缝）。

### 5.6 aifei-websocket（C｜2/3/2/4）

- **改造项**
  - `WS-1`（P1）：`backendType()` 恒返回 `"jdk"`、`WebSocketBackend` 只有常量 → 从 `WebSocketClient/Server` 删除 `backendType()`，删 `WebSocketBackend` 与两处覆写（-2 公共方法、-1 内部类）。
  - `WS-2`（P1）：拆掉单实现 `AbstractWebSocketClient/Server` 骨架（5 + 3 个抽象钩子）与 `Callback`/`TransportCallback` 双层回灌，状态机并入 `JdkWebSocketClient/Server`；`SessionIds` 折叠为静态原子计数 → -2 抽象类 -1 接口 -1 工具类，约 -120～200 行，回调链 4 跳→2 跳。保留 `ListenerGuard`、`MessageCodecs`、`Backoff`、`WebSocketValidator`。
  - `WS-3`（P1）：`ClientListener` 4 个方法全抽象、`ServerListener` 仅 `onMessage` 抽象而 `onError` 有默认，两端不一致；最简监听器被迫写空方法 → 非核心方法给 `default {}`，只留 `onMessage` 抽象。
  - `WS-4`（P2）：`WebSocketConfig` setter 返回父类型，`new ClientConfig().setHeartbeatSeconds(30).setUri(...)` 编译失败 → 子类协变覆写 2 个 setter 返回自身类型。
  - `WS-5`（P2 候选）：`onReconnect(attempt, delay)` 只通知已定计划、无法干预 → 评估删除。
- **若只做一件事**：`WS-1 + WS-2`（拆除上一代「可换后端」设计空壳）。
- **应保留**：4 状态机与 `onClose` 恰好一次语义、心跳探活与空闲回收、16 MiB 分片/关闭码映射、发送不排队（背压归属调用方的明示取舍）、客户端/服务端监听器参数差异（真实语义差异）、两套传输细节拆分与默认值单点定义。

### 5.7 aifei-mq（C｜3/4/2/3）

- **改造项**
  - `MQ-1`（P1，收益最大）：7 个后端逐字复制「本地订阅表 + 按实例身份取消 + 顺序派发 + 监听器异常隔离 + closed 校验」，且锁粒度已漂移 → 新增 `internal.LocalSubscriptions`（或 `AbstractMessageBus`）集中这一底线，后端只留协议对接与首订阅钩子；预计约 -200 行。
  - `MQ-2`（P1）：5 个后端整段复制 text/string/boolean/int/long + 非负校验 helper → 上收 `MqConfig` 类型化读取（错误消息保持 `<type> config value ...` 口径兼容测试）；预计约 -300 行。
  - `MQ-3`（P1，需设计决策 + 门禁同步）：`MqProviderRegistry`/`MqProvider`/7 个 `*Provider`/services 资源是已不成立的「后端分模块」遗留 → 改内部工厂表按 type 直接 `new`，删 9 类 + 1 资源与反射/ServiceLoader（约 -380 行）；同步修改门禁⑥、多个契约测试与 design 过期表述。
  - `MQ-4`（P2）：约 78 个后端配置键中大量是客户端默认值纯透传（`ssl.algorithm`、`retry-backoff-ms`、`count`、`block-ms`…）→ 逐键审视裁剪到约 50 以内。
  - `MQ-5`（P2 仅记录）：发送有 `send(topic, String)` 而接收无文本便捷；`unsubscribe` 依赖 listener 实例身份导致 lambda 取消不掉（根因是 `subscribe` 返回 void、无订阅句柄）。属根包精确 8 类型门禁与冻结取舍，留待跨版本设计。
  - `MQ-6`（P2）：同步修正 design 中两处过期表述。
- **若只做一件事**：`MQ-1 + MQ-2`（无门禁阻力、公共 API 零变化、约 -500 行，让「共同底线唯一定义点」成为代码事实）。
- **应保留**：8 个根包类型与 3 send / 2 订阅方法；§5.6 共同底线与允许差异分层表；provider 无状态、配置在 `createBus` 现读、启动失败回滚；7 后端协议实现与 optional 依赖隔离；命名实例模型。

### 5.8 aifei-weixin（C｜3/2/3/3）

- **改造项**
  - `WEIXIN-1`（P1）：`ApiCaller` 自述非对外却在 public 类上暴露 16 个静态方法（6 组 `WeixinAccount` 与 `appId,secret` 成对重载中不少是一行转发）→ 公共面只留一种入参形态，内部方法私有/包内（16→约 7–8）。
  - `WEIXIN-2`（P1）：`PayApi`、`PayNotifyUtil`、`ApiResult` 返回 fastjson2 `JSONObject`，`PaySignature` 公共字段带 `@JSONField`，与根「公共面不暴露具体实现类型」及 `aifei-pay` 的做法相悖 → 换自有不可变小值对象，或按程序在根 `AGENTS.md` 登记例外。
  - `WEIXIN-3`（P1，需决策）：错误契约三套并存（`ApiResult.isSucceed()` 标志 / `Code2Session` 抛 `WxApiException` / `PayApi` 原样返回 JSON）→ 统一口径或至少在设计文档列一张「各入口失败表达」对照表。
  - `WEIXIN-4`（P2）：两组全局静态 set（`WxApiConfig.set`、`WxPayConfig.set`）与生态的 Plugin/@Inject 不一致 → 提供 `WeixinPlugin` 收敛为 1 个装配动作，或明文记录静态装配契约。
  - `WEIXIN-5`（P2）：约 285 个公共方法大量缺 javadoc（含金额单位、超时/重试语义）→ 只补契约级 javadoc。
  - `WEIXIN-6`（P2）：`JdkHttpClient` 三段连接逻辑重复约 40–55 行 → 抽私有 `exchange` 单点。
  - `WEIXIN-7`（P2）：`MiniAppAccountProvider` 全仓无消费方 → 删除。
- **若只做一件事**：`WEIXIN-2`（公共面去 `JSONObject`，同时消掉调用方 fastjson2 编译期依赖）。
- **应保留**：`WxCrypt` 明文布局、`Sha1Util`、`XmlUtil` XXE 处理、`WxConsts`、`OutMsgXmlBuilder`、V3 签名串（冻结数据格式）；`WeixinIo` 无上界泛型（分层门禁）；两套 HTTP 抽象（支付验签需响应头与非 2xx 原样）；25 个消息类型（微信协议类型系统，重大改版再评估）；`MsgHandler` 17 钩子（改单入口收益主观，先收集使用方意见）。

### 5.9 aifei-pay（C｜3/4/2/3）

- **改造项**
  - `PAY-1`（P1，推荐首选）：`wxpay` 在 `PayTypes` 白名单内却注册 `UnimplementedPayClient`（所有动作抛「未落地」）、`PayHandler` 含永远失败的 wxpay 特判 → 从白名单删除并删两个 Unimplemented 类与特判，README/design 改为「微信支付用 aifei-weixin」。配置错误在启动期暴露。
  - `PAY-2`（P1，需决策）：`PayHandler` 不实现/继承 `cn.aifei.*`，另造 `PayIo` 7 方法 HTTP 桥，且仓库内无装配方 —— 二选一：A) 改真正的 `Handler<I,O>` 并删 `PayIo`（对齐 `WeixinHandler`）；B) 删除 `PayHandler/PayIo/PayNotifyListener`，只保留无状态 `PayNotifyUtil`。
  - `PAY-4`（P2）：`PayKit` 暴露支付宝网关域名常量 → 移入 internal（同步门禁白名单改为内部文件）。
  - `PAY-5`（P2）：`PayNotifyUtil` 6 重载可收缩为 3–4 个主入口；`PayNotifyRequest` 3 工厂同理。
  - `PAY-6`（P2）：两个交易客户端重复的长度常量与 `requireText` 等校验 → 提到包内 helper 单点。
  - `PAY-3`（P2，大改需决策）：支付宝与七渠道两套配置模型（`pay.apps.*` vs `pay.<name>.*`）、两套客户端、两套验签 → 先文档收敛「`pay.apps.*` 为内部域」，再评估统一到 `ChannelConfig` 模型（可删约 200–300 行）。
- **若只做一件事**：`PAY-1`。
- **应保留**：根包精确 4 + model 4 + spi 2 且零第三方公共类型；多实现通道分派（真实协议差异）；金额 `long Fen` 入 / 元字符串出与 `PayAmounts` 唯一换算点；`PayResults` 反射读内核响应以隔离 `com.ijpay.*`；验签核心与证书规则。

### 5.10 aifei-sa-token（B｜4/4/4/4）

- **改造项**
  - `SA-1`（P1）：`SaAnnotationInterceptor` 与默认配置的 `SaTokenInterceptor` 能力重复，文档不得不教「二选一 + 同时注册需 `setAnnotationCheck(false)`」→ 删除前者，只留 `SaTokenInterceptor`（不加 include、不设 auth 即仅注解校验），javadoc/README 写明这条推论。
  - `SA-2`（P2）：`setAuth(null)` 静默忽略（与构造器 fail-fast 不一致，可能以为设了鉴权实际是空动作）→ 抛 `IllegalArgumentException`。
  - `SA-3`（P2）：`getIncludeList/getExcludeList` 仅测试用 → 删除（-2 公共方法）。
- **若只做一件事**：`SA-1`（-1 公共类型、-1 条误用规则、-1 个二选一决策点）。
- **应保留**：`SaTokenDaoForCache` 22 方法双形态（缓存/权威委托）、三个包私有 Undertow 桥接类与 ThreadLocal 清理、21 配置键手写映射（须对齐 Sa-Token 官方键名）、`SaTokenAifeiPlugin` 对全局配置的保存/还原。

### 5.11 aifei-sentinel（A｜5/4/5/4）

- **改造项**
  - `SENT-1`（P2）：`SentinelRuleLoader` 4 个公共静态方法属内部细节，`SentinelKit.loadRules(Prop)` 才是入口 → 降为包级可见（测试同包，可直接访问）。
  - `SENT-2`（P2）：`sentinel.enable=false` 只跳过规则加载，拦截器仍 `SphU.entry` —— README 写「总开关 / 等于没装」名不副实 → 改文档措辞，或真做总开关（包内 volatile，`intercept` 首行旁路）。
  - `SENT-3`（P2）：Dashboard 模式设置的 `csp.sentinel.*` System 属性在 `shutdown()` 未还原 → 保存/还原原值（对齐 sa-token 做法）。
- **若只做一件事**：`SENT-1`（使 `SentinelKit` 成为唯一公共入口，消除绕开模式分流的误用通道）。
- **应保留**：`SentinelBlockHandler` 的 `BlockException` 参数（降级按异常类型分支，core 已登记 compile）；`ClassValue` 资源名校验缓存；两种模式互斥与原子写回；transport 反射探测。

### 5.12 aifei-tools（A｜4/4/5/4）

- **改造项**
  - `TOOLS-1`（P2）：`GeoIpState.ReaderFactory` + `useReaderFactory` 是单实现的测试接缝（volatile 字段 + setter + 每次建会话分支）→ 删除，`openReader` 直接 `MmdbReader.open(path)`，需要坏库的用例改用临时非法 mmdb 文件。
  - `CaptchaKit` 顺手项：`cluster` 布尔与 store 实际类型重复表达模式（用 `instanceof` 取代字段，约 -2 行）。
  - 记录（冻结、不改）：`MaskKit/MaskUtil` 名实错位（`MaskUtil.maskPhone` 等 9 条跟随 `MaskKit.replace` 的转发方法实为有状态能力）；`KdfSpec` 6 字段哨兵建模三算法且 `data` 参数对部分算法静默忽略；`IpKit.enableGeoIp` 全局单槽 + 会话快照；`CaptchaKit` 静态可变配置。
- **若只做一件事**：`TOOLS-1`。
- **应保留**：九子包隔离与根包零公共类型（门禁锁定，引一个子包只带一个工具）；九个 `*Exception` 与 `*Errors` 单点消息前缀、`*Deps` 探测点；`XmlUtil.escape` 就地实现；手写 HKDF/PBKDF2/HMAC 与常量时间比较；`IpSession` 三模式与双源回退。

### 5.13 aifei-excel（B｜4/3/5/4）

- **改造项**
  - `EXCEL-1`（P1，确定项）：`rows` 含 null 元素的校验循环在 `ExcelWriteKit.fillTemplate` 与 `Excel.fill` 重复，且同一列表扫两遍 → 在 `Excel` 提包私有 `requireRows(rows, method)` 共用，保留冻结的方法名参数与消息顺序（-10 行、去掉第二遍扫描）。
  - `EXCEL-2`（P2，需决策）：`Excel.writer(out, OrderRow.class)` 返回裸 `Excel`，`write/fill` 的 `<T>` 与创建时 `Class<T>` 无约束，错类型可编译、运行期才报 → 理想是 `Excel<T>` 让误用编译期出局；当前 design §2.1 声明「逐字签名、泛型不得改动」，先记录。
  - 拆分结论：`ExcelReadKit`/`ExcelWriteKit` 未复制逻辑（均委托 `Excel`），概念增量仅 2 个入口名且语义对称，不建议回退合并。
- **若只做一件事**：`EXCEL-1`。
- **应保留**：`Excel` 以两个可空 adapter 表达两种会话（避免新增接口 + 分派）；220 行 `ExcelErrors` 单点；`RowMapper.build` 现场反射（非逐行热路径）；成对重载的默认语义；`NonClosingInputStream` 与模板流读入；模板会话 closed 终止语义；`char/Character/LocalTime` 统一字符串化。

### 5.14 aifei-i18n（C｜3/3/3/3）

- **改造项**
  - `I18N-1`（P1，推荐首选）：`DirectiveSupport` 是 public 且后缀违反根命名约定（不得另立 `Support`），全仓仅同包三条指令引用 → 改包私有并改名（如 `DirectiveArgs`），非 internal 公共类型 18→17。
  - `I18N-2`（P2）：`FallbackChain.get(...)` 零引用且与 `getOrNull` 重复 → 删除（-8 行）。
  - `I18N-3`（P2）：`LocaleMeta.DirectionResolver` + `setDirectionResolver` 单实现测试接缝 → 内联默认实现，降级分支改测试夹具或收窄。
  - `I18N-4`（P2）：`PropertiesSource` 4 个公共构造器 3 个只为测试 → 只留 `(resource, defaultLocale)`，其余移测试同包。
  - 记录：主链路 5 跳（Kit → Holder → Engine → FallbackChain → CacheLayer → Source）对调用方不可见但阅读调试偏深；18 个非 internal vs 9 个承诺类型的口径差应写清；四级 locale 优先级与两个 ThreadLocal 属已定档契约。
- **若只做一件事**：`I18N-1`（一行改动量级消掉唯一 `*Support` 公共类型）。
- **应保留**：`I18nKit` 四入口矩阵（有无 locale × 有无兜底）、`FormatKit` 7 方法、一规则一 internal 类、三个默认来源实现、`LocaleNormalizer` 严格/容错双入口、`MessageInterpolator` 手写单趟扫描、`BundleExporter` 稳定排序、异常 WARN 后按未命中继续。

### 5.15 aifei-oss（B｜4/4/4/4）

- **改造项**
  - `OSS-1`（P1，零风险）：`OssStorageFactory` 的 `supportedTypes()/platformFieldOf()/configTypeOf()` 全仓零引用；`build` 仅被 `buildClients` 调用、测试均直调 `buildClients`；`buildClients` 中两处 config 判空在 `build` 已先校验 → 删 3 个方法、`build` 私有化、去重复判空（约 -35 行）。
  - `OSS-2`（P2）：`XfsOssClient` 的 `upload(InputStream)` 与 `upload(byte[])` 除构造预处理外逐行相同 → 抽私有单点（前提：`service.of(in)` 与 `of(data)` 返回同类型，需核实）。
- **若只做一件事**：`OSS-1`。
- **应保留**：20 项平台白名单显式表 + 反射字段绑定（内核 POJO 无 setter，必要复杂度）；`OssClient` 13 动词与 upload 2×2 正交重载；`OssObject` 不声明 `AutoCloseable`；`OssKit.defaultClient()/use(name)` 并存；`OssConfig.toString()` 脱敏；`OssErrors.translate` 三级定位；`OssPaths` 与 `OssClients` 快照。

### 5.16 aifei-job（B｜4/5/3/4）

- **改造项**
  - `JOB-1`（P2）：`JobRegistry` + `JobState` + `JobHolder` 描述同一份运行期任务表，2 层转发 + 3 份等价视图 → 合并为 `internal.JobStore`（树表 + 最近终态 + 静态当前实例），删除 2 个类型与 1 层转发（约 -80～100 行）。
  - `JOB-2`（P2）：`JobNames`（单调用点一行逻辑）、`JobRegistry#get`（零调用）、`JobTask#instance()/method()`（零调用）→ 内联或删除。
  - `JOB-3`（P2）：`JobScanner` 对同一方法读两遍注解（`isAnnotationPresent` + `getAnnotation`），触发方式扩展需改 5 处 → 一次取出三个局部变量，识别/多注解报错/构造收到 `JobTrigger.from(...)` 单点。
  - `JOB-4`（P2）：注释占 50.6%，大量内部 javadoc 复述 design → internal/local 只留契约、坑、原因 1–2 句；公共 API javadoc 与并发/时钟采样契约不动。
- **若只做一件事**：`JOB-1`。
- **应保留**：7 个根包类型与 3 触发注解；单飞自续排与 `SKIPPED` 三类时间口径；唤醒线程 + 执行池两层模型；`STARTED` 不记账/终态先记账后回调；停机返回空集合不抛；`CronCalculator`/`JobContainer` 两接口（门禁让 Quartz 与 aifei 分处两包，接口是唯一合法跨界手段）。

### 5.17 aifei-audit（C｜2/2/2/3）

- **改造项**
  - `AUDIT-1`（P1，需决策）：`AuditKit` 8 个重载是稀疏笛卡尔积（成功/失败 × 默认/显式类型 × 错误码/消息/扩展），相邻 String 多易错序 → 收敛为 4 个对称方法（默认成功/失败、显式类型成功/失败），删 `record(action,desc)` 与错误码直填失败重载。
  - `AUDIT-2`（P1，推荐首选）：同一审计要素两条读取路径（20 个扁平 getter + 6 个分组访问器 `getActionInfo().getAction()`），6 个纯分组类型只是构造期参数袋；`AuditEvent.java` 858 行 → 保留扁平 getter，分组类型移 internal/私有（-6 公共嵌套类型、`AuditEvent` 约 -300 行）。
  - `AUDIT-3`（P1，需决策）：`args`/`out` 记录开关是「注解属性 OR 全局键」且只能开不能关；`access.entry` 复用 `args.max-length`（README 需警告「设 0 会同时静音两者」）→ 开关只留一层、`access.entry` 脱离 args 上限（键 10→8、注解属性 6→4）。
  - `AUDIT-4`（P2）：`AuditCollector` 用 `Throwable[] failure` + 7 个 `final` 拷贝 + 匿名 `Supplier` 绕过 Java 8 变量捕获 → 抽静态方法、局部变量替换数组（约 -25 行）；保持采集异常吞并、业务异常先记后 rethrow、sink fail-fast 三态不变。
- **若只做一件事**：`AUDIT-2`（消掉最大一块公共面噪音与两套读法）。
- **应保留**：20 个审计要素本身；不可变事件、不覆写 equals；3 个 SPI；失败隔离三态；`Truncator` 规则；门禁锁定的 `Clock/EventIds/AuditAnnotations/SafeInvoker/Truncator` 微类型（看似碎，是 catch/时钟/UUID/截断唯一定义点）。

### 5.18 aifei-email（B｜3/4/3/4）

- **改造项**
  - `EMAIL-1`（P1，需决策）：`MailProvider` 公共 SPI + `MailProviderRegistry`（双类加载器回退、重复类型检测、测试钩子）+ `SmtpMailProvider` + services 文件，唯一实现 `smtp`，为「未来厂商 HTTP API」预留 → 删除，`EmailPlugin.start()` 直接 `SmtpClientFactory.create(...)`（约 -200 行）；若路线图确有第二 Provider 排期则降级为保留。
  - `EMAIL-2`（P1）：`MailResult` 的 `success` 恒 `true`、`message` 恒 `"sent"`，调用方写 `if (!r.isSuccess())` 是永不成立分支 → 只留 `channelName`（或 `void`）。异步回执未证实有排期。
  - `EMAIL-3`（P2）：4 个配置键名与默认值在 `EmailConfigLoader` 与 `SmtpClientFactory` 两处字面量、默认值填两遍 → 收敛到一处。
  - `EMAIL-4`（P2，需决策）：`MailMessage.Builder` 15 个方法（`to/cc/bcc` 各 varargs + List 两套、`templateVariable(s)`、`attachment(s)`）→ 每种字段留一套写法（Builder 15→11）。
  - `EMAIL-5`（P2）：`htmlContent`/`htmlTemplate` 互斥校验推迟到 `SmtpMailSender.send` → 前移到 `Builder.build()`，删发送端重复判断（错误时点变化需同步异常测试）。
- **若只做一件事**：`EMAIL-1`（单实现不值得一个公共 SPI 与 3 个内部构件 + services 资源）。
- **应保留**：`MailClient/MailKit` 4+2 方法与 `__MAIN__`/`email.channelNames` 模型；`MailMessage` 不可变与 `byte[]` 双重 clone；附件临时文件 + `finally` 清理；模板走 sms4j `html(InputStream)`；异常 cause 链；`MailDeps` 探测；`DefaultMailClientProxy`；零日志绑定。

### 5.19 aifei-sms（C｜3/3/3/3）

- **改造项**
  - `SMS-1`（**P0**）：`SmsPlugin` 将具体 `SmsClients.defaultClient()` 注册进 `AopKit` 单例（只注册一次、无同步双检），`stop() → start()` 后注入对象仍持旧 `SmsBlend`（旧凭据/旧厂商）且不报错，并发 start 可能二次注册抛异常 → 参照 email 新增 `internal.DefaultSmsClientProxy`（每次调用现取 `SmsClients.defaultClient()`），`synchronized` 双检注册。
  - `SMS-2`（P1，需决策）：`SmsMessage` 是零发送入口的公共类型（设计明言「保留为职责分离与未来扩展」）→ 删除，根包 5→4；若保留则应提供 `send(SmsMessage)` 让其真正可用。
  - `SMS-3`（P1，需决策）：`SmsClient/SmsKit/SmsMessage` 公共签名写死 `LinkedHashMap<String,String>` → 统一 `Map<String,String>`，边界按需拷贝（核实 sms4j 形参）。
  - `SMS-4`（P2）：README 写了 `SmsKit.send("138...", "短信内容")`，但 `SmsKit` 只有 3 参模板版 → 补 `send(phone, message)` 重载，或改 README 并说明。
  - `SMS-5`（P2）：`AliyunReceiptVerifier` 经 `aifei-tools` 调 HMAC-SHA1（optional 依赖缺失时验签恒 false=全部回执 403，且 design 一处写纯 JDK）→ 内联 JDK `Mac` + `MessageDigest.isEqual`，删 optional 依赖与 `SignHolder`。
  - `SMS-6`（P2）：`SmsSupplierTypes` 的配置键字面量与 setter 分发两处重复 → 映射表驱动一份定义；未知类型错误消息补完整键名。
- **若只做一件事**：`SMS-1`（唯一带真实运行期后果的问题）。
- **应保留**：根包 5→4 后的门面结构与 `SmsKit` 方法（与 email 对称）；不可变 `SmsResult/SmsReceipt`；多通道独立 `SmsBlend` 与默认通道规则；同步发送定位；`SmsIo` 桥接；`SmsHandler` 通道路由/验签前置/监听器异常隔离；白名单。

### 5.20 示例工程（详见 §3.2、§4 共性 6/7）

- **优先级**：`DEMO-1`（ConsoleLog 6 份 5 版，统一为 79 行最小版或由库提供纯控制台 LogFactory，约 -1400 行）；`DEMO-2`（参数绑定统一为类型化 `@Para`，删约 150 行解析样板——需先验证非法数值绑定行为）；`DEMO-8`（清理游离产物：mq-demo 泄漏客户端目录、png、websocket `.iml`）；`DEMO-3`（合并「先 new 再逐行 put」的响应构造，允许 demo 内 3 行帮手）。
- **需用户裁决**：`DEMO-4`（OutCode 两套：4 码组 vs 15 码组）、`DEMO-9`（脚本 host `0.0.0.0` 11 个 vs `127.0.0.1` 3 个；oss `.bat` 硬编码 80）、`DEMO-7`（共用 20 行 `demo.js` 复制进各 demo）、`DEMO-6`（`onStop()` 纯打印是否保留）、HIO 形态统一（实际 7 种指纹；11 类组中 `CorsHandler` 零引用、`ActionPrinter` 仅 mq 可达）——**只能由官方同步源裁剪出单一基线后整体替换，不得在仓库手改同步件**。
- **应保持**：`RootPageService` 根路径 + meta refresh 跳转、`DemoAppConfig` 包位、双平台启停脚本对等、HTTP 恒 200 信封、零外网 mock、`cn/aifei/eco/arch/**` 与 `Generator.java` 同步纪律。
- **单 demo 重点**：mq-demo（D）先等库补 `MqKit.instances()` 再删自建目录解析；http-demo 去手写 parseInt、直接输出 `response.headers()`；job-demo 压 javadoc 与 `DemoRuntimeConfig` 重复解析；audit-demo 三个 25 行 sink 折成 lambda、`configView` 用 `PropKit`；websocket-demo 删 8 处 `requireInjected()` 防御；email/sms demo 等库提供公开校验/探测/默认 `SmsIo` 后删桥接与反射。

---

## 6. 改造清单（按实施批次）

### 批次 0：先修正确性（独立于极简）

| 编号 | 内容 | 模块 | 风险 |
|---|---|---|---|
| SMS-1 | `@Inject SmsClient` 改动态委托代理 + 并发双检注册 | sms | 低，补 stop→start 用例 |

### 批次 1：纯内部收敛（公共 API 零变化，低风险，可立即排期）

| 编号 | 内容 | 估计收益 |
|---|---|---|
| CACHE-3/4/5 | 删不可达 `register`；取用无锁快照；删死代码 | 删热路径全局锁与 O(n) 校验；约 -35 行 |
| HTTP-1 | gzip 直用 `GZIPInputStream`，删 optional `aifei-tools` | -1 依赖 -1 类约 -25 行、-1 失败模式 |
| HTTP-5 | `HttpTimeouts` 并入传输层；头名查找单点 | 约 -80 行 |
| WS-2 | 拆单实现 `Abstract*` 骨架与 `Callback` 双层 | -2 抽象类 -1 接口，约 -120～200 行 |
| MQ-1 | 7 后端订阅/派发/关闭底线收敛 `LocalSubscriptions` | 约 -200 行；底线单点 |
| MQ-2 | 5 后端配置读取 helper 上收 `MqConfig` | 约 -300 行 |
| WEIXIN-6 | `JdkHttpClient` 抽私有 `exchange` | 约 -40～55 行 |
| PAY-6 | 两交易客户端共用长度常量与 `requireText` | 约 -30～40 行 |
| EXCEL-1 | `rows` null 校验抽 `requireRows` | -10 行，去第二遍扫描 |
| I18N-1/2/3 | `DirectiveSupport` 包私有改名；删 `FallbackChain.get`；去测试接缝 | -1 公共类型；约 -25 行 |
| OSS-1/2 | 删 `OssStorageFactory` 3 零引用方法；合并 upload 管线 | 约 -50 行 |
| JOB-1/2/3 | 三载体合一 `JobStore`；删单调用点类/方法；注解读一遍 | 约 -120～150 行 |
| AUDIT-4 | 去 `Throwable[]` hack 与 7 个 final 拷贝 | 约 -25 行，主流程可读 |
| EMAIL-3 | 配置键与默认值单点 | 约 -15 行 |
| SMS-5/6 | 验签内联 JDK，去 `aifei-tools`；配置键单点 | -1 依赖；约 -30 行 |
| TOOLS-1 | 删 `GeoIpState.ReaderFactory/useReaderFactory` | 约 -20 行 |
| TRACE-4 | README lambda 示例 | 文档 |

> 批次 1 合计：**约 -1100～-1500 行**、依赖 -2、一个热路径锁去除、多条「唯一定义点」回归；全程不改公共签名。

### 批次 2：公共面瘦身（模块均为 1.0.0-SNAPSHOT；需先改 `docs/design.md` 并同步测试/门禁/README）

| 编号 | 内容 | 收益 |
|---|---|---|
| TRACE-1/2 | `TraceContext` 降包内；`TraceHandler` 三方式收一 | 公共类型 8→7 / 成员 4→2 |
| WS-1/3/4 | 删 `backendType()`；监听器默认空实现；链式返回自身类型 | 公共方法 -2；监听器最小实现 1 方法 |
| SA-1/2/3 | 删 `SaAnnotationInterceptor`；`setAuth(null)` 抛错；删 2 个测试 getter | -1 公共类型 -4 公共方法 |
| SENT-1/2/3 | `SentinelRuleLoader` 包内化；`enable` 语义对齐或真旁路；还原 System 属性 | -1 公共类型 -4 方法 |
| PAY-1/2/4/5 | 删 `wxpay` 幽灵；`PayHandler/PayIo` 二选一；网关常量入 internal；`PayNotifyUtil` 6→3/4 | -2 internal 类；公共面 -3～8 |
| WEIXIN-1/2/7 | `ApiCaller` 16→7/8；去 `JSONObject`；删 `MiniAppAccountProvider` | 公共类型 -1；公共签名去第三方类型 |
| EMAIL-1/2/4/5 | 删单实现 SPI；`MailResult` 去恒真字段；Builder 15→11；互斥校验前移 | -200 行；公共类型 -1 |
| SMS-2/3/4 | 删 `SmsMessage`；公共签名 `Map`；补 `SmsKit.send(phone,msg)` | 公共类型 5→4 |
| AUDIT-1/2/3 | 8 重载→4；去 6 分组类型与访问器；开关去重 | `AuditEvent` 约 -300 行；嵌套类型 -6 |
| I18N-4 | `PropertiesSource` 只留生产构造器 | -2～3 公共构造器 |
| HTTP-2/3/4 | 删 `HttpAttempt.method()/url()`；重试重载收敛；去 `header(null)` 魔法 | 公共方法 -2、-1 重载 |
| EXCEL-2 | `Excel<T>`（需改冻结签名决策） | 类型安全提前到编译期 |
| DEMO-1/2/8 | ConsoleLog 统一；参数绑定统一；清游离产物 | 自写约 -1550 行 |

### 批次 3：概念模型级 / 冻结面 / 跨仓决策（先决策，后施工）

| 编号 | 内容 | 前置条件 |
|---|---|---|
| MQ-3 | 删除 SPI/Provider/Registry（-9 类 -1 资源，约 -380 行） | 改门禁⑥、契约测试、design 过期表述 |
| MQ-4/5 | 78 键裁剪；订阅句柄 `Subscription`（未来） | 需外部使用方确认；根包 8 类型门禁 |
| CACHE-1/2/7 | TTL 三形态与门面镜像收敛；Redis 38→14 键；构造器可见性 | 1.1.0 冻结基线 → 下一个大版本 + 迁移说明 |
| PAY-3 | 双配置域归并（`pay.apps.*` 内部化） | 影响测试与门禁，需大改决策 |
| WEIXIN-3/4 | 错误契约统一；是否引入 `WeixinPlugin` | 涉及既有测试向量与新增公共类型 |
| DEMO-4/7/9/HIO | 错误码口径、公共 `demo.js`、脚本 host、HIO 单一基线替换 | 用户裁决 + 官方同步源；不在本仓手改同步件 |
| 全局 | 内部注释与 design 双写治理（JOB-4 等）；`XxxErrors` 工厂压缩（LOCK-1/ID-2/JOB 的 JobErrors） | 纯文本，需保留契约措辞 |
| 库 API 增补（由 demo 痛点反推） | `MqKit.instances()`、`IdKit`/`JobKit` 只读查询、`HttpResponse.header(name)`、email/sms 公开 `validate/available` 与默认 `SmsIo`、tools `QrKit.available()/CodecUtil.gzip/Captcha.ttlSeconds()` | 视 API 面纪律逐项决策，只补真实调用所需 |

---

## 7. 路线建议

1. **第一波（低争议、可立即做）**：批次 0 + 批次 1。全部零公共 API 变化，验证只需跑各模块 `mvn clean verify`；收益是约 1100–1500 行代码消失、2 个可选依赖消失、cache 静态调用热路径去锁、mq 共同底线回归单点。
2. **第二波（面向未发布基线的公共面瘦身）**：按模块逐一做设计决策后执行批次 2。建议顺序：`sa-token`（SA-1 性价比最高）→ `pay`（PAY-1）→ `websocket`（WS-1/3）→ `trace`/`sentinel`/`http`/`excel` → `sms`/`email` → `audit`（改动最大，放最后）→ `weixin`（需先定错误契约与去 `JSONObject` 方案）。每模块同步 design/README/测试/门禁，保持 0 failure / 0 error。
3. **第三波（版本级与仓库级决策）**：cache 的 1.2/2.0 兼容策略、mq SPI 与配置键裁剪（涉门禁）、pay 双配置域、weixin 错误契约；demo 统一（ConsoleLog / 参数绑定 / HIO 同步源裁剪 / OutCode / 前端公共 js / 脚本 host）需用户逐项拍板后批量执行。
4. **配套规则建议**（写入模块 AGENTS 或根 AGENTS，防止回潮）：
   - 新增抽象前先回答「第二个实现在哪里」；单一实现不设 SPI（确需预留时在 design 写明触发条件与删除条件）。
   - 开展「概念清单」：每个模块 design 列出公共类型/入口/配置键，删能力时同步清点（防止 `CorsHandler`、`backendType`、`MiniAppAccountProvider` 这类残留）。
   - 共同底线只在公共基类或内部协作者实现，后端只写差异；配置默认值不在两处定义。
   - 内部类型默认包级/private，只有跨包必需才 public，并在 design 标「非承诺 API」。
   - 测试接缝尽量用坏数据/临时文件，不把测试接口带进生产类型。

---

## 8. 应保留的复杂度（防误伤清单）

以下看似「可以砍」，实为契约、门禁或真实差异所必需，极简改造不得触碰：

- **冻结数据格式**：微信 `WxCrypt` 明文布局 / V3 签名串 / `OutMsgXmlBuilder` 节点顺序；cache 物理 key 与空值哨兵；excel 表头映射与单元格字符串化；trace/i18n 的线程上下文边界；`aifei-cache:1.1.0` 已发布调用面。
- **门禁驱动的微类型与接口**：audit 的 `Clock/EventIds/Truncator/SafeInvoker`；job 的 `CronCalculator/JobContainer`（隔离 Quartz 与 aifei）；http 的 `HttpTransport`（离线测试唯一接缝）；lock 的 `LockStore`（隔离 cache 依赖）；oss 的平台白名单表（内核绑定唯一事实来源）。
- **多实现差异**：mq 七个后端的协议对接与 §5.6 差异表；pay 渠道协议与反射读内核响应；email/sms 的 optional 内核探测；websocket 的 RFC6455 细节与背压归属取舍。
- **真实业务概念**：审计 20 要素；websocket 4 状态机与心跳/重连语义；job 单飞续排与两层线程模型；sa-token 的 `SaTokenDao` 22 方法双形态；weixin 25 个消息类型与双 HTTP 抽象；i18n 四级 locale 与两个 ThreadLocal；cache 的 `supportsCas()` 等能力查询。
- **示例工程约定**：`cn/aifei/eco/arch/**` 与 `Generator.java` 同步纪律；`RootPageService` + `redirect.html` 根路径形态；双平台启停脚本对等；HTTP 恒 200 信封与零外网 mock。

---

## 9. 未验证事项与风险

1. **静态评审**：未跑任何构建/测试；每条「零引用」结论基于全仓 grep（main/test/demo），删除前仍需按模块 `AGENTS.md` 跑 `mvn clean verify`。
2. **测试引用未逐项核对**：`CacheValidator.requireValue`、`Config.isValidInstanceName`、`JobTask#instance()/method()`、`LockErrors` 各工厂、`IdErrors` 各工厂、`GeoIpState.ReaderFactory` 等是否被单测直接引用，需在施工前 grep。
3. **公共 API 变更窗口**：除 `aifei-cache`（1.1.0 基线冻结，源码 1.2.0-SNAPSHOT）外，其余库均 1.0.0-SNAPSHOT 未发布，删除公共方法/类型的兼容负担低，但须先更新 `docs/design.md` 与对应门禁、验收/契约测试，再改代码；不得出现「文档写删、测试仍断言」的中间态。
4. **需产品/使用方确认的取舍**：mq 78 键哪些有真实调用；email 第二 Provider 是否有排期；weixin 消息模型是否重大改版；demo 的 OutCode 口径、脚本 host、HIO 同步源基线；`@Para` 类型化绑定对非法数值输入的运行期行为（需 demo 实跑验证）。
5. **局部未核实**：`OssServer` 的 `service.of(InputStream)` 与 `of(byte[])` 返回类型是否一致（影响 OSS-2）；sms4j `sendMessage` 是否强制 `LinkedHashMap`（影响 SMS-3 边界拷贝）；`aifei-sentinel` 的 `sentinel.enable` 真旁路方案与 `SentinelKit` 列表并发安全；`i18n` 的 `DirectiveSupport` 改包级后测试断言所在包。
6. **demo 前端**：仅抽样比对了 email/sms 的 fetch 封装与 mq/tools/oss 的部分脚本，未逐行审查 600+ 行级 JS；前端收敛结论为方向性。
