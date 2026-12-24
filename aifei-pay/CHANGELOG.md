# 变更日志

本文件记录 `aifei-pay` 的版本变更。版本号遵循语义化版本（MAJOR.MINOR.PATCH），最新版本置顶。
条目只写**使用者可感知的变化**，不罗列源文件名。

---

## [1.0.0-SNAPSHOT] - 2026-12-24（契约收敛：通道前缀配置、验签门面 4 方法、成员精简）

**破坏性变更**：

- 支付宝通道配置直接取 `pay.<name>.*`：删除 `pay.apps.<appId>.*` 内部映射与 `pay.default-app-id` 映射键，报错消息直接指向用户书写的键（如 `pay.alipay-main.env`）。一个通道即一个商户（`default-merchant-id`）；`merchantId` 非空时必须与通道商户一致，否则抛 `PayException`。
- `PayNotifyKit` 删除 `verify(String merchantId, Map)` 与 `verifyAndParse(String merchantId, Map)` 两个重载；参数表形态改用 `verify(channelName, merchantId, PayNotifyRequest.of(params))` / `verifyAndParse(...)`，默认通道的 urlencoded 表单仍为 `verifyForm` / `verifyAndParseForm`。
- 删除零引用成员：`PayNotifyRequest.of(params, headers, body)`、`PayIo.header(String)`、`PayTypes.implemented()` / `PayTypes.isImplemented(String)`。

**其它**：

- Stripe 渠道查单 / 退款的 `total_amount` / `refund_fee` 由「分」数值改为「元字符串」，与其它渠道一致。
- `AlipaySignature` / `ApiClient` 相关内部适配器（`AliPayV3Clients`、`AliPayV2Clients`、`AliPayV3Verifier`、`AliPayV2Verifier`）改为按 `PayConfig` 构造，内部只持有通道唯一应用。

## [1.0.0-SNAPSHOT] - 2026-12-24（极简复审：回调闭环与 V2 验签一致性）

- `PayHandler` 对非法回调路径、非法 urlencoded 报文的处理由「抛出未捕获异常」改为回 `400` 与渠道失败应答，不再向容器外泄异常；行为对已接入方只增不减。
- 回调验签的 `merchantId` 传空 / 空白时回退该通道唯一配置的应用（此前对支付宝通道会报「应用未配置」）；传入未配置的 `merchantId` 仍抛 `PayException`。
- 支付宝 V2 验签器：多凭据轮换时单个凭据校验异常只淘汰该凭据、继续尝试其余候选，与 V3 口径一致（此前会在首个异常处直接判失败）。
- 内部实现清理：删除零引用 `PayAppConfig#signMode()`；空白判断、HTTP 方法常量、分 → 元换算统一复用既有唯一定义点；补齐公共接入层与 V2 适配器的契约注释。

## [1.0.0-SNAPSHOT] - 2026-12-17（命名规范化：表单便捷方法独立命名）

**破坏性变更**：`PayNotifyKit` 的 urlencoded 表单便捷方法更名为 `verifyForm` / `verifyAndParseForm`；`aifei.PayIo#write` 更名为 `reply`（参数序不变）。

- `PayNotifyKit` 原 `verify(String merchantId, String formBody)` 与 `verify(String merchantId, Map<String,String> params)` 同名不同参，调用方需强转消歧；表单形态改用独立动词 `verifyForm` / `verifyAndParseForm`，默认通道参数表形态仍为 `verify` / `verifyAndParse`，显式通道三参签名不变。
- `PayHandler` 按通道写回的成功 / 失败应答文本收敛到唯一应答定义点，`wxpay` 的 JSON 应答与其余通道的 `success` / `failure` 文本逐字不变；`PayIo#write` 统一改为 `reply`（与 `SmsIo#reply` 用词一致）。
- 公共面仍为根包 4 类型、`model` 4 类型、`spi` 2 类型；`PayKit.GATEWAY_SANDBOX` / `GATEWAY_PRODUCTION` 名称与取值不变，javadoc 明确其为支付宝网关。
- 内部实现清理：删除零引用 `PayHolder`，通道装配状态由 `PayChannelManager` 单一持有；V3 / V2 适配器命名对齐为 `AliPayV3Clients` / `AliPayV3PayKernel` / `AliPayV3Verifier` 与 `AliPayV2Clients` / `AliPayV2PayKernel` / `AliPayV2Verifier`，V3 验签器直接实现通道验签契约；V2 / V3 凭据选择收敛到 `PayVerifyKeys.candidates` 单点；删除 `requireKernel()` 别名（统一 `requireV3Kernel()`）与零调用 `isStarted()`；`isCertMode()` 统一为 `certMode()`；未启动异常方法统一为 `notStarted()`（消息逐字不变）。

## [1.0.0-SNAPSHOT] - 2026-11-27（命名合规：验签门面更名）

**破坏性变更**：回调验签公共类型 `PayNotifyUtil` 更名为 `PayNotifyKit`，方法与行为不变。

