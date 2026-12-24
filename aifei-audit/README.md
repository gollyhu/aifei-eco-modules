# aifei-audit

注解式操作审计 SDK：把「谁在何时对什么做了什么、结果如何」采集为一条不可变事件，交给消费方自己实现的落点。

- 坐标 `io.github.gollyhu:aifei-audit`｜包名 `cn.hg.aifei.audit`｜运行时 JDK 8 及以上
- **零存储、零线程池、零第三方运行时依赖**：只依赖框架内核 `cn.aifei:aifei`（`provided`，不向下游传递），需消费方提供 `Aop` / `Scanner` / `Plugin` / `Prop`；日志经框架日志门面输出

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-audit</artifactId>
</dependency>
```

`<version>` 由消费方依赖管理统一给出（如导入平台 BOM）。

## 1. 接入三步

```java
// ① 容器里注册落点（同一时刻只能注册一个实现）
AopKit.get().addSingletonObject(AuditSink.class, new MyAuditSink());
// 可选：操作人 / 结果判定
AopKit.get().addSingletonObject(AuditActorProvider.class, new MyActorProvider());
AopKit.get().addSingletonObject(AuditResultJudge.class, new MyJudge());

// ② 装配插件（构造期只持配置源，校验与建快照在 start()）
plugins.add(new AuditPlugin(prop)
        .addScanPackages("com.example.biz")          // 扫描范围必填（包名或类清单）
        .setTraceIdSupplier(TraceKit::getTraceId));  // 可选，模块不依赖 aifei-trace

// ③ 采集拦截器必须第一个传入（下标 0 即最外层）
routes.scan("com.example.biz", new AuditInterceptor());
```

> **拦截器顺序是硬约束**：审计拦截器必须首个注册。顺序颠倒时审计完全失效（不是少记字段，而是一条都不记）。

### 1.1 三个 SPI 的最小实现

落点（必填，同一时刻只注册一个）：

```java
public final class MyAuditSink implements AuditSink {

    private final Log log = Log.get(MyAuditSink.class);   // cn.aifei.log.Log（框架日志门面）

    @Override
    public void accept(AuditEvent event) {
        // 同步、同线程直写：这里只打一行，落库请自行缓冲，不要在方法内做阻塞 IO
        log.info("[audit] " + event.getEventId() + " " + event.getActionCode()
                + " " + event.getResult().code() + " ms=" + event.getElapsedMillis());
    }
}
```

操作人（可选，不注册则事件无操作人）：

```java
public final class MyActorProvider implements AuditActorProvider {

    @Override
    public String actorId() {
        return CurrentUser.id();          // 自己的登录态；未登录返回 null，此时 actorName() 不再被调用
    }

    @Override
    public String actorName() {
        return CurrentUser.displayName();  // 可返回 null
    }
}
```

结果判定（可选，不注册则「正常返回」一律算成功）：

```java
public final class MyJudge implements AuditResultJudge {

