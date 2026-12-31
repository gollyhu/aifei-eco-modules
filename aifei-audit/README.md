# aifei-audit

给 aifei 应用补上**操作审计**：把「谁在何时对什么做了什么、结果如何」采集为一条不可变事件，交给你自己实现的落点。

## 1. 定位与场景

注解式操作审计 SDK：业务只加一个 `@Audit` 注解（或调用一次 `AuditKit`），采集、事件组装、失败隔离与交付由模块统一负责。

- 适合：需要留下可追溯的操作记录、结果由业务自己决定写日志 / 落库 / 推消息的场景；想用同一套事件口径同时覆盖注解与手动埋点。
- 不适合：需要内置审计存储与建表、查询展示 API、归档报表、采样、异步队列与批量入库、失败重试、业务码失败判定（这些都由落点侧或其它组件承担）。
- 坐标 `io.github.gollyhu:aifei-audit`，单包 `cn.hg.aifei.audit`，运行时 JDK 8 及以上
- 零配置键、零存储、零线程池、零第三方运行时依赖：只依赖框架内核 `cn.aifei:aifei`（`provided`，不向下游传递），日志经框架日志门面输出
- 公共面恰 6 个顶层类型：`Audit`（注解）、`AuditEvent`（事件）、`AuditInterceptor`（采集拦截器）、`AuditKit`（手动埋点与事件组装唯一落点）、`AuditPlugin`（装配入口）、`AuditSink`（落点 SPI）

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-audit</artifactId>
</dependency>
```

`<version>` 由消费方依赖管理统一给出（如导入平台 BOM）。`cn.aifei:aifei` 需应用自带（本模块对它是 `provided`）。

### 2.2 注册落点（唯一的必填 SPI）

```java
public final class AuditLogSink implements AuditSink {

    private final Log log = Log.get(AuditLogSink.class);   // cn.aifei.log.Log（框架日志门面）

    @Override
    public void accept(AuditEvent event) {
        // 同步、同线程直写：落库请自行缓冲，不要在方法内做阻塞 IO
        log.info("[audit] " + event.eventId() + " " + event.actionCode()
                + " " + event.result().code() + " ms=" + event.elapsedMillis());
    }
}
```

同一时刻只能注册一个实现：

```java
AopKit.get().addSingletonObject(AuditSink.class, new AuditLogSink());
```

### 2.3 装配插件与采集拦截器

```java
// ① 装配插件：无参构造，三个 supplier 按需注入（未注入即该维度为 null）
plugins.add(new AuditPlugin()
        .setActorSupplier(CurrentUser::id)             // 操作人 id
        .setTraceIdSupplier(TraceKit::getTraceId)      // 链路标识（模块不依赖 aifei-trace）
        .setTenantIdSupplier(TenantContext::id));      // 租户标识，注解与手动两条路径同时生效

// ② 采集拦截器必须第一个传入（下标 0 即最外层），且只有这一种写法
routes.scan("com.example.biz", new AuditInterceptor());
```

拦截器必须首个注册，这一点是硬约束：顺序颠倒时审计完全失效（不是少记字段，而是一条都不记），详见 [6.1](#61-拦截器必须第一个注册)。

### 2.4 写一个被审计的方法，看到第一个结果

```java
@Audit(action = "order.cancel", desc = "取消订单")
public void cancel(String orderId) {
    // 业务代码不变
}
```

调用一次后，落点会同步收到一条事件：`eventId()` 为 32 位十六进制、`occurredAt()` 非 `0`、`actionCode()` 为 `order.cancel`、`result()` 为 `SUCCESS`。完整核对项见 [7.2](#72-启动验证清单)。

## 3. 常用用法

### 3.1 声明采集范围：`@Audit` 六属性

```java
@Audit(action = "order.cancel", desc = "取消订单", args = true, mask = {1},
       type = AuditEvent.ActionType.DELETE, out = true)
