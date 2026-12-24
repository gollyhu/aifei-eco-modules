# aifei-audit 需求文档

> 定位：轻量注解式操作审计 SDK。目标读者是接入 `aifei` 应用的业务开发者与审计落点实现者。

## 1. 目标

- 用一个注解（`@Audit`）或两个静态方法（`AuditKit.record*`）把一次业务动作采集为一条**不可变事件**，交给消费方自己实现的落点。
- 接入成本压到最低：一个落点实现 + `new AuditPlugin()` + 一行 `routes.scan`，**零配置键**。
- 采集永不伤业务：采集、组装、摘要、落点任一处失败都被就地隔离并留一条 WARN，业务返回值与异常语义不变。

成功标准：新应用按 README「接入三步」可在 10 分钟内跑通「标注即产事件」；模块无存储、无线程池、无第三方运行时依赖。

## 2. 功能需求

| 编号 | 需求 | 说明 |
| --- | --- | --- |
| F-01 | 注解采集 | `@Audit(action, desc, args, mask, type, out)` 标注的方法被 `AuditInterceptor` 拦截后产出一条事件；未标注方法零事件 |
| F-02 | 手动埋点 | `AuditKit.record(action, desc)` 产成功事件、`recordFailure(action, desc, error)` 产失败事件；与注解路径同事件类型、同落点、同隔离 |
| F-03 | 落点交付 SPI | 消费方实现 `AuditSink.accept(AuditEvent)`；容器内同一时刻只注册一个实现；业务线程同步直调一次、不重试 |
| F-04 | 事件模型 | `AuditEvent` 21 个只读要素，唯一 7 参分类构造；21 个扁平 getter；`tenantId` 为一等字段，不写入 `extensions` |
| F-05 | 装配与生命周期 | `AuditPlugin` 无参构造、零配置键；`setActorSupplier` / `setTraceIdSupplier` / `setTenantIdSupplier` 三个可选注入点；`start()` / `stop()` 幂等；启动时探测容器内 `AuditSink` |
| F-06 | 入参 / 返回值摘要与按位脱敏 | `args = true` 记入参摘要（`mask` 指定位只记 `<masked>`）；`out = true` 记返回值摘要；摘要超 512 字符截断；二进制与流不记内容 |
| F-07 | 失败隔离与告警 | 注入取值失败、摘要渲染或事件组装失败、落点失败均被吞掉并恰记一条模块 WARN；业务异常永远原样上抛同一实例 |

## 3. 非目标（本期不做）

- 审计存储 / 建表 / 查询接口 / 归档报表 / 展示页（展示页属示例工程）
- 线程池、异步队列、批量入库、失败重试、背压、采样
- `audit.*` 配置键、`fail-fast` 开关、`audit.enabled` 热开关（停采用 `Plugin.stop()`）
- 摘要正则扫描与字段级脱敏策略、容器元素与二进制内容摘要、业务码失败判定 SPI
- 终端 / 渠道 / 服务端实例解析（`terminal` / `access` / `serverInstance` 字段保留，模块不采集，由落点侧补齐）
- 事件构造扩展点（自定义构造实现、上下文访问器接口）
- 多实例协调与全局唯一事件号、与 `sa-token` / `mq` / `trace` 的硬依赖

## 4. 验收标准

