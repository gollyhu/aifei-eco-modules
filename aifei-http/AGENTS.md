# aifei-http 开发约束

`aifei-http` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`（尤其 §5 的 6 类型签名与 §11 门禁口径）、`docs/testing.md`。

## 专属硬约束

- **零第三方 / 零 DB**：pom 只允许 `cn.aifei:aifei`（`provided`）+ `junit`（`test`）；不得新增 `optional` / `compile` 第三方依赖；不得引入任何日志绑定（`slf4j` / `logback` / `log4j` 一律禁止）；全模块禁 `import java.sql.`、不依赖 `aifei-db`。
- **传输实现只用 `HttpURLConnection`**：`java.net.HttpURLConnection` / `java.net.URL` 只允许出现在 `internal` 包（根包禁止）；不支持 HTTP/2、不做协议协商。
- **禁改写 JVM 全局属性**：不得出现 `System.setProperty` / `System.getProperties().put`，不得出现 `http.maxConnections` / `http.keepAlive` 字面量（只读不写）。
- **无 provider / 无 SPI / 无 `META-INF/services`**：`internal.HttpTransport` 为包级可见接口，仅服务单测注入，不得升为 `public`、不得提供公开注册方法。
- **公共面精确 6 类型**：根包 `cn.hg.aifei.http` 恰 `HttpClient` / `HttpRequest` / `HttpResponse` / `HttpKit` / `HttpException` / `HttpInterceptor`；不得增删、不得改名，新增/变更须先改 `docs/design.md` §5 并过设计决策。公共面零第三方类型、零框架类型、零 JDK 传输类型（不出现 `cn.aifei.*`、`java.net.URL`、`HttpURLConnection`、`java.util.function.*`），不得出现 `internal` 包行话；`internal` / `aifei` 属非承诺 API，消费方不得引用。
- **命名语义**：`HttpKit` 是有状态门面（依赖 `HttpPlugin.start()` 装配，未装配 / 已停止即失败）；本模块不提供 `HttpUtil`。

## 门禁（`ArchitectureBoundaryTest` + 行为门禁，不得放宽）

- ① `noThirdPartyReference`：每条 `import` 以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.http.` 开头。
- ② `frameworkOnlyInBridgePackage`：`cn.aifei.*`（除 `cn.aifei.log.*`）只允许在 `cn/hg/aifei/http/aifei/`；`cn.aifei.log.*` 允许在 `aifei` 与 `internal`。
- ③ `noSqlReference`：全模块无 `import java.sql.`。
- ④ `noJvmGlobalPropertyWrite`：不出现 JVM 属性写入与上述两字面量。
- ⑤ `publicSurfaceExact`：根包直接子文件精确 6 个且集合精确等于 `EXPECTED_ROOT_TYPES`（`HttpInterceptor.HttpAttempt` 为嵌套类型，不计数）。
- ⑥ `resourceDerivationOnlyInHttpResource`：除 `internal/HttpResource.java` 外，任何文件不得同时出现 `getHost()` 与 `getPath()`。
- ⑦ `jdkTransportOnlyInInternal`：根包不得 `import java.net.URL` / `java.net.HttpURLConnection`。
- ⑧ `java8Compatibility`：禁 Java 8 后语法 / API（基线见根 `AGENTS.md`「技术基线」，扫描词表由门禁断言维护）。
- ⑨ `bridgePackageExists`：接入包存在且含 `HttpPlugin.java`。
- ⑩ `testSourcesOfflineOnly`：测试源码 `http://` / `https://` 字面量 host 只能是 `127.0.0.1` 或 `localhost`。
- 门禁**不得为兼容错误用法而放宽或绕过**；扫描依赖相对路径 `src/main/java`，**必须在 `aifei-http/` 根目录执行**。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 配置键名 / 默认值 / 解析 / 校验 / 非法值消息 | `internal.HttpConfig` |
| 资源名拼装（默认推导 + 显式覆盖优先级；method 大写、端口归一、空 path 归一） | `internal.HttpResource#of` |
| 幂等白名单、重试次数换算、重试触发条件（网络失败 / 5xx） | `internal.HttpRetry` |
| 「网络层失败」标记 | `internal.HttpIoException`（唯一构造点 `JdkHttpTransport`） |
| connect / read 超时的逐请求与全局合并 | `JdkHttpTransport#connectTimeoutMillis` / `#readTimeoutMillis` |
| 头名大小写不敏感的查找与移除 | `internal.HttpHeaders` |
| charset 解析、`String` ↔ `byte[]` | `internal.HttpCodec` |
| `Accept-Encoding` 决策、gzip 解压 | `internal.HttpGzip` |
| 响应体上限判定（读流与解压后共用） | `JdkHttpTransport#requireWithinLimit` |
| `HttpURLConnection` / `URL` 出现点、重定向关闭、keep-alive 与 `disconnect` 策略 | `internal.JdkHttpTransport` |
| 拦截器链顺序（正序 `before` / 逆序 `after`）、收尾范围、异常原样传播、重试循环、度量写回、重试日志 | `internal.JdkHttpClient` |
| 运行期实例持有与「未装配即失败」消息 | `internal.HttpHolder` |
| `HttpResponse` 装配（防御性拷贝 + 度量） | `HttpResponse#of` |
| `HttpException` 构造与消息格式 | `docs/design.md` §5.5 表格（各抛出点按表实现，不各写措辞） |
| 拦截器注册与顺序 | `HttpPlugin#addInterceptor` |

