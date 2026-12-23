# aifei-excel 设计文档

本文是 `aifei-excel` 的设计事实来源：公共 API 契约、注解映射、内部结构、异常语义、架构门禁、依赖与构建、测试策略及基线验收以本文为准。面向使用者的用法见 `README.md`，开发约束见 `AGENTS.md`，测试用例清单见 `docs/testing.md`。

- 坐标：`io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.excel`
- 技术基线：Java 8（`source` / `target` = `1.8`，语法与 API 双约束；主 JAR 全部 class major = 52）
- 唯一第三方依赖：`com.alibaba:easyexcel:3.3.2`（`optional`）；模块不依赖 `aifei`，源码零 `cn.aifei.*` 引用
- 根包公共类型：精确 **5 个**（`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`）
- 格式口径：格式识别与处理交唯一内核 EasyExcel 3.3.2。读入 `.xls` / `.xlsx` 由内核按文件内容自动识别；模板格式交内核处理（当前 3.3.2 可填充 `.xlsx` 模板，`.xls` 模板交内核处理并在创建会话时失败，统一抛 `ExcelException` 并保留最内层 cause）；公共写 API 无格式选择参数，默认产出由内核决定（当前 `.xlsx`，ZIP 签名 `PK` 起始）；损坏 / 非法内容统一 `ExcelException` 并保留 cause。模块不自行判定格式、不前置拦截、不输出格式拒绝消息。

---

## 1. 定位与边界

### 1.1 定位

`aifei-excel` 是 aifei 生态的 Excel 读写与模板导出门面库模块（SDK）：业务只认注解行模型与 `InputStream` / `OutputStream`，表头映射、流式分批、一次性便捷读写、模板填充与异常口径由模块统一提供。与 `aifei-oss` 仅经流组合（导入源 / 导出落盘），不产生代码依赖。

| # | 目标 | 落点 |
| --- | --- | --- |
| 1 | 注解表头映射：表头名 / 列序 / 字段排除 | `ExcelColumn` / `ExcelIgnore` + `internal.easyexcel.RowMapper`（唯一映射定义点） |
| 2 | 一次性便捷读：小文件全量读成 `List` | `ExcelUtil.readAll`（§2.1） |
| 3 | 一次性便捷写与模板一次填充：列表一次写、模板一次填充导出 | `ExcelUtil.write` / `ExcelUtil.fillTemplate`（§2.1） |
| 4 | 流式读写与模板会话：分批读回调、同流多次追加写、多批 `fill` 模板会话 | `ExcelUtil.read` / `writer` / `template`（§2.1）+ `ExcelSession`（§2.2）+ `internal.easyexcel` 适配层 |
| 5 | 统一异常：参数 / IO / 解析转换三段收敛并保留 cause | `ExcelException` + `internal.easyexcel.ExcelErrors`（唯一构造点） |
| 6 | 格式交内核：`.xls` / `.xlsx` 自动识别；写侧无格式参数、默认产出由内核决定；模板格式交内核处理 | `ExcelReaderAdapter`（关闭抑制包装）+ `ExcelTemplateAdapter`（模板字节读取与会话） |

### 1.2 公共面收敛纪律（硬约束）

| # | 纪律 |
| --- | --- |
| 1 | 根包 `cn.hg.aifei.excel` 精确 **5 个公共类型**：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`。不得增删、不得改名；变更须先改本文 §2 并过设计决策 |
| 2 | 公共签名零第三方类型、零框架类型：只出现 JDK 类型（`InputStream` / `OutputStream` / `Class` / `List` / `Consumer` / 基本类型 / `String`）+ 本模块类型；不出现 `com.alibaba.*` / `org.apache.poi.*` / `cn.aifei.*`；无文件格式选择参数 |
| 3 | 唯一第三方依赖 `com.alibaba:easyexcel:3.3.2` 为 `optional`（不向下游传递）；`junit:junit:4.13.2` 为 `test`；模块无 `cn.aifei` 依赖 |
| 4 | 无 provider / 无 SPI / 无 `META-INF/services`；不设自定义转换器 SPI，仅用 EasyExcel 内置常用类型转换器 |
| 5 | `internal.easyexcel` 为非承诺实现层：唯一允许引用 EasyExcel / POI 的包；其类型不得出现在任何公共签名 |
| 6 | 每类规则只有一个定义点（§4.2），实现类不得复制规则 |
| 7 | Java 8 语法与 API 双约束；主 JAR class major = 52；零日志绑定、零 DB、零 Web 面 |

> 第 1、2、3、4、7 条由架构门禁 `ArchitectureBoundaryTest`（§6）强制，不得放宽或绕过。

### 1.3 能力边界（本期不做）

| 不做项 | 边界说明 |
| --- | --- |
| 新增 `.xls` 写出能力 / 格式选择参数 | 公共写 API 无格式参数；默认产出由内核决定（当前 `.xlsx`），不承诺 `.xls` 写出 |
| 模块自定义格式探测 / 拦截 / 转换 | 模块不自行识别格式并拦截 `.xls`、不做 `.xls` → `.xlsx` 自动转换、不设兼容开关、不输出格式拒绝消息 |
| `.xls` 模板填充补齐 | 模板格式以 EasyExcel 3.3.2 实际能力为上限：`.xls` 模板交内核处理，在创建会话时失败统一 `ExcelException`（场景 16），不承诺填充 |
| CSV 读写 | 不暴露 CSV API，不承诺 CSV 能力 |
| 模板单值变量 `{字段名}` | 只承诺列表占位符 `{.字段名}` 填充；单值变量不填充 |
| 模板多列表区域 / 嵌套属性占位符 / 表达式 / 自定义占位符语法 | 占位符名与字段名原样严格相等；不支持嵌套路径、多列表联动、表达式、大小写或下划线转换 |
| 公式 / 图片 / 图表 / 富文本 / 批注 / 合并单元格 / 超链接 / 条件格式 / 数据验证 | 只读写单元格标量值；模板只做占位符填充，不解析、不生成、不保证保留或扩展上述结构 |
| 模板低内存流式导出 | 模板填充为对象模型、非流式，内存与模板及产出规模相关，不承诺 `O(batchSize)`；大文件无模板导出用 `ExcelUtil.writer` |
| 加密 / 密码保护 / 数字签名 / 宏（xlsm）模板 | 不处理受保护工作簿或宏模板；此类内容交内核处理，失败统一 `ExcelException`（保留 cause） |
| 自定义转换器 SPI / JSR-303 | 不声明 `converterClass` 等转换器入口；不做字段校验注解 |
| provider / SPI / 多后端 / 独立配置 / Plugin / 命名实例 | 只有 EasyExcel 一条实现路径；无配置键、无 Plugin、无注册表 |
| 多 Sheet 高级编排 | 常规读写默认单 Sheet（读第 0 个 Sheet、写单 Sheet）；模板导出只填充单个目标 Sheet（模板第 0 个或指定 `sheetName`） |
| 流式读的随机访问 / 回退 | 单向逐批读，回调后不可回退，不缓存历史批次 |

---

## 2. 公共 API 契约（根包精确 5 类型）

根包 `cn.hg.aifei.excel` 精确 5 个公共类型，为 §6 门禁 `EXPECTED_ROOT_TYPES_SET` 的唯一事实来源。逐字签名如下（`static` 与否、返回类型、泛型、异常声明不得改动）。所有公共方法均不声明 `throws` 子句（`ExcelException extends RuntimeException`），但 javadoc 必须写全 `@param` / `@return` / `@throws ExcelException`。两类型分工固定：`ExcelUtil` 只出公共 `static` 方法（无状态、无实例方法、不 implements `AutoCloseable`），`ExcelSession` 只出会话公共方法（`write` / `fill` / `finish` / `close`，不出静态入口）。

### 2.1 `ExcelUtil`（唯一无状态静态入口：`public final` + 私有无参构造 + 全 `static`）

```java
public final class ExcelUtil {

    private ExcelUtil() {
    }

    // 一次性全量读（内存 O(行数)，仅小文件）
    public static <T> List<T> readAll(InputStream in, Class<T> type);

    // 流式读（分批回调；.xls / .xlsx 由内核按内容自动识别；两参用默认批大小 1000）
    public static <T> void read(InputStream in, Class<T> type, Consumer<List<T>> batchConsumer);
    public static <T> void read(InputStream in, Class<T> type, int batchSize, Consumer<List<T>> batchConsumer);

    // 一次性写（「writer 会话 + 一批写 + finish」的语法糖）
    public static <T> void write(OutputStream out, Class<T> type, List<T> rows);
    public static <T> void write(OutputStream out, Class<T> type, String sheetName, List<T> rows);

