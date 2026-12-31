# aifei-http

aifei 生态的**出站 HTTP 统一客户端**（库模块 / SDK）：业务只构造请求、读响应，超时、重试、拦截、编解码、资源名由模块统一负责。

## 1. 定位与场景

业务调下游 HTTP 时，超时、重试、gzip、响应体上限、鉴权头与埋点这些事不该每个调用点重写一遍——本模块把它们收到一个客户端里，业务只写「构造请求 → 发送 → 读响应」。

- 适合：调用第三方开放接口、内部 HTTP 服务；需要统一超时 / 重试口径、统一鉴权头与埋点、或想限制单次响应体大小的场景。
- 不适合 / v1 不做：不支持 HTTP/2；连接池受 JVM 全局属性约束且**模块只读不写**；超时只有 connect / read 两段，**无整体 deadline、不可取消在途请求**；无 provider / SPI / 后端切换；无异步 / 回调 / Future；无 multipart 与文件上传下载高层封装；无 Cookie 容器与持久化；不提供重定向完整语义矩阵（303 / 307 / 308，行为固定为不跟随）；无代理认证 / mTLS 高层配置；无熔断限流（属 `aifei-sentinel`）。
- 坐标：`io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT`
- 包名：`cn.hg.aifei.http`；Java 8（class major 52）
- 零第三方：传输实现只用 JDK `HttpURLConnection`，gzip 解压只用 JDK `GZIPInputStream`；不引 okhttp / jackson / slf4j / commons-*
- 模块**零 `aifei-sentinel` 依赖**，只以统一口径产出资源名（`METHOD host path`）供其 `HttpInterceptor` 自行埋点；该维度与 sentinel 入站维度「全限定类名#方法名」是两个不同维度，可同表并存

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-http</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 消费方必须自带框架内核：本模块对 aifei 是 provided，不向下游传递 -->
<dependency>
    <groupId>cn.aifei</groupId>
    <artifactId>aifei</artifactId>
    <version>1.1.2</version>
</dependency>
```

### 2.2 装配

```java
// AppConfig 内：配置源就绪后加入插件
plugins.add(new HttpPlugin(prop)
        .addInterceptor(new AuthInterceptor())     // 注册顺序 = 进入顺序，收尾为逆序
        .addInterceptor(new MetricsInterceptor()));
```

装配完成后：`@Inject HttpClient` 取到单例；静态上下文（工具方法 / 脚本）用 `HttpKit`：`use()` 取同一实例、`exec(HttpRequest)` 发送请求。

### 2.3 发一个请求，看到第一个结果

```java
public class OrderService {

    @Inject HttpClient http;                       // 与 HttpKit.use() 是同一个对象

    public String detail(String id) {
        HttpResponse response = http.exec(HttpRequest.get("https://api.example.com/v1/orders")
                .query("id", id)
                .header("Accept", "application/json")
                .connectTimeout(1000)
                .readTimeout(3000));

        if (response.statusCode() != 200) {        // 非 2xx 不抛异常，由业务判断
            return null;
        }
        return response.bodyAsString();
    }
}
```

看到结果：`response.statusCode()` 为 `200`、`bodyAsString()` 是响应体文本、`attempts()` 为 `1`、`elapsedMillis()` 为本次耗时。本节不需要任何配置（`http.*` 全部可选，默认值见 [7.1](#71-配置键总表)）。

## 3. 常用用法

### 3.1 能力速查

| 能力 | 用法 |
| --- | --- |
| 请求构造 | `HttpRequest.get/post/put/delete/head(url)` 或 `of(method, url)`；`query` / `header(name, values...)`（覆盖）/ `contentType` / `body(String)` / `body(byte[])` / `resource` |
| 逐请求覆盖 | `connectTimeout(ms)` / `readTimeout(ms)` / `retry(times)`（仅 `GET` / `HEAD`） |
| 发送 | `HttpClient#exec(HttpRequest)` / `HttpKit.exec(HttpRequest)`（静态门面取实例用 `HttpKit.use()`） |
| 响应 | `statusCode()` / `header(name)`（大小写不敏感，取首值）/ `headers()`（多值枚举）/ `bodyAsString()` / `bodyAsBytes()` / `elapsedMillis()` / `attempts()` |
| 拦截器 | 实现 `HttpInterceptor`：`before(HttpAttempt)` 必写、`after(HttpAttempt)` 选写（默认空） |
| 资源名 | 默认 `METHOD host path`（去 query、含非默认端口）；`resource(...)` 可完全覆盖 |

