# aifei-excel 测试文档

> 版本：1.0.0-SNAPSHOT ｜ 关联：`docs/design.md`（契约与门禁事实来源）、`README.md`（使用说明）、`AGENTS.md`（开发约束）

本文面向测试维护者：说明运行方式、用例总数、功能与契约覆盖清单、关键行为要点与离线样本约定。

## 运行方式

命令一律在模块根 `aifei-excel/` 执行（架构门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                    # 必须 Failures: 0 / Errors: 0 / Skipped: 0
mvn test -Dtest=ArchitectureBoundaryTest            # 仅跑架构门禁（14 例）
mvn test -Dtest=PublicApiContractTest               # 仅跑公共 API 契约（11 例）
mvn dependency:tree                                 # 断言：仅 easyexcel:3.3.2（optional）传递项 + junit:4.13.2（test）
javap -verbose target/classes/cn/hg/aifei/excel/ExcelUtil.class | findstr "major version"   # 期望 52
```

零外部依赖 / 零联网：全部用例离线可跑。`.xlsx`、`.xls`、模板与 `.xls` 模板样本均由测试用 EasyExcel 在内存中现场生成（`support/SampleFactory` 的 `xlsx(...)` / `xls(...)` / `template(...)` / `xlsTemplate(...)`），不提交二进制样本、不落盘；`SampleFactory.rawRows(...)` 仅用于读取 xlsx 原始单元格文本，以断言静态区、页脚与哨兵值。门禁 ⑭ 断言测试源码 URL 字面量 host 只能是 `127.0.0.1` / `localhost`。EasyExcel 传递的 `slf4j-api` 无绑定时打印一条 NOP 提示，不影响结果。

## 用例总数

测试用例共 111 例：架构门禁 14 例 + 功能与契约 97 例。异常场景编号连续无空号，共 21 个场景：1–13 为读写与通用失败路径，14–20 为模板导出失败路径，21 为行模型无可用无参构造器。测试方法名与断言描述中的场景号均按该编号书写。

## 架构门禁（14 例）

门禁 14 例的断言口径以 `docs/design.md` §6 为唯一定义点；在模块根执行 `mvn test -Dtest=ArchitectureBoundaryTest`。`ArchitectureBoundaryTest` 扫描 `src/main/java`（`testSourcesOfflineOnly` 扫 `src/test/java`）全部 `.java`，按源码文本断言（路径归一化、注释剥离后匹配），不得放宽或绕过；新增例外须先改 `docs/design.md` §6 再改断言。

## 功能与契约覆盖清单（97 例）

| 测试类 | 覆盖点与用例 |
| --- | --- |
| `AnnotationMappingTest`（12） | `defaultFields_joinByNameAndValueHeader` 默认字段名 / `value` 表头与 `@ExcelIgnore` 排除（经 `ExcelUtil.readAll`）/ `xlsSample_isReadable` 真实 `.xls` 样本经 `ExcelUtil.readAll` 读回 2 行 / `unannotatedField_matchesHeaderVerbatimOnly` 不做驼峰下划线互转 / `headerMatch_isCaseSensitive` 表头严格相等 / `columnValue_asHeader_andIndexOverridesHeaderNameOnRead` `index` 优先于表头名且写侧 `value` 作表头（经 `ExcelUtil.write`）/ `excelIgnore_precedesExcelColumn_andDoesNotOccupyIndex` / `duplicatedHeader_throwsConvertError`（场景 8）/ `missingColumn_fieldKeepsJavaDefault` / `duplicatedColumnIndex_throwsOnBuild`（场景 9，经 `ExcelUtil.write`）/ `allFieldsIgnored_writeOnlyHeader_readNoThrow`（场景 11，经 `ExcelUtil.write` / `readAll`）/ `unsupportedFieldType_throwsOnWrite`（场景 10，经 `ExcelUtil.write`）/ `badCellValue_throwsConvertErrorWithLocation`（场景 7） |
| `ExcelExceptionTest`（10） | `constructors_keepMessageAndCause` / `read_nullArguments_exactMessages`、`writer_nullArguments_exactMessages`（`ExcelUtil.read` / `ExcelUtil.writer`）/ `batchSize_nonPositive_exactMessages`（场景 2）/ `negativeExplicitIndex_treatedAsUnspecified_notError`（场景 4，经 `ExcelUtil.readAll` / `ExcelUtil.write`）/ `easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader` 隔离类加载缺 EasyExcel，反射覆盖 `ExcelUtil.readAll`、`ExcelUtil.read`、`ExcelUtil.template`、`ExcelUtil.write`、`ExcelUtil.fillTemplate`（场景 12，非 `NoClassDefFoundError`，写与模板入口 0 字节）/ `ioAndConvertFailures_preserveCause`（场景 6 / 7，经 `ExcelUtil.readAll`）/ `templateStateAndNullElementScenes15To19_exactMessagesWithoutCause`（场景 15–19；会话混用消息为 `excel: fill requires a template session created by ExcelUtil.template(...)` 与 `excel: write requires a writer session created by ExcelUtil.writer(...)`）/ `templateFormatScene14And20_exactMessagesAndCausePolicy`（场景 14 最内层 cause `OLE2NotOfficeXmlFileException` / `NotOfficeXmlFileException` / `IOException`；场景 20 保留原始 `IOException`，均经 `ExcelUtil.template`）/ `noUsableNoArgConstructor_throwsScene21MessageWithoutCause`（场景 21：行模型无可用无参构造器，经 `ExcelUtil.readAll` 读入含 1 数据行的 xlsx，消息逐字 `excel: row type {type} must have an accessible no-arg constructor`、无 cause、入参流未关闭） |
| `ExcelUtilReadTest`（6） | `readAll_emptyFile_returnsEmptyList` 0 数据行返回非 null 空 `List` / `readAll_smallFile_returnsAllRowsInOrder` 12 行 `.xlsx` 样本顺序与逐字段一致且 `in` 未关闭 / `readAll_xlsAndXlsx_autoDetectedByContent` OLE2 头 `.xls` 与 ZIP 头 `.xlsx` 均可读回 / `readAll_doesNotCloseInputStream` 真实 `.xls` 读取后 `in` 未关闭 / `readAll_nullArguments_exactMessages` 逐字消息与 `in` → `type` 校验顺序且无 cause / `readAll_missingEasyExcel_throwsReadableExceptionViaIsolatedClassLoader`（反射 `cn.hg.aifei.excel.ExcelUtil`，场景 12 逐字消息、非 `NoClassDefFoundError`、`in` 未关闭） |
| `ExcelReadTest`（12） | `read_customBatchSize_deliversBatchesInOrderWithTail` / `read_defaultBatchSize_isOneThousand` / `read_consumerThrows_wrappedWithCauseAndBatchIndex`（场景 5）/ `read_doesNotCloseInputStream` / `read_ioFailure_wrappedAsIoError`（场景 6）/ `read_prefixIoFailure_wrappedAsIoErrorWithCause` / `read_xls_deliversRowsThroughAllThreeEntryPoints`（真实 `.xls` 经 `ExcelUtil.readAll` 与 `ExcelUtil.read` 两参 / 四参读回 5 行，分批 `[5]` 与 `[2, 2, 1]`，三入口流均未关闭）/ `read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` / `read_nonMarkStream_xlsxBytes_readsThrough` / `read_emptyContent_wrappedAsIoErrorWithCause`（空内容场景 6，最内层 `EmptyFileException`，回调 0 次）/ `read_truncatedXls_wrappedAsIoErrorWithCause`（截断 `.xls` 场景 6，最内层 cause 可读）/ `read_twelveThousandRows_batchCountCorrect_andReleasesPastBatches`（12000 行 12 批，弱引用 GC 观测历史批释放至少 11/12） |
| `ExcelUtilWriteTest`（8） | `write_defaultSheet_outputsXlsxAndRoundTrips` 三参重载 `PK` 起始、经 `ExcelUtil.readAll` 读回逐字段一致 / `write_withSheetName_outputsNamedSheetAndRoundTrips` 四参重载 Sheet 名写入 `xl/workbook.xml` 且读回一致 / `write_nullOrEmptyRows_writesHeaderOnlyWithoutError` 两个重载的 null 与空列表均仅写表头 / `write_doesNotCloseOutputStream` 两个重载均不关闭输出流 / `write_nullArguments_exactMessagesAndNoOutput` 逐字消息、`out` → `type` 校验顺序、0 字节写出 / `fillTemplate_bothOverloads_roundTripAndKeepStreamsOpen` 两个重载一次填充、静态表头保留、模板流与输出流未关闭 / `fillTemplate_emptyList_isValidAndKeepsStaticContent` 空列表合法、读回 0 行、占位符不残留 / `fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` `templateIn` / `out` / `type` / `rows` 与 null 元素（场景 1 / 19）逐字消息、校验顺序、0 字节写出 |
| `ExcelWriteTest`（8） | `writer_multipleWriteAppendInOrder_headerWrittenOnce`（`ExcelUtil.writer` + `ExcelSession`）/ `writer_finishWithoutWrite_stillEmitsHeaderOnly` / `writer_nullOrEmptyRows_areNoOp` / `writer_finishAndClose_areIdempotent` / `writer_doesNotCloseOutputStream` / `writer_writeAfterFinish_throwsWriterFinished`（场景 3）/ `writer_flushFailure_wrappedAsFinishIoError`（场景 13）/ `writer_localTimeField_roundTrips`（`PK` 头与 `LocalTime` 往返一致） |
| `PublicApiContractTest`（11） | `rootPackage_hasExactlyFivePublicTopLevelTypes` 根包顶层 class 精确 5 个且 `ExcelUtil` / `ExcelSession` / `ExcelException` 均 `public final`、`ExcelException` 继承 `RuntimeException` / `excelUtil_signaturesMatchContractExactly`（11 个公共静态方法逐字、不 implements `AutoCloseable`、0 公共构造器、1 私有无参构造）/ `excelSession_signaturesMatchContractExactly`（4 公共方法 `write` / `fill` / `finish` / `close`、implements `AutoCloseable`、0 公共构造器、2 私有构造签名）/ `excelSession_packageMembersAreNotPublic`（`openWriter` / `openTemplate` / `requireRows` / `fillValidated` 均非 `public`）/ `publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters`（5 类型无 checked throws、无 `excelType` / `format` 参数）/ `excelException_twoPublicConstructorsOnly` / `annotations_runtimeFieldTargetAndShapeExact` / `publicSignatures_noThirdPartyOrFrameworkTypes`（5 类型仅 JDK 与本模块类型）/ `mainClasses_majorVersionIsJava8`（11 个类 major 52，含 `ExcelReaderAdapter$BatchReadListener`）/ `pom_zeroAifeiDependency_easyExcelOptional_junitTest` / `noServiceProviderFiles` |
| `TemplateExportTest`（12） | `template_fillList_outputsXlsxAndRoundTripsWithStaticHeader`（`ExcelUtil.template` + `ExcelSession`）/ `template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea` / `template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent` / `template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` / `template_namedSheet_outputsPkAndRoundTrips` / `template_successPath_doesNotCloseTemplateOrOutputStreams` / `template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected`（建会话 0 字节、`finish` / `close` 幂等、结束后 `fill` 场景 16）/ `fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen`（经 `ExcelUtil.fillTemplate` 两个重载）/ `template_footerRow_pushedDownAcrossBatches` / `template_localTimeField_fillRoundTrips` / `template_finishWithoutFill_outputsTemplateVerbatim` / `template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen`（`ExcelUtil.template` 与 `ExcelUtil.fillTemplate` 均在创建会话阶段场景 14、最内层 cause `OLE2NotOfficeXmlFileException`、0 字节、流未关闭） |
| `TemplateExceptionTest`（18） | `template_nullArguments_exactMessagesWithoutCauseAndNoOutput`（`ExcelUtil.template`）/ `fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput`（经 `ExcelUtil.fillTemplate`）/ `fill_nullRowsOrNullElement_exactMessagesAndNoOutput`（场景 1 / 19）/ `template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession`（场景 10，失败后会话终止、再 `fill` 场景 16、`finish` 不写出）/ `template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput`（场景 9）/ `template_xlsTemplate_throwsScene14WithOle2CauseAndStreamsOpen`（`ExcelUtil.template` 与 `ExcelUtil.fillTemplate`）/ `template_nonExcelBytes_throwsScene14WithReadableCauseAndStreamsOpen` / `template_emptyBytes_throwsScene14WithReadableCauseAndStreamsOpen` / `template_truncatedXlsx_throwsScene14WithInnermostIoCauseAndStreamsOpen` / `template_truncatedXls_throwsScene14WithOle2CauseAndStreamsOpen` / `template_validationFailure_doesNotCloseStreams` / `template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput`（隔离类加载反射 `cn.hg.aifei.excel.ExcelUtil`，`template` 与 `fillTemplate` 0 字节）/ `template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession`（场景 6）/ `template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen` / `template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause`（场景 13）/ `template_sheetNotFound_throwsScene15MessageAndZeroOutput`（`ExcelUtil.template` 与 `ExcelUtil.fillTemplate`）/ `sessionTypeMixUp_throwsScene17AndScene18WithZeroOutput`（`ExcelUtil.writer` 会话 `fill` → 场景 17；`ExcelUtil.template` 会话 `write` → 场景 18，消息提示 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`）/ `templateReadIoFailure_wrappedAsScene20WithCauseAndStreamsOpen`（场景 20） |

