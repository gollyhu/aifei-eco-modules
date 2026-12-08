# aifei-i18n 设计文档

本文是 `aifei-i18n` 的**设计事实来源（契约）**：公共 API 逐字签名、内部结构与唯一定义点、配置键、行为契约与异常语义、架构门禁与 AC↔实现映射以本文为准。面向使用者的用法见 `README.md`；面向开发代理的约束见模块 `AGENTS.md`；测试策略与用例清单见 `docs/testing.md`。

> **v1.1 契约统一增量已并入本文**（需求来源 `docs/prd.md` §十二）：公共面 **10 → 9 类型**（根 7 → 6）、删除 `I18nKit.local` 与公共类型 `Localizer`、`key` 内不再有 `|` 魔法、插值收敛为纯 `{n}`、`FormatKit` 收敛为 **7 个 locale 首参方法**、`#i18n` 新增具名 `default=`。§1~§16 已按新契约改写为**当前事实**；旧→新迁移映射、增量任务列表与文件清单集中在 **§17**；历史形态只出现在 §17.5 的迁移表中。

> **坐标**：`io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.i18n`；**Java 8**（语法与 API 双约束，主 JAR class major = 52）；**零第三方**（`aifei` 为 `provided`、`aifei-cache` 为 `optional`，junit 为 `test`）。
>

---

## 1. 模块定位与边界

### 1.1 定位

框架与现有生态模块均无国际化构件，业务侧替代只有 JDK `ResourceBundle`（编译期打包、来源唯一、前端导出另建通道、Locale 无贯通口径）。

**底座边界（基线）**：底座只做四件事并做到极致、冻结边界——**locale 贯通的取文案 + 整包下发 + JDK 格式化 + 开放来源**；其余全部以扩展点形式交给业务方（职责归属与挂点见 §1.4、§1.5）。四件事的实现落点如下；Locale 贯通横切取文案与格式化，单列一行便于定位：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | 后端按 `key + locale` 取单条文案，自带回退、缺译不 500 | `I18nKit#message` + `internal.FallbackChain` |
| 2 | 前端按 `locale` 取整包语言包，四字段固定、key 稳定排序 | `I18nKit#bundle` + `internal.BundleExporter` |
| 3 | 文案来源开放扩展 + 3 个默认件（`properties` / `db` / `kv`）按序叠加 | `MessageSource`（扩展点） + `internal.SourceRegistry` + `defaultSource.*` |
| 4 | Locale 贯通：解析优先级唯一 + Web 入口绑定/finally 清理 | `internal.LocaleResolver` + `web.I18nHandler` |
| 5 | Locale 贯通到 JDK 格式化（数值/百分比/货币/日期/日期时间），零自建规则数据 | `FormatKit` + `internal.FormatSupport` |

与生态的关系：`aifei-cache` 是 `kv` 来源的**可选**依赖（`optional`，不向下游传递，缺失即已声明来源启动失败）；`aifei-trace` 的 Web 入口绑定 + `finally` 清理是本模块 `web.I18nHandler` 的**同构先例**（需求 §5.5 点名）。模块**零**对 `aifei-trace` 的代码依赖。

### 1.3 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | **根包公共 API 精确 6 个类型**：`I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle` / `DateStyle` / `I18nException`；**`web` 包精确 2 个**：`I18nHandler` / `LocaleExtractor`；**`aifei` 包精确 1 个**：`I18nPlugin`。合计 **9 个**公共类型。不得增删、不得改名；变更须先改本文 §5。**v1.1 定档**：`Localizer` 已删除，链式载体不再存在（取文案只有「全量定式 + 单参便捷」两种形态，§5.1） |
| 2 | 公共面**零第三方类型、零框架类型**：`cn.aifei.*` 只允许出现在 `aifei` 接入包（`I18nPlugin`），`cn.hg.aifei.cache.*` 只允许出现在 `internal.source.KvSource`（且仅限方法体，不进签名）。根包与 `web` 包的公共签名**只出现** JDK 类型（`String` / `Locale` / `Date` / `TimeZone` / `Map` / `Object...` / `double`）与本模块类型 |
| 3 | **零第三方 compile 依赖**：pom 只有 `aifei`（`provided`）+ `aifei-cache`（`optional`）+ `junit`（`test`）；无日志绑定、无 `java.sql` 依赖 |
| 4 | 每类规则只有一个定义点（§6.3），实现类不得复制 |
| 5 | Java 8 语法与 API 双约束；主 JAR class major = 52（§12 门禁 ⑬） |
| 6 | 无 SPI、无 `ServiceLoader`、无 `META-INF/services`；来源扩展走**显式注册**（§9.6） |

> 第 1、2、4、5、6 条由架构门禁 `ArchitectureBoundaryTest`（§12）与 `ClassFileVersionTest`（§12）强制，**不得放宽或绕过**。

### 1.4 v1 不做清单（能力边界）

对齐需求 §3.2 的 13 条 + 格式化薄门面定位。**标注口径**：【保持不做·留挂点】= 底座冻结边界、由业务方经扩展点自行承担（挂点见 §1.5）；【P1 待实施】= 延后项、当前不实施。

1. **前端 i18n SDK 与语言包运行时**（只交付 JSON 契约文档）【保持不做·留挂点】；
2. **翻译管理后台 / 审校流程 / 机器翻译接入**【保持不做·留挂点】；
3. **ICU 复数 / 性别 / 序数规则**（v1.1 只做**纯 `{n}`** 位置替换，**不委派** `java.text.MessageFormat`、不做格式类型 / 单引号 / 嵌套语义）【保持不做·留挂点】；
4. **多租户维度**（用 key 前缀规避）【保持不做·留挂点】；
5. **运行期建表与数据库迁移**（`db` 只读，模块不执行 DDL）【保持不做·留挂点】；
6. **文案版本号与增量下发**（v1 整包全量导出）【保持不做·留挂点】；
7. **格式化规则数据**（日期/数字/货币模式串、货币符号表，源 CLDR）——不进来源、不落库、不自建；本期只加 Locale 贯通薄封装【保持不做·留挂点】；
8. **语言语法与形态规则数据**（复数/性别/序数）——委托 JDK/ICU，不进来源【保持不做·留挂点】；
9. **文化与布局**（排序规则 / 文化内容 / 布局约定）——例外：`dir` 作为 locale 元数据下发，且判定不自建数据【保持不做·留挂点】；
10. **度量单位换算**（公制/英制，CLDR units）——JDK 无稳定公开 API，需自建换算表（触边界）【保持不做·留挂点】；
11. **反向解析**（`NumberFormat.parse()` 等宽松解析）——静默吞错风险高于收益，格式化单向【保持不做·留挂点】；
12. **紧凑数字格式**（`12K`/`1.2万`）——`getCompactNumberInstance` 是 Java 12+ API，Java 8 无原生能力，自建表违反 §1.3 第 4 条【保持不做·留挂点】；
13. **自定义格式串（pattern）透传**——会让调用方写死 `yyyy-MM-dd`，模块退化为 JDK 转发壳【保持不做·留挂点】；
14. **P1 延后**：`Accept-Language` 多值 q 权重择优（REQ-P1-01）、locale 语言级宽松匹配（REQ-P1-03）【P1 待实施】；
15. **P2 延后**：文案版本化、properties 热重载、反向解析、单位换算、pattern 透传、紧凑数字（REQ-P2-01~07）【保持不做】。

**边界澄清（非「不做」）**：后端按 locale 格式化输出**已定为本期 P0**（REQ-P0-16），承诺最小子集——数值（含百分比）/ 货币 / 日期 / 日期时间四项；日期类仅 SHORT/MEDIUM/LONG/FULL 四档（默认 MEDIUM）；一致性口径为「同一 JDK 内稳定、跨 JDK 差异由 JDK locale 数据决定」（§9.8）。

### 1.5 职责边界基线（守 / 放 / 留挂点）

底座职责冻结为 §1.1 四件事；下表固化「底座守什么、把什么交给业务方、留什么挂点」，作为边界基线。扩张须先更新本文契约。

**守（底座冻结、维持现状，不扩张）**：

| # | 守项 | 冻结口径 |
| --- | --- | --- |
| S-1 | 单条取文案 + 唯一回退链 | 逐来源 → 默认 locale 逐来源 → key 原文，缺译不 500；`FallbackChain` 唯一定义点 |
| S-2 | 整包下发 + 四字段 JSON 契约 | `locale` / `localeName` / `dir` / 有序 `messages`；`TreeMap` 自然序；**不补缺译** |
| S-3 | Locale 四级优先级 + 单条缺键回退 | `显式 > 上下文 > Accept-Language > defaultLocale`；**回退仅单条取路径生效**；`LocaleResolver` 唯一定义点 |
| S-4 | JDK 格式化薄封装 | 数值 / 百分比 / 货币 / 日期，四档枚举编译期检查；零自建规则数据 |
| S-5 | 来源开放扩展 + 显式有序注册 | `I18nPlugin#addSource`，无 SPI；`kv` 不可列举跳过 + WARN |
| S-6 | 缓存 + TTL + `refresh()` 全清 | `CacheLayer` 唯一定义点；`i18n.cache.ttlMillis` 默认 60000、`≤0` 不缓存 |
| S-7 | 框架无关公共面 + 架构门禁 | 精确 **9** 类型（根 6 / `web` 2 / `aifei` 1）、零第三方 compile、Java 8 class major 52；门禁不得放宽 |

**放（交给业务方，底座不碰，只留挂点）**：

| # | 交给业务方的能力 | 底座为何不碰 | 留存挂点 |
| --- | --- | --- | --- |
| R-1 | 复数 / 性别 / 序数 / 语境形态 | §1.4 第 3、8 条；零自建规则数据 | 自定义 `MessageSource` 按数量 / 性别拆 key，或业务侧引入 ICU MessageFormat 自渲染 |
| R-2 | 度量衡（公制 / 英制）换算 | §1.4 第 10 条；JDK 无稳定公开 API | 业务侧自建换算层；底座只把 locale 贯通到数值格式化 |
| R-3 | 语言切换 UI / 全局运行时状态 | SDK 无状态、无路由 / 端点 | 显式 `I18nKit.message(locale, key, null, args)` 或页面级 `#lang(tag)` / `#i18n(..., locale='xx')`；URL / 会话状态由消费方应用驱动 |
| R-4 | URL 路径段 / 子域名 / 浏览器语言识别 | `LocaleExtractor` 只暴露 `Accept-Language` | 消费方在路由 / 拦截器解析后，以显式 locale 或 `#lang(tag)` 注入 |
| R-5 | 前端 i18n 运行时 / TS 编译期 key 类型安全 | §1.4 第 1 条；本模块是 Java 后端库 | 底座只交付四字段 JSON 契约；前端自建 `tr()` / key 常量 / 代码生成 |
| R-6 | 热重载触发时机编排 | 底座无定时任务 / 文件监听 / 长轮询 | db / kv 改后业务侧显式调 `I18nKit.refresh()`；周期刷新用 `aifei-job` 调 `I18nKit.refresh()`（仅文档化，不新增配置键 / 公共面 / 依赖）；properties 保持启动期快照 |

**留挂点**：上述「放」项均由底座既有扩展点承接，不新增公共面——`MessageSource`（自定义来源 / 拆 key）、`LocaleExtractor` + `web.I18nHandler`（请求 locale 注入）、`#i18n` / `#lang` 指令（页面级语言）、`I18nKit.refresh()`（热更新触发）、四字段 JSON 契约（前端自建运行时）。`Accept-Language` q 权重择优（REQ-P1-01）与 locale 语言级宽松匹配（REQ-P1-03）保持延后【P1 待实施】（§1.4 第 14 条、§4.2 A-4），实施须先更新本文契约。

---

## 3. 术语表

| 术语 | 含义 | 归属 |
| --- | --- | --- |
| **文案 message** | 一条可翻译文本，以 `key` 定位、以 `locale` 区分语种 | `I18nKit` / `MessageSource` |
| **来源 source** | 提供文案的实体；存储型/快照型/代理型/计算型/组合型/测试替身皆可 | `MessageSource`（公共扩展点） |
| **稳定名** | 来源唯一定位名（`MessageSource#name()`），`i18n.sources` 引用，日志与清单均以此名出现 | `MessageSource` / `internal.SourceRegistry` |
| **单点命中** | 给定 `key + locale` 返回译文或明确「无译文」（`null`）；空串是合法命中 | `MessageSource#get` |
| **整包列举** | 给定 `locale` 返回全部 `key→文案`（选修；`null`=不支持） | `MessageSource#list` |
| **语言包 bundle** | 一次导出的值对象：`locale` + `localeName` + `dir` + 有序 `messages` | `LanguageBundle`（公共值对象） |
| **回退链** | `按 locale 逐来源 → 默认 locale 逐来源 → 返回 key 原文`，唯一且不可配 | `internal.FallbackChain` |
| **上下文 Locale** | 当前线程绑定的已规范化 locale tag（Web 入口绑定、结束清理） | `internal.LocaleContext` |
| **生效 Locale** | 一次调用的最终 locale：`显式 > 上下文 > Accept-Language > i18n.defaultLocale` | `internal.LocaleResolver` |
| **档位 DateStyle** | 日期类输出的四档枚举（SHORT/MEDIUM/LONG/FULL，默认 MEDIUM），与 JDK `DateFormat` 四常量一一对应 | `DateStyle`（公共枚举） |
| **薄门面** | 格式化入口只把生效 Locale 交给 JDK，不持有任何格式规则数据 | `FormatKit` / `internal.FormatSupport` |
| **装配插件 I18nPlugin** | `cn.hg.aifei.i18n.aifei.I18nPlugin`：解析 `i18n.*`、建来源注册表、写门面实例 | `aifei` 包 |

---

## 5. 公共 API 契约（根包 6 + web 2 + aifei 1）

根包 `cn.hg.aifei.i18n`、子包 `cn.hg.aifei.i18n.web`、`cn.hg.aifei.i18n.aifei` 共 **9 个公共类型**，为本节与门禁 `EXPECTED_ROOT_TYPES` / `EXPECTED_WEB_TYPES` / `EXPECTED_AIFEI_TYPES` 的**唯一事实来源**。逐字签名如下（`static` 与否、返回类型、异常声明均不得改动）。

> **形参名纪律（v1.1，全模块统一）**：所有公共入口与内部规则类的 locale 形参名一律为 **`locale`**（不再出现 `localeTag`）；其余形参名固定为 `key` / `defaultMessage` / `args` / `value` / `amount` / `ratio` / `currencyCode` / `zone` / `style`。形参名变更不改二进制签名，属源码级一致化。

### 5.1 `I18nKit`（公共静态门面，`final`）——取文案 / 导出 / 刷新

```java
public final class I18nKit {

    public static String message(String key);

    public static String message(String locale, String key, String defaultMessage, Object... args);

    public static LanguageBundle bundle(String locale);

    public static void refresh();
}
```

| 方法 | 语义（**取文案只有这两种入口**） | 非法入参 |
| --- | --- | --- |
| `message(key)` | 便捷形态，**严格等价** `message(null, key, null)`：locale 走 §6.3 四级优先级（`LocaleResolver`）、无默认文案、无插值参数。单参形态**不带** `args` / `defaultMessage` / `locale`——需要参数或默认文案必须走全量定式 | `key` 为 `null` / 空白 → `IllegalArgumentException`，消息逐字 `key 不能为空` |
| `message(locale, key, defaultMessage, args)` | 全量定式：① `locale` 为 `null` / 空白 → **视为未提供**，走 §6.3 四级优先级（`LocaleResolver`）；非空 → `LocaleNormalizer.normalize` 后参与匹配。② `key` 必填非空白，`\|` 是**普通字符**、不切分。③ `defaultMessage` 为 `null` → 无默认文案；非 null → 未命中的兜底文案。④ **命中译文** → 返回「译文 + `args` 插值」，**忽略** `defaultMessage`。⑤ **未命中且 `defaultMessage` 非 null** → 返回「`defaultMessage` + `args` 插值」。⑥ **未命中且 `defaultMessage` 为 null** → 返回 **`key` 原文、不插值**。⑦ `args` 为 `null` / 空数组等价无参数 | `key` 为 `null` / 空白 → IAE（`key 不能为空`）；`locale` **非空**但非法 → IAE（逐字 `locale 非法: <原值>（不是合法 BCP 47）`）。**空串 / 纯空白 locale 不抛** |
| `bundle(locale)` | 整包导出：**显式 locale、不受上下文影响**（AC-09-4）；四字段 + 有序 messages；不可列举来源跳过 + WARN；`dir` 不可用时 `ltr` + WARN；value 下发**文案原文（含 `{n}`）**、不做插值 | `locale` 为 `null` / 空白 / 非法 → IAE（导出不适用「未提供」语义，Q-1）：空白与 `null` 复用 `LocaleNormalizer.normalize` 逐字消息（`locale 非法: <原值>（不是合法 BCP 47）`），不新增措辞 |
| `refresh()` | 显式全清所有来源本地缓存（含 db/kv 懒缓存与 `properties` 快照重建标记）；`properties` 资源仍须重启才变（AC-07-4）；幂等 | — |

- **有状态门面**：`final` + 私有构造，零实例字段；全部方法经 `internal.I18nHolder` 取当前 `I18nEngine`——**未装配 / 已停止 → `I18nException`**（不静默返回 `null`）。
- 门面**纯转发**：`message(key)` 直接转发 `engine().message(null, key, null)`；全量定式直接转发 `engine().message(locale, key, defaultMessage, args)`。`key` 校验、locale 解析、回退链、插值规则全在唯一定义点（§6.3），本类零复制。
- 线程安全：底层注册表与规则类只读；缓存层内部并发安全（§6.2）。
- **无链式载体**：不存在 `local(...)` 方法、不存在 `Localizer` 类型、不存在任何中间对象；消费方不需要判断「该用哪条入口」。

### 5.1.1 已删除：原 `Localizer`（保留编号的墓碑节）

**本节已整体删除**，不再描述任何类型。原 `Localizer`（公共不可变链式载体）承担的职责全部并入 §5.1 的 `I18nKit.message(locale, key, defaultMessage, args)`：

| 原 `Localizer` 能力 | 现落点 |
| --- | --- |
| 绑定已规范化 locale 的载体 | 显式 `locale` 形参（规范化由 `LocaleResolver.resolve` 统一做） |
| `message(key)` / `message(key, args)` 两实例方法 | `message(locale, key, defaultMessage, args)` 全量定式（`args` 空即无参） |
| 「二次规范化幂等」链路 | 不变：`LocaleResolver.resolve` 对已规范化 tag 仍幂等，指令层显式传 `effLang` 亦安全 |

> **编号保留理由（二选一并说明）**：采用「**保留编号 + 墓碑说明**」，不把 §5.2~§5.11 整体前移。原因：`docs/prd.md`、`AGENTS.md`、测试与本文其它章（§16.8.4 等）存在指向 §5.1.1 / §5.2 等小节的**编号级交叉引用**，重排会让历史引用与新引用歧义；墓碑节可让检索旧编号的人立即看到「已删除 + 迁移落点」。

### 5.2 `FormatKit`（公共静态门面，`final`）——Locale 贯通的格式化薄门面

```java
public final class FormatKit {

    public static String formatNumber(String locale, double value);

    public static String formatPercent(String locale, double ratio);

    public static String formatCurrency(String locale, double amount, String currencyCode);

    public static String formatDate(String locale, Date value, DateStyle style);

    public static String formatDate(String locale, Date value);

    public static String formatDateTime(String locale, Date value, TimeZone zone, DateStyle style);

    public static String formatDateTime(String locale, Date value, TimeZone zone);
}
```

- **恰 7 个方法，无其它重载**：全部**locale 首参**、`locale` 可 `null` / 空白（走 §6.3 四级优先级）。既有「值在前、locale 尾置」的 **14 个重载全部删除**，不留转发、不留 `@Deprecated`（B-5，§17.5 逐条映射）。
- **`style=null` → 默认 MEDIUM**（AC-9）；两处 `style` 参数与两个「省略档位」重载**归一落点唯一**：`internal.FormatSupport#styleOrDefault`（返回 `DEFAULT_STYLE` = `DateStyle.MEDIUM`，硬编码、不占配置键，AC-16-8 / AC-12-1 仍 4 键）。
- **非法档位的现状**（AC-16-9 修订）：「四档之外的取值」由 `DateStyle` 枚举在**编译期**排除（D-3，调用方无法构造）；`null` 档位不再是错误——统一按 MEDIUM 处理，`FormatKit` / `FormatSupport` 均**不抛**「档位不能为 null」。
- **`locale` 空白与非空非法的分野**（与 §5.1 同口径，A-2）：`null` / 纯空白 → 未提供、走四级优先级、**不抛**；**非空非法**（如 `zh_CN_`）→ IAE（§8.3 逐字）。

| 维度 | 契约 |
| --- | --- |
| 值 | 数值 `double` / 百分比比例 `double`（`0.85`→`85%`）/ 金额 `double` / 时间点 `java.util.Date` |
| 维度参数 | 数值/百分比：无；货币：`currencyCode`（独立参数，**不从 locale 反推**）；日期时间：`zone`（独立参数，**与 locale 正交**） |
| 档位 | 仅日期/日期时间：`DateStyle` 四档；`null` 与省略档位等价 → MEDIUM |
| locale | **首参**、可 `null` / 空白；复用 `internal.LocaleResolver` 同一解析优先级与同一实现（AC-16-4 / AC-9） |
| 规则数据 | 全部由 JDK `NumberFormat` / `DateFormat` / `Currency` 提供；模块零自建（AC-16-6） |

| 非法入参（统一 IAE，AC-16-5/16-9 修订） | 处理 |
| --- | --- |
| `value == null`（日期值）、`currencyCode == null`、`zone == null` | `IllegalArgumentException`（不返回空串、不输出 `"null"`） |
| `style == null` | **不抛**：按 `DateStyle.MEDIUM` 处理（与省略档位逐字一致） |
| 非法币种（如 `XYZ`） | `Currency.getInstance` 抛 `IllegalArgumentException`，**透传不包装**（E-4） |
| 非法时区（如 `Mars/Base`） | `ZoneId.of` 校验（D-8）抛 `ZoneRulesException` → 转 `IllegalArgumentException` |
| `locale` **非空**非法（如 `zh_CN_`） | `LocaleNormalizer` 抛 `IllegalArgumentException`（Q8 / §8.3 逐字） |
| `locale` 为 `null` / 空白，上下文为空 | 落 `i18n.defaultLocale`，**不抛**（与取文案同优先级） |

### 5.3 `MessageSource`（公共来源扩展点接口）

```java
public interface MessageSource {

    String name();

    String get(String key, String locale);

    default Map<String, String> list(String locale) {
        return null;
    }

    default void refresh() {
    }
}
```

| 方法 | 契约（唯一定义点 = 本接口 javadoc） |
| --- | --- |
| `name()` | 来源稳定名：非空、应用内唯一；`i18n.sources` 以该名引用；重名启动失败（AC-04-4）。模块内含三个保留名 `properties` / `db` / `kv`，消费方自定义名不得与之重复 |
| `get(key, locale)` | 单点命中：`locale` **已由模块规范化**（实现方直接用）；返回译文（可空串，空串=命中）；**`null` 表示无译文**；抛运行时异常 = 本次无译文 + WARN（Q4） |
| `list(locale)` | 选修·整包列举：返回 `key→原文` 映射（`{n}` 不替换）；**`null` 表示不支持**（选修要素④缺失 → 跳过 + WARN）；返回值的 key 顺序不影响导出（导出层用 `TreeMap` 重排） |
| `refresh()` | 选修·运行期刷新：默认无操作（`properties` 的降级表现）；调用方 `I18nKit.refresh()` 逐个触发 |

