# aifei-excel 测试文档

> 版本：1.0.0-SNAPSHOT ｜ 关联：`docs/design.md`（设计依据）、`README.md`（使用说明）

本文面向测试维护者：说明测试结构、覆盖清单、AC ↔ GWT 覆盖台账、离线样本、运行方式与新增约定。契约口径见 `docs/design.md`，开发约束见模块 `AGENTS.md`，使用者用法见 `README.md`。

## 运行方式

命令一律在模块根 `aifei-excel/` 执行（架构门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                    # 必须 Failures: 0 / Errors: 0 / Skipped: 0
mvn test -Dtest=ArchitectureBoundaryTest            # 仅跑架构门禁（14 例）
mvn test -Dtest=ExcelReadTest#read_defaultBatchSize_isOneThousand  # 单方法
mvn dependency:tree                                 # 断言：仅 easyexcel:3.3.2（optional）及其传递项 + junit（test）
javap -verbose target/classes/cn/hg/aifei/excel/Excel.class | findstr "major version"   # 期望 52（Windows；Linux/Git Bash 用 grep）
```

**零外部依赖 / 零联网**：全部用例离线可跑。`.xlsx`、模板与 `.xls` 样本均由测试用 EasyExcel 在内存中现场生成（`support/SampleFactory` 的 `xlsx(...)` / `xls(...)` / `template(...)` / `xlsTemplate(...)`），不提交二进制样本到仓库、不落盘；`SampleFactory.rawRows(...)` 仅用于读取 xlsx 原始单元格文本以断言静态区、页脚与哨兵值。门禁 ⑭ 扫描 `src/test/java` 断言 URL 字面量 host 只能是 `127.0.0.1` / `localhost`。EasyExcel 传递的 `slf4j-api` 无绑定时打印一条 NOP 提示，不影响结果。

## 实测计数

`mvn clean verify` → **`Tests run: 101 / Failures: 0 / Errors: 0 / Skipped: 0`**（`BUILD SUCCESS`，编译 `source`/`target` 1.8，主 JAR class major = 52）。构成为 **门禁 14 例 + 功能 87 例**。原 `XlsRejectionTest`（`.xls` 读拒绝用例）已整体删除，其非 mark 流可读覆盖迁入 `ExcelReadTest`。

| 测试类 | 例数 | 类型 |
| --- | --- | --- |
| `ArchitectureBoundaryTest` | 14 | 架构门禁（源码文本扫描，断言集合与例数不变） |
| `AnnotationMappingTest` | 12 | 单元（注解映射 / §6 规则；含真实 `.xls` 样本读回） |
| `ExcelExceptionTest` | 9 | 单元（异常三段 / §7.5 场景 1–13、16–22 逐字消息与 cause 策略 / 隔离加载读与模板入口） |
| `ExcelKitTest` | 6 | 单元（一次性便捷门面 / §5.2） |
| `ExcelReadTest` | 12 | 集成（流式读 / §7.3；含真实 `.xls` 三入口读回、非 mark 流、空内容与截断 `.xls`） |
| `ExcelWriteTest` | 8 | 集成（流式写 / §7.4，含 PK 字节头与 `LocalTime` 往返） |
| `PublicApiContractTest` | 10 | 契约（公共面签名 / 注解形状 / class major 52 / pom / 无 SPI 文件） |
| `TemplateExportTest` | 12 | 集成（模板导出闭环 / §5.1、§5.2、§6.6、§7.6；含真实 `.xls` 模板失败场景 16） |
| `TemplateExceptionTest` | 18 | 异常（模板入参 / 无效模板场景 16 / 会话状态 / 依赖缺失 / IO 包装） |

支撑类（`src/test/java/cn/hg/aifei/excel/support/`，不含独立用例）：`SampleFactory`（xlsx / xls / 模板 / xls 模板样本与 xlsx 原始行读取，业务视角命名）、`OrderRow`（订单号 / 金额，读取回归与模板导出共用）、`UserRow`、`IndexedRow`；禁 `foo` / `bar` / `test` 无义命名，不提交二进制。

## 架构门禁（14 例）

`ArchitectureBoundaryTest` 在模块根执行，扫描 `src/main/java`（`testSourcesOfflineOnly` 扫 `src/test/java`）全部 `.java`，按源码文本断言（路径归一化、注释剥离后匹配），**不得放宽或绕过**；本次增量未修改该类：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| ① | `easyExcelOnlyInAdapter` | `import com.alibaba.` / `import org.apache.poi.` 只允许在 `internal/easyexcel/` 下（含 `ExcelTemplateAdapter` / `RowMapper` 等适配层类型） |
| ② | `noFrameworkReference` | 全模块零 `import cn.aifei.`（无接入包、无 log 例外） |
| ③ | `noWebOrSqlInLibrary` | 全模块零 `import io.undertow.` / `import java.sql.` |
| ④ | `noSlf4jBinding` | 全模块零 `import org.slf4j.`；pom 不声明日志绑定 |
| ⑤ | `publicSurfaceExact` | 根包直接子 `.java` 精确 5 且文件名集合精确等于 `Excel` / `ExcelKit` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`（模板方法扩展在既有类型内，不新增根包类型） |
| ⑥ | `publicSignaturesNoThirdParty` | 5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量 |
| ⑦ | `noSqlOrJdbcInPom` | pom 零 `java.sql` / JDBC 驱动 / 连接池坐标 |
| ⑧ | `java8Compatibility` | 零 Java 8 后语法 / API（含 `instanceof` 模式匹配） |
| ⑨ | `noServiceProvider` | 零 `ServiceLoader` / `META-INF/services` / `converterClass` |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 只允许在 `internal/easyexcel/ExcelDeps.java` |
| ⑪ | `annotationShapeExact` | `ExcelColumn` 仅 `value` / `index` 两属性；`ExcelIgnore` 无属性 |
| ⑫ | `batchSizeDefaultOnlyInExcel` | 默认批大小 `1000` 字面量只允许在根包 `Excel.java` |
| ⑬ | `errorMessagesOnlyInErrors` | 消息前缀 `excel: ` 只允许在 `internal/easyexcel/ExcelErrors.java`（测试断言除外），含模板读取 / 解析全部新增消息（场景 16–22） |
| ⑭ | `testSourcesOfflineOnly` | 测试源码 URL 字面量 host 只能是 `127.0.0.1` / `localhost` |

