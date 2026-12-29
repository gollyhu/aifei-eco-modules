# aifei-trace 设计文档

本文是 `aifei-trace` 的**设计事实来源（契约）**：公共 API 逐字签名、包结构与门禁、行为契约、异常语义与验收标准以本文为准。面向使用者的用法见 `README.md`；面向开发代理的约束见模块 `AGENTS.md`；测试策略与用例清单见 `docs/testing.md`。

> **坐标**：`io.github.gollyhu:aifei-trace:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.trace`；**Java 8**（语法与 API 双约束，主 JAR class major = 52）；**零第三方**（pom 仅 `cn.aifei:aifei` provided + junit test）。
>
>

---

## 1. 模块定位与边界

### 1.1 定位

aifei 生态缺少**请求链路贯穿能力**：一次请求跨 Handler → Service → 线程池 → 日志输出，日志里看不到同一条链路。本模块补齐三件事，一件一个落点：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | **链路上下文**：当前线程持有 traceId，随取随用 | `TraceKit`（全静态门面，ThreadLocal 唯一持有点） |
| 2 | **日志贯通**：任意 LogFactory 产出的日志自动携带 `[traceId] ` 前缀 | `TraceLog`（Log 装饰器，包级）+ `TraceLogFactory`（LogFactory 装饰器） |
| 3 | **Web 入口**：请求进入绑定、请求结束清理，杜绝线程池串号 | `web.TraceHandler`（extends `cn.aifei.core.Handler`，finally 保证 clear） |

与生态的关系：`aifei-mq`（消息头）/ `aifei-websocket`（帧头）/ `aifei-job`（事件字段）的**跨模块传播在 v1.0.0 范围之外**；未来由各消费模块自行读取 `TraceKit.getTraceId()` 写入其协议字段，本模块**零生态模块依赖**。

### 1.3 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | **根包公共 API 精确 2 个类型**：`TraceKit` / `TraceLogFactory`（另有包级可见的 `TraceLog`，非公共面）；**`web` 包精确 1 个**：`TraceHandler`。**不得增删、不得改名**；变更须先改本文 §5 并过设计决策 |
| 2 | 公共面出现 `cn.aifei.log.Log` / `LogFactory`（TraceLogFactory 签名，以及包级 TraceLog 实现 `Log`）与 `cn.aifei.core.Handler` / `Input` / `Output`（web 包签名）属**框架类型例外**；除这两组外，公共面**零第三方类型** |
| 3 | **零第三方依赖**：pom 只有 `cn.aifei:aifei`（`provided`）+ `junit`（`test`）；**不声明 `cn.aifei:aifei-log`**（其 `Log` / `LogFactory` 接口定义在框架内核 `cn.aifei:aifei`，随 `aifei` 提供，已核实本地仓库 1.1.2 内含 `cn/aifei/log/{Log,LogFactory,LogKit}.class`） |
| 4 | **无 internal 包**：全模块 4 个源文件（3 个公共类型 + 1 个包级 `TraceLog`）即全部实现，是对 aifei-http 范式（根包公共 + internal 实现）的**有意偏离** |
| 5 | 每类规则只有一个定义点（§6.3），实现类不得复制 |
| 6 | Java 8 语法与 API 双约束；主 JAR class major = 52 |

> 第 1、2、3、6 条由架构门禁 `ArchitectureBoundaryTest`（§10）强制，**不得放宽或绕过**。

### 1.4 v1 不做清单（能力边界）

**不做跨线程自动传播**（刻意不用 `InheritableThreadLocal`，防线程池串号——官方既定语义）；**不做 Span / spanId**（只有一条链路标识 traceId）；**不做可替换生成器**（生成格式与算法由 `TraceKit` 内部唯一实现决定）；**不做 TraceException**（官方 1.1.1 无此类型，本模块也无业务失败场景）；**不做 MDC 注入**（aifei-log 无 MDC 上下文能力，已核实；`[traceId] ` 前缀是唯一日志贯通形态）；**不做跨模块传播**（MQ 消息头 / WS 帧头 / Job 事件字段）；**不做 Plugin / 配置键 / SPI**；**不做采样率、上报、存储**（本模块只负责「标识与贯通」，不做任何遥测后端对接）；**不做异步日志通道**（TraceLog 同步在调用线程拼前缀）。

---

## 3. 术语表

| 术语 | 含义 | 归属 |
| --- | --- | --- |
| **TraceId** | 一次完整请求链路的唯一标识；32 位小写十六进制；同链路所有环节恒等 | `TraceKit`（生成与持有） |
| **链路上下文** | 当前线程绑定的 traceId（单个 ThreadLocal） | `TraceKit` |
| **接入处理器 TraceHandler** | 挂 Handler 链的入口构件：提取/生成 → 绑定 → 透传下游 → finally 清理 | `web` 包（公共类） |
| **日志装饰器 TraceLog** | 在打印时刻拼 `[traceId] ` 前缀的 `cn.aifei.log.Log` 包装实现 | 根包（包级类） |
| **日志工厂装饰器 TraceLogFactory** | 把任意 `cn.aifei.log.LogFactory` 产出的 Log 包装为 TraceLog | 根包（公共类） |
| **回退生成 fallback** | 提取结果 null/空白或提取抛异常时，改用内置算法产出新 TraceId 的语义 | `TraceKit#init(String)` / `TraceHandler#handle` |

