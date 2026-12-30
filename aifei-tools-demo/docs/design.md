# aifei-tools-demo 设计文档

> 版本 `1.0.0-SNAPSHOT`（SNAPSHOT 期间不升位）。定位：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT` 的示例工程，不发布到 Maven Central。
> 边界：不修改 `aifei-tools` 库代码，不新增公共类型，不为 Demo 向库里加任何 API。

## 1. 总体形态与选型

### 1.1 总体形态

单进程、单端口 18200、回环地址，Undertow + Aifei（Just Service + HIO）承载：

- 一个 Enjoy 模板页 `view/tools/index.html`（左侧固定菜单 + 右侧十个入口区块 + 许可区块），本地 Vue 3.5.44 全局构建 + 原生 `fetch`，无构建工具、零 CDN。
- 后端 `cn.hg.aifei.tools.demo` 下一个 `@Path` Service 对应一个工具（`mask` / `captcha` / `kdf` / `crypto` / `random` / `xml` / `codec` / `qr` / `ipdb`），加一个站点入口 / 元信息 Service。
- 所有响应走统一信封 `{ code, msg, data }`，HTTP 恒 200；二进制图片（验证码、二维码）以 BASE64 放进 `data`，前端拼 `data:image/png;base64,` 回显，因此 Handler 只需 JSON / HTML 两种输出，不引入二进制流分支。
- 数据文件（xdb ×2、mmdb ×1）随 JAR 打包在 `resources/ipdb/`，运行期从 classpath 复制到临时目录后再把路径交给 `IpSearcher`，不依赖机器上的外部绝对路径。

### 1.2 模块与包结构

```
aifei-tools-demo/
├── pom.xml                                   # 独立工程，无 parent，import 根 BOM
├── README.md                                 # 构建 / 启动 / 端点 / 数据来源与许可 / 已知限制
├── start-demo.bat / stop-demo.bat            # 18200 端口启停（Windows）
├── start-demo.sh / stop-demo.sh              # 同上（Linux、macOS）
├── docs/{design.md, testing.md}
└── src/main/
    ├── java/
    │   ├── cn/aifei/eco/arch/                # HIO 架构件（官方同步件，包名本地化）
    │   │   ├── In.java  InParser.java
    │   │   ├── Out.java OutCode.java ContentType.java
    │   │   └── IoDispatcher.java IoHandler.java TargetFactory.java
    │   └── cn/hg/aifei/tools/demo/
    │       ├── DemoApp.java                  # main → Aifei.start(new DemoAppConfig(), args)
    │       ├── DemoAppConfig.java            # 装配中心：Settings / Routes / Plugins / onStart / onStop
    │       ├── console/ConsoleLog.java ConsoleLogFactory.java   # 零日志绑定，System.out
    │       ├── service/                      # 一工具一 Service + RootPageService + MetaDemoService
    │       └── support/                      # Demo 自有的跨 Service 设施
    │           ├── DemoDataFiles.java        # classpath → 临时文件、SHA-256、指纹
    │           ├── IpGeoKit.java             # IpSearcher 生命周期 + GeoLite2 开关（读写锁）
    │           └── CaptchaModeHolder.java    # 集群存储模式镜像（模块无查询 API）
    ├── resources/
    │   ├── app-config.txt                    # enjoyDevMode / demo.mmdb.path / cache.*
    │   └── ipdb/{ip2region_v4.xdb, ip2region_v6.xdb, GeoLite2-City-Test.mmdb, CHECKSUMS.txt}
    └── webapp/
        ├── view/tools/index.html
        ├── view/demo/redirect.html           # 根路径跳转页
        └── assets/{css/tools-demo.css, js/tools-demo.js, lib/vue.global.prod.js}
