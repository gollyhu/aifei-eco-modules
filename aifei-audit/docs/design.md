# aifei-audit 设计文档（契约事实来源）


> 坐标与基线：`io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT`；包名 `cn.hg.aifei.audit`；Java 8（class major 52）；`cn.aifei:aifei:1.1.2` 为 `provided`；零第三方 compile / runtime 依赖
> 本文口径：公共面逐字签名、配置键名、异常职责、不可变实现方式、门禁方法级判据均由本文定稿。

---

## 3. 公共面逐字签名（定稿）

### 3.1 根包 `cn.hg.aifei.audit`（顶层 public 类型 4 个）

#### 3.1.1 `Audit`（注解）

```java
package cn.hg.aifei.audit;

@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audit {

    /** 动作码，必填且不得为空白；空串属启动期配置错误（AC-29）。 */
    String action();

    /** 人读描述，缺省为空串。 */
    String desc() default "";

    /** 是否记录本方法入参（与全局 audit.args.enabled 取 OR：注解开启即记录，全局开关只做兜底）。 */
    boolean args() default false;

    /** 不记录原文的参数位（0-based 下标），越界下标在采集期忽略、不抛错。 */
    int[] mask() default {};

    /** 动作类型：只能显式声明，缺省即兜底 OTHER，不得由 action 码推导（R-01）。 */
    AuditEvent.ActionType type() default AuditEvent.ActionType.OTHER;

    /** 是否记录本方法返回值摘要（与全局 audit.out.enabled 取 OR，与 args 同构，R-06）。 */
    boolean out() default false;
}
```

约束：注解属性只接受字面量（不做表达式求值）；`@Retention` 必须 `RUNTIME`（`AC-29` 编译用例断言运行期可读）。`type()` / `out()` 的读取只经 `internal/AuditAnnotations#of`（G-15 ④）。

#### 3.1.2 `AuditEvent`（7 字段 / 20 要素；构造纪律与取值落点见 §3.4）

```java
package cn.hg.aifei.audit;

import java.util.Map;

public final class AuditEvent {

    /** 结果二值枚举；作为事件字段的承载类型，不计入根包顶层类型。 */
    public enum Result { SUCCESS, FAILURE; public boolean isFailure(); public String code(); public String label(); }

    /** 动作类型（R-01）：11 常量闭集。 */
    public enum ActionType { LOGIN, LOGOUT, QUERY, CREATE, UPDATE, DELETE, EXPORT, IMPORT, GRANT, REVOKE, OTHER;
                             public String code(); public String label(); }

    /** 访问渠道（R-01）：8 常量闭集。 */
    public enum Channel { WEB_CONSOLE, MOBILE, MINI_PROGRAM, OPEN_API, BATCH_JOB, MQ_CONSUMER, SCHEDULER, OTHER;
                          public String code(); public String label(); }

    /** 来源终端值对象（R-01）：7 子项，全可空。 */
    public static final class Terminal {
        public Terminal(String ip, String browser, String browserVersion, String os,
                        String deviceId, String appVersion, String userAgent) { }
        public String getIp(); public String getBrowser(); public String getBrowserVersion();
        public String getOs(); public String getDeviceId(); public String getAppVersion();
        public String getUserAgent();
    }

    /** 访问入口值对象（R-01）：渠道 + 具体入口。 */
    public static final class Access {
        public Access(Channel channel, String entry) { }
        public Channel getChannel(); public String getEntry();
    }

    /** 标识 / 时间分组：事件号必填，发生时刻与链路标识可空。 */
    public static final class Identity {
        public Identity(String eventId, long occurredAt, String traceId) { }
        public String getEventId(); public long getOccurredAt(); public String getTraceId();
    }

    /** 主体分组：操作人 id / 名，全可空。 */
    public static final class Actor {
        public Actor(String actorId, String actorName) { }
        public String getActorId(); public String getActorName();
    }

    /** 动作分组：动作码与动作类型必填，模块 / 描述 / 目标对象可空。 */
    public static final class ActionInfo {
        public ActionInfo(String action, ActionType actionType, String module, String desc, String target) { }
        public String getAction(); public ActionType getActionType(); public String getModule();
        public String getDesc(); public String getTarget();
    }

    /** 来源分组：终端 / 访问入口 / 服务端实例，全可空（不造空对象）。 */
    public static final class Source {
        public Source(Terminal terminal, Access access, String serverInstance) { }
        public Terminal getTerminal(); public Access getAccess(); public String getServerInstance();
    }

    /** 结果分组：结果必填，错误码 / 消息可空，耗时毫秒。 */
    public static final class Outcome {
        public Outcome(Result result, String errorCode, String errorMessage, long elapsedMillis) { }
        public Result getResult(); public String getErrorCode(); public String getErrorMessage();
        public long getElapsedMillis();
    }

    /** 参数分组：入参摘要与返回值摘要，全可空。 */
    public static final class Params {
        public Params(String inSummary, String outSummary) { }
        public String getInSummary(); public String getOutSummary();
    }

    /**
     * 唯一 public 构造器（7 参，顺序 = 字段顺序）。仅供模块内部（EventFactory）与测试构造。
     *
     * @throws IllegalArgumentException 任一分组对象为 null；eventId / action 为空白；actionType / result 为 null
     */
    public AuditEvent(Identity identity, Actor actor, ActionInfo actionInfo, Source source,
                      Outcome outcome, Params params, Map<String, String> extensions) { /* 全 final 字段直赋 */ }

    // ---- 6 个分组访问器 ----
    public Identity getIdentity();      public Actor getActor();        public ActionInfo getActionInfo();
    public Source getSource();          public Outcome getOutcome();    public Params getParams();

    // ---- 20 个扁平委托 getter（签名与返回类型与分组前逐字一致）----
    public String getEventId();      public long getOccurredAt();      public String getAction();
    public ActionType getActionType();  public String getModule();     public String getDesc();
    public String getActorId();      public String getActorName();     public String getTarget();
    public String getInSummary();    public String getOutSummary();    public Result getResult();
    public String getErrorCode();    public String getErrorMessage();  public long getElapsedMillis();
    public String getTraceId();      public Terminal getTerminal();    public Access getAccess();
    public String getServerInstance(); public Map<String, String> getExtensions();

    /** 覆写：输出全部要素标识（AC-13 依赖；不得沿用 Object#toString）。 */
    @Override
    public String toString();
}
```

要素与字段映射（对齐 PRD §3.1（R-01）要素清单逐行，共 **20 个要素**，落 **7 个实例字段**）：

| # | 要素 | 类型 | 可空 | 所属分组 | 取值来源 |
| --- | --- | --- | --- | --- | --- |
| 1 | `eventId` | `String` | 否 | `Identity` | `internal.EventIds#next()` |
| 2 | `occurredAt` | `long` | 否（`> 0`） | `Identity` | `internal.Clock#epochMillis()`，取**动作开始时刻** |
| 3 | `action` | `String` | 否 | `ActionInfo` | 注解 `action` / 手动埋点入参（不被 `actionType` 改写） |
| 4 | `actionType` | `AuditEvent.ActionType` | 否 | `ActionInfo` | 注解 `type()`（缺省 `OTHER`）/ 手动埋点入参（不带 `type` 的重载恒 `OTHER`） |
| 5 | `module` | `String` | 是 | `ActionInfo` | `audit.module`，未配置为 `null` |
| 6 | `desc` | `String` | 是 | `ActionInfo` | 注解 `desc`（空串归一为 `null`，归一落在 `EventFactory.Builder#action`）/ 手动埋点入参 |
| 7 | `actorId` | `String` | 是 | `Actor` | `AuditActorProvider#actorId()` |
| 8 | `actorName` | `String` | 是 | `Actor` | `AuditActorProvider#actorName()`（`actorId == null` 时不调用） |
| 9 | `target` | `String` | 是 | `ActionInfo` | 手动埋点入参（注解路径恒 `null`：`@Audit` 不承载目标对象） |
| 10 | `inSummary` | `String` | 是 | `Params` | `internal.Truncator#summary`（默认 `null` = 不记录；落库列为 `in_summary`） |
| 11 | `outSummary` | `String` | 是 | `Params` | `internal.Truncator#out`（默认 `null` = 不记录；业务失败/文件/二进制/流恒 `null`） |
| 12 | `result` | `AuditEvent.Result` | 否 | `Outcome` | `internal.ResultPolicy` |
| 13 | `errorCode` | `String` | 是 | `Outcome` | 异常类全名 / `BUSINESS_CODE_FAILURE` |
| 14 | `errorMessage` | `String` | 是 | `Outcome` | `Throwable#getMessage()` |
| 15 | `elapsedMillis` | `long` | 否（`>= 0`） | `Outcome` | `internal.Clock#elapsedMillis(long)`；手动埋点恒 `0` |
| 16 | `traceId` | `String` | 是 | `Identity` | 装配期注入的 `Supplier<String>`（未注入 `null`） |
| 17 | `terminal` | `AuditEvent.Terminal` | 是 | `Source` | 装配期注入的 `Supplier<AuditEvent.Terminal>`（未注入 `null`；7 子项**不截断**） |
| 18 | `access` | `AuditEvent.Access` | 是 | `Source` | 装配期注入的 `Supplier<AuditEvent.Access>`（未注入 `null`；`entry` 按摘要上限截断，见 C-12） |
| 19 | `serverInstance` | `String` | 是 | `Source` | `audit.instance`（未配置 / 空白 → 本机主机名，解析不到才 `null`） |
| 20 | `extensions` | `Map<String,String>` | 否（空 map 表示无） | —（平铺，不装箱） | 显式入参（注解路径空 map），不可变 |
| — | — | — | — | 不设 `client` 字段：来源信息由 `terminal` / `access` / `serverInstance` 承载（R-01 字段契约、R-08 键面） |

**口径澄清**：需求正文的「13 个要素」口径不变（错误码与错误消息分列），事件**要素 20 个**、**扁平 getter 恰 20 个**（顺序与上表一致）、**分组访问器 6 个**、**实例字段 7 个**。getter 全量断言由 `AC-56` 承接，`AC-04` 保留各字段取值断言。`extensions` 是兜底槽位，**不装箱**（装箱会让未知键与已知语义共用访问器命名）。

`toString()` 定稿格式（单一事实来源，供 AC-13 / AC-33 断言；`actionType` / `result` / `channel` 一律渲染 `code()`；**扁平输出 20 段，不渲染分组对象**）：

```
AuditEvent{eventId=<id>, occurredAt=<millis>, action=<action>, actionType=<code>, module=<module|null>,
 desc=<desc|null>, actorId=<id|null>, actorName=<name|null>, target=<target|null>,
 inSummary=<summary|null>, outSummary=<summary|null>, result=<code>,
 errorCode=<code|null>, errorMessage=<msg|null>, elapsedMillis=<n>, traceId=<trace|null>,
 terminal=<Terminal{ip=..,browser=..,browserVersion=..,os=..,deviceId=..,appVersion=..,userAgent=..}|null>,
 access=<Access{channel=<code>,entry=..}|null>, serverInstance=<instance|null>,
 extensions={k=v; k2=v2}}
```

必含 `eventId` 与 `action`；`inSummary` / `outSummary` 为 `null` 时不出现任何入参 / 返回值原文（`AC-13` 的 `SECRET-XYZ` 与 `AC-48` 的 `SECRET-OUT-XYZ` 断言依赖此点）；全文只含上述 20 段，**不得出现 `Identity{` / `Actor{` / `ActionInfo{` / `Source{` / `Outcome{` / `Params{` 等分组段**；`extensions` 为空 map 时渲染 `{}`，不为 `null`。

#### 3.1.3 `AuditKit`（有状态门面，不得改名 `AuditUtil`）

```java
package cn.hg.aifei.audit;

public final class AuditKit {

    private AuditKit() { }

    /** 成功事件，无目标对象。 @throws AuditException 插件未启动或已停止 */
    public static void record(String action, String desc);

    /** 成功事件 + 目标对象标识。 @throws AuditException 插件未启动或已停止 */
    public static void record(String action, String desc, String target);

    /** 失败事件，错误码取异常类全名、消息取 getMessage()。 @throws AuditException 插件未启动或已停止 */
    public static void recordFailure(String action, String desc, String target, Throwable error);

    /** 失败事件，错误码与消息由调用方给出。 @throws AuditException 插件未启动或已停止 */
    public static void recordFailure(String action, String desc, String target,
                                     String errorCode, String errorMessage);

    // ---- 显式声明动作类型 / 扩展字段（未声明时语义 = actionType OTHER + 空 extensions） ----

    /** 成功事件 + 显式动作类型 + 目标对象。 */
    public static void record(String action, AuditEvent.ActionType type, String desc, String target);

    /** 成功事件 + 显式动作类型 + 目标对象 + 业务私有扩展。 */
    public static void record(String action, AuditEvent.ActionType type, String desc, String target,
                              java.util.Map<String, String> extensions);

    /** 失败事件（异常）+ 显式动作类型。 */
    public static void recordFailure(String action, AuditEvent.ActionType type, String desc,
                                     String target, Throwable error);

    /** 失败事件（错误码 / 消息由调用方给出）+ 显式动作类型。 */
    public static void recordFailure(String action, AuditEvent.ActionType type, String desc,
                                     String target, String errorCode, String errorMessage);
}
```

公共面共 **8 个**方法：4 个只带 `action` / `desc` / `target` / `error*` 的重载（动作类型恒 `OTHER`、扩展恒空 map），4 个显式声明动作类型的重载。手动埋点**没有返回值语义**，永不携带 `outSummary`（恒 `null`，与 `inSummary` 对称），不为 `out` 增加入参，也不为 `record(action, type, desc)` 这类无目标对象形态增设重载（显式声明一律带 `target` 位）。

契约：

