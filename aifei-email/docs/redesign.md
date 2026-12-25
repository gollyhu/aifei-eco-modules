# aifei-email 重设计提案（从 0 开始的极简重设计）

> **定位声明**：本文是针对 `aifei-email` 的**重设计提案**，不是当前实现契约。当前实现契约仍以 [docs/design.md](design.md) 为准；本提案获批后，再按第十一节任务列表同步改写源码、测试、文档与示例工程。**本次仅新增本文档，未改动仓库中任何现有代码、pom、文档或测试。**
>
> 基线：`io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT`（未发布，主源码 16 文件 / 1678 行，测试 12 文件 / 83 例，文档 5 件 / 1797 行）；根包 `cn.hg.aifei.email`；接入层 `cn.hg.aifei.email.aifei`；适配层 `cn.hg.aifei.email.internal`（含 `internal.smtp`）；Java 8（class major 52）。
>
> 所有「现有」数字均来自本次对 `aifei-email/` 源码、`mvn -o dependency:tree`、本地 Maven 仓库 `D:/Apache/MavenRepository` 中 `sms4j-Email-core:3.3.6` / `sms4j-Email-api:3.3.6` / `sms4j-Email-comm:3.3.6` / `com.sun.mail:javax.mail:1.6.2` 的源码与 `javap` 实测（见第八节）。

---

## 一、重设计目标与硬约束

### 1.1 目标

以「使用者发一封邮件要写什么」为起点，重新推导最少概念、最少配置、最少内部分层：

1. **最自然的发送代码**：`EmailKit.send(EmailMessage.builder()...build());` 一行发起、成功即返回、失败抛 `EmailException`；不需要为了「拿结果」声明 `EmailResult`。
2. **最自然的配置**：每个发件账号就是一块 `email.<name>.*`（7 个键，2 个必填）；单账号不需要声明默认通道，多账号才写 `email.default-channel`；不再有 `__MAIN__` 哨兵与「主实例 / 扩展实例」两种身份。
3. **内核只解决 SMTP**：把「发邮件」直接落在 JavaMail（`javax.mail`）上，去掉 sms4j 中间层及其 5 个 hutool 传递件、slf4j-api、临时文件拼装；同时修掉 sms4j 封装层固有的并发共享 `MimeMessage`、HTML 按行重排、附件落盘三个问题（第八节实证）。
4. **公共面更小**：根包公共类型 5 → 4、根包公共成员 31 → 24；删除只在「结果对象」里转一圈的 `MailResult`、删除 HTML 模板机制、删除 sms4j 概念与配置透传。
5. **不丢生态身份**：仍是 aifei 库模块——`EmailPlugin(Prop)` 装配、`@Inject EmailClient` 可用、`EmailKit.use()/use(name)` 有状态门面、`optional` 内核依赖、零存储、零日志绑定、零线程池、同步发送、Java 8、架构门禁。
6. **类型命名回归生态惯例**：现有 `aifei-email` 以协议词 `Mail*`（`MailClient` / `MailKit` / `MailMessage` / `MailException` / `MailResult` 及 `internal.Mail*`）命名，与「模块名 = 类型前缀」的生态惯例（`aifei-sms` 的 `Sms*`、`aifei-oss` 的 `Oss*`、`aifei-http` 的 `Http*`、`aifei-audit` 的 `Audit*`）不一致，也与本模块自身既有 `EmailPlugin` / `EmailConfigLoader` / `email.*` 配置前缀割裂。重设计全部模块自有类型统一 **`Email` 前缀**：`EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`、`internal.EmailChannelManager` / `EmailErrors` / `DefaultEmailClientProxy`、`internal.smtp.EmailDeps` / `SmtpEmailClient`；`Smtp*`（协议名）与 `Email*`（模块名）各司其职。

### 1.2 硬约束（不可突破）

| # | 约束 |
| --- | --- |
| 1 | Java 8 双约束：`source/target=1.8`、主 JAR 全部 class major = 52；不用 `var` / `record` / text block / `List.of` 等 9+ 语法与 API |
| 2 | aifei 装配范式：`EmailPlugin implements cn.aifei.plugin.Plugin`，构造持 `Prop` 引用，`start()/stop()` 幂等、失败回滚；`cn.aifei.*` 只在 `aifei` 包引用 |
| 3 | 公共面零第三方 / 零框架类型：根包签名只出现 JDK 类型与本模块类型；`javax.mail.*` / `javax.activation.*` 仅出现在 `internal.smtp` |
| 4 | 依赖纪律：第三方一律 `optional` / `provided`；**不新增 compile 例外**、不新增公共面框架类型例外；许可证留痕同步（见 §8.2） |
| 5 | 零存储（无 `java.sql.*`）、零 Web 容器（无 `io.undertow.*`）、零日志绑定（无 `org.slf4j.*`）、零线程池、同步发送 |
| 6 | 命名：模块自有类型统一模块名前缀 `Email*`（对齐 `Sms*` / `Oss*` / `Http*`）；有状态门面用 `Kit`（`EmailKit`）、发送句柄接口用 `Client`（`EmailClient`）、取主实例统一 `use()/use(name)`、值对象访问器无 `get` 前缀、新代码布尔读 `isXxx` |
| 7 | 每类规则唯一定义点：配置键与校验只在一处、异常消息只在一处、依赖探测 `Class.forName` 只在一处、配置前缀字面量只在一处 |
| 8 | 架构门禁语义不得放宽：重设计同步重写 `ArchitectureBoundaryTest`，保持同等严格度（§4.3） |
| 9 | 文档五件套 + 极简三处内容（README `## 极简设计`、design `## 极简设计取舍`、AGENTS `## 极简约束`）齐备，并链接 `docs/极简设计准则.md` |
| 10 | 未发布版本 `1.0.0-SNAPSHOT` 不升位；允许破坏性调整，但必须同步文档与示例工程 |

### 1.3 与现 PRD P0 的对应关系（逐条不遗漏）

| PRD | 覆盖情况 | 说明 / 差异 |
| --- | --- | --- |
| R-01 统一发送（纯文本 / HTML / 多收件人 / 抄送密送 / 附件字节；HTML 模板） | **部分覆盖** | 纯文本、HTML 内容、收件人/抄送/密送、附件字节全部保留（附件改为内存直传，见 D8）；**HTML 模板 `htmlTemplateName` 与 `#{变量名}` 不覆盖**（业务侧渲染，见 D5，属需裁决项）；`MailResult` 返回不覆盖（`send` 返回 `void`，见 D4） |
| R-02 多通道切换 | **覆盖，模型变更** | 保留多发件账号按名取用；由「根级主实例 + `channelNames` + `__MAIN__`」改为「全命名配置块 + 自动发现 + `default-channel`」（见 §5、D3） |
| R-03 装配与配置 | **覆盖，键集与校验变更** | `EmailPlugin(Prop)`、启动即校验、消息含键名与原值、幂等、失败无残留、`@Inject EmailClient` 全部保留；键由 10 个/实例精简为 7 个、未知键改为启动失败（§5） |
| R-04 依赖缺失探测 | **覆盖，坐标变更** | 探测对象由 `sms4j-Email-core` 改为 `javax.mail`（含 `javax.activation`），启动期抛可读 `EmailException`，不裸抛 `NoClassDefFoundError`（§7、D9） |
| R-05 统一异常 | **覆盖，消息集收敛** | 唯一 `EmailException`、保留 cause、消息不含第三方类型名；消息 16 → 12 条（§6） |

---

## 二、从使用出发：最自然的用法

### 2.1 配置（`app-config.txt`）

**一个发件账号（80% 场景，不需要声明默认通道）**：

```properties
email.notice.host=smtp.qq.com
email.notice.port=465
email.notice.username=notice@example.com
email.notice.password=${MAIL_NOTICE_PASSWORD}
email.notice.from=notice@example.com
email.notice.nick-name=订单中心
```

`port` 缺省 465、`tls` 缺省 `ssl`，所以最短只需 4 行：`host` / `username` / `password` / `from`。

**两个账号（通知 + 营销；多通道必须显式指定默认通道）**：

```properties
email.notice.host=smtp.exmail.qq.com
email.notice.username=notice@example.com
email.notice.password=${MAIL_NOTICE_PASSWORD}
email.notice.from=notice@example.com
email.notice.nick-name=订单中心

email.marketing.host=smtpdm.aliyun.com
email.marketing.tls=ssl
email.marketing.username=market@mail.example.com
email.marketing.password=${MAIL_MARKET_PASSWORD}
email.marketing.from=market@mail.example.com
email.marketing.nick-name=品牌活动

email.default-channel=notice
```

`tls` 三选一：`ssl`（默认，隐式 TLS，常见 465）、`starttls`（明文连接后 STARTTLS，常见 587）、`none`（不加密，仅本地/内网中继）。

### 2.2 装配（与现有完全一致）

```java
public class AppConfig implements AifeiConfig<In, Out> {
    @Override
    public void config(Plugins plugins) {
        plugins.add(new EmailPlugin(PropKit.getProp()));
    }
}
```

### 2.3 发一封邮件

**最常见：纯文本，默认通道**

```java
EmailKit.send(EmailMessage.builder()
        .to("buyer@example.com")
        .subject("您的订单已发货")
        .body("包裹已交付承运商，预计 2 日内送达。")
        .build());
// 成功即返回；任何失败抛 EmailException（消息可读、保留 cause）
```

**多收件人 + 抄送密送 + HTML + 附件（命名通道）**

```java
EmailKit.use("marketing").send(EmailMessage.builder()
        .to("buyer@example.com", "leader@example.com")
        .cc("qa@example.com")
        .bcc("archive@example.com")
        .subject("本周上新")
        .html("<h3>本周上新</h3><p>清单见附件。</p>")
        .attachment("price-list.pdf", pdfBytes)
        .build());
```

**注入式使用（默认通道）**

```java
public class OrderNotifier {

    @Inject
    private EmailClient emailClient;   // 默认通道；stop() → start() 后自动指向新配置

    public void onShipped(Order order) {
        emailClient.send(EmailMessage.builder()
                .to(order.buyerEmail())
                .subject("订单 " + order.no() + " 已发货")
                .html(renderShippedHtml(order))
                .build());
    }
}
```

**不需要知道的事**（使用者视角最直观的收益）：没有临时文件、没有 `MimeMessage`/`Session`/`SmtpAccount`、没有 `__MAIN__`、没有模板目录、没有返回值要接、没有重试要关。想在业务侧做异步、重试或模板渲染，由业务代码自行决定，模块不代劳。

---

## 三、公共面与概念模型

### 3.1 根包精确 4 个公共类型

```java
// cn.hg.aifei.email
public interface EmailClient {
    void send(EmailMessage message);
    String channelName();
}

public final class EmailKit {
    private EmailKit() {}
    public static EmailClient use();                    // 默认通道
    public static EmailClient use(String channelName);  // 命名通道
    public static Set<String> channels();              // 已装配通道名（无序快照）
    public static void send(EmailMessage message);     // 等价 use().send(message)
}

public final class EmailMessage {                      // 不可变值对象 + Builder
    public static Builder builder();
    public List<String> to();
    public List<String> cc();
    public List<String> bcc();
    public String subject();
    public String body();                              // 纯文本，可空
    public String html();                              // HTML 内容，可空
    public Map<String, byte[]> attachments();          // 显示名 → 字节副本，可空

    public static final class Builder {
        public Builder to(String... addresses);
        public Builder cc(String... addresses);
        public Builder bcc(String... addresses);
        public Builder subject(String subject);
        public Builder body(String body);
        public Builder html(String html);
        public Builder attachment(String name, byte[] data);
        public EmailMessage build();
    }
}

public final class EmailException extends RuntimeException {
    public EmailException(String message);
    public EmailException(String message, Throwable cause);
}
```

