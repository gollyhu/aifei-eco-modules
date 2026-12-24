# aifei-ijpay 设计文档

> 系统架构师 贾苟思（Jia） · 交付负责人 婷立德 · 需求分析师 芬西施
> 本文是 `aifei-ijpay` 的**设计与契约事实来源**：公共 API 逐字签名、公共面第三方类型白名单、包结构与唯一定义点、配置键、异常语义、门禁与需求映射。需求事实来源见 [`prd.md`](prd.md)；面向使用者的用法见 [`../README.md`](../README.md)，开发约束见 [`../AGENTS.md`](../AGENTS.md)，测试事实见 [`testing.md`](testing.md)。
> 坐标：`io.github.gollyhu:aifei-ijpay:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.ijpay`；Java 8（`source`/`target` 1.8，主 JAR 全部 class major = 52）。本模块是**库模块（SDK）**，不是应用工程：无 `AppConfig` / `Launcher` / `service/` / 路由 / 表结构 / UI。

---

## 1. 定位与边界

`aifei-ijpay` 是 **IJPay 3.0.0 的极简透传封装 SDK**：把「多通道配置装配 → 按通道取用客户端 → 透传 IJPay 原生交易 API → 委托原生验签 → HIO 回调入站闭环」收口为最小公共面；业务持有的入参与返回值**就是 IJPay / 渠道 SDK 原生模型**，模块内不存在交易结果值对象与结果映射层。

### 1.1 公共面收敛（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | 根包 `cn.hg.aifei.ijpay` 精确 4 个公共类型：`IjpayException` / `IjpayClient` / `IjpayKit` / `IjpayNotifyKit` |
| 2 | `client` 包精确 9 个通道客户端接口：`Alipay3Client` / `Alipay2Client` / `StripeClient` / `QqClient` / `JdpayClient` / `UnionpayClient` / `FuiyouClient` / `XpayClient` / `PaypalClient`；`spi` 包精确 2 个类型：`IjpayNotify` / `IjpayNotifyListener` |
| 3 | `aifei` 包（`IjpayPlugin` / `IjpayHandler` / `IjpayIo`）为**非承诺接入层**；`internal`（含 `internal.channels`）为内部实现，消费方不得引用 |
| 4 | 公共面（根包 + `client` + `spi`）第三方类型**仅限 §4 登记白名单**（24 项，集合精确断言）；框架类型（`cn.aifei.*`）在公共面**仍为零**；`java.util.function.*` 仍为零 |
| 5 | 交易入参 / 返回值 / 异常即 IJPay 契约：不建 `*OrderResult` / `*QueryResult` / `*RefundResult` 值对象，不做结果字段映射，不做金额单位换算，不重命名请求字段 |
| 6 | 模块自判失败抛 `IjpayException`；IJPay / 渠道 SDK 的原生异常与原生错误响应**原样透传**（不吞、不包装、不伪装成功） |
| 7 | 每类规则只有唯一定义点（§5），实现类不得复制 |

### 1.2 不做清单

不做交易结果值对象与映射层；不做金额换算与交易参数校验；不做幂等去重 / 订单状态机 / 落库 / 对账（幂等键由业务从原生模型或回调事件取得）；不做收银台页面与 UI；不做 Servlet 适配层；不复制 / fork 改写 IJPay 源码；不做配置热更新；不修改 `aifei-pay`、不引 `cn.aifei.pay` / `cn.aifei.weixin` 任何类型；不引日志门面 / 绑定；除 `paypal` 通道在 `internal/channels/PaypalChannel.java` 中向 `PayPalApiConfigKit` 的登记调用（用户裁决方案 B，唯一登记例外，见 §2.5、§4.3、§9 `A-03`）外，不调用任何进程级 SDK 全局配置或线程绑定传参。

**本期不提供交易的通道 / 动作**：仅 `wxpay`（已登记占位，交易与验签均抛可读 `IjpayException`）。`paypal` 为落地通道，**交易与验签均落地**：交易按 IJPay-PayPal 原生入口 `PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)` 透传（`PaypalClient`），装配期由 `PaypalChannel` 向进程级 `PayPalApiConfigKit` 注册该通道配置——此为**唯一登记例外**（用户裁决方案 B，见 §2.5），`paypal` 回调验签与事件解析仍为模块侧 JDK 实现（IJPay-PayPal 无验签 API）。

### 1.3 依赖来源与许可

以 Maven 构件依赖第三方内核（IJPay 3.0.0、支付宝 SDK、stripe-java、BouncyCastle 等），不复制、不 fork、不改写其源码，保留署名与许可。上游：`gitee.com/javen205/IJPay`。本模块为 Apache License 2.0。

---

## 2. 选型与实证

### 2.1 默认技术栈偏离情况

| 层 | 默认栈 | 本模块 | 结论 |
| --- | --- | --- | --- |
| 语言 / 构建 | Java 8 + Maven | Java 8 + Maven | 一致 |
| 服务端 / 数据层 / 前端 | Undertow + Aifei、Aifei Db、静态页 | **不适用**（库模块：无 App / Launcher / service / 路由 / 表 / UI） | 按用户确认的模块类型（PRD 文头） |
| 装配形态 | Aifei 插件 + 配置中心 | `IjpayPlugin implements cn.aifei.plugin.Plugin`，配置源 `cn.aifei.util.Prop` | 与 `aifei-pay` 同构 |

**唯一规格偏离**：公共面允许登记白名单内的第三方类型（用户裁决「透传 IJPay 原生 API」），门禁口径改写与根 `AGENTS.md` 登记见 §4。无其它偏离；未以「不可用由」弃用任何默认栈组件（编辑器/依赖/构建均真实使用：`mvn -o clean verify`）。

### 2.2 实证方法（可复现）

依赖与 API 事实全部取自本机 Maven 仓库 `C:/IDEs/apache-maven-repository` 的**实际构件字节码**（非记忆）：

```bash
javap -classpath <jar> <class>                     # 类型 / 方法签名
javap -classpath <jar> -c -p <class>               # 方法字节码，核对是否触碰进程级配置
unzip -l <jar> | grep "\.class"                    # 类清单（核对有无某能力类）
mvn dependency:tree                                # scope 与 exclusion
```

核对结论均落在 §2.4（显式入口表）与 §2.5（两条硬约束发现）。

### 2.3 依赖与字节码事实

- 根 BOM 已管理本模块全部第三方坐标与版本（`ijpay.version=3.0.0`、`alipay.v2.version=4.40.1067.ALL`、`alipay.v3.version=3.1.89.ALL`、`fastjson.version=2.0.66`、`okhttp.version=4.12.0`、`dom4j.version=2.1.5`、`bcprov.version=1.86`、`stripe.version=34.1.0`），模块 pom **不新增版本号**，只 import `aifei-eco-bom`。
- 不可用时点已由 `aifei-pay` 对同版本构件实证（主 JAR major = 52；`dom4j` 锁 2.1.5，2.2.0 起字节码 55；`alipay-sdk-java-v3` 对 `jackson-databind-nullable` 的引用为 0 次；`bcprov-jdk15on` 与 `bcprov-jdk18on` 同名类冲突）。**升级任何 IJPay / SDK 构件前必须重跑 `dependency:tree` + 字节码断言**。

### 2.4 逐渠道显式入口核对（PRD `P-3`）

口径：入口是否**显式传入配置 / 客户端 / 网关 / 凭据**，且方法体内**不触碰**进程级 `*ApiConfigKit`、`PayPalApiConfigKit`、`StripeApiConfigKit`、`AccessTokenKit`、`ThreadLocal`、`Configuration.setDefaultApiClient`。字节码核对见 §2.2 命令。唯一例外是 `paypal` 交易：入口显式传 `PayPalApiConfig`，但 IJPay 内部 token 缓存未命中原生回落 `PayPalApiConfigKit`，按用户裁决方案 B 由装配期登记满足（§2.5）。

| type | 动作 | IJPay 3.0.0 显式入口（入口类#方法） | 显式 | 纳入透传面 |
| --- | --- | --- | --- | --- |
| `alipay3` | 下单（扫码） | `com.ijpay.alipay.v3.AliPayTradeApi#precreate(AlipayTradePrecreateModel)`，实例 `new AliPayTradeApi(com.alipay.v3.ApiClient)`；`ApiClient` 由 `setBasePath` + `setAlipayConfig(com.alipay.v3.util.model.AlipayConfig)` 显式构建（`appId` 取通道 `default-merchant-id`） | 是（字节码 0 处 `*ApiConfigKit`/`ThreadLocal`） | 是 |
| `alipay3` | 下单（页面类） | `com.alipay.v3.util.GenericExecuteApi#pageExecute(String, String, Map)`，实例 `new GenericExecuteApi(ApiClient)` | 是 | 是 |
| `alipay3` | 查单 / 退款 | `AliPayTradeApi#query(AlipayTradeQueryModel)` / `#refund(AlipayTradeRefundModel)` | 是 | 是 |
| `alipay3` | —（禁） | `AliPayApiConfigKit` + `AliPayTradeApi()` 无参形态 | 否 | 否（不调用） |
| `alipay2` | 下单（扫码） | `com.ijpay.alipay.AliPayApi#tradePrecreatePayToResponse(AlipayClient, Boolean, AlipayTradePrecreateModel, String notifyUrl)`；客户端由 `AliPayApiConfig.builder()…buildByCertContent()/build()` → `getAliPayClient()` 显式构建 | 是（显式 client 重载字节码 0 处 kit） | 是 |
| `alipay2` | 查单 / 退款 | `AliPayApi#tradeQueryToResponse(AlipayClient, Boolean, AlipayTradeQueryModel)` / `#tradeRefundToResponse(AlipayClient, Boolean, AlipayTradeRefundModel)` | 是 | 是 |
| `alipay2` | 下单（H5 / PC） | `AliPayApi#wapPayStr(AlipayClient, AlipayTradeWapPayModel, String, String)` / `#tradePage(AlipayClient, AlipayTradePagePayModel, String, String)` | 是 | 是 |
| `alipay2` | —（禁） | 不带 `AlipayClient` 的重载（内部读 `AliPayApiConfigKit`） | 否 | 否 |
| `qq` | 下单 / 查单 / 退款 | `com.ijpay.qqpay.QqPayApi#unifiedOrder(Map)` / `#orderQuery(Map)` / `#orderRefund(Map, String certPath, String certPassword)`（静态显式参数，字节码 0 处 kit） | 是 | 是 |
| `jdpay` | 下单 / 查单 / 退款 | `com.ijpay.jdpay.JdPayApi#uniOrder(String xml)` / `#queryOrder(String xml)` / `#refund(String xml)`（JSON/XML 与密钥由调用方按 IJPay 原生模型生成） | 是 | 是 |
| `unionpay` | 下单 / 查单 / 退款 | `com.ijpay.unionpay.UnionPayApi#execution(String gatewayUrl, Map)`（动作由 `params.service` 决定） | 是 | 是 |
| `stripe` | 下单 / 查单 / 退款 | `com.stripe.StripeClient`（由 `com.ijpay.stripe.StripeApi#getStripeClient(StripeApiConfig)` 显式取得）→ `v1().paymentIntents().create(PaymentIntentCreateParams)` / `.retrieve(String)` / `v1().refunds().create(RefundCreateParams)` | 是 | 是 |
| `stripe` | —（禁） | `StripeApi#getStripeClient()` 无参 / `paymentIntents()` 等静态入口（走 `StripeApiConfigKit` 与进程级默认） | 否 | 否 |
| `fuiyou` | 下单 / 查单 / 退款 | `com.ijpay.fuiyou.FuiYouPayApi#execution(FuiYouApiEnum, Map)`（`FuiYouApiType.UNIFIED_ORDER` / `ORDER_QUERY` / `REFUND`） | 是 | 是 |
| `fuiyou` | —（禁） | `FuiYouPayApi#unifiedOrder(Map)` / `#orderQuery(Map)` / `#refund(Map)`（字节码：读 `FuiYouPayApiConfigKit.getFuiYouPayApiConfig()`） | 否 | 否 |
| `xpay` | 下单 / 查单 / 退款 | `com.ijpay.xpay.PayApi#exePost(String serverUrl, PayUrl url, Map)` | 是 | 是 |
| `paypal` | 下单 / 查单 / 退款 | `com.ijpay.paypal.PayPalApi#createOrder(PayPalApiConfig, String)` / `#queryOrder(PayPalApiConfig, String)` / `#refund(PayPalApiConfig, String, String)`；`PayPalApiConfig` 每通道显式构造（`setClientId` / `setSecret` / `setSandBox`），但方法内部 `AccessTokenKit.get(config.getClientId())` 在缓存未命中时回落 `PayPalApiConfigKit.getApiConfig(clientId)`，未注册抛 `IllegalStateException` | 配置显式 + token 缓存回落进程级注册表；按用户裁决方案 B 接受装配期 `PayPalApiConfigKit.putApiConfig` 登记为例外（§2.5、§9 `A-03`） | 是（登记例外） |
| `paypal` | 验签（回调） | IJPay-PayPal 3.0.0 **无验签 API**（jar 类清单仅 `PayPalApi` / `PayPalApiConfig` / `PayPalApiConfigKit` / `accesstoken` / `cache` / `enums`）；模块以 JDK `Signature("SHA256withRSA")` 实现，单点 `PaypalChannel#verify` | 模块侧实现 | 是（验签） |
| `wxpay` | 全部 | 未落地：`IJPay-WxPay` 不在 18 项直接依赖内；通道已登记可装配 | — | 否 |

