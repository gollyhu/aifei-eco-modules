# aifei-cache 测试文档

> 版本：1.2.0-SNAPSHOT ｜ 关联：`docs/design.md`（设计依据与契约，含「跨实现契约：共同底线与允许差异」）、`README.md`（使用说明）

本文件面向测试维护者：测试分层与文件清单、契约测试机制、运行方式、当前基线与新增约定。契约本身以 `docs/design.md` 为准。

## 1. 测试原则

- **不 mock 被测实现**：Caffeine 后端用真实 `CaffeineCache` / `CaffeineCounter`；Redis 集成用例连真实 Redis（默认关闭）。
- **契约只断言一次**：与存储无关的哨兵语义、`loader` 校验顺序、TTL 上下限、物理 key 拼装集中在 `CacheContractTest`；两后端共享的行为不在各自测试类里重复断言。
- **门禁自动化、用例独立幂等**：公共面大小、门面完整性、冻结数据格式由测试断言，不依赖人工 review；用例不依赖执行顺序，可重复运行，Redis 用例用随机前缀并在结束时按前缀 `SCAN` + `UNLINK` 自清理。

## 2. 测试分层与文件清单

19 个可运行测试类，另有 3 个测试辅助文件（`CacheTestUtil`、`elementvalue/ElementValue`、`testvalue/CodecValue`，不含用例）。1.1.0 增补的用例见 `CHANGELOG.md` 的 `[1.1.0]`「验证」段。

| 层次 | 测试类 | 用例数 | 职责 |
| --- | --- | --- | --- |
| 契约（存储无关） | `CacheContractTest` | 22 | 空值哨兵语义、带 `loader` 的 `get` 校验顺序、TTL 上下限、条件操作的校验先于能力检查、哨兵编解码与物理 key 拼装 |
| 公共面 | `FacadeMirrorTest` | 9 | 反射比对 `CacheKit` / `CounterKit` 与 `Cache` / `Counter` 的方法集合（`namespace()` / `supportsCas()` 白名单 + 反向用例），钉死根包公共类型集合与实现类的公共构造面 |
| 装配与配置 | `CachePluginTest` | 30 | `cache.*` 解析与校验、启动期失败语义、主实例与扩展实例装配 |
| 多实例 | `MultiInstanceTest` | 5 | `cache.names` 声明、`CacheKit.use(name)` 取用、唯一名排他判定 |
| 字节码 | `ClassFileVersionTest` | 1 | 主 JAR 全部 class 的 major version = 52 |
| Caffeine 后端 | `CaffeineCacheTest` | 22 | 读写、TTL、`exists` / `remove` / `getTtl` / `keys` / `cacheNames()` 与空值语义 |
| Caffeine 后端 | `CaffeineCounterTest` | 20 | 计数递增、步长、TTL 与 `counterNames()`、构造器的命名空间校验 |
| Caffeine 后端 | `CaffeineConcurrencyRegressionTest` | 3 | 并发写入 / 计数回归（防止历史并发缺陷复现） |
| internal | `CacheManagerTest` | 14 | 实例注册、唯一名冲突、生命周期 |
| internal | `CacheProvidersTest` | 6 | 内置后端、`supportedTypes()` 派生、按类型复用、无运行期注册通道、未知后端失败 |
| internal | `SingleFlightTest` | 6 | 回源单飞的登记、胜者复用与中断降级 |
| internal | `SentinelDefinitionPointTest` | 2 | 哨兵单实例存 / 取往返；哨兵全限定名 `cn.hg.aifei.cache.internal.NullValue` 冻结 |
| Redis | `RedisConfigUniqueNameTest` | 5 | `jedis` 键分段与唯一名派生（`RedisConfig#uniqueName()`） |
| Redis | `FuryRedisValueCodecTest` | 5 | Fury 编解码、反序列化白名单（拒绝项先于放行项）与标量字节确定性 |
| Redis | `ArrayValueShapeTest` | 9 | 数组值形态往返：业务类型数组、多维数组与判别性样本（`java.time` 数组、`BigDecimal[]`、`Object[]{LocalDate[]}`），不依赖 Redis |
| Redis（离线） | `RedisCacheCasTest` | 4 | 条件操作的两条 Lua 常量、期望值字节装配、校验先于命令、故障不吞（不可达 `host:port` + 短超时） |
| Redis（离线） | `RedisConfigClientConfigTest` | 4 | `resp3` 三态（未配置自动协商 / `true` 强制 RESP3 / `false` 强制 RESP2）与 URI `protocol` 基线 |
| Redis（离线） | `RedisCounterTest` | 4 | Counter 构造器的命名空间校验、计数值文本解析（`+` 前缀不接受） |
| Redis（集成） | `RedisCacheIntegrationTest` | 25 | 真实 Redis 端到端（默认跳过，见第 5 节） |

