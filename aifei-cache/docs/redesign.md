# aifei-cache 重设计提案（从 0 开始的极简重设计）

> **定位声明**：本文是针对 `aifei-cache` 的**重设计提案**，不是当前实现契约。当前契约仍以 [README.md](../README.md)、[docs/design.md](design.md)、[AGENTS.md](../AGENTS.md) 为准；本提案获批后，再按第七节同步源码、测试与文档。**本次仅新增本文档，未改动任何现有代码、pom、配置、测试与文档。**
>
> 基线：`io.github.gollyhu:aifei-cache:1.2.0-SNAPSHOT`（已发布 1.1.0）；主源码 33 文件 / 5,206 行；测试 22 文件 / 196 用例 / 5,348 行；文档 5 份 / 1,306 行；Java 8；可选依赖 Caffeine 2.9.3 / Jedis 8.0.1 / Fury 0.10.3。
>
> 所有「现有」数字均为对 `aifei-cache/src` 与 5 份文档的实测统计；标「估算」的为推算值。

---

## 一、目标、用户拍板与硬约束

**目标**：回答两个问题——① 如果今天从 0 设计 `aifei-cache`，它应该长什么样；② 在「公共 API 必须兼容」的前提下，能改到什么程度、比现有省在哪、代价是什么。

**用户拍板（本次已确认，不得改）**：

| # | 拍板 |
| --- | --- |
| 1 | 交付物 = 只出「重设计方案 + 与现有的对比」，不写实现、不写测试、不改 pom / 版本 |
| 2 | 出两档：档 A「能力不变、API 兼容，只重做表达」；档 B「最小可用集」；每档说清「砍了什么 / 换来了什么」 |
| 3 | **公共 API 兼容**：6 个公共类型与全部方法签名**只加、不改、不删** |

**由此导出的硬约束**：

- 公共面 6 类型 / 89 个方法签名冻结；`CacheValidator` 的校验规则与异常消息、物理 key 格式、`NullValue` 的包名与枚举名、Fury 编解码参数均不动（属冻结契约与数据格式）。
- Java 8；Caffeine / Jedis / Fury 保持 `<optional>true</optional>`；不增后端、不升依赖、不改版本号。
- 档 A 的可观察行为**零变化**；档 B 的语义裁剪必须单列版本口径（见 §7.3）。

---

## 二、现有的复杂度账

| 项 | 实测值 | 说明 |
| --- | --- | --- |
| 主源码 | 33 文件 / 5,206 行 | 公共面 6 类 1,170（22%）｜`internal` 13 件 1,549（30%）｜`caffeine` 7 件 822｜`redis` 7 件 1,665 |
| 公共类型 / 方法 | 6 类型 / 89 方法 | `Cache` 26（16 抽象 + 10 default）、`Counter` 18（10 + 8）、`CacheKit` 26（2 `use` + 24 镜像）、`CounterKit` 19（2 + 17 镜像）；镜像共 41 个、406 行 |
| TTL 形态占接口方法 | 24 / 44（55%） | `Cache` 的 put / putIfAbsent / expire / get+loader 各 3 形态合计 12；`Counter` 4 动词 × 3 形态合计 12；三形态 = Duration / int 秒 / 省略 |
| 公共面 javadoc 占比 | 约 80%（估算） | `Cache.java` 357 行，实际代码约 60 行 |
| 配置键 | 主缓存 38 键；扩展实例每实例 36 键 | 通用 5（type / ttlMillis / cacheNull / namespace / names）+ caffeine 1 + jedis 32（31 个可加 `cache.{name}.` 前缀 + 根级 allowedPackages）；README 配置表 41 行 |
| 最大单文件 | `RedisConfig` 683 行｜`CacheConfig` 590｜`RedisCache` 408 | caffeine + redis 两包 2,487 行中约 1,378 行（55%）服务于配置透传 |
| 测试 | 22 文件 / 196 用例 / 5,348 行 | 19 个测试类；默认跑 171 例，Redis 集成 25 例默认跳过 |
| 文档 | 5 份 / 1,306 行 | README 534、design 460、testing 117、AGENTS 124、CHANGELOG 71 |
| 规则口径 | README 规则 57 条 + 配置表 41 行；design 表 81 行（附 B 已接受限制 31 条）；AGENTS 硬约束 + 唯一定义点 41 条 | 改一条规则需同步 README / design / AGENTS / javadoc / 测试 5 处 |
| 固化结构的门禁 | `FacadeMirrorTest` 9 用例、`SentinelDefinitionPointTest` 2、`ClassFileVersionTest` 1 | 公共面 6 类型、41 镜像、哨兵 FQN 均由测试钉死 |

