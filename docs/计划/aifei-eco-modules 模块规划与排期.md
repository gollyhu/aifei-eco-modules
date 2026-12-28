# aifei-eco-modules 模块规划与排期

> 工期口径：单人估算（人周），不含需求评审与外部联调等待。
> 事实来源：各模块 `pom.xml`、源码引用与架构门禁测试。

## 一、规划依据

1. **框架内核已覆盖，不得重复建设**：HTTP/Undertow、AOP/DI、路由与 Handler、JSON、Log、Enjoy 模板、`aifei-db`（ORM）。
2. **官方 `jfinal/aifei-eco` 生态近乎空白**：只有 `aifei-doc`、`aifei-demo`、`aifei-cache`、`aifei-redis`（官方已建议改用 cache）、`aifei-cron4j`（仅 5 段式 cron）。缺口由本仓库定义。
3. **仓库纪律对每个新模块一律生效**：Java 8（class major 52）、公共 API 零框架类型/零第三方类型（已登记例外除外）、根包公共类型数量精确且由架构门禁断言、`aifei-all` 为 `provided`、第三方 SDK 为 `optional`、原则上配 `demo`（不发布）与文档四件套（README / design / AGENTS / testing）。
4. **版本与例外以事实来源为准**：依赖 scope、公共面数量、已登记例外见各模块 `pom.xml`、`docs/design.md` 与各模块 `AGENTS.md`；本文件只记结论与指针，不复述细节。

## 二、现状全景

### 2.1 已交付模块

19 个库模块、14 个 demo，均独立发版；仓库根 pom 兼作聚合器与 BOM，先 `mvn -N install` 安装根 BOM 后可按模块构建或在根执行全量 reactor。

| 模块 | 版本 | 首次入库 | 定位 |
| --- | --- | --- | --- |
| `aifei-cache` | 1.2.0-SNAPSHOT | 2026-10-12 | 多实例缓存与计数；含 CAS 条件操作；唯一正式发布的基线（`1.1.0` 已发布并冻结，源码主线为 `1.2.0-SNAPSHOT`，配置 Maven Central 发布 profile） |
| `aifei-sentinel` | 1.0.0-SNAPSHOT | 2026-10-12 | Sentinel 流控/熔断/系统保护接入 |
| `aifei-weixin` | 1.0.0-SNAPSHOT | 2026-10-12 | 公众号 / 小程序 / 微信支付 V3 |
| `aifei-sa-token` | 1.0.0-SNAPSHOT | 2026-10-13 | 认证鉴权；`aifei-cache` 可作可选持久层 |
| `aifei-websocket` | 1.0.0-SNAPSHOT | 2026-10-14 | 客户端出站 + 服务端接收；JDK 自实现 RFC6455 |
| `aifei-mq` | 1.0.0-SNAPSHOT | 2026-10-16 | 异步消息，7 个后端（含进程内 memory） |
| `aifei-oss` | 1.0.0-SNAPSHOT | 2026-10-16 | X File Storage 多平台对象存储 |
| `aifei-lock` | 1.0.0-SNAPSHOT | 2026-11-06 | 分布式锁，基于 cache 的 CAS 实现 |
| `aifei-job` | 1.0.0-SNAPSHOT | 2026-11-10 | 应用内定时任务，复用 Quartz `CronExpression` 做表达式校验与触发计算 |
| `aifei-http` | 1.0.0-SNAPSHOT | 2026-11-11 | 出站 HTTP 统一客户端，纯 JDK 实现 |
| `aifei-id` | 1.0.0-SNAPSHOT | 2026-11-11 | 雪花 / 号段分布式 ID |
| `aifei-trace` | 1.0.0-SNAPSHOT | 2026-11-11 | traceId 链路上下文 + 日志贯通 + Web 入口绑定清理 |
| `aifei-excel` | 1.0.0-SNAPSHOT | 2026-11-18 | Excel 注解映射与流式读写，EasyExcel 为 `optional` |
| `aifei-audit` | 1.0.0-SNAPSHOT | 2026-11-18 | 注解式操作审计：结构化事件 + `AuditSink` SPI，零生态依赖 |
| `aifei-i18n` | 1.0.0-SNAPSHOT | 2026-11-19 | 国际化：开放来源扩展 + 3 默认来源 + 单条取文案/整包导出 + Enjoy 三条模板指令 |
| `aifei-tools` | 1.0.0-SNAPSHOT | 2026-11-20 | 极简工具集：9 子包（`ipdb` / `captcha` / `qr` / `mask` / `kdf` / `crypto` / `random` / `xml` / `codec`），子包隔离、内核 `optional` |
| `aifei-sms` | 1.0.0-SNAPSHOT | 2026-11-26 | 短信通道：sms4j-core 二次封装，模板发送 + 回执验签，`optional` 内核 |
| `aifei-pay` | 1.0.0-SNAPSHOT | 2026-11-26 | 多渠道支付：支付宝 V2 / V3、QQ、京东、银联、PayPal、Stripe、富友、XPay，各渠道 IJPay 内核 `optional`，下单 / 查单 / 退款 / 回调验签 |
| `aifei-email` | 1.0.0-SNAPSHOT | 2026-11-26 | 出站邮件：sms4j-Email-core 二次封装（`optional`），纯文本 / HTML / 模板发送，多收件人、抄送密送、字节附件，多 SMTP 配置池 |

