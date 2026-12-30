# aifei-sa-token 设计文档

## 1. 背景与目标

Sa-Token 是一站式 Java 认证鉴权框架（认证、权限、会话、注解鉴权等）。它通过 `SaTokenContext` 抽象屏蔽 Web 框架差异，但官方 starter 全部面向 Servlet 或 Spring 生态（`sa-token-servlet`、`sa-token-spring-boot-starter`、`sa-token-solon-plugin` 等），**没有 aifei 的现成实现**。

aifei 的两个特征使常见接法都不成立：

- **抛弃 Servlet**：命令式服务是 Undertow，无法复用 `SaRequestForServlet` 等实现；
- **HIO 属应用侧代码**：`Input` / `Output` / `IoHandler` / `Dispatcher` 由应用自行实现，SDK 不能依赖具体类型，且公开源码中无企业级 HIO（Header / Cookie / 会话能力缺失）。

`aifei-sa-token` 的目标是把 Sa-Token 接进 aifei：

- 消费方**不必改造自有 HIO**，也不必为 Sa-Token 编写模型适配类；
- 消费方只写鉴权规则与失败响应，不接触上下文桥接细节；
- 与 Sa-Token 官方配置、注解、`StpUtil` 用法保持一致，降低迁移成本。

## 3. 总体架构

单模块，自包含 `pom.xml`（无聚合父 pom），坐标 `io.github.gollyhu:aifei-sa-token:1.0.0-SNAPSHOT`。

### 3.1 内部分层

```
aifei-sa-token/src/main/java/cn/hg/aifei/satoken/
├── aifei/  SaTokenPlugin            装配入口
│           SaTokenInterceptor       唯一鉴权拦截器（路径鉴权 + 方法注解校验 + 异常转换）
│           SaTokenConfigLoader      配置映射（包内私有，唯一定义点）
│           PathPatternMatcher       Ant 风格路径匹配（包内私有）
├── dao/    CacheSaTokenDao          持久层：唯一 import cn.hg.aifei.cache.* 的包
└── undertow/                        桥接层：唯一 import io.undertow.* 的包
            SaTokenUndertowDispatcher
            SaTokenUndertowContext
            SaTokenUndertowRequest
            SaTokenUndertowResponse
            SaTokenUndertowStorage
            SaTokenUndertowErrorHandler
```

根包不直接放置任何类型：装配入口 `SaTokenPlugin` 归入 `aifei` 包，公共面全部落在上述子包内。

`aifei`、`dao`、`undertow` 三个包**互不依赖**：接入层（拦截器）不绑定具体 Web Server，持久层也不引用 Web Server 与拦截器。

### 3.2 架构约束

由 `KernelBindingTest` 门禁强制（见 `docs/testing.md`）：

- `cn.aifei.aop.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.aifei` 包；
- `io.undertow.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.undertow` 包；
- `cn.hg.aifei.cache.*` 的 import 只允许出现在 `cn.hg.aifei.satoken.dao` 包；
- `cn.aifei.vip.*`、`java.sql.*` 零引用；
- 根包不直接放置任何类型，所有公共类型归属 `aifei` / `undertow` / `dao` 子包。

第 2、3 条遵循同一思路：把对具体实现的依赖**收拢到单一包**，使边界可见、可测、可演进。

- 第 2 条是本模块区别于 `aifei-sentinel` 的地方：sentinel 对 undertow 零依赖，而 Sa-Token 的接入必须接触 Server 原生对象；未来接其他 Server 只需新增一个同构的桥接包。
- 第 3 条使持久层可替换：不使用 `dao` 包时，`aifei-cache` 不会进入消费方运行时。

### 3.3 依赖设计

| 依赖 | scope | 说明 |
|---|---|---|
| `cn.aifei:aifei` | `provided` | 内核 + `aifei-undertow`；消费方自带 |
| `io.undertow:undertow-core` | `provided` | `aifei` 已排除其传递依赖，桥接层需要其类型，故显式声明 |
| `cn.dev33:sa-token-core` | `compile` | Sa-Token 核心：认证、会话、注解策略 |
| `io.github.gollyhu:aifei-cache` | `optional` | 仅 `dao` 包使用；不向下游传递，消费方按需自带 |
| `junit:junit` | `test` | 单元测试 |

