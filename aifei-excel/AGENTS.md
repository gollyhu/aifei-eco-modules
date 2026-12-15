# aifei-excel 开发约束

本文件面向开发代理与贡献者：改本模块代码前必须遵守的硬约束、包边界与门禁、唯一定义点清单、行为契约要点与验证命令。

三份文档分工：`README.md` 面向使用者（安装、用法、可选依赖警告）；`docs/design.md` 面向设计者与实现者（契约、决策、验收，是**设计事实来源**）；本文件面向开发代理与贡献者；`docs/testing.md` 面向测试维护者。

## 开发前提

- **改代码前必读 `docs/design.md`**（尤其 §5 的 5 个公共类型逐字签名、§7.5 的异常语义表（场景 1–13、16–22；场景 14、15 撤销留号）、§9 的 14 条门禁断言）。需求与设计冲突时，**先改设计决策再改代码**。
- 未经设计决策，不得自行确定契约类行为（空值语义、异常类型与消息、批大小默认值、表头匹配规则、流所有权等），也不得新增或扩大公共 API 面。
- 发现设计问题只回报主会话，不在实现期自行扩张或改写 `docs/design.md`。

## 硬性约束

### 技术基线

- **Java 8 双约束（语法 + API）**：`source`/`target` = `1.8`；主 JAR 内全部 class major = **52**。禁 `var` / `record` / `switch` 表达式 / text block（`"""`）/ `sealed` / `instanceof` 模式匹配；禁 `List.of` / `Map.of` / `Set.of` 等 Java 9+ 集合工厂与其它 Java 8 后 API。
- 源码 **UTF-8**；缩进 4 空格；注释一律**简体中文**（保留英文原文的只有 javadoc 标签名、代码标识符、协议字面量与异常消息）；原创文件写统一版权头，既有版权块不得改写。
- **行尾**：`.md` 输出 CRLF；Java 源码保持仓库现状不做无关行尾改写。批量改写按字节整文件读入 → 逐处断言 → 单次写回。
- 模块单独构建/测试时在**模块目录**执行（门禁依赖相对路径 `src/main/java`）；仓库根 pom 兼作聚合器与 BOM，可在根执行全量 reactor（先 `mvn -N install`）。

### 依赖（不可推翻）

- pom 只允许三项：`cn.aifei:aifei:1.1.2`（**`provided`**，源码零引用、不传递）、`com.alibaba:easyexcel:3.3.2`（**`optional`**，唯一第三方内核）、`junit:junit:4.13.2`（`test`）。
- **不得**新增其它第三方依赖；**不得**引入任何日志绑定（`slf4j-simple` / `logback` / `log4j` 一律禁止；EasyExcel 传递的 `slf4j-api` 仅 API，消费方自行选择绑定）。
- **零 DB**：全模块禁 `import java.sql.`，不声明 JDBC 驱动 / 连接池坐标。
- **零 Web 面**：库模块本体禁 `import io.undertow.`；Web 端点只在 demo。

### 公共面收敛（不得放宽）

- 根包 `cn.hg.aifei.excel` **精确 5 个公共类型**：`Excel` / `ExcelKit` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`。**不得增删、不得改名**；变更须先改 `docs/design.md` §5 并过设计决策。模板导出能力扩展在既有 `Excel`（`template` / `fill`）与 `ExcelKit`（`fillTemplate`）方法上，不新增根包公共类型。
- 公共签名**零第三方类型、零框架类型**：只出现 JDK 类型（`InputStream` / `OutputStream` / `Class` / `List` / `Consumer` / 基本类型 / `String`）+ 本模块类型；不出现 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`。`internal.easyexcel` 为非承诺实现层，其类型不得出现在任何公共签名。
- **无 provider / 无 SPI / 无 `META-INF/services`**；`@ExcelColumn` 只有 `value` / `index` 两属性，**不声明 `converterClass`**。
- **命名例外（已登记 §3 D15）**：`Excel` 是流式会话对象（名词，final + 私有构造 + 静态工厂）；`ExcelKit` 是一次性便捷门面（随取随用、无 Plugin 装配期）——二者均非典型 `Util`/`Kit`，名字由定档冻结，不得改名。

## 包边界与门禁