### 根因诊断

| # | 诊断 | 证据 |
| --- | --- | --- |
| R1 | **用重载替模型还债**：没有「TTL 值 + 实例默认」这一处概念，而是用三套参数形态展开，再被门面逐一镜像 | 24/44 个接口方法是同一语义的形状变体；重载删不得（兼容），只能逐个解释，规则数随形态数平方增长 |
| R2 | **规则只能挂在文档上**：接口不放常量 / static（自设禁令）、没有参数对象，每项能力自带校验顺序、异常类型与返回值矩阵 | 类型系统承载不了 → 靠 README 57 条 + 每方法 javadoc + 196 条测试三处并行真相 |
| R3 | **门面镜像把「两种取用」变成「两套 API」**：41 个静态镜像复制了主缓存的每个重载 | 占公共方法 46%（41/89），各带一份 javadoc、一份门禁、一份测试 |
| R4 | **配置透传而非建模**：Jedis 连接池 / 超时 / 空闲扫描 / JMX 31 个键 1:1 平铺成本库配置模型 | 撑起 683 行 `RedisConfig` 与 41 行配置表；缓存自己的概念只有 5 个键 |
| R5 | **internal 按「职责名词」切，不按变化原因切** | 13 个文件里 8 个不足 60 行（17–58 行）；装配一个关注点占 5 个文件（`CacheProvider` / `CacheProviderManager` / `AbstractCacheProvider` / `CounterFactory` / `UniqueNameAware`，共 178 行） |

### 判断题：公共 API 冻结后，「从 0 重设计」还剩多少空间？

冻结的是：6 个类型、89 个方法签名、44 个接口方法、异常消息、物理 key 与 Fury 字节、哨兵 FQN、38+ 配置键的读取与校验。
**能改的只有四层**：① `internal` 13 件与边界（1,549 行）；② 两个实现族内部的重复结构（约 1,286 行）；③ 公共面的 javadoc 与「主推什么」的叙事（1,170 行中约 80% 是文档）；④ 5 份文档（1,306 行）与配置主推集合。

**天花板**：公共方法数 89、类型数 6 一个都减不了；核心动词只有约 16 个（`Cache` 12 + `Counter` 6 类语义），其余 70 多个都是形态、镜像与自述。所以：

- 档 A 的真实收益上限 ≈ 源码 −15~19%、README −48%、`internal` 文件 −38%、主推配置键 38 → 8、新手必读 −72%；
- **档 A 不能宣称「简化了 API」，只能宣称「让被冻结的 API 更好懂、改一条规则少改两处」**；
- 真正能砍语义的只有档 B，且必须付行为变化与版本口径的代价（§7.3）。

---

## 三、档 A：能力不变、公共 API 兼容，只重做表达

### 3.1 概念模型（术语收敛）

主推 5 个词 + 2 个开关：**实例**（一个 `Cache` 及其派生的 `Counter`）、**名字**（缓存名 = 计数名）、**键**、**命名空间**、**TTL**；开关：`cacheNull`、**能力**（CAS 是否可用）。
「实例名 / `__MAIN__` / 主缓存 / 扩展实例」收敛为一句话：**默认实例用 `@Inject`，具名实例用 `CacheKit.use(name)`**，`__MAIN__` 不再作为概念出现。
退居「进阶」的词：物理 key、哨兵 / 否定结果、唯一名、名称集合、回源单飞、白名单（能力全留，只搬出主叙事）。

主推用法（`Duration` 优先；省略 TTL 只在「用实例默认」是业务意图时用）：

