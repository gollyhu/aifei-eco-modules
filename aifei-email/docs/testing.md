# aifei-email 测试文档

本文给出测试分层、用例清单、离线手段与复现命令。判据：模块根目录 `mvn -o clean verify` **0 failure / 0 error**（87 例）。

## 一、测试分层

测试共 11 个文件、约 3075 行、**87 例**（7 个测试类 + 4 个支撑类）：

| 层 | 测试类（例数） | 判据 |
| --- | --- | --- |
| 架构门禁 | `ArchitectureBoundaryTest`（14） | 全绿；按源码文本断言分层边界与唯一定义点，**不得删减或放宽**（清单见 [AGENTS.md](../AGENTS.md)） |
| 发送契约 | `SendContractTest`（15） | 纯文本 / HTML / 双正文 / 附件 / 命名通道 / 并发；捕获的 MIME 结构与内容逐项断言 |
| 装配生命周期 | `PluginLifecycleTest`（9） | 启动可用、停止拒绝、双幂等、失败回滚、重装配跟随 |
| 配置校验 | `ConfigValidationTest`（19） | 发现、键形状、通道名、选项白名单、必填、端口、TLS、默认通道；消息含键名与原值 |
| 依赖缺失 | `DependencyMissingTest`（5） | 可读异常、无 `NoClassDefFoundError` 逸出、隔离手段有效 |
| 异常契约 | `ExceptionContractTest`（13） | 12 条消息逐字 + cause 保留 + 分类判据 + 不泄漏第三方类名 |
| 公共面契约 | `PublicApiContractTest`（12） | 根包 4 类型、24 个公共成员、门面形态、签名零第三方 / 框架类型、不可变与字节克隆 |
| 字节码 | `javap -verbose` 抽查（构建期人工） | `EmailClient` / `EmailKit` / `EmailPlugin` / `EmailDeps` 均 major 52 |
| 依赖树 | `mvn -o dependency:tree`（构建期人工核对） | 仅 §7.2 允许清单 |

**实测结果**（`aifei-email/` 内 `mvn -o clean verify`）：

```text
Tests run: 14, Failures: 0, Errors: 0  -- ArchitectureBoundaryTest
Tests run: 19, Failures: 0, Errors: 0  -- ConfigValidationTest
Tests run:  5, Failures: 0, Errors: 0  -- DependencyMissingTest
Tests run: 13, Failures: 0, Errors: 0  -- ExceptionContractTest
Tests run:  9, Failures: 0, Errors: 0  -- PluginLifecycleTest
Tests run: 12, Failures: 0, Errors: 0  -- PublicApiContractTest
Tests run: 15, Failures: 0, Errors: 0  -- SendContractTest
Tests run: 87, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

## 二、离线与隔离手段

- **捕获型 Transport**：`support/FakeMailTransport` 实现 `SmtpEmailClient.Transport`，收集 `MimeMessage` 并 `writeTo` 后重解析，提供 `subject()` / `rawSubject()` / `fromAddress()` / `fromPersonal()` / `recipients(type)` / `bodyContentTypes()` / `plainBody()` / `htmlBody()` / `attachments()`（`Leaf`：`fileName()` / `contentType()` / `bytes()` / `text()` / `rawDisposition()`）与 `failWith(...)` / `clearFailure()` / `count()` / `last()` / `all()`。**不建立任何 SMTP 连接**。
- **同包钩子**：`internal/smtp/TestHooks`（与库适配层同包，测试源码）调用包级注入点——`installTransport(...)` → `SmtpClientFactory.setTransport`、`resetTransport()` → 传 `null` 恢复默认发送、`requireMail(ClassLoader)` → `EmailDeps.requireMail(loader)`。
- **隔离类加载器**：`support/IsolatedClassLoaders` 屏蔽 `javax.mail.*` / `javax.activation.*`，用于复现依赖缺失。
- **配置构造**：`support/TestProps` 构造 `Prop`，键值经 `Properties` 直接写入。
- **静态状态复位**：`EmailChannelManager`（通道注册表 + 默认通道 + `started`）与 `SmtpClientFactory.transport` 为进程内静态状态，**每个测试类 `@After` 必须 `EmailChannelManager.clear()` + `TestHooks.resetTransport()`**，故测试类必须串行执行（不得开启 surefire 并行）。
- **门禁 ⑭**：测试源码 `http(s)://` 字面量 host 只允许 `127.0.0.1` / `localhost`。