| 项 | 约定 |
| --- | --- |
| 参数校验 | `action` 空白 → `IllegalArgumentException`（先于状态检查）；`error` 为 `null` → `IllegalArgumentException`；显式重载的 `type` 为 `null` → `IllegalArgumentException`（不静默兜底） |
| 动作类型 | 只带 `action` / `desc` / `target` / `error*` 的 4 个重载语义 = `AuditEvent.ActionType.OTHER`（调用方与 demo 无需声明类型）；4 个显式重载按入参落值；两路产出的 `AuditEvent` 类型与 sink 完全一致 |
| 返回值摘要 | 手动埋点**不采集** `outSummary`（恒 `null`）：模块不知道手动埋点的业务返回值，也不接受调用方代填，保持与注解路径「只有一条取值路径」的口径 |
| 扩展字段 | 仅 `record(action, type, desc, target, extensions)` 接收；未给 = 空 map（非 `null`）；键值空白条目由 `AuditEvent` 构造期丢弃。**`recordFailure` 的重载一律不接受扩展**：失败事件需要扩展时走注解路径，或改为自行记录 |
| 状态语义 | 快照为 `null`（未启动 / 已停止 / `enabled=false`）→ `AuditException`，消息含「插件未启动或已停止」；快照非空但无 sink → **静默返回**，不抛（三态②） |
| 耗时 | 恒 `0`（模块不知道手动埋点动作的起止） |
| 目标对象 | 由调用方显式给出；模块不从入参推导 |
| 异常隔离 | sink 异常按 `fail-fast` 处理（与注解路径同一策略） |

#### 3.1.4 `AuditException`

```java
package cn.hg.aifei.audit;

/** 模块唯一异常类型：启动期配置 / 扫描非法、运行期手动埋点不可用。 */
public class AuditException extends RuntimeException {

    public AuditException(String message);

    public AuditException(String message, Throwable cause);
}
```

职责：**只在这两处抛出** — ① `AuditPlugin#start()`（键名 + 原值 / 扫描范围缺失 / 空 `action`）；② `AuditKit` 的全部 `record` / `recordFailure` 方法（8 个：4 个默认动作类型重载 + 4 个显式动作类型重载；未启动或已停止）。运行期 sink / provider / judge 异常**不得**包装成 `AuditException`（要么吞，要么原样上抛）。

### 3.2 `cn.hg.aifei.audit.spi`（顶层 public 类型 3 个）

```java
package cn.hg.aifei.audit.spi;

import cn.hg.aifei.audit.AuditEvent;

/** 落点：接管单条事件。实现须线程安全、不得抛受检异常、不得回调业务方法（避免递归采集）。 */
public interface AuditSink {

    /** @param event 已构造完成、不可变的事件；不为 null */
    void accept(AuditEvent event);
}
```

```java
package cn.hg.aifei.audit.spi;

/** 操作人提供者。返回 null 表达「无操作人」（此时 actorName 不会被调用）。 */
public interface AuditActorProvider {

    /** @return 操作人 id；null 或空串表示无操作人 */
    String actorId();

    /** @return 操作人可读名称；可为 null */
    String actorName();
}
```

```java
package cn.hg.aifei.audit.spi;

/** 业务码失败判定：只放宽"正常返回也可能是失败"这一种情况，不改异常语义。 */
public interface AuditResultJudge {

    /**
     * @param action 动作码
     * @param returnValue 业务方法返回值（可能为 null）
     * @return 判定为失败时 true
     */
    boolean isFailure(String action, Object returnValue);
}
```

三个 SPI 的共同底线：实现须线程安全；模块不加锁、不做 `init` / `close` 回调；不得返回 `null` 事件占位；实现内异常由模块隔离，模块不重试、不补偿；**不得在实现里回调业务方法触发再次采集**（README 声明）。

### 3.3 `cn.hg.aifei.audit.aifei`（2 个，非承诺 API）

```java
package cn.hg.aifei.audit.aifei;

public class AuditPlugin implements cn.aifei.plugin.Plugin {

    /** @param prop 配置源；null → IllegalArgumentException（构造期只持引用，不解析、不校验） */
    public AuditPlugin(cn.aifei.util.Prop prop);

    /** 注册扫描包（`start()` 前调用，可多次调用；与 audit.scan.packages 合并去重） */
    public AuditPlugin addScanPackages(String... packages);

    /** 注册扫描类（`start()` 前调用，可多次调用；用于 jar / fat-jar 场景兜底） */
    public AuditPlugin addScanClasses(Class<?>... classes);

    /** 注入 traceId 取值（如 TraceKit::getTraceId）；null 表示不采集 */
    public AuditPlugin setTraceIdSupplier(java.util.function.Supplier<String> supplier);

    /** 注入来源终端取值；null = 事件 `terminal` 恒 null（不臆造默认值） */
    public AuditPlugin setTerminalSupplier(java.util.function.Supplier<AuditEvent.Terminal> supplier);

    /** 注入访问入口取值；null = 事件 `access` 恒 null */
    public AuditPlugin setAccessSupplier(java.util.function.Supplier<AuditEvent.Access> supplier);

    @Override public synchronized void start();

    @Override public synchronized void stop();
}
```

```java
package cn.hg.aifei.audit.aifei;

public class AuditInterceptor implements cn.aifei.aop.Interceptor {

    /** 无状态：运行期状态全部从 internal.AuditHolder 读取（无参构造，消费方直接 new）。 */
    public AuditInterceptor();

    @Override public void intercept(cn.aifei.aop.Invocation inv) throws Exception;
}
```

`AuditInterceptor` 保持无状态：消费方在 `config(Routes)` 里 `new` 它，而该回调发生在 `startPlugins` **之后**（`Aifei.doStart` 顺序），构造期抓状态会拿到半装配值；调用期读快照后 `start()` / `stop()` 立即对所有已注册拦截器生效，无需重新 `routes.scan`。

---

### 3.4 事件模型（7 字段 / 20 要素）与来源信息

> 承载 PRD §3.1 R-01 字段清单与 R-02 / R-03 / R-06 / R-08 的对应约束（`AC-33` ~ `AC-59`）。本节补足 §3.1.2 逐字签名之外需要定稿的部分：字段顺序、7 分类分组、嵌套层级、枚举常量与 `code()` / `label()`、构造与校验、out 管道、配置与装配、门禁判据对照、测试视角的字段契约。与 §3.1 / §4 / §5 / §7 / §8 / §10 / §12 / §13 / §16 互为补充，表述不一致时以本节与实现为准。

#### 3.4.1 构造与不可变纪律

1. **唯一 public 构造器 7 参**（签名见 §3.1.2）：`(Identity, Actor, ActionInfo, Source, Outcome, Params, Map<String,String>)`，参数顺序 = 字段顺序 = 分组访问器顺序；`AuditEvent` 自身**不提供 Builder、不提供 EMPTY / 空事件常量、不提供其它参数个数的构造器**。模块内部的构造入口是 `internal/EventFactory.Builder`（见 §3.4.5），其 `build()` 是全模块唯一的 `new AuditEvent(...)` 7 参调用点。
2. 校验分两层、**一律 `throw`（不 `catch`）**：
   - 事件层：6 个分组对象任一为 `null` → `IllegalArgumentException("<identity|actor|actionInfo|source|outcome|params> 不能为 null")`（避免 `getEventId()` 落成 NPE）。
   - 分组层：`Identity` 校验 `eventId` 空白 → `IllegalArgumentException("eventId 不能为空白")`；`ActionInfo` 校验 `action` 空白 → `"action 不能为空白"`、`actionType == null` → `"actionType 不能为 null"`；`Outcome` 校验 `result == null` → `"result 不能为 null"`；`Access` 维持 `"channel 不能为 null"`。消息文本逐字不变（既有断言依赖）。
   - **校验顺序 = 实参求值顺序**（Java 左→右）：`Identity` → `Actor` → `ActionInfo` → `Source` → `Outcome` → `Params`，故 `eventId` 优先于 `action`、`action` 优先于 `actionType`、`actionType` 优先于 `result`，与原 20 参构造器的错误优先级完全一致。
   - 「兜底 `OTHER`」由**声明侧**完成（注解默认值、不带 `type` 的重载、`EventFactory.Builder` 的 `result` 缺省 `SUCCESS`），分组对象不猜测、不静默归一。
3. 7 字段全 `final`，无 setter，不覆写 `equals` / `hashCode`；分组对象同样全 `final` 字段、无 setter、不覆写 `equals` / `hashCode`。
4. `extensions`：入参 `null` → 内部 `Collections.emptyMap()`；非空 → 防御性拷贝到 `LinkedHashMap`（保留插入序），**键或值为 `null` / 空白（`trim().isEmpty()`）的条目丢弃**；`getExtensions()` 返回 `Collections.unmodifiableMap` 视图，写操作抛 `UnsupportedOperationException`。不校验键名、不设条目数与值长度上限。**永不返回 `null`**。该逻辑留在 `AuditEvent#copyExtensions`（唯一实现点），不下放到任何分组对象。
5. `terminal` / `access`：值对象自身不可变，事件侧原样持引用；**未注入 = `null`**（不造空对象、不用 `unknown` / `0.0.0.0` 占位、不做空对象归一）。`Source` 的三个子项全可空且**不互相兜底**（`terminal` 为 `null` 不会让 `Source` 变成 `null`，`Source` 恒存在）。
6. 空值纪律（C-02）：可空要素一律 `null`，不用空串；`serverInstance` / `module` 的空白归一在**配置层**完成，`desc` 的空白归一在 **`EventFactory.Builder#action`** 完成（**唯一落点**，`ActionInfo` 不做二次 trim），`Access.entry` 的空白归一再 `Access` 构造器内完成；分组构造器对其余可空项不做 trim（避免两条空值口径）。

#### 3.4.2 嵌套类型（受 `G-01` / `G-02` 约束）

`Result` / `ActionType` / `Channel` / `Terminal` / `Access` 与 6 个分组值对象 `Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params` 全部作为 `AuditEvent` 的 `public static` 嵌套类型，**写在 `AuditEvent.java` 单文件内**（签名见 §3.1.2），各自约束：

- `AuditEvent.Result`：`enum`，含 `code()` / `label()`，`isFailure()` 语义为 `this == FAILURE`。
- `AuditEvent.ActionType` / `AuditEvent.Channel`：`enum`，11 / 8 常量闭集（R-01）。
- `AuditEvent.Terminal`：7 私有 final 字段，直赋不归一；`null` = 该子项无值。
- `AuditEvent.Access`：`channel == null` → `IllegalArgumentException`；`entry` 空白归一 `null`（`AC-45`）。
- `AuditEvent.Identity`：`eventId` 空白 → `IllegalArgumentException`；`occurredAt` / `traceId` 直赋。
- `AuditEvent.Actor` / `AuditEvent.Params`：全可空，无校验。
- `AuditEvent.ActionInfo`：`action` 空白、`actionType == null` → `IllegalArgumentException`；`desc` 不归一（归一在 `Builder#action`）。
- `AuditEvent.Source`：全可空，无校验，不造空对象。
- `AuditEvent.Outcome`：`result == null` → `IllegalArgumentException`。

**红线**：不得为上述任一类型在根包新建 `.java` 文件（否则 `G-01` 的「文件集合等值」立刻红），也不得把枚举挪进 `spi`（`G-02`）。6 个分组值是**叶子类型**：内部不得再嵌类型、不得带 Builder、不得提供「全空」静态常量（空态用 `null` 表达，见 §3.4.1-5）。

枚举统一形态（Java 8，无 `var` / 无 `Map.of`）：常量声明只带 `label`，`code()` 直接返回 `name()`，**不设独立的 `code` 字段**（两处并存会制造可漂移的第二来源）：

```java
public enum ActionType {
    LOGIN("登录"), /* ... */ OTHER("其他");

    private final String label;

    ActionType(String label) { this.label = label; }

    /** @return 稳定机器码（与常量名逐字一致，统计 / 检索 / 落库唯一键，封版后不得变更） */
    public String code() { return name(); }

    /** @return 简体中文可读名（仅展示，可随文案调整） */
    public String label() { return label; }
}
```

`Result` / `Channel` 同形：`Result` 为 `SUCCESS("成功")` / `FAILURE("失败")`，`Channel` 八常量各带 `label`。`code()` 的返回值集合由 `ActionTypeContractTest#codeValuesAreSnapshotLocked` 逐字锁定（`Result` 2 + `ActionType` 11 + `Channel` 8 = **21** 条），改常量名即红。

`ActionType` 常量（`code()` 即常量名，但**只许用 `code()`**）：`LOGIN` 登录、`LOGOUT` 登出、`QUERY` 查询、`CREATE` 新增、`UPDATE` 修改、`DELETE` 删除、`EXPORT` 导出、`IMPORT` 导入、`GRANT` 授权、`REVOKE` 权限回收、`OTHER` 其他。

`Channel` 常量（8 个）：`WEB_CONSOLE` Web 控制台、`MOBILE` 移动端、`MINI_PROGRAM` 小程序、`OPEN_API` 开放 API、`BATCH_JOB` 批量任务、`MQ_CONSUMER` 消息消费、`SCHEDULER` 定时任务、`OTHER` 其他。

`Result`：`SUCCESS("成功")` / `FAILURE("失败")`，`code()` 取常量名；`isFailure()` 为 `this == FAILURE`（`AC-54`）。统计键与检索键一律取 `code()`，`label()` 只进展示层；`actionType` 与 `channel` 各自独立命名空间（`AC-55`）。

#### 3.4.3 out 管道（`G-08` 唯一定义点内的第二入口）

`internal/Truncator` 提供 `public static String out(Object value, int maxLength)`，与 `#summary` 共用同一个 `truncate`；`in_summary` 的生成规则由 `#summary` 单独承载，不因 `out` 改变：

