# aifei-pay 设计文档

本文是 `aifei-pay` 的**设计与契约事实来源**：公共 API 签名、包边界与唯一定义点、配置键、值对象字段、异常语义、门禁与 AC 映射。面向使用者的用法见 [`../README.md`](../README.md)，渠道级配置见 [`channels.md`](channels.md)，开发约束见 [`../AGENTS.md`](../AGENTS.md)，测试事实见 [`testing.md`](testing.md)。

坐标：`io.github.gollyhu:aifei-pay:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.pay`；Java 8（语法与 API 双约束，主 JAR class major = 52）。本模块是**库模块（SDK）**，不是应用工程：无 `AppConfig` / `Launcher` / `service/` / 路由 / 表结构 / UI。

---

## 1. 定位与边界

`aifei-pay` 是**基于 IJPay 的多支付通道聚合 SDK**：一套 `PayClient` 聚合支付宝（V2 / V3）与七个 IJPay 渠道，把「配置 → 下单 / 查单 / 退款 → 回调验签与分发」收口为稳定、可验收的公共契约；换通道只改配置、不改业务代码。

### 1.1 公共面收敛（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | 根包 `cn.hg.aifei.pay` 精确 4 个公共类型：`PayClient` / `PayKit` / `PayNotifyKit` / `PayException` |
| 2 | `model` 精确 4 个值对象：`PayOrderResult` / `PayQueryResult` / `PayRefundResult` / `PayNotifyRequest`；`spi` 精确 2 个类型：`PayNotify` / `PayNotifyListener` |
| 3 | 根包、`model`、`spi` 零第三方与零框架类型（不 import `com.ijpay.*` / `com.alipay.*` / `com.alibaba.fastjson*` / `cn.aifei.*`） |
| 4 | 公共签名只用 `String` / `long` / `boolean` / `Map<String,String>` / `Throwable` 与本模块类型 |
| 5 | 组合优先：不继承任何内核类型（`extends com.ijpay.` / `extends com.alipay.` 被门禁禁止） |
| 6 | `aifei` 包（`PayPlugin` / `PayHandler` / `PayIo`）为非承诺接入层；`internal` 为内部实现，消费方不得引用 |
| 7 | 每类规则只有一个定义点（§3），实现类不得复制 |

`wxpay` 类型已登记但交易适配器未落地：可装配，交易动作抛 `PayException("支付通道适配器未落地：...")`；与 `aifei-weixin` 并存、用户二选一，模块间零 import。

### 1.2 不做清单

不做通知去重与订单状态机（只透出幂等键）；不做落库、对账、补单轮询；不做收银台页面与 Servlet 适配（回调以 `Map` / 表单报文 / `PayIo` 入参）；不做 provider 扩展点；不做进程级 SDK 配置改写（`Configuration` / `*ApiConfigKit` / `Security.addProvider` / `System` 均被门禁禁止）；不引任何日志绑定。

### 1.3 依赖来源与许可

本模块以 Maven 构件依赖第三方内核，**不复制、不 fork、不改写**其源码，并保留署名与许可（逐项表见 [`../README.md`](../README.md) §8）。上游项目：`gitee.com/javen205/IJPay`。本模块自身为 Apache License 2.0。

---

## 2. 依赖与 Java 8 基线

### 2.1 scope 表

依赖声明以模块根 `pom.xml` 为唯一来源（子模块不设 parent，版本统一来自根 BOM `aifei-eco-bom`）。

