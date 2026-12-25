# PRD：aifei-ijpay（IJPay 3.0.0 极简透传封装 SDK）

> 需求分析师 芬西施 · 交付负责人 婷立德
> 需求来源：用户原始诉求「抛开已经存在的 `aifei-pay` 模块，重新按照极简的模式封装 IJPay（3.0.0）」及用户已确认的 7 条约束。
> 本文只声明「必须支持什么、边界在哪、如何验收」；公共 API 逐字签名、包结构、配置键名、依赖 scope 与门禁条目清单由 `aifei-ijpay/docs/design.md` 定稿。
> 基线：Java 8（`source` / `target` 1.8，主 JAR class major = 52）；模块类型为**库模块（SDK）**，不是应用工程（无 `AppConfig` / `Launcher` / `service/` / 路由 / 表结构 / UI）。

---

## 1. 产品目标

在 `aifei` 生态中提供一个**不二次建模的 IJPay 3.0.0 封装 SDK**：把「多通道配置装配 → 按通道取用客户端 → 透传 IJPay 原生交易 API → 委托 IJPay 原生验签 → HIO 回调入站闭环」收口为最小公共面，让 Java 8 + aifei 应用后端开发者（需要多渠道收款 / 查单 / 退款 / 回调处理的业务）**换通道只改配置、业务对象仍是 IJPay 原生模型**，而不再额外背一层模块自建的结果值与字段映射。

- **给谁用**：Java 8 + aifei 的后端开发者；已选用 IJPay 3.0.0 并愿意在业务代码里直接持有 IJPay / 渠道模型类型，只希望有人替他们解决「装配、多应用隔离、凭据轮换、证书序列号、回调入站闭环、依赖纪律」的团队。
- **成功标准**：① 9 个落地通道（含 `paypal`：交易走 IJPay-PayPal 原生 API + 验签落地）+ 1 个登记占位通道（`wxpay`）按 `pay.<name>.type` 装配，一次 `mvn -o clean verify` 0 failure / 0 error；② 交易入参与返回值即 IJPay 原生模型，模块内**不存在**交易结果值对象与结果映射层（门禁断言）；③ 多应用 / 多通道并发零串扰，模块主源码除 `paypal` 通道在 `PaypalChannel` 中向 `PayPalApiConfigKit` 的登记调用（唯一登记例外，§8.2 第 6 条）外，零进程级全局 SDK 配置、零线程绑定；④ `verify.<n>` 凭据轮换与 `alipay_cert_sn` 序列号校验保留且可测；⑤ 依赖清单（18 项直接依赖 + 6 项 exclusion）与全套架构门禁保留。

---

## 2. 用户故事

- 作为**业务后端开发者**，我希望直接拿 IJPay 原生模型下单 / 查单 / 退款，以便不必在「IJPay 模型 ↔ 模块值对象」之间来回转换，也不用背两套字段名。
- 作为**业务后端开发者**，我希望通过通道名取到已装配好的客户端、并有一个默认通道，以便新增支付通道只改配置不改业务代码。
- 作为**业务后端开发者**，我希望回调验签直接走 IJPay 原生验签，以便验签口径与我在用的 IJPay 版本一致，不出现两套验签结论。
- 作为**接入方架构师**，我希望每个商户 / 应用有独立客户端、除 `paypal` 通道在装配期向 `PayPalApiConfigKit` 登记自身配置这一已登记例外外，模块不去改 IJPay 的进程级全局配置，以便多应用同进程部署不互相串扰。
- 作为**运维 / 安全负责人**，我希望凭据支持多组并存（`verify.<n>` 轮换）与证书序列号校验、且凭据不进日志与异常消息，以便凭据更新不停机、配错证书启动即可发现。
- 作为**测试工程师**，我希望每条 P0 需求都有可机械验证的验收标准（门禁 / 单测 / 构建），以便不依赖人工判断就能判定交付。
- 作为**模块维护者**，我希望公共类型名单、包边界、Java 8 字节码与依赖 discipline 都由门禁精确断言，以便升级 IJPay 或新增渠道时不波及既有契约。

---

## 3. 需求池

### 3.1 P0（本期必须，缺了不算交付）

