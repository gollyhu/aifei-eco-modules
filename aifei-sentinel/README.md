# aifei-sentinel

## 定位与场景

给 aifei 应用加一层流量治理：流量控制、熔断降级、热点参数限流、系统自适应保护与黑白名单。业务代码只注册一个拦截器、写一个降级策略，不出现任何 Sentinel 类型。

- **适合**：按方法保护的接口（下单、详情、支付回调）、突发流量兜底、下游变慢时的自动熔断、按商品 id / 用户 id 等热点参数限流。
- **不适合**：按 IP / 用户维度的分布式配额（本 SDK 统计维度是单实例内存）、需要改写业务协议或网关层路由的场景。
- 五种能力共用同一处埋点，差异只在规则类型；本地规则文件与 Dashboard 推送两种运行模式互斥，切换模式不需要改业务代码。

## 5 分钟快速开始

### 第 1 步：加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-sentinel</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

`aifei` 与 `fastjson2` 是 `provided` 依赖，由消费方应用自带（`fastjson2` 缺失时启动期直接报可读错误）；`sentinel-core`、`sentinel-parameter-flow-control`、`sentinel-datasource-extension` 随 SDK 传递，不需要另外声明。

### 第 2 步：装配插件与拦截器

```java
public class AppConfig implements AifeiConfig<In, Out> {

    public void config(Plugins plugins) {
        plugins.add(new SentinelPlugin(PropKit.use("app-config.txt")));
    }

    public void config(Routes routes) {
        routes.scan("cn.demo",
                // 限流拦截器放最前：被拦下的请求不再进入后续鉴权，省开销
                new SentinelInterceptor(reason -> Out.fail(OutCode.RATE_LIMIT)),
                new AuthInterceptor());
    }
}
```

`plugins.add(...)` 的插件会在端口开始接收请求之前完成规则装配，**不需要**在 `onStart()` / `onStop()` 里手工加载或释放；`e -> Out.fail(OutCode.RATE_LIMIT)` 是降级接线，被拦截时返回项目自己的失败对象，返回值走消费方 IoHandler 正常渲染，因此 **HTTP 状态码始终是 200**，限流语义由业务码承载。

### 第 3 步：写配置与规则

`app-config.txt`：

```properties
sentinel.rules.file = sentinel-rules.json
```

`sentinel-rules.json`（与工作目录同级，或放 classpath）：

```json
{
  "flowRules": [
    {"resource": "cn.demo.VipService#index", "grade": 1, "count": 100.0, "strategy": 0, "controlBehavior": 0}
  ]
}
```

启动后访问一次 `VipService#index` 即产生可观测结果：`count` 之内的请求返回业务结果，超出的请求返回 `OutCode.RATE_LIMIT`（业务码 10006）；把文件里的 `count` 改小，几秒内即可看到限流效果。

### 一次请求的完整链路

1. 请求打到 `cn.demo.VipService#index`。
2. `SentinelInterceptor` 记一次调用，资源名是 `cn.demo.VipService#index`。
3. 规则说该资源每秒 100 次，当前是第 101 个 → 判定超阈值。
4. 降级接线返回 `Out.fail(OutCode.RATE_LIMIT)`，业务方法不再执行。

## 常用用法

### 流量控制

限制资源每秒请求数或并发线程数，超出阈值的请求被直接拒绝。适合保护核心接口不被突发流量打垮。

```json
{
  "resource": "cn.demo.VipService#index",
  "grade": 1,           // 1 = 按 QPS（每秒请求数）；0 = 按并发线程数
  "count": 100.0,       // 阈值：每秒最多 100 个请求
  "strategy": 0,        // 0 = 直接限流；1 = 关联；2 = 链路
  "controlBehavior": 0  // 0 = 直接拒绝；1 = 排队等待；2 = 预热
}
```

按并发线程数（`grade: 0`）适合「每个请求独占一个线程且耗时较长」的接口。

### 熔断降级

平均响应时间、异常比例或异常数超过阈值时，暂停该资源的调用一段时间，之后放行试探请求观察是否恢复。适合防止下游变慢拖垮整个应用。

```json
{
  "resource": "cn.demo.VipService#index",
  "grade": 0,          // 0 = 平均响应时间（RT）；1 = 异常比例；2 = 异常数
  "count": 500.0,      // 阈值：500ms
  "timeWindow": 10     // 熔断时长（秒）
}
```

与限流的区别：限流防「流量太大」，熔断防「方法本身坏了还一直被打」。

