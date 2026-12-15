# PRD：aifei-excel（Excel 读写门面 SDK）

> **归档状态：历史任务输入，只读归档**（2026-11-18 归档）。`aifei-excel` 已按第一档计划交付 1.0.0；本文件是其需求快照的**交付后补录**——原始任务输入未单独落盘，内容依 `aifei-excel/docs/design.md`、`AGENTS.md`、`README.md`、`docs/testing.md` 与规划文档回溯整理，**不作为现行设计依据**。契约现行事实见 `aifei-excel/docs/design.md`，用法见 `README.md`，开发约束见 `AGENTS.md`。
>
> 本文件是**任务输入**，不是 PRD / 设计。第四节「已定档决策」为交付时已生效的口径，不得重复询问或改写。
>
> 全文以**已交付视角**陈述：需求条目均为 1.0.0 已实现并已验收的能力；凡依交付事实回溯推断的口径，标注「假设（回溯）」（见第十二节）。
>
> 关联：`../计划/aifei-eco-modules 模块规划与排期.md` §2.3（能力域「数据文件」）、§3.1（第一档已交付清单）。

## 一、背景

生态已有 `aifei-oss` 负责「文件往哪存」，但**缺 Excel 读写能力**：业务普遍各自裸用 POI / EasyExcel，注解映射、流式大文件、异常口径各写各的，每个应用抄一遍。

本模块补齐**统一 Excel 读写门面**。规划文档 §2.3 将其归入「数据文件」能力域；与 `aifei-oss` 是组合关系而非依赖关系——「Excel 怎么读写」归本模块，「文件往哪存」归 oss，两者经 `InputStream` / `OutputStream` 对接。

## 二、产品目标与成功标准

### 2.1 产品目标

为 aifei 应用提供**一套 Excel 读写门面**，使业务开发者不再各自裸用 POI / EasyExcel：注解约定表头名与列序、小文件一次性读写、大文件流式分批读写、失败一律收敛为一种可读异常。使用者是**做导入导出的业务开发者**与**管理依赖口径的应用维护者**；成功标准是「掌握 5 个公共类型即可完成全部读写」「导入导出口径在模块内唯一、换项目不必重写」「十万行不 OOM」「未引内核时得到可读提示而非 `NoClassDefFoundError`」，且每条都能被单测、门禁断言、`dependency:tree` 或 `javap` 机械判定（见 2.2）。

- 坐标：`io.github.gollyhu:aifei-excel:1.0.0`（`packaging=jar`）
- 包名：`cn.hg.aifei.excel`
- 技术基线：**Java 8**（语法与 API 双约束，主 JAR class major = 52）

四件事，一件一个落点：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | **注解表头映射**：表头名 / 列序 / 排除字段，统一字段参与语义 | 注解 `ExcelColumn` / `ExcelIgnore` + `internal.easyexcel.RowMapper`（唯一映射定义点） |
| 2 | **一次性便捷读写**（小文件）：全量读成 `List`、列表一次写 | `ExcelKit` |
| 3 | **流式读写**（大文件）：分批读回调、同流多次追加写，内存 `O(batchSize)` | `Excel` 会话 + `internal.easyexcel.BatchReadListener` / `ExcelWriterAdapter` |
| 4 | **统一异常**：参数 / IO / 解析转换三段收敛，保留 cause | `ExcelException` + `internal.easyexcel.ExcelErrors`（唯一构造点） |

### 2.2 成功标准（均已达成，逐条可机械判定）

| # | 成功标准 | 机械判定 | 交付实测 |
| --- | --- | --- | --- |
| S1 | 掌握 5 个公共类型即可完成全部读写 | 根包精确 5 类型；公共签名零第三方 / 零框架类型 | 门禁⑤⑥ + `PublicApiContractTest`（9 例）通过 |
| S2 | 大文件内存不随总行数增长 | 回调期间驻留对象数 ≤ `batchSize` | `ExcelReadTest` 内存边界用例（计数器）通过 |
| S3 | 映射 / 消息 / 批大小 / 流所有权口径在模块内唯一 | 每类规则仅一处定义点，实现类不得复制 | 门禁⑪⑫⑬ + `AnnotationMappingTest`（12 例） |
| S4 | 失败可解释、可统一 `catch` | 全部失败 = `ExcelException`，消息含定位信息并保留 cause | `ExcelExceptionTest`（6 例）通过 |
| S5 | 未引内核时报错可读 | 首次调用抛可读 `ExcelException`，非裸 `NoClassDefFoundError` | `ExcelExceptionTest` 场景 12 |
| S6 | 依赖与字节码基线可控 | 依赖三项（`provided` / `optional` / `test`）；class major 52 | `dependency:tree` + `javap` |
| S7 | 能力可被人看见、可离线真跑 | demo 18150 真实完成「上传解析 + 两种导出」 | demo 实测：`/page` 200、xlsx `PK` 头、`code=0 rows=12` |
| S8 | 可交接、可回归 | 61 例 `0 failure / 0 error`（门禁 14 + 功能 47） | `mvn clean verify` |

## 三、用户故事

角色限定为真实消费方：**业务开发者**（在应用里写导入导出）与**应用维护者**（管依赖与升级口径）。不涉及 C 端用户。

| # | 角色 | 故事 | 对应需求 |
| --- | --- | --- | --- |
| US-01 | 业务开发者 | 作为业务开发者，我希望在行模型上用注解声明表头名与列序，以便不必为每张表手写列下标与取值代码 | P0-04 |
| US-02 | 业务开发者 | 作为业务开发者，我希望一行代码把小 Excel 读成 `List`、把列表写回文件，以便在管理后台做简单导入导出 | P0-03 |
| US-03 | 业务开发者 | 作为业务开发者，我希望大文件按批回调处理且内存不随行数增长，以便导入十万行不 OOM | P0-01 |
| US-04 | 业务开发者 | 作为业务开发者，我希望同一个 writer 会话分批多次追加写，以便边算边写、不必先在内存拼全量列表 | P0-02 |
| US-05 | 业务开发者 | 作为业务开发者，我希望模块不关闭我传入的流，以便我在同一存储流 / 响应流上继续操作 | P0-06 |
| US-06 | 业务开发者 | 作为业务开发者，我希望所有失败只有一种异常且消息带行号、列名，以便一个 `catch` 收口并直接定位坏数据 | P0-07 |
| US-07 | 应用维护者 | 作为应用维护者，我希望未引 easyexcel 时得到可读提示而不是类缺失堆栈，以便分辨「依赖没加」与「代码写错」 | P0-07 |
| US-08 | 应用维护者 | 作为应用维护者，我希望依赖只有三项、三方内核可选且不向下传递，以便按需引入、不被强加整棵 POI 树 | P0-08 |
| US-09 | 应用维护者 | 作为应用维护者，我希望公共面与边界被门禁和单测锁死、字节码版本可查，以便升级换代不出现静默的契约漂移 | P0-08 |
| US-10 | 业务开发者 | 作为业务开发者，我希望有示例工程能离线真跑一遍上传解析与两种导出，以便先看效果再接自己的业务 | P0-09 |

## 四、已定档决策（不可推翻）

