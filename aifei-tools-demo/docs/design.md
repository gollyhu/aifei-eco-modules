# aifei-tools-demo 设计文档

> 版本：`1.0.0-SNAPSHOT`（SNAPSHOT 期间不升位）
> 定位：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT` 的**示例工程，不发布**到 Maven Central。
> 输入：`docs/prd.md`（11 条 P0，全部覆盖，见 §8.1 追溯矩阵）。
> 本文只做设计，不含产品代码；实现须严格遵守 `.codebuddy/rules/engineering-standards.md`。
> 边界：**不修改 `aifei-tools` 库代码**，不新增公共类型，不为 Demo 向库里加任何 API。

---

## 1. 实现方案

### 1.1 总体形态

单进程、单端口 **18200**、回环地址，Undertow + Aifei（Just Service + HIO）承载：

- 一个 Enjoy 模板页 `view/tools/index.html`（左侧固定菜单 + 右侧十个入口区块 + 许可区块），本地 Vue 3.5.44 全局构建 + 原生 `fetch`，**无构建工具、零 CDN**。
- 后端 `cn.hg.aifei.tools.demo` 下一个 `@Path` Service 对应一个工具（`mask`/`captcha`/`kdf`/`crypto`/`random`/`xml`/`codec`/`qr`/`ipdb`），加一个站点入口/元信息 Service。
- 所有响应走统一信封 `{ code, msg, data }`，HTTP 恒 **200**；二进制图片（验证码、二维码）以 **BASE64 放进 `data`**，前端拼 `data:image/png;base64,` 回显，因此 Handler 只需 JSON / HTML 两种输出，不引入二进制流分支。
- 数据文件（xdb ×2、mmdb ×1）随 JAR 打包在 `resources/ipdb/`，运行期**从 classpath 复制到临时目录**后再把路径交给 `IpSearcher`，不依赖机器上的外部绝对路径。

### 1.2 模块与包结构

```
aifei-tools-demo/
├── pom.xml                                   # 独立工程，无 parent，import 根 BOM
├── README.md                                 # 构建/启动/端点/数据来源与许可/已知限制
├── start-demo.bat / stop-demo.bat            # 18200 端口启停
├── docs/{prd.md, design.md}                  # 需求与设计（本文件）
└── src/main/
    ├── java/
    │   ├── cn/aifei/eco/arch/                # HIO 架构件
    │   │   ├── In.java  InParser.java
    │   │   ├── Out.java OutCode.java ContentType.java
    │   │   ├── IoDispatcher.java IoHandler.java TargetFactory.java
    │   └── cn/hg/aifei/tools/demo/
    │       ├── DemoApp.java                  # main → Aifei.start(new DemoAppConfig(), args)
    │       ├── DemoAppConfig.java            # 装配中心：Settings / Routes / Plugins / onStart / onStop
    │       ├── console/ConsoleLog.java ConsoleLogFactory.java   # 零日志绑定，System.out
    │       ├── service/                      # 一工具一 Service（见 §3.3）
    │       └── support/                      # Demo 自有的跨 Service 设施
    │           ├── DemoDataFiles.java        # classpath → 临时文件、SHA-256、指纹
    │           ├── IpGeoKit.java         # IpSearcher 生命周期 + GeoLite2 开关（读写锁）
    │           └── CaptchaModeHolder.java    # 集群存储模式镜像（模块无查询 API）
    ├── resources/
    │   ├── app-config.txt                    # enjoyDevMode / demo.mmdb.path / cache.*
    │   └── ipdb/{ip2region_v4.xdb, ip2region_v6.xdb, GeoLite2-City-Test.mmdb, CHECKSUMS.txt}
    └── webapp/
        ├── view/tools/index.html
        ├── view/demo/redirect.html           # 根路径跳转页（沿用 id-demo 习惯）
        └── assets/{css/tools-demo.css, js/tools-demo.js, lib/vue.global.prod.js}