```java
@Inject Cache cache;
@Inject Counter counter;

cache.put("user", id, user, Duration.ofMinutes(30));          // 显式 TTL：首选
User u = cache.get("user", id);
User p = cache.get("profile", id, () -> repo.load(id));       // 省略 TTL = 用实例默认
cache.put("sms-code", phone, code, 300);                      // int 秒：仅整秒简写
long n = counter.increase("api-hit", userId, 1, 60);          // 固定窗口
counter.increaseAndRefreshTtl("login-fail", userId, 1, 900);  // 闲置过期
```

### 3.2 接口与门面：不改签名，如何减轻

- **加 0、改 0、删 0**：本轮不新增公共方法 / 类型 / 配置键；「只能加」不等于「应该加」。
- **主推收窄**：每个接口给一张「主推 6–8 个方法」表（`Cache`：get / put / putIfAbsent / remove / expire / getTtl / exists / 带 loader 的 get；`Counter`：get / increase / increaseAndRefreshTtl / decrease / remove / clear），其余 30 多个方法只出现在一张「形态与进阶」折叠表；javadoc 从「每方法一段规则」压成「1 行摘要 + `@see` 指向 README 单点」，公共面估 1,170 → ~900 行。
- **`CacheKit` / `CounterKit` 镜像 406 行：留壳、不主推、不删**。41 个镜像签名冻结删不得；可做三件事：① 从全部示例与主推表移除，只主推 `CacheKit.use(name)` / `CounterKit.use(name)` 4 个方法；② javadoc 压成一行 + `@see`，406 → 估 ~280 行；③ **不加 `@Deprecated`**（不制造编译告警），用 javadoc「兼容保留，不推荐新代码」。
- 10 个 `Cache` default、8 个 `Counter` default 全留；`keys` 两个重载与 4 个 `CacheKeyMatchType` 归入进阶。

### 3.3 `internal` 13 件 → 8 件

| 件 | 行 | 处置 | 理由 |
| --- | --- | --- | --- |
| `CacheValidator` | 177 | 留 | 12 个方法属冻结契约，参数合法性单点不能动 |
| `CacheConfig` | 590 | 留 | 配置域唯一来源；只做注释与分段整理 |
| `AbstractCache` | 120 | 留 + 扩 | 收进 `keys` 分页与入口校验（两实现都已继承它，且非存储读写） |
| `AbstractCounter` | 74 | 留 + 扩 | 收进 4 个增减入口的模板方法与校验顺序 |
| `CacheManager` | 184 | 留 | 注册表与取用入口；排他判据改由装配期传入（见下行） |
| `SingleFlight` | 143 | 留 | 持全局在途状态与并发契约，并入基类会变杂物袋 |
| `KeyPaging` | 66 | 并入 `AbstractCache` | 纯函数，仅两实现使用，「筛选 → 排序 → 分页」单点不变 |
| `NullValue` | 17 | 留 | 包级私有枚举、FQN 是冻结数据格式，必须是独立文件 |
| `CounterFactory` | 20 | 并入新 `CacheProviders` | 「由 Cache 派生 Counter」与 provider 同属装配关注点 |
| `UniqueNameAware` | 29 | **删**（改走装配期） | 唯一名本就是装配期信息：`Provider.build` 直接返回 `(Cache, backingId)`，注册期不再 `instanceof` |
| `CacheProvider` | 26 | 并入 `CacheProviders` | 静态注册表 + 嵌套 `Provider` + 嵌套 `Assembler` 共处一文件 |
| `AbstractCacheProvider` | 45 | 并入 `CacheProviders` | 仅 15 行 `assembleConfig`，作为嵌套静态基类 |
| `CacheProviderManager` | 58 | 并入 `CacheProviders` | 静态注册表与 `supportedTypes()`，行为不变 |

结果：13 件 1,549 行 → 8 件（Validator、Config、AbstractCache、AbstractCounter、Manager、SingleFlight、NullValue、CacheProviders），估 1,300–1,400 行。

### 3.4 配置：主推 8 键，旧键全兼容