1. **交付性质 = 库模块（SDK），不是业务应用工程**：无 `AppConfig` / `Launcher` / `@Path` Service / `service/` 业务包 / 业务库表 / `Db+Row` / `Generator` / 服务拓扑 / 部署架构 / 数据层实现。
2. **无 Plugin、无配置键、无 `aifei` 接入包**：无连接资源、无配置可解析，全部行为由方法入参显式传入（对齐 `aifei-trace` 先例）。
3. **根包公共 API 精确 5 个类型**：`Excel` / `ExcelKit` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`；不得增删改名，变更须先改 `design.md` §5 并过设计决策。
4. **公共签名零第三方类型、零框架类型**：只出现 JDK 类型 + 本模块类型；`com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*` 不得出现在公共签名。
5. **依赖三项封顶**：`cn.aifei:aifei-all:1.1.2`（`provided`）、`com.alibaba:easyexcel:3.3.2`（`optional`，唯一第三方内核）、`junit:4.13.2`（`test`）。
6. **无 provider / 无 SPI / 无 `META-INF/services`**；不设自定义转换器 SPI，只用 EasyExcel 内置常用类型转换器。
7. **`internal.easyexcel` 为非承诺实现层**：可引用 EasyExcel / POI，但不得被公共面签名暴露。
8. **每类规则唯一定义点**：异常构造与消息、可选依赖探测、字段映射、writer 会话、读 builder 装配、批回调、默认批大小、流所有权，各只有一个定义点，实现类不得复制。
9. **命名例外**：`Excel` 是流式会话对象（final + 私有构造 + 静态工厂），`ExcelKit` 是一次性便捷门面——均非典型 `Util` / `Kit`，名字由定档冻结。

## 五、需求池与分级

### 5.1 分级口径

| 级别 | 含义（本文件口径） | 依据 |
| --- | --- | --- |
| **P0** | 1.0.0 已交付并已通过验收的能力 | `aifei-excel/docs/design.md` §14 AC-01…AC-14 全「通过」；`docs/testing.md`「AC ↔ 用例 ↔ 结果」台账 |
| **P1** | 设计文档明示「1.1 演进」、或原文即标注 P1 的项；本期未交付、无承诺工期 | `design.md` §3 D8、§2.5、§13 事项 3 / 5 / 7 |
| **P2** | `design.md` §1.3「本期不做」中的其余项；明确不做、无优先级与排期表述 | `design.md` §1.3；模块 `AGENTS.md`「本期不做」 |

> **假设（回溯）**：P1 / P2 的划分规则来自上述文档的显式表述，不是原始需求的业务优先级（原始需求未落盘、无优先级记载）。详见 A4、Q2。

### 5.2 P0（已交付，本期范围）

| 编号 | 能力 | 要求 | 验收 |
| --- | --- | --- | --- |
| P0-01 | 分批读 | `Excel.read` 按行 SAX 解析，满 `batchSize` 回调一次，末批不足兜底一次；0 数据行（仅表头 / 空 Sheet）不回调空批；回调后不再持有该批引用，内存 `O(batchSize)`；两参重载默认 `batchSize=1000` | GWT-01…05；`ExcelReadTest`（7 例） |
| P0-02 | 会话写 | `Excel.writer` 创建会话时不写 `out`；首次 `write`（含空列表）写一次表头；同实例多次 `write` 追加同一 Sheet；`finish()` / `close()` 幂等；已 `finish` 后再 `write` 抛 `ExcelException` | GWT-06…10；`ExcelWriteTest`（7 例） |
| P0-03 | 便捷门面 | `ExcelKit.readAll` 一次性全量读（内存 `O(行数)`，仅小文件，无数据行返回空 `List`）；`ExcelKit.write` 为「会话 + 一批写 + `finish()`」语法糖，`rows` 为 null / 空时写表头后结束 | GWT-11…13；`ExcelKitTest`（6 例） |
| P0-04 | 注解映射 | 默认全部当前类声明字段参与（不含父类，跳过 `static` / `transient`）；`@ExcelIgnore` 优先排除；`@ExcelColumn.value` 指定表头名（缺省用字段名原样匹配，严格相等）；`index>=0` 按列位置、优先于表头名；重复 index / 重复表头报错 | GWT-14…15；`AnnotationMappingTest`（12 例） |
| P0-05 | 内置类型 | `String`、八种基本类型及包装、`BigDecimal` / `BigInteger`、`java.util.Date`、`LocalDate` / `LocalDateTime` / `LocalTime`、`char` / `Character`；其它类型读时转换错误、写时参数错误 | GWT-16…17 |
| P0-06 | 流所有权 | 一律不关闭调用方传入的流：读不关 `InputStream`，`finish()` / `close()` 只 flush 并关闭内核 writer，不关 `OutputStream` | GWT-18；`PublicApiContractTest`（9 例） |
| P0-07 | 异常 | 三段错误统一收敛 `ExcelException`（`extends RuntimeException`，无 `throws` 子句），消息带定位信息并保留 cause；业务方只 `catch`、不 `new`；内核缺失抛可读异常 | GWT-19…21；`ExcelExceptionTest`（6 例） |
| P0-08 | 公共面 / 门禁 / 构建 | 根包精确 5 类型、公共签名零第三方与框架类型、`internal.easyexcel` 为唯一适配层、架构门禁 14 例、依赖三项、class major 52 | GWT-22…25 |
| P0-09 | 交付配套 | 文档四件套（`README.md` / `docs/design.md` / `docs/testing.md` / `AGENTS.md`）+ demo（18150，离线不发布）+ 根 `README.md` 模块总览条目 | GWT-26…27 |

### 5.3 P1（本期未交付，有显式演进或风险表述）

| 编号 | 项 | 边界 | 依据 |
| --- | --- | --- | --- |
| P1-01 | 自定义转换器 SPI | `@ExcelColumn` 增 `converterClass`、注册自定义 `Converter`；本版注解只有 `value` / `index` | `design.md` §3 D8「未来需要时作为 1.1 演进」；§1.3 第 4 项 |
| P1-02 | 父类字段映射 | 本版只扫当前类声明字段；继承字段映射留待演进 | `design.md` §6.5 + §13 事项 7「作为 1.1 演进」（**不在 §1.3 表内**，见 A7 / Q3；已裁定保留在 P1） |
| P1-03 | POI 4.1.2 安全公告处置（风险项，非能力） | 本版锁 `easyexcel:3.3.2` / POI 4.1.2 不动；是否整体升级由主理人决定 | `design.md` §2.5 + §13 事项 3（原文标注「P1 非阻塞」） |
| P1-04 | 发布元数据（Central） | 本轮 pom 不含 Central 发布 profile 与 licenses / developers / scm | `design.md` §10.1 + §13 事项 5（待拍板，非阻塞） |

### 5.4 P2（明确不做，无承诺、未排期）

| 编号 | 项 | 边界 | 依据 |
| --- | --- | --- | --- |
| P2-01 | CSV 读写 | 只支持 xls / xlsx；不暴露 CSV API | `design.md` §1.3 第 1 项 |
| P2-02 | 模板导出 | 不做 `withTemplate` 填充，只做注解模型平铺导出 | §1.3 第 2 项 |
| P2-03 | 公式 / 图片 / 富文本 / 批注 / 合并单元格 / 超链接 | 只读写单元格标量值 | §1.3 第 3 项 |
| P2-04 | JSR-303 / Bean Validation | 不做字段校验注解，值合法性由使用方保证 | §1.3 第 5 项 |
| P2-05 | provider / SPI / 多后端 | 只有 EasyExcel 一条实现路径，无后端切换 | §1.3 第 6 项 |
| P2-06 | 独立配置键 / Plugin / 命名实例 | 无 `excel.*` 配置键、无 Plugin、无多实例注册表 | §1.3 第 7 项 |
| P2-07 | 加密 / 密码保护 / 数字签名文档 | 不处理受保护工作簿 | §1.3 第 8 项 |
| P2-08 | 多 Sheet 高级编排 | 读第 0 个 Sheet、写单 Sheet | §1.3 第 9 项 |
| P2-09 | 流式读的随机访问 / 回退 | 单向逐批读，回调后不可回退、不缓存历史批 | §1.3 第 10 项 |

## 六、P0 逐条验收标准（Given / When / Then）

判定条件均为可机械验证项：能被单测断言、架构门禁断言、`dependency:tree`、`javap` 或文件检查固定判定。消息逐字以 `design.md` §7.5 为唯一措辞来源。

| GWT | 对应 P0 | Given（前置） | When（动作） | Then（可机械判定） | 验证通道 |
| --- | --- | --- | --- | --- | --- |
| GWT-01 | P0-01 | 现场生成的 xlsx（2500 数据行），`batchSize=1000` | `Excel.read(in, OrderRow.class, 1000, c)` | 回调 3 次，批大小序列 `[1000,1000,500]`，末批不足仍回调一次 | `ExcelReadTest` |
| GWT-02 | P0-01 | 同一 xlsx | 两参重载 `Excel.read(in, OrderRow.class, c)` | 批大小序列与 GWT-01 一致（等价 `batchSize=1000`） | `ExcelReadTest` + 门禁⑫ |
| GWT-03 | P0-01 | 10 万行样本 | 回调内以计数器统计当前驻留对象数 | 峰值 ≤ `batchSize`，不随文件总行数线性增长 | 内存边界用例（计数器，非全量 `List`） |
| GWT-04 | P0-01 | `batchSize=0` | 四参 `read` | 抛 `ExcelException`，消息逐字 `excel: batchSize must be positive, but was: 0` | `ExcelReadTest` + 门禁⑬ |
| GWT-05 | P0-01 | 3 批样本，回调内抛 `IllegalStateException` | `Excel.read` | 抛 `ExcelException` 且 `getCause()` 为该异常；后续批次不再回调 | `ExcelReadTest` |
| GWT-06 | P0-02 | 空 `ByteArrayOutputStream` | `Excel.writer(out, OrderRow.class, "订单")` 后立即查 `out.size()` | `out.size()==0`（建会话不写 `out`） | `ExcelWriteTest` |
| GWT-07 | P0-02 | 同一 writer 会话 | `write(b1=1000 行)` → `write(b2=500 行)` → `finish()` → 读回 | 表头仅 1 次；数据行 1500 且顺序与写入一致（同一 Sheet） | `ExcelWriteTest` |
| GWT-08 | P0-02 | 会话已 `finish()` | 再次 `finish()` / `close()` | 均不抛异常、不产生额外字节（幂等） | `ExcelWriteTest` |
| GWT-09 | P0-02 | 会话已 `finish()` | 再 `write(batch)` | 抛 `ExcelException`，消息逐字 `excel: writer session already finished, create a new writer` | `ExcelWriteTest` + 门禁⑬ |
| GWT-10 | P0-02 | 新会话，未 `write` | 直接 `finish()` 后读回 | 文件含表头行、数据行 0（finish 补写表头） | `ExcelWriteTest` |
| GWT-11 | P0-03 | 0 数据行样本 | `ExcelKit.readAll(in, T.class)` | 返回非 null 且 `size()==0` 的 `List` | `ExcelKitTest` |
| GWT-12 | P0-03 | 12 行 POJO 与输出流 | `ExcelKit.write(out, T.class, rows)` 后 `ExcelKit.readAll` 读回 | 行数与逐字段值相等（读写闭环） | `ExcelKitTest` |
| GWT-13 | P0-03 | `rows` 为 `null` 或空列表 | `ExcelKit.write` | 不抛异常；产出仅含表头的文件 | `ExcelKitTest` / `ExcelWriteTest` |
| GWT-14 | P0-04 | 行模型含无注解字段 / `@ExcelColumn(value="订单号")` / `@ExcelColumn(index=0)` / `@ExcelIgnore`，配对应样本 | 读入全部行 | 逐字段按「`index>=0` 优先 → `value` 或字段名严格相等 → `@ExcelIgnore` 排除」取值；被排除字段恒为默认值；不做大小写折叠与驼峰 / 下划线互转 | `AnnotationMappingTest` |
| GWT-15 | P0-04 | 两字段 `index` 相同；或表头出现同名两列 | 映射构建 / 解析该文件 | 抛 `ExcelException`，消息逐字 `excel: duplicated column index {i} on fields {f1} and {f2}` / `excel: duplicated header "{h}" at column {c1} and {c2}` | `AnnotationMappingTest` + 门禁⑬ |
| GWT-16 | P0-05 | 字段覆盖 `String`、八种基本类型及包装、`BigDecimal` / `BigInteger`、`java.util.Date`、`LocalDate` / `LocalDateTime` / `LocalTime`、`char` | 写出后读回 | 逐字段值往返一致 | `AnnotationMappingTest` |
| GWT-17 | P0-05 | 字段类型为自定义 POJO 或枚举（内置清单之外） | 读该列 / 写出该行 | 读：抛 `ExcelException`，消息逐字 `excel: convert failed at row {r}, column {c}, field {f}, type {t}, cause: {m}`；写：抛 `ExcelException`，消息逐字 `excel: unsupported field type {t} on field {f}` | `AnnotationMappingTest` + 门禁⑬ |
| GWT-18 | P0-06 | 关闭状态可观测的 `InputStream` / `OutputStream` 包装（`close()` 置标记） | 完成一次读；完成 `write` + `finish()` | 两个包装的关闭标记均为 false（未关闭调用方流） | `PublicApiContractTest` / `ExcelReadTest` / `ExcelWriteTest` |
| GWT-19 | P0-07 | 入参为 null；流抛 `IOException`；字符串填入 `int` 字段 | 触发三条路径 | 三类均抛 `ExcelException`：null 参数无 cause；IO 与转换错误 `getCause()!=null`；消息逐字对齐 `design.md` §7.5 对应行 | `ExcelExceptionTest` + 门禁⑬ |
| GWT-20 | P0-07 | 运行期无法加载 `com.alibaba.excel.EasyExcel`（以隔离加载模拟依赖缺失，手法见 `docs/testing.md`） | 首次调用任一读写 API | 抛 `ExcelException`，消息逐字 `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies`；异常类型不是 `NoClassDefFoundError` | `ExcelExceptionTest` 场景 12 + 门禁⑩ |
| GWT-21 | P0-07 | 5 个公共类型的源码 | 检索方法声明 | 公共方法全部无 `throws` 子句（`ExcelException` 为 `RuntimeException`） | `PublicApiContractTest` / 源码断言 |
| GWT-22 | P0-08 | 模块源码 | 枚举根包直接子 `.java`；检索三方与框架字面量 | 文件名集合精确等于 5 个定档类型；5 个公共类型零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` | 门禁⑤⑥ |
| GWT-23 | P0-08 | `target/classes` 与 `pom.xml` | `javap -verbose` 抽查 `Excel` / `ExcelKit` / `BatchReadListener`；执行 `dependency:tree` | 全部 class major = 52；依赖树仅 `aifei-all`（`provided`）+ `easyexcel`（`optional`）及其传递项 + `junit`（`test`），无日志绑定、无 JDBC / 连接池、无 Spring | `javap` + `dependency:tree` |
| GWT-24 | P0-08 | 模块根目录 | `mvn clean verify` | `Tests run: 61, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`；其中 `ArchitectureBoundaryTest` 14 例全绿 | 构建日志 |
| GWT-25 | P0-08 | 根包注入 `import com.alibaba.excel.EasyExcel`（变异探针） | 执行门禁 | 断言① 失败并输出违规文件名（证明门禁非空转） | 变异探针实测（`docs/testing.md` AC-11） |
| GWT-26 | P0-09 | `aifei-excel-demo` 启动于 18150 | GET `/excel/demo/page`；POST `/parse`（上传 xlsx）；GET `/export-once`、`/export-stream` | 均 HTTP 200；`/parse` 返回真实累计 `rows` / `batches`（实测记录 `code=0 rows=12`）；导出体以 `PK` 字节头起始（真实 xlsx），页面资源零外网请求 | demo 实测（`docs/testing.md` AC-12） |
| GWT-27 | P0-09 | 模块根与仓库根 | 检查文件存在与内容 | `README.md` / `docs/design.md` / `docs/testing.md` / `AGENTS.md` 齐备；`README.md` 含「本期不做」与 optional 依赖警告；根 `README.md` 模块总览含 `aifei-excel` 条目 | 文件检查 + 内容检查 |

## 七、非功能需求 / 硬约束

- **Java 8 双约束**：`source` / `target` = `1.8`；主 JAR 全部 class major = 52；禁 `var` / `record` / `switch` 表达式 / text block / `sealed` / `instanceof` 模式匹配；禁 `List.of` / `Map.of` / `Set.of` 等 Java 9+ 集合工厂。
- **零 DB**：全模块禁 `import java.sql.`，不声明 JDBC 驱动 / 连接池坐标。
- **零 Web 面**：库模块本体禁 `import io.undertow.`；真实端点只在 demo。
- **零框架引用**：全模块零 `import cn.aifei.`（含日志门面），不记录日志。
- **零日志绑定**：禁 `slf4j-simple` / `logback` / `log4j`；EasyExcel 传递的 `slf4j-api` 仅 API，消费方自行选择绑定。
- **可选依赖语义**：不引 easyexcel 时读写**完全不可用**，首次调用抛 `ExcelException`（消息含坐标与版本），禁止裸 `NoClassDefFoundError`；这是「能力按需引入」而非「功能降级」。
- **架构门禁 `ArchitectureBoundaryTest`**：源码文本扫描，须在模块根目录执行，不得为兼容错误用法放宽或绕过；新增例外须先改 `design.md` §3 再改断言。
- **构建**：模块目录内 `mvn clean verify` 必须 **0 failure / 0 error**。
- **文档四件套**：`README.md`（用法与可选依赖警告）、`docs/design.md`（契约事实来源）、`docs/testing.md`（测试策略）、`AGENTS.md`（开发约束）；公共行为变更须同步。
- **注释**：简体中文；5 个公共类型的每个公共方法写全 `@param` / `@return` / `@throws ExcelException`；只在代码无法表达「为什么」时写注释。

## 八、必须交付的固定配套

