# aifei-i18n 设计文档

本文是 `aifei-i18n` 的设计事实来源：公共 API 逐字签名、内部结构与唯一定义点、配置键、行为与异常语义、架构门禁以本文为准。用法见 `README.md`，开发约束见 `AGENTS.md`，测试策略见 `docs/testing.md`。

**坐标**：`io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.i18n`；Java 8（语法与 API 双约束，class major 52）；零第三方 compile 依赖（5 条依赖的范围见 §11）。

## 1. 定位与边界

### 1.1 定位

框架与生态模块均无国际化构件，业务侧替代只有 JDK `ResourceBundle`（编译期打包、来源唯一、前端导出另建通道、Locale 无贯通口径）。模块只做四件事并冻结边界，其余以扩展点交给业务方：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | 后端按 `key + locale` 取单条文案，自带回退、缺译不 500 | `I18nKit#message` + `internal.I18nEngine` |
| 2 | 前端按 `locale` 取整包语言包（`messages` 稳定排序） | `I18nKit#bundle` + `LanguageBundle` |
| 3 | 文案来源开放扩展 + 2 个默认件（`properties` / `db`）按序叠加 | `MessageSource` + `internal.SourceResolver` + `defaultsource.*` |
| 4 | Locale 贯通：三级优先级唯一 + Web 入口绑定 / `finally` 清理 + JDK 格式化 | `internal.Locales` + `web.I18nHandler` + `FormatKit` |

模块对 `aifei-trace` 零代码依赖，仅沿用其「入口绑定 + `finally` 清理」形态。缓存与来源选择均收敛为固定口径，不引入 Redis 等外部依赖。

### 1.2 不做清单

以下能力**不做**，且不得以自建规则数据的形式补回（见 §10 门禁⑥）：前端 i18n SDK 与语言包运行时（只交付四字段 JSON 契约）；翻译管理后台 / 审校 / 机器翻译；ICU 复数 / 性别 / 序数；多租户维度（用 key 前缀规避）；运行期建表与迁移（`db` 只读）；文案版本号与增量下发（整包全量）；格式化规则数据（模式串 / 货币符号表 / 方向表）；度量换算、反向解析、紧凑数字；自定义 pattern 透传；`Accept-Language` q 权重择优与语言级宽松匹配（`zh` ↔ `zh-CN`）；`properties` 热重载与 `ServiceLoader` 式来源发现；缓存 TTL 配置项；调用点兜底文案参数（未命中返回 `key` 原文，兜底由业务侧自行处理）；模板页面级语言 / 方向状态指令（整页切换语言走请求重新绑定）。

## 2. 术语

| 术语 | 含义 |
| --- | --- |
| 文案 message | 一条可翻译文本，以 `key` 定位、以 `locale` 区分语种 |
| 来源 source | 提供文案的实体；存储型 / 快照型 / 代理型 / 计算型 / 测试替身皆可 |
| 稳定名 | 来源唯一定位名（`MessageSource#name()`），`i18n.sources` 以该名引用，日志与清单均以此名出现 |
| 单点命中 / 整包列举 | 前者：给定 `key + locale` 返回译文或明确返回 `null`（无译文），空串是合法命中；后者：给定 `locale` 返回全部 `key → 译文`，`null` 表示不支持 |
| 语言包 bundle | `localeName` + `dir` + 有序 `messages`（`locale` 由调用方自己持有） |
| 回退链 | `按 locale 逐来源 → 默认 locale 逐来源 → 返回 key 原文`，唯一且不可配 |
| 上下文 / 生效 Locale | 前者：当前线程绑定的已规范化 tag，Web 入口绑定、`finally` 清理；后者：一次调用的最终 locale，`显式 > 上下文 > i18n.defaultLocale` |
| 档位 `FormatStyle` | 日期类输出四档（JDK `java.time.format.FormatStyle`，`null` 按 MEDIUM），与 `DateFormat` 四常量一一对应 |
| 薄门面 | 格式化入口只把生效 Locale 交给 JDK，不持有任何格式规则数据 |

## 3. 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | 公共类型精确 **6** 个：根包 **4**（`I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle`）；`web` 包 **1**（`I18nHandler`）；`aifei` 包 **1**（`I18nPlugin`）。不得增删改名，变更须先改 §4 |
| 2 | 公共签名零第三方、零框架类型：`cn.aifei.*` 只允许出现在 `web`（`core.*`）与 `aifei`（`util.Prop` / `plugin.Plugin`）包；`cn.aifei.enjoy.*` 只允许 `enjoy/directive/`；`cn.aifei.log.*` 只允许 `I18nEngine` / `Locales` / `PropertiesSource`；`cn.aifei.db.*` 只允许 `DbSource` 方法体内全限定名 |
| 3 | 零第三方 compile 依赖：pom 声明 5 条依赖，范围均为 `provided` / `test`（清单与用途见 §11）；无日志绑定、无 `java.sql` 依赖、无缓存客户端依赖 |
| 4 | 每类规则只有一个定义点（§5.2），实现类不得复制 |
| 5 | Java 8 语法与 API 双约束；主 JAR class major = 52 |
| 6 | 无 SPI、无 `ServiceLoader`、无 `META-INF/services`；来源扩展走显式注册（§8.4） |
| 7 | locale 的**公共类型统一为 `java.util.Locale`**；String 入参只允许 `I18nKit.localeOf(String)` 一个解析器（BCP 47 串只出现在内部链路与来源接口） |

