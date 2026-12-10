# aifei-audit

注解式操作审计 SDK：把「谁在何时对什么做了什么、结果如何」采集为一条不可变事件，交给消费方自己实现的落点。

- 坐标：`io.github.gollyhu:aifei-audit`｜包名：`cn.hg.aifei.audit`
- **零存储、零线程池、零生态依赖**：只有框架内核 `cn.aifei:aifei`（`provided`），消费方必须自带

## 环境要求

| 项 | 要求 |
| --- | --- |
| 运行时 JDK | JDK 8 及以上（产物字节码目标 Java 8，更高 JDK 直接可运行） |
| 框架内核 | 需提供 `cn.aifei:aifei:1.1.2`（`provided`，不向下游传递）及其容器能力（`Aop` / `Scanner` / `Plugin` / `Prop`） |
| 第三方运行时依赖 | 无。模块零第三方 compile/runtime 依赖，也不引入日志绑定，日志经框架日志门面输出 |
| 测试依赖 | 仅 `junit`（`test` 作用域） |

## 依赖声明

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-audit</artifactId>
</dependency>
```

`<version>` 由消费方的依赖管理统一给出（如导入平台 BOM）；框架内核 `cn.aifei:aifei` 由消费方自带，本模块不向下游传递。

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

## 2. 配置项

全部配置项在插件 `start()` 时一次性解析校验，全部可选：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `audit.enabled` | `true` | 关闭时不装运行期快照，手动埋点等价「未启动」 |
| `audit.fail-fast` | `false` | 仅影响落点异常是否上抛（业务已抛异常时业务异常优先） |
| `audit.args.enabled` | `false` | 全局入参记录开关（与注解 `args` 取 OR） |
| `audit.args.max-length` | `512` | 入参摘要长度上限，`>= 0`，超限截断不抛错；同时约束 `access.entry`（设为 `0` 会同时静音两者） |
| `audit.out.enabled` | `false` | 全局返回值摘要开关（与注解 `out` 取 OR） |
| `audit.out.max-length` | `512` | 返回值摘要长度上限，`>= 0`，与入参上限各自独立 |
| `audit.module` | 空 | 事件上的业务模块标识 |
| `audit.instance` | 空 | 事件上的服务端实例标识；任意文本，空白归一为空 |
| `audit.scan.packages` | 无 | 逗号分隔包名，供启动期注解校验 |
| `audit.scan.classes` | 无 | 逗号分隔全限定类名，jar / fat-jar 场景兜底 |

不配置任何键也能启动并采集事件（扫描范围仍须由 `addScanPackages` 或 `audit.scan.*` 给出）；非法取值**启动即失败**，消息含键名与原值；键缺省取默认值，键存在但空白视同缺省。

```properties
# 开启返回值摘要并单独限长；同一进程多实例部署时给出实例标识
audit.out.enabled = true
audit.out.max-length = 256
audit.instance = order-svc-01
```

## 3. 启动验证（确认审计真的在工作）

### 3.1 打一个带注解的方法

```java
import cn.hg.aifei.audit.Audit;
import cn.hg.aifei.audit.AuditEvent.ActionType;

@Audit(action = "order.create", type = ActionType.CREATE, desc = "创建订单",
       args = true, mask = {1}, out = true)
public String createOrder(String sku, String password) { ... }
```

### 3.2 逐项核对落点收到的事件

对落点收到的 `AuditEvent` 逐项核对，全部命中即视为装配成功：

| 检查点 | 期望 |
| --- | --- |
| 事件是否到达 | 调用一次被注解方法后，`AuditSink#accept` 恰好被调用一次（同步、同线程） |
| 20 个字段可读 | `getEventId` / `getOccurredAt` / `getAction` / `getActionType` / `getModule` / `getDesc` / `getActorId` / `getActorName` / `getTarget` / `getArgsSummary` / `getOutSummary` / `getResult` / `getErrorCode` / `getErrorMessage` / `getElapsedMillis` / `getTraceId` / `getTerminal` / `getAccess` / `getServerInstance` / `getExtensions` 均可正常调用 |
| `getEventId` / `getOccurredAt` | 事件号非空、发生时刻非 `0` 且落在调用前后之间——两者有值即说明事件确实由模块工厂产出 |
| `getActionType` | 等于注解声明的类型（`CREATE`）；未声明时为 `OTHER` |
| `getTerminal` / `getAccess` | 等于 supplier 的返回值；未注入 supplier 时为 `null` |
| `getServerInstance` | 等于 `audit.instance`；未配置为 `null` |
| `getOutSummary` | 全局开关与注解 `out` 都未开启时为 `null`；开启后为返回值摘要 |
| `getExtensions` | 注解路径恒为空 map（非 `null`）；手动埋点带扩展时按传入顺序可见 |
| 失败路径 | 业务方法抛异常时事件照常产生，`getResult` 为 `FAILURE`，异常原样上抛给调用方 |
| 落点异常 | `audit.fail-fast = false` 时业务返回值不变；`true` 时落点异常上抛 |