| 类型 | 为什么需要 | 删了会怎样 |
| --- | --- | --- |
| `EmailClient` | 绑定某个通道的发送句柄：`EmailKit.use(name)` 的返回值、`@Inject` 的注入类型；让业务代码「选一次通道、复用同一句柄」 | 命名通道只能退化为 `EmailKit.send(name, message)` 重载，无法把客户端存进字段、无法 `@Inject` 注入，丢失 aifei 生态的注入式用法 |
| `EmailKit` | 有状态静态门面：不注入也能发送（`EmailKit.send`）与按名取通道（`use(name)`）；遵守「有状态门面用 `Kit`」约定 | 不注入就无法使用模块；或被迫手工持有插件/客户端引用 |
| `EmailMessage` | 描述「一封邮件」的全部内容；构建期校验收件人非空、主题非空白；不可变，安全跨线程传入与复用 | 只能暴露一堆 `send(to, cc, bcc, subject, html, files...)` 重载，参数爆炸且无法扩展附件/未来字段 |
| `EmailException` | 唯一失败出口：依赖缺失、配置非法、状态错误、地址非法、SMTP/网络错误全部收敛；消息可读、保留 cause | 调用方需要 catch 多种异常（`MessagingException` 是受检异常）或裸抛底层异常，泄漏第三方类型 |

**刻意不保留 / 不新增的根包类型**：

- **`EmailResult`（不新增；现有 `MailResult` 删除）**：底层 JavaMail 的 `Transport.send` 无返回值，成功即正常返回；结果对象唯一字段 `channelName` 在调用方已知（选通道时就知道），也可从 `EmailClient.channelName()` 取得。为了返回一个只装通道名的对象，使用者要多声明一个变量、模块要多一个公共类型、`SmtpEmailClient` 要多一次构造，均无收益。
- **模板相关（不需要新类型，直接在 `EmailMessage` 上不提供 `htmlTemplateName` / `templateVariables` / `templateVariable`）**：见 D5。`html(String)` 承载任何已渲染好的 HTML。
- **无 `spi` 包、无 Provider 接口、无 `EmailConfig` 公共配置对象**：配置只通过 `Prop` 进入，调用方无需持有配置对象。

### 3.2 命名与形态依据

| 类型 | 形态 | 依据 |
| --- | --- | --- |
| `EmailClient` | 接口 + 名词性后缀 | 对齐 `SmsClient` / `OssClient` / `HttpClient`；**替换现有 `MailClient`**（现有 `Mail*` 与模块名 `email`、既有 `EmailPlugin` 及 `aifei-sms` 的 `Sms*` 惯例不一致） |
| `EmailKit` | `public final` + 私有构造 + 全 `static`，有状态门面 | 对齐 `SmsKit` / `OssKit` / `HttpKit`；**替换现有 `MailKit`**；`use()/use(name)` 对齐根 `AGENTS.md`「取已装配主实例统一用 `use()` / `use(name)`」，纠正现有 `defaultClient()` 的存量偏差 |
| `EmailMessage` | 不可变值对象 + 内部 `Builder`（不增加顶层类型计数） | 对齐 `SmsMessage` / `HttpRequest`；访问器无 `get` 前缀（`to()` / `subject()` / `html()` / `attachments()`），对齐根 `AGENTS.md` 与新值对象口径 |
| `EmailException` | `RuntimeException` 子类 | 对齐 `SmsException` / `OssException` / `HttpException`；唯一异常；`public` 构造器因唯一构造点在异包 `internal` |
| 内部构件 | 全部在 `internal` / `internal.smtp`，非承诺 API | 同样统一 `Email*` 前缀（`EmailChannelManager` / `EmailErrors` / `DefaultEmailClientProxy`）或协议名（`Smtp*`）；对齐现有包边界与门禁口径 |

### 3.3 值与不可变约定

- `EmailMessage.Builder` 非线程安全、一次性使用；`attachment(name, data)` 对 `name` 空白或 `data` 为 `null`/空数组**忽略该项**（不报错，与现有行为一致）；`to/cc/bcc` 空白地址忽略；`to` 全部为空时 `build()` 抛 `EmailException`；`subject` 空白时 `build()` 抛 `EmailException`。
- `build()` 后所有集合返回不可变副本；`attachments()` 每次返回新 Map，且对每个 `byte[]` 做 `clone()`（`unmodifiableMap` 不保护数组内容）；`attachment()` 入参也立即 `clone()`，与外部数组解耦。
- 不校验「正文与 HTML 至少有一个」：无正文时按空正文发送（允许仅主题或仅附件的场景）；不设额外规则。

---

## 四、包结构与文件清单

### 4.1 目录与依赖方向

```text
cn.hg.aifei.email                   根包：精确 4 个公共类型 EmailClient / EmailKit / EmailMessage / EmailException
cn.hg.aifei.email.aifei             接入层：EmailPlugin / EmailConfigLoader —— 唯一允许 import cn.aifei.*
cn.hg.aifei.email.internal          适配层：EmailChannelManager / EmailErrors / DefaultEmailClientProxy
   └─ internal.smtp                 唯一允许 import javax.mail.* / javax.activation.* 的子包
                                     （EmailDeps / SmtpAccount / SmtpClientFactory / SmtpEmailClient）
```

依赖方向（单向，门禁强制）：

```text
根包            → JDK + 本模块根包类型
aifei           → 根包 + internal + internal.smtp（SmtpAccount / SmtpClientFactory）+ cn.aifei.*
internal        → 根包 + JDK（不引用 javax.mail.*）
internal.smtp   → 根包 + internal + javax.mail.* / javax.activation.* + JDK（不引用 cn.aifei.*）
全模块禁止：java.sql.*、io.undertow.*、org.slf4j.*
```

### 4.2 文件清单（13 文件，按归属任务划分；每个文件恰好归属一个任务）

| # | 文件（相对 `aifei-email/src/main/java/`） | 职责 | 预估行数 | 归属任务 |
| --- | --- | --- | ---: | --- |
| 1 | `cn/hg/aifei/email/EmailClient.java` | 发送句柄接口（`send` / `channelName`）；现有 `MailClient` 更名 | 32 | T02 |
| 2 | `cn/hg/aifei/email/EmailKit.java` | 静态有状态门面（`use()/use(name)/channels()/send`）；现有 `MailKit` 更名 | 62 | T02 |
| 3 | `cn/hg/aifei/email/EmailMessage.java` | 不可变消息值对象 + Builder（含校验与字节克隆）；现有 `MailMessage` 更名 | 205 | T02 |
| 4 | `cn/hg/aifei/email/EmailException.java` | 唯一模块异常；现有 `MailException` 更名 | 37 | T02 |
| 5 | `cn/hg/aifei/email/aifei/EmailPlugin.java` | 装配生命周期（探测 → 解析 → 构建登记 → 单例注册，失败回滚） | 85 | T05 |
| 6 | `cn/hg/aifei/email/aifei/EmailConfigLoader.java` | ★ `email.*` 配置键解析、校验、默认通道唯一定义点 | 135 | T05 |
| 7 | `cn/hg/aifei/email/internal/EmailChannelManager.java` | ★ 进程内通道注册表 + 默认通道 + 共享装配状态；现有 `MailChannelManager` 更名 | 110 | T03 |
| 8 | `cn/hg/aifei/email/internal/EmailErrors.java` | ★ `EmailException` 唯一构造点与全部消息措辞唯一定义点；现有 `MailErrors` 更名 | 105 | T03 |
| 9 | `cn/hg/aifei/email/internal/DefaultEmailClientProxy.java` | ★ `@Inject` 单例：每次调用现取默认通道客户端再委托；现有 `DefaultMailClientProxy` 更名 | 42 | T03 |
| 10 | `cn/hg/aifei/email/internal/smtp/EmailDeps.java` | ★ 依赖探测唯一 `Class.forName` 点（`javax.mail.Session` + `javax.activation.DataHandler`）；现有 `MailDeps` 更名 | 45 | T04 |
| 11 | `cn/hg/aifei/email/internal/smtp/SmtpAccount.java` | 单通道配置值对象（含嵌套 `Tls` 枚举 `SSL/STARTTLS/NONE`） | 60 | T04 |
| 12 | `cn/hg/aifei/email/internal/smtp/SmtpClientFactory.java` | ★ SMTP 客户端构建唯一装配点（`Props` + `Authenticator` + `Session` + `from` 解析）+ 测试注入点 `setTransport` | 85 | T04 |
| 13 | `cn/hg/aifei/email/internal/smtp/SmtpEmailClient.java` | `EmailClient` 实现：MIME 组装（文本/HTML/附件）、`Transport` 发送、异常分类；内含测试注入用的嵌套 `Transport` 接口；现有 `SmtpMailSender` 更名重写 | 145 | T04 |

合计：13 文件、约 **1150 行**（现 16 文件、1678 行，约 -31%）。其中 ★ 为「唯一定义点」。

**更名（现有 `Mail*` → 重设计 `Email*`）**：`MailClient.java` → `EmailClient.java`；`MailKit.java` → `EmailKit.java`；`MailMessage.java` → `EmailMessage.java`；`MailException.java` → `EmailException.java`；`MailChannelManager.java` → `EmailChannelManager.java`；`MailErrors.java` → `EmailErrors.java`；`DefaultMailClientProxy.java` → `DefaultEmailClientProxy.java`；`MailDeps.java` → `EmailDeps.java`；`SmtpMailSender.java` → `SmtpEmailClient.java`（同时重写去 sms4j 委托）。

**删除的现有文件**：

| 现有文件 | 处置 |
| --- | --- |
| `MailResult.java` | 删除（D4） |
| `internal/MailChannelConfig.java` | 删除，由强类型 `internal.smtp.SmtpAccount` 取代 |
| `internal/smtp/MappedMessage.java` | 删除（无临时文件清单载体） |
| `internal/smtp/SmtpMappers.java` | 删除（MIME 组装直接落在 `SmtpEmailClient`，无附件落盘、无模板加载） |

**重写保留的现有文件**：`internal/smtp/SmtpClientFactory.java`（去 `MailSmtpConfig`/`MailBuild`，改 `Session`/`InternetAddress`）。

### 4.3 架构门禁调整（重写 `ArchitectureBoundaryTest`，14 例，严格度不降）

