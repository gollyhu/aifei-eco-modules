# aifei-email

出站邮件统一门面：一套接口发送纯文本 / HTML / 多收件人 / 抄送密送 / 附件字节邮件，底层直接使用 **JavaMail（`com.sun.mail:javax.mail` 1.6.2）**，多 SMTP 通道按名切换，**换 SMTP 服务器只改 `email.*` 配置、业务代码零改动**。

坐标：`io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT`（`packaging=jar`，Java 8，class major 52）。库模块（可被应用依赖），不是业务应用工程。

## 一、定位与场景

**解决什么问题**：业务各自裸用 JavaMail / Spring Mail / 厂商 SDK 发邮件，SMTP 配置、附件拼装、多账号切换各写各的，换一次 SMTP 就要改发送代码。本模块把这层收口为极简门面，支持多 SMTP 通道按名取用。

**适合**：订单 / 告警 / 验证码等**同步出站发送**；一个应用内有多个发件账号（如通知邮箱 + 营销邮箱）需要按通道切换；希望在无文件系统的环境（容器 / 云函数）里以字节数组发附件。

**不适合**：IMAP / POP3 收信、退信与打开点击追踪（只做出站）；异步发送与批量群发优化（只同步，异步请自行包装）；HTML 模板机制与模板引擎（HTML 由业务渲染成字符串后传入）；多 SMTP 负载均衡 / 故障切换。

## 二、快速开始

### 1. 加依赖

```xml
<!-- 门面：本模块 -->
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-email</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 生态底座：provided，消费方应用必须自带（插件接口 / 配置源 / 注入工具） -->
<dependency>
    <groupId>cn.aifei</groupId>
    <artifactId>aifei</artifactId>
    <version>1.1.2</version>
</dependency>

<!-- 邮件内核：optional，消费方必须显式引入，否则启动即失败 -->
<dependency>
    <groupId>com.sun.mail</groupId>
    <artifactId>javax.mail</artifactId>
    <version>1.6.2</version>
</dependency>
```

> 本模块不引任何 starter（也不引 solon 插件），不声明任何日志绑定实现。

### 2. 最少配置（`app-config.txt`）

```properties
# 通道 notice：任一项 email.<name>.<option> 键即声明该通道（name 支持字母 / 数字 / _ / -）
email.notice.host=smtp.qq.com
email.notice.from=notice@example.com
email.notice.username=notice@example.com
email.notice.password=你的授权码
email.notice.nick-name=订单中心
```

`port`（默认 `465`）、`tls`（默认 `ssl`）可缺省；单通道无需 `email.default-channel`。凭据一律走配置中心 / 环境变量，不要硬编码。

需要多个发件账号时再配一段 `email.<name>.*`，并用 `email.default-channel` 指定默认通道：

```properties
email.marketing.host=smtp.exmail.qq.com
email.marketing.port=587
email.marketing.tls=starttls
email.marketing.from=market@example.com
email.marketing.username=market@example.com
email.marketing.password=你的授权码
email.marketing.nick-name=品牌活动

email.default-channel=notice
```

### 3. 装配

```java
import cn.aifei.config.AifeiConfig;
import cn.aifei.config.Plugins;
import cn.aifei.config.Routes;
import cn.aifei.config.Settings;
import cn.aifei.util.PropKit;
import cn.hg.aifei.email.aifei.EmailPlugin;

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
        plugins.add(new EmailPlugin(PropKit.getProp()));   // 构造期只持配置引用，校验与装配在 start()
    }
}
```

### 4. 发一封邮件

```java
import cn.hg.aifei.email.EmailKit;
import cn.hg.aifei.email.EmailMessage;

EmailMessage message = EmailMessage.builder()
        .to("buyer@example.com")
        .subject("您的订单已发货")
        .body("包裹已交付承运商，预计 2 日内送达。")
        .build();

EmailKit.send(message);   // 默认通道；等价于 EmailKit.use().send(message)
```

