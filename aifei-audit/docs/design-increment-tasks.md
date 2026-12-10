# aifei-audit 增量实施任务分解（v1.1：20 字段事件模型）

> 契约事实来源：`docs/design.md`（§3.4 事件模型扩展为本次定稿）与 `docs/prd-increment.md`（R-10 ~ R-18 / AC-I-01 ~ AC-I-27）。
> 本文只做**文件归属**与**任务顺序**，不含实现代码。每个文件**恰好归属一个任务**，不允许跨任务并行修改同一文件。
> 破坏性前提：模块未封版，旧 15 参构造器与 `client` 直接删除，**不提供兼容层**。

---

## 1. 文件清单（每个文件归属唯一任务）

### T01 文档与门禁影响落定（设计侧，已完成）

| 文件 | 变更性质 |
| --- | --- |
| `aifei-audit/docs/design.md` | 新增 §3.4「事件模型扩展（20 字段）」；就地下修 §3.1 / §3.1.3 / §3.3 / §4 / §5.1 / §5.2 / §5.3 / §5.4 / §7 / §8 / §10 / §12.4 / §13 / §16 |
| `aifei-audit/docs/design-increment-tasks.md` | 新建（本文件） |
| `aifei-audit/AGENTS.md` | 硬约束 3 的嵌套类型清单 + 删除 `client` 后失效的表述 |

### T02 事件契约层（公共面）

| 文件 | 变更性质 |
| --- | --- |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/AuditEvent.java` | 20 字段 + 4 个新嵌套类型（`ActionType` / `Channel` / `Terminal` / `Access`）+ `Result.code()/label()` + 20 参构造器 + `extensions` 防御性拷贝 + 20 段 `toString`；删 `client` 全链路 |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/Audit.java` | 新增 `type()`（默认 `OTHER`）与 `out()`（默认 `false`）两个属性 |

### T03 采集内核与配置域

| 文件 | 变更性质 |
| --- | --- |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/AuditContext.java` | 16 个已取值字段（新增 actionType / outSummary / terminal / access / serverInstance / extensions，删 client） |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/EventFactory.java` | 按 20 参顺序映射（构造唯一定义点不变） |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/Truncator.java` | 新增 `static String out(Object value, int maxLength)`，复用既有 `truncate`；`summary` 不动 |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/SafeInvoker.java` | 新增 `static <T> T supplyObject(Supplier<T> supplier, String label)`（异常吞 + 恰一条 warn） |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/AuditConfig.java` | 新增 `audit.out.enabled` / `audit.out.max-length` / `audit.instance`；删 `audit.client.enabled` 与 `clientEnabled()`；更新校验顺序注释与 `parse` |

### T04 编排、装配与门面

| 文件 | 变更性质 |
| --- | --- |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/AuditAnnotations.java` | `ActionSpec` 扩为 6 属性（含 `actionType` / `out`），仍为唯一读取点 |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/AuditCollector.java` | `build` / `buildManual` 改用 20 参；`finally` 内取 `returnValue()` 生成 `outSummary`；终端/渠道/实例/扩展取值 |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/internal/AuditRuntime.java` | 7 参构造器；`clientSupplier()` → `terminalSupplier()` / `accessSupplier()` |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/AuditKit.java` | 保留 4 个旧重载（= `OTHER` + 空 map）；新增 **4 个**显式重载：`record(action, type, desc, target)`、`record(action, type, desc, target, extensions)`、`recordFailure(action, type, desc, target, error)`、`recordFailure(action, type, desc, target, errorCode, errorMessage)`（手动埋点不携带 `outSummary`） |
| `aifei-audit/src/main/java/cn/hg/aifei/audit/aifei/AuditPlugin.java` | 删 `setClientSupplier`；加 `setTerminalSupplier` / `setAccessSupplier`；装配传 7 参 |

### T05 既有测试改造（回归可用性）

| 文件 | 变更性质 |
| --- | --- |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/support/AuditTestSupport.java` | `runtime(...)` 的 5 个可空参数（`sink` / `actor` / `judge` / `trace` / `client`）改为 6 个（`sink` / `actor` / `judge` / `trace` / `terminal` / `access`），内部调 `AuditRuntime` 的 7 参构造器 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/AuditEventTest.java` | 15 参 → 20 参；`字段数应为 15` → 20；getter 断言补齐 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/AcceptanceSupplementTest.java` | `ac04` 的 `client-9` 注入与 `getClient()` 断言 → `terminal` / `access` / `serverInstance` / `extensions` |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/TraceSupplierTest.java` | 删除 `clientSupplierIsUsedOnlyWhenEnabled`；改测 `terminal` / `access` 未注入 = `null` |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/ConfigAndLifecycleTest.java` | 新增 `audit.out.max-length` 非法值、`audit.instance` 空白归一等用例；移除 client 键注入 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/AnnotationCollectTest.java` | 仅机械改：`runtime(...)` 调用点补 `access` 槽（一个 `null`），断言不动 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/IsolationTest.java` | 同上 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/ManualRecordTest.java` | 同上 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/MaskingTest.java` | 同上 |
| `aifei-audit/src/test/java/cn/hg/aifei/audit/SinkDeliveryTest.java` | 同上 |

