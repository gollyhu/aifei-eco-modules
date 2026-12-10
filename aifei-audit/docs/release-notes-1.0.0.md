# aifei-audit 1.0.0 发布说明与运行手册

> 版本归属：1.0.0（首个正式版）。当前源码坐标为 `1.0.0-SNAPSHOT`，**尚未发布到 Maven 仓库**；本文件描述的是 1.0.0 正式版发布物与其使用方式。

## 1. 发布物清单

| 产物 | 路径 | 大小（字节） | 说明 |
| --- | --- | --- | --- |
| 库本体 | `aifei-audit/target/aifei-audit-1.0.0-SNAPSHOT.jar` | 46,004 | 唯一需要交付的构件，含 50 个条目（36 个 class + 14 个目录与 META-INF 条目） |
| 示例工程 | `aifei-audit-demo/target/aifei-audit-demo-1.0.0-SNAPSHOT.jar` | 51,842 | 验证用示例，不对外发布；jar 无 `Main-Class`，须按 `start-demo.bat` 以 classpath 方式启动 |

坐标：

| 项 | 值 |
| --- | --- |
| groupId | `io.github.gollyhu` |
| artifactId | `aifei-audit` |
| version | `1.0.0-SNAPSHOT`（正式版发布后为 `1.0.0`） |
| packaging | `jar` |

jar 内新增嵌套类型（可用 `unzip -l` 复核）：

| 条目 | 大小（字节） |
| --- | --- |
| `cn/hg/aifei/audit/AuditEvent$ActionType.class` | 2,204 |
| `cn/hg/aifei/audit/AuditEvent$Channel.class` | 2,026 |
| `cn/hg/aifei/audit/AuditEvent$Terminal.class` | 1,823 |
| `cn/hg/aifei/audit/AuditEvent$Access.class` | 1,427 |
| `cn/hg/aifei/audit/AuditEvent$Result.class` | 1,658 |
| `cn/hg/aifei/audit/AuditEvent.class` | 7,739 |

## 2. 环境要求

| 项 | 要求 |
| --- | --- |
| 运行时 JDK | JDK 8 及以上；产物字节码主版本 52（Java 8），高版本 JDK 可直接运行 |
| 构建 JDK | 构建机为 JDK 19.0.1 + Maven 3.8.3，`-source/-target` 固定为 1.8 |
| 第三方运行时依赖 | 无。模块零生态依赖，只以 `provided` 引用框架内核 `cn.aifei:aifei:1.1.2`，由消费方自带，不向下游传递 |
| 框架内核 | 需提供 `cn.aifei:aifei`（1.1.2，`provided`）及其容器能力（`Aop` / `Scanner` / `Plugin` / `Prop`） |
| 测试依赖 | 仅 `junit`（`test` 作用域）；模块不引入任何日志绑定，日志经框架日志门面输出 |
| 构建命令 | `mvn -o clean verify`（离线）；无网络环境需保证本地仓库已有 compiler / surefire / jar 插件 |

依赖声明示例（消费方 `pom.xml`）：

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>io.github.gollyhu</groupId>
            <artifactId>aifei-eco-bom</artifactId>
            <version>1.0.0-SNAPSHOT</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>

<dependencies>
    <dependency>
        <groupId>io.github.gollyhu</groupId>
        <artifactId>aifei-audit</artifactId>
    </dependency>
