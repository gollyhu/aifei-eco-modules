# 变更日志 — aifei-i18n

## 1.0.0（SNAPSHOT，未发布）

首个版本（SNAPSHOT，**未发布**）。坐标 `io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`，Java 8（class major 52），零第三方 compile 依赖。

> **版本口径**：本模块尚未正式发布，故版本号**保持 `1.0.0-SNAPSHOT`**，不虚构已发布的次版本。本轮契约统一（内部增量代号 v1.1，仅作文档标签，不外化为版本号）已并入本条 `1.0.0` 条目。

### 新特性

- **取文案收敛为「全量定式 + 单参便捷」**：`I18nKit.message(String key)` 严格等价 `message(null, key, null)`；`I18nKit.message(String locale, String key, String defaultMessage, Object... args)` 承载显式 locale、兜底文案与插值参数。公共面精确 **9 类型**（根包 6 / `web` 2 / `aifei` 1）。
- **命中 / 未命中 / 兜底文案三分支**：命中译文 → 译文 + `args` 插值（忽略兜底文案）；未命中且 `defaultMessage` 非 `null` → 兜底文案 + `args` 插值；未命中且 `defaultMessage` 为 `null` → 返回 `key` 原文、不插值。
- **`locale` 可选**：`null` / 空白一律视为「未提供」，走「显式 > 上下文 > `Accept-Language` > `i18n.defaultLocale`」四级优先级；非空非法（如 `zh_CN_`）抛 `IllegalArgumentException`（`bundle` 例外：必须显式、`null` / 空白 / 非法均抛）。
- **纯 `{n}` 位置插值**：自实现单趟扫描，只替换严格 `{十进制数字}`；缺参、非严格形态（`{00}` / `{ 0 }` / `{0,number}` / 嵌套 / 未闭合）原样保留、不抛；单引号不做转义；`args[n]` 为 `null` 输出字面量 `null`。
- **`key` 无魔法**：`|` 是普通字符，按整串查询，不再切分「真 key + 默认文本」。
- **`FormatKit` 收敛为 7 个方法、全部 locale 首参**：`formatNumber` / `formatPercent` / `formatCurrency` / `formatDate`（两式）/ `formatDateTime`（两式）；`style=null` 与省略档位均按 MEDIUM（硬编码契约，不占配置键）。
- **Enjoy `#i18n` 新增具名 `default=`**：与 `locale=` 同为位置无关具名参数，重复即 IAE；位置参数语义不变（第 2 个位置恒为 `args[0]`）。
- **Enjoy `#i18n` 具名语言参数改名为 `locale=`**：原 `lang=` 更名 `locale=`（见 B-8）；`#lang()` / `#lang('xxx')` 页面语言指令名与注册名 `"lang"` 不变，`#lang('')` 仍 IAE。
- **开放来源扩展**：实现 `MessageSource` 并经 `I18nPlugin#addSource` 显式注册即可接入新来源，模块源码与 pom 零改动。
- **三个默认来源**：`properties`（零第三方、启动期全量快照）、`db`（只读、参数化查询、支持运行期刷新）、`kv`（基于 `aifei-cache`，不可列举时整包导出跳过并告警）。
- **唯一回退链**：`按 locale 逐来源 → 默认 locale 逐来源 → 返回 key 原文`，缺译永不抛异常；未命中记 DEBUG、来源故障记 WARN，两级严格区分。
- **单条取文案与整包导出同源同值**：`I18nKit.message(...)` 取单条，`I18nKit.bundle(...)` 导整包；语言包四字段固定、`messages` key 稳定排序、`{n}` 占位符原样保留。
- **Locale 上下文贯通**：Web 入口 `I18nHandler` 绑定上下文并在 `finally` 无条件清理，线程复用不串语言。
- **JDK 格式化薄封装**：数值（含百分比）/ 货币 / 日期 / 日期时间四门面，SHORT / MEDIUM / LONG / FULL 四档默认 MEDIUM；币种与时区为独立参数，不自建任何规则数据。
- **架构门禁随构建自动执行**：源码文本 + 反射双重门禁 **14 例**（含「旧契约残留为零」）与 class major 52 门禁 1 例，禁止越层引用与 Java 8+ 字节码。

### 变更

- **locale 形参名统一**：全模块公共入口与内部规则类的 locale 形参名一律为 `locale`（`MessageSource#get/list`、`BundleExporter`、`FallbackChain`、`CacheLayer`、`FormatSupport` 等）。**非破坏性**：形参名不进入二进制签名，覆写方无需改动。
- **`bundle` 的形参名**由 `localeTag` 改为 `locale`，语义（必须显式、不受上下文影响）不变。
- **门禁计数**：公共类型期望 7 + 2 + 1 = 10 → **6 + 2 + 1 = 9**；门禁例数 13 → **14**。
- **测试资产改名**：`InlineDefaultTextTest` → `DefaultMessageTest`、`InlineDefaultTextAcceptanceTest` → `DefaultMessageAcceptanceTest`、`InlineDefaultTextDirectiveTest` → `DirectiveDefaultMessageTest`（「内联默认文本」术语与机制一并消失，改为显式兜底文案）。

