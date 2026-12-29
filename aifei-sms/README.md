# aifei-sms

短信通道统一门面：一套接口聚合多厂商短信的**模板化发送**与**回执接收**，换厂商只改 `sms.*` 配置、业务代码零改动。

坐标：`io.github.gollyhu:aifei-sms:1.0.0-SNAPSHOT`（`packaging=jar`，Java 8，class major 52）。库模块（可被应用依赖），不是业务应用工程。

## 一、定位与场景

**解决什么问题**：业务各自裸用厂商短信 SDK，模板 ID、签名、变量拼装、回执验签各写各的，换一家厂商就要改发送代码、重写回调处理。本模块收口为统一门面，并把厂商差异留在 `sms.*` 配置里。

**适合**：验证码 / 通知 / 营销等**同步出站发送**；一个应用内有多个短信通道（如国内通道 + 备用通道）按名切换；需要统一接收厂商状态报告回执并做验签。

**不适合**：异步发送与批量群发（只同步，异步请自行包装）；模板 CRUD 与审核、内容审核、频率限制、负载均衡 / 故障切换；发送记录落库与回执幂等去重（模块只透传，落库与去重由业务承担）。

## 二、快速开始

### 1. 加依赖

```xml
<!-- 门面：本模块 -->
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-sms</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 生态底座：provided，消费方应用必须自带（插件接口 / 配置源 / 注入工具） -->
<dependency>
    <groupId>cn.aifei</groupId>
    <artifactId>aifei</artifactId>
    <version>1.1.2</version>
</dependency>

<!-- 短信内核：optional，消费方必须显式引入，否则启动即失败 -->
<dependency>
    <groupId>org.dromara.sms4j</groupId>
    <artifactId>sms4j-core</artifactId>
    <version>3.3.6</version>
</dependency>
```

> 不引任何 starter（也不引 solon 插件），不声明任何日志绑定实现。

### 2. 最少配置（`app-config.txt`）

```properties
sms.aliyun.type=alibaba
sms.aliyun.access-key=你的AccessKeyId
sms.aliyun.secret-key=你的AccessKeySecret
sms.aliyun.signature=你的短信签名
```

单通道无需 `sms.default-channel`。凭据一律走配置中心 / 环境变量，不要硬编码。`region-id`（默认 `cn-hangzhou`）、`endpoint` 可缺省。

### 3. 装配

```java
import cn.aifei.config.AifeiConfig;
import cn.aifei.config.Plugins;
import cn.aifei.config.Routes;
import cn.aifei.config.Settings;
import cn.aifei.util.PropKit;
import cn.hg.aifei.sms.aifei.SmsPlugin;

public class AppConfig implements AifeiConfig<In, Out> {

    @Override
    public void config(Settings<In, Out> settings) {
        PropKit.use("app-config.txt");
        // 其它装配...
    }

    @Override
    public void config(Routes routes) {
        // 本模块无入站路由
    }

    @Override
    public void config(Plugins plugins) {
        plugins.add(new SmsPlugin(PropKit.getProp()));   // 构造期只持配置引用，校验与装配在 start()
    }
}
```

### 4. 发一条验证码

```java
import cn.hg.aifei.sms.SmsResult;
import cn.hg.aifei.sms.SmsKit;
import java.util.LinkedHashMap;
import java.util.Map;

Map<String, String> variables = new LinkedHashMap<String, String>();
variables.put("code", "123456");

SmsResult result = SmsKit.use().send("13800138000", "SMS_123456789", variables);
System.out.println(result.requestId());   // 厂商流水号
```

发送成功返回 `SmsResult`（通道标识 / 厂商流水号 / 厂商描述）；**任何失败都抛 `SmsException`**，消息可读且不含第三方类名。

```mermaid
flowchart LR
    A["业务代码<br/>SmsKit.use() / @Inject SmsClient"] --> B["SmsClient<br/>（通道客户端）"]
    B --> C["sms4j-core<br/>SmsFactory / SmsBlend"]
    C --> D["厂商短信接口"]
    D --> E["SmsResult<br/>channelName / requestId / message"]
```

## 三、常用用法

### 取用客户端

| 方式 | 取到的实例 | 说明 |
| --- | --- | --- |
| `@Inject SmsClient` | 默认通道 | 每次调用现取当前默认通道，配置变更重装配后自动跟随 |
| `SmsKit.use()` | 默认通道 | 单通道即唯一通道，多通道由 `sms.default-channel` 指定 |
| `SmsKit.use("backup")` | 命名通道 | 通道名即 `sms.<name>.*` 的 `<name>` |
| `SmsKit.channels()` | 已装配通道名集合 | 不可变 `Set`（顺序不保证） |