### T06 demo 同步（20 字段展示）

| 文件 | 变更性质 |
| --- | --- |
| `aifei-audit-demo/src/main/java/cn/hg/aifei/audit/demo/feed/EventFeed.java` | 事件视图 15 → 20 字段（删 `client`，新增 5 项；`terminal` / `access` 平铺子项） |
| `aifei-audit-demo/src/main/java/cn/hg/aifei/audit/demo/service/AuditDemoService.java` | `config` 视图：`clientEnabled` → `outEnabled` / `outMaxLength` / `instance` |
| `aifei-audit-demo/src/main/java/cn/hg/aifei/audit/demo/common/DemoAppConfig.java` | 装配注入 `terminal` / `access` 固定值 supplier（静态工厂方法，不读请求上下文） |
| `aifei-audit-demo/src/main/resources/app-config.txt` | 删 `audit.client.enabled`；加 `audit.instance` / `audit.out.enabled` / `audit.out.max-length` |
| `aifei-audit-demo/src/main/webapp/assets/js/audit-demo.js` | `FIELDS` 表 15 → 20（含索引重排）；顶部状态条 chip 由 client 改为 out / instance |
| `aifei-audit-demo/src/main/webapp/view/audit/index.html` | 状态条 chip 同步（`data-chip="out"` / `data-chip="instance"`） |

### T07 新增用例落地（测试组承接）

| 文件（建议名，落地时可微调） | 对应 AC |
| --- | --- |
| `src/test/java/cn/hg/aifei/audit/AuditEventModelTest.java` | AC-I-01 / 24 / 26 |
| `src/test/java/cn/hg/aifei/audit/ActionTypeContractTest.java` | AC-I-06 / 23 |
| `src/test/java/cn/hg/aifei/audit/TerminalAccessTest.java` | AC-I-08 / 09 / 10 / 11 / 12 / 13 |
| `src/test/java/cn/hg/aifei/audit/OutSummaryTest.java` | AC-I-16 / 17 / 18 / 19 |
| `src/test/java/cn/hg/aifei/audit/ExtensionsImmutabilityTest.java` | AC-I-20 / 21 |
| `src/test/java/cn/hg/aifei/audit/InstanceConfigTest.java` | AC-I-14 / 15 |
| `src/test/java/cn/hg/aifei/audit/ManualOverloadTest.java` | AC-I-07 / 25 |

> 未列出的既有测试文件（`AnnotationScanTest` / `ArgumentResolutionTest` / `ContainerLookupTest` / `InterceptorOrderTest` 与 `support/` 其余替身）**不需要改**：它们不构造 `AuditRuntime`（或只经 `AuditPlugin` 起停）、只断言既有字段语义。若实现时发现其中一处被迫改动，说明设计跑偏，须回到 `design.md` §3.4 复核（而不是就地放宽断言）。