第 1、2、4、5、6 条由 §10 门禁强制，不得放宽或绕过。**计数口径**（供门禁复用）：「根包公共类型」指 `src/main/java/cn/hg/aifei/i18n/` **直接子级** `.java` 文件（不含子包）；反射断言为 `target/classes` 下顶层 public 类型（过滤含 `$` 的嵌套类，只计根包 / `web` / `aifei` 三包）集合精确等于这 6 个全限定名。

## 4. 公共 API 契约

根包 `cn.hg.aifei.i18n`、子包 `.web`、`.aifei` 共 6 个公共类型。下列签名逐字为准（`static` 与否、返回类型均不得改动）；`//` 后为契约要点，不属于签名。

> **形参名纪律**：所有公共入口与内部规则类的 locale 形参名一律为 `locale`，语种串形参一律为 `languageTag`；其余形参名固定为 `key` / `args` / `value` / `amount` / `ratio` / `currencyCode` / `zone` / `style` / `messages` / `acceptLanguage` / `source` / `prop`。

```java
// ── 根包 I18nKit（有状态门面，final；零实例字段，全部方法转发 internal.I18nEngine / Locales）
public final class I18nKit {
    public static String message(String key, Object... args);                      // 生效 locale；未命中返回 key 原文
    public static String message(Locale locale, String key, Object... args);       // 显式 locale；null/ROOT = 未提供
    public static LanguageBundle bundle(Locale locale);                            // 整包导出；locale 必填（null/ROOT/非法 → IAE）
    public static Locale locale();                                                 // 当前生效 locale，永不为 null
    public static String dir();                                                    // 当前生效 locale 的方向：ltr / rtl
    public static Locale localeOf(String languageTag);                             // 外部语种串 → Locale；空白/非法/und → null；不抛、不看白名单、不读写上下文、不依赖装配
    public static void refresh();                                                  // 清模块缓存并逐个刷新来源；幂等
}

// ── 根包 FormatKit（有状态门面，final；恰 5 个方法，无其它重载）
public final class FormatKit {
    public static String formatNumber(Locale locale, Number value);
    public static String formatPercent(Locale locale, Number ratio);
    public static String formatCurrency(Locale locale, Number amount, String currencyCode);
    public static String formatDate(Locale locale, Date value, FormatStyle style);              // style null = MEDIUM
    public static String formatDateTime(Locale locale, Date value, TimeZone zone, FormatStyle style);
}

// ── 根包 MessageSource（来源扩展点接口；get 为 key 在前，与 I18nKit 的 locale 首参相反；实现方应无状态或自行保证线程安全）
public interface MessageSource {
    String name();                                                                 // 稳定名，非空且应用内唯一；保留 properties / db
    String get(String key, String locale);                                         // locale 已规范化；空串=命中，null=无译文
    default Map<String, String> list(String locale) { return null; }               // 选修：null = 不支持整包列举
    default void refresh() { }                                                     // 选修：默认无操作
}

// ── 根包 LanguageBundle（不可变值对象，final；of(Locale, Map) 是唯一构造入口）
public final class LanguageBundle {
    public static LanguageBundle of(Locale locale, Map<String, String> messages);  // 语言名与方向由 JDK 派生，messages 深拷贝并按 key 升序
    public String localeName();                                                    // JDK Locale#getDisplayName(该 Locale)，禁译名表
    public String dir();                                                           // ltr / rtl，唯一来源 Locales#dir
    public Map<String, String> messages();                                         // 不可变有序；value 恒 String、含 {n} 原文
}

// ── web 包 I18nHandler（接入处理器；extends cn.aifei.core.Handler，必须第一个 addHandler）
public class I18nHandler<I extends Input, O extends Output> extends Handler<I, O> {
    public I18nHandler(Function<I, String> acceptLanguage);                        // null 等价不提取 → 落 default
    @Override
    public void handle(String path, I input, O output) throws Exception;
}

// ── aifei 包 I18nPlugin（装配插件；implements cn.aifei.plugin.Plugin）
public class I18nPlugin implements Plugin {
    public I18nPlugin(Prop prop);                                                  // null → IllegalArgumentException
    public I18nPlugin addSource(MessageSource source);                             // null → IAE；已 start → IllegalStateException
    @Override
    public void start();                                                           // 无 throws（失败为未受检异常）
    @Override
    public void stop();
}
```

**签名与行尾注释未覆盖的契约**：

