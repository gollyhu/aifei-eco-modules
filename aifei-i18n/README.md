# aifei-i18n

面向 aifei 应用的国际化 SDK：**后端按 `key + locale` 取单条文案、前端按 `locale` 取整包语言包**，
并把「当前生效 Locale」贯通到 JDK 的数值 / 货币 / 日期格式化。文案来源**开放扩展**，模块自带
`properties` / `db` / `kv` 三个默认件，运行期可刷新。

- 坐标：`io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT`
- Java 8（class major 52）；`aifei` 为 `provided`，消费方自带
- 零第三方 compile 依赖

## 一、它能做什么

> **模块定位与边界（基线）**：底座只做四件事，并做到极致、冻结边界——**locale 贯通的取文案 + 整包下发 + JDK 格式化 + 开放来源**；其余全部以扩展点形式交给业务方。
>
> - **做什么**：单条取文案（唯一回退链、缺译不 500、支持调用点兜底文案）、整包语言包下发（四字段 JSON、`messages` 稳定排序、与单点同源）、Locale 贯通到 JDK 数值/百分比/货币/日期格式化（零自建规则数据）、来源开放扩展（实现 `MessageSource` 显式注册即可，零改模块代码）。
> - **不做什么**（交给业务方，底座只留挂点）：复数 / 性别 / 序数 / 语境形态、度量衡换算、前端 i18n 运行时与 TypeScript key 类型检查、语言切换 UI 与全局状态、URL 路径 / 子域名 / 浏览器语言识别、热重载触发编排。挂点分别是自定义 `MessageSource` 拆 key、`#lang(tag)` / `message(locale, key, defaultMessage, args)` 显式传 locale、`Accept-Language` + `LocaleExtractor`、四字段 JSON 契约、业务侧显式 `I18nKit.refresh()`。
> - **冻结边界**：公共面精确 9 类型、恰好 4 个配置键、回退链唯一不可配、Java 8 class major 52。

1. 单条取文案，自带唯一回退链：`按 locale 逐来源 → 默认 locale 逐来源 → 返回 key 原文`，缺译永不 500。
2. 未命中可就地给兜底文案（`defaultMessage` / 模板 `default=`），命中时兜底文案被完全忽略。
3. 纯 `{n}` 位置占位插值（缺参占位符原样保留，单引号不做转义）。
4. Locale 四级优先级：`显式 > 上下文 > Accept-Language > i18n.defaultLocale`。
5. 前端整包语言包导出：四字段固定、`messages` key 稳定排序，与后端单点取文案同源同值。
6. 数值（含百分比）/ 货币 / 日期 / 日期时间格式化薄门面共 7 个方法，全部 `locale` 首参；档位 SHORT/MEDIUM/LONG/FULL（`null` 与省略均按 MEDIUM）。
7. 来源开放扩展：实现 `MessageSource` 并显式注册即可，零改模块代码。

## 二、快速开始

### 1. 装配插件

在应用的 `config(Plugins plugins)` 中：

```java
plugins.add(new I18nPlugin(prop));
```

自定义来源（按稳定名在 `i18n.sources` 中声明顺序参与叠加）：

```java
plugins.add(new I18nPlugin(prop).addSource(new MyRemoteSource()));
```

### 2. 配置键（恰好 4 个，无启用开关）

| 配置键 | 含义 | 必填 / 默认值 |
| --- | --- | --- |
| `i18n.defaultLocale` | 回退链终点语种；无显式 / 上下文 / 请求头时的生效语种 | **必填**，缺失即启动失败 |
| `i18n.locales` | 支持语种列表（请求头匹配白名单） | 可选；未配置 = 不设白名单，接受任意合法 BCP 47 |
| `i18n.sources` | 来源稳定名有序清单，顺序即叠加与回退顺序 | 可选；默认仅 `properties` |
| `i18n.cache.ttlMillis` | db / kv 懒缓存 TTL（毫秒） | 可选；默认 `60000`；`≤ 0` 不缓存 |

> `i18n.locales` 仅用于请求头过滤，**不阻断显式 locale 的整包导出**；导出合法性只要求显式 locale 是合法 BCP 47。

### 3. 后端取文案