| 入参形态 | 返回 |
| --- | --- |
| `value == null` | `null`（无返回值摘要可记） |
| `maxLength <= 0` | `null`（**不得复用 args 专用占位串** `[args omitted]`） |
| `File` / `Path` / `byte[]` / `ByteBuffer` / `InputStream` / `OutputStream` / `Reader` / `Writer` | `null`（不记内容，`AC-50` 断言其为 `null` 而非占位串） |
| `Collection` | `<SimpleName>[size=<n>]`，如 `ArrayList[size=1000]` |
| `Map` | `<SimpleName>[size=<n>]` |
| 数组 | `<ComponentSimpleName>[size=<n>]`，如 `String[size=1000]`、`int[size=1000]` |
| 其余 | `String.valueOf(value)` → `truncate(text, maxLength)` |

**判定顺序固定**：先排除文件 / 二进制 / 流 → 再判 `Collection` / `Map` / 数组 → 最后 `String.valueOf`。顺序不可交换：`byte[]` 属二进制，必须先命中 `null`，不得落入「数组只记规模」分支（`AC-50` vs `AC-51` 的判据差异全在这一点）。

规模计算用 `Collection#size()` / `Map#size()` / `java.lang.reflect.Array#getLength`；`SimpleName` 为空（匿名实现 / 匿名数组）时退化 `Collection` / `Map` / `Object[]`。该实现全部落在 `Truncator.java` 内，**其它文件不得出现 `length() >` 与 `substring(`**（`G-08` 判据 1/2）。

#### 3.4.4 采集侧落点（两条路径同源）

| 字段 | 注解路径（`AuditCollector#build`，`proceed()` 返回后 / 业务异常捕获处） | 手动埋点（`AuditCollector#manual`，内联构造） |
| --- | --- | --- |
| `actionType` | `spec.type()`（注解缺省即 `OTHER`） | 入参（不带 `type` 的重载恒 `OTHER`） |
| `inSummary` | `(config.argsEnabled() \|\| spec.args()) ? Truncator.summary(inv.args(), spec.mask(), config.maxLength()) : null` | 恒 `null`（手动埋点不带入参） |
| `outSummary` | `(config.outEnabled() \|\| spec.out()) && businessFailure == null ? Truncator.out(inv.returnValue(), config.outMaxLength()) : null` | 恒 `null`（与 `inSummary` 对称） |
| `terminal` | `EventFactory.builder(rt)` 预填：`SafeInvoker.supplyObject(rt.terminalSupplier(), "terminal")` | 同左（同一预填点） |
| `access` | `EventFactory.builder(rt)` 预填：`SafeInvoker.supplyObject(rt.accessSupplier(), "access")` | 同左（同一预填点） |
| `access.entry` | 预填时过 `limitEntry(access, config.maxLength())`：`entry == null` 保持 `null`；摘要上限 `> 0` 时按 `Truncator#truncate(entry, maxLength)` 截断；上限 `<= 0` 时 `entry` 归一为 `null`（`access` 对象与 `channel` 保留，**不出现** `[args omitted]`） | 同左——两条路径同一规则，都在 `EventFactory.builder(rt)` 内截断 |
| `serverInstance` | `config.instance()`（启动期快照，运行期不重读） | 同左 |
| `extensions` | 空 map | 仅 `record(action, type, desc, target, extensions)` 接收（`null` → 空 map）；其余重载空 map |

补充口径：

1. **采集时机不破**：`inv.returnValue()` 与 `inv.args()` 同在 `proceed()` 之后就绪，故 `outSummary` 与 `inSummary` 同在 `finally` 内取值；`out` 关闭时**不得先算再清空**（`AC-48` 的 `SECRET-OUT-XYZ` 断言依赖此点）。
2. **业务失败即 `null`**：`businessFailure != null` 时 `outSummary` 恒 `null`（不记异常路径的返回值 = 不存在返回值）。
3. **构造走两级**：`EventFactory.builder(rt)` 预填 7 个来源类要素（`module` → `ActionInfo`、`serverInstance` → `Source`、`actorId` / `actorName` → `Actor`、`traceId` → `Identity`、`terminal` / `access` → `Source`，另含 `occurredAt = Clock.epochMillis()` 的缺省值 → `Identity`），`Builder` 的链式方法补动作与结果，`build()` 是**唯一 7 参调用点**（零位置对齐，见 §3.4.1-1 / §3.4.8）；两条路径只在链上填各自字段，不重复取值规则。
4. `SafeInvoker` 定义 `public static <T> T supplyObject(Supplier<T> supplier, String label)`：`supplier == null` → `null`（不记日志）；取值异常 → 吞掉 + **恰一条** `warn`（文案含 `label`，如 `terminal`）+ 返回 `null`。另有 `supply(Supplier<String>)`（空白归一 `null`）用于 `traceId` / `serverInstance`。
5. **截断边界（R-01 / `AC-45` 裁定口径）**：
   - `Terminal` 的 **7 个子项一律不截断**（`userAgent` / `browserVersion` 等原样保留，截断会破坏「同一终端」的归并）；此为**已知限制**，由注入侧控制长度（PRD 非目标：不内置 UA 解析、不做请求级缓存）。
   - `Access.entry` **参与截断**：摘要上限（`config.maxLength()`，默认 512）`> 0` 时按 `Truncator#truncate` 截断到该上限；上限 `<= 0` 时 `entry` 归一为 `null`（**不得**出现 `[args omitted]` 这类入参专用占位符，也不得截成空串）；`entry` 为 `null` 时保持 `null`。超长截断不抛错、不影响业务返回值。
   - `Access.channel` 为闭集枚举，**不参与截断**（`code()` 恒短且稳定）。
   - 三处规则共用 `Truncator`（`#truncate` / `#out`），**截断与脱敏只在 `Truncator` 定义**（`G-08` 判据）；`EventFactory#limitEntry` 只做「取上限 + 调 `truncate`」的编排，不复制截断逻辑。
   - 进入 `toString()` 时 `channel` 用 `code()`、`entry` 用截断后的原文、`terminal` 用原值。

#### 3.4.5 配置与装配（`audit.*` 键面见 §4）

| 项 | 定稿 |
| --- | --- |
| `audit.out.enabled` / `audit.out.max-length` / `audit.instance` / `audit.client.enabled` | 键面、默认值与校验见 §4（`out.*` 与 `args.*` 同构；`client.enabled` 不是模块配置键，R-08） |
| `AuditConfig` 访问器 | `enabled()` / `failFast()` / `argsEnabled()` / `maxLength()` / `outEnabled()` / `outMaxLength()` / `module()` / `instance()` / `scanPackages()` / `scanClasses()`（与 §4 的 10 个键名常量一一对应） |
| `AuditAnnotations` | `of(Method)` 返回 `@Audit` 注解本身（未标注为 `null`），注解读取唯一入口；不建属性快照类 |
| `EventFactory.Builder` | 事件构造链：`builder(rt)` 预填来源类要素，链上补动作与结果（纪律见 §3.4.1，签名见下） |
| `AuditRuntime` | 7 参构造器 `(config, sink, actorProvider, judge, traceIdSupplier, terminalSupplier, accessSupplier)` + 对应 7 个访问器 |
| `AuditPlugin` | 三个注入点 `setTraceIdSupplier` / `setTerminalSupplier(Supplier<AuditEvent.Terminal>)` / `setAccessSupplier(Supplier<AuditEvent.Access>)`；装配期把三者传进 `AuditRuntime` |
| 注入点默认值 | 未注入的 supplier 字段就是 `null`（不归一为空对象、不换成「返回 null 的 supplier」的空实现） |

`EventFactory` 的唯一公共入口与其内部构造链（`internal` 非承诺 API，`Builder` 为嵌套类，不新增文件）：

```java
public final class EventFactory {

    /** 以运行期快照预填来源类字段，返回待补动作与结果的事件构造器。 */
    public static Builder builder(AuditRuntime rt);

    public static final class Builder {

        /** 链式：动作码 + 动作类型 + 描述（desc 空白归一为 null，全模块唯一归一落点）。 */
        public Builder action(String code, AuditEvent.ActionType type, String desc);

        public Builder target(String target);

        /** 入参摘要（`inSummary`）。 */
        public Builder inSummary(String inSummary);

        /** 返回值摘要（`outSummary`）。 */
        public Builder out(String outSummary);

        public Builder extensions(java.util.Map<String, String> extensions);

        /** 缺省取 builder(rt) 创建时刻（Clock.epochMillis()）；注解路径显式传动作开始时刻。 */
        public Builder occurredAt(long occurredAt);

        /** 缺省 0。 */
        public Builder elapsed(long elapsedMillis);

        /** 缺省 SUCCESS。 */
        public Builder result(AuditEvent.Result result);

        public Builder error(String errorCode, String errorMessage);

        /** @return 已构造完成的事件；eventId 在此生成 */
        public AuditEvent build();
    }
}
```

预填要素与取值规则只此一处：`module = config.module()`、`serverInstance = config.instance()`、`actorId = SafeInvoker.actorId(rt)`、`actorName = actorId == null ? null : SafeInvoker.actorName(rt)`、`traceId = SafeInvoker.supply(rt.traceIdSupplier())`、`terminal = SafeInvoker.supplyObject(rt.terminalSupplier(), "terminal")`、`access = limitEntry(SafeInvoker.supplyObject(rt.accessSupplier(), "access"), config.maxLength())`、`occurredAt = Clock.epochMillis()`；`elapsedMillis` 缺省 `0`、`result` 缺省 `SUCCESS`、`extensions` 缺省 `null`（由 `AuditEvent` 构造器归一为空 map）。

`build()` 的定稿形态（**7 个具名对象，零位置对齐**）：

```java
public AuditEvent build() {
    return new AuditEvent(
            new AuditEvent.Identity(EventIds.next(), occurredAt, traceId),
            new AuditEvent.Actor(actorId, actorName),
            new AuditEvent.ActionInfo(action, actionType, module, desc, target),
            new AuditEvent.Source(terminal, access, serverInstance),
            new AuditEvent.Outcome(result, errorCode, errorMessage, elapsedMillis),
            new AuditEvent.Params(inSummary, outSummary),
            extensions);
}
```

`Builder` 的字段清单（与 `AuditEvent` 的 7 字段**不同**：Builder 按 20 要素逐项持有可变状态，组装在 `build()` 一次完成）：`module` / `serverInstance` / `actorId` / `actorName` / `traceId` / `terminal` / `access`（7 个构造期 final 预填）、`occurredAt` / `action` / `actionType` / `desc` / `target` / `inSummary` / `outSummary` / `result`（缺省 `SUCCESS`）/ `errorCode` / `errorMessage` / `elapsedMillis` / `extensions`（12 个可变链上项）。Builder **不持有分组对象**，分组只在 `build()` 末尾一次性成型。

#### 3.4.6 门禁判据对照（G-01 ~ G-15）

7 字段 / 20 要素模型全部落在 `G-01` ~ `G-15` 的既有判据之内（`G-01` / `G-02` 为集合等值断言，`G-08` / `G-09` / `G-15` 为定义点断言），门禁不为它新增条款；逐条判据见 §10。

#### 3.4.7 测试视角的字段契约

| 项 | 约定 |
| --- | --- |
| 字段与访问器断言 | 反射取到 **7** 个实例字段（`identity` / `actor` / `actionInfo` / `source` / `outcome` / `params` / `extensions`，顺序即契约顺序），全 `final`、非 `static`、无 setter、不覆写 `equals` / `hashCode`；`get` 前缀零参非静态方法 **26** 个 = **20 个扁平委托 getter** + **6 个分组访问器**；20 个扁平 getter 的名字、参数个数、返回类型与分组前**逐项相同**（`getAction()` 仍返回 `String`、`getResult()` 仍返回 `Result`）；不设 `getClient()` |
| 构造断言 | 只有 **7 参**构造器；`eventId` / `action` 空白、`actionType` / `result` 为 `null` 抛 `IllegalArgumentException`（消息逐字不变）；6 个分组对象为 `null` 抛 `IllegalArgumentException`；`extensions` 传 `null` 得空 map、写操作抛 `UnsupportedOperationException`、外部改原 map 不影响事件 |
| 委托一致性 | 同一事件上 `getXxx()` 与 `getGroup().getXxx()` 必须返回同一值（同一引用或同一 `long`）；20 个扁平 getter 无独立存储，只读分组对象 |
| `toString` 断言 | 含 `eventId` 与 `action`；`inSummary` / `outSummary` 为 `null` 时不出现原文（`SECRET-XYZ` / `SECRET-OUT-XYZ`）；`extensions` 为空时渲染 `{}`；不出现任何分组段名（`Identity{` / `Actor{` / `ActionInfo{` / `Source{` / `Outcome{` / `Params{`） |
| 告警计数 | 「恰一条 `warn`」用 `support/RecordingLogFactory#count("warn")` 断言，不抓标准输出 |
| 枚举码值快照 | `ActionTypeContractTest#codeValuesAreSnapshotLocked` 用字面量数组逐字锁定 21 个 `code()` 值（`Result` 2 / `ActionType` 11 / `Channel` 8）与 3 个枚举的常量总数，防重命名常量静默改落库码 |
| 装快照 | `support/AuditTestSupport.runtime(sink, actor, judge, trace, terminal, access, 配置键值对...)` 提供 **6 个可空槽位**（对应 `AuditRuntime` 的 7 参构造器），不提供参数个数不同的兼容重载：调用点必须显式给出 `terminal` / `access` 槽位 |

#### 3.4.8 7 分类分组（值对象）与构造形态

**目标树**（顺序即字段顺序、即构造器参数顺序、即分组访问器顺序）：

