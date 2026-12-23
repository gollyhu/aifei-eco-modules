# PRD：aifei-excel（表格读写与模板导出门面 SDK）

> 文档性质：当前有效需求基线（版本 `1.0.0-SNAPSHOT`，尚未正式发布）。本文只描述现行产品需求、API 契约与验收口径，不记录历史变更过程。
>
> 关联文档：契约事实来源 `docs/design.md`；使用说明 `README.md`；测试策略 `docs/testing.md`；开发约束 `AGENTS.md`；版本变更 `CHANGELOG.md`。

## 1. 产品定位与范围

### 1.1 产品目标

为 aifei 应用提供统一的表格读写与模板导出门面（库模块 / SDK），使业务开发者不再各自裸用 POI / EasyExcel：用注解声明表头名与列序、小文件一次性读写、大文件流式分批读写、基于 `.xlsx` 模板的列表填充导出，全部失败收敛为同一种可读异常。

- 使用者：做导入导出的**业务开发者**，以及管理依赖与升级口径的**应用维护者**。
- 成功标准：掌握 5 个根包公共类型即可完成全部读写与模板导出；读写与模板导出入口收敛为唯一无状态静态入口 `ExcelUtil`，追加写与多次填充的会话生命周期由 `ExcelSession` 承载，按用途不再在多个入口类型之间做选择；导入导出口径在模块内唯一；十万行流式读不 OOM；未引内核时得到可读提示而非 `NoClassDefFoundError`。
- 坐标：`io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.excel`；技术基线 **Java 8**（语法与 API 双约束，主 JAR class major = 52）。

### 1.2 范围与硬约束

| 项 | 基线口径 |
| --- | --- |
| 模块形态 | 库模块（SDK），不是业务应用工程：无 `AppConfig` / `Launcher` / `@Path` Service / 业务库表 / 数据层实现 |
| 公共类型 | 根包 `cn.hg.aifei.excel` 公共类型精确 5 个：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`；`ExcelUtil` 为唯一无状态静态入口（`public final`、私有构造、全 `static`、不 implements `AutoCloseable`），`ExcelSession` 为有状态会话对象（`public final implements AutoCloseable`）；不保留旧入口类型名、兼容别名或转发层 |
| 装配与配置 | 无 Plugin、无配置键、无 `aifei` 接入包、无命名实例注册表；全部行为由方法入参显式传入 |
| 依赖 | pom 仅 `com.alibaba:easyexcel:3.3.2`（`optional`，唯一第三方内核）与 `junit:junit:4.13.2`（`test`）；零 `cn.aifei` 依赖、源码零 `cn.aifei.*` 引用；零日志绑定、零 DB、零 Web 面 |
| 公共签名 | 只出现 JDK 类型与本模块类型；零 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`；公共方法不声明 checked `throws`；无文件格式选择参数 |
| 内核适配 | `internal.easyexcel` 为非承诺实现层，唯一允许引用 EasyExcel / POI 的包；其类型不得出现在公共签名 |
| 扩展机制 | 无 provider / SPI / `META-INF/services`；无自定义转换器 SPI，`@ExcelColumn` 只有 `value` / `index` |
| 异常模型 | 全部失败统一为 `ExcelException`（`extends RuntimeException`），消息带定位信息并保留底层 `cause`；业务方只 `catch`、不 `new` |
| 流所有权 | 一律不关闭调用方传入的 `InputStream` / `OutputStream`（含模板输入流）；`finish()` / `close()` 只 flush 并关闭内核 writer |
| 内核缺失 | 未引入 `com.alibaba:easyexcel:3.3.2` 时，首次调用任一读写或模板导出 API 抛可读 `ExcelException`，禁止裸 `NoClassDefFoundError` |

### 1.3 能力边界

| 能力 | 基线口径 |
| --- | --- |
| 读取格式 | 读入支持 `.xls` / `.xlsx`，由 EasyExcel 按文件内容（签名）自动识别，不依赖文件名；模块不前置判定格式、不拦截、不输出模块自造的格式拒绝消息 |
| 写出格式 | 公共写 API 无格式选择参数、不做格式拦截；默认产出由内核决定（当前为 `.xlsx`，ZIP 签名 `PK` 起始），不承诺 `.xls` 写出 |
| 模板导出 | 基于调用方模板与行模型列表，按 EasyExcel 列表占位符 `{.字段名}` 逐行填充；列表占位符按行模型字段名原样严格相等匹配，`@ExcelColumn.value` / `index` 不改变占位符名；固定 `forceNewRow=true` 下推列表下方固定区域；同会话多批追加、空列表合法、字段值 `null` 留空 |
| 模板格式 | 模板格式交 EasyExcel 3.3.2 处理：当前仅 `.xlsx` 模板可填充；`.xls` 模板交内核处理，创建会话时解析失败统一抛 `ExcelException`（场景 16，保留最内层 cause），不承诺填充；模块不做格式魔数 / ZIP 结构校验 |
| 模板内存模型 | 模板字节整体读入内存并构建工作簿，对象模型、非流式，内存与模板及产出规模相关，不承诺 `O(batchSize)`；大数据量无模板导出仍用 `ExcelUtil.writer` |
| 损坏 / 非法内容 | 非工作簿字节（如纯文本）、空模板、截断或损坏内容统一抛 `ExcelException` 并保留 cause；不返回半截数据、不静默跳过 |
| 其它 | 不支持 CSV、公式 / 图片 / 富文本 / 批注 / 合并单元格 / 超链接 / 条件格式 / 数据验证、加密与宏模板、多 Sheet 高级编排、流式读回退（详见 §8.1） |