| # | 现方法 | 重设计方法（同数量级） |
| --- | --- | --- |
| ① | `sms4jEmailOnlyInAdapter` | `javaxMailOnlyInAdapter`：`javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` 只允许在 `internal/smtp/` |
| ② | `javaxMailOnlyInAdapter` | 并入 ①（`javax.activation.*` 同样只在 `internal/smtp/`） |
| ③ | `frameworkOnlyInBridgePackage` | 保留：`cn.aifei.*` 只在 `aifei/` |
| ④ | `noSqlOrUndertowInLibrary` | 保留：全模块禁 `java.sql.` / `io.undertow.`；pom 无 JDBC 坐标 |
| ⑤ | `noSlf4jBinding` | 保留：全模块（含 test）禁 `org.slf4j.` |
| ⑥ | `publicSurfaceExact` | 断言根包精确 4：`EmailClient.java` / `EmailKit.java` / `EmailMessage.java` / `EmailException.java` |
| ⑦ | `publicSignaturesNoThirdParty` | 保留并扩展禁用字面量：`javax.mail.` / `javax.activation.` / `com.sun.mail.` / `cn.aifei.` |
| ⑧ | `classForNameOnlyInDeps` | 保留：`Class.forName` 仅 `internal/smtp/EmailDeps.java` |
| ⑨ | `errorMessagesOnlyInErrors` | 保留：`email: ` 前缀仅 `internal/EmailErrors.java` |
| ⑩ | `java8Compatibility` | 保留：无 Java 8 之后语法 / API |
| ⑪ | `noStarterDependency` | 保留并扩展：pom 不得出现 `sms4j-Email` / `sms4j-spring-boot-starter` / `spring` / `solon` |
| ⑫ | `pluginBridgeContract` | 保留：`aifei` 包存在 `EmailPlugin.java` 与 `EmailConfigLoader.java` 且引用 `cn.aifei.` |
| ⑬ | `configKeysOnlyInLoader` | 保留：配置前缀字面量 `email.` 与 `default-channel` 只出现在 `EmailConfigLoader.java` |
| ⑭ | `testSourcesOfflineOnly` | 保留：测试源码零外网 host（仅 `127.0.0.1` / `localhost`） |

---

## 五、配置模型与默认值

### 5.1 配置键全集（每通道 7 键 + 1 全局键）

所有通道都是配置块 `email.<name>.<option>`；`<name>` 必须匹配 `[A-Za-z0-9_-]+`。

| 键 | 必填 | 默认值 | 校验 / 语义 | 映射到 JavaMail（仅 `internal.smtp` 知道） |
| --- | --- | --- | --- | --- |
| `email.<name>.host` | **是** | — | 非空白；同时也是「该通道存在」的声明键 | `mail.smtp.host` |
| `email.<name>.port` | 否 | `465` | 整数且 1–65535，否则 `invalidConfig` | `mail.smtp.port` |
| `email.<name>.tls` | 否 | `ssl` | 仅 `ssl` / `starttls` / `none` | `ssl` → `mail.smtp.ssl.enable=true`；`starttls` → `mail.smtp.starttls.enable=true` + `mail.smtp.starttls.required=true`；`none` → 不设；`tls != none` 时另设 `mail.smtp.ssl.checkserveridentity=true` |
| `email.<name>.username` | 否 | — | 非空白视为启用认证；启用认证时 `password` 必填 | `mail.smtp.auth=true` + `Authenticator` 返回 `PasswordAuthentication(username, password)` |
| `email.<name>.password` | 条件 | — | `username` 非空时必填（非空白） | 同上（仅经 `Authenticator`，不写入 `Properties`） |
| `email.<name>.from` | **是** | — | 非空白；装配期用 `InternetAddress(from, nickName, "UTF-8")` 解析，非法 → `invalidAddress`（裸地址，不含显示名） | `MimeMessage.setFrom(...)` |
| `email.<name>.nick-name` | 否 | — | 发件人显示名（UTF-8 编码） | `InternetAddress` 的 personal |
| `email.default-channel` | 条件 | — | 多通道时必填；单通道可缺省取唯一通道；值必须是已声明通道名 | 决定 `@Inject EmailClient` 与 `EmailKit.use()` 指向 |

说明：

- **认证自动推导**：删除 `is-auth`。`username` 存在即要求 `password` 并启用 AUTH；两者都不写即不认证（方便本地/内网中继）。
- **拼写错误不再静默**：配置前缀 `email.` 下任何键都必须符合 `email.<name>.<option>` 且 `<option>` 在上述 7 项内；否则启动失败并给出完整键名与原值（现有实现忽略未知键，属本次改进，见 D7）。
- **确定性校验顺序**：读取 `Properties` 后先对键名排序，再解析键形状与已知选项，再按通道名排序逐通道校验；同一份非法配置的报错稳定可复现（`Properties` 自身迭代无序）。
- **键与默认值唯一定义点**：全部配置键字面量、默认值（`465` / `ssl`）、通道名正则只在 `EmailConfigLoader`；`internal.smtp` 不再定义 kebab 键常量（`SmtpAccount` 已是强类型字段）。
- **凭据安全**：`password` 只走 `app-config.txt` / 环境变量，禁止硬编码；不写入 `Properties` 传给 JavaMail（只放 `Authenticator` 的 `PasswordAuthentication`）。

### 5.2 通道发现、默认通道与校验规则

1. **发现**：扫描全部以 `email.` 开头的键；`email.default-channel` 为全局键；其余必须形如 `email.<name>.<option>`，否则 `invalidConfig(fullKey, rawValue, "expected email.<name>.<option>")`。出现任何不以 `email.` 开头但与 `email.` 无关的键不受影响（属于其它模块的配置）；`email.` 之下但不符合形状的键一律报错。
2. **键形状与选项合法性**（按键名排序检查）：
   - `<name>` 不符合 `[A-Za-z0-9_-]+` → `invalidConfig(key, value, "invalid channel name")`；
   - `<option>` 不在 7 项内 → `invalidConfig(key, value, "unknown option")`。
3. **逐通道校验**（按通道名排序）：
   - `host`、`from` 缺失或空白 → `requiredConfig(fullKey, rawValue)`（原值空白显示 `<empty>`）；
   - `port` 非整数或越界 → `invalidConfig(fullKey, rawValue, "must be an integer between 1 and 65535")`；
   - `tls` 不在三值内 → `invalidConfig(fullKey, rawValue, "must be one of ssl, starttls, none")`；
   - `username` 非空白而 `password` 空白 → `requiredConfig("email.<name>.password", rawValue)`。
4. **至少一个通道**：没有任何通道键时 → `requiredConfig("email.<name>.host", null)`（消息为 `email: config email.<name>.host is required but was: <empty>`）。
5. **默认通道**：读 `email.default-channel`：
   - 空白且通道数 == 1 → 取唯一通道名；
   - 空白且通道数 > 1 → `invalidConfig("email.default-channel", null, "required when multiple channels are declared")`；
   - 非空白但不在通道集合 → `invalidConfig("email.default-channel", rawValue, "unknown channel")`。
6. **全部校验完成才构建客户端**：`EmailConfigLoader` 返回强类型 `List<SmtpAccount>`（按通道名排序、不可变），`EmailPlugin` 随后逐个建客户端并登记；任一步失败清空注册表。
7. **排序与 `channels()`**：内部按通道名排序构建；`EmailKit.channels()` 返回不可变快照，调用方不承诺顺序（可自行排序展示）。

### 5.3 与现有键对照（迁移表，模块未发布，无冻结契约）

| 现有键 | 重设计 | 说明 |
| --- | --- | --- |
| 根级 `email.smtp-server` 等（主实例） | `email.<name>.host` 等（默认通道由单通道自动 / `default-channel` 指定） | 不再有根级主实例与 `__MAIN__` |
| `email.channelNames` | `email.default-channel` | 由「列举扩展实例」反转为「多通道时指定默认」；通道由键自动发现（对齐 `SmsConfigLoader` 的 `sms.<name>.type` 发现 + `sms.default-channel`） |
| `{prefix}smtp-server` | `{prefix}host` | 更短，语义相同 |
| `{prefix}from-address` | `{prefix}from` | 更短，语义相同 |
| `{prefix}is-ssl`（`true`/`false`） | `{prefix}tls`（`ssl`/`starttls`/`none`） | 新增 STARTTLS 支持；缺省 `ssl` 与现有缺省 `true` 行为一致 |
| `{prefix}is-auth` | 删除 | 由 `username` 是否填写自动推导 |
| `{prefix}retry-interval`、`{prefix}max-retries` | 删除 | 模块不重试（现有缺省已是 0 关闭） |
| `{prefix}port` / `username` / `password` / `nick-name` | 保留同名 | 仅 `port` 由必填改为默认 465，其余语义不变 |

---

## 六、失败模型（12 条，逐字稳定）

消息**逐字**由 `internal.EmailErrors` 构造；`{...}` 为运行时拼接值；空白 / `null` 原值统一显示 `<empty>`。所有消息以 `email: ` 开头，不含第三方类型名；`cause` 保留（`smtpError` / `networkError`）。

| # | 类别 | 场景 | 抛出时机 | 消息（逐字） |
| --- | --- | --- | --- | --- |
| 1 | 参数 | `EmailPlugin(null)` | 构造期 | `email: prop can not be null` |
| 2 | 参数 | `send(null)`（经门面 / 代理 / 客户端） | 发送期 | `email: message must not be null` |
| 3 | 参数 | `EmailMessage.Builder.build()` 收件人为空 | 构建期 | `email: recipient list must not be empty` |
| 4 | 参数 | `EmailMessage.Builder.build()` 主题为空白 | 构建期 | `email: subject must not be blank` |
| 5 | 配置 | 必填项缺失：`host` / `from` / 条件 `password`（填了 `username` 未填 `password`）/ 无任何通道（占位键 `email.<name>.host`） | 装配期 | `email: config {fullKey} is required but was: {rawValue}` |
| 6 | 配置 | 非法项：键形状错误 / 未知选项 / 非法通道名 / `port` 非整数或越界 / `tls` 非法值 / `default-channel` 缺失或未知 | 装配期 | `email: config {fullKey} is invalid but was: {rawValue}, reason: {reason}` |
| 7 | 状态 | 插件未启动 / 已停止时调用门面或已持有的客户端 | 调用期 | `email: plugin not started or stopped, call EmailPlugin.start() first` |
| 8 | 状态 | 通道不存在（`EmailKit.use(unknown)` 或默认通道未登记） | 调用期 | `email: channel not found: {name}` |
| 9 | 依赖 | `javax.mail`（或 `javax.activation`）缺失 | 装配期 | `email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies` |
| 10 | 参数 | 地址非法（`from` 装配期解析失败 / 收件人、抄送、密送解析失败） | 装配期 / 发送期 | `email: invalid address: {rawValue}` |
| 11 | SMTP | `Transport.send` 抛 `MessagingException`，cause 链无网络类异常（认证失败 / 收件人被拒 / 协议错误等） | 发送期 | `email: smtp error on channel {name}, cause: {causeMsg}` |
| 12 | 网络 | `MessagingException` 的异常链（`getCause()` + `getNextException()`，深度上限 16）中出现 `IOException`（含 `SocketException` / `ConnectException` / `SocketTimeoutException`） | 发送期 | `email: network error on channel {name}, cause: {causeMsg}` |

说明：

