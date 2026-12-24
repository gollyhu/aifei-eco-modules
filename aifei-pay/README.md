# aifei-pay

基于 IJPay 的多支付通道聚合 SDK：以一套 `PayClient` 聚合 IJPay 提供的支付方式，换通道只改配置、不改业务代码。

- 坐标：`io.github.gollyhu:aifei-pay:1.0.0-SNAPSHOT`（`packaging=jar`）
- 包名：`cn.hg.aifei.pay`
- 基线：Java 8（语法与 API 双约束，主 JAR class major = 52）

本模块是**库模块（SDK）**，不是应用工程：没有 `AppConfig` / `Launcher` / `service/` 包 / 路由 / HIO / 表结构 /
`Db+Row` / UI 页面。交易数据落在消费方业务库，不属于本模块交付物。

## 1. 公共 API 一览（V2.0）

| 类型 | 角色 |
| --- | --- |
| `PayClient` | 通道客户端：`createOrder` / `query` / `refund` / `channelName`，每个实例绑定一个通道 |
| `PayKit` | 有状态门面：`defaultClient()` / `use(name)` / `channels()` |
| `PayNotifyKit` | 有状态验签门面：`verify(...)` / `verifyAndParse(...)`；依赖 `PayPlugin` 装配，未装配 / 已停止即失败 |
| `PayException` | 唯一外泄的业务失败类型（`extends RuntimeException`），`code()` 透出错误码 |
| `model.PayOrderResult` | 下单结果（含 `Channel` / `PayloadType`） |
| `model.PayQueryResult` | 查单结果 |
| `model.PayRefundResult` | 退款结果（`outRequestNo()` 为幂等键回显） |
| `model.PayNotifyRequest` | 多渠道回调入参（参数 / header / body） |
| `spi.PayNotify` | 验签通过后的统一回调事件，含交易 / 退款幂等键 |
| `spi.PayNotifyListener` | 回调监听器：只接收验签通过的事件 |
| `aifei.PayHandler` | 可选入站闭环：读报文 → 验签 → 分发 → 按渠道写响应 |

根包精确 4 个公共类型、`model` 精确 4 个值对象、`spi` 精确 2 个类型，由架构门禁强制。

**金额单位是非对称的**：入参统一用 `long ...Fen`（分，必须 > 0）；出参是内核原样透出的元字符串（如 `"0.01"`）。
换算只用 `BigDecimal`，模块内不出现 `double` / `float`。

### 1.1 最小接入

```properties
pay.default-channel = alipay-main
pay.alipay-main.type = alipay3
pay.alipay-main.default-merchant-id = 2021000000000001
pay.alipay-main.env = production
pay.alipay-main.private-key = @file:/etc/pay/alipay-app.pem
pay.alipay-main.verify.0.type = cert
pay.alipay-main.verify.0.value = @file:/etc/pay/alipay-cert.crt
```

```java
PayClient client = PayKit.defaultClient();
PayOrderResult order = client.createOrder(null, "T2026010100001", 1L, "测试商品", "QRCODE",
        null, null, null);

PayNotifyKit.verifyAndParse("alipay-main", null, PayNotifyRequest.of(params));
```

支付宝按版本提供显式类型：`type=alipay3` 使用 `IJPay-AliPay-V3`，`type=alipay2` 使用 `IJPay-AliPay` V2；无版本含义的 `alipay` 不是合法类型。
`qq` / `jdpay` / `unionpay` / `paypal` / `stripe` / `fuiou` / `xpay` 七个渠道均已真实落地（下单 / 查单 / 退款 / 验签），按 `pay.<name>.type` 装配，配置键见 `docs/channels.md` §3.3；对应 IJPay 构件均为 `optional`，消费方按需声明。
`wxpay` 与 `aifei-weixin` 并存、用户二选一，本模块源码零 `cn.aifei.weixin` import；`wxpay` 是当前唯一未落地通道，交易动作会明确抛 `PayException("支付通道适配器未落地：...")`，不会冒充可用能力。

## 2. 支付宝通道接入细节（V2.0 通道化配置见 §1.1）

以下依赖与凭据说明对 `type=alipay3` / `type=alipay2` 的通道仍然有效；交易动作统一为
`createOrder(..., payType, ...)`，`payType` 取 `QRCODE` / `WAP` / `PAGE` 对应扫码 / H5 / PC。

### 2.1 声明依赖

`aifei` 由应用自带（`provided`）；支付宝内核相关构件在本模块是 `optional`，**不会向下游传递**，
消费方必须自己声明。

