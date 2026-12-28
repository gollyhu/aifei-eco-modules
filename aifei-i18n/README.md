# aifei-i18n

面向 aifei 应用的国际化 SDK：**后端按 `key + locale` 取单条文案，前端按 `locale` 取整包语言包**，并把「当前生效的 `Locale`」贯通到 JDK 的数值 / 货币 / 日期格式化。文案来源开放可扩展，模块自带 `properties` / `db` 两个默认来源，运行期可刷新。

- 坐标：`io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`
- Java 8；`aifei` 为 `provided`，由消费方自带
- 零第三方 compile 依赖

## 定位与场景

- **适合**：aifei 应用（服务端渲染或纯接口）需要多语言文案、整包语言包下发、按语言格式化数值 / 金额 / 日期，文案可以存在 classpath 资源或数据库。
- **不适合**：需要 ICU 复数 / 性别 / 序数规则、前端 i18n 运行时、翻译管理后台、按语言做 URL 路由 —— 这些不在本模块范围（边界见 [docs/design.md](docs/design.md)）。
- **不改什么**：模块不定义 JSON 字段、不提供 HTTP 端点、不提供语言名译名表或格式化规则数据，这些都由 JDK 或消费方承担。

## 5 分钟快速开始

### 1. 加依赖

```xml
<dependency>
  <groupId>io.github.gollyhu</groupId>
  <artifactId>aifei-i18n</artifactId>
  <version>1.0.0-SNAPSHOT</version>
</dependency>
```

### 2. 最少配置

`app-config.txt` 只需一个必填键：

```properties
i18n.defaultLocale = zh-CN
```

### 3. 装配

```java
// 插件：解析 i18n.* 并装配门面
plugins.add(new I18nPlugin(prop));

// Web 入口：请求语言绑定（必须第一个 addHandler）
settings.addHandler(new I18nHandler<In, Out>(in -> in.getHeader("Accept-Language")));
```

### 4. 取一条文案

classpath 放 `i18n.properties`（默认语言文案）：

```properties
login.title=登录
hello=你好，{0}！
```

```java
I18nKit.message("login.title");           // → 登录
I18nKit.message("hello", "小明");         // → 你好，小明！
```

缺译不抛异常：未命中时返回 `key` 原文（此处即 `"login.title"`）。

## 常用用法

### 配置键（恰好 3 个）

| 配置键 | 含义 | 必填 / 默认 |
| --- | --- | --- |
| `i18n.defaultLocale` | 回退终点语言；没有显式语言、请求绑定语言时用它 | **必填**，缺失或非法即启动失败 |
| `i18n.locales` | 支持的语种白名单，仅用于请求语言过滤 | 可选；未配 = 不过滤，接受任意合法 BCP 47 |
| `i18n.sources` | 来源稳定名清单（逗号分隔），顺序即取值与回退顺序 | 可选；默认 `properties` |

`i18n.locales` 只过滤请求语言，不限制显式传入的 `Locale`，也不影响整包导出。

### 取文案

```java
// 1) 跟随「生效语言」：显式 → 请求上下文 → i18n.defaultLocale
I18nKit.message("login.title");
I18nKit.message("hello", "小明");

// 2) 显式指定语言（局部覆盖，不影响请求上下文）
I18nKit.message(Locale.forLanguageTag("en-US"), "login.title");

// 3) 生效语言与书写方向
Locale current = I18nKit.locale();   // 已规范化，永不返回 null
String dir = I18nKit.dir();          // ltr / rtl
```

- `I18nKit.message` 的 `Locale` 传 `null` 或 `Locale.ROOT` 都表示「未提供」，会走「请求上下文 → `i18n.defaultLocale`」。
- 格式化同理：`FormatKit` 每个方法都要求显式传 `Locale`，传 `null` 或 `Locale.ROOT` 表示未提供、走同一套生效语言。

### 取值规则

- **回退顺序**：先按目标语言、再按 `i18n.defaultLocale`，各自按 `i18n.sources` 的来源顺序查找；全部未命中返回 `key` 原文。空串是合法译文（命中即返回空串，不回退）。
- **插值**：只替换 `{0}` `{1}` `{2}` 这类严格序号占位符（无前导零，或就是 `0`），`args[n]` 即对应参数。缺参、`{01}`、`{name}`、`{0,number}`、未闭合的花括号原样保留；花括号不是转义语法，`{{0}}` 输出 `{Bob}`（内层 `{0}` 照常替换）；单引号不做转义。

### 整包下发（前端语言包）

`bundle(locale)` 导出某语言的全部文案，**必须显式给 `locale`**：