- **契约与形态无关**（AC-04-3）：存储型/快照型/计算型实现走同一接口。
- 实现方应无状态或自行保证线程安全；模块在启动期构造并持有唯一实例。

### 5.4 `LanguageBundle`（公共不可变值对象，`final`）

```java
public final class LanguageBundle {

    public static LanguageBundle of(String locale, String localeName, String dir,
                                    Map<String, String> messages);

    public String locale();
    public String localeName();
    public String dir();
    public Map<String, String> messages();
}
```

| 项 | 契约 |
| --- | --- |
| `of(...)` | 唯一构造入口（模块装配用）；`messages` 深拷贝为**不可变有序** `Map`（内部 `Collections.unmodifiableMap(new LinkedHashMap<>(...))`，插入序由 `BundleExporter` 的 `TreeMap` 决定）；四参数 null → IAE |
| `locale()` | **规范化后**的 locale tag（如 `zh-CN`） |
| `localeName()` | JDK `Locale#getDisplayName(该Locale)`（该语言在该语言中的名称），禁译名表（AC-14-1） |
| `dir()` | `ltr` / `ltr` 降级 / `rtl`，唯一来源 `internal.LocaleMeta#dir`（D-4） |
| `messages()` | 不可变有序映射；value 恒为 String（AC-09-5）；下发**文案原文**含 `{n}`（Q6；插值只在单条取文案路径发生，§5.6 末条） |

> 消费方 Just Service 把四个访问器拼成 JSON（形状见 §9.4）；模块**不序列化 JSON**（零第三方、无 jackson）。

### 5.5 `DateStyle`（公共枚举）——档位

```java
public enum DateStyle {
    SHORT, MEDIUM, LONG, FULL
}
```

- 与 JDK `DateFormat.SHORT/MEDIUM/LONG/FULL` 一一对应（映射唯一定义点 `internal.FormatSupport#toJdkStyle`）。
- 模块不自定义档位语义、不提供中间档、不接受 pattern（§3.2 第 13 条）。
- **`style = null` → 默认 MEDIUM**（v1.1，D-3 改写）：枚举本身不承载 null 语义，`null` 由 `internal.FormatSupport#styleOrDefault` 归一为 `MEDIUM`，`FormatKit` 与 `FormatSupport` 均**不抛**「档位不能为 null」；四档之外的构造在编译期不存在（AC-9 / AC-16-8）。

### 5.6 `I18nException`（唯一未受检异常）

```java
public class I18nException extends RuntimeException {

    public I18nException(String message);

    public I18nException(String message, Throwable cause);
}
```

- 用于**启动期失败**（配置非法 / 来源重名 / 来源未注册 / 已声明来源依赖缺失 / `defaultLocale` 缺失）与**未装配调用**（§5.1）。
- 运行期取文案故障**不用它**（Q4：WARN 后回退不抛）。
- 消息逐字表见 §8.3；不回显数据库连接串等敏感配置（需求 §8 安全）。

### 5.7 `web.I18nHandler`（公共接入处理器，`extends cn.aifei.core.Handler`）——框架类型例外

```java
public class I18nHandler<I extends Input, O extends Output> extends Handler<I, O> {

    public I18nHandler();

    public I18nHandler(LocaleExtractor<I> extractor);

    public I18nHandler<I, O> setExtractor(LocaleExtractor<I> extractor);

    @Override
    public void handle(String path, I input, O output) throws Exception;
}
```

| 项 | 契约 |
| --- | --- |
| 泛型 | `<I extends Input, O extends Output>` 与框架 `Handler<I,O>` 对齐以 override `handle`；`LocaleExtractor` 只保留 `I`（只读 Input） |
| 构造 | 无参 = 不提取（落 default）；带 extractor = 从请求头提取；`setExtractor(null)` 等价不提取 |
| `handle` 执行序 | ① extractor 非 null 时 `extractor.acceptLanguage(input)` 取原始 header；② `LocaleResolver.parseAcceptLanguage(raw)` 解析首个受支持语种并规范化（非法片段静默忽略）；③ 解析成功 → `LocaleContext.set(tag)`；④ `next != null` 透传下游；⑤ **finally `LocaleContext.clear()`** |
| extractor 异常 | **吞掉**（header 读取失败 → 不绑定 → 落 default，不影响业务） |
| 下游异常 | **原样向上传播**，finally 照常清理（AC-08-6） |
| 链上位置 | **必须第一个 addHandler**（javadoc 与 README 写明） |
| 静态资源 | undertow IO 线程拦截，不进 Handler 链，天然无绑定（trace 同口径） |

> **框架类型例外**：`web.I18nHandler` / `web.LocaleExtractor` 暴露 `cn.aifei.core.Handler` / `Input` / `Output`，与 `aifei-trace` 同构，已登记于根 `AGENTS.md`「已登记的公共面框架类型例外」清单（理由见 §5.7）。

### 5.8 `web.LocaleExtractor`（公共函数式接口）

```java
@FunctionalInterface
public interface LocaleExtractor<I extends Input> {

    String acceptLanguage(I input);
}
```

- 语义：从请求提取原始 `Accept-Language` 头字符串（如 `zh-CN,en;q=0.8`）；**无法提取返回 `null`**。
- 框架 `Input` 无 header API（D-13）：消费方自定义 Input 暴露 header 后以 lambda 提供，如 `input -> input.getHeader("Accept-Language")`。
- 抛出的异常由 `I18nHandler` 吞掉（§5.7）。
- 接口只负责「取原始串」；「解析/规范化/白名单匹配」由 `internal.LocaleResolver#parseAcceptLanguage` 唯一实现。

### 5.9 `aifei.I18nPlugin`（装配插件，`implements cn.aifei.plugin.Plugin`）——框架类型例外

```java
public class I18nPlugin implements Plugin {

    public I18nPlugin(Prop prop);                       // prop == null → IllegalArgumentException

    public I18nPlugin addSource(MessageSource source);  // 显式注册自定义来源；null → IAE；已 start → I18nException

    @Override
    public void start();                                // 无 throws（I18nException 未受检）

    @Override
    public void stop();
}
```

| 项 | 契约 |
| --- | --- |
| 构造期 | 只持 `Prop` 引用与来源列表；不解析、不校验、不建实例（对齐 `HttpPlugin` / `CachePlugin`） |
| `addSource` | 按调用顺序累积；**来源稳定名重复**（含与保留名重复）在 `start()` 统一报错（AC-04-4），不在 add 时报错（保持与 `i18n.sources` 声明的统一校验点） |
| `start()` | ① `I18nConfig.parse(prop.getProperties())`（4 键校验，`defaultLocale` 缺失 → I18nException）；② `SourceRegistry.build(config, explicitSources)`（按 `i18n.sources` 声明顺序解析稳定名→实例，未注册/依赖缺失 → I18nException 含稳定名）；③ `I18nHolder.install(engine)`；④ `started = true`；失败 `catch(RuntimeException\|Error){ I18nHolder.clear(); throw e; }` 防半装配 |
| `stop()` | `I18nHolder.clear()` → `started = false`；不清来源列表；重复 stop no-op；重复 start no-op |
| 装配用法 | `plugins.add(new I18nPlugin(prop).addSource(new MyRemoteSource()))` |

> `Prop` / `Plugin` 只出现在 `aifei` 包；`internal` 只收 `Properties`（§6.1）。

### 5.10 公共面计数口径（供门禁复用）

- 「根包公共类型」= `src/main/java/cn/hg/aifei/i18n/` **直接子级** `.java` 文件（不含子包）：`I18nKit.java` / `FormatKit.java` / `MessageSource.java` / `LanguageBundle.java` / `DateStyle.java` / `I18nException.java` —— **精确 6 个**（`Localizer.java` 已不存在）。
- 「web 包公共类型」= `.../i18n/web/` 直接子级：`I18nHandler.java` / `LocaleExtractor.java` —— **精确 2 个**。
- 「aifei 包公共类型」= `.../i18n/aifei/` 直接子级：`I18nPlugin.java` —— **精确 1 个**。
- 合计 **9 个**；反射断言：`target/classes` 下顶层 public 类型（过滤含 `$` 的嵌套/匿名类）集合**精确等于**上述 9 个全限定名（`cn.hg.aifei.i18n.Localizer` 不在其中）。

### 5.11 命名依据（`Kit` / 接口 / 值对象 / 枚举 / 异常）

| 类型 | 形态 | 命名依据（根 `AGENTS.md` 命名约定） |
| --- | --- | --- |
| `I18nKit` / `FormatKit` | `public final` + 私有构造 + 全 static | **有状态门面**：需先经 `I18nPlugin.start()` 装配、再取实例才能干活；未装配失败 → `Kit`（去掉入参就产不出结果，非 `Util`） |
| ~~`Localizer`~~ | ~~`public final` + 包级构造 + 两实例方法~~ | **v1.1 已删除**（§5.1.1 墓碑节）：链式载体不再是本模块的形态，取文案统一为 `I18nKit` 的两个静态方法（全量定式 + 单参便捷） |
| `MessageSource` | `public interface` | 行为角色用名词 `XxxSource`（来源扩展点） |
| `LanguageBundle` | `public final` 值对象 | 值对象按 Java 习惯用名词 |
| `DateStyle` | `public enum` | 枚举表意，对应 JDK `FormatStyle` 四档 |
| `I18nException` | `public class extends RuntimeException` | 异常用 `XxxException` |
| `I18nHandler` / `LocaleExtractor` | `web` 包公共类型 | 对齐框架 `cn.aifei.core.Handler` 与 trace 同构 |
| `I18nPlugin` | `aifei` 包 | 对齐 `HttpPlugin` / `CachePlugin` 装配入口 |

---

## 6. 内部结构

### 6.1 包结构与依赖方向

```text
cn.hg.aifei.i18n                 根包：6 公共类型（门面 + 扩展点 + 值对象 + 枚举 + 异常；无链式载体）
cn.hg.aifei.i18n.web             接入包：2 公共类型（Handler 链接入）
cn.hg.aifei.i18n.aifei           装配包：1 公共类型（I18nPlugin，唯一 Prop/Plugin）
cn.hg.aifei.i18n.internal        非承诺实现（规则类 + 引擎）
cn.hg.aifei.i18n.defaultSource   3 默认来源实现（PropertiesSource / DbSource / KvSource）

依赖方向（门禁强制）：
  aifei.I18nPlugin ──→ internal ──→ 根包（I18nKit / MessageSource / LanguageBundle / I18nException）
  web.I18nHandler ──→ 根包 + internal.LocaleResolver / LocaleContext
  web.LocaleExtractor ──→ cn.aifei.core.Input
  internal.* ──→ 根包类型；仅 I18nHolder/引擎 可写门面安装
  defaultSource.KvSource ──→ (方法体内) cn.hg.aifei.cache.CacheKit；字段/签名只用 JDK 类型
  defaultSource.DbSource ──→ (方法体内) cn.aifei.db.Db / Row（随 aifei provided）

  禁止：根包/web 包 import cn.aifei.*（web 的 core 例外见 §5.7）；
        根包/web/internal import cn.hg.aifei.cache.*（仅 KvSource 方法体例外）；
        任何文件 import java.sql.*；任何文件用 ServiceLoader / META-INF/services；
        cn.hg.aifei.cache.* 出现在任何公共方法签名。
```

**`aifei-cache` 缺失的类加载期防护**（AC-11-1，对齐 `aifei-lock` 的教训）：`KvSource` 的**字段、方法签名、父类**只出现 JDK/`MessageSource` 类型，对 `cn.hg.aifei.cache.CacheKit` 的引用**只在方法体内**（JVM 延迟解析）；`SourceRegistry` 在实例化 `kv` 前用 `Class.forName("cn.hg.aifei.cache.CacheKit")`（带 `Thread.currentThread().getContextClassLoader()`）探测，缺失 → 抛 `I18nException`（含稳定名 `kv` 与「缺少依赖 aifei-cache」提示），**不静默退回 properties**。未声明的来源一律不实例化、不探测（AC-11-3）。

### 6.2 各类型职责（★ 后为唯一职责点）

| 类型 | 职责 |
| --- | --- |
| `internal.I18nConfig` | **★ 4 配置键名/默认值/解析/校验/非法消息唯一定义点**：`parse(Properties)`；`defaultLocale()`（必填）/ `locales()`（可空=不设白名单）/ `sources()`（默认 `["properties"]`）/ `cacheTtlMillis()`（默认 60000，≤0 不缓存） |
| `internal.LocaleNormalizer` | **★ locale 规范化 + 严格 BCP47 校验唯一定义点**：`normalize(String)`（`_`→`-` + `Locale.Builder`）；`tryNormalize(String)`（请求头用，非法返回 `null` 不抛） |
| `internal.LocaleResolver` | **★ 生效 locale 四级优先级 + 「空白 = 未提供」唯一定义点**：`resolve(String locale)`（`null` / 空白 → 视为未提供 → 上下文 → 默认；非空 → 规范化；显式 > 上下文 > 默认）；**★ Accept-Language 解析唯一定义点**：`parseAcceptLanguage(String raw)`（首个受支持语种，非法片段静默忽略） |
| `internal.LocaleContext` | **★ ThreadLocal 持有唯一定义点**：`set(String)` / `get()` / `clear()`；普通 `ThreadLocal<String>`（非 Inheritable） |
| `internal.I18nHolder` | **★ 运行期引擎持有唯一定义点**：`install(I18nEngine)` / `engine()`（未装配 → I18nException）/ `clear()` |
| `internal.SourceRegistry` | **★ 稳定名注册与重名判定唯一定义点**：`build(config, List<MessageSource>)`（按 `i18n.sources` 顺序解析、重名/未注册/依赖缺失 → I18nException）、`orderedSources()` |
| `internal.FallbackChain` | **★ 回退链唯一定义点**：`getOrNull(key, locale, sources, defaultLocale, cache)`——两轮（生效 locale 逐来源 → 默认 locale 逐来源）+ 未命中 DEBUG + 故障 WARN + 未命中返回 `null`；`get(key, locale, …)` 委托 `getOrNull` 并兜底 key 原文（引擎现只用 `getOrNull`，`get` 保留为唯一兜底语义载体） |
| `internal.CacheLayer` | **★ 缓存键拼装 + TTL 判定 + 全清唯一定义点**：`get(key, locale, loader)` / `clearAll()`；TTL≤0 直接回源；空串命中与未命中哨兵区分 |
| `internal.MessageInterpolator` | **★ 纯 `{n}` 位置替换唯一定义点**：`format(pattern, args)` = 单趟扫描自实现，只把**严格** `{` + 十进制数字（无前导零，或恰为 `0`）+ `}` 替换为 `String.valueOf(args[n])`；缺参 / 非法形态 / 未闭合一律原样保留、绝不抛；`args` 为 `null` 或长度 0 → 原文返回；**不 import `java.text.MessageFormat`**、不做格式类型 / 单引号 / 嵌套；**无** `formatEmpty`（§8.1 插值口径） |
| `internal.BundleExporter` | **★ 整包导出唯一定义点**：`export(locale, sources)`——按序合并可列举来源（先命中先返回）+ `TreeMap` 稳定排序 + 原文 value（含 `{n}`）+ 不可列举/故障跳过 WARN + 装配四字段；`locale` 必填（`null` / 空白 / 非法 → `LocaleNormalizer` IAE） |
| `internal.LocaleMeta` | **★ `localeName` / `dir` 判定唯一定义点**：`localeName(Locale)`（`getDisplayName`）；`dir(Locale)`（`ComponentOrientation` + `catch(LinkageError\|RuntimeException)` 降级 `ltr` + WARN，D-4） |
| `internal.FormatSupport` | **★ 格式化薄封装唯一定义点**（**locale 首参**）：`number(locale, value)` / `percent(locale, ratio)` / `currency(locale, amount, currencyCode)` / `date(locale, value, style)` / `dateTime(locale, value, zone, style)` + `styleOrDefault`（**`null` → `DEFAULT_STYLE`=MEDIUM 的唯一归一点**）+ `toJdkStyle`（枚举映射）+ 参数校验（null 值 / 币种 / 时区）+ 小数位取自 `Currency`（E-5）+ locale 经 `LocaleResolver` 解析（空白视为未提供） |
| `internal.I18nEngine` | **★ 编排门面后端 + `key` 非空校验唯一定义点**：持有 config / sources / cache；`message(locale, key, defaultMessage, args)` 首行校验 `key`（`null` / 空白 → IAE，§8.3 逐字，`|` 不切分），再委派 `LocaleResolver.resolve(locale)`（空白视为未提供）→ `FallbackChain#getOrNull` → 三分支（命中 → `MessageInterpolator.format(译文, args)`；未命中且 `defaultMessage != null` → `format(defaultMessage, args)`；未命中且 `defaultMessage == null` → 返回 `key` 原文、**不插值**）；`bundle` / `refresh` 转发规则类；本身不实现回退/解析/插值规则 |
| `defaultSource.PropertiesSource` | classpath 多文件语言包按 locale 精确拼资源名 + 按需载入 + 内存缓存（`name=properties`）：`DEFAULT_RESOURCE`（`i18n.properties`）承载 `i18n.defaultLocale` 文案，`i18n_<locale>.properties`（`-` 换 `_`）为各语种，默认语言同名 key 以语种文件覆盖；资源缺失→空映射不 WARN，IOException→WARN；`refresh()` 无操作（须重启）；零第三方 |
| `defaultSource.DbSource` | 只读查询（`name=db`），参数化 SQL，不执行 DDL；按 key 懒缓存；可列举（D-6）；SQL 由消费方建表（§9.5） |
| `defaultSource.KvSource` | 经 `CacheKit`（`aifei-cache`，optional）命中（`name=kv`）；按 key 懒缓存；不可列举（`list()` 返回 `null`，D-6）；类加载期依赖防护见 §6.1 |
| `aifei.I18nPlugin` | 装配入口：解析配置、建注册表、装门面、失败回滚、幂等 |

### 6.3 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| `key` 非空校验（`null` / 空白 → IAE，消息 §8.3 逐字；**`|` 为普通字符、不切分**，无内联默认文本机制） | `internal.I18nEngine#message` |
| 配置键名 / 默认值 / 解析 / 校验 / 非法消息 | `internal.I18nConfig` |
| locale 规范化（`_`→`-`、语言小写、地区大写、脚本首字母大写）与严格 BCP47 校验 | `internal.LocaleNormalizer` |
| 生效 locale 四级优先级 + Accept-Language 首个受支持语种解析 | `internal.LocaleResolver` |
| **空白 locale = 未提供**（`null` / 纯空白 → 视为未提供、逐级下探；取文案与格式化两条路径**同一口径**，A-2） | `internal.LocaleResolver#resolve`（唯一入口；入口层不得各自判空白） |
| ThreadLocal 持有与 set/get/clear | `internal.LocaleContext` |
| 回退链（两轮逐来源 + 未命中哨兵 `null` / key 原文 + DEBUG/WARN 分级） | `internal.FallbackChain`（`getOrNull` 未命中返回 `null`，`get` 委托并兜底 key） |
| 缓存键拼装、TTL 判定、全清、空串/未命中区分 | `internal.CacheLayer` |
| **纯 `{n}`** 位置插值（严格形态替换；缺参 / 非严格形态 / 未闭合一律原样保留、不抛；**唯一插值语义**，无占位符清空） | `internal.MessageInterpolator#format` |
| 整包 key 排序（`TreeMap` 自然序）、叠加合并、原文下发、跳过 WARN | `internal.BundleExporter` |
| `localeName` 与 `dir`（JDK API + 降级） | `internal.LocaleMeta` |
| 档位枚举→JDK 常量映射、币种小数位、币种/时区校验、格式化 locale 解析（locale 首参、空白视为未提供） | `internal.FormatSupport`（locale 解析再委派 `LocaleResolver`，不另写） |
| 来源稳定名注册与重名判定 | `internal.SourceRegistry` |
| 运行期实例持有与「未装配」消息 | `internal.I18nHolder` |
| 默认档位 MEDIUM：**`style=null` 与省略档位的归一**（唯一落点） | `internal.FormatSupport#styleOrDefault`（常量 `DEFAULT_STYLE` = `MEDIUM`） |
| `I18nException` / `IllegalArgumentException` 消息措辞 | §8.3 逐字表（各抛出点按表实现，不各写措辞） |
| 模块日志获取（`Log.get(本类.class)`，禁 static/System.err） | `internal.FallbackChain` / `internal.BundleExporter` / `internal.LocaleMeta` / `internal.I18nEngine` / `defaultSource.PropertiesSource` 五个 WARN 点 |

---

## 7. 配置键全名清单（`i18n.*`，恰好 4 键）

> 全部键名写全前缀；`internal.I18nConfig` 是这些字面量的**唯一定义点**，其余类不得手写（一律引用常量）。**无启用开关、无第五键**（AC-12-1/12-2）；档位 MEDIUM 硬编码不占键（AC-16-8）。

| # | 完整键名 | 类型 | 必填/默认 | 语义 | 非法值 → 启动失败（`I18nException`，消息含键名与原值） |
| --- | --- | --- | --- | --- | --- |
| 1 | `i18n.defaultLocale` | BCP47 字符串 | **必填，无默认** | 回退链终点；无显式/上下文/请求头时的生效语种 | 缺失 → `缺少必填配置项 i18n.defaultLocale`；非法 → `配置项 i18n.defaultLocale 非法: <原值>（不是合法 BCP 47）` |
| 2 | `i18n.locales` | 逗号分隔 locale 列表 | 可选；空=不设白名单 | 请求头匹配与导出合法性判断（导出以显式 locale 为准，白名单用于判定「是否受支持」，AC-12-6） | 任一片段非法 → `配置项 i18n.locales 非法: <原值>（含非法 BCP 47 片段）` |
| 3 | `i18n.sources` | 逗号分隔稳定名有序清单 | 可选；默认 `properties` | 顺序 = 叠加与回退顺序 | 声明了未注册名 → 见 §8.3 来源错误（含稳定名） |
| 4 | `i18n.cache.ttlMillis` | long（毫秒） | 可选；默认 `60000` | db/kv 懒缓存 TTL；`≤0` 不缓存 | 非整数 → `配置项 i18n.cache.ttlMillis 非法: <原值>（要求整数）` |

**配置装载位置**：`aifei.I18nPlugin#start()` 内 `prop.getProperties()` 一行读取 → `internal.I18nConfig.parse(Properties)` 承接解析与校验（`internal` 不得 import `Prop`）。

---

## 8. 行为契约要点与异常语义表

### 8.1 行为契约速查