```
AuditEvent
├─ 标识/时间  Identity   (eventId, occurredAt, traceId)
├─ 主体      Actor      (actorId, actorName)
├─ 动作      ActionInfo (action, actionType, module, desc, target)
├─ 来源      Source     (terminal, access, serverInstance)
├─ 结果      Outcome    (result, errorCode, errorMessage, elapsedMillis)
├─ 参数      Params     (inSummary, outSummary)
└─ 兜底      extensions (Map<String, String>，平铺不装箱)
```

| 决策 | 定稿 | 理由 |
| --- | --- | --- |
| 动作分组类型名 | **`ActionInfo`**，访问器 `getActionInfo()` | 扁平 `getAction()` 必须保持返回业务码 `String`（demo `EventFeed` 与既有断言在用）。取名 `Action` 会与 `getAction():String` 语义撞车，也与框架 `cn.aifei.aop.Action` 同名易混 |
| 其余分组名 | `Identity` / `Actor` / `Source` / `Outcome` / `Params` 照用 | 全部是 `AuditEvent` 的嵌套类型，永远以 `AuditEvent.Xxx` 限定出现；根包顶层类型被 `G-01` 锁死为 4 个、import 受 `G-12` 约束，`javax.xml.transform.Source` / `java.security.Identity` 这类同名类型不会被引入。`Params` 装载两个**摘要**而非原始参数，**保持 `Params`**（改名牵动构造器与文档三处，无实质收益），承载 `inSummary` / `outSummary` 见 §3.1.2 字段表 |
| 装箱粒度 | 6 个值对象 + `extensions` 平铺 | `extensions` 是「未知键」兜底槽位，装箱后与已知语义共用访问器命名（见 §3.1.2 口径澄清） |
| 存储与委托 | `AuditEvent` 只存 7 个字段，20 个扁平 getter 全部**委托**到分组对象 | 单一存储点，不存在「分组与扁平字段各存一份」的漂移风险；分组不可变，委托读到的值与构造时一致 |
| 分组对象能力 | 只读：`private final` 字段 + 构造器 + getter + `toString` | 叶子类型，不再嵌类型、不带 Builder、不覆写 `equals` / `hashCode`、不提供「全空」常量（空态用 `null`） |

**`toString()` 的委托口径**：分组对象各自有 `toString()`（仅供单组调试），`AuditEvent#toString()` **不使用**它——事件文本按 §3.1.2 的 20 段扁平拼装，从各分组 getter 取原值。

**错序风险的裁决**：原 20 参的错序风险集中在 `EventFactory.Builder#build` 的 20 个位置实参（相邻同类型段 `module` / `desc` / `actorId` / `actorName` / `target` / `inSummary` / `outSummary` 连续 7 个 `String`，错一位编译器无感）。改为 7 参后跨组错序被类型系统挡住（`Identity` 不会落进 `Source` 位置），组内错序仍可能（`ActionInfo` 的 `module` / `desc` / `target` 连续 3 个 `String`）。**结论：不是「消除」，是把 20 位线性对齐拆成 1 次 7 位跨类型对齐 + 6 次 ≤5 位组内对齐，跨组错误编译期即红**；防线仍是「`build()` 唯一构造点」+「逐字段取不同值的 getter 断言」（§3.4.7 委托一致性断言），不据此放宽测试。

**「行数换概念数」的取舍与边界**：

- `AuditEvent.java` 从约 540 行涨到约 860 行（实测 858 行；+6 个值对象的字段 / 构造器 / getter / `toString` 样板，约 +320 行），换来 6 个有名字的概念：`Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params`，以及「构造器 7 参、跨组错序编译期可查」。
- **边界（不做的事）**：① 不为分组再拆子分组（叶子到底，禁止 `ActionInfo.Subject` 这类二层结构）；② 不给分组加 Builder / `with*` / 静态工厂 / `equals`（事件是流水记录，无等价语义）；③ 不把 `extensions` 装箱；④ 不引入 `Optional` / `Objects.requireNonNull`（`Optional` 会改变 20 个 getter 的返回类型，破坏兼容；`requireNonNull` 的消息文本不含字段名，破坏既有断言）；⑤ 不因分组而新增门禁条款或放宽任何既有条款。
- 若后续 `AuditEvent.java` 继续膨胀到影响可读性，**允许**的下一步是把 6 个值对象抽到 `internal` 包（`G-01` 只约束根包），它们将变为非承诺 API 并从公共面消失——属另一次决策。

---

## 4. 配置键与校验（`audit.*`）

唯一定义点：`internal.AuditConfig`（键名常量、默认值常量、解析与校验）。其它类不得硬编码键名字面量。

| 键 | 类型 | 默认 | 合法值 | 非法判定 | 错误消息（含键名与原值） |
| --- | --- | --- | --- | --- | --- |
| `audit.enabled` | boolean | `true` | `true` / `false`（大小写不敏感，去空白） | 其它 | `audit.enabled 取值非法: 'yes'（只接受 true / false）` |
| `audit.fail-fast` | boolean | `false` | 同上 | 其它 | `audit.fail-fast 取值非法: '1'（只接受 true / false）` |
| `audit.args.enabled` | boolean | `false` | 同上 | 其它 | `audit.args.enabled 取值非法: 'on'（只接受 true / false）` |
| `audit.args.max-length` | int | `512` | `>= 0` | 非整数 / 负数 | `audit.args.max-length 取值非法: '-1'（要求 >= 0）` |
| `audit.out.enabled` | boolean | `false` | 同上 | 其它 | `audit.out.enabled 取值非法: 'on'（只接受 true / false）` |
| `audit.out.max-length` | int | `512` | `>= 0` | 非整数 / 负数 | `audit.out.max-length 取值非法: '-1'（要求 >= 0）` |
| `audit.module` | String | 空（→ `null`） | 任意，去空白；空串归一为 `null` | 无 | — |
| `audit.instance` | String | 本机主机名 | 任意，去空白；空串归一为「未配置」并取 `InetAddress.getLocalHost().getHostName()`（JVM 内只解析一次），解析不到才为 `null`；自由文本，任何取值都不构成启动失败 | 无 | — |
| `audit.scan.packages` | String | 无 | 逗号分隔、每项非空 | 含空项 | `audit.scan.packages 取值非法: 'a..b,,'（每项须为非空包名）` |
| `audit.scan.classes` | String | 无 | 逗号分隔全限定类名、每项非空 | 含空项 / 类加载失败 | `audit.scan.classes 取值非法: 'com..Foo'（每项须为全限定类名）` |

补充：

1. **扫描范围必填**：`audit.scan.packages` / `audit.scan.classes` / `addScanPackages` / `addScanClasses` 合并去重后必须非空，否则 `AuditException("未提供注解扫描范围：请配置 audit.scan.packages 或 audit.scan.classes，或调用 AuditPlugin#addScanPackages / addScanClasses")`。
2. `audit.enabled=false`：**仍解析并校验全部已出现的键**（配置写错照样启动失败，一致性优先），但**不装运行期快照**（关闭后不采集：注解路径直接放行，手动埋点抛「插件未启动或已停止」）。
3. `audit.spi.*` 类名反射配置**不提供**：SPI 只在 `start()` 期按类型从容器探测，运行期不重读。
4. 键缺省（未配置）一律取默认值，不报错；键存在但空白视同缺省。
5. 校验顺序固定：`enabled` → `fail-fast` → `args.enabled` → `args.max-length` → `out.enabled` → `out.max-length` → `module` → `instance` → `scan.packages` → `scan.classes` → 扫描范围非空 → 注解扫描校验。顺序即错误优先级，便于稳定断言。
6. `audit.client.enabled` 不是模块的配置键（R-08）：**既不识别也不校验**——出现即按「未知键」忽略（不导致启动失败，`AC-34`）。实现中不保留该键名常量。
7. `audit.out.*` 与 `audit.args.*` 两族同构，但**上限各自独立**（`out` 用 `audit.out.max-length`）。

**校验分两段：配置语法段与扫描段**：

| 阶段 | 落点 | 判据 | 失败表现 |
| --- | --- | --- | --- |
| ① 配置语法段 | `internal/AuditConfig#parse`（`AuditPlugin#start()` 第一段） | 布尔取值合法、非负整数逐字符合法、逗号项非空、`module` 去空白归一 | `AuditException`，消息含**键名 + 原值 + 规则** |
| ② 扫描段 | `internal/AuditScanner#validate`（`start()` 第二段，语法段通过后） | 扫描范围非空 → `audit.scan.classes` 逐项 `Class.forName` → 范围内方法的空 `action` 校验 | `configInvalid(SCAN_CLASSES_KEY, 类名, ...)` / `scanRangeMissing()` / `emptyAction(签名)` |

因此 `audit.scan.classes` 的「**类加载失败在扫描段报 `configInvalid`**」口径：类名格式合法但 classpath 上不存在时，仍在 `start()` 内、仍在快照安装之前，故 `AC-19` / `AC-29` 的「启动失败 + 无残留态」成立；两段的键名与原值都进消息，`AC-19` 的断言不受影响。

---

## 5. 包结构、内部类型与唯一定义点

### 5.1 包结构

```
cn.hg.aifei.audit             根包：Audit / AuditEvent(+Result/ActionType/Channel/Terminal/Access/Identity/Actor/ActionInfo/Source/Outcome/Params) / AuditKit / AuditException
cn.hg.aifei.audit.spi         AuditSink / AuditActorProvider / AuditResultJudge
cn.hg.aifei.audit.aifei       AuditPlugin / AuditInterceptor        （接入层，cn.aifei.* 允许）
cn.hg.aifei.audit.internal    （非承诺 API，见 §5.2）
```

### 5.2 `internal` 类型清单与职责（15 个，含 2 个端口）

> **可见性**：`internal` 全部类型为 `public`（根包与接入包同 `internal` 跨包，`package-private` 不可见，属编译必需）。`internal` 属**非承诺 API**：README / AGENTS 必须声明「消费方不得引用 `internal.*`，模块不保证其兼容性」；`G-01` / `G-02` 只约束根包与 `spi` 包，`internal` 不计入。
>
> **框架零引用**：`internal` 全部类型**零 `cn.aifei.*`**，唯一例外为 `SafeInvoker` 的 `cn.aifei.log.Log`（§5.5）。需要框架能力的两处一律经**端口接口**由 `aifei` 包注入实现：`AuditInvocation`（调用现场，独立文件）与 `AuditSpi.Environment`（容器查找 + 包扫描，内嵌于 `AuditSpi`，只因仅 `AuditSpi` / `AuditPlugin` 使用）。

| 类型 | 职责（唯一） | 关键方法签名（内部） |
| --- | --- | --- |
| `AuditConfig` | 配置域常量、默认值、解析与校验 | `static AuditConfig parse(Properties props)`；`boolean enabled()` / `failFast()` / `argsEnabled()` / `int maxLength()` / `boolean outEnabled()` / `int outMaxLength()` / `String module()` / `String instance()` / `List<String> scanPackages()` / `List<String> scanClasses()` |
| `AuditErrors` | **全部错误消息文本**（键名 + 原值、扫描范围、空 action、未启动） | `static AuditException configInvalid(String key, String raw, String rule)` / `scanRangeMissing()` / `emptyAction(String signature)` / `notStarted()` |
| `Clock` | 时钟采样唯一（发生时刻 / 单调耗时） | `static long epochMillis()` / `static long startNanos()` / `static long elapsedMillis(long startNanos)` |
| `EventIds` | 事件号生成唯一 | `static String next()`（`UUID` 去横线，32 位十六进制） |
| `Truncator` | **脱敏与截断唯一实现**（args 与 out 共用 `truncate`） | `static String summary(Object[] args, int[] mask, int maxLength)`；`static String out(Object value, int maxLength)`；`static String truncate(String text, int maxLength)` |
| `SafeInvoker` | **运行期 / 装配期失败隔离唯一实现 + 模块日志唯一写入点** | `static void deliver(AuditRuntime rt, AuditEvent event, boolean businessFailed)`；`static AuditEvent capture(Supplier<AuditEvent> builder)`；`static String actorId(AuditRuntime rt)` / `actorName(...)`；`static boolean judge(AuditResultJudge judge, String action, Object returnValue)`；`static String supply(Supplier<String> supplier)`；`static <T> T supplyObject(Supplier<T> supplier, String label)`；`static Class<?> loadClass(String className)`；`static String localHostName()`；`static void warn(String message)`；`private static Log log()` |
| `AuditSpi` | 启动期从容器探测 SPI（异常即未装配）；容器访问全部经内嵌 `Environment` 端口，本类**零 `cn.aifei.*`** | `static AuditSink sink(Environment env)` / `actorProvider(Environment env)` / `judge(Environment env)`；`public interface Environment { <T> T lookup(Class<T> type); Set<Class<?>> scan(String packageName); }`（`lookup` 取不到须抛，由本类捕获；`scan` 空包返回空集合） |
| `AuditAnnotations` | **注解属性读取唯一** | `static Audit of(Method method)`：返回 `@Audit` 注解本身（JDK 注解代理不可变，`mask()` 每次返回新数组），未标注返回 `null` |
| `AuditScanner` | 扫描范围展开 + 空 `action` 校验；包扫描经 `AuditSpi.Environment` 端口，本类**零 `cn.aifei.*`** | `static void validate(AuditConfig config, List<String> extraPackages, List<Class<?>> extraClasses, AuditSpi.Environment env)` |
| `AuditInvocation` | **调用现场端口**（非承诺 API）：`aifei/AuditInterceptor` 用匿名适配器把框架 `Invocation` 转成本接口，`internal` 只认本接口 | `Method method()`；`void proceed() throws Exception`；`Object[] args()`（`proceed()` 之后才就绪）；`Object returnValue()` |
| `EventFactory` | **事件构造唯一**：`builder(AuditRuntime)` 预填来源类要素，内嵌 `Builder` 链式补动作与结果，`Builder#build` 是全模块唯一 7 参构造调用点（组装 6 个分组对象 + `extensions`）；`limitEntry` 亦在此（入口截断编排） | `static Builder builder(AuditRuntime rt)`；`Builder` 的方法见 §3.4.5 |
| `ResultPolicy` | **成败判定兜底唯一** | `static AuditEvent.Result resolve(Throwable businessFailure, Object returnValue, String action, AuditResultJudge judge)` |
| `AuditRuntime` | 运行期不可变快照 | 构造器收 `AuditConfig` + **6** 个可空契约；`AuditConfig config()` / `AuditSink sink()` / `AuditActorProvider actorProvider()` / `AuditResultJudge judge()` / `Supplier<String> traceIdSupplier()` / `Supplier<AuditEvent.Terminal> terminalSupplier()` / `Supplier<AuditEvent.Access> accessSupplier()` |
| `AuditHolder` | 运行期状态唯一持有者（`volatile` 快照） | `static void install(AuditRuntime rt)` / `static void clear()` / `static AuditRuntime snapshot()` |
| `AuditCollector` | **采集编排唯一入口**（注解路径 + 手动埋点共用）；注解路径只收 `AuditInvocation` 端口，**零 `cn.aifei.*`** | `static void intercept(AuditInvocation inv) throws Exception`；`static void manual(String action, AuditEvent.ActionType actionType, String desc, String target, AuditEvent.Result result, String errorCode, String errorMessage, Map<String, String> extensions)` |

