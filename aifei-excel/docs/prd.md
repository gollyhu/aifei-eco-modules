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

- **模块形态**：库模块（SDK），不是业务应用工程：无 `AppConfig` / `Launcher` / `@Path` Service / 业务库表 / 数据层实现。
- **公共面**：根包 `cn.hg.aifei.excel` 公共类型精确 5 个（`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`）；`ExcelUtil` 为唯一无状态静态入口（11 个公共静态方法），`ExcelSession` 为有状态会话对象（4 个公共方法）；不保留旧入口类型名、兼容别名或转发层。逐字签名与修饰符以 `docs/design.md` §2 为准。
- **装配与扩展**：无 Plugin、无配置键、无 `aifei` 接入包、无命名实例注册表；无 provider / SPI / `META-INF/services`；无自定义转换器 SPI（`@ExcelColumn` 只有 `value` / `index`）；全部行为由方法入参显式传入。
- **依赖与内核**：pom 仅 `com.alibaba:easyexcel:3.3.2`（`optional`，唯一第三方内核）与 `junit:junit:4.13.2`（`test`）；零 `cn.aifei` 依赖、源码零 `cn.aifei.*` 引用；零日志绑定、零 DB、零 Web 面；`internal.easyexcel` 为非承诺实现层，唯一允许引用 EasyExcel / POI 的包，其类型不得出现在公共签名。
- **公共签名**：只出现 JDK 类型与本模块类型；零 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`；公共方法不声明 checked `throws`；无文件格式选择参数。
- **异常与流所有权**：全部失败统一为 `ExcelException`（`extends RuntimeException`），消息带定位信息并保留底层 `cause`；业务方只 `catch`、不 `new`；一律不关闭调用方传入的 `InputStream` / `OutputStream`（含模板输入流），`finish()` / `close()` 只 flush 并关闭内核 writer（消息口径见 `docs/design.md` §5）。
- **内核缺失**：未引入 `com.alibaba:easyexcel:3.3.2` 时，首次调用任一读写或模板导出 API 抛可读 `ExcelException`，禁止裸 `NoClassDefFoundError`。

### 1.3 能力边界

- **读写格式**：读入支持 `.xls` / `.xlsx`，由唯一内核 EasyExcel 3.3.2 按文件内容（签名）自动识别，不依赖文件名；公共写 API 无格式选择参数、不做格式拦截，默认产出由内核决定（当前 `.xlsx`，ZIP 签名 `PK` 起始），不承诺 `.xls` 写出；模块不前置判定格式、不做 `.xls` → `.xlsx` 自动转换、不输出模块自造的格式拒绝消息。
- **模板导出**：基于调用方模板与行模型列表，按 EasyExcel 列表占位符 `{.字段名}` 逐行填充；列表占位符按行模型字段名原样严格相等匹配，`@ExcelColumn.value` / `index` 不改变占位符名；固定 `forceNewRow=true` 下推列表下方固定区域；同会话多批追加、空列表合法、字段值 `null` 留空。
- **模板格式**：模板格式交 EasyExcel 3.3.2 处理：当前仅 `.xlsx` 模板可填充；`.xls` 模板交内核处理，创建会话时解析失败统一抛 `ExcelException`（场景 14，保留最内层 cause），不承诺填充；模块不做格式魔数 / ZIP 结构校验。
- **损坏 / 非法内容**：非工作簿字节（如纯文本）、空模板、截断或损坏内容统一抛 `ExcelException`（场景 14）并保留 cause；不返回半截数据、不静默跳过。
- **内存边界**：一次性全量读内存 `O(行数)`（仅小文件）；流式读内存 `O(batchSize)`，两参 `read` 默认批大小 `1000`；模板导出为对象模型、非流式，内存与模板及产出规模相关，不承诺 `O(batchSize)`，大数据量无模板导出仍用 `ExcelUtil.writer`。
- **本期不做**：CSV、公式 / 图片 / 图表 / 富文本 / 批注 / 合并单元格 / 超链接 / 条件格式 / 数据验证、加密与宏模板、模板单值变量 `{字段名}` 与多列表区域 / 表达式、多 Sheet 高级编排、流式读回退、自定义转换器 SPI / JSR-303、provider / SPI / 多后端 / 配置键 / Plugin / 命名实例、`.xls` 写出与格式选择参数（完整边界见 `docs/design.md` §1.3）。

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
| P2 / 本期不做 | 明确不承诺、实现时不得自行扩张的边界（见 §1.3） |

### 3.2 P0 需求

| 编号 | 需求 | 要求 | 验收 |
| --- | --- | --- | --- |
| P0-01 | 公共 API 基线 | 根包 `cn.hg.aifei.excel` 公共类型精确 5 个：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`。`ExcelUtil`（`public final`、私有无参构造、全 `static`、不 implements `AutoCloseable`）为唯一无状态静态入口，11 个公共静态方法覆盖一次性全量读（`readAll` 1 个）、流式读（`read` 2 个）、一次性写（`write` 2 个）、模板一次填充（`fillTemplate` 2 个）与创建会话（`writer` / `template` 各 2 个，返回 `ExcelSession`）；`ExcelSession`（`public final implements AutoCloseable`、0 个公共构造、包级创建工厂与包级校验成员）为有状态会话对象，4 个公共方法 `write` / `fill` / `finish` / `close`，writer 会话与模板会话按类型互斥；`ExcelException` 为唯一模块异常，`ExcelColumn` / `ExcelIgnore` 为字段注解。逐字签名、修饰符与包级成员口径以 `docs/design.md` §2 为准，本 PRD 不逐字重述；全部公共签名只出现 JDK 类型与本模块类型。 | GWT-01…GWT-06、GWT-24 |
| P0-02 | 根包公共面与门禁 | 根包 `cn.hg.aifei.excel` 公共类型基线为精确 5 个：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`；无其它公共类型。公共面、公共签名、默认批大小字面量与注解形状等门禁断言口径以 `docs/design.md` §6 为唯一定义点（本 PRD 不逐条列举）；`PublicApiContractTest` 按 5 类型基线断言根包顶层 class 数量与 `ExcelUtil` / `ExcelSession` / `ExcelException` 的形状与签名。 | GWT-24、GWT-25 |
| P0-03 | 一次性全量读语义 | `ExcelUtil.readAll(in, type)` 一次性返回全部数据行；无数据行返回非 null 空 `List`；内存 `O(行数)`，仅定位小文件；`.xls` / `.xlsx` 由内核自动识别；不关闭 `in`；参数校验顺序 `in` → `type`，`in` / `type` 为 null 时抛 `ExcelException`（校验顺序清单见 `docs/design.md` §2.1，逐字消息见 §5 场景 1）。 | GWT-01、GWT-02、GWT-06、GWT-15、GWT-16 |
| P0-04 | 一次性写与模板一次填充语义 | `ExcelUtil.write` 两个重载为「writer 会话 + 一批写 + `finish()`」语法糖，`rows` 为 null / 空时写表头后结束、不抛异常，`sheetName` 为空用默认名；`ExcelUtil.fillTemplate` 两个重载为「模板会话 + 一批填充 + `finish()`」语法糖，`sheetName` 为空填充模板第 0 个 Sheet、非空要求模板存在同名 Sheet；两者不关闭调用方流，默认产出 `.xlsx`。参数校验顺序与失败路径以 `docs/design.md` §2.1 / §2.2 为准，逐字消息对齐 §5（场景 1 / 19）。 | GWT-03…GWT-12、GWT-16 |
| P0-05 | 异常与消息口径 | 全部失败统一 `ExcelException`（无 checked `throws`），三段分类（参数 / IO / 解析转换）与 cause 政策逐字对齐 `docs/design.md` §5 的全部场景（场景 1–21，含新增场景 21：行模型无可用无参构造器时抛 `ExcelException`，无 cause）；错误消息中的方法名参数为 `readAll` / `write` / `fillTemplate`（会话方法为 `write` / `fill`）；场景 17 / 18 的消息提示入口为 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`，其余消息逐字不变；`ExcelErrors` 是消息唯一构造点，`excel: ` 前缀只允许出现在该类。 | GWT-06、GWT-10、GWT-13、GWT-14、GWT-18、GWT-20、GWT-21、GWT-22 |
| P0-06 | 流所有权与会话生命周期 | 所有读写与模板导出入口成功与失败路径均不关闭调用方流；`ExcelUtil.writer` / `ExcelUtil.template` 创建 `ExcelSession` 会话时不写 `out`；writer 会话首次 `write`（含空列表）写一次表头，同实例多次 `write` 追加同一 Sheet；模板会话可多次 `fill` 追加，不重写模板静态区；`finish()` / `close()` 幂等；已结束或填充失败终止后再操作抛 `ExcelException`；writer 会话与模板会话按类型互斥，互斥误用不改变会话状态；会话非线程安全，静态入口可并发（生命周期与失败终止语义见 `docs/design.md` §2.2 / §4.4 / §4.5，消息对齐 §5 场景 3 / 16 / 17 / 18）。 | GWT-08、GWT-16、GWT-17、GWT-18 |
| P0-07 | 模板导出与格式口径 | 模板导出符合 §1.3 能力边界：`.xlsx` 模板填充闭环、多批追加、空列表、字段 null 留空、占位符按字段名原样匹配、页脚下推；`.xls` 模板交内核处理并在创建会话阶段统一 `ExcelException`（场景 14，保留最内层 cause），不承诺填充；读入 `.xls` / `.xlsx` 由内核自动识别；写侧无格式参数、默认产出 `.xlsx`；损坏 / 非法模板统一 `ExcelException`（场景 14）且创建失败前 `out` 0 字节。 | GWT-11…GWT-15 |
| P0-08 | demo 与 README 与基线 API 一致 | `aifei-excel-demo` 的 Java 调用（`ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession` 等）、demo `README.md`、演示页面文案、`DemoAppConfig` 注释、`app-config.txt` 注释，以及模块 `README.md` 与仓库根 `README.md` 的 `aifei-excel` 段落，均按基线 API 描述并使用 `ExcelUtil` / `ExcelSession` 术语；不出现其它读写门面类型名称。 | GWT-26 |
| P0-09 | 文档基线 | 按 §5 的口径，模块文档、仓库根 README 的 `aifei-excel` 段落与 demo 文档 / 注释只包含当前有效基线事实：不含历史变更章节、过程记录、已失效条款、内部追踪编号与重复叙述；文档之间互不矛盾，术语统一为 `ExcelUtil` / `ExcelSession`。 | GWT-27 |
| P0-10 | 测试与构建与基线 API 一致 | 测试覆盖 `ExcelUtil` / `ExcelSession` 的读写与模板导出入口，以及模板、格式、异常、契约、门禁用例；测试类表、用例计数与 GWT 覆盖台账与 `docs/testing.md` 一致；模块根 `mvn clean verify` 0 failure / 0 error / 0 skipped；主 JAR 全部 class major = 52；依赖树与 `docs/design.md` §7 依赖清单一致（仅 `easyexcel:3.3.2`（`optional`）及其传递项 + `junit:4.13.2`（`test`））。 | GWT-25、GWT-28 |

