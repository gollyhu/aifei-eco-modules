# aifei-tools-demo

> **示例工程，不发布** · 版本 `1.0.0-SNAPSHOT`
> 定位：`io.github.gollyhu:aifei-tools:1.0.0-SNAPSHOT` 的离线演示站。**不发布到 Maven Central**。

在浏览器里用一个单页站点，把 `aifei-tools` 的**九个工具**跑通「真实输入 → 真实后端 → 真实输出」的闭环：

- **零依赖组（7 入口）**：`mask` 脱敏、`captcha` 验证码（单机）、`kdf` 密钥派生、`crypto` 摘要与消息认证码、`random` 安全随机、`xml` 安全解析与转义、`codec` gzip 解压；
- **可选内核组（3 入口）**：`qr` 二维码（ZXing core）、`ipdb` IP 归属地（ip2region xdb + 可选 GeoLite2 mmdb）、`captcha` 验证码（集群存储，`aifei-cache`）。

> **九工具、十入口**：`captcha` 是同一工具的两个形态，不是第十个工具；菜单另有 1 个「数据来源与许可」入口。

技术栈：Java 8（class major 52）+ Maven + Undertow + Aifei（Just Service + HIO）+ 本地 Vue 3.5.44 全局构建 + 原生 `fetch`；**无前端构建工具、零 CDN、零外网、零外部服务**。

---

## 1. 前置：安装被依赖的 SNAPSHOT

Demo 不在本仓库之外分发，首次构建前需把根 BOM 与被演示模块装入本地仓库：

```bat
cd <仓库根>
mvn -N install
mvn -q -DskipTests -f aifei-tools/pom.xml install
mvn -q -DskipTests -f aifei-cache/pom.xml install
```

## 2. 构建

```bat
cd aifei-tools-demo
mvn -q -DskipTests clean package
```

- 产物：`target/aifei-tools-demo-1.0.0-SNAPSHOT.jar`；
- 字节码：`javap -verbose target/classes/cn/hg/aifei/tools/demo/service/IpDemoService.class | findstr "major version"` → `major version: 52`；
- 数据文件：`jar tf target/aifei-tools-demo-1.0.0-SNAPSHOT.jar | findstr /i "ipdb/"` → 4 条（两份 xdb + 一份 mmdb + CHECKSUMS.txt）；
- 构建期**不下载任何数据**；`src/main/resources/ipdb/*` 是仓库内容，`mvn package` 只做资源拷贝。

## 3. 启动与停止

```bat
start-demo.bat   :: 编译 + classpath + java -Dundertow.port=18200 -Dundertow.host=127.0.0.1，Windows
stop-demo.bat    :: 按 18200 结束监听进程，Windows
```

```bash
./start-demo.sh   # 同上，Linux / macOS
./stop-demo.sh    # 同上，Linux / macOS
```

- 访问：<http://localhost:18200/>——根路径返回 200 跳转页（meta refresh），自动进入 `/tools/demo/page`；直达地址 <http://localhost:18200/tools/demo/page>；
- 仅监听回环 `127.0.0.1:18200`；`netstat -ano | findstr :18200` 应只见 `127.0.0.1:18200 LISTENING`；
- 若端口被占用，先执行 `stop-demo.bat`（Windows）/ `stop-demo.sh`（Linux、macOS）；若构建失败，先完成第 1 节的前置 install。

## 4. 端点总表

所有端点前缀 `/tools/demo`；统一信封 `{ code, msg, data }`，**HTTP 恒 200**，`code == 0` 为成功。

命名说明：`support/IpGeoKit` 为有状态门面（`IpSearcher` 会话生命周期与 GeoLite2 开关），`CaptchaModeHolder` / `DemoDataFiles` 同属有状态镜像；`DemoAppConfig.version()` 直接读取包实现版本，无缓存的运行态参数镜像，故不单设 `DemoRuntimeConfig`。

| # | 方法 | 路径 | 作用 |
|---|---|---|---|
| 1 | GET | `/` | 跳转页 `/demo/redirect.html` |
| 2 | GET | `/tools/demo/page` | 演示单页（`MetaDemoService.page()`；主页面承载类保留 `MetaDemoService`，为示例工程命名例外） |
| 3 | GET | `/tools/demo/meta` | 版本 / 端口 / 示例工程标识 |
| 4 | GET | `/tools/demo/mask/apply?rule=&value=` | 按规则脱敏 |
| 5 | GET | `/tools/demo/mask/rules` | 内置规则名列表 |
| 6 | GET | `/tools/demo/kdf/hkdf` | HKDF 派生 |
| 7 | GET | `/tools/demo/kdf/pbkdf2` | PBKDF2 派生 |
| 8 | GET | `/tools/demo/kdf/hmac` | HMAC 派生 |
| 9 | GET | `/tools/demo/crypto/digest` | SHA-1 + HMAC-SHA256 |
| 10 | GET | `/tools/demo/crypto/compare` | 常量时间比较 |
| 11 | GET | `/tools/demo/random/string?length=` | 指定长度随机串 |
| 12 | GET | `/tools/demo/random/token` | 43 字符 Base64URL token |
| 13 | POST | `/tools/demo/xml/parse` | 安全解析（保序字段表） |
| 14 | GET | `/tools/demo/xml/escape?text=` | 五实体转义 |
| 15 | GET | `/tools/demo/codec/gzip?text=` | 生成演示 gzip（JDK） |
| 16 | POST | `/tools/demo/codec/gunzip` | gzip 解压 |
| 17 | GET | `/tools/demo/captcha/generate?type=` | 生成验证码 |
| 18 | POST | `/tools/demo/captcha/verify` | 校验（一次性消费） |
| 19 | GET | `/tools/demo/captcha/mode` | 当前存储模式 |
| 20 | POST | `/tools/demo/captcha/cluster/enable` | 切换到集群存储（**不可逆**） |
| 21 | POST | `/tools/demo/qr/encode` | 文本 → PNG |
| 22 | POST | `/tools/demo/qr/decode` | PNG(BASE64) → 文本 |
| 23 | GET | `/tools/demo/ipdb/state` | 数据文件指纹 + 开关状态 |
| 24 | GET | `/tools/demo/ipdb/search?ip=` | 五段归属地 |
| 25 | POST | `/tools/demo/ipdb/geoip` | GeoLite2 开关（重开会话） |