取文案只有两个入口：单参便捷 `message(String key)` 与全量定式 `message(String locale, String key, String defaultMessage, Object... args)`。

```java
String title  = I18nKit.message("login.title");                         // 便捷形态：locale 走四级优先级
String hello  = I18nKit.message("zh-CN", "hello", null, "Bob");         // 显式 locale + {0} 插值
String hello2 = I18nKit.message(null, "hello", "你好 {0}", "Bob");      // locale 未提供 + 调用点兜底文案
String raw    = I18nKit.message("zh-CN", "no.such.key", null);          // 未命中且无兜底 → key 原文
I18nKit.refresh();                                                      // 后台改文案后全清缓存
```

- `message(key)` **严格等价**于 `message(null, key, null)`：无显式 locale、无兜底文案、无插值参数。需要参数或兜底文案时必须走全量定式。
- `locale` 可 `null` / 空白（= 未提供，走四级优先级）；**非空非法**（如 `zh_CN_`）→ `IllegalArgumentException`。
- `defaultMessage` 可 `null`（= 无兜底）；空串是合法兜底文案。
- 未命中且无兜底时返回 `key` 原文（DEBUG 日志），不抛异常；来源运行期故障（DB 超时 / KV 不可用）WARN 后继续回退。

> **插值口径（纯 `{n}`）**：只替换严格形态 `{十进制数字}`（`{0}`、`{1}`…），替换值为 `String.valueOf(args[n])`。缺参、非严格形态（`{00}`、`{ 0 }`、`{0,number}`）、未闭合一律**原样保留、不抛**；**单引号不做转义**（`don't` 输出 `don't`）；`args[n]` 为 `null` 时输出字面量 `null`。需要本地化数字 / 日期时，先用 `FormatKit` 产出字符串再把结果作为参数传入。

### 4. Web 入口绑定（必须第一个 addHandler）

框架 `Input` 无 header 访问 API，消费方自定义 Input 暴露 header 后以 lambda 提供：

```java
settings.addHandler(new I18nHandler<InputImpl, OutputImpl>(
        input -> input.getHeader("Accept-Language")));   // 必须第一个 addHandler
plugins.add(new I18nPlugin(prop));
```

Handler 在请求进入时解析首个受支持语种并绑定上下文，`finally` 无条件清理，线程复用不串语言。

### 5. 前端语言包下发

模块不提供 HTTP 端点。消费方 Just Service 一行把语言包写成 JSON：

```java
LanguageBundle bundle = I18nKit.bundle("zh-CN");   // 显式 locale，不受上下文影响
// 将 bundle.locale() / localeName() / dir() / messages() 写为 JSON 响应
```

JSON 契约（四字段固定，`messages` 为有序映射、value 恒为原文字符串、`{n}` 不替换）：

```json
{
  "locale": "zh-CN",
  "localeName": "中文（中国）",
  "dir": "ltr",
  "messages": { "login.title": "登录", "login.submit": "提交" }
}
```

- `locale`：规范化后的 BCP 47 tag（`zh_CN` → `zh-CN`、`zh-hant-tw` → `zh-Hant-TW`）。
- `localeName`：JDK `Locale#getDisplayName(该Locale)`，模块不含语言名译名表。
- `dir`：`ltr` / `rtl`，只由 JDK `ComponentOrientation` 判定，无自建方向表。

> **整包导出边界**：`bundle(locale)` 的 `locale` **必须显式**（`null` / 空白 / 非法均 IAE，不适用「未提供」语义）；按来源可列举范围**原样输出、不补齐缺译**。「逐来源 → 默认 locale → key 原文」的唯一回退链**只在单条取文案路径**（`I18nKit.message` / `#i18n`）生效，不作用于整包导出。例如某 locale 仅收录少量 key，整包就只导出这些 key，不会用默认 locale 补齐。不可列举来源（如 `kv`）整包跳过 + WARN，单点取仍可用。

### 6. 格式化

7 个方法，全部 `locale` 首参、可 `null` / 空白（走四级优先级）；日期类再带可省略的档位维度（省略或 `null` → MEDIUM）。