| 主推键（8） | 作用 |
| --- | --- |
| `cache.type` | 后端：`jedis` \| `caffeine`（必填） |
| `cache.namespace` | 隔离前缀 |
| `cache.ttlMillis` | 实例默认 TTL |
| `cache.cacheNull` | 是否缓存 `null` 否定结果 |
| `cache.jedis.uri` | Redis 连接，一键带 user / password / database（主推）；`host` / `port` 仍可读，有 `uri` 时仍被忽略（现状不变） |
| `cache.jedis.allowedPackages` | Fury 反序列化白名单（用到自定义值类型才写） |
| `cache.caffeine.maxSize` | 进程内条目上限 |
| `cache.names` | 具名实例名单 |

兼容策略：38 个主缓存键与每实例 36 键**一个不删、不改名、不改校验与报错**；30 个未主推键（host / port / user / password / database / ssl / resp3 / 6 项超时 / 连接池 12 项 / 空闲扫描 4 项 / JMX 3 项）整体移入 `docs/advanced.md` 一张表；旧键按原语义生效，不做「忽略旧键」逻辑。快速上手的配置从 5 行压到 4 行（type / namespace / ttlMillis / jedis.uri）。

### 3.5 实现类重复结构收敛

| 重复点 | 现状 | 收敛方式 |
| --- | --- | --- |
| Counter 四入口 | 两实现各写 4 个转发 + 校验顺序 | `AbstractCounter` 用 final 模板方法实现 4 入口（step → ttl 校验单点），子类只实现 `updateCounter(...)` |
| CAS 校验先于能力 | 两实现各自校验再分别抛 UOE / 跑 Lua | `AbstractCache` 用 final 实现两个 CAS（校验顺序单点），子类实现 `doCasRemove` / `doCasExpire`（Caffeine 抛 UOE） |
| `keys` 入口校验 + 分页 | 两实现各调 4 个校验 + `KeyPaging` | 校验与分页上收 `AbstractCache`，子类提供 `collectKeys(...)` |
| `cacheNames` / `counterNames` 登记 | 4 个实现各写 remember / forget | **不抽象**：载体不同（进程内集合 vs Redis `SADD`），只对齐命名与顺序 |
| `clear` 遍历 | 语义同、机制不同 | **不抽象**：差异已登记，抽象会把差异藏起来 |

> 注：`AbstractCache` / `AbstractCounter` 承载模板方法与现有 AGENTS「无行为元数据基类」的教条冲突，属需用户裁决项（§8 Q7）。

### 3.6 文档重构

| 文档 | 现在 | 档 A |
| --- | --- | --- |
| `README.md` | 534 行 | ~280 行：上手 70 + 概念表 25 + 主推方法表 70 + 规则速查 55 + 主推 8 键 40 + 进阶链接 20；新手必读 ~150 行 |
| `docs/advanced.md` | 无 | 新增 ~180 行：多实例、cacheNull 详解、CAS、keys、单飞、名称集合、全量配置键表 |
| `docs/design.md` | 460 行 | ~330 行：删与 README 重复的行为描述，保留决策 / 契约 / 跨实现差异 / 附 B |
| `AGENTS.md` / `docs/testing.md` | 124 / 117 | ~90 / ~95（规则随 internal 合并而收口）；`CHANGELOG.md` 不变 |
| 合计 | 1,306 行 | 约 1,020 行（另 advanced 180 行）；**必读量 534 → ~150 行（−72%）** |

### 3.7 省在哪 / 砍了什么、换来什么

| 省在哪 | 现有 | 档 A（估算） | 幅度（估算） |
| --- | --- | --- | --- |
| 主源码总行 | 5,206 | 4,200–4,500 | −14~19% |
| internal 文件 / 行 | 13 / 1,549 | 8 / 1,300–1,400 | −38% / −10~16% |
| caffeine + redis 包 | 2,487 | 2,150–2,250 | −10~14% |
| 公共面 6 类 | 1,170 | ~900 | −23% |
| 主推配置键 | 38 | 8 | −79% |
| 主推公共方法（第一屏） | 约 44 | 约 14 | −68% |
| 新手必读文档 | 534 | ~150 | −72% |