- `I18nKit`：`final` + 私有构造、零实例字段、纯转发零规则复制；未装配 / 已停止 → `IllegalStateException`（不静默返回 `null`）。`locale` 为 `null` 或 `Locale.ROOT` = 未提供（走三级优先级：显式 > 请求上下文 > `i18n.defaultLocale`）；`key` 必填非空白，`|` 是普通字符、按整串查询。`localeOf` 契约：入参 `null` 或 `trim()` 后为空 → `null`；否则 `_` → `-` 后走 `Locale.Builder#setLanguageTag` 严格校验，非法或规范化后语言部分为空（`und` / `und-US`）→ `null`；其余返回规范化后的 `Locale`；**永不抛异常、永不返回 `Locale.ROOT`**；纯静态，不看 `i18n.locales` 白名单、不读不写请求上下文、不依赖 `I18nPlugin` 装配。`bundle` 显式 locale 必填、不受上下文影响，不可列举 / 故障来源跳过 + WARN。`refresh()` 先清缓存再逐来源 `refresh()`（单个来源故障 WARN 后继续）。
- `FormatKit`：全部 locale 首参，`locale` 可 `null` / `Locale.ROOT`（= 未提供，走三级优先级）。**维度正交**：币种、时区是独立参数，不从 locale 反推；**`style = null` → MEDIUM**（硬编码契约，不占配置键）。规则数据全部由 JDK `NumberFormat` / `DateFormat` / `Currency` 提供，模块零自建。非法入参一律 `IllegalArgumentException`：`value` / `ratio` / `amount` / `currencyCode` / `zone` 为 `null`（消息逐字表见 §7.2）；非法币种由 `Currency.getInstance` 抛出、**透传不包装**；非法时区经 `ZoneId.of` 校验后转 IAE。小数位取自 `Currency#getDefaultFractionDigits()`（负值时不设，沿用 JDK 默认）。
- `MessageSource`：`name()` 重名在启动期失败；`get` 返回译文（**空串=命中**）、`null`=无译文、抛运行时异常=本次无译文 + WARN；`list` 返回 `key → 原文`（`{n}` 不替换），`null`=不支持（导出跳过 + WARN），顺序不影响导出；`refresh()` 由 `I18nKit.refresh()` 逐个触发。
- `LanguageBundle`：唯一构造入口 `of(Locale, Map)`，`locale` 或 `messages` 为 `null` → IAE；`messages` 深拷贝为按 `String` 自然序排列的不可变映射；模块不序列化 JSON，四字段由消费方拼装（`locale` 用调用方的 `toLanguageTag()`）。
- `web.I18nHandler`：`handle` 执行序 ① 经取值器取原始语种声明（取值器异常吞掉 → 视为未提供）；② `raw` 非空时调 `Locales.parseAcceptLanguage(raw, I18nEngine.current().config().locales())` 取首个合法且受白名单接受的语种并 `Locales.bind`；③ 透传下游；④ **finally `Locales.clear()`**。下游异常原样传播，finally 照常清理。`raw` 为空或解析不出时不访问引擎，未装配也能透传；`raw` 非空且引擎未装配时抛 `IllegalStateException`（与 `I18nKit` 未装配同口径）。**框架类型例外**：暴露 `cn.aifei.core.Handler` / `Input` / `Output`，属已声明的公共面框架类型例外（见 §3 与模块 `AGENTS.md`）。
- `aifei.I18nPlugin`：构造期只持 `Prop` 引用与来源列表，不解析、不校验、不建实例；`addSource` 按调用顺序累积，稳定名重复在 `start()` 统一报错、不在 add 时报错。`start()`：① `I18nConfig.parse(prop.getProperties())`（3 键校验）；② `SourceResolver.resolve(config, explicitSources)`（按 `i18n.sources` 顺序解析稳定名 → 实例，未注册 / 重名 → `IllegalStateException`）；③ `I18nEngine.install(engine)`；④ `started = true`，失败时 `I18nEngine.clear()` 后原样抛出，防半装配。`stop()`：`I18nEngine.clear()` → `started = false`，不清来源列表，重复 stop / start 均无副作用（已启动时 `start()` 直接返回）。

## 5. 内部结构

### 5.1 包结构与依赖方向

```text
cn.hg.aifei.i18n                 根包：4 公共类型（门面 + 扩展点 + 值对象）
cn.hg.aifei.i18n.web             接入包：1 公共类型（I18nHandler）
cn.hg.aifei.i18n.aifei           装配包：1 公共类型（I18nPlugin，唯一 Prop/Plugin）
cn.hg.aifei.i18n.internal        非承诺实现（Locales / I18nConfig / SourceResolver / MessageCache / I18nEngine）
cn.hg.aifei.i18n.defaultsource   2 默认来源（PropertiesSource / DbSource）
cn.hg.aifei.i18n.enjoy.directive 1 条 Enjoy 指令（I18nDirective，非承诺实现）

依赖方向（门禁强制）：
  aifei.I18nPlugin       ──→ internal ──→ 根包（+ defaultsource.PropertiesSource.NAME / DbSource.NAME）
  web.I18nHandler        ──→ 根包类型无关，仅 internal.I18nEngine + internal.Locales + 根包 config
  enjoy.directive.I18nDirective ──→ 根包 I18nKit + internal.Locales
  defaultsource.PropertiesSource ──→ 根包 MessageSource +（方法体内）cn.aifei.log.Log
  defaultsource.DbSource ──→ 根包 MessageSource +（方法体内）cn.aifei.db.core.Db / Row
  internal.Locales / I18nEngine  ──→ 根包 +（方法体内）cn.aifei.log.Log

禁止：主源码 import 第三方包；根包 / internal / enjoy import cn.aifei.*（已声明例外除外）；
      web 包仅允许 cn.aifei.core.*；主源码不得 import java.sql.*（测试侧 JDBC 例外）；任何文件用 ServiceLoader；
      任何非 Locales 类出现 setLanguageTag / ComponentOrientation / parseAcceptLanguage；
      主源码任何位置出现 forLanguageTag。
```

**无 Spi / 反射装载**：来源要么是保留名（`properties` / `db`），要么由 `I18nPlugin#addSource` 显式注册；未在 `i18n.sources` 声明的默认来源不实例化。

### 5.2 各类型职责（★ = 唯一定义点，实现类不得复制）