- **回退链固定**：`按 locale 逐来源 → 默认 locale 逐来源 → 未命中`；未命中后按 §8.1「三分支」决定返回默认文案还是 `key` 原文，并记 DEBUG（含 key 与 locale），无 strict 模式（AC-03-3：未知键不识别）。
- **空串是命中**：来源返回 `""` 视为命中，不回退（A-1 / AC-02-3）。
- **`key` 无魔法（v1.1）**：`key` 就是 `key`。`|` 是**普通字符**，按整串查询、不切分、无「内联默认文本」机制（`DefaultTextResolver` 已删除）；`key` 唯一约束是 `null` / 空白 → IAE（§8.3 逐字，抛出点 `I18nEngine#message`）。`a|b` 命中译文则返回译文，未命中且无 `defaultMessage` 则原样返回 `a|b`（不再返回 `a` 或空串）。
- **三分支返回口径（v1.1，唯一）**：命中判定只看回退链是否返回 `null`（**不比较返回值与 `key`**，空串 `""` 仍是命中）：
  1. **命中译文** → `MessageInterpolator.format(译文, args)`；`defaultMessage` **完全忽略**（含 `args` 为空时占位符原样保留，不用默认文案顶替）；
  2. **未命中且 `defaultMessage != null`** → `MessageInterpolator.format(defaultMessage, args)`（默认文案**正常插值**；`defaultMessage=""` 是合法默认文案，返回空串）；
  3. **未命中且 `defaultMessage == null`** → 返回 **`key` 原文、不做插值**（`key=raw{0}` + `args` 仍返回 `raw{0}`，S-4）。
- **插值口径（v1.1，唯一插值语义）**：只把**严格** `{十进制数字}`（`{0}` / `{1}`…；**无前导零**，或恰为单个 `0`）替换为 `String.valueOf(args[n])`。
  - 缺参（`n >= args.length`）→ 该占位符**原样保留**、不抛；
  - `args == null` 或长度 0 → 原文原样返回；
  - **非严格形态一律原样保留、不抛**：`{00}` / `{ 0 }` / `{0,number}` / `{0,date}` / 嵌套 / 未闭合 `{` / 孤立 `}`（A-6，纯扫描的自然结果）；
  - **单引号不做转义**：`don't {0}` → `don't Bob`（不再要求写 `don''t`，S-5）；
  - `args` 元素为 `null` → 输出字面量 `null`（`String.valueOf`，A-3）；
  - **不委派** `java.text.MessageFormat`、**不引入**任何第三方、**无**「占位符清空」第二语义（`formatEmpty` 已删除）。
- **来源故障不中断**：来源抛运行时异常 = 该来源本次无译文，继续回退 + WARN（含稳定名与 key，AC-15-1~15-4）；全部故障仍返回 key 原文（AC-15-2）。
- **叠加顺序**：`i18n.sources` 声明顺序，先命中先返回；默认来源无特权（AC-05-1 / AC-06-4）。
- **Locale 优先级**：显式 > 上下文 > Accept-Language > `i18n.defaultLocale`；唯一定义点 `LocaleResolver`，格式化复用同一实现（AC-16-4）。
- **规范化先于一切**：任何 locale 入参先 `LocaleNormalizer.normalize`，再参与匹配/缓存 key/导出字段（AC-08-9 / AC-14-4）。
- **Web 绑定 + finally 清理**：`I18nHandler` 第一个 addHandler；异常路径仍清理；同线程两次请求不串语言（AC-08-5/08-6）。
- **导出独立**：`bundle(locale)` **显式 locale、必填**（`null` / 空白 / 非法 → IAE，Q-1），不受上下文影响（AC-09-4）；value 恒为原文字符串、含 `{n}`（Q6 / AC-09-5）；不可列举/故障来源跳过 + WARN（Q2 / AC-09-6 / AC-15-5）。
- **一致性**：单条取文案与整包导出对「可列举来源覆盖的 key」取同一来源同一值，缓存/refresh 后仍一致（AC-10-1~10-3）；仅存于不可列举来源的 key 不在整包中（AC-10-4，合法例外）。
- **缓存**：db/kv 按 key 懒加载、TTL 内命中、到期回源；`refresh()` 全清；TTL≤0 每次回源；`properties` 改值须重启（AC-07-1~07-4）。
- **格式化**：数值分隔符随 locale、币种/时区正交、小数位随币种、百分比随 locale、日期字段序随 locale、默认 MEDIUM、跨 JDK 由 JDK 数据决定（§9.8）。
- **四处易混边界**（对齐核对报告 §五，必须显式区分）：
  - **(a) `zh_CN_` ≠ `zh_CN`**：前者规范化后 `zh-CN-`，严格 BCP47 非法 → 显式传参 IAE / 请求头忽略；后者 `zh-CN` 合法命中（AC-08-7/08-8 vs AC-08-9/14-4）。
  - **(b) 缺参占位符 ≠ null 值**：文案插值 `{n}` 参数少于占位符 → 缺参原样保留、不抛（AC-01-2 / AC-6）；格式化入口传 null 值/币种/时区 → IAE（AC-16-9）。属不同能力路径。
  - **(c) locale 缺省 ≠ null 维度参数**：无显式 locale 且上下文空 → 落 defaultLocale、不抛（AC-16-5）；值/币种/时区为 null → IAE（AC-16-9）。
  - **(d) 空白 locale ≠ 非法 locale（v1.1 新增）**：`null` / `""` / `"   "` → **未提供**，走四级优先级、不抛（AC-4，S-1）；`zh_CN_` 等**非空**非法串 → IAE（拒绝面收窄，AC-08-7 修订）。`bundle(locale)` 是唯一例外：空白与 null 均 IAE（Q-1）。

### 8.2 异常语义表（全部失败路径）

| # | 场景 | 行为 | 异常 / 日志 |
| --- | --- | --- | --- |
| 1 | 显式 locale **非空**非法（如 `zh_CN_`） | 拒绝 | `IllegalArgumentException`（§8.3 逐字） |
| 1a | 显式 locale 为 `null` / 空串 / 纯空白（取文案与格式化路径） | 视为**未提供**，逐级下探四级优先级 | 无异常（S-1 / A-2） |
| 1b | `bundle(locale)` 的 locale 为 `null` / 空白 / 非法 | 拒绝（导出必须显式，不适用「未提供」） | `IllegalArgumentException`（§8.3 逐字，Q-1） |
| 1c | 未命中且 `defaultMessage` 非 null | 返回默认文案 + `args` 插值 | DEBUG（未命中，含 key + locale）；无 WARN / ERROR |
| 1d | `key` 含 `|` | `|` 为普通字符，按**整串**查询 | 无（不切分、无内联默认文本） |
| 2 | 请求头含非法片段 | 静默忽略该片段，其余继续匹配；全不可用落 default | 无异常 |
| 3 | 取文案全部来源未命中且 `defaultMessage == null` | 返回 **`key` 原文（不插值）** | DEBUG（含 key + locale），无 WARN/ERROR |
| 4 | 某来源译文为空串 | 返回空串，视为命中 | 无 |
| 5 | 某来源运行期抛异常（取文案） | 该来源本次无译文，继续回退 | WARN（含稳定名 + key），不向上抛 |
| 6 | 全部来源抛异常 | 返回 key 原文 | WARN（每个故障来源一条），不向上抛 |
| 7 | 整包导出遇不可列举来源 | 跳过该来源，导出成功 | WARN（含稳定名） |
| 8 | 整包导出某来源抛异常 | 跳过该来源，导出成功 | WARN（含稳定名） |
| 9 | `dir` 判定能力不可用 | `dir=ltr`，导出成功 | WARN（含 locale），不改 JSON 形状 |
| 10 | 未配置 `i18n.defaultLocale` | 启动失败 | `I18nException`（§8.3） |
| 11 | 配置项取值非法 | 启动失败 | `I18nException`（含键名 + 原值） |
| 12 | 两个来源同稳定名 | 启动失败 | `I18nException`（含稳定名 + 「重复」） |
| 13 | `i18n.sources` 声明未注册稳定名 | 启动失败 | `I18nException`（含该名） |
| 14 | 声明 `kv` 但 classpath 无 `aifei-cache` | 启动失败，不静默降级 | `I18nException`（含 `kv` + 缺失依赖提示） |
| 15 | 某来源依赖缺失但未被声明 | 启动成功（不参与） | 无 |
| 16 | 未装配调用 `I18nKit` / `FormatKit` 门面 | 拒绝 | `I18nException`（未装配） |
| 17 | 格式化 `null` 值 / `null` 币种 / `null` 时区 | 拒绝 | `IllegalArgumentException`（不返回空串、不输出 `"null"`）。**`style = null` 不属本行**：按 MEDIUM 处理（AC-9） |
| 18 | 显式非法币种 / 非法时区 | 拒绝 | `IllegalArgumentException`（币种透传 `Currency.getInstance`；时区由 `ZoneId.of` 转换） |
| 19 | 无显式 locale 且上下文为空（格式化） | 落 `i18n.defaultLocale` | 无异常 |
| 20 | `I18nHandler` 下游抛异常 | 原样向上传播，finally 清理 | 原异常 |
| 21 | extractor 抛异常 | 吞掉，不绑定，落 default | 无（被吞） |
| 22 | 重复 `I18nKit.refresh()` / 空来源刷新 | 幂等 | 无 |
| 23 | `refresh()` 某来源抛异常 | 跳过该来源，继续刷新其余；不向上抛 | WARN（含稳定名） |
| 24 | `properties` 资源读取抛 `IOException` | 按已读结果继续（资源缺失即空来源），不启动失败 | WARN（含资源名） |

### 8.3 `IllegalArgumentException` / 启动失败消息（唯一措辞来源）

| 场景 | 消息（逐字模板） |
| --- | --- |
| 显式 locale **非空**非法（取文案 / 格式化）；`bundle` 的 locale 为 `null` / 空白 / 非法 | `locale 非法: <原值>（不是合法 BCP 47）`（唯一措辞，由 `LocaleNormalizer` 抛出；空白 locale 在取文案/格式化路径**不进入本行**） |
| `I18nEngine#message` 的 `key` 为 `null` / 空白（经 `I18nKit.message` 两种形态、`#i18n` 指令转发） | `key 不能为空`（唯一抛出点；`|` 不切分、不影响本校验） |
| 格式化 null 值 / null 币种 / null 时区 | `值不能为 null` / `币种代码不能为 null` / `时区不能为 null`（**无「档位不能为 null」**：`style=null` 归一为 MEDIUM） |
| 非法币种 | `币种代码非法: <原值>`（由 `Currency.getInstance` 的 IAE 透传不包装，消息以 JDK 为准） |
| 非法时区 | `时区非法: <原值>`（由 `ZoneId.of` 转换） |
| `new I18nPlugin(null)` | `prop can not be null` |
| `addSource(null)` | `source can not be null` |
| `LanguageBundle.of` 参数 null | `locale / localeName / dir / messages 均不能为 null`（按实际参数名给出具体项） |
| 缺失 `defaultLocale` | `缺少必填配置项 i18n.defaultLocale` |
| 配置项非法 | `配置项 <键名> 非法: <原值>（要求 <说明>）` |
| 来源重名 | `来源稳定名重复: <稳定名>` |
| 来源未注册 | `来源未注册: <稳定名>` |
| 来源依赖缺失 | `来源 <稳定名> 依赖缺失: 缺少 aifei-cache（请显式引入 io.github.gollyhu:aifei-cache）` |
| 未装配调用门面 | `i18n 未装配或已停止，请先注册 I18nPlugin` |

> 消息中 `<原值>` / `<稳定名>` / `<键名>` 为运行时占位，不回显连接串等敏感配置（需求 §8 安全）。
>
> **指令层消息归属**：`#i18n` 的 `locale` / `default` 重复、`#dir` 非法值、`#lang` / `#dir` 参数过多等模板特有消息统一登记在 **§16.8.3**（本节为其唯一入口，各抛出点按表实现，不各写措辞）。

---

## 9. 使用链路与契约（README / testing 素材，唯一来源）

### 9.1 服务层取文案

```text
装配期：plugins.add(new I18nPlugin(prop));

请求期①（显式 locale + 参数）：
String text = I18nKit.message("zh-CN", "login.title", null, "Bob");
        → locale 非空 → LocaleNormalizer 规范化 → 显式 zh-CN（最高优先级）
        → FallbackChain: zh-CN 逐来源 → 默认 locale 逐来源 → 未命中
        → 命中 "hello {0}" → MessageInterpolator.format（纯 {n}）→ "hello Bob"

请求期②（省略 locale + 兜底文案）：
String text2 = I18nKit.message(null, "login.title", "登录 {0}", "Bob");
        → locale 为 null = 未提供 → 四级优先级（上下文 > 请求头 > defaultLocale）
        → 未命中且 defaultMessage 非 null → "登录 Bob"（不出现空槽）

请求期③（最简）：
String text3 = I18nKit.message("login.title");   // 等价 message(null, "login.title", null)
```

### 9.2 模板渲染取文案

模板渲染用例落模块测试内。思路：在测试中构造「模板函数 → `I18nKit.message("zh-CN", k, null)`」的最小包装（等价消费方 Enjoy 模板函数的一行调用），断言其输出与服务层同一 key/locale 逐字相等：

```text
// 测试内：模拟模板函数（与消费方模板函数形态一致）
Function<String,String> tpl = k -> I18nKit.message("zh-CN", k, null);
assertEquals(I18nKit.message("zh-CN", "login.title", null), tpl.apply("login.title"));
```

> 真实 Enjoy 指令路径（`#i18n` → `I18nKit.message(effLang, key, defaultVal, args)`）见 §16.4.1；本节只保留「无模板引擎依赖」的最小等价性断言。

> 该断言证明「同一入口、同一回退语义」在模板路径成立；不引入 Enjoy 依赖（零第三方）。

### 9.3 Web 入口装配（Web 清理用例）

```text
AppConfig 装配（使用方，非本模块）：
  settings.addHandler(new I18nHandler<InputImpl, OutputImpl>(
      input -> input.getHeader("Accept-Language")));   // 必须第一个 addHandler
  plugins.add(new I18nPlugin(prop));

请求：GET /，Accept-Language: zh-CN,en;q=0.8
  → I18nHandler: extractor 取头 → parseAcceptLanguage → "zh-CN" → LocaleContext.set
  → next.handle(...)（业务 I18nKit.message(key) 无显式 locale → 读上下文 zh-CN）
  → finally LocaleContext.clear()
第二个请求（en）不继承第一个（AC-08-5）；下游抛异常仍清理（AC-08-6）。
```

### 9.4 语言包下发（模块不提供端点）

消费方 Just Service 一行（伪代码，说明形态，非本模块代码）：

```java
// 消费方 @Path 方法：
LanguageBundle b = I18nKit.bundle("zh-CN");   // 显式 locale（必填；null / 空白 → IAE）
// 将 b.locale()/b.localeName()/b.dir()/b.messages() 写为 JSON 响应
// 注意：messages 的 value 是文案原文（含 {n}），插值只在单条取文案路径发生（§5.6 末条）
```

JSON 契约（四字段固定，写进 README）：

```json
{ "locale": "zh-CN", "localeName": "中文（中国）", "dir": "ltr", "messages": { "login.title": "登录", "login.submit": "提交" } }
```

**边界（基线）**：整包导出按来源可列举范围原样输出，**不补齐缺译**；§1.1 的唯一回退链（含默认 locale 与 key 原文兜底）**仅作用于单条取文案路径**（`I18nKit.message` / `#i18n`），不作用于 `I18nKit.bundle`。不可列举来源（如 `kv`）跳过 + WARN（D-6）。

### 9.5 `db` 来源建表 SQL（随文档交付，模块不执行 DDL）

```sql
CREATE TABLE IF NOT EXISTS i18n_message (
  locale VARCHAR(32)   NOT NULL COMMENT '规范化后的 BCP 47 locale',
  msg_key VARCHAR(255) NOT NULL COMMENT '文案 key',
  content VARCHAR(4096) NOT NULL COMMENT '文案原文（含 {n} 占位符）',
  PRIMARY KEY (locale, msg_key)
) COMMENT='i18n 文案表（模块只读，DDL 由消费方执行）';
```

- `DbSource` 只读：`SELECT content FROM i18n_message WHERE locale=? AND msg_key=?`（参数化）；列举：`SELECT msg_key, content FROM i18n_message WHERE locale=?`（D-6）。
- 表名/列名固定为契约（变更属破坏性，须先改本文 §9.5）。

### 9.6 来源扩展接入步骤（AC-04-1）

1. 实现 `MessageSource`：`name()` 返回唯一稳定名（不与 `properties`/`db`/`kv` 及已注册名重复）；`get(key, locale)` 返回译文（可空串，空串=命中）或 `null`；按需覆写 `list(locale)`（可列举）/ `refresh()`。**形参名统一为 `locale`**（非破坏性，覆写方法参数名可自定）。
2. 使用方装配：`plugins.add(new I18nPlugin(prop).addSource(new MySource()))`。
3. 在 `i18n.sources` 中按需要的顺序声明稳定名（如 `i18n.sources=mySource,properties`）。
4. **模块源码与 pom 零改动**（AC-04-1）；仅 `list()` 缺失时整包导出跳过 + WARN（AC-04-2）。

### 9.7 整包 key 稳定排序口径

`internal.BundleExporter` 用 `TreeMap<String,String>` 收集所有可列举来源的 `key→value`（先命中先返回），迭代顺序即 `String.compareTo` 升序；导出为不可变 `LinkedHashMap` 保持该顺序。**顺序规则一经确定不得随实现变化**。

### 9.8 跨 provider 稳定断言口径（AC-16）

涉及 JDK 输出字面量的用例**只断言跨 provider 稳定的性质**：
- 数值：分隔符随 locale（`de-DE` 千位 `.`/小数 `,`，`en-US` 相反），不写死完整串以外的实现细节；
- 货币：**不写死符号字符**，断言「USD/CNY 输出互不相等 + 各含本币种可辨识符号」「JPY 0 位小数」「同币种 zh-CN 与 en-US 输出不同」（E-5/E-7）；
- 日期：**不比对完整串**，以月份名（如 `Nov`/`Jan`）为锚点断言相对「日」的位置（E-8），时区正交断言「同刻不同区输出时刻不同」；
- 百分比：断言「两 locale 输出不等价写法 + `0.85` 输出等价 `85%` 语义」；
- README 推荐 `-Djava.locale.providers=CLDR` 统一行为（Java 8 默认 JRE，Java 9+ 默认 CLDR）。

---

## 10. 类图与关键时序图

### 10.1 类图

```mermaid
classDiagram
    direction LR

    class I18nKit {
        <<final, 全 static>>
        +message(String)$ String
        +message(String, String, String, Object...)$ String
        +bundle(String)$ LanguageBundle
        +refresh()$ void
    }

    class FormatKit {
        <<final, 全 static>>
        note "恰 7 个方法、locale 首参，完整签名见 §5.2"
        +formatNumber(String, double)$ String
        +formatPercent(String, double)$ String
        +formatCurrency(String, double, String)$ String
        +formatDate(String, Date[, DateStyle])$ String
        +formatDateTime(String, Date, TimeZone[, DateStyle])$ String
    }

    class MessageSource {
        <<interface>>
        +name() String
        +get(String, String) String
        +list(String) Map
        +refresh() void
    }

    class LanguageBundle {
        <<final, 值对象>>
        -String locale
        -String localeName
        -String dir
        -Map~String,String~ messages
        +of(String, String, String, Map)$ LanguageBundle
        +locale() String
        +localeName() String
        +dir() String
        +messages() Map
    }

    class DateStyle {
        <<enum>>
        SHORT
        MEDIUM
        LONG
        FULL
    }

    class I18nException {
        <<extends RuntimeException>>
        +I18nException(String)
        +I18nException(String, Throwable)
    }

    class I18nHandler {
        <<web, extends cn.aifei.core.Handler>>
        -LocaleExtractor~I~ extractor
        +I18nHandler()
        +I18nHandler(LocaleExtractor~I~)
        +setExtractor(LocaleExtractor~I~) I18nHandler
        +handle(String, I, O) void
    }

    class LocaleExtractor {
        <<web, @FunctionalInterface>>
        +acceptLanguage(I input) String
    }

    class I18nPlugin {
        <<aifei, implements cn.aifei.plugin.Plugin>>
        -Prop prop
        -List~MessageSource~ sources
        -boolean started
        +I18nPlugin(Prop)
        +addSource(MessageSource) I18nPlugin
        +start() void
        +stop() void
    }

    class I18nConfig {
        <<internal, final>>
        +parse(Properties)$ I18nConfig
        +defaultLocale() String
        +locales() List~String~
        +sources() List~String~
        +cacheTtlMillis() long
    }

    class LocaleNormalizer {
        <<internal, final>>
        +normalize(String)$ String
        +tryNormalize(String)$ String
    }

    class LocaleResolver {
        <<internal, final>>
        +resolve(String)$ String
        +parseAcceptLanguage(String)$ String
    }

    class LocaleContext {
        <<internal, final>>
        -ThreadLocal~String~ localeTL
        +set(String)$ void
        +get()$ String
        +clear()$ void
    }

    class FallbackChain {
        <<internal, final>>
        +getOrNull(String, String, List, String, CacheLayer)$ String
        +get(String, String, List, String, CacheLayer)$ String
    }

    class CacheLayer {
        <<internal, final>>
        +get(String, String, Loader)$ String
        +clearAll()$ void
    }

    class MessageInterpolator {
        <<internal, final>>
        +format(String, Object...)$ String
    }

    class BundleExporter {
        <<internal, final>>
        +export(String, List)$ LanguageBundle
    }

    class LocaleMeta {
        <<internal, final>>
        +localeName(Locale)$ String
        +dir(Locale)$ String
    }

    class FormatSupport {
        <<internal, final>>
        +DEFAULT_STYLE$ DateStyle
        +styleOrDefault$ DateStyle
        +number(String, double)$ String
        +percent(String, double)$ String
        +currency(String, double, String)$ String
        +date(String, Date, DateStyle)$ String
        +dateTime(String, Date, TimeZone, DateStyle)$ String
        +toJdkStyle(DateStyle)$ int
    }

    class SourceRegistry {
        <<internal, final>>
        +build(I18nConfig, List)$ SourceRegistry
        +orderedSources() List~MessageSource~
    }

    class I18nEngine {
        <<internal>>
        +message(String, String, String, Object...) String
        +bundle(String) LanguageBundle
        +refresh() void
    }

    class I18nHolder {
        <<internal, final>>
        +install(I18nEngine)$ void
        +engine()$ I18nEngine
        +clear()$ void
    }

    class PropertiesSource {
        <<defaultSource>>
    }
    class DbSource {
        <<defaultSource>>
    }
    class KvSource {
        <<defaultSource>>
    }

    class Handler {
        <<cn.aifei.core, 框架类>>
        +Handler~I,O~ next
    }
    class Input {
        <<cn.aifei.core, 框架接口>>
    }
    class Prop {
        <<cn.aifei.util, 框架类>>
    }

    MessageSource <|.. PropertiesSource : implements
    MessageSource <|.. DbSource : implements
    MessageSource <|.. KvSource : implements
    Handler <|-- I18nHandler : extends（框架类型例外）
    LocaleExtractor ..> Input : 泛型约束 I extends Input
    I18nHandler ..> LocaleResolver : parseAcceptLanguage
    I18nHandler ..> LocaleContext : set / clear
    I18nKit ..> I18nHolder : 取引擎（两种 message 形态 + bundle / refresh 全转发）
    I18nHolder o-- I18nEngine
    FormatKit ..> FormatSupport : 薄封装
    FormatSupport ..> LocaleResolver : 复用 locale 解析
    I18nEngine *-- SourceRegistry
    I18nEngine *-- FallbackChain
    I18nEngine *-- BundleExporter
    I18nEngine *-- CacheLayer
    FallbackChain ..> MessageInterpolator : 命中后插值
    BundleExporter ..> LocaleMeta : localeName / dir
    I18nPlugin ..> I18nConfig : parse
    I18nPlugin ..> SourceRegistry : build
    I18nPlugin ..> I18nHolder : install / clear
    I18nPlugin ..> Prop : 构造参数（框架类型例外）
    SourceRegistry o-- MessageSource : 按序持有
```

