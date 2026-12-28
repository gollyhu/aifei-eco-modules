# aifei-id-demo

`io.github.gollyhu:aifei-id` 的**示例工程**（**示例工程，不发布**）：演示雪花与号段两种发号策略，覆盖单号生成、并发去重、号段换段与装配状态四个场景；需本机 Redis 在线。

- HTTP 端口 **18140**（回环访问 `localhost`），依赖本机 Redis（127.0.0.1:6379）、零 CDN
- 单页入口 `http://localhost:18140/`（根路径返回 200 跳转页，meta refresh 进入 `/id/demo/page`；页面模板 `src/main/webapp/view/id/index.html`，本地 Vue）
- 依赖 `io.github.gollyhu:aifei-id:1.0.0-SNAPSHOT` + `cn.aifei:aifei:1.1.2` + `io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT` + `redis.clients:jedis` + `org.apache.fury:fury-core` + `io.undertow:undertow-core:2.2.39.Final`（均以 `compile` 自带）；零日志绑定（demo 自带 `ConsoleLogFactory`）

## 前置：先把 aifei-id 装入本地仓库

`aifei-id` 是库模块，需先安装到本地仓库（或按 [根 README 构建小节](../README.md#构建) 安装全部模块）：

```bat
cd ../aifei-id
mvn -q -DskipTests clean install
cd ../aifei-id-demo
```

并确认本机 Redis（`127.0.0.1:6379`）在线响应 `+PONG`；后端须支持 CAS（`cache.type=jedis`，本地 Caffeine 不满足启动期校验），`DemoAppConfig` 中 `CachePlugin` 排在 `IdPlugin` 之前。

## 两个启动脚本（互斥，勿同时运行）

本 demo 提供两份启动脚本，**共用 18140 端口，同一时刻只能运行一个**；切换前先用 `stop-demo.bat`（Windows）/ `stop-demo.sh`（Linux、macOS）停掉正在运行的那个。

| 脚本 | 策略 | 配置文件 | 关键配置 |
| --- | --- | --- | --- |
| `start-demo.bat` / `start-demo.sh` | 雪花（`1+41+10+12`） | `app-config.txt` | `id.strategy=snowflake`、`id.worker.source=cache`、`cache.type=jedis`、`cache.jedis.uri=redis://127.0.0.1:6379/0` |
| `start-demo-segment.bat` / `start-demo-segment.sh` | 号段 | `app-config-segment.txt` | `id.strategy=segment`、`id.segment.step=200`、`cache.type=jedis`、`cache.jedis.uri=redis://127.0.0.1:6379/0` |

```bat
start-demo.bat           :: 雪花模式启动（HTTP 18140），按 Ctrl+C 或运行 stop-demo.bat 结束，Windows
start-demo-segment.bat   :: 号段模式启动（HTTP 18140），与上一脚本互斥，Windows
stop-demo.bat            :: 按端口 18140 找到监听进程并结束，Windows
```

```bash
./start-demo.sh           # 雪花模式启动（HTTP 18140），Linux / macOS
./start-demo-segment.sh   # 号段模式启动（HTTP 18140），与上一脚本互斥，Linux / macOS
./stop-demo.sh            # 按端口 18140 找到监听进程并结束，Linux / macOS
```

两个脚本都做三步：`mvn compile dependency:build-classpath` → 读 classpath → 以 `-Ddemo.config=<配置文件> -Dundertow.port=18140 -Dundertow.host=127.0.0.1` 启动 `cn.hg.aifei.id.demo.DemoApp`（`.bat` 与 `.sh` 参数一致）。

启动后访问 `http://localhost:18140/` 即为正常：根路径返回 200 跳转页（meta refresh），自动进入 `/id/demo/page`；直达地址 `http://localhost:18140/id/demo/page`。

> 两份配置均须本机 Redis 在线；`CachePlugin` 必须先于 `IdPlugin`，共享后端须支持 CAS（`cache.type=jedis`）。号段计数器与雪花 workerId 计数均落共享缓存，重启后从共享计数器继续（见 [aifei-id README](../aifei-id/README.md)）。

## 演示端点（全部 GET，HTTP 恒 200，语义由信封 `code` 承载，`0` 成功）

端点逐字取自 `src/main/java/cn/hg/aifei/id/demo/service/IdDemoService.java`（类级 `@Path("/id/demo")`）。

| 端点 | 作用 | 参数 / 返回 |
| --- | --- | --- |
| `/id/demo/page` | 演示页视图，由 Enjoy 渲染 `webapp/view/id/index.html` | 返回模板名 `/id/index.html` |
| `/id/demo/state` | 装配状态快照 | `data = { installed, strategy, step }` |
| `/id/demo/next` | 场景①：单号生成 | `data = { id, firstSeen }`；`id` 为**字符串**（19 位 long 在 JS 中会丢精度） |
| `/id/demo/batch?size=2000` | 场景②：8 线程并发生成 + 去重计数 | `data = { size, unique, duplicated, first, last, costMillis }`；`duplicated` 恒为 0 |
| `/id/demo/segment?size=450` | 场景③：号段耗尽与换段过程 | `data = { step, generated, segments:[{index,start,end,count}], currentSegment }` |

页面要展示的 strategy / step / 段边界均由 **demo 自身配置或 ID 值自算**，不是 aifei-id 提供的状态查询 API（模块无状态查询能力）；生效 workerId 见 IdPlugin 启动日志，雪花位拆解中的 workerId 为页面按 ID 值自算。

## 配置出处

- `id.*` 键（`id.strategy` / `id.worker.source` / `id.worker.leaseMillis` / `id.segment.step` / `id.segment.key` / `id.state.ttlMillis`）的含义与合法取值见 [aifei-id README 配置节](../aifei-id/README.md)；解析与校验在 `IdPlugin.start()` 完成，配置有误即应用启动失败；`cache.type` / `cache.jedis.uri` 由 `CachePlugin` 解析。
- 非 `id.*` 的演示开关 `enjoyDevMode=true` 仅控制模板热加载。
- HTTP 端口不在配置文件里，由启动脚本的 `-Dundertow.port=18140` 传入。
- **装配与运行态读取分离**：`DemoAppConfig` 只负责装配；`DemoRuntimeConfig` 在装配期缓存 `id.*` 的只读镜像（`init(Prop)` + 静态 getter），供 `IdDemoService` 展示与段边界计算。

## 停止

```bat
stop-demo.bat    :: 按端口 18140 找到监听进程并结束，Windows
```

```bash
./stop-demo.sh    # 按端口 18140 找到监听进程并结束，Linux / macOS
```

## 极简设计

- **两个脚本、两种策略**：雪花与号段各用一份配置和启停脚本，同端口 18140 互斥运行；演示端点只调用 `IdKit` / `IdGenerator` 公共面，不触碰内部实现。
- **最小配置**：两份配置共用同一组 `cache.type=jedis` / `cache.jedis.uri`；雪花配 `id.strategy=snowflake` + `id.worker.source=cache`，号段配 `id.strategy=segment` + `id.segment.step=200`；不为 demo 新增配置键。
- **四个场景一页看完**：单号生成、并发去重、号段换段、装配状态直接呈现在同页，页面零 CDN、零构建工具。
- **共享后端前提**：需本机 Redis 在线且 `CachePlugin` 先于 `IdPlugin`；不给 demo 加额外存储或降级路径。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