    @Override
    public boolean isFailure(String action, Object returnValue) {
        // 只补「正常返回也可能是失败」这一种情况：业务码非 0 即失败；实际项目换成自己的返回类型
        if (returnValue instanceof Integer) {
            return (Integer) returnValue != 0;
        }
        return false;
    }
}
```

三条共同约束：三个实现都在**业务方法所在线程**上被调用，须线程安全、不加锁、不回调业务方法（否则递归采集）；判定为失败时错误码固定 `BUSINESS_CODE_FAILURE`；判定实现自身抛异常时退回默认口径（`false`，即不因判定而失败），只记一条模块告警。示例工程里的 `ConsoleAuditSink` 与 `SaTokenActorProvider` 就是这两段的最小实形。

## 2. 配置项

全部可选，插件 `start()` 时一次性解析校验：非法取值**启动即失败**（消息含键名与原值），键缺省取默认值，存在但空白视同缺省。不配置任何键也能启动并采集事件（扫描范围仍须由 `addScanPackages` 或 `audit.scan.*` 给出）。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `audit.enabled` | `true` | 关闭时不采集，手动埋点等价「未启动」 |
| `audit.fail-fast` | `false` | 仅影响落点异常是否上抛（业务已抛异常时业务异常优先） |
| `audit.args.enabled` | `false` | 全局入参记录开关（与注解 `args` 取 OR） |
| `audit.args.max-length` | `512` | 入参摘要长度上限，`>= 0`，超限截断不抛错；同时约束 `access.entry`（设为 `0` 会同时静音两者） |
| `audit.out.enabled` | `false` | 全局返回值摘要开关（与注解 `out` 取 OR） |
| `audit.out.max-length` | `512` | 返回值摘要长度上限，`>= 0`，与入参上限各自独立 |
| `audit.module` | 空 | 事件上的业务模块标识 |
| `audit.instance` | 本机主机名 | 事件上的服务端实例标识；任意文本，空白归一为「未配置」并取本机主机名（`InetAddress.getLocalHost().getHostName()`），主机名解析不到时为 `null` |
| `audit.scan.packages` | 无 | 逗号分隔包名，供启动期注解校验 |
| `audit.scan.classes` | 无 | 逗号分隔全限定类名，jar / fat-jar 场景兜底 |

## 3. 事件

`AuditEvent` 有 20 个只读要素（全 `final`、无 setter），平铺为 20 个实例字段与 20 个一一对应的 getter，不设分组访问器与分组值对象；下表行序即字段声明顺序（也是唯一全参构造器的参数顺序）。

| # | 要素 | 访问器 |
| --- | --- | --- |
| 1 | 事件号 | `getEventId()` |
| 2 | 发生时刻（epoch 毫秒） | `getOccurredAt()` |
| 3 | 动作码 | `getActionCode()` |
| 4 | 动作类型 | `getActionType()` |
| 5 | 业务模块 | `getModule()` |
| 6 | 描述 | `getDesc()` |
| 7 | 操作人 id | `getActorId()` |
| 8 | 操作人名 | `getActorName()` |
| 9 | 目标对象 | `getTarget()` |
| 10 | 入参摘要（`inSummary`） | `getInSummary()` |
| 11 | 返回值摘要（`outSummary`） | `getOutSummary()` |
| 12 | 结果 | `getResult()` |
| 13 | 错误码 | `getErrorCode()` |
| 14 | 错误消息 | `getErrorMessage()` |
| 15 | 耗时毫秒 | `getElapsedMillis()` |
| 16 | `traceId` | `getTraceId()` |
| 17 | 来源终端 | `getTerminal()` |
| 18 | 访问入口 | `getAccess()` |
| 19 | 服务端实例标识 | `getServerInstance()` |
| 20 | 业务私有扩展 `extensions` | `getExtensions()` |

`Result` / `ActionType` / `Channel` / `Terminal` / `Access` 均为 `AuditEvent` 的嵌套类型。

- 动作码 `action` 必填且不得空白；`type` 缺省兜底 `OTHER`、**不由 `action` 推导**。事件号模块内唯一（不承诺跨实例全局唯一），发生时刻取动作**开始**时刻，耗时为单调时钟差且不含采集与落点自身耗时
- 结果：业务异常即失败；正常返回时可由 `AuditResultJudge` 判为失败（错误码固定 `BUSINESS_CODE_FAILURE`）。返回值摘要仅在开关开启且业务未失败时有值，文件 / 二进制 / 流不记内容，集合 / Map / 数组只记规模（如 `String[size=1000]`），其余取 `String.valueOf` 后按上限截断
- 空值纪律：终端 / 入口未注入即 `null`（不造空对象、不用占位串）；`extensions` 无内容时为空 map、永不为 `null`；注解路径的目标对象恒为空，需要时用手动埋点给出
- 统计、检索与落库键一律取 `code()`（如 `CREATE` / `WEB_CONSOLE`），`label()` 只进展示层
- 入参脱敏：默认不记录入参；开启后按参数位（0-based 下标）剔除，摘要形如 `#0=VISIBLE-OK;#1=<masked>`，超长截断为 `...` 后缀，越界下标忽略、不抛错。不做嵌套遍历、正则规则库、字段注解（非目标）