```java
FormatKit.formatNumber("de-DE", 1234.5);                     // 千位 / 小数分隔符随 locale
FormatKit.formatPercent("en-US", 0.85);                      // 85%
FormatKit.formatCurrency("zh-CN", 1234.5, "JPY");            // 币种独立参数，小数位随币种
FormatKit.formatDate("en-US", new Date());                   // 省略档位 → MEDIUM
FormatKit.formatDate("en-US", new Date(), DateStyle.LONG);   // 显式档位
FormatKit.formatDateTime("zh-CN", new Date(), TimeZone.getTimeZone("Asia/Shanghai"));            // 省略档位 → MEDIUM
FormatKit.formatDateTime("zh-CN", new Date(), TimeZone.getTimeZone("Asia/Shanghai"), DateStyle.FULL);
```

维度正交：币种、时区是独立参数，不从 locale 反推；日期类四档与 JDK `FormatStyle` 一一对应；
默认 MEDIUM 为硬编码契约，不占配置键。非法币种 / 时区 / `null` 值 / `null` 币种 / `null` 时区抛 `IllegalArgumentException`（`style=null` **不抛**，按 MEDIUM 处理）。

## 三、三个默认来源

| 稳定名 | 依赖 | 全量列举 | 运行期刷新 | 说明 |
| --- | --- | --- | --- | --- |
| `properties` | 零第三方 | 支持 | 不支持（须重启） | classpath 多文件 `i18n.properties` + `i18n_<locale>.properties`，按 locale 按需载入并缓存 |
| `db` | 框架内核（随 aifei） | 支持 | 支持 | 只读、参数化查询、不执行 DDL |
| `kv` | `aifei-cache`（optional） | 不支持 | 支持 | 不可列举时整包导出跳过 + WARN |

### properties 资源格式

遵循 JDK 标准多文件命名（UTF-8，每行 `key=value`，注释以 `#` 或 `!` 开头）：

- **默认语言**：classpath 根下 `i18n.properties`，承载 `i18n.defaultLocale` 的文案；
- **各语种**：`i18n_<locale>.properties`，文件名中的 locale 由规范化 tag 把 `-` 换成 `_`
  （`zh-CN` → `i18n_zh_CN.properties`，`ja-JP` → `i18n_ja_JP.properties`）。

```properties
# i18n.properties —— 默认语言（i18n.defaultLocale = zh-CN）
login.title=登录
login.submit=提交
```

```properties
# i18n_zh_CN.properties —— zh-CN（同名 key 覆盖默认语言文件）
login.title=登录（中文）
```

```properties
# i18n_ja_JP.properties —— ja-JP
login.title=ログイン
login.submit=送信
```

要点：

- locale 文件按传入 locale **精确拼资源名 + 按需加载 + 内存缓存**，不做 classpath 目录/JAR 扫描，
  也不做 JDK 候选链（`zh` 不会回退到 `zh_CN`，反之亦然）。
- 默认语言若同时存在 `i18n_<defaultLocale>.properties`，**后者同名 key 覆盖前者**。
- 整包导出（`list(locale)`）只输出该 locale 文件自身掌握的 key，**不补齐默认语言缺译**。

> **重要：`properties` 来源改值须重启应用才生效**（语言包加载后驻留内存快照，`refresh()` 为空操作；
> 属既定行为而非缺陷）。`db` / `kv` 来源支持运行期刷新，但模块自身**无定时任务 / 文件监听 / 热重载**，
> 须由业务侧**显式调用 `I18nKit.refresh()`** 才生效（如管理后台保存译文后触发）。需要周期刷新时，
> 业务侧用 `aifei-job` 注册定时任务调 `I18nKit.refresh()` 即可——模块不新增配置键、公共面或跨模块依赖。

### db 来源建表 SQL（模块只读，DDL 由消费方执行）

```sql
CREATE TABLE IF NOT EXISTS i18n_message (
  locale VARCHAR(32)   NOT NULL COMMENT '规范化后的 BCP 47 locale',
  msg_key VARCHAR(255) NOT NULL COMMENT '文案 key',
  content VARCHAR(4096) NOT NULL COMMENT '文案原文（含 {n} 占位符）',
  PRIMARY KEY (locale, msg_key)
) COMMENT='i18n 文案表（模块只读，DDL 由消费方执行）';
```