### 2.5 两条关键发现（决定公共面形态）

1. **PayPal 交易入口的全局配置事实 + 用户裁决方案 B**（证据：`AccessTokenKit#get(String, boolean)` 字节码在缓存未命中时 `invokestatic PayPalApiConfigKit.getApiConfig(String)`；`PayPalApiConfigKit#getApiConfig(String)` 未命中即抛 `IllegalStateException`；`PayPalApiConfigKit` 另提供 `setThreadLocalApiConfig` / `setThreadLocalClientId` 线程绑定形态；`PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)` 均经此链路）。原方案 A（不提供 PayPal 交易）被用户裁决改为**方案 B**：`paypal` 交易落地，走 IJPay-PayPal 原生 API，**接受装配期 `PayPalApiConfigKit.putApiConfig(config)` 进程级注册作为唯一登记例外**（由 `internal/channels/PaypalChannel.java` 单点登记，`stop()` 时 `removeApiConfig(clientId)` 注销）；**不使用** `setThreadLocalApiConfig` / `setThreadLocalClientId` 等线程绑定形态，其余 8 个通道仍保持进程级全局配置为零、线程绑定为零。该例外在根 `AGENTS.md` 与 §4.3 登记，`A-03` 口径见 §9。
2. **富友的显式入口不是 `unifiedOrder/orderQuery/refund` 三个便捷方法**（证据：`FuiYouPayApi#unifiedOrder(Map)` 字节码首行 `invokestatic FuiYouPayApiConfigKit.getFuiYouPayApiConfig()`），而是 `execution(FuiYouApiEnum, Map)`。公共面按后者定签名。

### 2.6 版本耦合声明（PRD 假设 A-4 / 风险 P-5）

透传形态使公共面与 **IJPay 3.0.0 + 渠道 SDK 版本强耦合**：升级任一 IJPay / SDK 构件都可能改变公共签名（属破坏性变更），且消费方必须自带对应 `optional` 构件（缺依赖时装配或调用抛可读 `IjpayException`）。此声明写入 `README.md`「注意事项与技术难点」。

---

## 3. 公共 API 逐字签名

### 3.1 根包 `cn.hg.aifei.ijpay`

```java
public class IjpayException extends RuntimeException {
    public IjpayException(String message);
    public IjpayException(String message, Throwable cause);
}
```

- 唯一模块统一异常（`RuntimeException`，受检异常不得由模块自判失败抛出）。**不设 `code()`**：透传语义下错误码来自原生异常 / 原生响应，模块不抽取、不改写（与 `aifei-pay` 的 `PayException#code()` 有意不同）。
- `cause` 保留但不进入消息正文。

```java
public interface IjpayClient {
    String channelName();
}
```

- 通道客户端的公共父接口：`channelName()` 恒为装配时的 `pay.<name>` 的 `<name>`，非空；`stop()` 后该实例仍是原对象（框架无注销 API，属已知边界），但 `IjpayKit.use` / `defaultClient` 一律失败。

```java
public final class IjpayKit {
    public static <C extends IjpayClient> C use(String channelName, Class<C> clientType);
    public static <C extends IjpayClient> C defaultClient(Class<C> clientType);
    public static Set<String> channels();
    public static String notifyUrl();
    public static String returnUrl();
}
```

- `use` / `defaultClient`：未装配或已 `stop()` → `IjpayException("支付模块未装配或已停止")`；通道名不存在 → `IjpayException("支付通道不存在：" + name)`；通道未落地（`wxpay`）→ `IjpayException("支付通道适配器未落地：" + name + "（type=wxpay）")`；`clientType` 与该通道客户端接口不匹配 → `IjpayException("支付通道类型不匹配：…")`；`clientType == null` → `IjpayException("支付入参不能为 null：clientType")`。同一通道多次取用返回**同一实例**；`defaultClient` 与容器内 `@Inject IjpayClient` 为同一对象。
- `channels()`：返回已装配通道名集合（不可变、含 `wxpay`），未装配 / 已停止 → `IjpayException`。
- `notifyUrl()` / `returnUrl()`：读取全局 `pay.notify-url` / `pay.return-url`（未配置为空串），未装配 / 已停止 → `IjpayException`。

```java
public final class IjpayNotifyKit {
    public static boolean verify(String channelName, String body, Map<String, String> headers);
    public static IjpayNotify verifyAndParse(String channelName, String body, Map<String, String> headers);
}
```

- 入参形态：`body` = 渠道原生原始报文（表单 urlencoded / JSON / XML 原样），`headers` = 报文头（大小写不敏感取值，`null` 视为空表）。**不修改入参**，**不写缓存**，同一入参 N 次调用结果恒等（无去重 / 已处理缓存）。
- `verify`：通过 `true`；签名缺失 / 签名类型不受支持 / 凭据不匹配 / 校验失败 `false`（失败路径 warn 一次，不含报文与凭据）。
- `verifyAndParse`：先调 `verify`（**唯一验签调用点**，与 `IjpayHandler` 共用），失败抛 `IjpayException("支付回调验签失败：channel=" + name)`；通过则产出 `IjpayNotify`。
- 未知通道 / 未装配 / 已停止 / `wxpay` 占位 / `body == null` → `IjpayException`；`body` 为空白串按「验签失败」处理（不在参数校验阶段抛）。
- 澄清：`verify` 返回 `false` 而非抛异常是**唯一固定口径**（与 `verifyAndParse` 的抛异常不冲突：后者是「验签并解析」的强制通过语义）。

### 3.2 `client` 包：9 个通道客户端接口

所有接口 `extends IjpayClient`；参数为 `null` 时抛 `IjpayException("支付入参不能为 null：<param>")`（业务入参校验）；IJPay / SDK 抛出的原生异常原样外抛（**不捕获、不包装**）；通道未装配 / 已停止在取用阶段已失败。

```java
package cn.hg.aifei.ijpay.client;

public interface Alipay3Client extends IjpayClient {
    AlipayTradePrecreateResponseModel precreate(AlipayTradePrecreateModel model) throws ApiException;
    AlipayTradeQueryResponseModel query(AlipayTradeQueryModel model) throws ApiException;
    AlipayTradeRefundResponseModel refund(AlipayTradeRefundModel model) throws ApiException;
    String pagePay(String apiMethod, String httpMethod, Map<String, Object> bizParams) throws ApiException;
}
// AlipayTrade*Model / AlipayTrade*ResponseModel / ApiException = com.alipay.v3.*
```

```java
public interface Alipay2Client extends IjpayClient {
    AlipayTradePrecreateResponse precreate(AlipayTradePrecreateModel model, String notifyUrl) throws AlipayApiException;
    AlipayTradeQueryResponse query(AlipayTradeQueryModel model) throws AlipayApiException;
    AlipayTradeRefundResponse refund(AlipayTradeRefundModel model) throws AlipayApiException;
    String wapPay(AlipayTradeWapPayModel model, String returnUrl, String notifyUrl) throws AlipayApiException;
    String pagePay(AlipayTradePagePayModel model, String returnUrl, String notifyUrl) throws AlipayApiException;
}
// com.alipay.api.domain.* / com.alipay.api.response.* / com.alipay.api.AlipayApiException
```

```java
public interface StripeClient extends IjpayClient {
    PaymentIntent create(PaymentIntentCreateParams params) throws StripeException;
    PaymentIntent query(String paymentIntentId) throws StripeException;
    Refund refund(RefundCreateParams params) throws StripeException;
}
// com.stripe.model.PaymentIntent / com.stripe.model.Refund /
// com.stripe.param.PaymentIntentCreateParams / com.stripe.param.RefundCreateParams /
// com.stripe.exception.StripeException
```

```java
public interface QqClient extends IjpayClient {
    String unifiedOrder(Map<String, String> params);
    String orderQuery(Map<String, String> params);
    String orderRefund(Map<String, String> params, String certPath, String certPassword);
}
```

```java
public interface JdpayClient extends IjpayClient {
    String uniOrder(String reqXml);
    String queryOrder(String reqXml);
    String refund(String reqXml);
}
```

```java
public interface UnionpayClient extends IjpayClient {
    String execution(String gatewayUrl, Map<String, String> params);
}
```

```java
public interface FuiyouClient extends IjpayClient {
    String execution(FuiYouApiEnum api, Map<String, String> params);
}
// com.ijpay.fuiyou.enums.FuiYouApiEnum（取值见 FuiYouApiType）
```

```java
public interface XpayClient extends IjpayClient {
    IJPayHttpResponse exePost(String serverUrl, PayUrl url, Map<String, String> params);
}
// com.ijpay.core.IJPayHttpResponse / com.ijpay.xpay.PayUrl（取值见 WxPayUrlEnum / AliPayUrlEnum）
```

```java
public interface PaypalClient extends IjpayClient {
    IJPayHttpResponse createOrder(String data);
    IJPayHttpResponse queryOrder(String orderId);
    IJPayHttpResponse refund(String captureId, String data);
}
// com.ijpay.core.IJPayHttpResponse（与 XpayClient 同一白名单类型）
```

- `PaypalClient` 实现走 `com.ijpay.paypal.PayPalApi#createOrder(PayPalApiConfig, String)` / `#queryOrder(PayPalApiConfig, String)` / `#refund(PayPalApiConfig, String, String)`，通道实例在装配期构造并注册的 `PayPalApiConfig` 作为显式入参；入参 `data` / `orderId` / `captureId` 为渠道原生 JSON 字符串 / 标识，模块不做字段映射与校验（`null` 入参仍按统一规则抛 `IjpayException("支付入参不能为 null：<param>")`）；`IJPayHttpResponse` 与 IJPay 原生异常原样透传。`PayPalApi` 内部对 `AccessTokenKit` / `PayPalApiConfigKit` 的访问属 IJPay 实现，模块源码不直接调用 `AccessTokenKit`。

