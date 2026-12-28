# aifei-http 设计文档

本文是 `aifei-http` 的**设计事实来源（契约）**：公共 API 逐字签名、内部结构、配置键、重试与拦截语义、架构门禁与 AC 映射以本文为准。面向使用者的用法见 `README.md`；面向开发代理的约束见模块 `AGENTS.md`；测试策略与用例清单见 `docs/testing.md`。

> **坐标**：`io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.http`；**Java 8**（语法与 API 双约束，主 JAR class major = 52）；**零第三方**（compile / runtime / optional 均为零）。
>

---

## 1. 模块定位与边界

### 1.1 定位

`aifei` 只有**入站** HTTP（`aifei-undertow` + HIO），**出站** HTTP 无任何构件。本模块补齐**出站 HTTP 统一客户端**：业务只构造请求 + 读响应，超时、重试、拦截、编解码、资源名由模块统一负责。

四件事，一件一个落点：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | 统一超时 | connect / read 两段全局默认 + 逐请求覆盖（`internal.JdkHttpTransport`） |
| 2 | 统一重试 | 默认 0 次、必须显式开启、仅 GET / HEAD 有入口（`internal.HttpRetry`） |
| 3 | 统一拦截 | 应用侧有序拦截器链，进入正序 / 收尾逆序（`internal.JdkHttpClient`） |
| 4 | 统一编解码 | charset 与 Content-Type 解析、`String` ↔ `byte[]`（`internal.HttpCodec`） |

与 `aifei-sentinel` 的协同：模块**零 `aifei-sentinel` 依赖**，只以统一口径产出**资源名**供其 `HttpInterceptor` 自行埋点（§5.2 / §7）。

### 1.3 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | **根包公共 API 精确 6 个类型**：`HttpClient` / `HttpRequest` / `HttpResponse` / `HttpKit` / `HttpException` / `HttpInterceptor`。**不得增删、不得改名**；嵌套类型（`HttpInterceptor.HttpAttempt`）不单独计数 |
| 2 | **零第三方类型**、**零框架类型**出现在公共面：`cn.aifei.*` 只允许出现在 `aifei` 接入包（`cn.aifei.log.*` 另允许出现在 `internal` 的记录点） |
| 3 | **零第三方依赖**：pom 为 `cn.aifei:aifei`（`provided`）+ `junit`（`test`）；**无 `compile` 第三方、无 `optional` 依赖** |
| 4 | 公共面签名只用 `String` / `byte[]` / `Map` / `List` / 基本类型 / 本模块类型；**不出现** `java.net.URL` / `HttpURLConnection` / `java.util.function.*` |
| 5 | 每类规则只有一个定义点（§6.3），实现类不得复制 |
| 6 | Java 8 语法与 API 双约束；主 JAR class major = 52 |

> 第 1、2、4 条由架构门禁 `ArchitectureBoundaryTest`（§11）强制，**不得放宽或绕过**。

### 1.4 v1 不做清单（能力边界）

**不支持 HTTP/2**；**连接池受 JVM 全局属性 `http.maxConnections` / `http.keepAlive` 约束且只读不写**；**超时仅 connect / read 两段，无整体 deadline、不可取消在途请求**；**gzip / Cookie / 重定向按需自实现或委托**；**无 provider 扩展点、无 SPI、无后端切换**；**无异步 / 回调 / Future**；**无 multipart 与文件上传下载高层封装**；**无 Cookie 持久化容器**；**无重定向完整语义矩阵（303 / 307 / 308）**；**无代理认证 / mTLS 高层配置**；**无熔断限流**（属 `aifei-sentinel`）；**无拦截器短路合成响应**。

---

## 3. 术语表

| 术语 | 含义 | 归属 |
| --- | --- | --- |
| **请求 HttpRequest** | 一次逻辑请求的**可变构建器**：方法 / URL / query / 头 / 体 / 显式资源名 / 逐请求超时 / 重试 | 根包（公共） |
| **响应 HttpResponse** | 一次 `exec()` 的**不可变结果快照**：状态码 / 头 / 体 / 总耗时 / 总尝试次数 | 根包（公共） |
| **客户端 HttpClient** | 发送视图：`exec(HttpRequest)`；实现由装配期注册为 `@Inject` 单例 | 根包（公共接口） |
| **拦截器 HttpInterceptor** | 双时机横切钩子：`before`（正序）/ `after`（逆序） | 根包（公共接口，单抽象方法） |
| **一次尝试 attempt** | 一次真实发送（含其 `before` / 发送 / `after` 全过程）；编号从 **1** 起；`attempts = 1 + 实际重试次数` | 根包（`HttpAttempt` 只读视图） |
| **资源名 resource** | 出站埋点维度：`METHOD host path`（去 query）；可显式覆盖 | 根包（设置）/ `internal.HttpResource`（拼装） |
| **幂等方法** | `GET` / `HEAD`（白名单唯一来源 `internal.HttpRetry.IDEMPOTENT_METHODS`） | `internal` |
| **传输层 transport** | 真正发出字节的实现（`internal.JdkHttpTransport`）；全模块唯一实现，无接口、无 SPI | `internal`（**非扩展点**） |
| **装配插件 HttpPlugin** | `cn.hg.aifei.http.aifei.HttpPlugin`：解析 `http.*`、建客户端、注册 `@Inject`、写入门面 | `aifei` |

---

## 5. 公共 API 契约（根包精确 6 类型）

根包 `cn.hg.aifei.http` **精确 6 个公共类型**，为本节与门禁 `EXPECTED_ROOT_TYPES` 的**唯一事实来源**。逐字签名如下（`static` 与否、返回类型、异常声明均不得改动）。

### 5.1 `HttpClient`（公共接口）

```java
public interface HttpClient {

    HttpResponse exec(HttpRequest request);
}
```

- **唯一方法**，`exec` 不声明受检异常（`HttpException` 是未受检异常，故不写 `throws`）。
- 语义：`exec` 内完成「资源名冻结 → 重试决策 → 逐次尝试（穿链 + 发送 + 收尾）→ 度量写回」；**非 2xx 不抛**。
- 实现类 `internal.JdkHttpClient`（公共面不出现）；装配期由 `HttpPlugin` 注册为 `@Inject HttpClient` 单例。
- **不声明** `close()` / `AutoCloseable`。

### 5.2 `HttpRequest`（公共可变构建器，`final`）

```java
public final class HttpRequest {

    // ---- 工厂（静态）----
    public static HttpRequest of(String method, String url);
    public static HttpRequest get(String url);
    public static HttpRequest post(String url);
    public static HttpRequest put(String url);
    public static HttpRequest delete(String url);
    public static HttpRequest head(String url);

    // ---- 构建（实例，链式返回 this）----
    public HttpRequest query(String name, Object value);
    public HttpRequest header(String name, String... values);
    public HttpRequest contentType(String contentType);
    public HttpRequest body(String text);
    public HttpRequest body(byte[] bytes);
    public HttpRequest resource(String resource);
    public HttpRequest connectTimeout(int millis);
    public HttpRequest readTimeout(int millis);
    public HttpRequest retry(int times);

    // ---- 读取（实例）----
    public String method();
    public String url();
    public String explicitResource();
    public Map<String, List<String>> headers();
    public byte[] body();
    public int connectTimeout();
    public int readTimeout();
    public int retryTimes();
}
```

逐条口径：

