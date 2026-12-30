# aifei-sentinel 设计文档

## 1. 模块定位与目标

aifei 生态已有缓存（`aifei-cache`）、鉴权（`aifei-sa-token`）等社区组件，缺流量治理能力。`aifei-sentinel` 以「L1 接线」方式把阿里开源的 Sentinel 接入 aifei，提供五种能力：

- 流量控制（QPS / 并发线程数）
- 熔断降级（平均响应时间 / 异常比例 / 异常数）
- 热点参数限流
- 系统自适应保护
- 授权（黑白名单）

设计目标：

- `provided` 依赖仅 `aifei` 与 `fastjson2`，对 arch / undertow 零依赖。
- 业务代码零 Sentinel 类型，只注册拦截器、实现降级策略；降级原因用自建枚举表达。
- 五种能力共用同一处埋点，差异只在规则类型。
- 装配只有插件一个入口（`SentinelPlugin`），随 aifei 启动/停止生命周期自动完成装配与释放。

## 2. 总体架构

两个平级的独立 Maven 项目，各自自包含 `pom.xml`（无聚合父 pom）：

| 项目 | 定位 |
|---|---|
| `aifei-sentinel` | SDK 本体，坐标 `io.github.gollyhu:aifei-sentinel:1.0.0-SNAPSHOT` |
| `aifei-sentinel-demo` | 自写 HIO 的最小接入示例，演示两种运行模式 |

各项目在自身 `<properties>` 内统一版本（`aifei.version` / `sentinel.version` / `junit.version`），demo 通过坐标 `io.github.gollyhu:aifei-sentinel` 依赖 SDK。

### 2.1 SDK 内部分层

```
aifei-sentinel/src/main/java/cn/hg/aifei/sentinel/
├── aifei/       SentinelPlugin、SentinelInterceptor、SentinelRuleLoader、SentinelRuleWriter
├── spi/         SentinelBlockHandler、SentinelBlockReason            ← 零内核依赖、零 Sentinel 类型
└── annotation/  SentinelResource                                     ← 零内核依赖
```

- **根包为空**：全部类型按职责下沉到上述三个子包。
- `spi` 与 `annotation` 不依赖 aifei 内核，也不暴露 Sentinel 类型；`aifei` 是唯一可以使用 `cn.aifei.aop.*` / `cn.aifei.core.*` 的包。
- `aifei` 包内唯一生产调用链：`SentinelPlugin`（装配期）→ `SentinelRuleLoader` / `SentinelRuleWriter`；`SentinelInterceptor`（业务期）只做埋点与降级，不参与规则加载。
- `SentinelRuleLoader` 与 `SentinelRuleWriter` 是**包级私有**类型：生产调用方只有同包的 `SentinelPlugin`，同包测试可直接调用；不放进公共面，也不为跨包访问重新放开。

### 2.2 架构约束

由 `KernelBindingTest` 门禁强制（见 `docs/testing.md`）：

- `cn.aifei.aop.*` / `cn.aifei.core.*` 的 import 只允许出现在 `cn.hg.aifei.sentinel.aifei` 包。
- `cn.aifei.vip.*`、`io.undertow.*`、`java.sql.*` 零引用。
- `sentinel-transport-*` 零硬引用，只在运行时反射探测。
- 业务代码零 Sentinel 类型（`Entry` / `FlowRule` / `BlockException` 不出 SDK 公共面）。
- 根包零类型；顶层 public 类型精确为 5 个（`SentinelPlugin`、`SentinelInterceptor`、`SentinelBlockHandler`、`SentinelBlockReason`、`SentinelResource`）。
- 公共面签名锁定：`SentinelPlugin` 只暴露 `start()` / `stop()`，`SentinelInterceptor` 只暴露 `intercept(Invocation)`，`argsOf` / `resourceOf` 保持 `protected` 钩子，`SentinelBlockHandler` 保持单抽象方法的函数式接口。
- 项目代码、依赖与 API 兼容 Java 8。

### 2.3 依赖设计

