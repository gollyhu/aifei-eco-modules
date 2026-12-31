# aifei-email 开发约束

`aifei-email` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（公共 API 签名、配置键全集、行为契约、门禁断言、许可证依据）。

## 专属硬约束

- 包边界（`ArchitectureBoundaryTest` 强制，不得放宽）：根包 `cn.hg.aifei.email` 精确 4 个公共类型（`EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`，文件名集合精确相等，无 `spi` 包）；`javax.mail.*` / `javax.activation.*` / `com.sun.mail.*` 只在 `internal.smtp`；`cn.aifei.*` 只在 `aifei` 包；根包公共签名零第三方 / 零框架类型。
- 四层 import 白名单单向：根包只引 JDK 与本模块类型；`internal` 不引 JavaMail；`internal.smtp` 不引 `cn.aifei.*`。
- 零泄漏：全模块禁 `java.sql.*` / `io.undertow.*` / `org.slf4j.*`（含测试）；pom 不声明 DB 坐标与日志绑定实现。主源码与测试源码的类型文件名不得含 `Mail`。
- 技术路线（JavaMail 直接实现，不得替换）：发送一律经 `SmtpEmailClient`（`Session` + `MimeMessage` + `javax.mail.Transport.send`）；不引入第二套 SMTP 实现、不引 starter / solon 插件。`com.sun.mail:javax.mail:1.6.2` 为 `optional`（消费方显式引入），`cn.aifei:aifei:1.1.2` 为 `provided`；缺失时 `EmailPlugin.start()` 抛可读 `EmailException`，不裸抛 `NoClassDefFoundError`。
- 注入单例：一律注册动态委托代理 `internal/DefaultEmailClientProxy`（每次现取 `EmailChannelManager.defaultClient()`）；禁止把具体 `EmailClient` 实例注册进 `AopKit` 单例。注册用类级双检（`synchronized (EmailPlugin.class)`）。
- 同步发送：不新增异步 API、不建线程池、不做重试、不做存储；附件字节经 `ByteArrayDataSource` 内存直传，不落盘、不建临时文件；每次 `send` 新建 `MimeMessage`。
- 依赖与许可证：`cn.aifei:aifei:1.1.2` `provided`（消费方自带，仅 `aifei` 包引用）；`com.sun.mail:javax.mail:1.6.2` `optional`（唯一内核，传递 `javax.activation:activation:1.1`）；`junit:junit:4.13.2` `test`；不声明任何日志绑定。`javax.mail:1.6.2`（CDDL 1.1 + GPL 2.0 with CPE）与 `javax.activation:1.1`（CDDL 1.0 + GPL 2.0 with CPE）法务已确认 CPE 豁免可接受；许可声明落在 `LICENSE` / `NOTICE` / `README.md`，登记依据见 `docs/design.md` §10。升级版本、改范围或新增传递依赖须同步更新这三处声明与 `docs/design.md` 登记条目。
- **已声明例外（demo 穿透 `internal`）**：`aifei-email-demo` 对库非公共面的引用共两处：同包桥接类 `cn.hg.aifei.email.internal.smtp.DemoEmailMockBridge`（调用包级 `SmtpClientFactory.setTransport` / `EmailDeps.require`），以及 `cn.hg.aifei.email.demo.mock.MockEmailTransport`（`implements internal.smtp.SmtpEmailClient.Transport`，因 `DemoEmailMockBridge.installTransport(SmtpEmailClient.Transport)` 的入参类型而存在）。两处仅用于离线 mock 注入与依赖探测。原因：公共面不暴露传输替换与依赖探测入口，demo 不为演示索要新公共 API，也不用反射绕开。边界：两处均只随示例工程编译（前者的 `Demo` 前缀是命名标识，后者位于 demo 的 `mock` 包），不进入库 JAR、不扩散到其它类、不构成本库公共面或对外承诺；库不新增公共入口，不为 demo 改动；调用点说明见 `docs/design.md` §9。

## 唯一定义点（不得复制）

| 规则 | 唯一位置 |
| --- | --- |
| 异常消息措辞与构造 | `internal/EmailErrors.java` |
| 依赖探测（唯一 `Class.forName`） | `internal/smtp/EmailDeps.java` |
| 配置键解析、7 项选项白名单、默认值与校验 | `aifei/EmailConfigLoader.java` |
| JavaMail 会话构建、TLS 属性、发件地址解析、传输注入点 | `internal/smtp/SmtpClientFactory.java` |
| MIME 组装与发送（正文 / 附件 / 异常分类） | `internal/smtp/SmtpEmailClient.java` |
| 通道注册表与装配状态 | `internal/EmailChannelManager.java` |
| 装配生命周期与单例注册 | `aifei/EmailPlugin.java` |