### 热点参数限流

对资源的某个参数值单独限流，例如给频繁访问的某个 id 设置独立阈值。适合爆款商品、热点账户等场景。

```json
{
  "resource": "cn.demo.VipService#detail",
  "grade": 1,
  "count": 50.0,        // 热点参数阈值
  "paramIdx": 0,        // 以方法第 0 个形参作为统计维度
  "controlBehavior": 0
}
```

参数值由 SDK 自动读取，业务只要在形参上标注 `@Para(name = ...)`：

```java
@SentinelResource("cn.demo.VipService#detail")
public Out detail(@Para(name = "id", defaultValue = "0") int id) {
    return Out.ok("detail-" + id);
}
```

`paramIdx` 是**方法形参下标**（从 0 开始），与 `@Para` 名一一对应：
`paramIdx = 0` 统计第一个形参 `id` 的实参值。实参取不到时（形参没有 `@Para`、请求里缺该参数、或该参数类型不是 `String` / `int` / `long` / `double` / `boolean` / `BigDecimal`）该次调用不携带实参：**热点规则不生效但调用照常放行**，既不抛异常，也不会拿占位值（如 0）参与统计。

上面示例里的 `@Para(defaultValue = "0")` 只作用于方法调用本身（请求缺 `id` 时方法仍收到 0）：SDK 取实参时只按名读请求入参，**不套默认值**，所以请求缺 `id` 时即使标了 `defaultValue` 也不携带实参（热点规则不生效但放行）。

### 系统保护

不针对单个资源，而按整台机器的负载、平均响应时间、并发线程数和整体 QPS 兜底限流，作为其他规则之外的最后一道防线。

```json
{
  "highestSystemLoad": 4.0,   // 系统最高负载
  "avgRt": 100,               // 平均响应时间上限（ms）
  "maxThread": 200,           // 最大并发线程数
  "qps": 500                  // 整体 QPS 上限
}
```

### 黑白名单

按调用来源（origin）决定资源是否放行，只允许特定来源访问的接口用它。该规则依赖调用来源，需配合 `ContextUtil.enter(name, origin)` 使用。

```json
{
  "resource": "cn.demo.VipService#admin",
  "strategy": 0,         // 0 = 白名单（只有 limitApp 能进）；1 = 黑名单
  "limitApp": "default"  // 来源标识
}
```

### 声明资源名

资源名按以下优先级确定：

1. 方法标注 `cn.hg.aifei.sentinel.annotation.SentinelResource` 且 `value` 非空白 → 取 `value.trim()`，如 `demo.index`。
2. 未标注，或 `value` 为 `null` / 空串 / 纯空白 → 回退默认「全限定类名#方法名」，如 `cn.demo.VipService#index`。

```java
import cn.hg.aifei.sentinel.annotation.SentinelResource;

@Path("/vip")
public class VipService {
    @SentinelResource("demo.index")
    public Out index() { ... }
}
```

规则 JSON 里的 `resource` 必须与最终资源名一字不差，否则限流不会生效。SDK 不校验注解 `value` 的格式、不强制前缀，逻辑名由使用方自定（推荐小写点分 `<业务域>.<动作>`）。

### 按原因区分降级

降级策略拿到的是封禁原因 `SentinelBlockReason`，需要区分时按枚举分支：

```java
new SentinelInterceptor(reason -> reason == SentinelBlockReason.PARAM_FLOW
        ? Out.fail("HOT_PARAM_LIMIT")
        : Out.fail(OutCode.RATE_LIMIT))
```

| 原因 | 触发场景 |
|---|---|
| `FLOW` | 流量控制命中 |
| `DEGRADE` | 熔断降级命中 |
| `SYSTEM` | 系统保护命中 |
| `PARAM_FLOW` | 热点参数限流命中 |
| `AUTHORITY` | 黑白名单命中 |

## 深入使用

### 单机应用：运维直接改文件调阈值

**业务问题**：单台应用，「下单接口」在整点秒杀时阈值要临时放大，运维希望改完就生效、不用重启也不用额外搭控制台。

**配置**：只要不配 `sentinel.dashboard.server` 就是本地模式（默认），规则文件是唯一来源。

```properties
sentinel.rules.file = sentinel-rules.json
sentinel.rules.refreshMs = 3000
```

**业务代码**（与所有其他场景完全相同）：

```java
@Path("/order")
public class OrderService {

    @Path("place")
    @SentinelResource("order.place")
    public Out place(@Para(name = "skuId") long skuId) {
        return Out.ok().data("orderNo-" + skuId);   // 占位：真实项目此处走下单业务
    }
}
```