支撑类（`src/test/java/cn/hg/aifei/excel/support/`，不含独立用例，仅使用 `ExcelColumn` / `ExcelIgnore`）：`SampleFactory`（xlsx / xls / 模板样本与原始行读取）、`OrderRow`（订单号与金额）、`UserRow`、`IndexedRow`；命名采用业务视角。

## 关键行为要点（EasyExcel 3.3.2）

以下行为均由上列用例断言覆盖：

- 格式自动识别：`SampleFactory.xls(...)` 生成的真实 `.xls` 以 OLE2 头 `D0 CF 11 E0` 起始，`SampleFactory.xlsx(...)` 以 ZIP 本地头 `PK`（`50 4B 03 04`）起始；`ExcelUtil.readAll`、`ExcelUtil.read` 两参（默认 `batchSize=1000`）与四参均按文件内容自动识别并读回，行数 / 顺序 / 逐字段值一致；无法 `mark` / `reset` 的非 mark 流同样可读；三入口读后调用方 `in` 均未关闭（读路径以 `NonClosingInputStream` 包装，屏蔽内核 `.xls` 路径关闭入参流）。
- 空内容与截断 `.xls` 读入：空内容（0 字节）抛场景 6 `ExcelException`，最内层为 `org.apache.poi.EmptyFileException`；截断 `.xls` 抛场景 6，最内层 cause 可读；均不泄漏裸内核异常，读取失败不触发批次回调。
- `.xls` 模板：不指定 `excelType` 时内核按 OOXML 解析模板，真实 `.xls` 模板与截断 `.xls` 模板均在创建会话阶段抛场景 14，消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`，`cause` 直接为最内层 `org.apache.poi.openxml4j.exceptions.OLE2NotOfficeXmlFileException`；`out` 0 字节，模板流与输出流未关闭。
- 其它无效模板（场景 14）：非 Excel 字节最内层 `NotOfficeXmlFileException`；空模板 `EmptyFileException`；截断 `.xlsx` 最内层 `IOException`；消息均带最内层原因且不含 `.xlsx` 限定。
- `.xlsx` 模板与写出：`.xlsx` 模板填充成功、默认产出以 `PK` 起始且可读回；`ExcelUtil.writer` 与 `ExcelUtil.write` 默认产出同样为 `.xlsx`（内核默认行为，公共写 API 无格式选择参数）。
- 模板填充语义：固定 `forceNewRow=true` 使页脚随数据行下推；空列表不短路（输出保留静态内容、可读回 0 数据行）；占位符 `{.字段名}` 按字段名原样严格相等匹配，`@ExcelColumn.value` / `index` 不改变占位符名；字段值为 null 时对应单元格留空；多批 `fill` 顺序追加且不重复静态区；未填充直接 `finish` 原样输出模板。
- `LocalTime` 与 `char` 写出：EasyExcel 3.3.2 无 `LocalTime` 写出转换器，`RowMapper#toCellValue` 在常规写与模板填充共用路径上将 `LocalTime` 转为 ISO 字符串（`LocalTime#toString`）、`char` / `Character` 转为单字符字符串；读侧 `LocalTime.parse` 还原，写读与模板填充往返一致。
- 静态入口与会话分工：`ExcelUtil` 为 `public final` + 私有无参构造 + 11 个 `public static` 方法、不 implements `AutoCloseable`；`ExcelSession` 为 `public final implements AutoCloseable`，公共方法恰 4 个（`write` / `fill` / `finish` / `close`），公共构造器 0 个；创建会话时不向 `out` 写字节；`finish` / `close` 幂等且不关闭调用方流；writer 会话调 `fill` → 场景 17、模板会话调 `write` → 场景 18，消息提示 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`，两个 `out` 均 0 字节。
- 行模型实例化：读路径 `RowMapper#mapRow` 以 `Class#newInstance` 创建对象，行模型无可用无参构造器时抛场景 21 `ExcelException`（消息逐字 `excel: row type {type} must have an accessible no-arg constructor`，无 cause），调用方 `in` 未关闭。
- 一次性静态入口：`ExcelUtil.readAll` 校验顺序 `in` → `type`；`ExcelUtil.read` 校验顺序 `in` → `type` → `batchConsumer` → `batchSize`；`ExcelUtil.write` 校验顺序 `out` → `type`；`ExcelUtil.writer` 校验顺序 `out` → `type`；`ExcelUtil.template` 校验顺序 `templateIn` → `out` → `type`；`ExcelUtil.fillTemplate` 校验顺序 `templateIn` → `out` → `type` → `rows` 非 null → `rows` 无 null 元素；参数错误无 cause、失败前 `out` 0 字节；错误消息方法名参数分别为 `readAll` / `read` / `write` / `writer` / `template` / `fillTemplate`。

