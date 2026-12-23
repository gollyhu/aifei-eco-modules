# aifei-excel 开发约束

本文件面向开发代理与贡献者：修改本模块代码前必须遵守的硬约束、包边界与门禁、唯一定义点清单、行为契约要点与验证命令。

文档分工：`README.md` 面向使用者（安装、用法、可选依赖警告）；`docs/design.md` 为设计事实来源（契约、语义、门禁与验收）；本文件面向开发代理与贡献者；`docs/testing.md` 面向测试维护者。

## 开发前提

- 改代码前先读 `docs/design.md`（§2 的 5 个公共类型逐字签名、§5 异常语义表、§6 的 14 条门禁断言）。需求与设计冲突时，先改设计再改代码。
- 未经设计决策，不得自行确定契约类行为（空值语义、异常类型与消息、批大小默认值、表头匹配规则、流所有权等），也不得新增或扩大公共 API 面。

## 硬性约束

### 技术基线

- **Java 8 双约束（语法 + API）**：`source` / `target` = `1.8`；主 JAR 内全部 class major = **52**。禁 `var` / `record` / `switch` 表达式 / text block（`"""`）/ `sealed` / `instanceof` 模式匹配；禁 `List.of` / `Map.of` / `Set.of` 等 Java 9+ 集合工厂与其它 Java 8 后 API。
- 源码 UTF-8；缩进 4 空格；注释一律简体中文（保留英文原文的只有 javadoc 标签名、代码标识符、协议字面量与异常消息）；原创文件写统一版权头，既有版权块不得改写。
- 行尾：`.md` 与模块 Java 源码 CRLF。模块构建 / 测试在**模块目录**执行（门禁依赖相对路径 `src/main/java`）。

### 依赖（不可推翻）

- pom 仅两项依赖：`com.alibaba:easyexcel:3.3.2`（**`optional`**，唯一第三方内核）与 `junit:junit:4.13.2`（`test`）。
- 模块**不声明任何 `cn.aifei` 依赖**，源码零 `cn.aifei.*` 引用、不向下游传递框架构件。
- **不得**新增其它第三方依赖；**不得**引入任何日志绑定（`slf4j-simple` / `logback` / `log4j` 一律禁止；EasyExcel 传递的 `slf4j-api` 仅 API，消费方自行选择绑定）。
- 零 DB：全模块禁 `import java.sql.`，不声明 JDBC 驱动 / 连接池坐标；零 Web 面：库模块禁 `import io.undertow.`。

### 公共面收敛（不得放宽）

- 根包 `cn.hg.aifei.excel` 精确 **5 个公共类型**：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`。不得增删、不得改名；变更须先改 `docs/design.md` §2 并过设计决策。
- 公共签名零第三方类型、零框架类型：只出现 JDK 类型（`InputStream` / `OutputStream` / `Class` / `List` / `Consumer` / 基本类型 / `String`）+ 本模块类型；不出现 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`。`internal.easyexcel` 为非承诺实现层，其类型不得出现在任何公共签名。
- 无 provider / 无 SPI / 无 `META-INF/services`；无自定义转换器 SPI，`@ExcelColumn` 只有 `value` / `index` 两属性，`@ExcelIgnore` 无属性。
- 类型职责与命名依据：`ExcelUtil` 为唯一无状态静态入口（`public final` + 私有无参构造 + 全 `static`，不 implements `AutoCloseable`），收敛全部 11 个公共静态方法（`readAll` / `read` / `write` / `fillTemplate` / `writer` / `template` 各自重载）；`ExcelSession` 为有状态会话对象（`public final implements AutoCloseable`，2 个私有构造 + 包级创建工厂 `openWriter` / `openTemplate`），只出 4 个公共方法 `write` / `fill` / `finish` / `close`，由 `ExcelUtil.writer` / `ExcelUtil.template` 创建；`ExcelUtil` 只出静态方法、不出会话状态，`ExcelSession` 只出会话方法、不出静态入口。
- 后缀语义：`Util` = 无状态工具类——只提供 `public static` 方法、结果仅由入参决定、不依赖运行期装配（容器 / 注册表 / 连接 / 配置）、无装配期，任何时刻调用都成立（去掉入参即产不出结果）；`Kit` = 依赖装配入口（`Plugin.start()`）完成的有状态门面，本模块无此形态类型。

## 包边界与门禁