配套约定：`EmailPlugin.start()` 失败先 `EmailChannelManager.clear()` 再上抛；`start/stop` `synchronized` 且幂等；`default-channel` 只在多通道时必填；未知配置键启动即失败。

## 门禁与测试

- 门禁（`ArchitectureBoundaryTest`，位于 `src/test/java/cn/hg/aifei/email/`）：`javaxMailOnlyInAdapter` / `packageDependencyDirection` / `frameworkOnlyInBridgePackage` / `noSqlOrUndertowInLibrary` / `noSlf4jBinding` / `publicSurfaceExact` / `publicSignaturesNoThirdParty` / `classForNameOnlyInDeps` / `errorMessagesOnlyInErrors` / `java8Compatibility` / `noStarterDependency` / `pluginBridgeContract` / `configKeysOnlyInLoader` / `testSourcesOfflineOnly`；不得删减断言或放宽口径，新增例外先改 `docs/design.md` 再改断言。
- 全部单测零外网：经 `internal/smtp/TestHooks.installTransport(FakeEmailTransport)` 捕获 `MimeMessage`，不建立 SMTP 连接；测试源码 host 只允许 `127.0.0.1` / `localhost`。
- 每个测试类 `@After` 必须 `EmailChannelManager.clear()` + `TestHooks.resetTransport()`；不得开启 surefire 并行。新增异常路径须同时补「逐字消息 + cause 保留」断言；修复缺陷须固化为回归用例；不得用弱化断言掩盖已知局限（记录在 `docs/testing.md`）。

## 按任务阅读

改动前按任务范围读下表中的章节，并按变更影响范围核对实际入口、调用方和测试；发现需求、文档、代码或测试不一致时，先核实行为与业务依据再一并修正。上述硬约束仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [内部结构、依赖探测与行为契约](docs/design.md#5-内部结构依赖探测与行为契约)、[架构门禁设计（ArchitectureBounda…](docs/design.md#6-架构门禁设计architectureboundarytest)、[依赖与构建](docs/design.md#7-依赖与构建) |
| 改配置、装配或生命周期 | [配置模型（email.）](docs/design.md#4-配置模型email)、[配置键全集](docs/design.md#41-配置键全集)、[2 装配生命周期（EmailPlugin）](docs/design.md#52-装配生命周期emailplugin) |
| 改行为契约、异常语义或核心流程 | [内部结构、依赖探测与行为契约](docs/design.md#5-内部结构依赖探测与行为契约)、[异常语义表（12 条，消息逐字稳定）](docs/design.md#56-异常语义表12-条消息逐字稳定)、[3 发送链路与 MIME 组装（SmtpEmail…](docs/design.md#53-发送链路与-mime-组装smtpemailclient) |
| 改唯一定义点或跨文件规则 | [内部结构、依赖探测与行为契约](docs/design.md#5-内部结构依赖探测与行为契约)、[跨文件约定](docs/design.md#8-跨文件约定) |
| 改测试、用例或验证命令 | [用例清单](docs/testing.md#三用例清单)、[测试分层](docs/testing.md#一测试分层)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置参考](README.md#四配置参考)、[常用用法](README.md#三常用用法)、[依赖、许可证与注意事项](README.md#六依赖许可证与注意事项) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

在 `aifei-email/` 根目录执行：`mvn -o clean verify`；`mvn -o test -Dtest=ArchitectureBoundaryTest`（仅门禁）；`mvn -o dependency:tree`（只含 `docs/design.md` §7.2 允许清单）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 极简约束

- 公共面精确根包 4 类型（24 个公共成员）；不得新增公共类型、方法、配置键或 SPI；公共签名零第三方 / 零框架类型。
- 发送一律经 `SmtpEmailClient` 的 JavaMail 实现；不得自研 SMTP 协议或用等价替身顶替；`javax.mail` 保持 `optional`，`aifei` 保持 `provided`。
- 注入必须使用动态委托代理，禁止把具体客户端注册进 `AopKit` 单例；注册双检保持类级。
- 配置解析、异常消息、依赖探测、会话构建、MIME 组装各只在唯一定义点实现；保持同步发送、零存储、零线程池、零文件系统依赖、零日志绑定。
- 只解决当前 7 个配置选项；不预留未使用的扩展点、模板机制、重试参数或结果对象。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