```

包名 `cn.hg.aifei.tools.demo`（与 `cn.hg.aifei.id.demo` 同构，避免与库根包 `cn.hg.aifei.tools` 混层）。Demo **不使用 Plugin**：九个工具全是静态门面，无需装配；唯一装配动作是 `CachePlugin`（供 `CaptchaKit.enableClusterStore()` 的 `CacheKit.use()` 使用）。

### 1.3 技术选型与实证记录

| # | 结论 | 实证（真实读取的文件:行） | 对设计的影响 |
|---|---|---|---|
| E-01 | 服务端形态 = `UndertowServer` + 自定义 `IoDispatcher` + `IoHandler("view")`，端口/回环由 `-Dundertow.port` / `-Dundertow.host` 传入 | `aifei-id-demo/src/main/java/cn/hg/aifei/id/demo/DemoAppConfig.java:75-85`；`aifei-id-demo/start-demo.bat:24` | 直接复用该装配形态；端口 18200、host 127.0.0.1 |
| E-02 | 请求链路为 `Dispatcher.dispatch(path, In)` → `Handler.handle` → `Router.getAction` → `Invocation.invoke`；返回值统一为 `Out` | `aifei-id-demo/.../arch/IoDispatcher.java:29-36`、`IoHandler.java:58-113` | `Out` 只保留 `code/msg/data`，**不提供** id-demo 的 `getMessage()` 别名（PRD Q7 要求字段名为 `msg`） |
| E-03 | `webapp/assets/**` 由框架静态资源处理，`/assets/css/...` 不经 router | `aifei-id-demo/src/main/webapp/view/id/index.html:7-8`（同形态可分发包运行） | 前端资源放 `webapp/assets`，路由只需处理页面与 `/tools/demo/*` |
| E-04 | `aifei-tools` 的四个可选内核（ip2region / maxmind-db / zxing / aifei-cache）均为 `optional`，不传递 | `aifei-tools/pom.xml` 四处 `<optional>true</optional>`；`aifei-tools/README.md` §5 | Demo 必须**显式**声明这四个依赖（外加 caffeine） |
| E-05 | `CaptchaKit.enableClusterStore()` **单向**：只把 `store` 换成 `ClusterCaptchaStore`、`cluster=true`，**没有 disable**，也没有模式查询 API | `aifei-tools/.../captcha/CaptchaKit.java:137-141`（全文 150 行，无 disable/ isCluster） | UI 必须写「切换后需重启 Demo 才回到单机」；**验收顺序固定：先单机、后集群**；模式由 Demo 侧 `CaptchaModeHolder` 镜像 |
| E-06 | 集群存储取 `CacheKit.use()` 主缓存，值格式见类注释；缓存不可用收敛为 `CaptchaException` | `aifei-tools/.../captcha/internal/ClusterCaptchaStore.java:32-40` | 必须装配 `CachePlugin`，否则 `enableClusterStore()` 抛可读异常 |
| E-07 | `aifei-cache` 可用 `cache.type=caffeine` 进程内运行，`caffeine` 固定 2.9.3（高版本不支持 JDK 8） | `aifei-cache/README.md:35,52,289-301`；根 `pom.xml:120,305-309` | 零外部服务成立；配置只需 `cache.type`，其余取默认 |
| E-08 | `IpSearcher.open` 在建会话时**快照** `GeoIpState` 全局开关，`disableGeoIp()` 不影响已开会话 | `aifei-tools/.../ipdb/IpSearcher.java:17-19`、`internal/IpSession.java:84-95`、`IpKit.java:76-87` | 开关切换必须「改全局 → 关旧会话 → 开新会话」；并发用读写锁，禁止在旧会话上继续读 |
| E-09 | `IpSearcher.open(String,String[,IpQueryMode])` 只接受**文件路径**，不接受流/字节 | `IpSearcher.java:37-53` | 48.42 MB 数据在 JAR 内 → 必须复制到临时文件；不能传 `classpath:` |
| E-10 | Undertow 版本不在根 BOM 管理，各 demo 自定 `2.2.39.Final` | 根 `pom.xml` `dependencyManagement` 无 undertow；`aifei-id-demo/pom.xml:20,68-72` | **不改根 BOM**：Demo pom 用本地属性 `undertow.version=2.2.39.Final`（与 id-demo 完全一致），根 `pom.xml` 只追加 `<module>` |
| E-11 | 根 `pom.xml` 的 `<modules>` 当前**不含** `aifei-tools-demo` | 根 `pom.xml:58-91` | T01 追加一行 `<module>aifei-tools-demo</module>`（紧随 `aifei-tools`） |
| E-12 | 根 BOM 已统一 `ip2region 3.3.7` / `maxmind-db 2.1.0` / `zxing 3.5.3` / `caffeine 2.9.3` / `aifei-cache 1.2.0-SNAPSHOT` | 根 `pom.xml:112-126` | 除 `undertow-core` 外，Demo pom 只写 `groupId:artifactId`，版本由 BOM 提供 |
| E-13 | 本地 Vue 为 **3.5.44** 全局生产构建（MIT） | `aifei-id-demo/src/main/webapp/assets/lib/vue.global.prod.js` 首行 | 直接复制该文件，不升级、不引新资源 |
| E-14 | `IpSearcher` 的 IP 文本沿用 ip2region 宽松解析，**hostname 形式可能触发 DNS** | `aifei-tools/README.md` §6 条目「IP 文本解析沿用内核既有宽松性」 | Demo 必须**先做字面量校验**（IPv4 正则 / 含 `:` 的 IPv6），再交给库，保证零外网 |
| E-15 | 编译需保留参数名，否则 Service 参数退化为 `arg0` | `aifei-id-demo/pom.xml:87-89` | `maven-compiler-plugin` 必须 `<parameters>true</parameters>` |

#### 1.3.1 数据文件选型（不在运行期联网）

| 文件 | 来源 | 体积（实测） | SHA-256（实测） | 许可 |
|---|---|---|---|---|
| `ip2region_v4.xdb` | 本地 `C:\Workspace\opensource\ip2region\data\ip2region_v4.xdb`（ip2region 官方 maker 产物） | 11,123,858 B | `a29fb3e8b204dfdf45b9bc082e12845b5eaac18cd467849d2888baa9fde383c8` | 数据版权归数据提供方；代码 `Apache-2.0 OR MIT` |
| `ip2region_v6.xdb` | 同上（`ip2region_v6.xdb`） | 37,283,761 B | `1f0be1ffbbc3e4eeef10f354e01355f22f57ec649a496a17fd602539f3d384c1` | 同上 |
| `GeoLite2-City-Test.mmdb` | MaxMind-DB 仓库 `test-data`（Apache-2.0）。直连 `raw.githubusercontent.com` TLS 不可达，改用 jsDelivr 镜像：主 `https://fastly.jsdelivr.net/gh/maxmind/MaxMind-DB@main/test-data/GeoLite2-City-Test.mmdb`，备 `https://gcore.jsdelivr.net/gh/maxmind/MaxMind-DB@main/test-data/GeoLite2-City-Test.mmdb`（两者实测 HTTP 200） | **16,560 B**（实测） | `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f`（镜像文件实测） | 数据 `CC BY-SA 4.0` + GeoLite2 EULA；**样本/测试数据，非完整 GeoLite2-City** |

T02 取数命令（仅首次入库执行；运行期不联网）：

```bat
:: 主：fastly 镜像
curl -L -o src\main\resources\ipdb\GeoLite2-City-Test.mmdb ^
  "https://fastly.jsdelivr.net/gh/maxmind/MaxMind-DB@main/test-data/GeoLite2-City-Test.mmdb"
:: 备：gcore 镜像（主镜像不可用时）
curl -L -o src\main\resources\ipdb\GeoLite2-City-Test.mmdb ^
  "https://gcore.jsdelivr.net/gh/maxmind/MaxMind-DB@main/test-data/GeoLite2-City-Test.mmdb"
:: 入库后必须校验：16,560 B 且 SHA-256 匹配
certutil -hashfile src\main\resources\ipdb\GeoLite2-City-Test.mmdb SHA256
```

合计约 **48.42 MB**（48,424,179 B / 46.2 MiB）。构建期与运行期均**不下载**；数据文件是仓库内容，`mvn package` 只做资源拷贝（Maven 默认不 filtering，二进制不受损）。

随包测试库的已知网段（依据 MaxMind-DB `test-data` 的 source-data，主理人已实证；镜像文件已校验为合法 MMDB）：

| 样本 IP | `GeoLite2-City-Test.mmdb` 中的记录 | 用途 |
|---|---|---|
| `81.2.69.142` | `GB` / England / London | 境外双源样本（英文、`isp` 空串） |
| `175.16.199.1` | `CN` / 吉林 / 长春（`175.16.199.0/24`） | **境内 CN 分支样本**：GeoLite2 命中 `isoCode == CN` 后二次查 xdb，可真正验证该分支（xdb 侧须有该地址中文记录，T02 单源探针确认） |
| `2001:250::1` | `CN`（仅国家级，`2001:250::/31` 等） | IPv6 双源样本：CN 后二次查 xdb |
| `10.1.1.1` | 保留段，无记录 | 未收录样本（五段空串 + `matched=false`） |

因此 P0-07 的「CN 分支」在**默认随包**下即可验证，不需要完整 `GeoLite2-City.mmdb`；完整库仅用于更大范围的境外/境内覆盖（可选替换）。

#### 1.3.2 为什么复制到临时文件（而非直接读 classpath）

1. `IpSearcher.open` 收的是 `String` 路径，MaxMind `Reader` 也以 `File` + `MEMORY_MAPPED` 打开（库设计 §13.1），JAR 内条目没有文件系统路径；
2. 直接读 `target/classes/...` 只在 IDE/`mvn compile` 场景成立，`java -cp target/classes` 与“分发包”两种启动方式会分叉；
3. 统一走 `ClassLoader.getResourceAsStream("/ipdb/...")` → `Files.createTempDirectory("aifei-tools-demo-ipdb-")` → `Files.copy`，两种启动方式行为一致，且可对落盘副本算 SHA-256 供验收比对；
4. 临时目录由 shutdown hook 尽力删除（Windows 下 mmdb 内存映射释放前可能删不掉，见 R-06，删除失败只记日志）。

#### 1.3.3 未偏离默认栈

Java 8 + Maven + Undertow + Aifei + 静态页/AJAX，全部为默认栈；未引入前端构建工具、未引入数据库/Redis/日志绑定。Demo 的 `packaging=jar`，不配置 `distributionManagement`，并显式 `<maven.deploy.skip>true</maven.deploy.skip>` 保证 reactor `deploy` 跳过。

### 1.4 关键 API 行为与强制对策

| 行为 | 源码事实 | Demo 对策 | 验收影响 |
|---|---|---|---|
| `CaptchaKit.enableClusterStore()` 单向 | `CaptchaKit.java:137-141`，无反向方法 | 提供 `POST /captcha/cluster/enable` 只做一次切换；`CaptchaModeHolder` 记录 `cluster=true`；两个 captcha 区块都显示「当前存储：集群（本进程全局）」，并提示「恢复单机需重启 Demo」 | QA **先验单机全部用例，再切集群**；不得设计「切回单机」按钮 |
| `IpSearcher` 快照 GeoLite2 开关 | `IpSession.build:84-95` | `IpGeoKit` 持有 `volatile IpSearcher` + `ReentrantReadWriteLock`：查询取读锁；切换取写锁，顺序为「改全局开关 → 开新会话 → 发布 → 关旧会话」，失败回滚全局开关 | 并发查询不串源；切换前后结果差异稳定 |
| `CaptchaKit.verify` 成功即消费 | `CaptchaKit.java:75-89` | 校验失败（含二次提交）统一返回 `code=90000` + 可读 msg；成功返回 `{passed:true}` | 二次提交必定失败且页面有提示 |
| 可选依赖不传递 | `aifei-tools/pom.xml` | Demo 显式声明 ip2region / maxmind-db / zxing / aifei-cache，另加 caffeine | 启动即具备全部能力，无 `NoClassDefFoundError` |

### 1.5 配置项（`app-config.txt`，唯一配置源）

```properties
# Enjoy 模板热加载（沿用 demo 习惯）
enjoyDevMode = true

# 可选：替换为完整 GeoLite2-City.mmdb 的绝对/相对路径；留空表示使用随包测试样本
demo.mmdb.path =

# aifei-cache：进程内 caffeine，零外部服务（仅 cache.type 必填）
cache.type = caffeine
cache.ttlMillis = 60000
cache.namespace = aifei-tools-demo
cache.caffeine.maxSize = 10000
```

HTTP 端口/地址**不写入**配置文件，由启动脚本 `-Dundertow.port=18200 -Dundertow.host=127.0.0.1` 传入（与 id-demo 一致）。`demo.mmdb.path` 支持绝对路径或相对路径；相对路径按进程工作目录解析（启动脚本已 `cd /d "%~dp0"`，即 demo 模块目录）。

---

## 2. 完整文件清单（新建 / 修改）

> 共 **41** 个文件（40 新建 + 1 修改），每个文件恰好归属一个任务；任务编号见 §5。
> 路径相对仓库根 `C:\Workspace\github\aifei-eco-modules`。

| # | 相对路径 | 类型 | 任务 | 说明 |
|---|---|---|---|---|
| 1 | `aifei-tools-demo/pom.xml` | 新建 | T01 | 独立 pom：import BOM、本地 `undertow.version`、`parameters=true`、`deploy.skip`、依赖与资源 |
| 2 | `pom.xml` | **修改** | T01 | 仅 `<modules>` 追加 `aifei-tools-demo`（不动 `dependencyManagement` 与属性） |
| 3 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/DemoApp.java` | 新建 | T01 | `main` → `Aifei.start(new DemoAppConfig(), args)` |
| 4 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/DemoAppConfig.java` | 新建 | T01 | Settings/Routes/Plugins/onStart/onStop；注册 `CachePlugin` |
| 5 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/In.java` | 新建 | T01 | HIO 输入（对齐 id-demo，含 getHeader） |
| 6 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/InParser.java` | 新建 | T01 | query + JSON body + form 解析 |
| 7 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/Out.java` | 新建 | T01 | 信封 `{code,msg,data}`，**无 `message` 别名** |
| 8 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/OutCode.java` | 新建 | T01 | 0/10001/10004/20000/90000/90001（见 §3.1） |
| 9 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/ContentType.java` | 新建 | T01 | `HTML` / `JSON` 两类 |
| 10 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/IoDispatcher.java` | 新建 | T01 | Undertow → Aifei Handler 适配 |
| 11 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/IoHandler.java` | 新建 | T01 | 路由调用、Envelope/Enjoy 输出、异常兜底 |
| 12 | `aifei-tools-demo/src/main/java/cn/aifei/eco/arch/TargetFactory.java` | 新建 | T01 | Service 单例缓存 + 依赖注入 |
| 13 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/console/ConsoleLog.java` | 新建 | T01 | 极简 Log 实现（System.out/err） |
| 14 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/console/ConsoleLogFactory.java` | 新建 | T01 | 零日志绑定 |
| 15 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/RootPageService.java` | 新建 | T01 | `@Path("/")` → `/demo/redirect.html` |
| 16 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/MetaDemoService.java` | 新建 | T01 | `/tools/demo/page` 视图 + `/tools/demo/meta` |
| 17 | `aifei-tools-demo/src/main/resources/app-config.txt` | 新建 | T01 | §1.5 配置 |
| 18 | `aifei-tools-demo/src/main/webapp/view/demo/redirect.html` | 新建 | T01 | 根路径跳转（meta refresh + 文本链接） |
| 19 | `aifei-tools-demo/start-demo.bat` | 新建 | T01 | 编译 + classpath + `-Dundertow.port=18200` |
| 20 | `aifei-tools-demo/stop-demo.bat` | 新建 | T01 | 按 18200 结束监听进程 |
| 21 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/support/DemoDataFiles.java` | 新建 | T02 | classpath→临时文件、SHA-256、指纹、`demo.mmdb.path` 覆盖 |
| 22 | `aifei-tools-demo/src/main/resources/ipdb/ip2region_v4.xdb` | 新建（二进制） | T02 | 11,123,858 B（§1.3.1） |
| 23 | `aifei-tools-demo/src/main/resources/ipdb/ip2region_v6.xdb` | 新建（二进制） | T02 | 37,283,761 B |
| 24 | `aifei-tools-demo/src/main/resources/ipdb/GeoLite2-City-Test.mmdb` | 新建（二进制） | T02 | MaxMind 官方测试样本，16,560 B（SHA 见 §1.3.1） |
| 25 | `aifei-tools-demo/src/main/resources/ipdb/CHECKSUMS.txt` | 新建 | T02 | 三文件「文件名 / 字节数 / SHA-256 / 来源 URL / 许可」 |
| 26 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/MaskDemoService.java` | 新建 | T03 | mask 端点 |
| 27 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/KdfDemoService.java` | 新建 | T04 | kdf 端点（HKDF/PBKDF2/HMAC） |
| 28 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/CryptoDemoService.java` | 新建 | T05 | sha1 / hmac / compare |
| 29 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/RandomDemoService.java` | 新建 | T05 | randomString / token |
| 30 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/XmlDemoService.java` | 新建 | T06 | parse / escape，XXE 可读错误 |
| 31 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/CodecDemoService.java` | 新建 | T06 | gzip 样例生成 + gunzip |
| 32 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/CaptchaDemoService.java` | 新建 | T07 | generate / verify / mode / cluster enable |
| 33 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/support/CaptchaModeHolder.java` | 新建 | T07 | 集群模式镜像 + 一次性切换 |
| 34 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/QrDemoService.java` | 新建 | T08 | encode / decode |
| 35 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/service/IpDemoService.java` | 新建 | T09 | state / search / geoip 开关；IP 字面量校验 |
| 36 | `aifei-tools-demo/src/main/java/cn/hg/aifei/tools/demo/support/IpGeoKit.java` | 新建 | T09 | 会话生命周期 + 读写锁 + 开关回滚 |
| 37 | `aifei-tools-demo/src/main/webapp/view/tools/index.html` | 新建 | T10 | 单页：固定菜单（10 入口 + 许可）、10 区块、许可页 |
| 38 | `aifei-tools-demo/src/main/webapp/assets/css/tools-demo.css` | 新建 | T10 | 布局、菜单、卡片、状态色、CSS 变量 |
| 39 | `aifei-tools-demo/src/main/webapp/assets/js/tools-demo.js` | 新建 | T10 | 请求封装、Vue 实例、滚动联动、10 区块逻辑 |
| 40 | `aifei-tools-demo/src/main/webapp/assets/lib/vue.global.prod.js` | 新建（复制） | T10 | Vue 3.5.44 全局构建（MIT），逐字复制 |
| 41 | `aifei-tools-demo/README.md` | 新建 | T11 | 构建/启动/端点/数据来源与许可/限制/验收顺序 |

> `docs/prd.md` 与 `docs/design.md` 是过程文档，不计入实现文件清单。

---

## 3. 数据与接口设计

### 3.1 统一信封与错误码

```json
{ "code": 0, "msg": "OK", "data": { } }
```

- HTTP 状态**恒 200**（含参数错误、业务失败、未捕获异常）；`code == 0` 为成功。
- 字段名固定 `code` / `msg` / `data`，**不输出 `message`**（PRD Q7）。
- `data` 在各端点恒为对象（即使为空也用 `{}`），前端只渲染 `data`。

| code | 常量 | 语义 | 典型场景 |
|---|---|---|---|
| `0` | `OK` | 成功 | 所有正常返回 |
| `10001` | `PARAM_INVALID` | 入参缺失 / 格式非法 / 内容不合规 | 空 IP、非法 gzip 字节、空 XML、XXE 被拒、负数长度 |
| `10004` | `NOT_FOUND` | 路由未命中 | 未知路径 |
| `20000` | `SERVER_ERROR` | 未捕获异常 | 兜底，msg 不含栈与绝对路径 |
| `90000` | `TOOL_FAIL` | 工具业务失败（非入参格式问题） | 验证码答案错误 / token 已消费 / 超失败上限 |
| `90001` | `UNAVAILABLE` | 能力不可用 | 集群存储切换失败、IP 数据未就绪、内核缺失 |

`IoHandler` 捕获 `ArgumentException` → `10001`（消息 `请求参数错误：...`）；其他未捕获异常 → `20000`（固定文案 `服务端错误`，细节只进服务端日志）。各 Service **自行捕获工具异常**并映射为 `10001/90000/90001`，保证 `msg` 为中文且无路径。

### 3.2 端点总表

所有端点前缀 `/tools/demo`；默认方法 GET，`POST` 仅用于大文本/状态变更。

| # | 方法 | 路径 | 作用 | 归属 |
|---|---|---|---|---|
| 1 | GET | `/` | 跳转页 `/demo/redirect.html` | T01 |
| 2 | GET | `/tools/demo/page` | 渲染 `view/tools/index.html` | T01 |
| 3 | GET | `/tools/demo/meta` | 版本/端口/示例工程标识 | T01 |
| 4 | GET | `/tools/demo/mask/apply` | 按规则脱敏 | T03 |
| 5 | GET | `/tools/demo/mask/rules` | 内置规则名列表 | T03 |
| 6 | GET | `/tools/demo/kdf/hkdf` | HKDF 派生 | T04 |
| 7 | GET | `/tools/demo/kdf/pbkdf2` | PBKDF2 派生 | T04 |
| 8 | GET | `/tools/demo/kdf/hmac` | HMAC 派生 | T04 |
| 9 | GET | `/tools/demo/crypto/digest` | SHA-1 + HMAC-SHA256 | T05 |
| 10 | GET | `/tools/demo/crypto/compare` | 常量时间比较 | T05 |
| 11 | GET | `/tools/demo/random/string` | 指定长度随机串 | T05 |
| 12 | GET | `/tools/demo/random/token` | 43 字符 Base64URL token | T05 |
| 13 | POST | `/tools/demo/xml/parse` | 安全解析（保序字段表） | T06 |
| 14 | GET | `/tools/demo/xml/escape` | 五实体转义 | T06 |
| 15 | GET | `/tools/demo/codec/gzip` | 生成演示 gzip（JDK） | T06 |
| 16 | POST | `/tools/demo/codec/gunzip` | gzip 解压 | T06 |
| 17 | GET | `/tools/demo/captcha/generate` | 生成验证码 | T07 |
| 18 | POST | `/tools/demo/captcha/verify` | 校验（一次性消费） | T07 |
| 19 | GET | `/tools/demo/captcha/mode` | 当前存储模式 | T07 |
| 20 | POST | `/tools/demo/captcha/cluster/enable` | 切换到集群存储（不可逆） | T07 |
| 21 | POST | `/tools/demo/qr/encode` | 文本 → PNG | T08 |
| 22 | POST | `/tools/demo/qr/decode` | PNG(BASE64) → 文本 | T08 |
| 23 | GET | `/tools/demo/ipdb/state` | 数据文件指纹 + 开关状态 | T09 |
| 24 | GET | `/tools/demo/ipdb/search` | 五段归属地 | T09 |
| 25 | POST | `/tools/demo/ipdb/geoip` | GeoLite2 开关（重开会话） | T09 |

> 十个入口区块与端点：`mask`(#4/#5)、`captcha 单机`(#17-#19)、`kdf`(#6-#8)、`crypto`(#9/#10)、`random`(#11/#12)、`xml`(#13/#14)、`codec`(#15/#16)、`qr`(#21/#22)、`ipdb`(#23-#25)、`captcha 集群`(#20 及 #17-#19)。九工具、十入口，`captcha` 两形态不是第十个工具。

### 3.3 端点参数与 `data` 字段

#### T01 · 站点

| 端点 | 请求参数 | `data` |
|---|---|---|
| `GET /tools/demo/meta` | 无 | `{ demoVersion:"1.0.0-SNAPSHOT", toolsVersion:"1.0.0-SNAPSHOT", cacheVersion:"1.2.0-SNAPSHOT", javaVersion:"1.8.x", port:18200, sampleOnly:true, published:false }` |

`MetaDemoService`：

```java
@Path("/tools/demo") public class MetaDemoService {
    @Path("page") public String page();      // 返回 "/tools/index.html"
    @Path("meta") public Out meta();
}
```

#### T03 · mask

| 端点 | 参数 | `data` |
|---|---|---|
| `GET /mask/apply` | `rule`（默认 `phone`，九种内置之一）、`value`（必填） | `{ rule, input, output }` |
| `GET /mask/rules` | 无 | `{ rules:["phone","idCard","bankCard","email","name","fixedPhone","password","address","ip"] }` |

- `value` 为空/空白 → `10001`（`maskIp` 对畸形文本不抛异常，但空值仍按缺参处理）。
- `rule` 不在列表 → `10001`（`参数非法：rule=...`）。
- 实现：`MaskKit.use(rule).apply(value)`；`phone` 等九个默认规则已在册。

#### T04 · kdf

| 端点 | 参数（默认） | `data` |
|---|---|---|
| `GET /kdf/hkdf` | `ikm=demo-ikm`、`salt=demo-salt`、`info=demo-info`、`keyLen=32`、`hash=SHA256` | `{ algorithm:"HKDF", hash, keyLen, ikm, salt, info, keyHex }` |
| `GET /kdf/pbkdf2` | `password=demo-password`、`salt=demo-salt`、`iterations=10000`、`keyLen=32`、`hash=SHA256` | `{ algorithm:"PBKDF2", hash, iterations, keyLen, keyHex }` |
| `GET /kdf/hmac` | `secret=demo-secret`、`keyLen=64`、`hash=SHA512` | `{ algorithm:"HMAC", hash, keyLen, keyHex }` |

- 文本一律 UTF-8；`salt` / `info` 为空串时传 `new byte[0]`（不传 null，保证可复现）；`hash` 仅接受 `SHA256`/`SHA512`；`keyLen` 1..1024；`iterations` 1..1000000。
- `KdfException` → `10001`，msg 形如 `密钥派生失败：<原因>`（不透传英文栈）。
- 三个端点同输入同输出；不同算法结果互不相同（QA 断言）。

#### T05 · crypto / random

| 端点 | 参数（默认） | `data` |
|---|---|---|
| `GET /crypto/digest` | `text=aifei-tools demo`、`key=demo-secret` | `{ text, key, sha1Hex, sha1Base64, hmacSha256 }` |
| `GET /crypto/compare` | `expected`、`actual`（必填） | `{ expected, actual, equal }` |
| `GET /random/string` | `length=16`（1..256） | `{ length, value }` |
| `GET /random/token` | 无 | `{ token, length:43 }` |

- `sha1Hex` 必须 40 位小写十六进制；`hmacSha256` 标准 Base64；`equal` 由 `CryptoUtil.constantTimeEquals` 计算（任一方 null → false）。
- 负长度 → `10001`。

#### T06 · xml / codec

| 端点 | 参数 | `data` |
|---|---|---|
| `POST /xml/parse` | JSON `{ "xml": "<order ...>...</order>" }` | `{ count, fields:[{name,value}] }` |
| `GET /xml/escape` | `text`（必填） | `{ input, escaped }` |
| `GET /codec/gzip` | `text`（必填，≤ 8 KB） | `{ input, inputBytes, gzipBytes, gzipBase64 }` |
| `POST /codec/gunzip` | JSON `{ "gzipBase64": "..." }` | `{ text, bytes }` |

- `fields` 用**数组**而非对象：`XmlUtil.parse` 返回保序 `Map`，数组显式保留顺序；同名子元素取首个（库语义），数组长度即 `count`。库不返回根元素名，故契约**不含** `root` 字段。
- XXE / DOCTYPE / 非法 XML → `10001`，msg 固定模板：`XML 解析失败（本工具已禁用 DOCTYPE 与外部实体）：<一行原因>`；不展开实体、不返回 500。
- `codec/gzip` 用 JDK `GZIPOutputStream` 生成演示字节（不属于工具能力），`gunzip` 必须调用 `CodecUtil.gunzip`；非法 BASE64 或非法 gzip → `10001`（`解压失败：输入不是合法的 gzip 字节`）。
- `gzipBase64` 解码后长度上限 1 MB（防误用）。

#### T07 · captcha

| 端点 | 参数 | `data` |
|---|---|---|
| `GET /captcha/generate` | `type=CHAR`（`CHAR`/`ARITHMETIC`） | `{ token, type, imageBase64, expireAt, ttlSeconds, storeMode }` |
| `POST /captcha/verify` | JSON 或 query：`token`、`input` | 成功 `{ passed:true, storeMode }`；失败 `code=90000` |
| `GET /captcha/mode` | 无 | `{ storeMode, cluster, cacheVersion, cacheType:"caffeine", irreversible:true, note }` |
| `POST /captcha/cluster/enable` | 无 | 成功 `{ storeMode:"cluster", cluster:true, cacheVersion, note }`；失败 `90001` |

- `storeMode` = `local` | `cluster`，取自 `CaptchaModeHolder`（模块无查询 API，**不得**伪造模块状态）。
- `expireAt` 为毫秒时间戳，`ttlSeconds` = `(expireAt-now)/1000` 向上取整（用于展示有效期）。
- 校验失败不区分「答案错 / 已消费 / 过期 / 超限」，统一文案：`验证码校验失败：答案错误或该 token 已失效（校验成功即消费，一次性使用）`。
- `enable` 幂等：已切换则直接返回成功；`CaptchaException` → `90001`（`集群存储不可用：<原因>，单机形态仍可用`），`CaptchaModeHolder.cluster` 保持 false。
- **不可逆**：UI 与 `note` 固定写「切换后本进程所有验证码均走集群存储，恢复单机需重启 Demo」；两个 captcha 区块都读同一 `mode`。
- 切换后**必须重新生成**：切换前发出的 token 存在旧存储，切换后校验必然失败（不做迁移）；UI 在切换成功后自动清空两个区块的 token 与图片，提示「请重新生成验证码」。

`CaptchaModeHolder`：

```java
final class CaptchaModeHolder {
    static boolean isCluster();
    static synchronized boolean enableCluster();   // 幂等；失败抛 CaptchaException 且不改状态
    static String storeMode();                     // "local" | "cluster"
    static String cacheVersion();                  // "1.2.0-SNAPSHOT"
}
```

#### T08 · qr

| 端点 | 参数 | `data` |
|---|---|---|
| `POST /qr/encode` | JSON：`text`（必填）、`size=300`、`margin=4`、`ecc=M`（L/M/Q/H） | `{ text, size, margin, ecc, pngBytes, pngBase64 }` |
| `POST /qr/decode` | JSON：`pngBase64`（必填） | `{ text, bytes }` |

- `size` 100..1000、`margin` 0..16、`ecc` 四档；超出 → `10001`。
- 前端把 `pngBase64` 拼 `data:image/png;base64,` 显示；解码时把同一 `pngBase64` 回传（即「用后端返回的 PNG 字节解码」）。
- 解码失败 → `10001`（`二维码解码失败：图片中未识别到有效二维码`），页面保留上次成功结果。

#### T09 · ipdb

| 端点 | 参数 | `data` |
|---|---|---|
| `GET /ipdb/state` | 无 | `{ ready, error, checksumWarning, origin, geoIpEnabled, mode:"VECTOR_INDEX", v4:{name,bytes,sha256}, v6:{...}, mmdb:{name,bytes,sha256,bundled,testSample,sourceUrl}, note }` |
| `GET /ipdb/search` | `ip`（必填，IPv4/IPv6 字面量） | `{ ip, country, province, city, isp, isoCode, matched, geoIpEnabled, costMillis }` |
| `POST /ipdb/geoip` | JSON `{ "enabled": true|false }` | `{ geoIpEnabled, mmdb:{name,bundled,testSample}, note }` |

- `origin` 恒为 `classpath:ipdb/<name>`（覆盖时为 `config:demo.mmdb.path`）；**不返回**临时目录绝对路径。
- `GET /ipdb/state` 自身触发 `IpGeoKit.warmUp()`（幂等），因此页面挂载即完成数据落盘与会话预热；状态端点**恒 `code=0`**，用 `data.ready` / `data.error` / `data.checksumWarning` 表达降级，便于前端展示而不阻塞其他区块；`ready=false` 时 `/ipdb/search` 返回 `90001`。
- `matched = !(country+province+city+isp+isoCode 全为空)`；未收录返回五段空串 + `matched:false`（非 null、不报错）。
- IP 校验（零外网必需，见 E-14）：先做**字面量**判定（IPv4 四段 0..255；IPv6 含 `:` 且仅 `[0-9a-fA-F:.]`），不通过直接 `10001`：`IP 文本非法："<原样>"（仅支持 IPv4/IPv6 字面量）`；通过后再交 `IpSearcher.search`。
- `IpException` → `10001`（同上文案，含入参）；数据未就绪 → `90001`（`IP 数据文件尚未就绪，请查看服务端启动日志`）。
- 开关失败 → `90001`，`geoIpEnabled` 状态不变（回滚）。
- `note` 为固定中文说明：「数据文件随 Demo 打包，无需自备；mmdb 为 MaxMind 官方测试样本，非完整 GeoLite2-City」。
- 区块默认样本：境外 `81.2.69.142`、境内 CN 分支 `175.16.199.1`、IPv6 `2001:250::1`、未收录 `10.1.1.1`、非法 `999.1.1.1`。响应不提供「来源」字段（库无此 API），页面以开关状态 + 字段特征（境外英文且 `isp` 空 / 境内中文）说明双源；`175.16.199.1` 与 `2001:250::1` 在开关开启时走「GeoLite2 命中 CN → 二次查 xdb」分支，属**默认验收**而非可选验证。

`IpGeoKit` 线程安全契约：

```java
final class IpGeoKit {
    static void warmUp();                       // 幂等；失败置 error 状态，不抛给调用方
    static IpRegion search(String ip) throws IpException;   // 读锁
    static void setGeoIp(boolean enabled) throws IpException; // 写锁；失败回滚全局开关
    static boolean isGeoIpEnabled();
    static Map<String,Object> state();
    static void close();                        // 幂等：释放会话 + 尽力删临时目录
    // 首次 warmUp 时注册 Runtime shutdown hook 调用 close()，避免 T01 的 onStop 反向依赖 T09
}
```

> 生命周期解耦：`DemoAppConfig.onStop()`（T01）只打印日志；`IpGeoKit` 在首次初始化时自行注册 JVM shutdown hook 完成 `close()`，保证 T01 不依赖 T09 即可编译。

切换算法（写锁内）：记录旧开关 → `IpKit.disableGeoIp()` → 需要时 `IpKit.enableGeoIp(mmdbPath)` → `IpSearcher.open(v4, v6, VECTOR_INDEX)` → 发布新引用 → `old.close()`；任何一步抛异常则恢复旧全局开关并保留旧会话（旧会话按旧快照继续工作，状态仍自洽）。

### 3.4 Service 方法签名（Aifei 按名绑定，需 `-parameters`）

```java
@Path("/tools/demo/mask")     class MaskDemoService    { @Path("apply") Out apply(String rule, String value);
                                                         @Path("rules") Out rules(); }
@Path("/tools/demo/kdf")      class KdfDemoService     { @Path("hkdf")   Out hkdf(String ikm, String salt, String info, Integer keyLen, String hash);
                                                         @Path("pbkdf2") Out pbkdf2(String password, String salt, Integer iterations, Integer keyLen, String hash);
                                                         @Path("hmac")   Out hmac(String secret, Integer keyLen, String hash); }
@Path("/tools/demo/crypto")   class CryptoDemoService  { @Path("digest")  Out digest(String text, String key);
                                                         @Path("compare") Out compare(String expected, String actual); }
@Path("/tools/demo/random")   class RandomDemoService  { @Path("string") Out randomString(Integer length);
                                                         @Path("token")  Out token(); }
@Path("/tools/demo/xml")      class XmlDemoService     { @Path("parse")  Out parse(String xml);
                                                         @Path("escape") Out escape(String text); }
@Path("/tools/demo/codec")    class CodecDemoService   { @Path("gzip")   Out gzip(String text);
                                                         @Path("gunzip") Out gunzip(String gzipBase64); }
@Path("/tools/demo/captcha")  class CaptchaDemoService { @Path("generate") Out generate(String type);
                                                         @Path("verify")   Out verify(String token, String input);
                                                         @Path("mode")     Out mode();
                                                         @Path("cluster/enable") Out enableCluster(); }
@Path("/tools/demo/qr")       class QrDemoService      { @Path("encode") Out encode(String text, Integer size, Integer margin, String ecc);
                                                         @Path("decode") Out decode(String pngBase64); }
@Path("/tools/demo/ipdb")     class IpDemoService      { @Path("state")  Out state();
                                                         @Path("search") Out search(String ip);
                                                         @Path("geoip")  Out setGeoipEnabled(Boolean enabled); }
@Path("/tools/demo")          class MetaDemoService    { @Path("page") String page();
                                                         @Path("meta") Out meta(); }
```

约定：方法参数名即请求字段名；`Boolean enabled` 为 null 时按缺参返回 `10001`（避免“未传=关闭”的歧义）；所有方法只返回 `Out`，`page()` 例外返回模板名。

### 3.5 内部组件职责

| 组件 | 职责 | 禁止 |
|---|---|---|
| `DemoDataFiles` | 从 classpath 复制三份数据到临时目录、算 SHA-256、读 `demo.mmdb.path` 覆盖、暴露文件名/体积/指纹；`init()` 幂等且线程安全 | 不打开 `IpSearcher`、不读网络、不返回绝对路径 |
| `IpGeoKit` | 唯一的 `IpSearcher` 持有者；GeoIp 开关；启动预热；关闭清理 | 不允许 Service 直接 `IpSearcher.open` |
| `CaptchaModeHolder` | 集群模式镜像；一次性切换 | 不缓存 token、不改 TTL/容量 |
| `Out` / `OutCode` | 信封与错误码唯一定义点 | Service 不写裸 `Map` 作为响应 |
| `IoHandler` | 路由、Enjoy/JSON 输出、异常兜底 | 不写业务分支 |

### 3.6 类关系（仅 Demo 侧）

```mermaid
classDiagram
    class Out
    class DemoDataFiles
    class IpGeoKit
    class CaptchaModeHolder
    class IpDemoService
    class CaptchaDemoService
    class MaskDemoService
    class IpSearcher
    class CaptchaKit

    MaskDemoService ..> Out
    IpDemoService ..> Out
    CaptchaDemoService ..> Out
    IpDemoService ..> IpGeoKit
    IpGeoKit ..> DemoDataFiles
    IpGeoKit ..> IpSearcher
    CaptchaDemoService ..> CaptchaModeHolder
    CaptchaModeHolder ..> CaptchaKit
```

约束：`IpSearcher` / `CaptchaKit` 只允许被 `support` 层直接持有；Service 层只调 `support` 与工具静态门面。

---

## 4. 调用流程

### 4.1 页面请求 → Service → aifei-tools → 返回

```mermaid
sequenceDiagram
    autonumber
    participant B as 浏览器（本地 Vue）
    participant U as Undertow/IoDispatcher
    participant H as IoHandler
    participant S as XxxDemoService
    participant K as aifei-tools
    B->>U: GET /tools/demo/mask/apply?rule=phone&value=13800138000
    U->>H: handle(path, new In(exchange))
    H->>H: Router.getAction + TargetFactory（单例 + Aop 注入）
    H->>S: 反射调用（参数按名绑定，需 -parameters）
    S->>S: 参数校验（null / 空白 / 范围 / 字面量）
    alt 校验失败
        S-->>H: Out.fail(10001, 可读中文)
    else 正常
        S->>K: MaskKit.maskPhone(value)
        K-->>S: "138****8000"
        S-->>H: Out.ok().data({rule,input,output})
    end
    H->>H: 设置 Content-Type；无 view 则序列化 JSON
    H-->>B: HTTP 200 {code,msg,data}
    B->>B: 仅渲染 data；code!=0 时在区块内展示 msg
```

异常分支：Service 未捕获的异常 → `IoHandler` 记录日志并返回 `{code:20000,msg:"服务端错误",data:{}}`，HTTP 仍 200；页面显示「服务未启动或连接失败」只在 `fetch` 失败（网络层）时出现。

### 4.2 启动 / 首次访问时的数据文件解析与临时文件

```mermaid
flowchart TD
    A["java -Dundertow.port=18200 -Dundertow.host=127.0.0.1 ... DemoApp"] --> B["Aifei.start(DemoAppConfig)"]
    B --> C["config(Settings): PropKit.use(app-config.txt)<br/>setLogFactory / UndertowServer / IoDispatcher / IoHandler(view)"]
    C --> D["config(Plugins): plugins.add(new CachePlugin(p))"]
    D --> E["onStart: 打印端口与示例工程标识"]
    F["首次 GET /ipdb/state 或 /ipdb/search"] --> G{"DemoDataFiles 已初始化？"}
    G -- 否 --> H["createTempDirectory(aifei-tools-demo-ipdb-)"]
    H --> I["ClassLoader.getResourceAsStream<br/>copy ip2region_v4.xdb / v6.xdb / mmdb"]
    I --> J["逐文件算 SHA-256，与 CHECKSUMS.txt 比对<br/>不符只记 checksumWarning（仍尝试打开）"]
    J --> K["IpKit.disableGeoIp()（确保单源）"]
    K --> L["IpSearcher.open(v4, v6, VECTOR_INDEX)"]
    L --> M["发布 volatile searcher + 状态（ready=true）"]
    G -- 是 --> M
    M --> N["查询 → IpRegion 五段 → Out.data"]
    E --> O["页面挂载时并发调用 meta / captcha.mode / ipdb.state<br/>（预热 ipdb，不阻塞首屏）"]
```

若 `demo.mmdb.path` 非空且可读：跳过 mmdb 复制，`origin=config:...`、`bundled=false`；xdb 仍从 classpath 复制。

### 4.3 GeoLite2 开关切换（读写锁）

```mermaid
sequenceDiagram
    autonumber
    participant C as 浏览器
    participant S as IpDemoService
    participant M as IpGeoKit
    participant K as IpKit/IpSearcher
    C->>S: POST /ipdb/geoip {enabled:true}
    S->>M: setGeoIp(true)
    M->>M: writeLock.lock()（等待在途查询结束）
    M->>K: IpKit.disableGeoIp()  ← 先归零
    M->>K: IpKit.enableGeoIp(mmdbPath)
    M->>K: IpSearcher.open(v4, v6, VECTOR_INDEX)  ← 快照新开关
    K-->>M: newSearcher
    M->>M: 发布 volatile 引用
    M->>K: oldSearcher.close()
    M->>M: writeLock.unlock()
    M-->>S: 成功
    S-->>C: {geoIpEnabled:true, mmdb:{testSample:true}, note}
    Note over S,M: 任一失败 → 恢复旧全局开关、保留旧会话，返回 90001
```

---

## 5. 任务列表

依赖按「可编译」的最小集合给出；`→` 表示建议顺序，不是硬阻塞。

| 任务 | 标题 | 依赖 | 交付文件 | 完成判据 |
|---|---|---|---|---|
| **T01** | 项目基础设施（构建/配置/入口/公共架构件/站点入口） | 无 | #1–#20（20 个） | `mvn -q -DskipTests package` 通过；`/tools/demo/meta` 与 `/tools/demo/page` 可访问；`/assets/**` 可加载；JDK 8（major 52）；根 reactor 含本模块；`/` 跳转正常 |
| **T02** | 数据文件随包与 classpath 解析 | T01 | #21–#25（5 个） | `jar tf` 含三份 `ipdb/*`；启动日志打印三份 SHA；`DemoDataFiles` 单测式探测（临时 main/日志）显示 v4/v6 可读；mmdb 入库文件必须为 **16,560 B** 且 SHA-256 = `8b6b49…2506f`（§1.3.1 取数命令）；mmdb 可由 `MaxMind Reader` 打开且三样本命中（`81.2.69.142`=GB/London、`175.16.199.1`=CN/吉林/长春、`2001:250::1`=CN）；**同时用 xdb 单源确认 `175.16.199.1` 有中文记录**；探测输出留档 |
| **T03** | mask 演示端点 | T01 | #26（1 个） | 默认输入返回 `138****8000` / `192.*.*.*`；未知规则返回 10001 |
| **T04** | kdf 演示端点 | T01 | #27（1 个） | 三算法返回互不相同的十六进制；同参重放结果一致；非法 `hash/keyLen` 返回 10001 |
| **T05** | crypto + random 演示端点 | T01 | #28–#29（2 个） | SHA-1 40 位小写；HMAC 标准 Base64；`equal` 布尔正确；16 位随机串字符集正确；token 43 字符且两次不同 |
| **T06** | xml + codec 演示端点 | T01 | #30–#31（2 个） | 合法 XML 保序字段表；五实体转义；XXE 返回 10001 可读文案；gzip 往返一致；非法字节返回 10001 |
| **T07** | captcha 单机 + 集群演示端点 | T01 | #32–#33（2 个） | 生成返回可辨认 PNG + token + 有效期；正确通过、二次失败、错误失败；`cluster/enable` 成功后 `mode=cluster`；重复 enable 幂等；失败返回 90001 且单机仍可用 |
| **T08** | qr 演示端点 | T01 | #34（1 个） | 英文/中文编码往返逐字一致；编码参数回显；非法图片返回 10001 |
| **T09** | ipdb 演示端点与会话管理 | T01、T02 | #35–#36（2 个） | v4/v6 查询返回五段；`10.1.1.1` 五段空串 `matched=false`；非法 IP 返回 10001 含入参；GeoLite2 开/关结果差异稳定，`175.16.199.1` 与 `2001:250::1` 走 CN→xdb 分支；并发查询无串扰 |
| **T10** | 前端单页（菜单/区块/许可/请求封装） | T01（端点契约以本文为准） | #37–#40（4 个） | 固定菜单两分组 + 底部许可；10 区块真实调用；锚点/滚动高亮唯一；错误就地展示；零外链资源；许可页含逐字署名 |
| **T11** | README（构建/启动/端点/数据与许可/限制） | T01–T10 | #41（1 个） | 含前置 install、启停、端点表、三文件来源+字节数+SHA+许可、48.42 MB（约 46 MiB）说明、集群不可逆、验收顺序、零外网说明 |
| **T12** | （由 QA 执行）验收与回归 | T01–T11 | 无代码文件 | §8.2 全部用例通过，产出测试报告 |

实现顺序：`T01 → T02 →（T03…T09 并行）→ T10 → T11 → T12`。T02 的 mmdb 获取是本计划唯一需要一次外网的动作（主/备镜像均已实测可用；**下载用 CDN 镜像，不直连 `raw.githubusercontent.com`**），必须在 T02 内完成并按 §1.3.1 校验字节数与 SHA；仅当两个镜像都不可用时才阻塞 P0-07。

---

## 6. 依赖清单

> 版本来自根 BOM（`pom.xml` 属性 + `dependencyManagement`），Demo pom 不写 `<version>`；**唯一例外** `undertow-core` 用 Demo 本地属性 `undertow.version=2.2.39.Final`（BOM 未管理，与 `aifei-id-demo` 先例一致，不改根 BOM）。

| groupId | artifactId | version | scope | 说明 |
|---|---|---|---|---|
| `cn.aifei` | `aifei` | `1.1.2`（BOM） | compile | 内核；`aifei-cache` 也会传递，仍显式声明 |
| `cn.aifei` | `aifei-enjoy` | `1.1.2` | compile | 模板渲染 |
| `cn.aifei` | `aifei-json` | `1.1.2` | compile | `Json.of(out)` |
| `cn.aifei` | `aifei-undertow` | `1.1.2` | compile | Server |
| `io.undertow` | `undertow-core` | `2.2.39.Final`（Demo 本地属性） | compile | BOM 未管理；沿用 id-demo，不改 BOM |
| `io.github.gollyhu` | `aifei-tools` | `1.0.0-SNAPSHOT`（BOM） | compile | 被演示库 |
| `io.github.gollyhu` | `aifei-cache` | `1.2.0-SNAPSHOT`（BOM） | compile | 集群存储；必须显式 |
| `com.github.ben-manes.caffeine` | `caffeine` | `2.9.3`（BOM） | compile | 必须显式（cache 的 optional 不传递） |
| `org.lionsoul` | `ip2region` | `3.3.7`（BOM） | compile | 必须显式 |
| `com.maxmind.db` | `maxmind-db` | `2.1.0`（BOM） | compile | 必须显式 |
| `com.google.zxing` | `core` | `3.5.3`（BOM） | compile | 必须显式；不引 `javase` |

日志：**零绑定**，Demo 自带 `ConsoleLogFactory`。测试框架：本期不加单元测试依赖（QA 走接口验收，见 §8）。

> 版本陷阱：`aifei-tools/README.md` 场景一的 XML 示例写的是 `aifei-cache:1.1.0`（旧示例），**以根 BOM 的 `1.2.0-SNAPSHOT` 为准**，不得照抄。

`mvn dependency:tree` 期望：上述 11 个 compile 依赖；`aifei-tools` 下 **没有** ip2region/zxing/maxmind/aifei-cache 子节点（optional 阻断）；`maxmind-db` 无子节点；`aifei-cache` 下只有 `aifei`；无 slf4j/log4j/jedis/fury。

---

## 7. 跨文件约定

### 7.1 命名与包

- 包根：`cn.hg.aifei.tools.demo`；子包仅 `arch` / `console` / `service` / `support`。
- Service 类名 `XxxDemoService`，类级 `@Path("/tools/demo/<tool>")`，方法级 `@Path("<action>")`（如 `/tools/demo/mask` + `apply`）；站点入口 `MetaDemoService` 用类级 `/tools/demo` + `page`/`meta`。
- 单个 Service 只依赖本工具库 + `Out`/`OutCode` + `support`，不跨工具调用。
- 所有 public 类/方法写中文 Javadoc（对齐仓库既有风格）。

### 7.2 错误码与文案

- 只用 §3.1 六个码，不新增数字。
- 文案模板固定：
  - 缺参：`参数缺失或为空：<name>`
  - 非法：`参数非法：<name>=<value>`
  - 能力不可用：`<能力>不可用：<原因>`（如 `集群存储不可用：...`）
  - 数据未就绪：`IP 数据文件尚未就绪，请查看服务端启动日志`
- 任何 `msg` **不得**含绝对路径、栈、类名、英文异常原文（可含一行中文概述）。

### 7.3 前端约定

- 根元素 `id="tools-demo-app"`，`v-cloak`；无 `v-html` 渲染服务端数据（防 XSS），许可页文案为静态 HTML。
- 菜单锚点（`<section id>`）：
  `mask` → `sec-mask`；`captcha`（单机）→ `sec-captcha-local`；`kdf` → `sec-kdf`；`crypto` → `sec-crypto`；`random` → `sec-random`；`xml` → `sec-xml`；`codec` → `sec-codec`；`qr` → `sec-qr`；`ipdb` → `sec-ipdb`；`captcha`（集群）→ `sec-captcha-cluster`；许可 → `sec-license`。
  hash 深链映射：`#mask` → `sec-mask`（P1-07 预留）。
- 菜单 DOM：`nav.tools-nav`（`position:fixed`）→ `.nav-brand` / `.nav-group`（`.nav-group-title` + `ul`）/ `.nav-footer`（许可，`position:sticky; bottom:0`）。分组列表 `overflow-y:auto`，许可不随列表滚出。
- CSS 变量（唯一定义点 `:root`）：`--bg`、`--panel`、`--panel-2`、`--text`、`--muted`、`--border`、`--accent`、`--ok`、`--err`、`--warn`、`--nav-w`（260px）、`--radius`、`--mono`。
- 状态类：`.is-active`（当前菜单项，同一时刻仅一个）、`.is-busy`（按钮禁用）、`.state-ok` / `.state-err` / `.state-warn`、`.card`、`.field`、`.result`、`.table-wrap`。
- 请求封装（`tools-demo.js` 唯一入口）：

  ```js
  var API = '/tools/demo';
  function request(path, options) { /* fetch → 校验 code → 非 0 抛 {code,msg} */ }
  ```

  网络失败 → `服务未启动或连接失败（请确认 18200 端口已启动）`；业务失败 → 原样展示 `msg`，保留上次成功结果；按钮 loading 时禁用。
- POST 一律 `Content-Type: application/json`、body 为 JSON 对象（`InParser` 仅在此头命中时解析 JSON）；GET 用 query 参数。所有请求 `credentials: 'same-origin'`。
- 图片：`<img :src="'data:image/png;base64,' + block.imageBase64">`。
- 首屏 `mounted` 并发请求 `/meta`、`/captcha/mode`、`/ipdb/state`；任一失败只影响对应徽标，不阻塞页面。

### 7.4 测试与验收约定

- 用例编号 `TC-<P0 编号>-<序号>`；测试数据只用 §3.3 的默认值。
- 验收顺序固定：**先 `captcha` 单机全部用例 → 再切集群**；同一进程内不复用「切回单机」假设。
- 每次验收前 `stop-demo.bat` → `start-demo.bat`，保证进程状态干净（尤其 GeoIp 开关与 captcha 模式）。
- 端口占用、数据未就绪、集群不可用三类异常必须出现在测试报告的“异常路径”小节。

### 7.5 版本与发布纪律

- Demo `<version>1.0.0-SNAPSHOT</version>`，不升位；`<maven.deploy.skip>true</maven.deploy.skip>`；无 `distributionManagement`、无 gpg、无 central-publishing。
- 依赖 SNAPSHOT 版本与被引模块 pom 完全一致（`aifei-tools 1.0.0-SNAPSHOT`、`aifei-cache 1.2.0-SNAPSHOT`）。

### 7.6 许可页文案基线（唯一来源：`aifei-tools/THIRD_PARTY_NOTICES.md`）

许可页（`sec-license`）必须含四部分，且以下字符串**逐字**出现：

1. **xdb**：`来源：ip2region 官方（https://github.com/lionsoul2014/ip2region）`；`代码许可：Apache-2.0 OR MIT`；`数据版权归数据提供方所有`；`上游不保证更新频率与准确性`；`本 Demo 仅作演示，不构成对数据的任何权利主张`。
2. **mmdb**：`数据：MaxMind GeoLite2-City`；`许可：CC BY-SA 4.0，并遵循 GeoLite2 EULA`；`随包文件为 MaxMind 官方测试样本（GeoLite2-City-Test.mmdb），非完整 GeoLite2-City，仅供演示`；逐字署名句：

   ```text
   This product includes GeoLite2 Data created by MaxMind, available from https://www.maxmind.com.
   ```