**这个场景的语义差异**：

- `sentinel-rules.json` 是**物理文件**时按 `refreshMs` 定时热读，改文件几秒内生效；规则文件是 **classpath 资源**时只在启动时加载一次，之后不再监控变化。
- 本地模式**不回写**规则文件：内存里的规则（例如代码里直接操作规则管理器）不会改动文件。
- 多个实例各自读各自机器的文件，阈值不同步；要统一管控请用下一个场景。

### 多实例：控制台统一下发，重启不丢

**业务问题**：线上 3 个实例，「下单接口」的阈值要由一个控制台统一改，并希望实例重启后规则还在。

**配置**：消费方先引入控制台传输依赖（SDK 不打包它），再配 Dashboard 地址与应用名。

```xml
<dependency>
    <groupId>com.alibaba.csp</groupId>
    <artifactId>sentinel-transport-simple-http</artifactId>
    <version>1.8.8</version>
</dependency>
```

```properties
sentinel.rules.file = sentinel-rules.json
sentinel.dashboard.server = 127.0.0.1:8858
sentinel.app.name = order-app
```

**业务代码**：与上一个场景一字不改（同一份 `OrderService`，同一行 `new SentinelInterceptor(...)`）。

**这个场景的语义差异**：

- 规则以**控制台推送**为准，启动时只把 `sentinel-rules.json` 当初始规则读一次，**不热读**文件——否则「推送 → 回写文件 → 热读 → 再回写」会形成回环。
- 任何来源的规则变更都会**合并回写** `sentinel-rules.json`（只覆盖变化的那类规则，其余 key 保留），所以文件是持久化镜像，重启即恢复；不希望实例写盘时设 `sentinel.rules.writable = false`。
- 各实例各自回写自己的本地文件，不需要共享盘；一致性由控制台推送保证。
- Dashboard 地址与应用名会写入 JVM 系统属性 `csp.sentinel.dashboard.server` / `project.name`，插件停止时还原为装配前的值。系统属性是进程级的，同一 JVM 只装配一个 `SentinelPlugin`。

### 热门商品：只给爆款 id 单独限流

**业务问题**：「商品详情」整体不限流，但单个 `id` 每秒超过 50 次就要限流，保护库存与详情服务。

**配置**：

```json
{
  "paramFlowRules": [
    {"resource": "product.detail", "grade": 1, "count": 50.0, "paramIdx": 0, "controlBehavior": 0}
  ]
}
```

**业务代码**（形参标注 `@Para(name = "id")` 即被自动读取，规则 `paramIdx = 0` 对应方法第一个形参）：

```java
@Path("/product")
public class ProductService {

    @Path("detail")
    @SentinelResource("product.detail")
    public Out detail(@Para(name = "id", defaultValue = "0") long id) {
        return Out.ok().data("product-" + id);   // 占位：真实项目此处查商品详情
    }
}
```

**这个场景的语义差异**：

- 统计维度是「资源 + 参数值」，同一个 `id` 单独计数；参数值取不到时该次调用不携带实参，热点规则对它不生效但调用照常放行。
- 参数值支持 `String` / `int` / `long` / `double` / `boolean` / `BigDecimal`（含包装类型），其它类型（如日期、自定义对象）不参与取值。

## 高级使用

### 按 URL 维度限流

默认资源名是方法维度；需要按 HTTP path 限流时，继承 `SentinelInterceptor` 覆盖 `resourceOf`（覆盖后 `@SentinelResource` 注解不生效，此时无需再标注）：

```java
public class PathResourceInterceptor extends SentinelInterceptor {

    public PathResourceInterceptor(SentinelBlockHandler handler) {
        super(handler);
    }

    @Override
    protected String resourceOf(Invocation inv) {
        return inv.getTargetPath();
    }
}
```

### 自定义埋点实参

默认实现已覆盖常规路径：被 `@Inject` 代理调用的服务从方法实参取；`routes.scan` 的 AOP 路径从请求入参按 `@Para(name = ...)` 取。只有取值规则超出上述范围（例如参数值需要二次换算）时才覆盖 `argsOf`：

```java
@Override
protected Object[] argsOf(Invocation inv) {
    Integer id = inv.getInput() == null ? null : inv.getInput().getInt("id");
    return id == null ? new Object[0] : new Object[]{id * 1000L};
}
```

