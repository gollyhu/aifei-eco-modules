# aifei-http 测试文档

> 版本：1.0.0 ｜ 关联：`docs/design.md`（设计依据）、`README.md`（使用说明）

本文面向测试维护者：说明测试结构、AC 覆盖台账、运行方式与新增约定。契约口径见 `docs/design.md`，开发约束见模块 `AGENTS.md`。

## 运行方式

命令一律在模块根 `aifei-http/` 执行（架构门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                    # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest            # 仅跑架构门禁（15 例）
mvn test -Dtest=HttpConfigTest                      # 单类
mvn test -Dtest=HttpConfigTest#shouldUseDefaultsWhenAbsent   # 单方法
mvn dependency:tree                                 # 断言：aifei(provided) + junit(test)
```

**零外部依赖**：全部用例离线可跑。真实传输与编排用例都只访问 `com.sun.net.httpserver.HttpServer` 绑定的 `127.0.0.1` 随机端口（`support.LoopbackServer`），不注入伪传输实现，也不产生任何外网调用。

## 实测计数

`mvn clean verify` → **`Tests run: 124 / Failures: 0 / Errors: 0 / Skipped: 0`**（JDK 21 编译 target 1.8，主 JAR class major = 52）。

| 测试类 | 例数 | 类型 |
| --- | --- | --- |
| `ArchitectureBoundaryTest` | 15 | 架构门禁（源码文本扫描） |
| `HttpKitTest` | 3 | 单元（静态门面：`use()` / `exec(HttpRequest)`） |
| `HttpPluginTest` | 8 | 单元（装配生命周期） |
| `HttpRequestTest` | 21 | 单元（请求构建器：头覆盖语义、边界与编码） |
| `HttpResponseTest` | 10 | 单元（响应值对象：头表大小写不敏感、同键合并与排序） |
| `internal.JdkHttpClientTest` | 12 | 编排（回环端点 + 端点计数） |
| `internal.HttpCodecTest` | 7 | 单元（编解码） |
| `internal.HttpConfigTest` | 10 | 单元（配置域：5 键默认值 / 非法值 / 未使用键） |
| `internal.HttpResourceTest` | 6 | 单元（资源名） |
| `internal.HttpRetryTest` | 9 | 单元（重试决策） |
| `internal.JdkHttpTransportTimeoutsTest` | 4 | 单元（超时合并） |
| `internal.JdkHttpTransportTest` | 19 | 集成（回环端点，含 gzip 与默认 User-Agent） |

支撑类（不含独立用例）：`support.LoopbackServer`（回环端点：回显 query / 请求头（含 `Accept-Encoding` 与 `User-Agent`）/ 请求体、状态码、延迟、前 N 次 5xx、gzip 响应与解压失败 / 解压后放大样本、302、大响应体、GBK），`support.NoOpLogFactory`（空日志工厂，见「测试环境约定」）。

## 架构门禁（15 例）

`ArchitectureBoundaryTest` 在模块根执行，按源码文本断言，**不得放宽或绕过**：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| ① | `noThirdPartyReference` | 每条 `import` 必须以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.http.` 开头 |
| ② | `frameworkOnlyInBridgePackage` | `cn.aifei.*` 只允许出现在接入包；`cn.aifei.log.*` 另允许出现在 `internal` 的记录点 |
| ③ | `noSqlReference` | 全模块无 `import java.sql.` |
| ④ | `noJvmGlobalPropertyWrite` | 无 `System.setProperty` / `System.getProperties().put`，且不出现 `http.maxConnections` / `http.keepAlive` 字面量 |
| ⑤ | `publicSurfaceExact` | 根包直接子文件精确 6 个、文件名集合精确相等，且 6 个类型均为 `public`（反射口径） |
| ⑥ | `resourceDerivationOnlyInHttpResource` | 除 `internal/HttpResource.java` 外不得同时出现 `getHost()` 与 `getPath()` |
| ⑦ | `jdkTransportOnlyInInternal` | 根包不 import `java.net.URL` / `java.net.HttpURLConnection`；后者只在 `internal` |
| ⑧ | `java8Compatibility` | 无 `List.of(` / `Map.of(` / `Set.of(` / `record ` / `var ` / `"""` / `sealed ` |
| ⑨ | `bridgePackageExists` | 接入包存在且含 `HttpPlugin.java` |
| ⑩ | `testSourcesOfflineOnly` | 测试源码经**五态状态机剥离注释**后，URL 字面量 host 只能是 `127.0.0.1` / `localhost`；协议名大小写不敏感（`HTTPS://` / `Http://` 一并拦） |