### kv 来源依赖

`kv` 来源依赖 `io.github.gollyhu:aifei-cache`（`optional`，不向下游传递），消费方须显式引入：

```xml
<dependency>
  <groupId>io.github.gollyhu</groupId>
  <artifactId>aifei-cache</artifactId>
  <version>1.2.0-SNAPSHOT</version>
</dependency>
```

已声明 `kv` 但 classpath 无 aifei-cache → 启动失败（消息含稳定名 `kv`），不静默退回 `properties`。
未声明 `kv` 时，即便 classpath 无 aifei-cache 也不影响启动。

## 四、接入自定义来源

1. 实现 `MessageSource`：`name()` 返回唯一稳定名（不与 `properties` / `db` / `kv` 冲突）；
   `get(key, locale)` 返回译文（`null` = 无译文，空串 = 命中）；按需覆写 `list(locale)`（可列举）/ `refresh()`。
2. 装配：`plugins.add(new I18nPlugin(prop).addSource(new MySource()))`。
3. 在 `i18n.sources` 中按需要的顺序声明稳定名，如 `i18n.sources=mySource,properties`。
4. 模块源码与 pom 零改动；仅 `list()` 缺失时整包导出跳过该来源 + WARN。

## 五、locale 规范化与格式化一致性

- **规范化**：任何 locale 入参先 `_`→`-`、语言码小写、地区码大写、脚本码首字母大写，再参与匹配 / 缓存 / 导出。
- **`null` / 空白 locale**：取文案与格式化路径视为「未提供」，走四级优先级、**不抛**；`bundle(locale)` 例外，`null` / 空白 / 非法一律 `IllegalArgumentException`。
- **非空非法 locale**（如 `zh_CN_`）→ `IllegalArgumentException`；**请求头非法片段** → 静默忽略并继续回退。
- **跨 JDK 差异**：同一 JDK 内格式化稳定；跨 JDK 差异由 JDK 自带 locale 数据决定，模块不承诺字节级一致。
  Java 8 默认 locale provider 为 JRE，Java 9+ 默认 CLDR——**推荐统一指定**：

  ```bash
  -Djava.locale.providers=CLDR
  ```

- **jlink 裁剪提示**：`dir` 判定使用 `java.awt.ComponentOrientation`（位于 `java.desktop` 模块）。
  Java 9+ 用 jlink 裁剪运行时镜像时**须保留 `java.desktop`**，否则 `dir` 判定不可用，模块会降级为 `ltr` + WARN，
  不阻断导出；Java 8 无模块系统不受影响。

## 六、调用点兜底文案（`defaultMessage` / `default=`）

未命中来源时，可在调用点就地给出兜底文案：后端用 `defaultMessage` 形参，模板用 `default=` 具名参数。
两者**语义完全一致**（模板层只是把 `default=` 的值透传给 `defaultMessage`）。

```java
I18nKit.message("zh-CN", "greet", "你好 {0}", "Bob");   // 命中 → 译文；未命中 → "你好 Bob"
I18nKit.message("zh-CN", "greet", "你好 {0}");          // 未命中且无参 → "你好 {0}"（占位符原样保留）
```

| 场景 | 结果 |
| --- | --- |
| 命中译文 | **完全忽略**兜底文案，返回「译文 + `args` 插值」 |
| 未命中且兜底文案非 `null` | 返回「兜底文案 + `args` **正常插值**」（如 `你好 {0}` + `Bob` → `你好 Bob`） |
| 未命中且兜底文案为 `null` | 返回 `key` 原文、**不插值**（`raw{0}` 原样输出） |
| 兜底文案为空串 | 合法兜底文案，未命中返回 `""` |
| `key` 含竖线 `\|` | 竖线是**普通字符**，按整串查询（不切分、不当默认文案分隔符） |
| `args` 为 `null` / 空数组 | 等价无参数（占位符原样保留） |

