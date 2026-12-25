# aifei-cache 开发约束

五份文档的分工：`README.md` 面向使用者（安装、用法、配置）；`CHANGELOG.md` 面向升级者（版本差异、升级动作与兼容性）；`docs/design.md` 面向设计者与实现者（契约、决策、验收，是**事实来源**）；`docs/testing.md` 面向测试维护者（测试分层、运行方式与用例基线）；本文件适用于本模块，面向开发代理与贡献者（改代码前必须遵守什么、怎么验证）；仓库级共同底线见根 `AGENTS.md`，两者冲突时以更严格者为准。

## 开发前提

- 改代码前先读 `docs/design.md`；需求与现有设计冲突时，先更新设计决策，再改代码。仓库根的协作记忆目录下维护当日日志（`YYYY-MM-DD.md`，追加式）与长期项目约定；该目录属项目数据，不得删除。

## 硬性约束

### 技术栈

- 代码、依赖与 API 必须兼容 Java 8；主 JAR 内全部 class 的 major version 必须为 52。
- 不得升级 Caffeine 2.9.3（最后一个支持 JDK 8 的版本）；Caffeine / Jedis / Fury 必须保持 `<optional>true</optional>`。
- 不依赖 `cn.aifei:aifei-cache` 构件：`internal.CacheValidator` 的校验方法已内联为本项目源码，其判定规则与异常消息属**冻结契约**，改动时须先在测试中更新消息断言。**以源码为准**：当前 12 个（2 个布尔判定 `isValid*` + 10 个 `require*`，含命名空间校验与 `requireExpectedValue`）。

### 结构

- 公共 API 面固定为 6 个类型：`Cache` / `Counter` / `CacheKit` / `CounterKit` / `CachePlugin` / `CacheKeyMatchType`；新增公共类型必须先过设计决策。其余代码落在 `internal`（非承诺 API）、`caffeine`、`redis` 三个子包；`internal` 恰为 8 件：`AbstractCache`、`AbstractCounter`、`CacheConfig`、`CacheManager`、`CacheProviders`、`CacheValidator`、`NullValue`、`SingleFlight`。
- `Cache` 实现类共用 `internal.AbstractCache`，`Counter` 实现类共用 `internal.AbstractCounter`：**可承载 final 模板方法与 `protected` 钩子，不得存储读写**；两类都不得再引入其它跨实现基类或抽象父类，不得暴露 Caffeine、Jedis、Fury 等实现类型。钩子为 `doPut` / `doPutIfAbsent` / `doExpire` / `doCasRemove` / `doCasExpire` / `collectKeys` / `updateCounter`，属非承诺 API，入参已完成校验（写路径的存储值已转换），实现类不得重复校验或改写校验顺序。装配侧允许有一个抽象父类 `internal.CacheProviders.Assembler`：只承载通用配置装配，必须无状态，不得被 `Cache` / `Counter` 的实现类继承。
- `CacheKit` / `CounterKit` 镜像 `Cache` / `Counter` 的**全部业务方法**（`namespace()` / `supportsCas()` 除外）：`Duration` 与 `int ttlSeconds` 双重重载、省略 TTL 的写重载，以及 `exists` / `remove` / `removeIfEquals` / `expireIfEquals` / `getTtl` / `cacheNames()` / `counterNames()` / `ttl()` / `cacheNull()` / `clear()`；`namespace()` / `supportsCas()` 是「实例是什么」的自述，刻意不镜像，门面完整性（含「不得补齐」的反向用例）由 `FacadeMirrorTest` 钉住。镜像方法标注「兼容保留，不推荐新代码使用」，不得加 `@Deprecated`。

### 契约

