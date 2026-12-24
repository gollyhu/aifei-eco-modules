# aifei-audit

注解式操作审计 SDK：把「谁在何时对什么做了什么、结果如何」采集为一条不可变事件，交给消费方自己实现的落点。

- 坐标 `io.github.gollyhu:aifei-audit`｜单包 `cn.hg.aifei.audit`｜运行时 JDK 8 及以上
- **零配置键、零存储、零线程池、零第三方运行时依赖**：只依赖框架内核 `cn.aifei:aifei`（`provided`，不向下游传递），日志经框架日志门面输出
- 公共面恰 6 个顶层类型：`Audit`（注解）、`AuditEvent`（事件）、`AuditInterceptor`（采集拦截器）、`AuditKit`（手动埋点与事件组装唯一落点）、`AuditPlugin`（装配入口）、`AuditSink`（落点 SPI）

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

// ② 装配插件：无参构造，三个 supplier 按需注入（未注入即该维度为 null）
plugins.add(new AuditPlugin()
        .setActorSupplier(CurrentUser::id)             // 操作人 id
        .setTraceIdSupplier(TraceKit::getTraceId)      // 链路标识（模块不依赖 aifei-trace）
        .setTenantIdSupplier(TenantContext::id));      // 租户标识，注解与手动两条路径同时生效

// ③ 采集拦截器必须第一个传入（下标 0 即最外层），且只有这一种写法
routes.scan("com.example.biz", new AuditInterceptor());
```

> **拦截器顺序是硬约束**：审计拦截器必须首个注册。顺序颠倒时审计完全失效（不是少记字段，而是一条都不记）。

### 1.1 落点最小实现（唯一的必填 SPI）

```java
public final class MyAuditSink implements AuditSink {

    private final Log log = Log.get(MyAuditSink.class);   // cn.aifei.log.Log（框架日志门面）

    @Override
    public void accept(AuditEvent event) {
        // 同步、同线程直写：落库请自行缓冲，不要在方法内做阻塞 IO
        log.info("[audit] " + event.getEventId() + " " + event.getActionCode()
                + " " + event.getResult().code() + " ms=" + event.getElapsedMillis());
    }
}
```

落点约束：在**业务方法所在线程**上被调用，须线程安全、不加锁、不回调业务方法（否则递归采集）；实现自身抛异常时按失败隔离处理（记一条模块日志），业务返回值与异常语义不变。

### 1.2 采集范围：`@Audit` 六属性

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

摘要口径（模块内唯一实现，无配置键、无开关）：

- 入参摘要按位拼接 `#i=渲染值`，位间以 `;` 分隔（如 `#0=o-1;#1=<masked>`）；命中 `mask` 的位渲染 `<masked>`，`null` 入参渲染 `<null>`；无入参或 `args = false` 时为 `null`
- 返回值摘要只记标量文本或容器规模：`Collection` / `Map` / 数组记 `类型名[size=N]`（如 `ArrayList[size=2]`、`int[size=3]`）；`null` 返回值、`File` / `Path` / `byte[]` / `ByteBuffer` / `InputStream` / `OutputStream` / `Reader` / `Writer` 一律不记内容
- 摘要超过 512 字符时截断为前 509 字符 + `...`（截断不抛错）

## 2. 事件

`AuditEvent` 有 21 个只读要素（全 `final`、无 setter），平铺为 21 个实例字段与 21 个一一对应的 getter，不设分组访问器：

`eventId`(1) `occurredAt`(2) `action`→`getActionCode()`(3) `actionType`(4) `module`(5) `desc`(6) `actorId`(7) `actorName`(8) `target`(9) `inSummary`(10) `outSummary`(11) `result`(12) `errorCode`(13) `errorMessage`(14) `elapsedMillis`(15) `traceId`(16) `tenantId`(17) `terminal`(18) `access`(19) `serverInstance`(20) `extensions`(21)

`Result` / `ActionType` / `Channel` / `Terminal` / `Access` 与 6 个构造分类值对象 `Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params` 均为 `AuditEvent` 的嵌套类型。唯一构造器为 7 参分类形式：`AuditEvent(Identity, Actor, ActionInfo, Source, Outcome, Params, Map<String, String>)`；6 个分类值对象只作构造参数载体，不设分组访问器。`tenantId` 只由 `Identity` 承载并经 `getTenantId()` 读取，不写入 `extensions`，可空、不做空白归一。

- 动作码 `action` 必填且不得空白；`actionType` 缺省 `OTHER`，**不由 `action` 推导**，需要时在注解上显式声明 `type`
- 事件号模块内唯一（32 位十六进制，不承诺跨实例全局唯一）；发生时刻取动作**开始**时刻；耗时为单调时钟差，不含采集与落点自身耗时
- 结果：业务异常即失败（`errorCode` = 异常类全名、`errorMessage` = `getMessage()`）；正常返回即成功
- 默认采集只填：动作码、描述、动作类型、结果、错误码与消息、事件号、发生时刻、耗时、操作人 id、`traceId`、`tenantId`，加上显式声明的入参 / 返回值摘要；其余维度（`module` / `actorName` / `target` / `terminal` / `access` / `serverInstance` / `extensions`）一律为 `null` 或空集合
- 空值纪律：`extensions` 无内容时为空 map、永不为 `null`；空白键或空白值在构造时丢弃并保留插入序、返回不可修改视图
- 统计、检索与落库键一律取 `code()`（如 `OTHER` / `SUCCESS`），`label()` 只进展示层

> **消费方不得自行 `new AuditEvent(...)`（测试除外）。** 7 参分类构造器为 `public` 只是 Java 跨包可见性的硬约束，并非兼容性承诺；自行构造会绕过模块对事件号与发生时刻的管控。事件只能经 `@Audit` 注解路径或 `AuditKit` 产生。

