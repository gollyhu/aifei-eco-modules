# aifei-excel 测试文档

> 版本：1.0.0-SNAPSHOT ｜ 关联：`docs/design.md`（契约事实来源）、`README.md`（使用说明）、`AGENTS.md`（开发约束）

本文面向测试维护者：说明运行方式、实测计数、测试类与功能覆盖、架构门禁、GWT 覆盖台账、关键实测行为与离线样本口径。

## 运行方式

命令一律在模块根 `aifei-excel/` 执行（架构门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                    # 必须 Failures: 0 / Errors: 0 / Skipped: 0
mvn test -Dtest=ArchitectureBoundaryTest            # 仅跑架构门禁（14 例）
mvn test -Dtest=PublicApiContractTest               # 仅跑公共 API 契约（11 例）
mvn dependency:tree                                 # 断言：仅 easyexcel:3.3.2（optional）传递项 + junit:4.13.2（test）
javap -verbose target/classes/cn/hg/aifei/excel/ExcelUtil.class | findstr "major version"   # 期望 52
```

**零外部依赖 / 零联网**：全部用例离线可跑。`.xlsx`、`.xls`、模板与 `.xls` 模板样本均由测试用 EasyExcel 在内存中现场生成（`support/SampleFactory` 的 `xlsx(...)` / `xls(...)` / `template(...)` / `xlsTemplate(...)`），不提交二进制样本、不落盘；`SampleFactory.rawRows(...)` 仅用于读取 xlsx 原始单元格文本，以断言静态区、页脚与哨兵值。门禁 ⑭ 断言测试源码 URL 字面量 host 只能是 `127.0.0.1` / `localhost`。EasyExcel 传递的 `slf4j-api` 无绑定时打印一条 NOP 提示，不影响结果。

## 实测计数

`mvn clean verify` → **`Tests run: 110, Failures: 0, Errors: 0, Skipped: 0`**（`BUILD SUCCESS`，编译 `source` / `target` 1.8，主 JAR class major = 52）。构成为 **门禁 14 例 + 功能与契约 96 例**。

| 测试类 | 例数 | 类型与覆盖要点 |
| --- | --- | --- |
| `ArchitectureBoundaryTest` | 14 | 架构门禁（源码文本扫描，14 条断言，精确 5 个根包公共类型） |
| `AnnotationMappingTest` | 12 | 单元（注解映射全部规则；真实 `.xls` 样本读回） |
| `ExcelExceptionTest` | 9 | 单元（异常构造与三段分类、场景 1–13 与 16–22 逐字消息及 cause 策略、隔离类加载依赖缺失） |
| `ExcelUtilReadTest` | 6 | 单元 / 集成（一次性全量读 `ExcelUtil.readAll`：空结果、12 行小文件、`.xls` / `.xlsx` 自动识别、流未关闭、null 参数、依赖缺失） |
| `ExcelReadTest` | 12 | 集成（流式读 `ExcelUtil.read`：分批与默认批大小、回调异常、IO 包装、真实 `.xls` 三入口、非 mark 流、空内容与截断 `.xls`、内存边界） |
| `ExcelUtilWriteTest` | 8 | 单元 / 集成（一次性写 `ExcelUtil.write` 两个重载、指定 Sheet、null / 空 rows、流未关闭、null 参数；`ExcelUtil.fillTemplate` 两个重载、空列表、null 参数与 null 元素） |
| `ExcelWriteTest` | 8 | 集成（流式写 `ExcelUtil.writer` + `ExcelSession`：多次追加、表头时机、幂等收尾、finished 后再写、flush 失败、`PK` 头与 `LocalTime` 往返） |
| `PublicApiContractTest` | 11 | 契约（根包精确 5 类、`ExcelUtil` 11 公共静态方法 / 1 私有构造、`ExcelSession` 4 公共方法 / 2 私有构造 / 包级成员非 public、无 checked throws 与格式参数、注解形状、class major 52、pom 依赖、无 SPI） |
| `TemplateExportTest` | 12 | 集成（模板导出成功路径 `ExcelUtil.template` / `fillTemplate` + `ExcelSession`：填充闭环、多批追加、空列表、占位符原样匹配、页脚下推、`LocalTime`、`fillTemplate` 等价、`.xls` 模板失败） |
| `TemplateExceptionTest` | 18 | 异常（模板入参 / 无效模板场景 16 / Sheet 不存在 / 会话混用 / 模板读取失败 / 依赖缺失 / 填充与 finish 期 IO 包装） |

支撑类（`src/test/java/cn/hg/aifei/excel/support/`，不含独立用例，仅使用 `ExcelColumn` / `ExcelIgnore`）：`SampleFactory`（xlsx / xls / 模板样本与原始行读取）、`OrderRow`（订单号与金额）、`UserRow`、`IndexedRow`；命名采用业务视角。

## 架构门禁（14 例）

`ArchitectureBoundaryTest` 在模块根执行，扫描 `src/main/java`（`testSourcesOfflineOnly` 扫 `src/test/java`）全部 `.java`，按源码文本断言（路径归一化、注释剥离后匹配），不得放宽或绕过：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| ① | `easyExcelOnlyInAdapter` | `import com.alibaba.` / `import org.apache.poi.` 只允许在 `internal/easyexcel/` 下 |
| ② | `noFrameworkReference` | 全模块零 `import cn.aifei.` |
| ③ | `noWebOrSqlInLibrary` | 全模块零 `import io.undertow.` / `import java.sql.` |
| ④ | `noSlf4jBinding` | 全模块零 `import org.slf4j.`；pom 不声明日志绑定 |
| ⑤ | `publicSurfaceExact` | 根包直接子 `.java` 精确 **5** 个，文件名集合精确等于 `ExcelUtil.java` / `ExcelSession.java` / `ExcelException.java` / `ExcelColumn.java` / `ExcelIgnore.java` |
| ⑥ | `publicSignaturesNoThirdParty` | 5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量 |
| ⑦ | `noSqlOrJdbcInPom` | pom 零 `java.sql` / JDBC 驱动 / 连接池坐标 |
| ⑧ | `java8Compatibility` | 零 Java 8 后语法 / API（含 `instanceof` 模式匹配） |
| ⑨ | `noServiceProvider` | 零 `ServiceLoader` / `META-INF/services` / `converterClass` |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 只允许在 `internal/easyexcel/ExcelDeps.java` |
| ⑪ | `annotationShapeExact` | `ExcelColumn` 仅 `value` / `index` 两属性；`ExcelIgnore` 无属性 |
| ⑫ | `batchSizeDefaultOnlyInExcelUtil` | 字面量 `1000` 只允许出现在根包 `ExcelUtil.java`（且 `ExcelUtil.java` 必须含 `1000`；`ExcelSession` 等其它源码不得出现） |
| ⑬ | `errorMessagesOnlyInErrors` | 消息前缀 `excel: ` 只允许在 `internal/easyexcel/ExcelErrors.java` |
| ⑭ | `testSourcesOfflineOnly` | 测试源码 URL 字面量 host 只能是 `127.0.0.1` / `localhost` |

**门禁执行结果**：`mvn test -Dtest=ArchitectureBoundaryTest` → `Tests run: 14, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