> 类图事实要点：公共 **9 类型**（根 6 + web 2 + aifei 1）+ `internal` 规则类（**已不含 `Localizer`、`DefaultTextResolver`**）+ `defaultSource` 3 默认来源 + 3 框架类型（`Handler`/`Input`/`Prop`，均属框架类型例外）。**没有** Controller / Service / DTO / Mapper / SPI / 配置类进入公共面，也**没有**链式载体。

### 10.2 时序图 ①：服务层取文案（含回退 + 缓存 + 插值）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务 Service
    participant Kit as I18nKit
    participant Holder as I18nHolder
    participant Eng as I18nEngine
    participant LR as LocaleResolver
    participant LC as LocaleContext
    participant FC as FallbackChain
    participant Cache as CacheLayer
    participant S1 as 来源1（声明序）
    participant S2 as 来源2
    participant MI as MessageInterpolator

    Biz->>Kit: message("zh_CN", "hello {0}", null, "Bob")
    Kit->>Holder: engine()（未装配 → I18nException）
    Kit->>Eng: message("zh_CN", key, null, args)
    Note over Eng: 首行校验 key（null/空白 → IAE「key 不能为空」）；`|` 不切分
    Eng->>LR: resolve("zh_CN")
    LR->>LR: 非空 → LocaleNormalizer 规范化 → "zh-CN"（显式优先）
    LR-->>Eng: "zh-CN"
    Eng->>FC: getOrNull(key, "zh-CN", sources, defaultLocale, cache)
    FC->>Cache: get(key, "zh-CN", loader=逐来源查)
    Cache->>S1: get(key, "zh-CN")
    S1-->>Cache: null（无译文）
    Cache->>S2: get(key, "zh-CN")
    S2-->>Cache: "hello {0}"
    Cache-->>FC: "hello {0}"（命中，写缓存）
    FC-->>Eng: "hello {0}"（非 null = 命中）
    Eng->>MI: format("hello {0}", ["Bob"])（命中分支；defaultMessage 忽略）
    MI-->>Eng: "hello Bob"
    Eng-->>Kit: "hello Bob"
    Kit-->>Biz: "hello Bob"
    Note over Eng,MI: 未命中分支：defaultMessage 非 null → format(defaultMessage, args)；<br/>defaultMessage 为 null → 返回 key 原文（不插值）
```

### 10.3 时序图 ②：Web 入口绑定 → 下游 → finally 清理（异常路径）

```mermaid
sequenceDiagram
    autonumber
    participant F as Handler 链
    participant H as I18nHandler
    participant EX as LocaleExtractor
    participant LR as LocaleResolver
    participant LC as LocaleContext
    participant B as 下游 Handler
    participant Kit as I18nKit

    F->>H: handle(path, input, output)
    H->>EX: acceptLanguage(input)
    EX-->>H: "zh-CN,en;q=0.8"
    H->>LR: parseAcceptLanguage(raw)
    LR->>LR: 首段 zh-CN 规范化 + 白名单匹配 → "zh-CN"
    LR-->>H: "zh-CN"
    H->>LC: set("zh-CN")
    H->>B: next.handle(path, input, output)
    B->>Kit: message("login.title")（无显式 locale）
    Kit->>LR: resolve(null) → 读上下文
    LR->>LC: get() → "zh-CN"
    Kit-->>B: "登录"
    B--xH: 抛业务异常
    Note over H: 异常原样传播（不捕获不包装）
    H->>LC: clear()（finally，无条件）
    H-->>F: throw 原业务异常
    Note over LC: 同线程下个请求重新绑定，不继承
```

### 10.4 时序图 ③：来源故障回退 + 整包导出跳过

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务
    participant Kit as I18nKit
    participant FC as FallbackChain
    participant DB as DbSource
    participant PR as PropertiesSource
    participant Log as cn.aifei.log.Log
    participant BE as BundleExporter
    participant KV as KvSource

    rect rgb(245,245,245)
    Note over Biz,Log: 取文案：db 故障 → 继续回退
    Biz->>Kit: message("zh-CN", "login.title", null)
    Kit->>FC: getOrNull(...)
    FC->>DB: get(key, "zh-CN")
    DB--xFC: 抛 RuntimeException（DB 超时）
    FC->>Log: warn("来源 db 取文案失败 key=...")（含稳定名 + key）
    FC->>PR: get(key, "zh-CN")
    PR-->>FC: "登录"
    FC-->>Kit: "登录"（不抛）
    end

    rect rgb(240,250,240)
    Note over Biz,Log: 整包导出：kv 不可列举 → 跳过
    Biz->>Kit: bundle("zh-CN")
    Kit->>BE: export("zh-CN", sources)
    BE->>DB: list("zh-CN") → 全量（D-6 可列举）
    BE->>PR: list("zh-CN") → 全量
    BE->>KV: list("zh-CN") → null（D-6 不可列举）
    BE->>Log: warn("来源 kv 不支持整包列举，已跳过")
    BE->>BE: TreeMap 合并 + 排序 + 四字段组装
    BE-->>Kit: LanguageBundle
    end
```

### 10.5 时序图 ④：格式化三参正交（locale 贯通，零自建规则）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务
    participant FK as FormatKit
    participant FS as FormatSupport
    participant LR as LocaleResolver
    participant JDK as JDK NumberFormat/DateFormat/Currency

    Biz->>FK: formatCurrency(null, 1234.5, "JPY")（locale 首参、可省略）
    FK->>FS: currency(locale=null, amount, "JPY")
    FS->>FS: 校验 currencyCode 非 null；Currency.getInstance 校验币种
    FS->>LR: resolve(null) → 「未提供」→ 上下文或 defaultLocale
    LR-->>FS: "zh-CN"
    Note over FK,FS: 日期类另有：style=null → styleOrDefault → DateStyle.MEDIUM（与省略档位逐字一致）
    FS->>JDK: Currency.getInstance("JPY").getDefaultFractionDigits() → 0
    FS->>JDK: NumberFormat.getCurrencyInstance(zh-CN) + setCurrency(JPY) + setFractionDigits(0)
    JDK-->>FS: "JP¥1,234"（小数位由币种、符号/位置由 locale）
    FS-->>FK: 字符串
    FK-->>Biz: 字符串（不自建任何规则数据）
```

---

## 11. 架构门禁设计

双门禁：`ArchitectureBoundaryTest`（源码文本 + 反射）与 `ClassFileVersionTest`（字节码版本）。

### 11.1 `ArchitectureBoundaryTest`

- **位置 / 机制**：`src/test/java/cn/hg/aifei/i18n/ArchitectureBoundaryTest.java`；`Files.walk(Paths.get("src/main/java"))` 收集 `.java`，按**源码文本**断言（路径分隔符归一化为 `/`）；反射部分读 `target/classes` 的 `.class`（不存在则跳过，见 §11.2）。
- **执行位置**：**必须在 `aifei-i18n/` 根目录**（依赖相对路径 `src/main/java`），surefire 的 `workingDirectory=${project.basedir}` 保证。
- **关键常量**：

```java
private static final Path   SOURCE_ROOT      = Paths.get("src/main/java");
private static final Path   CLASSES_ROOT     = Paths.get("target/classes");
private static final String ROOT_PACKAGE     = "cn/hg/aifei/i18n/";
private static final String WEB_PACKAGE      = "cn/hg/aifei/i18n/web/";
private static final String AIFEI_PACKAGE    = "cn/hg/aifei/i18n/aifei/";
private static final String INTERNAL_PACKAGE = "cn/hg/aifei/i18n/internal/";
private static final String DEFAULT_SRC      = "cn/hg/aifei/i18n/defaultSource/";
private static final int    EXPECTED_PUBLIC_TYPES = 6;          // v1.1：根包 6（原 7）
private static final Set<String> EXPECTED_ROOT_TYPES = new LinkedHashSet<>(Arrays.asList(
        "I18nKit.java", "FormatKit.java", "MessageSource.java",
        "LanguageBundle.java", "DateStyle.java", "I18nException.java"));   // 无 Localizer.java
private static final Set<String> EXPECTED_WEB_TYPES = new LinkedHashSet<>(Arrays.asList(
        "I18nHandler.java", "LocaleExtractor.java"));
private static final Set<String> EXPECTED_AIFEI_TYPES = new LinkedHashSet<>(Arrays.asList(
        "I18nPlugin.java"));
private static final Set<String> EXPECTED_PUBLIC_FQNS = new LinkedHashSet<>(Arrays.asList(
        "cn.hg.aifei.i18n.I18nKit",
        "cn.hg.aifei.i18n.FormatKit",
        "cn.hg.aifei.i18n.MessageSource",
        "cn.hg.aifei.i18n.LanguageBundle",
        "cn.hg.aifei.i18n.DateStyle",
        "cn.hg.aifei.i18n.I18nException",
        "cn.hg.aifei.i18n.web.I18nHandler",
        "cn.hg.aifei.i18n.web.LocaleExtractor",
        "cn.hg.aifei.i18n.aifei.I18nPlugin"));           // 合计 9，且 Localizer 不在集合
```

> **计数口径（v1.1 定档，AC-8）**：根 **6** / `web` **2** / `aifei` **1** = **9**。门禁**不得**为兼容旧数量（7 / 10）而放宽；`Localizer.java` 与 `cn.hg.aifei.i18n.Localizer` 必须**不在**任何期望集合中（正反两向断言）。

- **stripComments 工具**：5 态状态机（CODE / LINE_COMMENT / BLOCK_COMMENT / STRING / CHAR）剥离注释后再做字面量扫描，避免注释中的关键字误报；断言**首参**为中文说明（对齐 trace/http 门禁风格）。

#### 断言清单（**14 例**；v1.1 新增 ⑭，其余 13 例规则不放宽）

| # | 测试方法 | 判定口径 | 覆盖 AC |
| --- | --- | --- | --- |
| ① | `noThirdPartyReference` | 每个 `.java` 的每条 `import`：FQN 必须以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.i18n.` / `cn.hg.aifei.cache.`（仅 `KvSource`）之一开头，否则失败 | AC-13-1 |
| ② | `frameworkScopeRules` | `cn.aifei.util.Prop` / `cn.aifei.plugin.Plugin` / `cn.aifei.aop.*` 只允许在 `AIFEI_PACKAGE`；`cn.aifei.core.*` 只允许在 `WEB_PACKAGE`；`cn.aifei.log.*` 只允许在 `INTERNAL_PACKAGE` 的 WARN 记录类、`DEFAULT_SRC` 的 WARN 记录类与 `AIFEI_PACKAGE`；其余 `cn.aifei.*` 一律失败 | AC-13-1 |
| ③ | `publicSurfaceExact` | 根包直接子文件数精确 = **6** 且集合 = `EXPECTED_ROOT_TYPES`；web 包 = 2 且集合 = `EXPECTED_WEB_TYPES`；aifei 包 = 1 且集合 = `EXPECTED_AIFEI_TYPES`（文件名精确相等，防同名替换/增删）；额外断言 `Localizer.java` **不在**根包集合 | AC-13-2 / AC-8 |
| ④ | `publicSurfaceByReflection` | 编译产物存在时，扫描 `target/classes` 顶层 `.class`（过滤 `$`），`Modifier.isPublic` 的类型 FQN 集合**精确等于**根 6 + web 2 + aifei 1 的 **9** 个 FQN（防源码扫描漏报）；额外断言 `cn.hg.aifei.i18n.Localizer` 的 `.class` **不存在** | AC-13-2 / AC-8 |
| ⑤ | `noSqlReference` | 全模块任何 `.java` 不得 `import java.sql.`（零 DB 依赖，db 来源走框架 `cn.aifei.db` 且仅在方法体） | REQ-P0-06 |
| ⑥ | `noJvmGlobalPropertyWrite` | 不得出现 `System.setProperty` / `System.getProperties().put` / `System.setOut` / `System.setErr`（禁 JVM 全局写） | §1.3 |
| ⑦ | `noServiceProvider` | 全模块不得出现 `ServiceLoader` / `META-INF/services` 字面量；`src/main/resources` 下不得存在 `META-INF/services/` 目录（无 SPI/Plugin 偷装） | D-5 |
| ⑧ | `java8Compatibility` | 不得出现 `List.of(` / `Map.of(` / `Set.of(` / `record ` 声明 / `var ` 局部声明 / text block `"""` / `sealed ` / `instanceof` 模式匹配 / `ZoneId.of` 之外的 Java 9+ API 若出现） | AC-13-3 |
| ⑨ | `localeRulesSingleDefinition` | `setLanguageTag(` 字面量只允许出现在 `internal/LocaleNormalizer.java`；`parseAcceptLanguage` 方法名只允许出现在 `internal/LocaleResolver.java` 与其调用点（取原始串处），禁止第二套规范化/请求头解析 | §6.3 |
| ⑩ | `dirOnlyInLocaleMeta` | `ComponentOrientation` 字面量只允许出现在 `internal/LocaleMeta.java`；不得出现任何「语言码→方向」的映射表（源码审查：无同时含 `rtl` 与语言码数组的常量集合） | AC-14-2 / Q9 |
| ⑪ | `noSelfBuiltRuleData` | 全模块不得出现日期/数字 pattern 字面量（如 `yyyy-MM-dd`、`#,##0`）、货币符号表（如 `"$"`、`"US$"` 常量数组）、百分比规则串、`new String[]{"USD"...}` 之类货币/方向硬编码集合；小数位只能来自 `getDefaultFractionDigits(` | AC-16-6 |
| ⑫ | `cacheDependencyOnlyInKvSource` | `cn.hg.aifei.cache.` 只允许出现在 `defaultSource/KvSource.java`；且 `KvSource` 的字段声明行与 `public` 方法签名行不得出现 `cn.hg.aifei.cache`（用 stripComments 后逐行正则断言），仅方法体可引用 | AC-11-1 / §6.1 |
| ⑬ | `testSourcesOfflineOnly` | 扫描 `src/test/java` 全部 `.java`：`http://` / `https://` 字面量 host 只能是 `127.0.0.1` / `localhost`（测试零联网） | §11 质量约束 |
| ⑭ | `noLegacyContractRemainder`（**v1.1 新增**） | 扫描 `src/main/java`（stripComments 后）不得出现旧契约残留：`java.text.MessageFormat` import、`formatEmpty`、`DefaultTextResolver`、`Localizer`、`.local(` 调用、`localeTag` 形参名；命中即失败并列出文件 + 片段 | AC-5 / AC-6 / AC-8 / B-1 / B-2 |

> **⑭ 的必要性**：PRD 的 AC-5 / AC-6 / AC-8 含「When 审查源码，Then `DefaultTextResolver` / `Localizer` / `formatEmpty` / `MessageFormat` 不存在」这类**源码审查型**判定。若只靠人眼审查，删除动作会被后续改动悄悄回填。⑭ 把该审查**机械化为门禁**（对旧契约**更严**，属加固而非放宽），是「不留兼容层」的长期守门人。

- **实现要点**：私有工具 `javaFiles(Path)` / `imports(String)`（stripComments 后）/ `normalize(Path)` / `isDirectPackageFile(String, String)` / `stripComments(String)`；异常消息须列出**违规文件 + 违规内容**。
- 门禁**不得为兼容错误用法而放宽或绕过**；例外面（② 的框架类型、⑫ 的 cache 方法体）已按文件级白名单编码，新增例外必须先改本文公共 API 契约再改门禁。

### 11.2 `ClassFileVersionTest`（照搬 `aifei-cache` 形态）

- **位置**：`src/test/java/cn/hg/aifei/i18n/ClassFileVersionTest.java`。
- **机制**：`Files.walk(Paths.get("target/classes"))` 收集 `.class`；`DataInputStream` 读 magic `0xCAFEBABE`，跳过 minor，读 major，`assertEquals(52)`（`target/classes` 不存在则跳过，避免纯 IDE 环境误报）。
- 源码 `pom.xml` 的 `maven.compiler.source/target=1.8` 保证语法与字节码双约束。

### 11.3 验证命令

```bash
cd aifei-i18n
mvn clean verify                                # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest,ClassFileVersionTest   # 仅跑双门禁
mvn dependency:tree                             # 断言：aifei(provided) + aifei-cache(optional) + junit(test)
```

---