### 5.3 唯一定义点清单

| 需求要求「只有一处定义」的项 | 唯一实现位置 | 其它位置被禁止的证据 |
| --- | --- | --- |
| 事件构造 | `internal/EventFactory.Builder#build` | `AuditEvent` 只做字段直赋、委托 getter 与 `toString`；6 个分组值对象只做「校验 + 直赋」；`AuditCollector` 不 new 事件；`new AuditEvent(` 只在 `EventFactory` 出现（唯一 7 参调用点） |
| 脱敏与截断 | `internal/Truncator#summary` / `#out` / `#truncate` | 全 main 源码只有本文件出现 `length() >` 与 `substring(`（G-08）；`out` 与 `summary` 共用同一个 `truncate`，不得复制实现 |
| 成败判定兜底 | `internal/ResultPolicy#resolve` | judge 的**调用**在 `SafeInvoker#judge`，兜底判断只在本类 |
| 失败隔离 `catch` | `internal/SafeInvoker`（运行期）+ `internal/AuditSpi`（启动期探测）+ `internal/AuditCollector#intercept`（业务异常观察，必 rethrow） | 其它 main 源码零 `catch (`（G-09） |
| 事件号生成 | `internal/EventIds#next` | `UUID` 只在本文件出现（G-15） |
| 耗时采样 | `internal/Clock` | `System.nanoTime` / `System.currentTimeMillis` 只在 `Clock.java`（G-15） |
| 配置域常量与默认值 | `internal/AuditConfig` | 其它类不出现 `"audit.` 字面量（`G-15` 判据 ③） |
| 注解属性读取 | `internal/AuditAnnotations#of` | 其它类不出现 `Audit.class` 的 `getAnnotation` 调用（`G-15` 判据 ④） |

### 5.4 `G-08` / `G-09` 方法级白名单（门禁判据，逐条定稿）

**G-08（脱敏与截断唯一定义点）** — 判据：

1. `src/main/java` 中同时出现 `length() >` **与** `substring(` 的文件，只能是 `internal/Truncator.java`；
2. `length() >` 与 `substring(` 各自都只在 `internal/Truncator.java` 出现（两条独立断言，避免"同文件但方法分散"）；
3. `internal/Truncator.java` 存在且包含 `static String summary(` 与 `static String truncate(`；
4. 索引剔除标志 `<masked>` 常量只在 `Truncator` 定义（断言字符串 `"<masked>"` 只在 Truncator.java 出现）。

**G-09（失败隔离 `catch` 白名单，按「文件 + 语义」三档）** — 判据：

| 文件 | 允许的 `catch` | 语义 |
| --- | --- | --- |
| `internal/SafeInvoker.java` | 全部方法：`deliver` / `capture` / `actorId` / `actorName` / `judge` / `supply` / `supplyObject` / `loadClass` / `localHostName` / `warn` / `log`（完整清单） | 运行期与装配期隔离的唯一落点：吞异常 + 记一条模块日志（`capture` 隔离模块内部缺陷，`loadClass` 隔离扫描类加载，`localHostName` 隔离本机主机名解析（`audit.instance` 缺省值），`supplyObject` 隔离 `terminal` / `access` 注入取值，`warn` 供 `AuditPlugin` 启动告警，`log` 惰性获取） |
| `internal/AuditSpi.java` | 仅 `sink()` / `actorProvider()` / `judge()` | 启动期探测：容器异常 = 未装配 |
| `internal/AuditCollector.java` | 仅 `intercept(...)` | 观察业务异常以生成失败事件，**必须 rethrow** |

可执行断言（三条）：

1. `src/main/java` 中出现 `catch (` 的文件必须属于上表三个路径，其余文件命中即失败；
2. `internal/AuditCollector.java` 内每个 `catch` 块必须在 200 字符内出现 `throw`（正则 `catch\s*\([^)]*\)\s*\{[^}]{0,200}?throw`，`DOTALL`），否则失败 —— 防止"catch 后静默继续"；
3. 根包 / `spi` 包 / `aifei` 包**零** `catch (`。

### 5.5 `G-03` 白名单（`cn.aifei.*` 允许出现的 `internal` 点，逐条登记）

| 文件 | 允许的框架类型 | 允许的方法 / 出现位置 | 用途 |
| --- | --- | --- | --- |
| `internal/SafeInvoker.java` | `cn.aifei.log.Log` | 仅 `private static Log log()`（`cn.aifei.log.` 只允许出现在该文件的 `import` 行，正文经 `Log` 类型名间接使用） | 模块日志唯一写入点（惰性获取 + 获取失败隔离） |

除此之外：`internal` 其余 **14** 个类型**零** `cn.aifei.*`（`Environment` 为 `AuditSpi` 的内嵌接口，随其宿主文件一并计入）；`cn.aifei.*` 仅允许出现在 `aifei` 包（`Plugin` / `Prop` / `Interceptor` / `Invocation` / `Aop` / `Scanner` 等）。

**本表不含任何"其它 internal 类型"的开口**：三个曾经的框架引用点已收敛，能力经端口下沉到 `aifei` 包：

- `AuditCollector` ← `cn.aifei.aop.Invocation`：采集编排只依赖 `internal/AuditInvocation` 端口，适配器落 `aifei/AuditInterceptor`（匿名，`Invocation`→`AuditInvocation`）。
- `AuditSpi` ← `cn.aifei.aop.Aop`：探测经 `AuditSpi.Environment#lookup`，`try/catch` 仍留在 `internal/AuditSpi`，实现落 `aifei/AuditPlugin` 内的匿名 `Environment`。
- `AuditScanner` ← `cn.aifei.scanner.Scanner`：包扫描经 `AuditSpi.Environment#scan`，实现同上。

由此 `internal` 的框架引用面收敛为**一个文件、一个类型、一个方法**（`SafeInvoker#log`），与 PRD §3.10「非功能与门禁类验收标准」的例外条款逐字对应。

---

## 6. 三态状态机与半装配

### 6.1 状态模型

```mermaid
stateDiagram-v2
    [*] --> NotStarted
    NotStarted --> StartedNoSink: start() 合法 且 容器无 AuditSink
    NotStarted --> Started: start() 合法 且 容器有 AuditSink
    NotStarted --> NotStarted: start() 非法（配置 / 扫描 / 空 action）—— 不装快照
    Started --> Stopped: stop()
    StartedNoSink --> Stopped: stop()
    Stopped --> Started: 再次 start()
    Started --> Started: 重复 start() 幂等
    Stopped --> Stopped: 重复 stop() 幂等
```

状态承载：**唯一的 `AuditHolder.CURRENT`（`volatile AuditRuntime`）**

| 状态 | 快照 | 注解路径 | `AuditKit.record*` | 模块日志 |
| --- | --- | --- | --- | --- |
| ① 未启动 / `start()` 失败 / `enabled=false` | `null` | 直接 `inv.invoke()`，不采集、不抛 | 抛 `AuditException`（消息含「插件未启动或已停止」） | 不记（避免每次调用刷屏） |
| ② 已启动、容器无 sink | 非空且 `sink() == null` | 不构造事件、直接 `inv.invoke()` | 同左，静默返回 | `start()` 阶段**恰一条** `warn`；运行期不重复 |
| ③ 已停止 | `null` | 同 ① | 同 ① | 同 ① |

> 「①与③共用 `null`」：两者可观测行为逐条相同，无需区分内部状态。

### 6.2 `stop()` 后的行为落点

`stop()` 只做 `AuditHolder.clear()`：已注册的 `AuditInterceptor` 仍在路由链上，但读到的快照为 `null` → 走 ①（零采集）。因此**停止不需要重新 `routes.scan`**，`AC-18` 的"停止后注解路径不再产事件且业务方法不受影响"自然成立。

### 6.3 半装配清理清单（`start()` 失败时）

| 可能残留 | 本设计是否有残留面 | 处置 |
| --- | --- | --- |
| 静态运行期引用（快照） | **有** | `AuditHolder.install` 是 `start()` 的**最后一步**，之前的任何失败都不会写入；写入后无失败路径 |
| 容器注册对象 | **无** | 模块不向容器注册任何对象 |
| 注解索引 | **无** | 不建索引，只有调用期反射读注解 |
| 插件内部标志 | **有** | `started` 只在全部校验与安装成功后置 `true` |
| 已建连接 / 线程 | **无** | 零线程、零连接 |

结论：失败后状态与"从未启动"完全等价，再次以合法配置 `start()` 可正常工作（`AC-19` / `AC-29` 的后半段）。

---

## 7. 采集链路

### 7.1 注解路径（`AC-01`/`02`/`03`/`21`）

```mermaid
sequenceDiagram
    participant Caller as 调用方
    participant AI as AuditInterceptor
    participant AC as AuditCollector
    participant Biz as 业务方法
    participant SV as SafeInvoker
    participant Sink as AuditSink

    Caller->>AI: 方法调用（AOP 代理）
    AI->>AC: intercept(inv)
    AC->>AC: AuditAnnotations.of(inv.getMethod())
    alt 未标注 @Audit
        AC->>Biz: inv.invoke()（零采集路径）
        Biz-->>Caller: 返回值 / 异常
    else 快照为 null 或无 sink
        AC->>Biz: inv.invoke()（不构造事件）
        Biz-->>Caller: 返回值 / 异常
    else 正常采集
        AC->>AC: Clock.startNanos() 采样开始时刻
        AC->>Biz: inv.invoke()
        alt 业务抛异常
            Biz-->>AC: Throwable t（记录后原样 rethrow）
        else 正常返回
            Biz-->>AC: returnValue
        end
        Note over AC: finally：此刻 getArgs() 与 returnValue() 均已就绪
        AC->>AC: Truncator.summary(args, mask, maxLength)
        AC->>AC: Truncator.out(returnValue, outMaxLength)（out 开启且业务成功）
        AC->>SV: actorId / actorName（隔离）
        AC->>SV: traceId / terminal / access supplier（隔离；未注入为 null）
        AC->>AC: ResultPolicy.resolve(+ judge)
        AC->>AC: EventFactory.builder(rt).action(..).inSummary(..).out(..).result(..).build()   ← 7 参 / 20 要素
        AC->>SV: deliver(rt, event, businessFailed)
        SV->>Sink: accept(event)
        alt sink 抛异常 且 fail-fast 且 业务成功
            SV-->>Caller: 上抛 sink 异常（AC-17a）
        else 其余
            SV->>SV: 吞掉 + 记一条 warn（AC-16 / AC-17b）
        end
    end
```

`AuditInterceptor#intercept` 的**唯一实现形态**（伪码，用于约束实现顺序；接入层为薄适配）：

```java
@Override
public void intercept(final Invocation inv) throws Exception {
    // 只做字段搬运：零逻辑判断、零 catch（G-09 判据 3）
    AuditCollector.intercept(new AuditInvocation() {
        public Method method()        { return inv.getMethod(); }
        public void proceed() throws Exception { inv.invoke(); }
        public Object[] args()        { return inv.getArgs(); }        // proceed() 之后才就绪
        public Object returnValue()   { return inv.getReturnValue(); }
    });
}
```

`AuditCollector#intercept` 的关键结构（只认 `AuditInvocation` 端口，零 `cn.aifei.*`）：先 `AuditAnnotations.of(inv.method())` 取注解、`AuditHolder.snapshot()` 取快照；`spec == null || rt == null || rt.sink() == null` 时直接 `inv.proceed()` 返回（零采集路径）；否则采样 `start = Clock.startNanos()` 与 `occurredAt = Clock.epochMillis()`，`try { inv.proceed(); } catch (Throwable businessFailure) { record(rt, spec, inv, occurredAt, start, businessFailure); throw businessFailure; }`，正常返回后同样调用 `record(..., null)`——`catch` 仅观察、记录后必须 rethrow（`AC-03` `assertSame`），采集点因此在 `proceed()` 返回之后（`args` 与 `returnValue` 此时均已就绪）。

`build(...)` 在链上只填本路径独有的字段，来源类字段全部由 `builder(rt)` 预填：

```java
EventFactory.builder(rt)
        .action(spec.action(), spec.type(), spec.desc())
        .inSummary(inSummary)
        .out(outSummary)
        .occurredAt(occurredAt)
        .elapsed(Clock.elapsedMillis(startNanos))
        .result(result)
        .error(ResultPolicy.errorCode(businessFailure, result),
               businessFailure == null ? null : businessFailure.getMessage())
        .build();
```