```xml
<dependencies>
    <!-- 生态统一底座（应用自带） -->
    <dependency>
        <groupId>cn.aifei</groupId>
        <artifactId>aifei</artifactId>
        <version>1.1.2</version>
        <scope>provided</scope>
    </dependency>

    <dependency>
        <groupId>io.github.gollyhu</groupId>
        <artifactId>aifei-pay</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </dependency>

    <!-- 必带：支付宝 V3 内核 -->
    <dependency>
        <groupId>com.github.javen205</groupId>
        <artifactId>IJPay-AliPay-V3</artifactId>
        <version>3.0.0</version>
    </dependency>

    <!-- 必带：开放平台 SDK，版本需与本模块锁定值一致 -->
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

    <!-- 必带：证书解析（sign-mode=cert 时运行期必需） -->
    <dependency>
        <groupId>org.bouncycastle</groupId>
        <artifactId>bcprov-jdk18on</artifactId>
        <version>1.86</version>
    </dependency>

    <!-- 与 SDK 的替换声明对齐，锁定到 Java 8 基线内 -->
    <dependency>
        <groupId>org.dom4j</groupId>
        <artifactId>dom4j</artifactId>
        <version>2.1.5</version>
    </dependency>
</dependencies>
```

要点：

1. **不要**再显式引入 `bcprov-jdk15on`（会与 `bcprov-jdk18on` 同名类冲突）。
2. `dom4j` 必须锁 `2.1.5`（2.2.0 起字节码为 55，超出 Java 8 基线）。
3. 上述三个 exclusion 不要移除；`jackson-databind-nullable` 在该 SDK 版本中被引用 0 次，
   **升级 `alipay-sdk-java-v3` 时必须重新验证**。
4. 缺失内核依赖时，模块会在装配期或调用入口抛 `PayException`，消息含缺失坐标与补齐提示，
   不会让 `NoClassDefFoundError` 冒到业务代码。

### 2.2 装配

模块提供 `aifei.PayPlugin implements cn.aifei.plugin.Plugin`，加入插件链即可：

```java
public class AppConfig implements AifeiConfig {
    @Override
    public void configPlugin(Plugins plugins) {
        Prop prop = new Prop("alipay.properties");   // 或复用应用的配置源
        plugins.add(new PayPlugin(prop));
    }
}
```

装配顺序（`start()`）：解析 `pay.*` → 探测内核依赖 →（证书模式）探测 BouncyCastle → 为每个 appId 预建客户端 →
注册 `@Inject PayClient` 单例 → 写入门面实例。

- 重复 `start()` / `stop()` 无副作用。
- 配置非法时 `start()` 抛 `PayException`，且**不留半装配态**（门面保持未装配）。
- 停止只清门面：容器没有注销 API，**已注入的字段仍持旧实例**属已知边界，请在应用生命周期内避免反复装配。

### 2.3 配置样例（`Properties`）

```properties
# 全局
pay.default-channel = alipay-main
pay.connect-timeout = 5000
pay.read-timeout = 15000
pay.page-http-method = POST
pay.return-url = https://example.com/pay/return
pay.notify-url = https://example.com/pay/notify

# 通道 1：支付宝 V3 证书模式，两组验签凭据（轮换期新旧并存）
pay.alipay-main.type = alipay3
pay.alipay-main.default-merchant-id = 2021000000000001
pay.alipay-main.env = production
pay.alipay-main.sign-mode = cert
pay.alipay-main.private-key = @file:/etc/pay/alipay-app-private.pem
pay.alipay-main.app-cert = @file:/etc/pay/alipay-app-cert.crt
pay.alipay-main.root-cert = @file:/etc/pay/alipay-root.crt
pay.alipay-main.verify.0.type = cert
pay.alipay-main.verify.0.value = @file:/etc/pay/alipay-public-cert-2026.crt
pay.alipay-main.verify.1.type = cert
pay.alipay-main.verify.1.value = @file:/etc/pay/alipay-public-cert-2025.crt

# 通道 2：支付宝 V2 公钥模式，沙箱
pay.alipay-sandbox.type = alipay2
pay.alipay-sandbox.default-merchant-id = 2021000000000002
pay.alipay-sandbox.env = sandbox
pay.alipay-sandbox.sign-mode = key
pay.alipay-sandbox.private-key = @file:/etc/pay/alipay-sandbox-private.pem
pay.alipay-sandbox.verify.0.type = key
pay.alipay-sandbox.verify.0.value = @file:/etc/pay/alipay-sandbox-public.pem
```