    // 模板一次填充（「模板会话 + 一批填充 + finish」的语法糖）
    public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type, List<T> rows);
    public static <T> void fillTemplate(InputStream templateIn, OutputStream out, Class<T> type,
                                        String sheetName, List<T> rows);

    // 创建 writer 会话（创建时不写 out）
    public static <T> ExcelSession writer(OutputStream out, Class<T> type);
    public static <T> ExcelSession writer(OutputStream out, Class<T> type, String sheetName);

    // 创建模板填充会话（创建时不写 out；模板格式交内核处理）
    public static <T> ExcelSession template(InputStream templateIn, OutputStream out, Class<T> type);
    public static <T> ExcelSession template(InputStream templateIn, OutputStream out, Class<T> type, String sheetName);
}
```

- 形状固定：`public final`；声明构造器恰 1 个且为 `private` 无参（`getConstructors().length == 0`）；`public` 声明方法恰 **11 个**，全部 `static`；不 implements `AutoCloseable`；无实例方法、无 checked `throws`、无格式选择语义参数。

| 方法 | 契约要点 | 失败 |
| --- | --- | --- |
| `readAll(in,type)` | 一次性全量读：返回全部数据行；无数据行返回空 `List`（非 null）；内存 `O(行数)`，仅定位小文件（javadoc 与 README 必须注明「大文件请用 `ExcelUtil.read` 分批」）；`.xls` / `.xlsx` 由内核按文件内容自动识别；不关闭 `in` | 参数校验顺序 `in` → `type`（场景 1，method=`readAll`，参数名 `in` / `type`）→ 依赖缺失（场景 12）→ `RowMapper.build`（场景 9）→ `ExcelReaderAdapter.readAll`（IO / 解析转换失败场景 6/7，保留 cause） |
| `read(in,type,consumer)` | 默认 `batchSize=1000`，等价于 `read(in,type,1000,consumer)`；`.xls` / `.xlsx` 由内核按文件内容自动识别，不依赖文件名；不关闭 `in` | 参数校验顺序同四参重载（`in` → `type` → `batchConsumer` → `batchSize`）；其余同下表 |
| `read(in,type,batchSize,consumer)` | 按行 SAX 解析；累积满 `batchSize` 行回调一次，末批不足亦回调一次；0 数据行（仅表头 / 空 Sheet）不回调空批；回调后不再持有该批引用；内存 `O(batchSize)`；不关闭 `in`（关闭抑制包装后交内核） | 参数校验顺序 `in` → `type` → `batchConsumer` → `batchSize`（场景 1/2）→ 依赖缺失（场景 12）→ `RowMapper.build`（场景 9）→ `ExcelReaderAdapter.stream`（IO / 解析转换失败场景 6，保留最内层 IO 或原始异常；回调异常场景 5，中止读） |
| `write(out,type,rows)` / `write(out,type,sheetName,rows)` | 列表一次写：等价于「`writer(out,type[,sheetName])` → `write(rows)` → `finish()`」的语法糖；`rows` 为 null / 空时写表头后结束、不抛异常；`sheetName` 为空用默认 Sheet 名；不关闭 `out`；无输出格式参数，默认产出由内核决定（当前 `.xlsx`） | 参数校验顺序 `out` → `type`（场景 1，method=`write`，参数名 `out` / `type`）→ 创建会话（依赖缺失场景 12；映射场景 9/10）→ `write`（转换场景 7 / IO 场景 6）→ `finish`（场景 13）；`out` 参数校验失败时 0 字节写出 |
| `fillTemplate(templateIn,out,type,rows)` / `fillTemplate(templateIn,out,type,sheetName,rows)` | 模板一次填充导出：等价于「`template(templateIn,out,type[,sheetName])` → `fill(rows)` → `finish()`」的语法糖；`sheetName` 口径同 `ExcelUtil.template`（空用模板第 0 个 Sheet，非空要求同名 Sheet 存在）；`rows` 为空列表合法（可读回 0 数据行、保留模板静态内容）；字段值为 null 留空；占位符严格按字段名原样匹配；不关闭 `templateIn` / `out`；模板格式交内核处理（当前 `.xlsx` 可填充；`.xls` 模板交内核失败统一场景 16，保留最内层 cause）；创建会话失败前不向 `out` 写字节 | 参数校验顺序 `templateIn` → `out` → `type` → `rows` 非 null（场景 1，method=`fillTemplate`）→ `rows` 无 null 元素（场景 21，method=`fillTemplate`）→ 创建会话（依赖缺失场景 12 / 重复 index 场景 9 / 模板读取场景 22 / 模板解析构建场景 16 / Sheet 不存在场景 17）→ `fill`（类型不支持场景 10 / 转换场景 7 / 运行时场景 6）→ `finish`（场景 13）；全部异常由 `ExcelErrors` 构造 |
| `writer(out,type[,sheetName])` | 创建 writer 会话（经 `ExcelSession.openWriter`），不写 `out`；`sheetName` 为空用默认名（`ExcelWriterAdapter.DEFAULT_SHEET_NAME`）；不指定输出格式，默认产出由内核决定（当前 `.xlsx`） | 参数校验顺序 `out` → `type`（场景 1，method=`writer`，参数名 `out` / `type`）→ 依赖缺失（场景 12）→ `RowMapper.build`（场景 9/10） |
| `template(templateIn,out,type[,sheetName])` | 创建模板会话（经 `ExcelSession.openTemplate`）：读取 `templateIn` 全部字节（不关闭模板流）→ 内核解析并构建工作簿（不指定 `excelType`）；`sheetName` 为空使用模板第 0 个 Sheet，非空要求模板存在同名 Sheet；创建会话期间不写 `out`；不关闭 `templateIn` / `out` | 参数校验顺序 `templateIn` → `out` → `type`（场景 1，method=`template`，参数名 `templateIn` / `out` / `type`）→ 依赖缺失（场景 12）→ `RowMapper.build` 重复 index（场景 9）→ 模板字节读取失败（场景 22）→ 模板解析 / 构建失败（场景 16，保留最内层 cause）→ Sheet 不存在（场景 17）；失败前 `out` 0 字节 |

- **参数校验顺序**：`readAll` 为 `in` → `type`；`read` 为 `in` → `type` → `batchConsumer` → `batchSize`；`write` 为 `out` → `type`；`fillTemplate` 为 `templateIn` → `out` → `type` → `rows` 非 null → `rows` 无 null 元素；`writer` 为 `out` → `type`；`template` 为 `templateIn` → `out` → `type`。两参 `read` 委托四参、两参 `writer` 委托三参、三参 `template` 委托四参、三参 `write` 委托四参、四参 `fillTemplate` 委托五参，校验只在最终重载中执行一次。
- **实现**：`readAll` / `read` 复用 `ExcelDeps.requireEasyExcel()`、`RowMapper.build(type)`、`ExcelReaderAdapter.readAll` / `stream`；`writer` / `template` 委托包级工厂 `ExcelSession.openWriter` / `openTemplate`；`write` / `fillTemplate` 为「创建会话 → `write` / `fillValidated` → `finish()`」的纯转发语法糖；`fillTemplate` 的 `rows` 校验经 `ExcelSession.requireRows(rows, "fillTemplate")`（唯一校验定义点），校验通过后才创建会话。
- **错误消息参数**：方法名参数保持 `readAll` / `read` / `write` / `fillTemplate` / `writer` / `template`，消息口径与 §5 逐字一致。
- **线程安全**：静态方法无共享状态，可并发调用；会话对象由 `ExcelSession` 承载（非线程安全）。
- **流所有权**：一律不关闭调用方传入的 `InputStream` / `OutputStream`（含模板流）。
- **命名依据**：唯一无状态工具类（`Util` 后缀）：只提供 `public static` 方法，结果仅由入参决定，不依赖运行期装配（容器 / 注册表 / 连接 / 配置），无 Plugin 装配期；一次性读、流式读、一次性写、模板填充同属一个静态入口，不再按读 / 写分设类型。

### 2.2 `ExcelSession`（有状态会话对象：`public final implements AutoCloseable`；私有构造 + 包级工厂）

```java
public final class ExcelSession implements AutoCloseable {

    private ExcelSession(OutputStream out, Class<?> type, String sheetName);
    private ExcelSession(InputStream templateIn, OutputStream out, Class<?> type, String sheetName);

    // 包级创建工厂：仅同包 ExcelUtil 调用，非公共契约
    static ExcelSession openWriter(OutputStream out, Class<?> type, String sheetName);
    static ExcelSession openTemplate(InputStream templateIn, OutputStream out, Class<?> type, String sheetName);

    // 公共：writer 会话追加写
    public <T> void write(List<T> rows);

    // 公共：模板会话填充
    public <T> void fill(List<T> rows);

    public void finish();          // 幂等：flush + 关闭底层 writer，不关闭 out；两种会话通用
    public void close();           // 等价 finish，便于 try-with-resources（implements AutoCloseable）

