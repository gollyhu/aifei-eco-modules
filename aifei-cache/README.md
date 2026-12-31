# aifei-cache

aifei-cache 是面向 [aifei](https://aifei.cn) 应用的缓存与计数组件。业务代码只依赖 `Cache` / `Counter` 两个接口，换后端只改配置、不改代码。

## 1. 定位与场景

- 适合：需要缓存业务数据、做精确计数（限流、配额、登录失败次数）；开发期跑进程内缓存、上线换 Redis；同一份业务代码要能换后端。
- 不适合：需要分布式锁（用 `aifei-lock`）、多 key 批量读写、命中率 / 条目数等缓存统计、自定义序列化器配置出口、多级缓存编排、TTL 策略抽象、运行期注册后端（这些都不提供）。
- 一个实例包含一个 `Cache` 及其派生的 `Counter`；默认实例用 `@Inject` 注入，具名实例用 `CacheKit.use(name)` 取。
- 名字分三层：缓存名（业务分区）、键（业务主键）、命名空间（同一存储上区分不同应用）。
- 两种后端：`caffeine`（进程内）与 `jedis`（Redis），切换只改 `cache.type`。

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-cache</artifactId>
    <version>1.1.0</version>
</dependency>
```

Caffeine、Jedis、Fury 是可选依赖，用哪个后端就加哪个；组件编译目标为 Java 8。下面按进程内后端起步（零外部服务）：

| 后端 | 再添加这些依赖 |
| --- | --- |
| `caffeine`（进程内） | `com.github.ben-manes.caffeine:caffeine:2.9.3` |
| `jedis`（Redis） | `redis.clients:jedis:8.0.1` + `org.apache.fury:fury-core:0.10.3`（值默认用 Fury 编解码） |

版本以仓库根 `pom.xml`（BOM）为准，须与其一致；`caffeine` 固定 `2.9.3`（更高版本不支持 JDK 8）。

### 2.2 写配置（4 行）

配置文件为 `app-config.txt`，由 aifei 的 `PropKit` 载入：

```properties
cache.type = caffeine
cache.namespace = order
cache.ttlMillis = 300000
cache.caffeine.maxSize = 10000
```

只有 `cache.type` 必填；`namespace` 缺省 `aifei`，`ttlMillis` 缺省 `60000`，`maxSize` 缺省 `10000`。换成 Redis 只改 `cache.type` 与 `cache.jedis.uri`，见 [4.2](#42-同一份业务换到-redis只改配置)。

### 2.3 装配并注入

```java
@Override
public void config(Plugins plugins) {
    plugins.add(new CachePlugin(PropKit.use("app-config.txt")));
}

@Inject Cache cache;
@Inject Counter counter;
```

配置写错即应用启动失败（异常从 `CachePlugin.start()` 抛出），不会带着半套配置运行。

### 2.4 读写一次，看到第一个结果

```java
cache.put("user", id, user, Duration.ofMinutes(30));
User cached = cache.get("user", id);          // 未命中返回 null
long hits = counter.increase("api-hit", id, 1, Duration.ofSeconds(60));
```

看到结果：`cache.get("user", id)` 返回刚写入的对象、`cache.getTtl("user", id)` 返回剩余有效期、`hits` 为当前计数值 `1`。

## 3. 常用用法

### 3.1 五个概念

| 概念 | 含义 | 要点 |
| --- | --- | --- |
| 实例 | 一个 `Cache` 及其派生的 `Counter` | 默认实例 `@Inject`；具名实例用 `CacheKit.use(name)`，见 [5.1](#51-多实例与具名实例) |
| 名字 | 缓存名 / 计数名，实例内的业务分区 | 非空白、不含 `:` |
| 键 | 名字内的业务主键 | 非空白，可用 `:` 分级（如 `profile:42`） |
| 命名空间 | 同一存储上区分不同应用的前缀 | 不得含 `:`；同存储多实例必须互不相同 |
| TTL | 有效期 | 1 毫秒 ~ `Integer.MAX_VALUE` 秒；显式 `Duration` 优先 |

两个开关：`cacheNull` 决定是否缓存 `null` 否定结果；条件操作能力由 `supportsCas()` 自述（`jedis` 支持、`caffeine` 不支持）。

### 3.2 Cache：主推 8 个方法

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
- 条件操作 `removeIfEquals` / `expireIfEquals` 与 `keys` 分页属于进阶能力，见 [5.2](#52-更多能力)。

### 3.3 Counter：主推 6 个方法

`get` / `increase` / `increaseAndRefreshTtl` / `decrease` / `remove` / `clear`。计数项不存在时按当前值 `0` 创建；精确计数请用 `Counter`，不要用 `Cache` 的 `get + put` 自行实现。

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

## 4. 深入使用

### 4.1 用户资料缓存：进程内起步

业务问题：用户资料每次查库太慢，但开发环境不该依赖 Redis。

配置见 [2.2](#22-写配置4-行)（`cache.type = caffeine`）；业务代码：

```java
public class ProfileService {
    @Inject Cache cache;

    public User profile(Long userId) {
        return cache.get("profile", String.valueOf(userId), () -> loadFromDb(userId));
    }

    public void updateProfile(Long userId, User user) {
        saveToDb(userId, user);
        cache.put("profile", String.valueOf(userId), user, Duration.ofMinutes(10));
    }
}
```

会影响这段业务的语义：带 `loader` 的读取取**实例默认 TTL**（不接 `Duration`）；同 JVM 内并发未命中只调一次 `loader`，其余线程复用结果（含 `null`）；更新后仍要显式 `put`，模块不做写穿。

### 4.2 同一份业务换到 Redis：只改配置

业务问题：多实例部署后各实例的进程内缓存互不可见，要换成 Redis；业务代码不想动。

```properties
cache.type = jedis
cache.namespace = order
cache.ttlMillis = 300000
cache.jedis.uri = redis://127.0.0.1:6379/0
```

业务代码与 [4.1](#41-用户资料缓存进程内起步) 完全一致（同一套 `Cache` / `Counter` 调用，无需改动）。需要额外引入 `redis.clients:jedis:8.0.1` 与 `org.apache.fury:fury-core:0.10.3`。

会影响这段业务的语义：`jedis` 支持条件操作（`supportsCas()` 为 `true`）、`caffeine` 不支持；值默认用 Fury 编解码，需控制反序列化面时配 `cache.jedis.allowedPackages`；同一存储上的多个实例 `namespace` 必须互不相同；存储故障（连接、超时、序列化）原样抛出，不会被吞成 `false`。

### 4.3 短信验证码冷却与限流计数

业务问题：同一手机号 60 秒内不能重复发码，同一用户每分钟最多请求 10 次。

```java
public class SmsCodeService {
    @Inject Cache cache;
    @Inject Counter counter;

    public void send(String phone) {
        if (!cache.putIfAbsent("sms-cooldown", phone, "1", Duration.ofSeconds(60))) {
            throw new BizException("验证码发送过于频繁，请稍后再试");
        }
        long requests = counter.increase("sms-request", phone, 1, Duration.ofMinutes(1));
        if (requests > 10) {
            throw new BizException("请求过于频繁");
        }
        smsSender.send(phone);
    }
}
```

会影响这段业务的语义：`putIfAbsent` 命中时返回 `false`、不覆盖原值也不重置原 TTL；`increase` 是固定窗口（首次创建时定截止点，后续命中不延长）；冷却期内想提前放行，用 `remove("sms-cooldown", phone)`。

### 4.4 登录会话与续期

业务问题：登录态缓存 30 分钟，用户有操作就要续期，并要在判断在线时不被 `null` 值误导。

```java
public class SessionService {
    @Inject Cache cache;

    public void touch(String sessionId, User user) {
        if (cache.exists("login-session", sessionId)) {
            cache.expire("login-session", sessionId, Duration.ofMinutes(30));
        } else {
            cache.put("login-session", sessionId, user, Duration.ofMinutes(30));
        }
    }

    public boolean online(String sessionId) {
        return cache.exists("login-session", sessionId);      // 不要用 get(...) != null
    }
}
```

会影响这段业务的语义：`expire` 不复活已过期项（返回 `false`）；`exists` 与值是否为 `null` 无关，缓存 `null` 否定结果时仍返回 `true`。

## 5. 高级使用

### 5.1 多实例与具名实例

业务问题：同一个应用要连两套 Redis（业务缓存与统计缓存），或需要独立的第二套命名空间。

```properties
cache.names = stat

cache.stat.type = jedis
cache.stat.namespace = stat
cache.stat.jedis.uri = redis://127.0.0.1:6379/1
```

```java
Cache statCache = CacheKit.use("stat");
Counter statCounter = CounterKit.use("stat");
```

`cache.names` 是扩展实例名单（逗号分隔），每个名字都要配一段以 `cache.<实例名>.` 为前缀的配置；启动期做排他校验（同存储多实例 `namespace` 不得相同）。完整继承规则与生命周期见 [5.2](#52-更多能力) 中的「多实例与生命周期」。

### 5.2 更多能力

- [多实例与生命周期](docs/advanced.md#1-多实例与生命周期)：`cache.names`、`CacheKit.use(name)`、启动期排他校验
- [cacheNull 与哨兵](docs/advanced.md#2-cachenull-与哨兵)：否定结果缓存、`exists` 判定
- [条件操作 CAS](docs/advanced.md#3-条件操作-cas)：`removeIfEquals` / `expireIfEquals` 的字节比较与能力声明
- [keys 分页与匹配](docs/advanced.md#4-keys-分页与匹配)：4 种匹配类型与弱一致快照
- [同 JVM 回源单飞](docs/advanced.md#5-同-jvm-回源单飞)：带 `loader` 的读取如何合并并发回源
- [名称集合与 clear](docs/advanced.md#6-名称集合与-clear)：`cacheNames()` / `counterNames()` 的语义
- [配置全表](docs/advanced.md#7-配置全表)：30 个未主推键逐键说明与扩展实例继承规则

### 5.3 能力自述与降级口径

条件操作能力由 `supportsCas()` 自述：`jedis` 恒 `true`、`caffeine` 恒 `false`，**不做任何 I/O**。参数合法但后端不支持时抛 `UnsupportedOperationException`，不静默降级；参数校验先于能力检查（见 [7.2](#72-异常对照)）。

## 6. 注意事项与技术难点

### 6.1 规则速查

**命名**

| 项 | 规则 |
| --- | --- |
| `cacheName` / `counterName` | 非空白、不含 `:`；写路径抛 `IllegalArgumentException`，读路径按未命中处理 |
| `key` | 非空白；可用 `:` 分级（如 `profile:42`） |
| `namespace` | 非空白、不含 `:`；同一存储上的多个实例必须互不相同 |

**TTL**

| 项 | 规则 |
| --- | --- |
| 范围 | 1 毫秒 ~ `Integer.MAX_VALUE` 秒（含两端）；超限抛 `IllegalArgumentException`，不截断 |
| 精度 | 毫秒；`int ttlSeconds` 只能表达整秒 |
| 省略 TTL | 取该实例默认 TTL（`cache.ttlMillis`） |
| Counter 步长 | `step` 必须大于 0 |

**返回值**

| 情况 | 结果 |
| --- | --- |
| `get` / `getTtl` 未命中、已过期或参数非法 | `null` |
| `Counter.get` 未命中或已过期 | `null`（不返回 `0`） |
| `putIfAbsent` 命中 | `false`，不覆盖原值、不重置原 TTL |
| `expire` 目标不存在或已过期 | `false`，不复活过期项 |
| `removeIfEquals` / `expireIfEquals` 成功 | `true`；不存在、已过期或值不匹配为 `false`（不表示存储故障） |
| `keys` 无匹配或 `offset` 越界 | 空列表（不返回 `null`） |
| `Counter` 增减未命中 | 按当前值 `0` 创建并使用传入 TTL |

### 6.2 踩坑清单

- 存储故障（连接、超时、序列化）原样传播，不得吞成 `false`；`false` 只表示「事情没有发生」。
- 判断「有没有缓存」用 `exists`，不要用 `get(...) != null`（缓存 `null` 否定结果时两者不等价）。
- `caffeine` 不支持条件操作，参数合法时抛 `UnsupportedOperationException`；要 CAS 就换 `jedis`。
- TTL 一律优先 `Duration`；`int ttlSeconds` 重载兼容保留、不推荐新代码使用。
- 缓存名与命名空间不得含 `:`（含 `:` 会被解析成分级段）；`key` 不受此限。
- 配置书写：数值写 `java.util.Properties` 字面量，不支持 `60_000` / `60 * 1000`；只支持整行注释（行首 `#` 或 `!`）。
- profile 覆盖文件为 `app-config-{profile}.txt`，按键整值替换，`cache.names` 必须写全量列表。
- `clear` 作用于整个名称（缓存名 / 计数名）下的全部键，不是单个 key。

### 6.3 启动期失败位置

- 所有配置在 `CachePlugin.start()` 内解析与校验，构造函数不做任何解析与校验；失败抛 `IllegalArgumentException`，阻止应用启动。
- 配置校验失败消息固定为 `cache config invalid: <键>=<值>, reason=<原因>`。
- 插件未启动或已停止时 `use()` / `use(name)` 抛 `IllegalStateException`（先生命周期、后参数）；`use(name)` 实例名非法或未注册抛 `IllegalArgumentException`。

## 7. 参考

### 7.1 配置键总表

主推 8 个键（主缓存为 `cache.*`）：

| 键 | 必填性 / 默认 | 说明 |
| --- | --- | --- |
| `cache.type` | 必填 | 后端：`jedis` \| `caffeine`，严格小写 |
| `cache.namespace` | 可选，`aifei` | 存储中所有键的公共前缀；不得含 `:` |
| `cache.ttlMillis` | 可选，`60000` | 默认 TTL，单位毫秒，范围 1 ~ 2147483647000 |
| `cache.cacheNull` | 可选，`false` | 是否缓存 `null` 否定结果 |
| `cache.jedis.uri` | — | Redis 连接 URI，一键带 user / password / database；配置后 `host` / `port` 被忽略，显式 `ssl` / `resp3` / `database` / `user` / `password` 仍优先 |
| `cache.jedis.allowedPackages` | 空 | Fury 反序列化白名单，逗号分隔；只认根级，出现空项即启动失败 |
| `cache.caffeine.maxSize` | 可选，`10000` | 进程内条目上限；必须大于 0 |
| `cache.names` | 可选，空 | 扩展实例名单，逗号分隔；每个名字都要配一段以 `cache.<实例名>.` 为前缀的配置 |

- 可选键省略、空值、只写空白三者等价。
- 其余 30 个未主推的 jedis 键与扩展实例的继承规则见 [docs/advanced.md](docs/advanced.md#7-配置全表)。

### 7.2 异常对照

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

### 7.3 常见问题

- **换后端要改业务代码吗**：不用，只改 `cache.type` 与对应连接配置（[4.2](#42-同一份业务换到-redis只改配置)）。
- **`get` 返回 `null` 是没缓存还是缓存了 `null`**：用 `exists` 区分（[6.2](#62-踩坑清单)）。
- **`putIfAbsent` 返回 `false` 会不会覆盖原值**：不会，也不重置原 TTL（[6.1](#61-规则速查)）。
- **`caffeine` 上调用条件操作为什么抛 `UnsupportedOperationException`**：该后端不支持 CAS，不静默降级（[5.3](#53-能力自述与降级口径)）。
- **配置写错为什么启动就失败**：全部配置在 `CachePlugin.start()` 解析与校验，不留半套配置（[6.3](#63-启动期失败位置)）。
- **多实例的 `namespace` 能重复吗**：不能，同存储上的多个实例必须互不相同（[6.1](#61-规则速查)）。

### 7.4 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 设计事实来源：契约、决策与约束 |
| [docs/advanced.md](docs/advanced.md) | 进阶能力与配置全表 |
| [docs/testing.md](docs/testing.md) | 测试分层与基线 |
| [AGENTS.md](AGENTS.md) | 开发约束与验证命令 |

## 极简设计

- 两个接口：业务只依赖 `Cache` 与 `Counter`，换后端只改 `cache.type`。
- 两种取用：`@Inject` 默认实例，`CacheKit.use(name)` / `CounterKit.use(name)` 取具名实例；不引入 Manager、Factory 等中间对象。
- 语义直白：写入显式给 TTL（`Duration` 优先，省略时走实例默认）；`false` 只表示事情没有发生，存储故障原样抛出。
- 能力显式声明：条件操作由 `supportsCas()` 自述，`caffeine` 不静默降级。
- 规则单一来源：命名、TTL、校验顺序与异常消息集中在 `internal`，两后端共用同一套判定。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