| 类别 | 交付物 |
| --- | --- |
| 构建 | `pom.xml`（Java 8、三项依赖封顶、无日志绑定） |
| 公共面 | 根包精确 5 类型 |
| 内部 | `internal.easyexcel`：依赖探测、错误消息、行映射、读 / 写适配、批回调、字段元数据 |
| 门禁 | `ArchitectureBoundaryTest`（14 例源码文本扫描） |
| 测试 | 门禁 + 契约测试 + 读写功能测试；全部离线，样本现场生成、不提交二进制 |
| 文档 | `docs/design.md`、`docs/testing.md`、`README.md`、`AGENTS.md` |
| demo | `aifei-excel-demo`（端口 18150，离线可跑，不发布） |
| 导航 | 根 `README.md` 模块总览补条目 |

## 九、交付结果（回溯）

| 项 | 结果 |
| --- | --- |
| 版本 | 1.0.0（2026-11-18） |
| 公共面 | 根包 5 类型，与 §四-3 完全一致 |
| 门禁 | `ArchitectureBoundaryTest` 14 例全绿 |
| 测试 | 61 例（门禁 14 + 功能 47） |
| 依赖 | `dependency:tree` 仅 `aifei-all`（provided）+ `easyexcel`（optional）+ `junit`（test） |
| class major | 52 |
| 文档 | 四件套齐备 + demo `README.md` |
| demo | `aifei-excel-demo`，HTTP 18150，零外网 |

## 十、边界（本期不做）

CSV、模板导出、公式 / 图片 / 富文本 / 批注 / 合并单元格 / 超链接、自定义转换器 SPI、JSR-303 校验、provider 与多后端切换、加密文档、多 Sheet 高级编排、流式读回退。清单以 `aifei-excel/docs/design.md` §1.3 为准，实现时不得自行扩张；分级归属见 5.3 / 5.4。

## 十一、交付核验记录（与第六节 GWT 并存）

以下为交付关的自检清单（原始记录，逐条保留）。可测判定条件见第六节 GWT；本节记录「当时核验通过」的事实。

- [x] `aifei-excel` 目录内 `mvn clean verify` 通过（0 failure / 0 error）。
- [x] `ArchitectureBoundaryTest` 14 条断言全部通过。
- [x] 根包公共类型集合精确等于 5 个定档类型。
- [x] 一次性读 → 写 → 读回闭环；流式分批回调批大小与末批兜底正确。
- [x] 不关闭调用方流；`finish()` / `close()` 幂等；已 `finish` 后再 `write` 抛 `ExcelException`。
- [x] 未引入 easyexcel 时首次调用抛可读 `ExcelException`，非裸 `NoClassDefFoundError`。
- [x] 主 JAR 全部 class major = 52；`dependency:tree` 仅三项。
- [x] 文档四件套齐备，根 `README.md` 模块总览有条目。

## 十二、假设与待确认问题

### 12.1 假设（回溯）

| # | 假设 | 说明 |
| --- | --- | --- |
| A1 | 文档性质 | 原始任务输入未单独落盘：本文件由交付事实（`design.md` / `AGENTS.md` / `README.md` / `docs/testing.md` / 规划文档）反向补录；原始诉求措辞、提出人、评审过程无证据，故不记载、不虚构 |
| A2 | 成功标准来源 | 2.2 的口径（5 类型、61 例 0/0、依赖三项、class 52、demo 真实可跑）取自交付实测记录与规划文档 §3.1，非原始需求中明示的验收承诺 |
| A3 | 角色画像 | 用户故事角色（业务开发者 / 应用维护者）由 `README.md` 的消费方定位与「消费方必须自带 easyexcel」语义回溯推定；原始需求未记载角色 |
| A4 | P1 / P2 划分规则 | P1 = `design.md` 有显式「1.1 演进」或原文标注 P1 的项；P2 = §1.3 其余不做项。这是文档口径归类，不是业务优先级排序 |
| A5 | P0 编号映射 | 本文件 P0-01…P0-09 与 `design.md` §14 尾注的 P0 ①…⑨ 为多对一映射，按 §14 AC 行逐条对齐推定 |
| A6 | GWT 数值口径 | GWT 中的样本规模（2500 行 → `[1000,1000,500]`、演示 12 行）取自 `docs/testing.md` 记录与 demo 实测，是判定示例而非需求原文约定；判定结构不变，数值可替换 |
| A7 | P1-02 的归类 | 父类字段映射不在 §1.3 表内，仅 §6.5 与 §13 事项 7 有边界与「1.1 演进」表述；归入 P1 属回溯归类，2026-11-18 已裁定保留（见 Q3） |

### 12.2 待确认问题（口径缺口与文档不一致）

> Q3 / Q4 / Q5 / Q7 已于 2026-11-18 由架构定档，并已落地到 `aifei-excel/docs/design.md`；本节对这四项只记录结论与出处，不再提请确认。Q1 / Q2 仍为未闭环项；Q6 属实证环境记录、非契约条款，无文档处置动作，保持原状。

| # | 问题 | 现状 / 提请确认 |
| --- | --- | --- |
| Q1 | 原始需求无原文 | 本文件不能作为需求变更依据；若需「当时如何提需求」的原始记录，须另寻上游材料 |
| Q2 | P1 / P2 非业务优先级 | 排序依据是 `design.md` §1.3「不做清单」与少量「1.1 演进」表述；真实业务优先级须由主理人重排 |
| Q3 | P1-02 是否应列入需求池 | **已裁定：保留在 P1**。§1.3 是能力边界红线，**不是需求池的完备来源**；凡 §13 标注「1.1 演进」的条目即需求池演进候选（P1），与是否在 §1.3 列举无关；父类字段映射见 `design.md` §6.5 与 §13 事项 7。裁决出处：`design.md` §1.3 表后「归类口径」 |
| Q4 | `write` 传 `null` / 空 `rows` 的措辞不一致 | **已定档，措辞冲突已消除**。实际行为：`write(rows)` 先写表头（幂等）再追加数据行，`null` / 空列表时只保证表头、不写数据行——首次 `write(null)` 或 `write(空列表)` 写一次表头、不抛异常，表头已写则本次调用无实际写入；已 `finish()` 后再 `write` 仍抛 `ExcelException`（会话已关闭检查在前）。原按「含空列表写一次表头」记录，与此一致，GWT-13 无需改动。裁决出处：`design.md` §5.1 `write(rows)` 行 |
| Q5 | 空文件（0 数据行）的回调次数 | **已定档**：`BatchReadListener.doAfterAllAnalysed` 仅在「表头已解析且当前批非空」时 `deliver()`，故 0 数据行（仅表头 / 空 Sheet）**不回调空批**，消费方无需判空。裁决出处：`design.md` §7.3（§5.1 read 行补注、`AGENTS.md`「流式读」同步） |
| Q6 | `design.md` §2.2 记录的仓库根路径 | 实证记录处写 `c:/Workspace/github/aifei-eco-modules`，与实际工作区路径不一致（仅实证环境记录，非契约条款）；本文件未据此改写任何事实 |
| Q7 | `design.md` §12.1 测试策略表未列 `PublicApiContractTest`（9 例） | **已修复**：§11.1 文件清单与 §12.1 测试策略表均已补 `PublicApiContractTest`（9 例：公共面精确 5 / 公共签名零第三方 / 注解形状 / 门面形态 / 流所有权契约），47 例功能测试的构成（12+6+6+7+7+9）成立。裁决出处：`design.md` §11.1、§12.1 |

## 十三、执行方式

- 本文件为**任务输入**，第四节已定档决策不再重复询问；契约细节以 `aifei-excel/docs/design.md` 为准（其 §5 公共类型逐字签名是编码角色的唯一依据）。
- 需求与设计冲突时，**先改设计决策再改代码**。
- 验证命令一律在 `aifei-excel/` 目录内执行（门禁依赖相对路径 `src/main/java`）；立项时仓库根无聚合 pom，现行仓库根 pom 兼作聚合器与 BOM。
- 本文件为只读归档：后续增量以新任务输入承载，不在此文件上继续演进。

---

# 增量 PRD：模板导出 API 与不再支持 .xls（2026-12-15）

> **增量说明**：本文件前十三节为 `aifei-excel:1.0.0` 的历史归档（只读，不改写）；本节为 2026-12-15 增量任务输入。用户对已有 SDK 的增量诉求原文：「增加模板导出 API，硬需求：不再支持 .xls」。前序沟通确认：现状仅支持无模板写入（`ExcelKit.write` / `Excel.writer`），模板导出被列在能力边界之外；唯一内核为 EasyExcel 3.3.2（`optional`），具备 `withTemplate` 模板填充能力；现行 `README.md` / `docs/design.md` 写有支持 xls/xlsx（按签名自动识别）。
>
> **口径优先级**：本节与旧文冲突处以本节为准；契约最终落点仍为更新后的 `docs/design.md`（经架构设计决策后生效）。本 PRD 只约束「做什么 / 验收什么」，**不预设**公共类型名、方法签名与消息逐字措辞（由架构师在 `docs/design.md` §5 / §7.5 定档）。
>
> **变更性质**：破坏性变更（**BREAKING CHANGE**）——`.xls` 从「支持」改为「全模块所有入口一律拒绝」；同时新增模板导出能力。

## 14. 产品目标与成功标准

### 14.1 产品目标

为 aifei 应用补齐**基于 `.xlsx` 模板的数据填充导出能力**（使用方提供带 EasyExcel 3.3.2 占位符的 `.xlsx` 模板与行模型列表，一次或分批填充后导出 `.xlsx`），并把模块的格式契约收紧为**仅 `.xlsx`**：全部公共读写入口与模板导出入口对 `.xls` 输入/模板都必须以可读 `ExcelException` 清晰失败、成功产出恒为 `.xlsx`，不再承诺 `.xls` 兼容。使用者仍是**做导入导出的业务开发者**与**管理依赖口径的应用维护者**；成功标准是「拿一份 `.xlsx` 模板 + 行模型列表即可分批填充导出」「`.xls` 在任何入口都以同一种可读异常失败而非静默兼容或吐出半截结果」「模板导出的映射、异常、流所有权、可选依赖语义与现有读写一致」，且每条都可由单测、架构门禁、`dependency:tree` 或 `javap` 机械判定（见 14.2）。

### 14.2 成功标准（可机械判定）

| # | 成功标准 | 机械判定 |
| --- | --- | --- |
| TS1 | 模板列表填充闭环 | 新增模板导出测试：`.xlsx` 模板 + 列表 → 填充 → `finish` → 读回行数/顺序/字段值一致（GWT-T01…T04） |
| TS2 | 多批追加、空列表、null 参数语义明确 | 同会话两批追加按序合并；空列表 0 数据行不抛异常；null 必填入参/元素抛 `ExcelException`（GWT-T02…T04） |
| TS3 | `.xls` 全模块清晰失败 | 读（两参/四参/`readAll`）、模板导出对真实 `.xls` 字节均抛 `ExcelException`，读 0 回调、模板拒绝时 `out.size()==0`（GWT-T07、T16、T17） |
| TS4 | 输出恒为 `.xlsx` | 成功导出/写出字节以 `PK`（ZIP 本地文件头）起始、可被读回；公共 API 无 xls/格式选择参数（GWT-T09、T18） |
| TS5 | 流所有权 / 会话生命周期与现有写一致 | 不关闭模板 `InputStream` 与输出 `OutputStream`；`finish`/`close` 幂等；结束后填充抛 `ExcelException`（GWT-T10、T11） |
| TS6 | 依赖缺失、错误与映射口径统一 | 缺 EasyExcel 抛既有逐字消息；全部失败 `ExcelException`（无 checked）、保留 cause；映射复用现有规则（GWT-T05、T06、T12、T13） |
| TS7 | 公共面/依赖/字节码不失控 | 公共签名零第三方/零框架类型；依赖树不新增条目；全部 class major = 52（GWT-T14、T15） |
| TS8 | 文档与变更记录同步、全量回归 | README / design / testing / AGENTS / CHANGELOG 当前 `1.0.0` 条目同步；`mvn clean verify` 0 failure / 0 error，旧用例除 xls 断言替换外全绿（GWT-T18…T20） |

## 15. 用户故事

角色同旧文：**业务开发者**与**应用维护者**。

