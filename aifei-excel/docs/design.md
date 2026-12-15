# aifei-excel 设计文档

本文是 `aifei-excel` 的设计事实来源：公共 API 签名、注解语义、流式内存边界、异常模型、架构门禁与验收标准（AC）以本文为准。面向使用者的用法见 `README.md`；面向开发代理的约束见模块 `AGENTS.md`；测试策略与用例清单见 `docs/testing.md`。

> `aifei-excel` 是 aifei 生态的库模块（SDK，可被应用依赖），只有「根包公共 API 精确 5 类型 + `internal/easyexcel` 非承诺适配层」，无 `AppConfig` / `Launcher` / `@Path` Service / 业务库表 / `Db+Row` / `Generator` / 服务拓扑 / 部署架构 / 数据层实现。模板导出通过扩展既有 `Excel` / `ExcelKit` 方法提供，**不新增根包公共类型**。
>
> **坐标**：`io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.excel`；**Java 8**（语法与 API 双约束，主 JAR class major = 52）；唯一第三方依赖 `com.alibaba:easyexcel:3.3.2`（`optional`）；模块不依赖 `aifei`，零 `cn.aifei.*` 引用。
> §5 的 5 个公共类型签名是公共契约的唯一依据，变更前必须先改本文。文中所有 EasyExcel / POI API 签名与模板填充行为均按 3.3.2 sources jar、字节码与最小运行实证核对。
>
> **格式口径**：文件格式识别与处理统一交唯一内核 EasyExcel 3.3.2 完成。模块不自行判定文件格式、不前置拒绝 `.xls`、不输出模块自造的格式拒绝消息。读入口（`Excel.read` 两参/四参、`ExcelKit.readAll`）按文件内容由 EasyExcel 自动识别 `.xls` / `.xlsx`；模板输入流由本模块读全量字节后交 EasyExcel（当前 3.3.2 按 OOXML 解析模板，`.xls` 模板由内核解析失败并统一收敛为 `ExcelException`，保留 cause）；公共写 API 无格式选择参数，默认产出由 EasyExcel 决定（当前为 `.xlsx`，ZIP 签名 `PK` 起始）。损坏 / 非法内容的失败仍统一为 `ExcelException` 并保留 cause。

---

## 1. 模块定位与边界

### 1.1 定位

aifei 生态有 `aifei-oss` 负责「文件往哪存」，但**缺 Excel 读写能力**：业务普遍各自裸用 POI / EasyExcel，注解映射、流式大文件、异常口径各写各的。本模块补齐**统一 Excel 读写门面**，一件一个落点：

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | **注解表头映射**：表头名 / 列序 / 排除字段，统一字段参与语义 | 注解 `ExcelColumn` / `ExcelIgnore` + `internal.easyexcel.RowMapper`（唯一映射定义点） |
| 2 | **一次性便捷读写**（小文件）：全量读成 `List`、列表一次写 | `ExcelKit`（§5.2） |
| 3 | **流式读写**（大文件）：分批读回调、同流多次追加写，内存 `O(batchSize)` | `Excel` 会话 + `internal.easyexcel.BatchReadListener` / `ExcelWriterAdapter`（§7.3 / §7.4） |
| 4 | **统一异常**：参数 / IO / 解析转换三段收敛，保留 cause | `ExcelException` + `internal.easyexcel.ExcelErrors`（唯一构造点） |
| 5 | **模板导出**：按 EasyExcel 3.3.2 占位符填充模板，多批追加、空列表/字段 null 语义明确；模板格式交 EasyExcel 实际能力处理 | `Excel.template` 会话 + `ExcelKit.fillTemplate` 一次入口 → `internal.easyexcel.ExcelTemplateAdapter`（含模板字节读取与会话实现） |
| 6 | **格式交 EasyExcel 自动识别**：读入口支持 `.xls` / `.xlsx` 自动识别；写侧无格式参数、默认产出由 EasyExcel 决定（当前 `.xlsx`）；损坏 / 非法内容统一 `ExcelException`（保留 cause） | `ExcelReaderAdapter`（关闭抑制包装 + 内核自动识别）+ `ExcelTemplateAdapter`（模板字节读取 + 内核解析） |

**与生态的关系**：

- **不依赖 `aifei-oss`**：本模块只认 `InputStream` / `OutputStream`，与存储解耦；「导入源 / 导出落盘」由使用方把 `aifei-oss` 的流传入本模块实现（规划文档 §6.3 的组合关系，非代码依赖）。
- **内核**：EasyExcel 3.3.2（`optional`），经 `internal/easyexcel` 适配层单点引用；POI 随 EasyExcel 传递，库模块源码不直接 import POI（封装在适配层）。
- **不记录日志**：失败即抛 `ExcelException`（携带定位信息与 cause），库模块全模块零 `cn.aifei.*` 引用（含 `cn.aifei.log.*`）。

### 1.2 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | **根包 `cn.hg.aifei.excel` 精确 5 个公共类型**：`Excel` / `ExcelKit` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`。**不得增删、不得改名**；模板导出能力扩展在既有 `Excel` / `ExcelKit` 方法上（§5），不新增根包公共类型；变更须先改本文 §5 并过设计决策 |
| 2 | **公共签名零第三方类型、零框架类型**：5 个公共类型的签名只出现 JDK 类型（`InputStream` / `OutputStream` / `Class` / `List` / `Consumer` / 基本类型 / `String`）+ 本模块类型；不出现 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`；无文件格式选择或输出格式参数 |
| 3 | **唯一第三方依赖 `easyexcel:3.3.2` 为 `optional`**（阻断传递）；模块不依赖 `aifei`（零 `cn.aifei.*` 引用）；`junit:4.13.2` 为 `test`；模板导出不新增依赖 |
| 4 | **无 provider / 无 SPI / 无 `META-INF/services`**；不设自定义转换器 SPI，仅用 EasyExcel 内置常用类型转换器 |
| 5 | `internal.easyexcel` 为非承诺实现层：可引用 EasyExcel / POI / `com.alibaba.*`；**不得**被公共面签名暴露 |
| 6 | 每类规则只有一个定义点（§7.2），实现类不得复制 |
| 7 | Java 8 语法与 API 双约束；主 JAR class major = 52 |

> 第 1、2、3、4、7 条由架构门禁 `ArchitectureBoundaryTest`（§9）强制，**不得放宽或绕过**。

### 1.3 本期不做清单（能力边界）

以下能力**明确不做**，写进 README「注意事项」与本文，实现时不得自行扩张：

| 不做项 | 边界说明 |
| --- | --- |
| **新增 `.xls` 写出能力 / 格式选择参数** | 公共写 API 保持现状（无格式参数）；不新增 `.xls` 输出格式参数、写格式开关或 `.xls` 写出重载；默认产出由 EasyExcel 决定（当前 `.xlsx`），不承诺 `.xls` 写出 |
| **模块自定义格式探测 / 拦截 / 转换** | 模块不自行识别格式并拒绝 `.xls`、不做 `.xls`→`.xlsx` 自动转换、不提供兼容开关、不设模块自定义格式门槛 |
| **`.xls` 模板填充补齐** | 模板格式以 EasyExcel 3.3.2 实际能力为上限：实测其模板输入流默认按 OOXML 解析（`.xls` 模板解析失败统一 `ExcelException`，场景 16）；模块不为其补齐格式识别或转换能力 |
| **CSV 读写** | 不暴露 CSV API；虽 EasyExcel 传递了 `commons-csv`，本模块不承诺 CSV 读写 |
| **模板单值变量填充 `{字段名}`** | 本期只承诺列表占位符 `{.字段名}` 填充；单值变量 `{字段名}` 不填充（集合填充时按 EasyExcel 行为被置空），列为 P1 候选 |
| **模板多列表区域 / 嵌套属性占位符 / 表达式** | 占位符语义以 EasyExcel 3.3.2 原生列表填充为上限；不支持嵌套路径（`{.a.b}` 不承诺）、多列表联动、表达式、大小写或下滑线转换、自定义占位符语法（模板占位符严格按字段名原样匹配，§6.6） |
| **公式 / 图片 / 图表 / 富文本 / 批注 / 合并单元格 / 超链接 / 条件格式 / 数据验证** | 常规只读写单元格标量值；模板只做占位符文本/值填充，不解析、不生成、不保证保留或扩展上述结构 |
| **模板低内存流式导出** | 模板填充基于 EasyExcel 对象模型：模板整体读入内存并构建工作簿，内存与模板及产出规模相关，不承诺 `O(batchSize)`；大文件无模板场景仍用 `Excel.writer` |
| **加密 / 密码保护 / 数字签名 / 宏（xlsm）模板** | 不处理受保护工作簿或宏模板；此类内容交内核处理，失败统一 `ExcelException`（保留 cause） |
| **自定义转换器 SPI** | 不声明 `converterClass` 属性、不注册对外 `Converter`；仅内置常用类型（§6.4）。理由见 §6.4 |
| **JSR-303 / Bean Validation** | 不做字段校验注解；值合法性由使用方在回调/写入前自行保证 |
| **provider / SPI / 多后端** | 只有 EasyExcel 一条实现路径，无后端切换、无 `ServiceLoader` |
| **独立配置 / Plugin / 命名实例** | 无 `excel.*` 配置键、无 Plugin、无多实例注册表 |
| **多 Sheet 高级编排** | 常规读写默认单 Sheet（读第 0 个 Sheet、写单 Sheet）；模板导出只填充**单个目标 Sheet**（默认模板第 0 个，或按可选 `sheetName` 指定），不做跨 Sheet 联动/公式重算 |
| **流式读的随机访问 / 回退** | 单向逐批读，回调后不可回退；不缓存历史批次 |

> **归类口径**：本表列出明确排除的边界；某项未列举不等于它属于本期范围。

---

## 4. 术语表

| 术语 | 含义 | 归属 |
| --- | --- | --- |
| **流式读 streaming read** | EasyExcel SAX 模式逐行解析，累积满 `batchSize` 行回调一次，回调后即释放该批引用 | `Excel#read` + `internal.easyexcel.BatchReadListener` |
| **流式写 streaming write** | 持有单个 writer 会话，多次 `write` 追加数据行，内存仅驻留当前批 | `Excel` writer 会话 + `ExcelWriterAdapter` |
| **一次性全量读 readAll** | 一次性把全部行读进 `List<T>` 返回；仅定位小文件 | `ExcelKit#readAll` |
| **批次 batch** | 流式读回调的单位 `List<T>`，长度 ≤ `batchSize`；最后一批可能不足 | `BatchReadListener` |
| **表头 header** | Excel 首行；按字段名原样匹配或 `@ExcelColumn.value` 匹配 | `internal.easyexcel.RowMapper` |
| **列序 index** | `@ExcelColumn.index`，0 起；≥0 时按列位置定位（优先于表头名） | `ExcelColumn` + `RowMapper` |
| **字段元数据 FieldMeta** | 适配层内部值对象：字段名 / 表头名 / 列序 / 是否忽略 / Java 类型 | `internal.easyexcel.FieldMeta` |
| **三段错误** | 参数错误（入参非法）/ IO 错误（流读写失败）/ 解析转换错误（类型或表头不匹配） | `ExcelException` + `ExcelErrors` |
| **适配层 adapter** | `internal.easyexcel` 包，唯一允许引用 EasyExcel / POI 的层；非承诺 API | `internal.easyexcel.*` |
| **流所有权 stream ownership** | 入参流的开关职责；本模块一律不关闭调用方传入的 `InputStream` / `OutputStream`（含模板流） | 公共 API javadoc 契约 |
| **模板导出 / 模板填充 template fill** | 以调用方提供的模板（含 EasyExcel 占位符 `{.字段名}`）为版式，把行模型列表逐行填入目标 Sheet 并导出；模板格式交 EasyExcel 实际能力处理 | `Excel.template` / `ExcelKit.fillTemplate` + `ExcelTemplateAdapter` |
| **模板会话 template session** | `Excel.template(...)` 返回的有状态会话：多次 `fill(rows)` 追加、`finish()`/`close()` 收尾；与普通 writer 会话由 `Excel` 实例状态区分 | `Excel` + `ExcelTemplateAdapter` |
| **占位符 placeholder** | 模板单元格中的 EasyExcel 填充标记：列表占位符 `{.字段名}`（逐元素展开为多行）、单值变量 `{字段名}`（本期不承诺）；`字段名` 与模型字段名原样严格相等 | `RowMapper#templateValues` |
| **模板读取与解析 template read / parse** | 模块把模板流全部字节读入内存（读取失败场景 22，不关闭模板流），再交 EasyExcel 解析并构建工作簿（解析 / 构建失败场景 16，保留最内层 cause）；模块不做格式魔数校验、不区分 `.xls` / `.xlsx` | `ExcelTemplateAdapter#readTemplateBytes` + `ExcelErrors.invalidTemplate` |
| **关闭抑制包装 non-closing wrapper** | 读路径传给 EasyExcel 的包装流：`close()` 为空操作，防止内核（`.xls` 路径的 POI 构造）关闭调用方 `InputStream` | `ExcelReaderAdapter` 内部类 |

---

## 5. 公共 API 契约（根包精确 5 类型）

根包 `cn.hg.aifei.excel` **精确 5 个公共类型**，为本节与门禁 `EXPECTED_ROOT_TYPES`（§9）的**唯一事实来源**。逐字签名如下（`static` 与否、返回类型、泛型、异常声明均不得改动）。所有公共方法均**不声明 `throws` 子句**（`ExcelException` 为 `RuntimeException`），但 javadoc **必须**写全 `@param` / `@return` / `@throws ExcelException`。

> **模板导出的公共面定档**：不新增根包公共类型（门禁 ⑤ 仍为精确 5 个）。模板导出采用「`Excel` 新增独立命名的静态工厂 `template(...)` 返回模板会话 + 实例方法 `fill(rows)`；`ExcelKit` 新增一次性便捷入口 `fillTemplate(...)`」。`template` 与普通 `writer` 语义分离，`fill` 与 `write` 按会话类型互斥；错误组合抛 `ExcelException`（§7.5 场景 19/20）。

### 5.1 `Excel`（流式门面，`final`；静态读 + writer 会话 + 模板填充会话）

```java
public final class Excel implements AutoCloseable {

    private Excel(OutputStream out, Class<?> type, String sheetName);
    private Excel(InputStream templateIn, OutputStream out, Class<?> type, String sheetName);

    // ---- 静态：流式读（分批回调；xls / xlsx 由内核自动识别）----
    public static <T> void read(InputStream in, Class<T> type, Consumer<List<T>> batchConsumer);
    public static <T> void read(InputStream in, Class<T> type, int batchSize, Consumer<List<T>> batchConsumer);

    // ---- 静态：创建 writer 会话 ----
    public static <T> Excel writer(OutputStream out, Class<T> type);
    public static <T> Excel writer(OutputStream out, Class<T> type, String sheetName);

    // ---- 静态：创建模板填充会话（模板格式交内核处理）----
    public static <T> Excel template(InputStream templateIn, OutputStream out, Class<T> type);
    public static <T> Excel template(InputStream templateIn, OutputStream out, Class<T> type, String sheetName);

    // ---- 实例：writer 会话追加写 ----
    public <T> void write(List<T> rows);

    // ---- 实例：模板会话填充 ----
    public <T> void fill(List<T> rows);

    public void finish();          // 幂等：flush + 关闭底层 writer，不关闭 out；两种会话通用
    public void close();           // 等价 finish，便于 try-with-resources（implements AutoCloseable）
}
```

契约要点：

| 方法 | 契约 | 失败 |
| --- | --- | --- |
| `read(in,type,consumer)` | 默认 `batchSize=1000`；等价于 `read(in,type,1000,consumer)`；按文件内容由 EasyExcel 自动识别 `.xls` / `.xlsx`（不依赖文件名） | 参数非法 / IO / 解析转换失败 / 依赖缺失 → `ExcelException`；不关闭 `in` |
| `read(in,type,batchSize,consumer)` | SAX 逐行读（`.xls` / `.xlsx` 由 EasyExcel 按内容自动识别，读入口不前置判定格式、不前置拒绝）；累积满 `batchSize` 行回调 `batchConsumer` 一次，末批不足亦回调一次；**0 数据行（仅表头 / 空 Sheet）不回调空批**（§7.3）；**读完或异常后 `batchConsumer` 持有的批引用不再被复用**；读过程**不关闭 `in`**（以关闭抑制包装交内核） | 参数非法（顺序 `in`→`type`→`consumer`→`batchSize`）、`batchSize<=0`、`in/type/consumer` 为 null → 参数错；读取 / 识别失败或损坏、截断内容 → 包装为 `ExcelException`（保留 cause，场景 6）；回调内抛异常 → 包装为 `ExcelException`（cause=原异常）并中止读 |
| `writer(out,type[,sheetName])` | 创建 writer 会话；`sheetName` 为空时用默认 Sheet 名（唯一定义点 `ExcelWriterAdapter.DEFAULT_SHEET_NAME`）；**不写 `out`** 直到首次 `write`；不指定文件输出格式，默认产出由 EasyExcel 决定（当前 3.3.2 为 `.xlsx`，`PK` 起始） | 参数非法（顺序 `out`→`type`）→ `ExcelException`；依赖缺失 → 场景 12 |
| `template(templateIn,out,type[,sheetName])` | 创建模板填充会话：读取 `templateIn` 全部字节（读取失败 → 场景 22，不关闭模板流），交 EasyExcel 解析并构建工作簿（解析 / 构建失败 → 场景 16，保留最内层 cause；模块不做格式魔数校验、不因 `.xls` 内容自造拒绝消息）；`sheetName` 为空/null 时填充模板第 0 个 Sheet，非空按名称定位模板 Sheet（不存在 → 场景 17）；**创建会话不写 `out`**；**不关闭 `templateIn` / `out`**；模板内容按字节整体读入内存；`RowMapper.build(type)` 校验重复 index（场景 9） | 参数 null（顺序 `templateIn`→`out`→`type`；场景 1，method=`template`）；依赖缺失（场景 12）；模板解析 / 构建失败（场景 16，保留 cause）；模板流读取失败（场景 22，保留 cause）；Sheet 不存在（场景 17）；重复 index（场景 9）；均保证创建会话期间 `out` 0 字节写出 |
| `write(rows)`（实例） | **仅 writer 会话**：向同一会话追加一批数据行；可多次调用，行按调用顺序追加；`rows` 为 null/空时**只保证表头、不写数据行**（首次 `write` 写一次表头；表头已写则本次调用无实际写入；均不抛异常）；**不关闭 `out`**；不提供输出格式参数（默认产出由 EasyExcel 决定，当前 `.xlsx`） | 模板会话调用 → 场景 20；会话已 `finish()` 后再写 → 场景 3（会话已关闭）；转换失败 → `ExcelException` |
| `fill(rows)`（实例） | **仅模板会话**：把行模型列表按序填充到模板列表占位符，后一批接在前一批之后，不重写模板静态区/不重复表头；空列表合法（不新增数据行，仍交由 EasyExcel 处理模板占位行，输出可被读回 0 数据行）；`rows` 为 null → 场景 1（method=`fill`）；含 null 元素 → 场景 21（不静默跳过）；字段值为 null 留空；占位符按字段名原样匹配（§6.6）；映射/类型规则复用 `RowMapper`；**不关闭 `out`** | writer 会话调用 → 场景 19；会话已 `finish()` 后 → 场景 18；参数 null / 含 null 元素 → 场景 1/21；字段类型不支持（场景 10）、重复 index（场景 9）、fill 期运行时异常（场景 6，cause 保留）；fill 失败后会话终止（后续 `fill` → 场景 18、`finish()` 不再写出数据） |
| `finish()` / `close()` | 两种会话通用：writer 会话写表头（若尚未写）+ flush + 关闭底层 writer；模板会话 flush + 关闭底层 writer（未 `fill` 直接 `finish` 输出模板原样，占位符字面保留，不抛异常）；**幂等**（重复调用无副作用）；**不关闭 `out`**；成功产出由 EasyExcel 决定（当前 3.3.2 为 `.xlsx`，`PK` 起始；writer 会话与有效 xlsx 模板会话均如此） | flush/close 底层失败 → `ExcelException`（场景 13，cause 保留） |

