# aifei-email 设计文档

> **坐标与基线**：`io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT`（`packaging=jar`）；根包 `cn.hg.aifei.email`；接入层 `cn.hg.aifei.email.aifei`；适配层 `cn.hg.aifei.email.internal`（含 `internal.smtp` 子包，无 `spi` 包）；**Java 8**（语法与 API 双约束，主 JAR class major = 52）；`cn.aifei:aifei:1.1.2` 为 `provided`，邮件内核 `com.sun.mail:javax.mail:1.6.2` 为 `optional`。
>
> **技术路线**：基于 **JavaMail（`com.sun.mail:javax.mail:1.6.2`）** 直接实现 SMTP 发送：`Session` + `MimeMessage` 组装 + `javax.mail.Transport.send`，全部 JavaMail / 激活框架类型只出现在 `internal.smtp` 适配子包；不引任何 starter / solon 插件，不引模板引擎、不引日志绑定。
>
> **许可证**：直接依赖 `com.sun.mail:javax.mail:1.6.2` 与其传递依赖 `javax.activation:activation:1.1` 为 CDDL + GPL with Classpath Exception，法务结论与登记依据见 §10。

---

## 1. 模块定位与设计原则

### 1.1 定位

aifei 生态有 `aifei-sms` 覆盖短信通道，但**出站邮件通道缺位**：业务各自裸用 JavaMail / Spring Mail / 厂商 SDK 发邮件，SMTP 配置、附件拼装、多账号切换各写各的，换 SMTP 服务器即重写发送代码。本模块补齐**统一出站邮件通道**：一套接口封装 SMTP 邮件发送（纯文本 / HTML / 多收件人 / 抄送密送 / 附件字节），多 SMTP 通道按名切换，换服务器只改 `email.*` 配置。

| # | 能力 | 落地方式 |
| --- | --- | --- |
| 1 | **统一发送门面** | `EmailClient.send(EmailMessage)`（`EmailKit` 静态门面同能力）：收件人 / 抄送 / 密送 / 主题 / 纯文本 / HTML / 附件字节，一次同步发送（§5.3） |
| 2 | **多 SMTP 通道切换** | 通道由 `email.<name>.*` 配置块发现，`email.default-channel` 指定默认通道；默认通道可 `@Inject EmailClient`，命名通道经 `EmailKit.use(name)`（§4） |
| 3 | **类型隔离** | `javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` 只在 `internal.smtp`；公共面零第三方 / 零框架类型（§2） |
| 4 | **依赖安全网** | 内核为 `optional`，缺失时 `EmailPlugin.start()` 即抛可读 `EmailException`（含坐标与引入提示），不裸抛 `NoClassDefFoundError`（§5.5） |

### 1.2 技术路线：基于 JavaMail 直接实现（非自研协议）

本模块**不自行实现 SMTP 协议**，发送链路的连接、认证、TLS 升级与投递由 JavaMail 完成；本模块只做四件事：

1. **装配**：实现 aifei `Plugin`，`start()` 探测内核 → 校验 `email.*` 配置 → 逐通道经 `SmtpClientFactory.create` 构建 `SmtpEmailClient` 并登记到 `EmailChannelManager`（§5.2）。
2. **配置收敛**：键名、选项白名单、默认值与校验规则集中在 `aifei.EmailConfigLoader`（§4）。
3. **MIME 组装**：每次发送新建 `MimeMessage`，按「正文 → 附件」组装 multipart，附件字节经内存 `ByteArrayDataSource` 直传，不落盘（§5.3）。
4. **统一异常**：JavaMail 的 `MessagingException` 按异常链分类为 SMTP 错误 / 网络错误，统一收敛 `EmailException` 并保留 cause（§5.6）。

> **附件不落盘**：与「写临时文件再清理」的做法相比，内存数据源没有文件系统依赖、没有清理路径、没有并发清单，容器 / 云函数同样可用。

### 1.3 设计原则（硬约束）

| # | 原则 | 内容 |
| --- | --- | --- |
| 1 | **根包 `cn.hg.aifei.email` 精确 4 个公共类型** | `EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`；不得增删、不得改名；变更须先改本文 §3 与 §3.5 名单 |
| 2 | **公共签名零第三方、零框架类型** | 只用 JDK 类型 + 本模块类型；不出现 `javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` / `cn.aifei.*` |
| 3 | **JavaMail 唯一内核** | `com.sun.mail:javax.mail:1.6.2` 为 `optional`；禁 starter / solon 插件；只由 `internal.smtp` 引用；不出现第二套 SMTP 协议实现 |
| 4 | **唯一定义点** | 配置键名与校验、异常消息措辞、依赖探测、SMTP 会话构建、MIME 组装各只有一处实现（§5.1） |
| 5 | **零存储 / 零日志绑定** | `src/main/java` 禁 `import java.sql.` / `io.undertow.` / `org.slf4j.`；pom 不声明日志绑定实现 |
| 6 | **同步发送** | 公共面只提供同步发送（`send` 返回 `void`，阻塞至 SMTP 返回），不暴露异步 API、不自带线程池 |
| 7 | **Java 8 双约束** | 语法与 API 均限 Java 8，主 JAR class major = 52 |

> 第 1、2、3、4、5、7 条由架构门禁 `ArchitectureBoundaryTest`（§6）强制，**不得放宽或绕过**。

### 1.4 当前版本不做清单（能力边界）

| 不做项 | 边界说明 |
| --- | --- |
| HTML 模板机制 / 模板引擎 | 不做占位符替换、不读模板文件、不引 FreeMarker / Thymeleaf；HTML 由消费方渲染成完整字符串后经 `html(...)` 传入 |
| IMAP / POP3 收信 | 属入站邮件范畴，本模块只做出站发送 |
| 退信 / 打开点击追踪 | 需收信或厂商 webhook，不做；不设回执 / 退信监听 SPI |
| 异步发送 API / 内置线程池 | 公共面只同步；异步由消费方包装 |
| 失败自动重试 | 不重试、不在公共面暴露重试参数；重试由消费方显式决策 |
| 发送记录持久化 | 零存储；落库由消费方承担 |
| 内容审核 / 敏感词 / 附件病毒扫描 | 由消费方调用前自行处理 |
| 批量群发优化 / 多 SMTP 负载均衡 / 故障切换 | 只做「按配置指定的通道发送」，不做连接复用、权重路由与 failover |
| 厂商 HTTP API 通道（SendGrid / SES 等） | 唯一通道实现为 SMTP，不设 `spi` 包与通道扩展 SPI |
| APP 推送 | 属其它通道范畴 |

---

## 2. 架构分层与包边界

### 2.1 包结构

```text
cn.hg.aifei.email                    根包：4 公共类型（发送门面 / 静态门面 / 消息 / 异常），零第三方、零框架类型
cn.hg.aifei.email.aifei              接入层：EmailPlugin / EmailConfigLoader —— 唯一允许引用 cn.aifei.*
cn.hg.aifei.email.internal           适配层：EmailChannelManager / EmailErrors / DefaultEmailClientProxy
   └─ internal.smtp                  唯一允许引用 javax.mail.* / javax.activation.* / com.sun.mail.*
```