### 3.3 P1（演进候选，不在本期交付）

| 编号 | 项 | 说明 |
| --- | --- | --- |
| P1-01 | 模板单值变量 `{字段名}` 填充 | 当前只承诺列表占位符 `{.字段名}` 填充 |
| P1-02 | 模板导出示例 | demo 增加模板上传 / 下载与模板导出演示；本期 demo 只覆盖一次性读 / 写与流式读写演示 |
| P1-03 | 父类字段映射 | 当前只扫描当前类声明字段，不含父类 |
| P1-04 | 自定义转换器 SPI | 当前仅内置常用类型，`@ExcelColumn` 不声明 `converterClass` |
| P1-05 | POI 4.1.2 安全公告处置 | 当前锁定 `easyexcel:3.3.2` / POI 4.1.2，升级与否由接入方决定 |

### 3.4 P2 / 本期不做

P2 即 §1.3 能力边界所列各项，不进入本期交付，实现时不得自行扩张。

## 4. P0 验收标准（Given / When / Then）

判定条件均为可机械验证项：可被单测、架构门禁、契约测试、`dependency:tree`、`javap` 或文件内容检查固定判定。异常消息逐字以 `docs/design.md` §5 异常语义表为唯一措辞来源（场景 1–21，含场景 21 行模型无可用无参构造器）；「验证通道」列给出承载测试类，用例清单见 `docs/testing.md`；样本一律在内存或 `target/` 现场生成，不提交二进制、不联网。

