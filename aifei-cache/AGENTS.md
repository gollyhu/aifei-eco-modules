# aifei-cache 开发约束

`aifei-cache` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、决策、验收）、`docs/testing.md`（测试基线）。

## 专属硬约束

- **依赖与版本**：不得升级 Caffeine 2.9.3（最后一个支持 JDK 8 的版本）；Caffeine / Jedis / Fury 保持 `<optional>true</optional>`。不依赖 `cn.aifei:aifei-cache` 构件：`internal.CacheValidator` 的校验方法已内联为本项目源码，其判定规则与异常消息属**冻结契约**，改动须先更新测试消息断言（当前 12 个：2 个布尔判定 `isValid*` + 10 个 `require*`，含命名空间校验与 `requireExpectedValue`）。
- **公共面**：固定 6 个类型 `Cache` / `Counter` / `CacheKit` / `CounterKit` / `CachePlugin` / `CacheKeyMatchType`；新增公共类型须先过设计决策。其余代码落在 `internal`（非承诺 API）、`caffeine`、`redis` 三个子包；`internal` 恰 8 件：`AbstractCache`、`AbstractCounter`、`CacheConfig`、`CacheManager`、`CacheProviders`、`CacheValidator`、`NullValue`、`SingleFlight`。
- **基类边界**：`Cache` / `Counter` 实现类共用 `internal.AbstractCache` / `internal.AbstractCounter`（final 模板方法 + `protected` 钩子，不得存储读写）；不得再引入其它跨实现基类或抽象父类，不得暴露 Caffeine / Jedis / Fury 等实现类型。钩子为 `doPut` / `doPutIfAbsent` / `doExpire` / `doCasRemove` / `doCasExpire` / `collectKeys` / `updateCounter`（非承诺 API，入参已完成校验，实现类不得重复校验或改写校验顺序）。装配侧允许抽象父类 `internal.CacheProviders.Assembler`：只承载通用配置装配、必须无状态，不得被 `Cache` / `Counter` 实现类继承。
- **门面镜像**：`CacheKit` / `CounterKit` 镜像 `Cache` / `Counter` 全部业务方法（`namespace()` / `supportsCas()` 除外）——`Duration` 与 `int ttlSeconds` 双重重载、省略 TTL 的写重载，以及 `exists` / `remove` / `removeIfEquals` / `expireIfEquals` / `getTtl` / `cacheNames()` / `counterNames()` / `ttl()` / `cacheNull()` / `clear()`；`namespace()` / `supportsCas()` 刻意不镜像，由 `FacadeMirrorTest` 钉住。镜像方法标注「兼容保留，不推荐新代码使用」，不得加 `@Deprecated`。
- **多实现契约**：`CaffeineCache` / `RedisCache`、`CaffeineCounter` / `RedisCounter` 遵循共同契约底线（公共类型、关键行为与异常分类一致）；未经设计决策，不得自行确定空值语义、过期语义、序列化格式、异常类型或 key 规则。
- **校验与数据格式**：名字与命名空间合法性只在 `internal.CacheValidator`；TTL 上下限只在 `CacheValidator.requireTtl`；实现类不得复制、不得自行判范围或截断。属**数据格式**、发布后不得更改：哨兵类型 `internal.NullValue` 的包名与枚举名、`internal.CacheConfig` 的 `COUNTER_KEY_PREFIX` / `CACHE_NAMES_NAME` / `COUNTER_NAMES_NAME`、物理 key 格式、`FuryRedisValueCodec` 的 5 个 builder 参数（含 `requireClassRegistration(false)`，不得改成 `true`）。
- **装配与校验顺序**：配置解析与校验一律在 `CachePlugin.start()` 内完成，构造函数只保留 `Prop` 引用。校验顺序只在基类 final 模板方法：`put` / `putIfAbsent` / `expire` 为 `cacheName` → `key` → `ttl`；两个 CAS 方法为 `cacheName` → `key` → `expectedValue` → `ttl` → 能力检查；`keys` 为 `cacheName` → `offset` → `limit` → `matchType`；Counter 四入口为 `counterName` → `key` → `step` → `ttl`。**唯一名经 `CacheProviders.Instance` 传递**（由装配期 `provider.build(...)` 返回，`CacheManager.register` 按「唯一名 + `namespace`」判重）；`Cache` 接口不暴露唯一名，运行期不做 `instanceof` 能力判定。
- **条件操作（1.1.0）**：`removeIfEquals` / `expireIfEquals` 必须是单次原子操作（jedis 侧单条 Lua）；比较对象是**存储原始字节**（`expectedValue` 经本实例 codec 序列化后与 `GET` 结果比较，不在比较前解码）。`eval` **只能用二进制重载** `eval(byte[], List<byte[]>, List<byte[]>)`，禁止字符串重载与任何 `String` 中转。不得把存储故障吞成 `false`；不支持的后端抛 `UnsupportedOperationException`，且**参数校验先于能力检查**。`supportsCas()` 是无 I/O 纯能力声明（`jedis` 恒 `true`、`caffeine` 恒 `false`），不得探测连通性。
- **provider 无状态**：不得声明实例字段保存解析结果，配置在 `build(instanceName, prefix, prop)` 内经 `buildConfig(cfg, prefix, prop)` 现读现用；装配共用逻辑走 `CacheProviders.Assembler#assembleConfig`；缓存实例由各子类在自己的 `build` 内创建并包成 `CacheProviders.Instance`，基类不提供实例创建钩子。实现类的公共构造面只留配置对象构造，其余包内可见（清单见 `docs/design.md`「实现类的可构造面」）。

