# aifei-excel

aifei 生态的 **Excel 读写与模板导出门面**（库模块 / SDK）：注解表头映射、一次性便捷读写、流式分批读写、模板填充导出；读入 `.xls` / `.xlsx` 由内核按文件内容自动识别，写出与模板导出默认产出 `.xlsx`，唯一内核 easyexcel 可选引入。

- 坐标：`io.github.gollyhu:aifei-excel:1.0.0-SNAPSHOT`（`packaging=jar`）；包名 `cn.hg.aifei.excel`
- Java 8（class major 52）；公共签名零第三方 / 零框架类型；零日志绑定、零 DB、零 Web 面；无 Plugin、无配置键、无 provider / SPI
- 根包精确 **5 个公共类型**：

| 类型 | 职责 |
| --- | --- |
| `ExcelUtil` | 无状态静态入口：`readAll` 一次性全量读、`read` 分批读、`write` 一次性写、`fillTemplate` 模板一次填充、`writer` / `template` 创建会话（全部为 `public static` 方法） |
| `ExcelSession` | 有状态会话对象：writer 会话 `write` 追加、模板会话 `fill` 填充、`finish` / `close` 幂等收尾（`implements AutoCloseable`） |
| `ExcelException` | 唯一异常（`extends RuntimeException`），业务方只 `catch`、不 `new` |
| `ExcelColumn` | 字段注解：`value` 表头名 / `index` 列序 |
| `ExcelIgnore` | 字段注解：读写与模板填充均排除该字段 |

## 快速开始

### 依赖声明

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-excel</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 读写与模板导出内核：optional，不向下游传递；要用读写或模板导出能力就必须显式引入 -->
<dependency>
    <groupId>com.alibaba</groupId>
    <artifactId>easyexcel</artifactId>
    <version>3.3.2</version>
</dependency>
```

> 本模块 pom 不声明任何 `cn.aifei` 依赖（仅 `com.alibaba:easyexcel:3.3.2` `optional` 与 `junit:junit:4.13.2` `test`），消费方应用自带自身框架构件。
>
> **可选依赖警告**：`com.alibaba:easyexcel:3.3.2` 为 `optional`，**不会**随本模块传递。消费方未显式引入时，首次调用任一读写或模板导出入口抛 `ExcelException`，消息为 `excel: com.alibaba:easyexcel:3.3.2 is required, add it to your dependencies`，不会泄漏裸 `NoClassDefFoundError`。这是「能力按需引入」，不引则读写与模板导出完全不可用。

### 行模型

行模型 POJO 须有**可访问的无参构造器**；默认扫描当前类声明的全部字段（不含父类，`static` / `transient` 字段跳过），字段可为 `private`。

```java
public class OrderRow {

    @ExcelColumn(index = 0)                 // 第 0 列，按列位置定位（优先于表头名）
    private long id;

    @ExcelColumn(value = "订单号")          // 表头名 = "订单号"
    private String orderNo;

    private BigDecimal amount;              // 无注解：表头名 = 字段名原样 "amount"

    @ExcelIgnore                            // 读写两侧都排除；即使同时标 @ExcelColumn 也排除
    private String internalMemo;

