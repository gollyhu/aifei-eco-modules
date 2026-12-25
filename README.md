# aifei-eco-modules
Aifei 项目的生态补充，提供多种生态能力模块。

本仓库是多个 aifei 生态组件集合。根 `pom.xml` 兼作 BOM 与 reactor 聚合器：统一依赖版本，子模块不设 parent 而是 import 根 BOM。构建前先执行 `mvn -N install` 安装 BOM，之后可逐模块构建，也可直接在根执行 reactor 构建（`mvn clean verify`）。BOM 必须先 release 发布，子模块才能发布。

## 极简设计

**从使用者出发，直指目标，用最少的概念、最自然的表达，让事情本该有多简单，就有多简单。**

- 库模块业务代码只依赖极简公共面（`Client` / `Kit` / 注解等），换实现只改配置、不改代码；公共 API 不暴露第三方与框架内部类型。
- 每个模块（含示例工程）的文档都写明本模块的「极简设计」要点，全文准则见 [docs/极简设计准则.md](docs/极简设计准则.md)；新增模块的文档必须包含同一约定内容。

## 模块总览

| 模块 | 坐标 | 定位 |
| --- | --- | --- |
| [根 BOM（pom.xml）](pom.xml) | `io.github.gollyhu:aifei-eco-bom:1.0.0-SNAPSHOT` | 依赖版本管理（dependencyManagement）；不含业务代码 |
| [aifei-cache](aifei-cache/README.md) | `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | 缓存与计数组件：Caffeine / Redis 双后端，支持多实例 |
| [aifei-sentinel](aifei-sentinel/README.md) | `io.github.gollyhu:aifei-sentinel:1.0.0-SNAPSHOT` | Sentinel 流量治理接入 SDK：流控、熔断、系统保护 |
| [aifei-sentinel-demo](aifei-sentinel-demo/README.md) | （示例工程，不发布） | aifei-sentinel 的完整接入示例 |
| [aifei-weixin](aifei-weixin/README.md) | `io.github.gollyhu:aifei-weixin:1.0.0-SNAPSHOT` | 微信开发包：公众号 + 小程序 + 微信支付 V3 |
| [aifei-sa-token](aifei-sa-token/README.md) | `io.github.gollyhu:aifei-sa-token:1.0.0-SNAPSHOT` | Sa-Token 认证鉴权接入 SDK：登录态、角色权限、注解鉴权 |
| [aifei-websocket](aifei-websocket/README.md) | `io.github.gollyhu:aifei-websocket:1.0.0-SNAPSHOT` | WebSocket 双向能力：客户端出站连接 + 服务端接收连接，内建 JDK 自实现 RFC6455 |
| [aifei-websocket-demo](aifei-websocket-demo/README.md) | （示例工程，不发布） | aifei-websocket 的完整接入示例：本地回环演示建连 / 收发 / 断线自动重连 |
| [aifei-mq](aifei-mq/README.md) | `io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT` | 异步消息能力：生产者发送 + 消费者订阅，内存后端开箱即用，真实 MQ 后端可扩展 |
| [aifei-mq-demo](aifei-mq-demo/README.md) | （示例工程，不发布） | aifei-mq 的完整接入示例：发送 / 订阅消费闭环演示（默认同时启用 memory 主实例与 mqtt / mqtt5 / redisstream 命名实例，需公网 broker 与本机 Redis；离线时先精简 `mq.names`，详见 demo README） |
| [aifei-oss](aifei-oss/README.md) | `io.github.gollyhu:aifei-oss:1.0.0-SNAPSHOT` | 多平台对象 / 文件存储能力：基于 X File Storage（覆盖 30+ 平台）二次封装，本模块类型白名单 20 项 |
| [aifei-oss-demo](aifei-oss-demo/README.md) | （示例工程，不发布） | aifei-oss 的完整接入示例：本地存储的上传 / 下载 / 列举 / 复制 / 删除演示 |
| [aifei-lock](aifei-lock/README.md) | `io.github.gollyhu:aifei-lock:1.0.0-SNAPSHOT` | 分布式锁：基于共享缓存的原子加锁、CAS 释放与 CAS 续期 |
| [aifei-job](aifei-job/README.md) | `io.github.gollyhu:aifei-job:1.0.0-SNAPSHOT` | 应用内定时任务：cron / 固定频率 / 固定延迟，单飞自续排、拒绝记账、优雅停机 |
| [aifei-job-demo](aifei-job-demo/README.md) | （示例工程，不发布） | aifei-job 的完整接入示例：任务列表 / 到点触发 / 跳过 / 异常隔离 / 停机收敛演示（端口 18110） |
| [aifei-id](aifei-id/README.md) | `io.github.gollyhu:aifei-id:1.0.0-SNAPSHOT` | 分布式 ID：雪花（`1+41+10+12`）与号段双策略，workerId 三来源，零第三方 |
| [aifei-id-demo](aifei-id-demo/README.md) | （示例工程，不发布） | aifei-id 的完整接入示例：单号生成 / 并发去重 / 号段换段 / workerId 状态演示（端口 18140，雪花与号段两脚本互斥） |
| [aifei-trace](aifei-trace/README.md) | `io.github.gollyhu:aifei-trace:1.0.0-SNAPSHOT` | 请求链路贯通：`TraceKit` 链路上下文 + 日志 `[traceId] ` 前缀贯通 + Web 入口绑定清理，零第三方 |
| [aifei-trace-demo](aifei-trace-demo/README.md) | （示例工程，不发布） | aifei-trace 的完整接入示例：链路展示 / 日志前缀 / 线程池传递 / 头提取回退演示（端口 18130） |
| [aifei-http](aifei-http/README.md) | `io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT` | 出站 HTTP 统一客户端：纯 JDK HttpURLConnection，超时 / 重试 / 拦截 / 编解码统一，零第三方 |
| [aifei-http-demo](aifei-http-demo/README.md) | （示例工程，不发布） | aifei-http 的完整接入示例：回环靶子演示超时 / 重试 / 拦截 / gzip / 资源名（端口 18120，零外网） |
| [aifei-i18n](aifei-i18n/README.md) | `io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT` | 国际化能力：开放来源扩展 + 3 默认来源（properties/db/kv）+ 单条取文案/整包导出 + Locale 上下文贯通 + JDK 格式化薄封装 + Enjoy 三条模板指令，零第三方 |
| [aifei-i18n-demo](aifei-i18n-demo/README.md) | （示例工程，不发布） | aifei-i18n 的完整接入示例：真实 Enjoy 渲染演示 `#i18n`/`#lang`/`#dir` 三条指令与语言包下发（端口 18170，零外网） |
| [aifei-excel](aifei-excel/README.md) | `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT` | Excel 读写与模板导出统一入口：根包 5 个公共类型（`ExcelUtil` / `ExcelSession` / `ExcelException` / `@ExcelColumn` / `@ExcelIgnore`），支持 `.xls` / `.xlsx`（内核按文件签名自动识别）读入、一次性便捷读写、流式分批读写与模板填充导出，唯一内核 easyexcel 可选引入 |
| [aifei-excel-demo](aifei-excel-demo/README.md) | （示例工程，不发布） | aifei-excel 的完整接入示例：上传解析（支持 `.xls` / `.xlsx`，内核自动识别）/ 一次性导出 / 流式导出演示（端口 18150） |
| [aifei-audit](aifei-audit/README.md) | `io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT` | 注解式操作审计：单包 6 个顶层类型，`@Audit` 声明式采集 + `AuditKit` 手动埋点，事件交 `AuditSink` 落点，零配置键 / 零存储 / 零线程池 |
| [aifei-audit-demo](aifei-audit-demo/README.md) | （示例工程，不发布） | aifei-audit 的完整接入示例：7 场景单页演示——注解与未标注对照 / 手动埋点 / sink 切换 / 业务异常 / 失败隔离 / 空态 / traceId 关联（端口 18160，零外网） |
| [aifei-tools](aifei-tools/README.md) | `io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT` | 极简工具集：9 子包（ipdb / captcha / qr / mask / kdf / crypto / random / xml / codec），子包隔离各自独立可用，零强制第三方（内核 optional） |
| [aifei-tools-demo](aifei-tools-demo/README.md) | （示例工程，不发布） | aifei-tools 九工具离线演示：左侧菜单十入口、xdb/mmdb 随包、数据来源与许可（端口 18200） |
| [aifei-sms](aifei-sms/README.md) | `io.github.gollyhu:aifei-sms:1.0.0-SNAPSHOT` | 短信通道统一门面：基于 sms4j 二次封装，模板化发送 + 回执接收 + HMAC-SHA1 验签，换厂商只改配置，唯一内核 optional |
| [aifei-sms-demo](aifei-sms-demo/README.md) | （示例工程，不发布） | aifei-sms 的完整接入示例：发送 / 多通道 / 配置错误态 / 依赖缺失态 / 回执接收 / 空态六场景单页演示（端口 18180，零外网） |
| [aifei-pay](aifei-pay/README.md) | `io.github.gollyhu:aifei-pay:1.0.0-SNAPSHOT` | 基于 IJPay 的多支付通道聚合 SDK：扫码 / H5 / PC 下单 + 查单 / 退款 + 回调验签，多通道 / 多应用隔离，内核 `optional` |
| [aifei-email](aifei-email/README.md) | `io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT` | 出站邮件统一门面：基于 JavaMail（javax.mail）直接实现，纯文本 / HTML / 多收件人 / 抄送密送 / 附件字节，多 SMTP 通道按名切换，内核 optional |
| [aifei-email-demo](aifei-email-demo/README.md) | （示例工程，不发布） | aifei-email 的完整接入示例：发送与 MIME 捕获 / 多通道切换 / 配置错误态 / 依赖缺失态 / 已捕获摘要 / 空态六场景单页演示（端口 18190，捕获型 Transport，零外网） |