| 类型 | 职责 |
| --- | --- |
| `internal.I18nConfig` | **★ 3 配置键名 / 默认值 / 解析 / 校验 / 非法消息**：`defaultLocale()`（必填）/ `locales()`（可空 = 不设白名单）/ `sources()`（默认 `["properties"]`）；`parse(Properties)` 失败抛 `IllegalStateException` |
| `internal.Locales` | **★ locale 规则全集**：`normalize(String)` 严格校验（非法抛 IAE）；`tryNormalize(String)` 容错（空白 / 非法 / 语言为空 → `null`，唯一实现供 `I18nKit.localeOf` 转发）；`tagOf(Locale)`（`null` / `ROOT` → `null`）；`toLocale(String)`（解析不出返回 `Locale.ROOT`）；`resolve(explicit, context, defaultLocale)` 三级解析；`bind` / `context` / `clear`（ThreadLocal 唯一持有点）；`parseAcceptLanguage(raw, whitelist)`（首个合法且受白名单接受）；`dir(Locale)`（只走 `ComponentOrientation`，能力不可用降级 `ltr` + WARN） |
| `internal.SourceResolver` | **★ 稳定名注册与解析**：`resolve(config, explicitSources)`；内置 `properties` / `db` 按名惰性构造，显式来源按稳定名并入；**★ 两个保留稳定名的唯一定义点在各自来源类的 `NAME` 常量**（此处只引用） |
| `internal.MessageCache` | **★ 缓存键拼装（`locale + '\u0001' + key`）+ TTL 判定 + 全清**：`get(locale, key, loader)` / `clear()`；空串命中与 `null` 未命中哨兵分别缓存 |
| `internal.I18nEngine` | **★ 运行期引擎与当前引擎持有**：静态 `install` / `current()`（未装配抛 `IllegalStateException`）/ `clear()`；只读访问器 `config()`（`web.I18nHandler` 取 `locales()` 白名单）与 `sources()`（按叠加顺序，测试可观测入口）；实例 `effectiveTag(Locale)`、`message(Locale, key, args)`（★ `key` 非空校验 + 回退链 + 插值）、`bundle(Locale)`（★ 整包合并与 `TreeMap` 排序）、`refresh()`；**★ 缓存 TTL 常量 `CACHE_TTL_MILLIS = 60000L`**；`fallback`（生效 locale 逐来源 → 默认 locale 逐来源 → DEBUG）/ `lookup`（单轮逐来源 + 故障 WARN）/ `interpolate` + `strictIndex`（★ 纯 `{n}` 插值）/ 日志 WARN + 异常隔离 |
| `FormatKit`（根包门面） | **★ 格式化薄封装**：5 个 locale 首参方法 + 私有 `effective(Locale)`（经引擎 `effectiveTag`）+ 私有 `styleOrDefault`（`null` → `MEDIUM` 唯一归一点）+ 私有 `toJdkStyle`（JDK `DateFormat` 常量唯一映射点）+ 参数校验 + 小数位取自 `Currency` |
| `LanguageBundle`（根包值对象） | **★ 语言名 / 方向派生**：`of` 内取 `locale.getDisplayName(locale)` 与 `Locales.dir(locale)`，`messages` 拷贝为 `TreeMap` 不可变映射 |
| `defaultsource.PropertiesSource` | classpath 多文件语言包按 locale 精确拼资源名 + 按需载入 + 内存缓存（`name=properties`）：`i18n.properties` 承载默认语言文案，`i18n_<locale>.properties`（`-` 换 `_`）为各语种、默认语言同名 key 以后者为准；资源缺失 → 空映射不 WARN，IOException → WARN 并按已读内容降级；不覆写 `refresh()`（改值须重启） |
| `defaultsource.DbSource` | `db`：只读、参数化 SQL、不执行 DDL；`cn.aifei.db.core.Db` / `Row` 只在方法体内全限定名引用；单点与整包列举均可 |
| `aifei.I18nPlugin` | 装配入口：解析配置、解析来源、装引擎、失败回滚（清引擎）、幂等 |
| `web.I18nHandler` | Web 入口绑定：取值器取原始声明 → `Locales.parseAcceptLanguage` → `Locales.bind` → 透传 → `finally` 清理 |
| `enjoy.directive.I18nDirective` | `#i18n(key, [locale=], args...)` 指令：具名参数 `locale=` 位置无关、重复 IAE；位置参数首位为 `key`、其余为 `args`；分发到 `I18nKit.message(locale, key, args)` |

跨类型的唯一定义点：**异常消息措辞** = §7.2 逐字表（各抛出点按表实现，不各写措辞）；**日志获取** = `Log.get(本类.class)`（禁 static / `System.err`），落点为 `I18nEngine` / `Locales` / `PropertiesSource` 三处；**空白 locale = 未提供** = `Locales#tagOf` + `#resolve`，入口层不得各自判空白。

## 6. 配置键（`i18n.*`，恰好 3 键）

`internal.I18nConfig` 是这些字面量的唯一定义点，其余类一律引用常量。**无启用开关、无第四键**；TTL 固定 60000 毫秒（`I18nEngine.CACHE_TTL_MILLIS`），档位 MEDIUM 硬编码，均不占配置键。

| # | 键名 | 类型 | 必填 / 默认 | 语义 | 非法值 → 启动失败（`IllegalStateException`） |
| --- | --- | --- | --- | --- | --- |
| 1 | `i18n.defaultLocale` | BCP 47 串 | **必填** | 回退链终点；无显式 / 上下文时的生效语种 | 缺失 / 非法 → 启动失败（逐字消息见 §7.2） |
| 2 | `i18n.locales` | 逗号分隔列表 | 可选；空 = 不设白名单 | 请求语言匹配白名单（仅 `I18nHandler` 使用） | 任一片段非法 → 启动失败（逐字消息见 §7.2） |
| 3 | `i18n.sources` | 逗号分隔稳定名 | 可选；默认 `properties` | 顺序 = 叠加与回退顺序 | 未注册名 → 启动失败（逐字消息见 §7.2） |