## 三、用例清单

### `SendContractTest`（15 例）— AC-01 / AC-02 / AC-03

| 用例 | 断言要点 | AC |
| --- | --- | --- |
| `sendsPlainTextWithRecipientsAndCopies` | 多收件人 / 抄送 / 密送进入 MIME；纯文本正文 `text/plain`；主题按 UTF-8 | AC-01 |
| `sendsHtmlContentOnly` | 仅 `html` 时正文为 `text/html; charset=UTF-8` | AC-01 |
| `sendsPlainAndHtmlAsAlternativeWithPlainFirst` | 双正文为 `multipart/alternative`，**`text/plain` 在前、`text/html` 在后** | AC-01 |
| `sendsAttachmentBytesWithDecodedFileName` | 附件字节一致、文件名可还原、内容类型 `application/octet-stream`、顶层 `multipart/mixed` | AC-01 |
| `encodesNonAsciiAttachmentNameWithRfc2047` | 中文附件名按 RFC 2047 编码，解码还原原名 | AC-01 |
| `sendsPlainAndHtmlAndAttachmentAsMixedMultipart` | 正文（alternative）+ 附件共存时顶层为 `multipart/mixed`，结构顺序正确 | AC-01 |
| `sendsMessageWithoutBody` | 无 `body` 无 `html` 时按空纯文本发送 | AC-01 |
| `ignoresBlankAddressesAndEmptyAttachments` | 空白地址、`null` / 空数组附件在构建期被忽略，不产生多余部件 | AC-01 |
| `encodesSubjectAndNickNameWithUtf8` | 主题与发件人显示名按 UTF-8 编码并还原 | AC-01 |
| `rejectsNullMessageOnFacadeProxyAndClient` | `EmailKit.use().send(null)` / 注入代理 `send(null)` / 具体客户端 `send(null)` 均逐字 `message must not be null` | AC-07 |
| `rejectsInvalidRecipientAddress` | `to` / `cc` / `bcc` 非法地址逐字 `invalid address: <raw>` | AC-07 |
| `rejectsInvalidFromAddressAtStartup` | 发件地址非法在 `start()` 逐字 `invalid address: <raw>` | AC-07 |
| `createsDistinctMimeMessagePerSend` | 每次 `send` 新建 `MimeMessage`，两次发送不共享同一实例 | §5.3 |
| `sendsConcurrentlyWithoutCrossTalk` | 8 线程并发发送：各自字节 / 主题 / 收件人不串扰 | §5.3 |
| `sendsThroughNamedChannelWithItsOwnSender` | 命名通道走自己的客户端与发件地址，`channelName()` 正确 | AC-02 |

### `PluginLifecycleTest`（9 例）— AC-04 / AC-05

| 用例 | 断言要点 | AC |
| --- | --- | --- |
| `startExposesDefaultAndNamedChannels` | 启动后 `use()` 为默认通道、`use(name)` 可用、`channels()` 含全部通道 | AC-04 |
| `startIsIdempotent` | 连续两次 `start()` 不重建客户端、状态不叠加 | AC-04 |
| `stopIsIdempotent` | 连续两次 `stop()` 无副作用，注册表为空 | AC-04 |
| `stopRejectsFacadeProxyAndHeldClient` | 停止后 `use()` / `use(name)` / `channels()` / `send` / 代理 `channelName()` / 已持有客户端 `send` 均逐字 `notStarted`，且不触发投递 | AC-04 |
| `failedStartLeavesNoResidueAndCanRecover` | 配置非法启动失败后：注册表空、默认通道空、`isStarted()` 为 false；修正配置后同一实例可重新装配并发送 | AC-05 |
| `stopThenStartAppliesNewDefaultChannel` | 停止 → 改 `email.default-channel` → 重启后默认通道切换，原默认通道仍可经 `use(name)` 取用 | AC-04 |
| `injectedSingletonDelegatesToDefaultChannel` | `@Inject` 单例（`AopKit` 取回）为 `DefaultEmailClientProxy`，`channelName()` 为默认通道 | AC-04 |
| `injectedSingletonFollowsDefaultChannelAfterRestart` | 停止 → 换配置 → 重启后注入单例自动指向新默认通道，无需重启应用 | AC-05 |
| `channelsReturnsImmutableSnapshot` | `channels()` 返回不可变快照，外部修改不影响注册表 | §5.1 |