> 精确重抛的编译前提：`AuditInvocation#proceed()` 声明 `throws Exception`，与框架 `Invocation#invoke()` 同形，故 `catch (Throwable t) { throw t; }` 在 `-source 8 -target 8` 下编译通过。

`deliver(...)` 内部顺序（**顺序断言点，AC-17a**）：

```
1. 计算 inSummary / outSummary / result（以及 elapsed 采样）
2. EventFactory.builder(rt) 预填来源类要素 → 链上补动作与结果 → build()  ← 事件已构造完成（7 字段 / 20 要素）
3. SafeInvoker.deliver(...)    ← 事件已交给 sink（sink 内部先记录再抛的替身可证）
4. 若 sink 抛异常 且 fail-fast 且 业务未失败 → 上抛 sink 异常
```

### 7.2 为什么采集必须在 `finally`

AOP 路径的 `args` 只有在 `invoke()` 走完拦截器链后由 `Argument#getValue` 填充，故入参摘要与业务异常路径的采集都只能在 `finally` 内进行（此时 `args` 已就绪）；而 `finally` 中抛异常会**覆盖**正在传播的业务异常，故 `deliver` 只在 `businessFailed == false` 时才允许上抛 sink 异常（`AC-17b`）。

### 7.3 手动埋点路径（`AC-07`）

```mermaid
sequenceDiagram
    participant Biz as 业务代码（循环 / 回调）
    participant Kit as AuditKit
    participant AC as AuditCollector
    participant SV as SafeInvoker
    participant Sink as AuditSink

    Biz->>Kit: record(action, desc, target?)
    Kit->>Kit: 参数校验（action 空白 / error 为 null / type 为 null）
    Kit->>AC: manual(...)
    AC->>AC: AuditHolder.snapshot()
    alt 快照为 null
        AC-->>Biz: 抛 AuditException（含「插件未启动或已停止」）
    else 无 sink
        AC-->>Biz: 静默返回（三态②）
    else 正常
        AC->>AC: builder(rt) 预填 actor / traceId / terminal / access / module / instance / occurredAt
        AC->>AC: 链上补 action / target / extensions / result / error；elapsed 走缺省 0
        AC->>AC: outSummary 恒 null（手动埋点不携带返回值）
        AC->>AC: EventFactory.builder(rt)…build()
        AC->>SV: deliver(rt, event, false)
        SV->>Sink: accept(event)
    end
```

与注解路径的**共用面**：同一 `AuditEvent` 类型（7 字段 / 20 要素）、同一 `EventFactory`（同一 `builder(rt)` 预填点与同一 `build()` 组装点）、同一 `Truncator`、同一 `SafeInvoker`、同一 sink、同一 `fail-fast` 策略。

差异面（须在 README 写明）：① 入参摘要与返回值摘要恒空（手动埋点不接受入参值 / 无返回值）；② 耗时恒 `0`；③ 目标对象只能由调用方给出；④ 业务异常要由调用方自己 `catch` 后再埋（模块不替手动埋点捕获异常）；⑤ `actionType` 由显式重载给出，不带 `type` 的重载恒 `OTHER`（`R-03` 的手动埋点「只能显式声明」体现为这组重载，不做字符串推导）。

### 7.4 嵌套采集

被标注方法 A 调用被标注方法 B：B 的事件先交付（B 的 `finally` 先执行），A 的随后。不做去重、不建父子关系（非目标）。

---

## 8. 失败隔离矩阵落地

### 8.1 环节 × 两态（与 R-07 失败隔离矩阵逐格对应）

| 环节 | 异常时 `fail-fast=false`（默认） | 异常时 `fail-fast=true` | 实现位置 |
| --- | --- | --- | --- |
| `AuditSink#accept` | 吞 + `warn` 一条；业务返回值 / 异常不变（`AC-16`） | 业务**正常返回**：先交付、后上抛 sink 异常（`AC-17a`）；业务**已抛异常**：业务原异常优先，sink 异常吞 + `warn` 一条（`AC-17b`） | `SafeInvoker#deliver` |
| `AuditActorProvider` | 吞 + `warn`；操作人字段为 `null`，事件照出（`AC-11`） | **不受 `fail-fast` 影响**（恒不阻断） | `SafeInvoker#actorId/#actorName` |
| 注入值供应商（`traceId` / `terminal` / `access`） | 吞 + `warn`；对应字段为 `null`，事件照出（`AC-42`：`terminal` 为 `null` + 恰一条 warn） | 同上 | `SafeInvoker#supply` / `#supplyObject` |
| `AuditResultJudge` | 吞 + `warn`；退回「异常=失败 / 返回=成功」（`AC-12`） | 同上 | `SafeInvoker#judge` + `ResultPolicy` |
| 模块内部缺陷（事件构造 / 脱敏截断 / 时钟） | 吞 + `warn`，**不产事件**、业务不变 | 同左（`fail-fast` 只覆盖 sink 契约违约） | `SafeInvoker` 包裹后的 `deliver` |
| 业务方法自身异常 | 原样上抛（`AC-03` `assertSame`） | 同左 | `AuditCollector#intercept`（`throw t`） |

### 8.2 「先交付后上抛」的顺序断言点（`AC-17a`）

| 步骤 | 断言方式 |
| --- | --- |
| 事件已构造完成 | 测试 sink 的 `accept` 收到的 `event` 非 null、`event.getAction()` 等于注解值 |
| 已交付 sink | sink 替身「先写入收集列表，再抛 `RuntimeException`」→ 调用方捕获异常后断言收集列表 `size == 1` |
| 上抛的是 sink 异常本身 | `assertSame(sinkThrown, caught)` |

### 8.3 模块日志口径（`AC-09`/`11`/`12`/`16`/`17b` 的"恰一条"）

| 项 | 约定 |
| --- | --- |
| 通道 | `cn.aifei.log.Log`，**惰性获取**（`SafeInvoker#log`：首次调用时 `Log.get(SafeInvoker.class)`，缓存到 `volatile` 字段） |
| 获取失败 | `Log.get` 在应用未装配 `LogFactory` 时抛 `IllegalStateException`→ 吞掉，放弃本次日志，**不得**改用 `System.err`（G-10 禁止） |
| 计数口径 | 一次失败 = 一条 `warn`；同一失败不得在多处重复记（`terminal` / `access` 注入异常各记一条，不合并、不重复） |
| 级别 | 隔离类失败一律 `warn`；装配阶段"已启用但无 sink"也是 `warn` 一条 |
| 严禁 | `System.out` / `System.err` / `printStackTrace`（G-10）；任何日志绑定（G-11） |

---

## 9. SPI 装配与落点切换

### 9.1 探测语义

| 情形 | `Aop.get(type)` 结果 | 模块处理 |
| --- | --- | --- |
| 消费方已 `AopKit.get().addSingletonObject(MySink.class, ...)` 或以 `@Implement` 扫描注册 | 返回实例 | 采用 |
| 容器无该类型 | 抛 `RuntimeException` | `AuditSpi` 捕获 → 返回 `null` = 未装配（不启动失败） |
| 同类型注册两个实现 | 框架第二次注册即抛 `Singleton object already exists` | 消费方侧启动期就失败，模块无需检测 |

**模块不做"多实现检测"**（框架层不可表达），README 声明「同一时刻只能注册一个实现；需要按动作分发时由消费方在自己的 sink 内分发（P1）」。二次注册的错误由框架在注册那一刻抛出，早于 `AuditPlugin.start()`。

### 9.2 场景 4（落点切换）的定稿方案

| 方案 | 结论 | 理由 |
| --- | --- | --- |
| 模块提供 `audit.sink=xxx` 配置键 | **否** | 落点只经 `AuditSink`，且模块不做 SPI 类名反射配置 |
| 运行期重新向容器注册新 sink | **不可行** | 同类型二次注册直接被拒 |
| **消费方注册一个「可切换委托 sink」** | **采用** | 容器里始终只有一个 `AuditSink`（`SwitchableAuditSink`），内部 `volatile` 持有当前真实落点（内存 / 控制台 / mq），由 demo 的 HTTP 端点切换；模块零改动、零新 API |

---

## 10. 门禁实现方案（`ArchitectureBoundaryTest`）

扫描根：`src/main/java`（默认）、`src/test/java`（G-05 / G-06）、demo 目录（G-13）。测试须在**模块根目录**执行（`surefire` 的 `workingDirectory` 已固定为 `${project.basedir}`）。源码文本扫描前先剥离注释（复用 `aifei-http` 的状态机实现），避免版权头 / 注释误报。

| 编号 | 断言 | 扫描范围 | 判据（可机械执行） |
| --- | --- | --- | --- |
| `G-01` | 根包顶层 public 类型精确 = 4 | `src/main/java` 根包直接子文件 + 反射 | 文件名集合 `== {Audit.java, AuditEvent.java, AuditKit.java, AuditException.java}`；且四个类型 `Modifier.isPublic`；`AuditEvent.Result` 为嵌套枚举（断言 `AuditEvent.class.getDeclaredClasses()` 含 `Result` 且 `isEnum()`）。**嵌套类型不计入本断言**：`ActionType` / `Channel` / `Terminal` / `Access` 必须写进 `AuditEvent.java`，另建文件即红 |
| `G-02` | `spi` 顶层 public 类型精确 = 3 | `src/main/java/.../spi/` | 文件名集合 `== {AuditSink.java, AuditActorProvider.java, AuditResultJudge.java}` |
| `G-03` | `aifei` 包存在两构件；`cn.aifei.*` 只在该包与白名单 | `src/main/java` | 文件存在断言 + 文本扫描：`cn.aifei.` 出现在 `aifei/` 之外的文件必须**同时**满足「文件 == `internal/SafeInvoker.java`」且「该处 fqn 以 `cn.aifei.log.` 开头」；且白名单登记项**精确等于 1 条**（集合等值，多一条即失败，防"实现顺手扩名单"）。`cn.hg.aifei.audit.AuditEvent` 因 `hg.` 分隔**不匹配** `cn.aifei.` 前缀，`AuditEvent.Terminal` 引用不会被误判 |
| `G-04` | 零存储 | `src/main/java` | 文本含 `java.sql.` 即失败 |
| `G-05` | 零 `cn.aifei.vip.` | `src/main/java` + `src/test/java` | 文本含 `cn.aifei.vip.` 即失败 |
| `G-06` | 零生态模块引用 | `src/main/java` + `src/test/java` | 文本含 `cn.hg.aifei.satoken` / `.mq` / `.trace` / `.cache` / `.lock` / `.sentinel` / `.weixin` / `.oss` / `.job` / `.http` / `.id` / `.excel` / `.websocket` 任一即失败。`AuditEvent` 与 6 个分组值对象只引入 `String` / `long` / `Map` / 枚举与值对象，`Terminal` 的 IP / UA 只是字符串，**不引入 HTTP 客户端类型 / Servlet / 容器 API**（`AC-42` ②）；`java.net` 仅允许 `InetAddress`，且只出现在 `SafeInvoker#localHostName`（`audit.instance` 缺省取值，异常按 G-09 白名单就地隔离） |
| `G-07` | 零线程 / 线程池 / 定时器 | 仅 `src/main/java` | 文本含 `new Thread(` / `Executors.` / `ThreadPoolExecutor` / `ForkJoinPool` / `java.util.Timer` / `ScheduledExecutorService` 任一即失败 |
| `G-08` | 脱敏与截断唯一定义点 | 仅 `src/main/java` | §5.4 四条判据（`#out` 与 `#summary` 同在 `Truncator.java`，共用 `#truncate`）。分组值对象的校验只用 `trim().isEmpty()`，不触碰被禁字面量 |
| `G-09` | 失败隔离 `catch` 白名单 | 仅 `src/main/java` | §5.4 三条判据 |
| `G-10` | 零 `System.out` / `System.err` / `printStackTrace` | 仅 `src/main/java` | 三处字面量任一命中即失败 |
| `G-11` | 零日志绑定 | 仅 `src/main/java` | 文本含 `org.slf4j.` / `log4j` / `logback` 任一即失败 |
| `G-12` | 公共面实现无关 + 命名纪律 | `src/main/java` | ① 根包与 `spi` 包文件的 import 只允许 `java.` / `javax.` / `cn.hg.aifei.audit.`（禁任何具体实现类型与第三方）；② 存在 `AuditKit.java`；③ 全模块不存在 `AuditUtil` 类型名（文件名与文本双查）；④ `AuditKit` 只依赖 `internal.AuditCollector` |
| `G-13` | demo 离线 | `aifei-audit-demo/src/**`（含 `webapp` 静态资源） | URL 正则命中后 host 只能是 `127.0.0.1` / `localhost`；demo 目录不存在时跳过（本门禁在 demo 建好后才生效，**断言方式为：若目录存在则必须全绿**）；20 要素展示不引入外链 |
| `G-14` | Java 8 双约束兜底（`AC-26`） | `src/main/java` + `src/test/java` | 文本含 `var ` / `record ` / `"""` / `List.of(` / `Map.of(` / `Set.of(` / `sealed ` 任一即失败（编译期 `source/target=1.8` 是主防线）；空 map 用 `Collections.emptyMap()`，测试造 map 用 `HashMap` / `LinkedHashMap`，分组值对象一律「私有 final 字段 + 构造器 + getter」的 Java 8 写法 |
| `G-15`（**判据加固**，不改变需求 14 条口径） | 时钟 / 事件号 / 配置键 / 注解读取唯一定义点 | `src/main/java` | ① `System.nanoTime` 与 `System.currentTimeMillis` 只在 `internal/Clock.java`；② `UUID` 只在 `internal/EventIds.java`；③ `"audit.` 字面量只在 `internal/AuditConfig.java`；④ `getAnnotation(Audit.class)` 只在 `internal/AuditAnnotations.java`。`Clock` / `UUID` 落点不变：`EventIds.next()` 仍只在 `EventFactory.Builder#build` 内被调用，`UUID` 仍在 `EventIds` |