**接口 ↔ 通道类型绑定（唯一定义点 `IjpayTypes`）**：`alipay3→Alipay3Client`、`alipay2→Alipay2Client`、`stripe→StripeClient`、`qq→QqClient`、`jdpay→JdpayClient`、`unionpay→UnionpayClient`、`fuiyou→FuiyouClient`、`xpay→XpayClient`、`paypal→PaypalClient`；仅 `wxpay` **无**客户端接口（`use` 抛可读异常，见 §4.4）。

### 3.3 `spi` 包：统一回调事件与监听器

```java
package cn.hg.aifei.ijpay.spi;

public final class IjpayNotify {
    public enum Type { TRADE, REFUND }
    public IjpayNotify(String channelName, Type type, String outTradeNo, String outRequestNo,
                       String tradeStatus, String amount, String body, Map<String, String> params);
    public String channelName();
    public Type type();
    public String outTradeNo();
    public String outRequestNo();
    public String tradeStatus();
    public String amount();
    public String body();
    public Map<String, String> params();
}

public interface IjpayNotifyListener {
    void onNotify(IjpayNotify notify);
}
```

- 字段缺失一律归一为**空串**（不用 `null`）；`params()` 为不可变防御性副本；`amount()` 是**渠道原生金额字符串**（元 / 或渠道原样值），模块不做换算。
- 字段来源统一由 `IjpayNotifies`（唯一定义点）读取参数表标准键：`out_trade_no` → `outTradeNo`、`out_request_no` → `outRequestNo`、`trade_status` → `tradeStatus`、`total_amount` → `amount`；`type` = `REFUND` 当 `refund_fee` 键存在或 `out_request_no` 非空，否则 `TRADE`。JSON 报文渠道（`stripe` / `paypal`）先经 `IjpayJson#flatten` 拍平并写入渠道等价标准键（见 §6.4）。`body()` 恒为验签所用原始报文。

### 3.4 `aifei` 包：非承诺接入层

```java
package cn.hg.aifei.ijpay.aifei;

public class IjpayPlugin implements cn.aifei.plugin.Plugin {
    public IjpayPlugin(cn.aifei.util.Prop prop);
    public void start();
    public void stop();
}

public final class IjpayHandler {
    public IjpayHandler(IjpayIo io, java.util.List<cn.hg.aifei.ijpay.spi.IjpayNotifyListener> listeners);
    public void handle();
}

public interface IjpayIo {
    String path();
    String param(String name);
    Map<String, String> params();
    Map<String, String> headers();
    String body();
    void reply(int status, String response);
}
```

- `IjpayPlugin`：构造 `prop == null` → `IllegalArgumentException`；`start()` / `stop()` **幂等**；`start()` 解析全局键与全部通道 → 定默认通道 → 逐通道装配（`paypal` 通道在装配期构造 `PayPalApiConfig` 并调用 `PayPalApiConfigKit.putApiConfig(config)` 完成进程级注册，唯一登记位置 `internal/channels/PaypalChannel.java`；任一通道失败即 `IjpayChannelManager.clear()` **并注销已注册的 PayPal 配置**后重抛，**不留半装配态**）→ `started = true` → `AopKit.get().addSingletonObject(IjpayClient.class, 默认通道客户端)`。`stop()` 幂等：先注销 `paypal` 已注册配置（`PayPalApiConfigKit.removeApiConfig(clientId)`，经 `PaypalChannel` 的注销方法），再清空模块注册表（容器已注入字段仍持旧实例属已知边界）；此后 `use` / `defaultClient` / `channels` 抛 `IjpayException("支付模块未装配或已停止")`。
  - **已知边界**：`PayPalApiConfigKit` 首个注册可能产生 `_default_key_` 默认项，`removeApiConfig(clientId)` 后该项可能残留（IJPay 内部行为）；该残留不影响其余 8 个通道，也不影响后续同 `clientId` 重新注册（覆盖），模块不为此调用任何线程绑定或其他全局配置 API。`PayPalApiConfigKit` 内部另含 `ThreadLocal`，模块**不使用**其 `setThreadLocalApiConfig` / `setThreadLocalClientId`。
- `IjpayHandler`：路径 `/ijpay/notify/<通道名>`；成功 `reply(200, 渠道成功应答)`；验签失败 / 路径非法 / 监听器抛 `IjpayException` → `reply(400, 渠道失败应答)`（不向容器外抛）；验签失败时监听器调用 **0 次**；通过时按注册顺序各调用 **1 次**。
- 应答文本唯一定义点 `IjpayAcks`（按 type）：`alipay3` / `alipay2` / `qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` → `success` / `failure`；`stripe` / `paypal` → 空串（由 HTTP 状态码表达）；`wxpay` → 空串。

### 3.5 极简收益与保留项（相对 `aifei-pay`）

| 维度 | `aifei-pay` | `aifei-ijpay` |
| --- | --- | --- |
| 内核边界 | `PayKernel` + `ChannelKernel` 双体系 + 9 个 `*Kernel` | **删除**；通道类直接对应 IJPay 原生入口 |
| 值对象族 | `PayOrderResult` / `PayQueryResult` / `PayRefundResult` / `PayNotifyRequest`（4） | **删除**（仅留统一回调事件 `IjpayNotify`） |
| 映射 / 换算 | `PayResults` 映射层、`PayAmounts` 分↔元、`PayTexts` 交易文本校验 | **删除** |
| 响应归一 | `ChannelResponses`（XML / JSON → 扁平 Map） | **删除**（原生响应直出） |
| 占位实现 | `UnimplementedPayClient` + `UnimplementedPayVerifier` | 合并为 1 个 `UnsupportedChannel` |
| 主源码文件数 | 54 | 45 |
| 保留 | 装配入口、注册表与默认通道、配置与凭据校验、`verify.<n>` 轮换与 `cert-sn`、验签、统一回调事件 + 监听器 + HIO 闭环、依赖缺失可读异常、依赖 discipline 与全套门禁 | 全部保留（同口径） |

---

## 4. 公共面第三方类型白名单、门禁口径改写与根 `AGENTS.md` 登记

### 4.1 白名单（精确集合，24 项）

公共面 = 根包 `cn.hg.aifei.ijpay` + `client` + `spi`。允许出现的第三方类型**精确等于**下列集合（集合相等断言，**不得前缀放行**、不得增删）：

| # | 类型 | 出现位置 |
| --- | --- | --- |
| 1 | `com.alipay.v3.ApiException` | `Alipay3Client`（`throws`） |
| 2 | `com.alipay.v3.model.AlipayTradePrecreateModel` | `Alipay3Client#precreate` 入参 |
| 3 | `com.alipay.v3.model.AlipayTradePrecreateResponseModel` | 同上返回值 |
| 4 | `com.alipay.v3.model.AlipayTradeQueryModel` | `Alipay3Client#query` 入参 |
| 5 | `com.alipay.v3.model.AlipayTradeQueryResponseModel` | 同上返回值 |
| 6 | `com.alipay.v3.model.AlipayTradeRefundModel` | `Alipay3Client#refund` 入参 |
| 7 | `com.alipay.v3.model.AlipayTradeRefundResponseModel` | 同上返回值 |
| 8 | `com.alipay.api.AlipayApiException` | `Alipay2Client`（`throws`） |
| 9 | `com.alipay.api.domain.AlipayTradePrecreateModel` | `Alipay2Client#precreate` 入参 |
| 10 | `com.alipay.api.response.AlipayTradePrecreateResponse` | 同上返回值 |
| 11 | `com.alipay.api.domain.AlipayTradeQueryModel` | `Alipay2Client#query` 入参 |
| 12 | `com.alipay.api.response.AlipayTradeQueryResponse` | 同上返回值 |
| 13 | `com.alipay.api.domain.AlipayTradeRefundModel` | `Alipay2Client#refund` 入参 |
| 14 | `com.alipay.api.response.AlipayTradeRefundResponse` | 同上返回值 |
| 15 | `com.alipay.api.domain.AlipayTradeWapPayModel` | `Alipay2Client#wapPay` 入参 |
| 16 | `com.alipay.api.domain.AlipayTradePagePayModel` | `Alipay2Client#pagePay` 入参 |
| 17 | `com.stripe.exception.StripeException` | `StripeClient`（`throws`） |
| 18 | `com.stripe.model.PaymentIntent` | `StripeClient#create` / `#query` 返回值 |
| 19 | `com.stripe.model.Refund` | `StripeClient#refund` 返回值 |
| 20 | `com.stripe.param.PaymentIntentCreateParams` | `StripeClient#create` 入参 |
| 21 | `com.stripe.param.RefundCreateParams` | `StripeClient#refund` 入参 |
| 22 | `com.ijpay.core.IJPayHttpResponse` | `XpayClient#exePost` 返回值、`PaypalClient#createOrder` / `#queryOrder` / `#refund` 返回值 |
| 23 | `com.ijpay.xpay.PayUrl` | `XpayClient#exePost` 入参 |
| 24 | `com.ijpay.fuiyou.enums.FuiYouApiEnum` | `FuiyouClient#execution` 入参 |

允许的 JDK 类型（不受白名单约束但**穷举**）：`String`、`boolean`、`int`、`Map<String, String>`、`Map<String, Object>`、`Set<String>`、`Class<C>`、`List<...>`（仅 `aifei` 接入层）、`Throwable`。公共面**不得**出现：`cn.aifei.*`、`cn.hg.aifei.ijpay.internal.*`、`java.util.function.*`、`Object`（泛型擦除外的裸 `Object` 返回值）、`JSONObject`、`okhttp3.*`。

### 4.2 门禁口径改写（**仅一条**；`A-03` 为例外登记，非放宽）

| 条目 | `aifei-pay` 口径 | `aifei-ijpay` 口径（改写后） |
| --- | --- | --- |
| 公共面第三方类型（`G-02`） | 根包 / `model` / `spi` **零**第三方与零框架类型 | 根包 / `client` / `spi` 的第三方类型集合**精确等于** §4.1 白名单（24 项，集合相等，禁前缀放行）；`cn.aifei.*` **仍为零**；`java.util.function.*` **仍为零**；`extends com.*` / `implements com.*` 仍禁止（组合优先，不继承内核类型） |

其余门禁**一条不放宽**：公共面类型名单精确（G-01）、包边界（G-04）、Java 8 字节码与语法（G-05）、依赖 discipline（G-06）、单测零外网（A-04）、无进程级全局状态（A-03，仅按 §4.3 登记增加 `paypal` 的 `PayPalApiConfigKit` 登记例外，见 §9）、无容器化产物与入口（A-01）、文档禁用词（A-02）、透传契约（G-07/G-08）。

### 4.3 代码关前置动作：根 `AGENTS.md` 登记条目（原文，落 `C:\Workspace\github\aifei-eco-modules\AGENTS.md`）

插入位置：`## 硬性约束 → 技术基线` 中「公共 API 一律极简、实现无关」与「已登记的公共面框架类型例外」条目之后，新增一条同级条目（追加，不改写既有条目）：

