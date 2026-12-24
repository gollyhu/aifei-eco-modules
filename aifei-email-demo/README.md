# aifei-email-demo

`aifei-email` 的演示工程（**不发布**）：端口 **18190**，离线可跑、零外网、零真实邮件。演示主实例（根级 `email.*`，标识 `__MAIN__`）+ `email.channelNames` 声明的扩展实例（`corp` / `ali`）配置模型；发送经 mock 内核客户端（`send` 不抛异常即成功），**全链路真实**走 `MailKit` → `SmtpMailSender` → 消息映射 → 内核客户端。

## 启动

先安装库模块到本地仓库：

```bash
cd ../aifei-email && mvn -q -DskipTests clean install
```

再执行启动脚本（Windows 用 `start-demo.bat`，Linux / macOS 用 `start-demo.sh`；两者均编译、组 classpath 并以 `-Dundertow.port=18190` 启动），然后访问：

```
http://localhost:18190/
```

根路径返回 200 跳转页（`view/demo/redirect.html`，meta refresh），自动进入演示页 `/email/demo/page`；直达地址为 `http://localhost:18190/email/demo/page`。

停止用 `stop-demo.bat`（Windows）/ `stop-demo.sh`（Linux、macOS），按端口 18190 结束进程。

依赖口径：demo 以 `compile` 自带 `aifei` 与 `org.dromara.sms4j:sms4j-Email-core`，用于验证库本体 `provided` / `optional` 的声明；这**不改变**库的零强制依赖口径。

## 六场景

| 场景 | 页面入口 | 说明 |
| --- | --- | --- |
| 1 发送邮件 | 「发送（mock）」 | 真实走 `MailKit.use(channel)` → `SmtpMailSender` → mock 内核；支持纯文本 / HTML 内容 / HTML 模板 + 附件字节，展示发送结果 `channel`（`MailResult` 仅承载通道标识；失败展示 `error` 消息） |
| 2 多通道切换 | 通道下拉 + 「刷新通道」 | 同一段发送代码，切换主实例 `__MAIN__` / 扩展实例 `corp` / `ali` 后结果中的通道标识不同 |
| 3 配置错误态 | 「触发必填项缺失」 | 只调用配置校验（同包桥接，**不触发装配**），消息由库内 `MailErrors` 真实构造，含键名与原值 |
| 4 依赖缺失态 | 「模拟未引入 sms4j-Email-core」 | 隔离类加载器触发依赖探测失败，消息含坐标与引入提示 |
| 5 HTML 模板渲染 | 「渲染预览并发送」 | 模板在 classpath `template/notice.html`，占位符 `#{变量名}`；预览由 demo 展示层同名替换生成，发送仍走真实链路 |
| 6 空态 | 进入页面 / 「清空展示」 | 首次加载自动复位为占位文案，不残留上一次数据 |

## 端点

信封 `code` / `data` / `msg`，HTTP 状态恒 200（语义由 `code` 承载，`0` 为成功）：

- `GET /email/demo/page` — 演示页
- `POST /email/demo/send` — body `{channel, to, subject, bodyType(text|html|template), content, templateName, variables, attachmentName, attachmentContent}`；返回 `data: {channel}`（`MailResult` 仅承载通道标识）
- `GET /email/demo/channels` — `data: {channels: [...], default: "..."}`
- `GET /email/demo/config-error` — `data: {error: "email: config email.from-address is required but was: <empty>"}`（校验真实触发，不改全局状态）
- `GET /email/demo/dependency-missing` — `data: {error: "email: org.dromara.sms4j:sms4j-Email-core:3.3.6 is required, add it to your dependencies"}`
- `POST /email/demo/html-template` — body `{templateName, variables, channel?, to?}`；`data: {templateName, renderedHtml, channel}`（发送失败时 `channel` 为空并附 `error` 消息）
- `GET /email/demo/state` — `data: {sms4jAvailable, version, mock, channels}`

> `/config-error` 与 `/dependency-missing` 取的是库内**真实构造**的消息（分别经配置校验与依赖探测），不是页面硬编码字符串。

## 实现要点（为什么这样接）

- **mock 注入**：`cn/hg/aifei/email/internal/smtp/DemoMailMockBridge.java` 与库适配层**同包**（split package），直接调用包级注入点 `SmtpClientFactory.setClientFactory(...)`，**不用反射**；`send` 不抛异常即模拟成功。
- **配置错误态隔离**：`cn/hg/aifei/email/aifei/DemoConfigBridge.java` 与配置解析同包，只调用 `EmailConfigLoader.load(prop)`（校验，不装配）。若走 `EmailPlugin.start()` 失败路径会 `MailChannelManager.clear()`，污染正在运行的注册表，使后续发送全部失败——故本端点**绝不**进 `start()`。
- **依赖缺失态**：同一桥接类调用包级 `MailDeps.requireSms4j(隔离 ClassLoader)`，隔离加载器对 `org.dromara.email.*` 抛 `ClassNotFoundException`，得到真实消息。
- **桥接类命名**：上述两个同包桥接类以 `Demo` 前缀命名（`DemoMailMockBridge` / `DemoConfigBridge`），标明仅随 demo 编译、不入发布库；库内发布代码不得依赖它们。
- **模板预览**：`renderedHtml` 由 demo 展示层自行做同名 `#{变量名}` 替换（仅页面预览）；库侧只承诺「把变量交给内核」的语义，不经库公共面、不引模板引擎。

## 零外网说明

页面与脚本资源全部本地（无 CDN、无外链）；发送由 mock 内核客户端接管，**不建立任何 SMTP 连接**；页面无任何外部字体 / 图标 / 图片请求。

## 目录

```
aifei-email-demo/
├── pom.xml / start-demo.bat / start-demo.sh / stop-demo.bat / stop-demo.sh / README.md
└── src/main/
    ├── java/cn/hg/aifei/email/
    │   ├── demo/            DemoApp / DemoAppConfig / arch（自写 HIO）/ console（自带日志）/ mock / service
    │   ├── internal/smtp/   DemoMailMockBridge（同包桥接：mock 注入 + 依赖探测）
    │   └── aifei/           DemoConfigBridge（同包桥接：配置校验）
    ├── resources/           app-config.txt（主实例 + 扩展实例 corp / ali）/ template/notice.html
    └── webapp/              view/demo/redirect.html（根路径跳转页）+ view/email/index.html + assets/{css,js}
```

## 极简设计

- **只演示库的公共用法**：发送场景真实走 `MailKit` → `SmtpMailSender`，通道切换只改 `MailKit.use(name)`，演示代码不改库、不为 demo 增加 API。
- **最小装配**：主实例 + 两个扩展实例（`corp` / `ali`）+ mock 发送内核，只引入演示必需依赖；离线、零外网、零真实邮件。
- **单页六场景**：配置错误态、依赖缺失态、模板渲染与空态集中在一页，前端零构建工具，便于逐项对照。
- **错误也演示真实来源**：配置错误消息由库内校验真实构造，依赖缺失经隔离类加载器探测，不在 demo 里伪造错误文案。
- **示例专用逻辑最小化**：模板渲染预览等展示层职责留在 demo，不反向要求库提供渲染能力。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