## 2. 用户故事

| 编号 | 角色 | 故事 | 对应需求 |
| --- | --- | --- | --- |
| US-01 | 业务开发者 | 我希望一次性读、流式读、一次性写、模板一次填充都从唯一的无状态静态入口 `ExcelUtil` 调用，以便按用途记一个类名就能找到全部读写与模板导出 API，不必在多个入口类型之间做选择 | P0-01 |
| US-02 | 业务开发者 | 我希望小文件一行代码读成 `List`、列表一次写回，以便在管理后台做简单导入导出 | P0-03、P0-04 |
| US-03 | 业务开发者 | 我希望把带占位符的 `.xlsx` 模板和行模型列表交给 SDK 就能导出固定版式，并可在同一个 `ExcelSession` 内分批填充 | P0-04、P0-07 |
| US-04 | 业务开发者 | 我希望 `.xls` 与 `.xlsx` 文件都能按内核自动识别读取，写与模板导出默认产出 `.xlsx`，不必关心格式选择参数 | P0-07 |
| US-05 | 业务开发者 | 我希望大文件按批回调、同一 `ExcelSession` writer 会话多次追加写，内存不随总行数增长 | P0-06 |
| US-06 | 业务开发者 | 我希望入口收敛后参数校验顺序、异常消息（除两处会话提示中的入口名外）、流不关闭约定与模板 / 格式口径一字不变，以便既有调用代码只改类名与方法名即可接入 | P0-05、P0-06 |
| US-07 | 应用维护者 | 我希望公共 API 面精确为 5 个类型、被门禁与契约测试锁死，未引内核时得到可读提示 | P0-02、P0-05 |
| US-08 | 应用维护者 | 我希望 README、设计、测试、变更日志与 demo 只呈现当前有效基线事实、术语统一为 `ExcelUtil` / `ExcelSession` | P0-08、P0-09 |

## 3. 需求池

### 3.1 分级口径

| 级别 | 含义 |
| --- | --- |
| P0 | 本期必须交付并验收的基线需求 |
| P1 | 有明确演进方向但不阻塞本期交付的能力 |
| P2 / 本期不做 | 明确不承诺、实现时不得自行扩张的边界（见 §8.1 与 §1.3） |

### 3.2 P0 需求

