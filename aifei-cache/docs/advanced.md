# aifei-cache 进阶与原理

本文承接 [README](../README.md) 的「进阶与原理」：主叙事之外的能力、边界与全量配置键。契约细节以 [design.md](design.md) 为准。

## 1. 多实例与生命周期

- 默认实例用 `@Inject Cache` / `@Inject Counter` 注入；配置了 `cache.names` 时，具名实例只能用 `CacheKit.use(name)` / `CounterKit.use(name)` 取，取到的是同一个对象，可安全缓存引用。
- 主缓存的实例名是保留名 `__MAIN__`（不可重命名，也不得出现在 `cache.names` 中），业务代码无需引用它：默认实例直接 `@Inject`，具名实例用 `use(name)`。
- 启动期排他校验：两个实例的「唯一名 + `namespace`」都相同即冲突，抛 `IllegalArgumentException`（消息含 `duplicate key space` 与两个实例名）。`jedis` 的唯一名是 `host:port/database`；进程内 `caffeine` 实例各自独占存储，不参与排他。指向不同 Redis 的两个实例 `namespace` 相同不冲突。
- 生命周期：`CachePlugin.start()` 创建并注册全部实例（`start()` 幂等）；`stop()` 先清空注册表再关闭实现了 `AutoCloseable` 的实例（只有 Redis 实例持有连接池）；`stop()` 后 `use(...)` 抛 `IllegalStateException`。启动中途失败会清空注册表，不留半装配状态。

```properties
cache.names = mem
cache.mem.type = caffeine
cache.mem.namespace = mem
cache.mem.ttlMillis = 600000
cache.mem.caffeine.maxSize = 50000
```

```java
Cache local = CacheKit.use("mem");
local.put("user", "42", user, Duration.ofMinutes(5));
Counter localCounter = CounterKit.use("mem");
```

## 2. cacheNull 与哨兵

- `cacheNull = true` 时，写入 `null` 会把「查不到」这一否定结果也缓存下来（存储侧落成内部哨兵，对调用方透明）：`get` 仍返回 `null`，但 `exists` 返回 `true`、`putIfAbsent` 视为已存在、`getTtl` 返回剩余有效期。
- `cacheNull = false`（默认）时，`put(..., null, ...)` 不写入、不抛异常、也不清掉该键上原有的值；`putIfAbsent(..., null, ...)` 返回 `false`。要把某个 key 置空请用 `remove`。
- 因此判断某项是否已缓存只能用 `exists`，不能用 `get(cacheName, key) != null` 代替。
- 带 `loader` 的 `get` 命中否定结果时直接返回 `null`，不调用 `loader`，也不刷新否定结果的有效期。

## 3. 条件操作 CAS

`removeIfEquals` / `expireIfEquals` 把「比对当前值」与「删除 / 续期」合并成一次原子操作，值不匹配就什么都不做；`supportsCas()` 声明后端是否支持（`jedis` 恒 `true`、`caffeine` 恒 `false`，无 I/O，不探测连通性）。

```java
String token = UUID.randomUUID().toString();
cache.putIfAbsent("lock", "order:42", token, Duration.ofSeconds(30));
boolean released = cache.removeIfEquals("lock", "order:42", token);
boolean renewed = cache.expireIfEquals("lock", "order:42", token, Duration.ofSeconds(30));
```

- 比较发生在**存储原始字节**上：`expectedValue` 经本实例同一个 codec 序列化后与 `GET` 结果比较；同一进程内同一标量值两次序列化字节相同（`String`、数字、`UUID` 字符串都满足），带共享子对象或环的对象图不要用于条件操作。
- `false` 只表示「事情没有发生」（键不存在、已过期或值不匹配），**不表示存储故障**：连接失败、超时、序列化失败一律抛运行时异常。
- 参数校验先于能力检查：`expectedValue` 为 `null`、名称 / 键非法、`ttl` 超限一律抛 `IllegalArgumentException`（`caffeine` 参数非法时也抛它）；参数合法但后端不支持时抛 `UnsupportedOperationException`。
- 两个方法都不改动 `cacheNames()` 登记（与 `remove` 一致），也不提供省略 `ttl` 的重载；哨兵条目（`cacheNull = true` 写入的 `null`）没有 CAS 路径，只能用无条件 `remove` 清理。
- 只有共享后端支持条件操作：需要跨实例互斥时必须用 `jedis` 后端。

## 4. keys 分页与匹配