`i18n.locales` 仅用于请求过滤，**不阻断显式 locale 的整包导出**，也不影响 `I18nKit.localeOf` 的解析结果。装载位置：`I18nPlugin#start()` 内 `prop.getProperties()` → `I18nConfig.parse(Properties)`（`internal` 不得 import `Prop`）。

## 7. 行为契约与异常语义

### 7.1 行为契约速查

- **回退链固定**：`按生效 locale 逐来源 → 默认 locale 逐来源 → 未命中`，无 strict 模式；**空串是命中**（来源返回 `""` 视为命中，不回退）。
- **`key` 无魔法**：`key` 就是 `key`，`|` 是普通字符、按整串查询；唯一约束是 `null` / 空白 → IAE。
- **命中 / 未命中**：命中译文 → `interpolate(译文, args)`；否则返回 `key` 原文、**不做插值**；未命中记 DEBUG（含 `key` 与生效 `locale`）。
- **插值口径**：只把严格 `{十进制数字}`（无前导零，或恰为 `0`）替换为 `String.valueOf(args[n])`。单趟扫描，花括号不是转义语法：`{{0}}` → `{Bob}`（内层照常替换）；缺参、`{00}` / `{ 0 }` / `{0,number}` / `{name}` / 未闭合一律原样保留、不抛；单引号不转义（`don't` 输出 `don't`）；`args[n]` 为 `null` 输出字面量 `null`；序号超过 `int` 范围按缺参处理。
- **来源故障不中断**：来源抛运行时异常 = 该来源本次无译文，继续回退 + WARN（含稳定名）；全部故障仍返回 `key` 原文。**叠加顺序**：`i18n.sources` 声明顺序，先命中先返回，默认来源无特权。**Locale 优先级**：显式 > 请求上下文 > `i18n.defaultLocale`，格式化与 `I18nKit.locale()` 复用同一实现；**规范化先于一切**（任何 locale 入参先规范化，再参与匹配 / 缓存 key / 导出字段）。
- **语种声明解析**：`parseAcceptLanguage` 按 `,` 分段、去掉 `;` 后的 q 权重，逐段 `tryNormalize`；跳过非法段；白名单为空则接受首个合法段；全不合法返回 `null`（= 未提供）。
- **`localeOf` 宽松仅指错误处理**：语法口径与 `i18n.locales` 白名单校验、`i18n.defaultLocale`、模板 `locale=` 完全一致（同一条 `Locales.tryNormalize`），区别只在失败返回 `null` 而不抛。
- **Web 绑定 + finally 清理**：`I18nHandler` 第一个 addHandler；异常路径仍清理；同线程两次请求不串语言。**导出独立**：`bundle(locale)` 显式 locale 必填、不受上下文影响；value 恒为原文含 `{n}`；不可列举 / 故障来源跳过 + WARN；**不补齐缺译**。
- **一致性**：单条取文案与整包导出对可列举来源覆盖的 key 取同一来源同一值；仅存于不可列举来源的 key 不在整包中（合法例外）。**缓存**：按 `locale + key` 懒加载、TTL 60 秒内命中、到期回源；`refresh()` 全清；空串命中与未命中哨兵都缓存；`properties` 改值须重启。

**空值口径（一张表定死）**

| 入参 | `null` | 空白 / `Locale.ROOT` | 元素为 `null` |
| --- | --- | --- | --- |
| `locale`（`message` / `FormatKit`） | 未提供 → 三级优先级、不抛 | `Locale.ROOT` 同 `null`（`Locale` 无「空白」形态） | — |
| `locale`（`bundle`） | **IAE** | `Locale.ROOT` 同 `null`，**IAE** | — |
| `languageTag`（`localeOf`） | 返回 `null`（未提供） | 空白串 / 非法 / `und` → 返回 `null` | — |
| `key` | **IAE**（`key 不能为空`） | 空白串 **IAE** | — |
| `args` | 等价无参数 | 长度 0 等价无参数 | 该位置输出字面量 `null` |
| 格式化 `value` / `ratio` / `amount` / `currencyCode` / `zone` | **IAE**（消息见 §7.2） | — | — |
| `style` | → `FormatStyle.MEDIUM` | — | — |
| `LanguageBundle.of` 的 `locale` / `messages` | **IAE** | — | — |
| 模板 `locale=` | 未给 / `null` / 空白 → 未提供（走生效 locale） | 同左 | 右值非字符串 → `String.valueOf` |

> `message(null, key)` 这类写法在两个同名重载间**编译期歧义**（`null` 可赋给 `String` 也可赋给 `Locale`），不可用；「未提供 locale」请直接省略首参，写 `message(key)`。

**日志分级（不得混用）**

| 场景 | 级别 | 必须携带 |
| --- | --- | --- |
| 回退链全部未命中 | DEBUG | `key` + 生效 `locale` |
| 某来源运行期抛异常 / `refresh()` 单来源故障 | WARN | 来源稳定名 |
| 整包导出跳过不可列举 / 列举失败来源 | WARN | 来源稳定名 |
| `dir` 判定能力不可用（降级 `ltr`） | WARN | `locale` |
| `properties` 资源读取失败（降级为空 / 部分来源） | WARN | 资源名 + 原因 |
| 命中译文（含空串命中） | 无日志 | — |

