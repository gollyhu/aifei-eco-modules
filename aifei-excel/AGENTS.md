# aifei-excel 开发约束

`aifei-excel` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`docs/design.md`（§2 的 5 个公共类型签名、§5 异常语义表、§6 门禁断言）。

## 专属硬约束

- **依赖（不可推翻）**：pom 仅 `com.alibaba:easyexcel:3.3.2`（`optional`，唯一第三方内核）与 `junit:junit:4.13.2`（`test`）；模块不声明任何 `cn.aifei` 依赖，源码零 `cn.aifei.*` 引用；不得新增其它第三方依赖、不得引入任何日志绑定（`slf4j-simple` / `logback` / `log4j`；EasyExcel 传递的 `slf4j-api` 仅 API，绑定由消费方自选）；零 DB（禁 `import java.sql.`、不声明 JDBC / 连接池坐标）、零 Web 面（禁 `import io.undertow.`）。
- **公共面精确 5 类型**：根包 `cn.hg.aifei.excel` 恰 `ExcelUtil` / `ExcelSession` / `ExcelException` / `ExcelColumn` / `ExcelIgnore`；不得增删改名，变更须先改 `docs/design.md` §2 并过设计决策。公共签名零第三方类型、零框架类型（只出现 JDK 类型 + 本模块类型；`internal.easyexcel` 类型不得出现在任何公共签名）。
- **无 provider / 无 SPI / 无 `META-INF/services`**：无自定义转换器 SPI；`@ExcelColumn` 只有 `value` / `index` 两属性，`@ExcelIgnore` 无属性。
- **类型职责与命名**：`ExcelUtil` 为唯一无状态静态入口（`public final` + 私有无参构造 + 全 `static`，不 implements `AutoCloseable`），收敛全部 11 个公共静态方法（`readAll` / `read` / `write` / `fillTemplate` / `writer` / `template` 各自重载）；`ExcelSession` 为有状态会话对象（`public final implements AutoCloseable`，2 个私有构造 + 包级创建工厂 `openWriter` / `openTemplate`），只出 4 个公共方法 `write` / `fill` / `finish` / `close`，由 `ExcelUtil.writer` / `ExcelUtil.template` 创建；`ExcelUtil` 只出静态方法、不出会话状态，`ExcelSession` 只出会话方法、不出静态入口。本模块无 `Kit` 形态类型。

## 门禁与唯一定义点

`ArchitectureBoundaryTest`，断言口径以 `docs/design.md` §6 为唯一定义点，不得为兼容错误用法而放宽或绕过；新增例外必须先改 `docs/design.md` §6 再改断言。门禁外构建期断言：主 JAR 全部 class major = 52；`mvn dependency:tree` 仅 `easyexcel:3.3.2`（`optional`）及其传递项 + `junit:4.13.2`（`test`）。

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
| 会话类型互斥与 `ExcelUtil` 公共入口参数校验顺序 | 根包 `ExcelUtil` / `ExcelSession` |
| 流所有权（一律不关闭调用方流，含模板流） | 根包公共 API javadoc 契约 |

## 专属纪律与验证

- 5 个公共类型的每个公共方法必须写全 `@param` / `@return` / `@throws ExcelException`（`ExcelException` 两个构造器写 `@param`）；注解属性写用途与缺省语义；`internal` 成员在非自明处书写。
- 全部单测离线：`.xlsx` / `.xls` / 模板样本由测试现场生成，不提交二进制到仓库。
- 在 `aifei-excel/` 根目录执行：`mvn clean verify`；`mvn test -Dtest=ArchitectureBoundaryTest`；`mvn dependency:tree`（仅 easyexcel + junit）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

## 极简约束

- 公共面精确 5 类型；不得新增公共类型、公共方法、配置键、SPI 或自定义转换器扩展；变更先走设计决策。
- 字段映射与表头匹配规则只在 `internal.easyexcel.RowMapper` 定义，读、写、模板三条路径不得各自复制。
- 异常统一为 `ExcelException` 并保留 cause；流所有权（不关闭调用方流）不得被实现擅自改变。
- 内核 easyexcel 保持 `optional`；不得新增第三方、`cn.aifei` 依赖或日志绑定，不得引入 DB / Web 面。
- 入口保持扁平，不为单个功能新增 Builder / Factory / 分层。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
