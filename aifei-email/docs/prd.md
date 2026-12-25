# PRD：aifei-email（出站邮件通道 SDK）

> 本文给能力诉求与可验收边界；公共 API 逐字签名、包结构与门禁细则、配置规则与行为契约由 [docs/design.md](design.md) 定稿。
> 坐标与基线：`io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT`（`packaging=jar`）；根包 `cn.hg.aifei.email`；接入层 `cn.hg.aifei.email.aifei`；适配层 `cn.hg.aifei.email.internal`（含 `internal.smtp`）；Java 8（class major 52）；`cn.aifei:aifei:1.1.2` 为 `provided`，邮件内核 `com.sun.mail:javax.mail:1.6.2` 为 `optional`。

## 一、背景

### 1.1 缺口与目标

aifei 生态已覆盖短信通道（`aifei-sms`），但**出站邮件通道缺位**——业务普遍各自裸用 JavaMail / Spring Mail / 厂商 SDK 发邮件，SMTP 配置、附件拼装、多账号切换各写各的。本模块以一套接口封装 SMTP 发送，换 SMTP 服务器只改配置不改代码。

| # | 目标 | 具体含义 |
| --- | --- | --- |
| 1 | **统一发送门面** | 一套 API 发邮件（纯文本 / HTML、多收件人、抄送密送、附件字节），换 SMTP 服务器只改 `email.*` 配置，不改业务代码 |
| 2 | **多 SMTP 通道切换** | 同一应用可配多个 SMTP 账号（通道），默认通道直接注入使用，其余按名取用；支持多租户 / 多业务线场景 |
| 3 | **类型隔离** | JavaMail 类型不得出现在公共 API 面，全部收在 `internal.smtp` 适配子包 |
| 4 | **依赖安全网** | 内核为 `optional`，缺失时 `EmailPlugin.start()` 即抛可读 `EmailException`（含依赖坐标与引入提示），不裸抛 `NoClassDefFoundError` |

### 1.2 使用角色与用户故事

- 作为**业务开发者**，我希望用一套 API 发邮件（纯文本 / HTML + 附件），以便换 SMTP 服务器只改配置不改代码。
- 作为**平台维护者**，我希望多个 SMTP 账号有统一配置入口，以便按业务场景区分发件账号（如通知邮箱 vs 营销邮箱）。
- 作为**应用集成者**，我希望附件以字节（`byte[]`）传入而非文件路径，以便在无文件系统的环境（容器 / 云函数）里发送带附件邮件。
- 作为**线上排障者**，我希望发送失败得到可读异常（而非裸 `NoClassDefFoundError`），并能从 `cause` 追到原始错误。

### 1.3 范式归属

**聚合门面 + 适配层隔离**（对齐 `aifei-sms` / `aifei-oss`）：库模块 + 根包公共 API + `aifei` 接入层（`Plugin` 装配）+ `internal` 适配层（隔离 JavaMail）。出站调用形态不需要入站 Handler，也不做流式会话（非 `aifei-excel` 的 Session 模式）。

## 二、范围

- 交付 `io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT`，包名 `cn.hg.aifei.email`，Java 8（class major 52）
- 技术路线：基于 **JavaMail（`com.sun.mail:javax.mail:1.6.2`）** 直接实现 SMTP 发送；不引 starter / solon 插件，不引模板引擎，不引日志绑定
- 公共面：根包精确 4 个类型（`EmailClient` 发送门面接口 / `EmailKit` 有状态静态门面 / `EmailMessage` 消息值对象 + Builder / `EmailException` 统一异常），无 `spi` 包
- 通道：唯一通道类型为 SMTP；通道由 `email.<name>.*` 配置块自动发现，默认通道由 `email.default-channel` 指定（单通道可缺省）
- 零强制第三方运行依赖（内核 `optional`，缺失启动即失败）；`aifei` 为 `provided`
- 配 `aifei-email-demo`（不发布，端口 18190）+ 文档五件套（`README.md` / `docs/prd.md` / `docs/design.md` / `docs/testing.md` / `AGENTS.md`）