`SmsKit` 是**有状态门面**：须先 `SmsPlugin.start()`；未装配或 `stop()` 后调用一律抛 `SmsException`（插件未启动或已停止）。

### 模板化发送

```java
SmsResult result = SmsKit.use().send("13800138000", "SMS_123456789", variables);
```

- `variables` 为 `Map<String, String>`，可为 `null` 或空 `Map`（视为无变量）。
- 手机号与模板 ID 为空白时立即抛 `SmsException`，不会发往厂商。
- 调用线程阻塞至厂商返回；**失败不重试**（要重试请在业务侧显式包装）。

### 多通道

```properties
sms.aliyun.type=alibaba
sms.aliyun.access-key=你的AccessKeyId
sms.aliyun.secret-key=你的AccessKeySecret
sms.aliyun.signature=营销签名

sms.backup.type=alibaba
sms.backup.access-key=你的备用AccessKeyId
sms.backup.secret-key=你的备用AccessKeySecret
sms.backup.signature=备用签名

sms.default-channel=aliyun
```

### 装配状态与重装配

`start()` / `stop()` 均**幂等**；配置非法或内核缺失时 `start()` 立即失败，已装配好的通道照常可用，不产生半装配。

```java
SmsPlugin plugin = new SmsPlugin(prop);
plugin.start();      // 失败即抛 SmsException
plugin.stop();       // 之后所有门面调用与已注入客户端都抛「插件未启动或已停止」
plugin.start();      // 可再次装配；改过的配置即时生效，注入的 SmsClient 自动跟随新默认通道
```

### 接收回执

```java
import cn.hg.aifei.sms.aifei.SmsHandler;
import cn.hg.aifei.sms.spi.SmsReceiptListener;
import java.util.ArrayList;
import java.util.List;

List<SmsReceiptListener> listeners = new ArrayList<SmsReceiptListener>();
listeners.add(new SmsDeliveryRecorder());

// 回执 Handler 必须注册在渲染首页的 Handler 之前
settings.setServer(new UndertowServer(), new IoDispatcher());
settings.addHandler(new SmsHandler<In, Out>(smsIo, listeners));
settings.addHandler(new IoHandler("view"));
```

回调地址 `/sms/callback/{channel}`；响应：验签通过 `200 {"Status":"SUCCESS"}`、验签失败 `403 {"Status":"FAIL"}`、未知通道 `404 {"Status":"FAIL"}`、解析或监听器异常 `500 {"Status":"FAIL"}`（让厂商重投）。`smsIo` 是传输桥接实现（见「高级使用」）。

## 四、深入使用

### 登录验证码

**业务问题**：用户点击「获取验证码」，业务只想传手机号、模板与验证码变量，不关心走哪家厂商。

发送端：

```java
public class LoginCodeService {

    public void sendCode(String phone) {
        String code = randomCode();
        Map<String, String> variables = new LinkedHashMap<String, String>();
        variables.put("code", code);
        SmsKit.use().send(phone, "SMS_LOGIN_CODE", variables);   // 默认通道
        storeCode(phone, code);                                  // 业务侧保存验证码与有效期
    }
}
```

换厂商时这段代码一行不改，只改 `sms.<name>.type` 与该厂商的配置项（当前白名单为 `alibaba`）。

### 营销通知走独立通道

**业务问题**：营销短信要用另一个签名与配额，不能和验证码挤在同一条通道上。

`app-config.txt` 增加 `sms.marketing.*` 通道（写法见上「多通道」），发送端按名取用：

```java
public class CampaignNotifier {

    public void notifyStockArrival(String phone, String itemName) {
        Map<String, String> variables = new LinkedHashMap<String, String>();
        variables.put("item", itemName);
        SmsKit.use("marketing").send(phone, "SMS_STOCK_ARRIVAL", variables);
    }
}
```

### 送达结果回执入账

**业务问题**：厂商把送达状态推回来，业务要更新自身发送记录；同一状态报告可能被重复推送。

消费端（监听器由业务实现，落库与幂等由业务承担）：

```java
public class SmsDeliveryRecorder implements SmsReceiptListener {

    private final DeliveryRepository repository;

    public SmsDeliveryRecorder(DeliveryRepository repository) {
        this.repository = repository;
    }

    @Override
    public void onReceipt(SmsReceipt receipt) {
        if (repository.alreadyHandled(receipt.channelName(), receipt.requestId())) {
            return;                                  // 业务侧按流水号去重
        }
        repository.markDelivered(receipt.channelName(), receipt.requestId(),
                receipt.phoneNumber(), receipt.status(), receipt.reportTime());
    }
}
```