3. **代码内核许可**：`ip2region：Apache-2.0 OR MIT`；`maxmind-db：Apache-2.0`；`ZXing core：Apache-2.0`。
4. **无商业组件声明**：`本 Demo 不含 GeoIP2 商业组件、商业数据、账号或下载密钥`。

另：页面标题区与页脚固定显示 `示例工程，不发布` 与版本 `1.0.0-SNAPSHOT`；`ipdb` 区块固定显示 `数据文件随 Demo 打包，无需自备` 与 `mmdb 为样本/测试数据`。所有许可链接只作纯文本展示（不使用 `<a href>`，保证离线可读且不产生外链）。

### 7.7 默认输入（前端预填 + QA 用例统一使用）

| 工具 | 默认输入 |
|---|---|
| mask | `rule=phone`、`value=13800138000`；IP 演示 `value=192.168.2.1` |
| captcha | `type=CHAR`（集群区块同） |
| kdf | HKDF：`ikm=demo-ikm`、`salt=demo-salt`、`info=demo-info`、`keyLen=32`、`hash=SHA256`；PBKDF2：`password=demo-password`、`salt=demo-salt`、`iterations=10000`、`keyLen=32`、`hash=SHA256`；HMAC：`secret=demo-secret`、`keyLen=64`、`hash=SHA512` |
| crypto | `text=aifei-tools demo`、`key=demo-secret`；比较演示用同一 HMAC 结果（一等一不等） |
| random | `length=16` |
| xml | `<order id="12345"><item>book</item><qty>2</qty></order>`；转义 `a&b<c>"d"'`；XXE `<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><foo>&xxe;</foo>` |
| codec | `text=aifei-tools gzip demo 中文` |
| qr | `text=https://example.com/order/12345`；中文用例 `订单 12345 已发货` |
| ipdb | 双源样本（开关开）：境外 `81.2.69.142`、**境内 CN 分支** `175.16.199.1`、IPv6 `2001:250::1`；单源样本（开关关）：`223.5.5.5`、`2400:3200::1`；边界：`10.1.1.1`、非法 `999.1.1.1` |