**不做**（边界，写死）：

1. **HTML 模板机制 / 模板引擎**：不做占位符替换、不读模板文件、不引 FreeMarker / Thymeleaf；HTML 由消费方渲染成完整字符串后传入。模板 CRUD / 审核属业务系统。
2. **IMAP / POP3 收信**：只做出站发送。
3. **退信 / 打开点击追踪**：需收信或厂商 webhook，不设回执 / 退信监听 SPI。
4. **异步发送与内置线程池**：公共面只提供同步发送。
5. **失败自动重试**：不重试，不在公共面暴露重试参数。
6. **发送记录持久化**：零存储，落库由消费方承担。
7. **内容审核 / 敏感词过滤 / 附件病毒扫描**：由消费方调用前处理。
8. **群发性能优化**：不做连接复用、流水线发送。
9. **多 SMTP 负载均衡 / 故障切换**：只做「按配置指定通道发送」。
10. **厂商 HTTP API 通道（SendGrid / SES / Mailgun 等）**：不设通道扩展 SPI。
11. **APP 推送**：属其它通道范畴。

## 三、关键约束

| 项 | 约束与结论 |
| --- | --- |
| **装配范式** | `EmailPlugin(Prop)`：构造期持配置引用，`start()` 内探测依赖 → 全量解析校验配置 → 解析默认通道 → 逐通道构建客户端并登记 → 注册默认通道动态委托代理单例。禁任何 starter / solon 插件 |
| **公共面零第三方类型** | 根包公共签名只用 JDK + 本模块类型；JavaMail 类型只在 `internal.smtp`；根包精确 4 类型，由架构门禁按文件名集合断言 |
| **依赖策略** | 内核 `com.sun.mail:javax.mail:1.6.2` 为 `optional`（不向下传递，阻断传递），缺失时 `start()` 抛可读 `EmailException`；`aifei` 为 `provided`；`javax.mail` 与传递依赖 `javax.activation:1.1` 的许可证为 CDDL + GPL with Classpath Exception，法务已确认 CPE 豁免可接受（依据见 [docs/design.md](design.md) §10） |
| **线程模型** | 只做同步发送（阻塞至 SMTP 返回）；不重试、不建线程池；客户端无可变共享状态，可并发调用 |
| **附件** | 消费方以 `byte[]` 传入；经内存数据源直接写入 MIME，不落盘、不产生临时文件、无清理路径 |
| **配置模型** | 通道由 `email.<name>.*` 发现，7 个选项（`host` / `port` / `tls` / `username` / `password` / `from` / `nick-name`）；未知键启动即失败；`email.default-channel` 多通道必填 |
| **模板** | 不设模板字段；消费方渲染好 HTML 后经 `EmailMessage.Builder.html(String)` 传入 |
| **异常** | 统一 `EmailException`（非受检），12 条消息由 `internal.EmailErrors` 唯一构造；SMTP 错误与网络错误按异常链分类，均保留 `cause`，消息不含第三方类型名 |
| **注入刷新** | `@Inject EmailClient` 注册的是动态委托代理，每次现取默认通道；`stop()` 后调用失败，`stop() → start()` 换配置后自动生效 |

## 四、基线（仓库纪律硬约束）

| # | 基线 | 需求含义 |
| --- | --- | --- |
| 1 | **Java 8 双约束** | `source` / `target` 均 `1.8`；主 JAR 全部 class major 52；不使用 Java 8 之后的语法与 API |
| 2 | **公共 API 实现无关** | 根包零第三方 / 零框架类型；公共签名只出现 JDK 与本模块类型 |
| 3 | **`cn.aifei:aifei` 为 `provided`** | 不传递，消费方自带 |
| 4 | **内核 `optional`** | 缺失时 `start()` 即抛可读 `EmailException`，不得裸抛 `NoClassDefFoundError` |
| 5 | **根包公共类型数量精确** | 精确 4，由架构门禁断言 |
| 6 | **命名约定** | 类型统一 `Email*` 前缀；`EmailKit` 属有状态门面（须先装配）；`EmailClient` 是接口 |
| 7 | **零存储 / 零日志绑定 / 零 Web 容器** | 禁 `java.sql.*` / `io.undertow.*` / `org.slf4j.*`；pom 不声明日志绑定 |
| 8 | **唯一定义点** | 配置键名与校验、异常消息措辞、依赖探测、会话构建、MIME 组装各只有一处 |
| 9 | **门禁不得放宽** | 架构门禁按源码文本断言边界，不得为兼容错误用法放宽或绕过 |
| 10 | **文档五件套 + demo** | 五份文档齐备，根 `README.md` 模块条目同步，`aifei-email-demo` 离线可跑 |