- **命名依据**：`Excel` 是**流式会话对象**（名词，`final` + 私有构造 + 静态工厂），承载读门面、writer 会话与模板填充会话；非典型 `Util`/`Kit`，按冻结名登记。`template` 与 `writer` 分别命名以避免普通平铺写与模板填充语义混淆；`fill` 与 `write` 按会话类型互斥。
- **参数校验顺序**（可测）：
  - `Excel.template`：`templateIn` → `out` → `type`（null 检查，场景 1）→ 依赖探测（场景 12）→ `RowMapper.build(type)`（场景 9）→ 模板字节读取（场景 22）→ EasyExcel 解析 / 构建工作簿（场景 16）→ 目标 Sheet 解析（场景 17）。
  - `Excel.fill`：会话类型（writer 会话 → 场景 19）→ 会话已结束（场景 18）→ `rows` 非 null（场景 1，name=`rows`）→ 无 null 元素（场景 21，method=`fill`）。
  - `Excel.write`：会话类型（模板会话 → 场景 20）→ 会话已结束（场景 3）→ 既有 writer 逻辑。
  - `Excel.read`：`in` → `type` → `consumer` → `batchSize`（既有顺序）→ 依赖探测 → `RowMapper.build` → `ExcelReaderAdapter`（关闭抑制包装 + EasyExcel 自动识别解析；读取 / 识别失败场景 6）。
  - `ExcelKit.fillTemplate`：`templateIn` → `out` → `type` → `rows` 非 null（场景 1，method=`fillTemplate`）→ `rows` 无 null 元素（场景 21，method=`fillTemplate`）→ 转 `Excel.template` 会话 → `fill` → `finish`。
- **线程安全**：静态 `read` 无共享状态，可并发调用；writer 会话与模板会话均**非线程安全**（单线程使用，javadoc 声明）；不同会话互不干扰。
- **类型安全**：`writer` / `template` 的 `<T>` 仅用于编译期约束会话用途，实际行类型校验在 `write` / `fill` 时按 `Class<?>` 反射完成，不产生公共泛型泄漏。
- **SheetName 可选口径**：writer 会话的空 `sheetName` 使用默认名 `"Sheet1"`；模板会话的空 `sheetName` 使用**模板第 0 个 Sheet**（不创建新 Sheet），非空则要求模板中存在同名 Sheet，否则场景 17。

### 5.2 `ExcelKit`（一次性便捷门面，`final` + 私有构造 + 全 `static`）

```java
public final class ExcelKit {

    private ExcelKit() {
    }

    public static <T> List<T> readAll(InputStream in, Class<T> type);
    public static <T> void write(OutputStream out, Class<T> type, List<T> rows);
    public static <T> void write(OutputStream out, Class<T> type, String sheetName, List<T> rows);
    public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type, List<T> rows);
    public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type, String sheetName, List<T> rows);
}
```

契约要点：

| 方法 | 契约 | 失败 |
| --- | --- | --- |
| `readAll(in,type)` | **一次性全量读**，返回全部行（含表头映射后的对象）；**仅定位小文件**，javadoc 与 README 必须注明「内存 `O(行数)`，大文件请用 `Excel.read` 分批」；`.xls` / `.xlsx` 由 EasyExcel 自动识别；不关闭 `in`；无数据行返回空 `List`（非 null） | 参数非法（`in`→`type`）/ 读取识别失败 / IO / 解析转换失败 → `ExcelException`（保留 cause） |
| `write(out,type,rows)` / `write(out,type,sheetName,rows)` | **列表一次写**：内部创建 writer 会话、写一批、`finish()`；`sheetName` 重载同 `Excel.writer`；不关闭 `out`；不提供输出格式参数，默认产出由 EasyExcel 决定（当前 `.xlsx`） | 参数非法（`out`→`type`）/ IO / 转换失败 → `ExcelException` |
| `fillTemplate(templateIn,out,type,rows)` / `fillTemplate(templateIn,out,type,sheetName,rows)` | **模板一次填充导出**：等价于「`Excel.template(templateIn,out,type[,sheetName])` + `fill(rows)` + `finish()`」的语法糖；`rows` 为 null 抛场景 1、含 null 元素抛场景 21（method=`fillTemplate`）；`rows` 为空列表合法（导出可读回 0 数据行、模板静态内容保留）；`sheetName` 口径同 `Excel.template`；不关闭 `templateIn` / `out`；模板格式交 EasyExcel 处理（当前 3.3.2 对模板输入流按 OOXML 解析，非有效模板 / `.xls` 模板由内核失败 → 场景 16，保留 cause）；模板字节读取失败 → 场景 22；创建会话失败前不向 `out` 写字节 | 参数非法（顺序 `templateIn`→`out`→`type`→`rows`，含 null 元素）/ 模板解析与读取（场景 16/22）/ Sheet 不存在（场景 17）/ 映射与转换（场景 9/10）/ IO（场景 6/13）/ 依赖缺失（场景 12）→ `ExcelException` |

- **命名依据**：全静态便捷门面，操作有生命周期的 reader/writer/模板会话（Kit 语义），但无 Plugin 装配期、随取随用——与 `aifei-trace` 的 `TraceKit` 同类，登记为命名例外。**与 `aifei-http` 的 `HttpKit`「未装配即失败」是两种门面形态，README 须说明「ExcelKit 无需装配、任何时刻可调用」。**
- **空结果语义**：`readAll` 无数据行时返回**空 `List`**（非 null）；`write` 的 `rows` 为 null/空时写表头后结束（不抛异常）；`fillTemplate` / `fill` 的 `rows` 为 null 抛异常、空列表合法。
- **参数顺序说明**：`fillTemplate` 以 `templateIn` → `out` → `type` → `[sheetName]` → `rows` 排列，与模板「读模板 → 写输出」的数据流方向一致；`sheetName` 位置与 `write` 重载保持一致（在 `rows` 之前）。

### 5.3 `ExcelException`（唯一模块异常）

```java
public final class ExcelException extends RuntimeException {

    public ExcelException(String message);

    public ExcelException(String message, Throwable cause);
}
```

javadoc **必须显著声明**（原文照写）：

> 本异常**由模块内部抛出**，业务方只 `catch`、**不要** `new`。构造器为 `public` 是因为唯一构造点 `internal.easyexcel.ExcelErrors` 与公共类型不同包（Java 包私有语义所限），并非对外构造入口。消息必然携带定位信息（参数名 / 行号 / 列名 / 文件路径语义），并保留底层 cause。

- 覆盖三段全部失败（§7.5）：参数错误 / IO 错误 / 解析转换错误。
- **消息逐字对齐** §7.5 表，全部由 `ExcelErrors` 构造；测试按表逐字断言。
- 不复用 `IllegalArgumentException` / `IllegalStateException` 表达上述语义；`RuntimeException` 语义下公共方法不写 `throws`。

### 5.4 `ExcelColumn`（字段注解，`@Retention(RUNTIME)` `@Target(FIELD)`）

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ExcelColumn {

    String value() default "";   // 表头名；为空时用字段名原样匹配

    int index() default -1;      // 列序（0 起）；>=0 时按列位置定位，优先于 value
}
```

- 属性定义与匹配规则见 §6.2 / §6.3；**不声明 `converterClass`**。
- 两个属性都取缺省时，字段仍参与（默认全部字段参与），按字段名原样匹配表头。

### 5.5 `ExcelIgnore`（字段注解，`@Retention(RUNTIME)` `@Target(FIELD)`）

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ExcelIgnore {
}
```

- 标注字段在**读与写两侧都完全排除**（不参与表头映射、不参与列序、不出现在导出列）。

### 5.6 公共面计数口径（供门禁复用）

「根包公共类型」= `src/main/java/cn/hg/aifei/excel/` 目录**直接子级 `.java` 文件**（不含子包）：

`Excel.java` / `ExcelKit.java` / `ExcelException.java` / `ExcelColumn.java` / `ExcelIgnore.java` —— **精确 5 个**（模板导出不新增根包类型，方法扩展在 `Excel` / `ExcelKit` 内）。

`internal/easyexcel/` 子包不计数（非承诺 API），但其类型**不得**出现在根包公共签名中。`Exception` 的 `public` 构造器不增加顶层类型计数（同一文件）。

### 5.7 命名依据汇总

| 类型 | 形态 | 命名依据（根 `AGENTS.md` 命名约定 + 本设计决策） |
| --- | --- | --- |
| `Excel` | `public final` + 私有构造 + 静态工厂 + 实例会话方法 | 流式会话对象（名词）；命名例外登记；`writer` / `template` 静态工厂区分普通写会话与模板填充会话，`write` / `fill` 实例方法按会话类型互斥 |
| `ExcelKit` | `public final` + 私有构造 + 全 `static` | 一次性便捷门面（Kit 语义，无 Plugin 装配期——命名例外）；`write` 普通一次写，`fillTemplate` 模板一次填充导出 |
| `ExcelException` | `public final extends RuntimeException` | 模块唯一异常；`public` 构造器（唯一构造点在异包 `internal`） |
| `ExcelColumn` / `ExcelIgnore` | `@interface` | 注解类型，不适用 Util/Kit 判定 |

---

## 6. 注解定义与表头映射规则

### 6.1 字段参与规则（唯一定义点：`internal.easyexcel.RowMapper`）

对一个 POJO 类 `T` 的全部字段（含父类字段？**不含**——本期只扫当前类声明字段，见 §6.5）：

1. **标注 `@ExcelIgnore`** → 排除（读写两侧均跳过），即使同时标注了 `@ExcelColumn`（`@ExcelIgnore` 优先）。
2. **未标注任何注解** → 参与，表头名 = **字段名原样**。
3. **标注 `@ExcelColumn`**：
   - `value` 非空 → 表头名 = `value`；
   - `index >= 0` → 列位置 = `index`，定位**优先于**表头名；
   - 两者都缺省 → 退化为规则 2（字段名原样匹配）。

### 6.2 表头名匹配（读）

- 读首行为表头；对每个字段按「`index>=0` 优先按列位置取；否则按表头名原样匹配（`value` 非空取 `value`，否则取字段名）」定位单元格列。
- 表头名严格相等匹配（`String.equals`），**不做大小写折叠、不做驼峰/下划线互转**。
- 未匹配到任何字段的表头列 → 忽略（不报错）；匹配不到表头列的字段 → 该字段保持 Java 默认值（读时该列为 null/0）。
- 重复表头名（两列同名）→ 解析转换错误（§7.5 场景 8）。

### 6.3 列序与写表头

- 有 `index>=0` 的字段：写到第 `index` 列（0 起），按 `index` 升序排列。
- 无 `index` 的字段：按字段声明顺序，填入未被 `index` 占用的列（从 0 起找空位）。
- 表头行由各参与字段的表头名（§6.1 / §6.2）写入首行。
- 两个字段 `index` 相同 → 参数错误（构建 `RowMapper` 时抛 `ExcelException`，§7.5 场景 9）。

### 6.4 内置类型转换器（仅内置，无 SPI）

读写的单元格 ↔ Java 类型转换由 **EasyExcel 内置 `Converter`** 承担，本模块不注册自定义转换器。内置支持类型（javadoc / README 列出，作为公共契约）：

| Java 类型 | 说明 |
| --- | --- |
| `String` | 原样字符串 |
| `int` / `Integer` / `long` / `Long` / `double` / `Double` / `float` / `Float` / `short` / `Short` / `byte` / `Byte` | 数值类型，EasyExcel `NumberConverter` |
| `boolean` / `Boolean` | 布尔，`BooleanConverter` |
| `BigDecimal` / `BigInteger` | 高精度数值 |
| `java.util.Date` | 日期，`DateNumberConverter` |
| `java.time.LocalDate` / `LocalDateTime` / `LocalTime` | Java 8 日期时间；`LocalDate` / `LocalDateTime` 由 EasyExcel JSR-310 转换器处理；**`LocalTime` 在 EasyExcel 3.3.2 无写出转换器**（实证：普通写与模板填充均抛 `ExcelWriteDataConvertException: Can not find 'Converter' support class LocalTime`），由 `RowMapper` 在写出/填充前置步骤转为 ISO 字符串（`LocalTime#toString`），读侧 `RowMapper` 按 `LocalTime.parse` 还原，往返一致 |
| `char` / `Character` | 单字符 |

- 字段类型不在上表（如自定义 POJO / 枚举 / `Map` / `List` 字段）→ 读时该列解析转换错误（§7.5 场景 7）；写时视为参数错误（§7.5 场景 10）。
- 值无法转换为目标类型（如字符串填 `int` 字段且非数字）→ 解析转换错误（§7.5 场景 7），消息含行号与列名/字段名。
- **写出侧值转换（`RowMapper#toCellValue`）**：`char` / `Character` → 单字符 `String`；`LocalTime` → ISO 字符串（补 EasyExcel 3.3.2 无 `LocalTime` 写出转换器）；其余内置类型原对象或 `null`。常规写与模板填充共用该转换，保持两处行为一致。

### 6.5 本期类型扫描边界

- 只扫描 `T` **当前类声明的字段**（不含父类继承字段）；`static` / `transient` 字段一律跳过。
- 字段可为 `private`：适配层通过 `setAccessible(true)` 读写（Java 8 可行，无模块系统限制）。
- 无字段参与（全部 `@ExcelIgnore` 或无字段）→ 读返回空对象列表结构、写仅表头，具体见 §7.5 场景 11。

### 6.6 模板填充映射规则（与常规映射同源，唯一定义点：`RowMapper#templateValues`）

模板导出不新设第二套映射：字段扫描、`@ExcelIgnore` 排除、`static`/`transient` 跳过、重复 `index` 校验、内置类型校验与 §6.1 / §6.4 / §6.5 完全相同（均来自 `RowMapper.build` 的同一 `FieldMeta` 列表）。

| 规则 | 口径 |
| --- | --- |
| 占位符语法 | 沿用 EasyExcel 3.3.2：列表占位符 `{.字段名}` 逐元素展开、每元素一行；单值变量 `{字段名}` 本期不填充（P1 候选；集合填充时 EasyExcel 会将其置空，不承诺保留） |
| 占位符名 | = 字段名原样（`FieldMeta.name()`），与模板占位符严格相等（`String.equals`）；**`@ExcelColumn.value`（表头名）与 `@ExcelColumn.index`（列序）不改变模板占位符名与定位**；不折叠大小写、不做驼峰/下划线互转、不支持嵌套路径/表达式 |
| 行数据形态 | 每个模型对象经 `RowMapper#templateValues` 转为 `Map<String, Object>`（`LinkedHashMap`）：key = 字段名，value = 字段值经 `toCellValue` 转换后的对象或 `null`；不含被排除字段、不含父类字段 |
| 字段值为 `null` | 映射保留 `null` 值；EasyExcel 填充时该单元格留空，不抛异常 |
| 列表元素为 `null` | 公共入口（`fill` / `fillTemplate`）前置校验抛场景 21；不依赖 EasyExcel（实证：EasyExcel 原生会静默跳过 `null` 元素） |
| 字段类型不支持（§6.4 清单外） | 在 `templateValues` 转换该行时抛场景 10，消息与写侧逐字一致（`excel: unsupported field type {type} on field {field}`） |
| 重复 `index` | `RowMapper.build(type)` 抛场景 9，消息与写侧逐字一致 |
| 模板未出现的模型字段 | 不输出、不报错 |
| 模板中未匹配的占位符 | 按 EasyExcel 行为置空（不报错）；不额外扫描或校验模板占位符清单 |
| 空列表 | 仍调用 EasyExcel `fill` 处理模板（清理占位行），不新增数据行；输出为合法 Excel 文件（当前内核默认 `.xlsx`），静态内容保留，读回 0 数据行（§7.6 实证） |