- **第 5 条与 `default-channel` 缺失的关系**：「多通道缺 `default-channel`」走第 6 条（`invalidConfig("email.default-channel", null, "required when multiple channels are declared")`），因为它是「值不合法」而不是「键缺失」；`{rawValue}` 为 `<empty>`。
- **`{causeMsg}` 取法**：沿 cause 链取最深层非空 `getMessage()`（现有 `MailErrors.causeMessage` 策略），避免外层包装异常消息带出第三方类名；无可用消息时显示 `<empty>`。
- **第 11 / 12 分类判据**：直接 JavaMail 的 `MessagingException#getCause()` 已重写为返回 `next`（`javax.mail.MessagingException` 源码实证，见 §8.1），实现同时遍历 `getNextException()` 链作防御性等价处理；默认无法归为网络类时按第 11 条（SMTP 错误）处理。
- **不降级、不吞错**：任何失败都抛 `EmailException`；不返回半截结果、不返回失败结果对象、不静默重试。

### 6.1 现有 16 条消息 → 重设计 12 条的映射

| 现有消息（编号见 `docs/design.md` §5.5） | 重设计 | 说明 |
| --- | --- | --- |
| 表外 `propNull` | 新 #1 | 保留 |
| 1 `messageNull` | 新 #2 | 保留 |
| 2 `emptyRecipients` | 新 #3 | 保留 |
| 3 `blankSubject` | 新 #4 | 保留 |
| 4 `requiredConfig` | 新 #5 | 保留（扩展：条件 `password`、无通道占位键） |
| 5 `notStarted` | 新 #7 | 保留 |
| 6 `channelNotFound` | 新 #8 | 保留 |
| 7 `invalidConfig`（`channelNames` 非法） | 新 #6 | 消息模板不变，场景改为键形状 / 通道名 / 未知选项 / 端口 / `tls` / 默认通道 |
| 8 `sms4jMissing` | 新 #9 | 坐标改为 `javax.mail` |
| 9 `invalidInteger` | 新 #6 | 合并进 `invalidConfig`（原因写明整数范围），不再单列消息 |
| 10 `smtpError` | 新 #11 | 保留 |
| 11 `networkError` | 新 #12 | 保留 |
| 12 `mutuallyExclusiveHtml` | **删除** | 模板能力删除（D5），不再存在互斥校验 |
| 13 `attachmentWriteFailed` | **删除** | 附件内存直传，不写临时文件（D8） |
| 14 `htmlTemplateNotFound` | **删除** | 模板能力删除（D5） |
| 15 `buildClientFailed` | **删除** | 直接 JavaMail 不再有 `MailBuild.build` 的装配期 `MessagingException`；`from` 解析失败走新 #10，其余配置非法在建前已校验 |
| — | 新 #10 `invalidAddress` | 新增：`from` 与收件人地址解析失败 |

消息数：**16 → 12**（-25%），失败场景覆盖不减少：删除的 4 条对应能力被移除（模板/临时文件/内核构建包装），新增地址非法一条。

---

## 七、装配生命周期与并发

### 7.1 装配流程（`EmailPlugin`）

```text
EmailPlugin(Prop prop)                 // 构造期只持引用；prop == null → EmailErrors.propNull()
  - if (prop == null) throw EmailErrors.propNull()
  - this.prop = prop

start()  [synchronized，幂等]
  if (started) return
  try:
    ① EmailDeps.requireMail()                           // 依赖探测（javax.mail.Session + javax.activation.DataHandler）
    ② List<SmtpAccount> accounts = EmailConfigLoader.load(prop)          // 全量发现 + 强类型校验（键名排序）
    ③ String defaultChannel = EmailConfigLoader.defaultChannel(prop, accounts)  // 单通道自动 / 多通道必须显式
    ④ for each account (按通道名排序):
          EmailClient client = SmtpClientFactory.create(account)           // Session + Authenticator + from 解析 + SmtpEmailClient
          EmailChannelManager.register(account.name(), client)
    ⑤ EmailChannelManager.registerDefault(defaultChannel)
    ⑥ EmailChannelManager.setStarted(true)
    ⑦ if (!singletonRegistered):                     // 类级双检；框架 addSingletonObject 不幂等、无注销 API
          synchronized (EmailPlugin.class):
             if (!singletonRegistered):
                 AopKit.get().addSingletonObject(EmailClient.class, new DefaultEmailClientProxy())
                 singletonRegistered = true
    ⑧ started = true
  catch (RuntimeException | Error e):
     EmailChannelManager.clear()                        // 失败回滚：清空注册表 + 默认通道 + started 复位
     throw e

stop()  [synchronized，幂等]
  if (!started) return
  EmailChannelManager.clear()
  started = false
```

- `stop()` 后：`EmailKit.*` 抛新 #7；已注入的 `DefaultEmailClientProxy` 每次调用都经 `EmailChannelManager.defaultClient()` 现取，同样抛新 #7，不会出现「继续用旧配置发送成功」的假象；通过 `EmailKit.use(name)` 提前拿到的 `SmtpEmailClient` 在 `send` 首部检查 `EmailChannelManager.isStarted()`，同样抛新 #7。
- `stop() → start()`（配置变更，如换 SMTP / 换账号）：注册表重建，注入单例是动态委托代理，自动指向新 `SmtpEmailClient`，无需重启应用。
- 多次 `start()` / `stop()` 幂等；失败后无残留，合法配置可再次 `start()`。

### 7.2 发送链路（时序）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Kit as EmailKit / EmailClient(代理)
    participant Mgr as EmailChannelManager
    participant Client as SmtpEmailClient
    participant JM as JavaMail (Session/MimeMessage/Transport)
    participant SMTP as SMTP 服务器

    Biz->>Kit: EmailKit.use(name).send(message) / use().send / proxy.send
    Kit->>Mgr: use(name) / defaultClient()
    Mgr-->>Kit: 返回已登记 EmailClient（未装配/未知通道→EmailException #7/#8）
    Kit->>Client: send(message)
    Client->>Client: message == null → #2；!isStarted() → #7
    Client->>Client: 解析收件人/抄送/密送（失败→#10）
    Client->>JM: new MimeMessage(session)；setFrom / setRecipients / setSubject(UTF-8)
    Client->>Client: 组装内容：text/plain + text/html → multipart/alternative；有附件→multipart/mixed + ByteArrayDataSource
    Client->>JM: setContent(...)
    Client->>JM: transport.send(mime)  → Transport.send
    JM->>SMTP: SMTP 会话（TLS / AUTH / DATA）
    alt 成功
        JM-->>Client: 正常返回
        Client-->>Biz: 正常返回（void）
    else MessagingException
        JM-->>Client: MessagingException
        Client->>Client: 异常链含 IOException？→ #12 否则 #11（保留 cause）
        Client-->>Biz: throw EmailException
    end
```

### 7.3 装配流程（流程图）

```mermaid
flowchart TD
    A["EmailPlugin.start()"] --> B{"started?"}
    B -- 是 --> Z["返回（幂等）"]
    B -- 否 --> C["EmailDeps.requireMail()"]
    C --> D["EmailConfigLoader.load(prop)<br/>发现/校验/强类型 SmtpAccount 列表"]
    D --> E["EmailConfigLoader.defaultChannel(prop, accounts)"]
    E --> F["逐通道 SmtpClientFactory.create(account)<br/>Properties + Authenticator + Session + InternetAddress"]
    F --> G["EmailChannelManager.register(name, client)"]
    G --> H["registerDefault(defaultChannel) + setStarted(true)"]
    H --> I{"singletonRegistered?"}
    I -- 否 --> J["类级双检注册 DefaultEmailClientProxy"]
    I -- 是 --> K["started = true"]
    J --> K
    C -. 异常 .-> R["EmailChannelManager.clear() 后上抛 EmailException"]
    D -. 异常 .-> R
    E -. 异常 .-> R
    F -. 异常 .-> R
    G -. 异常 .-> R
    H -. 异常 .-> R
    J -. 异常 .-> R
