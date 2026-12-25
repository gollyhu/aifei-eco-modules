# aifei-ijpay 测试文档

> 面向测试维护者：测试策略、测试基础设施、用例清单、验收标准（AC）↔ 用例 ↔ 结果映射、执行命令与结果。
> 契约事实来源见 [`design.md`](design.md)，需求与验收标准见 [`prd.md`](prd.md)。

---

## 1. 测试策略

| 维度 | 做法 |
| --- | --- |
| **零外网** | `src/test/java` 不出现 `http://` / `https://` 字面量（门禁 `a04OfflineOnly` 扫描）；需要网关地址时复用主源码 `IjpayGateways` 常量或由 `"https" + "://"` 拼接；单测只做本地密码学运算、配置解析与对象透传断言，不发起任何网络请求 |
| **密钥与证书现场生成** | `IjpayTestCrypto` 在运行期生成 2048 位 RSA 密钥对（旧 / 新两组）与自签 X.509 证书（固定 CN、固定序列号、有效期 2020–2040），并提供签名侧工具；仓库内不存放任何凭据 / 二进制夹具 |
| **签名侧独立判据** | 支付宝待签串按公开规范独立实现（键名升序、跳过空键空值、排除 `sign` / `sign_type`）；Stripe 签名按 `t=<秒>.<payload>` 的 HMAC-SHA256 独立计算；PayPal 签名按 `transmissionId\|transmissionTime\|webhookId\|crc32(body)` 用 JDK `Signature("SHA256withRSA")` 生成；QQ / 银联 / XPay 用 `WxPayKit.createSign`，富友用 `FuiYouPayCore.createSign`，京东用 `VerifySignatureUtl.encryptMerchant`（均为渠道官方签名侧工具，不是被测模块代码） |
| **手工桩，不引 mock 框架** | 依赖纪律只允许 `junit:junit` 一项测试依赖。交易委托替身由 `internal.channels` 包内测试类实现各通道内嵌的包级委托接口（`Alipay3Channel.Api` 等），通过包级构造重载注入；`Alipay3TradeApiStub` 是可复用的支付宝 V3 委托桩 |
| **验签不桩** | 验签始终走渠道原生实现：`AlipaySignature.rsaCheckV1`（V3 / V2）、`StripeClient#constructEvent`、`WxPayKit.verifyNotify`、`VerifySignatureUtl.decryptMerchant`、`FuiYouPayCore.verifyNotify`、PayPal 通道的 JDK `SHA256withRSA` |
| **状态隔离** | 每个用例前换入全新 `AopFactory`（避免同一 JVM 重复注册单例冲突）、换入 `NoOpLogFactory` 静默日志、`IjpayChannelManager.clear()`、`PayPalApiConfigKit.removeAllApiConfig()`；用例后停止插件并还原环境。PayPal 通道用例在 `finally` 中调用 `unregister()` |
| **门禁扫描** | `ArchitectureBoundaryTest` + `PassthroughGateTest` 以源码文本扫描（先剥离注释）与反射 / 产物字节码断言包边界、公共面名单与白名单、Java 8 基线、依赖纪律、离线与文档禁用词；路径为模块根相对路径，`surefire` 的 `workingDirectory` 已固定为 `${project.basedir}` |
| **依赖侧断言** | `IjpayDepsBytecodeTest` 解析 classpath 上的 JAR（必要时按测试执行器清单的 `Class-Path` 展开），逐条读取 `.class` 的 major（跳过 `module-info.class` 与 `META-INF/versions/**`），并断言 `dom4j:2.1.5`、`bcprov-jdk18on:1.86`、`stripe-java:34.1.0`、IJPay 各构件 `3.0.0` 存在且旧坐标 / 旧版本不存在 |

---

## 2. 测试基础设施