## 4. 核心组件

### 4.1 桥接层：`SaTokenUndertowDispatcher`

```java
public class SaTokenUndertowDispatcher<I extends Input, O extends Output>
        implements Dispatcher<HttpServerExchange, Void, I, O> {

    @Override
    public void dispatch(HttpServerExchange exchange, Void unused) {
        SaTokenUndertowContext.setExchange(exchange);
        try {
            SaManager.getSaTokenContext().setContext(
                    new SaTokenUndertowRequest(),
                    new SaTokenUndertowResponse(),
                    new SaTokenUndertowStorage(exchange));
            delegate.dispatch(exchange, unused);
        } finally {
            SaManager.getSaTokenContext().clearContext();
            SaTokenUndertowContext.clearInput();
            SaTokenUndertowContext.clearExchange();
        }
    }
}
```

`SaRequest` / `SaResponse` 为**无状态**，数据取自线程变量 `SaTokenUndertowContext`；`SaStorage` 因需通过 `AttachmentKey` 把请求级数据挂到 `exchange`，构造时持有 `exchange` 引用，但每次请求新建、不跨请求共享，同样无跨请求状态。

`init()` 中另包一层 `Handler`，用于在业务执行期间绑定 aifei 已创建的 `Input`：

```java
@Override
public void init(Handler<I, O> handler) {
    delegate.init(new Handler<I, O>() {
        @Override
        public void handle(String path, I input, O output) throws Exception {
            SaTokenUndertowContext.setInput(input);
            try {
                handler.handle(path, input, output);
            } finally {
                SaTokenUndertowContext.clearInput();
            }
        }
    });
}
```

必要性：`Input` 由被装饰的 Dispatcher 在 `dispatch` 内部创建，`dispatch` 入口处尚不存在，只能在 `Handler` 边界捕获。绑定后 `SaRequest.getParam` 才能读到 JSON body 中的 token。

### 4.2 请求模型：`SaTokenUndertowRequest`

| 方法 | 数据来源 |
|---|---|
| `getParam(String)` | 优先 aifei `Input`，退回 `exchange.getQueryParameters()` |
| `getParamNames()` / `getParamMap()` | `exchange.getQueryParameters()` |
| `getHeader` / `getCookie*` | `exchange.getRequestHeaders()` / `getRequestCookie()` |
| `getRequestPath` / `getUrl` / `getMethod` / `getHost` | `exchange` 同名能力 |
| `forward(String)` | 抛 `UnsupportedOperationException` |

**已知限制**：`cn.aifei.core.Input` 不支持枚举参数名，故 `getParamNames()` / `getParamMap()` 只能覆盖查询串，与 `getParam(String)` 的数据源不完全一致。Sa-Token 读取 token 走的是 `getParam` / `getHeader` / `getCookie*`，不受影响。

### 4.3 响应模型：`SaTokenUndertowResponse`

把状态码、响应头、Cookie、重定向映射到 `exchange`。

`redirect(String)` **只写状态码与 `Location` 头，不调用 `endExchange()`**：本 SDK 不接管响应输出，若提前结束 exchange，消费方 IoHandler 随后的 `getOutputStream()` 写响应体会失败。重定向后是否继续执行 action 由消费方决定。

### 4.4 存储模型：`SaTokenUndertowStorage`

复用 Undertow 的 `AttachmentKey` 把请求级 `Map` 挂在 `exchange` 上，生命周期随 exchange 销毁，SDK 无需额外清理。

### 4.5 接入层：`SaTokenInterceptor`

`SaTokenInterceptor` 是模块**唯一**的鉴权拦截器，默认同时承担路径鉴权与方法注解校验两层。判断顺序：路径命中 → 注解校验（可关闭）→ 自定义 `SaFunction` 鉴权动作 → 进入 action。

```java
@Override
public void intercept(Invocation inv) throws Exception {
    try {
        if (matched() && checkAnnotation(inv)) {
            auth.run();
        }
        inv.invoke();
    } catch (Exception e) {
        if (!translate(inv, e)) {
            throw e;
        }
    }
}
```