```

### 7.4 并发与线程模型

- **同步发送**：`send` 阻塞至 SMTP 返回；模块不建线程池、不做异步、不做重试。
- **线程安全**：每个通道一个 `SmtpEmailClient`，持有 `Session`（JavaMail 线程安全，可并发 `getInstance` 后共享）、不可变的 `from` 地址与 `channelName`；**每次 `send` 新建 `MimeMessage`**，不同调用之间不共享可变对象，无需模块锁。
- **状态可见性**：`EmailChannelManager` 用 `ConcurrentHashMap` + `volatile`（`defaultChannelName` / `started`）；`EmailPlugin.start/stop` 为 `synchronized`。
- **停止后持有引用**：`SmtpEmailClient.send` 每次检查 `EmailChannelManager.isStarted()`，避免旧引用在停止后仍能发送。

---

## 八、关键设计决策与实证记录

> 本地 Maven 仓库路径：`D:/Apache/MavenRepository`。以下「事实」均由源码阅读、`javap` 或最小程序实测得到。

### 8.1 D1：内核选型 —— 直接用 `com.sun.mail:javax.mail:1.6.2`（删除 sms4j-Email-core）

**候选与结论**：

| 候选 | 结论 | 依据 |
| --- | --- | --- |
| JDK 原生（只用标准库） | **否决** | JDK 8 `rt.jar` 实测 `javap javax.mail.Session` → `错误: 找不到类`；JDK 19 同样找不到 `javax.mail.Session`。JDK 不含 SMTP 客户端、MIME 构造、RFC 2047 编码，需自研 RFC 5321/5322/2045/2047 与 TLS/认证，违背「复用成熟库」与最小代码 |
| `org.dromara.sms4j:sms4j-Email-core:3.3.6`（现状） | **缺陷明确，不保留** | 见下方「sms4j 实证」 |
| `com.sun.mail:javax.mail:1.6.2`（选中） | **可行、更薄、修复现缺陷** | JDK 8 实测编译运行（major 52）；直接提供 `Session` / `MimeMessage` / `MimeMultipart` / `ByteArrayDataSource` / `MimeUtility` / `Transport`；依赖只 2 个库；许可证沿用已接受的 CPE 豁免 |
| `jakarta.mail` 2.x | **不选** | 包名改为 `jakarta.mail.*`、依赖坐标与许可证（EPL-2.0 / GPL-2.0 CPE）均需重新评估；本仓库与本地仓库没有该坐标；换命名空间对本模块无功能收益 |

**sms4j-Email-core 3.3.6 实证（源码与依赖树）**：

1. **它本身只是一个薄的 JavaMail 包装**：`sms4j-Email-core-3.3.6.jar` 仅 8 个 class；`MailBuild` 构造 `Session` + 一个 `MimeMessage`，`MailService` 用 `MimeMultipart` 组装正文/附件并调用 `javax.mail.Transport.send(message)`（源码见本地 sources jar）。核心代码量约等于我们直接使用 JavaMail 所需的量，却额外引入中间抽象与传递依赖。
2. **传递依赖臃肿**：`mvn -o dependency:tree` 实测本模块非测试依赖 13 项：`sms4j-Email-core` → `sms4j-Email-api` → `sms4j-Email-comm` → `cn.hutool:hutool-cron / hutool-core / hutool-setting / hutool-log / hutool-http`（5 个 hutool 件）、`com.sun.mail:javax.mail:1.6.2`、`javax.activation:activation:1.1`、`com.sun.activation:javax.activation:1.2.0`、`org.slf4j:slf4j-api:1.7.36`，另加 `cn.aifei:aifei:1.1.2`（provided）。改为直接依赖后仅剩 `cn.aifei:aifei`（provided）、`com.sun.mail:javax.mail`（optional，传递 `javax.activation:activation`）。
3. **并发共享 `MimeMessage`（缺陷）**：`MailBuild`（`@Data`）持有一个字段 `private Message message = new MimeMessage(session)`；`MailService.messageBuild(...)` 每次发送做 `Message message = mailBuild.getMessage(); message.setRecipients(...); message.setSubject(...); message.setContent(multipart);`，即同一个 `MailService` 实例的所有发送复用并改写同一个 `MimeMessage`，无同步。现有设计文档声称「底层 sms4j MailClient 线程安全由 sms4j 保证」，与该源码事实不符。改为直接 JavaMail 后每次 `send` 新建 `MimeMessage`，并发安全由构造方式保证。
4. **HTML 模板按行重排与平台编码（缺陷）**：`HtmlUtil.readHtml(InputStream)` 用 `new InputStreamReader(inputStream)`（未指定 UTF-8，取平台默认编码）按行读入 `List<String>`，`pieceHtml` 再以 `\r\n` 拼回；`replacePlaceholder` 在每行内做 `String.replace("#{key}", value)`；`htmlContent` 也被 `split("\n")` 后按 `\r\n` 拼接。该路径改变原始 HTML 的换行与编码，且只支持逐行字面替换。重设计删除模板能力后（D5）不再存在此问题；`html(...)` 原样以 `text/html;charset=UTF-8` 交给 JavaMail。
5. **附件被迫落盘**：sms4j `MailMessage.files` 是 `Map<显示名, 文件路径>`，`MailService.forFiles` 用 `FileDataSource(path)` 读取，故现有模块必须把 `byte[]` 写成临时文件（`SmtpMappers.writeAttachments`），并带来 `MappedMessage` / `cleanupTempFiles` / 错误场景 13 等一整套负担。JavaMail 自带 `javax.mail.util.ByteArrayDataSource(byte[], String)`（`javap` 实测构造器存在），可内存直传，无需临时文件。
6. **异常包装丢失可读消息**：sms4j `MailService.send` 捕获后 `throw new MailException(e)`（`Throwable` 构造器），`getMessage()` 成为 `cause.toString()`（含第三方类名）；现有模块为此在 `MailErrors.causeMessage` 沿 cause 链下沉取最深层消息。直接使用 JavaMail 后异常即 `MessagingException`，仍保留该下沉策略以保证消息不含第三方类名。
7. **重试默认行为**：`MailSmtpConfig.maxRetries` 默认 **1**（sms4j 源码 `@Builder.Default private final int maxRetries = 1`），`MailService.ReSendList` 在调用线程 `TimeUnit.SECONDS.sleep(...)` 重试；现有模块必须用 `max-retries=0` 覆盖。重设计直接删除重试（D6）。

**直接 JavaMail 1.6.2 实证（最小程序，JDK 8）**：

- `javap` 实测 API：`javax.mail.util.ByteArrayDataSource(byte[], String)`、`MimeBodyPart.setDataHandler(DataHandler)`、`setFileName(String)`、`setContent(Object, String)`、`setText(String, String)`、`MimeMessage.setSubject(String, String)`、`MimeMessage.setRecipients(RecipientType, Address[])`、`InternetAddress(String, String, String)`（地址 + 显示名 + 字符集）、`Transport.send(Message)`、`Session.getInstance(Properties, Authenticator)` 均存在。
- 在 JDK `1.8.0_311` 上用 `javac -source/-target 1.8` 编译并运行最小探针（classpath：`javax.mail-1.6.2.jar` + `activation-1.1.1.jar`）：构造 `MimeMessage` + `InternetAddress(from, "订单中心", "UTF-8")` + `setSubject("订单已发货", "UTF-8")` + `multipart/alternative`（text + html）+ `multipart/mixed` + `ByteArrayDataSource` 附件（文件名经 `MimeUtility.encodeText("发票.pdf", "UTF-8", "B")`），输出验证：`HAS_ALT=true`、`HAS_MIXED=true`、`HAS_FILENAME=true`、`SUBJECT_ENCODED=true`、`MSG_ID=true`、probe class major = 52。全程无文件系统写入。
- 说明：Java SE 8 的 `rt.jar` 含 `javax.activation`（实测 `javap` 可命中 `javax.activation.DataHandler`），但不含 `javax.mail`；JDK 19 两者都不含嵌套在 JDK 中，统一由 `javax.mail` 传递 `javax.activation:activation` 提供。

**被否决的替代方案**：

| 方案 | 否决理由（实证/依据） |
| --- | --- |
| 保留 sms4j，但每次发送 `MailBuild.build(config)` 新建客户端避开共享 `MimeMessage` | 仍然传递 13 项依赖、附件必须落盘、HTML 模板按行重排、异常包装丢消息；且每封邮件重建 `Session`，比直接 JavaMail 只建 `MimeMessage` 更重 |
| 保留 sms4j，加锁串行化发送 | 增加并发阻塞；不解决依赖臃肿、附件落盘、HTML 处理与错误包装问题 |
| 使用 Spring Mail / Apache Commons Email | 引入 Spring 体系或额外封装，违背 aifei 非 Spring 栈与依赖纪律 |
| JDK 原生自研 | JDK 无 SMTP/MIME API；自研协议/编码成本与风险远高于依赖 JavaMail |

### 8.2 D2：依赖范围与许可证留痕

- `com.sun.mail:javax.mail:1.6.2` 标 **`optional`**：公共 API 不暴露其类型，门面类（`EmailKit` / `EmailMessage` / `EmailException`）不依赖它即可加载；缺失时在 `EmailPlugin.start()` 首步由 `EmailDeps` 探测并抛可读异常。**不构成 compile 例外**，根 `AGENTS.md` 的 compile 例外清单不变、公共面第三方类型例外清单不变。
- 许可证：`com.sun.mail:javax.mail:1.6.2` 为 **CDDL 1.1 + GPL 2.0 with Classpath Exception**，其传递 `javax.activation:activation:1.1` 为 CDDL 1.0/1.1；现有根 `AGENTS.md` 已就「sms4j-Email-core 传递的 javax.mail 等」记录法务确认 **CPE 豁免可接受**，且模块 `LICENSE` / `NOTICE` / `README.md` 已声明。重设计后依赖主次变化：需把根 `AGENTS.md` 的许可证留痕条目从「`sms4j-Email-core` 传递 javax.mail / javax.activation」更新为「`aifei-email` 直接依赖 `com.sun.mail:javax.mail:1.6.2`（optional）及其传递 `javax.activation:activation` 的许可证声明」，同步模块 `LICENSE` / `NOTICE` / `README.md`；**许可证类型与 CPE 结论不变，但属需主理人确认的留痕变更**。
- 根 `pom.xml`（BOM）：新增 `com.sun.mail:javax.mail:1.6.2` 的 `dependencyManagement` 条目（子模块 pom 不写版本）；`sms4j-Email-core` 的 BOM 条目除本模块与示例工程 `aifei-email-demo`、文档/计划文档外无其它库模块引用（`grep` 实测），可在本任务中一并移除或保留为无害条目（建议移除，避免误引）。

### 8.3 D3：多通道模型 — 全命名配置块 + 自动发现 + `default-channel`

- **选中**：所有账号统一为 `email.<name>.*`；通道由 `email.<name>.<option>` 键发现（任一选项键即声明该通道，配合严格选项校验，拼写错误会在启动期报「缺必填 / 未知选项」而不是静默漏装）；单通道自动为默认，多通道必须写 `email.default-channel`。
- **理由**：
  1. 一种身份、一条代码路径：删除 `__MAIN__` 哨兵、删除「主实例在首、扩展按 `channelNames` 顺序」的特例、删除「根级前缀提取必须跳过含 `.` 与 `channelNames` 的键」的绕行逻辑；`EmailConfigLoader` 明显更短。
  2. 与生态同构：`aifei-sms` 用 `sms.<name>.type` 键发现通道 + `sms.default-channel`；`aifei-oss` 用 `oss.<name>.*` + `oss.default-platform`。本模块沿用同一用户心智，只是把「声明方式」由列表键改为选项键发现。
  3. 多账号是真实需求（通知邮箱与营销邮箱隔离信誉/限流），成本仅为 `default-channel` 一次校验，保留 P0 R-02。
- **被否决**：
  - 沿用现有「根级主实例 + `channelNames` + `__MAIN__`」：保留两套身份与保留名规则，加载器需特殊判断根级选项与名单顺序，而对外又暴露 `__MAIN__` 哨兵。
  - 只支持单账号：放弃 R-02，业务需自己维护多个插件/客户端；且实现上多账号几乎不增加代码。
  - 用一个复合 URI 键（如 `email.smtp=smtps://user:pass@host:465?from=...`）：密码含特殊字符需 URL 编码、需自研解析器（约 80 行）与一套新的错误消息，违背「已有固定约定优先直接表达」。

### 8.4 D4：`send` 返回 `void`，删除 `MailResult`

- **理由**：JavaMail `Transport.send` 返回 `void`；成功即正常返回，失败即抛异常。现有 `MailResult` 仅有 `channelName` 一个字段，调用方在调用时已经知道通道；需要通道名时可用 `EmailClient.channelName()`（例如日志）。删掉后使用者不再需要接返回值，模块少一个公共类型与一次对象构造。
- **成本**：若业务需要「结果对象」做统一封装，可自行包装；现有 `MailResult` 本来也没有发送状态以外的信息。
- **被否决**：保留 `MailResult`（增加公共面与样板代码，无调用必要性）。

### 8.5 D5：删除 HTML 模板能力（`htmlTemplateName` / `templateVariables`）

- **理由**：
  1. 能力由 sms4j 的 `#{变量名}` 字面替换机制驱动，且现实现依赖 TCCL 从消费方 classpath `template/` 读流、`htmlValues` 映射、与 `htmlContent` 互斥校验以及 2 条专用异常消息（现有错误 #12 / #14），是公共面里最重的机制之一（约 60 行公共 API + 35 行映射 + 2 条消息 + 1 类测试）。
  2. 模板读取与变量替换不是「发邮件」本身的职责；业务可用 `aifei-enjoy` 或任意字符串替换/模板引擎先把模板渲染为 HTML，再以 `html(html)` 传入。模块不引任何模板引擎（这一边界与现有设计一致）。
  3. 直接 JavaMail 后，模板机制还要在本模块自研「读 classpath + `#{key}` 替换 + 编码」逻辑，等于复制一个小模板引擎；删除后 `SmtpEmailClient` 只做标准 MIME 组装。
- **代价**：现有 PRD R-01 中「HTML 模板邮件（`#{变量名}` 替换）」能力不再提供；已经写 `htmlTemplateName(...)` 的调用方需改为业务侧渲染后调用 `.html(rendered)`。模块版本 `1.0.0-SNAPSHOT` 未发布，无已发布兼容义务。
- **需裁决**：若业务确需「库内建模板」，应作为独立能力重新过设计决策（建议做成独立模块或工具，不放进发送门面）。

### 8.6 D6：删除重试相关配置与行为

- 现有 `retry-interval` / `max-retries` 唯一作用是透传 sms4j 内置重试，而现有默认 `max-retries=0` 已经关闭，公共面也从未暴露重试参数。sms4j 的重试是调用线程内 `sleep` 循环（`MailService.ReSendList` 源码），会隐藏首次失败并阻塞调用线程。重设计直接删除这两个键与全部逻辑；业务需要重试时由业务显式决策。