> ⑩ 只判定**代码字面量**：注释被剥离后再扫描，故文件头的官方仓库地址不参与判定（注释不发起任何请求）；代码里出现外部地址会被判失败。
>
> **自证用例（样本一律内联拼接构造，不依赖真实文件）**：
>
> | 用例 | 断言 |
> | --- | --- |
> | `shouldFlagExternalUrlInCodeLiteral` | 代码字面量里的外部地址**必被命中**（门禁会失败） |
> | `shouldIgnoreUrlsInsideComments` | 行 / 块注释里的地址不命中；注释里的不成对 `"` 不改变状态（同行代码地址仍被命中，命中数恰为 1） |
> | `shouldKeepSlashesInsideStringAndCharLiteral` | 字符串里的 `//` 不是注释起点（同行后续地址仍命中）；`'"'` 字符字面量不进入字符串态（其后注释内地址不命中） |
> | `shouldFlagSchemeRegardlessOfCase` | `HTTPS://` / `Http://` 同样命中 |
> | `shouldNotFlagPlainSlash` | `10 / 2`、`"a / b"`、端口数字不误判 |

## 测试环境约定

- **超时宽容余量**：connect 侧 `+500ms`，read 侧 `+800ms`（`JdkHttpTransportTest.CONNECT_TOLERANCE_MILLIS` / `READ_TOLERANCE_MILLIS`），读侧**下界再留 `-50ms`**（`READ_START_TOLERANCE_MILLIS`：JDK 轮询前把剩余超时截断到整毫秒，读超时可能提前不到 1ms 触发，下界仍可区分「未等待就失败」）；超时耗时一律用 `System.nanoTime()` 计时（`currentTimeMillis` 粒度不足在 100ms 边界会误判）；超时用例只做单次等待，**不堆叠 `Thread.sleep`**。
- **重试间隔**：所有会触发重试的用例都通过配置把 `http.retry-interval` 置 `0`，避免 200ms 级等待。
- **连接拒绝**：用未监听的回环端口 `http://127.0.0.1:1/x` 制造 `ConnectException`，不依赖外部网络。
- **日志**：模块唯一的记录点是「将重试」时的 `warn`；单测不引入任何日志绑定，故 `JdkHttpClientTest` / `JdkHttpTransportTest` 在类级换入 `support.NoOpLogFactory`（`LogKit` 可插拔），用例结束还原，避免影响其它测试类。生产环境的日志工厂由应用启动流程装配。
- **AC-R-12 的演示域名**：门禁⑩禁止测试源码出现非回环 URL 字面量，故 `api.example.com` 按片段拼接（`"http" + "://" + "api.example.com"`）后交给 `internal.HttpResource` 做纯函数断言，断言值仍是固定字面量 `GET api.example.com/v1/orders`，**不发任何请求**。
- **AC-R-19 的只读展示**：`HttpPluginTest#shouldNotWriteJvmGlobalProperties` 只读 `System.getProperty(...)` 做前后快照比对，不写任何全局属性。

## 新增约定

- 新增用例前先读 `docs/design.md` §5（公共面签名）与 §10（AC 映射）；**不得**为让用例通过而放宽门禁或扩大公共面。
- 真实传输行为放 `internal.JdkHttpTransportTest`（回环端点）；编排行为放 `internal.JdkHttpClientTest`（回环端点 + `server.requestCount()` 计数，不注入伪传输实现）；纯规则类各自独立成类，不引入 IO。
- 断言一律用固定期望值（不引用实现推导结果），异常用例同时断言类型、消息要点与 `getCause()`。
- 新增端点行为时扩展 `support.LoopbackServer` 的路径分派，不要在用例里内联 `HttpServer`。
- 每条用例写清覆盖的 AC 编号（类注释或方法注释），保持本文件台账同步。

## 执行结果（日期 2026-12-28）

> 环境：JDK 21 / Maven 3.9，`source`/`target` = `1.8`。命令均在 `aifei-http/` 根目录执行，demo 命令在 `aifei-http-demo/`。

### 1. 构建与产物