### `ConfigValidationTest`（19 例）— AC-05

| 用例 | 断言要点 |
| --- | --- |
| `rejectsEmptyConfigWhenNoChannelDeclared` | 无任何 `email.` 通道键 → `email.<name>.host` 必填，原值 `<empty>` |
| `rejectsMissingHostKey` | 缺 `host` → 完整键名 + `<empty>` |
| `rejectsBlankHostValue` | `host` 置空白 → 原值 `<empty>` |
| `rejectsMissingFromKey` | 缺 `from` → 完整键名 + `<empty>` |
| `rejectsKeyWithoutOptionSegment` | 键形如 `email.notice`（无选项段） → reason `expected email.<name>.<option>` |
| `rejectsKeyWithMalformedSegments` | 多点 / 空段 → 同上形状错误 |
| `rejectsInvalidChannelName` | 通道名含非法字符 → reason `invalid channel name` |
| `rejectsUnknownOption` | 选项不在 7 项白名单（如 `smtp-server`） → reason `unknown option` |
| `rejectsNonNumericPort` | `port=not-a-number` → reason `must be an integer between 1 and 65535` |
| `rejectsPortOutOfRange` | `port=0` / `70000` → 同上 |
| `rejectsInvalidTlsValue` | `tls=none2` → reason `must be one of ssl, starttls, none` |
| `rejectsUsernameWithoutPassword` | 有 `username` 无 `password` → `email.<name>.password` 必填 |
| `rejectsMultipleChannelsWithoutDefaultChannel` | 多通道缺 `email.default-channel` → reason `required when multiple channels are declared` |
| `rejectsUnknownDefaultChannel` | 默认通道不在已发现通道内 → reason `unknown channel` |
| `acceptsSingleChannelWithoutDefaultChannel` | 单通道免写默认通道，取唯一通道 |
| `acceptsMultipleChannelsWithExplicitDefaultChannel` | 多通道显式默认通道启动成功，`channels()` 含全部通道 |
| `acceptsMinimalChannelConfigUsingDefaults` | 仅 `host` + `from` → 端口 465、TLS `ssl`、无认证 |
| `ignoresKeysOutsideConfigPrefix` | 非 `email.` 前缀键不影响装配 |
| `normalizesChannelConfigValues` | `host` / `from` / `nick-name` 去空白，空白 `username` 归一 `null` |

### `DependencyMissingTest`（5 例）— AC-06

| 用例 | 断言要点 |
| --- | --- |
| `reportsMissingMailCoreAsReadableException` | 隔离加载器屏蔽 `javax.mail` → 抛 `EmailException`，消息逐字 `email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies`，非 `NoClassDefFoundError` |
| `reportsMissingActivationFramework` | 仅屏蔽 `javax.activation` 同样报依赖缺失 |
| `passesWhenMailCoreIsPresent` | 正常类路径探测通过（防「恒失败」假通过） |
| `isolatedLoaderReallyHidesMailCore` | 隔离加载器确实屏蔽 `javax.mail.Session`（验证隔离手段有效） |
| `missingDependencyIsNeverSilent` | 探测失败不被吞掉，`start()` 直接抛异常且不留下装配状态 |

### `ExceptionContractTest`（13 例）— AC-07（12 条消息逐字）

| 用例 | 断言要点 |
| --- | --- |
| `propNullMessage` | 场景 1：`email: prop can not be null` |
| `messageNullMessage` | 场景 2：`email: message must not be null` |
| `emptyRecipientsMessage` | 场景 3：`email: recipient list must not be empty` |
| `blankSubjectMessage` | 场景 4：`email: subject must not be blank` |
| `notStartedMessage` | 场景 7：`email: plugin not started or stopped, call EmailPlugin.start() first` |
| `channelNotFoundMessage` | 场景 8：`email: channel not found: <name>`，`null` 名显示 `<empty>` |
| `invalidAddressMessage` | 场景 10：`email: invalid address: <raw>`（收件人与发件地址两处入口） |
| `smtpErrorMessageKeepsCause` | 场景 11：`email: smtp error on channel <name>, cause: <msg>`，`assertSame` 原异常为 cause |
| `smtpErrorUsesDeepestCauseMessage` | 外层 `MessagingException` 包装时只取最深层消息，消息不含第三方类名 |
| `networkErrorMessageKeepsCause` | 场景 12：`email: network error on channel <name>, cause: <msg>`，cause 链含 `IOException` |
| `networkErrorThroughNextExceptionChain` | 网络异常挂在 `MessagingException.getNextException()` 链上（next-only 形态）仍判网络错误 |
| `smtpErrorWithoutCauseMessageShowsPlaceholder` | cause 无可读消息时显示 `<empty>` |
| `allTwelveMessagesAreVerbatim` | 12 条消息全部以 `email: ` 开头、逐字一致、不含 `javax.mail` / `com.sun.mail` / `javax.activation` 类名 |