主源 13 个文件（约 1730 行）：根包 `EmailClient` 31 / `EmailKit` 63 / `EmailMessage` 279 / `EmailException` 37；接入层 `EmailConfigLoader` 289 / `EmailPlugin` 97；适配层 `EmailChannelManager` 148 / `EmailErrors` 118 / `DefaultEmailClientProxy` 43；`internal.smtp` `EmailDeps` 52 / `SmtpAccount` 127 / `SmtpClientFactory` 139 / `SmtpEmailClient` 309。

### 2.2 依赖方向（单向）

```text
根包             ──→ 纯 JDK + 本模块类型（根包内 + internal.EmailChannelManager / internal.EmailErrors）
aifei 接入包     ──→ 根包 + internal（注册表 / 错误）+ internal.smtp.SmtpAccount / SmtpClientFactory / EmailDeps
                   + cn.aifei.*（Plugin / Prop / AopKit）
internal         ──→ 根包 + JDK；不引用 javax.mail.* / javax.activation.* / com.sun.mail.*
internal.smtp    ──→ 根包 + JDK + javax.mail.* + javax.activation.*（+ internal 的 EmailErrors）；不得引用 cn.aifei.*
禁止：根包出现 javax.mail.* / javax.activation.* / com.sun.mail.* / cn.aifei.*；
      库模块任何 .java 出现 java.sql.* / io.undertow.* / org.slf4j.*；
      internal（除 smtp 子包）出现 javax.mail.* / javax.activation.* / com.sun.mail.*
```

### 2.3 架构门禁映射

| 约束 | 允许位置 | 门禁断言（§6） |
| --- | --- | --- |
| `javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` | 仅 `cn/hg/aifei/email/internal/smtp/` | `javaxMailOnlyInAdapter` |
| 四层 import 白名单（根包 / internal / aifei / internal.smtp 各一张表） | 按层 | `packageDependencyDirection` |
| `cn.aifei.*` | 仅 `cn/hg/aifei/email/aifei/` | `frameworkOnlyInBridgePackage` |
| `java.sql.*` / `io.undertow.*` + pom 无 DB 坐标 | 全模块禁止 | `noSqlOrUndertowInLibrary` |
| `org.slf4j.*` + pom 无日志绑定 | 全模块禁止（含测试） | `noSlf4jBinding` |
| 根包精确 4 类型、文件名集合精确相等、无 `Mail*` 前缀残留 | 根包 | `publicSurfaceExact` |
| 根包源码无第三方 / 框架类型字面量 | 根包 4 文件 | `publicSignaturesNoThirdParty` |
| `Class.forName` 唯一 | 仅 `internal/smtp/EmailDeps.java` | `classForNameOnlyInDeps` |
| 异常消息前缀 `email: ` 唯一 | 仅 `internal/EmailErrors.java` | `errorMessagesOnlyInErrors` |
| Java 8 语法 / API 底线 | 全模块 | `java8Compatibility` |
| pom 无 starter / solon / Spring / 旧内核坐标 | `pom.xml` | `noStarterDependency` |
| 接入构件存在且 `EmailPlugin` 引用 `cn.aifei.*` | `aifei/` | `pluginBridgeContract` |
| `"email.` 前缀字面量与 `email.default-channel` 唯一 | 仅 `aifei/EmailConfigLoader.java` | `configKeysOnlyInLoader` |
| 测试源码零外网 host（仅 `127.0.0.1` / `localhost`） | `src/test/java` | `testSourcesOfflineOnly` |

完整断言清单（14 例）见 §6。

---

## 3. 公共接口契约（根包精确 4 类型）

根包 `cn.hg.aifei.email` **精确 4 个公共类型**，为本节与门禁 `EXPECTED_ROOT_TYPES_SET`（§6）的唯一事实来源。逐字签名如下（`static` 与否、返回类型、参数顺序均不得改动）。所有公共方法**不声明 `throws` 子句**（`EmailException` 为 `RuntimeException`），javadoc 必须写全 `@param` / `@return` / `@throws EmailException`。

### 3.1 `EmailClient`（发送门面接口）

```java
public interface EmailClient {
    void send(EmailMessage message);   // 同步发送，阻塞至 SMTP 返回；失败抛 EmailException
    String channelName();              // 本实例绑定的通道标识，不校验装配状态
}
```

- `send(null)` 抛 `messageNull`；插件未启动或已停止抛 `notStarted`；地址解析失败抛 `invalidAddress`；SMTP / 网络失败按 §5.6。
- 实现无可变共享状态（`SmtpEmailClient` 只持有只读的 `channelName` / `Session` / 发件地址；`DefaultEmailClientProxy` 不持字段），可并发调用，模块不额外加锁。
- 装配入口注册为可 `@Inject` 的单例是 `DefaultEmailClientProxy`（默认通道动态委托，§5.1）；命名通道实例由 `EmailKit.use(name)` 提供。

### 3.2 `EmailKit`（静态门面：`final` + 私有构造 + 全 `static`）

```java
public final class EmailKit {
    public static EmailClient use();                 // 默认通道客户端（EmailChannelManager.defaultClient()）
    public static EmailClient use(String channelName); // 命名通道客户端（通道不存在抛 channelNotFound）
    public static Set<String> channels();            // 已装配通道标识不可变集合（无序，顺序不保证）
    public static void send(EmailMessage message);   // 等价 use().send(message)
}
```

- **有状态门面**：须先 `EmailPlugin.start()`；未装配或已停止时四个方法均抛 `notStarted`（`send` 经 `use()` 间接校验）。
- 只做委托，不持有客户端实例、不缓存状态。

### 3.3 `EmailMessage`（不可变值对象 + 内部 `Builder`）

```java
public final class EmailMessage {
    public static Builder builder();
    public List<String> to();                    // 收件人（不可变副本，至少一个）
    public List<String> cc();                    // 抄送（不可变副本，无则空列表）
    public List<String> bcc();                   // 密送（不可变副本，无则空列表）
    public String subject();                     // 主题（非空白）
    public String body();                        // 纯文本正文，未设置时 null
    public String html();                        // HTML 内容，未设置时 null
    public Map<String, byte[]> attachments();    // 附件「显示名 → 字节副本」，无则空 Map

    public static final class Builder {
        public Builder to(String... addresses);          // 追加收件人，空白项忽略
        public Builder cc(String... addresses);          // 追加抄送，空白项忽略
        public Builder bcc(String... addresses);         // 追加密送，空白项忽略
        public Builder subject(String value);            // 主题
        public Builder body(String value);               // 纯文本正文，可为 null
        public Builder html(String value);               // 完整 HTML 内容，可为 null
        public Builder attachment(String name, byte[] data); // 空白名 / null / 空数组忽略
        public EmailMessage build();                     // 校验并构建不可变对象
    }
}
```

- **访问器无 `get` 前缀**（`to()` / `cc()` / `bcc()` / `subject()` / `body()` / `html()` / `attachments()`），与值对象统一口径一致。
- **构建期校验**（`build()`）：`to` 为空 → `emptyRecipients`；`subject` 为 `null` 或空白 → `blankSubject`。
- **不可变**：`to` / `cc` / `bcc` 复制为不可变列表；`attachment` 入参字节当场 `clone()`；`attachments()` 每次返回字节副本的不可变 Map（外部改动不影响已构建消息）；`body` 与 `html` 可同时设置（双正文，§5.3），都未设时按空正文发送。
- `Builder` 为非线程安全、一次性使用；`EmailMessage` 实例可安全跨线程复用。