- 规则语义：`includeList` 为空表示所有路径纳入鉴权；命中 `excludeList` 则不鉴权。
- 路径取自 `SaHolder.getRequest().getRequestPath()`，即 **HTTP 路径维度**（含 path 参数的真实 URL），与消费方按 URL 写规则的直觉一致。
- 只做方法注解鉴权时不调用 `addInclude` 与 `setAuth`（注解层默认生效）；只做路径鉴权时用 `setAnnotationCheck(false)` 关闭注解层。
- `setAuth(null)` 抛 `IllegalArgumentException`；规则列表不对外暴露。

### 4.6 异常转换

三类异常分派在 `SaTokenInterceptor` 内完成（私有方法 `translate`）：

| 异常 | 处理 |
|---|---|
| `StopMatchException` | 不处理（返回 `false`）；正常流程已在注解检查阶段消化，仅业务 action 抛出时向上传播 |
| `BackResultException` | 取其 `result` 作为 action 返回值 |
| 其余 `SaTokenException` | 交给失败策略 `Function<SaTokenException, Object>`，返回值经 `inv.setReturnValue` 渲染 |

**关键点**：策略的返回值直接作为 action 返回值，**策略本身抛出的异常则照常向上传播**。这样默认策略可以"置状态码并返回 null"，自定义策略也可以返回消费方自己的 `Out.fail(...)`。

### 4.7 装配入口：`SaTokenPlugin`

```java
@Override
public void start() {
    if (started) {
        return;
    }
    SaTokenConfig config = SaTokenConfigLoader.parse(prop);   // 配置错误在此 fail-fast

    previousConfig = SaManager.getConfig();
    previousContext = SaManager.getSaTokenContext();

    SaManager.setConfig(config);
    SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
    SaTokenPluginHolder.instance.init();

    started = true;
}
```

- Sa-Token 的 `SaManager` 是**全局单例**，故启动前先保存原值，`stop()` 时还原，避免污染同进程的其他运行环境。
- `SaTokenPluginHolder.instance.init()` 幂等（内部以 `isLoader` 守卫），用于安装 classpath 中 `META-INF/satoken/` 声明的第三方 Sa-Token 插件。
- 配置解析失败时 `started` 仍为 `false`，后续 `stop()` 不会误还原。

### 4.8 路径匹配：`PathPatternMatcher`

单遍扫描生成锚定正则，编译结果按表达式缓存（`ConcurrentHashMap`）。

| 语法 | 语义 |
|---|---|
| `*` | 匹配单层片段，不跨 `/` |
| `**` | 匹配任意深度，且允许该段整体缺省（`/a/**` 同时匹配 `/a` 与 `/a/b/c`） |
| `?` | 匹配单个字符，不跨 `/` |
| `{name}` | 匹配单层路径变量 |
| `{name_}` | 匹配跨层路径变量 |

不使用占位符替换（如先替 `**` 再替 `*` 再还原）的原因：那种写法依赖替换顺序，可读性与可测性都差；单遍扫描对每个字符只判断一次。

### 4.9 持久层：`CacheSaTokenDao`

登录态默认存于 Sa-Token 内置内存实现（单机可用、零依赖）。需要多实例共享、或需要「登录态落库 + 缓存加速」时换上本类。它支持两种装配形态：

| 形态 | 装配方式 | 适用场景 |
|---|---|---|
| 纯缓存 | `new CacheSaTokenDao(CacheKit.use())` | 登录态无需落库；多实例需缓存后端为 Redis |
| 缓存加速 + 权威委托 | `new CacheSaTokenDao(CacheKit.use(), delegate)` | 登录态需要落库（审计、在线用户列表、按账号反查踢人等），Redis 只做加速层 |

```java
public void onStart() {
    SaManager.setSaTokenDao(new CacheSaTokenDao(CacheKit.use(), new MySaTokenDao()));
}
```

**委托层语义（delegate 非空时）**：委托层为**权威**，缓存只做加速。

| 操作 | 行为 |
|---|---|
| 读（`get` / `getObject` / `getSession`） | 先查缓存；未命中则回源委托层，命中则按委托层的剩余超时回填缓存 |
| 写（`set` / `setObject` / `setSession`） | 先落委托层，再刷新缓存 |
| 更新（`update` / `updateObject` / `updateSession`） | 先更新委托层，再按委托层的剩余超时刷新缓存 |
| 删除（`delete` / `deleteObject` / `deleteSession`） | 先删委托层，再删缓存 |
| 超时读写（三个 timeout 方法） | 一律以委托层为准 |
| 搜索（`searchData`） | 直接委托（缓存可能只覆盖部分键，缓存侧结果会不完整） |
| `init` / `destroy` | **不转发**，见下文「生命周期」 |