public String cancel(String orderId, String token) { ... }
```

| 属性 | 缺省 | 语义 |
| --- | --- | --- |
| `action` | 必填 | 动作码，不得为空白；空白动作码在运行期隔离告警且不产事件 |
| `desc` | `""` | 人读描述，空白归一为 `null` |
| `args` | `false` | 是否记录本方法入参摘要 |
| `mask` | `{}` | 不记录原文的参数位（0-based 下标）；越界下标在采集期忽略、不抛错 |
| `type` | `OTHER` | 动作类型，只能显式声明，不由动作码推导 |
| `out` | `false` | 是否记录本方法返回值摘要；业务失败时不记录 |

### 3.2 摘要口径

模块内唯一实现，无配置键、无开关：

- 入参摘要按位拼接 `#i=渲染值`，位间以 `;` 分隔（如 `#0=o-1;#1=<masked>`）；命中 `mask` 的位渲染 `<masked>`，`null` 入参渲染 `<null>`；无入参或 `args = false` 时为 `null`
- 返回值摘要只记标量文本或容器规模：`Collection` / `Map` / 数组记 `类型名[size=N]`（如 `ArrayList[size=2]`、`int[size=3]`）；`null` 返回值、`File` / `Path` / `byte[]` / `ByteBuffer` / `InputStream` / `OutputStream` / `Reader` / `Writer` 一律不记内容
- 摘要超过 512 字符时截断为前 509 字符 + `...`（截断不抛错）

### 3.3 手动埋点

```java
AuditKit.record("order.batch", "批量任务项");                 // 成功事件，耗时恒 0
AuditKit.recordFailure("order.batch", "批量任务项", error);    // 失败事件，错误码/消息取自异常
```

公共面 2 个方法，与注解路径共用同一组装实现、同一落点、同一隔离策略；差异只有：不带摘要、耗时恒 `0`、`actionType` 恒 `OTHER`（动态标识放在 `desc` 里即可）。

### 3.4 读事件：`AuditEvent`

`AuditEvent` 是 21 个只读要素组成的不可变事件：标识（`eventId` / `occurredAt` / `traceId` / `tenantId`）、主体（`actorId` / `actorName`）、动作（`action` 经 `actionCode()` / `actionType` / `module` / `desc` / `target`）、来源（`terminal` / `access` / `serverInstance`）、结果（`result` / `errorCode` / `errorMessage` / `elapsedMillis`）、参数（`inSummary` / `outSummary`）与 `extensions`。完整字段顺序、唯一 7 参分类构造 `AuditEvent(Identity, Actor, ActionInfo, Source, Outcome, Params, Map<String, String>)`、嵌套类型与 `toString` 格式见 [docs/design.md](docs/design.md) §3。

- 动作码必填且不得空白；`actionType` 缺省 `OTHER`，不由 `action` 推导；事件号模块内唯一（32 位十六进制），发生时刻取动作开始时刻，耗时为单调时钟差且不含采集与落点耗时
- 业务异常即 `FAILURE`（`errorCode` 取异常类全名、`errorMessage` 取 `getMessage()`），正常返回即 `SUCCESS`
- 默认只填动作码、描述、动作类型、结果、错误、事件号、时刻、耗时、`actorId`、`traceId`、`tenantId` 与显式声明的摘要，其余维度为 `null` 或空 map；`extensions` 永不为 `null`（空白键值条目丢弃、保留插入序、不可修改视图），`tenantId` 只经 `tenantId()` 读取
- 统计、检索与落库键一律取 `code()`（如 `DELETE` / `SUCCESS`），`label()` 只进展示层
- 渠道 `access().channel()` 取 9 值闭集，由落点侧赋值：`WEB_BROWSER`（Web 浏览器）、`MOBILE_APP`（手机 App）、`MINI_PROGRAM`（小程序）、`OPEN_API`（开放 API）、`BATCH_JOB`（批量任务）、`MQ_CONSUMER`（消息消费）、`SCHEDULER`（定时任务）、`PC_APP`（PC 客户端）、`OTHER`（其他，无法归类的入口）；浏览器访问不分设备（PC 与手机浏览器同归 `WEB_BROWSER`），OS 差异记在 `Terminal.os`
- 消费方不得自行 `new AuditEvent(...)`（测试除外）。7 参分类构造器为 `public` 只是 Java 跨包可见性的硬约束，自行构造会绕过模块对事件号与发生时刻的管控；事件只能经 `@Audit` 或 `AuditKit` 产生