```markdown
- **已登记的公共面第三方类型例外**（属「公共 API 不得暴露第三方类型」的同级例外，须先在此登记，模块文档不得单方面声明）：
  - `aifei-ijpay` 的公共面（`cn.hg.aifei.ijpay` / `cn.hg.aifei.ijpay.client` / `cn.hg.aifei.ijpay.spi`）允许出现**登记白名单内**的第三方类型——例外类型范围：IJPay 透传入口类型（`com.ijpay.core.IJPayHttpResponse`、`com.ijpay.xpay.PayUrl`、`com.ijpay.fuiyou.enums.FuiYouApiEnum`）与 IJPay 交易方法签名必然带出的渠道模型类型（`com.alipay.v3.*` 的 6 个交易入参/响应模型 + `ApiException`、`com.alipay.api.*` 的 6 个交易入参/响应模型 + 2 个页面下单模型 + `AlipayApiException`、`com.stripe.*` 的 `PaymentIntentCreateParams` / `PaymentIntent` / `RefundCreateParams` / `Refund` / `StripeException`），合计 24 项（逐项清单见 `aifei-ijpay/docs/design.md` §4.1）；理由：**用户裁决「公共 API 透传 IJPay 原生 API」**——交易入参与返回值即 IJPay 原生模型，模块不建交易结果值对象、不做结果映射与金额换算，透传必然让上述类型进入公共签名。
  - **被改写的门禁条目与口径**：`aifei-ijpay` 的公共面第三方类型断言由「公共面零第三方类型」改写为「公共面第三方类型集合**精确等于** 24 项登记白名单（集合相等，不得前缀放行）」；`cn.aifei.*` 在公共面仍为零、`java.util.function.*` 仍为零、`extends/implements com.*` 仍禁止，其余门禁（公共面自有类型名单精确、包边界、Java 8 字节码、依赖 discipline、单测零外网、无进程级全局状态）**一条不放宽**；不得以「透传」为由放宽依赖 scope、引入进程级全局 SDK 配置 / 线程绑定，或让业务代码依赖模块内部实现。理由与调用边界见 `aifei-ijpay/docs/design.md` §4、§2.5。
  - **已登记的进程级全局配置例外（用户裁决方案 B）**：除 `aifei-ijpay` 的 `paypal` 通道在 `internal/channels/PaypalChannel.java` 中登记调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig` 外，不引入进程级全局 SDK 配置 / 线程绑定；`paypal` 通道不得使用 `setThreadLocalApiConfig` / `setThreadLocalClientId`，其余通道与主源码其余文件仍为零进程级全局配置（`A-03` 口径见 `aifei-ijpay/docs/design.md` §9）。
```

### 4.4 `paypal` / `wxpay` 与 `IjpayException` 的边界口径

- 两者**可装配**（出现在 `channels()`）；配置键：`wxpay` 仅 `type` + `default-merchant-id`；`paypal` 为 `type` + `default-merchant-id`（作为 `PayPalApiConfig#setClientId`）+ `secret`（必填）+ `webhook-id`（必填）+ `webhook-cert`（必填）+ `env`（可选，默认 `production`）。
- `wxpay`：`use(name, C.class)`（任意客户端接口）抛 `IjpayException("支付通道适配器未落地：<name>（type=wxpay）")`；`IjpayNotifyKit.verify/verifyAndParse` 抛同类可读异常（`AC-02` 的「交易 / 验签动作抛可读异常」由**取用入口与验签入口**承载，不存在空方法实现）。
- `paypal`：`use(name, PaypalClient.class)` 返回通道客户端，交易经 IJPay-PayPal 原生 `PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)` 透传；装配期已由 `PaypalChannel` 向 `PayPalApiConfigKit` 注册该通道配置（**唯一登记例外**，用户裁决方案 B，见 §2.5、§4.3、§9 `A-03`），`stop()` 时注销；验签与事件解析正常可用，无占位 / 通道未落地类异常语义。

---

## 5. 包结构与唯一定义点

```
cn.hg.aifei.ijpay/                         【公共】IjpayException / IjpayClient / IjpayKit / IjpayNotifyKit
├── client/                                 【公共】Alipay3Client / Alipay2Client / StripeClient / QqClient /
│                                           JdpayClient / UnionpayClient / FuiyouClient / XpayClient / PaypalClient
├── spi/                                    【公共】IjpayNotify（嵌套 Type）/ IjpayNotifyListener
├── aifei/                                  【接入层·非承诺】IjpayPlugin / IjpayHandler / IjpayIo
└── internal/                               【非承诺实现】
    ├── IjpayTypes / IjpayErrors / IjpayMask / IjpayResource / IjpayForms / IjpayJson
    ├── IjpayGateways / IjpayAcks / IjpayLog / IjpayDeps
    ├── IjpayConfig / IjpayChannelConfig / IjpayChannelConfigLoader
    ├── AlipayChannelConfig / AlipayVerifyKey
    ├── IjpayChannelManager / IjpayVerifier / UnsupportedChannel
    └── channels/  Alipay3Channel / Alipay2Channel / StripeChannel / QqChannel /
                   JdpayChannel / UnionpayChannel / FuiyouChannel / XpayChannel / PaypalChannel
```

| 规则 | 唯一定义点 |
| --- | --- |
| 通道类型白名单（10 项）与 type→公共接口绑定 | `internal.IjpayTypes` |
| 配置键名 / 默认值 / 解析 / 校验 / 非法消息（全局键） | `internal.IjpayConfig` |
| 单通道配置快照与 `pay.<name>.*` 收拢（含 `@file:` 展开） | `internal.IjpayChannelConfig` + `internal.IjpayChannelConfigLoader` |
| 支付宝通道键（`env` / 网关 / `sign-mode` / 凭据 / `verify.<n>`）解析校验、候选凭据选择 | `internal.AlipayChannelConfig` |
| 证书序列号计算与公钥提取 | `internal.AlipayVerifyKey` |
| 异常构造与消息模板 | `internal.IjpayErrors` |
| 敏感值脱敏 | `internal.IjpayMask` |
| 凭据文本读取（`@file:` / 内联 PEM） | `internal.IjpayResource` |
| 表单报文体解析、Map 防御性拷贝、请求头大小写不敏感取值 | `internal.IjpayForms` |
| JSON 回调报文读取与扁平化（唯一 fastjson 出现点） | `internal.IjpayJson` |
| 支付宝官方网关常量（唯一 `https://` 出现点） | `internal.IjpayGateways` |
| 回调应答文本（按 type） | `internal.IjpayAcks` |
| 统一回调事件字段读取（标准键 → `IjpayNotify`） | `internal.IjpayForms`（同文件内 `IjpayNotifies` 静态读取方法，不另立文件） |
| `cn.aifei.log.Log` 出现点（唯一文件） | `internal.IjpayLog` |
| 可选依赖探测（`Class.forName`） | `internal.IjpayDeps` |
| 运行期注册表、默认通道与装配状态 | `internal.IjpayChannelManager` |
| 验签与事件解析契约（内部接口） | `internal.IjpayVerifier` |
| 内核调用（IJPay / SDK 交易 API 出现点） | `internal.channels.*Channel`（每 type 一个文件；`PaypalChannel` 调用 `com.ijpay.paypal.PayPalApi#createOrder/queryOrder/refund`，`com.ijpay.paypal.*` 唯一允许出现的文件） |
| `PayPalApiConfigKit` 调用点（进程级配置注册 / 注销 / 读取，唯一登记例外） | `internal.channels.PaypalChannel`（`putApiConfig` / `removeApiConfig` / `getApiConfig`；无其它文件调用；不使用 `setThreadLocalApiConfig` / `setThreadLocalClientId`） |
| 验签调用点（原生验签 API 出现点） | `internal.channels.Alipay3Channel#verify`（`com.alipay.v3.util.AlipaySignature`）、`Alipay2Channel#verify`（`com.alipay.api.internal.util.AlipaySignature`）、`QqChannel` / `UnionpayChannel` / `XpayChannel`（`WxPayKit.verifyNotify`）、`JdpayChannel`（`VerifySignatureUtl.decryptMerchant`）、`FuiyouChannel`（`FuiYouPayCore.verifyNotify`）、`StripeChannel`（`StripeClient#constructEvent`）、`PaypalChannel`（JDK `Signature`，IJPay 无对应 API） |
| 装配顺序与容器注册 | `aifei.IjpayPlugin` |

> 说明：`IjpayNotifies` 不另立文件——回调事件的标准键读取方法与表单解析同属 `internal.IjpayForms`（配置项未额外增加文件），其能力在 §3.3 与 §6.4 定义。

---

## 6. 配置模型

通道实例写作 `pay.<name>.*`（`<name>` 不含点号）；`pay.<name>.type` 决定类型；通道清单由 `type` 推导。

### 6.1 全局键（`Properties` 源，唯一解析点 `IjpayConfig`）

| 键名 | 必填 | 默认值 | 合法值 | 说明 |
| --- | --- | --- | --- | --- |
| `pay.default-channel` | 多通道时必填 | 单通道取该通道 | 已声明 `<name>` | 默认通道 |
| `pay.connect-timeout` | 否 | `5000` | 正整数（毫秒） | `alipay3` 客户端连接超时 |
| `pay.read-timeout` | 否 | `15000` | 正整数（毫秒） | `alipay3` 客户端读取超时 |
| `pay.notify-url` | 否 | 空串 | 非空白字符串 | 全局默认异步回调地址（`IjpayKit#notifyUrl`） |
| `pay.return-url` | 否 | 空串 | 非空白字符串 | 全局默认同步跳转地址（`IjpayKit#returnUrl`） |

### 6.2 通道通用键

| 键名 | 必填 | 合法值 | 说明 |
| --- | --- | --- | --- |
| `pay.<name>.type` | **是** | `alipay3` / `alipay2` / `wxpay` / `qq` / `jdpay` / `unionpay` / `paypal` / `stripe` / `fuiou` / `xpay` | 未登记值启动失败并列出全部 10 个合法值；无版本含义的 `alipay` 非法 |
| `pay.<name>.default-merchant-id` | **是** | 非空白字符串 | 通道商户 / 应用标识；`alipay3` / `alipay2` 用作 `appId`（注入 `AlipayConfig` / `AliPayApiConfig`）；`paypal` 用作 `PayPalApiConfig#setClientId`（PayPal clientId，同时是 `PayPalApiConfigKit` 的注册键）；其余作为通道身份记录 |

### 6.3 分类型通道键（只保留模块真正消费的键）

**`alipay3` / `alipay2`（共用键集）**

| 键名 | 必填 | 默认值 | 合法值 | 说明 |
| --- | --- | --- | --- | --- |
| `pay.<name>.env` | **是** | 无 | `sandbox` / `production` | 决定默认网关并校验 `gateway-url` host 一致性 |
| `pay.<name>.gateway-url` | 否 | 环境对应官方网关（`IjpayGateways`） | `https` 绝对 URL，host 须与环境一致 | 传给 `ApiClient#setBasePath` / `AliPayApiConfig#setServiceUrl` |
| `pay.<name>.sign-mode` | 否 | `cert` | `cert` / `key` | 签名方式 |
| `pay.<name>.private-key` | **是** | 无 | PEM / `@file:` / 裸 Base64（PKCS#8） | 应用私钥 |
| `pay.<name>.app-cert` | `cert` 必填 | 无 | PEM / `@file:` | 应用公钥证书 |
| `pay.<name>.root-cert` | `cert` 必填 | 无 | PEM / `@file:` | 支付宝根证书 |
| `pay.<name>.charset` | 否 | `UTF-8` | 仅 `UTF-8` | 内核仅支持 UTF-8 |
| `pay.<name>.sign-type` | 否 | `RSA2` | 仅 `RSA2` | 内核仅支持 RSA2 |
| `pay.<name>.verify.<n>.type` | **是**（`n` 从 0 起连续） | 无 | `cert` / `key` | 验签凭据类型 |
| `pay.<name>.verify.<n>.value` | **是** | 无 | PEM / `@file:` | `cert` → 支付宝公钥证书；`key` → 支付宝公钥 |
| `pay.<name>.verify.<n>.cert-sn` | 否 | 自动计算 | 32 位小写 hex | 显式配置时必须与证书实际序列号一致，否则启动失败并指键 |

**其它类型（均为必填，除非标注可选；凭据支持 `@file:` 与内联文本）**