| 依赖 | scope | 说明 |
|---|---|---|
| `cn.aifei:aifei` | `provided` | 内核，消费方自带 |
| `com.alibaba.fastjson2:fastjson2` | `provided` | 规则 JSON 读写直接引用（`SentinelRuleLoader` / `SentinelRuleWriter`），消费方自带；缺失时启动期抛可读异常 |
| `com.alibaba.csp:sentinel-core` | `compile` | Sentinel 核心：埋点、规则管理器、降级 |
| `com.alibaba.csp:sentinel-parameter-flow-control` | `compile` | 热点参数限流（独立于 core 的扩展模块） |
| `com.alibaba.csp:sentinel-datasource-extension` | `compile` | `FileRefreshableDataSource`，规则文件热读 |
| `com.alibaba.csp:sentinel-transport-simple-http` | `provided` + `optional` | 仅 Dashboard 模式需要，由消费方提供；SDK 零 import |
| `junit:junit` | `test` | 单元测试 |

**`compile` 例外声明**（根 `AGENTS.md` 要求第三方依赖一律 `optional` / `provided`，以下三项为该规则的已登记例外）：

| 依赖 | 例外范围 | 理由 |
|---|---|---|
| `sentinel-core` | 整个构件随 SDK 传递 | 埋点、五类规则管理器与封禁判定是 SDK 无法脱离的实现内核；标 `optional` 只会迫使每个消费方重复声明同一坐标与版本 |
| `sentinel-parameter-flow-control` | 整个构件随 SDK 传递 | 热点参数的规则类型与判定扩展在独立构件内，`ParamFlowRule` 出现在 SDK 的规则加载与拦截器路径上，缺它热点规则无法编译生效 |
| `sentinel-datasource-extension` | 整个构件随 SDK 传递 | 规则文件热读依赖其 `FileRefreshableDataSource`，属本地模式（默认模式）的实现内核 |

**`fastjson2` 探测**：`SentinelRuleLoader.ensureFastjson()` 是唯一探测点，在 `SentinelPlugin.start()` 最开始调用（`load` / `watch` 入口同样自检，防止绕过插件直接调用加载器）。`Class.forName("com.alibaba.fastjson2.JSON", false, loader)` 失败时抛 `IllegalStateException`，消息给出依赖坐标，避免消费方只看到 `NoClassDefFoundError`。第二参 `false` 表示只加载不初始化。

**`sentinel-transport-simple-http` 用 `provided + optional` 的双重含义**：`provided` 对齐 aifei 惯例（不打包进 SDK、由消费方提供），`optional` 阻断传递，避免消费方被动引入。

### 2.4 demo HIO

`aifei-sentinel-demo` 不依赖 `aifei-vip-arch`：其 HIO 逐字同步自官方仓库 `jfinal/aifei-eco` 的 `aifei-demo/src/main/java/cn/aifei/demo/common`（包名本地化为 `cn.aifei.eco.arch`，版权块保留），配一个 `@Path("/sentinel/demo")` 演示 Service，用于跑通并验证拦截器与两种运行模式。

依赖为 `aifei`（内核）+ `aifei-enjoy` + `aifei-json`（JSON 序列化，随带 `fastjson2`）+ `aifei-undertow` + `aifei-log` + `aifei-db` + `undertow-core` + SDK 本体 + `log4j-core`；Dashboard 模式另需 `sentinel-transport-simple-http`。

## 3. 核心组件

### 3.1 SPI：降级策略与封禁原因

解耦「SDK 不知道消费方 `Out` 类型」与「不把 Sentinel 类型带进公共面」两个矛盾：

```java
package cn.hg.aifei.sentinel.spi;

/** 被限流/熔断/系统保护等命中时的降级策略：返回值即 action 的返回值（消费方返回自己的 Out.fail 或抛异常） */
@FunctionalInterface
public interface SentinelBlockHandler {
    Object handle(SentinelBlockReason reason);
}
```

```java
package cn.hg.aifei.sentinel.spi;

/** 封禁原因：由 Sentinel 的封禁异常类别映射而来，公共面不出现任何 Sentinel 类型 */
public enum SentinelBlockReason {
    FLOW,        // 流量控制
    DEGRADE,     // 熔断降级
    SYSTEM,      // 系统自适应保护
    PARAM_FLOW,  // 热点参数限流
    AUTHORITY    // 黑白名单
}
```

`spi` 层不依赖 aifei 内核，也不暴露 Sentinel 类型；消费方只按枚举分支定制降级结果。

