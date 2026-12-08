# aifei-i18n 测试文档

契约口径见 `docs/design.md`，开发约束见 `AGENTS.md`，用法见 `README.md`。本文只记测试结构、覆盖结论与运行方式。

## 一、结论摘要

| 项 | 结论 |
| --- | --- |
| 构建 | `mvn clean verify` → BUILD SUCCESS，`Tests run: 183, Failures: 0, Errors: 0, Skipped: 3` |
| 跳过说明 | `Skipped: 3` = `DbSourceIntegrationTest`（2 例）+ `KvSourceIntegrationTest`（1 例），真实集成默认关闭 |
| AC 覆盖 | 既有 **75 / 75** 条 AC 逐条至少一个已执行用例；模板指令 **AC-INC-01~13** 与契约收敛 **AC-1~AC-10** 同样全覆盖 |
| 架构门禁 | `ArchitectureBoundaryTest` **14 例**全绿；`ClassFileVersionTest` 断言 class major 52 |
| 字节码 | `target/classes` 共 39 个 class（31 顶层 + 8 嵌套），`javap -verbose` 实测 major 52 × 39 |
| 离线纪律 | 零联网、零 `Thread.sleep`；db / kv 真实集成默认关闭 |
| 放行判定 | 放行（PASS）：无语义类遗留，验收面与门禁面全绿 |

## 二、测试分层与原则

- **零联网 / 零外部服务**：单测不连真实 DB、KV、HTTP；测试源码 URL host 仅回环地址（门禁⑬）。
- **零 `Thread.sleep`**：TTL 到期用例用「极小 TTL + `nanoTime` 有界轮询」，可重复稳定。
- **测试替身**：`support/FakeMessageSource`（稳定名 / 数据 / 可列举开关 / 故障开关 / 调用计数）、`support/FakeDbAccessor`、`support/RecordingLogFactory`（日志录制）。
- **跨 provider 稳定断言**：只断言「不相等 / 含本币种符号 / 月份名与日的相对位置 / 小数位」，不写死符号字符与完整日期串（口径见 `docs/design.md` §8.6）。
- **状态隔离**：`@After` 清理 `I18nHolder` / `LocaleContext` / `LocaleMeta` 判定器 / 日志工厂 / `DirectivePageState`，用例无顺序依赖。
- **真实集成默认关闭**：`-Ddb.integration=true` 或 `-Dkv.integration=true -Dredis.uri=redis://127.0.0.1:6379/0` 开启；开启后连不上必须失败，不静默跳过。

## 三、测试文件（18 个测试类 + 3 个替身 = 183 例）

| 文件 | 职责 | 主要覆盖 | 例数 |
| --- | --- | --- | --- |
| `ArchitectureBoundaryTest` | 源码文本 + 反射双门禁 | 公共面 / 边界 | 14 |
| `ClassFileVersionTest` | 全部 class major = 52 | Java 8 字节码 | 1 |
| `I18nKitTest` | 取文案 / 回退 / 叠加 / 缓存 / 故障 / 插值 / 并发 / 全量定式 | AC-01~03 / 05 / 07 / 15 / AC-7 | 20 |
| `FormatKitTest` | 7 签名反射 / 三参正交 / 百分比 / 四档 / 默认 MEDIUM / 空 locale / IAE | AC-16、AC-9 | 20 |
| `DefaultMessageTest` | 兜底文案三分支 / 非严格占位符 / 单引号 / `\|` 普通字符 / 日志 / 缓存 | AC-1~3 / 5 / 6 | 14 |
| `DefaultMessageAcceptanceTest` | AC 级验收：命中忽略 / 未命中插值 / 无兜底返回 key / locale 可选 / 公共面 9 类型 | AC-1~8 | 9 |
| `BundleExportTest` | 四字段 / 排序 / 一致性 / dir 降级 / 不可列举跳过 / `null` 与空白 locale | AC-09/10/14/15 | 14 |
| `LocaleResolverTest` | 四级优先级 / 规范化 / 空白视为未提供 / 请求头容错 | AC-08 / 12-6 / AC-4 | 14 |
| `web/I18nHandlerTest` | 绑定 / 异常路径清理 / 同线程不串语言 | AC-08-3/05/06 | 6 |
| `aifei/I18nPluginTest` | 装配幂等 / 重名 / 依赖探测 / 配置校验 / 未装配调用 | AC-04/11/12 | 15 |
| `PropertiesSourceTest` | properties 多文件规范：基文件 / 语种覆盖 / 按需加载缓存 / 整包不补齐缺译 / `\|` 普通字符 / 资源缺失静默 | 来源自身语义 | 11 |
| `PropertiesWiringTest` | 配置 → 装配 → 门面端到端：基文件映射默认语言 / 规范化命中语种文件 | 装配层验收点 | 4 |
| `QaLogLevelTest` | 日志分级独立断言 | AC-02-2 / 09-6 / 14-5 / 15-1/4/5 | 9 |
| `QaConsistencyTest` | 一致性边界：缓存下 / refresh 后 / 不可列举例外 | AC-10-1~4 | 3 |
| `enjoy/directive/DirectiveTest` | 三条指令：位置无关 / 优先级链 / dir / IAE / 真实引擎 / 旧具名参数静态防回归 | AC-INC-01~13 | 16 |
| `enjoy/directive/DirectiveDefaultMessageTest` | `default=` 具名参数全语义 | AC-10 | 10 |
| `DbSourceIntegrationTest` | db 来源真实集成（默认关闭） | AC-06-2 / 07 | 2 |
| `KvSourceIntegrationTest` | kv 来源真实集成（默认关闭） | AC-06-3 | 1 |
| `support/FakeMessageSource`、`support/FakeDbAccessor`、`support/RecordingLogFactory` | 测试替身（非测试类） | — | — |