### 8.7 D7：配置校验严格化（未知键启动失败）

- 现有加载器把实例下全部键收进 `Map<String,String>` 透传给 sms4j builder，未知键（拼写错误如 `smtp-servr`）被忽略，症状是「必填项缺失」而不是「未知键」；现有设计文档已把「严格模式」列为未做增强。
- 重设计用强类型 `SmtpAccount` + 7 项白名单，未知选项/畸形键直接启动失败并给出完整键名与原值。`internal.smtp` 不再需要 `KEY_*` 常量与 `optionKeys()` 导出给加载器，键名只在 `EmailConfigLoader` 一处定义（规则唯一定义点更清晰）。
- 被否决：保留「未知键忽略」——会继续让拼写错误以间接方式出现，且强类型模型下没有透传需求。

### 8.8 D8：附件内存直传（消除临时文件）

- 使用 `ByteArrayDataSource(byte[], "application/octet-stream")` + `MimeBodyPart.setDataHandler(new DataHandler(source))` + `setFileName(MimeUtility.encodeText(name, "UTF-8", "B"))`（`javap` + JDK 8 探针实测）。
- 收益：不需要 `java.io.tmpdir` 可写、不需要 `MappedMessage` / `SmtpMappers.cleanupTempFiles`、无临时文件泄漏风险、无附件写入 IO 失败场景（现有错误 #13 删除）、无需在 `finally` 清理；并发时每次发送独立 `MimeBodyPart`。
- 代价：附件字节在堆内做 Base64 编码（JavaMail 内部以流方式写出，不会额外整份复制为字符串）；对超大附件（数十 MB）会占用堆，属业务侧需评估的边界（与现有「写入磁盘再读回」相比，省了磁盘 IO、增了内存占用，文档声明）。
- 附件内容类型固定 `application/octet-stream`，不做扩展名猜类型、不支持内嵌图片/`cid`（保持最小能力，不新增配置）。

### 8.9 D9：依赖探测 `EmailDeps`

- 唯一 `Class.forName` 点：`EmailDeps` 依次探测 `javax.mail.Session` 与 `javax.activation.DataHandler`（第二参 `false`，不初始化）；捕获 `ClassNotFoundException` / `LinkageError` → `EmailErrors.dependencyMissing()`（新 #9，消息含坐标与引入提示）。
- 时机：`EmailPlugin.start()` 第一步，启动即失败，不把 `NoClassDefFoundError` 留给首次发送。
- 保留包级 `requireMail(ClassLoader)` 钩子供测试与 demo 注入隔离 ClassLoader 模拟依赖缺失（不进入公共面）。
- 说明：Java SE 8 已含 `javax.activation`，但 JDK 11+ 不含；同时探测两者可覆盖「JDK 11+ 且消费方排除了 activation」的场景。

### 8.10 D10：保留 `@Inject EmailClient` 与动态代理

- 生态提供两种取用方式：静态门面 `EmailKit` 与 `@Inject` 注入。`EmailPlugin.start()` 把 `DefaultEmailClientProxy` 注册为 `EmailClient` 单例（类级双检，进程内只注册一次，因框架 `addSingletonObject` 不幂等且无注销 API）。
- `DefaultEmailClientProxy` 不缓存客户端，每次 `send` / `channelName` 经 `EmailChannelManager.defaultClient()` 现取；保证 `stop() → start()` 后注入字段自动指向新配置，且 `stop()` 后调用立即失败。
- 被否决：直接把 `SmtpEmailClient` 实例注册为单例——`stop() → start()` 换配置后旧实例仍会被注入字段持有并可用（若去掉 `isStarted` 检查则会静默用旧账号发送）；保留代理成本约 40 行，收益是状态正确。

### 8.11 D11：TLS 三模式与主机名校验

- `tls` 三值映射见 §5.1；新增 `starttls`（`mail.smtp.starttls.enable=true` + `mail.smtp.starttls.required=true`），覆盖 587 端口主流服务商；`none` 仅建议本地/内网中继。
- `mail.smtp.ssl.checkserveridentity`：JavaMail 1.6.2 `SocketFetcher` 源码默认值为 `false`（`PropUtil.getBooleanProperty(props, prefix + ".ssl.checkserveridentity", false)`）；重设计在 `tls != none` 时显式设为 `true`，避免默认不校验服务器主机名。此默认比现有实现更严格（自签/主机名不匹配证书将失败），属需确认的决策项之一。
- 证书信任链仍由 JDK 默认 truststore 负责，模块不提供信任所有证书或自定义信任库的开关（与现有「不做例外放行」口径一致）。

### 8.12 D12：测试注入点与离线可测

- 把现有「mock sms4j `MailClient`」替换为「捕获 `MimeMessage` 的传输函数」：`SmtpEmailClient` 内嵌 `public interface Transport { void send(MimeMessage message) throws MessagingException; }`（位于 `internal.smtp`，非公共面）；默认实现调用 `javax.mail.Transport.send(message)`；`SmtpClientFactory` 提供包级 `setTransport(Transport)`（传 `null` 恢复默认），由 `src/test/.../internal/smtp/TestHooks` 桥接给测试与 demo。
- 收益：测试/示例构造一个 `FakeMailTransport` 即可离线验证真实 MIME 结构（收件人、抄送/密送、主题 UTF-8 编码、`multipart/alternative` 顺序、`multipart/mixed`、附件字节与文件名），比现有「只能断言传给 sms4j 的字段」更可验证；也可通过抛不同 `MessagingException` 子类覆盖 #11/#12 分类。注入时机：`EmailPlugin.start()` 之前。
- 约束：所有单测零外网；每个测试类 `@After` 调 `EmailChannelManager.clear()` 与 `TestHooks.resetTransport()`；不开启 surefire 并行。

### 8.13 D13：版本与兼容

- `1.0.0-SNAPSHOT` 尚未发布，按根 `AGENTS.md` 版本纪律不升位；本次属破坏性重构（公共面 / 配置键 / 异常消息集均变化），需在提交说明中写明兼容性影响，并在任务中同步文档/示例。
- 不保留旧 API 的过渡层/重载（避免双份公共面）；若未来已发布版本再演进，按语义化版本与弃用策略处理。

---

## 九、与现有实现逐维度对比

### 9.1 规模与静态统计

| 维度 | 现有（实测） | 重设计（预估） | 变化 |
| --- | ---: | ---: | --- |
| 主源码文件数 | 16 | 13 | -3 |
| 主源码行数 | 1678 | 约 1150 | 约 -31% |
| 根包公共类型 | 5 | 4 | -1（删 `MailResult`） |
| 根包公共成员（方法+构造器） | 31 | 24 | -7（删 `MailResult` 2、模板相关 5） |
| 根包 LOC | 496 | 约 336 | 约 -32% |
| `aifei` 层文件 / LOC | 2 / 276 | 2 / 约 220 | 约 -20% |
| `internal` 层文件 / LOC | 4 / 369 | 3 / 约 257 | 文件 -1、约 -30% |
| `internal.smtp` 文件 / LOC | 5 / 537 | 4 / 约 335 | 文件 -1、约 -38% |
| 内部层数（包） | 4（根 / aifei / internal / internal.smtp） | 4（同） | 不变 |
| 配置键（每实例） | 10 | 7 | -3 |
| 全局配置键 | 1（`email.channelNames`） | 1（`email.default-channel`） | 数量不变、语义反转 |
| 每实例必填键 | 5 | 2（+1 条件：`password`） | -3 |
| 异常消息数 | 16（15 表内 + 表外 `propNull`） | 12 | -4 |
| 非测试依赖件数（`dependency:tree`） | 13（aifei + 3 sms4j + 5 hutool + javax.mail + 2 activation + slf4j-api） | 3（aifei + javax.mail + activation） | -10（-77%） |
| 测试依赖件数（含传递） | 2（junit + hamcrest） | 2（junit + hamcrest） | 不变 |
| 测试用例数 | 83（7 个测试类 + 5 个支持类，2554 行） | 预估约 65（7 个测试类 + 3 个支持类 + 1 个同包桥接，约 1500 行） | 场景减少（模板/临时文件/构建包装/重试）与新增（tls/端口/未知键/默认通道/地址）相抵 |
| 文档行数（5 件） | 1797 | 重写后预计明显下降（T07） | — |
| 发送调用链深度（公开入口→`Transport.send`） | 约 8–9 跳（`MailKit`→`Manager`→`SmtpMailSender`→`SmtpMappers`→sms4j `MailService`→`messageBuild`→`Transport`） | 约 5 跳（`EmailKit`→`Manager`→`SmtpEmailClient`→内容组装→`Transport`） | 少 3–4 跳；@Inject 代理路径各多 1 跳 |
| 装配入口调用的关键步骤/方法 | 6 个调用点（`requireSms4j` / `load` / `create` / `register` / `registerDefault` / 单例注册） | 7 个（`requireMail` / `load` / `defaultChannel` / `create` / `register` / `registerDefault` / 单例注册） | +1（默认通道解析），换来通道同构与无 `__MAIN__` 特例 |
| 内部可变/临时状态 | 注册表 + 状态 + 临时文件清单（每次调用） | 注册表 + 状态（无临时文件） | 移除本次调用级临时状态 |
| 并发正确性 | sms4j 单实例共享并改写同一 `MimeMessage`（实测源码），并发发送有数据竞争；模块文档称「sms4j 保证线程安全」不成立 | 每次发送新建 `MimeMessage`；`Session` 共享只读；无共享可变发送状态 | 修复 |
| HTML 内容保真 | 现有模板/HTML 经 sms4j 按行读取并用 `\r\n` 重拼、平台默认编码（`HtmlUtil` 源码实测） | 原样字符串以 UTF-8 `text/html` 发送 | 修复 |
| 附件处理 | `byte[]` 写临时文件 → sms4j 以 `FileDataSource` 读 → `finally` 删除；依赖可写 `java.io.tmpdir` | `ByteArrayDataSource` 内存直传，无磁盘 IO | 改进（代价：堆内存占用） |
| 发送正文 multipart 顺序 | sms4j 先加 html 再加 text 到 `alternative`（不符合「最简单在前」惯例） | 先 `text/plain` 后 `text/html` | 改进 |
| 重试 | 配置存在但默认关闭；sms4j 内部 sleep 重试 | 无重试、无相关配置 | 简化（能力移除） |
| 功能覆盖 | 模板/临时文件/重试键/`is-auth`/`__MAIN__` | 删除；新增 `tls=starttls`、严格未知键校验、`checkserveridentity`、端口范围校验 | 见 §9.2 |

### 9.2 能力矩阵（逐项可核对）