---

## 2. 有序任务列表

依赖：`T01 → T02 → T03 → T04 → {T05, T06, T07}`。

| 任务 | 内容 | 依赖 | 验收点 |
| --- | --- | --- | --- |
| **T01** | 文档与门禁影响落定：`design.md` §3.4 + 就地下修、`AGENTS.md`、本任务清单 | — | ① §3.4 七个子节齐备（构造纪律 / 嵌套类型 / out 管道 / 采集落点 / 配置装配 / 门禁影响 / 测试改造面）；② 20 字段顺序与 PRD §4.9 逐行一致；③ 门禁 G-01 / G-02 / G-03 / G-08 / G-09 / G-12 / G-14 / G-15 逐条给出「为何仍绿」；④ 文件清单每个文件只属一个任务 |
| **T02** | 契约层：`AuditEvent`（20 字段 + 4 嵌套类型 + 20 参构造 + `extensions` 不可变 + `toString`）、`Audit` 注解两个新属性 | T01 | ① 反射 getter 恰 20 且顺序与 §3.4.1 一致，字段全 `final`、无 setter、无 `getClient`；② 4 个嵌套类型均 `public static`，`Result`/`ActionType`/`Channel` 的 `code()` 唯一非空白、`label()` 非空白；③ `getExtensions()` 写操作抛 `UnsupportedOperationException`，外部改原 map 不影响事件；④ `extensions == null` 入参 → 空 map；⑤ `toString()` 20 段、无 `client=`、空摘要不含原文；⑥ `mvn -o compile` 此时必然红（下游未改），**以 T04 的 main 编译绿为验收** |
| **T03** | 采集内核与配置：`AuditContext`(16) / `EventFactory`(20 参映射) / `Truncator#out` / `SafeInvoker#supplyObject` / `AuditConfig` 键面 | T02 | ① `Truncator.out` 对 `File` / `byte[]` / `ByteBuffer` / 四类流 / `Path` 返回 `null`，对 `Collection` / `Map` / 数组只给规模，超长走 `truncate`；② 判定顺序「文件/二进制/流 → 集合/映射/数组 → `String.valueOf`」，`byte[]` 不落数组分支；③ `maxLength <= 0` 返回 `null`（不出现 `[args omitted]`）；④ 配置：`audit.out.enabled` 默认 false、`audit.out.max-length` 默认 512 且负数/非整数报 `configInvalid`（消息含键名与原值）、`audit.instance` 空白归 `null` 且不构成启动失败、`audit.client.enabled` 不再被识别；⑤ `"audit.` 字面量仍只在本文件（自查 `G-15` ③） |
| **T04** | 编排与装配：`AuditAnnotations` / `AuditCollector` / `AuditRuntime`(7 参) / `AuditKit`(4 旧 + 4 新) / `AuditPlugin`(两个 supplier) | T03 | ① 注解路径与手动路径产出同一 `AuditEvent` 类型、同一 sink、20 字段同源；② `outSummary` 仅在 `out.enabled \|\| @Audit(out=true)` 且业务成功时非 `null`，且取自 `finally` 内的 `inv.returnValue()`；③ 手动埋点 `outSummary` **恒 `null`**（无返回值语义，不为 `out` 设入参）；④ 手动旧 4 个重载 = `OTHER` + 空 map，新增 4 个显式重载按入参落值；⑤ `terminal` / `access` 未注入 = `null`，注入取值抛异常 → 事件照出 + `terminal`/`access` 为 `null` + 恰一条 warn；⑥ `serverInstance` 取启动期快照（两次 `start()` 不串值）；⑦ `AuditPlugin` 无 `setClientSupplier`；⑧ `mvn -o -DskipTests compile` 绿；⑨ `access.entry` 截断按 `design.md` §3.4.4（C-12）口径：上限 `> 0` 走 `Truncator#truncate`、上限 `<= 0` 归一 `null`（不出现 `[args omitted]`），`Terminal` 7 子项不截断，两条路径同规则 |
| **T05** | 既有测试改造（上表 10 个文件：5 个语义改造 + 5 个机械补 `null`） | T04 | ① `mvn -o test` 全绿；② `ArchitectureBoundaryTest` G-01 ~ G-15 全绿；③ 既有 AC-01 ~ AC-21、AC-24 ~ AC-31 语义不降级（只改构造参数与字段名，不改断言意图）；④ `ConfigAndLifecycleTest` 的错误消息断言仍比对「键名 + 原值」；⑤ 机械改动文件（`AnnotationCollectTest` / `IsolationTest` / `ManualRecordTest` / `MaskingTest` / `SinkDeliveryTest`）的 diff 只允许「补 `null`」，出现断言改动即视为越界 |
| **T06** | demo 同步（上表 6 个文件） | T04 | ① demo 编译通过并可在 18160 起停；② 事件卡片展示 **20** 字段（`terminal` 7 子项、`access` 2 子项、`extensions` 键值对），空值显示 `-`；③ 顶部状态条展示 `out` / `outMaxLength` / `instance`，无「客户端标识」；④ `app-config.txt` 无 `audit.client.enabled`；⑤ `G-13` 仍绿（零外网 host） |
| **T07** | 新增用例（上表 7 个文件，测试组承接） | T04（可与 T05 并行） | ① AC-I-01 ~ AC-I-27 每条至少一个用例；② 「恰一条 warn」用 `RecordingLogFactory.count("warn")`；③ 反射用例覆盖 `final` / 无 setter / 不可变视图；④ 测试源码不触发 `G-14`（不用 `Map.of` / `List.of`） |