### 3.4 `EmailException`（非受检统一异常）

```java
public final class EmailException extends RuntimeException {
    public EmailException(String message);
    public EmailException(String message, Throwable cause);   // 保留底层 cause（SMTP / 网络异常）
}
```

- 所有失败路径的唯一异常出口，消息由 `internal.EmailErrors` 统一构造（§5.6）；消息正文不含第三方类型名；`cause` 保留原始异常以便排障。

### 3.5 公共面精确名单与成员计数

| 包 | 类型 | 数量 | 性质 |
| --- | --- | --- | --- |
| 根包 `cn.hg.aifei.email` | `EmailClient` / `EmailKit` / `EmailMessage`（含内部类 `Builder`）/ `EmailException` | **精确 4** | 公共承诺 API |
| `cn.hg.aifei.email.aifei` | `EmailPlugin` / `EmailConfigLoader` | 2 | 接入构件，非承诺 API，不计数 |
| `cn.hg.aifei.email.internal` | `EmailChannelManager` / `EmailErrors` / `DefaultEmailClientProxy` | 3 | 非承诺实现层 |
| `cn.hg.aifei.email.internal.smtp` | `EmailDeps` / `SmtpAccount`（含枚举 `Tls`）/ `SmtpClientFactory` / `SmtpEmailClient`（含接口 `Transport`） | 4 | 适配层，唯一可引用 JavaMail |

**根包公共成员 24 个**：`EmailClient` 2 + `EmailKit` 4 + `EmailMessage` 7 个访问器 + `EmailMessage.builder()` 1 + `Builder` 8 + `EmailException` 2 个构造器 = 24。

**命名依据**：类型统一 `Email*` 前缀（对齐 `Sms*` / `Oss*` / `Http*` 生态惯例）；`EmailKit` 属 **Kit**（有状态门面，须先装配），不得改名 `EmailUtil`；`EmailClient` 是接口（名词性后缀）；`internal` 注册表按 `XxxChannelManager` 命名（对齐 `SmsChannelManager` / `PayChannelManager`）。

---

## 4. 配置模型（`email.*`）

### 4.1 配置键全集

通道由 `email.<name>.<option>` 键发现（任选项键即声明该通道），选项白名单 **7 项**；另有 1 个默认通道键。

| 键 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- |
| `email.<name>.host` | **是** | — | SMTP 服务器主机 |
| `email.<name>.from` | **是** | — | 发件地址（裸地址；显示名走 `nick-name`） |
| `email.<name>.port` | 否 | `465` | SMTP 端口，整数 1–65535 |
| `email.<name>.tls` | 否 | `ssl` | TLS 模式：`ssl`（隐式 TLS）/ `starttls`（明文连接后强制升级）/ `none`（不加密） |
| `email.<name>.username` | 条件 | — | 认证用户名；空白视为不启用认证 |
| `email.<name>.password` | 条件 | — | 认证密码 / 授权码；**`username` 非空时必填** |
| `email.<name>.nick-name` | 否 | — | 发件人显示名（UTF-8） |
| `email.default-channel` | 多通道必填 | — | 默认通道标识；单通道可缺省（取唯一通道） |

- 通道名 `<name>` 须匹配 `[A-Za-z0-9_-]+`。
- 凭据一律走配置中心 / 环境变量，禁止硬编码；`password` 只经 `Authenticator` 提供，不写入会话属性（§5.4）。
- 非 `email.` 前缀的键与本模块无关，不参与校验。

### 4.2 通道发现与校验规则（唯一定义点 `aifei.EmailConfigLoader`）

**发现阶段**（扫描全部 `email.` 前缀键，按键名排序逐个校验，报错顺序稳定可复现）：

1. 跳过 `email.default-channel`。
2. 去掉 `email.` 前缀后须恰为 `<name>.<option>`（恰含一个点、两段均非空）；形状不符 → `invalidConfig(完整键名, 原值, "expected email.<name>.<option>")`。
3. 通道名不符 `[A-Za-z0-9_-]+` → `invalidConfig(..., "invalid channel name")`。
4. 选项不在 7 项白名单 → `invalidConfig(..., "unknown option")`。**未知即失败**（不静默忽略，拼错键名启动即暴露）。
5. 按通道名归集原值；一个通道都没有 → `requiredConfig("email.<name>.host", null)`（消息原值为 `<empty>`）。

**校验阶段**（通道按名排序，逐通道校验并构造 `SmtpAccount`）：

1. `host` 为空白 → `requiredConfig("email.<name>.host", 原值)`。
2. `from` 为空白 → `requiredConfig("email.<name>.from", 原值)`。
3. `port`：空白取 465；否则须为整数且 1–65535，失败 → `invalidConfig(..., "must be an integer between 1 and 65535")`。
4. `tls`：空白取 `ssl`；否则须为 `ssl` / `starttls` / `none`，失败 → `invalidConfig(..., "must be one of ssl, starttls, none")`。
5. `username` 非空而 `password` 空白 → `requiredConfig("email.<name>.password", 原值)`。
6. 归一：`username` 空白存 `null`，`password` 随之 `null`（**不认证不变量**：`username == null` 时 `password` 恒 `null`）；`host` / `from` / `nick-name` 去首尾空白，`nick-name` 空白存 `null`。

**异常消息一律经 `EmailErrors`（`email: config <fullKey> is ... but was: <raw>, reason: <reason>`），原值为空白或 `null` 时显示 `<empty>`。**

### 4.3 默认通道解析（`EmailConfigLoader.defaultChannel`）

| 配置态 | 结果 |
| --- | --- |
| 单通道、`email.default-channel` 缺省/空白 | 取唯一通道 |
| 多通道、`email.default-channel` 缺省/空白 | `invalidConfig("email.default-channel", 原值, "required when multiple channels are declared")` |
| `email.default-channel` 非空且命中已发现通道 | 该通道（取 `trim()` 后的名字） |
| `email.default-channel` 非空但未知 | `invalidConfig("email.default-channel", 原值, "unknown channel")` |

---

## 5. 内部结构、依赖探测与行为契约

### 5.1 各类型职责与唯一定义点

