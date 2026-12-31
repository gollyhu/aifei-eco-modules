# aifei-lock

面向 aifei 应用的**分布式锁**：基于共享缓存的跨实例互斥。业务代码只依赖三个类型（`Lock` / `LockKit` / `LockException`），锁落在主缓存实例的锁分区（`__LOCK__`，保留分区），不新建连接、零配置键。

## 1. 定位与场景

锁把跨实例的并发冲突变成**一次明确的拒绝**：抢不到锁是正常业务结果，拒绝之后重试、排队还是丢弃始终由业务决定。

- 适合：多实例部署且同一份数据会被并发改写（库存扣减、余额变更、同一用户的重复提交、多实例定时任务只跑一份）。
- 不适合：单实例应用；冲突天然由 DB 行锁 / 唯一索引收敛的并发；需要分布式事务、可重入、公平排队、读写锁、自动续期看门狗与锁丢失回调的场景（本模块**不做**分布式事务、单机 / caffeine 后端、可重入、公平排队、读写锁、锁丢失回调、JDBC 后端、多实例、自动续期看门狗）。
- **能力声明：本模块提供互斥，不提供一致性。** 不在保证范围：租约到期后仍有并发执行（双持有）、Redis 主从切换导致锁丢失、GC / 长时间停顿期间锁过期、跨库跨服务以及 DB 与 MQ 之间的原子性。
- 本模块不降级为无锁执行：未装配时 `LockKit.tryLock` / `withLock` 抛 `IllegalStateException`。
- 坐标：`io.github.gollyhu:aifei-lock:1.0.0-SNAPSHOT`，包名 `cn.hg.aifei.lock`，Java 8。

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-lock</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>

<!-- 必须显式引入：本模块对 aifei-cache 的依赖是 optional，不会传递给你 -->
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-cache</artifactId>
    <version>1.2.0-SNAPSHOT</version>