### 3.3 端到端跑一遍

示例工程 `aifei-audit-demo` 覆盖注解采集、手动埋点、脱敏对照、落点切换、失败事件与 `traceId` 关联：先把所演示的库装入本地仓库，再执行 `aifei-audit-demo/start-demo.bat`（Windows），打开 `http://localhost:18160/`，端点含 `/audit/demo/annotated`、`/manual`、`/masked`、`/failure`、`/sink/fail`、`/sink/switch`。

## 4. 三态语义（实现者不得混淆）

| 状态 | 注解路径 | `AuditKit.record*` | 模块日志 |
| --- | --- | --- | --- |
| ① 未启动 / 启动失败 / `enabled=false` | 不采集、不抛、返回值不变 | 抛 `AuditException`（含「插件未启动或已停止」） | 不记 |
| ② 已启动、容器无 `AuditSink` | 不构造事件、直接返回 | 静默返回 | `start()` 恰一条告警，运行期不重复 |
| ③ 已停止 | 同 ① | 同 ① | 同 ① |

## 5. 事件

`AuditEvent` 20 个只读字段，顺序：事件号、发生时刻、动作码、动作类型、业务模块、描述、操作人 id / 名、目标对象、入参摘要、返回值摘要、结果、错误码、错误消息、耗时、`traceId`、来源终端、访问入口、服务端实例标识、业务私有扩展。全字段 `final`、无 setter；`Result` / `ActionType` / `Channel` / `Terminal` / `Access` 均为 `AuditEvent` 的嵌套类型（枚举与值对象）。

`action` 必填且不得为空白；`type` 缺省兜底 `OTHER`、**不由 `action` 推导**；`out` 控制本方法返回值摘要（与 `audit.out.enabled` 取 OR）；`args` / `mask` 控制入参记录与脱敏位。注解属性只接受字面量。注解路径的目标对象恒为空（模块不从入参推导），需要目标对象时用手动埋点给出。

- 事件号：模块内唯一（不承诺跨实例全局唯一）
- 发生时刻：动作**开始**时刻；耗时：单调时钟差，采集与落点自身耗时不计入
- 结果：业务异常即失败；正常返回时可由 `AuditResultJudge` 判为失败（错误码固定 `BUSINESS_CODE_FAILURE`）
- 返回值摘要：业务失败时恒为空；文件 / 二进制 / 流不记内容；集合 / Map / 数组只记规模（如 `String[size=1000]`），其余取 `String.valueOf` 后按上限截断
- 来源终端 / 访问入口：未注入即为 `null`（不造空对象、不用占位串）；业务私有扩展：无内容时为空 map，永不为 `null`
- `actionType` / `result` / `access.channel` 的统计、检索、落库键一律取 `code()`，`label()` 只进展示层

来源终端与访问入口（`terminal` / `access`）由接入方注入，模块不读 HTTP 上下文、零 HTTP 依赖：

```java
plugins.add(new AuditPlugin(prop)
        .addScanPackages("com.example.biz")
        .setTerminalSupplier(() -> new AuditEvent.Terminal(      // 7 子项全可空
                ip(), browser(), browserVersion(), os(), deviceId(), appVersion(), userAgent()))
        .setAccessSupplier(() -> new AuditEvent.Access(AuditEvent.Channel.WEB_CONSOLE, "/order")));
```

各子项取值由接入方从自己的请求上下文 / 请求头里取（上例的 `ip()` / `browser()` 等即此类取值）；取值器抛异常时该字段为 `null` 并记一条模块告警。

> **警告：消费方不得自行 `new AuditEvent(...)`。** 全参构造器（20 参）为 `public` 只是 Java 跨包可见性的硬约束，并非兼容性承诺。自行构造会绕过 `EventFactory`，事件号与发生时刻将不受模块管控（可能为空、为 `0` 或重复），从而破坏「事件号模块内唯一」与「动作开始时刻 + 单调耗时」的语义。**事件只能经注解路径（`@Audit`）或 `AuditKit` 手动埋点产生。**