| 编号 | 验收标准 |
| --- | --- |
| AC-01 | 标注 `@Audit(action = "order.cancel")` 的方法被调用一次，落点恰收到 1 条 `action="order.cancel"` 的成功事件 |
| AC-02 | 同包内未标注方法调用后零事件；`@Audit` 未装配或已停止时不产事件、不抛异常 |
| AC-03 | 标注方法抛业务异常时：事件照常产出且 `result=FAILURE`、`errorCode`/`errorMessage` 取自异常，业务异常实例原样上抛 |
| AC-04 | 事件 `eventId` 为 32 位十六进制、并发采集去重后数量等于采集次数；`occurredAt` 取动作开始时刻且 > 0；`elapsedMillis` 覆盖业务耗时且非负 |
| AC-05 | 事件 21 个字段全 `final`、21 个扁平 getter 与字段逐一对应、无 setter、无分组访问器；嵌套类型恰 11 个；唯一 public 7 参分类构造器 |
| AC-06 | `tenantId` 只由 `Identity` 承载并经 `getTenantId()` 读取，不写入 `extensions`；未注入 `setTenantIdSupplier` 时为 `null` |
| AC-07 | `AuditKit.record(action, desc)` 产出成功事件（耗时 0、摘要为 `null`）；`recordFailure(action, desc, error)` 产出失败事件且错误码 / 消息取自异常 |
| AC-08 | 落点异常被隔离：业务返回值与异常不变，落点恰被调用一次（不重试），模块恰记一条 WARN |
| AC-09 | 注入的 supplier 取值落到 `actorId` / `traceId` / `tenantId`；supplier 抛异常时该字段为 `null`、事件照常产出、恰记一条 WARN |
| AC-10 | 未启动 / 已停止 / 启动时容器无 `AuditSink` 三种状态运行期一致：注解与方法调用均不产事件、不抛异常；无落点启动时恰记一条 WARN 且不重复 |
| AC-11 | `start()` / `stop()` 幂等；停止后注解与手动两条路径立即停采；再次 `start()` 可恢复采集 |
| AC-12 | 注解路径默认口径：`actionType=OTHER`（不由动作码推导）、`module`/`actorName`/`target`/摘要/`terminal`/`access`/`serverInstance` 为 `null`、`extensions` 为空 map |
| AC-13 | 空白 `desc`（含注解）归一为 `null`；空白 `action` 在注解路径被隔离（不产事件、恰一条 WARN），在手动路径抛 `IllegalArgumentException("action 不能为空白")` |
| AC-14 | 手动路径参数校验：`action` 空白抛 `IllegalArgumentException("action 不能为空白")`，`recordFailure` 的 `error` 为 `null` 抛 `IllegalArgumentException("error 不能为 null")` |
| AC-15 | `args = true` 的入参摘要逐位拼接 `#0=o-1;#1=42`（位间 `;`）；`mask` 命中位渲染 `#i=<masked>` 且原文不出现在摘要；`mask` 含越界 / 重复 / 乱序下标不抛错且正确脱敏；`null` 入参渲染 `#i=<null>`；无入参方法或 `args` 缺省时 `inSummary` 为 `null` |
| AC-16 | `out = true` 的返回值摘要：标量取文本，`Collection` / `Map` / 数组记 `类型名[size=N]`（如 `ArrayList[size=2]`、`int[size=3]`）；`null` 返回值与 `File` / `Path` / `byte[]` / `ByteBuffer` / `InputStream` / `OutputStream` / `Reader` / `Writer` 为 `null`；`out` 缺省为 `null` |
| AC-17 | 业务失败时 `outSummary` 为 `null` 而 `args = true` 的 `inSummary` 照常记录，`result=FAILURE`、`errorCode` 为异常类全名；超过 512 字符的入参 / 返回值摘要截断为 512 字符且以 `...` 结尾；入参 `toString()` 抛异常时业务正常返回、不产事件、恰记一条 WARN |
| AC-18 | `type` 显式声明时事件 `actionType` 取声明值（如 `DELETE`），未声明时兜底 `OTHER` 且不按动作码推导；此时 `module`/`target`/`terminal`/`access`/`actorName`/`serverInstance` 仍为 `null`、`extensions` 为空 map |
| AC-19 | 落点运行在业务线程：事件组装与业务方法同线程；落点异常不影响业务结果 |
| AC-20 | 注入 `setTraceIdSupplier` 时事件 `traceId` 与当前请求链路标识一致；未注入时为 `null` |
| AC-21 | 业务异常在拦截器处先产事件后原样上抛，冒泡实例与业务抛出实例同一（`assertSame`）；嵌套标注调用内部事件先交付、不做去重 |
| AC-22 | 门禁通过：单包 6 文件、public 顶层类型精确集合、时钟 / 事件号单点、框架与日志引用落点、无 `java.sql`/线程/生态引用、Java 8 与 pom 依赖边界、`new AuditEvent(` 单点、分类值对象只读、`AuditInterceptor` 恰一个无参 public 构造 |

## 5. 假设与约束

- 消费方使用 `aifei` 1.1.2+ 的 `AopKit` 注册落点、`routes.scan` 挂载 `AuditInterceptor`，且审计拦截器位于拦截器数组首位（顺序颠倒时审计失效，模块无法检测）。
- 落点实现接受「业务线程同步、单条直调、不重试」的契约；需要异步或批量时在落点内部自行缓冲。
- 事件号仅承诺模块内唯一（32 位十六进制 UUID），不承诺跨实例全局唯一。
- 运行期需由应用装配 `LogFactory`，否则告警静默放弃（不影响业务）。