| 类型 | 包 | 职责（★ 为唯一定义点） |
| --- | --- | --- |
| `EmailPlugin` | `aifei` | 装配生命周期（§5.2）：构造期只持 `Prop`，`start()` 解析校验并逐通道构建客户端登记，失败回滚；注册默认通道动态委托代理单例 |
| `EmailConfigLoader` | `aifei` | ★ 配置键名解析：`email.` 前缀、`email.default-channel` 键、7 项选项白名单、默认值与校验规则（§4） |
| `EmailChannelManager` | `internal` | 通道注册表：`ConcurrentHashMap<String, EmailClient>` + `volatile` 默认通道名与 `started` 标志；`register` / `registerDefault` / `defaultClient` / `use` / `channels` / `defaultChannelName` / `isStarted` / `setStarted` / `clear` / `snapshot` |
| `EmailErrors` | `internal` | ★ `EmailException` 唯一构造点与 12 条消息措辞唯一定义点（§5.6）；`causeMessage` 沿 cause 链取最深一层非空消息，保证消息不含第三方类型名 |
| `DefaultEmailClientProxy` | `internal` | 注入单例的动态委托代理：不缓存客户端，每次经 `EmailChannelManager.defaultClient()` 现取后委托（`send` / `channelName`） |
| `EmailDeps` | `internal.smtp` | ★ 依赖探测唯一 `Class.forName` 点（§5.5）；`requireMail()` 与包级 `requireMail(ClassLoader)` 钩子 |
| `SmtpAccount` | `internal.smtp` | 单通道配置不可变值对象（`name` / `host` / `port` / `tls` / `username` / `password` / `from` / `nickName`）+ 枚举 `Tls`（`SSL` / `STARTTLS` / `NONE`）；构造器完成空白归一与「不认证不变量」 |
| `SmtpClientFactory` | `internal.smtp` | ★ JavaMail 会话构建：`Session` 属性、`Authenticator`、发件地址解析；包级 `setTransport(Transport)` / `transport()` 注入点（§5.7） |
| `SmtpEmailClient` | `internal.smtp` | ★ `EmailClient` 的 SMTP 实现与 MIME 组装（§5.3）；内嵌 `public interface Transport`（发送函数）；异常分类 `translate` |

**运行期状态**：`EmailChannelManager` 的 `CLIENTS`（并发 Map）与两个 `volatile` 字段；`SmtpClientFactory.transport`（注入的发送函数，未注入为 `null`）；`EmailPlugin` 的 `singletonRegistered` 与实例 `started`。模块不建线程池、不使用 `ThreadLocal`、不写临时文件。

### 5.2 装配生命周期（`EmailPlugin`）

```java
public EmailPlugin(Prop prop)      // prop 为 null 抛 propNull（email: prop can not be null）
public synchronized void start()   // 幂等；失败先 clear() 再上抛
public synchronized void stop()    // 幂等；clear() 清空注册表与 started 标志
```

**`start()` 顺序**（`started == true` 直接返回）：

1. `EmailDeps.requireMail()` —— 依赖缺失在此抛 `dependencyMissing`。
2. `EmailConfigLoader.load(prop)` —— 全量发现并校验通道（§4.2）。
3. `EmailConfigLoader.defaultChannel(prop, accounts)` —— 解析默认通道（§4.3）。
4. 逐通道 `SmtpClientFactory.create(account)` 构建 `SmtpEmailClient` 并 `EmailChannelManager.register(name, client)`。
5. `EmailChannelManager.registerDefault(defaultChannel)` → `setStarted(true)`。
6. 注册注入单例（**类级双检** `synchronized (EmailPlugin.class)`）：`AopKit.get().addSingletonObject(EmailClient.class, new DefaultEmailClientProxy())`，`singletonRegistered` 置 `true`；类级静态标志避免多插件实例并发装配时重复注册（框架 `addSingletonObject` 不幂等），进程内只注册一次。
7. `started = true`。

**失败回滚**：步骤 1–6 任一抛 `RuntimeException` / `Error` → `EmailChannelManager.clear()`（清空注册表、默认通道、复位 `started`）后原样上抛，不留半装配。

**`stop()`**：`started == false` 直接返回；否则 `EmailChannelManager.clear()`、`started = false`。框架无注销单例的公开 API，停止后已注入的单例仍被持有——其 `send` / `channelName` 经 `EmailChannelManager.defaultClient()` 触发 `notStarted` 失败，不会出现「停止后仍发送成功」的假象。

**重新装配**：`stop()` →（改配置）→ `start()` 后，`DefaultEmailClientProxy` 现取新注册表的默认通道客户端，注入引用自动指向新配置，无需重启应用。

### 5.3 发送链路与 MIME 组装（`SmtpEmailClient`）

`send(EmailMessage)` 顺序：

1. `message == null` → `messageNull`。
2. `!EmailChannelManager.isStarted()` → `notStarted`（已持有客户端在停止后同样被拒）。
3. `parseAddresses` 解析 `to` / `cc` / `bcc`（`new InternetAddress(raw)`，任一失败 → `invalidAddress(raw)`）。
4. `compose`：新建 `MimeMessage(session)` → `setFrom(发件地址)` → `setRecipients(TO, to)` → `cc` / `bcc` 非空时设置 → `setSubject(subject, "UTF-8")` → `applyContent`。
5. `dispatch`：未注入 `Transport` 时 `javax.mail.Transport.send(mime)`，否则调用注入的 `Transport.send(mime)`。
6. 捕获 `MessagingException` → `translate`（§5.6）：异常链含 `IOException` → `networkError`，否则 `smtpError`。

**MIME 结构**（`applyContent` / `applyBody`）：

| 输入 | 产出 |
| --- | --- |
| 无附件 | 消息体直接为正文（下表） |
| 有附件 | `multipart/mixed`：第 1 部分为正文部件（下表），其后每个附件一个 `MimeBodyPart` |

| 正文输入 | 正文部件 |
| --- | --- |
| `body` 与 `html` 均非空白 | `multipart/alternative`：**先 `text/plain`（UTF-8），后 `text/html`（UTF-8）** |
| 仅 `html` 非空白 | `setContent(html, "text/html; charset=UTF-8")` |
| 仅 `body` 非空白，或两者皆空 | `setText(body 或 "", "UTF-8")`（`text/plain; charset=UTF-8`） |

- **每次 `send` 新建 `MimeMessage`**：消息对象不在发送之间共享，并发调用互不串扰。
- **附件**：`DataHandler(new ByteArrayDataSource(data, "application/octet-stream"))` 内存直传（不落盘、不清理）；显示名 `setFileName(MimeUtility.encodeText(name, "UTF-8", "B"))`（RFC 2047 编码，非 ASCII 名可还原）。
- `channelName()` 直接返回构造时传入的通道标识，**不校验装配状态**。

### 5.4 会话属性与 TLS（`SmtpClientFactory`）

| 条件 | 会话属性 / 行为 |
| --- | --- |
| 恒有 | `mail.smtp.host` = `host`；`mail.smtp.port` = `port` |
| `tls != none` | `mail.smtp.ssl.checkserveridentity = true`（显式开启服务器主机名校验；`none` 不设，留作本地 / 内网明文中继） |
| `tls == ssl` | `mail.smtp.ssl.enable = true`（隐式 TLS） |
| `tls == starttls` | `mail.smtp.starttls.enable = true` 且 `mail.smtp.starttls.required = true`（强制升级） |
| `username != null` | `mail.smtp.auth = true`，凭据经 `Authenticator.getPasswordAuthentication()` 返回 |
| `username == null` | 不设 `mail.smtp.auth`、不建 `Authenticator` |

- **凭据不入会话属性**：`password` 只出现在 `Authenticator` 返回值里。
- **发件地址**：`new InternetAddress(from, nickName, "UTF-8")` + `validate()`；`AddressException` / `UnsupportedEncodingException` → `invalidAddress(from)`（装配期失败）。

### 5.5 依赖缺失探测（`EmailDeps`）