| 方法 | 契约 | 非法入参 |
| --- | --- | --- |
| `of(method, url)` | `method` 归一为**大写**（`String.toUpperCase(Locale.ROOT)`）；`url` **去除首尾空白后**原样保存（不做合法性校验——URL 解析在 `internal`，见下文）。允许任意方法名（不白名单），幂等性只对 `GET` / `HEAD` 有意义 | `method` 空白 / `url` 空白 → `IllegalArgumentException` |
| `get/post/put/delete/head(url)` | 等价 `of("GET", url)` 等五个便捷工厂 | 同上 |
| `query(name, value)` | **追加**一个 query 参数（不覆盖同名参数）；`name` 与 `value`（`String.valueOf(value)`，`null` → 空串）均按 **UTF-8** `URLEncoder` 编码；与 `url` 中已有 query 用 `&` 拼接（`url` 无 `?` 时用 `?`） | `name` 空白 → `IllegalArgumentException` |
| `header(name, values...)` | **覆盖**同名头：先移除该头的全部既有取值，再按给定值写入（多值保序，只给一个值即单值）；**无值**、`(String[]) null` 或 `null` 字面量等价「移除该头」；空串 `""` 表示写入空值，不是移除。**无追加方法**，同名头只保留本次写入的一组取值 | `name` 空白、或数组元素为 `null` → `IllegalArgumentException` |
| `contentType(ct)` | 等价 `header("Content-Type", ct)`；决定文本体编码 / 解码的 charset | `ct` 空白 → `IllegalArgumentException` |
| `body(String)` | 保存**文本体原文**，编码推迟到「读取 `body()` / 发送」时按**当时**的 `Content-Type` charset（缺省 UTF-8）执行（`internal.HttpCodec`） | `null` → 清除请求体 |
| `body(byte[])` | 保存**二进制体**原样（入参防御性拷贝） | `null` → 清除请求体 |
| `resource(resource)` | 显式资源名，**完全替代**默认推导 | 空白 → `IllegalArgumentException` |
| `connectTimeout(millis)` / `readTimeout(millis)` | 逐请求覆盖全局默认（毫秒） | `<= 0` → `IllegalArgumentException` |
| `retry(times)` | **仅 `GET` / `HEAD` 可调用**；判定经 `internal.HttpRetry.requireIdempotent(method)`，非幂等方法**当场抛**（不静默忽略，AC-R-06）；重试间隔固定取 `http.retry-interval`（无逐请求间隔） | `times < 0` → `IllegalArgumentException`；非幂等方法 → `IllegalArgumentException` |
| `method()` / `url()` | `url()` 返回**拼接后完整 URL**（含 query，已编码）；根包**不解析 URL**（门禁 ⑦ 禁 `java.net.URL`） | — |
| `explicitResource()` | 显式资源名，未设返回 `null` | — |
| `headers()` | 不可变视图（`Map<String, List<String>>`，值不可变列表）；底层为**大小写不敏感**的 `TreeMap(String.CASE_INSENSITIVE_ORDER)`——`get("content-type")` 与 `get("Content-Type")` 同键，键序为大小写不敏感的**字母序**；同名头只存一个键，键的大小写取**首次写入**的写法 | — |
| `body()` | 无请求体返回 `null`；文本体按当前 `Content-Type` charset 编码后返回（每次调用重新编码） | — |
| `connectTimeout()` / `readTimeout()` | **未设置返回 `0`**（表示继承全局默认） | — |
| `retryTimes()` | **未设置返回 `0`**（表示不重试；无继承哨兵，重试次数无全局键） | — |

- **重载与 `null` 字面量**：`body(String)` / `body(byte[])` 为重载，直接传 `null` 字面量会二义而无法编译，需写 `(String) null` / `(byte[]) null`。`header(name, values...)` 的 `null` 字面量按下标数组口径解释（等价「无值」→ 移除该头）；要写入空串请显式传 `""`。
- **可变性声明**：`HttpRequest` 是**可变构建器**（拦截器需要在 `before` 里加鉴权头），**非线程安全**，不应跨线程共享；一次 `exec()` 返回后可安全复用。
- **拦截器内可改什么**：可 `header(...)` / `query()`；**不可改方法与 URL 主体**（无 setter，类型层面不可）。`header(...)` 是**覆盖**语义（无追加方法），鉴权类拦截器重复写入同名头不会随重试次数累积。

### 5.3 `HttpResponse`（公共不可变值对象，`final`）

```java
public final class HttpResponse {

    public static HttpResponse of(int statusCode, Map<String, List<String>> headers,
                                  byte[] body, long elapsedMillis, int attempts);

    public int statusCode();
    public Map<String, List<String>> headers();
    public String header(String name);
    public byte[] bodyAsBytes();
    public String bodyAsString();
    public long elapsedMillis();
    public int attempts();
}
```

| 方法 | 契约 |
| --- | --- |
| `of(...)` | **唯一构造入口**（内部装配口径单点）。参数做防御性拷贝（`headers` 逐项拷入大小写不敏感的 `TreeMap(String.CASE_INSENSITIVE_ORDER)` 并包为不可变视图，`body` clone）；`attempts < 1` → `IllegalArgumentException`；`elapsedMillis < 0` → `IllegalArgumentException` |
| `statusCode()` | HTTP 状态码；3xx / 4xx / 5xx 均正常返回 |
| `headers()` | 不可变视图，底层为**大小写不敏感**的 `TreeMap(String.CASE_INSENSITIVE_ORDER)`（`HttpURLConnection#getHeaderFields` 中 `null` 键——状态行——丢弃）；**同名不同大小写的响应头合并为一个键**，键的大小写取**首次出现**的写法，键序为大小写不敏感的**字母序**；多值经 `headers().get(name)` 枚举（值不可变列表） |
| `header(name)` | **大小写不敏感**取**首个**值（即 `headers().get(name)` 的首项）；无则 `null`；多值场景（`Set-Cookie` 等）用 `headers().get(name)` 取全部值 |
| `bodyAsBytes()` | 响应体原样（防御性拷贝），二进制字节级相等（AC-R-21） |
| `bodyAsString()` | 按响应头 `Content-Type` 的 charset 解码，无 `Content-Type` 或无声明的 charset 时 UTF-8；charset 名不可识别 → `HttpException`（不静默返回半截字符串） |
| `elapsedMillis()` | **整个 `exec()` 的总墙钟耗时**（含全部尝试与重试间隔）；单次尝试耗时由 `HttpAttempt#elapsedMillis()` 给出 |
| `attempts()` | 本次调用共尝试几次（`1 + 实际重试次数`，≥ 1） |

### 5.4 `HttpInterceptor`（公共接口，含嵌套只读视图）

```java
public interface HttpInterceptor {

    void before(HttpAttempt attempt);

    default void after(HttpAttempt attempt) {
    }

    interface HttpAttempt {

        HttpRequest request();

        String resource();

        int attempt();

        HttpResponse response();

        Throwable error();

        long elapsedMillis();
    }
}
```

- **单抽象方法**（`after` 有默认空实现）→ 只写 `before` 的场景可用 **lambda**；需要成对收尾（sentinel `entry.exit()`）时才覆写 `after`。
- 链语义（AC-R-10 / AC-R-11）：

| 项 | 契约 |
| --- | --- |
| 顺序 | 按 `addInterceptor` 顺序进入（**正序**）；收尾**逆序**（保证资源释放对称） |
| 触发次数 | 正常路径每个拦截器的 `before` / `after` **各恰好一次**（AC-R-10） |
| 可中断 | 任一 `before` 抛异常（`HttpException` 或任意 `RuntimeException`）→ **后续拦截器不再进入**、**真实发送不发生**；异常**原样向调用方传播**（不被吞、不被包装、不被替换类型、**不重试**） |
| 收尾范围 | 只有 `before` **已成功返回**的拦截器才收到 `after`（逆序）；`before` 抛异常的那个拦截器**自己**也收到 `after`（自身 `before` 抛出的异常已在 `error()` 中可见） |
| 失败也收尾 | 传输层抛 `HttpException` 时，本轮全部 `after` 照常逆序调用，`error()` 为该异常、`response()` 为 `null` |
| 线程 | 同步执行在 `exec()` 调用线程上；**不引入任何额外线程** |
| 短路 | **不支持**：无返回值，无法合成响应；中止只能抛异常 |
| 异常口径 | 拦截器内部异常**不转换**：模块不捕获后静默继续、不包装成别的类型；`after` 抛异常**不重试**——本次尝试已有失败时挂到该失败的 `suppressed` 上，否则抛首个 `after` 异常 |

`HttpAttempt` 各方法口径：