---

## 5. 公共 API 契约（根包公共 2 + 包级 1 + web 包公共 1，共 4 个源文件）

根包 `cn.hg.aifei.trace` 与子包 `cn.hg.aifei.trace.web` 共 **3 个公共类型**（根包 2 + web 1）；根包另有 1 个包级可见的 `TraceLog`（不属公共 API，用户经 `TraceLogFactory` 获取）。本节与门禁 `EXPECTED_ROOT_TYPES` / `EXPECTED_WEB_TYPES_SET` / `EXPECTED_PACKAGE_PRIVATE_TYPES` 为**唯一事实来源**。逐字签名如下（`static` 与否、返回类型、异常声明均不得改动）。

自主公共成员合计 **7 个**：`TraceKit` 的 4 个静态方法 + `TraceLogFactory` 的 1 个构造器 + `TraceHandler` 的 2 个构造器（其余公共成员皆为框架接口 / 基类方法的 `@Override` 实现）。

### 5.1 `TraceKit`（公共静态门面，`final`）

```java
public final class TraceKit {

    public static String init();

    public static String init(String traceId);

    public static String getTraceId();

    public static void clear();
}
```

| 方法 | 契约 | 非法入参 |
| --- | --- | --- |
| `init()` | 等价 `init(null)`：生成并绑定新 TraceId，返回该 TraceId | — |
| `init(traceId)` | 绑定 TraceId：`traceId` **先 trim**，trim 后非空白则原样绑定并返回该值；为 null / 空白 → 回退生成新 TraceId 并绑定；返回**最终生效**的 TraceId | 无（null / 空白是合法输入，走回退分支） |
| `getTraceId()` | 当前线程绑定的 TraceId，**未绑定返回 null**（不抛异常） | — |
| `clear()` | 清理当前线程绑定的 TraceId；重复调用安全（幂等） | — |

- **命名例外**：本类无装配生命周期、任何时刻调用成立，属 Kit 命名例外；**永不抛「未装配」类异常**，也不抛任何模块异常。
- **生成格式契约**：`init` 回退生成与 `init()` 的产出**非空、仅含 `[0-9a-f]`、固定 32 位小写十六进制**（`UUID.randomUUID().toString().replace("-", "")`）。该契约只约束本模块产出，**对调用方传入的绑定值不做任何校验**，按原值绑定。
- 内部持有 `private static final ThreadLocal<String> traceIdTL`：**全模块 ThreadLocal 唯一持有点**（门禁 ⑥），**普通 `ThreadLocal`，刻意不用 `InheritableThreadLocal`**（防线程池复用线程串号）。

### 5.2 `TraceLog`（包级 Log 装饰器，`implements cn.aifei.log.Log`，非公共面）——框架类型例外

```java
class TraceLog implements Log {

    TraceLog(Log delegate);

    @Override
    public String getName();

    // ---- 每个级别（trace / debug / info / warn / error）各 6 个方法，共 30 个 + 5 个 isXxxEnabled ----
    @Override
    public boolean isTraceEnabled();
    @Override
    public void trace(String msg);
    @Override
    public void trace(String msg, Throwable t);
    @Override
    public void trace(String format, Object arg);
    @Override
    public void trace(String format, Object arg1, Object arg2);
    @Override
    public void trace(String format, Object... arguments);
    @Override
    public void trace(Supplier<String> messageSupplier);
    // debug / info / warn / error 与 trace 同构（略——签名逐字对齐 cn.aifei.log.Log 接口）
}
```

| 项 | 契约 |
| --- | --- |
| 可见性 | **包级**（非公共 API）：只由同包 `TraceLogFactory` 构造，用户经其获取 |
| 构造 | `delegate == null` → `IllegalArgumentException`（对官方 NPE 的有意偏离，对齐仓库口径） |
| **前缀拼装**（唯一定义点，§6.3） | 打印时刻计算 `prefix()`：`TraceKit.getTraceId()` 非 null → `"[" + traceId + "] "`，**缺失 → 空串**（消息原样透出） |
| String 消息变体 | `delegate.方法(prefix() + msg, ...)` —— 前缀在**调用时刻**拼接 |
| `Supplier<String>` 变体 | **懒求值**：`delegate.方法(() -> prefix() + messageSupplier.get())` —— 前缀在**打印时刻**读取链路上下文，保证异步日志取到打印线程的 TraceId |
| `isXxxEnabled()` / `getName()` | 纯透传 delegate，不拼前缀 |
| 格式变体 | 前缀只拼在 **format 串**上（`prefix() + format`），占位参数原样传递 |
| 可变性 | 无状态（只有 `final delegate` 字段），线程安全 |

### 5.3 `TraceLogFactory`（公共 LogFactory 装饰器，`implements cn.aifei.log.LogFactory`）——框架类型例外

```java
public class TraceLogFactory implements LogFactory {

    public TraceLogFactory(LogFactory delegate);

    @Override
    public Log getLog();

    @Override
    public Log getLog(Class<?> clazz);

    @Override
    public Log getLog(String name);
}
```