| 构件 | scope | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei` | `provided` | 生态统一底座，消费方自带 |
| `IJPay-AliPay-V3` / `IJPay-AliPay` | `optional` | 支付宝 V3 / V2 内核（`alipay3` / `alipay2`） |
| `alipay-sdk-java-v3` / `alipay-sdk-java` | `optional` | 显式声明以锁定版本 |
| `org.dom4j:dom4j`、`bcprov-jdk18on` | `optional` | 排除 `dom4j:dom4j` 与 `bcprov-jdk15on` 旧坐标；`bcprov-jdk18on` 为证书模式运行期必需 |
| `fastjson` / `okhttp` | `optional` | 支付宝 V2 运行期依赖 |
| `IJPay-QQ` / `JDPay` / `UnionPay` / `PayPal` / `Stripe` / `FuiYou` / `XPay` + `stripe-java` | `optional` | 七个渠道内核，按 `pay.<name>.type` 选择 |
| `junit:junit` | `test` | — |

不得移除两代 SDK 上的 exclusion；`jackson-databind-nullable` 的排除基于「该 SDK 版本被引用 0 次」的实测结论，升级 SDK 时必须重跑该验证；不得再显式引入 `bcprov-jdk15on`。除本表外不得新增直接依赖，测试替身用包内手工桩。

### 2.2 缺失依赖的可读异常

`internal.PayDeps` 是全模块唯一 `Class.forName` 点（`initialize=false`，避免触发静态初始化）。内核或 BouncyCastle 缺失时，装配期或调用入口转成含缺失坐标与 `optional` 提示的 `PayException`，不让 `NoClassDefFoundError` 冒到调用方。

### 2.3 字节码与排除项依据

- 主 JAR 全部 class major = 52（含嵌套类型，无豁免）。
- `PayDepsBytecodeTest` 遍历 classpath 每个 JAR 的 `.class`，断言 major ≤ 52；**跳过** `module-info.class` 与 `META-INF/versions/**`（多版本目录对 Java 8 运行期不可达）。
- 上游 IJPay 的替代声明要求 `dom4j` 锁 2.1.5（2.2.0 起字节码 55）；实际生效 `org.dom4j:dom4j:2.1.5` 与 `org.bouncycastle:bcprov-jdk18on`。

---

## 3. 包结构与唯一定义点

```
cn.hg.aifei.pay/                          【公共】PayClient / PayKit / PayNotifyKit / PayException
├── model/                                【公共】PayOrderResult / PayQueryResult / PayRefundResult / PayNotifyRequest
├── spi/                                  【公共】PayNotify（嵌套 Type）/ PayNotifyListener
├── aifei/                                【接入层】PayPlugin / PayHandler / PayIo
└── internal/                             【非承诺实现】
    ├── PayConfig / PayAppConfig / PayChannelConfigLoader / PayTypes / PayResource / PayVerifyKey / PayVerifyKeys
    ├── PayChannelManager / DefaultPayClient / PayKernel / PayErrors / PayMask / PayDeps
    ├── PayAmounts / PayTexts / PayResults / PayForms
    ├── AliPayV3Clients / AliPayV3PayKernel / AliPayV3Verifier
    ├── AliPayV2Clients / AliPayV2PayKernel / AliPayV2Verifier
    ├── PayChannelVerifier / UnimplementedPayClient / UnimplementedPayVerifier
    └── channels/                        ChannelConfig / ChannelConfigLoader / ChannelKernel / ChannelPayClient /
                                         ChannelVerifier / ChannelAdapters / ChannelResponses / ChannelAcks /
                                         Qq / Jd / UnionPay / PayPal / Stripe / FuiYou / XPay Kernel
```

第三方类型（`com.ijpay.*` / `com.alipay.*` / `com.stripe.*` / `cn.hutool.*`）只允许出现在 `internal` 白名单文件；`cn.aifei.*` 只允许出现在 `aifei/`（例外：`PayErrors` 与 `AliPayV3Verifier` 使用 `cn.aifei.log.Log`）。

| 规则 | 唯一定义点 |
| --- | --- |
| 通道配置键名 / 默认值 / 解析 / 校验 / 非法消息 | `internal.PayConfig`（支付宝通道）、`internal.channels.ChannelConfigLoader`（七渠道） |
| 通道类型白名单与必填键 | `internal.PayTypes` |
| 通道装配摘要与默认通道 | `internal.PayChannelConfigLoader` |
| 敏感值脱敏 | `internal.PayMask` |
| 异常构造与消息格式 | `internal.PayErrors` |
| 可选依赖探测（`Class.forName`） | `internal.PayDeps` |
| 运行期实例持有与「未装配」消息 | `internal.PayChannelManager` |
| 分 ↔ 元换算、金额正数校验 | `internal.PayAmounts` |
| 交易文本必填与长度上限 | `internal.PayTexts` |
| 凭据文本读取（`@file:` / 内联） | `internal.PayResource` |
| 证书序列号计算与公钥提取 | `internal.PayVerifyKey` |
| 验签凭据选择（V3 / V2 共用） | `internal.PayVerifyKeys` |
| 内核调用（IJPay / SDK 交易 API 出现点） | `AliPayV3PayKernel`、`AliPayV2PayKernel` 与 `channels/*Kernel` |
| 验签（`AlipaySignature` 出现点） | `AliPayV3Verifier`、`AliPayV2Verifier`；渠道验签在各 `channels/*Kernel#verify` |
| urlencoded 解析与 `Map` 防御性拷贝 | `internal.PayForms` |
| 内核响应 → 公共值对象 | `internal.PayResults` |
| 回调应答文本 | `internal.channels.ChannelAcks` |
| `cn.aifei.log.Log` 记录点（仅两处） | `PayErrors`（内核失败 warn）、`AliPayV3Verifier`（验签失败 warn） |
| 装配顺序与容器注册 | `aifei.PayPlugin` |

---

## 4. 术语表

| 术语 | 含义 |
| --- | --- |
| 通道客户端 `PayClient` | 交易动作视图：`createOrder` / `query` / `refund` / `channelName`；每实例绑定一个通道 |
| 门面 `PayKit` | 静态取用入口：`defaultClient()` / `use(name)` / `channels()` 与支付宝官方网关常量；未装配 / 已停止即失败 |
| 验签门面 `PayNotifyKit` | 有状态静态门面：`verify` / `verifyAndParse`（显式通道）与 `verifyForm` / `verifyAndParseForm`（默认通道） |
| 统一异常 `PayException` | 唯一外泄业务失败类型（`extends RuntimeException`），携带可选内核错误码 |
| 配置域 `PayConfig` | 单通道支付宝配置的解析产物，持有唯一 `PayAppConfig` |
| 应用配置 `PayAppConfig` | 不可变配置快照（网关、凭据、超时、回调、有序验签凭据） |
| 验签凭据 `PayVerifyKey` | `type`（`KEY` / `CERT`）+ 凭据内容 + 公钥 + 证书序列号 |
| 内核边界 `PayKernel` / `ChannelKernel` | 包级可见接口，抽象内核调用；**仅供单测注入，非扩展点** |
| 网关环境 `env` | `sandbox` / `production`，决定默认网关并校验 `gateway-url` host 一致性 |
| 同步 / 异步报文 | `return_url`（GET query）与 `notify_url`（POST 表单），统一收敛为 `PayNotifyRequest` |
| 幂等键 | `out_trade_no`（交易）与 `out_request_no`（退款）；模块只透出，不去重 |

---

## 5. 配置模型

通道实例写作 `pay.<name>.*`（`<name>` 不含点号）；`pay.<name>.type` 决定类型；所有通道必须配置 `pay.<name>.default-merchant-id`。通道列表由 `type` 推导，`pay.default-channel` 指向已声明通道（仅一个通道时可省略）。

### 5.1 全局键（`Properties` 源）

| 键名 | 必填 | 默认值 | 合法值 | 说明 |
| --- | --- | --- | --- | --- |
| `pay.default-channel` | 多通道时是 | 单通道取该通道 | 已声明 `<name>` | 默认通道 |
| `pay.connect-timeout` | 否 | `5000` | 正整数（毫秒） | 连接超时 |
| `pay.read-timeout` | 否 | `15000` | 正整数（毫秒） | 读取超时 |
| `pay.page-http-method` | 否 | `POST` | `GET` / `POST` | 支付宝 H5 / PC 下单方式：`POST` → `FORM`，`GET` → `URL` |
| `pay.notify-url` | 否 | 无 | 非空白字符串 | 全局默认异步回调地址 |
| `pay.return-url` | 否 | 无 | 非空白字符串 | 全局默认同步回调地址 |

### 5.2 通道键

`pay.<name>.type` 白名单 10 项：`alipay3` / `alipay2` / `wxpay` / `qq` / `jdpay` / `unionpay` / `paypal` / `stripe` / `fuiou` / `xpay`（无版本含义的 `alipay` 非法）；`wxpay` 仅配置 `default-merchant-id`。

支付宝通道（`alipay3` / `alipay2`）的键直接写在 `pay.<name>.` 下，报错消息也指向这些键：

| 键名 | 必填 | 默认值 | 合法值 | 说明 |
| --- | --- | --- | --- | --- |
| `pay.<name>.env` | **是** | 无 | `sandbox` / `production` | 决定默认网关并校验 `gateway-url` host |
| `pay.<name>.gateway-url` | 否 | 环境对应官方网关 | HTTPS URL | scheme 必须为 `https`，host 必须与环境对应官方网关一致 |
| `pay.<name>.sign-mode` | 否 | `cert` | `cert` / `key` | 签名方式 |
| `pay.<name>.private-key` | **是** | 无 | PEM / `@file:` / 裸 Base64 | 应用私钥（RSA PKCS#8） |
| `pay.<name>.app-cert` | `cert` 模式必填 | 无 | PEM / `@file:` | 应用公钥证书 |
| `pay.<name>.root-cert` | `cert` 模式必填 | 无 | PEM / `@file:` | 支付宝根证书 |
| `pay.<name>.charset` | 否 | `UTF-8` | `UTF-8` | 内核仅支持 UTF-8 |
| `pay.<name>.sign-type` | 否 | `RSA2` | `RSA2` | 内核仅支持 RSA2 |
| `pay.<name>.verify.<n>.type` | **是**（`n=0` 起） | 无 | `cert` / `key` | 验签凭据类型 |
| `pay.<name>.verify.<n>.value` | **是** | 无 | PEM / `@file:` | `cert` → 支付宝公钥证书；`key` → 支付宝公钥 |
| `pay.<name>.verify.<n>.cert-sn` | 否 | 自动计算 | 32 位小写 hex | 显式配置时必须与证书实际序列号一致 |

校验规则（启动期违反即 `PayException`，消息含键名；凭据类值经 `PayMask` 显示为 `***（长度 n）`，`cert-sn` 只显示前 8 位）：类型须在白名单内；`default-merchant-id` 与支付宝 `env` 必填；`gateway-url` 的 scheme / host 须与 `env` 一致；`cert` 模式 `app-cert` / `root-cert` 必填；`verify.<n>` 序号从 0 起连续、`type` 与 `value` 成对；凭据文件必须可读且非空。`@file:` 前缀按 UTF-8 读文件，否则视为内联 PEM；不支持 `classpath:`。

### 5.3 七渠道配置

凭据与业务键按渠道定义（必填键见 [`channels.md`](channels.md) §3.3）。`pay.<name>.*` 中除 `type` / `default-merchant-id` 外的键原样收入通道快照（支持 `@file:`）；`notify-url` / `return-url` 缺省回退全局键；`currency` 默认 `CNY`。

---

## 6. 公共 API 逐字签名（门禁 G-01 / G-02 判定依据）

### 6.1 `PayClient`

```java
public interface PayClient {
    PayOrderResult createOrder(String merchantId, String outTradeNo, long amountFen, String subject,
                               String payType, String returnUrl, String notifyUrl, Map<String, String> options);
    PayQueryResult query(String merchantId, String outTradeNo);
    PayRefundResult refund(String merchantId, String outTradeNo, String outRequestNo, long refundFen,
                           String refundReason);
    String channelName();
}
```

`merchantId`：空白取通道 `default-merchant-id`，非空必须与之一致（否则 `PayException`）。`amountFen` / `refundFen`：单位分且 `> 0`。调用方参数写错（空白 / 超长单号、`<= 0` 金额）抛 `IllegalArgumentException`。

### 6.2 `PayKit`

```java
public final class PayKit {
    public static final String GATEWAY_SANDBOX;
    public static final String GATEWAY_PRODUCTION;
    public static PayClient defaultClient();
    public static PayClient use(String channelName);
    public static Set<String> channels();
}
```

两个常量是支付宝官方网关（沙箱 / 生产），仅作 `pay.<name>.gateway-url` 的合法取值来源；未装配 / 已停止抛 `PayException("支付客户端未装配或已停止")`。

### 6.3 `PayNotifyKit`

```java
public final class PayNotifyKit {
    public static boolean verify(String channelName, String merchantId, PayNotifyRequest request);
    public static boolean verifyForm(String merchantId, String formBody);
    public static PayNotify verifyAndParse(String channelName, String merchantId, PayNotifyRequest request);
    public static PayNotify verifyAndParseForm(String merchantId, String formBody);
}
```

- `verifyForm` / `verifyAndParseForm` 走默认通道；参数表形态用 `PayNotifyRequest.of(params)` 构造入参。
- 不改入参（内部 `PayForms.copy`）、不写缓存；已装配前提下同一入参重复调用结果恒等。
- 显式通道调用从 `PayChannelManager` 取该通道验签器；`verifyAndParse` 失败抛 `PayException`（消息含「回调验签失败」与 merchantId，不含报文内容与凭据）。
- `merchantId` 空白回退通道唯一应用；非该通道商户抛 `PayException`。
- `request` 为 `null`，或 `params` 与 `body` 均为空，抛 `PayException`。
- 验签规则：缺 `sign` 失败；`sign_type` 非 `RSA2` 失败；候选凭据由 `PayVerifyKeys.candidates` 选出、任一通过即通过；`alipay_cert_sn` 匹配不到任何证书凭据时失败；无 `alipay_cert_sn` 且配多张证书时不猜测凭据（仅当只有一张证书时可直接使用）。
- `PayNotify.type()`：报文含 `refund_fee` 或 `out_request_no` 非空判为 `REFUND`，否则 `TRADE`。

### 6.4 `PayException`

```java
public class PayException extends RuntimeException {
    public PayException(String message);
    public PayException(String message, Throwable cause);
    public PayException(String message, String code, Throwable cause);
    public String code();
}
```

`code()` 透出内核错误码（如 `ACQ.TRADE_NOT_EXIST`），本模块自检类失败为 `null`。内核错误码提取口径：优先返回 `String` 的 `getCode()`（`ApiException#getCode()` 返回 `int` HTTP 状态码，会被跳过）；否则取 `getResponseBody()` 或异常消息文本中的 JSON `code` 字段。`cause` 保留但不进入消息文本。

### 6.5 值对象（`model` / `spi`）

| 类型 | 工厂 / 构造 | 字段访问器 |
| --- | --- | --- |
| `PayOrderResult` | `of(Channel, outTradeNo, tradeNo, PayloadType, payload)` | `channel()` / `outTradeNo()` / `tradeNo()` / `payloadType()` / `payload()`；嵌套枚举 `Channel{QRCODE,WAP,PAGE}`、`PayloadType{QRCODE,URL,FORM}` |
| `PayQueryResult` | `of(outTradeNo, tradeNo, tradeStatus, totalAmount, buyerPayAmount, sendPayDate)` | 同名 6 个访问器 |
| `PayRefundResult` | `of(outTradeNo, tradeNo, outRequestNo, refundFee, fundChange, gmtRefundPay)` | 同名 6 个访问器 |
| `PayNotifyRequest` | `of(Map params)`、`of(Map headers, String body)` | `params()` / `headers()` / `body()`（Map 为不可变副本，缺省空表） |
| `PayNotify` | 公共构造（供验签层装配） | `channelName()` / `merchantId()` / `type()` / `outTradeNo()` / `tradeNo()` / `outRequestNo()` / `tradeStatus()` / `totalAmount()` / `rawBody()` / `params()`；派生 `refundFee()`（取 `params.refund_fee`）与 `appId()`（取 `params.app_id`）；嵌套枚举 `Type{TRADE,REFUND}` |
| `PayNotifyListener` | 接口 | `onNotify(PayNotify)` |

字段缺失一律归一为空串，不用 `null`（`merchantId` 除外）。金额入参是「分」（`long`），出参是内核原样透出的「元字符串」（Stripe 由内核的分值换算为元字符串）。

### 6.6 接入层（`aifei`，非承诺 API）

```java
public class PayPlugin implements Plugin { public PayPlugin(Prop prop); void start(); void stop(); }
public final class PayHandler { public PayHandler(PayIo io, List<PayNotifyListener> listeners); public void handle(); }
public interface PayIo { String path(); String param(String); Map<String,String> params();
                         Map<String,String> headers(); String body(); void reply(int status, String response); }
```

- `PayPlugin`：`start()` 幂等；任一通道装配失败即清空注册表后重抛，不留半装配态；`stop()` 只清门面（容器无注销 API，已注入字段仍持旧实例属已知边界）。
- `PayHandler`：路径 `/pay/notify/<通道名>`；`merchantId` 取查询参数 `merchantId`；有报文体时按「请求头 + 表单报文」入参，否则取查询参数；成功回 `200` + 渠道成功应答，验签失败 / 路径或报文非法 / 监听器抛 `PayException` 回 `400` + 渠道失败应答（`wxpay` 为 JSON，其余为 `success` / `failure`）。

---

## 7. 调用流程

### 7.1 装配（`PayPlugin#start`）

`pay.<name>.type` 推导通道 → 校验白名单与必填键 → 定默认通道 → 逐通道装配：`alipay3` / `alipay2` 走 `PayConfig.parse(properties, name, merchantId)` → 内核依赖探测 →（证书模式）BouncyCastle 探测 → 预建客户端 → 注册客户端与验签器；`wxpay` 注册占位实现；七渠道走 `ChannelConfigLoader.load` → `ChannelAdapters` 构建。全部成功后置 `started` 并向容器注册 `@Inject PayClient` 单例（默认通道客户端）。

### 7.2 下单（`createOrder`）

支付宝通道：`payType` 空白按 `QRCODE`；`QRCODE` → `precreate`（`FACE_TO_FACE_PAYMENT`，`payloadType=QRCODE`）；`WAP` → `alipay.trade.wap.pay`（`QUICK_WAP_WAY`）；`PAGE` → `alipay.trade.page.pay`（`FAST_INSTANT_TRADE_PAY`）；其它 `payType` 抛 `PayException`。页面类下单走 `GenericExecuteApi.pageExecute`（不走内核静态方法），`biz_content` 装业务参数、`return_url` / `notify_url` 平铺为公共参数；`payloadType` 由 `pay.page-http-method` 决定（`POST` → `FORM` 自提交表单，`GET` → `URL`）。回调地址取值：显式入参优先，其次全局配置，均缺抛 `PayException`。

七渠道：公共参数 `merchant_id` / `currency`；`QRCODE` / `NATIVE` → `precreate`（`payloadType=QRCODE`）；其余 → `pagePay`（`payloadType=URL`）；`options` 最后写入报文（可覆盖同名键，属高级通道）。

### 7.3 查单 / 退款

- 查单：内核 `query`，结果经 `PayResults.toQueryResult`；支付宝交易不存在时内核错误码透出为 `code() = ACQ.TRADE_NOT_EXIST` 并抛 `PayException`。
- 退款：`outRequestNo` 原样透传（模块不去重），`PayRefundResult.outRequestNo()` 回显；支付宝 `refund_reason` 空白时不传。
- 七渠道金额以「分」传入内核报文，响应由 `ChannelResponses` 转扁平 `Map` 后经 `PayResults` 转换。

### 7.4 回调验签

`PayHandler` 与 `PayNotifyKit` 共用同一 `PayChannelVerifier`；支付宝 V3 / V2 由 `PayVerifyKeys.candidates` 选出凭据列表、逐凭据调用内核 `rsaCheckV1`（V2 单个凭据异常只淘汰该凭据）。证书内容由 `PayVerifyKey` 用 `AntCertificationUtil.getCertSN/getCertPublicKey(content)` 计算序列号与公钥（不得使用只接受路径的 SDK 静态方法，也不得使用已废弃的 `rsaCertCheckV1/V2`）。

---

## 8. 架构门禁（`ArchitectureBoundaryTest`，10 例）

扫描 `src/main/java`（部分附加项另扫 `src/test/java` 与文档）源码文本，扫描前剥离注释；**必须在 `aifei-pay/` 根目录执行**。

| 编号 | 测试方法 | 断言 |
| --- | --- | --- |
| G-01 | `g01PublicSurfaceExact` | 根包 4 类型、`model` 4 类型、`spi` 2 类型集合精确相等且 `public`；三个嵌套枚举为 public |
| G-02 | `g02NoThirdPartyInPublicSurface` | 根包 / `model` / `spi` 不 import 或继承 `com.ijpay.*` / `com.alipay.*` / `com.alibaba.fastjson*` / `cn.aifei.*` |
| G-03 | `g03NoSqlAndNoOtherChannels` | 无 `import java.sql.`、无 `cn.aifei.weixin` 代码引用、无 `IJPay-Servlet-` 构件引用 |
| G-04 | `g04LayerBoundary` | `cn.aifei.*` 仅在 `aifei/`，例外表精确等于 `{PayErrors, AliPayV3Verifier} → cn.aifei.log.`；`com.ijpay.*` / `com.alipay.*` / `com.stripe.*` / `cn.hutool.*` 仅限登记的内部文件 |
| G-05 | `g05Java8AndBytecode` | `target/classes` 全部 class major == 52；源码无 Java 8+ 语法 / 集合工厂；无继承内核类型 |
| G-06 | `g06DependencyDiscipline` | pom 直接依赖集合精确等于 18 项（scope 亦精确）；无日志绑定；六个 exclusion 精确存在 |
| 附加 ① | `a01NoContainerArtifacts` | 无容器化产物；`src/main/java` 无 `public static void main(String[]` |
| 附加 ② | `a02NoForbiddenDocWord` | `README.md` / `AGENTS.md` / `docs/**/*.md` 不含项目禁用词根 |
| 附加 ③ | `a03NoGlobalMutableState` | 无进程级全局状态改写片段（`Configuration.setDefaultApiClient` / `*ApiConfigKit` / `Security.addProvider` / `System.setProperty` 等） |
| 附加 ④ | `a04OfflineOnly` | `src/test/java` 零 `http://` / `https://` 字面量；`src/main/java` 的 `https://` 仅允许 `PayKit` 两个网关常量 |