凭据取值支持两种形态：以 `@file:` 开头的文件引用（按 UTF-8 读取）与内联 PEM 文本（可含 `-----BEGIN/END-----`）。
**不支持** classpath 引用。已支持：私钥允许裸 Base64。

## 3. 配置键全表

本节只列模块级键。各支付渠道的通道键、适配器状态与配置示例见 [`docs/channels.md`](docs/channels.md)。

### 3.1 全局键

| 键名 | 必填 | 默认值 | 合法值 | 说明 |
| --- | --- | --- | --- | --- |
| `pay.default-app-id` | 否 | 无 | 非空白字符串 | V2.0 中由通道的 `pay.<name>.default-merchant-id` 自动映射，不作为用户配置项读取 |
| `pay.connect-timeout` | 否 | `5000` | 正整数（毫秒） | 连接超时 |
| `pay.read-timeout` | 否 | `15000` | 正整数（毫秒） | 读取超时（支付网关往返较长） |
| `pay.page-http-method` | 否 | `POST` | `GET` / `POST` | `POST` → `payloadType=FORM`；`GET` → `payloadType=URL` |
| `pay.notify-url` | 否 | 无 | 非空白字符串 | 全局默认异步回调地址 |
| `pay.return-url` | 否 | 无 | 非空白字符串 | 全局默认同步回调地址 |

### 3.2 支付宝通道映射后的应用键（`<appId>` 为 `default-merchant-id`，`<n>` 为凭据序号）

用户侧应配置 `pay.<name>.*` 形式的通道键（见 `docs/channels.md`）；下表是运行时映射后的内部配置域，用于排障。

| 键名 | 必填 | 默认值 | 合法值 | 说明 |
| --- | --- | --- | --- | --- |
| `pay.apps.<appId>.env` | **是** | 无 | `sandbox` / `production` | 环境标签；决定默认网关并校验网关一致性 |
| `pay.apps.<appId>.gateway-url` | 否 | 环境对应官方网关 | URL | 显式配置时 scheme 必须为 `https`，host 必须等于环境对应官方网关 host |
| `pay.apps.<appId>.sign-mode` | 否 | `cert` | `cert` / `key` | 签名方式 |
| `pay.apps.<appId>.private-key` | **是** | 无 | PEM 或 `@file:` | 应用私钥（RSA PKCS#8） |
| `pay.apps.<appId>.app-cert` | `cert` 模式必填 | 无 | PEM 或 `@file:` | 应用公钥证书（下单签名用） |
| `pay.apps.<appId>.root-cert` | `cert` 模式必填 | 无 | PEM 或 `@file:` | 支付宝根证书 |
| `pay.apps.<appId>.charset` | 否 | `UTF-8` | `UTF-8` | 内核仅支持 UTF-8，其它值启动失败 |
| `pay.apps.<appId>.sign-type` | 否 | `RSA2` | `RSA2` | 内核仅支持 RSA2，其它值启动失败 |
| `pay.apps.<appId>.verify.<n>.type` | **是**（至少 `n=0`） | 无 | `cert` / `key` | 验签凭据类型 |
| `pay.apps.<appId>.verify.<n>.value` | **是** | 无 | PEM 或 `@file:` | `cert` → 支付宝公钥证书；`key` → 支付宝公钥 |
| `pay.apps.<appId>.verify.<n>.cert-sn` | 否 | 自动计算 | 32 位小写 hex | 显式配置时必须与证书实际序列号一致 |

启动期校验（违反即 `PayException`，消息含键名，凭据类值一律显示为 `***（长度 n）`）：
至少一个应用；`env` 必填且合法；`gateway-url` 的 scheme 与 host 必须与环境一致；`cert` 模式下 `app-cert` /
`root-cert` 必填；`verify.<n>` 序号必须从 0 起连续；`type` 与 `value` 必须成对；`cert-sn` 必须与证书一致；
凭据文件必须可读且非空。

## 4. 交易动作（三类下单 + 查单 + 退款）

