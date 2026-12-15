# 变更日志

记录 aifei-excel 的版本变更，版本号遵循语义化版本。行为细节以 `README.md`（用法）与 `docs/design.md`（契约）为准，本文件只记版本差异与升级动作。本模块为库模块（SDK），示例工程 `aifei-excel-demo` 不发布。

## [1.0.0] - 2026-11-18

首版：Excel 读写与模板导出统一门面（注解表头映射 + 一次性便捷读写 + 流式分批读写 + 模板填充导出）；读入支持 `.xls` / `.xlsx`，由内核按文件内容自动识别，写出默认产出 `.xlsx`；坐标 `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT`（`packaging=jar`），Java 8（class major 52）。

### 新增

- `Excel`（流式门面）：静态 `read` 分批回调（默认 `batchSize=1000`，内存 `O(batchSize)`）、`writer` 会话同实例多次 `write` 追加、`template` 模板填充会话多次 `fill` 追加、`finish()` / `close()` 幂等收尾；读不关 `in`、写与模板填充不关 `out`（含模板输入流）。
- `ExcelKit`（一次性便捷门面）：`readAll` 全量读（仅小文件）、`write` 列表一次写、`fillTemplate` 模板一次填充导出；随取随用、无 Plugin 装配期。
- 模板导出：`Excel.template(templateIn, out, type[, sheetName])` + `fill(rows)` + `finish()`，或 `ExcelKit.fillTemplate(templateIn, out, type[, sheetName], rows)`；模板格式交 EasyExcel 处理（当前 `.xlsx` 模板可填充；`.xls` 模板交内核处理，解析失败统一 `ExcelException`，不承诺填充）；列表占位符 `{.字段名}` 按行模型字段名原样严格匹配（`@ExcelColumn.value` / `index` 不改变占位符名）；同会话多批追加、空列表合法且保留模板静态内容、字段值 null 留空、`rows` 为 null 或含 null 元素抛 `ExcelException`；固定 `forceNewRow=true` 下推列表下方固定区域；模板填充为对象模型、非流式，不承诺 `O(batchSize)`。
- 格式自动识别：读入 `.xls` / `.xlsx` 由 EasyExcel 按文件内容（签名）自动识别，模块不前置判定或拦截；写入口无格式选择参数、不做格式拦截，默认产出 `.xlsx`（ZIP 签名 `PK` 起始）；模板格式交 EasyExcel 处理；损坏 / 非法内容统一 `ExcelException` 并保留 cause。
- `ExcelException`（唯一模块异常）：三段失败（参数 / IO / 解析转换）统一收敛，消息带定位信息并保留底层 cause；业务方只 `catch`、不 `new`。
- `@ExcelColumn`（表头名 `value` / 列序 `index` 两属性）与 `@ExcelIgnore`（字段排除）：默认全部当前类字段参与，表头名严格相等匹配；`index >= 0` 优先按列位置定位。
- 内置常用类型转换（`String`、八种基本类型及包装、`BigDecimal` / `BigInteger`、`Date`、`LocalDate` / `LocalDateTime` / `LocalTime`、`char` / `Character`），`char` / `Character` 与 `LocalTime` 写出统一转为字符串；无自定义转换器 SPI。

### 实现

- 唯一实现内核为 `com.alibaba:easyexcel:3.3.2`，经 `internal.easyexcel` 非承诺适配层单点引用；POI 随其传递，库模块源码不直接 import POI；模板导出复用同一内核，不新增依赖。
- `internal.easyexcel` 承载字段映射（`RowMapper`，含写出值转换 `toCellValue` 与模板行映射 `templateValues`，唯一定义点）、读装配（`ExcelReaderAdapter` + `BatchReadListener`，含 `NonClosingInputStream` 关闭抑制包装）、写会话（`ExcelWriterAdapter`）、模板会话（`ExcelTemplateAdapter`，含 `readTemplateBytes` 模板字节读取）、异常构造（`ExcelErrors`，唯一构造点）与可选依赖探测（`ExcelDeps`，唯一 `Class.forName` 点）。
- 架构门禁 `ArchitectureBoundaryTest` 14 例守护公共面精确 5 类型、零第三方 / 零框架类型、Java 8、无 SPI、测试离线等边界。

### 兼容性

- **兼容性**：`xls` / `xlsx` 读写支持口径与归档基线保持一致（读入由内核按文件内容自动识别），模板格式交 EasyExcel 处理；净变更为新增模板导出能力（向后兼容的公共 API 扩展）。
- **模板导出为向后兼容的公共 API 扩展**：不新增根包公共类型（根包仍精确 5 个公共类型），能力扩展在既有 `Excel`（`template` / `fill`）与 `ExcelKit`（`fillTemplate`）方法上；模板格式按 EasyExcel 3.3.2 实际能力——当前 `.xlsx` 模板可填充，`.xls` 模板交内核处理失败统一 `ExcelException`（保留 cause），不承诺填充。
- **依赖口径**：**零 `cn.aifei` 依赖**（源码零引用、不向下游传递，消费方自带）；`com.alibaba:easyexcel:3.3.2` 为 `optional`（阻断传递，消费方须显式引入）；`junit:junit:4.13.2` 为 `test`。零日志绑定、零 DB、零 Web 面。
- **内核缺失行为**：未引入 `com.alibaba:easyexcel:3.3.2` 时，首次调用读写或模板导出 API 抛可读 `ExcelException`（提示补齐依赖），不泄漏裸 `NoClassDefFoundError`；模板入口失败前不向 `out` 写字节；属「能力按需引入」，非功能降级。
- **门面形态**：`Excel` 为有生命周期的流式会话对象（writer 会话与模板会话按类型互斥），`ExcelKit` 为无装配期的一次性便捷门面；均随取随用（不需要 Plugin）。

### 已知问题

- **POI 4.1.2 安全公告（P1，非阻塞）**：EasyExcel 3.3.2 固定依赖 POI 4.1.2；换用 5.5.1 需对 easyexcel 做 exclusion + 显式声明，可能破坏 EasyExcel 3.3.2 针对 POI 4.1.2 的二进制兼容。本版锁定 `com.alibaba:easyexcel:3.3.2` / POI 4.1.2。
- **`slf4j-api:1.7.32` 随 EasyExcel 传递**（仅 API，无绑定）：库模块源码零 `org.slf4j.*` 引用；消费方若已有其它 slf4j 版本由依赖仲裁决定，本模块不声明日志绑定。
- 模板填充为对象模型（非流式），内存与模板及产出规模相关，不承诺 `O(batchSize)`；单值变量 `{字段名}` 本期不填充。
- 本期不支持 CSV / 公式图片富文本 / 自定义转换器 SPI / 多 Sheet 编排等，属明确范围而非缺陷。