```java
Locale locale = I18nKit.locale();
LanguageBundle bundle = I18nKit.bundle(locale);
Map<String, Object> data = new LinkedHashMap<String, Object>();
data.put("locale", locale.toLanguageTag());   // 如 zh-CN
data.put("localeName", bundle.localeName());  // 如 中文 (中国)
data.put("dir", bundle.dir());                // ltr / rtl
data.put("messages", bundle.messages());      // key → 原文（含 {0}），按 key 升序
```

下发的 JSON（四字段，示例）：

```json
{
  "locale": "zh-CN",
  "localeName": "中文 (中国)",
  "dir": "ltr",
  "messages": { "login.submit": "提交", "login.title": "登录" }
}
```

整包导出「按来源可列举的范围」原样输出，**不补齐缺译**，也不做回退；文案值是原文（`{0}` 不替换）。`localeName` 与 `dir` 由 JDK 计算。

### 格式化

5 个方法，全部 `Locale` 首参：

```java
FormatKit.formatNumber(locale, 1234.5);                            // 千位 / 小数分隔符随语言
FormatKit.formatPercent(locale, 0.85);                             // 85%
FormatKit.formatCurrency(locale, 1234.5, "JPY");                   // 币种独立传，小数位随币种
FormatKit.formatDate(locale, new Date(), FormatStyle.LONG);        // 档位可传 null → MEDIUM
FormatKit.formatDateTime(locale, new Date(), zone, null);          // 时区独立传，与语言无关
```

- 币种、时区是独立参数，不从语言反推。`FormatStyle` 用 JDK 自带的 `java.time.format.FormatStyle`（SHORT / MEDIUM / LONG / FULL），传 `null` 按 `MEDIUM`。
- 入参为 `null`（值 / 币种 / 时区）或非法币种、非法时区都抛 `IllegalArgumentException`，不返回空串。
- `FormatKit` 的 `locale` 传 `null` / `Locale.ROOT` 表示未提供，走生效语言。

### 外部语种串 → `Locale`

```java
Locale locale = I18nKit.localeOf("zh_CN");   // → zh-CN
I18nKit.message(locale, "login.title");
```

`localeOf(String)` 是纯解析：`null`、空白、非法标签、`und` 都返回 `null`，不抛异常、不看 `i18n.locales` 白名单、不读写请求上下文，也不要求先装配插件。`zh_CN` / `zh-cn` 会被规整为 `zh-CN`，`ZH_hant_tw` 规整为 `zh-Hant-TW`。不要用它解析整个 `Accept-Language` 头（多语言声明走下面的请求绑定）。

## 深入使用

### 浏览器请求按语言切换整页

业务问题：让同一个页面对不同语言请求输出对应文案。

```java
// 1) 入口：从 query 或请求头取语种声明，交给 I18nHandler 绑定（必须第一个 addHandler）
settings.addHandler(new I18nHandler<In, Out>(in -> {
    String lang = in.getStr("lang");
    return lang != null ? lang : in.getHeader("Accept-Language");
}));

// 2) 业务服务：直接读生效语言，不需要自己解析请求参数
@Path("/order")
public class OrderService {
    @Path("page")
    public Out page() {
        Map<String, Object> model = new HashMap<String, Object>();
        model.put("title", I18nKit.message("page.title"));   // 按请求绑定的语言
        model.put("lang", I18nKit.locale().toLanguageTag()); // 输出给页面做 lang 属性
        model.put("dir", I18nKit.dir());
        return Out.ok().view("/order/index.html").data(model);
    }
}
```

`I18nHandler` 解析语种声明时取「首个合法且在 `i18n.locales` 白名单内」的语言：未配白名单时接受任意合法 BCP 47，非法片段跳过、继续看下一段；请求结束时无论成功或异常都会清理绑定，线程复用不串语言。

请求级语言与显式语言的区别：

| 写法 | 取值 | 适用场景 |
| --- | --- | --- |
| `I18nKit.message(key)` | 生效语言（请求绑定 → 默认） | 页面 / 接口按请求语言输出 |
| `I18nKit.message(locale, key)` | 显式语言 | 局部指定（如邮件固定发英文） |
| `I18nKit.locale()` | 生效语言 | 需要把语言回给前端或拼 SQL 时 |

### 后台改文案后立即生效（数据库来源）

业务问题：运营改了一条译文，要求下一个请求就能看到。

```properties
# app-config.txt
i18n.defaultLocale = zh-CN
i18n.sources = db,properties
```

建表 SQL（模块只读，DDL 由消费方执行）：

