# aifei-tools-demo 测试报告（验收与回归）

> 执行人：策市袁（QA） · 执行日期：2026-12-03
> 被测版本：`1.0.0-SNAPSHOT` · 端口：`127.0.0.1:18200`
> 测试方式：**真实构建 + 真实进程 + 真实 HTTP 调用 + 无头 Edge 渲染 DOM/CDP 交互**；未修改任何产品源码。

## 一、结论

**通过（PASS）**：11 条 P0 全部有已执行用例并实测通过；构建成功；`aifei-tools` 既有测试回归无失败。
无产品源码缺陷，无需退回开发。存在若干环境/范围类遗留风险，见第五节。

## 二、用例统计

| 指标 | 数量 |
|---|---:|
| 用例总数 | 90 |
| 通过 | 90 |
| 失败 | 0 |
| 跳过 | 0 |

补充：
- `aifei-tools` 回归：**268** 个测试，失败 **0**、错误 **0**、跳过 **2**。
- 测试脚本自身修正 2 次（gunzip 请求路径写错、ipdb 页面元素选择器误选复选框），修正后重跑通过；**非产品缺陷**。

## 三、环境与构建证据

| 项 | 实测结果 |
|---|---|
| 构建 | `mvn -q -DskipTests clean package` → 退出码 0；产物 `target/aifei-tools-demo-1.0.0-SNAPSHOT.jar`（11,864,019 B） |
| 字节码 | `javap -verbose .../IpDemoService.class` → `major version: 52`（Java 8 兼容） |
| JAR 数据 | `jar tf` 含 `ipdb/ip2region_v4.xdb`、`ipdb/ip2region_v6.xdb`、`ipdb/GeoLite2-City-Test.mmdb`、`ipdb/CHECKSUMS.txt` |
| JAR 内 SHA-256 | v4 `a29fb3e8…83c8`、v6 `1f0be1ff…84c1`、mmdb `8b6b4983…506f`（与 `CHECKSUMS.txt`、`/ipdb/state` 三方一致） |
| 运行 JDK | 测试机 JDK 21.0.11；class major 52 已确认，可运行于 Java 8（实际 Java 8 运行时未单独复跑，见风险 R-3） |
| 监听 | `Get-NetTCPConnection -LocalPort 18200` → 仅 `127.0.0.1:18200 Listen` |
| 进程 | 单进程；`cache.type=caffeine`，无 Redis/数据库/账号/密钥 |

## 四、P0 验收映射与结果

> 证据均为本次实测输出摘要；完整响应见下方「关键证据」。

### P0-01 左侧固定菜单（7 例，全部通过）

| 用例 | 验证点 | 实测 |
|---|---|---|
| TC-01-01 | 桌面视口菜单固定 + 两分组 | CDP 1400×900：`.tools-nav` computed `position=fixed`；分组标题「零依赖」「可选内核」各 1；条目 7 + 3 |
| TC-01-02 | 底部许可独立且可见 | `.nav-footer` 位于分组之外；文本「数据来源与许可」；1400×900 与 1400×380 下均 `footerVisible=true` |
| TC-01-03 | 点击 ipdb 高亮唯一 | 点击后 `.is-active` 文本=`IP 归属地 ipdb`，计数=1 |
| TC-01-04 | 滚动联动 | 手动滚到 `sec-mask`，`.is-active` 自动变 `脱敏 mask`，计数=1 |
| TC-01-05 | 许可条目点击/滚动 | 滚动至 `sec-license`，高亮=`数据来源与许可` |
| TC-01-06 | 窗口高度不足时内部滚动 | 1400×380：`.nav-groups` `overflow-y=auto`，footer 仍可见 |
| TC-01-07 | hash 深链（P1 加分） | `#ipdb`/`#sec-license`/`#sec-qr` 初始高亮分别正确且唯一 |

### P0-02 零依赖七工具（25 例，全部通过）