| 命令 | 真实输出摘要 | 结论 |
| --- | --- | --- |
| `mvn -B -o clean verify` | `Tests run: 124, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS` | PASS |
| `mvn -B -o test -Dtest=ArchitectureBoundaryTest` | `Tests run: 15, Failures: 0, Errors: 0`，`BUILD SUCCESS` | PASS |
| `mvn -B -o dependency:tree` | `cn.aifei:aifei:jar:1.1.2:provided` + `junit:junit:jar:4.13.2:test`（另含传递 `hamcrest-core:1.3:test`）；**零 compile / optional 第三方** | PASS |
| 主 JAR class major（解 zip 逐条目读字节偏移 6–7） | 18 个 class **全部 major 52**，直方图仅 `52 => 18` | PASS |
| JAR 内 `META-INF/services` | 条目数 **0** | PASS |
| `mvn -B -o -DskipTests clean install` + `cd ../aifei-http-demo && mvn -B -o clean verify` | 两模块均 `BUILD SUCCESS`（demo 无自动化测试） | PASS |

产物构成：主源 15 个文件（根包 6 + `internal` 8 + `aifei` 1）；`internal` 无传输接口、无 gzip 工具类、无头名匹配类。

### 2. 用例口径核对

- 「用例总数」唯一口径为上表 `Tests run` 合计：**124**（12 个测试类），与 `docs/本地验证与发布.md` §2.1 登记一致。
- 断网口径：测试源码代码内 URL 字面量全部为 `127.0.0.1`（门禁⑩通过）；无伪传输实现、无外网访问。

### 3. demo 冒烟（库模块无可启动进程，运行面由 demo 承载）

`cd aifei-http && mvn -q -DskipTests clean install` 后，在 `aifei-http-demo/` 以 `-Dundertow.port=18120 -Ddemo.config=app-config.txt` 启动 `DemoApp`，`curl.exe` 实测：

| 端点 | 关键数值 |
| --- | --- |
| `/http/demo/state` | `clientInjected=true`；`httpConfig` 恰 5 键（`http.connect-timeout` 5000 / `http.read-timeout` 10000 / `http.retry-interval` 200 / `http.max-response-bytes` 8388608 / `http.gzip` true）；拦截器 `demo-a > demo-b > demo-c`；JVM `http.maxConnections` / `http.keepAlive` 只读展示 |
| `/http/demo/retry?failFirst=2&retryTimes=2` | `withoutRetry` 503 / `attempts=1`；`withRetry` 200 / `attempts=3`；`configRetryInterval=200`；穿链事件 18 条（3 次尝试 × 3 拦截器 × 2 阶段） |
| `/http/demo/send?method=GET&path=/demo/echo&headers=X-Demo%3A%20v1%0AX-Demo%3A%20v2&retryTimes=1` | 回显请求头 `X-Demo: ['v2']`（同名头后写覆盖前写）；`rejected=[]`；响应 200 / `attempts=1` |
| `/http/demo/send?method=POST&path=/demo/echo&retryTimes=2` | `rejected` 记录「非幂等方法不支持重试: POST（仅 [GET, HEAD] 可开启重试）」；请求回显 `retryTimes=0` |
| `/http/demo/interceptor` | 默认资源名 `GET 127.0.0.1:18120/demo/echo`；`before` `demo-a→b→c`、`after` `demo-c→b→a`；事件含 `method` / `url`（读 `attempt.request()`） |
| `/http/demo/timeout?delay=600&readTimeout=150&connectTimeout=300` | `normal` 200；读超时 `HttpException`，cause `java.net.SocketTimeoutException`；连接被拒 cause `java.net.ConnectException`；两项 `*AsExpected=true` |
| `/http/demo/gzip` | `moduleGzip=true`、`echoSawAcceptEncoding=gzip`、`decompressed=true` |
| `/http/demo/page` | 200（56184 B） |

未验证项：本轮未做浏览器级（真实渲染、点击控件、空态 / 错误态视觉）复验，未跑 18120 之外的端口。

### 4. AC ↔ 用例 ↔ 结果

