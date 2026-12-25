# aifei-i18n 设计文档

本文是 `aifei-i18n` 的设计事实来源：公共 API 逐字签名、内部结构与唯一定义点、配置键、行为与异常语义、架构门禁以本文为准。用法见 `README.md`，开发约束见 `AGENTS.md`，测试策略见 `docs/testing.md`。

**坐标**：`io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.i18n`；Java 8（语法与 API 双约束，class major 52）；零第三方 compile 依赖（8 条依赖的范围见 §11）。

## 1. 定位与边界

### 1.1 定位

框架与生态模块均无国际化构件，业务侧替代只有 JDK `ResourceBundle`（编译期打包、来源唯一、前端导出另建通道、Locale 无贯通口径）。模块只做四件事并冻结边界，其余以扩展点交给业务方：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | 后端按 `key + locale` 取单条文案，自带回退、缺译不 500 | `I18nKit#message` + `internal.FallbackChain` |
| 2 | 前端按 `locale` 取整包语言包（四字段、`messages` 稳定排序） | `I18nKit#bundle` + `internal.BundleExporter` |
| 3 | 文案来源开放扩展 + 3 个默认件（`properties` / `db` / `kv`）按序叠加 | `MessageSource` + `internal.SourceManager` + `defaultsource.*` |
| 4 | Locale 贯通：解析优先级唯一 + Web 入口绑定/finally 清理 + JDK 格式化 | `internal.LocaleResolver` + `web.I18nHandler` + `FormatKit` |

`aifei-cache` 是 `kv` 来源的可选依赖（`optional`，不向下游传递，缺失且已声明即启动失败）。模块对 `aifei-trace` 零代码依赖，仅沿用其「入口绑定 + `finally` 清理」形态。

### 1.2 不做清单

以下能力**不做**，且不得以自建规则数据的形式补回（见 §10 门禁⑪）：前端 i18n SDK 与语言包运行时（只交付四字段 JSON 契约）；翻译管理后台 / 审校 / 机器翻译；ICU 复数 / 性别 / 序数；多租户维度（用 key 前缀规避）；运行期建表与迁移（`db` 只读）；文案版本号与增量下发（整包全量）；格式化规则数据（模式串 / 货币符号表 / 方向表）；度量换算、反向解析（`NumberFormat.parse` 类宽松解析）、紧凑数字；自定义 pattern 透传；`Accept-Language` q 权重择优与语言级宽松匹配（`zh` ↔ `zh-CN`）；properties 热重载与 `ServiceLoader` 式来源发现。

## 2. 术语

| 术语 | 含义 |
| --- | --- |
| 文案 message | 一条可翻译文本，以 `key` 定位、以 `locale` 区分语种 |
| 来源 source | 提供文案的实体；存储型 / 快照型 / 代理型 / 计算型 / 测试替身皆可 |
| 稳定名 | 来源唯一定位名（`MessageSource#name()`），`i18n.sources` 以该名引用，日志与清单均以此名出现 |
| 单点命中 / 整包列举 | 前者：给定 `key + locale` 返回译文或明确返回 `null`（无译文），空串是合法命中；后者：给定 `locale` 返回全部 `key → 译文`，`null` 表示不支持 |
| 语言包 bundle | `locale` + `localeName` + `dir` + 有序 `messages` |
| 回退链 | `按 locale 逐来源 → 默认 locale 逐来源 → 返回 key 原文`，唯一且不可配 |
| 上下文 / 生效 Locale | 前者：当前线程绑定的已规范化 tag，Web 入口绑定、`finally` 清理；后者：一次调用的最终 locale，`显式 > 上下文 > Accept-Language > i18n.defaultLocale` |
| 档位 DateStyle | 日期类输出四档（SHORT/MEDIUM/LONG/FULL，默认 MEDIUM），与 JDK `DateFormat` 四常量一一对应 |
| 薄门面 | 格式化入口只把生效 Locale 交给 JDK，不持有任何格式规则数据 |

## 3. 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | 根包精确 **6** 个公共类型：`I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle` / `DateStyle` / `I18nException`；`web` 包 **2**：`I18nHandler` / `LocaleExtractor`；`aifei` 包 **1**：`I18nPlugin`。合计 **9**，不得增删改名，变更须先改 §4 |
| 2 | 公共签名零第三方、零框架类型：`cn.aifei.*` 只允许出现在 `web`（core）与 `aifei`（Prop/Plugin）包；`cn.hg.aifei.cache.*` 只允许出现在 `KvSource` 方法体 |
| 3 | 零第三方 compile 依赖：pom 声明 8 条依赖，范围均为 `provided` / `test`（清单与用途见 §11）；无日志绑定、无 `java.sql` 依赖 |
| 4 | 每类规则只有一个定义点（§5.2），实现类不得复制 |
| 5 | Java 8 语法与 API 双约束；主 JAR class major = 52 |
| 6 | 无 SPI、无 `ServiceLoader`、无 `META-INF/services`；来源扩展走显式注册（§8.4） |
| 7 | locale 的**公共类型统一为 `java.util.Locale`**（取文案、格式化、语言包一致）；BCP 47 串只出现在内部链路（来源接口 / 缓存键 / 上下文），公共面无 `String` locale——`LanguageBundle#locale` 亦为 `Locale`，由调用方 `toLanguageTag()` 落 JSON |

第 1、2、4、5、6 条由 §10 双门禁强制，不得放宽或绕过。**计数口径**（供门禁复用）：「根包公共类型」指 `src/main/java/cn/hg/aifei/i18n/` **直接子级** `.java` 文件（不含子包）；反射断言为 `target/classes` 下顶层 public 类型（过滤含 `$` 的嵌套类）集合精确等于这 9 个全限定名。

## 4. 公共 API 契约

根包 `cn.hg.aifei.i18n`、子包 `.web`、`.aifei` 共 9 个公共类型。下列签名逐字为准（`static` 与否、返回类型、异常声明均不得改动）；`//` 后为契约要点，不属于签名。

> **形参名纪律**：所有公共入口与内部规则类的 locale 形参名一律为 `locale`；其余形参名固定为 `key` / `defaultMessage` / `args` / `value` / `amount` / `ratio` / `currencyCode` / `zone` / `style`。

