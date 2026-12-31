# aifei-oss

为 [aifei](https://aifei.cn) 应用提供多平台对象 / 文件存储能力，基于 [X File Storage](https://x-file-storage.dromara.org) 二次封装。

## 1. 定位与场景

一行配置即可把文件存到本地磁盘、FTP / SFTP，或阿里云 OSS、腾讯云 COS、华为云 OBS、MinIO、AWS S3 等存储平台：本模块白名单 20 项，X File Storage 生态覆盖 30+ 平台。业务代码只依赖统一接口，换存储平台不改代码。

- 适合：上传 / 下载 / 删除 / 限时分享文件；开发期用本地磁盘、上线后换对象存储；同一应用要往多个存储平台写文件。
- 不适合：需要多段上传、断点续传、CDN 刷新、图片处理等平台专有能力的高层封装；不想引入 X File Storage 内核或其平台 SDK。
- 多平台：本地 / FTP / SFTP / 阿里云 OSS / 腾讯云 COS / 华为云 OBS / 七牛 / MinIO / AWS S3 / Azure / Google Cloud 等，由 X File Storage 提供。
- 统一接口：上传（输入流、固定覆盖）、下载（惰性对象）、删除（幂等）、签名 URL。
- 多平台共存：`@Inject OssClient` 用默认平台，`OssKit.use("name")` 按平台取用。
- 实现无关：公共 API 不暴露 X File Storage 与云厂商 SDK 类型，公共类型固定 5 个。
- Java 8：编译目标与产物均为 Java 8。

## 2. 5 分钟快速开始

### 2.1 加依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-oss</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

- `x-file-storage-core` 由本模块传递引入（`compile` 依赖），消费方无需再声明。
- 各云厂商 SDK 由消费方按需自带，例如阿里云 `com.aliyun.oss:aliyun-sdk-oss`、AWS `com.amazonaws:aws-java-sdk-s3`、MinIO `io.minio:minio`。只用本地存储时无需任何云 SDK。
- aifei 框架（`cn.aifei:aifei`）为 `provided`，由应用自带。

X File Storage 官方文档中的「JDK 11+」指其自身构建环境要求；其发布 jar 的字节码为 Java 8，可被 Java 8 应用直接依赖运行，aifei-oss 与消费方均无需升级 JDK。

### 2.2 配置 `app-config.txt`

```properties
# 本地存储（无需任何云 SDK，适合开发与测试）
oss.local-1.type = local-plus
oss.local-1.base-path = ./data/files
```

只有单平台时 `oss.default-platform` 可省略；多平台必须显式指定，见 [5.1](#51-多平台共存)。

### 2.3 装配插件

```java
public class DemoAppConfig implements AifeiConfig<In, Out> {
    @Override
    public void config(Plugins plugins) {
        Prop prop = PropKit.use("app-config.txt");
        plugins.add(new OssPlugin(prop)); // 读取 oss.* 并注册 OssClient / OssKit
    }
}
```

### 2.4 上传一个文件，看到第一个结果

```java
public class FileService {
    @Inject OssClient oss; // 默认平台

    public String save(InputStream in, String name) {
        OssFileInfo info = oss.upload(in, "upload/" + name, "image/png");
        return info.getUrl();                          // 文件访问地址
    }
}
```

看到结果：`info.getUrl()` 是该文件的可访问地址、`info.getPath()` 为 `upload/<name>`、`info.getPlatform()` 为声明的平台标识 `local-1`。

## 3. 常用用法

### 3.1 取用方式

| 写法 | 说明 |
| --- | --- |
| `@Inject OssClient oss` | 默认平台（`oss.default-platform`；单平台时即该平台） |
| `OssKit.use()` | 与 `@Inject OssClient` 同一实例 |
| `OssKit.use("oss-1")` | 按平台标识取命名平台客户端 |
| `OssKit.platforms()` | 已声明平台标识集合 |

### 3.2 四个动作

```java
public class FileService {
    @Inject OssClient oss;

    public byte[] read(String path) {
        return oss.download(path).bytes();          // 惰性，读取时才访问存储
    }

    public void remove(String path) {
        oss.delete(path);                           // 幂等
    }

    public String share(String path, long ttlSeconds) {
        return oss.generatePresignedUrl(path, ttlSeconds);
    }
}
```

| 动作 | 行为 |
| --- | --- |
| `upload(InputStream, path, contentType)` | 仅输入流入口；同名路径跟随底层默认覆盖语义；失败抛 `OssException` |
| `download(path)` | 返回惰性 `OssObject`，读 `bytes()` / `writeTo(...)` 时才访问存储，无需关闭；不存在时读内容抛 `OssException` |
| `delete(path)` | 幂等：不存在也返回 `true`，不抛异常 |
| `generatePresignedUrl(path, ttlSeconds)` | 可用性取决于平台能力；`ttlSeconds` 必须大于 0，否则抛 `OssException` |

对象一律用对象路径字符串定位（如 `upload/2026/a.png`），不依赖底层 URL。

## 4. 深入使用

### 4.1 用户头像上传：本地磁盘起步

业务问题：开发与测试环境不该依赖云存储，但代码要能原样上线。

配置见 [2.2](#22-配置-app-configtxt)；业务代码：

```java
public class AvatarService {
    @Inject OssClient oss;

    public String uploadAvatar(Long userId, InputStream png) {
        String path = "avatar/" + userId + ".png";
        OssFileInfo info = oss.upload(png, path, "image/png");   // 同一用户重复上传即覆盖
        return info.getUrl();
    }
}
```

会影响这段业务的语义：上传固定文件名，同名路径覆盖（不产生多版本）；`getUrl()` 取决于平台的访问域名，换平台后 URL 会随之改变——需要长期稳定的定位就用对象路径 `path` 而不是 URL。

### 4.2 合同归档到阿里云 OSS：只改配置

业务问题：生产环境要把合同文件放进对象存储，业务代码不想动。

```properties
oss.default-platform = oss-1

oss.oss-1.type = aliyun-oss
oss.oss-1.access-key = your-access-key
oss.oss-1.secret-key = your-secret-key
oss.oss-1.end-point = oss-cn-hangzhou.aliyuncs.com
oss.oss-1.bucket-name = your-bucket
oss.oss-1.domain = https://your-bucket.oss-cn-hangzhou.aliyuncs.com/
```

业务代码与 [4.1](#41-用户头像上传本地磁盘起步) 完全一致（同一套 `OssClient` 调用，只换路径与 `contentType`）：

```java
public class ContractService {
    @Inject OssClient oss;

    public String archive(Long contractId, InputStream pdf) {
        return oss.upload(pdf, "contract/" + contractId + ".pdf", "application/pdf").getUrl();
    }
}
```

需要自带云 SDK（本场景为阿里云 `com.aliyun.oss:aliyun-sdk-oss`）。会影响这段业务的语义：平台类型不同，`getUrl()` 的域名来自该平台的 `domain`（或平台默认规则）；缺 SDK 时不是运行期失败，而是**启动失败**（见 [6](#6-注意事项与技术难点)）。

### 4.3 私有文件限时分享

业务问题：发票 PDF 不能公开访问，只给客户一个 10 分钟有效的链接。

```java
public class InvoiceService {
    @Inject OssClient oss;

    public String shareLink(String invoicePath) {
        return oss.generatePresignedUrl(invoicePath, 600);   // ttlSeconds 必须大于 0
    }
}
```

会影响这段业务的语义：签名 URL 是否可用取决于平台能力，平台不支持或 `ttlSeconds` 不大于 0 时抛 `OssException`；链接有效期由 `ttlSeconds` 决定，模块不缓存也不刷新。

## 5. 高级使用

### 5.1 多平台共存

业务问题：图片走阿里云 OSS、备份走本地磁盘，同一应用里同时用两套存储。

```properties
oss.default-platform = local-1

oss.local-1.type = local-plus
oss.local-1.base-path = ./data/files

oss.oss-1.type = aliyun-oss
oss.oss-1.access-key = your-access-key
oss.oss-1.secret-key = your-secret-key
oss.oss-1.end-point = oss-cn-hangzhou.aliyuncs.com
oss.oss-1.bucket-name = your-bucket
```

```java
public class BackupService {
    @Inject OssClient images;                        // 默认平台（local-1 或 oss-1 任选其一）

    public void backup(InputStream in, String path) {
        OssKit.use("oss-1").upload(in, path, "application/octet-stream");   // 命名平台
    }
}
```

多平台时 `oss.default-platform` 必填；平台列表由 `oss.<name>.type` 推导，可经 `OssKit.platforms()` 查看。

### 5.2 平台特有键透传

`oss.<name>.<平台特有键>` 会透传给对应平台配置（kebab-case 转 camelCase），例如自定义 `domain`。各平台可用的完整配置键以 [X File Storage 文档](https://x-file-storage.dromara.org) 为准；本模块不校验平台特有键的取值。

### 5.3 平台白名单 20 项

`oss.<name>.type` 的合法取值全集见 [7.1](#71-配置键总表)。平台类型是固定白名单，不接受任意类型名；不在白名单内的取值在启动期即失败。

## 6. 注意事项与技术难点

- 启动期失败位置（`OssPlugin.start()` 失败并回滚，不留半装配）：
  - 启动报错 `oss has not been initialized` / `unknown oss platform`：确认已 `plugins.add(new OssPlugin(prop))`，且 `oss.default-platform` 指向已声明的平台。
  - 启动报错 `no oss platform configured`：至少声明一个 `oss.<name>.type`。
  - 启动报错 `oss build storage service failed`：该平台的云厂商 SDK 未引入，例如 MinIO 需自带 `io.minio:minio`。
  - `oss.<name>.type` 不在 20 项白名单内、必填项缺失：启动失败。
- 运行期失败位置：`generatePresignedUrl` 抛 `OssException`（平台不支持签名 URL，或 `ttlSeconds` 不大于 0）；`download(...)` 返回的 `OssObject` 在读取内容时对象不存在才抛 `OssException`（构造 `OssObject` 本身不访问存储）。
- 同名路径覆盖：上传固定文件名，重复上传即覆盖，不产生多版本；需要留版本请在路径里带版本号。
- 对象定位用路径：`getUrl()` 随平台访问域名变化，业务长期存储请存路径而不是 URL。
- 只用本地存储时零云 SDK；换平台只加对应云 SDK，不改业务代码。
- 云厂商 SDK 由消费方自带；本模块公共 API 不暴露 X File Storage 与任何云厂商 SDK 类型，底层异常统一翻译为 `OssException`（消息不含第三方类型名）。

## 7. 参考

### 7.1 配置键总表

| 键 | 必填 | 说明 |
| --- | --- | --- |
| `oss.default-platform` | 多平台时必填 | 默认平台标识；单平台时可省略 |
| `oss.<name>.type` | 是 | 平台类型，合法取值全集 20 项：`local` / `local-plus` / `huawei-obs` / `aliyun-oss` / `qiniu-kodo` / `tencent-cos` / `baidu-bos` / `upyun-uss` / `minio` / `amazon-s3` / `amazon-s3-v2` / `ftp` / `sftp` / `webdav` / `google-cloud-storage` / `fastdfs` / `azure-blob` / `mongo-gridfs` / `go-fastdfs` / `volcengine-tos` |
| `oss.<name>.access-key` | 视平台 | 访问密钥 |
| `oss.<name>.secret-key` | 视平台 | 访问密钥 |
| `oss.<name>.end-point` | 视平台 | 服务端点 |
| `oss.<name>.bucket-name` | 视平台 | 存储桶 |
| `oss.<name>.base-path` | 本地平台 | 本地落盘根目录 |
| `oss.<name>.domain` | 否 | 自定义访问域名 |
| `oss.<name>.<平台特有键>` | 否 | 透传给对应平台配置 |

各平台可用的完整配置键以 [X File Storage 文档](https://x-file-storage.dromara.org) 为准。

### 7.2 异常对照

| 场景 | 结果 |
| --- | --- |
| 上传失败、下载内容不存在、签名 URL 不可用或 `ttlSeconds` ≤ 0 | `OssException`（唯一公共异常，底层异常统一翻译） |
| 平台未配置 / 类型未知 / 必填项缺失 / 云 SDK 缺失 | `OssPlugin.start()` 启动失败 |

### 7.3 常见问题

- **只用本地存储要引云 SDK 吗**：不用，本地平台零云 SDK（[2.2](#22-配置-app-configtxt)）。
- **上传同名文件会不会报错**：不会，固定覆盖（[3.2](#32-四个动作)）。
- **`download` 之后要 close 吗**：不需要，`OssObject` 惰性且无需关闭（[3.2](#32-四个动作)）。
- **删除不存在的文件会抛异常吗**：不会，`delete` 幂等返回 `true`（[3.2](#32-四个动作)）。
- **签名 URL 拿不到**：先确认当前平台支持签名 URL，再确认 `ttlSeconds` 大于 0（[4.3](#43-私有文件限时分享)）。
- **启动报 `oss build storage service failed`**：对应平台的云 SDK 未引入，见 [6](#6-注意事项与技术难点)。

### 7.4 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/design.md](docs/design.md) | 公共面签名与架构约束 |
| [docs/testing.md](docs/testing.md) | 测试策略与用例清单 |
| [AGENTS.md](AGENTS.md) | 开发约束与验证命令 |

## 极简设计

- 公共类型固定 5 个：`OssClient` / `OssKit` / `OssFileInfo` / `OssObject` / `OssException`，不暴露 X File Storage 与任何云厂商 SDK 类型。
- 一行配置切平台：`oss.<name>.type` 选择本地、FTP / SFTP、阿里云 OSS、腾讯云 COS、华为云 OBS、MinIO、AWS S3 等 20 个白名单平台，换平台不改业务代码。
- 两种取用：`@Inject OssClient` 使用默认平台，`OssKit.use(name)` 取命名平台；多平台共存不新增公共注册表类型。
- 对象一律用对象路径字符串定位（如 `upload/2026/a.png`），不依赖底层 URL；上传仅输入流入口，同名路径固定覆盖，下载返回按次读取的惰性对象。
- 云厂商 SDK 由消费方自带，仅本地存储时零云 SDK；内核 `x-file-storage-core` 是唯一登记的 `compile` 例外。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