| AC | 承载用例 | 结果 |
| --- | --- | --- |
| `AC-R-01` | `ArchitectureBoundaryTest#publicSurfaceExact` | PASS |
| `AC-R-02` | `#noThirdPartyReference` / `#frameworkOnlyInBridgePackage` / `#jdkTransportOnlyInInternal` + `dependency:tree` | PASS |
| `AC-R-03` | `#java8Compatibility` + JAR 18 class 全 major 52 | PASS |
| `AC-R-04` | `JdkHttpTransportTest#shouldNotRetryByDefault` / `JdkHttpClientTest#shouldAttemptOnceWithoutRetry` / `HttpRetryTest#shouldAttemptOnceWithoutRetry` + demo retry（`attempts=1`） | PASS |
| `AC-R-05` | `JdkHttpTransportTest#shouldRetryServerErrorForIdempotentMethod` / `JdkHttpClientTest#shouldKeepResourceStableAcrossRetries` + demo retry（`attempts=3`） | PASS |
| `AC-R-06` | `HttpRequestTest#shouldRejectRetryForNonIdempotentMethod` / `HttpRetryTest#shouldRejectNonIdempotentMethod`、`#shouldIgnoreRetryTimesForNonIdempotentMethod` / `JdkHttpTransportTest#shouldRejectRetryForPost` + demo send（POST 拒收） | PASS |
| `AC-R-07` | `JdkHttpTransportTest#shouldFailWhenConnectRefused` / `JdkHttpClientTest#shouldRethrowLastFailureWhenAttemptsUsedUp` | PASS |
| `AC-R-08` | `JdkHttpTransportTest#shouldFailOnReadTimeout` / `JdkHttpClientTest#shouldRetryOnIoFailure` | PASS |
| `AC-R-09` | `JdkHttpTransportTest#shouldPreferRequestReadTimeout` / `JdkHttpTransportTimeoutsTest#shouldPreferRequestValues`、`#shouldResolveReadSegmentIndependently` | PASS |
| `AC-R-10` | `JdkHttpClientTest#shouldEnterInOrderAndExitInReverse` + demo interceptor 穿链顺序 | PASS |
| `AC-R-11` | `JdkHttpClientTest#shouldAbortWhenBeforeThrows` / `JdkHttpTransportTest#shouldNotSendWhenInterceptorThrows` | PASS |
| `AC-R-12` | `HttpResourceTest#shouldDeriveDefaultResource` / `JdkHttpClientTest#shouldDeriveDefaultResource` | PASS |
| `AC-R-13` | `HttpResourceTest#shouldUseExplicitResource` / `JdkHttpClientTest#shouldUseExplicitResource` / `HttpRequestTest#shouldRecordExplicitResource` | PASS |
| `AC-R-14` | `JdkHttpTransportTest#shouldKeepResourceStableOnRetry` / `JdkHttpClientTest#shouldKeepResourceStableAcrossRetries` / `ArchitectureBoundaryTest#resourceDerivationOnlyInHttpResource` | PASS |
| `AC-R-15` | `JdkHttpTransportTest#shouldFailWhenConnectRefused`、`#shouldFailOnIllegalUrl` / `HttpResourceTest#shouldFailOnIllegalUrl` / `HttpCodecTest#shouldFailOnUnknownCharset` / `HttpResponseTest#shouldFailOnUnknownCharset` | PASS |
| `AC-R-16` | `JdkHttpTransportTest#shouldReturnNonSuccessResponses` / `JdkHttpClientTest#shouldNotRetryClientError` / `HttpRetryTest#shouldRetryOnlyOnServerErrorStatus` | PASS |
| `AC-R-17` | `HttpPluginTest#shouldRegisterClientSingleton`、`#shouldBeIdempotent`、`#shouldRestartAfterStop` / `HttpKitTest#shouldFailBeforeAssembly`、`#shouldFailAfterClear` | PASS |
| `AC-R-18` | `HttpConfigTest#shouldRejectZeroConnectTimeout`、`#shouldRejectNegativeReadTimeout`、`#shouldRejectNegativeRetryInterval`、`#shouldRejectZeroMaxResponseBytes`、`#shouldRejectNonBooleanGzip`、`#shouldRejectNonNumericValue` / `HttpPluginTest#shouldFailFastOnInvalidConfig` | PASS |
| `AC-R-19` | `HttpPluginTest#shouldNotWriteJvmGlobalProperties` / `ArchitectureBoundaryTest#noJvmGlobalPropertyWrite` + demo state 只读展示 | PASS |
| `AC-R-20` | `ArchitectureBoundaryTest#testSourcesOfflineOnly` + 全部用例仅回环端点 | PASS |
| `AC-R-21` | `JdkHttpTransportTest#shouldRoundTripTextAndBinary` / `HttpCodecTest#shouldRoundTripUtf8Text`、`#shouldDecodeGbk`、`#shouldKeepBinaryBytes` / `HttpResponseTest#shouldDecodeBodyByResponseCharset` | PASS |
| `AC-R-22` | `JdkHttpTransportTest#shouldExposeResponseMetrics` / `HttpResponseTest#shouldLookUpHeadersCaseInsensitively`、`#shouldMergeSameNameHeadersInDifferentCase`、`#shouldSortHeaderKeysCaseInsensitively` | PASS |
| `AC-R-23` | `JdkHttpTransportTest#shouldEncodeQueryAndDeliverHeadersAndBody` / `HttpRequestTest#shouldAppendEncodedQuery`、`#shouldJoinQueryWithExistingQuery`、`#shouldKeepMultipleHeaderValuesInOrder`、`#shouldOverrideHeaderInsteadOfAccumulating` | PASS |
| `AC-R-24` | `JdkHttpTransportTest#shouldNotAcceptGzipByDefaultNorFollowRedirect`、`#shouldDecompressGzipWhenEnabled`、`#shouldFailOnBrokenGzipPayload`、`#shouldFailWhenDecompressedBodyExceedsLimit` | PASS |
| `AC-R-25` | `JdkHttpTransportTest#shouldFailWhenResponseExceedsLimit`、`#shouldFailWhenDecompressedBodyExceedsLimit` | PASS |
| `AC-R-26` | `ArchitectureBoundaryTest#noSqlReference`、`#bridgePackageExists` + `dependency:tree` | PASS |