| GWT | 对应 P0 | Given（前置） | When（动作） | Then（可机械判定） | 验证通道 |
| --- | --- | --- | --- | --- | --- |
| GWT-01 | P0-01、P0-03 | 现场生成的 `.xlsx` 样本（12 行 `OrderRow`） | `ExcelUtil.readAll(in, OrderRow.class)` | 返回 12 行，顺序与逐字段值与样本一致；入参 `in` 未被关闭 | `ExcelUtilReadTest` |
| GWT-02 | P0-03 | 仅有表头的 0 数据行样本 | `ExcelUtil.readAll(in, OrderRow.class)` | 返回非 null 且 `size()==0` 的 `List`，不抛异常 | `ExcelUtilReadTest` |
| GWT-03 | P0-01、P0-04 | 12 行 `OrderRow` 与空 `ByteArrayOutputStream` | `ExcelUtil.write(out, OrderRow.class, rows)` 后用 `ExcelUtil.readAll` 读回 | 行数、顺序与逐字段值一致；输出字节以 `PK`（`50 4B 03 04`）起始；`out` 未被关闭 | `ExcelUtilWriteTest` |
| GWT-04 | P0-04 | 12 行 `OrderRow` 与空输出流 | `ExcelUtil.write(out, OrderRow.class, "订单", rows)` 后读回 | 行数与逐字段值一致；产出 Sheet 名为 `订单`（可由测试用内核读取验证）；`out` 未被关闭 | `ExcelUtilWriteTest` |
| GWT-05 | P0-04 | `rows` 为 `null`；另一次 `rows` 为空列表 | 分别调用 `ExcelUtil.write` 两个重载 | 均不抛异常；产出可读回且数据行 0、含表头行；`out` 未被关闭 | `ExcelUtilWriteTest` |
| GWT-06 | P0-03、P0-04、P0-05 | 必填入参逐项置 `null`（`in` / `type` / `out`） | 分别调用 `ExcelUtil.readAll`、`ExcelUtil.write` | 均抛 `ExcelException` 且无 cause；逐字消息对齐 `docs/design.md` §5 场景 1（方法名参数 `readAll` / `write`，参数名 `in` / `type` / `out`）；`out` 非 null 时 0 字节写出 | `ExcelUtilReadTest`、`ExcelUtilWriteTest`、门禁⑬ |
| GWT-07 | P0-04 | `.xlsx` 模板（静态表头 + `{.orderNo}` / `{.amount}` 占位符行）+ 3 条 `OrderRow` + 空 `out` | `ExcelUtil.fillTemplate(templateIn, out, OrderRow.class, rows)` | 不抛异常；输出以 `PK` 起始；读回 3 行且顺序 / 字段值一致；静态表头文本存在；模板流与 `out` 均未被关闭 | `TemplateExportTest` |
| GWT-08 | P0-04、P0-06 | 同一 `.xlsx` 模板 + 空 `out` | `ExcelUtil.template(templateIn, out, OrderRow.class)` 后立即查 `out.size()`；依次 `fill(batch1=2 条)` → `fill(batch2=3 条)` → `finish()` → `finish()` → `close()` → 再 `fill(1 条)` | 创建会话后 `out.size()==0`，返回对象运行时类型为 `ExcelSession`；读回 5 行且顺序为 `batch1` 全部后接 `batch2` 全部；静态表头不重复；重复 `finish()` / `close()` 不抛异常、不追加字节；结束后 `fill` 抛 `ExcelException`，消息对齐 `docs/design.md` §5 场景 16（无 cause） | `TemplateExportTest`、`TemplateExceptionTest` |
| GWT-09 | P0-04 | `.xlsx` 模板含 Sheet `订单`；另一模板不含 `缺失表`；空 `out` | 分别调用 `ExcelUtil.fillTemplate(..., "订单", rows)` 与 `ExcelUtil.fillTemplate(..., "缺失表", rows)` | 指定存在的 Sheet 导出成功并可读回；指定不存在的 Sheet 抛 `ExcelException`，消息对齐 `docs/design.md` §5 场景 15，`out.size()==0`，两流未关闭 | `TemplateExportTest`、`TemplateExceptionTest` |
| GWT-10 | P0-04、P0-05 | `templateIn` / `out` / `type` / `rows` 逐项置 `null`；列表 `[row, null, row]`；模板会话调用 `fill(null)` 与 `fill(含 null 元素列表)` | 分别调用 `ExcelUtil.fillTemplate` 与 `ExcelSession.fill` | 均抛 `ExcelException`（无 cause）；逐字消息对齐 `docs/design.md` §5 场景 1 / 19（方法名参数 `fillTemplate` / `fill`，含 null 元素下标）；非 null `out` 无字节写出；null 元素不被静默跳过 | `TemplateExceptionTest`、门禁⑬ |
| GWT-11 | P0-04、P0-07 | `.xlsx` 模板 + 空列表 `rows` | 分别经 `ExcelUtil.fillTemplate` 与 `ExcelUtil.template` + `fill(空列表)` + `finish()` | 均不抛异常；输出为合法 `.xlsx`；读回 0 数据行，模板静态内容仍在；模板流与 `out` 未关闭 | `TemplateExportTest` |
| GWT-12 | P0-07 | 行模型含普通字段 `orderNo` / `amount`、`@ExcelColumn(value="客户名", index=0)` 字段、`@ExcelIgnore` / `static` / `transient` 哨兵字段；模板表头 `客户名` / `orderNo` / `amount` 与占位符 `{.customerName}` / `{.orderNo}` / `{.amount}`；2 条数据，其中一条 `amount` 为 `null` | 填充 2 条 → `finish()` → 读回并扫描输出全部单元格文本 | 不抛异常；占位符按字段名原样匹配（`@ExcelColumn.value` / `index` 不改变占位符名）；两条记录字段值正确，`null` 对应单元格留空；三个排除字段的哨兵值不出现在输出任何单元格 | `TemplateExportTest` |
| GWT-13 | P0-05、P0-07 | 现场生成的真实 `.xls` 字节（OLE2 头 `D0 CF 11 E0`）作为模板流 + 空 `out` | 分别调用 `ExcelUtil.template` 与 `ExcelUtil.fillTemplate` | 均在创建会话阶段抛 `ExcelException`，消息逐字对齐 `docs/design.md` §5 场景 14，`getCause()` 为最内层原始异常（`OLE2NotOfficeXmlFileException`）；`out.size()==0`；模板流与 `out` 未关闭；源码与异常中无模块自造的 `.xls` 格式拒绝消息 | `TemplateExportTest`、`TemplateExceptionTest` |
| GWT-14 | P0-05、P0-07 | 非工作簿字节（如 `not an excel`）、0 字节空模板、截断 `.xlsx` 模板 + 空 `out` | 分别调用 `ExcelUtil.fillTemplate` | 均抛 `ExcelException`，消息逐字对齐 `docs/design.md` §5 场景 14，cause 为最内层原始异常（`NotOfficeXmlFileException` / `EmptyFileException` / `IOException`）；`out.size()==0`；两流未关闭；不泄漏裸 POI 异常 | `TemplateExceptionTest` |
| GWT-15 | P0-03、P0-07 | 现场生成的真实 `.xls` 样本（5 行）与 `.xlsx` 样本 | 分别经 `ExcelUtil.readAll`、`ExcelUtil.read` 两参与四参读取 | `.xls` 与 `.xlsx` 均读取成功，行数 / 顺序 / 逐字段值一致；两参默认 `batchSize=1000`，四参按指定批大小分批且末批不足兜底一次；模块不前置拒绝 `.xls`；入参流均未关闭 | `ExcelReadTest`、`AnnotationMappingTest` |
| GWT-16 | P0-03、P0-04、P0-06 | 可观测 `close()` 的 `InputStream` / `OutputStream` 包装（`close()` 置标记） | 分别完成读（`ExcelUtil.readAll` / `ExcelUtil.read`）、写（`ExcelUtil.write` / `ExcelUtil.writer` + `write` + `finish`）、模板导出（`ExcelUtil.fillTemplate` / `ExcelUtil.template` + `fill` + `finish`）的成功路径与失败路径 | 所有路径下调用方输入流与输出流的关闭标记均为 `false` | `ExcelReadTest`、`ExcelWriteTest`、`TemplateExportTest`、`TemplateExceptionTest` |
| GWT-17 | P0-06 | 空 `ByteArrayOutputStream` 与 1000 行 / 500 行两批数据 | `ExcelUtil.writer(out, OrderRow.class, "订单")` 后查 `out.size()`；`write(b1)` → `write(b2)` → `finish()` → 读回；另起会话 `finish()` 前不 `write` | 建会话后 `out.size()==0`，返回对象运行时类型为 `ExcelSession`；表头仅 1 次、数据 1500 行顺序一致；未 `write` 直接 `finish()` 产出仅含表头；已 `finish()` 后再 `write` 抛 `ExcelException`，消息对齐 `docs/design.md` §5 场景 3 | `ExcelWriteTest` |
| GWT-18 | P0-06 | 一个 writer 会话与一个模板会话（均为 `ExcelSession`） | writer 会话调用 `fill(rows)`；模板会话调用 `write(rows)` | 分别抛 `ExcelException`，消息对齐 `docs/design.md` §5 场景 17 / 18（消息提示入口 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`）；`out` 无字节写出且会话未被这次误用破坏 | `TemplateExceptionTest` |
| GWT-19 | P0-05、P0-07 | 隔离类加载模拟无法加载 `com.alibaba.excel.EasyExcel`（手法见 `docs/testing.md`） | 首次调用 `ExcelUtil.readAll`、`ExcelUtil.write`、`ExcelUtil.fillTemplate`、`ExcelUtil.read`、`ExcelUtil.writer`、`ExcelUtil.template` | 均抛 `ExcelException`，消息逐字对齐 `docs/design.md` §5 场景 12；异常类型不是 `NoClassDefFoundError`；写与模板入口 `out.size()==0`；调用方流未关闭 | `ExcelExceptionTest`、`TemplateExceptionTest` |
| GWT-20 | P0-05 | 行模型含无注解字段、`@ExcelColumn(value="订单号")`、`@ExcelColumn(index=0)`、`@ExcelIgnore`、`static` / `transient` 字段及对应样本 | 经 `ExcelUtil.readAll` 读入、经 `ExcelUtil.write` 写出并读回 | 默认全部当前类声明字段参与（不含父类，跳过 `static` / `transient`）；`@ExcelIgnore` 优先排除；`index>=0` 按列位置且优先于表头名；表头名严格相等、不折叠大小写、不做驼峰 / 下划线互转；负 `index` 视为未指定不报错；全字段被忽略时读返回空对象行、写仅表头 | `AnnotationMappingTest` |
| GWT-21 | P0-05 | 两字段 `index` 相同；表头出现同名两列；字段类型为内置清单外类型（读 / 写 / 模板填充）；字符串填入 `int` 字段；覆盖内置类型清单的往返样本 | 分别触发各路径（含经 `ExcelSession.fill` 与 `ExcelUtil.fillTemplate` 的模板填充） | 重复 index 抛场景 9；重复表头抛场景 8；不支持类型抛场景 10（写与模板填充同消息）；转换失败抛场景 7 且保留 cause（四类逐字消息对齐 `docs/design.md` §5）；内置类型往返一致（`char` / `Character` 与 `LocalTime` 写出统一转字符串） | `AnnotationMappingTest`、`TemplateExceptionTest`、门禁⑬ |
| GWT-22 | P0-05 | 流读写抛 `IOException`；批次回调抛 `IllegalStateException`；输出流 `finish()` 时 flush 失败；模板流读取抛 `IOException` | 分别触发各路径 | 均抛 `ExcelException` 且 `getCause()!=null`（为原异常）；消息逐字对齐 `docs/design.md` §5 场景 5 / 6 / 13 / 20（含 cause 政策）；不吞异常、不返回伪成功；回调异常后后续批次不再回调 | `ExcelExceptionTest`、`ExcelReadTest`、`ExcelWriteTest`、`TemplateExceptionTest` |
| GWT-23 | P0-05 | 5 个公共类型的源码与编译产物 | 检查公共方法声明与异常类型 | `ExcelException` 为 `RuntimeException` 子类，仅两个公共构造器；全部公共方法无 checked `throws` 子句；业务失败只抛 `ExcelException` | `PublicApiContractTest`、源码断言 |
| GWT-24 | P0-01、P0-02 | 模块源码 `src/main/java/cn/hg/aifei/excel/` | 枚举根包直接子 `.java` 文件；检查 `ExcelUtil` / `ExcelSession` 类修饰符、构造器与公共方法签名；扫描公共类型源码第三方 / 框架字面量 | 根包直接子 `.java` 精确 5 个，文件名集合精确等于 `ExcelUtil.java` / `ExcelSession.java` / `ExcelException.java` / `ExcelColumn.java` / `ExcelIgnore.java`，无额外公共类型；`ExcelUtil` 为 `public final`、1 个私有无参构造、不 implements `AutoCloseable`、11 个 `public static` 方法（`readAll` 1、`read` 2、`write` 2、`fillTemplate` 2、`writer` 2、`template` 2，其中 `writer` / `template` 共 4 个返回 `ExcelSession`）；`ExcelSession` 为 `public final implements AutoCloseable`、2 个私有构造、0 个公共构造、4 个公共方法（`write` / `fill` / `finish` / `close`），包级创建工厂与 `requireRows` / `fillValidated` 均非 public；`ExcelException` / `ExcelColumn` / `ExcelIgnore` 公共签名逐字符合本 PRD 与 `docs/design.md` 契约；5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量；公共签名无格式选择参数；`@ExcelColumn` 仅 `value` / `index`、`@ExcelIgnore` 无属性 | 门禁⑤⑥⑪、`PublicApiContractTest`、源码扫描 |
| GWT-25 | P0-02、P0-10 | 模块根目录、`target/classes` 与 `pom.xml` | 执行 `mvn test -Dtest=ArchitectureBoundaryTest`、契约测试、`javap -verbose` 抽查公共类与适配层类、`mvn dependency:tree` | `ArchitectureBoundaryTest` 14 例全绿且断言口径与 `docs/design.md` §6 逐条一致（不得放宽或绕过）；`PublicApiContractTest` 全绿，按 5 类型基线断言根包顶层 class 数量与 `ExcelUtil` / `ExcelSession` / `ExcelException` 的形状与签名（用例清单见 `docs/testing.md`）；全部主 JAR class major = 52；依赖树与 `docs/design.md` §7 依赖清单一致（无 `cn.aifei` 依赖、无日志绑定实现、无 JDBC / 连接池） | 构建日志、`javap`、`dependency:tree` |
| GWT-26 | P0-08 | `aifei-excel-demo` 源码与文档、模块 `README.md`、仓库根 `README.md` 的 `aifei-excel` 段落 | 检索 demo 源码中的库调用与各处文档 / 页面 / 配置注释术语（仅源码与文档核对，不启动 demo 端口） | demo Java（`ExcelDemoService` 等）调用 `ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession`；demo `README.md`、`index.html`、`DemoAppConfig` 注释、`app-config.txt` 注释、模块 `README.md`、根 `README.md` 的 `aifei-excel` 段落均使用 `ExcelUtil` / `ExcelSession` 术语，不出现其它读写门面类型名称 | 源码与文档文本扫描 |
| GWT-27 | P0-09 | 模块 `README.md`、`AGENTS.md`、`CHANGELOG.md`、`docs/prd.md`、`docs/design.md`、`docs/testing.md`、仓库根 `README.md` 的 `aifei-excel` 段落、`aifei-excel-demo/README.md` 与 demo 页面 / 配置注释 | 逐文件核对内容与术语 | 各文档只描述当前有效基线事实且互不矛盾；不含历史变更章节、过程记录 / 任务分解 / 文件归属 / 内部追踪编号、已失效或被覆盖条款与重复叙述；`CHANGELOG.md` 仅保留当前 `[1.0.0]` 未发布条目；公共 API、行为语义、异常消息、能力边界、构建 / 测试 / 门禁、关键实证结论与已知限制齐全；术语统一为 `ExcelUtil` / `ExcelSession`，不出现其它读写门面类型名称 | 文件内容检查 |
| GWT-28 | P0-10 | 模块根目录与完整测试集 | `mvn clean verify`；核对测试报告与 `docs/testing.md` | `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；测试类表、用例计数与 GWT 覆盖台账与 `docs/testing.md` 一致；GWT-01…GWT-27 每条均有承载用例；模板导出、格式识别、注解映射、异常、流所有权、会话生命周期与契约 / 门禁用例均被覆盖且判定无失败 | 构建日志、测试报告、`docs/testing.md` |