14 个 demo（不发布）：`aifei-sentinel-demo` / `aifei-websocket-demo` / `aifei-mq-demo` / `aifei-oss-demo` / `aifei-job-demo` / `aifei-id-demo` / `aifei-http-demo` / `aifei-trace-demo` / `aifei-excel-demo` / `aifei-i18n-demo` / `aifei-audit-demo` / `aifei-sms-demo` / `aifei-email-demo` / `aifei-tools-demo`。`aifei-cache` / `aifei-lock` / `aifei-sa-token` / `aifei-weixin` / `aifei-pay` 无独立 demo。

框架内核基线：`aifei-excel` / `aifei-tools` 源码零引用、不声明任何 `cn.aifei` 依赖；其余 17 个库模块以 `provided` 声明 `cn.aifei:aifei:1.1.2`，由宿主应用自带、不向下游传递；`aifei-i18n` 另以 `provided` 声明 `aifei-enjoy`、`aifei-db`。

### 2.2 需求输入与文档规范

- `需求` 下任务输入：`../需求/aifei-cache-1.1.0.md`、`aifei-http.md`、`aifei-job.md`、`aifei-lock.md`、`aifei-audit.md`、`aifei-i18n.md`、`aifei-tools.md`、`aifei-sms.md`、`aifei-pay.md`、`aifei-email.md`、`archive/aifei-mq.md`、`archive/aifei-excel.md`，以及本文件（`aifei-i18n-directive.md` 已废弃归档，唯一现行版本为 `aifei-i18n.md` §11）。
- 文档四件套：19 个已交付库模块中，除 `aifei-lock` 外均具备 `../../README.md` / `docs/design.md` / `AGENTS.md` / `docs/testing.md`；`aifei-lock` 按其设计决策不单设 `docs/testing.md`，测试策略与用例清单位于其 `docs/design.md` §6 与 `AGENTS.md`；14 个 demo 均有 `README.md`。
- 已声明例外见各模块 `docs/design.md` 与 `AGENTS.md`：4 项 `compile`（`aifei-oss` 的 x-file-storage-core、`aifei-sa-token` 的 sa-token-core、`aifei-job` 的 quartz 与 slf4j-api）、1 项公共面框架类型（`aifei-trace`）。`aifei-sentinel` 的 sentinel-core / parameter-flow-control / datasource-extension 三项为 `compile`，**已作为例外记录于 `aifei-sentinel/docs/design.md`**（随 SDK 传递，与根 `README.md`「依赖说明」口径一致），理由见 `aifei-sentinel/docs/design.md` §3.3。

### 2.3 能力缺口盘点