```java
// ── 根包 I18nKit（公共静态门面，final；全部方法经 internal.I18nHolder 取当前引擎）
public final class I18nKit {
    public static String message(String key, Object... args);                      // 无显式 locale，无兜底
    public static String message(Locale locale, String key, Object... args);       // 显式 locale，无兜底
    public static String messageOrDefault(String key, String defaultMessage, Object... args);
    public static String messageOrDefault(Locale locale, String key, String defaultMessage, Object... args);
    public static LanguageBundle bundle(Locale locale);                            // 整包导出，显式 locale 必填
    public static void refresh();                                                  // 全清缓存；properties 仍须重启
}

// ── 根包 FormatKit（公共静态门面，final；恰 7 个方法，无其它重载）
public final class FormatKit {
    public static String formatNumber(Locale locale, double value);
    public static String formatPercent(Locale locale, double ratio);
    public static String formatCurrency(Locale locale, double amount, String currencyCode);
    public static String formatDate(Locale locale, Date value, DateStyle style);
    public static String formatDate(Locale locale, Date value);                    // style 省略 = MEDIUM
    public static String formatDateTime(Locale locale, Date value, TimeZone zone, DateStyle style);
    public static String formatDateTime(Locale locale, Date value, TimeZone zone);
}

// ── 根包 MessageSource（来源扩展点接口；get 为 key 在前，与 I18nKit 的 locale 首参相反；实现方应无状态或自行保证线程安全）
public interface MessageSource {
    String name();                                                                 // 稳定名，非空且应用内唯一；保留 properties / db / kv
    String get(String key, String locale);                                         // locale 已规范化；空串=命中，null=无译文
    default Map<String, String> list(String locale) { return null; }                // 选修：null = 不支持整包列举
    default void refresh() { }                                                     // 选修：默认无操作
}

// ── 根包 LanguageBundle（公共不可变值对象，final；of(...) 是唯一构造入口）
public final class LanguageBundle {
    public static LanguageBundle of(Locale locale, String localeName, String dir,
                                    Map<String, String> messages);                 // messages 深拷贝为不可变有序 Map
    public Locale locale();                                                        // 规范化后的 Locale；落 JSON 用 toLanguageTag()
    public String localeName();                                                    // JDK Locale#getDisplayName(该 Locale)，禁译名表
    public String dir();                                                           // ltr / rtl，唯一来源 internal.LocaleMeta#dir
    public Map<String, String> messages();                                         // 不可变有序；value 恒 String、含 {n} 原文
}

// ── 根包 DateStyle（与 JDK DateFormat 四常量一一对应，映射定义点 FormatKit#toJdkStyle）
public enum DateStyle { SHORT, MEDIUM, LONG, FULL }

// ── 根包 I18nException（唯一未受检异常；仅用于启动期失败与未装配调用）
public final class I18nException extends RuntimeException {
    public I18nException(String message);
    public I18nException(String message, Throwable cause);
}

// ── web 包 I18nHandler（接入处理器；extends cn.aifei.core.Handler，必须第一个 addHandler）
public class I18nHandler<I extends Input, O extends Output> extends Handler<I, O> {
    public I18nHandler(LocaleExtractor<I> extractor);                              // null 等价不提取 → 落 default
    @Override
    public void handle(String path, I input, O output) throws Exception;
}

// ── web 包 LocaleExtractor（函数式接口；只取原始 Accept-Language 头，无法提取返回 null）
@FunctionalInterface
public interface LocaleExtractor<I extends Input> {
    String acceptLanguage(I input);
}

// ── aifei 包 I18nPlugin（装配插件；implements cn.aifei.plugin.Plugin）
public class I18nPlugin implements Plugin {
    public I18nPlugin(Prop prop);                                                  // null → IllegalArgumentException
    public I18nPlugin addSource(MessageSource source);                             // null → IAE；已 start → I18nException
    @Override
    public void start();                                                           // 无 throws（I18nException 未受检）
    @Override
    public void stop();
}
```

**签名与行尾注释未覆盖的契约**：