| 项 | 契约 |
| --- | --- |
| 构造 | `delegate == null` → `IllegalArgumentException`；**delegate 必须显式给定**（javadoc 声明：避免自包装造成无限递归——`new TraceLogFactory(new TraceLogFactory(...))` 或包自身工厂属使用方错误，模块不检测不防护） |
| 三个 `getLog` | 返回 `new TraceLog(delegate.getLog(...))`——每次取用新建装饰器（TraceLog 无状态，成本为零） |
| 用法 | `settings.setLogFactory(new TraceLogFactory(new Slf4jLogFactory()))` / `new TraceLogFactory(new Log4jLogFactory())`——与 aifei-log 各工厂天然兼容；适配器由消费方经 aifei 自带，本模块不造日志 |

### 5.4 `web.TraceHandler`（公共接入处理器，`extends cn.aifei.core.Handler`）——框架类型例外

```java
public class TraceHandler<I extends Input, O extends Output> extends Handler<I, O> {

    public TraceHandler();

    public TraceHandler(Function<I, String> extractor);

    @Override
    public void handle(String path, I input, O output) throws Exception;
}
```

| 项 | 契约 |
| --- | --- |
| 泛型 | `<I extends Input, O extends Output>` 保留（必须与 `Handler<I,O>` 对齐才能 override `handle`）；提取函数只牵涉 `I`（提取只读 Input，与 O 无关） |
| 无参构造 | **纯生成模式**：不提取上游 TraceId，每个请求直接生成新 TraceId |
| 提取构造 | `TraceHandler(Function<I, String> extractor)`，`extractor` 为 `final` 字段；传 `null` 等价纯生成模式（容忍历史写法，文档与示例一律用无参构造） |
| `handle` 执行序 | ① extractor 非 null 时调 `extractor.apply(input)`；② `TraceKit.init(traceId)` 绑定（含回退语义）；③ `next != null` 时透传下游；④ **finally 中 `TraceKit.clear()`** |
| extractor 异常 | **吞掉并回退为新生成的 TraceId**——任何路径下 trace 失败不影响业务请求 |
| 下游异常 | **原样向上传播**（不捕获、不包装）；finally 照常清理 |
| `next == null` | 安全结束（框架 `Handler` 的 `next` 为 protected 字段（aifei-all 1.1.2），子类跨包可直接访问，官方同形态） |
| 链上位置 | **必须第一个 addHandler**，才能覆盖全部下游 Handler（javadoc 与 README 写明） |
| 静态资源 | 静态资源在 undertow IO 线程即被拦截，不进 Dispatcher，天然不产生 TraceId，无需排除（javadoc 注明，官方同口径） |

**提取契约**（`TraceHandler(Function)` 构造器 javadoc 为唯一定义点）：

- 返回 null 或空白 → 回退生成新 TraceId；
- 抛出任何异常 → 被吞掉并回退生成新 TraceId（trace 失败不影响业务请求）；
- 返回非空白值 → 按原值绑定（`TraceKit.init` 先 trim），**模块不校验格式**；
- `cn.aifei.core.Input` 公开接口**只有参数读取能力，无 header 访问**（官方已核实）：跨服务透传（如 `X-Trace-Id` 请求头）需业务侧自定义 Input 实现暴露 header 后在此提取——本模块不做任何「万能提取器」。

### 5.5 公共面计数口径（供门禁复用）

「根包公共类型」= `src/main/java/cn/hg/aifei/trace/` 目录**直接子级的 `.java` 文件**（不含子包）：

`TraceKit.java` / `TraceLogFactory.java` —— **精确 2 个公共类型**；同目录另有包级可见的 `TraceLog.java`（根包直接子文件共 3 个）。

「web 包公共类型」= `src/main/java/cn/hg/aifei/trace/web/` 目录**直接子级 `.java` 文件**：`TraceHandler.java` —— **精确 1 个**。

全模块主源文件合计 **4 个**。

### 5.6 命名依据（`Kit` / 装饰器 / 异常缺席）

| 类型 | 形态 | 命名依据（仓库根 `AGENTS.md`「命名约定」+ 本设计决策） |
| --- | --- | --- |
| `TraceKit` | `public final` + 私有构造 + 全 `static` | **有状态门面**（操作 ThreadLocal 上下文）；「无装配生命周期」属显式命名例外（对齐官方 LogKit 门面形态与冻结术语） |
| `TraceLog` / `TraceLogFactory` | `class` / `public class`，分别 `implements cn.aifei.log.Log / LogFactory` | 装饰器：被装饰类型名 + 前缀（对齐官方与 aifei-log 的 `Slf4jLog` / `Slf4jLogFactory` 命名法）；`TraceLog` 包级，不占公共面 |
| `TraceHandler` | `web` 包公共类 `extends cn.aifei.core.Handler` | 对齐框架 `cn.aifei.core.Handler` 与官方同名；提取能力以内联 `Function` 参数提供，不另立接口 |
| （缺席）`TraceException` | **不使用** | 全部失败路径为静默回退 / 吞掉，无抛出场景 |

---

## 6. 内部结构

### 6.1 包结构与依赖方向

```text
cn.hg.aifei.trace          根包：2 公共类型 + 1 个包级 TraceLog（门面 + 日志桥接）
cn.hg.aifei.trace.web      接入包：1 公共类型（Handler 链接入）

依赖方向（门禁 ② 强制）：
  web 包 ──→ 根包（TraceKit）
  根包 ──→ cn.aifei.log（仅 TraceLog / TraceLogFactory 两个文件）
  web 包 ──→ cn.aifei.core（仅 TraceHandler 一个文件）
  根包除日志装饰外的类型 ──→ 纯 JDK（java.lang / java.util）
  禁止：web 包 import cn.aifei.log.*；根包 import cn.aifei.core.*；
        任何文件 import cn.aifei.plugin.* / cn.aifei.aop.* / cn.aifei.util.* 等其他框架包
```