    public OrderRow() { }
    // getter / setter 省略
}
```

- `@ExcelColumn` 仅 `value`（表头名，缺省用字段名原样）与 `index`（列序，0 起；`>= 0` 时按列位置定位，优先于表头名）；无 `converterClass` 等自定义转换器入口。
- 表头名**严格相等**匹配（`String.equals`）：不折叠大小写、不做驼峰 / 下划线互转；未匹配到字段的表头列忽略，匹配不到表头的字段保持 Java 默认值。
- 两个字段 `index` 相同或表头出现重复名称 → `ExcelException`；全部字段被 `@ExcelIgnore`（或无字段）→ 读返回空对象行、写仅表头，均不抛异常。

## 常用用法

### 一次性读（`ExcelUtil.readAll`）

一次性把全部数据行读进 `List`，**内存 O(行数)，仅定位小文件**；大文件请用 `ExcelUtil.read` 分批。无数据行返回非 null 空 `List`。

```java
List<OrderRow> rows = ExcelUtil.readAll(in, OrderRow.class);
```

### 一次性写（`ExcelUtil.write`）

列表一次写，等价于「`ExcelUtil.writer(...)` → `write(rows)` → `finish()`」；`rows` 为 null / 空时写表头后结束，不抛异常；`sheetName` 为空使用默认 Sheet 名；不关闭 `out`。

```java
ExcelUtil.write(out, OrderRow.class, rows);
ExcelUtil.write(out, OrderRow.class, "订单", rows);
```

## 流式与会话（`ExcelUtil` + `ExcelSession`）

### 分批读（`ExcelUtil.read`）

按行 SAX 解析，累积满 `batchSize` 行回调一次，末批不足亦回调一次；0 数据行（仅表头 / 空 Sheet）不回调空批；回调后本模块不再持有该批引用，内存 `O(batchSize)`，与文件总行数无关。两参重载默认 `batchSize=1000`。回调内抛异常会包装为 `ExcelException`（保留 cause）并中止读，后续批次不再回调。

```java
ExcelUtil.read(in, OrderRow.class, batch -> handle(batch));         // 默认 batchSize = 1000
ExcelUtil.read(in, OrderRow.class, 500, batch -> handle(batch));    // 指定 batchSize
```

### 多次追加写（`ExcelUtil.writer`）

`ExcelUtil.writer(...)` 创建 `ExcelSession` 会话时不写 `out`；首次 `write`（含空列表）写一次表头，同实例多次 `write` 按调用顺序追加到同一 Sheet；`finish()` / `close()` 幂等收尾（flush + 关闭内核 writer，不关闭 `out`）；已 `finish()` 后再 `write` 抛 `ExcelException`。`write` / `finish` 返回 `void`，分步调用。

```java
ExcelSession writer = ExcelUtil.writer(out, OrderRow.class, "订单");
writer.write(batch1);
writer.write(batch2);
writer.finish();

try (ExcelSession session = ExcelUtil.writer(out, OrderRow.class)) {   // close() 等价 finish()
    session.write(batch1);
}
```

## 模板导出

以调用方提供的模板为版式，把行模型列表按 EasyExcel 列表占位符 `{.字段名}` 逐行填入模板并导出；模板列表下方可放置合计 / 页脚行，固定 `forceNewRow=true` 使其随数据行下推保留。

```text
orderNo    | amount
{.orderNo} | {.amount}
TOTAL      | 999
```

```java
// 一次填充导出（默认填充模板第 0 个 Sheet）
ExcelUtil.fillTemplate(templateIn, out, OrderRow.class, rows);
// 指定模板中已存在的 Sheet
ExcelUtil.fillTemplate(templateIn, out, OrderRow.class, "订单", rows);

