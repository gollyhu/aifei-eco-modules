# aifei-email-demo

`aifei-email` 的演示工程（**不发布**）：端口 **18190**，离线可跑、零外网、零真实邮件。配置为两个命名通道（`notice` 通知邮箱、`marketing` 营销邮箱，均由 `email.<name>.*` 配置块声明，`email.default-channel = notice` 指定默认通道）；发送**全链路真实**走 `EmailKit` → `SmtpEmailClient` 组装 MIME，再由 demo 注入的捕获型 `Transport` 接管投递并把报文摘要留给页面查看。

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

依赖口径：demo 以 `compile` 自带 `cn.aifei:aifei`、`cn.aifei:aifei-enjoy`、`cn.aifei:aifei-json`、`cn.aifei:aifei-undertow` 与 `com.sun.mail:javax.mail`（库模块唯一内核，库内为 `optional`），用于验证库本体 `provided` / `optional` 的声明；这**不改变**库的零强制依赖口径。

## 六场景

| 场景 | 页面入口 | 说明 |
| --- | --- | --- |
| 1 发送邮件 | 「发送（捕获 MIME）」 | 真实走 `EmailKit.use(channel)` → `SmtpEmailClient` 组装 MIME（纯文本 / HTML / 双正文 / 附件字节），结果展示 `channel` 与捕获到的 MIME 摘要；失败展示库内异常消息 |
| 2 多通道切换 | 通道下拉 + 「刷新通道」 | 同一段发送代码，切换 `notice` / `marketing` 后 `channel` 不同（默认通道为 `notice`） |
| 3 配置错误态 | 「触发未知配置键」 | 只调用配置校验（同包桥接，**不触发装配**）；旧键名 `email.notice.smtp-server` 被严格校验判为未知选项，消息由库内 `EmailErrors` 真实构造，含键名与原值 |
| 4 依赖缺失态 | 「模拟未引入 javax.mail」 | 隔离类加载器触发依赖探测失败，消息含坐标与引入提示 |
| 5 已捕获 MIME 摘要 | 「刷新已捕获」 | 展示捕获型 `Transport` 重解析后的发件人显示名 / 收件人 / 抄送 / 密送 / 主题 / 纯文本 / HTML / 附件名与字节数 |
| 6 空态 / 依赖状态 | 进入页面 / 「清空捕获与展示」 | 首次加载自动复位为占位文案；清空后捕获数归零、页面回到空态 |

## 端点

信封 `code` / `data` / `msg`，HTTP 状态恒 200（语义由 `code` 承载，`0` 为成功）：

- `GET /email/demo/page` — 演示页
- `POST /email/demo/send` — body `{channel, to, cc, bcc, subject, body, html, attachmentName, attachmentContent}`；返回 `data: {channel, mime, captured}`（`mime` 为本次捕获的 MIME 摘要）
- `GET /email/demo/channels` — `data: {channels: ["marketing","notice"], default: "notice"}`
- `GET /email/demo/captured` — `data: {count, last}`（尚无捕获时 `last` 为 `null`）
- `POST /email/demo/clear` — 清空捕获记录，`data: {count: 0}`
- `GET /email/demo/config-error` — `data: {error: "email: config email.notice.smtp-server is invalid but was: smtp.qq.test, reason: unknown option"}`
- `GET /email/demo/dependency-missing` — `data: {error: "email: com.sun.mail:javax.mail:1.6.2 is required, add it to your dependencies"}`
- `GET /email/demo/state` — `data: {mailAvailable, mailVersion, mock, captured, channels}`

> `/config-error` 与 `/dependency-missing` 取的是库内**真实构造**的消息（分别经配置校验与依赖探测），不是页面硬编码字符串。

## 实现要点（为什么这样接）

- **mock 注入**：`cn/hg/aifei/email/internal/smtp/DemoEmailMockBridge.java` 与库适配层**同包**（split package），直接调用包级注入点 `SmtpClientFactory.setTransport(...)`，**不用反射**；捕获函数 `MockEmailTransport` 把 `MimeMessage` 写出字节后重新解析为摘要，模拟发送成功。
- **配置错误态隔离**：`cn/hg/aifei/email/aifei/DemoConfigBridge.java` 与配置解析同包，只调用 `EmailConfigLoader.load(prop)`（校验，不装配）。若走 `EmailPlugin.start()` 失败路径会 `EmailChannelManager.clear()`，污染正在运行的注册表，使后续发送全部失败——故本端点**绝不**进 `start()`。
- **依赖缺失态**：同一桥接类调用包级 `EmailDeps.require(隔离 ClassLoader)`，隔离加载器对 `javax.mail.*` / `javax.activation.*` 抛 `ClassNotFoundException`，得到真实消息。
- **桥接类命名**：上述两个同包桥接类以 `Demo` 前缀命名（`DemoEmailMockBridge` / `DemoConfigBridge`），标明仅随 demo 编译、不入发布库；库内发布代码不得依赖它们。
- **捕获摘要而非断言替身**：`MockEmailTransport` 只观察报文（发件人 / 收件人 / 主题 / 正文 / 附件字节），不参与组装逻辑；页面展示的摘要与真实发送会写出的 MIME 一致。

## 零外网说明

页面与脚本资源全部本地（无 CDN、无外链）；发送由捕获型 `Transport` 接管，**不建立任何 SMTP 连接**；页面无任何外部字体 / 图标 / 图片请求。

## 目录

```
aifei-email-demo/
├── pom.xml / start-demo.bat / start-demo.sh / stop-demo.bat / stop-demo.sh / README.md
└── src/main/
    ├── java/cn/hg/aifei/email/
    │   ├── demo/            DemoApp / DemoAppConfig / arch（自写 HIO）/ console（自带日志）/ mock（捕获 Transport）/ service
    │   ├── internal/smtp/   DemoEmailMockBridge（同包桥接：Transport 注入 + 依赖探测）
    │   └── aifei/           DemoConfigBridge（同包桥接：配置校验）
    ├── resources/           app-config.txt（notice / marketing 两通道 + email.default-channel）
    └── webapp/              view/demo/redirect.html（根路径跳转页）+ view/email/index.html + assets/{css,js}
```

## 极简设计

- **只演示库的公共用法**：发送场景真实走 `EmailKit.use(channel)` → `SmtpEmailClient`，通道切换只改 `EmailKit.use(name)`，演示代码不改库、不为 demo 增加 API。
- **最小装配**：两个命名通道（`notice` / `marketing`）+ 捕获型 `Transport`，只引入演示必需依赖；离线、零外网、零真实邮件。
- **单页六场景**：发送与 MIME 摘要、通道切换、配置错误态、依赖缺失态与空态集中在一页，前端零构建工具，便于逐项对照。
- **错误也演示真实来源**：配置错误消息由库内校验真实构造，依赖缺失经隔离类加载器探测，不在 demo 里伪造错误文案。
- **示例专用逻辑最小化**：捕获与展示职责留在 demo，不反向要求库提供结果对象或模板能力。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