| 方法 | `before` 阶段 | `after` 阶段 |
| --- | --- | --- |
| `request()` | 当前请求（可改头 / query） | 同左 |
| （方法与 URL） | 不单独提供：读 `request().method()` 与 `request().url()`（**完整 URL**，含 query，拦截器改 query 后实时变化） | 同左 |
| `resource()` | **最终资源名**（已冻结，本次调用内恒定） | 同左（恒等） |
| `attempt()` | 本次尝试序号，从 **1** 起 | 同左 |
| `response()` | `null` | 成功时该次响应；失败时 `null` |
| `error()` | `null` | 失败时的异常（传输层 `HttpException` 或拦截器抛出的任意异常）；成功时 `null` |
| `elapsedMillis()` | `0` | 该次尝试耗时（不含重试间隔） |

### 5.5 `HttpException`（唯一未受检异常）

```java
public class HttpException extends RuntimeException {

    public HttpException(String message);

    public HttpException(String message, Throwable cause);

    public HttpException(String message, Throwable cause, int attempts);

    public int attempts();
}
```

- 前两个构造器的 `attempts()` 恒为 **1**；第三个显式指定（`attempts < 1` → `IllegalArgumentException`）。
- **唯一未受检异常**，不细分子类到公共面；`internal.HttpIoException extends HttpException` 是**内部标记**（网络层失败，仅用于重试判定，不得外泄到公共面签名）。
- 抛出场景（AC-R-15 / R-17 / R-18 / R-25）：

| 场景 | 消息要点 | `getCause()` |
| --- | --- | --- |
| 连接拒绝 / connect 超时 | `请求失败: GET http://127.0.0.1:1/x` | `java.net.ConnectException` 或等价 `IOException`（AC-R-07） |
| read 超时 | 同上 | `java.net.SocketTimeoutException` |
| 非法 URL | `URL 非法: <原值>` | `java.net.MalformedURLException` |
| 响应体超限 | `响应体超过上限 8388608 字节（已读 8388609）` | 无 |
| 响应 charset 不可识别 | `响应 charset 非法: x-unknown` | `java.io.UnsupportedEncodingException` 或 `IllegalCharsetNameException` |
| gzip 解压失败 | `gzip 解压失败` | `java.io.IOException` |
| 配置非法 | `配置项 http.connect-timeout 非法: 0（要求 >= 1）`（**必须含键名与原值**，AC-R-18） | 无 |
| 未装配 / 已停止 | `HTTP 客户端未装配或已停止` | 无 |
| 重试等待被中断 | `重试等待被中断` | `InterruptedException`（并恢复中断标志） |
| 拦截器注册晚于启动 | `HTTP 客户端已启动，不能再注册拦截器` | 无（`HttpPlugin#addInterceptor` 在 `start()` 之后调用） |
| query 参数编码失败（不可达兜底） | `请求参数编码失败: <text>` | `java.io.UnsupportedEncodingException` |

### 5.6 `HttpKit`（公共静态门面，`final`）

```java
public final class HttpKit {

    public static HttpClient use();

    public static HttpResponse exec(HttpRequest request);
}
```

- **有状态门面**：`final` + 私有构造，**零实例字段**；全部方法经 `internal.HttpHolder` 取当前已装配的 `HttpClient`——**未装配 / 已停止 → `HttpException`**（不静默返回 `null`，AC-R-17）。
- 公共面收敛为两个方法：`use()` 取已装配客户端（**统一入口名**，与 `OssKit.use()` 同口径），`exec(HttpRequest)` 发送请求；不再提供 `get/post/put/delete/head(url)` 直传 url 的便捷方法，请求构造统一走 `HttpRequest` 的静态工厂（`get/post/put/delete/head/of`）。
- `use()` 与 `exec` **只做转发**：不重复校验、不转换异常、不加默认头（默认 `User-Agent` 为模块内置常量，其余默认头由拦截器负责）。
- 取到的实例与 `@Inject HttpClient` 注入的**同一个对象**。

### 5.7 命名依据（`Kit` / `Util` / 接口 / 异常）

| 类型 | 形态 | 命名依据（仓库根 `AGENTS.md`「命名约定」） |
| --- | --- | --- |
| `HttpClient` | `public interface` | **接口用名词性后缀** `XxxClient`（同条款明示示例 `HttpClient`）；不适用 `Kit` / `Util` 后缀规则 |
| `HttpRequest` / `HttpResponse` | `public final class` 值对象 | 值对象不适用后缀规则，按 Java 习惯用名词 |
| `HttpInterceptor` | `public interface` | 行为角色用名词 `XxxInterceptor`（对齐框架 `cn.aifei.aop.Interceptor` 叫法） |
| `HttpException` | `public class extends RuntimeException` | 异常用 `XxxException` |
| `HttpKit` | `public final` + 私有构造 + 全 `static` | **有状态门面**：必须先经 `HttpPlugin.start()` 装配、再从 `HttpHolder` 取到实例才能干活；未装配即失败 → 判据落在 `Kit` 一侧；取实例入口统一为 `use()`（与 `OssKit.use()` 同口径） |
| （反例）`HttpUtil` | **不使用** | 去掉入参就产不出结果（需要装配后的实例），不满足 `Util` 的「无状态、任何时刻调用都成立」判据 |

### 5.8 公共面计数口径（供门禁复用）

「根包公共类型」= `src/main/java/cn/hg/aifei/http/` 目录**直接子级的 `.java` 文件**（不含子包；`internal/`、`aifei/` 均不计入）：

`HttpClient.java`（interface）/ `HttpRequest.java`（final class）/ `HttpResponse.java`（final class）/ `HttpKit.java`（final 静态门面）/ `HttpException.java`（class extends RuntimeException）/ `HttpInterceptor.java`（interface，含嵌套 `HttpAttempt`）—— **精确 6 个**，是门禁 `EXPECTED_ROOT_TYPES` 的唯一事实来源。

公共成员计数（合计 **46** 个，供签名核对复用）：

| 类型 | 公共成员数 | 明细 |
| --- | --- | --- |
| `HttpClient` | 1 | `exec` |
| `HttpRequest` | 23 | 静态工厂 6 + 构建 9（`query` / `header` / `contentType` / `body(String)` / `body(byte[])` / `resource` / `connectTimeout` / `readTimeout` / `retry`）+ 读取 8 |
| `HttpResponse` | 8 | `of` + 7 个访问器 |
| `HttpKit` | 2 | `use` / `exec` |
| `HttpException` | 4 | 3 个构造器 + `attempts()` |
| `HttpInterceptor` | 8 | 外层 `before` / `after`（含 `default`）+ 嵌套 `HttpAttempt` 6 个访问器 |

---

## 6. 内部结构

### 6.1 `internal`（非承诺 API）

> 约束：`cn.aifei.*` 只允许出现在 `aifei` 接入包；**唯一例外** `cn.aifei.log.*`（模块自身记录）允许出现在 `aifei` 与 `internal`。故 `internal` **不得** import `Prop` / `AopKit` / `Plugin` 等框架类型；配置**装载**（`prop.getProperties()`）留在 `aifei.HttpPlugin` 一行完成。