返回空数组表示该次调用不携带实参（热点规则不生效、调用放行）。

### 降级时读调用上下文

降级策略只接收 `SentinelBlockReason`，不持有 aifei 类型。需要按方法名、入参等定制降级结果时，继承拦截器覆盖 `intercept`：

```java
public class MethodAwareInterceptor extends SentinelInterceptor {

    public MethodAwareInterceptor(SentinelBlockHandler handler) {
        super(handler);
    }

    @Override
    public void intercept(Invocation inv) throws Exception {
        try (Entry entry = SphU.entry(resourceOf(inv), EntryType.IN, 1, argsOf(inv))) {
            inv.invoke();
        } catch (BlockException e) {
            inv.setReturnValue(Out.fail("RATE_LIMIT_" + inv.getMethodName()));
        }
    }
}
```

该方式把 `SphU` / `Entry` / `BlockException` 带入消费方代码；常规场景仍推荐直接 `new SentinelInterceptor(reason -> Out.fail(OutCode.RATE_LIMIT))`。

## 注意事项与技术难点

- **没有总开关**：不存在 `sentinel.enable` 之类的键。要关闭流量治理，不注册 `new SentinelPlugin(...)` 即可（拦截器内没有任何规则时全部放行）；只注册插件而不注册拦截器则不会产生任何埋点。
- **启动期失败位置（fail-fast）**：缺少 `fastjson2`、`sentinel.rules.refreshMs` 非法（`<= 0` 或超出 `2147483647`）、配了 `sentinel.dashboard.server` 却没引 `sentinel-transport-simple-http`、Dashboard 模式缺 `sentinel.app.name`，都在插件启动时抛 `IllegalStateException`，消息含缺的键名、非法值或依赖坐标。启动失败前已做的装配会回滚（关热读/回写、还原系统属性），不会留下半装配状态。
- **系统属性生命周期**：Dashboard 模式下插件启动注入 `csp.sentinel.dashboard.server` 与 `project.name`，`stop()` 时还原为装配前的值（原本未设置的清除）；`stop()` 只关数据源与回写并还原属性，不清空 Sentinel 进程级静态规则。同一 JVM 请只装配一个 `SentinelPlugin`。
- **注入时机**：系统属性由插件在端口开始接收请求之前注入，早于任何业务埋点，不需要再手工找「最早的时机」。
- **热点参数不生效的典型原因**：形参缺 `@Para(name)`、请求里缺该参数（标了 `@Para(defaultValue = …)` 也不补，SDK 只按名读 `Input`）、形参是路径参数（`@Para(path = true)`）或类型不在支持范围、`paramIdx` 与形参下标错位、形参与规则 `resource` 不一致。此时热点规则不生效而调用照常放行，控制台的「拒绝 QPS」会一直是 0。
- **规则 JSON 非法时分两条路径，行为不同**：
  - classpath 资源与 Dashboard 模式的初始加载走 `load(...)`：内容为空、字面量 `null` 或语法错误抛 `IllegalArgumentException`（不当作「无规则」静默放行，启动失败并回滚）；规则文件或资源读不到、回写失败抛 `IllegalStateException`。
  - 本地模式的物理文件走热读（`watch`）：非法内容由 Sentinel 的数据源在首次加载与刷新时记日志（规则保持为空或上次的有效值），**`start()` 不会因此失败**；修正文件后下一次刷新自动恢复。
- **拦截器位置**：放 `routes.scan` 拦截器数组最前，被限流的请求不再浪费后续鉴权开销。
- **classpath 规则文件**不热读、不回写，只按启动时内容加载一次。
- **性能**：命中即拒绝的路径开销极小（纳秒级），远低于业务执行本身；资源名与 `@Para` 元数据按方法缓存，不重复反射。

## 参考

### 配置键总表

在 `app-config-{env}.txt` 中配置，键统一 `sentinel.` 前缀：

| 键 | 语义 | 默认 |
|---|---|---|
| `sentinel.rules.file` | 规则 JSON 文件路径（相对工作目录）或 classpath 资源名 | `sentinel-rules.json` |
| `sentinel.rules.refreshMs` | 规则文件热生效刷新间隔（毫秒），仅本地模式且规则文件为物理文件时生效；未配置、空白或非数字取默认值，`<= 0` 或超出 `2147483647` 启动期抛 `IllegalStateException`（消息含键名与原值） | `3000` |
| `sentinel.dashboard.server` | 控制台地址 `host:port`，有值即进入 Dashboard 模式 | 空（本地模式） |
| `sentinel.app.name` | 应用名，Dashboard 模式必填 | — |
| `sentinel.rules.writable` | 回写开关，仅值为 `false`（忽略大小写与首尾空白）时关闭回写 | 非 `false` 即开启 |

