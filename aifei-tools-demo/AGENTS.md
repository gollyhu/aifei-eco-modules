# aifei-tools-demo 开发约束

`aifei-tools-demo`：`aifei-tools` 的九工具十入口离线演示站（**示例工程，不发布**）；补充并收紧根 `AGENTS.md`（冲突时以更严格者为准）。事实来源：`README.md`、`docs/design.md`、`docs/testing.md`。

## 专属硬约束

- **只调对应子包的 `Util` / `Kit` 公共 API**：每个工具一个 Service 与一个页面区块，不改 `aifei-tools`，不为 demo 向库加 API；统一响应信封 `{ code, msg, data }`、HTTP 恒 200，Handler 只处理 JSON / HTML 两种输出。
- **官方同步件**：`cn/aifei/eco/arch/**` 为官方 `jfinal/aifei-eco` 同步件，逐字照抄（版权块、缩进与注释不改写），唯一允许且必须做的改写是包名本地化为 `cn.aifei.eco.arch`；不得改写同步件迁就示例。
- **入口与启停**：根路径经 `RootPageService`（`@Path("/")` 返回 `Out.of().view("/demo/redirect.html")`）与 `webapp/view/demo/redirect.html` 的 meta refresh 进入演示页，不用服务端 302；启停脚本 `start-demo.bat` / `stop-demo.bat`（Windows）与 `start-demo.sh` / `stop-demo.sh`（Linux、macOS）。
- **离线可跑**：数据随包（ip2region xdb 与 GeoLite2 mmdb 随 JAR 打包，运行期复制到临时目录使用），运行期不联网下载、不要求外部服务；单页 Enjoy 模板 + 本地 Vue，零 CDN、零前端构建工具。
- **示例代码口径**：示例是最小接入示范，命名取业务视角，不为示例引入通用框架、抽象层或额外配置项；不改库模块私有约定，不把演示差异写成库行为承诺。

## 验证

先在 `aifei-tools` 目录执行 `mvn -q -DskipTests clean install` 将库装入本地仓库；再在本模块目录执行 `mvn clean compile`，或运行 `start-demo.bat`（Windows）/ `./start-demo.sh`（Linux、macOS）启动后访问 `http://localhost:18200/` 实测演示页可进入。本示例工程无自动化测试，以真实启动、页面可用为准。

## 极简约束

- **数据随包、运行期离线**：图片类结果以 Base64 放入 `data`；每个工具一 Service 一区块，不抽象通用工具调度层或前端框架。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)；示例工程共同红线见根 `AGENTS.md`「示例工程极简红线」。