| type | 键 | 说明 |
| --- | --- | --- |
| `stripe` | `api-key`（必填）、`webhook-secret`（必填） | 构造 `StripeApiConfig`（`StripeApi#getStripeClient(config)`）；`webhook-secret` 供 `constructEvent` 验签 |
| `paypal` | `secret`（必填，凭据）、`webhook-id`（必填）、`webhook-cert`（必填，PEM / `@file:`，凭据）、`env`（可选，`sandbox` / `production`，默认 `production`） | 构造 `PayPalApiConfig`：`default-merchant-id` → `setClientId`、`secret` → `setSecret`、`env=sandbox` → `setSandBox(true)`（`production` → `false`）、`domain` 不配置（用 IJPay 默认）；装配期由 `PaypalChannel` 调 `PayPalApiConfigKit.putApiConfig(config)` 注册、`stop()` 时 `removeApiConfig(clientId)` 注销（唯一登记例外）；`webhook-id` / `webhook-cert` 供回调验签（模块侧 JDK 实现，不用于构造 `PayPalApiConfig`） |
| `qq` | `partner-key`（必填） | 回调验签（`WxPayKit.verifyNotify`）；退款用证书由调用方按 IJPay 原生签名传入 |
| `jdpay` | `rsa-public-key`（必填） | 回调验签（`VerifySignatureUtl.decryptMerchant`） |
| `unionpay` | `api-key`（必填） | 回调验签（`WxPayKit.verifyNotify`） |
| `fuiyou` | `mchnt-key`（必填） | 回调验签（`FuiYouPayCore.verifyNotify`） |
| `xpay` | `api-key`（必填） | 回调验签（`WxPayKit.verifyNotify`） |
| `wxpay` | 无其它键 | 其余键不读取、不校验、不生效（预留） |

**设计决策**：`qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` 的 IJPay 原生交易入口**不接受配置对象**（凭据与商户号在 IJPay 原生参数里由调用方给出），故通道配置**只保留验签凭据**；模块不构造、不改写请求参数（零字段映射，见 G-07）。代价（明确接受）：这五个渠道的交易参数由调用方按 IJPay 文档组装。

### 6.4 回调事件字段取值（单点 `IjpayNotifies`）

| type | 参数表来源 | `type` 判定 | `outTradeNo` | `outRequestNo` | `tradeStatus` | `amount` |
| --- | --- | --- | --- | --- | --- | --- |
| `alipay3` / `alipay2` / `qq` / `unionpay` / `fuiyou` / `xpay` / `jdpay` | `IjpayForms#parse(body)`（urlencoded；`jdpay` 为 XML 形态原样入 `body`，参数表取 `IjpayForms` 解析结果，缺则为空表） | `refund_fee` 存在或 `out_request_no` 非空 → `REFUND`，否则 `TRADE` | `out_trade_no` | `out_request_no` | `trade_status` | `total_amount` |
| `stripe` | `IjpayJson#flatten(body)` 后按 §6.5 写入标准键 | 事件 `type` 以 `refund.` 开头 → `REFUND`，否则 `TRADE` | `data.object.metadata.out_trade_no` | `data.object.metadata.out_request_no` | `data.object.status` | `data.object.amount`（分，原生字符串） |
| `paypal` | 同上 | 事件 `event_type` 含 `REFUND` → `REFUND`，否则 `TRADE` | `resource.id` | `resource.supplementary_data.related_ids.order_id` 为空串时取 `resource.id` | `resource.status` | `resource.amount.value` |
| `wxpay` | —（未落地，入口抛异常） | — | — | — | — | — |

口径：字段缺失归一为空串；投递给监听器的 `params()` 为扁平不可变副本；`body()` 恒为原始报文。

### 6.5 校验规则与错误语义

1. 类型须在 10 项白名单；未登记值 → `IjpayException("支付配置非法：pay.<name>.type=<值>，合法值：alipay3|alipay2|wxpay|qq|jdpay|unionpay|paypal|stripe|fuiou|xpay")`。
2. `default-merchant-id`、`env`（支付宝）、凭据必填项缺失 → `IjpayException("支付配置缺失：<完整键名>")`（如 `pay.alipay-main.env`）。
3. `gateway-url` 的 scheme 必须 `https`，host 必须与 `env` 对应官方网关一致（`IjpayGateways`）；`cert` 模式 `app-cert` / `root-cert` 必填；`verify.<n>` 序号从 0 起**连续**，`type` 与 `value` 成对。
4. 凭据文本：以 `@file:` 开头 → 按 UTF-8 读取该绝对路径文件，必须存在且非空；以 `classpath:` 开头 → 判非法配置；否则按内联文本（私钥允许裸 Base64）。
5. `verify.<n>.cert-sn` 显式配置时必须等于证书实际序列号（`AlipayVerifyKey` 计算），否则 `IjpayException("支付配置非法：pay.<name>.verify.<n>.cert-sn（与证书实际序列号不一致）")`。
6. **脱敏**：凭据类键（`private-key` / `app-cert` / `root-cert` / `verify.<n>.value` / `api-key` / `webhook-secret` / `webhook-cert` / `secret` / `partner-key` / `rsa-public-key` / `mchnt-key`，以及**任何未知键**）的值在异常消息与日志中一律 `***（长度 n）`；`cert-sn` 只显示前 8 位 + `***`。拼接配置值到消息**只允许**经 `IjpayMask` + `IjpayErrors`。
7. 任何异常消息**不得**含凭据明文与回调报文原文（`IjpayErrors` 单点构造）。
8. 多通道：`pay.default-channel` 指向未声明通道 → `IjpayException("支付默认通道未登记：<name>")`；声明多个通道却未配 `pay.default-channel` → `IjpayException("支付配置缺失：pay.default-channel")`；零通道 → `IjpayException("支付配置缺失：pay.<name>.type")`。
9. 启动失败**不留半装配态**：`IjpayPlugin#start` 捕获 `RuntimeException | Error` 后 `IjpayChannelManager.clear()` 并原样重抛；此后任意取用抛 `IjpayException("支付模块未装配或已停止")`。

### 6.6 `verify.<n>` 轮换与 `cert-sn` 规则（唯一实现在 `AlipayChannelConfig` + `AlipayVerifyKey`）

- 同一通道可配多组 `verify.<n>` 并存；验签时**任一组通过即通过**；单组凭据校验异常只淘汰该组、不中断轮换。
- 报文携带 `alipay_cert_sn`（证书模式下）→ 只尝试 `cert` 类凭据中序列号匹配者；**匹配不到任何凭据即失败**。
- 报文未携带 `alipay_cert_sn`：仅当通道只有**一张** `cert` 凭据时可使用它；配有多张证书时**不猜测**凭据（选择集为空 → 失败）；`key` 类凭据始终可用。
- 不修改入参（内部 `IjpayForms#copy` 防御性拷贝，规避上游 `rsaCheckV1` 原地删 `sign` / `sign_type` 的行为）；不写缓存。

---

## 7. 依赖清单与缺失探测

### 7.1 直接依赖（精确 18 项，scope 与 exclusion 精确）

| # | 坐标 | scope | 归属 / 说明 |
| --- | --- | --- | --- |
| 1 | `cn.aifei:aifei` | `provided` | 生态底座（`Plugin` / `Prop` / `AopKit` / `Log`），消费方自带 |
| 2 | `com.github.javen205:IJPay-AliPay-V3` | `optional` | `alipay3` 内核 |
| 3 | `com.github.javen205:IJPay-AliPay` | `optional` | `alipay2` 内核 |
| 4 | `com.alipay.sdk:alipay-sdk-java-v3` | `optional` | 显式锁定 `3.1.89.ALL`；exclusion ×3（见表 7.2） |
| 5 | `com.alipay.sdk:alipay-sdk-java` | `optional` | 显式锁定 `4.40.1067.ALL`；exclusion ×5（见表 7.2） |
| 6 | `com.alibaba:fastjson` | `optional` | 支付宝 V2 运行期依赖 + Stripe / PayPal 回调 JSON 读取（唯一出现点 `IjpayJson`） |
| 7 | `com.squareup.okhttp3:okhttp` | `optional` | 支付宝 V2 运行期依赖 |
| 8 | `org.dom4j:dom4j` | `optional` | 锁 `2.1.5`（2.2.0 起字节码 55） |
| 9 | `org.bouncycastle:bcprov-jdk18on` | `optional` | 锁 `1.86`；证书模式运行期必需 |
| 10 | `com.github.javen205:IJPay-QQ` | `optional` | `qq` |
| 11 | `com.github.javen205:IJPay-JDPay` | `optional` | `jdpay` |
| 12 | `com.github.javen205:IJPay-UnionPay` | `optional` | `unionpay` |
| 13 | `com.github.javen205:IJPay-PayPal` | `optional` | `paypal` 通道交易与配置注册使用（`PayPalApi#createOrder/queryOrder/refund`、`PayPalApiConfig`、`PayPalApiConfigKit`；`com.ijpay.paypal.*` 仅在 `channels/PaypalChannel.java` 出现）；回调验签为模块侧 JDK 实现，见 §2.5 |
| 14 | `com.github.javen205:IJPay-Stripe` | `optional` | `stripe` |
| 15 | `com.stripe:stripe-java` | `optional` | 锁 `34.1.0`；`StripeClient` 显式构造 |
| 16 | `com.github.javen205:IJPay-FuiYou` | `optional` | `fuiyou` |
| 17 | `com.github.javen205:IJPay-XPay` | `optional` | `xpay` |
| 18 | `junit:junit` | `test` | 测试 |

**约束**：除上表外不得新增直接依赖（含测试期 mock 框架，替身用手工桩）；**不得出现**任何日志门面 / 绑定（`slf4j*` / `logback*` / `log4j*` / `commons-logging` / `tinylog`）；不得引入 `IJPay-WxPay`、`IJPay-Servlet-*`。

### 7.2 exclusion（6 个坐标）

| # | exclusion 坐标 | 出现位置 |
| --- | --- | --- |
| 1 | `dom4j:dom4j` | `alipay-sdk-java-v3`、`alipay-sdk-java` |
| 2 | `org.bouncycastle:bcprov-jdk15on` | `alipay-sdk-java-v3`、`alipay-sdk-java` |
| 3 | `org.openapitools:jackson-databind-nullable` | `alipay-sdk-java-v3` |
| 4 | `com.alibaba:fastjson` | `alipay-sdk-java` |
| 5 | `com.squareup.okhttp3:okhttp` | `alipay-sdk-java` |
| 6 | `com.squareup.okio:okio` | `alipay-sdk-java` |

不得移除上述 exclusion；不得再显式引入 `bcprov-jdk15on`；`jackson-databind-nullable` 的排除依据「该 SDK 版本引用 0 次」，升级 SDK 前必须重跑验证。

### 7.3 缺失依赖可读异常（`PayDeps` 式唯一 `Class.forName` 点）

`internal.IjpayDeps` 是全模块唯一 `Class.forName(name, false, loader)` 调用点（`initialize=false`，不触发静态初始化）；探测失败（`ClassNotFoundException` / `NoClassDefFoundError`）转 `IjpayException("缺少支付通道依赖：<g>:<a>:<v>（optional，需消费方自带）")`。