`ArchitectureBoundaryTest`（**14 例**）扫描 `src/main/java`（`testSourcesOfflineOnly` 扫 `src/test/java`）全部 `.java`：

| # | 测试方法 | 断言 |
| --- | --- | --- |
| ① | `easyExcelOnlyInAdapter` | `import com.alibaba.` / `org.apache.poi.` 只允许在 `internal/easyexcel/` 下（含 `ExcelTemplateAdapter` / `RowMapper` 等适配层类型） |
| ② | `noFrameworkReference` | 全模块零 `import cn.aifei.` |
| ③ | `noWebOrSqlInLibrary` | 全模块零 `import io.undertow.` / `import java.sql.` |
| ④ | `noSlf4jBinding` | 全模块零 `import org.slf4j.`；pom 不声明日志绑定 |
| ⑤ | `publicSurfaceExact` | 根包直接子 `.java` 精确 **5** 且文件名集合精确等于 `EXPECTED_ROOT_TYPES_SET`（`ExcelUtil.java` / `ExcelSession.java` / `ExcelException.java` / `ExcelColumn.java` / `ExcelIgnore.java`） |
| ⑥ | `publicSignaturesNoThirdParty` | 5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量 |
| ⑦ | `noSqlOrJdbcInPom` | pom 零 `java.sql` / JDBC 驱动 / 连接池坐标 |
| ⑧ | `java8Compatibility` | 零 Java 8 后语法 / API（含 `instanceof` 模式匹配） |
| ⑨ | `noServiceProvider` | 零 `ServiceLoader` / `META-INF/services` / `converterClass` |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 只允许在 `internal/easyexcel/ExcelDeps.java` |
| ⑪ | `annotationShapeExact` | `ExcelColumn` 仅 `value` / `index` 两属性；`ExcelIgnore` 无属性 |
| ⑫ | `batchSizeDefaultOnlyInExcelUtil` | 默认批大小 `1000` 字面量只允许在根包 `ExcelUtil.java`（且 `ExcelUtil.java` 必须含 `1000`） |
| ⑬ | `errorMessagesOnlyInErrors` | 消息前缀 `excel: ` 只允许在 `internal/easyexcel/ExcelErrors.java` |
| ⑭ | `testSourcesOfflineOnly` | 测试源码 `http(s)://` host 只能是 `127.0.0.1` / `localhost` |

门禁不得为兼容错误用法而放宽或绕过；新增例外必须先改 `docs/design.md` §6 再改断言。门禁外构建期断言：主 JAR 全部 class major = 52；`mvn dependency:tree` 仅 `easyexcel:3.3.2`（`optional`）及其传递项 + `junit:4.13.2`（`test`）。

## 唯一定义点清单（实现类不得复制）

| 规则 | 唯一定义点 |
| --- | --- |
| 根包公共类型集合（精确 5） | `docs/design.md` §2 + 门禁 ⑤ |
| `ExcelException` 构造与全部异常消息措辞 | `internal.easyexcel.ExcelErrors` |
| EasyExcel 可选依赖探测（唯一 `Class.forName`） | `internal.easyexcel.ExcelDeps#requireEasyExcel` |
| 字段参与 / 表头名 / 列序 / 类型校验 | `internal.easyexcel.RowMapper` |
| 写出值转换（`char` / `Character`、`LocalTime` → 字符串，常规写与模板填充共用） | `internal.easyexcel.RowMapper#toCellValue` |
| 模板行映射（字段名原样为 key，值经 `toCellValue`） | `internal.easyexcel.RowMapper#templateValues` |
| 模板字节读取（全量读入、读取失败、不关闭模板流） | `internal.easyexcel.ExcelTemplateAdapter#readTemplateBytes` |
| 读路径关闭抑制包装（`close()` 空操作，防止内核 `.xls` 路径关闭调用方流） | `internal.easyexcel.ExcelReaderAdapter` 私有静态内部类 `NonClosingInputStream` |
| writer 会话：默认 Sheet 名、表头写入时机、多次追加、finish 收尾、默认产出 | `internal.easyexcel.ExcelWriterAdapter` |
| 模板会话：`withTemplate` 装配、Sheet 定位、固定 `forceNewRow(true)`、`fill` 失败终止、`finish` 幂等 | `internal.easyexcel.ExcelTemplateAdapter` |
| 读 builder 装配（唯一 `EasyExcelFactory.read(...)`） | `internal.easyexcel.ExcelReaderAdapter` |
| 分批回调：`invoke` / 末批兜底 / 回调异常包装 | `internal.easyexcel.BatchReadListener` |
| 默认批大小 `1000`（仅两参 `read` 重载） | 根包 `ExcelUtil.DEFAULT_BATCH_SIZE` |
| 一次性读入口与「仅小文件」内存边界声明 | 根包 `ExcelUtil`（`readAll`） |
| 一次性写 / 模板一次填充入口与入参校验顺序 | 根包 `ExcelUtil`（`write` / `fillTemplate`） |
| `rows` 非 null 且无 null 元素的校验（`fill` 与 `fillTemplate` 共用） | 根包 `ExcelSession#requireRows(List, String)` |
| 会话类型互斥（场景 19 / 20）与 `ExcelUtil` 公共入口参数校验顺序 | 根包 `ExcelUtil` / `ExcelSession` |
| 流所有权（一律不关闭调用方流，含模板流） | 根包公共 API javadoc 契约 |