### 3.2 接入层：`SentinelInterceptor`

```java
public class SentinelInterceptor implements Interceptor {

    public SentinelInterceptor(SentinelBlockHandler blockHandler);

    @Override
    public void intercept(Invocation inv) throws Exception {
        Object[] args = argsOf(inv);
        try (Entry entry = SphU.entry(resourceOf(inv), EntryType.IN, 1, args != null ? args : EMPTY_ARGS)) {
            inv.invoke();
        } catch (BlockException e) {
            inv.setReturnValue(blockHandler.handle(reasonOf(e)));
        }
    }

    protected Object[] argsOf(Invocation inv);     // 默认实现见 4.4

    protected String resourceOf(Invocation inv);   // 默认实现见 4.1

    static SentinelBlockReason reasonOf(BlockException e);  // 包级，同包测试可直接断言
}
```

要点：

- 埋点只写一次，流控 / 熔断 / 热点参数 / 系统保护 / 黑白名单共用同一 `SphU.entry`，差异只在规则类型。`Entry` 由 try-with-resources 管理，退出时调用 `close()`（等价于 `exit()`），确保 entry/exit 成对。
- 命中封禁时把 `BlockException` 映射为 `SentinelBlockReason` 交给降级策略，返回值经 `inv.setReturnValue` 走消费方渲染路径（`reasonOf` 映射表见 4.3）。
- 资源名解析结果与方法形参的 `@Para` 元数据各自按 `Method` 缓存（`ClassValue<ConcurrentHashMap<Method, ...>>`）：注解与形参签名运行期不变，故缓存永不过期；`ClassValue` 随类卸载自动回收，不阻塞 `ClassLoader`。属模块内部私有内存缓存，不引入 `aifei-cache`。

### 3.3 规则加载：`SentinelRuleLoader`

```java
final class SentinelRuleLoader {   // 包级私有

    static void ensureFastjson();                        // fastjson2 探测（装配期）
    static void ensureFastjson(ClassLoader classLoader); // 指定类加载器探测（供测试模拟缺失）
    static void load(Path file);                         // 物理文件一次性加载
    static void load(ClassLoader cl, String resource);   // classpath 资源一次性加载
    static void load(String json);                       // 解析 JSON 并加载五类规则
    static List<FileRefreshableDataSource<?>> watch(Path file, int refreshMs);  // 文件热生效
    static void closeQuietly(List<? extends FileRefreshableDataSource<?>> sources);
}
```

- 规则 JSON 按 key 分发到 `FlowRuleManager` / `DegradeRuleManager` / `SystemRuleManager` / `ParamFlowRuleManager` / `AuthorityRuleManager`；key 存在即覆盖该类规则（空数组即清空），key 缺省则保留该类规则现状。
- `load(String)` 对非法输入统一抛 `IllegalArgumentException`：`null` / 空白、字面量 `null`（解析结果为空）、JSON 语法错误三种情形不会当作「无规则」静默放行；语法错误保留底层解析异常为 `cause`。
- `watch` 对五类规则各建一个 `FileRefreshableDataSource` 并 `register2Property`，返回的数据源须由插件在停止或回滚时 `close`。
- `load(...)` 与 `watch(...)` 的异常语义不同，这是有意的分界：`load` 是 fail-fast（非法 JSON 抛 `IllegalArgumentException`）；`watch` 的首次加载与定时刷新由 `FileRefreshableDataSource` / `AutoRefreshDataSource` 内部 `catch (Throwable)` 只记日志，**非法 JSON 不会让 `watch` 或 `start()` 抛错**，规则保持为空或上次有效值，文件修正后下次刷新自动恢复。
- `watch` 内的 `catch (FileNotFoundException)` 仅为满足 `FileRefreshableDataSource` 构造器的受检声明：文件不存在时首次加载在 Sentinel 内部被吞掉（只记日志），该分支实际几乎不触发。
- 数据源用**五参构造**显式指定刷新间隔（`converter, refreshMs, bufSize, charset`），避免三参构造的 `int` 被误当作 `bufSize`。
- `ensureFastjson` 是 fastjson2 缺失的唯一可读错误来源；`load` / `watch` 入口各自自检，避免绕过插件直接调用加载器时退化为 `NoClassDefFoundError`。