---

## 8. 测试策略

### 8.1 P0 → 验收用例 → 实现归属

| P0 | 用例（至少一条） | 验证手段 | 归属 |
|---|---|---|---|
| P0-01 菜单 | TC-01-01 两分组 7+3 项清点；TC-01-02 点击 ipdb 高亮唯一；TC-01-03 手动滚动联动；TC-01-04 许可条目固定可见；TC-01-05 窄视口菜单内滚 | 浏览器目视 + DevTools 元素检查（`.is-active` 计数） | T10 |
| P0-02 零依赖七工具 | TC-02-01 mask 两默认值；TC-02-02 captcha 生成/正确/二次/错误；TC-02-03 kdf 三算法互异且可复现；TC-02-04 crypto 40 位十六进制 / Base64 / 布尔；TC-02-05 random 16 位与 43 字符；TC-02-06 xml 保序 + 五实体 + XXE 可读错误；TC-02-07 codec 往返 + 非法字节；TC-02-08 Network 面板逐个动作均有请求 | 页面 + Network 面板 + 可选用 `curl` 复核 | T03–T07 |
| P0-03 qr | TC-03-01 英文编码出图 + 尺寸/边距/纠错展示；TC-03-02 解码逐字一致；TC-03-03 中文往返；TC-03-04 非法图片可读错误且保留上次结果 | 页面 + 复制返回文本比对 | T08 |
| P0-04 ipdb | TC-04-01 `223.5.5.5` 五段且中文；TC-04-02 `2400:3200::1`；TC-04-03 开 GeoLite2 查 `81.2.69.142`（英文、`isp` 空）、关闭回单源；TC-04-04 开 GeoLite2 查 `175.16.199.1`（CN 分支，返回中文五段）；TC-04-05 开 GeoLite2 查 `2001:250::1`（IPv6 双源）；TC-04-06 `10.1.1.1` 全空且「未收录」；TC-04-07 非法 IP 可读错误含入参；TC-04-08 区块标注「数据随包」 | 页面 + `curl /ipdb/search` | T09 |
| P0-05 captcha 集群 | TC-05-01 切换成功且 `storeMode=cluster`；TC-05-02 通过 + 二次失败；TC-05-03 页面标注 aifei-cache 版本与 caffeine 前提；TC-05-04 重启后回到 local | 页面 + `/captcha/mode` | T07 |
| P0-06 xdb 随包 | TC-06-01 干净环境 v4/v6 均命中；TC-06-02 `jar tf` 含两份 xdb；TC-06-03 许可页四要点 | jar 清点 + `/ipdb/state` SHA + 许可页 | T02/T09/T10 |
| P0-07 mmdb 随包 | TC-07-01 开开关查 `81.2.69.142` 有 GeoLite2 结果（GB/England/London）；TC-07-02 开开关查 `175.16.199.1` 返回中文五段且不抛异常（**默认验证 CN→xdb 二次查询分支**）；TC-07-03 开开关查 `2001:250::1` 成功返回；TC-07-04 `demo.mmdb.path` 存在且 README 说明；TC-07-05 页面/许可显著标注「样本/测试数据」；TC-07-06 署名句逐字 | 页面 + `curl` + `grep` 比对署名句（含句点） | T02/T09/T10/T11 |
| P0-08 许可页 | TC-08-01 四部分齐全；TC-08-02 署名句逐字（`findstr` 比对）；TC-08-03 xdb 版权/不保证更新/不主张权利；TC-08-04 离线可读、链接为文本 | 页面 + 源码 grep | T10 |
| P0-09 信封与错误 | TC-09-01 任一动作抓包 HTTP 200 + `{code,msg,data}`；TC-09-02 三类业务失败 code!=0 且中文；TC-09-03 停服后页面提示连接失败、其余区块可浏览 | DevTools + `curl -i` | T01/T03–T09/T10 |
| P0-10 端口/离线 | TC-10-01 `netstat` 仅 127.0.0.1:18200；TC-10-02 资源全本地（无 `src/href` 外链）；TC-10-03 断网全流程；TC-10-04 无 Redis/DB/账号/密钥 | `netstat` + 源码 grep + 断网实操 | T01/T10 |
| P0-11 标识/版本/密钥 | TC-11-01 页面与 README 标注示例工程不发布、版本 `1.0.0-SNAPSHOT`；TC-11-02 全仓 grep 无真实密钥（只允许 `demo-secret` 等）；TC-11-03 根 modules 含 demo 且 pom 有 `maven.deploy.skip` | grep + pom 检查 | T01/T10/T11 |