</dependencies>
```

## 3. 配置项

全部配置项在插件 `start()` 时一次性解析校验，取值非法即启动失败，报错含键名与原值。

### 3.1 必须配置

| 键 | 取值 | 说明 |
| --- | --- | --- |
| （无） | — | 模块有完整默认值，不配置任何键也能启动并采集事件；`audit.enabled` 默认 `true` |

实际接入时建议至少显式给出 `audit.enabled` 与 `audit.module`，便于运维定位。

### 3.2 可选配置

| 键 | 默认值 | 取值规则 | 说明 |
| --- | --- | --- | --- |
| `audit.enabled` | `true` | `true` / `false` | 总开关；关闭后插件正常启动但不采集 |
| `audit.fail-fast` | `false` | `true` / `false` | 落点异常时的策略：`false` 吞掉异常并记模块日志，业务返回值不变；`true` 向上抛出 |
| `audit.args.enabled` | `false` | `true` / `false` | 全局入参摘要开关，与注解 `args = true` 取或 |
| `audit.args.max-length` | `512` | 十进制非负整数 | 入参摘要长度上限；**同时约束 `access.entry`**，设为 `0` 会同时静音两者 |
| `audit.out.enabled` | `false` | `true` / `false` | **新增**：全局返回值摘要开关，与注解 `out = true` 取或 |
| `audit.out.max-length` | `512` | 十进制非负整数 | **新增**：返回值摘要长度上限，与入参上限相互独立；`0` 表示不记录 |
| `audit.module` | 空 | 自由文本 | 业务模块标识，空白归一为空（事件字段为 `null`） |
| `audit.instance` | 空 | 自由文本 | **新增**：服务端实例标识，写入 `serverInstance`；空白归一为空 |
| `audit.scan.packages` | 空 | 逗号分隔包名 | 注解扫描包；与 `addScanPackages` 合并去重 |
| `audit.scan.classes` | 空 | 逗号分隔全限定类名 | 注解扫描类；用于 jar / fat-jar 场景兜底 |

配置示例：

```properties
audit.enabled = true
audit.fail-fast = false
audit.args.enabled = false
audit.args.max-length = 512
audit.out.enabled = false
audit.out.max-length = 512
audit.module = order-center
audit.instance = order-center-01
audit.scan.packages = com.example.order.service
```

## 4. 装配与启动验证

### 4.1 装配三步

| 步骤 | 动作 | 要点 |
| --- | --- | --- |
| 1 | 注册落点：向容器注册唯一 `AuditSink` 实现 | 容器内**只允许一个** `AuditSink`；已启用但未注册时启动会打一条告警，且不采集事件 |
| 2 | 挂拦截器：把 `new AuditInterceptor()` 作为**第一个**拦截器传入 `routes.scan(...)` | 拦截器数组下标 0 为最外层，顺序颠倒会导致审计完全失效 |
| 3 | 加插件：`plugins.add(new AuditPlugin(prop).addScanPackages("...").setTerminalSupplier(...).setAccessSupplier(...))` | 三个 `set*Supplier` 均可省略；省略即对应字段为 `null` |

参考装配（示例工程 `DemoAppConfig`）：

```java
// 1) 落点
AopKit.get().addSingletonObject(AuditSink.class, event -> {
    // 同步直写：不得抛受检异常、不得回调业务方法（避免递归采集）
    System.out.println(event);
});

// 2) 拦截器（必须是第一个）
routes.scan("com.example.order.service", new AuditInterceptor());

// 3) 插件
plugins.add(new AuditPlugin(prop)
        .addScanPackages("com.example.order.service")
        .setTraceIdSupplier(TraceKit::getTraceId)
        .setTerminalSupplier(() -> new AuditEvent.Terminal(
                "10.0.0.7", "Chrome", "131.0", "Windows 11", "dev-001", "2.3.0", "Mozilla/5.0 ..."))
        .setAccessSupplier(() -> new AuditEvent.Access(AuditEvent.Channel.WEB_CONSOLE, "/order/list")));
```

### 4.2 打一个带注解的方法

```java
@Audit(action = "order:create", desc = "创建订单", type = AuditEvent.ActionType.CREATE,
       args = true, mask = {1}, out = true)