```sql
CREATE TABLE IF NOT EXISTS i18n_message (
  locale VARCHAR(32)   NOT NULL COMMENT '规范化后的 BCP 47 locale',
  msg_key VARCHAR(255) NOT NULL COMMENT '文案 key',
  content VARCHAR(4096) NOT NULL COMMENT '文案原文（含 {n} 占位符）',
  PRIMARY KEY (locale, msg_key)
) COMMENT='i18n 文案表（模块只读，DDL 由消费方执行）';
```

```java
@Path("/admin/i18n")
public class I18nAdminService {
    @Path("save")
    public Out save(In in) {
        Db.sql("UPDATE i18n_message SET content=? WHERE locale=? AND msg_key=?",
                in.getStr("value"), in.getStr("locale"), in.getStr("key")).update();
        I18nKit.refresh();          // 清模块缓存并刷新各来源
        return Out.ok("已保存");
    }
}
```

- 模块自身有 60 秒缓存；`I18nKit.refresh()` 立即清空并让每个来源自行刷新（`db` 每次查询即最新，`properties` 改值须重启）。
- `i18n.sources = db,properties` 表示先查库、库里没有再查 classpath 资源：改过的 key 立刻生效，未迁入库的 key 仍有兜底。

### 模板里取文案（Enjoy）

业务问题：服务端渲染的页面每个文案点都按当前语言输出。

```java
// 构造 Enjoy 引擎后注册一次
engine.addDirective("i18n", I18nDirective.class, true);
```

```html
<h1>#i18n('page.title')</h1>
<p>#i18n('hello', 'Bob')</p>                        <!-- Bob 是 {0} 参数 -->
<p>#i18n('hello', locale='ar-SA', 'Bob')</p>        <!-- 局部指定语言，不影响其它行 -->
<span dir="#(dir)">#(lang)</span>                   <!-- 语言 / 方向由服务层放模型后输出 -->
```

- 指令名固定为 `i18n`；`locale=` 是唯一具名参数，位置无关，其余按书写顺序为 `key` 与参数。
- 语言切换是请求级的：模板内没有页面级语言 / 方向状态指令；整页切换语言由请求重新绑定（见上文「浏览器请求按语言切换整页」），模型里的 `lang` / `dir` 用 `#(lang)` / `#(dir)` 输出。
- 指令最终调用 `I18nKit.message(locale, key, args)`，回退、规范化、插值与 Java 代码完全一致。

### 接入自定义来源（远程翻译服务 / 测试替身）

业务问题：文案不在 classpath 也不在数据库，而在外部系统。

```java
public class RemoteSource implements MessageSource {
    @Override
    public String name() {
        return "remote";
    }

    @Override
    public String get(String key, String locale) {
        return remoteClient.fetch(key, locale);   // 无译文返回 null，空串算命中
    }
}
```

```java
// 装配：显式注册来源，并在 i18n.sources 里按顺序声明稳定名
plugins.add(new I18nPlugin(prop).addSource(new RemoteSource()));
```

```properties
i18n.sources = remote,db,properties
```

- 稳定名应用内唯一，与保留名 `properties` / `db` 冲突会在启动时报错。
- 可选覆写 `list(locale)`（整包列举，返回 `null` 表示不支持，导出时跳过该来源并记 WARN）与 `refresh()`（默认无操作）。
- 来源抛运行时异常时只影响本次取值：记 WARN 后继续查后续来源。

## 高级使用

- **整包导出的边界**：`bundle(locale)` 只合并「支持整包列举」的来源，先命中先返回、key 按字符串升序；导出不受请求绑定语言影响。某个语言只有少量文案时，整包就只含这些 key（不含默认语言的补齐）。
- **跨 JDK 行为**：同一 JDK 内格式化稳定，跨 JDK 差异由 JDK 语言数据决定。Java 8 默认 locale provider 为 JRE、Java 9+ 为 CLDR，建议统一加 `-Djava.locale.providers=CLDR`。
- **jlink 裁剪**：`dir` 判定用 `java.awt.ComponentOrientation`（`java.desktop` 模块），非英语的语言名与格式化数据在 `jdk.localedata` 模块。Java 9+ 裁剪运行时镜像须同时保留 `java.desktop` 与 `jdk.localedata`：缺前者 `dir` 降级为 `ltr` 并记 WARN；缺后者非英语 `localeName()` 与格式化回落英文数据（如 `ja-JP` 的 `localeName` 回落为 `Japanese (Japan)`）。两者都不影响取文案与导出；Java 8 不受影响。
- **装配生命周期**：`I18nPlugin.start()` 幂等；`stop()` 后取文案 / 导出 / 刷新抛 `IllegalStateException`（「i18n 未装配或已停止，请先注册 I18nPlugin」）；启动失败时不会留下半装配状态。
- **`I18nHandler` 取值器异常**：取值 lambda 抛运行时异常时按「未绑定」处理（落默认语言），不影响业务请求；下游异常原样向上传播，`finally` 照常清理。

