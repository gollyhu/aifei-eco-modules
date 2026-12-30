# aifei-eco-modules

Aifei 项目的生态补充，提供多种生态能力模块。

本仓库是 aifei 生态组件集合。根 `pom.xml` 兼作 BOM 与 reactor 聚合器：统一依赖版本，子模块不设 parent 而是 import 根 BOM。构建前先执行 `mvn -N install` 安装 BOM，之后可逐模块构建，也可在根执行 reactor 构建（`mvn clean verify`）。BOM 必须先 release 发布，子模块才能发布。

## 极简设计

**从使用者出发，直指目标，用最少的概念、最自然的表达，让事情本该有多简单，就有多简单。**

- 库模块业务代码只依赖极简公共面（`Client` / `Kit` / 注解等），换实现只改配置、不改代码；公共 API 不暴露第三方与框架内部类型。
- 每个模块（含示例工程）的文档都写明本模块的「极简设计」要点，全文准则见 [docs/极简设计准则.md](docs/极简设计准则.md)；新增模块的文档必须包含同一约定内容。

## 模块总览

共 33 个模块：19 个库模块 + 14 个示例工程。

| 模块 | 坐标 | 核心功能 |
| --- | --- | --- |
| [根 BOM（pom.xml）](pom.xml) | `io.github.gollyhu:aifei-eco-bom:1.0.0-SNAPSHOT` | 统一管理全部依赖版本，不含业务代码 |
| [aifei-cache](aifei-cache/README.md) | `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` | 缓存与计数：Caffeine / Redis 双后端，支持多实例 |
| [aifei-sentinel](aifei-sentinel/README.md) | `io.github.gollyhu:aifei-sentinel:1.0.0-SNAPSHOT` | Sentinel 流量治理接入：流控、熔断、系统保护 |
| [aifei-sentinel-demo](aifei-sentinel-demo/README.md) | （示例工程，不发布） | aifei-sentinel 的接入示例 |
| [aifei-weixin](aifei-weixin/README.md) | `io.github.gollyhu:aifei-weixin:1.0.0-SNAPSHOT` | 微信开发包：公众号、小程序与微信支付 V3 |
| [aifei-sa-token](aifei-sa-token/README.md) | `io.github.gollyhu:aifei-sa-token:1.0.0-SNAPSHOT` | Sa-Token 认证鉴权接入：登录态、角色权限、注解鉴权 |
| [aifei-websocket](aifei-websocket/README.md) | `io.github.gollyhu:aifei-websocket:1.0.0-SNAPSHOT` | WebSocket 双向能力：客户端出站连接与服务端接收连接，JDK 自实现 RFC6455 |
| [aifei-websocket-demo](aifei-websocket-demo/README.md) | （示例工程，不发布） | aifei-websocket 的接入示例 |
| [aifei-mq](aifei-mq/README.md) | `io.github.gollyhu:aifei-mq:1.0.0-SNAPSHOT` | 异步消息发送与订阅：内存后端开箱即用，真实 MQ 后端可扩展 |
| [aifei-mq-demo](aifei-mq-demo/README.md) | （示例工程，不发布） | aifei-mq 的接入示例 |
| [aifei-oss](aifei-oss/README.md) | `io.github.gollyhu:aifei-oss:1.0.0-SNAPSHOT` | 多平台对象存储：基于 X File Storage 封装，本地与各云平台同接口 |
| [aifei-oss-demo](aifei-oss-demo/README.md) | （示例工程，不发布） | aifei-oss 的接入示例 |
| [aifei-lock](aifei-lock/README.md) | `io.github.gollyhu:aifei-lock:1.0.0-SNAPSHOT` | 分布式锁：原子加锁、CAS 释放与续期 |
| [aifei-job](aifei-job/README.md) | `io.github.gollyhu:aifei-job:1.0.0-SNAPSHOT` | 应用内定时任务：cron、固定频率与固定延迟，异常隔离、优雅停机 |
| [aifei-job-demo](aifei-job-demo/README.md) | （示例工程，不发布） | aifei-job 的接入示例 |
| [aifei-id](aifei-id/README.md) | `io.github.gollyhu:aifei-id:1.0.0-SNAPSHOT` | 分布式 ID：雪花与号段双策略 |
| [aifei-id-demo](aifei-id-demo/README.md) | （示例工程，不发布） | aifei-id 的接入示例 |
| [aifei-trace](aifei-trace/README.md) | `io.github.gollyhu:aifei-trace:1.0.0-SNAPSHOT` | 请求链路贯通：链路上下文、日志 traceId 前缀、Web 入口绑定与清理 |
| [aifei-trace-demo](aifei-trace-demo/README.md) | （示例工程，不发布） | aifei-trace 的接入示例 |
| [aifei-http](aifei-http/README.md) | `io.github.gollyhu:aifei-http:1.0.0-SNAPSHOT` | 出站 HTTP 客户端：超时、重试、拦截、编解码统一，纯 JDK 实现 |
| [aifei-http-demo](aifei-http-demo/README.md) | （示例工程，不发布） | aifei-http 的接入示例 |
| [aifei-i18n](aifei-i18n/README.md) | `io.github.gollyhu:aifei-i18n:1.0.0-SNAPSHOT` | 国际化：properties / db 双默认来源，单条取文案与整包导出，Locale 贯通 |
| [aifei-i18n-demo](aifei-i18n-demo/README.md) | （示例工程，不发布） | aifei-i18n 的接入示例 |
| [aifei-excel](aifei-excel/README.md) | `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT` | Excel 读写与模板导出：注解模型加一次性 / 流式分批读写 |
| [aifei-excel-demo](aifei-excel-demo/README.md) | （示例工程，不发布） | aifei-excel 的接入示例 |
| [aifei-audit](aifei-audit/README.md) | `io.github.gollyhu:aifei-audit:1.0.0-SNAPSHOT` | 注解式操作审计：`@Audit` 采集与 `AuditKit` 埋点，事件交 `AuditSink` 落点 |
| [aifei-audit-demo](aifei-audit-demo/README.md) | （示例工程，不发布） | aifei-audit 的接入示例 |
| [aifei-tools](aifei-tools/README.md) | `io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT` | 工具集 9 个子包：ipdb / captcha / qr / mask / kdf / crypto / random / xml / codec |
| [aifei-tools-demo](aifei-tools-demo/README.md) | （示例工程，不发布） | aifei-tools 的接入示例 |
| [aifei-sms](aifei-sms/README.md) | `io.github.gollyhu:aifei-sms:1.0.0-SNAPSHOT` | 短信通道统一门面：模板化发送与回执接收，基于 sms4j 封装 |
| [aifei-sms-demo](aifei-sms-demo/README.md) | （示例工程，不发布） | aifei-sms 的接入示例 |
| [aifei-ijpay](aifei-ijpay/README.md) | `io.github.gollyhu:aifei-ijpay:1.0.0-SNAPSHOT` | 基于 IJPay 3.0.0 的多通道支付透传封装：10 种通道类型可装配，9 个通道落地下单 / 查单 / 退款与回调验签 |
| [aifei-email](aifei-email/README.md) | `io.github.gollyhu:aifei-email:1.0.0-SNAPSHOT` | 出站邮件统一门面：纯文本 / HTML / 附件发送，多 SMTP 通道按名切换 |
| [aifei-email-demo](aifei-email-demo/README.md) | （示例工程，不发布） | aifei-email 的接入示例 |