    // 包级（非公共契约）：rows 校验唯一定义点与供 fillTemplate 复用的已校验填充
    static <T> void requireRows(List<T> rows, String method);
    <T> void fillValidated(List<T> rows);
}
```

- 形状固定：`public final implements AutoCloseable`；公共构造器 0 个（`getConstructors().length == 0`）；声明构造器恰 2 个且均为 `private`，签名分别为 `(OutputStream, Class, String)` 与 `(InputStream, OutputStream, Class, String)`；`public` 声明方法恰 **4 个**（`write` / `fill` / `finish` / `close`）；`openWriter` / `openTemplate` / `requireRows` / `fillValidated` 修饰符均非 `public`，不进入公共契约。

| 方法 | 契约要点 | 失败 |
| --- | --- | --- |
| `write(rows)`（公共） | 仅 writer 会话：向同一会话追加一批，可多次调用按调用顺序写入同一 Sheet；`rows` 为 null / 空时只保证表头、不写数据行、不抛异常；首次 `write`（含空列表）写一次表头；`finish()` 前从未 `write` 则由 `finish()` 补写表头；不关闭 `out` | 顺序：会话类型（模板会话 → 场景 20）→ 已结束（场景 3）→ 表头与数据行写出（字段类型不支持 → 场景 10；转换失败 → 场景 7；IO 失败 → 场景 6） |
| `fill(rows)`（公共） | 仅模板会话：按序填充列表占位符，后一批接在前一批之后，不重写模板静态区、不重复表头；空列表合法（仍交内核处理占位行，输出可读回 0 数据行且保留静态内容）；字段值为 null 时对应单元格留空；占位符按字段名原样匹配（§3.6）；不关闭 `out` | 顺序：会话类型（writer 会话 → 场景 19）→ 已结束（场景 18）→ `rows` 非 null（场景 1，method=`fill`）→ 无 null 元素（场景 21，method=`fill`）→ 映射 / 类型（场景 9/10）/ 转换（场景 7）/ 填充期运行时异常（场景 6，cause 保留）；任一步失败后会话终止（后续 `fill` → 场景 18，`finish()` 不再写出数据） |
| `finish()` / `close()`（公共） | 两种会话通用：writer 会话补写表头（若尚未写）后 flush 并关闭底层 writer；模板会话 flush 并关闭底层 writer（未 `fill` 直接 `finish` 原样输出模板，占位符字面保留，不抛异常）；幂等；不关闭 `out`；成功产出由内核决定（当前 `.xlsx`，`PK` 起始） | flush / 写出 / 关闭失败 → 场景 13（保留 cause） |

- **私有构造职责**：两个私有构造完成全部创建期动作，顺序固定——`ExcelDeps.requireEasyExcel()`（场景 12）→ `RowMapper.build(type)`（场景 9/10）→（模板构造追加 `ExcelTemplateAdapter.readTemplateBytes(templateIn)`，场景 22）→ 装配唯一适配器（`(out, type, sheetName)` 装配 `ExcelWriterAdapter`，`templateAdapter = null`；`(templateIn, out, type, sheetName)` 装配 `ExcelTemplateAdapter`，`writerAdapter = null`）。参数校验不在构造与工厂内重复执行，由 `ExcelUtil` 公共入口负责。
- **包级创建工厂**：`openWriter(out, type, sheetName)` 仅委托私有构造 `(out, type, sheetName)`；`openTemplate(templateIn, out, type, sheetName)` 仅委托私有构造 `(templateIn, out, type, sheetName)`；两者不做参数校验、不做依赖探测（均在构造内），每次调用产出新会话、无缓存、无共享状态。
- **`requireRows(rows, method)`**：`rows` 非 null 且不含 null 元素的唯一校验定义点，`method` 为公共方法名（`fill` / `fillTemplate`），消息对齐 §5 场景 1 / 21；`fill` 与 `ExcelUtil.fillTemplate` 共用同一实现。
- **`fillValidated(rows)`**：跳过 `rows` 校验直接填充，仅供 `ExcelUtil.fillTemplate`（已校验）复用；不重复校验会话类型与结束状态（调用方刚创建会话并完成校验）。
- **会话类型互斥**：writer 会话调 `fill` → 场景 19；模板会话调 `write` → 场景 20；互斥误用不改变会话状态（`out` 0 字节、会话仍可继续按原语义使用）。
- **线程安全**：会话对象非线程安全，须单线程使用；不同会话互不干扰。
- **流所有权**：不关闭调用方 `InputStream` / `OutputStream`（含模板流）。
- **命名依据**：`Session` 后缀表示有生命周期的会话对象（`finish` / `close` 收尾，可 try-with-resources）；`ExcelUtil` 是唯一静态入口，`ExcelSession` 不提供任何静态入口。

### 2.3 `ExcelException`（唯一模块异常）

```java
public final class ExcelException extends RuntimeException {

    public ExcelException(String message);

    public ExcelException(String message, Throwable cause);
}
```

- javadoc 必须声明：本异常由模块内部抛出，业务方只 `catch`、不要 `new`；构造器为 `public` 是因为唯一构造点 `internal.easyexcel.ExcelErrors` 与公共类型不同包，并非对外构造入口。消息携带定位信息（参数名 / 行号 / 列名），并保留底层 cause。
- 覆盖三段全部失败（参数错误 / IO 错误 / 解析转换错误）；全部消息由 `ExcelErrors` 构造，逐字对齐 §5；公共方法不声明 `throws`。

### 2.4 `ExcelColumn`（字段注解）

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ExcelColumn {

    String value() default "";   // 表头名；为空时用字段名原样匹配

    int index() default -1;      // 列序（0 起）；>=0 时按列位置定位，优先于 value
}
```

- 仅 `value` / `index` 两属性，不声明 `converterClass` 等其它属性；两属性均缺省时字段仍参与，按字段名原样匹配表头。

### 2.5 `ExcelIgnore`（字段注解）

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ExcelIgnore {
}
```

- 标注字段在读与写两侧都完全排除（不参与表头映射、不参与列序、不出现在导出列与模板填充结果中）；`@ExcelIgnore` 优先于 `@ExcelColumn`。

### 2.6 公共面计数口径与命名依据

「根包公共类型」= `src/main/java/cn/hg/aifei/excel/` 目录直接子级 `.java` 文件（不含子包），精确 5 个：

`ExcelUtil.java` / `ExcelSession.java` / `ExcelException.java` / `ExcelColumn.java` / `ExcelIgnore.java`

`internal/easyexcel/` 子包不计数（非承诺 API），其类型不得出现在公共签名中。`ExcelException` 的 `public` 构造器不增加顶层类型计数。

| 类型 | 形态 | 命名依据 |
| --- | --- | --- |
| `ExcelUtil` | `public final` + 私有无参构造 + 全 `static` | 无状态工具类（`Util` 后缀）：结果仅由入参决定，不依赖运行期装配；唯一公共静态入口，读写与模板导出同归一处 |
| `ExcelSession` | `public final` + 2 私有构造 + 2 包级创建工厂 + `implements AutoCloseable` | 有状态会话对象（`Session` 后缀）：承载 writer 会话与模板会话生命周期；`write` / `fill` 按会话类型互斥，`finish` / `close` 幂等 |
| `ExcelException` | `public final extends RuntimeException` | 模块唯一异常；唯一构造点在 `internal.easyexcel.ExcelErrors` |
| `ExcelColumn` / `ExcelIgnore` | `@interface` | 注解类型，不适用 Util/Kit 判定 |

---

## 3. 注解定义与映射规则

### 3.1 字段参与（唯一定义点：`internal.easyexcel.RowMapper`）

对行模型 `T` **当前类声明的字段**（不含父类，`static` / `transient` 跳过）：

1. 标注 `@ExcelIgnore` → 排除（即使同时标注 `@ExcelColumn`，`@ExcelIgnore` 优先）。
2. 未标注任何注解 → 参与，表头名 = 字段名原样。
3. 标注 `@ExcelColumn`：`value` 非空 → 表头名 = `value`；`index >= 0` → 列位置 = `index`，定位优先于表头名；`index < 0` 视为未指定（不报错）；两者均缺省时退化为规则 2。

### 3.2 表头名匹配（读）

- 首行为表头；每个字段按「`index >= 0` 优先按列位置取；否则按表头名匹配（`value` 非空取 `value`，否则取字段名）」定位单元格。
- 表头名严格相等（`String.equals`），不折叠大小写、不做驼峰 / 下划线互转。
- 未匹配到字段的表头列忽略；匹配不到表头的字段保持 Java 默认值。
- 重复表头名 → 解析转换错误（场景 8）。

### 3.3 列序与写表头

- 有 `index >= 0` 的字段写到第 `index` 列（0 起），按 `index` 升序排列。
- 无 `index` 的字段按字段声明顺序填入未被 `index` 占用的列（从 0 起找空位）。
- 表头行由各参与字段的表头名写入首行；两个字段 `index` 相同 → 参数错误（场景 9，构建 `RowMapper` 时抛出）。

### 3.4 内置类型与值转换（仅内置，无 SPI）

| Java 类型 | 说明 |
| --- | --- |
| `String` | 原样字符串 |
| `int` / `Integer` / `long` / `Long` / `double` / `Double` / `float` / `Float` / `short` / `Short` / `byte` / `Byte` | 数值类型（EasyExcel 内置转换器） |
| `boolean` / `Boolean` | 布尔 |
| `BigDecimal` / `BigInteger` | 高精度数值 |
| `java.util.Date` | 日期 |
| `java.time.LocalDate` / `LocalDateTime` / `LocalTime` | `LocalDate` / `LocalDateTime` 由 EasyExcel JSR-310 转换器处理；`LocalTime` 在 EasyExcel 3.3.2 无写出转换器（普通写与模板填充均报 `Can not find 'Converter' support class LocalTime`），由 `RowMapper` 在写出 / 填充前置步骤转为 ISO 字符串（`LocalTime#toString`），读侧按 `LocalTime.parse` 还原，往返一致 |
| `char` / `Character` | 单字符，写出统一转为字符串 |

- 字段类型不在上表 → 读时转换错误（场景 7）、写与模板填充时参数错误（场景 10，消息相同）。
- 值无法转换为目标类型（如字符串填 `int` 字段）→ 场景 7，消息含行号、列与字段名。
- 写出值转换唯一定义点 `RowMapper#toCellValue`：`char` / `Character` → 单字符字符串，`LocalTime` → ISO 字符串，其余内置类型原对象或 `null`；常规写与模板填充共用。

### 3.5 类型扫描边界

- 只扫描 `T` 当前类声明字段，不含父类；`static` / `transient` 跳过；`private` 字段由适配层 `setAccessible(true)` 读写。
- 无字段参与（全部 `@ExcelIgnore` 或无字段）→ 读返回空对象行、写仅表头，不抛异常（场景 11）。
- 行模型须有可访问的无参构造器。

### 3.6 模板填充映射规则（唯一定义点：`RowMapper#templateValues`）

