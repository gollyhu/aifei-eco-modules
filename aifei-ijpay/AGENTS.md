# aifei-ijpay 开发约束

`aifei-ijpay` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、例外登记 §4.3、依赖白名单、门禁）、`docs/testing.md`。

## 专属硬约束

- **依赖**：除 `docs/design.md` §7 登记表外不得新增直接依赖（含测试期 mock 框架）；`cn.aifei:aifei` 为 `provided`，其余内核 / SDK / 渠道构件为 `optional` 且版本锁定（V3 SDK `3.1.89.ALL`、V2 SDK `4.40.1067.ALL`、fastjson、okhttp `4.12.0`、dom4j `2.1.5`、bcprov-jdk18on `1.86`、stripe-java `34.1.0`、七个渠道构件 `3.0.0`）。不得移除两代支付宝 SDK 上的 exclusion；`jackson-databind-nullable` 的排除基于「引用 0 次」，升级 SDK 须重跑该验证；不得再显式引入 `bcprov-jdk15on`。
- **零 DB / 零日志绑定**：全模块禁 `import java.sql.`；pom 直接依赖禁日志门面与绑定；模块日志只走 `cn.aifei.log.Log`，且只在 `internal/IjpayLog.java` 一个文件出现。
- **禁进程级可变全局状态**：不得 `Configuration.setDefaultApiClient` / `getDefaultApiClient`、任意 `*ApiConfigKit`、`Security.addProvider`、`System.setProperty` / `System.getProperties().put`、`ThreadLocal`。唯一例外（见 `docs/design.md` §4.3）：`internal/channels/PaypalChannel.java` 可在装配期 / `stop()` 调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`，且不得使用其线程绑定形态。
- **零联网 / 零容器产物**：`src/test/java` 零 `http://` / `https://` 字面量；`src/main/java` 的 `https://` 只允许出现在 `internal/IjpayGateways.java`；不产出容器构建 / 编排产物，主源码无 `main`。
- **公共面收敛**：根包固定 4 类型（`IjpayException` / `IjpayClient` / `IjpayKit` / `IjpayNotifyKit`）、`client` 固定 9 通道接口、`spi` 固定 2 类型（`IjpayNotify` 嵌套 `Type` / `IjpayNotifyListener`）；公共面第三方类型集合精确等于 `docs/design.md` §4.1 的 24 项，`cn.aifei.*` 与 `java.util.function.*` 为零，禁 `extends com.*` / `implements com.*`。公共面签名不得出现 `internal.*`，仅 `IjpayKit.java` / `IjpayNotifyKit.java` 可 import `internal.*` 做门面转发；公共面不得出现内部行话。`aifei` 包为非承诺接入层，`internal`（含 `internal.channels`）为内部实现。
- **不建结果模型**：交易入参 / 返回值 / 异常即 IJPay 契约，不建 `*OrderResult` / `*QueryResult` / `*RefundResult` 值对象，不做结果字段映射、金额换算、字段重命名；模块自判失败抛 `IjpayException`，IJPay / 渠道 SDK 原生异常与错误响应原样透传。
- **零跨模块依赖**：不得 import `cn.aifei.pay` / `cn.aifei.weixin`，不得修改 `aifei-pay`。

## 门禁（`ArchitectureBoundaryTest` + `IjpayDepsBytecodeTest`，不得放宽）

| # | 断言要点 |
| --- | --- |
| G-01 | 根包 / `client` / `spi` 公共类型集合精确相等；公共面签名无 `internal.*`；仅两个门面可 import `internal.*` |
| G-02 | 公共面第三方类型集合精确等于 24 项白名单；零 `cn.aifei.*` / `java.util.function.*`；无继承第三方类型 |
| G-03 | 零 `import java.sql.`；零 `cn.aifei.weixin` / `cn.aifei.pay` 引用；零 `IJPay-Servlet-` / `IJPay-WxPay` 构件 |
| G-04 | `cn.aifei.*` 只在 `aifei/` 与 `internal/IjpayLog.java`；第三方类型只在登记的内部文件（映射见 `docs/design.md` §9） |
| G-05 | 全部 class major == 52；无 Java 8 后语法 / API（基线见根 `AGENTS.md`）；无继承 IJPay / 支付宝 / Stripe 类型 |
| G-06 | pom 直接依赖集合精确等于 18 项（scope 亦精确）；6 个 exclusion 坐标精确存在 |
| G-07 | 无交易结果值对象、无金额换算、`internal/channels` 无 `put(` / `remove(`、无响应归一映射方法 |
| G-08 | 公共方法签名类型集合 ⊆ 白名单 ∪ JDK / 模块公共类型；无裸 `Object`、`JSONObject`、`okhttp3.*`、`internal.*` |
| A-01~A-04 | 无容器产物；文档无禁用词根；无全局可变状态（仅 `PaypalChannel` 例外且无线程绑定）；测试源码零 URL、主源码 `https://` 仅在 `IjpayGateways` |

