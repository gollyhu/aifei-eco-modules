# aifei-weixin 开发约束

`aifei-weixin` 的专属约束；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准），仅可由用户明确要求改变。事实来源：`docs/design.md`（契约、决策）、`docs/testing.md`；接入要求见 `docs/开发规范/微信接入规范.md`。

## 专属硬约束

- **依赖**：唯一编译依赖 `cn.aifei:aifei` 且保持 `provided`；不得引入 `aifei-vip-arch`、`undertow`、`jedis`、`okhttp`、`jackson`、`fastjson1`、`mysql`、`druid`；加解密 / 签名 / 验签 / GCM / mTLS 一律用 JDK 自带 API，不引入第三方密码学库。`fastjson2` 保持 `provided`，`aifei-tools` 保持 `optional`。
- **分层（不可打破）**：`cn.aifei.core.*` 只在 `cn.hg.aifei.weixin.aifei.WeixinHandler`，`cn.aifei.log.Log` 仅允许出现在 `MsgUtil` 与 `WeixinHandler`；`spi` 包不得引用 `cn.aifei.*`，`WeixinIo` 泛型保持无上界（验签参数一律走 `query`）；`core.*` / `pay.*` / `miniapp` / `common` 不得引用 aifei 内核类型（含 HIO 与日志）；协议内核（`core.encrypt` / `core.util` / `core.msg`）不得引用 `java.net.*` 与 aifei。
- **公共类型改动**须先在 `docs/design.md` 登记职责与契约。
- **响应体**：无被动回复 / 解析失败 / 未知类型 / 业务异常一律 `success`；验签失败与解密失败 `fail`；回调链路 HTTP 状态码恒 200。
- **回调链路禁止同步调用 Api（5 秒限制）**；SDK 不做去重，幂等由消费方承担；`WeixinHandler` 必须注册在 `FrontHandler` 之前，不得在 `handle` 内兜底渲染兼容错误顺序。
- **敏感脱敏**：`WeixinAccount` / `MiniAppAccount` / `Code2SessionResult` / `PayMerchant` 的 `toString` 不得输出 `secret` / `encodingAESKey` / `apiV3Key` / 私钥 / `sessionKey`；新增值对象沿用。
- **超时与重试**：`JdkHttpClient` / `JdkPayHttpClient` 默认连接 5000 ms、读取 10000 ms，关闭重定向；token 失效（`40001` / `42001`）只重试一次；支付链路不自动重试。
- **token 语义**：缓存过期 = 现在 + `expires_in`（默认 7200 秒）− 5 分钟；缓存键为 `appId`；并发取 token 按 `appId` 分段锁单飞。
- **异常边界**：`MsgUtil` 不得捕获 `Error`，不得吞掉 `WxApiException` 之外的语义；异常降级只在 `MsgUtil` 既定分支。
- **数据格式冻结（发布后不得更改）**：`WxCrypt` 明文布局（16 字节随机串 + 4 字节大端长度 + 消息体 + `appId`）、IV 取密钥前 16 字节、`AES/CBC/PKCS5Padding` 由 JDK 处理填充（禁手工补位 / 去填充）；`WxConsts` 全部协议字面量（含 `EncodingAESKey` 长度 43）；被动回复 XML 节点顺序与嵌套；支付 V3 签名串（末尾 `\n`、`canonicalUrl` 带前导 `/`）、`Authorization` 字段顺序、应答与回调验签串 `timestamp\nnonce\nbody\n`、`AUTH_SCHEME`；平台证书路径 `v3/certificates`、`apiV3Key` 必须 32 字符、`AES/GCM/NoPadding` 且 tag 128 位；缓存键 token / ticket 为 `appId`、`jsapi_ticket:` 前缀。改动须先记录设计决策并补固定向量用例。

## 唯一定义点（每类规则只有一处）

| 规则 | 唯一定义点 |
| --- | --- |
| AES-256-CBC 加解密 | `core.encrypt.WxCrypt` |
| SHA-1 签名与摘要 | `core.encrypt.Sha1Util` |
| 随机串 | `core.encrypt.RandomUtil` |
| XXE 安全解析特性 | `core.util.XmlUtil` |
| XML 转义与 CDATA 拆分 | `core.util.XmlBuilder` |
| 接收消息 / 事件类型判定与解析 | `core.msg.InMsgParser` + `WxConsts.isCustomEvent` / `isCertificationEvent` |
| 被动回复渲染 | `core.msg.OutMsgXmlBuilder` |
| 业务分发 | `MsgHandler.process` |
| 协议字面量 | `WxConsts` |
| token 获取、注入、失效重试、并发单飞 | `core.api.ApiKit` |
| HTTP 传输与非 2xx 处理 | `core.http.JdkHttpClient`、`pay.JdkPayHttpClient` |
| 支付签名 / 验签 / GCM / 平台证书 / 回调编排 | `pay.core.PaySignature` / `PayVerifier` / `AesGcm` / `PlatformCertKeySource` / `pay.PayNotifyUtil` |
| 回调路由与 GET/POST 分流 | `WeixinHandler`（不得下沉到 `MsgUtil`） |

