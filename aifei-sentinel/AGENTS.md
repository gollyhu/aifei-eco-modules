# aifei-sentinel 开发约束

`aifei-sentinel` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`、`docs/testing.md`。

## 专属硬约束

- 保持 `SentinelKit` 门面极简，业务代码零 Sentinel 类型；它只提供装配期生命周期方法 `loadRules(Prop)` / `shutdown()`，不提供业务期入口。`SentinelRuleLoader` / `SentinelRuleWriter` 为 `core` 包级内部类型，不在公共面。
- 业务代码只注册 `SentinelInterceptor`、实现 `SentinelBlockHandler`，不引用 `Entry`、`FlowRule`、`BlockException` 等 Sentinel 类型。
- `cn.aifei.aop.*` 与 `cn.aifei.core.*` 只允许出现在 `cn.hg.aifei.sentinel.aifei` 包。
- `cn.aifei.vip.*`、`io.undertow.*`、`java.sql.*` 零引用。
- `sentinel-transport-*` 不得硬引用，只能在运行时反射探测。
- 两种运行模式互斥，不得同时启用规则文件热读与回写。
- `SentinelInterceptor` 中 `entry` 与 `entry.exit` 必须成对，`exit` 放在 `finally`。
- 未经设计决策，不得自行确定资源名规则、模式分流条件、fail-fast 行为或回写策略。

## 验证

**命令一律在模块目录内执行**：`cd aifei-sentinel && mvn test`（单元 + 门禁测试）；发布前 `mvn clean verify`（打包并检查 JAR、源码包与 Java 8 字节码）。测试全部离线，不启动 HTTP、不连 Dashboard、不连库；transport 缺失、Dashboard 端到端等分支由 `docs/testing.md` 第 5 节列明，需人工验证。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 保持 `SentinelKit` 仅为装配期门面（`loadRules` / `shutdown`）；业务代码零 Sentinel 类型；不得新增业务期入口或公共类型。
- 唯一拦截器 + 唯一 `SentinelBlockHandler` SPI；新治理能力经既有埋点与规则类型扩展，不得复制 `entry` / `entry.exit` 或另设拦截器。
- 两种运行模式互斥，不得同时启用；`sentinel-transport-*` 不得硬引用，只能运行时反射探测。
- 规则加载 / 回写、资源名与降级判定各保持唯一定义点；`exit` 必须位于 `finally`，`cn.aifei.aop.*` / `cn.aifei.core.*` 只在 `aifei` 包。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