**契约测试执行结果**：`mvn test -Dtest=PublicApiContractTest` → `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。

**门禁外构建期断言（实测）**：

- **class major 52**：`javap -verbose` 抽查 `ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` / `BatchReadListener` / `RowMapper` / `ExcelWriterAdapter` / `ExcelTemplateAdapter` / `ExcelReaderAdapter` / `ExcelErrors` / `ExcelDeps` / `FieldMeta` 及内部类 `ExcelReaderAdapter$NonClosingInputStream`，全部为 `major version: 52`；`PublicApiContractTest#mainClasses_majorVersionIsJava8` 校验 11 个类的 class major 52（`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` / `BatchReadListener` / `RowMapper` / `ExcelWriterAdapter` / `ExcelTemplateAdapter` / `ExcelReaderAdapter` / `ExcelErrors`）。
- **`mvn dependency:tree`**：根为 `io.github.gollyhu:aifei-excel:jar:1.0.0-SNAPSHOT`；仅 `com.alibaba:easyexcel:jar:3.3.2`（pom 中 `optional`）及其传递项（`easyexcel-core` / `easyexcel-support` / `poi:4.1.2` / `poi-ooxml:4.1.2` / `poi-ooxml-schemas:4.1.2` / `xmlbeans:3.1.0` / `commons-*` / `ehcache:3.9.9` / `commons-io:2.11.0` / `curvesapi:1.06` / `SparseBitSet:1.2` / `slf4j-api:1.7.32`（仅 API）等）与 `junit:junit:jar:4.13.2:test`；无 `cn.aifei` 依赖、无日志绑定实现、无 JDBC / 连接池。
- **包级成员可见性**：`PublicApiContractTest#excelSession_packageMembersAreNotPublic` 反射实测 `ExcelSession.openWriter` / `openTemplate` / `requireRows` / `fillValidated` 修饰符均非 `public`；`ExcelSession` 公共构造器 0 个、私有构造恰 2 个（`(OutputStream, Class, String)`、`(InputStream, OutputStream, Class, String)`）。
- **根包编译产物**：`target/classes/cn/hg/aifei/excel/` 顶层 `.class` 精确 5 个：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`。

## 功能覆盖清单（96 例）

| 测试类 | 覆盖点与用例 |
| --- | --- |
| `AnnotationMappingTest`（12） | `defaultFields_joinByNameAndValueHeader` 默认字段名 / `value` 表头与 `@ExcelIgnore` 排除（经 `ExcelUtil.readAll`）/ `xlsSample_isReadable` 真实 `.xls` 样本经 `ExcelUtil.readAll` 读回 2 行 / `unannotatedField_matchesHeaderVerbatimOnly` 不做驼峰下划线互转 / `headerMatch_isCaseSensitive` 表头严格相等 / `columnValue_asHeader_andIndexOverridesHeaderNameOnRead` `index` 优先于表头名且写侧 `value` 作表头（经 `ExcelUtil.write`）/ `excelIgnore_precedesExcelColumn_andDoesNotOccupyIndex` / `duplicatedHeader_throwsConvertError`（场景 8）/ `missingColumn_fieldKeepsJavaDefault` / `duplicatedColumnIndex_throwsOnBuild`（场景 9，经 `ExcelUtil.write`）/ `allFieldsIgnored_writeOnlyHeader_readNoThrow`（场景 11，经 `ExcelUtil.write` / `readAll`）/ `unsupportedFieldType_throwsOnWrite`（场景 10，经 `ExcelUtil.write`）/ `badCellValue_throwsConvertErrorWithLocation`（场景 7） |
| `ExcelExceptionTest`（9） | `constructors_keepMessageAndCause` / `read_nullArguments_exactMessages`、`writer_nullArguments_exactMessages`（`ExcelUtil.read` / `ExcelUtil.writer`）/ `batchSize_nonPositive_exactMessages`（场景 2）/ `negativeExplicitIndex_treatedAsUnspecified_notError`（场景 4，经 `ExcelUtil.readAll` / `ExcelUtil.write`）/ `easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader` 隔离类加载缺 EasyExcel，反射覆盖 `ExcelUtil.readAll`、`ExcelUtil.read`、`ExcelUtil.template`、`ExcelUtil.write`、`ExcelUtil.fillTemplate`（场景 12，非 `NoClassDefFoundError`，写与模板入口 0 字节）/ `ioAndConvertFailures_preserveCause`（场景 6 / 7，经 `ExcelUtil.readAll`）/ `templateStateAndNullElementScenes17To21_exactMessagesWithoutCause`（场景 17–21；会话混用消息为 `excel: fill requires a template session created by ExcelUtil.template(...)` 与 `excel: write requires a writer session created by ExcelUtil.writer(...)`）/ `templateFormatScene16And22_exactMessagesAndCausePolicy`（场景 16 最内层 cause `OLE2NotOfficeXmlFileException` / `NotOfficeXmlFileException` / `IOException`；场景 22 保留原始 `IOException`，均经 `ExcelUtil.template`） |
| `ExcelUtilReadTest`（6） | `readAll_emptyFile_returnsEmptyList` 0 数据行返回非 null 空 `List` / `readAll_smallFile_returnsAllRowsInOrder` 12 行 `.xlsx` 样本顺序与逐字段一致且 `in` 未关闭 / `readAll_xlsAndXlsx_autoDetectedByContent` OLE2 头 `.xls` 与 ZIP 头 `.xlsx` 均可读回 / `readAll_doesNotCloseInputStream` 真实 `.xls` 读取后 `in` 未关闭 / `readAll_nullArguments_exactMessages` 逐字消息与 `in` → `type` 校验顺序且无 cause / `readAll_missingEasyExcel_throwsReadableExceptionViaIsolatedClassLoader`（反射 `cn.hg.aifei.excel.ExcelUtil`，场景 12 逐字消息、非 `NoClassDefFoundError`、`in` 未关闭） |
| `ExcelReadTest`（12） | `read_customBatchSize_deliversBatchesInOrderWithTail` / `read_defaultBatchSize_isOneThousand` / `read_consumerThrows_wrappedWithCauseAndBatchIndex`（场景 5）/ `read_doesNotCloseInputStream` / `read_ioFailure_wrappedAsIoError`（场景 6）/ `read_prefixIoFailure_wrappedAsIoErrorWithCause` / `read_xls_deliversRowsThroughAllThreeEntryPoints`（真实 `.xls` 经 `ExcelUtil.readAll` 与 `ExcelUtil.read` 两参 / 四参读回 5 行，分批 `[5]` 与 `[2, 2, 1]`，三入口流均未关闭）/ `read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` / `read_nonMarkStream_xlsxBytes_readsThrough` / `read_emptyContent_wrappedAsIoErrorWithCause`（空内容场景 6，最内层 `EmptyFileException`，回调 0 次）/ `read_truncatedXls_wrappedAsIoErrorWithCause`（截断 `.xls` 场景 6，最内层 cause 可读）/ `read_twelveThousandRows_batchCountCorrect_andReleasesPastBatches`（12000 行 12 批，弱引用 GC 观测历史批释放至少 11/12） |
| `ExcelUtilWriteTest`（8） | `write_defaultSheet_outputsXlsxAndRoundTrips` 三参重载 `PK` 起始、经 `ExcelUtil.readAll` 读回逐字段一致 / `write_withSheetName_outputsNamedSheetAndRoundTrips` 四参重载 Sheet 名写入 `xl/workbook.xml` 且读回一致 / `write_nullOrEmptyRows_writesHeaderOnlyWithoutError` 两个重载的 null 与空列表均仅写表头 / `write_doesNotCloseOutputStream` 两个重载均不关闭输出流 / `write_nullArguments_exactMessagesAndNoOutput` 逐字消息、`out` → `type` 校验顺序、0 字节写出 / `fillTemplate_bothOverloads_roundTripAndKeepStreamsOpen` 两个重载一次填充闭环、静态表头保留、模板流与输出流未关闭 / `fillTemplate_emptyList_isValidAndKeepsStaticContent` 空列表合法、读回 0 行、占位符不残留 / `fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` `templateIn` / `out` / `type` / `rows` 与 null 元素（场景 1 / 21）逐字消息、校验顺序、0 字节写出 |
| `ExcelWriteTest`（8） | `writer_multipleWriteAppendInOrder_headerWrittenOnce`（`ExcelUtil.writer` + `ExcelSession`）/ `writer_finishWithoutWrite_stillEmitsHeaderOnly` / `writer_nullOrEmptyRows_areNoOp` / `writer_finishAndClose_areIdempotent` / `writer_doesNotCloseOutputStream` / `writer_writeAfterFinish_throwsWriterFinished`（场景 3）/ `writer_flushFailure_wrappedAsFinishIoError`（场景 13）/ `writer_localTimeField_roundTrips`（`PK` 头与 `LocalTime` 往返一致） |
| `PublicApiContractTest`（11） | `rootPackage_hasExactlyFivePublicTopLevelTypes` 根包顶层 class 精确 5 个且 `ExcelUtil` / `ExcelSession` / `ExcelException` 均 `public final`、`ExcelException` 继承 `RuntimeException` / `excelUtil_signaturesMatchContractExactly`（11 个公共静态方法逐字、不 implements `AutoCloseable`、0 公共构造器、1 私有无参构造）/ `excelSession_signaturesMatchContractExactly`（4 公共方法 `write` / `fill` / `finish` / `close`、implements `AutoCloseable`、0 公共构造器、2 私有构造签名）/ `excelSession_packageMembersAreNotPublic`（`openWriter` / `openTemplate` / `requireRows` / `fillValidated` 均非 `public`）/ `publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters`（5 类型无 checked throws、无 `excelType` / `format` 参数）/ `excelException_twoPublicConstructorsOnly` / `annotations_runtimeFieldTargetAndShapeExact` / `publicSignatures_noThirdPartyOrFrameworkTypes`（5 类型仅 JDK 与本模块类型）/ `mainClasses_majorVersionIsJava8`（11 个类 major 52）/ `pom_zeroAifeiDependency_easyExcelOptional_junitTest` / `noServiceProviderFiles` |
| `TemplateExportTest`（12） | `template_fillList_outputsXlsxAndRoundTripsWithStaticHeader`（`ExcelUtil.template` + `ExcelSession`）/ `template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea` / `template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent` / `template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` / `template_namedSheet_outputsPkAndRoundTrips` / `template_successPath_doesNotCloseTemplateOrOutputStreams` / `template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected`（建会话 0 字节、`finish` / `close` 幂等、结束后 `fill` 场景 18）/ `fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen`（经 `ExcelUtil.fillTemplate` 两个重载）/ `template_footerRow_pushedDownAcrossBatches` / `template_localTimeField_fillRoundTrips` / `template_finishWithoutFill_outputsTemplateVerbatim` / `template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen`（`ExcelUtil.template` 与 `ExcelUtil.fillTemplate` 均在创建会话阶段场景 16、最内层 cause `OLE2NotOfficeXmlFileException`、0 字节、流未关闭） |
| `TemplateExceptionTest`（18） | `template_nullArguments_exactMessagesWithoutCauseAndNoOutput`（`ExcelUtil.template`）/ `fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput`（经 `ExcelUtil.fillTemplate`）/ `fill_nullRowsOrNullElement_exactMessagesAndNoOutput`（场景 1 / 21）/ `template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession`（场景 10，失败后会话终止、再 `fill` 场景 18、`finish` 不写出）/ `template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput`（场景 9）/ `template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen`（`ExcelUtil.template` 与 `ExcelUtil.fillTemplate`）/ `template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen` / `template_truncatedXls_throwsScene16WithOle2CauseAndStreamsOpen` / `template_validationFailure_doesNotCloseStreams` / `template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput`（隔离类加载反射 `cn.hg.aifei.excel.ExcelUtil`，`template` 与 `fillTemplate` 0 字节）/ `template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession`（场景 6）/ `template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen` / `template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause`（场景 13）/ `template_sheetNotFound_throwsScene17MessageAndZeroOutput`（`ExcelUtil.template` 与 `ExcelUtil.fillTemplate`）/ `sessionTypeMixUp_throwsScene19AndScene20WithZeroOutput`（`ExcelUtil.writer` 会话 `fill` → 场景 19；`ExcelUtil.template` 会话 `write` → 场景 20，消息提示 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`）/ `templateReadIoFailure_wrappedAsScene22WithCauseAndStreamsOpen`（场景 22） |