委托层只以 `SaTokenDao` 接口形态出现，本类不对其存储形态做假设，因此不引入 JDBC 或消费方类型依赖 —— 消费方基于自有表实现的关系库持久层可直接作为 delegate 传入，而本模块的架构门禁（`java.sql.*` 零引用）仍然成立。

**生命周期**：本类**不覆盖** `init()` 与 `destroy()`，因此不会转发给委托层。Sa-Token 在没有官方 starter 的场景下不会自动调用 `SaTokenDao.init()`，故委托层的初始化与释放须由消费方在装配处（或其自身插件中）自行处理。

**key 映射**：Sa-Token 的 key 是扁平字符串（如 `satoken:login:token:xxx`），而 `aifei-cache` 是「缓存名 + 键」两级结构。本实现把 Sa-Token 的 key 整体作为缓存键，全部数据落在固定缓存名 `satoken` 下；命名空间与后端（Caffeine / Redis）由消费方的 aifei-cache 配置决定，本类不做存储形态假设。

**超时约定换算**：Sa-Token 用秒级 `long` 表达超时，`aifei-cache` 用 `Duration` 且要求不少于 1 毫秒。

| Sa-Token 语义 | 换算结果 |
|---|---|
| `timeout > 0` | `Duration.ofSeconds(timeout)` |
| `timeout == -1`（`NEVER_EXPIRE`） | `Duration.ofSeconds(Integer.MAX_VALUE)`，即 aifei-cache 允许的最长有效期 |
| `timeout == 0` 或 `<= -2`（`NOT_VALUE_EXPIRE`） | 不写入；`updateTimeout` 路径不调整有效期 |
| `timeout > Integer.MAX_VALUE` | 收敛为最长有效期，避免超出 aifei-cache 上限被拒 |

反向换算（`getTimeout`）：无该项返回 `NOT_VALUE_EXPIRE`；有效期为最长值时返回 `NEVER_EXPIRE`；剩余不足 1 秒但尚未过期时向上取整为 1 秒，避免与「0 表示不存储」的约定混淆。

**写入路径复用**：字符串与对象两套接口共用同一实现（`set`/`setObject` → `store`，`update`/`updateObject` → `rewrite`，`updateTimeout`/`updateObjectTimeout` → `resetTtl`）；`SaSession` 读写全部委托对象读写。

**已知行为差异与注意点**：

| 项 | 说明 |
|---|---|
| `update` / `updateObject` 非原子（纯缓存形态） | aifei-cache 未提供「只改值、保留 TTL」的原子操作，实现为「读剩余有效期 → 写回」，并发下存在窗口；该项不存在或已过期时跳过写入 |
| 有委托层时 timeout 每次都打委托层 | 三个 timeout 方法都不走缓存。Sa-Token 默认 `autoRenew=true`，每次 `getLoginId()` 都要查超时以决定续签，这部分压力会落到委托层上，缓存加速在该路径不生效 |
| 无空值缓存 | 读未命中即回源委托层。token 无效或不存在属高频场景，可能把大量无效查询透传到委托层 |
| `delete` 的顺序 | 先删委托层再删缓存；极端情况下（删缓存失败）会读到陈旧的登录态。这是分布式缓存的固有问题 |
| `updateTimeout` 的边界 | `timeout <= 0` 时会转发给委托层，但**不调整缓存 TTL**，两侧可能不一致。Sa-Token 实际只传正数续期，风险低 |
| `searchData` 的开销（纯缓存形态） | 委托 `Cache.keys` 做前缀下推，返回后再按关键字过滤与分页；Redis 后端为全量 SCAN，键量大时开销显著。该能力不在登录鉴权热路径上 |

## 5. 接口契约

### 5.1 鉴权失败策略

策略类型为 `Function<SaTokenException, Object>`，由 `SaTokenInterceptor` 构造器接收，不新增自建函数接口。