**门禁执行记录**：`mvn test -Dtest=ArchitectureBoundaryTest` → `Tests run: 14, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

**门禁外构建期断言（实测）**：

- **class major 52**：`javap -verbose` 抽查 `Excel` / `ExcelKit` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` / `BatchReadListener` / `ExcelTemplateAdapter` / `ExcelReaderAdapter` / `ExcelWriterAdapter` / `RowMapper` / `ExcelErrors` / `ExcelDeps` / `FieldMeta` 全部为 `major version: 52`（另含 `ExcelReaderAdapter$NonClosingInputStream`）；`ExcelFormatDetector` 已删除，不再是主 JAR 类型。`PublicApiContractTest#mainClasses_majorVersionIsJava8` 校验 11 个类的 class major 52。
- **`mvn dependency:tree`**：根为 `io.github.gollyhu:aifei-excel:jar:1.0.0-SNAPSHOT`；仅 `com.alibaba:easyexcel:jar:3.3.2`（pom 中 `optional`）及其传递项（`easyexcel-core` / `easyexcel-support` / `poi:4.1.2` / `poi-ooxml:4.1.2` / `poi-ooxml-schemas:4.1.2` / `xmlbeans:3.1.0` / `commons-*` / `ehcache:3.9.9` / `commons-io:2.11.0` / `curvesapi:1.06` / `SparseBitSet:1.2` / `slf4j-api:1.7.32`（仅 API）等）与 `junit:junit:jar:4.13.2:test`（传递 `hamcrest-core:1.3:test`）；无 `cn.aifei` 依赖、无日志绑定实现、无 JDBC / 连接池。

## 功能覆盖清单（87 例）