### aifei-cache

面向 aifei 应用的缓存与计数组件。业务代码只依赖 `Cache` / `Counter` 两个接口，换后端只改配置、不改代码。

- 后端二选一或并用：`caffeine`（进程内）/ `jedis`（Redis，值默认 Fury 编解码）
- 多实例：主缓存 `__MAIN__` 恒存在，扩展实例由 `cache.names` 声明
- 名字分三层：实例名（连哪个存储）/ 缓存名（业务分区）/ 命名空间（区分应用）
- TTL 毫秒精度，支持 `putIfAbsent`、Loader 委托等常用模式
- 详细用法见 [aifei-cache/README.md](aifei-cache/README.md)，设计文档见 [docs/design.md](aifei-cache/docs/design.md)

### aifei-sentinel

把 Sentinel 的流控、熔断与系统保护能力接入 aifei，业务代码不出现任何 Sentinel 类型。

- 通过 `routes.scan(...)` 注册拦截器，五种治理能力共用同一处埋点
- 本地模式（规则文件热生效）与 Dashboard 模式（控制台推送）互斥切换，不改业务代码
- 降级接线由消费方实现，限流语义由业务码承载，HTTP 状态码恒 200
- 详细用法见 [aifei-sentinel/README.md](aifei-sentinel/README.md)，设计文档见 [docs/design.md](aifei-sentinel/docs/design.md)

### aifei-weixin

微信开发包：公众号协议内核 + 开放接口客户端 + 小程序 + 微信支付 V3 + aifei 接入层。

- 协议内核：AES-256-CBC 加解密、SHA-1 签名、安全 XML 解析
- 消息模型：接收消息 8 类、事件 10 类、被动回复 6 类，`MsgUtil` 双入口分发
- Api 客户端：`ApiKit` 及菜单 / 用户 / 素材 / 模板消息 / OAuth2 / 二维码 / JsTicket
- 小程序：`MiniAppApi`（code2Session / 订阅消息 / 手机号 / 小程序码）
- 微信支付 V3：`PayApi` 下单查单退款 + `PayNotifyUtil` 回调验签解密，RSA / GCM / mTLS 纯 JDK 实现
- 接入前必读 [docs/design.md](aifei-weixin/docs/design.md)；详细用法见 [aifei-weixin/README.md](aifei-weixin/README.md)