```

包名 `cn.hg.aifei.tools.demo`（与 `cn.hg.aifei.id.demo` 同构，避免与库根包 `cn.hg.aifei.tools` 混层）。Demo 不使用 Plugin 装配工具：九个工具全是静态门面，唯一装配动作是 `CachePlugin`（供 `CaptchaKit.enableClusterStore()` 的 `CacheKit.use()` 使用）。

### 1.3 选型与源码依赖事实

| 事实 | 对设计的影响 |
| --- | --- |
| 服务端形态 = `UndertowServer` + 自定义 `IoDispatcher` + `IoHandler("view")`，端口 / 回环由 `-Dundertow.port` / `-Dundertow.host` 传入 | 复用该装配形态；端口 18200、host 127.0.0.1 |
| 请求链路 `Dispatcher.dispatch(path, In)` → `Handler.handle` → `Router.getAction` → `Invocation.invoke`，返回值为 `Out` | `Out` 只保留 `code / msg / data`，不提供 `getMessage()` 别名 |
| `webapp/assets/**` 由框架静态资源处理，不经 router | 前端资源放 `webapp/assets`，路由只处理页面与 `/tools/demo/*` |
| `aifei-tools` 的四个可选内核（ip2region / maxmind-db / zxing / aifei-cache）均为 `optional`、不传递 | Demo 必须显式声明这四个依赖，外加 caffeine |
| `CaptchaKit.enableClusterStore()` 单向：只把存储换成集群版，没有 disable，也没有模式查询 API | UI 写明「切换后需重启 Demo 才回到单机」；核验顺序固定先单机后集群；模式由 Demo 侧 `CaptchaModeHolder` 镜像 |
| 集群存储取 `CacheKit.use()` 主缓存，缓存不可用收敛为 `CaptchaException` | 必须装配 `CachePlugin`，否则 `enableClusterStore()` 抛可读异常 |
| `aifei-cache` 可用 `cache.type=caffeine` 进程内运行，`caffeine` 固定 2.9.3（高版本不支持 JDK 8） | 零外部服务；配置只需 `cache.type`，其余取默认 |
| `IpSearcher.open` 在建会话时快照 `GeoIpState` 全局开关，`disableGeoIp()` 不影响已开会话 | 开关切换按「改全局 → 开新会话 → 发布 → 关旧会话」；并发用读写锁 |
| `IpSearcher.open(String,String[,IpQueryMode])` 只接受文件路径，不接受流 / 字节 | 48 MB 数据在 JAR 内，必须复制到临时文件 |
| Undertow 版本不在根 BOM 管理 | 不改根 BOM：Demo pom 用本地属性 `undertow.version=2.2.39.Final`，根 `pom.xml` 只追加 `<module>` |
| 根 BOM 已统一 `ip2region 3.3.7` / `maxmind-db 2.1.0` / `zxing 3.5.3` / `caffeine 2.9.3` / `aifei-cache 1.2.0-SNAPSHOT` | 除 `undertow-core` 外，Demo pom 只写 `groupId:artifactId`，版本由 BOM 提供 |
| 本地 Vue 为 3.5.44 全局生产构建（MIT） | 直接复制该文件，不升级、不引新资源 |
| `IpSearcher` 的 IP 文本沿用 ip2region 宽松解析，hostname 形式可能触发 DNS | Demo 必须先做字面量校验（IPv4 / 含 `:` 的 IPv6），再交给库，保证零外网 |
| 编译需保留参数名，否则 Service 参数退化为 `arg0` | `maven-compiler-plugin` 必须 `<parameters>true</parameters>` |

### 1.4 数据文件（不在运行期联网）

| 文件 | 来源 | 体积 | SHA-256 | 许可 |
| --- | --- | ---: | --- | --- |
| `ip2region_v4.xdb` | ip2region 官方 maker 产物 | 11,123,858 B | `a29fb3e8b204dfdf45b9bc082e12845b5eaac18cd467849d2888baa9fde383c8` | 数据版权归数据提供方；代码 Apache-2.0 OR MIT |
| `ip2region_v6.xdb` | 同上 | 37,283,761 B | `1f0be1ffbbc3e4eeef10f354e01355f22f57ec649a496a17fd602539f3d384c1` | 同上 |
| `GeoLite2-City-Test.mmdb` | MaxMind-DB 仓库 `test-data`（Apache-2.0），经 jsDelivr CDN 镜像入库 | 16,560 B | `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f` | 数据 CC BY-SA 4.0 + GeoLite2 EULA；样本 / 测试数据，非完整 GeoLite2-City |

合计 48,424,179 B ≈ 48.42 MB（约 46.2 MiB）。构建期与运行期均不下载；数据文件是仓库内容，`mvn package` 只做资源拷贝（Maven 默认不 filtering，二进制不受损）。`CHECKSUMS.txt` 记录三文件「文件名 / 字节数 / SHA-256 / 来源 URL / 许可」。

随包测试库可判定的网段：

| 样本 IP | `GeoLite2-City-Test.mmdb` 中的记录 | 用途 |
| --- | --- | --- |
| `81.2.69.142` | `GB` / England / London | 境外双源样本（英文、`isp` 空串） |
| `175.16.199.1` | `CN` / 吉林 / 长春（`175.16.199.0/24`） | 境内 CN 分支样本：GeoLite2 命中 `isoCode == CN` 后二次查 xdb |
| `2001:250::1` | `CN`（仅国家级） | IPv6 双源样本：CN 后二次查 xdb |
| `10.1.1.1` | 保留段，无记录 | 未收录样本（五段空串 + `matched=false`） |

CN 分支在默认随包下即可验证，不需要完整 `GeoLite2-City.mmdb`；完整库仅用于更大范围的境外 / 境内覆盖（可选替换）。

为什么复制到临时文件而非直接读 classpath：`IpSearcher.open` 收 `String` 路径、MaxMind `Reader` 以 `File` + `MEMORY_MAPPED` 打开，JAR 内条目没有文件系统路径；直接读 `target/classes/...` 只在 IDE / `mvn compile` 场景成立，`java -cp target/classes` 与分发包两种启动方式会分叉；统一走 `ClassLoader.getResourceAsStream("/ipdb/...")` → `Files.createTempDirectory("aifei-tools-demo-ipdb-")` → `Files.copy`，两种启动方式行为一致，且可对落盘副本算 SHA-256 供核对；临时目录由 shutdown hook 尽力删除（Windows 下 mmdb 内存映射未释放时可能删不掉，删除失败只记日志）。

默认技术栈未偏离：Java 8 + Maven + Undertow + Aifei + 静态页 / AJAX，无前端构建工具、无数据库 / Redis / 日志绑定。`packaging=jar`，不配置 `distributionManagement`，并显式 `<maven.deploy.skip>true</maven.deploy.skip>`。

### 1.5 关键 API 行为与强制对策

| 行为 | Demo 对策 |
| --- | --- |
| `CaptchaKit.enableClusterStore()` 单向 | `POST /captcha/cluster/enable` 只做一次切换；`CaptchaModeHolder` 记录 `cluster=true`；两个 captcha 区块都显示当前存储为集群（本进程全局），并提示恢复单机需重启 Demo；不提供「切回单机」按钮 |
| `IpSearcher` 快照 GeoLite2 开关 | `IpGeoKit` 持有 `volatile IpSearcher` + `ReentrantReadWriteLock`：查询取读锁；切换取写锁，顺序为「改全局开关 → 开新会话 → 发布 → 关旧会话」，失败回滚全局开关 |
| `CaptchaKit.verify` 成功即消费 | 校验失败（含二次提交）统一返回 `code=90000` + 可读 msg；成功返回 `{passed:true}` |
| 可选依赖不传递 | Demo 显式声明 ip2region / maxmind-db / zxing / aifei-cache，另加 caffeine；启动即具备全部能力 |

### 1.6 配置项（`app-config.txt`，唯一配置源）

```properties
# Enjoy 模板热加载
enjoyDevMode = true

# 可选：替换为完整 GeoLite2-City.mmdb 的绝对/相对路径；留空表示使用随包测试样本
demo.mmdb.path =

# aifei-cache：进程内 caffeine，零外部服务（仅 cache.type 必填）
cache.type = caffeine
cache.ttlMillis = 60000
cache.namespace = aifei-tools-demo
cache.caffeine.maxSize = 10000
```

HTTP 端口 / 地址不写入配置文件，由启动脚本 `-Dundertow.port=18200 -Dundertow.host=127.0.0.1` 传入。`demo.mmdb.path` 支持绝对或相对路径；相对路径按进程工作目录解析（启动脚本已 `cd /d "%~dp0"`，即 demo 模块目录）。空 / 空白 = 使用随包测试样本；非空但不可读 → `/ipdb/state.ready=false`、查询返回 `90001`，不回退随包样本（避免「配了却没用」的静默）。

## 2. 文件清单

路径相对仓库根。

| 相对路径 | 说明 |
| --- | --- |
| `aifei-tools-demo/pom.xml` | 独立 pom：import BOM、本地 `undertow.version`、`parameters=true`、`deploy.skip`、依赖与资源 |
| `pom.xml` | 仅在 `<modules>` 追加 `aifei-tools-demo`（不动 `dependencyManagement` 与属性） |
| `src/main/java/cn/hg/aifei/tools/demo/DemoApp.java` | `main` → `Aifei.start(new DemoAppConfig(), args)` |
| `DemoAppConfig.java` | Settings / Routes / Plugins / onStart / onStop；注册 `CachePlugin` |
| `cn/aifei/eco/arch/In.java` `InParser.java` | HIO 输入；query + JSON body + form 解析 |
| `cn/aifei/eco/arch/Out.java` `OutCode.java` `ContentType.java` | 信封 `{code,msg,data}`（无 `message` 别名）；错误码；`HTML` / `JSON` |
| `cn/aifei/eco/arch/IoDispatcher.java` `IoHandler.java` `TargetFactory.java` | Undertow → Aifei 适配；路由调用与输出、异常兜底；Service 单例缓存 + 依赖注入 |
| `console/ConsoleLog.java` `ConsoleLogFactory.java` | 极简 Log（System.out / err），零日志绑定 |
| `service/RootPageService.java` | `@Path("/")` → `/demo/redirect.html` |
| `service/MetaDemoService.java` | `/tools/demo/page` 视图 + `/tools/demo/meta` |
| `service/MaskDemoService.java` / `KdfDemoService.java` / `CryptoDemoService.java` / `RandomDemoService.java` | 对应工具端点 |
| `service/XmlDemoService.java` / `CodecDemoService.java` / `CaptchaDemoService.java` / `QrDemoService.java` / `IpDemoService.java` | 对应工具端点 |
| `support/DemoDataFiles.java` | classpath → 临时文件、SHA-256、指纹、`demo.mmdb.path` 覆盖 |
| `support/IpGeoKit.java` | 会话生命周期 + 读写锁 + 开关回滚 |
| `support/CaptchaModeHolder.java` | 集群模式镜像 + 一次性切换 |
| `resources/app-config.txt` | §1.6 配置 |
| `resources/ipdb/{ip2region_v4.xdb, ip2region_v6.xdb, GeoLite2-City-Test.mmdb, CHECKSUMS.txt}` | 随包数据文件与校验清单 |
| `webapp/view/tools/index.html` | 单页：固定菜单（10 入口 + 许可）、10 区块、许可页 |
| `webapp/view/demo/redirect.html` | 根路径跳转（meta refresh + 文本链接） |
| `webapp/assets/css/tools-demo.css` `assets/js/tools-demo.js` `assets/lib/vue.global.prod.js` | 样式、请求封装与 10 区块逻辑、Vue 3.5.44（MIT，逐字复制） |
| `start-demo.bat` / `stop-demo.bat` / `start-demo.sh` / `stop-demo.sh` | 启停脚本 |

## 3. 数据与接口设计

### 3.1 统一信封与错误码

```json
{ "code": 0, "msg": "OK", "data": { } }
```

- HTTP 状态恒 200（含参数错误、业务失败、未捕获异常）；`code == 0` 为成功。
- 字段名固定 `code` / `msg` / `data`，不输出 `message`。
- `data` 在各端点恒为对象（即使为空也用 `{}`），前端只渲染 `data`。

| code | 常量 | 语义 | 典型场景 |
| --- | --- | --- | --- |
| `0` | `OK` | 成功 | 所有正常返回 |
| `10001` | `PARAM_INVALID` | 入参缺失 / 格式非法 / 内容不合规 | 空 IP、非法 gzip 字节、空 XML、XXE 被拒、负数长度 |
| `10004` | `NOT_FOUND` | 路由未命中 | 未知路径 |
| `20000` | `SERVER_ERROR` | 未捕获异常 | 兜底，msg 不含栈与绝对路径 |
| `90000` | `TOOL_FAIL` | 工具业务失败（非入参格式问题） | 验证码答案错误 / token 已消费 / 超失败上限 |
| `90001` | `UNAVAILABLE` | 能力不可用 | 集群存储切换失败、IP 数据未就绪、内核缺失 |

`IoHandler` 捕获 `ArgumentException` → `10001`（消息 `请求参数错误：...`）；其他未捕获异常 → `20000`（固定文案 `服务端错误`，细节只进服务端日志）。各 Service 自行捕获工具异常并映射为 `10001 / 90000 / 90001`，保证 `msg` 为中文且无路径。

### 3.2 端点总表

所有端点前缀 `/tools/demo`；默认方法 GET，`POST` 仅用于大文本 / 状态变更。

| # | 方法 | 路径 | 作用 |
| --- | --- | --- | --- |
| 1 | GET | `/` | 跳转页 `/demo/redirect.html` |
| 2 | GET | `/tools/demo/page` | 渲染 `view/tools/index.html` |
| 3 | GET | `/tools/demo/meta` | 版本 / 端口 / 示例工程标识 |
| 4 | GET | `/tools/demo/mask/apply` | 按规则脱敏 |
| 5 | GET | `/tools/demo/mask/rules` | 内置规则名列表 |
| 6 | GET | `/tools/demo/kdf/hkdf` | HKDF 派生 |
| 7 | GET | `/tools/demo/kdf/pbkdf2` | PBKDF2 派生 |
| 8 | GET | `/tools/demo/kdf/hmac` | HMAC 派生 |
| 9 | GET | `/tools/demo/crypto/digest` | SHA-1 + HMAC-SHA256 |
| 10 | GET | `/tools/demo/crypto/compare` | 常量时间比较 |
| 11 | GET | `/tools/demo/random/string` | 指定长度随机串 |
| 12 | GET | `/tools/demo/random/token` | 43 字符 Base64URL token |
| 13 | POST | `/tools/demo/xml/parse` | 安全解析（保序字段表） |
| 14 | GET | `/tools/demo/xml/escape` | 五实体转义 |
| 15 | GET | `/tools/demo/codec/gzip` | 生成演示 gzip（JDK） |
| 16 | POST | `/tools/demo/codec/gunzip` | gzip 解压 |
| 17 | GET | `/tools/demo/captcha/generate` | 生成验证码 |
| 18 | POST | `/tools/demo/captcha/verify` | 校验（一次性消费） |
| 19 | GET | `/tools/demo/captcha/mode` | 当前存储模式 |
| 20 | POST | `/tools/demo/captcha/cluster/enable` | 切换到集群存储（不可逆） |
| 21 | POST | `/tools/demo/qr/encode` | 文本 → PNG |
| 22 | POST | `/tools/demo/qr/decode` | PNG(BASE64) → 文本 |
| 23 | GET | `/tools/demo/ipdb/state` | 数据文件指纹 + 开关状态 |
| 24 | GET | `/tools/demo/ipdb/search` | 五段归属地 |
| 25 | POST | `/tools/demo/ipdb/geoip` | GeoLite2 开关（重开会话） |

十个入口区块与端点：`mask`(#4/#5)、`captcha` 单机(#17-#19)、`kdf`(#6-#8)、`crypto`(#9/#10)、`random`(#11/#12)、`xml`(#13/#14)、`codec`(#15/#16)、`qr`(#21/#22)、`ipdb`(#23-#25)、`captcha` 集群(#20 及 #17-#19)。九工具、十入口，`captcha` 两形态不是第十个工具。

### 3.3 端点参数与 `data` 字段

站点：`GET /tools/demo/meta` 无参数，`data` = `{ demoVersion:"1.0.0-SNAPSHOT", toolsVersion:"1.0.0-SNAPSHOT", cacheVersion:"1.2.0-SNAPSHOT", javaVersion:"1.8.x", port:18200, sampleOnly:true, published:false }`。

```java
@Path("/tools/demo") public class MetaDemoService {
    @Path("page") public String page();      // 返回 "/tools/index.html"
    @Path("meta") public Out meta();
}
```

mask：

| 端点 | 参数 | `data` |
| --- | --- | --- |
| `GET /mask/apply` | `rule`（默认 `phone`，九种内置之一）、`value`（必填） | `{ rule, input, output }` |
| `GET /mask/rules` | 无 | `{ rules:["phone","idCard","bankCard","email","name","fixedPhone","password","address","ip"] }` |

- `value` 为空 / 空白 → `10001`（`maskIp` 对畸形文本不抛异常，但空值仍按缺参处理）。
- `rule` 不在列表 → `10001`（`参数非法：rule=...`）。
- 实现：`MaskKit.use(rule).apply(value)`。

kdf：

| 端点 | 参数（默认） | `data` |
| --- | --- | --- |
| `GET /kdf/hkdf` | `ikm=demo-ikm`、`salt=demo-salt`、`info=demo-info`、`keyLen=32`、`hash=SHA256` | `{ algorithm:"HKDF", hash, keyLen, ikm, salt, info, keyHex }` |
| `GET /kdf/pbkdf2` | `password=demo-password`、`salt=demo-salt`、`iterations=10000`、`keyLen=32`、`hash=SHA256` | `{ algorithm:"PBKDF2", hash, iterations, keyLen, keyHex }` |
| `GET /kdf/hmac` | `secret=demo-secret`、`keyLen=64`、`hash=SHA512` | `{ algorithm:"HMAC", hash, keyLen, keyHex }` |

- 文本一律 UTF-8；`salt` / `info` 为空串时传 `new byte[0]`（不传 null，保证可复现）；`hash` 仅接受 `SHA256` / `SHA512`；`keyLen` 1..1024；`iterations` 1..1000000。
- `KdfException` → `10001`，msg 形如 `密钥派生失败：<原因>`（不透传英文栈）。
- 三个端点同输入同输出；不同算法结果互不相同。

crypto / random：

| 端点 | 参数（默认） | `data` |
| --- | --- | --- |
| `GET /crypto/digest` | `text=aifei-tools demo`、`key=demo-secret` | `{ text, key, sha1Hex, sha1Base64, hmacSha256 }` |
| `GET /crypto/compare` | `expected`、`actual`（必填） | `{ expected, actual, equal }` |
| `GET /random/string` | `length=16`（1..256） | `{ length, value }` |
| `GET /random/token` | 无 | `{ token, length:43 }` |

- `sha1Hex` 必须 40 位小写十六进制；`hmacSha256` 标准 Base64；`equal` 由 `CryptoUtil.constantTimeEquals` 计算（任一方 null → false）。
- 负长度 → `10001`。

xml / codec：

| 端点 | 参数 | `data` |
| --- | --- | --- |
| `POST /xml/parse` | JSON `{ "xml": "<order ...>...</order>" }` | `{ count, fields:[{name,value}] }` |
| `GET /xml/escape` | `text`（必填） | `{ input, escaped }` |
| `GET /codec/gzip` | `text`（必填，≤ 8 KB） | `{ input, inputBytes, gzipBytes, gzipBase64 }` |
| `POST /codec/gunzip` | JSON `{ "gzipBase64": "..." }` | `{ text, bytes }` |

- `fields` 用数组而非对象：`XmlUtil.parse` 返回保序 `Map`，数组显式保留顺序；同名子元素取首个；数组长度即 `count`。库不返回根元素名，故契约不含 `root` 字段。
- XXE / DOCTYPE / 非法 XML → `10001`，msg 固定模板 `XML 解析失败（本工具已禁用 DOCTYPE 与外部实体）：<一行原因>`；不展开实体、不返回 500。
- `codec/gzip` 用 JDK `GZIPOutputStream` 生成演示字节（不属于工具能力），`gunzip` 必须调用 `CodecUtil.gunzip`；非法 BASE64 或非法 gzip → `10001`（`解压失败：输入不是合法的 gzip 字节`）；`gzipBase64` 解码后长度上限 1 MB。

captcha：

| 端点 | 参数 | `data` |
| --- | --- | --- |
| `GET /captcha/generate` | `type=CHAR`（`CHAR` / `ARITHMETIC`） | `{ token, type, imageBase64, expireAt, ttlSeconds, storeMode }` |
| `POST /captcha/verify` | JSON 或 query：`token`、`input` | 成功 `{ passed:true, storeMode }`；失败 `code=90000` |
| `GET /captcha/mode` | 无 | `{ storeMode, cluster, cacheVersion, cacheType:"caffeine", irreversible:true, note }` |
| `POST /captcha/cluster/enable` | 无 | 成功 `{ storeMode:"cluster", cluster:true, cacheVersion, note }`；失败 `90001` |

- `storeMode` = `local` | `cluster`，取自 `CaptchaModeHolder`（模块无查询 API，不得伪造模块状态）。
- `expireAt` 为毫秒时间戳，`ttlSeconds` = `(expireAt-now)/1000` 向上取整。
- 校验失败不区分「答案错 / 已消费 / 过期 / 超限」，统一文案：`验证码校验失败：答案错误或该 token 已失效（校验成功即消费，一次性使用）`。
- `enable` 幂等：已切换则直接返回成功；`CaptchaException` → `90001`（`集群存储不可用：<原因>，单机形态仍可用`），`CaptchaModeHolder.cluster` 保持 false。
- 不可逆：UI 与 `note` 固定写「切换后本进程所有验证码均走集群存储，恢复单机需重启 Demo」；两个 captcha 区块读同一 `mode`。
- 切换后必须重新生成：切换前发出的 token 存在旧存储，切换后校验必然失败（不做迁移）；UI 在切换成功后清空两个区块的 token 与图片，提示重新生成。

```java
final class CaptchaModeHolder {
    static boolean isCluster();
    static synchronized boolean enableCluster();   // 幂等；失败抛 CaptchaException 且不改状态
    static String storeMode();                     // "local" | "cluster"
    static String cacheVersion();                  // "1.2.0-SNAPSHOT"
}
```

qr：

| 端点 | 参数 | `data` |
| --- | --- | --- |
| `POST /qr/encode` | JSON：`text`（必填）、`size=300`、`margin=4`、`ecc=M`（L/M/Q/H） | `{ text, size, margin, ecc, pngBytes, pngBase64 }` |
| `POST /qr/decode` | JSON：`pngBase64`（必填） | `{ text, bytes }` |

- `size` 100..1000、`margin` 0..16、`ecc` 四档；超出 → `10001`。
- 前端把 `pngBase64` 拼 `data:image/png;base64,` 显示；解码时把同一 `pngBase64` 回传。
- 解码失败 → `10001`（`二维码解码失败：图片中未识别到有效二维码`），页面保留上次成功结果。

ipdb：

| 端点 | 参数 | `data` |
| --- | --- | --- |
| `GET /ipdb/state` | 无 | `{ ready, error, checksumWarning, origin, geoIpEnabled, mode:"VECTOR_INDEX", v4:{name,bytes,sha256}, v6:{...}, mmdb:{name,bytes,sha256,bundled,testSample,sourceUrl}, note }` |
| `GET /ipdb/search` | `ip`（必填，IPv4/IPv6 字面量） | `{ ip, country, province, city, isp, isoCode, matched, geoIpEnabled, costMillis }` |
| `POST /ipdb/geoip` | JSON `{ "enabled": true|false }` | `{ geoIpEnabled, mmdb:{name,bundled,testSample}, note }` |

- `origin` 恒为 `classpath:ipdb/<name>`（覆盖时为 `config:demo.mmdb.path`）；不返回临时目录绝对路径。
- `GET /ipdb/state` 自身触发 `IpGeoKit.warmUp()`（幂等），页面挂载即完成数据落盘与会话预热；状态端点恒 `code=0`，用 `data.ready` / `data.error` / `data.checksumWarning` 表达降级；`ready=false` 时 `/ipdb/search` 返回 `90001`。
- `matched = !(country+province+city+isp+isoCode 全为空)`；未收录返回五段空串 + `matched:false`（非 null、不报错）。
- IP 校验（零外网必需）：先做字面量判定（IPv4 四段 0..255；IPv6 含 `:` 且仅 `[0-9a-fA-F:.]`），不通过直接 `10001`：`IP 文本非法："<原样>"（仅支持 IPv4/IPv6 字面量）`；通过后再交 `IpSearcher.search`。
- `IpException` → `10001`（同上文案，含入参）；数据未就绪 → `90001`（`IP 数据文件尚未就绪，请查看服务端启动日志`）。
- 开关失败 → `90001`，`geoIpEnabled` 状态不变（回滚）。
- `note` 为固定中文说明：「数据文件随 Demo 打包，无需自备；mmdb 为 MaxMind 官方测试样本，非完整 GeoLite2-City」。
- 区块默认样本：境外 `81.2.69.142`、境内 CN 分支 `175.16.199.1`、IPv6 `2001:250::1`、未收录 `10.1.1.1`、非法 `999.1.1.1`。响应不提供「来源」字段（库无此 API），页面以开关状态 + 字段特征（境外英文且 `isp` 空 / 境内中文）说明双源。

```java
final class IpGeoKit {
    static void warmUp();                       // 幂等；失败置 error 状态，不抛给调用方
    static IpRegion search(String ip) throws IpException;      // 读锁
    static void setGeoIp(boolean enabled) throws IpException;   // 写锁；失败回滚全局开关
    static boolean isGeoIpEnabled();
    static Map<String,Object> state();
    static void close();                        // 幂等：释放会话 + 尽力删临时目录
    // 首次 warmUp 时注册 Runtime shutdown hook 调用 close()
}
```

生命周期解耦：`DemoAppConfig.onStop()` 只打印日志；`IpGeoKit` 在首次初始化时自行注册 JVM shutdown hook 完成 `close()`。切换算法（写锁内）：记录旧开关 → `IpKit.disableGeoIp()` → 需要时 `IpKit.enableGeoIp(mmdbPath)` → `IpSearcher.open(v4, v6, VECTOR_INDEX)` → 发布新引用 → `old.close()`；任何一步抛异常则恢复旧全局开关并保留旧会话。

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

约定：方法参数名即请求字段名；`Boolean enabled` 为 null 时按缺参返回 `10001`（避免「未传 = 关闭」的歧义）；除 `page()` 返回模板名外，所有方法只返回 `Out`。

### 3.5 内部组件职责

| 组件 | 职责 | 禁止 |
| --- | --- | --- |
| `DemoDataFiles` | 从 classpath 复制三份数据到临时目录、算 SHA-256、读 `demo.mmdb.path` 覆盖、暴露文件名 / 体积 / 指纹；`init()` 幂等且线程安全 | 不打开 `IpSearcher`、不读网络、不返回绝对路径 |
| `IpGeoKit` | 唯一的 `IpSearcher` 持有者；GeoIp 开关；启动预热；关闭清理 | 不允许 Service 直接 `IpSearcher.open` |
| `CaptchaModeHolder` | 集群模式镜像；一次性切换 | 不缓存 token、不改 TTL / 容量 |
| `Out` / `OutCode` | 信封与错误码唯一定义点 | Service 不写裸 `Map` 作为响应 |
| `IoHandler` | 路由、Enjoy / JSON 输出、异常兜底 | 不写业务分支 |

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

### 4.2 首次访问时的数据文件解析与临时文件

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
    S-->>C: {geoIpEnabled:true, mmdb:{testSample:true}, note}
    Note over S,M: 任一失败 → 恢复旧全局开关、保留旧会话，返回 90001
```

## 5. 依赖清单

版本来自根 BOM（`pom.xml` 属性 + `dependencyManagement`），Demo pom 不写 `<version>`；唯一例外 `undertow-core` 用 Demo 本地属性 `undertow.version=2.2.39.Final`（BOM 未管理，与 `aifei-id-demo` 一致，不改根 BOM）。

| groupId | artifactId | version | scope | 说明 |
| --- | --- | --- | --- | --- |
| `cn.aifei` | `aifei` | `1.1.2`（BOM） | compile | 内核；`aifei-cache` 也会传递，仍显式声明 |
| `cn.aifei` | `aifei-enjoy` | `1.1.2` | compile | 模板渲染 |
| `cn.aifei` | `aifei-json` | `1.1.2` | compile | `Json.of(out)` |
| `cn.aifei` | `aifei-undertow` | `1.1.2` | compile | Server |
| `io.undertow` | `undertow-core` | `2.2.39.Final`（本地属性） | compile | BOM 未管理 |
| `io.github.gollyhu` | `aifei-tools` | `1.0.0-SNAPSHOT`（BOM） | compile | 被演示库 |
| `io.github.gollyhu` | `aifei-cache` | `1.2.0-SNAPSHOT`（BOM） | compile | 集群存储；必须显式 |
| `com.github.ben-manes.caffeine` | `caffeine` | `2.9.3`（BOM） | compile | 必须显式（cache 的 optional 不传递） |
| `org.lionsoul` | `ip2region` | `3.3.7`（BOM） | compile | 必须显式 |
| `com.maxmind.db` | `maxmind-db` | `2.1.0`（BOM） | compile | 必须显式 |
| `com.google.zxing` | `core` | `3.5.3`（BOM） | compile | 必须显式；不引 `javase` |

日志零绑定，Demo 自带 `ConsoleLogFactory`。本示例工程无自动化测试依赖，核验方式见 §8。

`mvn dependency:tree` 期望：上述 11 个 compile 依赖；`aifei-tools` 下没有 ip2region / zxing / maxmind-db / aifei-cache 子节点（optional 阻断）；`maxmind-db` 无子节点；`aifei-cache` 下只有 `aifei`；无 slf4j / log4j / jedis / fury。

## 6. 定稿口径与已知限制

| 项 | 口径 |
| --- | --- |
| 随包样本覆盖 | `GeoLite2-City-Test.mmdb` 覆盖 `81.2.69.142`（GB/England/London）、`175.16.199.1`（CN/吉林/长春）、`2001:250::1`（CN）；xdb 侧 `175.16.199.1` 有中文记录，CN→xdb 分支可观测 |
| 样本文件指纹 | 16,560 B，SHA-256 `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f`；入库后复算一次并写入 `CHECKSUMS.txt` 与 README |
| `demo.mmdb.path` 空值语义 | 空 / 空白 = 未配置，用随包样本；非空但不可读 → `90001` 可读提示，不回退随包 |
| Undertow 静态资源 | 由框架完成，`/assets/css/tools-demo.css` 应返回 200 |
| 浏览器能力下限 | 需 `fetch` + `IntersectionObserver`；无 IO 时降级为 `scroll` 监听 |
| 集群共享语义 | 单进程 caffeine 仅在页面标注「进程内 caffeine 模拟共享缓存；真实多实例需换 Redis 后端，本示例不含」 |
| `undertow-core` 版本位置 | 不改根 BOM；Demo pom 本地属性，与 `aifei-id-demo` 一致；根 `pom.xml` 只追加 `<module>` |
| 随包 mmdb 覆盖范围 | 只有测试网段覆盖，样本之外的境外 IP 可能回退 xdb（只断言不抛异常，不断言来源） |
| ipdb 查询模式 | 固定 `VECTOR_INDEX`（`/ipdb/state.mode` 可见），三模式切换不在示例范围 |
| 数据文件体积 | 约 48 MB；clone 与 `mvn package` 的资源拷贝变慢（构建期不下载）；关闭资源 filtering；不做 base64 内嵌 |
| 临时目录 | Windows 下 mmdb 内存映射未释放时可能删不掉；目录名唯一，删除失败只记日志，不影响下次启动 |
| 前端形态 | 单页、无构建工具；增删工具需同时改 HTML / JS / CSS |
| BASE64 图片体积 | 响应体增大（300px PNG 约 5–20 KB），可接受；二维码默认 300px，不默认 1000px |
| 许可文案漂移 | 许可页与 README 以 `aifei-tools/THIRD_PARTY_NOTICES.md` 为唯一来源，署名句逐字复制并加校验命令 |

## 7. 跨文件约定

### 7.1 命名与包

- 包根 `cn.hg.aifei.tools.demo`；子包仅 `arch` / `console` / `service` / `support`。
- Service 类名 `XxxDemoService`，类级 `@Path("/tools/demo/<tool>")`，方法级 `@Path("<action>")`；站点入口 `MetaDemoService` 用类级 `/tools/demo` + `page` / `meta`。
- 单个 Service 只依赖本工具库 + `Out` / `OutCode` + `support`，不跨工具调用。
- `IpSearcher` / `CaptchaKit` 只允许被 `support` 层直接持有；Service 层只调 `support` 与工具静态门面。
- 所有 public 类 / 方法写中文 Javadoc。

### 7.2 错误码与文案

- 只用 §3.1 六个码，不新增数字。
- 文案模板固定：缺参 `参数缺失或为空：<name>`；非法 `参数非法：<name>=<value>`；能力不可用 `<能力>不可用：<原因>`（如 `集群存储不可用：...`）；数据未就绪 `IP 数据文件尚未就绪，请查看服务端启动日志`。
- 任何 `msg` 不得含绝对路径、栈、类名、英文异常原文（可含一行中文概述）。

### 7.3 前端约定

- 根元素 `id="tools-demo-app"`，`v-cloak`；无 `v-html` 渲染服务端数据（防 XSS），许可页文案为静态 HTML。
- 菜单锚点（`<section id>`）：`mask` → `sec-mask`；`captcha`（单机）→ `sec-captcha-local`；`kdf` → `sec-kdf`；`crypto` → `sec-crypto`；`random` → `sec-random`；`xml` → `sec-xml`；`codec` → `sec-codec`；`qr` → `sec-qr`；`ipdb` → `sec-ipdb`；`captcha`（集群）→ `sec-captcha-cluster`；许可 → `sec-license`。hash 深链映射 `#mask` → `sec-mask` 等。
- 菜单 DOM：`nav.tools-nav`（`position:fixed`）→ `.nav-brand` / `.nav-group`（`.nav-group-title` + `ul`）/ `.nav-footer`（许可，`position:sticky; bottom:0`）。分组列表 `overflow-y:auto`，许可不随列表滚出。
- CSS 变量（唯一定义点 `:root`）：`--bg`、`--panel`、`--panel-2`、`--text`、`--muted`、`--border`、`--accent`、`--ok`、`--err`、`--warn`、`--nav-w`（260px）、`--radius`、`--mono`。
- 状态类：`.is-active`（当前菜单项，同一时刻仅一个）、`.is-busy`（按钮禁用）、`.state-ok` / `.state-err` / `.state-warn`、`.card`、`.field`、`.result`、`.table-wrap`。
- 请求封装（`tools-demo.js` 唯一入口）：

  ```js
  var API = '/tools/demo';
  function request(path, options) { /* fetch → 校验 code → 非 0 抛 {code,msg} */ }
  ```

  网络失败 → `服务未启动或连接失败（请确认 18200 端口已启动）`；业务失败 → 原样展示 `msg`，保留上次成功结果；按钮 loading 时禁用。
- POST 一律 `Content-Type: application/json`、body 为 JSON 对象（`InParser` 仅在此头命中时解析 JSON）；GET 用 query 参数；所有请求 `credentials: 'same-origin'`。
- 图片：`<img :src="'data:image/png;base64,' + block.imageBase64">`。
- 首屏 `mounted` 并发请求 `/meta`、`/captcha/mode`、`/ipdb/state`；任一失败只影响对应徽标，不阻塞页面。

### 7.4 核验约定

- 用例编号 `TC-<验收项编号>-<序号>`；测试数据只用 §7.7 的默认值。
- 核验顺序固定：先 `captcha` 单机全部用例，再切集群；同一进程内不复用「切回单机」假设。
- 每次核验前 `stop-demo.*` → `start-demo.*`，保证进程状态干净（GeoLite2 开关与 captcha 模式都不持久化）。
- 端口占用、数据未就绪、集群不可用三类异常路径须落入核验记录。

### 7.5 版本与发布纪律

- Demo `<version>1.0.0-SNAPSHOT</version>`，不升位；`<maven.deploy.skip>true</maven.deploy.skip>`；无 `distributionManagement`、无 gpg、无 central-publishing。
- 依赖的 SNAPSHOT 版本与被引模块 pom 完全一致（`aifei-tools 1.0.0-SNAPSHOT`、`aifei-cache 1.2.0-SNAPSHOT`）。

### 7.6 许可页文案基线（唯一来源：`aifei-tools/THIRD_PARTY_NOTICES.md`）

许可页（`sec-license`）必须含四部分，且以下字符串逐字出现：

1. xdb：`来源：ip2region 官方（https://github.com/lionsoul2014/ip2region）`；`代码许可：Apache-2.0 OR MIT`；`数据版权归数据提供方所有`；`上游不保证更新频率与准确性`；`本 Demo 仅作演示，不构成对数据的任何权利主张`。
2. mmdb：`数据：MaxMind GeoLite2-City`；`许可：CC BY-SA 4.0，并遵循 GeoLite2 EULA`；`随包文件为 MaxMind 官方测试样本（GeoLite2-City-Test.mmdb），非完整 GeoLite2-City，仅供演示`；逐字署名句：

   ```text
   This product includes GeoLite2 Data created by MaxMind, available from https://www.maxmind.com.
   ```