// 模板会话：创建时不写 out；可分批多次 fill 追加，finish() / close() 幂等
ExcelSession session = ExcelUtil.template(templateIn, out, OrderRow.class);
session.fill(batch1);
session.fill(batch2);
session.finish();
```

- **占位符**：列表占位符 `{.字段名}` 的字段名按行模型**字段名原样严格相等**匹配（不折叠大小写、不做驼峰 / 下划线互转、不支持嵌套路径 / 表达式）；`@ExcelColumn.value` / `index` **不改变**模板占位符名与定位；`@ExcelIgnore`、`static`、`transient` 字段不出现在填充结果中。单值变量 `{字段名}` 本期不填充。
- **数据语义**：字段值为 `null` 时对应单元格留空；`rows` 为空列表合法（输出合法 `.xlsx`、模板静态内容保留、可读回 0 数据行）；`rows` 为 `null` 或含 `null` 元素抛 `ExcelException`，不静默跳过；未填充直接 `finish()` 原样输出模板，不抛异常。
- **Sheet 与会话**：`sheetName` 为空填充模板第 0 个 Sheet，非空要求模板存在同名 Sheet（否则抛 `ExcelException`）；模板会话与 writer 会话按类型互斥（会话混用 `write` / `fill` 抛 `ExcelException`）；`fill` 失败后会话终止，后续 `fill` 抛 `ExcelException`、`finish()` 不再写出数据；多批 `fill` 按调用顺序追加，不重写模板静态区、不重复表头。
- **内存边界**：模板字节整体读入内存并构建工作簿，模板填充为**对象模型、非流式**，内存与模板及产出规模相关，**不承诺 `O(batchSize)`**；大数据量无模板导出仍用 `ExcelUtil.writer`。
- **模板格式失败**：非 Excel 字节、空模板、损坏 / 截断模板与 `.xls` 模板均在创建会话阶段抛 `ExcelException`（消息 `excel: template is not a valid excel file, cause: ...`，保留最内层 cause），失败前 `out` 为 0 字节。

## 注意事项

- **格式口径**：读入 `.xls` / `.xlsx` 由 EasyExcel 按文件内容（签名）自动识别，不依赖文件名，模块不前置判定或拦截；写与模板导出无格式选择参数、不做格式拦截，默认产出由内核决定（当前 `.xlsx`，ZIP 签名 `PK` 起始），不承诺 `.xls` 写出；模板格式与失败口径见上文「模板导出」；模块不自造格式拒绝消息。
- **流所有权与线程**：一律不关闭调用方传入的流（含模板输入流）；`finish()` / `close()` 只 flush 并关闭内核 writer，不关闭 `out`。`ExcelUtil` 静态方法无共享状态、可并发；`ExcelSession` 会话对象非线程安全，须单线程使用。
- **异常**：参数错误、IO 错误、解析转换错误三段全部收敛为 `ExcelException`（公共方法无 checked `throws` 子句），消息带定位信息并保留 cause；业务方只 `catch`、不 `new`；不返回半截数据、不静默跳过错误行。
- **内置类型**：`String`；`int` / `Integer` / `long` / `Long` / `double` / `Double` / `float` / `Float` / `short` / `Short` / `byte` / `Byte`；`boolean` / `Boolean`；`BigDecimal` / `BigInteger`；`java.util.Date`；`java.time.LocalDate` / `LocalDateTime` / `LocalTime`；`char` / `Character`。`char` / `Character` 与 `LocalTime` 写出统一转为字符串（`LocalTime` 为 ISO 格式），读侧可往返还原；其它类型读时转换错误、写与模板填充时报错；无自定义转换器 SPI。
- **能力边界**：不做 CSV；不支持公式 / 图片 / 富文本 / 批注 / 合并单元格 / 超链接 / 条件格式 / 数据验证、加密与宏模板、多 Sheet 高级编排、流式读回退、自定义转换器 SPI / JSR-303、provider / SPI / 多后端、Plugin / 配置键。
- **POI 4.1.2 说明**：本版锁定 `com.alibaba:easyexcel:3.3.2` / POI 4.1.2；升级 POI 需对 easyexcel 做 exclusion 并显式声明 5.5.1，可能破坏二进制兼容，风险为非阻塞项，升级与否由接入方决定。
- **与 `aifei-oss` 的关系**：仅经 `InputStream` / `OutputStream` 组合（导入源 / 导出落盘），不产生代码依赖。

## 参考

- 示例工程：[aifei-excel-demo](../aifei-excel-demo/)（不发布，端口 18150）：上传解析、一次性导出、流式导出；启动 `start-demo.bat`（Linux / macOS 用 `start-demo.sh`），打开 `http://localhost:18150/`。
- 设计文档：[docs/design.md](docs/design.md)（公共契约、行为语义、异常消息与门禁的唯一事实来源）
- 开发约束：[AGENTS.md](AGENTS.md)；测试说明：[docs/testing.md](docs/testing.md)；变更记录：[CHANGELOG.md](CHANGELOG.md)

构建与验证（在 `aifei-excel/` 根目录执行）：

```bash
mvn clean verify
mvn test -Dtest=ArchitectureBoundaryTest
mvn dependency:tree
```

## 极简设计

- **五个公共类型**：`ExcelUtil`（静态入口）、`ExcelSession`（会话）、`ExcelException`、`@ExcelColumn` / `@ExcelIgnore`；无 Plugin、无配置键、无 SPI。
- **注解即映射**：行模型字段默认参与，`@ExcelColumn` 指定表头名或列序，`@ExcelIgnore` 排除；业务不写行列号与单元格代码。
- **两种读写形态**：小文件一次调用 `readAll` / `write` / `fillTemplate`，大文件用 `read` 分批回调或 `writer` / `template` 会话分步追加，入口不堆叠 Builder 与 Factory。
- **格式交内核**：读入 `.xls` / `.xlsx` 由 EasyExcel 按文件内容识别，写出与模板导出默认 `.xlsx`；公共入口不设格式选择参数。
- **失败与资源口径清楚**：所有失败统一收敛 `ExcelException` 并保留 cause；流的所有权归调用方，读不关闭输入流、写不关闭输出流。
- **按需引入内核**：唯一内核 `easyexcel` 为 `optional`，不用不引，缺失时首次调用给出可读异常而不是裸 `NoClassDefFoundError`。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