## 关键实测行为要点（EasyExcel 3.3.2）

以下均由上列用例实际执行验证：

- **格式自动识别**：`SampleFactory.xls(...)` 生成的真实 `.xls` 以 OLE2 头 `D0 CF 11 E0` 起始，`SampleFactory.xlsx(...)` 以 ZIP 本地头 `PK`（`50 4B 03 04`）起始；`ExcelUtil.readAll`、`ExcelUtil.read` 两参（默认 `batchSize=1000`）与四参均按文件内容自动识别并读回，行数 / 顺序 / 逐字段值一致；无法 `mark` / `reset` 的非 mark 流同样可读；三入口读后调用方 `in` 均未关闭（读路径以 `NonClosingInputStream` 包装，屏蔽内核 `.xls` 路径关闭入参流）。
- **空内容与截断 `.xls` 读入**：空内容（0 字节）抛场景 6 `ExcelException`，最内层为 `org.apache.poi.EmptyFileException`；截断 `.xls` 抛场景 6，最内层 cause 可读；均不泄漏裸内核异常，读取失败不触发批次回调。
- **`.xls` 模板**：不指定 `excelType` 时内核按 OOXML 解析模板，真实 `.xls` 模板与截断 `.xls` 模板均在创建会话阶段抛场景 16，消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`，`cause` 直接为最内层 `org.apache.poi.openxml4j.exceptions.OLE2NotOfficeXmlFileException`；`out` 0 字节，模板流与输出流未关闭。
- **其它无效模板（场景 16）**：非 Excel 字节最内层 `NotOfficeXmlFileException`；空模板 `EmptyFileException`；截断 `.xlsx` 最内层 `IOException`；消息均带最内层原因且不含 `.xlsx` 限定。
- **`.xlsx` 模板与写出**：`.xlsx` 模板填充成功、默认产出以 `PK` 起始且可读回；`ExcelUtil.writer` 与 `ExcelUtil.write` 默认产出同样为 `.xlsx`（内核默认行为，公共写 API 无格式选择参数）。
- **模板填充语义**：固定 `forceNewRow=true` 使页脚随数据行下推；空列表不短路（输出保留静态内容、可读回 0 数据行）；占位符 `{.字段名}` 按字段名原样严格相等匹配，`@ExcelColumn.value` / `index` 不改变占位符名；字段值为 null 时对应单元格留空；多批 `fill` 顺序追加且不重复静态区；未填充直接 `finish` 原样输出模板。
- **`LocalTime` 与 `char` 写出**：EasyExcel 3.3.2 无 `LocalTime` 写出转换器，`RowMapper#toCellValue` 在常规写与模板填充共用路径上将 `LocalTime` 转为 ISO 字符串（`LocalTime#toString`）、`char` / `Character` 转为单字符字符串；读侧 `LocalTime.parse` 还原，写读与模板填充往返一致。
- **静态入口与会话分工**：`ExcelUtil` 为 `public final` + 私有无参构造 + 11 个 `public static` 方法、不 implements `AutoCloseable`；`ExcelSession` 为 `public final implements AutoCloseable`，公共方法恰 4 个（`write` / `fill` / `finish` / `close`），公共构造器 0 个；创建会话时不向 `out` 写字节；`finish` / `close` 幂等且不关闭调用方流；writer 会话调 `fill` → 场景 19、模板会话调 `write` → 场景 20，消息提示 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`，两个 `out` 均 0 字节。
- **一次性静态入口**：`ExcelUtil.readAll` 校验顺序 `in` → `type`；`ExcelUtil.read` 校验顺序 `in` → `type` → `batchConsumer` → `batchSize`；`ExcelUtil.write` 校验顺序 `out` → `type`；`ExcelUtil.writer` 校验顺序 `out` → `type`；`ExcelUtil.template` 校验顺序 `templateIn` → `out` → `type`；`ExcelUtil.fillTemplate` 校验顺序 `templateIn` → `out` → `type` → `rows` 非 null → `rows` 无 null 元素；参数错误无 cause、失败前 `out` 0 字节；错误消息方法名参数分别为 `readAll` / `read` / `write` / `writer` / `template` / `fillTemplate`。

## 离线样本与新增用例约定

- 样本全部在内存中生成，不落盘、不提交二进制：`SampleFactory.xlsx(rows)` / `xls(rows)` / `template(rows[, sheetName])` / `xlsTemplate(rows)` 生成对应格式字节，`rawRows(xlsx)` 读取原始单元格文本；测试行模型使用 `OrderRow` / `UserRow` / `IndexedRow` 等业务视角命名，不使用无义名；URL 字面量只用 `127.0.0.1` / `localhost`。
- 新增公共行为用例须同步 `docs/design.md` 契约与 `README.md` 用法；修改门禁须先改设计决策，`ArchitectureBoundaryTest` 14 例不得放宽；新增根包公共类型须先改设计契约再同步门禁 ⑤⑥ 与 `PublicApiContractTest`（当前根包精确 5 类型：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`）。
- 无效模板用例按场景 16 逐字断言消息，同时断言 `cause` 为最内层原始异常、`out` 0 字节、模板流与输出流未关闭；成功路径断言输出 `PK` 本地头、可读回与调用方流未关闭。
- 依赖口径由 `dependency:tree` 人工核对：除 `easyexcel:3.3.2`（`optional`）及其传递项 / `junit:4.13.2`（`test`）外出现任何条目即视为依赖失控。