### 8.2 可执行验证命令（QA 直接照跑）

```bat
:: 0) 前置：本地仓库装入被依赖 SNAPSHOT
cd aifei-tools && mvn -q -DskipTests install && cd ..
cd aifei-cache && mvn -q -DskipTests install && cd ..

:: 1) 构建 + 字节码版本
cd aifei-tools-demo
mvn -q -DskipTests clean package
javap -verbose target/classes/cn/hg/aifei/tools/demo/service/IpDemoService.class | findstr "major version"
:: 期望 major version: 52

:: 2) 数据文件确实在包里（P0-06 / P0-07）
jar tf target/aifei-tools-demo-1.0.0-SNAPSHOT.jar | findstr /i "ipdb/"
:: 期望 4 行：ip2region_v4.xdb / ip2region_v6.xdb / GeoLite2-City-Test.mmdb / CHECKSUMS.txt

:: 3) 启动
start-demo.bat
netstat -ano | findstr :18200
:: 期望 127.0.0.1:18200 LISTENING

:: 4) 信封与端点抽查
curl -s "http://localhost:18200/tools/demo/mask/apply?rule=phone&value=13800138000"
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=10.1.1.1"
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=999.1.1.1"
:: 期望：全部 HTTP 200；成功 code=0；失败 code=10001 且 msg 为中文

:: 4b) GeoLite2 双源与 CN 分支（P0-07）
curl -s -X POST -H "Content-Type: application/json" --data "{\"enabled\":true}" http://localhost:18200/tools/demo/ipdb/geoip
:: 期望 GB / England / London，isp 为空串
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=81.2.69.142"
:: 期望中文五段（GeoLite2 命中 CN 后回查 xdb）
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=175.16.199.1"
:: 期望成功返回五段（IPv6 双源）
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=2001:250::1"
curl -s -X POST -H "Content-Type: application/json" --data "{\"enabled\":false}" http://localhost:18200/tools/demo/ipdb/geoip

:: 5) classpath 指纹（真正来自 jar，而非机器外部路径）
curl -s "http://localhost:18200/tools/demo/ipdb/state"
:: 期望 origin=classpath:ipdb/...，sha256 与下条一致
cd target && jar xf aifei-tools-demo-1.0.0-SNAPSHOT.jar ipdb/ip2region_v4.xdb
certutil -hashfile ipdb\ip2region_v4.xdb SHA256
:: 期望 a29fb3e8b204dfdf45b9bc082e12845b5eaac18cd467849d2888baa9fde383c8

:: 6) 零外网核查（静态资源与代码）
findstr /s /r /c:"src=\"http" /c:"href=\"http" src\main\webapp\*.html
:: 期望无输出（许可页链接为纯文本，不是 href）
findstr /s /r /c:"java.net.URL" /c:"HttpURLConnection" src\main\java\*.java
:: 期望无输出
```