## 五、功能需求（R-01 至 R-05 全部 P0）

| 需求 | 能力 | 说明 |
| --- | --- | --- |
| `R-01` | **统一发送** | 经 `EmailClient`（或 `EmailKit` 静态门面）发送：`EmailMessage` 承载收件人（多）、抄送、密送、主题、纯文本正文、HTML 内容、附件字节；同步发送，成功无返回值，失败抛 `EmailException`；换 SMTP 服务器只改 `email.*` 配置、不改业务代码 |
| `R-02` | **多通道切换** | 配置中声明多个 SMTP 通道（`email.<name>.*`），`email.default-channel` 指定默认通道（单通道自动）；默认通道可 `@Inject EmailClient`，命名通道经 `EmailKit.use(name)` |
| `R-03` | **装配与配置** | `EmailPlugin(Prop)` 完成装配；配置非法（必填缺失、未知选项、通道名非法、端口 / TLS 非法、多通道缺默认）**启动即失败**，消息含完整键名与原值；`start()` / `stop()` 幂等；失败回滚不留半装配；配置变更经 `stop() → start()` 生效 |
| `R-04` | **依赖缺失探测** | 内核缺失时 `EmailPlugin.start()` 即抛可读 `EmailException`（含坐标与引入提示），不得裸抛 `NoClassDefFoundError`；探测覆盖 `javax.mail` 与 `javax.activation` |
| `R-05` | **统一异常** | 参数错误 / 配置非法 / 依赖缺失 / 插件状态 / 地址非法 / SMTP 返回错误 / 网络异常全部收敛 `EmailException`；SMTP 与网络两类保留 `cause`；消息可读、不含第三方类型名 |

**P1（本期不做）**：异步发送 API 与线程池、失败重试、多通道负载均衡 / 故障切换、模板机制与模板引擎、收信、退信与打开点击追踪、发送记录持久化、内容审核 / 敏感词、附件病毒扫描、群发优化、厂商 HTTP API 通道、APP 推送。

## 六、验收要点（可机械验证）