---

## 3. 跨任务不变量（任一任务不得破坏）

| # | 不变量 |
| --- | --- |
| 1 | **公共面计数**：根包顶层文件仍 4、`spi` 仍 3、`aifei` 仍 2；4 个新类型只能写在 `AuditEvent.java` 内 |
| 2 | **空值纪律**：可空字段 = `null`（不用空串）；`extensions` = 空 map（非 `null`）；`terminal` / `access` 未注入 = `null`（不造空对象、不填占位串） |
| 3 | **枚举口径**：`Result` / `ActionType` / `Channel` 一律 `code()` + `label()`；统计 / 检索 / 落库只用 `code()`；`action` 码不被 `actionType` 推导或改写 |
| 4 | **唯一定义点**：事件构造只 `EventFactory#of`；截断只 `Truncator`（`#summary` / `#out` 共用 `#truncate`）；注解读取只 `AuditAnnotations#of`；配置键只 `AuditConfig`；`catch` 只三个白名单文件 |
| 5 | **采集时机**：入参与返回值只在 `proceed()` 之后读取，采集全在 `finally`；业务异常原样上抛 |
| 6 | **out 关闭即不出现**：`outSummary == null` 时 `toString()` 不得含返回值原文（禁止先拼后清空） |
| 7 | **Java 8**：无 `var` / `record` / `sealed` / 文本块 / `List.of` / `Map.of` / `Set.of`；空 map 用 `Collections.emptyMap()` |
| 8 | **配置键迁移**：`audit.client.enabled` 删除后**不被识别也不报错**（未知键忽略），实现中不得残留该字面量 |

---

## 4. 实施节奏提示（实现侧最容易红的两个时刻）

1. **T02 提交后到 T04 完成前，`mvn compile` 必红**（`EventFactory` 仍传 15 参、`AuditCollector` 仍读 `getClient()`）。建议 T02 ~ T04 作为一个连续提交批次，中间不做「半绿」验收；对外只承诺 T04 结束时 `-DskipTests compile` 绿。
2. **T04 提交后到 T05 完成前，`mvn test` 必红**（测试仍用 15 参构造器与 `getClient()`）。此窗口内不要执行全量 `verify`，也不要通过「放宽门禁」来换取绿——门禁本期**不需要任何修改**（见 `design.md` §3.4.6）。