- **单引号与格式类型**：兜底文案与译文走**同一套**纯 `{n}` 插值——单引号原样、`{0,number}` 原样保留（需格式化请先 `FormatKit` 再传参）。
- **整包导出不含兜底文案**：`bundle(locale)` 只下发来源数据；兜底文案是调用点保障，不是来源数据。
- **缓存与日志**：缓存键与未命中 DEBUG 日志只含 `key` 与生效 `locale`，不含兜底文案。
- **仍须维护来源**：兜底文案是未命中的最后一道保障，不能替代资源条目——否则其他语种拿不到译文，会造成资源漂移。

## 七、Enjoy 模板指令（可选，非承诺 API）

面向使用 Enjoy 做服务端渲染的应用，模块在 `enjoy/directive/` 提供三条指令。它们依赖
`aifei` 已内含的 `cn.aifei:aifei-enjoy`，**零新增依赖坐标**；Enjoy 类型不进入任何公共签名。
构造引擎后注册一次即可：

```java
DirectiveRegistrar.register(engine);   // 一次注册 i18n / lang / dir，keepLineBlank=true
```

| 指令 | 用法 | 语义 |
| --- | --- | --- |
| `#i18n(...)` | `#i18n('hello', locale='ar-SA', 'Bob')` / `#i18n('greet', default='你好 {0}', 'Bob')` | 取文案；`locale=` / `default=` 两个具名参数**位置无关**（可置首 / 中 / 尾），其余按书写顺序：首个为 `key`、其后为 `{0}`/`{1}`… 参数；具名参数重复、缺 `key`、`locale` 非空非法 → IAE |
| `#lang()` / `#lang('xxx')` | 无参读、单参写 | 读当前生效 locale；写页面级默认语言（其后无 `locale=` 的 `#i18n` 跟随） |
| `#dir()` / `#dir('xxx')` | 无参读、单参写 | 读页面方向（`ltr`/`rtl`）；显式写只接受 `ltr`/`rtl`，其它 → IAE；判定只走 JDK，无自建方向表 |

```html
<h1>#i18n('page.title')</h1>                                    <!-- 无参形态：输出译文原文 -->
<p>#i18n('hello', 'Bob')</p>                                    <!-- Bob 是 args[0]，不是兜底文案 -->
<p>#i18n('hello', locale='ar-SA', 'Bob')</p>                   <!-- 单条局部覆盖语言 -->
<p>#i18n('greet', default='你好 {0}', 'Bob')</p>                 <!-- 未命中 → 你好 Bob；命中则忽略 default -->
```

- **位置参数恒为 `key, args...`**：第 2 个位置**永远**是 `args[0]`，永不被当作兜底文案（既有模板零改动）。
- **语言取值唯一优先级链**：局部 `locale=`（单条覆盖） > 页面级 `#lang('xxx')` > 当前生效 locale（`#lang()`）。
  局部覆盖只影响该条文案、不改写页面默认值；三条指令最终都分发到 `I18nKit.message(locale, key, defaultMessage, args)` 单一入口，回退 / 规范化 / 插值零复制。
- **`locale=''`（纯空白）**视为未提供 → 走页面级 / 当前生效 locale，**不抛**；但 `#lang('')` 仍 IAE（`#lang` 行为不变）。
- **`default=`** 未命中的兜底文案，与 `defaultMessage` 同口径（空串合法、非字符串值按 `String.valueOf`）；命中时被忽略。
- 位置参数中的字符串字面量 `"locale='x'"` / `"default='x'"` 是普通参数，不会被误判为具名参数。

### ⚠ 页面级状态的 clear 责任（必须遵守）

`#lang('xxx')` / `#dir('xxx')` 把页面级状态存在独立的 `DirectivePageState` ThreadLocal（**不动请求级
`LocaleContext`**）。指令是散点调用、无统一结束点，因此**消费方必须在渲染入口负责清理**，否则线程池复用线程会串页：

```java
DirectivePageState.clear();                 // 渲染前先清，防上次残留
try {
    DirectivePageState.setPageLang(reqLang); // 或由模板顶部 #lang(lang) 设置
    engine.getTemplate(view).render(data, out);
} finally {
    DirectivePageState.clear();              // 无条件清理，异常路径同样生效
}
```