### 7.2 消息逐字表（唯一措辞来源）

| 场景 | 消息（逐字） |
| --- | --- |
| `Locales.normalize` 非法（`bundle` 的 locale 为 `null` / `Locale.ROOT` / 非法，模板 `locale=` 非法，`i18n` 指令具名参数非法） | `locale 非法: <原值>（不是合法 BCP 47）` |
| `I18nEngine#message` 的 `key` 为 `null` / 空白（含 `#i18n` 指令转发） | `key 不能为空` |
| 格式化 null 值 / 币种 / 时区 | `值不能为 null` / `币种代码不能为 null` / `时区不能为 null`（**无「档位不能为 null」**） |
| 非法币种 / 非法时区 | 非法币种由 `Currency.getInstance` 抛出、透传不包装（措辞以 JDK 为准）/ `时区非法: <原值>` |
| `new I18nPlugin(null)` / `addSource(null)` | `prop can not be null` / `source can not be null` |
| `addSource(...)` 在 `I18nPlugin#start()` 之后调用 | `i18n 已启动，不能再注册来源` |
| `LanguageBundle.of` 参数 null | `locale 不能为 null` / `messages 不能为 null` |
| 缺失 `defaultLocale` | `缺少必填配置项 i18n.defaultLocale` |
| `i18n.defaultLocale` 非法 | `配置项 i18n.defaultLocale 非法: <原值>（不是合法 BCP 47）` |
| `i18n.locales` 含非法片段 | `配置项 i18n.locales 非法: <原值>（含非法 BCP 47 片段）` |
| 来源重名 / 来源未注册 | `来源稳定名重复: <稳定名>` / `来源未注册: <稳定名>` |
| 未装配或已停止时调用门面 / `I18nHandler` 解析非空声明 | `i18n 未装配或已停止，请先注册 I18nPlugin` |
| `#i18n` 具名参数 `locale` 重复 | `i18n 指令具名参数 locale 重复` |

`<原值>` / `<稳定名>` 为运行时占位，不回显连接串等敏感配置。

## 8. 使用链路

### 8.1 服务层取文案

用法示例见 README「常用用法」。模板内取文案见 §9；测试以真实 Enjoy 引擎渲染内存模板断言，不引入外部依赖、不联网。

### 8.2 Web 入口装配

`I18nHandler` **必须第一个 addHandler**，`I18nPlugin` 随后注册：

```java
settings.addHandler(new I18nHandler<InputImpl, OutputImpl>(
        input -> input.getStr("lang") != null ? input.getStr("lang") : input.getHeader("Accept-Language")));
plugins.add(new I18nPlugin(prop));
```

请求 `GET /order/page?lang=ja-JP` → 取值器取 `ja-JP` → `parseAcceptLanguage` → `"ja-JP"` → `Locales.bind` → 下游 `I18nKit.message(key)` / `I18nKit.locale()`（无显式 locale → 读上下文）→ `finally Locales.clear()`。请求语言完全由消费方取值器决定，模块只认字符串并按统一规则解析与过滤。

### 8.3 语言包下发与 `db` 建表

下发示例与四字段 JSON 契约见 README「整包下发」。`db` 来源表结构固定（模块只读，DDL 由消费方执行，建表 SQL 见 README「后台改文案后立即生效」）：表 `i18n_message`，列 `locale` `VARCHAR(32)` / `msg_key` `VARCHAR(255)` / `content` `VARCHAR(4096)`，主键 `(locale, msg_key)`；查询 `SELECT content FROM i18n_message WHERE locale=? AND msg_key=?`（参数化），列举 `SELECT msg_key, content FROM i18n_message WHERE locale=?`。表名 / 列名固定为契约，变更属破坏性。

### 8.4 来源扩展接入

实现 `MessageSource`（稳定名不与 `properties` / `db` 及其它已注册名重复，`get` 返回译文或 `null`，按需覆写 `list` / `refresh`）→ `plugins.add(new I18nPlugin(prop).addSource(new MySource()))` → 在 `i18n.sources` 按需要的顺序声明稳定名（如 `i18n.sources=mySource,properties`）。模块源码与 pom 零改动；`list()` 返回 `null` 时整包导出跳过该来源并记 WARN。

### 8.5 跨 JDK / provider 断言口径

涉及 JDK 输出字面量的断言只断言跨 provider 稳定的性质：**数值**分隔符随 locale（`de-DE` 千位 `.`、小数 `,`；`en-US` 相反）；**货币**不写死符号字符，断言「USD / CNY 输出互不相等 + 各含本币种可辨识符号」「JPY 0 位小数」「同币种 `zh-CN` 与 `en-US` 输出不同」；**日期**不比对完整串，以月份名为锚点断言相对「日」的位置，时区正交断言「同刻不同区输出不同」；**百分比**断言两 locale 写法不等价且 `0.85` 等价 `85%` 语义。README 推荐 `-Djava.locale.providers=CLDR` 统一行为（Java 8 默认 JRE，Java 9+ 默认 CLDR）。

## 9. Enjoy 模板指令

### 9.1 结构与选型

```text
enjoy/directive/（非承诺实现，不计入公共面 6 类型；指令类 public 供注册）
└─ I18nDirective   #i18n(key, [locale=], args...)
```