</dependency>
```

- 本模块要求 `aifei-cache` ≥ 1.1.0；源码期由 BOM 解析为 `1.2.0-SNAPSHOT`。
- `cn.aifei:aifei` 为 `provided`，消费方应用自带（日志门面 `cn.aifei.log` 由它提供）。
- `aifei-cache` 为 `optional`，不向下游传递：漏引入时锁存储在**类加载期**即 `NoClassDefFoundError`（早于 `LockPlugin` 的启动校验，无法转成可读错误）。
- 锁只对**共享存储**后端有意义：主缓存必须是 `jedis`。`caffeine` 后端会在启动期被能力校验拒绝（`lock backend is not a shared store`），因为进程内锁静默无互斥比报错更危险。

### 2.2 装配

`LockPlugin` 无参构造、无配置项，**必须晚于 `CachePlugin`**：

```java
@Override
public void config(Plugins plugins) {
    plugins.add(new CachePlugin(prop));   // 先：注册 __MAIN__ 主缓存实例（cache.type = jedis）
    plugins.add(new LockPlugin());        // 后：校验主缓存能力并注册锁存储
}
```

启动期校验只有一次能力查询（无 I/O、不探活）：`supportsCas()` 为 `false` 时启动失败。存储故障推迟到首次加锁，由 `LockException` 承载。不想用锁就不要装配，不设 `lock.enabled`。

### 2.3 抢一次锁，看到第一个结果

```java
public Out pay(Long orderId) {
    String name = "order:pay:" + orderId;
    // null 句柄不触发 close（JLS 保证）；return 先求值事务（提交完成），再执行 close
    try (Lock lock = LockKit.tryLock(name, Duration.ofSeconds(30))) {
        if (lock == null) {
            return Out.fail("操作过于频繁，请稍后重试");   // 抢锁失败是正常业务结果
        }
        return Db.transaction(tx -> doPay(tx, orderId));
    }
}
```

看到结果：抢到锁时业务执行、`try (...)` 退出即释放；另一实例（或另一线程）同期抢同一锁名得到 `null`，不等待、不阻塞。

## 3. 常用用法

### 3.1 两个取用入口

| 入口 | 语义 |
| --- | --- |
| `LockKit.tryLock(name, lease)` | 只尝试一次：抢到返回句柄（`try (...)` 退出时释放），抢不到返回 `null` |
| `LockKit.withLock(name, lease, action)` | 持锁执行：抢到就执行 `action` 并返回其结果，抢不到返回 `null` 且不执行 |

锁在**事务外**获取，事务提交后自动释放。锁只尝试一次：抢不到锁返回 `null`，不内置等待、轮询或中断处理；需要等待时由业务按自身节奏重试（例如自建延时循环再次调用 `tryLock`）。

**持锁执行**：只需「抢到锁就跑一段逻辑、结束自动释放」时用 `withLock`，不必自己写 `try (Lock ...)`：

```java
String result = LockKit.withLock("order:pay:" + orderId, Duration.ofSeconds(30), () -> doPay(orderId));
if (result == null) {
    // 抢不到锁：动作未执行
}
```

`withLock` 等价于 `tryLock(name, lease)` 成功后执行动作、`finally` 中 `close()`：抢不到锁返回 `null` 且不执行动作；动作的返回值原样返回、抛出的异常原样传播且锁仍释放；加锁阶段存储故障照抛 `LockException`；释放失败按 `close()` 口径记 ERROR 吞掉，不覆盖动作结果。动作不得为 `null`。

### 3.2 锁名与租约

- 锁名要有稳定规则（`资源类型:资源 ID:动作`），跨实例才能对上同一把锁；锁名允许 `:`，物理键表现为 `namespace:__LOCK__:<锁名>`。
- 租约时长 > 事务最长耗时 + 网络余量，按 P99 定；`renew()` 用句柄创建时的租约重设 TTL，不需要也不能另行传时长。
- 锁粒度就是并发上限：锁名写成 `user:withdraw`（丢了用户 ID）会让所有用户抢同一把锁，吞吐掉到单实例水平。

## 4. 深入使用

三个场景的共同前提：主缓存为 `jedis`、`LockPlugin` 晚于 `CachePlugin` 装配（见 [2.2](#22-装配)），无其它配置键。

### 4.1 库存扣减防超卖

业务问题：两个实例同时收到同一 SKU 的订单，各自读到 `stock = 1`、各自扣减一次，库存变成 `-1`。

锁把「读库存 → 判断 → 写库存」整段串行化，锁名带业务主键，只挡这一条 SKU：

```java
public Out deduct(Long skuId, int qty) {
    try (Lock lock = LockKit.tryLock("stock:sku:" + skuId, Duration.ofSeconds(10))) {
        if (lock == null) {
            return Out.fail("该商品正在结算，请稍后重试");   // 抢不到锁是正常业务结果
        }
        return Db.transaction(tx -> deductStock(tx, skuId, qty));   // 事务提交完成才 close 释放
    }
}
```

会影响这段业务的语义：锁必须覆盖**全部**写库存路径（漏掉后台改库存、批量导入任一条，互斥即失效）；锁不替代约束——兜底仍靠 `stock >= 0` 的 DB 约束或版本号乐观锁，锁只是把冲突挡在业务之前。

### 4.2 同一用户的并发申请串行化

业务问题：同一用户连点两次「提现」，两笔请求分别通过余额校验，最终超额。

按 `userId` 加锁，让同一用户串行、不同用户互不阻塞：

```java
public Out withdraw(Long userId, BigDecimal amount) {
    try (Lock lock = LockKit.tryLock("user:withdraw:" + userId, Duration.ofSeconds(5))) {
        if (lock == null) {
            return Out.fail("上一笔申请还在处理中，请稍后再试");
        }
        return Db.transaction(tx -> applyWithdraw(tx, userId, amount));
    }
}
```

会影响这段业务的语义：同一用户的请求被串行化，不同用户互不阻塞；抢不到锁只是一次拒绝，重试策略（提示重试 / 排队 / 丢弃）由业务决定。

### 4.3 多实例定时任务只跑一份

业务问题：三个实例都挂了定时任务，同一时刻各自发一遍券。

以任务名抢锁，抢不到直接退出：

```java
try (Lock lock = LockKit.tryLock("job:coupon:issue", Duration.ofSeconds(60))) {
    if (lock == null) {
        return;                                   // 已有实例在跑，本实例静默退出
    }
    issuePendingCoupons();
}
```

会影响这段业务的语义：这是「选主」不是「调度」——本模块不做错峰、重试与补偿，任务必须能被下次运行兜住；锁不等于幂等，锁过期、实例重启、任务重跑仍可能重复发券，发放侧要另有唯一键或幂等表。跑得比租约久的任务需要续期，见 [5.1](#51-长任务分段续期)。

## 5. 高级使用

### 5.1 长任务分段续期

租约过短时用 `renew()` 续期；返回 `false` 表示锁已丢失，**必须立即停手**：

```java
try (Lock lock = LockKit.tryLock("job:report:monthly", Duration.ofSeconds(60))) {
    if (lock == null) return;                  // 已有实例在跑
    for (Batch batch : batches()) {
        process(batch);
        if (!lock.renew()) {                   // false = 锁已丢失
            log.warn("lock lost, abort job");
            return;                            // 互斥已失效
        }
    }
}
```

### 5.2 测试替身注入

测试替身请放在存储层，经 `LockHolder.register(FakeLockStore)` 注入，不要 mock 句柄（`Lock` 是 final class，Java 8 下需 inline mock maker）。运行期实例同样经 `LockHolder.register(...)` / `clear()` 注入与清理。

### 5.3 句柄语义

- `Lock` 是 final class、全字段 final、不可伪造也不可继承；只暴露 `release()` / `renew()` / `close()`，不暴露 token 与租约。
- 采用对象身份比较：同名两次持有互不相等；句柄只对应一次持有，不能存全局字段。

### 5.4 日志

统一经 aifei 框架日志门面 `cn.aifei.log.Log`，取本类 logger，不引入任何日志绑定。未装配 `LogFactory` 时按框架既有行为（框架会提示未配置日志工厂）；测试须先装配。

## 6. 注意事项与技术难点

### 6.1 使用顺序

违反即误用：

1. 锁在**事务外**获取：事务内加锁把等待计入事务时长，放大连接占用与锁竞争。
2. 锁在**提交之后**释放：提前释放开出「他人读到未提交或部分可见数据」的窗口。
3. 租约时长 > 事务最长耗时 + 网络余量，按 P99 定。
4. 锁粒度必须覆盖事务内改动的全部数据：漏一条写路径，互斥即失效。

### 6.2 反例

```java
Db.transaction(tx -> { LockKit.tryLock(name, lease); ... });   // ✗ 事务内加锁：等待计入事务时长
lock.release();  // 不在 finally 内                            // ✗ 异常即漏释放
if (!lock.renew()) throw new RuntimeException("lock lost");    // ✗ 锁丢失是业务分支，应 return
static Lock current;  current = LockKit.tryLock(...);          // ✗ 句柄只对应一次持有，不能存全局字段
CacheKit.use().clear("__LOCK__");                              // ✗ 清空锁分区 = 清空全部锁
```

### 6.3 启动期与运行期失败位置

| 位置 | 表现 |
| --- | --- |
| 漏引 `aifei-cache` | 类加载期 `NoClassDefFoundError`（早于启动校验，无法转成可读错误） |
| 主缓存为 `caffeine`（或主缓存不支持 CAS） | `LockPlugin.start()` 失败：`lock backend is not a shared store` / `supportsCas()` 为 `false` |
| `LockPlugin` 早于 `CachePlugin` | 装配期 `IllegalStateException("cache __MAIN__ instance is not initialized")`，cause 保留 cache 侧原始异常 |
| 未装配锁插件即取用 | `LockKit.tryLock(...)` / `withLock(...)` 抛 `IllegalStateException("LockHolder has not been initialized. Add LockPlugin first.")` |
| 首次加锁时的存储故障 | 推迟到运行期，由 `LockException` 承载 |

### 6.4 `close()` 永不抛异常

`close()` 永不抛异常：try-with-resources 退出时抛异常会抑制业务真实异常。需感知释放失败（告警）时显式调用 `release()` 并自行 try/catch。

## 7. 参考

### 7.1 公共面速查

| 类型 | 作用 |
| --- | --- |
| `Lock` | 持锁句柄：`release()` / `renew()` / `close()`，final class、不可继承 |
| `LockKit` | 门面：`tryLock(name, lease)` 一次尝试、`withLock(name, lease, action)` 持锁执行 |
| `LockException` | 唯一公共异常（`extends RuntimeException`，公共方法不声明 `throws`） |

参数约束：锁名为空、含空白或超过 128 字符，`lease < 1ms`，`withLock` 的 `action` 为 `null` → `IllegalArgumentException`（不被包装）。

### 7.2 异常对照

| 情形 | `release()` | `renew()` | `close()` | 日志 |
| --- | --- | --- | --- | --- |
| 值不匹配（已过期或被他人持有） | `false` | `false` | 吞掉 | DEBUG |
| CAS 成功 | `true` | `true` | 吞掉 | DEBUG |
| 存储不可用 / 超时 / 序列化失败 | **抛 `LockException`** | **抛 `LockException`** | **不抛**（记 ERROR） | ERROR |

- 异常 ≠ 丢失：`LockException` 只表示「结果未知」，可重试或放弃并由租约自然过期兜底；只有 `renew()` 返回 `false` 才是「确认丢失」。
- `release()` 也遵守「异常 ≠ 丢失」：抛异常只表示「是否删除未知」，重试安全（CAS 不会误删他人锁）。
- 竞争失败与故障必须可区分：抢不到锁返回 `null` / `false`（DEBUG），存储故障抛 `LockException`（ERROR）。

### 7.3 常见问题

- **抢不到锁要 catch 异常吗**：不用，`tryLock` 返回 `null`、`withLock` 返回 `null` 且不执行动作（[3.1](#31-两个取用入口)）。
- **拿到 `LockException` 是不是锁已经丢了**：不是，它只表示「结果未知」；只有 `renew()` 返回 `false` 才是确认丢失（[7.2](#72-异常对照)）。
- **需要为锁配 Redis 连接或配置键吗**：不需要，锁固定落在主缓存实例的保留分区 `__LOCK__`，零配置键（[2.1](#21-加依赖)）。
- **能用进程内缓存当锁后端吗**：不能，`caffeine` 后端会在启动期被拒绝（[6.3](#63-启动期与运行期失败位置)）。
- **锁名里可以有冒号吗**：可以，物理键表现为 `namespace:__LOCK__:<锁名>`（[3.2](#32-锁名与租约)）。

### 7.4 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 公共面与行为契约（契约与决策的事实来源） |
| [AGENTS.md](AGENTS.md) | 开发约束与验证命令 |

## 极简设计

- 三个公共类型：`Lock`（不可变句柄）/ `LockKit`（门面）/ `LockException`；取用入口只有 `LockKit.tryLock`（一次尝试）与 `LockKit.withLock`（持锁执行）。
- 零配置键、零新连接：锁固定落在主缓存实例的保留分区 `__LOCK__`，复用 `aifei-cache` 既有连接；锁名与租约由调用显式传入。
- 只依赖三条原子命令：`SET NX PX` 加锁、Lua CAS 删除释放、Lua CAS 续期；其余行为不引入额外协议或抽象。
- 语义边界直说：只做跨实例互斥，不做分布式事务；不提供可重入、公平排队、读写锁、自动续期看门狗、锁丢失回调。
- 失败不伪装：抢不到返回 `null`（DEBUG），存储故障抛 `LockException`（ERROR）；`renew()` 返回 `false` 才是确认丢失。非共享后端装配即失败，不降级为无锁执行。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