| 类型 | 形态 | 职责（**★ 后为唯一职责点**） |
| --- | --- | --- |
| `HttpConfig` | `public final` 值对象 + 静态工厂 | **★ 配置域与键常量、默认值、解析与校验唯一定义点**：5 个键常量（§7）、5 个默认值常量、`parse(Properties)`（非法值 → `HttpException`，消息含键名与原值）、5 个只读访问器 |
| `HttpResource` | `public final` + 静态方法 | **★ 资源名拼装唯一定义点**：`of(String explicitResource, String method, String rawUrl)`——`explicitResource` 非 `null` 则**原样返回**（trim 后），否则解析 URL 得 `authority`（未显式写端口时为 `host`，显式写出端口时原样附 `:port`）+ `path`（空则 `/`），返回 `METHOD + " " + authority + path` |
| `HttpRetry` | `public final` + 静态方法 | **★ 重试决策唯一定义点**：`IDEMPOTENT_METHODS`（不可变 `{"GET","HEAD"}`）、`requireIdempotent(String method)`（非幂等 → `IllegalArgumentException`）、`maxAttempts(String method, int retryTimes)`（非幂等恒 `1`；否则 `1 + retryTimes`）、`shouldRetryOnFailure(HttpException e)`（**仅** `e instanceof HttpIoException`）、`shouldRetryOnStatus(int statusCode)`（`500 <= s <= 599`） |
| `HttpCodec` | `public final` + 静态方法 | **★ 编解码唯一定义点**：`charsetOf(String contentType)`（解析 `charset=`，大小写不敏感、去引号，缺省 `UTF-8`；不可识别 → `HttpException`）、`encode(String text, String contentType)`、`decode(byte[] bytes, String contentType)` |
| `HttpHolder` | `public final` + 静态方法 | **★ 运行期实例持有唯一定义点**：`install(HttpClient)` / `client()`（未装配或已停止 → `HttpException`）/ `clear()` |
| `HttpIoException` | `public final` extends `HttpException` | **★ 网络层失败标记唯一定义点**（`JdkHttpTransport` 唯一构造点）：仅用于 `HttpRetry.shouldRetryOnFailure` 判别「可重试的网络失败」，**不进入公共面签名** |
| `JdkHttpTransport` | `public final`（`internal` 内唯一传输实现，**无接口**） | **★ 传输细节唯一定义点**（全模块唯一 `java.net.HttpURLConnection` 出现点；`java.net.URL` 仅出现在 `internal`——`HttpResource` 推导资源名、本类建连）：建连、**★ 超时合并（`connectTimeoutMillis` / `readTimeoutMillis`：逐请求值 `> 0` 优先，否则取全局默认，两段相互独立）**、写头 / 体（头表天然大小写不敏感，多值逐条写入）、读状态码、**★ 响应体上限判定（`requireWithinLimit`，读流与解压后共用一个判定方法）**、**★ `Accept-Encoding` 决策与 gzip 解压（内联于本类，纯 JDK `GZIPInputStream`，失败 → `HttpException("gzip 解压失败", IOException)`，解压后再判一次上限）**、响应头装配、`setInstanceFollowRedirects(false)`、keep-alive 策略、内置默认 `User-Agent` 常量（`aifei-http/1.0.0`）、`HttpIoException` 构造 |
| `JdkHttpClient` | `public final implements HttpClient` | **★ 执行编排唯一定义点**：资源名冻结一次 → 重试决策 → 逐次尝试（`before` 正序 / 发送 / `after` 逆序）→ 度量写回（总耗时 + 总尝试次数）→ 重试或收尾；**★ 拦截器链顺序唯一定义点**；**唯一日志记录点**（将重试时 `Log.get(...).warn(...)`）。传输实现由本类**内部新建** `JdkHttpTransport`（公开构造器 2 参，无接口、无注入构造器、无 `META-INF/services`）；私有静态嵌套类 `AttemptView implements HttpInterceptor.HttpAttempt` 提供只读视图（不单独计文件） |

依赖方向：`aifei.HttpPlugin` → `internal.*` → 根包（`HttpRequest` / `HttpResponse` / `HttpException` / `HttpInterceptor` / `HttpClient`）；`internal` **不**依赖 `aifei`；根包**不**依赖 `aifei`，只依赖 `internal` 中**非传输**的规则类（`HttpCodec` / `HttpRetry`）；头表由 `java.util.TreeMap(String.CASE_INSENSITIVE_ORDER)` 承载（纯 JDK 结构，不设头名匹配规则类）。

全模块**无** `META-INF/services`、**无**传输接口、**无**可注入构造器；编排语义（拦截器顺序、异常中止、重试、资源名恒定）由回环端点（`support.LoopbackServer`）+ 计数器覆盖，测试不引入伪传输实现。

### 6.2 `aifei`（装配接入）

| 类型 | 形态 | 职责 |
| --- | --- | --- |
| `HttpPlugin` | `public class implements cn.aifei.plugin.Plugin` | **全模块唯一引用 `cn.aifei.*`（除 `cn.aifei.log.`）的类**。见下方签名与生命周期 |

```java
public class HttpPlugin implements Plugin {

    public HttpPlugin(Prop prop);                          // prop == null → IllegalArgumentException

    public HttpPlugin addInterceptor(HttpInterceptor interceptor);   // 链式；null → IllegalArgumentException；已 start → HttpException

    @Override
    public void start();                                   // 无 throws（HttpException 未受检）

    @Override
    public void stop();
}
```

- **构造期只持 `Prop` 引用**：不解析、不校验、不建客户端（对齐 `MqPlugin` / `JobPlugin`）；`addInterceptor` 只累积列表（保序）。
- `start()`：① `HttpConfig.parse(prop.getProperties())`（非法 → `HttpException`，**不留半装配**）；② `new JdkHttpClient(config, snapshot(interceptors))`；③ `internal.HttpHolder.install(client)`；④ `AopKit.get().addSingletonObject(HttpClient.class, client)`；⑤ `started = true`。重复 `start()` **no-op**。
- `stop()`：`HttpHolder.clear()` → `started = false`（**不清空 `interceptors` 列表**，也不注销容器单例——框架无注销 API）。重复 `stop()` **no-op**。
- `stop()` 后再次 `start()`：实现取**保守口径**——复用首次装配的 `JdkHttpClient` 实例，**不重复向容器注册**（避免 `Singleton object already exists`）；`HttpClient` 无跨请求资源需关闭，故无副作用。

### 6.3 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 配置键名 / 默认值 / 解析 / 校验 / 非法值消息 | `internal.HttpConfig` |
| 资源名拼装（默认推导 + 显式覆盖优先级） | `internal.HttpResource` |
| 幂等白名单、重试次数换算、重试触发条件（网络失败 / 5xx） | `internal.HttpRetry` |
| 「网络层失败」标记 | `internal.HttpIoException`（构造点 `JdkHttpTransport`） |
| connect / read 超时的逐请求与全局合并 | `JdkHttpTransport#connectTimeoutMillis` / `#readTimeoutMillis` |
| 头名大小写不敏感匹配 | `java.util.TreeMap(String.CASE_INSENSITIVE_ORDER)` 的比较器（`HttpRequest` 头表与 `HttpResponse#of` 用同一比较器，不设匹配规则类） |
| charset 解析、`String` ↔ `byte[]` | `internal.HttpCodec` |
| `Accept-Encoding` 决策、gzip 解压（解压后再判一次上限） | `JdkHttpTransport`（内联） |
| 响应体上限判定 | `JdkHttpTransport#requireWithinLimit` |
| 单一 `HttpURLConnection` 出现点、`setInstanceFollowRedirects(false)`、keep-alive / `disconnect` 策略（`java.net.URL` 只出现在 `internal`：`HttpResource` 推导资源名、`JdkHttpTransport` 建连） | `JdkHttpTransport` |
| 拦截器链执行顺序（正序 `before` / 逆序 `after`）、收尾范围、异常原样传播、重试循环 | `internal.JdkHttpClient` |
| 运行期实例持有与「未装配即失败」消息 | `internal.HttpHolder` |
| `HttpResponse` 装配（字段拷贝 + 度量写回） | `HttpResponse#of`（调用点：`JdkHttpTransport` 单次尝试、`JdkHttpClient` 最终结果） |
| `HttpException` 构造与消息格式 | §5.5 表格（各抛出点按表逐字实现，不各写一套措辞） |
| 拦截器注册与顺序 | `HttpPlugin#addInterceptor` |
| 模块日志获取（`Log.get(本类.class)`，禁 `static` 字段 / `org.slf4j.*` / `System.err`） | `internal.JdkHttpClient`（唯一记录点） |

---

## 7. 配置键全名清单（`http.*`，共 5 键）

> 全部键名**写全前缀**；`internal.HttpConfig` 是这些字面量的唯一定义点，其余类**不得手写** `"http.connect-timeout"` 之类字面量（一律引用常量）。所有键**全部可选**，缺失即取默认值。