> 模板格式实证：xlsx 模板正常填充并默认产出 xlsx；xls 模板在 EasyExcel 3.3.2 默认 OOXML 模板解析路径下解析失败（场景 16，保留 cause）。详见 §7.6。

---

## 7. 内部结构、内核适配层与流式实现方案

### 7.1 包结构与依赖方向

```text
cn.hg.aifei.excel                    根包：5 公共类型（读门面 / 便捷门面 / 异常 / 2 注解），零第三方、零框架类型
cn.hg.aifei.excel.internal.easyexcel 适配层（非承诺 API）：唯一允许 import com.alibaba.* / org.apache.poi.* / org.slf4j.*
                                     （模板导出：ExcelTemplateAdapter 模板字节读取与模板会话）

依赖方向（门禁 ①②③ 强制）：
  根包                    ──→ 纯 JDK（java.io / java.util / java.util.function）+ 本模块 internal.easyexcel
  internal.easyexcel      ──→ EasyExcel / POI / JDK；不得引用 cn.aifei.*
  禁止：根包 import com.alibaba.* / org.apache.poi.* / cn.aifei.*；
        任何库模块 .java import io.undertow.* / java.sql.*（demo 例外由 demo 自身约束）；
        任何 .java import org.slf4j.*（库模块零日志绑定）
```

- 无 `aifei` 接入包、无 Plugin、无 `internal` 其它子包——只有 `internal.easyexcel` 一个实现包（§1.2）。模板导出新增类型全部落在 `internal.easyexcel`，根包只扩展 `Excel` / `ExcelKit` 方法。
- 根包门面通过**静态调用 / 会话实例**转入适配层；适配层类型不出现在任何公共签名。

### 7.2 各类型职责（★ 后为该规则的唯一定义点）

| 类型 | 包 | 职责 |
| --- | --- | --- |
| `Excel` | 根 | 流式门面：静态 `read` / `writer` / `template` + 会话方法 `write` / `fill` / `finish` / `close`；★ 流所有权契约与 `batchSize` 默认值常量的对外暴露点；★ 会话类型（writer vs template）互斥判定与参数校验顺序入口 |
| `ExcelKit` | 根 | 一次性便捷门面：`readAll` / `write` / `fillTemplate`；★ 「小文件」内存边界与模板非流式内存边界 javadoc 声明点 |
| `ExcelException` | 根 | 模块唯一异常类型（构造器 `public`，唯一构造点在 `ExcelErrors`） |
| `ExcelColumn` / `ExcelIgnore` | 根 | 注解定义；属性默认值（`""` / `-1`）唯一定义点 |
| `ExcelTemplateAdapter` | internal | ★ 模板会话实现：★ 模板字节读取（`readTemplateBytes(InputStream)`，IO 失败场景 22、不关闭模板流）、`withTemplate` 装配（不指定 `excelType`、`autoCloseStream(false)`）、Sheet 定位、`fill(rows)` 转换与 EasyExcel 填充（固定 `forceNewRow=true`）、多批追加、`finish()` 幂等与失败终止；模板解析 / 构建失败统一场景 16（保留最内层 cause）；唯一持有模板 `ExcelWriter` 的类型 |
| `ExcelWriterAdapter` | internal | ★ writer 会话实现：`DEFAULT_SHEET_NAME`、表头写入时机、多次 `write` 累积、`finish()` 收尾；唯一持有普通 writer `ExcelWriter` 的类型；不指定 `excelType`（默认产出由 EasyExcel 决定，当前 `.xlsx`）、`autoCloseStream(false)` |
| `ExcelReaderAdapter` | internal | ★ 流式/全量读的 EasyExcel 装配点（`EasyExcelFactory.read(...)` builder 配置唯一落点）；★ 读路径关闭抑制包装（不关闭调用方流，兼容内核 `.xls` 路径关闭入参流）；`.xls` / `.xlsx` 由内核按内容自动识别；读失败包装场景 6 |
| `BatchReadListener<T>` | internal | ★ 分批回调实现：累积满 `batchSize` 触发 `Consumer.accept`、末批兜底回调、回调异常包装；唯一 `invoke` 实现 |
| `RowMapper<T>` | internal | ★ 字段参与 / 表头名 / 列序 / 类型校验的**唯一定义点**（§6 全部规则）；构建 `FieldMeta` 列表、按列定位字段、单元格值 → 字段赋值；写侧值转换 `toCellValue`（含 `char`/`LocalTime`）；模板行转换 `templateValues(row)` → `Map<字段名, 值>`（§6.6） |
| `FieldMeta` | internal | 字段元数据值对象：`name` / `header` / `index` / `javaType` / `Field` 引用（内部，非公共） |
| `ExcelErrors` | internal | ★ `ExcelException` 唯一构造点 + ★ 全部异常消息措辞唯一定义点（§7.5 逐字，含模板读取 / 解析消息；不含 `.xls` 格式拒绝消息）；★ EasyExcel 缺失探测包装点 |
| `ExcelDeps` | internal | ★ EasyExcel 可选依赖探测唯一定义点（唯一 `Class.forName` 点）：`requireEasyExcel()`，缺失即抛可读 `ExcelException` |

### 7.3 流式读实现与内存边界

```text
Excel.read(in, type, batchSize, consumer)
  → 参数校验（in → type → consumer → batchSize，场景 1/2）
  → ExcelDeps.requireEasyExcel()                  // 依赖探测（场景 12）
  → RowMapper.build(type)                          // 一次性构建字段映射（场景 9 校验）
  → ExcelReaderAdapter.stream(in, rowMapper, batchSize, consumer)
      → new NonClosingInputStream(in)             // 关闭抑制：close() 空操作，不关闭调用方流
      → EasyExcelFactory.read(nonClosing)
          .headRowNumber(0).autoCloseStream(false)
          .registerReadListener(new BatchReadListener<>(rowMapper, batchSize, consumer))
          .sheet(0).doRead()                      // EasyExcel 按内容自动识别 xls / xlsx
``````

- **内存边界**：`BatchReadListener` 内部只持有**当前一批**（`ArrayList<T>`，上限 `batchSize`）。每读到一行：经 `RowMapper` 映射为 `T` 加入当前批；`size == batchSize` 时调用 `consumer.accept(batch)`，**随后 `batch = new ArrayList<>(batchSize)` 丢弃旧引用**。故峰值内存 `O(batchSize × 单对象大小)`，与文件总行数无关。末批不足 `batchSize` 在 `doAfterAllAnalysed` 中兜底回调一次。
- **0 数据行不回调空批**：`BatchReadListener.doAfterAllAnalysed` 只在 `headerResolved && !currentBatch.isEmpty()` 时 `deliver()`，故「仅表头」与「连表头都没有」的文件 `batchConsumer` 一次也不被调用，**绝不回调空批**（消费方无需判 `batch.isEmpty()`）。所依赖的 EasyExcel 行为：解析结束必调用一次 `doAfterAllAnalysed`（0 行亦然）（表头文件 `invoke=1` / `doAfterAllAnalysed=1`，空 Sheet `invoke=0` / `doAfterAllAnalysed=1`）。
- **`batchSize` 默认 1000**（`Excel.read` 两参重载内固定常量 1000；四参重载用调用方值），`<=0` 抛参数错误。
- **回调异常**：`consumer.accept` 抛任何异常 → 立即包装 `ExcelException`（cause=原异常，场景 5）并中止读；不吞异常、不继续下一批。
- **不缓存历史批**：回调后本模块不再持有该批引用；若 `consumer` 需要留存，由使用方自行复制。
- **格式自动识别与流所有权**：读入口不前置判定格式、不主动拒绝 `.xls`。EasyExcel `ExcelTypeEnum.valueOf(ReadWorkbook)` 按输入流前 8 字节魔数识别 `.xlsx`（`PK`）与 `.xls`（OLE2），其它内容回落 CSV（读侧不再额外拦截）。输入流不支持 `mark` 时 EasyExcel 自行包一层 `BufferedInputStream`，故非 mark 流同样可读。实证（EasyExcel 3.3.2）：`.xls` 路径的 `POIFSFileSystem(InputStream)` 构造会无条件关闭传入流（`autoCloseStream(false)` 也不能阻止），因此 `ExcelReaderAdapter` 以私有 `NonClosingInputStream`（`FilterInputStream` 子类、`close()` 为空操作）包装调用方 `in` 后再交内核；`.xls` / `.xlsx`、mark / 非 mark 流读完后调用方 `in` 均保持未关闭。读取 / 识别期 `IOException`（内核会先包成 `ExcelCommonException`）由适配层经 `findIoCause` 还原原始 `IOException` 包装为场景 6；损坏 / 截断内容解析失败同样包装为场景 6（保留 cause），不泄漏裸内核异常。`ExcelKit.readAll` 复用 `ExcelReaderAdapter.stream`，自动获得同样自动识别与流所有权。
- **`readAll` 不做分批**：`ExcelKit.readAll` 走同一 `RowMapper`，但 listener 把所有行累积进一个 `List` 返回——内存 `O(行数)`，故 javadoc / README 强标注「仅小文件」。

### 7.4 流式写实现与同流多次追加

```text
Excel.writer(out, type[, sheetName])               // 创建会话（不写 out）
  → ExcelDeps.requireEasyExcel()
  → RowMapper.build(type)
  → new ExcelWriterAdapter(out, rowMapper, sheetName)   // 内部：EasyExcelFactory.write(out).autoCloseStream(false).build()
      （不指定 excelType；此时不写表头，标记 headerWritten=false）

session.write(rows)                                // 可多次调用
  → if (!headerWritten) adapter.writeHeader()      // 首次 write 时写表头行
  → adapter.appendRows(rows)                       // 逐行按 RowMapper 列序写单元格
  → （内存仅驻留 rows 当前一批；EasyExcel 内部流式写出）

session.finish() / close()                         // 幂等
  → adapter.finish()                               // writer.finish()（flush + 关闭底层 writer）
  → 不关闭 out；writerClosed=true；后续 write 抛场景 3
```

- **同流多次追加**：同一 `Excel` 会话实例可多次 `write`，行按调用顺序追加到同一 Sheet；会话内部只持有一个 `ExcelWriter`，不重复构建、不重复写表头。
- **默认产出格式**：`ExcelWriterAdapter` 构建 builder 时不指定 `excelType`，仅 `.autoCloseStream(false)`；默认产出由 EasyExcel 决定（3.3.2 对仅 `OutputStream` 的写路径恒选 `XLSX`，实证成功写出字节以 ZIP 本地文件头 `50 4B 03 04`（`PK`）起始、可被读回）。公共 API 不提供格式选择参数，写路径不做格式拦截、不新增 `.xls` 输出参数，不承诺 `.xls` 写出。
- **写表头时机**：首次 `write`（含空 `rows`：`rows` 为 null/空也触发写表头后结束）时写一次表头，`finish()` 前若从未 `write` 则 `finish()` 补写表头（保证导出文件有表头）。
- **`ExcelKit.write`**：分步调用 `Excel.writer(out,type[,sheetName])` → `write(rows)` → `finish()`（各步返回 `void`，不链式），一次写入；不关闭 `out`。
- **内存边界**：仅驻留调用方传入的当前 `rows`（一次性列表）与 `RowMapper` 元数据；写出由 EasyExcel 流式完成，与总行数无关。

### 7.5 异常语义表（全部失败路径，无遗漏）

消息**逐字**由 `ExcelErrors` 构造；`{...}` 为占位拼接值。三段分类：**参**=参数/输入格式错误 / **IO**=IO 错误 / **析**=解析转换错误。模板导出与 `.xls` 拒绝新增消息一律由 `ExcelErrors` 唯一构造（门禁 ⑬）。

| # | 段 | 场景 | 行为 | 消息（逐字，唯一措辞来源） |
| --- | --- | --- | --- | --- |
| 1 | 参 | `Excel.read` / `writer` / `template` / `fill` / `ExcelKit.readAll` / `write` / `fillTemplate` 的必填入参为 null | 拒绝 | `excel: {method} argument {name} must not be null`（`method` 取公共方法名 `read`/`writer`/`template`/`fill`/`readAll`/`write`/`fillTemplate`；模板入口参数名 `templateIn`/`out`/`type`/`rows`） |
| 2 | 参 | `batchSize <= 0` | 拒绝 | `excel: batchSize must be positive, but was: {n}` |
| 3 | 参 | writer 会话已 `finish()` 后再 `write` | 拒绝 | `excel: writer session already finished, create a new writer` |
| 4 | 参 | `@ExcelColumn.index < 0` 缺省之外出现负数显式值 | 该字段按 `value`/字段名处理（index<0 视为未指定） | 无（非错误） |
| 5 | 析 | `batchConsumer.accept` 抛异常 | 包装中止读 | `excel: batch consumer failed at batch {index}, cause: {causeMsg}`（cause=原异常） |
| 6 | IO | 读 / 写底层流抛 `IOException` 或内核解析期运行时异常：读内容损坏 / 截断 / 识别失败；模板填充（`fill`）期内核运行时异常（除本模块已抛 `ExcelException` 外）；其余读写期异常 | 包装 | `excel: io error during {read/write}, cause: {causeMsg}`（cause=原异常；读取 / 识别失败优先还原原始 `IOException` 作 cause；模板创建期的解析 / 构建失败归场景 16） |
| 7 | 析 | 单元格值无法转换为字段类型 | 拒绝该行（包装中止整次操作） | `excel: convert failed at row {row}, column {col}, field {field}, type {type}, cause: {causeMsg}` |
| 8 | 析 | 表头重复名 | 拒绝 | `excel: duplicated header "{header}" at column {col1} and {col2}` |
| 9 | 参 | 两个字段 `index` 相同（常规读写与模板导出共用 `RowMapper.build`） | 构建 RowMapper 时拒绝 | `excel: duplicated column index {index} on fields {f1} and {f2}` |
| 10 | 参 | 字段类型不支持（写侧与模板填充共用 §6.4 清单） | 拒绝 | `excel: unsupported field type {type} on field {field}` |
| 11 | 参 | 类无可用字段（全 `ExcelIgnore` / 无字段） | 读返回空对象行、写仅表头（**不抛异常**） | 无（非错误，javadoc / README 说明） |
| 12 | 参 | EasyExcel 可选依赖缺失（首次加载适配层；含模板导出任一公共入口） | 包装为可读异常，禁止裸 `NoClassDefFoundError`；不向 `out` 写字节 | `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies` |
| 13 | IO | writer / 模板会话 `finish()` / `close()` 底层 flush 或写输出失败 | 包装 | `excel: io error during finish, cause: {causeMsg}`（cause=原异常） |
| 14 | — | （已撤销，不再使用）原「读入口或模板入口收到 `.xls` 内容即拒绝」：格式识别与处理已交还 EasyExcel，模块不前置拒绝、不输出该消息 | 不再拒绝 | 无（消息工厂 `ExcelErrors.xlsNotSupported()` 已删除，源码 / 异常 / 输出均不再出现该旧消息） |
| 15 | — | （已撤销，并入场景 16）原「模块前置校验模板为 `.xlsx` 结构（ZIP 本地头 / 必需条目）」：模块不再做格式魔数或 ZIP 结构校验 | 不再校验 | 无（`ExcelErrors.invalidTemplate` 不再有无 cause 分支） |
| 16 | 析 | 模板内容无法被 EasyExcel 解析或构建工作簿：非 Excel 字节、空模板、截断 / 损坏的 xlsx、`.xls` 模板在默认 OOXML 模板解析路径下失败等 | 创建模板会话 / 一次入口时拒绝（在 `out` 写字节前）；不关闭模板流与输出流；保留 cause | `excel: template is not a valid excel file, cause: {causeMsg}`（cause=最内层原始异常，如 POI `NotOfficeXmlFileException` / `OLE2NotOfficeXmlFileException`、`EmptyFileException`、`IOException`） |
| 17 | 参 | 模板会话/一次入口指定了非空 `sheetName`，但模板中不存在该名称的 Sheet | 创建会话时拒绝，`out` 0 字节 | `excel: template sheet "{sheetName}" not found` |
| 18 | 参 | 模板会话已 `finish()`（或 fill 失败终止）后再 `fill` | 拒绝 | `excel: template session already finished, create a new template session` |
| 19 | 参 | 对 `Excel.writer(...)` 创建的 writer 会话调用 `fill` | 拒绝 | `excel: fill requires a template session created by Excel.template(...)` |
| 20 | 参 | 对 `Excel.template(...)` 创建的模板会话调用 `write` | 拒绝 | `excel: write requires a writer session created by Excel.writer(...)` |
| 21 | 参 | `fill` / `fillTemplate` 的 `rows` 列表含 `null` 元素 | 拒绝（不静默跳过，不向 `out` 写该次数据） | `excel: {method} argument rows must not contain null element at index {index}`（`method`=`fill` 或 `fillTemplate`） |
| 22 | IO | 模板 `InputStream` 前缀/全量读取抛 `IOException`（或读取期运行时异常） | 包装；不关闭模板流；`out` 0 字节 | `excel: io error during template read, cause: {causeMsg}`（cause=原异常） |

- **不降级**：任何失败都抛 `ExcelException`，不返回半截数据、不静默跳过错误行/空元素、不吞 cause；模板读取 / 解析失败不向 `out` 写字节。
- **cause 保留**：场景 5/6/7/13/16/22 必须 `new ExcelException(msg, cause)`，其余为 `new ExcelException(msg)`。场景 16 的 cause 取最内层原始异常（如 POI `NotOfficeXmlFileException` / `OLE2NotOfficeXmlFileException` / `EmptyFileException`、`IOException`），避免只保留 `ExcelGenerateException` 外壳；消息不再含 `.xlsx` 限定。
- **模板失败顺序**：先读模板全部字节（读取失败 → 场景 22，保留原始 IO / 运行时 cause），再交 EasyExcel 解析构建工作簿（失败 → 场景 16，保留最内层 cause），最后定位指定 Sheet（不存在 → 场景 17）。三步都在创建会话阶段完成，`out` 保持 0 字节（`ExcelWriter` 构建期不写 `out`，仅 `finish()` 写）。
- **旧格式拒绝消息**：上一轮 `.xls` 拒绝消息及其工厂 `ExcelErrors.xlsNotSupported()` 已删除；源码、异常与输出均不再出现任何模块自造的 `.xls` / 「仅支持 `.xlsx`」拒绝消息。场景编号 1–13、16–22 保持稳定（14、15 撤销留号）。
- **依赖探测**：`ExcelDeps.requireEasyExcel()` 是**唯一** `Class.forName` 点（门禁 ⑩），用 `Class.forName("com.alibaba.excel.EasyExcel", false, loader)` 不初始化；缺失即场景 12。模板导出复用同一探测点，不新增探测。

### 7.6 模板导出实现、校验与语义

```text
Excel.template(templateIn, out, type[, sheetName]) / ExcelKit.fillTemplate(...)
  → 参数校验（§5 顺序）
  → ExcelDeps.requireEasyExcel()                   // 场景 12
  → RowMapper.build(type)                          // 场景 9
  → ExcelTemplateAdapter.readTemplateBytes(templateIn)   // 读全量字节；IO / 运行时失败 → 场景 22；不关闭 templateIn
  → new ExcelTemplateAdapter(bytes, out, mapper, sheetName)
      EasyExcelFactory.write(out).autoCloseStream(false)           // 不指定 excelType
          .withTemplate(new ByteArrayInputStream(bytes)).build()   // 解析 / 构建失败 → 场景 16
      sheet = sheetName 为空 ? writerSheet(0) : (校验模板存在该 Sheet → 否则场景 17; writerSheet(sheetName))
      FillConfig = forceNewRow(true)（direction 默认 VERTICAL、autoStyle 默认 true）
  // 创建会话期间不向 out 写任何字节