- `I18nKit`：`final` + 私有构造、零实例字段、纯转发零规则复制；未装配 / 已停止 → `I18nException`（不静默返回 `null`）；底层只读、缓存层内部并发安全。**四个入口按两个维度正交组合**：有无显式 locale（首参 `Locale` / 省略）× 有无兜底文案（`message` / `messageOrDefault`），两维度分别由参数类型与方法名区分，不依赖参数个数或 `null` 占位。`locale` 为 `null` 或 `Locale.ROOT` = 未提供（走四级优先级），其余取 `toLanguageTag()` 后严格规范化；`key` 必填非空白，`|` 是普通字符、按整串查询；`args` 为 `null` / 空数组等价无参数；三分支见 §7.1。`bundle` 不受上下文影响、显式 locale 必填（`null` / `ROOT` / 非法 → IAE），不可列举来源跳过 + WARN，`dir` 不可用降级 `ltr` + WARN。
- `FormatKit`：全部 locale 首参，`locale` 可 `null` / `Locale.ROOT`（= 未提供，走四级优先级）。**维度正交**：币种、时区是独立参数，不从 locale 反推；**`style = null` → MEDIUM**（硬编码契约，不占配置键，`FormatKit` 不抛「档位不能为 null」）；规则数据全部由 JDK `NumberFormat` / `DateFormat` / `Currency` 提供，模块零自建。非法入参一律 IAE：`value` / `currencyCode` / `zone` 为 `null`（不返回空串、不输出 `"null"`）；非法币种由 `Currency.getInstance` 抛出、**透传不包装**；非法时区经 `ZoneId.of` 校验后转 IAE。`Locale` 对象本身不产生「非法 tag」，故本门面**不抛 locale 相关 IAE**；`locale` 为 `null` / `ROOT` 且上下文为空则落 `i18n.defaultLocale`。
- `MessageSource`：`name()` 重名在启动期失败；`get` 返回译文（**空串=命中**）、`null`=无译文、抛运行时异常=本次无译文 + WARN；`list` 返回 `key → 原文`（`{n}` 不替换），`null`=不支持（导出跳过 + WARN），顺序不影响导出；契约与实现形态无关（存储型 / 快照型 / 计算型同接口），`refresh()` 由 `I18nKit.refresh()` 逐个触发。
- `LanguageBundle` / `DateStyle`：`of(...)` 四参数 `null` → IAE；`locale()` 返回 `Locale`，写 JSON 时由消费方取 `toLanguageTag()`；模块不序列化 JSON（零第三方、无 jackson），四访问器由消费方拼装。`DateStyle` 不自定义档位语义、不提供中间档、不接受 pattern，`null` 由 `FormatKit#styleOrDefault` 归一为 `MEDIUM`。
- `I18nException`：用于**启动期失败**（配置非法 / 来源重名 / 来源未注册 / 已声明来源依赖缺失 / `defaultLocale` 缺失）与**未装配调用**；运行期取文案故障不用它（WARN 后回退，不抛）。消息逐字表见 §7.2；不回显数据库连接串等敏感配置。
- `web.I18nHandler`：`handle` 执行序 ① extractor 非 null 时取原始 `Accept-Language`；② `LocaleResolver.parseAcceptLanguage` 解析首个受支持语种并规范化（非法片段静默忽略）；③ 解析成功 → `LocaleContext.set`；④ 透传下游；⑤ **finally `LocaleContext.clear()`**。extractor 抛异常则吞掉（不绑定 → 落 default，不影响业务）；下游异常原样传播，finally 照常清理。引擎未装配 / 已停止时，请求头非空会因 `parseAcceptLanguage` 访问引擎而抛 `I18nException`（与 `I18nKit` 未装配同口径）；无头请求不受影响（`raw` 为 `null` / 空白直接返回 `null`，不访问引擎）。**框架类型例外**：暴露 `cn.aifei.core.Handler` / `Input` / `Output`，与 `aifei-trace` 同构，属本模块已声明的公共面框架类型例外（见本文件 §5 与本模块 `AGENTS.md`）。
- `web.LocaleExtractor`：框架 `Input` 无 header API，消费方自定义 Input 暴露 header 后以 lambda 提供，如 `input -> input.getHeader("Accept-Language")`；解析 / 规范化 / 白名单匹配由 `LocaleResolver#parseAcceptLanguage` 唯一实现。
- `aifei.I18nPlugin`：构造期只持 `Prop` 引用与来源列表，不解析、不校验、不建实例；`addSource` 按调用顺序累积，稳定名重复在 `start()` 统一报错、不在 add 时报错。`start()`：① `I18nConfig.parse(prop.getProperties())`（4 键校验）；② `SourceManager.build(config, explicitSources)`（按 `i18n.sources` 顺序解析稳定名 → 实例，未注册 / 依赖缺失 → `I18nException`）；③ `I18nHolder.install(engine)`；④ `started = true`，失败时 `I18nHolder.clear()` 后原样抛出，防半装配。`stop()`：`I18nHolder.clear()` → `started = false`，不清来源列表，重复 stop / start 均 no-op。装配用法 `plugins.add(new I18nPlugin(prop).addSource(new MyRemoteSource()))`。

## 5. 内部结构

### 5.1 包结构与依赖方向

```text
cn.hg.aifei.i18n                 根包：6 公共类型（门面 + 扩展点 + 值对象 + 枚举 + 异常）
cn.hg.aifei.i18n.web             接入包：2 公共类型（Handler 链接入）
cn.hg.aifei.i18n.aifei           装配包：1 公共类型（I18nPlugin，唯一 Prop/Plugin）
cn.hg.aifei.i18n.internal        非承诺实现（规则类 + 引擎）
cn.hg.aifei.i18n.defaultsource   3 默认来源（PropertiesSource / DbSource / KvSource）
cn.hg.aifei.i18n.enjoy.directive 3 条 Enjoy 指令 + 页面级状态（非承诺实现）

依赖方向（门禁强制）：
  aifei.I18nPlugin       ──→ internal ──→ 根包
  web.I18nHandler        ──→ 根包 + internal.LocaleResolver / LocaleContext
  web.LocaleExtractor    ──→ cn.aifei.core.Input
  enjoy.directive.*      ──→ 根包 + internal.LocaleNormalizer / LocaleResolver / LocaleMeta
  defaultsource.KvSource ──→（方法体内）cn.hg.aifei.cache.CacheKit
  defaultsource.DbSource ──→（方法体内）cn.aifei.db.Db / Row

禁止：根包 / web 包 import cn.aifei.*（web 的 core 例外见 §4 的 `web.I18nHandler` 条目）；根包 / web / internal / enjoy import
      cn.hg.aifei.cache.*（仅 KvSource 方法体例外）；任何文件 import java.sql.*；任何文件用 ServiceLoader。
```

**`aifei-cache` 缺失的类加载期防护**：`KvSource` 的字段、方法签名、父类只出现 JDK / `MessageSource` 类型，对 `CacheKit` 的引用只在方法体内（JVM 延迟解析）；`SourceManager` 实例化 `kv` 前用 `Class.forName("cn.hg.aifei.cache.CacheKit")` 探测，缺失 → `I18nException`（含稳定名 `kv` 与缺失依赖提示），不静默退回 `properties`。未声明的来源一律不实例化、不探测。

### 5.2 各类型职责（★ = 唯一定义点，实现类不得复制）

