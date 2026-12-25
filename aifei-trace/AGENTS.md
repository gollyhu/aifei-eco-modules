# aifei-trace 开发约束

`aifei-trace` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`（§5 签名、§7 契约、§10 门禁）、`docs/testing.md`。

## 专属硬约束

- **依赖**：pom 只允许 `cn.aifei:aifei`（`provided`，消费方自带）+ `junit`（`test`）；不得新增 `optional` / `compile` 第三方依赖；不得引入任何日志绑定；不得声明 `cn.aifei:aifei-log`（Log / LogFactory 在内核 `cn.aifei:aifei`）；全模块禁 `import java.sql.`。
- **零框架装配**：无 Plugin、无 SPI、无 `META-INF/services`（`src/main/resources` 下不得存在该目录）、无配置键、无自动装配。
- **禁改写 JVM 全局状态**：不得出现 `System.setProperty` / `System.getProperties().put` / `System.setErr` / `System.setOut`。
- **公共面收敛**：根包 `cn.hg.aifei.trace` 精确 5 个公共类型（`TraceKit` / `TraceIdGenerator` / `DefaultTraceIdGenerator` / `TraceLog` / `TraceLogFactory`）+ 包级 `TraceContext`；`web` 包精确 2 个（`TraceHandler` / `TraceIdExtractor`）；不得增删改名。无 `internal` 包（全部实现即这些类，不得引入隐藏实现类）。
- **公共面框架类型例外（本模块已声明，见 `docs/design.md` §5）**：仅 `TraceLog` / `TraceLogFactory` 暴露 `cn.aifei.log.Log` / `LogFactory`，仅 `web.TraceHandler` / `web.TraceIdExtractor` 暴露 `cn.aifei.core.Handler` / `Input` / `Output`；其余公共面零第三方类型。新增例外须先改设计决策再改门禁。
- **永不失败**：模块方法不抛任何模块异常（不存在也不得引入 `TraceException`）；受检异常仅在 `TraceHandler.handle` 签名透传；调用方参数写错用 `IllegalArgumentException`，三处 null 入参消息逐字对齐 `docs/design.md` §7.3 表（`generator can not be null.` / `delegate can not be null.`）。
- **`TraceKit` 命名例外**：无装配生命周期、任何时刻调用成立、永不抛「未装配」；不得据此把需要装配的类型照此命名。生成器格式契约（非空、32 位小写 `[0-9a-f]`）由 `TraceIdGenerator` javadoc 声明，运行期不校验产出。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

- ① `noThirdPartyReference`：每条 `import` 以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.trace.` 开头。
- ② `frameworkScopeRules`：`cn.aifei.core.*` 只在 `web`；`cn.aifei.log.*` 只在根包且不在 `web`；其余 `cn.aifei.*` 一律失败。
- ③ `publicSurfaceExact`：根包直接子文件精确 6 个（5 公共 + `TraceContext`），`web` 精确 2 个且集合相等。
- ④ `noSqlReference`；⑤ `noJvmGlobalPropertyWrite`；⑥ `threadLocalOnlyInTraceContext`；⑦ `uuidOnlyInDefaultGenerator`；⑧ `java8Compatibility`；⑨ `noServiceProvider`；⑩ `testSourcesOfflineOnly`（测试源 URL host 仅 `127.0.0.1` / `localhost`）。
- 必须在 `aifei-trace/` 根目录执行。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| ThreadLocal 字段与 set/get/remove（null = 移除） | `TraceContext` |
| `init` trim 与空白回退、`startSpan` 覆盖语义 | `TraceKit#init` / `#startSpan` |
| 生成器替换与 null 校验 | `TraceKit#setTraceIdGenerator` |
| TraceId 生成算法（UUID 去横线） | `DefaultTraceIdGenerator#generate` |
| 生成格式契约 | `TraceIdGenerator` javadoc |
| `[traceId] ` 前缀拼装与缺失回退空串 | `TraceLog#prefix` |
| Supplier 懒求值包装 | `TraceLog` 各变体 |
| LogFactory 装饰与防自包装 | `TraceLogFactory` |
| 提取异常吞并、finally 清理、`next == null` 结束 | `web.TraceHandler#handle` |
| 提取契约（null 语义、Input 无 header 边界） | `web.TraceIdExtractor` javadoc |
| `IllegalArgumentException` 消息措辞 | `docs/design.md` §7.3 表 |

## 行为契约红线

- **ThreadLocal 刻意不继承**：禁用可继承 ThreadLocal；跨线程必须手动传递。
- **`init` trim 后绑定**：`init("  abc  ")` 绑定 `"abc"`；null / 空 / 空白回退生成；返回值恒为最终生效值。
- **spanId 单层覆盖**（不影响 traceId），不做 Span 树。
- **前缀拼装在打印时刻**：String 变体调用时刻拼接；Supplier 变体懒求值；TraceId 缺失时消息原样透出。
- **`TraceHandler` 执行序**：提取（异常吞掉回退）→ `TraceKit.init` → `next` 透传 → finally `clear()`；下游异常原样传播；`next == null` 安全结束；必须第一个 `addHandler`。
- **未绑定返回 null 不抛异常**；**产出不校验**（替换生成器格式违例按原值绑定）。

## 验证

**命令在 `aifei-trace/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn test -Dtest=TraceKitTest`；`mvn dependency:tree`（仅 `aifei(provided)` + `junit(test)`）。测试零联网、禁秒级 `Thread.sleep` 堆叠；替换生成器的用例须在 `@After` 恢复 `DefaultTraceIdGenerator.INSTANCE`。构建后 `javap -verbose` 抽查 major = 52。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 公共面固定根包 5 + `web` 2；`TraceContext` 保持包级；不得新增公共类型、Plugin、配置键或异常类型。
- 上下文绑定清理、前缀格式、提取失败回退语义不得改写；零第三方、零日志绑定、零 DB；禁 `System` 全局改写；不得改用 `InheritableThreadLocal`。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