## 构建

所有模块编译目标为 Java 8，需要 Maven 3.6+。根 `pom.xml` 兼作 BOM 与 reactor 聚合器，列出全部 33 个模块。

```bash
# 第一步：安装根 BOM 到本地仓库（逐模块构建的前提；BOM 需先 release 才能发布子模块）
mvn -N install

# 第二步二选一
mvn clean verify          # 全量 reactor：一次构建 / 验证所有模块
cd aifei-tools && mvn clean verify   # 或逐模块构建（BOM 已安装后即可）
```

命令口径：`mvn clean install` 把模块安装到本地仓库（运行 demo 前必须先执行）；`mvn clean verify` / `mvn clean test` 只做本地编译与门禁验证，不安装到本地仓库。

发布能力：根 BOM 与 19 个库模块配置了 `central-release` profile 与 `distributionManagement`（仅 snapshotRepository），用 `mvn -Pcentral-release clean deploy` 提交 Maven Central；14 个 `*-demo` 不配置发布。具备发布配置不等于已正式发布：`aifei-cache` 已发布版本 `1.1.0` 为冻结基线，源码主线为 `1.2.0-SNAPSHOT`；其余模块保持 `1.0.0-SNAPSHOT`，正式发布前不得去掉后缀。版本说明以各模块 pom `<version>` 与发布记录为准，仅 `aifei-cache` 保留 `CHANGELOG.md`。