## 3. 落点契约（必读）

- 在**业务方法所在线程同步调用**：无线程池、无队列、无批量、无重试、无死信；**落点慢即业务慢**
- `AuditSink` 同一时刻只能注册一个实现；需要按动作分发或运行期切换时，在自己的 sink 内实现「可切换委托 sink」（容器拒绝同类型二次注册）
- 落点异常一律就地吞掉并记一条模块日志（无 `fail-fast` 开关），业务返回值与异常语义不变

## 4. 手动埋点

```java
AuditKit.record("order.batch", "批量任务项");                 // 成功事件，耗时恒 0
AuditKit.recordFailure("order.batch", "批量任务项", error);    // 失败事件，错误码/消息取自异常
```

公共面 2 个方法，与注解路径共用同一事件类型、同一落点、同一隔离策略。差异：① 不带入参 / 返回值摘要；② 耗时恒 `0`；③ `actionType` 恒 `OTHER`、无 `target`（动态标识放在 `desc` 里即可）。

## 5. 两态语义（实现者不得混淆）

| 状态 | 注解路径 | `AuditKit.record*` | 模块日志 |
| --- | --- | --- | --- |
| ① 未启动 / 已停止 / 启动时容器无 `AuditSink` | 不采集、不抛、返回值不变 | 静默返回 | `start()` 探测无落点时恰一条告警，运行期不重复 |
| ② 已启动且探测到落点 | 采集一条事件并交付落点 | 同左 | 采集 / 交付失败各恰一条告警 |

`start()` / `stop()` 幂等；停止即清空生效快照，已注册的拦截器与手动埋点随后立即不产事件。

## 6. 启动验证

调用一次标注方法后核对落点收到的 `AuditEvent`：

- 事件恰到达一次（同步、同线程），`getEventId()` 为 32 位十六进制、`getOccurredAt()` 非 `0`
- 注入的 `setActorSupplier` / `setTraceIdSupplier` / `setTenantIdSupplier` 取值分别落到 `getActorId()` / `getTraceId()` / `getTenantId()`，且 `getTenantId()` 不出现在 `extensions`
- 未注入的维度为 `null`；`getExtensions()` 恒非 `null`（默认空 map）
- 声明 `args = true` 时 `getInSummary()` 形如 `#0=o-1;#1=<masked>`，声明 `out = true` 且业务成功时 `getOutSummary()` 有值
- 业务抛异常时事件照常产生、`getResult()` 为 `FAILURE`、`getOutSummary()` 为 `null`、异常实例原样上抛；落点抛异常不改变业务返回值

端到端：示例工程 `aifei-audit-demo` 覆盖注解采集、手动埋点、落点切换、失败事件、`traceId` 关联与错误态；把所演示的库装入本地仓库后执行 `aifei-audit-demo/start-demo.bat`（Windows），打开 `http://localhost:18160/`。

## 7. 能力边界与已知限制

模块不提供：审计存储与建表、查询展示 API、归档报表、采样、异步队列与背压、批量入库、失败重试、业务码失败判定、配置开关与热降级（用 `Plugin.stop()` 代替）、终端与渠道解析、多实例协调与全局事件号。**模块不提供任何查询接口**，展示页属示例工程。

| 已知限制 | 影响与规避 |
| --- | --- |
| 未声明 `args` / `out` 时不记摘要 | 需要取证时在注解上显式声明；不记的内容落点侧无从补采 |
| 入参摘要只对命中 `mask` 的位脱敏，不做正则或字段级扫描 | 敏感入参一律用 `mask` 指定位；不要把敏感值放在未脱敏位 |
| 返回值摘要不记容器元素与二进制 / 流内容 | 元素内容需由落点侧依业务自行补采 |
| `module` / `actorName` / `target` / `terminal` / `access` / `serverInstance` 恒为空 | 由落点侧从当前请求上下文补齐 |
| `extensions` 不脱敏、不截断 | 由业务方自负：不要把敏感数据或超长文本放进扩展表 |

## 8. 下线与回滚

模块无外部存储、无后台线程，下线即「拆装配」：移除依赖 → 移除 `plugins.add(new AuditPlugin(...))` 与 `routes.scan(...)` 中的 `new AuditInterceptor()` → 移除容器内 `AuditSink` 注册。仅需临时停止采集时不必拆装配：对已注册的 `Plugin` 调用 `stop()`（幂等，生效快照即刻清除）。

## 极简设计

- **单包 6 个文件**：6 个 public 顶层类型，无子包、无扩展点、无包内实现类；事件组装、摘要与截断、事件号、时钟、隔离与交付全部收敛在 `AuditKit`。
- **两个业务入口**：声明式 `@Audit(action, desc, args, mask, type, out)` 与手动 `AuditKit.record*`；两者共用 `AuditKit` 这一个事件组装 / 事件号 / 时钟 / 隔离 / 交付实现点。
- **租户是一等字段**：`tenantId` 归入 `Identity`、经 `getTenantId()` 读取，不藏在 `extensions` 里；来源经 `setTenantIdSupplier` 注入，不新增配置键。
- **接入形态唯一**：拦截器无字段、隐式无参构造，`routes.scan(..., new AuditInterceptor())` 一种写法；没有构造扩展点，也没有第二个可注入实现。
- **零配置、零开关**：装配只有无参构造与三个 supplier，无任何 `audit.*` 配置键、无 `fail-fast` 双分支；需要停采就 `stop()`。
- **同步直写、明确取舍**：事件在业务线程同步交付落点，落点慢则业务慢；落点失败就地隔离并记一条 WARN，业务异常永远原样上抛。
- **依赖克制**：零第三方运行时依赖、零 `java.sql`、零线程创建、零标准输出。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