| 类型 | 职责 |
| --- | --- |
| `internal.I18nConfig` | **★ 4 配置键名 / 默认值 / 解析 / 校验 / 非法消息**：`defaultLocale()`（必填）/ `locales()`（可空=不设白名单）/ `sources()`（默认 `["properties"]`）/ `cacheTtlMillis()`（默认 60000，≤0 不缓存） |
| `internal.LocaleNormalizer` | **★ locale 规范化 + 严格 BCP 47 校验**：`normalize(String)`（`_`→`-` + `Locale.Builder`）；`tryNormalize(String)`（请求头用，非法返回 `null` 不抛） |
| `internal.LocaleResolver` | **★ 生效 locale 四级优先级 + 「空白 / `Locale.ROOT` = 未提供」**：`resolve(String)` / `resolve(Locale)` / `tagOf(Locale)`（`null` / `ROOT` → `null`）；**★ Accept-Language 解析**：`parseAcceptLanguage(raw)`（首个受支持语种，非法片段静默忽略） |
| `internal.LocaleContext` | **★ ThreadLocal 持有**：`set` / `get` / `clear`；普通 `ThreadLocal<String>` |
| `internal.I18nHolder` | **★ 运行期引擎持有**：`install` / `engine()`（未装配 → `I18nException`）/ `clear()` |
| `internal.SourceManager` | **★ 稳定名注册与重名判定**：`build(config, sources)` 按 `i18n.sources` 顺序解析、重名 / 未注册 / 依赖缺失 → `I18nException`；`orderedSources()`。**★ 三个保留稳定名（`properties` / `db` / `kv`）的唯一定义点在各自 `defaultsource` 类的 `NAME` 常量**（`SourceManager` 与 `I18nConfig` 只引用，不复制字面量） |
| `internal.FallbackChain` | **★ 回退链**：`getOrNull(...)` 两轮（生效 locale 逐来源 → 默认 locale 逐来源）+ 未命中 DEBUG + 故障 WARN + 未命中返回 `null`；命中判定以 `null` 为准，不提供「未命中返回 key 原文」的第二个入口 |
| `internal.CacheLayer` | **★ 缓存键拼装 + TTL 判定 + 全清**：`get(key, locale, loader)` / `clearAll()`；TTL≤0 直接回源；空串命中与未命中哨兵区分 |
| `internal.MessageInterpolator` | **★ 纯 `{n}` 位置替换**：`format(pattern, args)` 单趟扫描自实现，只替换严格 `{十进制数字}`；缺参 / 非严格形态 / 未闭合一律原样保留、绝不抛；`args` 为 `null` 或长度 0 → 原文返回 |
| `internal.BundleExporter` | **★ 整包导出**：`export(locale, sources)` 按序合并可列举来源（先命中先返回）+ `TreeMap` 稳定排序 + 原文 value + 不可列举 / 故障跳过 WARN + 装配四字段；`locale` 必填。key 用 `TreeMap<String,String>` 收集，迭代顺序即 `String.compareTo` 升序，导出为不可变有序映射保持该顺序，顺序规则不得随实现变化 |
| `internal.LocaleMeta` | **★ `localeName` / `dir` 判定**：`getDisplayName`；`dir` 走 `ComponentOrientation`，异常或能力不可用降级 `ltr` + WARN |
| `FormatKit`（根包门面） | **★ 格式化薄封装（唯一定义点）**：7 个 locale 首参方法（`formatNumber` / `formatPercent` / `formatCurrency` / `formatDate` / `formatDateTime`）+ 私有 `styleOrDefault`（`null` → `MEDIUM` 唯一归一点）+ 私有 `toJdkStyle`（JDK `DateFormat` 常量唯一映射点）+ 参数校验 + 小数位取自 `Currency` + locale 经 `LocaleResolver` 解析；实现全部落在本类内 |
| `internal.I18nEngine` | **★ 编排 + `key` 非空校验**：持 config / sources / cache；`message(Locale, key, args)` / `messageOrDefault(Locale, key, defaultMessage, args)` 经 `LocaleResolver.tagOf` 归一到四参入口 `message(String, String, String, Object...)`，首行校验 `key`，再 `resolve` → `FallbackChain#getOrNull` → 三分支；`bundle` / `refresh` 转发规则类，自身不实现规则 |
| `defaultsource.PropertiesSource` | classpath 多文件语言包按 locale 精确拼资源名 + 按需载入 + 内存缓存（`name=properties`）：`i18n.properties` 承载默认语言文案，`i18n_<locale>.properties`（`-` 换 `_`）为各语种、同名 key 覆盖；资源缺失 → 空映射不 WARN，IOException → WARN；未覆写 `refresh()`（沿用接口默认无操作，改值须重启） |
| `defaultsource.DbSource` / `KvSource` | `db`：只读查询，参数化 SQL，不执行 DDL，按 key 懒缓存，可列举。`kv`：经 `CacheKit`（`aifei-cache`，optional）取值，按 key 懒缓存，不可列举（`list()` 返回 `null`） |
| `aifei.I18nPlugin` | 装配入口：解析配置、建来源管理器、装门面、失败回滚、幂等 |
| `enjoy.directive.*` | 三条模板指令 + 页面级状态（§9）；**★ 页面级语言 / 方向状态与优先级链**：`DirectivePageState`（含包私有 `effectivePageLang()`） / `DirectiveArgs`（包私有实参处理帮手） |

跨类型的唯一定义点：**异常消息措辞** = §7.2 逐字表（各抛出点按表实现，不各写措辞）；**日志获取** = `Log.get(本类.class)`（禁 static / `System.err`），落点为 `FallbackChain` / `BundleExporter` / `LocaleMeta` / `I18nEngine` / `PropertiesSource` 五个 WARN 点；**空白 locale = 未提供**（取文案与格式化同一口径）= `LocaleResolver#resolve`，入口层不得各自判空白。

## 6. 配置键（`i18n.*`，恰好 4 键）

`internal.I18nConfig` 是这些字面量的唯一定义点，其余类一律引用常量。**无启用开关、无第五键**；档位 MEDIUM 硬编码不占键。

| # | 键名 | 类型 | 必填 / 默认 | 语义 | 非法值 → 启动失败（`I18nException`） |
| --- | --- | --- | --- | --- | --- |
| 1 | `i18n.defaultLocale` | BCP 47 串 | **必填** | 回退链终点；无显式 / 上下文 / 请求头时的生效语种 | 缺失 / 非法 → 启动失败（逐字消息见 §7.2） |
| 2 | `i18n.locales` | 逗号分隔列表 | 可选；空=不设白名单 | 请求头匹配白名单 | 任一片段非法 → 启动失败（逐字消息见 §7.2） |
| 3 | `i18n.sources` | 逗号分隔稳定名 | 可选；默认 `properties` | 顺序 = 叠加与回退顺序 | 未注册名 → 启动失败（逐字消息见 §7.2） |
| 4 | `i18n.cache.ttlMillis` | long（毫秒） | 可选；默认 `60000` | db / kv 懒缓存 TTL；`≤0` 不缓存 | 非整数 → 启动失败（逐字消息见 §7.2） |