### 破坏性变更

> 因模块**未正式发布**，不提供兼容层、不留 `@Deprecated` 转发、不写迁移期双入口。**B 系列旧调用全部不可编译**（编译期即可发现）；**S 系列签名相同、语义已变**，升级方必须逐条核对。

#### B 系列（类型 / 签名级）

| # | 旧 | 新 | 迁移写法 |
| --- | --- | --- | --- |
| **B-1** | `I18nKit.local(x).message(k, args...)` | 删除 | `I18nKit.message(x, k, null, args...)` |
| **B-2** | `Localizer`（公共类型） | 删除（源码 + class） | 同上；不再持有链式载体，`import cn.hg.aifei.i18n.Localizer` 必须删除 |
| **B-3** | `I18nKit.message(k, args...)` | 删除（仅剩 `message(String key)`） | `I18nKit.message(null, k, null, args...)` |
| **B-4** | `I18nKit.bundle(localeTag)` | `bundle(locale)` | 仅形参名变，二进制签名不变 |
| **B-5** | `FormatKit` 14 个旧重载 | 7 个 locale 首参方法 | 见下方逐条映射 |
| **B-6** | `#i18n(...)` 无 `default=` | 新增具名 `default=` | **既有模板零改动**（位置参数语义不变） |
| **B-7** | 公共面 10 类型（根 7） | 9 类型（根 6） | 上游若 `import ...Localizer` 必须改；门禁计数 6 / 9 |
| **B-8** | 模板 `#i18n` 具名语言参数 `lang='xx'` | `locale='xx'` | **模板文本级破坏**（编译期不报错）：`#i18n('hello', lang='zh-CN', 'Bob')` → `#i18n('hello', locale='zh-CN', 'Bob')`；具名参数位置无关，置首 / 中 / 尾三种写法均须替换；残留 `lang=` 退化为「未知具名参数」按位置参数处理，静默产出错误文案 → **模板文件必须全量改名**。**不变项**：`#lang()` / `#lang('xx')` 指令名与注册名仍为 `"lang"`、`#lang('')` 仍 IAE、`default=` 具名参数、位置参数 `key, args...`（第 2 位置恒为 `args[0]`，`#i18n('hello','Bob')` 中 `Bob` 仍是 `args[0]`） |

`FormatKit` 逐条映射（14 条；`l` = locale、`v` = 值、`r` = 比例、`a` = 金额、`code` = 币种、`zone` = 时区、`style` = 档位）：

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

#### S 系列（签名相同、语义变更——须逐条核对）

| # | 变更点 | 旧行为 | 新行为 | 迁移动作 |
| --- | --- | --- | --- | --- |
| **S-1** | `locale` 传空串 | `IllegalArgumentException` | 视为未提供、走四级优先级、**不抛** | 无需改；若依赖「空串报错」请改用 `bundle` |
| **S-2** | `key` 含竖线 `\|` | 按第一个竖线切分为「真 key + 默认文本」 | 整串查询 | 兜底文案改用 `defaultMessage` 形参承载 |
| **S-3** | 未命中 + 兜底文案 | 兜底文案里的 `{n}` 被**清空** | 按 `args` **正常插值** | 删掉「兜底文案里故意写的空占位符」 |
| **S-4** | 未命中 + 无兜底 + 传 `args` | 对 `key` 原文插值 | 返回 `key` 原文、**不插值** | 需要插值时改用 `defaultMessage` |
| **S-5** | 单引号 | 走 `MessageFormat` 转义（`don't` → `dont`，须写 `don''t`） | 原样输出（`don't` → `don't`） | 文案里的 `don''t` 改回 `don't` |
| **S-6** | `{0,number}` / `{0,date}` | 按 JDK 格式类型渲染 | 原样保留 | 改为「先 `FormatKit` 格式化，再把结果作为参数传入」 |
| **S-7** | 模板 `#i18n(..., locale='')`（旧写法即 `lang=''`） | `IllegalArgumentException` | 视为未提供 → 页面级 / 当前生效 locale | 参数名按 B-8 改名；**注意 `#lang('')` 仍 IAE** |
| **S-8** | 模板 `default=` | 参数不存在 | 命中忽略、未命中按 `args` 插值 | 新增能力，可选使用 |

#### 迁移示例（≥3 个）