`DirectiveRegistrar` / `DirectivePageState` / `DirectiveSupport` 与三条指令类均为 `enjoy.directive`
下的非承诺 API（可 public 供注册，不计入公共面 9 类型）。完整可运行示例见 `aifei-i18n-demo`。

## 八、从旧版迁移

> 本模块**未正式发布**，不提供兼容层、不留 `@Deprecated` 转发、不写迁移期双入口。旧调用**全部不可编译**，属编译期即可发现的破坏。

### 1. 取文案

| 旧写法 | 新写法 |
| --- | --- |
| `I18nKit.local(x).message(k, a)` | `I18nKit.message(x, k, null, a)` |
| `I18nKit.local(x).message(k)` | `I18nKit.message(x, k, null)` |
| `I18nKit.message(k, a)` | `I18nKit.message(null, k, null, a)` |
| `I18nKit.message(k)` | `I18nKit.message(k)`（不变） |
| `I18nKit.bundle(localeTag)` | `I18nKit.bundle(locale)`（仅形参名变） |
| `import cn.hg.aifei.i18n.Localizer` | 删除 import；链式载体已不存在 |

### 2. `k|默认` → `defaultMessage`

```java
// 旧：key 内联默认文本
I18nKit.local("zh-CN").message("greet|你好 {0}", "Bob");
// 新：兜底文案走独立形参
I18nKit.message("zh-CN", "greet", "你好 {0}", "Bob");
```

```html
<!-- 旧 -->
#i18n('greet|你好 {0}', 'Bob')
<!-- 新：模板用 default= 具名参数 -->
#i18n('greet', default='你好 {0}', 'Bob')
```

`|` 从此是**普通字符**：`message("zh-CN", "a|b", null)` 按整串 `a|b` 查询，不再切成「真 key + 默认文本」。

### 3. `FormatKit` 旧 → 新（全部改为 locale 首参）

| 旧调用 | 新调用 |
| --- | --- |
| `formatNumber(v)` | `formatNumber(null, v)` |
| `formatNumber(v, l)` | `formatNumber(l, v)` |
| `formatPercent(r)` | `formatPercent(null, r)` |
| `formatPercent(r, l)` | `formatPercent(l, r)` |
| `formatCurrency(a, code)` | `formatCurrency(null, a, code)` |
| `formatCurrency(a, code, l)` | `formatCurrency(l, a, code)` |
| `formatDate(v)` | `formatDate(null, v)` |
| `formatDate(v, l)` | `formatDate(l, v)` |
| `formatDate(v, style)` | `formatDate(null, v, style)` |
| `formatDate(v, style, l)` | `formatDate(l, v, style)` |
| `formatDateTime(v, zone)` | `formatDateTime(null, v, zone)` |
| `formatDateTime(v, zone, l)` | `formatDateTime(l, v, zone)` |
| `formatDateTime(v, zone, style)` | `formatDateTime(null, v, zone, style)` |
| `formatDateTime(v, zone, style, l)` | `formatDateTime(l, v, zone, style)` |

约定：`l` = locale、`v` = 值、`r` = 比例、`a` = 金额、`code` = 币种、`zone` = 时区、`style` = 档位。

### 4. 语义变更（签名相同、行为不同——最易被忽略）

| 变更点 | 旧行为 | 新行为 |
| --- | --- | --- |
| `locale` 传空串 | `IllegalArgumentException` | 视为未提供、走四级优先级、**不抛**（`bundle` 例外仍 IAE） |
| `key` 含竖线 `\|` | 按第一个竖线切分 | 普通字符，整串查询 |
| 未命中 + 兜底文案 | 兜底文案里的 `{n}` 被**清空** | 按 `args` **正常插值** |
| 未命中 + 无兜底 + 传 `args` | 对 `key` 原文插值 | 返回 `key` 原文、**不插值** |
| 单引号 | 走 `MessageFormat` 转义（`don't` → `dont`，须写 `don''t`） | **原样输出**（`don't` → `don't`）；文案里的 `don''t` 须改回 `don't` |
| `{0,number}` / `{0,date}` | 按 JDK 格式类型渲染 | **原样保留**；改为先 `FormatKit.formatNumber(locale, v)` / `formatDate(locale, v)`，再把结果作为参数传入 |
| 模板 `#i18n(..., locale='')`（旧写法即 `lang=''`） | IAE | 视为未提供 → 页面级 / 当前生效 locale（`#lang('')` 仍 IAE） |
| 模板 `default=` | 参数不存在 | 新增能力：命中忽略、未命中按 `args` 插值（既有写法无需改动） |

