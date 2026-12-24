# aifei-ijpay

IJPay 3.0.0 的极简透传封装 SDK：把「多通道配置装配 → 按通道取用客户端 → 透传 IJPay 原生交易 API → 委托原生验签 → HIO 回调入站闭环」收口为最小公共面；业务持有的入参与返回值**就是 IJPay / 渠道 SDK 原生模型**。

- 坐标：`io.github.gollyhu:aifei-ijpay:1.0.0-SNAPSHOT`（`packaging=jar`）
- 包名：`cn.hg.aifei.ijpay`
- 基线：Java 8（语法与 API 双约束，主 JAR 全部 class major = 52）
- 模块类型：**库模块（SDK）**，不是应用工程；没有 `AppConfig` / `Launcher` / `service/` / 路由 / 表结构 / UI

---

## 1. 定位与场景

- **解决什么**：多渠道收款 / 查单 / 退款 / 回调验签的统一装配与隔离——换通道只改配置，业务对象仍是 IJPay 原生模型，不用在「IJPay 模型」和「模块值对象」之间来回转换。
- **适合谁**：Java 8 + aifei 后端开发者；已选用 IJPay 3.0.0，愿意在业务代码里直接持有渠道原生模型类型，只希望有人替自己解决装配、多应用隔离、凭据轮换、证书序列号、回调入站与依赖纪律。
- **不适合什么**：希望模块提供统一订单模型 / 结果映射 / 金额换算 / 幂等去重 / 订单状态机 / 落库对账 / 收银台 UI / Servlet 适配层的团队；需要 `wxpay` 交易能力而尚未选定内核（本期 `wxpay` 为已登记占位，明确报错）。
- **能力范围**：10 种通道类型（`alipay3`、`alipay2`、`wxpay`、`qq`、`jdpay`、`unionpay`、`paypal`、`stripe`、`fuiou`、`xpay`）可按 `pay.<name>.type` 装配；9 个落地通道覆盖下单 / 查单 / 退款透传与回调验签；`wxpay` 可装配但交易与验签均抛可读异常。

---

## 2. 5 分钟快速开始

以下步骤**不发起任何外部请求**：装配期只解析配置并预建客户端，启动完成后即可取到客户端。真正下单 / 查单 / 退款需要真实商户凭据与网络。

### 2.1 加依赖

`aifei` 由应用自带（本模块为 `provided`）；各渠道内核构件在本模块声明为 `optional`，**不会向下游传递**，用到哪个渠道就自己声明哪个。以 `alipay3` 为例：

```xml
<dependencies>
    <!-- 生态底座（应用自带） -->
    <dependency>
        <groupId>cn.aifei</groupId>
        <artifactId>aifei</artifactId>
        <version>1.1.2</version>
        <scope>provided</scope>
    </dependency>

    <dependency>
        <groupId>io.github.gollyhu</groupId>
        <artifactId>aifei-ijpay</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </dependency>

    <!-- alipay3 内核 -->
    <dependency>
        <groupId>com.github.javen205</groupId>
        <artifactId>IJPay-AliPay-V3</artifactId>
        <version>3.0.0</version>
    </dependency>
    <dependency>
        <groupId>com.alipay.sdk</groupId>
        <artifactId>alipay-sdk-java-v3</artifactId>
        <version>3.1.89.ALL</version>
        <exclusions>
            <exclusion><groupId>dom4j</groupId><artifactId>dom4j</artifactId></exclusion>
            <exclusion><groupId>org.bouncycastle</groupId><artifactId>bcprov-jdk15on</artifactId></exclusion>
            <exclusion><groupId>org.openapitools</groupId><artifactId>jackson-databind-nullable</artifactId></exclusion>
        </exclusions>
    </dependency>
    <!-- 证书模式（sign-mode=cert）运行期必需；公钥模式可不带 -->
    <dependency>
        <groupId>org.bouncycastle</groupId>
        <artifactId>bcprov-jdk18on</artifactId>
        <version>1.86</version>
    </dependency>
</dependencies>
```