## 注意事项与技术难点

- **异常类型**：配置缺失 / 非法、来源重名 / 未注册、未装配调用统一 `IllegalStateException`；入参非法（`key` 空白、`bundle` 的 `locale` 缺失、格式化 `null` 值）统一 `IllegalArgumentException`。
- **`key` 无魔法**：`key` 就是整串，`|` 是普通字符，不做「key|默认文本」拆分；未命中要兜底请在调用处自行判断。
- **`message(null, key)` 不可用**：`message(String, Object...)` 与 `message(Locale, String, Object...)` 两个重载会让 `null` 产生编译歧义；「未提供语言」请直接省略首参。
- **插值局限**：只认 `{n}`，不认 `{0,number}`、不做单引号转义、不递归替换（替换后的值不再解析）；需要格式化请先 `FormatKit` 再作为参数传入。
- **缓存**：模块内文案缓存固定 60 秒 TTL，不提供配置项；运维改库后要立刻生效，请在写入方调用 `I18nKit.refresh()`。
- **`properties` 改值须重启**：语言包按需载入后驻留内存，`refresh()` 对它无操作；`db` 来源每次查询即最新。
- **`localeOf` 与 `forLanguageTag` 的区别**：`Locale.forLanguageTag("zh_CN")` 返回无语言的 `und`（等价未提供）；`I18nKit.localeOf("zh_CN")` 返回 `zh-CN`。不要对 `Accept-Language` 这类多值串用 `localeOf`（会返回 `null`），也不要对 `forLanguageTag` 传入多值串（会被截断）。
- **整包 `locale` 必填**：`bundle(null)` 或 `bundle(Locale.ROOT)` 抛 `IllegalArgumentException`，不适用「未提供」语义；调用前用 `I18nKit.locale()` 取当前语言。

## 参考

- 文案来源：`i18n.properties` 承载 `i18n.defaultLocale` 的文案；`i18n_<locale>.properties`（`-` 换 `_`，如 `i18n_zh_CN.properties`）承载各语言。默认语言同时存在 `i18n_<defaultLocale>.properties` 时，同名 key 以后者为准。文件均 UTF-8、`key=value`；资源缺失按空处理、不报错。
- `db` 表结构：`i18n_message(locale, msg_key, content)`，主键 `(locale, msg_key)`；查询全部参数化，模块不执行 DDL。只读查询使用框架 `Db`（`cn.aifei:aifei-db`，`provided`，消费方自带）。
- 两个默认来源一览：

  | 稳定名 | 依赖 | 整包列举 | 运行期刷新 |
  | --- | --- | --- | --- |
  | `properties` | 零第三方 | 支持 | 不支持（须重启） |
  | `db` | aifei-db（随 aifei） | 支持 | 支持（每次查询即最新） |

- 异常消息逐字表、门禁与内部结构见 [docs/design.md](docs/design.md)；开发约束见 [AGENTS.md](AGENTS.md)；测试与验证见 [docs/testing.md](docs/testing.md)。
- 可运行示例见 [aifei-i18n-demo](../aifei-i18n-demo/README.md)。

## 极简设计

- **6 个公共类型封顶**：取文案 / 导出 / 当前语言只用 `I18nKit` 的 7 个方法，格式化只用 `FormatKit` 的 5 个方法，取值对象只有 `LanguageBundle` 三个访问器，扩展点只有 `MessageSource` 一个接口。
- **语言用 JDK 原生 `Locale`**：公共面统一 `java.util.Locale`，不造自定义 Locale 或上下文对象；唯一的字符串入口是 `I18nKit.localeOf(String)` 解析器。
- **规则只有一个出处**：回退顺序、生效语言判定、语种串规范化与校验、插值、整包排序、方向判定都只在模块内一处实现，门面与来源不复制。
- **不造配置与数据**：配置键恰好 3 个、无启用开关；格式化与方向规则全部来自 JDK，不自建模式串、货币表或方向表；缓存 TTL 固定 60 秒。
- **不做清单明确**：不做前端运行时、复数 / 性别 / 序数、翻译后台、URL 路由与热重载编排，只留扩展点。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
