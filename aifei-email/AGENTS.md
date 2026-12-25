# aifei-email 模块约束（改代码前必读）

本文件适用于 `aifei-email/` 内的全部代码，补充并收紧仓库根 `AGENTS.md`。契约事实来源为 [docs/design.md](docs/design.md)（公共 API 逐字签名、配置键全集、行为契约、门禁断言、许可证依据）；本文件只列改代码时必须遵守的纪律与验证方式。

## 文档分工

| 文件 | 面向 | 内容 |
| --- | --- | --- |
| `README.md` | 使用者 | 怎么装、怎么配、怎么发、异常对照 |
| `docs/prd.md` | 需求 / 验收 | 能力诉求、边界与验收要点 |
| `docs/design.md` | 设计者 / 实现者 | 契约与决策事实来源 |
| `docs/testing.md` | 实现者 | 测试分层、用例清单、已知局限 |
| `AGENTS.md`（本文件） | 贡献者 | 改代码的硬约束与验证命令 |
| `LICENSE` / `NOTICE` | 合规 | Apache-2.0 全文 + 第三方（JavaMail 等）声明 |

## 包边界（由 `ArchitectureBoundaryTest` 强制，不得放宽）

- 根包 `cn.hg.aifei.email` **精确 4 个公共类型**：`EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`；文件名集合精确相等，多一个或少一个即失败。无 `spi` 包。
- `javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` **只在** `internal.smtp`；`cn.aifei.*` **只在** `aifei` 包；根包公共签名零第三方 / 零框架类型。
- 四层 import 白名单单向：根包只引 JDK 与本模块类型；`internal` 不引 JavaMail；`internal.smtp` 不引 `cn.aifei.*`。
- 全模块禁 `java.sql.*` / `io.undertow.*` / `org.slf4j.*`（含测试）；pom 不声明 DB 坐标与日志绑定实现。
- 主源码与测试源码的类型文件名不得含 `Mail`（根包名 `email` 为小写，不含大写 `Mail`）。

## 技术路线（JavaMail 直接实现，不得替换）

- 发送一律经 `SmtpEmailClient`（`Session` + `MimeMessage` + `javax.mail.Transport.send`）；不引入第二套 SMTP 实现、不引 starter / solon 插件。
- 依赖 `com.sun.mail:javax.mail:1.6.2` 为 `optional`（消费方显式引入），`cn.aifei:aifei:1.1.2` 为 `provided`；缺失时 `EmailPlugin.start()` 抛可读 `EmailException`，不裸抛 `NoClassDefFoundError`。
- 注入单例一律注册**动态委托代理** `internal/DefaultEmailClientProxy`（每次现取 `EmailChannelManager.defaultClient()`）：禁止把具体 `EmailClient` 实例注册进 `AopKit` 单例，否则停止后换配置重新装配会残留旧客户端。注册用类级双检（`synchronized (EmailPlugin.class)`），框架 `addSingletonObject` 不幂等。
- 附件字节经 `ByteArrayDataSource` 内存直传，不落盘、不建临时文件；每次 `send` 新建 `MimeMessage`。
- 同步发送：不新增异步 API、不建线程池、不做重试、不做存储。

## Java 8 双约束

`source` / `target` = `1.8`，主 JAR class major = 52；禁 `var` / `record` / switch 表达式 / text block / `sealed` / instanceof 模式匹配 / `List.of` / `Map.of` / `Set.of`。

## 门禁 14 例（必须全绿）

`javaxMailOnlyInAdapter` / `packageDependencyDirection` / `frameworkOnlyInBridgePackage` / `noSqlOrUndertowInLibrary` / `noSlf4jBinding` / `publicSurfaceExact` / `publicSignaturesNoThirdParty` / `classForNameOnlyInDeps` / `errorMessagesOnlyInErrors` / `java8Compatibility` / `noStarterDependency` / `pluginBridgeContract` / `configKeysOnlyInLoader` / `testSourcesOfflineOnly`。

- 位置 `src/test/java/cn/hg/aifei/email/ArchitectureBoundaryTest.java`；按源码文本断言（注释剥离、路径归一化为 `/`）。
- 模块根目录 `mvn -o clean verify` 必须 0 failure / 0 error（87 例）；`mvn -o dependency:tree` 只含 `docs/design.md` §7.2 允许清单。
- 门禁失败只能修实现或测试细节，不得删减断言、放宽口径；新增例外先改 `docs/design.md` 再改断言。

## 唯一定义点