发送成功无返回值（`send` 为 `void`）；**任何失败都抛 `EmailException`**，消息可读且不含第三方类名。

```mermaid
flowchart LR
    A["业务代码<br/>EmailKit.send / @Inject EmailClient"] --> B["EmailClient<br/>（通道客户端）"]
    B --> C["MimeMessage 组装<br/>正文（纯文本 / HTML）+ 附件字节内存直传"]
    C --> D["com.sun.mail:javax.mail<br/>Session / Transport.send()"]
    D --> E["SMTP 服务器"]
```

## 三、常用用法

### 取用客户端

| 方式 | 取到的实例 | 说明 |
| --- | --- | --- |
| `@Inject EmailClient` | 默认通道 | 注入的是动态委托代理，每次调用现取当前默认通道；字段注入后长期可用 |
| `EmailKit.use()` | 默认通道 | 单通道即唯一通道，多通道由 `email.default-channel` 指定 |
| `EmailKit.use("marketing")` | 命名通道 | 通道名即 `email.<name>.*` 的 `<name>` |
| `EmailKit.channels()` | 已装配通道名集合 | 不可变 `Set`（顺序不保证） |

`EmailKit` 是**有状态门面**：须先 `EmailPlugin.start()`；未装配或 `stop()` 后调用一律抛 `EmailException`（插件未启动或已停止）。

### 纯文本 / 多收件人 / 抄送密送

```java
EmailMessage message = EmailMessage.builder()
        .to("ops@example.com", "leader@example.com")   // 至少一个，可变参数
        .cc("qa@example.com")
        .bcc("archive@example.com")
        .subject("每日巡检报告")
        .body("全部服务正常。")
        .build();

EmailKit.use().send(message);
```

### HTML 内容

```java
EmailMessage message = EmailMessage.builder()
        .to("buyer@example.com")
        .subject("账单")
        .html("<h3>本期账单</h3><p>应付 199.00 元</p>")   // 已渲染好的完整 HTML
        .build();
```

- 只给 `html`：邮件正文为 `text/html`。
- `body` 与 `html` 同时给：组装为 `multipart/alternative`，**`text/plain` 在前、`text/html` 在后**，由收件端选显示。
- 两者都不给：按空纯文本正文发送（主题与收件人仍必填）。

### 附件（字节数组）

```java
EmailMessage message = EmailMessage.builder()
        .to("buyer@example.com")
        .subject("发票")
        .body("发票见附件。")
        .attachment("invoice.pdf", pdfBytes)      // 显示名 + 字节；空白名 / null / 空数组会被忽略
        .build();
```

附件字节经内存数据源直接写入 MIME，**不落盘、无需清理**；显示名按 RFC 2047 编码，非 ASCII 名可被客户端还原。

### 多通道切换

```java
public class EmailDispatcher {

    @Inject
    private EmailClient defaultClient;        // 默认通道（notice）

    public void notifyOps(String to, String text) {
        defaultClient.send(EmailMessage.builder()
                .to(to).subject("系统告警").body(text).build());
    }

    public void sendCampaign(String to, String html) {
        EmailKit.use("marketing").send(EmailMessage.builder()
                .to(to).subject("本周上新").html(html).build());
    }
}
```

改通知邮箱只改 `email.notice.*`，改营销邮箱只改 `email.marketing.*`，上面两处业务代码一行不改。

### 装配状态与重装配

`start()` / `stop()` 均**幂等**；配置非法或内核缺失时 `start()` 立即失败，先清空注册表再抛异常，不留半装配。

```java
EmailPlugin plugin = new EmailPlugin(prop);
plugin.start();      // 失败即抛 EmailException，注册表已清空
plugin.stop();       // 之后所有门面调用与已注入客户端都抛「插件未启动或已停止」
plugin.start();      // 可再次装配；改过的配置即时生效，注入的 EmailClient 自动跟随新默认通道
```