完整的本地验证步骤、定版流程与 Maven Central 发布顺序见 [docs/本地验证与发布.md](docs/本地验证与发布.md)。

## 运行示例

仓库含 14 个可运行 demo（均为示例工程，不发布），统一在各 demo 目录下用脚本启停：脚本先 `mvn compile dependency:build-classpath` 生成 classpath，再以 `java -cp ... cn.hg.aifei.<模块>.demo.DemoApp` 启动。运行前须先安装被演示的库模块（见上节"构建"，各 demo README 的"前置"小节亦有说明）。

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
| `aifei-id-demo` | `start-demo.bat` / `start-demo.sh`（雪花）、`start-demo-segment.bat` / `start-demo-segment.sh`（号段）；停止 `stop-demo.bat` / `stop-demo.sh` | 18140 | `http://localhost:18140/` | 本机 Redis（`cache.type=jedis`；两脚本互斥，勿同时运行） |
| `aifei-excel-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18150 | `http://localhost:18150/` | 无 |
| `aifei-audit-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18160 | `http://localhost:18160/` | 无 |
| `aifei-i18n-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18170 | `http://localhost:18170/` | 无 |
| `aifei-sms-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18180 | `http://localhost:18180/` | 无（mock 发送，零外网） |
| `aifei-email-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18190 | `http://localhost:18190/` | 无（捕获型 Transport，零外网） |
| `aifei-tools-demo` | `start-demo.bat` / `start-demo.sh`；停止 `stop-demo.bat` / `stop-demo.sh` | 18200 | `http://localhost:18200/` | 无（离线，数据随包，零外网） |

80 属特权端口，Linux / macOS 非 root 需以 `sudo` 运行启动脚本；`aifei-sentinel-demo` 可改用 `DEMO_PORT=18080 ./start-demo.sh` 换端口。

正式部署：库模块以 Maven 依赖方式集成进消费方应用，由消费方自行打包启动；本仓库不提供库模块的 `aifei-*.sh` / `aifei-*.bat` 部署脚本（`start` / `stop` / `restart`），`*-demo` 目录下的 `start-demo.*` / `stop-demo.*` 仅供本地演示，示例工程也不作为部署形态。

## 依赖说明

- `cn.aifei` 官方子构件（`aifei` / `aifei-enjoy` / `aifei-json` / `aifei-log` / `aifei-undertow` / `aifei-db`，均 `1.1.2`）由根 BOM 统一管理版本，不在本仓库产物内；请通过 aifei 官方渠道（<https://aifei.cn>）按其文档获取坐标与仓库配置，本仓库不提供其下载地址或 `settings.xml` 配置。各文档中的 `aifei` 均指 `cn.aifei:aifei:1.1.2`。
- 库模块的 `cn.aifei` 依赖多为 `provided`（消费方应用自带），示例工程为 `compile`；`aifei-excel` / `aifei-tools` 源码零引用，不声明任何 `cn.aifei` 依赖。
- 第三方依赖一律 `optional` 或 `provided`，不向下游传递，用哪个后端 / 内核就自带哪个；确需 `compile` 的例外已在对应模块的 `docs/design.md` 与 `AGENTS.md` 记录。
- 各模块的完整依赖清单、构件坐标与许可证说明见该模块 `README.md`。

装配类写法约定：各模块文档与所有 demo 中，应用装配类统一声明为 `implements AifeiConfig<In, Out>`（`In` / `Out` 为应用自身的输入 / 输出类型，可替换为具体类型如 `AifeiConfig<OrderRequest, Result>`）；不使用裸类型 `implements AifeiConfig`（会产生编译警告），也不使用 `extends AppConfig`。各模块在 `config(Plugins)` / `config(Settings)` 中按自身需要装配插件或接入构件。

## 许可证

[Apache License 2.0](LICENSE)
