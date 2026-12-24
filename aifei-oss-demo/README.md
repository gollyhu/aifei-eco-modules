# aifei-oss-demo

`aifei-oss` 的示例工程：演示多平台对象存储接入（默认使用**本地存储**，无需任何云厂商 SDK）。

## 运行

先确保 `aifei-oss` 已装入本地仓库：

```bat
cd ..\aifei-oss
mvn clean install
```

再启动 demo（HTTP 端口 **80**）：

```bat
cd ..\aifei-oss-demo
start-demo.bat
```

```bash
cd ../aifei-oss-demo
./start-demo.sh
```

停止：

```bat
stop-demo.bat        :: Windows
```

```bash
./stop-demo.sh       # Linux / macOS
```

80 属特权端口：Linux / macOS 非 root 用户需 `sudo ./start-demo.sh`（或将 `java` 的 `CAP_NET_BIND_SERVICE` 放行给普通用户）。

## 演示端点（均为 GET，HTTP 恒 200，业务状态由 `code` 承载）

| 端点 | 说明 |
| --- | --- |
| `/oss/demo/state` | 已注册平台列表 |
| `/oss/demo/page` | 可视化演示页（`OssDemoService.page()`） |
| `/oss/demo/upload?path=&text=` | 上传文本 |
| `/oss/demo/upload-if-absent?path=&text=` | 仅当对象不存在时上传（不覆盖） |
| `/oss/demo/download?path=` | 下载文本 |
| `/oss/demo/exists?path=` | 判断存在 |
| `/oss/demo/list?path=` | 列举目录（`local-plus` 支持列举） |
| `/oss/demo/listPage?path=&maxFiles=&marker=` | 分页列举（含子目录、下一页游标与截断标记） |
| `/oss/demo/copy?src=&dest=` | 同平台复制（服务端优先，不支持时降级） |
| `/oss/demo/delete?path=` | 删除 |
| `/oss/demo/url?path=&ttl=` | 生成限时访问地址（平台不支持时返回失败） |

快速验证：

```bash
curl "http://localhost/oss/demo/state"
curl "http://localhost/oss/demo/upload?path=demo/a.txt&text=hello"
curl "http://localhost/oss/demo/download?path=demo/a.txt"
curl "http://localhost/oss/demo/list?path=demo"
curl "http://localhost/oss/demo/copy?src=demo/a.txt&dest=demo/b.txt"
curl "http://localhost/oss/demo/delete?path=demo/b.txt"
```

## Web 演示台

启动后访问 `http://localhost/`：根路径返回 200 跳转页（meta refresh），自动进入演示页 `/oss/demo/page`；直达地址 `http://localhost/oss/demo/page`。页面直接调用上述接口，可完成状态查看、文本上传、列举/分页、下载/存在性检查、复制、删除与签名 URL 生成；每次调用的 `code` 与原始响应会显示在页面底部日志区。

> 本地存储下生成的 `url` 仅作字段演示，demo 未配置静态文件服务。

## 配置

`src/main/resources/app-config.txt`：

```properties
oss.default-platform = local-1
oss.local-1.type = local-plus
oss.local-1.base-path = data/oss-demo/
oss.local-1.domain = http://localhost/files/
```

> `local-plus` 会把 `base-path` 拼进返回的访问 `url`（示例中 `url` 形如
> `http://localhost/files/data/oss-demo/demo/a.txt`）。本 demo 未提供静态文件服务，
> `url` 仅作字段演示；如需可访问，请让 `domain` 指向 `base-path` 对应的 Web 根。

切换为云平台时，只需增加 `oss.<name>.type` 与对应配置项，并在消费方工程引入该平台的云厂商 SDK。

## 极简设计

- **只演示库的公共 API**：上传 / 下载 / 列举 / 复制 / 删除均经 `OssClient` / `OssKit`，不改 `aifei-oss`，不依赖云厂商 SDK。
- **默认本地平台**：开箱使用本地存储即可完整演示，不强制任何云账号或外部服务；切换平台只改配置。
- **最小页面**：端点清单 + 单页演示台，前端零构建工具、零 CDN。
- **示例代码即用法**：每个端点只做参数收集与一次库调用，不额外包装服务层或抽象。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