> 口径说明：PRD §3.10 的正文说"14 条断言"，表内为 `G-01`~`G-13` 共 13 条；本设计把 `AC-26` 的 Java 8 文本兜底编为 `G-14`，正好 14 条。`G-15` 是**额外加固**（只会更严，不放宽任何既有断言），如需与需求表格严格一一对应，`G-15` 可作为附加用例保留。

**门禁实现的两点口径说明**：

1. **门禁自身豁免**：`ArchitectureBoundaryTest` 的 `javaFiles(...)` 跳过门禁文件自身（该文件持有全部被禁字面量作断言字符串，自扫必然失败；豁免对象不进入交付 JAR）。**其余 `src/test/java` 仍全量扫描**（`G-05` / `G-06` / `G-12` 类型名断言）。
2. **`G-14` 判据形态**：`var` / `record` / `sealed` 由字面量改为**语法模式**（`\bvar\s+[A-Za-z_$]\w*\s*=`、`\brecord\s+[A-Z]\w*\s*\(`、`\bsealed\s+(class|interface)\b`），因字面量 `record ` 会误伤冻结的测试支撑 `support/RecordingLogFactory#contains` 中的 `for (String record : RECORDS)`；该改法**更精确而非更宽松**，`AC-26` 的主防线是编译期 `source/target=1.8` 与 `javap` 的 class major 52（`G-14` 只是兜底）。`"""` / `List.of(` / `Map.of(` / `Set.of(` 四个字面量判据**不变**。

`AC-26` 的 class major 断言不由文本门禁承担：由 `docs/testing.md` 的构建检查项以 `javap -verbose` 批量断言 `major version: 52`（属发布前自检，不进 `mvn test`）。

---

## 11. 测试支撑与测试策略要点

### 11.1 测试支撑（`src/test/java/cn/hg/aifei/audit/support/`）

| 类 | 用途 |
| --- | --- |
| `RecordingLogFactory` | 记录型 `LogFactory`：`install()` / `restore()` / `count(level)` / `total()` / `contains(fragment)`。既解决默认 `NoLogFactory` 抛异常问题，又支撑 `AC-09`/`11`/`12`/`16`/`17b` 的"恰一条"断言 |
| `CountingSink` | 计数 + 收集事件；`failMode` 开关（不抛 / 先记录再抛） |
| `InMemorySink` | 内存落点（供 `AC-08` 切换 sink 对照） |
| `FailingSink` | 恒抛 `RuntimeException`（`AC-16` / `AC-17a` / `AC-17b`） |
| `StubActorProvider` | 固定 id / 名 / 抛异常三态 |
| `StubResultJudge` | 固定成功 / 固定失败 / 抛异常三态 |

纪律：

1. 每个测试类 `@BeforeClass` 装 `RecordingLogFactory`，`@AfterClass` 还原。
2. 断言"模块日志恰一条"用 `RecordingLogFactory.count("warn")`，不用 `System.out` 抓取。
3. 耗时断言宽松（`>= 0` 且与人为延迟同数量级），禁秒级 `sleep` 堆叠。
4. `AC-06` 的 4 线程用例在测试内建线程池（`G-07` 只覆盖 `src/main/java`，不冲突）。
5. 单测驱动注解路径用 `new Action(..., new Interceptor[]{new AuditInterceptor()}, ...)` + `new Invocation(action, target, null, null)`，不需要启动 HTTP。

### 11.2 契约测试基类

`AuditSink` / `AuditActorProvider` / `AuditResultJudge` 属"公共接口 + 多实现"，按仓库底线提供共同契约说明（写入 README 与 `docs/testing.md`）；"允许差异清单"不适用（单实现职责）。

---

## 12. `aifei-audit-demo` 设计

### 12.1 形态

| 项 | 定稿 |
| --- | --- |
| 坐标 | `io.github.gollyhu:aifei-audit-demo:1.0.0-SNAPSHOT`（示例工程，不发布） |
| 端口 | **18160**（`-Dundertow.port=18160`），WebSocket / mq / job / http / trace / id / excel 端口均不占用 |
| 结构 | 与 `aifei-http-demo` 同构：`DemoApp` → `Aifei.start(DemoAppConfig)`；自写 HIO（`cn.aifei.eco.arch` 11 个文件逐字拷贝自 `aifei-http-demo`）；`service` 包声明 `@Path`；`webapp` 静态页；`start-demo.bat` / `stop-demo.bat` |
| 依赖 | aifei 官方构件（compile） + `aifei-audit`(compile) + `aifei-trace` + `aifei-sa-token` + `aifei-mq`（示例工程行为）。**模块 pom 不得出现这些** |
| 离线 | 页面与源码零外网 host（`G-13`），无构建工具（纯 HTML/CSS/JS） |

### 12.2 装配（`DemoAppConfig`）

```java
public void config(Settings settings) {
    p = PropKit.use("app-config.txt");
    settings.setLogFactory(new Log4jLogFactory());
    settings.setServer(new UndertowServer(), new SaTokenUndertowDispatcher<In, Out>(new IoDispatcher()));
    settings.addHandler(new TraceHandler<In, Out>()); // trace 在 Handler 链首（demo 内部顺序）
    settings.addHandler(new IoHandler(p.getBoolean("printAction", false), "view"));
}

public void config(Routes routes) {
    // 审计拦截器必须第一个传入：下标 0 即最外层；异常取证拦截器在它内层
    routes.scan("cn.hg.aifei.audit.demo.biz", new AuditInterceptor(),
            new AuditedOrderService.ThrownCaptureInterceptor());
    routes.scan("cn.hg.aifei.audit.demo.service");
}

public void config(Plugins plugins) {
    plugins.add(new MqPlugin(p));           // memory 后端：供 mq sink 投递
    plugins.add(new SaTokenAifeiPlugin(p)); // 操作人来源（仅 demo）
    plugins.add(new AuditPlugin(p)
            .addScanPackages("cn.hg.aifei.audit.demo.biz")
            .setTraceIdSupplier(TraceKit::getTraceId)           // trace 只出现在 demo（AC-20）
            .setTerminalSupplier(DemoAppConfig::demoTerminal)   // 固定值终端（本类静态工厂，不读请求上下文）
            .setAccessSupplier(DemoAppConfig::demoAccess));     // 固定值 WEB_CONSOLE + /audit/demo
}
```

两个固定值 supplier 的签名（`DemoAppConfig` 静态工厂，取值见 §12.4）：

```java
/** @return 固定终端：127.0.0.1 / Chrome / 131.0 / Windows 11 / demo-device / 1.0.0 / aifei-audit-demo */
public static AuditEvent.Terminal demoTerminal();

/** @return 固定访问入口：Channel.WEB_CONSOLE + "/audit/demo" */
public static AuditEvent.Access demoAccess();
```

关键顺序说明：`biz` 包（被审计的业务动作）单独 `routes.scan` 并挂审计拦截器；`service` 包（demo 端点）**不挂**审计拦截器，否则页面自身的查询请求也会产事件、干扰计数。

容器内唯一的 `AuditSink` 由 `config(Settings)` 阶段注册：

```java
AopKit.get().addSingletonObject(AuditSink.class,
        SwitchableAuditSink.create(new MemoryAuditSink(), new ConsoleAuditSink(), new MqAuditSink()));
AopKit.get().addSingletonObject(AuditActorProvider.class, new SaTokenActorProvider());
```

### 12.3 落点三实现与切换（场景 4）

| 实现 | 行为（页面可见差异） |
| --- | --- |
| `MemoryAuditSink` | 写入页面读模型 `EventFeed`（环形缓冲上限 200）+ 内存落点计数 → 页面"最近事件"与"内存落点计数"变化 |
| `ConsoleAuditSink` | `System.out` 打印一行摘要（demo 允许，模块禁止）→ 页面只看到"控制台落点计数"变化 |
| `MqAuditSink` | `ProducerKit.send("aifei.audit.events", event.toString())`（memory 后端）→ demo 侧 `AuditMqSubscription` 收到后计数，页面显示"mq 投递 / mq 消费"两个计数 |
| `SwitchableAuditSink` | `volatile AuditSink delegate` + `switchTo(name)`；容器里始终是它一个 |

页面读模型与落点解耦：三实现都先写入 `EventFeed`（页面统一可见），再各自执行本落点行为。`SinkCounters` 记录每个落点被调用的次数。

### 12.4 操作人 / traceId / 终端与渠道

| 项 | demo 做法 | 模块侧 |
| --- | --- | --- |
| 操作人 | `SaTokenActorProvider` 用 `StpUtil.isLogin()` / `getLoginIdAsString()`；页面提供"登录为 alice / bob"与"登出"。**登录态回传口径**：`/login` 除 `actor` 外额外返回 `tokenName` / `token`（`StpUtil.getTokenValue()`），页面把同名头回传（`audit-demo.js` 的 `view.token`）——sa-token 的 undertow 桥接以响应头下发 token，纯 `fetch` 单页不依赖 cookie 自动回传。属 demo 内部机制，**不进模块 README 的用法示例** | 零 sa-token 依赖（`AuditActorProvider` 接口只有 `String`） |
| `traceId` | `TraceHandler` 绑定 + `plugin.setTraceIdSupplier(TraceKit::getTraceId)` | 零 trace 依赖（`AC-20` 的 `TraceKit` 引用只出现在 demo） |
| 来源终端 `terminal` | 在 `DemoAppConfig` 注入**固定值** supplier（IP `127.0.0.1`、浏览器 `Chrome`、浏览器版本 `131.0`、OS `Windows 11`、设备 `demo-device`、客户端版本 `1.0.0`、UA 固定串），演示 7 子项非空展示，**不为演示引入** Undertow / sa-token 请求上下文读取 | 模块不读 HTTP 上下文，值全部来自注入 |
| 访问渠道 `access` | 注入 `Access(WEB_CONSOLE, "/audit/demo")` 固定值 | 渠道与入口由接入方给出（闭集，业务不可扩） |
| 服务端实例 | `app-config.txt` 配 `audit.instance = audit-demo-01` | 配置 `audit.instance`；未配置时取本机主机名 |

### 12.5 场景 ↔ 端点 ↔ 可观测点（`AC-30`）

| # | 场景 | 触发端点（`@Path("/audit/demo")` 下） | 可观测点 |
| --- | --- | --- | --- |
| 1 | 注解采集 | `GET /annotated`（`@Audit(action="order.cancel", desc="取消订单")`）与 `GET /unannotated`（无注解） | 前者事件 +1，后者不变（对照） |
| 2 | 手动埋点 | `GET /manual?times=3`（循环 3 次 `AuditKit.record`） | 一次调用产 3 条，字段形状与场景 1 一致（`elapsedMillis=0`） |
| 3 | 脱敏对照 | `GET /masked`（`@Audit(args=true, mask={1})`）与 `GET /masked/off`（同动作、注解不开启入参记录）；两请求参数均为 `keep=VISIBLE-OK&secret=SECRET-XYZ`。注解属性编译期固定，**同一条方法无法在运行期切换 `args`**，故拆两个端点表达两种配置 | 前者摘要含 `VISIBLE-OK`、不含 `SECRET-XYZ`（第二参数换成 `<masked>`）；后者摘要为 `-` |
| 4 | 落点切换 | `GET /sink/switch?name=memory\|console\|mq` | 切换后计数落在对应落点；业务代码零改动 |
| 5 | 业务异常失败 | `GET /failure`（必抛 `IllegalStateException("order-cancel-rejected")`）触发；`GET /failure/evidence` 取证 | 事件 `result=FAILURE`、错误码含异常类名。因框架把未捕获异常收敛为 `code=20000`，`/failure` 的响应体不含异常细节，故 `sameInstance` 由**观察型拦截器**（`ThrownCaptureInterceptor`，注册在审计拦截器**内层**）比对冒泡实例与业务抛出实例得出，页面读 `/failure/evidence` |
| 6 | `traceId` 关联 | 任意页面请求（`TraceHandler` 已绑定）+ 页面顶部展示 `state.traceId` | 事件卡片 `traceId` 与顶部一致 |
| 7 | 空态 | `GET /reset` 后进入页面 | 列表显示占位文案「还没有采集到事件」 |
| 8 | 错误态 | `GET /sink/fail?on=true` 后触发场景 1 | 业务返回原值、页面提示「已按失败隔离吞掉并记一条模块日志」，与成功态视觉区分 |

---

## 13. Web UI 数据契约（只定契约，不定视觉）

页面：`src/main/webapp/view/audit/index.html` + `assets/js/audit-demo.js` + `assets/css/audit-demo.css`（单页、零外网、零构建）。视觉与交互由开发使用 **`.codebuddy/skills/ui-ux-pro-max`** 技能实装，本文只约束以下契约。

响应统一包装（沿用自写 HIO 的 `Out`）：`{"code":0,"msg":"ok","data":{...}}`，HTTP 恒 200；错误用 `{"code":<非0>,"msg":"<可读消息>","data":null}`。

### 13.1 `GET /audit/demo/state`

```json
{
  "code": 0, "msg": "ok",
  "data": {
    "sink": "memory",
    "sinks": ["memory", "console", "mq"],
    "config": { "argsEnabled": false, "maxLength": 512, "failFast": false,
                "outEnabled": false, "outMaxLength": 512,
                "module": "aifei-audit-demo", "instance": "audit-demo-01" },
    "counters": { "delivered": 12, "memory": 7, "console": 3, "mq": 2, "mqConsumed": 2 },
    "sinkFailMode": false,
    "traceId": "3f7c1a9e5b2d4c60",
    "actor": { "id": "alice", "name": "Alice" }
  }
}
```