模板填充与常规映射同源：字段扫描、`@ExcelIgnore` 排除、`static` / `transient` 跳过、重复 `index` 校验、内置类型校验均来自 `RowMapper.build` 的同一字段元数据列表。

| 规则 | 口径 |
| --- | --- |
| 占位符语法 | 沿用 EasyExcel 3.3.2：列表占位符 `{.字段名}` 逐元素展开、每元素一行；单值变量 `{字段名}` 本期不填充 |
| 占位符名 | 与字段名原样严格相等（`String.equals`）；`@ExcelColumn.value` / `index` 不改变模板占位符名与定位；不折叠大小写、不做驼峰 / 下划线互转、不支持嵌套路径 / 表达式 |
| 行数据形态 | 每个行模型经 `templateValues` 转为 `Map<String, Object>`（key = 字段名，value 经 `toCellValue` 转换后的值或 `null`），不含被排除字段与父类字段 |
| 字段值为 null | 保留 `null` 映射，填充后该单元格留空，不抛异常 |
| 列表元素为 null | 公共入口（`ExcelSession.fill` / `ExcelUtil.fillTemplate`）前置校验抛场景 21，不静默跳过 |
| 字段类型不支持 | 抛场景 10，消息与写侧逐字一致 |
| 重复 `index` | `RowMapper.build(type)` 抛场景 9，消息与写侧逐字一致 |
| 模板未出现的模型字段 / 未匹配的占位符 | 不输出 / 按内核行为置空，不报错 |
| 空列表 | 仍调用内核 `fill` 处理模板占位行，不新增数据行；输出合法 `.xlsx` 且静态内容保留，读回 0 数据行 |

---

## 4. 内部结构与实现要点

### 4.1 包结构与依赖方向

```text
cn.hg.aifei.excel                     根包：5 公共类型（ExcelUtil / ExcelSession / ExcelException / 2 注解）
cn.hg.aifei.excel.internal.easyexcel  适配层（非承诺 API）：唯一允许 import com.alibaba.* / org.apache.poi.* 的包

依赖方向：
  根包                 -> 纯 JDK + 本模块 internal.easyexcel
  internal.easyexcel   -> EasyExcel / POI / JDK；不得引用 cn.aifei.*
  禁止：根包 import com.alibaba.* / org.apache.poi.* / cn.aifei.*；
        任何源码 import io.undertow.* / java.sql.* / org.slf4j.*
```

- 无 `aifei` 接入包、无 Plugin、无配置键、无其它内部子包；根包类型通过静态调用或会话实例转入适配层，适配层类型不出现在公共签名。

### 4.2 类型职责（★ 为该规则的唯一定义点）

| 类型 | 包 | 职责 |
| --- | --- | --- |
| `ExcelUtil` | 根 | 唯一无状态静态入口：`readAll` / `read` 直接走适配层；`writer` / `template` 经包级工厂创建会话；`write` / `fillTemplate` 为会话语法糖；★ 默认批大小 `1000`、全部公共入口的参数校验顺序；★ 「仅小文件」与「模板非流式」内存边界声明点 |
| `ExcelSession` | 根 | 有状态会话对象：`write` / `fill` / `finish` / `close`；★ 会话类型互斥（场景 19 / 20）、结束与失败终止语义、幂等收尾；包级 `openWriter` / `openTemplate` 创建工厂（含依赖探测、映射构建、模板字节读取与适配器装配）、包级 `requireRows`（`rows` 校验唯一定义点）与 `fillValidated`（供 `fillTemplate` 复用） |
| `ExcelException` | 根 | 模块唯一异常类型 |
| `ExcelColumn` / `ExcelIgnore` | 根 | 注解定义；属性默认值（`""` / `-1`）唯一定义点 |
| `ExcelTemplateAdapter` | internal | ★ 模板会话实现：★ 模板字节读取 `readTemplateBytes(InputStream)`（全量读入，IO / 运行时失败场景 22，不关闭模板流）；`withTemplate` 装配（不指定 `excelType`、`autoCloseStream(false)`）；Sheet 定位（场景 17）；`fill` 转换与内核填充（固定 `forceNewRow(true)`）；多批追加；`finish` 幂等与失败终止；模板解析 / 构建失败场景 16（保留最内层 cause） |
| `ExcelWriterAdapter` | internal | ★ writer 会话实现：`DEFAULT_SHEET_NAME`、表头写入时机、多次追加、`finish` 收尾；不指定 `excelType`、`autoCloseStream(false)` |
| `ExcelReaderAdapter` | internal | ★ 读装配点（唯一 `EasyExcelFactory.read(...)` 调用）；★ 读路径关闭抑制包装（私有静态内部类 `NonClosingInputStream`，`close()` 空操作，兼容内核 `.xls` 路径关闭入参流）；读失败包装场景 6；对外提供 `stream` 与 `readAll` |
| `BatchReadListener<T>` | internal | ★ 分批回调：满 `batchSize` 触发 `Consumer.accept`、末批兜底、0 数据行不回调空批、回调异常包装（场景 5） |
| `RowMapper<T>` | internal | ★ 字段参与 / 表头名 / 列序 / 类型校验唯一定义点；★ 写出值转换 `toCellValue`；★ 模板行转换 `templateValues` |
| `FieldMeta` | internal | 字段元数据值对象（字段名 / 表头名 / 列序 / Java 类型 / `Field` 引用） |
| `ExcelErrors` | internal | ★ `ExcelException` 唯一构造点与全部消息措辞唯一定义点（§5） |
| `ExcelDeps` | internal | ★ EasyExcel 缺失探测唯一定义点（唯一 `Class.forName` 点；场景 12） |

```mermaid
classDiagram
    direction LR
    class ExcelUtil
    class ExcelSession
    class ExcelException
    class ExcelColumn
    class ExcelIgnore
    class ExcelReaderAdapter
    class ExcelWriterAdapter
    class ExcelTemplateAdapter
    class BatchReadListener
    class RowMapper
    class ExcelErrors
    class ExcelDeps
    ExcelUtil ..> ExcelDeps
    ExcelUtil ..> ExcelReaderAdapter
    ExcelUtil ..> RowMapper
    ExcelUtil ..> ExcelErrors
    ExcelUtil ..> ExcelSession
    ExcelSession ..> ExcelDeps
    ExcelSession ..> RowMapper
    ExcelSession ..> ExcelWriterAdapter
    ExcelSession ..> ExcelTemplateAdapter
    ExcelSession ..> ExcelErrors
    ExcelReaderAdapter ..> BatchReadListener
    ExcelReaderAdapter ..> RowMapper
    ExcelWriterAdapter ..> RowMapper
    ExcelTemplateAdapter ..> RowMapper
    ExcelReaderAdapter ..> ExcelErrors
    ExcelWriterAdapter ..> ExcelErrors
    ExcelTemplateAdapter ..> ExcelErrors
    ExcelDeps ..> ExcelErrors
```

### 4.3 流式读与内存边界

```text
ExcelUtil.read(in, type, [batchSize,] consumer) / ExcelUtil.readAll(in, type)
  -> 参数校验（场景 1/2）-> ExcelDeps.requireEasyExcel()（场景 12）-> RowMapper.build(type)（场景 9）
  -> ExcelReaderAdapter.stream(in, mapper, batchSize, consumer) 或 readAll(in, mapper)
      -> new NonClosingInputStream(in)                       // close() 空操作
      -> EasyExcelFactory.read(nonClosing).headRowNumber(0).autoCloseStream(false)
             .registerReadListener(listener).sheet(0).doRead()   // 按文件内容自动识别 .xls / .xlsx
```

- **内存**：`BatchReadListener` 只持有当前一批（上限 `batchSize`）；满批回调后创建新批并丢弃旧引用；峰值 `O(batchSize × 单对象大小)`，与总行数无关。`readAll` 将全部行累积进一个 `List`，内存 `O(行数)`。
- **0 数据行不回调空批**：仅在已有可交付数据时回调；仅表头 / 空 Sheet 时 `batchConsumer` 不被调用。
- **流保护**：读入口不前置判定格式、不主动拒绝 `.xls`。EasyExcel 按输入流魔数识别 `.xlsx` / `.xls`（非 mark 流由内核自行缓冲）。实证 `.xls` 路径的 `POIFSFileSystem(InputStream)` 会关闭传入流，因此以私有 `NonClosingInputStream`（`FilterInputStream` 子类，`close()` 空操作）包装调用方 `in` 后再交内核，保证两种格式读完后 `in` 均未关闭。读取 / 识别期 `IOException` 与损坏 / 截断解析失败统一包装为场景 6（保留最内层 cause / 原始异常）。
- **回调异常**：`consumer.accept` 抛异常 → 立即包装场景 5（cause = 原异常）并中止读，后续批次不再回调。

### 4.4 流式写与同流多次追加

```text
ExcelUtil.writer(out, type[, sheetName])
  -> 参数校验（场景 1）-> ExcelSession.openWriter(out, type, sheetName) -> 私有构造
  -> ExcelDeps.requireEasyExcel()（场景 12）-> RowMapper.build(type)（场景 9/10）
  -> new ExcelWriterAdapter(out, mapper, sheetName)          // 不写 out；headerWritten=false；不指定 excelType
ExcelSession.write(rows)：首次写表头（若尚未写）-> 逐行按 RowMapper 列序追加；可多次调用
ExcelSession.finish() / close()：writer.finish()（补写表头 + flush + 关闭内核 writer）-> closed=true；不关闭 out
ExcelUtil.write(out, type[, sheetName], rows)：上述三步的语法糖
```