### 3.4 回写：`SentinelRuleWriter`

```java
final class SentinelRuleWriter implements Closeable {   // 包级私有

    /** 用可回写的 property 替换五类规则的 property，返回写入器供插件停止时关闭 */
    static SentinelRuleWriter register(Path file) {
        SentinelRuleWriter writer = new SentinelRuleWriter(file);
        FlowRuleManager.register2Property(writer.property("flowRules"));
        DegradeRuleManager.register2Property(writer.property("degradeRules"));
        SystemRuleManager.register2Property(writer.property("systemRules"));
        ParamFlowRuleManager.register2Property(writer.property("paramFlowRules"));
        AuthorityRuleManager.register2Property(writer.property("authorityRules"));
        return writer;
    }
}
```

- 自定义 `DynamicSentinelProperty` 的 `updateValue` 先走默认通知（更新内存），再合并写回文件：**任何来源**的变更（Dashboard 推送 / 规则加载）都经由该 property，故无需 hook transport 的 command handler。
- **合并写入**：规则文件是「单文件 + 分 key」结构，须先读现有 JSON 对象 → 逐 key 覆盖 → 其余 key 保留 → 原子落盘（临时文件 + `ATOMIC_MOVE`，不支持时退化为 `REPLACE_EXISTING`）。直接用 `FileWritableDataSource` 会把单类规则整值覆盖成裸数组，破坏结构、与读侧不兼容。
- 关闭后（`close()`）不再写盘：插件回滚或停止时调用，避免规则继续落到已被释放的资源上。
- 仅依赖 `sentinel-core`，与 transport 无关——transport 只负责「Dashboard 能否推送进来」。

### 3.5 装配入口：`SentinelPlugin`

```java
public class SentinelPlugin implements Plugin {

    public SentinelPlugin(Prop prop);   // prop 为 null 抛 IllegalArgumentException("prop 不能为 null")
    public void start();
    public void stop();
}
```

- **构造期不装配**：只持有配置源引用（对齐 `HttpPlugin` / `SaTokenPlugin`）。
- **`start()` 幂等**：已启动直接返回；**`stop()` 幂等**，未启动不做任何事；`stop()` 后再 `start()` 重新装配。
- **装配顺序**（`Aifei.start` 依次调用 `config(Settings)` → `config(Plugins)` 并立即 `startPlugins()` → `config(Routes)` → `onStart()` → `dispatcher.init` → `server.start()`，故 `Plugin.start()` 一定早于端口接收请求，也早于任何业务埋点）：

  1. `SentinelRuleLoader.ensureFastjson()`。
  2. 读 `sentinel.rules.file`（缺省 `sentinel-rules.json`，trim）与 `sentinel.rules.refreshMs`（缺省 3000，空白 / 非数字取默认；解析为 long 后须在 1..`2147483647`，否则抛 `IllegalStateException`，消息含键名与原值）。
  3. `sentinel.dashboard.server` trim 后为空 → **本地模式**：物理文件存在 → `watch(path, refreshMs)`；否则把规则文件当 classpath 资源一次性加载（资源缺失抛 `IllegalStateException`）。
  4. 非空 → **Dashboard 模式**：反射探测 transport（缺失即抛 `IllegalStateException`）→ 校验 `sentinel.app.name` 非空（缺失即抛 `IllegalStateException`）→ 保存两个系统属性原值后注入 → `sentinel.rules.writable` 非 `false` 时 `SentinelRuleWriter.register(path)` → 加载初始规则（物理文件优先，其次 classpath 资源，都没有则跳过）。
- **失败回滚**：`start()` 内任何 `RuntimeException` / `Error` 都先释放已建立的热读数据源、已注册的回写，并还原已注入的系统属性，再原样重抛（不吞异常、不改异常类型）；`started` 保持 `false`，不留半装配。
- **`stop()`**：关闭热读数据源与回写、还原系统属性（原值为 `null` 则 `clearProperty`，否则设回原值）、清空持有列表、`started = false`。系统属性只在 Dashboard 模式注入过时还原，重复停止不会再次改写。**`stop()` 不清空 Sentinel 进程级静态规则**（规则管理器中的规则保留到下次装配或外部覆盖）：Sentinel 没有「清空某类规则的注销 API」，关数据源只停掉热读、关回写只停掉写盘。