| 编号 | 需求 | 要求 | 验收 |
| --- | --- | --- | --- |
| P0-01 | 公共 API 基线 | 根包 `cn.hg.aifei.excel` 公共类型精确 5 个：`ExcelUtil`、`ExcelSession`、`ExcelException`、`ExcelColumn`、`ExcelIgnore`。`ExcelUtil`（`public final`、私有无参构造、全静态、不 implements `AutoCloseable`）为唯一无状态静态入口，11 个公共静态方法：一次性全量读 `public static <T> List<T> readAll(InputStream in, Class<T> type)`；流式读 `public static <T> void read(InputStream in, Class<T> type, Consumer<List<T>> batchConsumer)`、`public static <T> void read(InputStream in, Class<T> type, int batchSize, Consumer<List<T>> batchConsumer)`；一次性写 `public static <T> void write(OutputStream out, Class<T> type, List<T> rows)`、`public static <T> void write(OutputStream out, Class<T> type, String sheetName, List<T> rows)`；模板一次填充 `public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type, List<T> rows)`、`public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type, String sheetName, List<T> rows)`；创建 writer 会话 `public static <T> ExcelSession writer(OutputStream out, Class<T> type)`、`public static <T> ExcelSession writer(OutputStream out, Class<T> type, String sheetName)`；创建模板会话 `public static <T> ExcelSession template(InputStream templateIn, OutputStream out, Class<T> type)`、`public static <T> ExcelSession template(InputStream templateIn, OutputStream out, Class<T> type, String sheetName)`。`ExcelSession`（`public final implements AutoCloseable`、2 个私有构造、0 个公共构造、包级创建工厂、包级 `requireRows` 与 `fillValidated`）为有状态会话对象，4 个公共方法：`write(List<T>)`、`fill(List<T>)`、`finish()`、`close()`；writer 会话与模板会话按类型互斥。`ExcelException`、`ExcelColumn`、`ExcelIgnore` 分别为唯一模块异常与字段注解。全部公共签名只出现 JDK 类型与本模块类型。 | GWT-01…GWT-06、GWT-24 |
| P0-02 | 根包公共面与门禁 | 根包 `cn.hg.aifei.excel` 公共类型基线为精确 **5 个**：`ExcelUtil`、`ExcelSession`、`ExcelException`、`ExcelColumn`、`ExcelIgnore`；无其它公共类型。`ArchitectureBoundaryTest` 的公共面断言（⑤ 类型数量与文件名集合、⑥ 公共签名零第三方 / 零框架类型）按 5 个类型断言，门禁 ⑫ 的默认批大小 `1000` 字面量只允许出现在 `ExcelUtil.java`，其余门禁断言保持生效；`PublicApiContractTest` 按基线签名断言（`ExcelUtil` 11 个公共静态方法 + 1 个私有无参构造 + 不 implements `AutoCloseable`、`ExcelSession` 4 个公共方法 + 2 个私有构造 + 0 个公共构造 + implements `AutoCloseable`、`ExcelException` 2 个公共构造）。 | GWT-24、GWT-25 |
| P0-03 | 一次性全量读语义 | `ExcelUtil.readAll(in, type)` 语义、校验顺序（`in` → `type`）、异常与流所有权：一次性返回全部数据行；无数据行返回非 null 空 `List`；内存 `O(行数)`，仅定位小文件；`.xls` / `.xlsx` 由内核自动识别；不关闭 `in`。 | GWT-01、GWT-02、GWT-06、GWT-15、GWT-16 |
| P0-04 | 一次性写与模板一次填充语义 | `ExcelUtil.write` 两个重载为「writer 会话 + 一批写 + `finish()`」语法糖，校验顺序 `out` → `type`，`rows` 为 null / 空时写表头后结束、不抛异常，`sheetName` 为空用默认名；`ExcelUtil.fillTemplate` 两个重载为「模板会话 + 一批填充 + `finish()`」语法糖，校验顺序 `templateIn` → `out` → `type` → `rows` 非 null → `rows` 无 null 元素，`sheetName` 为空填充模板第 0 个 Sheet、非空要求模板存在同名 Sheet；两者不关闭调用方流，默认产出 `.xlsx`。 | GWT-03…GWT-12、GWT-16 |
| P0-05 | 异常与消息口径 | 全部失败统一 `ExcelException`（无 checked `throws`），三段分类（参数 / IO / 解析转换）与 `docs/design.md` 异常语义表逐字一致，保留 cause 策略；错误消息中的方法名参数为 `readAll`、`write`、`fillTemplate`（会话方法为 `write`、`fill`）；场景 19 / 20 的消息提示入口为 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`，其余消息逐字不变；`ExcelErrors` 是消息唯一构造点，`excel: ` 前缀只允许出现在该类。 | GWT-06、GWT-10、GWT-13、GWT-14、GWT-18、GWT-20、GWT-21、GWT-22 |
| P0-06 | 流所有权与会话生命周期 | 所有读写与模板导出入口成功与失败路径均不关闭调用方流；`ExcelUtil.writer` 创建 `ExcelSession` 会话不写 `out`，首次 `write`（含空列表）写一次表头，同实例多次 `write` 追加同一 Sheet，`finish()` / `close()` 幂等；已 `finish` 后再 `write` 抛 `ExcelException`；`ExcelUtil.template` 创建 `ExcelSession` 会话不写 `out`，可多次 `fill` 追加，`finish()` / `close()` 幂等，已结束或填充失败后再 `fill` 抛 `ExcelException`；writer 会话与模板会话按类型互斥，互斥误用不改变会话状态；会话非线程安全，静态入口可并发。 | GWT-08、GWT-16、GWT-17、GWT-18 |
| P0-07 | 模板导出与格式口径 | 模板导出符合 §1.3 能力边界：`.xlsx` 模板填充闭环、多批追加、空列表、字段 null 留空、占位符按字段名原样匹配、页脚下推；`.xls` 模板交内核处理并在创建会话阶段统一 `ExcelException`（场景 16，保留最内层 cause），不承诺填充；读入 `.xls` / `.xlsx` 由内核自动识别；写侧无格式参数、默认产出 `.xlsx`；损坏 / 非法模板统一 `ExcelException` 且创建失败前 `out` 0 字节。 | GWT-11…GWT-15 |
| P0-08 | demo 与 README 与基线 API 一致 | `aifei-excel-demo` 的 Java 调用（`ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession` 等）、demo `README.md`、演示页面文案、`DemoAppConfig` 注释、`app-config.txt` 注释，以及模块 `README.md` 与仓库根 `README.md` 的 `aifei-excel` 段落，均按基线 API 描述并使用 `ExcelUtil` / `ExcelSession` 术语；不出现其它读写门面类型名称。 | GWT-26 |
| P0-09 | 文档基线 | 按 §5 的范围与口径，模块文档、仓库根 README 的 `aifei-excel` 段落与 demo 文档 / 注释只包含当前有效基线事实：不含历史变更章节、过程记录、已失效条款、内部追踪编号与重复叙述；文档之间互不矛盾，术语统一为 `ExcelUtil` / `ExcelSession`。 | GWT-27 |
| P0-10 | 测试与构建与基线 API 一致 | 测试覆盖 `ExcelUtil` / `ExcelSession` 的读写与模板导出入口，以及模板、格式、异常、契约、门禁用例；`docs/testing.md` 的测试类表、计数与 GWT 覆盖台账与实际一致；模块根 `mvn clean verify` 0 failure / 0 error；主 JAR 全部 class major = 52；依赖树仅 `easyexcel:3.3.2`（`optional`）及其传递项 + `junit:4.13.2`（`test`）。 | GWT-25、GWT-28 |

### 3.3 P1（演进候选，不在本期交付）

| 编号 | 项 | 说明 |
| --- | --- | --- |
| P1-01 | 模板单值变量 `{字段名}` 填充 | 当前只承诺列表占位符 `{.字段名}` 填充 |
| P1-02 | 模板导出示例 | demo 增加模板上传 / 下载与模板导出演示；本期 demo 只覆盖一次性读 / 写与流式读写演示 |
| P1-03 | 父类字段映射 | 当前只扫描当前类声明字段，不含父类 |
| P1-04 | 自定义转换器 SPI | 当前仅内置常用类型，`@ExcelColumn` 不声明 `converterClass` |
| P1-05 | POI 4.1.2 安全公告处置 | 当前锁定 `easyexcel:3.3.2` / POI 4.1.2，升级与否由接入方决定 |

### 3.4 P2 / 本期不做

P2 即 §8.1「本期不做」与 §1.3 能力边界所列各项，不进入本期交付，实现时不得自行扩张。

## 4. P0 验收标准（Given / When / Then）

判定条件均为可机械验证项：可被单测、架构门禁、契约测试、`dependency:tree`、`javap` 或文件内容检查固定判定。异常消息逐字以 `docs/design.md` 异常语义表为唯一措辞来源；样本一律在内存或 `target/` 现场生成，不提交二进制、不联网。

| GWT | 对应 P0 | Given（前置） | When（动作） | Then（可机械判定） | 验证通道 |
| --- | --- | --- | --- | --- | --- |
| GWT-01 | P0-01、P0-03 | 现场生成的 `.xlsx` 样本（12 行 `OrderRow`） | `ExcelUtil.readAll(in, OrderRow.class)` | 返回 12 行，顺序与逐字段值与样本一致；入参 `in` 未被关闭 | `ExcelUtilReadTest` |
| GWT-02 | P0-03 | 仅有表头的 0 数据行样本 | `ExcelUtil.readAll(in, OrderRow.class)` | 返回非 null 且 `size()==0` 的 `List`，不抛异常 | `ExcelUtilReadTest` |
| GWT-03 | P0-01、P0-04 | 12 行 `OrderRow` 与空 `ByteArrayOutputStream` | `ExcelUtil.write(out, OrderRow.class, rows)` 后用 `ExcelUtil.readAll` 读回 | 行数、顺序与逐字段值一致；输出字节以 `PK`（`50 4B 03 04`）起始；`out` 未被关闭 | `ExcelUtilWriteTest` |
| GWT-04 | P0-04 | 12 行 `OrderRow` 与空输出流 | `ExcelUtil.write(out, OrderRow.class, "订单", rows)` 后读回 | 行数与逐字段值一致；产出 Sheet 名为 `订单`（可由测试用内核读取验证）；`out` 未被关闭 | `ExcelUtilWriteTest` |
| GWT-05 | P0-04 | `rows` 为 `null`；另一次 `rows` 为空列表 | 分别调用 `ExcelUtil.write` 两个重载 | 均不抛异常；产出可读回且数据行 0、含表头行；`out` 未被关闭 | `ExcelUtilWriteTest` |
| GWT-06 | P0-03、P0-04、P0-05 | 必填入参逐项置 `null`（`in` / `type` / `out`） | 分别调用 `ExcelUtil.readAll`、`ExcelUtil.write` | 均抛 `ExcelException` 且无 cause；消息逐字为 `excel: readAll argument in must not be null`、`excel: readAll argument type must not be null`、`excel: write argument out must not be null`、`excel: write argument type must not be null`；`out` 非 null 时 0 字节写出 | `ExcelUtilReadTest`、`ExcelUtilWriteTest`、门禁⑬ |
| GWT-07 | P0-04 | `.xlsx` 模板（静态表头 + `{.orderNo}` / `{.amount}` 占位符行）+ 3 条 `OrderRow` + 空 `out` | `ExcelUtil.fillTemplate(templateIn, out, OrderRow.class, rows)` | 不抛异常；输出以 `PK` 起始；读回 3 行且顺序 / 字段值一致；静态表头文本存在；模板流与 `out` 均未被关闭 | `TemplateExportTest` |
| GWT-08 | P0-04、P0-06 | 同一 `.xlsx` 模板 + 空 `out` | `ExcelUtil.template(templateIn, out, OrderRow.class)` 后立即查 `out.size()`；依次 `fill(batch1=2 条)` → `fill(batch2=3 条)` → `finish()` → `finish()` → `close()` → 再 `fill(1 条)` | 创建会话后 `out.size()==0`，返回对象运行时类型为 `ExcelSession`；读回 5 行且顺序为 `batch1` 全部后接 `batch2` 全部；静态表头不重复；重复 `finish()` / `close()` 不抛异常、不追加字节；结束后 `fill` 抛 `ExcelException`，消息逐字 `excel: template session already finished, create a new template session` | `TemplateExportTest`、`TemplateExceptionTest` |
| GWT-09 | P0-04 | `.xlsx` 模板含 Sheet `订单`；另一模板不含 `缺失表`；空 `out` | 分别调用 `ExcelUtil.fillTemplate(..., "订单", rows)` 与 `ExcelUtil.fillTemplate(..., "缺失表", rows)` | 指定存在的 Sheet 导出成功并可读回；指定不存在的 Sheet 抛 `ExcelException`，消息逐字 `excel: template sheet "缺失表" not found`，`out.size()==0`，两流未关闭 | `TemplateExportTest`、`TemplateExceptionTest` |
| GWT-10 | P0-04、P0-05 | `templateIn` / `out` / `type` / `rows` 逐项置 `null`；列表 `[row, null, row]`；模板会话调用 `fill(null)` 与 `fill(含 null 元素列表)` | 分别调用 `ExcelUtil.fillTemplate` 与 `ExcelSession.fill` | 均抛 `ExcelException`；消息逐字含方法名 `fillTemplate` / `fill`：`excel: {method} argument {name} must not be null`、`excel: {method} argument rows must not contain null element at index {index}`；非 null `out` 无字节写出；null 元素不被静默跳过 | `TemplateExceptionTest`、门禁⑬ |
| GWT-11 | P0-04、P0-07 | `.xlsx` 模板 + 空列表 `rows` | 分别经 `ExcelUtil.fillTemplate` 与 `ExcelUtil.template` + `fill(空列表)` + `finish()` | 均不抛异常；输出为合法 `.xlsx`；读回 0 数据行，模板静态内容仍在；模板流与 `out` 未关闭 | `TemplateExportTest` |
| GWT-12 | P0-07 | 行模型含普通字段 `orderNo` / `amount`、`@ExcelColumn(value="客户名", index=0)` 字段、`@ExcelIgnore` / `static` / `transient` 哨兵字段；模板表头 `客户名` / `orderNo` / `amount` 与占位符 `{.customerName}` / `{.orderNo}` / `{.amount}`；2 条数据，其中一条 `amount` 为 `null` | 填充 2 条 → `finish()` → 读回并扫描输出全部单元格文本 | 不抛异常；占位符按字段名原样匹配（`@ExcelColumn.value` / `index` 不改变占位符名）；两条记录字段值正确，`null` 对应单元格留空；三个排除字段的哨兵值不出现在输出任何单元格 | `TemplateExportTest` |
| GWT-13 | P0-05、P0-07 | 现场生成的真实 `.xls` 字节（OLE2 头 `D0 CF 11 E0`）作为模板流 + 空 `out` | 分别调用 `ExcelUtil.template` 与 `ExcelUtil.fillTemplate` | 均在创建会话阶段抛 `ExcelException`，消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`，`getCause()` 为最内层原始异常（`OLE2NotOfficeXmlFileException`）；`out.size()==0`；模板流与 `out` 未关闭；源码与异常中无模块自造的 `.xls` 格式拒绝消息 | `TemplateExportTest`、`TemplateExceptionTest` |
| GWT-14 | P0-05、P0-07 | 非工作簿字节（如 `not an excel`）、0 字节空模板、截断 `.xlsx` 模板 + 空 `out` | 分别调用 `ExcelUtil.fillTemplate` | 均抛 `ExcelException`，消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`，cause 为最内层原始异常（`NotOfficeXmlFileException` / `EmptyFileException` / `IOException`）；`out.size()==0`；两流未关闭；不泄漏裸 POI 异常 | `TemplateExceptionTest` |
| GWT-15 | P0-03、P0-07 | 现场生成的真实 `.xls` 样本（5 行）与 `.xlsx` 样本 | 分别经 `ExcelUtil.readAll`、`ExcelUtil.read` 两参与四参读取 | `.xls` 与 `.xlsx` 均读取成功，行数 / 顺序 / 逐字段值一致；两参默认 `batchSize=1000`，四参按指定批大小分批且末批不足兜底一次；模块不前置拒绝 `.xls`；入参流均未关闭 | `ExcelReadTest`、`AnnotationMappingTest` |
| GWT-16 | P0-03、P0-04、P0-06 | 可观测 `close()` 的 `InputStream` / `OutputStream` 包装（`close()` 置标记） | 分别完成读（`ExcelUtil.readAll` / `ExcelUtil.read`）、写（`ExcelUtil.write` / `ExcelUtil.writer` + `write` + `finish`）、模板导出（`ExcelUtil.fillTemplate` / `ExcelUtil.template` + `fill` + `finish`）的成功路径与失败路径 | 所有路径下调用方输入流与输出流的关闭标记均为 `false` | `ExcelReadTest`、`ExcelWriteTest`、`TemplateExportTest`、`TemplateExceptionTest` |
| GWT-17 | P0-06 | 空 `ByteArrayOutputStream` 与 1000 行 / 500 行两批数据 | `ExcelUtil.writer(out, OrderRow.class, "订单")` 后查 `out.size()`；`write(b1)` → `write(b2)` → `finish()` → 读回；另起会话 `finish()` 前不 `write` | 建会话后 `out.size()==0`，返回对象运行时类型为 `ExcelSession`；表头仅 1 次、数据 1500 行顺序一致；未 `write` 直接 `finish()` 产出仅含表头；已 `finish()` 后再 `write` 抛 `ExcelException`，消息逐字 `excel: writer session already finished, create a new writer` | `ExcelWriteTest` |
| GWT-18 | P0-06 | 一个 writer 会话与一个模板会话（均为 `ExcelSession`） | writer 会话调用 `fill(rows)`；模板会话调用 `write(rows)` | 分别抛 `ExcelException`，消息逐字 `excel: fill requires a template session created by ExcelUtil.template(...)` 与 `excel: write requires a writer session created by ExcelUtil.writer(...)`；`out` 无字节写出且会话未被这次误用破坏 | `TemplateExceptionTest` |
| GWT-19 | P0-05、P0-07 | 隔离类加载模拟无法加载 `com.alibaba.excel.EasyExcel`（手法见 `docs/testing.md`） | 首次调用 `ExcelUtil.readAll`、`ExcelUtil.write`、`ExcelUtil.fillTemplate`、`ExcelUtil.read`、`ExcelUtil.writer`、`ExcelUtil.template` | 均抛 `ExcelException`，消息逐字 `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies`；异常类型不是 `NoClassDefFoundError`；写与模板入口 `out.size()==0`；调用方流未关闭 | `ExcelExceptionTest`、`TemplateExceptionTest` |
| GWT-20 | P0-05 | 行模型含无注解字段、`@ExcelColumn(value="订单号")`、`@ExcelColumn(index=0)`、`@ExcelIgnore`、`static` / `transient` 字段及对应样本 | 经 `ExcelUtil.readAll` 读入、经 `ExcelUtil.write` 写出并读回 | 默认全部当前类声明字段参与（不含父类，跳过 `static` / `transient`）；`@ExcelIgnore` 优先排除；`index>=0` 按列位置且优先于表头名；表头名严格相等、不折叠大小写、不做驼峰 / 下划线互转；负 `index` 视为未指定不报错；全字段被忽略时读返回空对象行、写仅表头 | `AnnotationMappingTest` |
| GWT-21 | P0-05 | 两字段 `index` 相同；表头出现同名两列；字段类型为内置清单外类型（读 / 写 / 模板填充）；字符串填入 `int` 字段；覆盖内置类型清单的往返样本 | 分别触发各路径（含经 `ExcelSession.fill` 与 `ExcelUtil.fillTemplate` 的模板填充） | 重复 index 抛 `excel: duplicated column index {index} on fields {f1} and {f2}`；重复表头抛 `excel: duplicated header "{header}" at column {col1} and {col2}`；不支持类型抛 `excel: unsupported field type {type} on field {field}`（写与模板填充同消息）；转换失败抛 `excel: convert failed at row {row}, column {col}, field {field}, type {type}, cause: {causeMsg}` 且保留 cause；内置类型往返一致（`char` / `Character` 与 `LocalTime` 写出统一转字符串） | `AnnotationMappingTest`、`TemplateExceptionTest`、门禁⑬ |
| GWT-22 | P0-05 | 流读写抛 `IOException`；批次回调抛 `IllegalStateException`；输出流 `finish()` 时 flush 失败；模板流读取抛 `IOException` | 分别触发各路径 | 均抛 `ExcelException` 且 `getCause()!=null`（为原异常）；消息逐字对齐 `docs/design.md` 异常语义表场景 5 / 6 / 13 / 22；不吞异常、不返回伪成功；回调异常后后续批次不再回调 | `ExcelExceptionTest`、`ExcelReadTest`、`ExcelWriteTest`、`TemplateExceptionTest` |
| GWT-23 | P0-05 | 5 个公共类型的源码与编译产物 | 检查公共方法声明与异常类型 | `ExcelException` 为 `RuntimeException` 子类，仅两个公共构造器；全部公共方法无 checked `throws` 子句；业务失败只抛 `ExcelException` | `PublicApiContractTest`、源码断言 |
| GWT-24 | P0-01、P0-02 | 模块源码 `src/main/java/cn/hg/aifei/excel/` | 枚举根包直接子 `.java` 文件；检查 `ExcelUtil` / `ExcelSession` 类修饰符、构造器与公共方法签名；扫描公共类型源码第三方 / 框架字面量 | 根包直接子 `.java` 精确 5 个，文件名集合精确等于 `ExcelUtil.java` / `ExcelSession.java` / `ExcelException.java` / `ExcelColumn.java` / `ExcelIgnore.java`，无额外公共类型；`ExcelUtil` 为 `public final`、1 个私有无参构造、不 implements `AutoCloseable`、11 个 `public static` 方法（`readAll` 1、`read` 2、`write` 2、`fillTemplate` 2、`writer` 2、`template` 2，其中 `writer` / `template` 共 4 个返回 `ExcelSession`）；`ExcelSession` 为 `public final implements AutoCloseable`、2 个私有构造、0 个公共构造、4 个公共方法（`write` / `fill` / `finish` / `close`），包级创建工厂与 `requireRows` / `fillValidated` 均非 public；`ExcelException` / `ExcelColumn` / `ExcelIgnore` 公共签名逐字符合本 PRD 与 `docs/design.md` 契约；5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量；公共签名无格式选择参数；`@ExcelColumn` 仅 `value` / `index`、`@ExcelIgnore` 无属性 | 门禁⑤⑥⑪、`PublicApiContractTest`、源码扫描 |
| GWT-25 | P0-02、P0-10 | 模块根目录、`target/classes` 与 `pom.xml` | 执行 `mvn test -Dtest=ArchitectureBoundaryTest`、契约测试、`javap -verbose` 抽查公共类与适配层类、`mvn dependency:tree` | `ArchitectureBoundaryTest` 14 例全绿，⑤ 断言根包精确 5 且集合为上述 5 个文件名，⑥ 断言 5 个公共类型零第三方 / 零框架字面量，⑫ 断言默认批大小 `1000` 字面量只出现在 `ExcelUtil.java`，其余断言均生效；`PublicApiContractTest` 11 例全绿（根包顶层 class 精确 5 个、`ExcelUtil` 11 个公共静态方法 + 私有无参构造 + 不 implements `AutoCloseable`、`ExcelSession` 4 个公共方法 + 2 个私有构造 + 0 个公共构造 + implements `AutoCloseable`、`ExcelException` 2 个公共构造）；全部主 JAR class major = 52；依赖树仅 `easyexcel:3.3.2`（`optional`）及其传递项 + `junit:4.13.2`（`test`），无 `cn.aifei` 依赖、无日志绑定实现、无 JDBC / 连接池 | 构建日志、`javap`、`dependency:tree` |
| GWT-26 | P0-08 | `aifei-excel-demo` 源码与页面、模块 `README.md`、仓库根 `README.md` | 构建 demo 并启动（端口 18150），访问 `/`、`/excel/demo/page`、上传解析与两种导出；检索读写门面类型引用 | demo 编译通过；页面 200、解析返回真实行数、导出体以 `PK` 起始；demo Java（`ExcelDemoService` 等）调用 `ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession`；demo `README.md`、`index.html`、`DemoAppConfig` 注释、`app-config.txt` 注释、模块 `README.md`、根 `README.md` 的 `aifei-excel` 段落均使用 `ExcelUtil` / `ExcelSession` 术语，不出现其它读写门面类型名称 | demo 构建与页面检查、文本扫描 |
| GWT-27 | P0-09 | 模块 `README.md`、`AGENTS.md`、`CHANGELOG.md`、`docs/prd.md`、`docs/design.md`、`docs/testing.md`、仓库根 `README.md` 的 `aifei-excel` 段落、`aifei-excel-demo/README.md` 与 demo 页面 / 配置注释 | 逐文件核对内容与术语 | 各文档只描述当前有效基线事实且互不矛盾；不含历史变更章节、过程记录 / 任务分解 / 文件归属 / 内部追踪编号、已失效或被覆盖条款与重复叙述；`CHANGELOG.md` 仅保留当前 `[1.0.0]` 未发布条目；公共 API、行为语义、异常消息、能力边界、构建 / 测试 / 门禁、关键实证结论与已知限制齐全；术语统一为 `ExcelUtil` / `ExcelSession`，不出现其它读写门面类型名称 | 文件内容检查 |
| GWT-28 | P0-10 | 模块根目录与完整测试集 | `mvn clean verify`；核对测试报告与 `docs/testing.md` | `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；测试类表、用例计数与 GWT 覆盖台账同 `docs/testing.md` 一致；GWT-01…GWT-27 每条至少对应一条已执行用例；模板导出、格式识别、注解映射、异常、流所有权、会话生命周期与契约 / 门禁用例全部通过 | 构建日志、测试报告、`docs/testing.md` |

