# aifei-audit 设计文档（契约事实来源）

> 坐标 `io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT`；单包 `cn.hg.aifei.audit`；Java 8（class major 52）；`cn.aifei:aifei:1.1.2` 为 `provided`；零第三方 compile / runtime 依赖。
> 本文是契约事实来源：公共面、事件模型、采集链路、失败隔离与门禁判据均以本文为准；测试用例见 `testing.md`。

---

## 1. 定位与边界

把「谁在何时对什么做了什么、结果如何」在业务线程上采集为一条不可变 `AuditEvent`，同步交给消费方实现的 `AuditSink`。模块只做采集、摘要与交付，不做存储、查询、队列、重试、配置开关与业务码判定。

| 约束 | 口径 |
| --- | --- |
| 依赖 | `cn.aifei:aifei`（`provided`）+ junit（`test`）；零第三方 compile / runtime |
| 线程 | 零线程创建；事件在业务方法所在线程同步交付落点 |
| 存储 | 零 `java.sql.`、零文件、零网络 |
| 日志 | 经 `cn.aifei.log.Log` 门面输出 `WARN`，前缀 `[aifei-audit] `；禁标准输出与日志绑定 |
| 配置 | 零配置键；装配只有无参构造与 3 个 supplier 注入点 |

## 2. 公共面（6 个文件，单包）

| 文件 | 可见性 | 职责 |
| --- | --- | --- |
| `Audit.java` | public | 注解 `@Audit(action, desc, args, mask, type, out)`：动作码必填，其余五属性带缺省 |
| `AuditEvent.java` | public | 不可变事件：21 字段 / 11 嵌套类型 / 唯一 7 参分类构造 |
| `AuditInterceptor.java` | public | 采集拦截器（`Interceptor`）：无字段、隐式 public 无参构造；读 `@Audit`、计时、捕获业务异常后原样上抛 |
| `AuditKit.java` | public | 手动埋点门面 + 摘要 / 事件组装 / 事件号 / 时钟 / 隔离 / 交付的唯一实现点，唯一的 `new AuditEvent(` 调用点 |
| `AuditPlugin.java` | public | 装配入口（`Plugin`）：无参构造、3 个 supplier、`start()` / `stop()` 幂等 |
| `AuditSink.java` | public | 落点 SPI：`void accept(AuditEvent event)` |

`AuditKit` 公共方法仅 `record(String action, String desc)` 与 `recordFailure(String action, String desc, Throwable error)`；包内入口为 `emit(Audit spec, Object[] args, Object returnValue, Throwable businessFailure, long occurredAt, long elapsedMillis)`。

## 3. 事件模型

### 3.1 字段与构造

`AuditEvent` 恰 21 个 `private final` 实例字段，声明顺序与 21 个扁平访问器一一对应：

```
eventId occurredAt action actionType module desc actorId actorName target inSummary outSummary
result errorCode errorMessage elapsedMillis traceId tenantId terminal access serverInstance extensions
```

- 唯一 public 构造器：`AuditEvent(Identity, Actor, ActionInfo, Source, Outcome, Params, Map<String, String>)`
- 嵌套类型恰 11 个：枚举 `Result` / `ActionType` / `Channel`；值对象 `Terminal` / `Access`；构造分类 `Identity` / `Actor` / `ActionInfo` / `Source` / `Outcome` / `Params`
- 6 个分类值对象只作构造参数载体，不设分组访问器；均为叶子：无嵌套类型、无 Builder、无 setter、不覆写 `equals` / `hashCode`
- 构造校验：6 个分组 `null` 抛 `<name> 不能为 null`；`Identity` 校验 `eventId 不能为空白`；`ActionInfo` 校验 `action 不能为空白` / `actionType 不能为 null`；`Outcome` 校验 `result 不能为 null`
- `tenantId` 只由 `Identity` 承载并经 `tenantId()` 读取，`extensions` 为 `null` 视同空 map；`extensions` 防御性拷贝、空白键值丢弃、保留插入序、返回不可修改视图
- 访问器命名：按根 `AGENTS.md`「值对象访问器默认不带 `get` 前缀」，21 个扁平访问器与 21 个字段一一对应且不带 `get` 前缀（`action` 字段的访问器为 `actionCode()`，如 `eventId()` / `actionCode()` / `inSummary()`）；8 个值对象的访问器同样与字段同名、不带 `get` 前缀（如 `ip()` / `channel()` / `actorName()`）；枚举的 `code()` / `label()` 与 `Result.isFailure()` 保持原样；不保留 `getXxx()` 兼容重载
- `toString()` 逐项输出 21 个要素（`actionType` / `result` 取 `code()`，`traceId` 之后为 `tenantId` 段，扩展渲染为 `{k=v; ...}` 或 `{}`）
- 渠道闭集：`Channel` 9 个取值的声明顺序即码值快照顺序：`WEB_BROWSER`（Web 浏览器）/ `MOBILE_APP`（手机 App）/ `MINI_PROGRAM`（小程序）/ `OPEN_API`（开放 API）/ `BATCH_JOB`（批量任务）/ `MQ_CONSUMER`（消息消费）/ `SCHEDULER`（定时任务）/ `PC_APP`（PC 客户端）/ `OTHER`（其他）
- 渠道语义：浏览器访问不分设备，PC 与手机浏览器同归 `WEB_BROWSER`；`MOBILE_APP` 仅指手机 App；`PC_APP` 指 PC 客户端；OS 差异看 `Terminal.os`，与渠道一样由落点侧补齐；无法归类的入口统一记 `OTHER`
- 渠道码值变更：封版前（`1.0.0-SNAPSHOT`，无已发布消费者）将 `WEB_CONSOLE` 改为 `WEB_BROWSER`（label「Web 浏览器」）、`MOBILE` 改为 `MOBILE_APP`（label「手机 App」），新增 `PC_APP`（label「PC 客户端」）并置于 `OTHER` 之前使 `OTHER` 居末（`OTHER` / `PC_APP` 的 ordinal 互换，`code()` 不变），其余 5 值名称、label 与顺序不变；本地若已按旧码值 `WEB_CONSOLE` / `MOBILE` 落库，需清理或迁移

