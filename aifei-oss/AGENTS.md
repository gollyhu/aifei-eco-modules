# aifei-oss 开发约束

`aifei-oss` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`（契约、依赖例外 §3、公共面）、`docs/testing.md`。

## 专属硬约束

- **模块边界**：基于 X File Storage（`org.dromara.x-file-storage`）做装配、薄门面与类型收敛，不自实现存储协议。
- **依赖例外**：`x-file-storage-core` 为 `compile`（本模块已声明例外，见 `docs/design.md` §3.2），不得改为 `optional` / `provided`；新增 `compile` 例外须先登记。`cn.aifei:aifei` 为 `provided`。只依赖 `core`，禁 `x-file-storage-spring` / `-solon`，`FileStorageService` 一律用 `FileStorageServiceBuilder` 构建。云厂商 SDK 由消费方自带（`io.minio:minio` 仅 `test` scope）；`slf4j-simple` 仅 `test` scope，不得随模块发布；不引入 SQL / 持久化文件记录器。加 / 升 x-file-storage 版本前必须重跑 major=52 门禁并先更新设计决策。
- **公共面收敛**：公共 API 零第三方类型、零框架类型；根包 `cn.hg.aifei.oss` 公共类型固定 6 个（`OssClient` / `OssKit` / `OssFileInfo` / `OssObject` / `OssPage` / `OssException`）；`OssConfig` 属 `internal` 不属公共 API；`internal` / `aifei` 为非承诺 API；异常消息不得含第三方类型名，底层异常在适配层翻译为 `OssException`。
- **禁止 String url 一族 API**：不得使用 `getFileInfoByUrl` / `delete(String)` / `exists(String)` / `download(String)`（依赖默认 `FileRecorder` 恒抛异常）；对象定位一律自行构造 `FileInfo` 后调用 `FileInfo` 一族 API，换算唯一点 `internal.OssPaths`。

## 门禁（`ArchitectureBoundaryTest`，不得放宽）

- `org.dromara.x.file.storage.*` 仅允许 `cn.hg.aifei.oss.internal`。
- `cn.aifei.*`（除本模块）仅允许 `cn.hg.aifei.oss.aifei`。
- 全模块禁 `java.sql.*` / `io.undertow.*`。
- 根包公共类型精确 6 个且文件名集合精确相等。
- 门禁按源码文本匹配（不区分注释）：`internal` 之外含 javadoc / 注释也不得出现 `org.dromara.x.file.storage` 字样；必须在 `aifei-oss/` 根目录执行。

## 唯一定义点（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 配置键名与解析 | `aifei.OssConfigLoader`（包内可见） |
| 对象路径 → `FileInfo` 换算 | `internal.OssPaths` |
| 字段级配置校验 | `internal.OssConfig` |
| `FileStorageService` 构建与平台装配 | `internal.OssStorageFactory` |
| `FileInfo` → `OssFileInfo` / `OssObject` 映射 | `internal.OssMappers` |
| 异常翻译 | `internal.OssErrors` |

## 行为契约红线

- **上传**：成功返回 `OssFileInfo`，失败抛 `OssException`；同名路径跟随 x-file-storage 默认覆盖语义。
- **下载**：返回惰性 `OssObject`，读取内容（`bytes()` / `writeTo`）时不存在抛 `OssException`；无需关闭。
- **删除幂等**（不存在也返回 `true`）；存在性不存在返回 `false`。
- **签名 URL**：`ttlSeconds <= 0` 或平台不支持抛 `OssException`。
- **列举**：`listFiles(path)` 与分页 `listFiles(path, maxFiles, marker)` → `OssPage`；平台不支持抛 `OssException`。
- **复制**：`copy`（同平台 `CopyMode.AUTO`）与 `copyTo`（跨平台 `CopyMode.CROSS`，源在前目标在后）成功返回 `true`。
- **装配失败即启动失败**：必填配置缺失 / 平台类型未知 / 云 SDK 缺失均在 `OssPlugin.start()` 抛 `OssException`（不泄漏 `NoClassDefFoundError`），不留半装配。
- **脱敏**：`OssConfig#toString` 不得输出 `secretKey` 等敏感字段。

## 验证

**命令在 `aifei-oss/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn verify -Doss.integration=true`（开启默认关闭的装配期契约与 MinIO 集成用例）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 公共面精确 6 类型；不得暴露 x-file-storage / 云 SDK 类型，不得新增公共类型、方法或 SPI；新增平台先更新设计决策与 `type` 白名单。
- `x-file-storage-core` 的 `compile` 例外不得扩大；不得引入 Spring / 额外传递依赖 / 日志绑定。
- 平台解析、校验、异常收敛只在唯一定义点实现。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