```java
@Inject
private PayClient pay;

// 1) 扫码预下单：载荷类型恒为 QRCODE
PayOrderResult qr = pay.createOrder(null, "ORDER-20260101-0001", 1L, "会员年费",
        "QRCODE", null, null, null);
qr.payloadType();   // PayOrderResult.PayloadType.QRCODE
qr.payload();       // 二维码内容串，交给二维码渲染

// 2) H5 支付：载荷类型由 pay.page-http-method 决定（默认 POST → FORM）
PayOrderResult wap = pay.createOrder(null, "ORDER-20260101-0002", 9900L, "会员年费",
        "WAP", "https://example.com/pay/return", null, null);
wap.payloadType();  // FORM（自提交表单 HTML）或 URL（跳转地址）

// 3) PC 支付：与 H5 同构，渠道不同
PayOrderResult page = pay.createOrder(null, "ORDER-20260101-0003", 19900L, "企业版年费",
        "PAGE", "https://example.com/pay/return", null, null);

// 4) 查单：不存在交易会抛 PayException 且 code() = ACQ.TRADE_NOT_EXIST
try {
    PayQueryResult query = pay.query(null, "ORDER-20260101-0001");
    query.tradeStatus();    // 如 TRADE_SUCCESS
    query.totalAmount();    // 元字符串，如 "0.01"
} catch (PayException e) {
    if ("ACQ.TRADE_NOT_EXIST".equals(e.code())) {
        // 业务口径唯一：交易不存在
    }
}

// 5) 退款：outRequestNo 是幂等键，原样透传给支付宝
PayRefundResult refund = pay.refund(null, "ORDER-20260101-0001", "REFUND-0001", 1L, "用户取消");
refund.outRequestNo();  // 回显 "REFUND-0001"
```

静态上下文（工具类、脚本）用门面取同一实例：

```java
PayClient pay = PayKit.defaultClient();   // 与 @Inject 注入的是同一个对象
```

多商户 / 多通道：`merchantId` 是每个交易方法的**第一参数**，传 `null` / 空白回退该通道的
`pay.<name>.default-merchant-id`；通道未配置抛 `PayException`。通道实例由 `PayKit.use(name)` 取用、
互不串扰；模块不使用线程绑定，也不使用静态多应用注册表。

## 5. 回调验签

异步通知（POST 表单）与同步跳转（GET query string）走同一条解析与验签路径：

```java
// 异步通知：Spring MVC 风格拿 form body 字符串，或自行构造成 Map
public String handleNotify(String appId, String formBody) {
    PayNotify notify = PayNotifyKit.verifyAndParseForm(appId, formBody);  // 失败抛 PayException
    String outTradeNo = notify.outTradeNo();      // 交易幂等键
    String tradeStatus = notify.tradeStatus();    // 如 TRADE_SUCCESS
    String totalAmount = notify.totalAmount();    // 元字符串
    boolean refundNotify = notify.type() == PayNotify.Type.REFUND;
    return "success";                             // 业务处理成功后回 "success"
}

// 需要布尔语义时
boolean ok = PayNotifyKit.verify(appId, paramsMap);

// 同步跳转：把 query string 原样传入
PayNotify sync = PayNotifyKit.verifyAndParseForm(appId, request.getQueryString());
```

契约要点：

1. **不改入参、无缓存**：不改入参 `Map`（内部先做防御性拷贝）、不写缓存；已装配前提下同一入参重复调用结果一致。
2. 验签失败：`verify` 返回 `false`；`verifyAndParse` 抛 `PayException`（消息含 `verify failed` 语义与 appId，
   **不含报文内容与凭据**）。
3. 缺失 `sign` 视为失败；`sign_type` 仅支持 `RSA2`，其它值一律失败（不静默放过）。
4. 凭据轮换：同一 appId 下可配置多组 `verify.<n>`，**任一**通过即通过；证书模式且报文带 `alipay_cert_sn` 时优先
   选取序列号相等者，无匹配即失败。
5. **模块不做去重、不做状态机**：业务必须自行按 `outTradeNo` / `outRequestNo` + `tradeStatus` 做前置校验。

## 6. 证书模式说明

- 证书模式下单需要应用私钥、应用公钥证书、支付宝根证书；三者都以**内容**注入 SDK，无需落盘。
- 证书解析强依赖 BouncyCastle：`sign-mode=cert` 或验签凭据 `type=cert` 时，装配期即探测 `bcprov-jdk18on`，
  缺失会抛可读的 `PayException`（而不是 `NoClassDefFoundError`）。
- 证书序列号由模块用证书**内容**计算（`AntCertificationUtil.getCertSN(content)`）；`verify.<n>.cert-sn`
  若显式配置，必须与计算值一致，否则启动失败（防止配错证书）。
- 证书轮换：把新证书配置成 `verify.0`、旧证书保留为 `verify.1`，两者并存期间都能验签；确认无旧报文后再删除旧项。