### aifei-sa-token

把 Sa-Token 的认证鉴权能力接入 aifei + Undertow，消费方无需改造自有 HIO。

- 上下文接线在 `Dispatcher` 层完成：请求头、Cookie、请求方法、请求路径与响应写回一次到位
- 装配只改一行（包装 `Dispatcher`）+ 注册插件 + 挂鉴权拦截器
- 唯一鉴权拦截器 `SaTokenInterceptor`：默认同时执行方法注解（`@SaCheckLogin` / `@SaCheckRole` / `@SaCheckPermission` 等）与路径规则（`addInclude` / `addExclude` + `setAuth`），仅做路径鉴权时 `setAnnotationCheck(false)`
- 鉴权失败默认置 401 / 403，也可换成「HTTP 恒 200 + 业务码」语义
- 多实例会话：换用基于 `aifei-cache` 的持久层实现，登录态跨实例共享
- 详细用法见 [aifei-sa-token/README.md](aifei-sa-token/README.md)，设计文档见 [docs/design.md](aifei-sa-token/docs/design.md)

### aifei-websocket

为 aifei 应用补齐框架未覆盖的 WebSocket 双向基础能力，含客户端与服务端两个独立子能力。

- 客户端出站连接第三方 WS 服务（心跳保活 / 自动重连），服务端接收 WS 连接（会话管理 / 广播），两者分别装配、各自独立
- 公共 API 零第三方类型、零框架类型；传输层为内建唯一 JDK 实现（自实现 RFC6455），无 `type` 配置与后端 SPI
- 心跳与自动重连**默认关闭**（`heartbeat-seconds = 0` / `auto-reconnect = false`），需显式开启
- 不提供发送队列 / 背压：非 `OPEN` 时 `send*` 抛 `IllegalStateException` 且消息被丢弃，缓冲与重放由调用方处理
- 运行时零第三方依赖：消费方无需自带传输库与日志绑定
- 详细用法见 [aifei-websocket/README.md](aifei-websocket/README.md)，设计文档见 [docs/design.md](aifei-websocket/docs/design.md)

### aifei-mq

为 aifei 应用补齐框架未覆盖的异步消息能力（解耦、削峰）。业务代码只依赖公共接口，换 MQ 中间件只改配置、不改代码。

- 公共面固定 8 个类型：`Message` / `Producer` / `Consumer` / `MessageListener` / `SendResult` / `MqException` / `ProducerKit` / `ConsumerKit`
- 同步投递、单主题 FIFO、多订阅者按登记顺序回调；无订阅者视为成功，监听器运行时异常就地隔离
- 内置**内存后端**（零第三方运行依赖）与 6 个真实后端：`rocketmq` / `mqtt` / `mqtt5` / `rabbitmq` / `kafka` / `redisstream`（客户端均 `optional`，由消费方自带）；后端可经 provider 扩展点继续追加
- 取用二选一：`@Inject Producer` / `@Inject Consumer`，或静态门面 `ProducerKit` / `ConsumerKit`（`use(name)` 取命名实例）
- 详细用法见 [aifei-mq/README.md](aifei-mq/README.md)，设计文档见 [docs/design.md](aifei-mq/docs/design.md)

### aifei-oss

为 aifei 应用补齐多平台对象 / 文件存储能力，基于 X File Storage 二次封装；业务代码只依赖统一接口，换存储平台不改代码。

- 公共面固定 6 个类型：`OssClient` / `OssKit` / `OssFileInfo` / `OssObject` / `OssPage` / `OssException`，不暴露底层与云厂商 SDK 类型
- 一行配置切换本地磁盘、FTP / SFTP 及阿里云 OSS、腾讯云 COS、华为云 OBS、MinIO、AWS S3 等平台（`oss.<name>.type` 合法值共 20 项）
- 多平台共存：`@Inject OssClient` 用默认平台，`OssKit.use(name)` 按平台标识取用
- 定位一律自行构造文件信息（禁用依赖文件记录器的 String url 一族 API）；同平台 `copy` 走服务端复制（`CopyMode.AUTO`），平台不支持时自动降级为「下载 + 上传」；跨平台复制用 `copyTo`（`CopyMode.CROSS`）
- 各云厂商 SDK 由消费方按需自带，仅用本地存储时无需任何云 SDK
- 详细用法见 [aifei-oss/README.md](aifei-oss/README.md)，设计文档见 [docs/design.md](aifei-oss/docs/design.md)

### aifei-lock

为 aifei 应用补齐跨实例互斥能力（只做分布式锁，不做分布式事务）。

- 公共面固定 3 个类型：`Lock`（不可变句柄）/ `LockKit`（门面）/ `LockException`
- 锁语义只依赖三条原子命令：`SET NX PX` 加锁、Lua CAS 删除释放、Lua CAS 续期；零配置键、不新建连接，锁落在主缓存 `__LOCK__` 保留分区
- 抢不到锁返回 `null`（DEBUG），存储故障抛 `LockException`（ERROR），两者严格区分；异常只表示「结果未知」，`renew()` 返回 `false` 才是「确认丢失」
- 启动期只做一次无 I/O 的能力查询：非共享后端（如 `caffeine`）装配即失败，不支持无锁降级
- 提供的是**互斥**而非**一致性**：租约到期双持有、Redis 主从切换丢锁均不在保证范围
- 详细用法见 [aifei-lock/README.md](aifei-lock/README.md)，设计文档见 [docs/design.md](aifei-lock/docs/design.md)

### aifei-job

为 aifei 应用补齐**应用内**定时任务能力：业务只写一个方法 + 一个注解，调度、并发控制、异常隔离与停机收敛由模块统一负责。