## 5. 文档基线要求（P0-09 执行口径）

### 5.1 范围

| 文档 | 基线要求 |
| --- | --- |
| `aifei-excel/README.md` | 按「定位与场景 → 快速开始 → 常用用法 → 深入使用 → 高级使用 → 注意事项 → 参考」的使用者视角组织；一次性读、流式读、一次性写、模板一次填充均用 `ExcelUtil`，会话式追加写与多次模板填充用 `ExcelSession`；保留可选依赖警告、能力边界与 FAQ |
| `aifei-excel/AGENTS.md` | 公共面为精确 5 类型；门禁 ⑤⑥ 口径为 5、门禁 ⑫ 目标为 `ExcelUtil.java`；唯一定义点、行为契约、验证命令与「本期不做」按基线事实描述；术语统一 |
| `aifei-excel/CHANGELOG.md` | 只保留当前 `[1.0.0]` 未发布条目（版本与 pom 的 `1.0.0-SNAPSHOT` 对应）；按新增 / 能力与依赖口径 / 已知问题陈述当前基线能力，不含历史迭代记录 |
| `aifei-excel/docs/prd.md` | 即本文：当前有效需求基线，GWT 从 `GWT-01` 起连续编号 |
| `aifei-excel/docs/design.md` | 契约事实来源：公共 API 契约为 5 类型（`ExcelUtil` 11 个公共静态方法、`ExcelSession` 4 个公共方法的逐字签名，`ExcelException` 与两个注解）；门禁设计、包结构、类图 / 时序图、跨文件约定、验收标准与测试策略按基线描述；不含历史留痕、任务分解、文件归属、失效条款与内部追踪编号 |
| `aifei-excel/docs/testing.md` | 测试类表、计数、门禁断言、用例清单与 GWT 覆盖台账按 5 类型与基线 API 描述；不含过程记录 |
| 仓库根 `README.md` | `aifei-excel` 模块总览条目、功能段、依赖口径段使用 5 类型与 `ExcelUtil` / `ExcelSession` 术语，保留模板导出与格式口径 |
| `aifei-excel-demo/README.md` 与页面 / 配置注释 | 端点说明、页面文案、`DemoAppConfig` 与 `app-config.txt` 注释使用 `ExcelUtil` / `ExcelSession` 术语；其余演示说明与当前行为一致 |