```java
// ① 链式 local → 全量定式
// 旧
String a = I18nKit.local("zh-CN").message("hello", "Bob");
// 新
String a = I18nKit.message("zh-CN", "hello", null, "Bob");

// ② 两参 message + key 内联默认文本 → 四参定式 + defaultMessage
// 旧
String b = I18nKit.message("greet|你好 {0}", "Bob");
// 新
String b = I18nKit.message(null, "greet", "你好 {0}", "Bob");

// ③ FormatKit 值在前、locale 尾置 → locale 首参
// 旧
String c = FormatKit.formatCurrency(12800.0, "CNY", "zh-CN");
String d = FormatKit.formatDate(new Date(), DateStyle.LONG, "en-US");
// 新
String c = FormatKit.formatCurrency("zh-CN", 12800.0, "CNY");
String d = FormatKit.formatDate("en-US", new Date(), DateStyle.LONG);

// ④ 模板 key 内联默认文本 → default= 具名参数
// 旧： #i18n('greet|你好 {0}', 'Bob')
// 新： #i18n('greet', default='你好 {0}', 'Bob')

// ⑤ 模板具名语言参数 lang= → locale=（B-8，模板文本级改名，编译期不报错）
// 旧： #i18n('hello', lang='zh-CN', 'Bob')      /  #i18n(lang='zh-CN', 'hello', 'Bob')
// 新： #i18n('hello', locale='zh-CN', 'Bob')    /  #i18n(locale='zh-CN', 'hello', 'Bob')
// 说明： #lang() / #lang('xxx') 指令名与注册名仍为 "lang"，不改；#lang('') 仍 IAE
```

#### 旧语义对照（最易被升级方忽略的两条）

| 项 | 旧语义 | 新语义 |
| --- | --- | --- |
| 单引号 | 文案须写双写单引号 `don''t`，输出才是 `don't`；直接写 `don't` 会被 `MessageFormat` 吃掉引号变 `dont` | 写单写 `don't`，输出即 `don't`；若沿用旧的双写 `don''t`，输出会**多出一个单引号**（`don''t`） |
| 格式类型 | `{0,number}` 由 JDK 按 locale 渲染成数字串 | `{0,number}` **原样输出**；需要本地化数字 / 日期时改为 **先 `FormatKit` 再传参**：`I18nKit.message(locale, key, tmpl, FormatKit.formatNumber(locale, v))` |

#### 历史 `k|默认` 写法排查清单（文档级清单，模块不提供扫描工具）

升级方在业务代码 / 模板里按以下关键词自查（`k` 代表旧的真 key）：

| 场景 | 建议搜索关键词 |
| --- | --- |
| 旧链式入口 | `local(`、`Localizer`、`localeTag` |
| key 内联默认文本（Java / 模板） | `\|` 出现在 `message(...)` 或 `#i18n(...)` 的实参里；正则参考 `message\([^)]*\|`、`#i18n\('[^']*\|` |
| 旧两参 message | `message\([^,)]+,[^)]*\)`（命中后逐个确认是否为「key + args」旧形态） |
| 旧 FormatKit 调用 | `formatNumber(`、`formatPercent(`、`formatCurrency(`、`formatDate(`、`formatDateTime(`（逐个确认首参是否为 locale） |
| 旧插值写法 | 文案中的 `''`（双写单引号）、`{0,number}`、`{0,date}`、`{0,time}` |
| 旧默认文案空占位符 | 兜底文案里形如 `{0}` 但历史上期望被清空为空的写法 |

### 修复

无（首个版本）。

### 已知问题 / 限制

- `properties` 来源为启动期全量快照，改值须重启应用才生效；需热更新请放 `db` / `kv` 来源并调用 `I18nKit.refresh()`。
- 模块不提供 HTTP 端点，前端语言包下发由消费方应用写成 JSON。
- 跨 JDK 格式化结果由 JDK 自带 locale 数据决定，不承诺字节级一致；建议统一指定 `-Djava.locale.providers=CLDR`。
- `dir` 判定依赖 `java.awt.ComponentOrientation`（`java.desktop`）；jlink 裁剪运行时镜像须保留该模块，否则降级为 `ltr` + WARN，不阻断导出（Java 8 无模块系统，不受影响）。
- `i18n.locales` 白名单**仅用于请求头过滤**，不阻断显式 locale 的整包导出；导出合法性只要求显式 locale 为合法 BCP 47。
- 插值只支持严格 `{n}`：不支持复数 / 性别 / 序数、不支持格式类型（`{0,number}`）、不支持嵌套与单引号转义；需要本地化数值 / 日期时先用 `FormatKit` 产出字符串再传参。
- `FormatKit` 的非法币种由 JDK `Currency.getInstance` 抛 `IllegalArgumentException`（消息以 JDK 为准，模块不包装）；非法时区由模块转 `IllegalArgumentException`。
- `#i18n` 中 `locale=` / `default=` 之外的具名参数（如 `foo=1`）按位置参数处理（沿用既有行为）；升级后残留在模板里的旧 `lang=` 正落入此口径，会被当作位置参数静默产出错误文案，故模板必须按 B-8 全量改名。