`i18n.locales` 仅用于请求头过滤，**不阻断显式 locale 的整包导出**。装载位置：`I18nPlugin#start()` 内 `prop.getProperties()` → `I18nConfig.parse(Properties)`（`internal` 不得 import `Prop`）。

## 7. 行为契约与异常语义

### 7.1 行为契约速查

- **回退链固定**：`按 locale 逐来源 → 默认 locale 逐来源 → 未命中`，无 strict 模式；**空串是命中**（来源返回 `""` 视为命中，不回退）。
- **`key` 无魔法**：`key` 就是 `key`，`|` 是普通字符、按整串查询；唯一约束是 `null` / 空白 → IAE。
- **三分支返回口径**（命中判定只看回退链是否返回 `null`，不比较返回值与 `key`）：① 命中译文 → `MessageInterpolator.format(译文, args)`，`defaultMessage` 完全忽略；② 未命中且 `defaultMessage != null` → `format(defaultMessage, args)`（空串是合法兜底文案）；③ 未命中且 `defaultMessage == null` → 返回 `key` 原文、**不做插值**。
- **插值口径**：只把严格 `{十进制数字}`（无前导零，或恰为 `0`）替换为 `String.valueOf(args[n])`。缺参、`{00}` / `{ 0 }` / `{0,number}` / 嵌套 / 未闭合一律原样保留、不抛；单引号不做转义（`don't` 输出 `don't`）；`args[n]` 为 `null` 输出字面量 `null`。
- **来源故障不中断**：来源抛运行时异常 = 该来源本次无译文，继续回退 + WARN（含稳定名与 key）；全部故障仍返回 key 原文。**叠加顺序**：`i18n.sources` 声明顺序，先命中先返回，默认来源无特权。**Locale 优先级**：显式 > 上下文 > Accept-Language > `i18n.defaultLocale`，格式化复用同一实现；**规范化先于一切**（任何 locale 入参先规范化，再参与匹配 / 缓存 key / 导出字段）。
- **Web 绑定 + finally 清理**：`I18nHandler` 第一个 addHandler；异常路径仍清理；同线程两次请求不串语言。**导出独立**：`bundle(locale)` 显式 locale 必填、不受上下文影响；value 恒为原文含 `{n}`；不可列举 / 故障来源跳过 + WARN；**不补齐缺译**。
- **一致性**：单条取文案与整包导出对可列举来源覆盖的 key 取同一来源同一值；仅存于不可列举来源的 key 不在整包中（合法例外）。**缓存**：db / kv 按 key 懒加载、TTL 内命中、到期回源；`refresh()` 全清；TTL≤0 每次回源；`properties` 改值须重启。

**空值口径（一张表定死）**

| 入参 | `null` | 空白 / `Locale.ROOT` | 元素为 `null` |
| --- | --- | --- | --- |
| `locale`（`message` / `messageOrDefault` / `FormatKit`） | 未提供 → 四级优先级、不抛 | `Locale.ROOT` 同 `null`（`Locale` 无「空白」形态） | — |
| `locale`（`bundle`） | **IAE** | `Locale.ROOT` 同 `null`，**IAE** | — |
| `key` | **IAE**（`key 不能为空`） | 空白串 **IAE** | — |
| `defaultMessage` | 无兜底文案 → 未命中返回 key 原文 | 空串是合法兜底文案 | — |
| `args` | 等价无参数 | 长度 0 等价无参数 | 该位置输出字面量 `null` |
| `style` | → `DateStyle.MEDIUM` | — | — |
| 模板 `locale=` / `default=` | 未提供 | 空串分别是「未提供」/ 合法兜底文案 | 右值非字符串 → `String.valueOf` |
| `#lang('')` | — | **IAE**（与 `#i18n` 的 `locale=''` 是两条契约） | — |

> `message(null, key)` 这类写法在两个同名重载间**编译期歧义**（`null` 可赋给 `String` 也可赋给 `Locale`），不可用；「未提供 locale」请直接省略首参，写 `message(key)`。

**日志分级（不得混用）**

| 场景 | 级别 | 必须携带 |
| --- | --- | --- |
| 回退链全部未命中（含用了 `defaultMessage`） | DEBUG | `key` + 生效 `locale` |
| 某来源运行期抛异常 / `refresh()` 单来源故障 | WARN | 来源稳定名（前者另带 `key`） |
| 整包导出跳过不可列举 / 故障来源 | WARN | 来源稳定名 |
| `dir` 判定能力不可用（降级 `ltr`） | WARN | `locale` |
| 命中译文（含空串命中） | 无日志 | — |

### 7.2 消息逐字表（唯一措辞来源）

| 场景 | 消息（逐字模板） |
| --- | --- |
| `bundle` 的 locale 为 `null` / `Locale.ROOT`（取文案与格式化入口收 `Locale` 对象，不产生非法 tag） | `locale 非法: <原值>（不是合法 BCP 47）`（由 `LocaleNormalizer` 抛出，原值为 `null`） |
| `I18nEngine#message` 的 `key` 为 `null` / 空白（含 `#i18n` 指令转发） | `key 不能为空` |
| 格式化 null 值 / 币种 / 时区 | `值不能为 null` / `币种代码不能为 null` / `时区不能为 null`（**无「档位不能为 null」**） |
| 非法币种 / 非法时区 | `币种代码非法: <原值>`（`Currency.getInstance` 抛出，透传不包装，措辞以 JDK 为准）/ `时区非法: <原值>`（由 `ZoneId.of` 转换） |
| `new I18nPlugin(null)` / `addSource(null)` | `prop can not be null` / `source can not be null` |
| `addSource(...)` 在 `I18nPlugin#start()` 之后调用 | `i18n 已启动，不能再注册来源` |
| `DirectiveRegistrar#register(null)` | `engine 不能为 null` |
| `LanguageBundle.of` 参数 null | `locale / localeName / dir / messages 均不能为 null`（按实际参数名给出具体项）；`locale` 为 `Locale.ROOT` → `locale 不能为未指定语言` |
| 缺失 `defaultLocale` | `缺少必填配置项 i18n.defaultLocale` |
| `i18n.defaultLocale` 非法 | `配置项 i18n.defaultLocale 非法: <原值>（不是合法 BCP 47）` |
| `i18n.locales` 含非法片段 | `配置项 i18n.locales 非法: <原值>（含非法 BCP 47 片段）` |
| `i18n.cache.ttlMillis` 非整数 | `配置项 i18n.cache.ttlMillis 非法: <原值>（要求整数）` |
| 来源重名 / 来源未注册 | `来源稳定名重复: <稳定名>` / `来源未注册: <稳定名>` |
| 来源依赖缺失 | `来源 <稳定名> 依赖缺失: 缺少 aifei-cache（请显式引入 io.github.gollyhu:aifei-cache）` |
| 未装配调用门面 | `i18n 未装配或已停止，请先注册 I18nPlugin` |