- `CaffeineCache` / `RedisCache`、`CaffeineCounter` / `RedisCounter` 必须遵循**共同的契约底线**（公共类型、关键行为与异常分类保持一致）；未经设计决策，不得自行确定空值语义、过期语义、序列化格式、异常类型或 key 规则。
- **名字与命名空间的合法性判定只在 `internal.CacheValidator` 一处**，实现类不得复制规则、不得改写异常类型或消息；**TTL 的上下限判定只在 `CacheValidator.requireTtl`**，实现类不得自行判范围、不得截断。规则本体与取值范围见 `README.md` 的「规则速查」，设计理由见 `docs/design.md` 附 B。
- 以下都属**数据格式**，发布后不得更改：哨兵类型 `internal.NullValue` 的包名与枚举名、`internal.CacheConfig` 的 `COUNTER_KEY_PREFIX` / `CACHE_NAMES_NAME` / `COUNTER_NAMES_NAME`、物理 key 格式、`FuryRedisValueCodec` 的 5 个 builder 参数（含 `requireClassRegistration(false)`）。不得把 `requireClassRegistration` 改成 `true` —— 实测会改变写入字节格式，破坏存量数据与滚动升级期的混合读取。
- 配置解析与校验一律在 `CachePlugin.start()` 内完成：构造函数只保留 `Prop` 引用，不解析、不校验、不创建实例。
- **校验顺序只在基类**：`put` / `putIfAbsent` / `expire` 为 `cacheName` → `key` → `ttl`（随后完成空值转换，转换结果为 `null` 时 `put` 直接返回、`putIfAbsent` 返回 `false`）；两个 CAS 方法为 `cacheName` → `key` → `expectedValue` → `ttl` → 能力检查；`keys` 为 `cacheName` → `offset` → `limit` → `matchType`；Counter 四入口为 `counterName` → `key` → `step` → `ttl`。顺序由 `AbstractCache` / `AbstractCounter` 的 final 模板方法单点实施，实现类不得复制或调整。**唯一名经 `CacheProviders.Instance` 传递**：由装配期 `provider.build(...)` 返回，`CacheManager.register(instanceName, instance)` 按「唯一名 + `namespace`」判重；`Cache` 接口不暴露唯一名，运行期不做 `instanceof` 能力判定。
- **条件操作（1.1.0）**：`removeIfEquals` / `expireIfEquals` 必须是「一次原子操作」，jedis 侧为单条 Lua 脚本；比较对象是**存储原始字节**，`expectedValue` 经本实例 codec 序列化后与 `GET` 结果比较，不在比较前解码。`eval` **只能用二进制重载** `eval(byte[], List<byte[]>, List<byte[]>)` —— 脚本、key、期望值全部按字节传递，禁止 `eval(String, List<String>, List<String>)`、禁止任何 `String` 中转（Fury 字节含非 UTF-8 序列与 `\u0000`，字符串往返后比较恒不相等，锁释放会永久失效）。不得把存储故障吞成 `false`；不支持的后端抛 `UnsupportedOperationException`，且**参数校验先于能力检查**。`supportsCas()` 是无 I/O 的纯能力声明（`jedis` 恒 `true`、`caffeine` 恒 `false`），不得探测连通性。`false` 与存储故障的语义见 `README.md` 的「规则速查」。

### 唯一定义点（每类规则只有一处）