## 行为契约要点速查

- **格式交内核**：读入口（`ExcelUtil.read` 两参 / 四参、`ExcelUtil.readAll`）按文件内容由 EasyExcel 自动识别 `.xls` / `.xlsx`，模块不前置判定或拦截；模板格式交 EasyExcel 处理（当前 3.3.2 可填充 `.xlsx` 模板，`.xls` 模板交内核处理并在创建会话时失败，统一抛 `ExcelException` 并保留最内层 cause，不承诺填充）；写入口无格式参数、不做格式拦截，默认产出由内核决定（当前 `.xlsx`，ZIP 签名 `PK` 起始），不承诺 `.xls` 写出；损坏 / 非法内容统一 `ExcelException` 并保留 cause。
- **流式读**：`ExcelUtil.read` 默认 `batchSize=1000`；逐行 SAX 解析、满批回调、末批不足兜底一次；0 数据行不回调空批；回调后不再持有该批引用，内存 `O(batchSize)`；回调内抛异常包装 `ExcelException`（保留 cause）并中止；不关闭 `in`（读前以关闭抑制包装交内核，兼容内核 `.xls` 路径关闭入参流）。
- **流式写**：`ExcelUtil.writer` 创建 `ExcelSession` 会话时不写 `out`；首次 `write`（含空列表）写一次表头，同实例多次 `write` 按序追加同一 Sheet；`finish()` / `close()` 幂等（flush + 关闭内核 writer，不关闭 `out`）；已 `finish` 后再 `write` 抛 `ExcelException`；会话对象非线程安全。
- **模板导出**：`ExcelUtil.template(templateIn, out, type[, sheetName])` / `ExcelUtil.fillTemplate(...)`；模板流全量字节读入内存后交 EasyExcel 解析并构建工作簿（`.xls` 模板、非 Excel / 空 / 损坏 / 截断内容在创建会话时统一抛 `ExcelException` 并保留最内层 cause；模板读取失败保留 cause），两步均在向 `out` 写字节前完成；创建会话不写 `out`，不关闭 `templateIn` / `out`。`sheetName` 为空填充模板第 0 个 Sheet，非空要求模板存在同名 Sheet。`fill` 仅模板会话可用（writer 会话调用或模板会话调 `write` 抛 `ExcelException`）；`rows` 为 null 或含 null 元素抛 `ExcelException`；空列表合法且不短路；字段值为 null 留空；占位符 `{.字段名}` 按字段名原样严格相等匹配（`@ExcelColumn.value` / `index` 不参与）；固定 `forceNewRow=true` 下推列表下方固定区域；多批 `fill` 按序追加、不重写模板静态区；`finish()` / `close()` 幂等；已结束或填充失败终止后再 `fill` 抛 `ExcelException`，失败后 `finish()` 不再写出数据；会话对象非线程安全。
- **模板内存边界**：模板整体字节读入内存并构建工作簿，固定 `forceNewRow=true` 使工作簿驻留内存；内存与模板及产出规模相关，**不承诺 `O(batchSize)`**；大文件无模板导出仍用 `ExcelUtil.writer`。
- **一次性静态入口**：`ExcelUtil.readAll` 一次性全量读，**内存 `O(行数)`，仅小文件**，大文件用 `ExcelUtil.read`，无数据行返回非 null 空 `List`；`ExcelUtil.write` 是 writer 会话语法糖，`rows` 为 null / 空时写表头后结束；`ExcelUtil.fillTemplate` 是模板会话语法糖（先校验全部入参含 `rows` 元素，再创建会话 → `fill` → `finish`）。`ExcelUtil` 只提供 `public static` 方法、结果仅由入参决定，无运行期装配、无 Plugin 装配期；`ExcelSession` 只出会话方法 `write` / `fill` / `finish` / `close`。
- **注解映射**：默认全部当前类声明字段参与（不含父类，跳过 `static` / `transient`）；`@ExcelIgnore` 优先排除；`@ExcelColumn.value` 指定表头名（缺省用字段名原样匹配，严格相等）；`index >= 0` 按列位置定位、优先于表头名；重复 index / 重复表头 → `ExcelException`。模板占位符名恒为字段名原样。
- **内置类型**：`String`、八种基本类型及包装、`BigDecimal` / `BigInteger`、`java.util.Date`、`LocalDate` / `LocalDateTime` / `LocalTime`、`char` / `Character`；其它类型读时转换错误、写与模板填充时报错；`char` / `Character` 与 `LocalTime` 写出统一经 `RowMapper#toCellValue` 转为字符串；无自定义转换器 SPI。
- **异常**：参数 / IO / 解析转换三段统一收敛 `ExcelException`（`extends RuntimeException`，公共方法不声明 `throws` 子句），消息带定位信息并保留 cause；业务方只 `catch`、不 `new`。EasyExcel 缺失时首次调用抛可读 `ExcelException`，禁止裸 `NoClassDefFoundError`。
- **本期不做**：新增 `.xls` 写出能力与格式选择参数 / 模块自定义格式探测、拦截与转换 / `.xls` 模板填充补齐 / CSV / 模板单值变量 `{字段名}` / 模板多列表区域与嵌套属性占位符与表达式 / 模板低内存流式导出 / 公式图片富文本批注合并单元格超链接条件格式数据验证 / 自定义转换器 SPI / JSR-303 / provider / 加密与宏模板 / 多 Sheet 高级编排 / 流式读回退（详见 `docs/design.md` §1.3）。

