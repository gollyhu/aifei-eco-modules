# aifei-eco-modules 命名评审 · 回归性再评审（2026-12-17）

> 目的：以《aifei-eco-modules 命名评审》为基准，对全量落地（批次 A~G）后的 33 个模块做只读复核，确认改动完整、无回归、无旧名残留。本文为复核时点快照，不回改评审原文。

## 一、复核方法

1. 全仓文本扫描：对评审报告中全部改名/删除项（约 80 个旧标识符）在 `*.java / *.md / *.js / *.html / *.txt / *.json / *.bat / *.sh / *.properties` 全量 grep，排除 `target/`、`docs/评审/`、`docs/archive/`、`.workbuddy/`、`CHANGELOG`（变更记录旧名属有意保留）。
2. 命名规约扫描：禁用后缀（`Helper` / `Tool` / `Support` 类名）、`XxxManager` 落点、`XxxHolder` 形态、boolean 访问器、`XxxKit` 口径。
3. demo 统一形态核对：`RootPageService` / `redirect.html` / `@Path` 基路径 / 主页面方法 / 启停脚本配对，14 个逐个比对。
4. 门禁与公共面核对：抽查 8 个模块 `ArchitectureBoundaryTest` 期望集合与实际文件一致（且最终回归已全绿）。
5. 最终回归佐证：19 库 `mvn -o clean verify` 全部 exit=0（Tests run 2160 / F 0 / E 0 / Skipped 94）；14 demo `mvn -o clean package` 全部 exit=0。

## 二、结论

**通过。** 全量落地的类名/方法名/包名与评审报告一致，14 demo 入口形态全仓统一，门禁与文档同步到位；发现 3 处文档级残留（均为说明文字，不影响编译与行为），已当场修复。

## 三、发现与处置

| # | 位置 | 问题 | 处置 |
| --- | --- | --- | --- |
| 1 | `aifei-sms-demo/README.md:27` | 仍写 `SmsKit → SmsSender → mock SmsBlend`，`SmsSender` 已更名 `Sms4jClient` | ✅ 已改为 `Sms4jClient` |
| 2 | 根 `CODEBUDDY.md:277` | 仍写「`backendType()` 固定返回 `"jdk"`」，该方法已随 WS-1 删除 | ✅ 已改为「无 `backendType()` 自述方法」 |
| 3 | `docs/本地验证与发布.md:9-12` | 仍要求维护 `aifei-email` 的 `MailProvider` SPI 声明文件并引用其报错文案，该 SPI 已整体删除（`aifei-mq` 的 7 行声明仍在且正确） | ✅ 已改为仅保留 `aifei-mq` SPI 说明（报错文案核对为 `unsupported mq.type=<type>`），注明 email 不设 SPI |

## 四、确认无残留的「看似命中、实为有意」项

- `aifei-audit/AGENTS.md:19`：以「不设 `getIdentity()` / `getAction()` …」的否定句记录契约，非旧名引用。
- `aifei-email` 的 `README/docs/design/docs/prd` 各 1~2 处：记录「不设 SPI」的设计依据（含已删除项名称），属设计决策留痕。
- `aifei-websocket/docs/design.md`、根 `CODEBUDDY.md` websocket 段：以「无 `backendType()`」否定句记录传输层无扩展点。
- `aifei-lock` 的 `LockNames.newToken()`：评审未要求改名（仅 `LockErrors` 工厂与 `requireName`），保留正确。
- `aifei-weixin` 的 `pay.core.PayVerifier`：与 `aifei-pay` 被改名的 `PayVerifier`（已改 `AliPayV3Verifier`）是**不同模块的不同类**；weixin 侧为静态验签工具，评审未列改名的属于评审时点判断，非回归。
- `aifei-job` 的 `JobConfig` 内部局部变量 / 测试参数名 `poolQueue`：配置键 `job.pool.queue`（`POOL_QUEUE_KEY`）为数据格式未改，内部命名与键对齐，公共 getter 已改 `poolQueueSize()`。
- `aifei-mq` / `aifei-oss` internal 的 `REGISTRY` 常量：库内私有静态注册表常量，全大写命名合规；D15 针对的是 demo 侧 `MqInstanceCatalog` 的可变注册表暴露（已删除）。
- `aifei-i18n` 测试方法名 `defaultSourceIsProperties`：自然语句（默认来源是 properties），非 `defaultsource` 包名引用。
- `aifei-i18n-demo/.../I18nDbSeed`、各测试对 `CacheConfig` 的引用：均为新名。

## 五、命名规约一致性观察（非缺陷，记录口径）

1. **`XxxHolder` 与 `XxxManager` 分工成立**：`MqHolder`（按名注册表）已改 `MqInstanceManager`；`AuditHolder` / `HttpHolder` / `I18nHolder` / `IdHolder` / `LockHolder` 均为 `internal` 单实例持有（`install` / `clear` / 单一读取），不属「按名取实例」注册表，保留 `Holder` 合理。demo 的 `CaptchaModeHolder` 按裁决保留。
2. **Holder 读取动词不齐**（`get()` / `client()` / `snapshot()` / `engine()`）：各模块语义不同（snapshot 强调只读镜像），评审未列为必改项；后续新模块建议优先 `snapshot()` 或与模块语义一致的名词。
3. **boolean 读取存量风格并存**：新代码统一 `isXxx()`（根 `AGENTS.md` ③），存量 `xxxEnabled()`（audit `argsEnabled` 等）、裸形容词（`CacheConfig.cacheNull()` / `HttpConfig.gzip()`）按「存量冻结」保留，与批次 C 记录口径一致。
4. **`XxxKit` 口径落地**：根 `AGENTS.md` ①②④（判定口径 / 值对象无 `get` 前缀 / `use()` 统一取实例）在位；tools 的 `IpKit` / `CaptchaKit` / `MaskKit` 与该口径自洽。

## 六、demo 统一形态核对结果（14/14 通过）

- `RootPageService`：14/14 同形（`@Path("/")` + `Out.of().view("/demo/redirect.html")`）。
- `redirect.html` 目标：14/14 均为 `/<module>/demo/page`（含本轮改齐的 sentinel `/sentinel/demo/page`、websocket `/websocket/demo/page`、oss 由 `/oss/demo/index` 改 `/oss/demo/page`）。
- 基路径 `@Path("/<module>/demo")`：14/14。
- 主页面方法：13/14 为 `public String page()`；i18n 为 `Out page(In)`（README 已注明唯一例外）；tools 主页面类名 `MetaDemoService`（README 已注明）。
- 启停脚本：14/14 bat/sh 数量两两对等（id 3+3 号段变体、sentinel 4+4 Dashboard 变体）。
- HIO 同步件：14/14 落 `cn.aifei.eco.arch`（11 类形态 ×7、8 类形态 ×7），与根约定一致。

## 七、遗留（不阻塞）

- `docs/评审/**`、`docs/archive/**`、各 `CHANGELOG.md` 的旧名为评审/归档/变更记录留痕，按约定不回改。
- 工作区改动未提交 git；如需按模块拆分提交请另行指示。