| # | 角色 | 故事 | 对应需求 |
| --- | --- | --- | --- |
| US-T01 | 业务开发者 | 作为业务开发者，我希望把带占位符的 `.xlsx` 模板和行模型列表交给 SDK 就能导出带固定版式的 Excel，以便不再手工拼表头样式 | R-01 / R-03 |
| US-T02 | 业务开发者 | 作为业务开发者，我希望在同一个模板会话里分批填充多批数据，以便边查库边写、不必先在内存拼全量列表 | R-01 |
| US-T03 | 业务开发者 | 作为业务开发者，我希望空列表不报错、null 参数报可定位的错误，以便批任务在无数据日也能稳定产出 | R-01 / R-08 |
| US-T04 | 业务开发者 | 作为业务开发者，我希望模型注解规则（忽略字段、内置类型、冲突报错）在模板填充里与普通写完全一致，以便一套行模型两处复用 | R-07 |
| US-T05 | 业务开发者 | 作为业务开发者，我希望传入 `.xls` 模板或 `.xls` 数据文件时立刻得到「只支持 `.xlsx`」的明确异常，而不是兼容一半或静默导出坏文件 | R-02 / R-10 |
| US-T06 | 业务开发者 | 作为业务开发者，我希望模板导出不关闭我传入的模板流和输出流，并支持幂等 `finish()` / `close()`，以便统一由我管理流与资源 | R-04 / R-05 |
| US-T07 | 应用维护者 | 作为应用维护者，我希望模板导出沿用 optional 内核与可读缺失异常、不引入新依赖和第三方公共类型，以便升级与依赖审计口径不变 | R-06 / R-09 |
| US-T08 | 应用维护者 | 作为应用维护者，我希望「不再支持 `.xls`」作为破坏性变更写进 README、设计、测试与 CHANGELOG，以便存量调用方按迁移指引改为 `.xlsx` | R-11 |

## 16. 需求池与分级

### 16.1 分级口径

| 级别 | 含义（本增量口径） |
| --- | --- |
| **P0** | 本次必须交付并验收的能力（模板导出 + `.xls` 全模块退出 + 文档同步） |
| **P1** | 应做但不阻塞本次交付、可由设计/排期决定是否纳入的项 |
| **P2 / 本期不做** | 明确不承诺、不得自行扩张的边界 |

### 16.2 P0 需求