### `PublicApiContractTest`（12 例）— AC-08 / AC-09

| 用例 | 断言要点 |
| --- | --- |
| `rootPackageHasExactlyFourTypes` | 根包 `.java` 集合精确等于 4 个文件 |
| `rootPublicMemberCountIsTwentyFour` | 根包公共成员（含内部 `Builder` 与异常构造器）精确 24 个 |
| `emailClientIsMinimalInterface` | 接口；仅 `send`（返回 `void`）/ `channelName`；无受检异常 |
| `emailKitExposesUseChannelsAndSend` | `final` + 私有构造 + 公共方法全 `static`；方法集合 = `use()` / `use(String)` / `channels()` / `send(EmailMessage)` |
| `emailMessageIsImmutableWithInternalBuilder` | `final`；无公共构造器；唯一内部类 `cn.hg.aifei.email.EmailMessage$Builder` 且 `public static` |
| `accessorsHaveNoGetPrefix` | 访问器为 `to` / `cc` / `bcc` / `subject` / `body` / `html` / `attachments`，无 `get` 前缀 |
| `builderMethodsAreFluent` | `Builder` 全部 setter 返回 `Builder` |
| `emailExceptionIsUncheckedWithTwoConstructors` | `final` + `RuntimeException` 子类；仅有 `(String)` 与 `(String, Throwable)` 两个公共构造器 |
| `publicSignaturesUseOnlyJdkAndModuleTypes` | 反射遍历根包 + `Builder` 公共方法：返回 / 参数类型只允许 `java.*` 与 `cn.hg.aifei.email.*`，且无受检异常 |
| `builderIgnoresBlankAddressesAndEmptyAttachments` | 空白地址、`null` / 空数组附件被忽略 |
| `builderRejectsIncompleteMessages` | 构建期拒绝空收件人、空白主题 |
| `builderEnforcesImmutabilityAndDefensiveByteCopy` | 列表 / 附件 Map 结构不可变；附件字节在构建期与每次 `attachments()` 读取时均复制 |

### `ArchitectureBoundaryTest`（14 例）— AC-08 / AC-10 / AC-11 / AC-12 / AC-13

断言清单见 [AGENTS.md](../AGENTS.md) 与 [docs/design.md](design.md) §6。要点：JavaMail 类型仅限 `internal/smtp/`，`cn.aifei.*` 仅限 `aifei/`，四层 import 白名单单向，全模块禁 `java.sql.` / `io.undertow.` / `org.slf4j.`，根包 4 类型精确相等且无 `Mail*` 残留，`Class.forName` 与异常前缀唯一，Java 8 底线，pom 无 starter / 旧内核，接入构件存在，配置键唯一，测试零外网。

## 四、AC 覆盖总表