- 同一会话只持有一个底层 writer，多次 `write` 按调用顺序追加同一 Sheet，不重复写表头。
- 默认产出：适配层不指定 `excelType`，仅 `autoCloseStream(false)`；由内核决定输出格式（3.3.2 为 `.xlsx`，字节以 `50 4B 03 04` 起始、可读回）。
- `finish()` / `close()` 幂等；已结束后再 `write` 抛场景 3。

### 4.5 模板导出实现与语义

```text
ExcelUtil.template(templateIn, out, type[, sheetName]) / ExcelUtil.fillTemplate(...)
  -> 参数校验（场景 1；fillTemplate 追加 rows 非 null 与无 null 元素，先于创建会话）
  -> ExcelSession.openTemplate(templateIn, out, type, sheetName) -> 私有构造
      -> ExcelDeps.requireEasyExcel()（场景 12）-> RowMapper.build(type)（场景 9/10）
      -> ExcelTemplateAdapter.readTemplateBytes(templateIn)   // 全量字节；IO / 运行时失败场景 22；不关闭 templateIn
      -> EasyExcelFactory.write(out).autoCloseStream(false).withTemplate(new ByteArrayInputStream(bytes)).build()
             // 不指定 excelType；解析 / 构建失败（含 .xls 模板）-> 场景 16（保留最内层 cause）
      -> 定位 Sheet：sheetName 为空 -> 第 0 个；非空 -> 模板不存在该 Sheet 则场景 17
      -> FillConfig forceNewRow(true)；创建会话期间不向 out 写字节
ExcelSession.fill(rows)
  -> 每行 mapper.templateValues(row)（类型不支持 -> 场景 10）
  -> writer.fill(listOfMaps, fillConfig, sheet)          // 空列表也调用
  -> 失败：本模块 ExcelException 原样抛出并终止会话；其它运行时异常 -> 场景 6（cause 保留）并终止
ExcelSession.finish() / close() -> writer.finish()（写出并关闭内核 writer，不关闭 out）；失败 -> 场景 13
```

- **模板字节读取**：`readTemplateBytes(InputStream)` 以 Java 8 循环逐块读全量字节（不使用 Java 9 `readAllBytes`）；读取期异常 → 场景 22（保留原始 cause，不关闭 `templateIn`）；不做格式魔数 / ZIP 结构校验。
- **模板格式（EasyExcel 3.3.2 实证）**：`withTemplate(InputStream)` 在未指定 `excelType` 时按 OOXML 解析；`.xlsx` 模板正常填充并产出 `.xlsx`；`.xls` 模板在创建会话的 `build()` 阶段失败（`ExcelGenerateException` ← POI `OLE2NotOfficeXmlFileException`），统一场景 16（保留最内层 cause）；非 Excel 字节（`NotOfficeXmlFileException`）、空模板（`EmptyFileException`）、截断 / 损坏 `.xlsx`（`IOException`）同样在创建阶段场景 16，`out` 0 字节。模块不指定 `excelType`，不为 `.xls` 模板补齐能力。
- **流所有权**：`readTemplateBytes` 只读不关闭 `templateIn`；交内核的是新建 `ByteArrayInputStream`，并固定 `autoCloseStream(false)`（否则内核会关闭模板流与输出流）。成功与失败路径均不关闭 `templateIn` / `out`。
- **多批追加**：同一会话多次 `fill`，后续批次接在前一批之后，不重写模板静态区、不重复表头。
- **`forceNewRow` 固定 `true`**：列表下方固定区域（合计 / 页脚）随数据行下推保留；不向公共 API 暴露开关。
- **空列表不短路**：`fill(空列表)` 仍调用内核 `fill` 清理占位行，输出合法 `.xlsx` 且保留静态内容。
- **字段值 null 留空；列表含 null 元素前置校验场景 21**（内核原生会静默跳过 null 元素）。
- **未填充直接 `finish()`**：原样输出模板，占位符字面保留，不抛异常。
- **`LocalTime`**：经 `RowMapper#toCellValue` 转为 ISO 字符串，常规写与模板填充共用，读侧 `LocalTime.parse` 还原。
- **失败状态**：`fill` 任一步失败 → 会话终止（后续 `fill` 场景 18，`finish()` 不再写出数据）；`finish()` 失败 → 场景 13 且会话标记结束。
- **内存边界**：模板整体字节读入内存并构建工作簿，`forceNewRow=true` 使工作簿驻留内存；内存与模板及产出规模相关，不承诺 `O(batchSize)`。
- 静态入口 `ExcelUtil` 每次调用构建独立对象，无共享可变状态，可并发；会话对象 `ExcelSession` 非线程安全，须单线程使用。

---

## 5. 异常语义表（全部失败路径）

消息逐字由 `ExcelErrors` 构造；`{...}` 为占位拼接值。三段分类：**参** = 参数 / 输入格式错误，**IO** = IO 错误，**析** = 解析转换错误。`excel: ` 前缀只允许出现在 `internal/easyexcel/ExcelErrors.java`（门禁 ⑬）。

| # | 段 | 场景 | 行为 | 消息（逐字） |
| --- | --- | --- | --- | --- |
| 1 | 参 | `ExcelUtil.read` / `writer` / `template` / `readAll` / `write` / `fillTemplate` 与 `ExcelSession.fill` / `write` 的必填入参为 null | 拒绝 | `excel: {method} argument {name} must not be null`（`method` 取公共方法名 `read` / `writer` / `template` / `readAll` / `write` / `fillTemplate` / `fill`；参数名 `in` / `type` / `batchConsumer` / `out` / `templateIn` / `rows`） |
| 2 | 参 | `batchSize <= 0` | 拒绝 | `excel: batchSize must be positive, but was: {n}` |
| 3 | 参 | writer 会话已 `finish()` 后再 `write` | 拒绝 | `excel: writer session already finished, create a new writer` |
| 4 | 参 | `@ExcelColumn.index` 为负数 | 视为未指定（按 `value` / 字段名处理），非错误 | 无 |
| 5 | 析 | `batchConsumer.accept` 抛异常 | 包装并中止读 | `excel: batch consumer failed at batch {index}, cause: {causeMsg}`（cause = 原异常） |
| 6 | IO | 读 / 写底层流抛 `IOException` 或内核解析期运行时异常（读内容损坏 / 截断 / 识别失败、模板填充期运行时异常、其余读写期异常） | 包装 | `excel: io error during {read/write}, cause: {causeMsg}`（cause = 原始 `IOException` 或原异常；模板创建期的解析 / 构建失败归场景 16） |
| 7 | 析 | 单元格值无法转换为字段类型 | 拒绝（中止本次操作） | `excel: convert failed at row {row}, column {col}, field {field}, type {type}, cause: {causeMsg}` |
| 8 | 析 | 表头重复名 | 拒绝 | `excel: duplicated header "{header}" at column {col1} and {col2}` |
| 9 | 参 | 两个字段 `index` 相同（常规读写与模板导出共用 `RowMapper.build`） | 构建 `RowMapper` 时拒绝 | `excel: duplicated column index {index} on fields {f1} and {f2}` |
| 10 | 参 | 字段类型不支持（写侧与模板填充共用内置清单） | 拒绝 | `excel: unsupported field type {type} on field {field}` |
| 11 | 参 | 类无可用字段（全 `@ExcelIgnore` / 无字段） | 读返回空对象行、写仅表头，不抛异常 | 无 |
| 12 | 参 | EasyExcel 可选依赖缺失（首次调用任一读写或模板导出入口） | 抛可读异常，不泄漏裸 `NoClassDefFoundError`；不向 `out` 写字节 | `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies` |
| 13 | IO | writer / 模板会话 `finish()` / `close()` 底层 flush 或写出失败 | 包装 | `excel: io error during finish, cause: {causeMsg}`（cause = 原异常） |
| 16 | 析 | 模板内容无法被内核解析或构建工作簿：非 Excel 字节、空模板、截断 / 损坏 `.xlsx`、`.xls` 模板等 | 创建模板会话 / 一次入口时拒绝（在向 `out` 写字节前）；不关闭模板流与输出流；保留 cause | `excel: template is not a valid excel file, cause: {causeMsg}`（cause = 最内层原始异常，如 POI `NotOfficeXmlFileException` / `OLE2NotOfficeXmlFileException` / `EmptyFileException` / `IOException`） |
| 17 | 参 | 指定了非空 `sheetName`，但模板中不存在该名称的 Sheet | 创建会话时拒绝，`out` 0 字节 | `excel: template sheet "{sheetName}" not found` |
| 18 | 参 | 模板会话已 `finish()`（或填充失败终止）后再 `fill` | 拒绝 | `excel: template session already finished, create a new template session` |
| 19 | 参 | 对 `ExcelUtil.writer(...)` 创建的会话调用 `fill` | 拒绝 | `excel: fill requires a template session created by ExcelUtil.template(...)` |
| 20 | 参 | 对 `ExcelUtil.template(...)` 创建的会话调用 `write` | 拒绝 | `excel: write requires a writer session created by ExcelUtil.writer(...)` |
| 21 | 参 | `fill` / `fillTemplate` 的 `rows` 列表含 `null` 元素 | 拒绝（不静默跳过，不向 `out` 写该次数据） | `excel: {method} argument rows must not contain null element at index {index}`（`method` = `fill` 或 `fillTemplate`） |
| 22 | IO | 模板 `InputStream` 读取抛 `IOException` 或运行时异常 | 包装；不关闭模板流；`out` 0 字节 | `excel: io error during template read, cause: {causeMsg}`（cause = 原异常） |