- 回执在回调线程内**同步**交付，耗时动作请自行转异步；监听器抛异常时本次应答 500，厂商可能重投。
- 状态码取自厂商（如阿里云 `ResultCode`），时间戳缺失时用接收时刻。
- 回调地址按通道区分：`/sms/callback/marketing` 对应 `sms.marketing.*`。

## 五、高级使用

### `@Inject SmsClient` 取默认通道

```java
public class OrderNoticePublisher {

    @Inject
    private SmsClient smsClient;      // 默认通道；字段注入后长期可用

    public void notifyPaid(String phone, String orderNo) {
        Map<String, String> variables = new LinkedHashMap<String, String>();
        variables.put("orderNo", orderNo);
        smsClient.send(phone, "SMS_ORDER_PAID", variables);
    }
}
```

注入的是**稳定代理**：停止 → 改配置 → 重新装配后，同一字段自动指向新装配的默认通道客户端；停止期间调用同样抛 `SmsException`，不会出现「拿着旧实例仍发送成功」。

### 自定义传输桥接 `SmsIo`

框架 `Output` 为空接口、不提供写响应能力，故回执读写经 `SmsIo<I>` 由应用实现（泛型无上界，零第三方 / 零框架类型）：

```java
public final class UndertowSmsIo implements SmsIo<In> {

    @Override
    public Map<String, String> params(In in) {
        // 合并 query 参数与表单 / JSON 报文体，键为参数名
    }

    @Override
    public String body(In in) {
        // 读取原始报文体，供 params 解析使用
    }

    @Override
    public void reply(In in, int status, String json) {
        // 写回状态码与 JSON 响应体，结束本次交换
    }
}
```

### 追加新厂商

首期白名单仅 `alibaba`。追加一家厂商要改：厂商映射（类型 → 配置类与配置键表）、通道配置键白名单与必填项规则、对应的回执字段映射与验签实现；业务发送代码不变。

## 六、注意事项与技术难点

- **启动期就失败**：内核缺失、配置缺项、类型未知、`sms.<name>.*` 出现未知键、默认通道非法都在 `SmsPlugin.start()` 抛 `SmsException`，消息含完整键名与原值，不会等到首次发送才暴露。
- **未知键不静默忽略**：只要以 `sms.` 开头且不是 `sms.default-channel`，就按通道配置键校验；拼错键名（如 `template-id`、`max-retries`）启动即失败。
- **Handler 注册顺序**：`SmsHandler` 必须注册在渲染首页的 Handler 之前，否则回执请求会被渲染成首页。
- **验签密钥与厂商侧一致**：回执验签密钥复用该通道的 `secret-key`（阿里云 `AccessKeySecret`），回调规范串为剔除 `signature` 后按键排序拼 `key+value`，HMAC-SHA1 后 Base64、常量时间比较。
- **同步且不重试**：`send` 阻塞至厂商返回，失败即抛异常；要异步、要重试请在业务侧包装。
- **不做落库与去重**：回执重复投递由业务按 `requestId`（厂商流水号）处理。
- **零日志绑定**：模块不打印日志，观测与告警由业务自行在调用处或监听器内完成。
- **凭据安全**：`access-key` / `secret-key` 走配置中心或环境变量，禁止硬编码与提交进仓库。

## 七、参考

### 配置键总表（7 键）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `sms.default-channel` | 多通道必填 | — | 默认通道标识；单通道可缺省（取唯一通道） |
| `sms.<name>.type` | 是 | — | 厂商类型，首期白名单仅 `alibaba` |
| `sms.<name>.access-key` | 阿里云必填 | — | AccessKeyId |
| `sms.<name>.secret-key` | 阿里云必填 | — | AccessKeySecret；同时用作回执验签密钥 |
| `sms.<name>.signature` | 阿里云必填 | — | 短信签名 |
| `sms.<name>.region-id` | 否 | `cn-hangzhou` | 阿里云地域 |
| `sms.<name>.endpoint` | 否 | sms4j 默认 | 厂商请求地址 |

规则要点：

- **通道声明**：任一 `sms.<name>.<option>` 键即声明一个通道，`<name>` 不得为空白、不得含 `.`。
- **键形状**：必须是 `sms.<name>.<option>` 三段式，形如 `sms.a.b.type` 的键启动即失败。
- **未知即失败**：每通道只允许上表 6 项通道键，其余一律失败，消息含完整键名与原值。

### 异常对照表（11 条，消息逐字稳定）

