# aifei-oss 开发约束

`aifei-oss` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、依赖例外 §3、公共面）、`docs/testing.md`。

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

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [公共接口契约](docs/design.md#5-公共接口契约)、[架构分层与包边界](docs/design.md#4-架构分层与包边界)、[依赖策略](docs/design.md#3-依赖策略)、[ArchitectureBoundaryTes…](docs/testing.md#21-architectureboundarytest4-项门禁) |
| 改配置、装配或生命周期 | [配置模型（oss.）](docs/design.md#6-配置模型oss) |
| 改行为契约、异常语义或核心流程 | [行为契约](docs/design.md#7-行为契约) |
| 改测试、用例或验证命令 | [新增约定](docs/testing.md#4-新增约定)、[用例清单](docs/testing.md#2-用例清单)、[测试分层](docs/testing.md#1-测试分层)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置项](README.md#配置项)、[快速开始](README.md#快速开始)、[配置 app-config.txt](README.md#1-配置-app-configtxt) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-oss/` 根目录执行**：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn verify -Doss.integration=true`（开启默认关闭的装配期契约与 MinIO 集成用例）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面精确 6 类型；不得暴露 x-file-storage / 云 SDK 类型，不得新增公共类型、方法或 SPI；新增平台先更新设计决策与 `type` 白名单。
- `x-file-storage-core` 的 `compile` 例外不得扩大；不得引入 Spring / 额外传递依赖 / 日志绑定。
- 平台解析、校验、异常收敛只在唯一定义点实现。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