## 四、配置参考

### 配置键总表（`email.*`）

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `email.<name>.host` | 是 | — | SMTP 服务器主机 |
| `email.<name>.from` | 是 | — | 发件地址（裸地址，显示名走 `nick-name`） |
| `email.<name>.port` | 否 | `465` | SMTP 端口，整数 1–65535 |
| `email.<name>.tls` | 否 | `ssl` | `ssl` 隐式 TLS / `starttls` 明文连接后强制升级 / `none` 不加密 |
| `email.<name>.username` | 否 | — | 认证用户名；空白视为不启用认证 |
| `email.<name>.password` | 条件 | — | 认证密码 / 授权码；填了 `username` 就必填 |
| `email.<name>.nick-name` | 否 | — | 发件人显示名（UTF-8） |
| `email.default-channel` | 多通道必填 | — | 默认通道标识；单通道可缺省 |

### 规则要点

- **通道声明**：任一 `email.<name>.<option>` 键即声明一个通道，`<name>` 须匹配 `[A-Za-z0-9_-]+`。
- **未知即失败**：选项只允许上表 7 项，拼错键名（如 `smtp-server`）或键形状非法在 `start()` 即抛异常，消息含完整键名与原值。
- **默认通道**：单通道自动成为默认；多通道必须写 `email.default-channel`，且取值必须是已声明通道名。
- **TLS 与校验**：`ssl` 开 `mail.smtp.ssl.enable`；`starttls` 开 `mail.smtp.starttls.enable` + `required`；两者都显式开 `mail.smtp.ssl.checkserveridentity`（`none` 用于本地 / 内网明文中继）。证书校验由 JDK 与 JavaMail 负责，本模块不做例外放行。
- **认证**：填了 `username` 即开 `mail.smtp.auth`，凭据经 `Authenticator` 提供，**不写入会话属性**；`username` 为空时整封邮件按不认证发送。
- **凭据安全**：`password` 等敏感值走配置中心 / 环境变量，禁止硬编码。

## 五、异常与排障

### 异常对照表（12 条，消息逐字稳定）

| # | 场景 | 消息 |
| --- | --- | --- |
| 1 | 装配入口配置源为 `null` | `email: prop can not be null` |
| 2 | 发送的消息为 `null` | `email: message must not be null` |
| 3 | 构建期收件人为空 | `email: recipient list must not be empty` |
| 4 | 构建期主题为空白 | `email: subject must not be blank` |
| 5 | 配置必填项缺失（含条件必填 `password`） | `email: config {fullKey} is required but was: {rawValue}` |
| 6 | 配置项非法（键形状 / 通道名 / 未知选项 / 端口 / TLS / 默认通道） | `email: config {fullKey} is invalid but was: {rawValue}, reason: {reason}` |
| 7 | 插件未启动或已停止 | `email: plugin not started or stopped, call EmailPlugin.start() first` |
| 8 | 通道不存在 | `email: channel not found: {name}` |
| 9 | 邮件内核或激活框架缺失 | `email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies` |
| 10 | 发件 / 收件 / 抄送 / 密送地址非法 | `email: invalid address: {raw}` |
| 11 | SMTP 返回错误（认证失败 / 收件人被拒等），保留 cause | `email: smtp error on channel {name}, cause: {causeMsg}` |
| 12 | 网络异常（连接 / 超时 / IO），保留 cause | `email: network error on channel {name}, cause: {causeMsg}` |

- `{rawValue}` / `{name}` / `{raw}` 为空白或 `null` 时显示 `<empty>`。
- 场景 6 的 `reason` 取值：`expected email.<name>.<option>` / `invalid channel name` / `unknown option` / `must be an integer between 1 and 65535` / `must be one of ssl, starttls, none` / `required when multiple channels are declared` / `unknown channel`。
- **11 与 12 的区分**：异常链（`getCause()` 与 `MessagingException.getNextException()`）任一层是 `IOException`（连接 / 超时 / 重置）判网络错误，否则判 SMTP 错误；两者都保留原异常为 `cause`，消息只取最深一层的原因描述，不含第三方类名。