| 能力域 | 现状 | 结论 |
| --- | --- | --- |
| 入站 HTTP | 框架 `aifei-undertow` + HIO | 框架覆盖，不建 |
| 出站 HTTP | `aifei-http` 已交付 | 已覆盖 |
| 数据文件 | `aifei-excel` 已交付 | 已覆盖 |
| 标识生成 | `aifei-id` 已交付 | 已覆盖 |
| 可观测 | `aifei-trace` 已交付（链路 traceId）；`aifei-log` 仅日志门面；指标无暴露端点 | 链路已覆盖；指标待建 `aifei-metrics` |
| 第三方通道 | `aifei-weixin`（公众号/小程序/支付）、`aifei-sms`（短信）、`aifei-pay`（支付宝 V2/V3、QQ、京东、银联、PayPal、Stripe、富友、XPay）、`aifei-email`（邮件）已交付；APP 推送无 | 邮件已覆盖；APP 推送未排期 |
| 流量治理 | `aifei-sentinel` | 已覆盖 |
| 异步消息 | `aifei-mq`（7 后端） | 已覆盖 |
| 调度 | `aifei-job` 1.0.0-SNAPSHOT 已交付；v1.1 集群互斥未启动 | 应用内调度已覆盖 |
| 认证鉴权 | `aifei-sa-token` | 已覆盖 |
| 操作审计 | `aifei-audit` 1.0.0-SNAPSHOT 已交付（注解式事件 + `AuditSink` SPI） | 已覆盖 |
| 多语言 | `aifei-i18n` 1.0.0-SNAPSHOT 已交付（开放来源 + 3 默认来源 + 整包导出 + Enjoy 三条指令） | 已覆盖 |
| 运维小工具 | `aifei-tools` 1.0.0-SNAPSHOT 已交付（ipdb / captcha / qr / mask / kdf / crypto / random / xml / codec 九子包，kdf 为纠错补入、后四个为本次新增） | 已覆盖 |

## 三、建设结论与模块清单

### 3.1 第一档：已交付（2026-11-10 ~ 11-26）