| 编号 | 需求 | 范围要点 |
| --- | --- | --- |
| `R-01` | **装配入口 `IjpayPlugin`** | 以 Aifei 插件形态加入插件链；`start()` 解析并校验全部通道配置；全局键（默认通道、连接 / 读取超时、默认回调地址）与通道键（`type`、`default-merchant-id`）启动期校验；配置非法启动即失败且不留半装配态；重复 `start()` / `stop()` 幂等；`stop()` 后取用客户端即失败 |
| `R-02` | **通道类型矩阵（10 种）** | `alipay3`、`alipay2`、`wxpay`、`qq`、`jdpay`、`unionpay`、`paypal`、`stripe`、`fuiou`、`xpay` 全部可登记；其中 9 个落地（`wxpay` 为唯一已登记占位，可装配，交易与验签动作抛可读异常；`paypal` 交易与验签均落地，交易走 IJPay-PayPal 原生 API 且装配期向 `PayPalApiConfigKit` 注册）；未登记 `type` 启动失败并列出合法值 |
| `R-03` | **客户端取用** | 按通道名取客户端、取默认通道客户端、列举已装配通道；未知通道 / 未装配 / 已停止均抛模块统一异常 |
| `R-04` | **交易 API 透传（不二次建模）** | 业务经客户端取得 IJPay 原生交易能力；入参为 IJPay 原生模型 / 参数，返回值直接是 IJPay 原生响应模型；模块不新建交易结果值对象、不做结果字段映射与包装 |
| `R-05` | **交易动作覆盖** | 9 个落地通道（含 `paypal`）各自覆盖 IJPay 提供且属收单链路的「下单 / 查单 / 退款」；IJPay 不支持的动作不提供入口、不返回伪造成功 |
| `R-06` | **回调验签委托 IJPay 原生** | 验签门面把回调报文按其渠道原生形态交给 IJPay 原生验签；结果明确（通过 / 失败），失败不静默；不改入参、不写缓存、同一入参重复调用结果稳定 |
| `R-07` | **凭据轮换与证书序列号校验** | 同一通道可配多组 `verify.<n>` 并存、任一通过即通过；证书模式报文带 `alipay_cert_sn` 时优先匹配序列号，无匹配即失败；`verify.<n>.cert-sn` 显式配置必须等于证书实际序列号，否则启动失败；凭据支持 `@file:` 与内联 PEM |
| `R-08` | **多商户 / 多应用隔离** | 每通道装配独立 IJPay 配置与客户端实例；**唯一登记例外**：`paypal` 通道在装配期由 `PaypalChannel` 调用 `PayPalApiConfigKit.putApiConfig` 注册、`stop()` 时 `removeApiConfig` 注销（用户裁决方案 B，§8.2 第 6 条）；除该登记调用外，模块主源码不使用 IJPay 进程级全局配置（`*ApiConfigKit` / `Configuration.setDefaultApiClient` / `System.setProperty` 等），也不使用线程绑定传递应用上下文（不得调用 `setThreadLocalApiConfig` / `setThreadLocalClientId`）；同线程与并发交替调用多通道互不串扰 |
| `R-09` | **统一回调事件与 HIO 入站闭环** | 验签通过后产出统一回调事件（至少含通道名、回调类型〔交易 / 退款〕、商户单号、退款单号、交易状态、金额、原始报文与参数表）供监听器消费；可选入站 Handler 完成「读报文 → 验签 → 解析 → 同步分发 → 按渠道写应答」；验签失败不分发 |
| `R-10` | **依赖缺失可读异常** | 消费方未引入所需 IJPay / 渠道构件时，装配或首次调用抛模块统一异常，消息含缺失坐标与「optional 依赖需消费方自带」提示；不得让 `NoClassDefFoundError` / `ClassNotFoundException` 冒到调用方 |
| `R-11` | **依赖纪律** | 直接依赖精确 18 项（`cn.aifei:aifei` 1 项 `provided`、16 项 `optional`、`junit:junit` 1 项 `test`）+ exclusion 坐标精确 6 项，与 `aifei-pay` 现状对齐；不引任何日志门面 / 绑定 |
| `R-12` | **架构门禁全套保留** | 公共面名单精确、包边界、Java 8 字节码（class major 52）、依赖 discipline、无进程级全局状态、单测零外网，全部保留；唯一口径改写是「公共签名零第三方类型」→「第三方类型仅限登记透传白名单（24 项），框架类型仍为零」（`G-02`）；另按登记增加一处例外：`A-03` 仅允许 `PaypalChannel` 调用 `PayPalApiConfigKit.putApiConfig/removeApiConfig/getApiConfig`（仍禁 `ThreadLocal` 及任何其它进程级全局配置），`G-04` 相应允许 `com.ijpay.paypal.*` 仅出现在 `PaypalChannel`（见 §8） |
| `R-13` | **错误语义边界** | 模块自身可判定的失败（配置、未装配 / 已停止、未知通道、凭据缺失、依赖缺失、验签失败）抛模块统一异常；IJPay / 渠道 SDK 自身的失败原样透传，不吞、不改造、不伪装成功 |
| `R-14` | **与既有模块并存、零互改** | 不修改 `aifei-pay`；与 `aifei-pay` / `aifei-weixin` 之间零代码依赖（零 import）；`wxpay` 与 `aifei-weixin` 并存、由用户二选一 |

### 3.2 P0 验收标准（Given / When / Then）