## 4. 接口契约

### 4.1 资源名（埋点维度）

优先级：① 方法标注 `cn.hg.aifei.sentinel.annotation.SentinelResource` 且 `value` 非空白 → 取 `value.trim()`（如 `demo.index`）；② 未标注或 `value` 为 `null` / 空串 / 纯空白 → 回退默认「全限定类名#方法名」，如 `cn.demo.VipService#index`。

规则 JSON 中的 `resource` 必须与最终资源名严格对齐，否则限流不生效。SDK 不校验注解 `value` 格式、不强制前缀，逻辑名由使用方自定（约定小写点分 `<业务域>.<动作>`）。注解只在默认 `resourceOf` 实现中读取：子类覆盖 `resourceOf` 时注解不再生效；需按 HTTP path 维度限流时也走覆盖方式。子类覆盖 `resourceOf` 时不读资源名缓存。

### 4.2 规则 JSON

```json
{
  "flowRules": [
    {"resource": "cn.demo.VipService#index", "grade": 1, "count": 100.0, "strategy": 0, "controlBehavior": 0}
  ],
  "degradeRules": [
    {"resource": "cn.demo.VipService#index", "grade": 0, "count": 500.0, "timeWindow": 10}
  ],
  "systemRules": [
    {"highestSystemLoad": 4.0, "avgRt": 100, "maxThread": 200, "qps": 500}
  ],
  "paramFlowRules": [
    {"resource": "cn.demo.VipService#detail", "grade": 1, "count": 50.0, "paramIdx": 0, "controlBehavior": 0}
  ],
  "authorityRules": [
    {"resource": "cn.demo.VipService#admin", "strategy": 0, "limitApp": "default"}
  ]
}
```

两种模式下该 JSON 结构完全一致：本地模式它是**规则来源**，Dashboard 模式它是**持久化镜像**（由回写产生）。切换模式不需要修改业务代码。

### 4.3 降级策略与封禁原因

被限流 / 熔断 / 系统保护 / 热点参数 / 黑白名单命中时调用 `SentinelBlockHandler.handle(SentinelBlockReason)`，返回值经 `inv.setReturnValue` 走消费方 IoHandler 正常渲染（**HTTP 恒 200**，业务码承载语义）。消费方典型接线：

```java
new SentinelInterceptor(reason -> Out.fail(OutCode.RATE_LIMIT))
```

`SentinelInterceptor.reasonOf(BlockException)` 的映射（包级方法，同包测试可直接断言）：

| 封禁异常 | 原因 | 说明 |
|---|---|---|
| `ParamFlowException` | `PARAM_FLOW` | 热点参数限流（直接继承 `BlockException`，不是 `FlowException` 子类，须先判） |
| `FlowException` | `FLOW` | 流量控制 |
| `DegradeException` | `DEGRADE` | 熔断降级 |
| `SystemBlockException` | `SYSTEM` | 系统自适应保护 |
| `AuthorityException` | `AUTHORITY` | 黑白名单 |
| 其它 `BlockException` 子类 | `FLOW` | 自定义封禁异常（Sentinel 扩展点）无对应原因，兜底归入流量控制，保证降级策略始终拿到确定入参而不必判空 |

规则类型与原因的对应关系与 Sentinel 规则模型一一对应，不为每种能力另设入参类型。

### 4.4 埋点实参（热点参数）

- `SphU.entry` 统一以 `EntryType.IN`、批量数 1、实参 `argsOf(inv)` 埋点；`argsOf` 返回 `null` 时以空数组兜底。
- `ParamFlowRule.paramIdx` 指向 `argsOf` 返回数组的下标，即**方法形参下标**（从 0 开始）。
- `argsOf` 默认实现（消费方零覆盖）：
  1. `inv.getArgs()` 非 `null` 且长度 > 0 时直接返回（Proxy 路径实参构造期已就位，行为不变）。
  2. 否则取 `inv.getInput()`；为 `null` 返回空数组。
  3. 取 `inv.getMethod()` 的形参元数据（按声明类 / 方法用 `ClassValue` 缓存，内容为每个形参的**有效 `@Para` 名**与**声明类型**；有效指 `name()` 非空白且不等于 `Para.UNSET`）。
  4. 逐个形参按声明类型从 `Input` 按名取值：`String`→`getStr`，`int`/`Integer`→`getInt`，`long`/`Long`→`getLong`，`double`/`Double`→`getDouble`，`boolean`/`Boolean`→`getBoolean`，`BigDecimal`→`getBigDecimal`；其它类型不取值。
  5. **所有形参都取到非 `null` 值**才返回该数组；否则返回空数组。