## 12. 依赖与构建

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | **`provided`** | 框架内核：`cn.aifei.plugin.Plugin` / `cn.aifei.util.Prop` / `cn.aifei.aop.AopKit`（仅 `aifei` 包）+ `cn.aifei.core.Handler`/`Input`/`Output`（`web` 包）+ `cn.aifei.log.Log`（`internal` WARN 点）+ `cn.aifei.db.Db`/`Row`（`db` 来源）。不向下游传递，消费方自带（README 声明） |
| `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | **`optional`** | `kv` 来源的缓存访问（仅 `KvSource` 方法体引用 `CacheKit`）。**不向下游传递**，消费方须显式引入；缺失时已声明 `kv` → 启动失败（AC-11-1） |
| `junit:junit:4.13.2` | `test` | 单元测试 + 双门禁（`assertThrows` 断言异常） |

- **零第三方 compile 强制**：无 slf4j/logback/log4j/okhttp/jackson 等；日志只面向 `cn.aifei.log.Log`。
- **pom 骨架**（对齐 `aifei-http/pom.xml`）：`io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT:jar`；properties 含 `maven.compiler.source/target=1.8`、`project.build.sourceEncoding=UTF-8`、`aifei.version=1.1.2`、`aifei-cache.version=1.1.0`、`junit.version=4.13.2`；`maven-compiler-plugin 3.15.0`（source/target 1.8、UTF-8）+ `maven-surefire-plugin 3.2.5`（带 `<workingDirectory>${project.basedir}</workingDirectory>`，门禁靠相对路径 `src/main/java` 扫描）。
- **验证命令**：`cd aifei-i18n && mvn clean verify`（0 failure / 0 error）。

---

## 15. AC ↔ 实现点映射表（16 条 P0 / 75 条 AC 全覆盖）

> 以 `docs/prd.md` §6.1 为准；每条 AC 映射到实现点与验证通道。测试角色据此展开为「AC ↔ 用例类#方法 ↔ 结果」三列（G4 门禁）。

| AC | 判定条件摘要 | 实现点（类 / 方法） | 验证通道 |
| --- | --- | --- | --- |
| AC-01-1 | `key+locale` 命中返回译文 | `I18nKit#message` → `FallbackChain#get` → `CacheLayer` → `MessageSource#get` | `I18nKitTest` |
| AC-01-2 | `{0}` 占位 + 缺参原样保留 | `MessageInterpolator#format`（E-6） | `I18nKitTest` |
| AC-01-3 | 并发多 locale 不串语言 | `LocaleContext`（ThreadLocal） + `LocaleResolver`（显式入参优先） | `I18nKitTest`（并发）/ `LocaleResolverTest` |
| AC-02-1 | 未命中返回 key、不抛 | `FallbackChain#get`（末段返回 key） | `I18nKitTest` |
| AC-02-2 | 未命中 DEBUG（含 key+locale） | `FallbackChain#get`（DEBUG 记录） | `I18nKitTest`（日志录制） |
| AC-02-3 | 空串视为命中 | `MessageSource#get` 契约（null=未命中）+ `FallbackChain`（只对 null 回退） | `I18nKitTest` + `FakeMessageSource` |
| AC-03-1 | 默认 locale 逐来源命中 | `FallbackChain#get`（第二轮 defaultLocale） | `I18nKitTest` |
| AC-03-2 | 先命中先返回（db 序1 优先） | `FallbackChain`（按 `SourceRegistry.orderedSources()`）+ `SourceRegistry#build` | `I18nKitTest` |
| AC-03-3 | 无 strict 开关 | `I18nConfig`（仅 4 键）+ `SourceRegistry`（无语义开关） | `门禁①/配置统计` + `I18nPluginTest` |
| AC-04-1 | 自定义来源零改模块接入 | `MessageSource` + `I18nPlugin#addSource` + `SourceRegistry#build` | `I18nPluginTest` + `FakeMessageSource` |
| AC-04-2 | 不可列举来源单条正常、导出降级 | `MessageSource#list` 默认 null + `BundleExporter`（跳过 WARN） | `BundleExportTest` |
| AC-04-3 | 契约与来源形态无关 | `MessageSource` 契约 + `FakeMessageSource`（计算型）与 `PropertiesSource`（存储型）同测 | `I18nKitTest` |
| AC-04-4 | 重名启动失败含稳定名 | `SourceRegistry#build`（重名判定） | `I18nPluginTest` |
| AC-05-1 | 声明顺序决定叠加优先级 | `SourceRegistry#build`（按顺序）+ `FallbackChain` | `I18nKitTest` |
| AC-05-2 | 前来源未命中继续后来源 | `FallbackChain#get`（两轮逐来源） | `I18nKitTest` |
| AC-06-1 | properties 零依赖全量载入 | `PropertiesSource`（启动全量载入） | `I18nKitTest` |
| AC-06-2 | db 只读、不执行 DDL | `DbSource`（参数化只读 + DDL 不在模块） | `I18nKitTest` + `门禁⑤` + 源码审查 |
| AC-06-3 | kv 命中（classpath 含 cache） | `KvSource`（`CacheKit` 方法体访问） | `I18nKitTest`（kv 集成默认关闭）/ `FakeMessageSource` |
| AC-06-4 | 默认来源无特权、按声明顺序 | `SourceRegistry#build` + `FallbackChain` | `I18nKitTest` |
| AC-07-1 | TTL 内缓存命中（来源只调一次） | `CacheLayer#get` | `I18nKitTest`（计数器） |
| AC-07-2 | TTL 到期回源 | `CacheLayer#get`（TTL 判定） | `I18nKitTest` |
| AC-07-3 | `refresh()` 全清 | `I18nKit#refresh` → `CacheLayer#clearAll` + `MessageSource#refresh` | `I18nKitTest` |
| AC-07-4 | properties 改值须重启（README 声明） | `PropertiesSource`（启动快照）+ README | `I18nKitTest` + README 审查 |
| AC-08-1 | 显式优先于上下文 | `LocaleResolver#resolve`（显式优先） | `LocaleResolverTest` |
| AC-08-2 | 上下文生效 | `LocaleResolver#resolve` + `LocaleContext#get` | `LocaleResolverTest` |
| AC-08-3 | 请求头首个受支持语种 | `Web.I18nHandler` + `LocaleResolver#parseAcceptLanguage` | `I18nHandlerTest` |
| AC-08-4 | 全缺失落 defaultLocale | `LocaleResolver#resolve` + `I18nConfig#defaultLocale` | `LocaleResolverTest` |
| AC-08-5 | 同线程两请求不串语言 | `I18nHandler#handle`（finally clear）+ `LocaleContext` | `I18nHandlerTest` |
| AC-08-6 | 异常路径仍清理 | `I18nHandler#handle`（finally） | `I18nHandlerTest` |
| AC-08-7 | 显式 locale **非空**非法 → IAE（v1.1：拒绝面收窄，`null` / 空白改由 AC-4 承接、不抛） | `LocaleNormalizer#normalize`（严格校验） + `LocaleResolver#resolve`（空白缺口，§6.3） | `LocaleResolverTest`（assertThrows）/ `I18nKitTest` |
| AC-08-8 | 请求头非法片段静默忽略 | `LocaleResolver#parseAcceptLanguage`（`tryNormalize`） | `LocaleResolverTest` |
| AC-08-9 | `zh_CN` 规范化后命中 | `LocaleNormalizer#normalize` + `FallbackChain` | `LocaleResolverTest` + `I18nKitTest` |
| AC-09-1 | 两个可列举来源 key 合并 | `BundleExporter#export` + `DbSource.list`/`PropertiesSource.list` | `BundleExportTest` |
| AC-09-2 | 整包取叠加顺序最靠前值 | `BundleExporter#export`（按 `orderedSources`，先命中先返回） | `BundleExportTest` |
| AC-09-3 | key 顺序稳定（连续两次一致） | `BundleExporter`（`TreeMap` 自然序，D-2） | `BundleExportTest` |
| AC-09-4 | 导出显式 locale 不受上下文影响 | `I18nKit#bundle`（不走 `resolve`） | `BundleExportTest` |
| AC-09-5 | value 恒为字符串 | `LanguageBundle#messages`（`Map<String,String>`）+ `BundleExporter` | `BundleExportTest` |
| AC-09-6 | 不可列举来源跳过 + WARN | `BundleExporter#export`（`list()==null` → WARN） | `BundleExportTest` |
| AC-10-1 | 单点与整包取值一致（可列举 K） | `FallbackChain` 与 `BundleExporter` 共用 `orderedSources` + 同一 `get` 语义 | `BundleExportTest`（逐 key 比对） |
| AC-10-2 | 缓存存在时仍一致 | `CacheLayer`（两路径共用） | `BundleExportTest` |
| AC-10-3 | `refresh()` 后仍一致 | `I18nKit#refresh` + 两规则类 | `BundleExportTest` |
| AC-10-4 | 仅不可列举来源的 key 不在整包（合法例外） | `BundleExporter`（跳过） + D-6 | `BundleExportTest` |
| AC-11-1 | 声明 kv 无 cache → 启动失败含 kv | `SourceRegistry#build`（`Class.forName` 探测）+ `I18nException` | `I18nPluginTest` |
| AC-11-2 | 未注册来源名 → 启动失败含名 | `SourceRegistry#build` | `I18nPluginTest` |
| AC-11-3 | 未声明来源缺失不连带失败 | `SourceRegistry#build`（只处理已声明名） | `I18nPluginTest` |
| AC-11-4 | 错误消息可定位稳定名 | §8.3 消息表 + `SourceRegistry` | `I18nPluginTest` |
| AC-12-1 | 配置键恰 4 个 | `I18nConfig`（4 常量，无第五键）+ README | `门禁①`/配置统计 + `I18nPluginTest` |
| AC-12-2 | 无启用开关、不装配无副作用 | `I18nPlugin`（无 enable 键）+ `I18nHolder`（未装配即失败） | `I18nPluginTest` |
| AC-12-3 | ttlMillis 默认 60000、配置优先 | `I18nConfig#cacheTtlMillis` | `I18nPluginTest`（配置解析） |
| AC-12-4 | 缺 defaultLocale → 启动失败 | `I18nConfig#parse` | `I18nPluginTest` |
| AC-12-5 | 未配 sources → 仅 properties | `I18nConfig#sources` + `SourceRegistry#build` | `I18nPluginTest` |
| AC-12-6 | locales 可选白名单语义 | `I18nConfig#locales` + `LocaleResolver#parseAcceptLanguage` | `LocaleResolverTest` |
| AC-12-7 | TTL≤0 每次回源 | `CacheLayer#get`（TTL≤0 直通） | `I18nKitTest` |
| AC-13-1 | 公共面零第三方/框架类型 | 门禁 ①② + `pom.xml` | `ArchitectureBoundaryTest` ①② + `dependency:tree` |
| AC-13-2 | 根包公共类型精确匹配 | 门禁 ③④（文件名集合 + 反射） | `ArchitectureBoundaryTest` ③④ |
| AC-13-3 | class major=52、Java 8 语法 | `pom.xml` + 门禁 ⑧ + `ClassFileVersionTest` | 门禁 ⑧ + `ClassFileVersionTest` |
| AC-14-1 | localeName = JDK、禁译名表 | `LocaleMeta#localeName` + 门禁 ⑪ | `BundleExportTest` + 门禁 ⑪ |
| AC-14-2 | dir = rtl/ltr、禁方向表 | `LocaleMeta#dir` + 门禁 ⑩ | `BundleExportTest` + 门禁 ⑩ |
| AC-14-3 | 显式非法 locale 导出 → IAE；请求头非法忽略 | `LocaleNormalizer#normalize` / `tryNormalize` | `BundleExportTest` + `LocaleResolverTest` |
| AC-14-4 | `zh_CN` 导出 locale 规范化、结果一致 | `LocaleNormalizer#normalize` + `BundleExporter` | `BundleExportTest` |
| AC-14-5 | dir 能力不可用 → ltr + WARN、导出成功 | `LocaleMeta#dir`（降级）+ `BundleExporter` | `BundleExportTest`（隔离能力替身） |
| AC-15-1 | db 故障回退 properties + WARN 含稳定名 | `FallbackChain`（故障处置） | `I18nKitTest` + `FakeMessageSource` |
| AC-15-2 | 全故障返回 key、不抛 | `FallbackChain` | `I18nKitTest` |
| AC-15-3 | 故障触发默认 locale 回退段 | `FallbackChain`（第二轮） | `I18nKitTest` |
| AC-15-4 | 故障 WARN（含稳定名 + key） | `FallbackChain`（WARN 记录） | `I18nKitTest`（日志录制） |
| AC-15-5 | 导出期间可列举来源故障 → 跳过 + WARN | `BundleExporter#export` | `BundleExportTest` |
| AC-16-1 | 数值分隔符随 locale | `FormatSupport#number` | `FormatKitTest` |
| AC-16-2 | 币种正交、小数位随币种、跨 provider 稳定断言 | `FormatSupport#currency`（E-5） | `FormatKitTest`（§9.8 口径） |
| AC-16-3 | 日期字段序随 locale、时区正交 | `FormatSupport#date/#dateTime`（E-8） | `FormatKitTest`（§9.8 口径） |
| AC-16-4 | 格式化复用同一 locale 解析 | `FormatSupport` → `LocaleResolver#resolve` | `FormatKitTest` + 门禁 ⑨ |
| AC-16-5 | 非法币种/时区 IAE、locale 缺省落默认 | `FormatSupport`（币种透传 `Currency.getInstance` / 时区 `ZoneId.of`，D-8） | `FormatKitTest` |
| AC-16-6 | 零自建规则数据表 | 门禁 ⑪ + `FormatSupport` 只用 JDK | `ArchitectureBoundaryTest` ⑪ |
| AC-16-7 | 百分比随 locale、零规则 | `FormatSupport#percent`（JDK `getPercentInstance`） | `FormatKitTest` |
| AC-16-8 | 默认档位 MEDIUM（逐字一致、不占配置键） | `FormatSupport#DEFAULT_STYLE` + `FormatKit` 省略重载 | `FormatKitTest` + 配置键统计 |
| AC-16-9 | null 值 / null 币种 / null 时区 → IAE；**`style = null` → 默认 MEDIUM、不抛**（v1.1 修订） | `FormatSupport`（参数校验）/ `FormatSupport#styleOrDefault` | `FormatKitTest` |

> 映射覆盖：16 条 P0 / 75 条 AC 全部有一一实现点与验证通道；无遗漏。

### 15.1 v1.1 增量 AC ↔ 实现点映射（AC-1~AC-10）

> 需求来源 `docs/prd.md` §12.4.2。编号纪律：新增 AC 一律 `AC-<n>`，**不重排、不复用**既有 `AC-xx-n` / `AC-INC-nn`。

| AC | 判定条件摘要 | 实现点（类 / 方法） | 验证通道 |
| --- | --- | --- | --- |
| AC-1 | 命中时忽略 `defaultMessage`、`args` 正常插值 | `I18nEngine#message`（命中分支） + `MessageInterpolator#format` | `DefaultMessageTest` / `DefaultMessageAcceptanceTest` |
| AC-2 | 未命中 + `defaultMessage` → 默认文案按 `args` 插值（无空槽、无清空语义） | `I18nEngine#message`（未命中分支①） + `MessageInterpolator#format` | `DefaultMessageTest` / `DefaultMessageAcceptanceTest` |
| AC-3 | 未命中 + 无默认文案 → `key` 原文、**不插值**、DEBUG | `I18nEngine#message`（未命中分支②） + `FallbackChain#getOrNull`（DEBUG） | `I18nKitTest` / `QaLogLevelTest` |
| AC-4 | `locale` 可选：`null`/空白 → 四级优先级；非空非法 → IAE；`bundle` 例外 | `LocaleResolver#resolve`（空白缺口，§6.3） + `LocaleNormalizer#normalize` + `BundleExporter#export` | `I18nKitTest` / `LocaleResolverTest` / `BundleExportTest` |
| AC-5 | `\|` 为普通字符、不切分；`DefaultTextResolver` 不存在 | `I18nEngine#message`（无切分） + 门禁 ⑭ | `DefaultMessageAcceptanceTest` + `ArchitectureBoundaryTest` ⑭ |
| AC-6 | 纯 `{n}`：缺参保留、单引号原样、格式类型原样、不委派 `MessageFormat` | `MessageInterpolator#format`（单趟扫描） + 门禁 ⑭ | `DefaultMessageAcceptanceTest` / `I18nKitTest` |
| AC-7 | `message(key)` 严格等价 `message(null, key, null)` | `I18nKit#message(String)`（唯一转发） | `I18nKitTest` + 反射签名断言（`FormatKitTest` 同风格放在 `DefaultMessageAcceptanceTest`） |
| AC-8 | 公共面精确 9（根 6 / web 2 / aifei 1）、`Localizer` 不存在 | §5.10 计数 + 门禁 ③④⑭ | `ArchitectureBoundaryTest` ③④⑭ |
| AC-9 | `FormatKit` 全 locale 首参、恰 7 方法、`style=null`→MEDIUM、`locale=null` 走优先级 | `FormatKit`（7 方法） + `FormatSupport`（`styleOrDefault` / locale 首参） | `FormatKitTest`（含反射 7 签名断言） |
| AC-10 | `#i18n` 支持 `locale=` / `default=`、位置参数不破坏 | `I18nDirective` + `DirectiveSupport`（两个具名抽取 + 分发全量定式） | `DirectiveTest` / `DirectiveDefaultMessageTest` |

> 覆盖：AC-1~AC-10 全部有一一实现点与验证通道；对既有条款的影响见 `docs/prd.md` §12.7（本设计已同步，§17.4 列出逐条落点）。

---

## 16. Enjoy 模板指令

>
> **版本纪律**：`aifei-i18n` 仍为 `1.0.0`，**不递增**；新建示例工程 `aifei-i18n-demo` 同为 `1.0.0`（示例工程，不发布）。
>

### 16.1 实现方案总览

#### 16.1.1 模块划分与数据流

```
aifei-i18n（库模块 SDK，既有）
└─ enjoy/directive/（非承诺实现，public 供注册，不计入公共面 9 类型）
   ├─ I18nDirective   → #i18n(...)  取文案（薄封装分发）
   ├─ LangDirective   → #lang() / #lang('xxx')  页面语言读写
   ├─ DirDirective    → #dir() / #dir('xxx')   页面方向读写
   ├─ DirectivePageState → 页面级 lang / dirOverride 的 ThreadLocal 唯一持有点 + clear()
   ├─ DirectiveSupport   → effectivePageLang() / 参数切分 / 校验（共享工具，非规则定义点）
   └─ DirectiveRegistrar → register(Engine)：一处 addDirective 三条指令

aifei-i18n-demo（新建示例工程，不发布，端口 18170）
└─ 真实 Enjoy 渲染：Service @Path → view 模板（内嵌三条指令）→ engine.getTemplate().render()
   → I18nKit.bundle(locale) 下发语言包 JSON（前端控件文案）→ FormatKit 货币展示
```

**数据流（一句话）**：模板指令只做「抽 `locale=` / `default=` 两个具名参数 + 切位置 + 选语言层 + 调 `I18nKit.message(locale, key, defaultMessage, args)` **全量定式**」；选中 locale 后，规范化（`LocaleNormalizer`）、四级优先级（`LocaleResolver`）、回退链/插值（`FallbackChain`/`MessageInterpolator`）、dir 判定与降级（`LocaleMeta`）**全部复用本文 §1~§15 的唯一定义点**，指令层零复制。

#### 16.1.2 技术选型

| 项 | 口径 | 依据 |
| --- | --- | --- |
| 模板引擎 | 复用 `aifei:1.1.2` 已内含的 `cn.aifei:aifei-enjoy`，**零新增依赖坐标、零库模块 pom 改动** | `aifei-enjoy` 随 `aifei(provided)` 提供，指令契约在 Enjoy 1.1.2 成立 |
| 指令基类 / 注册 | 基类 `cn.aifei.enjoy.Directive extends Stat`；注册 `Engine.addDirective(name, Class<? extends Directive>, keepLineBlank)` | Enjoy 1.1.2 `Directive` 契约 |
| 具名参数取值 | `Assign.getRight().eval(scope)`，**禁用** `Assign.eval(scope)`（后者写 scope，污染页面作用域） | 避免写 scope 污染页面作用域 |
| 语言层落点 | 新增 `DirectivePageState` 持有页面级 lang/dir；`effectivePageLang()` 为优先级链唯一落点 | 本文 §5.5/§6.3 四级优先级不含「页面级」，故在指令层组合，不修改 `LocaleResolver` |
| dir 数据源 | 仅 `LocaleMeta.dir(Locale)`（JDK `ComponentOrientation`），`#dir('xxx')` 显式覆盖只写页面级 state | 本文 §5.2 / §6.3 dir 判定 |
| Demo 端口 | **18170** | 仓库既有 demo 占用 18080–18160，18170 空闲 |

**门禁例外**：`ArchitectureBoundaryTest#frameworkScopeRules` 为白名单制，指令类 `import cn.aifei.enjoy.*` 需例外。仅允许 `cn.aifei.enjoy.*` 出现在 `enjoy/directive/`，其余包不变、门禁不放宽。详见 §16.8.1。

### 16.2 增量目标与不变约束清单

#### 16.2.1 增量目标（对齐 `docs/prd.md` §11.1 成功标准）

1. 三条指令在真实 Enjoy 引擎跑通，`locale` 位置无关提取规则单一、可测试；
2. 指令层只做「抽 `locale=` / `default=` + 切位置 + 分发到 `I18nKit.message(locale, key, defaultMessage, args)` 全量定式」，零新增回退/规范化/插值逻辑；
3. 公共面精确 **9** 类型（v1.1，根 6 / web 2 / aifei 1）与「公共签名零第三方/框架类型」约束不变。

#### 16.2.2 继续有效的既有条款（明确不变更）

| 来源 | 继续有效的条款 |
| --- | --- |
| 本文 §1~§15 | §5 公共 API 逐字签名（**9 类型**）、§6.3 全部唯一定义点、§7 四个配置键、§8.3 异常逐字表、§11 双门禁（**14 例**）、§12 依赖、§15 AC 映射 |
| AGENTS.md | 公共面 **9 类型**（v1.1 同步后）；零新增依赖坐标；零 pom 改动；Java 8 语法/API；简体中文注释；dir 只走 JDK；非零第三方生态依赖 |

#### 16.2.3 本增量唯一新增文件边界

- **库模块**：`enjoy/directive/` 的 6 个非承诺类**已存在**，v1.1 只**增量修改** `I18nDirective` / `DirectiveSupport`（§17.3 #13/#14）。**注意：本章（§16）原有的「不改任何既有公共类型签名」前提已被 v1.1 覆盖**——`I18nKit` / `FormatKit` 收敛、`Localizer` 删除属破坏性变更（§17.5）。**不变项**：配置键仍恰 4 个、`pom.xml` 不改（零新增依赖坐标）、Enjoy 类型不出现在任何公共签名。
- **示例工程**：新建 `aifei-i18n-demo/`，独立 pom，不发布。

### 16.3 指令类清单

#### 16.3.1 三类指令总表

| 指令 | 类名 | 基类 | 所在包 | 可见性 | 注册入口 |
| --- | --- | --- | --- | --- | --- |
| `#i18n(...)` | `I18nDirective` | `cn.aifei.enjoy.Directive`（`extends Stat`） | `cn.hg.aifei.i18n.enjoy.directive` | `public`（供注册，非承诺 API） | `Engine.addDirective("i18n", I18nDirective.class, true)` |
| `#lang()` / `#lang('xxx')` | `LangDirective` | 同上 | 同上 | 同上 | `Engine.addDirective("lang", LangDirective.class, true)` |
| `#dir()` / `#dir('xxx')` | `DirDirective` | 同上 | 同上 | 同上 | `Engine.addDirective("dir", DirDirective.class, true)` |

- **公共面安全**：三者位于 `enjoy/directive/` 子包，本文 §11 门禁③按「根/web/aifei 直接子级文件集合」断言、门禁④按 `tail.startsWith("web.")/("aifei.")` 过滤——`enjoy.directive.*` 均不计入，公共面仍精确 **9** 类型。
- **注册集中化**：`DirectiveRegistrar.register(Engine)` 一处完成三条 `addDirective`，demo 的 `IoHandler` 构造引擎后调用一次；`keepLineBlank=true` 保持页面排版（指令独占行时保留换行，避免文案粘连）。
- **Enjoy 类型不外泄**：Enjoy 类型（`Directive`/`Stat`/`Expr`/`Assign`/`Scope`/`Writer`/`Engine`）只出现在 `enjoy/directive/*` 与 demo 工程，根/web/aifei 三包公共签名零 Enjoy 类型。

#### 16.3.2 具名参数判定与取值伪码

```text
// ① DirectiveSupport：通用具名参数扫描（v1.1，一个方法服务两个名字）
static final String LOCALE_PARAM  = "locale"   // 具名语言参数（v1.1 由 "lang" 更名，见 B-8）
static final String DEFAULT_PARAM = "default"

Assign findNamedAssign(ExprList list, String name):
    Assign found = null
    for e in list:
        if e instanceof cn.aifei.enjoy.expr.Assign && ((Assign) e).getId().equals(name):
            if found != null: throw IAE("i18n 指令具名参数 " + name + " 重复")   // 重复 → IAE（逐字，§16.8.3）
            found = (Assign) e                                                     // 只记录节点，不 eval
    return found

Expr[] positionalOf(ExprList list, Assign... excludes):       // 保序剔除**已识别**的具名节点
    按原书写顺序返回其余表达式；未知具名 foo=1 与字符串常量 "locale='x'" 都留在位置参数里

// ② I18nDirective.setExprList：解析期，只做结构化，不求值
localeAssign  = DirectiveSupport.findNamedAssign(list, DirectiveSupport.LOCALE_PARAM)
defaultAssign = DirectiveSupport.findNamedAssign(list, DirectiveSupport.DEFAULT_PARAM)
positionalExprs = DirectiveSupport.positionalOf(list, localeAssign, defaultAssign)
// 字符串常量 "locale='x'" / "default='x'" 是 Str 表达式而非 Assign → 天然不误判（AC-INC-10）

// ③ I18nDirective.exec：渲染期，按序 eval
String localeVal = null
if localeAssign != null:
    Object v = localeAssign.getRight().eval(scope)        // ★ getRight().eval，禁用 Assign.eval(scope)
    localeVal = DirectiveSupport.normalizeLangOptional(v) // null/空白 → null（未提供，A-4）；非空非法 → IAE（§8.3）
String defaultVal = null
if defaultAssign != null:
    Object v = defaultAssign.getRight().eval(scope)       // ★ getRight().eval
    defaultVal = (v == null) ? null : String.valueOf(v)   // A-5：非字符串按 String.valueOf；null 等价未提供
// localeVal == null 表示无局部 locale → 走 effectivePageLang()
```

**要点**：
- `Assign.eval(scope)` 会把值写入 scope（wisdom/local/global）污染页面作用域；取具名参数值**必须** `getRight().eval(scope)`（`docs/prd.md` §11.7 派生结论）。`getId()` 判定具名名严格等于 `"locale"` / `"default"`（常量 `LOCALE_PARAM` / `DEFAULT_PARAM`）。
- **只有两个具名参数**是 `#i18n` 的保留名；其余 `Assign`（如 `foo=1`）按 Q-2 默认**视为位置参数**（沿用既有实现行为，会随位置参数统一 `eval(scope)` 求值，存在写入 scope 的副作用——已知局限，本期不修）。
- `locale` 与 `default` 各自**唯一**、彼此独立：一个重复不影响另一个的判定；重复消息按名区分（§16.8.3）。

### 16.4 参数解析与分发伪码

#### 16.4.1 `#i18n` 完整解析与单一分发（v1.1：全量定式）

```text
exec(Scope scope, Writer writer):
    // ① 局部 locale（具名参数 locale=，位置无关；空白 = 未提供）
    String localeVal = null
    if localeAssign != null:
        localeVal = DirectiveSupport.normalizeLangOptional(localeAssign.getRight().eval(scope))

    // ② 默认文案（具名参数，位置无关；null = 未提供）
    String defaultVal = null
    if defaultAssign != null:
        Object dv = defaultAssign.getRight().eval(scope)
        defaultVal = (dv == null) ? null : String.valueOf(dv)

    // ③ 剩余参数按原顺序求值：第 1 个 = key，第 2 个起 = args（第 2 位置永不是默认文案）
    if positionalExprs.isEmpty(): throw IAE("key 不能为空")               // 缺 key → IAE（本文 §8.3 逐字）
    Object[] pos = new Object[positionalExprs.size()]
    for i in 0..n-1: pos[i] = positionalExprs[i].eval(scope)
    String key = String.valueOf(pos[0])
    Object[] args = (n > 1) ? Arrays.copyOfRange(pos, 1, n) : new Object[0]

    // ④ 选语言层：局部 locale= > 页面级 #lang > 当前生效 locale（唯一落点）
    String effLang = (localeVal != null) ? localeVal : DirectiveSupport.effectivePageLang()

    // ⑤ 单一分发：全量定式（args 为空与有参同一条路径，不再分两式）
    String out = I18nKit.message(effLang, key, defaultVal, args)
    writer.write(out)
```

**§16.4.1 分发表（v1.1 收敛为单一入口）**：