无 internal 包、无 Plugin、无 SPI。

### 6.2 各类型职责（★ 后为唯一职责点）

| 类型 | 职责 |
| --- | --- |
| `TraceKit` | **★ ThreadLocal 字段读写唯一定义点** + **★ TraceId 生成算法唯一定义点** + **★ init trim/回退语义唯一定义点**：字段 `traceIdTL`、`init()` / `init(String)`、`getTraceId()`、`clear()`、私有 `generate()` |
| `TraceLog` | **★ `[traceId] ` 前缀拼装唯一定义点**（`prefix()` 私有方法）：30 个打印方法 + 5 个透传开关 + getName |
| `TraceLogFactory` | **★ 日志工厂装饰唯一定义点**：3 个 getLog 包装 |
| `web.TraceHandler` | **★ 提取异常吞并回退 + finally 清理唯一定义点**：handle 执行序；提取契约写在构造器 javadoc |

### 6.3 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| ThreadLocal 字段与读写（get / set / remove） | `TraceKit` |
| TraceId 生成算法（UUID 去横线） | `TraceKit#generate` |
| `init` 的 trim 与空白回退生成语义 | `TraceKit#init(String)` |
| 清理语义（`ThreadLocal.remove`，幂等） | `TraceKit#clear` |
| 生成格式契约（非空 / `[0-9a-f]` / 32 位） | `TraceKit` javadoc |
| `[traceId] ` 前缀拼装与「缺失 → 空串」 | `TraceLog#prefix` |
| Supplier 懒求值包装形态 | `TraceLog` 各 Supplier 变体 |
| LogFactory 装饰与「显式 delegate 防自包装」约定 | `TraceLogFactory` |
| 提取异常吞并回退、finally 清理、`next == null` 安全结束 | `web.TraceHandler#handle` |
| 提取契约（null / 空白回退、异常被吞、原值不校验、Input 无 header 边界） | `web.TraceHandler` 构造器 javadoc |
| `IllegalArgumentException` 消息措辞 | §7.3 表（各抛出点按表逐字实现，不各写措辞） |

---

## 7. 行为契约要点与异常语义表

### 7.1 行为契约要点速查

- **ThreadLocal 刻意不继承**：`InheritableThreadLocal` 被否决（线程池复用串号）；跨线程必须手动传递（§8.3）。
- **请求结束必须 clear**：`TraceHandler` 在 finally 保证；手动 `init` 的场景（异步任务）业务自行 try/finally `TraceKit.clear()`。
- **traceId 绑定前 trim**：`init("  abc  ")` 绑定 `"abc"`；`init("   ")` 走回退生成。
- **前缀拼装在打印时刻**：Supplier 变体懒求值；String 变体在调用时刻拼接——同一 Log 实例跨线程使用时各自读到各自线程的 TraceId（TraceLog 无状态）。
- **TraceId 缺失时日志原样透出**：不加空前缀，不报错，不打警告（高频路径零开销）。
- **TraceHandler 链上位置**：必须第一个 addHandler；下游异常原样传播；finally 清理无条件执行。

### 7.2 异常语义表（全部失败路径，无遗漏）

| # | 场景 | 行为 | 异常 |
| --- | --- | --- | --- |
| 1 | `TraceKit.init(null)` / `init("")` / `init("   ")` | **回退**：生成新 TraceId 并绑定 | 无 |
| 2 | `TraceKit.init(" abc ")` | trim 后绑定 `"abc"` | 无 |
| 3 | `extractor.apply(input)` 返回 null / 空白 | **回退生成**（经 `TraceKit.init` 语义） | 无 |
| 4 | `extractor.apply(input)` 抛任何异常 | **吞掉并回退生成**；trace 失败不影响业务 | 无（被吞） |
| 5 | 下游 Handler 抛异常 | **原样向上传播**；finally 中 `TraceKit.clear()` 照常执行 | 原异常 |
| 6 | `TraceKit.getTraceId()` 未绑定 | 返回 null | 无 |
| 7 | `TraceLog` 打印时 TraceId 已绑定 | 拼 `[traceId] ` 前缀，级别 / 异常 / 占位参数原样透传 | 无 |
| 8 | `TraceLog` 打印时 TraceId 未绑定 | 消息原样透出（空前缀） | 无 |
| 9 | `new TraceLog(null)` / `new TraceLogFactory(null)` | 拒绝 | `IllegalArgumentException`（消息见 §7.3） |
| 10 | 绑定值非 32 位十六进制等契约格式 | **模块不校验、不拦截**，按原值绑定（格式契约只约束本模块产出） | 无 |
| 11 | `TraceKit` 未做任何配置直接调用 | 正常工作（生成算法内置，无装配前提） | 无 |
| 12 | `TraceHandler.next == null` | 安全结束（无下游可传） | 无 |
| 13 | 重复 `TraceKit.clear()` / 对未绑定线程 clear | 幂等安全（`ThreadLocal.remove`） | 无 |

### 7.3 `IllegalArgumentException` 消息格式（唯一措辞来源）