session.fill(rows)
  → Excel 门面：会话类型、已结束、rows 非 null、无 null 元素（§5 顺序）
  → ExcelTemplateAdapter.fill(rows)
      each row: mapper.templateValues(row) → Map<字段名, 值>     // 场景 10
      writer.fill(listOfMaps, fillConfig, sheet)                 // 空列表也调用
      异常：本模块 ExcelException 原样抛出并终止会话；其它 RuntimeException → 场景 6(write, cause) 并终止会话

session.finish() / close()
  → ExcelTemplateAdapter.finish(): writer.finish()（写入 out；不关闭 out；幂等）
      失败 → 场景 13；finally closed=true
```

- **模板字节读取（`ExcelTemplateAdapter.readTemplateBytes(InputStream)`，唯一定义点）**：以 Java 8 手写循环逐块读取全量字节（不用 Java 9 `readAllBytes`）；读取期 `IOException` 或运行时异常 → 场景 22（保留原始 cause，不关闭 `templateIn`，不依赖 `mark`）。模块不预判格式、不做魔数 / ZIP 结构校验，读完的字节直接交 EasyExcel `withTemplate(new ByteArrayInputStream(bytes))`。上一轮的 `ExcelFormatDetector` 已删除（本次增量不再有该类）。
- **模板格式交内核（实证，EasyExcel 3.3.2）**：`withTemplate(InputStream)` 不会按模板内容自动识别格式 —— `WriteWorkbookHolder` 在 `excelType == null` 时仅按 file / templateFile 名判断，而 `withTemplate(InputStream)` 无文件名，故恒选 `XLSX`（`SXSSFWorkbook`）。实测矩阵（真实 `.xls` / `.xlsx` 模板 × 三种 `excelType`）：
  - `.xlsx` 模板 + 不指定 `excelType`：构建成功、`out` 0 字节；填充成功，产出 `.xlsx`（`PK` 起始）且可读回；模板流与 `out` 均未关闭。
  - `.xlsx` 模板 + `excelType(XLS)`：`build()` 失败（`ExcelGenerateException: Create workbook failure` ← POI `OfficeXmlFileException`）。
  - `.xls` 模板 + 不指定 `excelType`（本模块实现）：`build()` 失败（`ExcelGenerateException: Create workbook failure` ← POI `OLE2NotOfficeXmlFileException`），`out` 0 字节，模板流未关闭→ 统一场景 16（保留最内层 cause）。
  - `.xls` 模板 + `excelType(XLS)`：唯一能成功填充 `.xls` 模板的方式（产出 `.xls`，OLE2 头）。
  - 结论：若要支持 `.xls` 模板就必须由模块按魔数自行判定模板格式并显式指定 `excelType(XLS)`，同时把产出格式锁为 `.xls`，与 PRD R2-02「格式交内核、模块不做格式硬判断」与 R2-03「默认产出 `.xlsx`」冲突。故定档：**模块不指定 `excelType`，`.xls` 模板交内核处理，失败统一场景 16（保留 cause），不为 `.xls` 模板补齐能力**（与 PRD A2-2 / Q2-2 一致）。
- **非法 / 损坏模板的失败时序（实证，不指定 `excelType`、`autoCloseStream(false)`）**：以下均在**创建模板会话时**（`ExcelFactory.write(...).withTemplate(...).build()` 阶段）失败，`out` 保持 0 字节，模板流与 `out` 均未被关闭，经 `ExcelErrors.invalidTemplate(e)` 收敛为场景 16（cause=最内层原始异常）：
  - 非 Excel 字节（如 `not an excel`）→ `ExcelGenerateException: Create workbook failure` ← POI `NotOfficeXmlFileException: No valid entries or contents found, this is not a valid OOXML (Office Open XML) file`；
  - 空模板（0 字节）→ `EmptyFileException: The supplied file was empty (zero bytes long)`；
  - 截断 / 损坏 `.xlsx` → `IOException: Truncated ZIP file` 等；
  - 截断 `.xls` / 真实 `.xls` 模板 → `OLE2NotOfficeXmlFileException`。
  场景 22（模板字节读取失败）同样发生在会话创建阶段，`out` 0 字节。因此上一轮“先校验再交内核”的两段式校验已收敛为“读字节 → 内核解析”两步，失败时的 `out` 0 字节性质与旧实现一致。
- **模板流所有权**：`readTemplateBytes` 只读不关闭调用方 `templateIn`；交给 EasyExcel 的是本模块新建的 `ByteArrayInputStream`，且 builder 固定 `autoCloseStream(false)`（EasyExcel 的 `copyTemplate()` 默认会关闭模板流，必须显式禁用）。实证：`autoCloseStream(false)` 时构建后与 `finish()` 后模板流与 `out` 均未关闭；若为 `true` 则两者均被关闭。调用方 `out` 同样不被关闭。
- **默认产出格式（实证）**：builder 不指定 `excelType`；EasyExcel 3.3.2 对仅 `OutputStream` 的模板写路径恒选 `XLSX`，成功导出字节以 `50 4B 03 04`（`PK`）起始、可被读回。这是内核默认行为而非模块硬锁（与 PRD R2-03 一致）；公共 API 无输出格式参数，不新增 `.xls` 输出参数，不承诺 `.xls` 写出。
- **Sheet 定位**：`sheetName` 为 null/空 → `EasyExcelFactory.writerSheet(Integer.valueOf(0))` 使用模板第 0 个 Sheet；非空 → 构建 writer 后以 `writer.writeContext().writeWorkbookHolder().getWorkbook().getSheet(sheetName)` 判断模板中是否存在该 Sheet（不存在 → 场景 17，`out` 0 字节），存在则以 `EasyExcelFactory.writerSheet(sheetName)` 绑定同名 Sheet。实证：当前模板路径构建出的工作簿为 `SXSSFWorkbook`（`.xlsx` 模板），`getSheet(name)` 与 `getSheetAt(0).getSheetName()` 均可用；`.xls` 模板在默认路径下构建期即失败（场景 16），不进入 Sheet 定位。模板只有单目标 Sheet 填充，不做跨 Sheet 编排。
- **多批追加（实证）**：同一会话连续 `fill` 时，EasyExcel 的 `ExcelWriteFillExecutor` 按同一 `ExcelWriter` 实例缓存模板分析结果与各占位单元格的末行下标，后续批次的元素接在前一批之后继续写入（实测 2 行 + 3 行 → 5 行顺序一致，表头与模板静态区不重复）；`relativeRowIndex` 连续递增。
- **`forceNewRow` 固定 `true`（实证）**：模板占位行下方若有固定区域（合计/页脚），`forceNewRow=false`（EasyExcel 默认）时后续数据行会覆盖页脚（实测 `TOTAL/999` 被写成 `TOTAL/2.0`）；固定 `true` 时 EasyExcel 在填充前 `shiftRows` 下推页脚，多批追加后页脚仍保留在最后一行（实测 2 行 + 1 行 → 数据 3 行后为 `TOTAL/999`）。代价是 EasyExcel 注释所述「整份工作簿驻留内存」，与本模块模板导出非流式内存模型一致；不向公共 API 暴露开关。
- **空列表（实证，不可短路）**：`fill(空列表)` 仍须调用 `writer.fill(emptyList, ...)`：EasyExcel 会先解析模板并把列表占位单元格清理为空白，从而输出可读回 0 数据行的合法 `.xlsx` 且保留静态表头；若模块自行短路跳过 EasyExcel 调用，模板中的 `{.字段名}` 字面量会留在数据行导致读回解析失败。
- **字段值为 null**：`Map` 保留 key 映射 `null`，EasyExcel 写入空白单元格，不抛异常（实测第 2 行 `amount=null` 读回 `null`）。
- **列表含 null 元素（实证）**：EasyExcel `doFill` 对 `oneRowData == null` 直接 `return` 静默跳过；模块必须在调用 EasyExcel 前校验并抛场景 21，不得静默跳过。
- **未填充直接 `finish()`（实证）**：`ExcelWriter` 以模板构建后直接 `finish()`，输出内容与模板等价（占位符字面量保留、不报错）；本设计明确为「原样输出模板」，不视为错误（与 `docs/prd.md` Q-T5 定档）。
- **`LocalTime` 兼容（实证）**：EasyExcel 3.3.2 默认写出转换器表缺少 `LocalTime`（普通写与模板填充 Map 值均抛 `ExcelWriteDataConvertException: Can not find 'Converter' support class LocalTime`）；`RowMapper.toCellValue` 统一把 `LocalTime` 转为 ISO 字符串，常规写与模板填充共用，读侧 `LocalTime.parse` 还原，保证内置类型清单（§6.4）在两条写路径行为一致。
- **失败状态语义**：`fill` 任一步失败（含转换/类型校验异常、EasyExcel 运行时异常）→ 会话标记为已结束（终止），`out` 不写入该次数据；后续 `fill` 抛场景 18，`finish()` / `close()` 幂等空操作（不再写出）。`finish()` 自身失败（如输出流写/flush 抛 `IOException`）→ 场景 13，`closed=true`；输出流可能已有部分字节，流语义无法回滚，由调用方按 IO 失败处理。
- **内存边界**：模板整体字节读入内存，EasyExcel `copyTemplate()` 再复制一份模板并构建 `SXSSFWorkbook`，填充期固定 `forceNewRow=true` 使工作簿驻留内存；内存与模板及产出规模相关，**不承诺 `O(batchSize)`**。大数据量无模板导出仍用 `Excel.writer`。README 与 javadoc 必须写明。
- **失败与参数顺序相关**：`Excel.template` 先在 `RowMapper.build` 校验重复 index（场景 9），随后读模板；`Excel.template` 参数 null 检查先于依赖探测（场景 1 优先于 12）；`Excel.fill` 已结束检查（场景 18）先于 rows 校验；`ExcelKit.fillTemplate` 自身完成全部入参（含 rows 元素）校验后再创建会话。
- **状态隔离**：模板会话状态（`closed`、EasyExcel `ExcelWriter`、`FillConfig`）全部为实例字段，不同会话不共享可变状态。

### 7.7 线程模型

| 状态 / 线程 | 归属 | 说明 |
| --- | --- | --- |
| 静态 `read` / `readAll` / `write` / `fillTemplate` | 无共享可变状态 | 每次调用构建独立 listener/writer/模板会话；可并发 |
| writer 会话 / 模板会话 | `Excel` 实例 | **非线程安全**；单线程写入/填充；javadoc 声明 |
| `BatchReadListener` 当前批 | 单次读调用栈内 | 不跨调用共享；无后台线程 |
| `ExcelTemplateAdapter.readTemplateBytes` | 无状态静态方法 | 仅局部缓冲，无共享可变状态 |
| 其余 | 无线程 | 无异步、无回调线程池；`Consumer` 在调用方读线程内同步执行 |

---

## 8. 类图与关键时序图

### 8.1 类图

```mermaid
classDiagram
    direction LR

    class Excel {
        <<final, 根包, 流式门面>>
        -Excel(OutputStream, Class, String)
        -Excel(InputStream, OutputStream, Class, String)
        +read(InputStream, Class, Consumer)$ void
        +read(InputStream, Class, int, Consumer)$ void
        +writer(OutputStream, Class)$ Excel
        +writer(OutputStream, Class, String)$ Excel
        +template(InputStream, OutputStream, Class)$ Excel
        +template(InputStream, OutputStream, Class, String)$ Excel
        +write(List) void
        +fill(List) void
        +finish() void
        +close() void
    }

    class ExcelKit {
        <<final, 根包, 全 static>>
        -ExcelKit()
        +readAll(InputStream, Class)$ List
        +write(OutputStream, Class, List)$ void
        +write(OutputStream, Class, String, List)$ void
        +fillTemplate(InputStream, OutputStream, Class, List)$ void
        +fillTemplate(InputStream, OutputStream, Class, String, List)$ void
    }

    class ExcelException {
        <<final, 根包, RuntimeException>>
        +ExcelException(String)
        +ExcelException(String, Throwable)
    }

    class ExcelColumn {
        <<@interface, 根包>>
        +value()$ String
        +index()$ int
    }

    class ExcelIgnore {
        <<@interface, 根包>>
    }

    class ExcelDeps {
        <<internal.easyexcel, 全 static>>
        +requireEasyExcel()$ void
    }

    class RowMapper {
        <<internal.easyexcel>>
        +build(Class)$ RowMapper
        +fields() List
        +mapRow(Object, int) T
        +rowValues(Object) List
        +templateValues(Object) Map
    }

    class FieldMeta {
        <<internal.easyexcel, 值对象>>
        -String name
        -String header
        -int index
        -Class javaType
    }

    class ExcelReaderAdapter {
        <<internal.easyexcel, 全 static>>
        +stream(InputStream, RowMapper, int, Consumer)$ void
        +readAll(InputStream, RowMapper)$ List
    }

    class BatchReadListener {
        <<internal.easyexcel, implements ReadListener>>
        -RowMapper mapper
        -int batchSize
        -Consumer batchConsumer
        -List currentBatch
        +invoke(Object, AnalysisContext) void
        +doAfterAllAnalysed(AnalysisContext) void
    }

    class ExcelWriterAdapter {
        <<internal.easyexcel>>
        -ExcelWriter writer
        -RowMapper mapper
        -boolean headerWritten
        -boolean closed
        +writeHeader() void
        +appendRows(List) void
        +finish() void
    }

    class ExcelTemplateAdapter {
        <<internal.easyexcel>>
        -ExcelWriter writer
        -WriteSheet sheet
        -RowMapper mapper
        -FillConfig fillConfig
        -boolean closed
        +readTemplateBytes(InputStream)$ byte[]
        +fill(List) void
        +finish() void
    }

    class ExcelErrors {
        <<internal.easyexcel, 全 static>>
        +argument(String, String)$ ExcelException
        +io(String, Throwable)$ ExcelException
        +convert(int, int, String, Class, Throwable)$ ExcelException
        +missingDependency()$ ExcelException
        +invalidTemplate(Throwable)$ ExcelException
        +templateSheetNotFound(String)$ ExcelException
        +templateFinished()$ ExcelException
        +fillOnWriterSession()$ ExcelException
        +writeOnTemplateSession()$ ExcelException
        +nullRow(String, int)$ ExcelException
    }

    Excel ..> ExcelDeps : 读/写/模板前探测
    Excel ..> ExcelReaderAdapter : 静态 read
    Excel ..> ExcelWriterAdapter : writer 会话
    Excel ..> ExcelTemplateAdapter : template 会话
    Excel ..> ExcelErrors : 失败构造
    ExcelKit ..> ExcelReaderAdapter : readAll
    ExcelKit ..> ExcelWriterAdapter : write 语法糖
    ExcelKit ..> ExcelTemplateAdapter : fillTemplate 语法糖
    ExcelReaderAdapter ..> ExcelErrors : 读失败包装
    ExcelTemplateAdapter ..> ExcelErrors : 模板失败包装
    ExcelTemplateAdapter o-- RowMapper : templateValues
    ExcelReaderAdapter ..> BatchReadListener : register
    BatchReadListener o-- RowMapper : 映射
    ExcelWriterAdapter o-- RowMapper : 映射
    RowMapper o-- FieldMeta : 元数据
    RowMapper ..> ExcelColumn : 读注解
    RowMapper ..> ExcelIgnore : 读注解
    ExcelDeps ..> ExcelErrors : 缺失包装
