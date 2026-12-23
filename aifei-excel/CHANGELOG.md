# 变更日志

记录 aifei-excel 的版本变更，版本号遵循语义化版本。行为细节以 `README.md`（用法）与 `docs/design.md`（契约）为准，本文件只记版本差异与升级动作。本模块为库模块（SDK），示例工程 `aifei-excel-demo` 不发布。

## [1.0.0] - 2026-11-18

首版：Excel 读写与模板导出统一入口（注解表头映射 + 一次性便捷读写 + 流式分批读写 + 模板填充导出）；读入支持 `.xls` / `.xlsx`，由内核按文件内容自动识别，写出与模板导出默认产出 `.xlsx`；坐标 `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT`（`packaging=jar`），Java 8（class major 52）；根包精确 5 个公共类型。

### 新增

- `ExcelUtil`（唯一无状态静态入口，11 个公共静态方法）：`readAll(in, type)` 一次性全量读（返回全部数据行，无数据行返回非 null 空 `List`；内存 `O(行数)`，仅定位小文件）；`read(in, type, batchConsumer)` / `read(in, type, batchSize, batchConsumer)` 分批回调（默认 `batchSize=1000`，内存 `O(batchSize)`，0 数据行不回调空批）；`write(out, type, rows)` / `write(out, type, sheetName, rows)` 列表一次写；`fillTemplate(templateIn, out, type, rows)` / `fillTemplate(templateIn, out, type, sheetName, rows)` 模板一次填充导出；`writer(out, type)` / `writer(out, type, sheetName)` 与 `template(templateIn, out, type)` / `template(templateIn, out, type, sheetName)` 创建会话。`public final` + 私有无参构造 + 全 `static`，结果仅由入参决定，无运行期装配、无 Plugin 装配期；不关闭调用方传入的 `in` / `out`（含模板输入流）。
- `ExcelSession`（有状态会话对象，4 个公共方法，`implements AutoCloseable`）：`write(List<T>)` 同会话多次追加（首次 `write` 含空列表写一次表头，未写直接 `finish()` 补写表头）；`fill(List<T>)` 模板会话多次填充（空列表合法、不重写模板静态区、不重复表头）；`finish()` / `close()` 幂等收尾（flush 并关闭内核 writer，不关闭 `out`）；writer 会话与模板会话按类型互斥（混用抛 `ExcelException`，提示用 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)` 创建对应会话）；已结束或填充失败终止后再 `write` / `fill` 抛 `ExcelException`；会话对象非线程安全。
- 模板导出：基于调用方模板与行模型列表，按列表占位符 `{.字段名}` 逐行填充；占位符按字段名原样严格匹配（`@ExcelColumn.value` / `index` 不改变占位符名）；同会话多批追加、空列表合法且保留模板静态内容、字段值 `null` 留空、`rows` 为 `null` 或含 `null` 元素抛 `ExcelException`；固定 `forceNewRow=true` 下推列表下方固定区域；模板填充为对象模型、非流式，不承诺 `O(batchSize)`。
- `ExcelException`（唯一模块异常）：参数 / IO / 解析转换三段失败统一收敛，消息带定位信息并保留底层 cause；业务方只 `catch`、不 `new`。
- `@ExcelColumn`（表头名 `value` / 列序 `index` 两属性）与 `@ExcelIgnore`（字段排除）：默认全部当前类字段参与，表头名严格相等匹配；`index >= 0` 优先按列位置定位。
- 内置常用类型转换（`String`、八种基本类型及包装、`BigDecimal` / `BigInteger`、`Date`、`LocalDate` / `LocalDateTime` / `LocalTime`、`char` / `Character`）；`char` / `Character` 与 `LocalTime` 写出统一转为字符串；无自定义转换器 SPI。

### 实现

- 唯一实现内核为 `com.alibaba:easyexcel:3.3.2`，经 `internal.easyexcel` 非承诺适配层单点引用；POI 随其传递，模块源码不直接 import POI。
- `internal.easyexcel` 承载字段映射（`RowMapper`，含写出值转换 `toCellValue` 与模板行映射 `templateValues`）、读装配（`ExcelReaderAdapter` + `BatchReadListener`，含 `NonClosingInputStream` 关闭抑制包装）、写会话（`ExcelWriterAdapter`）、模板会话（`ExcelTemplateAdapter`，含 `readTemplateBytes` 模板字节读取）、异常构造（`ExcelErrors`，唯一构造点）与可选依赖探测（`ExcelDeps`，唯一 `Class.forName` 点）。
- 内部命名整理（非承诺）：`ExcelWriterAdapter.appendRows` 更名 `writeRows`；`RowMapper` 类 javadoc 列明承载的五项规则（元数据 / 表头解析 / 双向映射 / 值转换 / 类型校验），并移除无引用的 `fields()`。
- 架构门禁 `ArchitectureBoundaryTest` 14 例守护根包精确 5 类型、零第三方 / 零框架公共签名、Java 8、无 SPI、测试离线等边界。

### 兼容性

- 读入支持 `.xls` / `.xlsx`，由内核按文件内容自动识别；写与模板导出无格式选择参数，默认产出由内核决定（当前 `.xlsx`，ZIP 签名 `PK` 起始）；模板格式交 EasyExcel 处理（当前 `.xlsx` 模板可填充，`.xls` 模板交内核处理并在创建会话时统一抛 `ExcelException`，不承诺填充）。
- 依赖口径：模块 pom 仅 `com.alibaba:easyexcel:3.3.2`（`optional`，阻断传递，消费方须显式引入）与 `junit:junit:4.13.2`（`test`）；不声明 `cn.aifei` 依赖，零日志绑定、零 DB、零 Web 面。
- 内核缺失行为：未引入 `com.alibaba:easyexcel:3.3.2` 时，首次调用任一读写或模板导出入口抛可读 `ExcelException`（提示补齐依赖），不泄漏裸 `NoClassDefFoundError`；模板入口失败前不向 `out` 写字节。
- 类型形态与命名：`ExcelUtil` 为无状态静态入口（`Util` 后缀：只提供 `public static` 方法、结果仅由入参决定、不依赖运行期装配，无装配期），只出静态方法、不出会话状态；`ExcelSession` 为有状态会话对象（`Session` 后缀：`finish` / `close` 收尾，可 try-with-resources），只出会话方法、不出静态入口；writer 会话与模板会话按类型互斥。

### 已知问题

- POI 4.1.2 安全公告（非阻塞）：EasyExcel 3.3.2 固定依赖 POI 4.1.2；换用 5.5.1 需对 easyexcel 做 exclusion + 显式声明，可能破坏 EasyExcel 3.3.2 针对 POI 4.1.2 的二进制兼容。本版锁定 `com.alibaba:easyexcel:3.3.2` / POI 4.1.2，升级与否由接入方决定。
- `slf4j-api:1.7.32` 随 EasyExcel 传递（仅 API，无绑定）：模块源码零 `org.slf4j.*` 引用；消费方若已有其它 slf4j 版本由依赖仲裁决定，本模块不声明日志绑定。
- 模板填充为对象模型、非流式，内存与模板及产出规模相关，不承诺 `O(batchSize)`；单值变量 `{字段名}` 不填充。
- 不支持 CSV / 公式图片富文本 / 自定义转换器 SPI / 多 Sheet 编排等，属明确范围而非缺陷。