### 结构用例 vs 行为用例

- **行为用例**（契约、门面、后端读写、并发回归等）：断言的是可观察行为，与 `internal` 结构无关，**断言零改动**。
- **结构用例**（仅 5 个，结构改造时只同步装配写法）：`CacheManagerTest`（`register(name, new CacheProviders.Instance(cache, uniqueName))`）、`CacheProvidersTest`（由原管理器测试改名，改测 `CacheProviders.getProvider` / `supportedTypes()` / `Provider#build`）、`CachePluginTest`（仅主实例注册一处包成 `Instance`）、`CaffeineCacheTest`（仅 `shouldNotDeclareUniqueNameCapability` 改断言 `Instance#uniqueName()` 为 `null`）、`RedisCacheIntegrationTest`（仅移除 `instanceof` 断言，保留 `uniqueName()` 断言）。
- **改写纪律**：只改装配与能力传递的写法，不改用例名、不改断言与异常消息文本；`FacadeMirrorTest` 的公共面、门面与构造面门禁原样保留。内部精简（`RedisConfig` 配置项表 + `AbstractCache` 写路径模板）同样只改配置构造写法：5 个测试类（`RedisConfigClientConfigTest`、`RedisConfigUniqueNameTest`、`RedisCacheIntegrationTest`、`RedisCacheCasTest`、`RedisCounterTest`）改用 `RedisConfig#read(prop, prefix)` 构造配置，断言、用例名与用例数零改动。

## 3. 契约测试机制

- `CacheContractTest` **不是抽象基类**：它用 `new CaffeineCache(new CaffeineConfig()…)` 直接构造被测实例（实现类的公共构造面只有配置对象构造，见 `docs/design.md`「实现类的可构造面」），因为断言的是与存储无关的契约（哨兵、`loader` 校验顺序、TTL 上下限），换后端不改变结论。两后端的**真实差异**（如 `getTtl` 对无过期键的处理、`clear` 与名称集合的交互、是否支持条件操作）写在各自后端测试类，并在 `docs/design.md` 的「跨实现契约：共同底线与允许差异」中登记；`CacheContractTest` 只覆盖共同底线。
- `FacadeMirrorTest` 用反射比对签名，新增 `Cache` / `Counter` 方法时若忘记同步门面会直接失败；`namespace()` / `supportsCas()` 属**刻意不镜像**项，反向用例固定该决定。
- **条件操作不做 mock、哨兵名冻结**：`RedisClient` 是 class 且构造器私有，本模块不引入 Mockito（见 `design.md` 附 A），因此改为三条互补断言：① 包私有 ARGV 装配点的返回字节（离线）；② Lua 常量文本（离线）；③ 「每次调用只发一条 `EVAL`」由集成用例的 `INFO commandstats` 差值证明。`SentinelDefinitionPointTest` 钉住哨兵的全限定名 —— 哨兵类型与包名属**冻结数据格式**，改动会破坏存量 Redis 数据。

## 4. 门禁与冻结格式断言

| 断言 | 位置 | 内容 |
| --- | --- | --- |
| 公共面与门面 | `FacadeMirrorTest` | 根包公共类型集合精确匹配（当前 6 个），防止公共面无意扩张；门面镜像全部业务方法（`namespace()` / `supportsCas()` 白名单），`Cache` / `Counter` 不声明 `static` 方法与常量 |
| 实现类公共构造面 | `FacadeMirrorTest` | 四个实现类（`CaffeineCache` / `CaffeineCounter` / `RedisCache` / `RedisCounter`）的 public 构造器集合精确匹配配置对象构造 |
| 能力声明一致 | `CacheContractTest` | `supportsCas()` 的返回值与该实例两个 CAS 方法是否抛 `UnsupportedOperationException` 必须吻合 |
| 哨兵数据格式 | `SentinelDefinitionPointTest` | `cn.hg.aifei.cache.internal.NullValue` 全限定名不得变更 |
| 后端扩展点 | `CacheProvidersTest` | 反射钉住 `CacheProviders` 私有构造、无 `register` 方法、`supportedTypes()` 不可变、按类型复用 provider |
| 字节码 | `ClassFileVersionTest` | `target/classes` 下全部 `.class` 的 major version = 52 |

## 5. 运行方式

**命令一律在模块根目录执行**：

```bat
cd aifei-cache
mvn clean verify                                                          :: 全量（含门禁与字节码），必须 0 failure / 0 error
mvn test -Dtest=CaffeineCacheTest#shouldPutAndGetValue                    :: 单个用例，格式 类名#方法名
mvn test -Dtest=FacadeMirrorTest                                          :: 单个测试类
mvn verify -Dredis.integration=true -Dredis.uri=redis://127.0.0.1:6379/0  :: Redis 集成用例（默认关闭）
```