### 8.3 零外网与 classpath 的判定口径

- **零外网**：① 页面所有 `src`/`href` 属性均为相对路径（许可页链接只作文本展示，不用 `<a href>`）；② Network 面板所有请求 host 为 `localhost:18200`；③ 断开网络后逐项走完十入口；④ 代码无 `URL`/`Socket`/HTTP 客户端；⑤ IP 入参先做字面量校验，避免 ip2region 宽松解析触发 DNS（E-14）。
- **数据来自 classpath**：① `jar tf` 三个条目存在；② `/ipdb/state` 的 `origin` 以 `classpath:` 开头；③ `/ipdb/state` 的 SHA 与 `jar xf` 出的文件 SHA 相同；④ 在“本地任意位置都不放 xdb/mmdb”的干净机器/容器重启后仍可用；⑤ 源码无写死的绝对路径（`findstr /s "C:\\" src\main\java` 无输出）。
- **测试样本判定**：`/ipdb/state` 的 `mmdb.testSample=true` 且 `bundled=true`；页面与许可页均有「样本 / 测试数据，非完整 GeoLite2-City」字样。

### 8.4 关键回归点

1. 切换 GeoLite2 后连续查询 20 次 v4/v6 混合样本，结果稳定、无「session is closed」；
2. 切换到集群后，单机区块仍生成/校验成功（说明全局生效），页面两处都显示「集群」；
3. 重启后 `captcha/mode=local`、`ipdb/state.geoIpEnabled=false`（进程状态不持久）；
4. 临时目录删除失败不影响下一次启动（目录名唯一）。