- 公共面固定 7 个类型：`JobKit` / `JobEvent` / `JobListener` / `JobException` + `@Cron` / `@FixedRate` / `@FixedDelay`，零第三方类型、零框架类型
- 调度内核为 JDK `ScheduledThreadPoolExecutor` 上的**单飞自续排**：每任务恒至多一个待触发实例，不重叠、不堆叠、不补跑是结构属性；唤醒层固定 1 线程只做提交，执行层有界队列 + `AbortPolicy`，被拒就地重排并记 `SKIPPED`
- cron 解析委托 Quartz `CronExpression`（唯一用途，不启动调度器、不建表、不连库）；Quartz 2.3.2 为 `compile`，**会向消费方传递**
- `aifei` 为 `provided`，**消费方须自带**；不引入任何日志绑定，模块记录经 `cn.aifei.log.Log`
- **v1 不支持多实例互斥**：多实例各跑一次，业务任务必须自行幂等
- 详细用法见 [aifei-job/README.md](aifei-job/README.md)，设计文档见 [docs/design.md](aifei-job/docs/design.md)

### aifei-id

为 aifei 应用补齐分布式 ID 生成能力，业务只依赖 `IdGenerator` 一个接口。

- 公共面固定 3 个类型：`IdGenerator` / `IdKit` / `IdException`（装配入口 `IdPlugin` 在 `aifei` 装配包，非承诺 API）
- 两种策略：**雪花**（`1+41+10+12`，EPOCH `2024-01-01Z`，单节点 4096/ms，位布局与 EPOCH 冻结不可配）/ **号段**（step 默认 1000，同步取段，回退即 fail-fast）
- workerId 三来源：`config`（默认，0..1023）/ `cache`（`aifei-cache` 计数器取模 1024）/ `lock`（`aifei-lock` 升序抢占 + 租约续期）
- 时钟回拨 ≤5ms 等待追上，>5ms 抛 `IdException`；**永不降级、永不返回 0**
- `aifei-cache` / `aifei-lock` 均为 `optional`：不引依赖时用 `config` + `local` 号段存储即可离线运行（`local` 重启会重号）
- 详细用法见 [aifei-id/README.md](aifei-id/README.md)，设计文档见 [docs/design.md](aifei-id/docs/design.md)

### aifei-trace

为 aifei 应用补齐请求链路贯通能力：一次请求跨 Handler → Service → 线程池 → 日志输出，所有环节归到同一条链路。

- 公共面固定 7 个类型：根包公共 5 个 `TraceKit` / `TraceIdGenerator` / `DefaultTraceIdGenerator` / `TraceLog` / `TraceLogFactory`（另 `TraceContext` 为包级类型，仅经 `TraceKit` 读写）+ `web` 包 `TraceHandler` / `TraceIdExtractor`
- 三件事各一个落点：链路上下文（`TraceKit` 读写包级 `TraceContext`）、日志贯通（`settings.setLogFactory(new TraceLogFactory(...))` 一行，全应用日志自动带 `[traceId] ` 前缀）、Web 入口（`TraceHandler` 第一个 `addHandler`，finally 保证清理）
- TraceId 固定 32 位小写十六进制（UUID 去横线），生成器可替换；提取失败 / 空白回退生成，trace 失败永不影响业务请求
- 跨线程传播须业务手动传递（刻意不用 `InheritableThreadLocal` 防线程池串号）；MQ / WS / Job 跨模块传播 v1 不做
- 零第三方依赖：`aifei` 为 `provided`，不绑定任何日志实现（只面向 `cn.aifei.log` 接口）
- 详细用法见 [aifei-trace/README.md](aifei-trace/README.md)，设计文档见 [docs/design.md](aifei-trace/docs/design.md)

### aifei-http

aifei 生态的出站 HTTP 统一客户端，业务只构造请求、读响应，超时 / 重试 / 拦截 / 编解码 / 资源名由模块统一负责。

- 公共面固定 6 个类型：`HttpClient` / `HttpRequest` / `HttpResponse` / `HttpKit` / `HttpException` / `HttpInterceptor`（`HttpInterceptor.HttpAttempt` 为嵌套类型）；装配入口 `HttpPlugin` 在 `aifei` 包，非承诺 API
- **零第三方纯 JDK**：传输只用 `HttpURLConnection`（唯一出现点 `internal.JdkHttpTransport`），不引 okhttp / jackson / slf4j，不支持 HTTP/2
- 装配：`plugins.add(new HttpPlugin(prop).addInterceptor(...))`，`@Inject HttpClient` 取单例，静态上下文用 `HttpKit`
- 行为：非 2xx 不抛异常由业务判断；重试仅幂等方法（GET / HEAD）且仅网络失败 / 5xx 触发；拦截器 `before` 正序 / `after` 逆序；资源名默认 `METHOD host path`，显式 `resource(...)` 可覆盖
- 配置 `http.*` 七键全可选：connect-timeout / read-timeout / retry-times / retry-interval / max-response-bytes（默认 8 MiB）/ gzip / user-agent；JVM 全局属性 `http.maxConnections` / `http.keepAlive` 只读不写
- 详细用法见 [aifei-http/README.md](aifei-http/README.md)，设计文档见 [docs/design.md](aifei-http/docs/design.md)

### aifei-i18n

为 aifei 应用补齐国际化能力：后端按 Locale 取单条文案、前端取整包语言包，Locale 贯通到 JDK 格式化；来源开放扩展、运行期可刷新，缺翻译绝不使业务接口 500。

