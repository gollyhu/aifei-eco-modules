# aifei-i18n 开发约束

`aifei-i18n` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（公共 API 签名、唯一定义点、异常表、门禁断言）与 `docs/prd.md`。

## 公共面（精确 6 类型，不得增删）

- 根包 4：`I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle`；`web` 1：`I18nHandler`；`aifei` 1：`I18nPlugin`。
- `internal` / `defaultsource` / `enjoy/directive` 为非承诺实现，不得升为公共类型。
- 公共签名零第三方类型、零框架类型；`cn.aifei.*` 只允许在 `web`（`core.Handler`/`Input`/`Output`）与 `aifei`（`util.Prop`/`plugin.Plugin`）两个接入包；`cn.aifei.enjoy.*` 只允许 `enjoy/directive/`；`cn.aifei.log.*` 只允许 `I18nEngine` / `Locales` / `PropertiesSource` 三个日志落点类；`cn.aifei.db.*` 只允许 `DbSource` 方法体内全限定名。
- **取文案两个入口**：`message(key, args...)` 与 `message(Locale, key, args...)`；是否指定语言由首参类型区分，不靠参数个数或 `null` 占位。`I18nKit` 公开静态方法恰 7 个（`message` ×2 + `bundle` / `locale` / `dir` / `localeOf` / `refresh`）。
- **公共面 locale 类型统一 `java.util.Locale`**，String 入参只允许 `I18nKit.localeOf(String)` 这一个解析入口（`locale()` / `dir()` 不加字符串重载）。`null` / `Locale.ROOT` = 未提供（`bundle` 例外：必填）。`LanguageBundle` 不带 `locale` 访问器，写 JSON 由调用方 `toLanguageTag()`。
- `FormatKit` 恰 5 个方法、`locale` 首参、入参类型 `Number`；档位取 JDK `FormatStyle`，不自建枚举。
- `I18nKit` 纯转发 `internal.I18nEngine` 与 `internal.Locales`；`FormatKit` / `LanguageBundle` 亦只转发内部规则，本类零复制规则。两者均 `final` + 私有构造、零实例字段。
- **形参名纪律**：公共入口与内部规则类的 locale 形参名一律 `locale`；语种串形参一律 `languageTag`；其余固定 `key` / `args` / `value` / `amount` / `ratio` / `currencyCode` / `zone` / `style` / `messages` / `acceptLanguage` / `source` / `prop`。

## 唯一定义点（实现类不得复制）

逐条清单见 `docs/design.md` §5.2（`★` 标记项），要点：

- `key` 非空校验 → `internal.I18nEngine#message`；配置键解析与校验（恰 3 键）→ `internal.I18nConfig`。
- 语种串规范化 / 严格校验 / 容错解析 → `internal.Locales#normalize` / `#tryNormalize`；`I18nKit.localeOf` 只转发 `tryNormalize`。
- 生效 locale 三级解析与「空白 / `Locale.ROOT` = 未提供」→ `Locales#resolve` / `#tagOf`；请求上下文 → `Locales#bind` / `#context` / `#clear`；语种声明解析 → `Locales#parseAcceptLanguage`；书写方向 → `Locales#dir`。
- 回退链、纯 `{n}` 插值、整包合并与排序 → `I18nEngine`；缓存键 / TTL（固定 60000）/ 清空 → `MessageCache`，TTL 常量只在 `I18nEngine` 定义。
- 来源稳定名解析与保留名注册 → `internal.SourceResolver` + 各来源的 `NAME` 常量。
- 档位归一（`null` → `MEDIUM`）与 JDK `DateFormat` 常量映射 → `FormatKit#styleOrDefault` / `#toJdkStyle`；语言名与方向派生 → `LanguageBundle.of` 委派 `Locales.dir`。
- 异常消息逐字表见 `docs/design.md` §7.2，各抛出点按表实现，不各写措辞。

## 专属纪律