### 常见问题

**只有同步发送、不重试。** `send` 阻塞至 SMTP 返回；失败不重试（避免掩盖配置错误与网络故障）。要异步或重试请在业务侧显式包装。

**依赖缺失是启动即失败。** `com.sun.mail:javax.mail` 为 `optional`：不显式引入时门面与消息类仍可加载，但 `EmailPlugin.start()` 抛场景 9 的可读异常，不会延迟到首次发送，也不会裸抛 `NoClassDefFoundError`。

**未声明通道的 `email.*` 键不会被静默忽略。** 只要以 `email.` 开头且不是 `email.default-channel`，就按通道键校验；不想被管理请换个前缀。

**改配置要重装配。** 配置在 `start()` 读取；`stop()` → 改 `Prop` → `start()` 后新配置生效，无需重启应用。

## 六、依赖、许可证与注意事项

| 依赖 | 范围 | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 消费方自带；仅 `aifei` 接入包引用（`Plugin` / `Prop` / `AopKit`） |
| `com.sun.mail:javax.mail:1.6.2` | **`optional`** | 唯一邮件内核，不向下游传递；缺失时 `start()` 抛可读 `EmailException`；传递依赖 `javax.activation:activation:1.1` |
| `junit:junit:4.13.2` | `test` | 单元测试 + 架构门禁（传递 `hamcrest-core:1.3`，仅测试期） |

- **许可证**：`com.sun.mail:javax.mail:1.6.2` 为 **CDDL 1.1 + GPL 2.0 with Classpath Exception**，其传递依赖 `javax.activation:activation:1.1` 为 **CDDL 1.0 + GPL 2.0 with Classpath Exception**；法务已确认 **CPE（Classpath Exception）豁免可接受**。声明见 [LICENSE](LICENSE) / [NOTICE](NOTICE)，登记依据见 [docs/design.md](docs/design.md) §10。
- **零存储 / 零日志绑定 / 零 Web 容器**：不引 JDBC、连接池、Undertow，不声明任何日志绑定实现。

## 七、文档与验证

- 需求与验收：[docs/prd.md](docs/prd.md)
- 设计事实来源（公共签名 / 配置 / 行为契约 / 门禁 / 许可证依据）：[docs/design.md](docs/design.md)
- 测试策略与用例清单：[docs/testing.md](docs/testing.md)
- 开发约束：[AGENTS.md](AGENTS.md)
- 零外网演示工程：[aifei-email-demo](../aifei-email-demo/README.md)（端口 18190，捕获型 Transport，不真实投递）

```bash
cd aifei-email
mvn -o clean verify                               # 87 例，0 failure / 0 error
mvn -o test -Dtest=ArchitectureBoundaryTest       # 仅架构门禁 14 例
mvn -o dependency:tree                            # 仅 aifei(provided) / javax.mail(optional) / activation(传递) / junit+hamcrest(test)
```

## 极简设计

- **四个公共类型**：`EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`，公共签名零第三方 / 零框架类型；JavaMail 类型只在 `internal.smtp`。
- **一个发送动作**：`EmailKit.use([name]).send(message)` 完成纯文本、HTML、双正文与附件字节发送；成功无返回值，失败一律 `EmailException`。
- **配置即通道**：通道由 `email.<name>.*` 自动发现，`email.default-channel` 只在多通道时必填；没有保留名、没有实例名单键，未知键启动即失败。
- **附件不落盘、不重试、不同步外扩展**：字节经内存数据源直传；不做异步 API、线程池、重试包装、模板机制、收信与存储。
- **内核可选、错误可读**：`javax.mail` 为 `optional`，缺失时启动即抛含坐标的异常；停止后注入的客户端同样被拒，重装配即时生效。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