- 公共面精确 9 个类型：根包 `I18nKit` / `FormatKit` / `MessageSource` / `LanguageBundle` / `DateStyle` / `I18nException` + `web` 包 `I18nHandler` / `LocaleExtractor` + `aifei` 包 `I18nPlugin`；门禁按「文件名集合 + 反射 public 类型」双重精确断言；取文案四个入口——`message(key, args...)` / `message(Locale, key, args...)`（无兜底）与 `messageOrDefault(key, defaultMessage, args...)` / `messageOrDefault(Locale, key, defaultMessage, args...)`（带兜底），locale 公共类型为 `java.util.Locale`（`null` / `ROOT` = 未提供），无链式载体、无中间对象
- 三默认来源开箱即用：`properties`（classpath 资源启动全量载入，改值须重启）/ `db`（只读，建表 SQL 随文档、模块不执行 DDL）/ `kv`（依赖 `aifei-cache`，optional）；自定义来源按稳定名声明即参与叠加，零改模块源码
- 回退链唯一不可配：按 locale 逐来源 → 默认 locale 逐来源 → 返回 key 原文；未命中 DEBUG、来源故障继续回退并 WARN；叠加顺序由 `i18n.sources` 声明顺序决定
- Locale 四级优先级：显式 > 上下文 > 请求头 > `defaultLocale`；`I18nHandler` 第一个 `addHandler`，finally 保证清理（不串语言）；`_` 归一 `-` 后精确匹配
- 整包导出四字段 `locale` / `localeName` / `dir` / `messages`：`dir` 只走 JDK `ComponentOrientation`（Java 9+ jlink 须保留 `java.desktop`，不可用降级 `ltr` + WARN），配置 `i18n.locales` 白名单仅用于请求头过滤、不阻断显式 locale 导出
- 格式化为 Locale 贯通薄封装：数值（含百分比）/ 货币 / 日期 / 日期时间四能力、三参正交、默认 MEDIUM 硬编码；不自建任何 CLDR 模式串 / 货币符号表 / 方向表，推荐 `-Djava.locale.providers=CLDR` 统一行为
- 4 配置键恰好无启用开关：`i18n.defaultLocale`（必填）/ `i18n.locales` / `i18n.sources`（默认仅 properties）/ `i18n.cache.ttlMillis`（默认 60000，≤0 不缓存）；零第三方 compile 依赖，`aifei` 为 `provided`
- 详细用法见 [aifei-i18n/README.md](aifei-i18n/README.md)，设计文档见 [docs/design.md](aifei-i18n/docs/design.md)

### aifei-excel

为 aifei 应用补齐 Excel 读写与模板导出能力（库模块 / SDK 而非应用工程）：业务只认注解模型与输入输出流，表头映射、流式分批、一次性读写、模板填充、异常口径由模块统一负责。与 `aifei-oss` 仅经 `InputStream` / `OutputStream` 组合，不产生代码依赖。

- 根包精确 5 个公共类型：`ExcelUtil`（唯一无状态静态入口：`readAll` / `read` / `write` / `fillTemplate` / `writer` / `template` 共 11 个公共静态方法）/ `ExcelSession`（有状态会话对象：`write` / `fill` / `finish` / `close`）/ `ExcelException` / `@ExcelColumn` / `@ExcelIgnore`；零第三方 / 零框架类型、无 Plugin、无配置键
- **格式自动识别**：读入 `.xls` / `.xlsx` 由内核 EasyExcel 按文件内容（签名）自动识别，模块不前置判定或拦截；写入口无格式选择参数、不做格式拦截，默认产出 `.xlsx`（ZIP 签名 `PK` 起始）；模板格式交内核处理（当前 `.xlsx` 模板可填充，`.xls` 模板交内核处理失败统一 `ExcelException`，不承诺填充）；损坏 / 非法内容统一收敛 `ExcelException` 并保留 cause
- 读：`ExcelUtil.read` 按行 SAX 解析、满 `batchSize`（默认 1000）回调、内存 `O(batchSize)`；`ExcelUtil.readAll` 一次性全量读，**仅小文件**。写：`ExcelUtil.writer(...)` 创建 `ExcelSession` 会话分步 `write(...)` → `finish()` 多次追加，`ExcelUtil.write` 一次写；`write` / `finish` 返回 `void`，不链式
- 模板导出：`ExcelUtil.template(templateIn, out, type[, sheetName])` 创建 `ExcelSession` 会话多次 `fill` 追加或 `ExcelUtil.fillTemplate(...)` 一次填充；模板列表占位符 `{.字段名}` 按行模型字段名原样匹配（`@ExcelColumn.value` / `index` 不改变占位符名），空列表合法、字段值 null 留空，固定 `forceNewRow=true` 下推列表下方固定区域；模板填充为对象模型、非流式（不承诺 `O(batchSize)`）
- 注解默认全部当前类字段参与、`@ExcelColumn.value` 指定表头名（严格相等）/ `index>=0` 按列序优先、`@ExcelIgnore` 排除；仅内置常用类型转换（`char` / `Character` 与 `LocalTime` 写出统一转字符串），无自定义转换器 SPI
- 三段失败统一收敛 `ExcelException`（保留 cause）；流所有权归调用方（读不关 `in`、写与模板填充不关 `out`，含模板输入流）
- 唯一内核 `com.alibaba:easyexcel:3.3.2` 为 **`optional`**（不传递，消费方须显式引入，缺失时首次调用抛可读 `ExcelException`），`junit:junit:4.13.2` 仅 `test`；模块 pom 不声明 `cn.aifei` 依赖、不引任何日志绑定
- 详细用法见 [aifei-excel/README.md](aifei-excel/README.md)，设计文档见 [docs/design.md](aifei-excel/docs/design.md)

### aifei-audit

为 aifei 应用补齐**注解式操作审计**能力：把「谁在何时对什么做了什么、结果如何」采集为一条不可变事件，交给消费方自己实现的落点。

- 公共面：单包 `cn.hg.aifei.audit` 恰 6 个顶层类型 `Audit`（注解）/ `AuditEvent` / `AuditInterceptor` / `AuditKit` / `AuditPlugin` / `AuditSink`；无子包、无构造扩展点、无 `audit.*` 配置键
- 两态语义：未启动 / 已停止 / 启动时容器无 `AuditSink` 运行期一致——注解路径不采集不抛、`AuditKit.record*` 静默返回，启动时无落点恰一条告警；已启动且探测到落点则采集一条事件并同步交付，采集 / 交付失败各恰一条告警
- 采集拦截器**必须首个传入** `routes.scan(...)`（下标 0 即最外层）：顺序颠倒时审计完全失效——不是少记字段，而是一条都不记
- 落点在业务方法所在线程**同步直写**：无线程池、无队列、无批量、无重试——**sink 慢则业务慢**；落点 / supplier 任一处异常就地吞掉并记一条模块日志，业务返回值与异常语义不变
- 零配置、零存储、零线程池、零第三方运行时依赖：`cn.aifei:aifei` 为 `provided`，不引任何日志绑定，零 `java.sql`、零线程创建；装配只有无参 `AuditPlugin` 与三个 supplier（`actor` / `traceId` / `tenantId`），停采调用 `stop()`
- 详细用法见 [aifei-audit/README.md](aifei-audit/README.md)，设计文档见 [docs/design.md](aifei-audit/docs/design.md)