## 4. 深入使用

本模块零配置键：每个场景只改装配与业务代码，不改配置。

### 4.1 取消订单：记摘要但脱敏令牌

业务问题：售后要能追溯「谁取消了哪张订单、为什么失败」，但令牌不能落进审计。

```java
@Audit(action = "order.cancel", desc = "取消订单", args = true, mask = {1}, out = true)
public String cancel(String orderId, String token) {
    return orderService.cancel(orderId, token);
}
```

落点收到的 `inSummary()` 为 `#0=o-1;#1=<masked>`、`outSummary()` 为返回值文本；业务抛异常时事件照常产生，`result()` 为 `FAILURE`、`outSummary()` 为 `null`，异常实例原样上抛。

会影响这段业务的语义：`mask` 只对点名的位生效（未点名的位按原值记录）；`out = true` 时返回值摘要只记标量文本或容器规模，不记容器元素与二进制 / 流内容。

### 4.2 批量任务失败：动态标识走手动埋点

业务问题：批量任务没有固定的动作码，失败时要留下可查的失败原因。

```java
try {
    batchService.run(jobName);
    AuditKit.record("order.batch", "批量任务：" + jobName);
} catch (RuntimeException e) {
    AuditKit.recordFailure("order.batch", "批量任务：" + jobName, e);
    throw e;
}
```

`recordFailure` 的 `errorCode` / `errorMessage` 取自传入的异常，与注解路径口径一致；两种埋点写进同一落点，无需区分处理。

会影响这段业务的语义：手动埋点不带入参 / 返回值摘要、`elapsedMillis` 恒 `0`、`actionType` 恒 `OTHER`。

### 4.3 按动作分发到不同下游

业务问题：支付类动作要单独告警，其余动作只记日志；容器又只允许注册一个 `AuditSink`。

```java
public final class RoutingAuditSink implements AuditSink {

    private final AuditSink logSink = new LogAuditSink();
    private final AuditSink alarmSink = new AlarmAuditSink();

    @Override
    public void accept(AuditEvent event) {
        if (event.actionCode().startsWith("pay.")) {
            alarmSink.accept(event);
            return;
        }
        logSink.accept(event);
    }
}
```