`<原值>` / `<稳定名>` 为运行时占位，不回显连接串等敏感配置。指令层特有消息见 §9.5。

## 8. 使用链路

### 8.1 服务层取文案

用法示例见 README §二「3. 后端取文案」。模板内取文案见 §9 的三条指令；测试以真实 Enjoy 引擎渲染内存模板断言，不引入外部依赖、不联网。

### 8.2 Web 入口装配

`I18nHandler` **必须第一个 addHandler**，`I18nPlugin` 随后注册：

```java
settings.addHandler(new I18nHandler<InputImpl, OutputImpl>(input -> input.getHeader("Accept-Language")));
plugins.add(new I18nPlugin(prop));
```

请求 `GET /`、`Accept-Language: zh-CN,en;q=0.8` → 取头 → `parseAcceptLanguage` → `"zh-CN"` → `LocaleContext.set` → 下游 `I18nKit.message(key)`（无显式 locale → 读上下文）→ `finally LocaleContext.clear()`。

### 8.3 语言包下发与 `db` 建表

下发示例、四字段 JSON 契约与「不补齐缺译」边界见 README §二「5. 前端语言包下发」。

`db` 来源表结构固定（模块只读，DDL 由消费方执行，建表 SQL 见 README §三）：表 `i18n_message`，列 `locale` `VARCHAR(32)` / `msg_key` `VARCHAR(255)` / `content` `VARCHAR(4096)`，主键 `(locale, msg_key)`；查询 `SELECT content FROM i18n_message WHERE locale=? AND msg_key=?`（参数化），列举 `SELECT msg_key, content FROM i18n_message WHERE locale=?`。表名 / 列名固定为契约，变更属破坏性。

### 8.4 来源扩展接入

实现 `MessageSource`（稳定名不与 `properties` / `db` / `kv` 及其它已注册名重复，`get` 返回译文或 `null`，按需覆写 `list` / `refresh`）→ `plugins.add(new I18nPlugin(prop).addSource(new MySource()))` → 在 `i18n.sources` 按需要的顺序声明稳定名（如 `i18n.sources=mySource,properties`）。模块源码与 pom 零改动；仅 `list()` 缺失时整包导出跳过该来源 + WARN。

### 8.5 跨 JDK / provider 断言口径

涉及 JDK 输出字面量的断言只断言跨 provider 稳定的性质：**数值**分隔符随 locale（`de-DE` 千位 `.`、小数 `,`；`en-US` 相反）；**货币**不写死符号字符，断言「USD / CNY 输出互不相等 + 各含本币种可辨识符号」「JPY 0 位小数」「同币种 `zh-CN` 与 `en-US` 输出不同」；**日期**不比对完整串，以月份名为锚点断言相对「日」的位置，时区正交断言「同刻不同区输出不同」；**百分比**断言两 locale 写法不等价且 `0.85` 等价 `85%` 语义。README 推荐 `-Djava.locale.providers=CLDR` 统一行为（Java 8 默认 JRE，Java 9+ 默认 CLDR）。

## 9. Enjoy 模板指令

### 9.1 结构与选型

```text
enjoy/directive/（非承诺实现，不计入公共面 9 类型；指令类与注册器 public 供注册，`DirectiveArgs` 包私有）
├─ I18nDirective / LangDirective / DirDirective   #i18n(...) / #lang(...) / #dir(...)
├─ DirectivePageState   页面级 lang / dirOverride 的 ThreadLocal 唯一持有点 + effectivePageLang()（包私有）+ clear()
├─ DirectiveArgs        具名参数抽取 / 位置参数切分 / 校验（包私有）
└─ DirectiveRegistrar   register(engine)：一处注册三条指令
```

| 项 | 口径 |
| --- | --- |
| 模板引擎 | 复用 `aifei:1.1.2` 已内含的 `cn.aifei:aifei-enjoy`，**零新增依赖坐标、零 pom 改动** |
| 指令基类 / 注册 | `cn.aifei.enjoy.Directive extends Stat`；`Engine.addDirective(name, Class, keepLineBlank=true)` |
| 具名参数取值 | `Assign.getRight().eval(scope)`；**禁用** `Assign.eval(scope)`（后者写 scope，污染页面作用域） |
| 语言层落点 | `DirectivePageState` 持页面级 lang / dir，`DirectivePageState.effectivePageLang()`（包私有）是优先级链唯一落点（不修改 `LocaleResolver`） |
| dir 数据源 | 仅 `LocaleMeta.dir(Locale)`；`#dir('xxx')` 只写页面级 state |
| Enjoy 类型边界 | `Directive` / `Stat` / `Expr` / `Assign` / `Scope` / `Writer` / `Engine` 只出现在 `enjoy/directive/*` 与 demo，公共签名零 Enjoy 类型 |

### 9.2 三条指令契约

| 指令 | 用法 | 语义 |
| --- | --- | --- |
| `#i18n(...)` | `#i18n('hello', locale='ar-SA', 'Bob')` / `#i18n('greet', default='你好 {0}', 'Bob')` | 取文案；`locale=` / `default=` 两个具名参数**位置无关**，其余按书写顺序：首个为 `key`、其后为 `args` |
| `#lang()` / `#lang('xxx')` | 无参读、单参写 | 读当前生效 locale；写页面级默认语言（其后无 `locale=` 的 `#i18n` 跟随） |
| `#dir()` / `#dir('xxx')` | 无参读、单参写 | 读页面方向；显式写只接受 `ltr` / `rtl`，判定只走 JDK |