- **不降级**：任何失败都抛 `ExcelException`，不返回半截数据、不静默跳过错误行 / 空元素、不吞 cause；模板读取 / 解析失败不向 `out` 写字节。
- **cause 保留**：场景 5 / 6 / 7 / 13 / 16 / 22 使用 `new ExcelException(msg, cause)`，其余为 `new ExcelException(msg)`；场景 16 的 cause 取最内层原始异常。
- **依赖探测**：`ExcelDeps.requireEasyExcel()` 是唯一 `Class.forName` 点（门禁 ⑩），不初始化类；缺失即场景 12，所有读写与模板导出入口复用同一探测点。
- **模板失败顺序**：`readTemplateBytes` 读取失败 → 场景 22；内核解析 / 构建失败 → 场景 16；Sheet 定位失败 → 场景 17；均在创建会话阶段（`ExcelUtil.template` / `fillTemplate` 或 `ExcelSession.openTemplate` 内）完成，`out` 保持 0 字节。

---

## 6. 架构门禁设计（`ArchitectureBoundaryTest`，14 例）

- 位置：`src/test/java/cn/hg/aifei/excel/ArchitectureBoundaryTest.java`；在 `aifei-excel/` 根目录执行（依赖相对路径 `src/main/java`）；按源码文本断言（注释剥离后匹配字面量）。
- 关键常量：

```java
private static final Path   SOURCE_ROOT = Paths.get("src/main/java");
private static final Path   TEST_ROOT   = Paths.get("src/test/java");
private static final String ROOT_PACKAGE    = "cn/hg/aifei/excel/";
private static final String ADAPTER_PACKAGE = "cn/hg/aifei/excel/internal/easyexcel/";
private static final int    EXPECTED_ROOT_TYPES = 5;
private static final Set<String> EXPECTED_ROOT_TYPES_SET = new LinkedHashSet<>(Arrays.asList(
        "ExcelUtil.java", "ExcelSession.java", "ExcelException.java",
        "ExcelColumn.java", "ExcelIgnore.java"));
```

| # | 测试方法 | 断言口径 |
| --- | --- | --- |
| ① | `easyExcelOnlyInAdapter` | `import com.alibaba.` / `import org.apache.poi.` 只允许在 `ADAPTER_PACKAGE` 下文件 |
| ② | `noFrameworkReference` | 全模块零 `import cn.aifei.` |
| ③ | `noWebOrSqlInLibrary` | 全模块零 `import io.undertow.` / `import java.sql.` |
| ④ | `noSlf4jBinding` | 全模块零 `import org.slf4j.`；pom 不声明日志绑定 |
| ⑤ | `publicSurfaceExact` | 根包直接子 `.java` 精确 **5** 个，且文件名集合精确等于 `EXPECTED_ROOT_TYPES_SET` |
| ⑥ | `publicSignaturesNoThirdParty` | 5 个公共类型源码零 `com.alibaba.` / `org.apache.poi.` / `cn.aifei.` 字面量 |
| ⑦ | `noSqlOrJdbcInPom` | pom 零 `java.sql` / JDBC 驱动 / 连接池坐标 |
| ⑧ | `java8Compatibility` | 零 Java 8 后语法 / API（含 `instanceof` 模式匹配） |
| ⑨ | `noServiceProvider` | 零 `ServiceLoader` / `META-INF/services` / `converterClass` |
| ⑩ | `classForNameOnlyInDeps` | `Class.forName` 只允许在 `internal/easyexcel/ExcelDeps.java` |
| ⑪ | `annotationShapeExact` | `ExcelColumn` 仅 `value` / `index` 两属性；`ExcelIgnore` 无属性 |
| ⑫ | `batchSizeDefaultOnlyInExcelUtil` | 字面量 `1000` 只允许出现在根包 `ExcelUtil.java`（且 `ExcelUtil.java` 必须含 `1000`；`ExcelSession` 等其它源码不得出现） |
| ⑬ | `errorMessagesOnlyInErrors` | 消息前缀 `excel: ` 只允许在 `internal/easyexcel/ExcelErrors.java` |
| ⑭ | `testSourcesOfflineOnly` | 测试源码 URL 字面量 host 只能是 `127.0.0.1` / `localhost` |

- 门禁不得放宽或绕过；除 ⑤⑥ 随公共面同步为 5 类型、⑫ 目标文件改为 `ExcelUtil.java` 外，其余 11 例逐字保留。
- 门禁外构建期断言：主 JAR 全部 class major = 52（`javap -verbose` 抽查 `ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` / `BatchReadListener` / `RowMapper` / `ExcelWriterAdapter` / `ExcelTemplateAdapter` / `ExcelReaderAdapter` / `ExcelErrors` / `ExcelDeps` / `FieldMeta` 及内部类 `ExcelReaderAdapter$NonClosingInputStream`）；`mvn dependency:tree` 仅允许 §7 清单。
- 公共契约由 `PublicApiContractTest` 校验：根包顶层 class 精确 5 个（`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`，无已删除类型）；`ExcelUtil` 11 个公共静态方法 + 1 个私有无参构造（`getConstructors().length == 0`）、不 implements `AutoCloseable`；`ExcelSession` 4 个公共方法（`write` / `fill` / `finish` / `close`）+ 2 个私有构造（`(OutputStream, Class, String)`、`(InputStream, OutputStream, Class, String)`）+ 0 个公共构造 + implements `AutoCloseable`，包级 `openWriter` / `openTemplate` / `requireRows` / `fillValidated` 修饰符非 `public`；`ExcelException` 仅 2 个公共构造；5 个公共类型均 `public final`（注解除外）；公共签名只含 JDK + 本模块类型、无 checked `throws`、无格式选择参数（无 `excelType` / `format` 参数名或类型）；注解形状；class major 52 清单（`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore` / `BatchReadListener` / `RowMapper` / `ExcelWriterAdapter` / `ExcelTemplateAdapter` / `ExcelReaderAdapter` / `ExcelErrors`）；pom 依赖口径；无 `META-INF/services`。

---

## 7. 依赖与构建

| 依赖 | 范围 | 用途 |
| --- | --- | --- |
| `com.alibaba:easyexcel:3.3.2` | **`optional`** | 唯一实现内核，仅在 `internal/easyexcel` 引用；不传递，缺失时首次调用抛场景 12 |
| `junit:junit:4.13.2` | `test` | 单元测试 + 架构门禁 |

- pom 仅声明以上两项依赖，无其它依赖；**零 `cn.aifei` 依赖**（`aifei` 由消费方应用自带，demo 以 `compile` 自带 `cn.aifei:aifei:1.1.2` 等框架构件）。
- **零日志绑定**：不声明 `slf4j-simple` / `logback` / `log4j`（EasyExcel 传递的 `slf4j-api` 仅 API，消费方自行选择绑定）。
- **零 DB / 零 Web**：无 JDBC / 连接池坐标，无 Undertow import（demo 例外由 demo 自身约束）。
- **版本纪律**：保持 `1.0.0-SNAPSHOT`；`CHANGELOG.md` 当前 `[1.0.0]` 条目与 pom 版本一致。
- pom 配置：`maven-compiler-plugin`（`source` / `target` 1.8、UTF-8）+ `maven-surefire-plugin`（`workingDirectory = ${project.basedir}`）+ source / javadoc 插件（javadoc 排除 `internal`）。

验证命令（在 `aifei-excel/` 根目录执行）：

```bash
mvn clean verify                                  # 必须 Failures: 0 / Errors: 0 / Skipped: 0
mvn test -Dtest=ArchitectureBoundaryTest          # 仅跑架构门禁（14 例）
mvn dependency:tree                               # 断言：仅 easyexcel:3.3.2(optional) 传递项 + junit:4.13.2(test)；无 cn.aifei 依赖
javap -verbose target/classes/cn/hg/aifei/excel/ExcelUtil.class | findstr "major version"   # 期望 52
```

demo（仓库根平级目录 `aifei-excel-demo/`，端口 18150，离线可跑，不发布）：先在本模块目录 `mvn -q -DskipTests clean install` 安装快照到本地仓库，再在 demo 目录执行 `start-demo.bat` / `stop-demo.bat`（Linux / macOS：`start-demo.sh` / `stop-demo.sh`）。

---

## 8. 跨文件约定