| 编号 | 需求 | 要求 | 验收 |
| --- | --- | --- | --- |
| R-01 | 模板数据填充 | 新增模板导出能力：入参为 `.xlsx` 模板输入流、输出流、行模型 `Class` 与行对象列表（可选 Sheet 名等由设计定）；按 EasyExcel 3.3.2 模板填充语义对模板列表占位符（`{.字段名}`）逐元素重复填充，行顺序与列表一致；同一会话可多次填充追加，后一批接在前一批之后，不重写模板静态区、不重复表头；空列表不抛异常、不新增数据行；必填入参为 null、列表含 null 元素抛 `ExcelException`。 | GWT-T01…T04 |
| R-02 | 模板格式校验与 `.xls` 拒绝 | 模板必须是有效 `.xlsx`；内容为 `.xls`（OLE2/BIFF 复合文档）的模板一律抛 `ExcelException`，消息明确表达「仅支持 `.xlsx` / 不再支持 `.xls`」；非 Excel 内容、损坏或截断模板同样抛 `ExcelException` 并保留可读定位/cause；判定基于内容而非文件名（流 API 无文件名入参）；**校验必须在向输出流写出任何字节之前失败**，`out` 不产生半截文件。 | GWT-T07、T08 |
| R-03 | 输出恒为 `.xlsx` | 模板导出成功产出恒为 `.xlsx`（ZIP 签名），可被现有读 API / Excel 重新打开；模块不提供 `.xls` 输出或输出格式选择入口；不生成 `.xls`。 | GWT-T09 |
| R-04 | 流所有权 | 模板导出与现有读写同一口径：**一律不关闭调用方传入的流**——不关闭模板 `InputStream`、不关闭输出 `OutputStream`；`finish()` / `close()` 只 flush 并关闭内核 writer；成功与失败路径（含模板校验失败、IO 失败）均不关闭。 | GWT-T10 |
| R-05 | 模板会话生命周期 | 模板导出提供会话形态：创建会话本身不向 `out` 写出字节；`finish()` / `close()` 等价且幂等（重复调用不抛、不追加字节）；会话结束（已 `finish`）后再填充抛 `ExcelException`（消息表明会话已结束）；会话非线程安全（与现有 writer 一致，javadoc 声明）；不同会话互不共享可变状态。 | GWT-T11 |
| R-06 | EasyExcel 缺失可读异常 | 未引入 `com.alibaba:easyexcel:3.3.2` 时，首次调用模板导出任一公共入口抛可读 `ExcelException`，消息沿用既有逐字 `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies`；禁止裸 `NoClassDefFoundError`；复用既有依赖探测唯一定义点，不新增探测点；失败前不向 `out` 写字节。 | GWT-T12 |
| R-07 | 注解映射 / 字段规则与现有模型一致 | 模板填充复用现有行模型规则，不新设第二套映射：只扫当前类声明字段（不含父类），跳过 `static` / `transient`，`@ExcelIgnore` 排除（优先于 `@ExcelColumn`）；内置支持类型清单与普通读写一致，清单外类型按现有写侧消息抛 `ExcelException`；模型存在既有非法映射（如重复 `@ExcelColumn.index`）时与常规写一致抛 `ExcelException`；占位符名按字段名原样严格相等匹配（不折叠大小写、不做驼峰/下划线互转、不做嵌套路径），`@ExcelColumn.value` / `index` 不改变模板占位符名与定位（**假设 A-T2，待确认 Q-T1**）；字段值为 `null` 时按 EasyExcel 3.3.2 填充语义留空、不因此抛异常。 | GWT-T05、T06 |
| R-08 | 错误统一 ExcelException | 模板导出全部失败路径（参数 / 模板格式 / 会话状态 / IO / 解析转换 / 依赖缺失）统一收敛为 `ExcelException`（`extends RuntimeException`，公共方法不声明 checked `throws`）；IO 与解析转换类保留底层 `cause`；消息带定位信息，措辞由 `design.md` §7.5 定稿并由 `ExcelErrors` 唯一构造；不静默降级（不把失败当成功返回空文件、不静默跳过错误行/空元素）。 | GWT-T04、T06、T07、T08、T11、T12、T13 |
| R-09 | 公共 API 与依赖约束 | 模板导出公共 API 只出现 JDK 类型 + 本模块类型，零 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`；根包公共类型集合的新增/命名/数量由架构师在 `design.md` §5 定档并同步门禁⑤⑥（不得暴露 `internal.easyexcel` 类型；既有门禁①–⑭不得放宽）；pom 依赖仍仅 `easyexcel:3.3.2`（optional）+ `junit:4.13.2`（test），不新增依赖/日志绑定；Java 8（class major 52）；零 DB / 零 Web 面 / 零框架引用 / 无 SPI/provider。 | GWT-T14、T15 |
| R-10 | 全模块 `.xls` 退出（破坏性） | **全部公共入口只支持 `.xlsx`**：`Excel.read`（两参/四参）、`ExcelKit.readAll` 读到 `.xls` 内容（含把 `.xls` 字节按任意方式传入）抛 `ExcelException`，消息明确「仅支持 `.xlsx` / 不再支持 `.xls`」，回调 0 次、不返回数据；`Excel.writer` / `ExcelKit.write` 与模板导出成功产出恒为 `.xlsx`；不提供 xls 读取/写入/模板兼容开关或回退路径；xls 不再属于支持格式。 | GWT-T09、T16、T17、T18 |
| R-11 | 交付配套与文档同步 | 公共行为变更同步 `README.md`、`docs/design.md`、`docs/testing.md`、`AGENTS.md` 与 `CHANGELOG.md` 当前条目（详见 §20）；新增/调整测试覆盖 §17 全部 GWT-T，`mvn clean verify` 0 failure / 0 error；既有 `.xlsx` 行为回归全绿。 | GWT-T19、T20 |

### 16.3 P1（应做、不阻塞本次）

| 编号 | 项 | 说明 |
| --- | --- | --- |
| P1-T01 | 单值变量占位符 `{字段名}` 填充 | EasyExcel 支持的单个对象/Map 变量填充；本次 P0 仅承诺列表填充，是否随本期实现由设计决定 |
| P1-T02 | 一次性模板导出便捷入口 | 等价于「会话 + 单批填充 + `finish`」的语法糖（对齐 `ExcelKit` 定位）；是否提供由设计决定 |
| P1-T03 | 模板导出示例 | `aifei-excel-demo` 增加模板下载/上传模板导出演示；demo 现有 xls 相关文案/接受类型须随 R-10 收紧（该收紧属 R-11 配套） |
| P1-T04 | 保留模板列表下方固定区域 | 如通过 EasyExcel `forceNewRow` 保留表尾/合计行；未定稿前不承诺（见 Q-T2） |
| P1-T05 | 多列表区域 / 嵌套属性占位符 | 复杂模板填充；超出本期简单列表范围 |

### 16.4 P2 / 本期不做（明确不承诺）

| 项 | 边界 |
| --- | --- |
| **任何形式的 `.xls` 支持** | 读、写、模板导出全部拒绝 `.xls`；不提供兼容模式、不自动转换、不做「尽力而为」 |
| **公式 / 图片 / 图表 / 批注 / 超链接 / 条件格式 / 数据验证 / 合并单元格保留或扩展** | 不解析、不生成、不保证填充后保留；模板内此类元素不在承诺范围 |
| **多 Sheet 高级编排 / 跨 Sheet 联动** | 模板填充只面向单个目标 Sheet；不做多 Sheet 编排、公式跨表重算 |
| **加密 / 密码保护 / 数字签名 / 宏（xlsm）模板** | 不处理受保护或宏工作簿 |
| **CSV 读写** | 不支持（既有边界保持） |
| **模板表达式 / 自定义占位符语法 / 循环嵌套 / 排版引擎** | 占位符语义以 EasyExcel 3.3.2 原生能力为上限，不扩展语法、不做自动列宽/样式计算引擎 |
| **低内存流式模板导出** | EasyExcel 模板填充基于对象模型，内存与模板/产出规模相关；不承诺 `O(batchSize)` 内存边界（大文件无模板导出仍走 `Excel.writer`） |
| **自定义转换器 SPI / JSR-303 / provider / SPI / 多后端 / 配置键 / Plugin / 命名实例** | 既有边界保持，不因模板导出放宽 |
| **流式读随机访问 / 回退** | 既有边界保持 |

## 17. P0 逐条验收标准（Given / When / Then）

> 说明：入口与类型的最终命名/签名以设计定稿后的 `docs/design.md` §5 为准；异常消息逐字以更新后的 §7.5 为准。下表中「模板导出入口」指设计为模板导出提供的公共 API（会话 / 填充 / 收尾）。所有样本均在 `target/` 现场生成，不提交二进制。

| GWT | 对应 | Given（前置） | When（动作） | Then（可机械判定） | 验证通道 |
| --- | --- | --- | --- | --- | --- |
| GWT-T01 | R-01 | 现场生成的 `.xlsx` 模板：首行静态表头 `orderNo` / `amount` + 一行列表占位符 `{.orderNo}` / `{.amount}`；3 条 `OrderRow` | 模板导出入口创建会话 → 填充该列表 → `finish()` | 输出以 `PK` 开头；用读 API 读回 3 行，字段值与顺序与列表一致；静态表头文本存在 | 模板导出集成测试 |
| GWT-T02 | R-01 | 同一模板、同一会话 | 依次填充 `batch1`（2 条）→ `batch2`（3 条）→ `finish()` | 读回 5 行，顺序为 `batch1` 全部后接 `batch2` 全部；表头/模板静态区不重复、不被重写 | 模板导出集成测试 |
| GWT-T03 | R-01 | 同一模板 | 填充空列表 → `finish()` | 不抛异常；输出为合法 `.xlsx`；读回 0 数据行，模板静态内容仍在 | 模板导出集成测试 |
| GWT-T04 | R-01 / R-08 | 模板流、输出流、行模型 `Class`、数据列表分别置 `null`（逐项）；以及列表 `[row, null, row]` | 调用模板导出对应入口 / 填充该列表 | 均抛 `ExcelException`（参数错误消息按 `design.md` §7.5 定稿逐字断言），非 NPE / 非其它异常；非 null 的 `out` 无字节写出；列表中的 `null` 元素不被静默跳过 | 模板导出异常测试 + 门禁⑬ |
| GWT-T05 | R-07 | 行模型含：普通字段 `orderNo`、`amount`；注解 `@ExcelColumn(value = "客户名", index = 0) private String customerName`；`@ExcelIgnore` 字段、`static` 字段、`transient` 字段（后三类带哨兵值）；模板首行表头 `客户名` / `orderNo` / `amount`，下一行占位符 `{.customerName}` / `{.orderNo}` / `{.amount}`；列表 2 条，其中第一条 `amount` 有值、第二条 `amount` 为 `null` | 填充 2 条该模型 → `finish()` → 读回并扫描输出全部单元格文本 | 不抛异常；两条记录的两个字段值正确写入（验证占位符按字段名原样匹配，`value` / `index` 不改变占位符名——假设 A-T2）；第一条 `amount` 值正确、第二条留空不报错；三个排除字段的哨兵值不出现在输出任何单元格 | 模板导出集成测试 |
| GWT-T06 | R-07 / R-08 | 模型字段为内置清单外类型（如自定义 POJO）；另一模型两字段 `@ExcelColumn(index = 0)` 冲突 | 分别调用模板导出 | 均抛 `ExcelException`，消息逐字沿用 `design.md` §7.5 既有写侧不支持类型 / 重复 index 措辞（不新造模板专用消息） | 模板导出异常测试 + 门禁⑬ |
| GWT-T07 | R-02 / R-10 | 现场写出的真实 `.xls` 字节（EasyExcel 以 XLS 类型写出，OLE2 头 `D0 CF 11 E0`）作为模板流；新空 `out` | 调用模板导出入口 | 抛 `ExcelException`，消息明确表达仅支持 `.xlsx` / 不再支持 `.xls`（逐字对齐 `design.md` §7.5）；`out.size()==0`（失败前未写出任何字节） | 模板导出异常测试 + 模板格式用例 |
| GWT-T08 | R-02 / R-08 | 非 Excel 字节（如 `not an excel`）与截断的 xlsx 字节 | 调用模板导出入口 | 均抛 `ExcelException`（可读消息；解析/IO 类保留 cause）；`out.size()==0`；不是裸 `IllegalArgumentException` / POI 异常 | 模板导出异常测试 |
| GWT-T09 | R-03 / R-10 | 合法 `.xlsx` 模板 + 列表 | 成功导出一次 | 输出前 4 字节为 `50 4B 03 04`（`PK`），不是 `D0 CF 11 E0`；可被 `ExcelKit.readAll` 读回；检索全部公共入口源码，无 `.xls` 输出或格式选择参数可用 | 模板导出集成测试 + 源码/契约测试 |
| GWT-T10 | R-04 | 可观测 `close()` 的 `InputStream` 包装（模板）与 `OutputStream` 包装（输出） | 成功导出一次；另起一次在模板校验失败 / IO 失败路径后 | 成功与失败路径下两个包装的关闭标记均为 `false`（未关闭调用方流） | 契约测试 / 模板导出测试 |
| GWT-T11 | R-05 / R-08 | 合法 `.xlsx` 模板 + 空 `out` | 创建会话后立即查 `out.size()`；填充 1 批 → `finish()` → `finish()` → `close()` → 再填充 1 批 | 创建后 `out.size()==0`；第二次 `finish()` / `close()` 不抛异常、不追加字节（幂等）；结束后填充抛 `ExcelException`（消息表明会话已结束，逐字对齐 §7.5） | 模板导出测试 + 契约测试 |
| GWT-T12 | R-06 | 隔离类加载模拟无法加载 `com.alibaba.excel.EasyExcel`（手法沿用 `docs/testing.md`）；新空 `out` | 首次调用模板导出任一公共入口 | 抛 `ExcelException`，消息逐字 `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies`；类型不是 `NoClassDefFoundError`；`out.size()==0` | 依赖缺失测试 + 门禁⑩ |
| GWT-T13 | R-08 | 输出流包装在写入/flush 时抛 `IOException`；或模板内值转为目标字段类型失败 | 调用模板导出填充 / `finish()` | 抛 `ExcelException`，`getCause()!=null`（为原异常），消息逐字对齐 `design.md` §7.5 IO / 转换行；不吞异常、不假装成功 | 模板导出异常测试 + 门禁⑬ |
| GWT-T14 | R-09 | 模块源码与 `target/classes`、`pom.xml` | 枚举根包公共类型；扫描签名字面量；`javap -verbose` 抽查新增与既有公共类；`dependency:tree` | 根包公共类型集合精确等于 `design.md` §5 定稿集合；公共签名零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.`，公共方法无 checked `throws`；全部 class major = 52；依赖仍仅 `easyexcel:3.3.2`（optional）+ `junit:4.13.2`（test），无新增条目/日志绑定 | 门禁⑤⑥⑧ + `PublicApiContractTest` + `javap` + `dependency:tree` |
| GWT-T15 | R-09 | 门禁与契约测试 | 执行 `ArchitectureBoundaryTest` 与 `PublicApiContractTest` | 既有断言不放宽（⑤集合按 §5 定档更新、新增模板公共面断言）；全部通过；根包公共面计数与 `design.md` §5 / §11.1 一致 | 架构门禁 + 契约测试 |
| GWT-T16 | R-10 | 真实 `.xls` 字节流 | `ExcelKit.readAll(in, OrderRow.class)` | 抛 `ExcelException`，消息明确仅支持 `.xlsx` / 不再支持 `.xls`（逐字对齐 §7.5）；不返回数据；输入流未关闭 | 读拒绝测试 |
| GWT-T17 | R-10 | 真实 `.xls` 字节流 | `Excel.read(in, OrderRow.class, consumer)` 与 `Excel.read(in, OrderRow.class, 1000, consumer)` | 两个重载均抛 `ExcelException`（同上消息口径）；`consumer` 被调用 0 次；输入流未关闭 | 读拒绝测试 |
| GWT-T18 | R-10 / R-11 | 合法 `.xlsx` 样本 | 回归现有全部读写入口（`Excel.read`、`ExcelKit.readAll`、`Excel.writer` + `write` + `finish`、`ExcelKit.write`） | 全部成功、逐字段读回一致；写出字节以 `PK` 开头；既有 P0 验收标准除「xls 与 xlsx 各一遍」的 xls 分支被本增量拒绝用例替换外，其余全部保持通过 | 既有读/写/便捷门面测试 |
| GWT-T19 | R-11 | 模块文档与 `CHANGELOG.md` | 检查 `README.md` / `docs/design.md` / `docs/testing.md` / `AGENTS.md` / `CHANGELOG.md` 内容 | README 与 design 不再出现「支持 xls」「xls/xlsx 自动识别」「模板导出 本期不做」等旧口径；README 含模板导出用法、仅 `.xlsx` 说明与破坏性变更/迁移提示；design 含模板契约、§5 签名、§7.5 新消息、§10 门禁更新；testing 含模板与 `.xls` 拒绝用例及更新后计数/AC 台账；AGENTS「本期不做」与唯一定义点同步；CHANGELOG 当前 `1.0.0` 条目含「新增模板导出」与「不再支持 `.xls`（破坏性变更）」及迁移动作 | 文件内容检查 |
| GWT-T20 | R-11 | 模块根目录 | `mvn clean verify`；核对测试报告计数 | `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；测试数更新为「旧用例（调整后）+ 新增模板/拒绝用例」且与 `docs/testing.md` 一致；每个 GWT-T 至少一条用例对应 | 构建日志 + 测试报告 |

## 18. 模板占位符语义与能力边界（基于 EasyExcel 3.3.2）

| 项 | 本期口径 |
| --- | --- |
| 模板格式 | 仅 `.xlsx`；模板由调用方提供 `InputStream`；`.xls` / 非 Excel / 损坏一律拒绝（R-02） |
| 变量占位符 `{字段名}` | EasyExcel 3.3.2 单值变量占位符；本期 P0 只承诺列表填充，单值填充为 P1 候选（Q-T3） |
| 列表占位符 `{.字段名}` | EasyExcel 3.3.2 列表填充语法：模板行内 `.` 前缀变量；列表逐元素向下展开、每元素一行；字段名严格相等、按行模型字段名原样匹配（A-T2）；不支持嵌套路径 / 表达式 / 大小写与下划线转换 |
| 多批追加 | 同一会话多次填充按调用顺序在已填数据之后追加；不重写模板静态区、不重复表头 |
| 空列表 / null | 空列表：不抛异常、不加数据行；必填入参 null 或列表含 null 元素：`ExcelException`；字段值为 null：按 EasyExcel 语义留空、不抛异常 |
| 模板静态内容 | 模板中的固定文本/表头由 EasyExcel 填充机制保留；列表区域下方固定内容（合计行/页脚）是否自动下推不列入 P0 承诺（Q-T2） |
| 明确不承诺 | 公式/图片/图表/批注/超链接/条件格式/数据验证/合并单元格的保留或扩展；多 Sheet 高级编排与跨表联动；加密/密码/宏；模板表达式与自定义语法；低内存流式模板导出（内存模型与模板/产出规模相关） |
| 内核上限 | 全部语义以 `com.alibaba:easyexcel:3.3.2` 模板填充实际能力为上限；不在本模块内补齐 EasyExcel 不支持的能力 |

## 19. 兼容性影响（破坏性变更）

### 19.1 变更定性

- **BREAKING CHANGE**：`.xls` 从「支持（xls/xlsx 按签名自动识别）」改为「全模块一律拒绝」；依赖 `.xls` 读写的存量调用方行为从成功变为抛 `ExcelException`，无兼容开关、无回退、不自动转换。调用方迁移动作：调用本模块前把 `.xls` 转为 `.xlsx`（如用办公软件重存），模板另存为 `.xlsx` 后重试。
- 新增模板导出为向后兼容的公共 API 扩展；但其类型/方法若新增根包公共类型，须先经架构设计决策并更新 `design.md` §5 与门禁⑤⑥。
- 唯一第三方依赖不变（`easyexcel:3.3.2` optional），不新增依赖、不改变可选依赖缺失语义。

### 19.2 对旧 PRD 条目 / 验收标准的影响

| 旧条目 | 旧口径 | 增量后 |
| --- | --- | --- |
| 旧 §四-3、§五 P0-08（公共面精确 5 类型、不得增删改名） | 根包精确 5 类型 | **由本增量覆盖**：模板导出所需公共面以架构定档后的 `design.md` §5 为准；未完成设计决策前不得扩大公共 API；门禁⑤⑥同步定档集合，其余门禁不放宽 |
| 旧 §五 P2-02（模板导出「不做」） | 不做 `withTemplate` 填充 | **移出不做清单**，升级为本期 P0（R-01…R-05 模板导出）；`docs/design.md` §1.3 须删除该条 |
| 旧 §五 P2-01 及 README/design 中「支持 xls / xlsx、按签名自动识别」 | 支持 xls 与 xlsx | **失效/改为仅 `.xlsx`**；`.xls` 输入/模板/输出全部拒绝（R-02/R-10）；P2-01 改为「只支持 `.xlsx`，不支持 CSV / `.xls`」 |
| 旧 §五 P0-01 / P0-03 / P0-06 等既有读写验收（`docs/testing.md` 中「xls 与 xlsx 各一遍」） | 读/写各测 xls 与 xlsx | xls 成功用例**删除**并替换为「`.xls` 拒绝」用例（GWT-T16/T17）；xlsx 分支与其余断言保持不变（GWT-T18 回归） |
| 旧 §十二假设与待确认 | 历史归档口径 | 保持只读；本增量假设见 §21 |

### 19.3 版本与变更记录

- 按仓库「SNAPSHOT 不升位」纪律，模块保持 `1.0.0-SNAPSHOT`，不新建更高版本条目；破坏性变更写入 `CHANGELOG.md` 当前 `[1.0.0]` 条目的「兼容性（破坏性变更）」小节（含迁移动作）。
- 若发布流程中 `1.0.0` 已定版为正式版，则破坏性变更须按语义化版本升级主版本（由发布流程决定），本 PRD 不擅自升位（见 A-T5）。

## 20. 文档同步要求（R-11）

| 文件 | 必须同步的内容 |
| --- | --- |
| `docs/design.md`（契约事实来源） | §1.3 移除「模板导出 不做」、把「只支持 xls/xlsx」改为「仅 `.xlsx`，`.xls` 拒绝」；§5 定档模板导出公共签名（架构师）；§6 补充模板占位符与字段映射（与现有映射同源）；§7 增加模板会话/填充/校验/流所有权/生命周期契约；§7.5 增补模板与 `.xls` 拒绝的新消息行（逐字唯一定义点仍在 `ExcelErrors`）；§9 门禁与 §10 依赖口径（依赖不变）；§11/§12 文件清单与测试策略；§14 AC |
| `README.md` | 定位/能力清单加入「模板导出（`.xlsx`）」，删除能力边界中的「模板导出」、其余边界保留；明确「仅支持 `.xlsx`，`.xls` 输入/模板一律抛 `ExcelException`」；模板导出用法（占位符 `{.字段名}`、多批追加、空列表/null、流所有权、生命周期、内存边界：模板填充非流式）；FAQ「支持 xls 还是 xlsx」改为「仅 xlsx」；保留 optional 依赖警告与 POI 说明；升级/迁移提示（xls → xlsx） |
| `docs/testing.md` | 更新用例总数与测试类表；新增模板导出与 `.xls` 拒绝用例清单；AC ↔ 用例 ↔ 结果台账补 GWT-T 对应关系；离线样本生成方式（模板/`.xls` 样本在 `target/` 现场生成，不提交二进制）；依赖缺失隔离加载用例覆盖模板入口；门禁计数同步 |
| `AGENTS.md` | 硬约束/公共面集合按定档更新；唯一定义点清单补模板适配点（校验、会话收尾、依赖探测复用）；行为契约要点补模板导出与仅 `.xlsx`；「本期不做」删模板导出、加 `.xls` 拒绝；验证与门禁例数同步 |
| `CHANGELOG.md` | 更新当前 `[1.0.0]` 条目：「新增」写模板导出与仅 `.xlsx`；「兼容性」标注 **破坏性变更：不再支持 `.xls`** 与迁移动作；删除首版「xls / xlsx 读写」表述；POI 4.1.2 已知问题保留 |
| 根 `README.md` / `aifei-excel-demo` | 根模块总览若含 xls 或「不支持模板」表述须同步；demo 页面/接口若接受或宣称 xls 须收紧为 `.xlsx`（模板导出演示为 P1-T03） |

## 21. 假设与待确认

### 21.1 假设

| # | 假设 | 说明 |
| --- | --- | --- |
| A-T1 | 「不再支持 `.xls`」按**全模块硬约束**理解 | 读、写、模板导出全部仅支持 `.xlsx`，`.xls` 一律清晰失败（含常规读写，不仅模板导出）。依据前序沟通「全模块硬约束」口径；若用户原意仅为模板导出拒绝 `.xls`、普通读写仍保留 xls 兼容，则 R-10 及 GWT-T16/T17 中关于普通读写拒绝的部分需撤回（见 Q-T0） |
| A-T2 | 模板占位符名 = 行模型**字段名原样**（`{字段名}` / `{.字段名}`） | 与 EasyExcel 3.3.2 占位符语法一致；`@ExcelColumn.value` / `index` 只作用于常规读写的表头名/列序，不改变模板占位符名与定位；严格相等、不做大小写折叠/驼峰下划线转换/嵌套路径。待架构确认（Q-T1） |
| A-T3 | 「不支持 `.xls` 输出」的可验证含义 | 公共写/模板 API 只接收 `OutputStream`，无文件名/格式参数；因此等价于「所有成功产出恒为 `.xlsx` 字节，且不存在 xls 输出或格式选择入口」。模块不检查调用方保存文件时使用的扩展名，把 xlsx 字节命名为 `.xls` 属调用方行为、不在模块职责内 |
| A-T4 | 模板导出为单目标 Sheet | 本期模板填充只处理模板的单个目标 Sheet（默认第 0 个或设计允许的指定 Sheet），不做多 Sheet 编排 |
| A-T5 | 版本口径 | 按仓库 SNAPSHOT 不升位纪律保持 `1.0.0-SNAPSHOT`、写入当前 `CHANGELOG` `[1.0.0]` 条目；若发布时已定版为正式 `1.0.0`，破坏性变更按语义化主版本升级（由发布流程决定） |
| A-T6 | 模板导出内存模型 | EasyExcel 模板填充为对象模型，内存与模板及产出规模相关；不承诺 `O(batchSize)`，大文件无模板场景仍用 `Excel.writer`。须写入 README 注意事项与本期不做 |
| A-T7 | 模板无填充直接 `finish()` | 未列入本期 P0 承诺（不验收）；若架构/产品需要明确其语义（输出模板原样或拒绝空导出），由 `design.md` 定稿（见 Q-T5） |

### 21.2 待确认问题（提请主理人 / 架构定档）

| # | 问题 | 现状 / 需拍板点 |
| --- | --- | --- |
| Q-T0 | `.xls` 退出范围 | 本 PRD 已按**全模块**口径展开（A-T1）；若用户原意仅限模板导出，需书面调整 R-10 与 GWT-T16/T17/T18 范围 |
| Q-T1 | 占位符命名口径 | 本 PRD 暂按 A-T2「字段名原样」验收（GWT-T05）；若架构决定复用 `@ExcelColumn.value` 作为占位符别名或同时接受两种名称，须在 `design.md` 唯一写清并同步调整 GWT-T05 |
| Q-T2 | 列表下方固定内容（表尾/合计行）与 `forceNewRow` | 本期 P0 不承诺自动下推；是否暴露/固定开启 `forceNewRow` 由架构设计决策（影响模板末尾有合计行的场景），定稿后补 P1 用例 |
| Q-T3 | 单值变量 `{字段名}` 是否纳入本期 | P0 只承诺列表填充；单值对象/Map 填充作 P1-T01，架构可在同一设计内决定是否随本期交付 |
| Q-T4 | 未匹配占位符 / 未出现在模板中的模型字段行为；目标 Sheet 选择 | 留字面、留空还是报错，以及 Sheet 选择参数形态，由 `design.md` 定稿；P0 验收只用「占位符与字段一一匹配」的样本，不对未匹配场景做隐含承诺 |
| Q-T5 | 无填充直接 `finish()` 的语义 | 未列入 P0；如要求「合法模板原样输出」或「拒绝空导出」，由产品/架构拍板后补验收（A-T7） |
| Q-T6 | 模板导出公共类型/方法命名与数量 | 由架构师在 `design.md` §5 定档（可能新增根包公共类型或扩展既有 `Excel` / `ExcelKit`）；本 PRD 不预设，架构定档后须更新门禁⑤⑥与旧 §四-3 的公共面计数 |
| Q-T7 | 模板导出是否提供便捷一次性入口 | P1-T02；若架构不提供，业务方按「会话 + 填充 + `finish`」使用，不影响 P0 验收 |

---

# 第二次增量 PRD：撤销「不再支持 .xls」硬约束，格式交还 EasyExcel 自动处理（2026-12-15）

> **增量说明**：本文件前二十一节为历史记录（§1–13 为 `aifei-excel:1.0.0` 归档，§14–21 为 2026-12-15 第一轮增量「模板导出 API + 不再支持 `.xls`」），均保持原文不改写。本节为第二次增量任务输入。用户对上一轮硬需求的撤销指示原文：「取消掉硬需求：不再支持 .xls；因为这个可以交给 EasyExcel 自动处理；」。
>
> **口径优先级**：本节与 §14–21 冲突处一律以本节为准；§1–13 的归档口径在被 §14–21 覆盖的范围内仍以本节为准。契约最终落点仍为更新后的 `docs/design.md`；本 PRD 只约束「做什么 / 验收什么」，**不预设**公共类型名、方法签名与消息逐字措辞（由架构师在 `docs/design.md` §5 / §7.5 定档）。
>
> **变更性质**：**撤销上一轮的破坏性变更（BREAKING CHANGE）**——「全模块不再支持 `.xls`」硬约束撤回；文件格式识别与处理统一交给 EasyExcel 自动完成；上一轮新增的模板导出 API 及其功能需求（除与格式强制绑定部分外）保留。相对归档基线 §1–13，净变更仅为「新增模板导出能力（向后兼容的公共 API 扩展）」，`xls` / `xlsx` 支持口径恢复原状，无破坏性变更、无迁移动作。

## 22. 变更口径

### 22.1 变更摘要

- **撤回硬约束**：撤销「全模块不再支持 `.xls`」；格式识别与处理统一交给 EasyExcel 自动完成；模块不再自行判定文件格式、也不再因输入内容为 `.xls` 而主动拒绝或输出模块自定义的「仅支持 `.xlsx` / 不再支持 `.xls`」错误。
- **保留模板导出**：上一轮新增的模板导出 API（会话与一次性入口）及其功能需求继续有效，仅移除与「模板必须 `.xlsx` / `.xls` 模板拒绝 / 输出恒 `.xlsx` 硬锁」绑定的部分（见 §22.3）。
- **写出口径**：现有公共写 API 无格式参数，本次不新增 `.xls` 输出或格式选择参数；默认产出由 EasyExcel 决定（默认 `.xlsx`）；写侧不做格式拦截；不承诺 `.xls` 写出。
- **错误口径不变**：全部失败仍统一 `ExcelException`；损坏 / 非法内容仍抛 `ExcelException`，IO 与解析转换类失败保留 `cause`；不静默降级、不返回半截结果或伪成功。
- **兼容性与文档恢复**：撤销破坏性变更定性与迁移要求；`README.md`、`AGENTS.md`、`CHANGELOG.md`、仓库根 `README.md`、`aifei-excel-demo` 页面/说明恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」的既有口径，同时保留模板导出 API 说明；版本保持 `1.0.0-SNAPSHOT`。

### 22.2 「不主动拒绝」的边界（本次需求口径）

| 场景 | 本次口径 |
| --- | --- |
| 读取真实 `.xls` / `.xlsx`（`Excel.read` 两参 / 四参、`ExcelKit.readAll`） | 由 EasyExcel 自动识别并处理；模块不前置拒绝、不以「仅支持 `.xlsx`」为由拦截。可正常解析时返回数据行；内容损坏或解析失败时统一 `ExcelException`（保留 `cause`）。 |
| 模板导出（模板输入流格式） | 由 EasyExcel 按其实际能力自动处理；`.xls` 模板能否填充、成功或失败的表现，以架构师对 EasyExcel 3.3.2 的实测结论（写入 `docs/design.md`）为准；模块不设自定义格式门槛、不输出自造的 `.xls` 拒绝消息。 |
| 写出（`Excel.writer` + `write`/`finish`、`ExcelKit.write`） | 无格式参数；不新增 `.xls` 输出参数；不拦截；默认产出由 EasyExcel 决定（默认 `.xlsx`，ZIP 签名 `PK` 起始）；不承诺 `.xls` 写出。 |
| 损坏 / 非法内容（非 Excel 字节、截断或损坏的工作簿、解析失败） | 统一收敛为 `ExcelException`（可读消息）；IO / 解析转换类保留 `cause`；不泄漏裸 POI / 内核异常，不静默成功。 |
| 格式判定职责 | 模块不做格式硬判断：撤销上一轮由模块自行识别文件格式并前置拒绝 `.xls` 的要求。本 PRD 不规定格式识别手段（由架构设计决定或直接交内核处理）。 |

### 22.3 被覆盖 / 失效的上一轮条款（§14–21）

| 上一轮条款 | 旧口径摘要 | 本次处置 |
| --- | --- | --- |
| §14.1 产品目标、§14.2 TS3 | 格式契约收紧为仅 `.xlsx`；`.xls` 输入 / 模板一律清晰失败 | **撤销**；格式识别与处理交 EasyExcel；模板导出目标保留，删除「仅 `.xlsx` / 不再承诺 `.xls`」表述 |
| §14.2 TS4、§16.2 R-03 | 输出恒为 `.xlsx`（硬锁） | **调整**为 R2-03：写侧无格式参数、默认产出由 EasyExcel 决定（默认 `.xlsx`）、不新增 `.xls` 输出参数、不做格式拦截 |
| §14.2 TS8（文档部分）、§20、§21 A-T5 | 文档按仅 `.xlsx` 与破坏性变更同步 | **被 R2-04 覆盖**：恢复 `xls` / `xlsx` 支持口径，撤销 BREAKING CHANGE；版本仍 `1.0.0-SNAPSHOT`；TS8 的全量回归部分由 R2-05 保留 |
| §15 US-T05、US-T08 | 传入 `.xls` 得到只支持 `.xlsx` 异常；维护者把不再支持 `.xls` 写进文档 | **撤回**（见新 US2-04） |
| §16.2 R-02 | 模板必须有效 `.xlsx`；`.xls` 模板一律抛 `ExcelException`（消息明确仅支持 `.xlsx` / 不再支持 `.xls`）；基于内容前置校验 | **整体撤回 / 失效**；模板格式交 EasyExcel 处理；损坏 / 非法内容仍统一 `ExcelException`（保留 `cause`） |
| §16.2 R-10 | 全模块 `.xls` 退出（破坏性）：全部公共入口只支持 `.xlsx`；`.xls` 读取抛 `ExcelException`、回调 0 次、不返回数据；不提供兼容开关 | **整体撤回 / 失效**；`.xls` 读取交 EasyExcel 自动识别（R2-01 / GWT-T21） |
| §16.2 R-11 | 文档同步模板导出与仅 `.xlsx` / 破坏性变更 | **保留同步动作，内容替换**为 R2-04 的恢复口径 |
| §16.2 R-01、R-04～R-09 | 模板填充、流所有权、会话生命周期、缺 EasyExcel 可读异常、映射规则、异常统一、公共面与依赖约束 | **保留**；仅删除与格式强制绑定部分（R-01 的「`.xlsx` 模板」前提改为模板格式交 EasyExcel；R-08 中 `.xls` 拒绝消息撤回） |
| §16.3 P1-T03 | demo 现有 xls 文案 / 接受类型须收紧为 `.xlsx` | **撤销收紧要求**，改为按 R2-04 恢复 demo 对 `xls` / `xlsx` 的接受与文案；demo 模板导出演示仍为 P1 |
| §16.4「任何形式的 `.xls` 支持」行 | 读、写、模板导出全部拒绝 `.xls` | **撤回该行**；其余不做边界保留 |
| §17 GWT-T07 | `.xls` 模板拒绝、模块自定义消息、`out` 0 字节 | **撤回 / 失效**；由 GWT-T23 覆盖 |
| §17 GWT-T08 | 非 Excel / 截断模板抛 `ExcelException`、`out` 0 字节 | **核心保留**：统一 `ExcelException`、解析 / IO 类保留 `cause`、非裸 POI 异常（GWT-T24）；`out.size()==0` 属前置格式校验的失败时序，不再单列承诺，由设计与实证确认 |
| §17 GWT-T09 | 输出恒为 `.xlsx`、`PK` 起始、无格式选择参数 | **保留**成功导出可读回与公共入口无格式选择参数；「恒为 `.xlsx`」调整为「默认产出 `.xlsx`（`PK` 起始）」（GWT-T25 / T28） |
| §17 GWT-T16、GWT-T17 | `.xls` 读拒绝：抛 `ExcelException`、回调 0 次、不返回数据 | **撤回 / 失效**；由 GWT-T21 覆盖（真实 `.xls` 读取成功） |
| §17 GWT-T18 | `.xlsx` 读写回归；既有标准中 xls 分支被拒绝用例替换 | **保留 `.xlsx` 回归**；**恢复** `.xls` 成功读取分支，不再以拒绝用例替换 |
| §17 GWT-T19 | 文档改为仅 `.xlsx` / 破坏性变更 | **撤回 / 失效**；由 GWT-T26、GWT-T27 覆盖 |
| §17 GWT-T20 | 全量 `mvn clean verify` 0 failure / 0 error | **保留**；用例清单与计数以更新后的 `docs/testing.md` 为准（GWT-T28） |
| §18「模板格式」行 | 模板仅支持 `.xlsx`；`.xls` / 非 Excel / 损坏一律拒绝 | **改口径**：模板格式交 EasyExcel 自动处理（`.xls` 模板行为以架构实证为准）；损坏 / 非法内容仍统一 `ExcelException`（保留 `cause`） |
| §19 兼容性影响 | **BREAKING CHANGE**：不再支持 `.xls` 与迁移动作 | **整体撤销**：不再定性为破坏性变更，无迁移动作要求；`CHANGELOG.md` 当前 `[1.0.0]` 条目移除破坏性变更表述 |
| §21 A-T1、A-T3、Q-T0 | 「不再支持 `.xls`」按全模块硬约束假设（A-T1）；「不支持 `.xls` 输出」等价于产出恒 `.xlsx`（A-T3）；`.xls` 退出范围待确认（Q-T0） | **失效 / 关闭**：用户已明确撤销硬需求，A-T1 与 Q-T0 关闭；A-T3 由 R2-03 写出口径（无格式参数、默认由 EasyExcel 产出 `.xlsx`、写侧不拦截）取代；其余模板导出假设与待确认项（A-T2、A-T4、A-T6、A-T7、Q-T1～Q-T7）按已定档 `docs/design.md` 继续有效 |

## 23. 产品目标与成功标准

### 23.1 产品目标

在保留上一轮模板导出能力的前提下，把文件格式的识别与处理交还给唯一内核 EasyExcel：业务开发者上传 `.xls` 或 `.xlsx` 都能按内核实际能力正常读取，不再被模块自定义的「仅支持 `.xlsx`」拦截；模板导出只保留功能契约（填充、映射、流所有权、会话生命周期、异常统一），格式处理与 EasyExcel 实际能力一致；文档与变更记录恢复「支持 xls / xlsx，由内核按文件签名自动识别」的既有口径，撤销破坏性变更声明。成功标准是「真实 `.xls` 与 `.xlsx` 读入均返回正确数据」「不再出现模块自造的 `.xls` 拒绝」「损坏内容仍是统一可读 `ExcelException`」「写侧无新增格式参数」「文档 / CHANGELOG / demo 无破坏性变更残留」「既有模板导出与公共面无回归」，且每条都能被单测、契约测试、门禁、`javap` / `dependency:tree` 或文件文本检查机械判定（见 23.2）。

### 23.2 成功标准（可机械判定）

| # | 成功标准 | 机械判定 |
| --- | --- | --- |
| TS2-1 | 真实 `.xls` / `.xlsx` 读入均由 EasyExcel 自动识别并正确返回行 | `ExcelKit.readAll`、`Excel.read` 两参 / 四参对 `.xls` 与 `.xlsx` 均成功返回与样本一致的行（GWT-T21、GWT-T22） |
| TS2-2 | 模板格式交 EasyExcel 自动处理，无模块自造 `.xls` 拒绝 | 模板导出对 `.xls` 模板的结果与 EasyExcel 3.3.2 实际能力一致；旧拒绝消息不再出现（GWT-T23） |
| TS2-3 | 损坏 / 非法内容仍统一 `ExcelException`（保留 `cause`）、不泄漏裸内核异常 | 非 Excel / 截断 / 损坏模板均抛 `ExcelException`（GWT-T24） |
| TS2-4 | 写侧无格式参数、默认产出 `.xlsx`、不做格式拦截；未新增 `.xls` 输出参数 | 公共签名断言 + 写出字节 `PK` 起始且可读回（GWT-T25） |
| TS2-5 | 兼容性与文档口径恢复，无破坏性变更残留 | `README.md` / `AGENTS.md` / `CHANGELOG.md` / 根 `README.md` / demo 文本检查，版本保持 `1.0.0-SNAPSHOT`（GWT-T26、GWT-T27） |
| TS2-6 | 模板导出既有功能、公共 API 与 `.xlsx` 读写无回归 | `mvn clean verify` 0 failure / 0 error；门禁 14 例与契约测试全绿（GWT-T28） |

## 24. 用户故事

| # | 角色 | 故事 | 对应需求 |
| --- | --- | --- | --- |
| US2-01 | 业务开发者 | 作为业务开发者，我希望 `.xls` 与 `.xlsx` 文件都能被正常读取解析（格式由内核自动识别），以便存量 `.xls` 不必先手工转换 | R2-01 |
| US2-02 | 业务开发者 | 作为业务开发者，我希望模板导出不要因模块自定义的格式门槛拒绝我，模板处理结果与 EasyExcel 一致，以便得到真实的处理结果或可读的内核失败原因 | R2-02 |
| US2-03 | 业务开发者 | 作为业务开发者，我希望现有写 API 不新增格式参数、默认仍导出 `.xlsx`，以便已有导出调用无需改动 | R2-03 |
| US2-04 | 应用维护者 | 作为应用维护者，我希望 README / AGENTS / CHANGELOG / 根 README / demo 恢复「支持 xls / xlsx，由内核按文件签名自动识别」口径且不保留破坏性变更表述，以便文档与真实行为一致、不误导升级判断 | R2-04 |
| US2-05 | 应用维护者 | 作为应用维护者，我希望上一轮交付的模板导出 API、公共面与依赖口径保持不变且全量回归通过，以便已接入的模板能力继续可用 | R2-05 |

## 25. 需求池与分级

### 25.1 分级口径

| 级别 | 含义（本增量口径） |
| --- | --- |
| **P0** | 本次必须交付并验收：撤销 `.xls` 硬拒绝、恢复 `.xls` / `.xlsx` 自动识别口径、模板格式交还内核、写侧口径确认、文档与变更记录恢复 |
| **P1** | 沿用上一轮 P1；本次不新增 |
| **P2 / 本期不做** | 明确不承诺、不得自行扩张的边界 |

### 25.2 P0 需求

| 编号 | 需求 | 要求 | 验收 |
| --- | --- | --- | --- |
| R2-01 | `.xls` 读入交 EasyExcel 自动识别 | 撤销读入口的 `.xls` 拒绝硬约束：`Excel.read`（两参 / 四参）、`ExcelKit.readAll` 对真实 `.xls` 不再由模块前置拒绝、不输出模块自定义的 `.xls` 拒绝消息；由 EasyExcel 自动识别并处理，可正常解析时返回与样本一致的数据行、按既有规则分批回调。`.xlsx` 读取行为不变；流所有权（不关闭 `in`）与异常统一口径（无法解析 / 损坏内容抛 `ExcelException`，保留 `cause`）不变。 | GWT-T21、GWT-T22 |
| R2-02 | 模板格式交 EasyExcel 处理 | 撤销「模板必须为有效 `.xlsx`、`.xls` 模板一律拒绝」的硬约束：模板格式由 EasyExcel 按其实际能力自动处理，模块不做格式硬判断，不出现模块自造的「仅支持 `.xlsx` / 不再支持 `.xls`」拒绝消息（含旧消息逐字）；`.xls` 模板能否填充及结果以架构师对 EasyExcel 3.3.2 的实证结论（写入 `docs/design.md`）为准。模板导出功能需求继续有效（列表填充、多批追加、空列表、null / 含 null 元素校验、字段映射、流所有权、会话生命周期、缺 EasyExcel 可读异常）；损坏 / 非法内容仍统一 `ExcelException`（保留 `cause`）。 | GWT-T23、GWT-T24 |
| R2-03 | 写出口径 | 现有公共写 API（`Excel.writer` + `write`/`finish`、`ExcelKit.write`）无格式参数；本次不新增 `.xls` 输出或格式选择参数；默认产出由 EasyExcel 决定（默认 `.xlsx`，ZIP 签名 `PK` 起始、可读回）；写侧不做格式拦截；不承诺 `.xls` 输出。 | GWT-T25 |
| R2-04 | 兼容性与文档口径恢复 | 撤销上一轮 BREAKING CHANGE 定性与迁移要求；`README.md`、`AGENTS.md`、`CHANGELOG.md`、仓库根 `README.md`、`aifei-excel-demo` 页面恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」既有口径；保留模板导出 API 说明且仅按 EasyExcel 实际支持范围说明格式；`CHANGELOG.md` 当前 `[1.0.0]` 条目移除破坏性变更 / 不再支持 `.xls` / 仅支持 `.xlsx` 表述与迁移指引，版本保持 `1.0.0-SNAPSHOT`；`docs/design.md`、`docs/testing.md` 按新口径同步（架构师 / 测试维护者回写）。 | GWT-T26、GWT-T27 |
| R2-05 | 保留项回归与交付 | 上一轮模板导出功能需求（R-01、R-04～R-09 中非格式部分）与既有公共面、依赖、Java 8 口径继续有效；既有 `.xlsx` 读写、模板导出功能、公共 API 契约无回归；`mvn clean verify` 0 failure / 0 error；`docs/testing.md` 更新用例清单与 GWT 覆盖映射。 | GWT-T28 |

### 25.3 P1

沿用上一轮 P1-T01～P1-T05（模板单值变量、一次性模板便捷入口、demo 模板演示、多列表区域 / 嵌套占位符等），本次不新增；P1-T03 中「demo 现有 xls 文案 / 接受类型须收紧」的表述撤销，改为按 R2-04 恢复。

### 25.4 P2 / 本期不做

| 项 | 边界 |
| --- | --- |
| **新增 `.xls` 写出能力** | 本期不新增 `.xls` 输出格式参数、写格式开关或 `.xls` 写出重载；公共写 API 保持现状（默认产出由 EasyExcel 决定，默认 `.xlsx`）；是否未来提供见 Q2-1 |
| **模块自定义格式探测 / 拦截 / 转换** | 不做由模块识别文件格式并主动拒绝 `.xls`、不做 `.xls`→`.xlsx` 自动转换、不提供兼容开关、不设模块自定义格式门槛 |
| **模板导出的其余边界** | 沿用 §16.4 与 `docs/design.md` §1.3（单值变量 `{字段名}`、多列表区域 / 嵌套占位符 / 表达式、模板低内存流式导出、公式 / 图片 / 图表 / 批注 / 超链接 / 条件格式 / 数据验证 / 合并单元格、多 Sheet 高级编排、加密 / 密码保护 / 宏模板、CSV、自定义转换器 SPI、JSR-303、provider / 多后端、配置键 / Plugin 等） |
| **上一轮「任何形式的 `.xls` 支持」不做行** | 撤回：`.xls` 读入与模板格式不再由模块主动拒绝，统一交 EasyExcel 处理 |

## 26. P0 逐条验收标准（Given / When / Then）

> 说明：入口命名沿用既有公共 API（`Excel.template`、`Excel.fill`、`ExcelKit.fillTemplate` 等）；异常消息逐字口径以更新后的 `docs/design.md` §7.5 为准。全部样本在内存或 `target/` 现场生成，不提交二进制、不联网。GWT-T01～GWT-T20 中未被 §22.3 判定失效的条款继续有效。

| GWT | 对应 | Given（前置） | When（动作） | Then（可机械判定） | 验证通道 |
| --- | --- | --- | --- | --- | --- |
| GWT-T21 | R2-01 | 现场生成的真实 `.xls` 样本（EasyExcel 以 XLS 类型写出，含可区分字段值的 `OrderRow` 若干行） | 分别调用 `ExcelKit.readAll(in, OrderRow.class)`、`Excel.read(in, OrderRow.class, consumer)`（两参）、`Excel.read(in, OrderRow.class, batchSize, consumer)`（四参，`batchSize` 取合法正值） | 三个入口均不抛异常并成功返回行：`readAll` 返回列表的行数、顺序、逐字段值与样本一致；两参 / 四参回调收到的行合计等于全部样本行、逐字段值一致，分批次数与末批兜底符合既有规则；入参输入流均未被关闭 | 读集成测试（离线现场生成 `.xls` 样本） |
| GWT-T22 | R2-01 | 真实 `.xlsx` 样本（沿用既有读用例样本口径） | 分别调用 `ExcelKit.readAll`、`Excel.read` 两参 / 四参 | 读取行为与既有 P0 验收（GWT-01～GWT-05、GWT-11）一致、无回归；`.xls` 与 `.xlsx` 由同一自动识别路径处理，模块不因文件格式分支拒绝 | 既有 `ExcelReadTest` / `ExcelKitTest` 回归 |
| GWT-T23 | R2-02 | 现场生成的真实 `.xls` 内容作为模板输入流（静态表头行 + `{.字段名}` 列表占位符行）+ 行模型列表 + 输出流 | 调用模板导出入口（`Excel.template` + `fill` + `finish` 与 `ExcelKit.fillTemplate`） | 不出现模块自定义的 `.xls` 拒绝：旧消息 `excel: only .xlsx is supported, .xls is no longer supported` 不再出现在源码、异常或输出中；模块行为与 EasyExcel 3.3.2 对同一模板的实际能力一致（预期以架构师实证记录为准）：内核可填充则导出成功、可读回且行 / 字段一致；内核失败则统一 `ExcelException`（保留 `cause`，不泄漏裸 POI 异常）；无论成功或失败，模板输入流与输出流均未被关闭 | 模板导出测试（预期按实证结论定稿）+ 异常测试 |
| GWT-T24 | R2-02 | 非 Excel 字节（如 `not an excel`）与截断 / 损坏的 `.xlsx` 模板字节 | 调用模板导出入口 | 均抛 `ExcelException`（可读消息；解析 / IO 类保留 `cause`；不泄漏裸 `IllegalArgumentException` / POI 异常；不静默返回空或半截成功结果）；模板输入流与输出流均未被关闭 | 模板异常测试（原 GWT-T08 核心保留） |
| GWT-T25 | R2-03 | 合法行模型与数据 | 使用既有全部公共写入口（`Excel.writer` + `write` + `finish`/`close`、`ExcelKit.write`）写出并读回 | 公共写入口无格式 / 类型选择参数、本次未新增 `.xls` 输出参数（源码与契约断言）；正常写入不被模块格式拦截拒绝；成功产出可被读 API 读回、逐字段一致，产出字节以 `PK`（`50 4B 03 04`）起始；`out` 未被关闭 | `ExcelWriteTest` / `ExcelKitTest` + `PublicApiContractTest` |
| GWT-T26 | R2-04 | 模块 `README.md`、`AGENTS.md`、`CHANGELOG.md`、仓库根 `README.md`、`aifei-excel-demo` 页面（及 demo 说明） | 文本检索与核对 | 均恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」口径；保留模板导出 API 说明；`CHANGELOG.md` 当前 `[1.0.0]` 条目已移除「BREAKING CHANGE / 破坏性变更 / 不再支持 `.xls` / 仅支持 `.xlsx` / 另存为 `.xlsx` 迁移」等表述，版本仍为 `1.0.0-SNAPSHOT`；除历史只读章节（§1–21）与设计 / 测试留痕外，现行文档与 demo 无「不再支持 `.xls`」「仅支持 `.xlsx`」「`.xls` 拒绝」「破坏性变更」残留 | 文件内容检查（扫描） |
| GWT-T27 | R2-04 | 模板导出相关文档（`README.md` 模板章节、`CHANGELOG.md` 当前条目等） | 检索模板格式说明 | 仅按 EasyExcel 3.3.2 实际支持范围说明模板格式（不写「模板仅支持 `.xlsx`」「`.xls` 模板一律拒绝」旧口径，不承诺未经实证的 `.xls` 模板能力）；模板导出功能说明（列表占位符 `{.字段名}` 按字段名原样、多批追加、空列表 / null 语义、流所有权、会话生命周期、非流式内存模型）保留 | 文件内容检查 |
| GWT-T28 | R2-05 | 模块根目录与按新口径调整后的完整测试集 | `mvn clean verify` | `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；模板导出既有功能（占位符填充、多批追加、空列表、null 校验、映射规则、流所有权、会话生命周期、缺 EasyExcel 可读异常、异常统一）无回归；公共 API 契约（根包精确 5 类型、公共签名零第三方 / 框架类型、无 checked `throws`、依赖三项不变、class major 52、架构门禁 14 例）无回归；`.xlsx` 读写回归通过；GWT-T21～T27 对应新增 / 调整用例通过；测试计数与 GWT 映射同步至 `docs/testing.md` | 构建日志 + 测试报告 + 契约测试 |