## GWT-01…GWT-28 ↔ 用例 ↔ 结果台账

| GWT | 承载用例 | 结果 |
| --- | --- | --- |
| GWT-01 | `ExcelUtilReadTest#readAll_smallFile_returnsAllRowsInOrder`（12 行 `.xlsx` 读回一致、`in` 未关闭） | 通过 |
| GWT-02 | `ExcelUtilReadTest#readAll_emptyFile_returnsEmptyList`（非 null 空 `List`） | 通过 |
| GWT-03 | `ExcelUtilWriteTest#write_defaultSheet_outputsXlsxAndRoundTrips` / `#write_doesNotCloseOutputStream` | 通过 |
| GWT-04 | `ExcelUtilWriteTest#write_withSheetName_outputsNamedSheetAndRoundTrips`（Sheet 名生效、读回一致） | 通过 |
| GWT-05 | `ExcelUtilWriteTest#write_nullOrEmptyRows_writesHeaderOnlyWithoutError`（null / 空列表仅表头） | 通过 |
| GWT-06 | `ExcelUtilReadTest#readAll_nullArguments_exactMessages` / `ExcelUtilWriteTest#write_nullArguments_exactMessagesAndNoOutput` + `ArchitectureBoundaryTest#errorMessagesOnlyInErrors` | 通过 |
| GWT-07 | `ExcelUtilWriteTest#fillTemplate_bothOverloads_roundTripAndKeepStreamsOpen` / `TemplateExportTest#fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` | 通过 |
| GWT-08 | `TemplateExportTest#template_multipleFillBatches_appendInOrderWithoutRepeatingStaticArea` / `#template_createWritesNothing_finishAndCloseIdempotent_fillAfterFinishRejected` + `ExcelExceptionTest#templateStateAndNullElementScenes17To21_exactMessagesWithoutCause` | 通过 |
| GWT-09 | `TemplateExportTest#fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` / `TemplateExceptionTest#template_sheetNotFound_throwsScene17MessageAndZeroOutput` | 通过 |
| GWT-10 | `TemplateExceptionTest#fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` / `#fill_nullRowsOrNullElement_exactMessagesAndNoOutput` / `ExcelUtilWriteTest#fillTemplate_nullArgumentsAndNullElements_exactMessagesAndNoOutput` + 门禁 ⑬ | 通过 |
| GWT-11 | `TemplateExportTest#template_emptyList_isValidWithZeroDataRowsAndKeepsStaticContent` / `ExcelUtilWriteTest#fillTemplate_emptyList_isValidAndKeepsStaticContent` | 通过 |
| GWT-12 | `TemplateExportTest#template_placeholderMatchesFieldNameVerbatim_excludesSentinelFieldsAndKeepsNullBlank` | 通过 |
| GWT-13 | `TemplateExportTest#template_xlsTemplate_throwsInvalidTemplateWithOle2CauseAndStreamsOpen` / `TemplateExceptionTest#template_xlsTemplate_throwsScene16WithOle2CauseAndStreamsOpen` | 通过 |
| GWT-14 | `TemplateExceptionTest#template_nonExcelBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_emptyBytes_throwsScene16WithReadableCauseAndStreamsOpen` / `#template_truncatedXlsx_throwsScene16WithInnermostIoCauseAndStreamsOpen` | 通过 |
| GWT-15 | `ExcelUtilReadTest#readAll_xlsAndXlsx_autoDetectedByContent` / `ExcelReadTest#read_xls_deliversRowsThroughAllThreeEntryPoints` / `AnnotationMappingTest#xlsSample_isReadable` | 通过 |
| GWT-16 | `ExcelUtilReadTest#readAll_smallFile_returnsAllRowsInOrder` / `#readAll_doesNotCloseInputStream` + `ExcelReadTest#read_doesNotCloseInputStream` / `#read_nonMarkStream_xlsBytes_deliversRowsAndKeepsStreamOpen` / `#read_nonMarkStream_xlsxBytes_readsThrough` + `ExcelUtilWriteTest#write_doesNotCloseOutputStream` / `#fillTemplate_bothOverloads_roundTripAndKeepStreamsOpen` + `ExcelWriteTest#writer_doesNotCloseOutputStream` + `TemplateExportTest#template_successPath_doesNotCloseTemplateOrOutputStreams` / `#fillTemplate_syntaxSugar_bothOverloadsAndKeepsStreamsOpen` + `TemplateExceptionTest#template_validationFailure_doesNotCloseStreams` | 通过 |
| GWT-17 | `ExcelWriteTest#writer_multipleWriteAppendInOrder_headerWrittenOnce` / `#writer_finishWithoutWrite_stillEmitsHeaderOnly` / `#writer_finishAndClose_areIdempotent` / `#writer_writeAfterFinish_throwsWriterFinished` | 通过 |
| GWT-18 | `TemplateExceptionTest#sessionTypeMixUp_throwsScene19AndScene20WithZeroOutput` / `ExcelExceptionTest#templateStateAndNullElementScenes17To21_exactMessagesWithoutCause`（消息含 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`） | 通过 |
| GWT-19 | `ExcelUtilReadTest#readAll_missingEasyExcel_throwsReadableExceptionViaIsolatedClassLoader` / `ExcelExceptionTest#easyExcelMissing_throwsReadableExceptionViaIsolatedClassLoader` / `TemplateExceptionTest#template_missingEasyExcel_isolatedClassLoader_throwsScene12NoOutput` | 通过 |
| GWT-20 | `AnnotationMappingTest#defaultFields_joinByNameAndValueHeader` / `#unannotatedField_matchesHeaderVerbatimOnly` / `#headerMatch_isCaseSensitive` / `#columnValue_asHeader_andIndexOverridesHeaderNameOnRead` / `#excelIgnore_precedesExcelColumn_andDoesNotOccupyIndex` / `#missingColumn_fieldKeepsJavaDefault` / `#allFieldsIgnored_writeOnlyHeader_readNoThrow` | 通过 |
| GWT-21 | `AnnotationMappingTest#duplicatedColumnIndex_throwsOnBuild` / `#duplicatedHeader_throwsConvertError` / `#unsupportedFieldType_throwsOnWrite` / `#badCellValue_throwsConvertErrorWithLocation` + `TemplateExceptionTest#template_unsupportedFieldType_reusesWriteSideMessageAndTerminatesSession` / `#template_duplicatedColumnIndex_reusesWriteSideMessageAndNoOutput` + `ExcelExceptionTest#negativeExplicitIndex_treatedAsUnspecified_notError` + `ExcelWriteTest#writer_localTimeField_roundTrips` + `TemplateExportTest#template_localTimeField_fillRoundTrips` | 通过 |
| GWT-22 | `ExcelExceptionTest#ioAndConvertFailures_preserveCause` / `#templateFormatScene16And22_exactMessagesAndCausePolicy` + `ExcelReadTest#read_consumerThrows_wrappedWithCauseAndBatchIndex` / `#read_ioFailure_wrappedAsIoError` / `#read_prefixIoFailure_wrappedAsIoErrorWithCause` / `#read_emptyContent_wrappedAsIoErrorWithCause` / `#read_truncatedXls_wrappedAsIoErrorWithCause` + `ExcelWriteTest#writer_flushFailure_wrappedAsFinishIoError` + `TemplateExceptionTest#template_fillRuntimeFailure_wrappedAsWriteIoErrorAndTerminatesSession` / `#template_finishIoFailure_wrappedAsFinishIoErrorWithCauseAndStreamsOpen` / `#template_finishWriteIoFailure_wrappedAsFinishIoErrorWithCause` / `#templateReadIoFailure_wrappedAsScene22WithCauseAndStreamsOpen` | 通过 |
| GWT-23 | `PublicApiContractTest#excelException_twoPublicConstructorsOnly` / `#publicMethods_declareNoCheckedThrowsAndNoFormatSelectionParameters` | 通过 |
| GWT-24 | `ArchitectureBoundaryTest#publicSurfaceExact` / `#publicSignaturesNoThirdParty` / `#annotationShapeExact` + `PublicApiContractTest#rootPackage_hasExactlyFivePublicTopLevelTypes` / `#excelUtil_signaturesMatchContractExactly` / `#excelSession_signaturesMatchContractExactly` / `#excelSession_packageMembersAreNotPublic` / `#annotations_runtimeFieldTargetAndShapeExact` / `#publicSignatures_noThirdPartyOrFrameworkTypes` | 通过 |
| GWT-25 | `ArchitectureBoundaryTest`（14 例）+ `PublicApiContractTest`（11 例）+ `javap` 抽查（14 个 class 含内部类 major 52）+ `mvn dependency:tree` | 通过 |
| GWT-26 | 编译与文本核对：模块 `mvn -q -Dmaven.test.skip=true install` 装入快照后，`aifei-excel-demo` 执行 `mvn -q -DskipTests compile` 通过；`ExcelDemoService` 调用 `ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession`；demo 源码 / README / 页面 / 配置注释、模块与根 `README.md` 及 `docs/计划` 中 `aifei-excel` 行均使用 `ExcelUtil` / `ExcelSession` 术语（未启动 demo 端口） | 通过 |
| GWT-27 | 文档口径核对（见下节） | 通过 |
| GWT-28 | `mvn clean verify` → `Tests run: 110, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`；计数与本文一致；class major 52；依赖树仅允许清单 | 通过 |