## 离线样本与新增用例约定

- 样本全部在内存中生成，不落盘、不提交二进制：`SampleFactory.xlsx(rows)` / `xls(rows)` / `template(rows[, sheetName])` / `xlsTemplate(rows)` 生成对应格式字节，`rawRows(xlsx)` 读取原始单元格文本；测试行模型使用 `OrderRow` / `UserRow` / `IndexedRow` 等业务视角命名，不使用无义名；URL 字面量只用 `127.0.0.1` / `localhost`。
- 新增公共行为用例须同步 `docs/design.md` 契约与 `README.md` 用法；修改门禁须先改设计决策，`ArchitectureBoundaryTest` 14 例不得放宽；新增根包公共类型须先改设计契约再同步门禁 ⑤⑥ 与 `PublicApiContractTest`（当前根包精确 5 类型：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`）。
- 无效模板用例按场景 14 逐字断言消息，同时断言 `cause` 为最内层原始异常、`out` 0 字节、模板流与输出流未关闭；成功路径断言输出 `PK` 本地头、可读回与调用方流未关闭。
- 依赖口径由 `dependency:tree` 人工核对：除 `easyexcel:3.3.2`（`optional`）及其传递项 / `junit:4.13.2`（`test`）外出现任何条目即视为依赖失控。

## 验证结果

- `mvn clean verify`：111 例全通过（0 失败 / 0 错误 / 0 跳过），含架构门禁 14 例与公共 API 契约 11 例。
- 主 JAR 全部 class major 52；`mvn dependency:tree` 仅允许清单（`easyexcel:3.3.2` optional 及其传递项 + `junit:4.13.2` test）。
- 根包公共类型精确 5 个（`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`），与门禁 ⑤⑥ 及 `PublicApiContractTest` 一致；模块文档术语统一为 `ExcelUtil` / `ExcelSession`。
- demo 侧由 `ExcelDemoService` 调用 `ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession`，页面与 README 术语一致。