### 3.2 请求头只有覆盖语义

`header("X-Token", "v1")` 之后再 `header("X-Token", "v2")` 得到的是 `v2`，没有追加方法；要写多个取值就一次给全：`header("Accept", "a", "b")`。不传值或传 `null` 数组等价于移除该头。

### 3.3 非 2xx 不抛异常

3xx / 4xx / 5xx 一律返回 `HttpResponse`，由业务判读状态码；只有传输失败、配置非法、未装配、超限、解码失败、重试被拒绝才抛 `HttpException`（见 [7.2](#72-异常对照)）。

### 3.4 重试只能逐请求开启

`retry(times)` 默认 0 次，无全局重试次数键：

- 仅 `GET` / `HEAD` 可开启；对非幂等方法调用会**当场抛** `IllegalArgumentException`（不静默忽略）
- 触发条件 = 网络层失败 **或** 5xx；4xx / 3xx / 解码失败 / 解压失败 / 超限 / 非法 URL **不重试**
- 退避固定取 `http.retry-interval`，无指数、无抖动

## 4. 深入使用

### 4.1 查询订单详情：非 2xx 由业务判读

业务问题：查订单时下游可能返回 404 或 500，业务要区分「订单不存在」和「下游故障」。

```java
public String loadOrder(String orderId) {
    HttpResponse response = http.exec(HttpRequest.get(orderBaseUrl + "/v1/orders/" + orderId));
    switch (response.statusCode()) {
        case 200:
            return response.bodyAsString();           // 解析由业务自己的 JSON 库完成
        case 404:
            return null;                              // 订单不存在是业务结果，不是异常
        default:
            throw new OrderQueryException("下游返回 " + response.statusCode()
                    + "，attempts=" + response.attempts());
    }
}
```

本场景无额外配置（默认超时 5s / 10s）。会影响这段业务的语义：非 2xx 不抛异常，状态码与响应体都要业务自己判读；只有传输层失败才抛 `HttpException`。

### 4.2 查库存：GET 才开重试

业务问题：库存查询偶发抖动，重试一次能救回来；但同样的读接口不能对所有请求隐式放大。

```java
public int stockOf(String sku) {
    HttpResponse response = http.exec(HttpRequest.get(inventoryBaseUrl + "/v1/stock")
            .query("sku", sku)
            .connectTimeout(500)
            .readTimeout(1500)
            .retry(2));                               // 仅 GET / HEAD 可开启
    if (response.statusCode() != 200) {
        throw new InventoryUnavailableException("库存服务不可用：" + response.statusCode());
    }
    return Integer.parseInt(response.bodyAsString());
}
```

重试间隔由 `http.retry-interval` 统一决定（默认 `200` 毫秒）。会影响这段业务的语义：只有网络层失败与 5xx 会重试，4xx / 3xx / 解码失败 / 超限 / 非法 URL 不重试；每次重试前模块记一条 `warn` 日志，响应里的 `attempts()` 可核对实际尝试次数。

### 4.3 拉取大 JSON 配置：开启 gzip 并限制响应体

业务问题：配置中心返回的 JSON 压缩后只有几十 KB，解压后可能几 MB；不能让异常的大响应把内存打满。

```properties
http.gzip = true
http.max-response-bytes = 2097152
```

```java
public String fetchConfig() {
    HttpResponse response = http.exec(HttpRequest.get(configBaseUrl + "/v1/config")
            .header("Accept", "application/json"));
    if (response.statusCode() != 200) {
        throw new ConfigUnavailableException("配置中心返回 " + response.statusCode());
    }
    return response.bodyAsString();
}
```

会影响这段业务的语义：`http.gzip = true` 时模块发送 `Accept-Encoding: gzip` 并在模块内解压；`http.max-response-bytes` 作用于**解压后**字节数，超限直接失败（`HttpException`）而**不截断返回**；超限路径会断开连接而不归还复用。

### 4.4 统一鉴权头与耗时埋点

业务问题：十几个下游都要带同一个签名头，还想把每次调用的耗时与资源名打到监控。

```java
public class AuthInterceptor implements HttpInterceptor {

    @Override
    public void before(HttpAttempt attempt) {
        attempt.request().header("X-App-Id", appId).header("X-Trace-Id", TraceKit.getTraceId());
    }
}
```

```java
public class MetricsInterceptor implements HttpInterceptor {

    @Override
    public void before(HttpAttempt attempt) {
        // 进入阶段即可读到最终资源名与尝试序号
        metrics.start(attempt.resource(), attempt.attempt());
    }

    @Override
    public void after(HttpAttempt attempt) {
        // 收尾阶段另可读到本次尝试的响应 / 异常与耗时
        metrics.finish(attempt.resource(), attempt.attempt(), attempt.elapsedMillis(), attempt.error());
    }
}
```

装配时按进入顺序注册（`AuthInterceptor` 先、`MetricsInterceptor` 后），收尾逆序执行。会影响这段业务的语义：每次尝试都会完整走一遍 `before` 正序 → 发送 → `after` 逆序，重试即重新走一遍（一次 `exec` 内拦截器被调用 `attempts()` 次）；`before` 任一抛异常即**不发送、不重试**并原样传播；拦截器**不支持短路**（无返回值，无法合成响应）；`after` 抛异常不重试。

## 5. 高级使用

### 5.1 拦截器的执行顺序与异常

- 每次尝试内 `before` 正序、`after` 逆序，各恰好一次；重试即重新走一遍
- 只有 `before` 已进入的拦截器才收到 `after`（`before` 抛异常的那个自己也收到，可在 `error()` 看到异常）
- 任一 `before` 抛异常 → 后续不进入、**不发送**、**不重试**，异常原样传播；**不支持短路**（无返回值，无法合成响应）
- 传输层抛 `HttpException` 时全部 `after` 照常逆序调用（`error()` 为该异常、`response()` 为 `null`）
- 拦截器 `after` 抛异常**不重试**：本次尝试已有失败时，收尾异常挂到该失败的 `suppressed`；否则收尾全部跑完后抛首个 `after` 异常（其余 `after` 异常挂到它的 `suppressed`）

### 5.2 资源名与 aifei-sentinel 埋点

资源名默认 `METHOD host path`（去 query、含非默认端口），`resource(...)` 可完全覆盖。需要按资源名做熔断限流时，用 `aifei-sentinel` 的 `HttpInterceptor` 自行埋点：本模块不依赖 sentinel，只保证资源名口径统一（见 [1](#1-定位与场景)）。

### 5.3 静态上下文取用

非注入场景（工具方法、启动期脚本）用 `HttpKit`：`HttpKit.use()` 取与 `@Inject HttpClient` 同一实例，`HttpKit.exec(HttpRequest)` 直接发送。`stop()` 后 `HttpKit` 调用抛 `HttpException`（见 [6](#6-注意事项与技术难点)）。

### 5.4 没有可替换的传输实现

传输实现只有 JDK `HttpURLConnection` 一个，不设传输接口、不提供 SPI 或注入入口；也没有更多扩展点。业务侧唯一的定制入口是拦截器与 `resource(...)`。

## 6. 注意事项与技术难点

1. `HttpRequest` 是**可变构建器**且**非线程安全**：不要跨线程共享；一次 `exec()` 返回后可安全复用。
2. `stop()` 只清静态门面：`HttpKit` 调用将抛 `HttpException`，但**已注入的 `HttpClient` 字段仍持旧实例**（框架无注销单例的 API，属已知边界）；`stop()` 后再次 `start()` 复用首次装配的实例，不重复注册。
3. 响应体超限直接失败，**不截断返回**（截断会产出不可解析的残体）。
4. 模块自身日志经 `cn.aifei.log.Log` 惰性取用，唯一记录点是「将重试」时的一条 `warn`。
5. 请求头表与响应头表**同为大小写不敏感的字母序**：同名头只占一个键，键的大小写取**首次写入**（请求）/ 首次出现（响应）的写法；取全部取值用 `headers().get(name)`（`header(name)` 只给首个取值）。
6. 拦截器收尾抛异常的处理见 [5.1](#51-拦截器的执行顺序与异常)。
7. 启动期失败位置：`http.*` 取值非法（非整数、越界、非布尔）→ `HttpPlugin.start()` 失败，异常消息含**键名与原值**；未装配即取用 → `HttpException`。
8. 连接复用：读完响应体关闭流、归还 JDK 连接缓存；仅异常与超限路径断开连接。

## 7. 参考

### 7.1 配置键总表

`http.*`，全部可选：

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `http.connect-timeout` | `5000` | 建连超时（毫秒），须 ≥ 1 |
| `http.read-timeout` | `10000` | 读超时（毫秒），须 ≥ 1 |
| `http.retry-interval` | `200` | 每次重试前的固定等待（毫秒），`0` 合法 |
| `http.max-response-bytes` | `8388608`（8 MiB） | 单次响应体上限，作用于**解压后**字节数，须 ≥ 1 |
| `http.gzip` | `false` | `true` 时发送 `Accept-Encoding: gzip` 并在模块内解压 |

取值非法（非整数、越界、非布尔）→ 启动失败，异常消息含**键名与原值**。

**不提供的键**：`http.retry-times`（重试次数只能逐请求 `retry(times)` 开启，避免「配一次、所有幂等请求都带重试」的隐式放大）、`http.user-agent`（默认 `User-Agent` 是模块内置常量 `aifei-http/1.0.0`，逐请求 `header("User-Agent", ...)` 可覆盖）、`http.follow-redirects`（行为固定为不跟随）、`http.cookie*`（无 Cookie 容器）、`http.headers.*`（通用默认头请用拦截器注入）。这些键出现在配置里不报错也不生效。

### 7.2 异常对照

| 场景 | 抛出 |
| --- | --- |
| 传输失败 / 配置非法 / 未装配 / 超限 / 解码失败 / 重试被拒绝 | `HttpException`（`extends RuntimeException`），底层原因在 `getCause()` |
| 调用方参数当场写错（`null`、负数、空白名）；对非 `GET` / `HEAD` 调用 `retry(times)` | `IllegalArgumentException` |

### 7.3 常见问题

- **为什么 404 没抛异常**：3xx / 4xx / 5xx 一律返回 `HttpResponse`，由业务判读（[3.3](#33-非-2xx-不抛异常)）。
- **为什么 `retry(2)` 后 `attempts()` 还是 1**：只有网络层失败与 5xx 会重试；4xx、3xx、解码 / 解压失败、超限、非法 URL 不重试（[3.4](#34-重试只能逐请求开启)）。
- **想让所有请求都带某个头**：用拦截器注入；`http.headers.*` 不存在，配置里写了也不生效（[7.1](#71-配置键总表)）。
- **响应太大直接失败**：`http.max-response-bytes` 是解压后上限，超限不截断（[4.3](#43-拉取大-json-配置开启-gzip-并限制响应体)）。
- **`stop()` 之后注入的客户端还能用**：属已知边界，`stop()` 只清静态门面（[6](#6-注意事项与技术难点)）。

### 7.4 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 公共面签名与架构约束 |
| [docs/testing.md](docs/testing.md) | 测试策略与用例清单 |
| [AGENTS.md](AGENTS.md) | 开发约束：硬约束、包边界、唯一定义点清单、验证命令 |

## 极简设计

- 六个公共类型：`HttpClient` / `HttpRequest` / `HttpResponse` / `HttpKit` / `HttpException` / `HttpInterceptor`；接入插件在 `aifei` 包，非承诺 API。
- 一次调用直达目标：构造请求 → 发送 → 读响应；超时、重试、gzip、拦截、资源名由模块统一处理，业务不接触 `HttpURLConnection`。
- 请求头只有覆盖语义：`header(name, values...)` 一个方法覆盖单值与多值，不设追加方法，鉴权头不会随重试累积。
- 重试只有逐请求入口：无全局重试次数键，重放风险由发起方逐请求决定；只对 `GET` / `HEAD` 开放，只对网络失败与 5xx 生效。
- 零第三方：传输只用 JDK `HttpURLConnection`，不引 okhttp / jackson / slf4j，不支持 HTTP/2。
- 行为可预期：非 2xx 不抛异常、由业务判读；超时只有 connect / read 两段；拦截器 `before` 正序、`after` 逆序。
- 配置克制：`http.*` 五键全可选，均有明确默认值；JVM 全局属性只读不写，模块不接管全局行为。
- 不做可替换后端：传输实现只有 `JdkHttpTransport` 一个，不设传输接口、不提供 SPI 或注入入口。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