### 3.2 采集口径

`AuditKit#event` 只填动作、结果、事件号、时刻、耗时、操作人 id、`traceId`、`tenantId`，加上按 `@Audit` 声明计算的摘要：

| 字段 | 取值 |
| --- | --- |
| `eventId` | 32 位十六进制 UUID（模块内唯一） |
| `occurredAt` / `elapsedMillis` | 动作开始时刻（epoch 毫秒）/ 单调时钟差，负数归一 `0`；手动埋点耗时恒 `0` |
| `action` / `desc` | 注解 `action` 或手动埋点第 1 参 / 注解 `desc` 或手动埋点第 2 参；`action` 空白在采集期被隔离，`desc` 空白归一 `null` |
| `actionType` | 注解 `type`；手动埋点恒 `OTHER`；一律不由动作码推导 |
| `result` | 业务未抛异常即 `SUCCESS`，否则 `FAILURE` |
| `errorCode` / `errorMessage` | 失败时为异常类全名 / `getMessage()`，成功为 `null` |
| `inSummary` | `args = true` 时为入参摘要，否则 `null`；手动埋点恒 `null` |
| `outSummary` | `out = true` 且业务未抛异常时为返回值摘要，否则 `null`；手动埋点恒 `null` |
| `actorId` / `traceId` / `tenantId` | 对应 supplier 取值；未注入或取值失败为 `null`，空白归一 `null` |
| 其余（`module` / `actorName` / `target` / `terminal` / `access` / `serverInstance` / `extensions`） | 恒 `null` 或空集合，模块不采集，由落点侧补齐 |

### 3.3 摘要口径

- 入参摘要：按位拼接 `#i=渲染值`，位间以 `;` 分隔；`null` 入参渲染 `<null>`；命中 `mask` 的位渲染 `<masked>`（`mask` 为 `null`、重复、乱序、越界均不抛错，越界下标不影响其余位）；`args` 为 `null` 或空数组时返回 `null`
- 返回值摘要：`null` 与 `File` / `Path` / `byte[]` / `ByteBuffer` / `InputStream` / `OutputStream` / `Reader` / `Writer` 返回 `null`（二进制判定先于数组与容器分支）；`Collection` / `Map` / 数组记 `类型名[size=N]`（匿名类型退化为 `Collection` / `Map` / `Object[]`）；其余取 `String.valueOf(value)`
- 截断：任一摘要超过 512 字符即取其前 509 字符 + `...`，截断而非抛错

## 4. 采集链路

### 4.1 注解路径

`AuditInterceptor.intercept(Invocation inv)`：读 `inv.getMethod()` 上的 `@Audit`；未标注、方法为 `null` 或 `AuditPlugin.active() == null` 时直接 `inv.invoke()`。否则取 `startNanos` / `occurredAt` → `try { inv.invoke(); } catch (Throwable businessFailure) { emit(spec, args, null, businessFailure, occurredAt, elapsed); throw businessFailure; }` → `emit(spec, args, inv.getReturnValue(), null, occurredAt, elapsed)`。业务异常永远原样上抛（同一实例），无 `finally` 块。

