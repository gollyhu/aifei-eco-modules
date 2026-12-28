# aifei-http 开发约束

`aifei-http` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（尤其 §5 的 6 类型签名与 §11 门禁口径）、`docs/testing.md`。

## 专属硬约束

- **零第三方 / 零 DB**：pom 只允许 `cn.aifei:aifei`（`provided`）+ `junit`（`test`）；不得新增 `optional` / `compile` 第三方依赖；不得引入任何日志绑定（`slf4j` / `logback` / `log4j` 一律禁止）；全模块禁 `import java.sql.`、不依赖 `aifei-db`。
- **传输实现只用 `HttpURLConnection`**：`java.net.HttpURLConnection` / `java.net.URL` 只允许出现在 `internal` 包（根包禁止）；不支持 HTTP/2、不做协议协商。
- **禁改写 JVM 全局属性**：不得出现 `System.setProperty` / `System.getProperties().put`，不得出现 `http.maxConnections` / `http.keepAlive` 字面量（只读不写）。
- **无传输接口 / 无 provider / 无 SPI / 无 `META-INF/services`**：传输实现只有 `internal.JdkHttpTransport` 一个，由 `internal.JdkHttpClient` 内部新建；不得为单测注入而恢复传输接口或包级构造器、不得提供公开注册方法。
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
| 配置键名 / 默认值 / 解析 / 校验 / 非法值消息（5 键） | `internal.HttpConfig` |
| 资源名拼装（默认推导 + 显式覆盖优先级；method 大写、端口归一、空 path 归一） | `internal.HttpResource#of` |
| 幂等白名单、重试次数换算、重试触发条件（网络失败 / 5xx） | `internal.HttpRetry` |
| 「网络层失败」标记 | `internal.HttpIoException`（唯一构造点 `JdkHttpTransport`） |
| connect / read 超时的逐请求与全局合并 | `JdkHttpTransport#connectTimeoutMillis` / `#readTimeoutMillis` |
| 头名大小写不敏感匹配 | `java.util.TreeMap(String.CASE_INSENSITIVE_ORDER)` 的比较器（`HttpRequest` 头表与 `HttpResponse#of` 同一口径，不设匹配规则类） |
| charset 解析、`String` ↔ `byte[]` | `internal.HttpCodec` |
| `Accept-Encoding` 决策、gzip 解压（解压后再判一次上限） | `JdkHttpTransport`（内联，不设独立工具类） |
| 响应体上限判定（读流与解压后共用） | `JdkHttpTransport#requireWithinLimit` |
| `HttpURLConnection` 出现点（全模块唯一）、重定向关闭、keep-alive 与 `disconnect` 策略、内置默认 `User-Agent` 常量 | `internal.JdkHttpTransport` |
| `java.net.URL` 出现点 | 仅 `internal`：`JdkHttpTransport`（建连解析）与 `HttpResource`（资源名推导） |
| 拦截器链顺序（正序 `before` / 逆序 `after`）、收尾范围、异常原样传播、重试循环、度量写回、重试日志 | `internal.JdkHttpClient` |
| 运行期实例持有与「未装配即失败」消息 | `internal.HttpHolder` |
| `HttpResponse` 装配（防御性拷贝 + 同名头合并 + 度量） | `HttpResponse#of` |
| `HttpException` 构造与消息格式 | `docs/design.md` §5.5 表格（各抛出点按表实现，不各写措辞） |
| 拦截器注册与顺序 | `HttpPlugin#addInterceptor` |

## 行为契约红线