**用例引用真实性**：AC 表中的 `类名#方法名` 引用逐条在测试源码中命中，无虚构；未被 AC 表引用的用例方法属补充覆盖。
**断言密度**：12 个测试类 124 个 `@Test`，无空用例类（`support.LoopbackServer` / `support.NoOpLogFactory` 为支撑类，不含用例）。

### 7. Aifei 专属检查清单

| 检查项 | 结果 | 证据 |
| --- | --- | --- |
| Java 8 兼容 | ✅ | `source`/`target`=1.8；主 JAR 18 class 全 major 52；门禁⑧ 无 Java 8 后片段 |
| 无分层污染 | ✅ | 主源仅根包 6 + `internal` 8 + `aifei` 1，无 Controller / Render / Repository / Mapper / DTO |
| HIO 完整 | 不适用 | 库模块无入站 HTTP 面（HIO 由 demo 承载） |
| SQL 安全 | ✅（不适用） | 零 `java.sql.`、零动态 SQL、零 `.sql` 文件；门禁③ 真实生效 |
| 生成器产物未被手改 | 不适用 | 无 `common/db/base/`、无 `ModelSet.java` |
| 事务用法 | 不适用 | 模块无事务调用、无 `commit()` |
| 能力边界 | ✅ | 仅 `HttpURLConnection`（`internal` 内）；无上传下载 / Cookie / Session / Excel / Admin 脚手架；公共面零 `cn.aifei.*` / `java.net.*` |

**额外强制检查**：全模块**零** `System.setProperty` / `System.getProperties().put` / `http.maxConnections` / `http.keepAlive` 字面量（门禁④）；demo 源码只 import 库的 5 个公共类型（`HttpClient` / `HttpRequest` / `HttpResponse` / `HttpException` / `HttpInterceptor`）+ `aifei.HttpPlugin`，未引用 `internal`；页面与 JS 零外部域名。

### 8. 遗留风险与未落实项

1. demo 依赖本地仓库的 `aifei-http:1.0.0-SNAPSHOT.jar`，非 workspace 源码直连；**库改动后须先 `mvn install` 再验 demo**（本轮已按此顺序执行）。
2. 门禁④「不得出现 `http.maxConnections` / `http.keepAlive` 字面量」只扫 `aifei-http/src/main/java`，不含 demo；demo 的只读展示因此不受拦（属已知边界而非缺陷）。
3. 「断网环境」未做物理断网跑（本机回环可用，外部网络未隔离）；离线性结论来自「代码内 URL 全回环 + 全量用例 124 例无外网访问」的组合证据。
4. 本轮未做浏览器级页面复验（见 §3 未验证项）。
