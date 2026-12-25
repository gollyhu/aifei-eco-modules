# aifei-cache

aifei-cache 是面向 [aifei](https://aifei.cn) 应用的缓存与计数组件。业务代码只依赖 `Cache` / `Counter` 两个接口，换后端只改配置、不改代码。

- **一个实例** = 一个 `Cache` 及其派生的 `Counter`；默认实例用 `@Inject` 注入，具名实例用 `CacheKit.use(name)` 取。
- 名字分三层：**缓存名**（业务分区）、**键**（业务主键）、**命名空间**（同一存储上区分不同应用）。
- 两种后端：`caffeine`（进程内）与 `jedis`（Redis），只改 `cache.type` 即可切换。

## 快速上手

### 1. 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-cache</artifactId>
    <version>1.1.0</version>
</dependency>
```

Caffeine、Jedis、Fury 是**可选依赖**，用哪个后端就加哪个；组件编译目标为 Java 8。

| 后端 | 再添加这些依赖 |
| --- | --- |
| `caffeine`（进程内） | `com.github.ben-manes.caffeine:caffeine:2.9.3` |
| `jedis`（Redis） | `redis.clients:jedis:8.0.1` + `org.apache.fury:fury-core:0.10.3`（值默认用 Fury 编解码） |

版本以仓库根 `pom.xml`（BOM）为准，须与其一致；`caffeine` 固定 `2.9.3`（更高版本不支持 JDK 8）。

### 2. 写配置（4 行）

配置文件为 `app-config.txt`，由 aifei 的 `PropKit` 载入：

```properties
cache.type = jedis
cache.namespace = order
cache.ttlMillis = 300000
cache.jedis.uri = redis://127.0.0.1:6379/0
```

只有 `cache.type` 必填；`namespace` 缺省 `aifei`，`ttlMillis` 缺省 `60000`。换成进程内缓存只把 `cache.type` 改成 `caffeine`，`cache.jedis.*` 留着也不会被读取或报错。

### 3. 装配并注入

```java
@Override
public void config(Plugins plugins) {
    plugins.add(new CachePlugin(PropKit.use("app-config.txt")));
}

@Inject Cache cache;
@Inject Counter counter;
```

配置写错的表现是**应用启动失败**（异常从 `CachePlugin.start()` 抛出），不会带着半套配置跑起来。

## 五个概念

| 概念 | 含义 | 要点 |
| --- | --- | --- |
| 实例 | 一个 `Cache` 及其派生的 `Counter` | 默认实例 `@Inject`；具名实例用 `CacheKit.use(name)`，见进阶 |
| 名字 | 缓存名 / 计数名，实例内的业务分区 | 非空白、不含 `:` |
| 键 | 名字内的业务主键 | 非空白，可用 `:` 分级（如 `profile:42`） |
| 命名空间 | 同一存储上区分不同应用的前缀 | 不得含 `:`；同存储多实例必须互不相同 |
| TTL | 有效期 | 1 毫秒 ~ `Integer.MAX_VALUE` 秒；显式 `Duration` 优先 |

两个开关：`cacheNull` 决定是否缓存 `null` 否定结果；条件操作能力由 `supportsCas()` 自述（`jedis` 支持、`caffeine` 不支持）。

## Cache

主推 8 个方法：

| 方法 | 作用 | 返回 |
| --- | --- | --- |
| `get(cacheName, key)` | 读取缓存值 | 缓存值；未命中为 `null` |
| `put(cacheName, key, value, ttl)` | 写入并设置有效期 | — |
| `putIfAbsent(cacheName, key, value, ttl)` | 不存在或已过期时才写入 | 写入成功 `true` |
| `remove(cacheName, key)` | 删除单个缓存项 | — |
| `expire(cacheName, key, ttl)` | 重设已存在项的剩余有效期 | 成功 `true`；不复活过期项 |
| `getTtl(cacheName, key)` | 剩余有效期 | `Duration`；未命中为 `null` |
| `exists(cacheName, key)` | 是否存在且未过期（与值是否为 `null` 无关） | `true` / `false` |
| `get(cacheName, key, loader)` | 未命中时回源并按实例默认 TTL 写入 | 缓存值或加载值 |

```java
cache.put("user", id, user, Duration.ofMinutes(30));
User u = cache.get("user", id);

// 不存在才写：验证码冷却、幂等标记
boolean acquired = cache.putIfAbsent("sms-lock", phone, "1", Duration.ofSeconds(60));

// 未命中回源：同一 JVM 内并发只装载一次，TTL 取实例默认
User profile = cache.get("profile", id, () -> repo.load(id));

// 续期与剩余有效期
cache.expire("login-session", sessionId, Duration.ofMinutes(30));
Duration ttl = cache.getTtl("login-session", sessionId);

if (cache.exists("user", id)) {
    cache.remove("user", id);
}
```

- TTL 一律优先用 `Duration`（毫秒精度）；`int ttlSeconds` 重载只表达整秒，兼容保留、不推荐新代码使用。
- 写入 `null` 的行为由 `cacheNull` 决定；判断「有没有缓存」用 `exists`，不要用 `get(...) != null`。
- 省略 TTL 的重载（`put` / `putIfAbsent` / `expire` 两参、`get(..., loader)` 两参）取实例默认 TTL。
- 条件操作 `removeIfEquals` / `expireIfEquals` 与 `keys` 分页属于进阶能力，见 [进阶文档](docs/advanced.md)。

## Counter

主推 6 个方法：`get` / `increase` / `increaseAndRefreshTtl` / `decrease` / `remove` / `clear`。计数项不存在时按当前值 `0` 创建；精确计数请用 `Counter`，不要用 `Cache` 的 `get + put` 自行实现。

```java
Long current = counter.get("api-hit", userId);
long hits = counter.increase("api-hit", userId, 1, Duration.ofSeconds(60));
counter.remove("api-hit", userId);
counter.clear("api-hit");
```

两种 TTL 语义按业务选：

```java
// 固定窗口：首次创建时确定过期时间，后续命中只更新数值、不延长窗口（限流、配额）
long requests = counter.increase("api-request", userId, 1, 60);

// 闲置过期：每次命中把剩余 TTL 重置为传入值（登录失败次数、会话内操作次数）
long failures = counter.increaseAndRefreshTtl("login-fail", userId, 1, 900);
```

`clear(counterName)` 清空该名称下的全部计数项并把它移出名称集合；`remove` 只删单个计数项。

## 规则速查

### 命名

| 项 | 规则 |
| --- | --- |
| `cacheName` / `counterName` | 非空白、不含 `:`；写路径抛 `IllegalArgumentException`，读路径按未命中处理 |
| `key` | 非空白；可用 `:` 分级（如 `profile:42`） |
| `namespace` | 非空白、不含 `:`；同一存储上的多个实例必须互不相同 |

### TTL

| 项 | 规则 |
| --- | --- |
| 范围 | 1 毫秒 ~ `Integer.MAX_VALUE` 秒（含两端）；超限抛 `IllegalArgumentException`，不截断 |
| 精度 | 毫秒；`int ttlSeconds` 只能表达整秒 |
| 省略 TTL | 取该实例默认 TTL（`cache.ttlMillis`） |
| Counter 步长 | `step` 必须大于 0 |

### 返回值

| 情况 | 结果 |
| --- | --- |
| `get` / `getTtl` 未命中、已过期或参数非法 | `null` |
| `Counter.get` 未命中或已过期 | `null`（不返回 `0`） |
| `putIfAbsent` 命中 | `false`，不覆盖原值、不重置原 TTL |
| `expire` 目标不存在或已过期 | `false`，不复活过期项 |
| `removeIfEquals` / `expireIfEquals` 成功 | `true`；不存在、已过期或值不匹配为 `false`（不表示存储故障） |
| `keys` 无匹配或 `offset` 越界 | 空列表（不返回 `null`） |
| `Counter` 增减未命中 | 按当前值 `0` 创建并使用传入 TTL |

### 异常

| 场景 | 抛出 |
| --- | --- |
| 写路径参数非法：`put` / `putIfAbsent` / `expire` / `clear` / 带 `loader` 的 `get` / Counter 增减 | `IllegalArgumentException` |
| 读路径参数非法：`get` / `exists` / `remove` / `getTtl` | 不抛，走「不可能命中」路径 |
| 条件操作参数非法（`expectedValue` 为 `null`、名称 / 键 / TTL 非法） | `IllegalArgumentException`（先于能力检查） |
| 参数合法但后端不支持条件操作（`caffeine`） | `UnsupportedOperationException` |
| 存储故障（连接、超时、序列化） | 运行时异常原样传播，不得吞成 `false` |
| 计数结果超出 `long` 范围 | `ArithmeticException`，不改数值与 TTL |
| 插件未启动或已停止时 `use()` / `use(name)` | `IllegalStateException`（先生命周期、后参数） |
| `use(name)` 实例名为空、含非法字符或未注册 | `IllegalArgumentException` |

## 配置

主推 8 个键（主缓存为 `cache.*`）：

| 键 | 必填性 / 默认 | 说明 |
| --- | --- | --- |
| `cache.type` | **必填** | 后端：`jedis` \| `caffeine`，严格小写 |
| `cache.namespace` | 可选，`aifei` | 存储中所有键的公共前缀；不得含 `:` |
| `cache.ttlMillis` | 可选，`60000` | 默认 TTL，单位毫秒，范围 1 ~ 2147483647000 |
| `cache.cacheNull` | 可选，`false` | 是否缓存 `null` 否定结果 |
| `cache.jedis.uri` | — | Redis 连接 URI，一键带 user / password / database；配置后 `host` / `port` 被忽略，显式 `ssl` / `resp3` / `database` / `user` / `password` 仍优先 |
| `cache.jedis.allowedPackages` | 空 | Fury 反序列化白名单，逗号分隔；**只认根级**，出现空项即启动失败 |
| `cache.caffeine.maxSize` | 可选，`10000` | 进程内条目上限；必须大于 0 |
| `cache.names` | 可选，空 | 扩展实例名单，逗号分隔；每个名字都要配一段以 `cache.<实例名>.` 为前缀的配置 |

- 可选键省略、空值、只写空白三者等价；配置校验失败消息固定为 `cache config invalid: <键>=<值>, reason=<原因>`。
- 数值写 `java.util.Properties` 字面量，不支持 `60_000` / `60 * 1000`；只支持整行注释（行首 `#` 或 `!`）。
- profile 覆盖文件为 `app-config-{profile}.txt`，按键整值替换，`cache.names` 必须写全量列表。
- 其余 30 个未主推的 jedis 键与扩展实例的继承规则见 [docs/advanced.md](docs/advanced.md#7-配置全表)。

## 进阶与原理

- [多实例与生命周期](docs/advanced.md#1-多实例与生命周期)：`cache.names`、`CacheKit.use(name)`、启动期排他校验
- [cacheNull 与哨兵](docs/advanced.md#2-cachenull-与哨兵)：否定结果缓存、`exists` 判定
- [条件操作 CAS](docs/advanced.md#3-条件操作-cas)：`removeIfEquals` / `expireIfEquals` 的字节比较与能力声明
- [keys 分页与匹配](docs/advanced.md#4-keys-分页与匹配)：4 种匹配类型与弱一致快照
- [同 JVM 回源单飞](docs/advanced.md#5-同-jvm-回源单飞)：带 `loader` 的读取如何合并并发回源
- [名称集合与 clear](docs/advanced.md#6-名称集合与-clear)：`cacheNames()` / `counterNames()` 的语义
- [配置全表](docs/advanced.md#7-配置全表)：30 个未主推键逐键说明与扩展实例继承规则
- 设计事实来源见 [docs/design.md](docs/design.md)，测试分层与基线见 [docs/testing.md](docs/testing.md)。

## 极简设计

- **两个接口**：业务只依赖 `Cache` 与 `Counter`，换后端只改 `cache.type`。
- **两种取用**：`@Inject` 默认实例，`CacheKit.use(name)` / `CounterKit.use(name)` 取具名实例；不引入 Manager、Factory 等中间对象。
- **语义直白**：写入显式给 TTL（`Duration` 优先，省略时走实例默认）；`false` 只表示「事情没有发生」，存储故障原样抛出。
- **能力显式声明**：条件操作由 `supportsCas()` 自述，`caffeine` 不静默降级。
- **规则单一来源**：命名、TTL、校验顺序与异常消息集中在 `internal`，两后端共用同一套判定。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