| 能力 | 现有 | 重设计 | 状态 |
| --- | --- | --- | --- |
| 纯文本正文 | `body(...)` | `body(...)` | 保留 |
| HTML 内容 | `htmlContent(...)` | `html(...)` 改名 | 保留（改名） |
| HTML 模板 + `#{变量名}` | `htmlTemplateName` + `templateVariables` + TCCL 读 classpath `template/` | 不提供（业务侧渲染后传 `html`） | **删除（需裁决）** |
| 收件人多个 / 抄送 / 密送 | `to/cc/bcc(String...)` | 同名 | 保留 |
| 附件 `byte[]` | 写临时文件再交给内核，发送后清理 | `ByteArrayDataSource` 内存直传 | 改进（不再依赖磁盘） |
| 多 SMTP 账号 | 根级主实例 + `channelNames` + `__MAIN__` | 全命名块自动发现 + `default-channel` | 改进（模型统一；配置破坏性变更） |
| 默认通道 / `@Inject MailClient` | `MailKit.defaultClient()` / 注入代理 | `EmailKit.use()` / 注入 `EmailClient` 代理 | 保留（入口改名对齐约定） |
| 按名取通道 | `MailKit.use(name)` / `channels()` | `EmailKit.use(name)` / `channels()` | 保留 |
| 发送返回结果 | `MailResult(channelName)` | 无返回值（`channelName()` 仍可查） | 删除（D4，需确认） |
| 同步发送 / 非受检统一异常 / 保留 cause | 有 | 有 | 保留 |
| 消息不含第三方类名 | `causeMessage` 下沉最深层 | 同策略 | 保留 |
| 依赖缺失启动即失败 | `sms4j-Email-core` 探测 | `javax.mail` + `javax.activation` 探测 | 保留（坐标变更） |
| 未知配置键 | 忽略（设计文档列为未做增强） | 启动失败并给出键名/原值 | 新增严格校验 |
| SSL 开关 | `is-ssl=true/false`（仅隐式 TLS / 明文） | `tls=ssl/starttls/none`，`starttls` 强制升级 | 改进（新增 STARTTLS） |
| 认证开关 | `is-auth` + 必填 `username/password` | `username` 是否填写自动推导；无用户名即不认证 | 简化 |
| 重试配置 | `retry-interval` / `max-retries`（默认 0） | 无 | 删除 |
| 端口校验 | 仅要求非空 | 整数 1–65535 | 新增校验 |
| 证书主机名校验 | 未显式设置（JavaMail 默认 false） | `tls != none` 时显式 `true` | 改进（需确认） |
| 连接/读超时 | 未设置（JavaMail 默认 `-1` 无限等待） | 同样未设置（列为待决） | 保留现状 |
| 零存储 / 零日志绑定 / 零线程池 | 有 | 有 | 保留 |
| 架构门禁 14 例 | 有 | 重写仍 14 例 | 保留（同步调整断言对象） |
| 本地演示工程 | `aifei-email-demo`（mock sms4j 客户端、模板场景） | 改造：mock `Transport` 捕获 `MimeMessage`、去模板场景、配置键迁移 | 保留（改造） |

### 9.3 迁移成本

| 受影响范围 | 文件 / 规模 | 说明 |
| --- | --- | --- |
| `aifei-email` 主源码 | 13 个文件（其中 4 个新建/重写、4 个删除、其余 5 个重写） | 按 T02–T05 实施；约 1150 行新代码 |
| `aifei-email` 测试 | 7 个测试类重写 + `TestHooks` 保留改桥接 + 3 个支持类重写/删除 + 删除 `src/test/resources/template/notice.html` | 约 65 例；门禁 14 例同步改写 |
| 模块文档 | `README.md` / `docs/design.md` / `docs/prd.md` / `docs/testing.md` / `AGENTS.md`（现 1797 行）全部按新设计重写 | 含极简三处内容与准则链接 |
| 示例工程 | `aifei-email-demo`：`pom.xml`、`app-config.txt`、`DemoConfigBridge`、`DemoMailMockBridge`、`MockMailInstaller`、`MockSms4jMailClient`（删除/替换）、`EmailDemoService`、前端 `index.html` / `email-demo.js` / `email-demo.css`、`README.md` | 去模板场景、配置键迁移、mock 改为捕获 `MimeMessage`；端口 18190 不变 |
| 根工程 | `pom.xml`（BOM 增 `com.sun.mail:javax.mail`，可删 `sms4j-Email-core` 条目）、`AGENTS.md`（许可证留痕条目、若需记录依赖变更）、根 `README.md` 模块总览描述 | 属于跨模块改动，需随 T01/T07 同步 |
| 版本号 | 保持 `1.0.0-SNAPSHOT` | 未发布，无冻结契约；提交说明标明破坏性影响 |
| 迁移劳动量粗估 | 主源码 1–1.5 人日；测试 1–1.5 人日；文档 0.5–1 人日；demo 0.5 人日 | 合计约 3–4.5 人日（不含用户裁决等待） |

---

## 十、保留 / 删除 / 新增清单

### 10.1 保留（概念与能力）

- 装配形态：`EmailPlugin(Prop)`、`Plugin.start()/stop()` 幂等、失败回滚、`AopKit.addSingletonObject` 注册单例（类级双检）。
- 门面形态：`EmailClient` 接口、`EmailKit` 静态有状态门面、`EmailException` 唯一异常、`EmailMessage` 不可变值对象 + Builder。
- 能力：纯文本、HTML 内容、多收件人、抄送、密送、附件字节、多 SMTP 账号、默认通道 + `@Inject`、同步发送、依赖探测启动即失败、`cause` 保留、消息不含第三方类名。
- 纪律：零存储、零日志绑定、零线程池、Java 8、公共面零第三方/框架类型、第三方 `optional`/`provided`、唯一定义点、架构门禁、文档五件套与极简三处。

### 10.2 删除

| 删除项 | 类别 | 原因 |
| --- | --- | --- |
| `MailResult` 类型及 `send` 返回值 | 公共类型 | D4 |
| `htmlTemplateName` / `templateVariables` / `templateVariable` 及模板加载 | 公共 API + 能力 | D5 |
| `org.dromara.sms4j:sms4j-Email-core:3.3.6` 及 5 个 hutool、slf4j-api、`com.sun.activation` 传递件 | 依赖 | D1 |
| `MailChannelConfig`、`MappedMessage`、`SmtpMappers` | 内部类型 | 无临时文件/无 loose Map/无模板映射 |
| `SmtpMailSender` | 内部类型 | 更名重写为 `SmtpEmailClient` |
| `email.channelNames`、`__MAIN__` | 配置/概念 | D3 |
| `is-auth`、`retry-interval`、`max-retries` | 配置 | D2/D6 |
| `is-ssl`（布尔） | 配置 | 由 `tls` 三值取代（D11） |
| 异常消息 #12/#13/#14/#15 及 `invalidInteger` 独立消息 | 失败模型 | 对应能力移除或合并 |
| 临时文件写入/清理、`java.io.tmpdir` 依赖 | 运行时行为 | D8 |
| 测试用 `MockSms4jMailClient` / `RecordingClientFactory` / 模板资源 | 测试资产 | 替换为 `FakeMailTransport` 捕获 `MimeMessage` |

### 10.3 新增

| 新增项 | 类别 | 说明 |
| --- | --- | --- |
| `email.<name>.tls`（`ssl`/`starttls`/`none`） | 配置 | 新增 STARTTLS；默认 `ssl` |
| `email.default-channel` | 配置 | 多通道默认通道声明 |
| `email.<name>.<option>` 严格键形状与 7 项白名单校验 | 行为 | 未知键启动失败（D7） |
| `port` 范围校验（1–65535） | 行为 | 启动即失败 |
| `mail.smtp.ssl.checkserveridentity=true`（`tls != none`） | 行为（需确认） | 安全默认（D11） |
| `EmailErrors.invalidAddress`（新 #10） | 失败模型 | `from` 与收件人地址非法 |
| `SmtpAccount`（含嵌套 `Tls` 枚举） | 内部类型 | 强类型配置载体 |
| `SmtpEmailClient.Transport` 嵌套接口 + `SmtpClientFactory.setTransport` | 测试注入点 | 替换 sms4j mock（D12） |
| `EmailKit.use()`（无参） | 公共入口 | 对齐根命名约定，取代 `defaultClient()` |
| 无 `get` 前缀的值对象访问器（`to()` 等） | 公共风格 | 对齐根约定 |
| `com.sun.mail:javax.mail:1.6.2`（optional）直接依赖 | 依赖 | D1/D2 |

### 10.4 名称映射（现有 → 重设计）

| 现有 | 重设计 |
| --- | --- |
| `MailClient` | `EmailClient` |
| `MailKit` | `EmailKit` |
| `MailMessage` | `EmailMessage` |
| `MailException` | `EmailException` |
| `MailResult` / `MailResult.getChannelName()` | 删除；需要时用 `EmailClient.channelName()` |
| `MailKit.defaultClient()` | `EmailKit.use()` |
| `MailKit.send(message)`（返回 `MailResult`） | `EmailKit.send(message)`（返回 `void`） |
| `MailMessage.getTo()/getCc()/getBcc()/getSubject()/getBody()/getHtmlContent()/getAttachments()` | `to()/cc()/bcc()/subject()/body()/html()/attachments()`（`EmailMessage`） |
| `MailMessage.Builder.htmlContent(...)` | `EmailMessage.Builder.html(...)` |
| `MailMessage.Builder.htmlTemplateName(...)` / `templateVariable(s)` | 删除 |
| `email.<prefix>smtp-server` | `email.<name>.host` |
| `email.<prefix>from-address` | `email.<name>.from` |
| `email.<prefix>is-ssl` | `email.<name>.tls` |
| `email.<prefix>is-auth` | 删除（由 `username` 推导） |
| `email.<prefix>retry-interval` / `max-retries` | 删除 |
| `email.channelNames` | `email.default-channel`（且通道由键发现） |
| `__MAIN__` | 默认通道名（单通道即该通道名；多通道由 `default-channel` 指定） |
| `internal.MailChannelManager` / `MailErrors` / `DefaultMailClientProxy` / `MailDeps` | `EmailChannelManager` / `EmailErrors` / `DefaultEmailClientProxy` / `EmailDeps` |
| `SmtpMailSender` | `SmtpEmailClient` |

---

## 十一、实施任务列表（有序，含依赖）

> 所有任务均在**用户确认第十二节需裁决事项后**才执行；每个任务完成即运行该模块验证命令，最终 `mvn clean verify` 0 failure / 0 error，主 JAR class major = 52。

