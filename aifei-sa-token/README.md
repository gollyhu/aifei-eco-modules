# aifei-sa-token

面向 [aifei](https://aifei.cn) + Undertow 的 [Sa-Token](https://sa-token.com) 认证鉴权接入 SDK。

## 1. 定位与场景

它的目标很明确：

- **不改造既有 HIO**：`Input` / `Output` / `IoHandler` 保持原样；
- **不写上下文适配类**：请求头、Cookie、请求方法、请求路径、响应写回由 SDK 自己接线；
- **只改一行装配**：用 `SaTokenUndertowDispatcher` 包一层你现有的 `Dispatcher`。

- 适合：使用 aifei（`cn.aifei:aifei`）+ Undertow 作为底层 Server；希望用 Sa-Token 做登录认证、角色权限、注解鉴权；不想为了鉴权去重写控制层与出入参模型。
- 不适合：使用 aifei 之外的 Web 框架或非 Undertow 的 Server（桥接层基于 `HttpServerExchange`，换 Server 需新增桥接实现）；要求网关级鉴权、用户体系、登录页与权限管理后台（本 SDK 不做这些）。
- 环境要求：JDK 8+，Sa-Token 1.46.0。

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-sa-token</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

SDK 对 `cn.aifei:aifei` 与 `io.undertow:undertow-core` 均为 `provided`，由你的应用自行提供。

### 2.2 注册插件

```java
@Override
public void config(Plugins plugins) {
    plugins.add(new SaTokenPlugin(PropKit.use("app-config.txt")));
}
```

### 2.3 包装 Dispatcher

保留你现有的 HIO 与 `Dispatcher` 实现，只在装配处包一层：

```java
@Override
public void config(Settings<Input, Output> settings) {
    settings.setServer(
            new UndertowServer(),
            new SaTokenUndertowDispatcher<>(new IoDispatcher()));
    settings.addHandler(new IoHandler());
}
```

> 注意：`SaTokenPlugin` 与 `SaTokenUndertowDispatcher` 必须同时存在。少了插件，Sa-Token 上下文实现仍是默认的空实现，请求进入桥接层会直接报错（见 [6.1](#61-插件与桥接-dispatcher-必须同时存在)）。

### 2.4 挂鉴权拦截器

本 SDK 只有一个拦截器 `SaTokenInterceptor`，默认同时执行**路径鉴权**与**方法注解鉴权**：

```java
@Override
public void config(Routes routes) {
    routes.scan("cn.demo.service", new SaTokenInterceptor(SaTokenUndertowErrorHandler.defaultHandler())
            .addInclude("/admin/**")                      // 需要鉴权的路径
            .addExclude("/auth/login", "/auth/doLogin")   // 放行的路径
            .setAuth(() -> StpUtil.checkLogin()));        // 路径鉴权的动作
}
```

本节不需要任何配置（`sa-token.*` 未配置的键保持 Sa-Token 默认值，见 [7.1](#71-配置项)）。

### 2.5 写业务，看到第一个结果

```java
@Path("/auth")
public class AuthService {

    public Out login(@Para(name = "username") String username) {
        // 校验账号密码后写入登录态，Sa-Token 会自动把 token 写到响应头 / Cookie
        StpUtil.login(username);
        return Out.ok().set("token", StpUtil.getTokenValue());
    }

    public Out logout() {
        StpUtil.logout();
        return Out.ok("已退出");
    }
}

@Path("/admin")
public class AdminService {

    @SaCheckRole("admin")
    public Out index() {
        return Out.ok("admin 可访问");
    }
}
```

看到结果：登录接口返回 `token`（token 的写出方式由 `sa-token.*` 决定，见 [7.1](#71-配置项)）；此后带该 token 访问 `/admin/...` 通过，未携带 token 访问受限路径得到 401，身份不具备 `admin` 角色得到 403。

## 3. 常用用法

### 3.1 两种鉴权方式

```java
// 方式一：按路径鉴权（默认同时校验方法注解）
@Override
public void config(Routes routes) {
    routes.scan("cn.demo.service", new SaTokenInterceptor(SaTokenUndertowErrorHandler.defaultHandler())
            .addInclude("/admin/**")
            .addExclude("/auth/login", "/auth/doLogin")
            .setAuth(() -> StpUtil.checkLogin()));
}
```

```java
// 方式二：只用方法注解鉴权（不设置路径规则与鉴权动作）
@Override
public void config(Routes routes) {
    routes.scan("cn.demo.service", new SaTokenInterceptor(SaTokenUndertowErrorHandler.defaultHandler()));
}
```

> 只做路径鉴权时调用 `setAnnotationCheck(false)` 关闭注解层；`setAuth(null)` 会抛 `IllegalArgumentException`。

### 3.2 路径规则语法

`addInclude` / `addExclude` 支持 Ant 风格表达式：

| 表达式 | 语义 |
|---|---|
| `/admin/*` | 匹配 `/admin` 下一层 |
| `/admin/**` | 匹配 `/admin` 及其任意深层（也匹配 `/admin` 本身） |
| `/u/{id}` | 匹配单层路径变量 |
| `/f/{path_}` | 匹配跨层路径变量 |

规则按 **HTTP 请求路径**匹配，`include` 为空表示对所有路径鉴权。

### 3.3 鉴权失败响应

默认策略 `SaTokenUndertowErrorHandler.defaultHandler()`：未登录置 HTTP 401，其余鉴权失败置 403，响应体仍由你的 IoHandler 输出。

若希望沿用「HTTP 恒 200 + 业务码」的语义，换成返回自己 `Out` 的策略即可：

```java
new SaTokenInterceptor(e -> Out.fail(OutCode.NOT_LOGIN))
```

### 3.4 角色与权限

角色与权限由 Sa-Token 的 `StpInterface` 提供，在 `onStart()` 中注册（此时所有插件已启动）：

```java
@Override
public void onStart() {
    SaManager.setStpInterface(Aop.get(AppStpInterface.class));
}
```

```java
public class AppStpInterface implements StpInterface {

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return permissionService.listByUserId(loginId);
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        return roleService.listByUserId(loginId);
    }
}
```

## 4. 深入使用

### 4.1 后台管理页按路径鉴权

业务问题：`/admin/**` 要登录才能访问，登录 / 登出接口要放行，方法上的 `@SaCheckRole` 还要生效。

装配（[2.4](#24-挂鉴权拦截器) 的写法已覆盖本场景）+ 业务代码：

```java
@Path("/admin")
public class AdminService {

    @SaCheckRole("admin")                          // 路径登录通过后再校验角色
    public Out userList() {
        return Out.ok().set("users", userService.list());
    }
}
```

会影响这段业务的语义：判断顺序固定为「路径命中 → 注解校验（可关闭）→ `setAuth` 动作 → 进入 action」，三者都通过才进入方法；只做路径鉴权时用 `setAnnotationCheck(false)`（[3.1](#31-两种鉴权方式)）。

### 4.2 多实例共享登录态（aifei-cache 持久层）

业务问题：默认登录态存在 Sa-Token 内置内存实现，单机可用、零依赖；多实例部署时各实例的登录态互不相通。

两种情况需要换成基于 [aifei-cache](https://github.com/gollyhu/aifei-cache) 的持久层：**多实例部署**（各实例的登录态互不相通）与**登录态需要落库**（例如审计日志、在线用户列表、按账号反查踢人等功能要直接查库）。

**① 显式引入 aifei-cache**（本 SDK 中是 `optional` 依赖，不会自动带入）：

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-cache</artifactId>
    <version>1.1.0</version>
</dependency>
```

使用 Redis 后端时，还需按 aifei-cache 的要求引入其可选依赖（jedis、序列化实现）。

**② 配置并注册 CachePlugin**：按 aifei-cache 的方式配置 `cache.*` 并注册 `CachePlugin`，后端可选 `caffeine` 或 `jedis`。Sa-Token 的全部数据都落在固定缓存名 `satoken` 下。

**③ 换上持久层实现**（在 `onStart()` 中设置，此时各插件均已启动）：

```java
@Override
public void onStart() {
    SaManager.setSaTokenDao(new CacheSaTokenDao(CacheKit.use()));
}
```

业务代码与鉴权规则（[2.5](#25-写业务看到第一个结果) 的 `StpUtil.login` / `@SaCheckRole`）完全不变，只改这一处装配。

会影响这段业务的语义：多实例共享登录态的前提是缓存后端为 Redis（`jedis`）；期望「登录态落库」请用形态二（[4.3](#43-登录态落库缓存加速--权威持久层)）；`CacheSaTokenDao` 的使用限制见 [6.2](#62-缓存持久层的使用须知)。

### 4.3 登录态落库（缓存加速 + 权威持久层）

业务问题：登录态要落自己的业务表（供审计与在线用户查询），同时希望热点读走缓存。

```java
@Override
public void onStart() {
    SaManager.setSaTokenDao(new CacheSaTokenDao(CacheKit.use(), new MySaTokenDao()));
}
```

`MySaTokenDao` 是你基于自己业务表实现的 `SaTokenDao`（本 SDK 不可能内置你的表结构）。会影响这段业务的语义：

- 委托层是**权威**，缓存只做加速：读未命中回源并回填、写先落委托层再刷新缓存、超时以委托层为准、`searchData` 直接委托；
- 委托层只以 `SaTokenDao` 接口形态传入，本 SDK 不引入 JDBC 依赖，你的实现可以用任意持久化方式。

两种形态都只改这一处装配，业务代码与鉴权规则不受影响。

## 5. 高级使用

### 5.1 自定义路径鉴权动作

`setAuth` 接受 Sa-Token 的 `SaFunction`（无返回值动作），鉴权逻辑由你决定（登录校验之外也可以加角色、白名单等判定）；动作抛出的 `SaTokenException` 交由失败处理策略处理（[5.2](#52-错误处理策略自定义)）。

```java
new SaTokenInterceptor(SaTokenUndertowErrorHandler.defaultHandler())
        .addInclude("/admin/**")
        .setAuth(() -> {
            StpUtil.checkLogin();
            StpUtil.checkRole("admin");
        });
```

### 5.2 错误处理策略自定义

`SaTokenInterceptor` 的构造参数是 `Function<SaTokenException, Object>`（复用 JDK 函数接口，不新增自建接口）：入参是鉴权失败抛出的 `SaTokenException`，**返回值直接作为 action 的返回值**，策略自身抛出的异常照常向上传播。默认策略见 [3.3](#33-鉴权失败响应)；需要「HTTP 恒 200 + 业务码」时传入 `e -> Out.fail(OutCode.NOT_LOGIN)` 即可，不引入响应包装层。

### 5.3 配置覆盖

`sa-token.*` 键与 Sa-Token 官方同名，未配置的键保持官方默认值；常用键、枚举写法与非法取值口径见 [7.1](#71-配置项)。配置只在启动期读取，运行期改配置不生效。

## 6. 注意事项与技术难点

### 6.1 插件与桥接 Dispatcher 必须同时存在

`SaTokenPlugin` 与 `SaTokenUndertowDispatcher` 缺一不可：少了插件，Sa-Token 上下文实现仍是默认的空实现，请求进入桥接层直接报错；少了桥接 Dispatcher，Sa-Token 拿不到当前请求上下文。

### 6.2 缓存持久层的使用须知

- **`update` 非原子**（纯缓存形态）：aifei-cache 未提供「只改值、保留 TTL」的原子操作，更新值为「读剩余有效期 → 写回」，并发下存在窗口；
- **`getTimeout` 不走缓存**（有委托层时）：Sa-Token 默认 `autoRenew=true`，每次 `getLoginId()` 都要查超时以决定续签，这部分请求会落到委托层上，请确保该查询足够轻量；
- **无空值缓存**：token 无效或不存在时会回源委托层，高频非法请求可能给委托层带来压力；
- **`searchData` 开销**（纯缓存形态）：Redis 后端为全量 SCAN，键量大时开销显著；该能力不在登录鉴权热路径上；
- **`init` / `destroy` 不转发**：委托层的初始化与释放需你在装配处自行处理；
- **超时换算**：Sa-Token 的 `-1`（永不过期）换算为 aifei-cache 允许的最长有效期（约 68 年）。

### 6.3 已知限制

- **仅支持 Undertow**：桥接层基于 `HttpServerExchange`，换其他 Server 需新增桥接实现。
- **登录态默认单机内存存储**：多实例部署或需要落库时换成 `CacheSaTokenDao`，见 [4.2](#42-多实例共享登录态aifei-cache-持久层)。
- **上下文基于 ThreadLocal**：在业务中新开线程后调用 Sa-Token API 拿不到当前请求上下文。
- **`SaRequest.getParamMap()` / `getParamNames()` 只覆盖查询串**：aifei 的 `Input` 接口不支持枚举参数名；Sa-Token 读取 token 走的是单值取值与请求头 / Cookie，不受影响。
- **不支持服务端 forward**：Undertow 桥接层调用 `forward` 会抛 `UnsupportedOperationException`。

### 6.4 启动期失败位置

- 注入或注册顺序问题：消费方忘记注册 `SaTokenPlugin` 却已用桥接 Dispatcher 时，上下文装配会抛 `SaTokenContextException`（fail-fast）。
- `sa-token.*` 取值非法（数字、布尔、枚举无法解析）**在应用启动时**直接报错并指明出错键名，不会静默降级（见 [7.1](#71-配置项)）。

## 7. 参考

### 7.1 配置项

配置写在 `app-config.txt`，键前缀 `sa-token.`，未配置的键保持 Sa-Token 默认值：

```properties
sa-token.token-name = demo-token
sa-token.timeout = 86400
sa-token.is-read-header = true
sa-token.is-write-header = true
sa-token.token-prefix = Bearer
```

常用键（键名与 Sa-Token 官方一致，未列出的键保持官方默认值）：

- 认证与会话：`token-name`、`timeout`、`active-timeout`、`dynamic-active-timeout`、`is-concurrent`、`is-share`、`replaced-login-exit-mode`、`replaced-range`、`max-login-count`、`overflow-logout-mode`、`max-try-times`、`logout-range`、`is-logout-keep-freeze-ops`、`is-logout-keep-token-session`、`right-now-create-token-session`、`allow-login-id-colon`
- 令牌读写：`is-read-body` / `is-read-header` / `is-read-cookie`、`is-lasting-cookie`、`is-write-header`、`token-style`、`token-prefix`、`cookie-auto-fill-prefix`
- 运行与日志：`data-refresh-period`、`token-session-check-login`、`auto-renew`、`is-print`、`is-log`、`log-level`、`log-level-int`、`is-color-log`、`curr-domain`、`same-token-timeout`、`check-same-token`
- 其他：`jwt-secret-key`、`http-basic`、`http-digest`

枚举项填写常量名，大小写与连字符不敏感（如 `replaced-login-exit-mode = OLD_DEVICE`）；`log-level` 与 `log-level-int` 是同一语义的两种写法，同时配置时以 `log-level-int` 为准。

取值非法（数字、布尔、枚举无法解析）会**在应用启动时**直接报错并指明出错键名，不会静默降级。

### 7.2 失败响应对照

| 情形 | 默认策略下的结果 |
| --- | --- |
| 未登录 | HTTP 401，响应体仍由你的 IoHandler 输出 |
| 其余鉴权失败（角色 / 权限 / 其它 Sa-Token 校验异常） | HTTP 403，响应体仍由你的 IoHandler 输出 |
| 自定义处理策略 | 由传入的函数决定输出（如 `e -> Out.fail(OutCode.NOT_LOGIN)`） |

### 7.3 常见问题

- **进入桥接层直接报错**：`SaTokenPlugin` 没注册（[6.1](#61-插件与桥接-dispatcher-必须同时存在)）。
- **多实例登录态不互通**：默认内存存储，换 `CacheSaTokenDao` 且缓存后端为 Redis（[4.2](#42-多实例共享登录态aifei-cache-持久层)）。
- **新线程里调用 Sa-Token API 拿不到上下文**：上下文基于 ThreadLocal（[6.3](#63-已知限制)）。
- **想要「HTTP 恒 200 + 业务码」**：传自定义错误处理策略（[3.3](#33-鉴权失败响应)）。
- **`setAuth(null)` 报错**：路径鉴权动作不允许为 `null`，不需要路径鉴权就不要设置（[3.1](#31-两种鉴权方式)）。
- **启动报某个 `sa-token.*` 键无法解析**：配置取值非法，启动即失败并指明键名（[7.1](#71-配置项)）。

### 7.4 构建

```bat
cd aifei-sa-token
mvn clean verify
```

### 7.5 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 接入形态、桥接层与门禁（契约与决策的事实来源） |
| [AGENTS.md](AGENTS.md) | 开发约束与验证命令 |

## 致谢

- [jfinal/aifei](https://github.com/jfinal/aifei)：框架内核与扩展点
- [dromara/sa-token](https://github.com/dromara/sa-token)：认证鉴权能力

本项目的「装饰 Dispatcher 接线上下文」思路，受到社区实现 `io.github.ysjsgzq:aifei-sa-token` 的启发，特此致谢。

## License

Apache License 2.0

## 极简设计

- **接入只改一行**：用 `SaTokenUndertowDispatcher` 包装既有 `Dispatcher`，不改造 HIO，不写上下文适配类。
- **一个鉴权拦截器**：`SaTokenInterceptor` 同时承担注解校验与路径规则；只做一种时用 `setAnnotationCheck(false)` 或只挂路径规则，不再拆第二个拦截器。
- **取用方式直白**：`SaTokenPlugin` 注册 + 挂 `SaTokenInterceptor` + 业务用 Sa-Token 原生注解 / API。
- **鉴权失败响应可控**：默认 401 / 403，也可切换为「HTTP 恒 200 + 业务码」语义，不引入响应包装层。
- **持久层按需**：多实例会话复用 `aifei-cache` 的 `CacheSaTokenDao`（`optional`），不引则用框架默认；不做用户体系、登录页、权限管理后台。
- **边界清楚**：`sa-token-core` 为唯一 `compile` 例外（公共 API 直接暴露 `StpInterface` / `SaTokenDao` 等类型），其余 `provided` 边界保持。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