| # | 完整键名 | 类型 | 默认值 | 缺省行为 | 非法值 → 启动失败（`HttpException`，消息**必须**含键名与原值） |
| --- | --- | --- | --- | --- | --- |
| 1 | `http.connect-timeout` | `int`（毫秒） | `5000` | 所有请求的建连超时 | 非整数 / `< 1` → `配置项 http.connect-timeout 非法: 0（要求 >= 1）` |
| 2 | `http.read-timeout` | `int`（毫秒） | `10000` | 所有请求的读超时 | 非整数 / `< 1` → 同上格式 |
| 3 | `http.retry-interval` | `long`（毫秒） | `200` | 每次重试前的固定等待；`0` 合法（无等待，测试用） | 非整数 / `< 0` → 同上格式 |
| 4 | `http.max-response-bytes` | `int`（字节，**解压后**） | `8388608`（8 MiB） | 单次响应体读取上限 | 非整数 / `< 1` → 同上格式 |
| 5 | `http.gzip` | `boolean` | `false` | **不发送** `Accept-Encoding: gzip`，**不解压**（即使服务端硬编码返回 gzip 也原样返回字节）；`true` 时发送 `Accept-Encoding: gzip` 且对 `Content-Encoding: gzip` 的响应在模块内解压 | 非 `true` / `false`（大小写不敏感） → 同上格式 |

**不提供 `http.retry-times`**：重试次数没有全局键，只能逐请求 `retry(times)` 显式开启（仅 `GET` / `HEAD`）——重放是请求级风险决策，不给「配置一次、所有幂等请求都带重试」的隐式放大行为，也不再有「逐请求未设置」的继承哨兵。

**默认 `User-Agent`**：模块内置常量 `aifei-http/1.0.0`（`JdkHttpTransport` 内定义，**不可配**）；请求头未带 `User-Agent` 时由模块补上，逐请求可经 `header("User-Agent", ...)` 覆盖。

**不提供的键**：`http.follow-redirects`（行为固定为不跟随）、`http.cookie*`（无 Cookie 容器）、`http.headers.*`（默认头一律由拦截器注入）、`http.user-agent`（默认 UA 为内置常量）。**出现这些键不报错、不生效**——属未使用配置，与「不给键」等价。

**配置装载位置**：`aifei.HttpPlugin#start()` 内 `prop.getProperties()` 一行读取 → `internal.HttpConfig.parse(Properties)` 承接解析与校验（`internal` 不得 import `Prop`）。

---

## 8. 类图与关键时序图

### 8.1 类图

```mermaid
classDiagram
    direction LR

    class HttpClient {
        <<interface>>
        +exec(HttpRequest) HttpResponse
    }

    class HttpRequest {
        <<final>>
        -String method
        -String rawUrl
        -List~String~ queryPairs
        -Map~String, List~String~~ headers
        -String textBody
        -byte[] binaryBody
        -String explicitResource
        -int connectMillis
        -int readMillis
        -int retryTimes
        +of(String, String)$ HttpRequest
        +get(String)$ HttpRequest
        +post(String)$ HttpRequest
        +put(String)$ HttpRequest
        +delete(String)$ HttpRequest
        +head(String)$ HttpRequest
        +query(String, Object) HttpRequest
        +header(String, String...) HttpRequest
        +contentType(String) HttpRequest
        +body(String) HttpRequest
        +body(byte[]) HttpRequest
        +resource(String) HttpRequest
        +connectTimeout(int) HttpRequest
        +readTimeout(int) HttpRequest
        +retry(int) HttpRequest
        +method() String
        +url() String
        +explicitResource() String
        +headers() Map
        +body() byte[]
        +connectTimeout() int
        +readTimeout() int
        +retryTimes() int
    }

    class HttpResponse {
        <<final>>
        -int statusCode
        -Map~String, List~String~~ headers
        -byte[] body
        -long elapsedMillis
        -int attempts
        +of(int, Map, byte[], long, int)$ HttpResponse
        +statusCode() int
        +headers() Map
        +header(String) String
        +bodyAsBytes() byte[]
        +bodyAsString() String
        +elapsedMillis() long
        +attempts() int
    }

    class HttpInterceptor {
        <<interface>>
        +before(HttpAttempt) void
        +after(HttpAttempt) void
    }

    class HttpAttempt {
        <<interface>>
        +request() HttpRequest
        +resource() String
        +attempt() int
        +response() HttpResponse
        +error() Throwable
        +elapsedMillis() long
    }

    class HttpException {
        -int attempts
        +HttpException(String)
        +HttpException(String, Throwable)
        +HttpException(String, Throwable, int)
        +attempts() int
    }

    class HttpKit {
        <<final, 全 static>>
        +use()$ HttpClient
        +exec(HttpRequest)$ HttpResponse
    }

    class HttpConfig {
        <<internal, final>>
        +parse(Properties)$ HttpConfig
        +connectTimeout() int
        +readTimeout() int
        +retryInterval() long
        +maxResponseBytes() int
        +gzip() boolean
    }

    class HttpResource {
        <<internal, final>>
        +of(String, String, String)$ String
    }

    class HttpRetry {
        <<internal, final>>
        +IDEMPOTENT_METHODS$ Set~String~
        +requireIdempotent(String)$ void
        +maxAttempts(String, int)$ int
        +shouldRetryOnFailure(HttpException)$ boolean
        +shouldRetryOnStatus(int)$ boolean
    }

    class HttpCodec {
        <<internal, final>>
        +charsetOf(String)$ String
        +encode(String, String)$ byte[]
        +decode(byte[], String)$ String
    }

    class HttpHolder {
        <<internal, final>>
        +install(HttpClient)$ void
        +client()$ HttpClient
        +clear()$ void
    }

    class HttpIoException {
        <<internal, final, extends HttpException>>
    }

    class JdkHttpTransport {
        <<internal, final>>
        -HttpConfig config
        +JdkHttpTransport(HttpConfig)
        +execute(HttpRequest, int) HttpResponse
        -requireWithinLimit(int) void
        -acceptsGzip() boolean
        -decompressIfNeeded(HttpURLConnection, byte[]) byte[]
        -decompress(byte[]) byte[]
        ~connectTimeoutMillis(int, HttpConfig)$ int
        ~readTimeoutMillis(int, HttpConfig)$ int
    }

    class JdkHttpClient {
        <<internal, final>>
        -HttpConfig config
        -List~HttpInterceptor~ interceptors
        -JdkHttpTransport transport
        +JdkHttpClient(HttpConfig, List) 
        +exec(HttpRequest) HttpResponse
        -afterReverse(int, AttemptView) void
    }

    class HttpPlugin {
        <<aifei>>
        -Prop prop
        -List~HttpInterceptor~ interceptors
        -JdkHttpClient client
        -boolean started
        +HttpPlugin(Prop)
        +addInterceptor(HttpInterceptor) HttpPlugin
        +start() void
        +stop() void
    }

    HttpClient <|.. JdkHttpClient : implements
    HttpInterceptor *-- HttpAttempt : 嵌套只读视图
    HttpException <|-- HttpIoException : 内部标记
    HttpKit ..> HttpHolder : 取当前实例
    HttpHolder o-- HttpClient
    JdkHttpClient *-- JdkHttpTransport : 内部新建（无接口）
    JdkHttpClient ..> HttpConfig : 配置域
    JdkHttpClient ..> HttpResource : 资源名冻结
    JdkHttpClient ..> HttpRetry : 重试决策
    JdkHttpClient ..> HttpInterceptor : 正序 before / 逆序 after
    JdkHttpTransport ..> HttpConfig : 默认 UA / 上限 / gzip 开关
    JdkHttpTransport ..> HttpCodec : 请求文本体编码
    JdkHttpTransport ..> HttpIoException : 网络层失败
    HttpResponse ..> HttpCodec : bodyAsString 解码
    HttpRequest ..> HttpCodec : body() 编码
    HttpRequest ..> HttpRetry : retry() 幂等判定
    HttpPlugin ..> HttpConfig : parse
    HttpPlugin ..> JdkHttpClient : 新建
    HttpPlugin ..> HttpHolder : install / clear
```

> 类图事实要点：根包 6 类型 + `internal` 8 类型（含 `HttpIoException`，无传输接口）+ `aifei.HttpPlugin`；头表由纯 JDK 的 `TreeMap(String.CASE_INSENSITIVE_ORDER)` 承载，不单列类型。**没有** Controller / Render / Repository / Mapper / DTO / Service 层；`JdkHttpClient` 是唯一的执行编排类，其余 `internal` 类都是**纯规则类**（无状态、可独立单测）。类图为结构示意，未逐一列出私有辅助方法（建连 / 写体 / 读体 / 收头 / 度量重建 / 重试日志 / 等待）。