- 全程简体中文注释与文档；类名 / 包名严格 `cn.hg.aifei.i18n`；原创文件带统一版权块。
- 无 SPI / `ServiceLoader` / `META-INF/services`；来源扩展走 `I18nPlugin#addSource` 显式注册。
- 异常只用 JDK 类型：启动期失败 / 未装配调用 → `IllegalStateException`；入参非法 → `IllegalArgumentException`；不自建异常类、不抛受检异常。
- 主源码（`src/main/java`）不得 import `java.sql.*`（测试侧 `src/test/java` 的 JDBC 建表 / 播种属已声明例外）；db 来源走框架 `cn.aifei.db.core.Db/Row`（`provided`，只在 `DbSource` 方法体内用全限定名引用）。
- `cn.aifei.log.Log` 只能惰性获取并做异常隔离（`try { ... } catch (Throwable ignored)`）；DEBUG 仅「未命中」，WARN 仅「故障 / 跳过来源 / 降级」，分级不得混用。
- `dir` 只走 JDK `ComponentOrientation`，禁自建语言→方向表；不可用时降级 `ltr` + WARN。
- 格式化零自建规则数据：无日期 / 数字 pattern 常量、无货币符号表、无方向表、无货币小数位表（小数位只取 `Currency#getDefaultFractionDigits`，仅允许在 `FormatKit`）。
- 插值单趟 `StringBuilder` 扫描：**不得** `import java.text.MessageFormat`、不得用正则；只替换严格 `{n}`，其余原样保留（花括号非转义，`{{0}}` 内层照常替换）。
- 主源码零 `forLanguageTag`（`setLanguageTag` / `ComponentOrientation` 只在 `Locales`；`parseAcceptLanguage` 定义只在 `Locales`，调用点另含 `web/I18nHandler.java`）；任何类不得自写 `replace('_','-')` 规范化语种串。
- 已声明例外：`web.I18nHandler` 依赖 `cn.aifei.core.*`；`aifei.I18nPlugin` 依赖 `cn.aifei.util.Prop` / `cn.aifei.plugin.Plugin`；`enjoy.directive.I18nDirective` 依赖 `cn.aifei.enjoy.*`；`DbSource` 方法体内引用 `cn.aifei.db.core.*`；上述三个日志落点类引用 `cn.aifei.log.Log`。扩展例外必须先改 `docs/design.md` 再改门禁，门禁**不得为兼容错误用法而放宽**。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [依赖与构建](docs/design.md#11-依赖与构建)、[架构门禁（8 例 + 1）](docs/design.md#10-架构门禁8-例--1)、[公共 API 契约](docs/design.md#4-公共-api-契约) |
| 改配置、装配或生命周期 | [配置键（i18n.，恰好 3 键）](docs/design.md#6-配置键i18n恰好-3-键)、[Web 入口装配](docs/design.md#82-web-入口装配) |
| 改行为契约、异常语义或核心流程 | [行为契约与异常语义](docs/design.md#7-行为契约与异常语义)、[行为契约速查](docs/design.md#71-行为契约速查) |
| 改唯一定义点或跨文件规则 | [内部结构](docs/design.md#5-内部结构)、[各类型职责（★ = 唯一定义点，实现类不得复制）](docs/design.md#52-各类型职责--唯一定义点实现类不得复制) |
| 改测试、用例或验证命令 | [新增约定](docs/testing.md#八新增约定)、[验证命令（模块根执行）](docs/testing.md#七验证命令模块根执行)、[测试分层与原则](docs/testing.md#二测试分层与原则)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [接入自定义来源](README.md#接入自定义来源远程翻译服务--测试替身)、[快速开始](README.md#5-分钟快速开始)、[配置键（恰好 3 个）](README.md#配置键恰好-3-个) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

`ArchitectureBoundaryTest`（8 例源码文本 + 反射门禁）与 `ClassFileVersionTest`（全部 class major = 52）位于 `src/test/java/cn/hg/aifei/i18n/`，须在模块根执行：`cd aifei-i18n && mvn clean verify`（0 failure / 0 error）。测试零联网：测试源码 URL host 只能是 `127.0.0.1` / `localhost`；无真实 DB 外部服务依赖（`db` 集成默认关闭）。严格度（用例总数、门禁 / 专项例数）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面精确 6 类型、配置键恰好 3 个、取文案入口固定两个；不得新增公共类型、重载、配置键或自定义 Locale 类型。
- 回退链、生效 locale 解析与优先级、语种串规范化、方向、插值、格式化规则只在既有唯一定义点维护，门面与来源不得复制。
- 公共签名零第三方 / 零框架类型；`cn.aifei.*` 只允许在 `web`、`aifei` 与各已声明例外落点；保持零第三方 compile 依赖、零日志绑定。
- 扩展只经 `MessageSource`；不得把 `internal` / `defaultsource` / `enjoy` 类型升为公共，不自建 CLDR 数据或缓存配置开关。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