- **接口参数校验**（缓存名 / 计数名 / 键 / TTL / 步长 / 值）与命名空间校验：`internal.CacheValidator`。校验规则不得在实现类里复制。
- **配置域与框架级常量**（配置键名、配置项校验、实例名与 `cache.names`、通用字段解析、键空间保留名与保留前缀）：`internal.CacheConfig`。
- **jedis 配置项表与读取**：`redis.RedisConfig` 的 `JEDIS_KEY_SEGMENT` + `jedisKey(prefix, relativeKey)` + 私有静态配置项表（相对键 → 语法解析与范围校验 → 写入字段，声明顺序即读取顺序），由 `RedisConfig.read(prop, prefix)` 逐项读取；跨字段的连接池上下限由 `requirePoolBounds(prefix)` 校验。读取侧与报错侧都必须走 `jedisKey`，不得手写 `"jedis"` 字面量；caffeine 的键分段随其 provider 一处书写。**Jedis 客户端配置的派生**：`RedisConfig.createClientConfig()`（显式项覆盖 URI 的唯一落点，含 `resp3` 的 true / false 两向）。
- **缓存物理 key 拼装与哨兵编解码**：`internal.AbstractCache`；**计数物理 key 拼装**：`internal.AbstractCounter`。两者都**不经公共接口暴露**：`Cache` / `Counter` 不声明任何 `static` 方法，也不声明任何常量。计数物理 key 格式属数据格式（`namespace:COUNTER:counterName:key`，保留前缀常量是 `CacheConfig.COUNTER_KEY_PREFIX`）；但**计数名称集合（`counterNames()`）的登记与 `clear(counterName)` 的遍历没有跨实现定义点** —— 两后端的存储载体不同，一律留在实现类，不得下沉到 `AbstractCounter`。
- **启动期排他判定的唯一名**：装配期由 provider 写入 `CacheProviders.Instance`（jedis 取 `redis.RedisConfig#uniqueName()`，进程内后端传 `null` 表示不参与），`CacheManager.register` 据此按「唯一名 + `namespace`」判重，冲突抛 `IllegalArgumentException`；不得把判据简化成只看 `namespace` 或 `type`，也不得恢复独立的能力接口。
- **Fury 反序列化白名单**：唯一定义点在 `redis.FuryRedisValueCodec`，拒绝项先于放行项判定，框架自身类型（哨兵 `NullValue`）与**数组维度**在类内登记，业务类型由根级 `cache.jedis.allowedPackages` 声明。数组只放行**维度**、不放开**元素**：元素类仍逐个走白名单，不得为「修数组」而放宽拒绝项，也不得让数组形态绕过元素判定。
- **后端扩展点**：`internal.CacheProviders`（纯静态工具类，私有构造，**不得有名为 `register` 的方法**），含 `Provider` / `CounterSource` / `Assembler` / `Instance` 四个嵌套类型，是装配侧的唯一入口。新增后端 = 新增 provider 实现 + 在 `CacheProviders` 静态初始化里登记一行，不得回头改 `CachePlugin` 的装配逻辑；类型白名单由 `CacheProviders.supportedTypes()` 派生。`CachePlugin` 不持有 provider 字段。
- **回源单飞的登记与「回源 + 回写」**：`internal.SingleFlight`，登记键取自 `AbstractCache.physicalKey`；实现类不得自行维护在途状态或复制该流程。**`keys` 的筛选、排序与分页**：`internal.AbstractCache` 的私有 `page` / `matches`（按业务 key 匹配、字典序排序、offset/limit 分页），经 final 模板方法 `keys` 调用；两后端只实现 `collectKeys` 钩子，不得各自复制。
- **条件操作的期望值字节装配**：`RedisCache` 内的包私有装配方法（返回 `byte[]`，两处 CAS 共用）是唯一定义点，不得在方法体内再写一份序列化或经字符串转换；2 条 Lua 脚本常量分别留在 `RedisCache` 内（`private static final String`），不抽公共常量类。
- **`redis` 包内的 glob 转义、UTF-8 字节转换与 SCAN 分页遍历**：`redis.RedisKeys`（包内可见，不进入公共 API 面；`scan` / `unlink` 收口全部 SCAN 循环，`SCAN_COUNT = 1000` 只在其中定义），两个实现类不得各自声明；**计数值文本的解析**：`RedisCounter` 内包内可见的 `parseCounterValue`（`+` 前缀不接受，Redis 自身的整数语法也不接受它）。**Caffeine 的过期策略**：`caffeine.CaffeineExpiry`（`Expiry<CaffeineCacheKey, Object>`，缓存与计数共用一份），不得再按「缓存一份、计数一份」各写一遍。
- **实现类的公共构造面**：只有配置对象构造，其余构造器包内可见；清单见 `docs/design.md` 的「实现类的可构造面」。
- **`Provider` 实现必须无状态**：不得声明实例字段保存解析结果，配置在 `build(instanceName, prefix, prop)` 内经 `buildConfig(cfg, prefix, prop)` 现读现用；配置对象是本实例的瞬时对象，不得存进 provider 字段、不得跨阶段传递。装配共用逻辑走 `CacheProviders.Assembler#assembleConfig`；**缓存实例由各子类在自己的 `build` 内创建**并包成 `CacheProviders.Instance`，基类不提供实例创建钩子。

## 注释规范