3. 代码内核许可：`ip2region：Apache-2.0 OR MIT`；`maxmind-db：Apache-2.0`；`ZXing core：Apache-2.0`。
4. 无商业组件声明：`本 Demo 不含 GeoIP2 商业组件、商业数据、账号或下载密钥`。

页面标题区与页脚固定显示 `示例工程，不发布` 与版本 `1.0.0-SNAPSHOT`；`ipdb` 区块固定显示 `数据文件随 Demo 打包，无需自备` 与 `mmdb 为样本/测试数据`。所有许可链接只作纯文本展示（不使用 `<a href>`，保证离线可读且不产生外链）。

### 7.7 默认输入（前端预填与核验用例统一使用）

| 工具 | 默认输入 |
| --- | --- |
| mask | `rule=phone`、`value=13800138000`；IP 演示 `value=192.168.2.1` |
| captcha | `type=CHAR`（集群区块同） |
| kdf | HKDF：`ikm=demo-ikm`、`salt=demo-salt`、`info=demo-info`、`keyLen=32`、`hash=SHA256`；PBKDF2：`password=demo-password`、`salt=demo-salt`、`iterations=10000`、`keyLen=32`、`hash=SHA256`；HMAC：`secret=demo-secret`、`keyLen=64`、`hash=SHA512` |
| crypto | `text=aifei-tools demo`、`key=demo-secret`；比较演示用同一 HMAC 结果（一等一不等） |
| random | `length=16` |
| xml | `<order id="12345"><item>book</item><qty>2</qty></order>`；转义 `a&b<c>"d"'`；XXE `<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><foo>&xxe;</foo>` |
| codec | `text=aifei-tools gzip demo 中文` |
| qr | `text=https://example.com/order/12345`；中文用例 `订单 12345 已发货` |
| ipdb | 双源样本（开关开）：境外 `81.2.69.142`、境内 CN 分支 `175.16.199.1`、IPv6 `2001:250::1`；单源样本（开关关）：`223.5.5.5`、`2400:3200::1`；边界：`10.1.1.1`、非法 `999.1.1.1` |