## 唯一定义点（不得复制）

- 接口参数校验与命名空间校验：`internal.CacheValidator`。
- 配置域与框架级常量（配置键名、配置项校验、实例名与 `cache.names`、通用字段解析、键空间保留名与保留前缀）：`internal.CacheConfig`。
- jedis 配置项表与读取：`redis.RedisConfig`（`JEDIS_KEY_SEGMENT` + `jedisKey(prefix, relativeKey)` + 私有静态配置项表；跨字段连接池上下限由 `requirePoolBounds(prefix)` 校验；`RedisConfig.read(prop, prefix)` 逐项读取；`createClientConfig()` 为显式项覆盖 URI 的唯一落点，含 `resp3` 两向）。
- 缓存 / 计数物理 key 拼装与哨兵编解码：`internal.AbstractCache` / `internal.AbstractCounter`（不暴露 `static` 方法与常量）；计数名称集合登记与 `clear(counterName)` 遍历留在各实现类，不得下沉。
- 启动期排他判定：`CacheManager.register` 按「唯一名 + `namespace`」判重，不得简化成只看 `namespace` 或 `type`，不得恢复独立能力接口。
- Fury 反序列化白名单：`redis.FuryRedisValueCodec`（拒绝项先于放行项；数组只放行维度、不放开元素；业务类型由 `cache.jedis.allowedPackages` 声明）。
- 后端扩展点：`internal.CacheProviders`（纯静态工具类、私有构造、**不得有 `register` 方法**；含 `Provider` / `CounterSource` / `Assembler` / `Instance`）；新增后端 = provider 实现 + 在 `CacheProviders` 静态初始化登记一行，不改 `CachePlugin` 装配逻辑；类型白名单由 `supportedTypes()` 派生；`CachePlugin` 不持有 provider 字段。
- 回源单飞：`internal.SingleFlight`；`keys` 筛选 / 排序 / 分页：`AbstractCache` 私有 `page` / `matches`（经 final 模板方法 `keys` 调用，两后端只实现 `collectKeys`）。
- 条件操作期望值字节装配：`RedisCache` 内包私有装配方法（两处 CAS 共用）；2 条 Lua 脚本常量留在 `RedisCache`（`private static final String`）。
- `redis` 包 glob 转义、UTF-8 字节转换与 SCAN 分页遍历：`redis.RedisKeys`（包内可见；`scan` / `unlink` 收口全部 SCAN 循环，`SCAN_COUNT = 1000` 只定义于此）；计数值文本解析：`RedisCounter.parseCounterValue`；Caffeine 过期策略：`caffeine.CaffeineExpiry`（`Expiry<CaffeineCacheKey, Object>`，缓存与计数共用）。

## 注释专属要求

- 公共 javadoc 从简：成员只留「一行摘要 + 完整标签」，多段共用规则删除，改用 `@see` 指向 `README.md` 对应章节或 `docs/advanced.md`；兼容保留的重载写明「兼容保留，不推荐新代码使用」，不得使用 `@Deprecated`。
- 公共面（根包 6 类型）不得出现 `internal` 行话（哨兵、物理 key、唯一名、回源单飞、唯一定义点等）；`【实现专用】` / `【数据格式】` 标注词只用于 `internal`。
- 跨方法共用的说明外提至 `README.md`「规则速查」；接口与实现类成员 javadoc 只写摘要与自身差异点，异常说明只写类型、触发条件由被委托方法承载。

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [附 A：依赖与构建约束](docs/design.md#附-a依赖与构建约束)、[公共接口契约](docs/design.md#公共接口契约)、[门禁与冻结格式断言](docs/testing.md#4-门禁与冻结格式断言) |
| 改配置、装配或生命周期 | [配置模型](docs/design.md#配置模型)、[装配与生命周期](docs/design.md#装配与生命周期)、[生命周期](docs/design.md#生命周期) |
| 改行为契约、异常语义或核心流程 | [异常模型](docs/design.md#异常模型)、[跨实现契约：共同底线与允许差异](docs/design.md#跨实现契约共同底线与允许差异)、[实现约束](docs/design.md#实现约束) |
| 改唯一定义点或跨文件规则 | [实现类的可构造面](docs/design.md#实现类的可构造面)、[跨实现公共逻辑的六条承载方式](docs/design.md#跨实现公共逻辑的六条承载方式) |
| 改测试、用例或验证命令 | [运行方式](docs/testing.md#5-运行方式)、[测试分层与文件清单](docs/testing.md#2-测试分层与文件清单)、[测试原则](docs/testing.md#1-测试原则)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [配置](README.md#配置)、[写配置（4 行）](README.md#2-写配置4-行) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令一律在模块目录内执行**：`cd aifei-cache && mvn clean verify`；Redis 集成用例 `mvn verify -Dredis.integration=true -Dredis.uri=redis://127.0.0.1:6379/0`（开启后连不上必须失败）。发布前**必须实际执行第二条**（条件操作的误删 / 误续期 / 字节匹配只在真实 Redis 上验证）。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 公共面固定 6 个类型与 `Cache` / `Counter` 既定方法集；不得新增公共类型、配置键或公共方法；命名、TTL 范围、条件操作校验顺序、异常消息只在 `internal` 唯一定义点维护，`caffeine` / `jedis` 两端不得复制或改写规则。
- 后端能力差异只能用 `supportsCas()` 声明，不得以隐式降级、空实现或吞异常抹平；参数校验先于能力检查的口径不得改变。
- 保持主流程扁平与异常直抛，不新增无需求抽象、线程池、缓存层或配置开关。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