`keys(cacheName, offset, limit, pattern, matchType)` 返回该缓存名下**按业务 key 字典序升序**排列、经 `pattern` 筛选后的分页结果。

- 分页为「跳过 + 取上限」：`offset` 从 0 开始，`limit` 是返回条数上限；越界自动截断，`offset` 不小于总条数返回空列表（不返回 `null`）。
- 筛选先于排序与分页，匹配基于业务 key 的字符串形态：`pattern` 为 `null` 或空串时不筛选；否则按 `CacheKeyMatchType` 判定：`EQUALS`（完全相等）/ `CONTAINS`（包含，省略重载的默认值）/ `STARTS_WITH`（前缀）/ `ENDS_WITH`（后缀）。
- 参数非法抛 `IllegalArgumentException`：`cacheName` 空白或含 `:`、`offset < 0`、`limit <= 0`、`matchType` 为 `null`。
- 省略 `pattern` 与 `matchType` 的 `keys(cacheName, offset, limit)` 等价于不筛选。
- 结果是弱一致快照：扫描期间的并发写入、过期或容量淘汰可能使相邻两次分页重叠或遗漏。键枚举只看键是否存在，`cacheNull = true` 写入的否定结果条目的 key 照常返回。
- 开销随后端与键量而变：`jedis` 侧对物理 key 做 `SCAN` 全量收集（按 `matchType` 下推 glob 缩小收集范围）后再精确筛选与分页，键量大时开销随之上升，不适合高频调用；`caffeine` 侧遍历进程内条目。

## 5. 同 JVM 回源单飞

带 `loader` 的 `get` 未命中时，同一 JVM 内、同一缓存项的并发未命中最多调用一次 `loader`，其余线程复用这次装载的结果（结果为 `null` 时同样复用），因此热点 key 到期瞬间不会把并发流量整体放大到下游。

- 自动具备，不需要额外配置；只覆盖单个 JVM，多实例部署时每个实例各自装载一次，跨实例不收敛。
- `loader` 返回 `null` 时是否写入由 `cacheNull` 决定；复用的是本次装载结果本身，因此 `cacheNull = false` 时也不会重复回源。
- `loader` 内不要对**同一个缓存实例**的其它 key 再调用带 `loader` 的 `get`，两层交叉等待可能互相阻塞。
- `loader` 为 `null` 或参数非法时抛 `IllegalArgumentException` 且不调用 `loader`；校验顺序为 `loader` → `cacheName` → `key` → TTL。
- `loader` 抛出的 `RuntimeException` / `Error` 原样传播给等待的线程；等待被中断的线程退化为自行回源。

## 6. 名称集合与 clear

职责划分：**`clear` 管名称与清理，`remove` 只管单条数据，两者互不影响。**

- `cacheNames()` / `counterNames()` 返回曾被写入（创建）过的名称集合。`clear("user")` 从集合中精确移除 `user`；`remove` 只删单个条目，完全不改动名称集合。
- 数据清理与名称移除范围一致：`clear("user")` 清空 `user` 下的全部数据并把 `user` 移出集合；名字不得含 `:`，不存在「下级名称」。它是「写过、且未被同名 `clear` 清过」的登记，不是「当前有数据的名称清单」。
- 自然过期与容量淘汰不移除名称；被移除的名称在下次写入时重新登记。
- 可见范围随后端而变：`caffeine` 侧是本进程，`jedis` 侧在同一 Redis 上的所有应用实例之间共享，调用方不能依赖两后端给出相同结果。`jedis` 侧跨实例并发执行 `clear` 与写入时，名称集合可能漏掉仍在使用的名称。
- `clear(name)` 的数据清理非原子、尽力清理，执行期间可能读到部分已删除的状态。

## 7. 配置全表

### 7.1 主缓存未主推键（30 个，均位于 `cache.jedis.` 前缀下）

连接（5）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.host` / `cache.jedis.port` | `127.0.0.1` / `6379` | 连接地址；`port` 范围 1 ~ 65535；有 `uri` 时被忽略 |
| `cache.jedis.user` / `cache.jedis.password` | 空 | ACL 凭据；空值按未配置处理 |
| `cache.jedis.database` | `0` | 库号，≥ 0 |

TLS 与协议（2）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.ssl` | `false` | TLS 开关 |
| `cache.jedis.resp3` | 空 | 不配置＝由 Jedis 自动协商（默认尝试 RESP3，不支持时回落 RESP2）；`true` 强制 RESP3；`false` 强制 RESP2；显式配置优先于 URI 的 `protocol` 参数 |