| 测试类 | 覆盖点与用例 | 契约依据 |
| --- | --- | --- |
| `AnnotationMappingTest`（12） | `defaultFields_joinByNameAndValueHeader` 默认字段名 / `value` 表头与 `@ExcelIgnore` 排除 / `xlsSample_isReadable` 真实 `.xls` 样本读回 2 行且逐字段一致、`@ExcelIgnore` 不参与 / `unannotatedField_matchesHeaderVerbatimOnly` 不转下划线 / `headerMatch_isCaseSensitive` 表头严格相等 / `columnValue_asHeader_andIndexOverridesHeaderNameOnRead` `index` 优先于表头名且写侧 `value` 作表头 / `excelIgnore_precedesExcelColumn_andDoesNotOccupyIndex` / `duplicatedHeader_throwsConvertError`（场景 8）/ `missingColumn_fieldKeepsJavaDefault` / `duplicatedColumnIndex_throwsOnBuild`（场景 9）/ `allFieldsIgnored_writeOnlyHeader_readNoThrow`（场景 11）/ `unsupportedFieldType_throwsOnWrite`（场景 10）/ `badCellValue_throwsConvertErrorWithLocation`（场景 7） | §6 全部规则 |
| `ExcelExceptionTest`（9） | `constructors_keepMessageAndCause` 两构造器语义 / `read_nullArguments_exactMessages`、`writer_nullArguments_exactMessages` / `batchSize_nonPositive_exactMessages`（场景 2）/ `negativeExplicitIndex_treatedAsUnspecified_notError`（场景 4）/ `easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader` 隔离类加载缺 EasyExcel 覆盖 `ExcelKit.readAll`、`Excel.template`、`ExcelKit.fillTemplate`（场景 12）/ `ioAndConvertFailures_preserveCause`（场景 6 / 7）/ `templateStateAndNullElementScenes17To21_exactMessagesWithoutCause`（场景 17–21）/ `templateFormatScene16And22_exactMessagesAndCausePolicy` 真实 `.xls` 模板、非 Excel 字节、截断 xlsx 均场景 16 逐字消息且最内层 cause 为原始异常（`OLE2NotOfficeXmlFileException` / `NotOfficeXmlFileException` / `IOException`），模板流读取失败场景 22 保留原始 `IOException` | §5.3 / §7.5 |
| `ExcelKitTest`（6） | `readAll_emptyFile_returnsEmptyList` / `readAll_smallFile_returnsAllRowsInOrder` / `write_syntaxSugar_roundTripsWithSheetName` / `readAll_andWrite_doNotCloseCallerStreams` / `readAll_nullArguments_throwArgumentError` / `write_nullArguments_throwArgumentError`（场景 1） | §5.2 |
| `ExcelReadTest`（12） | `read_customBatchSize_deliversBatchesInOrderWithTail` / `read_defaultBatchSize_isOneThousand` / `read_consumerThrows_wrappedWithCauseAndBatchIndex`（场景 5）/ `read_doesNotCloseInputStream` / `read_ioFailure_wrappedAsIoError`（场景 6）/ `read_prefixIoFailure_wrappedAsIoErrorWithCause`（读取期 `IOException` 还原为 cause）/ `read_xls_deliversRowsThroughAllThreeEntryPoints`（真实 `.xls` 经 `ExcelKit.readAll`、`Excel.read` 两参与四参全部读回 5 行、行序与逐字段值一致、分批 `[1 批 5 行]` 与 `[2, 2, 1]`、三入口流均未关闭）/ `read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` / `read_nonMarkStream_xlsxBytes_readsThrough` / `read_emptyContent_wrappedAsIoErrorWithCause`（空内容场景 6，最内层 cause 为 `EmptyFileException`，回调 0 次）/ `read_truncatedXls_wrappedAsIoErrorWithCause`（截断 `.xls` 场景 6，最内层 cause 可读）/ `read_twelveThousandRows_batchCountCorrect_andReleasesPastBatches` | §5.1 / §7.3 / §7.5 |
| `ExcelWriteTest`（8） | `writer_multipleWriteAppendInOrder_headerWrittenOnce` / `writer_finishWithoutWrite_stillEmitsHeaderOnly` / `writer_nullOrEmptyRows_areNoOp` / `writer_finishAndClose_areIdempotent` / `writer_doesNotCloseOutputStream` / `writer_writeAfterFinish_throwsWriterFinished`（场景 3）/ `writer_flushFailure_wrappedAsFinishIoError`（场景 13）/ `writer_localTimeField_roundTrips`（PK 头断言与 `LocalTime` 往返一致） | §5.1 / §7.4 / §7.5 |
| `PublicApiContractTest`（10） | `rootPackage_hasExactlyFivePublicTopLevelTypes` / `excel_signaturesMatchSectionFiveExactly`（10 公共方法、2 私有构造）/ `excelKit_signaturesMatchSectionFiveExactly`（5 公共方法、1 私有构造）/ `publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters`（无 checked throws、无 `excelType` / `format` 参数）/ `excelException_twoPublicConstructorsOnly` / `annotations_runtimeFieldTargetAndShapeExact` / `publicSignatures_noThirdPartyOrFrameworkTypes` / `mainClasses_majorVersionIsJava8`（11 个类，已移除 `ExcelFormatDetector`）/ `pom_zeroAifeiDependency_easyExcelOptional_junitTest` / `noServiceProviderFiles` | §5 / §9 / §10 |
| `TemplateExportTest`（12） | `template_fillList_outputsXlsxAndRoundTripsWithStaticHeader` 列表填充闭环与读回 / `template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea` 同会话 2+3 多批追加且静态区不重复 / `template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent` 空列表合法且读回 0 数据行 / `template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` 占位符按字段名原样、排除字段哨兵不出现、字段 null 留空 / `template_namedSheet_outputsPkAndRoundTrips` / `template_successPath_doesNotCloseTemplateOrOutputStreams` 成功路径流不关闭 / `template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected` 建会话 `out` 0 字节、`finish`/`close` 幂等、结束后 `fill`（场景 18）/ `fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` / `template_footerRow_pushedDownAcrossBatches` 页脚下推（`forceNewRow=true`）/ `template_localTimeField_fillRoundTrips` / `template_finishWithoutFill_outputsTemplateVerbatim` / `template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` 真实 `.xls` 模板经 `Excel.template` 与 `ExcelKit.fillTemplate` 均在创建会话时抛场景 16（最内层 cause `OLE2NotOfficeXmlFileException`，消息逐字含最内层原因、不含 `.xlsx` 限定），`out` 0 字节、模板流与输出流均未关闭 | §5.1 / §5.2 / §6.6 / §7.6 |
| `TemplateExceptionTest`（18） | `template_nullArguments_exactMessagesWithoutCauseAndNoOutput` / `fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` / `fill_nullRowsOrNullElement_exactMessagesAndNoOutput`（场景 1 / 21，`out` 0 字节）/ `template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession`（场景 10，失败后会话终止、再 `fill` 场景 18、`finish` 不写出）/ `template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput`（场景 9）/ `template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen` 真实 `.xls` 模板经 `Excel.template` 与 `ExcelKit.fillTemplate` 均场景 16、最内层 cause `OLE2NotOfficeXmlFileException`、`out` 0 字节、两流未关闭 / `template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen`（`NotOfficeXmlFileException`）/ `template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen`（`EmptyFileException`）/ `template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen`（`IOException`）/ `template_truncatedXls_throwsScene16WithOle2CauseAndStreamsOpen`（`OLE2NotOfficeXmlFileException`）/ `template_validationFailure_doesNotCloseStreams` / `template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput`（场景 12，非 `NoClassDefFoundError`，`out` 0 字节）/ `template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession`（场景 6，会话终止）/ `template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen` / `template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause`（场景 13，cause 链保留原始 `IOException`）/ `template_sheetNotFound_throwsScene17MessageAndZeroOutput`（场景 17）/ `sessionTypeMixUp_throwsScene19AndScene20WithZeroOutput`（场景 19 / 20）/ `templateReadIoFailure_wrappedAsScene22WithCauseAndStreamsOpen`（场景 22，原始 `IOException` 为 cause、两流未关闭） | §5.1 / §5.2 / §7.5 / §7.6 |