默认实现 `SaTokenUndertowErrorHandler.defaultHandler()`：`NotLoginException` → 401，其余 `SaTokenException` → 403，返回 `null`。

保持"HTTP 恒 200 + 业务码"语义时：

```java
new SaTokenInterceptor(e -> Out.fail(OutCode.NOT_LOGIN))
```

### 5.2 鉴权动作

鉴权动作直接使用 Sa-Token 的 `SaFunction`（`void run()`），不新增自建函数接口：

```java
new SaTokenInterceptor(SaTokenUndertowErrorHandler.defaultHandler())
        .addInclude("/admin/**")
        .setAuth(() -> StpUtil.checkLogin());
```

### 5.3 上下文生命周期

```
dispatch(exchange)
  ├─ setExchange(exchange)
  ├─ context.setContext(req, res, stg)      ← 此后 Sa-Token API 可用
  ├─ delegate.dispatch(...)
  │    └─ Handler 边界：setInput(input) ... clearInput()
  └─ finally: clearContext() + clearInput() + clearExchange()
```

**红线**：`clearContext()` 必须在 `finally` 中。Undertow 复用请求线程，残留绑定会串入下一个请求。

## 6. 配置项

读取 `app-config.txt`，键前缀固定 `sa-token.`，键名与 Sa-Token 官方 kebab-case 保持一致，未出现的键保持官方默认值。

| 键 | 语义 |
|---|---|
| `sa-token.token-name` | token 名称（同时是 Cookie 名与参数名） |
| `sa-token.timeout` | token 有效期（秒） |
| `sa-token.active-timeout` | 最低活跃频率（秒） |
| `sa-token.dynamic-active-timeout` | 是否启用动态 active-timeout，按剩余有效期动态调整活跃频率；false 可节省缓存请求次数 |
| `sa-token.is-concurrent` | 是否允许同账号多地登录 |
| `sa-token.is-share` | 多人登录同账号是否共用 token |
| `sa-token.replaced-login-exit-mode` | `is-concurrent=false` 时新旧设备谁放弃会话（`OLD_DEVICE` / `NEW_DEVICE`） |
| `sa-token.replaced-range` | `is-concurrent=false` 时顶人下线的范围（`CURR_DEVICE_TYPE` / `ALL_DEVICE_TYPE`） |
| `sa-token.max-login-count` | 同账号最大登录数（-1 表示不限） |
| `sa-token.overflow-logout-mode` | 超出最大登录数时的下线方式（`LOGOUT` / `KICKOUT` / `REPLACED`） |
| `sa-token.max-try-times` | 创建 token 时保证唯一性的最高循环次数（-1 表示不循环尝试、直接使用） |
| `sa-token.is-read-body` / `is-read-header` / `is-read-cookie` | token 的读取来源开关 |
| `sa-token.is-lasting-cookie` | 是否为持久 Cookie（临时 Cookie 关闭浏览器即失效，持久 Cookie 重新打开后仍有效） |
| `sa-token.is-write-header` | 登录后是否把 token 写入响应头 |
| `sa-token.logout-range` | 注销范围（`TOKEN` / `ACCOUNT`），仅在 `StpUtil.logout()` 时有效 |
| `sa-token.is-logout-keep-freeze-ops` | token 被冻结后是否保留其操作权（允许调用注销 API） |
| `sa-token.is-logout-keep-token-session` | 注销 token 后是否保留其 Token-Session |
| `sa-token.right-now-create-token-session` | 登录时是否立即创建 Token-Session（false 为首次调用 `getTokenSession()` 时创建） |
| `sa-token.allow-login-id-colon` | 是否允许 loginId 包含冒号（`:`） |
| `sa-token.token-style` / `token-prefix` | token 风格与提交前缀 |
| `sa-token.data-refresh-period` | 内置 DAO 清理过期数据的间隔（秒） |
| `sa-token.token-session-check-login` | 获取 Token-Session 时是否必须登录 |
| `sa-token.auto-renew` | 是否自动续签活跃时间 |
| `sa-token.cookie-auto-fill-prefix` | Cookie 模式是否自动填充 token 前缀 |
| `sa-token.is-print` / `is-log` / `log-level` | 日志与版本输出 |
| `sa-token.log-level-int` | 日志等级整数值（1=trace、2=debug、3=info、4=warn、5=error、6=fatal），与 `log-level` 联动 |
| `sa-token.is-color-log` | 是否打印彩色日志 |
| `sa-token.jwt-secret-key` | JWT 密钥，仅集成 JWT 相关模块时生效 |
| `sa-token.http-basic` / `http-digest` | HTTP Basic / Digest 认证的默认账号密码（`账号:密码`） |
| `sa-token.curr-domain` | 当前项目网络地址 |
| `sa-token.same-token-timeout` | Same-Token 有效期（秒） |
| `sa-token.check-same-token` | 是否校验 Same-Token（部分 RPC 插件有效） |