## 5. 文档基线要求（P0-09 执行口径）

- **基线口径**：各文档只写当前有效事实（当前版本 `1.0.0-SNAPSHOT`，尚未正式发布；`CHANGELOG.md` 仅保留当前 `[1.0.0]` 未发布条目），不写历史变更章节与按时间追加的段落、过程记录（任务分解、文件归属总表、实施顺序、执行方式、核验记录、评审过程）、已失效或被覆盖条款、内部追踪编号与重复叙述。
- **唯一契约源**：同一事实以 `docs/design.md` 为唯一定义点——公共 API 逐字签名与门禁断言口径见 §2 / §6、映射规则见 §3、异常消息逐字口径与 cause 政策（含场景 17 / 18 的 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)` 入口提示）见 §5、依赖与构建见 §7；测试类表、用例计数与 GWT 覆盖台账以 `docs/testing.md` 为准。其余文档只给结论与指针，不各自整套展开。
- **术语与一致性**：所有文档术语统一为 `ExcelUtil`（唯一无状态静态入口，11 个公共静态方法）与 `ExcelSession`（有状态会话对象，4 个公共方法）；不出现其它读写门面类型名称，不引用已废弃类型或消息；文档之间不出现互相矛盾的类型数量、方法签名、异常消息或测试计数。
- **跨文件要求**：模块 `README.md`、`AGENTS.md`、`CHANGELOG.md`、`docs/prd.md`、`docs/design.md`、`docs/testing.md`，以及仓库根 `README.md` 的 `aifei-excel` 段落与 `aifei-excel-demo` 的 README / 页面文案 / 配置注释，均按 5 类型基线描述，保留公共 API 与行为语义、能力边界、异常口径、构建 / 测试 / 门禁要求与已知限制（含 EasyExcel 3.3.2 对 `.xls` 读取与 `.xls` 模板的实际行为、模板非流式内存模型等）。

## 6. 文档精简原则

- 基线文档只写**当前有效事实**，不写指向某次变更、某次评审或某次实测过程的叙述，也不写过程状态与角色署名。
- 不出现历史类型或已废弃类型名称；不保留无技术价值的内部追踪编号；保留的编号仅限本 PRD 的 P0 / GWT 编号与外部标准条款号。
- 表述中省略引用或编号时，保留其承载的技术事实并改为客观陈述，不留残句。
- 不臆造新业务规则；未在本 PRD 或 `docs/design.md` 定义的契约行为不得写入文档。

## 7. 非功能要求与硬约束

- **Java 8 双约束**：`source` / `target` = `1.8`；主 JAR 全部 class major = 52；禁用 `var` / `record` / `switch` 表达式 / text block / `sealed` / `instanceof` 模式匹配与 Java 9+ 集合工厂等 Java 8 后语法 / API。
- **零 DB / 零 Web 面 / 零框架引用 / 零日志绑定**：全模块禁 `import java.sql.`、`import io.undertow.`、`import cn.aifei.`、`import org.slf4j.`；pom 不声明日志绑定。
- **公共方法面固定**：`ExcelUtil` 11 个公共静态方法、`ExcelSession` 4 个公共方法（逐字签名以 `docs/design.md` §2 为准）；公共方法不声明 checked `throws`，公共签名无格式选择参数。
- **可选依赖语义**：不引 `com.alibaba:easyexcel:3.3.2` 时读写与模板导出完全不可用，首次调用抛可读 `ExcelException`（场景 12），属「能力按需引入」而非功能降级。
- **架构门禁**：`ArchitectureBoundaryTest` 14 例，在模块根目录执行，断言口径以 `docs/design.md` §6 为准，不得为迁就错误用法放宽或绕过；新增例外须先改契约再改断言。
- **注释与构建**：注释简体中文，5 个公共类型的每个公共方法写全 `@param` / `@return` / `@throws ExcelException`，只写最终事实；模块目录内 `mvn clean verify` 必须 0 failure / 0 error / 0 skipped（验证命令、demo 依赖 SNAPSHOT 的前置安装与 class major 核对方式见 `docs/design.md` §7 与 `docs/testing.md`）。

## 8. 本期不做与假设

### 8.1 本期不做

本期不做项见 §1.3 能力边界（公共入口固定为 `ExcelUtil` / `ExcelSession`，不新增其它读写门面类型、兼容别名或转发层）。

### 8.2 假设

| 编号 | 假设 | 说明 |
| --- | --- | --- |
| A1 | 当前版本为未发布基线 | 版本为 `1.0.0-SNAPSHOT`、尚未正式发布；公共 API 以本 PRD 与 `docs/design.md` 的 5 类型基线为准，`CHANGELOG.md` 只保留 `[1.0.0]` 未发布条目 |
| A2 | 行为语义以契约文档为准 | `ExcelUtil.readAll` / `write` / `fillTemplate` 与 `ExcelSession` 会话方法的语义、参数校验顺序、异常消息（含方法名参数与场景 17 / 18 的入口名提示）、流所有权与会话生命周期以 `docs/design.md` 与 §4 为准 |
| A3 | 命名符合根命名约定 | `ExcelUtil` 为无状态工具类（`Util` 后缀：只提供 `public static` 方法、结果仅由入参决定、不依赖运行期装配、无装配期）；`ExcelSession` 为有生命周期的有状态会话对象（`Session` 后缀：`finish` / `close` 收尾、可 try-with-resources，类型互斥） |
| A4 | 测试类命名以 `docs/testing.md` 为准 | 一次性读 / 一次性写用例分别由 `ExcelUtilReadTest` / `ExcelUtilWriteTest` 承载，具体类名与用例数以 `docs/testing.md` 为准；GWT 覆盖关系不变 |
| A5 | 文档基线只陈述当前事实 | 文档基线要求不改变 `docs/design.md` 中的 API 行为、异常消息与能力边界；API 契约以 5 类型基线为准 |
| A6 | demo 模板导出演示不在本期范围 | 本期 demo 只覆盖一次性读 / 写与流式读写演示；模板演示为 P1 |

### 8.3 待确认

无阻塞性待确认项。若后续需要提供 `.xls` 写出参数、保留旧入口兼容别名或新增模板导出能力，需另行提出需求并更新 `docs/design.md` 契约后再实施。