| 文件 | 职责 |
| --- | --- |
| `support/IjpayTestCrypto.java` | RSA 密钥对与自签 X.509 证书生成、PKCS#8 PEM / 裸 Base64、证书序列号计算、支付宝待签串与签名、表单报文体编码、Stripe HMAC 签名头、PayPal 签名原文签名 |
| `support/NoOpLogFactory.java` | 测试期静默日志工厂（动态代理空实现），用例后还原 |
| `support/IjpayTestProps.java` | `pay.*` 测试配置工厂：各通道最小合法配置、十通道合并配置、回调地址常量、键名拼接与删键 |
| `support/IjpayTestEnv.java` | 装配助手：`Prop` 包装、容器工厂替换 / 还原、注册表清空、插件启停 |
| `internal/channels/Alipay3TradeApiStub.java` | 支付宝 V3 交易委托手工桩：可配置返回值 / 异常并记录入参与调用次数 |

---

## 3. 用例清单

测试源码共 19 个文件：14 个测试类 + 4 个支持类 + 1 个桩。各测试类用例数与覆盖点：

| 测试类 | 用例数 | 覆盖点 | 关键方法 |
| --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 10 | 公共面名单精确（根包 4 / client 9 / spi 2）、第三方类型白名单 24 项精确、包边界、Java 8 字节码与语法、依赖 18 项 + exclusion 6 项、无容器产物、文档禁用词、无进程级全局状态（仅 PayPal 通道登记例外）、离线 |
| `PassthroughGateTest` | 2 | 无交易结果值对象 / 结果映射 / 金额换算 / 响应归一、通道内无 Map 改写；公共签名类型 ⊆ 白名单 ∪ 模块公共类型，无裸 `Object` / `JSONObject` / `okhttp3` / `internal` |
| `IjpayDepsBytecodeTest` | 2 | classpath 全部 JAR 可加载 class major ≤ 52；坐标锁定（无旧 `dom4j:dom4j` / `bcprov-jdk15on`，锁定版本与 IJPay 3.0.0） |
| `IjpayPluginTest` | 12 | 构造校验、单通道装配与默认单例、十种类型装配、非法 type 列合法值、缺键启动失败无半装配态、PayPal 失败回滚注销、幂等启停、证书模式、V2 通道、多通道默认通道校验、零通道 |
| `IjpayKitTest` | 10 | 按名取用同实例、默认通道与清单、单通道自动默认、未装配 / 停止全失败、未知通道、null clientType、类型不匹配、`wxpay` 占位、清单不可变 |
| `internal/IjpayChannelConfigTest` | 23 | 全局键默认值 / 超时校验、通道推导 / 默认通道、通道快照、各类型必填键、`@file:` 展开与错误、`classpath:` 拒绝、PayPal `env` 归一、支付宝公钥 / 证书模式、环境与网关校验、签名方式 / 字符集 / 签名类型、凭据必填、`verify.<n>` 连续性与成对、`cert-sn` 一致性与格式、证书脱敏、候选凭据选择（轮换 / 单证书 / 多证书不猜测） |
| `internal/IjpayErrorsTest` | 9 | 全部消息模板、凭据类键与未知键脱敏、`cert-sn` 前缀、成因不进消息正文、异常构造 |
| `internal/IjpayDepsTest` | 4 | 依赖齐备时逐个探测到约定类型；缺类 → 带坐标的 `IjpayException`；`NoClassDefFoundError` → 同异常；`linkageFailure` 按 type 映射坐标 |
| `internal/AlipayVerifyTest` | 8 | V3 公钥模式通过 / 篡改 / 缺签名 / 签名类型 / 凭据不匹配 / 空白；V3 证书模式 `cert-sn` 匹配 / 未知 / 单证书；轮换与移除；单组异常不中断；多证书不猜测；V2 公钥与证书模式；入参不变与重复稳定；多通道交替与并发零串扰 |
| `internal/ChannelVerifyTest` | 9 | Stripe HMAC 签名与失败分支；PayPal 签名、注册 / 注销、证书不匹配；京东字典序签名；富友 MD5 签名；QQ / 银联 / XPay 的 `WxPayKit` 验签；JSON 拍平与标准键写入 |
| `IjpayNotifyTest` | 7 | 事件字段归一与参数表不可变副本；支付宝交易 / 退款事件与 `verify` / `verifyAndParse` 差异；未知 / 未装配 / 占位通道；失败告警一次且不泄漏报文；Stripe 与 PayPal JSON 事件字段与类型判定 |
| `IjpayHandlerTest` | 9 | 支付宝 200 / `success` 与监听器各 1 次；验签失败与空报文 400 / `failure` 且 0 次；与验签门面共用核心；Stripe 与 PayPal 空串应答；非法路径 400；监听器抛 `IjpayException` → 400 且停止分发；null 监听器与 null io；`wxpay` 占位 400 |
| `internal/channels/ClientPassthroughTest` | 9 | 九个落地通道经注入委托验证：原生对象直出（同一对象）、入参原样传递、原生异常原样外抛、null 入参前置拦截且不触达委托；PayPal 通道配置传递、注册与注销 |
| `ClientContractTest` | 4 | 公共类型方法集合与关键签名（返回值 / 声明异常）；通道类型 ↔ 客户端接口绑定、跨类型不匹配、`wxpay` 占位；全部客户端方法的 null 入参提示 |