错误码：`0` OK · `10001` 参数非法 · `10004` 路由未命中 · `20000` 服务端错误 · `90000` 工具业务失败 · `90001` 能力不可用。所有 `msg` 为可读中文，不含绝对路径 / 栈 / 类名。

### 4.1 抽查命令

```bat
curl -s "http://localhost:18200/tools/demo/meta"
curl -s "http://localhost:18200/tools/demo/mask/apply?rule=phone&value=13800138000"
curl -s "http://localhost:18200/tools/demo/ipdb/state"
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=81.2.69.142"
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=999.1.1.1"
curl -s -X POST -H "Content-Type: application/json" --data "{\"enabled\":true}" http://localhost:18200/tools/demo/ipdb/geoip
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=175.16.199.1"
curl -s "http://localhost:18200/tools/demo/ipdb/search?ip=2001:250::1"
```

## 5. 数据文件、来源与许可

数据文件随 Demo 打包在 `src/main/resources/ipdb/`，运行期从 classpath 复制到临时目录后再交给 `IpSearcher`，**不依赖机器上的外部路径，也不在运行期联网**。合计 **48,424,179 B ≈ 48.42 MB（约 46.2 MiB）**。

| 文件 | 字节数 | SHA-256 | 来源 | 许可 |
|---|---:|---|---|---|
| `ip2region_v4.xdb` | 11,123,858 | `a29fb3e8b204dfdf45b9bc082e12845b5eaac18cd467849d2888baa9fde383c8` | ip2region 官方 maker 产物 | 数据版权归数据提供方；代码 `Apache-2.0 OR MIT` |
| `ip2region_v6.xdb` | 37,283,761 | `1f0be1ffbbc3e4eeef10f354e01355f22f57ec649a496a17fd602539f3d384c1` | 同上 | 同上 |
| `GeoLite2-City-Test.mmdb` | 16,560 | `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f` | MaxMind-DB 仓库 `test-data` | `CC BY-SA 4.0` + GeoLite2 EULA；**样本/测试数据，非完整 GeoLite2-City** |

启动时会对落盘副本复算 SHA-256，与 `ipdb/CHECKSUMS.txt` 比对；不符只在 `/ipdb/state.checksumWarning` 提示，仍尝试打开。

### 5.1 许可要点（与页面 `sec-license` 一致）

**xdb**：来源为 ip2region 官方 <https://github.com/lionsoul2014/ip2region>；代码许可 `Apache-2.0 OR MIT`；数据版权归数据提供方所有；上游不保证更新频率与准确性；本 Demo 仅作演示，不构成对数据的任何权利主张。

**mmdb**：数据为 MaxMind GeoLite2-City；许可 `CC BY-SA 4.0`，并遵循 GeoLite2 EULA；随包文件为 MaxMind 官方测试样本（`GeoLite2-City-Test.mmdb`），**非完整 GeoLite2-City**，仅供演示。逐字署名：

```text
This product includes GeoLite2 Data created by MaxMind, available from https://www.maxmind.com.
```

**代码内核**：`ip2region：Apache-2.0 OR MIT`、`maxmind-db：Apache-2.0`、`ZXing core：Apache-2.0`。

**无商业组件**：本 Demo 不含 GeoIP2 商业组件、商业数据、账号或下载密钥。

### 5.2 替换为完整 GeoLite2-City（可选）

`app-config.txt`：

```properties
demo.mmdb.path = D:/data/GeoLite2-City.mmdb
```

- 留空 = 使用随包测试样本（`bundled=true`、`testSample=true`）；
- 非空但不可读 = `/ipdb/state.ready=false`，查询返回 `90001`，**不回退**随包样本（避免「配了却没用」的静默）；
- 相对路径按进程工作目录解析（启动脚本已 `cd /d "%~dp0"`）。

## 6. ipdb 默认样本