## 按任务阅读

修改前必须阅读下表中与任务相关的章节，并按变更影响范围核对实际入口、调用方和测试。链接中的规范按适用范围执行，与本文件同样有效。发现需求、文档、代码或测试不一致时，先核实行为与业务依据，再按架构极简、代码简洁及正确性比较方案，同步修正相关内容；不将代码现状或测试断言自动视为正确方案。上述硬约束仍仅可由用户明确要求改变。

| 任务范围 | 必读内容 |
| --- | --- |
| 改依赖、公共面或门禁断言 | [架构约束（由门禁测试强制）](docs/design.md#31-架构约束由门禁测试强制)、[2 依赖设计](docs/design.md#32-依赖设计)、[1 架构门禁 KernelBindingTest](docs/testing.md#41-架构门禁-kernelbindingtest) |
| 改配置、装配或生命周期 | [装配 WxApiConfig](docs/design.md#65-装配-wxapiconfig) |
| 改行为契约、异常语义或核心流程 | [协议内核](docs/design.md#4-协议内核) |
| 改测试、用例或验证命令 | [运行方式](docs/testing.md#5-运行方式)、[用例清单](docs/testing.md#4-用例清单)、[测试分层](docs/testing.md#2-测试分层)、[本地验证](../docs/本地验证与发布.md#2-本地验证)、[模块验证严格度登记](../docs/本地验证与发布.md#21-模块验证严格度登记唯一登记处) |
| 改 README 接入与对外用法 | [快速开始](README.md#快速开始) |
| 审查架构极简取舍或做交付前复核 | [极简设计取舍](docs/design.md#极简设计取舍)、[极简设计](README.md#极简设计)、[极简设计准则](../docs/极简设计准则.md)、[根约束](../AGENTS.md) |

## 验证与交付

**命令在 `aifei-weixin/` 根目录执行**：`mvn clean test`（不联网、不连库）。提交前自查：未新增 `cn.aifei.core.*` 引用（除 `WeixinHandler`）、未新增 arch / undertow / sql 引用、`spi` 与 `core.*` / `pay.*` 未引用 aifei 内核、协议格式与响应语义未变、新增值对象 `toString` 未泄漏密钥。严格度（用例总数、门禁 / 专项例数、更严要求）见 [docs/本地验证与发布.md](../docs/本地验证与发布.md) §2.1。

交付时说明实际验证结果与未验证项，测试通过不代替设计与正确性审查。

## 本文件写作规则

新增或改写本文件，以**简洁、清晰、准确引导 Agent 行为**为标准。

- 只记录持续有效的项目约束和必要指引，以明确需求与已确认事实为依据；不写任务过程、通用教程、假设性要求，不把单次做法推广为全局规则。
- 一条围绕一个核心要求，写清适用范围、行为和必要边界，使执行结果可检查；区分「必须／默认／优先」，注明例外。用短句和一致术语；禁止项必要时给出替代方式，理由与示例只用于消除歧义，不以堆叠禁令代替清楚指引。
- 增改前检查现有规则，优先合并或修订所属章节，不靠追加条款修补冲突。详细用法引用已有文档并核实路径、接口与示例；同一约束保持一处完整定义，入口摘要指向该定义。当前行为须由源码及适用测试支撑，历史验证结果不作为当前通过证明。
- **精简或移动规则时必须保留原有约束强度、适用范围和必要例外，不借文字整理改变项目决策或增加流程。** 交付前结合具体任务检查规则能否引导正确行动，消除歧义、冲突和同义复述，补齐必要边界，删除不影响判断的文字。

## 极简约束

- 保持分层单向：`cn.aifei.core.*` 只在 `aifei` 包；协议内核不依赖接入层；不新增与现有层职责重叠的类型。
- 传输适配只经既有 SPI（`WeixinIo` / `HttpClient` / `PayHttpClient`）；不把 HTTP 客户端或容器类型带入内核。
- 协议加解密 / 签名 / XML / 支付验签规则只在既有唯一定义点实现；消息模型与被动回复保持微信原生映射。
- 不引入第三方 HTTP / 密码学库与日志绑定；禁 `java.sql` / Undertow 依赖。完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
