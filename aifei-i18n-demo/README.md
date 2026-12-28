# aifei-i18n-demo

aifei-i18n 的示例工程（**示例工程，不发布**，版本 `1.0.0`），用**真实 Enjoy 引擎**渲染演示 `#i18n` 指令与语言包下发，全程离线（端口 18170）。

> 启动前先把库安装到本地仓库：`cd ..\aifei-i18n && mvn -q -DskipTests clean install`。

## 启动

```bat
start-demo.bat        :: 编译 + 组 classpath，HTTP 监听 18170，Windows
stop-demo.bat         :: 按端口 18170 结束进程，Windows
```

```bash
./start-demo.sh       # 同上，Linux / macOS
./stop-demo.sh        # 同上，Linux / macOS
```

验证地址：<http://localhost:18170/>——根路径返回 200 跳转页（meta refresh），自动进入 `/i18n/demo/page`；直达地址 <http://localhost:18170/i18n/demo/page>。

## 端点

| 端点 | 说明 |
| --- | --- |
| `GET /i18n/demo/page?lang=xx` | 演示主页面（`I18nDemoService.page()`，真实 Enjoy 渲染），`lang` 可选（首屏落 `i18n.defaultLocale=zh-CN`）；页面 model 带生效 locale 元数据 |
| `GET /i18n/demo/bundle?lang=xx` | 语言包四字段 JSON（`locale`/`localeName`/`dir`/`messages`），前端控件文案来源 |
| `GET /i18n/demo/rtl?lang=ar-SA` | RTL iframe 页，`?lang=ar-SA` 绑定请求语言后 `#i18n(key)` 与 `#(dir)` 按 ar-SA 渲染 |
| `GET /i18n/demo/money?lang=xx&amount=yy` | `FormatKit.formatCurrency(locale, amount, currencyCode)`，符号/小数位由 JDK 产出（英文显美元符，不写死） |
| `GET /i18n/demo/header`（头 `Accept-Language: ja-JP`） | 请求头经 `I18nHandler` 绑定 locale，文案自动切换（demo 只用公开 API） |
| `GET /i18n/demo/editable?lang=xx` | Db 中该 locale 已有 key 列表 `{locale, items:[{key,value}]}`，供编辑区回填 |
| `POST /i18n/demo/save?lang=xx` | JSON `{key,value}`：只 UPDATE 已有行，命中后 `I18nKit.refresh()`；未命中/参数空白返回 fail |

## Db 热重载

`i18n.sources = db,properties`：db 优先、properties 兜底；`I18nDbSeed` 启动时把 classpath 多文件语言包迁入 H2 内存库 `i18n_message`，首屏文案与纯 properties 模式一致。主页面底部编辑区选中 key、改值保存后整页重载即可看到新文案。

- `/editable` 只列 Db 表中已有 key；`/save` 只执行 `UPDATE`，不新增 key。
- UPDATE 成功后立即 `I18nKit.refresh()` 清 TTL 缓存，否则 60 秒内仍读旧值。
- 内存库 `DB_CLOSE_DELAY=-1` 随 JVM 存活、**重启复位**；需要持久化时把 `I18nDbSeed` 的 JDBC URL 改为文件库（如 `jdbc:h2:./i18n-demo-db;MODE=MySQL;DATABASE_TO_LOWER=TRUE`），建表与迁移逻辑不变。
- SQL 全部参数化；若手工写 SQL 字面量，单引号须用 `''` 转义。

## 指令演示

```text
#i18n('hello', locale='ar-SA', 'Bob')   → 局部覆盖：固定阿拉伯语，不改生效语言
#i18n('hello', 'Bob')                  → 跟随生效语言（?lang= / Accept-Language / defaultLocale）
#(lang) / #(dir)                       → 服务层放进的生效 locale / 方向（模型值）
```

语言取值唯一优先级链：`#i18n(..., locale='xxx')` > 生效 locale（请求绑定，缺省落 `i18n.defaultLocale`）。

`locale=` 是位置无关的具名参数，其余位置参数第一位是 key、其后是 args。

## 演示点核对

| 观察点 | 实现位置 |
| --- | --- |
| 首屏中文，取 `i18n.defaultLocale=zh-CN` | `app-config.txt`；`/page` 未绑定时落默认语言 |
| 醒目区 `locale`/`localeName`/`dir` 随切换更新 | 状态卡：`#(lang)` / `#(localeName)` / `#(dir)`（Service 放 model） |
| 中/英/日下拉整页真实重渲染 | 下拉 `onchange → ?lang=xxx`，`I18nHandler` 绑定请求语言 |
| iframe 内中东文字 RTL | iframe 以 `/rtl?lang=ar-SA` 请求，页面 `#i18n(key)` 与 `dir="rtl"` 全部按绑定语言渲染 |
| 表单 8 项 + 表格 3 项文案随切换；英文显美元符；表格仅外观 | 控件文案走 `/bundle` JSON 填 `data-i18n`；货币符走 `/money`（FormatKit+JDK）；查询/重置仅弹 toast |
| 局部 locale > 生效 locale；局部不污染 | 三卡并列展示，局部卡固定 ar-SA，其余随页面切换 |

## 技术约束落点

- `#i18n` 指令注册于 `arch/IoHandler` 构造引擎时（`engine.addDirective("i18n", I18nDirective.class, true)`，一次）。
- 请求语言只经 `I18nHandler` 绑定：lambda 读 `?lang=`，缺省回落 `Accept-Language`；端点内一律读 `I18nKit.locale()`，不再自写语种串解析。
- 语言包为 classpath 本地多文件资源：`i18n.properties`（默认语言 `zh-CN`）+ `i18n_en_US.properties` / `i18n_ja_JP.properties`（全量）+ `i18n_ar_SA.properties`（少量，其余走回退链）；文件名按 locale 的 `-` 换 `_`，全部标准 `key=value`；零外网。
- 日志工厂为 demo 自带 `ConsoleLogFactory`（System.out），零日志绑定。

端口 18170 已避开仓库其它 demo。

## 极简设计

- **只演示公共用法**：模板用真实 Enjoy 渲染 `#i18n` 指令，页面只调用 `I18nKit` / `FormatKit` 公开 API，演示代码不依赖内部实现。
- **最小来源组合**：以 `i18n.sources = db,properties` 展示「db 优先、properties 兜底」和保存后刷新，不引入 Redis 等外部服务。
- **单页可核**：语言包四字段 JSON、RTL iframe、金额格式化、请求头切换与编辑回填集中在少量端点，便于逐项核对。
- **离线自包含**：数据种子随包迁入内存库，零外网、零 CDN、零前端构建工具；不做超出演示目标的前端框架。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