| 场景 | 消息（逐字） |
| --- | --- |
| `new TraceLog(null)` | `delegate can not be null.` |
| `new TraceLogFactory(null)` | `delegate can not be null.` |

> **对官方的有意偏离声明**：官方以 `Objects.requireNonNull` 抛 `NullPointerException`；本模块按仓库「调用方参数写错 → IllegalArgumentException」口径改为 `IllegalArgumentException`（含 cause 语义等价：消息即 NPE 的 message）。已在门禁测试中按本表断言。

---

## 8. 使用链路与手动传递指引（README 素材，唯一来源）

### 8.1 请求链路（自动）

```text
请求进入 → TraceHandler.handle:
  ① extractor.apply(input)            （可 null / 可抛异常 → 回退；纯生成模式跳过）
  ② TraceKit.init(traceId)            （绑定，返回生效值）
  ③ next.handle(path, input, output)  （业务全程可 TraceKit.getTraceId() / TraceLog 自动前缀）
  ④ finally TraceKit.clear()
```

### 8.2 日志贯通（装配期一次性）

```text
AppConfig.config(Settings): settings.setLogFactory(new TraceLogFactory(new Slf4jLogFactory()))
→ 全应用所有 Log 产出自动带 "[traceId] " 前缀（当前线程有绑定值时）
```

### 8.3 手动传递（线程池 / 异步 / 跨模块，v1 唯一形态）

- **线程池 / 异步**：提交前 `String tid = TraceKit.getTraceId();`，任务体内 `try { TraceKit.init(tid); ... } finally { TraceKit.clear(); }`。
- **MQ / WS / Job（未来）**：发送端把 `TraceKit.getTraceId()` 写入消息属性/帧头/事件字段（由各模块自身的协议结构承载）；消费端取出后 `TraceKit.init(值)`，处理完 finally clear。**本模块不提供写入口**。
- **刻意不自动传播的原因**：`InheritableThreadLocal` 在线程池复用下串号（上一任务残留），以及自动传播无法区分「延续链路」与「新链路」——语义决定权必须在提交/消费代码里显式表达。

---

## 9. 类图与关键时序图

### 9.1 类图

```mermaid
classDiagram
    direction LR

    class TraceKit {
        <<final, 全 static>>
        -ThreadLocal~String~ traceIdTL
        +init()$ String
        +init(String)$ String
        +getTraceId()$ String
        +clear()$ void
        -generate()$ String
    }

    class TraceLog {
        <<包级, implements cn.aifei.log.Log>>
        -Log delegate
        ~TraceLog(Log)
        +getName() String
        -prefix() String
        +trace(String) void
        +trace(Supplier~String~) void
        +info(String) void
        +error(String, Throwable) void
        +isInfoEnabled() boolean
    }

    class TraceLogFactory {
        <<implements cn.aifei.log.LogFactory>>
        -LogFactory delegate
        +TraceLogFactory(LogFactory)
        +getLog() Log
        +getLog(Class) Log
        +getLog(String) Log
    }

    class TraceHandler {
        <<web, extends cn.aifei.core.Handler>>
        -Function~I,String~ extractor
        +TraceHandler()
        +TraceHandler(Function~I,String~)
        +handle(String, I, O) void
    }

    class Function {
        <<java.util.function, JDK 接口>>
    }

    class Log {
        <<cn.aifei.log, 框架接口>>
    }

    class LogFactory {
        <<cn.aifei.log, 框架接口>>
    }

    class Handler {
        <<cn.aifei.core, 框架类>>
        +Handler~I,O~ next
    }

    class Input {
        <<cn.aifei.core, 框架接口>>
    }

    class Output {
        <<cn.aifei.core, 框架接口>>
    }

    Log <|.. TraceLog : implements（框架类型例外）
    LogFactory <|.. TraceLogFactory : implements（框架类型例外）
    Handler <|-- TraceHandler : extends（框架类型例外）
    TraceLogFactory ..> TraceLog : 包装产出
    TraceLog ..> TraceKit : 打印时刻读 traceId
    TraceHandler ..> TraceKit : init / clear
    TraceHandler o-- Function : 可选提取函数
    Function ..> Input : 泛型约束 I extends Input
```

> 类图事实要点：3 个公共类型（`TraceKit` / `TraceLogFactory` / `web.TraceHandler`）+ 1 个包级 `TraceLog` + 4 个框架类型（`Log` / `LogFactory` / `Handler` / `Input`，均属框架类型例外）+ 1 个 JDK 函数接口（`Function`）。**没有** Plugin / internal / SPI / 配置类 / 生成器接口 / 提取器接口；`TraceLog` 与 `TraceLogFactory` 是纯无状态装饰器，`TraceKit` 的 `traceIdTL` 是唯一的可变状态（ThreadLocal）。

### 9.2 时序图 ①：一次请求经 TraceHandler 绑定 → 业务 → 清理（提取成功路径）

