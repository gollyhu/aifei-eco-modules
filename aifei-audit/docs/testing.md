# aifei-audit 测试说明

> 运行：在模块根目录执行 `mvn -o clean verify`（离线可跑；测试不联网、不连数据库、不启 HTTP）。13 个测试类 + 3 个支撑（`AuditTestUtil` / `CountingSink` / `RecordingLogFactory`），83 个用例。

## 1. 测试支撑

| 类 | 作用 |
| --- | --- |
| `support/AuditTestUtil` | `start(plugin, sink)` 重置容器 → 注册落点 → 启动插件；`startWithoutSink(plugin)` 不注册落点启动；`reset()` 停插件 + `AopKit.get().setAopFactory(new AopFactory())`；`invocation(...)` 按 `Action + Invocation` 真实形态构造调用现场 |
| `support/CountingSink` | 落点替身：记录事件、线程名与计数；`recordingThenFailing` 先记录再抛异常 |
| `support/RecordingLogFactory` | 日志门面替身：捕获 `warn` 并可按次数断言（框架默认 `NoLogFactory` 取日志即抛异常） |

约定：需要告警计数的测试类在 `@BeforeClass` 安装 `RecordingLogFactory`、`@AfterClass` 还原、每个用例前 `clear()`；每个用例后 `AuditTestUtil.reset()`；不得再引入静态 Holder。

## 2. 测试类与覆盖

| 测试类 | 用例数 | 覆盖 |
| --- | --- | --- |
| `MinimalBoundaryTest` | 6 | 门禁 G-01~G-06（见 §3） |
| `AnnotationCollectTest` | 6 | AC-01/02/03/04/12/13/21：注解采集、默认口径、失败事件与原异常、事件号唯一、嵌套调用、拦截器链中内层异常 |
| `AnnotationSummaryTest` | 11 | AC-15/16/17/18：多参逐位摘要、掩码位脱敏（含越界 / 重复 / 乱序下标）、`null` 入参与无入参、`args` 缺省、标量与容器 / 数组返回值摘要、不可记内容与 `out` 缺省、业务失败摘要口径、512 截断、入参 `toString` 抛异常隔离、显式 `type` 与其余维度为空 |
| `ManualRecordTest` | 4 | AC-07/13/14/10：成功 / 失败事件形状、参数校验、未装配静默 |
| `EventModelAndDeliveryTest` | 8 | AC-04/08/13/19：耗时与开始时刻、空白描述归一、注解与手动同形、并发事件号、落点同线程同步单次、落点失败只调用一次、委托落点切换、`toString` |
| `ContextAndIsolationTest` | 6 | AC-09/10/12/13：注入值落地、未注入为空、supplier 抛异常隔离、落点异常隔离（成功 / 失败路径）、空白动作码告警 |
| `LifecycleAndFrameworkTest` | 6 | AC-10/11/21：启动 / 停止 / 重启幂等、无落点启动告警一次、未启动行为、容器二次注册被拒、框架接口真实实现、拦截器顺序对失败观测的影响 |
| `AuditEventModelTest` | 8 | AC-05/06：21 字段顺序与 getter 锁定、字段全 final、无 setter、反射写入被拒、嵌套类型恰 11 个、无 `client` 残留、`toString` 含租户段 |
| `AuditEventTest` | 6 | AC-05/06：平坦 getter 逐个取值、字段独立性、必填校验消息、并发事件号、`toString` 不含入参原文 |
| `ClassifiedEventConstructorTest` | 6 | AC-05/06：唯一 7 参构造器参数类型、分组 `null` 校验消息、分类对象必填校验、租户只落 getter、`toString` 格式、值对象只读 |
| `ActionTypeContractTest` | 7 | AC-12/18：枚举闭集与 `code()`/`label()` 唯一性、码值快照、注解缺省恒 `OTHER` 不推导、注解 `type` 显式声明 |
| `ExtensionsImmutabilityTest` | 5 | AC-05：`extensions` 防御性拷贝、不可修改视图、`null`/空 map、空白键值丢弃、插入序 |
| `DefaultBuilderEquivalenceTest` | 4 | AC-12/07/08/06：注解路径与手动路径字段口径一致、失败事件、落点失败单条告警、租户 supplier 对两条路径同时生效且不入 `extensions` |

## 3. 门禁（`MinimalBoundaryTest`）

| 门禁 | 断言 |
| --- | --- |
| G-01 公共面精确集合 | 根包 `src/main/java/cn/hg/aifei/audit` 下恰 6 个文件（`Audit` / `AuditEvent` / `AuditInterceptor` / `AuditKit` / `AuditPlugin` / `AuditSink`）、无子目录；顶层 public 类型恰 6 个且精确匹配 |
| G-02 时钟与事件号单点 | `System.currentTimeMillis` / `System.nanoTime` / `UUID` 只出现在 `AuditKit.java` |
| G-03 日志与框架引用落点 | `cn.aifei.log.` 只在 `AuditKit.java`；`cn.aifei.` 只允许在 `AuditPlugin.java` / `AuditInterceptor.java` / `AuditKit.java`；断言 `Aop` / `Plugin` / `Interceptor` / `Invocation` 真实出现；禁 `System.out` / `System.err` / `printStackTrace` / `org.slf4j` / log4j / logback |
| G-04 无副作用与生态引用 | 禁 `java.sql.`、线程相关 token（`new Thread` / `Executor` / `Timer` / `ForkJoin`）、`cn.aifei.vip.`、13 个生态模块前缀，以及已删除的 `spi` / `internal` / `aifei` 子包前缀 |
| G-05 Java 8 与依赖边界 | 主源码与测试源码无 Java 9+ 语法与 `List.of(` / `Map.of(` / `Set.of(`；pom `source/target 1.8`、`provided` 与 `test` 依赖各就位、`<dependency>` 恰 3 条（BOM import + aifei + junit）、无 compile scope、无日志绑定 |
| G-06 事件构造单点与分类值对象只读 | `new AuditEvent(` 只在 `AuditKit.java`；`AuditInterceptor` 恰 1 个 public 构造器且无参；6 个分类值对象为 `public static final`、无嵌套类型、字段 `private final`、无单参 setter、无 `builder` 方法 |

## 4. 失败诊断要点

- 断言「恰一条告警」只看 `RecordingLogFactory.count("warn")`，不抓标准输出（模块禁标准输出）。
- 容器是进程级单例：任何测试不得直接用 `AopKit.get().addSingletonObject` 第二次注册同类型，改由 `AuditTestUtil.start(...)` 重建容器（`setAopFactory(new AopFactory())`）。
- 状态型用例（启动 / 停止 / 异常隔离）必须 `@After` 调 `AuditTestUtil.reset()`，避免污染后续用例。
- 摘要响应与动作类型用例若失败，先核对注解属性是否写成 `@Audit(action = ...)` 全字面量形式（注解属性不支持表达式）。
- `mvn clean verify` 的扫描根为模块根下相对路径，**必须在 `aifei-audit` 目录内执行**。