| 解析结果 | `effLang` | `defaultMessage` | `args` | 调用 |
| --- | --- | --- | --- | --- |
| 有 `locale=` / 无 `locale=` | `normalizeLangOptional(locale)` / `effectivePageLang()` | 无 `default=` → `null` | 位置参数第 2 起（可为空） | `I18nKit.message(effLang, key, defaultVal, args)` |
| 有 `default=` | 同上 | `String.valueOf(右值)`；`null` → `null`；`''` → `""`（合法空默认文案） | 同上 | 同上 |

- **不再有两式分支**：`args` 长度 0 与全量定式的「无参数」等价（`I18nKit.message` 全量定式已覆盖），故 **`#i18n('hello')` / `#i18n('hello','Bob')` / `#i18n('greet', default='你好 {0}', 'Bob')` 走同一条代码路径**，减少一处分发不一致风险。
- **位置参数语义不变（AC-10）**：第 2 位置恒为 `args[0]`，**不是**默认文案；`#i18n('hello','Bob')` 输出与 v1.1 之前逐字相同。默认文案只有 `default=` 一个入口。

> **为何必须显式传 `effLang`**：若走 `I18nKit.message(key)` 便捷形态，locale 会被当作「未提供」，只读请求级 `LocaleContext` + defaultLocale，**读不到页面级 `#lang('xxx')`**。为落实 `docs/prd.md` §11.3.4 优先级链与 AC-INC-13，指令层用 `effectivePageLang()` 选出语言层后**显式**作为首参传入。`effLang` 已规范化，`LocaleResolver.resolve` 再规范化幂等；无页面级覆盖时与「未提供」路径结果一致。回退链 / 插值 / 默认文案三分支仍由 `I18nKit` 内部完成，指令层零复制。

#### 16.4.2 `#lang` 伪码

```text
exec(Scope scope, Writer writer):
    if positionalExprs.isEmpty():                                          // #lang() 读
        writer.write(DirectiveSupport.effectivePageLang())                 // 页面级 lang 优先，否则当前生效 locale
        return
    if positionalExprs.size() != 1: throw IAE("#lang 参数过多")            // 边界
    String tag = DirectiveSupport.normalizeLang(positionalExprs[0].eval(scope))  // 非法 BCP47 → IAE（本文 §8.3）
    DirectivePageState.setPageLang(tag)                                    // 设页面级默认语言，不污染请求级 LocaleContext
    // 无输出（writer 不 write）
```

> **`#lang` 与 `#i18n` 的空白口径不同（v1.1 必须显式区分）**：`#i18n(..., locale='')` 的空白 `locale=` → **未提供**（A-4 / S-7），走 `effectivePageLang()`；而 `#lang('')` / `#lang('xx')` **行为与 v1.1 之前完全一致**（AC-10 末条：本期不改）——即 `#lang('')` 仍经 `normalizeLang` 抛 IAE（`locale 非法: （不是合法 BCP 47）`）。因此 `DirectiveSupport` 保留**两个**方法：`normalizeLang(Object)`（严格，`#lang` / `#dir` 用）与 `normalizeLangOptional(Object)`（空白→`null`，`#i18n` 的 `locale=` 用）。二者都只做「转字符串 + 委派 `LocaleNormalizer`」，不复制校验规则。

#### 16.4.3 `#dir` 伪码

```text
exec(Scope scope, Writer writer):
    if positionalExprs.isEmpty():                                          // #dir() 读
        String override = DirectivePageState.pageDirOverride()
        if override != null: writer.write(override); return
        Locale loc = Locale.forLanguageTag(DirectiveSupport.effectivePageLang())
        writer.write(LocaleMeta.dir(loc))                                  // 复用唯一定义点：JDK 判定 + 不可用 ltr+WARN（AC-INC-08）
        return
    if positionalExprs.size() != 1: throw IAE("#dir 参数过多")
    String v = String.valueOf(positionalExprs[0].eval(scope))
    if !("ltr".equals(v) || "rtl".equals(v)):
        throw IAE("dir 非法: " + v + "（仅允许 ltr / rtl）")               // 仅接受两个方向字面量，非"语言→方向映射表"
    DirectivePageState.setPageDirOverride(v)                               // 只影响本次页面渲染元数据，不改 bundle 导出
    writer.write(v)
```

> `LocaleMeta.dir` 的降级分支（能力不可用 → `ltr` + WARN）由本文 D-4 保证，指令层直接复用；`Locale.forLanguageTag` 是 JDK 解析，仅用于把已规范化 tag 转 `Locale` 入参，不构成第二套规范化/方向规则。本文 §11 门禁⑩检查的「语言码→方向数组」模式不触发（指令类无 `{"ar",...}` 形式数组）。

#### 16.4.4 字符串字面量不误判（AC-INC-10）

`#i18n('hello', "locale='x'", 'Bob')` 中 `"locale='x'"` 在 Enjoy AST 中是字符串常量表达式（`Str` 类），不是 `cn.aifei.enjoy.expr.Assign` 节点 → §16.3.2 的 `instanceof Assign` 判定天然不命中 → 作为普通位置参数参与 `args`（`docs/prd.md` §11.7 结论③）。

### 16.5 页面级 / 局部语言分层实现方案

#### 16.5.1 状态存哪里：新增 `DirectivePageState`，不动 `LocaleContext`

| 状态 | 持有点 | 语义 | 生命周期 |
| --- | --- | --- | --- |
| 请求级上下文 locale | 既有 `internal.LocaleContext`（`ThreadLocal<String>`） | 由 `web.I18nHandler` 在 handler 链绑定/finally 清理；影响所有 `message(key)` 无显式 locale 调用 | 一个 HTTP 请求 |
| **页面级 lang** | 新增 `DirectivePageState.pageLangTL` | `#lang('xxx')` 设置；影响本次页面渲染内无局部 `locale=` 的 `#i18n` 与 `#lang()` 读值 | 一次模板渲染 |
| **页面级 dir 覆盖** | 新增 `DirectivePageState.pageDirTL` | `#dir('xxx')` 设置；仅页面渲染元数据 | 一次模板渲染 |

**为何不复用 `LocaleContext`**：`LocaleContext` 是「请求级生效 locale」的唯一定义点，由 `I18nHandler` 在 handler 链首绑定、`finally` 清理；`#lang('xxx')` 是**模板渲染期**的页面级默认值，二者作用域不同（demo 的 Service 渲染未必经过 `I18nHandler`）。写入 `LocaleContext` 会污染请求级语义并与 handler 清理耦合。故新增独立 ThreadLocal，**不动 `LocaleContext`、零回归**，同时保证"公共面/唯一定义点"约束不变（新增类在 `enjoy/directive/`，非承诺实现）。

#### 16.5.2 优先级链唯一落点：`DirectiveSupport.effectivePageLang()`

```text
// 语言取值唯一优先级链（docs/prd.md §11.3.4）的唯一实现落点
String effectivePageLang():
    String page = DirectivePageState.pageLang()
    if page != null: return page                      // ② 页面级 #lang('xxx')（高优先级存在即命中，不向下回退）
    return LocaleResolver.resolve(null)                // ③ #lang() = 当前生效 locale（请求头 > defaultLocale 四级优先级，唯一定义点）
```

- ① 局部 `#i18n(..., locale='xxx')` 在 §16.4.1 的 `localeVal` 分支命中，**不进入** `effectivePageLang()`；三者构成完整链 `① > ② > ③`。
- `LocaleResolver.resolve(null)` 是本文四级优先级（§5.5/§6.3）的唯一定义点，本方法只决定「选哪一层」，选中后**不改**回退链/规范化/插值。
- `#lang()` 读、`#i18n` 无 `locale=` 取文案、`#dir()` 无覆盖时判定 locale，三者**共用**本方法，保证 AC-INC-06/13 的"页面值不被局部覆盖污染、#lang() 读回一致"。

#### 16.5.3 `#lang('xxx')` 设置 / `#lang()` 读取 / 局部覆盖不污染

- 设置：`#lang('zh-CN')` → normalize → `DirectivePageState.setPageLang("zh-CN")`。
- 读取：`#lang()` → `effectivePageLang()` → 有页面级返回它，否则四级优先级（无页面级且无请求头时 = `i18n.defaultLocale`，满足 P-01）。
- 局部覆盖不污染：`#i18n('hello', locale='ar-SA')` 仅用 `localeVal` 调一次 `message`，**不写** `DirectivePageState`；其后 `#lang()` 仍返回页面级 zh-CN（AC-INC-06/13）。
- 高优先级不回退：局部有 `locale=` 时即使页面级/请求头存在也不参入（`docs/prd.md` §11.3.4；AC-INC-13 局部条 = ar-SA、无 `locale=` 条与 #lang() = zh-CN）。

#### 16.5.4 `finally` 清理策略（对齐 AC-INC-12 同线程不串）

- `DirectivePageState.clear()` 同时清空 `pageLangTL` 与 `pageDirTL`，幂等。
- **清理责任在渲染入口**（指令是散点调用，无统一结束点）：demo 的 `IoHandler` 在 `engine.getTemplate(view).render(data, out)` 前后：
  ```text
  DirectivePageState.clear()            // 渲染前先清，防上次残留
  try:
      DirectivePageState.setPageLang(reqLang)   // 或由模板顶部 #lang(lang) 设置
      engine.getTemplate(view).render(data, out)
  finally:
      DirectivePageState.clear()        // 无条件清理，异常路径同样生效（对齐 AC-08-6/I18nHandler finally 口径）
  ```
- 同线程连续两次不同语言渲染：第二次渲染前 `clear()` 保证不继承第一次的页面级 lang/dir（AC-INC-12）。
- `README.md` 显式声明：消费方若在模板用 `#lang`/`#dir`，须在渲染入口 try/finally 调 `DirectivePageState.clear()`（internal API，随模块提供）。

### 16.6 AC-INC-01~13 ↔ 实现映射表

| AC | 判定要点 | 实现点（类 / 方法） | 验证通道 |
| --- | --- | --- | --- |
| AC-INC-01 | 三式写法输出逐字相等 | `I18nDirective#setExprList`（通用具名扫描，位置无关抽 `locale` / `default`）+ `#exec`（`effLang` 分支 ⇒ 同一 `I18nKit.message(effLang, key, defaultVal, args)`） | `DirectiveTest#testLangPositionIndependence`、`DirectiveDefaultMessageTest` |
| AC-INC-02 | `locale=` 置首/中/尾均提取、剩余参数顺序不变 | `I18nDirective#setExprList`（`positionalExprs` 保序） | `DirectiveTest#testLangAnyPositionKeepsArgsOrder` |
| AC-INC-03 | `{n}` 插值 + 缺参原样保留 | `I18nKit.message` → `MessageInterpolator#format`（纯 `{n}` 唯一定义点，v1.1 口径由 AC-6 承接） | `DirectiveTest#testInterpolationAndMissingArg` |
| AC-INC-04 | 无 `locale=` 走当前页面/请求 locale | `DirectiveSupport#effectivePageLang` → `LocaleResolver.resolve(null)` | `DirectiveTest#testNoLangUsesEffectiveLocale` |
| AC-INC-05 | `#lang('zh-CN')` 后无 `locale=` 文案跟随 | `LangDirective#exec`（setPageLang）+ `DirectiveSupport#effectivePageLang` | `DirectiveTest#testPageLangGoverns` |
| AC-INC-06 | 局部 ar-SA + 页面 zh-CN：局部阿文、`#lang()` 仍 zh-CN | `I18nDirective`（localeVal 不写 state）+ `LangDirective#exec`（读 effectivePageLang）+ `DirectivePageState` | `DirectiveTest#testLocalOverrideNotPollutePage` |
| AC-INC-07 | `#dir('rtl')` → `#dir()`=rtl；非法值 IAE | `DirDirective#exec`（setPageDirOverride / ltr·rtl 校验） | `DirectiveTest#testDirReadWriteAndIllegal` |
| AC-INC-08 | dir 能力不可用 → ltr + WARN，不抛 | `LocaleMeta#dir`（本文 D-4 降级分支，指令层复用） | `DirectiveTest#testDirFallback`（隔离能力替身） |
| AC-INC-09 | `locale=` 重复 / 非法 / 缺 key → IAE，消息可定位 | `I18nDirective#setExprList`（重复/缺 key）+ `DirectiveSupport#normalizeLang`（非法，本文 §8.3） | `DirectiveTest#testIllegalIae` |
| AC-INC-10 | 字符串字面量 `"locale='x'"` 不误判 | `I18nDirective#setExprList`（`instanceof Assign` 天然不命中） | `DirectiveTest#testStringLiteralNotNamedArg` |
| AC-INC-11 | demo 真实 Enjoy 渲染 §16.5 场景，逐字相等，零联网 | demo `I18nDemoService` + `view/i18n/index.html` + `DirectiveRegistrar` | `DirectiveTest#testRealEngineEndToEnd`（真实 Engine + 内存模板，无 HTTP） + demo 手工核对 P-01~P-06 |
| AC-INC-12 | 同线程两次不同语言渲染不串 | `DirectivePageState.clear()` + demo `IoHandler` try/finally | `DirectiveTest#testSameThreadNoLeak`（连渲两次断言隔离） |
| AC-INC-13 | 局部 ar-SA / 无 `locale=` 与 #lang() 均 zh-CN（请求头 en-US），高优先级不回退 | `DirectiveSupport#effectivePageLang` + `I18nDirective`（localeVal 优先）+ `LangDirective` | `DirectiveTest#testPriorityChainNoFallback` |

> 覆盖：AC-INC-01~13 全部有一一实现点与验证通道，无遗漏；每条测试在 `aifei-i18n/src/test/java/cn/hg/aifei/i18n/enjoy/directive/DirectiveTest.java` 中实现，真实 Engine 渲染内存模板（零联网、零 HTTP 依赖），满足测试零联网纪律。

### 16.7 aifei-i18n-demo 工程方案

#### 16.7.1 目录结构（对齐仓库现有 demo 风格，参照 aifei-excel-demo）

```text
aifei-i18n-demo/                              io.github.gollyhu:aifei-i18n-demo:1.0.0-SNAPSHOT（jar，示例工程不发布）
├── pom.xml                                   aifei compile + aifei-i18n compile + undertow-core
├── README.md                                 启动方式、端点、P-01~P-06 核对、版本不发布声明
├── start-demo.bat                            -Dundertow.port=18170
├── stop-demo.bat                             netstat 查 18170 → taskkill
└── src/main/
    ├── resources/
    │   ├── app-config.txt                    i18n.defaultLocale=zh-CN / i18n.sources=properties / enjoyDevMode=true
    │   ├── i18n.properties                   默认语言语言包（i18n.defaultLocale=zh-CN，标准 key=value）
    │   ├── i18n_en_US.properties             语言包：en-US（全量）
    │   ├── i18n_ja_JP.properties             语言包：ja-JP（全量）
    │   └── i18n_ar_SA.properties             语言包：ar-SA（少量，其余走回退链）
    ├── java/cn/hg/aifei/i18n/demo/
    │   ├── DemoApp.java                      Aifei.start(new DemoAppConfig(), args)
    │   ├── DemoAppConfig.java                PropKit.use → I18nPlugin → setServer → addHandler(IoHandler)
    │   ├── arch/                             In/InParser/IoHandler/IoDispatcher/Out/OutCode/ContentType/TargetFactory（模板复用 excel-demo）
    │   │   └── IoHandler.java                ★ 构造引擎后 DirectiveRegistrar.register(engine)；render 前后 try/finally clear()
    │   ├── console/                          ConsoleLog / ConsoleLogFactory（零日志绑定，System.out）
    │   └── service/
    │       └── I18nDemoService.java          @Path("/i18n/demo")：page / bundle / rtl / money 端点
    └── webapp/
        ├── view/i18n/
        │   ├── index.html                    真实 Enjoy 模板，还原原型 P-01~P-06（含三条指令）
        │   └── rtl.html                      iframe 用：#lang('ar-SA') + #i18n(key) + #dir()
        └── assets/
            ├── css/i18n-demo.css             原型样式迁移（深色开发者工具风、RTL、响应式）
            └── js/i18n-demo.js                语言包 JSON 填充 data-i18n、下拉切换、toast、货币符号
```

#### 16.7.2 坐标、依赖与版本

| 依赖 | 范围 | 说明 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | compile | 示例工程自带内核（含 Enjoy + Undertow 内核 API） |
| `io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT` | compile | 被演示的库本体；启动前先 `cd ..\aifei-i18n && mvn -q -DskipTests clean install` |
| `io.undertow:undertow-core:2.2.39.Final` | compile | 对齐 excel-demo 版本；零日志绑定（自带 ConsoleLogFactory） |

- **零新增第三方**：不引 jackson/slf4j 等；JSON 由 `cn.aifei.json.Json` 拼装。
- **版本不变**：SDK 与 demo 均 `1.0.0`；demo 描述标明「示例工程，不发布」。
- **properties 保留方法参数名**：`maven-compiler-plugin` 配 `<parameters>true</parameters>`（对齐 excel-demo，反射注入取参名需要）。

#### 16.7.3 端口与脚本

- **端口 18170**（host `0.0.0.0`），避开全部现有 demo 端口。
- `start-demo.bat`：对齐 excel-demo 三步（compile + build-classpath → 读 cp.txt → `java -Dundertow.port=18170 -Dundertow.host=0.0.0.0 -Ddemo.config=app-config.txt -cp ".\target\classes;%CP%" cn.hg.aifei.i18n.demo.DemoApp`），头部注释先 install i18n 库。
- `stop-demo.bat`：`set "PORT=18170"` + netstat 查 LISTENING → `taskkill /f /pid`（对齐 excel-demo）。
- 验证地址：`http://localhost:18170/i18n/demo/page`。

#### 16.7.4 app-config 配置

```text
# demo 是应用工程：端口由 start-demo.bat -Dundertow.port=18170 传入
i18n.defaultLocale = zh-CN      # P-01：首屏默认中文
i18n.sources = properties       # 仅用本地语言包，零外部依赖
enjoyDevMode = true             # 模板热加载，改页面刷新即生效
```
- 不配 `i18n.locales`（不设白名单）、不配 `i18n.cache.ttlMillis`（默认 60000）——保持 4 配置键口径不变。
- `DemoAppConfig.config(Plugins)`：`plugins.add(new I18nPlugin(prop))`（本文 §5.9 装配用法）。

#### 16.7.5 真实 Enjoy 渲染还原原型 P-01~P-06

| 编号 | 原型观察点 | 真实 Enjoy 还原方案 |
| --- | --- | --- |
| P-01 | 首屏取 `i18n.defaultLocale=zh-CN`；未选择时中文 | `I18nDemoService#page` 读可选 `?lang` 参数，默认 null → 模板顶部 `#lang(lang)`：lang 为 null 时不设页面级，`#i18n` 走 `effectivePageLang()`→`LocaleResolver.resolve(null)`→defaultLocale=zh-CN；配置徽标展示 `i18n.defaultLocale = zh-CN` |
| P-02 | 醒目区同屏展示 `locale`/`localeName`/`dir`，随切换更新 | 模板三 metric：`locale`=`#lang()`；`localeName` 由 Service 用 `I18nKit.bundle(lang).localeName()` 放 model（公共 API，禁译名表由 LocaleMeta 保证）；`dir`=`#dir()`。`<html dir>` 由 Service 按 locale 的 bundle.dir 设置 |
| P-03 | 中/英/日下拉切换，整体文案（含 P-05）同步 | 下拉 `onchange → location.href='?lang=xxx'` 整页真实重渲染；Service 把 lang 传 model，模板顶部 `#lang(lang)` 设页面级，全部 `#i18n` 与 JSON 文案跟随 |
| P-04 | iframe 内中东文 RTL，口径「先 `#lang('ar-SA')` 再 `#i18n(key)`」 | iframe `src=/i18n/demo/rtl`；`rtl.html` 顶部 `#lang('ar-SA')`，正文 `#i18n('iframe.title')`/`#i18n('hello','بوب')` 等阿文 key，`<html dir="rtl" lang="ar-SA">`，`#dir()` 输出 rtl；保留「RTL 实现口径」徽标（原型已确认，非阻塞） |
| P-05 | 表单 8 项 + 表格 3 项文案随切换；货币英文显美元符；表格仅外观不查询 | **控件文案走语言包 JSON**：前端 `i18n-demo.js` 按 `#lang()` 的 locale 拉取 `/i18n/demo/bundle?locale=xx`（`I18nKit.bundle` 四字段 JSON，本文 §9.4 契约），填 `data-i18n`/`data-i18n-placeholder`；货币值输入框符号由 Service 用 `FormatKit.formatCurrency(locale, amount, currencyCode)`（v1.1：locale 首参）产出（en-US→USD、zh-CN→CNY、ja-JP→JPY 由 demo 演示逻辑选币种，符号由 JDK/FormatKit 决定，demo 不自建符号表）；查询/重置仅弹 toast、表格空提示 + 分页仅外观（与需求「表格不查询」一致） |
| P-06 | 三卡并列：局部 `locale=` > 页面级 #lang > 无参 #lang()；局部不污染 | ①局部卡 `#i18n('hello', locale='ar-SA', 'Bob')`（固定阿文）；②页面级卡 `#i18n('hello','Bob')`（随下拉）；③无参卡 `#lang()` 读值 + 对应 `#i18n('hello','Bob')`（无页面级覆盖时=defaultLocale，随切换）；代码示例块逐字展示三种写法 |

- **语言包 JSON 落点**：`src/main/resources/` 多文件（UTF-8，标准 `key=value`，对齐 `PropertiesSource#DEFAULT_RESOURCE` 命名规范）——`i18n.properties` 承载默认语言 zh-CN（`i18n.defaultLocale`）、`i18n_en_US.properties`、`i18n_ja_JP.properties`、`i18n_ar_SA.properties`（文件名 locale 的 `-` 换 `_`），覆盖原 `I18N.m` 全部 key；zh-CN/en-US/ja-JP 全量，ar-SA 仅 `hello`/`page.title`/`iframe.title`/`table.empty`/`form.search`（其余靠回退链补 en-US，正好演示 REQ-P0-03 回退）。
- **`default=` 演示（v1.1 新增）**：`priority` 区追加一条 `#i18n('demo.fallback.key', default='兜底文案 {0}', 'Bob')`（该 key 不在任何语言包内）→ 输出 `兜底文案 Bob`；同时保留 `#i18n('hello','Bob')` 证明第 2 位置仍是 `args[0]`（AC-10）。demo 是示例工程，不受库门禁约束。
- **零联网**：语言包为 classpath 本地资源；demo 内所有 URL 为 `localhost`。
- **布局/视觉**：CSS 与原 `docs/原型/aifei-i18n/index.html` 一致（深色开发者工具风、SVG 图标、响应式、RTL 区域），仅把前端 `t()` 文案渲染替换为真实指令 + bundle JSON。

#### 16.7.6 服务端 FormatKit 货币展示（P-05 口径）

```text
// I18nDemoService#money：demo 演示逻辑选币种（非 SDK 规则数据，demo 不受库门禁约束）
currencyCode = locale.equals("en-US") ? "USD" : locale.equals("ja-JP") ? "JPY" : "CNY"
String shown = FormatKit.formatCurrency(locale, 12800.0, currencyCode)   // v1.1：locale 首参；符号/小数位由 JDK 决定
// 放入 model 或 JSON，前端货币值输入框 affix 显示（英文环境美元符由 JDK 产出，不写死 "$" 常量）
```
- 遵守本文 §9.8「不写死符号字符」：断言/展示以 FormatKit 输出为准。