> 每条均可机械判定（单测 / 架构门禁断言 / 构建 / `javap` / `dependency:tree`）。AC 编号与 P0 一一映射。

**`AC-01`（R-01 装配与生命周期）**
- Given 合法多通道配置（含 `pay.default-channel`、各通道 `type` 与 `default-merchant-id`、凭据），When 调用 `IjpayPlugin#start()`，Then 全部通道装配成功、默认通道客户端可取得且非 null、同一通道多次取用返回同一实例。
- Given 任一必填键缺失或取值非法（含 `env` / `gateway-url` host 不一致、凭据文件不可读），When `start()`，Then 抛模块统一异常，消息含完整键名（如 `pay.alipay-main.env`）、不含凭据明文；随后取用任意通道客户端均抛模块统一异常（无半装配态）。
- Given 已 `start()`，When 再次 `start()`、或连续两次 `stop()`，Then 无异常且状态自洽；`stop()` 后取用任何客户端抛模块统一异常。

**`AC-02`（R-02 类型矩阵）**
- Given 10 种 `type` 各声明一个通道，When `start()`，Then 10 个通道全部装配成功（`wxpay` 同样装配成功）。
- Given `pay.<name>.type` 为 `alipay`（无版本含义）或任意未登记值，When `start()`，Then 启动失败，异常消息列出全部 10 个合法 `type`。
- Given `wxpay` 通道已装配，When 调用其任意交易动作或验签入口，Then 抛模块统一异常，消息含通道名与「未落地」语义；不返回伪造成功。

**`AC-03`（R-03 取用）**
- Given 已装配 N 个通道，When 按名取 / 取默认 / 列举，Then 按名取到的实例与通道名一一对应且互不相同；默认通道客户端与 `pay.default-channel` 对应；列举集合精确等于已声明通道名集合。
- Given 未装配、已 `stop()`，或传入未声明通道名，When 取用，Then 抛模块统一异常。

**`AC-04`（R-04 透传）**
- Given 已装配通道且已构造 IJPay 原生下单入参，When 经客户端调用下单，Then 返回对象运行时类型即该渠道 IJPay 原生响应类型（非模块自建类型）、字段与 IJPay 文档一致。
- Given 模块源码与公共面，When 扫描，Then 不存在交易结果值对象族（`*OrderResult` / `*QueryResult` / `*RefundResult` 形态）与结果映射实现；模块公共面类型名单由 design 定稿并由门禁精确断言。

**`AC-05`（R-05 动作覆盖）**
- Given 9 个落地通道（含 `paypal`）均装配完成，When 分别调用各通道支持的下单 / 查单 / 退款动作（`paypal` 经 `PaypalClient` 透传 IJPay 原生 `PayPalApi#createOrder/queryOrder/refund`），Then 入参与返回值均为 IJPay 原生模型；模块侧零金额单位换算、零字段重命名与映射实现（源码断言）。
- Given 某通道在 IJPay 中不存在某动作，When 查看模块公共面，Then 不提供该动作入口，也不存在返回成功的空实现。

**`AC-06`（R-06 验签委托）**
- Given 合法签名的渠道原生回调报文，When 调验签入口，Then 判定通过；Given 报文被篡改或签名缺失，Then 判定失败（「返回 false」或「抛模块统一异常」二者唯一且固定），不静默放过。
- Given 以可变参数表传入的回调入参，When 调用前后比较，Then 入参未被修改。
- Given 同一报文连续调用 N 次，When 比较结果，Then 结果恒等，且模块内无去重 / 已处理缓存（源码断言）。

**`AC-07`（R-07 轮换与证书）**
- Given 同一通道配置 `verify.0` / `verify.1` 两组凭据，When 分别以两组对应凭据签名的报文验签，Then 均通过；Given 移除其中一组，When 用被移除凭据对应报文验签，Then 失败。
- Given 证书模式且报文携带 `alipay_cert_sn` 且无任何已配置证书匹配该序列号，When 验签，Then 失败；Given 报文未携带序列号而配置了多张证书，Then 按 design 定稿的唯一规则处理，不得静默任选一张通过。
- Given `verify.<n>.cert-sn` 与证书实际序列号不一致，When `start()`，Then 启动失败且异常消息指出该键。