- `requireMail()` 以本类类加载器调用包级 `requireMail(ClassLoader loader)`：依次 `Class.forName("javax.mail.Session", false, loader)` 与 `Class.forName("javax.activation.DataHandler", false, loader)`（`false` = 只加载不初始化）。
- `ClassNotFoundException` / `LinkageError` → `dependencyMissing`（消息含 `com.sun.mail:javax.mail:1.6.2` 与引入提示）。
- **时机**：`EmailPlugin.start()` 第一步执行，启动即失败优于延迟到首次发送；探测失败同样经 §5.2 回滚。
- 包级 `requireMail(ClassLoader)` 钩子供测试与示例工程用隔离类加载器复现缺失，不进入公共面。

### 5.6 异常语义表（12 条，消息逐字稳定）

| # | 工厂方法 | 场景 | 消息 |
| --- | --- | --- | --- |
| 1 | `propNull` | 装配入口构造时配置源为 `null` | `email: prop can not be null` |
| 2 | `messageNull` | 发送的消息为 `null` | `email: message must not be null` |
| 3 | `emptyRecipients` | 构建期收件人为空 | `email: recipient list must not be empty` |
| 4 | `blankSubject` | 构建期主题为空白 | `email: subject must not be blank` |
| 5 | `requiredConfig` | 配置必填项缺失或空白（含条件必填 `password`） | `email: config {fullKey} is required but was: {rawValue}` |
| 6 | `invalidConfig` | 键形状 / 通道名 / 未知选项 / 端口 / TLS / 默认通道非法 | `email: config {fullKey} is invalid but was: {rawValue}, reason: {reason}` |
| 7 | `notStarted` | 插件未启动或已停止（门面与已持有客户端） | `email: plugin not started or stopped, call EmailPlugin.start() first` |
| 8 | `channelNotFound` | 通道不存在（含默认通道未登记） | `email: channel not found: {name}` |
| 9 | `dependencyMissing` | JavaMail 内核或激活框架缺失 | `email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies` |
| 10 | `invalidAddress` | 发件地址（装配期）或收件 / 抄送 / 密送地址解析失败 | `email: invalid address: {raw}` |
| 11 | `smtpError` | SMTP 返回错误（认证失败 / 收件人被拒等），保留 cause | `email: smtp error on channel {name}, cause: {causeMsg}` |
| 12 | `networkError` | 网络异常（连接 / 超时 / IO），保留 cause | `email: network error on channel {name}, cause: {causeMsg}` |

- **占位符显示**：`{rawValue}` / `{name}` 为 `null` 或空白时显示 `<empty>`；`{causeMsg}` 取不到非空消息时显示 `<empty>`。
- **`invalidConfig` 的 reason 取值**（逐字）：`expected email.<name>.<option>` / `invalid channel name` / `unknown option` / `must be an integer between 1 and 65535` / `must be one of ssl, starttls, none` / `required when multiple channels are declared` / `unknown channel`。
- **场景 11 / 12 分类判据**：`hasNetworkCause` 同时遍历 `getCause()` 链与 `MessagingException.getNextException()` 链（深度上限 16 防环），任一层为 `IOException` 即 `networkError`，否则 `smtpError`。
- **消息不含第三方类型名**：`causeMessage` 沿 cause 链下沉到最深层非空消息，不取外层异常的 `toString()`；`cause` 本身保留原异常。
- `EmailErrors` 是 `EmailException` 唯一构造点，其它类只调用其工厂方法，不自拼消息（门禁 ⑨）。

### 5.7 传输注入点（`SmtpEmailClient.Transport` / `SmtpClientFactory.setTransport`）

```java
public interface Transport {                       // SmtpEmailClient 内嵌（非承诺 API）
    void send(MimeMessage message) throws MessagingException;
}

static void setTransport(SmtpEmailClient.Transport value);   // 包级；null 恢复默认 javax.mail.Transport.send
static SmtpEmailClient.Transport transport();               // 包级读取当前注入值
```

- 注入后 `SmtpEmailClient.dispatch` 改为调用注入实现，`MimeMessage` 仍由本模块真实组装。
- 仅同包测试与示例工程的同包桥接类可调用；**不进入公共面**（`javax.mail.internet.MimeMessage` 为第三方类型）。
- 测试侧同包桥接类 `internal/smtp/TestHooks`（`installTransport` / `resetTransport` / `requireMail`）复用该注入点；每个测试类 `@After` 必须复位。

---

## 6. 架构门禁设计（`ArchitectureBoundaryTest`）

- **位置 / 机制**：`src/test/java/cn/hg/aifei/email/ArchitectureBoundaryTest.java`；`Files.walk(src/main/java)` 收集全部 `.java`，按**源码文本**断言（字符串 / 字符字面量保护下的注释剥离，路径分隔符归一化为 `/`）。
- **执行位置**：必须在 `aifei-email/` 根目录（surefire `workingDirectory` 固定为模块根）；不得放宽断言。
- **关键常量**：

```java
private static final Path   SOURCE_ROOT = Paths.get("src/main/java");
private static final Path   TEST_ROOT   = Paths.get("src/test/java");
private static final int    EXPECTED_ROOT_TYPES = 4;
private static final Set<String> EXPECTED_ROOT_TYPES_SET = new LinkedHashSet<String>(Arrays.asList(
        "EmailClient.java", "EmailKit.java", "EmailMessage.java", "EmailException.java"));
```

### 6.1 断言清单（14 例）

| # | 测试方法 | 判定口径 | 针对风险 |
| --- | --- | --- | --- |
| ① | `javaxMailOnlyInAdapter` | `javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` import 只允许出现在 `internal/smtp/` 下文件 | JavaMail 类型泄漏出适配层 |
| ② | `packageDependencyDirection` | 四层 import 白名单：根包 `java.` + `cn.hg.aifei.email.`；`internal` 同根包（不引 `javax.mail.`）；`aifei` 另加 `cn.aifei.`；`internal.smtp` 另加 `javax.mail.` + `javax.activation.`；任一条越界即失败 | 跨层反向依赖 |
| ③ | `frameworkOnlyInBridgePackage` | `cn.aifei.*` import 只允许出现在 `aifei/` 下文件 | 框架类型泄漏 |
| ④ | `noSqlOrUndertowInLibrary` | 主源码无 `java.sql.` / `io.undertow.` import；pom 无 JDBC / 连接池坐标（`aifei-db` / `mysql-connector` / `postgresql` / `ojdbc` / `hikari` / `druid` / `c3p0` / `tomcat-jdbc`） | 库模块零 Web / 零 DB |
| ⑤ | `noSlf4jBinding` | 主源码与测试源码均无 `org.slf4j.` import；pom 不含 `slf4j-simple` / `logback` / `log4j` | 日志绑定被引入 |
| ⑥ | `publicSurfaceExact` | 根包直接子 `.java` 数量 = 4 且集合等于 `EXPECTED_ROOT_TYPES_SET`；主源码与测试源码不得有 `Mail` / `DefaultMail` 前缀文件名 | 增删公共类型 / 旧类型残留 |
| ⑦ | `publicSignaturesNoThirdParty` | 根包 4 个文件源码不含 `javax.mail.` / `javax.activation.` / `com.sun.mail.` / `cn.aifei.` 字面量 | 公共签名泄漏 |
| ⑧ | `classForNameOnlyInDeps` | `Class.forName` 只允许出现在 `internal/smtp/EmailDeps.java` | 依赖探测散落 |
| ⑨ | `errorMessagesOnlyInErrors` | `email: ` 字面量只允许出现在 `internal/EmailErrors.java`（且该文件必须有） | 异常消息错落多处 |
| ⑩ | `java8Compatibility` | 主源码无 `List.of(` / `Map.of(` / `Set.of(` / `record ` / `"""` / `sealed `；无 `var x =` 局部声明（正则带词边界）；无 `instanceof` 模式匹配 | Java 8 兼容底线 |
| ⑪ | `noStarterDependency` | pom 不含旧内核依赖、任何 starter / solon 插件、Spring / Solon 坐标 | 禁 starter / solon / 旧内核 |
| ⑫ | `pluginBridgeContract` | `aifei/` 下 `EmailPlugin.java` 与 `EmailConfigLoader.java` 均存在；`EmailPlugin` 源码含 `import cn.aifei.` | 接入构件缺失 / 假通过 |
| ⑬ | `configKeysOnlyInLoader` | `"email.` 字面量与 `email.default-channel` 只允许出现在 `aifei/EmailConfigLoader.java`（且该文件必须两者都有） | 配置键名多处硬编码 |
| ⑭ | `testSourcesOfflineOnly` | 测试源码 `http(s)://` 字面量的 host 只能是 `127.0.0.1` / `localhost` | 测试联网 |

