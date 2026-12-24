# aifei-oss

为 [aifei](https://aifei.cn) 应用补齐**多平台对象 / 文件存储**能力的接入 SDK，基于成熟的 [X File Storage](https://x-file-storage.dromara.org) 二次封装。

一行配置即可把文件存到本地磁盘、FTP / SFTP，或阿里云 OSS、腾讯云 COS、华为云 OBS、MinIO、AWS S3 等存储平台（本模块白名单 20 项，X File Storage 生态覆盖 30+ 平台）；业务代码只依赖统一接口，换存储平台不改代码。

## 特性

- **多平台**：本地 / FTP / SFTP / 阿里云 OSS / 腾讯云 COS / 华为云 OBS / 七牛 / MinIO / AWS S3 / Azure / Google Cloud 等（由 X File Storage 提供）。
- **统一接口**：上传（含 if-absent）/ 下载 / 删除 / 存在性 / 元数据 / 列举（一次性 + 分页）/ 签名 URL / 复制（同平台 + 跨平台）。
- **多平台共存**：`@Inject OssClient` 用默认平台，`OssKit.use("name")` 按平台取用。
- **实现无关**：公共 API 不暴露 X File Storage 与云厂商 SDK 类型（公共类型固定 6 个）。
- **Java 8**：编译目标与产物均为 Java 8。

## 依赖

```xml
<dependency>
    <groupId>io.github.gollyhu</groupId>
    <artifactId>aifei-oss</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

- **`x-file-storage-core` 由本模块传递引入**（`compile` 依赖），消费方无需再声明可正常使用。
- **各云厂商 SDK 需消费方按需自带**（例如阿里云 `com.aliyun.oss:aliyun-sdk-oss`、AWS `com.amazonaws:aws-java-sdk-s3`、MinIO `io.minio:minio`）。仅使用本地存储时无需引入任何云 SDK。
- aifei 框架（`cn.aifei:aifei`）为 `provided`，由应用自带。

> **Java 8 说明**：X File Storage 官方文档中的「JDK 11+」指其**自身构建环境**要求；其发布 jar 的字节码为 Java 8，可被 Java 8 应用直接依赖运行。aifei-oss 与消费方均无需升级 JDK。

## 快速开始

### 1. 配置 `app-config.txt`

```properties
# 默认平台（多平台时必填）
oss.default-platform = local-1

# 本地存储（无需任何云 SDK，适合开发与测试；local-plus 支持分页列举）
oss.local-1.type = local-plus
oss.local-1.base-path = ./data/files

# 阿里云 OSS 示例（需自带 aliyun-sdk-oss）
oss.oss-1.type = aliyun-oss
oss.oss-1.access-key = your-access-key
oss.oss-1.secret-key = your-secret-key
oss.oss-1.end-point = oss-cn-hangzhou.aliyuncs.com
oss.oss-1.bucket-name = your-bucket
oss.oss-1.domain = https://your-bucket.oss-cn-hangzhou.aliyuncs.com/
```

### 2. 装配插件

```java
public class DemoAppConfig implements AifeiConfig<In, Out> {
    @Override
    public void config(Plugins plugins) {
        Prop prop = PropKit.use("app-config.txt");
        plugins.add(new OssPlugin(prop)); // 读取 oss.* 并注册 OssClient / OssKit
    }
}
```

### 3. 使用

```java
public class FileService {
    @Inject OssClient oss; // 默认平台

    public String save(InputStream in, String name) {
        OssFileInfo info = oss.upload(in, "upload/" + name, "image/png");
        return info.getUrl();
    }

    public void saveIfAbsent(byte[] data, String path) {
        oss.uploadIfAbsent(data, path, "application/octet-stream"); // 已存在则不覆盖
    }

    public void remove(String path) {
        oss.delete(path); // 幂等
    }

    // 分页列举（含子目录与下一页游标）
    public OssPage page(String dir, int maxFiles, String marker) {
        return oss.listFiles(dir, maxFiles, marker);
    }

    // 同平台复制 / 跨平台复制
    public void duplicate(String src, String dest) {
        oss.copy(src, dest);
    }

    public void backupTo(String destPlatform, String src, String dest) {
        oss.copyTo(src, destPlatform, dest); // 源在前、目标在后
    }

    // 多平台：按平台标识取用
    public void backup(InputStream in, String path) {
        OssKit.use("oss-1").upload(in, path, "application/octet-stream");
    }
}
```

## 配置项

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

## 常见问题

- **启动报错 `oss has not been initialized` / `unknown oss platform`**：确认已 `plugins.add(new OssPlugin(prop))`，且 `oss.default-platform` 指向已声明的平台。
- **启动报错 `no oss platform configured`**：至少声明一个 `oss.<name>.type`。
- **启动报 `oss build storage service failed`**：该平台的云厂商 SDK 未引入（例如用 MinIO 需自带 `io.minio:minio`），请按需自带。
- **`generatePresignedUrl` 抛异常**：当前平台不支持签名 URL，或 `ttlSeconds` 不大于 0。
- **`uploadIfAbsent` 并发下仍可能被覆盖**：该能力非原子（先 `exists` 再上传），强一致场景请依赖平台条件写。

## 文档

- `docs/design.md`：公共面签名与架构约束。
- `AGENTS.md`：开发约束与验证命令。
- `docs/testing.md`：测试策略与用例清单。

## 极简设计

- **六个公共类型**：`OssClient` / `OssKit` / `OssFileInfo` / `OssObject` / `OssPage` / `OssException`；不暴露 X File Storage 与任何云厂商 SDK 类型。
- **一行配置切平台**：`oss.<name>.type` 选择本地、FTP / SFTP、阿里云 OSS、腾讯云 COS、华为云 OBS、MinIO、AWS S3 等 20 个白名单平台；换平台不改业务代码。
- **两种取用**：`@Inject OssClient` 使用默认平台，`OssKit.use(name)` 取命名平台；多平台共存不新增公共注册表类型。
- **定位与复制语义明确**：对象一律用对象路径字符串定位（如 `upload/2026/a.png`），不依赖底层 URL；同平台 `copy` 优先服务端复制、不支持时自动降级下载 + 上传，跨平台用 `copyTo`。
- **依赖按需**：各云厂商 SDK 由消费方自带，仅本地存储时零云 SDK；内核 `x-file-storage-core` 是唯一登记的 `compile` 例外。

完整准则见 [docs/极简设计准则.md](../docs/极简设计准则.md)。