**砍了什么**：重复叙述、装配层 5 个文件、基类与实现间重复的校验顺序、37 个键的主推地位。
**换来了什么**：上手必读减 7 成、改一条规则从 5 处落到 3 处、`internal` 少 5 个文件。
**没砍**：任何能力、任何签名、任何行为、任何配置键、任何存储格式。

---

## 四、档 B：砍到最小可用集

### 4.1 主叙事能力集

保留为主线：C1 读删存、C2/C3（Duration + 省略 TTL）、C4 loader get、C6 cacheNull、C11 计数器、C12 清理、C14 双后端、C15 白名单、C17 一致性契约。
边界化（保留签名、移出主叙事）：C9 多实例、C13 全量配置键、C16 镜像、C10 排他校验。
不做：C5 单飞、C7 CAS、C8 keys 分页、C3 的 int 秒重载（仅标注不推荐）。

```java
// app-config.txt：4 行核心 + 1 行白名单
cache.type = jedis
cache.namespace = order
cache.ttlMillis = 300000
cache.jedis.uri = redis://:secret@10.0.0.8:6379/0
cache.jedis.allowedPackages = com.example.order.model

plugins.add(new CachePlugin(PropKit.use("app-config.txt")));

@Inject Cache cache;
@Inject Counter counter;

User user = cache.get("user", id, () -> repo.load(id));          // 未命中即回源，TTL 用实例默认
cache.put("user", id, user);
if (!cache.putIfAbsent("sms-lock", phone, "1", 60)) throw new TooManyRequestsException();
long hits = counter.increase("api-hit", userId, 1);               // 固定窗口，默认 TTL
cache.remove("user", id);
```

### 4.2 逐项处置（对应能力编号）

| C | 能力 | 处置 | 砍了什么 | 换来了什么 | 风险 |
| --- | --- | --- | --- | --- | --- |
| C5 | 同 JVM 回源单飞 | ③′ 语义弱化（需确认） | `SingleFlight` 143 行、`SingleFlightTest` 438 行 / 6 用例、README 7 条规则与 loader 嵌套禁令 | 去掉一个并发概念，loader get 变成 6 行直白流程 | 中：热点 key 到期并发放大回源，需压测 |
| C7 | 条件操作 CAS | ③ 显式拒绝（需确认） | `RedisCache` 两条 Lua + 字节装配 + `evalCas`（约 90 行）、`RedisCacheCasTest` 175 行、集成 CAS 用例（估 8 项）、README 条件操作整节 + 异常表 4 行 | 去掉「字节比较」整套最难懂、只能连真 Redis 验证的契约；发布门禁可简化 | 高：租约 / 锁类用法失效（如依赖 `aifei-lock` 需同步确认） |
| C8 | keys 分页 + 4 匹配 | ③ 显式拒绝（需确认） | 两个 `keys` 重载抛 UOE；删 `KeyPaging` 66 行、两实现 `keys` / glob 下推（约 120 行）、3 个参数校验、估 12–15 用例 | 去掉 Redis `SCAN` 成本、弱一致快照、排序可复现等一整套边界说明 | 中：运维页 / 巡检脚本运行时 UOE |
| C10 | 排他细则 | ① 保留不主推 | 不删代码：保留「同 Redis + 同 namespace 即启动失败」约 30 行判定 | 文档 −30 行；不丢唯一防覆盖保障 | 低 |
| C16 | Kit 镜像 41 个 | ② 标注不推荐 | 不改行为；javadoc 标「兼容保留，不推荐」 | 新代码心智统一为 `@Inject` / `use(name)` | 低 |
| C3 | int 秒重载 8 个 | ② 标注不推荐 | 不改行为（default 各 1 行，删不掉） | 主叙事只讲 Duration | 低 |
| C9 | 多实例 | ① 保留不主推 | 机制全留（`cache.names` + `use(name)` + 排他），README 主流程只讲单实例 | 主流程少 3 个概念（实例名、扩展实例、`__MAIN__`） | 低 |
| C13 | 配置 | ① 兼容 | 38+ 键全读不改；主叙事只列 4–5 键 | 主推键 38 → 5 | 低 |
| C12 | 名称集合 | ① 保留，`*Names` 移进阶 | 无代码变化 | — | 低 |