### 5. 模板具名语言参数 `lang=` → `locale=`

模板文本级破坏（**编译期不报错**，必须在模板里全量改名）：

| 旧写法 | 新写法 |
| --- | --- |
| `#i18n('hello', lang='zh-CN', 'Bob')` | `#i18n('hello', locale='zh-CN', 'Bob')` |
| `#i18n(lang='zh-CN', 'hello', 'Bob')`（具名置首） | `#i18n(locale='zh-CN', 'hello', 'Bob')` |
| `#i18n('hello', 'Bob', lang='zh-CN')`（具名置尾） | `#i18n('hello', 'Bob', locale='zh-CN')` |

- **三种位置写法都要替换**：`locale=` 与 `default=` 一样位置无关（可置首 / 中 / 尾），改名不限位置。
- **残留 `lang=` 不会报错**：旧 `lang=` 会退化为「未知具名参数」按位置参数处理，**静默产出错误文案**，只能靠模板全量改名或构建期静态扫描兜底。
- **`#lang()` 指令名不变**：`#lang()` / `#lang('xxx')` 是页面语言指令（对应 HTML 的 `lang` 属性），指令名与注册名**仍为 `"lang"`**，本次只改 `#i18n` 的具名参数名；`#lang('')` **仍 IAE**。
- **不变项**：`#lang()` / `#lang('xxx')` 指令名与注册名 `"lang"`、`#lang('')` 仍 IAE、`default=` 具名参数、位置参数 `key, args...`（第 2 位置恒为 `args[0]`，`#i18n('hello','Bob')` 中 `Bob` 仍是 `args[0]`）。
- **不受影响**：HTML 属性 `<html lang="zh-CN">`、查询参数 `?lang=zh-CN` 与本改名无关。

### 6. 迁移自查清单

- 全局搜索 `local(`、`Localizer`、`localeTag`：结果为 0 才算迁完。
- 全局搜索 `#i18n` 调用里的旧具名参数 `lang=`（正则参考 `#i18n\([^)]*\blang\s*=`）：结果为 0 才算迁完；HTML `lang="..."` 与 `?lang=` 命中不算。
- 全局搜索 `message(` 的实参个数：旧两参形态（`key, args`）必须补成四参定式。
- 全局搜索 `formatNumber(` / `formatPercent(` / `formatCurrency(` / `formatDate(` / `formatDateTime(`：全部改为 locale 首参。
- 全局搜索文案里的单引号双写 `''`：改回单写（新插值不做单引号转义）。
- 全局搜索文案里的 `{0,number}` / `{0,date}`：改为 `FormatKit` 预格式化后再传参。

## 九、公开 API

根包 6 个公共类型：`I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle` / `DateStyle` / `I18nException`；
`web` 包 2 个：`I18nHandler` / `LocaleExtractor`；`aifei` 包 1 个：`I18nPlugin`，合计 **9 个**。

```java
public final class I18nKit {
    public static String message(String key);
    public static String message(String locale, String key, String defaultMessage, Object... args);
    public static LanguageBundle bundle(String locale);
    public static void refresh();
}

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

公共签名只出现 JDK 与本模块类型（框架类型仅出现在 `web` 接入与 `aifei` 装配包、以及 `enjoy.directive` 指令实现）。
`I18nKit` 无链式载体、无中间对象：取文案只有上述两种入口。

## 十、构建与验证

```bash
cd aifei-i18n
mvn clean verify      # 官方验证口径：0 failure / 0 error
mvn -DskipTests clean install   # 装本地仓库，供 demo / 消费方引用
```

`mvn clean verify` 含两套架构门禁：`ArchitectureBoundaryTest`（14 例源码文本 + 反射门禁，含「旧契约残留为零」）
与 `ClassFileVersionTest`（全部 class major 52）。门禁须在模块根执行（surefire 已固定工作目录）。