---

## 9. 待明确事项与假设

| 编号 | 事项 | 处理 |
|---|---|---|
| A-01 | `GeoLite2-City-Test.mmdb` 的样本覆盖与 xdb 侧覆盖 | **mmdb 覆盖已由主理人实证**（MaxMind-DB source-data）：`81.2.69.142`→GB/England/London；`175.16.199.1`→CN/吉林/长春；`2001:250::1`→CN。T02 下载入库后仍用探针复验并留输出；同时用 xdb 单源确认 `175.16.199.1` 有中文记录（CN→xdb 分支的可观测前提），任一不符立即回退主理人 |
| A-02 | 测试样本文件实际字节数与 SHA-256 | **已实测**（2026-12-03，fastly 镜像）：16,560 B，SHA-256 `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f`。T02 入库后复算一次并写入 `CHECKSUMS.txt` 与 README（防镜像内容漂移） |
| A-03 | mmdb 下载通道 | **已用 `fastly.jsdelivr.net` 镜像实测下载成功**（16,560 B，SHA-256 `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f`），T02 用该镜像一次入库；`gcore.jsdelivr.net` 镜像备用；运行期不下载 |
| A-04 | `demo.mmdb.path` 空值语义 | 空/空白 = 未配置，使用随包测试样本；非空但不可读 → `90001` 可读提示，不回退随包（避免“配了却没用”的静默） |
| A-05 | Undertow 静态资源加载由框架完成 | 依据 id-demo 先例（E-03）；T01 完成判据含 `/assets/css/tools-demo.css` 200 |
| A-06 | 浏览器能力下限 | 需 `fetch` + `IntersectionObserver`；无 IO 时降级为 `scroll` 监听（不影响 P0） |
| A-07 | 集群“共享”在单进程 caffeine 下的语义 | 仅在页面明确标注「进程内 caffeine 模拟共享缓存；真实多实例需换 Redis 后端，不在本期」 |
| A-08 | `undertow-core` 版本管理位置 | **已定稿**：不改根 BOM；Demo pom 本地属性 `undertow.version=2.2.39.Final`，与 `aifei-id-demo` 一致；根 `pom.xml` 只追加 `<module>aifei-tools-demo</module>` |