## 实测行为要点（EasyExcel 3.3.2）

以下均由上列用例实际执行验证：

- **`.xls` 读入**：`SampleFactory.xls(...)`（`ExcelTypeEnum.XLS`）生成的真实 `.xls` 以 OLE2 头 `D0 CF 11 E0` 起始；`ExcelKit.readAll`、`Excel.read` 两参（默认 `batchSize=1000`）与四参均成功读回，行数 / 顺序 / 逐字段值一致，分批与末批兜底符合既有规则；无法 `mark` / `reset` 的流同样可读；三入口读后调用方 `in` 均未关闭（读路径以 `NonClosingInputStream` 包装，屏蔽内核 `.xls` 路径关闭入参流）。
- **空内容与截断 `.xls` 读入**：空内容（0 字节）抛场景 6 `ExcelException`，`cause` 为内核 `ExcelCommonException`，最内层为 `org.apache.poi.EmptyFileException`；截断 `.xls` 抛场景 6，`cause` 为 `IndexOutOfBoundsException: Block 3 not found`，最内层可读；均为 `ExcelException`、不泄漏裸内核异常。
- **`.xls` 模板**：不指定 `excelType` 时内核按 OOXML 解析模板，真实 `.xls` 模板与截断 `.xls` 模板均在 `Excel.template` / `ExcelKit.fillTemplate` 创建会话阶段抛场景 16，消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`，`cause` 直接为最内层 `org.apache.poi.openxml4j.exceptions.OLE2NotOfficeXmlFileException`；`out` 0 字节，模板流与输出流未关闭。
- **其他无效模板（场景 16）**：非 Excel 字节（`not an excel`）最内层 `NotOfficeXmlFileException`；空模板（0 字节）`EmptyFileException`；截断 xlsx 最内层 `IOException: Truncated ZIP file`；消息均带最内层原因且不含 `.xlsx` 限定。
- **`.xlsx` 模板与写出**：`.xlsx` 模板填充成功、默认产出以 `PK`（`50 4B 03 04`）起始且可读回；`Excel.writer` / `ExcelKit.write` 默认产出同样为 `.xlsx`（内核默认行为，模块无格式选择参数）。

## AC ↔ GWT ↔ 用例 ↔ 结果

| AC | GWT / 增量项 | 承载用例 | 结果 |
| --- | --- | --- | --- |
| AC-01 | GWT-T14 / 原① | `ArchitectureBoundaryTest#publicSurfaceExact` / `#publicSignaturesNoThirdParty` + `PublicApiContractTest#rootPackage_hasExactlyFivePublicTopLevelTypes` | 通过 |
| AC-02 | GWT-T14 / T25 | `PublicApiContractTest#excel_signaturesMatchSectionFiveExactly` / `#excelKit_signaturesMatchSectionFiveExactly` / `#publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters` / `#publicSignatures_noThirdPartyOrFrameworkTypes` + 门禁 ⑥ | 通过 |
| AC-03 | 原②⑥ | `ArchitectureBoundaryTest#noServiceProvider` / `#annotationShapeExact` + `PublicApiContractTest#annotations_runtimeFieldTargetAndShapeExact` / `#excelException_twoPublicConstructorsOnly` | 通过 |
| AC-04 | GWT-T05 | `AnnotationMappingTest`（12 例）+ `TemplateExportTest#template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` | 通过 |
| AC-05 | GWT-T21 / T22 / 原③④⑤ | `ExcelReadTest`（12 例，含 `#read_xls_deliversRowsThroughAllThreeEntryPoints` / `#read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` / `#read_nonMarkStream_xlsxBytes_readsThrough` / `#read_twelveThousandRows_batchCountCorrect_andReleasesPastBatches`）+ `AnnotationMappingTest#xlsSample_isReadable` | 通过 |
| AC-06 | GWT-T25 / T18 / 原③⑤ | `ExcelWriteTest`（8 例，含 PK 头与 `LocalTime` 往返）+ `ExcelKitTest#write_syntaxSugar_roundTripsWithSheetName` | 通过 |
| AC-07 | GWT-T21 / T26 / 原③⑨ | `ExcelKitTest`（6 例）+ `ExcelReadTest#read_xls_deliversRowsThroughAllThreeEntryPoints` + `TemplateExportTest#fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` + 文档检查（内存边界声明） | 通过 |
| AC-08 | GWT-T04 / T06 / T13 / T23 / T24 / 原⑤ | `ExcelExceptionTest`（9 例，含 `#templateFormatScene16And22_exactMessagesAndCausePolicy`）+ `TemplateExceptionTest`（18 例，含全部场景 16 用例）+ `ExcelReadTest#read_emptyContent_wrappedAsIoErrorWithCause` / `#read_truncatedXls_wrappedAsIoErrorWithCause` + `ArchitectureBoundaryTest#errorMessagesOnlyInErrors` | 通过 |
| AC-09 | GWT-T15 / 原⑥ | 门禁 ②④⑦ + `mvn dependency:tree`（仅 `easyexcel:3.3.2`（optional）及其传递项 + `junit:4.13.2`（test）；无 `cn.aifei`、无日志绑定、无 JDBC / 连接池） | 通过 |
| AC-10 | GWT-T14 / T15 / T28 / 原⑥⑧ | `ArchitectureBoundaryTest#java8Compatibility` + `PublicApiContractTest#mainClasses_majorVersionIsJava8` + `javap` 抽查（13 个类均 major 52，已不含 `ExcelFormatDetector`） | 通过 |
| AC-11 | GWT-T15 / T28 / 原⑥ | `mvn test -Dtest=ArchitectureBoundaryTest` → 14 例全绿（`ArchitectureBoundaryTest.java` 未修改） | 通过 |
| AC-12 | 原⑦ | demo 页面核对：`aifei-excel-demo/src/main/webapp/view/excel/index.html` 第 17、41 行恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」文案，第 45 行 `accept=".xlsx,.xls"`；既有 demo 端点实测记录沿用（本次增量未改 demo 其他文件） | 通过（文案与选择器核对） |
| AC-13 | GWT-T28 / 原⑧ | `mvn clean verify` → `Tests run: 101 / Failures: 0 / Errors: 0 / Skipped: 0`，`BUILD SUCCESS`，与本文计数一致 | 通过 |
| AC-14 | GWT-T26 / T27 / 原⑨ | README / design / testing / AGENTS / CHANGELOG + 根 README 文件与内容检查（见「文档口径核对」） | 通过 |
| AC-15 | GWT-T01 | `TemplateExportTest#template_fillList_outputsXlsxAndRoundTripsWithStaticHeader` / `#template_namedSheet_outputsPkAndRoundTrips` | 通过 |
| AC-16 | GWT-T02 / T03 | `TemplateExportTest#template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea` / `#template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent` / `#template_footerRow_pushedDownAcrossBatches` | 通过 |
| AC-17 | GWT-T04 / T05 / T06 | `TemplateExceptionTest#template_nullArguments_exactMessagesWithoutCauseAndNoOutput` / `#fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` / `#fill_nullRowsOrNullElement_exactMessagesAndNoOutput` / `#template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession` / `#template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput` + `TemplateExportTest#template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` | 通过 |
| AC-18 | GWT-T23 / T24 | `TemplateExceptionTest#template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen` / `#template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen` / `#template_truncatedXls_throwsScene16WithOle2CauseAndStreamsOpen` / `#template_sheetNotFound_throwsScene17MessageAndZeroOutput` + `TemplateExportTest#template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` | 通过 |
| AC-19 | GWT-T23 / T25 / T11 | `TemplateExportTest#template_successPath_doesNotCloseTemplateOrOutputStreams` / `#template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected` / `#template_finishWithoutFill_outputsTemplateVerbatim` / `#fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` / `#template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` + `TemplateExceptionTest#sessionTypeMixUp_throwsScene19AndScene20WithZeroOutput` / `#template_validationFailure_doesNotCloseStreams` + `PublicApiContractTest#publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters` | 通过 |
| AC-20 | GWT-T12 / T13 | `TemplateExceptionTest#template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput` / `#template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession` / `#template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen` / `#template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause` + `ExcelExceptionTest#easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader` | 通过 |
| AC-21 | GWT-T14 / T15 | `ArchitectureBoundaryTest`（14 例）+ `PublicApiContractTest`（10 例）+ `mvn dependency:tree` + `javap` 抽查 | 通过 |
| AC-22 | GWT-T21 / T22 / T18 | `ExcelReadTest`（12 例，含真实 `.xls` 三入口、非 mark 流、空内容与截断 `.xls` 场景 6）+ `AnnotationMappingTest#xlsSample_isReadable` + `ExcelWriteTest` + `ExcelKitTest` | 通过 |
| AC-23 | GWT-T26 / T27 | 文档口径检查：README / design / testing / AGENTS / CHANGELOG / 根 README / demo 页面（见「文档口径核对」） | 通过 |
| AC-24 | GWT-T28 | `mvn clean verify` 101 / 0 / 0 / 0 + 测试计数与本文一致 + GWT-T01…T28 台账（见下） | 通过 |
| AC-25 | GWT-T21 | `ExcelReadTest#read_xls_deliversRowsThroughAllThreeEntryPoints`（三入口不抛异常、行数 / 顺序 / 逐字段一致、两参与四参分批 `[5]` 与 `[2, 2, 1]`、流未关闭）/ `#read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` | 通过 |
| AC-26 | GWT-T22 | `ExcelReadTest#read_customBatchSize_deliversBatchesInOrderWithTail` / `#read_defaultBatchSize_isOneThousand` / `#read_nonMarkStream_xlsxBytes_readsThrough` / `#read_doesNotCloseInputStream` + `ExcelKitTest`（6 例）+ `AnnotationMappingTest`（12 例） | 通过 |
| AC-27 | GWT-T23 | `TemplateExportTest#template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` + `TemplateExceptionTest#template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen`（场景 16 逐字消息、最内层 cause `OLE2NotOfficeXmlFileException`、非旧拒绝消息、两流未关闭） | 通过 |
| AC-28 | GWT-T24 | `TemplateExceptionTest#template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen` / `#template_truncatedXls_throwsScene16WithOle2CauseAndStreamsOpen` / `#template_validationFailure_doesNotCloseStreams` | 通过 |
| AC-29 | GWT-T25 | `ExcelWriteTest`（8 例，PK 头、读回逐字段一致、`out` 未关闭）+ `ExcelKitTest#write_syntaxSugar_roundTripsWithSheetName` + `PublicApiContractTest#publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters` / `#excel_signaturesMatchSectionFiveExactly` | 通过 |
| AC-30 | GWT-T26 | 文档口径核对：模块 README / AGENTS / CHANGELOG / 根 README / demo 页面均为 xls / xlsx 自动识别口径，无旧格式收紧口径与兼容性变更定性残留（见「文档口径核对」） | 通过 |
| AC-31 | GWT-T27 | `README.md` 模板章节与 `CHANGELOG.md` 当前 `[1.0.0]` 条目按 EasyExcel 3.3.2 实际支持范围说明模板格式，模板功能说明齐全（见「文档口径核对」） | 通过 |
| AC-32 | GWT-T28 | `mvn clean verify` = `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；模板导出、公共 API 契约、`.xlsx` 读写回归通过；GWT-T21–T27 新增 / 调整用例通过；本文计数与台账同步 | 通过 |

## GWT ↔ 用例台账（GWT-T01…T28）

| GWT | 状态 | 承载用例 / 证据 | 结果 |
| --- | --- | --- | --- |
| GWT-T01 | 保留 | `TemplateExportTest#template_fillList_outputsXlsxAndRoundTripsWithStaticHeader` | 通过 |
| GWT-T02 | 保留 | `TemplateExportTest#template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea` | 通过 |
| GWT-T03 | 保留 | `TemplateExportTest#template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent` | 通过 |
| GWT-T04 | 保留 | `TemplateExceptionTest#template_nullArguments_exactMessagesWithoutCauseAndNoOutput` / `#fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` / `#fill_nullRowsOrNullElement_exactMessagesAndNoOutput` | 通过 |
| GWT-T05 | 保留 | `TemplateExportTest#template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` | 通过 |
| GWT-T06 | 保留 | `TemplateExceptionTest#template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession` / `#template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput` | 通过 |
| GWT-T07 | 已撤销 | 原 `.xls` 模板拒绝口径已撤销，由 GWT-T23 覆盖（场景 16） | 不适用 |
| GWT-T08 | 已并入 T23 / T24 | 非 Excel / 截断模板统一 `ExcelException`、保留 cause 的核心约束由 `TemplateExceptionTest` 场景 16 用例覆盖 | 通过（并入） |
| GWT-T09 | 保留（默认产出 `.xlsx`） | `TemplateExportTest#template_fillList_outputsXlsxAndRoundTripsWithStaticHeader` / `#template_namedSheet_outputsPkAndRoundTrips` / `#template_finishWithoutFill_outputsTemplateVerbatim` + `PublicApiContractTest#publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters` | 通过 |
| GWT-T10 | 保留 | `TemplateExportTest#template_successPath_doesNotCloseTemplateOrOutputStreams` / `#template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` + `TemplateExceptionTest#template_validationFailure_doesNotCloseStreams` / 各场景 16 用例断言的流未关闭 | 通过 |
| GWT-T11 | 保留 | `TemplateExportTest#template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected` / `#fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` | 通过 |
| GWT-T12 | 保留 | `TemplateExceptionTest#template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput` + `ExcelExceptionTest#easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader` | 通过 |
| GWT-T13 | 保留 | `TemplateExceptionTest#template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession` / `#template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen` / `#template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause` | 通过 |
| GWT-T14 | 保留 | `ArchitectureBoundaryTest` ⑤⑥⑧ + `PublicApiContractTest`（10 例）+ `javap`（13 类 major 52）+ `dependency:tree` | 通过 |
| GWT-T15 | 保留 | `ArchitectureBoundaryTest`（14 例）+ `PublicApiContractTest`（10 例）+ `dependency:tree` | 通过 |
| GWT-T16 | 已撤销 | 原 `.xls` 读拒绝口径已撤销，由 GWT-T21 覆盖 | 不适用 |
| GWT-T17 | 已撤销 | 原 `.xls` 读拒绝口径已撤销，由 GWT-T21 覆盖 | 不适用 |
| GWT-T18 | 保留（`.xlsx` 回归） | `ExcelReadTest`（xlsx 分批 / 默认 1000 / 流不关闭 / 回调异常）+ `AnnotationMappingTest` + `ExcelWriteTest` + `ExcelKitTest` | 通过 |
| GWT-T19 | 已撤销 | 原文档格式收紧口径已撤销，由 GWT-T26 / T27 覆盖 | 不适用 |
| GWT-T20 | 由 T28 承接 | `mvn clean verify` = 101 / 0 / 0 / 0、`BUILD SUCCESS` | 通过 |
| GWT-T21 | 保留（新增实测） | `ExcelReadTest#read_xls_deliversRowsThroughAllThreeEntryPoints` / `#read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` | 通过 |
| GWT-T22 | 保留（回归） | `ExcelReadTest`（xlsx 用例）+ `ExcelKitTest` + `AnnotationMappingTest` | 通过 |
| GWT-T23 | 保留（新增实测） | `TemplateExportTest#template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` + `TemplateExceptionTest#template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen` | 通过 |
| GWT-T24 | 保留（新增实测） | `TemplateExceptionTest#template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen` / `#template_truncatedXls_throwsScene16WithOle2CauseAndStreamsOpen` | 通过 |
| GWT-T25 | 保留（实测） | `ExcelWriteTest`（8 例）+ `ExcelKitTest#write_syntaxSugar_roundTripsWithSheetName` + `PublicApiContractTest#publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters` / `#excel_signaturesMatchSectionFiveExactly` | 通过 |
| GWT-T26 | 保留（实测核对） | 文档口径核对：模块 README / AGENTS / CHANGELOG / 根 README / demo 页面 | 通过 |
| GWT-T27 | 保留（实测核对） | `README.md` 模板章节 + `CHANGELOG.md` 当前 `[1.0.0]` 条目 | 通过 |
| GWT-T28 | 保留（实测） | `mvn clean verify` 101 / 0 / 0 / 0 + 本文实测计数、测试类表、用例清单与 AC / GWT 台账 | 通过 |