| AC | 判定条件（摘要） | 验证通道 |
| --- | --- | --- |
| AC-01 | 发送能力（纯文本 / HTML / 双正文 / 多收件人 / 抄送密送 / 附件字节 / 失败抛可读异常） | `SendContractTest` + `ExceptionContractTest` |
| AC-02 | 多通道独立实例；默认通道由配置指定；切换只改 `use(name)` | `SendContractTest` / `PluginLifecycleTest` |
| AC-03 | 换 SMTP 服务器只改配置，业务代码零改动 | `SendContractTest` |
| AC-04 | 启动可用 / 停止拒绝 / 双幂等 / 注入单例委托默认通道 | `PluginLifecycleTest` |
| AC-05 | 配置非法启动即失败（消息含键名原值）；失败无残留、可重装配 | `ConfigValidationTest` + `PluginLifecycleTest` |
| AC-06 | 缺内核时可读异常，无裸 `NoClassDefFoundError` | `DependencyMissingTest` + 门禁 ⑧ |
| AC-07 | 12 条异常消息逐字 + cause 保留 + 分类判据 + 不泄漏类名 | `ExceptionContractTest` + 门禁 ⑨ |
| AC-08 | 公共签名零第三方 / 零框架类型；JavaMail 只在校验允许层 | `PublicApiContractTest` + 门禁 ①②③⑦ |
| AC-09 | 根包精确 4 类型、公共成员 24 | `PublicApiContractTest` + 门禁 ⑥ |
| AC-10 | `cn.aifei.*` 仅在接入包 | 门禁 ③ |
| AC-11 | `java.sql.*` / `io.undertow.*` 全模块禁止 | 门禁 ④ |
| AC-12 | class major 52；无 Java 8 之后的语法 / API | 门禁 ⑩ + `javap` 抽查 |
| AC-13 | 依赖树仅允许清单（optional / provided / test） | 门禁 ⑤ ⑪ + `dependency:tree` 人工核对 |
| AC-14 | 模块内 `mvn -o clean verify` 0 failure / 0 error | 构建 |
| AC-15 | 文档齐备 + 根 README 条目 | 文件检查 |
| AC-16 | `aifei-email-demo` 可启动（18190）且六场景可见、零外网 | demo 实测 + 门禁 ⑭（demo 侧） |

> AC-12 / AC-13 由「门禁 + 构建期人工核对」双通道验证，属工具链断言而非 JUnit 用例。

## 五、已知局限

| 局限 | 说明 |
| --- | --- |
| 场景 3 / 4 的触发时机 | 收件人为空与主题空白在 `EmailMessage.Builder.build()` 校验，用例在构建期断言；`send` 期不重复校验 |
| 框架单例用例 | `injectedSingleton...` 两例依赖 aifei `AopKit` 单例语义（`addSingletonObject` 存对象、取回原实例），框架变更需同步调整 |
| 真实 SMTP 未验证 | 全部用例经捕获型 `Transport`，未对真实 SMTP 服务器做端到端联调（零外网纪律）；demo 同为捕获型 `Transport` |
| 静态状态隔离 | 注册表与注入点为进程内静态状态，逐类复位，**不支持测试类并行** |
| TLS 行为 | 会话属性（`mail.smtp.ssl.*` / `starttls.*`）以会话断言与真实 `Session` 属性核对，不建立 TLS 握手 |

## 六、依赖树核对表（`mvn -o dependency:tree` 实测）

```text
io.github.gollyhu:aifei-email:jar:1.0.0-SNAPSHOT
+- cn.aifei:aifei:jar:1.1.2:provided
+- com.sun.mail:javax.mail:jar:1.6.2:compile (optional)
|  \- javax.activation:activation:jar:1.1:compile
\- junit:junit:jar:4.13.2:test
   \- org.hamcrest:hamcrest-core:jar:1.3:test
```

| 条目 | 范围 | 判定 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 允许清单（`docs/design.md` §7.2） |
| `com.sun.mail:javax.mail:1.6.2` | `optional` | 允许清单；不向下游传递 |
| `javax.activation:activation:1.1` | `compile`（`javax.mail` 传递） | 随 `javax.mail` 引入；`javax.mail` 不传递故不进入消费方运行时 |
| `junit:junit:4.13.2` | `test` | 允许清单 |
| `org.hamcrest:hamcrest-core:1.3` | `test`（由 `junit` 传递） | 允许清单；仅测试期 |

> **AC-13 结论：PASS。** 除 `aifei`（provided）与 `javax.mail`（optional）外无第三方 compile / runtime 依赖，无日志绑定、无 starter、无 DB 坐标。

## 七、复现命令（模块根目录）

```bash
cd aifei-email && mvn -o clean verify                                  # 87 例，期望 0 failure / 0 error
cd aifei-email && mvn -o test -Dtest=ArchitectureBoundaryTest          # 门禁 14 例
cd aifei-email && mvn -o test -Dtest=ExceptionContractTest             # 异常契约 13 例
cd aifei-email && mvn -o dependency:tree                               # 依赖口径核对
javap -verbose -classpath aifei-email/target/classes cn.hg.aifei.email.EmailClient | findstr /C:"major version"   # 52
```

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