## 7. 已知边界与限制

| 限制 | 说明 |
| --- | --- |
| **不做幂等** | 模块只透出 `out_trade_no` / `out_request_no`，**业务必须自行按幂等键去重**；模块不记录已处理通知 |
| **不做状态机** | 交易状态流转由业务维护，模块只透出 `tradeStatus` |
| **不做补单 / 轮询 / 送达补偿** | 主动查询与重试由业务调度系统负责 |
| **不做订单落库与对账** | 模块零 DB 依赖 |
| **`sign_type` 仅 RSA2** | 内核限制；`RSA`（SHA1）会被内核拒绝 |
| **`charset` 仅 UTF-8** | 内核限制；值为空的字段不参与签名串 |
| **证书模式缺 BouncyCastle 即失败** | 装配期探测并给可读异常 |
| **凭据与环境无法机械绑定** | 模块只能校验 `gateway-url` 的 host 与 `env` 一致；「这把私钥属于沙箱还是生产」需靠配置评审与凭据来源管理兜底 |
| **`stop()` 后已注入字段仍持旧实例** | 框架无注销 API；`PayKit.defaultClient()` 会立即失败，但已注入的字段不会自动置空 |
| **不做收银台页面 / Servlet 适配** | 模块只产出支付参数与跳转载荷，回调报文以 `String` / `Map` 入参 |
| **微信支付不实现** | `wxpay` 仅登记类型，交易会报「适配器未落地」；微信支付能力见 `aifei-weixin`，两者并存、用户二选一。其它七渠道已落地 |
| **同步跳转报文也可能为空** | 用户中途放弃支付时不会带回参数，业务需容错 |

异常分类边界：调用方参数写错（空白单号、`amountFen <= 0`、超长）抛 `IllegalArgumentException`；
配置非法 / 未装配 / 依赖缺失 / 内核失败 / 验签失败抛 `PayException`，`cause` 保留但不进入消息文本。

## 8. 依赖来源与许可声明

本模块以 Maven 构件方式依赖第三方内核，**不复制、不 fork、不改写**其源码，并保留其署名与许可：

| 构件 | 版本 | 许可 | 版权 |
| --- | --- | --- | --- |
| `com.github.javen205:IJPay-AliPay-V3` | `3.0.0` | Apache License 2.0 | Copyright (c) 2017 IJPay Authors |
| `com.alipay.sdk:alipay-sdk-java-v3` | `3.1.89.ALL` | Apache License 2.0 | Ant Open (alipay.com) |
| `org.bouncycastle:bcprov-jdk18on` | `1.86` | Bouncy Castle Licence（MIT 式） | The Legion of the Bouncy Castle |
| `org.dom4j:dom4j` | `2.1.5` | BSD 式 | MetaStuff / dom4j 贡献者 |

上游项目地址：`gitee.com/javen205/IJPay`。本模块自身的许可为 Apache License 2.0（见仓库根 `LICENSE`）。

## 9. 构建与验证

```bash
cd aifei-pay
mvn clean verify                                  # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest          # 架构门禁（10 例）
mvn test -Dtest=PayDepsBytecodeTest               # 依赖字节码断言
javap -verbose target/classes/cn/hg/aifei/pay/PayClient.class | grep major   # 断言 52
```

门禁依赖模块根的相对路径 `src/main/java`，因此**必须在 `aifei-pay/` 目录内执行**。

设计与实现契约详见 [`docs/design.md`](docs/design.md)；开发约束详见 [`AGENTS.md`](AGENTS.md)。

## 极简设计

- **根包四个类型**：`PayClient` / `PayKit` / `PayNotifyKit` / `PayException`；`model` 4 个值对象、`spi` 2 个回调类型、`aifei.PayHandler` 可选入站闭环；不暴露 IJPay / 支付宝 SDK 类型。
- **四个交易动作**：`createOrder` / `query` / `refund` / `channelName`；金额统一用「分」（`long`）直接传，不引入 Money 包装类型。
- **换通道只改配置**：每个 `PayClient` 绑定一个通道，多应用 / 多通道由 `merchantId` 首参隔离；业务代码不变。
- **只做交易与验签**：不做幂等、状态机、存储与对账，交易数据留在业务库；回调验签通过后交 `PayNotifyListener`。
- **依赖 optional、错误直白**：支付内核依赖由消费方显式引入；失败统一 `PayException`，启动期配置错误直接暴露，不给假成功。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
