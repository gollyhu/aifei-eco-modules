# 变更日志

记录 aifei-cache 的版本变更，版本号遵循语义化版本。行为细节以 `README.md`（用法）与 `docs/design.md`（契约）为准，本文件只记版本差异与升级动作。

## [Unreleased]

### 文档

- 删除无引用的 `docs/prd.md`（1.1.0 一次性需求文档，内容在 `docs/design.md` 与本文 `[1.1.0]` 可查）。
- 文档去重：`README.md` 为使用者唯一入口（接口通用规则、逐键配置表、配置规则要点）；`docs/design.md` 只保留设计级规则、决策与冻结契约；`AGENTS.md` 只保留约束与门禁。`docs/design.md` 附 B 清理历史对比叙述，限制条目不变。
- 修正校验方法计数口径（12 个 = 2 个 `isValid*` + 10 个 `require*`）、`FacadeMirrorTest` 的 javadoc 常量引用、README 的 `Cache` 接口摘要（补两个 `keys` 重载）。
- 删除已落地的 `docs/redesign.md` 重设计提案（决策已收录于 `docs/design.md`「重设计决策（1.2.0）」）；同步修正文档口径：`docs/design.md` 附 B 移除与正文重复的 9 条登记、决策段改为事实陈述，`docs/testing.md` 更新失效的 `keys` 顺序表述与版本注记，`README.md` 第三方依赖版本改指向仓库根 `pom.xml`（BOM）。

### 非公共面与结构

- 仅内部命名与结构整理，公共 API 与存储格式不变：`internal.Config` → `internal.CacheConfig`；`CacheProviderManager` 改为纯静态工具类（`supportedTypes()` / `getProvider(String)`）；`AbstractCacheProvider#initConfig` → `#assembleConfig`；`internal.KeyRanges`（`select`）→ `internal.KeyPaging`（`page`）；`caffeine.CaffeineLocks` → `caffeine.LockStripes`；`CacheValidator.isInvalidCounterNameAndKey` → `isValidCounterNameAndKey`（调用处取反）。
- `CaffeineCache` / `RedisCache` 新增按配置对象的单参构造，provider 以 `new CaffeineCache(cfg)` / `new RedisCache(cfg)` 创建实例；**其余构造器降为包内可见**（`CaffeineCache(long)`、`CaffeineCache(long, String, long, boolean)`、`CaffeineCounter()`、`CaffeineCounter(long)`、`RedisCache(RedisConfig, String, long, boolean)`），公共构造面只剩配置对象构造。
- 删除 `RedisConfig.uri(URI)` 重载与 `RedisConfig.createValueCodec()` 纯转发方法（后者由 `defaultValueCodec()` 直接提供）。
- 包内结构整理：两个 Caffeine `Expiry` 实现合并为一个（`Expiry<CaffeineCacheKey, Object>`，缓存与计数共用）；`redis` 包新增包级私有工具类 `RedisKeys`（glob 转义与 UTF-8 字节转换）；`RedisCache` / `RedisCounter` 的 glob 前缀改为经 `physicalKey(...)` 派生（生成字节与改动前逐字节相同）；`RedisCounter` 的计数值语法判定与 `Long` 解析合并为一个方法（`+` 前缀仍判为非法）。
- `AbstractCacheProvider#assembleConfig` 空参异常消息由 `cfg can not be blank` 改为 `cfg can not be null`。
- `redis.RedisConfig` 改为配置项表驱动：31 个 jedis 键由私有静态表声明（相对键 → 语法解析与范围校验 → 写入字段，读取与报错顺序不变），包内新增 `read(Prop, String)` 与 `requirePoolBounds(String)`；删除 32 个公共键 setter（含 `resp3()` 无参重载）及 `allowedPackages(List)` / `configKey(String)` / `requirePoolBounds()` 3 个公共方法（`requirePoolBounds` 改为包内 `requirePoolBounds(String)`）。
- `internal.CacheConfig` 删除无引用的 `prefix` 字段与 `prefix()` / `prefix(String)` / `configKey(String)` / `configInvalidAt` / `optionalText` / `optionalBoolean` / `optionalInt`；`parseConfigInt` / `parseConfigLong` / `parseConfigBoolean` / `isUnconfigured` 改为公开静态（消息文本不变），`optionalLong` 保留。
- `internal.AbstractCache` 新增写路径 final 模板方法 `put` / `putIfAbsent` / `expire` 与 protected 钩子 `doPut` / `doPutIfAbsent` / `doExpire`：校验顺序（`cacheName` → `key` → `ttl`）与空值转换只在基类，`CaffeineCache` / `RedisCache` 只实现钩子，行为与异常消息不变；`internal.CacheProviders.Assembler#assembleConfig` 不再向配置对象写入 `prefix` 字段。
- `RedisCache.clear` / `RedisCounter.clear` / `RedisCache.collectKeys` 的 SCAN 分页遍历合并到 `redis.RedisKeys#scan`（配合 `unlink`），`SCAN_COUNT = 1000` 只在 `RedisKeys` 定义，两个实现类不再各自书写扫描循环。
- 补齐缺失的方法与构造器单行注释（`CacheKit` / `CounterKit` 私有构造、`LockStripes`、`CaffeineExpiry`、`SingleFlight.Cell`、`CaffeineCacheKey` 覆盖方法、两个 Provider 覆盖方法、`RedisCounter` 私有方法、`CacheManager.Entry` 构造），不改行为；`CacheKit` / `CounterKit` / `CachePlugin` 的 `internal` 导入按字典序排列；`pom.xml` 删除孤立注释与多余空行。

### 兼容性