- **语言与 javadoc**（`/** ... */`）：一律简体中文，保留英文原文的只有 `@param` / `@return` / `@throws` 等 javadoc 标签名、代码标识符、配置键名、异常消息。公共类型与公共成员必须书写 javadoc，并写全 `@param` / `@return` / `@throws`；`internal` 与包内可见成员在「非自明」时书写。公共面（根包 6 类型）不得出现 `internal` 包的行话（哨兵、物理 key、唯一名、回源单飞、唯一定义点等）。
- **公共 javadoc 从简**：成员只留「一行摘要 + 完整标签」，多段共用规则删除，改用 `@see` 指向 `README.md` 对应章节或 `docs/advanced.md`；每个 `@param` / `@return` / `@throws` 标签不删、只压缩描述。兼容保留的重载写明「兼容保留，不推荐新代码使用」，不得使用 `@Deprecated`。
- **区块分隔注释**（`// ─────────── 分组名 ───────────`）：只用于类内成员分组与「唯一定义点」标记，一句话说明这一组做什么，不描述实现过程。**单行注释**（`//`）：只在代码本身无法表达「为什么」时使用，紧贴相关语句，不复述下一行代码；不写行尾注释。
- **标注词** `【实现专用】` / `【数据格式】` 只用于 `internal` 包，公共面不得出现。**一致性**：注释必须与当前实现一致；细节说明的唯一定义点在各接口，转发层只写摘要并指向接口方法，不复述细节段落。**文件头版权块**：原创文件按「包名与版权」约束使用统一版权头，导入/复制文件保留原版权块；既有历史版权块不回溯改写。
- **公共说明外提、成员只留摘要**：命名与空白校验、TTL 范围、返回值、异常契约、`null` 语义、带 `loader` 的读取约束、名称集合语义等**跨方法共用**的说明，文档侧唯一定义点在 `README.md` 的「规则速查」；接口与实现类的成员 javadoc 只写方法摘要与自身差异点，`@throws` 只写异常类型、不展开触发条件，委托重载的异常说明由被委托的方法承载。新增公共成员时若引入新的通用规则，先补进该节，再在成员上引用。

## 工作流程

1. **读设计、改实现、补测试**：确认需求在 `docs/design.md` 中有依据（没有依据则先补决策）；实现满足接口契约与上述定义点，不越出「结构」一节划定的基类边界；新增或改变公共行为时同步更新测试。
2. **跑验证**：`mvn clean verify` 必须 0 failure / 0 error；Redis 相关改动额外跑 `-Dredis.integration=true -Dredis.uri=redis://127.0.0.1:6379/0`，开启后连不上必须失败。
3. **同步文档**：行为变化同步 `README.md`（用法 / 配置）与 `docs/design.md`（契约）；对外可见的版本变更在 `CHANGELOG.md` 追加条目。

## 验证

**命令一律在模块目录内执行**（字节码与门禁用例依赖相对路径）：

```bat
cd aifei-cache
mvn clean verify                                                          :: 必须 0 failure / 0 error
mvn verify -Dredis.integration=true -Dredis.uri=redis://127.0.0.1:6379/0  :: Redis 集成用例，开启后连不上必须失败
```

发布前**必须实际执行第二条**：条件操作的误删防止、误续期防止、字节匹配只在真实 Redis 上验证，默认构建不覆盖。接入 CI 时该 job 必须自行起 Redis 实例；仓库内未配置 CI 时，由本文件的提交前检查清单与发布流程承载。

## 文档维护

- 术语必须一致：实例名 / 缓存名 / 命名空间 / 物理 key / 主缓存 `__MAIN__` / 扩展实例 / 哨兵值；交叉引用使用相对路径或章节标题，不用易失效的裸章节号。公共行为或测试结构变化时同步 `docs/testing.md`（分层清单、用例数基线、集成开关）；条款须区分**冻结契约**（已发布、不得变更）与**可自主演进**两类，并在注释或文档中标注清楚。

## 批量改写与脚本约定