> 只想先验证装配、不想引入任何渠道内核？把通道类型配成 `wxpay`（只需 `type` 与 `default-merchant-id`，零 optional 依赖）即可启动，`IjpayKit.channels()` 能看到它；取用客户端或验签会抛可读的「适配器未落地」异常。各渠道完整构件清单见 [§5.1](#51-其他渠道的透传入口)。

### 2.2 最少配置

`alipay3` 普通公钥模式（单通道可省略 `pay.default-channel`）：

```properties
pay.alipay-main.type = alipay3
pay.alipay-main.default-merchant-id = 2021000000000001
pay.alipay-main.env = sandbox
pay.alipay-main.sign-mode = key
pay.alipay-main.private-key = @file:/etc/pay/alipay-app-private-key.pem
pay.alipay-main.verify.0.type = key
pay.alipay-main.verify.0.value = @file:/etc/pay/alipay-public-key.pem
```

- `default-merchant-id` 即该通道的应用标识（支付宝的 `appId`）。
- 凭据值支持 `@file:<绝对路径>` 与内联文本；`classpath:` 引用会被判非法。

### 2.3 装配

模块提供 `cn.hg.aifei.ijpay.aifei.IjpayPlugin implements cn.aifei.plugin.Plugin`，加入插件链即可：

```java
public class AppConfig implements AifeiConfig {
    @Override
    public void configPlugin(Plugins plugins) {
        Prop prop = new Prop("pay.properties");   // 或复用应用配置源
        plugins.add(new IjpayPlugin(prop));
    }
}
```

- 重复 `start()` / `stop()` 幂等。
- 任一配置非法时 `start()` 立即抛 `IjpayException`（消息含完整键名），**不留半装配态**：随后任何取用都抛「支付模块未装配或已停止」。

### 2.4 取一个客户端，看到第一个结果

```java
// 已装配通道清单
Set<String> names = IjpayKit.channels();

// 按通道名取用（接口类型必须与通道类型匹配）
Alipay3Client client = IjpayKit.use("alipay-main", Alipay3Client.class);

// 或取默认通道客户端；容器内 @Inject IjpayClient 与它是同一实例
Alipay3Client defaultClient = IjpayKit.defaultClient(Alipay3Client.class);
```

到这里即可观察结果：`names` 含 `alipay-main`，`client.channelName()` 返回 `alipay-main`，同一通道多次取用得到同一实例。

---

## 3. 常用用法

### 3.1 取用方式

| 写法 | 说明 |
| --- | --- |
| `IjpayKit.use("alipay-main", Alipay3Client.class)` | 按通道名取客户端；通道不存在 / 类型不匹配 / 未装配均抛 `IjpayException` |
| `IjpayKit.defaultClient(Alipay3Client.class)` | 取 `pay.default-channel` 对应客户端；单通道时自动取该通道 |
| `@Inject IjpayClient client` | 容器注入默认通道客户端（与 `defaultClient` 返回同一对象） |
| `IjpayKit.channels()` | 已装配通道名（不可变集合，含 `wxpay` 占位） |
| `IjpayKit.notifyUrl()` / `IjpayKit.returnUrl()` | 读取全局 `pay.notify-url` / `pay.return-url`，未配置为空串 |

客户端接口与通道类型的对应关系固定：`alipay3→Alipay3Client`、`alipay2→Alipay2Client`、`stripe→StripeClient`、`qq→QqClient`、`jdpay→JdpayClient`、`unionpay→UnionpayClient`、`fuiyou→FuiyouClient`、`xpay→XpayClient`、`paypal→PaypalClient`；`wxpay` 没有客户端接口。

### 3.2 透传原生交易（以支付宝 V3 为例）

入参与返回值就是 IJPay / 渠道 SDK 的原生对象，模块不做字段映射、不做金额换算、不包装异常：

```java
Alipay3Client client = IjpayKit.use("alipay-main", Alipay3Client.class);

// 扫码预下单（原生模型 → 原生响应）
AlipayTradePrecreateModel model = new AlipayTradePrecreateModel();
model.setOutTradeNo("T2026010100001");
model.setTotalAmount("0.01");          // 原生金额字符串，模块不换算
model.setSubject("测试商品");
AlipayTradePrecreateResponseModel response = client.precreate(model);
String qrCode = response.getQrCode();

// 查单
AlipayTradeQueryModel queryModel = new AlipayTradeQueryModel();
queryModel.setOutTradeNo("T2026010100001");
AlipayTradeQueryResponseModel queryResponse = client.query(queryModel);

// 退款
AlipayTradeRefundModel refundModel = new AlipayTradeRefundModel();
refundModel.setOutTradeNo("T2026010100001");
refundModel.setRefundAmount("0.01");
AlipayTradeRefundResponseModel refundResponse = client.refund(refundModel);
```

- SDK 抛出的原生异常（如 `com.alipay.v3.ApiException`）**原样外抛**，调用方直接 `catch` 原生异常；只有模块自行判定的失败（未装配、通道不存在、入参为 `null`、配置非法等）才抛 `IjpayException`。
- 入参为 `null` 时抛 `IjpayException("支付入参不能为 null：<参数名>")`，在调用原生 SDK 之前拦截。

### 3.3 验签与回调事件

```java
// 只关心通过 / 失败：通过 true；签名缺失、类型不支持、凭据不匹配、校验失败均 false
boolean passed = IjpayNotifyKit.verify("alipay-main", rawBody, headers);

// 验签通过并产出统一回调事件；失败抛 IjpayException("支付回调验签失败：channel=alipay-main")
IjpayNotify notify = IjpayNotifyKit.verifyAndParse("alipay-main", rawBody, headers);
String outTradeNo = notify.outTradeNo();
String tradeStatus = notify.tradeStatus();
IjpayNotify.Type type = notify.type();          // TRADE / REFUND
```

- `rawBody` 必须是渠道原始报文（表单 urlencoded / JSON / XML 原样），`headers` 为报文头（大小写不敏感取值，`null` 视为空表）。
- **不修改入参、不写缓存**：同一报文重复调用结果恒等；模块不做去重，幂等由业务按 `outTradeNo` / `outRequestNo` 自行处理。
- 字段缺失一律归一为空串；`amount()` 是渠道原生金额字符串（元或渠道原样值，如 Stripe 为分），模块不做换算。

### 3.4 回调入站闭环（可选）

注册 `IjpayNotifyListener`，用 `IjpayHandler` 处理请求：读报文 → 验签 → 产生事件 → 按注册顺序各调用一次监听器 → 按渠道写应答。

```java
List<IjpayNotifyListener> listeners = Arrays.asList(notify -> {
    // 业务幂等与履约（模块不做去重 / 状态机）
    orderService.markPaid(notify.outTradeNo(), notify.amount());
});

new IjpayHandler(io, listeners).handle();
```

`IjpayIo` 由接入方适配实际 HTTP 容器（`path()` / `body()` / `headers()` / `reply(status, response)`）。Handler 约定：

- 请求路径为 `/ijpay/notify/<通道名>`。
- 验签通过：监听器各调用 1 次，回 `200` 与渠道成功应答（支付宝 / QQ / 京东 / 银联 / 富友 / XPay 为 `success`；Stripe / PayPal 为空串，由状态码表达）。
- 验签失败 / 路径非法 / 监听器抛 `IjpayException`：回 `400` 与渠道失败应答（`failure` 或空串），**监听器调用 0 次**，异常不向容器外抛。

### 3.5 最常用配置键

```properties
# 全局
pay.default-channel = alipay-main          # 多通道必填；单通道可省
pay.notify-url = https://pay.example.com/notify
pay.return-url = https://pay.example.com/return
pay.connect-timeout = 5000                 # 毫秒，正整数
pay.read-timeout = 15000                   # 毫秒，正整数

# 通道通用（每个通道必填）
pay.alipay-main.type = alipay3
pay.alipay-main.default-merchant-id = 2021000000000001
```

完整键表（含 `alipay2` / `stripe` / `paypal` / `qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` / `wxpay`）见 [§7.1](#71-配置键总表)。

---

## 4. 深入使用

### 4.1 扫码收款（当面付预下单）

**业务问题**：用户点「付款」后要拿到二维码内容展示；换通道（支付宝 / 微信 / 银联等）时业务代码只改取哪个客户端，不改模型。

**配置**（`alipay3` 证书模式，推荐生产使用）：

```properties
pay.alipay-main.type = alipay3
pay.alipay-main.default-merchant-id = 2021000000000001
pay.alipay-main.env = production
pay.alipay-main.sign-mode = cert
pay.alipay-main.private-key = @file:/etc/pay/alipay-app-private-key.pem
pay.alipay-main.app-cert = @file:/etc/pay/alipay-app-cert.crt
pay.alipay-main.root-cert = @file:/etc/pay/alipay-root-cert.crt
pay.alipay-main.verify.0.type = cert
pay.alipay-main.verify.0.value = @file:/etc/pay/alipay-public-cert.crt
```

**业务代码**：

```java
public class QrPayService {
    private final Alipay3Client alipay3 = IjpayKit.use("alipay-main", Alipay3Client.class);

    public String createQrCode(String outTradeNo, String amount) throws ApiException {
        AlipayTradePrecreateModel model = new AlipayTradePrecreateModel();
        model.setOutTradeNo(outTradeNo);
        model.setTotalAmount(amount);
        model.setSubject("订单 " + outTradeNo);
        model.setNotifyUrl(IjpayKit.notifyUrl());
        AlipayTradePrecreateResponseModel response = alipay3.precreate(model);
        return response.getQrCode();
    }
}
```

**语义差异**：

- `amount` 是原生金额字符串（元），模块不校验、不换算；金额与业务参数校验由调用方与 SDK 负责。
- 网关由 `env` 决定（`sandbox` / `production`）；显式配 `gateway-url` 时必须为 `https` 且 host 与环境对应官方网关一致，否则启动失败。
- 页面类下单（H5 / PC）见 [§5.3](#53-支付宝页面下单)。

### 4.2 查单与退款

**业务问题**：支付结果不确定时主动查单；售后退款要传原生退款模型并拿到原生退款响应。

**业务代码**：

```java
public class RefundService {
    private final Alipay3Client client = IjpayKit.use("alipay-main", Alipay3Client.class);

    public boolean paid(String outTradeNo) throws ApiException {
        AlipayTradeQueryModel model = new AlipayTradeQueryModel();
        model.setOutTradeNo(outTradeNo);
        AlipayTradeQueryResponseModel response = client.query(model);
        return "TRADE_SUCCESS".equals(response.getTradeStatus());
    }

    public void refund(String outTradeNo, String refundAmount, String outRequestNo) throws ApiException {
        AlipayTradeRefundModel model = new AlipayTradeRefundModel();
        model.setOutTradeNo(outTradeNo);
        model.setRefundAmount(refundAmount);
        model.setOutRequestNo(outRequestNo);   // 退款幂等键由业务自行生成与保存
        client.refund(model);
    }
}
```

**语义差异**：

- 各渠道动作名与入参形态不同，统一约定是「原生入口直通」：`Alipay3Client` 为 `precreate/query/refund/pagePay`；`Alipay2Client` 为 `precreate(model, notifyUrl)/query/refund/wapPay/pagePay`；`StripeClient` 为 `create/query/refund`；`qq/jdpay/unionpay/fuiyou/xpay/paypal` 的参数由调用方按 IJPay 原生要求组装（见 [§5.1](#51-其他渠道的透传入口)）。
- IJPay 不提供的动作，本模块不提供入口，也不会返回伪造的成功。

### 4.3 回调验签与入站闭环

**业务问题**：渠道异步通知要验签、解析成统一事件、交给业务履约，并按渠道要求回写应答（应答写错会被渠道重复通知）。

**配置**（继续用 4.1 的 `alipay-main`；再加一个 Stripe 通道示意跨渠道）：

```properties
pay.default-channel = alipay-main
pay.stripe-main.type = stripe
pay.stripe-main.default-merchant-id = acct_main
pay.stripe-main.api-key = @file:/etc/pay/stripe-api-key.txt
pay.stripe-main.webhook-secret = @file:/etc/pay/stripe-webhook-secret.txt
```

**业务代码（监听器 + 手工处理）**：

```java
public class PayNotifyService {
    private final List<IjpayNotifyListener> listeners = Collections.singletonList(notify -> {
        if (notify.type() == IjpayNotify.Type.REFUND) {
            orderService.markRefunded(notify.outTradeNo(), notify.outRequestNo(), notify.amount());
        } else {
            orderService.markPaid(notify.outTradeNo(), notify.amount());
        }
    });

    // 方式一：业务自己接入 HTTP 容器，自己写应答
    public void onAlipayNotify(String rawBody, Map<String, String> headers, HttpResponder responder) {
        if (!IjpayNotifyKit.verify("alipay-main", rawBody, headers)) {
            responder.write(400, "failure");
            return;
        }
        IjpayNotify notify = IjpayNotifyKit.verifyAndParse("alipay-main", rawBody, headers);
        listeners.forEach(listener -> listener.onNotify(notify));
        responder.write(200, "success");
    }

    // 方式二：交给 IjpayHandler，应答与失败分支由它统一处理
    public void onNotify(IjpayIo io) {
        new IjpayHandler(io, listeners).handle();
    }
}
```

**语义差异**：

- 支付宝 / QQ / 银联 / XPay 的回调为表单报文；京东为 XML 形态；Stripe / PayPal 为 JSON + 请求头（`Stripe-Signature`，PayPal 的 `paypal-transmission-sig` / `paypal-transmission-id` / `paypal-transmission-time`）。报文原样传入即可，不要先自行解析后再拼回。
- 回调事件字段来源：`out_trade_no`、`out_request_no`、`trade_status`、`total_amount`；Stripe 与 PayPal 会先拍平 JSON 并写入等价标准键（字段映射见 [`docs/design.md`](docs/design.md) §6.4）。
- 事件类型判定：Stripe 事件 `type` 以 `refund.` 开头为 `REFUND`；PayPal 事件 `event_type` 含 `REFUND` 为 `REFUND`；其余渠道 `refund_fee` 键存在或 `out_request_no` 非空为 `REFUND`。
- 验签失败时 `verify` 返回 `false`（只经模块日志告警一次，消息只含通道名，不含报文与凭据）；`verifyAndParse` 与 `IjpayHandler` 抛 / 回验签失败。这是唯一固定口径。

### 4.4 多商户 / 多应用并存（含 PayPal 例外）

**业务问题**：同一进程要服务多个商户 / 多个应用，各自凭据不同，调用之间不能串用配置。

**做法**：一个通道 = 一个商户 / 应用；需要多个就配多个通道（`pay.<name>.*`），并指定 `pay.default-channel`：

```properties
pay.default-channel = alipay-a

pay.alipay-a.type = alipay3
pay.alipay-a.default-merchant-id = 2021000000000001
# ... 应用 A 的凭据与 verify.*

pay.alipay-b.type = alipay3
pay.alipay-b.default-merchant-id = 2021000000000002
# ... 应用 B 的凭据与 verify.*
```

```java
Alipay3Client appA = IjpayKit.use("alipay-a", Alipay3Client.class);
Alipay3Client appB = IjpayKit.use("alipay-b", Alipay3Client.class);
// 两个实例各自持有独立的原生客户端 / 配置；同一线程交替调用与多线程并发调用互不串扰
```

**语义差异**：

- 每通道独占原生客户端与凭据；除 `paypal` 外，模块不调用任何进程级全局 SDK 配置，也不用线程绑定传参。
- **`paypal` 的唯一例外**：IJPay-PayPal 的交易入口内部在 token 缓存未命中时回落进程级 `PayPalApiConfigKit`，因此 `PaypalChannel` 在装配期调用 `PayPalApiConfigKit.putApiConfig` 登记该通道的 `PayPalApiConfig`，`stop()` 时调用 `removeApiConfig(clientId)` 注销。这属于已登记的进程级登记例外：
  - 注册键为 `default-merchant-id`（PayPal `clientId`），因此多个 PayPal 通道请使用不同 `default-merchant-id`。
  - 不使用 `PayPalApiConfigKit` 的 `setThreadLocalApiConfig` / `setThreadLocalClientId`；消费方也不要使用其线程绑定形态。
  - `_default_key_` 默认项在 `removeApiConfig(clientId)` 后可能残留，属 IJPay 内部行为，不影响其它通道，也不影响后续同 `clientId` 重新注册。

### 4.5 凭据轮换与证书序列号

**业务问题**：支付宝更换密钥 / 证书时不能停机；配错证书要启动即发现，而不是上线后验签全失败。

**做法**：同一通道并存多组 `verify.<n>`（`n` 从 `0` 起连续），重启后生效：

```properties
# 轮换期：旧的 verify.0 与新的 verify.1 并存，任一通过即通过
pay.alipay-main.verify.0.type = cert
pay.alipay-main.verify.0.value = @file:/etc/pay/alipay-public-cert-old.crt
pay.alipay-main.verify.1.type = cert
pay.alipay-main.verify.1.value = @file:/etc/pay/alipay-public-cert-new.crt
```

**业务代码**（仍是同一条验签入口，无需改代码）：

```java
boolean ok = IjpayNotifyKit.verify("alipay-main", rawBody, headers);
```

**语义差异**：

- 报文携带 `alipay_cert_sn`（证书模式）时，只尝试 `cert` 类凭据中序列号匹配者；**匹配不到任何凭据即失败**。
- 报文未携带 `alipay_cert_sn` 时：仅当通道只有**一张** `cert` 凭据才使用它；配有多张证书时不猜测（选择集为空 → 失败）；`key` 类凭据始终可用。
- 单组凭据校验异常只淘汰该组，不中断后续凭据。
- `verify.<n>.cert-sn` 可选：显式配置时必须为 32 位小写 hex 且等于证书实际序列号（`MD5(issuerX500Principal.getName() + serialNumber)` 补足 32 位），否则启动失败并指向该键。
- 轮换完删除旧项并重启即可；本模块不做配置热更新。

---

## 5. 高级使用

### 5.1 其他渠道的透传入口

| `type` | 客户端接口 | 落地动作（原生入口） | 需消费方自带的 optional 构件 |
| --- | --- | --- | --- |
| `alipay3` | `Alipay3Client` | `precreate` / `query` / `refund` / `pagePay` | `IJPay-AliPay-V3:3.0.0` + `alipay-sdk-java-v3:3.1.89.ALL`（证书模式另需 `bcprov-jdk18on:1.86`） |
| `alipay2` | `Alipay2Client` | `precreate` / `query` / `refund` / `wapPay` / `pagePay` | `IJPay-AliPay:3.0.0` + `alipay-sdk-java:4.40.1067.ALL`（证书模式另需 `bcprov-jdk18on:1.86`）；`fastjson` / `okhttp` 运行期依赖 |
| `stripe` | `StripeClient` | `create` / `query` / `refund`（`PaymentIntent` / `Refund`） | `IJPay-Stripe:3.0.0` + `stripe-java:34.1.0` + `fastjson:2.0.66` |
| `qq` | `QqClient` | `unifiedOrder` / `orderQuery` / `orderRefund` | `IJPay-QQ:3.0.0`（含 `IJPay-Core`） |
| `jdpay` | `JdpayClient` | `uniOrder` / `queryOrder` / `refund`（XML 字符串） | `IJPay-JDPay:3.0.0` |
| `unionpay` | `UnionpayClient` | `execution(gatewayUrl, params)` | `IJPay-UnionPay:3.0.0` |
| `paypal` | `PaypalClient` | `createOrder` / `queryOrder` / `refund`（`String` 原生 JSON / 标识） | `IJPay-PayPal:3.0.0` + `fastjson:2.0.66` |
| `fuiyou` | `FuiyouClient` | `execution(FuiYouApiEnum, params)` | `IJPay-FuiYou:3.0.0` |
| `xpay` | `XpayClient` | `exePost(serverUrl, PayUrl, params)` | `IJPay-XPay:3.0.0` |
| `wxpay` | —（无客户端接口） | 占位：取用与验签抛「适配器未落地」 | `IJPay-WxPay` 不在依赖清单内 |

**Stripe 示例**：

```java
StripeClient stripe = IjpayKit.use("stripe-main", StripeClient.class);
PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
        .setAmount(100L)                 // 最小货币单位（分），原生语义
        .setCurrency("cny")
        .build();
PaymentIntent intent = stripe.create(params);
String clientSecret = intent.getClientSecret();

PaymentIntent queried = stripe.query(intent.getId());
Refund refund = stripe.refund(RefundCreateParams.builder().setPaymentIntent(intent.getId()).build());
```

**PayPal 示例**：

```java
PaypalClient paypal = IjpayKit.use("paypal-main", PaypalClient.class);
// data / orderId / captureId 为渠道原生 JSON 字符串或标识，模块不做字段映射与校验
IJPayHttpResponse response = paypal.createOrder("{\"intent\":\"CAPTURE\",\"purchase_units\":[{\"amount\":{\"currency_code\":\"USD\",\"value\":\"10.00\"}}]}");
int status = response.getStatus();
String body = response.getBody();
```

### 5.2 静态参数渠道的参数组装

`qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` 的 IJPay 原生交易入口**不接受配置对象**（凭据与商户号在原生参数里由调用方给出），所以通道配置只保留**验签凭据**；交易参数由调用方按 IJPay 文档组装：

```java
QqClient qq = IjpayKit.use("qq-main", QqClient.class);
Map<String, String> params = new HashMap<String, String>();
params.put("out_trade_no", "T2026010100001");
params.put("total_fee", "1");              // 按 IJPay-QQ 文档组装，模块不校验、不改写
String nativeResponse = qq.unifiedOrder(params);

JdpayClient jdpay = IjpayKit.use("jdpay-main", JdpayClient.class);
String xmlResponse = jdpay.uniOrder("<xml>...按 IJPay-JDPay 文档组装...</xml>");

UnionpayClient unionpay = IjpayKit.use("unionpay-main", UnionpayClient.class);
String unionResponse = unionpay.execution("https://gateway.95516.com/gateway/api/frontTransReq.do", params);

FuiyouClient fuiyou = IjpayKit.use("fuiyou-main", FuiyouClient.class);
String fyResponse = fuiyou.execution(FuiYouApiType.UNIFIED_ORDER, params);

XpayClient xpay = IjpayKit.use("xpay-main", XpayClient.class);
IJPayHttpResponse xpayResponse = xpay.exePost("https://api.example.com", WxPayUrlEnum.NATIVE_PAY, params);
```

### 5.3 支付宝页面下单

```java
// V3：GET 返回跳转 URL，POST 返回自提交表单 HTML
Alipay3Client alipay3 = IjpayKit.use("alipay-main", Alipay3Client.class);
Map<String, Object> bizParams = new HashMap<String, Object>();
bizParams.put("out_trade_no", "T2026010100002");
bizParams.put("total_amount", "0.01");
bizParams.put("subject", "测试商品");
bizParams.put("product_code", "FAST_INSTANT_TRADE_PAY");
String formHtml = alipay3.pagePay("alipay.trade.page.pay", "POST", bizParams);

// V2：H5 / PC 两种页面下单
Alipay2Client alipay2 = IjpayKit.use("alipay2-main", Alipay2Client.class);
AlipayTradeWapPayModel wapModel = new AlipayTradeWapPayModel();
wapModel.setOutTradeNo("T2026010100003");
wapModel.setTotalAmount("0.01");
wapModel.setSubject("测试商品");
wapModel.setProductCode("QUICK_WAP_WAY");
String wapForm = alipay2.wapPay(wapModel, IjpayKit.returnUrl(), IjpayKit.notifyUrl());
```

### 5.4 Stripe / PayPal 回调

- Stripe：请求头 `Stripe-Signature` 原样放入 `headers`，`rawBody` 用原始 JSON 字符串；验签委托 `StripeClient#constructEvent`，再经模块拍平 JSON 写入标准键。
- PayPal：`paypal-transmission-sig`、`paypal-transmission-id`、`paypal-transmission-time` 三个请求头原样放入 `headers`；验签为模块侧 JDK `SHA256withRSA` 实现（签名原文为 `transmissionId|transmissionTime|webhookId|crc32(body)`），Webhook 证书取 `pay.<name>.webhook-cert`。
- `paypal` 配置：`secret`、`webhook-id`、`webhook-cert`、`env`（可选 `sandbox` / `production`，默认 `production`）；`default-merchant-id` 即 `clientId`。

### 5.5 自定义 `IjpayIo`

`IjpayIo` 是传输桥接接口，由接入方适配实际 HTTP 容器即可复用 `IjpayHandler`：

```java
public final class ServletIo implements IjpayIo {
    // path: 请求路径（形如 /ijpay/notify/alipay-main）
    // body: 请求原始报文体
    // headers: 请求头（大小写不敏感取值由 Handler 内部处理）
    // reply: 写回状态码与应答体
    // param / params: 查询参数（Handler 不依赖，按接口契约提供）
}
```

### 5.6 全局回调地址

`pay.notify-url` / `pay.return-url` 通过 `IjpayKit.notifyUrl()` / `IjpayKit.returnUrl()` 读取（未配置为空串），用于统一下单时下发回调地址；单个通道需要不同地址时在原生模型里直接设置（如 `AlipayTradePrecreateModel#setNotifyUrl`）。

### 5.7 Java 8 与扩展边界

- 源码与主 JAR 均为 Java 8（语法 + API 双约束）；不引入日志门面 / 绑定，模块自身只经 `cn.aifei.log.Log` 记录。
- 扩展点仅回调监听器（`IjpayNotifyListener`）与传输桥接（`IjpayIo`）；没有 provider / SPI 抽象，新增渠道需改公共面与白名单并先过设计决策。
- 接入层 `aifei` 包（`IjpayPlugin` / `IjpayHandler` / `IjpayIo`）为非承诺接入层，可随版本演进；`internal` 及 `internal.channels` 为内部实现，消费方不应引用。

---

## 6. 注意事项与技术难点

1. **与 IJPay 3.0.0 + 渠道 SDK 版本强耦合**：公共面直接暴露 IJPay 与渠道原生模型类型，升级任一 IJPay / SDK 构件都可能改变公共签名，属破坏性变更。升级前请重跑依赖树与字节码基线断言。
2. **消费方必须自带 `optional` 构件**：本模块所有渠道内核与官方 SDK 均为 `optional`，不向下游传递。缺失时装配期或首次调用会抛 `IjpayException("缺少支付通道依赖：<g>:<a>:<v>（optional，需消费方自带）")`，不会让 `NoClassDefFoundError` / `ClassNotFoundException` 冒到业务代码。需要的构件见 [§5.1](#51-其他渠道的透传入口) 与 [`docs/design.md`](docs/design.md) §7。
3. **依赖版本锁定**：`alipay-sdk-java-v3` 排除 `dom4j:dom4j`、`bcprov-jdk15on`、`jackson-databind-nullable`；`alipay-sdk-java` 排除 `dom4j:dom4j`、`bcprov-jdk15on`、`fastjson`、`okhttp`、`okio`。`dom4j` 锁 `2.1.5`（2.2.0 起字节码超出 Java 8），不要再引入 `bcprov-jdk15on`（与 `bcprov-jdk18on` 同名类冲突）。`jackson-databind-nullable` 的排除基于该 SDK 版本引用 0 次，升级 SDK 前必须重新验证。
4. **Stripe Webhook 验签与 gson 版本**：`stripe-java:34.1.0` 的 `constructEvent` 运行时需要 gson 2.10.1+；若消费方直接声明 `alipay-sdk-java-v3` 导致 gson 被解析到 2.9.0，Stripe 验签会因缺 `ReflectionAccessFilter` 失败，此时请显式升级 `com.google.code.gson:gson`。
5. **`paypal` 进程级注册为例外**：仅 `PaypalChannel` 调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig`（`getApiConfig` 为允许的读取方法），不使用其线程绑定；其它通道与主源码不使用任何进程级全局 SDK 配置。`removeApiConfig(clientId)` 后 `_default_key_` 可能残留，不影响其它通道与同 `clientId` 重新注册。
6. **`wxpay` 为已登记占位**：可装配并出现在 `channels()`，但取用任意客户端接口与验签入口均抛 `IjpayException("支付通道适配器未落地：<name>（type=wxpay）")`；不与 `aifei-weixin` 混用，由用户二选一。
7. **`stop()` 后的已知边界**：`IjpayPlugin#stop()` 会注销 PayPal 配置并清空通道；`IjpayKit` / `IjpayNotifyKit` 取用一律抛「支付模块未装配或已停止」。但容器没有注销 API，**已注入的 `IjpayClient` 字段仍持旧实例**（`channelName()` 仍返回原通道名），请避免在运行期反复启停。
8. **验签口径**：业务判签名缺失、签名类型不受支持、凭据不匹配、校验失败：`IjpayKit.verify` 返回 `false`；`verifyAndParse` 与 `IjpayHandler` 分别抛 / 回验签失败。失败路径只经模块日志告警一次，消息只含通道名，不含报文原文与凭据。
9. **凭据脱敏与读取**：凭据类键与未知键在异常消息与日志中一律 `***（长度 n）`，`cert-sn` 只显示前 8 位 + `***`；凭据文本支持 `@file:<绝对路径>` 与内联 PEM / 裸 Base64（私钥），`classpath:` 引用判非法。仓库不存放任何凭据。
10. **不做的事**：不做幂等去重 / 缓存 / 状态机 / 落库 / 对账 / 重试 / 配置热更新；不做交易参数校验与金额换算。这些由业务或 IJPay 内核负责。
11. **`fuiou` 的合法类型值是 `fuiou`**（不是 `fuiyou`）；`alipay` 不是合法类型，必须写 `alipay3` 或 `alipay2`。

---

## 7. 参考

### 7.1 配置键总表

**全局键**

| 键名 | 必填 | 默认值 | 合法值 / 说明 |
| --- | --- | --- | --- |
| `pay.default-channel` | 多通道时必填 | 单通道自动取该通道 | 已声明通道名；指向未声明通道报「支付默认通道未登记：<name>」 |
| `pay.connect-timeout` | 否 | `5000` | 正整数（毫秒），`alipay3` 客户端连接超时 |
| `pay.read-timeout` | 否 | `15000` | 正整数（毫秒），`alipay3` 客户端读取超时 |
| `pay.notify-url` | 否 | 空串 | 全局默认异步回调地址（`IjpayKit#notifyUrl`） |
| `pay.return-url` | 否 | 空串 | 全局默认同步跳转地址（`IjpayKit#returnUrl`） |

**通道通用键**（`<name>` 不含点号；通道清单由 `type` 推导）

| 键名 | 必填 | 合法值 / 说明 |
| --- | --- | --- |
| `pay.<name>.type` | 是 | `alipay3` / `alipay2` / `wxpay` / `qq` / `jdpay` / `unionpay` / `paypal` / `stripe` / `fuiou` / `xpay`；未登记值启动失败并列出全部合法值 |
| `pay.<name>.default-merchant-id` | 是 | 非空白字符串；支付宝用作 `appId`，PayPal 用作 `clientId`，其余作为通道身份 |

**`alipay3` / `alipay2`（共用键集）**

| 键名 | 必填 | 默认值 | 合法值 / 说明 |
| --- | --- | --- | --- |
| `pay.<name>.env` | 是 | 无 | `sandbox` / `production`，决定默认网关并校验 `gateway-url` host |
| `pay.<name>.gateway-url` | 否 | 环境对应官方网关 | `https` 绝对 URL，host 须与环境一致 |
| `pay.<name>.sign-mode` | 否 | `cert` | `cert` / `key` |
| `pay.<name>.private-key` | 是 | 无 | PEM / `@file:` / 裸 Base64（PKCS#8） |
| `pay.<name>.app-cert` | `cert` 模式必填 | 无 | PEM / `@file:` |
| `pay.<name>.root-cert` | `cert` 模式必填 | 无 | PEM / `@file:` |
| `pay.<name>.charset` | 否 | `UTF-8` | 仅 `UTF-8` |
| `pay.<name>.sign-type` | 否 | `RSA2` | 仅 `RSA2` |
| `pay.<name>.verify.<n>.type` | 是（`n` 从 0 起连续） | 无 | `cert` / `key` |
| `pay.<name>.verify.<n>.value` | 是 | 无 | PEM / `@file:`；`cert` 为支付宝公钥证书，`key` 为支付宝公钥 |
| `pay.<name>.verify.<n>.cert-sn` | 否 | 自动计算 | 32 位小写 hex；显式配置时须与证书实际序列号一致 |

**其它类型（除标注可选外均为必填；凭据支持 `@file:` 与内联文本）**

| `type` | 键 |
| --- | --- |
| `stripe` | `api-key`、`webhook-secret` |
| `paypal` | `secret`、`webhook-id`、`webhook-cert`（PEM / `@file:`）、`env`（可选 `sandbox` / `production`，默认 `production`） |
| `qq` | `partner-key` |
| `jdpay` | `rsa-public-key` |
| `unionpay` | `api-key` |
| `fuiyou` | `mchnt-key` |
| `xpay` | `api-key` |
| `wxpay` | 无其它键（其余键不读取、不校验、不生效） |

### 7.2 异常对照

模块自身判定的失败统一抛 `cn.hg.aifei.ijpay.IjpayException`（`RuntimeException`，不设错误码）；IJPay / SDK 的原生异常与原生错误响应原样透传。

| 场景 | 消息模板 |
| --- | --- |
| 未装配 / 已停止 | `支付模块未装配或已停止` |
| 通道不存在 | `支付通道不存在：<name>` |
| 通道已登记但未落地（`wxpay`） | `支付通道适配器未落地：<name>（type=<type>）` |
| 取用接口与通道类型不匹配 | `支付通道类型不匹配：<name>（type=<type>），期望 <clientType>` |
| 必填配置缺失 / 凭据为空 | `支付配置缺失：<完整键名>` |
| 配置非法 | `支付配置非法：<键名>=<脱敏值>，<原因>`；非法 type 的 `<原因>` 为 `合法值：alipay3\|alipay2\|wxpay\|qq\|jdpay\|unionpay\|paypal\|stripe\|fuiou\|xpay` |
| 证书序列号与证书不一致 | `支付配置非法：<键名>（与证书实际序列号不一致）` |
| 默认通道未登记 | `支付默认通道未登记：<name>` |
| 缺依赖 | `缺少支付通道依赖：<g>:<a>:<v>（optional，需消费方自带）` |
| 通道初始化失败 | `支付通道初始化失败：channel=<name>`（成因在 `cause`，不进消息） |
| 回调验签失败（`verifyAndParse`） | `支付回调验签失败：channel=<name>` |
| 入参为 `null` | `支付入参不能为 null：<param>` |
| 回调路径非法 | `回调路径非法：<path>` |
| 配置源为 `null` | `支付配置源不能为 null` |

### 7.3 公共面第三方类型白名单索引（24 项）

公共面 = 根包 `cn.hg.aifei.ijpay` + `client` + `spi`；允许出现的第三方类型精确等于以下 24 项（集合相等断言，不得增删）：

- 支付宝 V3（7）：`com.alipay.v3.ApiException`、`com.alipay.v3.model.AlipayTradePrecreateModel`、`AlipayTradePrecreateResponseModel`、`AlipayTradeQueryModel`、`AlipayTradeQueryResponseModel`、`AlipayTradeRefundModel`、`AlipayTradeRefundResponseModel`（均在 `com.alipay.v3.model` 下）
- 支付宝 V2（9）：`com.alipay.api.AlipayApiException`、`com.alipay.api.domain.AlipayTradePrecreateModel` / `AlipayTradeQueryModel` / `AlipayTradeRefundModel` / `AlipayTradeWapPayModel` / `AlipayTradePagePayModel`、`com.alipay.api.response.AlipayTradePrecreateResponse` / `AlipayTradeQueryResponse` / `AlipayTradeRefundResponse`
- Stripe（5）：`com.stripe.exception.StripeException`、`com.stripe.model.PaymentIntent`、`com.stripe.model.Refund`、`com.stripe.param.PaymentIntentCreateParams`、`com.stripe.param.RefundCreateParams`
- IJPay（3）：`com.ijpay.core.IJPayHttpResponse`、`com.ijpay.xpay.PayUrl`、`com.ijpay.fuiyou.enums.FuiYouApiEnum`

逐项位置见 [`docs/design.md`](docs/design.md) §4.1。`cn.aifei.*` 与 `java.util.function.*` 在公共面为零；不继承第三方类型。

### 7.4 文档索引

| 文档 | 面向 | 内容 |
| --- | --- | --- |
| [`docs/design.md`](docs/design.md) | 设计者 / 实现者 | 公共 API 逐字签名、白名单、包结构与校验、配置模型、依赖、门禁与任务 |
| [`docs/prd.md`](docs/prd.md) | 需求方 / 验收 | P0 需求、14 条 Given/When/Then 验收标准 |
| [`docs/testing.md`](docs/testing.md) | 测试维护者 | 测试策略、用例清单、AC ↔ 用例 ↔ 结果 |
| [`AGENTS.md`](AGENTS.md) | 开发代理 / 贡献者 | 硬性约束、门禁、唯一定义点、验证命令 |
| [`CHANGELOG.md`](CHANGELOG.md) | 发布 | 版本变更 |

---

## 极简设计

- **把「透传」做到底**：交易入参与返回值就是 IJPay / 渠道原生模型，模块不建 `*OrderResult` / `*QueryResult` / `*RefundResult` 值对象，不做结果字段映射、响应归一与金额换算；业务读写的就是 IJPay 文档里的字段，不背第二套命名。
- **最小公共面**：根包 4 类型（`IjpayException` / `IjpayClient` / `IjpayKit` / `IjpayNotifyKit`）、`client` 9 个客户端接口、`spi` 2 类型（`IjpayNotify` / `IjpayNotifyListener`）；接入层 3 类型非承诺；其余实现收进 `internal`。
- **只保留净增量价值**：装配与启动期校验、多商户隔离、凭据轮换与证书序列号、回调验签与 HIO 入站闭环、依赖缺失可读异常、依赖纪律与架构门禁——这些是「直接用 IJPay」没有、而用户明确要求保留的部分。
- **刻意不做**：值对象与映射层、金额换算与交易参数校验、幂等去重 / 状态机 / 落库 / 对账、收银台 UI、Servlet 适配、配置热更新、复制或改写 IJPay 源码、进程级全局配置（唯一登记例外是 `paypal` 通道的 `PayPalApiConfigKit` 登记，且不使用其线程绑定）。
- **可接受的代价**：公共面与 IJPay 3.0.0 强耦合；消费方须自带对应 `optional` 构件；`qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` 的交易参数由调用方按 IJPay 原生要求组装；`wxpay` 为占位。

完整准则见 [`../docs/极简设计准则.md`](../docs/极简设计准则.md)。
