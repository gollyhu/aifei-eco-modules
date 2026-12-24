# aifei-excel 开发约束

本文件面向开发代理与贡献者：修改本模块代码前必须遵守的硬约束、包边界与门禁、唯一定义点清单、注释规范与验证命令。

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

`ArchitectureBoundaryTest`（14 例）断言口径以 `docs/design.md` §6 为唯一定义点，不得为兼容错误用法而放宽或绕过；新增例外必须先改 `docs/design.md` §6 再改断言。门禁外构建期断言：主 JAR 全部 class major = 52；`mvn dependency:tree` 仅 `easyexcel:3.3.2`（`optional`）及其传递项 + `junit:4.13.2`（`test`）。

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
| 分批回调：满批触发、末批兜底、异常包装 | `internal.easyexcel.ExcelReaderAdapter` 私有静态内部类 `BatchReadListener` |
| 默认批大小 `1000`（仅两参 `read` 重载） | 根包 `ExcelUtil.DEFAULT_BATCH_SIZE` |
| 一次性读入口与「仅小文件」内存边界声明 | 根包 `ExcelUtil`（`readAll`） |
| 一次性写 / 模板一次填充入口与入参校验顺序 | 根包 `ExcelUtil`（`write` / `fillTemplate`） |
| `rows` 非 null 且无 null 元素的校验（`fill` 与 `fillTemplate` 共用） | 根包 `ExcelSession#requireRows(List, String)` |
| 会话类型互斥（场景 17 / 18）与 `ExcelUtil` 公共入口参数校验顺序 | 根包 `ExcelUtil` / `ExcelSession` |
| 流所有权（一律不关闭调用方流，含模板流） | 根包公共 API javadoc 契约 |

## 契约与用法出处

行为契约以 `docs/design.md` 为唯一事实来源，用法与示例以 `README.md` 为准，本文件只写开发约束，不复制契约条款。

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

## 极简约束

- 公共面精确 5 个类型；不得新增公共类型、公共方法、配置键、SPI 或自定义转换器扩展；变更先走设计决策。
- 字段映射与表头匹配规则只在 `internal.easyexcel.RowMapper` 定义，读、写、模板三条路径不得各自复制。
- 异常统一为 `ExcelException` 并保留 cause；流所有权（不关闭调用方流）不得被实现擅自改变。
- 内核 easyexcel 保持 `optional`；不得新增第三方、`cn.aifei` 依赖或日志绑定，不得引入 DB / Web 面。
- 入口保持扁平，不为单个功能新增 Builder / Factory / 分层；交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核并同步三处文档。