门禁不得为兼容错误用法放宽或绕过；必须在 `aifei-ijpay/` 根目录执行。`IjpayDepsBytecodeTest`：classpath 每个 JAR 的 `.class`（跳过 `module-info.class` 与 `META-INF/versions/**`）major ≤ 52；不存在 `dom4j:dom4j` 与 `bcprov-jdk15on`，存在 `org.dom4j:dom4j:2.1.5`、`bcprov-jdk18on:1.86`、`stripe-java:34.1.0`、IJPay 各构件 `3.0.0`。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 通道类型白名单、type→公共接口绑定 | `internal.IjpayTypes` |
| 全局配置键 / 默认值 / 解析 / 校验 | `internal.IjpayConfig` |
| 单通道配置快照、`pay.<name>.*` 收拢、非支付宝必填键 | `internal.IjpayChannelConfig` + `internal.IjpayChannelConfigLoader` |
| 支付宝配置键校验与验签凭据选择 | `internal.AlipayChannelConfig` |
| 证书序列号计算与公钥提取 | `internal.AlipayVerifyKey` |
| 异常构造与消息模板 | `internal.IjpayErrors` |
| 敏感值脱敏与凭据键判定 | `internal.IjpayMask` |
| 凭据文本读取（`@file:` / 内联 PEM / 拒绝 `classpath:`） | `internal.IjpayResource` |
| 表单 / XML 解析、`Map` 防御性拷贝、回调事件字段读取 | `internal.IjpayForms`（`IjpayNotifies`） |
| JSON 回调读取与扁平化（唯一 fastjson 点） | `internal.IjpayJson` |
| 官方网关常量（唯一 `https://` 点） | `internal.IjpayGateways` |
| 回调应答文本 | `internal.IjpayAcks` |
| `cn.aifei.log.Log` 出现点（唯一文件） | `internal.IjpayLog` |
| 可选依赖探测（唯一 `Class.forName` 点） | `internal.IjpayDeps` |
| 运行期注册表、默认通道、装配状态 | `internal.IjpayChannelManager` |
| 验签与参数表契约 | `internal.IjpayVerifier` |
| 内核调用与验签（每 type 一个文件） | `internal.channels.*Channel` |
| PayPal 配置登记 / 注销（唯一例外） | `internal.channels.PaypalChannel` |
| 装配顺序与容器注册；回调路径前缀与状态码 | `aifei.IjpayPlugin`；`aifei.IjpayHandler` |

## 行为契约红线

- **取用校验顺序**：未装配 / 已停止 → 通道不存在 → `wxpay` 未落地 → `clientType == null` → 接口不匹配（消息见 `docs/design.md`）。同通道多次取用同一实例；`defaultClient` 与容器内 `@Inject IjpayClient` 同对象。`wxpay` 可装配但取用与 `IjpayNotifyKit.verify/verifyAndParse` 均抛未落地。
- **验签不改入参**：表单渠道验签前经 `IjpayForms#copy` 防御性拷贝；同一入参 N 次调用结果恒等。
- **支付宝验签**：`verify.<n>` 轮换任一通过即通过；带 `alipay_cert_sn` 时只匹配序列号相等的 `cert`；未带时仅有一张 `cert` 才使用；`key` 类始终可用；单组异常只淘汰该组。
- **证书模式**：`sign-mode=cert` 或存在 `cert` 凭据时装配期要求 BouncyCastle（`IjpayDeps.requireBouncyCastle()`）。
- **`IjpayNotifyKit.verify`**：通过 `true`；签名缺失 / 类型不支持 / 凭据不匹配 / 校验失败 `false`；未知通道 / 未装配 / 已停止 / `wxpay` / `body == null` 抛 `IjpayException`；空白 `body` 按验签失败。
- **`IjpayHandler`**：路径 `/ijpay/notify/<通道名>`；成功 200 应答，失败（验签失败 / 路径非法 / 监听器抛 `IjpayException`）400 应答且不外抛；失败时监听器 0 次。
- **启动失败不留半装配**：`IjpayPlugin#start` 捕获后注销已注册 PayPal 配置并清注册表再重抛；`start()` / `stop()` 幂等；`stop()` 先注销 PayPal 配置再清注册表。

## 测试可注入性

- 每个 `internal/channels/*Channel` 内嵌包级可见委托接口 `Api`，并提供包级构造重载接受委托实例（同包测试注入手工桩，不联网）；委托接口与重载不得进入公共面。
- 验签使用本地密码学运算，测试现场生成密钥 / 证书。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [门禁清单（ArchitectureBoundary…](docs/design.md#9-门禁清单architectureboundarytest-10-例--passthroughgatetest-2-例--ijpaydepsbytecodetest-2-例)、[依赖清单与缺失探测](docs/design.md#7-依赖清单与缺失探测)、[定位与边界](docs/design.md#1-定位与边界) |
| 改配置、装配或生命周期 | [配置模型](docs/design.md#6-配置模型)、[装配（IjpayPlugin#start）](docs/design.md#81-装配ijpaypluginstart) |
| 改行为契约、异常语义或核心流程 | [调用流程](docs/design.md#8-调用流程) |
| 改唯一定义点或跨文件规则 | [跨文件约定](docs/design.md#11-跨文件约定)、[包结构与唯一定义点](docs/design.md#5-包结构与唯一定义点) |
| 改测试、用例或验证命令 | [用例清单](docs/testing.md#3-用例清单)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [常用用法](README.md#3-常用用法)、[参考](README.md#7-参考)、[注意事项与技术难点](README.md#6-注意事项与技术难点) |
| 审查架构极简取舍或做交付前复核 | [极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-ijpay/` 根目录执行**：`mvn -o clean verify`；`mvn -o test -Dtest=ArchitectureBoundaryTest`；`mvn -o test -Dtest=PassthroughGateTest`；`mvn -o test -Dtest=IjpayDepsBytecodeTest`；`mvn -o dependency:tree`。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面固定 4 + 9 + 2 类型（+ 非承诺接入层 3 类型）；不得新增公共类型、方法、配置键或渠道幽灵实现；新增渠道先过设计决策。
- 不得引入交易结果值对象、结果映射层、金额换算、响应归一工具、幂等去重 / 状态机 / 落库。
- 配置只留模块真正消费的键（全局 5 键 + 通道通用 2 键 + 分类型键）。支付内核保持 `optional`；零 DB、零容器产物、零日志绑定。
- 进程级全局状态仅 `PaypalChannel` 例外（见 `docs/design.md` §4.3）且禁线程绑定。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