**被砍能力调用时的实际表现**：签名全部在、编译全通过。`get(name, key, ttl, loader)` 仍返回正确结果，只是并发 N 次未命中会调 N 次 loader；`removeIfEquals` / `expireIfEquals` 抛 `UnsupportedOperationException`，`supportsCas()` 恒 `false`（jedis 也是）；两个 `keys` 重载抛 `UnsupportedOperationException`；`CacheKeyMatchType` 仍在但无方法消费；其余照旧。

### 4.3 规模（估算）

主源码 5,206 → 3,700–3,900 行（−25~29%）；`internal` 8 → 7 件（`CacheValidator` 12 → 9 方法，无 `SingleFlight` / `KeyPaging`）；公共面 ~900 行，方法与类型数不变；测试 5,348 行 / 196 例 → 3,700–4,000 行 / 150–165 例；README ~180 行，主必读 ~70 行。

---

## 五、逐维对比

| 维度 | 现有 | 档 A | 档 B |
| --- | --- | --- | --- |
| 概念数（主叙事必知术语） | 12（实例 / 实例名 / 主缓存 / 扩展实例 / 名字 / 键 / 命名空间 / TTL / cacheNull / 哨兵 / 能力 / 单飞） | 7（实例、名字、键、命名空间、TTL + cacheNull、白名单） | 5（类型、命名空间、TTL、名字、键） |
| 公共类型数 | 6 | 6（冻结） | 6（冻结） |
| 公共方法数 | 89（接口 44 + 门面 45） | 89 | 89 |
| 主推方法数（第一屏） | ~44 | ~14 | ~12 |
| Kit 镜像 | 41 个 / 406 行，与 `@Inject` 并列主推 | 41 个保留、~280 行，降为「兼容保留」不主推 | 同 A，javadoc 标「不推荐」 |
| 配置键（主推 / 兼容） | 38 主推 / 0 区分 | 8 / 30 | 5 / 33 |
| internal 件数 | 13 | 8 | 7 |
| 源码量级（估） | 5,206 | 4,200–4,500（−14~19%） | 3,700–3,900（−25~29%） |
| 测试量级（估） | 5,348 行 / 196 例 | ~5,000 行 / ~190 例 | 3,700–4,000 行 / 150–165 例 |
| 必读文档量 | 5 份 1,306 行；新手必读 534 | 5 份 + advanced；新手必读 ~150 | 5 份；主必读 ~70 |
| 必记规则数（估） | README 57 + 配置 41 + 附 B 31 | 主必读 ~25 + 进阶 ~45 + 附 B ~28 | 主必读 ~15 + 附 B ~20 |
| 能力归属 | C1–C17 全在主叙事 | C1–C17 全在主叙事（C9 / C10 / C13 / C16 移进阶） | 主：C1–C4、C6、C11、C12、C14、C15、C17；边界：C9、C10、C13、C16；不做：C5、C7、C8、C3 int 重载 |
| 旧代码迁移成本 | — | 0（编译、行为全不变） | 0 编译成本；需排查 3 处行为（loader 并发、CAS、keys），估 1–3 人日 |
| 旧配置迁移成本 | — | 0 | 0 |
| 风险 | 已锁基线、测试厚；维护与阅读成本高 | 低：只动 internal 与文档；门禁 / 用例全留 | 中高：3 处运行时行为变化；与 1.1.0 基线锁冲突，需版本决策 |

---

## 六、关键设计决策