## 6. 落点契约（必读）

- 落点在**业务方法所在线程同步调用**，无线程池、无内部队列、无批量、无重试、无死信
- **落点慢即业务慢**——不要在 sink 里做阻塞 IO 或等待外部系统
- `AuditSink` 同一时刻只能注册一个实现；需要按动作分发时，在自己的 sink 内分发（运行期换实现请用「可切换委托 sink」）
- 三个 SPI 实现须线程安全，不得回调业务方法（避免递归采集）

失败隔离：落点 / 操作人 / 判定任一处异常都被就地吞掉并记一条模块日志，业务返回值与异常语义不变；`fail-fast=true` 时仅在业务**正常返回**的情况下上抛落点异常。

## 7. 手动埋点与注解路径的差异

```java
AuditKit.record("order.batch", "批量任务项", "order-1");
AuditKit.recordFailure("order.batch", "批量任务项", "order-1", error);

// 显式动作类型 + 业务私有扩展
java.util.Map<String, String> ext = new java.util.HashMap<String, String>();
ext.put("tenant", "T-01");
AuditKit.record("order.import", AuditEvent.ActionType.IMPORT, "批量导入", "order-1", ext);
```

共同点：同一事件类型、同一落点、同一隔离策略。差异：① 不带入参摘要；② **不携带返回值摘要（`outSummary` 恒为 `null`）**；③ 耗时恒 `0`；④ 目标对象只能由调用方给出；⑤ `actionType` 由显式重载给出，旧重载恒 `OTHER`；⑥ 业务异常须由调用方自己捕获后再埋。

## 8. 入参脱敏

默认不记录入参。开启后按参数位（0-based 下标）剔除，摘要形如 `#0=VISIBLE-OK;#1=<masked>`，超长截断为 `...` 后缀；越界下标忽略、不抛错。不做嵌套对象遍历、正则规则库、字段注解（非目标）。

## 9. 能力边界与已知限制

模块不提供：审计存储 / 建表、查询与展示 API、归档报表、采样、异步队列与背压、批量入库、失败重试、与 sa-token / mq / trace 的硬依赖、入参深度脱敏、终端 / 渠道解析（UA 解析、请求上下文读取）、注解取值表达式、多实例协调与全局事件号。模块**不提供任何查询接口**，展示页属示例工程。

已知限制：

| 限制 | 影响与规避 |
| --- | --- |
| `terminal` 的 7 个子项不做截断 | 超长 User-Agent 会以全长写入事件。对事件体积敏感时，在 `setTerminalSupplier` 内自行裁剪后再返回 |
| 访问入口超长只能整体调大上限 | 需要更长的入口原文时调大 `audit.args.max-length`，入参摘要上限会同时放宽 |
| 手动埋点没有「带扩展的失败事件」重载 | 失败事件只记动作类型、不带扩展；需要扩展时走注解路径或自行记录 |
| `extensions` 不脱敏、不截断 | 由业务方自负：不要把敏感数据或超长文本放进扩展表 |

## 10. 下线与回滚

模块无外部存储、无后台线程，下线即「拆装配」，无需数据迁移：

1. 从消费方 `pom.xml` 移除 `aifei-audit` 依赖；
2. 删除全部 `audit.*` 配置项；
3. 移除 `plugins.add(new AuditPlugin(...))` 与 `routes.scan(...)` 中的 `new AuditInterceptor()`。

拆完必须复核两点：容器内已无 `AuditSink` 注册残留（残留只是不再产事件）、`routes.scan` 已不再传入 `AuditInterceptor`（残留则拦截器空转仍会读注解）。仅需临时停止采集时不必拆装配：置 `audit.enabled = false` 后重启，插件正常启动、不再采集，业务零改动；已注册 `Plugin` 的容器也可直接调用 `stop()`，运行期快照即刻清除（幂等）。

## 11. 非承诺 API

`cn.hg.aifei.audit.internal` 下的类型全部为 `public`——这是 Java 跨包可见性的硬约束（根包门面与 `aifei` 接入包必须调用它们），**不是兼容性承诺**：消费方不得引用 `cn.hg.aifei.audit.internal.*`，模块不保证其类型、方法或语义在后续演进中保持兼容。