## 环境要求

JDK 8+（class major 52）、Maven 3.6+；`cn.aifei:aifei:1.1.2` 由消费方提供（`provided`）；仅用 `kv` 来源时才需 `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT`。

## 集成与启动说明

### 1. 依赖引入

```xml
<dependency>
  <groupId>io.github.gollyhu</groupId>
  <artifactId>aifei-i18n</artifactId>
  <version>1.0.0-SNAPSHOT</version>
</dependency>
```

消费方须自带 `aifei:1.1.2`（`provided`，不传递）。仅用 `kv` 来源时再显式引入 `aifei-cache:1.2.0-SNAPSHOT`（`optional`，不传递）；未声明 `kv` 时无需该依赖。

### 2. 最小装配

在 `config(Plugins plugins)` 中注册插件，并在 `settings` 上把 `I18nHandler` 作为**第一个** `addHandler`（顺序颠倒会导致请求头 Locale 解析失效）：

```java
settings.addHandler(new I18nHandler<InputImpl, OutputImpl>(
        input -> input.getHeader("Accept-Language")));   // 必须第一个 addHandler
plugins.add(new I18nPlugin(prop));
```

四个配置键（恰好 4 个，无启用开关）：

| 配置键 | 含义 | 必填 / 默认值 |
| --- | --- | --- |
| `i18n.defaultLocale` | 回退链终点语种 | **必填**，缺失即启动失败 |
| `i18n.locales` | 请求头匹配白名单 | 可选，默认不设白名单 |
| `i18n.sources` | 来源稳定名有序清单（顺序即叠加/回退顺序） | 可选，默认仅 `properties` |
| `i18n.cache.ttlMillis` | db / kv 懒缓存 TTL（毫秒） | 可选，默认 `60000`；`≤ 0` 不缓存 |

### 3. 取文案与整包导出

```java
String title  = I18nKit.message("login.title");                  // 便捷形态：locale 走四级优先级
String hello  = I18nKit.message("zh-CN", "hello", null, "Bob");  // 显式 locale + {0} 插值
String hello2 = I18nKit.message(null, "hello", "你好 {0}", "Bob"); // locale 未提供 + 兜底文案
LanguageBundle bundle = I18nKit.bundle("zh-CN");                 // 整包导出：locale 必须显式
```

### 4. 来源数据与资源

- **db 来源**：模块只读、不执行 DDL，建表 SQL 见 `README.md` §三「db 来源建表 SQL」（`i18n_message` 表，`PRIMARY KEY (locale, msg_key)`），由消费方自行执行。
- **properties 来源**：classpath 根下 `i18n.properties`（UTF-8），每行 `<locale>|<key>=<原文>`；**改值须重启应用**才生效。
- **kv 来源**：不可全量列举，整包导出跳过该来源并记 WARN。

### 5. JVM 与裁剪

- 推荐统一指定 `-Djava.locale.providers=CLDR`，消除 Java 8（JRE）与 Java 9+（CLDR）默认 provider 差异。
- Java 9+ 用 jlink 裁剪运行时镜像时须保留 `java.desktop`（`dir` 判定依赖 `java.awt.ComponentOrientation`）。

### 6. 启动验证方法

本模块是库（SDK），无独立进程。按以下顺序验证「起来了」：

1. 在模块根执行 `mvn clean verify`，输出 `BUILD SUCCESS` 且测试 0 failure / 0 error（当前实测 `Tests run: 168, Failures: 0, Errors: 0, Skipped: 3`）。
2. 消费方应用装配 `I18nPlugin` 后，调用 `I18nKit.message("zh-CN", "login.title", null)` 返回译文而非 key 原文；`I18nKit.bundle("zh-CN")` 得到四字段齐全的语言包。
3. Web 场景确认 `I18nHandler` 为链上第一个 Handler，且 `Accept-Language` 能改变文案语种。
4. 格式化确认 `FormatKit.formatCurrency("zh-CN", 12800.0, "CNY")` 输出含人民币符号的金额（符号由 JDK 产出，随 provider 可能不同）。

### 7. 回滚路径

移除 pom 中的 `aifei-i18n` 依赖与 `I18nPlugin` / `I18nHandler` 装配即可，**不涉及数据库 DDL**（db 来源只读，模块从不执行 DDL，无需删表）。如此前引入过 `aifei-cache` 仅为 `kv` 来源服务，可一并移除。回滚不产生残留数据或迁移步骤。

> 若需回退到旧契约版本：旧版本未正式发布、未进中央仓库，回退方式为切回原 SNAPSHOT 构建产物，并按旧版 README 恢复 `local(...)` / `k|默认` 写法（本模块不提供双向兼容层）。