- **边界（行为可预测）**：任一形参无有效 `@Para`、`Input` 中缺值、或该参数类型不在支持范围时，该次调用不携带实参。空实参下 Sentinel 的 `ParamFlowChecker` 因下标越界直接放行：热点规则不生效、不抛异常、不触发空 key 风险、也不以占位值参与统计。需要不同取值规则（例如换算、组合键）时子类覆盖 `argsOf`。
- **两种看起来「有值」但 SDK 取不到实参的情形**：`@Para(path = true)` 的路径形参（官方 HIO 的 `In` 只在按序号取值时返回路径参数，按名取值读的是 query / form 数据）与带 `@Para(defaultValue = …)` 而在请求里缺该参数的形参（默认值由内核的 `Argument` 在拦截器链跑完后补上，而 `argsOf` 只按名读 `Input`，`Input` 不套 `@Para` 默认值）都不从 `Input` 取到值 → 不携带实参（热点规则不生效但放行）。
- AOP 路径（`routes.scan`）实参在拦截器链执行完毕后才解析，拦截器内 `inv.getArgs()` 为 `null`，由上述第 3 步起从 `Input` 取值；消费方不需要为此再写自定义拦截器。

### 4.5 系统属性

Dashboard 模式把配置写进 Sentinel 原生读取的 JVM 系统属性：`csp.sentinel.dashboard.server`（Dashboard 地址）与 `project.name`（应用名）。

- **写入**：`SentinelPlugin.start()` 在 transport 初始化（首次埋点）之前注入。
- **还原**：`stop()` 或启动失败回滚时，若注入前该属性存在则设回原值，不存在则 `clearProperty`。
- 系统属性是进程级的：同一 JVM 只应装配一个 `SentinelPlugin`，否则后装配者会覆盖前者（原值快照也只记录到第一个装配前的状态）。

## 5. 运行模式（两种，互斥）

由「是否配置 `sentinel.dashboard.server`」自动切换：

| | 本地模式 | Dashboard 模式 |
|---|---|---|
| 触发条件 | 未配 `sentinel.dashboard.server` | 配了 `sentinel.dashboard.server` |
| 文件 → 内存 | 有：`watch()` 定时热读（仅物理文件） | 无：启动只 `load()` 一次 |
| 内存 → 文件 | 无：不回写 | 有：自定义 property 回写（`sentinel.rules.writable` 可关） |
| 规则来源（运行时） | 规则文件 | Dashboard 推送 |
| 规则文件角色 | source of truth | 持久化镜像 |
| 适用 | 单机 / 独立实例 | 单机或集群（多实例各自连同一 Dashboard） |
| 需要 transport | 不需要 | 需要（消费方引入） |

**互斥的必要性**：Dashboard 模式若同时开热读与回写会形成回路——推送 → 内存变 → 回写文件 → 文件变 → 热读触发加载 → 内存变 → 再回写……故两种方向必须择一。

### 5.1 本地模式（默认）

```
sentinel-rules.json ──watch(FileRefreshableDataSource, refreshMs)──> 内存规则 ──> 流控生效
```

改文件即生效，规则文件是唯一来源，零新增依赖。规则文件仅在为**物理文件**时启用热读；位于 classpath 资源中时按一次性加载，不做变更监控。

### 5.2 Dashboard 模式

```
启动时：sentinel-rules.json ──load() 一次──> 内存规则（初始）
                                   ↑
Dashboard ──推送──> 内存规则 ──> 流控生效
                        │
                        └──自定义 SentinelProperty──> 合并写回 ──> sentinel-rules.json（持久化镜像）
```

多实例形态：

```
            [Sentinel Dashboard]
             │ 推送规则（统一）
   ┌─────────┼─────────┐
   ▼         ▼         ▼
实例 A     实例 B     实例 C      各自回写自己的本地 sentinel-rules.json
（无需共享盘，靠 Dashboard 推送保证一致）
```