## 文档口径核对（GWT-T26 / T27）

核对文件：模块 `README.md`、`AGENTS.md`、`CHANGELOG.md`、仓库根 `README.md`、`aifei-excel-demo/src/main/webapp/view/excel/index.html`、`docs/design.md`、`docs/testing.md`（本节）。历史只读 `docs/prd.md` 第 1–21 节与 `docs/design.md` 第 15 章历史留痕不计入现行口径。

- **格式口径恢复**：模块 README（摘要 / 流所有权与格式段 / FAQ 第 4、12 条）、根 README 模块总览与功能段、AGENTS「格式交内核」、CHANGELOG 首版说明与「兼容性」段、demo 页面第 17 / 41 行均声明「读入支持 `.xls` / `.xlsx`，由内核按文件签名（内容）自动识别，模块不前置判定或拦截」；demo 文件选择器恢复 `accept=".xlsx,.xls"`。
- **模板导出口径**：README 模板章节、CHANGELOG 当前条目、AGENTS 行为契约与 `docs/design.md` 一致——模板格式交 EasyExcel 处理，当前 3.3.2 可填充 `.xlsx` 模板，`.xls` 模板交内核处理失败统一 `ExcelException`（保留 cause），不承诺填充；占位符、多批追加、空列表 / null 语义、流所有权、会话生命周期与非流式内存模型说明齐全。
- **旧口径清理**：CHANGELOG 当前 `[1.0.0]` 条目无兼容性收紧定性或迁移要求；模块 README / AGENTS / CHANGELOG / 根 README / demo 页面均未检出单一格式限定、`.xls` 被拒绝或不支持的声明、模板导出缺失及另存转换类迁移表述；也未检出旧内部实现名与旧异常消息残留。版本保持 `1.0.0-SNAPSHOT`（`pom.xml` 第 9 行、README 坐标与 CHANGELOG 一致）。
- **关键词扫描**：对上述文件检索旧口径关键词、旧类名 / 旧消息片段与模板导出缺失表述，命中均为正面说明（如「模块不做格式魔数或 ZIP 结构校验，不输出格式拒绝消息」「无模板导出仍用 `Excel.writer`」的用法说明），无旧口径残留。