### aifei-sms

短信通道统一门面：基于 sms4j-core 二次封装，换厂商只改 `sms.*` 配置。

- 根包精确 4 个类型：`SmsClient` / `SmsKit` / `SmsResult` / `SmsException`；`spi` 包 2 个回执类型，公共签名零第三方 / 零框架类型
- 唯一实现内核 `sms4j-core:3.3.6` 为 `optional`（缺失时 `SmsPlugin.start()` 抛可读 `SmsException`）；只做同步发送，零存储、零线程池、零日志绑定
- 首期落地阿里云（`alibaba`）；回执走 `SmsHandler`，阿里云 HMAC-SHA1 验签，Handler 须注册在渲染首页的 Handler 之前
- 详细用法见 [aifei-sms/README.md](aifei-sms/README.md)，设计文档见 [docs/design.md](aifei-sms/docs/design.md)

### aifei-pay

基于 IJPay 的多支付通道聚合 SDK：把配置装配、交易动作与回调验签收口为稳定公共契约，换通道只改配置、不改业务代码。

- 根包精确 4 个类型：`PayClient` / `PayKit` / `PayNotifyKit` / `PayException`，`model` 包 4 个值对象、`spi` 包 2 个回执类型、`aifei` 包 `PayHandler`；零存储、不做幂等与状态机
- 交易动作：`createOrder` / `query` / `refund` / `channelName`；入参金额统一「分」（`long ...Fen`），出参为内核元字符串
- 回调验签支持公钥与证书双模式、多凭据轮换；`merchantId` 为交易方法首参，多应用 / 多通道隔离。`wxpay` 与 `aifei-weixin` 二选一、当前未落地
- 支付内核构件（`IJPay-AliPay-V3` / `alipay-sdk-java-v3` / `bcprov-jdk18on` / `dom4j`，以及各渠道 IJPay 构件）均为 `optional`，消费方须显式声明并锁定版本
- 详细用法见 [aifei-pay/README.md](aifei-pay/README.md)，设计文档见 [docs/design.md](aifei-pay/docs/design.md)

### aifei-email

出站邮件统一门面：基于 JavaMail（`com.sun.mail:javax.mail`）直接实现 SMTP 发送，换 SMTP 服务器只改 `email.*` 配置、业务代码零改动。

- 根包精确 4 个类型：`EmailClient` / `EmailKit` / `EmailMessage`（含内部 `Builder`）/ `EmailException`，公共成员 24 个；无 `spi` 包，公共签名零第三方 / 零框架类型
- 一个同步发送动作：纯文本 / HTML（两者同时给时组装 `multipart/alternative`，`text/plain` 在前、`text/html` 在后）/ 多收件人 / 抄送密送 / 附件字节（内存 `ByteArrayDataSource` 直传，不落盘）；成功无返回值，失败一律 `EmailException`
- 配置即通道：通道由 `email.<name>.*` 自动发现（7 个选项：`host` / `port` / `tls` / `username` / `password` / `from` / `nick-name`），`email.default-channel` 多通道必填；未知键启动即失败；`@Inject EmailClient` 每次现取默认通道，`stop() → start()` 换配置即时生效
- 唯一内核 `com.sun.mail:javax.mail:1.6.2` 为 **`optional`**（不向下传递，缺失时 `EmailPlugin.start()` 即抛可读 `EmailException`）；`aifei` 为 `provided`；零存储、零线程池、零日志绑定、零文件系统依赖
- 传递依赖 `javax.activation:activation:1.1`；许可证 CDDL + GPL with Classpath Exception，法务已确认 CPE 豁免可接受，声明见 [aifei-email/NOTICE](aifei-email/NOTICE)，登记依据见 [aifei-email/docs/design.md](aifei-email/docs/design.md) §10
- 详细用法见 [aifei-email/README.md](aifei-email/README.md)，设计文档见 [docs/design.md](aifei-email/docs/design.md)

## 构建

所有模块编译目标为 **Java 8**，需要 Maven 3.6+。根 `pom.xml` 兼作 BOM 与 reactor 聚合器（列出全部 33 个模块）。

```bash
# 第一步：安装根 BOM 到本地仓库（逐模块构建的前提；BOM 需先 release 才能发布子模块）
mvn -N install

# 第二步二选一
mvn clean verify          # 全量 reactor：一次构建 / 验证所有模块
cd aifei-tools && mvn clean verify   # 或逐模块构建（BOM 已安装后即可）
```

**命令口径**：`mvn clean install` 把模块安装到本地仓库（**运行 demo 前必须先执行**）；`mvn clean verify` / `mvn clean test` 只做本地编译与门禁验证、**不安装到本地仓库**。

**发布能力**：根 BOM 与 19 个库模块均配置了 `central-release` profile 与 `distributionManagement`（仅 snapshotRepository），使用 `mvn -Pcentral-release clean deploy` 提交 Maven Central；14 个 `*-demo` 示例工程不配置发布。具备发布配置 ≠ 已正式发布：`aifei-cache` 已发布版本 `1.1.0` 为冻结基线，源码主线为 **`1.2.0-SNAPSHOT`**；其余模块保持 `1.0.0-SNAPSHOT`，正式发布前不得去掉后缀。

完整的本地验证步骤、定版流程与 Maven Central 发布顺序见 [docs/本地验证与发布.md](docs/本地验证与发布.md)。

## 运行示例

