# aifei-sa-token 开发约束

本文件适用于整个模块，供开发代理和项目贡献者使用。

## 开发前提

- 开始设计或修改代码前，必须先阅读 `docs/design.md` 与 `docs/testing.md`。
- `docs/design.md` 是设计目标、约束与决策的事实来源。
- 需求与现有设计文档冲突时，应先明确并更新设计决策，再修改代码。

## 硬性约束

- 保持分层边界：`cn.aifei.aop.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.aifei` 包。
- 根包不直接放置任何类型：装配入口 `SaTokenPlugin` 位于 `cn.hg.aifei.satoken.aifei`，公共面全部落在子包（`KernelBindingTest` 门禁⑤）。
- 鉴权拦截器唯一：`SaTokenInterceptor` 同时承担路径鉴权与方法注解校验。只做注解鉴权时不调用 `addInclude` 与 `setAuth`；只做路径鉴权时用 `setAnnotationCheck(false)` 关闭注解层。`setAuth(null)` 抛 `IllegalArgumentException`；规则列表不对外暴露。
- `io.undertow.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.undertow` 包；不得放宽该门禁来「兼容」错误用法。
- `cn.hg.aifei.cache.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.dao` 包；持久层不得反向引用 Web Server 与拦截器。
- 持久层的委托层（`CacheSaTokenDao` 的 `delegate`）只允许以 `SaTokenDao` 接口形态出现：不得引入 JDBC、消费方表结构或任何具体持久化实现类型。
- `CacheSaTokenDao` **不转发** `init()` / `destroy()` 属既定决策；如需改为转发，先更新 `docs/design.md` 再改代码。
- `cn.aifei.vip.*`、`java.sql.*` 零引用。
- **不得擅自更换上下文挂载点**（当前为装饰 `Dispatcher`）。挂载点的选择直接决定请求/响应能力边界，属设计决策，见 `docs/design.md` §4.1。
- 上下文清理必须在 `finally` 中完成（`clearContext` + `clearInput` + `clearExchange`），否则线程复用会串号。
- 桥接对象（`SaRequest` / `SaResponse` / `SaStorage` 实现）必须无状态，请求相关数据放线程变量或 `exchange`。
- 不得在桥接层调用 `exchange.endExchange()`：响应输出由消费方 IoHandler 统一负责。
- 每类规则只允许一个唯一定义点：配置映射（`SaTokenConfigLoader`）、异常分类（`SaTokenErrorUtil`）、路径匹配（`PathPatternMatcher`）、鉴权失败语义（`spi.SaTokenErrorHandler`）、超时换算与搜索分页（`CacheSaTokenDao`）。实现类不得复制这些规则。
- 未经设计决策，不得自行确定：失败响应的状态码语义、上下文清理顺序、路径匹配语义、插件启动/停止的还原范围、Sa-Token 超时值与缓存 TTL 的换算语义。
- 公共 API 保持极简：不暴露 Undertow 与 Sa-Token 的内部数据结构，不新增转发型工具类。
- 项目代码、依赖和 API 必须兼容 Java 8。
- `cn.aifei:aifei` 与 `io.undertow:undertow-core` 必须保持 `provided`；不得为省事改成 `compile` 向下游传递框架 JAR。
- `io.github.gollyhu:aifei-cache` 必须保持 `optional`；不得改为 `compile` 把所有使用者的运行时都绑上缓存组件。
- `cn.dev33:sa-token-core` 必须保持 `compile`（仓库根 `AGENTS.md` 已登记的例外）：公共 API 签名暴露其类型（`StpInterface` / `SaTokenDao` 等），改 `optional` / `provided` 会迫使消费方重复声明并在编译期缺类型。

## 文档维护

- 面向使用者的定位、装配步骤与已知限制维护在 `README.md`。
- 设计目标、行为契约与关键决策维护在 `docs/design.md`；测试策略与用例清单维护在 `docs/testing.md`。
- 新增或改变公共行为时，应同步更新设计文档、测试文档与测试。

## 验证

```bat
cd aifei-sa-token
mvn clean test
```

提交前必须 0 failure / 0 error。架构门禁用例依赖相对路径 `src/main/java`，因此**必须在模块目录内执行**。

## 提交前检查清单

- [ ] 已在 `aifei-sa-token` 目录执行 `mvn clean test`，0 failure / 0 error。
- [ ] 分层边界仍成立：`cn.aifei.aop.*` 只在 `satoken.aifei` 包、`io.undertow.*` 只在 `satoken.undertow` 包、`cn.hg.aifei.cache.*` 只在 `satoken.dao` 包；`cn.aifei.vip.*` / `java.sql.*` 零引用。
- [ ] 上下文清理仍在 `finally`（`clearContext` + `clearInput` + `clearExchange`）；桥接对象无状态、未调用 `exchange.endExchange()`。
- [ ] 依赖 scope 未变：`aifei` / `undertow-core` 为 `provided`，`aifei-cache` 为 `optional`，`sa-token-core` 为 `compile`（已登记例外）。
- [ ] 未引入 Java 8 之后语法 / API 与 JDBC、消费方表结构等具体持久化类型。
- [ ] 公共行为变化已同步 `docs/design.md`、`docs/testing.md` 与 `README.md`。

## 极简约束

- 鉴权拦截器唯一（`SaTokenInterceptor`）；不得恢复或新增 `SaAnnotationInterceptor` 之类的重复拦截器；路径规则与注解校验口径不得复制。
- 不得更换上下文挂载点（装饰 `Dispatcher`）；`finally` 清理（`clearContext` / `clearInput` / `clearExchange`）不得省略。
- 分层门禁不得放宽：`cn.aifei.aop.*` 只在 `aifei` 包、`io.undertow.*` 只在 `undertow` 包、`cn.hg.aifei.cache.*` 只在 `dao` 包；根包不直接放类型。
- 持久层只以 `SaTokenDao` 接口形态委托，不得引入 JDBC 或具体持久化实现；`CacheSaTokenDao` 不转发 `init()` / `destroy()` 为既定决策。
- 公共 API 保持极简，不新增转发型工具类；交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核并同步文档。