`ArchitectureBoundaryTest`（**14 例**）扫描 `src/main/java`（`testSourcesOfflineOnly` 扫 `src/test/java`）全部 `.java`：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| ① | `easyExcelOnlyInAdapter` | `import com.alibaba.` / `org.apache.poi.` 只允许在 `internal/easyexcel/` 下（含 `ExcelTemplateAdapter` / `RowMapper` 等适配层类型） |
| ② | `noFrameworkReference` | 全模块零 `import cn.aifei.`（无接入包、无 log 例外） |
| ③ | `noWebOrSqlInLibrary` | 全模块零 `import io.undertow.` / `import java.sql.` |
| ④ | `noSlf4jBinding` | 全模块零 `import org.slf4j.`；pom 不声明日志绑定 |
| ⑤ | `publicSurfaceExact` | 根包直接子 `.java` 精确 **5** 且文件名集合精确等于 `EXPECTED_ROOT_TYPES_SET` |
| ⑥ | `publicSignaturesNoThirdParty` | 5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量 |
| ⑦ | `noSqlOrJdbcInPom` | pom 零 `java.sql` / JDBC 驱动 / 连接池坐标 |
| ⑧ | `java8Compatibility` | 零 Java 8 后语法 / API（含 `instanceof` 模式匹配） |
| ⑨ | `noServiceProvider` | 零 `ServiceLoader` / `META-INF/services` / `converterClass` |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 只允许在 `internal/easyexcel/ExcelDeps.java` |
| ⑪ | `annotationShapeExact` | `ExcelColumn` 仅 `value`/`index` 两属性；`ExcelIgnore` 无属性 |
| ⑫ | `batchSizeDefaultOnlyInExcel` | 默认批大小 `1000` 字面量只允许在根包 `Excel.java` |
| ⑬ | `errorMessagesOnlyInErrors` | 消息前缀 `excel: ` 只允许在 `internal/easyexcel/ExcelErrors.java`（含模板读取 / 解析全部新增消息，场景 16–22） |
| ⑭ | `testSourcesOfflineOnly` | 测试源码 `http(s)://` host 只能是 `127.0.0.1` / `localhost` |

门禁**不得为兼容错误用法而放宽或绕过**；新增例外必须先改 `docs/design.md` §10 再改断言并提请主会话登记。门禁外构建期断言：主 JAR 全部 class major = 52（`javap` 抽查 `Excel` / `ExcelKit` / `BatchReadListener`）；`mvn dependency:tree` 只出现 §10.2 允许清单。

## 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 根包公共类型集合（精确 5） | `docs/design.md` §5 + 门禁⑤ |
| `ExcelException` 构造与全部异常消息措辞（§7.5 逐字，场景 1–13、16–22；场景 14、15 撤销留号） | `internal.easyexcel.ExcelErrors` |
| EasyExcel 可选依赖探测（唯一 `Class.forName`） | `internal.easyexcel.ExcelDeps#requireEasyExcel` |
| 字段参与 / 表头名 / 列序 / 类型校验（§6 全部规则） | `internal.easyexcel.RowMapper` |
| 写出值转换（`char` / `Character`、`LocalTime` → 字符串，常规写与模板填充共用） | `internal.easyexcel.RowMapper#toCellValue` |
| 模板行映射（字段名原样为 key，值经 `toCellValue`） | `internal.easyexcel.RowMapper#templateValues` |
| 模板字节读取（全量读入、读取失败场景 22、不关闭模板流） | `internal.easyexcel.ExcelTemplateAdapter#readTemplateBytes` |
| 读路径关闭抑制包装（`close()` 空操作，防止内核 `.xls` 路径关闭调用方流） | `internal.easyexcel.ExcelReaderAdapter` 私有静态内部类 `NonClosingInputStream` |
| writer 会话：默认 Sheet 名、表头写入时机、多次追加、finish 收尾、默认产出（不指定输出格式） | `internal.easyexcel.ExcelWriterAdapter` |
| 模板会话：`withTemplate` 装配（不指定输出格式）、Sheet 定位、固定 `forceNewRow(true)`、`fill` 失败终止、`finish` 幂等 | `internal.easyexcel.ExcelTemplateAdapter` |
| 读 builder 装配（唯一 `EasyExcelFactory.read(...)`） | `internal.easyexcel.ExcelReaderAdapter` |
| 分批回调：`invoke` / 末批兜底 / 回调异常包装 | `internal.easyexcel.BatchReadListener` |
| 默认批大小 `1000`（仅两参 `read` 重载） | 根包 `Excel#read(InputStream, Class, Consumer)` |
| 会话类型互斥与公共入口参数校验顺序 | 根包 `Excel` / `ExcelKit` |
| 流所有权（一律不关闭调用方流，含模板流） | 根包公共 API javadoc 契约 |

