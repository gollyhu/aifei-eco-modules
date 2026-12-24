# aifei-oss 开发约束

本文件面向开发代理与贡献者：改本模块代码前必须遵守的硬约束、包边界与门禁、唯一定义点清单、行为契约要点与验证命令。

四份文档的分工：`README.md` 面向使用者（安装、用法、配置）；`docs/design.md` 面向设计者与实现者（契约、决策、验收，是**设计事实来源**）；本文件面向开发代理与贡献者；`docs/testing.md` 面向测试维护者（测试结构、运行与新增约定）。

## 开发前提

- **改代码前必读 `docs/design.md`**。需求与现有设计冲突时，先明确并更新设计决策，再改代码。
- 未经设计决策，不得自行确定契约类行为（空值语义、异常类型与消息、配置键名、默认平台选择、覆盖语义等），也不得新增或扩大公共 API 面。
- 本模块同时遵循仓库根 `AGENTS.md` 的共同底线，冲突时以更严格者为准。

## 模块定位

`aifei-oss` 基于 **X File Storage**（`org.dromara.x-file-storage`）二次封装，为 aifei 应用补齐多平台对象 / 文件存储能力。本模块**不自实现存储协议**，只做装配、薄门面、类型收敛与框架接线。

## 硬性约束

### 技术基线

- 代码、依赖与 API 必须兼容 **Java 8**：**语法**与 **API 双约束**。禁 `var` / `record` / `switch` 表达式 / text block（`"""`）/ `sealed` / pattern matching 等 Java 8 之后语法；禁 `List.of` / `Map.of` 等 Java 9+ 集合工厂与其它 Java 8 之后 API。
- 主 JAR 内全部 class 的 major version 必须为 **52**。
- 源码 **UTF-8**；缩进 4 空格；注释一律**简体中文**（保留英文原文的只有 javadoc 标签名、代码标识符、配置键名与异常消息）；文件头版权块属归属信息，不得改写。
- **`cn.aifei:aifei` 为 `provided`**：消费方自带，不向下游传递。

### 依赖策略（**例外，见 `docs/design.md` §3**）

- **`x-file-storage-core` 为 `compile` 依赖**：这是仓库根「第三方依赖一律 `optional` 或 `provided`」的**显式例外**（理由见 `docs/design.md` §3.2），**不得**擅自改为 `optional` / `provided`。**授权状态**：**已获授权**——该例外已按仓库根 `AGENTS.md`「已登记的 `compile` 例外」条款登记，落地即合规；新增例外仍须先登记后方可落地。
- **仅依赖 `core`**：禁止引入 `x-file-storage-spring` / `x-file-storage-solon`；`FileStorageService` 一律用 `FileStorageServiceBuilder` 编程式构建。
- **各云厂商 SDK 不代为引入**：由消费方按需自带；本模块 `pom.xml` 不得把 `aliyun-sdk-oss` / `aws-java-sdk-s3` 等平台 SDK 声明为 `compile`；`io.minio:minio` **仅允许以 `test` scope** 引入供集成测试使用，**不随模块发布**；不引入 SQL / 持久化文件记录器。
- **测试期日志绑定**：`org.slf4j:slf4j-simple` 仅用于 `test` scope（为传递的 `slf4j-api` 提供绑定，消除无绑定警告），不得改为 `compile` 或随模块发布。
- **加 / 升 x-file-storage 版本前必须重跑 P0 门禁**（`major version = 52`，见 `docs/design.md` §3.1），并先更新设计决策。

### 公共面收敛（不得放宽）

- **公共 API 零第三方类型、零框架类型**。
- 公共类型固定为 **6 个，全部在根包 `cn.hg.aifei.oss`**：`OssClient` / `OssKit` / `OssFileInfo` / `OssObject` / `OssPage` / `OssException`。新增公共类型必须先过设计决策。**`OssConfig` 不属公共 API**（未出现在任何公共 API 签名中，位于 `internal`，见 `docs/design.md` §4.1）。
- `internal` 与 `aifei` 均属**非承诺 API**（由各包 `package-info.java` 声明）：实现类因装配需要可声明为 `public`，但**明确不是公共 API**，消费方不得引用。
- 异常消息中**不得**包含任何第三方类型名（x-file-storage / 云 SDK 类型）；底层异常一律在适配层翻译为 `OssException` 后再上浮。

## 包边界与门禁

| 类型族 | 允许出现的包 | 门禁断言 |
| --- | --- | --- |
| `org.dromara.x.file.storage.*`（x-file-storage） | **仅** `cn.hg.aifei.oss.internal` | `ArchitectureBoundaryTest#xfsOnlyInAdapterPackage` |
| `cn.aifei.*`（框架类型，除 `cn.hg.aifei.oss.*`） | **仅** `cn.hg.aifei.oss.aifei` | `ArchitectureBoundaryTest#frameworkOnlyInBridgePackage` |
| `java.sql.*` / `io.undertow.*` | **全模块禁止** | `ArchitectureBoundaryTest#noSqlOrUndertowReference` |

另有 `ArchitectureBoundaryTest#publicSurfaceExact`：断言根包公共类型**精确 6 个**，且文件名集合精确相等（防同名替换）。