- 该类型需要从已装配的通道注册表取到验签器 / 默认通道才能工作，未 `PayPlugin.start()` 即失败，属有状态门面而非无状态工具，故后缀由 `Util` 改为 `Kit`。`verify` / `verifyAndParse` 的 6 个重载签名、异常类型与消息逐字不变。
- 模块内 `PayHandler` 与全部测试同步改用新名；不提供旧名兼容层。

## [1.0.0-SNAPSHOT] - 2026-11-26（V2.5 七渠道落地）

- 新增 `qq` / `jdpay` / `unionpay` / `paypal` / `stripe` / `fuiou` / `xpay` 七个真实支付渠道适配器：下单 / 查单 / 退款 / 回调验签完整可用，不再以「适配器未落地」占位。仅 `wxpay` 保留待落地（与 `aifei-weixin` 二选一）。
- 渠道一律通过显式配置 API 构造客户端 / 请求：不使用各渠道 `*ApiConfigKit`、全局 `ThreadLocal` 或进程级缓存；PayPal 用显式 `PayPalApiConfig`，Stripe 用显式 `StripeApiConfig` 取得客户端后走官方 service 与 `constructEvent`。
- `PayTypes` 按渠道补充实际必填键（如 `app-id` / `partner-key` / `des-key` / `api-key` / `webhook-secret` 等），不再统一只写 `default-merchant-id`。
- 依赖新增 8 个 `optional` 构件（七个 IJPay 渠道 + `stripe-java:34.1.0`），版本属性集中；既有 `alipay2` / `alipay3` 的 exclusions 一项未减。

## [1.0.0-SNAPSHOT] - 2026-11-26（V2.1 支付宝版本矩阵）

- 支付宝改为显式版本类型：`type=alipay3` 对接 `IJPay-AliPay-V3`，`type=alipay2` 对接 `IJPay-AliPay` V2；无版本含义的 `alipay` 成为非法类型。
- 新增支付宝 V2 交易适配器与验签器，复用同一套 `PayClient` 公共 API 和通道配置键；V2 / V3 的依赖探测、客户端缓存与验签核心按版本隔离。
- 依赖新增 optional 的 `IJPay-AliPay` 与 `alipay-sdk-java`，并锁定 `fastjson` / `okhttp` 版本以维持 Java 8 字节码门禁。

## [1.0.0-SNAPSHOT] - 2026-11-26（V2.0 结构重构）

**破坏性变更**：模块由「支付宝单通道门面」重构为「基于 IJPay 的多支付通道聚合 SDK」。

- 公共面改为 `PayClient` / `PayKit` / `PayNotifyKit` / `PayException`，新增 `model.PayNotifyRequest`、`spi.PayNotify` / `PayNotifyListener`、`aifei.PayHandler` / `PayIo`；全部 `AliPay*` 类型删除，不提供兼容层。
- 交易动作收敛为 `createOrder(... payType ...)` / `query` / `refund` / `channelName`；支付宝 `QRCODE` / `WAP` / `PAGE` 由 `payType` 选择。
- 配置改为 `pay.default-channel` + `pay.<name>.type` + `pay.<name>.*`；`PayTypes` 白名单覆盖 IJPay 全支付渠道，支付宝已完整迁移，微信及其它渠道按适配器逐项落地。
- 回调采用 `PayNotifyKit.verify` 与 `PayHandler` + `PayNotifyListener` 共存，两者共用同一验签核心；`PayHandler` 按通道写成功/失败应答。
- 本模块保留 `wxpay` 通道，与 `aifei-weixin` 并存、用户二选一，模块间零 import 依赖。

## [1.0.0-SNAPSHOT] - 2026-11-26（V1.1 历史口径）

- 坐标：`io.github.gollyhu:aifei-pay:1.0.0-SNAPSHOT`（`packaging=jar`）
- 公共包：`cn.hg.aifei.pay`；基线：Java 8（产物 class major = 52）
- `-SNAPSHOT` 后缀为本版本的有意保留：模块尚未正式发布到中央仓库

### 新特性

- **三种下单形态**，一个方法一把钥匙：
  - 当面付扫码下单（`precreate`）：产出二维码内容串，载荷类型恒为 `QRCODE`
  - 手机网站支付（`wapPay`）：产出可自提交的表单 HTML 或跳转 URL
  - 电脑网站支付（`pagePay`）：与 H5 同构、渠道不同
  - 三种形态统一返回「载荷 + 载荷类型」两张牌，业务侧无需判断内核返回了什么
- **交易查单**（`query`）：透出交易状态与实付金额；交易不存在时抛 `PayException` 且 `code()` 为 `ACQ.TRADE_NOT_EXIST`，业务可用一个错误码判定「订单不存在」
- **退款**（`refund`）：`outRequestNo` 作为幂等键**原样透传**给支付宝并回显，重试退款不会产生新退款单（去重责任在业务侧，模块只保证幂等键不丢失、不改写）
- **回调验签**，异步通知与同步跳转同一条路径：
  - 普通公钥模式与公钥证书模式**双支持**，同一 appId 可混用
  - **多凭据轮换**：同一 appId 可配置多组验签凭据（`verify.0` / `verify.1` / …），任一通过即通过 —— 证书/密钥轮换期新旧可并存，无需停服切换
  - 证书模式下报文带证书序列号时优先选用序列号匹配的凭据
  - 两种消费方式：布尔语义（`verify`）与「失败即抛异常」语义（`verifyAndParse`）；不改入参、不写缓存，已装配前提下同一入参重复调用结果一致