### 8.2 时序图 ①：一次成功请求（含拦截器链正序进 / 逆序收）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Kit as HttpKit
    participant Holder as HttpHolder
    participant Client as JdkHttpClient
    participant Res as HttpResource
    participant Retry as HttpRetry
    participant IA as 拦截器A
    participant IB as 拦截器B
    participant T as JdkHttpTransport
    participant Codec as HttpCodec

    Biz->>Kit: exec(HttpRequest.get("http://api.example.com/v1/orders").query("x", 1))
    Kit->>Holder: client()
    Holder-->>Kit: JdkHttpClient（未装配 → HttpException）
    Kit->>Client: exec(request)
    Client->>Res: of(explicitResource=null, "GET", request.url())
    Res-->>Client: "GET api.example.com/v1/orders"（★ 冻结一次，本次调用内恒定）
    Client->>Retry: maxAttempts("GET", 0)
    Retry-->>Client: 1
    Note over Client: 唯一一次尝试，attempt = 1
    Client->>IA: before(attempt 视图：resource / attempt=1；方法与 URL 读 request())
    IA->>Client: （可 header() 加鉴权头 / 可抛异常中止）
    Client->>IB: before(attempt 视图)
    IB->>Client: ok
    Client->>T: execute(request, 1)
    T->>T: 合并超时：逐请求 > 0 优先，否则取全局默认 → 5000 / 10000
    T->>Codec: encode(textBody, header("Content-Type"))
    Codec-->>T: byte[]（charset 缺省 UTF-8）
    T->>T: new URL / openConnection / setInstanceFollowRedirects(false)<br/>setConnectTimeout / setReadTimeout / 写头（含内置默认 User-Agent）/ 写体
    T->>T: getResponseCode()（3xx / 4xx / 5xx 均不抛）
    T->>T: readBody(InputStream)：★ requireWithinLimit 逐段判定
    T->>T: 若 config.gzip && Content-Encoding: gzip → 内联解压（再 requireWithinLimit 一次）
    T->>T: 收集响应头（null 键丢弃）/ 本次尝试耗时
    T-->>Client: HttpResponse.of(status, headers, body, 单次耗时, attempt=1)
    Client->>IB: after(attempt 视图：response 非 null / error = null / 耗时)
    Client->>IA: after(attempt 视图)（★ 逆序 C→B→A）
    Client->>Client: 重建度量：总耗时 + attempts=1
    Client-->>Kit: HttpResponse
    Kit-->>Biz: HttpResponse（statusCode / header / bodyAsString / elapsedMillis / attempts）
```

### 8.3 时序图 ②：一次重试（GET，`retry(2)`，端点前 2 次 503）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Client as JdkHttpClient
    participant Res as HttpResource
    participant Retry as HttpRetry
    participant I as 拦截器（每个）
    participant T as JdkHttpTransport

    Biz->>Client: exec(HttpRequest.get(url).retry(2))
    Client->>Res: of(null, "GET", url)
    Res-->>Client: resource（★ 只算一次，三次尝试共用同一值）
    Client->>Retry: maxAttempts("GET", 2)
    Retry-->>Client: 3

    rect rgb(245,245,245)
    Note over Client,T: 尝试 1（attempt = 1）
    Client->>I: before × N（正序，读到 resource / attempt=1）
    Client->>T: execute(request, 1)
    T-->>Client: HttpResponse(statusCode = 503)
    Client->>I: after × N（逆序，response = 503 响应）
    Client->>Retry: shouldRetryOnStatus(503)
    Retry-->>Client: true（500–599）
    Client->>Client: Log.get(...).warn(将重试) + sleep(http.retry-interval = 200ms)
    end

    rect rgb(245,245,245)
    Note over Client,T: 尝试 2（attempt = 2）
    Client->>I: before × N（正序）
    Client->>T: execute(request, 2)
    T-->>Client: HttpResponse(statusCode = 503)
    Client->>I: after × N（逆序）
    Client->>Retry: shouldRetryOnStatus(503)
    Retry-->>Client: true
    Client->>Client: sleep(200ms)
    end

    rect rgb(240,250,240)
    Note over Client,T: 尝试 3（attempt = 3）
    Client->>I: before × N（正序）
    Client->>T: execute(request, 3)
    T-->>Client: HttpResponse(statusCode = 200)
    Client->>I: after × N（逆序）
    Client->>Retry: shouldRetryOnStatus(200)
    Retry-->>Client: false
    end

    Client->>Client: 重建度量：总耗时（含 2 次 200ms 间隔）+ attempts = 3
    Client-->>Biz: HttpResponse(200, attempts = 3)（AC-R-05）
```

### 8.4 时序图 ③：超时失败（connect 超时 / read 超时 / 网络层失败）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant Client as JdkHttpClient
    participant I as 拦截器（每个）
    participant T as JdkHttpTransport
    participant Retry as HttpRetry
    participant Ex as HttpIoException

    Biz->>Client: exec(HttpRequest.get(url).connectTimeout(100))
    Client->>I: before × N（正序）
    Client->>T: execute(request, 1)
    T->>T: setConnectTimeout(100) / setReadTimeout(10000)
    alt 建连阶段超时（本机未监听端口 / 慢建连）
        T->>Ex: new HttpIoException("请求失败: GET <url>", ConnectException | SocketTimeoutException, 1)
    else 读响应阶段无数据超过 readTimeout
        T->>Ex: new HttpIoException("请求失败: GET <url>", SocketTimeoutException, 1)
    else 读流中途中断
        T->>Ex: new HttpIoException("请求失败: GET <url>", IOException, 1)
    end
    Note over T: finally 关闭流；异常路径额外 disconnect()
    Ex-->>Client: HttpException 子类实例（cause 保留底层 IOException）
    Client->>I: after × N（逆序，error = 该异常 / response = null / 该次尝试耗时）
    Client->>Retry: shouldRetryOnFailure(异常)
    alt 未开启重试（默认 0 次）或 attempts 已用尽
        Client->>Client: 不重建，原样抛出传输层异常（attempts = 已尝试次数；异常无耗时字段）
        Client-->>Biz: throw HttpException（cause = ConnectException，attempts = 1）
        Note over Biz: AC-R-07：抛出即失败；总耗时 ≤ connectTimeout + 宽容余量
    else 已开启重试且尚有余量
        Client->>Client: sleep(interval) 后进入下一次尝试
    end