- **位置参数恒为 `key, args...`**：第 2 个位置永远是 `args[0]`，永不被当作兜底文案。
- **语言取值唯一优先级链**：局部 `locale=` > 页面级 `#lang('xxx')` > 当前生效 locale（`#lang()`）；高优先级存在即命中、不向下回退；局部覆盖只影响该条文案、不改写页面默认值。
- 三条指令最终都分发到 `I18nKit.messageOrDefault(Locale.forLanguageTag(effLang), key, defaultVal, args)` 单一入口，回退 / 规范化 / 插值零复制。
- **`locale=''`（纯空白）视为未提供**，走页面级 / 当前生效 locale，不抛；`#lang('')` 仍 IAE。
- 位置参数中的字符串字面量 `"locale='x'"` / `"default='x'"` 是普通参数，不会被误判为具名参数。

### 9.3 解析与分发

分两期，实现在 `I18nDirective`。**解析期**（`setExprList`）只做结构化、不求值 —— 抽出 `locale=` / `default=` 两个具名赋值节点（同名重复 → IAE），其余按书写顺序保留为位置参数（剔除已识别节点）。**渲染期**（`exec`）按序求值后单一分发 —— 具名节点取 `getRight().eval(scope)`（`locale=` 走 `normalizeLangOptional`，`default=` 走 `String.valueOf`）；位置参数首个为 `key`（空 → IAE `key 不能为空`）、其后为 `args`；生效语言 = `locale=` 非空取之，否则 `DirectivePageState.effectivePageLang()`；最终调 `I18nKit.messageOrDefault(Locale.forLanguageTag(effLang), key, defaultVal, args)`。

`DirectivePageState.effectivePageLang()`（包私有）：页面级 `#lang('xxx')` 存在即返回，否则 `LocaleResolver.resolve(null)`（四级优先级唯一定义点）。`DirectiveArgs`（包私有）提供两个校验方法：`normalizeLang(Object)`（严格，`#lang` / `#dir` 用）与 `normalizeLangOptional(Object)`（空白 → `null`，`#i18n` 的 `locale=` 用），二者都只转字符串后委派 `LocaleNormalizer`。未识别的具名参数（如 `foo=1`）按位置参数处理（会随位置参数统一求值，存在写入 scope 的副作用，属已知局限）。

### 9.4 页面级状态与清理责任

| 状态 | 持有点 | 生命周期 |
| --- | --- | --- |
| 请求级上下文 locale | `internal.LocaleContext` | 一个 HTTP 请求，`I18nHandler` 绑定 / `finally` 清理 |
| 页面级 lang / dir 覆盖 | `DirectivePageState.pageLangTL` / `pageDirTL` | 一次模板渲染，`#lang('xxx')` / `#dir('xxx')` 设置 |

页面级状态**不进 `LocaleContext`**：后者是请求级生效 locale 的唯一定义点，写入会把模板渲染期的页面默认值污染成请求语义。指令是散点调用、无统一结束点，**消费方必须在渲染入口负责清理**：

```java
DirectivePageState.clear();                  // 渲染前先清，防上次残留
try { engine.getTemplate(view).render(data, out); }
finally { DirectivePageState.clear(); }      // 无条件清理，异常路径同样生效
```

### 9.5 门禁例外与指令层消息

`ArchitectureBoundaryTest#frameworkScopeRules` 为白名单制，`cn.aifei.enjoy.*` 仅允许出现在 `enjoy/directive/`（常量 `DIRECTIVE_PACKAGE`）；其余门禁规则与常量不放宽。指令层特有消息（IAE）：

| 场景 | 消息（逐字） |
| --- | --- |
| `#i18n` 具名参数 `locale` / `default` 重复 | `i18n 指令具名参数 locale 重复` / `i18n 指令具名参数 default 重复` |
| `#i18n` 缺 key | `key 不能为空`（复用 §7.2） |
| `#i18n` 的 `locale=` / `#lang` 非法 | `locale 非法: <原值>（不是合法 BCP 47）`（复用 §7.2） |
| `#dir` 非法值 | `dir 非法: <原值>（仅允许 ltr / rtl）` |
| `#lang` / `#dir` 参数过多 | `#lang 参数过多` / `#dir 参数过多` |

### 9.6 `aifei-i18n-demo` 示例工程

`aifei-i18n-demo/`（独立 pom，`io.github.gollyhu:aifei-i18n-demo:1.0.0-SNAPSHOT`，示例工程不发布）：`DemoApp` / `DemoAppConfig`（`Aifei.start` + `PropKit.use` → `I18nPlugin` → `addHandler(IoHandler)`）+ `arch/`（In / InParser / IoHandler / IoDispatcher / Out / OutCode / ContentType / TargetFactory）+ `console/`（零日志绑定）+ `db/I18nDbSeed`（db 来源演示数据）+ `service/`（`I18nDemoService` 的 `@Path` page / bundle / rtl / money、`RootPageService`）；资源为 `app-config.txt` + `i18n.properties` + `i18n_{en_US,ja_JP,ar_SA}.properties`，页面为 `view/i18n/{index,rtl}.html` + `assets/{css,js}`。

- 依赖：`aifei:1.1.2` + `aifei-i18n`（均 compile）+ `undertow-core:2.2.39.Final`；零新增第三方，JSON 由 `cn.aifei.json.Json` 拼装。端口 **18170**，语言包为 classpath 本地资源，URL 仅回环地址。
- `IoHandler` 构造引擎后 `DirectiveRegistrar.register(engine)` 一次，`render` 前后按 §9.4 try/finally 调 `DirectivePageState.clear()`；货币展示用 `FormatKit.formatCurrency(locale, amount, currencyCode)`，符号由 JDK 决定。demo 是应用工程，不受库门禁约束。

## 10. 架构门禁（14 例）

机制：`Files.walk(Paths.get("src/main/java"))` 收集 `.java`，按**源码文本**断言（`stripComments` 五态状态机剥离注释，避免注释误报）；反射部分读 `target/classes`。**必须在 `aifei-i18n/` 根目录执行**（surefire `workingDirectory=${project.basedir}` 保证）。异常消息须列出违规文件与违规内容。

