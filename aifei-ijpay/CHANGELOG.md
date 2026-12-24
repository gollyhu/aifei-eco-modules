# 变更日志

本文件记录 `aifei-ijpay` 的版本变更。版本号遵循语义化版本（MAJOR.MINOR.PATCH），最新版本置顶。
条目只写**使用者可感知的变化**，不罗列源文件名。

---

## [1.0.0-SNAPSHOT] - 2026-12-24

### 新特性

- **极简透传封装**：公共面仅根包 4 类型（`IjpayException` / `IjpayClient` / `IjpayKit` / `IjpayNotifyKit`）、`client` 9 个通道客户端接口、`spi` 2 类型（`IjpayNotify` / `IjpayNotifyListener`）；交易入参与返回值即 IJPay / 渠道原生模型，模块不建交易结果值对象、不做结果字段映射与金额换算。
- **10 种通道类型**：`alipay3`、`alipay2`、`wxpay`、`qq`、`jdpay`、`unionpay`、`paypal`、`stripe`、`fuiou`、`xpay` 全部可装配；9 个落地通道覆盖下单 / 查单 / 退款透传，`wxpay` 为唯一登记占位（取用与验签抛可读异常）。
- **`paypal` 通道**：交易经 `PaypalClient` 透传 `PayPalApi#createOrder/queryOrder/refund`；装配期向 `PayPalApiConfigKit` 注册该通道配置、`stop()` 时注销（唯一登记例外）；回调验签为模块侧 JDK `SHA256withRSA` 实现。
- **客户端取用**：`IjpayKit.use(name, type)` / `defaultClient(type)` / `channels()` / `notifyUrl()` / `returnUrl()`；同一通道多次取用返回同一实例，`defaultClient` 与容器内 `@Inject IjpayClient` 为同一对象。
- **回调验签与入站闭环**：`IjpayNotifyKit.verify` / `verifyAndParse`（验签委托渠道原生 API，不改入参、不写缓存）；`IjpayHandler` + `IjpayIo` 完成「读报文 → 验签 → 分发监听器 → 按渠道写应答」；失败不分发。
- **支付宝凭据轮换与证书序列号**：同一通道可配多组 `verify.<n>` 并存、任一通过即通过；证书模式报文带 `alipay_cert_sn` 时按序列号匹配凭据；`verify.<n>.cert-sn` 显式配置须与证书实际序列号一致。
- **配置即校验**：启动期一次性校验全局键与通道键（必填项、凭据可读性、网关与环境一致性、凭据序号连续性、证书序列号一致性），非法即失败且不留半装配态；错误消息含完整键名，凭据一律脱敏为 `***（长度 n）`。
- **依赖缺失可读**：可选构件缺失时装配期抛带坐标提示的 `IjpayException`（`optional，需消费方自带`），不让 `NoClassDefFoundError` 冒到业务代码。

### 依赖与约束

- `io.github.gollyhu:aifei-ijpay:1.0.0-SNAPSHOT`（`packaging=jar`），Java 8（主 JAR class major = 52）。
- 直接依赖 18 项：`cn.aifei:aifei` 为 `provided`，16 项渠道内核与工具构件为 `optional`，`junit:junit` 为 `test`；exclusion 6 个坐标。无任何日志门面 / 绑定。
- 公共面允许出现登记白名单内的 24 项第三方类型（IJPay 透传入口与渠道交易模型），`cn.aifei.*` 与 `java.util.function.*` 在公共面为零。
- 消费方须自行声明所需 `optional` 构件；公共面与 IJPay 3.0.0 及对应渠道 SDK 版本强耦合，升级属破坏性变更。

### 已知边界

- `stop()` 后容器已注入的 `IjpayClient` 字段仍持旧实例（框架无注销 API）；此后 `IjpayKit` / `IjpayNotifyKit` 取用一律失败。
- `paypal` 通道的 `PayPalApiConfigKit` 进程级注册为唯一登记例外，`removeApiConfig(clientId)` 后 `_default_key_` 默认项可能残留（IJPay 内部行为），不影响其余通道与后续同 `clientId` 注册。
- `qq` / `jdpay` / `unionpay` / `fuiyou` / `xpay` 的交易参数由调用方按 IJPay 原生要求组装，模块只提供通道装配与验签。
- `wxpay` 为已登记占位，交易与验签动作抛可读异常。