```

> 类图要点：5 个公共类型（3 类型 + 2 注解）+ 8 个 `internal.easyexcel` 类型（`ExcelDeps` / `RowMapper` / `FieldMeta` / `ExcelReaderAdapter` / `BatchReadListener` / `ExcelWriterAdapter` / `ExcelTemplateAdapter` / `ExcelErrors`，其中 `FieldMeta` 为包私有值对象）；`ExcelReaderAdapter` 的私有静态内部类 `NonClosingInputStream`（`FilterInputStream` 子类，`close()` 空操作）不单独列为类型。上一轮的 `ExcelFormatDetector` 已删除。无 provider、无 SPI、无 Plugin、无值对象公共面。EasyExcel / POI 只在适配层出现（门禁 ①）。

### 8.2 时序图 ①：流式读（分批回调，内核自动识别 `.xls` / `.xlsx`）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant E as Excel（静态）
    participant D as ExcelDeps
    participant R as RowMapper
    participant A as ExcelReaderAdapter
    participant L as BatchReadListener
    participant EE as EasyExcel（内核）

    Biz->>E: read(in, Type, batchSize, consumer)
    E->>D: requireEasyExcel()
    D-->>E: 缺失 → ExcelException（场景 12）
    E->>R: build(Type)
    R-->>E: RowMapper（非法 index → 场景 9）
    E->>A: stream(in, mapper, batchSize, consumer)
    A->>A: new NonClosingInputStream(in)（close() 空操作）
    A->>EE: EasyExcelFactory.read(nonClosing).headRowNumber(0).autoCloseStream(false).registerReadListener(L).sheet(0).doRead()
    Note over EE: 按内容魔数自动识别 .xls（OLE2）/ .xlsx（PK）；非 mark 流自行包 BufferedInputStream
    EE-->>A: 读取 / 解析失败（内核包装后经 findIoCause 还原 IOException 或取原始异常）→ 场景 6（保留 cause）
    loop 每一行
        EE->>L: invoke(row, ctx)
        L->>R: mapRow(row, col)
        R-->>L: T 实例（转换失败 → 场景 7）
        L->>L: 加入 currentBatch
        alt currentBatch.size == batchSize
            L->>Biz: consumer.accept(batch)
            Note over L: 回调异常 → ExcelException（场景 5）并中止
            L->>L: batch = new ArrayList(batchSize)
        end
    end
    EE->>L: doAfterAllAnalysed()
    L->>Biz: consumer.accept(末批)（不足 batchSize；空批不回调）
    E-->>Biz: 返回（不关闭 in；.xls 路径 POIFSFileSystem 关闭的仅为包装流）
```

### 8.3 时序图 ②：流式写（同流多次追加 + finish）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant E as Excel（writer 会话）
    participant A as ExcelWriterAdapter
    participant EE as EasyExcel（内核）

    Biz->>E: writer(out, Type, sheetName)
    E->>A: new ExcelWriterAdapter(out, mapper, sheetName)
    Note over A: 构建 ExcelWriter（不指定 excelType，autoCloseStream=false），不写表头
    E-->>Biz: session
    Biz->>E: write(batch1)
    A->>EE: writeHeader()（首次）
    A->>EE: appendRows(batch1)
    Biz->>E: write(batch2)
    A->>EE: appendRows(batch2)
    Note over E,A: 可多次 write，按序追加同一 Sheet
    Biz->>E: finish() / close()
    A->>EE: writer.finish()（写出；内核默认 .xlsx；flush + 关闭内核 writer）
    Note over A: 幂等；不关闭 out；closed=true
    E-->>Biz: 返回
```

### 8.4 时序图 ③：模板填充会话（模板字节读取 → 内核解析 → 多批 fill → finish）

```mermaid
sequenceDiagram
    autonumber
    participant Biz as 业务代码
    participant E as Excel（模板会话）
    participant D as ExcelDeps
    participant R as RowMapper
    participant A as ExcelTemplateAdapter
    participant EE as EasyExcel（内核）

    Biz->>E: template(templateIn, out, Type, sheetName)
    E->>D: requireEasyExcel()
    D-->>E: 缺失 → ExcelException（场景 12）
    E->>R: build(Type)
    R-->>E: RowMapper（非法 index → 场景 9）
    E->>A: readTemplateBytes(templateIn)
    A-->>E: 读取失败 → 场景 22；成功 → 模板全量字节（不关闭 templateIn）
    E->>A: new ExcelTemplateAdapter(bytes, out, mapper, sheetName)
    A->>EE: write(out).autoCloseStream(false).withTemplate(new ByteArrayInputStream(bytes)).build()
    Note over A,EE: 不指定 excelType；.xlsx 模板构建成功；.xls 模板 / 损坏模板构建失败 → 场景 16（保留最内层 cause，out 0 字节）
    A->>A: 定位 Sheet（不存在 → 场景 17）；FillConfig forceNewRow=true
    E-->>Biz: session（out 0 字节）
    Biz->>E: fill(batch1)
    E->>A: fill(batch1)（校验通过后）
    A->>R: templateValues(row) × N
    R-->>A: Map<字段名, 值>（类型不支持 → 场景 10）
    A->>EE: writer.fill(listOfMaps, fillConfig, sheet)
    Biz->>E: fill(batch2)
    A->>EE: writer.fill(batch2 转换结果, fillConfig, sheet)（接在 batch1 之后）
    Biz->>E: finish() / close()
    A->>EE: writer.finish()（写入 out；不关闭 out）
    Note over A: 幂等；closed=true；失败 → 场景 13
    E-->>Biz: 返回（内核默认 .xlsx，PK 起始）
```

> 若 `fill` 的入参校验（null / null 元素 / 会话类型 / 已结束）失败，发生在 `ExcelTemplateAdapter.fill` 调用前，不向 `out` 写字节；若转换或 EasyExcel 填充失败，会话终止（后续 `fill` → 场景 18）。

## 9. 架构门禁设计（`ArchitectureBoundaryTest`）

- **位置 / 机制**：`src/test/java/cn/hg/aifei/excel/ArchitectureBoundaryTest.java`；`Files.walk(Paths.get("src/main/java"))` 收集全部 `.java`，按**源码文本**断言（路径分隔符归一化为 `/`，注释剥离后再匹配字面量）。
- **执行位置**：**必须在 `aifei-excel/` 根目录**（依赖相对路径 `src/main/java`），不得放宽断言。
- **关键常量**：

```java
private static final Path   SOURCE_ROOT = Paths.get("src/main/java");
private static final Path   TEST_ROOT   = Paths.get("src/test/java");
private static final String ROOT_PACKAGE    = "cn/hg/aifei/excel/";
private static final String ADAPTER_PACKAGE = "cn/hg/aifei/excel/internal/easyexcel/";
private static final int    EXPECTED_ROOT_TYPES = 5;
private static final Set<String> EXPECTED_ROOT_TYPES_SET = new LinkedHashSet<>(Arrays.asList(
        "Excel.java", "ExcelKit.java", "ExcelException.java",
        "ExcelColumn.java", "ExcelIgnore.java"));