Redis 集成用例**默认关闭**（`pom.xml` 的 `redis.integration=false`，经 surefire `systemPropertyVariables` 注入），开启后**连不上必须失败**，不得静默跳过；`redis.uri` 缺省为 `redis://127.0.0.1:6379/0`，可用同名系统属性覆盖；用例使用随机前缀隔离数据并在结束时按前缀 `SCAN` + `UNLINK` 清理，Redis 服务不支持 RESP3（`HELLO`）时相关用例按 `Assume` 跳过。**发布前置门禁**：条件操作的核心语义只在 Redis 侧验证，默认构建覆盖不到，发布流水线必须起 Redis 实例并实际执行上面第四条命令；仓库内未配置 CI 时由 `AGENTS.md` 的发布检查清单承载。

## 6. 当前基线

**1.2.0-SNAPSHOT 的实测基线**（`mvn clean verify` 与开启集成开关后各跑一次）：

| 项 | 值 |
| --- | --- |
| 可运行测试类 | 19（另 3 个测试辅助文件） |
| 用例总数 | 196 |
| 默认执行 | 171（Redis 集成 25 项跳过） |
| 开启 `-Dredis.integration=true` | 196 项全跑，0 skipped |

基线随功能演进更新，提交前 `mvn clean verify` 必须 0 failure / 0 error（编译目标 Java 8，class major version = 52）。**基线锁定**：1.1.0 已真实 deploy 到 Maven 仓库并锁定为基线（2026-11-20），记录见 `CHANGELOG.md`「基线锁定」；上表的冻结格式断言与门禁断言在锁定后不得放宽。删减能力时其专属用例随之删除，用例数按实测更新。

## 7. 未覆盖项与作用边界

- **回源单飞只覆盖单个 JVM；`keys` 为弱一致快照**：跨实例不收敛，多实例部署时每个 JVM 各自装载一次（`docs/design.md`「行为契约」已登记，非缺陷）；`keys` 的字典序排序由 `internal.AbstractCache` 统一完成，跨实例并发写入下相邻两次分页的 `offset` / `limit` 顺序不保证强一致。
- **TTL 精度与 `resp3` 协商**：Caffeine 侧依赖其自身的过期精度，Redis 侧为毫秒级，不对跨后端精度做统一断言；`resp3` 与连接协议协商只在配置对象层离线断言（`RedisConfigClientConfigTest` 断言构建出的客户端配置的协议取值，不验证真实 `HELLO` 握手，握手行为由 Jedis 决定）。
- **条件操作只在共享后端有语义；未接入的后端无测试**：Caffeine 侧仅断言「抛 `UnsupportedOperationException`」，误删 / 误续期 / 字节匹配 / 故障分类全部由 Redis 集成用例覆盖，默认构建不下结论；`docs/design.md`「暂不支持」一节的场景（分布式锁、Lua、pub/sub、ZSet / HLL / Bitmap、pipeline、精确滑动窗口、fail-open 等）无测试，因其不在能力范围内。

## 8. 新增测试约定

1. **修缺陷先固化回归；规则不复制**：已修复的缺陷必须有对应用例（如 `CaffeineConcurrencyRegressionTest`）；测试不得复制被测的校验规则（TTL 上下限、名称合法性），应引用被测常量或直接断言契约。
2. **契约改动双后端；冻结格式加固定向量**：触及共同底线的改动，同时在 `CacheContractTest` 与两后端测试类确认，两后端确有差异时先更新 `docs/design.md` 的「允许差异」清单再写断言；哨兵类型、物理 key 格式、Fury 字节格式变更必须补固定向量用例，并在 `docs/design.md` 记录决策。
3. **门禁不放宽；集成开关纪律**：新增公共类型须同步更新 `FacadeMirrorTest` 的期望集合并说明设计依据，不得为绕过断言而改写断言；新增外部依赖用例沿用 `redis.integration` 模式 —— 默认关闭、开启后连不上必须失败。
4. **断言写法与离线缝**：涉及序列化字节的契约只断言「字节相等/不等」（固定向量），不断言 `toString()` 文本；涉及 Lua 的契约断言「脚本常量包含哪些关键字」+「离线可测的装配点」，不 mock 客户端；新增能力声明方法时同步接口 javadoc、`FacadeMirrorTest` 的 `CACHE_CONTRACT_ONLY`（若刻意不镜像）与实现行为一致性用例；离线可测的缝只允许包内可见的纯函数（如 `RedisCache.casExpectedBytes`、`RedisCounter.parseCounterValue`、`RedisConfig.createClientConfig`），不得为测试引入 mock 或公共注入口。