| 项 | 口径 |
| --- | --- |
| 模板引擎 | 复用 `aifei:1.1.2` 已内含的 `cn.aifei:aifei-enjoy`，**零新增依赖坐标** |
| 指令基类 / 注册 | `cn.aifei.enjoy.Directive extends Stat`；`engine.addDirective("i18n", I18nDirective.class, true)`，消费方一次注册 |
| 具名参数取值 | `Assign.getRight().eval(scope)`；**禁用** `Assign.eval(scope)`（后者写 scope，污染页面作用域） |
| 分发入口 | `I18nKit.message(locale, key, args)`：回退、规范化、插值零复制 |
| Enjoy 类型边界 | `Directive` / `Stat` / `Expr` / `Assign` / `Scope` / `Writer` / `Env` / `ExprList` 只出现在 `enjoy/directive/`，公共签名零 Enjoy 类型 |

### 9.2 指令契约

| 指令 | 用法 | 语义 |
| --- | --- | --- |
| `#i18n(...)` | `#i18n('hello', 'Bob')` / `#i18n('hello', locale='ar-SA', 'Bob')` | 取文案；`locale=` 是唯一具名参数、**位置无关**；其余按书写顺序：首个为 `key`、其后为 `args` |

- **位置参数恒为 `key, args...`**：第 2 个位置永远是 `args[0]`。
- **语言取值优先级**：局部 `locale=`（非空）> 生效 locale（请求绑定 → `i18n.defaultLocale`）。局部覆盖只影响该条文案、不改请求上下文。
- **`locale=` 空白 = 未提供**，走生效 locale，不抛；非空非法 → IAE（§7.2）。
- 无页面级语言 / 方向指令：页面级切换语言由整页请求重新绑定（§8.2），模板用 `#(lang)` / `#(dir)` 输出服务层放进模型的值。
- 位置参数中的字符串字面量 `"locale='x'"` 是普通参数，不会被误判为具名参数；未识别具名参数按位置参数处理。
- 缺 `key`（无位置参数或首个求值为空）→ IAE `key 不能为空`（复用 §7.2）。

### 9.3 解析与分发

分两期，实现在 `I18nDirective`。**解析期**（`setExprList`）只做结构化、不求值 —— 抽出 `locale=` 具名赋值节点（同名重复 → IAE `i18n 指令具名参数 locale 重复`），其余按书写顺序保留为位置参数。**渲染期**（`exec`）按序求值：`locale` 由具名节点 `getRight().eval(scope)` 转字符串后交 `Locales.normalize`（空白 / `null` 视为未提供），位置参数首个为 `key`、其后为 `args`，最终调用 `I18nKit.message(locale, key, args)`。

### 9.4 门禁例外与指令层消息

`ArchitectureBoundaryTest#frameworkScopeRules` 为白名单制，`cn.aifei.enjoy.*` 仅允许出现在 `enjoy/directive/`（常量 `DIRECTIVE_PACKAGE`）；其余门禁规则与常量不放宽。

| 场景 | 消息（逐字） |
| --- | --- |
| `#i18n` 具名参数 `locale` 重复 | `i18n 指令具名参数 locale 重复` |
| `#i18n` 缺 key | `key 不能为空`（复用 §7.2） |
| `#i18n` 的 `locale=` 非空非法 | `locale 非法: <原值>（不是合法 BCP 47）`（复用 §7.2） |

### 9.5 `aifei-i18n-demo` 示例工程

`aifei-i18n-demo/`（独立 pom，`io.github.gollyhu:aifei-i18n-demo:1.0.0-SNAPSHOT`，示例工程不发布）：`DemoApp` / `DemoAppConfig`（`PropKit.use` → `I18nPlugin` → `I18nHandler` 读 `lang` 或请求头 → `IoHandler`）+ `arch/`（In / InParser / IoHandler / IoDispatcher / Out / OutCode / ContentType / TargetFactory）+ `console/`（零日志绑定）+ `db/I18nDbSeed`（db 来源演示数据）+ `service/`（`I18nDemoService` 的 `@Path` page / bundle / rtl / money / header / editable / save，`RootPageService`）；资源为 `app-config.txt` + `i18n.properties` + `i18n_{en_US,ja_JP,ar_SA}.properties`，页面为 `view/i18n/{index,rtl}.html` + `assets/{css,js}`。

- 依赖（以 demo `pom.xml` 为准）：`cn.aifei:aifei`、`aifei-enjoy`、`aifei-json`、`aifei-undertow`、`aifei-db`（compile）+ `io.github.gollyhu:aifei-i18n` + `io.undertow:undertow-core:2.2.39.Final` + `com.h2database:h2`（compile）；JSON 由 `cn.aifei.json.Json` 拼装。端口 **18170**，语言包为 classpath 本地资源，URL 仅回环地址。
- `IoHandler` 构造引擎后调用一次 `engine.addDirective("i18n", I18nDirective.class, true)` 注册 `#i18n` 指令；请求语言由 `DemoAppConfig` 的 `I18nHandler` 从 `?lang=` 与 `Accept-Language` 绑定，端点内一律读 `I18nKit.locale()`；模板用 `#(lang)` / `#(dir)` 输出模型值。demo 是应用工程，不受库门禁约束。

## 10. 架构门禁（8 例 + 1）

机制：`Files.walk(Paths.get("src/main/java"))` 收集 `.java`，按**源码文本**断言（`stripComments` 五态状态机剥离注释，避免注释误报）；反射部分读 `target/classes`。**必须在 `aifei-i18n/` 根目录执行**（surefire `workingDirectory=${project.basedir}` 保证）。异常消息须列出违规文件与违规内容。