| 用例 | 验证点 | 实测摘要 |
|---|---|---|
| TC-02-01/02 | mask 两默认值 | `13800138000→138****8000`；`192.168.2.1→192.*.*.*`（浏览器 UI 同值回显） |
| TC-02-03/04 | mask 规则 | `rules` 返回 9 项；非法规则 → `10001 参数非法：rule=nope` |
| TC-02-05 | captcha 生成 | 返回 `token`(43)、`imageBase64`(PNG, 771 B)、`expireAt`、`ttlSeconds`、`storeMode=local` |
| TC-02-06 | captcha 正确 | `{code:0, data:{passed:true, storeMode:"local"}}` |
| TC-02-07 | captcha 二次 | 同 token 再校验 → `90000` 可读失败 |
| TC-02-08 | captcha 错误 | 错误答案 → `90000`；空 token → `10001` |
| TC-02-09/10/11 | kdf 三算法 | HKDF 32→64 hex、PBKDF2 32→64 hex、HMAC 64→128 hex，三者互异 |
| TC-02-12 | kdf 可复现 | HKDF 同参两次 `keyHex` 完全一致 |
| TC-02-13 | crypto SHA-1 | 40 位小写 hex `e8f868e9…abbe` |
| TC-02-14 | crypto HMAC | 标准 Base64 `8TFjt8gt…Bvw=` |
| TC-02-15 | crypto compare | 相同→`equal:true`；不同→`equal:false` |
| TC-02-16/17/18 | random | 16 位 `A-Za-z0-9` 且两次不同；token 43 字符无 `=` 且两次不同；`length=-1`→`10001` |
| TC-02-19/20 | xml | 合法 XML 返回保序 `fields=[item,qty]`；五实体转义 `&amp;&lt;&gt;&quot;&apos;` |
| TC-02-21 | xml XXE | DOCTYPE/外部实体 → `10001`「已禁用 DOCTYPE 与外部实体」，不展开、非 500 |
| TC-02-22/23 | codec | gzip→gunzip 往返 `aifei-tools gzip demo 中文` 逐字一致；非法字节 → `10001` |
| TC-02-24 | 前端真实回显 | 浏览器点「手机号/IP 示例」结果来自后端；captcha `<img src="data:image/png;base64,…">`、token 43 |

### P0-03 qr（5 例，全部通过）

TC-03-01 英文 `https://example.com/order/12345` 编码，回显 `size=300/margin=4/ecc=M`、PNG 7651 B；
TC-03-02 解码逐字一致；TC-03-03 中文「订单 12345 已发货」往返一致；
TC-03-04 非法图片字节 → `10001 二维码解码失败…`；TC-03-05 非法 ecc → `10001`。

### P0-04 / P0-06 / P0-07 ipdb 双源与随包数据（13 例，全部通过）

| 用例 | 输入 | 实测 |
|---|---|---|
| TC-04-01 | `223.5.5.5` | 中国/浙江省/杭州市/阿里/CN，`matched=true` |
| TC-04-02 | `2400:3200::1` | 中国/浙江省/杭州市/阿里/CN，`matched=true` |
| TC-04-03 | `10.1.1.1` | 五段均空串，`matched=false`，非 null 非报错 |
| TC-04-04 | `999.1.1.1` | `10001 IP 文本非法："999.1.1.1"（仅支持 IPv4/IPv6 字面量）` |
| TC-04-05 | `example.com` | `10001` 且含原入参（先字面量校验，未触发 DNS） |
| TC-04-06 | 开 GeoLite2 | `{geoIpEnabled:true, bundled:true, testSample:true}` |
| TC-04-07 | `81.2.69.142` | United Kingdom/England/London/`isp=""`/GB |
| TC-04-08 | `175.16.199.1` | 中国/吉林省/吉林市/联通/CN（CN→xdb 二次查询分支） |
| TC-04-09 | `2001:250::1` | 中国/北京市/北京市/中国教育网/CN |
| TC-04-10 | `223.5.5.5`（开关开） | 中文五段，不抛异常 |
| TC-04-11 | 关闭开关回单源 | `geoIpEnabled=false`；`81.2.69.142` 返回变化（city 空），证明回到单源 |
| TC-04-12 | `POST /ipdb/geoip` 缺参 | `10001 参数缺失或为空：enabled` |
| TC-04-13 | `/ipdb/state` | `ready=true`、`origin=classpath:ipdb/GeoLite2-City-Test.mmdb`、`bundled=true`、`testSample=true`、三份 SHA 与文件/JAR 一致 |
| TC-04-14 | jar 清点 | 两份 xdb + mmdb + CHECKSUMS 均在包内；mmdb 16,560 B |
| TC-04-15 | 并发回归 | 开 GeoLite2 后 20 次混合 v4/v6 并发查询：20/20 `code=0`，无 closed/异常 |
| TC-04-16 | 页面标注 | 区块含「数据文件随 Demo 打包，无需自备」「mmdb 为样本/测试数据」 |

### P0-05 captcha 集群存储（8 例，全部通过）

TC-05-01 `POST /captcha/cluster/enable` → `storeMode=cluster`；TC-05-02 重复 enable 幂等成功；
TC-05-03 `/captcha/mode` → `cluster=true, cacheType=caffeine, cacheVersion=1.2.0-SNAPSHOT, irreversible=true`；
TC-05-04 切换前本地 token 再校验 → `90000` 失败（旧存储未迁移）；
TC-05-05 集群下重新生成（ARITHMETIC `5-4`）→ 答案 `1` 校验通过；
TC-05-06 同 token 二次 → `90000`；TC-05-07 集群下错误答案 → `90000`；
TC-05-08 重启进程 → `storeMode=local`、`cluster=false`（不可逆语义成立）。
页面文案含「依赖 aifei-cache 1.2.0-SNAPSHOT」「进程内 caffeine 模拟共享缓存，不接外部 Redis/数据库」。