## 文档口径核对

- 核对文件：`aifei-excel/README.md`、`AGENTS.md`、`CHANGELOG.md`、`docs/prd.md`、`docs/design.md`、`docs/testing.md`、仓库根 `README.md` 的 `aifei-excel` 段落、`docs/计划/aifei-eco-modules 模块规划与排期.md` 的 `aifei-excel` 行、`aifei-excel-demo/README.md`、demo Java 源码、页面与 `app-config.txt` 注释。
- 术语统一：无状态静态入口 `ExcelUtil`（11 个公共静态方法：`readAll` ×1、`read` ×2、`write` ×2、`fillTemplate` ×2、`writer` ×2、`template` ×2）、有状态会话 `ExcelSession`（4 个公共方法：`write` / `fill` / `finish` / `close`，`implements AutoCloseable`）、异常 `ExcelException`、注解 `ExcelColumn` / `ExcelIgnore`；根包公共类型精确 5 个，门禁 ⑤⑥ 与契约测试计数一致。
- 命名口径：`ExcelUtil` 为无状态工具类（`Util` 后缀：只提供 `public static` 方法、结果仅由入参决定、不依赖运行期装配）；`ExcelSession` 为有生命周期的会话对象（`Session` 后缀：`finish` / `close` 收尾，可 try-with-resources）；模块 README / AGENTS / CHANGELOG / `docs/prd.md` / `docs/design.md` / `docs/testing.md`、仓库根 README、`docs/计划` 中 `aifei-excel` 行、demo 源码 / README / 页面 / 配置注释均按该术语描述，不出现已删除类型名称（`docs/评审/**` 为历史评审原件，保留原貌）。
- 旧契约残留扫描：模块源码、测试源码、demo、模块文档 / 根 README / 计划表 / design / prd 均无已删除类型名与旧调用引用（排除 `docs/评审/**` 与 `target/**` 构建产物）；模块 `src/main/java` 中字面量 `1000` 仅在 `ExcelUtil.java`、前缀 `excel: ` 仅在 `ExcelErrors.java`；根包编译产物顶层 class 精确 5 个。
- 格式与能力口径：读入 `.xls` / `.xlsx` 由内核按内容自动识别；模板格式交内核处理（当前 `.xlsx` 可填充，`.xls` 模板创建会话时统一 `ExcelException`）；公共写 API 无格式选择参数、默认产出 `.xlsx`；各文档表述一致。
- 版本与构建口径：`pom.xml`、README 坐标与 `CHANGELOG.md` 保持 `1.0.0-SNAPSHOT`，`CHANGELOG.md` 仅保留当前 `[1.0.0]` 未发布条目；验证命令与门禁 14 例口径一致。
- 演示工程：在 `aifei-excel/` 执行 `mvn -Dmaven.test.skip=true install` 装入快照后，`aifei-excel-demo/` 执行 `mvn -DskipTests clean compile` → `BUILD SUCCESS`；`DemoAppConfig#config` 的 `setServer` 与 `addHandler` 分两步调用。

## 遗留问题

无。