## 8. 测试策略

本示例工程无自动化测试，以真实启动、页面与接口可用为准。

### 8.1 验收项 → 用例 → 验证手段

| 验收项 | 用例（至少一条） | 验证手段 |
| --- | --- | --- |
| P0-01 菜单 | 两分组 7+3 项清点；点击 ipdb 高亮唯一；手动滚动联动；许可条目固定可见；窄视口菜单内滚 | 浏览器目视 + DevTools 元素检查（`.is-active` 计数） |
| P0-02 零依赖七工具 | mask 两默认值；captcha 生成 / 正确 / 二次 / 错误；kdf 三算法互异且可复现；crypto 40 位十六进制 / Base64 / 布尔；random 16 位与 43 字符；xml 保序 + 五实体 + XXE 可读错误；codec 往返 + 非法字节；Network 面板逐个动作均有请求 | 页面 + Network 面板 + `curl` 复核 |
| P0-03 qr | 英文编码出图 + 尺寸 / 边距 / 纠错展示；解码逐字一致；中文往返；非法图片可读错误且保留上次结果 | 页面 + 复制返回文本比对 |
| P0-04 ipdb | `223.5.5.5` 五段且中文；`2400:3200::1`；开 GeoLite2 查 `81.2.69.142`（英文、`isp` 空）并关闭回单源；查 `175.16.199.1`（CN 分支，中文五段）；查 `2001:250::1`（IPv6 双源）；`10.1.1.1` 全空且未收录；非法 IP 可读错误含入参；区块标注「数据随包」 | 页面 + `curl /ipdb/search` |
| P0-05 captcha 集群 | 切换成功且 `storeMode=cluster`；通过 + 二次失败；页面标注 aifei-cache 版本与 caffeine 前提；重启后回到 local | 页面 + `/captcha/mode` |
| P0-06 xdb 随包 | 干净环境 v4 / v6 均命中；`jar tf` 含两份 xdb；许可页四要点 | jar 清点 + `/ipdb/state` SHA + 许可页 |
| P0-07 mmdb 随包 | 开开关查 `81.2.69.142` 有 GeoLite2 结果（GB/England/London）；开开关查 `175.16.199.1` 返回中文五段且不抛异常（CN→xdb 二次查询分支）；开开关查 `2001:250::1` 成功返回；`demo.mmdb.path` 存在且 README 说明；页面 / 许可显著标注「样本 / 测试数据」；署名句逐字 | 页面 + `curl` + `grep` 比对署名句（含句点） |
| P0-08 许可页 | 四部分齐全；署名句逐字（`findstr` 比对）；xdb 版权 / 不保证更新 / 不主张权利；离线可读、链接为文本 | 页面 + 源码 grep |
| P0-09 信封与错误 | 任一动作抓包 HTTP 200 + `{code,msg,data}`；三类业务失败 `code!=0` 且中文；停服后页面提示连接失败、其余区块可浏览 | DevTools + `curl -i` |
| P0-10 端口 / 离线 | `netstat` 仅 127.0.0.1:18200；资源全本地（无 `src/href` 外链）；断网全流程；无 Redis / DB / 账号 / 密钥 | `netstat` + 源码 grep + 断网实操 |
| P0-11 标识 / 版本 / 密钥 | 页面与 README 标注示例工程不发布、版本 `1.0.0-SNAPSHOT`；全仓 grep 无真实密钥（只允许 `demo-secret` 等）；根 modules 含 demo 且 pom 有 `maven.deploy.skip` | grep + pom 检查 |

