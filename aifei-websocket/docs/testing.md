# aifei-websocket 测试文档

本文件说明 `aifei-websocket` 的测试分层、运行方式、公共 API 面的断言机制、当前基线与新增测试约定。

## 1. 运行方式

**所有命令必须在模块根目录内执行**——架构门禁 `ArchitectureBoundaryTest` 以相对路径 `src/main/java` 与 `pom.xml` 扫描，在其上层目录执行会因找不到源码目录而失败。

```cmd
cd aifei-websocket
mvn clean verify                                       :: 全量测试，必须 0 failure / 0 error
mvn test -Dtest=BackoffTest#shouldRespectJitterBounds  :: 单个用例，格式 类名#方法名
mvn test -Dtest=Rfc6455FrameCodecTest                  :: 单个测试类
```

测试**不联网、不连数据库、不依赖外部服务**：回环与连接用例在进程内自建服务端与客户端（回环用随机端口 `0`），协议用例为纯函数断言。

## 2. 测试分层与文件清单

| 层次 | 测试类 | 用例数 | 职责 |
| --- | --- | --- | --- |
| 公共 API 面 | `PublicApiSurfaceTest` | 8 | 公共类型的成员签名集合、监听器回调全 `default`、唯一异常类型 |
| 客户端 | `WebSocketClientTest` | 15 | 配置语义、幂等连接 / 关闭、发送前置校验、`onClose` 恰好一次与关闭码、用户关闭后不重连、回调保护 |
| 服务端 | `WebSocketServerTest` | 13 | 配置语义、启停幂等、端口与会话快照、广播跳过已关闭会话、停服 `1001`、注销顺序、握手拒绝、无空闲回收 |
| 端到端 | `LoopbackTest` | 8 | 进程内回环：建连、双向文本 / 二进制、广播、用户关闭、停服 `1001`、断线重连、心跳保活 |
| 协议 | `internal/Rfc6455HandshakeTest` | 16 | HTTP Upgrade 握手：`Sec-WebSocket-Accept` 计算、非法版本 / Key / 响应、附加请求头 |
| 协议 | `internal/Rfc6455FrameCodecTest` | 21 | 帧编解码：掩码、125 / 126 / 127 长度边界、部分读取、控制帧、非法操作码、关闭载荷 |
| 传输 | `internal/JdkWebSocketConnectionTest` | 9 | 分片聚合、控制帧穿插、自动 pong、`1.5 ×` 心跳超时、关闭码映射、关闭竞态 |
| 内部 | `BackoffTest` | 6 | 退避常量、指数基数序列、抖动上下界与溢出保护（纯函数） |
| 接入层 | `aifei/WebSocketConfigLoaderTest` | 17 | 5 个配置键定义点：必填键、键覆盖、错误消息格式、已删键不生效、插件启动失败 |
| 架构门禁 | `ArchitectureBoundaryTest` | 10 | 包边界、公共面规模、依赖面与协议保留项（见 §5） |

**合计：10 个测试类，123 个用例**。

## 3. 公共 API 面的断言机制

传输实现唯一且内建，不再为单一实现保留抽象契约基类：公共行为直接在公共 API 测试类中断言，实现特有的协议细节写入 `internal` 下的测试类。

- `PublicApiSurfaceTest` 以反射锁定公共面的成员集合：`ClientListener` / `ServerListener` 各 5 个回调且全部 `default`；`WebSocketClient` 5 个方法、`WebSocketServer` 7 个、`WebSocketSession` 6 个；`WebSocketUtil` 2 个静态工厂；两个配置类型的访问器集合固定；`WebSocketException` 为唯一运行态异常类型。
- `WebSocketClientTest` / `WebSocketServerTest` 只使用公共 API 与 JDK 类型（对端为进程内真实服务端或裸 TCP 端点），断言默认值、幂等、发送前置校验、`onClose` 恰好一次、`reason` 非 `null`、关闭码映射、广播跳过已关闭会话等契约。
- `internal` 下的测试只断言内部实现细节：握手与帧的纯函数行为、单条连接的读循环与心跳。
- 若将来出现第 2 个传输实现，再抽公共契约基类。

## 4. 协议与传输单测的覆盖重点