> 门禁**不得为兼容错误用法而放宽或绕过**；新增例外必须先改本文对应章节再改断言。门禁外的构建期断言：主 JAR 全部 class major = 52（`javap` 抽查 `EmailClient` / `EmailKit` / `EmailPlugin` / `EmailDeps`）；`mvn dependency:tree` 只出现 §7.2 允许清单。

---

## 7. 依赖与构建

### 7.1 依赖表

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | **`provided`** | 生态底座（`Plugin` / `Prop` / `AopKit`）；仅 `aifei` 包引用；消费方自带、不传递 |
| `com.sun.mail:javax.mail:1.6.2` | **`optional`** | 唯一邮件内核（JavaMail）；仅 `internal.smtp` 引用；不向下游传递，缺失时启动期可读失败（§5.5） |
| `javax.activation:activation:1.1` | `compile`（传递） | `javax.mail` 的传递依赖（`DataHandler`）；随 `javax.mail` 引入，非本模块直接声明 |
| `junit:junit:4.13.2` | `test` | 单元测试 + 架构门禁 |
| `org.hamcrest:hamcrest-core:1.3` | `test`（传递） | `junit` 的传递依赖，仅测试期 |

- **零日志绑定**：不声明 `slf4j-simple` / `logback` / `log4j`；`javax.mail` 无日志绑定传递。
- **零 DB / 零 Web 容器**：无 JDBC、无连接池、不引 `io.undertow.*`。
- **禁 starter**：不引入任何 starter、solon 插件或 Spring / Solon 构件。
- pom 对齐 `aifei-http` / `aifei-excel` / `aifei-sms` 模板：`maven-compiler-plugin`（`source` / `target` 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory = ${project.basedir}`，门禁依赖相对路径）+ source / javadoc 插件（`excludePackageNames` 排除 `internal`）。

### 7.2 `dependency:tree` 允许清单

实测（模块根目录 `mvn -o dependency:tree`）：

```text
io.github.gollyhu:aifei-email:jar:1.0.0-SNAPSHOT
+- cn.aifei:aifei:jar:1.1.2:provided
+- com.sun.mail:javax.mail:jar:1.6.2:compile (optional)
|  \- javax.activation:activation:jar:1.1:compile
\- junit:junit:jar:4.13.2:test
   \- org.hamcrest:hamcrest-core:jar:1.3:test