| # | 场景 | 消息 |
| --- | --- | --- |
| 1 | 装配入口配置源为 `null` | `sms: prop can not be null` |
| 2 | 配置必填项缺失或为空白 | `sms: config {fullKey} is required but was: {rawValue}` |
| 3 | 配置项非法（键形状 / 未知配置项 / 通道类型 / 默认通道） | `sms: config {fullKey} is invalid but was: {rawValue}, reason: {reason}` |
| 4 | `send` 手机号为 `null` 或空白 | `sms: phoneNumber must not be blank` |
| 5 | `send` 模板 ID 为 `null` 或空白 | `sms: templateId must not be blank` |
| 6 | 插件未启动或已停止 | `sms: plugin not started or stopped, call SmsPlugin.start() first` |
| 7 | 通道不存在 | `sms: channel not found: {name}` |
| 8 | 短信内核缺失 | `sms: org.dromara.sms4j:sms4j-core:3.3.6 is required, add it to your dependencies` |
| 9 | 厂商返回错误应答 | `sms: supplier error on channel {name}, code: {code}, message: {msg}` |
| 10 | 发送底层网络异常（保留 cause） | `sms: network error on channel {name}, cause: {causeMsg}` |
| 11 | 回执报文解析失败（保留 cause） | `sms: receipt parse failed on channel {name}, cause: {causeMsg}` |

- `{rawValue}` / `{name}` / `{code}` / `{msg}` 为空白或 `null` 时显示 `<empty>`。
- 第 3 条的 `reason` 取值：`expected sms.<name>.<option>` / `unknown option` / `unknown channel type` / `unknown channel` / `required when multiple channels are declared`。
- 所有失败都抛 `SmsException`（非受检），不返回半截结果、不吞 cause、消息不含第三方类名。

### 常见问题

**`sms4j-core` 是 `optional` 是什么意思？** 模块不向下游传递它，消费方必须自己声明依赖；不声明时门面类仍可加载，但 `SmsPlugin.start()` 立即抛第 8 条异常，不会延迟到首次发送，也不会裸抛 `NoClassDefFoundError`。

**为什么 `SmsKit` 没有 `send` 静态方法？** 发送要指明通道：默认通道写 `SmsKit.use().send(...)`，命名通道写 `SmsKit.use(name).send(...)`，一眼能看出走哪条通道。

**为什么回执没有 `rawBody`？** 回调报文由 `SmsIo` 的实现读取（`params` / `body`），业务需要原始报文时在自家 `SmsIo` 或监听器外自行留存，公共契约只给解析后的字段。

**改配置要重装配。** 配置在 `start()` 读取；`stop()` → 改 `Prop` → `start()` 后新配置生效，无需重启应用。

### 文档索引

- 需求与验收：[docs/prd.md](docs/prd.md)
- 设计事实来源（公共签名 / 配置 / 行为契约 / 门禁 / 依赖）：[docs/design.md](docs/design.md)
- 测试策略与用例清单：[docs/testing.md](docs/testing.md)
- 开发约束：[AGENTS.md](AGENTS.md)
- 零外网演示工程：[aifei-sms-demo](../aifei-sms-demo/README.md)（端口 18180）

```bash
cd aifei-sms
mvn clean verify                                  # 48 例，0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest          # 仅架构门禁 12 例
mvn test -Dtest=PublicApiContractTest             # 仅公共面契约 3 例
mvn dependency:tree                               # 仅 aifei(provided) / sms4j-core(optional 及传递) / junit(test)
```

依赖范围：

| 依赖 | 范围 | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 消费方自带；仅接入层引用（`Plugin` / `Prop` / `AopKit` / `Handler`） |
| `org.dromara.sms4j:sms4j-core:3.3.6` | **`optional`** | 唯一实现内核，不向下游传递 |
| `junit:junit:4.13.2` | `test` | 单元测试 + 架构门禁 |

## 极简设计

- **公共面 4 + 3**：根包 `SmsClient` / `SmsKit` / `SmsResult` / `SmsException`，`spi` 包 `SmsReceiptListener` / `SmsReceipt` / `SmsIo`；公共签名零第三方、零框架类型，sms4j 类型只在内部适配层。
- **一个发送动作**：`SmsKit.use([name]).send(手机号, 模板, 变量)`，同步阻塞至厂商返回；不做异步 API、线程池、队列、批量与内容直发。
- **配置 7 键收敛**：通道由 `sms.<name>.*` 自动发现，未知键启动即失败；回执验签复用 `secret-key`，不再另设验签密钥键。
- **不为「完整性」加概念**：`SmsResult` 不带 `success`（失败即异常），`SmsReceipt` 不带原始报文，默认通道取用统一为 `use()`。
- **不做存储、不做去重、不绑日志**：不落库、不做回执幂等、不声明日志绑定实现；内核 `optional`，缺失时启动即失败且错误可读。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