```

> **模板导出与格式交还内核的门禁同步**：根包公共类型集合仍为精确 5（模板导出不新增根包类型），`EXPECTED_ROOT_TYPES` / `EXPECTED_ROOT_TYPES_SET` **不变**；断言例数仍为 **14 例**，既有断言不放宽，**`ArchitectureBoundaryTest.java` 本次不修改**（逐条核对：14 例均按目录、包前缀与源码文本断言，未按文件名引用 `ExcelFormatDetector`，删除该类不影响任何一例）。上一轮新增的 `ExcelFormatDetector` **本次删除**（格式识别交内核）；保留的内部类型为 `ExcelTemplateAdapter`（含 `com.alibaba.*` import，位于 `ADAPTER_PACKAGE`，满足断言 ①）与其余既有内部类；`NonClosingInputStream` 为 `ExcelReaderAdapter` 的私有静态内部类，源码位于 `ADAPTER_PACKAGE` 同一文件，不新增文件；模板与读错误消息全部由 `ExcelErrors` 构造，满足 ⑬（场景 14 消息工厂已删除，`excel: ` 前缀仍只出现在 `ExcelErrors`）；`ExcelDeps.requireEasyExcel()` 仍为唯一 `Class.forName` 点，满足 ⑩；新代码不得出现 `1000` 字面量，满足 ⑫。**唯一需同步的测试清单**：`PublicApiContractTest` 中检查 class major 52 的类名列表移除 `ExcelFormatDetector.class`（该类已删除，否则反射加载会失败）；其余契约断言不变。

### 9.1 断言清单（14 例，方法名可直接照写为测试方法）

| # | 测试方法 | 判定口径 | 风险针对 |
| --- | --- | --- | --- |
| ① | `easyExcelOnlyInAdapter` | 每条 `import com.alibaba.` / `import org.apache.poi.` 只允许出现在 `ADAPTER_PACKAGE` 下的文件；出现在根包即失败 | 第三方实现类型泄漏进公共面 |
| ② | `noFrameworkReference` | 全模块任何 `.java` 不得 `import cn.aifei.`（**无接入包、无 log 例外**） | D5「零 `cn.aifei` 引用」被暗装绕过 |
| ③ | `noWebOrSqlInLibrary` | 全模块任何 `.java` 不得 `import io.undertow.` / `import java.sql.`（库模块本体零 Web / 零 DB；demo 例外由 demo 自身约束，不在本测试扫描范围） | 库模块被拖入 Web/DB 职责 |
| ④ | `noSlf4jBinding` | 全模块任何 `.java` 不得 `import org.slf4j.`；pom 不声明 `slf4j-simple` / `logback` / `log4j`（后者人工核对） | 日志绑定被悄悄引入 |
| ⑤ | `publicSurfaceExact` | 根包直接子 `.java` 数量**精确 = 5** 且文件名集合精确等于 `EXPECTED_ROOT_TYPES_SET`（模板导出扩展方法在既有 `Excel` / `ExcelKit` 内，不增类型） | 同名替换 / 悄悄增删公共类型 |
| ⑥ | `publicSignaturesNoThirdParty` | 5 个公共类型源码（含模板导出新增方法）中不得出现 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量（import 与全限定名均查） | 公共签名零第三方/框架类型 |
| ⑦ | `noSqlOrJdbcInPom` | pom.xml 不得出现 `java.sql` / JDBC 驱动 / 连接池坐标（人工 + 文本断言结合） | 零 DB 底线 |
| ⑧ | `java8Compatibility` | 不得出现 `List.of(` / `Map.of(` / `Set.of(` / `record ` 声明 / `var ` 局部声明 / `"""` / `sealed ` / `instanceof` 模式匹配 | Java 8 兼容底线（class major 52） |
| ⑨ | `noServiceProvider` | 不得出现 `ServiceLoader` / `META-INF/services` / `@ExcelColumn` 中的 `converterClass` 字面量；`src/main/resources` 下不得存在 `META-INF/services/` | 无 provider / 无转换器 SPI |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 只允许出现在 `internal/easyexcel/ExcelDeps.java` | 依赖探测散落 / 暗装 provider（§7.5 场景 12） |
| ⑪ | `annotationShapeExact` | `ExcelColumn` 源码只声明 `value` 与 `index` 两个属性方法；`ExcelIgnore` 无属性方法 | 注解公共面精确 |
| ⑫ | `batchSizeDefaultOnlyInExcel` | 字面量 `1000`（作为 batchSize 默认值）只允许出现在根包 `Excel.java` 与测试 | 默认批大小唯一定义点 |
| ⑬ | `errorMessagesOnlyInErrors` | §7.5 消息前缀 `excel: ` 只允许出现在 `internal/easyexcel/ExcelErrors.java`（公共类型与测试断言除外）；含模板全部新增消息（场景 16–22） | 异常消息措辞唯一定义点 |
| ⑭ | `testSourcesOfflineOnly` | 扫描 `src/test/java`：`http://` / `https://` 字面量的 host 只能是 `127.0.0.1` 或 `localhost`（注释先剥离） | 测试联网 |

> **门禁 ⑫ ↔ ⑧ 交叉说明**：`1000` 亦为「号段步长」等无关值，本模块无此概念，故 ⑫ 仅锁定「作为 `read` 默认 batchSize 的 `1000`」字面量出现在 `Excel.java`。若实现期需以常量类集中，须先改本文 §5.1 / §7.3 再调整断言，不得绕过。
>
> - **实现要点**：私有工具 `javaFiles(Path)` / `imports(String)` / `stripComments(String)` / `normalize(Path)` / `isDirectChild(String, String)`；异常消息须列出**违规文件 + 违规内容**。
> - 门禁不得放宽或绕过；新增例外必须先改本文契约章节再改断言。
> - 门禁外的构建期断言：主 JAR 全部 class major = 52（`javap -verbose` 抽查，含 `Excel.class` / `ExcelKit.class` / `BatchReadListener.class` / `ExcelReaderAdapter.class` / `ExcelTemplateAdapter.class`）；`mvn dependency:tree` 只出现 §10.2 允许清单。

---

## 10. 依赖与构建

### 10.1 依赖表

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `com.alibaba:easyexcel:3.3.2` | **`optional`** | 唯一实现内核，经 `internal/easyexcel` 引用；不传递，缺失时启动期（首次调用）可读失败（场景 12） |
| `junit:junit:4.13.2` | `test` | 单元测试 + 架构门禁 |
| （测试辅助）临时样本 | 测试内现场生成 | `.xlsx` 与 `.xls` 样本（读、写、模板、损坏模板）均由测试用 EasyExcel 现场生成（`.xls` 以 `ExcelTypeEnum.XLS` 写出，内存优先，必要时落 `target/`）；**禁止提交二进制样本到仓库**（根 `AGENTS.md` 安全条款）；`.xls` 样本同时用于读取回归与 `.xls` 模板失败（场景 16）用例 |

- **零日志绑定**：不声明 `slf4j-simple` / `logback` / `log4j`（EasyExcel 传递的 `slf4j-api` 仅 API，无绑定；消费方自行选择）。
- **零 DB**：无 JDBC / 连接池。
- **模板导出不新增依赖**：继续只使用 `com.alibaba:easyexcel:3.3.2`（`optional`）的 `withTemplate` / `fill` / `FillConfig` 能力（生产代码不再引用 `ExcelTypeEnum`；测试以 `ExcelTypeEnum.XLS` 现场生成 `.xls` 样本）；不新增任何第三方 artifact（`mvn dependency:tree` 条目不变）。
- pom 对齐 `aifei-http/pom.xml` 模板：`maven-compiler-plugin`（`source`/`target` 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory = ${project.basedir}`，门禁依赖相对路径）+ `forceCreation` 的 source plugin + javadoc plugin（`excludePackageNames` 排除 `internal`）。**不引入** Central 发布元数据与 profile。

### 10.2 `dependency:tree` 允许清单

以依赖树为准。断言口径重申：① 除 `easyexcel:optional` 及其传递项 / `junit:test` 外，出现任何条目即依赖失控（本模块零 `cn.aifei` 依赖）；② 全部 EasyExcel / POI 传递项均 `optional`；③ 无日志绑定实现；④ 无 JDBC / 连接池。

### 10.3 验证命令（模块根目录）

```bash
cd aifei-excel
mvn clean verify                                  # 必须 0 failure / 0 error
mvn test -Dtest=ArchitectureBoundaryTest          # 仅跑架构门禁（14 例）
mvn dependency:tree                               # 断言：仅 §10.2 允许清单
javap -verbose target/classes/cn/hg/aifei/excel/Excel.class | findstr "major version"   # 期望 52
```

---

## 11. 跨文件约定

### 11.1 跨文件约定

| 约定 | 内容 |
| --- | --- |
| **命名** | 根包公共类型逐字按 §5；`internal.easyexcel` 类型按 §7.2 表名；测试 POJO 用业务视角命名（`UserRow` / `OrderRow`），禁 `foo`/`bar`/`test` 无义名；文件头版权块按根 `AGENTS.md` 统一声明 |
| **公共方法 javadoc** | 简体中文；5 个公共类型的每个公共方法写全 `@param` / `@return` / `@throws ExcelException`；注解属性写用途与缺省语义 |
| **异常消息** | 唯一定义点 `ExcelErrors`，逐字对齐 §7.5（场景 1–13、16–22；14、15 撤销留号，源码中不得出现旧 `.xls` 拒绝消息及其工厂）；`excel: ` 前缀；禁止在其它实现类自拼（`ArchitectureBoundaryTest` ⑬ 断言） |
| **参数校验顺序** | 按 §5.1 各方法列出的顺序：`template` 先 `templateIn`→`out`→`type` 再依赖探测/映射/模板字节读取；`fillTemplate` 先全部入参（含 `rows` 元素）再创建会话；`fill` 先会话类型/已结束再 `rows`；读入无模块前置格式判定，格式识别均在 EasyExcel 内部完成 |
| **格式职责** | 格式识别与处理唯一归属内核 EasyExcel；**模块源码不得自行编写格式魔数判定（如 OLE2 签名、ZIP 本地头、`[Content_Types].xml` 校验），也不得输出任何格式拒绝消息**（`ExcelFormatDetector` 已删除）；模板字节读取唯一定义点 `ExcelTemplateAdapter.readTemplateBytes`；读路径流保护唯一定义点 `ExcelReaderAdapter.NonClosingInputStream` |
| **模板映射** | 唯一定义点 `RowMapper#templateValues`（key=字段名，value 经 `toCellValue`）；占位符按字段名原样严格相等；`@ExcelColumn.value/index` 不参与模板映射；`LocalTime` / `char` 的字符串化只在 `RowMapper#toCellValue` 一处 |
| **模板会话** | 唯一定义点 `ExcelTemplateAdapter`：`readTemplateBytes` 读全量字节（不关闭 `templateIn`）、`withTemplate` 装配（**不指定 `excelType`**、`autoCloseStream(false)`）、Sheet 定位、固定 `forceNewRow(true)`、`fill` 异常终止、`finish` 幂等；空列表不得短路，仍调用 EasyExcel `fill`；模板解析 / 构建失败（含 `.xls` 模板）统一场景 16 |
| **输出格式** | 两个 writer 适配器均**不指定 `excelType`**（仅 `autoCloseStream(false)`），默认产出由 EasyExcel 决定（当前 `.xlsx`，成功产出以 `50 4B 03 04` 起始）；写侧不做格式拦截；公共 API 无格式选择参数，不新增 `.xls` 输出参数 |
| **依赖探测** | 唯一 `Class.forName` 点 `ExcelDeps`（门禁 ⑩）；不反射实例化、不 `ServiceLoader` |
| **批大小常量** | 默认 `1000` 唯一在 `Excel.read` 两参重载；四参重载用入参（门禁 ⑫） |
| **表头匹配** | 唯一定义点 `RowMapper`；严格相等、不折叠大小写、不转下划线（§6.2）；读写共用同一定义点 |
| **流所有权** | 公共 API 一律不关闭调用方 `InputStream` / `OutputStream`（含模板 `templateIn`）；读路径以 `NonClosingInputStream` 屏蔽内核 `.xls` 路径（`POIFSFileSystem`）对入参流的关闭；模板字节由模块读尽后以新建 `ByteArrayInputStream` + `autoCloseStream(false)` 交内核；javadoc 必须声明 |
| **行尾与编码** | `.md` / `.java` 一律 CRLF、UTF-8（根 `AGENTS.md`，`core.autocrlf=true`）；批量改写按字节读写、整文件读入断言后单次写回 |
| **测试离线** | 单元测试零外网；`.xlsx` / `.xls` 样本与模板样本由测试用 EasyExcel 现场生成（内存优先，必要时落 `target/`），不提交二进制（§10.1 / 门禁 ⑭） |
| **git 纪律** | Conventional Commit；不改冻结契约；`git status` 无 `AD` 残留；当日工作日志追加仓库根协作记忆目录 |

---

## 12. 测试策略与 demo 端点清单

### 12.1 测试策略

| 层 | 覆盖 | 判据 |
| --- | --- | --- |
| **架构门禁** | `ArchitectureBoundaryTest` 14 例（§9，断言集合/常量不变） | 全绿；不得放宽 |
| **字节码** | 主 JAR 全部 class major = 52（`javap` 抽查 `Excel` / `ExcelKit` / `BatchReadListener` / `ExcelReaderAdapter` / `ExcelTemplateAdapter`） | 恒 52 |
| **注解映射** | `AnnotationMappingTest`：默认字段名 / `value` 表头 / `index` 优先 / `ExcelIgnore` 优先 / index 冲突（场景 9）/ 重复表头（场景 8）/ 无字段（场景 11）/ 不支持类型（场景 10）/ 表头严格相等；**`xlsSample_isReadable` 恢复**（真实 `.xls` 样本读回行与字段一致） | §6 规则逐条断言 |
| **读** | `ExcelReadTest`：分批回调次数与批大小 / 末批不足兜底 / 回调异常（场景 5）/ 转换失败（场景 7）/ IO 失败（场景 6，含读取期 `IOException` 经 `findIoCause` 还原包装）/ 依赖缺失（场景 12）/ **读后 `in` 未关闭** / 表头未匹配字段取默认值 / xlsx 正常读回归；**`read_xls_deliversRows` 恢复**（GWT-T21：真实 `.xls` 经 `Excel.read` 两参 / 四参、`ExcelKit.readAll` 三入口均成功读回、分批规则一致、流未关闭）/ **非 mark 流读 `.xls` 与 `.xlsx`** / 空内容、截断 `.xls` 统一场景 6（保留 cause） | §5.1 / §7.3 / §7.5 |
| **写** | `ExcelWriteTest`：同流多次追加（两批以上，读回校验行数与顺序）/ 表头时机（首次 write / finish 补写）/ finish 幂等（场景 3）/ flush 失败（场景 13）/ **写后 `out` 未关闭** / 默认产出（未指定 `excelType`）前 4 字节 `50 4B 03 04`（`.xlsx`）且可读回 / 含 `LocalTime` 字段的普通写往返一致（GWT-T25） | §5.1 / §7.4 / §7.5 |
| **便捷门面** | `ExcelKitTest`：`readAll` 空结果返回空 `List` / `readAll` 小文件全量 / `write` 语法糖读回一致 / 参数 null（场景 1）/ `fillTemplate` 一次填充闭环或委托至 `TemplateExportTest` 验证 | §5.2 |
| **异常** | `ExcelExceptionTest`：三段分类 / §7.5 汇总（场景 1–13、16–22，移除场景 14/15 旧断言；场景 16 新消息逐字）/ cause 保留 / 构造器 javadoc 语义 / 依赖缺失隔离加载（覆盖读与模板入口，沿用隔离类加载手法） | §5.3 / §7.5 |
| **模板导出（集成）** | `TemplateExportTest`（样本用 EasyExcel 现场生成，`.xlsx` 模板）：GWT-T01 列表填充闭环与读回 / GWT-T02 同会话多批追加顺序（2+3）/ GWT-T03 空列表合法且读回 0 行、静态内容保留 / GWT-T05 占位符按字段名匹配（`@ExcelColumn.value/index` 不改名、`@ExcelIgnore`/`static`/`transient` 不出值、字段 null 留空）/ GWT-T09 输出 `PK` 且可读回、模板导出源码无格式选择参数 / GWT-T10 成功路径模板流与输出流未关闭 / GWT-T11 建会话不写 `out`、`finish`/`close` 幂等、结束后 `fill` 场景 18 / `ExcelKit.fillTemplate` 等价闭环 / 多批含页脚下推（`forceNewRow=true`）/ `LocalTime` 往返一致 | §5.1 / §5.2 / §6.6 / §7.6 |
| **模板导出（异常）** | `TemplateExceptionTest`：GWT-T04 null 入参（模板流/输出流/类型/rows/列表含 null 元素）逐字消息且 `out` 0 字节 / GWT-T06 不支持类型、重复 index 复用写侧消息 / **GWT-T23 真实 `.xls` 模板**：创建会话时抛 `ExcelException`（场景 16，消息逐字对齐 §7.5，cause 为 POI `OLE2NotOfficeXmlFileException` / 最内层 cause 非空）、非裸 POI 异常、不含旧 `.xls` 拒绝消息、`out` 0 字节、模板流与输出流未关闭；`ExcelKit.fillTemplate` 与 `Excel.template` 行为一致 / **GWT-T24** 非 Excel 字节（`not an excel`）、空模板、截断 xlsx（均场景 16，cause 非空，不泄漏裸 `IllegalArgumentException` / POI 异常）`out` 0 字节 / GWT-T10 失败路径模板流与输出流未关闭 / GWT-T12 依赖缺失隔离加载、场景 12 且 `out` 0 字节 / GWT-T13 输出流 IOException 在填充/finish 时包装场景 6/13，cause 非空 / 指定不存在 sheetName（场景 17）/ 会话混用（场景 19/20）/ 模板流读取失败（场景 22） | §5.1 / §5.2 / §7.5 / §7.6 |
| **`.xls` 读入恢复** | `XlsRejectionTest` **整体删除**（其非 mark 流读取用例迁入 `ExcelReadTest`）；GWT-T21 / GWT-T22 由 `ExcelReadTest`（`Excel.read` 两参 / 四参、`ExcelKit.readAll` 对真实 `.xls` 成功读回，非 mark 流，流未关闭）与 `AnnotationMappingTest`（`xlsSample_isReadable`）覆盖；真实 `.xls` 样本由 `SampleFactory.xls(rows)`（EasyExcel `ExcelTypeEnum.XLS` 现场生成，OLE2 头 `D0 CF 11 E0 A1 B1 1A E1`）；源码 / 测试 / 文档不再出现旧拒绝消息 `only .xlsx is supported` 与 `xlsNotSupported` | §5.1 / §5.2 / §7.3 / §7.5 |
| **公共面契约** | `PublicApiContractTest`（更新）：根包顶层 class 精确 5 / `Excel` 精确 10 个公共方法（`read`×2、`writer`×2、`template`×2、`write`、`fill`、`finish`、`close`）与 2 个私有构造（`(OutputStream, Class, String)`、`(InputStream, OutputStream, Class, String)`）/ `ExcelKit` 精确 5 个公共方法（`readAll`、`write`×2、`fillTemplate`×2）与 1 个私有构造 / 公共签名仅 JDK+本模块类型、零第三方/框架、无 checked `throws` / 公共入口无格式选择参数（无 `excelType`/`format` 等参数）/ 注解形状 / class major 52（清单：`Excel` / `ExcelKit` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` / `ExcelDeps` / `RowMapper` / `FieldMeta` / `ExcelReaderAdapter` / `BatchReadListener` / `ExcelWriterAdapter` / `ExcelTemplateAdapter` / `ExcelErrors`；**移除已删除的 `ExcelFormatDetector.class`**）/ pom 依赖不变 | §5 逐条断言 |
| **内存边界** | 生成较大行数（如 10 万行）走 `Excel.read(batchSize=1000)`，断言「回调内累计持有的对象数与文件总行数无关」——用计数器而非全量 `List` 校验，避免测试自身 OOM；模板导出不承诺 `O(batchSize)`，不设该断言 | §7.3 |

- **离线**：全部单测零外网；`.xlsx` / `.xls` 样本（含模板占位符样本）由测试用 EasyExcel 现场生成（`.xls` 以 `ExcelTypeEnum.XLS` 写出；内存优先，必要时写 `target/` 再读，自洽闭环），不提交二进制到仓库（§10.1 / 门禁 ⑭）。
- **判据**：`aifei-excel/` 内 `mvn clean verify` **0 failure / 0 error / 0 skipped**；测试总数与 `docs/testing.md` 实测计数一致，本次增量 GWT-T21…T28 与既有模板导出 GWT-T01…T20 每条至少一条用例对应；`docs/testing.md` 的 AC ↔ 用例 ↔ 结果台账同步更新。
- **模板样本约定**：模板由测试用 EasyExcel 现场写出「静态表头行 + 占位符行（如 `{.orderNo}` / `{.amount}`，可加页脚行）」，不提交 `.xlsx` 二进制；`.xls` 模板样本（`ExcelTypeEnum.XLS` 写出同格式内容）用于 GWT-T23 失败行为断言（场景 16）。

### 12.2 demo 端点清单（`aifei-excel-demo`，不发布）

- **位置**：仓库根 `aifei-excel-demo/`（与 `aifei-excel/` 平级）；依赖 `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT` + `com.alibaba:easyexcel:3.3.2`（消费方自带，验证 `optional` 口径）+ `cn.aifei:aifei`（demo 以 `compile` 自带，验证 provided 口径）。
- **端口**：**18150**（18100 mq / 18110 job / 18120 http / 18130 trace / 18140 id 顺延）。
- **形态**：自写 HIO（包名 **`cn.hg.aifei.excel.demo`**，跟随 `aifei-id-demo` 的 `arch` 同步类结构：`ContentType` / `In` / `InParser` / `IoDispatcher` / `IoHandler` / `Out` / `OutCode` / `TargetFactory`）+ 单页静态层（`webapp/view/excel/index.html` + `assets/{js,css,lib}`，Vue 走本地 `assets/lib`）+ `ExcelDemoService` + `DemoAppConfig` + `start-demo.bat` / `stop-demo.bat`；离线可跑、零日志绑定（自带 `ConsoleLogFactory` 如需装配日志，同 `aifei-id-demo`）。
- **端点契约**（信封 `code` / `data` / `msg`，HTTP 状态恒 200，语义由 `code` 承载；上传为 `multipart/form-data`，其余 `GET`；`/excel/demo/...` 命名空间）：

| 端点 | 方法 | 请求 | `data` 内容 | 数据来源 |
| --- | --- | --- | --- | --- |
| `/excel/demo/page` | GET | — | 页面（静态层 HTML） | `view/excel/index.html` |
| `/excel/demo/parse` | POST | multipart 上传 `.xls` / `.xlsx`（由 `Excel.read` 内核按内容自动识别；损坏 / 无法解析时信封 `code!=0` 且 `msg` 为可读异常消息）+ `batchSize`（默认 1000） | `{ fileName, rows, batches, headers: [..], sample: [..] }` —— `Excel.read` 分批回调累计统计，`sample` 取前若干行 | `Excel.read` |
| `/excel/demo/export-once` | GET | — | 二进制 xlsx 流（`Content-Disposition: attachment`）—— `ExcelKit.write` 一次写若干示例行 | `ExcelKit.write` |
| `/excel/demo/export-stream` | GET | `rows`（如 50000） | 二进制 xlsx 流 —— `Excel.writer` 会话**分批多次 `write`**追加后 `finish()`，演示同流多次追加与内存边界 | `Excel.writer` + `write`×N + `finish` |
| `/excel/demo/state` | GET | — | `{ easyExcelAvailable: true, version: "3.3.2" }` —— 由 `ExcelDeps` 探测结果驱动（此处依赖已在 demo 声明，恒 true；用于页面展示依赖状态） | demo 自身探测 |

- **端点真实性**：`/parse` 必须真实解析上传文件、`/export-*` 必须真实生成可打开的 Excel（`Excel.writer` 与 `ExcelKit.write` 各自走通），**不得用静态假数据或假开关**。
- **上传实现**：demo 的 HIO `InParser` 需支持 `multipart/form-data` 文件体提取（若同步的 HIO 基础件不含 multipart 解析，在 demo 层补一个最小 multipart 解析器并放 `cn/aifei/eco/arch` 内；此为 demo 范畴，不进库模块、不触发库模块门禁）。
- **硬约束**：demo 展示统计值由真实读写结果得出；demo **不得**为展示而要求库模块新增公共 API（尤其状态查询类）。

### 12.3 demo 页面展示内容

1. **上传解析**：选文件 + 填 `batchSize` → 提交，展示文件名、总行数、回调批次数、表头列表、前若干行样例；直观体现「分批回调」。
2. **一次性导出**：点击下载 xlsx，打开可见示例数据表头与行（演示 `ExcelKit.write`）。
3. **流式导出**：填行数（如 5 万）→ 下载 xlsx，页面配文说明「服务端分批追加写出、内存不随行数线性增长」（演示 `Excel.writer` 同流多次追加）。
4. **依赖状态**：展示 `easyExcelAvailable` 与版本，配文说明 `optional` 依赖需消费方自带。

- **离线可跑**：页面零外网请求；`start-demo.bat` 启动后浏览器访问 `http://localhost:18150/excel/demo/page` 可完成一轮「上传 → 解析 → 两种导出」真实闭环。
- **本期 demo 范围**：**恢复**上一轮被收紧的上传接受类型与文案（`view/excel/index.html` 第 17 行恢复为「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」口径，第 41 行同步，文件选择器 `accept=".xlsx,.xls"`）；**模板导出演示（新端点/页面）为 P1，不纳入本期**，不新增公共 API 或端点；`ExcelDemoService` 的 `/parse` 继续捕获 `ExcelException` 并在信封 `msg` 返回可读错误（损坏 / 无法解析的上传文件即走该路径）；demo 其他文件（含 `ExcelDemoService` / `README`）不改。


## 13. 本增量实施任务分解与文件归属

> 本节是**第二次增量**（PRD §22–§28，GWT-T21–T28）的任务边界与文件归属唯一清单：每个文件恰好归属一个任务；开发不得修改本节未列出的文件（见 §13.5）。上一轮（模板导出 + `.xls` 退出）的任务与文件归属已被本节取代，其中模板导出功能部分继续有效（代码已存在，本次仅调整与格式强绑定的部分）；临时验证产物只允许写在 `target/` 或系统临时目录，由 T08 清理；不提交任何二进制样本。除特别标注「仓库根」外，路径均相对 `aifei-excel/`。

### 13.1 前置（已完成，非开发任务）

| 编号 | 内容 | 归属文件（唯一） | 状态 |
| --- | --- | --- | --- |
| T00 | 架构定档：格式交还内核的契约（引言 / §1.1–§1.3 / §4）、公共 API 行为表与方法语义（§5）、模板实现与实证结论（§7）、逐字异常消息（§7.5）、时序图（§8）、门禁同步说明（§9）、依赖（§10）、跨文件约定（§11）、测试策略（§12）、AC（§14） | `docs/design.md` | 已完成（本设计）；开发阶段不修改；若实现必须偏离设计，先回架构师更新 `docs/design.md` 再改代码 |

### 13.2 关于 T01 基础设施与最小改动面

- **不再新增格式探测基础设施**：上一轮的 `ExcelFormatDetector` 整体删除；模板字节读取收纳为 `ExcelTemplateAdapter.readTemplateBytes(InputStream)`（唯一定义点）；读路径流保护收纳为 `ExcelReaderAdapter` 的私有静态内部类 `NonClosingInputStream`（不新增文件）。T01 仅包含：`ExcelErrors` 删除 `xlsNotSupported()`、`invalidTemplate(Throwable)` 收符为唯一带 cause 分支（场景 16）；`ExcelTemplateAdapter` 新增 `readTemplateBytes` 并去掉显式 `excelType(XLSX)`。
- **不需要的「基础设施」**：不新增依赖或构建配置（`pom.xml`、Java 8 编译配置不变；仍仅 `easyexcel:3.3.2` optional + `junit:4.13.2` test）；不新增配置类、SPI、日志绑定、测试框框或资源文件；`ExcelDeps` 依赖探测（唯一 `Class.forName` 点）复用不改；`RowMapper`（含 `toCellValue` / `templateValues`）已在上一轮完成，本次不改；`ArchitectureBoundaryTest` 本次不改。
- **版本纪律**：保持 `1.0.0-SNAPSHOT`，不新建版本条目；`CHANGELOG.md` 在当前 `[1.0.0]` 条目内修订。

### 13.3 有序任务列表（依赖为硬前置；同层任务可并行）

| 任务 | 内容与完成判据 | 依赖 | 覆盖 GWT / AC |
| --- | --- | --- | --- |
| **T01 生产代码：错误工厂精简与模板字节读取** | ① `ExcelErrors`：删除 `xlsNotSupported()`；`invalidTemplate(Throwable)` 仅保留带 cause 分支，消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`（`{causeMsg}` = 最内层原始异常的 `getMessage()`；cause 必非 null）；其余场景 1–13、17–22 工厂及消息不变。`ExcelErrors` 继续是全部 `excel: ` 消息唯一定义点。② `ExcelTemplateAdapter`：新增 `public static byte[] readTemplateBytes(InputStream in)`（Java 8 手写循环读全量，不用 `readAllBytes`；`IOException` / 运行时异常 → `ExcelErrors.io("template read", e)` 场景 22；不关闭 `in`）；构造器中删除 `.excelType(ExcelTypeEnum.XLSX)` 及不再使用的 `ExcelTypeEnum` import（保留 `.autoCloseStream(false)`）；Sheet 定位、`fill`、`finish` 不变。判据：`mvn -q compile` 通过；`ExcelFormatDetector` 不再被引用（与 T02 同时完成后）；零新建消息字面量。 | T00 | 前置（GWT-T23 / T24 / T26）；AC-08 / AC-18 / AC-24 |
| **T02 生产代码：读入恢复自动识别与流保护、写侧去锁定** | ① `ExcelReaderAdapter`：删除 `ExcelFormatDetector.guardRead` 调用与 import；`stream(...)` 以私有静态内部类 `NonClosingInputStream extends FilterInputStream`（`close()` 空操作）包装调用方 `in` 后交 `EasyExcelFactory.read(nonClosing).headRowNumber(0).autoCloseStream(false).registerReadListener(listener).sheet(0).doRead()`（不指定任何格式）；`catch` 逻辑不变：`ExcelException` 原样抛出，其余 `RuntimeException` 经 `findIoCause`（沿 cause 链取最内层 `IOException`，无则取原始异常 `e`）包装场景 6；javadoc 去掉「读前拒绝 `.xls`」。② `ExcelWriterAdapter`：删除 `.excelType(ExcelTypeEnum.XLSX)` 及 import，保留 `.autoCloseStream(false)`，其余（表头时机、多次 `write`、`finish` 幂等、不关闭 `out`）不变。③ **删除** `src/main/java/cn/hg/aifei/excel/internal/easyexcel/ExcelFormatDetector.java`。判据：`mvn -q compile` 通过；全仓库无 `ExcelFormatDetector` / `guardRead` / `readXlsxTemplate` / `xlsNotSupported` 引用（测试和文档由 T04–T07 清除）。 | T01 | GWT-T21 / T22 / T25；AC-05 / AC-06 / AC-22 |
| **T03 公共 API javadoc 口径恢复** | `Excel`：`read` 两重载、`writer`、`template`、`fill`、`finish`/`close` 的 javadoc 恢复为「`.xls` / `.xlsx` 由底层库按文件内容自动识别」「模板格式交 EasyExcel 处理（当前仅 OOXML 模板可填充，其他模板失败统一 `ExcelException`）」「默认产出由底层库决定（当前 `.xlsx`）」；删除「仅支持 `.xlsx`」「`.xls` 抛 `ExcelException`」等旧口径；保留流所有权（不关闭调用方流）、非线程安全、模板非流式内存模型说明。`ExcelKit`：`readAll` 口径同步（`.xls` / `.xlsx` 自动识别）；`fillTemplate` 模板格式口径同 `Excel.template`。**公共方法签名、参数顺序、私有构造、`batchSize` 默认 1000、`fillTemplate` 行为均不变**。判据：`PublicApiContractTest` 全绿；源码不再出现「仅支持 `.xlsx`」「`.xls` 拒绝」字样。 | T02 | GWT-T26 / T27；AC-02 / AC-07 / AC-23 |
| **T04 测试迁移：样本与读用例恢复** | ① `support/SampleFactory`：`xls(rows)` 注释恢复为「真实 `.xls` 样本（`ExcelTypeEnum.XLS` 现场生成），供读取回归与 `.xls` 模板失败用例共用」；`xlsx` / 模板生成方法不变。② `support/OrderRow`：注释去掉「拒绝用例」字样（仅注释，字段不变）。③ `ExcelReadTest`：**恢复** `read_xls_deliversRows`（GWT-T21：`ExcelKit.readAll`、`Excel.read` 两参 / 四参对真实 `.xls` 均成功，行数 / 顺序 / 逐字段值一致，批次与末批兜底规则一致，三入口入参流未关闭）；新增非 mark 流读 `.xls` / `.xlsx` 用例（从已删除的 `XlsRejectionTest` 迁入）；新增空内容、截断 `.xls` 统一场景 6 且 cause 非空、非裸内核异常用例；`read_prefixIoFailure_wrappedAsIoErrorWithCause` 保留（改为读取期 `IOException` 经 `findIoCause` 还原包装，断言消息与 cause）；注释去掉「仅 `.xlsx` 可读」；保留全部 `.xlsx` 回归用例。④ `AnnotationMappingTest`：恢复 `xlsSample_isReadable`（真实 `.xls` 样本读回行与字段一致）；其余映射用例不变。⑤ **删除** `src/test/java/cn/hg/aifei/excel/XlsRejectionTest.java`。判据：`mvn -q test-compile` 无 `ExcelFormatDetector` / 场景 14 引用；T04 用例全绿。 | T02 | GWT-T21 / T22；AC-05 / AC-22 / AC-24 |
| **T05 测试迁移：模板与异常用例** | ① `TemplateExportTest`：保留 `.xlsx` 模板全部成功用例（GWT-T01/02/03/05/09/10 成功/11）；若有依赖场景 14/`ExcelFormatDetector` / `.xlsx` 硬锁字样的注释与断言则删除；**新增 GWT-T23 失败路径**：真实 `.xls` 模板经 `Excel.template`（`fill`+`finish`）与 `ExcelKit.fillTemplate` 两个入口，创建会话时抛 `ExcelException`（场景 16，消息逐字等于 §7.5 场景 16，cause 非空且最内层为 POI `OLE2NotOfficeXmlFileException`），不含旧拒绝消息，`out` 0 字节，模板流与输出流未关闭。② `TemplateExceptionTest`：**删除** `template_xlsBytes_rejectedWithScene14MessageAndZeroOutput` 及一切场景 14 / 场景 15（无 cause 消息）旧断言；**改写** `template_nonExcelBytes_...` 为场景 16 新消息（cause 非空）；补空模板、截断 `.xlsx` 均场景 16 且 `out` 0 字节、流未关闭；保留场景 17–22 全部用例与断言。③ `ExcelExceptionTest`：移除 `xlsNotSupported` / 场景 14 / 场景 15 旧断言；场景 16 消息改为 `excel: template is not a valid excel file, cause: ...` 并断言 cause 为最内层原始异常；保留其余消息与隔离类加载用例。判据：`mvn -q test-compile` 通过；测试中不再出现 `only .xlsx is supported` / `not a valid .xlsx` / 场景 14、15 旧断言。 | T01、T02 | GWT-T23 / T24；AC-08 / AC-18 / AC-19 / AC-20 |
| **T06 契约测试与构建门禁核对** | `PublicApiContractTest`：仅从 class major 52 检查清单移除 `ExcelFormatDetector.class`（已删除），其余断言（根包精确 5 类型、`Excel` 10 公共方法 / 2 私有构造、`ExcelKit` 5 公共方法 / 1 私有构造、无格式选择参数、pom 依赖不变）不变。同时执行（不改文件）：`ArchitectureBoundaryTest` 14 例全绿（删除 `ExcelFormatDetector` 后无任何一例受影响；若实际运行失败，路由回 T01/T02 修代码，不得改门禁）；`mvn dependency:tree` 对比 §10.2 允许清单。判据：两类测试全绿。 | T04、T05 | GWT-T25 / T28；AC-01 / AC-02 / AC-10 / AC-21 |
| **T07 文档与 demo 文案口径恢复** | 按 PRD R2-04 / R2-05、GWT-T26 / T27：① 模块 `README.md`：恢复「支持 `.xls` / `.xlsx`，由底层库按文件签名（内容）自动识别」口径；删除首部 BREAKING CHANGE 块与迁移步骤；流所有权段恢复为「不关闭调用方流（含 `.xls` 读取路径）」；模板导出章节保留功能说明（占位符评级、多批追加、空列表、null 语义、非流式内存模型），模板格式仅按实证说明：「模板格式交 EasyExcel 处理；当前 3.3.2 下可填充 `.xlsx`（OOXML）模板，`.xls` 模板交内核处理失败统一 `ExcelException`」，**不写「模板仅支持 `.xlsx`」「`.xls` 模板一律拒绝」，也不承诺 `.xls` 模板填充**；异常段同步场景 16 新消息（不含 `.xlsx` 限定）；能力边界删除「任何形式的 `.xls` 支持」，改为「新增 `.xls` 写出能力 / 格式选择参数」「`.xls` 模板填充补齐」；FAQ 恢复「`.xls` / `.xlsx` 由内核自动识别；默认导出 `.xlsx`」。② `AGENTS.md`：唯一定义点删除 `ExcelFormatDetector`，负责补「模板字节读取 `ExcelTemplateAdapter.readTemplateBytes`」与「读流忝不关闭包装 `ExcelReaderAdapter.NonClosingInputStream`」；格式口径恢复自动识别（含模板实证口径）；异常总数修正为 §7.5 实际场景（场景 14、15 撤销）；清单与门禁描述同步（与 §7.5 逐字一致）。③ `CHANGELOG.md` 当前 `[1.0.0]` 条目：删除「BREAKING CHANGE / 不再支持 `.xls` / 仅支持 `.xlsx` / 另存为 `.xlsx` 迁移」表述；「新增」保留模板导出（模板格式按实证口径）与平常读写；可在当前条目内注明本次修订（不新建版本条目）；保留 POI 4.1.2 已知问题说明；版本仍 `1.0.0-SNAPSHOT`。④ 仓库根 `README.md`：与 aifei-excel 相关的能力 / 口径恢复 “`.xls` / `.xlsx` 自动识别、模板导出仅模板为 `.xlsx`”（不承诺 `.xls` 模板）。⑤ `../aifei-excel-demo/src/main/webapp/view/excel/index.html`：第 17 行恢复为「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」，第 41 行同步，第 45 行 `accept=".xlsx"` 恢复 `accept=".xlsx,.xls"`。demo 其他文件不改。判据：现行文档（除历史只读章节与设计 / 测试留痕外）无「不再支持 `.xls`」「仅支持 `.xlsx`」「`.xls` 拒绝」「破坏性变更」残留。 | T03 | GWT-T26 / T27；AC-12 / AC-14 / AC-23 |
| **T08 全量验证与测试台账回填** | 在 `aifei-excel/` 执行 `mvn clean verify`，判据 `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；核对测试计数并更新 `docs/testing.md`：用例总数与测试类表（删 `XlsRejectionTest`，恢复 `ExcelReadTest` / `AnnotationMappingTest` 的 `.xls` 用例，`.xls` 模板失败用例入 `TemplateExportTest` / `TemplateExceptionTest`）、AC ↔ 用例 ↔ 结果台账（GWT-T21–T28 每条至少一条实测用例，旧 GWT-T01–T20 中被撤销项标注已撤销）、离线样本现场生成说明、门禁计数；清点 `git status` 确认仅本节归属文件变更、无二进制样本、无 `target/` 临时验证文件残留（清理 `target/exp/` 与 `target/cp.txt` 等）；执行 `mvn dependency:tree` 与 `javap` 抽查并记录结果到交付说明；若发现缺陷或设计偏差，不改他人归属文件，回退 / 路由到对应任务（设计偏差回 T00）。 | T04、T05、T06、T07 | GWT-T28；AC-13 / AC-24 |

### 13.4 文件归属总表（每个文件恰好一个任务）

| 任务 | 文件（相对 `aifei-excel/`，特别注明者除外） | 变更 | 说明 |
| --- | --- | --- | --- |
| T00 | `docs/design.md` | 修改 | 本设计定稿（架构师已完成；开发不改） |
| T01 | `src/main/java/cn/hg/aifei/excel/internal/easyexcel/ExcelErrors.java` | 修改 | 删 `xlsNotSupported()`；`invalidTemplate(Throwable)` 改为唯一场景 16 消息 |
| T01 | `src/main/java/cn/hg/aifei/excel/internal/easyexcel/ExcelTemplateAdapter.java` | 修改 | 新增 `readTemplateBytes`；去掉 `excelType(XLSX)` |
| T02 | `src/main/java/cn/hg/aifei/excel/internal/easyexcel/ExcelReaderAdapter.java` | 修改 | 删 `guardRead`；加 `NonClosingInputStream` 内部类 |
| T02 | `src/main/java/cn/hg/aifei/excel/internal/easyexcel/ExcelWriterAdapter.java` | 修改 | 去掉 `excelType(XLSX)`（仅保留 `autoCloseStream(false)`） |
| T02 | `src/main/java/cn/hg/aifei/excel/internal/easyexcel/ExcelFormatDetector.java` | **删除** | 格式探测 / 拒绝与 ZIP 校验逻辑全部不再需要 |
| T03 | `src/main/java/cn/hg/aifei/excel/Excel.java` | 修改 | 仅 javadoc（自动识别、模板格式交内核、默认输出）；签名与行为不变 |
| T03 | `src/main/java/cn/hg/aifei/excel/ExcelKit.java` | 修改 | 仅 javadoc（`readAll` / `fillTemplate` 口径） |
| T04 | `src/test/java/cn/hg/aifei/excel/support/SampleFactory.java` | 修改 | 恢复 `xls` 样本用途注释 |
| T04 | `src/test/java/cn/hg/aifei/excel/support/OrderRow.java` | 修改 | 仅注释 |
| T04 | `src/test/java/cn/hg/aifei/excel/ExcelReadTest.java` | 修改 | 恢复 `.xls` 读用例；非 mark 流与损坏 `.xls` 场景 6；注释恢复 |
| T04 | `src/test/java/cn/hg/aifei/excel/AnnotationMappingTest.java` | 修改 | 恢复 `xlsSample_isReadable` |
| T04 | `src/test/java/cn/hg/aifei/excel/XlsRejectionTest.java` | **删除** | `.xls` 拒绝用例不再存在；非 mark 流用例迁入 `ExcelReadTest` |
| T05 | `src/test/java/cn/hg/aifei/excel/TemplateExportTest.java` | 修改 | 保留 `.xlsx` 成功用例；新增 `.xls` 模板失败（场景 16）用例 |
| T05 | `src/test/java/cn/hg/aifei/excel/TemplateExceptionTest.java` | 修改 | 删场景 14/15 旧断言；场景 16 新消息与空模板用例 |
| T05 | `src/test/java/cn/hg/aifei/excel/ExcelExceptionTest.java` | 修改 | 移除 `xlsNotSupported` / 场景 14/15；场景 16 新消息 |
| T06 | `src/test/java/cn/hg/aifei/excel/PublicApiContractTest.java` | 修改 | class major 52 清单移除 `ExcelFormatDetector.class` |
| T07 | `README.md` | 修改 | 恢复 `.xls` / `.xlsx` 自动识别口径；撤 BREAKING CHANGE；模板章节保留功能、格式按实证 |
| T07 | `AGENTS.md` | 修改 | 唯一定义点、格式口径、异常与门禁描述同步 |
| T07 | `CHANGELOG.md` | 修改 | 当前 `[1.0.0]` 条目移除破坏性变更 / 仅 `.xlsx` 表述 |
| T07 | 仓库根 `README.md`（`../README.md`） | 修改 | aifei-excel 能力 / 口径恢复 |
| T07 | `../aifei-excel-demo/src/main/webapp/view/excel/index.html` | 修改 | 文案恢复；`accept=".xlsx,.xls"` |
| T08 | `docs/testing.md` | 修改 | 实测计数、测试类表、用例清单、GWT-T21–T28 台账、离线样本与门禁计数 |

### 13.5 明确不改动文件（任何任务不得顺手修改）

- 构建与依赖：`pom.xml`（不新增/升级依赖、不改 Java 8 配置、不加插件）、`aifei-excel-demo/pom.xml`、`aifei-excel-demo/README.md`、`aifei-excel-demo/src/main/java/**`（含 `ExcelDemoService`）。
- 生产代码：`src/main/java/cn/hg/aifei/excel/ExcelException.java`、`ExcelColumn.java`、`ExcelIgnore.java`、`internal/easyexcel/ExcelDeps.java`、`BatchReadListener.java`、`FieldMeta.java`、`RowMapper.java`；不新增任何 `src/main/resources` 文件或 `META-INF/services`。
- 测试代码：`ArchitectureBoundaryTest.java`（14 例逐字保留，不得放宽；删除 `ExcelFormatDetector` 不需要修改它）、`ExcelKitTest.java`（其 `.xlsx` 回归用例不变，`readAll` 对 `.xls` 的新增用例归 `ExcelReadTest`）、`ExcelWriteTest.java`（现有 `PK` 与读回断言已覆盖 GWT-T25；若实际存在 `excelType` 硬锁断言则归 T05 同步，但本设计核对为不需改）、`support/UserRow.java`、`support/IndexedRow.java`。
- 其他：`docs/prd.md`（需求事实来源，只读）；仓库根 `AGENTS.md`、`.codebuddy/**`。不提交任何 `.xlsx` / `.xls` 二进制或生成样本。

### 13.6 GWT → 任务 / 测试类 对照

| GWT | 主任务 | 用例 / 验证落点 |
| --- | --- | --- |
| GWT-T21 | T04 | `ExcelReadTest`（`read_xls_deliversRows` + 非 mark 流）+ `ExcelKitTest`（不改，`readAll` 三入口中的 `Excel.read` 在 `ExcelReadTest`） |
| GWT-T22 | T04 | `ExcelReadTest` + `ExcelKitTest` + `AnnotationMappingTest`（`.xlsx` 回归） |
| GWT-T23 | T05 | `TemplateExceptionTest` + `TemplateExportTest`（`.xls` 模板经内核失败 → 场景 16，保留 cause，不含旧拒绝消息，流未关闭） |
| GWT-T24 | T05 | `TemplateExceptionTest`（非 Excel / 空 / 截断 `.xlsx` → 场景 16，消息逐字、cause 非空、流未关闭） |
| GWT-T25 | T02（行为）+ T06（契约） | `ExcelWriteTest` + `ExcelKitTest`（不改，回归）+ `PublicApiContractTest`（无格式参数） |
| GWT-T26 | T07 | 五份文档 + 根 `README.md` + demo 页面内容检查（文本扫描） |
| GWT-T27 | T07 | `README.md` 模板章节 + `CHANGELOG.md` 当前条目检查 |
| GWT-T28 | T08 | `mvn clean verify` 报告 + `docs/testing.md` 实测计数（同时回归旧 GWT-T01–T20 中保留项） |

> 旧 GWT-T01–T15（模板导出与公共面）保留，由 `TemplateExportTest` / `TemplateExceptionTest` / `PublicApiContractTest` 等既有用例继续覆盖；GWT-T16、T17（`.xls` 读拒绝）与 GWT-T19（仅 `.xlsx` 文档）被 PRD §22.3 撤销，由 GWT-T21 / T26 / T27 取代；GWT-T20 由 GWT-T28 承接。旧 GWT-T07、T08 的核心约束（统一 `ExcelException`、保留 cause、不泄漏裸 POI 异常）已并入 GWT-T23 / T24。

---

## 14. 验收标准（AC）

| # | 判定条件 | 验证通道 | 对应 GWT/P0 |
| --- | --- | --- | --- |
| AC-01 | 根包顶层公共类型集合恰等于 `Excel`/`ExcelKit`/`ExcelException`/`ExcelColumn`/`ExcelIgnore`（精确 5，模板导出不新增根包类型） | 门禁 ⑤ `publicSurfaceExact` + ⑥ | GWT-T14 / ① |
| AC-02 | 公共签名只含 JDK + 本模块类型；零第三方 / 零框架类型；无 checked `throws`；公共入口无格式选择参数；`Excel` 10 公共方法、`ExcelKit` 5 公共方法签名不变 | 门禁 ⑥ + `PublicApiContractTest` | GWT-T14 / T25 / ① |
| AC-03 | `@ExcelColumn` 仅 `value`/`index`；`@ExcelIgnore` 无属性；无 `converterClass` / 无 SPI | 门禁 ⑨⑪ | ②⑥ |
| AC-04 | 注解映射：默认字段名 / `value` 表头 / `index` 优先 / ExcelIgnore 排除 / 重复 index 与重复表头报错（模板映射同源 §6.6） | `AnnotationMappingTest` + `TemplateExportTest` | GWT-T05 / ② |
| AC-05 | 流式读分批回调（默认 1000）、末批兜底、回调异常包装、`O(batchSize)` 内存边界、读后不关流；`.xls` / `.xlsx` 由内核按内容自动识别（真实 `.xls` 读回、非 mark 流可读） | `ExcelReadTest` + `AnnotationMappingTest` + 内存边界用例 | GWT-T21/T22/T18 / ③④⑤ |
| AC-06 | 流式写同实例多次追加、表头时机、finish 幂等、不关流、默认产出由内核决定（当前 `.xlsx`，`PK` 起始）且可读回；写侧不做格式拦截 | `ExcelWriteTest` + `ExcelKitTest` | GWT-T25/T18 / ③⑤ |
| AC-07 | `readAll` 空结果空 `List`、小文件全量（`.xls` / `.xlsx` 均可）、javadoc/README 注明内存边界；`write` / `fillTemplate` 语法糖一致 | `ExcelKitTest` + `ExcelReadTest` + `TemplateExportTest` + 文档检查 | GWT-T21 / T26 / ③⑨ |
| AC-08 | 异常三段（参数/IO/解析转换）逐字消息（场景 1–13、16–22；旧场景 14、15 已撤销，旧 `.xls` 拒绝消息 `excel: only .xlsx is supported, .xls is no longer supported` 与 `template is not a valid .xlsx file` 在源码 / 测试 / 文档正文均不再出现）、cause 保留、唯一构造点 `ExcelErrors`、依赖缺失可读失败 | `ExcelExceptionTest` + `TemplateExceptionTest` + `ExcelReadTest` + 门禁 ⑬ | GWT-T04/T06/T13/T23/T24 / ⑤ |
| AC-09 | 仅 `easyexcel:optional` + `junit:test`；无新增依赖 / 无 Spring / JDBC / 日志绑定；全传递项 optional | 门禁 ②④⑦ + `dependency:tree`（§10.2） | GWT-T15 / ⑥ |
| AC-10 | Java 8：全 class major 52（含 `ExcelTemplateAdapter` / `ExcelReaderAdapter` 等；不再含已删除的 `ExcelFormatDetector`）；无 Java 8 后语法 / API | pom 1.8 + 门禁 ⑧ + `javap` 抽查 | GWT-T14/T15/T28 / ⑥⑧ |
| AC-11 | 架构门禁 14 例全绿（`ArchitectureBoundaryTest` 本次不改）；根 `AGENTS.md` 无需新增例外登记 | `mvn test -Dtest=ArchitectureBoundaryTest` | GWT-T15/T28 / ⑥ |
| AC-12 | demo：端口 18150、既有 5 端点、上传解析/一次性导出/流式导出真实可用、页面零外网请求；上传接受 `.xls` / `.xlsx`（内核自动识别），页面文案与选择器恢复 xls / xlsx 口径 | §12.2 / §12.3 | ⑦ |
| AC-13 | `aifei-excel/` 内 `mvn clean verify` = 0 failure / 0 error / 0 skipped，计数与 `docs/testing.md` 一致 | 构建日志 | GWT-T28 / ⑧ |
| AC-14 | 文档五件齐备同步（README / design / testing / AGENTS / CHANGELOG 当前 `1.0.0` 条目）+ 根 README 模块总览同步；恢复「`.xls` / `.xlsx` 由内核按文件签名自动识别」口径，无 BREAKING CHANGE / 仅 `.xlsx` / `.xls` 拒绝残留（历史只读章节与设计流痕除外）；模板章节保留功能说明且格式按实证口径 | 文件检查 + 内容检查 | GWT-T26/T27 / ⑨ |
| AC-15 | 模板列表填充：`.xlsx` 模板 + 行模型列表 → 填充 → `finish` → 输出以 `PK` 起始、读回行数/顺序/字段值一致、静态表头存在 | `TemplateExportTest` | GWT-T01 |
| AC-16 | 同会话多批追加按序合并、表头不重复；空列表不抛异常、输出合法、读回 0 数据行且静态内容保留 | `TemplateExportTest` | GWT-T02 / T03 |
| AC-17 | 模板入参 null / 列表含 null 元素逐字抛参错且 `out` 0 字节；占位符按字段名原样匹配（`@ExcelColumn.value/index` 不改名、排除字段不输出、字段 null 留空）；不支持类型与重复 index 复用写侧消息 | `TemplateExceptionTest` + `TemplateExportTest` | GWT-T04 / T05 / T06 |
| AC-18 | 模板格式交内核：真实 `.xls` 模板、非 Excel 字节、空模板、截断/损坏 `.xlsx` 均在创建会话时统一抛场景 16（消息逐字 `excel: template is not a valid excel file, cause: {causeMsg}`，cause 为最内层原始异常）、`out` 0 字节、非裸 POI / 内核异常；指定不存在 `sheetName` 场景 17 | `TemplateExceptionTest` + `TemplateExportTest` | GWT-T23 / T24 |
| AC-19 | 输出默认由内核决定（当前 `.xlsx`，`PK` 起始、可读回；无输出格式参数）；模板流与输出流成功/失败路径均未关闭；建会话 `out` 0 字节；`finish`/`close` 幂等；结束后 `fill` 场景 18；会话混用场景 19/20 | `TemplateExportTest` + `TemplateExceptionTest` + `PublicApiContractTest` | GWT-T23 / T25 / T11 |
| AC-20 | 缺 EasyExcel 时模板入口抛场景 12、非 `NoClassDefFoundError`、`out` 0 字节；模板填充/finish 期 IO 或转换异常包装保留 cause（场景 6/13） | `TemplateExceptionTest`（隔离类加载） | GWT-T12 / T13 |
| AC-21 | 公共面/依赖/字节码：公共签名零第三方/框架、无 checked `throws`、方法集合与 §5 逐字一致；依赖不变；全部 class major 52；门禁 14 例不放宽 | `ArchitectureBoundaryTest` + `PublicApiContractTest` + `dependency:tree` + `javap` | GWT-T14 / T15 |
| AC-22 | `.xls` 读入恢复：`ExcelKit.readAll`、`Excel.read` 两参 / 四参对真实 `.xls` 均成功读回、值与样本一致、分批规则一致、不关闭入参流（含非 mark 流）；损坏 / 空 / 截断 `.xls` 统一场景 6 保留 cause；`.xlsx` 全部读写入口无回归 | `ExcelReadTest` + `AnnotationMappingTest` + `ExcelWriteTest` + `ExcelKitTest` | GWT-T21 / T22 / T18 |
| AC-23 | 文档同步：README / design / testing / AGENTS / CHANGELOG 当前条目与根 README、demo 页面文案恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」口径，无破坏性变更 / 仅 `.xlsx` / `.xls` 拒绝残留；README 保留模板用法与格式实证口径 | 文件内容检查 | GWT-T26 / T27 |
| AC-24 | 全量回归：`mvn clean verify` 0/0/0/0，测试计数更新且与 `docs/testing.md` 一致；本次 GWT-T21–T28 与既有模板导出 GWT-T01–T20 每条至少一条用例对应 | 构建日志 + 测试报告 + `docs/testing.md` | GWT-T28 |
| AC-25 | GWT-T21 实测：现场生成的真实 `.xls` 样本（`ExcelTypeEnum.XLS` 写出）经 `ExcelKit.readAll`、`Excel.read` 两参、`Excel.read` 四参三入口均不抛异常；行数 / 顺序 / 逐字段值与样本一致；两参 / 四参分批次数与末批兜底符合既有规则；三入口入参流未关闭 | `ExcelReadTest`（含非 mark 流） | GWT-T21 |
| AC-26 | GWT-T22 实测：真实 `.xlsx` 样本经 `ExcelKit.readAll` / `Excel.read` 两参 / 四参读取与旧 P0 行为一致、无回归；`.xls` 与 `.xlsx` 走同一自动识别路径，模块源码无格式分支拒绝 | `ExcelReadTest` + `ExcelKitTest` + `AnnotationMappingTest` | GWT-T22 |
| AC-27 | GWT-T23 实测：真实 `.xls` 内容作为模板输入流经 `Excel.template` + `fill` + `finish` 与 `ExcelKit.fillTemplate` 均抛 `ExcelException`（场景 16 消息逐字、cause 非空且最内层为 POI `OLE2NotOfficeXmlFileException`），不出现旧拒绝消息，模板流与输出流未关闭；源码 / 异常 / 输出均无 `excel: only .xlsx is supported, .xls is no longer supported` | `TemplateExportTest` + `TemplateExceptionTest` | GWT-T23 |
| AC-28 | GWT-T24 实测：非 Excel 字节（`not an excel`）、空模板、截断 / 损坏 `.xlsx` 模板均抛 `ExcelException`（场景 16，消息逐字，cause 非空），不泄漏裸 `IllegalArgumentException` / POI 异常，不静默成功；模板流与输出流未关闭 | `TemplateExceptionTest` | GWT-T24 |
| AC-29 | GWT-T25 实测：`Excel.writer` + `write` + `finish`/`close`、`ExcelKit.write` 均不被格式拦截；产出以 `PK`（`50 4B 03 04`）起始、可被读 API 读回且逐字段一致；`out` 未关闭；公共写入口无格式 / 类型选择参数、未新增 `.xls` 输出参数 | `ExcelWriteTest` + `ExcelKitTest` + `PublicApiContractTest` | GWT-T25 |
| AC-30 | GWT-T26 实测：模块 `README.md`、`AGENTS.md`、`CHANGELOG.md`、仓库根 `README.md`、demo 页面均恢复「支持 `.xls` / `.xlsx`，由内核按文件签名自动识别」口径；`CHANGELOG.md` 当前 `[1.0.0]` 条目无 BREAKING CHANGE / 不再支持 `.xls` / 仅支持 `.xlsx` / 另存为 `.xlsx` 迁移表述；版本仍 `1.0.0-SNAPSHOT`；现行文档无「不再支持 `.xls`」「仅支持 `.xlsx`」「`.xls` 拒绝」「破坏性变更」残留（历史只读章节与设计 / 测试留痕除外） | 文件扫描与内容检查 | GWT-T26 |
| AC-31 | GWT-T27 实测：`README.md` 模板章节与 `CHANGELOG.md` 当前条目仅按 EasyExcel 3.3.2 实际支持范围说明模板格式（不写「模板仅支持 `.xlsx`」「`.xls` 模板一律拒绝」，不承诺 `.xls` 模板填充）；模板功能说明（占位符、多批追加、空列表 / null 语义、流所有权、会话生命周期、非流式内存模型）保留 | 文件内容检查 | GWT-T27 |
| AC-32 | GWT-T28 实测：`mvn clean verify` = `Failures: 0 / Errors: 0 / Skipped: 0`、`BUILD SUCCESS`；模板导出既有功能、公共 API 契约（根包精确 5 类型、签名零第三方 / 框架、无 checked `throws`、依赖三项不变、class major 52、门禁 14 例）无回归；`.xlsx` 读写回归通过；GWT-T21–T27 对应新增 / 调整用例通过；测试计数与 GWT 映射同步至 `docs/testing.md` | `mvn clean verify` + `docs/testing.md` | GWT-T28 |

---

## 15. 历史与变更记录（留痕，不删除）

> 本章保留设计演进历史，仅供追溯；当前有效契约以正文（引言、§1–§14）为准。

| 时间 / 增量 | 内容 | 状态 |
| --- | --- | --- |
| 初版 | 根包精确 5 公共类型、流式读（分批回调）、流式写（同流多次追加）、`.xls` / `.xlsx` 由 EasyExcel 自动识别、注解映射、三段异常、架构门禁 14 例 | 读写与格式口径继续有效 |
| 第一次增量（模板导出 + `.xls` 退出） | 新增模板导出 API（`Excel.template` / `fill` / `ExcelKit.fillTemplate`）与 `ExcelTemplateAdapter` / `ExcelFormatDetector`；当时将格式契约收紧为「仅支持 `.xlsx`」：读入口与模板入口对 `.xls` 拒绝（场景 14 消息 `excel: only .xlsx is supported, .xls is no longer supported`；场景 15 无 cause 消息 `excel: template is not a valid .xlsx file`），写侧显式 `excelType(XLSX)`，文档标为 BREAKING CHANGE 并要求将 `.xls` 另存为 `.xlsx` | **格式强约束部分已被第二次增量撤销**；模板导出功能与公共 API 继续有效 |
| 第二次增量（本次，PRD §22–§28） | 用户指示「取消掉硬需求：不再支持 `.xls`；因为这个可以交给 EasyExcel 自动处理」。撤销 `.xls` 拒绝：删除 `ExcelFormatDetector` 与 `ExcelErrors.xlsNotSupported()`；读路径改为 `NonClosingInputStream` 包装 + 内核自动识别（实证 `.xls` 可读；`POIFSFileSystem` 会关闭入参流，需关闭抑制包装）；模板字节读取移入 `ExcelTemplateAdapter.readTemplateBytes`，构建器不指定 `excelType`（实证 `.xls` 模板在默认 OOXML 模板路径下创建会话时失败，统一场景 16 保留 cause；唯一支持 `.xls` 模板的方式是显式 `excelType(XLS)`，与「格式交内核、不做格式硬判断」冲突，故不采用）；场景 14、15 撤销留号；场景 16 消息定稿为 `excel: template is not a valid excel file, cause: {causeMsg}`（去掉 `.xlsx` 限定）；写侧去掉显式 `excelType(XLSX)`（默认仍由内核产出 `.xlsx`）；公共方法签名不变，仅 javadoc 与文档恢复「支持 `.xls` / `.xlsx`，内核自动识别」口径，撤销 BREAKING CHANGE；版本保持 `1.0.0-SNAPSHOT` | 当前有效 |

---

> **一句话总览**：`io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT` 单模块 —— 根包 **精确 5 个公共类型**（`Excel` 流式/模板门面 / `ExcelKit` 一次性便捷门面含 `fillTemplate` / `ExcelException` / `@ExcelColumn` / `@ExcelIgnore`）+ `internal.easyexcel` 非承诺适配层。读 = SAX 逐批回调（`batchSize` 默认 1000、内存 `O(batchSize)`），写 = 同会话多次追加（`finish` 收尾，默认产出由内核决定，当前 `.xlsx`），模板导出 = 模板占位符列表填充（`Excel.template` 多批 `fill` 会话 + `ExcelKit.fillTemplate` 一次入口，固定 `forceNewRow=true`，非流式内存模型；模板格式交内核，当前 3.3.2 可填充 `.xlsx` 模板，`.xls` 模板经内核失败统一 `ExcelException` 保留 cause）；**文件格式识别与处理全部交 EasyExcel 3.3.2 内核：读入 `.xls` / `.xlsx` 由内核按内容自动识别，模块不自行判定格式、不前置拒绝 `.xls`、不输出格式拒绝消息**（`NonClosingInputStream` 保护调用方流不被 `.xls` 路径关闭）；注解做表头名/列序/排除映射，模板占位符按字段名原样匹配；仅内置类型转换、无 SPI；三段异常统一收敛且保留 cause（场景 14、15 撤销留号）。唯一第三方 `easyexcel:3.3.2` 为 `optional`，零 `cn.aifei` 依赖，零 Plugin / 零配置键 / 零 `cn.aifei.*` / 零 DB / 零 Web 面 / 零日志绑定。示例工程 `aifei-excel-demo` 端口 18150 真实可跑（上传解析接受 `.xls` / `.xlsx` + 两种导出），不发布。