## 四、AC 覆盖结论

| 需求组 | AC | 结论 |
| --- | --- | --- |
| REQ-P0-01~16（16 条 P0） | AC-01-1 … AC-16-9（75 条） | 75 / 75 逐条有已执行用例，全部 PASS |
| 模板指令（6 条增量 P0） | AC-INC-01~13 | 13 / 13 全覆盖，`DirectiveTest` 16 例（含竖线条、`locale=` 空白、旧具名参数静态防回归） |
| 契约收敛（6 条增量 P0） | AC-1~AC-10 | 10 / 10 全覆盖，`DefaultMessageTest` + `DefaultMessageAcceptanceTest` + `DirectiveDefaultMessageTest` + 门禁③④⑭ |

逐条映射见各测试类方法注释与本表 AC 列；`ArchitectureBoundaryTest` 14 例断言清单见 `docs/design.md` §10。

## 五、边界保障点

| # | 保障点 | 落点 |
| --- | --- | --- |
| 1 | 公共面精确 9 类型（源码集合 + 反射集合双断言） | 门禁③④ |
| 2 | 旧契约零残留 | 门禁⑭ |
| 3 | `FormatKit` 恰 7 个 public static 方法（防旧重载回流） | `FormatKitTest#exactlySevenPublicStaticMethods` |
| 4 | 日志分级：未命中 DEBUG、故障 / 跳过 / 降级 WARN | `QaLogLevelTest` |
| 5 | 单点与整包一致性：缓存下 / refresh 后 / 不可列举例外 | `QaConsistencyTest` |
| 6 | 非法时区不被静默吞（`ZoneId.of` 校验） | `FormatKitTest#illegalZoneThrows` |
| 7 | 回退链默认 locale 段不被删 | `I18nKitTest#fallbackToDefaultLocaleAcrossSources` 等 |
| 8 | 零联网（测试源码仅回环 host） | 门禁⑬ |
| 9 | 旧具名参数 `lang=` 在测试模板中零残留 | `DirectiveTest#testLegacyLangParamAbsentFromTests` |

**门禁强度佐证**（变异探针）：注入额外 `public` 类 → 门禁③④双失败；删除 `FallbackChain` 默认 locale 段 → 回退链两例失败；移除 `ZoneId.of` 校验 → 时区例失败。

## 六、遗留风险

1. **AC-06-2 / AC-07-4 依赖源码与文档审查**（非运行时用例）：db 只读不执行 DDL、properties 改值须重启，以「门禁⑤ + 源码审查 + README 声明」为证据。
2. **日志 WARN 中的 locale 用 `Locale.toString()`（`zh_CN`）而非规范化 tag**：符合「含 locale」要求，检索友好性略差（非缺陷）。
3. **`ClassFileVersionTest` 在 `target/classes` 不存在时跳过**：纯 IDE 环境可能跳过字节码断言；`mvn clean verify` 下必然存在。
4. **物理断网未做**：离线性结论来自「门禁⑬ + 零外网 URL + 零真实集成测试 + 183 例全绿」的组合证据。
5. **db / kv 真实集成默认关闭**：`Skipped: 3` 即这两类用例，属纪律要求而非缺陷。

## 七、验证命令（模块根执行）

```bash
mvn clean verify                                                # 主验证：0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest,ClassFileVersionTest   # 仅跑双门禁（14+1 例）
mvn test -Dtest=DefaultMessageTest,DefaultMessageAcceptanceTest # 兜底文案单元 + 验收（14+9 例）
mvn test -Dtest=DirectiveDefaultMessageTest                     # 模板 default= 用例（10 例）
mvn test -Dtest=QaLogLevelTest,QaConsistencyTest                # 日志分级 + 一致性（9+3 例）
mvn dependency:tree                                             # 依赖范围核对（provided / optional / test）
mvn verify -Ddb.integration=true                                # db 真实集成（默认关闭）
mvn verify -Dkv.integration=true -Dredis.uri=redis://127.0.0.1:6379/0   # kv 真实集成
```

## 八、新增约定

- 新增用例前先读 `docs/design.md` §4（公共签名）与 §7（行为契约）；**不得**为让用例通过而放宽门禁或扩大公共面。
- 用例里不得出现旧契约写法（`.local(` / `Localizer` / `key|默认文本`）；生产源码受门禁⑭约束，测试侧保持一致。
- 断言日志分级统一用 `RecordingLogFactory`，只断言级别 + 关键片段，不写死完整消息。
- 时间相关用例**禁用 `Thread.sleep`**，用「极小 TTL + `nanoTime` 有界轮询」。
- 每条用例标注覆盖的 AC 编号，保持与 §4 台账同步。