字段约束：`sink` ∈ `sinks`；`actor.id` 未登录时为 `null`（页面显示「未登录」）；`traceId` 可为 `null`。

### 13.2 `GET /audit/demo/events?since=<seq>`

```json
{
  "code": 0, "msg": "ok",
  "data": {
    "seq": 13,
    "events": [{
      "seq": 13,
      "eventId": "9b2c...e1",
      "occurredAt": 1763500000123,
      "action": "order.cancel",
      "actionType": "DELETE",
      "module": "aifei-audit-demo",
      "desc": "取消订单",
      "actorId": "alice",
      "actorName": "Alice",
      "target": null,
      "inSummary": null,
      "outSummary": null,
      "result": "SUCCESS",
      "errorCode": null,
      "errorMessage": null,
      "elapsedMillis": 3,
      "traceId": "3f7c1a9e5b2d4c60",
      "terminal": { "ip": "127.0.0.1", "browser": "Chrome", "browserVersion": "131.0",
                    "os": "Windows 11", "deviceId": "demo-device", "appVersion": "1.0.0",
                    "userAgent": "aifei-audit-demo" },
      "access": { "channel": "WEB_CONSOLE", "entry": "/audit/demo" },
      "serverInstance": "audit-demo-01",
      "extensions": { "tenant": "T-01" }
    }]
  }
}
```

约束：`result` / `actionType` / `access.channel` 一律输出 `code()`（不输出 `label()`）；`seq` 单调递增（供页面轮询，`seq` 大于上次值即为新事件）；空态时 `events` 为 `[]` 且 `seq` 不倒退。页面轮询间隔 1s（`since` 传上一次的 `seq`）。`terminal` / `access` 未注入时为 `null`（页面显示 `-`）；`extensions` 恒为对象（空时 `{}`）。

**视图字段口径**（`feed/EventFeed` 是页面读模型的唯一来源，环形缓冲上限 200，超出后丢最旧）：

| 项 | 约定 |
| --- | --- |
| 键集合 | `seq` + **20 个要素键**，键名与 §3.1.2 要素名逐字一致（`eventId` / `occurredAt` / … / `extensions`，含 `inSummary`），不附加派生键 |
| 取值 | 一律经事件 getter 取原值；`actionType` / `result` / `access.channel` 存 `code()`，`occurredAt` / `elapsedMillis` 存数值 |
| `terminal` | 平铺 7 个子项对象（`ip` / `browser` / `browserVersion` / `os` / `deviceId` / `appVersion` / `userAgent`）；未注入时整块为 `null`，不填占位值 |
| `access` | 平铺 `channel` + `entry` 两个子项；未注入时整块为 `null` |
| `extensions` | 恒为对象：无内容时为 `{}`（复制事件扩展键值，不就地修改事件） |
| 派生查询 | `last()` 取最近一条、`lastFailure()` 取最近一条 `result == "FAILURE"` 的视图（按 `code()` 比较），两者空态均为 `null` |

**null 字段口径**：HIO 的 `Json.of(out).toJson(...)` 走 fastjson2 默认 writer，**值为 `null` 的键不出现**（fastjson2 `2.0.66`，即 `aifei-all:1.1.2` 所带版本；`{code=0, target=null, actor=null}` 输出 `{"code":0}`）。故上文示例里的 `"target": null` 一类**不得理解为"必须出现且为 null"**：页面一律按「**键缺失 == null**」渲染（`show()` 对 `undefined` 与 `null` 同处理为 `-`，空值走 `is-null` 样式）。若未来要求显式 `null`，须改 HIO 的 writer 并回写本节。

### 13.3 其余端点

| 端点 | data 关键字段 | 场景 |
| --- | --- | --- |
| `GET /audit/demo/sink/switch?name=` | `{ "sink": "console" }`；`name` 非法 → `code=400` | 4 |
| `GET /audit/demo/sink/fail?on=true\|false` | `{ "sinkFailMode": true }` | 8 |
| `GET /audit/demo/annotated` | `{ "returnValue": "cancelled-<n>" }` | 1 |
| `GET /audit/demo/unannotated` | `{ "returnValue": "no-audit-<n>" }` | 1 |
| `GET /audit/demo/manual?times=3` | `{ "recorded": 3 }` | 2 |
| `GET /audit/demo/masked?keep=&secret=` | `{ "recordArgs": true, "returnValue": "ok" }`（注解 `args=true, mask={1}`） | 3 |
| `GET /audit/demo/masked/off?keep=&secret=` | `{ "recordArgs": false, "returnValue": "ok" }`（同一动作、注解不开启入参记录） | 3 |
| `GET /audit/demo/failure` | 必抛业务异常的触发表；框架把未捕获异常收敛为 `{"code":20000,...}`（`OutCode.SERVER_ERROR`），异常细节**不在此响应里** | 5 |
| `GET /audit/demo/failure/evidence` | `{ "thrown": { "type": "java.lang.IllegalStateException", "message": "order-cancel-rejected", "sameInstance": true }, "lastFailure": { ...事件视图 } }` | 5 |
| `GET /audit/demo/login?userId=alice` / `GET /audit/demo/logout` | `{ "actor": { "id": "alice", "name": "Alice" }, "tokenName": "audit-demo-token", "token": "..." }` / `{ "actor": null }` | 操作人 |
| `GET /audit/demo/reset` | `{ "seq": 0 }` | 7 |

### 13.4 页面分区（可见性要求，非视觉规范）

| 分区 | 必须可见 |
| --- | --- |
| 顶部状态条 | 当前 sink、`argsEnabled` 与入参摘要上限、`failFast`、`outEnabled` 与返回值摘要上限、`module`、`instance`、`traceId`、当前操作人 |
| 动作面板 | 8 个场景的触发按钮（场景 1 必须成对出现「已标注 / 未标注」）；sink 下拉；sink 抛异常开关 |
| 事件列表 | 每条事件卡片按 `audit-demo.js` 的 `FIELDS` 表顺序展示 **20 个要素**（序号 1~20 与 §3.1.2 要素顺序一致；空值显示 `-`；`terminal` / `access` 以子项平铺展示，空子项同样显示 `-`；`extensions` 以键值对展示，空时显示 `{}`）；`FAILURE` 与 `SUCCESS` 视觉可区分 |
| 计数面板 | 交付总数 + 三个落点计数 + mq 消费计数 |
| 空态 / 错误态 | 空态占位文案；错误态提示「已按失败隔离吞掉、记一条模块日志」并展示业务返回值未变 |

---

## 16. 跨文件约定（工程师与 QA 共同遵守）

| # | 约定 |
| --- | --- |
| C-01 | 命名：`Audit*` 前缀；门面必须是 `AuditKit`（禁止 `AuditUtil`）；`internal` 类不加 `Audit` 前缀的仅 `Clock` / `EventIds` / `Truncator` / `SafeInvoker` |
| C-02 | 空值：所有可空字段用 `null` 表达"无"，**不用空串**；`desc` 空串在采集期归一为 `null`（唯一落点 `EventFactory.Builder#action`，`ActionInfo` 不做二次 trim）；`module` / `instance` 空串归一为 `null`；`terminal` / `access` 未注入为 `null`（不造空对象、不用占位串）；`extensions` 无内容时为**空 map**（`isEmpty()` 为真，不为 `null`）；`access.entry` 空串归一为 `null` |
| C-03 | 占位符常量只在 `Truncator` 定义：`<masked>` / `<injected>` / `<null>` / `[args omitted]` / `...`；out 摘要的规模形态（`<SimpleName>[size=<n>]`）同样只在 `Truncator#out` 生成，且 **`out` 不得返回 `[args omitted]`**（`maxLength <= 0` 时返回 `null`） |
| C-04 | 错误消息：配置类固定 `"<键名> 取值非法: '<原值>'（<规则>）"`；扫描类固定 `"未提供注解扫描范围：..."`；空 action 固定 `"@Audit(action) 不能为空串: <全限定类名>#<方法名>"`；未启动固定 `"审计插件未启动或已停止，无法手动埋点"` |
| C-05 | 日志：一律 `warn`，一条失败一条日志；文案前缀 `[aifei-audit]` |
| C-06 | 时间：`occurredAt` 用 epoch 毫秒；`elapsedMillis` 用 `nanoTime` 差，`< 0` 归一为 `0` |
| C-07 | 线程安全：热路径无锁；唯一共享状态是 `AuditHolder` 的 `volatile` 快照；`AuditRuntime` 与 `AuditEvent` 不可变 |
| C-08 | 门禁白名单是**唯一事实来源**：改 `internal` 结构必须同步 §5.4 / §5.5 / §10 三处 |
| C-09 | `src/main/java` 禁止：`java.sql.` / `cn.aifei.vip.` / 生态模块包 / `System.out` / `System.err` / `printStackTrace` / 日志绑定 / 线程创建 / `catch (`（白名单外） |
| C-10 | 测试：每个测试类 `@BeforeClass` 装 `RecordingLogFactory`；断言日志条数用 `count("warn")`；禁真实网络与秒级 sleep 堆叠 |
| C-11 | 枚举：`Result` / `ActionType` / `Channel` 一律具备 `String code()`（等于常量名，稳定机器码，封版后不变）与 `String label()`（简体中文，仅展示）；不设独立 `code` 字段；统计 / 检索 / 落库只取 `code()`，禁以 `label()` 或中文字面量作键；`actionType` 与 `channel` 命名空间独立 |
| C-12 | 入口截断：`Access.entry` 受摘要上限（`config.maxLength()`，默认 512）约束——上限 `> 0` 走 `Truncator#truncate`，上限 `<= 0` 归一为 `null`（不出现 `[args omitted]`、不截成空串），`null` 保持 `null`；两条路径（注解 / 手动埋点）同规则、同在 `EventFactory.builder(rt)` 内完成（唯一实现 `EventFactory#limitEntry`）；`Terminal` 7 子项与 `Access.channel` **不截断**；截断实现只在 `Truncator`（`G-08` 不变） |
| C-13 | 公共面计数：根包顶层 public 类型恒 4、`spi` 恒 3、`aifei` 恒 2；事件模型的枚举与值对象**只能**是 `AuditEvent` 的 `public static` 嵌套类型（`Result` / `ActionType` / `Channel` / `Terminal` / `Access` / `Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params`），不得为它们在根包新建 `.java` 文件，也不得挪进 `spi`（`G-01` / `G-02`）。分组值对象是叶子类型：不得再嵌类型、不得带 Builder、不得提供「全空」常量 |
| C-14 | 采集时机：入参与返回值只在 `proceed()` 之后读取，全部采集逻辑在 `finally`；`out` 关闭时不得先计算再清空（`outSummary` 直接为 `null`）；业务异常原样上抛（`assertSame`），`finally` 内不得覆盖它；手动埋点路径无入参 / 返回值语义（`inSummary` / `outSummary` 恒 `null`，耗时恒 `0`） |
| C-15 | 配置键面：合法键恒为 §4 的 10 个，`"audit.` 字面量只在 `internal/AuditConfig`；`audit.client.enabled` 不是合法键也不是非法键——出现即按未知键忽略（不识别、不校验、不导致启动失败）；文档、demo 配置与 README 示例均不出现该键 |
| C-16 | 事件形态：`AuditEvent` 恰 7 个实例字段（`identity` / `actor` / `actionInfo` / `source` / `outcome` / `params` / `extensions`）、唯一 7 参 public 构造器、20 个扁平委托 getter + 6 个分组访问器；扁平 getter 的签名与返回类型**不得随分组变化**（`getAction()` 恒 `String`，动作分组类型名恒 `ActionInfo`）；`toString()` 恒扁平输出 20 段，不渲染分组对象 |

---

## 17. 依赖清单（精确到 artifact）

### 17.1 模块 `aifei-audit/pom.xml`

| artifact | version | scope | 说明 |
| --- | --- | --- | --- |
| `cn.aifei:aifei` | `1.1.2` | `provided` | 不传递，消费方必须自带（README 声明） |
| `junit:junit` | `4.13.2` | `test` | 唯一测试依赖；**test scope 也不得出现任何日志绑定**（`AC-25`） |
| `org.apache.maven.plugins:maven-compiler-plugin` | `3.15.0` | build | `source`/`target` = 1.8 |
| `org.apache.maven.plugins:maven-surefire-plugin` | `3.2.5` | build | `workingDirectory=${project.basedir}`（门禁用相对路径） |

零第三方 compile / runtime；零日志绑定（test 亦无）。

### 17.2 demo `aifei-audit-demo/pom.xml`

| artifact | version | scope | 说明 |
| --- | --- | --- | --- |
| `cn.aifei:aifei` | `1.1.2` | compile | 应用工程自带 |
| `io.github.gollyhu:aifei-audit` | `1.0.0` | compile | 被演示的模块 |
| `io.github.gollyhu:aifei-trace` | `1.0.0` | compile | 场景 6 |
| `io.github.gollyhu:aifei-sa-token` | `1.0.0` | compile | 操作人来源 |
| `io.github.gollyhu:aifei-mq` | `1.0.0` | compile | 场景 4（memory 后端） |
| `io.undertow:undertow-core` | `2.2.40.Final` | compile | 与 `aifei-sa-token` 的 `provided` 版本对齐（`aifei-sa-token/pom.xml` 属性 `undertow.version=2.2.40.Final`），本 demo 直接依赖 sa-token 的 undertow 桥接（`SaTokenUndertowDispatcher` / `SaResponseForUndertow`），同版本避免桥接层与容器实现版本漂移。`aifei-http-demo` 声明的 `2.2.39.Final` 属另一示例工程的取值，不作为本 demo 基准 |
| `org.apache.logging.log4j:log4j-core` | `2.26.0` | compile | demo 的日志实现（模块侧不得引入） |

`maven-compiler-plugin` 需 `<parameters>true</parameters>`（`@Para` 参数名反射注入）。

---