## 注释规范

- **语言**：一律简体中文；保留英文原文的只有 javadoc 标签名、代码标识符、协议字面量与异常消息。
- **javadoc**：5 个公共类型的每个公共方法必须写全 `@param` / `@return` / `@throws ExcelException`（`ExcelException` 两个构造器写 `@param`）；注解属性写用途与缺省语义；`internal` 成员在非自明处书写。
- **精简**：只写最终事实，不写设计过程、历史沿革、内部追踪编号与角色署名；不复述下一行代码、不写行尾注释、不留被注释掉的死代码 / TODO / 占位符。

## 验证

命令在 `aifei-excel/` 根目录执行（门禁依赖相对路径 `src/main/java`）：

```bash
mvn clean verify                                  # 必须 0 failure / 0 error / 0 skipped
mvn test -Dtest=ArchitectureBoundaryTest           # 仅跑架构门禁（14 例）
mvn dependency:tree                                # 断言：仅 easyexcel(optional) + junit(test)
javap -verbose target/classes/cn/hg/aifei/excel/ExcelUtil.class | findstr "major version"   # 期望 52
```

demo（仓库根平级目录 `aifei-excel-demo/`，端口 18150，离线可跑，不发布）：先在本模块执行 `mvn -q -DskipTests clean install` 安装快照到本地仓库，再在 demo 目录执行 `start-demo.bat` / `stop-demo.bat`（Linux / macOS：`start-demo.sh` / `stop-demo.sh`）。

> **零联网纪律**：全部单测离线；`.xlsx` / `.xls` / 模板样本由测试现场生成，不提交二进制到仓库。

## 文档同步要求

- 涉及公共行为的改动，必须同步 `docs/design.md`（契约）与 `README.md`（用法 / 可选依赖警告），并更新 `docs/testing.md`。
- 术语统一：无状态静态入口 `ExcelUtil` / 有状态会话对象 `ExcelSession` / 异常 `ExcelException` / 注解 `ExcelColumn`、`ExcelIgnore` / 适配层 `internal.easyexcel` / 批大小 `batchSize` / 流所有权 / 三段错误。
- 跨模块：与 `aifei-oss` 仅经 `InputStream` / `OutputStream` 组合（导入源 / 导出落盘），不产生代码依赖。