### 5.3 transport 依赖策略

| 项 | 约定 |
|---|---|
| scope | `provided` + `optional`（对齐 aifei 惯例 + 阻断传递） |
| 引入方 | 消费方应用（需要 Dashboard 时） |
| SDK 代码 | **零 import** transport 类，仅反射探测标记类 `TransportConfig` |
| 装配错误 | 配了 Dashboard 但探测不到 transport → 抛 `IllegalStateException`（fail-fast） |

模式切换的判断依据是「**是否配置了 Dashboard 地址**」，不是「transport 在不在 classpath」。

## 6. 配置项与注入时序

`app-config-{env}.txt`（消费方项目），键统一 `sentinel.` 前缀，共 5 键：

| 键 | 语义 | 默认 |
|---|---|---|
| `sentinel.rules.file` | 规则 JSON 文件路径（相对工作目录）或 classpath 资源名 | `sentinel-rules.json` |
| `sentinel.rules.refreshMs` | 规则文件热生效刷新间隔（毫秒），仅**本地模式**且规则文件为物理文件时生效；空白 / 非数字取默认，`<= 0` 或超出 `2147483647` 启动期抛 `IllegalStateException` | `3000` |
| `sentinel.dashboard.server` | Dashboard 地址 `host:port`；**有值即进入 Dashboard 模式** | 空（本地模式） |
| `sentinel.app.name` | 应用名（Dashboard 机器列表显示用）；**Dashboard 模式必填，缺失即报错** | — |
| `sentinel.rules.writable` | 回写开关，仅值为 `false`（忽略大小写、trim）时关闭回写 | 非 `false` 即开启 |

**没有总开关**：关闭流量治理 = 不注册 `SentinelPlugin`（需要拦截器时可仅注册拦截器，无规则即全部放行）。

**非法值的落点不同**：`sentinel.rules.refreshMs` 非法在启动期抛 `IllegalStateException`（消息含键名与原值）；规则 JSON 非法只在 `load(...)` 路径（classpath 资源与 Dashboard 初始加载）抛 `IllegalArgumentException` 并使启动回滚，本地模式物理文件走热读时由 Sentinel 数据源记日志、规则保持为空或上次有效值（见 3.3）。

**注入时序（实现约束）**：Sentinel 原生通过 JVM 参数读取 Dashboard 地址（`csp.sentinel.dashboard.server` / `project.name`）。本 SDK 改从 `app-config.txt` 读取后用 `System.setProperty` 注入，**该注入必须早于 transport 初始化**（transport 在首次埋点时初始化）。这一时序由插件生命周期保证：`Aifei.start` 在 `config(Plugins)` 之后立即 `startPlugins()`，早于 `config(Routes)`、`dispatcher.init` 与 `server.start()`，因此消费方只要在 `config(Plugins)` 里注册插件即可，不需要找「最早的调用时机」。

Dashboard 模式下的启动顺序为：探测 transport → 校验并注入属性 → 注册回写（替换 property 会清空内存）→ 一次性加载初始规则（恢复内存并持久化）。

## 7. 风险与规避