| # | 决策 | 备选 | 不选备选的理由 | 代价 |
| --- | --- | --- | --- | --- |
| D1 | 两档都**不加**公共方法 / 类型 / 配置键 | 加 `Ttl` 值对象或 `CacheOptions` 收敛重载 | 只能加不能改，加了只会让 89 变成 92，且旧重载仍在，反而多一套概念 | 旧重载的文档负担永久保留 |
| D2 | Kit 镜像**保留 + javadoc 标注不推荐**，不加 `@Deprecated` | 删镜像（破坏 41 签名）／加 `@Deprecated` | 删则破 API；`@Deprecated` 给存量用户制造编译告警 | 406 行壳、`FacadeMirrorTest` 与 41 个镜像 javadoc 仍在 |
| D3 | 删 `UniqueNameAware`，唯一名作为装配期返回值 | 保留能力接口 | 唯一名是装配期信息，运行时 `instanceof` 只是为了把它带进 `CacheManager` | `CacheManager.register` 与 provider 返回类型变（internal 非承诺）；需一个内部结果对象 |
| D4 | `AbstractCache` / `AbstractCounter` 收模板方法（4 个增减入口、2 个 CAS、`keys` 校验） | 维持「无行为元数据基类」教条 | 维持教条就要在两实现里各写一遍校验顺序，「校验先于能力检查」有 2 份真相 | 与 AGENTS「无行为元数据基类」表述冲突，需改文档（Q7） |
| D5 | 配置主推 `cache.jedis.uri`，不主推 host + port | 主推 `host` + `port`（更直观） | 一键覆盖凭据 / 库号，主推键少 4 个，达到 ≤10 阈值 | URI 写错时排错不如分列直观 |
| D6 | 档 B 对 C5 / C7 / C8 选 ③（显式拒绝 / 弱化） | 选 ①（保留可用不主推） | 选 ① 一行代码都省不下，档 B 退化成「档 A + 文档更少」 | 行为变化 + 版本口径问题（Q6） |
| D7 | 档 B 对 C10 反而保留 | 按 PRD 一并砍 | 只 30 行校验，砍掉后同名 namespace 静默互相覆盖，是负收益 | 文档多 30 行 |
| D8 | 定位：A 是表达重构，B 是能力裁剪，**默认推 A** | 直接上 B | A 零行为风险、不动存储格式、可独立落地；B 依赖 3 项用户确认与版本决策 | A 收益上限受冻结 API 限制 |

---

## 七、迁移与落地成本

| 项 | 档 A | 档 B |
| --- | --- | --- |
| 改动文件数 | 改：internal 6、impl 4、公共 6（仅 javadoc）、文档 5；新增 1（`CacheProviders`）；删 5（合并的 internal）；新增 1 文档 | 同 A + 删 2 internal（`SingleFlight`、`KeyPaging` 已于 A 并入）、impl 4 组方法删除、测试类 5 个改写 / 删用例 |
| 任务数 / 工作量（估） | 约 10–12 个任务 / 4–6 人日 | 约 16–20 个任务 / 7–10 人日 |
| 必须同步的文档 | README、`docs/advanced.md`（新）、`docs/design.md`、`AGENTS.md`、`docs/testing.md` | 同左，另 README 删 CAS / keys / 单飞三节，CHANGELOG 单列 3 条行为变更 |
| 对 1.1.0 用户：编译 / 二进制 | 兼容 | 兼容（签名未动） |
| 对 1.1.0 用户：行为 / 配置 | 完全不变，零迁移 | 3 处行为变化；配置零迁移 |
| Redis 物理 key / Fury 字节 / 哨兵 FQN | **不动**：不触碰任何数据格式 | **不动**：同样不触碰；被砍能力不产生 / 不读取新数据，存量数据 TTL 到期自然消失 |
| 门禁变化 | `FacadeMirrorTest` / `SentinelDefinitionPointTest` / `ClassFileVersionTest` 全留 | 需改 `CacheContractTest`（CAS / keys 相关）、删 `SingleFlightTest`、`RedisCacheCasTest`；`testing.md` 基线与「发布前连真 Redis」门禁重写 |

**版本口径（Q6）**：仓库基线要求「1.1.0 公共调用面按 minor 兼容」。档 B 的 3 处行为变化（loader 去单飞、CAS 拒绝、keys 拒绝）**不是签名变化而是语义变化**，若要落地须按 **2.0.0** 发布，或由用户书面豁免基线锁按 1.2.0 发布。档 A 无此问题，可按 1.2.0 minor 或 patch 口径直接发。

---

## 八、待确认事项（默认值 / 备选）