仓库含 14 个可运行 demo（均为**示例工程，不发布**），统一在各 demo 目录下用脚本启停：脚本先 `mvn compile dependency:build-classpath` 生成 classpath，再以 `java -cp ... cn.hg.aifei.<模块>.demo.DemoApp` 启动。运行前须先安装被演示的库模块（见上节"构建"，各 demo README 的"前置"小节亦有说明）。

启动后一律打开 `http://localhost:<port>/`：根路径返回 200 跳转页（`view/demo/redirect.html`，meta refresh），自动进入该 demo 的演示页，无需记忆演示页路径。Windows 用 `.bat`，Linux / macOS 用 `.sh`，两者语义等价、端口与验证地址相同。

| demo 目录 | 启动 / 停止脚本 | 端口 | 验证地址 | 外部依赖 |
| --- | --- | --- | --- | --- |
| `aifei-sentinel-demo` | `start-demo.bat` / `start-demo.sh`、`start-demo-dashboard.bat` / `start-demo-dashboard.sh`、`start-dashboard.bat` / `start-dashboard.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 80（可用首个参数或 `DEMO_PORT` 改） | `http://localhost/` | 无（本地模式）；Dashboard 模式另需自备 sentinel-dashboard jar（8858） |
| `aifei-oss-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 80 | `http://localhost/` | 无（本地存储） |
| `aifei-websocket-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18090（WS 18091） | `http://localhost:18090/` | 无（本地回环） |
| `aifei-mq-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18100 | `http://localhost:18100/` | 默认需公网 MQTT broker（emqx / hivemq）与本机 Redis，离线时先精简 `mq.names` |
| `aifei-job-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18110 | `http://localhost:18110/` | 无 |
| `aifei-http-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18120 | `http://localhost:18120/` | 无（全程回环） |
| `aifei-trace-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18130 | `http://localhost:18130/` | 无 |
| `aifei-id-demo` | `start-demo.bat` / `start-demo.sh`（雪花）、`start-demo-segment.bat` / `start-demo-segment.sh`（号段）；停止 `stop-demo.bat` / `stop-demo.sh` | 18140 | `http://localhost:18140/` | 无（两脚本互斥，勿同时运行） |
| `aifei-excel-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18150 | `http://localhost:18150/` | 无 |
| `aifei-audit-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18160 | `http://localhost:18160/` | 无 |
| `aifei-i18n-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18170 | `http://localhost:18170/` | 无 |
| `aifei-sms-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18180 | `http://localhost:18180/` | 无（mock 发送，零外网） |
| `aifei-email-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18190 | `http://localhost:18190/` | 无（捕获型 Transport，零外网） |
| `aifei-tools-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18200 | `http://localhost:18200/` | 无（离线，数据随包，零外网） |

80 属特权端口，Linux / macOS 非 root 需以 `sudo` 运行启动脚本；`aifei-sentinel-demo` 可改用 `DEMO_PORT=18080 ./start-demo.sh` 换端口。

**正式部署**：库模块以 Maven 依赖方式集成进消费方应用，由消费方自行打包启动；本仓库不提供库模块的 `aifei-*.sh` / `aifei-*.bat` 部署脚本（`start` / `stop` / `restart`），`*-demo` 目录下的 `start-demo.*` / `stop-demo.*` 仅供本地演示，示例工程也不作为部署形态。

## 依赖说明

**框架内核**：本生态库模块按源码实际需要声明 `cn.aifei` 官方子构件（`aifei` / `aifei-enjoy` / `aifei-json` / `aifei-log` / `aifei-undertow` / `aifei-db`，均 `1.1.2`），由根 BOM 统一管理版本；库模块多为 `provided`、demo 为 `compile`。`aifei-excel` / `aifei-tools` 源码零引用，不声明任何 `cn.aifei` 依赖。该依赖不在本仓库产物内，请通过 aifei 官方渠道（<https://aifei.cn>）按其文档获取坐标与仓库配置；本仓库未内置其下载地址，故不在此臆造仓库 URL 或 `settings.xml` server 配置。下文各模块依赖口径中的 `aifei` 均指 `cn.aifei:aifei:1.1.2`（由 BOM 管理版本）。