### 5.2 不包含的内容

- 历史变更章节与按时间追加的需求 / 设计段落。
- 过程内容：任务分解、文件归属总表、实施顺序、执行方式、交付核验记录、测试实测过程记录、评审与确认过程。
- 已失效或被覆盖的条款、内部追踪编号、作废编号说明、已废弃类型或消息的引用。
- 重复叙述：同一事实在多处重复展开、多份文档各写一套口径、与现行实现不一致的描述。

### 5.3 保留内容

- 当前公共 API 契约与逐字签名（5 个公共类型、`ExcelUtil` 11 个公共静态方法与 `ExcelSession` 4 个公共方法签名、注解形状、异常构造器）。
- 行为语义与能力边界：读写入口语义、模板导出规则、格式识别与处理口径、流所有权、会话类型互斥与生命周期、线程模型、内存边界。
- 异常消息逐字口径与 cause 策略、三段错误分类，含场景 19 / 20 的 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)` 入口提示。
- 构建、测试与门禁：依赖口径、架构门禁断言、验证命令、Java 8 与 class major 52 约束。
- 关键实证结论与已知限制：EasyExcel 3.3.2 对 `.xls` 读取 / `.xls` 模板的实际行为、`forceNewRow=true` 下推、空列表不短路、`LocalTime` 字符串化、模板非流式内存模型、POI 4.1.2 安全公告与 `slf4j-api` 传递说明。可精简为事实表或要点，不保留过程编号。

### 5.4 一致性

- 所有文档术语统一为 `ExcelUtil`（唯一无状态静态入口，11 个公共静态方法）与 `ExcelSession`（有状态会话对象，4 个公共方法）。
- 同一事实以 `docs/design.md` 为契约事实来源，其余文档只给结论与指针，不各自展开。
- 文档中不出现其它读写门面类型名称；不出现互相矛盾的类型数量、方法签名、异常消息或测试计数。

## 6. 文档精简原则

- 基线文档只写**当前有效事实**，不写指向某次变更、某次评审或某次实测过程的叙述，也不写过程状态与角色署名。
- 不出现历史类型或已废弃类型名称；不保留无技术价值的内部追踪编号；保留的编号仅限本 PRD 的 P0 / GWT 编号与外部标准条款号。
- 表述中省略引用或编号时，保留其承载的技术事实并改为客观陈述，不留残句。
- 不臆造新业务规则；未在本 PRD 或 `docs/design.md` 定义的契约行为不得写入文档。

## 7. 非功能要求与硬约束

- **Java 8 双约束**：`source` / `target` = `1.8`；主 JAR 全部 class major = 52；禁用 `var` / `record` / `switch` 表达式 / text block / `sealed` / `instanceof` 模式匹配；禁用 `List.of` / `Map.of` / `Set.of` 等 Java 9+ 集合工厂与其它 Java 8 后 API。
- **零 DB / 零 Web 面 / 零框架引用 / 零日志绑定**：全模块禁 `import java.sql.`、`import io.undertow.`、`import cn.aifei.`、`import org.slf4j.`；pom 不声明日志绑定。
- **公共方法面固定**：`ExcelUtil` 11 个公共静态方法、`ExcelSession` 4 个公共方法；公共方法不声明 checked `throws`，公共签名无格式选择参数。
- **可选依赖语义**：不引 `com.alibaba:easyexcel:3.3.2` 时读写与模板导出完全不可用，首次调用抛可读 `ExcelException`（消息含坐标与版本），属「能力按需引入」而非功能降级。
- **架构门禁**：`ArchitectureBoundaryTest` 14 例，在模块根目录执行，不得为迁就错误用法放宽或绕过；新增例外须先改 `docs/design.md` 契约再改断言。
- **注释**：简体中文；5 个公共类型的每个公共方法写全 `@param` / `@return` / `@throws ExcelException`；只写最终事实，不写设计过程与内部追踪编号。
- **构建**：模块目录内 `mvn clean verify` 必须 0 failure / 0 error；demo 依赖模块 SNAPSHOT 时先在模块目录 `mvn -q -DskipTests clean install`。

## 8. 本期不做与假设

### 8.1 本期不做

| 项 | 边界 |
| --- | --- |
| 其它读写门面类型或别名 | 公共入口固定为 `ExcelUtil`（唯一无状态静态入口，11 个公共静态方法）与 `ExcelSession`（有状态会话对象，4 个公共方法）；不新增其它读写门面类型、兼容别名、桥接方法或 `@Deprecated` 转发层 |
| 新增 `.xls` 写出参数或格式选择参数 | 公共写 API 保持无格式参数；不新增 `.xls` 输出重载、写格式开关或格式选择入口 |
| 模块自定义格式探测 / 拦截 / 转换 | 不由模块识别格式并拒绝 `.xls`，不做 `.xls` → `.xlsx` 自动转换，不输出格式拒绝消息 |
| 改变模板导出能力边界 | 不补齐 `.xls` 模板填充，不新增模板单值变量 `{字段名}`、多列表区域、嵌套属性、表达式、低内存流式模板导出 |
| 改变依赖与版本 | 不新增依赖、不改依赖范围、不升级 EasyExcel / POI；版本保持 `1.0.0-SNAPSHOT` |
| 新增公共类型 | 根包精确 5 个，不新增其它公共类型；5 个公共类型的公共签名固定 |
| 其它能力边界 | 见 §1.3：CSV、公式 / 图片 / 富文本 / 批注 / 合并单元格 / 超链接 / 条件格式 / 数据验证、加密与宏模板、多 Sheet 高级编排、流式读回退、自定义转换器 SPI、JSR-303、provider / SPI / 多后端、配置键 / Plugin / 命名实例 |

### 8.2 假设

| 编号 | 假设 | 说明 |
| --- | --- | --- |
| A1 | 当前版本为未发布基线 | 版本为 `1.0.0-SNAPSHOT`、尚未正式发布；公共 API 以本 PRD 与 `docs/design.md` 的 5 类型基线为准，`CHANGELOG.md` 只保留 `[1.0.0]` 未发布条目 |
| A2 | 行为语义以契约文档为准 | `ExcelUtil.readAll` / `write` / `fillTemplate` 与 `ExcelSession` 会话方法的语义、参数校验顺序、异常消息（含方法名参数与场景 19 / 20 的入口名提示）、流所有权与会话生命周期以 `docs/design.md` 与 §4 为准 |
| A3 | 命名符合根命名约定 | `ExcelUtil` 为无状态工具类（`Util` 后缀：只提供 `public static` 方法、结果仅由入参决定、不依赖运行期装配、无装配期）；`ExcelSession` 为有生命周期的有状态会话对象（`Session` 后缀：`finish` / `close` 收尾、可 try-with-resources，类型互斥） |
| A4 | 测试类命名以 `docs/testing.md` 为准 | 一次性读 / 一次性写用例分别由 `ExcelUtilReadTest` / `ExcelUtilWriteTest` 承载，具体类名与用例数以 `docs/testing.md` 为准；GWT 覆盖关系不变 |
| A5 | 文档基线只陈述当前事实 | 文档精简不改变 `docs/design.md` 中已定档的 API 行为、异常消息与能力边界；API 契约以 5 类型基线为准 |
| A6 | demo 模板导出演示不在本期范围 | 本期 demo 只覆盖一次性读 / 写与流式读写演示；模板演示为 P1 |

### 8.3 待确认

无阻塞性待确认项。若后续需要提供 `.xls` 写出参数、保留旧入口兼容别名或新增模板导出能力，需另行提出需求并更新 `docs/design.md` 契约后再实施。