| 编号 | 对应需求 | 验收条件 | 验证方式 |
| --- | --- | --- | --- |
| `AC-01` | `R-01` | 配置通道 → `EmailKit.use()` / `use(name)` / `@Inject EmailClient` 取实例 → 发送（纯文本 / HTML / 双正文 / 多收件人 / 抄送密送 / 附件字节）成功，捕获的 MIME 结构与内容正确；失败抛可读 `EmailException` | 单测（捕获型 `Transport`，不建立 SMTP 连接） |
| `AC-02` | `R-02` | 多通道各自独立实例分别发送；默认通道按配置指定（单通道自动）；切换只改 `use(name)` 调用点 | 单测 |
| `AC-03` | `R-01` | 换 SMTP 服务器只改 `email.<name>.*` 配置，业务发送代码零改动仍能发送 | 单测 |
| `AC-04` | `R-03` | `start()` 后可用；`stop()` 后门面与已注入客户端均抛「插件未启动或已停止」；`start()` / `stop()` 双幂等；注入单例委托默认通道并在重装配后跟随 | 单测 |
| `AC-05` | `R-03` | 配置非法启动即失败、消息含键名与原值（空白显示 `<empty>`、含 reason）；失败无残留，合法配置可重装配 | 单测 |
| `AC-06` | `R-04` | 内核缺失时 `start()` 抛 `EmailException`（消息含坐标与引入提示），无裸 `NoClassDefFoundError` | 单测（隔离类加载器） |
| `AC-07` | `R-05` | 12 条异常消息逐字稳定；SMTP / 网络两类保留 `cause` 并按异常链分类；消息不含第三方类型名 | 单测 + 门禁 |
| `AC-08` | 公共面 | 根包公共签名零第三方 / 零框架类型；JavaMail 类型只在 `internal.smtp` | 架构门禁 |
| `AC-09` | 公共面 | 根包公共类型精确 4（`EmailClient` / `EmailKit` / `EmailMessage` / `EmailException`），公共成员 24 | 架构门禁 + 反射 |
| `AC-10` | 公共面 | `cn.aifei.*` 只在 `aifei` 接入包 | 架构门禁 |
| `AC-11` | 公共面 | `java.sql.*` / `io.undertow.*` 全模块禁止，pom 无 DB 坐标 | 架构门禁 |
| `AC-12` | Java 8 | 主 JAR 全部 class major 52；源码无 Java 8 之后的语法 / API | 架构门禁 + `javap` |
| `AC-13` | 依赖 | `dependency:tree` 仅 `aifei`(provided) / `javax.mail`(optional) / `javax.activation`(传递) / `junit`(test) / `hamcrest-core`(test)；无日志绑定、无 starter、无 DB | `dependency:tree` + 架构门禁 |
| `AC-14` | 构建 | 模块目录 `mvn -o clean verify` 0 failure / 0 error（87 例） | 构建 |
| `AC-15` | 文档 | 文档五件套齐备 + 根 `README.md` 模块条目同步 | 文件检查 |
| `AC-16` | demo | `aifei-email-demo` 可在 18190 启动，六场景可见，页面与脚本零外网 | demo 实测 + 门禁 |

## 七、`aifei-email-demo` 场景清单

形态对齐 `aifei-sms-demo`：平级示例工程、自写 HIO、`start-demo.*` / `stop-demo.*`、离线可跑、零外网、不真实投递；配置含两通道（`notice` / `marketing`）+ `email.default-channel`。

| # | 场景 | 必须可见的演示点 |
| --- | --- | --- |
| 1 | 发送邮件 | 填通道 + 收件人 / 抄送 / 密送 + 主题 + 纯文本 + HTML + 附件 → 发送 → 展示通道标识与捕获的 MIME 摘要（发件人 / 收件人 / 主题 / 正文 / 附件） |
| 2 | 多通道切换 | 下拉切换 `notice` / `marketing` → 同一发送代码，返回的 `channel` 不同（默认 `notice`） |
| 3 | 配置错误态 | 触发未知配置键（旧键 `smtp-server`）→ 展示库内校验消息（含键名与原值 / reason），且不污染运行中的注册表 |
| 4 | 依赖缺失态 | 隔离类加载器触发 `javax.mail` 缺失 → 展示库内真实消息（含坐标与引入提示） |
| 5 | 已捕获 MIME 摘要 | 展示捕获型 `Transport` 重解析后的最近一次摘要（含双正文与附件名 / 字节数） |
| 6 | 空态 / 依赖状态 | 首次进入为占位文案；清空捕获后捕获数归零、回到空态 |

---

## 极简设计

- **一个门面、一个动作**：根包 4 个公共类型，发送只有 `send(EmailMessage)`；成功无返回值，失败一律 `EmailException`，不设结果对象。
- **配置即通道**：`email.<name>.*` 自动发现 + `email.default-channel`；没有保留名、名单键或扩展实例概念，未知键启动即失败。
- **不预设扩展**：不设 SPI / Provider / 模板 / 重试 / 异步 / 存储；HTML 与附件都以最直接的形式（字符串、字节）传入。
- **错误可读、可追**：12 条消息集中定义、cause 保留、消息不含第三方类名；内核缺失启动即暴露。
- **接入层只接线**：解析、校验、消息措辞、会话构建、MIME 组装各一处，装配失败必回滚。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