### 规则文件结构

单文件 + 分 key 的 JSON，五类规则各占一个 key：

```json
{
  "flowRules": [...],
  "degradeRules": [...],
  "systemRules": [...],
  "paramFlowRules": [...],
  "authorityRules": [...]
}
```

key 存在即覆盖该类规则（空数组即清空该类规则），key 缺省则保留该类规则现状，不影响其他类型规则。同一份 JSON 在两种模式下结构一致：本地模式它是规则来源，Dashboard 模式它是回写产生的持久化镜像。

### 降级原因对照

`SentinelBlockReason` 五值与触发场景见「常用用法 · 按原因区分降级」。自定义封禁异常（Sentinel 扩展点）没有对应原因，统一归入 `FLOW`。

### 常见问题

| 问题 | 解答 |
|---|---|
| 限流没生效？ | 先核对规则里的 `resource` 和最终资源名（注解 `value`，未标注时为「全限定类名#方法名」）是否一字不差 |
| 注解 `@SentinelResource` 没生效？ | 包名须为 `cn.hg.aifei.sentinel.annotation`（自研，非官方 Spring 注解）；`value` 必须非空非空白；子类覆盖了 `resourceOf` 时注解不生效 |
| 改了 JSON 规则没反应？ | 本地模式改物理文件几秒内热生效（`sentinel.rules.refreshMs`，默认 3s），文件里有语法错误时数据源只记日志、规则保持上次有效值，修正即恢复；Dashboard 模式以控制台为准，手改文件会被回写覆盖；classpath 资源只在启动时读一次 |
| 配了 Dashboard 启动报错？ | 三种可能：没引 `sentinel-transport-simple-http`、漏配 `sentinel.app.name`、缺 `fastjson2`；都是启动期直接报错 |
| 重启会丢规则吗？ | 本地模式不会（文件就是来源）；Dashboard 模式不会（SDK 合并回写 `sentinel-rules.json`） |
| 停用拦截器会不会丢统计？ | 插件只在装配期起作用，运行期拦截由 `SentinelInterceptor` 承担；不注册拦截器就不产生埋点 |
| 能不能按 URL 而不是方法名限流？ | 能，继承 `SentinelInterceptor` 覆盖 `resourceOf`，见「高级使用」 |
| 会不会有性能开销？ | 命中即拒绝的场景开销极小，远低于业务执行本身 |

### 文档与示例

- 公共面与行为契约：[设计文档](docs/design.md)
- 测试策略与用例清单：[测试文档](docs/testing.md)
- 最小接入示例（含两种模式的启动脚本与页面）：[aifei-sentinel-demo](../aifei-sentinel-demo/README.md)
- 本地验证命令：在模块目录执行 `mvn test`（单元 + 门禁）或 `mvn clean verify`（含打包与字节码检查），全部离线，不启动 HTTP、不连接控制台

## 极简设计

- **两件事**：注册 `SentinelInterceptor` + 实现 `SentinelBlockHandler` 降级策略；业务代码不出现任何 Sentinel 类型。
- **一处埋点、五种能力**：流控、熔断、热点参数、系统保护、黑白名单共用同一埋点，差异只在规则类型；不为每种能力新增拦截器或 API。
- **装配只由插件承担**：`SentinelPlugin` 只有 `start()` / `stop()`，规则装配、属性注入与释放全在插件生命周期内完成，不提供手工装配门面；启动失败自动回滚，停止还原系统属性。
- **降级原因自建枚举**：`SentinelBlockReason` 五值取代把 Sentinel 封禁异常类型暴露给业务。
- **运行模式互斥**：本地规则文件热读与 Dashboard 推送二选一，由是否配置控制台地址决定；切换不改业务代码。
- **热点参数默认可用**：形参标注 `@Para` 即自动取实参，不需要为热点参数维护自定义拦截器；取不到值时安全放行。
- **不引 Spring**：不以 Spring AOP 承载 `@SentinelResource`，改用 aifei 拦截器 + 零 Spring 依赖的自研注解声明资源名。
- **资源与规则明确**：资源默认「类#方法」，规则沿用 Sentinel 原生规则模型；Sentinel 内核为已登记的 `compile` 例外，控制台传输依赖不硬引用。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