| 探测方法 | 探测类型 | 坐标提示 |
| --- | --- | --- |
| `requireAlipay3()` | `com.ijpay.alipay.v3.AliPayTradeApi`、`com.alipay.v3.ApiClient`、`com.alipay.v3.util.GenericExecuteApi`、`com.alipay.v3.util.AlipaySignature` | `IJPay-AliPay-V3:3.0.0` + `alipay-sdk-java-v3:3.1.89.ALL` |
| `requireAlipay2()` | `com.ijpay.alipay.AliPayApi`、`com.alipay.api.AlipayClient`、`com.alipay.api.internal.util.AlipaySignature` | `IJPay-AliPay:3.0.0` + `alipay-sdk-java:4.40.1067.ALL` |
| `requireBouncyCastle()` | `org.bouncycastle.jce.provider.BouncyCastleProvider` | `bcprov-jdk18on:1.86`（证书模式，装配期） |
| `requireStripe()` | `com.ijpay.stripe.StripeApi`、`com.stripe.StripeClient` | `IJPay-Stripe:3.0.0` + `stripe-java:34.1.0` |
| `requirePaypal()` | `com.ijpay.paypal.PayPalApi`、`com.ijpay.paypal.PayPalApiConfig`、`com.ijpay.paypal.PayPalApiConfigKit` | `IJPay-PayPal:3.0.0` |
| `requireQq()` | `com.ijpay.qqpay.QqPayApi`、`com.ijpay.core.kit.WxPayKit` | `IJPay-QQ:3.0.0` |
| `requireJdpay()` | `com.ijpay.jdpay.JdPayApi`、`com.ijpay.jdpay.util.VerifySignatureUtl` | `IJPay-JDPay:3.0.0` |
| `requireUnionpay()` | `com.ijpay.unionpay.UnionPayApi` | `IJPay-UnionPay:3.0.0` |
| `requireFuiyou()` | `com.ijpay.fuiyou.FuiYouPayApi`、`com.ijpay.fuiyou.FuiYouPayCore` | `IJPay-FuiYou:3.0.0` |
| `requireXpay()` | `com.ijpay.xpay.PayApi` | `IJPay-XPay:3.0.0` |
| `requireJson()` | `com.alibaba.fastjson.JSON` | `fastjson:2.0.66`（仅 `stripe` / `paypal` 回调解析） |

装配期逐通道探测（`requireXxx`；证书模式另 `requireBouncyCastle`；`stripe` / `paypal` 另 `requireJson`；`paypal` 先 `requirePaypal()` 再装配并注册 `PayPalApiConfig`）；通道类加载的 `LinkageError` 在装配期由 `IjpayChannelManager` / `IjpayPlugin` 捕获后转同一异常，**`NoClassDefFoundError` 不得冒到调用方**。

---

## 8. 调用流程

### 8.1 装配（`IjpayPlugin#start`）

```mermaid
sequenceDiagram
    participant App as 应用 AppConfig
    participant Plugin as IjpayPlugin
    participant Cfg as IjpayConfig / ChannelConfigLoader
    participant Deps as IjpayDeps
    participant CH as channels.*Channel
    participant Mgr as IjpayChannelManager
    App->>Plugin: start()
    Plugin->>Cfg: 解析全局键 + 推导通道清单 + 校验 pay.<name>.type
    Cfg-->>Plugin: specs + defaultChannel
    loop 每个通道
        Plugin->>Cfg: 解析通道键（alipay: AlipayChannelConfig；其余: IjpayChannelConfig）
        Plugin->>Deps: requireXxx()（缺依赖即抛 IjpayException）
        Plugin->>CH: 构造通道实现（预建原生对象，不联网；paypal 另向 PayPalApiConfigKit.putApiConfig 注册）
        Plugin->>Mgr: register(name, type, impl)
    end
    Plugin->>Mgr: registerDefault(defaultChannel) + setStarted(true)
    Plugin->>Plugin: AopKit 注册 IjpayClient 单例（默认通道客户端）
    Note over Plugin: 任一步失败 → 注销已注册 PayPal 配置（若有）并 Mgr.clear() 后重抛（无半装配态）
```

### 8.2 取用与透传调用

```mermaid
sequenceDiagram
    participant Biz as 业务 Service
    participant Kit as IjpayKit
    participant Mgr as IjpayChannelManager
    participant C as Alipay3Channel
    participant IJ as IJPay AliPayTradeApi
    Biz->>Kit: use("alipay-main", Alipay3Client.class)
    Kit->>Mgr: 校验 started / 通道存在 / 类型匹配 / 客户端接口绑定
    Mgr-->>Kit: 通道实例（同通道恒等）
    Kit-->>Biz: Alipay3Client
    Biz->>C: precreate(model)  // model 为 IJPay 原生模型
    C->>IJ: tradeApi.precreate(model)  // 显式 ApiClient，无全局配置
    IJ-->>C: AlipayTradePrecreateResponseModel（原生）
    C-->>Biz: 同一原生对象（不转换、不包装）
    Note over C,IJ: 原生异常（ApiException 等）原样外抛
```

### 8.3 回调入站闭环（HIO）

```mermaid
sequenceDiagram
    participant HIO as 容器 / HIO
    participant H as IjpayHandler
    participant NK as IjpayNotifyKit
    participant C as channels.*Channel
    participant V as 原生验签 API
    participant L as IjpayNotifyListener
    HIO->>H: handle()
    H->>H: 解析路径 /ijpay/notify/<通道名>
    H->>NK: verifyAndParse(channel, body, headers)
    NK->>NK: verify(channel, body, headers)  // 唯一验签调用点
    NK->>C: verify(body, headers)
    C->>V: rsaCheckV1 / verifyNotify / decryptMerchant / constructEvent / JDK Signature
    V-->>C: true / false
    alt 通过
        C-->>NK: params + IjpayNotify（字段经 IjpayNotifies）
        NK-->>H: IjpayNotify
        H->>L: onNotify(notify)（各 1 次）
        H->>HIO: reply(200, IjpayAcks.ack(type, true))
    else 失败 / 非法
        C-->>NK: false
        NK-->>H: IjpayException（验签失败）
        H->>HIO: reply(400, IjpayAcks.ack(type, false))（监听器 0 次）
    end
```

---

## 9. 门禁清单（`ArchitectureBoundaryTest` 10 例 + `PassthroughGateTest` 2 例 + `IjpayDepsBytecodeTest` 2 例）

扫描 `src/main/java`（`A-04` 另扫 `src/test/java`），扫描前剥离注释；**必须在 `aifei-ijpay/` 根目录执行**（`surefire` 的 `workingDirectory` 固定 `${project.basedir}`）。

| 编号 | 测试方法 | 判定口径 |
| --- | --- | --- |
| `G-01` | `g01PublicSurfaceExact` | 根包直接子文件类型集合**精确等于** `{IjpayException, IjpayClient, IjpayKit, IjpayNotifyKit}`；`client/` 精确等于 9 个客户端接口（含 `PaypalClient`）；`spi/` 精确等于 `{IjpayNotify, IjpayNotifyListener}`；全部 `public`；`IjpayNotify$Type` 为 `public` 嵌套枚举；公共面**方法签名**不得出现 `internal.*` 类型；仅根包门面文件 `IjpayKit.java` / `IjpayNotifyKit.java` 允许 import `cn.hg.aifei.ijpay.internal.*` 实现门面转发（与 `aifei-pay` 的 `PayKit` 同构），其余公共面文件（`IjpayException` / `IjpayClient` / `client/*` / `spi/*`）零 internal 引用 |
| `G-02` | `g02PublicSurfaceThirdPartyWhitelist`（改写条目） | 根包 / `client` / `spi` 文件中出现的第三方类型（`import` 行、全限定名引用、`throws` 子句）集合**精确等于** §4.1 的 24 项；`cn.aifei.*` 与 `java.util.function.*` 在这些包为零；无 `extends com.*` / `implements com.*` |
| `G-03` | `g03NoSqlNoWeixinNoPayNoWxpay` | 全模块零 `import java.sql.`；零 `cn.aifei.weixin` 与 `cn.aifei.pay` 引用；零 `IJPay-Servlet-` 与 `IJPay-WxPay` 构件引用 |
| `G-04` | `g04LayerBoundary` | `cn.aifei.*` 仅允许 `aifei/` 与**精确例外表** `{internal/IjpayLog.java → cn.aifei.log.}`；第三方类型仅允许出现在登记的内部文件（精确映射：`com.alipay.v3.*`→`channels/Alipay3Channel.java`；`com.alipay.api.*`→`channels/Alipay2Channel.java`；`com.stripe.*`→`channels/StripeChannel.java`；`com.ijpay.stripe.*`→`StripeChannel`；`com.ijpay.alipay.*`→`Alipay3Channel`/`Alipay2Channel`；`com.ijpay.qqpay.*`→`QqChannel`；`com.ijpay.jdpay.*`→`JdpayChannel`；`com.ijpay.unionpay.*`→`UnionpayChannel`；`com.ijpay.fuiyou.*`→`FuiyouChannel`；`com.ijpay.xpay.*`→`XpayChannel`；`com.ijpay.paypal.*`→仅允许 `channels/PaypalChannel.java`（`PayPalApi` / `PayPalApiConfig` / `PayPalApiConfigKit` 唯一出现点）；`com.ijpay.core.*`→`XpayChannel`、`QqChannel`、`UnionpayChannel`、`FuiyouChannel`、`PaypalChannel`（`WxPayKit` 验签与 `IJPayHttpResponse` 出现点）；`com.alibaba.fastjson.*`→`internal/IjpayJson.java`；`cn.aifei.log.*`→`internal/IjpayLog.java`）；`internal.*` 只允许 `aifei/`、`internal/` 自身与根包门面文件 `IjpayKit.java` / `IjpayNotifyKit.java` 引用（门面转发；`IjpayException` / `IjpayClient` / `client/*` / `spi/*` 仍零 internal 引用） |
| `G-05` | `g05Java8AndBytecode` | `target/classes` 全部 class（含嵌套）major == 52；源码无 `var `、`record `、`"""`、`sealed `、`List.of(`/`Map.of(`/`Set.of(`、`instanceof` 模式匹配；无 `extends com.ijpay.` / `extends com.alipay.` / `extends com.stripe.` |
| `G-06` | `g06DependencyDiscipline` | pom 直接依赖集合（groupId:artifactId:scope/optional）**精确等于** §7.1 的 18 项；无日志门面 / 绑定坐标；§7.2 的 6 个 exclusion 坐标精确存在 |
| `G-07` | `g07NoResultValueObjectsNoMappingNoConversion`（`PassthroughGateTest`） | 主源码不得出现值对象族名（`*OrderResult` / `*QueryResult` / `*RefundResult` 形态的类或 `class ...Result`）；不得出现 `BigDecimal` / `Long.parseLong` / `Double.parseDouble` / `doubleValue` / `fenToYuan` / `yuanToFen`；`internal/channels` 内不得出现 `put(` / `putIfAbsent(` / `.remove(`（零参数改写）；不得存在响应归一工具（`xmlToMap` / `parseObj` 用于响应）与结果映射方法名（`toOrderResult` / `toQueryResult` / `toRefundResult`） |
| `G-08` | `g08PublicSignatureTypes`（`PassthroughGateTest`） | 公共类型（根包 / `client` / `spi`）所有 `public` 方法的参数类型、返回类型、`throws` 类型集合 ⊆ {§4.1 的 24 项白名单} ∪ {`String`、`boolean`、`int`、`Map`、`Set`、`Class`、`Type`/`IjpayNotify` 等模块公共类型}；不得出现裸 `Object` 返回值、`JSONObject`、`okhttp3.*`、`internal.*` |
| `A-01` | `a01NoContainerArtifacts` | 无 Dockerfile / 容器编排 / `helm/` / `charts/`；`src/main/java` 无 `public static void main(String[]` |
| `A-02` | `a02NoForbiddenDocWord` | `README.md` / `AGENTS.md` / `docs/**/*.md` 不含项目禁用词根 |
| `A-03` | `a03NoGlobalMutableState` | **唯一登记例外**：仅允许 `internal/channels/PaypalChannel.java` 调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`（`PayPalApi` 内部访问 `PayPalApiConfigKit` / `AccessTokenKit` 属 IJPay 内部实现，模块源码不直接调用 `AccessTokenKit`）；除该文件该登记调用外，主源码不得出现任何 `*ApiConfigKit`、`ThreadLocal`、`Configuration.setDefaultApiClient`、`Configuration.getDefaultApiClient`、`Security.addProvider`、`System.setProperty`、`System.getProperties().put`、`Stripe.apiKey`；`PaypalChannel` 亦不得出现 `setThreadLocalApiConfig` / `setThreadLocalClientId` 等线程绑定调用 |
| `A-04` | `a04OfflineOnly` | `src/test/java` 零 `http://` / `https://` 字面量；`src/main/java` 的 `https://` 只允许出现在 `internal/IjpayGateways.java`（支付宝官方网关常量） |
| 依赖侧 ① | `IjpayDepsBytecodeTest#classpathClassesAreJava8` | 遍历 classpath 每个 JAR 的全部 `.class` 读 `major_version`，跳过 `module-info.class` 与 `META-INF/versions/**`，断言 `<= 52` |
| 依赖侧 ② | `IjpayDepsBytecodeTest#dependencyCoordinatesPinned` | classpath 中不存在 `dom4j:dom4j` 与 `bcprov-jdk15on`；存在 `org.dom4j:dom4j:2.1.5`、`bcprov-jdk18on:1.86`、`stripe-java:34.1.0`、IJPay 各构件 `3.0.0` |