**门禁用例清单**（必须保留全部方法名与数量，不得 `@Ignore` / 跳过）：

- `ArchitectureBoundaryTest`：`g01PublicSurfaceExact`、`g02PublicSurfaceThirdPartyWhitelist`、`g03NoSqlNoWeixinNoPayNoWxpay`、`g04LayerBoundary`、`g05Java8AndBytecode`、`g06DependencyDiscipline`、`a01NoContainerArtifacts`、`a02NoForbiddenDocWord`、`a03NoGlobalMutableState`、`a04OfflineOnly`
- `PassthroughGateTest`：`g07NoResultValueObjectsNoMappingNoConversion`、`g08PublicSignatureTypes`
- `IjpayDepsBytecodeTest`：`classpathClassesAreJava8`、`dependencyCoordinatesPinned`

---

## 4. AC 编号 ↔ 用例 ↔ 结果

执行环境：Windows，`C:\Workspace\github\aifei-eco-modules\aifei-ijpay`，`mvn -o clean verify`（离线，Java 8 目标字节码在本机较高版本 JDK 上以 `source/target 1.8` 编译）。

| AC 编号 | 用例（测试类#方法 / 门禁） | 结果 |
| --- | --- | --- |
| `AC-01` 装配与生命周期 | `IjpayPluginTest#shouldAssembleSingleChannelAndRegisterDefaultSingleton`、`#shouldFailFastOnMissingKeyWithoutHalfState`、`#shouldBeIdempotentOnStartAndStop`、`#shouldAssembleCertificateModeChannels`、`#shouldAssembleAlipay2Channel`；`IjpayKitTest#shouldFailAfterStop`；`IjpayChannelConfigTest`（全部配置校验）；`ArchitectureBoundaryTest#g01PublicSurfaceExact` | 通过 |
| `AC-02` 类型矩阵 | `IjpayPluginTest#shouldAssembleAllTenChannelTypes`、`#shouldRejectInvalidTypeWithLegalValues`；`IjpayKitTest#shouldRejectWxpayPlaceholderOnUse`；`IjpayNotifyTest#shouldRejectUnknownUnstartedAndPlaceholderChannels`；`IjpayHandlerTest#shouldReplyEmptyAckForWxpayPlaceholder` | 通过 |
| `AC-03` 客户端取用 | `IjpayKitTest#shouldUseChannelByNameAndReturnSameInstance`、`#shouldReturnDefaultClientAndMatchDefaultChannel`、`#shouldAutoPickSingleChannelAsDefault`、`#shouldRejectEverythingWhenNotStarted`、`#shouldRejectUnknownChannel`、`#shouldRejectNullClientType`、`#shouldRejectClientTypeMismatch`；`ClientContractTest#shouldBindChannelTypesToClientInterfaces` | 通过 |
| `AC-04` 交易透传 | `PassthroughGateTest#g07NoResultValueObjectsNoMappingNoConversion`、`#g08PublicSignatureTypes`；`ClientContractTest#shouldDeclareExactClientInterfaces`；`ClientPassthroughTest`（九通道原生对象直出与异常透传） | 通过 |
| `AC-05` 动作覆盖 | `IjpayPluginTest#shouldAssembleAllTenChannelTypes`；`ClientPassthroughTest#shouldPassThroughAlipay3Channel`、`#shouldPassThroughAlipay2Channel`、`#shouldPassThroughStripeChannel`、`#shouldPassThroughQqChannel`、`#shouldPassThroughJdpayChannel`、`#shouldPassThroughUnionpayChannel`、`#shouldPassThroughFuiyouChannel`、`#shouldPassThroughXpayChannel`、`#shouldPassThroughPaypalChannel`；`ClientContractTest#shouldRejectNullParametersOnAllClients`；`PassthroughGateTest#g07...`（零金额换算 / 映射） | 通过 |
| `AC-06` 验签委托 | `AlipayVerifyTest#shouldVerifyAlipay3KeyModeSignature`、`#shouldVerifyAlipay2KeyAndCertModes`、`#shouldNotModifyInputAndKeepResultsStable`；`ChannelVerifyTest`（Stripe / PayPal / 京东 / 富友 / QQ / 银联 / XPay）；`IjpayNotifyTest#shouldDistinguishVerifyFalseAndVerifyAndParseFailure`、`#shouldWarnOnceOnVerifyFailureWithoutLeakingBody`；`ArchitectureBoundaryTest#g01PublicSurfaceExact`（唯一验签门面） | 通过 |
| `AC-07` 轮换与证书 | `AlipayVerifyTest#shouldRotateVerifyKeysAndFailAfterRemoval`、`#shouldContinueRotationWhenOneCredentialFails`、`#shouldVerifyAlipay3CertModeWithCertSn`、`#shouldNotGuessWhenMultipleCertsWithoutCertSn`；`IjpayChannelConfigTest#shouldValidateDeclaredCertSn`、`#shouldValidateVerifyKeySequenceAndPairing`、`#shouldSelectVerifyCandidatesByRotationAndCertSn` | 通过 |
| `AC-08` 多应用隔离 | `AlipayVerifyTest#shouldIsolateMultipleChannelsSequentiallyAndConcurrently`；`ArchitectureBoundaryTest#a03NoGlobalMutableState`、`#g04LayerBoundary`；`IjpayPluginTest#shouldUnregisterPaypalWhenLaterChannelFails`；`ChannelVerifyTest#shouldVerifyPaypalWebhookSignatureAndRegisterConfig` | 通过 |
| `AC-09` 统一事件与 HIO 闭环 | `IjpayNotifyTest#shouldNormalizeFieldsAndDefensivelyCopyParams`、`#shouldParseAlipayTradeAndRefundEvents`、`#shouldParseStripeEventsFromJson`、`#shouldParsePaypalEventsFromJson`；`IjpayHandlerTest#shouldDispatchOnceAndReplySuccessForAlipay`、`#shouldReplyFailureAndNotDispatchWhenVerifyFails`、`#shouldShareVerifyCoreWithNotifyKit`、`#shouldReplyEmptyAckForJsonChannels`、`#shouldReplyEmptyAckForPaypal`、`#shouldReplyFailureWhenListenerThrowsIjpayException`、`#shouldReplyFailureForIllegalPath` | 通过 |
| `AC-10` 依赖缺失 | `IjpayDepsTest#shouldProbeAllExpectedClassesWhenDependenciesPresent`、`#shouldConvertMissingClassToReadableException`、`#shouldConvertNoClassDefFoundErrorToReadableException`、`#shouldMapLinkageErrorToChannelCoordinate` | 通过 |
| `AC-11` 依赖纪律 | `ArchitectureBoundaryTest#g06DependencyDiscipline`；`IjpayDepsBytecodeTest#dependencyCoordinatesPinned`、`#classpathClassesAreJava8` | 通过 |
| `AC-12` 门禁与构建 | `ArchitectureBoundaryTest`（10 例全部）；`PassthroughGateTest`（2 例）；`IjpayDepsBytecodeTest`（2 例）；`mvn -o clean verify` → Tests run: 118, Failures: 0, Errors: 0, Skipped: 0 | 通过 |
| `AC-13` 错误语义 | `ClientPassthroughTest`（原生异常同一实例原样外抛、null 入参 `IjpayException`）；`IjpayErrorsTest`（全部消息模板与脱敏）；`IjpayChannelConfigTest#shouldMaskInvalidCertificateContent`、`#shouldRejectInvalidCredentialFileReferences`；`ClientContractTest#shouldRejectNullParametersOnAllClients` | 通过 |
| `AC-14` 并存零互改 | `ArchitectureBoundaryTest#g03NoSqlNoWeixinNoPayNoWxpay`；`git status` 中 `aifei-pay/` 无改动（本次改动仅涉及 `aifei-ijpay/` 与根 `pom.xml`（例外登记在 `aifei-ijpay/docs/design.md` §4.3）） | 通过 |