门禁不得放宽或绕过；断言变更必须先改本文对应章节。`PayDepsBytecodeTest`（2 例）独立承载依赖侧字节码断言（§2.3）。

---

## 9. AC 映射

| AC | 需求 | 实现点 | 用例 / 门禁 |
| --- | --- | --- | --- |
| AC-01 | 装配与生命周期 | `PayPlugin` + `PayChannelManager` | `PayPluginTest`、`PayKitTest` |
| AC-02 | Java 8 字节码 | `pom.xml` + 全部源码 | `PayDepsBytecodeTest`、G-05 |
| AC-03 | 公共面数量 | 根包 / `model` / `spi` | G-01 |
| AC-04 | 零第三方类型 | 公共面签名 | G-02、G-04 |
| AC-05 | 配置非法即失败 | `PayConfig` + `PayMask` + `PayErrors` | `PayConfigTest`、`PayErrorsTest` |
| AC-06 | 扫码下单 | `DefaultPayClient#createOrder` + `AliPayV3PayKernel` | `PayOrderTest` |
| AC-07 | H5 / PC 下单 | 同上 + `pay.page-http-method` | `PayOrderTest`、`PayAmountTest` |
| AC-08 | 查单 | `PayResults#toQueryResult` | `PayQueryTest` |
| AC-09 | 退款 | `PayResults#toRefundResult` | `PayRefundTest` |
| AC-10 | 公钥验签 | `AliPayV3Verifier` + `PayVerifyKeys` | `PayVerifyKeyTest` |
| AC-11 | 证书验签 | 同上 | `PayVerifyCertTest` |
| AC-12 | 同步 / 异步报文 | `PayForms` + `PayNotifyKit` | `PayVerifyFormTest` |
| AC-13 | 凭据轮换 | `PayAppConfig#verifyKeys` + 两版验签器 | `PayVerifyKeyTest`、`PayVerifyCertTest` |
| AC-14 | 幂等边界 | `PayNotify` + `PayForms#copy` | `PayIdempotencyTest` |
| AC-15 | 环境切换 | `PayConfig`（env / gateway-url 一致性） | `PayEnvTest` |
| AC-16 | 多商户 / 多通道 | `PayConfig.resolve` + `PayChannelManager` | `PayMultiAppTest` |
| AC-17 | 依赖缺失可读异常 | `PayDeps` | `PayDepsTest` |
| AC-18 | 异常收敛 | `PayErrors` | `PayErrorsTest` |
| AC-19 | 依赖 scope | `pom.xml` | G-06 |
| AC-20 | 零 DB / 零 weixin 依赖 | 全部源码 | G-03 |
| AC-21 | 依赖内核不复制 | §1.3 | `PayKernelAttributionTest` |
| AC-22 | 构建 | 全部 | `mvn clean verify` |
| 多渠道 | 七渠道 + 通道注册 + 入站闭环 + V2 版本矩阵 | `channels/*`、`PayChannelManager`、`PayHandler` | `PayChannelsTest`、`PayChannelManagerTest`、`PayHandlerTest`、`PayAlipayVersionTest` |