门禁**不得为兼容错误用法放宽或绕过**；断言变更必须先改本文对应章节。

---

## 10. 任务列表（有序，T01 固定为项目基础设施）

| 任务 | 内容 | 依赖 | 文件（恰好归属本任务） |
| --- | --- | --- | --- |
| **T01** | 项目基础设施：根 `AGENTS.md` 例外登记、根 pom 模块登记、模块 pom（18 依赖 + 6 exclusion + 编译/surefire/javadoc/source 配置）、模块 AGENTS、变更日志、目录骨架 | — | `AGENTS.md`（根，追加 §4.3 条目）、`pom.xml`（根，`<modules>` 插入 `<module>aifei-ijpay</module>`）、`aifei-ijpay/pom.xml`、`aifei-ijpay/AGENTS.md`、`aifei-ijpay/CHANGELOG.md` |
| **T02** | 内部基础件（唯一定义点）：类型白名单、异常与消息模板、脱敏、凭据读取、表单解析与拷贝、JSON 读取、网关常量、应答文本、日志点、依赖探测 | T01 | `internal/IjpayTypes.java`、`internal/IjpayErrors.java`、`internal/IjpayMask.java`、`internal/IjpayResource.java`、`internal/IjpayForms.java`（含 `IjpayNotifies` 字段读取）、`internal/IjpayJson.java`、`internal/IjpayGateways.java`、`internal/IjpayAcks.java`、`internal/IjpayLog.java`、`internal/IjpayDeps.java`；`IjpayException.java` |
| **T03** | 配置模型与凭据：全局键、通道快照、通道键解析、支付宝通道键校验、`verify.<n>` / `cert-sn` | T02 | `internal/IjpayConfig.java`、`internal/IjpayChannelConfig.java`、`internal/IjpayChannelConfigLoader.java`、`internal/AlipayChannelConfig.java`、`internal/AlipayVerifyKey.java` |
| **T04** | 公共面声明：通道客户端接口 + 回调事件 SPI | T02 | `IjpayClient.java`、`client/Alipay3Client.java`、`client/Alipay2Client.java`、`client/StripeClient.java`、`client/QqClient.java`、`client/JdpayClient.java`、`client/UnionpayClient.java`、`client/FuiyouClient.java`、`client/XpayClient.java`、`client/PaypalClient.java`、`spi/IjpayNotify.java`、`spi/IjpayNotifyListener.java` |
| **T05** | 支付宝 V3 通道（`ApiClient` / `AliPayTradeApi` / `GenericExecuteApi` 显式构造 + 验签 + 事件参数表） | T03, T04 | `internal/channels/Alipay3Channel.java` |
| **T06** | 支付宝 V2 通道（`AliPayApiConfig` 显式客户端 + 验签 + 事件参数表） | T03, T04 | `internal/channels/Alipay2Channel.java` |
| **T07** | Stripe 通道（显式 `StripeClient` + `constructEvent` 验签 + JSON 事件字段） | T03, T04 | `internal/channels/StripeChannel.java` |
| **T08** | 静态参数渠道：QQ / 银联 / XPay / 富友（透传 + 验签） | T03, T04 | `internal/channels/QqChannel.java`、`internal/channels/UnionpayChannel.java`、`internal/channels/XpayChannel.java`、`internal/channels/FuiyouChannel.java` |
| **T09** | 京东通道 + PayPal 通道（交易透传 + 装配期配置注册 + 验签） | T03, T04 | `internal/channels/JdpayChannel.java`、`internal/channels/PaypalChannel.java` |
| **T10** | 注册表与门面：通道注册 / 默认通道 / 装配状态、验签接口、占位通道、`IjpayKit`、`IjpayNotifyKit` | T04, T05, T06, T07, T08, T09 | `internal/IjpayChannelManager.java`、`internal/IjpayVerifier.java`、`internal/UnsupportedChannel.java`、`IjpayKit.java`、`IjpayNotifyKit.java` |
| **T11** | 接入层：插件（装配/启停/容器注册）、HIO 入站 Handler、传输桥接接口 | T10 | `aifei/IjpayPlugin.java`、`aifei/IjpayHandler.java`、`aifei/IjpayIo.java` |
| **T12** | 测试基础设施：密钥与自签证书现场生成、静默日志、属性构造、装配助手、V3 原生桩 | T11 | `src/test/java/cn/hg/aifei/ijpay/support/IjpayTestCrypto.java`、`support/NoOpLogFactory.java`、`support/IjpayTestProps.java`、`support/IjpayTestEnv.java`、`internal/channels/Alipay3TradeApiStub.java` |
| **T13** | 架构门禁测试（G-01..G-06 + A-01..A-04 / G-07・G-08） | T11, T12 | `src/test/java/cn/hg/aifei/ijpay/ArchitectureBoundaryTest.java`、`src/test/java/cn/hg/aifei/ijpay/PassthroughGateTest.java` |
| **T14** | 依赖侧字节码与坐标断言测试 | T12 | `src/test/java/cn/hg/aifei/ijpay/internal/IjpayDepsBytecodeTest.java` |
| **T15** | 单测：装配 / 生命周期 / 取用 / 配置校验 / 错误与脱敏 / 依赖缺失 | T13, T14 | `src/test/java/cn/hg/aifei/ijpay/IjpayPluginTest.java`、`IjpayKitTest.java`、`internal/IjpayChannelConfigTest.java`、`internal/IjpayErrorsTest.java`、`internal/IjpayDepsTest.java` |
| **T16** | 单测：验签（支付宝 V3/V2 轮换与 `cert-sn`；其它渠道）、回调事件字段、HIO 闭环 | T15 | `src/test/java/cn/hg/aifei/ijpay/internal/AlipayVerifyTest.java`、`internal/ChannelVerifyTest.java`、`IjpayNotifyTest.java`、`IjpayHandlerTest.java` |
| **T17** | 单测：透传契约（原生对象直出、异常原样外抛）与公共签名契约 | T16 | `src/test/java/cn/hg/aifei/ijpay/internal/channels/ClientPassthroughTest.java`、`src/test/java/cn/hg/aifei/ijpay/ClientContractTest.java` |
| **T18** | 文档：README（用户视角结构 + `## 极简设计`）、测试文档（AC ↔ 用例 ↔ 结果） | T17 | `aifei-ijpay/README.md`、`aifei-ijpay/docs/testing.md` |

**顺序与依赖说明**：T01 →（T02）→（T03、T04 可并行）→（T05…T09 可并行）→ T10 → T11 → T12 → T13/T14 → T15 → T16 → T17 → T18。`docs/prd.md`（需求关）与 `docs/design.md`（本文，设计关）不在任务列表内。**总计 45 个主源码文件 + 19 个测试文件 + 7 个构建/文档文件**，每个文件恰好归属一个任务。

---

## 11. 跨文件约定

1. **命名**：`XxxKit` = 有状态门面（依赖 `IjpayPlugin#start` 装配，未装配 / 已停止即失败）——`IjpayKit`、`IjpayNotifyKit`；`XxxException` = 统一异常——`IjpayException`；接口用名词性后缀——`XxxClient`（9 个通道客户端）、`IjpayVerifier`、`IjpayIo`、`IjpayNotifyListener`；内部实现类用 `<Type>Channel`（`Alipay3Channel` 等）与 `UnsupportedChannel`；无 `XxxUtil` / `XxxHelper` / `XxxSupport` / `XxxManager` 之外的语义重叠后缀，注册表统一 `IjpayChannelManager`（在 `internal`）。
2. **错误码**：不设错误码。模块自判失败一律 `IjpayException`（`RuntimeException`）；原生异常 / 原生错误响应原样透传；`cause` 保留不入消息。
3. **异常消息模板（唯一定义点 `IjpayErrors`）**：
   - `支付配置缺失：<key>`、`支付配置非法：<key>=<maskedValue>，<detail>`、`支付默认通道未登记：<name>`
   - `支付模块未装配或已停止`、`支付通道不存在：<name>`、`支付通道适配器未落地：<name>（type=<type>）`、`支付通道类型不匹配：<name>（type=<type>），期望 <clientType>`
   - `缺少支付通道依赖：<g>:<a>:<v>（optional，需消费方自带）`、`支付回调验签失败：channel=<name>`、`支付入参不能为 null：<param>`
   - 消息**不得**含凭据明文、回调报文原文；配置值只经 `IjpayMask` 拼接。
4. **脱敏样式**：`***（长度 n）`；`cert-sn` 显示前 8 位 + `***`；未知键默认脱敏。
5. **常量唯一定义点**：通道类型常量与合法值串联在 `IjpayTypes`；配置键名常量与默认值在 `IjpayConfig` / `IjpayChannelConfig` / `AlipayChannelConfig`；网关 URL 只在 `IjpayGateways`；应答文本只在 `IjpayAcks`；状态码（`200` / `400`）与路径前缀（`/ijpay/notify/`）只在 `IjpayHandler`；`Class.forName` 只在 `IjpayDeps`；`Log` 调用只在 `IjpayLog`；`JSON` 解析只在 `IjpayJson`；`PayPalApiConfigKit` 调用只在 `internal/channels/PaypalChannel`；表单解析与 `Map` 拷贝只在 `IjpayForms`。实现类不得复制。
6. **线程与状态**：`IjpayChannelManager` 用 `ConcurrentHashMap` + `volatile` 维护注册表 / 默认通道 / `started`；**禁止 `ThreadLocal`**；原生对象在装配期一次性构建并只读共享（`ApiClient` / `AlipayClient` / `StripeClient` / `PayPalApiConfig` 每通道独占）；除 `paypal` 通道在 `internal/channels/PaypalChannel.java` 中调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`（唯一登记的进程级登记例外）外，禁止任何进程级 SDK 全局配置调用；`PayPalApiConfig` 每通道独占并同时作为注册入参。
7. **注释规范**：简体中文；公共类型与公共成员必须 javadoc 并写全 `@param` / `@return` / `@throws`；只写最终事实，禁止指向内部文档章节、内部追踪编号、角色署名、过程状态留痕；保留英文原文的只有 javadoc 标签名、代码标识符、配置键名与异常消息；原创文件写统一版权头（`Copyright 2014-2026 糊搞 (3722711@qq.com)` / `https://gitee.com/gollyhu`）。
8. **源码格式**：UTF-8；缩进 4 空格；Java 8 语法与 API 双约束。

---

## 12. 需求 → 设计映射（PRD 14 条 P0）