- 批量改写一律用**一次性脚本**：整文件读入内存 → 逐处断言命中次数 → 全部通过才单次写回。**不得对同一文件并发多次编辑**（后写覆盖先写，工具仍逐个报成功）。
- 优先用 Python；脚本与中间产物放临时目录，不要把中间稿留在仓库里，构建日志不得重定向进 `target/`。**保持文件原有行尾**：工作区文本文件为 CRLF（`core.autocrlf=true`），脚本按字节读写，不得把它归一成 LF。
- 在 PowerShell 下：脚本正文只用 ASCII（无 BOM 的 `.ps1` 按 GBK 解码，中文会乱码并吞掉换行），且 `-D` 形式的 Maven 参数要整体加引号，否则会在冒号处被切断。

## 提交前检查清单

- [ ] `mvn clean verify` 通过（0 failure / 0 error）；`src/main` 内无 `@Deprecated`。
- [ ] 涉及公共行为的改动已同步 `docs/design.md` 与 `README.md`，并在 `CHANGELOG.md` 记录版本变更；新增/变更行为有测试覆盖。
- [ ] 校验规则仍只有 `internal.CacheValidator` 一个定义点，实现类未复制规则；写路径 / CAS / `keys` / Counter 四入口的校验顺序只在基类 final 模板方法里。
- [ ] 条件操作仍走二进制 `eval`，期望值字节只有一个装配点，未出现 `String` 中转；`supportsCas()` 与两个 CAS 方法行为一致。
- [ ] 回源单飞的登记与「回源 + 回写」仍只在 `internal.SingleFlight`，`keys` 的筛选、排序、分页仍只在 `AbstractCache`；新增后端只动了 provider + 注册一行，provider 仍无实例字段，`CacheProviders` 无 `register` 方法。
- [ ] `Cache` / `Counter` 实现类仍只共用 `internal.AbstractCache` / `internal.AbstractCounter`，未新增跨实现基类或抽象父类，钩子只实现不复制校验，未暴露实现类型，未破坏 Java 8 兼容与 `optional` 隔离。
- [ ] `internal` 包文件数仍为 8，未出现已并入 `CacheProviders` / `AbstractCache` 的旧类型名；`RedisConfig` 仍为配置项表 + `read(prop, prefix)`，未恢复 32 个键 setter 与 `allowedPackages(List)` / `configKey(String)` / `requirePoolBounds()` 及已删除的 `optionalText` / `optionalBoolean` / `optionalInt`，`CacheConfig` 未恢复 `prefix` / `configKey` / `configInvalidAt`。
- [ ] 新增/改动的注释符合「注释规范」：公共面无 `internal` 行话，公共 javadoc 只留摘要 + 标签并 `@see` 外提，转发层未复述接口细节，跨方法共用的说明只在 `README.md`「规则速查」一处、成员上未重复。
- [ ] 发布前已用真实 Redis 跑通 `mvn verify -Dredis.integration=true -Dredis.uri=...`（连不上必须失败，不得跳过）。
- [ ] `git status` 无「已暂存但工作区已删」（`AD`）的残留；`pom.xml` 未被无意改动，`CHANGELOG.md` 只含本次变更记录；当日工作日志已追加到仓库根的协作记忆目录。
- [ ] 实现类公共构造面未扩张（只有配置对象构造，`FacadeMirrorTest` 通过）；`redis` 包内 glob 转义、字节转换与 SCAN 分页遍历仍只有 `RedisKeys` 一处。

## 极简约束

- 公共面固定 6 个类型与 `Cache` / `Counter` 既定方法集，命名、TTL 范围、条件操作校验顺序、异常消息等规则只在 `internal` 唯一定义点维护；不得新增公共类型、配置键或公共方法，确有需要先更新 `docs/design.md` 设计决策，`caffeine` / `jedis` 两端不得复制或改写规则。
- 后端能力差异只能用 `supportsCas()` 声明，不得以隐式降级、空实现或吞异常抹平；参数校验先于能力检查的口径不得改变。保持主流程扁平与异常直抛，不新增无需求抽象、线程池、缓存层或配置开关；交付前按 `docs/极简设计准则.md` 第四章对照 diff 复核，清理本次变更废弃的代码并同步 `README.md` / `docs/design.md` / `docs/testing.md`。