| 样本 IP | 期望 |
|---|---|
| `81.2.69.142` | 开 GeoLite2 后为 `GB` / England / London（英文、`isp` 空串） |
| `175.16.199.1` | 开 GeoLite2 后 GeoLite2 命中 `CN`，二次查 xdb，返回中文五段（CN 分支） |
| `2001:250::1` | 开 GeoLite2 后 IPv6 双源（CN 后二次查 xdb） |
| `223.5.5.5` / `2400:3200::1` | 单源 xdb 样本（不要混作 GeoLite2 CN 分支证据） |
| `10.1.1.1` | 五段空串 + `matched=false`（未收录） |
| `999.1.1.1` | `10001`：`IP 文本非法："999.1.1.1"（仅支持 IPv4/IPv6 字面量）` |

IP 先做**字面量校验**（IPv4 四段 0..255；IPv6 含 `:` 且仅 `[0-9a-fA-F:.]`），避免 ip2region 宽松解析把 hostname 当 IP 触发 DNS（零外网前提）。

## 7. 验证码集群存储（不可逆）

- `CaptchaKit.enableClusterStore()` 是**单向**切换：模块没有 disable，也没有模式查询 API；`CaptchaModeHolder` 只是 Demo 侧镜像。
- **切换后本进程所有验证码均走集群存储，恢复单机需重启 Demo**；页面与 `note` 均固定提示。
- 切换成功后旧 token 存在旧存储，校验必然失败（不做迁移）；页面会清空 token 与图片并提示重新生成。
- 本 Demo 用 `aifei-cache 1.2.0-SNAPSHOT` 的进程内 `caffeine` 后端模拟共享缓存；**真实多实例需换 Redis 后端，不在本期**。
- **验收顺序固定：先验单机全部用例，再切集群**；每次验收前 `stop-demo.*` → `start-demo.*`（Windows 用 `.bat`，Linux / macOS 用 `.sh`），让进程状态干净（captcha 模式与 GeoIp 开关都不持久化）。

## 8. 零外网判定

1. 页面所有 `src` / `href` 均为相对路径或内部锚点；许可页上游链接只作纯文本展示（不产生外链请求）；
2. Network 面板所有请求 host 均为 `localhost:18200`；
3. 断开网络后十个入口全部可用（ipdb 为纯离线查询）；
4. 源码无 `java.net.URL` / `HttpURLConnection` / HTTP 客户端；
5. 运行期不要求 Redis / 数据库 / 消息队列 / 账号 / 密钥。

## 9. 已知限制

- 随包 mmdb 只有测试网段覆盖，样本之外的境外 IP 可能回退到 xdb（只断言「不抛异常」，不断言来源）；
- `ipdb` 固定使用 `VECTOR_INDEX` 模式（`/ipdb/state.mode` 可见）；三模式切换属 P1，本期不做；
- 菜单与页面为单文件、无构建工具，后续增删工具需同时改 HTML / JS / CSS；
- 数据文件约 48 MB，clone 与 `mvn package` 的资源拷贝会变慢（构建期不下载）；
- Windows 下 mmdb 内存映射未释放时临时目录可能删不掉；目录名唯一，删除失败仅记日志，不影响下次启动。

## 10. 目录结构

```text
aifei-tools-demo/
├── pom.xml
├── start-demo.bat / start-demo.sh / stop-demo.bat / stop-demo.sh
├── docs/{prd.md, design.md}
└── src/main/
    ├── java/
    │   ├── cn/aifei/eco/arch/        # HIO 架构件（In/Out/Dispatcher/Handler/TargetFactory）
    │   └── cn/hg/aifei/tools/demo/
    │       ├── DemoApp.java / DemoAppConfig.java
    │       ├── console/     # 零日志绑定（ConsoleLogFactory）
    │       ├── service/     # 一工具一 Service（10 个）
    │       └── support/     # DemoDataFiles / IpGeoKit / CaptchaModeHolder
    ├── resources/
    │   ├── app-config.txt
    │   └── ipdb/{ip2region_v4.xdb, ip2region_v6.xdb, GeoLite2-City-Test.mmdb, CHECKSUMS.txt}
    └── webapp/
        ├── view/tools/index.html
        ├── view/demo/redirect.html
        └── assets/{css/tools-demo.css, js/tools-demo.js, lib/vue.global.prod.js}
```

## 极简设计

- **九个工具十个入口**：每个工具一个 Service + 一个页面区块，只调用对应子包的 `Util` / `Kit` 公共 API，不改 `aifei-tools`，不为 demo 向库加 API。
- **数据随包、运行期离线**：ip2region xdb 与 GeoLite2 mmdb 随 JAR 打包，运行期复制到临时目录使用；不联网下载、不要求外部服务。
- **统一响应形态**：全部端点走统一信封 `{ code, msg, data }`、HTTP 恒 200；图片类结果以 Base64 放入 `data`，Handler 只处理 JSON / HTML 两种输出。
- **零构建前端**：单页 Enjoy 模板 + 本地 Vue 全局构建 + 原生 `fetch`，无构建工具、零 CDN。
- **只为演示写必要代码**：数据来源与许可页、验证码集群存储演示等只为页面可核而存在，不造通用框架。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