## 27. 兼容性与文档口径

### 27.1 兼容性

- **撤销破坏性变更**：本期不再定性为 BREAKING CHANGE；「不再支持 `.xls`」的格式收紧撤销，不再需要调用方迁移或把 `.xls` 另存为 `.xlsx`。
- **相对上一轮增量**：读入口恢复由 EasyExcel 自动识别 `.xls` / `.xlsx`（读取能力以 EasyExcel 3.3.2 实际支持为准）；模板格式由 EasyExcel 自动处理；写 API 无变化；模板导出 API 与功能不变（格式相关除外）。
- **相对归档基线（§1–13）**：净变更为「新增模板导出能力」（向后兼容的公共 API 扩展，不新增根包公共类型，扩展在既有 `Excel` / `ExcelKit` 上）；`xls` / `xlsx` 读写支持口径恢复既有事实；无破坏性变更、无迁移动作。
- **版本与变更记录**：按仓库「SNAPSHOT 不升位」纪律保持 `1.0.0-SNAPSHOT`，不新建更高版本条目；修订写入 `CHANGELOG.md` 当前 `[1.0.0]` 条目（移除破坏性变更表述，恢复 `xls` / `xlsx` 支持口径，保留模板导出新增说明）。

### 27.2 文档同步要求（R2-04）