来源终端与访问入口由接入方注入，模块不读 HTTP 上下文、零 HTTP 依赖：

```java
plugins.add(new AuditPlugin(prop)
        .addScanPackages("com.example.biz")
        .setTerminalSupplier(() -> new AuditEvent.Terminal(      // 7 子项全可空
                ip(), browser(), browserVersion(), os(), deviceId(), appVersion(), userAgent()))
        .setAccessSupplier(() -> new AuditEvent.Access(AuditEvent.Channel.WEB_CONSOLE, "/order")));
```

各子项由接入方从自己的请求上下文 / 请求头取值（上例的 `ip()` / `browser()` 即此类取值）；取值器抛异常时该字段为 `null` 并记一条模块告警。

> **消费方不得自行 `new AuditEvent(...)`。** 20 参全参构造器为 `public` 只是 Java 跨包可见性的硬约束，并非兼容性承诺。自行构造会绕过 `EventFactory`，事件号与发生时刻不再受模块管控（可能为空、为 `0` 或重复），破坏「事件号模块内唯一」与「动作开始时刻 + 单调耗时」的语义。事件只能经 `@Audit` 或 `AuditKit` 产生。

## 4. 落点契约（必读）

- 在**业务方法所在线程同步调用**：无线程池、无队列、无批量、无重试、无死信；**落点慢即业务慢**，不要在 sink 里做阻塞 IO 或等待外部系统
- `AuditSink` 同一时刻只能注册一个实现；需要按动作分发时在自己的 sink 内分发（运行期换实现用「可切换委托 sink」）
- 三个 SPI 实现须线程安全、不加锁、不做 `init` / `close` 回调、不返回 `null` 占位，且不得回调业务方法（避免递归采集）

失败隔离：落点 / 操作人 / 判定任一处异常都被就地吞掉并记一条模块日志，业务返回值与异常语义不变；`fail-fast=true` 时仅在业务**正常返回**的情况下上抛落点异常。

## 5. 手动埋点与注解路径的差异

```java
AuditKit.record("order.batch", "批量任务项", "order-1");
AuditKit.recordFailure("order.batch", "批量任务项", "order-1", error);

java.util.Map<String, String> ext = new java.util.HashMap<String, String>();
ext.put("tenant", "T-01");
AuditKit.record("order.import", AuditEvent.ActionType.IMPORT, "批量导入", "order-1", ext);

AuditKit.recordFailure("order.export", AuditEvent.ActionType.EXPORT, "导出失败", "order-1",
        "E-500", "导出服务不可用");
```

`AuditKit` 公共面 4 个方法，参数序统一为 `(action, type, desc, target, ...)`：`record(action, desc, target)`、`record(action, type, desc, target, extensions)`、`recordFailure(action, desc, target, error)`、`recordFailure(action, type, desc, target, errorCode, errorMessage)`；不带 `type` 的两个方法动作类型恒 `OTHER`。

共同点：同一事件类型、同一落点、同一隔离策略。差异：① 不带入参摘要；② **不携带返回值摘要（`outSummary` 恒为 `null`）**；③ 耗时恒 `0`；④ 目标对象只能由调用方给出；⑤ `actionType` 由带 `type` 的方法显式给出，不带 `type` 的方法恒 `OTHER`；⑥ 业务异常须由调用方自己捕获后再埋。

## 6. 三态语义（实现者不得混淆）

| 状态 | 注解路径 | `AuditKit.record*` | 模块日志 |
| --- | --- | --- | --- |
| ① 未启动 / 启动失败 / `enabled=false` | 不采集、不抛、返回值不变 | 抛 `AuditException`（含「插件未启动或已停止」） | 不记 |
| ② 已启动、容器无 `AuditSink` | 不构造事件、直接返回 | 静默返回 | `start()` 恰一条告警，运行期不重复 |
| ③ 已停止 | 同 ① | 同 ① | 同 ① |

## 7. 启动验证（确认审计真的在工作）

```java
@Audit(action = "order.create", type = ActionType.CREATE, desc = "创建订单",
       args = true, mask = {1}, out = true)
public String createOrder(String sku, String password) { ... }
```