### P0-08 许可页（5 例，全部通过）

TC-08-01 四部分齐全（浏览器实测 `#sec-license .license-block` 计数=4）；
TC-08-02 署名句逐字：`grep -cF` 命中 1 次，含结尾句点 `This product includes GeoLite2 Data created by MaxMind, available from https://www.maxmind.com.`；
TC-08-03 xdb 来源/`Apache-2.0 OR MIT`/数据版权归数据提供方/上游不保证更新/不主张权利；
TC-08-04 内核许可 ip2region、maxmind-db、ZXing core 齐全；无 GeoIP2 商业组件/账号/密钥声明；
TC-08-05 离线可读：链接仅纯文本，浏览器统计外链资源标签数=0。

### P0-09 统一信封与可读错误（5 例，全部通过）

TC-09-01 成功响应 `{code:0,msg:"OK",data:{…}}`，字段名无 `message`；
TC-09-02 业务失败 HTTP 恒 200、`code!=0`、`msg` 中文（如 `10001`、`90000`）；
TC-09-03 未知路径 `GET /tools/demo/nope` → HTTP 200 + `10004 资源不存在…`；
TC-09-04 页面就地展示错误：ipdb 非法输入时 `.alert-bar` 显示可读中文，不白屏、无 alert；
TC-09-05 所有 `msg` 未见裸栈/绝对路径；前端网络失败文案固定「服务未启动或连接失败（请确认 18200 端口已启动）」。

### P0-10 端口 / 零外网 / 零 CDN（5 例，全部通过）

TC-10-01 仅 `127.0.0.1:18200` 监听；
TC-10-02 页面 `src/href` 外链标签数=0，CSS 无 `url()/@import`，JS `fetch` 全部相对 `/tools/demo`；
TC-10-03 静态资源 `/assets/css`、`/assets/js`、`/assets/lib/vue.global.prod.js` 均 HTTP 200 本地提供；
TC-10-04 Java 源码无 `java.net.URL`/`HttpURLConnection`/`Socket`/HttpClient；
TC-10-05 根路径 `/` 返回 200 跳转页（meta refresh→`/tools/demo/page`）；运行期仅 caffeine，无外部服务。

### P0-11 示例标识 / 版本 / 密钥纪律（5 例，全部通过）

TC-11-01 页面标题/顶部/页脚与 README 均含「示例工程，不发布」；版本 `1.0.0-SNAPSHOT`（`/meta` 同）；
TC-11-02 源码检索无真实密钥/账号/token，演示值仅 `demo-secret`/`demo-ikm` 等；
TC-11-03 根 `pom.xml` `<modules>` 已登记 `aifei-tools-demo`（紧随 `aifei-tools`）；
TC-11-04 Demo `pom.xml` 含 `maven.deploy.skip=true` 且 `maven-deploy-plugin skip=true`，无 Central 发布配置；
TC-11-05 class major 52。

## 五、关键证据（原始输出摘录）

```text
GET /tools/demo/mask/apply?rule=phone&value=13800138000
{"code":0,"data":{"rule":"phone","input":"13800138000","output":"138****8000"},"msg":"OK"}
GET /tools/demo/mask/apply?rule=ip&value=192.168.2.1
{"code":0,"data":{"rule":"ip","input":"192.168.2.1","output":"192.*.*.*"},"msg":"OK"}

GET /tools/demo/crypto/digest
{"code":0,"data":{"text":"aifei-tools demo","key":"demo-secret",
 "sha1Hex":"e8f868e912af1732786c21195565a26344a6abbe",
 "sha1Base64":"6Pho6RKvFzJ4bCEZVWWiY0Smq74=",
 "hmacSha256":"8TFjt8gtcPkHboc28Na53N4/YKx6jUWcWP2AbzLbBvw="},"msg":"OK"}

GET /tools/demo/ipdb/state
{"code":0,"data":{"ready":true,"origin":"classpath:ipdb/GeoLite2-City-Test.mmdb",
 "geoIpEnabled":false,"mode":"VECTOR_INDEX",
 "v4":{"name":"ip2region_v4.xdb","bytes":11123858,"sha256":"a29fb3e8…83c8"},
 "v6":{"name":"ip2region_v6.xdb","bytes":37283761,"sha256":"1f0be1ff…84c1"},
 "mmdb":{"name":"GeoLite2-City-Test.mmdb","bytes":16560,"sha256":"8b6b4983…506f",
         "bundled":true,"testSample":true,
         "sourceUrl":"https://github.com/maxmind/MaxMind-DB/tree/main/test-data"}}, "msg":"OK"}

POST /tools/demo/ipdb/geoip {"enabled":true} → geoIpEnabled:true
GET /tools/demo/ipdb/search?ip=81.2.69.142
{"code":0,"data":{"country":"United Kingdom","province":"England","city":"London","isp":"","isoCode":"GB","matched":true},"msg":"OK"}
GET /tools/demo/ipdb/search?ip=175.16.199.1
{"code":0,"data":{"country":"中国","province":"吉林省","city":"吉林市","isp":"联通","isoCode":"CN","matched":true},"msg":"OK"}

GET /tools/demo/ipdb/search?ip=999.1.1.1
{"code":10001,"data":{},"msg":"IP 文本非法：\"999.1.1.1\"（仅支持 IPv4/IPv6 字面量）"}

GET /tools/demo/nope  → HTTP/1.1 200 OK
{"code":10004,"data":{},"msg":"资源不存在：/tools/demo/nope"}
```

