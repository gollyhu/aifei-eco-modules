/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.oss.internal;

import cn.hg.aifei.oss.OssClient;
import cn.hg.aifei.oss.OssException;
import cn.hg.aifei.oss.OssFileInfo;
import cn.hg.aifei.oss.OssObject;
import java.io.InputStream;
import java.util.Date;
import org.dromara.x.file.storage.core.FileInfo;
import org.dromara.x.file.storage.core.FileStorageService;

/**
 * {@link OssClient} 的底层实现：把门面调用翻译为 FileStorageService 调用。
 *
 * <p>上传固定 {@code saveFilename} 为对象路径中的文件名，使「按路径再次定位」成立
 * （否则底层会生成随机保存名）。{@code basePath} 是平台基路径，按路径定位对象时写入
 * {@link FileInfo#setBasePath(String)}，与底层平台配置保持一致。</p>
 */
public class XfsOssClient implements OssClient {

    private final String platform;
    private final String basePath;
    private final FileStorageService service;

    /**
     * @param platform 本客户端对应的平台标识
     * @param basePath 平台基路径，可为 {@code null}
     * @param service  已构建的服务
     */
    public XfsOssClient(String platform, String basePath, FileStorageService service) {
        this.platform = platform;
        this.basePath = basePath;
        this.service = service;
    }

    @Override
    public OssFileInfo upload(InputStream in, String path, String contentType) {
        try {
            FileInfo info = service.of(in)
                    .setPlatform(platform)
                    .setPath(OssPaths.directory(path))
                    .setSaveFilename(OssPaths.filename(path))
                    .setContentType(contentType)
                    .upload();
            return OssMappers.toOssFileInfo(info);
        } catch (RuntimeException e) {
            throw OssErrors.translate("upload", platform, path, e);
        }
    }

    @Override
    public OssObject download(String path) {
        try {
            FileInfo info = OssPaths.toFileInfo(platform, basePath, path);
            return OssMappers.toObject(info, service.download(info));
        } catch (RuntimeException e) {
            throw OssErrors.translate("download", platform, path, e);
        }
    }

    @Override
    public boolean delete(String path) {
        try {
            return service.delete(OssPaths.toFileInfo(platform, basePath, path));
        } catch (RuntimeException e) {
            throw OssErrors.translate("delete", platform, path, e);
        }
    }

    @Override
    public String generatePresignedUrl(String path, long ttlSeconds) {
        if (ttlSeconds <= 0) {
            throw new OssException("ttl seconds must be positive: " + ttlSeconds);
        }
        try {
            FileInfo info = OssPaths.toFileInfo(platform, basePath, path);
            Date expiration = new Date(System.currentTimeMillis() + ttlSeconds * 1000L);
            return service.generatePresignedUrl(info, expiration);
        } catch (RuntimeException e) {
            throw OssErrors.translate("generate presigned url", platform, path, e);
        }
    }
}