| P0 | 设计落点 | 门禁 / 用例 |
| --- | --- | --- |
| `R-01` 装配入口 | `IjpayPlugin`（§3.4、§8.1）、`IjpayConfig` / `IjpayChannelConfigLoader`、`IjpayChannelManager` | G-01、G-04；`IjpayPluginTest`、`IjpayKitTest` |
| `R-02` 类型矩阵（10 种） | `IjpayTypes`（§4.4、§6.2）；`wxpay` 占位 `UnsupportedChannel` | `IjpayPluginTest`（10 通道装配、非法 type 列合法值、wxpay 交易异常） |
| `R-03` 客户端取用 | `IjpayKit#use/defaultClient/channels`（§3.1） | `IjpayKitTest` |
| `R-04` 交易 API 透传 | `client/*Client` 签名 + `channels/*Channel`（§3.2、§8.2）；无值对象 / 无映射 | G-07、G-08；`ClientContractTest`、`ClientPassthroughTest` |
| `R-05` 动作覆盖 | §2.4 显式入口表：9 个落地通道覆盖「下单 / 查单 / 退款」（`paypal` 走 `PayPalApi` 原生入口，装配期向 `PayPalApiConfigKit` 注册为唯一登记例外，§2.5） | `ClientContractTest`、`ClientPassthroughTest` |
| `R-06` 验签委托原生 | `IjpayNotifyKit`（唯一验签调用点）+ 各渠道 `verify`（§2.4、§3.1） | `AlipayVerifyTest`、`ChannelVerifyTest` |
| `R-07` 轮换与 `cert-sn` | `AlipayChannelConfig` / `AlipayVerifyKey`（§6.3、§6.6） | `AlipayVerifyTest`、`IjpayChannelConfigTest` |
| `R-08` 多商户隔离 | 每通道独享原生对象；A-03 禁进程级全局与线程绑定（唯一登记例外：`paypal` 在 `PaypalChannel` 的 `PayPalApiConfigKit` 登记 / 注销 / 读取） | G-05、A-03；`IjpayPluginTest`（并发交替调用不串扰）、`AlipayVerifyTest` |
| `R-09` 统一事件 + HIO 闭环 | `spi.IjpayNotify` / `IjpayNotifyListener` / `aifei.IjpayHandler` / `IjpayIo` / `IjpayNotifies` / `IjpayAcks`（§3.3、§6.4、§8.3） | `IjpayNotifyTest`、`IjpayHandlerTest` |
| `R-10` 依赖缺失可读异常 | `IjpayDeps`（§7.3） | `IjpayDepsTest`、`IjpayDepsBytecodeTest` |
| `R-11` 依赖纪律 | §7.1 / §7.2（18 项 + 6 exclusion） | G-06、`IjpayDepsBytecodeTest` |
| `R-12` 门禁全套保留 | §9（12 条门禁 + 2 条依赖侧断言），唯一口径改写仍为 G-02；A-03 按 §4.3 登记增加 `paypal` 登记例外 | `ArchitectureBoundaryTest`、`PassthroughGateTest` |
| `R-13` 错误语义边界 | §3.1 / §11（`IjpayException` 与原生异常原样透传） | `IjpayErrorsTest`、`ClientPassthroughTest` |
| `R-14` 并存零互改 | G-03（禁 `cn.aifei.pay` / `cn.aifei.weixin`）、不改 `aifei-pay` | G-03；`mvn -o clean verify` |

**`AC-05` 覆盖说明**：9 个落地通道均覆盖下单 / 查单 / 退款，含 **`paypal`**（用户裁决方案 B：走 IJPay-PayPal 原生 `PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)`，装配期 `PayPalApiConfigKit.putApiConfig` 进程级注册为唯一登记例外，§2.5、§4.3、§9 `A-03`）；`wxpay` 为唯一未落地占位（取用与验签均抛可读异常）。该例外已按登记制度在根 `AGENTS.md` 与 §4.3 写明，其余门禁一条不放宽。

---

## 13. 文档交付规划

| 文档 | 面向 | 必含内容 |
| --- | --- | --- |
| `README.md` | 使用者 | 按根 `AGENTS.md` 的 README 结构（定位与场景 → 5 分钟快速开始 → 常用用法 → 深入使用〔按业务场景：扫码收款、查单、退款、回调验签与入站、多商户/多应用并存、凭据轮换〕→ 高级使用 → 注意事项与技术难点〔含 IJPay 3.0.0 版本耦合、消费方自带 optional 依赖、`paypal` 交易使用 IJPay-PayPal 原生 API 且装配期向 `PayPalApiConfigKit` 注册（唯一登记例外，消费方不得另用其线程绑定）、`wxpay` 占位、`stop()` 后已注入字段持旧实例〕→ 参考〔配置键总表、异常对照、白名单索引〕）；含 `## 极简设计` 并链接 `../docs/极简设计准则.md` |
| `docs/design.md` | 设计者 / 实现者 | 本文（含 `## 极简设计取舍`，§14） |
| `docs/testing.md` | 测试维护者 | 测试策略（零联网、现场生成密钥、手工桩）、用例清单、「AC 编号 ↔ 用例 ↔ 结果」三列、离线边界 |
| `AGENTS.md`（模块） | 开发代理 / 贡献者 | 硬性约束、依赖纪律、公共面与白名单纪律、包边界与门禁表、唯一定义点清单、行为契约速查、验证命令、`## 极简约束` |
| `CHANGELOG.md` | 发布 | 首条 `1.0.0-SNAPSHOT`（与 pom 版本一致） |
| `docs/channels.md` | — | **不单列**：渠道配置合并进本文 §6 与 README 配置键总表，避免多源漂移 |

---

## 14. 极简设计取舍

- **公共面规模**：根包 4 类型 + `client` 9 接口 + `spi` 2 类型（另有非承诺接入层 3 类型）；相对 `aifei-pay` 删掉内核边界双体系（`PayKernel` / `ChannelKernel`）、9 个 `*Kernel`、4 个值对象、结果映射层、金额换算与交易文本校验、响应归一工具；主源码由 54 文件降为 45 文件。
- **刻意不引入**：交易结果值对象、统一请求值对象、`code()` 错误码抽取、交易状态机与幂等缓存、金额（分 / 元）换算、Money / 参数校验层、`XxxUtil` 工具类、抽象扩展点（provider / SPI 除回调监听器外为空）、多套配置映射键。
- **为承载透传而必须接受的复杂**：24 项第三方类型白名单（精确断言）、每渠道一个 `channels/*Channel`（IJPay 入口唯一出现点）、每渠道验签分派、`verify.<n>` 轮换与 `cert-sn` 规则、`IjpayDeps` 11 组探测（新增 `requirePaypal()`）、依赖 18 项与 6 exclusion、全套门禁。
- **代价（明确接受并写入 README）**：公共面与 IJPay 3.0.0 耦合；消费方必须自带对应 `optional` 构件；`qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` 的交易参数由调用方按 IJPay 原生要求组装（模块只提供通道装配与验签）；`paypal` 交易走 IJPay-PayPal 原生 API 并接受 `PayPalApiConfigKit` 进程级注册的登记例外（用户裁决方案 B，唯一例外，仍禁线程绑定）；`wxpay` 占位。
- **规则唯一定义点**：见 §5 表；实现类不得复制。
- **配置只留模块消费的键**：全局 5 键 + 通道通用 2 键 + 分类型键（§6）；不做未消费键的「占位配置」。

完整准则见 [`../../docs/极简设计准则.md`](../../docs/极简设计准则.md)。

---

## 15. 假设、待明确事项与风险

| 编号 | 项 | 设计口径 | 影响 / 处置 |
| --- | --- | --- | --- |
| `D-1` | 一通道一商户 / 应用（PRD `A-1` / `Q-1` 默认口径） | `pay.<name>.default-merchant-id` 即该通道的 `appId`；多商户即多通道 | 若改为一通道多应用，`IjpayConfig`、通道键与 `IjpayKit` 取用入口需重写 |
| `D-2` | 配置前缀沿用 `pay.*`（PRD `A-2` / `Q-4`） | 全部键名以 `pay.` 起 | 改前缀牵动 §6 全部键与 AC-01/02/07 断言 |
| `D-3` | 原生异常原样透传（PRD `A-3` / `Q-3`） | 公共方法 `throws` 声明原生受检异常，运行期原生异常直出 | 调用方 `catch` 原生异常；模块不提供统一错误码 |
| `D-4` | `paypal` 交易落地形态（用户裁决：**方案 B**） | 交易走 IJPay-PayPal 原生 `PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)` 透传（`PaypalClient`）；`PayPalApiConfigKit` 进程级注册作为**唯一登记例外**（装配期 `putApiConfig`、`stop()` 时 `removeApiConfig`，单点在 `PaypalChannel`），不使用其线程绑定 | 风险：`PayPalApiConfigKit` 进程级注册表被多个 `clientId` 共享，`removeApiConfig` 后 `_default_key_` 项可能残留（不影响其它通道、后续同 `clientId` 注册覆盖）；须已在根 `AGENTS.md` 与 §4.3 登记，门禁 `A-03` 按 §9 口径断言；若用户不接受该进程级注册例外，则需回到不提供 PayPal 交易或自研非 IJPay 调用链 |
| `D-5` | `fuiyou` 采用 `execution(FuiYouApiEnum, Map)` | 公共签名按显式入口定稿 | 若 IJPay 后续版本修正 `unifiedOrder` 系列为显式，可另行设计变更 |
| `D-6` | 支付宝页面下单纳入「下单」覆盖 | `Alipay3Client#pagePay`、`Alipay2Client#wapPay/pagePay` | 若认为属 P1，可删去 3 个方法并同步白名单（15、16 项） |
| `D-7` | 回调事件字段取值（§6.4） | 以 `IjpayNotifies` 标准键为单点；JSON 渠道按 `IjpayJson#flatten` 拍平后写标准键 | 字段名需在测试关以真实回调样本或渠道文档核对（`stripe` / `paypal` / `jdpay` 优先） |
| `D-8` | 验签入参形态为 `(channelName, body, headers)` | 表单渠道解析 `body`；JSON 渠道用 `body` + 报文头 | 若业务已自行解析表单，仍需回传原始 `body`（否则签名串不可复现） |
| `D-9` | 测试文档单列 `docs/testing.md` | 单列（与 `aifei-pay` 同构），内含 AC ↔ 用例 ↔ 结果 | — |
| 风险 `R-1` | IJPay / SDK 升级破坏公共签名 | 门禁 G-08 与白名单集合断言会立即失败 | README 声明「升级 IJPay 属破坏性变更」；升级前重跑 `dependency:tree` + 字节码断言 |
| 风险 `R-2` | 消费方缺 `fastjson` 却用 `stripe` / `paypal` 回调 | 装配期 `requireJson()` 抛可读 `IjpayException` | 文档在对应场景显式列出所需构件 |

---

## 附：实证命令速查（复核用）

```bash
# 根 BOM 与模块登记
grep -n "aifei-ijpay\|ijpay.version\|alipay.v3.version\|stripe.version" pom.xml
# 显式入口（以支付宝 V2 为例：显式 client 重载应为 0 处 kit）
javap -classpath $M2/com/github/javen205/IJPay-AliPay/3.0.0/IJPay-AliPay-3.0.0.jar -c -p com.ijpay.alipay.AliPayApi | grep -c "ApiConfigKit"
# 富友便捷方法依赖全局配置（证据）
javap -classpath $M2/com/github/javen205/IJPay-FuiYou/3.0.0/IJPay-FuiYou-3.0.0.jar -c -p com.ijpay.fuiyou.FuiYouPayApi | sed -n '/unifiedOrder(java.util.Map/,/areturn/p' | head -12
# PayPal 交易回落全局注册表（证据）
javap -classpath $M2/com/github/javen205/IJPay-PayPal/3.0.0/IJPay-PayPal-3.0.0.jar -c -p com.ijpay.paypal.accesstoken.AccessTokenKit | grep -n "PayPalApiConfigKit"
# 模块侧校验
mvn -o clean verify
mvn -o dependency:tree
javap -verbose target/classes/cn/hg/aifei/ijpay/IjpayKit.class | grep major   # 52
```

（`$M2` = 本机仓库 `C:/IDEs/apache-maven-repository`。）
