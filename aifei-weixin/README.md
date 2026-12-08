# aifei-weixin

微信开发包：公众号协议内核 + 开放接口客户端 + 小程序 + 微信支付 V3 + aifei 接入层。任意自带 `aifei` 的 aifei 项目引入即可用。

坐标：`io.github.gollyhu:aifei-weixin:1.0.0-SNAPSHOT`

## 来源与授权

本模块**移植于原 jfinal-weixin**（作者詹波，https://aifei.cn ），在保留原始版权声明
（`Copyright 2011-2035 詹波 (aifei.cn)`）的前提下，由本仓库按 aifei 生态的工程约定做了
包名迁移（`cn.aifei.weixin` → `cn.hg.aifei.weixin`）、依赖裁剪与接入层适配。

移植后的代码遵循本仓库 `LICENSE`（Apache License 2.0）；原始版权归原作者所有。

## 文档

| 文档 | 内容 |
| --- | --- |
| `docs/开发规范/微信接入规范.md` | **接入前必读**：接入步骤、后台配置、上线检查清单 |
| `docs/design.md` | 分层设计与数据格式契约 |
| `docs/testing.md` | 测试策略与用例清单 |
| `AGENTS.md` | 开发约束、文档分工与提交前检查清单 |

## 能力

| 层 | 内容 |
| --- | --- |
| 协议内核 | AES-256-CBC 加解密、SHA-1 签名、安全 XML 解析（禁 DOCTYPE / 外部实体）、XML 构建与转义 |
| 消息模型 | 接收消息 8 类、事件 10 类（9 个事件钩子）、被动回复 6 类，含解析器与渲染器 |
| 分发 | `MsgUtil`（传输无关双入口：`verify` 首验 / `handle` 消息）、`MsgHandler`（模板方法，17 个钩子） |
| Api 客户端 | `ApiCaller` + `MenuApi` / `UserApi` / `MediaApi` / `TemplateMsgApi` / `OAuth2Api` / `QrcodeApi` / `JsTicketApi` |
| 小程序 | `MiniAppApi`：code2Session 登录 / 订阅消息 / 手机号 / 小程序码（复用公众号 token 链路） |
| 微信支付 V3 | `PayApi`（JSAPI 下单 / 查单 / 关单 / 退款）+ `PayNotifyUtil`（回调验签 + AES-256-GCM 解密）+ `PlatformCertManager`（平台证书惰性刷新）；RSA / GCM / mTLS 纯 JDK 实现 |
| 接入层 | `WeixinIo`（传输 SPI）、`WeixinHandler`（aifei `Handler` 实现，唯一 import 内核的类） |

## 快速开始

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-weixin</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

`aifei` 为 **`provided`**、不传递，应用须自行声明。

```java
// 必须注册在 FrontHandler 之前，否则微信首验 GET 会被渲染成首页
settings.addHandler(new WeixinHandler<>(
        new MyWeixinIo(),
        WeixinAccountProvider.of(WeixinAccount.of(appId, secret, token, aesKey)),
        new MsgHandler() {
            protected OutMsg processInTextMsg(InTextMsg msg) { return new OutTextMsg("ok"); }
        }));

// 使用 Api 前装配一次，tokenCache 须复用同一实例
WxApiConfig.set(new JdkHttpClient(), new MemoryAccessTokenCache());
```

回调地址：`https://域名/weixin/{appId}/msg`。完整接入步骤（含后台配置与上线检查清单）见 `docs/开发规范/微信接入规范.md`；构建：`cd aifei-weixin && mvn clean install`（需先于依赖它的应用模块）。

## 关键契约

- 无被动回复必须回 `success`；验签 / 解密失败回 `fail`；回调链路 HTTP 恒 200。
- 微信要求 5 秒内响应：**回调链路禁止同步调用 Api**。
- **SDK 不做幂等去重**：消息按 `MsgId`、支付回调按 `out_trade_no` 由业务自行幂等；多实例部署须把 `AccessTokenCache` 换为共享实现。

完整接入步骤与上线检查清单见 `docs/开发规范/微信接入规范.md`；`WeixinHandler` 须注册在 `FrontHandler` 之前。

## 测试

```bash
cd aifei-weixin && mvn clean test      # 不联网、不连数据库
```

应用侧注册顺序由消费方自行保障（`WeixinHandler` 须注册在 `FrontHandler` 之前）。