| 任务 | 内容 | 涉及文件 | 依赖 | 建议顺序 / 验收 |
| --- | --- | --- | --- | --- |
| **T01** | **项目基础设施**：构建与依赖、许可证留痕、BOM、门禁前置 | `aifei-email/pom.xml`（`sms4j-Email-core` → `com.sun.mail:javax.mail` optional）；根 `pom.xml`（BOM 增/删条目）；根 `AGENTS.md`（许可证留痕更新）；`aifei-email/LICENSE`；`aifei-email/NOTICE` | — | 先做；`mvn -o dependency:tree` 只出现 aifei(provided) / javax.mail(optional) / activation / junit / hamcrest；`javap` 抽查 jar 结构 |
| **T02** | **根包公共面**：4 个公共类型重写并更名（`Mail*` → `Email*`；含不可变副本、字节克隆、构建期校验、无 `get` 访问器、`javadoc` 全标签） | `src/main/java/cn/hg/aifei/email/EmailClient.java`、`EmailKit.java`、`EmailMessage.java`、`EmailException.java`（删除 `MailClient.java`、`MailKit.java`、`MailMessage.java`、`MailException.java`、`MailResult.java`） | T01 | 依赖 T01；`EmailKit` 引用 `internal.EmailChannelManager`，故与 T03 同批完成后 `mvn -o -q compile` 全绿 |
| **T03** | **内部注册表、异常与注入代理**：`EmailChannelManager`（ConcurrentHashMap + volatile 状态）、`EmailErrors`（12 条消息唯一构造点）、`DefaultEmailClientProxy`（现取默认通道） | `internal/EmailChannelManager.java`、`internal/EmailErrors.java`、`internal/DefaultEmailClientProxy.java`（删除 `internal/MailChannelManager.java`、`internal/MailErrors.java`、`internal/DefaultMailClientProxy.java`、`internal/MailChannelConfig.java`） | T02 | 依赖 T02；`mvn -o -q compile` 通过（此时 `EmailKit` 可编译） |
| **T04** | **SMTP 适配层**：依赖探测、强类型配置值对象、客户端工厂（Properties/Authenticator/Session/from 解析 + `Transport` 注入点）、`SmtpEmailClient`（MIME 组装、异常分类、状态检查） | `internal/smtp/EmailDeps.java`、`SmtpAccount.java`、`SmtpClientFactory.java`、`SmtpEmailClient.java`（删除 `internal/smtp/MailDeps.java`、`MappedMessage.java`、`SmtpMappers.java`、`SmtpMailSender.java`） | T03 | 依赖 T03；`mvn -o -q compile` 通过；可在 JDK 8 跑最小探针验证 MIME 结构（同 §8.1） |
| **T05** | **接入层装配与配置**：`EmailConfigLoader`（键排序、发现、严格校验、强类型 `SmtpAccount`、默认通道）、`EmailPlugin`（探测→加载→默认→建客户端登记→置位→单例双检；失败清空） | `aifei/EmailConfigLoader.java`、`aifei/EmailPlugin.java` | T04 | 依赖 T04；`mvn -o -q compile` 全绿；手工 smoke：合法/非法配置启动行为 |
| **T06** | **架构门禁与测试**：重写 7 个测试类（14 例门禁 + 发送契约 + 生命周期 + 配置校验 + 依赖缺失 + 异常契约 + 公共面契约）；替换测试支持类 | `src/test/java/cn/hg/aifei/email/ArchitectureBoundaryTest.java`、`ConfigValidationTest.java`、`DependencyMissingTest.java`、`ExceptionContractTest.java`、`PluginLifecycleTest.java`、`PublicApiContractTest.java`、`SendContractTest.java`、`support/FakeMailTransport.java`、`support/IsolatedClassLoaders.java`、`support/TestProps.java`、`internal/smtp/TestHooks.java`（删除 `support/MockSms4jMailClient.java`、`support/RecordingClientFactory.java`、`src/test/resources/template/notice.html`） | T05 | 依赖 T05；`mvn clean verify` 0/0；门禁 14 例全绿；测试零外网 |
| **T07** | **模块文档与根文档同步**：按新设计重写五件套（含 README 7 节结构、极简三处内容、例外/许可证说明、配置/异常表）；更新根 `README.md` 模块总览描述 | `aifei-email/README.md`、`docs/design.md`、`docs/prd.md`、`docs/testing.md`、`AGENTS.md`、根 `README.md` | T05（建议 T06 完成后同步测试数字） | 依赖 T05/T06；文档与实现、测试一致；链接 `../../docs/极简设计准则.md` |
| **T08** | **示例工程改造**：依赖切换、配置键迁移、mock 由 sms4j 客户端改为 `Transport` 捕获 `MimeMessage`、去掉模板场景、端点/前端文案更新；保持端口 18190 与启停脚本 | `aifei-email-demo/pom.xml`、`src/main/resources/app-config.txt`、`src/main/java/cn/hg/aifei/email/aifei/DemoConfigBridge.java`、`src/main/java/cn/hg/aifei/email/internal/smtp/DemoMailMockBridge.java`、`src/main/java/cn/hg/aifei/email/demo/mock/MockMailInstaller.java`、`src/main/java/cn/hg/aifei/email/demo/mock/MockSms4jMailClient.java`（删除/替换为传输捕获实现）、`src/main/java/cn/hg/aifei/email/demo/service/EmailDemoService.java`、`src/main/webapp/view/email/index.html`、`src/main/webapp/assets/js/email-demo.js`、`src/main/webapp/assets/css/email-demo.css`、`aifei-email-demo/README.md` | T05、T06 | 依赖 T05/T06；`start-demo.bat` 启动后 `/email/demo/page` 可完成「发送 → 切换通道 → 查看捕获 MIME（收件人/主题/附件名）」闭环，零外网 |

> 任务与文件归属核对：T02 拥有 4 个主源码文件；T03 拥有 3 个；T04 拥有 4 个；T05 拥有 2 个；合计 13 个主源码文件与 §4.2 清单逐一对应，无遗漏、无重复。

---

## 十二、风险、未决问题与需用户裁决事项

### 12.1 需用户裁决（实施前必须确认）

| # | 事项 | 建议 | 影响 / 备选 |
| --- | --- | --- | --- |
| 1 | **内核切换**：`sms4j-Email-core:3.3.6` → 直接 `com.sun.mail:javax.mail:1.6.2`（`optional`），同步更新根 `AGENTS.md` 许可证留痕与 BOM | 同意切换（D1 实证：依赖 13→3、修复共享 `MimeMessage` 并发缺陷、去临时文件与 HTML 重排） | 若不同意：保留 sms4j 则至少需按 §8.1 证据修复并发问题（加锁或每次重建客户端），且临时文件/模板相关场景继续保留；本提案的多数简化无法成立 |
| 2 | **删除 HTML 模板能力**（`htmlTemplateName` / `templateVariables`，PRD R-01 原文包含） | 同意删除；业务侧渲染 HTML 后传 `html(...)` | 若必须保留：需追加设计（自研 classpath 加载 + `#{key}` 替换，或继续依赖第三方）、新增错误消息与测试，公共面与 LOC 回升；建议不要塞回发送门面 |
| 3 | **公共面破坏性调整**：类型名 `Mail*` → `Email*`（`MailClient`/`MailKit`/`MailMessage`/`MailException` 及内部 `Mail*`、`SmtpMailSender`）；根包 5 → 4（删除 `MailResult`，`send` 返回 `void`）；`defaultClient()` → `use()`；访问器 `getXxx` → 无前缀 | 同意（模块未发布；对齐根命名约定与 `Sms*`/`Oss*`/`Http*` 生态惯例） | 若保留 `Mail*` 旧名：与模块名 `email` 及 `EmailPlugin` 割裂，且公共面仍是 5 类型；若仅保留 `MailResult`：多一层包装、无调用必要性 |
| 4 | **配置键重构**：`email.<name>.*` 全命名 + 键发现 + `default-channel`；键集 10 → 7；未知键启动失败 | 同意（与 `aifei-sms` / `aifei-oss` 同构） | 若坚持现有「根级主实例 + `channelNames` + `__MAIN__`」：需保留 `__MAIN__` 哨兵与两套身份；旧配置文件可沿用但失去对称性 |
| 5 | **TLS 安全默认**：`tls != none` 时设置 `mail.smtp.ssl.checkserveridentity=true`；`starttls` 设为 required | 同意开启主机名校验 | 若不同意：保持 JavaMail 默认（不校验主机名），文档注明；自签/主机名不匹配证书场景兼容性更高但安全性更低 |
| 6 | **许可证留痕变更**：根 `AGENTS.md` / 模块 `LICENSE` / `NOTICE` / `README.md` 的第三方声明从「sms4j 传递 javax.mail」改为「直接依赖 javax.mail + 传递 activation」 | 同意（CDDL 1.1 + GPL 2.0 with CPE 豁免结论不变，仅主次与坐标表述变化） | 若不确认：需先由法务/主理人复核直接依赖 `com.sun.mail:javax.mail` 的声明方式；T01 阻塞 |

### 12.2 非阻塞待明确（可在实施中记录进 design.md）

- **连接 / 读取超时**：JavaMail 默认 `mail.smtp.connectiontimeout` / `mail.smtp.timeout` 为 `-1`（无限等待，源码实测），与现有实现相同；本提案不新增超时配置键（避免多概念），但生产环境存在线程被慢 SMTP 长时间占用风险。若需要，后续以 `email.<name>.timeout-seconds` 另过设计决策。
- **`from` 单键与显示名**：`from` 仅接受裸地址，显示名走 `nick-name`；不解析 `"昵称 <地址>"` 形式（避免地址解析歧义与中文引号转义问题）。
- **附件内存占用**：超大附件（数十 MB）以堆内存承载并 Base64 编码；文档在「注意事项」声明，不做分块/阈值（不新增配置）。
- **附件内容类型**：固定 `application/octet-stream`；不按扩展名推断 MIME 类型，不支持内嵌图片 / `cid`。
- **SMTPUTF8**：非 ASCII 地址是否支持取决于 JavaMail 1.6.2 与服务器能力，本模块不承诺；主题与显示名以 UTF-8 RFC 2047 编码（探针已实测）。
- **BOM 中 `sms4j-Email-core` 条目**：除本模块与示例工程 `aifei-email-demo` 外无其它库模块引用，建议 T01 一并移除（同时同步根 README/计划文档中的依赖描述）以避免误引；保留也不影响构建（仅元数据条目）。
- **`EmailConfigLoader` 可见性**：保留 `public final class` + 包级方法（与现有形态一致），demo 经同包 `DemoConfigBridge` 调用以便 `/config-error` 只做解析不污染注册表；属非承诺构件。
- **行为边界**：无收信（IMAP/POP3）、无退信/打开追踪、无异步与线程池、无发送记录持久化、无内容审核、无病毒扫描、无负载均衡/故障切换、无模板引擎——与现有设计边界一致，重设计不扩张。
- **失败回滚与诊断**：`EmailChannelManager` 是进程内静态状态，测试/示例必须 `@After` 清理；这是现有约定延续，不新增。

### 12.3 主要风险与缓解

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| 自研 MIME 组装的边界情况（无正文、仅附件、仅 HTML、多收件人、特殊文件名） | 发送结果不符合预期 | T04 用最小探针与 T06 捕获 `MimeMessage` 断言结构；覆盖空正文/仅附件/仅 HTML/双正文用例；`from`/收件人解析失败有独立消息 |
| 删除模板/结果/旧配置带来业务侧改造成本 | 调用方需改代码（模块未发布，影响有限） | 第十二节先裁决；README 与 demo 给出新写法；迁移表见 §5.3 / §10.4 |
| 直接依赖 `javax.mail` 的许可证与分发口径 | 发布阻塞 | 复用已接受的 CPE 豁免结论；T01 同步三处声明与根登记，主理人确认 |
| 主机名校验开启导致部分内网/自签证书失败 | 存量部署发送失败 | 明确决策项 #5；文档写明处理方式（正确配置证书/主机名，模块不做例外放行） |
| 同步发送阻塞业务线程 | 接口延迟 | 与现有口径一致（库模块不建线程池）；README 注明业务侧自行异步化 |
| 测试静态状态串扰 | 测试随机失败 | 延续 `@After` 清理注册表与重置 `Transport`；禁止并行 surefire |

---

*本提案遵循 [docs/极简设计准则.md](../../docs/极简设计准则.md) 的极简设计原则；所有数字与实证均针对当前仓库基线，实施后需以新实现重新统计并同步 `docs/design.md` 与 `docs/testing.md`。*