- **多应用隔离**：`appId` 是每个交易方法的第一参数，每个应用独立客户端实例、独立凭据、独立网关，互不串扰；传 `null` / 空白自动回退 `pay.default-app-id`
- **aifei 框架装配**：提供 `PayPlugin implements Plugin`，加入插件链即完成「解析配置 → 依赖探测 → 预建客户端 → 注册单例」；业务侧只需 `@Inject PayClient`，静态上下文用 `PayKit.defaultClient()` 取同一实例
- **配置即校验**：启动期一次性校验配置合法性（必填项、凭据可读性、网关与环境一致性、凭据序号连续性、证书序列号一致性），非法即失败且不留半装配态；错误消息含键名，凭据一律掩码为 `***（长度 n）`，不会把私钥写进日志
- **依赖缺失可读**：内核或 BouncyCastle 缺失时，装配期抛带补齐提示的 `PayException`，不让 `NoClassDefFoundError` 冒到业务代码
- **金额口径防错**：入参统一「分」（`long ...Fen`，必须 > 0），出参是内核原样透出的元字符串；换算只用 `BigDecimal`，模块内不出现 `double` / `float`

### 依赖与约束

- `cn.aifei:aifei:1.1.2` 为 `provided`：由应用侧自带，不向下游传递
- `IJPay-AliPay-V3:3.0.0`、`alipay-sdk-java-v3:3.1.89.ALL`、`org.dom4j:dom4j:2.1.5`、`org.bouncycastle:bcprov-jdk18on:1.86` 全部为 `optional`：**不引入则不传递**，消费方须显式声明
- `alipay-sdk-java-v3` 的三个排除项不可移除：
  - `dom4j:dom4j`（旧坐标，与 `org.dom4j:dom4j` 冲突）
  - `bcprov-jdk15on`（与 `bcprov-jdk18on` 同名类冲突）
  - `jackson-databind-nullable`（该 SDK 版本中被引用 0 次；**升级 SDK 版本时必须重新验证**）
- `dom4j` 必须锁 `2.1.5`（2.2.0 起字节码为 55，超出 Java 8 基线）
- 运行期仅支持 `charset=UTF-8` 与 `sign_type=RSA2`（内核限制，其它值启动失败）
- `sign-mode=cert` 或验签凭据 `type=cert` 时，**运行期强依赖 `bcprov-jdk18on`**（装配期即探测）
- 模块两处告警日志依赖应用侧已装配日志工厂；在完全没有日志绑定的裸环境中取日志对象会失败，属框架既有契约
- 交易数据零落库：模块无数据库、无状态机、无补单/轮询/对账

### 已知限制

- **`stop()` 后已注入字段仍持旧实例**：`PayKit.defaultClient()` 会立即失败，但框架没有注销 API，已注入的 `PayClient` 字段不会自动置空。请避免在应用生命周期内反复装配
- **凭据归属环境无法机械判定**：模块只能校验 `pay.<name>.env` 必填合法、以及 `gateway-url` 的 host 与环境对应官方网关一致；「这把私钥属于沙箱还是生产」无法由代码判定，需靠配置评审与凭据来源管理兜底（同一套凭据可被同时配置到沙箱与生产应用，模块不会拦截）
- **证书模式强依赖 BouncyCastle**：缺少 `bcprov-jdk18on` 时证书模式一律失败（装配期即报错，不会延迟到首笔请求）
- **不做幂等、不做状态机**：模块只透出 `out_trade_no` / `out_request_no` / `tradeStatus`，去重与状态流转由业务负责；模块不记录已处理通知
- **不做收银台页面与 Servlet 适配**：只产出支付参数与跳转载荷，回调报文以 `String` / `Map` 入参
- **同步跳转报文可能为空**：用户中途放弃支付时不会带回参数，业务需容错
- **异常消息不含 cause 文本**：`PayException` 保留 `cause` 但不把其文本拼进消息，避免凭据或报文外泄

### 已知边界

以下行为依赖支付网关的真实报文，未在真实沙箱环境逐一验证，接入方应在实际环境中确认：

- 回调报文中证书序列号字段名按 `alipay_cert_sn` 固化
- 交易不存在时，内核若返回 `ACQ.TRADE_NOT_EXIST`，模块原样透出该错误码
- `pay.connect-timeout` / `pay.read-timeout` 写入 SDK 客户端；实际生效取决于网关与执行路径
- `pay.page-http-method=GET` 时返回值被标记为 `URL`，可跳转性取决于内核返回形态
- 真实沙箱环境下的首笔下单 / 查单 / 退款联调，以及 `*Content` 与 `*Path` 两种凭据注入形态的等价性