### 8.2 可执行验证命令

```bat
:: 0) 前置：本地仓库装入被依赖 SNAPSHOT
cd aifei-tools && mvn -q -DskipTests install && cd ..
cd aifei-cache && mvn -q -DskipTests install && cd ..

:: 1) 构建 + 字节码版本
cd aifei-tools-demo
mvn -q -DskipTests clean package
javap -verbose target/classes/cn/hg/aifei/tools/demo/service/IpDemoService.class | findstr "major version"
:: 期望 major version: 52

:: 2) 数据文件确实在包里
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

:: 4b) GeoLite2 双源与 CN 分支
curl -s -X POST -H "Content-Type: application/json" --data "{\"enabled\":true}" http://localhost:18200/tools/demo/ipdb/geoip
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=81.2.69.142"
:: 期望 GB / England / London，isp 为空串
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=175.16.199.1"
:: 期望中文五段（GeoLite2 命中 CN 后回查 xdb）
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=2001:250::1"
:: 期望成功返回五段（IPv6 双源）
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

- 零外网：① 页面所有 `src` / `href` 属性均为相对路径（许可页链接只作文本展示，不用 `<a href>`）；② Network 面板所有请求 host 为 `localhost:18200`；③ 断开网络后逐项走完十入口；④ 代码无 `URL` / `Socket` / HTTP 客户端；⑤ IP 入参先做字面量校验，避免 ip2region 宽松解析触发 DNS。
- 数据来自 classpath：① `jar tf` 三个条目存在；② `/ipdb/state` 的 `origin` 以 `classpath:` 开头；③ `/ipdb/state` 的 SHA 与 `jar xf` 出的文件 SHA 相同；④ 在本地不放 xdb / mmdb 的干净机器或容器重启后仍可用；⑤ 源码无写死的绝对路径（`findstr /s "C:\\" src\main\java` 无输出）。
- 测试样本判定：`/ipdb/state` 的 `mmdb.testSample=true` 且 `bundled=true`；页面与许可页均有「样本 / 测试数据，非完整 GeoLite2-City」字样。

### 8.4 关键回归点

1. 切换 GeoLite2 后连续查询 20 次 v4 / v6 混合样本，结果稳定、无「session is closed」；
2. 切换到集群后，单机区块仍生成 / 校验成功（说明全局生效），页面两处都显示「集群」；
3. 重启后 `captcha/mode=local`、`ipdb/state.geoIpEnabled=false`（进程状态不持久）；
4. 临时目录删除失败不影响下一次启动（目录名唯一）。

## 极简设计取舍

- 示例工程不改 `aifei-tools`、不新增公共类型：一个工具一个 Service，直接调用对应子包的 `Util` / `Kit`。
- 十个入口走同一响应信封 `{ code, msg, data }` 与 HTTP 恒 200；二进制图片以 Base64 放 `data`，Handler 只保留 JSON / HTML 两种输出，不引入流式分支。
- 数据文件随 JAR 打包、运行期复制到临时目录后交给 `IpSearcher`，不要求机器上的外部绝对路径，也不联网下载。
- 单页菜单 + 本地 Vue 全局构建 + 原生 `fetch`，无构建工具、零 CDN；不以 demo 需要为由抽象前端组件库。
- 只为演示保留必要代码（来源与许可页、集群验证码存储演示）；其余逻辑能复用库或 JDK 的绝不重写。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