## 行为契约要点速查

- **格式交内核**：读入口（`Excel.read` 两参 / 四参、`ExcelKit.readAll`）按文件内容由 EasyExcel 自动识别 `.xls` / `.xlsx`（不依赖文件名），模块不前置判定格式、不因输入为 `.xls` 而拦截；模板格式交 EasyExcel 处理：当前 3.3.2 可填充 `.xlsx` 模板，`.xls` 模板交内核处理并在创建会话时失败，统一抛 `ExcelException`（场景 16，保留最内层 cause），不承诺填充；写入口无格式参数、不做格式拦截，成功产出默认由内核决定（当前 `.xlsx`，ZIP 签名 `PK` 起始），不承诺 `.xls` 写出。损坏 / 非法内容统一 `ExcelException`（保留 cause）。
- **流式读**：`Excel.read` 默认 `batchSize=1000`；逐行 SAX 解析、满批回调、末批不足兜底一次；0 数据行（仅表头 / 空 Sheet）**不回调空批**；回调后不再持有该批引用，内存 `O(batchSize)`；回调内抛异常 → 包装 `ExcelException`（cause=原异常）并中止；读过程不关闭 `in`；读前以关闭抑制包装交内核（不依赖 `mark`；不关闭 `in`，兼容内核 `.xls` 路径关闭入参流）；无法解析 / 损坏内容包装场景 6（保留 cause）。
- **流式写**：`Excel.writer` 创建会话时不写 `out`；首次 `write`（含空列表）写一次表头，同实例多次 `write` 按序追加同一 Sheet；输出不指定格式（默认产出由内核决定，当前 `.xlsx`）；`finish()`/`close()` 幂等（flush + 关闭底层 writer，不关闭 `out`）；已 `finish` 后再 `write` → `ExcelException`；writer 会话非线程安全。
- **模板导出**：`Excel.template(templateIn, out, type[, sheetName])` / `ExcelKit.fillTemplate(...)`；模板流全量字节读入内存（读取失败 → 场景 22，保留 cause）后交 EasyExcel 解析并构建工作簿（非 Excel / 空 / 损坏 / 截断 / `.xls` 模板解析或构建失败 → 场景 16，保留最内层 cause），两步均在创建会话阶段完成且在向 `out` 写字节前；模块不做格式魔数或 ZIP 结构校验，不输出格式拒绝消息。创建会话不写 `out`；`sheetName` 为空填充模板第 0 个 Sheet，非空要求模板存在同名 Sheet（否则场景 17）。`fill(rows)` 仅模板会话可用（writer 会话调用 → 场景 19；模板会话调 `write` → 场景 20）；`rows` 为 null → 场景 1、含 null 元素 → 场景 21；空列表合法且不得短路（仍交内核处理占位行）；字段值为 null 留空；占位符 `{.字段名}` 按字段名原样严格相等匹配（`@ExcelColumn.value` / `index` 不参与）；固定 `forceNewRow=true` 下推列表下方固定区域；多批 `fill` 按序追加、不重写模板静态区。`finish()`/`close()` 幂等；已结束或填充失败终止后再 `fill` → 场景 18，失败后 `finish()` 不再写出数据；不关闭 `templateIn` / `out`；模板会话非线程安全。
- **模板内存边界**：模板整体字节读入内存并构建工作簿，固定 `forceNewRow=true` 使工作簿驻留内存；内存与模板及产出规模相关，**不承诺 `O(batchSize)`**；大文件无模板导出仍用 `Excel.writer`。
- **便捷门面**：`ExcelKit.readAll` 一次性全量读，**内存 `O(行数)`，仅小文件**，大文件用 `Excel.read`；无数据行返回空 `List`（非 null）；`ExcelKit.write` 是 writer 会话语法糖，rows 为 null/空时写表头后结束；`ExcelKit.fillTemplate` 是模板会话语法糖（先校验全部入参含 rows 元素，再创建会话 → `fill` → `finish`）。三者随取随用、无 Plugin 装配期。
- **注解映射**：默认全部当前类声明字段参与（不含父类，跳过 `static`/`transient`）；`@ExcelIgnore` 优先排除；`@ExcelColumn.value` 指定表头名（缺省用字段名原样匹配，严格相等、不折叠大小写、不转下划线）；`index>=0` 按列位置定位、优先于表头名；重复 index / 重复表头 → `ExcelException`。模板占位符名恒为字段名原样，`@ExcelColumn.value` / `index` 不改变模板占位符名与定位（模板映射与常规映射同源）。
- **内置类型**：`String`、八种基本类型及包装、`BigDecimal`/`BigInteger`、`java.util.Date`、`LocalDate`/`LocalDateTime`/`LocalTime`、`char`/`Character`；其它类型读时转换错误、写与模板填充时参数错误；单字符与 `LocalTime` 写出统一经 `RowMapper#toCellValue` 转为字符串；无自定义转换器 SPI。
- **异常**：三段（参数 / IO / 解析转换）统一收敛 `ExcelException`（`extends RuntimeException`，无 `throws` 子句），消息带定位信息并保留 cause；业务方只 `catch`、不 `new`。EasyExcel 缺失首次调用抛可读 `ExcelException`，禁止裸 `NoClassDefFoundError`。
- **本期不做**：新增 `.xls` 写出能力与格式选择参数 / 模块自定义格式探测、拦截与转换 / `.xls` 模板填充补齐 / CSV / 模板单值变量 `{字段名}` / 模板多列表区域与嵌套属性占位符与表达式 / 模板低内存流式导出 / 公式图片富文本批注合并单元格超链接条件格式数据验证 / 自定义转换器 SPI / JSR-303 / provider / 加密与宏模板 / 多 Sheet 高级编排 / 流式读回退（详见 `docs/design.md` §1.3）。