| 模块 | 坐标 | 补的缺口 | 公共面（实际） | 依赖策略 |
| --- | --- | --- | --- | --- |
| `aifei-http` | `io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT` | 出站 HTTP：超时、重试、拦截器、请求/响应编解码 | 根包 6 类：`HttpClient` / `HttpRequest` / `HttpResponse` / `HttpKit` / `HttpException` / `HttpInterceptor` | 零第三方；纯 JDK `HttpURLConnection` |
| `aifei-excel` | `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT` | Excel 读写：注解映射、一次性与流式分批 | 根包 5 类：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` | EasyExcel `optional` |
| `aifei-id` | `io.github.gollyhu:aifei-id:1.0.0-SNAPSHOT` | 分布式 ID：雪花 + 号段 | 4 类：`IdGenerator` / `IdKit` / `IdException` + `aifei.IdPlugin` | 零第三方；`aifei-cache` / `aifei-lock` 均 `optional` |
| `aifei-trace` | `io.github.gollyhu:aifei-trace:1.0.0-SNAPSHOT` | traceId 全链路贯穿 | 7 类（公共）：根包 5 类（`TraceKit` / `TraceIdGenerator` / `DefaultTraceIdGenerator` / `TraceLog` / `TraceLogFactory`，另包级 `TraceContext`）+ `web` 2 类（`TraceHandler` / `TraceIdExtractor`） | 零第三方；依赖 `aifei-log` 门面（模块已声明例外） |
| `aifei-job` | `io.github.gollyhu:aifei-job:1.0.0-SNAPSHOT` | 应用内定时任务 | 根包 7 类 | quartz + slf4j-api `compile`（模块已声明例外） |
| `aifei-audit` | `io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT` | 注解式操作审计：结构化事件 + 落点 SPI | 根包 + `spi` 3 类 + `aifei` 插件 | 零第三方 compile/runtime（junit 仅 test） |
| `aifei-i18n` | `io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT` | 多语言：后端取文案 + 前端语言包下发 + Enjoy 三指令 | 根包 6 + `web` 2 + `aifei` 1 = 精确 9 类 | 零第三方；`aifei-cache` 为 `optional`（KV 来源） |
| `aifei-tools` | `io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT` | 极简工具集：IP 归属地 / 验证码 / 二维码 / 脱敏 / 密钥派生 / 摘要与认证码 / 安全随机 / XML 解析 / gzip 解压（九子包 ipdb / captcha / qr / mask / kdf / crypto / random / xml / codec） | 根包零类型，公共 API 全在 `ipdb` / `captcha` / `qr` / `mask` / `kdf` / `crypto` / `random` / `xml` / `codec` 九个子包 | ip2region `3.3.7` / ZXing core `3.5.3` / aifei-cache 均 `optional` |
| `aifei-sms` | `io.github.gollyhu:aifei-sms:1.0.0-SNAPSHOT` | 短信通道：模板化发送 + 回执接收验签 | 根包 4 类 + `spi` 2 类 | sms4j-core `3.3.6` 为 `optional`；同步发送、零存储 |
| `aifei-pay` | `io.github.gollyhu:aifei-pay:1.0.0-SNAPSHOT` | 多渠道支付：支付宝 V2 / V3、QQ、京东、银联、PayPal、Stripe、富友、XPay 的下单 + 查单 + 退款 + 回调验签 | 根包 4 类 + `model` 4 类 | 各渠道 IJPay 构件均 `optional`；零存储、不做幂等 |
| `aifei-email` | `io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT` | 出站邮件：纯文本 / HTML / 模板发送，多收件人 + 抄送密送 + 字节附件，多 SMTP 配置池 | 根包 5 类 + `aifei` 插件 2 类（无 `spi` 包） | sms4j-Email-core `3.3.6` 为 `optional`；同步发送、零存储 |

> **`aifei-http` 依赖口径**：零第三方纯 JDK，不引入 okhttp、不设 provider 扩展点；另有同仓一手可选模块 `io.github.gollyhu:aifei-tools`（`optional`，gzip 解压委托其 `CodecUtil.gunzip`）。四条能力边界：① 不支持 HTTP/2；② 连接池受 JVM 全局属性 `http.maxConnections` / `http.keepAlive` 约束、不可按实例调参，模块不得改写；③ 超时仅 connect / read 两段，无整体 deadline、不可取消在途请求；④ gzip 委托 aifei-tools、Cookie 由业务经请求头管理、重定向固定不跟随。资源名唯一拼装点 `internal.HttpResource`，模块零 `aifei-sentinel` 依赖。

### 3.2 第二档：待建设

| 模块 | 坐标 | 补的缺口 | 公共面（设计口径 / 预估） | 依赖策略 | 工期 |
| --- | --- | --- | --- | --- | --- |
| `aifei-metrics` | `io.github.gollyhu:aifei-metrics:1.0.0-SNAPSHOT` | 运行指标采集 + Prometheus 文本端点 | `MetricsKit` / `Metric` / `MetricsException` | 零第三方（自实现文本格式） | 2 周 |

### 3.3 第三档：待定（需先验证或设计决策，不预先承诺）

| 模块 | 价值 | 前置风险 | 结论 |
| --- | --- | --- | --- |
| `aifei-openapi` | 接口文档生成 | 依赖 aifei 路由反射元数据是否足够，未验证 | **先做 3 天可行性验证**，通过才立项 |

## 四、依赖关系与关联分析

### 4.1 模块角色分层

| 层级 | 模块 |
| --- | --- |
| 库模块（SDK，19 个） | `aifei-cache` `aifei-lock` `aifei-sentinel` `aifei-weixin` `aifei-sa-token` `aifei-websocket` `aifei-mq` `aifei-oss` `aifei-job` `aifei-http` `aifei-excel` `aifei-id` `aifei-trace` `aifei-audit` `aifei-i18n` `aifei-tools` `aifei-sms` `aifei-pay` `aifei-email` |
| 示例工程（14 个，不发布） | `aifei-sentinel-demo` `aifei-websocket-demo` `aifei-mq-demo` `aifei-oss-demo` `aifei-job-demo` `aifei-id-demo` `aifei-http-demo` `aifei-trace-demo` `aifei-excel-demo` `aifei-i18n-demo` `aifei-audit-demo` `aifei-sms-demo` `aifei-email-demo` `aifei-tools-demo` |

### 4.2 已落地的代码级依赖（3 条，全部 `optional`）

```mermaid
graph TD
    KERNEL["aifei 框架内核 1.1.2（除 excel/tools 外均 aifei/provided，宿主自带）"]
    CACHE["aifei-cache:1.1.0"]
    LOCK["aifei-lock:1.0.0-SNAPSHOT"]
    ID["aifei-id:1.0.0-SNAPSHOT"]
    SATOKEN["aifei-sa-token:1.0.0-SNAPSHOT"]

    KERNEL --> CACHE
    KERNEL --> LOCK
    KERNEL --> ID
    KERNEL --> SATOKEN
    LOCK -. "optional 硬引用" .-> CACHE
    ID -. "optional + Class.forName 探测" .-> CACHE
    ID -. "optional + Class.forName 探测" .-> LOCK
    SATOKEN -. "optional 硬引用" .-> CACHE