---

## 10. 已知边界与未验证项

### 10.1 边界

- 不做幂等、状态机、补单 / 轮询、落库对账；`stop()` 后容器已注入字段仍持旧实例。
- 凭据与环境无法机械绑定：只校验 `env` 与网关 host 一致。
- 证书模式强依赖 `bcprov-jdk18on`（装配期探测）。
- 同一通道内只有一个商户 / 应用（`default-merchant-id`）；多商户即多通道。
- 支付宝内核仅支持 `charset=UTF-8` 与 `sign_type=RSA2`。
- 七渠道 `options` 在报文末尾写入，可覆盖同名核心字段。

### 10.2 未验证项（需真实沙箱）

| 编号 | 项 | 现状 |
| --- | --- | --- |
| V-1 | 回调证书序列号字段名为 `alipay_cert_sn` | 按设计假设固化行为，待实机抓取 notify 报文 |
| V-2 | 交易不存在时内核稳定返回 `ACQ.TRADE_NOT_EXIST` | 模块侧只要内核给出错误码即透出，内核行为待实机 |
| V-3 | `setConnectTimeout` / `setReadTimeout` 是否被请求路径消费 | 赋值已断言，消费待实机 |
| V-4 | `pay.page-http-method=GET` 时内核返回可跳转 URL | 模块侧已断言类型为 `URL`，内核返回形态待实机 |
| V-5 | `*Content` 形态与 `*Path` 形态等价性 | 已按 SDK 源码核对并固化为行为 |

---

## 11. 极简设计取舍

- 公共面固定为根包 4 类型 + `model` 4 值对象 + `spi` 2 类型（另有非承诺接入层）；不把 IJPay / 渠道 SDK 类型带出。
- 基于 IJPay 二次封装，不自研签名 / 验签 / 请求协议；渠道差异收进 `internal`，交易签名保持渠道无关。
- 一个通道即一个商户：配置直接取通道前缀 `pay.<name>.*`，不设第二套映射键。
- 金额入参统一「分」（`long`），出参元字符串；`merchantId` 为交易方法首参；失败统一 `PayException`；不引入 Money 对象、幂等框架或状态机。
- 零存储、零 DB、零日志绑定；不做全局 SDK 配置改写。
- 未落地通道仅保留 `wxpay` 占位并明确报错，不伪造成功。

完整准则见 [`../../docs/极简设计准则.md`](../../docs/极简设计准则.md)。