| 约定 | 内容 |
| --- | --- |
| 命名 | 根包公共类型逐字按 §2（`ExcelUtil` / `ExcelSession`）；`internal.easyexcel` 类型按 §4.2；测试 POJO 用业务视角命名（`OrderRow` / `UserRow`），禁无义名；扫描/映射/转换/会话实现遵循「规则唯一定义点」表 |
| javadoc | 简体中文；5 个公共类型的每个公共方法写全 `@param` / `@return` / `@throws ExcelException`；注解属性写用途与缺省语义；只写最终事实，不写设计过程与内部编号 |
| 异常消息 | 唯一定义点 `ExcelErrors`，逐字对齐 §5；`excel: ` 前缀；其它类不得自拼消息（门禁 ⑬）；场景 19 / 20 的提示入口名为 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)` |
| 异常方法名参数 | `readAll` / `write` / `fillTemplate` 沿用原方法名进入消息（`ExcelErrors.argument("readAll"/"write"/"fillTemplate", ...)`、`nullRow("fillTemplate", i)`）；会话 `write` / `fill` 的方法名参数为 `write` / `fill` |
| 参数校验顺序 | `ExcelUtil.readAll`：`in` → `type`；`ExcelUtil.read`：`in` → `type` → `batchConsumer` → `batchSize`；`ExcelUtil.write`：`out` → `type`；`ExcelUtil.fillTemplate`：`templateIn` → `out` → `type` → `rows` 非 null → `rows` 无 null 元素；`ExcelUtil.writer`：`out` → `type`；`ExcelSession.fill`：会话类型 → 已结束 → `rows` 非 null → 无 null 元素；`ExcelSession.write`：会话类型 → 已结束；`ExcelUtil.template`：`templateIn` → `out` → `type` → 依赖探测 → 映射 → 模板读取 → 解析 → Sheet |
| 校验定义点 | `rows` 非 null 且无 null 元素的唯一校验点 `ExcelSession.requireRows(rows, method)`（`fill` 与 `fillTemplate` 共用）；`fillValidated` 只做「已校验跳过」；`ExcelUtil` 不复制 `rows` 校验逻辑 |
| 创建工厂可见性 | `ExcelSession` 两个私有构造与 `openWriter` / `openTemplate`、`requireRows`、`fillValidated` 均不得为 `public`；参数校验在 `ExcelUtil` 公共入口，依赖探测 / 映射 / 模板读取在 `ExcelSession` 私有构造，两处不得互相重复 |
| 格式职责 | 格式识别与处理唯一归属内核；模块源码不编写格式魔数 / ZIP 结构判定，不输出格式拒绝消息；模板字节读取唯一定义点 `ExcelTemplateAdapter.readTemplateBytes`；读路径流保护唯一定义点 `ExcelReaderAdapter.NonClosingInputStream` |
| 写入 / 模板会话 | 两个适配层均不指定 `excelType`（仅 `autoCloseStream(false)`）；默认产出由内核决定（当前 `.xlsx`，`PK` 起始）；`forceNewRow(true)` 固定；空列表不得短路 |
| 模板映射 | 唯一定义点 `RowMapper#templateValues`（key = 字段名，value 经 `toCellValue`）；占位符按字段名原样严格相等；`@ExcelColumn.value` / `index` 不参与模板映射；`LocalTime` / `char` 字符串化只在 `RowMapper#toCellValue` 一处 |
| 依赖探测 / 常量 | `Class.forName` 仅在 `ExcelDeps`；默认批大小 `1000` 仅在 `ExcelUtil`（两参 `read` 引用同一常量） |
| 流所有权 | 公共 API 一律不关闭调用方 `InputStream` / `OutputStream`（含模板流）；读路径以 `NonClosingInputStream` 屏蔽内核关闭；模板流由模块读尽后以新建 `ByteArrayInputStream` + `autoCloseStream(false)` 交内核 |
| 行尾与编码 | `.md` 与 `.java` 保持 CRLF、UTF-8；源码缩进 4 空格；原创 Java 文件写统一版权头 |
| 测试离线 | 全部单测零外网；`.xlsx` / `.xls` / 模板样本由测试用 EasyExcel 现场内存生成，不提交二进制（门禁 ⑭） |
| 仓库纪律 | 不改已冻结版本与依赖；`git status` 无 `AD` 残留；不提交构建产物、二进制样本、凭据 |

---

## 9. 测试策略与 demo

### 9.1 测试策略

测试类与用例数以 `docs/testing.md` 实测为准；用例一律离线，样本由 `support/SampleFactory` 现场生成。

| 层 | 测试类 | 覆盖要点 |
| --- | --- | --- |
| 架构门禁 | `ArchitectureBoundaryTest`（14 例） | §6 全部断言；⑤⑥ 按 5 个公共类型同步、⑫ 目标文件为 `ExcelUtil.java`，其余 11 例不放宽 |
| 公共契约 | `PublicApiContractTest`（11 例） | 根包顶层 class 精确 5 个；`ExcelUtil` 11 个公共静态方法 / 私有无参构造 / 不 implements `AutoCloseable`；`ExcelSession` 4 个公共方法 / 2 私有构造 / 0 公共构造 / implements `AutoCloseable` / 包级工厂与 `requireRows`、`fillValidated` 非 public；`ExcelException` 2 公共构造；无 checked `throws` / 无格式参数；5 类型零第三方 / 框架类型；注解形状；class major 52 清单；pom 依赖口径；无 `META-INF/services` |
| 一次性读 | `ExcelUtilReadTest`（6 例） | `ExcelUtil.readAll` 空文件返回空 `List`；小文件全量读回；`.xls` / `.xlsx` 自动识别；不关闭 `in`；null 参数（`in` / `type`）逐字消息；依赖缺失隔离类加载（场景 12） |
| 一次性写 / 模板一次填充 | `ExcelUtilWriteTest`（8 例） | `ExcelUtil.write` 两个重载读回一致、`sheetName` 生效、`rows` 为 null / 空写表头不抛异常、`out` 不关闭、null 参数（`out` / `type`）逐字消息；`ExcelUtil.fillTemplate` 两个重载一次填充闭环、空列表合法、null 参数与 null 元素（场景 1 / 21）、模板流与 `out` 不关闭 |
| 注解映射 | `AnnotationMappingTest`（12 例） | 默认字段名 / `value` 表头 / `index` 优先 / `@ExcelIgnore` 优先 / 重复 index（场景 9）/ 重复表头（场景 8）/ 无字段（场景 11）/ 不支持类型（场景 10）/ 表头严格相等 / 负 index 非错误（场景 4）/ 真实 `.xls` 样本读回（经 `ExcelUtil.readAll` 与 `ExcelUtil.write`） |
| 流式读 | `ExcelReadTest`（12 例） | 分批回调次数与批大小、默认 `1000`、末批兜底、回调异常（场景 5）、IO 失败与 `IOException` 还原（场景 6）、转换失败（场景 7）、读后 `in` 未关闭、真实 `.xls` 经 `ExcelUtil.readAll` 与 `ExcelUtil.read` 两参 / 四参读回、非 mark 流 `.xls` / `.xlsx`、空内容与截断 `.xls` 场景 6、内存边界（10 万行回调计数） |
| 流式写 | `ExcelWriteTest`（8 例） | `ExcelUtil.writer` + `ExcelSession` 多次追加按序、表头时机、`finish()` / `close()` 幂等、`finish()` 后 `write` 场景 3、不关闭 `out`、默认产出 `PK` 起始且可读回、`LocalTime` 往返、flush 失败场景 13 |
| 异常 | `ExcelExceptionTest`（9 例） | 两构造器语义、三段分类、场景 1–13、16–22 逐字消息与 cause 政策、隔离类加载依赖缺失（覆盖 `ExcelUtil.readAll`、`ExcelUtil.write`、`ExcelUtil.fillTemplate`、`ExcelUtil.template`，场景 12） |
| 模板导出（成功） | `TemplateExportTest`（12 例） | `.xlsx` 模板填充闭环与读回、同会话多批追加、空列表合法、占位符按字段名原样匹配与 null 留空、`ExcelUtil.fillTemplate` 语法糖、指定 Sheet、建会话 `out` 0 字节、`finish` / `close` 幂等、结束后 `fill` 场景 18、页脚下推（`forceNewRow=true`）、`LocalTime` 往返、未填充直接 `finish` 原样输出、成功 / 失败路径流不关闭 |
| 模板导出（异常） | `TemplateExceptionTest`（18 例） | 入参 null / null 元素（场景 1 / 21）、不支持类型与重复 index（场景 10 / 9）、真实 `.xls` 模板 / 非 Excel 字节 / 空模板 / 截断模板场景 16 逐字消息与最内层 cause、Sheet 不存在场景 17、会话混用场景 19 / 20、模板读取失败场景 22、依赖缺失场景 12、填充与 finish 期 IO 场景 6 / 13、失败后会话终止与流未关闭 |

### 9.2 GWT ↔ 测试映射