- `aifei-cache`：`aifei` 为 `provided`，消费方应用自带；Caffeine、Jedis、Fury 为可选依赖，用哪个后端加哪个
- `aifei-sentinel`：`aifei` 为 `provided`，消费方应用自带；`sentinel-core` / `sentinel-parameter-flow-control` / `sentinel-datasource-extension` 为 `compile`，随 SDK 传递；`sentinel-transport-simple-http` 为 `provided + optional`，仅 Dashboard 模式由消费方提供
- `aifei-weixin`：`aifei` 为 `provided`，消费方应用自带（`Handler`/`Input`/`Output`/`Log` 由它提供；fastjson2 由消费方自带）
- `aifei-sa-token`：`aifei` 与 `undertow-core` 为 `provided`，`sa-token-core` 为 `compile`
- `aifei-websocket`：`aifei` 为 `provided`，**运行时零第三方依赖**（传输层为内建 JDK 自实现，无传输库与日志绑定要求）
- `aifei-mq`：`aifei` 为 `provided`，消费方应用自带；内存后端零第三方运行依赖，6 个真实后端的客户端（`rocketmq-client` / `mqttv3` / `mqttv5` / `amqp-client` / `kafka-clients` / `jedis`）均为 `optional`，用到哪个后端自带哪个，不向下游传递
- `aifei-lock`：`aifei` 为 `provided`，消费方应用自带；`aifei-cache`（由 BOM 管理为 `1.2.0-SNAPSHOT`）为 `optional`（**不向下游传递**，消费方必须显式引入，否则类加载期即 `NoClassDefFoundError`）；不直接依赖 Jedis
- `aifei-job`：`aifei` 为 `provided`，消费方应用自带；`quartz:2.3.2` 与 `slf4j-api:1.7.30` 为 **`compile`**，**会随本模块传递**（Quartz 版本冲突由消费方 `exclusion` 或显式对齐；`slf4j-api` 仅 Quartz 内部使用，不承诺日志语义），Quartz 的 `c3p0` / `mchange-commons-java` / `HikariCP-java7` 传递项已排空；不引入任何日志绑定
- `aifei-oss`：`aifei` 为 `provided`，消费方应用自带；实现内核 `x-file-storage-core`（`org.dromara.x-file-storage`）为 **`compile`**，属已在 `aifei-oss` 模块 `docs/design.md` 记录的显式例外，随本模块传递引入；各云厂商 SDK 由消费方按需自带；日志门面 `slf4j-api:1.7.36` 随之传递（消费方已有日志绑定即可），模块仅在测试期使用 `slf4j-simple`（`test` scope，不随发布）
- `aifei-id`：`aifei` 为 `provided`，消费方应用自带；`aifei-cache`（由 BOM 管理为 `1.2.0-SNAPSHOT`）与 `aifei-lock:1.0.0-SNAPSHOT` 均为 `optional`（**不向下游传递**，用到 `cache` / `lock` workerId 来源或 `cache` 号段存储时显式引入）；**零第三方**，不引入任何日志绑定
- `aifei-trace`：`aifei` 为 `provided`，消费方应用自带；**零第三方、无 Plugin、无配置键**——纯静态门面 + 使用方在自身 `AppConfig` 显式构造接入构件（`TraceLogFactory` / `TraceHandler`），不绑定任何日志实现（只面向 `cn.aifei.log` 接口，`Slf4jLogFactory` 等适配器由消费方经 aifei-log 自带）
- `aifei-http`：`aifei` 为 `provided`，消费方应用自带；**零第三方（纯 JDK `HttpURLConnection`）、无 `optional`、不引任何日志绑定**；不支持 HTTP/2，连接池仅受 JVM 全局 `http.maxConnections` / `http.keepAlive` 只读约束
- `aifei-excel`：模块 pom 不声明 `cn.aifei` 依赖（源码零引用），仅 `com.alibaba:easyexcel:3.3.2` 为 **`optional`**（**不向下游传递**，消费方要用读写与模板导出能力必须显式引入，缺失时首次调用抛可读 `ExcelException` 而非裸 `NoClassDefFoundError`）与 `junit:junit:4.13.2` 为 `test`，POI 4.1.2 随 EasyExcel 传递；零 DB、零 Web 面、无 Plugin、无配置键、不引任何日志绑定；读入支持 `.xls` / `.xlsx`（内核按文件签名自动识别），写出与模板导出默认产出 `.xlsx`，模板格式交 EasyExcel 处理（当前 `.xlsx` 模板可填充，`.xls` 模板交内核处理失败统一 `ExcelException`，不承诺填充）
- `aifei-audit`：`aifei:1.1.2` 为 `provided`，消费方应用自带；**零第三方 compile/runtime**（`junit` 仅 `test`），不引任何日志绑定（只面向 `cn.aifei.log` 接口），零 `java.sql`、零线程创建
- `aifei-i18n`：`aifei` 为 `provided`，消费方应用自带；`aifei-cache` 为 `provided + optional`（**不向下游传递**，仅 `kv` 来源需要，用到时消费方须显式引入）；**零第三方 compile 依赖**（`junit` 仅 `test`），不引任何日志绑定；Java 8 / class major 52
- `aifei-tools`：`aifei:1.1.2` 为 `provided`，消费方应用自带（源码零引用）；共 **9 子包**（`ipdb` / `captcha` / `qr` / `mask` / `kdf` / `crypto` / `random` / `xml` / `codec`）；三个能力内核 `org.lionsoul:ip2region:3.3.7`（IP 归属地）/ `com.google.zxing:core:3.5.3`（二维码，零传递、不引 javase）/ `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT`（captcha 集群存储）均为 **`optional`**（**不向下游传递**，用到哪个能力就显式引入哪个，缺失时首次调用抛可读模块异常而非裸 `NoClassDefFoundError`）；captcha 单机、mask 脱敏与四个新增纯 JDK 子包零外部依赖；零日志绑定、零 DB、零 Web 面；Java 8 / class major 52
- `aifei-sms`：`aifei:1.1.2` 为 `provided`，消费方应用自带；唯一内核 `org.dromara.sms4j:sms4j-core:3.3.6` 为 **`optional`**（**不向下游传递**，缺失时 `SmsPlugin.start()` 抛可读 `SmsException`）；零日志绑定、零存储、同步发送
- `aifei-pay`：`aifei:1.1.2` 为 `provided`，消费方应用自带；`IJPay-AliPay-V3:3.0.0` / `alipay-sdk-java-v3:3.1.89.ALL` / `bcprov-jdk18on:1.86` / `dom4j:2.1.5` 均为 **`optional`**，消费方须显式声明，且不要引入 `bcprov-jdk15on`、`dom4j` 不得升到字节码 55 的版本；零存储、不做幂等
- `aifei-email`：`aifei:1.1.2` 为 `provided`，消费方应用自带；唯一内核 `com.sun.mail:javax.mail:1.6.2` 为 **`optional`**（**不向下游传递**，缺失时 `EmailPlugin.start()` 抛可读 `EmailException`，非 `compile` 例外），传递依赖 `javax.activation:activation:1.1`；`javax.mail:1.6.2` 许可证为 **CDDL 1.1 + GPL 2.0 with Classpath Exception**，`javax.activation:1.1` 为 **CDDL 1.0 + GPL 2.0 with Classpath Exception**，法务已确认 CPE 豁免可接受，声明见 `aifei-email/LICENSE` / `aifei-email/NOTICE`、登记依据见 `aifei-email/docs/design.md` §10；零日志绑定、零存储、零文件系统依赖、同步发送、禁 starter

**装配类写法约定**：下文及所有 demo 中，应用装配类统一声明为 `implements AifeiConfig<In, Out>`（`In` / `Out` 为应用自身的输入 / 输出类型，可替换为具体类型如 `AifeiConfig<OrderRequest, Result>`）；不使用裸类型 `implements AifeiConfig`（会产生编译警告），也不使用 `extends AppConfig`。各模块在 `config(Plugins)` / `config(Settings)` 中按自身需要装配插件或接入构件。

## 许可证

[Apache License 2.0](LICENSE)