| 文件 | 必须恢复 / 同步的内容 |
| --- | --- |
| `README.md` | 摘要、取用方式、异常、能力边界、FAQ：删除「仅支持 `.xlsx` / `.xls` 拒绝 / 破坏性变更 / 迁移另存为 `.xlsx`」，恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」；保留模板导出章节与 API 用法，模板格式仅按 EasyExcel 实际支持范围说明；保留 optional 依赖警告与 POI 说明 |
| `AGENTS.md` | 硬约束 / 行为契约 / 唯一定义点：移除「仅 `.xlsx`、`.xls` 全入口拒绝」等约束；恢复支持 `xls` / `xlsx` 由内核自动识别；保留模板导出唯一定义点（模板会话、映射、模板映射等）、公共面精确 5 类型与其余约束；「本期不做」删除「任何形式的 `.xls` 支持」；离线样本说明恢复 `.xls` 读取成功样本与损坏 / 非法模板样本 |
| `CHANGELOG.md` | 当前 `[1.0.0]` 条目：移除「BREAKING CHANGE / 破坏性变更：不再支持 `.xls` / 仅支持 `.xlsx`」及迁移动作；恢复「支持 `xls` / `xlsx` 读写（内核按文件签名自动识别）」表述；保留模板导出新增说明（格式按 EasyExcel 实际支持范围）；版本保持 `1.0.0-SNAPSHOT`；POI 4.1.2 已知问题保留 |
| 仓库根 `README.md` | `aifei-excel` 模块总览条目、功能段与依赖口径段中的「仅 `.xlsx`」「`.xls` 一律拒绝」恢复为「支持 `xls` / `xlsx`，由内核按文件签名自动识别」；保留模板导出条目 |
| `aifei-excel-demo` | `view/excel/index.html` 的上传说明、`accept`（恢复 `.xls` 与 `.xlsx`）与语义条文案恢复「支持 xls / xlsx，由内核自动识别」；demo 说明 / 页面不再宣称 `.xls` 会被拒绝；demo 模板演示仍为 P1 |
| `docs/design.md`、`docs/testing.md` | 由架构师 / 测试维护者按本 PRD 同步：撤销仅 `.xlsx` 格式契约与 `.xls` 拒绝场景及消息；写入 EasyExcel 对 `.xls` 读取与 `.xls` 模板的实证结论；测试用例改为 `.xls` / `.xlsx` 成功读、损坏内容 `ExcelException`、模板 `.xls` 按实证预期、文档口径检查，并更新计数 |