```

| 依赖方 | 被依赖方 | 性质 | 代码证据 |
| --- | --- | --- | --- |
| `aifei-lock` | `aifei-cache` | `optional`，硬引用 | `CacheLockStore` 引用 `Cache` / `CacheKit`，基于 `putIfAbsent` / `removeIfEquals` / `expireIfEquals` / `supportsCas` 实现原子锁 |
| `aifei-id` | `aifei-cache` + `aifei-lock` | `optional`，运行期按配置探测 | `IdDeps` 用 `Class.forName(name, false, loader)` 探测 `CounterKit` / `LockKit`，仅 `id.segment.store=cache` 或 `id.worker.source=cache/lock` 时需要 |
| `aifei-sa-token` | `aifei-cache` | `optional`，硬引用 | `CacheSaTokenDao` 实现 `SaTokenDao`，以 `Cache` 作登录态持久层 |

`cache` 是事实上的底层基座，`lock` / `id` / `sa-token` 只向它单向依赖，`cache` 从不反向引用兄弟模块。所有跨模块依赖均为 `optional`、阻断传递，缺失时由 `IdDeps` / `LockErrors` 给出可读错误，而非直接 `NoClassDefFoundError`。`sms` / `pay` 的 sms4j / IJPay 内核依赖同为第三方 `optional`（缺失时经 `SmsPlugin` / `AliPayPlugin` 给可读错误），不构成生态模块间依赖。

### 4.3 规划中 / 契约级关联（非代码依赖）

| 关联 | 当前状态 | 耦合方式 |
| --- | --- | --- |
| `aifei-lock` → `aifei-job:1.1.0` | 未启动（集群互斥） | `job.cluster.enabled=true` 时 `optional` 探测；锁语义完全交给 lock，本模块不复制 |
| `aifei-http` ↔ `aifei-sentinel` | http 已交付 | sentinel 资源名 = http 接口标识；`HttpRequest.resource` 缺省为 `METHOD + " " + host + path`（去 query），规则 JSON 的 `resource` 须严格一致 |
| `aifei-trace` 贯通 `http` / `mq` / `websocket` / `job` | trace 已交付，仅 Web 入口绑定清理 | trace 零生态模块依赖；跨模块传播走 HTTP 头 / MQ 消息头 / WS 帧头 / Job 事件，由各消费模块自行承载 |
| `aifei-weixin` → `aifei-pay` | pay 已交付（11-26），仅语义对齐、无代码依赖 | 两侧支付动作语义对齐；支付宝走 pay，微信支付走 weixin，模块间无 import |
| `aifei-sms` → `aifei-email` | email 已交付（11-26），仅形态对齐、无代码依赖 | 同为 sms4j 插件二次封装；邮件走 `sms4j-Email-core` 与 `internal.smtp` 适配层，不复用短信收发代码 |
| `aifei-oss` ↔ `aifei-excel` | excel 已交付，oss 独立 | 导入源 / 导出落盘的组合关系，两者无代码依赖 |
| `aifei-http` ↔ `aifei-weixin` | 技术路线一致（非运行时依赖） | 同为纯 JDK `HttpURLConnection` 路线，http 参考 weixin 的实现经验 |

另有架构同构关系：`aifei-websocket` / `aifei-cache` 共享「后端扩展点 + 静态注册表 + 命名实例」范式，`aifei-mq` 保留「静态门面 + 工厂表 + 命名实例」范式但不设 SPI / `ServiceLoader`（http / excel 不设扩展点）；`aifei-sentinel` / `aifei-sa-token` 都通过 `cn.aifei.aop.Interceptor` 挂接横切逻辑。这些是模式复用而非代码依赖，由 `ArchitectureBoundaryTest` / `KernelBindingTest` 守护边界。

### 4.4 依赖形成与约束判断

1. **方向只能自底向上**：`cache` → `lock` → `job` / `id` / `sa-token` 这条链单向。任何让 `cache` 反向引用上层模块的改动都会引入循环依赖，破坏其基座定位。
2. **`optional` + 探测是刻意取舍**：跨模块依赖不向下传递，消费者必须显式声明所需坐标。"能形成依赖"不等于"自动获得依赖"——例如 `aifei-id-demo` 只声明 `aifei-id`，雪花模式可跑，号段模式还需引入 `aifei-cache`，否则启动期给出可读错误，属于契约式关联而非隐式耦合。
3. **能力协同不应升级为代码依赖**：`trace` 贯通 `mq` / `ws` / `job`、`http` 对齐 `sentinel`，正确做法是通过公共数据契约（消息头 / 帧头 / 资源名字符串）解耦，而非库模块互相 `import`——否则会撞上「公共 API 零第三方类型、零框架类型、根包公共类型数量精确」的门禁。
4. **版本管理已收敛**：已发布的 `aifei-cache:1.1.0` 冻结，源码主线为 `1.2.0-SNAPSHOT`；其余 18 个库模块为 `1.0.0-SNAPSHOT`。根 pom 兼作 BOM 统一依赖版本，`lock` / `sa-token` / `id` / `i18n` / `tools` 不再各自写死 cache 版本，后续升级只改 BOM 即可。

## 五、排期

### 5.1 已完成（2026-11-10 ~ 11-26）

| 模块 | 入库日期 | 交付情况 |
| --- | --- | --- |
| `aifei-job` | 11-10 | 库模块 + demo + 设计文档 + 门禁测试 |
| `aifei-http` | 11-11 | 库模块 + demo + 设计文档 + 门禁测试 |
| `aifei-id` | 11-11 | 库模块 + demo + 设计文档 + 门禁测试 |
| `aifei-trace` | 11-11 | 库模块 + demo + 设计文档 + 门禁测试 |
| `aifei-audit` | 11-18 | 库模块 + demo + 设计文档 + 门禁测试 |
| `aifei-excel` | 11-18 | 库模块 + demo + 设计文档 + 门禁测试 |
| `aifei-i18n` | 11-19 | 库模块 + demo（指令 3 条）+ 设计文档 + 门禁测试 |
| `aifei-tools` | 11-20 | 库模块（ipdb / captcha / qr / mask / kdf / crypto / random / xml / codec 九子包）+ 设计文档 + 门禁测试 |
| `aifei-sms` | 11-26 | 库模块 + demo（六场景，零外网）+ 设计文档 + 门禁测试 |
| `aifei-pay` | 11-26 | 库模块 + 设计文档 + 门禁测试 + 发布文档（无 demo） |
| `aifei-email` | 11-26 | 库模块 + demo + 设计文档 + 门禁测试（7 个测试类） |

`aifei-log` 上下文能力由 `TraceLogFactory` 包装解决（不注入 MDC）；`aifei-http` 资源名规则已落地；`aifei-openapi` 可行性验证未启动。

### 5.2 待推进（起算日 2026-11-30，周一）

| 阶段 | 周次 | 时间 | 内容 | 阶段里程碑 |
| --- | --- | --- | --- | --- |
| P0 可行性 | W1 前半 | 11/30 – 12/02 | `aifei-openapi` 路由反射元数据验证（3 天，不阻塞第二档） | 结论写入 `需求`，决定是否立项 |
| P1 运维 | W1 – W2 | 11/30 – 12/11 | `aifei-metrics` 全量交付（含 demo） | `mvn clean verify` 0/0；门禁通过；可发布 1.0.0 |
| — 假期 — | — | 02/06 – 02/14 | 春节，不排期 | — |
| 待定 | — | 视 P0 与设计决策 | `aifei-openapi`（通过后 3 周）、`aifei-job:1.1.0` 集群互斥 | — |


### 5.3 待推进依赖关系

```text
P0 openapi 可行性验证 ─→ aifei-openapi（决定是否立项）

aifei-email ─→ 库模块 + aifei-email-demo（已交付）

aifei-lock 1.0.0-SNAPSHOT ─→ aifei-job:1.1.0（集群互斥，未启动）

aifei-weixin（PayApi 契约）─→ aifei-pay（已交付，仅语义对齐、无代码依赖）
aifei-log ─→ aifei-trace（已交付，后续跨模块传播由消费模块承载）
```

## 六、明确不建议建设

| 候选 | 不建理由 |
| --- | --- |
| `aifei-event`（进程内事件总线） | `aifei-mq` 的 memory 后端已是进程内总线；不立项 |
| `aifei-redis` | 官方已建议用 `aifei-cache` 替代 |
| `aifei-session` | `aifei-sa-token` 已覆盖登录态与跨实例共享 |
| `aifei-tenant`（多租户） | 需改 SQL 生成、侵入 `aifei-db` 内部，违反「公共 API 实现无关」且无法用门禁守护 |
| 注册中心 / 配置中心 / 网关 / 工作流 DAG | 属基础设施另立；工作流已被 `aifei-job` 的边界明确排除 |
| `aifei-state` | 轻量替代（枚举 + 迁移表）够用，不进入排期 |