```mermaid
sequenceDiagram
    autonumber
    participant F as 框架 Handler 链
    participant TH as TraceHandler
    participant EX as 提取函数（Function）
    participant K as TraceKit
    participant B as 业务 Handler（下游）
    participant L as TraceLog
    participant DL as 底层 Log（如 Slf4jLog）

    F->>TH: handle(path, input, output)
    TH->>EX: apply(input)
    EX-->>TH: "e4f1...9a"（上游透传的 traceId）
    TH->>K: init("e4f1...9a")
    Note over K: trim 非空白 → 原样绑定 traceIdTL
    K-->>TH: "e4f1...9a"
    TH->>B: next.handle(path, input, output)
    B->>L: info("订单已创建")
    Note over L: 打印时刻读取当前线程 traceId
    L->>K: getTraceId()
    K-->>L: "e4f1...9a"
    L->>DL: info("[e4f1...9a] 订单已创建")
    B-->>TH: 返回
    Note over TH: finally：无条件清理
    TH->>K: clear()（移除 traceIdTL）
    TH-->>F: 返回
```

### 9.3 时序图 ②：提取失败回退 + 下游异常（finally 仍清理）

```mermaid
sequenceDiagram
    autonumber
    participant F as 框架 Handler 链
    participant TH as TraceHandler
    participant EX as 提取函数（Function）
    participant K as TraceKit
    participant B as 业务 Handler（下游）

    F->>TH: handle(path, input, output)
    TH->>EX: apply(input)
    EX--xTH: 抛 RuntimeException
    Note over TH: 吞掉（trace 失败不影响业务）
    TH->>K: init(null)
    Note over K: 空白 → 回退生成（UUID 去横线）
    K-->>TH: "8c02...3f"（32 位小写十六进制）
    TH->>B: next.handle(path, input, output)
    B--xTH: 抛业务异常
    Note over TH: 异常原样传播（不捕获不包装）
    TH->>K: clear()（finally，无条件）
    TH-->>F: throw 原业务异常
```

### 9.4 时序图 ③：线程池手动传递（异步任务恢复链路）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码（请求线程）
    participant K as TraceKit
    participant Pool as 线程池
    participant Task as 异步任务（池线程）

    Biz->>K: getTraceId()
    K-->>Biz: "e4f1...9a"
    Biz->>Pool: submit(() -> { ... })
    Note over Biz,Task: TraceId 以变量捕获方式随 lambda 进入任务<br/>（刻意不用 InheritableThreadLocal，防池线程串号）
    Pool->>Task: run()
    Task->>K: init("e4f1...9a")
    Task->>Task: 业务处理（日志自动带前缀）
    Task->>K: clear()（finally，防池线程复用污染）
    Task-->>Pool: 完成
```

---

## 10. 架构门禁设计（`ArchitectureBoundaryTest`）

- **位置 / 机制**：`src/test/java/cn/hg/aifei/trace/ArchitectureBoundaryTest.java`；`Files.walk(Paths.get("src/main/java"))` 收集全部 `.java`，按**源码文本**断言（路径分隔符归一化为 `/`）。
- **执行位置**：**必须在 `aifei-trace/` 根目录**（依赖相对路径 `src/main/java`），不得放宽断言。
- **关键常量**：

```java
private static final Path    SOURCE_ROOT      = Paths.get("src/main/java");
private static final Path    TEST_ROOT        = Paths.get("src/test/java");
private static final String  ROOT_PACKAGE     = "cn/hg/aifei/trace/";
private static final String  WEB_PACKAGE      = "cn/hg/aifei/trace/web/";
private static final int     EXPECTED_PUBLIC_TYPES = 2;
private static final int     EXPECTED_ROOT_FILES   = 3;
private static final int     EXPECTED_WEB_TYPES    = 1;
private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<>(Arrays.asList(
        "TraceKit.java", "TraceLogFactory.java"));
private static final Set<String> EXPECTED_PACKAGE_PRIVATE_TYPES = new LinkedHashSet<>(Arrays.asList(
        "TraceLog.java"));
private static final Set<String> EXPECTED_WEB_TYPES_SET = new LinkedHashSet<>(Arrays.asList(
        "TraceHandler.java"));
```

### 10.1 断言清单（**10 条门禁断言**，另 5 例自证共 15 例）

| # | 测试方法 | 判定口径 | 风险针对 |
| --- | --- | --- | --- |
| ① | `noThirdPartyReference` | 每个 `.java` 的每条 `import` 必须以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.trace.` 之一开头（本模块**零第三方**，无放行包） | 第三方依赖蔓延 |
| ② | `frameworkScopeRules` | `import cn.aifei.core.*` → 文件路径必须含 `WEB_PACKAGE`；`import cn.aifei.log.*` → 文件路径必须含 `ROOT_PACKAGE` **且**不含 `WEB_PACKAGE`；`import cn.aifei.*` 其余任何框架包（`plugin` / `aop` / `util` / `core` 之外的）→ 一律失败 | 框架类型例外被滥用 / Plugin 被偷引 |
| ③ | `publicSurfaceExact` | 根包直接子文件数**精确等于 3**，其中以 `public` 声明的公共类型**精确等于 2** 个且集合等于 `EXPECTED_ROOT_TYPES`、包级类型集合等于 `EXPECTED_PACKAGE_PRIVATE_TYPES`（`TraceLog.java`）；`web` 直接子文件数**精确等于 1** 且等于 `EXPECTED_WEB_TYPES_SET` | 同名替换 / 悄悄增删公共类型 / 公共面意外扩大 |
| ④ | `noSqlReference` | 全模块任何 `.java` 不得出现 `import java.sql.` | 零 DB 底线 |
| ⑤ | `noJvmGlobalPropertyWrite` | 不得出现 `System.setProperty` / `System.getProperties().put` / `System.setErr` / `System.setOut` | JVM 全局状态写改 |
| ⑥ | `threadLocalOnlyInTraceKit` | `ThreadLocal` 字面量只允许出现在 `TraceKit.java`（上下文持有单点）；其余任何文件出现即失败 | ThreadLocal 被复制到别处造成第二状态源 |
| ⑦ | `uuidOnlyInTraceKit` | `UUID` 字面量只允许出现在 `TraceKit.java`（生成算法单点） | 第二生成算法 / 前缀里夹带生成逻辑 |
| ⑧ | `java8Compatibility` | 不得出现 `List.of(` / `Map.of(` / `Set.of(` / `record ` 声明 / `var ` 局部声明 / text block `"""` / `sealed ` 等 Java 8 后语法与 API | Java 8 兼容底线 |
| ⑨ | `noServiceProvider` | 全模块不得出现 `ServiceLoader`、`META-INF/services` 字面量；`src/main/resources` 下不得存在 `META-INF/services/` 目录 | 无 Plugin / 无 SPI 决策被绕过（暗装自动装配） |
| ⑩ | `testSourcesOfflineOnly` | 扫描 `src/test/java` 全部 `.java`：出现的 `http://` / `https://` 字面量，其 host 只能是 `127.0.0.1` 或 `localhost`（本模块测试本就零联网，断言防蔓延） | 测试联网 |