超时（4）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.timeoutMillis` | 空 | 同时设置连接超时与 socket 读写超时（毫秒），> 0 |
| `cache.jedis.connectionTimeoutMillis` | 空 | 连接超时（毫秒），> 0 |
| `cache.jedis.socketTimeoutMillis` | 空 | 读写超时（毫秒），> 0 |
| `cache.jedis.blockingSocketTimeoutMillis` | 空 | 阻塞命令超时（毫秒），≥ 0（`0` 表示不超时） |

连接池容量（4）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.maxTotal` | 空 | 最大连接数；可 -1 表示不限 |
| `cache.jedis.maxIdle` | 空 | 最大空闲连接数 |
| `cache.jedis.minIdle` | 空 | 最小空闲连接数 |
| `cache.jedis.maxWaitMillis` | `1500` | 取连接等待上限，-1 表示一直等待 |

连接池行为（3）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.blockWhenExhausted` | 空 | 池耗尽时是否阻塞等待 |
| `cache.jedis.lifo` | 空 | 空闲连接取用顺序 |
| `cache.jedis.fairness` | 空 | 等待线程是否公平排队 |

连接校验（4）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.testOnCreate` | 空 | 创建连接时校验 |
| `cache.jedis.testOnBorrow` | 空 | 借出连接时校验 |
| `cache.jedis.testOnReturn` | 空 | 归还连接时校验 |
| `cache.jedis.testWhileIdle` | 空 | 空闲时校验 |

空闲扫描（4）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.timeBetweenEvictionRunsMillis` | 空 | 空闲扫描间隔（毫秒），≥ -1 |
| `cache.jedis.minEvictableIdleTimeMillis` | 空 | 最小可驱逐空闲时间（毫秒），≥ -1 |
| `cache.jedis.softMinEvictableIdleTimeMillis` | 空 | 软最小可驱逐空闲时间（毫秒），≥ -1 |
| `cache.jedis.numTestsPerEvictionRun` | 空 | 每次扫描的校验条数，-1 或大于 0 |

JMX（3）与高级（1）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `cache.jedis.jmxEnabled` | 空 | 是否启用连接池 JMX |
| `cache.jedis.jmxNamePrefix` | 空 | JMX 对象名前缀 |
| `cache.jedis.jmxNameBase` | 空 | JMX 对象名基名 |
| `cache.jedis.clientName` | 空 | 客户端名（`CLIENT SETNAME`） |

- 连接池上下限在启动期校验：`maxIdle ≤ maxTotal`、`minIdle ≤ maxTotal`、`minIdle ≤ maxIdle`（`maxTotal = -1` 时不参与比较）。
- 未显式配置的键一律沿用底层默认值；`sslSocketFactory` / `sslParameters` / `hostnameVerifier` / `valueCodec` 没有配置出口。
- 键名、范围校验与报错消息保持现状：不删键、不改名。

### 7.2 扩展实例（`cache.names` + `cache.{name}.*`，每实例 36 键）

在 `cache.names` 里声明有哪些扩展实例，其余键一律带 `cache.{name}.` 前缀、按实例分别配置：通用 4 键（`type` / `ttlMillis` / `cacheNull` / `namespace`）+ caffeine 1 键（`caffeine.maxSize`）+ jedis 31 键（除根级 `allowedPackages` 外的全部 jedis 键）。

| 键 | 继承规则 |
| --- | --- |
| `cache.{name}.type` | 必填，`jedis` \| `caffeine`；缺失即启动失败，**不继承**主缓存 |
| `cache.{name}.ttlMillis` | 缺省**继承** `cache.ttlMillis`；主缓存也未配时为 `60000` |
| `cache.{name}.cacheNull` | 缺省**继承** `cache.cacheNull`；主缓存也未配时为 `false` |
| `cache.{name}.namespace` | 缺省 `aifei`，**不继承**主缓存；与主缓存相同会导致互相覆盖，应显式配置且互不相同 |
| `cache.{name}.caffeine.maxSize` | 缺省 `10000`，必须大于 0 |
| `cache.{name}.jedis.<键后缀>` | 主缓存表里每个 jedis 键都可加该前缀单独配置；未配置时取该键自身的默认值，**不继承**主缓存里实际配置的值 |
| `cache.jedis.allowedPackages` | **只认根级**，不加实例前缀，同一进程内所有实例共用一份策略 |

其余键的语义与取值边界与主缓存同名键一致。