```

> **异常路径不重包装拦截器异常**：若异常来自某个拦截器的 `before`（AC-R-11），模块**不再进入后续拦截器、不发送、不重试、不重建异常**，逆序对已进入者调用 `after` 后**原样抛出同一个异常实例**。

---

## 10. AC ↔ 实现点映射表（26 条全覆盖）

| AC | 判定条件摘要 | 实现点（类 / 方法） | 验证通道 |
| --- | --- | --- | --- |
| `AC-R-01` | 根包顶层 public 类型集合恰等于 6 个 | 根包 6 个 `.java` 文件（§5.8） | 门禁 **⑤ `publicSurfaceExact`**（数量 + 文件名集合精确相等）+ 编译产物反射扫描 |
| `AC-R-02` | 除 `aifei`（provided）外零第三方依赖 / 源码 import 受限 | `pom.xml`；`internal` 与根包全无第三方 import | 门禁 **① `noThirdPartyReference`** + **② `frameworkOnlyInBridgePackage`** + `mvn dependency:tree` |
| `AC-R-03` | 全部 class major = 52；无 Java 8 后语法 | `pom.xml`（source/target 1.8） | 门禁 **⑧ `java8Compatibility`** + 构建后 `javap -verbose` 批量断言 |
| `AC-R-04` | 未开启重试时端点计数 == 1 | `HttpRetry#maxAttempts`（`retryTimes=0` → 1）+ `JdkHttpClient#exec` | `JdkHttpTransportTest`（回环计数器） |
| `AC-R-05` | GET + `retry(2)`：前 2 次 503、第 3 次 200 → 计数 3、`attempts == 3` | `HttpRetry.IDEMPOTENT_METHODS` / `maxAttempts` / `shouldRetryOnStatus` + `JdkHttpClient` 重试循环 | `JdkHttpClientTest`（回环端点）+ `JdkHttpTransportTest` |
| `AC-R-06` | POST 无法开启重试（拒绝并抛出），端点计数 == 1 | `HttpRequest#retry` → `HttpRetry#requireIdempotent`（`IllegalArgumentException`）；`maxAttempts` 对非幂等恒 1 | `HttpRetryTest` + `HttpRequestTest`（拒绝路径）+ 集成计数 |
| `AC-R-07` | 连接未监听端口 → `HttpException`，cause 为 `ConnectException`，总耗时受限 | `JdkHttpTransport`（`HttpIoException` 包装 `IOException`）+ `JdkHttpTransport#connectTimeoutMillis` | `JdkHttpTransportTest`（耗时 + 异常链） |
| `AC-R-08` | read 超时 → `HttpException`，耗时 ≥ readTimeout | `JdkHttpTransport#setReadTimeout` + 读流 `catch IOException` | `JdkHttpTransportTest` |
| `AC-R-09` | 全局 read 5000 + 逐请求 100 → 按 100 触发 | `JdkHttpTransport#readTimeoutMillis`（逐请求 `> 0` 优先） | `JdkHttpTransportTimeoutsTest` + `JdkHttpTransportTest` |
| `AC-R-10` | 进入 `A→B→C`，收尾 `C→B→A`，各恰好一次 | `JdkHttpClient#exec`（正序 `before` 循环 + 逆序 `afterReverse`） | `JdkHttpClientTest`（记录列表断言） |
| `AC-R-11` | B 抛异常 → C 未进入、端点计数 0、异常原样 | `JdkHttpClient`（`entered` 计数 + `catch RuntimeException → 逆序 after → rethrow`） | `JdkHttpClientTest` + `JdkHttpTransportTest`（计数 0） |
| `AC-R-12` | 默认资源名 == `GET api.example.com/v1/orders` | `HttpResource#of`（去 query、method 大写；未显式写端口时省略、显式写出的端口原样保留） | `HttpResourceTest`（固定字面量期望，不用实现推导） |
| `AC-R-13` | 显式 `resource = "order.query"` → 拦截器读到该值 | `HttpResource#of`（explicit 优先，原样返回）+ `HttpRequest#resource` | `HttpResourceTest` + `JdkHttpClientTest` |
| `AC-R-14` | 重试 3 次资源名完全相同；异常路径同值；推导只在 `HttpResource` | `JdkHttpClient#exec`（冻结一次）+ `HttpResource` | `JdkHttpClientTest` + 门禁 **⑥ `resourceDerivationOnlyInHttpResource`** |
| `AC-R-15` | 连接拒绝 / 超时 / 非法 URL / 解码失败 → 均 `HttpException`（cause 保留），无受检异常外泄 | `HttpIoException` / `HttpResource`（MalformedURL → `HttpException`）/ `HttpCodec`；公共面所有方法**无 `throws`** | `HttpCodecTest` + `JdkHttpTransportTest` + 编译期（签名无受检异常） |
| `AC-R-16` | 500 正常返回可读体；404 即便开启重试也计数 1 | `JdkHttpTransport`（不按状态码抛）+ `HttpRetry#shouldRetryOnStatus`（仅 5xx） | `JdkHttpTransportTest` |
| `AC-R-17` | `start` 后 `@Inject HttpClient` 非 null；`stop` 后 `HttpKit` 抛 `HttpException`；重复 start/stop 幂等 | `HttpPlugin#start/stop` + `HttpHolder#install/client/clear` | `HttpPluginTest` + `HttpKitTest` |
| `AC-R-18` | 超时 0 / 负数、重试间隔负数、上限 0、`http.gzip` 非布尔 → 启动失败，消息含键名与原值 | `HttpConfig#parse` | `HttpConfigTest` |
| `AC-R-19` | 用例前后 JVM `http.maxConnections` / `http.keepAlive` 不变；源码无写入 | 全模块**无任何** `System.setProperty` / `getProperties().put` | 单元快照比对 + 门禁 **④ `noJvmGlobalPropertyWrite`** |
| `AC-R-20` | 断网可跑；测试源码 URL host 只允许 `127.0.0.1` / `localhost` | `support/LoopbackServer`（回环端点 + 计数） | 门禁 **⑩ `testSourcesOfflineOnly`** + CI 断网跑 `mvn clean verify` |
| `AC-R-21` | 中文 + emoji 往返；GBK 响应按 GBK 解码；二进制字节级相等 | `HttpCodec#encode/decode/charsetOf` + `HttpResponse#bodyAsString/bodyAsBytes` | `HttpCodecTest` + `JdkHttpTransportTest` |
| `AC-R-22` | 状态码 / 头（`headers()` 大小写不敏感、多值可枚举）/ 体 / 耗时 / 尝试次数可读 | `HttpResponse` 全部访问器 + `JdkHttpClient` 度量写回 | `JdkHttpTransportTest` |
| `AC-R-23` | query 中文 / 空格 / `&` 编码正确；自定义头可达；`byte[]` 体字节级到达 | `HttpRequest#query`（`URLEncoder` UTF-8）/ `header` / `body(byte[])` | `JdkHttpTransportTest`（端点回显） |
| `AC-R-24` | 默认不发 `Accept-Encoding: gzip`；302 不跟随；开启 gzip 后正确解压 | `JdkHttpTransport`（内联 `Accept-Encoding` 决策与解压）+ `JdkHttpTransport#setInstanceFollowRedirects(false)` | `JdkHttpTransportTest` |
| `AC-R-25` | 超限 → `HttpException`（消息含上限值）；未超限正常 | `JdkHttpTransport#requireWithinLimit`（读流与解压后共用） | `JdkHttpTransportTest` |
| `AC-R-26` | 无 `java.sql.`、无 `aifei-db`；接入包存在 `HttpPlugin` | 全模块 | 门禁 **③ `noSqlReference`** + **⑨ `bridgePackageExists`** + `dependency:tree` |

> `docs/testing.md` 按上表逐行展开为「AC 编号 ↔ 用例类#方法 ↔ 结果」三列映射，G4 门禁据此核对。

---

## 11. 架构门禁设计（`ArchitectureBoundaryTest`）

- **位置 / 机制**：`src/test/java/cn/hg/aifei/http/ArchitectureBoundaryTest.java`；`Files.walk(Paths.get("src/main/java"))` 收集全部 `.java`，按**源码文本**断言（路径分隔符归一化为 `/`）。
- **执行位置**：**必须在 `aifei-http/` 根目录**（依赖相对路径 `src/main/java`），不得放宽断言。
- **关键常量**：

```java
private static final Path   SOURCE_ROOT       = Paths.get("src/main/java");
private static final Path   TEST_ROOT         = Paths.get("src/test/java");
private static final String ROOT_PACKAGE      = "cn/hg/aifei/http/";
private static final String BRIDGE_PACKAGE    = "cn/hg/aifei/http/aifei/";
private static final String INTERNAL_PACKAGE  = "cn/hg/aifei/http/internal/";
private static final String LOG_PACKAGE       = "cn.aifei.log.";
private static final int    EXPECTED_PUBLIC_TYPES = 6;
private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<>(Arrays.asList(
        "HttpClient.java", "HttpRequest.java", "HttpResponse.java",
        "HttpKit.java", "HttpException.java", "HttpInterceptor.java"));
```

### 11.1 断言清单（**10 条门禁断言**，另 5 例自证共 15 例）