## 28. 假设与待确认

### 28.1 假设

| # | 假设 | 说明 |
| --- | --- | --- |
| A2-1 | 真实 `.xls` 可被 EasyExcel 3.3.2 正常识别读取 | 用户口径为「交给 EasyExcel 自动处理」；GWT-T21 按标准 `.xls` 样本可成功读回验收。若某些 `.xls` 变体（加密、损坏、非标准）内核无法解析，则统一 `ExcelException`（保留 `cause`），不因此恢复模块自定义拒绝 |
| A2-2 | `.xls` 模板的模板导出行为不作预先承诺 | EasyExcel 3.3.2 能填充则成功导出、不能填充则按内核失败收敛为 `ExcelException`；以架构师实证结论（写入 `docs/design.md`）为准，测试按实证结论编写预期；不要求模块为 `.xls` 模板补齐内核不支持的能力（见 Q2-2） |
| A2-3 | 写侧默认产出维持 `.xlsx` | 现有公共写 API 无格式参数，EasyExcel 默认产出 `.xlsx`；用户本次未要求 `.xls` 写出，故不新增参数（若用户实际期望 `.xls` 写出，见 Q2-1） |
| A2-4 | 「由内核按文件签名自动识别」指内容识别 | 恢复口径表示格式由 EasyExcel 按文件内容识别，不依赖文件名；写 API 无格式参数、默认产出 `.xlsx` |
| A2-5 | 版本口径 | 保持 `1.0.0-SNAPSHOT`，在 `CHANGELOG.md` 当前 `[1.0.0]` 条目内修订，不新建版本条目 |
| A2-6 | 上一轮模板导出功能语义继续有效 | 占位符按字段名原样匹配、`@ExcelColumn` 不改占位符名、固定 `forceNewRow=true`、单值变量不填充、会话类型互斥、模板填充为非流式对象模型等已定档口径不在本次重开讨论 |

### 28.2 待确认问题

| # | 问题 | 现状 / 需拍板点 |
| --- | --- | --- |
| Q2-1 | 是否需要额外支持 `.xls` 写出 | 本期口径：写 API 无格式参数、默认产出 `.xlsx`、不新增 `.xls` 输出参数。若用户期望导出 `.xls`，需另行确认是否新增格式选择参数或重载（本期不做） |
| Q2-2 | `.xls` 模板在 EasyExcel 3.3.2 下的实际能力边界 | 待架构师实证：可成功填充 / 仅能解析 / 失败类型与消息；实证结论写入 `docs/design.md`，作为 GWT-T23 测试预期的依据 |
| Q2-3 | 损坏 / 非法模板的异常消息与失败时序 | 统一 `ExcelException`、解析 / IO 类保留 `cause`、不泄漏裸 POI 异常为硬要求；消息是否沿用既有模板损坏消息、失败前是否向 `out` 写字节，由架构师在 `docs/design.md` §7.5 定稿（本 PRD 不预设逐字消息） |
| Q2-4 | `.xls` 读样本与边界覆盖范围 | 标准 `.xls` 成功读回归为 P0（GWT-T21）；加密 / 损坏 / 非标准 `.xls` 按统一 `ExcelException` 处理；具体样本矩阵由 `docs/testing.md` 定稿，不新增依赖 |
