# aifei-oss 测试文档

本文件给出测试分层、用例清单、运行方式与新增约定。

## 1. 测试分层

| 层 | 覆盖对象 | 是否联网 | 所在用例 |
| --- | --- | --- | --- |
| 单元 / 契约 | 公共门面到本地存储平台全链路（上传含固定覆盖 / 下载 / 删除幂等 / 缺失对象 / 签名 URL 参数校验） | 否 | `LocalStorageTest` |
| 配置契约 | 字段校验、平台推导、默认平台规则（`cn.hg.aifei.oss.aifei` 包，与包内可见的 `OssConfigLoader` 同包） | 否 | `OssConfigTest` |
| 架构门禁 | 源码文本的分层边界与公共面收敛 | 否 | `ArchitectureBoundaryTest` |
| 字节码约束 | 主 JAR 内全部 class 的 major version = 52 | 否 | `ClassFileVersionTest` |
| 装配契约（默认关闭） | 云厂商 SDK 缺失时装配期失败 | 否 | `CloudSdkMissingTest` |
| 集成（默认关闭） | 真实对象存储（MinIO）上传 / 下载 / 删除 | 是 | `MinioIntegrationTest` |

## 2. 用例清单

### 2.1 `ArchitectureBoundaryTest`（4 项门禁）

| 用例 | 断言 |
| --- | --- |
| `xfsOnlyInAdapterPackage` | `org.dromara.x.file.storage.*` 只出现在 `cn.hg.aifei.oss.internal` |
| `frameworkOnlyInBridgePackage` | `cn.aifei.*` 只出现在 `cn.hg.aifei.oss.aifei` |
| `noSqlOrUndertowReference` | 全模块无 `java.sql.*` / `io.undertow.*` |
| `publicSurfaceExact` | 根包公共类型精确 5 个；`OssObject` / `OssFileInfo` 公共方法签名集合精确相等（访问器不带 `get` 前缀，`OssObject` 的 `bytes()` / `writeTo(OutputStream)` 不变） |

### 2.2 `ClassFileVersionTest`（1 项）

- `mainClassesAreJava8`：`target/classes` 下全部 `.class` 的 major version 必须为 52。

### 2.3 `LocalStorageTest`（8 项，默认运行，`local-plus` 平台）

- `uploadDownloadDelete`：流上传 → `OssFileInfo` 六字段断言 → 下载读取字节 → 删除；同时断言 `OssObject#size()` 为实际字节数或 `-1`。
- `uploadOverwritesExistingPath`：同路径再次上传固定覆盖既有内容。
- `missingObjectSemantics`：下载不存在对象（读取时）抛 `OssException`；删除幂等（不存在也返回 `true`）。
- `presignedUrlRejectsNonPositiveTtl`：`generatePresignedUrl` 的 `ttlSeconds` 为 0 或负数时抛 `OssException`。
- `uploadFailureTranslatesToOssException`：上传失败翻译为 `OssException`，消息不含第三方类型名。
- `writeToMissingObjectThrowsOssException`：`OssObject` 非 `AutoCloseable`（无需关闭），`writeTo` 读取缺失对象抛 `OssException` 且消息不含第三方类型名。
- `deleteFailureNotSwallowed`：非法对象路径在删除时不吞异常，翻译为 `OssException` 且消息不含第三方类型名。
- `presignedUrlUnsupportedPlatformThrowsOssException`：本地平台不支持签名 URL 时抛 `OssException` 且消息不含第三方类型名。

### 2.4 `OssConfigTest`（8 项，默认运行，`cn.hg.aifei.oss.aifei` 包）

- 平台标识 / 类型空白被拒；无平台配置、多平台缺默认平台、默认平台指向未声明平台均抛 `OssException`。
- 单平台缺省即自身；配置项按 kebab-case 原样保留；`toString` 不输出 `options` 与敏感项。

### 2.5 `CloudSdkMissingTest`（1 项，默认关闭）

- `cloudSdkMissingFailsAtStartup`：声明 `huawei-obs` 但不引入 OBS SDK，`OssPlugin.start()` 抛 `OssException` 且不留半装配状态。

### 2.6 `MinioIntegrationTest`（1 项，默认关闭）

- `uploadDownloadDelete`：真实 MinIO 的上传 / 下载 / 删除；开启后连不上必须失败。

## 3. 运行

命令一律在模块根目录执行（门禁依赖相对路径 `src/main/java`）：

```bash
cd aifei-oss && mvn clean verify          # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest  # 单跑门禁
mvn test -Dtest=LocalStorageTest#uploadDownloadDelete
```

开启集成 / 装配契约测试（默认关闭）：

```bash
mvn verify -Doss.integration=true
```

MinIO 连接参数可用系统属性覆盖：`oss.minio.endpoint` / `oss.minio.access-key` / `oss.minio.secret-key` / `oss.minio.bucket`，默认 `http://127.0.0.1:9000`、桶 `aifei-oss-test`（需预先创建）。

## 4. 新增约定

- 公共行为变更必须同步更新对应用例；已修复的缺陷必须固化为回归测试。
- 测试须独立且幂等：`LocalStorageTest` 用 JUnit `TemporaryFolder` 自动清理临时目录，用例之间无顺序依赖。
- 涉及真实外部服务（MinIO 等）的用例默认关闭；一旦开启，连不上必须使测试失败，不得静默跳过（命名对齐 `aifei-cache` 的 `redis.integration`）。
- 新增平台实现时，应补一组「上传 / 下载 / 删除」的集成用例，并保证不联网的本地存储用例仍可独立运行。