| GWT | 承载用例 |
| --- | --- |
| GWT-01 | `ExcelUtilReadTest`：`readAll` 12 行 `.xlsx` 读回、`in` 未关闭 |
| GWT-02 | `ExcelUtilReadTest`：0 数据行返回非 null 空 `List` |
| GWT-03 | `ExcelUtilWriteTest`：`write(out, OrderRow.class, rows)` 读回一致、`PK` 起始、`out` 未关闭 |
| GWT-04 | `ExcelUtilWriteTest`：`write(..., "订单", rows)` Sheet 名生效 |
| GWT-05 | `ExcelUtilWriteTest`：`rows` 为 null / 空列表不抛异常、仅表头 |
| GWT-06 | `ExcelUtilReadTest` / `ExcelUtilWriteTest`：null 入参逐字消息；门禁 ⑬ |
| GWT-07 | `TemplateExportTest`：`ExcelUtil.fillTemplate` 四参闭环 |
| GWT-08 | `TemplateExportTest` / `TemplateExceptionTest`：`ExcelUtil.template` 会话建后 `out` 0 字节、多批 `fill` 顺序、幂等 `finish` / `close`、结束后 `fill` 场景 18 |
| GWT-09 | `TemplateExportTest` / `TemplateExceptionTest`：`ExcelUtil.fillTemplate` 指定存在 / 不存在 Sheet（场景 17） |
| GWT-10 | `TemplateExceptionTest`：`fillTemplate` / `fill` 的 null 入参与 null 元素逐字消息；门禁 ⑬ |
| GWT-11 | `TemplateExportTest`：空列表经 `ExcelUtil.fillTemplate` 与 `ExcelUtil.template` + `fill` 合法、可读回 0 行 |
| GWT-12 | `TemplateExportTest`：占位符按字段名原样匹配、排除字段不出现、null 留空 |
| GWT-13 | `TemplateExportTest` / `TemplateExceptionTest`：真实 `.xls` 模板经 `ExcelUtil.template` 与 `ExcelUtil.fillTemplate` 均场景 16、最内层 cause、`out` 0 字节、两流未关闭 |
| GWT-14 | `TemplateExceptionTest`：非 Excel 字节、空模板、截断 `.xlsx` 场景 16；`out` 0 字节 |
| GWT-15 | `ExcelReadTest` / `AnnotationMappingTest`：真实 `.xls` 与 `.xlsx` 经 `ExcelUtil.readAll`、`ExcelUtil.read` 两参与四参读回一致 |
| GWT-16 | `ExcelReadTest` / `ExcelWriteTest` / `TemplateExportTest` / `TemplateExceptionTest`：成功与失败路径流均未关闭 |
| GWT-17 | `ExcelWriteTest`：`ExcelUtil.writer` 建会话 `out` 0 字节、两次 `write` 后读回、表头一次、`finish` 后再 `write` 场景 3、未写直接 `finish` 仅表头 |
| GWT-18 | `TemplateExceptionTest`：writer 会话 `fill` 场景 19、模板会话 `write` 场景 20（消息提示 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`） |
| GWT-19 | `ExcelExceptionTest` / `TemplateExceptionTest`：隔离类加载覆盖 `ExcelUtil.readAll`、`ExcelUtil.write`、`ExcelUtil.fillTemplate`、`ExcelUtil.writer`、`ExcelUtil.template`，场景 12 消息逐字、非 `NoClassDefFoundError`、`out` 0 字节、流未关闭 |
| GWT-20 | `AnnotationMappingTest`：经 `ExcelUtil.readAll` / `ExcelUtil.write` 验证字段参与、注解优先级与表头匹配 |
| GWT-21 | `AnnotationMappingTest` / `TemplateExceptionTest`：重复 index / 重复表头 / 不支持类型 / 转换失败逐字消息、内置类型往返（`LocalTime` / `char` 字符串化） |
| GWT-22 | `ExcelExceptionTest` / `ExcelReadTest` / `ExcelWriteTest` / `TemplateExceptionTest`：IO、回调、flush、模板读取失败场景 5 / 6 / 13 / 22 保留 cause |
| GWT-23 | `PublicApiContractTest` / 源码断言：`ExcelException` 为 `RuntimeException` 子类、仅两个公共构造、公共方法无 checked `throws` |
| GWT-24 | 门禁 ⑤⑥⑪、`PublicApiContractTest`、源码扫描：根包 5 类型、`ExcelUtil` 11 个公共静态方法 + 私有无参构造、`ExcelSession` 4 个公共方法 + 2 私有构造 + 包级成员非 public、均 `public final`、5 类型零第三方 / 框架字面量 |
| GWT-25 | `ArchitectureBoundaryTest`（14 例）、`PublicApiContractTest`（11 例）、`javap`、`dependency:tree` |
| GWT-26 | demo 编译与页面检查、文本扫描：`ExcelDemoService` 等调用 `ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession`；demo 与模块、根 README 统一使用 `ExcelUtil` / `ExcelSession` |
| GWT-27 | 文档内容检查：`README.md`、`AGENTS.md`、`CHANGELOG.md`、`docs/prd.md`、`docs/design.md`、`docs/testing.md`、根 `README.md` 的 `aifei-excel` 段落、demo `README.md` 与页面 / 配置注释均为基线精简版、术语一致 |
| GWT-28 | `mvn clean verify` 0 failure / 0 error / 0 skipped；测试计数、测试类表与 GWT 覆盖台账与 `docs/testing.md` 一致；主 JAR class major 52；依赖树仅允许清单 |

### 9.3 demo 端点与页面（`aifei-excel-demo`，不发布，端口 18150）

- 位置：仓库根 `aifei-excel-demo/`（与 `aifei-excel/` 平级）；依赖 `io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT` + `com.alibaba:easyexcel:3.3.2`（消费方自带，验证 `optional`）+ `cn.aifei:aifei:1.1.2` 等框架构件（demo 以 `compile` 自带）。
- 形态：自写 HIO（包名 `cn.hg.aifei.excel.demo`）+ 单页静态层（`webapp/view/excel/index.html`）+ `ExcelDemoService` + `DemoAppConfig` + 启停脚本；离线可跑、零日志绑定。
- 端点契约（HTTP 恒 200，语义由信封 `code` 承载；`/excel/demo/...`）：

| 端点 | 方法 | 说明 | 数据来源 |
| --- | --- | --- | --- |
| `/excel/demo/page` | GET | 演示页视图 | `view/excel/index.html` |
| `/excel/demo/state` | GET | `{ easyExcelAvailable, version: "3.3.2" }` | demo 自身探测 |
| `/excel/demo/parse` | POST | multipart 上传 `.xls` / `.xlsx`（内核自动识别）+ `batchSize`（缺省 1000）；损坏 / 无法解析时信封 `code != 0` 且 `msg` 为可读异常消息 | `ExcelUtil.read` 分批回调统计 |
| `/excel/demo/export-once` | GET | 一次性导出 xlsx（12 行示例） | `ExcelUtil.write` |
| `/excel/demo/export-stream` | GET | 流式导出 xlsx（`rows` 缺省 50000，分批 `write` 后 `finish`） | `ExcelUtil.writer` 会话（`ExcelSession`） |

- 页面展示：上传解析结果（文件名 / 总行数 / 批次数 / 表头 / 样例）、一次性导出与流式导出下载、依赖状态；文案使用 `ExcelUtil` / `ExcelSession` 术语；上传接受 `.xls` / `.xlsx`。demo 不得为展示要求库模块新增公共 API。
- 模板导出演示不在本期范围。

---

## 10. 基线验收要点

| # | 判定 | 验证通道 |
| --- | --- | --- |
| 1 | 根包公共类型精确 5 个：`ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`；无其它公共类型或兼容别名 | 门禁 ⑤⑥ + `PublicApiContractTest` |
| 2 | 公共签名与 §2 逐字一致：`ExcelUtil` 11 个静态方法 / 私有无参构造 / 不 implements `AutoCloseable`、`ExcelSession` 4 个公共方法 / 2 私有构造 / implements `AutoCloseable` / 包级成员非 public、均 `public final`；零第三方 / 框架类型、无 checked `throws`、无格式参数 | `PublicApiContractTest` + 门禁 ⑥ |
| 3 | 注解：`@ExcelColumn` 仅 `value`（默认 `""`）/ `index`（默认 `-1`）；`@ExcelIgnore` 无属性；无 SPI / provider | 门禁 ⑨⑪ + 契约测试 |
| 4 | 行为语义：流式读分批与 `O(batchSize)`、0 数据行不回调、读后不关流；`readAll` 空结果空 `List`、仅小文件；writer 同会话多次追加、表头时机、`finish` 幂等；模板会话多批 `fill`、空列表合法、占位符按字段名原样匹配、`forceNewRow=true` 页脚下推、非流式内存边界；会话类型互斥；`LocalTime` / `char` 字符串化 | `ExcelUtilReadTest` / `ExcelUtilWriteTest` / `ExcelReadTest` / `ExcelWriteTest` / `TemplateExportTest` / `AnnotationMappingTest` |
| 5 | 格式：读入 `.xls` / `.xlsx` 由内核按内容自动识别；`.xls` 模板交内核处理并在创建会话时场景 16（保留最内层 cause）；写侧无格式参数、默认产出 `.xlsx`（`PK` 起始）；模块无自造格式拒绝消息 | `ExcelReadTest` / `TemplateExportTest` / `TemplateExceptionTest` |
| 6 | 异常：场景 1–13、16–22 逐字消息、cause 政策、唯一构造点 `ExcelErrors`、方法名参数沿用 `readAll` / `write` / `fillTemplate`（会话为 `fill` / `write`）、场景 19 / 20 提示入口为 `ExcelUtil.template(...)` / `ExcelUtil.writer(...)`；依赖缺失可读失败；失败不降级、不静默跳过、失败前不写字节 | `ExcelExceptionTest` / `TemplateExceptionTest` / 门禁 ⑬ |
| 7 | 流所有权：所有成功与失败路径不关闭调用方流（含模板流） | `ExcelReadTest` / `ExcelWriteTest` / `TemplateExportTest` / `TemplateExceptionTest` |
| 8 | 构建与门禁：`ArchitectureBoundaryTest` 14 例全绿且其余 11 例未放宽、⑫ 目标 `ExcelUtil.java`；主 JAR 全部 class major 52；依赖树仅 `easyexcel:3.3.2`（`optional`）及传递项 + `junit:4.13.2`（`test`）；Java 8 语法与 API | 构建日志 / `javap` / `dependency:tree` |
| 9 | 全量验证：`aifei-excel/` 内 `mvn clean verify` 为 `Failures: 0 / Errors: 0 / Skipped: 0`；测试类表、计数与 GWT 覆盖与 `docs/testing.md` 一致 | 构建日志 + `docs/testing.md` |
| 10 | 文档与 demo：模块文档、根 README `aifei-excel` 段落、demo README / 页面 / 配置注释均为基线精简版，术语统一为 `ExcelUtil` / `ExcelSession`，不含历史增量章节与过程记录、口径互不矛盾；demo 编译通过、页面 200、端点真实读写可用、调用 `ExcelUtil.write` / `ExcelUtil.writer` + `ExcelSession` | 文件内容扫描 / demo 构建与访问 |