| # | 测试方法 | 判定口径 | 覆盖 AC |
| --- | --- | --- | --- |
| ① | `noThirdPartyReference` | 每个 `.java` 的每条 `import`：FQN 必须以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.http.` 之一开头，否则失败（本模块**零第三方**，比 `aifei-mq` 的「只允许实现包」更严——无实现包可放行） | AC-R-02 |
| ② | `frameworkOnlyInBridgePackage` | `import cn.aifei.…`（不含 `cn.hg.aifei.http.`）：若**不以** `cn.aifei.log.` 开头 → 文件路径必须含 `BRIDGE_PACKAGE`；若**以** `cn.aifei.log.` 开头 → 文件路径必须含 `BRIDGE_PACKAGE` **或** `INTERNAL_PACKAGE`（模块自身记录的唯一例外） | AC-R-02 |
| ③ | `noSqlReference` | 全模块任何 `.java` 不得出现 `import java.sql.` | AC-R-26 |
| ④ | `noJvmGlobalPropertyWrite` | 全模块任何 `.java` 不得出现 `System.setProperty`、`System.getProperties().put`，也不得出现字符串字面量 `http.maxConnections` / `http.keepAlive`（**只读不写**，AC-R-19） | AC-R-19 |
| ⑤ | `publicSurfaceExact` | 根包**直接子文件**（含 `ROOT_PACKAGE` 且其后不再含 `/`）的 `.java` 数量**精确等于 6**，且文件名集合**精确等于** `EXPECTED_ROOT_TYPES`，6 个类型均为 `public`（反射口径）；`HttpInterceptor.HttpAttempt` 为**嵌套类型**，不单独计数 | AC-R-01 |
| ⑥ | `resourceDerivationOnlyInHttpResource` | 除 `internal/HttpResource.java` 外，任何 `.java` 不得**同时**出现 `getHost()` 与 `getPath()` 两个调用（资源名推导单点）；`HttpRequest#url()` 只做字符串拼接，不得解析 URL | AC-R-14 |
| ⑦ | `jdkTransportOnlyInInternal` | 根包 6 个文件不得 `import java.net.URL` / `java.net.HttpURLConnection`；`HttpURLConnection` 只能出现在 `INTERNAL_PACKAGE` 下（传输细节不外溢） | AC-R-02 |
| ⑧ | `java8Compatibility` | 全模块 `.java` 不得出现 `List.of(` / `Map.of(` / `Set.of(` / `record ` 声明 / `var ` 局部声明 / text block `"""` / `sealed `（按源码文本逐条扫描；`instanceof` 模式变量由编译期 `source/target=1.8` 兜底，门禁不单独扫描） | AC-R-03 |
| ⑨ | `bridgePackageExists` | `SOURCE_ROOT/BRIDGE_PACKAGE` 必须为目录，且存在以 `BRIDGE_PACKAGE + "HttpPlugin.java"` 结尾的源文件 | AC-R-26 |
| ⑩ | `testSourcesOfflineOnly` | 扫描 `src/test/java` 全部 `.java`：先按五态状态机（代码 / 字符串 / 字符 / 行注释 / 块注释）**剥离注释**，再取 `http://` / `https://` 字面量（协议名**大小写不敏感**），其 host **只能是** `127.0.0.1` 或 `localhost`（AC-R-20，零外网）；另含 **5 例自证**（代码里的外部地址必被命中、注释内地址不命中、字符串内 `//` 与字符字面量引号不误判、协议名大小写、普通斜杠不误判） | AC-R-20 |

- 10 条断言**未引用任何具体 `internal` 类型**（⑥ 只指名 `internal/HttpResource.java`，⑦ 只约束 `HttpURLConnection` 位于 `INTERNAL_PACKAGE`），故 `internal` 内部结构调整不触及 `ArchitectureBoundaryTest`；⑩ 对测试只访问回环端点成立。
- 断言⑤**只按文件数 + 文件名集合**，不解析类型修饰符：新增公共类型的唯一合法途径是**过设计决策并同步本文 §5**，而不是改断言。
- 门禁**不得为兼容错误用法而放宽或绕过**。

---

## 12. 依赖与构建

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | **`provided`** | 框架内核：`cn.aifei.plugin.Plugin` / `cn.aifei.aop.AopKit` / `cn.aifei.util.Prop`（**仅 `aifei` 接入包**）+ `cn.aifei.log.Log`（`internal` / `aifei` 的记录点）。**不向下游传递**，消费方必须自带（README 声明） |
| `junit:junit:4.13.2` | `test` | 单元测试与架构门禁 |

- **零第三方 compile、零 optional**：本模块无任何第三方实现依赖（传输实现是 JDK 自带 `HttpURLConnection`，gzip 解压是 JDK 自带 `GZIPInputStream`），**不引入日志绑定**（无 `slf4j` / `logback` / `log4j`），也无 `optional` 可选依赖。
- **零 DB**：全模块禁 `import java.sql.`，不依赖 `aifei-db`。
- **构建插件**：`maven-compiler-plugin`（`source`/`target` = `1.8`，`encoding` = `UTF-8`，`showWarnings` 按仓库既有口径）、`maven-surefire-plugin`（与 `aifei-mq` / `aifei-websocket` 版本一致）。
- **验证命令**（模块根目录，见 `AGENTS.md`）：

```bash
cd aifei-http
mvn clean verify
```

---

## 14. `aifei-http-demo`（示例工程，平级目录，不随模块发布）

- **位置**：`aifei-http-demo/`（仓库根、与 `aifei-http/` 平级）；端口 **18120**；依赖 `io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT` + `cn.aifei:aifei`（demo 自带，验证模块 `provided` 口径）。
- **离线可跑**：demo 自带**本地回环 echo 端点**，页面**不请求任何外网地址**；端点支持 6 种可控行为（回显 query / 请求头 / 请求体、指定状态码、延迟 N 毫秒、前 N 次 5xx、gzip 压缩响应、重定向到自身）。
- **页面**：单页（`src/main/webapp/view/http/index.html` + `assets/{js,css}`），零构建工具，覆盖 8 个场景（请求构造 / 发送与响应 / 重试 / 超时 / 拦截器与资源名 / 空态 / 错误态 / 连接池边界只读展示）。
- **不出原型、不走 QA 基线门禁**；**不得**因页面需求回头要求模块新增公共 API。
- **启动 / 停止**：`start-demo.bat` / `stop-demo.bat`（对齐 `aifei-mq-demo` / `aifei-job-demo`）。

---

> **一句话总览**：`io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT` 单模块 —— 根包 **6 个公共类型**（`HttpClient` / `HttpRequest` / `HttpResponse` / `HttpKit` / `HttpException` / `HttpInterceptor`，合计 46 个公共成员）+ `internal` 8 个非承诺类型（配置 / 资源名 / 重试 / 编解码 / 实例持有 / 网络失败标记 / 纯 JDK 传输 / 执行编排）+ `aifei.HttpPlugin` 单一装配入口。零第三方、无 provider、无短路、默认不重试；超时、重试、拦截、编解码、资源名各有唯一定义点。

## 极简设计取舍

- 公共面固定 6 类型、46 个公共成员：请求头只有覆盖语义（`header(name, values...)`，无追加方法），重试只有逐请求入口（`retry(times)`，无全局重试次数键、无逐请求间隔），拦截器视图不重复转发请求已有的方法 / URL 读取器。
- 请求用可变构建器、响应为不可变值对象，不堆叠多余重载与参数对象；`HttpKit`（静态）与 `HttpClient`（`@Inject`）是同一对象的两个入口，与生态 `XxxKit.use()` 同口径。
- 传输层只有 `internal.JdkHttpTransport` 一个实现，**不设传输接口**、无 SPI、无 provider、无注入构造器；单测走回环端点覆盖编排语义。
- 零第三方依赖：只用 JDK `HttpURLConnection` 与 `GZIPInputStream`；不引入日志绑定、DB、Web 依赖。
- 头表大小写不敏感由 `TreeMap(String.CASE_INSENSITIVE_ORDER)` 承载，不设头名匹配规则类；gzip 决策与解压内联在传输实现内，不设独立工具类；`HttpIoException` 与 `HttpHolder` 保留，因为前者承载「网络层失败」类型标记（不能用 `cause instanceof IOException` 替代，gzip 解压失败也是 `IOException`），后者避免把「写入客户端」暴露到公共面。
- 重试触发条件、资源名规则、拦截器正逆序、异常与超时口径集中在 `internal` 唯一定义点，调用方不复制规则。
- 不提供异步、连接池配置、协议协商、HTTP/2、非幂等重试；不新建全局配置或改写 JVM 全局属性。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