| 规则 | 唯一位置 | 门禁 |
| --- | --- | --- |
| 异常消息措辞与构造 | `internal/EmailErrors.java` | ⑨ |
| 依赖探测（唯一 `Class.forName`） | `internal/smtp/EmailDeps.java` | ⑧ |
| 配置键解析、7 项选项白名单、默认值与校验 | `aifei/EmailConfigLoader.java` | ⑬ |
| JavaMail 会话构建、TLS 属性、发件地址解析、传输注入点 | `internal/smtp/SmtpClientFactory.java` | — |
| MIME 组装与发送（正文 / 附件 / 异常分类） | `internal/smtp/SmtpEmailClient.java` | — |
| 通道注册表与装配状态 | `internal/EmailChannelManager.java` | — |
| 装配生命周期与单例注册 | `aifei/EmailPlugin.java` | — |

配套约定：`EmailPlugin.start()` 失败先 `EmailChannelManager.clear()` 再上抛；`start/stop` `synchronized` 且幂等；`default-channel` 只在多通道时必填；未知配置键启动即失败。

## 依赖与许可证纪律

| 依赖 | 范围 | 约束 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 消费方自带，仅 `aifei` 包引用 |
| `com.sun.mail:javax.mail:1.6.2` | **`optional`** | 唯一内核，不向下传递；传递 `javax.activation:activation:1.1` |
| `junit:junit:4.13.2` | `test` | 测试与门禁；传递 `hamcrest-core:1.3` 仅测试期 |

- 不声明日志绑定（`slf4j-simple` / `logback` / `log4j`）；不引入 DB / Web 容器 / starter。
- **许可证**：`javax.mail:1.6.2`（CDDL 1.1 + GPL 2.0 with CPE）与 `javax.activation:1.1`（CDDL 1.0 + GPL 2.0 with CPE）法务已确认 CPE 豁免可接受；声明落地 `LICENSE` / `NOTICE` / `README.md`，登记依据见 `docs/design.md` §10 与根 `AGENTS.md`。升级版本、改范围或新增传递依赖须同步更新这三处声明与根登记条目。

## 测试纪律

- 全部单测零外网：经 `internal/smtp/TestHooks.installTransport(FakeEmailTransport)` 捕获 `MimeMessage`（`writeTo` 后重解析断言），不建立 SMTP 连接；测试源码 host 只允许 `127.0.0.1` / `localhost`。
- 每个测试类 `@After` 必须 `EmailChannelManager.clear()` + `TestHooks.resetTransport()`（两者均为进程内静态状态）；不得开启 surefire 并行。
- 新增异常路径须同时补「逐字消息 + cause 保留」断言；修复缺陷须固化为回归用例。
- 不得用弱化断言掩盖已知局限（如真实 SMTP 未联调、TLS 握手未验证），局限须记录在 `docs/testing.md`。

## 验证命令（模块根目录）

```bash
cd aifei-email
mvn -o clean verify                               # 87 例：0 failure / 0 error
mvn -o test -Dtest=ArchitectureBoundaryTest       # 架构门禁 14 例
mvn -o dependency:tree                            # 依赖口径核对
javap -verbose -classpath target/classes cn.hg.aifei.email.EmailClient | findstr /C:"major version"   # 52
```

## 提交前检查清单

- [ ] `mvn -o clean verify` 0 failure / 0 error（87 例，含门禁 14 例）。
- [ ] 未改动根包 4 类型与 24 个公共成员；如确需改动，已先更新 `docs/design.md`、`docs/testing.md` 与 `README.md`。
- [ ] 未改动 12 条异常消息措辞；新增路径已走 `EmailErrors` 且补断言。
- [ ] 唯一定义点未被复制；未新增依赖、未引入 Java 8 之后的语法 / API。
- [ ] 未放宽门禁；未提交构建产物 / IDE 文件 / 日志 / 凭据；`git status` 无 `AD` 残留。
- [ ] `README.md` / `docs/*` / `AGENTS.md` 与代码一致（含「极简」章节）。

## 极简约束

- 公共面精确根包 4 类型（24 个公共成员）；不得新增公共类型、方法、配置键或 SPI；公共签名零第三方 / 零框架类型。
- 发送一律经 `SmtpEmailClient` 的 JavaMail 实现；不得自研 SMTP 协议或用等价替身顶替；`javax.mail` 保持 `optional`，`aifei` 保持 `provided`。
- 注入必须使用动态委托代理，禁止把具体客户端注册进 `AopKit` 单例；注册双检保持类级。
- 配置解析、异常消息、依赖探测、会话构建、MIME 组装各只在唯一定义点实现；保持同步发送、零存储、零线程池、零文件系统依赖、零日志绑定。
- 只解决当前 7 个配置选项；不预留未使用的扩展点、模板机制、重试参数或结果对象；交付前按 [docs/极简设计准则.md](../docs/极简设计准则.md) 第四章对照 diff 复核并同步文档。