## 新增用例约定

- 新增公共行为用例须同步 `docs/design.md`（契约）与 `README.md`（用法）；改门禁须先改设计决策，`ArchitectureBoundaryTest` 14 例不得放宽。
- 测试 POJO 用业务视角命名；样本一律在内存或 `target/` 现场生成，不提交二进制：模板样本 = 静态表头行 + `{.字段名}` 占位符行 + 可选页脚（`SampleFactory.template` 生成 xlsx、`SampleFactory.xlsTemplate` 生成 xls）；`.xls` 样本（`SampleFactory.xls`）用于读取回归（三入口读回一致、非 mark 流可读、流不关闭）与 `.xls` 模板失败（场景 16）用例；URL 字面量只用 `127.0.0.1` / `localhost`。
- 模板无效类用例按 `docs/design.md` §7.5 场景 16 逐字断言 `excel: template is not a valid excel file, cause: {causeMsg}`，同时断言 `cause` 为最内层原始异常（`OLE2NotOfficeXmlFileException` / `NotOfficeXmlFileException` / `EmptyFileException` / `IOException`）、`out` 0 字节、模板流与输出流未关闭。
- 门禁外依赖口径由 `dependency:tree` 人工核对：除 `easyexcel:3.3.2`（`optional`）及其传递项 / `junit:4.13.2`（`test`）外出现任何条目即依赖失控；本模块零 `cn.aifei` 依赖。
- 模板用例的异常断言按 `docs/design.md` §7.5 逐字消息与 cause 策略核对；成功路径断言输出 `PK` 本地头、可读回与调用方流未关闭。