#### 16.7.7 页面级清理在 demo 的落地

- `IoHandler` 构造 `Engine` 后调用 `DirectiveRegistrar.register(engine)`（一次）。
- `render(view, data, out)` 前后按 §16.5.4 的 try/finally 调 `DirectivePageState.clear()`，保证 P-03 反复切换、AC-INC-12 同线程不串。

### 16.8 跨文件约定与门禁例外

#### 16.8.1 门禁例外登记

修改 `ArchitectureBoundaryTest#frameworkScopeRules`：新增常量与白名单分支，**只**放开 `cn.aifei.enjoy.*` 于 `enjoy/directive/`：

```text
private static final String DIRECTIVE_PACKAGE = "cn/hg/aifei/i18n/enjoy/directive/";
// 在 allowed 计算中追加一项：
boolean enjoyOnly = fqn.startsWith("cn.aifei.enjoy.");
allowed = allowed || (enjoyOnly && path.contains(DIRECTIVE_PACKAGE));
```
- 断言消息同步补充「enjoy 仅允许 enjoy/directive」；其余门禁①/③/④/⑧/⑨/⑩/⑪/⑫/⑬ 规则与常量**不变、不放宽**。
- 依据：`AGENTS.md` §六「新增例外先改设计再改门禁」——本章即设计载体；`docs/prd.md` §11.2 已明示 Q7 突破（引入 Enjoy 但零新增坐标、Enjoy 类型不进公共签名）。

#### 16.8.2 命名与分包约定

| 项 | 约定 |
| --- | --- |
| 指令类 | `XxxDirective`，`public`，`cn.hg.aifei.i18n.enjoy.directive`，继承 `cn.aifei.enjoy.Directive` |
| 共享工具 | `DirectiveSupport`（静态工具，非规则定义点）、`DirectivePageState`（页面级 state 唯一持有点）、`DirectiveRegistrar`（注册入口） |
| 注册名 | `"i18n"` / `"lang"` / `"dir"`（模板用 `#名(...)`），`keepLineBlank=true` |
| 注释语言 | 全部简体中文；类名/包名严格 `cn.hg.aifei.i18n`（demo 为 `cn.hg.aifei.i18n.demo`） |

#### 16.8.3 异常消息增量（登记到本文 §8.3 逐字表的新增行）

| 场景 | 消息（逐字） | 复用口径 |
| --- | --- | --- |
| `#i18n` locale 具名参数重复 | `i18n 指令具名参数 locale 重复` | 新增（指令特有；v1.1 由 `lang` 更名，见 §17.5.1 B-8），IAE |
| `#i18n` default 具名参数重复 | `i18n 指令具名参数 default 重复` | 新增（v1.1），IAE；与 locale 重复各自独立判定 |
| `#i18n` 缺 key | `key 不能为空` | 复用本文 §8.3 |
| `#i18n` 具名 `locale=` / `#lang` 非法 | `locale 非法: <原值>（不是合法 BCP 47）` | 复用本文 §8.3（经 `LocaleNormalizer`） |
| `#dir` 非法值 | `dir 非法: <原值>（仅允许 ltr / rtl）` | 新增（指令特有），IAE |
| `#lang`/`#dir` 参数过多 | `#lang 参数过多` / `#dir 参数过多` | 新增（指令特有），IAE |

> 除以上新增/复用项外，运行期故障仍走「WARN + 回退，不抛」、未命中仍 DEBUG、dir 降级仍 `ltr`+WARN——全部沿用既有口径，不为模板另设一套。

#### 16.8.4 公共工具与复用边界

- `DirectiveSupport.normalizeLang(Object)`：把 eval 结果转 String 后调 `LocaleNormalizer.normalize`（唯一定义点），非法转 IAE（本文 §8.3 消息）；**不自建** BCP47 校验。用于 `#lang('xx')` / `#dir` 相关路径（空白仍 IAE，行为不变）。
- `DirectiveSupport.normalizeLangOptional(Object)`（**v1.1 新增**）：`null` / 纯空白 → 返回 `null`（表示「未提供」，A-4）；非空 → 同上委派 `normalize`。**仅** `#i18n` 的 `locale=` 使用；二者差异只此一处，避免同模块两套空白口径。
- `DirectiveSupport.findNamedAssign(ExprList, String name)` / `positionalOf(ExprList, Assign...)`（**v1.1 通用化**）：一个扫描方法服务 `locale` / `default` 两个保留名（`LOCALE_PARAM` / `DEFAULT_PARAM`）；重复按名抛（逐字见 §16.8.3）；**未识别的具名参数按位置参数**（Q-2）。
- `DirectiveSupport.effectivePageLang()`：§16.5.2 优先级链唯一落点。
- `DirectivePageState`：页面级 lang/dir 的 ThreadLocal 唯一持有点 + `clear()`；不写 `LocaleContext`。
- **显式 `effLang` 的二次规范化幂等**（v1.1，替代原「Localizer 幂等」条）：`effectivePageLang()` / `normalizeLangOptional` 产出的 `effLang` 已规范化；`I18nEngine#message` 内 `LocaleResolver.resolve(effLang)` 会再规范化一次，对已规范化 tag 结果不变（幂等）。指令层因此**无第二套 locale 规则**、也不持有任何链式载体（`Localizer` 已删除，§5.1.1 墓碑节）。
- 三条指令与 demo 只能通过上述工具访问规则，**不得**直接 `setLanguageTag`、`ComponentOrientation`、自建方向/货币表（门禁⑨/⑩/⑪ 保证）。

### 16.10 关键链路时序图（Mermaid）

#### 16.10.1 `#i18n('hello', locale='ar-SA', 'Bob')` —— 局部 `locale=` 命中（AC-INC-01/02/06）

```mermaid
sequenceDiagram
    autonumber
    participant T as Enjoy 模板
    participant D as I18nDirective
    participant S as DirectiveSupport/PageState
    participant K as I18nKit
    participant F as FallbackChain/Interpolator

    T->>D: exec(scope, writer)：#i18n('hello', locale='ar-SA', 'Bob')
    D->>D: setExprList 阶段已抽出 localeAssign + positionalExprs（保序）
    D->>D: localeVal = normalizeLangOptional(localeAssign.getRight().eval(scope))
    D->>D: key='hello', args=['Bob']
    D->>S: effLang = localeVal（非空，局部优先，不查页面级）
    D->>K: message(effLang='ar-SA', key='hello', defaultMessage=null, args=['Bob'])
    K->>F: resolve/normalize → 回退链 → 插值
    F-->>K: "مرحباً، Bob!"
    K-->>D: "مرحباً، Bob!"
    D->>T: writer.write(...)（未写 PageState，#lang() 不受影响）
```

#### 16.10.2 同线程两次渲染 —— 页面级 lang 不串（AC-INC-05/12/13）

```mermaid
sequenceDiagram
    autonumber
    participant H as IoHandler
    participant P as DirectivePageState
    participant T as 模板（#lang/#i18n）
    participant L as LangDirective
    participant D as I18nDirective

    Note over H,P: 第一次渲染：页面级 zh-CN
    H->>P: clear()
    H->>T: render(data)
    T->>L: #lang('zh-CN') → setPageLang('zh-CN')
    T->>D: #i18n('hello', locale='ar-SA','Bob') → 局部阿文
    T->>D: #i18n('hello','Bob') → effectivePageLang()=zh-CN
    T->>L: #lang() → zh-CN（局部未污染）
    H->>P: clear()（finally）
    Note over H,P: 第二次渲染：页面级 en-US，不继承 zh-CN
    H->>P: clear()（渲染前）
    H->>T: render(data)
    T->>L: #lang('en-US') → setPageLang('en-US')
    T->>D: #i18n('hello','Bob') → effectivePageLang()=en-US
    H->>P: clear()（finally）
```

---

## 17. 契约统一增量落地（v1.1）——任务分解、文件清单与跨文件约定

> 需求来源：`docs/prd.md` §十二（REQ-V11-P0-01~06 / AC-1~AC-10 / §12.5 逐字契约 / §12.6 破坏性清单）。本节是**开发关与 QA 的执行依据**：任务有序、文件归属唯一。§1~§16 已按新契约改写；本节只承载「怎么落、落哪些文件、共同遵守什么」。

### 17.1 增量范围与 P0 覆盖

**本期做（P0，全部有实现点）**：

| 需求 | 内容 | 契约落点 | 任务 | 验证通道 |
| --- | --- | --- | --- | --- |
| REQ-V11-P0-01 | 取文案收敛为「全量定式 + 单参便捷」，公共面 9 类型 | §5.1 / §5.1.1 / §5.10 | T01 / T02 / T06 | `DefaultMessageAcceptanceTest` + 门禁 ③④ |
| REQ-V11-P0-02 | 命中 / 未命中+默认文案 / 未命中+无默认 三分支 | §8.1 | T02 | `DefaultMessageTest` / `DefaultMessageAcceptanceTest` |
| REQ-V11-P0-03 | `locale` 可选（`null`/空白）+ 非空非法 IAE | §5.1 / §6.3 | T02 / T03 | `I18nKitTest` / `FormatKitTest` / `LocaleResolverTest` |
| REQ-V11-P0-04 | `key` 无 `\|` 魔法 + 纯 `{n}` 插值 | §8.1 / §5.1.1 | T01 / T02 | `DefaultMessageAcceptanceTest` + 门禁 ⑭ |
| REQ-V11-P0-05 | `FormatKit` locale 首参、14 → 7 方法 | §5.2 / §5.5 | T03 | `FormatKitTest`（反射 7 签名） |
| REQ-V11-P0-06 | `#i18n` 新增 `default=`、具名语言参数由 `lang` 更名 `locale=`、位置参数不破坏 | §16.3.2 / §16.4.1 / §16.8.3 / §17.5.1 B-8 | T04 | `DirectiveTest` / `DirectiveDefaultMessageTest` |

**不变项（明确不改，防误改）**：回退链两轮结构（`FallbackChain`）、来源叠加与开放扩展、缓存 TTL 与 `refresh()`、语言包四字段 JSON 契约与 `TreeMap` 稳定排序、配置键恰 4 个、`i18n.locales` 白名单语义、`LocaleNormalizer` 的严格/容错两入口、`LocaleMeta` 的 `dir` 判定与降级、`web.I18nHandler` 绑定与 `finally` 清理、`#lang` / `#dir` 全部行为、零第三方 compile 依赖、Java 8 双约束。

### 17.2 增量任务列表（T01~T08）

> 顺序即建议实现顺序；**T01 与 T02 属同一编译闭合单元**：T01 落契约后 `mvn compile` 会短暂失败，T02 立即闭合，编译/单测门禁以 T02 结束为验收点。其余任务各自独立可验证。

| # | 任务 | 目标 | 涉及文件 | 依赖 | 验证方式 | 完成判据（DoD） |
| --- | --- | --- | --- | --- | --- | --- |
| **T01** | 契约基础设施 | ① `I18nKit` 收敛为 §5.1 逐字 4 方法（删 `local`）；② 删除公共类型 `Localizer`；③ `MessageInterpolator` 改自实现纯 `{n}`（删 `formatEmpty`/`maxArgumentIndex`/`erasePlaceholders`）；④ `MessageSource` 形参名改 `locale` | `I18nKit.java`(M)、`Localizer.java`(D)、`MessageSource.java`(M)、`internal/MessageInterpolator.java`(M) | — | 文本比对 PRD §12.5.1 / §12.5.3；`MessageInterpolator` 单点自测可临时用 `jshell`/最小 main（不入库） | `I18nKit` 恰 2 个 `message` + `bundle` + `refresh`；`grep MessageFormat\|formatEmpty\|maxArgumentIndex\|erasePlaceholders` 在 `MessageInterpolator` 为零；`Localizer.java` 不存在；`{n}` 严格形态替换、缺参与非严格原样、`args` 空/`null` 原文返回、`args` 元素 `null` → `"null"` |
| **T02** | 引擎编排与三分支 | ① `I18nEngine#message(locale, key, defaultMessage, args)` 三分支 + `key` 校验唯一抛出点；② 删 `DefaultTextResolver`、无 `\|` 切分；③ `LocaleResolver#resolve` 增「空白 = 未提供」；④ `FallbackChain` / `CacheLayer` / `BundleExporter` 形参名统一、`bundle` 保持必须显式 | `internal/I18nEngine.java`(M)、`internal/DefaultTextResolver.java`(D)、`internal/LocaleResolver.java`(M)、`internal/FallbackChain.java`(M)、`internal/CacheLayer.java`(M)、`internal/BundleExporter.java`(M) | T01 | `mvn -q -DskipTests compile` 通过 | ① 命中忽略默认文案；② 未命中+默认文案按 `args` 插值；③ 未命中+`null` 返回 `key` 原文不插值；④ `locale=""`/`"   "` 不抛、走四级优先级；⑤ `key="a\|b"` 整串查询；⑥ `bundle(null)`/`bundle(" ")` 抛 IAE（逐字 `locale 非法: …`）；⑦ 未命中 DEBUG 仍在、无 WARN |
| **T03** | 格式化收敛 | ① `FormatKit` 收敛为 §5.2 逐字 **7** 方法、locale 首参；② `FormatSupport` 首参改 `locale`、新增 `styleOrDefault`（`null` → `DEFAULT_STYLE`），删除「档位不能为 null」抛点 | `FormatKit.java`(M)、`internal/FormatSupport.java`(M) | T02 | `mvn -q -DskipTests compile`；反射核对 7 签名 | 7 个 public static 方法**恰与契约一致**（无旧 14 重载）；`formatDate(locale, v, (DateStyle) null)` 与 `formatDate(locale, v, DateStyle.MEDIUM)` 逐字相等；`formatCurrency(locale, a, code)` 币种/时区/`null` 值语义不变 |
| **T04** | Enjoy 指令增量 | ① `I18nDirective` 分发改**全量定式**单一入口；② `DirectiveSupport` 增 `findNamedAssign(list, name)`（通用扫描、按名重复 IAE）、`normalizeLangOptional`（空白 → 未提供）；③ 新增具名 `default=`，具名语言参数由 `lang` 更名 `locale=`（常量 `LOCALE_PARAM="locale"`） | `enjoy/directive/I18nDirective.java`(M)、`enjoy/directive/DirectiveSupport.java`(M) | T01、T02 | 真实 Enjoy `Engine` 渲染内存模板（零 HTTP） | `#i18n('greet', default='你好 {0}', 'Bob')` → `你好 Bob`；`#i18n('hello','Bob')` 与升级前逐字相同；`#i18n(default='备用')` → IAE `key 不能为空`；`default=` / `locale=` 重复 → IAE 逐字（`i18n 指令具名参数 locale 重复`）；`locale=''` → 走页面级；`#lang('')` 仍 IAE；`"default='x'"` / `"locale='x'"` 字符串常量不误判 |
| **T05** | demo 调用点迁移 | ① Service 调 `FormatKit.formatCurrency(locale, amount, currencyCode)`；② 模板新增 `default=` 演示；③ demo README 更新调用示例 | `aifei-i18n-demo/src/main/java/cn/hg/aifei/i18n/demo/service/I18nDemoService.java`(M)、`aifei-i18n-demo/src/main/webapp/view/i18n/index.html`(M)、`aifei-i18n-demo/README.md`(M) | T03、T04 | `cd aifei-i18n && mvn -q -DskipTests clean install` 后 `cd aifei-i18n-demo && mvn -q -DskipTests compile`；启动 18170 手工核对 | 编译 0 error；页面 `#lang()` / `#dir()` / 三张优先级卡输出不变；新增兜底文案卡输出 `兜底文案 Bob`；`money` 端点符号输出无变化 |
| **T06** | 门禁升级 | ① `EXPECTED_PUBLIC_TYPES` 6、`EXPECTED_ROOT_TYPES` 去 `Localizer.java`、`EXPECTED_PUBLIC_FQNS` 9 项；② ③④ 断言反查 `Localizer` 不存在；③ 新增 ⑭ `noLegacyContractRemainder`；④ 类 javadoc 的 13 例改 14 例 | `src/test/java/cn/hg/aifei/i18n/ArchitectureBoundaryTest.java`(M) | T01、T02、T03、T04 | `mvn test -Dtest=ArchitectureBoundaryTest` | 14 例全绿；计数断言 6/2/1=9；反例自检（临时回填 `Localizer.java` 或 `MessageFormat` import 必须失败，验证后撤销）|
| **T07** | 测试迁移与重写 | ① 存量测试调用点从 `local(...).message(...)` 迁到新签名；② `FormatKitTest` 适配 7 方法（`nullStyleThrows` → `nullStyleDefaultsToMedium`）并加反射 7 签名断言；③ 三个 `InlineDefaultText*` 按 §17.6 重命名/重写；④ 补 AC-1~AC-10 用例 | `I18nKitTest`(M)、`FormatKitTest`(M)、`QaLogLevelTest`(M)、`QaConsistencyTest`(M)、`KvSourceIntegrationTest`(M)、`DbSourceIntegrationTest`(M)、`BundleExportTest`(M)、`LocaleResolverTest`(M)、`aifei/I18nPluginTest`(M)、`enjoy/directive/DirectiveTest`(M)、`InlineDefaultTextTest` → `DefaultMessageTest`(R)、`InlineDefaultTextAcceptanceTest` → `DefaultMessageAcceptanceTest`(R)、`enjoy/directive/InlineDefaultTextDirectiveTest` → `DirectiveDefaultMessageTest`(R) | T01~T06 | `mvn clean verify` | 0 failure / 0 error；AC-1~AC-10 每条至少 1 个断言；`ClassFileVersionTest` 仍绿 |
| **T08** | 文档终校与对外声明 | ① `README.md` 全部示例改新签名、公共面 9 类型、`\|` 魔法移除、`{n}` 口径、7 格式化方法；② `CHANGELOG.md` 增设「破坏性变更」条目（B-1~B-8 / S-1~S-8 + ≥3 个迁移示例，Q-3 建议含旧语义对照）；③ `AGENTS.md` 公共面 9 类型、唯一定义点表去 `DefaultTextResolver`、门禁 14 例；④ `docs/testing.md` 用例清单同步（含测试类改名）；⑤ `docs/design.md` 终校（本增量已由架构关落地，此处只核对与实现逐字一致） | `README.md`(M)、`CHANGELOG.md`(M)、`AGENTS.md`(M)、`docs/testing.md`(M)、`docs/design.md`(M) | T01~T07 | 人工评审 + `grep` 全文无 `local(` / `Localizer` / `\|` 默认文本示例 | README 示例可逐字运行（语义与代码一致）；CHANGELOG 覆盖 B/S 全项；AGENTS.md 与 §1.3 / §6.3 / §11.1 数字一致；version 抬升与否由发布关定档（A-7），本节不写死版本号 |

**任务总数 8 个**，覆盖 P0 全部 6 条；无 P0 落在任务之外。**任务之外明确不做**：复数/性别/序数、格式化类型 `{0,number}`、单引号转义、兼容层/`@Deprecated` 转发、新增配置键、`#lang`/`#dir` 变更、存量数据迁移工具、语言级宽松匹配与 q 权重（P1）、前端运行时（见 PRD §12.2「本期不做」）。

### 17.3 完整文件清单（每个文件恰好归属一个任务）

**新增（0 个）**：本次增量**不新增任何源文件**（注：三个测试文件按 §17.6 为「重命名」(R)，新文件名由旧文件改名而来，不计为新增；若实现者选择「新建 + 删旧」而非 `git mv`，须在同一任务内原子完成）。

**修改 / 删除（38 个条目：M=33、D=2、R=3；R 的旧文件名与新文件名各占一条）**：

| # | 文件（相对模块根） | 动作 | 任务 |
| --- | --- | --- | --- |
| 1 | `src/main/java/cn/hg/aifei/i18n/I18nKit.java` | M（签名 + javadoc + 转发） | T01 |
| 2 | `src/main/java/cn/hg/aifei/i18n/Localizer.java` | **D（整文件删除）** | T01 |
| 3 | `src/main/java/cn/hg/aifei/i18n/MessageSource.java` | M（形参名 `locale` + `{n}` javadoc） | T01 |
| 4 | `src/main/java/cn/hg/aifei/i18n/internal/MessageInterpolator.java` | M（纯 `{n}` 自实现） | T01 |
| 5 | `src/main/java/cn/hg/aifei/i18n/internal/I18nEngine.java` | M（三分支 + `key` 校验） | T02 |
| 6 | `src/main/java/cn/hg/aifei/i18n/internal/DefaultTextResolver.java` | **D（整文件删除）** | T02 |
| 7 | `src/main/java/cn/hg/aifei/i18n/internal/LocaleResolver.java` | M（空白 = 未提供） | T02 |
| 8 | `src/main/java/cn/hg/aifei/i18n/internal/FallbackChain.java` | M（形参名） | T02 |
| 9 | `src/main/java/cn/hg/aifei/i18n/internal/CacheLayer.java` | M（形参名） | T02 |
| 10 | `src/main/java/cn/hg/aifei/i18n/internal/BundleExporter.java` | M（形参名 + 必须显式） | T02 |
| 11 | `src/main/java/cn/hg/aifei/i18n/FormatKit.java` | M（7 方法） | T03 |
| 12 | `src/main/java/cn/hg/aifei/i18n/internal/FormatSupport.java` | M（locale 首参 + `styleOrDefault`） | T03 |
| 13 | `src/main/java/cn/hg/aifei/i18n/enjoy/directive/I18nDirective.java` | M（全量定式分发 + `default=` + 具名 `locale=`） | T04 |
| 14 | `src/main/java/cn/hg/aifei/i18n/enjoy/directive/DirectiveSupport.java` | M（通用具名扫描 + `LOCALE_PARAM="locale"` + `normalizeLangOptional`） | T04 |
| 15 | `src/test/java/cn/hg/aifei/i18n/ArchitectureBoundaryTest.java` | M（6/9 + ⑭） | T06 |
| 16 | `src/test/java/cn/hg/aifei/i18n/I18nKitTest.java` | M | T07 |
| 17 | `src/test/java/cn/hg/aifei/i18n/FormatKitTest.java` | M | T07 |
| 18 | `src/test/java/cn/hg/aifei/i18n/QaLogLevelTest.java` | M | T07 |
| 19 | `src/test/java/cn/hg/aifei/i18n/QaConsistencyTest.java` | M | T07 |
| 20 | `src/test/java/cn/hg/aifei/i18n/KvSourceIntegrationTest.java` | M | T07 |
| 21 | `src/test/java/cn/hg/aifei/i18n/DbSourceIntegrationTest.java` | M | T07 |
| 22 | `src/test/java/cn/hg/aifei/i18n/BundleExportTest.java` | M | T07 |
| 23 | `src/test/java/cn/hg/aifei/i18n/LocaleResolverTest.java` | M（空白 = 未提供用例） | T07 |
| 24 | `src/test/java/cn/hg/aifei/i18n/aifei/I18nPluginTest.java` | M | T07 |
| 25 | `src/test/java/cn/hg/aifei/i18n/enjoy/directive/DirectiveTest.java` | M | T07 |
| 26 | `src/test/java/cn/hg/aifei/i18n/InlineDefaultTextTest.java` | **R → `DefaultMessageTest.java`**（重写） | T07 |
| 27 | `src/test/java/cn/hg/aifei/i18n/InlineDefaultTextAcceptanceTest.java` | **R → `DefaultMessageAcceptanceTest.java`**（重写） | T07 |
| 28 | `src/test/java/cn/hg/aifei/i18n/enjoy/directive/InlineDefaultTextDirectiveTest.java` | **R → `DirectiveDefaultMessageTest.java`**（重写） | T07 |
| 29 | `aifei-i18n-demo/src/main/java/cn/hg/aifei/i18n/demo/service/I18nDemoService.java` | M（FormatKit 首参） | T05 |
| 30 | `aifei-i18n-demo/src/main/webapp/view/i18n/index.html` | M（`default=` 演示 + 局部卡 `locale=` 写法，B-8） | T05 |
| 31 | `aifei-i18n-demo/README.md` | M | T05 |
| 32 | `README.md` | M | T08 |
| 33 | `CHANGELOG.md` | M（破坏性变更条目） | T08 |
| 34 | `AGENTS.md` | M | T08 |
| 35 | `docs/testing.md` | M | T08 |
| 36 | `docs/design.md` | M（本增量，已由架构关落地；T08 只终校） | T08 |