- **握手**：`Sec-WebSocket-Accept` 按 RFC6455 示例向量校验；请求 / 响应的大小写与 Token 处理、非法版本与非法 Key、非 101 响应、`Upgrade` / `Connection` 缺失。
- **帧编解码**：客户端发帧必须掩码、服务端发帧不得掩码；7 / 16 / 64 位长度字段与网络字节序；控制帧必须 `FIN=1` 且载荷不超过 125 字节；非法操作码、保留位非零、分片控制帧等协议错误。
- **连接行为**：`continuation` 分片聚合与控制帧穿插；收到 ping 自动回 pong 且 ping / pong 不上浮为消息、不产生用户回调；`1.5 × heartbeatSeconds` 未收到 pong 判连接丢失（关闭码 `-1`）；`1002` / `1007` / `1009` 关闭码映射；并发关闭竞态下 `onClose` 恰好一次。

## 5. 架构门禁

`ArchitectureBoundaryTest` 以源码文本扫描 `src/main/java` 下全部 `.java`（依赖面另读 `pom.xml`），断言 10 条，**不得为兼容错误用法而放宽**：

| # | 断言 | 内容 |
| --- | --- | --- |
| ① | `noJavaWebsocketReference` | 全模块禁止 `org.java_websocket` |
| ② | `frameworkOnlyInBridgePackage` | `import cn.aifei.*`（除 `cn.hg.aifei.websocket.*`）只允许出现在 `cn.hg.aifei.websocket.aifei` 接入包 |
| ③ | `noSqlReference` | 全模块禁止 `import java.sql.` |
| ④ | `aifeiBridgePackageExists` | 接入包非空，且 `WebSocketClientPlugin.java` / `WebSocketServerPlugin.java` 存在 |
| ⑤ | `publicSurfaceExact` | 根包直接子文件**精确 9 个**且名单固定（`WebSocketClient` / `ClientListener` / `WebSocketServer` / `ServerListener` / `WebSocketSession` / `ClientConfig` / `ServerConfig` / `WebSocketException` / `WebSocketUtil`），且不存在 `spi` 包 |
| ⑥ | `singleExceptionType` | 根包只有唯一的异常类型 `WebSocketException` |
| ⑦ | `internalPackageFlattened` | `internal` 为单层包，不再有 `internal.jdk` 子包 |
| ⑧ | `legacyTypesRemoved` | `Message` / `MessageCodec` / `ConnectionState` / `WebSocketConfig` / `WebSocketCodecException` / `WebSocketConnectionException` / `internal.MessageCodecs` 不再出现 |
| ⑨ | `noAifeiToolsOrTransportDependency` | `pom.xml` 不再声明 `aifei-tools` 与第三方 WebSocket 传输库 |
| ⑩ | `wssHostnameVerificationRetained` | `internal.JdkSocketUtil` 保留 `setEndpointIdentificationAlgorithm("HTTPS")`，`wss` 必须做主机名校验 |

`PublicApiSurfaceTest`（8 例）在同一份「不放宽」口径下锁定公共成员集合：类型数量与名单由 `ArchitectureBoundaryTest` 守住，成员增减由该测试守住。

## 6. 当前基线

| 项 | 值 |
| --- | --- |
| 测试类 | 10 |
| 用例总数 | **123** |
| 结果 | `Tests run: 123, Failures: 0, Errors: 0, Skipped: 0`（与分层表逐类相加及 10 份 surefire 报告实测求和一致） |
| 编译目标 | Java 8（class major version = 52） |

> 基线随功能演进更新；提交前 `mvn clean verify` 必须 0 failure / 0 error；门禁断言与公开契约断言不得放宽，删减能力时其专属用例随之删除，用例数按实测更新。

## 7. 新增测试约定

1. **修复固化**：已修复的缺陷必须固化为回归测试，防止再次回归。
2. **独立且幂等**：用例之间不得有顺序依赖，可重复运行、结果稳定；不依赖外部服务与网络，回环一律用随机端口 `0`。
3. **契约归属**：公共行为写入公共 API 测试类（`WebSocketClientTest` / `WebSocketServerTest` / `LoopbackTest`），实现特有细节写入 `internal` 下的测试类。
4. **规则唯一定义点**：测试不得复制被测的校验规则（如关闭码取值、长度边界），应引用被测类的常量或直接断言其契约。
5. **门禁不放宽**：新增公共类型须同步更新 `publicSurfaceExact` 的期望值与 `PublicApiSurfaceTest` 的方法集合并说明设计依据，**不得**为绕过门禁而改写断言。