`AuditInterceptor` 无字段、无显式构造器（隐式 public 无参构造，恰一个 public 构造器）；接入只有 `routes.scan(..., new AuditInterceptor())` 一种。

### 4.2 手动埋点路径

`AuditKit.record(action, desc)` / `recordFailure(action, desc, error)` 先校验参数（`action 不能为空白` / `error 不能为 null`），再经私有 `emitManual` 组装成功 / 失败事件（`actionType = OTHER`、无摘要、`elapsedMillis = 0`）。未装配时校验通过后静默返回。

### 4.3 共用组装与交付

`emit`/`emitManual` → `AuditPlugin.active() == null` 直接返回 → `deliver(plugin, supplier)`：`supplier.get()` 内在 `AuditKit#event` 生成事件号、读注入值、算结果与错误码、组装 `AuditEvent` → 成功后 `plugin.sink().accept(event)`。组装与交付各包一层 `try/catch`，异常就地吞掉并记一条 WARN。

## 5. 装配与状态

`AuditPlugin` 无参构造，`start()` / `stop()` 幂等；`start()` 时经 `Aop.get(AuditSink.class)` 探测落点（框架对未注册类型抛异常 → 视同无落点），无落点记一条 WARN 且不发布生效快照；`stop()` 只在当前生效插件是自身时清空生效快照。

| 状态 | 注解路径 | `AuditKit.record*` | 模块日志 |
| --- | --- | --- | --- |
| 未启动 / 已停止 / 启动时无落点 | 不采集、不抛、返回值不变 | 静默返回 | 无落点启动时恰一条 WARN，运行期不重复 |
| 已启动且探测到落点 | 采集并交付 | 同左 | 采集 / 交付失败各恰一条 WARN |

## 6. 失败隔离

| 环节 | 异常处置 |
| --- | --- |
| 注入 supplier 取值 | `safeGet` 吞掉并记一条 WARN，字段为 `null`，继续采集 |
| 摘要渲染 / 事件组装抛异常（含空白动作码、入参 `toString` 抛异常） | `deliver` 吞掉并记一条 WARN，本次不产事件 |
| `AuditSink.accept` 抛异常 | `deliver` 吞掉并记一条 WARN，不重试，业务返回值与异常不变 |
| 业务方法抛异常 | 先产出 `FAILURE` 事件，再原样上抛同一异常实例 |

无 `fail-fast` 开关；`AuditKit.warn` 在日志门面不可用时静默放弃，不改用标准输出。

## 7. 门禁与验证

`MinimalBoundaryTest` 把上述纪律做成 6 组可执行断言：公共面精确集合、时钟 / 事件号单点、日志与框架引用落点、无副作用与生态引用、Java 8 与 pom 依赖边界、事件构造单点与分类值对象只读。用例清单见 `testing.md`。

## 极简设计取舍

- 单包 6 个文件、6 个 public 顶层类型：没有 `spi` / `aifei` / `internal` 子包，也没有包内实现类；消费方只需记一个包名与 6 个类型。
- 零配置键：装配只有 `new AuditPlugin()` 与三个 supplier；停采由 `Plugin.stop()` 承担，失败隔离恒生效，没有 `audit.*` 键、没有 `fail-fast` 分支、扫描规则随 `routes.scan` 校验。
- 注解六属性承担取证：`action` / `desc` / `args` / `mask` / `type` / `out` 覆盖动作码、描述、入参摘要、按位脱敏、动作类型与返回值摘要；摘要能力不靠配置开关与全局开关，也不靠扩展点自取。
- 无事件构造扩展点：`AuditKit#event` 是唯一组装点，没有可插拔的事件构造接口与上下文只读接口；接入只有 `routes.scan(..., new AuditInterceptor())` 一种，拦截器无状态、隐式无参构造。
- `AuditEvent` 保持 21 字段与分类构造：事件是落库契约，字段顺序与分类构造固定，值对象只作构造参数载体。
- 两态语义：未启动、已停止、启动时无落点三者在运行期可观测行为一致（不产事件、不抛、不重复记日志），不区分「已启动无落点」的独立告警口径。
- 无模块自有异常类型：未装配即静默返回，参数非法抛 `IllegalArgumentException`。
- 隔离入口合并：摘要 / 组装 / 组装异常隔离 / 落点交付与隔离收敛为 `AuditKit` 内的私有方法加 `AuditInterceptor` 的一处 `try/catch`，一次失败恰一条 WARN。

完整准则见 [极简设计准则](../../docs/极简设计准则.md)。
