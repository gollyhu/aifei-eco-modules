# aifei-tools-demo 实现报告（T01–T11）

> 结论：**IS_PASS: YES**（全局一致性自审通过；构建、数据指纹、启动冒烟均通过）
> 实现者：寇戴码 · 日期：2026-12-03

> 说明：本文件为过程文档，不计入设计 §2 的 41 个实现文件。

---

## 1. 交付清单

共 **41** 个文件（40 新建 + 1 修改），与设计 §2 逐项一致。

### 1.1 修改（1）

- `pom.xml`：仅 `<modules>` 追加 `<module>aifei-tools-demo</module>`（`git diff` 确认仅 1 行，未改 dependencyManagement / 属性）。

### 1.2 新建（40，均位于 `aifei-tools-demo/`）

- 构建与文档：`pom.xml`、`README.md`、`start-demo.bat`、`stop-demo.bat`
- 入口：`DemoApp.java`、`DemoAppConfig.java`
- `arch/`（8）：`In`、`InParser`、`Out`、`OutCode`、`ContentType`、`IoDispatcher`、`IoHandler`、`TargetFactory`
- `console/`（2）：`ConsoleLog`、`ConsoleLogFactory`
- `service/`（11）：`RootPageService`、`MetaDemoService`、`MaskDemoService`、`KdfDemoService`、`CryptoDemoService`、`RandomDemoService`、`XmlDemoService`、`CodecDemoService`、`CaptchaDemoService`、`QrDemoService`、`IpDemoService`
- `support/`（3）：`DemoDataFiles`、`IpGeoManager`、`CaptchaModeHolder`
- 资源（5）：`app-config.txt`、`ipdb/ip2region_v4.xdb`、`ipdb/ip2region_v6.xdb`、`ipdb/GeoLite2-City-Test.mmdb`、`ipdb/CHECKSUMS.txt`
- 前端（5）：`view/tools/index.html`、`view/demo/redirect.html`、`assets/css/tools-demo.css`、`assets/js/tools-demo.js`、`assets/lib/vue.global.prod.js`

## 2. 构建验证

- `mvn -q -DskipTests clean package`：通过
- 字节码：`major version: 52`
- `jar tf ... | grep ipdb/`：`ipdb/`、`CHECKSUMS.txt`、`GeoLite2-City-Test.mmdb`、`ip2region_v4.xdb`、`ip2region_v6.xdb`
- `dependency:tree`：11 个 compile 依赖；`aifei-tools` 下无 ip2region/zxing/maxmind/aifei-cache 子节点；maxmind-db 无子节点；无 slf4j/log4j/jedis/fury
- 前置：`mvn -N install`、aifei-tools 1.0.0-SNAPSHOT、aifei-cache 1.2.0-SNAPSHOT 均已 install

## 3. 数据文件与指纹

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| ip2region_v4.xdb | 11,123,858 | `a29fb3e8b204dfdf45b9bc082e12845b5eaac18cd467849d2888baa9fde383c8` |
| ip2region_v6.xdb | 37,283,761 | `1f0be1ffbbc3e4eeef10f354e01355f22f57ec649a496a17fd602539f3d384c1` |
| GeoLite2-City-Test.mmdb | 16,560 | `8b6b4983c0d6c61d293f6da4a01f037c22b7c4457621e64289220dc86cd2506f` |

- mmdb 经 fastly jsDelivr 镜像下载后复算，与设计期望完全一致；已写入 `CHECKSUMS.txt` 与 README。
- 启动日志打印三份 SHA；`/ipdb/state` 的 `origin=classpath:ipdb/GeoLite2-City-Test.mmdb`、`bundled=true`、`testSample=true`。

## 4. 启动冒烟（127.0.0.1:18200，HTTP 恒 200）

| 用例 | 结果 |
|---|---|
| `/tools/demo/meta` | demo/tools/cache 三版本、port=18200、sampleOnly=true、published=false |
| `/tools/demo/page`、`/assets/css|js|lib/vue` | 全部 200；许可署名句逐字命中 |
| mask | `138****8000`、`192.*.*.*`；未知规则 10001 |
| kdf | HKDF/PBKDF2/HMAC 互异；`keyLen=0` → 10001 |
| crypto | SHA-1 40 位小写；HMAC 标准 Base64；equal=true |
| random | 16 位字母数字；token 43 字符 |
| xml | 保序 item/qty；XXE → 10001 可读；escape 五实体正确 |
| codec | 中文往返 `aifei-tools gzip demo 中文`；非法字节 10001 |
| qr | 中文「订单 12345 已发货」编码 7,109 B，解码逐字一致；非法图片 10001 |
| captcha | 生成 PNG BASE64 + token + ttl；错误 token → 90000 |
| captcha 集群 | enable 成功 → `storeMode=cluster`；重复 enable 幂等；重启回 `local` |
| ipdb 单源 | 175.16.199.1=中国/吉林省/吉林市/联通/CN；223.5.5.5、2400:3200::1 中文五段 |
| ipdb 双源 | 81.2.69.142=United Kingdom/England/London/空 isp/GB；175.16.199.1、2001:250::1 走 CN→xdb 中文五段 |
| ipdb 边界 | 10.1.1.1 五段空串 matched=false；999.1.1.1 与 example.com → 10001 含入参；缺 enabled → 10001 |
| 未知路径 | HTTP 200 + code=10004 |

冒烟后已停服，18200 无监听。

## 5. 偏离设计之处（不改变端点/字段契约）

1. `DemoDataFiles` 额外提供 `v4Sha()/v6Sha()/mmdbSha()`：仅用于 T02 要求的启动日志打印三份 SHA，属 support 内部读取器。
2. `Out` 增加 `fail(int,String)` 与 `fail(OutCode,String)`：设计 §4.1 示例已使用 `Out.fail(10001, ...)`，字段仍只有 `code/msg/data`。
3. 两个 captcha 区块共用一份 token/图片状态：同一工具的两形态，正好满足「切换成功后清空两区块并提示重新生成」。
4. 未给 `IpGeoManager` 增加 `isReady()`；`IpDemoService` 用 `state().ready` 判断，保持设计 §3.3 方法面不变。
5. 数据事实与设计措辞的细微差异：mmdb 国家名为 `United Kingdom`（isoCode=GB）；xdb 对 175.16.199.1 的城市为「吉林市」而非设计里的「长春」。CN 二次查 xdb 分支成立，PRD 只要求中文五段。
6. 进程被强制结束时 shutdown hook 不执行，临时目录可能残留（目录名唯一，README 已列为已知限制）。

## 6. 环境备注

本机默认 JDK 21，编译目标 1.8（major 52）；Windows 控制台因代码页导致中文日志显示乱码，HTTP JSON 为正确 UTF-8，属终端显示问题。

## 7. 给 QA（T12）的顺序提醒

1. 每次验收前 `stop-demo.bat` → `start-demo.bat`；
2. 先验 captcha 单机全部用例，再切集群（不可逆、切换后需重新生成）；
3. ipdb 先单源（223.5.5.5 / 2400:3200::1），再开 GeoLite2 验 81.2.69.142 / 175.16.199.1 / 2001:250::1。
