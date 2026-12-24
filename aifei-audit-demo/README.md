# aifei-audit-demo

`aifei-audit` 的示例工程：注解采集、手动埋点、落点切换、失败事件、`traceId` 关联、空态与错误态，全部在**单页**上可点可看。

- 端口：**18160**（HTTP）｜离线可跑｜零 CDN、零构建工具
- 依赖：`aifei` + `aifei-audit` + `aifei-trace` + `aifei-sa-token` + `aifei-mq`（示例工程行为，库模块零生态依赖）

## 运行

```bat
cd aifei-audit      && mvn -q -DskipTests clean install   :: 先把 4 个被演示的库依次装进本地仓库
cd ../aifei-trace   && mvn -q -DskipTests clean install
cd ../aifei-sa-token && mvn -q -DskipTests clean install
cd ../aifei-mq      && mvn -q -DskipTests clean install
cd ../aifei-audit-demo
start-demo.bat                                           :: 编译 + 启动，18160（Windows）
```

Linux / macOS 用同名脚本，语义与参数一致：

```bash
./start-demo.sh                                          # 编译 + 启动，18160
./stop-demo.sh                                           # 按 18160 结束监听进程
```

也可先在仓库根按 [根 README 构建小节](../README.md#构建) 安装全部模块，再回到本目录启动。

页面：`http://localhost:18160/`——根路径返回 200 跳转页（meta refresh），自动进入 `/audit/demo/page`；直达地址 `http://localhost:18160/audit/demo/page`。停服：`stop-demo.bat`（Windows）/ `stop-demo.sh`（Linux、macOS）。

日志：`src/main/resources/log4j2.xml` 只把 `cn.hg.aifei.audit` 放开到 **WARN** 输出到控制台，根 logger 保持 `error`（框架内部日志不刷屏）。故**场景 7 可在控制台看到模块 WARN**，例如：

```
15:17:54.357 WARN  [cn.hg.aifei.audit.AuditKit] - [aifei-audit] 落点交付失败，已按失败隔离吞掉: java.lang.IllegalStateException: demo-sink-failure
```

## 端点（全部 GET，HTTP 恒 200，语义由 code 承载）

| 端点 | 作用 | 场景 |
| --- | --- | --- |
| `/audit/demo/state` | 落点、装配口径、计数、`traceId`、操作人 | 顶部状态条 |
| `/audit/demo/events?since=` | 增量事件（seq 单调递增） | 事件流 |
| `/audit/demo/annotated` | `@Audit(action="order.cancel")` 业务动作 | 1 |
| `/audit/demo/unannotated` | 同包未标注动作（对照，零事件） | 1 |
| `/audit/demo/manual?times=3` | `AuditKit.record(action, desc)` 循环埋点 | 2 |
| `/audit/demo/sink/switch?name=` | 切换 memory / console / mq 落点 | 3 |
| `/audit/demo/failure` | 必抛 `IllegalStateException` 的动作 | 4 |
| `/audit/demo/failure/evidence` | 异常实例与冒泡实例是否同一 + 最近失败事件 | 4 |
| `/audit/demo/sink/fail?on=true` | 落点抛异常开关（失败隔离） | 7 |
| `/audit/demo/login?userId=alice` · `/logout` | 操作人来源（Sa-Token） | 操作人 |
| `/audit/demo/reset` | 清空展示数据与计数 | 6 |

## 接线要点（照抄即可）

```java
// 审计拦截器必须第一个传入；biz 包被审计，service 包（页面端点）不挂拦截器
routes.scan("cn.hg.aifei.audit.demo.biz", new AuditInterceptor(), new AuditedOrderService.ThrownCaptureInterceptor());
routes.scan("cn.hg.aifei.audit.demo.service");

// 容器内唯一的落点是「可切换委托 sink」：切换只改内部委托，业务代码零改动
AopKit.get().addSingletonObject(AuditSink.class, SwitchableAuditSink.create(new MemoryAuditSink(), new ConsoleAuditSink(), new MqAuditSink()));

// 零配置键：三个 supplier 注入点按需设置，未设置即该维度为空
plugins.add(new AuditPlugin()
        .setActorSupplier(new SaTokenActorSupplier())
        .setTraceIdSupplier(TraceKit::getTraceId)
        .setTenantIdSupplier(() -> "tenant-demo"));
```

`cn.aifei.eco.arch` 为逐字同步自官方示例的 HIO（类内容与版权块逐字保留，包名已本地化为 `cn.aifei.eco.arch`）。

- **`feed` 包**承载演示观测数据：`EventFeed` 保存事件流（21 要素平铺视图），`SinkCounters` 保存落点计数（`markDelivered()` / `markMemory()` / `markConsole()` / `markMq()` / `markMqConsumed()`，`reset()` 归零）。
- **装配与运行态读取分离**：`DemoAppConfig` 只负责装配；`DemoRuntimeConfig` 缓存 demo 自身配置源（`init(Prop)`），供 `AuditDemoService` 读取 sa-token 的 token 头名。

## 与设计的一处差异（只影响示例工程）

**业务异常由框架收敛为 `code=500` 响应**：审计拦截器必须让异常原样上抛才能记失败事件，故「同一实例」证据改由 `/failure/evidence` 读取（观察型拦截器记录冒泡实例，与业务抛出实例比对）。

## 极简设计

- **只演示公共面**：页面与端点只演示 `@Audit(action, desc)`、`AuditKit.record*`、落点切换与失败隔离，不改 `aifei-audit`，也不为其增加 API。
- **最小接线**：`routes.scan` 只注册一个审计拦截器 + 一个观测拦截器，容器内只注册可切换委托 sink；插件用无参构造 + 三个 supplier，零配置键。
- **一眼可仿**：接线要点与端点清单直接给出可复制代码，业务示例（订单取消）保持最小，不做额外抽象或配置项。
- **离线单页**：零 CDN、零构建工具，所有场景集中在单页，不引入外部服务或额外依赖。
- **不向库反向提需求**：为演示服务所需的差异（异常证据另置端点）只落在 demo，不写回库契约。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