> **未列入清单 = 明确不改**（清单完整性声明）：`DateStyle.java` / `LanguageBundle.java` / `I18nException.java` / `web/I18nHandler.java` / `web/LocaleExtractor.java` / `aifei/I18nPlugin.java` / `internal/I18nConfig.java` / `internal/I18nHolder.java` / `internal/SourceRegistry.java` / `internal/LocaleMeta.java` / `enjoy/directive/{LangDirective,DirDirective,DirectiveRegistrar}.java` / `pom.xml` / `src/test/.../support/*` / `web/I18nHandlerTest.java` / `ClassFileVersionTest.java`。
> **唯一例外（仅形参名，见 §17.7 D-8）**：`internal/LocaleNormalizer.java` / `internal/LocaleContext.java` / `enjoy/directive/DirectivePageState.java` / `defaultSource/PropertiesSource.java` / `defaultSource/DbSource.java` / `defaultSource/KvSource.java` 共 **6 个文件仅做形参名 `localeTag → locale` 的机械改名（含 javadoc）**，其余内容一律不改；零行为变更、零二进制签名变更。该改名**不新增清单条目**（口径仍为 38 条：M=33、D=2、R=3），执行归属见 §17.7 D-8。
> 其中 `web/I18nHandlerTest.java` 只需**复核**：仅用 `I18nKit.message(key)` 单参形态（v1.1 仍合法）。`internal/LocaleNormalizer.java` 除上述形参名改名外只需**复核**，仍保持「空白即 IAE」的严格口径（空白缺口在 `LocaleResolver`，不在 `LocaleNormalizer`）。

### 17.4 跨文件约定（工程师与 QA 共同遵守）

#### 17.4.1 命名与代码形态

| 项 | 约定 |
| --- | --- |
| locale 形参名 | 全模块一律 `locale`（公共入口 + 内部规则类 + `MessageSource#get/list`）；**禁写 `localeTag`**（门禁 ⑭） |
| 其余形参名 | `key` / `defaultMessage` / `args` / `value` / `amount` / `ratio` / `currencyCode` / `zone` / `style` |
| 新增/改名方法 | `FormatSupport#styleOrDefault`（`null`→`DEFAULT_STYLE`）、`DirectiveSupport#normalizeLangOptional`、`DirectiveSupport#findNamedAssign(ExprList, String)`、`DirectiveSupport#positionalOf(ExprList, Assign...)` |
| 插值实现 | 单趟 `StringBuilder` 扫描；**不得** import `java.text.MessageFormat`；不得用正则（避免回溯与转义歧义） |
| 注释语言 | 简体中文；类名/包名严格 `cn.hg.aifei.i18n` |
| Java 8 | 禁 `List.of/Map.of/Set.of/var/record/text block/sealed`；禁 `String.format` 之外的 Java 9+ API |
| 门禁敏感字面量 | 源码与注释均**不得**出现：`var `（作为词）、`record `、`""`(三引号)、`yyyy-MM-dd`、`#,##0`、`"$"`、`"US$"`、`"€"`、`MessageFormat`、`formatEmpty`、`DefaultTextResolver`、`Localizer`、`.local(`、`localeTag`。写 javadoc 时用「占位符」「`{n}`」等中性词描述 |

#### 17.4.2 异常消息逐字表（唯一措辞来源：§8.3 + §16.8.3）

| 场景 | 逐字消息 | 异常 | 抛出点 |
| --- | --- | --- | --- |
| `key` 为 `null` / 空白 | `key 不能为空` | IAE | `internal.I18nEngine#message`（唯一；指令层缺 key 复用同句） |
| `locale` **非空**非法 | `locale 非法: <原值>（不是合法 BCP 47）` | IAE | `internal.LocaleNormalizer#normalize`（唯一） |
| `bundle` 的 `locale` 为 `null` / 空白 | `locale 非法: null（不是合法 BCP 47）` / `locale 非法: <空白原值>（不是合法 BCP 47）` | IAE | 同上（`BundleExporter` 直调 `normalize`，**不新增措辞**） |
| 格式化 `value`/`currencyCode`/`zone` 为 `null` | `值不能为 null` / `币种代码不能为 null` / `时区不能为 null` | IAE | `internal.FormatSupport` |
| 非法币种 / 非法时区 | 币种：`Currency.getInstance` 的 IAE **透传不包装**，消息以 JDK 为准（模块**不新增措辞**）；时区：`时区非法: <原值>` | IAE | 币种：`Currency.getInstance`（`FormatSupport` 不包装）；时区：`internal.FormatSupport`（`ZoneId.of` 转换） |
| `#i18n` 具名参数重复 | `i18n 指令具名参数 locale 重复` / `i18n 指令具名参数 default 重复` | IAE | `DirectiveSupport#findNamedAssign`（按名拼，名取自 `LOCALE_PARAM` / `DEFAULT_PARAM`） |
| 未装配调用门面 | `i18n 未装配或已停止，请先注册 I18nPlugin` | `I18nException` | `internal.I18nHolder#engine` |

> **已废除的措辞**：`档位不能为 null`（`style=null` → MEDIUM）；「空串 locale → IAE」（空白 → 未提供，仅 `bundle` 例外）。实现中若残留两句任一句即为缺陷。

#### 17.4.3 空值口径（一张表定死）

| 入参 | `null` | 空白 / 空串 | 元素为 `null` |
| --- | --- | --- | --- |
| `locale`（`message` / `FormatKit`） | 未提供 → 四级优先级、**不抛** | 同 `null`（未提供） | — |
| `locale`（`bundle`） | **IAE** | **IAE** | — |
| `key` | **IAE** `key 不能为空` | **IAE** | — |
| `defaultMessage` | 无默认文案 → 未命中返回 `key` 原文 | 空串是**合法默认文案**（未命中返回 `""`） | — |
| `args` | 等价无参数（原文返回） | 长度 0 等价无参数 | 该位置输出字面量 `null`（`String.valueOf`） |
| `style` | → `DateStyle.MEDIUM` | — | — |
| 模板 `locale=` | 未提供 | 未提供（A-4，`locale=''` = 未提供） | — |
| 模板 `default=` | 未提供 | **空串是合法默认文案**（与 `defaultMessage` 同口径） | 右值非字符串 → `String.valueOf`（A-5） |
| `#lang('')` | — | **IAE**（`#lang` 行为不变，AC-10 末条；与 `#i18n locale=''` 是两条不同契约） | — |

#### 17.4.4 插值边界（唯一口径，QA 逐条断言）

| # | 输入 | 期望 |
| --- | --- | --- |
| 1 | `hello {0}` + `["Bob"]` | `hello Bob` |
| 2 | `{0} {1} {2}` + `[A,B]` | `A B {2}`（缺参原样保留） |
| 3 | `don't {0}` + `[Bob]` | `don't Bob`（单引号原样） |
| 4 | `{0,number}` + `[1234]` | `{0,number}`（不做格式类型） |
| 5 | `ab{c` / `x}` | 原样输出、不抛 |
| 6 | `{00}` / `{ 0 }` / `{0{1}}` | 原样保留（非严格形态，A-6） |
| 7 | `{0}` + `[null]` | `null`（字面量） |
| 8 | `{0}` + `null` / `new Object[0]` | `{0}`（原文返回） |
| 9 | `key=raw{0}` 未命中 + `defaultMessage=null` + `args=[Bob]` | `raw{0}`（**key 不插值**） |
| 10 | 默认文案 `你好 {0} {1}` + `[Bob]` | `你好 Bob {1}` |

#### 17.4.5 日志分级（不变，逐条对齐）

| 场景 | 级别 | 必须携带 |
| --- | --- | --- |
| 回退链全部未命中 | **DEBUG** | `key` + 生效 `locale` |
| 未命中但用了 `defaultMessage` | **DEBUG**（沿用未命中记录，**不得**因默认文案命中而跳过） | `key` + 生效 `locale` |
| 某来源运行期抛异常 | **WARN** | 来源稳定名 + `key` |
| 整包导出跳过不可列举 / 故障来源 | **WARN** | 来源稳定名 |
| `dir` 判定能力不可用（降级 `ltr`） | **WARN** | `locale` |
| `refresh()` 单来源故障 | **WARN** | 来源稳定名 |
| 命中译文（含空串命中） | 无日志 | — |

> 分级**不得混用**：未命中不记 WARN、故障不记 DEBUG；新增的「默认文案分支」不新增级别。

### 17.5 增量破坏性迁移映射（旧 → 新）

#### 17.5.1 B 系列（类型 / 签名级）

| # | 旧 | 新 | 迁移写法 |
| --- | --- | --- | --- |
| B-1 | `I18nKit.local(x).message(k, args...)` | 删除 | `I18nKit.message(x, k, null, args...)` |
| B-2 | `Localizer` | 删除（源码 + class） | 同上；不再持有中间对象，也不可 `import cn.hg.aifei.i18n.Localizer` |
| B-3 | `I18nKit.message(k, args...)` | 删除（仅剩 `message(String key)`） | `I18nKit.message(null, k, null, args...)` |
| B-4 | `I18nKit.bundle(localeTag)` | `bundle(locale)` | 仅形参名变（二进制签名不变） |
| B-5 | `FormatKit` 14 个旧重载 | 7 个 locale 首参方法 | 见 §17.5.2 |
| B-6 | `#i18n(...)` 无 `default=` | 新增具名 `default=` | **位置参数写法零改动**（位置参数语义不变）；若模板用了具名语言参数，见 **B-8** |
| B-7 | 公共面 10 类型（根 7） | 9 类型（根 6） | 上游若 `import ...Localizer` 必须改；门禁计数 6/9 |
| B-8 | 模板 `#i18n` 具名语言参数 `lang='xx'` | `locale='xx'` | **模板文本级破坏**（编译期不报错）：`#i18n('hello', lang='zh-CN', 'Bob')` → `#i18n('hello', locale='zh-CN', 'Bob')`；具名参数位置无关，首 / 中 / 尾三式均须替换。模板文件**必须全量改名**，否则旧 `lang=` 退化为未知具名参数（按 Q-2 / D-3 视为位置参数），静默产出错误文案。**不变项**：`#lang()` / `#lang('xx')` 指令名与注册名 `"lang"`、`#lang('')` 仍 IAE、`default=`、位置参数 `key, args...`（第 2 位置恒为 `args[0]`） |

#### 17.5.2 `FormatKit` 逐条映射（14 条，`l`=locale、`v`=值、`r`=比例、`a`=金额、`code`=币种、`zone`=时区、`style`=档位）

| # | 旧调用 | 新调用 |
| --- | --- | --- |
| 1 | `formatNumber(v)` | `formatNumber(null, v)` |
| 2 | `formatNumber(v, l)` | `formatNumber(l, v)` |
| 3 | `formatPercent(r)` | `formatPercent(null, r)` |
| 4 | `formatPercent(r, l)` | `formatPercent(l, r)` |
| 5 | `formatCurrency(a, code)` | `formatCurrency(null, a, code)` |
| 6 | `formatCurrency(a, code, l)` | `formatCurrency(l, a, code)` |
| 7 | `formatDate(v)` | `formatDate(null, v)` |
| 8 | `formatDate(v, l)` | `formatDate(l, v)` |
| 9 | `formatDate(v, style)` | `formatDate(null, v, style)` |
| 10 | `formatDate(v, style, l)` | `formatDate(l, v, style)` |
| 11 | `formatDateTime(v, zone)` | `formatDateTime(null, v, zone)` |
| 12 | `formatDateTime(v, zone, l)` | `formatDateTime(l, v, zone)` |
| 13 | `formatDateTime(v, zone, style)` | `formatDateTime(null, v, zone, style)` |
| 14 | `formatDateTime(v, zone, style, l)` | `formatDateTime(l, v, zone, style)` |

> 旧调用**全部不可编译**（无转发），属编译期即可发现的破坏。

#### 17.5.3 S 系列（签名相同、语义变更——须对外逐条声明）

| # | 变更点 | 旧行为 | 新行为 | 迁移动作 |
| --- | --- | --- | --- | --- |
| S-1 | `locale` 传空串 | IAE | 视为未提供、走四级优先级、不抛 | 无需改；若依赖「空串报错」需改用 `bundle` |
| S-2 | `key` 含 `\|` | 按第一个 `\|` 切分为「真 key + 默认文本」 | 整串查询 | 改为 `defaultMessage` 参数承载兜底文案 |
| S-3 | 未命中 + 默认文案 | 默认文案的 `{n}` **被清空** | 默认文案按 `args` **正常插值** | 删掉「默认文案里故意写的空占位符」 |
| S-4 | 未命中 + 无默认文案 + 传 `args` | 对 `key` 原文插值 | 返回 `key` 原文、不插值 | 需要插值时改用 `defaultMessage` |
| S-5 | 单引号 | 走 `MessageFormat` 转义（`don't`→`dont`，需 `don''t`） | 原样输出 | 文案里的 `don''t` 改回 `don't` |
| S-6 | `{0,number}` / `{0,date}` | 按 JDK 格式类型渲染 | 原样保留 | 改为「先 `FormatKit.formatNumber(locale, v)` / `formatDate(locale, v)`，再把结果作为参数传入」 |
| S-7 | 模板 `#i18n(..., locale='')` | IAE | 视为未提供 → `effectivePageLang()` | 模板写法按 **B-8** 改为 `locale=''`；**注意 `#lang('')` 仍 IAE**（§16.4.2 注） |
| S-8 | 模板 `default=` | 参数不存在 | 命中忽略；未命中按 `args` 插值 | 新增能力，可选使用 |

#### 17.5.4 测试/文档资产迁移（逐条）

| 旧资产 | 新资产 | 说明 |
| --- | --- | --- |
| `InlineDefaultTextTest` | `DefaultMessageTest` | 语义从「内联默认文本」改为「显式 `defaultMessage`」 |
| `InlineDefaultTextAcceptanceTest` | `DefaultMessageAcceptanceTest` | 删除 `DefaultTextResolver.Split` 断言，重写为 AC-1~AC-8 验收 |
| `InlineDefaultTextDirectiveTest` | `DirectiveDefaultMessageTest` | 从 `k\|默认` 模板用例改为 `default=` 模板用例（AC-10） |
| README「`真key\|默认文本`」段 | README「`defaultMessage` / `default=`」段 | 含 FormatKit 7 方法示例与迁移对照 |
| README / AGENTS「公共面 10 类型」 | 「9 类型（根 6 / web 2 / aifei 1）」 | 同步 §1.3 / §5.10 / §11.1 |
| CHANGELOG「1.0.0 新特性」段 | 新增「破坏性变更」章节 | 逐条列 B-1~B-8 / S-1~S-8 + ≥3 迁移示例（Q-3：含 `don''t`、`{0,number}` 对照、`lang='xx'` → `locale='xx'`） |

### 17.6 三个测试文件的处置方案（重命名，不并入）

| 旧文件 | 新文件 | 处置 | 理由 |
| --- | --- | --- | --- |
| `InlineDefaultTextTest`（8.6KB，单元级） | `DefaultMessageTest` | **重命名 + 重写**：保留「命中忽略默认 / 未命中用默认 / 缺参保留 / key 不插值」覆盖，删 `formatEmpty` 断言，增 `\|` 普通字符与 `{00}`/单引号边界 | ① 名称即契约：`InlineDefaultText` 这一术语随机制一并消失，留着会误导；② 内容与 `I18nKitTest` 的关注点不同（三分支 vs 回退/缓存/并发），并入会让单类承担两类失败定位 |
| `InlineDefaultTextAcceptanceTest`（16KB，AC 验收级） | `DefaultMessageAcceptanceTest` | **重命名 + 重写**：删 `DefaultTextResolver.Split` 全部用例（机制已删）；重写为 AC-1 / AC-2 / AC-3 / AC-4 / AC-5 / AC-6 / AC-7 / AC-8 的 Given-When-Then 验收，含反射公共面 9 类型与 `message(String key)` 等价性 | ① 该文件定位是「AC 级验收」，与单元级 `I18nKitTest` 分层不同，合并会破坏 QA 的 AC↔用例追溯（§15.1 直接引用该类）；② 验收类独立，失败时能立刻判断「是契约错还是实现错」 |
| `enjoy/directive/InlineDefaultTextDirectiveTest`（3.9KB，指令级） | `DirectiveDefaultMessageTest` | **重命名 + 重写**：改为 `default=` 用例（命中忽略、未命中插值、`default=''`、重复 IAE、缺 key IAE、`"default='x'"` 不误判） | ① `DirectiveTest` 已覆盖 AC-INC-01~13 全链，模板具名参数增量（AC-10）独立成类便于定位；② 与 PRD §12.4.2 AC-10 的断言粒度一一对应 |

> **不选「并入」的原因**：三个文件分别对应「单元 / 验收 / 指令」三层，合并会同时降低失败定位精度与 AC 追溯性；改名成本低、可一次性 `git mv` 保留历史。

### 17.7 待明确事项与设计侧说明（不改变已拍板决策）

| # | 事项 | 设计侧处置 | 需主理人关注点 |
| --- | --- | --- | --- |
| D-1 | `MessageSource#get/list` 形参名 `localeTag` → `locale` | 按「决策 2：参数名全模块统一 `locale`」**直接执行**；属**非破坏性**（不改二进制签名，覆写方法参数名自由） | PRD §12.6.1 的 B 清单未列此项；若需对外声明，建议在 CHANGELOG 的「变更」而非「破坏性变更」里加一句，不新增 B 编号 |
| D-2 | `#lang('')` 与 S-7「`locale=''` 视为未提供」的关系 | 按 PRD AC-10 末条「`#lang()` / `#lang('xx')` 与 v1.1 之前完全一致」，判定 S-7 **仅指 `#i18n` 的具名 `locale=`**；`#lang('')` 仍 IAE（§16.4.2 注）；二者是**两条不同契约**：`#i18n locale=''` = 未提供（不抛）、`#lang('')` = IAE；`DirectiveSupport` 保留严格/可选两个方法；模板侧 `lang='xx'` → `locale='xx'` 的文本级迁移见 §17.5.1 B-8 | 若主理人要求 `#lang('')` 也改成「未提供」，需改 AC-10 末条并同步 §16.4.2 |
| D-3 | 未知具名参数（`#i18n('k', foo=1)`）按 Q-2 视为位置参数 | 沿用既有实现行为（随位置参数统一 `eval(scope)` 求值），**保留** `Assign.eval` 的 scope 写入副作用 | 登记为已知局限；若要消除副作用，需单独拍板改为 `getRight().eval`（属行为变更，不在本期） |
| D-4 | 门禁例数 13 → 14（新增 ⑭） | 属**加固**（对旧契约更严），非放宽；需同步 `AGENTS.md` §五「13 例」表述与 `docs/testing.md` | 若团队要求门禁数量冻结，⑭ 可降级为 QA 手工审查项，但 AC-5/AC-6/AC-8 的自动化保障会丢失 |
| D-5 | 「严格 `{n}`」的判定细节（A-6 细化） | 定义为：`{` + 十进制数字序列（**无前导零**，或恰为单个 `0`）+ `}`；其余（`{00}`、`{ 0 }`、`{0,number}`、嵌套、未闭合）一律原样保留 | 该细化决定 `{00}` 是否被替换；若期望 `{00}` 也替换，需改 A-6 与 §8.1 |
| D-6 | demo 的 `default=` 演示位点 | 选在 `priority` 区（与 AC-10 的用例最接近），key 用语言包中不存在的 `demo.fallback.key` | 仅示例工程取舍，可无损调整 |
| D-7 | 版本号是否由 `1.0.0-SNAPSHOT` 抬升 | **不由设计与开发决定**（A-7）：本文档与代码均**不写死新版本号**；`pom.xml` 不在本次改动清单内 | 由发布关定档；CHANGELOG 条目名随其定档 |
| D-8 | §17.3「未列入清单 = 明确不改」与 §5 / §17.4.1 的形参名纪律**冲突**（6 个未列文件现存 `localeTag` 形参） | **裁决：形参名纪律优先**——§5「形参名纪律」与 §17.4.1「全模块一律 `locale`、禁写 `localeTag`、门禁 ⑭」优先于 §17.3 的「完全不改」表述。**改名范围**（仅形参名 `localeTag → locale`，含 javadoc）：`internal/LocaleNormalizer.java`、`internal/LocaleContext.java`、`enjoy/directive/DirectivePageState.java`、`defaultSource/PropertiesSource.java`、`defaultSource/DbSource.java`、`defaultSource/KvSource.java`（共 6 个，与源码扫描命中数一致）。**零行为变更、零二进制签名变更**（形参名不入字节码签名），其余未列文件仍完全不改。**门禁 ⑭ 不缩范围**：不得借「未列清单」豁免这 6 个文件名。执行归属：**T02 收尾或 T06 前置**（须在 T06 增设 ⑭ 之前完成，否则 ⑭ 必红） | 无需新 B 编号（非破坏性、不改签名）；若团队要求「零 diff 冻结」，则须反向处理——撤销 §17.4.1 的「禁写 `localeTag`」并将 ⑭ 的 `localeTag` 检查缩至清单内文件，同时改 §5 |

**沿用假设**：PRD §12.8 的 A-1~A-8 全部按原文生效（`key` 措辞唯一、格式化空白同口径、`null` 参数输出 `null`、模板 `locale=''` 未提供、右值 `String.valueOf`、非严格占位符原样、`v1.1` 为增量代号、文档同步由各关接力）。

---

> **本增量设计关自评（对照设计关 DoD）**：P0 六条需求逐条有契约、实现点、任务与验证通道（§17.1 / §15.1）；§5 逐字签名与 §12.5 完全一致；`Localizer` / `DefaultTextResolver` / `formatEmpty` 在正文中已无「当前事实」描述（仅存于墓碑节与迁移表）；每个文件恰好归属一个任务（§17.3）；任务有序且依赖明确、T01 为契约基础设施；跨文件约定（命名 / 异常逐字 / 空值 / 插值 / 日志 / 门禁字面量）已定档；所有不可落地项均显式登记（§17.7），未改编任何已拍板决策。