调用一次后核对落点收到的 `AuditEvent`，全部命中即视为装配成功：

- 事件恰到达一次（同步、同线程），`getEventId` 非空、`getOccurredAt` 非 `0`
- `getActionType` 为注解声明值（未声明时 `OTHER`）；`getTerminal` / `getAccess` 等于对应 supplier 返回值，`getServerInstance` 等于 `audit.instance`（未配置时为**本机主机名**，主机名解析不到才为 `null`）
- 全局与注解开关都未开启时 `getOutSummary` 为 `null`；`getExtensions` 在注解路径恒为空 map
- 业务抛异常时事件照常产生、`getResult` 为 `FAILURE` 且异常原样上抛；`audit.fail-fast = false` 时落点异常不改变业务返回值

端到端：示例工程 `aifei-audit-demo` 覆盖注解采集、手动埋点、脱敏对照、落点切换、失败事件与 `traceId` 关联。把所演示的库装入本地仓库后执行 `aifei-audit-demo/start-demo.bat`（Windows），打开 `http://localhost:18160/`，端点含 `/audit/demo/annotated`、`/manual`、`/masked`、`/failure`、`/sink/fail`、`/sink/switch`。

## 8. 能力边界与已知限制

模块不提供：审计存储与建表、查询展示 API、归档报表、采样、异步队列与背压、批量入库、失败重试、与 sa-token / mq / trace 的硬依赖、入参深度脱敏、终端与渠道解析、注解取值表达式、多实例协调与全局事件号。**模块不提供任何查询接口**，展示页属示例工程。

| 已知限制 | 影响与规避 |
| --- | --- |
| `terminal` 的 7 个子项不截断 | 超长 User-Agent 以全长写入事件。对体积敏感时在 `setTerminalSupplier` 内自行裁剪 |
| 访问入口上限与入参摘要共用 | 两者同受 `audit.args.max-length` 约束，无法单独调大 |
| 手动埋点没有「带扩展的失败事件」重载 | 失败事件只记动作类型、不带扩展；需要时走注解路径或自行记录 |
| `extensions` 不脱敏、不截断 | 由业务方自负：不要把敏感数据或超长文本放进扩展表 |

## 9. 下线与回滚

模块无外部存储、无后台线程，下线即「拆装配」，无需数据迁移：移除依赖 → 删除全部 `audit.*` 配置项 → 移除 `plugins.add(new AuditPlugin(...))` 与 `routes.scan(...)` 中的 `new AuditInterceptor()`。拆完复核两点：容器内无 `AuditSink` 注册残留、`routes.scan` 不再传入 `AuditInterceptor`（残留则拦截器空转仍会读注解）。仅需临时停止采集时不必拆装配：置 `audit.enabled = false` 后重启，或对已注册的 `Plugin` 调用 `stop()`（幂等，运行期快照即刻清除）。

## 10. 非承诺 API

`cn.hg.aifei.audit.internal` 下的类型全部为 `public`——这是 Java 跨包可见性的硬约束（根包门面与 `aifei` 接入包必须调用它们），**不是兼容性承诺**：消费方不得引用 `cn.hg.aifei.audit.internal.*`，模块不保证其类型、方法或语义在后续演进中保持兼容。

## 极简设计

- **两个业务入口**：声明式 `@Audit` 与手动 `AuditKit.record*`，事件模型 `AuditEvent` 以 20 个字段平铺承载，不设 Builder、分组值对象或分组访问器。
- **只采集、不存储**：落点、操作人、结果判定各由一个 SPI 接口表达，类别内不预置实现；不做存储、线程池、队列、批量、重试与查询接口。
- **同步直写、明确取舍**：事件在业务线程同步交付落点，落点慢则业务慢；落点失败就地隔离并记一条 WARN，业务返回值与异常语义不变。
- **失败口径不模糊**：未启动 / 无可用落点 / 已停止三态语义明确；业务异常永远原样上抛，不吞成成功。
- **配置与依赖克制**：扫描范围必填、可选配置只保留必要项；零第三方运行时依赖、零 `java.sql`、零线程创建。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