---

## 10. 风险与对策

| 编号 | 风险 | 影响 | 对策 |
|---|---|---|---|
| R-01 | 48.42 MB 数据入库 | 仓库/构建产物变大；`mvn package` 每次复制约 48 MB；clone 变慢 | 示例工程不发布、SNAPSHOT 保留；README 明示体积与「构建期不下载」；关闭资源 filtering；不做 base64 内嵌；如仓库体积不可接受，由主理人决策 Git LFS（本期不引） |
| R-02 | 验证码单向切换 | 误以为可来回切；验收顺序错导致单机用例污染 | UI 与 README 双处提示；`captcha/mode` 全局展示；QA 顺序写死；`stop-demo.bat` 后重启验证 |
| R-03 | 测试库只覆盖有限网段（非全球数据） | 三样本之外的 IP 可能无记录而回退 xdb | 测试库**含 CN 记录**（`175.16.199.0/24` → CN/吉林/长春，`2001:250::/31` → CN），CN 分支默认随包可验；若某样本城市字段缺失，以 xdb 为准（CN 命中后本就二次查 xdb）；非样本网段只断言「不抛异常」，不断言来源 |
| R-04 | mmdb 首次入库依赖 CDN 镜像 | 镜像失效则 T02 无法取数 | T02 用 CDN 镜像一次下载（`fastly.jsdelivr.net` 主、`gcore.jsdelivr.net` 备）；若镜像失效，T02 阻塞并上报，不在运行期下载 |
| R-05 | 18200 端口冲突 | 启动失败或误连他服务 | `stop-demo.bat` + 启动日志打印端口；启动失败时控制台明确提示；QA 先 `netstat` |
| R-06 | 临时文件 48 MB；Windows 下 mmdb 映射未释放时删不掉 | 磁盘残留、下次启动重复复制 | 目录名唯一；`onStop` 先 `close()` 再删；删除失败仅记日志；不阻塞启动 |
| R-07 | GeoLite2 开关并发导致结果串源 / 会话关闭异常 | 查询报错或开关“看起来没生效” | 读写锁 + `volatile` 引用；切换失败回滚；QA 做并发回归（§8.4-1） |
| R-08 | 前端单文件过大（HTML/JS 无构建工具） | 维护困难、评审成本高 | 统一区块模板与命名；JS 按工具分节注释；CSS 变量收敛；禁止内联大段样式 |
| R-09 | BASE64 图片体积 | 响应体增大（300px PNG 约 5–20 KB） | 可接受（本地回环）；二维码默认 300px，不默认 1000px |
| R-10 | 本地 SNAPSHOT 依赖未安装 | `mvn package` 失败（缺 aifei-tools / aifei-cache） | README 首段给出 install 命令；启动脚本失败时提示先 install |
| R-11 | 许可页文案与库 `THIRD_PARTY_NOTICES.md` 漂移 | 合规风险 | README 与许可页以 `aifei-tools/THIRD_PARTY_NOTICES.md` 为唯一来源；署名句逐字复制并加校验命令 |

## 极简设计取舍

- 示例工程不改 `aifei-tools`、不新增公共类型：一个工具一个 Service，直接调用对应子包的 `Util` / `Kit`。
- 十个入口走同一响应信封 `{ code, msg, data }` 与 HTTP 恒 200；二进制图片以 Base64 放 `data`，Handler 只保留 JSON / HTML 两种输出，不引入流式分支。
- 数据文件随 JAR 打包、运行期复制到临时目录后交给 `IpSearcher`，不要求机器上的外部绝对路径，也不联网下载。
- 单页菜单 + 本地 Vue 全局构建 + 原生 `fetch`，无构建工具、零 CDN；不以 demo 需要为由抽象前端组件库。
- 只为演示保留必要代码（来源与许可页、集群验证码存储演示）；其余逻辑能复用库或 JDK 的绝不重写。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