| 例（`ArchitectureBoundaryTest` 方法） | 判定口径 |
| --- | --- |
| ① `noThirdPartyReference` | 每条 `import` 的 FQN 须以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.i18n.` 开头（零第三方） |
| ② `frameworkScopeRules` | `cn.aifei.util.Prop` / `plugin.Plugin` 仅 `aifei` 包；`cn.aifei.core.*` 仅 `web` 包；`cn.aifei.log.*` 仅 `I18nEngine` / `Locales` / `PropertiesSource`；`cn.aifei.enjoy.*` 仅 `enjoy/directive/`；`cn.aifei.db.` 仅 `DbSource`；其余 `cn.aifei.*` 失败 |
| ③ `publicSurfaceExact` | 根包直接子文件精确 = 4、`web` = 1、`aifei` = 1（文件名集合相等）；`I18nKit` 公开静态方法精确为 7 个（`message` ×2 + `bundle` / `locale` / `dir` / `localeOf` / `refresh` 各 1）；反射口径 `target/classes` 顶层 public 类型集合精确为 6 个 FQN |
| ④ `noSqlOrServiceProvider` | 扫描 `src/main/java`：无 `import java.sql.`（测试侧 `src/test/java` 的 JDBC 建表 / 播种属已声明例外，不在扫描范围）；无 `ServiceLoader` / `META-INF/services` 文本且 `src/main/resources/META-INF/services` 目录不存在 |
| ⑤ `java8Compatibility` | 无 `List.of(` / `Map.of(` / `Set.of(` / `record ` / `var ` / 文本块 / `sealed ` |
| ⑥ `noSelfBuiltRuleData` | 无 `yyyy-MM-dd` / `#,##0` / `"US$"` / `"$"` / `"€"` 等模式串与货币符号字面量；`getDefaultFractionDigits(` 仅允许 `FormatKit` 且必须存在；无「语言码 → 方向」映射表 |
| ⑦ `ruleSingleDefinition` | `setLanguageTag(` / `ComponentOrientation` / `parseAcceptLanguage(` 仅 `internal/Locales.java`（`parseAcceptLanguage(` 另允许 `web/I18nHandler.java`）；主源码任何位置出现 `forLanguageTag` 即失败；`Locales.java` 必须存在 |
| ⑧ `testSourcesOfflineOnly` | 扫描 `src/test/java`：`http://` / `https://` 的 host 只能是 `127.0.0.1` / `localhost` |

`ClassFileVersionTest`：遍历 `target/classes`，读 magic `0xCAFEBABE` 后断言 major = 52（目录不存在则跳过，避免纯 IDE 环境误报）；`pom.xml` 的 `maven.compiler.source/target=1.8` 保证语法与字节码双约束。

门禁**不得为兼容错误用法而放宽**；新增例外必须先改本文再改门禁。

```bash
cd aifei-i18n
mvn clean verify                                                # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest,ClassFileVersionTest   # 仅跑双门禁（8+1 例）
mvn dependency:tree                                             # 5 条依赖，范围见 §11
```

## 11. 依赖与构建

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 框架内核：`Plugin` / `Prop`（仅 `aifei` 包）+ `core.Handler`/`Input`/`Output`（`web` 包）+ `log.Log`（三个日志落点）。不向下游传递，消费方自带 |
| `cn.aifei:aifei-enjoy:1.1.2` | `provided` | Enjoy 模板指令基类（仅 `enjoy/directive` 包）；随 `aifei` 自带，零新增坐标 |
| `cn.aifei:aifei-db:1.1.2` | `provided` | `db` 来源的 `cn.aifei.db.core.Db`/`Row`（仅 `DbSource` 方法体） |
| `junit:junit:4.13.2` | `test` | 单元测试 + 双门禁 |
| `com.h2database:h2:2.2.224` | `test` | `db` 真实集成测试（H2 内存库，默认关闭） |

零第三方 compile：无 slf4j / logback / log4j / jackson / 缓存客户端；日志只面向 `cn.aifei.log.Log`。pom 骨架：`maven-compiler-plugin`（source/target 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory=${project.basedir}`，门禁靠相对路径扫描；`db.integration` 开关默认关闭）。验证命令：`cd aifei-i18n && mvn clean verify`（0 failure / 0 error）。

## 极简设计取舍

- 公共面精确 6 类型、配置键恰好 3 个；取文案两个入口用首参类型区分是否指定语言，「未提供」用 `null` / `Locale.ROOT` 表达，不加 `locale(String)` 或 `dir(String)`；字符串解析只留 `localeOf(String)` 一个入口。
- 唯一回退链、三级优先级、`_` → `-` 归一、插值与整包排序集中定义在 `internal`，来源实现与门面只转发不复制规则。
- 格式化能力复用 JDK（`NumberFormat` / `DateFormat` / `Currency` / `ComponentOrientation`），不建任何 CLDR 数据表、模式串或方向表。
- 来源扩展点只有 `MessageSource`；不新增 SPI / 注册表 / 工厂；`I18nKit` / `FormatKit` 只是门面转发到内部引擎；默认来源收为两个（去掉需要外部缓存的来源）。
- 模板只保留 `#i18n` 一条指令，去掉页面级状态指令与调用点兜底参数：整页切语言统一走请求绑定，减少 ThreadLocal 生命周期与清理责任。
- 明确不做前端运行时、复数 / 性别 / 序数、URL 识别与热重载编排；`dir` 降级与缓存策略收敛为固定口径。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