| 组 | 例（测试方法） | 判定口径 |
| --- | --- | --- |
| 依赖与包边界 | ① `noThirdPartyReference`　② `frameworkScopeRules`　⑤ `noSqlReference`　⑦ `noServiceProvider`　⑫ `cacheDependencyOnlyInKvSource` | ① 每条 `import` 的 FQN 须以 `java.` / `javax.` / `cn.aifei.` / `cn.hg.aifei.i18n.` / `cn.hg.aifei.cache.`（仅 `KvSource`）开头。② `cn.aifei.util.Prop` / `plugin.Plugin` 仅 `aifei` 包；`cn.aifei.core.*` 仅 `web` 包；`cn.aifei.log.*` 仅 WARN 记录类与 `aifei` 包；`cn.aifei.enjoy.*` 仅 `enjoy/directive/`；其余 `cn.aifei.*` 失败。⑤ 全模块无 `import java.sql.`。⑦ 无 `ServiceLoader` / `META-INF/services`，`src/main/resources` 无该目录。⑫ `cn.hg.aifei.cache.` 仅 `KvSource`，其字段声明行与 public 方法签名行不得出现该前缀（仅方法体可引用） |
| 公共面精确 | ③ `publicSurfaceExact`　④ `publicSurfaceByReflection` | ③ 根包直接子文件数精确 = 6 且集合匹配；`web` = 2；`aifei` = 1（文件名精确相等）。④ `target/classes` 顶层 public 类型 FQN 集合精确等于 9 个 FQN |
| JVM 与 Java 8 | ⑥ `noJvmGlobalPropertyWrite`　⑧ `java8Compatibility` | ⑥ 无 `System.setProperty` / `getProperties().put` / `setOut` / `setErr`。⑧ 无 `List.of(` / `Map.of(` / `Set.of(` / `record ` / `var ` 局部声明 / 文本块 / `sealed ` |
| 规则唯一定义点 | ⑨ `localeRulesSingleDefinition`　⑩ `dirOnlyInLocaleMeta`　⑪ `noSelfBuiltRuleData` | ⑨ `setLanguageTag(` 仅 `LocaleNormalizer`；`parseAcceptLanguage` 仅 `LocaleResolver` 与其调用点。⑩ `ComponentOrientation` 仅 `LocaleMeta`，且无「语言码 → 方向」映射表。⑪ 无日期 / 数字 pattern 字面量、货币符号表、货币 / 方向硬编码集合；小数位只能来自 `getDefaultFractionDigits(`（仅允许出现在 `FormatKit`） |
| 测试离线 | ⑬ `testSourcesOfflineOnly` | 扫描 `src/test/java`：`http://` / `https://` 的 host 只能是 `127.0.0.1` / `localhost` |
| 旧契约残留 | ⑭ `noLegacyContractRemainder` | 生产源码不得残留 `MessageFormat` / `formatEmpty` / `DefaultTextResolver` / `Localizer` / `.local(` / `localeTag`，命中即失败 |

`ClassFileVersionTest`：遍历 `target/classes`，读 magic `0xCAFEBABE` 后断言 major = 52（目录不存在则跳过，避免纯 IDE 环境误报）；`pom.xml` 的 `maven.compiler.source/target=1.8` 保证语法与字节码双约束。

门禁**不得为兼容错误用法而放宽**；新增例外必须先改本文再改门禁。

```bash
cd aifei-i18n
mvn clean verify                                                # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest,ClassFileVersionTest   # 仅跑双门禁
mvn dependency:tree                                             # 8 条依赖，范围见 §11
```

## 11. 依赖与构建

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `cn.aifei:aifei:1.1.2` | `provided` | 框架内核：`Plugin` / `Prop`（仅 `aifei` 包）+ `core.Handler`/`Input`/`Output`（`web` 包）+ `log.Log`（WARN 点）。不向下游传递，消费方自带 |
| `cn.aifei:aifei-enjoy:1.1.2` | `provided` | Enjoy 模板指令基类（仅 `enjoy/directive` 包）；随 `aifei` 自带，零新增坐标 |
| `cn.aifei:aifei-db:1.1.2` | `provided` | `db` 来源的 `cn.aifei.db.core.Db`/`Row`（仅 `DbSource` 方法体） |
| `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | `provided` + `optional` | `kv` 来源缓存访问（仅 `KvSource` 方法体引用 `CacheKit`）。不向下游传递，消费方须显式引入 |
| `junit:junit:4.13.2` | `test` | 单元测试 + 双门禁 |
| `com.h2database:h2:2.2.224` | `test` | `db` 真实集成测试（H2 内存库，默认关闭） |
| `redis.clients:jedis:8.0.1` | `test` | `kv` 真实集成测试（默认关闭） |
| `org.apache.fury:fury-core:0.10.3` | `test` | 测试范围依赖（测试源码零直接引用） |

零第三方 compile：无 slf4j / logback / log4j / okhttp / jackson；日志只面向 `cn.aifei.log.Log`。pom 骨架：`maven-compiler-plugin`（source/target 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory=${project.basedir}`，门禁靠相对路径扫描）。验证命令：`cd aifei-i18n && mvn clean verify`（0 failure / 0 error）。

## 极简设计取舍

- 公共面精确 9 类型、配置键恰好 4 个；取文案四个入口用「有无 `Locale` 参数」区分是否指定语言、用方法名区分是否带兜底，不用重载参数个数或 `null` 占位。
- 唯一回退链、Locale 四级优先级、`_` → `-` 归一与整包四字段契约集中定义，来源实现不复制解析与回退规则。
- 格式化能力复用 JDK（`NumberFormat` / `DateTimeFormatter` / `ComponentOrientation`），不建任何 CLDR 数据表、模式串或方向表。
- 来源扩展点只有 `MessageSource`；不新增 SPI / 注册表 / 工厂，`I18nKit` / `FormatKit` 只是门面转发到 `internal` 引擎。
- 明确不做前端运行时、复数 / 性别 / 序数、URL 识别与热重载编排；`dir` 降级与缓存策略收敛为固定口径。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
