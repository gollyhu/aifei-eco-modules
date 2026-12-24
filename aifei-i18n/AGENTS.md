# AGENTS.md — aifei-i18n 开发约束

本文件面向在本模块内工作的开发 / 测试代理，只列硬约束与操作纪律，不重复契约细节。事实来源：`docs/design.md`（公共 API 逐字签名、唯一定义点、异常逐字表、门禁断言）与 `docs/prd.md`（需求与验收标准）。

## 一、模块性质

- 这是**库模块（SDK）**，不是应用工程。无 `AppConfig` / `Launcher` / `service/` / `webapp/` / 路由 / HIO / 表实体 / Generator。
- 本模块不提供 HTTP 端点；语言包下发由消费方 Just Service 一行完成。
- 坐标 `io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`，包名 `cn.hg.aifei.i18n`，Java 8（class major 52）。

## 二、公共面（精确 9 类型，不得增删）

- 根包 6：`I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle` / `DateStyle` / `I18nException`。
- `web` 2：`I18nHandler` / `LocaleExtractor`；`aifei` 1：`I18nPlugin`。
- `internal` / `defaultsource` / `enjoy/directive` 为非承诺实现，不得升为公共类型。
- 公共签名零第三方类型、零框架类型；`cn.aifei.*` 只允许在 `web`（core）与 `aifei`（Prop/Plugin）包。
- **取文案四个入口**：`message(key, args...)` / `message(Locale, key, args...)` / `messageOrDefault(key, defaultMessage, args...)` / `messageOrDefault(Locale, key, defaultMessage, args...)`；「有无 locale」由 `Locale` 类型区分、「有无兜底」由方法名区分，不依赖参数个数或 `null` 占位。
- **locale 公共类型统一 `java.util.Locale`**（取文案、格式化、语言包一致）；`null` / `Locale.ROOT` = 未提供。BCP 47 串只在内部链路出现，公共面无 `String` locale：`LanguageBundle#locale` 亦为 `Locale`，写 JSON 时调用方取 `toLanguageTag()`。`FormatKit` 恰 7 个方法、首参同为 `Locale`。
- `I18nKit` 纯转发 `internal.I18nHolder` 取到的引擎；`FormatKit` 是有状态格式化门面，`locale` 未提供（`null` / `Locale.ROOT`）经 `LocaleResolver` 回退运行期默认 locale，规则数据全部由 JDK 提供、模块零自建。两者均 `final` + 私有构造、零实例字段，本类零复制规则。
- **形参名纪律**：公共入口与内部规则类的 locale 形参名一律 `locale`；其余形参名固定为 `key` / `defaultMessage` / `args` / `value` / `amount` / `ratio` / `currencyCode` / `zone` / `style`。

## 三、唯一定义点（实现类不得复制）

逐条清单见 `docs/design.md` §5.2（`★` 标记项），要点：

- `key` 非空校验 → `internal.I18nEngine#message`；配置键解析与校验 → `internal.I18nConfig`。
- locale 规范化 → `LocaleNormalizer`；四级优先级与「空白 = 未提供」→ `LocaleResolver#resolve`。
- 回退链 → `FallbackChain`；缓存键 / TTL / 全清 → `CacheLayer`；纯 `{n}` 插值 → `MessageInterpolator#format`。
- 整包排序与合并 → `BundleExporter`；`localeName` / `dir` → `LocaleMeta`；档位归一 → `FormatKit#styleOrDefault`。
- 异常消息逐字表见 `docs/design.md` §7.2，各抛出点按表实现，不各写措辞。

## 四、硬性编码纪律

- 全程简体中文注释与文档；类名 / 包名严格 `cn.hg.aifei.i18n`。
- Java 8 语法与 API 双约束：禁 `List.of` / `Map.of` / `var` / 文本块 / `record` 等 Java 9+ 特性。
- 无 SPI / `ServiceLoader` / `META-INF/services`；来源扩展走 `I18nPlugin#addSource` 显式注册。
- 不 import `java.sql.*`；db 来源走框架 `cn.aifei.db.core.Db/Row`。
- 框架 `cn.hg.aifei.cache.CacheKit`、`cn.aifei.db.core.*` 只在对应默认来源的**方法体内**用全限定名引用，字段与签名只出现 JDK / 本模块类型（保证 optional 依赖缺失时类可加载）。
- 日志惰性获取并做异常隔离；DEBUG 仅「未命中」，WARN 仅「故障 / 降级」，分级不得混用。
- `dir` 只走 JDK `ComponentOrientation`，禁自建语言→方向表；不可用时降级 `ltr` + WARN。
- 格式化零自建规则数据：无日期 / 数字 pattern 常量、无货币符号表、无方向表、无货币小数位表。
- 插值单趟 `StringBuilder` 扫描：**不得** `import java.text.MessageFormat`、不得用正则；只替换严格 `{n}`，其余原样保留。
- 源码与注释均不得出现旧契约字面量：`MessageFormat` / `formatEmpty` / `DefaultTextResolver` / `Localizer` / `.local(` / `localeTag`（门禁⑭ 扫描；描述插值请用「占位符」「`{n}`」等中性词）。
- **注释只写最终事实**：不写设计过程、不引用内部文档章节号（`设计 §X`）、不写追踪编号（`AC-xx` / `B-x` / `S-x`）、不写角色署名与过程状态（`本轮` / `实测结论` / `用户裁决`）。

## 五、门禁与验证

- `ArchitectureBoundaryTest`：**14 例**源码文本 + 反射门禁；`ClassFileVersionTest`：全部 class major = 52。断言清单见 `docs/design.md` §10。
- 门禁位于 `src/test/java/cn/hg/aifei/i18n/`，须在模块根执行（surefire `workingDirectory=${project.basedir}` 保证）。
- 门禁**不得为兼容错误用法而放宽**；新增例外必须先改 `docs/design.md` 再改门禁。
- 门禁例外：`cn.aifei.enjoy.*` 仅允许在 `enjoy/directive/`；`cn.aifei.log.*` 另允许 `docs/design.md` §5.2 登记的 WARN 记录类所在包。
- 测试零联网：测试源码中的 URL host 只能是 `127.0.0.1` / `localhost`；无真实 DB / KV 外部服务依赖。
- 验证命令：`cd aifei-i18n && mvn clean verify`，必须 0 failure / 0 error。

## 六、变更纪律

- 修改公共面签名 / 配置键 / 异常消息 / 门禁口径前，先改 `docs/design.md` 并走设计决策。
- 每批改动后保持公共面签名不变；若签名不可行先回写设计再改代码。
- 缺陷被退回时修源码；测试本身明显写错时可与测试角色确认后修测试。

## 极简约束

- 公共面精确 9 类型、配置键恰好 4 个、取文案入口固定四个；不得新增公共类型、重载、配置键或自定义 Locale 类型。
- 回退链、Locale 解析与优先级、方向、格式化规则只在既有唯一定义点维护，门面与来源不得复制。
- 公共签名零第三方 / 零框架类型；`cn.aifei.*` 只允许在 `web` 与 `aifei` 包；保持零第三方 compile 依赖、零日志绑定。
- 扩展只经 `MessageSource`；不得把 `internal` / `defaultsource` / `enjoy` 类型升为公共，不自建 CLDR 数据或缓存开关。
- 交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核，并同步 `README.md` / `docs/design.md` / `docs/testing.md`。