无头 Edge（1400×900）CDP 实测：

```text
navPosition = fixed
navLinks = 11（零依赖 7 + 可选内核 3 + 许可 1）
initialActive = 脱敏 mask        activeCount = 1
click #sec-ipdb → active = IP 归属地 ipdb, count = 1
scroll to sec-mask → active = 脱敏 mask, count = 1
scroll to sec-license → active = 数据来源与许可
licenseFourBlocks = 4   licenseHasSignature = true
externalResourceTags = 0   metaChip = 服务已连通
1400×380: navPos=fixed, nav-groups overflow-y=auto, licenseFooterVisible=true
```

## 六、失败明细

| # | 用例 | 现象 | 判定 | 处理 |
|---|---|---|---|---|
| 1 | 初版 gunzip 调用 | 返回 `10004` | 测试自身写错（URL 少了 `/codec`） | 修正请求后往返通过 |
| 2 | 初版 ipdb UI 错误用例 | 错误栏为空 | 测试自身写错（选中了复选框而非文本框） | 改用「非法 999.1.1.1」示例按钮后正确显示错误 |

**无产品源码缺陷，无需退回开发。**

## 七、遗留风险与建议

| # | 风险 / 限制 | 影响 | 建议 |
|---|---|---|---|
| R-1 | 未真实断网，仅以「0 外链标签 + 无网络 API + 全部相对请求」证明零外网 | 极低 | 可选：在断网容器复跑十入口 |
| R-2 | 浏览器仅在无头 Edge（Chromium）验证，Firefox/Safari 未实测 | 中 | 发布前补 Firefox 冒烟（Modern 浏览器承诺） |
| R-3 | 测试运行于 JDK 21；仅以 class major 52 证明 Java 8 兼容 | 低 | 可选：用 JDK 8 实跑 `start-demo.bat` 做一次冒烟 |
| R-4 | 随包 mmdb 为测试样本，仅覆盖有限网段；样本外不断言来源 | 低（设计已声明） | 保持 README/许可页标注，勿在样本外做来源断言 |
| R-5 | 移动端 `≤720px` 菜单转为 `static`（响应式设计） | 无（P0 面向桌面） | 如要求移动端固定侧栏，需另行设计 |
| R-6 | captcha 正确答案依赖图片识别（本次用同名库模板/算术题人工读取） | 低 | 自动化回归可固定 ARITHMETIC 类型以便读取 |

## 八、启动与清理（复现方式）

```bat
:: 前置（首次）：仓库根执行
mvn -N install
mvn -q -DskipTests -f aifei-tools/pom.xml install
mvn -q -DskipTests -f aifei-cache/pom.xml install

:: 构建
cd aifei-tools-demo
mvn -q -DskipTests clean package

:: 启动（阻塞进程，另开窗口）
start-demo.bat
:: 就绪探测
curl --retry 30 --retry-connrefused --retry-delay 1 http://localhost:18200/tools/demo/meta

:: 收尾
stop-demo.bat
```

本次 QA 为便于脚本化，等价使用：
`java -Dundertow.port=18200 -Dundertow.host=127.0.0.1 -cp "target/classes;<cp.txt>" cn.hg.aifei.tools.demo.DemoApp`
并以 `Get-NetTCPConnection -LocalPort 18200` 定位 PID 后 `Stop-Process` 收尾，效果与 `stop-demo.bat` 一致。

> 测试脚本与截图/临时文件位于 `C:\tmp\qa`（未纳入仓库）；本报告为唯一交付文档。