**`AC-08`（R-08 多应用隔离）**
- Given 两通道分别配置不同应用与凭据，When 同一线程交替调用、以及多线程并发调用两通道的交易与验签，Then 每次调用只使用自身通道配置，结果不串扰。
- Given 模块主源码，When 扫描，Then 除 `internal/channels/PaypalChannel.java` 调用 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`（`paypal` 唯一登记例外）外，不出现进程级全局 SDK 配置片段（`*ApiConfigKit`、`Configuration.setDefaultApiClient`、`System.setProperty` 等）；`PaypalChannel` 亦不出现 `setThreadLocalApiConfig` / `setThreadLocalClientId`；模块不使用线程绑定来传递应用上下文（同一线程切换通道不得沿用上一次的配置）。

**`AC-09`（R-09 统一回调事件与 HIO 闭环）**
- Given 已注册监听器与入站 Handler 且配置合法，When 合法回调报文进入 Handler，Then 监听器被调用恰好一次，事件含通道名、回调类型、商户单号、交易状态、金额、原始报文与参数表；Handler 写出该渠道的成功应答。
- Given 报文验签失败，When 进入 Handler，Then 监听器调用 0 次，Handler 写出该渠道的失败应答。
- Given 两个模型（验签门面与 Handler）共用验签逻辑，Then 源码中仅存在一处验签调用点（唯一实现点）。

**`AC-10`（R-10 依赖缺失）**
- Given classpath 缺少该通道所需 IJPay / 渠道构件，When `start()` 或首次调用该通道，Then 抛模块统一异常，消息含缺失坐标与「optional，需消费方自带」提示；调用方不收到 `NoClassDefFoundError` / `ClassNotFoundException`。

**`AC-11`（R-11 依赖纪律）**
- Given 模块 `pom.xml`，When 枚举直接依赖与 exclusion，Then 直接依赖集合精确等于 18 项（`cn.aifei:aifei:provided`、16 项 `optional`、`junit:junit:test`），exclusion 坐标集合精确等于 6 项（`dom4j:dom4j`、`org.bouncycastle:bcprov-jdk15on`、`org.openapitools:jackson-databind-nullable`、`com.alibaba:fastjson`、`com.squareup.okhttp3:okhttp`、`com.squareup.okio:okio`），且无任何日志门面 / 绑定坐标。

**`AC-12`（R-12 门禁与构建）**
- Given 模块目录，When 执行 `mvn -o clean verify`，Then 0 failure / 0 error。
- Given 构建产物，When 用 `javap -verbose` 逐类检查，Then `target/classes` 全部 class major == 52。
- Given 架构门禁测试，When 运行，Then 断言覆盖：公共面类型名单精确（`client` 9 个接口含 `PaypalClient`）、第三方类型仅限登记透传白名单（24 项，集合相等）且框架类型零出现、包边界（第三方类型只在登记的内部实现文件、`com.ijpay.paypal.*` 仅 `channels/PaypalChannel.java`、`cn.aifei.*` 只在接入包）、依赖 discipline、单测零外网、无进程级全局状态（唯一登记例外：仅 `PaypalChannel` 允许 `PayPalApiConfigKit.putApiConfig` / `removeApiConfig` / `getApiConfig`，其余文件不得出现 `*ApiConfigKit` / `ThreadLocal` / `AccessTokenKit` 等）；门禁用例数量不减少、无 `@Ignore` / 跳过。

**`AC-13`（R-13 错误语义）**
- Given IJPay / 渠道 SDK 运行期抛出的原生异常或返回带错误码的原生响应，When 经客户端调用，Then 调用方收到的仍是同一原生异常 / 同一原生响应（类型、错误码与消息未被包装、未被吞）。
- Given 模块自身判定失败，Then 抛出的是模块统一异常（唯一类型，运行时异常），消息可读且不含凭据与报文原文。

**`AC-14`（R-14 并存）**
- Given 源码扫描，Then `aifei-ijpay` 主源码零 `cn.aifei.pay` / `cn.aifei.weixin` import；`git status` 中 `aifei-pay/` 无改动；`aifei-pay` 既有构建与测试结果不受影响。

### 3.3 P1（应做，资源允许则做）

- 更多交易形态透出（关单 / 撤销 / 退款查询 / 条码支付 / APP 支付等），按 IJPay 各渠道实际能力逐项开放。
- 新增渠道接入：按同一「白名单登记 + 透传」模式追加新的 IJPay 渠道类型。
- `wxpay` 交易适配器落地（仅当用户选择由本模块承担微信支付时）。

### 3.4 P2（明确延后）

- 配置热更新（免重启轮换凭据）：本期内凭据轮换靠「多组并存 + 重启后生效」，与 `aifei-pay` 同口径。
- 多租户感知（回调地址中的租户段解析）。
- 回调验签失败的可观测性增强（结构化指标 / 明细日志）。

---

## 4. 本期不做

1. **交易结果统一值对象与结果映射层**——用户明确删除：不建 `*OrderResult` / `*QueryResult` / `*RefundResult` 类值对象，不做内核响应到模块值对象的转换，不设兼容别名。
2. **金额单位换算与交易参数校验层**——随「入参透传 IJPay 原生模型」转由调用方与 IJPay 内核负责；模块只校验自身配置。
3. **业务幂等去重与订单状态机**——模块不记录已处理通知、不做去重缓存；幂等键由业务按回调事件中的商户单号 / 退款单号自行前置校验。
4. **订单落库、对账、财务报表**——模块零 DB（主源码零 `java.sql`）。
5. **收银台 / 支付页面 UI、静态资源**——模块只透出 IJPay 原生载荷。
6. **复制 / fork / 改写 IJPay 源码**——IJPay 是 Maven 依赖内核。
7. **Servlet 适配层**——不引 `IJPay-Servlet-*`；入站闭环由模块 Handler + HIO 承担。
8. **回调送达补偿、主动补单轮询**。
9. **修改 `aifei-pay`，或把 `aifei-pay` 改成 `aifei-ijpay` 的兼容壳**。
10. **与 `aifei-pay` 的迁移工具 / 双跑适配**——两模块并存，用户自行选择。
11. **配置热更新（免重启生效）**。
12. **`wxpay` 交易适配器落地**（本期为已登记占位，明确报错）。

---

## 5. 入口与交互要点

本模块**无自有 UI 页面**；对外「入口」清单如下（模块内部如何分层由 design 定稿）。

| # | 入口 | 使用者 | 关键交互 | 归属 |
| --- | --- | --- | --- | --- |
| 1 | 装配入口 | 应用 `AppConfig` | 携带配置源加入插件链 → `start()` 校验全部通道 → 默认通道确定 | `IjpayPlugin` |
| 2 | 按名取通道客户端 | 业务 Service / 静态上下文 | 通道名 → 该通道已装配客户端；未知 / 未装配即失败 | 门面 |
| 3 | 取默认通道客户端 | 业务 Service | 无需传名 → `pay.default-channel` 对应客户端 | 门面 |
| 4 | 列举已装配通道 | 业务 / 运维自检 | 返回已声明通道名集合 | 门面 |
| 5 | 交易入口（下单 / 查单 / 退款） | 业务 Service | 传 IJPay 原生模型 → 收 IJPay 原生响应；模块不转换（9 个落地通道含 `paypal`：`paypal` 交易经 `PaypalClient` 走 IJPay-PayPal 原生 API，装配期已向 `PayPalApiConfigKit` 注册） | 客户端 |
| 6 | 回调验签入口 | 业务 Handler / Just Service | 渠道原生回调报文 → 通过 / 失败（枚举 / 布尔二选一，由 design 定档） | 验签门面 |
| 7 | 回调入站闭环入口 | 应用 `AppConfig` | 注册监听器 → 报文进入 Handler → 验签通过后分发 → 按渠道写应答 | 接入构件 + `spi` |
| 8 | 凭据轮换配置入口 | 运维 / 配置中心 | 新增 `verify.1` 与旧 `verify.0` 并存 → 重启生效 → 移除旧项 | 配置键 |

---

## 6. 非功能要求

- **性能**：默认。透传不额外引入序列化 / 反序列化与对象拷贝层；模块侧开销仅配置解析与委托调用，不设吞吐 KPI。
- **安全**：凭据（私钥 / 公钥 / 证书 / API Key / webhook secret / PayPal `secret`）不得出现在日志与异常消息中（按 `***（长度 n）` 脱敏，序列号最多显示前缀）；支持 `@file:` 外置凭据、禁止 `classpath:` 引用；回调验签失败必须让业务可拒绝处理；仓库不提交任何凭据。
- **兼容**：Java 8（语法与 API 双约束，无 `var` / `record` / `switch` 表达式 / text block / `List.of` / `Map.of`）；主 JAR 全部 class major = 52；依赖树中「对 Java 8 可加载的」class 的 major ≤ 52（`module-info.class` 与 `META-INF/versions/**` 不纳入判定）；`cn.aifei:aifei` 为 `provided`。
- **可观测**：模块自身记录走 `cn.aifei.log.Log`，不引入任何日志门面 / 绑定；记录点数量与位置由 design 定稿并设上限。
- **离线可测**：单元测试零外网（`src/test/java` 不出现协议字面量），外部服务集成测试默认关闭。

---

## 7. 与 `aifei-pay` 的能力对照与「极简」边界

### 7.1 能力对照表

| 维度 | `aifei-pay`（现状基线，不修改） | `aifei-ijpay`（本期） | 变更性质 |
| --- | --- | --- | --- |
| 模块坐标 | `io.github.gollyhu:aifei-pay` | `io.github.gollyhu:aifei-ijpay`（假设 A-5） | 新增独立模块 |
| 装配入口 | `PayPlugin` | `IjpayPlugin`（保留同形语义） | 保留 |
| 通道类型 | 10 种（9 落地 + `wxpay` 占位） | 同 10 种（9 落地 + `wxpay` 唯一占位；`paypal` 落地交易 + 验签，装配期登记 `PayPalApiConfigKit`） | 保留 |
| 交易入参 | 模块扁平入参（商户单号 / 单数金额（分）/ `payType` 等） | **IJPay 原生模型 / 参数** | 变更（用户裁决） |
| 交易返回值 | 模块自有值对象（`PayOrderResult` / `PayQueryResult` / `PayRefundResult`） | **IJPay 原生响应模型直出** | 变更（用户裁决） |
| 结果映射层 | 有（内核响应 → 模块值对象） | **无** | 删除 |
| 金额换算 | 模块内「分 ↔ 元」换算与正数校验 | 不做（调用方按 IJPay 模型传值） | 删除 |
| 回调入参 | 模块统一 `PayNotifyRequest`（参数表 / 报文 / 报文头） | 渠道原生形态交 IJPay 原生验签；统一事件仍在产出侧 | 变更（验签侧） |
| 统一回调事件 + 监听器 | `PayNotify` + `PayNotifyListener` | 保留（字段由 design 定稿） | 保留 |
| HIO 入站闭环 | `PayHandler` + `PayIo` | 保留同形 | 保留 |
| 凭据轮换 `verify.<n>` | 有 | 保留 | 保留 |
| 证书序列号校验 | 有（`alipay_cert_sn` 匹配 + `cert-sn` 启动校验） | 保留 | 保留 |
| 多应用隔离 | 每通道独立客户端、不用进程级 `*ApiConfigKit` | 保留同口径并加门禁断言；唯一登记例外为 `paypal` 装配期向 `PayPalApiConfigKit` 注册 / `stop()` 时注销（方案 B） | 保留（收紧为可测） |
| 依赖纪律 | 18 项直接依赖 + 6 项 exclusion | 相同精确集合 | 保留 |
| 架构门禁 | 6 条 + 4 条附加 | 全部保留；G-02 口径改写为透传白名单，另登记 `paypal` 的 `PayPalApiConfigKit` 例外（`A-03` / `G-04`）（§8） | 保留 + 一处口径改写 + 一处登记例外 |
| 错误语义 | 全部收敛为 `PayException` | 模块自身失败用模块统一异常；IJPay 原生失败**原样透传** | 变更（假设 A-3） |
| 幂等 / 状态机 / 落库 / 对账 | 不做 | 不做 | 不变 |
| 与 `aifei-weixin` 关系 | 并存、零 import | 并存、零 import | 不变 |

### 7.2 「极简」边界说明

- **极简的收益点**：删掉「交易结果值对象族 + 结果映射层 + 金额换算与参数校验中间层」，公共概念从「模块值对象 ↔ 内核模型」双向对应，收敛为「内核模型即公共模型」；业务读写的就是 IJPay 文档里的字段，不必记忆第二套命名。
- **仍然保留的复杂度（不可删）**：配置装配与启动期校验、通道注册表与默认通道、凭据轮换与证书序列号、多应用隔离、回调验签与 HIO 入站闭环、依赖缺失可读异常、依赖纪律与架构门禁——这些是用户明确要求保留、且是本模块相对「直接用 IJPay」的净增量价值。
- **代价（明确接受）**：公共面与 IJPay 3.0.0 版本耦合（升级 IJPay 可能破坏调用方编译）；消费方必须自行声明对应 IJPay 构件（`optional`）；`paypal` 交易落地必须接受装配期向 `PayPalApiConfigKit` 的进程级注册作为唯一登记例外（方案 B）。这三点在 README 交付时须写明。

---

## 8. 口径张力与用户裁决（交架构师落地）

### 8.1 张力所在

- 仓库根约束要求「公共 API 一律极简、实现无关，不得暴露第三方 / 框架类型」；`aifei-pay` 更把这条推到底：公共签名零第三方类型、交易结果一律用模块自有值对象，并把它写成架构门禁硬断言。
- 本次用户裁决：`aifei-ijpay` 的公共 API 形态改为**透传 IJPay 原生 API**——不建交易结果值对象、不做统一结果映射，业务经客户端取得 IJPay 原生交易对象、结果直接返回 IJPay 原生模型，回调验签也委托 IJPay 原生。
- 两者不能同时成立：透传必然让 IJPay 及其方法签名带出的渠道模型类型出现在公共面。

### 8.2 裁决口径（本 PRD 采用）

1. **用户指示优先**：根 `AGENTS.md` 与工程规范均写明「与用户当次明确指示冲突时，以用户指示为准」。本期按用户裁决执行，不以「门禁不允许」为由回到值对象方案。
2. **改写而非删除**：公共面第三方类型断言由「零第三方类型」改写为「第三方类型**仅限登记白名单**；框架类型（`cn.aifei.*`）仍为零」，且白名单**精确断言**（集合相等，不是前缀放行），不得写成「允许任意第三方类型」。
3. **必须登记**：此偏离属「公共面类型例外」，须先在本模块 `docs/design.md`（§4.3）登记（模块 `AGENTS.md` 只作摘要，不得单方面声明）。登记内容至少含：例外模块 `aifei-ijpay`、例外类型范围（IJPay 原生类型 + 其方法签名必然带出的渠道模型类型）、理由（用户裁决透传）、被改写的门禁条目与其新口径。**这是设计关与代码关的前置动作。**
4. **其余门禁一条不放宽**：模块自有公共类型名单精确、包边界（第三方类型只允许出现在登记的内部实现文件、框架类型只在接入包）、Java 8 字节码、依赖 discipline、单测零外网、无进程级全局状态（唯一登记例外见第 6 条），全部原样保留；不得以「透传」为由放宽依赖 scope、引入第 6 条以外的进程级全局 SDK 状态、或让业务代码依赖模块内部类型。
5. **白名单由设计精确定稿**：PRD 只要求「白名单存在、精确、可断言」；具体类型清单（哪些 IJPay 类型、哪些渠道 SDK 模型、是否含 `Map` / `JSONObject` 形态）由 `docs/design.md` 逐项列出并写进门禁期望集合（假设 A-4）。
6. **PayPal 进程级注册例外（用户裁决方案 B）**：`paypal` 交易落地，走 IJPay-PayPal 原生 `PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)`（公开为 `PaypalClient`），并接受装配期由 `internal/channels/PaypalChannel.java` 调用 `PayPalApiConfigKit.putApiConfig(config)` 完成进程级注册、`stop()` 时 `removeApiConfig(clientId)` 注销作为**唯一登记例外**；`paypal` 通道不得使用 `setThreadLocalApiConfig` / `setThreadLocalClientId` 等线程绑定，其余 8 个通道仍保持零进程级全局配置、零线程绑定。该例外与改写的门禁口径（`A-03` 仅允许 `PaypalChannel` 调用 `putApiConfig` / `removeApiConfig` / `getApiConfig`；`G-04` 允许 `com.ijpay.paypal.*` 仅出现在 `PaypalChannel`；`G-01` `client/` 9 接口含 `PaypalClient`；白名单不新增项、仍 24 项）**须在本模块 `docs/design.md` §4.3 一并登记**，模块 `AGENTS.md` 只作摘要；未登记不得进代码关。

---

## 9. 假设汇总（推断处均已标注）

| 编号 | 假设 | 依据 |
| --- | --- | --- |
| `A-1` | **一个通道 = 一个商户 / 应用**，多商户即多通道；每通道一个独立客户端，不做「单通道内按 merchantId 选多应用」 | 沿用 `aifei-pay` 现状；用户只要求「每应用独立客户端、不用进程级全局配置」，未要求单通道多应用 |
| `A-2` | 配置前缀与键名沿用 `pay.*`（`pay.default-channel`、`pay.<name>.type`、`pay.<name>.default-merchant-id`、`pay.<name>.verify.<n>.{type,value,cert-sn}`、超时 / 回调地址等全局键） | 用户要求「保留 `verify.<n>`」等既有口径；未提出改前缀 |
| `A-3` | IJPay / 渠道 SDK 的原生异常与原生错误响应**原样透传**，不二次包装 | 「结果直接返回 IJPay 原生模型」的同向推导；透传语义一致性 |
| `A-4` | 透传白名单包含 IJPay 方法签名必然带出的渠道模型类型（如 alipay SDK Response、Stripe 对象、`Map` / `JSONObject` 形态）；设计定稿为精确 24 项（含 `com.ijpay.core.IJPayHttpResponse`），`paypal` 交易（`PaypalClient`）只使用 `String` 与已在白名单的 `IJPayHttpResponse`，白名单仍 24 项、无新增 | 透传无法只停留在 IJPay 自有类型上 |
| `A-5` | 包名 `cn.hg.aifei.ijpay`；坐标 `io.github.gollyhu:aifei-ijpay:1.0.0-SNAPSHOT` | 仓库包名与 SNAPSHOT 版本纪律 |
| `A-6` | 模块自有公共类型的**具体命名**（客户端 / 门面 / 验签门面 / 统一异常）由 `docs/design.md` 定稿，本文以能力指代（占位提法：`Ijpay*`），不构成契约 | 避免需求阶段越位定签名 |
| `A-7` | 统一回调事件与 HIO 闭环的形态与 `aifei-pay` 同构（验签通过才分发、Handler 按渠道写应答） | 用户要求「保留统一回调事件与 HIO 入站闭环」 |

---

## 10. 待确认问题

| 编号 | 问题 | 当前 PRD 口径 | 影响 |
| --- | --- | --- | --- |
| `Q-1` | 单通道内是否需要「多商户 / 多应用按标识选择」（即一通道多应用），还是一通道一应用？ | 按假设 `A-1`：一通道一应用，多商户即多通道 | 若需一通道多应用，配置键与客户端取用入口（按通道名之外还要按应用标识）都要改，`R-01`/`R-03`/`R-08` 与 `AC-01`/`AC-03`/`AC-08` 需重写 |
| `Q-2` | 是否接受「IJPay 方法签名必然带出的渠道模型类型」进入公共面白名单（并在本模块 `docs/design.md` 登记该例外）？ | 按假设 `A-4`：接受，且白名单精确断言；设计定稿为 24 项，`paypal` 的 `PaypalClient` 未新增白名单项（仍为 `String` + 已在白名单的 `IJPayHttpResponse`） | 若不接受，则透传只能做到「模块自有类型包装 IJPay 模型」，与用户「不建值对象」的裁决相抵，需用户重新裁决公共面形态 |
| `Q-3` | IJPay 内核的原生异常是原样透传还是统一包装为模块异常？ | 按假设 `A-3`：原样透传；模块自身失败才用模块统一异常 | 影响 `R-13`、`AC-13` 与调用方的 `catch` 写法 |
| `Q-4` | 配置前缀是否沿用 `pay.*`（含 `pay.<name>.default-merchant-id`）？ | 按假设 `A-2`：沿用 | 若改前缀（如 `ijpay.*`），`R-01`/`R-07` 的所有键名与 `AC-01`/`AC-02`/`AC-07` 断言需同步 |
| `Q-5` | 是否需要与 `aifei-pay` 的迁移工具或双跑兼容层？ | 本期不做（§4-10），两模块并存由用户自选 | 若需要，属新增 P1 需求，会改变依赖与门禁边界 |

---

## 11. 前置依赖与风险

| 编号 | 项 | 说明 | 处置 |
| --- | --- | --- | --- |
| `P-1` | 本模块 `docs/design.md` 公共面例外登记 + `paypal` 进程级注册例外登记 | 按 §8 需先登记，模块文档不得单方面声明；登记须同时含公共面第三方类型白名单（24 项）与 `PaypalChannel` 的 `PayPalApiConfigKit` 登记调用例外（§8.2 第 6 条） | 设计关前完成；未登记不得进代码关 |
| `P-2` | 根 `pom.xml` `<modules>` 追加 `aifei-ijpay` | 由实现阶段处理，本期需求侧不改动根 pom | 实现关前置 |
| `P-3` | IJPay 部分渠道 API 只提供「进程级全局配置」形态 | 原口径：若某动作必须依赖 `*ApiConfigKit` 才能调用，则不得进入透传面。**已按用户裁决方案 B 处置**：`paypal` 交易（`PayPalApi#createOrder/queryOrder/refund(PayPalApiConfig, …)` 内部回落 `PayPalApiConfigKit`）落地，装配期由 `PaypalChannel` 调 `PayPalApiConfigKit.putApiConfig` 注册、`stop()` 时 `removeApiConfig` 注销，作为唯一登记例外（§8.2 第 6 条），不使用其 `ThreadLocal` 线程绑定；其余 8 个通道的显式入口均已核对为不依赖进程级全局配置；`wxpay` 仍未落地占位 | 设计期逐渠道核对「显式传配置 / 客户端」入口是否齐备；除已登记的 `paypal` 例外外，缺口渠道 / 动作写明不可用，不得为此再放宽门禁 |
| `P-4` | 依赖字节码与 exclusion 清单 | 现有结论来自 `aifei-pay` 对 IJPay 3.0.0 的验证，换版本即失效 | 新增或升级任何 IJPay 构件前必须重跑 `dependency:tree` + 字节码断言（`AC-12`） |
| `P-5` | 公共面与 IJPay 3.0.0 版本耦合 | 透传裁决的固有代价 | README 交付时明确声明「升级 IJPay 属破坏性变更」 |

---

## 12. 需求关自检（对照 `quality-gates.md` 需求关）

| 需求关条目 | 自检结果 |
| --- | --- |
| 产品目标一句话可说清（做什么、给谁用、成功标准） | 通过：§1 一段话含目标、目标用户与 5 条可度量成功标准 |
| 每条 P0 都有可测试的验收标准（Given / When / Then） | 通过：14 条 P0（`R-01`–`R-14`）对应 14 条 AC（`AC-01`–`AC-14`），均为可机械判定条件（门禁 / 单测 / 构建 / `javap` / `dependency:tree`） |
| 明确列出「本期不做」的范围边界 | 通过：§4 共 12 项 |
| 假设与待确认问题已显式标注，无臆造业务规则 | 通过：§9 假设 7 条（`A-1`–`A-7`）、§10 待确认 5 条（`Q-1`–`Q-5`）；所有推断均标注来源依据 |