---

## 5. 执行命令与结果

在 `aifei-ijpay/` 根目录执行（模块根相对路径依赖此工作目录）：

```bash
mvn -o clean verify                                  # 全量：0 failure / 0 error
mvn -o test -Dtest=ArchitectureBoundaryTest          # 架构门禁（10 例）
mvn -o test -Dtest=PassthroughGateTest               # 透传与公共签名门禁（2 例）
mvn -o test -Dtest=IjpayDepsBytecodeTest             # 依赖字节码与坐标断言（2 例）
mvn -o dependency:tree                               # 核对 18 项直接依赖、scope 与 exclusion
javap -verbose target/classes/cn/hg/aifei/ijpay/IjpayKit.class | grep major   # 52
```

最近一次 `mvn -o clean verify` 结果：

```text
Tests run: 118, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

| 测试类 | Tests run | Failures | Errors | Skipped |
| --- | --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 10 | 0 | 0 | 0 |
| `PassthroughGateTest` | 2 | 0 | 0 | 0 |
| `IjpayDepsBytecodeTest` | 2 | 0 | 0 | 0 |
| `IjpayPluginTest` | 12 | 0 | 0 | 0 |
| `IjpayKitTest` | 10 | 0 | 0 | 0 |
| `IjpayChannelConfigTest` | 23 | 0 | 0 | 0 |
| `IjpayErrorsTest` | 9 | 0 | 0 | 0 |
| `IjpayDepsTest` | 4 | 0 | 0 | 0 |
| `AlipayVerifyTest` | 8 | 0 | 0 | 0 |
| `ChannelVerifyTest` | 9 | 0 | 0 | 0 |
| `IjpayNotifyTest` | 7 | 0 | 0 | 0 |
| `IjpayHandlerTest` | 9 | 0 | 0 | 0 |
| `ClientPassthroughTest` | 9 | 0 | 0 | 0 |
| `ClientContractTest` | 4 | 0 | 0 | 0 |
| **合计** | **118** | **0** | **0** | **0** |

---

## 6. 离线边界与维护注意

- **不测真实交易网络**：`precreate` / `query` / `refund` 等真实渠道调用属于外部服务集成，默认不执行；本模块单测覆盖「原生对象直出、异常原样外抛、null 入参拦截、验签委托与配置校验」。需要联调时在消费方应用内使用真实凭据与沙箱环境验证。
- **不改验签走桩**：验签用例依赖渠道原生 API 的本地密码学运算与真实密钥 / 证书；如替换为桩会失去对原生验签委托的覆盖。
- **Stripe 验签依赖 gson 2.10.1+**：`stripe-java:34.1.0` 的 `constructEvent` 运行时需要 gson 2.10.1；本模块 pom 中 `stripe-java` 声明在 `alipay-sdk-java-v3` 之前，使本地与下游依赖树选中 gson 2.10.1（`alipay-sdk-java-v3` 传递的是 2.9.0）。调整依赖顺序或升级 SDK 后须重新运行 `IjpayDepsBytecodeTest` 与 Stripe 验签用例。
- **测试凭据仅用于验签算法**：`IjpayTestCrypto` 生成的密钥、证书与签名向量只服务于本模块测试，与任何真实商户无关，不得用于生产。
- **协议字面量禁令**：新增测试不得在源码中写完整 `http://` / `https://`；需要地址时用字符串拼接或复用主源码常量，否则 `a04OfflineOnly` 失败。
- **文档同步**：公共行为变更时同步 `docs/design.md`、`README.md` 与本文件的 AC ↔ 用例映射；门禁用例数量只增不减。
- **已知边界**：`stop()` 后容器已注入字段仍持旧实例（测试只断言门面取用失败与旧实例 `channelName()` 不变）；`paypal` 的 `removeApiConfig(clientId)` 后 `_default_key_` 可能残留（测试在每例后调用 `removeAllApiConfig()` 清理）。
