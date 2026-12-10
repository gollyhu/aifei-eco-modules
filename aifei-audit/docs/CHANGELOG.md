# 变更日志

本文件记录 `io.github.gollyhu:aifei-audit` 对外可感知的变化。
版本号遵循 SNAPSHOT 纪律：未正式发布的主线固定为 `x.y.z-SNAPSHOT`，条目按目标正式版归集。

## 1.0.0（未发布）

首个正式版，**尚未发布到 Maven 仓库**；仓库内坐标仍为 `1.0.0-SNAPSHOT`。

### 新特性

| 能力 | 说明 |
| --- | --- |
| 动作类型 `actionType` | 事件新增动作类型字段，取值来自 11 个标准动作（登录 / 登出 / 查询 / 新增 / 修改 / 删除 / 导出 / 导入 / 授权 / 权限回收 / 其他）。注解用 `@Audit(type = ...)` 声明，手动埋点用 `AuditKit` 的显式重载声明；未声明时统一为「其他」，不由动作码推导。 |
| 来源终端 `terminal` | 事件新增来源终端，含 IP、浏览器、浏览器版本、操作系统、设备标识、客户端版本、User-Agent 共 7 个子项，经 `AuditPlugin#setTerminalSupplier` 注入；不注入时该字段为 `null`，不臆造默认值。 |
| 访问入口 `access` | 事件新增访问入口，含访问渠道（Web 控制台 / 移动端 / 小程序 / 开放 API / 批量任务 / 消息消费 / 定时任务 / 其他）与具体入口（页面路径或任务名），经 `AuditPlugin#setAccessSupplier` 注入；入口原文按摘要长度上限截断。 |
| 服务端实例 `serverInstance` | 事件新增服务端实例标识，取值来自配置 `audit.instance`，便于多实例部署下区分事件来源。 |
| 返回值摘要 `outSummary` | 可按方法或全局开关采集业务方法返回值摘要，默认关闭。文件、二进制、流不记录内容；集合、Map、数组只记录类型与规模；文本按独立上限截断。开关为配置 `audit.out.enabled` 或注解 `@Audit(out = true)`（两者取或）。 |
| 业务私有扩展 `extensions` | 事件新增业务私有扩展（不可变字符串键值表），为闭集字段覆盖不到的业务维度兜底；空白键、空白值在构造时丢弃，空表以不可变空 Map 呈现。 |
| 手动埋点重载 | `AuditKit` 新增 4 个显式重载：成功事件可指定动作类型、或动作类型加扩展；失败事件可指定动作类型（错误码取异常类全名或由调用方给出）。原有 4 个重载保留，语义为「其他」动作类型、无扩展。 |

### 变更

| 变更项 | 变更前 | 变更后 |
| --- | --- | --- |
| 事件字段 | 15 个 | 20 个（新增 `actionType`、`terminal`、`access`、`serverInstance`、`outSummary`、`extensions`，移除 `client`） |
| 事件构造器 | 15 参 | 唯一 20 参构造器，参数顺序与字段顺序一致 |
| 枚举读取方式 | 各枚举各自定义 | 所有嵌套枚举统一提供 `code()`（稳定机器码）与 `label()`（简体中文可读名），`Result` 一并补齐 |
| `@Audit` 属性 | `action` / `desc` / `args` / `mask` | 新增 `type()`（默认「其他」）与 `out()`（默认 `false`） |
| 装配入口 | `setTraceIdSupplier` / `setClientSupplier` | 保留 `setTraceIdSupplier`，新增 `setTerminalSupplier` / `setAccessSupplier` |
| 配置项 | 7 个 | 10 个，新增 `audit.out.enabled`（默认 `false`）、`audit.out.max-length`（默认 `512`）、`audit.instance`（默认不采集） |

#### 不兼容变更（未发布，不影响既有用户）

| 移除项 | 替代方式 |
| --- | --- |
| 事件字段 `client` | 使用 `terminal` 的 7 个子项（IP、浏览器、操作系统、设备标识、客户端版本、User-Agent 等） |
| 配置键 `audit.client.enabled` | 不再需要；终端信息改由 `AuditPlugin#setTerminalSupplier` 提供，不注入即不采集 |
| `AuditPlugin#setClientSupplier` | 改用 `AuditPlugin#setTerminalSupplier` |
| 15 参事件构造器 | 使用 20 参构造器（手动构造事件的场景请按字段顺序补齐 5 个新参数） |

上述 API 在 1.0.0 之前从未发布到任何 Maven 仓库，删除不构成对既有用户的破坏，因此版本号不因删除 `client` 而升主版本。

### 修复

本版为首个正式版，无对外缺陷修复条目。

### 已知问题

| 问题 | 影响与规避 |
| --- | --- |
| `terminal` 的 7 个子项不做截断 | 超长 User-Agent 会以全长写入事件。对事件体积敏感时，请在 `setTerminalSupplier` 内自行裁剪后再返回。 |
| `access.entry` 复用入参摘要上限 `audit.args.max-length` | 未单独设键。把该键设为 `0` 会同时静音入参摘要与访问入口；需要保留入口时请设为正数。 |
| 手动埋点无携带扩展的失败重载 | `AuditKit` 目前只在成功事件上支持 `extensions`；失败事件如需扩展，请改用注解路径或自行记录。 |
| `extensions` 不脱敏、不截断 | 由业务方自负：不要把敏感数据或超长文本放进扩展表，模块不做二次加工。 |