public String createOrder(String sku, String password) {
    return "OK";
}
```

### 4.3 观察事件字段（判定审计是否真的工作）

对落点收到的 `AuditEvent` 逐项核对，全部命中即视为生效：

| 检查点 | 期望 |
| --- | --- |
| 事件是否到达 | 调用一次被注解方法后，`AuditSink#accept` 恰好被调用一次（同步、同线程） |
| 20 个字段齐备 | `getEventId` / `getOccurredAt` / `getAction` / `getActionType` / `getModule` / `getDesc` / `getActorId` / `getActorName` / `getTarget` / `getArgsSummary` / `getOutSummary` / `getResult` / `getErrorCode` / `getErrorMessage` / `getElapsedMillis` / `getTraceId` / `getTerminal` / `getAccess` / `getServerInstance` / `getExtensions` 均可读 |
| `actionType` | 等于注解声明的类型（`CREATE`）；未声明时为 `OTHER` |
| `terminal` / `access` | 等于 supplier 返回值；未注入 supplier 时为 `null` |
| `serverInstance` | 等于 `audit.instance` 配置值；未配置为 `null` |
| `outSummary` | 未开启 `audit.out.enabled` 且注解无 `out = true` 时为 `null`；开启后为返回值摘要 |
| `extensions` | 注解路径恒为空 Map（非 `null`）；手动埋点带扩展时按传入顺序可见 |
| 失败路径 | 业务方法抛异常时事件照常产生，`result` 为 `FAILURE`，异常原样上抛给调用方 |
| 落点异常 | `audit.fail-fast = false` 时业务返回值不变；`true` 时异常上抛 |

可运行示例工程做端到端验证（Windows）：执行 `aifei-audit-demo/start-demo.bat`，页面 `http://localhost:18160/`，端点含 `/audit/demo/annotated`、`/manual`、`/masked`、`/failure`、`/sink/fail`、`/sink/switch`。

## 5. 回滚方法

| 场景 | 回滚动作 |
| --- | --- |
| 本模块首版，无上一发布版可回退 | 回滚 = 移除依赖与配置并恢复到变更前源码提交：删除消费方 `pom.xml` 中的 `aifei-audit` 依赖、移除 `AuditPlugin` / `AuditInterceptor` 装配、删除 `audit.*` 配置项，然后把源码恢复到变更前提交 |
| 已安装到本地仓库，需清理本地安装态 | 删除本地仓库目录 `~/.m2/repository/io/github/gollyhu/aifei-audit/1.0.0-SNAPSHOT/`（Windows 为本机 Maven 仓库对应路径） |
| 需要保留采集但临时止血 | 置 `audit.enabled = false` 后重启，插件正常启动、不再采集事件，业务无改动 |

回滚后必须复核两点：容器内已无 `AuditSink` 注册残留（否则只是不再产事件）、`routes.scan` 已不再传入 `AuditInterceptor`（否则拦截器空转仍会读注解）。

## 6. 构建校验记录

| 校验项 | 命令 | 结果 |
| --- | --- | --- |
| 模块完整构建 | `cd aifei-audit && mvn -o clean verify` | BUILD SUCCESS，`Tests run: 116, Failures: 0, Errors: 0, Skipped: 0`，产出 `aifei-audit-1.0.0-SNAPSHOT.jar` |
| 安装到本地仓库 | `cd aifei-audit && mvn -o -DskipTests install` | BUILD SUCCESS，jar 与 pom 均安装至 `io/github/gollyhu/aifei-audit/1.0.0-SNAPSHOT/` |
| 示例工程构建 | `cd aifei-audit-demo && mvn -o clean package` | BUILD SUCCESS，产出 `aifei-audit-demo-1.0.0-SNAPSHOT.jar` |
| 嵌套类型入包 | `unzip -l aifei-audit-1.0.0-SNAPSHOT.jar` | `AuditEvent$ActionType` / `$Channel` / `$Terminal` / `$Access` / `$Result` 五个 class 均在包内 |
| 字节码目标 | 读取 class 文件头 | 主版本 52，即 Java 8 兼容 |

## 7. 发布前置条件（尚未满足，本版未执行发布）

| 项 | 状态 |
| --- | --- |
| 发布根 BOM `aifei-eco-bom:1.0.0-SNAPSHOT` | 未发布；子模块 `deploy` 前必须先完成 |
| sources / javadoc 构件 | 当前构建未产出 `-sources.jar` / `-javadoc.jar`；Maven Central 要求两者齐备，发布前需补配置 |
| `deploy` / `-Pcentral-release` | 未执行，需用户授权与签名环境（GPG） |
| 版本号 | 保持 `1.0.0-SNAPSHOT`，正式发布时去 `-SNAPSHOT` |