```

断言口径：① 除上表 5 项外出现任何条目即依赖失控；② `javax.mail` 为 `optional`，其传递项 `javax.activation` 随之不传递到消费方运行时；③ 无日志绑定实现；④ 无 Spring / JDBC / 连接池；⑤ 无 starter / solon / 旧内核坐标。

### 7.3 验证命令（模块根目录）

```bash
cd aifei-email
mvn -o clean verify                                                     # 必须 0 failure / 0 error（87 例）
mvn -o test -Dtest=ArchitectureBoundaryTest                             # 仅架构门禁（14 例）
mvn -o dependency:tree                                                  # 依赖口径核对（§7.2）
javap -verbose -classpath target/classes cn.hg.aifei.email.EmailClient | findstr /C:"major version"   # 期望 52
```

---

## 8. 跨文件约定

| 约定 | 内容 |
| --- | --- |
| **命名** | 根包 4 类型逐字按 §3；接入层与内部类型按 §5.1 表名；测试类按被测契约命名，禁无义名；文件头版权块按根 `AGENTS.md` 统一声明 |
| **javadoc** | 简体中文；根包 4 类型的公共方法写全 `@param` / `@return` / `@throws EmailException`；`EmailKit` 明确「须先 `EmailPlugin.start()`」；项目自有 Java 方法（含私有方法）各至少一行用途注释，有注解时写在注解之前 |
| **值对象访问器** | 无 `get` 前缀（`to()` / `subject()` / `host()` / `name()` 等），与 `EmailMessage` 一致；公共 API 不提供 setter |
| **异常消息** | 唯一定义点 `internal/EmailErrors.java`（门禁 ⑨）；调用方只传实参，不自拼消息 |
| **依赖探测** | 唯一 `Class.forName` 点 `internal/smtp/EmailDeps.java`（门禁 ⑧）；不反射实例化、不 `ServiceLoader` |
| **配置键解析** | 唯一 `aifei/EmailConfigLoader.java`（门禁 ⑬）；键前缀、选项白名单、默认值常量不复制到别处 |
| **JavaMail 会话构建** | 唯一 `internal/smtp/SmtpClientFactory.java`；会话属性名（`mail.smtp.*`）只在该类出现 |
| **MIME 组装** | 唯一 `internal/smtp/SmtpEmailClient.java`；`applyContent` / `applyBody` / `attachmentPart` 为私有方法；其他类不得直接构造 `MimeMessage` |
| **线程安全** | `EmailChannelManager` 用 `ConcurrentHashMap` + `volatile`；`SmtpEmailClient` / `DefaultEmailClientProxy` 无可变字段；`EmailPlugin.start/stop` `synchronized`；每次 `send` 新建 `MimeMessage`；模块不自建线程池 |
| **注册表隔离** | `EmailChannelManager` 与 `SmtpClientFactory.transport` 为进程内静态状态：每个测试类 `@After` 必须 `clear()` + 复位注入点；测试类不得并行执行 |
| **测试离线** | 全部单测经 `TestHooks.installTransport(FakeMailTransport)` 捕获 `MimeMessage`（`writeTo` + 重解析断言），不建立 SMTP 连接；门禁 ⑭ 扫测试源码 host |
| **行尾与编码** | `.md` / `.java` 一律 UTF-8；源码 4 空格缩进、无行尾空白 |

---

## 9. 测试策略与 demo 端点清单

### 9.1 测试策略

测试共 11 个文件、约 3075 行、**87 例**：

| 层 | 测试类（例数） | 覆盖 | 判据 |
| --- | --- | --- | --- |
| **架构门禁** | `ArchitectureBoundaryTest`（14） | §6.1 全部断言 | 全绿，不得放宽 |
| **字节码** | `javap` 抽查（构建期人工） | `EmailClient` / `EmailKit` / `EmailPlugin` / `EmailDeps` | major 恒 52 |
| **发送契约** | `SendContractTest`（15） | 纯文本 / 仅 HTML / 双正文 alternative 顺序 / 附件字节与 RFC 2047 文件名 / mixed 结构 / 空正文 / 空白地址忽略 / UTF-8 主题与显示名 / 每次新建 `MimeMessage` / 8 线程并发 / 命名通道 / 空消息与非法地址 | §3.1 / §5.3 / AC-01~AC-03 |
| **装配生命周期** | `PluginLifecycleTest`（9） | start 暴露默认与命名通道 / start、stop 幂等 / stop 后门面与已持有客户端被拒 / 失败回滚并可恢复 / stop→start 换默认通道 / 注入单例委托默认通道及重装配后跟随 / `channels()` 不可变快照 | §5.2 / AC-04~AC-05 |
| **配置校验** | `ConfigValidationTest`（19） | 无通道 / `host`、`from` 缺失与空白 / 键形状非法（无选项段、多点）/ 通道名非法 / 未知选项 / 端口非数字与越界 / TLS 非法 / 有 username 无 password / 多通道缺默认 / 默认通道未知 / 单通道免默认 / 多通道显式默认 / 最小配置默认值 / 非 `email.` 键忽略 / 值归一 | §4 / §5.6 / AC-05 |
| **依赖缺失** | `DependencyMissingTest`（5） | 隔离类加载器屏蔽 `javax.mail` / 屏蔽 `javax.activation` / 正常类路径通过 / 隔离加载器确实屏蔽 / 缺失不静默 | §5.5 / AC-06 |
| **异常契约** | `ExceptionContractTest`（13） | 12 条消息逐字（含 `<empty>` 占位、reason 取值）+ cause 保留 + 分类判据（cause 链 / `getNextException` 链）+ 消息不含第三方类型名 | §5.6 / AC-07 |
| **公共面契约** | `PublicApiContractTest`（12） | 根包 4 类型 / 公共成员 24 / `EmailClient` 两方法 / `EmailKit` 四方法 / `EmailMessage` 不可变与内部 `Builder` / 访问器无 `get` 前缀 / Builder 链式 / 异常两构造器 / 签名仅 JDK 与模块类型 / Builder 忽略空白与空附件 / Builder 拒绝不完整消息 / 不可变与字节克隆 | §3 / AC-08~AC-09 |
| **支撑件** | `TestHooks` / `FakeMailTransport` / `IsolatedClassLoaders` / `TestProps` | 注入点桥接、捕获型 `Transport`（`writeTo` 后重解析出主题 / 收件人 / 正文类型 / 附件 / 显示名）、隔离类加载器、配置构造 | 非测试类 |

- **离线**：全部单测零外网；`FakeMailTransport` 只捕获并重解析 `MimeMessage`，不建立 SMTP 连接。
- **判据**：`aifei-email/` 内 `mvn -o clean verify` **0 failure / 0 error**。

### 9.2 demo 端点清单（`aifei-email-demo`，不发布）

- **位置**：仓库根 `aifei-email-demo/`（与 `aifei-email/` 平级）；端口 **18190**（18100 mq / 18110 job / 18120 http / 18130 trace / 18140 id / 18150 excel / 18160 audit / 18170 i18n / 18180 sms 已占用）。
- **形态**：自写 HIO（`demo/arch`）+ `demo/console`（自带日志）+ `demo/service/EmailDemoService`（`@Path("/email/demo")`）+ `DemoApp` / `DemoAppConfig` + `start-demo.*` / `stop-demo.*`；离线可跑、零外网。
- **依赖口径**：demo 以 `compile` 自带 `cn.aifei:aifei`（及其 enjoy / json / undertow 子构件）与 `com.sun.mail:javax.mail`（库内为 `optional`），用于验证库本体的 `provided` / `optional` 声明。
- **mock**：`demo/mock/MockMailTransport` 实现 `SmtpEmailClient.Transport`，把 `MimeMessage` `saveChanges` + `writeTo` 后重解析为摘要 Map（`from` / `fromName` / `to` / `cc` / `bcc` / `subject` / `topLevelContentType` / `text` / `html` / `attachments`）；`MockMailInstaller` 经同包桥接 `internal/smtp/DemoMailMockBridge` 调包级 `SmtpClientFactory.setTransport(...)`，**不真实投递**。
- **错误演示隔离**：
  - `/config-error` 经同包桥接 `aifei/DemoConfigBridge.validate(prop)` 只调 `EmailConfigLoader.load(prop)` 并捕获 `EmailException`，**不进入 `EmailPlugin.start()`**——避免失败路径的 `EmailChannelManager.clear()` 清空运行中的注册表。样例配置含旧键 `email.notice.smtp-server`，被严格校验判为 `unknown option`。
  - `/dependency-missing` 经同包桥接 `DemoMailMockBridge.requireMail(new ClassLoader(null){})` 触发真实探测失败，消息由 `EmailErrors` 真实构造。

| 端点 | 方法 | 请求 | `data` 内容 | 对应场景 |
| --- | --- | --- | --- | --- |
| `/email/demo/page` | GET | — | 页面视图（`view/email/index.html`） | 空态 |
| `/email/demo/send` | POST | `{channel, to, cc, bcc, subject, body, html, attachmentName, attachmentContent}`（`channel` 缺省用默认通道；附件内容按 UTF-8 取字节） | `{channel, mime, captured}`；失败 `Out.fail(消息)`（HTTP 恒 200，`code` 承载语义） | 场景 1 / 2 |
| `/email/demo/channels` | GET | — | `{channels: ["marketing","notice"], default: "notice"}` | 场景 2 |
| `/email/demo/captured` | GET | — | `{count, last}`（尚无捕获时 `last` 为 `null`） | 场景 5 / 6 |
| `/email/demo/clear` | POST | — | `{count: 0}` | 场景 6 |
| `/email/demo/config-error` | GET | — | `{error}`（经配置校验真实构造，样例 `email: config email.notice.smtp-server is invalid but was: smtp.qq.test, reason: unknown option`） | 场景 3 |
| `/email/demo/dependency-missing` | GET | — | `{error: "email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies"}` | 场景 4 |
| `/email/demo/state` | GET | — | `{mailAvailable, mailVersion, mock, captured, channels}` | 场景 4 / 6 |

- **端点真实性**：`/send` 真实走 `EmailKit` → `SmtpEmailClient` 组装 MIME 全链路；`/config-error` / `/dependency-missing` 的消息由库内真实构造，非页面硬编码。

### 9.3 demo 页面展示内容（6 场景）

1. **发送邮件**：填通道 + 收件人 / 抄送 / 密送 + 主题 + 纯文本 + HTML + 附件名与内容 → 发送 → 展示通道标识与捕获到的 MIME 摘要（发件人、收件人、主题、正文、附件名与字节数）；失败展示库内消息。
2. **多通道切换**：下拉切换 `notice` / `marketing` 通道 → 同一发送代码，返回的 `channel` 不同（默认 `notice`）。
3. **配置错误态**：触发未知配置键 → 展示库内校验消息（含完整键名与原值）。
4. **依赖缺失态**：模拟未引入 `javax.mail` → 展示依赖缺失消息（含坐标与引入提示）。
5. **已捕获 MIME 摘要**：展示最近一次捕获的 MIME 解析结果（含双正文与附件）。
6. **空态 / 依赖状态**：首次进入为占位文案；清空捕获后回到空态。

---

## 10. 许可证与登记依据

| 项 | 内容 |
| --- | --- |
| 直接依赖 | `com.sun.mail:javax.mail:1.6.2`（JavaMail 1.6.2，本模块唯一邮件内核，`optional`，不向下游传递） |
| 传递依赖 | `javax.activation:activation:1.1`（JavaBeans Activation Framework，随 `javax.mail` 引入） |
| 许可证 | `javax.mail:1.6.2`：**CDDL 1.1 + GPL 2.0 with Classpath Exception**；`javax.activation:1.1`：**CDDL 1.0 + GPL 2.0 with Classpath Exception** |
| 法务结论 | **CPE（Classpath Exception）豁免可接受**，不构成 Apache-2.0 分发阻塞 |
| 声明落地（三处） | `aifei-email/LICENSE`（Apache-2.0 全文，不夹带第三方条款）/ `aifei-email/NOTICE`（第三方组件、版本、许可证与法务结论）/ `aifei-email/README.md` 依赖与许可证说明 |
| 仓库登记 | 根 `AGENTS.md` 许可证留痕条目登记本依赖的许可证与法务结论，并指向本节作为登记依据 |
| 变更义务 | 升级 `javax.mail` 版本、改 `optional` 范围或新增传递依赖时，须同步更新上述三处声明与根 `AGENTS.md` 登记条目 |
| 边界 | 模块不含任何第三方源码副本；不声明日志绑定与 starter |

---

## 11. 验收标准（AC）映射

| # | 判定条件 | 验证通道 | 对应需求 |
| --- | --- | --- | --- |
| AC-01 | 配置通道 → `EmailKit.use()` / `use(name)` / `@Inject EmailClient` 取实例 → 发送邮件（纯文本 / HTML / 双正文 alternative / 多收件人 / 抄送密送 / 附件字节）成功；捕获的 MIME 结构与内容逐项正确；失败抛 `EmailException` 且消息可读 | `SendContractTest` + §5.7 注入点 | R-01 |
| AC-02 | 多通道各自独立实例分别发送；默认通道由 `email.default-channel` 指定（单通道自动）；切换只改 `EmailKit.use(name)` | `SendContractTest` / `PluginLifecycleTest` | R-02 |
| AC-03 | 换 SMTP 服务器只改 `email.<name>.*` 配置，业务发送代码零改动仍能发送 | `SendContractTest`（会话属性 + 发件地址断言） | R-01 |
| AC-04 | start 后可用；stop 后门面与已持有客户端均抛 `notStarted`；start×2 / stop×2 幂等；注入单例委托当前默认通道并在重装配后跟随 | `PluginLifecycleTest` + §5.2 | R-03 |
| AC-05 | 配置非法启动即失败、消息含键名与原值（`<empty>` / reason）；失败无残留、合法配置可重装配 | `ConfigValidationTest` + `PluginLifecycleTest` | R-03 |
| AC-06 | 内核缺失时 `start()` 抛可读 `EmailException`（含坐标），无裸 `NoClassDefFoundError` | `DependencyMissingTest` + 门禁 ⑧ | R-04 |
| AC-07 | 12 条异常消息逐字稳定、cause 保留、消息不含第三方类型名；SMTP 与网络两类按异常链判据分类 | `ExceptionContractTest` + 门禁 ⑨ | R-05 |
| AC-08 | 根包公共签名零第三方 / 零框架类型；JavaMail 类型只在 `internal.smtp` | 门禁 ① ② ③ ⑦ | 公共面 |
| AC-09 | 根包公共类型精确 4（`EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`），公共成员 24 | 门禁 ⑥ + `PublicApiContractTest` | 公共面 |
| AC-10 | `cn.aifei.*` 只在 `aifei` 接入包 | 门禁 ③ | 公共面 |
| AC-11 | `java.sql.*` / `io.undertow.*` 全模块禁止，pom 无 DB 坐标 | 门禁 ④ | 公共面 |
| AC-12 | 主 JAR 全部 class major = 52；源码无 Java 8 之后的语法 / API | 门禁 ⑩ + `javap` 抽查 | Java 8 |
| AC-13 | `dependency:tree` 仅 `aifei`(provided) / `javax.mail`(optional) / `javax.activation`(传递) / `junit`(test) / `hamcrest-core`(test)；无日志绑定、无 starter、无 DB | `dependency:tree` + 门禁 ④ ⑤ ⑪ | 依赖 |
| AC-14 | 模块目录内 `mvn -o clean verify` 0 failure / 0 error（87 例） | 构建 | 构建 |
| AC-15 | 文档齐备（`README.md` / `docs/prd.md` / `docs/design.md` / `docs/testing.md` / `AGENTS.md`）+ 根 `README.md` 模块条目同步 | 文件检查 | 文档 |
| AC-16 | `aifei-email-demo` 可在 18190 启动，六场景可见，页面与脚本零外网 | demo 实测 + 门禁 ⑭（demo 侧） | demo |

> **需求覆盖核对**：R-01~R-05 全部映射到 AC-01~AC-07，无遗漏；公共面 / Java 8 / 依赖 / 构建 / 文档 / demo 映射到 AC-08~AC-16。

---

## 极简设计取舍

- **薄门面：4 个根包类型 + 24 个公共成员**。发送只有 `send(EmailMessage)` 一个动作、返回 `void`，失败一律抛 `EmailException`；不设结果对象、SPI、Provider 发现层或扩展点。
- **配置即通道，不设哨兵名**：通道由 `email.<name>.*` 配置块自动发现，`email.default-channel` 只解决「多通道选谁做默认」；没有主实例 / 扩展实例两套身份，没有实例名单键，也没有哨兵保留名。
- **只解决当前 7 个选项**：`host` / `port` / `tls` / `username` / `password` / `from` / `nick-name`；未知键启动即失败，不保留「兼容忽略」分支，不做重试参数、权重、超时等透传。
- **不发明的能力**：不做模板机制与模板引擎（HTML 由消费方渲染成字符串传入）、不做附件落盘与清理（内存 `ByteArrayDataSource` 直传）、不做异步与线程池、不做重试、不做收信 / 退信 / 追踪、不做存储与幂等。
- **规则集中**：键名、默认值、校验、异常消息、会话属性、MIME 组装各收在一处；接入层只做接线，装配失败必回滚注册表。
- **注入用动态委托代理**：`@Inject EmailClient` 每次现取默认通道，停止即失败、重装配即生效，避免缓存旧客户端。
- **内核可选、错误可读**：`javax.mail` 保持 `optional`，缺失在 `start()` 首次探测即以含坐标的 `EmailException` 暴露，不留到首次发送。
- **零存储、零线程池、零日志绑定、零文件系统依赖**：模块自身不产生运行期副产物。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