## 注释规范

- **语言**：一律简体中文；保留英文原文的只有 javadoc 标签名、代码标识符、协议字面量与异常消息。
- **javadoc**：5 个公共类型的每个公共方法**必须**写全 `@param` / `@return` / `@throws ExcelException`（`ExcelException` 两个构造器写 `@param`）；注解属性写用途与缺省语义；`internal` 成员在非自明处书写。
- **精简**：只在代码无法表达「为什么」时写注释；不复述下一行代码、不写行尾注释、不留被注释掉的死代码 / TODO / 占位符。

## 验证

**命令在 `aifei-excel/` 根目录执行**（门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                  # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest           # 仅跑架构门禁（14 例）
mvn dependency:tree                                # 断言：仅 aifei(provided) + easyexcel(optional) + junit(test)
javap -verbose target/classes/cn/hg/aifei/excel/Excel.class | findstr "major version"   # 期望 52
```

demo（仓库根平级目录 `aifei-excel-demo/`，端口 18150，离线可跑，不发布）：

```bash
cd ../aifei-excel-demo
start-demo.bat        # 启动 demo
stop-demo.bat         # 停止 demo
```

demo 依赖 `aifei-excel:1.0.0-SNAPSHOT`，需先在 `aifei-excel/` 执行 `mvn -q -DskipTests clean install` 安装到本地仓库（默认 `~/.m2/repository`；如改过配置，以 `mvn help:evaluate -Dexpression=settings.localRepository -q -DforceStdout` 的查询结果为准）后才能构建。

> **零联网纪律**：全部单测离线；xlsx（含模板占位符样本）与 `.xls` 样本由测试用 EasyExcel 现场生成（内存优先，必要时落 `target/` 再读回），**不提交二进制到仓库**；`.xls` 样本用于读取回归与 `.xls` 模板失败（场景 16）用例。

## 文档同步要求

- 涉及**公共行为**的改动，必须同步 `docs/design.md`（契约）与 `README.md`（用法 / 可选依赖警告），并更新 `docs/testing.md`。
- 术语必须与 `docs/design.md` 统一：流式门面 `Excel` / 便捷门面 `ExcelKit` / 异常 `ExcelException` / 注解 `ExcelColumn` `ExcelIgnore` / 适配层 `internal.easyexcel` / 批大小 `batchSize` / 流所有权 / 三段错误。
- **跨模块**：与 `aifei-oss` 仅经 `InputStream` / `OutputStream` 组合（导入源 / 导出落盘），**不产生代码依赖**；「文件往哪存」归 oss，「Excel 怎么读写」归本模块。