- **调用面兼容**：公共 API 面仍为 6 个类型，签名与方法数未变；冻结数据格式（空值哨兵、物理 key 格式、保留名与保留前缀、Fury 的 5 个 builder 参数）未变更，存量数据可直接读取，**无迁移步骤**。本版本的行为变化只有下方「`cache.jedis.resp3`」与「Counter 构造器的命名空间校验」两条。
- **直接实例化实现类的代码需调整**：`caffeine` / `redis` 包属非承诺 API，若曾直接 `new CaffeineCache(long…)` / `new CaffeineCounter(…)` / `new RedisCache(config, namespace, ttlMillis, cacheNull)`，请改用配置对象构造 `new CaffeineCache(new CaffeineConfig()…)` / `new RedisCache(redisConfig)`（`Counter` 不单独创建，公共入口为 `CounterKit.use(...)` / `@Inject Counter`，派生由缓存实现 `CacheProviders.CounterSource#createCounter()` 完成）。编译期显式失败，不影响运行期。
- **`cache.jedis.resp3` 的显式 `false` 语义变更**：此前显式 `false` 等同未配置（由 Jedis 自动协商，URI 的 `protocol` 参数生效）；现在显式 `false` 强制 RESP2，显式 `true` 强制 RESP3，未配置仍为自动协商。URI 中的 `protocol` 参数属基线，显式项优先。不需要 RESP2 时请**删除该键**而不是写 `false`。
- **Counter 构造器的命名空间校验**：`CaffeineCounter` / `RedisCounter` 的命名空间由 `null` 检查改为与 `Cache` 同源的规则校验，非法值抛 `IllegalArgumentException`（`namespace can not be blank` / `namespace must not contain ':'`），不再抛 `NullPointerException`；含 `:` 的命名空间由被接受变为被拒绝。构造器属非承诺 API，正常使用经配置装配，不受影响。
- **`RedisConfig` 链式 setter 删除（非承诺 API）**：`redis` 包属非承诺 API，直接调用 `new RedisConfig().host(...)` / `.uri(...)` 等链式 setter 的代码将编译失败；请改用配置键（`cache.jedis.*`，扩展实例为 `cache.<name>.jedis.*`）经 `RedisConfig#read(prop, prefix)` 装配（正常使用走 `CachePlugin` / `CacheProviders` 时无需改动）。配置键名、取值范围、错误消息与运行期行为均不变，**无迁移步骤**。`internal.CacheConfig` 的 `prefix` / `configKey` / `optionalText` / `optionalBoolean` / `optionalInt` / `configInvalidAt` 一并删除（`internal` 非承诺 API）。

## [1.1.0] - 2026-11-05

相对 1.0.0 只增加条件操作（CAS）一项能力。

### 新增

- `Cache.removeIfEquals(cacheName, key, expectedValue)`：值匹配才删除。
- `Cache.expireIfEquals(cacheName, key, expectedValue, ttl)`：值匹配才重设剩余有效期。
- `Cache.supportsCas()`：纯能力声明，不发任何存储命令。
- `CacheKit.removeIfEquals` / `CacheKit.expireIfEquals`：主缓存的静态镜像；`supportsCas()` 与 `namespace()` 一样只有实例方法。
- `internal.CacheValidator.requireExpectedValue`：期望值非空校验（`internal` 为非承诺 API）。

### 实现

- jedis 后端：单条 Lua 脚本原子完成「读到当前值 → 字节比较 → `DEL` / `PEXPIRE`」；脚本、key、ARGV 全按 `byte[]` 传递，期望值只经本实例 codec 序列化、不经 `String` 中转。
- caffeine 后端：不支持条件操作，`supportsCas()` 恒 `false`，两个条件方法抛 `UnsupportedOperationException`。

### 兼容性

- **调用面 minor 兼容**：只新增方法，既有调用代码无需改动。
- **`Cache` 实现面（SPI）不兼容**：自定义实现（含继承 `internal.AbstractCache` 的实现）必须补齐这 3 个方法，否则编译失败；基类刻意不提供默认实现。存在自定义实现时，先补齐再升级。
- **存储格式不变**：空值哨兵、物理 key、Fury 编码均未改动，1.0.0 写入的数据可直接读取，无迁移步骤。

### 升级动作

1. 项目内有自定义 `Cache` 实现（含测试桩）时补齐 `removeIfEquals` / `expireIfEquals` / `supportsCas`。
2. 需要跨实例互斥（如租约式锁）时用 `jedis` 后端；`caffeine` 后端不支持条件操作。
3. `expectedValue` 只用能稳定序列化出相同字节的标量值；带共享子对象或环的对象图不要用于条件操作，字节不保证等价，结果是「安全地永远不匹配」。
4. `cacheNull = true` 写入的哨兵条目没有条件操作入口，只能用 `remove` 清理。

### 验证

- `mvn clean verify` 必须 0 failure / 0 error。
- 新增 `RedisCacheCasTest`（离线，校验两条 Lua 常量与期望值字节装配）与 `RedisCacheIntegrationTest` 的 CAS 端到端用例（默认跳过）；`CacheContractTest`、`FuryRedisValueCodecTest`、`FacadeMirrorTest` 增补对应断言。
- 发布前必须在真实 Redis 上跑一次 `mvn verify -Dredis.integration=true -Dredis.uri=...`，连不上必须失败。

### 基线锁定

- **1.1.0 已锁定为基线**：已真实 deploy 到 Maven 仓库，锁定日期 2026-11-20。
- **口径**：锁定基线 := 已真实 deploy 到仓库；冻结数据格式（空值哨兵 / 物理 key / Fury 编码）与公共调用面不得变更。

## [1.0.0]

基线版本（提交 `cf8df94`）：主缓存 `__MAIN__` 与扩展实例、Caffeine / Jedis 双后端、带 `loader` 的回源单飞、键分页与筛选、`cacheNull` 否定结果缓存。