| # | 事项 | 默认取值 | 备选 |
| --- | --- | --- | --- |
| Q1 | 被砍能力的处置方式 | C5 ③′ 弱化、C7 ③ 拒绝、C8 ③ 拒绝、C10 ① 保留、C16 ② 标注、C3 int ② 标注 | 全部 ①（零行为变化，但档 B 省不下代码） |
| Q2 | 多实例降级程度 | 保留完整机制，只退出主叙事 | 只留默认实例、`use(name)` 抛 UOE（不推荐：`cache.names` 被静默忽略风险更高） |
| Q3 | 旧残留配置键 | 全部按原语义读取与校验，不忽略、不报错 | 报错（破坏存量配置）／静默忽略（掩盖配置错误） |
| Q4 | 去单飞是否可接受 | 档 B 可接受；档 A 不动 | 不可接受 → 档 B 只砍 C7 / C8 |
| Q5 | 验收阈值 | 主推键 8（A）/ 5（B），均 ≤10；快速上手示例 12 行；新手必读 ≤150 行（A）/ ≤80 行（B） | 主推键 6；必读 ≤100 行（A） |
| Q6 | 档 B 的版本口径 | 按 2.0.0 发布，release note 单列 | 用户书面豁免基线锁按 1.2.0 发布；或退回全 ① |
| Q7 | 是否允许放宽「`AbstractCache` / `AbstractCounter` 无行为元数据基类」 | 允许（D4） | 维持教条 → 档 A 少省约 100–150 行，且保留 2 份校验顺序 |
| Q8 | 41 个镜像是否在下一 major 移除 | 本轮不移除，只标注不推荐 | 下一 major 删镜像并重估 `CacheKit` 去留 |
| Q9 | `int ttlSeconds` 重载是否下一 major 删除 | 保留 | 下一 major 删除 8 个 default，主叙事只剩 Duration |

---

## 附录：能力全集与两档归属（C1–C17）

| C | 能力 | 档 A | 档 B |
| --- | --- | --- | --- |
| C1 | 基础读写：get / exists / put / putIfAbsent / remove / clear | 保留 | 保留 |
| C2 | expire、getTtl | 保留 | 保留 |
| C3 | 三档 TTL 表达（Duration / int 秒 / 省略） | 保留 | Duration + 省略保留；int 秒标注不推荐 |
| C4 | 带 loader 的 get | 保留 | 保留 |
| C5 | 同 JVM 回源单飞 | 保留 | 不做（弱化为直白回源，待确认） |
| C6 | cacheNull 否定结果缓存 | 保留 | 保留 |
| C7 | 条件操作 CAS（removeIfEquals / expireIfEquals / supportsCas） | 保留 | 不做（显式拒绝） |
| C8 | keys 分页 + 4 匹配 | 保留 | 不做（显式拒绝） |
| C9 | 多实例（主 `__MAIN__` + 扩展实例） | 保留（移进阶） | 保留签名，降为边界能力 |
| C10 | 命名空间隔离 + 启动期排他校验 | 保留 | 保留防覆盖判定，细则移出文档 |
| C11 | Counter（两语义 + 秒 / 省略重载） | 保留 | 保留，主推省略 TTL |
| C12 | cacheNames / counterNames 与 clear 联动 | 保留 | 保留，移进阶 |
| C13 | 配置（主缓存 38 键 + 扩展实例继承） | 全兼容，主推 8 键 | 全兼容，主推 5 键 |
| C14 | 双后端，换后端只改配置 | 保留 | 保留 |
| C15 | Redis 白名单 + Fury 编解码 | 保留 | 保留 |
| C16 | 门面镜像 CacheKit / CounterKit | 保留，不主推 | 保留签名，标「不推荐」 |
| C17 | 跨后端一致性契约 | 保留 | 保留 |

---

## 结论

**档 A 在冻结的 API 下把可动空间用尽（internal 13 → 8、README −48%、主推键 38 → 8、零行为风险），档 B 用 3 处行为变化换源码 −25~29% 与契约复杂度的大幅下降；建议先落档 A，档 B 仅在 Q4 / Q6 确认后单独立项。**

极简准则来源：[docs/极简设计准则.md](../../docs/极简设计准则.md)。