## 行为契约红线

- **资源名**：默认 `METHOD + " " + host + path`（去 query、method 大写、host 含非默认端口、空 path 归一 `/`）；显式 `resource` 完全替代推导；一次 `exec()` 内冻结一次，重试各次与异常路径恒等。
- **重试**：默认 0 次；仅 `GET` / `HEAD` 可开启（非幂等方法调用 `retry` 当场抛 `IllegalArgumentException`）；触发条件 = 网络层失败或 5xx；4xx / 3xx / 解码失败 / 解压失败 / 超限 / 非法 URL 不重试；固定退避 `http.retry-interval`（默认 200ms），无指数、无抖动。
- **拦截器**：`before` 正序、`after` 逆序，正常路径各恰一次；任 `before` 抛异常 → 后续不进入、不发送、不重试、异常原样抛出；只有 `before` 已成功返回者（含抛出者自身）收到 `after`；无短路、无返回值；同步在调用线程执行。
- **非 2xx 不抛**：3xx / 4xx / 5xx 一律返回 `HttpResponse`，由业务读 `statusCode()`。
- **超时**：仅 connect / read 两段；无整体 deadline、不可取消在途请求。
- **默认行为**：gzip 默认关（`http.gzip=true` 才发 `Accept-Encoding` 并解压）；无 Cookie 容器；固定不跟随重定向（3xx 原样返回）。
- **响应体上限**：默认 8 MiB，作用于解压后字节数；超限抛 `HttpException`（消息含生效上限值），不截断。
- **异常分类**：传输失败 / 配置非法 / 未装配 / 超限 / 解码失败 / 重试拒绝 → `HttpException`（`extends RuntimeException`，无受检异常外泄，底层异常在 `getCause()`）；调用方参数写错（null、负数、空白名）→ `IllegalArgumentException`。
- **`HttpRequest` 可变且非线程安全**：鉴权类拦截器必须用 `header()`（覆盖）而非 `addHeader()`（追加）。
- **keep-alive**：读完响应体后关闭流、不 `disconnect()`；仅异常 / 超限路径 `disconnect()`。
- **日志**：一律 `cn.aifei.log.Log`，方法内 `Log.get(本类.class)`（禁 `static` 字段）；唯一记录点为「将重试」时 `warn` 一次。

## 专属纪律

- 公共类型与公共成员必须写全 javadoc 且不得出现「唯一定义点 / 持有器 / 传输接口」等内部行话；`internal` / `aifei` 成员在非自明处书写。
- 全部单测必须在不访问外网的环境下全绿：只允许 `com.sun.net.httpserver.HttpServer` 绑定 `127.0.0.1` 随机端口作回环端点，或注入 `internal.HttpTransport` 的伪实现；禁秒级 `Thread.sleep` 堆叠。

## 验证

**命令在 `aifei-http/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`（仅门禁）；`mvn test -Dtest=HttpConfigTest`（单用例）；`mvn dependency:tree`（断言仅 `aifei(provided)` + `junit(test)`）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 公共面精确 6 类型；不得新增公共类型、公共方法、配置键；`internal.HttpTransport` 保持包级、仅测试注入，禁止升为 `public` 或提供注册入口。
- 传输实现只允许 `HttpURLConnection` / `URL` 出现在 `internal` 包；不得新增 okhttp / jackson / slf4j 等依赖或任何日志绑定。
- 重试条件、资源名拼装、拦截器顺序、非 2xx 与异常语义只在唯一定义点实现，调用侧不得复制。
- 不得调用 `System.setProperty` 或改写 `http.maxConnections` / `http.keepAlive` 等 JVM 全局值。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