- **资源名**：默认 `METHOD + " " + host + path`（去 query、method 大写、host 含非默认端口、空 path 归一 `/`）；显式 `resource` 完全替代推导；一次 `exec()` 内冻结一次，重试各次与异常路径恒等。
- **重试**：默认 0 次；**无全局重试次数键**，只能逐请求 `retry(times)` 开启，且仅 `GET` / `HEAD`（非幂等方法调用 `retry` 当场抛 `IllegalArgumentException`）；触发条件 = 网络层失败或 5xx；4xx / 3xx / 解码失败 / 解压失败 / 超限 / 非法 URL 不重试；固定退避 `http.retry-interval`（默认 200ms），无逐请求间隔、无指数、无抖动。
- **拦截器**：`before` 正序、`after` 逆序，正常路径各恰一次；任 `before` 抛异常 → 后续不进入、不发送、不重试、异常原样抛出；只有 `before` 已成功返回者（含抛出者自身）收到 `after`；无短路、无返回值；同步在调用线程执行。
- **非 2xx 不抛**：3xx / 4xx / 5xx 一律返回 `HttpResponse`，由业务读 `statusCode()`。
- **超时**：仅 connect / read 两段；无整体 deadline、不可取消在途请求。
- **请求头只有覆盖语义**：`header(name, values...)` 先移除同名头全部既有取值再写入；无值 / `null` 数组等价移除，空串是写入空值；不设追加方法。
- **默认行为**：gzip 默认关（`http.gzip=true` 才发 `Accept-Encoding` 并解压）；无 Cookie 容器；固定不跟随重定向（3xx 原样返回）；未带 `User-Agent` 时补内置常量 `aifei-http/1.0.0`（逐请求 `header("User-Agent", ...)` 可覆盖）。
- **响应体上限**：默认 8 MiB，作用于解压后字节数；超限抛 `HttpException`（消息含生效上限值），不截断。
- **异常分类**：传输失败 / 配置非法 / 未装配 / 超限 / 解码失败 / 重试拒绝 → `HttpException`（`extends RuntimeException`，无受检异常外泄，底层异常在 `getCause()`）；调用方参数写错（null、负数、空白名）→ `IllegalArgumentException`。
- **`HttpRequest` 可变且非线程安全**：鉴权类拦截器用 `header(...)`（覆盖）写入，重复写入同名头不会累积。
- **keep-alive**：读完响应体后关闭流、不 `disconnect()`；仅异常 / 超限路径 `disconnect()`。
- **日志**：一律 `cn.aifei.log.Log`，方法内 `Log.get(本类.class)`（禁 `static` 字段）；唯一记录点为「将重试」时 `warn` 一次。

## 专属纪律

- 公共类型与公共成员必须写全 javadoc 且不得出现「唯一定义点 / 持有器 / 传输接口」等内部行话；`internal` / `aifei` 成员在非自明处书写。
- 全部单测必须在不访问外网的环境下全绿：只允许 `com.sun.net.httpserver.HttpServer` 绑定 `127.0.0.1` 随机端口作回环端点（`support.LoopbackServer`），编排语义也经回环端点与端点计数验证；禁注入伪传输实现、禁秒级 `Thread.sleep` 堆叠。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [依赖与构建](docs/design.md#12-依赖与构建)、[架构门禁设计（ArchitectureBounda…](docs/design.md#11-架构门禁设计architectureboundarytest)、[模块定位与边界](docs/design.md#1-模块定位与边界)、[架构门禁（15 例）](docs/testing.md#架构门禁15-例) |
| 改配置、装配或生命周期 | [配置键全名清单（http.，共 5 键）](docs/design.md#7-配置键全名清单http共-5-键)、[aifei（装配接入）](docs/design.md#62-aifei装配接入) |
| 改唯一定义点或跨文件规则 | [内部结构](docs/design.md#6-内部结构)、[唯一定义点清单（实现类不得复制）](docs/design.md#63-唯一定义点清单实现类不得复制) |
| 改测试、用例或验证命令 | [新增约定](docs/testing.md#新增约定)、[运行方式](docs/testing.md#运行方式)、[架构门禁（15 例）](docs/testing.md#架构门禁15-例)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [注意事项](README.md#注意事项)、[配置（http.，全部可选）](README.md#配置http全部可选) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-http/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`（仅门禁）；`mvn test -Dtest=HttpConfigTest`（单用例）；`mvn dependency:tree`（断言仅 `aifei(provided)` + `junit(test)`）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面精确 6 类型；不得新增公共类型、公共方法、配置键；不得恢复传输接口或伪传输注入入口。
- 传输实现只允许 `HttpURLConnection` / `URL` 出现在 `internal` 包；不得新增 okhttp / jackson / slf4j 等依赖或任何日志绑定。
- 重试条件、资源名拼装、拦截器顺序、非 2xx 与异常语义只在唯一定义点实现，调用侧不得复制；gzip 决策与解压、头名匹配不另立工具类。
- 不得调用 `System.setProperty` 或改写 `http.maxConnections` / `http.keepAlive` 等 JVM 全局值；不得为「完整性」补公开重载、getter 或全局配置键。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