| 风险 | 规避 |
|---|---|
| `entry` / `exit` 不配对 → 计数器泄漏 | 拦截器 `finally` 强制 `exit` + 测试断言 |
| 规则 `resource` 与埋点资源名错位 → 限流失效 | 资源名按「注解逻辑名优先、未标注回退默认名」生成，规则 JSON 与注解两处同源维护 |
| Sentinel 类型渗透业务代码 | 公共面收敛为 5 个类型 + `KernelBindingTest` 精确集合与签名门禁 |
| 回环震荡：同时开热读与回写互相触发 | 两种模式互斥，Dashboard 模式不注册热读数据源 |
| 注入时序晚于 transport 初始化 → 连不上 Dashboard | 注入由 `Plugin.start()` 完成，早于端口接收请求 |
| 配了 Dashboard 却未引 transport，或缺 `sentinel.app.name` | SDK 零硬引用 + 运行时反射探测；两种装配错误均 fail-fast，杜绝「看似连上、实则未连」 |
| 消费方缺 `fastjson2` → `NoClassDefFoundError` | `SentinelRuleLoader.ensureFastjson()` 在插件启动（及 `load` / `watch` 入口）探测，缺失抛带依赖坐标的 `IllegalStateException` |
| `sentinel.rules.refreshMs` 配 `0` / 负数 / 超出 int 范围 | 启动期校验区间 `1..2147483647`，非法抛含键名与原值的 `IllegalStateException`：避免 Sentinel 数据源只报其内部消息（不含键名），也避免超出 int 的 long 被强转截断成负数 |
| 启动失败留下半装配（数据源/回写/系统属性） | `start()` 捕获 `RuntimeException` / `Error` 后释放已建资源并还原系统属性，再原样重抛 |
| 系统属性被永久改写污染同一 JVM | `stop()` 还原原值（原本未设置则 `clearProperty`），重复停止不再改写 |
| 官方 Dashboard 默认只推内存、不落盘 | 由 SDK 侧回写机制补上持久化，不依赖改 Dashboard 源码 |
| 回写并发与半截文件 | 写操作串行化（锁）+ 临时文件原子落盘；关闭后不再写盘 |
| 规则文件是 classpath 资源 | 不启热读、不回写，按一次性加载 |
| 注解 `value` 与规则 `resource` 不一致 → 限流静默失效 | 逻辑名在注解与规则 JSON 两处同源维护；空白值回退默认名；子类覆盖 `resourceOf` 时注解不生效须自行保证对齐 |
| 缓存强引用 `Method` 阻塞类卸载 | 资源名与 `@Para` 元数据缓存均用 `ClassValue` 承载，随 `Class` 卸载自动回收 |
| 热点参数未透传实参 → 规则静默失效、拒绝 QPS 恒 0 | 默认 `argsOf` 在 AOP 路径按 `@Para` 从 `Input` 取值；取不到全部值时返回空实参，Sentinel 直接放行（安全边界，不抛异常、不用占位值） |
| `catch (BlockException)` 也会捕获后续拦截器或业务代码自行抛出的 `BlockException` → 被当作封禁走降级 | 属既有行为，按接收降级；业务代码零 Sentinel 类型时该情形概率极低，需要严格区分时子类覆盖 `intercept` |
| `SentinelRuleLoader.watch` 的 `catch (FileNotFoundException)` 几乎不触发 | `FileRefreshableDataSource` 构造器虽声明该受检异常，首次加载与定时刷新都由 Sentinel 内部 `catch (Throwable)` 只记日志；保留 catch 仅为满足编译，异常语义以 3.3 为准 |

## 极简设计取舍

- 公共面收敛为 5 个类型：装配入口 `SentinelPlugin` + 拦截器 `SentinelInterceptor` + 降级 SPI `SentinelBlockHandler` 与自建原因枚举 `SentinelBlockReason` + 资源注解 `SentinelResource`；业务只注册拦截器并实现降级策略，不接触 Sentinel API。
- 装配只有插件一个入口（`start` / `stop`），不提供「手工装配门面」；启停、失败回滚与系统属性还原全在插件生命周期内完成，消费方不写 `onStart` / `onStop`。
- 五种治理能力复用同一埋点与 `entry` / `entry.exit` 成对封装（`exit` 在 `finally`），不按能力拆分拦截器或规则适配层；降级原因用枚举而非把封禁异常类型带进公共签名。
- `SentinelRuleLoader` / `SentinelRuleWriter` 与唯一生产调用方 `SentinelPlugin` 同包并保持包级私有，不为跨包访问扩大公共面，也不新建 `internal` 层次。
- 热点参数默认自动读 `@Para` 实参，消费方零覆盖；取不到值统一返回空实参（安全放行）而不是抛异常或填占位值，边界写进契约。
- 运行模式二选一、互斥判定集中；`sentinel-transport-*` 只在运行时反射探测，不做硬依赖、不提供混合模式；`fastjson2` 保持 `provided` 并以启动期探测把缺依赖变成可读错误。
- 不引入 Spring 生态；资源名、规则加载 / 回写、封禁原因与降级语义各保持唯一定义点，不把 Sentinel 内部类型带进公共签名。
- 依赖范围明确：Sentinel 三内核为已登记的 `compile` 例外（见 2.3），传输依赖为 `provided + optional`，`fastjson2` 为 `provided`；不改写 SDK 外的框架能力。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