- 门禁**不得为兼容错误用法而放宽或绕过**；例外面（框架类型）已按文件级白名单编码进 ②，新增例外必须先改本文公共 API 契约再改 ②。

---

## 11. 依赖与构建

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | **`provided`** | 框架内核：`cn.aifei.log.Log` / `LogFactory`（TraceLog / TraceLogFactory 实现）+ `cn.aifei.core.Handler` / `Input` / `Output`（web 包）。**不向下游传递**，消费方必须自带（README 声明）。**不声明 `cn.aifei:aifei-log`**——其 Log/LogFactory 接口在内核 `cn.aifei:aifei` 中，随 aifei 提供（已核实本地仓库 1.1.2 内含 `cn/aifei/log/{Log,LogFactory,LogKit}.class`） |
| `junit:junit:4.13.2` | `test` | 单元测试与架构门禁 |

- **零第三方 compile / optional**：不引入任何日志绑定（`slf4j` / `logback` / `log4j` 一律禁止——模块只面向 `cn.aifei.log` 接口）。
- **零 DB**：全模块禁 `import java.sql.`。
- pom 对齐 `aifei-http/pom.xml` 模板：`maven-compiler-plugin`（source/target 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory = ${project.basedir}`，门禁依赖相对路径）。
- **验证命令**（模块根目录）：

```bash
cd aifei-trace
mvn clean verify                                     # 必须 0 failure / 0 error，40 例
mvn test -Dtest=ArchitectureBoundaryTest             # 仅跑架构门禁（15 例 = 10 门禁 + 5 自证）
mvn dependency:tree                                  # 断言：仅 aifei(provided) + junit(test)
```

---

## 13. `aifei-trace-demo`（示例工程，平级目录，不随模块发布）

- **位置**：`aifei-trace-demo/`（仓库根、与 `aifei-trace/` 平级）；端口 **18130**（18110 job-demo / 18120 http-demo 顺延）；依赖 `io.github.gollyhu:aifei-trace:1.0.0-SNAPSHOT` + `cn.aifei:aifei`（demo 自带，验证模块 `provided` 口径）。
- **形态**：`aifei-http-demo` 同款——零构建静态层单页（`src/main/webapp/view/demo/index.html` + `assets/{js,css}`）+ HIO + `DemoService` + `DemoAppConfig`；`start-demo.bat` / `stop-demo.bat`。
- **演示场景（4 个）**：
  1. **当前请求 traceId 实时展示**：`DemoService` 经 HIO 返回 `TraceKit.getTraceId()`，页面显示——验证 TraceHandler 绑定与 finally 清理（刷新页面 traceId 每次变化）。
  2. **TraceLogFactory 装配演示**：`DemoAppConfig` 中 `settings.setLogFactory(new TraceLogFactory(new ConsoleLogFactory()))`；`ConsoleLog` / `ConsoleLogFactory` 为 demo 内部极简实现（`System.out` 输出，**不引任何 slf4j/log4j 绑定**）；页面触发一条业务日志并展示控制台输出样本——验证 `[traceId] ` 前缀贯通。
  3. **线程池手动传递演示**：页面触发异步任务，任务内 `TraceKit.init(parentTraceId)` 后返回子线程视角 traceId——验证 §8.3 指引可行性与「同一 traceId」结果。
  4. **提取演示**：demo 的 Input 实现暴露 `X-Trace-Id` 请求头，`TraceHandler` 的提取函数为 `in -> in.getHeader("X-Trace-Id")`，页面提供「携带自定义 X-Trace-Id 发请求」入口——验证提取上游透传 + 空白/缺失回退生成两条路径。
- **端点**：`/trace/demo/page`（页面）、`/trace/demo/state`（装配快照）、`/trace/demo/current`、`/trace/demo/log`、`/trace/demo/log/clear`、`/trace/demo/async`、`/trace/demo/extract`。
- **离线可跑**：页面零外网请求；启动即用，无外部服务依赖。
- **不得**因页面需求回头要求模块新增公共 API。

---

## 15. 验收标准（AC）

| # | 判定条件 | 验证通道 |
| --- | --- | --- |
| AC-01 | 根包顶层 public 类型恰等于 2 个（`TraceLog` 为包级可见）、web 包恰等于 1 个，主源文件共 4 个 | 门禁 **③ `publicSurfaceExact`**（数量 + 文件名集合精确相等 + 包级类型集合） |
| AC-02 | 除 `aifei`（provided）外零第三方依赖；`mvn dependency:tree` 仅两个节点 | `dependency:tree` + 门禁 **①** + **②** |
| AC-03 | 全部 class major = 52；无 Java 8 后语法 / API | pom（source/target 1.8）+ 门禁 **⑧** + 构建后 `javap -verbose` 断言 |
| AC-04 | `init(null/空白)` 回退生成；`init(" abc ")` 绑定 `"abc"`；返回值恒为最终生效 traceId | `TraceKitTest` |
| AC-05 | 生成产出满足格式契约（非空、32 位、仅 `[0-9a-f]`）且 1000 次采样互不重复 | `TraceKitTest`（格式断言 + 唯一性采样） |
| AC-06 | `getTraceId()` 未绑定返回 null；`clear()` 幂等（重复调用 / 对未绑定线程） | `TraceKitTest` |
| AC-07 | `TraceLog`：String 变体拼前缀；Supplier 变体**打印时刻**读上下文（先绑定后打印 vs 先打印后绑定结果不同）；TraceId 缺失时消息原样；`isXxxEnabled` / `getName` 透传；30+5 方法全覆盖 | `TraceLogTest`（伪 Log 记录器） |
| AC-08 | `TraceLogFactory`：三个 getLog 均返回包装 TraceLog；null delegate 拒绝 | `TraceLogFactoryTest`（伪 LogFactory） |
| AC-09 | `TraceHandler`：无参构造（纯生成）；提取值绑定；null/空白回退生成；**提取异常吞掉回退**；下游异常**原样传播**且 **finally 清理**（清后 `getTraceId()==null`）；`next==null` 安全结束 | `TraceHandlerTest`（伪 Handler 链 + 伪 Input/Output） |
| AC-10 | `ThreadLocal` 字面量仅在 `TraceKit`；`UUID` 仅在 `TraceKit` | 门禁 **⑥** + **⑦** |
| AC-11 | `cn.aifei.core.*` 仅 web 包；`cn.aifei.log.*` 仅根包 TraceLog/TraceLogFactory；无其他框架包引用 | 门禁 **② `frameworkScopeRules`** |
| AC-12 | 无 SPI / ServiceLoader / `META-INF/services`；无 Plugin | 门禁 **⑨ `noServiceProvider`** |
| AC-13 | 断网可跑全绿；测试源 URL host 仅 `127.0.0.1` / `localhost`；无 `Thread.sleep` | 门禁 **⑩** + 断网 `mvn clean verify` |
| AC-14 | 全部用例 40 例（门禁 15 + `TraceKitTest` 8 + `TraceLogTest` 7 + `TraceLogFactoryTest` 4 + `TraceHandlerTest` 6），0 failure / 0 error | `mvn clean verify` |
| AC-15 | 模块接口面最小：自主公共成员 7 个；无生成器 / 提取器 / spanId 等多余类型与概念 | 公共 API 逐字签名（§5）+ 源码审查 |
| AC-16 | demo 4 场景可见、零外网、端口 18130、`start/stop-demo.bat` 可用；`aifei-audit-demo` 装配可编译 | `aifei-trace-demo` / `aifei-audit-demo` 实测 |

---

> **一句话总览**：`io.github.gollyhu:aifei-trace:1.0.0-SNAPSHOT` 单模块 —— 3 个公共类型（`TraceKit` / `TraceLogFactory` + `web.TraceHandler`）与 1 个包级 `TraceLog`，无 Plugin、无配置、无 internal、无异常体系；ThreadLocal 上下文、UUID 生成、前缀拼装各只有一个定义点；日志经 `TraceLogFactory` 装饰任意 LogFactory 贯通，Web 经 `TraceHandler`（无参纯生成，或内联 `Function` 提取）绑定/清理；跨模块传播 v1 不做，手动传递指引进 README。

## 极简设计取舍

- 公共面固定为根包 2 + `web` 1 类型；`TraceLog` 保持包级，用户只经 `TraceLogFactory` 拿 Log，不暴露上下文对象、生成器接口或提取器接口。
- 三件事各用一个明确落点（`TraceKit` / `TraceLogFactory` / `TraceHandler`），不抽统一拦截管道、不设 Plugin、不设配置键；提取能力用 JDK 的 `Function` 内联表达，不为单一方法新增接口类型。
- 一条链路只有一个标识（traceId）：不设 spanId、不做 Span 树，避免为「看起来完整」引入第二状态源。
- 零第三方依赖、零日志绑定：日志能力只装饰 `cn.aifei.log.Log` / `LogFactory` 接口；不引入 MDC 或遥测后端。
- 传播策略保守：不使用 `InheritableThreadLocal`，跨线程与跨模块传播由调用方显式传递；v1 不承载 MQ / WS / Job 传播。
- 错误语义「不失败」：不定义模块异常、参数错误用 `IllegalArgumentException`（仅两个 `delegate can not be null.` 抛出点）；生成格式不开放替换，产出格式由本模块负责。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