容器里注册 `RoutingAuditSink` 一个实现即可：分发规则与运行期切换都由你自己的 sink 承担（内部持有多个委托按需路由，或持有一个可替换的委托字段），容器拒绝同类型二次注册；委托实现要点见 [6.2](#62-落点契约必读)。

会影响这段业务的语义：`accept` 在业务方法所在线程同步调用，分发里做的任何阻塞都会直接算进业务耗时。

## 5. 高级使用

### 5.1 与 trace / 租户上下文集成

`AuditPlugin` 的三个 supplier 是唯一的维度注入方式：`setActorSupplier` 落 `actorId`、`setTraceIdSupplier` 落 `traceId`、`setTenantIdSupplier` 落 `tenantId`。三者对注解路径与 `AuditKit` 手动埋点同时生效；未注入即该维度为 `null`，模块不依赖 `aifei-trace`、也不读线程上下文。

### 5.2 扩展字段 `extensions`

`extensions` 是落点侧补充自定义维度的唯一入口：空白键值条目丢弃、保留插入序、返回不可修改视图，且永不为 `null`。模块不做脱敏、不做截断，敏感数据与超长文本由业务方自负（见 [6.4](#64-能力边界与已知限制)）。

### 5.3 停采而不拆装配

对已注册的 `Plugin` 调用 `stop()`（幂等）：生效快照即刻清除，已注册的拦截器与手动埋点随后立即不产事件，业务返回值不变。仅需临时停止采集时不必拆装配，详见 [6.3](#63-两态语义)。

## 6. 注意事项与技术难点

### 6.1 拦截器必须第一个注册

`routes.scan("com.example.biz", new AuditInterceptor())` 中审计拦截器必须是首个拦截器（下标 0 即最外层）。顺序颠倒时审计完全失效（不是少记字段，而是一条都不记）。

### 6.2 落点契约（必读）

- 在业务方法所在线程同步调用：无线程池、无队列、无批量、无重试、无死信；落点慢即业务慢
- 落点须线程安全、不加锁、不回调业务方法（否则递归采集）
- `AuditSink` 同一时刻只能注册一个实现；需要按动作分发或运行期切换时，在自己的 sink 内实现「可切换委托 sink」（容器拒绝同类型二次注册）
- 落点异常一律就地吞掉并记一条模块日志（无 `fail-fast` 开关），业务返回值与异常语义不变

### 6.3 两态语义

| 状态 | 注解路径 | `AuditKit.record*` | 模块日志 |
| --- | --- | --- | --- |
| 未启动 / 已停止 / 启动时容器无 `AuditSink` | 不采集、不抛、返回值不变 | 静默返回 | 启动时无落点恰一条告警，运行期不重复 |
| 已启动且探测到落点 | 采集一条事件并交付落点 | 同左 | 采集 / 交付失败各恰一条告警 |

`start()` / `stop()` 幂等；停止即清空生效快照，已注册的拦截器与手动埋点随后立即不产事件。

### 6.4 能力边界与已知限制

模块不提供：审计存储与建表、查询展示 API、归档报表、采样、异步队列与背压、批量入库、失败重试、业务码失败判定、配置开关与热降级（用 `Plugin.stop()` 代替）、终端与渠道解析、多实例协调与全局事件号。模块不提供任何查询接口，展示页属示例工程。

| 已知限制 | 影响与规避 |
| --- | --- |
| 未声明 `args` / `out` 时不记摘要 | 需要取证时在注解上显式声明；不记的内容落点侧无从补采 |
| 入参摘要只对命中 `mask` 的位脱敏 | 敏感入参一律用 `mask` 指定位；不要把敏感值放在未脱敏位 |
| 返回值摘要不记容器元素与二进制 / 流内容 | 元素内容需由落点侧依业务自行补采 |
| `module` / `actorName` / `target` / `terminal` / `access` / `serverInstance` 恒为空 | 由落点侧从当前请求上下文补齐 |
| `extensions` 不脱敏、不截断 | 由业务方自负：不要把敏感数据或超长文本放进扩展表 |

### 6.5 下线与回滚

模块无外部存储、无后台线程，下线即拆装配：移除依赖 → 移除 `plugins.add(new AuditPlugin(...))` 与 `routes.scan(...)` 中的 `new AuditInterceptor()` → 移除容器内 `AuditSink` 注册。仅需临时停止采集时不必拆装配：对已注册的 `Plugin` 调用 `stop()`（幂等，生效快照即刻清除）。

## 7. 参考

### 7.1 公共面速查

| 类型 | 作用 |
| --- | --- |
| `@Audit(action, desc, args, mask, type, out)` | 声明式采集，六属性见 [3.1](#31-声明采集范围audit-六属性) |
| `AuditEvent` | 21 个只读要素组成的不可变事件，读取口径见 [3.4](#34-读事件auditevent) |
| `AuditInterceptor` | 采集拦截器，唯一写法 `new AuditInterceptor()`，须首个注册 |
| `AuditKit` | 手动埋点 `record` / `recordFailure`，同时是事件组装、事件号、时钟、隔离与交付的实现点 |
| `AuditPlugin` | 装配入口：无参构造，三个 supplier 按需注入，`start()` / `stop()` 幂等 |
| `AuditSink` | 落点 SPI：`void accept(AuditEvent event)`，同一时刻只能注册一个实现 |

配置键：本模块**零配置键**（无 `audit.*` 键、无开关）。

### 7.2 启动验证清单

调用一次标注方法后核对落点收到的 `AuditEvent`：

- 事件恰到达一次（同步、同线程），`eventId()` 为 32 位十六进制、`occurredAt()` 非 `0`
- 注入的三个 supplier 取值分别落到 `actorId()` / `traceId()` / `tenantId()`；未注入的维度为 `null`；`extensions()` 恒非 `null`
- 声明 `args = true` 时 `inSummary()` 形如 `#0=o-1;#1=<masked>`；声明 `out = true` 且业务成功时 `outSummary()` 有值
- 业务抛异常时事件照常产生、`result()` 为 `FAILURE`、`outSummary()` 为 `null`、异常实例原样上抛；落点抛异常不改变业务返回值

### 7.3 常见问题

- **落点一条事件都收不到**：先查拦截器是否首个注册（[6.1](#61-拦截器必须第一个注册)），再查插件是否已启动、容器里是否注册了 `AuditSink`（[6.3](#63-两态语义)）。
- **`inSummary()` / `outSummary()` 为 `null`**：注解未声明 `args = true` / `out = true`，或业务失败时 `out` 不记（[3.1](#31-声明采集范围audit-六属性)）。
- **`module` / `actorName` / `target` / `terminal` / `access` / `serverInstance` 为空**：模块不采集这些维度，由落点侧补齐（[6.4](#64-能力边界与已知限制)）。
- **统计时用了 `label()` 对不上**：统计、检索与落库键一律取 `code()`，`label()` 只进展示层（[3.4](#34-读事件auditevent)）。
- **落点抛异常会不会影响业务**：不会，落点异常就地吞掉并记一条模块日志（[6.2](#62-落点契约必读)）。

### 7.4 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 事件模型、采集口径、装配与门禁（契约与决策的事实来源） |
| [docs/testing.md](docs/testing.md) | 测试策略与用例清单 |
| [AGENTS.md](AGENTS.md) | 开发约束与验证命令 |

端到端示例：`aifei-audit-demo` 覆盖注解采集、手动埋点、落点切换、失败事件、`traceId` 关联与错误态；把所演示的库装入本地仓库后执行 `aifei-audit-demo/start-demo.bat`（Windows），打开 `http://localhost:18160/`。

## 极简设计

- 单包 6 个文件：6 个 public 顶层类型，无子包、无扩展点、无包内实现类；事件组装、摘要与截断、事件号、时钟、隔离与交付全部收敛在 `AuditKit`。
- 两个业务入口：声明式 `@Audit(action, desc, args, mask, type, out)` 与手动 `AuditKit.record*`，共用 `AuditKit` 这一个事件组装 / 事件号 / 时钟 / 隔离 / 交付实现点。
- 租户是一等字段：`tenantId` 归入 `Identity`、经 `tenantId()` 读取，不藏在 `extensions` 里；来源经 `setTenantIdSupplier` 注入，不新增配置键。
- 接入形态唯一：拦截器无字段、隐式无参构造，`routes.scan(..., new AuditInterceptor())` 一种写法；没有构造扩展点，也没有第二个可注入实现。
- 零配置、零开关：装配只有无参构造与三个 supplier，无任何 `audit.*` 配置键、无 `fail-fast` 双分支；需要停采就 `stop()`。
- 同步直写、明确取舍：事件在业务线程同步交付落点，落点慢则业务慢；落点失败就地隔离并记一条 WARN，业务异常永远原样上抛。
- 依赖克制：零第三方运行时依赖、零 `java.sql`、零线程创建、零标准输出。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