枚举项按常量名配置，大小写与连字符不敏感（`old-device` 与 `OLD_DEVICE` 等价）。`log-level` 与 `log-level-int` 是同一语义的两种写法，同时配置时以 `log-level-int` 为准。

**取值非法即启动失败**：数字项、布尔项、枚举项解析失败会抛 `IllegalArgumentException` 并指明出错键名与期望格式，不留半装配状态。

## 7. 风险与规避

| 风险 | 规避 |
|---|---|
| 消费方忘记注册 `SaTokenPlugin`，但已用桥接 Dispatcher | 上下文装配时 Sa-Token 会抛 `SaTokenContextException`，属 fail-fast；README 明确装配顺序 |
| 线程池复用导致上下文串号 | `finally` 中三重清理（context / input / exchange） |
| `redirect` 后继续走 IoHandler 写响应体 | 桥接层不 `endExchange()`；重定向语义由消费方决定后续流程 |
| 只做注解鉴权时误设路径规则或鉴权动作 | 只做注解鉴权时不调用 `addInclude` 与 `setAuth`；只做路径鉴权时用 `setAnnotationCheck(false)` 关闭注解层 |
| `getParamMap` 不含请求体参数 | 文档显式声明该限制；token 读取路径不受影响 |
| Undertow 类型泄漏到其他层 | `KernelBindingTest` 断言 `io.undertow.*` 仅在 `undertow` 包 |
| 登录态在多实例间不共享 | 默认使用 Sa-Token 内置内存实现；多实例部署时换用 `CacheSaTokenDao`（见 §4.9） |
| 引用了 `dao` 包却未引入 `aifei-cache` | `aifei-cache` 为 `optional` 不向下传递；消费方须自行声明该依赖，否则运行到 `CacheSaTokenDao` 时报 `NoClassDefFoundError` |
| Sa-Token 全局状态被改动而未还原 | 插件启动前保存、`stop()` 还原 |
| 异步 / 跨线程调用 Sa-Token API | 上下文基于 ThreadLocal，跨线程不可见；文档声明，不做额外支持 |

## 极简设计取舍

- 单一鉴权拦截器 `SaTokenInterceptor` 合并方法注解与路径规则，只保留一个控制开关 `setAnnotationCheck`；不再另设注解拦截器。
- 公共面收敛为 5 个类型：`SaTokenPlugin`、`SaTokenInterceptor`、`SaTokenUndertowDispatcher`、`SaTokenUndertowErrorHandler`、`CacheSaTokenDao`；函数式回调直接复用 JDK `Function` 与 Sa-Token `SaFunction`，不新增自建函数接口；配置映射与路径匹配为 `aifei` 包内私有实现。
- 上下文接线集中在装饰 `Dispatcher` 的 `SaTokenUndertowDispatcher`，不改 HIO；请求、响应、登录态与清理一次完成。
- 持久层以 `CacheSaTokenDao` 委托 `SaTokenDao`，复用 `aifei-cache`（`optional`），不在模块内新建存储、引入 JDBC 或暴露缓存类型。
- 不做用户体系、登录页、权限管理后台、UI 或业务扩展；鉴权失败响应只有标准 HTTP 状态与「200 + 业务码」两种明确语义。
- 包边界由门禁固定：`cn.aifei.aop.*` 只在 `aifei` 包，`io.undertow.*` 只在 `undertow` 包，`cn.hg.aifei.cache.*` 只在 `dao` 包；规则不跨包复制。

完整准则见 [docs/极简设计准则.md](../../docs/极简设计准则.md)。