`ArchitectureBoundaryTest` 扫描 `src/main/java` 下全部 `.java` 断言上述边界，因此**必须在模块根目录执行**。**不得为兼容错误用法而放宽或绕过门禁断言。** 注意门禁按**源码文本**匹配（不区分注释）：`internal` 之外的文件，**含 javadoc / 注释，也不得出现** `org.dromara.x.file.storage` 字样，否则会误报。

## 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 配置键名与解析（`Prop` → 平台配置） | `aifei.OssConfigLoader`（包内可见，不对外暴露） |
| 对象路径 → `FileInfo` 换算 | `internal.OssPaths` |
| 字段级配置校验 | `internal.OssConfig` |
| `FileStorageService` 构建与平台装配 | `internal.OssStorageFactory` |
| `FileInfo` → `OssFileInfo` / `OssObject` 映射 | `internal.OssMappers` |
| 异常翻译（x-file-storage / 云 SDK → `OssException`） | `internal.OssErrors` |

> 类名以 `docs/design.md` §4.1 为准；无论类名如何，规则实现**只有一处**。

## 行为契约要点速查

- **对象定位（硬约束）**：**禁用** `getFileInfoByUrl` / `delete(String)` / `exists(String)` / `download(String)` 等 String url 一族 API（它们一律委托 `FileRecorder`，默认 `DefaultFileRecorder.getByUrl()` 恒抛异常）；定位一律自行构造 `FileInfo` 后调用 `FileInfo` 一族 API，换算的唯一定义点是 `internal.OssPaths`。
- **上传**：成功返回 `OssFileInfo`；失败抛 `OssException`；同名路径**跟随 x-file-storage 默认覆盖语义**。
- **下载**：返回惰性 `OssObject`，读取内容（`bytes()` / `writeTo(OutputStream)`）时若不存在抛 `OssException`。**无需关闭**——底层下载器为回调式（无 `getInputStream()`），内容按次读取，流在实现内部开启并关闭。
- **删除**：**幂等**（不存在也返回 `true`，不抛异常）。
- **存在性**：不存在返回 `false`。
- **签名 URL**：`ttlSeconds <= 0` 或平台不支持时抛 `OssException`。
- **列举**：`listFiles(path)` 返回路径列表；分页 `listFiles(path, maxFiles, marker)` 返回 `OssPage`（含子目录、下一页游标与截断标记）。列举依赖平台能力（`local` / `local-plus` 均支持），平台不支持时抛 `OssException`。
- **复制**：同平台 `copy(sourcePath, destPath)`（`CopyMode.AUTO`，服务端复制优先、平台不支持时降级为「下载 + 上传」）与跨平台 `copyTo(sourcePath, destPlatform, destPath)`（`CopyMode.CROSS`，参数序源在前、目标在后）均已接线；成功返回 `true`。
- **平台选择**：`@Inject OssClient` = 默认平台；多平台经 `OssKit.use(name)`。
- **装配失败即启动失败**：必填配置缺失 / 平台类型未知 / **云 SDK 缺失**，均在 `OssPlugin.start()` 即失败（统一抛 `OssException`，**不**泄漏 `NoClassDefFoundError`），不留半装配状态。**配置与装配问题一律在启动期暴露**，不存在「启动成功但用不了」的隐形故障。
- **脱敏**：`OssConfig` 的 `toString` 不得输出 `secretKey` 等敏感字段。

## 验证

**命令一律在模块目录内执行**（门禁测试依赖相对路径 `src/main/java`）：

```bash
cd aifei-oss && mvn clean verify                        # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest                # 单跑门禁
mvn verify -Doss.integration=true                       # 开启默认关闭的用例（CloudSdkMissingTest 装配期契约 + MinioIntegrationTest 真实 MinIO 集成）
```

当前基线：6 个测试类共 21 项用例，`mvn clean verify` 实测 0 failure / 0 error（默认执行 19 项：门禁 4 + 字节码 1 + 本地存储 7 + 配置契约 7；默认跳过 2 项：装配期契约 1 + MinIO 集成 1）。加 `-Doss.integration=true` 时 21 项全跑、0 skipped，逐类明细见 `docs/testing.md`。已修复的缺陷必须固化为**回归测试**，测试须独立且幂等。

## 文档同步要求

- 涉及**公共行为**的改动，必须同步 `docs/design.md`（契约）与 `README.md`（用法 / 配置）。
- 术语必须与 `docs/design.md` 统一（存储平台、默认平台、门面、适配层、接入层、对象路径等），不得另起一套叫法。
- 每类规则仍只有唯一定义点；实现类不得复制规则。
- 注释规范：公共类型与公共成员必须书写 javadoc 并写全 `@param` / `@return` / `@throws`；只在代码无法表达「为什么」时书写注释，不复述下一行代码，不写行尾注释，不留被注释掉的死代码。

## 极简约束

- 公共面精确 6 类型；不得暴露 x-file-storage / 云厂商 SDK 类型，不得新增公共类型、方法或 SPI；新增平台先更新设计决策与 `type` 白名单。
- `x-file-storage-core` 的 `compile` 例外是既有登记，不得扩大为其它 `compile` 依赖，不得引入 Spring / 额外传递依赖。
- 对象定位统一走对象路径字符串（换算只在 `internal.OssPaths`），复制语义区分 `copy` / `copyTo`；平台类型解析、校验、异常收敛只在唯一定义点实现，不得复制。
- 云厂商 SDK 由消费方自带；保持零日志绑定；不新增平台注册表或额外配置层。
- 交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核并同步受影响的文档。
